package com.deskhub.app.ui.desk

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Thermostat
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
import androidx.compose.ui.graphics.Brush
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
import com.deskhub.app.data.DarkSleepMode
import com.deskhub.app.data.DeskHubSettings
import com.deskhub.app.data.DisplayMode
import com.deskhub.app.data.SmartHomeTile
import com.deskhub.app.data.StandByWidget
import com.deskhub.app.gemini.VoiceState
import com.deskhub.app.photos.DeskPhoto
import com.deskhub.app.sensor.DarkRoomState
import com.deskhub.app.sensor.LightReading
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
    onCycleClockStyle: (Int) -> Unit,
    onCycleRightWidget: (Int) -> Unit,
    onRefreshWeather: () -> Unit,
    onToggleSmartHomeTile: (SmartHomeTile) -> Unit,
    onOpenGemini: () -> Unit,
    onLaunchSystemGemini: () -> Unit,
    onStartVoice: () -> Unit,
    onSendGeminiText: (String) -> Unit,
    onDismissGemini: () -> Unit,
    onManualSleep: () -> Unit,
    onWakeFromSleep: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var showControls by remember { mutableStateOf(true) }
    var burnInStep by remember { mutableIntStateOf(0) }

    val config = LocalConfiguration.current
    val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE

    // Auto-hide controls after 6 seconds for a clean StandBy experience
    LaunchedEffect(showControls) {
        if (showControls) {
            delay(6000L)
            showControls = false
        }
    }

    // Gentle OLED burn-in pixel shift every 60 seconds
    LaunchedEffect(settings.oledBurnInProtection) {
        while (settings.oledBurnInProtection) {
            delay(60_000L)
            burnInStep = (burnInStep + 1) % 8
        }
    }

    val shiftOffsets = listOf(0 to 0, 3 to 2, 5 to -2, 2 to -4, -3 to -2, -5 to 2, -2 to 4, 2 to 3)
    val (shiftX, shiftY) = if (settings.oledBurnInProtection) shiftOffsets[burnInStep] else 0 to 0

    // StandBy Night Red Mode automatically activates in dim rooms (lux <= 15) before full sleep
    val isNightRedActive = settings.nightRedModeInDimLight &&
        light.hasSensor &&
        light.lux in 0f..15f

    val showBlackoutOverlay =
        (darkRoom.isDarkSleeping && settings.sleepMode == DarkSleepMode.OLED_BLACKOUT) ||
            thermal.shouldThermalSleep

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DeskColors.PureBlack)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                showControls = !showControls
            }
    ) {
        // Main Content Display
        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset(x = shiftX.dp, y = shiftY.dp)
        ) {
            when (settings.displayMode) {
                DisplayMode.CLOCK -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .safeDrawingPadding()
                            .verticalSwipeStepper(onStep = onCycleClockStyle)
                    ) {
                        DeskClockDisplay(
                            style = settings.clockStyle,
                            theme = settings.clockTheme,
                            isNightRedActive = isNightRedActive,
                            use24Hour = settings.use24HourFormat,
                            showSeconds = settings.showSeconds,
                            showNextAlarm = settings.showNextAlarmBadge,
                            battery = battery,
                            light = light
                        )
                    }
                }
                DisplayMode.PHOTO_FRAME -> {
                    PhotoFrameView(
                        photos = photos,
                        intervalSeconds = settings.slideshowIntervalSec,
                        showCornerClock = settings.photoOverlayClock,
                        use24Hour = settings.use24HourFormat
                    )
                }
                DisplayMode.SPLIT -> {
                    val clockPane: @Composable (Modifier) -> Unit = { paneMod ->
                        Box(
                            modifier = paneMod
                                .clip(RoundedCornerShape(28.dp))
                                .background(Color.Black)
                                .verticalSwipeStepper(onStep = onCycleClockStyle)
                        ) {
                            DeskClockDisplay(
                                style = settings.clockStyle,
                                theme = settings.clockTheme,
                                isNightRedActive = isNightRedActive,
                                use24Hour = settings.use24HourFormat,
                                showSeconds = settings.showSeconds,
                                showNextAlarm = settings.showNextAlarmBadge,
                                battery = battery,
                                light = light,
                                compact = true
                            )
                        }
                    }
                    val widgetPane: @Composable (Modifier) -> Unit = { paneMod ->
                        StandByRightWidgetStack(
                            activeWidget = settings.activeRightWidget,
                            weather = weather,
                            tiles = settings.smartHomeTiles,
                            photos = photos,
                            slideshowIntervalSec = settings.slideshowIntervalSec,
                            use24Hour = settings.use24HourFormat,
                            isNightRed = isNightRedActive,
                            onCycleWidget = onCycleRightWidget,
                            onRefreshWeather = onRefreshWeather,
                            onToggleTile = onToggleSmartHomeTile,
                            modifier = paneMod
                        )
                    }

                    if (isLandscape) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .safeDrawingPadding()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            if (settings.swapSplitSides) {
                                widgetPane(Modifier.weight(1f).fillMaxHeight())
                                clockPane(Modifier.weight(1f).fillMaxHeight())
                            } else {
                                clockPane(Modifier.weight(1f).fillMaxHeight())
                                widgetPane(Modifier.weight(1f).fillMaxHeight())
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .safeDrawingPadding()
                                .padding(start = 16.dp, end = 16.dp, top = 50.dp, bottom = 84.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (settings.swapSplitSides) {
                                widgetPane(Modifier.weight(1.02f).fillMaxWidth())
                                clockPane(Modifier.weight(0.98f).fillMaxWidth())
                            } else {
                                clockPane(Modifier.weight(0.98f).fillMaxWidth())
                                widgetPane(Modifier.weight(1.02f).fillMaxWidth())
                            }
                        }
                    }
                }
            }
        }

        // Top-Right Telemetry Bar: Battery ring is hidden by default until tapped (or if alwaysShowBatteryRing is enabled)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .safeDrawingPadding()
                .padding(top = 10.dp, end = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (darkRoom.pendingCountdownSeconds != null) {
                StatusPill(
                    text = "房间变暗 · ${darkRoom.pendingCountdownSeconds}s 息屏",
                    bg = Color(0xCC1C1C1E),
                    fg = Color(0xFFFF9F0A)
                )
            }
            if (thermal.isOverheating || thermal.shouldDimScreen) {
                StatusPill(
                    text = "高温保护 ${"%.1f".format(battery.temperatureCelsius)}°C",
                    bg = Color(0xCC3A1414),
                    fg = DeskColors.WarnAmber
                )
            }
            if (voiceState == VoiceState.WAKE_STANDBY) {
                StatusPill(
                    text = "Gemini 待命",
                    bg = Color(0xB3162836),
                    fg = DeskColors.AccentTeal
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

        // Floating toast banner
        AnimatedVisibility(
            visible = statusBanner != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .safeDrawingPadding()
                .padding(top = 12.dp, start = 16.dp, end = 16.dp)
        ) {
            statusBanner?.let { msg ->
                StatusPill(
                    text = msg,
                    bg = Color(0xE8182234),
                    fg = DeskColors.AccentBlue
                )
            }
        }

        // Auto-hiding Floating Bottom Control Dock (4 clean buttons: Clock, Photos, Split, Settings — never scrolls)
        AnimatedVisibility(
            visible = showControls && !showBlackoutOverlay && !geminiUi.visible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xE814161D))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DockModeButton(
                    icon = Icons.Rounded.Schedule,
                    label = "時鐘",
                    showLabel = isLandscape,
                    selected = settings.displayMode == DisplayMode.CLOCK,
                    onClick = { onSwitchMode(DisplayMode.CLOCK) }
                )
                DockModeButton(
                    icon = Icons.Rounded.PhotoLibrary,
                    label = "相簿",
                    showLabel = isLandscape,
                    selected = settings.displayMode == DisplayMode.PHOTO_FRAME,
                    onClick = { onSwitchMode(DisplayMode.PHOTO_FRAME) }
                )
                DockModeButton(
                    icon = Icons.Rounded.Dashboard,
                    label = "雙欄",
                    showLabel = isLandscape,
                    selected = settings.displayMode == DisplayMode.SPLIT,
                    onClick = { onSwitchMode(DisplayMode.SPLIT) }
                )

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

        // Pure-Black OLED Sleep / Thermal Protection Sleep Overlay
        if (showBlackoutOverlay) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(DeskColors.PureBlack)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onWakeFromSleep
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
                            text = "电池高温休眠保护中 (${"%.1f".format(battery.temperatureCelsius)}°C)",
                            fontSize = 13.sp,
                            color = Color(0x66FFB74D)
                        )
                        Text(
                            text = "温度下降后自动恢复 · 轻触屏幕临时查看",
                            fontSize = 11.sp,
                            color = Color(0x44FFFFFF)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StandByRightWidgetStack(
    activeWidget: StandByWidget,
    weather: WeatherState,
    tiles: List<SmartHomeTile>,
    photos: List<DeskPhoto>,
    slideshowIntervalSec: Int,
    use24Hour: Boolean,
    isNightRed: Boolean,
    onCycleWidget: (Int) -> Unit,
    onRefreshWeather: () -> Unit,
    onToggleTile: (SmartHomeTile) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .background(Color.Black)
            .verticalSwipeStepper(onStep = onCycleWidget)
    ) {
        AnimatedContent(
            targetState = activeWidget,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "rightWidgetStack"
        ) { widget ->
            when (widget) {
                StandByWidget.WEATHER -> WeatherWidgetCard(
                    weather = weather,
                    isNightRed = isNightRed,
                    onRefresh = onRefreshWeather
                )
                StandByWidget.CALENDAR -> CalendarWidgetCard(
                    isNightRed = isNightRed
                )
                StandByWidget.SMART_HOME -> SmartHomeWidgetCard(
                    tiles = tiles,
                    isNightRed = isNightRed,
                    onToggleTile = onToggleTile
                )
                StandByWidget.PHOTOS -> PhotoFrameView(
                    photos = photos,
                    intervalSeconds = slideshowIntervalSec,
                    showCornerClock = false,
                    use24Hour = use24Hour
                )
            }
        }

        // Subtle iOS StandBy vertical page indicator dots on the right edge
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            StandByWidget.entries.forEach { entry ->
                val isActive = entry == activeWidget
                Box(
                    modifier = Modifier
                        .size(if (isActive) 6.dp else 4.dp)
                        .clip(CircleShape)
                        .background(
                            if (isActive) Color.White.copy(alpha = 0.75f)
                            else Color.White.copy(alpha = 0.20f)
                        )
                )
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
                if (accumulatedDrag < -70f) {
                    onStep(1)
                } else if (accumulatedDrag > 70f) {
                    onStep(-1)
                }
                accumulatedDrag = 0f
            },
            onDragCancel = { accumulatedDrag = 0f },
            onVerticalDrag = { _, dragAmount ->
                accumulatedDrag += dragAmount
            }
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
