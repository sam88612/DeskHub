package com.deskhub.app.camera

import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.viewinterop.AndroidView
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

/**
 * Hardware-accelerated GPU SurfaceViewRenderer for rendering incoming 30 FPS WebRTC VideoTrack.
 */
@Composable
fun WebRtcVideoSurface(
    videoTrack: VideoTrack?,
    rotationDegrees: Int = 0,
    modifier: Modifier = Modifier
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
        modifier = modifier.graphicsLayer(rotationZ = rotationDegrees.toFloat()),
        factory = { ctx ->
            SurfaceViewRenderer(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                init(WebRtcRuntime.getEglBase().eglBaseContext, null)
                setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
                setEnableHardwareScaler(true)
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
