package com.oscarvelz.lemma

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** After a reboot or an update, re-arm everything. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        CompanionService.start(ctx)
        Persistence.armWatchdog(ctx)
    }
}

/** Receives the restart alarm set when a service is destroyed or swiped away. */
class RestartReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        CompanionService.start(ctx)
    }
}

object Persistence {
    /** Ask Android to restart the companion in about a second. */
    fun scheduleRestart(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(
            ctx, 71, Intent(ctx, RestartReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 1000, pi)
        } catch (_: SecurityException) {
            am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 1000, pi)
        }
    }

    /** Every 15 minutes (the Android minimum) the watchdog checks the engine. */
    fun armWatchdog(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<WatchdogWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("lemma_watchdog", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun accessibilityEnabled(ctx: Context): Boolean {
        val expected = ctx.packageName + "/" + ExpansionService::class.java.name
        val enabled = Settings.Secure.getString(
            ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    const val ALERT_CHANNEL = "lemma_alerts"

    /**
     * The repair notice, on its own channel at default importance. Until
     * 1.6 it rode the companion's low-importance channel, where the shade
     * can keep it silent forever: the one notice that exists to be seen
     * was posted where it could be missed by design.
     */
    fun postRepairAlert(ctx: Context, title: String, text: String) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            val ch = android.app.NotificationChannel(
                ALERT_CHANNEL, "Avisos de reparación de Lemma", android.app.NotificationManager.IMPORTANCE_DEFAULT
            )
            ch.description = "Te avisa cuando Lemma se detiene y cómo repararlo"
            nm.createNotificationChannel(ch)
        }
        val open = PendingIntent.getActivity(
            ctx, 9, Intent(ctx, SurvivalActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = androidx.core.app.NotificationCompat.Builder(ctx, ALERT_CHANNEL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { nm.notify(78, n) } catch (_: Exception) {}
    }
}

class WatchdogWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        val prefs = Prefs(applicationContext)
        prefs.lastWatchdogAt = System.currentTimeMillis()
        CompanionService.start(applicationContext)
        val now = System.currentTimeMillis()
        // At most one repair notice every six hours: the watchdog runs every
        // 15 minutes, and a notice every run teaches the user to ignore it.
        if (now - prefs.lastAccessibilityAlertAt <= 6 * 60 * 60 * 1000L) return Result.success()
        val a11y = Persistence.accessibilityEnabled(applicationContext)
        when {
            // The switch itself is off: only the user can turn it back on.
            !a11y -> {
                prefs.lastAccessibilityAlertAt = now
                Persistence.postRepairAlert(
                    applicationContext, "Lemma está apagado",
                    "La accesibilidad está apagada y los atajos no pueden expandirse. Toca para reparar."
                )
            }
            // The common death, and until 1.6 the invisible one: the switch
            // is still on in Settings, but the system unbound the service
            // (the battery killers do exactly this) and nothing noticed.
            // EngineState lives in this process; if the service were bound,
            // it would be set.
            !EngineState.connected -> {
                prefs.lastAccessibilityAlertAt = now
                Persistence.postRepairAlert(
                    applicationContext, "Lemma se detuvo",
                    "El motor ya no está conectado, aunque el interruptor está encendido. Toca para reparar."
                )
            }
        }
        return Result.success()
    }
}
