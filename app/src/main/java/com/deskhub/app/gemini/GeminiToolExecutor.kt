package com.deskhub.app.gemini

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import com.deskhub.app.battery.BatteryState
import com.deskhub.app.data.DisplayMode
import com.deskhub.app.sensor.LightReading
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class GeminiToolExecutor(
    private val context: Context,
    private val onSwitchDisplayMode: (DisplayMode) -> Unit,
    private val onSetSleep: (Boolean) -> Unit,
    private val getBatteryState: () -> BatteryState,
    private val getLightReading: () -> LightReading
) {
    fun execute(call: GeminiFunctionCall): Pair<String, JsonObject> {
        return when (call.name) {
            "set_alarm" -> executeSetAlarm(call.args)
            "set_timer" -> executeSetTimer(call.args)
            "switch_display_mode" -> executeSwitchMode(call.args)
            "set_screen_sleep" -> executeSetSleep(call.args)
            "get_device_status" -> executeGetStatus()
            else -> "" to buildJsonObject {
                put("status", "error")
                put("message", "Unknown tool: ${call.name}")
            }
        }
    }

    private fun executeSetAlarm(args: Map<String, String>): Pair<String, JsonObject> {
        val hour = args["hour"]?.toDoubleOrNull()?.toInt()?.coerceIn(0, 23) ?: 7
        val minute = args["minute"]?.toDoubleOrNull()?.toInt()?.coerceIn(0, 59) ?: 0
        val label = args["message"].orEmpty().ifBlank { "DeskHub 闹钟" }

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val ok = runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)

        val formattedTime = "%02d:%02d".format(hour, minute)
        return if (ok) {
            "已设闹钟 $formattedTime ($label)" to buildJsonObject {
                put("status", "ok")
                put("time", formattedTime)
                put("label", label)
            }
        } else {
            "设闹钟失败（未找到系统时钟）" to buildJsonObject {
                put("status", "error")
                put("message", "设备未安装支持 AlarmClock Intent 的系统时钟应用")
            }
        }
    }

    private fun executeSetTimer(args: Map<String, String>): Pair<String, JsonObject> {
        val seconds = args["seconds"]?.toDoubleOrNull()?.toInt()?.coerceIn(1, 86_400) ?: 60
        val label = args["message"].orEmpty().ifBlank { "DeskHub 计时器" }

        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val ok = runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)

        val mins = seconds / 60
        val remSec = seconds % 60
        val durationLabel = when {
            mins > 0 && remSec > 0 -> "${mins}分${remSec}秒"
            mins > 0 -> "${mins}分钟"
            else -> "${remSec}秒"
        }

        return if (ok) {
            "已设倒计时 $durationLabel ($label)" to buildJsonObject {
                put("status", "ok")
                put("seconds", seconds)
                put("label", label)
            }
        } else {
            "设倒计时失败" to buildJsonObject {
                put("status", "error")
                put("message", "设备不支持系统倒计时 Intent")
            }
        }
    }

    private fun executeSwitchMode(args: Map<String, String>): Pair<String, JsonObject> {
        val raw = args["mode"].orEmpty().lowercase()
        val mode = when {
            raw.contains("photo") || raw.contains("相") -> DisplayMode.PHOTO_FRAME
            raw.contains("split") || raw.contains("双") -> DisplayMode.SPLIT
            else -> DisplayMode.CLOCK
        }
        onSwitchDisplayMode(mode)
        val label = when (mode) {
            DisplayMode.CLOCK -> "电子时钟"
            DisplayMode.PHOTO_FRAME -> "电子相簿"
            DisplayMode.SPLIT -> "时钟 + 相簿双栏"
        }
        return "已切换至$label" to buildJsonObject {
            put("status", "ok")
            put("mode", mode.name)
        }
    }

    private fun executeSetSleep(args: Map<String, String>): Pair<String, JsonObject> {
        val sleep = args["sleep"]?.equals("true", ignoreCase = true) == true
        onSetSleep(sleep)
        val badge = if (sleep) "已进入息屏休眠" else "已唤醒桌面屏幕"
        return badge to buildJsonObject {
            put("status", "ok")
            put("sleeping", sleep)
        }
    }

    private fun executeGetStatus(): Pair<String, JsonObject> {
        val battery = getBatteryState()
        val light = getLightReading()
        val now = LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))
        return "已读取设备状态" to buildJsonObject {
            put("time", now)
            put("battery_percent", battery.levelPercent)
            put("is_charging", battery.isCharging)
            put("plugged_type", battery.pluggedType.label)
            put("battery_temp_celsius", battery.temperatureCelsius)
            put("ambient_lux", light.lux)
            put("has_light_sensor", light.hasSensor)
        }
    }
}
