package com.deskhub.app.ui.desk

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deskhub.app.battery.BatteryState
import com.deskhub.app.data.ClockStyle
import com.deskhub.app.data.ClockTheme
import com.deskhub.app.sensor.LightReading
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private data class StandByPalette(
    val gradientTop: Color,
    val gradientBottom: Color,
    val accent: Color,
    val secondaryText: Color,
    val cardTop: Color,
    val cardBottom: Color
)

private fun paletteFor(theme: ClockTheme, forceNightRed: Boolean): StandByPalette {
    val effective = if (forceNightRed) ClockTheme.NIGHT_RED else theme
    return when (effective) {
        ClockTheme.CLASSIC_WHITE -> StandByPalette(
            gradientTop = Color(0xFFFFFFFF),
            gradientBottom = Color(0xFFD6DCE6),
            accent = Color(0xFFFF9500), // Apple StandBy Orange
            secondaryText = Color(0xB3FFFFFF),
            cardTop = Color(0xFF1C1C1E),
            cardBottom = Color(0xFF121214)
        )
        ClockTheme.WARM_AMBER -> StandByPalette(
            gradientTop = Color(0xFFFFE1A8),
            gradientBottom = Color(0xFFFF8C42),
            accent = Color(0xFFFF9F0A),
            secondaryText = Color(0xCCFFD29D),
            cardTop = Color(0xFF211A14),
            cardBottom = Color(0xFF14100C)
        )
        ClockTheme.OCEAN_BLUE -> StandByPalette(
            gradientTop = Color(0xFFD6F0FF),
            gradientBottom = Color(0xFF5AC8FA),
            accent = Color(0xFF64D2FF),
            secondaryText = Color(0xCCAEE4FF),
            cardTop = Color(0xFF131D29),
            cardBottom = Color(0xFF0C121A)
        )
        ClockTheme.NEON_ROSE -> StandByPalette(
            gradientTop = Color(0xFFFFD1E8),
            gradientBottom = Color(0xFFBF5AF2),
            accent = Color(0xFFFF375F),
            secondaryText = Color(0xCCECB8FF),
            cardTop = Color(0xFF211528),
            cardBottom = Color(0xFF140D19)
        )
        ClockTheme.NIGHT_RED -> StandByPalette(
            gradientTop = Color(0xFFFF453A),
            gradientBottom = Color(0xFFB71C1C),
            accent = Color(0xFFFF3B30),
            secondaryText = Color(0xAAFF453A),
            cardTop = Color(0xFF1A0909),
            cardBottom = Color(0xFF100505)
        )
    }
}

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
    theme: ClockTheme,
    isNightRedActive: Boolean,
    use24Hour: Boolean,
    showSeconds: Boolean,
    battery: BatteryState,
    light: LightReading,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val now = rememberCurrentDateTime()
    val palette = remember(theme, isNightRedActive) { paletteFor(theme, isNightRedActive) }

    val hourStr = if (use24Hour) "%02d".format(now.hour) else {
        val h12 = now.hour % 12
        "%02d".format(if (h12 == 0) 12 else h12)
    }
    val minStr = "%02d".format(now.minute)
    val secStr = "%02d".format(now.second)
    val amPm = if (use24Hour) "" else if (now.hour < 12) "AM" else "PM"
    val dateStr = remember(now.toLocalDate()) {
        now.format(DateTimeFormatter.ofPattern("M月d日  EEEE", Locale.TRADITIONAL_CHINESE))
    }

    when (style) {
        ClockStyle.STANDBY_FLOAT -> StandByFloatClock(
            hour = hourStr,
            minute = minStr,
            second = secStr,
            amPm = amPm,
            showSeconds = showSeconds,
            dateStr = dateStr,
            palette = palette,
            modifier = modifier
        )
        ClockStyle.STANDBY_ANALOG -> StandByAnalogClock(
            now = now,
            dateStr = dateStr,
            palette = palette,
            modifier = modifier
        )
        ClockStyle.FLIP -> StandByFlipClock(
            hour = hourStr,
            minute = minStr,
            second = secStr,
            amPm = amPm,
            showSeconds = showSeconds,
            dateStr = dateStr,
            palette = palette,
            modifier = modifier
        )
        ClockStyle.MINIMAL -> MinimalClockView(
            hour = hourStr,
            minute = minStr,
            second = secStr,
            amPm = amPm,
            showSeconds = showSeconds,
            dateStr = dateStr,
            palette = palette,
            modifier = modifier
        )
    }
}

/**
 * iPhone StandBy "Float" inspired clock: bold, full-bleed responsive numerals with warm/cool gradient
 * and zero risk of wrapping or clipping at any screen width.
 */
