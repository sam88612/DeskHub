package com.deskhub.app.ui.desk

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deskhub.app.GeminiUiState
import com.deskhub.app.ThermalProtectionState
import com.deskhub.app.battery.BatteryState
import com.deskhub.app.data.ClockTheme
import com.deskhub.app.data.DarkSleepMode
import com.deskhub.app.data.DeskHubSettings
import com.deskhub.app.data.DisplayMode
import com.deskhub.app.data.FullClockStyle
import com.deskhub.app.data.SmartHomeTile
import com.deskhub.app.data.SplitClockStyle
import com.deskhub.app.data.SplitInfoWidget
import com.deskhub.app.gemini.VoiceState
import com.deskhub.app.photos.DeskPhoto
import com.deskhub.app.sensor.DarkRoomState
import com.deskhub.app.sensor.LightReading
import com.deskhub.app.sensor.OledProtectionPolicy
import com.deskhub.app.ui.theme.DeskColors
import com.deskhub.app.weather.WeatherState
import kotlinx.coroutines.delay

@Composable
fun DeskScreen(
    settings: DeskHubSettings,
    battery: BatteryState,
    light: LightReading,
    darkRoom: DarkRoomState,
    thermal: ThermalProtectionState,
    weather: WeatherState,
    photos: List<DeskPhoto>,
    geminiUi: GeminiUiState,
    voiceState: VoiceState,
    partialTranscript: String,
    statusBanner: String?,
    onSwitchMode: (DisplayMode) -> Unit,
    onCycleDisplayPage: (Int) -> Unit,
    onCycleSplitClock: (Int) -> Unit,
    onCycleSplitInfo: (Int) -> Unit,
    onSwapSplitSides: () -> Unit,
    onCycleFullClock: (Int) -> Unit,
    onCycleClockTheme: () -> Unit,
    onSelectClockTheme: (ClockTheme) -> Unit,
    onRefreshWeather: () -> Unit,
    onToggleSmartHomeTile: (SmartHomeTile) -> Unit,
    onOpenGemini: () -> Unit,
    onLaunchSystemGemini: () -> Unit,
    onStartVoice: () -> Unit,
    onSendGeminiText: (String) -> Unit,
    onDismissGemini: () -> Unit,
    onWakeFromSleep: () -> Unit,
    onOpenSettings: () -> Unit,
    cameraMonitorActive: Boolean = false,
    onOpenCameraMonitor: (() -> Unit)? = null,
    onStandbyDimActiveChanged: (Boolean) -> Unit = {}
) {
    var showControls by remember { mutableStateOf(true) }
    var clockEditMode by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var burnInStep by remember { mutableIntStateOf(0) }
    var autoSplitSwapped by remember { mutableStateOf(false) }
    var isPeriodicRestActive by remember { mutableStateOf(false) }

    val config = LocalConfiguration.current
    val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE

    // Auto-enter full-screen standby (and dim screen) after 10 seconds of inactivity
    LaunchedEffect(showControls, clockEditMode, interactionTick) {
        if (showControls && !clockEditMode) {
            delay(10_000L)
            showControls = false
        }
    }

    val isStandbyDimActive = !showControls && !clockEditMode && !geminiUi.visible
    LaunchedEffect(isStandbyDimActive) {
        onStandbyDimActiveChanged(isStandbyDimActive)
    }

    // Layer 2: Wide smooth OLED pixel orbit (±16dp x ±14dp) every 45 seconds
    LaunchedEffect(settings.oledBurnInProtection) {
        if (!settings.oledBurnInProtection) {
            burnInStep = 0
            return@LaunchedEffect
        }
        while (true) {
            delay(45_000L)
            burnInStep = (burnInStep + 1) % OledProtectionPolicy.orbitOffsetsDp.size
        }
    }

    // Layer 3: Auto-swap Split Mode sides & optional Auto-cycle Clock Style on schedule
    LaunchedEffect(
        settings.oledAutoSwapSplitEnabled,
        settings.oledAutoCycleClockStyle,
        settings.oledRotateIntervalMinutes,
        settings.displayMode,
        clockEditMode
    ) {
        if (!settings.oledAutoSwapSplitEnabled) {
            autoSplitSwapped = false
        }
        if (clockEditMode) return@LaunchedEffect
        if (!settings.oledAutoSwapSplitEnabled && !settings.oledAutoCycleClockStyle) return@LaunchedEffect
        val intervalMs = settings.oledRotateIntervalMinutes.coerceIn(5, 60) * 60_000L
        while (true) {
            delay(intervalMs)
            if (settings.displayMode == DisplayMode.SPLIT && settings.oledAutoSwapSplitEnabled) {
                autoSplitSwapped = !autoSplitSwapped
            }
            if (settings.oledAutoCycleClockStyle) {
                if (settings.displayMode == DisplayMode.SPLIT) {
                    onCycleSplitClock(1)
                } else {
                    onCycleFullClock(1)
                }
            }
        }
    }

    // Layer 4: Periodic OLED micro pixel rest (15s pure black cool-down every 30 minutes)
    LaunchedEffect(settings.oledPeriodicRestEnabled, clockEditMode) {
        if (!settings.oledPeriodicRestEnabled || clockEditMode) {
            isPeriodicRestActive = false
            return@LaunchedEffect
        }
        while (true) {
            delay(30L * 60_000L)
            isPeriodicRestActive = true
            delay(15_000L)
            isPeriodicRestActive = false
        }
    }

    val (targetShiftX, targetShiftY) = if (settings.oledBurnInProtection && !clockEditMode) {
        OledProtectionPolicy.orbitOffsetDp(burnInStep)
    } else {
        0 to 0
    }
    val shiftX by animateDpAsState(targetValue = targetShiftX.dp, animationSpec = tween(2200), label = "oledShiftX")
    val shiftY by animateDpAsState(targetValue = targetShiftY.dp, animationSpec = tween(2200), label = "oledShiftY")

    // StandBy Night Red Mode automatically activates in dim rooms (lux <= 15) before full sleep
    val isNightRedActive = settings.nightRedModeInDimLight &&
        light.hasSensor &&
        light.lux in 0f..15f

    val showBlackoutOverlay =
        (darkRoom.isDarkSleeping && settings.sleepMode == DarkSleepMode.OLED_BLACKOUT) ||
            thermal.shouldThermalSleep ||
            isPeriodicRestActive

    val softDimAlpha = OledProtectionPolicy.computeSoftDimAlpha(
        extraOledDimPercent = settings.extraOledDimPercent,
        isClockEditMode = clockEditMode,
        isBlackout = showBlackoutOverlay,
        isStandbyDimActive = isStandbyDimActive
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (clockEditMode) Color(0xFF1C1C1E) else DeskColors.PureBlack)
            .horizontalSwipeStepper(
                enabled = !clockEditMode && !showBlackoutOverlay && !geminiUi.visible,
                onStep = { step ->
                    interactionTick++
                    onCycleDisplayPage(step)
                }
            )
    ) {
        // Main Content Display — sits behind Top Dock, so any tap on Clock/Weather/Calendar/Photos reliably toggles controls,
        // and long-press opens the Apple StandBy Live Color & Style Customizer in BOTH Full Clock AND Split Mode!
        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset(x = shiftX, y = shiftY)
                .pointerInput(settings.displayMode, clockEditMode, showBlackoutOverlay, geminiUi.visible) {
                    if (clockEditMode || showBlackoutOverlay || geminiUi.visible) return@pointerInput
                    detectTapGestures(
                        onTap = {
                            showControls = !showControls
                        },
                        onLongPress = {
                            clockEditMode = true
                            showControls = false
                        }
                    )
                }
        ) {
            val enabledFullStyles = settings.enabledFullClockStyles()
            val enabledInfoWidgets = settings.enabledSplitInfoWidgets()
            val effectiveDisplayMode = if (settings.displayMode == DisplayMode.PHOTO_FRAME) {
                DisplayMode.CLOCK
            } else {
                settings.displayMode
            }
            val rawFullStyle = if (settings.displayMode == DisplayMode.PHOTO_FRAME) {
                FullClockStyle.PHOTO_FRAME
            } else {
                settings.fullClockStyle
            }
            val effectiveFullStyle = if (rawFullStyle in enabledFullStyles) {
                rawFullStyle
            } else {
                enabledFullStyles.firstOrNull() ?: FullClockStyle.FLOAT_BUBBLE
            }
            val effectiveInfoWidget = if (settings.splitInfoWidget in enabledInfoWidgets) {
                settings.splitInfoWidget
            } else {
                enabledInfoWidgets.firstOrNull() ?: SplitInfoWidget.WEATHER
            }

            when (effectiveDisplayMode) {
                DisplayMode.CLOCK, DisplayMode.PHOTO_FRAME -> {
                    if (clockEditMode) {
                        StandByClockCustomizerView(
                            style = effectiveFullStyle,
                            enabledStyles = enabledFullStyles,
                            theme = settings.clockTheme,
                            use24Hour = settings.use24HourFormat,
                            showNextAlarm = settings.showNextAlarmBadge,
                            weather = weather,
                            photos = photos,
                            slideshowIntervalSec = settings.slideshowIntervalSec,
                            photoOverlayClock = settings.photoOverlayClock,
                            onCycleStyle = onCycleFullClock,
                            onSelectTheme = onSelectClockTheme,
                            onDone = { clockEditMode = false }
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalSwipeStepper(onStep = onCycleFullClock)
                        ) {
                            AnimatedContent(
                                targetState = effectiveFullStyle,
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                label = "fullClockAnim"
                            ) { style ->
                                FullScreenStandByClock(
                                    style = style,
                                    theme = settings.clockTheme,
                                    isNightRedActive = isNightRedActive,
                                    use24Hour = settings.use24HourFormat,
                                    showNextAlarm = settings.showNextAlarmBadge,
                                    weather = weather,
                                    userLat = settings.weatherLatitude,
                                    userLon = settings.weatherLongitude,
                                    photos = photos,
                                    slideshowIntervalSec = settings.slideshowIntervalSec,
                                    photoOverlayClock = settings.photoOverlayClock,
                                    onBackgroundTap = { showControls = !showControls },
                                    onLongPress = {
                                        clockEditMode = true
                                        showControls = false
                                    }
                                )
                            }

                            if (showControls) {
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .padding(end = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    enabledFullStyles.forEach { entry ->
                                        val isActive = entry == effectiveFullStyle
                                        Box(
                                            modifier = Modifier
                                                .size(if (isActive) 6.dp else 4.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (isActive) Color.White.copy(alpha = 0.78f)
                                                    else Color.White.copy(alpha = 0.22f)
                                                )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                DisplayMode.SPLIT -> {
                    if (clockEditMode) {
                        StandBySplitCustomizerView(
                            settings = settings.copy(splitInfoWidget = effectiveInfoWidget),
                            enabledInfoWidgets = enabledInfoWidgets,
                            weather = weather,
                            photos = photos,
                            onCycleClock = onCycleSplitClock,
                            onCycleInfo = onCycleSplitInfo,
                            onSwapSides = onSwapSplitSides,
                            onSelectTheme = onSelectClockTheme,
                            onDone = { clockEditMode = false }
                        )
                    } else {
                        val clockPane: @Composable (Modifier) -> Unit = { mod ->
                            SplitClockPane(
                                style = settings.splitClockStyle,
                                theme = settings.clockTheme,
                                use24Hour = settings.use24HourFormat,
                                showSeconds = settings.showSeconds,
                                showNextAlarm = settings.showNextAlarmBadge,
                                isNightRed = isNightRedActive,
                                onCycleClock = onCycleSplitClock,
                                showIndicatorDots = showControls,
                                modifier = mod
                            )
                        }
                        val infoPane: @Composable (Modifier) -> Unit = { mod ->
                            SplitInfoPane(
                                widget = effectiveInfoWidget,
                                enabledWidgets = enabledInfoWidgets,
                                weather = weather,
                                tiles = settings.smartHomeTiles,
                                photos = photos,
                                slideshowIntervalSec = settings.slideshowIntervalSec,
                                use24Hour = settings.use24HourFormat,
                                isNightRed = isNightRedActive,
                                onCycleWidget = onCycleSplitInfo,
                                onRefreshWeather = onRefreshWeather,
                                onToggleTile = onToggleSmartHomeTile,
                                showIndicatorDots = showControls,
                                modifier = mod
                            )
                        }

                        val effectiveSwapSplit = settings.swapSplitSides xor autoSplitSwapped
                        if (isLandscape) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                if (effectiveSwapSplit) {
                                    infoPane(Modifier.weight(1f).fillMaxHeight())
                                    clockPane(Modifier.weight(1f).fillMaxHeight())
                                } else {
                                    clockPane(Modifier.weight(1f).fillMaxHeight())
                                    infoPane(Modifier.weight(1f).fillMaxHeight())
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .safeDrawingPadding()
                                    .padding(start = 16.dp, end = 16.dp, top = 56.dp, bottom = 20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (effectiveSwapSplit) {
                                    infoPane(Modifier.weight(1f).fillMaxWidth())
                                    clockPane(Modifier.weight(1f).fillMaxWidth())
                                } else {
                                    clockPane(Modifier.weight(1f).fillMaxWidth())
                                    infoPane(Modifier.weight(1f).fillMaxWidth())
                                }
                            }
                        }
                    }
                }
            }
        }

        // Layer 1b: Software OLED Pure-Black Dim Filter (reduces pixel emission even below hardware min brightness)
        if (softDimAlpha > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = softDimAlpha))
            )
        }

        // Top-Right Telemetry Bar (hidden during clock edit mode; battery ring hidden by default until tapped)
        if (!clockEditMode) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .safeDrawingPadding()
                    .padding(top = 10.dp, end = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (cameraMonitorActive) {
                    StatusPill(
                        text = "● CAM 監視中",
                        bg = Color(0xCC112A22),
                        fg = Color(0xFF34D399)
                    )
                }
                if (darkRoom.pendingCountdownSeconds != null) {
                    StatusPill(
                        text = "房間變暗 · ${darkRoom.pendingCountdownSeconds}s 息屏",
                        bg = Color(0xCC1C1C1E),
                        fg = Color(0xFFFF9F0A)
                    )
                }
                if (thermal.isOverheating || thermal.shouldDimScreen) {
                    StatusPill(
                        text = "高溫保護 ${"%.1f".format(battery.temperatureCelsius)}°C",
                        bg = Color(0xCC3A1414),
                        fg = DeskColors.WarnAmber
                    )
                }
                val showBatteryRing = battery.levelPercent >= 0 &&
                    (settings.alwaysShowBatteryRing || showControls)
                AnimatedVisibility(
                    visible = showBatteryRing,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    StandByBatteryRing(
                        battery = battery,
                        isNightRed = isNightRedActive
                    )
                }
            }
        }

        // Floating toast banner (placed below top bar so it never collides with top controls)
        AnimatedVisibility(
            visible = statusBanner != null && !clockEditMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(bottom = 16.dp, start = 16.dp, end = 16.dp)
        ) {
            statusBanner?.let { msg ->
                StatusPill(
                    text = msg,
                    bg = Color(0xE8182234),
                    fg = DeskColors.AccentBlue
                )
            }
        }

        // Auto-hiding Floating TOP Control Dock (4 clean buttons at top-center so it NEVER covers the clock!)
        AnimatedVisibility(
            visible = showControls && !clockEditMode && !showBlackoutOverlay && !geminiUi.visible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .safeDrawingPadding()
                .padding(top = 8.dp, start = 12.dp, end = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xEB14161D))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DockModeButton(
                    icon = Icons.Rounded.Dashboard,
                    label = "雙欄",
                    showLabel = isLandscape,
                    selected = settings.displayMode == DisplayMode.SPLIT,
                    onClick = { onSwitchMode(DisplayMode.SPLIT) }
                )
                DockModeButton(
                    icon = Icons.Rounded.Schedule,
                    label = "大時鐘",
                    showLabel = isLandscape,
                    selected = settings.displayMode != DisplayMode.SPLIT,
                    onClick = { onSwitchMode(DisplayMode.CLOCK) }
                )
                if (onOpenCameraMonitor != null) {
                    DockModeButton(
                        icon = Icons.Rounded.Videocam,
                        label = "監視器",
                        showLabel = isLandscape,
                        selected = cameraMonitorActive,
                        onClick = onOpenCameraMonitor
                    )
                }

                DockIconButton(
                    icon = Icons.Rounded.Settings,
                    contentDescription = "設定",
                    onClick = onOpenSettings
                )
            }
        }

        // Gemini Assistant Overlay
        if (geminiUi.visible) {
            GeminiOverlay(
                uiState = geminiUi,
                voiceState = voiceState,
                partialTranscript = partialTranscript,
                onStartListening = onStartVoice,
                onSendText = onSendGeminiText,
                onLaunchSystemGemini = onLaunchSystemGemini,
                onDismiss = onDismissGemini
            )
        }

        // Pure-Black OLED Sleep / Thermal Protection Sleep / Periodic Pixel Rest Overlay
        if (showBlackoutOverlay) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(DeskColors.PureBlack)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            isPeriodicRestActive = false
                            onWakeFromSleep()
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (thermal.shouldThermalSleep) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.Thermostat,
                            contentDescription = null,
                            tint = Color(0x66EF5350),
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "電池高溫休眠保護中 (${"%.1f".format(battery.temperatureCelsius)}°C)",
                            fontSize = 13.sp,
                            color = Color(0x66FFB74D)
                        )
                        Text(
                            text = "溫度下降後自動恢復 · 輕觸螢幕臨時查看",
                            fontSize = 11.sp,
                            color = Color(0x44FFFFFF)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Apple StandBy Long-Press Live Clock Customizer (exact match to Image 2 & Image 6):
 * - Top-right "完成" button
 * - Centered scaled preview card (swipe vertically to switch between the 5 StandBy faces + Photo Frame)
 * - Bottom style label ("指針 / 數位 / 世界 / 太陽 / 浮動 / 相簿")
 * - Bottom-right Color Swatch Circle button to cycle themes live
 * - Right-side vertical page indicator
 */
@Composable
internal fun ThemeSwatchCircle(
    theme: ClockTheme,
    sizeDp: Int = 26,
    modifier: Modifier = Modifier
) {
    val (leftColor, rightColor) = themeSwatchPair(theme)
    Canvas(modifier = modifier.size(sizeDp.dp)) {
        if (rightColor == null) {
            drawCircle(color = leftColor)
        } else {
            drawArc(
                color = leftColor,
                startAngle = 90f,
                sweepAngle = 180f,
                useCenter = true
            )
            drawArc(
                color = rightColor,
                startAngle = -90f,
                sweepAngle = 180f,
                useCenter = true
            )
        }
    }
}

/**
 * Apple StandBy bottom "顏色" (Colors) drawer matching ejz5hq.jpg:
 * Displays all single-tone and dual-tone split circular swatches with active blue selection ring.
 */
@Composable
private fun StandByColorPickerBar(
    selectedTheme: ClockTheme,
    onSelectTheme: (ClockTheme) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xF0262629))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "顏色 · ${selectedTheme.label}",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                modifier = Modifier.align(Alignment.Center)
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF48484A))
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "關閉顏色選擇",
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ClockTheme.entries.forEach { t ->
                val active = t == selectedTheme
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .then(
                            if (active) Modifier.border(2.5.dp, Color(0xFF0A84FF), CircleShape)
                            else Modifier
                        )
                        .clickable { onSelectTheme(t) }
                        .padding(4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    ThemeSwatchCircle(theme = t, sizeDp = 30)
                }
            }
        }
    }
}

