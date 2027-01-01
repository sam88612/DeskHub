package com.deskhub.app.weather

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

enum class WeatherConditionType {
    CLEAR,
    PARTLY_CLOUDY,
    CLOUDY,
    FOG,
    RAIN,
    THUNDERSTORM,
    SNOW
}

data class WeatherState(
    val city: String = "台北",
    val currentTempC: Int? = null,
    val maxTempC: Int? = null,
    val minTempC: Int? = null,
    val conditionLabel: String = "載入中",
    val conditionType: WeatherConditionType = WeatherConditionType.PARTLY_CLOUDY,
    val isLoading: Boolean = false,
    val error: String? = null
)

data class CitySearchResult(
    val name: String,
    val latitude: Double,
    val longitude: Double
)

/**
 * Fetches live weather and daily high/low from Open-Meteo (free, no API key required).
 */
class WeatherClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetchWeather(
        city: String,
        latitude: Double,
        longitude: Double
    ): Result<WeatherState> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://api.open-meteo.com/v1/forecast" +
                "?latitude=$latitude&longitude=$longitude" +
                "&current=temperature_2m,weather_code" +
                "&daily=temperature_2m_max,temperature_2m_min" +
                "&timezone=auto&forecast_days=1"

            val request = Request.Builder().url(url).get().build()
            httpClient.newCall(request).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("天氣載入失敗 (HTTP ${resp.code})")
                parseForecastJson(city, raw)
            }
        }
    }

    suspend fun searchCity(query: String): Result<CitySearchResult> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = URLEncoder.encode(query.trim(), "UTF-8")
            val url = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=zh&format=json"
            val request = Request.Builder().url(url).get().build()
            httpClient.newCall(request).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("城市搜尋失敗 (HTTP ${resp.code})")
                val root = json.parseToJsonElement(raw).jsonObject
                val first = root["results"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?: error("找不到城市「$query」，請試試輸入英文或完整城市名（例如 Taipei、台中、高雄）")
                val name = first["name"]?.jsonPrimitive?.content ?: query.trim()
                val lat = first["latitude"]?.jsonPrimitive?.doubleOrNull ?: error("無效經緯度")
                val lon = first["longitude"]?.jsonPrimitive?.doubleOrNull ?: error("無效經緯度")
                CitySearchResult(name = name, latitude = lat, longitude = lon)
            }
        }
    }

    internal fun parseForecastJson(city: String, rawJson: String): WeatherState {
        val root = json.parseToJsonElement(rawJson).jsonObject
        val current = root["current"]?.jsonObject
        val daily = root["daily"]?.jsonObject

        val temp = current?.get("temperature_2m")?.jsonPrimitive?.doubleOrNull?.roundToInt()
        val wmoCode = current?.get("weather_code")?.jsonPrimitive?.intOrNull ?: 0
        val maxT = daily?.get("temperature_2m_max")?.jsonArray?.firstOrNull()?.jsonPrimitive?.doubleOrNull?.roundToInt()
        val minT = daily?.get("temperature_2m_min")?.jsonArray?.firstOrNull()?.jsonPrimitive?.doubleOrNull?.roundToInt()

        val (label, type) = mapWmoCode(wmoCode)
        return WeatherState(
            city = city,
            currentTempC = temp,
            maxTempC = maxT,
            minTempC = minT,
            conditionLabel = label,
            conditionType = type,
            isLoading = false,
            error = null
        )
    }

    companion object {
        internal fun mapWmoCode(code: Int): Pair<String, WeatherConditionType> = when (code) {
            0 -> "晴朗" to WeatherConditionType.CLEAR
            1, 2 -> "多雲時晴" to WeatherConditionType.PARTLY_CLOUDY
            3 -> "陰天" to WeatherConditionType.CLOUDY
            45, 48 -> "起霧" to WeatherConditionType.FOG
            51, 53, 55, 56, 57 -> "毛毛雨" to WeatherConditionType.RAIN
            61, 63, 65, 66, 67, 80, 81, 82 -> "下雨" to WeatherConditionType.RAIN
            71, 73, 75, 77, 85, 86 -> "降雪" to WeatherConditionType.SNOW
            95, 96, 99 -> "雷雨" to WeatherConditionType.THUNDERSTORM
            else -> "多雲" to WeatherConditionType.PARTLY_CLOUDY
        }
    }
}
