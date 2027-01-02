package com.deskhub.app.ui.desk

import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.deskhub.app.R
import com.deskhub.app.data.ClockTheme
import com.deskhub.app.data.FullClockStyle
import com.deskhub.app.data.SplitClockStyle
import com.deskhub.app.weather.WeatherState
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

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

    val hourNoZero = if (use24Hour) "%d".format(now.hour) else {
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
            hour = hourNoZero,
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
            hour = hourNoZero,
            minute = minStr,
            palette = palette,
            isNightRed = isNightRedActive,
            modifier = modifier
        )
        SplitClockStyle.PIXEL_RETRO -> PixelRetroStandByClock(
            now = now,
            use24Hour = use24Hour,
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
private fun rememberBarlowCondensedTypeface(): Typeface {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            ResourcesCompat.getFont(context, R.font.barlow_condensed_bold)
        }.getOrNull() ?: Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }
}

@Composable
private fun CompactDigitalTallClock(
    hour: String,
    minute: String,
    palette: StandByPalette,
    isNightRed: Boolean,
    modifier: Modifier = Modifier
) {
    val digitColor = if (isNightRed) Color(0xFFFF453A) else palette.bubbleLight
    val barlowTypeface = rememberBarlowCondensedTypeface()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawBarlowCondensedTime(
                timeText = "$hour:$minute",
                color = digitColor,
                typeface = barlowTypeface
            )
        }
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
    userLat: Double = 25.0330,
    userLon: Double = 121.5654,
    photos: List<com.deskhub.app.photos.DeskPhoto> = emptyList(),
    slideshowIntervalSec: Int = 15,
    photoOverlayClock: Boolean = true,
    onBackgroundTap: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val now = rememberCurrentDateTime()
    val nextAlarm = if (showNextAlarm) rememberNextSystemAlarmText() else null
    val palette = remember(theme, isNightRedActive) { paletteFor(theme, isNightRedActive) }

    val hourStr = if (use24Hour) "%d".format(now.hour) else {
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
            now = now,
            currentCity = weather.city,
            currentLat = userLat,
            currentLon = userLon,
            use24Hour = use24Hour,
            isNightRed = isNightRedActive,
            onBackgroundTap = onBackgroundTap,
            onLongPress = onLongPress,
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
        FullClockStyle.PIXEL_RETRO -> PixelRetroStandByClock(
            now = now,
            use24Hour = use24Hour,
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
    val barlowTypeface = rememberBarlowCondensedTypeface()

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
            // Left: Authentic Barlow Condensed Bold tall digital numerals (exact match to iPhone "1:34")
            Canvas(
                modifier = Modifier
                    .weight(if (isWide) 0.72f else 0.66f)
                    .fillMaxHeight()
                    .padding(vertical = 6.dp)
            ) {
                drawBarlowCondensedTime(
                    timeText = "$hour:$minute",
                    color = digitColor,
                    typeface = barlowTypeface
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

private data class WorldClockCity(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val zoneId: String,
    val isCurrentLocation: Boolean = false
)

/**
 * Image 6 #3 & bpoyuh.jpg: Interactive Apple StandBy World Map Clock —
 * real-time astronomical solar day/night terminator curve, bright daytime vs dim nighttime
 * dot-matrix continents, glowing orange city pins, and tap-any-pin to view that city's live local time.
 */
@Composable
private fun WorldMapStandByClock(
    now: LocalDateTime,
    currentCity: String,
    currentLat: Double,
    currentLon: Double,
    use24Hour: Boolean,
    isNightRed: Boolean,
    onBackgroundTap: (() -> Unit)?,
    onLongPress: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val dotDay = if (isNightRed) Color(0xEEFF453A) else Color(0xF2FFFFFF)
    val dotNight = if (isNightRed) Color(0x38FF453A) else Color(0x3D94A3B8)
    val pinColor = if (isNightRed) Color(0xFFFF453A) else Color(0xFFFF9F0A)
    val textColor = if (isNightRed) Color(0xFFFF453A) else Color.White

    // Build city roster: user's live location + iconic world timezones (deduplicated if nearby)
    val cities = remember(currentCity, currentLat, currentLon) {
        val localZone = ZoneId.systemDefault().id
        val local = WorldClockCity(
            id = "current",
            name = currentCity.ifBlank { "目前位置" },
            lat = currentLat,
            lon = currentLon,
            zoneId = localZone,
            isCurrentLocation = true
        )
        val presets = listOf(
            WorldClockCity("sf", "舊金山", 37.77, -122.42, "America/Los_Angeles"),
            WorldClockCity("nyc", "紐約", 40.71, -74.01, "America/New_York"),
            WorldClockCity("lon", "倫敦", 51.51, -0.13, "Europe/London"),
            WorldClockCity("par", "巴黎", 48.86, 2.35, "Europe/Paris"),
            WorldClockCity("dxb", "杜拜", 25.20, 55.27, "Asia/Dubai"),
            WorldClockCity("tyo", "東京", 35.68, 139.69, "Asia/Tokyo"),
            WorldClockCity("syd", "雪梨", -33.87, 151.21, "Australia/Sydney")
        )
        listOf(local) + presets.filter { p ->
            hypot(p.lat - local.lat, p.lon - local.lon) > 6.5
        }
    }

    var selectedCityId by remember { mutableStateOf("current") }
    val selectedCity = cities.firstOrNull { it.id == selectedCityId } ?: cities.first()

    // Live UTC astronomical solar position (moves automatically with real time!)
    val instant = remember(now) { Instant.now() }
    val utcNow = remember(instant) { ZonedDateTime.ofInstant(instant, ZoneOffset.UTC) }
    val dayOfYear = utcNow.dayOfYear
    val declRad = -23.44 * PI / 180.0 * cos(2.0 * PI * (dayOfYear + 10.0) / 365.0)
    val utcHours = utcNow.hour + utcNow.minute / 60.0 + utcNow.second / 3600.0
    val subSolarLonDeg = ((12.0 - utcHours) * 15.0 + 540.0) % 360.0 - 180.0
    val subSolarLonRad = subSolarLonDeg * PI / 180.0

    // Selected city's live local time & day-difference badge
    val selectedZdt = remember(instant, selectedCity.zoneId) {
        runCatching { ZonedDateTime.ofInstant(instant, ZoneId.of(selectedCity.zoneId)) }
            .getOrElse { ZonedDateTime.now() }
    }
    val localZdt = remember(instant) { ZonedDateTime.ofInstant(instant, ZoneId.systemDefault()) }
    val selectedTimeStr = if (use24Hour) {
        "%02d:%02d".format(selectedZdt.hour, selectedZdt.minute)
    } else {
        val h12 = (selectedZdt.hour % 12).let { if (it == 0) 12 else it }
        val ap = if (selectedZdt.hour < 12) "上午" else "下午"
        "$ap $h12:%02d".format(selectedZdt.minute)
    }
    val dayDiffLabel = remember(selectedZdt.toLocalDate(), localZdt.toLocalDate(), selectedCity.isCurrentLocation) {
        if (selectedCity.isCurrentLocation) ""
        else {
            val diffDays = selectedZdt.toLocalDate().toEpochDay() - localZdt.toLocalDate().toEpochDay()
            val dayWord = when {
                diffDays > 0 -> "明天"
                diffDays < 0 -> "昨天"
                else -> "今天"
            }
            val diffHrs = (selectedZdt.offset.totalSeconds - localZdt.offset.totalSeconds) / 3600
            val hrWord = if (diffHrs >= 0) "+${diffHrs}小時" else "${diffHrs}小時"
            "$dayWord · $hrWord"
        }
    }

    // Crisp 46x20 equirectangular world continent dot-matrix mask (lon -180..+180, lat +72..-56)
    val mapMask = remember {
        listOf(
            "0000000011111111100001111000000000000000000000",
            "0001111111111111000011111000111111111111111000",
            "0111111111111110000001110011111111111111111100",
            "0011111111111100000000000111111111111111111000",
            "0000011111111110000000001111111111111111110000",
            "0000001111111100000000001111111111111111100000",
            "0000000111111000000000011111111111111111000000",
            "0000000011110000000000111111111111111100000000",
            "0000000001110000000001111111111011111000000000",
            "0000000000110000000001111111100011110000000000",
            "0000000000011110000000111111000001100100000000",
            "0000000000011111100000011111000000001110000000",
            "0000000000001111110000001111000000000011000000",
            "0000000000000111110000001110000000000111110000",
            "0000000000000111100000001110000000001111111000",
            "0000000000000111000000000100000000001111111000",
            "0000000000000110000000000000000000000011110000",
            "0000000000000100000000000000000000000000001000",
            "0000000000000100000000000000000000000000010000",
            "0000000000000000000000000000000000000000000000"
        )
    }

    val latMax = 72.0
    val latMin = -56.0
    val lonMin = -180.0
    val lonMax = 180.0

    fun project(lat: Double, lon: Double, startX: Float, startY: Float, mapW: Float, mapH: Float): Offset {
        val nx = ((lon - lonMin) / (lonMax - lonMin)).toFloat().coerceIn(0f, 1f)
        val ny = ((latMax - lat) / (latMax - latMin)).toFloat().coerceIn(0f, 1f)
        return Offset(startX + nx * mapW, startY + ny * mapH)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .pointerInput(cities, onBackgroundTap, onLongPress) {
                detectTapGestures(
                    onTap = { tapOffset ->
                        val mapW = size.width * 0.94f
                        val mapH = size.height * 0.88f
                        val startX = (size.width - mapW) / 2f
                        val startY = (size.height - mapH) / 2f
                        val hitRadiusPx = 38.dp.toPx()

                        val hitCity = cities
                            .map { city ->
                                val pos = project(city.lat, city.lon, startX, startY, mapW, mapH)
                                city to hypot(tapOffset.x - pos.x, tapOffset.y - pos.y)
                            }
                            .filter { it.second <= hitRadiusPx }
                            .minByOrNull { it.second }
                            ?.first

                        if (hitCity != null) {
                            selectedCityId = hitCity.id
                        } else {
                            onBackgroundTap?.invoke()
                        }
                    },
                    onLongPress = {
                        onLongPress?.invoke()
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cols = mapMask[0].length
            val rows = mapMask.size
            val mapW = size.width * 0.94f
            val mapH = size.height * 0.88f
            val startX = (size.width - mapW) / 2f
            val startY = (size.height - mapH) / 2f
            val stepX = mapW / (cols - 1)
            val stepY = mapH / (rows - 1)
            val dotR = min(stepX, stepY) * 0.28f

            // 1. Real-time astronomical solar terminator curve (sunlit arc vs night curve)
            val tanDecl = tan(declRad).let { if (abs(it) < 0.01) 0.01 else it }
            val segments = 96
            var prevPoint: Offset? = null
            for (s in 0..segments) {
                val lonDeg = lonMin + (lonMax - lonMin) * (s.toDouble() / segments)
                val lonRad = lonDeg * PI / 180.0
                val termLatRad = atan(-cos(lonRad - subSolarLonRad) / tanDecl)
                val termLatDeg = termLatRad * 180.0 / PI
                val pt = project(termLatDeg.coerceIn(latMin, latMax), lonDeg, startX, startY, mapW, mapH)
                if (prevPoint != null) {
                    val isDayCrest = cos(lonRad - subSolarLonRad) * (if (declRad < 0) 1.0 else -1.0) > -0.15
                    drawLine(
                        color = if (isDayCrest) dotDay.copy(alpha = 0.65f) else dotDay.copy(alpha = 0.22f),
                        start = prevPoint,
                        end = pt,
                        strokeWidth = (1.6.dp.toPx()),
                        cap = StrokeCap.Round
                    )
                }
                prevPoint = pt
            }

            // 2. Continent dot-matrix with real-time solar day/night brightness
            for (r in 0 until rows) {
                val latDeg = latMax - (latMax - latMin) * (r.toDouble() / (rows - 1))
                val latRad = latDeg * PI / 180.0
                for (c in 0 until cols) {
                    if (mapMask[r][c] == '1') {
                        val lonDeg = lonMin + (lonMax - lonMin) * (c.toDouble() / (cols - 1))
                        val lonRad = lonDeg * PI / 180.0
                        val sinAlt = sin(latRad) * sin(declRad) + cos(latRad) * cos(declRad) * cos(lonRad - subSolarLonRad)
                        val isDay = sinAlt > 0.0
                        val x = startX + c * stepX
                        val y = startY + r * stepY
                        drawCircle(
                            color = if (isDay) dotDay else dotNight,
                            radius = if (isDay) dotR * 1.08f else dotR * 0.82f,
                            center = Offset(x, y)
                        )
                    }
                }
            }

            // 3. Interactive glowing orange city pins (selected city gets an extra crisp halo ring)
            cities.forEach { city ->
                val pt = project(city.lat, city.lon, startX, startY, mapW, mapH)
                val isSelected = city.id == selectedCity.id
                if (isSelected) {
                    drawCircle(
                        color = pinColor.copy(alpha = 0.34f),
                        radius = dotR * 3.8f,
                        center = pt
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.85f),
                        radius = dotR * 2.5f,
                        center = pt,
                        style = Stroke(width = 1.6.dp.toPx())
                    )
                } else {
                    drawCircle(
                        color = pinColor.copy(alpha = 0.25f),
                        radius = dotR * 2.8f,
                        center = pt
                    )
                }
                drawCircle(
                    color = pinColor,
                    radius = if (isSelected) dotR * 2.0f else dotR * 1.55f,
                    center = pt
                )
            }
        }

        // Bottom-left selected City + Live Local Time (arrow icon ONLY when viewing current location!)
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 10.dp, bottom = 6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (selectedCity.isCurrentLocation) {
                    Icon(
                        imageVector = Icons.Rounded.NearMe,
                        contentDescription = "目前位置",
                        tint = pinColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = selectedCity.name,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = pinColor,
                    maxLines = 1
                )
                if (dayDiffLabel.isNotBlank()) {
                    Text(
                        text = dayDiffLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = textColor.copy(alpha = 0.62f),
                        maxLines = 1
                    )
                }
            }
            Text(
                text = selectedTimeStr,
                fontSize = 46.sp,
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
        ClockTheme.MINT_GREEN, ClockTheme.DUO_BLUE_GREEN ->
            listOf(Color(0xFF7CA854), Color(0xFF5FA2A4), Color(0xFF8CB153)) to Color(0xFF8EFF8E)
        ClockTheme.OCEAN_BLUE, ClockTheme.SKY_CYAN ->
            listOf(Color(0xFF234D8C), Color(0xFF3E88C7), Color(0xFF1A3A6E)) to Color(0xFF9BE2FF)
        ClockTheme.WARM_AMBER, ClockTheme.SUN_YELLOW, ClockTheme.DUO_CORAL_YELLOW, ClockTheme.DUO_BLUE_ORANGE ->
            listOf(Color(0xFFB34D22), Color(0xFFE08B3C), Color(0xFF8C3618)) to Color(0xFFFFE09E)
        ClockTheme.CORAL_PINK, ClockTheme.NEON_ROSE, ClockTheme.DUO_PURPLE_PINK, ClockTheme.DUO_PINK_CYAN ->
            listOf(Color(0xFF6B2A8E), Color(0xFFC44D8D), Color(0xFF471C6E)) to Color(0xFFFFB5E8)
        ClockTheme.CLASSIC_WHITE ->
            listOf(Color(0xFF4A5568), Color(0xFF718096), Color(0xFF2D3748)) to Color(0xFFFFFFFF)
        ClockTheme.NIGHT_RED ->
            listOf(Color(0xFF2B0707), Color(0xFF4A0D0D), Color(0xFF1A0404)) to Color(0xFFFF453A)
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
 * Image 2 (pske02.jpg), Image 6 #5, & ejz5hq.jpg: Apple StandBy Float / Bubble Clock —
 * Fredoka-SemiBold rounded digits with true per-glyph overlap inside Hour and Minute pairs
 * (even for narrow '1' like "13:07" / "17:14"), clean flat matte colon dots, and dual-tone SCREEN overlap glow.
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
    val context = LocalContext.current
    val bubbleTypeface = remember(context) {
        runCatching {
            ResourcesCompat.getFont(context, R.font.fredoka_semibold)
        }.getOrNull() ?: Typeface.create("sans-serif", Typeface.BOLD)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val allChars = hChars + listOf(m1, m2)
            val refFont = 100f
            val measurePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = refFont
                typeface = bubbleTypeface
                textAlign = Paint.Align.LEFT
            }

            // Measure ACTUAL optical width of each digit so narrow '1' still overlaps its neighbor cleanly!
            val zeroBounds = Rect()
            measurePaint.getTextBounds("0", 0, 1, zeroBounds)
            val refGlyphH = zeroBounds.height().coerceAtLeast(1).toFloat()
            val refWidths = allChars.map { ch ->
                val b = Rect()
                measurePaint.getTextBounds(ch, 0, ch.length, b)
                b.width().coerceAtLeast(24).toFloat()
            }

            // Place digits using real half-widths:
            // - Within hour pair (h0-h1) & minute pair (m1-m2): ~17% overlap with vivid ADD glow.
            // - Across colon (hourLast -> minFirst): hour & minute stay just apart (~3%), while the
            //   colon dots drawn ON TOP gently overlap both inner edges (exact match to iPhone 15:06 / 17:14 / 9:43!).
            val refCenters = mutableListOf<Float>()
            var cursor = refWidths[0] / 2f
            refCenters += cursor
            for (i in 1 until allChars.size) {
                val isAcrossColon = (i == hChars.size)
                val pairFactor = if (isAcrossColon) 0.515f else 0.415f
                cursor += (refWidths[i - 1] + refWidths[i]) * pairFactor
                refCenters += cursor
            }
            val refTotalW = refCenters.last() + refWidths.last() / 2f
            val scale = min((w * 0.86f) / refTotalW, (h * 0.80f) / refGlyphH)

            val fontSizePx = refFont * scale
            val centers = refCenters.map { it * scale }
            val totalW = refTotalW * scale
            val startX = (w - totalW) / 2f

            fun makeBubblePaint(colorInt: Int, additiveBlend: Boolean): Paint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = colorInt
                    textSize = fontSizePx
                    typeface = bubbleTypeface
                    textAlign = Paint.Align.LEFT
                    style = Paint.Style.FILL
                    if (additiveBlend) {
                        // True additive light blend (matching iOS CoreAnimation plusL / plusLighter)
                        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
                    }
                }

            val pDark = makeBubblePaint(palette.bubbleDark.toArgb(), additiveBlend = false)
            val pLightBase = makeBubblePaint(palette.bubbleLight.toArgb(), additiveBlend = false)
            val pLightAdd = makeBubblePaint(palette.bubbleLight.toArgb(), additiveBlend = true)

            val scaledZeroBounds = Rect()
            pDark.getTextBounds("0", 0, 1, scaledZeroBounds)
            val baselineY = h / 2f - scaledZeroBounds.exactCenterY()

            data class BubbleDigit(
                val ch: String,
                val paint: Paint,
                val tilt: Float,
                val yShift: Float
            )

            // Tilt directions lean paired digits subtly into each other (just like Apple 17:14 & 15:06!)
            val digits = mutableListOf<BubbleDigit>()
            if (hChars.size == 1) {
                digits += BubbleDigit(hChars[0], pLightBase, -2.5f, 0f)
                digits += BubbleDigit(m1, pDark, 2.2f, fontSizePx * 0.008f)
                digits += BubbleDigit(m2, pLightAdd, -2.2f, 0f)
            } else {
                digits += BubbleDigit(hChars[0], pDark, 2.0f, 0f)
                digits += BubbleDigit(hChars[1], pLightAdd, -2.0f, fontSizePx * 0.006f)
                digits += BubbleDigit(m1, pDark, 2.0f, fontSizePx * 0.008f)
                digits += BubbleDigit(m2, pLightAdd, -2.0f, 0f)
            }

            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                val masterLayer = nc.saveLayer(0f, 0f, w, h, null)
                val b = Rect()
                digits.forEachIndexed { idx, d ->
                    pDark.getTextBounds(d.ch, 0, d.ch.length, b)
                    val cx = startX + centers[idx]
                    val drawX = cx - b.exactCenterX()
                    val cy = baselineY + d.yShift
                    nc.save()
                    nc.rotate(d.tilt, cx, h / 2f)
                    nc.drawText(d.ch, drawX, cy, d.paint)
                    nc.restore()
                }
                nc.restoreToCount(masterLayer)
            }

            // Clean flat matte colon circles drawn ON TOP of the digits, gently overlapping inner edges of Hour & Minute
            val hourRightEdge = startX + centers[hChars.size - 1] + (refWidths[hChars.size - 1] * scale) / 2f
            val minLeftEdge = startX + centers[hChars.size] - (refWidths[hChars.size] * scale) / 2f
            val colonX = (hourRightEdge + minLeftEdge) / 2f
            val dotR = fontSizePx * 0.090f
            val dotOffsetY = fontSizePx * 0.165f
            val dotColor = if (isNightRed) Color(0xD8FF6B63) else Color(0xE0C6CBD3)
            listOf(h / 2f - dotOffsetY, h / 2f + dotOffsetY).forEach { dotY ->
                drawCircle(
                    color = dotColor,
                    radius = dotR,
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
 * Retro 8-Bit Pixel Clock (exact match to user's gnhd07.jpg):
 * - Top pastel pink bar with crisp black pixel date "YYYY.MM.DD"
 * - Giant crisp white pixel time "HH:MM" on pure black
 * - Bottom pastel butter-yellow bar with crisp black pixel weekday "TUESDAY"
 */
@Composable
private fun PixelRetroStandByClock(
    now: LocalDateTime,
    use24Hour: Boolean,
    isNightRed: Boolean,
    modifier: Modifier = Modifier
) {
    val dateText = remember(now.toLocalDate()) {
        "%04d.%02d.%02d".format(now.year, now.monthValue, now.dayOfMonth)
    }
    val hourVal = if (use24Hour) now.hour else (now.hour % 12).let { if (it == 0) 12 else it }
    val timeText = "%02d:%02d".format(hourVal, now.minute)
    val weekdayText = remember(now.toLocalDate()) {
        now.dayOfWeek.name // MONDAY .. SUNDAY
    }

    val topBarColor = if (isNightRed) Color(0xFF5A1616) else Color(0xFFFF9EC7)
    val bottomBarColor = if (isNightRed) Color(0xFF471212) else Color(0xFFFFE270)
    val barTextColor = if (isNightRed) Color(0xFFFF6B63) else Color(0xFF0A0A0A)
    val timeColor = if (isNightRed) Color(0xFFFF453A) else Color.White

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val contentW = min(w * 0.94f, h * 1.48f)
            val contentH = min(h * 0.92f, contentW * 0.96f)
            val leftX = (w - contentW) / 2f
            val topY = (h - contentH) / 2f

            val barH = contentH * 0.21f
            val gapH = contentH * 0.09f
            val midH = contentH - barH * 2f - gapH * 2f

            // 1. Top pink date bar
            drawRect(
                color = topBarColor,
                topLeft = Offset(leftX, topY),
                size = androidx.compose.ui.geometry.Size(contentW, barH)
            )
            drawPixelBitmapText(
                text = dateText,
                left = leftX + contentW * 0.08f,
                top = topY + barH * 0.18f,
                boxW = contentW * 0.84f,
                boxH = barH * 0.64f,
                color = barTextColor
            )

            // 2. Center giant crisp white pixel HH:MM
            val midTop = topY + barH + gapH
            drawPixelBitmapText(
                text = timeText,
                left = leftX,
                top = midTop,
                boxW = contentW,
                boxH = midH,
                color = timeColor,
                charGapCols = 1.2f
            )

            // 3. Bottom yellow weekday bar
            val botTop = midTop + midH + gapH
            drawRect(
                color = bottomBarColor,
                topLeft = Offset(leftX, botTop),
                size = androidx.compose.ui.geometry.Size(contentW, barH)
            )
            drawPixelBitmapText(
                text = weekdayText,
                left = leftX + contentW * 0.08f,
                top = botTop + barH * 0.18f,
                boxW = contentW * 0.84f,
                boxH = barH * 0.64f,
                color = barTextColor
            )
        }
    }
}

private val PIXEL_FONT_5X7: Map<Char, List<String>> = mapOf(
    '0' to listOf("01110", "10001", "10011", "10101", "11001", "10001", "01110"),
    '1' to listOf("00100", "01100", "00100", "00100", "00100", "00100", "01110"),
    '2' to listOf("01110", "10001", "00001", "00110", "01000", "10000", "11111"),
    '3' to listOf("11110", "00001", "00001", "01110", "00001", "00001", "11110"),
    '4' to listOf("10001", "10001", "10001", "11111", "00001", "00001", "00001"),
    '5' to listOf("11111", "10000", "11110", "00001", "00001", "10001", "01110"),
    '6' to listOf("01110", "10000", "11110", "10001", "10001", "10001", "01110"),
    '7' to listOf("11111", "00001", "00010", "00100", "01000", "01000", "01000"),
    '8' to listOf("01110", "10001", "10001", "01110", "10001", "10001", "01110"),
    '9' to listOf("01110", "10001", "10001", "01111", "00001", "00001", "01110"),
    ':' to listOf("00", "11", "11", "00", "11", "11", "00"),
    '.' to listOf("00", "00", "00", "00", "00", "11", "11"),
    'A' to listOf("01110", "10001", "10001", "11111", "10001", "10001", "10001"),
    'D' to listOf("11110", "10001", "10001", "10001", "10001", "10001", "11110"),
    'E' to listOf("11111", "10000", "10000", "11110", "10000", "10000", "11111"),
    'F' to listOf("11111", "10000", "10000", "11110", "10000", "10000", "10000"),
    'H' to listOf("10001", "10001", "10001", "11111", "10001", "10001", "10001"),
    'I' to listOf("111", "010", "010", "010", "010", "010", "111"),
    'M' to listOf("10001", "11011", "10101", "10001", "10001", "10001", "10001"),
    'N' to listOf("10001", "11001", "10101", "10011", "10001", "10001", "10001"),
    'O' to listOf("01110", "10001", "10001", "10001", "10001", "10001", "01110"),
    'R' to listOf("11110", "10001", "10001", "11110", "10100", "10010", "10001"),
    'S' to listOf("01111", "10000", "10000", "01110", "00001", "00001", "11110"),
    'T' to listOf("11111", "00100", "00100", "00100", "00100", "00100", "00100"),
    'U' to listOf("10001", "10001", "10001", "10001", "10001", "10001", "01110"),
    'W' to listOf("10001", "10001", "10001", "10001", "10101", "11011", "10001"),
    'Y' to listOf("10001", "10001", "01010", "00100", "00100", "00100", "00100")
)

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPixelBitmapText(
    text: String,
    left: Float,
    top: Float,
    boxW: Float,
    boxH: Float,
    color: Color,
    charGapCols: Float = 1.0f
) {
    val glyphs = text.uppercase(Locale.US).mapNotNull { PIXEL_FONT_5X7[it] }
    if (glyphs.isEmpty()) return

    val totalCols = glyphs.sumOf { it[0].length }.toFloat() + charGapCols * (glyphs.size - 1)
    val totalRows = 7f
    val cellSize = min(boxW / totalCols, boxH / totalRows)
    val drawW = totalCols * cellSize
    val drawH = totalRows * cellSize
    var curX = left + (boxW - drawW) / 2f
    val startY = top + (boxH - drawH) / 2f

    glyphs.forEach { rows ->
        val cols = rows[0].length
        for (r in rows.indices) {
            val rowStr = rows[r]
            for (c in 0 until cols) {
                if (rowStr[c] == '1') {
                    drawRect(
                        color = color,
                        topLeft = Offset(curX + c * cellSize, startY + r * cellSize),
                        // Tiny 0.5px overlap prevents subpixel seams on high-DPI OLED displays
                        size = androidx.compose.ui.geometry.Size(cellSize + 0.5f, cellSize + 0.5f)
                    )
                }
            }
        }
        curX += (cols + charGapCols) * cellSize
    }
}

/**
 * Renders tall condensed bold digital time matching Apple StandBy's "1:34" clock:
 * - Bundled BarlowCondensed-Bold stretched vertically (~1.48x) to match Apple SF Pro Compressed tall ratio
 * - Custom micro-rounded angled-beak '1' matching iPhone's exact '1' silhouette
 * - Perfectly vertically centered circular colon dots
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBarlowCondensedTime(
    timeText: String,
    color: Color,
    typeface: Typeface
) {
    if (timeText.isEmpty() || size.width <= 0f || size.height <= 0f) return

    val refSize = 200f
    val stretchY = 1.48f
    val colorInt = color.toArgb()

    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = colorInt
        this.typeface = typeface
        this.textSize = refSize
        this.textAlign = Paint.Align.LEFT
    }

    // Measure reference cap height using "0"
    val zeroBounds = Rect()
    paint.getTextBounds("0", 0, 1, zeroBounds)
    val refCapH = zeroBounds.height().coerceAtLeast(1).toFloat()
    val refStretchedH = refCapH * stretchY
    val refStemW = refStretchedH * 0.148f
    val refGap = refStretchedH * 0.042f

    fun refCharWidth(ch: Char): Float = when (ch) {
        ':' -> refStemW * 1.45f
        '1' -> refStemW * 1.72f
        else -> {
            val b = Rect()
            paint.getTextBounds(ch.toString(), 0, 1, b)
            b.width().coerceAtLeast(1).toFloat()
        }
    }

    val chars = timeText.toCharArray()
    val totalRefW = chars.sumOf { refCharWidth(it).toDouble() }.toFloat() + refGap * (chars.size - 1)

    val scaleW = (size.width * 0.96f) / totalRefW.coerceAtLeast(1f)
    val scaleH = (size.height * 0.92f) / refStretchedH.coerceAtLeast(1f)
    val scale = min(scaleW, scaleH)

    paint.textSize = refSize * scale
    paint.getTextBounds("0", 0, 1, zeroBounds)
    val capH = zeroBounds.height().coerceAtLeast(1).toFloat()
    val finalH = capH * stretchY
    val stemW = finalH * 0.148f
    val gap = finalH * 0.042f

    fun finalCharWidth(ch: Char): Float = when (ch) {
        ':' -> stemW * 1.45f
        '1' -> stemW * 1.72f
        else -> {
            val b = Rect()
            paint.getTextBounds(ch.toString(), 0, 1, b)
            b.width().coerceAtLeast(1).toFloat()
        }
    }

    val totalW = chars.sumOf { finalCharWidth(it).toDouble() }.toFloat() + gap * (chars.size - 1)
    var cursorX = (size.width - totalW) / 2f
    val topY = (size.height - finalH) / 2f
    val cy = size.height / 2f

    val onePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = colorInt
        this.style = Paint.Style.FILL
        this.pathEffect = android.graphics.CornerPathEffect((stemW * 0.13f).coerceAtLeast(1f))
    }

    drawIntoCanvas { canvas ->
        val nc = canvas.nativeCanvas
        val b = Rect()
        chars.forEach { ch ->
            val cw = finalCharWidth(ch)
            when (ch) {
                ':' -> {
                    // Perfectly vertically centered circular colon dots (matching iPhone "1:34")
                    val dotCx = cursorX + cw / 2f
                    val dotR = stemW * 0.52f
                    val dotOffset = finalH * 0.175f
                    nc.drawCircle(dotCx, cy - dotOffset, dotR, onePaint)
                    nc.drawCircle(dotCx, cy + dotOffset, dotR, onePaint)
                }
                '1' -> {
                    // Custom Apple SF Pro Compressed '1' with diagonal top-left beak & subtle rounded corners
                    val beakW = cw - stemW
                    val stemL = cursorX + beakW
                    val stemR = cursorX + cw
                    val beakMidY = topY + finalH * 0.145f
                    val beakBotY = topY + finalH * 0.255f
                    val onePath = android.graphics.Path().apply {
                        moveTo(stemL + stemW * 0.16f, topY)
                        lineTo(stemR, topY)
                        lineTo(stemR, topY + finalH)
                        lineTo(stemL, topY + finalH)
                        lineTo(stemL, beakBotY - stemW * 0.30f)
                        lineTo(cursorX, beakBotY)
                        lineTo(cursorX, beakMidY)
                        close()
                    }
                    nc.drawPath(onePath, onePaint)
                }
                else -> {
                    val s = ch.toString()
                    paint.getTextBounds(s, 0, 1, b)
                    val charCx = cursorX + cw / 2f
                    val drawX = charCx - b.exactCenterX()
                    val drawY = cy - zeroBounds.exactCenterY()
                    nc.save()
                    nc.scale(1.0f, stretchY, charCx, cy)
                    nc.drawText(s, drawX, drawY, paint)
                    nc.restore()
                }
            }
            cursorX += cw + gap
        }
    }
}

