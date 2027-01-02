package com.deskhub.app.camera

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.camera.core.ImageProxy
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.JavaI420Buffer
import org.webrtc.MediaConstraints
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.VideoFrame
import org.webrtc.YuvHelper
import org.webrtc.audio.JavaAudioDeviceModule
import java.nio.ByteBuffer
import kotlin.coroutines.resume

/**
 * Shared singleton WebRTC runtime (EglBase + PeerConnectionFactory with hardware codecs
 * and hardware Acoustic Echo Cancellation + Noise Suppression).
 */
object WebRtcRuntime {
    @Volatile
    private var initialized = false

    @Volatile
    private var sharedEglBase: EglBase? = null

    @Volatile
    private var sharedFactory: PeerConnectionFactory? = null

    private val lock = Any()

    fun getEglBase(): EglBase {
        sharedEglBase?.let { return it }
        synchronized(lock) {
            return sharedEglBase ?: EglBase.create().also { sharedEglBase = it }
        }
    }

    fun getFactory(context: Context): PeerConnectionFactory {
        sharedFactory?.let { return it }
        synchronized(lock) {
            sharedFactory?.let { return it }
            val appCtx = context.applicationContext
            if (!initialized) {
                PeerConnectionFactory.initialize(
                    PeerConnectionFactory.InitializationOptions.builder(appCtx)
                        .setEnableInternalTracer(false)
                        .createInitializationOptions()
                )
                initialized = true
            }
            val egl = getEglBase()
            val audioDeviceModule = JavaAudioDeviceModule.builder(appCtx)
                .setUseHardwareAcousticEchoCanceler(JavaAudioDeviceModule.isBuiltInAcousticEchoCancelerSupported())
                .setUseHardwareNoiseSuppressor(JavaAudioDeviceModule.isBuiltInNoiseSuppressorSupported())
                .createAudioDeviceModule()

            val encoderFactory = DefaultVideoEncoderFactory(egl.eglBaseContext, true, true)
            val decoderFactory = DefaultVideoDecoderFactory(egl.eglBaseContext)

            val factory = PeerConnectionFactory.builder()
                .setOptions(PeerConnectionFactory.Options())
                .setAudioDeviceModule(audioDeviceModule)
                .setVideoEncoderFactory(encoderFactory)
                .setVideoDecoderFactory(decoderFactory)
                .createPeerConnectionFactory()

            audioDeviceModule.release()
            sharedFactory = factory
            return factory
        }
    }

    fun buildIceServers(): List<PeerConnection.IceServer> = listOf(
        PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer()
    )

    fun buildAudioConstraints(): MediaConstraints = MediaConstraints().apply {
        mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
        mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
        mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
        mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
    }
}

/**
 * Routes WebRTC voice audio cleanly to loudspeaker (unless Bluetooth/wired headset is active)
 * so two-way intercom is clearly audible on both old and new phones.
 */
object WebRtcAudioRouter {
    fun enableSpeakerphone(context: Context) {
        runCatching {
            val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = am.availableCommunicationDevices
                val external = devices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                }
                val speaker = devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                val target = external ?: speaker
                if (target != null) {
                    am.setCommunicationDevice(target)
                }
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = true
            }
        }
    }

    fun restoreDefault(context: Context) {
        runCatching {
            val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = false
            }
            am.mode = AudioManager.MODE_NORMAL
        }
    }
}

/**
 * Converts a CameraX YUV_420_888 [ImageProxy] directly into a physically upright WebRTC [VideoFrame]
 * using native SIMD [YuvHelper.I420Rotate] so portrait stays true portrait and landscape stays true landscape.
 */
object CameraXToWebRtcConverter {
    fun toVideoFrame(proxy: ImageProxy): VideoFrame? {
        val planes = proxy.planes
        if (planes.size < 3) return null
        val width = proxy.width
        val height = proxy.height
        if (width <= 0 || height <= 0) return null

        val rawI420 = JavaI420Buffer.allocate(width, height)
        copyPlane(
            src = planes[0].buffer,
            srcRowStride = planes[0].rowStride,
            srcPixelStride = planes[0].pixelStride,
            dst = rawI420.dataY,
            dstRowStride = rawI420.strideY,
            width = width,
            height = height
        )

        val chromaWidth = (width + 1) / 2
        val chromaHeight = (height + 1) / 2
        copyPlane(
            src = planes[1].buffer,
            srcRowStride = planes[1].rowStride,
            srcPixelStride = planes[1].pixelStride,
            dst = rawI420.dataU,
            dstRowStride = rawI420.strideU,
            width = chromaWidth,
            height = chromaHeight
        )
        copyPlane(
            src = planes[2].buffer,
            srcRowStride = planes[2].rowStride,
            srcPixelStride = planes[2].pixelStride,
            dst = rawI420.dataV,
            dstRowStride = rawI420.strideV,
            width = chromaWidth,
            height = chromaHeight
        )

        val rotDeg = ((proxy.imageInfo.rotationDegrees % 360) + 360) % 360
        if (rotDeg == 0) {
            return VideoFrame(rawI420, 0, proxy.imageInfo.timestamp)
        }

        val outW = if (rotDeg == 90 || rotDeg == 270) height else width
        val outH = if (rotDeg == 90 || rotDeg == 270) width else height
        val rotatedI420 = JavaI420Buffer.allocate(outW, outH)
        YuvHelper.I420Rotate(
            rawI420.dataY, rawI420.strideY,
            rawI420.dataU, rawI420.strideU,
            rawI420.dataV, rawI420.strideV,
            rotatedI420.dataY, rotatedI420.strideY,
            rotatedI420.dataU, rotatedI420.strideU,
            rotatedI420.dataV, rotatedI420.strideV,
            width, height,
            rotDeg
        )
        rawI420.release()
        return VideoFrame(rotatedI420, 0, proxy.imageInfo.timestamp)
    }

