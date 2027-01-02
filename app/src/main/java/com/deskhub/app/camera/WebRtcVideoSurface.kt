package com.deskhub.app.camera

import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

/**
 * Hardware-accelerated GPU SurfaceViewRenderer for rendering incoming 30 FPS WebRTC VideoTrack.
 * Uses OpenGL SCALE_ASPECT_FIT (with hardware scaler disabled so SurfaceFlinger never caches
 * a stale horizontal crop when switching between portrait and landscape).
 */
@Composable
fun WebRtcVideoSurface(
    videoTrack: VideoTrack?,
    modifier: Modifier = Modifier,
    onVideoSizeChanged: (width: Int, height: Int) -> Unit = { _, _ -> }
) {
    val attachedTrack = remember { mutableStateOf<VideoTrack?>(null) }
    val rendererHolder = remember { mutableStateOf<SurfaceViewRenderer?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            val renderer = rendererHolder.value
            val prev = attachedTrack.value
            if (renderer != null) {
                runCatching { prev?.removeSink(renderer) }
                runCatching { renderer.release() }
            }
            attachedTrack.value = null
            rendererHolder.value = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            SurfaceViewRenderer(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                init(
                    WebRtcRuntime.getEglBase().eglBaseContext,
                    object : RendererCommon.RendererEvents {
                        override fun onFirstFrameRendered() {}

                        override fun onFrameResolutionChanged(
                            videoWidth: Int,
                            videoHeight: Int,
                            rotation: Int
                        ) {
                            val effectiveW = if (rotation % 180 != 0) videoHeight else videoWidth
                            val effectiveH = if (rotation % 180 != 0) videoWidth else videoHeight
                            if (effectiveW > 0 && effectiveH > 0) {
                                post {
                                    requestLayout()
                                    onVideoSizeChanged(effectiveW, effectiveH)
                                }
                            }
                        }
                    }
                )
                setScalingType(
                    RendererCommon.ScalingType.SCALE_ASPECT_FIT,
                    RendererCommon.ScalingType.SCALE_ASPECT_FIT
                )
                setEnableHardwareScaler(false)
                setMirror(false)
                setZOrderMediaOverlay(false)
                rendererHolder.value = this
            }
        },
        update = { renderer ->
            val current = attachedTrack.value
            if (current !== videoTrack) {
                runCatching { current?.removeSink(renderer) }
                if (videoTrack != null) {
                    runCatching { videoTrack.addSink(renderer) }
                }
                attachedTrack.value = videoTrack
            }
        }
    )
}
