package com.oscarvelz.lemma

import android.content.Context

/**
 * The one truth about whether the engine is connected, kept in process
 * memory and nowhere else.
 *
 * Until 1.5.2 this was a boolean in SharedPreferences, written true when
 * the service connected and false when it was destroyed. Process death
 * (the battery killers this app exists to survive) never runs onDestroy,
 * so the flag stayed true over a dead engine and the repair screens
 * certified a corpse; a rebind could also write false last over a live
 * engine. A value that lives in the process cannot lie either way: if
 * the process died, the flag died with it, which is exactly the truth.
 */
object EngineState {
    @Volatile var connected: Boolean = false
        private set
    @Volatile var connectedAt: Long = 0
        private set

    fun onConnected(now: Long) {
        connected = true
        connectedAt = now
    }

    fun onDisconnected() {
        connected = false
    }

    /** A real Lemma screen is in front (LemmaApp feeds this from
     *  the activity lifecycle). Lemma's own overlay windows do not
     *  count: they are furniture over other apps, not Lemma coming
     *  forward. */
    @Volatile var uiForeground: Boolean = false

    /** The engine can work: the setting is on AND the service is bound. */
    fun engineOn(ctx: Context): Boolean =
        connected && Persistence.accessibilityEnabled(ctx)
}
