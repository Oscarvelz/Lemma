package com.oscarvelz.lemma

import android.service.quicksettings.TileService

/** Quick Settings tile: opens the Text Input Assistant over whatever app is in front. */
class LemmaTileService : TileService() {
    override fun onClick() {
        super.onClick()
        CompanionService.showAssistant(this)
    }
}
