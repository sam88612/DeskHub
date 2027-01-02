package com.deskhub.app.camera

import android.app.Application
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

enum class StreamTransportMode {
    CONNECTING,
    WEBRTC_30FPS,
    LAN_DIRECT,
    CLOUD_TURBO
}

data class CamUiState(
    val session: CamAuthSession = CamAuthSession(),
    val role: CamDeviceRole = CamDeviceRole.CAMERA,
    val deviceId: String = "",
    val deviceName: String = "",
    val devices: List<CloudCameraDevice> = emptyList(),
    val selectedDeviceId: String? = null,
    val remoteFrameJpeg: ByteArray? = null,
    val remoteFrameSeq: Long = 0L,
    val transportMode: StreamTransportMode = StreamTransportMode.CONNECTING,
    val rtcState: ViewerRtcState = ViewerRtcState.IDLE,
    val speakerEnabled: Boolean = false,
    val talkEnabled: Boolean = false,
    val lanDirectEnabled: Boolean = true,
    val monitorNotificationEnabled: Boolean = false,
    val viewerRotationDegrees: Int = 0,
    val captures: List<CloudMediaCapture> = emptyList(),
    val isLoadingDevices: Boolean = false,
    val isSendingCommand: Boolean = false,
    val toastMessage: String? = null,
    val errorMessage: String? = null
)

class CamMonitorViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val sessionStore = CamSessionStore(appContext)
    private val firebaseClient = CamFirebaseClient(sessionStore)
    private val relayClient = CamRelayClient(firebaseClient)
    private val viewerRtc = ViewerWebRtcController(appContext, relayClient, viewModelScope)
    private val lanHttpClient = OkHttpClient.Builder()
        .connectTimeout(1500, TimeUnit.MILLISECONDS)
        .readTimeout(4500, TimeUnit.MILLISECONDS)
        .build()

    val hostRuntime: StateFlow<CameraHostRuntimeState> = CameraMonitorStateHolder.state
    val remoteVideoTrack: StateFlow<org.webrtc.VideoTrack?> = viewerRtc.remoteVideoTrack

    private val _uiState = MutableStateFlow(
        CamUiState(
            session = sessionStore.loadSession(),
            role = sessionStore.getPreferredRole(),
            deviceId = sessionStore.getOrCreateDeviceId(),
            deviceName = sessionStore.getDeviceName(),
            lanDirectEnabled = sessionStore.isLanDirectEnabled(),
            monitorNotificationEnabled = sessionStore.isMonitorNotificationEnabled()
        )
    )
    val uiState: StateFlow<CamUiState> = _uiState.asStateFlow()

    private var viewerStreamJob: Job? = null
    private var heartbeatJob: Job? = null
    private var lastRtcDeviceId: String? = null
    private val localFrameCounter = AtomicLong(0L)

    init {
        viewModelScope.launch {
            viewerRtc.rtcState.collect { st ->
                _uiState.update { cur ->
                    val nextMode = when (st) {
                        ViewerRtcState.CONNECTED -> StreamTransportMode.WEBRTC_30FPS
                        ViewerRtcState.CONNECTING -> if (cur.remoteFrameJpeg == null) StreamTransportMode.CONNECTING else cur.transportMode
                        else -> if (cur.transportMode == StreamTransportMode.WEBRTC_30FPS) StreamTransportMode.CLOUD_TURBO else cur.transportMode
                    }
                    cur.copy(rtcState = st, transportMode = nextMode)
                }
            }
        }
        viewModelScope.launch {
            viewerRtc.speakerEnabled.collect { enabled ->
                _uiState.update { it.copy(speakerEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            viewerRtc.talkEnabled.collect { talking ->
                _uiState.update { it.copy(talkEnabled = talking) }
            }
        }
    }

    fun toggleViewerSpeaker() {
        val enabled = viewerRtc.toggleSpeaker()
        _uiState.update {
            it.copy(toastMessage = if (enabled) "已開啟現場聲音（聽取備用機聲音）" else "已靜音現場聲音")
        }
    }

    fun setViewerTalkEnabled(enabled: Boolean): Boolean {
        val ok = viewerRtc.setTalkEnabled(enabled)
        if (ok) {
            _uiState.update {
                it.copy(
                    toastMessage = if (enabled) "對講中：正在向備用機廣播語音" else "已關閉對講麥克風"
                )
            }
        }
        return ok
    }

    fun reconnectWebRtc() {
        val sel = _uiState.value.selectedDeviceId ?: return
        lastRtcDeviceId = sel
        viewerRtc.connect(sel, startTalkingImmediately = _uiState.value.talkEnabled)
        _uiState.update { it.copy(toastMessage = "正在重新建立 WebRTC 30 FPS ＋ 語音連線...") }
    }

    fun setRole(role: CamDeviceRole) {
        sessionStore.setPreferredRole(role)
        _uiState.update { it.copy(role = role, errorMessage = null) }
        if (role == CamDeviceRole.VIEWER && _uiState.value.session.isSignedIn) {
            refreshDevices()
            startViewerStreaming()
        } else {
            stopViewerStreaming()
        }
    }

    fun updateDeviceName(name: String) {
        sessionStore.setDeviceName(name)
        _uiState.update { it.copy(deviceName = name.take(80)) }
    }

    fun setLanDirectEnabled(enabled: Boolean) {
        sessionStore.setLanDirectEnabled(enabled)
        _uiState.update {
            it.copy(
                lanDirectEnabled = enabled,
                toastMessage = if (enabled) "已開啟同 Wi-Fi 區網備援直連" else "已關閉區網 HTTP，僅走加密 WebRTC / HTTPS 雲端"
            )
        }
        if (_uiState.value.role == CamDeviceRole.VIEWER && _uiState.value.session.isSignedIn) {
            stopViewerStreaming()
            startViewerStreaming()
        }
    }

    fun setMonitorNotificationEnabled(enabled: Boolean) {
        sessionStore.setMonitorNotificationEnabled(enabled)
        _uiState.update {
            it.copy(
                monitorNotificationEnabled = enabled,
                toastMessage = if (enabled) "已開啟鏡頭運作通知提醒" else "已切換為靜音最小化背景運作"
            )
        }
        if (hostRuntime.value.running) {
            CameraMonitorService.sendAction(appContext, CameraMonitorService.ACTION_REFRESH_NOTIFICATION)
        }
    }

    fun rotateViewerPreview() {
        _uiState.update { it.copy(viewerRotationDegrees = (it.viewerRotationDegrees + 90) % 360) }
    }

    fun handleAuthRedirect(uri: Uri): Boolean {
        if (uri.scheme != "deskhubcam") return false
        val parsed = CamSessionStore.parseAuthDeepLink(uri.toString())
        if (parsed == null) {
            _uiState.update { it.copy(errorMessage = "Google 登入資料解析失敗，請再試一次") }
            return true
        }
        sessionStore.saveSession(parsed)
        _uiState.update {
            it.copy(
                session = parsed,
                errorMessage = null,
                toastMessage = "已登入 Google 帳號：${parsed.email.ifBlank { parsed.displayName }}"
            )
        }
        viewModelScope.launch {
            if (_uiState.value.role == CamDeviceRole.VIEWER) {
                refreshDevices()
                startViewerStreaming()
            }
        }
        return true
    }

    fun signOut() {
        stopCameraHost()
        stopViewerStreaming()
        sessionStore.clearSession()
        _uiState.update {
            it.copy(
                session = CamAuthSession(),
                devices = emptyList(),
                selectedDeviceId = null,
                remoteFrameJpeg = null,
                remoteFrameSeq = 0L,
                captures = emptyList(),
                errorMessage = null,
                toastMessage = "已登出 Google 帳號"
            )
        }
    }

    fun startCameraHost() {
        if (!_uiState.value.session.isSignedIn) {
            _uiState.update { it.copy(errorMessage = "請先登入 Google 帳號再啟動監視器") }
            return
        }
        CameraMonitorService.start(appContext)
    }

    fun stopCameraHost() {
        CameraMonitorService.sendAction(appContext, CameraMonitorService.ACTION_STOP)
    }

    fun localTakePhoto() = CameraMonitorService.sendAction(appContext, CameraMonitorService.ACTION_TAKE_PHOTO)
    fun localToggleRecord() = CameraMonitorService.sendAction(appContext, CameraMonitorService.ACTION_TOGGLE_RECORD)
    fun localSwitchCamera() = CameraMonitorService.sendAction(appContext, CameraMonitorService.ACTION_SWITCH_CAMERA)
    fun localToggleTorch() = CameraMonitorService.sendAction(appContext, CameraMonitorService.ACTION_TOGGLE_TORCH)

    fun onViewerScreenVisible(visible: Boolean) {
        if (visible && _uiState.value.role == CamDeviceRole.VIEWER && _uiState.value.session.isSignedIn) {
            refreshDevices()
            startViewerStreaming()
        } else {
            stopViewerStreaming()
        }
    }

    fun selectDevice(deviceId: String) {
        _uiState.update {
            it.copy(
                selectedDeviceId = deviceId,
                remoteFrameJpeg = null,
                remoteFrameSeq = 0L,
                transportMode = StreamTransportMode.CONNECTING,
                viewerRotationDegrees = 0,
                errorMessage = null
            )
        }
        stopViewerStreaming()
        startViewerStreaming()
        viewModelScope.launch {
            relayClient.pingViewer(deviceId)
            loadCaptures(deviceId)
        }
    }

    fun refreshDevices() {
        if (!_uiState.value.session.isSignedIn) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingDevices = true) }
            relayClient.listDevices()
                .onSuccess { list ->
                    val currentSel = _uiState.value.selectedDeviceId
                    val nextSel = if (currentSel != null && list.any { it.deviceId == currentSel }) {
                        currentSel
                    } else {
                        list.firstOrNull()?.deviceId
                    }
                    _uiState.update {
                        it.copy(
                            devices = list,
                            selectedDeviceId = nextSel,
                            isLoadingDevices = false,
                            errorMessage = null
                        )
                    }
                    if (nextSel != null) {
                        relayClient.pingViewer(nextSel)
                        loadCaptures(nextSel)
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingDevices = false,
                            errorMessage = "讀取鏡頭清單失敗：${err.message}"
                        )
                    }
                }
        }
    }

    fun sendRemoteCommand(action: String, label: String) {
        val targetId = _uiState.value.selectedDeviceId ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSendingCommand = true, errorMessage = null) }
            relayClient.sendCommand(targetId, action)
                .onSuccess {
                    if (action == "PAUSE_CAMERA") {
                        viewerRtc.disconnect(notifyRemoteClose = true)
                        lastRtcDeviceId = null
                        _uiState.update { cur ->
                            cur.copy(
                                isSendingCommand = false,
                                remoteFrameJpeg = null,
                                talkEnabled = false,
                                devices = cur.devices.map { d ->
                                    if (d.deviceId == targetId) d.copy(cameraPaused = true, torchOn = false, isRecording = false) else d
                                },
                                toastMessage = "已關閉遠端鏡頭（隱私休眠中）"
                            )
                        }
                        delay(600L)
                        refreshDevices()
                    } else if (action == "RESUME_CAMERA") {
                        lastRtcDeviceId = null
                        _uiState.update { cur ->
                            cur.copy(
                                isSendingCommand = false,
                                devices = cur.devices.map { d ->
                                    if (d.deviceId == targetId) d.copy(cameraPaused = false) else d
                                },
                                toastMessage = "正在遠端開啟上次使用的鏡頭..."
                            )
                        }
                        // Instant Cloud Run long-poll wakes host in < 100ms, so 450ms is plenty for CameraX rebind!
                        delay(450L)
                        refreshDevices()
                        viewerRtc.connect(targetId, startTalkingImmediately = false)
                        lastRtcDeviceId = targetId
                    } else {
                        _uiState.update {
                            it.copy(
                                isSendingCommand = false,
                                toastMessage = "已送出「$label」指令"
                            )
                        }
                        if (action == "TAKE_PHOTO" || action == "STOP_RECORD") {
                            delay(1400L)
                            loadCaptures(targetId)
                            refreshDevices()
                        } else if (action == "TOGGLE_TORCH" || action == "SWITCH_CAMERA" || action == "START_RECORD") {
                            delay(450L)
                            refreshDevices()
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSendingCommand = false,
                            errorMessage = "送出指令失敗：${err.message}"
                        )
                    }
                }
        }
    }

    fun deleteCapture(captureId: String) {
        val targetId = _uiState.value.selectedDeviceId ?: return
        viewModelScope.launch {
            firebaseClient.deleteCapture(targetId, captureId)
                .onSuccess { loadCaptures(targetId) }
                .onFailure { err -> _uiState.update { it.copy(errorMessage = "刪除失敗：${err.message}") } }
        }
    }

    fun deleteDevice(deviceId: String) {
        viewModelScope.launch {
            relayClient.deleteDevice(deviceId)
                .onSuccess {
                    _uiState.update { it.copy(toastMessage = "已移除裝置紀錄") }
                    refreshDevices()
                }
                .onFailure { err -> _uiState.update { it.copy(errorMessage = "移除裝置失敗：${err.message}") } }
        }
    }

    fun saveCapturePhotoToGallery(capture: CloudMediaCapture) {
        val b64 = capture.thumbnailBase64 ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val fileName = "DeskHubCam_Remote_$ts.jpg"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                        put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/DeskHubCam")
                    }
                    val uri = appContext.contentResolver.insert(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        values
                    ) ?: error("無法建立相簿檔案")
                    appContext.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                } else {
                    val dir = File(
                        appContext.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                        "DeskHubCam"
                    ).apply { mkdirs() }
                    File(dir, fileName).writeBytes(bytes)
                }
            }.onSuccess {
                _uiState.update { it.copy(toastMessage = "已存到本機相簿：Pictures/DeskHubCam") }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = "儲存相片失敗：${err.message}") }
            }
        }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    private suspend fun loadCaptures(deviceId: String) {
        // Best-effort Firestore history load; never surface transient quota errors onto live view
        firebaseClient.listCaptures(deviceId).onSuccess { list ->
            _uiState.update { it.copy(captures = list) }
        }
    }

    private fun startViewerStreaming() {
        if (viewerStreamJob?.isActive == true) return

        heartbeatJob?.cancel()
        heartbeatJob = viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                val sel = _uiState.value.selectedDeviceId
                if (sel != null) {
                    relayClient.pingViewer(sel)
                    relayClient.listDevices().onSuccess { list ->
                        _uiState.update { it.copy(devices = list) }
                    }
                }
                delay(7_000L)
            }
        }

        viewerStreamJob = viewModelScope.launch(Dispatchers.IO) {
            var lastCloudSeq = 0L
            var lastLanAttemptMs = 0L

            while (isActive) {
                val selId = _uiState.value.selectedDeviceId
                val device = _uiState.value.devices.firstOrNull { it.deviceId == selId }
                if (selId == null || device == null) {
                    delay(350L)
                    continue
                }

                if (device.cameraPaused) {
                    if (viewerRtc.rtcState.value != ViewerRtcState.IDLE) {
                        viewerRtc.disconnect(notifyRemoteClose = false)
                        lastRtcDeviceId = null
                    }
                    if (_uiState.value.remoteFrameJpeg != null) {
                        _uiState.update { it.copy(remoteFrameJpeg = null, talkEnabled = false) }
                    }
                    delay(500L)
                    continue
                }

                // 0. Auto-establish encrypted WebRTC 30 FPS + Live Audio + Two-Way Intercom across 4G/5G/Wi-Fi
                if (device.isEffectivelyOnline() && lastRtcDeviceId != selId) {
                    lastRtcDeviceId = selId
                    viewerRtc.connect(selId, startTalkingImmediately = _uiState.value.talkEnabled)
                }

                // When WebRTC 30 FPS is live, pause fallback JPEG/LAN polling to save battery & mobile data!
                if (viewerRtc.rtcState.value == ViewerRtcState.CONNECTED) {
                    delay(450L)
                    continue
                }

                // 1. Try high-speed LAN MJPEG direct stream if enabled & same Wi-Fi (re-attempt every 20s if failed)
                val lanUrl = device.lanStreamUrl
                if (_uiState.value.lanDirectEnabled &&
                    lanUrl.isNotBlank() &&
                    device.isEffectivelyOnline() &&
                    (System.currentTimeMillis() - lastLanAttemptMs) > 20_000L
                ) {
                    lastLanAttemptMs = System.currentTimeMillis()
                    val streamedOverLan = runLanMjpegLoop(lanUrl) { jpegBytes ->
                        if (viewerRtc.rtcState.value == ViewerRtcState.CONNECTED) return@runLanMjpegLoop
                        val nextSeq = localFrameCounter.incrementAndGet()
                        _uiState.update {
                            it.copy(
                                remoteFrameJpeg = jpegBytes,
                                remoteFrameSeq = nextSeq,
                                transportMode = if (it.rtcState == ViewerRtcState.CONNECTED) {
                                    StreamTransportMode.WEBRTC_30FPS
                                } else {
                                    StreamTransportMode.LAN_DIRECT
                                }
                            )
                        }
                    }
                    if (streamedOverLan) {
                        lastLanAttemptMs = System.currentTimeMillis() - 18_000L
                        continue
                    }
                }

                // 2. Fallback: Cloud Run Binary HTTPS Long-Poll Stream (~8-12 FPS, 0 Firestore quota!)
                _uiState.update {
                    if (it.rtcState != ViewerRtcState.CONNECTED && it.transportMode != StreamTransportMode.CLOUD_TURBO) {
                        it.copy(transportMode = StreamTransportMode.CLOUD_TURBO)
                    } else it
                }
                relayClient.fetchLiveFrameBytes(selId, afterSeq = lastCloudSeq, waitMs = 3_000L)
                    .onSuccess { frame ->
                        if (frame != null && viewerRtc.rtcState.value != ViewerRtcState.CONNECTED) {
                            lastCloudSeq = frame.seq
                            val nextSeq = localFrameCounter.incrementAndGet()
                            _uiState.update {
                                it.copy(
                                    remoteFrameJpeg = frame.jpegBytes,
                                    remoteFrameSeq = nextSeq,
                                    transportMode = if (it.rtcState == ViewerRtcState.CONNECTED) {
                                        StreamTransportMode.WEBRTC_30FPS
                                    } else {
                                        StreamTransportMode.CLOUD_TURBO
                                    }
                                )
                            }
                        }
                    }
                    .onFailure {
                        delay(400L)
                    }
            }
        }
    }

    private fun runLanMjpegLoop(
        url: String,
        onFrame: (ByteArray) -> Unit
    ): Boolean {
        var receivedAny = false
        val req = Request.Builder().url(url).get().build()
        val call = lanHttpClient.newCall(req)
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) return false
                val input = BufferedInputStream(resp.body?.byteStream() ?: return false, 32 * 1024)
                while (viewerStreamJob?.isActive == true && viewerRtc.rtcState.value != ViewerRtcState.CONNECTED) {
                    val contentLength = readPartContentLength(input) ?: break
                    if (contentLength <= 0 || contentLength > 600_000) break
                    val buf = ByteArray(contentLength)
                    var offset = 0
                    while (offset < contentLength) {
                        val read = input.read(buf, offset, contentLength - offset)
                        if (read == -1) return receivedAny
                        offset += read
                    }
                    receivedAny = true
                    onFrame(buf)
                }
            }
        } catch (_: Throwable) {
            // Unreachable (outside Wi-Fi) or cancelled
        } finally {
            call.cancel()
        }
        return receivedAny
    }

    private fun readPartContentLength(input: BufferedInputStream): Int? {
        var contentLength = -1
        while (true) {
            val line = readAsciiLine(input) ?: return null
            if (line.isEmpty()) {
                if (contentLength > 0) return contentLength
                continue
            }
            if (line.startsWith("Content-Length:", ignoreCase = true)) {
                contentLength = line.substringAfter(':').trim().toIntOrNull() ?: -1
            }
        }
    }

    private fun readAsciiLine(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream(64)
        while (true) {
            val b = input.read()
            if (b == -1) return if (out.size() == 0) null else out.toString("ISO-8859-1")
            if (b == '\n'.code) break
            if (b != '\r'.code) out.write(b)
        }
        return out.toString("ISO-8859-1")
    }

    private fun stopViewerStreaming() {
        viewerStreamJob?.cancel()
        viewerStreamJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        lastRtcDeviceId = null
        viewerRtc.disconnect(notifyRemoteClose = true)
    }

    override fun onCleared() {
        stopViewerStreaming()
        super.onCleared()
    }
}
