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
        Ui.explain(app, "One geometry, three dresses. The theme reaches every surface, the floating panels included.")
        for (t in Themes.ALL) {
            val active = t.id == prefs.themeId
            val host = Ui.rowCard(app)
            host.orientation = LinearLayout.HORIZONTAL
            host.gravity = android.view.Gravity.CENTER_VERTICAL
            host.minimumHeight = Ui.dp(this, 52)
            if (active) {
                // The chosen one wears the state language of the whole
                // app, blended solid: until 1.9.29 the ground was the
                // translucent tint laid over the pale card, which in
                // Ivory washed out until the active row was the
                // plainest of the three (Oscar's photo, 2026-12-22).
                // A check at the right carries the state too, so it
                // never hangs on color alone.
                val bg = android.graphics.drawable.GradientDrawable()
                bg.setColor(Ui.mix(Ui.GOLD, Ui.SUNKEN, 0.25f))
                bg.cornerRadius = Ui.dp(this, 12).toFloat()
                bg.setStroke(Ui.dp(this, 1), Ui.borderOf(Ui.GOLD))
                host.background = bg
            }
            for (c in listOf(t.bg, t.accent, t.text)) {
                val dot = View(this)
                val d = android.graphics.drawable.GradientDrawable()
                d.shape = android.graphics.drawable.GradientDrawable.OVAL
                d.setColor(c)
                // A 1dp rim, not 1px: at phone density a pixel-wide
                // rim is a hairline that vanishes, and the pale
                // swatches went with it.
                d.setStroke(Ui.dp(this, 1), t.stroke)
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
            if (active) {
                val check = android.widget.ImageView(this)
                try { check.setImageResource(R.drawable.ic_check) } catch (_: Exception) {}
                check.setColorFilter(Ui.GOLD, android.graphics.PorterDuff.Mode.SRC_IN)
                check.contentDescription = "In use"
                host.addView(check, LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)))
            }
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
        Ui.navRow(beh, "Shortest command: ${prefs.minCommandLength} ${if (prefs.minCommandLength == 1) "character" else "characters"}") {
            Ui.choose(
                this, "Shortest command",
                listOf("1 character", "2 characters"),
                selectedIndex = prefs.minCommandLength - 1
            ) { which ->
                prefs.minCommandLength = which + 1
                recreate()
            }
        }
        Ui.explain(beh, "Shorter commands do not appear or expand while you type, and cannot be created.")
        Ui.explain(
            beh,
            "Instant and the trigger can both be on: an instant phrase fires as it is typed; the trigger governs the rest."
        )

        val prev = Ui.card(root)
        Ui.sectionLabel(prev, "Preview and suggestions")
        Ui.switchRow(prev, "Show the phrase preview while typing", prefs.previewEnabled) { prefs.previewEnabled = it }
        Ui.explain(prev, "The undo offer after an insertion rides in the preview, so this switch governs it too.")
        sliderRow(
            prev, "Preview stays for", "${prefs.previewSeconds} seconds",
            min = 2, max = 12, value = prefs.previewSeconds,
            format = { "$it seconds" }
        ) { prefs.previewSeconds = it }
        Ui.switchRow(prev, "Suggest near shortcuts", prefs.suggestionsEnabled) { prefs.suggestionsEnabled = it }

        val panels = Ui.card(root)
        Ui.sectionLabel(panels, "Panels")
        Ui.explain(panels, "Panels float clear of the field, at the top or the centre. This opacity governs them all.")
        sliderRow(
            panels, "Opacity", "${prefs.overlayOpacity}%",
            min = 50, max = 100, value = prefs.overlayOpacity,
            format = { "$it%" }
        ) { prefs.overlayOpacity = it }

        val sec = Ui.card(root)
        Ui.sectionLabel(sec, "Safety")
        Ui.explain(sec, "Off is the safe choice: shortcuts never expand where a password is being typed.")
        Ui.switchRow(sec, "Work in password fields", prefs.workInPasswords) { prefs.workInPasswords = it }

        val apps = Ui.card(root)
        Ui.sectionLabel(apps, "Where Lemma works")
        whereLine = Ui.text(apps, "", 14f, Ui.MUTED)
        // The same glue as the explanations: this line describes the
        // door under it and carried no air of its own.
        (whereLine?.layoutParams as? LinearLayout.LayoutParams)?.let { it.bottomMargin = Ui.dp(this, 10) }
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
        Ui.explain(danger, "Remove every phrase, list, action and image. The settings stay. There is no undo.")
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
        Ui.explain(
            about,
            "Text expansion that stays on your phone. No account, no Internet, no ads: the app does not even hold the Internet permission.",
            airAbove = 4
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
