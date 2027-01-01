package com.deskhub.app.ui.desk

import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deskhub.app.data.ClockTheme
import com.deskhub.app.data.FullClockStyle
import com.deskhub.app.data.SplitClockStyle
import com.deskhub.app.weather.WeatherState
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
fun SplitClockView(
    style: SplitClockStyle,
    theme: ClockTheme,
    isNightRedActive: Boolean,
    use24Hour: Boolean,
    showSeconds: Boolean,
    showNextAlarm: Boolean,
    modifier: Modifier = Modifier
) {
    val now = rememberCurrentDateTime()
    val nextAlarm = if (showNextAlarm) rememberNextSystemAlarmText() else null
    val palette = remember(theme, isNightRedActive) { paletteFor(theme, isNightRedActive) }

    val hourBubble = if (use24Hour) "%02d".format(now.hour) else {
        val h12 = now.hour % 12
        "%d".format(if (h12 == 0) 12 else h12)
    }
    val hour2Digit = "%02d".format(if (use24Hour) now.hour else (now.hour % 12).let { if (it == 0) 12 else it })
    val minStr = "%02d".format(now.minute)
    val secStr = "%02d".format(now.second)
    val amPm = if (use24Hour) "" else if (now.hour < 12) "AM" else "PM"
    val dateStr = remember(now.toLocalDate()) {
        now.format(DateTimeFormatter.ofPattern("M月d日  EEEE", Locale.TRADITIONAL_CHINESE))
    }

    when (style) {
        SplitClockStyle.FLOAT_BUBBLE -> FloatBubbleStandByClock(
            hour = hourBubble,
            minute = minStr,
            nextAlarm = nextAlarm,
            palette = palette,
            isNightRed = isNightRedActive,
            modifier = modifier
        )
        SplitClockStyle.SQUARE_ANALOG -> StandBySquareAnalogClock(
            now = now,
            isNightRed = isNightRedActive,
            modifier = modifier
        )
        SplitClockStyle.ROUND_ANALOG -> StandByRoundAnalogClock(
            now = now,
            isNightRed = isNightRedActive,
            modifier = modifier
        )
        SplitClockStyle.DIGITAL_TALL -> CompactDigitalTallClock(
            hour = hourBubble,
            minute = minStr,
            dateStr = dateStr,
            palette = palette,
            isNightRed = isNightRedActive,
            modifier = modifier
        )
        SplitClockStyle.FLIP -> StandByFlipClock(
            hour = hour2Digit,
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

@Composable
private fun CompactDigitalTallClock(
    hour: String,
    minute: String,
    dateStr: String,
    palette: StandByPalette,
    isNightRed: Boolean,
    modifier: Modifier = Modifier
) {
    val digitColor = if (isNightRed) Color(0xFFFF453A) else palette.bubbleLight
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Canvas(
            modifier = Modifier
                .weight(1f)
                .fillMaxSize()
        ) {
            drawStandByTallDigitalTime(
                timeText = "$hour:$minute",
                color = digitColor
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = dateStr,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = palette.secondaryText,
            maxLines = 1
        )
    }
}

@Composable
fun FullScreenStandByClock(
    style: FullClockStyle,
    theme: ClockTheme,
    isNightRedActive: Boolean,
    use24Hour: Boolean,
    showNextAlarm: Boolean,
    weather: WeatherState,
    photos: List<com.deskhub.app.photos.DeskPhoto> = emptyList(),
    slideshowIntervalSec: Int = 15,
    photoOverlayClock: Boolean = true,
    modifier: Modifier = Modifier
) {
    val now = rememberCurrentDateTime()
    val nextAlarm = if (showNextAlarm) rememberNextSystemAlarmText() else null
    val palette = remember(theme, isNightRedActive) { paletteFor(theme, isNightRedActive) }

    val hourStr = if (use24Hour) "%02d".format(now.hour) else {
        val h12 = now.hour % 12
        "%d".format(if (h12 == 0) 12 else h12)
    }
    val minStr = "%02d".format(now.minute)

    when (style) {
        FullClockStyle.ANALOG_WIDE -> AnalogWideStandByClock(
            now = now,
            isNightRed = isNightRedActive,
            modifier = modifier
        )
        FullClockStyle.DIGITAL_TALL -> DigitalTallStandByClock(
            now = now,
            hour = hourStr,
            minute = minStr,
            weather = weather,
            nextAlarm = nextAlarm,
            palette = palette,
            isNightRed = isNightRedActive,
            modifier = modifier
        )
        FullClockStyle.WORLD_MAP -> WorldMapStandByClock(
            hour = "%02d".format(now.hour),
            minute = minStr,
            city = weather.city,
            palette = palette,
            isNightRed = isNightRedActive,
            modifier = modifier
        )
        FullClockStyle.SOLAR -> SolarStandByClock(
            hour = hourStr,
            minute = minStr,
            theme = theme,
            isNightRed = isNightRedActive,
            modifier = modifier
        )
        FullClockStyle.FLOAT_BUBBLE -> FloatBubbleStandByClock(
            hour = hourStr,
            minute = minStr,
            nextAlarm = nextAlarm,
            palette = palette,
            isNightRed = isNightRedActive,
            modifier = modifier
        )
        FullClockStyle.PHOTO_FRAME -> PhotoFrameView(
            photos = photos,
            intervalSeconds = slideshowIntervalSec,
            showCornerClock = photoOverlayClock,
            use24Hour = use24Hour,
            modifier = modifier
        )
    }
}

/**
 * Image 6 #1: Apple StandBy Full-Width Analog Clock — ticks hugging the wide rectangular bezel,
 * bold 12/3/6/9, red date badge inside right dial ("31 週日"), pure white hands/numerals by default, orange second hand.
 */
@Composable
private fun AnalogWideStandByClock(
    now: LocalDateTime,
    isNightRed: Boolean,
    modifier: Modifier = Modifier
) {
    val dialColor = if (isNightRed) Color(0xFFFF453A) else Color.White
    val accentColor = if (isNightRed) Color(0xFFFF3B30) else Color(0xFFFF9500)
    val shortDay = remember(now.toLocalDate()) {
        now.format(DateTimeFormatter.ofPattern("d E", Locale.TRADITIONAL_CHINESE))
            .replace("星期", "週")
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(10.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f
            val halfW = w * 0.47f
            val halfH = h * 0.46f
            val minHalf = min(halfW, halfH)

            // 60 rectangular bezel ticks
            for (i in 0 until 60) {
                val angle = (i * 6.0 - 90.0) * PI / 180.0
                val cosA = cos(angle)
                val sinA = sin(angle)
                val dx = if (abs(cosA) > 1e-6) halfW / abs(cosA) else Double.MAX_VALUE
                val dy = if (abs(sinA) > 1e-6) halfH / abs(sinA) else Double.MAX_VALUE
                val edgeDist = min(dx, dy).toFloat()

                val isHour = i % 5 == 0
                val isCardinal = i % 15 == 0
                val len = when {
                    isCardinal -> minHalf * 0.14f
                    isHour -> minHalf * 0.24f
                    else -> minHalf * 0.08f
                }
                val inner = (edgeDist - len).coerceAtLeast(minHalf * 0.25f)
                val strokeW = if (isHour) 3.2.dp.toPx() else 1.4.dp.toPx()
                val col = if (isHour) dialColor else dialColor.copy(alpha = 0.30f)

                drawLine(
                    color = col,
                    start = Offset(cx + (inner * cosA).toFloat(), cy + (inner * sinA).toFloat()),
                    end = Offset(cx + (edgeDist * cosA).toFloat(), cy + (edgeDist * sinA).toFloat()),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
            }

            // 12, 3, 6, 9 numerals (SF Pro Rounded-inspired, pure white by default)
            val numPaint = makeStandByDialNumeralPaint(
                colorInt = dialColor.toArgb(),
                textSizePx = minHalf * 0.36f
            )
            val fm = numPaint.fontMetrics
            val ty = -(fm.ascent + fm.descent) / 2f

            // Date label (e.g. "31 週日") on right inside the dial
            val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color(0xFFFF453A).toArgb()
                textSize = minHalf * 0.16f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }

            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                nc.drawText("12", cx, cy - halfH * 0.68f + ty, numPaint)
                nc.drawText("6", cx, cy + halfH * 0.68f + ty, numPaint)
                nc.drawText("9", cx - halfW * 0.72f, cy + ty, numPaint)
                nc.drawText("3", cx + halfW * 0.72f, cy + ty, numPaint)
                nc.drawText(shortDay, cx + halfW * 0.42f, cy + ty * 0.6f, datePaint)
            }

            drawStandByHands(
                now = now,
                cx = cx,
                cy = cy,
                radius = minHalf * 1.05f,
                handColor = dialColor,
                accentColor = accentColor
            )
        }
    }
}

/**
 * Image 3 (y5j2pf.jpg) & Image 6 #2: Apple StandBy Tall Digital Clock — giant condensed bold
 * numerals on the left + crisp right column showing Weekday+Day, Live Temp, and Next Alarm.
 */
@Composable
private fun DigitalTallStandByClock(
    now: LocalDateTime,
    hour: String,
    minute: String,
    weather: WeatherState,
    nextAlarm: String?,
    palette: StandByPalette,
    isNightRed: Boolean,
    modifier: Modifier = Modifier
) {
    val weekText = remember(now.toLocalDate()) {
        now.format(DateTimeFormatter.ofPattern("E", Locale.TRADITIONAL_CHINESE)).replace("星期", "週")
    }
    val dayNum = now.dayOfMonth.toString()
    val digitColor = if (isNightRed) Color(0xFFFF453A) else palette.bubbleLight
    val whiteColor = if (isNightRed) Color(0xCCFF453A) else Color.White

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(horizontal = 22.dp, vertical = 14.dp)
    ) {
        val isWide = maxWidth > maxHeight * 1.1f
        val infoSp = (min(maxWidth.value, maxHeight.value) * 0.085f).coerceIn(16f, 28f).sp

        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Custom uniform-stroke Apple SF Compact Rounded tall digital numerals (matches "1:34" & "11:50")
            Canvas(
                modifier = Modifier
                    .weight(if (isWide) 0.72f else 0.66f)
                    .fillMaxHeight()
                    .padding(vertical = 8.dp)
            ) {
                drawStandByTallDigitalTime(
                    timeText = "$hour:$minute",
                    color = digitColor
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Right: Crisp stacked info column (週日 23 / 32°C / ⏰ 上午6:50)
            Column(
                modifier = Modifier
                    .weight(if (isWide) 0.28f else 0.34f)
                    .fillMaxHeight()
                    .padding(vertical = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = weekText,
                            fontSize = infoSp,
                            fontWeight = FontWeight.Bold,
                            color = digitColor,
                            maxLines = 1
                        )
                        Text(
                            text = dayNum,
                            fontSize = infoSp,
                            fontWeight = FontWeight.SemiBold,
                            color = whiteColor,
                            maxLines = 1
                        )
                    }
                    weather.currentTempC?.let { temp ->
                        Text(
                            text = "${temp}°C",
                            fontSize = infoSp,
                            fontWeight = FontWeight.Medium,
                            color = whiteColor,
                            maxLines = 1
                        )
                    }
                }

                if (!nextAlarm.isNullOrBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Alarm,
                            contentDescription = "鬧鐘",
                            tint = digitColor,
                            modifier = Modifier.size((infoSp.value * 0.95f).dp)
                        )
                        Text(
                            text = nextAlarm,
                            fontSize = (infoSp.value * 0.85f).sp,
                            fontWeight = FontWeight.Medium,
                            color = whiteColor,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Image 6 #3: Apple StandBy World Map Clock — dot-matrix continents, glowing golden city pins,
 * sweeping day/night curve, and bottom-left location + crisp time.
 */
@Composable
private fun WorldMapStandByClock(
    hour: String,
    minute: String,
    city: String,
    palette: StandByPalette,
    isNightRed: Boolean,
    modifier: Modifier = Modifier
) {
    val dotActive = if (isNightRed) Color(0xAAFF453A) else Color(0xD8E2E8F0)
    val dotDim = if (isNightRed) Color(0x33FF453A) else Color(0x3394A3B8)
    val pinColor = if (isNightRed) Color(0xFFFF453A) else Color(0xFFFF9F0A)
    val textColor = if (isNightRed) Color(0xFFFF453A) else Color.White

    // Stylized 28x13 world continent dot-matrix mask (1 = land)
    val mapMask = remember {
        listOf(
            "0011111100000011111111110000",
            "0111111110001111111111111100",
            "0111111100011111111111111110",
            "0011111000011111111111111000",
            "0001110000011111111111110000",
            "0000111000001111110111100000",
            "0000011110001111100011000000",
            "0000001111000111000001100000",
            "0000001110000111000000111000",
            "0000001100000010000000111100",
            "0000001000000000000000011100",
            "0000000000000000000000000100"
        )
    }

    // Golden city markers (normalized x, y on the dot-matrix canvas)
    val cityPins = remember {
        listOf(
            0.18f to 0.36f, // San Francisco
            0.27f to 0.33f, // New York
            0.47f to 0.28f, // London
            0.52f to 0.32f, // Paris / Rome
            0.79f to 0.44f, // Taipei
            0.84f to 0.36f, // Tokyo
            0.85f to 0.78f  // Sydney
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cols = mapMask[0].length
            val rows = mapMask.size
            val mapW = size.width * 0.94f
            val mapH = size.height * 0.86f
            val startX = (size.width - mapW) / 2f
            val startY = (size.height - mapH) / 2f
            val stepX = mapW / (cols - 1)
            val stepY = mapH / (rows - 1)
            val dotR = min(stepX, stepY) * 0.22f

            // Subtle day/night sine terminator wave
            val wavePath = Path()
            val segments = 40
            for (s in 0..segments) {
                val t = s / segments.toFloat()
                val wx = startX + t * mapW
                val wy = startY + mapH * (0.48f - 0.32f * sin(t * 2f * PI.toFloat() - 0.6f))
                if (s == 0) wavePath.moveTo(wx, wy) else wavePath.lineTo(wx, wy)
            }
            drawPath(
                path = wavePath,
                color = dotActive.copy(alpha = 0.28f),
                style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
            )

            // Draw continent dot matrix
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    if (mapMask[r][c] == '1') {
                        val x = startX + c * stepX
                        val y = startY + r * stepY
                        val isBrightHalf = c > cols * 0.42f
                        drawCircle(
                            color = if (isBrightHalf) dotActive else dotDim,
                            radius = dotR,
                            center = Offset(x, y)
                        )
                    }
                }
            }

            // Golden glowing city pins
            cityPins.forEach { (nx, ny) ->
                val px = startX + nx * mapW
                val py = startY + ny * mapH
                drawCircle(color = pinColor.copy(alpha = 0.30f), radius = dotR * 3.0f, center = Offset(px, py))
                drawCircle(color = pinColor, radius = dotR * 1.6f, center = Offset(px, py))
            }
        }

        // Bottom-left City + Time overlay (just like Image 6 #3: "↗ 三重區 / 11:50")
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 8.dp, bottom = 6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.NearMe,
                    contentDescription = null,
                    tint = pinColor,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = city,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = pinColor,
                    maxLines = 1
                )
            }
            Text(
                text = "$hour:$minute",
                fontSize = 42.sp,
                fontWeight = FontWeight.Bold,
                color = textColor,
                letterSpacing = (-1).sp,
                maxLines = 1
            )
        }
    }
}

