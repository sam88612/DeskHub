package com.deskhub.app.ui.desk

import android.app.AlarmManager
import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deskhub.app.battery.BatteryState
import com.deskhub.app.data.ClockTheme
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

internal data class StandByPalette(
    val gradientTop: Color,
    val gradientBottom: Color,
    val bubbleLight: Color,
    val bubbleDark: Color,
    val accent: Color,
    val secondaryText: Color,
    val cardTop: Color,
    val cardBottom: Color
)

internal fun themeSwatchPair(theme: ClockTheme): Pair<Color, Color?> = when (theme) {
    ClockTheme.OCEAN_BLUE -> Color(0xFF5FA8FA) to null
    ClockTheme.MINT_GREEN -> Color(0xFF6FE38B) to null
    ClockTheme.WARM_AMBER -> Color(0xFFFF9F43) to null
    ClockTheme.CORAL_PINK -> Color(0xFFFF7A6E) to null
    ClockTheme.SUN_YELLOW -> Color(0xFFFFDC55) to null
    ClockTheme.SKY_CYAN -> Color(0xFF39D5E6) to null
    ClockTheme.NEON_ROSE -> Color(0xFFE066C8) to null
    ClockTheme.DUO_BLUE_GREEN -> Color(0xFF4DA6FF) to Color(0xFF6EE787)
    ClockTheme.DUO_BLUE_ORANGE -> Color(0xFF1E78D8) to Color(0xFFFF9F43)
    ClockTheme.DUO_PURPLE_PINK -> Color(0xFF8B73FF) to Color(0xFFF266B9)
    ClockTheme.DUO_CORAL_YELLOW -> Color(0xFFFF7B6B) to Color(0xFFFFDB52)
    ClockTheme.DUO_PINK_CYAN -> Color(0xFFFF6B9D) to Color(0xFF38E4EC)
    ClockTheme.CLASSIC_WHITE -> Color(0xFFF4F6FA) to null
    ClockTheme.NIGHT_RED -> Color(0xFFFF453A) to null
}