@Composable
private fun StandByClockCustomizerView(
    style: FullClockStyle,
    enabledStyles: List<FullClockStyle>,
    theme: ClockTheme,
    use24Hour: Boolean,
    showNextAlarm: Boolean,
    weather: WeatherState,
    photos: List<DeskPhoto>,
    slideshowIntervalSec: Int,
    photoOverlayClock: Boolean,
    onCycleStyle: (Int) -> Unit,
    onSelectTheme: (ClockTheme) -> Unit,
    onDone: () -> Unit
) {
    var showColorBar by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF222224))
            .safeDrawingPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .verticalSwipeStepper(onStep = onCycleStyle)
    ) {
        // Top-right "完成" pill button
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF48484A))
                .clickable(onClick = onDone)
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            Text(text = "完成", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }

        // Centered Live Clock Card + Style Label
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth(0.84f)
                .fillMaxHeight(0.78f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color.Black)
                    .border(1.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(26.dp))
            ) {
                FullScreenStandByClock(
                    style = style,
                    theme = theme,
                    isNightRedActive = false,
                    use24Hour = use24Hour,
                    showNextAlarm = showNextAlarm,
                    weather = weather,
                    photos = photos,
                    slideshowIntervalSec = slideshowIntervalSec,
                    photoOverlayClock = photoOverlayClock
                )

                // Bottom-right Color Swatch Circle button (opens iPhone bottom Colors bar!)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(14.dp)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC636366))
                        .clickable { showColorBar = !showColorBar },
                    contentAlignment = Alignment.Center
                ) {
                    ThemeSwatchCircle(theme = theme, sizeDp = 22)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "${style.label}  ·  ${theme.label}（上下滑切換樣式 · 點圓圈選顏色）",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = Color(0xCCFFFFFF)
            )
        }

        // Right-edge vertical page indicator
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 4.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            enabledStyles.forEach { entry ->
                val active = entry == style
                Box(
                    modifier = Modifier
                        .size(if (active) 7.dp else 5.dp)
                        .clip(CircleShape)
                        .background(if (active) Color.White else Color.White.copy(alpha = 0.28f))
                )
            }
        }

        // iPhone-style bottom "顏色" swatch sheet
        AnimatedVisibility(
            visible = showColorBar,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 4.dp)
        ) {
            StandByColorPickerBar(
                selectedTheme = theme,
                onSelectTheme = onSelectTheme,
                onClose = { showColorBar = false }
            )
        }
    }
}

