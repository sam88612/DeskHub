package com.deskhub.app.ui.desk

import android.icu.util.ChineseCalendar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Outlet
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbCloudy
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deskhub.app.data.SmartHomeIcon
import com.deskhub.app.data.SmartHomeTile
import com.deskhub.app.weather.WeatherConditionType
import com.deskhub.app.weather.WeatherState
import java.time.LocalDate
import java.time.YearMonth
import java.util.Calendar
import kotlin.math.min

/**
 * Image 3 top right: Apple StandBy Weather Widget ("東區 ↗ / 30° / 下雨 / 最高 30° 最低 25°").
 */
@Composable
fun WeatherWidgetCard(
    weather: WeatherState,
    isNightRed: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryColor = if (isNightRed) Color(0xFFFF453A) else Color.White
    val secondaryColor = if (isNightRed) Color(0xAAFF453A) else Color(0xCCFFFFFF)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        val tempSp = min(maxWidth.value * 0.50f, maxHeight.value * 0.50f).coerceIn(76f, 164f).sp
        val citySp = (tempSp.value * 0.18f).coerceIn(14f, 22f).sp
        val detailSp = (tempSp.value * 0.17f).coerceIn(14f, 22f).sp
        val cardWidth = min(maxWidth.value, maxHeight.value * 1.22f).coerceAtLeast(165f).dp

        Column(
            modifier = Modifier
                .width(cardWidth)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.Start
        ) {
            // Top section: compact City + location arrow + MASSIVE bold temperature (matching r37ofg.jpg)
            Column(horizontalAlignment = Alignment.Start) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = weather.city,
                        fontSize = citySp,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = Icons.Rounded.NearMe,
                        contentDescription = null,
                        tint = primaryColor,
                        modifier = Modifier.size((citySp.value * 0.85f).dp)
                    )
                }

                Text(
                    text = weather.currentTempC?.let { "${it}°" } ?: "--°",
                    fontSize = tempSp,
                    fontWeight = FontWeight.SemiBold,
                    color = primaryColor,
                    letterSpacing = (-2).sp,
                    lineHeight = (tempSp.value * 0.94f).sp,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.graphicsLayer(scaleX = 1.04f)
                )
            }

            // Bottom section: separated weather icon + condition + high/low temps
            Column(horizontalAlignment = Alignment.Start) {
                val (wIcon, iconTint) = weatherIconAndTint(weather.conditionType, isNightRed)
                Icon(
                    imageVector = wIcon,
                    contentDescription = weather.conditionLabel,
                    tint = iconTint,
                    modifier = Modifier.size((detailSp.value * 1.40f).dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = weather.error ?: weather.conditionLabel,
                    fontSize = detailSp,
                    fontWeight = FontWeight.SemiBold,
                    color = primaryColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (weather.maxTempC != null && weather.minTempC != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "最高 ${weather.maxTempC}°  最低 ${weather.minTempC}°",
                        fontSize = (detailSp.value * 0.92f).sp,
                        fontWeight = FontWeight.Medium,
                        color = secondaryColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private fun weatherIconAndTint(
    type: WeatherConditionType,
    isNightRed: Boolean
): Pair<ImageVector, Color> {
    if (isNightRed) {
        val icon = when (type) {
            WeatherConditionType.CLEAR -> Icons.Rounded.WbSunny
            WeatherConditionType.RAIN -> Icons.Rounded.WaterDrop
            WeatherConditionType.THUNDERSTORM -> Icons.Rounded.Thunderstorm
            WeatherConditionType.SNOW -> Icons.Rounded.AcUnit
            else -> Icons.Rounded.Cloud
        }
        return icon to Color(0xFFFF453A)
    }
    return when (type) {
        WeatherConditionType.CLEAR -> Icons.Rounded.WbSunny to Color(0xFFFFCC00)
        WeatherConditionType.PARTLY_CLOUDY -> Icons.Rounded.WbCloudy to Color(0xFFE5E5EA)
        WeatherConditionType.CLOUDY, WeatherConditionType.FOG -> Icons.Rounded.Cloud to Color(0xFFD1D1D6)
        WeatherConditionType.RAIN -> Icons.Rounded.WaterDrop to Color(0xFF5AC8FA)
        WeatherConditionType.THUNDERSTORM -> Icons.Rounded.Thunderstorm to Color(0xFFFFD60A)
        WeatherConditionType.SNOW -> Icons.Rounded.AcUnit to Color(0xFFB4E8FF)
    }
}

/**
 * Image 2 & Image 3 bottom right: Apple StandBy Monthly Calendar with Chinese Lunar date
 * and vibrant coral-red / warm-amber circle highlight on today.
 */
@Composable
fun CalendarWidgetCard(
    isNightRed: Boolean,
    modifier: Modifier = Modifier
) {
    val today = rememberCurrentDateTime().toLocalDate()
    val yearMonth = YearMonth.of(today.year, today.month)
    val firstDayOfMonth = yearMonth.atDay(1)
    // Sunday = 0, Monday = 1, ... Saturday = 6
    val startOffset = firstDayOfMonth.dayOfWeek.value % 7
    val daysInMonth = yearMonth.lengthOfMonth()

    val accentColor = Color(0xFFFF453A)
    val weekdayTextColor = if (isNightRed) Color(0xFFFF453A) else Color.White
    val weekendTextColor = if (isNightRed) Color(0x70FF453A) else Color(0x6BFFFFFF)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        val compact = maxHeight < 210.dp
        val headerSp = if (compact) 16.sp else 20.sp
        val daySp = if (compact) 11.5.sp else 14.sp
        val cellSize = if (compact) 23.dp else 30.dp
        val calWidth = min(maxWidth.value, maxHeight.value * 1.25f).coerceAtLeast(180f).dp

        Column(
            modifier = Modifier
                .width(calWidth)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.Center
        ) {
            // Month header only (no lunar text, matching Apple StandBy monthly calendar)
            Text(
                text = "${today.monthValue}月",
                fontSize = headerSp,
                fontWeight = FontWeight.Bold,
                color = accentColor,
                modifier = Modifier.padding(start = 6.dp)
            )

            Spacer(modifier = Modifier.height(if (compact) 6.dp else 10.dp))

            // Weekday Header (日 一 二 三 四 五 六) — Mon-Fri bright white, Sun & Sat dimmed
            val weekdays = listOf("日", "一", "二", "三", "四", "五", "六")
            Row(modifier = Modifier.fillMaxWidth()) {
                weekdays.forEachIndexed { idx, wd ->
                    val isWeekend = idx == 0 || idx == 6
                    Text(
                        text = wd,
                        fontSize = (daySp.value * 0.92f).sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isWeekend) weekendTextColor else weekdayTextColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(if (compact) 5.dp else 8.dp))

            // Calendar Grid (up to 6 rows) — Mon-Fri bright white, Sun & Sat dimmed
            val totalCells = startOffset + daysInMonth
            val rows = (totalCells + 6) / 7
            Column(verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 5.dp)) {
                for (r in 0 until rows) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (c in 0 until 7) {
                            val dayNum = r * 7 + c - startOffset + 1
                            val isWeekend = c == 0 || c == 6
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(cellSize),
                                contentAlignment = Alignment.Center
                            ) {
                                if (dayNum in 1..daysInMonth) {
                                    val isToday = dayNum == today.dayOfMonth
                                    Box(
                                        modifier = if (isToday) {
                                            Modifier
                                                .size(cellSize)
                                                .clip(CircleShape)
                                                .background(accentColor)
                                        } else {
                                            Modifier
                                        },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = dayNum.toString(),
                                            fontSize = daySp,
                                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.SemiBold,
                                            color = when {
                                                isToday -> Color.White
                                                isWeekend -> weekendTextColor
                                                else -> weekdayTextColor
                                            },
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatLunarDate(date: LocalDate): String {
    return runCatching {
        val cal = ChineseCalendar()
        cal.set(Calendar.YEAR, date.year)
        cal.set(Calendar.MONTH, date.monthValue - 1)
        cal.set(Calendar.DAY_OF_MONTH, date.dayOfMonth)
        val monthIdx = cal.get(ChineseCalendar.MONTH)
        val dayIdx = cal.get(ChineseCalendar.DAY_OF_MONTH)
        val isLeap = cal.get(ChineseCalendar.IS_LEAP_MONTH) == 1

        val months = arrayOf("正月", "二月", "三月", "四月", "五月", "六月", "七月", "八月", "九月", "十月", "冬月", "臘月")
        val days = arrayOf(
            "初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十",
            "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十",
            "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十"
        )
        val mStr = (if (isLeap) "閏" else "") + months.getOrElse(monthIdx) { "" }
        val dStr = days.getOrElse(dayIdx - 1) { "" }
        "農曆 $mStr$dStr"
    }.getOrDefault("")
}

/**
 * Image 4 right side: Apple Home 2x2 Smart Home Quick Control Grid.
 * Tap any tile to toggle ON/OFF and execute its Home Assistant / IFTTT / Shelly webhook.
 */
@Composable
fun SmartHomeWidgetCard(
    tiles: List<SmartHomeTile>,
    isNightRed: Boolean,
    onToggleTile: (SmartHomeTile) -> Unit,
    modifier: Modifier = Modifier
) {
    val gridTiles = tiles.take(4)
    val row1 = gridTiles.take(2)
    val row2 = gridTiles.drop(2).take(2)

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            row1.forEach { tile ->
                SmartHomeTileButton(
                    tile = tile,
                    isNightRed = isNightRed,
                    onClick = { onToggleTile(tile) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            row2.forEach { tile ->
                SmartHomeTileButton(
                    tile = tile,
                    isNightRed = isNightRed,
                    onClick = { onToggleTile(tile) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }
    }
}

@Composable
private fun SmartHomeTileButton(
    tile: SmartHomeTile,
    isNightRed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isOn = tile.isOn
    val bgColor = when {
        isNightRed && isOn -> Color(0xFF471212)
        isNightRed -> Color(0xFF1A0B0B)
        isOn -> Color(0xFFEAF2FF) // Bright Apple Home active tile
        else -> Color(0xFF283044) // Sleek Apple Home dark tile
    }
    val titleColor = when {
        isNightRed -> Color(0xFFFF453A)
        isOn -> Color(0xFF111827)
        else -> Color(0xF0FFFFFF)
    }
    val subColor = when {
        isNightRed -> Color(0xAAFF453A)
        isOn -> Color(0xFF4B5563)
        else -> Color(0x99FFFFFF)
    }
    val iconColor = when {
        isNightRed -> Color(0xFFFF453A)
        isOn -> when (tile.icon) {
            SmartHomeIcon.LIGHT, SmartHomeIcon.PLUG -> Color(0xFFF5B700)
            SmartHomeIcon.FAN, SmartHomeIcon.AC -> Color(0xFF0A84FF)
        }
        else -> Color(0xB3C5D1E8)
    }

    val iconVec = when (tile.icon) {
        SmartHomeIcon.LIGHT -> Icons.Rounded.Lightbulb
        SmartHomeIcon.PLUG -> Icons.Rounded.Outlet
        SmartHomeIcon.FAN -> Icons.Rounded.Air
        SmartHomeIcon.AC -> Icons.Rounded.AcUnit
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = iconVec,
                contentDescription = tile.name,
                tint = iconColor,
                modifier = Modifier.size(26.dp)
            )
            // Small status dot
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (isOn) iconColor else Color.White.copy(alpha = 0.2f))
            )
        }

        Column {
            Text(
                text = tile.room,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = subColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = tile.name,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Images 4 & 5 left side: Big Date Card ("2027年1月" + giant bold "23" + vertical coral-red "星期日").
 */
@Composable
fun BigDateWidgetCard(
    isNightRed: Boolean,
    modifier: Modifier = Modifier
) {
    val today = rememberCurrentDateTime().toLocalDate()
    val yearMonthStr = "${today.year}年${today.monthValue}月"
    val dayStr = today.dayOfMonth.toString()
    val weekdayChars = remember(today) {
        val map = arrayOf("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")
        map[(today.dayOfWeek.value - 1).coerceIn(0, 6)].toCharArray().map { it.toString() }
    }
    val topColor = if (isNightRed) Color(0x99FF453A) else Color(0xB8C7D0E8)
    val dayColor = if (isNightRed) Color(0xFFFF453A) else Color.White
    val weekColor = if (isNightRed) Color(0xFFFF453A) else Color(0xFFFF5E4D)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        val daySp = min(maxWidth.value * 0.48f, maxHeight.value * 0.58f).coerceIn(66f, 160f).sp
        val topSp = (daySp.value * 0.25f).coerceIn(18f, 32f).sp
        val weekSp = (daySp.value * 0.26f).coerceIn(18f, 34f).sp

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Clean wider YYYY年M月 header spanning above the wide day numeral + vertical weekday
            Text(
                text = yearMonthStr,
                fontSize = topSp,
                fontWeight = FontWeight.SemiBold,
                color = topColor,
                letterSpacing = 1.5.sp,
                maxLines = 1,
                modifier = Modifier.graphicsLayer(scaleX = 1.06f)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = dayStr,
                    fontSize = daySp,
                    fontWeight = FontWeight.Bold,
                    color = dayColor,
                    letterSpacing = (-2).sp,
                    lineHeight = (daySp.value * 0.94f).sp,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.graphicsLayer(
                        scaleX = 1.08f,
                        scaleY = 1.0f
                    )
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    weekdayChars.forEach { ch ->
                        Text(
                            text = ch,
                            fontSize = weekSp,
                            fontWeight = FontWeight.Bold,
                            color = weekColor,
                            lineHeight = (weekSp.value * 1.06f).sp
                        )
                    }
                }
            }
        }
    }
}

/**
 * Image 1 left side: Combined Big Date + Vertical Lunar Date + Compact Monthly Calendar with amber highlight.
 */
@Composable
fun DateLunarCalendarWidgetCard(
    isNightRed: Boolean,
    modifier: Modifier = Modifier
) {
    val today = rememberCurrentDateTime().toLocalDate()
    val weekShort = remember(today) {
        val map = arrayOf("週一", "週二", "週三", "週四", "週五", "週六", "週日")
        map[(today.dayOfWeek.value - 1).coerceIn(0, 6)]
    }
    val lunarPure = remember(today) { formatLunarDate(today).removePrefix("農曆 ").trim() }
    val yearMonth = YearMonth.of(today.year, today.month)
    val startOffset = yearMonth.atDay(1).dayOfWeek.value % 7
    val daysInMonth = yearMonth.lengthOfMonth()

    val amber = if (isNightRed) Color(0xFFFF453A) else Color(0xFFFFA500)
    val primary = if (isNightRed) Color(0xFFFF453A) else Color.White
    val dim = if (isNightRed) Color(0x70FF453A) else Color(0x6BFFFFFF)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        val compact = maxHeight < 220.dp
        val topHeaderSp = min(maxHeight.value * 0.085f, maxWidth.value * 0.11f).coerceIn(16f, 26f).sp
        val bigDaySp = min(maxHeight.value * 0.30f, maxWidth.value * 0.38f).coerceIn(54f, 108f).sp
        val lunarSp = (bigDaySp.value * 0.21f).coerceIn(11f, 18f).sp
        val calDaySp = if (compact) 9.5.sp else 11.sp
        val cellH = if (compact) 15.dp else 18.dp
        val cardWidth = min(maxWidth.value, maxHeight.value * 1.15f).coerceAtLeast(165f).dp

        Column(
            modifier = Modifier
                .width(cardWidth)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top: large 週三 4月 + giant stretched day numeral + crisp vertical lunar date
            Column {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = weekShort,
                        fontSize = topHeaderSp,
                        fontWeight = FontWeight.Bold,
                        color = amber
                    )
                    Text(
                        text = "${today.monthValue}月",
                        fontSize = topHeaderSp,
                        fontWeight = FontWeight.SemiBold,
                        color = dim
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = today.dayOfMonth.toString(),
                        fontSize = bigDaySp,
                        fontWeight = FontWeight.Bold,
                        color = primary,
                        lineHeight = (bigDaySp.value * 0.94f).sp,
                        letterSpacing = (-2).sp,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.graphicsLayer(
                            scaleX = 0.92f,
                            scaleY = 1.14f
                        )
                    )
                    if (lunarPure.isNotBlank()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            lunarPure.take(4).forEach { ch ->
                                Text(
                                    text = ch.toString(),
                                    fontSize = lunarSp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = primary.copy(alpha = 0.92f),
                                    lineHeight = (lunarSp.value * 1.06f).sp
                                )
                            }
                        }
                    }
                }
            }

            // Bottom: mini month|lunar header + Compact Monthly Calendar with Mon-Fri bright white, Sat/Sun dimmed
            Column {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 4.dp, bottom = 3.dp)
                ) {
                    Text(
                        text = "${today.monthValue}月",
                        fontSize = (calDaySp.value * 1.05f).sp,
                        fontWeight = FontWeight.Bold,
                        color = amber
                    )
                    if (lunarPure.isNotBlank()) {
                        Text(
                            text = "|  $lunarPure",
                            fontSize = (calDaySp.value * 0.95f).sp,
                            fontWeight = FontWeight.Medium,
                            color = dim
                        )
                    }
                }

                val weekdays = listOf("日", "一", "二", "三", "四", "五", "六")
                Row(modifier = Modifier.fillMaxWidth()) {
                    weekdays.forEachIndexed { idx, wd ->
                        val isWeekend = idx == 0 || idx == 6
                        Text(
                            text = wd,
                            fontSize = calDaySp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isWeekend) dim else primary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                val rows = (startOffset + daysInMonth + 6) / 7
                for (r in 0 until rows) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        for (c in 0 until 7) {
                            val d = r * 7 + c - startOffset + 1
                            val isWeekend = c == 0 || c == 6
                            Box(modifier = Modifier.weight(1f).height(cellH), contentAlignment = Alignment.Center) {
                                if (d in 1..daysInMonth) {
                                    val isToday = d == today.dayOfMonth
                                    Box(
                                        modifier = if (isToday) Modifier.size(cellH).clip(CircleShape).background(amber) else Modifier,
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = d.toString(),
                                            fontSize = calDaySp,
                                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.SemiBold,
                                            color = when {
                                                isToday -> Color.Black
                                                isWeekend -> dim
                                                else -> primary
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

