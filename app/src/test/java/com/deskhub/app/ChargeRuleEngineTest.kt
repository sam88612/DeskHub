package com.deskhub.app

import com.deskhub.app.battery.ChargeCommand
import com.deskhub.app.battery.ChargeRuleEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChargeRuleEngineTest {

    @Test
    fun triggersTurnOffAtUpperThresholdAndRespectsCooldown() {
        val engine = ChargeRuleEngine(cooldownMs = 180_000L)

        // Safe mid-range -> no command
        val mid = engine.evaluate(
            enabled = true,
            levelPercent = 65,
            isCharging = true,
            temperatureCelsius = 32f,
            stopPercent = 80,
            resumePercent = 40,
            maxSafeTempCelsius = 40f,
            nowMs = 1_000L
        )
        assertEquals(ChargeCommand.NONE, mid.command)

        // Reaches 80% while charging -> turn off plug
        val stop = engine.evaluate(
            enabled = true,
            levelPercent = 80,
            isCharging = true,
            temperatureCelsius = 33f,
            stopPercent = 80,
            resumePercent = 40,
            maxSafeTempCelsius = 40f,
            nowMs = 2_000L
        )
        assertEquals(ChargeCommand.TURN_OFF_PLUG, stop.command)

        // Immediately re-evaluating while still charging should NOT spam webhook during cooldown
        val throttled = engine.evaluate(
            enabled = true,
            levelPercent = 80,
            isCharging = true,
            temperatureCelsius = 33f,
            stopPercent = 80,
            resumePercent = 40,
            maxSafeTempCelsius = 40f,
            nowMs = 30_000L
        )
        assertEquals(ChargeCommand.NONE, throttled.command)
    }

    @Test
    fun triggersTurnOnAtLowerThresholdOnlyWhenNotOverheating() {
        val engine = ChargeRuleEngine(cooldownMs = 180_000L)

        // Overheating at 38% while unplugged -> do NOT resume charging
        val hotLow = engine.evaluate(
            enabled = true,
            levelPercent = 38,
            isCharging = false,
            temperatureCelsius = 42f,
            stopPercent = 80,
            resumePercent = 40,
            maxSafeTempCelsius = 40f,
            nowMs = 1_000L
        )
        assertEquals(ChargeCommand.NONE, hotLow.command)
        assertTrue(hotLow.isOverheating)

        // Cooled down at 38% while unplugged -> turn on plug
        val coolLow = engine.evaluate(
            enabled = true,
            levelPercent = 38,
            isCharging = false,
            temperatureCelsius = 34f,
            stopPercent = 80,
            resumePercent = 40,
            maxSafeTempCelsius = 40f,
            nowMs = 5_000L
        )
        assertEquals(ChargeCommand.TURN_ON_PLUG, coolLow.command)
        assertFalse(coolLow.isOverheating)
    }

    @Test
    fun triggersEmergencyTurnOffOnThermalOverheatEvenBelowUpperPercent() {
        val engine = ChargeRuleEngine(cooldownMs = 180_000L)

        val decision = engine.evaluate(
            enabled = true,
            levelPercent = 55,
            isCharging = true,
            temperatureCelsius = 41.5f,
            stopPercent = 80,
            resumePercent = 40,
            maxSafeTempCelsius = 40f,
            nowMs = 10_000L
        )
        assertEquals(ChargeCommand.TURN_OFF_PLUG, decision.command)
        assertTrue(decision.isOverheating)
    }
}
