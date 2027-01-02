package com.deskhub.app

import com.deskhub.app.sensor.DarkRoomSleepPolicy
import com.deskhub.app.sensor.isWithinScheduledSleepWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DarkRoomSleepPolicyTest {

    @Test
    fun sleepsAfterSustainedDarkDelayAndWakesOnLightReturnWithHysteresis() {
        val policy = DarkRoomSleepPolicy()

        // Lights on (100 lux)
        val bright = policy.evaluate(
            enabled = true,
            lux = 100f,
            darkThresholdLux = 3f,
            wakeThresholdLux = 12f,
            darkDelaySeconds = 10,
            wakeOnLightReturn = true,
            nowMs = 0L
        )
        assertFalse(bright.isDarkSleeping)
        assertNull(bright.pendingCountdownSeconds)

        // Lights turned off (1 lux) -> countdown starts at 10s
        val dark0 = policy.evaluate(true, 1f, 3f, 12f, 10, true, 1_000L)
        assertFalse(dark0.isDarkSleeping)
        assertEquals(10, dark0.pendingCountdownSeconds)

        // 6 seconds later -> 4s remaining
        val dark6 = policy.evaluate(true, 1f, 3f, 12f, 10, true, 7_000L)
        assertFalse(dark6.isDarkSleeping)
        assertEquals(4, dark6.pendingCountdownSeconds)

        // 10 seconds elapsed -> enters sleep
        val dark10 = policy.evaluate(true, 1f, 3f, 12f, 10, true, 11_000L)
        assertTrue(dark10.isDarkSleeping)
        assertNull(dark10.pendingCountdownSeconds)

        // Slight flicker to 6 lux (below wake threshold 12 lux) -> stays asleep
        val flicker = policy.evaluate(true, 6f, 3f, 12f, 10, true, 12_000L)
        assertTrue(flicker.isDarkSleeping)

        // Lights turned back on (25 lux >= 12 lux) -> wakes immediately
        val woke = policy.evaluate(true, 25f, 3f, 12f, 10, true, 13_000L)
        assertFalse(woke.isDarkSleeping)
    }

    @Test
    fun manualTapToWakeRespectsGracePeriodInDarkRoom() {
        val policy = DarkRoomSleepPolicy()
        policy.forceSleep()

        policy.wakeTemporarily(nowMs = 10_000L, graceSeconds = 30)
        val duringGrace = policy.evaluate(true, 0f, 3f, 12f, 10, true, 25_000L)
        assertFalse(duringGrace.isDarkSleeping)
        assertNull(duringGrace.pendingCountdownSeconds)

        // After grace expires (40_000ms), countdown resumes
        val afterGrace = policy.evaluate(true, 0f, 3f, 12f, 10, true, 41_000L)
        assertFalse(afterGrace.isDarkSleeping)
        assertEquals(10, afterGrace.pendingCountdownSeconds)
    }

    @Test
    fun scheduledSleepSupportsOvernightAndDaytimeWindows() {
        // Overnight 23:00 -> 07:00
        assertTrue(isWithinScheduledSleepWindow(23, 0, 23, 0, 7, 0))
        assertTrue(isWithinScheduledSleepWindow(2, 30, 23, 0, 7, 0))
        assertFalse(isWithinScheduledSleepWindow(7, 0, 23, 0, 7, 0))
        assertFalse(isWithinScheduledSleepWindow(14, 0, 23, 0, 7, 0))

        // Daytime 09:30 -> 17:30
        assertTrue(isWithinScheduledSleepWindow(12, 0, 9, 30, 17, 30))
        assertFalse(isWithinScheduledSleepWindow(17, 30, 9, 30, 17, 30))

        // Policy auto-sleeps during scheduled window even when lux sensor is disabled, and wakes on tap
        val policy = DarkRoomSleepPolicy()
        val asleep = policy.evaluate(
            enabled = false, lux = -1f, darkThresholdLux = 3f, wakeThresholdLux = 12f,
            darkDelaySeconds = 10, wakeOnLightReturn = true, nowMs = 1_000L,
            scheduleEnabled = true, nowHour = 23, nowMinute = 15,
            sleepHour = 23, sleepMinute = 0, wakeHour = 7, wakeMinute = 0
        )
        assertTrue(asleep.isDarkSleeping)
        assertTrue(asleep.isScheduledSleeping)

        policy.wakeTemporarily(nowMs = 2_000L, graceSeconds = 30)
        val peeking = policy.evaluate(
            enabled = false, lux = -1f, darkThresholdLux = 3f, wakeThresholdLux = 12f,
            darkDelaySeconds = 10, wakeOnLightReturn = true, nowMs = 10_000L,
            scheduleEnabled = true, nowHour = 23, nowMinute = 15,
            sleepHour = 23, sleepMinute = 0, wakeHour = 7, wakeMinute = 0
        )
        assertFalse(peeking.isDarkSleeping)

        // Automatically wakes at 07:00
        val autoWoke = policy.evaluate(
            enabled = false, lux = -1f, darkThresholdLux = 3f, wakeThresholdLux = 12f,
            darkDelaySeconds = 10, wakeOnLightReturn = true, nowMs = 50_000L,
            scheduleEnabled = true, nowHour = 7, nowMinute = 0,
            sleepHour = 23, sleepMinute = 0, wakeHour = 7, wakeMinute = 0
        )
        assertFalse(autoWoke.isDarkSleeping)
        assertFalse(autoWoke.isScheduledSleeping)
    }
}
