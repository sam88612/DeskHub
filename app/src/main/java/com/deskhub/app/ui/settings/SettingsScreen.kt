package com.deskhub.app.ui.settings

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SystemUpdate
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deskhub.app.BuildConfig
import com.deskhub.app.UpdateUiState
import com.deskhub.app.battery.BatteryState
import com.deskhub.app.battery.WebhookLogEntry
import com.deskhub.app.data.ClockStyle
import com.deskhub.app.data.ClockTheme
import com.deskhub.app.data.DarkSleepMode
import com.deskhub.app.data.DeskHubSettings
import com.deskhub.app.data.DisplayMode
import com.deskhub.app.data.PhotoSource
import com.deskhub.app.data.SmartHomeIcon
import com.deskhub.app.data.SmartHomeTile
import com.deskhub.app.data.SmartPlugPreset
import com.deskhub.app.data.StandByWidget
import com.deskhub.app.photos.GooglePhotosPickerClient
import com.deskhub.app.sensor.LightReading
import com.deskhub.app.ui.theme.DeskColors
import kotlin.math.roundToInt

private enum class SettingsTab(val label: String, val icon: ImageVector) {
    DISPLAY("显示与常亮", Icons.Rounded.Schedule),
    LIGHT("关灯息屏", Icons.Rounded.LightMode),
    PHOTOS("电子相簿", Icons.Rounded.PhotoLibrary),
    GEMINI("Gemini 助手", Icons.Rounded.AutoAwesome),
    BATTERY("电池与防过充", Icons.Rounded.BatteryChargingFull),
    UPDATE("应用更新", Icons.Rounded.SystemUpdate)
}

