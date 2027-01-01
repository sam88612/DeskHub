package com.deskhub.app.battery

enum class ChargeCommand {
    NONE,
    TURN_OFF_PLUG,
    TURN_ON_PLUG
}

data class ChargeDecision(
    val command: ChargeCommand,
    val reason: String,
    val isOverheating: Boolean = false
)

/**
 * Pure Kotlin hysteresis + thermal protection rule engine for Smart Plug battery guarding.
 * Keeps battery cycling safely between [resumePercent] (e.g. 40%) and [stopPercent] (e.g. 80%)
 * and enforces a cooldown so a flaky relay or network never spams webhooks.
 */
class ChargeRuleEngine(
    private val cooldownMs: Long = 180_000L
) {
    private var lastCommand: ChargeCommand = ChargeCommand.NONE
    private var lastCommandTimestampMs: Long = 0L

    fun evaluate(
        enabled: Boolean,
        levelPercent: Int,
        isCharging: Boolean,
        temperatureCelsius: Float,
        stopPercent: Int,
        resumePercent: Int,
        maxSafeTempCelsius: Float,
        nowMs: Long
    ): ChargeDecision {
        if (!enabled || levelPercent < 0) {
            return ChargeDecision(ChargeCommand.NONE, "电池守护未启用")
        }

        val safeStop = stopPercent.coerceIn(50, 95)
        val safeResume = resumePercent.coerceIn(15, safeStop - 10)
        val overheating = temperatureCelsius >= maxSafeTempCelsius && temperatureCelsius > 0f

        // Priority 1: Emergency thermal cut-off if battery overheats while charging
        if (overheating && isCharging) {
            if (canFire(ChargeCommand.TURN_OFF_PLUG, nowMs)) {
                markFired(ChargeCommand.TURN_OFF_PLUG, nowMs)
                return ChargeDecision(
                    command = ChargeCommand.TURN_OFF_PLUG,
                    reason = "电池温度过高 (${"%.1f".format(temperatureCelsius)}°C ≥ ${"%.1f".format(maxSafeTempCelsius)}°C)，立即断电保护",
                    isOverheating = true
                )
            }
            return ChargeDecision(ChargeCommand.NONE, "高温保护冷却中", isOverheating = true)
        }

        // Priority 2: Upper threshold reached while charging -> cut smart plug power
        if (levelPercent >= safeStop && isCharging) {
            if (canFire(ChargeCommand.TURN_OFF_PLUG, nowMs)) {
                markFired(ChargeCommand.TURN_OFF_PLUG, nowMs)
                return ChargeDecision(
                    command = ChargeCommand.TURN_OFF_PLUG,
                    reason = "电量已达 ${levelPercent}%（上限 ${safeStop}%），自动触发智能插座断电",
                    isOverheating = overheating
                )
            }
            return ChargeDecision(ChargeCommand.NONE, "已达充电上限，等待插座断电", isOverheating = overheating)
        }

        // Priority 3: Lower threshold reached while discharging (and temperature is safe) -> resume smart plug power
        if (levelPercent <= safeResume && !isCharging && !overheating) {
            if (canFire(ChargeCommand.TURN_ON_PLUG, nowMs)) {
                markFired(ChargeCommand.TURN_ON_PLUG, nowMs)
                return ChargeDecision(
                    command = ChargeCommand.TURN_ON_PLUG,
                    reason = "电量降至 ${levelPercent}%（下限 ${safeResume}%），自动触发智能插座通电",
                    isOverheating = false
                )
            }
            return ChargeDecision(ChargeCommand.NONE, "电量低于下限，等待插座通电", isOverheating = false)
        }

        // When state confirms the previous command took effect, allow future opposing transitions immediately
        if (lastCommand == ChargeCommand.TURN_OFF_PLUG && !isCharging) {
            lastCommand = ChargeCommand.NONE
        } else if (lastCommand == ChargeCommand.TURN_ON_PLUG && isCharging) {
            lastCommand = ChargeCommand.NONE
        }

        return ChargeDecision(
            command = ChargeCommand.NONE,
            reason = if (overheating) "电池温度偏高 (${"%.1f".format(temperatureCelsius)}°C)" else "电量处于安全区间 (${safeResume}%-${safeStop}%)",
            isOverheating = overheating
        )
    }

    fun reset() {
        lastCommand = ChargeCommand.NONE
        lastCommandTimestampMs = 0L
    }

    private fun canFire(command: ChargeCommand, nowMs: Long): Boolean {
        if (lastCommand != command) return true
        return (nowMs - lastCommandTimestampMs) >= cooldownMs
    }

    private fun markFired(command: ChargeCommand, nowMs: Long) {
        lastCommand = command
        lastCommandTimestampMs = nowMs
    }
}