/**
 * Image 6 #4: Apple StandBy Solar Clock — luminous multi-tone soft atmospheric gradient backdrop
 * with glowing clean typography.
 */
@Composable
private fun SolarStandByClock(
    hour: String,
    minute: String,
    theme: ClockTheme,
    isNightRed: Boolean,
    modifier: Modifier = Modifier
) {
    val effective = if (isNightRed) ClockTheme.NIGHT_RED else theme
    val (bgColors, digitColor) = when (effective) {
        ClockTheme.MINT_GREEN -> listOf(Color(0xFF7CA854), Color(0xFF5FA2A4), Color(0xFF8CB153)) to Color(0xFF8EFF8E)
        ClockTheme.OCEAN_BLUE -> listOf(Color(0xFF234D8C), Color(0xFF3E88C7), Color(0xFF1A3A6E)) to Color(0xFF9BE2FF)
        ClockTheme.WARM_AMBER -> listOf(Color(0xFFB34D22), Color(0xFFE08B3C), Color(0xFF8C3618)) to Color(0xFFFFE09E)
        ClockTheme.NEON_ROSE -> listOf(Color(0xFF6B2A8E), Color(0xFFC44D8D), Color(0xFF471C6E)) to Color(0xFFFFB5E8)
        ClockTheme.CLASSIC_WHITE -> listOf(Color(0xFF4A5568), Color(0xFF718096), Color(0xFF2D3748)) to Color(0xFFFFFFFF)
        ClockTheme.NIGHT_RED -> listOf(Color(0xFF2B0707), Color(0xFF4A0D0D), Color(0xFF1A0404)) to Color(0xFFFF453A)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = bgColors,
                    start = Offset(0f, 0f),
                    end = Offset(1200f, 800f)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        val digitSp = min(maxWidth.value * 0.23f, maxHeight.value * 0.44f).coerceIn(52f, 140f).sp
        Text(
            text = "$hour:$minute",
            fontSize = digitSp,
            fontWeight = FontWeight.SemiBold,
            color = digitColor,
            letterSpacing = (-2).sp,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Image 2 (pske02.jpg) & Image 6 #5: Apple StandBy Float / Bubble Clock — chunky rounded digits
 * with authentic translucent SCREEN overlap glow where adjacent digits intersect + glossy colon spheres.
 */
@Composable
private fun FloatBubbleStandByClock(
    hour: String,
    minute: String,
    nextAlarm: String?,
    palette: StandByPalette,
    isNightRed: Boolean,
    modifier: Modifier = Modifier
) {
    val m1 = minute.firstOrNull()?.toString().orEmpty()
    val m2 = minute.getOrNull(1)?.toString().orEmpty()
    val hChars = hour.toCharArray().map { it.toString() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val digitCount = hChars.size + 2
            val stretchY = 1.24f
            val fontSizePx = min(
                w / (digitCount * 0.56f),
                (h * 0.92f) / stretchY
            ).coerceIn(68f, h * 0.88f)
            val roundStrokePx = fontSizePx * 0.115f
            val baseTypeface = Typeface.create("sans-serif", Typeface.BOLD)

            fun makeOpaqueBubblePaint(colorInt: Int): Paint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = colorInt
                    textSize = fontSizePx
                    typeface = baseTypeface
                    textAlign = Paint.Align.CENTER
                    style = Paint.Style.FILL_AND_STROKE
                    strokeWidth = roundStrokePx
                    strokeJoin = Paint.Join.ROUND
                    strokeCap = Paint.Cap.ROUND
                }

            val pDark = makeOpaqueBubblePaint(palette.bubbleDark.toArgb())
            val pLight = makeOpaqueBubblePaint(palette.bubbleLight.toArgb())

            // Per-digit layer paints: flatten each FILL_AND_STROKE digit at 100% alpha first,
            // then composite cleanly onto the canvas so there is ZERO double-blended stroke halo!
            val darkLayerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                alpha = 224
            }
            val lightLayerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                alpha = 224
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            }

            val fm = pDark.fontMetrics
            val baselineY = h / 2f - (fm.ascent + fm.descent) / 2f
            val stepX = fontSizePx * 0.51f
            val totalSpan = stepX * (digitCount - 1)
            val startX = w / 2f - totalSpan / 2f

            data class BubbleDigit(
                val ch: String,
                val paint: Paint,
                val layerPaint: Paint,
                val tilt: Float,
                val yShift: Float
            )

            val digits = mutableListOf<BubbleDigit>()
            if (hChars.size == 1) {
                digits += BubbleDigit(hChars[0], pLight, darkLayerPaint, -3.5f, 0f)
                digits += BubbleDigit(m1, pDark, lightLayerPaint, 2.5f, fontSizePx * 0.015f)
                digits += BubbleDigit(m2, pLight, lightLayerPaint, -2.0f, 0f)
            } else {
                digits += BubbleDigit(hChars[0], pDark, darkLayerPaint, -3.5f, 0f)
                digits += BubbleDigit(hChars[1], pLight, lightLayerPaint, 2.0f, fontSizePx * 0.012f)
                digits += BubbleDigit(m1, pDark, darkLayerPaint, -2.0f, fontSizePx * 0.015f)
                digits += BubbleDigit(m2, pLight, lightLayerPaint, 2.5f, 0f)
            }

            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                val masterLayer = nc.saveLayer(0f, 0f, w, h, null)
                digits.forEachIndexed { idx, d ->
                    val cx = startX + idx * stepX
                    val cy = baselineY + d.yShift
                    val digitLayer = nc.saveLayer(0f, 0f, w, h, d.layerPaint)
                    nc.save()
                    nc.scale(1.0f, stretchY, cx, h / 2f)
                    nc.rotate(d.tilt, cx, h / 2f)
                    nc.drawText(d.ch, cx, cy, d.paint)
                    nc.restore()
                    nc.restoreToCount(digitLayer)
                }
                nc.restoreToCount(masterLayer)
            }

            // Soft translucent matte-glass colon dots (matching iPhone StandBy Float "15:06")
            val colonX = startX + (hChars.size - 0.50f) * stepX
            val sphereR = (fontSizePx * 0.130f).coerceIn(10f, 48f)
            val dotOffsetY = fontSizePx * 0.24f
            val sphereColors = if (isNightRed) {
                listOf(Color(0xCCFF8A80), Color(0xB8C62828))
            } else {
                listOf(Color(0xD8D4DCE3), Color(0xC2AEB8C2))
            }
            listOf(h / 2f - dotOffsetY, h / 2f + dotOffsetY).forEach { dotY ->
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = sphereColors,
                        center = Offset(colonX - sphereR * 0.22f, dotY - sphereR * 0.22f),
                        radius = sphereR * 1.45f
                    ),
                    radius = sphereR,
                    center = Offset(colonX, dotY)
                )
            }
        }

        if (!nextAlarm.isNullOrBlank()) {
            NextAlarmBadge(
                alarmText = nextAlarm,
                isNightRed = isNightRed,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 22.dp, bottom = 10.dp)
            )
        }
    }
}

