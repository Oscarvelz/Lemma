package com.oscarvelz.lemma

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.SeekBar

class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        val root = Ui.root(this)
        Ui.title(root, "Settings")
        Ui.subtitle(root, "How expansion behaves everywhere. Each phrase can override these for itself.")

        val beh = Ui.card(root)
        Ui.text(beh, "Expansion", 16f, Ui.GOLD, bold = true)
        Ui.switchRow(beh, "Expand with space or punctuation", prefs.expandOnTrigger) { prefs.expandOnTrigger = it }
        Ui.switchRow(beh, "Append a space after the phrase", prefs.appendSpace) { prefs.appendSpace = it }
        Ui.switchRow(beh, "Smart case (ty / Ty / TY)", prefs.smartCase) { prefs.smartCase = it }
        Ui.switchRow(beh, "Expand instantly, no trigger", prefs.instantDefault) { prefs.instantDefault = it }
        Ui.switchRow(beh, "Expand inside words", prefs.withinWords) { prefs.withinWords = it }
        Ui.switchRow(beh, "Backspace right after undoes", prefs.undoOnBackspace) { prefs.undoOnBackspace = it }

        val prev = Ui.card(root)
        Ui.text(prev, "Preview and suggestions", 16f, Ui.GOLD, bold = true)
        Ui.switchRow(prev, "Show the phrase preview while typing", prefs.previewEnabled) { prefs.previewEnabled = it }
        Ui.text(prev, "Preview stays for ${prefs.previewSeconds} seconds", 14f)
        val seek = SeekBar(this)
        seek.max = 12
        seek.progress = prefs.previewSeconds
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, v: Int, fromUser: Boolean) {
                if (v >= 2) prefs.previewSeconds = v
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        prev.addView(seek)
        Ui.switchRow(prev, "Suggest near shortcuts", prefs.suggestionsEnabled) { prefs.suggestionsEnabled = it }

        val apps = Ui.card(root)
        Ui.text(apps, "Where Lemma works", 16f, Ui.GOLD, bold = true)
        Ui.text(
            apps,
            if (prefs.filterMode == 0) "Everywhere except the apps you exclude."
            else "Only in the apps you choose.",
            14f, Ui.MUTED
        )
        Ui.button(apps, "Choose the apps") { startActivity(Intent(this, AppFilterActivity::class.java)) }
    }
}
