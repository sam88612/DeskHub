package com.deskhub.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import android.app.TimePickerDialog
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deskhub.app.BuildConfig
import com.deskhub.app.UpdateUiState
import com.deskhub.app.battery.BatteryState
import com.deskhub.app.battery.WebhookLogEntry
import com.deskhub.app.data.ClockTheme
import com.deskhub.app.data.DeskHubSettings
import com.deskhub.app.data.DisplayMode
import com.deskhub.app.data.FullClockStyle
import com.deskhub.app.data.PhotoSource
import com.deskhub.app.data.SmartHomeIcon
import com.deskhub.app.data.SmartHomeTile
import com.deskhub.app.data.SmartPlugPreset
import com.deskhub.app.data.SplitClockStyle
import com.deskhub.app.data.SplitInfoWidget
import com.deskhub.app.photos.DeskPhoto
import com.deskhub.app.sensor.LightReading
import com.deskhub.app.ui.desk.FullScreenStandByClock
import com.deskhub.app.ui.desk.SplitClockPane
import com.deskhub.app.ui.desk.SplitInfoPane
import com.deskhub.app.ui.desk.ThemeSwatchCircle
import com.deskhub.app.ui.theme.DeskColors
import com.deskhub.app.weather.WeatherState
import kotlin.math.roundToInt

private enum class SettingsTab(val label: String, val icon: ImageVector) {
    DISPLAY("畫面版面", Icons.Rounded.Schedule),
    MEDIA_HOME("相簿家電", Icons.Rounded.PhotoLibrary),
    BATTERY_UPDATE("電池與更新", Icons.Rounded.BatteryChargingFull)
}

@Composable
fun SettingsScreen(
    settings: DeskHubSettings,
    battery: BatteryState,
    light: LightReading,
    weather: WeatherState,
    localPhotoCount: Int,
    googleCachedPhotoCount: Int,
    googlePhotosStatus: String?,
    webhookLogs: List<WebhookLogEntry>,
    updateUi: UpdateUiState,
    onUpdateSettings: ((DeskHubSettings) -> DeskHubSettings) -> Unit,
    onRequestLocationWeather: () -> Unit,
    onSearchWeatherCity: (String) -> Unit,
    onUpdateSmartHomeTile: (SmartHomeTile) -> Unit,
    onLaunchMiHome: () -> Unit,
    onLaunchGoogleHome: () -> Unit,
    onPickLocalPhotos: () -> Unit,
    onPickLocalFolder: () -> Unit,
    onClearLocalPhotos: () -> Unit,
    onGoogleAuth: () -> Unit,
    onLaunchGooglePicker: () -> Unit,
    onClearGooglePhotos: () -> Unit,
    onDisconnectGoogle: () -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onLaunchSystemGemini: () -> Unit,
    onApplyPlugPreset: (SmartPlugPreset) -> Unit,
    onTestPlugOff: () -> Unit,
    onTestPlugOn: () -> Unit,
    onToggleBgService: (Boolean) -> Unit,
    onOpenSystemBatterySettings: () -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadAndInstallUpdate: () -> Unit,
    onRetryInstallUpdate: () -> Unit,
    onOpenInstallPermissionSettings: () -> Unit,
    onCopyApkLink: () -> Unit,
    onShareApp: () -> Unit,
    onBack: () -> Unit,
    onStartPixelRefresher: () -> Unit = {}
) {
    var activeTab by remember { mutableStateOf(SettingsTab.DISPLAY) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DeskColors.DeepObsidian)
            .safeDrawingPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        // Row 1: Clean Title Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回桌面",
                        tint = DeskColors.TextPrimary
                    )
                }
                Text(
                    text = "DeskHub 設定",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = DeskColors.TextPrimary
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(DeskColors.SurfaceCard)
                    .border(1.dp, DeskColors.DividerSubtle, RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = DeskColors.AccentBlue
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Row 2: Clean 3-Tab Bar (even roomier on large-font phones!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SettingsTab.entries.forEach { tab ->
                val selected = tab == activeTab
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) Color(0xFF1D3557) else DeskColors.SurfaceCard)
                        .border(
                            1.dp,
                            if (selected) DeskColors.AccentBlue else DeskColors.DividerSubtle,
                            RoundedCornerShape(14.dp)
                        )
                        .clickable { activeTab = tab }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = null,
                        tint = if (selected) DeskColors.AccentBlue else DeskColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = tab.label,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) DeskColors.TextPrimary else DeskColors.TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Tab Content
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (activeTab) {
                SettingsTab.DISPLAY -> DisplayAndLayoutSection(
                    settings = settings,
                    battery = battery,
                    light = light,
                    weather = weather,
                    onUpdate = onUpdateSettings,
                    onRequestLocationWeather = onRequestLocationWeather,
                    onSearchWeatherCity = onSearchWeatherCity,
                    onStartPixelRefresher = onStartPixelRefresher
                )
                SettingsTab.MEDIA_HOME -> MediaAndSmartHomeSection(
                    settings = settings,
                    localPhotoCount = localPhotoCount,
                    googleCachedPhotoCount = googleCachedPhotoCount,
                    googlePhotosStatus = googlePhotosStatus,
                    onUpdateSettings = onUpdateSettings,
                    onUpdateSmartHomeTile = onUpdateSmartHomeTile,
                    onLaunchMiHome = onLaunchMiHome,
                    onLaunchGoogleHome = onLaunchGoogleHome,
                    onPickLocalPhotos = onPickLocalPhotos,
                    onPickLocalFolder = onPickLocalFolder,
                    onClearLocalPhotos = onClearLocalPhotos,
                    onGoogleAuth = onGoogleAuth,
                    onLaunchGooglePicker = onLaunchGooglePicker,
                    onClearGooglePhotos = onClearGooglePhotos,
                    onDisconnectGoogle = onDisconnectGoogle
                )
                SettingsTab.BATTERY_UPDATE -> BatteryAndUpdateSection(
                    settings = settings,
                    battery = battery,
                    webhookLogs = webhookLogs,
                    updateUi = updateUi,
                    onUpdateSettings = onUpdateSettings,
                    onApplyPlugPreset = onApplyPlugPreset,
                    onTestPlugOff = onTestPlugOff,
                    onTestPlugOn = onTestPlugOn,
                    onToggleBgService = onToggleBgService,
                    onOpenSystemBatterySettings = onOpenSystemBatterySettings,
                    onCheckUpdates = onCheckUpdates,
                    onDownloadAndInstall = onDownloadAndInstallUpdate,
                    onRetryInstall = onRetryInstallUpdate,
                    onOpenPermissionSettings = onOpenInstallPermissionSettings,
                    onCopyApkLink = onCopyApkLink,
                    onShareApp = onShareApp
                )
            }
        }
    }
}

