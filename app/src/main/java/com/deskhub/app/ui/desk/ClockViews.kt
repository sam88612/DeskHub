package com.deskhub.app.ui.desk

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deskhub.app.battery.BatteryState
import com.deskhub.app.data.ClockStyle
import com.deskhub.app.sensor.LightReading
import com.deskhub.app.ui.theme.DeskColors
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun rememberCurrentDateTime(): LocalDateTime {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(1000L)
        }
    }
    return now
}

@Composable
fun DeskClockDisplay(
    style: ClockStyle,
    use24Hour: Boolean,
    showSeconds: Boolean,
    battery: BatteryState,
    light: LightReading,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val now = rememberCurrentDateTime()
    val hourStr = if (use24Hour) "%02d".format(now.hour) else {
        val h12 = now.hour % 12
        "%02d".format(if (h12 == 0) 12 else h12)
    }
    val minStr = "%02d".format(now.minute)
    val secStr = "%02d".format(now.second)
    val amPm = if (use24Hour) "" else if (now.hour < 12) "AM" else "PM"
    val dateStr = remember(now.toLocalDate()) {
        now.format(DateTimeFormatter.ofPattern("yyyy年M月d日  EEEE", Locale.CHINA))
    }

    when (style) {
        ClockStyle.MINIMAL -> MinimalClockView(
            hour = hourStr,
            minute = minStr,
            second = secStr,
            amPm = amPm,
            showSeconds = showSeconds,
            dateStr = dateStr,
            compact = compact,
            modifier = modifier
        )
        ClockStyle.FLIP -> FlipClockView(
            hour = hourStr,
            minute = minStr,
            second = secStr,
            amPm = amPm,
            showSeconds = showSeconds,
            dateStr = dateStr,
            compact = compact,
            modifier = modifier
        )
        ClockStyle.AMBIENT -> AmbientClockView(
            hour = hourStr,
            minute = minStr,
            second = secStr,
            amPm = amPm,
            showSeconds = showSeconds,
            dateStr = dateStr,
            battery = battery,
            light = light,
            compact = compact,
            modifier = modifier
        )
    }
}

@Composable
private fun MinimalClockView(
    hour: String,
    minute: String,
    second: String,
    amPm: String,
    showSeconds: Boolean,
    dateStr: String,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val pulse = rememberInfiniteTransition(label = "colon")
    val colonAlpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 0.28f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "colonAlpha"
    )
    val digitSize: TextUnit = if (compact) 74.sp else 128.sp

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = hour,
                fontSize = digitSize,
                fontWeight = FontWeight.Light,
                fontFamily = FontFamily.SansSerif,
                color = DeskColors.TextPrimary,
                letterSpacing = (-2).sp
            )
            Text(
                text = ":",
                fontSize = digitSize,
                fontWeight = FontWeight.Light,
                color = DeskColors.AccentBlue,
                modifier = Modifier
                    .alpha(colonAlpha)
                    .padding(horizontal = 4.dp)
            )
            Text(
                text = minute,
                fontSize = digitSize,
                fontWeight = FontWeight.Light,
                fontFamily = FontFamily.SansSerif,
                color = DeskColors.TextPrimary,
                letterSpacing = (-2).sp
            )
            if (showSeconds) {
                Text(
                    text = ":$second",
                    fontSize = if (compact) 28.sp else 44.sp,
                    fontWeight = FontWeight.Normal,
                    color = DeskColors.AccentTeal,
                    modifier = Modifier.padding(start = 6.dp, bottom = if (compact) 12.dp else 20.dp)
                )
            }
            if (amPm.isNotEmpty()) {
                Text(
                    text = amPm,
                    fontSize = if (compact) 18.sp else 26.sp,
                    fontWeight = FontWeight.Medium,
                    color = DeskColors.TextSecondary,
                    modifier = Modifier.padding(start = 8.dp, bottom = if (compact) 14.dp else 24.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(if (compact) 6.dp else 12.dp))
        Text(
            text = dateStr,
            fontSize = if (compact) 15.sp else 22.sp,
            fontWeight = FontWeight.Normal,
            color = DeskColors.TextSecondary,
            letterSpacing = 1.sp
        )
    }
}