/**
 * Apple StandBy Long-Press Live Customizer for Split Mode:
 * Tap the bottom-right color swatch circle to open the iPhone Colors sheet, swap Left/Right sides,
 * or swipe either half vertically to switch clock style / info card, then tap "完成".
 */
@Composable
private fun StandBySplitCustomizerView(
    settings: DeskHubSettings,
    enabledInfoWidgets: List<SplitInfoWidget>,
    weather: WeatherState,
    photos: List<DeskPhoto>,
    onCycleClock: (Int) -> Unit,
    onCycleInfo: (Int) -> Unit,
    onSwapSides: () -> Unit,
    onSelectTheme: (ClockTheme) -> Unit,
    onDone: () -> Unit
) {
    var showColorBar by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF222224))
            .safeDrawingPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp)
    ) {
        // Top bar: Left "⇄ 左右互換" + Right "完成"
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF3A3A3C))
                    .clickable(onClick = onSwapSides)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.SwapHoriz,
                    contentDescription = "左右互換",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text("左右互換", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color.White)
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF48484A))
                    .clickable(onClick = onDone)
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Text("完成", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            }
        }

        // Centered Live Split Preview Card + Color Swatch Circle
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth(0.88f)
                .fillMaxHeight(0.76f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color.Black)
                    .border(1.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(26.dp))
                    .padding(10.dp)
            ) {
                val clockPane: @Composable (Modifier) -> Unit = { m ->
                    SplitClockPane(
                        style = settings.splitClockStyle,
                        theme = settings.clockTheme,
                        use24Hour = settings.use24HourFormat,
                        showSeconds = settings.showSeconds,
                        showNextAlarm = settings.showNextAlarmBadge,
                        isNightRed = false,
                        onCycleClock = onCycleClock,
                        showIndicatorDots = true,
                        modifier = m
                    )
                }
                val infoPane: @Composable (Modifier) -> Unit = { m ->
                    SplitInfoPane(
                        widget = settings.splitInfoWidget,
                        enabledWidgets = enabledInfoWidgets,
                        weather = weather,
                        tiles = settings.smartHomeTiles,
                        photos = photos,
                        slideshowIntervalSec = settings.slideshowIntervalSec,
                        use24Hour = settings.use24HourFormat,
                        isNightRed = false,
                        onCycleWidget = onCycleInfo,
                        onRefreshWeather = {},
                        onToggleTile = {},
                        showIndicatorDots = true,
                        modifier = m
                    )
                }

                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (settings.swapSplitSides) {
                        infoPane(Modifier.weight(1f).fillMaxHeight())
                        clockPane(Modifier.weight(1f).fillMaxHeight())
                    } else {
                        clockPane(Modifier.weight(1f).fillMaxHeight())
                        infoPane(Modifier.weight(1f).fillMaxHeight())
                    }
                }

                // Bottom-right Color Swatch Circle button (opens iPhone bottom Colors bar!)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC636366))
                        .clickable { showColorBar = !showColorBar },
                    contentAlignment = Alignment.Center
                ) {
                    ThemeSwatchCircle(theme = settings.clockTheme, sizeDp = 22)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "${settings.splitClockStyle.label} + ${settings.splitInfoWidget.label}  ·  ${settings.clockTheme.label}（點圓圈選顏色）",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = Color(0xCCFFFFFF)
            )
        }

        // iPhone-style bottom "顏色" swatch sheet
        AnimatedVisibility(
            visible = showColorBar,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 4.dp)
        ) {
            StandByColorPickerBar(
                selectedTheme = settings.clockTheme,
                onSelectTheme = onSelectTheme,
                onClose = { showColorBar = false }
            )
        }
    }
}

