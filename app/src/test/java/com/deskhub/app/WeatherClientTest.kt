package com.deskhub.app

import com.deskhub.app.weather.WeatherClient
import com.deskhub.app.weather.WeatherConditionType
import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherClientTest {

    @Test
    fun parsesOpenMeteoForecastResponseCorrectly() {
        val sample = """
            {
              "current": {
                "temperature_2m": 29.7,
                "weather_code": 61
              },
              "daily": {
                "temperature_2m_max": [30.4],
                "temperature_2m_min": [24.8]
              }
            }
        """.trimIndent()

        val client = WeatherClient()
        val state = client.parseForecastJson("台北", sample)

        assertEquals("台北", state.city)
        assertEquals(30, state.currentTempC)
        assertEquals(30, state.maxTempC)
        assertEquals(25, state.minTempC)
        assertEquals("下雨", state.conditionLabel)
        assertEquals(WeatherConditionType.RAIN, state.conditionType)
    }
}
