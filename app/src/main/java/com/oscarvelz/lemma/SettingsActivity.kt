package com.oscarvelz.lemma

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var db: LemmaDb
    private var whereLine: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.boot(this)
        prefs = Prefs(this)
        db = LemmaDb(this)
        val root = Ui.root(this)
        Ui.title(root, "Settings")
        Ui.subtitle(root, "How expansion behaves everywhere. Each phrase can override these for itself.")

        val app = Ui.card(root)
        Ui.sectionLabel(app, "Appearance")
        Ui.text(app, "One geometry, three dresses. The theme reaches every surface, the floating panels included.", 13f, Ui.MUTED)
        for (t in Themes.ALL) {
            val active = t.id == prefs.themeId
            val host = Ui.rowCard(app)
            host.orientation = LinearLayout.HORIZONTAL
            host.gravity = android.view.Gravity.CENTER_VERTICAL
            host.minimumHeight = Ui.dp(this, 52)
            if (active) {
                // The chosen one wears the state language of the whole app:
                // tint ground, accent border. Not a whispered caption.
                val bg = android.graphics.drawable.GradientDrawable()
                bg.setColor(Ui.GOLD_TINT)
                bg.cornerRadius = Ui.dp(this, 12).toFloat()
                bg.setStroke(1, Ui.borderOf(Ui.GOLD))
                host.background = bg
            }
            for (c in listOf(t.bg, t.accent, t.text)) {
                val dot = View(this)
                val d = android.graphics.drawable.GradientDrawable()
                d.shape = android.graphics.drawable.GradientDrawable.OVAL
                d.setColor(c)
                d.setStroke(1, t.stroke)
                dot.background = d
                val dlp = LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18))
                dlp.rightMargin = Ui.dp(this, 6)
                host.addView(dot, dlp)
            }
            val name = TextView(this)
            name.text = t.name
            name.textSize = 15f
            name.setTextColor(Ui.TEXT)
            name.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            host.addView(name)
            Ui.pressable(host)
            host.setOnClickListener {
                if (prefs.themeId != t.id) { prefs.themeId = t.id; recreate() }
            }
        }

        val beh = Ui.card(root)
        Ui.sectionLabel(beh, "Expansion")
        Ui.switchRow(beh, "Expand with space or punctuation", prefs.expandOnTrigger) { prefs.expandOnTrigger = it }
        Ui.switchRow(beh, "Append a space after the phrase", prefs.appendSpace) { prefs.appendSpace = it }
        Ui.switchRow(beh, "Smart case (ty / Ty / TY)", prefs.smartCase) { prefs.smartCase = it }
        Ui.switchRow(beh, "Expand instantly, no trigger", prefs.instantDefault) { prefs.instantDefault = it }
        Ui.switchRow(beh, "Expand inside words", prefs.withinWords) { prefs.withinWords = it }
        Ui.switchRow(beh, "Backspace right after undoes", prefs.undoOnBackspace) { prefs.undoOnBackspace = it }
        Ui.text(
            beh,
            "Instant and the trigger can both be on: a phrase set to expand instantly fires the moment it is typed, and the trigger governs the rest.",
            13f, Ui.MUTED
        )

        val prev = Ui.card(root)
        Ui.sectionLabel(prev, "Preview and suggestions")
        Ui.switchRow(prev, "Show the phrase preview while typing", prefs.previewEnabled) { prefs.previewEnabled = it }
        Ui.text(prev, "The undo offer after an insertion rides in the preview, so this switch governs it too.", 13f, Ui.MUTED)
        sliderRow(
            prev, "Preview stays for", "${prefs.previewSeconds} seconds",
            min = 2, max = 12, value = prefs.previewSeconds,
            format = { "$it seconds" }
        ) { prefs.previewSeconds = it }
        Ui.switchRow(prev, "Suggest near shortcuts", prefs.suggestionsEnabled) { prefs.suggestionsEnabled = it }

        val panels = Ui.card(root)
        Ui.sectionLabel(panels, "Panels")
        Ui.text(panels, "Position and opacity apply to every floating panel: the preview, the chooser and the assistant.", 13f, Ui.MUTED)
        sliderRow(
            panels, "Opacity", "${prefs.overlayOpacity}%",
            min = 50, max = 100, value = prefs.overlayOpacity,
            format = { "$it%" }
        ) { prefs.overlayOpacity = it }
        val posRow = Ui.rowCard(panels)
        posRow.orientation = LinearLayout.HORIZONTAL
        posRow.gravity = android.view.Gravity.CENTER_VERTICAL
        posRow.minimumHeight = Ui.dp(this, 52)
        val posLabel = TextView(this)
        posLabel.text = "Position"
        posLabel.textSize = 15f
        posLabel.setTextColor(Ui.TEXT)
        posLabel.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        posRow.addView(posLabel)
        val posNames = listOf("Next to the text field", "Middle of the screen", "Near the top")
        val posValue = TextView(this)
        posValue.text = posNames[prefs.overlayPosition.coerceIn(0, 2)]
        posValue.textSize = 15f
        posValue.setTextColor(Ui.GOLD)
        posRow.addView(posValue)
        Ui.pressable(posRow)
        posRow.setOnClickListener {
            Ui.choose(this, "Panel position", posNames, selectedIndex = prefs.overlayPosition.coerceIn(0, 2)) { which ->
                prefs.overlayPosition = which
                posValue.text = posNames[which]
            }
        }

        val sec = Ui.card(root)
        Ui.sectionLabel(sec, "Safety")
        Ui.text(sec, "Off is the safe choice: shortcuts never expand where a password is being typed.", 13f, Ui.MUTED)
        Ui.switchRow(sec, "Work in password fields", prefs.workInPasswords) { prefs.workInPasswords = it }

        val apps = Ui.card(root)
        Ui.sectionLabel(apps, "Where Lemma works")
        whereLine = Ui.text(apps, "", 14f, Ui.MUTED)
        Ui.navRow(apps, "Choose the apps") { startActivity(Intent(this, AppFilterActivity::class.java)) }

        val library = Ui.card(root)
        Ui.sectionLabel(library, "Library")
        Ui.valueRow(library, "Shortcuts saved", db.count().toString())
        Ui.valueRow(library, "Saved clipboard copies", prefs.clipHistory().size.toString())
        Ui.navRow(library, "Sort the library automatically") {
            val unsorted = db.allPhrases().count { it.category.isEmpty() }
            if (unsorted == 0) {
                Ui.inform(this, "Sort the library", "Everything already has a category.")
            } else {
                val (sorted, left) = AutoSort.sortLibrary(prefs, db)
                Ui.inform(
                    this, "Sort the library",
                    "Sorted $sorted of $unsorted." +
                        (if (left > 0) " $left had no clear category and were left as they are." else "") +
                        " The sorter learned from the categories already in the book, and it learns from every category you set by hand."
                )
                recreate()
            }
        }
        Ui.navRow(library, "Clear the saved clipboard copies") {
            prefs.clearClips()
            recreate()
        }
        val danger = Ui.card(root, gapBefore = 12)
        Ui.sectionLabel(danger, "Danger", Ui.RED_SOFT)
        Ui.text(danger, "Remove every phrase, list, action and image. The settings stay. There is no undo.", 13f, Ui.MUTED)
        Ui.dangerButton(danger, "Remove all of them") {
            val n = db.count()
            Ui.confirm(
                this, "Remove all $n shortcuts?",
                "Phrases, lists, actions and images, all of them. This cannot be undone.",
                confirmLabel = "Remove all", danger = true
            ) {
                for (p in db.allPhrases()) if (p.kind == 3) Images.delete(this, p.phrase)
                db.deleteAll()
                Toast.makeText(this, "The library is empty.", Toast.LENGTH_SHORT).show()
                recreate()
            }
        }

        val about = Ui.card(root)
        Ui.sectionLabel(about, "About")
        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: ""
        } catch (_: Exception) { "" }
        Ui.text(about, "Lemma $version", 15f, Ui.TEXT, bold = true)
        Ui.text(
            about,
            "Text expansion that stays on your phone. No account, no Internet, no ads: the app does not even hold the Internet permission.",
            13f, Ui.MUTED
        )
    }

    override fun onResume() {
        super.onResume()
        Ui.ensureTheme(this)
        // This line describes a choice made on another screen; it is drawn
        // on resume, so it can never describe the previous mode.
        whereLine?.text = if (prefs.filterMode == 0) {
            "Everywhere except the apps you exclude."
        } else {
            "Only in the apps you choose."
        }
    }

    /** Label and value on one line, the slider under them, one row-card. */
    private fun sliderRow(
        parent: LinearLayout, label: String, initialValue: String,
        min: Int, max: Int, value: Int,
        format: (Int) -> String, onChange: (Int) -> Unit
    ) {
        val host = Ui.rowCard(parent)
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        val l = TextView(this)
        l.text = label
        l.textSize = 15f
        l.setTextColor(Ui.TEXT)
        l.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        head.addView(l)
        val v = TextView(this)
        v.text = initialValue
        v.textSize = 15f
        v.setTextColor(Ui.GOLD)
        head.addView(v)
        host.addView(head)
        val seek = SeekBar(this)
        seek.max = max - min
        seek.progress = value.coerceIn(min, max) - min
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val real = progress + min
                v.text = format(real)
                onChange(real)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        seek.progressTintList = ColorStateList.valueOf(Ui.GOLD)
        seek.thumbTintList = ColorStateList.valueOf(Ui.GOLD)
        host.addView(seek)
        val ends = LinearLayout(this)
        ends.orientation = LinearLayout.HORIZONTAL
        val lo = TextView(this)
        lo.text = format(min)
        lo.textSize = 11f
        lo.setTextColor(Ui.MUTED)
        lo.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        ends.addView(lo)
        val hi = TextView(this)
        hi.text = format(max)
        hi.textSize = 11f
        hi.setTextColor(Ui.MUTED)
        ends.addView(hi)
        host.addView(ends)
    }
}
