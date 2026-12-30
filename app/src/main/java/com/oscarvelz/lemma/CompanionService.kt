package com.oscarvelz.lemma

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
import androidx.core.content.ContextCompat

/**
 * The companion. Its only job is to keep this process alive so the expansion
 * engine is there when Oscar types, and to carry the door to the assistant.
 */
class CompanionService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIF_ID, buildNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SHOW_ASSISTANT -> {
                // A door that broadcasts into a dead engine fails silently
                // exactly when the user needs help. When the engine is off,
                // the door leads to the repair screen instead. Paused is
                // the owner's own off: the door leads home, where the
                // switch that resumes it lives.
                if (EngineState.engineOn(this) && !Prefs(this).enginePaused) sendAssistantBroadcast()
                else {
                    val i = Intent(
                        this,
                        if (Prefs(this).enginePaused) MainActivity::class.java else SurvivalActivity::class.java
                    )
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(i)
                }
            }
            ACTION_OPEN_SURVIVAL -> {
                val i = Intent(this, SurvivalActivity::class.java)
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(i)
            }
        }
        // The notice re-reads the engine state on every start, so what it
        // says tracks the truth instead of the moment the service was born.
        try {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID, buildNotification())
        } catch (_: Exception) {}
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        Persistence.scheduleRestart(this)
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        Persistence.scheduleRestart(this)
        super.onDestroy()
    }

    private fun sendAssistantBroadcast() {
        val i = Intent(ExpansionService.ACTION_SHOW_ASSISTANT)
        i.setPackage(packageName)
        sendBroadcast(i)
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(CHANNEL, "Compañero de Lemma", NotificationManager.IMPORTANCE_LOW)
            ch.description = "Mantiene vivo el motor de expansión"
            nm.createNotificationChannel(ch)
        }
        val openApp = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val assistant = PendingIntent.getService(
            this, 2, Intent(this, CompanionService::class.java).setAction(ACTION_SHOW_ASSISTANT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val survival = PendingIntent.getService(
            this, 3, Intent(this, CompanionService::class.java).setAction(ACTION_OPEN_SURVIVAL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val paused = Prefs(this).enginePaused
        val on = EngineState.engineOn(this) && !paused
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(
                when {
                    paused -> "Lemma está en pausa"
                    on -> "Lemma está activo"
                    else -> "Lemma está apagado"
                }
            )
            .setContentText(
                when {
                    paused -> "Enciéndelo desde las puertas de Lemma, en la esquina superior derecha."
                    on -> "Escribe un atajo y se expande."
                    else -> "El motor está apagado. Toca para reparar."
                }
            )
            .setContentIntent(openApp)
            .setOngoing(true)
            .addAction(0, "Asistente", assistant)
            .addAction(0, "Supervivencia", survival)
            .build()
    }

    companion object {
        const val CHANNEL = "lemma_companion"
        const val NOTIF_ID = 77
        const val ACTION_SHOW_ASSISTANT = "com.oscarvelz.lemma.UI_SHOW_ASSISTANT"
        const val ACTION_OPEN_SURVIVAL = "com.oscarvelz.lemma.UI_OPEN_SURVIVAL"

        /**
         * The single door every restart path walks through. On Android 12+
         * the platform can refuse a foreground start from the background;
         * until 1.6 that refusal threw out of receivers and workers and
         * the restart simply never happened, silently. Now it is caught
         * here and counted, where Survival can confess it.
         */
        fun start(ctx: Context) {
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, CompanionService::class.java))
            } catch (_: Exception) {
                try { Prefs(ctx).noteRestartFailure() } catch (_: Exception) {}
            }
        }

        fun showAssistant(ctx: Context) {
            try {
                val i = Intent(ctx, CompanionService::class.java).setAction(ACTION_SHOW_ASSISTANT)
                ContextCompat.startForegroundService(ctx, i)
            } catch (_: Exception) {
                try { Prefs(ctx).noteRestartFailure() } catch (_: Exception) {}
            }
        }
    }
}