    private fun copyPlane(
        src: ByteBuffer,
        srcRowStride: Int,
        srcPixelStride: Int,
        dst: ByteBuffer,
        dstRowStride: Int,
        width: Int,
        height: Int
    ) {
        val srcDup = src.duplicate()
        val dstDup = dst.duplicate()
        val srcLimit = srcDup.limit()

        if (srcPixelStride == 1) {
            val rowBytes = ByteArray(width)
            for (row in 0 until height) {
                val srcOffset = row * srcRowStride
                val available = (srcLimit - srcOffset).coerceAtMost(width)
                if (available <= 0) break
                srcDup.position(srcOffset)
                srcDup.get(rowBytes, 0, available)
                dstDup.position(row * dstRowStride)
                dstDup.put(rowBytes, 0, available)
            }
        } else {
            val rowBuf = ByteArray(width)
            for (row in 0 until height) {
                val rowBase = row * srcRowStride
                var col = 0
                while (col < width) {
                    val idx = rowBase + col * srcPixelStride
                    rowBuf[col] = if (idx < srcLimit) srcDup.get(idx) else 0
                    col++
                }
                dstDup.position(row * dstRowStride)
                dstDup.put(rowBuf, 0, width)
            }
        }
    }
}

object RtcCandidateCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(candidates: List<IceCandidate>): String {
        val arr = buildJsonArray {
            candidates.take(40).forEach { c ->
                add(
                    buildJsonObject {
                        put("sdpMid", JsonPrimitive(c.sdpMid ?: "0"))
                        put("sdpMLineIndex", JsonPrimitive(c.sdpMLineIndex))
                        put("sdp", JsonPrimitive(c.sdp))
                    }
                )
            }
        }
        return arr.toString().take(31_500)
    }

    fun decode(rawJson: String): List<IceCandidate> {
        if (rawJson.isBlank()) return emptyList()
        return runCatching {
            json.parseToJsonElement(rawJson).jsonArray.mapNotNull { elem ->
                val obj = elem.jsonObject
                val mid = obj["sdpMid"]?.jsonPrimitive?.content ?: "0"
                val mLine = obj["sdpMLineIndex"]?.jsonPrimitive?.intOrNull ?: 0
                val sdp = obj["sdp"]?.jsonPrimitive?.content.orEmpty()
                if (sdp.isBlank()) null else IceCandidate(mid, mLine, sdp)
            }
        }.getOrDefault(emptyList())
    }
}

suspend fun PeerConnection.createOfferSuspend(constraints: MediaConstraints = MediaConstraints()): Result<SessionDescription> =
    suspendCancellableCoroutine { cont ->
        createOffer(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription) {
                if (cont.isActive) cont.resume(Result.success(sdp))
            }

            override fun onCreateFailure(error: String?) {
                if (cont.isActive) cont.resume(Result.failure(IllegalStateException(error ?: "createOffer failed")))
            }

            override fun onSetSuccess() {}
            override fun onSetFailure(error: String?) {}
        }, constraints)
    }

suspend fun PeerConnection.createAnswerSuspend(constraints: MediaConstraints = MediaConstraints()): Result<SessionDescription> =
    suspendCancellableCoroutine { cont ->
        createAnswer(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription) {
                if (cont.isActive) cont.resume(Result.success(sdp))
            }

            override fun onCreateFailure(error: String?) {
                if (cont.isActive) cont.resume(Result.failure(IllegalStateException(error ?: "createAnswer failed")))
            }

            override fun onSetSuccess() {}
            override fun onSetFailure(error: String?) {}
        }, constraints)
    }

suspend fun PeerConnection.setLocalDescriptionSuspend(sdp: SessionDescription): Result<Unit> =
    suspendCancellableCoroutine { cont ->
        setLocalDescription(object : SdpObserver {
            override fun onSetSuccess() {
                if (cont.isActive) cont.resume(Result.success(Unit))
            }

            override fun onSetFailure(error: String?) {
                if (cont.isActive) cont.resume(Result.failure(IllegalStateException(error ?: "setLocalDescription failed")))
            }

            override fun onCreateSuccess(p0: SessionDescription?) {}
            override fun onCreateFailure(p0: String?) {}
        }, sdp)
    }

suspend fun PeerConnection.setRemoteDescriptionSuspend(sdp: SessionDescription): Result<Unit> =
    suspendCancellableCoroutine { cont ->
        setRemoteDescription(object : SdpObserver {
            override fun onSetSuccess() {
                if (cont.isActive) cont.resume(Result.success(Unit))
            }

            override fun onSetFailure(error: String?) {
                if (cont.isActive) cont.resume(Result.failure(IllegalStateException(error ?: "setRemoteDescription failed")))
            }

            override fun onCreateSuccess(p0: SessionDescription?) {}
            override fun onCreateFailure(p0: String?) {}
        }, sdp)
    }
