package com.deskhub.app.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LightReading(
    val hasSensor: Boolean = false,
    val lux: Float = -1f,
    val timestampMs: Long = 0L
)

class AmbientLightMonitor(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val lightSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)

    private val _reading = MutableStateFlow(LightReading(hasSensor = lightSensor != null))
    val reading: StateFlow<LightReading> = _reading.asStateFlow()

    private var active = false

    fun start() {
        if (active || lightSensor == null) return
        sensorManager.registerListener(this, lightSensor, SensorManager.SENSOR_DELAY_NORMAL)
        active = true
    }

    fun stop() {
        if (!active) return
        sensorManager.unregisterListener(this)
        active = false
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || event.sensor.type != Sensor.TYPE_LIGHT) return
        val lux = event.values.firstOrNull() ?: return
        _reading.value = LightReading(
            hasSensor = true,
            lux = lux,
            timestampMs = System.currentTimeMillis()
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