@Composable
private fun DisplayAndLayoutSection(
    settings: DeskHubSettings,
    battery: BatteryState,
    light: LightReading,
    weather: WeatherState,
    onUpdate: ((DeskHubSettings) -> DeskHubSettings) -> Unit,
    onRequestLocationWeather: () -> Unit,
    onSearchWeatherCity: (String) -> Unit,
    onStartPixelRefresher: () -> Unit
) {
    var cityInput by remember(settings.weatherCity) { mutableStateOf(settings.weatherCity) }

    // 1. Live Mini StandBy Thumbnail Preview + Symmetric Left/Right Slot Pickers!
    SettingsCard(title = "iPhone StandBy 即時預覽與版面") {
        Text(
            text = "手勢技巧：主頁「左右滑」切換雙欄 / 大時鐘；大時鐘「上下滑」可切換 5 款時鐘與電子相簿；長按即可直接進入換色換樣式！",
            fontSize = 11.sp,
            color = DeskColors.TextSecondary,
            lineHeight = 16.sp
        )
        Spacer(modifier = Modifier.height(10.dp))

        // Live mini phone preview frame
        val effectiveMode = if (settings.displayMode == DisplayMode.SPLIT) DisplayMode.SPLIT else DisplayMode.CLOCK
        val effectiveFullStyle = if (settings.displayMode == DisplayMode.PHOTO_FRAME) {
            FullClockStyle.PHOTO_FRAME
        } else {
            settings.fullClockStyle
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2.05f)
                .clip(RoundedCornerShape(22.dp))
                .background(Color.Black)
                .border(2.dp, Color(0xFF2B384F), RoundedCornerShape(22.dp))
                .padding(8.dp)
        ) {
            when (effectiveMode) {
                DisplayMode.CLOCK, DisplayMode.PHOTO_FRAME -> {
                    if (effectiveFullStyle == FullClockStyle.PHOTO_FRAME) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xFF132035)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("全螢幕電子相簿預覽", fontSize = 13.sp, color = DeskColors.AccentBlue)
                        }
                    } else {
                        FullScreenStandByClock(
                            style = effectiveFullStyle,
                            theme = settings.clockTheme,
                            isNightRedActive = false,
                            use24Hour = settings.use24HourFormat,
                            showNextAlarm = settings.showNextAlarmBadge,
                            weather = weather
                        )
                    }
                }
                DisplayMode.SPLIT -> {
                    val clockMini: @Composable (Modifier) -> Unit = { m ->
                        SplitClockPane(
                            style = settings.splitClockStyle,
                            theme = settings.clockTheme,
                            use24Hour = settings.use24HourFormat,
                            showSeconds = settings.showSeconds,
                            showNextAlarm = false,
                            isNightRed = false,
                            onCycleClock = {},
                            showIndicatorDots = false,
                            modifier = m.border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
                        )
                    }
                    val infoMini: @Composable (Modifier) -> Unit = { m ->
                        SplitInfoPane(
                            widget = settings.splitInfoWidget,
                            weather = weather,
                            tiles = settings.smartHomeTiles,
                            photos = emptyList<DeskPhoto>(),
                            slideshowIntervalSec = settings.slideshowIntervalSec,
                            use24Hour = settings.use24HourFormat,
                            isNightRed = false,
                            onCycleWidget = {},
                            onRefreshWeather = {},
                            onToggleTile = {},
                            showIndicatorDots = false,
                            modifier = m.border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (settings.swapSplitSides) {
                            infoMini(Modifier.weight(1f).fillMaxHeight())
                            clockMini(Modifier.weight(1f).fillMaxHeight())
                        } else {
                            clockMini(Modifier.weight(1f).fillMaxHeight())
                            infoMini(Modifier.weight(1f).fillMaxHeight())
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Display mode selector + Swap Left/Right button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("主頁分頁（也可左右滑切換）", fontSize = 13.sp, color = DeskColors.TextSecondary)
            if (effectiveMode == DisplayMode.SPLIT) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF1F334F))
                        .border(1.dp, DeskColors.AccentBlue, RoundedCornerShape(50))
                        .clickable { onUpdate { it.copy(swapSplitSides = !it.swapSplitSides) } }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = "左右互換",
                        tint = DeskColors.AccentBlue,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("左右互換", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = DeskColors.TextPrimary)
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        ChipSelectorRow(
            label = "",
            options = listOf(
                DisplayMode.SPLIT to "雙欄（時鐘 + 資訊）",
                DisplayMode.CLOCK to "大時鐘（含相簿）"
            ),
            selected = effectiveMode,
            onSelect = { m -> onUpdate { it.copy(displayMode = m) } }
        )

        Spacer(modifier = Modifier.height(12.dp))

        if (effectiveMode == DisplayMode.SPLIT) {
            val enabledInfo = settings.enabledSplitInfoWidgets()
            val activeInfo = if (settings.splitInfoWidget in enabledInfo) {
                settings.splitInfoWidget
            } else {
                enabledInfo.firstOrNull() ?: SplitInfoWidget.WEATHER
            }
            // Strictly non-overlapping: Clock side only picks Clocks (incl. Float Bubble), Info side only picks enabled Info cards!
            val clockLabel = if (settings.swapSplitSides) "右側：時鐘樣式" else "左側：時鐘樣式"
            val infoLabel = if (settings.swapSplitSides) "左側：資訊卡片" else "右側：資訊卡片"
            ChipSelectorRow(
                label = clockLabel,
                options = SplitClockStyle.entries.map { it to it.label },
                selected = settings.splitClockStyle,
                onSelect = { c -> onUpdate { it.copy(splitClockStyle = c) } }
            )
            Spacer(modifier = Modifier.height(10.dp))
            ChipSelectorRow(
                label = infoLabel,
                options = enabledInfo.map { it to it.label },
                selected = activeInfo,
                onSelect = { w -> onUpdate { it.copy(splitInfoWidget = w) } }
            )
        } else {
            val enabledFull = settings.enabledFullClockStyles()
            val activeFull = if (effectiveFullStyle in enabledFull) {
                effectiveFullStyle
            } else {
                enabledFull.firstOrNull() ?: FullClockStyle.FLOAT_BUBBLE
            }
            ChipSelectorRow(
                label = if (settings.photoFrameEnabled) "全螢幕大時鐘（5 款時鐘 + 電子相簿）" else "全螢幕大時鐘（5 款 iPhone 時鐘）",
                options = enabledFull.map { it to it.label },
                selected = activeFull,
                onSelect = { st -> onUpdate { it.copy(displayMode = DisplayMode.CLOCK, fullClockStyle = st) } }
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        // iPhone-style Color Swatches (Single-tone & Dual-tone split circles!)
        Text("主題配色（${settings.clockTheme.label}）", fontSize = 13.sp, color = DeskColors.TextSecondary)
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ClockTheme.entries.forEach { theme ->
                val selected = theme == settings.clockTheme
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .then(
                            if (selected) Modifier.border(2.5.dp, DeskColors.AccentBlue, CircleShape)
                            else Modifier.border(1.dp, DeskColors.DividerSubtle, CircleShape)
                        )
                        .clickable { onUpdate { it.copy(clockTheme = theme) } }
                        .padding(4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    ThemeSwatchCircle(theme = theme, sizeDp = 28)
                }
            }
        }
    }

    // 2. Simplified Screen, Light-Off Sleep & Scheduled Auto-Off / Auto-On
    val context = LocalContext.current
    SettingsCard(title = "螢幕常亮、關燈息屏與定時開關") {
        ToggleRow(
            "橫屏時保持螢幕常亮",
            "手機橫放桌面不休眠，拿直時自動恢復系統鎖屏",
            settings.keepScreenOnInLandscape
        ) { v -> onUpdate { it.copy(keepScreenOnInLandscape = v) } }

        ToggleRow(
            "關燈自動息屏（開燈自動亮回）",
            "透過環境光感應器，房間全暗自動關閉畫面，開燈後自動喚醒" +
                if (light.hasSensor && light.lux >= 0f) "（目前光線 ${"%.0f".format(light.lux)} Lux）" else "",
            settings.darkRoomSleepEnabled
        ) { v -> onUpdate { it.copy(darkRoomSleepEnabled = v) } }

        ToggleRow(
            "定時自動關閉 / 自動開啟",
            "在設定的時段自動全黑休眠，時間一到自動亮起（不需光線感應器也能運作）",
            settings.scheduleSleepEnabled
        ) { v -> onUpdate { it.copy(scheduleSleepEnabled = v) } }

        if (settings.scheduleSleepEnabled) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF0E1624))
                        .border(1.dp, DeskColors.DividerSubtle, RoundedCornerShape(14.dp))
                        .clickable {
                            TimePickerDialog(
                                context,
                                { _, h, m ->
                                    onUpdate { it.copy(scheduleSleepHour = h, scheduleSleepMinute = m) }
                                },
                                settings.scheduleSleepHour,
                                settings.scheduleSleepMinute,
                                true
                            ).show()
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("自動關閉時間", fontSize = 11.sp, color = DeskColors.TextSecondary)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "%02d:%02d".format(settings.scheduleSleepHour, settings.scheduleSleepMinute),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = DeskColors.WarnAmber
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF0E1624))
                        .border(1.dp, DeskColors.DividerSubtle, RoundedCornerShape(14.dp))
                        .clickable {
                            TimePickerDialog(
                                context,
                                { _, h, m ->
                                    onUpdate { it.copy(scheduleWakeHour = h, scheduleWakeMinute = m) }
                                },
                                settings.scheduleWakeHour,
                                settings.scheduleWakeMinute,
                                true
                            ).show()
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("自動開啟時間", fontSize = 11.sp, color = DeskColors.TextSecondary)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "%02d:%02d".format(settings.scheduleWakeHour, settings.scheduleWakeMinute),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = DeskColors.SafeGreen
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }

        ToggleRow(
            "夜間微光暗紅模式",
            "房間偏暗時自動切換為不刺眼的護眼暗紅色時鐘",
            settings.nightRedModeInDimLight
        ) { v -> onUpdate { it.copy(nightRedModeInDimLight = v) } }

        ToggleRow(
            "常駐顯示右上角充電圓環",
            "預設關閉以保持畫面極簡，輕觸螢幕時仍會自動浮現電量環",
            settings.alwaysShowBatteryRing
        ) { v -> onUpdate { it.copy(alwaysShowBatteryRing = v) } }

        ToggleRow(
            "24 小時制",
            "關閉後顯示 12 小時制（如 9:43）",
            settings.use24HourFormat
        ) { v -> onUpdate { it.copy(use24HourFormat = v) } }

        ToggleRow(
            "強制鎖定橫屏",
            "平放桌面時也維持橫屏顯示",
            settings.forceLandscape
        ) { v -> onUpdate { it.copy(forceLandscape = v) } }
    }

    // 2.5 OLED Brightness & 5-Layer Anti-Burn-In Suite
    SettingsCard(title = "OLED 亮度與防烙印護屏") {
        Text(
            text = "OLED 螢幕壽命與亮度呈指數關係：亮度降低一半，防烙印壽命可延長 3～4 倍。預設已為舊手機開啟低亮度護屏與自動防烙印。",
            fontSize = 11.sp,
            color = DeskColors.TextSecondary,
            lineHeight = 16.sp
        )
        Spacer(modifier = Modifier.height(10.dp))

        // Hardware Standby Brightness Slider
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("待機螢幕亮度", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = DeskColors.TextPrimary)
            Text(
                text = "${(settings.standbyBrightness * 100).roundToInt()}%",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = DeskColors.AccentBlue
            )
        }
        Slider(
            value = settings.standbyBrightness.coerceIn(0.05f, 1.0f),
            onValueChange = { v -> onUpdate { it.copy(standbyBrightness = (v * 20).roundToInt() / 20f) } },
            valueRange = 0.05f..1.0f,
            colors = SliderDefaults.colors(
                thumbColor = DeskColors.AccentBlue,
                activeTrackColor = DeskColors.AccentBlue
            )
        )

        // Extra Software OLED Pure-Black Dim Filter Slider
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("OLED 軟體再調暗遮罩", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = DeskColors.TextPrimary)
            Text(
                text = if (settings.extraOledDimPercent == 0) "關閉" else "-${settings.extraOledDimPercent}%",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = DeskColors.SafeGreen
            )
        }
        Text(
            text = "突破舊手機最低背光限制，直接壓低字體像素發光量（建議 20%～45%）",
            fontSize = 11.sp,
            color = DeskColors.TextSecondary
        )
        Slider(
            value = settings.extraOledDimPercent.toFloat().coerceIn(0f, 75f),
            onValueChange = { v -> onUpdate { it.copy(extraOledDimPercent = (v / 5f).roundToInt() * 5) } },
            valueRange = 0f..75f,
            colors = SliderDefaults.colors(
                thumbColor = DeskColors.SafeGreen,
                activeTrackColor = DeskColors.SafeGreen
            )
        )

        ToggleRow(
            "依環境光自動再調暗",
            "房間偏暗時自動將亮度再壓低（進設定頁會自動恢復正常亮度）",
            settings.autoDimByAmbientLight
        ) { v -> onUpdate { it.copy(autoDimByAmbientLight = v) } }

        ToggleRow(
            "大幅度防烙印像素飄移（±16dp）",
            "每 45 秒平滑大範圍移動畫面，讓粗體數字底下的像素輪流休息",
            settings.oledBurnInProtection
        ) { v -> onUpdate { it.copy(oledBurnInProtection = v) } }

        ToggleRow(
            "雙欄定時左右自動互換",
            "定時把時鐘與天氣／日曆左右對調，讓左右半邊發光時間直接減半",
            settings.oledAutoSwapSplitEnabled
        ) { v -> onUpdate { it.copy(oledAutoSwapSplitEnabled = v) } }

        ToggleRow(
            "定時自動輪換時鐘樣式",
            "每隔一段時間自動切換不同款時鐘，避免單一字型輪廓固定烙印",
            settings.oledAutoCycleClockStyle
        ) { v -> onUpdate { it.copy(oledAutoCycleClockStyle = v) } }

        if (settings.oledAutoSwapSplitEnabled || settings.oledAutoCycleClockStyle) {
            Spacer(modifier = Modifier.height(6.dp))
            ChipSelectorRow(
                label = "自動互換 / 輪換間隔",
                options = listOf(5 to "每 5 分鐘", 15 to "每 15 分鐘", 30 to "每 30 分鐘"),
                selected = settings.oledRotateIntervalMinutes,
                onSelect = { m -> onUpdate { it.copy(oledRotateIntervalMinutes = m) } }
            )
            Spacer(modifier = Modifier.height(4.dp))
        }

        ToggleRow(
            "每 30 分鐘黑屏冷卻 15 秒",
            "定時讓全部像素完全熄滅降溫 15 秒（輕觸螢幕隨時喚醒）",
            settings.oledPeriodicRestEnabled
        ) { v -> onUpdate { it.copy(oledPeriodicRestEnabled = v) } }

        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onStartPixelRefresher,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "啟動 OLED 輕微殘影修復（3 分鐘）",
                color = DeskColors.AccentBlue,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "若螢幕剛出現輕微殘影，播放 3 分鐘紅綠藍滾動均勻畫面有助淡化暫時性殘影。",
            fontSize = 11.sp,
            color = DeskColors.TextSecondary,
            lineHeight = 15.sp
        )
    }

    // 3. Auto-Location Weather Card
    SettingsCard(title = "自動定位天氣") {
        ToggleRow(
            "自動定位抓取當地天氣",
            "目前地區：${weather.city}（連動手機定位權限，無需手動輸入）",
            settings.weatherAutoLocation
        ) { enabled ->
            onUpdate { it.copy(weatherAutoLocation = enabled) }
            if (enabled) onRequestLocationWeather()
        }

        if (settings.weatherAutoLocation) {
            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = onRequestLocationWeather,
                colors = ButtonDefaults.buttonColors(containerColor = DeskColors.AccentBlue)
            ) {
                Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = Color(0xFF06101E), modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("立即定位並更新天氣", color = Color(0xFF06101E), fontWeight = FontWeight.SemiBold)
            }
        } else {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    DeskTextField(
                        label = "手動指定城市",
                        value = cityInput,
                        placeholder = "台北、台中、高雄...",
                        onValueChange = { cityInput = it }
                    )
                }
                Button(
                    onClick = { onSearchWeatherCity(cityInput) },
                    colors = ButtonDefaults.buttonColors(containerColor = DeskColors.AccentBlue)
                ) {
                    Text("套用", color = Color(0xFF06101E), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun MediaAndSmartHomeSection(
    settings: DeskHubSettings,
    localPhotoCount: Int,
    googleCachedPhotoCount: Int,
    googlePhotosStatus: String?,
    onUpdateSettings: ((DeskHubSettings) -> DeskHubSettings) -> Unit,
    onUpdateSmartHomeTile: (SmartHomeTile) -> Unit,
    onLaunchMiHome: () -> Unit,
    onLaunchGoogleHome: () -> Unit,
    onPickLocalPhotos: () -> Unit,
    onPickLocalFolder: () -> Unit,
    onClearLocalPhotos: () -> Unit,
    onGoogleAuth: () -> Unit,
    onLaunchGooglePicker: () -> Unit,
    onClearGooglePhotos: () -> Unit,
    onDisconnectGoogle: () -> Unit
) {
    var showAdvancedGoogleOAuth by remember { mutableStateOf(false) }

    // Electronic Photo Frame (default OFF until enabled by user)
    SettingsCard(title = "電子相簿（支援 Google 相簿與手機相冊）") {
        ToggleRow(
            title = "啟用電子相簿",
            subtitle = "預設關閉；開啟後才會顯示於大時鐘與雙欄資訊卡片，並可挑選 Google 相簿或手機照片",
            checked = settings.photoFrameEnabled
        ) { enabled ->
            onUpdateSettings { s ->
                s.copy(
                    photoFrameEnabled = enabled,
                    splitInfoWidget = if (!enabled && s.splitInfoWidget == SplitInfoWidget.PHOTOS) {
                        SplitInfoWidget.WEATHER
                    } else {
                        s.splitInfoWidget
                    },
                    fullClockStyle = if (!enabled && s.fullClockStyle == FullClockStyle.PHOTO_FRAME) {
                        FullClockStyle.FLOAT_BUBBLE
                    } else {
                        s.fullClockStyle
                    }
                )
            }
        }

        if (settings.photoFrameEnabled) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "已選照片：${localPhotoCount + googleCachedPhotoCount} 張 · 點擊下方按鈕即可透過 Android 原生相簿選取器挑選「Google 相簿雲端照片」或手機內照片（免設定 API）。",
                fontSize = 12.sp,
                color = DeskColors.TextSecondary,
                lineHeight = 18.sp
            )
            Spacer(modifier = Modifier.height(10.dp))
            // Full-width stacked buttons so large system font sizes NEVER squish or clip buttons!
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onPickLocalPhotos,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = DeskColors.AccentBlue)
                ) {
                    Text(
                        text = "從 Google 相簿 / 手機挑選照片",
                        color = Color(0xFF06101E),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2
                    )
                }
                OutlinedButton(
                    onClick = onPickLocalFolder,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("綁定手機相簿資料夾", maxLines = 1)
                }
                if (localPhotoCount > 0 || settings.localFolderUri.isNotBlank()) {
                    OutlinedButton(
                        onClick = onClearLocalPhotos,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("清空已選照片", color = DeskColors.DangerRed, maxLines = 1)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            SliderRow(
                title = "相簿輪播間隔",
                valueText = "${settings.slideshowIntervalSec} 秒",
                value = settings.slideshowIntervalSec.toFloat(),
                range = 5f..120f,
                onValueChange = { v -> onUpdateSettings { it.copy(slideshowIntervalSec = v.roundToInt()) } }
            )

            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(color = DeskColors.DividerSubtle)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (showAdvancedGoogleOAuth) "▲ 收起進階：Google Cloud OAuth API 同步" else "▼ 進階：自訂 Google Cloud OAuth 同步（一般使用者免填）",
                fontSize = 12.sp,
                color = DeskColors.TextSecondary,
                modifier = Modifier
                    .clickable { showAdvancedGoogleOAuth = !showAdvancedGoogleOAuth }
                    .padding(vertical = 4.dp)
            )

            if (showAdvancedGoogleOAuth) {
                Spacer(modifier = Modifier.height(8.dp))
                DeskTextField(
                    label = "Google Photos OAuth Client ID",
                    value = settings.googleOAuthClientId,
                    placeholder = "xxxxx.apps.googleusercontent.com",
                    onValueChange = { v -> onUpdateSettings { it.copy(googleOAuthClientId = v) } }
                )
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onGoogleAuth,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = DeskColors.AccentTeal)
                    ) {
                        Text("1. 授權 Google", color = Color(0xFF041C1A), fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = onLaunchGooglePicker,
                        enabled = settings.googleAccessToken.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = DeskColors.AccentBlue)
                    ) {
                        Text("2. 挑選照片", color = Color(0xFF06101E), fontWeight = FontWeight.SemiBold)
                    }
                    if (googleCachedPhotoCount > 0) {
                        OutlinedButton(onClick = onClearGooglePhotos, modifier = Modifier.fillMaxWidth()) { Text("清除雲端快取") }
                    }
                    if (settings.googleAccessToken.isNotBlank()) {
                        OutlinedButton(onClick = onDisconnectGoogle, modifier = Modifier.fillMaxWidth()) {
                            Text("斷開 Google 連結", color = DeskColors.DangerRed)
                        }
                    }
                }
                if (!googlePhotosStatus.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(text = googlePhotosStatus, fontSize = 12.sp, color = DeskColors.AccentBlue)
                }
            }
        }
    }

    // Smart Home & Mi Home Guide (default OFF until enabled by user)
    SettingsCard(title = "智慧家電 2×2 快捷開關（支援米家 / Home Assistant）") {
        ToggleRow(
            title = "啟用智慧家電控制",
            subtitle = "預設關閉；未設定家電前不會出現在主頁，開啟後可自訂 4 組快捷開關",
            checked = settings.smartHomeEnabled
        ) { enabled ->
            onUpdateSettings { s ->
                s.copy(
                    smartHomeEnabled = enabled,
                    splitInfoWidget = if (!enabled && s.splitInfoWidget == SplitInfoWidget.SMART_HOME) {
                        SplitInfoWidget.WEATHER
                    } else {
                        s.splitInfoWidget
                    }
                )
            }
        }

        if (settings.smartHomeEnabled) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "如何連接小米「米家」？\n• 米家 App 本身沒有開放第三方免費 API，但你可以：\n  1. 點下方按鈕直接開啟「米家」或「Google Home」快速控制。\n  2. 若家裡有裝 Home Assistant（已內建小米官方 Xiaomi Home 集成），把對應的 Webhook URL 貼進下方按鍵，就能在 DeskHub 裡真正一鍵開關米家所有的燈和插座！",
                fontSize = 12.sp,
                color = DeskColors.TextSecondary,
                lineHeight = 18.sp
            )
            Spacer(modifier = Modifier.height(10.dp))
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onLaunchMiHome,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = DeskColors.AccentTeal)
                ) {
                    Text("開啟米家 App", color = Color(0xFF041C1A), fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onLaunchGoogleHome,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("開啟 Google Home")
                }
            }
            Spacer(modifier = Modifier.height(12.dp))

            settings.smartHomeTiles.forEachIndexed { idx, tile ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF0B101A))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "按鍵 ${idx + 1}：${tile.room} · ${tile.name}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = DeskColors.AccentTeal
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(modifier = Modifier.weight(1f)) {
                            DeskTextField(
                                label = "房間",
                                value = tile.room,
                                placeholder = "客廳",
                                onValueChange = { v -> onUpdateSmartHomeTile(tile.copy(room = v)) }
                            )
                        }
                        Box(modifier = Modifier.weight(1.2f)) {
                            DeskTextField(
                                label = "裝置名稱",
                                value = tile.name,
                                placeholder = "客廳電燈",
                                onValueChange = { v -> onUpdateSmartHomeTile(tile.copy(name = v)) }
                            )
                        }
                    }
                    ChipSelectorRow(
                        label = "圖示",
                        options = SmartHomeIcon.entries.map { it to it.label },
                        selected = tile.icon,
                        onSelect = { ic -> onUpdateSmartHomeTile(tile.copy(icon = ic)) }
                    )
                    DeskTextField(
                        label = "開啟 Webhook URL（Home Assistant / IFTTT，可留空）",
                        value = tile.onUrl,
                        placeholder = "http://192.168.1.100:8123/api/services/light/turn_on",
                        onValueChange = { v -> onUpdateSmartHomeTile(tile.copy(onUrl = v)) }
                    )
                    DeskTextField(
                        label = "關閉 Webhook URL（可留空）",
                        value = tile.offUrl,
                        placeholder = "http://192.168.1.100:8123/api/services/light/turn_off",
                        onValueChange = { v -> onUpdateSmartHomeTile(tile.copy(offUrl = v)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun GeminiSettingsSection(
    settings: DeskHubSettings,
    onUpdateSettings: ((DeskHubSettings) -> DeskHubSettings) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onLaunchSystemGemini: () -> Unit
) {
    SettingsCard(title = "內建 Gemini 語音助手（支援設鬧鐘 / 倒計時）") {
        DeskTextField(
            label = "Gemini API Key (Google AI Studio)",
            value = settings.geminiApiKey,
            placeholder = "AIza...",
            isSecret = true,
            onValueChange = { v -> onUpdateSettings { it.copy(geminiApiKey = v) } }
        )
        Spacer(modifier = Modifier.height(10.dp))
        ChipSelectorRow(
            label = "模型",
            options = listOf(
                "gemini-2.5-flash" to "gemini-2.5-flash（快/推薦）",
                "gemini-2.5-pro" to "gemini-2.5-pro（更強）"
            ),
            selected = settings.geminiModel,
            onSelect = { m -> onUpdateSettings { it.copy(geminiModel = m) } }
        )
        Spacer(modifier = Modifier.height(8.dp))
        ToggleRow("語音朗讀回覆 (TTS)", "Gemini 回覆後自動念出", settings.ttsEnabled) { v ->
            onUpdateSettings { it.copy(ttsEnabled = v) }
        }
        ToggleRow(
            "App 內語音喚醒監聽（實驗性）",
            "在桌面直接喊出喚醒詞跳出 Gemini",
            settings.wakeWordEnabled
        ) { v -> onToggleWakeWord(v) }
    }

    SettingsCard(title = "系統 Gemini / 原生「Hey Google」免手喚醒") {
        Text(
            text = "在手機「Google App → 設定 → Gemini / Google 助理」開啟「Hey Google」，橫屏常亮時直接喊就能原生喚起 Gemini 設鬧鐘與控家電。",
            fontSize = 12.sp,
            color = DeskColors.TextSecondary,
            lineHeight = 18.sp
        )
        Spacer(modifier = Modifier.height(8.dp))
        ToggleRow(
            "桌面 Gemini 按鈕直接喚起系統 Gemini",
            "關閉則開啟 App 內建語音浮窗",
            settings.preferSystemGeminiOnButton
        ) { v -> onUpdateSettings { it.copy(preferSystemGeminiOnButton = v) } }
        Spacer(modifier = Modifier.height(8.dp))
        Button(
            onClick = onLaunchSystemGemini,
            colors = ButtonDefaults.buttonColors(containerColor = DeskColors.AccentViolet)
        ) {
            Icon(Icons.Rounded.OpenInNew, contentDescription = null, tint = Color(0xFF0A0614), modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("測試喚起系統 Gemini", color = Color(0xFF0A0614), fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun BatteryAndUpdateSection(
    settings: DeskHubSettings,
    battery: BatteryState,
    webhookLogs: List<WebhookLogEntry>,
    updateUi: UpdateUiState,
    onUpdateSettings: ((DeskHubSettings) -> DeskHubSettings) -> Unit,
    onApplyPlugPreset: (SmartPlugPreset) -> Unit,
    onTestPlugOff: () -> Unit,
    onTestPlugOn: () -> Unit,
    onToggleBgService: (Boolean) -> Unit,
    onOpenSystemBatterySettings: () -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadAndInstall: () -> Unit,
    onRetryInstall: () -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onCopyApkLink: () -> Unit,
    onShareApp: () -> Unit
) {
    // 1. One-Click GitHub Update + Share App right at top of this tab
    SettingsCard(title = "GitHub 一鍵線上更新與分享") {
        Text(
            text = "目前版本：v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})",
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = DeskColors.TextPrimary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onCheckUpdates,
                enabled = !updateUi.isChecking && !updateUi.isDownloading,
                colors = ButtonDefaults.buttonColors(containerColor = DeskColors.AccentBlue)
            ) {
                Text(
                    if (updateUi.isChecking) "檢查中..." else "檢查最新版本",
                    color = Color(0xFF06101E),
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (updateUi.release != null) {
                Button(
                    onClick = onDownloadAndInstall,
                    enabled = !updateUi.isDownloading,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (updateUi.release.isNewer) DeskColors.SafeGreen else DeskColors.AccentTeal
                    )
                ) {
                    val label = when {
                        updateUi.isDownloading -> "下載中 ${updateUi.downloadProgress}%"
                        updateUi.release.isNewer -> "一鍵更新 ${updateUi.release.tagName}"
                        else -> "重新下載 ${updateUi.release.tagName}"
                    }
                    Text(label, color = Color(0xFF041A07), fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (updateUi.isDownloading) {
            Spacer(modifier = Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { updateUi.downloadProgress / 100f },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                color = DeskColors.SafeGreen,
                trackColor = DeskColors.DividerSubtle
            )
        }
        if (updateUi.needsInstallPermission || updateUi.downloadedApk != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (updateUi.needsInstallPermission) {
                    OutlinedButton(onClick = onOpenPermissionSettings) {
                        Text("允許安裝未知應用", color = DeskColors.WarnAmber)
                    }
                }
                if (updateUi.downloadedApk != null) {
                    Button(
                        onClick = onRetryInstall,
                        colors = ButtonDefaults.buttonColors(containerColor = DeskColors.SafeGreen)
                    ) {
                        Text("立即安裝 APK", color = Color(0xFF041A07), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        if (!updateUi.statusMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = updateUi.statusMessage, fontSize = 12.sp, color = DeskColors.AccentBlue)
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = DeskColors.DividerSubtle)
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "分享此 App 給朋友（自動複製最新版 APK 下載連結）",
            fontSize = 12.sp,
            color = DeskColors.TextSecondary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onCopyApkLink,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = DeskColors.AccentTeal)
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = Color(0xFF041C1A), modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("分享此 App（複製連結）", color = Color(0xFF041C1A), fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
                onClick = onShareApp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, tint = DeskColors.AccentBlue, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("直接傳送給朋友")
            }
        }
    }

    // 2. Battery Health & Overheat Protection + System Limit Shortcut
    SettingsCard(title = "電池健康、過熱保護與系統 80% 上限") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MetricBox("電量", if (battery.levelPercent >= 0) "${battery.levelPercent}%" else "--", DeskColors.AccentBlue)
            MetricBox("狀態", battery.pluggedType.label, if (battery.isCharging) DeskColors.SafeGreen else DeskColors.TextSecondary)
            MetricBox(
                "溫度",
                if (battery.temperatureCelsius > 0f) "${"%.1f".format(battery.temperatureCelsius)}°C" else "--",
                if (battery.temperatureCelsius >= settings.maxSafeTempCelsius) DeskColors.DangerRed else DeskColors.AccentTeal
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        ToggleRow(
            "電池過熱自動降亮度並休眠保護",
            "超過 ${"%.0f".format(settings.maxSafeTempCelsius)}°C 自動降溫休眠，防止舊電池膨脹",
            settings.thermalAutoSleep
        ) { v ->
            onUpdateSettings { it.copy(thermalDimProtection = v, thermalAutoSleep = v) }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(
            onClick = onOpenSystemBatterySettings,
            colors = ButtonDefaults.buttonColors(containerColor = DeskColors.AccentTeal)
        ) {
            Icon(Icons.Rounded.Thermostat, contentDescription = null, tint = Color(0xFF041C1A), modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("跳轉系統內建 80% 充電保護設定", color = Color(0xFF041C1A), fontWeight = FontWeight.SemiBold)
        }
    }

    // 3. Smart Plug Webhook Anti-Overcharge
    SettingsCard(title = "智能插座防過充連動（80% 斷電 / 40% 復充）") {
        ToggleRow(
            "啟用智能插座自動斷電/復充",
            "充到上限自動斷電，掉到下限自動通電",
            settings.batteryGuardEnabled
        ) { v -> onUpdateSettings { it.copy(batteryGuardEnabled = v) } }
        ToggleRow(
            "背景常駐電池守護服務",
            "切出 App 時仍持續監控電量與插座",
            settings.backgroundGuardServiceEnabled
        ) { v -> onToggleBgService(v) }

        SliderRow(
            title = "停止充電上限",
            valueText = "${settings.chargeStopPercent}%",
            value = settings.chargeStopPercent.toFloat(),
            range = 60f..95f,
            onValueChange = { v ->
                val stop = v.roundToInt()
                onUpdateSettings { it.copy(chargeStopPercent = stop, chargeResumePercent = minOf(it.chargeResumePercent, stop - 10)) }
            }
        )
        SliderRow(
            title = "恢復充電下限",
            valueText = "${settings.chargeResumePercent}%",
            value = settings.chargeResumePercent.toFloat(),
            range = 20f..75f,
            onValueChange = { v ->
                val resume = v.roundToInt().coerceAtMost(settings.chargeStopPercent - 10)
                onUpdateSettings { it.copy(chargeResumePercent = resume) }
            }
        )
        ChipSelectorRow(
            label = "快速模板",
            options = listOf(
                SmartPlugPreset.HOME_ASSISTANT to "Home Assistant",
                SmartPlugPreset.IFTTT to "IFTTT",
                SmartPlugPreset.SHELLY to "Shelly",
                SmartPlugPreset.CUSTOM to "自訂"
            ),
            selected = settings.smartPlugPreset,
            onSelect = onApplyPlugPreset
        )
        Spacer(modifier = Modifier.height(8.dp))
        DeskTextField(
            label = "斷電 Webhook URL",
            value = settings.webhookOffUrl,
            placeholder = "http://192.168.1.100:8123/api/services/switch/turn_off",
            onValueChange = { v -> onUpdateSettings { it.copy(webhookOffUrl = v) } }
        )
        Spacer(modifier = Modifier.height(6.dp))
        DeskTextField(
            label = "通電 Webhook URL",
            value = settings.webhookOnUrl,
            placeholder = "http://192.168.1.100:8123/api/services/switch/turn_on",
            onValueChange = { v -> onUpdateSettings { it.copy(webhookOnUrl = v) } }
        )
        Spacer(modifier = Modifier.height(6.dp))
        DeskTextField(
            label = "Headers（可留空）",
            value = settings.webhookOffHeaders,
            placeholder = "Authorization: Bearer YOUR_TOKEN",
            onValueChange = { v -> onUpdateSettings { it.copy(webhookOffHeaders = v, webhookOnHeaders = v) } }
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onTestPlugOff,
                colors = ButtonDefaults.buttonColors(containerColor = DeskColors.WarnAmber)
            ) {
                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, tint = Color(0xFF1F1200), modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("測試斷電", color = Color(0xFF1F1200), fontWeight = FontWeight.SemiBold)
            }
            Button(
                onClick = onTestPlugOn,
                colors = ButtonDefaults.buttonColors(containerColor = DeskColors.SafeGreen)
            ) {
                Icon(Icons.Rounded.Bolt, contentDescription = null, tint = Color(0xFF041A07), modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("測試通電", color = Color(0xFF041A07), fontWeight = FontWeight.SemiBold)
            }
        }
        if (webhookLogs.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF090D16))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                webhookLogs.take(5).forEach { log ->
                    Text(
                        text = "[${log.timestamp}] ${if (log.success) "✅" else "❌"} ${log.action} → ${log.detail}",
                        fontSize = 11.sp,
                        color = if (log.success) DeskColors.SafeGreen else DeskColors.DangerRed
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(DeskColors.SurfaceCard)
            .border(1.dp, DeskColors.DividerSubtle, RoundedCornerShape(18.dp))
            .padding(16.dp)
    ) {
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = DeskColors.AccentBlue
        )
        Spacer(modifier = Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = DeskColors.TextPrimary)
            Text(text = subtitle, fontSize = 12.sp, color = DeskColors.TextSecondary, lineHeight = 16.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF061220),
                checkedTrackColor = DeskColors.AccentBlue
            )
        )
    }
}

@Composable
private fun SliderRow(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = title, fontSize = 14.sp, color = DeskColors.TextPrimary)
            Text(text = valueText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DeskColors.AccentBlue)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = DeskColors.AccentBlue,
                activeTrackColor = DeskColors.AccentBlue,
                inactiveTrackColor = DeskColors.DividerSubtle
            )
        )
    }
}

@Composable
private fun <T> ChipSelectorRow(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (label.isNotBlank()) {
            Text(text = label, fontSize = 13.sp, color = DeskColors.TextSecondary)
            Spacer(modifier = Modifier.height(6.dp))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (value, title) ->
                val isSelected = value == selected
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) Color(0xFF1D3B60) else Color(0xFF182030))
                        .border(
                            1.dp,
                            if (isSelected) DeskColors.AccentBlue else DeskColors.DividerSubtle,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelect(value) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = title,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) DeskColors.TextPrimary else DeskColors.TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun DeskTextField(
    label: String,
    value: String,
    placeholder: String,
    isSecret: Boolean = false,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 12.sp) },
        placeholder = { Text(placeholder, fontSize = 12.sp, color = Color(0xFF5A6B85)) },
        singleLine = !label.contains("Headers"),
        visualTransformation = if (isSecret) PasswordVisualTransformation() else VisualTransformation.None,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = DeskColors.AccentBlue,
            unfocusedBorderColor = DeskColors.DividerSubtle,
            focusedTextColor = DeskColors.TextPrimary,
            unfocusedTextColor = DeskColors.TextPrimary,
            focusedLabelColor = DeskColors.AccentBlue,
            unfocusedLabelColor = DeskColors.TextSecondary
        )
    )
}

@Composable
private fun MetricBox(label: String, value: String, valueColor: Color) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0B101A))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = label, fontSize = 11.sp, color = DeskColors.TextSecondary)
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = valueColor)
    }
}
