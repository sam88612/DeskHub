package com.deskhub.app.ui.desk

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import com.deskhub.app.gemini.VoiceState
import com.deskhub.app.photos.DeskPhoto
import com.deskhub.app.sensor.DarkRoomState
import com.deskhub.app.sensor.LightReading
import com.deskhub.app.ui.theme.DeskColors
import kotlinx.coroutines.delay

@Composable
fun DeskScreen(
    settings: DeskHubSettings,
    battery: BatteryState,
    light: LightReading,
    darkRoom: DarkRoomState,
    thermal: ThermalProtectionState,
    photos: List<DeskPhoto>,
    geminiUi: GeminiUiState,
    voiceState: VoiceState,
    partialTranscript: String,
    statusBanner: String?,
    onSwitchMode: (DisplayMode) -> Unit,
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
                    DeskClockDisplay(
                        style = settings.clockStyle,
                        theme = settings.clockTheme,
                        isNightRedActive = isNightRedActive,
                        use24Hour = settings.use24HourFormat,
                        showSeconds = settings.showSeconds,
                        battery = battery,
                        light = light,
                        modifier = Modifier.safeDrawingPadding()
                    )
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
                    if (isLandscape) {
                        // Landscape: Apple StandBy 2-widget horizontal layout
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .safeDrawingPadding()
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1.05f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(28.dp))
                                    .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(28.dp))
                            ) {
                                PhotoFrameView(
                                    photos = photos,
                                    intervalSeconds = settings.slideshowIntervalSec,
                                    showCornerClock = false,
                                    use24Hour = settings.use24HourFormat
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(0.95f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(28.dp))
                                    .background(Color(0xFF0A0B0E))
                                    .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(28.dp))
                            ) {
                                DeskClockDisplay(
                                    style = settings.clockStyle,
                                    theme = settings.clockTheme,
                                    isNightRedActive = isNightRedActive,
                                    use24Hour = settings.use24HourFormat,
                                    showSeconds = settings.showSeconds,
                                    battery = battery,
                                    light = light,
                                    compact = true
                                )
                            }
                        }
                    } else {
                        // Portrait: clean stacked 2-widget vertical layout so neither widget gets squished
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .safeDrawingPadding()
                                .padding(start = 16.dp, end = 16.dp, top = 48.dp, bottom = 84.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(28.dp))
                                    .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(28.dp))
                            ) {
                                PhotoFrameView(
                                    photos = photos,
                                    intervalSeconds = settings.slideshowIntervalSec,
                                    showCornerClock = false,
                                    use24Hour = settings.use24HourFormat
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(0.92f)
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(28.dp))
                                    .background(Color(0xFF0A0B0E))
                                    .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(28.dp))
                            ) {
                                DeskClockDisplay(
                                    style = settings.clockStyle,
                                    theme = settings.clockTheme,
                                    isNightRedActive = isNightRedActive,
                                    use24Hour = settings.use24HourFormat,
                                    showSeconds = settings.showSeconds,
                                    battery = battery,
                                    light = light,
                                    compact = true
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top Telemetry Bar with proper safe-area padding & sleek iOS battery capsule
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
            if (battery.levelPercent >= 0) {
                IosBatteryCapsule(
                    battery = battery,
                    chargeStopPercent = settings.chargeStopPercent,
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

        // Auto-hiding Floating Bottom Control Dock (safe-area inset + never clips settings button)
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
                    .background(Color(0xE614161D))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DockModeButton(
                    icon = Icons.Rounded.Schedule,
                    label = "时钟",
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
                    label = "双栏",
                    showLabel = isLandscape,
                    selected = settings.displayMode == DisplayMode.SPLIT,
                    onClick = { onSwitchMode(DisplayMode.SPLIT) }
                )

                Spacer(modifier = Modifier.width(2.dp))

                // Prominent Gemini Button
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(
                            Brush.horizontalGradient(
                                listOf(DeskColors.AccentBlue, DeskColors.AccentViolet)
                            )
                        )
                        .clickable {
                            if (settings.preferSystemGeminiOnButton) onLaunchSystemGemini()
                            else onOpenGemini()
                        }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = "Gemini",
                        tint = Color(0xFF06101E),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Gemini",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF06101E),
                        maxLines = 1
                    )
                }

                Spacer(modifier = Modifier.width(2.dp))

                DockIconButton(
                    icon = Icons.Rounded.Bedtime,
                    contentDescription = "立即熄屏",
                    onClick = onManualSleep
                )
                DockIconButton(
                    icon = Icons.Rounded.Settings,
                    contentDescription = "设置",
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
