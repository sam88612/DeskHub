package com.deskhub.app.sensor

data class DarkRoomState(
    val isDarkSleeping: Boolean = false,
    val isScheduledSleeping: Boolean = false,
    val pendingCountdownSeconds: Int? = null
)

/**
 * Returns true when current local time (nowHour:nowMinute) falls inside [sleepTime, wakeTime).
 * Supports both overnight spans (e.g. 23:00 -> 07:00) and daytime spans (e.g. 09:00 -> 18:00).
 */
fun isWithinScheduledSleepWindow(
    nowHour: Int,
    nowMinute: Int,
    sleepHour: Int,
    sleepMinute: Int,
    wakeHour: Int,
    wakeMinute: Int
): Boolean {
    val nowTotal = nowHour * 60 + nowMinute
    val sleepTotal = sleepHour * 60 + sleepMinute
    val wakeTotal = wakeHour * 60 + wakeMinute
    if (sleepTotal == wakeTotal) return false
    return if (sleepTotal < wakeTotal) {
        nowTotal in sleepTotal until wakeTotal
    } else {
        nowTotal >= sleepTotal || nowTotal < wakeTotal
    }
}

/**
 * Pure Kotlin state machine for dark-room auto screen-off, light-return auto-wake,
 * and scheduled auto-off / auto-on timer windows.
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
        nowMs: Long,
        scheduleEnabled: Boolean = false,
        nowHour: Int = 0,
        nowMinute: Int = 0,
        sleepHour: Int = 23,
        sleepMinute: Int = 0,
        wakeHour: Int = 7,
        wakeMinute: Int = 0
    ): DarkRoomState {
        // Respect manual tap-to-wake grace period (e.g. 30 seconds) for both dark-room & scheduled sleep
        if (nowMs < manuallyWokenUntilMs) {
            darkSinceMs = null
            sleeping = false
            return DarkRoomState(isDarkSleeping = false, isScheduledSleeping = false, pendingCountdownSeconds = null)
        }

        // Scheduled auto-off / auto-on window works even without an ambient light sensor
        if (scheduleEnabled && isWithinScheduledSleepWindow(nowHour, nowMinute, sleepHour, sleepMinute, wakeHour, wakeMinute)) {
            darkSinceMs = null
            return DarkRoomState(isDarkSleeping = true, isScheduledSleeping = true, pendingCountdownSeconds = null)
        }

        if (!enabled || lux < 0f) {
            darkSinceMs = null
            sleeping = false
            return DarkRoomState(isDarkSleeping = false, isScheduledSleeping = false, pendingCountdownSeconds = null)
        }

        val effectiveWakeThreshold = maxOf(wakeThresholdLux, darkThresholdLux + 2f)
        val delayMs = darkDelaySeconds.coerceAtLeast(1) * 1000L

        if (sleeping) {
            if (wakeOnLightReturn && lux >= effectiveWakeThreshold) {
                sleeping = false
                darkSinceMs = null
                return DarkRoomState(isDarkSleeping = false, isScheduledSleeping = false, pendingCountdownSeconds = null)
            }
            return DarkRoomState(isDarkSleeping = true, isScheduledSleeping = false, pendingCountdownSeconds = null)
        }

        if (lux <= darkThresholdLux) {
            val started = darkSinceMs ?: nowMs.also { darkSinceMs = it }
            val elapsed = nowMs - started
            if (elapsed >= delayMs) {
                sleeping = true
                return DarkRoomState(isDarkSleeping = true, isScheduledSleeping = false, pendingCountdownSeconds = null)
            }
            val remainingSec = (((delayMs - elapsed) + 999L) / 1000L).toInt()
            return DarkRoomState(isDarkSleeping = false, isScheduledSleeping = false, pendingCountdownSeconds = remainingSec)
        } else {
            darkSinceMs = null
            return DarkRoomState(isDarkSleeping = false, isScheduledSleeping = false, pendingCountdownSeconds = null)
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
