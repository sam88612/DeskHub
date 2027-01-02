package com.deskhub.app.camera

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.util.Size
import android.view.OrientationEventListener
import android.view.Surface
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.deskhub.app.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

data class CameraHostRuntimeState(
    val running: Boolean = false,
    val cameraReady: Boolean = false,
    val cameraPaused: Boolean = false,
    val viewerWatching: Boolean = false,
    val lanClientConnected: Boolean = false,
    val rtcConnected: Boolean = false,
    val isRecording: Boolean = false,
    val recordingDurationSec: Int = 0,
    val lensFacing: String = "back",
    val torchOn: Boolean = false,
    val framesUploaded: Long = 0L,
    val lastStatusMessage: String = "尚未啟動監視器",
    val lastError: String = "",
    val latestLocalPreviewJpeg: ByteArray? = null
)

object CameraMonitorStateHolder {
    private val _state = MutableStateFlow(CameraHostRuntimeState())
    val state: StateFlow<CameraHostRuntimeState> = _state.asStateFlow()

    internal fun update(transform: (CameraHostRuntimeState) -> CameraHostRuntimeState) {
        _state.update(transform)
    }
}

class CameraMonitorService : LifecycleService() {

    private lateinit var sessionStore: CamSessionStore
    private lateinit var firebaseClient: CamFirebaseClient
    private lateinit var rtcBridge: HostWebRtcBridge
    private lateinit var cameraExecutor: ExecutorService
    private val lanServer = LocalLanMjpegServer()

    private var orientationListener: OrientationEventListener? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var boundCamera: Camera? = null
    private var imageAnalysis: ImageAnalysis? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var activeRecordingPath: String = ""

    private var syncJob: Job? = null
    private var rtcSignalJob: Job? = null
    private val frameUploadInFlight = AtomicBoolean(false)
    private val lastCloudFrameSentAtMs = AtomicLong(0L)
    private val lastLanFrameSentAtMs = AtomicLong(0L)
    private val lastLocalPreviewAtMs = AtomicLong(0L)
    private val frameSeq = AtomicLong(0L)
    private val forceOneShotFrame = AtomicBoolean(true)

    @Volatile
    private var currentTargetRotation: Int = Surface.ROTATION_0

    @Volatile
    private var currentLensFacing: String = "back"

    @Volatile
    private var currentTorchOn: Boolean = false

    @Volatile
    private var isCameraPaused: Boolean = false

    @Volatile
    private var viewerActiveUntilMs: Long = 0L

    @Volatile
    private var recordingDurationSec: Int = 0

    override fun onCreate() {
        super.onCreate()
        sessionStore = CamSessionStore(applicationContext)
        firebaseClient = CamFirebaseClient(sessionStore)
        rtcBridge = HostWebRtcBridge(
            context = applicationContext,
            firebaseClient = firebaseClient,
            scope = lifecycleScope,
            onConnectionStateChanged = { connected, statusHint ->
                CameraMonitorStateHolder.update { s ->
                    s.copy(
                        rtcConnected = connected,
                        viewerWatching = connected || s.lanClientConnected || viewerActiveUntilMs > System.currentTimeMillis(),
                        lastStatusMessage = statusHint
                    )
                }
                updateNotification(statusHint)
            }
        )
        cameraExecutor = Executors.newSingleThreadExecutor()
        createNotificationChannel()
        setupOrientationListener()
    }

