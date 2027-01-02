package com.deskhub.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.deskhub.app.battery.BatteryGuardService
import com.deskhub.app.battery.BatteryState
import com.deskhub.app.battery.ChargeCommand
import com.deskhub.app.battery.WebhookLogEntry
import com.deskhub.app.data.ClockTheme
import com.deskhub.app.data.DeskHubSettings
import com.deskhub.app.data.DisplayMode
import com.deskhub.app.data.FullClockStyle
import com.deskhub.app.data.SmartHomeTile
import com.deskhub.app.data.SmartPlugPreset
import com.deskhub.app.data.SplitClockStyle
import com.deskhub.app.data.SplitInfoWidget
import com.deskhub.app.gemini.GeminiToolExecutor
import com.deskhub.app.gemini.VoiceAssistantManager
import com.deskhub.app.gemini.VoiceState
import com.deskhub.app.photos.DeskPhoto
import com.deskhub.app.sensor.DarkRoomSleepPolicy
import com.deskhub.app.sensor.DarkRoomState
import com.deskhub.app.sensor.LightReading
import com.deskhub.app.update.ReleaseInfo
import com.deskhub.app.weather.WeatherState
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class GeminiUiState(
    val visible: Boolean = false,
    val userText: String = "",
    val replyText: String = "",
    val toolBadges: List<String> = emptyList(),
    val errorText: String? = null,
    val isBusy: Boolean = false
)

data class ThermalProtectionState(
    val isOverheating: Boolean = false,
    val shouldDimScreen: Boolean = false,
    val shouldThermalSleep: Boolean = false
)

data class UpdateUiState(
    val isChecking: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Int = 0,
    val release: ReleaseInfo? = null,
    val downloadedApk: File? = null,
    val needsInstallPermission: Boolean = false,
    val showPromptDialog: Boolean = false,
    val statusMessage: String? = null
)

class DeskHubViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as DeskHubApplication
    private val settingsRepo = app.settingsRepository
    private val darkPolicy = DarkRoomSleepPolicy()

    val settings: StateFlow<DeskHubSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, DeskHubSettings())

    val batteryState: StateFlow<BatteryState> = app.batteryMonitor.state
    val lightReading: StateFlow<LightReading> = app.ambientLightMonitor.reading
    val webhookLogs: StateFlow<List<WebhookLogEntry>> = app.smartPlugController.logs

    private val _darkRoomState = MutableStateFlow(DarkRoomState())
    val darkRoomState: StateFlow<DarkRoomState> = _darkRoomState.asStateFlow()

    private val _thermalState = MutableStateFlow(ThermalProtectionState())
    val thermalState: StateFlow<ThermalProtectionState> = _thermalState.asStateFlow()

    private val _updateUi = MutableStateFlow(UpdateUiState())
    val updateUi: StateFlow<UpdateUiState> = _updateUi.asStateFlow()

    private val _weatherState = MutableStateFlow(WeatherState())
    val weatherState: StateFlow<WeatherState> = _weatherState.asStateFlow()

    private val _photos = MutableStateFlow<List<DeskPhoto>>(emptyList())
    val photos: StateFlow<List<DeskPhoto>> = _photos.asStateFlow()

    private val _googlePhotosStatus = MutableStateFlow<String?>(null)
    val googlePhotosStatus: StateFlow<String?> = _googlePhotosStatus.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _geminiUi = MutableStateFlow(GeminiUiState())
    val geminiUi: StateFlow<GeminiUiState> = _geminiUi.asStateFlow()

    private var pendingPkceVerifier: String? = null
    private var pendingPickerBrowserCallback: ((String) -> Unit)? = null

    private val toolExecutor = GeminiToolExecutor(
        context = app,
        onSwitchDisplayMode = { mode ->
            updateSettings {
                if (mode == DisplayMode.PHOTO_FRAME) {
                    it.copy(displayMode = DisplayMode.CLOCK, fullClockStyle = FullClockStyle.PHOTO_FRAME)
                } else {
                    it.copy(displayMode = mode)
                }
            }
        },
        onSetSleep = { sleep ->
            if (sleep) {
                darkPolicy.forceSleep()
                _darkRoomState.value = DarkRoomState(isDarkSleeping = true)
            } else {
                wakeScreenTemporarily()
            }
        },
        getBatteryState = { batteryState.value },
        getLightReading = { lightReading.value }
    )

    val voiceManager: VoiceAssistantManager = VoiceAssistantManager(
        context = app,
        onCommandRecognized = { spoken -> sendGeminiPrompt(spoken) },
        onWakeWordDetected = { remaining ->
            wakeScreenTemporarily()
            _geminiUi.value = _geminiUi.value.copy(
                visible = true,
                userText = remaining ?: "正在聆听...",
                errorText = null
            )
        },
        onErrorMessage = { err ->
            _geminiUi.value = _geminiUi.value.copy(
                visible = true,
                errorText = err,
                isBusy = false
            )
        }
    )

    val voiceState: StateFlow<VoiceState> = voiceManager.voiceState
    val partialTranscript: StateFlow<String> = voiceManager.partialTranscript

    init {
        app.batteryMonitor.start()
        app.ambientLightMonitor.start()

        // Reload photos whenever relevant settings change
        viewModelScope.launch {
            settings.collect { s ->
                voiceManager.configure(s.speechLanguageTag, s.wakeWords)
                reloadPhotos(s)
            }
        }

        // Periodic live weather refresh (startup + every 30 minutes)
        viewModelScope.launch {
            while (true) {
                refreshWeather()
                delay(30 * 60 * 1000L)
            }
        }

        // 1-second evaluation loop for dark-room auto sleep, thermal guard, and smart plug rules
        viewModelScope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                val s = settings.value
                val light = lightReading.value
                val battery = batteryState.value

                // 1. Evaluate Dark Room + Scheduled Auto-Off / Auto-On Sleep Policy
                val localNow = java.time.LocalTime.now()
                _darkRoomState.value = darkPolicy.evaluate(
                    enabled = s.darkRoomSleepEnabled && light.hasSensor,
                    lux = if (light.hasSensor) light.lux else -1f,
                    darkThresholdLux = s.darkLuxThreshold,
                    wakeThresholdLux = s.wakeLuxThreshold,
                    darkDelaySeconds = s.darkDelaySeconds,
                    wakeOnLightReturn = s.wakeOnLightReturn,
                    nowMs = now,
                    scheduleEnabled = s.scheduleSleepEnabled,
                    nowHour = localNow.hour,
                    nowMinute = localNow.minute,
                    sleepHour = s.scheduleSleepHour,
                    sleepMinute = s.scheduleSleepMinute,
                    wakeHour = s.scheduleWakeHour,
                    wakeMinute = s.scheduleWakeMinute
                )

                // 2. Evaluate Battery & Thermal Guard
                val overheating = battery.temperatureCelsius >= s.maxSafeTempCelsius &&
                    battery.temperatureCelsius > 0f
                val warningHot = battery.temperatureCelsius >= (s.maxSafeTempCelsius - 2f) &&
                    battery.temperatureCelsius > 0f

                _thermalState.value = ThermalProtectionState(
                    isOverheating = overheating,
                    shouldDimScreen = s.thermalDimProtection && warningHot,
                    shouldThermalSleep = s.thermalAutoSleep && overheating
                )

                // If background service is NOT running, evaluate smart plug webhooks from foreground VM
                if (!s.backgroundGuardServiceEnabled) {
                    val decision = app.chargeRuleEngine.evaluate(
                        enabled = s.batteryGuardEnabled,
                        levelPercent = battery.levelPercent,
                        isCharging = battery.isCharging,
                        temperatureCelsius = battery.temperatureCelsius,
                        stopPercent = s.chargeStopPercent,
                        resumePercent = s.chargeResumePercent,
                        maxSafeTempCelsius = s.maxSafeTempCelsius,
                        nowMs = now
                    )
                    when (decision.command) {
                        ChargeCommand.TURN_OFF_PLUG -> {
                            launch { app.smartPlugController.triggerTurnOff(s, decision.reason) }
                        }
                        ChargeCommand.TURN_ON_PLUG -> {
                            launch { app.smartPlugController.triggerTurnOn(s, decision.reason) }
                        }
                        ChargeCommand.NONE -> Unit
                    }
                }

                delay(1000L)
            }
        }
    }

    fun updateSettings(transform: (DeskHubSettings) -> DeskHubSettings) {
        viewModelScope.launch {
            settingsRepo.update(transform)
        }
    }

    fun wakeScreenTemporarily() {
        darkPolicy.wakeTemporarily(System.currentTimeMillis(), graceSeconds = 30)
        _darkRoomState.value = DarkRoomState(isDarkSleeping = false)
    }

    fun enterManualSleep() {
        darkPolicy.forceSleep()
        _darkRoomState.value = DarkRoomState(isDarkSleeping = true)
    }

    fun reloadPhotos(currentSettings: DeskHubSettings = settings.value) {
        viewModelScope.launch {
            _photos.value = app.photoRepository.loadPhotos(currentSettings)
        }
    }

    fun addLocalPhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val incoming = uris.map { it.toString() }
        updateSettings { s ->
            s.copy(localPhotoUris = (s.localPhotoUris + incoming).distinct())
        }
        showBanner("已添加 ${uris.size} 张本地照片")
    }

    fun setLocalFolder(treeUri: Uri?) {
        updateSettings { it.copy(localFolderUri = treeUri?.toString().orEmpty()) }
        if (treeUri != null) showBanner("已绑定本地相册文件夹")
    }

    fun clearLocalPhotos() {
        updateSettings { it.copy(localPhotoUris = emptyList(), localFolderUri = "") }
        showBanner("已清空本地照片列表")
    }

    // --- Google Photos Picker OAuth + Session ---

    fun startGooglePhotosAuth(openBrowserUrl: (String) -> Unit) {
        val clientId = settings.value.googleOAuthClientId.trim()
        if (clientId.isBlank()) {
            _googlePhotosStatus.value = "请先填写 Google Cloud OAuth Client ID（Android 或桌面应用类型）"
            return
        }
        val req = app.googlePhotosPickerClient.buildPkceAuthRequest(clientId)
        pendingPkceVerifier = req.codeVerifier
        _googlePhotosStatus.value = "正在打开 Google 账号授权..."
        openBrowserUrl(req.authUrl)
    }

    fun handleOAuthRedirect(uri: Uri) {
        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            _googlePhotosStatus.value = "Google 授权取消或失败：$error"
            return
        }
        val code = uri.getQueryParameter("code")
        val verifier = pendingPkceVerifier
        if (code.isNullOrBlank() || verifier.isNullOrBlank()) {
            return
        }
        pendingPkceVerifier = null

        viewModelScope.launch {
            _googlePhotosStatus.value = "正在交换授权 Token..."
            val clientId = settings.value.googleOAuthClientId.trim()
            val result = app.googlePhotosPickerClient.exchangeAuthCode(clientId, code, verifier)
            result.onSuccess { token ->
                val expiry = System.currentTimeMillis() + (token.expiresIn * 1000L)
                settingsRepo.update { s ->
                    s.copy(
                        googleAccessToken = token.accessToken,
                        googleRefreshToken = token.refreshToken ?: s.googleRefreshToken,
                        googleTokenExpiryEpochMs = expiry
                    )
                }
                _googlePhotosStatus.value = "Google 账号授权成功！现在可以点击「从 Google Photos 挑选照片」。"
                showBanner("Google Photos 授权成功")
            }.onFailure { ex ->
                _googlePhotosStatus.value = "授权失败：${ex.message}"
            }
        }
    }

    fun launchGooglePhotosPicker(openBrowserUrl: (String) -> Unit) {
        viewModelScope.launch {
            val accessToken = ensureValidGoogleAccessToken()
            if (accessToken == null) {
                _googlePhotosStatus.value = "请先完成 Google 账号授权登录"
                return@launch
            }
            _googlePhotosStatus.value = "正在创建 Google Photos 选图会话..."
            val sessionRes = app.googlePhotosPickerClient.createPickerSession(accessToken)
            sessionRes.onSuccess { session ->
                if (session.pickerUri.isBlank()) {
                    _googlePhotosStatus.value = "未获取到选图链接，请重试"
                    return@onSuccess
                }
                _googlePhotosStatus.value = "请在打开的 Google Photos 页面中勾选照片并点击完成，App 正在自动等待同步..."
                openBrowserUrl(session.pickerUri)

                val pollRes = app.googlePhotosPickerClient.pollSessionUntilReady(accessToken, session.id)
                pollRes.onSuccess { ready ->
                    if (!ready) {
                        _googlePhotosStatus.value = "选图等待超时，请重新点击「挑选照片」"
                        return@onSuccess
                    }
                    _googlePhotosStatus.value = "已检测到选图完成，正在下载并缓存照片到桌面相簿..."
                    val dlRes = app.googlePhotosPickerClient.fetchAndCachePickedPhotos(accessToken, session.id)
                    dlRes.onSuccess { count ->
                        _googlePhotosStatus.value = "同步完成！已缓存 $count 张 Google Photos 照片。"
                        reloadPhotos()
                        showBanner("已同步 $count 张 Google Photos 照片")
                    }.onFailure { ex ->
                        _googlePhotosStatus.value = "下载照片失败：${ex.message}"
                    }
                }.onFailure { ex ->
                    _googlePhotosStatus.value = "等待选图状态失败：${ex.message}"
                }
            }.onFailure { ex ->
                _googlePhotosStatus.value = "创建选图会话失败：${ex.message}"
            }
        }
    }

    fun clearGooglePhotosCache() {
        app.googlePhotosPickerClient.clearCachedPhotos()
        reloadPhotos()
        _googlePhotosStatus.value = "已清除 Google Photos 缓存照片"
    }

    fun disconnectGooglePhotos() {
        updateSettings {
            it.copy(
                googleAccessToken = "",
                googleRefreshToken = "",
                googleTokenExpiryEpochMs = 0L
            )
        }
        _googlePhotosStatus.value = "已断开 Google 账号连接"
    }

    private suspend fun ensureValidGoogleAccessToken(): String? {
        val s = settings.value
        if (s.googleAccessToken.isNotBlank() &&
            System.currentTimeMillis() < s.googleTokenExpiryEpochMs - 60_000L
        ) {
            return s.googleAccessToken
        }
        if (s.googleRefreshToken.isNotBlank() && s.googleOAuthClientId.isNotBlank()) {
            val refreshed = app.googlePhotosPickerClient.refreshAccessToken(
                s.googleOAuthClientId,
                s.googleRefreshToken
            ).getOrNull()
            if (refreshed != null && refreshed.accessToken.isNotBlank()) {
                val expiry = System.currentTimeMillis() + (refreshed.expiresIn * 1000L)
                settingsRepo.update {
                    it.copy(
                        googleAccessToken = refreshed.accessToken,
                        googleTokenExpiryEpochMs = expiry
                    )
                }
                return refreshed.accessToken
            }
        }
        return s.googleAccessToken.takeIf { it.isNotBlank() }
    }

    // --- Gemini Assistant ---

    fun openGeminiOverlay(startVoiceImmediately: Boolean = true) {
        wakeScreenTemporarily()
        _geminiUi.value = _geminiUi.value.copy(visible = true, errorText = null)
        if (startVoiceImmediately) {
            voiceManager.startCommandListening()
        }
    }

    fun closeGeminiOverlay() {
        _geminiUi.value = _geminiUi.value.copy(visible = false)
        voiceManager.returnToIdleOrWake()
    }

    fun sendGeminiPrompt(prompt: String) {
        val trimmed = prompt.trim()
        if (trimmed.isBlank()) return
        val s = settings.value

        _geminiUi.value = GeminiUiState(
            visible = true,
            userText = trimmed,
            replyText = "",
            toolBadges = emptyList(),
            errorText = null,
            isBusy = true
        )
        voiceManager.setThinking()

        viewModelScope.launch {
            val result = app.geminiApiClient.chatWithTools(
                apiKey = s.geminiApiKey,
                model = s.geminiModel,
                userMessage = trimmed,
                onExecuteTool = { call -> toolExecutor.execute(call) }
            )
            result.onSuccess { turn ->
                _geminiUi.value = GeminiUiState(
                    visible = true,
                    userText = trimmed,
                    replyText = turn.text,
                    toolBadges = turn.executedTools,
                    errorText = null,
                    isBusy = false
                )
                voiceManager.speak(turn.text, s.ttsEnabled)
            }.onFailure { ex ->
                _geminiUi.value = GeminiUiState(
                    visible = true,
                    userText = trimmed,
                    replyText = "",
                    toolBadges = emptyList(),
                    errorText = ex.message ?: "请求 Gemini 失败",
                    isBusy = false
                )
                voiceManager.returnToIdleOrWake()
            }
        }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        updateSettings { it.copy(wakeWordEnabled = enabled) }
        voiceManager.setWakeWordListening(enabled)
    }

    fun launchSystemGemini(): Boolean {
        val ok = VoiceAssistantManager.launchSystemGemini(app)
        if (!ok) {
            showBanner("未检测到系统 Gemini / Google 语音助手，请确认已安装 Google / Gemini App")
        }
        return ok
    }

    // --- Smart Plug Presets & Tests ---

    fun applySmartPlugPreset(preset: SmartPlugPreset) {
        updateSettings { s ->
            when (preset) {
                SmartPlugPreset.HOME_ASSISTANT -> s.copy(
                    smartPlugPreset = preset,
                    webhookOffUrl = "http://192.168.1.100:8123/api/services/switch/turn_off",
                    webhookOffMethod = "POST",
                    webhookOffHeaders = "Authorization: Bearer YOUR_HA_LONG_LIVED_TOKEN",
                    webhookOffBody = """{"entity_id": "switch.desk_phone_charger"}""",
                    webhookOnUrl = "http://192.168.1.100:8123/api/services/switch/turn_on",
                    webhookOnMethod = "POST",
                    webhookOnHeaders = "Authorization: Bearer YOUR_HA_LONG_LIVED_TOKEN",
                    webhookOnBody = """{"entity_id": "switch.desk_phone_charger"}"""
                )
                SmartPlugPreset.IFTTT -> s.copy(
                    smartPlugPreset = preset,
                    webhookOffUrl = "https://maker.ifttt.com/trigger/phone_charger_off/with/key/YOUR_IFTTT_KEY",
                    webhookOffMethod = "POST",
                    webhookOffHeaders = "",
                    webhookOffBody = "{}",
                    webhookOnUrl = "https://maker.ifttt.com/trigger/phone_charger_on/with/key/YOUR_IFTTT_KEY",
                    webhookOnMethod = "POST",
                    webhookOnHeaders = "",
                    webhookOnBody = "{}"
                )
                SmartPlugPreset.SHELLY -> s.copy(
                    smartPlugPreset = preset,
                    webhookOffUrl = "http://192.168.1.120/relay/0?turn=off",
                    webhookOffMethod = "GET",
                    webhookOffHeaders = "",
                    webhookOffBody = "",
                    webhookOnUrl = "http://192.168.1.120/relay/0?turn=on",
                    webhookOnMethod = "GET",
                    webhookOnHeaders = "",
                    webhookOnBody = ""
                )
                SmartPlugPreset.CUSTOM -> s.copy(smartPlugPreset = preset)
            }
        }
    }

    fun testTurnOffPlug() {
        viewModelScope.launch {
            val ok = app.smartPlugController.triggerTurnOff(settings.value, "手动测试")
            showBanner(if (ok) "断电 Webhook 测试成功" else "断电 Webhook 测试失败，请查看下方日志")
        }
    }

    fun testTurnOnPlug() {
        viewModelScope.launch {
            val ok = app.smartPlugController.triggerTurnOn(settings.value, "手动测试")
            showBanner(if (ok) "通电 Webhook 测试成功" else "通电 Webhook 测试失败，请查看下方日志")
        }
    }

    fun toggleBackgroundGuardService(enabled: Boolean) {
        updateSettings { it.copy(backgroundGuardServiceEnabled = enabled) }
        if (enabled) {
            BatteryGuardService.start(app)
            showBanner("已开启后台电池守护服务")
        } else {
            BatteryGuardService.stop(app)
            showBanner("已关闭后台电池守护服务")
        }
    }

    fun showBanner(message: String) {
        _statusBanner.value = message
        viewModelScope.launch {
            delay(3500L)
            if (_statusBanner.value == message) {
                _statusBanner.value = null
            }
        }
    }

    // --- In-App GitHub Release Self-Update ---

    fun checkForUpdates(silent: Boolean = false) {
        if (_updateUi.value.isChecking || _updateUi.value.isDownloading) return
        val repo = settings.value.updateRepo.trim()
        _updateUi.value = _updateUi.value.copy(
            isChecking = true,
            statusMessage = if (silent) null else "正在从 GitHub ($repo) 检查最新版本..."
        )
        viewModelScope.launch {
            val res = app.appUpdateManager.checkLatestRelease(repo, BuildConfig.VERSION_NAME)
            res.onSuccess { release ->
                val msg = if (release.isNewer) {
                    "发现新版本 ${release.tagName}！点击下方按钮即可一键下载安装。"
                } else {
                    "当前已是最新版本 (v${BuildConfig.VERSION_NAME})，最新 Release 为 ${release.tagName}。"
                }
                _updateUi.value = _updateUi.value.copy(
                    isChecking = false,
                    release = release,
                    showPromptDialog = release.isNewer,
                    statusMessage = msg
                )
            }.onFailure { ex ->
                _updateUi.value = _updateUi.value.copy(
                    isChecking = false,
                    statusMessage = if (silent) null else "检查更新失败：${ex.message}"
                )
            }
        }
    }

    fun dismissUpdateDialog() {
        if (_updateUi.value.isDownloading) return
        _updateUi.value = _updateUi.value.copy(showPromptDialog = false)
    }

    fun downloadAndInstallUpdate() {
        val release = _updateUi.value.release ?: return
        if (_updateUi.value.isDownloading) return

        _updateUi.value = _updateUi.value.copy(
            isDownloading = true,
            downloadProgress = 0,
            needsInstallPermission = false,
            statusMessage = "正在下载 ${release.tagName} APK..."
        )

        viewModelScope.launch {
            val dl = app.appUpdateManager.downloadApk(release.apkDownloadUrl) { pct ->
                _updateUi.value = _updateUi.value.copy(downloadProgress = pct)
            }
            dl.onSuccess { apkFile ->
                _updateUi.value = _updateUi.value.copy(
                    isDownloading = false,
                    downloadProgress = 100,
                    downloadedApk = apkFile
                )
                installApkOrRequestPermission(apkFile)
            }.onFailure { ex ->
                _updateUi.value = _updateUi.value.copy(
                    isDownloading = false,
                    statusMessage = "下载失败：${ex.message}"
                )
            }
        }
    }

    fun retryInstallDownloadedApk() {
        val apkFile = _updateUi.value.downloadedApk ?: return
        installApkOrRequestPermission(apkFile)
    }

    fun openInstallPermissionSettings() {
        app.appUpdateManager.openInstallUnknownAppsSettings()
    }

    private fun installApkOrRequestPermission(apkFile: File) {
        if (!app.appUpdateManager.canRequestPackageInstalls()) {
            _updateUi.value = _updateUi.value.copy(
                needsInstallPermission = true,
                statusMessage = "请先允许 DeskHub「安装未知应用」，授权后返回点击「立即安装」"
            )
            app.appUpdateManager.openInstallUnknownAppsSettings()
            return
        }
        val launchRes = app.appUpdateManager.launchApkInstaller(apkFile)
        launchRes.onSuccess {
            _updateUi.value = _updateUi.value.copy(
                needsInstallPermission = false,
                statusMessage = "已调起系统安装器，请点击「更新 / 安装」完成升级"
            )
        }.onFailure { ex ->
            _updateUi.value = _updateUi.value.copy(
                statusMessage = "无法启动系统安装器：${ex.message}"
            )
        }
    }

    // --- Weather & StandBy Widgets & Smart Home ---

    fun refreshWeather() {
        viewModelScope.launch {
            var s = settings.value
            _weatherState.value = _weatherState.value.copy(
                city = s.weatherCity,
                isLoading = true,
                error = null
            )

            if (s.weatherAutoLocation) {
                val locRes = app.deviceLocationResolver.resolveLocation()
                locRes.onSuccess { loc ->
                    settingsRepo.update { cur ->
                        cur.copy(
                            weatherCity = loc.cityLabel,
                            weatherLatitude = loc.latitude,
                            weatherLongitude = loc.longitude
                        )
                    }
                    s = s.copy(
                        weatherCity = loc.cityLabel,
                        weatherLatitude = loc.latitude,
                        weatherLongitude = loc.longitude
                    )
                }
            }

            val res = app.weatherClient.fetchWeather(s.weatherCity, s.weatherLatitude, s.weatherLongitude)
            res.onSuccess { w ->
                _weatherState.value = w
            }.onFailure {
                _weatherState.value = _weatherState.value.copy(
                    city = s.weatherCity,
                    isLoading = false,
                    error = "天氣暫時無法更新"
                )
            }
        }
    }

    fun searchAndSetWeatherCity(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            showBanner("正在搜尋城市「$trimmed」...")
            val res = app.weatherClient.searchCity(trimmed)
            res.onSuccess { city ->
                settingsRepo.update { s ->
                    s.copy(
                        weatherAutoLocation = false,
                        weatherCity = city.name,
                        weatherLatitude = city.latitude,
                        weatherLongitude = city.longitude
                    )
                }
                val weatherRes = app.weatherClient.fetchWeather(city.name, city.latitude, city.longitude)
                weatherRes.onSuccess { _weatherState.value = it }
                showBanner("已切換天氣地區：${city.name}")
            }.onFailure { ex ->
                showBanner(ex.message ?: "找不到該城市")
            }
        }
    }

    fun launchSmartHomeApp(packageName: String, appLabel: String) {
        val launchIntent = app.packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent != null) {
            launchIntent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            app.startActivity(launchIntent)
        } else {
            showBanner("此手機尚未安裝 $appLabel App")
        }
    }

    fun cycleSplitClock(step: Int) {
        val all = SplitClockStyle.entries
        val idx = all.indexOf(settings.value.splitClockStyle).coerceAtLeast(0)
        val next = all[(idx + step + all.size) % all.size]
        updateSettings { it.copy(splitClockStyle = next) }
        showBanner("時鐘樣式：${next.label}")
    }

    fun cycleSplitInfoWidget(step: Int) {
        val all = settings.value.enabledSplitInfoWidgets()
        if (all.isEmpty()) return
        val idx = all.indexOf(settings.value.splitInfoWidget).coerceAtLeast(0)
        val next = all[(idx + step + all.size) % all.size]
        updateSettings { it.copy(splitInfoWidget = next) }
        showBanner("資訊卡片：${next.label}")
    }

    fun swapSplitSides() {
        updateSettings { it.copy(swapSplitSides = !it.swapSplitSides) }
    }

    fun cycleFullClockStyle(step: Int) {
        val all = settings.value.enabledFullClockStyles()
        if (all.isEmpty()) return
        val currentStyle = if (settings.value.displayMode == DisplayMode.PHOTO_FRAME) {
            FullClockStyle.PHOTO_FRAME
        } else {
            settings.value.fullClockStyle
        }
        val idx = all.indexOf(currentStyle).coerceAtLeast(0)
        val next = all[(idx + step + all.size) % all.size]
        updateSettings { it.copy(displayMode = DisplayMode.CLOCK, fullClockStyle = next) }
    }

    fun cycleClockTheme() {
        val all = ClockTheme.entries
        val idx = all.indexOf(settings.value.clockTheme).coerceAtLeast(0)
        val next = all[(idx + 1) % all.size]
        updateSettings { it.copy(clockTheme = next) }
    }

    fun selectClockTheme(theme: ClockTheme) {
        updateSettings { it.copy(clockTheme = theme) }
    }

    fun cycleDisplayPage(step: Int) {
        val pages = listOf(DisplayMode.SPLIT, DisplayMode.CLOCK)
        val current = if (settings.value.displayMode == DisplayMode.SPLIT) DisplayMode.SPLIT else DisplayMode.CLOCK
        val idx = pages.indexOf(current).coerceAtLeast(0)
        val next = pages[(idx + step + pages.size) % pages.size]
        updateSettings { it.copy(displayMode = next) }
    }

    fun toggleSmartHomeTile(tile: SmartHomeTile) {
        val targetOn = !tile.isOn
        updateSettings { s ->
            s.copy(
                smartHomeTiles = s.smartHomeTiles.map {
                    if (it.id == tile.id) it.copy(isOn = targetOn) else it
                }
            )
        }
        val url = if (targetOn) tile.onUrl else tile.offUrl
        val body = if (targetOn) tile.onBody else tile.offBody
        val actionText = "${tile.room} ${tile.name} → ${if (targetOn) "開啟" else "關閉"}"

        if (url.isNotBlank()) {
            viewModelScope.launch {
                val ok = app.smartPlugController.triggerCustomWebhook(
                    actionLabel = actionText,
                    url = url,
                    method = tile.method,
                    headers = tile.headers,
                    body = body
                )
                showBanner(if (ok) "已執行：$actionText" else "$actionText（Webhook 請求失敗）")
            }
        } else {
            showBanner(actionText)
        }
    }

    fun updateSmartHomeTile(updated: SmartHomeTile) {
        updateSettings { s ->
            s.copy(
                smartHomeTiles = s.smartHomeTiles.map {
                    if (it.id == updated.id) updated else it
                }
            )
        }
    }

    override fun onCleared() {
        voiceManager.destroy()
        super.onCleared()
    }
}
