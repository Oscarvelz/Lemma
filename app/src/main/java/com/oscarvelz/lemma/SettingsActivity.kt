package com.oscarvelz.lemma

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.SeekBar
import android.widget.Spinner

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
        val secondsLabel = Ui.text(prev, "Preview stays for ${prefs.previewSeconds} seconds", 14f)
        val seek = SeekBar(this)
        seek.max = 12
        seek.progress = prefs.previewSeconds
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, v: Int, fromUser: Boolean) {
                val value = if (v < 2) 2 else v
                if (v < 2) sb?.progress = 2
                prefs.previewSeconds = value
                secondsLabel.text = "Preview stays for $value seconds"
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        prev.addView(seek)
        Ui.switchRow(prev, "Suggest near shortcuts", prefs.suggestionsEnabled) { prefs.suggestionsEnabled = it }

        val overlay = Ui.card(root)
        Ui.text(overlay, "Overlay", 16f, Ui.GOLD, bold = true)
        val opacityLabel = Ui.text(overlay, "Opacity: ${prefs.overlayOpacity}%", 14f)
        val opacity = SeekBar(this)
        opacity.max = 50
        opacity.progress = prefs.overlayOpacity.coerceIn(50, 100) - 50
        opacity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, v: Int, fromUser: Boolean) {
                val value = v + 50
                prefs.overlayOpacity = value
                opacityLabel.text = "Opacity: $value%"
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        overlay.addView(opacity)
        Ui.text(overlay, "Position", 13f, Ui.MUTED)
        val positions = Spinner(this)
        positions.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            listOf("Next to the text field", "Middle of the screen", "Near the top")
        )
        positions.setBackgroundColor(Ui.CARD)
        positions.setSelection(prefs.overlayPosition.coerceIn(0, 2))
        positions.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                prefs.overlayPosition = pos
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        overlay.addView(positions)

        val sec = Ui.card(root)
        Ui.text(sec, "Safety", 16f, Ui.GOLD, bold = true)
        Ui.text(sec, "Off is the safe choice: shortcuts never expand where a password is being typed.", 13f, Ui.MUTED)
        Ui.switchRow(sec, "Work in password fields", prefs.workInPasswords) { prefs.workInPasswords = it }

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