internal fun paletteFor(theme: ClockTheme, forceNightRed: Boolean): StandByPalette {
    val effective = if (forceNightRed) ClockTheme.NIGHT_RED else theme
    return when (effective) {
        ClockTheme.OCEAN_BLUE -> StandByPalette(
            gradientTop = Color(0xFFFFFFFF),
            gradientBottom = Color(0xFF8EC5FC),
            bubbleLight = Color(0xFF6CA8FA),
            bubbleDark = Color(0xFF2152AD),
            accent = Color(0xFFFF9500),
            secondaryText = Color(0xCCAEE4FF),
            cardTop = Color(0xFF131D29),
            cardBottom = Color(0xFF0C121A)
        )
        ClockTheme.MINT_GREEN -> StandByPalette(
            gradientTop = Color(0xFFFFFFFF),
            gradientBottom = Color(0xFFA7F3D0),
            bubbleLight = Color(0xFF7BE89A),
            bubbleDark = Color(0xFF2D7A52),
            accent = Color(0xFFFF9500),
            secondaryText = Color(0xCCB9F6CA),
            cardTop = Color(0xFF122119),
            cardBottom = Color(0xFF0B1510)
        )
        ClockTheme.WARM_AMBER -> StandByPalette(
            gradientTop = Color(0xFFFFF0D4),
            gradientBottom = Color(0xFFFF9F45),
            bubbleLight = Color(0xFFFFAE52),
            bubbleDark = Color(0xFFB8541A),
            accent = Color(0xFFFF9F0A),
            secondaryText = Color(0xCCFFD29D),
            cardTop = Color(0xFF211A14),
            cardBottom = Color(0xFF14100C)
        )
        ClockTheme.CORAL_PINK -> StandByPalette(
            gradientTop = Color(0xFFFFE4E0),
            gradientBottom = Color(0xFFFF7A6E),
            bubbleLight = Color(0xFFFF8378),
            bubbleDark = Color(0xFFB53B3B),
            accent = Color(0xFFFF5E4D),
            secondaryText = Color(0xCCFFC1BA),
            cardTop = Color(0xFF241414),
            cardBottom = Color(0xFF160B0B)
        )
        ClockTheme.SUN_YELLOW -> StandByPalette(
            gradientTop = Color(0xFFFFFBE0),
            gradientBottom = Color(0xFFFFD84D),
            bubbleLight = Color(0xFFFFDE59),
            bubbleDark = Color(0xFFB88914),
            accent = Color(0xFFFFCC00),
            secondaryText = Color(0xCCFFF0A6),
            cardTop = Color(0xFF221E10),
            cardBottom = Color(0xFF141108)
        )
        ClockTheme.SKY_CYAN -> StandByPalette(
            gradientTop = Color(0xFFE0FCFF),
            gradientBottom = Color(0xFF39D5E6),
            bubbleLight = Color(0xFF42DCF0),
            bubbleDark = Color(0xFF14778A),
            accent = Color(0xFF38E4EC),
            secondaryText = Color(0xCCB2F5FC),
            cardTop = Color(0xFF102226),
            cardBottom = Color(0xFF091417)
        )
        ClockTheme.NEON_ROSE -> StandByPalette(
            gradientTop = Color(0xFFFFD6EC),
            gradientBottom = Color(0xFFBF5AF2),
            bubbleLight = Color(0xFFFF7EB6),
            bubbleDark = Color(0xFF7D2EC7),
            accent = Color(0xFFFF375F),
            secondaryText = Color(0xCCECB8FF),
            cardTop = Color(0xFF211528),
            cardBottom = Color(0xFF140D19)
        )
        ClockTheme.DUO_BLUE_GREEN -> StandByPalette(
            gradientTop = Color(0xFF7CF0A0),
            gradientBottom = Color(0xFF4DA6FF),
            bubbleLight = Color(0xFF6FE892),
            bubbleDark = Color(0xFF3B8EF5),
            accent = Color(0xFF6FE892),
            secondaryText = Color(0xCCB3E5FC),
            cardTop = Color(0xFF10222B),
            cardBottom = Color(0xFF09141A)
        )
        ClockTheme.DUO_BLUE_ORANGE -> StandByPalette(
            gradientTop = Color(0xFFFFB76B),
            gradientBottom = Color(0xFF247CE0),
            bubbleLight = Color(0xFFFF9E44),
            bubbleDark = Color(0xFF1C6DD0),
            accent = Color(0xFFFF9E44),
            secondaryText = Color(0xCCFFD2A1),
            cardTop = Color(0xFF131D2B),
            cardBottom = Color(0xFF0B111A)
        )
        ClockTheme.DUO_PURPLE_PINK -> StandByPalette(
            gradientTop = Color(0xFFFF88CA),
            gradientBottom = Color(0xFF8B73FF),
            bubbleLight = Color(0xFFF268BA),
            bubbleDark = Color(0xFF866CFF),
            accent = Color(0xFFF268BA),
            secondaryText = Color(0xCCE8C2FF),
            cardTop = Color(0xFF1E1429),
            cardBottom = Color(0xFF120B1A)
        )
        ClockTheme.DUO_CORAL_YELLOW -> StandByPalette(
            gradientTop = Color(0xFFFFE066),
            gradientBottom = Color(0xFFFF7A6B),
            bubbleLight = Color(0xFFFFD84D),
            bubbleDark = Color(0xFFFF7061),
            accent = Color(0xFFFFD84D),
            secondaryText = Color(0xCCFFE5A3),
            cardTop = Color(0xFF241812),
            cardBottom = Color(0xFF160E0A)
        )
        ClockTheme.DUO_PINK_CYAN -> StandByPalette(
            gradientTop = Color(0xFF5EEEF7),
            gradientBottom = Color(0xFFFF6B9D),
            bubbleLight = Color(0xFF3EE5EE),
            bubbleDark = Color(0xFFF55C96),
            accent = Color(0xFF3EE5EE),
            secondaryText = Color(0xCCFFC2DC),
            cardTop = Color(0xFF1D1524),
            cardBottom = Color(0xFF110C17)
        )
        ClockTheme.CLASSIC_WHITE -> StandByPalette(
            gradientTop = Color(0xFFFFFFFF),
            gradientBottom = Color(0xFFD6DCE6),
            bubbleLight = Color(0xFFEFF3FA),
            bubbleDark = Color(0xFF7E8C9F),
            accent = Color(0xFFFF9500),
            secondaryText = Color(0xB3FFFFFF),
            cardTop = Color(0xFF1C1C1E),
            cardBottom = Color(0xFF121214)
        )
        ClockTheme.NIGHT_RED -> StandByPalette(
            gradientTop = Color(0xFFFF453A),
            gradientBottom = Color(0xFFB71C1C),
            bubbleLight = Color(0xFFE53935),
            bubbleDark = Color(0xFF7F1212),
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
fun rememberNextSystemAlarmText(): String? {
    val context = LocalContext.current
    var alarmText by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            alarmText = queryNextAlarm(context)
            delay(30_000L)
        }
    }
    return alarmText
}

private fun queryNextAlarm(context: Context): String? {
    return runCatching {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val info = am.nextAlarmClock ?: return null
        val dt = Instant.ofEpochMilli(info.triggerTime)
            .atZone(ZoneId.systemDefault())
            .toLocalDateTime()
        val period = if (dt.hour < 12) "上午" else "下午"
        val h12 = dt.hour % 12
        val hourDisplay = if (h12 == 0) 12 else h12
        "$period$hourDisplay:%02d".format(dt.minute)
    }.getOrNull()
}

@Composable
fun StandBySquareAnalogSlotClock(
    theme: ClockTheme,
    isNightRed: Boolean,
    modifier: Modifier = Modifier
) {
    val now = rememberCurrentDateTime()
    StandBySquareAnalogClock(now = now, isNightRed = isNightRed, modifier = modifier)
}

@Composable
fun StandByRoundAnalogSlotClock(
    theme: ClockTheme,
    isNightRed: Boolean,
    modifier: Modifier = Modifier
) {
    val now = rememberCurrentDateTime()
    StandByRoundAnalogClock(now = now, isNightRed = isNightRed, modifier = modifier)
}

/**
 * Image 1, 3, 4 style: Apple StandBy Square Analog Clock — 60 ticks hugging a square frame,
 * crisp bold 12 / 3 / 6 / 9 numerals, thick rounded white hands, and vivid Apple Orange second hand.
 * Always pure white by default (independent of external theme color), turning red only in Night Red mode.
 */
@Composable
internal fun StandBySquareAnalogClock(
    now: LocalDateTime,
    isNightRed: Boolean,
    modifier: Modifier = Modifier
) {
    val dialColor = if (isNightRed) Color(0xFFFF453A) else Color.White
    val accentColor = if (isNightRed) Color(0xFFFF3B30) else Color(0xFFFF9500)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(14.dp),
        contentAlignment = Alignment.Center
    ) {
        val dialSize = (min(maxWidth.value, maxHeight.value) * 0.92f).coerceIn(96f, 360f).dp

        Canvas(modifier = Modifier.size(dialSize)) {
            val half = size.minDimension / 2f
            val cx = size.width / 2f
            val cy = size.height / 2f
            val outerHalf = half * 0.95f

            for (i in 0 until 60) {
                val angle = (i * 6.0 - 90.0) * PI / 180.0
                val cosA = cos(angle)
                val sinA = sin(angle)
                val maxDistX = if (abs(cosA) > 1e-6) outerHalf / abs(cosA) else Double.MAX_VALUE
                val maxDistY = if (abs(sinA) > 1e-6) outerHalf / abs(sinA) else Double.MAX_VALUE
                val edgeDist = min(maxDistX, maxDistY).toFloat()

                val isHour = i % 5 == 0
                val isCardinal = i % 15 == 0
                val tickLen = when {
                    isCardinal -> half * 0.14f
                    isHour -> half * 0.19f
                    else -> half * 0.085f
                }
                val innerDist = (edgeDist - tickLen).coerceAtLeast(half * 0.2f)
                val strokeW = if (isHour) (half * 0.022f).coerceIn(1.8f, 5.5f) else (half * 0.013f).coerceIn(1.0f, 3.2f)
                val tickColor = if (isHour) dialColor else dialColor.copy(alpha = 0.34f)

                drawLine(
                    color = tickColor,
                    start = Offset(cx + (innerDist * cosA).toFloat(), cy + (innerDist * sinA).toFloat()),
                    end = Offset(cx + (edgeDist * cosA).toFloat(), cy + (edgeDist * sinA).toFloat()),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
            }

            val numPaint = makeStandByDialNumeralPaint(
                colorInt = dialColor.toArgb(),
                textSizePx = half * 0.33f
            )
            val fm = numPaint.fontMetrics
            val textOffsetY = -(fm.ascent + fm.descent) / 2f
            val numDist = half * 0.60f

            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawText("12", cx, cy - numDist + textOffsetY, numPaint)
                canvas.nativeCanvas.drawText("3", cx + numDist, cy + textOffsetY, numPaint)
                canvas.nativeCanvas.drawText("6", cx, cy + numDist + textOffsetY, numPaint)
                canvas.nativeCanvas.drawText("9", cx - numDist, cy + textOffsetY, numPaint)
            }

            drawStandByHands(
                now = now,
                cx = cx,
                cy = cy,
                radius = half,
                handColor = dialColor,
                accentColor = accentColor
            )
        }
    }
}

