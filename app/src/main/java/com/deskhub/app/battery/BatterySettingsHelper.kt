package com.deskhub.app.battery

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * Opens Android system battery / charging protection settings across common OEMs
 * (Samsung Protect Battery, Pixel Charging Optimization, generic AOSP Battery Settings).
 */
object BatterySettingsHelper {

    fun openSystemBatteryProtection(context: Context): String {
        val candidates = listOf(
            // Samsung Device Care -> Battery -> Battery protection
            Intent().apply {
                component = ComponentName(
                    "com.samsung.android.lool",
                    "com.samsung.android.sm.battery.ui.BatteryActivity"
                )
            },
            // Generic Android Battery Usage / Charging Optimization screen
            Intent(Intent.ACTION_POWER_USAGE_SUMMARY),
            // Fallback: Battery Saver settings
            Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS),
            // Final fallback: Main Settings
            Intent(Settings.ACTION_SETTINGS)
        )

        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolved = intent.resolveActivity(context.packageManager)
            if (resolved != null) {
                runCatching {
                    context.startActivity(intent)
                    return "已打开系统电池设置，请在其中寻找「充电优化 / 保护电池 / 限制充电至 80%」"
                }
            }
        }
        return "无法直接跳转，请手动打开系统「设置 → 电池」查看充电上限选项"
    }
}