@Composable
fun SettingsScreen(
    settings: DeskHubSettings,
    battery: BatteryState,
    light: LightReading,
    localPhotoCount: Int,
    googleCachedPhotoCount: Int,
    googlePhotosStatus: String?,
    webhookLogs: List<WebhookLogEntry>,
    updateUi: UpdateUiState,
    onUpdateSettings: ((DeskHubSettings) -> DeskHubSettings) -> Unit,
    onSearchWeatherCity: (String) -> Unit,
    onUpdateSmartHomeTile: (SmartHomeTile) -> Unit,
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
    onBack: () -> Unit
) {
    var activeTab by remember { mutableStateOf(SettingsTab.DISPLAY) }
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DeskColors.DeepObsidian)
            .safeDrawingPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        // Row 1: Dedicated Top Title Bar (never overlaps status bar or tabs)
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
                    text = "DeskHub 设置",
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

        // Row 2: Full-visibility Tab Selector (2x3 grid in portrait so ALL 6 tabs are visible; single row in landscape)
        if (isLandscape) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SettingsTab.entries.forEach { tab ->
                    SettingsTabChip(
                        tab = tab,
                        selected = tab == activeTab,
                        onClick = { activeTab = tab }
                    )
                }
            }
        } else {
            val rows = SettingsTab.entries.chunked(3)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { rowTabs ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowTabs.forEach { tab ->
                            SettingsTabChip(
                                tab = tab,
                                selected = tab == activeTab,
                                onClick = { activeTab = tab },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Tab Body
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (activeTab) {
                SettingsTab.DISPLAY -> DisplaySettingsSection(
                    settings = settings,
                    onUpdate = onUpdateSettings,
                    onSearchWeatherCity = onSearchWeatherCity,
                    onUpdateSmartHomeTile = onUpdateSmartHomeTile
                )
                SettingsTab.LIGHT -> LightSensorSettingsSection(settings, light, onUpdateSettings)
                SettingsTab.PHOTOS -> PhotoSettingsSection(
                    settings = settings,
                    localPhotoCount = localPhotoCount,
                    googleCachedPhotoCount = googleCachedPhotoCount,
                    googlePhotosStatus = googlePhotosStatus,
                    onUpdateSettings = onUpdateSettings,
                    onPickLocalPhotos = onPickLocalPhotos,
                    onPickLocalFolder = onPickLocalFolder,
                    onClearLocalPhotos = onClearLocalPhotos,
                    onGoogleAuth = onGoogleAuth,
                    onLaunchGooglePicker = onLaunchGooglePicker,
                    onClearGooglePhotos = onClearGooglePhotos,
                    onDisconnectGoogle = onDisconnectGoogle
                )
                SettingsTab.GEMINI -> GeminiSettingsSection(
                    settings = settings,
                    onUpdateSettings = onUpdateSettings,
                    onToggleWakeWord = onToggleWakeWord,
                    onLaunchSystemGemini = onLaunchSystemGemini
                )
                SettingsTab.BATTERY -> BatterySettingsSection(
                    settings = settings,
                    battery = battery,
                    webhookLogs = webhookLogs,
                    onUpdateSettings = onUpdateSettings,
                    onApplyPlugPreset = onApplyPlugPreset,
                    onTestPlugOff = onTestPlugOff,
                    onTestPlugOn = onTestPlugOn,
                    onToggleBgService = onToggleBgService,
                    onOpenSystemBatterySettings = onOpenSystemBatterySettings
                )
                SettingsTab.UPDATE -> UpdateSettingsSection(
                    settings = settings,
                    updateUi = updateUi,
                    onUpdateSettings = onUpdateSettings,
                    onCheckUpdates = onCheckUpdates,
                    onDownloadAndInstall = onDownloadAndInstallUpdate,
                    onRetryInstall = onRetryInstallUpdate,
                    onOpenPermissionSettings = onOpenInstallPermissionSettings
                )
            }
        }
    }
}

@Composable
private fun SettingsTabChip(
    tab: SettingsTab,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Color(0xFF1D3557) else DeskColors.SurfaceCard)
            .border(
                1.dp,
                if (selected) DeskColors.AccentBlue else DeskColors.DividerSubtle,
                RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = tab.icon,
            contentDescription = null,
            tint = if (selected) DeskColors.AccentBlue else DeskColors.TextSecondary,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = tab.label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) DeskColors.TextPrimary else DeskColors.TextSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun DisplaySettingsSection(
    settings: DeskHubSettings,
    onUpdate: ((DeskHubSettings) -> DeskHubSettings) -> Unit,
    onSearchWeatherCity: (String) -> Unit,
    onUpdateSmartHomeTile: (SmartHomeTile) -> Unit
) {
    var cityInput by remember(settings.weatherCity) { mutableStateOf(settings.weatherCity) }

    SettingsCard(title = "iPhone StandBy 桌面模式与时钟样式") {
        Text(
            text = "提示：在雙欄模式中，左右兩側都可以直接「上下滑動」快速切換時鐘風格與右側小工具（天氣 / 月曆農曆 / 智慧家電 / 相簿）。",
            fontSize = 12.sp,
            color = DeskColors.TextSecondary,
            lineHeight = 17.sp
        )
        Spacer(modifier = Modifier.height(10.dp))
        ChipSelectorRow(
            label = "默认显示模式",
            options = listOf(
                DisplayMode.SPLIT to "StandBy 雙欄（時鐘 + 互動卡片）",
                DisplayMode.CLOCK to "全螢幕大時鐘",
                DisplayMode.PHOTO_FRAME to "全螢幕電子相簿"
            ),
            selected = settings.displayMode,
            onSelect = { mode -> onUpdate { it.copy(displayMode = mode) } }
        )
        Spacer(modifier = Modifier.height(10.dp))
        ChipSelectorRow(
            label = "时钟风格",
            options = listOf(
                ClockStyle.STANDBY_BUBBLE to "StandBy 泡泡大字",
                ClockStyle.STANDBY_SQUARE to "StandBy 方形指針",
                ClockStyle.STANDBY_ROUND to "StandBy 圓形指針",
                ClockStyle.STANDBY_FLOAT to "StandBy 漸層大字",
                ClockStyle.FLIP to "質感翻頁",
                ClockStyle.MINIMAL to "極簡細體"
            ),
            selected = settings.clockStyle,
            onSelect = { style -> onUpdate { it.copy(clockStyle = style) } }
        )
        Spacer(modifier = Modifier.height(10.dp))
        ChipSelectorRow(
            label = "雙欄右側小工具",
            options = StandByWidget.entries.map { it to it.label },
            selected = settings.activeRightWidget,
            onSelect = { w -> onUpdate { it.copy(activeRightWidget = w) } }
        )
        Spacer(modifier = Modifier.height(10.dp))
        ChipSelectorRow(
            label = "StandBy 配色主题",
            options = ClockTheme.entries.map { it to it.label },
            selected = settings.clockTheme,
            onSelect = { theme -> onUpdate { it.copy(clockTheme = theme) } }
        )
        Spacer(modifier = Modifier.height(8.dp))
        ToggleRow(
            "右上角顯示綠色圓形充電進度環",
            "開啟顯示 Apple 風格綠色圓形充電環；關閉顯示電量 + 溫度膠囊",
            settings.useCircularBatteryRing
        ) { v -> onUpdate { it.copy(useCircularBatteryRing = v) } }
        ToggleRow(
            "顯示下一個系統鬧鐘 (⏰ 上午6:50)",
            "自動讀取手機系統下一個鬧鐘並顯示在大時鐘右下角",
            settings.showNextAlarmBadge
        ) { v -> onUpdate { it.copy(showNextAlarmBadge = v) } }
        ToggleRow(
            "夜间微光暗红模式 (iPhone Night Mode)",
            "房间光线偏暗时自动将时钟切换为不刺眼的护眼暗红色，全黑后再自动息屏",
            settings.nightRedModeInDimLight
        ) { v -> onUpdate { it.copy(nightRedModeInDimLight = v) } }
        ToggleRow("24 小时制", "关闭后显示 AM/PM 12 小时制", settings.use24HourFormat) { v ->
            onUpdate { it.copy(use24HourFormat = v) }
        }
        ToggleRow("显示秒数", "在数字时钟旁显示实时秒数", settings.showSeconds) { v ->
            onUpdate { it.copy(showSeconds = v) }
        }
        ToggleRow("全屏相簿角落显示时间", "在电子相簿模式左下角叠印时钟日期", settings.photoOverlayClock) { v ->
            onUpdate { it.copy(photoOverlayClock = v) }
        }
    }

    SettingsCard(title = "即時天氣地區設定（免 API Key）") {
        Text(
            text = "目前地區：${settings.weatherCity}（${"%.2f".format(settings.weatherLatitude)}, ${"%.2f".format(settings.weatherLongitude)}）",
            fontSize = 13.sp,
            color = DeskColors.TextSecondary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(modifier = Modifier.weight(1f)) {
                DeskTextField(
                    label = "城市或地區名稱",
                    value = cityInput,
                    placeholder = "台北、台中、高雄、Tokyo...",
                    onValueChange = { cityInput = it }
                )
            }
            Button(
                onClick = { onSearchWeatherCity(cityInput) },
                colors = ButtonDefaults.buttonColors(containerColor = DeskColors.AccentBlue)
            ) {
                Text("搜尋套用", color = Color(0xFF06101E), fontWeight = FontWeight.SemiBold)
            }
        }
    }

    SettingsCard(title = "智慧家電 2×2 快捷開關設定") {
        Text(
            text = "點擊雙欄右側「智慧家電」4 格按鈕可一鍵切換狀態，並發送對應 Webhook 給 Home Assistant / IFTTT / Shelly。",
            fontSize = 12.sp,
            color = DeskColors.TextSecondary,
            lineHeight = 17.sp
        )
        Spacer(modifier = Modifier.height(10.dp))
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
                    label = "開啟 Webhook URL（可留空僅本地切換）",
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

    SettingsCard(title = "横屏常亮与防烧屏保护") {
        ToggleRow(
            "横屏时保持屏幕常亮",
            "手机横放在支架上自动防止休眠锁屏，竖屏时恢复系统自动息屏",
            settings.keepScreenOnInLandscape
        ) { v -> onUpdate { it.copy(keepScreenOnInLandscape = v) } }

        ToggleRow(
            "始终保持屏幕常亮（不限横竖屏）",
            "无论横屏还是竖屏，打开 DeskHub 时都保持常亮",
            settings.keepScreenOnAlways
        ) { v -> onUpdate { it.copy(keepScreenOnAlways = v) } }

        ToggleRow(
            "强制锁定横屏显示",
            "即使平放桌面也锁定横向桌面时钟布局",
            settings.forceLandscape
        ) { v -> onUpdate { it.copy(forceLandscape = v) } }

        ToggleRow(
            "OLED 防烧屏像素微移",
            "每分钟轻微平移画面数像素，大幅延长旧 AMOLED 屏幕寿命",
            settings.oledBurnInProtection
        ) { v -> onUpdate { it.copy(oledBurnInProtection = v) } }

        SliderRow(
            title = "相簿轮播间隔",
            valueText = "${settings.slideshowIntervalSec} 秒",
            value = settings.slideshowIntervalSec.toFloat(),
            range = 5f..120f,
            onValueChange = { v -> onUpdate { it.copy(slideshowIntervalSec = v.roundToInt()) } }
        )
    }
}

@Composable
private fun LightSensorSettingsSection(
    settings: DeskHubSettings,
    light: LightReading,
    onUpdate: ((DeskHubSettings) -> DeskHubSettings) -> Unit
) {
    SettingsCard(title = "实时环境光传感器读数") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = if (light.hasSensor && light.lux >= 0f) {
                        "${"%.1f".format(light.lux)} Lux"
                    } else if (light.hasSensor) {
                        "等待传感器数据..."
                    } else {
                        "此设备未检测到环境光传感器"
                    },
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = DeskColors.AccentBlue
                )
                Text(
                    text = "参考值：全黑房间 0~2 Lux · 夜灯 5~15 Lux · 室内开灯 80~300 Lux",
                    fontSize = 12.sp,
                    color = DeskColors.TextSecondary
                )
            }
        }
    }

    SettingsCard(title = "关灯自动息屏策略") {
        ToggleRow(
            "启用关灯自动息屏",
            "当房间光线低于阈值并持续一段时间后自动关闭画面",
            settings.darkRoomSleepEnabled
        ) { v -> onUpdate { it.copy(darkRoomSleepEnabled = v) } }

        Spacer(modifier = Modifier.height(6.dp))
        ChipSelectorRow(
            label = "息屏方式",
            options = listOf(
                DarkSleepMode.OLED_BLACKOUT to "OLED 纯黑待机（支持开灯自动唤醒）",
                DarkSleepMode.SYSTEM_SCREEN_OFF to "释放常亮由系统物理熄屏（适合 LCD）"
            ),
            selected = settings.sleepMode,
            onSelect = { m -> onUpdate { it.copy(sleepMode = m) } }
        )
        Spacer(modifier = Modifier.height(8.dp))

        SliderRow(
            title = "关灯判定阈值",
            valueText = "≤ ${"%.0f".format(settings.darkLuxThreshold)} Lux",
            value = settings.darkLuxThreshold,
            range = 1f..30f,
            onValueChange = { v ->
                val dark = v.roundToInt().toFloat()
                onUpdate {
                    it.copy(
                        darkLuxThreshold = dark,
                        wakeLuxThreshold = maxOf(it.wakeLuxThreshold, dark + 4f)
                    )
                }
            }
        )
        SliderRow(
            title = "变暗后延迟息屏时间",
            valueText = "${settings.darkDelaySeconds} 秒",
            value = settings.darkDelaySeconds.toFloat(),
            range = 5f..60f,
            onValueChange = { v -> onUpdate { it.copy(darkDelaySeconds = v.roundToInt()) } }
        )
        ToggleRow(
            "开灯后自动亮屏恢复",
            "在 OLED 纯黑待机模式下，光线恢复高于唤醒阈值自动点亮时钟",
            settings.wakeOnLightReturn
        ) { v -> onUpdate { it.copy(wakeOnLightReturn = v) } }

        if (settings.wakeOnLightReturn) {
            SliderRow(
                title = "开灯唤醒阈值（防抖迟滞）",
                valueText = "≥ ${"%.0f".format(settings.wakeLuxThreshold)} Lux",
                value = settings.wakeLuxThreshold,
                range = 5f..60f,
                onValueChange = { v -> onUpdate { it.copy(wakeLuxThreshold = v.roundToInt().toFloat()) } }
            )
        }
    }
}