@Composable
internal fun StandByRoundAnalogClock(
    now: LocalDateTime,
    isNightRed: Boolean,
    modifier: Modifier = Modifier
) {
    val dialColor = if (isNightRed) Color(0xFFFF453A) else Color.White
    val accentColor = if (isNightRed) Color(0xFFFF3B30) else Color(0xFFFF9500)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(14.dp),
        contentAlignment = Alignment.Center
    ) {
        val dialSize = (min(maxWidth.value, maxHeight.value) * 0.92f).coerceIn(96f, 360f).dp

        Canvas(modifier = Modifier.size(dialSize)) {
            val radius = size.minDimension / 2f
            val cx = size.width / 2f
            val cy = size.height / 2f

            for (i in 0 until 60) {
                val angle = (i * 6.0 - 90.0) * PI / 180.0
                val isHour = i % 5 == 0
                val outerR = radius * 0.96f
                val innerR = if (isHour) radius * 0.87f else radius * 0.90f
                val strokeW = if (isHour) (radius * 0.024f).coerceIn(1.8f, 5.5f) else (radius * 0.013f).coerceIn(1.0f, 3f)
                val color = if (isHour) dialColor else dialColor.copy(alpha = 0.36f)
                drawLine(
                    color = color,
                    start = Offset(cx + (innerR * cos(angle)).toFloat(), cy + (innerR * sin(angle)).toFloat()),
                    end = Offset(cx + (outerR * cos(angle)).toFloat(), cy + (outerR * sin(angle)).toFloat()),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
            }

            val numPaint = makeStandByDialNumeralPaint(
                colorInt = dialColor.toArgb(),
                textSizePx = radius * 0.24f
            )
            val fm = numPaint.fontMetrics
            val textOffsetY = -(fm.ascent + fm.descent) / 2f
            val numRadius = radius * 0.71f

            drawIntoCanvas { canvas ->
                for (h in 1..12) {
                    val angle = (h * 30.0 - 90.0) * PI / 180.0
                    val x = cx + (numRadius * cos(angle)).toFloat()
                    val y = cy + (numRadius * sin(angle)).toFloat() + textOffsetY
                    canvas.nativeCanvas.drawText(h.toString(), x, y, numPaint)
                }
            }

            drawStandByHands(
                now = now,
                cx = cx,
                cy = cy,
                radius = radius,
                handColor = dialColor,
                accentColor = accentColor
            )
        }
    }
}

