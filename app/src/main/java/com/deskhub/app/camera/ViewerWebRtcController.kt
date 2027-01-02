package com.deskhub.app.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SessionDescription
import org.webrtc.VideoTrack
import java.util.Collections
import java.util.UUID

enum class ViewerRtcState {
    IDLE,
    CONNECTING,
    CONNECTED,
    FALLBACK
}

/**
 * Viewer-side (new phone) WebRTC controller:
 * - Initiates an SDP offer via Firestore `rtc/active`
 * - Receives hardware-decoded 30 FPS VideoTrack + live room AudioTrack
 * - Supports one-tap speaker mute/unmute and two-way Intercom (Push/Toggle-to-Talk)
 */
class ViewerWebRtcController(
    private val context: Context,
    private val relayClient: CamRelayClient,
    private val scope: CoroutineScope
) {
    private val lock = Any()

    private val _rtcState = MutableStateFlow(ViewerRtcState.IDLE)
    val rtcState: StateFlow<ViewerRtcState> = _rtcState.asStateFlow()

    private val _remoteVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val remoteVideoTrack: StateFlow<VideoTrack?> = _remoteVideoTrack.asStateFlow()

    private val _speakerEnabled = MutableStateFlow(false)
    val speakerEnabled: StateFlow<Boolean> = _speakerEnabled.asStateFlow()

    private val _talkEnabled = MutableStateFlow(false)
    val talkEnabled: StateFlow<Boolean> = _talkEnabled.asStateFlow()

    private val _hasLocalMicAttached = MutableStateFlow(false)
    val hasLocalMicAttached: StateFlow<Boolean> = _hasLocalMicAttached.asStateFlow()

    @Volatile
    private var peerConnection: PeerConnection? = null

    @Volatile
    private var localAudioSource: AudioSource? = null

    @Volatile
    private var localAudioTrack: AudioTrack? = null

    @Volatile
    private var remoteAudioTrack: AudioTrack? = null

    @Volatile
    private var activeDeviceId: String? = null

    @Volatile
    private var activeSessionId: String = ""

    private var connectJob: Job? = null
    private var candidatePushJob: Job? = null
    private val localCandidates = Collections.synchronizedList(mutableListOf<IceCandidate>())
    private val addedRemoteCandidateKeys = Collections.synchronizedSet(mutableSetOf<String>())

    fun connect(deviceId: String, startTalkingImmediately: Boolean = false) {
        disconnect(notifyRemoteClose = false)
        activeDeviceId = deviceId
        val sessionId = "rtc_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        activeSessionId = sessionId
        _rtcState.value = ViewerRtcState.CONNECTING
        _talkEnabled.value = startTalkingImmediately

        connectJob = scope.launch(Dispatchers.IO) {
            runConnectFlow(deviceId, sessionId, startTalkingImmediately)
        }
    }

    private suspend fun runConnectFlow(
        deviceId: String,
        sessionId: String,
        startTalkingImmediately: Boolean
    ) {
        val factory = runCatching { WebRtcRuntime.getFactory(context) }.getOrElse {
            _rtcState.value = ViewerRtcState.FALLBACK
            return
        }

        val rtcConfig = PeerConnection.RTCConfiguration(WebRtcRuntime.buildIceServers()).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_ONCE
        }

        val pc = factory.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onIceCandidate(candidate: IceCandidate) {
                localCandidates.add(candidate)
                scheduleViewerCandidateUpload(deviceId)
            }

            override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState) {
                if (activeSessionId != sessionId) return
                when (newState) {
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED -> {
                        _rtcState.value = ViewerRtcState.CONNECTED
                        remoteAudioTrack?.setEnabled(_speakerEnabled.value)
                        syncAudioRouting()
                    }
                    PeerConnection.IceConnectionState.FAILED,
                    PeerConnection.IceConnectionState.CLOSED -> {
                        _rtcState.value = ViewerRtcState.FALLBACK
                        _remoteVideoTrack.value = null
                    }
                    PeerConnection.IceConnectionState.DISCONNECTED -> {
                        scope.launch(Dispatchers.IO) {
                            delay(6_000L)
                            if (activeSessionId == sessionId &&
                                peerConnection?.iceConnectionState() == PeerConnection.IceConnectionState.DISCONNECTED
                            ) {
                                _rtcState.value = ViewerRtcState.FALLBACK
                                _remoteVideoTrack.value = null
                            }
                        }
                    }
                    else -> Unit
                }
            }

            override fun onTrack(transceiver: RtpTransceiver?) {
                if (activeSessionId != sessionId) return
                when (val track = transceiver?.receiver?.track()) {
                    is VideoTrack -> {
                        track.setEnabled(true)
                        _remoteVideoTrack.value = track
                    }
                    is AudioTrack -> {
                        remoteAudioTrack = track
                        track.setEnabled(_speakerEnabled.value)
                        syncAudioRouting()
                    }
                }
            }

            override fun onSignalingChange(p0: PeerConnection.SignalingState?) {}
            override fun onIceConnectionReceivingChange(p0: Boolean) {}
            override fun onIceGatheringChange(p0: PeerConnection.IceGatheringState?) {}
            override fun onIceCandidatesRemoved(p0: Array<out IceCandidate>?) {}
            override fun onAddStream(p0: MediaStream?) {}
            override fun onRemoveStream(p0: MediaStream?) {}
            override fun onDataChannel(p0: DataChannel?) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(p0: RtpReceiver?, p1: Array<out MediaStream>?) {}
        })

        if (pc == null) {
            _rtcState.value = ViewerRtcState.FALLBACK
            return
        }

        // Receive-only video transceiver (old phone -> new phone 30 FPS)
        pc.addTransceiver(
            MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO,
            RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.RECV_ONLY)
        )

        // Duplex audio transceiver (room audio in + optional intercom mic out)
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        var aSource: AudioSource? = null
        var aTrack: AudioTrack? = null
        if (hasMic) {
            aSource = factory.createAudioSource(WebRtcRuntime.buildAudioConstraints())
            aTrack = factory.createAudioTrack("deskhub_viewer_mic", aSource).apply {
                setEnabled(startTalkingImmediately)
            }
            pc.addTransceiver(
                aTrack,
                RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.SEND_RECV)
            )
            _hasLocalMicAttached.value = true
        } else {
            pc.addTransceiver(
                MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO,
                RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.RECV_ONLY)
            )
            _hasLocalMicAttached.value = false
            _talkEnabled.value = false
        }

        synchronized(lock) {
            peerConnection = pc
            localAudioSource = aSource
            localAudioTrack = aTrack
        }

        val offer = pc.createOfferSuspend().getOrElse {
            _rtcState.value = ViewerRtcState.FALLBACK
            return
        }
        if (pc.setLocalDescriptionSuspend(offer).isFailure) {
            _rtcState.value = ViewerRtcState.FALLBACK
            return
        }

        // Gather initial host + STUN candidates briefly before publishing offer
        val gatherStart = System.currentTimeMillis()
        while (kotlinx.coroutines.currentCoroutineContext().isActive && System.currentTimeMillis() - gatherStart < 1_100L) {
            if (pc.iceGatheringState() == PeerConnection.IceGatheringState.COMPLETE) break
            if (localCandidates.any { it.sdp.contains("srflx") }) {
                delay(180L)
                break
            }
            delay(80L)
        }

        val finalOfferSdp = pc.localDescription?.description ?: offer.description
        val writeRes = relayClient.writeRtcOffer(
            deviceId = deviceId,
            sessionId = sessionId,
            offerSdp = finalOfferSdp,
            viewerCandidatesJson = RtcCandidateCodec.encode(localCandidates.toList())
        )
        if (writeRes.isFailure) {
            _rtcState.value = ViewerRtcState.FALLBACK
            return
        }

        // Long-poll for Host SDP answer + trickle candidates (~50ms wakeup, up to 14 seconds)
        var answerApplied = false
        var lastVersion = 0L
        val deadline = System.currentTimeMillis() + 14_000L
        while (kotlinx.coroutines.currentCoroutineContext().isActive && activeSessionId == sessionId && System.currentTimeMillis() < deadline) {
            if (_rtcState.value == ViewerRtcState.CONNECTED) {
                break
            }
            val pollRes = relayClient.fetchRtcSignal(
                deviceId = deviceId,
                afterRtcVersion = lastVersion,
                waitMs = 3_500L
            ).getOrNull()
            if (pollRes != null) {
                lastVersion = maxOf(lastVersion, pollRes.rtcVersion)
                val sig = pollRes.rtc
                if (sig != null && sig.sessionId == sessionId) {
                    if (!answerApplied && sig.state == "answered" && sig.answerSdp.isNotBlank()) {
                        val remoteAnswer = SessionDescription(SessionDescription.Type.ANSWER, sig.answerSdp)
                        val res = pc.setRemoteDescriptionSuspend(remoteAnswer)
                        if (res.isSuccess) {
                            answerApplied = true
                        }
                    }
                    if (answerApplied && sig.hostCandidatesJson.isNotBlank()) {
                        applyRemoteCandidates(pc, sig.hostCandidatesJson)
                    }
                }
            } else {
                delay(250L)
            }
        }

        // If still not connected after timeout, gracefully mark fallback so Cloud/LAN takes over cleanly
        if (activeSessionId == sessionId && _rtcState.value != ViewerRtcState.CONNECTED) {
            _rtcState.value = ViewerRtcState.FALLBACK
        }
    }

    private fun applyRemoteCandidates(pc: PeerConnection, rawJson: String) {
        val parsed = RtcCandidateCodec.decode(rawJson)
        for (c in parsed) {
            val key = "${c.sdpMid}|${c.sdpMLineIndex}|${c.sdp}"
            if (addedRemoteCandidateKeys.add(key)) {
                runCatching { pc.addIceCandidate(c) }
            }
        }
    }

    private fun scheduleViewerCandidateUpload(deviceId: String) {
        if (candidatePushJob?.isActive == true) return
        candidatePushJob = scope.launch(Dispatchers.IO) {
            delay(300L)
            val snapshot = synchronized(localCandidates) { localCandidates.toList() }
            if (snapshot.isNotEmpty() && activeDeviceId == deviceId) {
                relayClient.updateRtcViewerCandidates(deviceId, RtcCandidateCodec.encode(snapshot))
            }
        }
    }

    fun setSpeakerEnabled(enabled: Boolean) {
        _speakerEnabled.value = enabled
        runCatching { remoteAudioTrack?.setEnabled(enabled) }
        syncAudioRouting()
    }

    fun toggleSpeaker(): Boolean {
        val next = !_speakerEnabled.value
        setSpeakerEnabled(next)
        return next
    }

    /**
     * Toggles viewer microphone for two-way intercom.
     * If mic track wasn't attached yet (permission was just granted), reconnects cleanly with mic active.
     */
    fun setTalkEnabled(enabled: Boolean): Boolean {
        val devId = activeDeviceId ?: return false
        if (enabled && !_hasLocalMicAttached.value) {
            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMic) return false
            // Reconnect cleanly with SEND_RECV mic track attached and immediately enabled
            connect(devId, startTalkingImmediately = true)
            return true
        }
        _talkEnabled.value = enabled
        runCatching { localAudioTrack?.setEnabled(enabled) }
        syncAudioRouting()
        return true
    }

    private fun syncAudioRouting() {
        if (_speakerEnabled.value || _talkEnabled.value) {
            WebRtcAudioRouter.enableSpeakerphone(context)
        } else {
            WebRtcAudioRouter.restoreDefault(context)
        }
    }

    fun disconnect(notifyRemoteClose: Boolean = true) {
        val closingDevice = activeDeviceId
        connectJob?.cancel()
        connectJob = null
        candidatePushJob?.cancel()
        candidatePushJob = null

        val oldPc: PeerConnection?
        val oldATrack: AudioTrack?
        val oldASource: AudioSource?

        synchronized(lock) {
            oldPc = peerConnection
            oldATrack = localAudioTrack
            oldASource = localAudioSource
            peerConnection = null
            localAudioTrack = null
            localAudioSource = null
            remoteAudioTrack = null
        }

        activeDeviceId = null
        activeSessionId = ""
        _remoteVideoTrack.value = null
        _talkEnabled.value = false
        _hasLocalMicAttached.value = false
        _rtcState.value = ViewerRtcState.IDLE
        localCandidates.clear()
        addedRemoteCandidateKeys.clear()

        runCatching { oldATrack?.setEnabled(false) }
        runCatching { oldPc?.close() }
        runCatching { oldPc?.dispose() }
        runCatching { oldASource?.dispose() }
        WebRtcAudioRouter.restoreDefault(context)

        if (notifyRemoteClose && !closingDevice.isNullOrBlank()) {
            scope.launch(Dispatchers.IO) {
                relayClient.closeRtcSignal(closingDevice)
            }
        }
    }
}
