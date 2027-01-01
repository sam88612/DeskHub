package com.deskhub.app.sensor

data class DarkRoomState(
    val isDarkSleeping: Boolean = false,
    val pendingCountdownSeconds: Int? = null
)

/**
 * Pure Kotlin state machine for dark-room auto screen-off and light-return auto-wake.
 * Uses hysteresis (darkThreshold vs wakeThreshold) + sustained dark delay so passing shadows
 * never trigger false sleep, and turning room lights back on reliably wakes the display.
 */
class DarkRoomSleepPolicy {
    private var darkSinceMs: Long? = null
    private var sleeping: Boolean = false
    private var manuallyWokenUntilMs: Long = 0L

    fun evaluate(
        enabled: Boolean,
        lux: Float,
        darkThresholdLux: Float,
        wakeThresholdLux: Float,
        darkDelaySeconds: Int,
        wakeOnLightReturn: Boolean,
        nowMs: Long
    ): DarkRoomState {
        if (!enabled || lux < 0f) {
            darkSinceMs = null
            sleeping = false
            return DarkRoomState(isDarkSleeping = false, pendingCountdownSeconds = null)
        }

        // Respect manual tap-to-wake grace period (e.g. 30 seconds in a dark room)
        if (nowMs < manuallyWokenUntilMs) {
            darkSinceMs = null
            sleeping = false
            return DarkRoomState(isDarkSleeping = false, pendingCountdownSeconds = null)
        }

        val effectiveWakeThreshold = maxOf(wakeThresholdLux, darkThresholdLux + 2f)
        val delayMs = darkDelaySeconds.coerceAtLeast(1) * 1000L

        if (sleeping) {
            if (wakeOnLightReturn && lux >= effectiveWakeThreshold) {
                sleeping = false
                darkSinceMs = null
                return DarkRoomState(isDarkSleeping = false, pendingCountdownSeconds = null)
            }
            return DarkRoomState(isDarkSleeping = true, pendingCountdownSeconds = null)
        }

        if (lux <= darkThresholdLux) {
            val started = darkSinceMs ?: nowMs.also { darkSinceMs = it }
            val elapsed = nowMs - started
            if (elapsed >= delayMs) {
                sleeping = true
                return DarkRoomState(isDarkSleeping = true, pendingCountdownSeconds = null)
            }
            val remainingSec = (((delayMs - elapsed) + 999L) / 1000L).toInt()
            return DarkRoomState(isDarkSleeping = false, pendingCountdownSeconds = remainingSec)
        } else {
            darkSinceMs = null
            return DarkRoomState(isDarkSleeping = false, pendingCountdownSeconds = null)
        }
    }

    fun wakeTemporarily(nowMs: Long, graceSeconds: Int = 30) {
        sleeping = false
        darkSinceMs = null
        manuallyWokenUntilMs = nowMs + graceSeconds * 1000L
    }

    fun forceSleep() {
        sleeping = true
        darkSinceMs = null
        manuallyWokenUntilMs = 0L
    }

    fun reset() {
        sleeping = false
        darkSinceMs = null
        manuallyWokenUntilMs = 0L
    }
}