@Composable
private fun StandByFloatClock(
    hour: String,
    minute: String,
    second: String,
    amPm: String,
    showSeconds: Boolean,
    dateStr: String,
    palette: StandByPalette,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        val isWide = maxWidth > maxHeight * 1.15f
        val digitSp: TextUnit = if (isWide) {
            min(maxWidth.value * 0.27f, maxHeight.value * 0.60f).coerceIn(48f, 188f).sp
        } else {
            min(maxWidth.value * 0.30f, maxHeight.value * 0.34f).coerceIn(48f, 148f).sp
        }
        val dateSp = (digitSp.value * 0.145f).coerceIn(14f, 24f).sp
        val gradientBrush = Brush.verticalGradient(
            colors = listOf(palette.gradientTop, palette.gradientBottom)
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Subtle iOS-style uppercase date & day above the clock
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = dateStr,
                    fontSize = dateSp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.secondaryText,
                    letterSpacing = 1.sp,
                    maxLines = 1,
                    softWrap = false
                )
                if (amPm.isNotEmpty()) {
                    Text(
                        text = amPm,
                        fontSize = (dateSp.value * 0.88f).sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.accent,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.height(if (isWide) 2.dp else 6.dp))

            // Main StandBy Giant Gradient Numerals
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "$hour:$minute",
                    style = TextStyle(
                        brush = gradientBrush,
                        fontSize = digitSp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.SansSerif,
                        letterSpacing = (-digitSp.value * 0.04f).sp,
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1,
                    softWrap = false
                )
                if (showSeconds) {
                    Text(
                        text = second,
                        style = TextStyle(
                            brush = gradientBrush,
                            fontSize = (digitSp.value * 0.30f).coerceIn(18f, 48f).sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        modifier = Modifier.padding(start = 6.dp, bottom = (digitSp.value * 0.14f).dp),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/**
 * iPhone StandBy Analog Dial: sleek circular clock with crisp hour indices,
 * rounded white hands, and iconic Apple Orange sweep second hand.
 */
@Composable
private fun StandByAnalogClock(
    now: LocalDateTime,
    dateStr: String,
    palette: StandByPalette,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        val dialSize = (min(maxWidth.value, maxHeight.value) * 0.78f).coerceIn(130f, 340f).dp

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(dialSize)
                    .aspectRatio(1f),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val radius = size.minDimension / 2f
                    val center = Offset(size.width / 2f, size.height / 2f)

                    // Subtle matte dial ring
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(palette.cardTop, Color(0xFF08090C)),
                            center = center,
                            radius = radius
                        ),
                        radius = radius
                    )
                    drawCircle(
                        color = palette.secondaryText.copy(alpha = 0.16f),
                        radius = radius - 2f,
                        style = Stroke(width = 2.dp.toPx())
                    )

                    // 60 minute & 12 hour tick marks
                    for (i in 0 until 60) {
                        val angleRad = (i * 6.0 - 90.0) * PI / 180.0
                        val isHour = i % 5 == 0
                        val isMajor = i % 15 == 0
                        val outerR = radius * 0.89f
                        val innerR = when {
                            isMajor -> radius * 0.74f
                            isHour -> radius * 0.78f
                            else -> radius * 0.84f
                        }
                        val strokeW = when {
                            isMajor -> 3.6.dp.toPx()
                            isHour -> 2.4.dp.toPx()
                            else -> 1.1.dp.toPx()
                        }
                        val tickColor = when {
                            isMajor -> palette.gradientTop
                            isHour -> palette.gradientTop.copy(alpha = 0.82f)
                            else -> palette.secondaryText.copy(alpha = 0.28f)
                        }
                        drawLine(
                            color = tickColor,
                            start = Offset(
                                center.x + (innerR * cos(angleRad)).toFloat(),
                                center.y + (innerR * sin(angleRad)).toFloat()
                            ),
                            end = Offset(
                                center.x + (outerR * cos(angleRad)).toFloat(),
                                center.y + (outerR * sin(angleRad)).toFloat()
                            ),
                            strokeWidth = strokeW,
                            cap = StrokeCap.Round
                        )
                    }

                    val hourFloat = (now.hour % 12) + now.minute / 60f
                    val minuteFloat = now.minute + now.second / 60f
                    val secondFloat = now.second.toFloat()

                    // Hour hand
                    val hourAngle = (hourFloat * 30.0 - 90.0) * PI / 180.0
                    drawLine(
                        color = palette.gradientTop,
                        start = center,
                        end = Offset(
                            center.x + (radius * 0.48f * cos(hourAngle)).toFloat(),
                            center.y + (radius * 0.48f * sin(hourAngle)).toFloat()
                        ),
                        strokeWidth = 6.dp.toPx(),
                        cap = StrokeCap.Round
                    )

                    // Minute hand
                    val minAngle = (minuteFloat * 6.0 - 90.0) * PI / 180.0
                    drawLine(
                        color = palette.gradientBottom,
                        start = center,
                        end = Offset(
                            center.x + (radius * 0.69f * cos(minAngle)).toFloat(),
                            center.y + (radius * 0.69f * sin(minAngle)).toFloat()
                        ),
                        strokeWidth = 4.2.dp.toPx(),
                        cap = StrokeCap.Round
                    )

                    // Iconic Apple StandBy Orange Second Hand
                    val secAngle = (secondFloat * 6.0 - 90.0) * PI / 180.0
                    val tailAngle = secAngle + PI
                    drawLine(
                        color = palette.accent,
                        start = Offset(
                            center.x + (radius * 0.16f * cos(tailAngle)).toFloat(),
                            center.y + (radius * 0.16f * sin(tailAngle)).toFloat()
                        ),
                        end = Offset(
                            center.x + (radius * 0.78f * cos(secAngle)).toFloat(),
                            center.y + (radius * 0.78f * sin(secAngle)).toFloat()
                        ),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )

                    // Center jewel dot
                    drawCircle(color = palette.accent, radius = 5.dp.toPx(), center = center)
                    drawCircle(color = Color.Black, radius = 2.dp.toPx(), center = center)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = dateStr,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = palette.secondaryText,
                letterSpacing = 0.8.sp,
                maxLines = 1
            )
        }
    }
}

