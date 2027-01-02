package com.deskhub.app.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.camera.core.ImageProxy
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.RtpParameters
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SessionDescription
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Host-side (old phone) WebRTC bridge:
 * - Accepts SDP offers from the owner's viewer via Firestore `rtc/active`
 * - Streams true 30 FPS H.264/VP8 video fed directly from CameraX ImageAnalysis
 * - Captures room microphone audio (hardware AEC + NS) and plays incoming Viewer intercom voice
 *   through the old phone's loudspeaker.
 */
class HostWebRtcBridge(
    private val context: Context,
    private val firebaseClient: CamFirebaseClient,
    private val scope: CoroutineScope,
    private val onConnectionStateChanged: (connected: Boolean, statusHint: String) -> Unit
) {
    private val lock = Any()
    private val isHandlingOffer = AtomicBoolean(false)
    private val lastFramePushedMs = AtomicLong(0L)

    @Volatile
    private var peerConnection: PeerConnection? = null

    @Volatile
    private var videoSource: VideoSource? = null

    @Volatile
    private var videoTrack: VideoTrack? = null

    @Volatile
    private var audioSource: AudioSource? = null

    @Volatile
    private var audioTrack: AudioTrack? = null

    @Volatile
    private var activeSessionId: String = ""

    @Volatile
    private var activeDeviceId: String = ""

    @Volatile
    var isConnected: Boolean = false
        private set

    @Volatile
    var isActive: Boolean = false
        private set

    private val localCandidates = Collections.synchronizedList(mutableListOf<IceCandidate>())
    private val addedRemoteCandidateKeys = Collections.synchronizedSet(mutableSetOf<String>())
    private var candidatePushJob: Job? = null
    private var disconnectCleanupJob: Job? = null

    fun wantsVideoFrame(): Boolean {
        val src = videoSource ?: return false
        if (!isActive || peerConnection == null) return false
        val now = System.currentTimeMillis()
        // Cap at ~30 FPS (31ms spacing) so encoder stays smooth and cool
        return (now - lastFramePushedMs.get()) >= 31L && src.capturerObserver != null
    }

    fun pushCameraFrame(proxy: ImageProxy) {
        val src = videoSource ?: return
        val observer = src.capturerObserver ?: return
        val now = System.currentTimeMillis()
        if ((now - lastFramePushedMs.get()) < 31L) return
        val frame = CameraXToWebRtcConverter.toVideoFrame(proxy) ?: return
        try {
            lastFramePushedMs.set(now)
            observer.onFrameCaptured(frame)
        } finally {
            frame.release()
        }
    }

    suspend fun pollAndHandleSignaling(deviceId: String) {
        val signal = firebaseClient.fetchRtcSignal(deviceId).getOrNull() ?: return
        val now = System.currentTimeMillis()

        // Ignore stale signals older than 45 seconds when not already connected to them
        val ageMs = now - signal.updatedAtMs
        if (signal.state == "closed") {
            if (signal.sessionId == activeSessionId) {
                teardown("對端已結束即時語音影像連線")
            }
            return
        }

        if (signal.state == "offering" &&
            signal.sessionId.isNotBlank() &&
            signal.sessionId != activeSessionId &&
            signal.offerSdp.isNotBlank() &&
            ageMs in -15_000L..45_000L
        ) {
            if (isHandlingOffer.compareAndSet(false, true)) {
                try {
                    acceptIncomingOffer(deviceId, signal)
                } finally {
                    isHandlingOffer.set(false)
                }
            }
            return
        }

        // Apply any newly trickled viewer ICE candidates for the active session
        if (signal.sessionId == activeSessionId && peerConnection != null) {
            applyRemoteCandidates(signal.viewerCandidatesJson)
        }
    }

    private suspend fun acceptIncomingOffer(deviceId: String, signal: RtcSignalSession) {
        teardown(notify = false)
        activeDeviceId = deviceId
        activeSessionId = signal.sessionId
        isActive = true
        localCandidates.clear()
        addedRemoteCandidateKeys.clear()

        onConnectionStateChanged(false, "正在建立 WebRTC 30 FPS 加密連線...")

        val factory = runCatching { WebRtcRuntime.getFactory(context) }.getOrElse { err ->
            teardown("WebRTC 初始化失敗：${err.message}")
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
                scheduleHostCandidateUpload()
            }

            override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState) {
                when (newState) {
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED -> {
                        disconnectCleanupJob?.cancel()
                        isConnected = true
                        WebRtcAudioRouter.enableSpeakerphone(context)
                        onConnectionStateChanged(true, "WebRTC 30 FPS · 雙向語音已連線")
                    }
                    PeerConnection.IceConnectionState.DISCONNECTED -> {
                        isConnected = false
                        onConnectionStateChanged(false, "WebRTC 連線不穩，嘗試恢復中...")
                        disconnectCleanupJob?.cancel()
                        disconnectCleanupJob = scope.launch(Dispatchers.IO) {
                            delay(8_000L)
                            if (!isConnected && activeSessionId == signal.sessionId) {
                                teardown("WebRTC 已中斷")
                            }
                        }
                    }
                    PeerConnection.IceConnectionState.FAILED,
                    PeerConnection.IceConnectionState.CLOSED -> {
                        teardown("WebRTC 已中斷，待命重連")
                    }
                    else -> Unit
                }
            }

            override fun onTrack(transceiver: RtpTransceiver?) {
                val track = transceiver?.receiver?.track()
                if (track is AudioTrack) {
                    track.setEnabled(true)
                    WebRtcAudioRouter.enableSpeakerphone(context)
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
            teardown("無法建立 WebRTC PeerConnection")
            return
        }

        val vSource = factory.createVideoSource(false)
        val vTrack = factory.createVideoTrack("deskhub_cam_video", vSource).apply {
            setEnabled(true)
        }
        val videoSender = pc.addTrack(vTrack, listOf("deskhub_stream"))
        runCatching {
            val params = videoSender.parameters
            params.degradationPreference = RtpParameters.DegradationPreference.MAINTAIN_FRAMERATE
            params.encodings.forEach { enc ->
                enc.maxFramerate = 30
                enc.maxBitrateBps = 1_500_000
                enc.minBitrateBps = 250_000
            }
            videoSender.parameters = params
        }

        var aSource: AudioSource? = null
        var aTrack: AudioTrack? = null
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasMic) {
            aSource = factory.createAudioSource(WebRtcRuntime.buildAudioConstraints())
            aTrack = factory.createAudioTrack("deskhub_cam_audio", aSource).apply {
                setEnabled(true)
            }
            pc.addTrack(aTrack, listOf("deskhub_stream"))
        }

        synchronized(lock) {
            peerConnection = pc
            videoSource = vSource
            videoTrack = vTrack
            audioSource = aSource
            audioTrack = aTrack
        }

        val remoteOffer = SessionDescription(SessionDescription.Type.OFFER, signal.offerSdp)
        val setRemoteRes = pc.setRemoteDescriptionSuspend(remoteOffer)
        if (setRemoteRes.isFailure) {
            teardown("WebRTC Offer 套用失敗")
            return
        }

        applyRemoteCandidates(signal.viewerCandidatesJson)

        val answerRes = pc.createAnswerSuspend()
        val answer = answerRes.getOrElse {
            teardown("WebRTC Answer 建立失敗")
            return
        }
        val setLocalRes = pc.setLocalDescriptionSuspend(answer)
        if (setLocalRes.isFailure) {
            teardown("WebRTC LocalAnswer 設定失敗")
            return
        }

        // Briefly wait up to 900ms for STUN candidates to populate before writing answer
        val waitStart = System.currentTimeMillis()
        while (System.currentTimeMillis() - waitStart < 900L) {
            if (pc.iceGatheringState() == PeerConnection.IceGatheringState.COMPLETE) break
            if (localCandidates.any { it.sdp.contains("srflx") }) {
                delay(180L)
                break
            }
            delay(80L)
        }

        val finalSdp = pc.localDescription?.description ?: answer.description
        val candidatesJson = RtcCandidateCodec.encode(localCandidates.toList())
        firebaseClient.writeRtcAnswer(
            deviceId = deviceId,
            answerSdp = finalSdp,
            hostCandidatesJson = candidatesJson
        )
    }

    private fun applyRemoteCandidates(rawJson: String) {
        val pc = peerConnection ?: return
        val parsed = RtcCandidateCodec.decode(rawJson)
        for (c in parsed) {
            val key = "${c.sdpMid}|${c.sdpMLineIndex}|${c.sdp}"
            if (addedRemoteCandidateKeys.add(key)) {
                runCatching { pc.addIceCandidate(c) }
            }
        }
    }

    private fun scheduleHostCandidateUpload() {
        val devId = activeDeviceId
        if (devId.isBlank()) return
        if (candidatePushJob?.isActive == true) return
        candidatePushJob = scope.launch(Dispatchers.IO) {
            delay(350L)
            val snapshot = synchronized(localCandidates) { localCandidates.toList() }
            if (snapshot.isNotEmpty() && isActive) {
                firebaseClient.updateRtcHostCandidates(devId, RtcCandidateCodec.encode(snapshot))
            }
        }
    }

    fun teardown(reason: String = "", notify: Boolean = true) {
        candidatePushJob?.cancel()
        candidatePushJob = null
        disconnectCleanupJob?.cancel()
        disconnectCleanupJob = null

        val oldPc: PeerConnection?
        val oldVTrack: VideoTrack?
        val oldVSource: VideoSource?
        val oldATrack: AudioTrack?
        val oldASource: AudioSource?

        synchronized(lock) {
            oldPc = peerConnection
            oldVTrack = videoTrack
            oldVSource = videoSource
            oldATrack = audioTrack
            oldASource = audioSource
            peerConnection = null
            videoTrack = null
            videoSource = null
            audioTrack = null
            audioSource = null
        }

        isConnected = false
        isActive = false
        localCandidates.clear()
        addedRemoteCandidateKeys.clear()

        runCatching { oldVTrack?.setEnabled(false) }
        runCatching { oldATrack?.setEnabled(false) }
        runCatching { oldPc?.close() }
        runCatching { oldPc?.dispose() }
        runCatching { oldVSource?.dispose() }
        runCatching { oldASource?.dispose() }
        WebRtcAudioRouter.restoreDefault(context)

        if (notify && reason.isNotBlank()) {
            onConnectionStateChanged(false, reason)
        }
    }
}