@Composable
fun SplitClockPane(
    style: SplitClockStyle,
    theme: ClockTheme,
    use24Hour: Boolean,
    showSeconds: Boolean,
    showNextAlarm: Boolean,
    isNightRed: Boolean,
    onCycleClock: (Int) -> Unit,
    showIndicatorDots: Boolean = true,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .background(Color.Black)
            .verticalSwipeStepper(onStep = onCycleClock)
    ) {
        AnimatedContent(
            targetState = style,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "splitClockAnim"
        ) { activeStyle ->
            SplitClockView(
                style = activeStyle,
                theme = theme,
                isNightRedActive = isNightRed,
                use24Hour = use24Hour,
                showSeconds = showSeconds,
                showNextAlarm = showNextAlarm
            )
        }

        if (showIndicatorDots) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                SplitClockStyle.entries.forEach { entry ->
                    val isActive = entry == style
                    Box(
                        modifier = Modifier
                            .size(if (isActive) 5.5.dp else 3.5.dp)
                            .clip(CircleShape)
                            .background(
                                if (isActive) Color.White.copy(alpha = 0.72f)
                                else Color.White.copy(alpha = 0.18f)
                            )
                    )
                }
            }
        }
    }
}

@Composable
fun SplitInfoPane(
    widget: SplitInfoWidget,
    weather: WeatherState,
    tiles: List<SmartHomeTile>,
    photos: List<DeskPhoto>,
    slideshowIntervalSec: Int,
    use24Hour: Boolean,
    isNightRed: Boolean,
    onCycleWidget: (Int) -> Unit,
    onRefreshWeather: () -> Unit,
    onToggleTile: (SmartHomeTile) -> Unit,
    showIndicatorDots: Boolean = true,
    enabledWidgets: List<SplitInfoWidget> = SplitInfoWidget.entries,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .background(Color.Black)
            .verticalSwipeStepper(onStep = onCycleWidget)
    ) {
        AnimatedContent(
            targetState = widget,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "splitInfoAnim"
        ) { active ->
            when (active) {
                SplitInfoWidget.WEATHER -> WeatherWidgetCard(
                    weather = weather,
                    isNightRed = isNightRed,
                    onRefresh = onRefreshWeather
                )
                SplitInfoWidget.BIG_DATE -> BigDateWidgetCard(
                    isNightRed = isNightRed
                )
                SplitInfoWidget.DATE_LUNAR_CALENDAR -> DateLunarCalendarWidgetCard(
                    isNightRed = isNightRed
                )
                SplitInfoWidget.CALENDAR -> CalendarWidgetCard(
                    isNightRed = isNightRed
                )
                SplitInfoWidget.SMART_HOME -> SmartHomeWidgetCard(
                    tiles = tiles,
                    isNightRed = isNightRed,
                    onToggleTile = onToggleTile
                )
                SplitInfoWidget.PHOTOS -> PhotoFrameView(
                    photos = photos,
                    intervalSeconds = slideshowIntervalSec,
                    showCornerClock = false,
                    use24Hour = use24Hour
                )
            }
        }

        if (showIndicatorDots) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                enabledWidgets.forEach { entry ->
                    val isActive = entry == widget
                    Box(
                        modifier = Modifier
                            .size(if (isActive) 5.5.dp else 3.5.dp)
                            .clip(CircleShape)
                            .background(
                                if (isActive) Color.White.copy(alpha = 0.72f)
                                else Color.White.copy(alpha = 0.18f)
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun Modifier.verticalSwipeStepper(onStep: (Int) -> Unit): Modifier {
    var accumulatedDrag by remember { mutableFloatStateOf(0f) }
    return this.pointerInput(Unit) {
        detectVerticalDragGestures(
            onDragStart = { accumulatedDrag = 0f },
            onDragEnd = {
                if (accumulatedDrag < -70f) onStep(1)
                else if (accumulatedDrag > 70f) onStep(-1)
                accumulatedDrag = 0f
            },
            onDragCancel = { accumulatedDrag = 0f },
            onVerticalDrag = { _, dragAmount -> accumulatedDrag += dragAmount }
        )
    }
}

@Composable
private fun Modifier.horizontalSwipeStepper(enabled: Boolean, onStep: (Int) -> Unit): Modifier {
    if (!enabled) return this
    var accumulatedDrag by remember { mutableFloatStateOf(0f) }
    return this.pointerInput(enabled) {
        detectHorizontalDragGestures(
            onDragStart = { accumulatedDrag = 0f },
            onDragEnd = {
                if (accumulatedDrag < -110f) onStep(1)
                else if (accumulatedDrag > 110f) onStep(-1)
                accumulatedDrag = 0f
            },
            onDragCancel = { accumulatedDrag = 0f },
            onHorizontalDrag = { _, dragAmount -> accumulatedDrag += dragAmount }
        )
    }
}

@Composable
private fun StatusPill(text: String, bg: Color, fg: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 11.dp, vertical = 5.dp)
    ) {
        Text(text = text, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = fg, maxLines = 1)
    }
}

@Composable
private fun DockModeButton(
    icon: ImageVector,
    label: String,
    showLabel: Boolean,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color(0xFF233754) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = if (showLabel) 12.dp else 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) DeskColors.AccentBlue else DeskColors.TextSecondary,
            modifier = Modifier.size(19.dp)
        )
        if (showLabel) {
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) DeskColors.TextPrimary else DeskColors.TextSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DockIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color(0xFF222836))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = DeskColors.TextPrimary,
            modifier = Modifier.size(19.dp)
        )
    }
}