/**
 * Redesigned responsive Flip Clock: computes exact card width/height and font size
 * from available space so digits NEVER wrap onto 2 lines.
 */
@Composable
private fun StandByFlipClock(
    hour: String,
    minute: String,
    second: String,
    amPm: String,
    showSeconds: Boolean,
    dateStr: String,
    palette: StandByPalette,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        val gap = (maxWidth * 0.04f).coerceIn(8.dp, 20.dp)
        val maxCardW = ((maxWidth - gap) / 2f).coerceAtMost(210.dp)
        val maxCardH = (maxHeight * 0.68f).coerceAtMost(210.dp)
        val cardSize = min(maxCardW.value, maxCardH.value).coerceAtLeast(72f).dp
        val digitSp = (cardSize.value * 0.56f).sp

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(gap)
            ) {
                FlipTile(
                    text = hour,
                    badge = amPm,
                    size = cardSize,
                    fontSize = digitSp,
                    palette = palette
                )
                FlipTile(
                    text = minute,
                    badge = if (showSeconds) second else "",
                    size = cardSize,
                    fontSize = digitSp,
                    palette = palette
                )
            }
            Spacer(modifier = Modifier.height((cardSize.value * 0.11f).coerceIn(8f, 20f).dp))
            Text(
                text = dateStr,
                fontSize = (cardSize.value * 0.12f).coerceIn(13f, 20f).sp,
                fontWeight = FontWeight.Medium,
                color = palette.secondaryText,
                letterSpacing = 1.sp,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun FlipTile(
    text: String,
    badge: String,
    size: Dp,
    fontSize: TextUnit,
    palette: StandByPalette
) {
    val corner = (size.value * 0.16f).dp
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(
                Brush.verticalGradient(listOf(palette.cardTop, palette.cardBottom))
            )
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(corner)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = TextStyle(
                brush = Brush.verticalGradient(listOf(palette.gradientTop, palette.gradientBottom)),
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-2).sp,
                fontFeatureSettings = "tnum"
            ),
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false
        )
        // Subtle matte flip hinge line
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(Color(0xD9000000))
                .align(Alignment.Center)
        )
        if (badge.isNotBlank()) {
            Text(
                text = badge,
                fontSize = (size.value * 0.10f).coerceIn(10f, 15f).sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.accent,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding((size.value * 0.07f).dp),
                maxLines = 1
            )
        }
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
    palette: StandByPalette,
    modifier: Modifier = Modifier
) {
    val pulse = rememberInfiniteTransition(label = "colon")
    val colonAlpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(950), RepeatMode.Reverse),
        label = "colonAlpha"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        val digitSp = min(maxWidth.value * 0.25f, maxHeight.value * 0.52f).coerceIn(44f, 156f).sp

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = hour,
                    fontSize = digitSp,
                    fontWeight = FontWeight.ExtraLight,
                    color = palette.gradientTop,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = ":",
                    fontSize = digitSp,
                    fontWeight = FontWeight.ExtraLight,
                    color = palette.accent,
                    modifier = Modifier.alpha(colonAlpha).padding(horizontal = 2.dp),
                    maxLines = 1
                )
                Text(
                    text = minute,
                    fontSize = digitSp,
                    fontWeight = FontWeight.ExtraLight,
                    color = palette.gradientTop,
                    maxLines = 1,
                    softWrap = false
                )
                if (showSeconds) {
                    Text(
                        text = ":$second",
                        fontSize = (digitSp.value * 0.30f).coerceIn(16f, 44f).sp,
                        fontWeight = FontWeight.Light,
                        color = palette.secondaryText,
                        modifier = Modifier.padding(start = 4.dp, bottom = (digitSp.value * 0.14f).dp),
                        maxLines = 1
                    )
                }
                if (amPm.isNotEmpty()) {
                    Text(
                        text = amPm,
                        fontSize = (digitSp.value * 0.20f).coerceIn(14f, 26f).sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.secondaryText,
                        modifier = Modifier.padding(start = 6.dp, bottom = (digitSp.value * 0.16f).dp),
                        maxLines = 1
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = dateStr,
                fontSize = (digitSp.value * 0.15f).coerceIn(13f, 21f).sp,
                color = palette.secondaryText,
                letterSpacing = 1.sp,
                maxLines = 1
            )
        }
    }
}