/**
 * Apple SF Pro Rounded-inspired dial numeral paint: medium weight + soft round-capped stroke
 * to smooth out corners and terminals on analog clock dials.
 */
internal fun makeStandByDialNumeralPaint(
    colorInt: Int,
    textSizePx: Float
): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = colorInt
    textSize = textSizePx
    textAlign = Paint.Align.CENTER
    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    style = Paint.Style.FILL_AND_STROKE
    strokeWidth = textSizePx * 0.048f
    strokeJoin = Paint.Join.ROUND
    strokeCap = Paint.Cap.ROUND
    letterSpacing = -0.04f
}

/**
 * Authentic Apple Watch / StandBy analog hands: thin short stem near the center hub
 * stepping into a thick rounded pill/capsule blade for both hour and minute hands,
 * plus a crisp thin orange second hand with hollow center hub.
 */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStandByHands(
    now: LocalDateTime,
    cx: Float,
    cy: Float,
    radius: Float,
    handColor: Color,
    accentColor: Color
) {
    val center = Offset(cx, cy)
    val hourFloat = (now.hour % 12) + now.minute / 60f
    val minuteFloat = now.minute + now.second / 60f
    val secondFloat = now.second.toFloat()

    // Helper to draw an Apple StandBy stepped stem + capsule paddle hand
    fun drawPaddleHand(angleRad: Double, bladeStartRatio: Float, bladeEndRatio: Float, bladeWidth: Float) {
        val cosA = cos(angleRad).toFloat()
        val sinA = sin(angleRad).toFloat()
        val stemEndR = radius * (bladeStartRatio + 0.02f)
        val bladeStartR = radius * bladeStartRatio
        val bladeEndR = radius * bladeEndRatio

        // Thin stem from hub to blade
        drawLine(
            color = handColor,
            start = center,
            end = Offset(cx + stemEndR * cosA, cy + stemEndR * sinA),
            strokeWidth = (radius * 0.024f).coerceIn(2f, 4.8f),
            cap = StrokeCap.Round
        )
        // Thick rounded capsule blade
        drawLine(
            color = handColor,
            start = Offset(cx + bladeStartR * cosA, cy + bladeStartR * sinA),
            end = Offset(cx + bladeEndR * cosA, cy + bladeEndR * sinA),
            strokeWidth = bladeWidth,
            cap = StrokeCap.Round
        )
    }

    // Hour hand (short wide capsule paddle)
    val hourAngle = (hourFloat * 30.0 - 90.0) * PI / 180.0
    drawPaddleHand(
        angleRad = hourAngle,
        bladeStartRatio = 0.16f,
        bladeEndRatio = 0.50f,
        bladeWidth = (radius * 0.072f).coerceIn(4.5f, 13.5f)
    )

    // Minute hand (long sleek capsule paddle)
    val minAngle = (minuteFloat * 6.0 - 90.0) * PI / 180.0
    drawPaddleHand(
        angleRad = minAngle,
        bladeStartRatio = 0.16f,
        bladeEndRatio = 0.80f,
        bladeWidth = (radius * 0.058f).coerceIn(3.8f, 11.5f)
    )

    // Second hand (crisp thin Apple Orange needle with counterweight tail)
    val secAngle = (secondFloat * 6.0 - 90.0) * PI / 180.0
    val tailAngle = secAngle + PI
    drawLine(
        color = accentColor,
        start = Offset(
            cx + (radius * 0.16f * cos(tailAngle)).toFloat(),
            cy + (radius * 0.16f * sin(tailAngle)).toFloat()
        ),
        end = Offset(
            cx + (radius * 0.88f * cos(secAngle)).toFloat(),
            cy + (radius * 0.88f * sin(secAngle)).toFloat()
        ),
        strokeWidth = (radius * 0.017f).coerceIn(1.5f, 3.4f),
        cap = StrokeCap.Round
    )

    // Hollow Apple center hub: white outer ring -> orange inner ring -> black pinhole
    drawCircle(color = handColor, radius = (radius * 0.056f).coerceIn(4f, 10.5f), center = center)
    drawCircle(color = accentColor, radius = (radius * 0.038f).coerceIn(3f, 7f), center = center)
    drawCircle(color = Color.Black, radius = (radius * 0.017f).coerceIn(1.5f, 3.4f), center = center)
}

