package com.deskhub.app

import android.Manifest
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.deskhub.app.battery.BatterySettingsHelper
import com.deskhub.app.data.DarkSleepMode
import com.deskhub.app.photos.PhotoOrigin
import com.deskhub.app.sensor.OledProtectionPolicy
import com.deskhub.app.ui.desk.DeskScreen
import com.deskhub.app.ui.desk.OledPixelRefresherOverlay
import com.deskhub.app.ui.settings.SettingsScreen
import com.deskhub.app.ui.theme.DeskHubTheme

class MainActivity : ComponentActivity() {

    private val viewModel: DeskHubViewModel by viewModels()

    private val pickMultiplePhotosLauncher = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50)
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            viewModel.addLocalPhotos(uris)
        }
    }

    private val pickFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.setLocalFolder(treeUri)
        }
    }

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.openGeminiOverlay(startVoiceImmediately = true)
        } else {
            viewModel.showBanner("需要麦克风权限才能语音呼叫 Gemini（你仍可使用文字输入或系统 Gemini）")
            viewModel.openGeminiOverlay(startVoiceImmediately = false)
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.toggleBackgroundGuardService(true)
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.showBanner("已取得定位權限，正在更新當地天氣...")
        } else {
            viewModel.showBanner("未授予定位權限，將使用網路位置抓取天氣")
        }
        viewModel.refreshWeather()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableImmersiveFullscreen()
        handleIntentForOAuth(intent)

        setContent {
            DeskHubTheme {
                val settings by viewModel.settings.collectAsState()
                val battery by viewModel.batteryState.collectAsState()
                val light by viewModel.lightReading.collectAsState()
                val darkRoom by viewModel.darkRoomState.collectAsState()
                val thermal by viewModel.thermalState.collectAsState()
                val photos by viewModel.photos.collectAsState()
                val googleStatus by viewModel.googlePhotosStatus.collectAsState()
                val statusBanner by viewModel.statusBanner.collectAsState()
                val geminiUi by viewModel.geminiUi.collectAsState()
                val voiceState by viewModel.voiceState.collectAsState()
                val partialTranscript by viewModel.partialTranscript.collectAsState()
                val webhookLogs by viewModel.webhookLogs.collectAsState()
                val updateUi by viewModel.updateUi.collectAsState()
                val weather by viewModel.weatherState.collectAsState()

                var showSettings by remember { mutableStateOf(false) }
                var showPixelRefresher by remember { mutableStateOf(false) }

                BackHandler(enabled = showPixelRefresher) {
                    showPixelRefresher = false
                }

                BackHandler(enabled = !showPixelRefresher && showSettings) {
                    showSettings = false
                }

                BackHandler(enabled = !showPixelRefresher && !showSettings && geminiUi.visible) {
                    viewModel.closeGeminiOverlay()
                }

                LaunchedEffect(showSettings, showPixelRefresher) {
                    if (showSettings && !showPixelRefresher) {
                        showSystemBars()
                    } else {
                        enableImmersiveFullscreen()
                    }
                }

                LaunchedEffect(Unit) {
                    if (settings.autoCheckUpdateOnLaunch) {
                        viewModel.checkForUpdates(silent = true)
                    }
                    if (settings.weatherAutoLocation &&
                        ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ACCESS_COARSE_LOCATION)
                        != PackageManager.PERMISSION_GRANTED
                    ) {
                        locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    }
                }

                val config = LocalConfiguration.current
                val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE

                // Manage orientation lock
                LaunchedEffect(settings.forceLandscape) {
                    requestedOrientation = if (settings.forceLandscape) {
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    } else {
                        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                }

                // Manage Keep-Screen-On (Landscape / Always) + Dark-Room System Sleep + Thermal Dim/Sleep + OLED Brightness
                val systemSleepActive =
                    (darkRoom.isDarkSleeping && settings.sleepMode == DarkSleepMode.SYSTEM_SCREEN_OFF) ||
                        (thermal.shouldThermalSleep && settings.sleepMode == DarkSleepMode.SYSTEM_SCREEN_OFF)

                val blackoutDimActive =
                    (darkRoom.isDarkSleeping && settings.sleepMode == DarkSleepMode.OLED_BLACKOUT) ||
                        thermal.shouldThermalSleep

                val keepScreenOn = showPixelRefresher || (!systemSleepActive &&
                    ((settings.keepScreenOnInLandscape && isLandscape) || settings.keepScreenOnAlways))

                var isStandbyDimActive by remember { mutableStateOf(false) }

                val targetWindowBrightness = OledProtectionPolicy.computeWindowBrightness(
                    standbyBrightness = settings.standbyBrightness,
                    autoDimByAmbientLight = settings.autoDimByAmbientLight,
                    light = light,
                    isSettingsOpen = showSettings && !showPixelRefresher,
                    isPixelRefresherOpen = showPixelRefresher,
                    isBlackoutOrSleep = blackoutDimActive || systemSleepActive,
                    isThermalDim = thermal.shouldDimScreen,
                    isStandbyDimActive = isStandbyDimActive
                )

                LaunchedEffect(keepScreenOn, targetWindowBrightness) {
                    if (keepScreenOn) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }

                    val lp = window.attributes
                    lp.screenBrightness = targetWindowBrightness
                    window.attributes = lp
                }

                // Re-apply wake word listener when permitted
                LaunchedEffect(settings.wakeWordEnabled) {
                    if (settings.wakeWordEnabled && hasAudioPermission()) {
                        viewModel.voiceManager.setWakeWordListening(true)
                    } else if (!settings.wakeWordEnabled) {
                        viewModel.voiceManager.setWakeWordListening(false)
                    }
                }

                if (showPixelRefresher) {
                    OledPixelRefresherOverlay(
                        durationSeconds = 180,
                        onFinish = { showPixelRefresher = false }
                    )
                } else if (showSettings) {
                    SettingsScreen(
                        settings = settings,
                        battery = battery,
                        light = light,
                        weather = weather,
                        localPhotoCount = photos.count { it.origin == PhotoOrigin.LOCAL },
                        googleCachedPhotoCount = photos.count { it.origin == PhotoOrigin.GOOGLE_PHOTOS },
                        googlePhotosStatus = googleStatus,
                        webhookLogs = webhookLogs,
                        updateUi = updateUi,
                        onUpdateSettings = { viewModel.updateSettings(it) },
                        onStartPixelRefresher = { showPixelRefresher = true },
                        onRequestLocationWeather = {
                            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                                == PackageManager.PERMISSION_GRANTED
                            ) {
                                viewModel.refreshWeather()
                                viewModel.showBanner("正在重新定位並更新天氣...")
                            } else {
                                locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                            }
                        },
                        onSearchWeatherCity = { viewModel.searchAndSetWeatherCity(it) },
                        onUpdateSmartHomeTile = { viewModel.updateSmartHomeTile(it) },
                        onLaunchMiHome = { viewModel.launchSmartHomeApp("com.xiaomi.smarthome", "米家") },
                        onLaunchGoogleHome = { viewModel.launchSmartHomeApp("com.google.android.apps.chromecast.app", "Google Home") },
                        onPickLocalPhotos = {
                            pickMultiplePhotosLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onPickLocalFolder = { pickFolderLauncher.launch(null) },
                        onClearLocalPhotos = { viewModel.clearLocalPhotos() },
                        onGoogleAuth = { viewModel.startGooglePhotosAuth { url -> openCustomTab(url) } },
                        onLaunchGooglePicker = { viewModel.launchGooglePhotosPicker { url -> openCustomTab(url) } },
                        onClearGooglePhotos = { viewModel.clearGooglePhotosCache() },
                        onDisconnectGoogle = { viewModel.disconnectGooglePhotos() },
                        onToggleWakeWord = { enabled ->
                            if (enabled && !hasAudioPermission()) {
                                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                viewModel.updateSettings { it.copy(wakeWordEnabled = true) }
                            } else {
                                viewModel.setWakeWordEnabled(enabled)
                            }
                        },
                        onLaunchSystemGemini = { viewModel.launchSystemGemini() },
                        onApplyPlugPreset = { viewModel.applySmartPlugPreset(it) },
                        onTestPlugOff = { viewModel.testTurnOffPlug() },
                        onTestPlugOn = { viewModel.testTurnOnPlug() },
                        onToggleBgService = { enabled ->
                            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                                != PackageManager.PERMISSION_GRANTED
                            ) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                viewModel.toggleBackgroundGuardService(enabled)
                            }
                        },
                        onOpenSystemBatterySettings = {
                            val msg = BatterySettingsHelper.openSystemBatteryProtection(this)
                            viewModel.showBanner(msg)
                        },
                        onCheckUpdates = { viewModel.checkForUpdates(silent = false) },
                        onDownloadAndInstallUpdate = { viewModel.downloadAndInstallUpdate() },
                        onRetryInstallUpdate = { viewModel.retryInstallDownloadedApk() },
                        onOpenInstallPermissionSettings = { viewModel.openInstallPermissionSettings() },
                        onCopyApkLink = {
                            val repo = settings.updateRepo.trim().ifBlank { "sam88612/DeskHub" }
                            val url = "https://github.com/$repo/releases/latest/download/DeskHub-latest.apk"
                            val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("DeskHub APK", url))
                            android.widget.Toast.makeText(this, "已複製 APK 下載連結，可直接貼給朋友！", android.widget.Toast.LENGTH_SHORT).show()
                            viewModel.showBanner("已複製 APK 下載連結")
                        },
                        onShareApp = {
                            val repo = settings.updateRepo.trim().ifBlank { "sam88612/DeskHub" }
                            val url = "https://github.com/$repo/releases/latest/download/DeskHub-latest.apk"
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "DeskHub — 舊手機變身 iPhone StandBy 桌面時鐘")
                                putExtra(Intent.EXTRA_TEXT, "推薦你這個把舊安卓手機變成 iPhone 待機時鐘的 App（DeskHub），點連結直接下載最新版 APK：\n$url")
                            }
                            startActivity(Intent.createChooser(sendIntent, "分享 DeskHub 給朋友"))
                        },
                        onBack = {
                            showSettings = false
                            enableImmersiveFullscreen()
                        }
                    )
                } else {
                    DeskScreen(
                        settings = settings,
                        battery = battery,
                        light = light,
                        darkRoom = darkRoom,
                        thermal = thermal,
                        weather = weather,
                        photos = photos,
                        geminiUi = geminiUi,
                        voiceState = voiceState,
                        partialTranscript = partialTranscript,
                        statusBanner = statusBanner,
                        onSwitchMode = { mode -> viewModel.updateSettings { it.copy(displayMode = mode) } },
                        onCycleDisplayPage = { step -> viewModel.cycleDisplayPage(step) },
                        onCycleSplitClock = { step -> viewModel.cycleSplitClock(step) },
                        onCycleSplitInfo = { step -> viewModel.cycleSplitInfoWidget(step) },
                        onSwapSplitSides = { viewModel.swapSplitSides() },
                        onCycleFullClock = { step -> viewModel.cycleFullClockStyle(step) },
                        onCycleClockTheme = { viewModel.cycleClockTheme() },
                        onSelectClockTheme = { theme -> viewModel.selectClockTheme(theme) },
                        onRefreshWeather = { viewModel.refreshWeather() },
                        onToggleSmartHomeTile = { tile -> viewModel.toggleSmartHomeTile(tile) },
                        onOpenGemini = {
                            if (hasAudioPermission()) {
                                viewModel.openGeminiOverlay(startVoiceImmediately = true)
                            } else {
                                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        onLaunchSystemGemini = { viewModel.launchSystemGemini() },
                        onStartVoice = {
                            if (hasAudioPermission()) {
                                viewModel.voiceManager.startCommandListening()
                            } else {
                                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        onSendGeminiText = { viewModel.sendGeminiPrompt(it) },
                        onDismissGemini = { viewModel.closeGeminiOverlay() },
                        onWakeFromSleep = { viewModel.wakeScreenTemporarily() },
                        onOpenSettings = { showSettings = true },
                        onStandbyDimActiveChanged = { isStandbyDimActive = it }
                    )
                }

                if (updateUi.showPromptDialog && updateUi.release != null) {
                    com.deskhub.app.ui.desk.UpdateAvailableDialog(
                        updateUi = updateUi,
                        onDownloadAndInstall = { viewModel.downloadAndInstallUpdate() },
                        onRetryInstall = { viewModel.retryInstallDownloadedApk() },
                        onOpenPermissionSettings = { viewModel.openInstallPermissionSettings() },
                        onDismiss = { viewModel.dismissUpdateDialog() }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntentForOAuth(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enableImmersiveFullscreen()
    }

    private fun handleIntentForOAuth(intent: Intent?) {
        val data: Uri = intent?.data ?: return
        if (data.scheme == "com.deskhub.app" || data.scheme == "deskhub") {
            viewModel.handleOAuthRedirect(data)
        }
    }

    private fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun openCustomTab(url: String) {
        runCatching {
            CustomTabsIntent.Builder().build().launchUrl(this, Uri.parse(url))
        }.onFailure {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun enableImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun showSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.show(WindowInsetsCompat.Type.systemBars())
    }
}