/**
 * Clean Apple iOS-style vector battery & temperature pill (replaces raw yellow emoji).
 */
@Composable
fun IosBatteryCapsule(
    battery: BatteryState,
    chargeStopPercent: Int,
    isNightRed: Boolean,
    modifier: Modifier = Modifier
) {
    val pct = battery.levelPercent.coerceIn(0, 100)
    val fillColor = when {
        isNightRed -> Color(0xFFFF453A)
        battery.isCharging -> Color(0xFF30D158) // iOS System Green
        pct <= 20 -> Color(0xFFFF453A)          // iOS System Red
        else -> Color(0xFFE5E5EA)
    }
    val textColor = if (isNightRed) Color(0xCCFF453A) else Color(0xEBFFFFFF)
    val subTextColor = if (isNightRed) Color(0x99FF453A) else Color(0x99FFFFFF)

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0x8A14161C))
            .border(0.8.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(50))
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // Custom vector iOS battery icon with inner charge level + crisp charging bolt
        Canvas(modifier = Modifier.size(width = 25.dp, height = 13.dp)) {
            val bodyW = size.width - 3.dp.toPx()
            val bodyH = size.height
            val strokePx = 1.3.dp.toPx()
            val corner = 3.2.dp.toPx()

            // Outer shell
            drawRoundRect(
                color = textColor.copy(alpha = 0.55f),
                topLeft = Offset(0f, 0f),
                size = Size(bodyW, bodyH),
                cornerRadius = CornerRadius(corner, corner),
                style = Stroke(width = strokePx)
            )
            // Positive terminal cap
            drawRoundRect(
                color = textColor.copy(alpha = 0.55f),
                topLeft = Offset(bodyW + 1.2.dp.toPx(), bodyH * 0.28f),
                size = Size(1.8.dp.toPx(), bodyH * 0.44f),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )
            // Inner charge fill
            val inset = 2.2.dp.toPx()
            val maxFillW = (bodyW - inset * 2f).coerceAtLeast(0f)
            val fillW = maxFillW * (pct / 100f)
            if (fillW > 0.5f) {
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset(inset, inset),
                    size = Size(fillW, bodyH - inset * 2f),
                    cornerRadius = CornerRadius(1.6.dp.toPx(), 1.6.dp.toPx())
                )
            }
            // Minimalist crisp charging bolt inside battery when plugged in
            if (battery.isCharging) {
                val cx = bodyW * 0.5f
                val cy = bodyH * 0.5f
                val bolt = Path().apply {
                    moveTo(cx + 1.2.dp.toPx(), cy - 4.2.dp.toPx())
                    lineTo(cx - 2.4.dp.toPx(), cy + 0.5.dp.toPx())
                    lineTo(cx + 0.2.dp.toPx(), cy + 0.5.dp.toPx())
                    lineTo(cx - 1.2.dp.toPx(), cy + 4.2.dp.toPx())
                    lineTo(cx + 2.4.dp.toPx(), cy - 0.5.dp.toPx())
                    lineTo(cx - 0.2.dp.toPx(), cy - 0.5.dp.toPx())
                    close()
                }
                drawPath(path = bolt, color = Color(0xFF0A0A0C))
            }
        }

        Text(
            text = "$pct%",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (pct >= chargeStopPercent && battery.isCharging && !isNightRed) Color(0xFF30D158) else textColor,
            maxLines = 1
        )

        if (battery.temperatureCelsius > 0f) {
            Text(
                text = "${"%.0f".format(battery.temperatureCelsius)}°C",
                fontSize = 11.sp,
                fontWeight = FontWeight.Normal,
                color = subTextColor,
                maxLines = 1
            )
        }
    }
}
