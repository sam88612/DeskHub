package com.deskhub.app.ui.desk

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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

    // Auto-hide controls after 6 seconds for a clean desk-clock experience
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

    val shiftOffsets = listOf(0 to 0, 4 to 2, 6 to -2, 2 to -5, -4 to -3, -6 to 2, -3 to 5, 3 to 4)
    val (shiftX, shiftY) = if (settings.oledBurnInProtection) shiftOffsets[burnInStep] else 0 to 0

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
                        use24Hour = settings.use24HourFormat,
                        showSeconds = settings.showSeconds,
                        battery = battery,
                        light = light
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
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1.08f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(24.dp))
                                .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(24.dp))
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
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color(0xFF0A0F18))
                                .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(24.dp))
                        ) {
                            DeskClockDisplay(
                                style = settings.clockStyle,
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

        // Top Telemetry Pill Bar (always subtle, highlights dark countdown or thermal warning)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 14.dp, end = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (darkRoom.pendingCountdownSeconds != null) {
                StatusPill(
                    text = "房间变暗 · ${darkRoom.pendingCountdownSeconds}s 后息屏",
                    bg = Color(0xCC1E293B),
                    fg = DeskColors.AccentBlue
                )
            }
            if (thermal.isOverheating || thermal.shouldDimScreen) {
                StatusPill(
                    text = "高温保护 ${"%.1f".format(battery.temperatureCelsius)}°C",
                    bg = Color(0xCC451A1A),
                    fg = DeskColors.WarnAmber
                )
            }
            if (voiceState == VoiceState.WAKE_STANDBY) {
                StatusPill(
                    text = "Gemini 语音待命",
                    bg = Color(0xB3162836),
                    fg = DeskColors.AccentTeal
                )
            }
            if (battery.levelPercent >= 0) {
                val bolt = if (battery.isCharging) "⚡" else ""
                val tempText = if (battery.temperatureCelsius > 0f) " ${"%.0f".format(battery.temperatureCelsius)}°C" else ""
                StatusPill(
                    text = "$bolt${battery.levelPercent}%$tempText",
                    bg = Color(0x880B1220),
                    fg = if (battery.levelPercent >= settings.chargeStopPercent && battery.isCharging) {
                        DeskColors.SafeGreen
                    } else {
                        Color(0xCCFFFFFF)
                    }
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
                .padding(top = 16.dp)
        ) {
            statusBanner?.let { msg ->
                StatusPill(
                    text = msg,
                    bg = Color(0xE0132238),
                    fg = DeskColors.AccentBlue
                )
            }
        }

        // Auto-hiding Floating Bottom Control Dock
        AnimatedVisibility(
            visible = showControls && !showBlackoutOverlay && !geminiUi.visible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 18.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xE00F172A))
                    .border(1.dp, Color(0xFF283752), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DockModeButton(
                    icon = Icons.Rounded.Schedule,
                    label = "时钟",
                    selected = settings.displayMode == DisplayMode.CLOCK,
                    onClick = { onSwitchMode(DisplayMode.CLOCK) }
                )
                DockModeButton(
                    icon = Icons.Rounded.PhotoLibrary,
                    label = "相簿",
                    selected = settings.displayMode == DisplayMode.PHOTO_FRAME,
                    onClick = { onSwitchMode(DisplayMode.PHOTO_FRAME) }
                )
                DockModeButton(
                    icon = Icons.Rounded.Dashboard,
                    label = "双栏",
                    selected = settings.displayMode == DisplayMode.SPLIT,
                    onClick = { onSwitchMode(DisplayMode.SPLIT) }
                )

                Spacer(modifier = Modifier.width(6.dp))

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
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = "Gemini",
                        tint = Color(0xFF06101E),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Gemini",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF06101E)
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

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
        Text(text = text, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = fg)
    }
}

@Composable
private fun DockModeButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color(0xFF1E3A5F) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) DeskColors.AccentBlue else DeskColors.TextSecondary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) DeskColors.TextPrimary else DeskColors.TextSecondary
        )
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
            .size(36.dp)
            .clip(CircleShape)
            .background(Color(0xFF1A2438))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = DeskColors.TextPrimary,
            modifier = Modifier.size(18.dp)
        )
    }
}
