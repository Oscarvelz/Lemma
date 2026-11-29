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

/** A manifest door for the assistant broadcast, in case the dynamic one is gone. */
class AssistantReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == ExpansionService.ACTION_SHOW_ASSISTANT) {
            val relay = Intent(ExpansionService.ACTION_SHOW_ASSISTANT)
            relay.setPackage(ctx.packageName)
            ctx.sendBroadcast(relay)
        }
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
}

class WatchdogWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        val prefs = Prefs(applicationContext)
        prefs.lastWatchdogAt = System.currentTimeMillis()
        CompanionService.start(applicationContext)
        val now = System.currentTimeMillis()
        // At most one repair notice every six hours: the watchdog runs every
        // 15 minutes, and a notice every run teaches the user to ignore it.
        if (!Persistence.accessibilityEnabled(applicationContext) &&
            now - prefs.lastAccessibilityAlertAt > 6 * 60 * 60 * 1000L
        ) {
            prefs.lastAccessibilityAlertAt = now
            // Nothing can turn accessibility back on but the user; leave a door.
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                val ch = android.app.NotificationChannel(
                    CompanionService.CHANNEL, "Lemma companion", android.app.NotificationManager.IMPORTANCE_LOW
                )
                nm.createNotificationChannel(ch)
            }
            val open = PendingIntent.getActivity(
                applicationContext, 9, Intent(applicationContext, SurvivalActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val n = androidx.core.app.NotificationCompat.Builder(applicationContext, CompanionService.CHANNEL)
                .setSmallIcon(R.drawable.ic_tile)
                .setContentTitle("Lemma is off")
                .setContentText("Accessibility is off, so shortcuts cannot expand. Tap to repair.")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            nm.notify(78, n)
        }
        return Result.success()
    }
}
