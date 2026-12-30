package com.oscarvelz.lemma

import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Quick Settings tile: opens the Text Input Assistant over whatever app is
 * in front. The tile carries the engine's state, so it never looks alive
 * over a dead engine, and tapping it while the engine is off opens the
 * repair screen instead of broadcasting into the void.
 */
class LemmaTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        val paused = Prefs(this).enginePaused
        val on = EngineState.engineOn(this) && !paused
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = when {
                paused -> "En pausa"
                on -> "Encendido"
                else -> "Apagado: toca para reparar"
            }
        }
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (EngineState.engineOn(this) && !Prefs(this).enginePaused) {
            CompanionService.showAssistant(this)
        } else {
            val i = Intent(this, SurvivalActivity::class.java)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            @Suppress("DEPRECATION")
            startActivityAndCollapse(i)
        }
    }
}