/**
 * Heavy bold condensed uniform-stroke vector numerals (0-9 & ':') matching Apple StandBy's
 * SF Compact Heavy Digital clock ("1:34") — thick slab strokes, tight spacing, crisp flat-rounded
 * terminals, and large solid circular colon dots.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStandByTallDigitalTime(
    timeText: String,
    color: Color
) {
    val chars = timeText.toCharArray()
    if (chars.isEmpty()) return

    fun charUnit(ch: Char): Float = when (ch) {
        ':' -> 0.44f
        '1' -> 0.64f
        else -> 1.0f
    }

    val gapUnit = 0.15f
    val totalUnits = chars.sumOf { charUnit(it).toDouble() }.toFloat() + gapUnit * (chars.size - 1)

    // Heavy condensed aspect ratio matching Apple StandBy "1:34" (~2.32 height:width)
    val maxH = size.height * 0.90f
    val maxW = size.width * 0.96f
    val unitWFromWidth = maxW / totalUnits
    val unitWFromHeight = maxH / 2.32f
    val unitW = min(unitWFromWidth, unitWFromHeight)
    val glyphH = (unitW * 2.32f).coerceAtMost(maxH)
    val strokeW = (unitW * 0.30f).coerceIn(6f, 46f)

    val totalW = totalUnits * unitW
    var cursorX = (size.width - totalW) / 2f
    val topY = (size.height - glyphH) / 2f

    val strokeStyle = Stroke(
        width = strokeW,
        cap = StrokeCap.Butt,
        join = androidx.compose.ui.graphics.StrokeJoin.Round
    )

    chars.forEach { ch ->
        val cw = charUnit(ch) * unitW
        if (ch == ':') {
            val cx = cursorX + cw / 2f
            val dotR = strokeW * 0.64f
            drawCircle(color = color, radius = dotR, center = Offset(cx, topY + glyphH * 0.35f))
            drawCircle(color = color, radius = dotR, center = Offset(cx, topY + glyphH * 0.65f))
        } else {
            drawStandByGlyph(
                ch = ch,
                left = cursorX + strokeW * 0.5f,
                top = topY + strokeW * 0.5f,
                w = (cw - strokeW).coerceAtLeast(4f),
                h = (glyphH - strokeW).coerceAtLeast(8f),
                color = color,
                stroke = strokeStyle
            )
        }
        cursorX += cw + gapUnit * unitW
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStandByGlyph(
    ch: Char,
    left: Float,
    top: Float,
    w: Float,
    h: Float,
    color: Color,
    stroke: Stroke
) {
    val right = left + w
    val bottom = top + h
    val midX = left + w * 0.5f
    val midY = top + h * 0.48f
    val r = w * 0.48f

    when (ch) {
        '0' -> {
            drawRoundRect(
                color = color,
                topLeft = Offset(left, top),
                size = androidx.compose.ui.geometry.Size(w, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
                style = stroke
            )
        }
        '1' -> {
            // Bold angled top-left beak + thick vertical pillar (exact match to "1:34")
            val stemX = left + w * 0.64f
            val p = Path().apply {
                moveTo(left + w * 0.04f, top + h * 0.16f)
                lineTo(stemX, top)
                lineTo(stemX, bottom + stroke.width * 0.45f)
            }
            drawPath(p, color = color, style = stroke)
        }
        '2' -> {
            val p = Path().apply {
                moveTo(left, top + r * 0.85f)
                cubicTo(left, top - r * 0.12f, right, top - r * 0.12f, right, top + r * 0.88f)
                cubicTo(right, top + h * 0.42f, left + w * 0.18f, top + h * 0.68f, left, bottom)
                lineTo(right + stroke.width * 0.35f, bottom)
            }
            drawPath(p, color = color, style = stroke)
        }
        '3' -> {
            // Heavy condensed "3" with tight inner bowls (matching "1:34")
            val p = Path().apply {
                moveTo(left + w * 0.04f, top + r * 0.82f)
                cubicTo(left + w * 0.04f, top - r * 0.12f, right, top - r * 0.12f, right, top + r * 0.86f)
                cubicTo(right, midY - h * 0.03f, midX + w * 0.05f, midY, left + w * 0.30f, midY)
                cubicTo(midX + w * 0.12f, midY, right, midY + h * 0.03f, right, bottom - r * 0.88f)
                cubicTo(right, bottom + r * 0.14f, left, bottom + r * 0.14f, left, bottom - r * 0.84f)
            }
            drawPath(p, color = color, style = stroke)
        }
        '4' -> {
            // Heavy bold "4" with thick diagonal, crossbar extending slightly right, and tall stem (matching "1:34")
            val stemX = right - w * 0.14f
            val barY = top + h * 0.69f
            val p = Path().apply {
                moveTo(stemX, bottom + stroke.width * 0.45f)
                lineTo(stemX, top)
                lineTo(left, barY)
                lineTo(right + stroke.width * 0.30f, barY)
            }
            drawPath(p, color = color, style = stroke)
        }
        '5' -> {
            val waistY = top + h * 0.44f
            val p = Path().apply {
                moveTo(right + stroke.width * 0.20f, top)
                lineTo(left + w * 0.06f, top)
                lineTo(left + w * 0.02f, waistY)
                cubicTo(left + w * 0.24f, waistY - h * 0.06f, right, waistY - h * 0.02f, right, waistY + r * 0.95f)
                lineTo(right, bottom - r * 0.86f)
                cubicTo(right, bottom + r * 0.14f, left, bottom + r * 0.14f, left, bottom - r * 0.80f)
            }
            drawPath(p, color = color, style = stroke)
        }
        '6' -> {
            val loopTop = top + h * 0.44f
            val p = Path().apply {
                moveTo(right - w * 0.04f, top + r * 0.68f)
                cubicTo(right - w * 0.08f, top - r * 0.14f, left, top - r * 0.12f, left, top + r * 0.95f)
                lineTo(left, bottom - r * 0.86f)
                cubicTo(left, bottom + r * 0.14f, right, bottom + r * 0.14f, right, bottom - r * 0.86f)
                lineTo(right, loopTop + r * 0.82f)
                cubicTo(right, loopTop - r * 0.12f, left, loopTop - r * 0.12f, left, loopTop + r * 0.82f)
            }
            drawPath(p, color = color, style = stroke)
        }
        '7' -> {
            val p = Path().apply {
                moveTo(left - stroke.width * 0.20f, top)
                lineTo(right, top)
                cubicTo(right - w * 0.14f, top + h * 0.34f, left + w * 0.34f, top + h * 0.68f, left + w * 0.24f, bottom + stroke.width * 0.45f)
            }
            drawPath(p, color = color, style = stroke)
        }
        '8' -> {
            val p = Path().apply {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        left = left + w * 0.04f,
                        top = top,
                        right = right - w * 0.04f,
                        bottom = midY,
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(r * 0.95f, r * 0.95f)
                    )
                )
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        left = left,
                        top = midY,
                        right = right,
                        bottom = bottom,
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r)
                    )
                )
            }
            drawPath(p, color = color, style = stroke)
        }
        '9' -> {
            val loopBottom = top + h * 0.56f
            val p = Path().apply {
                moveTo(left + w * 0.04f, bottom - r * 0.68f)
                cubicTo(left + w * 0.08f, bottom + r * 0.14f, right, bottom + r * 0.12f, right, bottom - r * 0.95f)
                lineTo(right, top + r * 0.86f)
                cubicTo(right, top - r * 0.14f, left, top - r * 0.14f, left, top + r * 0.86f)
                lineTo(left, loopBottom - r * 0.82f)
                cubicTo(left, loopBottom + r * 0.12f, right, loopBottom + r * 0.12f, right, loopBottom - r * 0.82f)
            }
            drawPath(p, color = color, style = stroke)
        }
    }
}