    private fun setupOrientationListener() {
        currentTargetRotation = readCurrentDisplayRotation()
        val listener = object : OrientationEventListener(applicationContext) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                val nextRotation = when (orientation) {
                    in 45..134 -> Surface.ROTATION_270
                    in 135..224 -> Surface.ROTATION_180
                    in 225..314 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
                if (nextRotation != currentTargetRotation) {
                    currentTargetRotation = nextRotation
                    imageAnalysis?.targetRotation = nextRotation
                    imageCapture?.targetRotation = nextRotation
                    if (activeRecording == null) {
                        videoCapture?.targetRotation = nextRotation
                    }
                    forceOneShotFrame.set(true)
                }
            }
        }
        if (listener.canDetectOrientation()) {
            listener.enable()
            orientationListener = listener
        }
    }

    private fun readCurrentDisplayRotation(): Int {
        return runCatching {
            val dm = getSystemService(Context.DISPLAY_SERVICE) as? android.hardware.display.DisplayManager
            dm?.getDisplay(android.view.Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        }.getOrDefault(Surface.ROTATION_0)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> {
                stopMonitorAndSelf()
                return START_NOT_STICKY
            }
            ACTION_TAKE_PHOTO -> {
                lifecycleScope.launch { executeTakePhoto(remoteCommandId = null) }
                return START_STICKY
            }
            ACTION_TOGGLE_RECORD -> {
                lifecycleScope.launch {
                    if (activeRecording != null) {
                        executeStopRecording(remoteCommandId = null)
                    } else {
                        executeStartRecording(remoteCommandId = null)
                    }
                }
                return START_STICKY
            }
            ACTION_SWITCH_CAMERA -> {
                lifecycleScope.launch { executeSwitchCamera(remoteCommandId = null) }
                return START_STICKY
            }
            ACTION_TOGGLE_TORCH -> {
                lifecycleScope.launch { executeToggleTorch(remoteCommandId = null) }
                return START_STICKY
            }
        }

        val hasCamera = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasCamera) {
            CameraMonitorStateHolder.update {
                it.copy(running = false, lastError = "缺少相機權限，請先允許相機權限")
            }
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundCompat()
        lanServer.start()
        CameraMonitorStateHolder.update {
            it.copy(
                running = true,
                lastError = "",
                lastStatusMessage = "正在初始化鏡頭與高速串流..."
            )
        }
        startCameraX()
        startCloudSyncLoop()
        return START_STICKY
    }

    private fun startForegroundCompat() {
        val notification = buildNotification("監視器待命中 · 等待遠端連線")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            val fgsType = if (hasMic) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            }
            startForeground(NOTIFICATION_ID, notification, fgsType)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startCameraX() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener(
            {
                runCatching {
                    cameraProvider = providerFuture.get()
                    bindCameraUseCases()
                }.onFailure { err ->
                    CameraMonitorStateHolder.update {
                        it.copy(
                            cameraReady = false,
                            lastError = "相機啟動失敗：${err.message}"
                        )
                    }
                }
            },
            ContextCompat.getMainExecutor(this)
        )
    }

    private fun bindCameraUseCases() {
        val provider = cameraProvider ?: return
        val selector = if (currentLensFacing == "front") {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }

        val resolutionSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    Size(960, 540),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                )
            )
            .build()

        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(resolutionSelector)
            .setTargetRotation(currentTargetRotation)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .apply {
                setAnalyzer(cameraExecutor) { proxy ->
                    handleAnalysisFrame(proxy)
                }
            }

        val capture = ImageCapture.Builder()
            .setTargetRotation(currentTargetRotation)
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()

        val recorder = Recorder.Builder()
            .setQualitySelector(
                QualitySelector.from(
                    Quality.HD,
                    FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                )
            )
            .build()
        val video = VideoCapture.Builder(recorder)
            .setTargetRotation(currentTargetRotation)
            .build()

        provider.unbindAll()
        val camera = try {
            provider.bindToLifecycle(this, selector, analysis, capture, video)
        } catch (_: Exception) {
            provider.unbindAll()
            provider.bindToLifecycle(this, selector, analysis, capture)
        }

        boundCamera = camera
        imageAnalysis = analysis
        imageCapture = capture
        videoCapture = video
        if (currentLensFacing == "front") {
            currentTorchOn = false
        } else if (currentTorchOn && camera.cameraInfo.hasFlashUnit()) {
            camera.cameraControl.enableTorch(true)
        }
        forceOneShotFrame.set(true)

        CameraMonitorStateHolder.update {
            it.copy(
                cameraReady = true,
                lensFacing = currentLensFacing,
                torchOn = currentTorchOn,
                lastError = "",
                lastStatusMessage = "監視器上線中（${if (currentLensFacing == "front") "前鏡頭" else "後鏡頭"}）"
            )
        }
    }

    private fun handleAnalysisFrame(proxy: ImageProxy) {
        try {
            if (isCameraPaused) return

            // 0. True 30 FPS direct YUV_420_888 -> WebRTC hardware encoder feed (zero JPEG overhead!)
            if (rtcBridge.wantsVideoFrame()) {
                rtcBridge.pushCameraFrame(proxy)
            }

            val now = System.currentTimeMillis()
            val rtcLive = rtcBridge.isConnected
            val lanWatching = lanServer.hasActiveClients
            val cloudWatching = viewerActiveUntilMs > now
            val wantOneShot = forceOneShotFrame.get()

            val needLanFrame = !rtcLive && lanWatching && (now - lastLanFrameSentAtMs.get()) >= 55L
            val needCloudFrame = !rtcLive && (cloudWatching || wantOneShot) &&
                !frameUploadInFlight.get() &&
                (wantOneShot || (now - lastCloudFrameSentAtMs.get()) >= 130L)
            val needLocalPreview = (now - lastLocalPreviewAtMs.get()) >= 400L

            if (!needLanFrame && !needCloudFrame && !needLocalPreview) {
                return
            }

            val rawBmp = proxy.toBitmap()
            val rotDeg = proxy.imageInfo.rotationDegrees

            // 1. High-speed LAN MJPEG stream (640px, quality 60, ~18 FPS) & local preview
            if (needLanFrame || needLocalPreview) {
                val lanBmp = rotateAndScaleBitmap(rawBmp, rotDeg, maxDim = 640)
                val lanOut = ByteArrayOutputStream()
                lanBmp.compress(Bitmap.CompressFormat.JPEG, 60, lanOut)
                val lanBytes = lanOut.toByteArray()
                if (lanBmp !== rawBmp) lanBmp.recycle()

                if (needLanFrame) {
                    lastLanFrameSentAtMs.set(now)
                    lanServer.publishFrame(lanBytes)
                }
                if (needLocalPreview) {
                    lastLocalPreviewAtMs.set(now)
                    CameraMonitorStateHolder.update {
                        it.copy(
                            viewerWatching = rtcLive || cloudWatching || lanWatching,
                            lanClientConnected = lanWatching,
                            rtcConnected = rtcLive,
                            latestLocalPreviewJpeg = lanBytes
                        )
                    }
                }
            }

            // 2. Cloud Turbo Stream fallback (lightweight 480px, quality 48, ~5-7 FPS across 4G/5G)
            // Skipped when WebRTC 30 FPS or LAN MJPEG is streaming (except one-shot refresh)
            val shouldPushCloud = needCloudFrame &&
                (!lanWatching || wantOneShot || (now - lastCloudFrameSentAtMs.get()) >= 1200L)

            if (shouldPushCloud && sessionStore.loadSession().isSignedIn && frameUploadInFlight.compareAndSet(false, true)) {
                val cloudBmp = rotateAndScaleBitmap(rawBmp, rotDeg, maxDim = 480)
                val cloudOut = ByteArrayOutputStream()
                cloudBmp.compress(Bitmap.CompressFormat.JPEG, 48, cloudOut)
                val cloudBytes = cloudOut.toByteArray()
                val cw = cloudBmp.width
                val ch = cloudBmp.height
                if (cloudBmp !== rawBmp) cloudBmp.recycle()

                forceOneShotFrame.set(false)
                lastCloudFrameSentAtMs.set(now)
                val seq = frameSeq.incrementAndGet()
                val b64 = Base64.encodeToString(cloudBytes, Base64.NO_WRAP)
                val deviceId = sessionStore.getOrCreateDeviceId()

                lifecycleScope.launch(Dispatchers.IO) {
                    try {
                        firebaseClient.uploadLiveFrame(
                            deviceId = deviceId,
                            frameBase64 = b64,
                            seq = seq,
                            width = cw,
                            height = ch,
                            lensFacing = currentLensFacing,
                            isRecording = activeRecording != null,
                            torchOn = currentTorchOn
                        ).onSuccess {
                            CameraMonitorStateHolder.update { s ->
                                s.copy(framesUploaded = seq, lastError = "")
                            }
                        }.onFailure { err ->
                            CameraMonitorStateHolder.update { s ->
                                s.copy(lastError = "串流上傳失敗：${err.message}")
                            }
                        }
                    } finally {
                        frameUploadInFlight.set(false)
                    }
                }
            }

            rawBmp.recycle()
        } catch (_: Throwable) {
            // Skip single bad frame safely
        } finally {
            proxy.close()
        }
    }

    private fun startCloudSyncLoop() {
        syncJob?.cancel()
        rtcSignalJob?.cancel()

        val deviceId = sessionStore.getOrCreateDeviceId()

        // Fast dedicated WebRTC signaling + remote command loop (~650ms active, ~1500ms idle)
        rtcSignalJob = lifecycleScope.launch(Dispatchers.IO) {
            while (isActive) {
                if (sessionStore.loadSession().isSignedIn) {
                    if (!isCameraPaused) {
                        runCatching { rtcBridge.pollAndHandleSignaling(deviceId) }
                    }
                    runCatching {
                        firebaseClient.fetchPendingCommands(deviceId).onSuccess { commands ->
                            for (cmd in commands) {
                                handleRemoteCommand(cmd)
                            }
                        }
                    }
                }
                val fast = !isCameraPaused && (rtcBridge.isActive || viewerActiveUntilMs > System.currentTimeMillis())
                delay(if (fast) 650L else 1400L)
            }
        }

        syncJob = lifecycleScope.launch(Dispatchers.IO) {
            firebaseClient.upsertUserProfile()

            while (isActive) {
                val viewerWatching = pushDeviceStateNow()
                delay(if (viewerWatching) 2000L else 3000L)
            }
        }
    }

    private suspend fun pushDeviceStateNow(): Boolean {
        if (!sessionStore.loadSession().isSignedIn) return false
        val deviceId = sessionStore.getOrCreateDeviceId()
        val now = System.currentTimeMillis()
        val paused = isCameraPaused
        val lanAllowed = !paused && sessionStore.isLanDirectEnabled()
        val currentLanUrl = if (lanAllowed) {
            if (lanServer.streamUrl.isBlank()) lanServer.start()
            lanServer.refreshLanUrl()
        } else {
            if (lanServer.streamUrl.isNotBlank()) lanServer.stop()
            ""
        }
        val rtcLive = !paused && rtcBridge.isConnected
        val lanWatching = lanAllowed && lanServer.hasActiveClients
        val viewerWatching = !paused && (rtcLive || viewerActiveUntilMs > now || lanWatching)
        val (battPct, battTemp) = readBatteryTelemetry()
        val currentErr = CameraMonitorStateHolder.state.value.lastError

        firebaseClient.syncCameraDeviceState(
            deviceId = deviceId,
            name = sessionStore.getDeviceName(),
            model = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            online = true,
            isStreaming = viewerWatching,
            isRecording = activeRecording != null,
            lensFacing = currentLensFacing,
            torchOn = currentTorchOn,
            batteryPercent = battPct,
            batteryTempC = battTemp,
            recordingDurationSec = recordingDurationSec,
            lastError = currentErr,
            lanStreamUrl = currentLanUrl,
            cameraPaused = paused
        ).onSuccess { remoteDevice ->
            viewerActiveUntilMs = remoteDevice.viewerActiveUntilMs
            val watchingNow = !paused && (
                rtcBridge.isConnected ||
                    remoteDevice.isViewerActive(System.currentTimeMillis()) ||
                    lanServer.hasActiveClients
                )
            CameraMonitorStateHolder.update { s ->
                s.copy(
                    cameraPaused = paused,
                    viewerWatching = watchingNow,
                    lanClientConnected = !paused && lanServer.hasActiveClients,
                    rtcConnected = !paused && rtcBridge.isConnected,
                    lastStatusMessage = when {
                        paused -> "鏡頭已遠端關閉（隱私休眠 · 可遠端開啟）"
                        activeRecording != null -> "錄影中 (${recordingDurationSec}s) · 遠端可控制"
                        rtcBridge.isConnected -> "WebRTC 30 FPS · 雙向語音已連線"
                        lanServer.hasActiveClients -> "新手機區網極速觀看中 (20 FPS)"
                        watchingNow -> "新手機跨網路觀看中"
                        else -> "監視器線上待命中 · 等待遠端連線"
                    }
                )
            }
            updateNotification(CameraMonitorStateHolder.state.value.lastStatusMessage)
        }.onFailure { err ->
            CameraMonitorStateHolder.update { s ->
                s.copy(lastError = "雲端同步失敗：${err.message}")
            }
        }
        return viewerWatching
    }

    private suspend fun handleRemoteCommand(cmd: CloudRemoteCommand) {
        when (cmd.action) {
            "PAUSE_CAMERA" -> executePauseCamera(cmd.commandId)
            "RESUME_CAMERA" -> executeResumeCamera(cmd.commandId)
            "TAKE_PHOTO" -> if (isCameraPaused) markCommand(cmd.commandId, false, "鏡頭已休眠，請先遠端開啟鏡頭") else executeTakePhoto(cmd.commandId)
            "START_RECORD" -> if (isCameraPaused) markCommand(cmd.commandId, false, "鏡頭已休眠，請先遠端開啟鏡頭") else executeStartRecording(cmd.commandId)
            "STOP_RECORD" -> executeStopRecording(cmd.commandId)
            "SWITCH_CAMERA" -> if (isCameraPaused) markCommand(cmd.commandId, false, "鏡頭已休眠，請先遠端開啟鏡頭") else executeSwitchCamera(cmd.commandId)
            "TOGGLE_TORCH" -> if (isCameraPaused) markCommand(cmd.commandId, false, "鏡頭已休眠，請先遠端開啟鏡頭") else executeToggleTorch(cmd.commandId)
            "REQUEST_FRAME" -> {
                if (isCameraPaused) {
                    markCommand(cmd.commandId, false, "鏡頭已休眠")
                } else {
                    forceOneShotFrame.set(true)
                    markCommand(cmd.commandId, true, "已更新即時影格")
                }
            }
            else -> markCommand(cmd.commandId, false, "不支援的指令：${cmd.action}")
        }
    }

    private suspend fun executePauseCamera(remoteCommandId: String?) {
        val devId = sessionStore.getOrCreateDeviceId()
        isCameraPaused = true
        currentTorchOn = false
        rtcBridge.teardown(notify = false)
        lanServer.stop()
        withContext(Dispatchers.Main) {
            runCatching { activeRecording?.stop() }
            activeRecording = null
            runCatching { cameraProvider?.unbindAll() }
            boundCamera = null
            imageAnalysis = null
            imageCapture = null
            videoCapture = null
        }
        firebaseClient.closeRtcSignal(devId)
        firebaseClient.deleteLiveFrame(devId)
        CameraMonitorStateHolder.update {
            it.copy(
                cameraPaused = true,
                cameraReady = false,
                rtcConnected = false,
                lanClientConnected = false,
                viewerWatching = false,
                isRecording = false,
                torchOn = false,
                latestLocalPreviewJpeg = null,
                lastStatusMessage = "鏡頭已遠端關閉（隱私休眠 · 可遠端開啟）"
            )
        }
        updateNotification("鏡頭已遠端關閉（隱私休眠中）")
        pushDeviceStateNow()
        markCommand(remoteCommandId, true, "已遠端關閉鏡頭與麥克風")
    }

    private suspend fun executeResumeCamera(remoteCommandId: String?) {
        isCameraPaused = false
        if (sessionStore.isLanDirectEnabled() && lanServer.streamUrl.isBlank()) {
            lanServer.start()
        }
        withContext(Dispatchers.Main) {
            runCatching { bindCameraUseCases() }
        }
        forceOneShotFrame.set(true)
        CameraMonitorStateHolder.update {
            it.copy(
                cameraPaused = false,
                lastStatusMessage = "已遠端重新開啟鏡頭"
            )
        }
        updateNotification("監視器線上待命中 · 等待遠端連線")
        pushDeviceStateNow()
        markCommand(remoteCommandId, true, "已遠端開啟鏡頭")
    }

    private suspend fun executeTakePhoto(remoteCommandId: String?) {
        val capture = imageCapture
        if (capture == null) {
            markCommand(remoteCommandId, false, "相機尚未就緒")
            return
        }
        capture.targetRotation = currentTargetRotation

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "DeskHubCam_$timestamp.jpg"

        val outputOptions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/DeskHubCam")
            }
            ImageCapture.OutputFileOptions.Builder(
                contentResolver,
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                contentValues
            ).build()
        } else {
            val dir = File(
                getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                "DeskHubCam"
            ).apply { mkdirs() }
            ImageCapture.OutputFileOptions.Builder(File(dir, fileName)).build()
        }

        val result = suspendCancellableCoroutine<Result<Uri?>> { cont ->
            capture.takePicture(
                outputOptions,
                cameraExecutor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        if (cont.isActive) cont.resume(Result.success(outputFileResults.savedUri))
                    }

                    override fun onError(exception: ImageCaptureException) {
                        if (cont.isActive) cont.resume(Result.failure(exception))
                    }
                }
            )
        }

        result.onSuccess { savedUri ->
            val thumbBase64 = withContext(Dispatchers.IO) {
                savedUri?.let { encodeUriToPreviewBase64(it) }
                    ?: CameraMonitorStateHolder.state.value.latestLocalPreviewJpeg?.let {
                        Base64.encodeToString(it, Base64.NO_WRAP)
                    }
            }
            val displayPath = "Pictures/DeskHubCam/$fileName"
            firebaseClient.uploadCaptureRecord(
                deviceId = sessionStore.getOrCreateDeviceId(),
                type = "photo",
                thumbnailBase64 = thumbBase64,
                localPath = displayPath
            )
            CameraMonitorStateHolder.update {
                it.copy(lastStatusMessage = "已拍攝照片：$fileName")
            }
            markCommand(remoteCommandId, true, "已拍照並上傳預覽 ($fileName)")
        }.onFailure { err ->
            CameraMonitorStateHolder.update {
                it.copy(lastError = "拍照失敗：${err.message}")
            }
            markCommand(remoteCommandId, false, "拍照失敗：${err.message}")
        }
    }

    private suspend fun executeStartRecording(remoteCommandId: String?) {
        if (activeRecording != null) {
            markCommand(remoteCommandId, true, "已在錄影中")
            return
        }
        val vc = videoCapture
        if (vc == null) {
            markCommand(remoteCommandId, false, "此裝置不支援同步錄影串流")
            return
        }

        withContext(Dispatchers.Main) {
            runCatching {
                vc.targetRotation = currentTargetRotation
                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val fileName = "DeskHubCam_$timestamp.mp4"
                activeRecordingPath = "Movies/DeskHubCam/$fileName"
                recordingDurationSec = 0

                val contentValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/DeskHubCam")
                    }
                }
                val outputOptions = MediaStoreOutputOptions.Builder(
                    contentResolver,
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                ).setContentValues(contentValues).build()

                var pending = vc.output.prepareRecording(this@CameraMonitorService, outputOptions)
                val hasAudio = ContextCompat.checkSelfPermission(
                    this@CameraMonitorService,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                // On Android 10+ concurrent AudioRecord works cleanly; on older OS avoid mic conflict while WebRTC voice is active
                if (hasAudio && (!rtcBridge.isActive || Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)) {
                    pending = pending.withAudioEnabled()
                }

                activeRecording = pending.start(ContextCompat.getMainExecutor(this@CameraMonitorService)) { event ->
                    when (event) {
                        is VideoRecordEvent.Start -> {
                            CameraMonitorStateHolder.update {
                                it.copy(
                                    isRecording = true,
                                    recordingDurationSec = 0,
                                    lastStatusMessage = "錄影中..."
                                )
                            }
                        }
                        is VideoRecordEvent.Status -> {
                            val sec = (event.recordingStats.recordedDurationNanos / 1_000_000_000L).toInt()
                            recordingDurationSec = sec
                            CameraMonitorStateHolder.update {
                                it.copy(isRecording = true, recordingDurationSec = sec)
                            }
                        }
                        is VideoRecordEvent.Finalize -> {
                            val finalSec = recordingDurationSec
                            val savedPath = activeRecordingPath
                            activeRecording = null
                            recordingDurationSec = 0
                            CameraMonitorStateHolder.update {
                                it.copy(
                                    isRecording = false,
                                    recordingDurationSec = 0,
                                    lastStatusMessage = if (event.hasError()) {
                                        "錄影結束（錯誤碼 ${event.error}）"
                                    } else {
                                        "已儲存錄影檔 ($savedPath)"
                                    }
                                )
                            }
                            if (!event.hasError()) {
                                lifecycleScope.launch(Dispatchers.IO) {
                                    firebaseClient.uploadCaptureRecord(
                                        deviceId = sessionStore.getOrCreateDeviceId(),
                                        type = "video",
                                        localPath = savedPath,
                                        durationSec = finalSec
                                    )
                                }
                            }
                        }
                    }
                }
            }.onSuccess {
                markCommand(remoteCommandId, true, "已開始錄影")
            }.onFailure { err ->
                activeRecording = null
                CameraMonitorStateHolder.update { it.copy(lastError = "開始錄影失敗：${err.message}") }
                markCommand(remoteCommandId, false, "開始錄影失敗：${err.message}")
            }
        }
    }

    private suspend fun executeStopRecording(remoteCommandId: String?) {
        val rec = activeRecording
        if (rec == null) {
            markCommand(remoteCommandId, true, "目前沒有錄影")
            return
        }
        withContext(Dispatchers.Main) {
            runCatching { rec.stop() }
        }
        markCommand(remoteCommandId, true, "已停止並儲存錄影檔")
    }

    private suspend fun executeSwitchCamera(remoteCommandId: String?) {
        if (activeRecording != null) {
            markCommand(remoteCommandId, false, "錄影中無法切換鏡頭，請先停止錄影")
            return
        }
        currentLensFacing = if (currentLensFacing == "back") "front" else "back"
        if (currentLensFacing == "front") currentTorchOn = false
        val bindResult = withContext(Dispatchers.Main) {
            runCatching { bindCameraUseCases() }
        }
        bindResult.onSuccess {
            pushDeviceStateNow()
            markCommand(
                remoteCommandId,
                true,
                "已切換至${if (currentLensFacing == "front") "前鏡頭" else "後鏡頭"}"
            )
        }.onFailure { err ->
            markCommand(remoteCommandId, false, "切換鏡頭失敗：${err.message}")
        }
    }

    private suspend fun executeToggleTorch(remoteCommandId: String?) {
        val cam = boundCamera
        if (cam == null) {
            currentTorchOn = false
            markCommand(remoteCommandId, false, "相機尚未就緒")
            return
        }
        if (currentLensFacing == "front") {
            currentTorchOn = false
            CameraMonitorStateHolder.update { it.copy(torchOn = false, lastStatusMessage = "前鏡頭不支援手電筒，請先切到後鏡頭") }
            pushDeviceStateNow()
            markCommand(remoteCommandId, false, "前鏡頭不支援手電筒")
            return
        }
        if (!cam.cameraInfo.hasFlashUnit()) {
            currentTorchOn = false
            CameraMonitorStateHolder.update { it.copy(torchOn = false, lastStatusMessage = "此鏡頭不支援閃光燈") }
            pushDeviceStateNow()
            markCommand(remoteCommandId, false, "目前鏡頭不支援手電筒")
            return
        }
        val next = !currentTorchOn
        val torchResult = suspendCancellableCoroutine<Result<Unit>> { cont ->
            ContextCompat.getMainExecutor(this).execute {
                runCatching {
                    val future = cam.cameraControl.enableTorch(next)
                    future.addListener(
                        {
                            runCatching { future.get() }
                                .onSuccess { if (cont.isActive) cont.resume(Result.success(Unit)) }
                                .onFailure { err -> if (cont.isActive) cont.resume(Result.failure(err)) }
                        },
                        ContextCompat.getMainExecutor(this)
                    )
                }.onFailure { err ->
                    if (cont.isActive) cont.resume(Result.failure(err))
                }
            }
        }
        torchResult.onSuccess {
            currentTorchOn = next
            CameraMonitorStateHolder.update {
                it.copy(
                    torchOn = next,
                    lastStatusMessage = if (next) "已開啟手電筒" else "已關閉手電筒"
                )
            }
            forceOneShotFrame.set(true)
            pushDeviceStateNow()
            markCommand(remoteCommandId, true, if (next) "已開啟手電筒" else "已關閉手電筒")
        }.onFailure { err ->
            CameraMonitorStateHolder.update { it.copy(lastError = "手電筒切換失敗：${err.message}") }
            pushDeviceStateNow()
            markCommand(remoteCommandId, false, "手電筒切換失敗：${err.message}")
        }
    }

    private suspend fun markCommand(commandId: String?, success: Boolean, message: String) {
        if (commandId.isNullOrBlank()) return
        firebaseClient.markCommandExecuted(
            deviceId = sessionStore.getOrCreateDeviceId(),
            commandId = commandId,
            success = success,
            resultMessage = message
        )
    }

    private fun stopMonitorAndSelf() {
        lifecycleScope.launch {
            withContext(NonCancellable + Dispatchers.IO) {
                rtcSignalJob?.cancel()
                rtcSignalJob = null
                rtcBridge.teardown(notify = false)
                runCatching { activeRecording?.stop() }
                activeRecording = null
                lanServer.stop()
                if (sessionStore.loadSession().isSignedIn) {
                    val devId = sessionStore.getOrCreateDeviceId()
                    firebaseClient.closeRtcSignal(devId)
                    val (battPct, battTemp) = readBatteryTelemetry()
                    firebaseClient.syncCameraDeviceState(
                        deviceId = devId,
                        name = sessionStore.getDeviceName(),
                        model = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
                        online = false,
                        isStreaming = false,
                        isRecording = false,
                        lensFacing = currentLensFacing,
                        torchOn = false,
                        batteryPercent = battPct,
                        batteryTempC = battTemp,
                        recordingDurationSec = 0,
                        lastError = "",
                        lanStreamUrl = ""
                    )
                }
            }
            stopSelf()
        }
    }

    override fun onDestroy() {
        syncJob?.cancel()
        rtcSignalJob?.cancel()
        rtcBridge.teardown(notify = false)
        orientationListener?.disable()
        orientationListener = null
        lanServer.stop()
        runCatching { activeRecording?.stop() }
        runCatching { cameraProvider?.unbindAll() }
        cameraExecutor.shutdownNow()
        CameraMonitorStateHolder.update {
            CameraHostRuntimeState(running = false, lastStatusMessage = "監視器已停止")
        }
        super.onDestroy()
    }

    private fun readBatteryTelemetry(): Pair<Int, Double> {
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        return pct to (tempTenths / 10.0)
    }

    private fun encodeUriToPreviewBase64(uri: Uri): String? {
        return runCatching {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            val exifRotation = runCatching {
                val exif = ExifInterface(ByteArrayInputStream(bytes))
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            }.getOrDefault(0)

            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            var sample = 1
            while (opts.outWidth / sample > 1280 || opts.outHeight / sample > 1280) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
            val scaled = rotateAndScaleBitmap(bmp, exifRotation, maxDim = 960)
            if (scaled !== bmp) bmp.recycle()
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 76, out)
            scaled.recycle()
            val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            b64.takeIf { it.length <= 590_000 }
        }.getOrNull()
    }

    private fun rotateAndScaleBitmap(src: Bitmap, rotationDegrees: Int, maxDim: Int): Bitmap {
        val matrix = Matrix()
        if (rotationDegrees != 0) {
            matrix.postRotate(rotationDegrees.toFloat())
        }
        val longest = maxOf(src.width, src.height)
        if (longest > maxDim) {
            val scale = maxDim.toFloat() / longest.toFloat()
            matrix.postScale(scale, scale)
        }
        if (matrix.isIdentity) return src
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "DeskHub Cam 遠端監視器",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "維持舊手機背景監視器待命與遠端錄影拍照連線"
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("DeskHub Cam 監視器運作中")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(text))
    }

    companion object {
        private const val CHANNEL_ID = "deskhub_cam_monitor"
        private const val NOTIFICATION_ID = 4209

        const val ACTION_START = "com.deskhub.app.cam.START"
        const val ACTION_STOP = "com.deskhub.app.cam.STOP"
        const val ACTION_TAKE_PHOTO = "com.deskhub.app.cam.TAKE_PHOTO"
        const val ACTION_TOGGLE_RECORD = "com.deskhub.app.cam.TOGGLE_RECORD"
        const val ACTION_SWITCH_CAMERA = "com.deskhub.app.cam.SWITCH_CAMERA"
        const val ACTION_TOGGLE_TORCH = "com.deskhub.app.cam.TOGGLE_TORCH"

        fun start(context: Context) {
            val intent = Intent(context, CameraMonitorService::class.java).apply { action = ACTION_START }
            ContextCompat.startForegroundService(context, intent)
        }

        fun sendAction(context: Context, action: String) {
            val intent = Intent(context, CameraMonitorService::class.java).apply { this.action = action }
            context.startService(intent)
        }
    }
}