@Composable
private fun FlipClockView(
    hour: String,
    minute: String,
    second: String,
    amPm: String,
    showSeconds: Boolean,
    dateStr: String,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val cardHeight = if (compact) 120.dp else 190.dp
    val cardWidth = if (compact) 116.dp else 192.dp
    val fontSize = if (compact) 68.sp else 118.sp

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 18.dp)
        ) {
            FlipCard(
                text = hour,
                badge = amPm,
                width = cardWidth,
                height = cardHeight,
                fontSize = fontSize
            )
            FlipCard(
                text = minute,
                badge = if (showSeconds) second else "",
                width = cardWidth,
                height = cardHeight,
                fontSize = fontSize
            )
        }
        Spacer(modifier = Modifier.height(if (compact) 14.dp else 22.dp))
        Text(
            text = dateStr,
            fontSize = if (compact) 14.sp else 20.sp,
            fontWeight = FontWeight.Medium,
            color = DeskColors.TextSecondary,
            letterSpacing = 1.2.sp
        )
    }
}

@Composable
private fun FlipCard(
    text: String,
    badge: String,
    width: androidx.compose.ui.unit.Dp,
    height: androidx.compose.ui.unit.Dp,
    fontSize: TextUnit
) {
    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF1A2233), Color(0xFF111722), Color(0xFF0D121B))
                )
            )
            .border(1.dp, Color(0xFF283449), RoundedCornerShape(22.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            color = DeskColors.TextPrimary,
            letterSpacing = (-2).sp
        )
        // Classic horizontal flip-clock split line
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .background(Color(0xCC04060A))
                .align(Alignment.Center)
        )
        if (badge.isNotBlank()) {
            Text(
                text = badge,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = DeskColors.AccentBlue,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
            )
        }
    }
}

@Composable
private fun AmbientClockView(
    hour: String,
    minute: String,
    second: String,
    amPm: String,
    showSeconds: Boolean,
    dateStr: String,
    battery: BatteryState,
    light: LightReading,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val digitSize = if (compact) 68.sp else 112.sp
    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = if (compact) 16.dp else 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        // Glowing vertical accent bar
        Box(
            modifier = Modifier
                .width(5.dp)
                .height(if (compact) 120.dp else 170.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(DeskColors.AccentBlue, DeskColors.AccentViolet, DeskColors.AccentTeal)
                    )
                )
        )
        Spacer(modifier = Modifier.width(if (compact) 16.dp else 28.dp))
        Column {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "$hour:$minute",
                    fontSize = digitSize,
                    fontWeight = FontWeight.SemiBold,
                    color = DeskColors.TextPrimary,
                    letterSpacing = (-2).sp
                )
                if (showSeconds) {
                    Text(
                        text = ":$second",
                        fontSize = if (compact) 26.sp else 38.sp,
                        color = DeskColors.AccentTeal,
                        modifier = Modifier.padding(start = 6.dp, bottom = if (compact) 12.dp else 18.dp)
                    )
                }
                if (amPm.isNotEmpty()) {
                    Text(
                        text = amPm,
                        fontSize = if (compact) 16.sp else 24.sp,
                        color = DeskColors.TextSecondary,
                        modifier = Modifier.padding(start = 8.dp, bottom = if (compact) 12.dp else 20.dp)
                    )
                }
            }
            Text(
                text = dateStr,
                fontSize = if (compact) 14.sp else 20.sp,
                color = DeskColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (battery.levelPercent >= 0) {
                    val chargeMark = if (battery.isCharging) "⚡" else "🔋"
                    TelemetryChip("$chargeMark ${battery.levelPercent}% · ${"%.1f".format(battery.temperatureCelsius)}°C")
                }
                if (light.hasSensor && light.lux >= 0f) {
                    TelemetryChip("☀ ${"%.0f".format(light.lux)} lx")
                }
            }
        }
    }
}

@Composable
private fun TelemetryChip(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF151E2E))
            .border(1.dp, Color(0xFF26354D), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        Text(text = text, fontSize = 12.sp, color = DeskColors.TextSecondary)
    }
}