@Composable
private fun PhotoSettingsSection(
    settings: DeskHubSettings,
    localPhotoCount: Int,
    googleCachedPhotoCount: Int,
    googlePhotosStatus: String?,
    onUpdateSettings: ((DeskHubSettings) -> DeskHubSettings) -> Unit,
    onPickLocalPhotos: () -> Unit,
    onPickLocalFolder: () -> Unit,
    onClearLocalPhotos: () -> Unit,
    onGoogleAuth: () -> Unit,
    onLaunchGooglePicker: () -> Unit,
    onClearGooglePhotos: () -> Unit,
    onDisconnectGoogle: () -> Unit
) {
    SettingsCard(title = "照片来源筛选") {
        ChipSelectorRow(
            label = "轮播显示来源",
            options = listOf(
                PhotoSource.ALL to "本地 + Google Photos",
                PhotoSource.LOCAL_ONLY to "仅本地相册",
                PhotoSource.GOOGLE_PHOTOS_ONLY to "仅 Google Photos"
            ),
            selected = settings.photoSource,
            onSelect = { src -> onUpdateSettings { it.copy(photoSource = src) } }
        )
    }

    SettingsCard(title = "手机本地相册（免配置，立即可用）") {
        Text(
            text = "当前已加载本地照片：$localPhotoCount 张" +
                if (settings.localFolderUri.isNotBlank()) "（已绑定文件夹）" else "",
            fontSize = 13.sp,
            color = DeskColors.TextSecondary
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onPickLocalPhotos,
                colors = ButtonDefaults.buttonColors(containerColor = DeskColors.AccentBlue)
            ) {
                Text("挑选多张照片", color = Color(0xFF06101E), fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(onClick = onPickLocalFolder) {
                Text("绑定整个文件夹")
            }
            if (localPhotoCount > 0 || settings.localFolderUri.isNotBlank()) {
                OutlinedButton(onClick = onClearLocalPhotos) {
                    Text("清空", color = DeskColors.DangerRed)
                }
            }
        }
    }

    SettingsCard(title = "Google Photos Picker API 电子相簿") {
        Text(
            text = "已缓存 Google Photos 照片：$googleCachedPhotoCount 张 · " +
                if (settings.googleAccessToken.isNotBlank()) "已授权连接" else "尚未授权",
            fontSize = 13.sp,
            color = if (settings.googleAccessToken.isNotBlank()) DeskColors.SafeGreen else DeskColors.TextSecondary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "配置说明：在 Google Cloud Console 启用「Google Photos Picker API」，创建 Android / 桌面应用 OAuth 2.0 Client ID（回调 URI：${GooglePhotosPickerClient.REDIRECT_URI}），填入下方即可安全挑图并缓存到本地长期轮播。",
            fontSize = 12.sp,
            color = DeskColors.TextSecondary,
            lineHeight = 18.sp
        )
        Spacer(modifier = Modifier.height(10.dp))
        DeskTextField(
            label = "Google OAuth Client ID",
            value = settings.googleOAuthClientId,
            placeholder = "xxxxx.apps.googleusercontent.com",
            onValueChange = { v -> onUpdateSettings { it.copy(googleOAuthClientId = v) } }
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onGoogleAuth,
                colors = ButtonDefaults.buttonColors(containerColor = DeskColors.AccentTeal)
            ) {
                Text(
                    if (settings.googleAccessToken.isNotBlank()) "重新授权 Google" else "1. 登录授权 Google",
                    color = Color(0xFF041C1A),
                    fontWeight = FontWeight.SemiBold
                )
            }
            Button(
                onClick = onLaunchGooglePicker,
                enabled = settings.googleAccessToken.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = DeskColors.AccentBlue)
            ) {
                Text("2. 从 Google Photos 选图", color = Color(0xFF06101E), fontWeight = FontWeight.SemiBold)
            }
            if (googleCachedPhotoCount > 0) {
                OutlinedButton(onClick = onClearGooglePhotos) {
                    Text("清缓存")
                }
            }
            if (settings.googleAccessToken.isNotBlank()) {
                OutlinedButton(onClick = onDisconnectGoogle) {
                    Text("断开", color = DeskColors.DangerRed)
                }
            }
        }
        if (!googlePhotosStatus.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = googlePhotosStatus, fontSize = 12.sp, color = DeskColors.AccentBlue)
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
    SettingsCard(title = "方案 A：App 内置 Gemini 语音助手（含设闹钟 / 倒计时 / 控屏）") {
        DeskTextField(
            label = "Gemini API Key (Google AI Studio 获取)",
            value = settings.geminiApiKey,
            placeholder = "AIza...",
            isSecret = true,
            onValueChange = { v -> onUpdateSettings { it.copy(geminiApiKey = v) } }
        )
        Spacer(modifier = Modifier.height(10.dp))
        ChipSelectorRow(
            label = "模型选择",
            options = listOf(
                "gemini-2.5-flash" to "gemini-2.5-flash（快/推荐）",
                "gemini-2.5-pro" to "gemini-2.5-pro（更强）"
            ),
            selected = settings.geminiModel,
            onSelect = { m -> onUpdateSettings { it.copy(geminiModel = m) } }
        )
        Spacer(modifier = Modifier.height(10.dp))
        ChipSelectorRow(
            label = "语音识别与播报语言",
            options = listOf(
                "zh-TW" to "中文（繁体/台湾）",
                "zh-CN" to "中文（简体）",
                "en-US" to "English"
            ),
            selected = settings.speechLanguageTag,
            onSelect = { lang -> onUpdateSettings { it.copy(speechLanguageTag = lang) } }
        )
        Spacer(modifier = Modifier.height(8.dp))
        ToggleRow("开启语音朗读回复 (TTS)", "Gemini 回复后自动用语音念出来", settings.ttsEnabled) { v ->
            onUpdateSettings { it.copy(ttsEnabled = v) }
        }
        ToggleRow(
            "App 内语音唤醒词监听（实验性）",
            "在桌面画面持续监听麦克风，喊出唤醒词自动弹出 Gemini（需保持联网，更省电的方式见下方系统唤醒）",
            settings.wakeWordEnabled
        ) { v -> onToggleWakeWord(v) }

        if (settings.wakeWordEnabled) {
            Spacer(modifier = Modifier.height(6.dp))
            DeskTextField(
                label = "自定义唤醒词（逗号分隔）",
                value = settings.wakeWords,
                placeholder = "gemini,杰米尼,小助手",
                onValueChange = { v -> onUpdateSettings { it.copy(wakeWords = v) } }
            )
        }
    }

    SettingsCard(title = "方案 B：联动系统 Gemini / 原生「Hey Google」免手唤醒") {
        Text(
            text = "在旧安卓手机的「Google App → 设置 → Google 助理 / Gemini → Hey Google 与 Voice Match」中开启「Hey Google」并允许锁屏/充电时响应。由于 DeskHub 保持横屏常亮，直接喊「Hey Google」就能无缝唤起原生 Gemini 设定闹钟、控制智能家居，几乎零额外耗电！",
            fontSize = 12.sp,
            color = DeskColors.TextSecondary,
            lineHeight = 18.sp
        )
        Spacer(modifier = Modifier.height(10.dp))
        ToggleRow(
            "桌面 Gemini 按钮直接唤起系统 Gemini App",
            "关闭则打开 App 内置 Gemini 语音浮窗（浮窗内也可随时切换系统 Gemini）",
            settings.preferSystemGeminiOnButton
        ) { v -> onUpdateSettings { it.copy(preferSystemGeminiOnButton = v) } }
        Spacer(modifier = Modifier.height(8.dp))
        Button(
            onClick = onLaunchSystemGemini,
            colors = ButtonDefaults.buttonColors(containerColor = DeskColors.AccentViolet)
        ) {
            Icon(Icons.Rounded.OpenInNew, contentDescription = null, tint = Color(0xFF0A0614), modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("立即测试唤起系统 Gemini", color = Color(0xFF0A0614), fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun BatterySettingsSection(
    settings: DeskHubSettings,
    battery: BatteryState,
    webhookLogs: List<WebhookLogEntry>,
    onUpdateSettings: ((DeskHubSettings) -> DeskHubSettings) -> Unit,
    onApplyPlugPreset: (SmartPlugPreset) -> Unit,
    onTestPlugOff: () -> Unit,
    onTestPlugOn: () -> Unit,
    onToggleBgService: (Boolean) -> Unit,
    onOpenSystemBatterySettings: () -> Unit
) {
    // Live Battery Telemetry Card
    SettingsCard(title = "实时电池健康监测") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MetricBox("当前电量", if (battery.levelPercent >= 0) "${battery.levelPercent}%" else "--", DeskColors.AccentBlue)
            MetricBox("充电状态", battery.pluggedType.label, if (battery.isCharging) DeskColors.SafeGreen else DeskColors.TextSecondary)
            MetricBox(
                "电池温度",
                if (battery.temperatureCelsius > 0f) "${"%.1f".format(battery.temperatureCelsius)}°C" else "--",
                if (battery.temperatureCelsius >= settings.maxSafeTempCelsius) DeskColors.DangerRed else DeskColors.AccentTeal
            )
            MetricBox("健康 / 电压", "${battery.healthLabel}\n${battery.voltageMv}mV", DeskColors.TextPrimary)
        }
    }

    // Thermal Protection + System Battery Limit Shortcut
    SettingsCard(title = "电池高温保护 & 系统充电上限快捷跳转") {
        SliderRow(
            title = "安全温度上限（超过触发过热保护）",
            valueText = "${"%.0f".format(settings.maxSafeTempCelsius)}°C",
            value = settings.maxSafeTempCelsius,
            range = 35f..46f,
            onValueChange = { v -> onUpdateSettings { it.copy(maxSafeTempCelsius = v.roundToInt().toFloat()) } }
        )
        ToggleRow(
            "温度偏高自动降低屏幕亮度",
            "电池温度达到「上限 - 2°C」时自动调低屏幕亮度降温",
            settings.thermalDimProtection
        ) { v -> onUpdateSettings { it.copy(thermalDimProtection = v) } }

        ToggleRow(
            "电池过热自动进入黑屏休眠",
            "超过安全温度上限时自动关闭桌面画面并触发智能插座断电，降温后自动恢复",
            settings.thermalAutoSleep
        ) { v -> onUpdateSettings { it.copy(thermalAutoSleep = v) } }

        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(color = DeskColors.DividerSubtle)
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("系统自带 80% 充电保护设置", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DeskColors.TextPrimary)
                Text(
                    "Pixel（充电优化 80%）、三星（保护电池 80%）、华硕/索尼/小米部分机型原生支持硬件级限充，强烈建议同时开启。",
                    fontSize = 12.sp,
                    color = DeskColors.TextSecondary,
                    lineHeight = 17.sp
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Button(
                onClick = onOpenSystemBatterySettings,
                colors = ButtonDefaults.buttonColors(containerColor = DeskColors.AccentTeal)
            ) {
                Icon(Icons.Rounded.Thermostat, contentDescription = null, tint = Color(0xFF041C1A), modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("跳转系统设置", color = Color(0xFF041C1A), fontWeight = FontWeight.SemiBold)
            }
        }
    }

    // Smart Plug Webhook Automation
    SettingsCard(title = "智能插座 Webhook 防过充联动（免 Root 物理断电）") {
        ToggleRow(
            "启用智能插座自动断电/复充",
            "充到上限发请求给智能插座断电，掉到下限自动通电，避免旧电池长期 100% 满电鼓包",
            settings.batteryGuardEnabled
        ) { v -> onUpdateSettings { it.copy(batteryGuardEnabled = v) } }

        ToggleRow(
            "开启后台前台服务持续守护",
            "即使临时切出 DeskHub 到其他 App，电池监控与插座断电仍持续运行",
            settings.backgroundGuardServiceEnabled
        ) { v -> onToggleBgService(v) }

        SliderRow(
            title = "停止充电上限（触发断电）",
            valueText = "${settings.chargeStopPercent}%",
            value = settings.chargeStopPercent.toFloat(),
            range = 60f..95f,
            onValueChange = { v ->
                val stop = v.roundToInt()
                onUpdateSettings {
                    it.copy(
                        chargeStopPercent = stop,
                        chargeResumePercent = minOf(it.chargeResumePercent, stop - 10)
                    )
                }
            }
        )
        SliderRow(
            title = "恢复充电下限（触发通电）",
            valueText = "${settings.chargeResumePercent}%",
            value = settings.chargeResumePercent.toFloat(),
            range = 20f..75f,
            onValueChange = { v ->
                val resume = v.roundToInt().coerceAtMost(settings.chargeStopPercent - 10)
                onUpdateSettings { it.copy(chargeResumePercent = resume) }
            }
        )

        Spacer(modifier = Modifier.height(8.dp))
        ChipSelectorRow(
            label = "一键套用智能插座模板",
            options = listOf(
                SmartPlugPreset.HOME_ASSISTANT to "Home Assistant",
                SmartPlugPreset.IFTTT to "IFTTT",
                SmartPlugPreset.SHELLY to "Shelly / 局域网",
                SmartPlugPreset.CUSTOM to "自定义"
            ),
            selected = settings.smartPlugPreset,
            onSelect = onApplyPlugPreset
        )

        Spacer(modifier = Modifier.height(12.dp))
        Text("① 达到上限时 — 断电 Webhook", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DeskColors.WarnAmber)
        Spacer(modifier = Modifier.height(6.dp))
        DeskTextField(
            label = "断电 URL",
            value = settings.webhookOffUrl,
            placeholder = "http://192.168.1.100:8123/api/services/switch/turn_off",
            onValueChange = { v -> onUpdateSettings { it.copy(webhookOffUrl = v) } }
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(modifier = Modifier.width(120.dp)) {
                DeskTextField(
                    label = "Method",
                    value = settings.webhookOffMethod,
                    placeholder = "POST / GET",
                    onValueChange = { v -> onUpdateSettings { it.copy(webhookOffMethod = v) } }
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                DeskTextField(
                    label = "JSON Body（GET 可留空）",
                    value = settings.webhookOffBody,
                    placeholder = """{"entity_id": "switch.desk_phone_charger"}""",
                    onValueChange = { v -> onUpdateSettings { it.copy(webhookOffBody = v) } }
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        DeskTextField(
            label = "Headers（每行一条 Key: Value，可留空）",
            value = settings.webhookOffHeaders,
            placeholder = "Authorization: Bearer YOUR_TOKEN",
            onValueChange = { v -> onUpdateSettings { it.copy(webhookOffHeaders = v) } }
        )

        Spacer(modifier = Modifier.height(14.dp))
        Text("② 低于下限时 — 通电 Webhook", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DeskColors.SafeGreen)
        Spacer(modifier = Modifier.height(6.dp))
        DeskTextField(
            label = "通电 URL",
            value = settings.webhookOnUrl,
            placeholder = "http://192.168.1.100:8123/api/services/switch/turn_on",
            onValueChange = { v -> onUpdateSettings { it.copy(webhookOnUrl = v) } }
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(modifier = Modifier.width(120.dp)) {
                DeskTextField(
                    label = "Method",
                    value = settings.webhookOnMethod,
                    placeholder = "POST / GET",
                    onValueChange = { v -> onUpdateSettings { it.copy(webhookOnMethod = v) } }
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                DeskTextField(
                    label = "JSON Body（GET 可留空）",
                    value = settings.webhookOnBody,
                    placeholder = """{"entity_id": "switch.desk_phone_charger"}""",
                    onValueChange = { v -> onUpdateSettings { it.copy(webhookOnBody = v) } }
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        DeskTextField(
            label = "Headers（每行一条 Key: Value，可留空）",
            value = settings.webhookOnHeaders,
            placeholder = "Authorization: Bearer YOUR_TOKEN",
            onValueChange = { v -> onUpdateSettings { it.copy(webhookOnHeaders = v) } }
        )

        Spacer(modifier = Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onTestPlugOff,
                colors = ButtonDefaults.buttonColors(containerColor = DeskColors.WarnAmber)
            ) {
                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, tint = Color(0xFF1F1200), modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("测试断电", color = Color(0xFF1F1200), fontWeight = FontWeight.SemiBold)
            }
            Button(
                onClick = onTestPlugOn,
                colors = ButtonDefaults.buttonColors(containerColor = DeskColors.SafeGreen)
            ) {
                Icon(Icons.Rounded.Bolt, contentDescription = null, tint = Color(0xFF041A07), modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("测试通电", color = Color(0xFF041A07), fontWeight = FontWeight.SemiBold)
            }
        }

        if (webhookLogs.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text("最近触发日志", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = DeskColors.TextSecondary)
            Spacer(modifier = Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF090D16))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                webhookLogs.take(6).forEach { log ->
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
private fun UpdateSettingsSection(
    settings: DeskHubSettings,
    updateUi: UpdateUiState,
    onUpdateSettings: ((DeskHubSettings) -> DeskHubSettings) -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadAndInstall: () -> Unit,
    onRetryInstall: () -> Unit,
    onOpenPermissionSettings: () -> Unit
) {
    SettingsCard(title = "GitHub 一键在线更新") {
        Text(
            text = "当前安装版本：v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})",
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = DeskColors.TextPrimary
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "每次有新代码推送到 GitHub 后，GitHub Actions 会自动编译并发布最新 APK Release。点击下方按钮即可在手机内一键下载并覆盖安装。",
            fontSize = 12.sp,
            color = DeskColors.TextSecondary,
            lineHeight = 18.sp
        )
        Spacer(modifier = Modifier.height(10.dp))

        DeskTextField(
            label = "GitHub 仓库 (owner/repo)",
            value = settings.updateRepo,
            placeholder = "sam88612/DeskHub",
            onValueChange = { v -> onUpdateSettings { it.copy(updateRepo = v) } }
        )
        Spacer(modifier = Modifier.height(6.dp))
        ToggleRow(
            "启动 App 时自动静默检查更新",
            "检测到 GitHub 有新版本时在桌面顶部弹出提示",
            settings.autoCheckUpdateOnLaunch
        ) { v -> onUpdateSettings { it.copy(autoCheckUpdateOnLaunch = v) } }

        Spacer(modifier = Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onCheckUpdates,
                enabled = !updateUi.isChecking && !updateUi.isDownloading,
                colors = ButtonDefaults.buttonColors(containerColor = DeskColors.AccentBlue)
            ) {
                Text(
                    if (updateUi.isChecking) "正在检查..." else "检查 GitHub 最新版本",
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
                        updateUi.isDownloading -> "下载中 ${updateUi.downloadProgress}%"
                        updateUi.release.isNewer -> "一键更新到 ${updateUi.release.tagName}"
                        else -> "重新下载 ${updateUi.release.tagName}"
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
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (updateUi.needsInstallPermission) {
                    OutlinedButton(onClick = onOpenPermissionSettings) {
                        Text("去开启「安装未知应用」权限", color = DeskColors.WarnAmber)
                    }
                }
                if (updateUi.downloadedApk != null) {
                    Button(
                        onClick = onRetryInstall,
                        colors = ButtonDefaults.buttonColors(containerColor = DeskColors.SafeGreen)
                    ) {
                        Text("立即安装已下载的 APK", color = Color(0xFF041A07), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        if (!updateUi.statusMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = updateUi.statusMessage,
                fontSize = 13.sp,
                color = DeskColors.AccentBlue,
                lineHeight = 18.sp
            )
        }

        updateUi.release?.let { rel ->
            Spacer(modifier = Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF090D16))
                    .padding(12.dp)
            ) {
                val sizeMb = if (rel.apkSizeBytes > 0) " · ${"%.1f".format(rel.apkSizeBytes / (1024f * 1024f))} MB" else ""
                Text(
                    text = "最新版本：${rel.title} (${rel.tagName})$sizeMb",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = DeskColors.TextPrimary
                )
                if (rel.releaseNotes.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = rel.releaseNotes.take(400),
                        fontSize = 12.sp,
                        color = DeskColors.TextSecondary,
                        lineHeight = 17.sp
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
        Text(text = label, fontSize = 13.sp, color = DeskColors.TextSecondary)
        Spacer(modifier = Modifier.height(6.dp))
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
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = label, fontSize = 11.sp, color = DeskColors.TextSecondary)
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = valueColor)
    }
}
