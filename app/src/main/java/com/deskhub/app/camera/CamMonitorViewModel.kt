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
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CamUiState(
    val session: CamAuthSession = CamAuthSession(),
    val role: CamDeviceRole = CamDeviceRole.CAMERA,
    val deviceId: String = "",
    val deviceName: String = "",
    val devices: List<CloudCameraDevice> = emptyList(),
    val selectedDeviceId: String? = null,
    val remoteFrame: CloudLiveFrame? = null,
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

    val hostRuntime: StateFlow<CameraHostRuntimeState> = CameraMonitorStateHolder.state

    private val _uiState = MutableStateFlow(
        CamUiState(
            session = sessionStore.loadSession(),
            role = sessionStore.getPreferredRole(),
            deviceId = sessionStore.getOrCreateDeviceId(),
            deviceName = sessionStore.getDeviceName()
        )
    )
    val uiState: StateFlow<CamUiState> = _uiState.asStateFlow()

    private var viewerPollingJob: Job? = null
    private var heartbeatJob: Job? = null

    fun setRole(role: CamDeviceRole) {
        sessionStore.setPreferredRole(role)
        _uiState.update { it.copy(role = role, errorMessage = null) }
        if (role == CamDeviceRole.VIEWER && _uiState.value.session.isSignedIn) {
            refreshDevices()
            startViewerPolling()
        } else {
            stopViewerPolling()
        }
    }

    fun updateDeviceName(name: String) {
        sessionStore.setDeviceName(name)
        _uiState.update { it.copy(deviceName = name.take(80)) }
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
            firebaseClient.upsertUserProfile()
            if (_uiState.value.role == CamDeviceRole.VIEWER) {
                refreshDevices()
                startViewerPolling()
            }
        }
        return true
    }

    fun signOut() {
        stopCameraHost()
        stopViewerPolling()
        sessionStore.clearSession()
        _uiState.update {
            it.copy(
                session = CamAuthSession(),
                devices = emptyList(),
                selectedDeviceId = null,
                remoteFrame = null,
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
            startViewerPolling()
        } else {
            stopViewerPolling()
        }
    }

    fun selectDevice(deviceId: String) {
        _uiState.update { it.copy(selectedDeviceId = deviceId, remoteFrame = null, errorMessage = null) }
        viewModelScope.launch {
            firebaseClient.pingViewerActive(deviceId)
            loadCaptures(deviceId)
        }
    }

    fun refreshDevices() {
        if (!_uiState.value.session.isSignedIn) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingDevices = true) }
            firebaseClient.listDevices()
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
                        firebaseClient.pingViewerActive(nextSel)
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
            firebaseClient.sendRemoteCommand(targetId, action)
                .onSuccess {
                    firebaseClient.pingViewerActive(targetId)
                    _uiState.update {
                        it.copy(
                            isSendingCommand = false,
                            toastMessage = "已送出「$label」指令"
                        )
                    }
                    if (action == "TAKE_PHOTO" || action == "STOP_RECORD") {
                        delay(1800L)
                        loadCaptures(targetId)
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
            firebaseClient.deleteDevice(deviceId)
                .onSuccess {
                    _uiState.update { it.copy(toastMessage = "已移除雲端裝置紀錄") }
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
                _uiState.update { it.copy(toastMessage = "已將遠端照片儲存至相簿 Pictures/DeskHubCam") }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = "儲存相片失敗：${err.message}") }
            }
        }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    private suspend fun loadCaptures(deviceId: String) {
        firebaseClient.listCaptures(deviceId).onSuccess { list ->
            _uiState.update { it.copy(captures = list) }
        }
    }

    private fun startViewerPolling() {
        if (viewerPollingJob?.isActive == true) return

        heartbeatJob?.cancel()
        heartbeatJob = viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                val sel = _uiState.value.selectedDeviceId
                if (sel != null) {
                    firebaseClient.pingViewerActive(sel)
                    firebaseClient.listDevices().onSuccess { list ->
                        _uiState.update { it.copy(devices = list) }
                    }
                    firebaseClient.listCaptures(sel).onSuccess { caps ->
                        _uiState.update { it.copy(captures = caps) }
                    }
                }
                delay(7_500L)
            }
        }

        viewerPollingJob = viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                val sel = _uiState.value.selectedDeviceId
                if (sel != null) {
                    firebaseClient.fetchLiveFrame(sel).onSuccess { frame ->
                        if (frame != null) {
                            _uiState.update { state ->
                                if (state.remoteFrame?.seq != frame.seq) {
                                    state.copy(remoteFrame = frame)
                                } else {
                                    state
                                }
                            }
                        }
                    }
                }
                delay(650L)
            }
        }
    }

    private fun stopViewerPolling() {
        viewerPollingJob?.cancel()
        viewerPollingJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
    }

    override fun onCleared() {
        stopViewerPolling()
        super.onCleared()
    }
}