@Composable
private fun StandByFloatClock(
    hour: String,
    minute: String,
    second: String,
    amPm: String,
    showSeconds: Boolean,
    dateStr: String,
    nextAlarm: String?,
    palette: StandByPalette,
    isNightRed: Boolean,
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

            if (!nextAlarm.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                NextAlarmBadge(alarmText = nextAlarm, isNightRed = isNightRed)
            }
        }
    }
}

@Composable
internal fun StandByFlipClock(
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
 * Image 1 bottom-right Next System Alarm Badge ("⏰ 上午6:50").
 */
@Composable
fun NextAlarmBadge(
    alarmText: String,
    isNightRed: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Alarm,
            contentDescription = "下一個鬧鐘",
            tint = if (isNightRed) Color(0xFFFF453A) else Color(0xFFFF5E3A),
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = alarmText,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (isNightRed) Color(0xCCFF453A) else Color(0xE6FFFFFF),
            maxLines = 1
        )
    }
}

/**
 * Image 1 top-right Apple StandBy Circular Green Charging Ring with center lightning bolt.
 */
@Composable
fun StandByBatteryRing(
    battery: BatteryState,
    isNightRed: Boolean,
    modifier: Modifier = Modifier
) {
    val pct = battery.levelPercent.coerceIn(0, 100)
    val ringColor = when {
        isNightRed -> Color(0xFFFF453A)
        battery.isCharging -> Color(0xFF4CD964) // Apple StandBy Vibrant Green
        pct <= 20 -> Color(0xFFFF453A)
        else -> Color(0xFFE5E5EA)
    }

    Box(
        modifier = modifier.size(40.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 4.2.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)

            // Subtle dark track circle
            drawArc(
                color = ringColor.copy(alpha = 0.22f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            // Active percentage progress arc
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = 360f * (pct / 100f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            // Center crisp green lightning bolt when charging
            if (battery.isCharging) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val bolt = Path().apply {
                    moveTo(cx + 1.5.dp.toPx(), cy - 6.8.dp.toPx())
                    lineTo(cx - 4.2.dp.toPx(), cy + 0.8.dp.toPx())
                    lineTo(cx + 0.2.dp.toPx(), cy + 0.8.dp.toPx())
                    lineTo(cx - 1.5.dp.toPx(), cy + 6.8.dp.toPx())
                    lineTo(cx + 4.2.dp.toPx(), cy - 0.8.dp.toPx())
                    lineTo(cx - 0.2.dp.toPx(), cy - 0.8.dp.toPx())
                    close()
                }
                drawPath(path = bolt, color = ringColor)
            }
        }
        if (!battery.isCharging) {
            Text(
                text = "$pct",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = ringColor,
                maxLines = 1
            )
        }
    }
}

/**
 * Compact Apple iOS-style vector battery & temperature pill (optional alternative to circular ring).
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
        battery.isCharging -> Color(0xFF30D158)
        pct <= 20 -> Color(0xFFFF453A)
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
        Canvas(modifier = Modifier.size(width = 25.dp, height = 13.dp)) {
            val bodyW = size.width - 3.dp.toPx()
            val bodyH = size.height
            val strokePx = 1.3.dp.toPx()
            val corner = 3.2.dp.toPx()

            drawRoundRect(
                color = textColor.copy(alpha = 0.55f),
                topLeft = Offset(0f, 0f),
                size = Size(bodyW, bodyH),
                cornerRadius = CornerRadius(corner, corner),
                style = Stroke(width = strokePx)
            )
            drawRoundRect(
                color = textColor.copy(alpha = 0.55f),
                topLeft = Offset(bodyW + 1.2.dp.toPx(), bodyH * 0.28f),
                size = Size(1.8.dp.toPx(), bodyH * 0.44f),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )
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
