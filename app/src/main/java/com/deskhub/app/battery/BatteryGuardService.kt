package com.deskhub.app.battery

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.deskhub.app.DeskHubApplication
import com.deskhub.app.MainActivity
import com.deskhub.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Optional Foreground Service that keeps battery monitoring and Smart Plug webhook automation
 * active even when the user temporarily switches out of DeskHub.
 */
class BatteryGuardService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification("DeskHub 电池守护运行中..."))

        val app = application as DeskHubApplication
        app.batteryMonitor.start()

        scope.launch {
            combine(app.batteryMonitor.state, app.settingsRepository.settingsFlow) { battery, settings ->
                battery to settings
            }.collect { (battery, settings) ->
                if (!settings.backgroundGuardServiceEnabled) {
                    stopSelf()
                    return@collect
                }
                val decision = app.chargeRuleEngine.evaluate(
                    enabled = settings.batteryGuardEnabled,
                    levelPercent = battery.levelPercent,
                    isCharging = battery.isCharging,
                    temperatureCelsius = battery.temperatureCelsius,
                    stopPercent = settings.chargeStopPercent,
                    resumePercent = settings.chargeResumePercent,
                    maxSafeTempCelsius = settings.maxSafeTempCelsius,
                    nowMs = System.currentTimeMillis()
                )
                when (decision.command) {
                    ChargeCommand.TURN_OFF_PLUG -> app.smartPlugController.triggerTurnOff(settings, decision.reason)
                    ChargeCommand.TURN_ON_PLUG -> app.smartPlugController.triggerTurnOn(settings, decision.reason)
                    ChargeCommand.NONE -> Unit
                }
                val chargeLabel = if (battery.isCharging) "充电中" else "未充电"
                val statusText = "电量 ${battery.levelPercent}% ($chargeLabel) · ${"%.1f".format(battery.temperatureCelsius)}°C · 阈值 ${settings.chargeResumePercent}%-${settings.chargeStopPercent}%"
                updateNotification(statusText)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "电池防过充守护",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "监控旧手机电量与温度，按阈值联动智能插座断电/复充"
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("DeskHub 电池守护")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(text))
    }

    companion object {
        private const val CHANNEL_ID = "deskhub_battery_guard"
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, BatteryGuardService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, BatteryGuardService::class.java))
        }
    }
}
