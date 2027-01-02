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
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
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
    private lateinit var relayClient: CamRelayClient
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
    private var relayPollJob: Job? = null
    private val frameUploadInFlight = AtomicBoolean(false)
    private val lastCloudFrameSentAtMs = AtomicLong(0L)
    private val lastLanFrameSentAtMs = AtomicLong(0L)
    private val lastLocalPreviewAtMs = AtomicLong(0L)
    private val frameSeq = AtomicLong(0L)
    private val forceOneShotFrame = AtomicBoolean(true)

    // Always default to upright portrait (ROTATION_0) — updated purely from physical accelerometer
    // so Desk Clock's forced landscape activity orientation never pollutes camera frames!
    @Volatile
    private var currentTargetRotation: Int = Surface.ROTATION_0

    @Volatile
    private var currentLensFacing: String = "back"

    @Volatile
    private var currentTorchOn: Boolean = false

    @Volatile
    private var rearExternalTorchActive: Boolean = false

    @Volatile
    private var isCameraPaused: Boolean = false

    @Volatile
    private var viewerActiveUntilMs: Long = 0L

    @Volatile
    private var recordingDurationSec: Int = 0

    override fun onCreate() {
        super.onCreate()
        sessionStore = CamSessionStore(applicationContext)
        currentLensFacing = sessionStore.getPreferredLensFacing()
        firebaseClient = CamFirebaseClient(sessionStore)
        relayClient = CamRelayClient(firebaseClient)
        rtcBridge = HostWebRtcBridge(
            context = applicationContext,
            relayClient = relayClient,
            scope = lifecycleScope,
            onConnectionStateChanged = { connected, statusHint ->
                CameraMonitorStateHolder.update { s ->
                    s.copy(
                        rtcConnected = connected,
                        viewerWatching = connected || s.lanClientConnected || viewerActiveUntilMs > System.currentTimeMillis(),
                        lastStatusMessage = statusHint
                    )
                }
                updateNotificationIfEnabled(statusHint)
            }
        )
        cameraExecutor = Executors.newSingleThreadExecutor()
        createNotificationChannels()
        setupOrientationListener()
    }

    private fun setupOrientationListener() {
        currentTargetRotation = Surface.ROTATION_0
        val listener = object : OrientationEventListener(applicationContext) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                // Hysteresis deadbands so holding the phone upright never jitters into landscape
                val nextRotation = when (orientation) {
                    in 55..125 -> Surface.ROTATION_270
                    in 145..215 -> Surface.ROTATION_180
                    in 235..305 -> Surface.ROTATION_90
                    in 325..359, in 0..35 -> Surface.ROTATION_0
                    else -> currentTargetRotation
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
            ACTION_REFRESH_NOTIFICATION -> {
                if (CameraMonitorStateHolder.state.value.running) {
                    startForegroundCompat()
                }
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

        currentLensFacing = sessionStore.getPreferredLensFacing()
        startForegroundCompat()
        if (sessionStore.isLanDirectEnabled()) {
            lanServer.start()
        }
        CameraMonitorStateHolder.update {
            it.copy(
                running = true,
                lensFacing = currentLensFacing,
                lastError = "",
                lastStatusMessage = "正在初始化鏡頭與高速串流..."
            )
        }
        startCameraX()
        startRelayLoops()
        return START_STICKY
    }

    private fun startForegroundCompat() {
        val showNotif = sessionStore.isMonitorNotificationEnabled()
        val text = if (showNotif) "監視器待命中 · 等待遠端連線" else "背景待命"
        val notification = buildNotification(text, silent = !showNotif)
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

        // Release external rear CameraManager torch before binding rear camera to CameraX
        if (currentLensFacing == "back" && rearExternalTorchActive) {
            setRearFlashViaCameraManager(false)
        }

        val isPortrait = currentTargetRotation == Surface.ROTATION_0 || currentTargetRotation == Surface.ROTATION_180
        val preferredSize = if (isPortrait) Size(540, 960) else Size(960, 540)
        val resolutionSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    preferredSize,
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

        if (currentTorchOn) {
            if (currentLensFacing == "back" && camera.cameraInfo.hasFlashUnit()) {
                camera.cameraControl.enableTorch(true)
            } else if (currentLensFacing == "front") {
                setRearFlashViaCameraManager(true)
            }
        }
        forceOneShotFrame.set(true)

        CameraMonitorStateHolder.update {
            it.copy(
                cameraReady = true,
                cameraPaused = false,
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

            // 0. True 30 FPS direct YUV_420_888 -> upright WebRTC hardware encoder feed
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
                (wantOneShot || (now - lastCloudFrameSentAtMs.get()) >= 110L)
            val needLocalPreview = (now - lastLocalPreviewAtMs.get()) >= 400L

            if (!needLanFrame && !needCloudFrame && !needLocalPreview) {
                return
            }

            val rawBmp = proxy.toBitmap()
            val rotDeg = proxy.imageInfo.rotationDegrees

            // 1. High-speed LAN MJPEG stream (640px, quality 62, ~18 FPS) & local preview
            if (needLanFrame || needLocalPreview) {
                val lanBmp = rotateAndScaleBitmap(rawBmp, rotDeg, maxDim = 640)
                val lanOut = ByteArrayOutputStream()
                lanBmp.compress(Bitmap.CompressFormat.JPEG, 62, lanOut)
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

            // 2. Cloud Run Binary HTTPS Fallback Stream (~8-10 FPS, zero Firestore writes!)
            val shouldPushCloud = needCloudFrame &&
                (!lanWatching || wantOneShot || (now - lastCloudFrameSentAtMs.get()) >= 1200L)

            if (shouldPushCloud && sessionStore.loadSession().isSignedIn && frameUploadInFlight.compareAndSet(false, true)) {
                val cloudBmp = rotateAndScaleBitmap(rawBmp, rotDeg, maxDim = 540)
                val cloudOut = ByteArrayOutputStream()
                cloudBmp.compress(Bitmap.CompressFormat.JPEG, 55, cloudOut)
                val cloudBytes = cloudOut.toByteArray()
                if (cloudBmp !== rawBmp) cloudBmp.recycle()

                forceOneShotFrame.set(false)
                lastCloudFrameSentAtMs.set(now)
                val deviceId = sessionStore.getOrCreateDeviceId()

                lifecycleScope.launch(Dispatchers.IO) {
                    try {
                        relayClient.uploadLiveFrameBytes(deviceId, cloudBytes)
                            .onSuccess { seq ->
                                val s = if (seq > 0) seq else frameSeq.incrementAndGet()
                                CameraMonitorStateHolder.update { st ->
                                    st.copy(framesUploaded = s, lastError = "")
                                }
                            }
                            .onFailure { err ->
                                CameraMonitorStateHolder.update { st ->
                                    st.copy(lastError = "中繼串流暫時重連中：${err.message}")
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

    private fun startRelayLoops() {
        syncJob?.cancel()
        relayPollJob?.cancel()

        val deviceId = sessionStore.getOrCreateDeviceId()

        // 1. Instant HTTP Long-Poll loop via Cloud Run (wakes up in < 50ms when Viewer sends a command or WebRTC offer!)
        relayPollJob = lifecycleScope.launch(Dispatchers.IO) {
            var lastRtcVersion = 0L
            while (isActive) {
                if (!sessionStore.loadSession().isSignedIn) {
                    delay(2000L)
                    continue
                }
                val res = relayClient.hostLongPoll(
                    deviceId = deviceId,
                    afterRtcVersion = lastRtcVersion,
                    waitMs = 15_000L
                )
                res.onSuccess { poll ->
                    viewerActiveUntilMs = maxOf(viewerActiveUntilMs, poll.viewerActiveUntilMs)
                    if (poll.rtcVersion > lastRtcVersion) {
                        lastRtcVersion = poll.rtcVersion
                        if (!isCameraPaused) {
                            runCatching { rtcBridge.handleSignal(deviceId, poll.rtc) }
                        }
                    }
                    for (cmd in poll.commands) {
                        handleRemoteCommand(cmd)
                    }
                }.onFailure {
                    delay(1_200L)
                }
            }
        }

        // 2. Lightweight telemetry heartbeat to Cloud Run (every 10s, zero Firestore quota!)
        syncJob = lifecycleScope.launch(Dispatchers.IO) {
            while (isActive) {
                pushDeviceStateNow()
                delay(10_000L)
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

        relayClient.syncDeviceState(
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
            viewerActiveUntilMs = maxOf(viewerActiveUntilMs, remoteDevice.viewerActiveUntilMs)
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
                    lastError = "",
                    lastStatusMessage = when {
                        paused -> "鏡頭已遠端關閉（隱私休眠 · 可隨時遠端開啟）"
                        activeRecording != null -> "錄影中 (${recordingDurationSec}s) · 遠端可控制"
                        rtcBridge.isConnected -> "WebRTC 30 FPS · 雙向語音已連線"
                        lanServer.hasActiveClients -> "新手機區網極速觀看中 (20 FPS)"
                        watchingNow -> "新手機跨網路觀看中"
                        else -> "監視器線上待命中 · 等待遠端連線"
                    }
                )
            }
            updateNotificationIfEnabled(CameraMonitorStateHolder.state.value.lastStatusMessage)
        }.onFailure { err ->
            CameraMonitorStateHolder.update { s ->
                s.copy(lastError = "中繼同步失敗：${err.message}")
            }
        }
        return viewerWatching
    }

    private suspend fun handleRemoteCommand(cmd: CloudRemoteCommand) {
        when (cmd.action) {
            "PAUSE_CAMERA" -> executePauseCamera(cmd.commandId)
            "RESUME_CAMERA" -> executeResumeCamera(cmd.commandId)
            "TAKE_PHOTO" -> if (!isCameraPaused) executeTakePhoto(cmd.commandId)
            "START_RECORD" -> if (!isCameraPaused) executeStartRecording(cmd.commandId)
            "STOP_RECORD" -> executeStopRecording(cmd.commandId)
            "SWITCH_CAMERA" -> if (!isCameraPaused) executeSwitchCamera(cmd.commandId)
            "TOGGLE_TORCH" -> if (!isCameraPaused) executeToggleTorch(cmd.commandId)
            "REQUEST_FRAME" -> if (!isCameraPaused) forceOneShotFrame.set(true)
        }
    }

    private suspend fun executePauseCamera(remoteCommandId: String?) {
        val devId = sessionStore.getOrCreateDeviceId()
        isCameraPaused = true
        currentTorchOn = false
        setRearFlashViaCameraManager(false)
        rtcBridge.teardown(notify = false)
        lanServer.stop()
        withContext(Dispatchers.Main) {
            runCatching { activeRecording?.stop() }
            activeRecording = null
            runCatching { boundCamera?.cameraControl?.enableTorch(false) }
            runCatching { cameraProvider?.unbindAll() }
            boundCamera = null
            imageAnalysis = null
            imageCapture = null
            videoCapture = null
        }
        relayClient.closeRtcSignal(devId)
        relayClient.deleteLiveFrame(devId)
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
                lastStatusMessage = "鏡頭已遠端關閉（隱私休眠 · 可隨時遠端開啟）"
            )
        }
        updateNotificationIfEnabled("鏡頭已遠端關閉（隱私休眠中）")
        pushDeviceStateNow()
    }

    private suspend fun executeResumeCamera(remoteCommandId: String?) {
        isCameraPaused = false
        // Restore the exact lens that was active when paused (persisted across restarts too!)
        currentLensFacing = sessionStore.getPreferredLensFacing()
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
                lensFacing = currentLensFacing,
                lastStatusMessage = "已遠端重新開啟${if (currentLensFacing == "front") "前鏡頭" else "後鏡頭"}"
            )
        }
        updateNotificationIfEnabled("監視器線上待命中 · 等待遠端連線")
        pushDeviceStateNow()
    }

    private suspend fun executeTakePhoto(remoteCommandId: String?) {
        val capture = imageCapture ?: return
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
            // Best-effort save capture thumbnail to Firestore (never breaks live monitoring if quota is full)
            runCatching {
                firebaseClient.uploadCaptureRecord(
                    deviceId = sessionStore.getOrCreateDeviceId(),
                    type = "photo",
                    thumbnailBase64 = thumbBase64,
                    localPath = displayPath
                )
            }
            CameraMonitorStateHolder.update {
                it.copy(lastStatusMessage = "已拍攝照片：$fileName")
            }
        }.onFailure { err ->
            CameraMonitorStateHolder.update {
                it.copy(lastError = "拍照失敗：${err.message}")
            }
        }
    }

    private suspend fun executeStartRecording(remoteCommandId: String?) {
        if (activeRecording != null) return
        val vc = videoCapture ?: return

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
                            lifecycleScope.launch(Dispatchers.IO) { pushDeviceStateNow() }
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
                            lifecycleScope.launch(Dispatchers.IO) {
                                pushDeviceStateNow()
                                if (!event.hasError()) {
                                    runCatching {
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
                }
            }.onFailure { err ->
                activeRecording = null
                CameraMonitorStateHolder.update { it.copy(lastError = "開始錄影失敗：${err.message}") }
            }
        }
    }

    private suspend fun executeStopRecording(remoteCommandId: String?) {
        val rec = activeRecording ?: return
        withContext(Dispatchers.Main) {
            runCatching { rec.stop() }
        }
    }

    private suspend fun executeSwitchCamera(remoteCommandId: String?) {
        if (activeRecording != null) return
        val nextFacing = if (currentLensFacing == "back") "front" else "back"
        currentLensFacing = nextFacing
        sessionStore.setPreferredLensFacing(nextFacing)

        val bindResult = withContext(Dispatchers.Main) {
            runCatching { bindCameraUseCases() }
        }
        bindResult.onSuccess {
            pushDeviceStateNow()
        }.onFailure { err ->
            CameraMonitorStateHolder.update { it.copy(lastError = "切換鏡頭失敗：${err.message}") }
        }
    }

    /**
     * Toggles the rear LED flashlight:
     * - When back camera is active: uses CameraX `boundCamera.cameraControl.enableTorch(next)`
     * - When front camera is active: back camera is free, so uses `CameraManager.setTorchMode(rearId, next)`
     *   to illuminate the rear LED flash even while viewing the front lens!
     */
    private suspend fun executeToggleTorch(remoteCommandId: String?) {
        val next = !currentTorchOn
        val torchResult: Result<Unit> = if (currentLensFacing == "front") {
            withContext(Dispatchers.IO) { setRearFlashViaCameraManager(next) }
        } else {
            val cam = boundCamera
            if (cam == null || !cam.cameraInfo.hasFlashUnit()) {
                Result.failure(IllegalStateException("此鏡頭不支援閃光燈"))
            } else {
                suspendCancellableCoroutine { cont ->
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
            }
        }

        torchResult.onSuccess {
            currentTorchOn = next
            CameraMonitorStateHolder.update {
                it.copy(
                    torchOn = next,
                    lastStatusMessage = if (next) "已開啟後方手電筒" else "已關閉手電筒"
                )
            }
            forceOneShotFrame.set(true)
            pushDeviceStateNow()
        }.onFailure { err ->
            CameraMonitorStateHolder.update { it.copy(lastError = "手電筒切換失敗：${err.message}") }
            pushDeviceStateNow()
        }
    }

    private fun setRearFlashViaCameraManager(enable: Boolean): Result<Unit> {
        return runCatching {
            val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val rearFlashId = cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                facing == CameraCharacteristics.LENS_FACING_BACK && hasFlash
            } ?: error("找不到後方閃光燈")
            cm.setTorchMode(rearFlashId, enable)
            rearExternalTorchActive = enable
        }
    }

    private fun stopMonitorAndSelf() {
        lifecycleScope.launch {
            withContext(NonCancellable + Dispatchers.IO) {
                relayPollJob?.cancel()
                relayPollJob = null
                rtcBridge.teardown(notify = false)
                setRearFlashViaCameraManager(false)
                runCatching { activeRecording?.stop() }
                activeRecording = null
                lanServer.stop()
                if (sessionStore.loadSession().isSignedIn) {
                    val devId = sessionStore.getOrCreateDeviceId()
                    relayClient.closeRtcSignal(devId)
                    relayClient.deleteLiveFrame(devId)
                    val (battPct, battTemp) = readBatteryTelemetry()
                    relayClient.syncDeviceState(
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
                        lanStreamUrl = "",
                        cameraPaused = false
                    )
                }
            }
            stopSelf()
        }
    }

    override fun onDestroy() {
        syncJob?.cancel()
        relayPollJob?.cancel()
        rtcBridge.teardown(notify = false)
        setRearFlashViaCameraManager(false)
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

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val silentCh = NotificationChannel(
                CHANNEL_ID_SILENT,
                "DeskHub Cam 背景靜音運作",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "維持背景運作但不主動顯示狀態列提醒"
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
            }
            val activeCh = NotificationChannel(
                CHANNEL_ID_ACTIVE,
                "DeskHub Cam 鏡頭運作提醒",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "顯示舊手機監視器連線與錄影狀態"
                setShowBadge(false)
            }
            nm.createNotificationChannel(silentCh)
            nm.createNotificationChannel(activeCh)
        }
    }

    private fun buildNotification(text: String, silent: Boolean): Notification {
        val launchIntent = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val channelId = if (silent) CHANNEL_ID_SILENT else CHANNEL_ID_ACTIVE
        return NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle(if (silent) "DeskHub Cam" else "DeskHub Cam 監視器運作中")
            .setContentText(text)
            .setSilent(true)
            .setPriority(if (silent) NotificationCompat.PRIORITY_MIN else NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
    }

    private fun updateNotificationIfEnabled(text: String) {
        if (!sessionStore.isMonitorNotificationEnabled()) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(text, silent = false))
    }

    companion object {
        private const val CHANNEL_ID_SILENT = "deskhub_cam_silent"
        private const val CHANNEL_ID_ACTIVE = "deskhub_cam_monitor"
        private const val NOTIFICATION_ID = 4209

        const val ACTION_START = "com.deskhub.app.cam.START"
        const val ACTION_STOP = "com.deskhub.app.cam.STOP"
        const val ACTION_TAKE_PHOTO = "com.deskhub.app.cam.TAKE_PHOTO"
        const val ACTION_TOGGLE_RECORD = "com.deskhub.app.cam.TOGGLE_RECORD"
        const val ACTION_SWITCH_CAMERA = "com.deskhub.app.cam.SWITCH_CAMERA"
        const val ACTION_TOGGLE_TORCH = "com.deskhub.app.cam.TOGGLE_TORCH"
        const val ACTION_REFRESH_NOTIFICATION = "com.deskhub.app.cam.REFRESH_NOTIFICATION"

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
