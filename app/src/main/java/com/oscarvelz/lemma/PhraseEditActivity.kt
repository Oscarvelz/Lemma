package com.oscarvelz.lemma

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class PhraseEditActivity : Activity() {

    private lateinit var db: LemmaDb
    private var editingId: Long = 0

    private lateinit var shortcutField: EditText
    private lateinit var phraseField: EditText
    private lateinit var noteField: EditText
    private lateinit var itemsField: EditText
    private lateinit var kindSpinner: Spinner
    private lateinit var pinnedSwitch: Switch
    private lateinit var phraseCard: LinearLayout
    private lateinit var itemsCard: LinearLayout
    private var pinned: Boolean = false
    private var loadedUseCount: Long = 0
    private var loadedLastUsed: Long = 0

    // Per-phrase overrides: -1 follow global, 0 off, 1 on.
    private val overrideVals = HashMap<String, Int>()
    private val overrideValueViews = HashMap<String, TextView>()
    private lateinit var overridesBox: LinearLayout
    private lateinit var overridesSummary: LinearLayout

    private val overrideLabels = listOf(
        "smart" to "Smart case",
        "space" to "Append space",
        "trigger" to "Expand with space / punctuation",
        "instant" to "Expand instantly",
        "within" to "Expand inside words",
        "undo" to "Backspace undoes"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.boot(this)
        db = LemmaDb(this)
        editingId = intent.getLongExtra("id", 0)
        buildUi()
        if (editingId != 0L) loadExisting()
        else intent.getStringExtra("prefill_phrase")?.let { phraseField.setText(it) }
    }

    /** One labelled choice in its own row-card: label left, choice right. */
    private fun labeledSpinner(parent: LinearLayout, label: String, options: List<String>): Spinner {
        val rowLay = Ui.rowCard(parent)
        rowLay.orientation = LinearLayout.HORIZONTAL
        rowLay.gravity = android.view.Gravity.CENTER_VERTICAL
        val tv = TextView(this)
        tv.text = label
        tv.textSize = 14f
        tv.setTextColor(Ui.TEXT)
        tv.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        rowLay.addView(tv)
        val sp = Spinner(this)
        sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, options)
        sp.setBackgroundColor(Ui.SUNKEN)
        rowLay.addView(sp)
        return sp
    }

    private fun buildUi() {
        val screen = Ui.pinnedScreen(this)
        val root = screen.column
        Ui.title(root, if (editingId == 0L) "New phrase" else "Edit phrase")
        Ui.subtitle(root, "The shortcut is the small word. The phrase is what Lemma writes.")

        val main = Ui.card(root)
        Ui.sectionLabel(main, "The phrase")
        shortcutField = Ui.field(main, "Shortcut, e.g. ty")
        kindSpinner = labeledSpinner(main, "Kind", listOf("Phrase", "List of phrases"))
        kindSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, pos: Int, id: Long) {
                applyKindVisibility(pos)
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }
        Ui.navRow(main, "Switch to an action instead") {
            val i = Intent(this, ActionEditActivity::class.java)
            i.putExtra("prefill_shortcut", shortcutField.text.toString().trim())
            startActivity(i)
            finish()
        }
        noteField = Ui.field(main, "Note (optional)")
        pinnedSwitch = Ui.switchRow(main, "Pin to the top of every list", false) { pinned = it }

        phraseCard = Ui.card(root)
        Ui.sectionLabel(phraseCard, "Phrase text")
        phraseField = Ui.field(phraseCard, "Phrase — the full text", multi = true)

        itemsCard = Ui.card(root)
        Ui.sectionLabel(itemsCard, "List items")
        Ui.text(itemsCard, "One per line. Tapping the shortcut offers the list.", 12f, Ui.MUTED)
        itemsField = Ui.field(itemsCard, "List items, one per line", multi = true)
        itemsCard.visibility = View.GONE

        val vars = Ui.card(root)
        Ui.sectionLabel(vars, "Variables — tap to insert into the phrase")
        for (pair in Variables.TOKENS.chunked(2)) {
            val rowLay = LinearLayout(this)
            rowLay.orientation = LinearLayout.HORIZONTAL
            for ((token, desc) in pair) {
                val chip = LinearLayout(this)
                chip.orientation = LinearLayout.VERTICAL
                chip.gravity = android.view.Gravity.CENTER_VERTICAL
                val bg = android.graphics.drawable.GradientDrawable()
                bg.setColor(Ui.GOLD_TINT)
                bg.cornerRadius = Ui.dp(this, 10).toFloat()
                chip.background = bg
                chip.minimumHeight = Ui.dp(this, 44)
                chip.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6))
                val t1 = TextView(this)
                t1.text = token
                t1.textSize = 13f
                t1.setTextColor(Ui.GOLD)
                t1.setTypeface(t1.typeface, android.graphics.Typeface.BOLD)
                chip.addView(t1)
                val t2 = TextView(this)
                t2.text = desc
                t2.textSize = 11f
                t2.setTextColor(Ui.MUTED)
                chip.addView(t2)
                chip.setOnClickListener {
                    val pos = phraseField.selectionStart.coerceAtLeast(0)
                    phraseField.text.insert(pos, token)
                    // A brief flash says the tap landed.
                    bg.setColor(android.graphics.Color.argb(110,
                        android.graphics.Color.red(Ui.GOLD), android.graphics.Color.green(Ui.GOLD), android.graphics.Color.blue(Ui.GOLD)))
                    chip.postDelayed({ bg.setColor(Ui.GOLD_TINT) }, 120)
                }
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                lp.rightMargin = Ui.dp(this, 8)
                lp.bottomMargin = Ui.dp(this, 8)
                rowLay.addView(chip, lp)
            }
            if (pair.size == 1) {
                val filler = View(this)
                filler.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                rowLay.addView(filler)
            }
            vars.addView(rowLay)
        }

        val over = Ui.card(root)
        Ui.sectionLabel(over, "This phrase only")
        overridesSummary = Ui.rowCard(over)
        val sumTv = TextView(this)
        sumTv.text = "All follow the global settings — tap to change one"
        sumTv.textSize = 14f
        sumTv.setTextColor(Ui.MUTED)
        overridesSummary.addView(sumTv)
        overridesSummary.setOnClickListener {
            overridesSummary.visibility = View.GONE
            overridesBox.visibility = View.VISIBLE
        }
        overridesBox = LinearLayout(this)
        overridesBox.orientation = LinearLayout.VERTICAL
        overridesBox.visibility = View.GONE
        over.addView(overridesBox)
        for ((key, label) in overrideLabels) {
            overrideVals[key] = -1
            val rowLay = Ui.rowCard(overridesBox)
            rowLay.orientation = LinearLayout.HORIZONTAL
            rowLay.gravity = android.view.Gravity.CENTER_VERTICAL
            rowLay.minimumHeight = Ui.dp(this, 52)
            val l = TextView(this)
            l.text = label
            l.textSize = 14f
            l.setTextColor(Ui.TEXT)
            l.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            rowLay.addView(l)
            val v = TextView(this)
            v.text = "Follow global"
            v.textSize = 14f
            v.setTextColor(Ui.GOLD)
            rowLay.addView(v)
            overrideValueViews[key] = v
            rowLay.setOnClickListener { pickOverride(key, label) }
        }

        if (editingId != 0L) {
            Ui.spacer(root, 24)
            val danger = Ui.card(root)
            Ui.sectionLabel(danger, "Danger")
            Ui.dangerButton(danger, "Delete this phrase") {
                AlertDialog.Builder(this)
                    .setTitle("Delete “${shortcutField.text}”?")
                    .setPositiveButton("Delete") { _, _ -> db.delete(editingId); finish() }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }

        Ui.button(screen.bar, "Save") { save() }
    }

    private fun applyKindVisibility(kind: Int) {
        if (!::phraseCard.isInitialized) return
        phraseCard.visibility = if (kind == 0) View.VISIBLE else View.GONE
        itemsCard.visibility = if (kind == 1) View.VISIBLE else View.GONE
    }

    private fun overrideName(v: Int): String = when (v) { 0 -> "Off"; 1 -> "On"; else -> "Follow global" }

    private fun pickOverride(key: String, label: String) {
        val cur = overrideVals[key] ?: -1
        AlertDialog.Builder(this)
            .setTitle(label)
            .setSingleChoiceItems(arrayOf("Follow global", "Off", "On"), cur + 1) { d, which ->
                val v = which - 1
                overrideVals[key] = v
                overrideValueViews[key]?.text = overrideName(v)
                d.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun refreshOverridesSummary() {
        val allFollow = overrideVals.values.all { it == -1 }
        overridesSummary.visibility = if (allFollow) View.VISIBLE else View.GONE
        overridesBox.visibility = if (allFollow) View.GONE else View.VISIBLE
    }

    private fun loadExisting() {
        val p = db.getById(editingId) ?: return
        loadedUseCount = p.useCount
        loadedLastUsed = p.lastUsed
        pinned = p.pinned == 1
        pinnedSwitch.isChecked = pinned
        shortcutField.setText(p.shortcut)
        phraseField.setText(p.phrase)
        noteField.setText(p.note)
        kindSpinner.setSelection(p.kind)
        applyKindVisibility(p.kind)
        if (p.kind == 1) itemsField.setText(db.listItems(p.id).joinToString("\n"))
        val loaded = mapOf(
            "smart" to p.oSmartCase, "space" to p.oAppendSpace, "trigger" to p.oTrigger,
            "instant" to p.oInstant, "within" to p.oWithinWords, "undo" to p.oUndo
        )
        for ((k, v) in loaded) {
            overrideVals[k] = v
            overrideValueViews[k]?.text = overrideName(v)
        }
        refreshOverridesSummary()
    }

    private fun save() {
        val sc = shortcutField.text.toString().trim()
        if (sc.isEmpty()) {
            Toast.makeText(this, "The shortcut cannot be empty.", Toast.LENGTH_SHORT).show()
            return
        }
        if (sc.any { it.isWhitespace() }) {
            // A shortcut with a space can never be matched while typing; say
            // so here instead of saving a phrase that silently never fires.
            Toast.makeText(this, "The shortcut must be a single word, with no spaces.", Toast.LENGTH_LONG).show()
            return
        }
        val kind = kindSpinner.selectedItemPosition
        val items = itemsField.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (kind == 0 && phraseField.text.toString().isBlank()) {
            Toast.makeText(this, "Write the phrase this shortcut expands to.", Toast.LENGTH_LONG).show()
            return
        }
        if (kind == 1 && items.isEmpty()) {
            Toast.makeText(this, "A list needs at least one item, one per line.", Toast.LENGTH_LONG).show()
            return
        }
        val clash = db.findByShortcut(sc)
        if (clash != null && clash.id != editingId) {
            Toast.makeText(this, "“$sc” already exists. Edit that one instead.", Toast.LENGTH_LONG).show()
            return
        }
        val p = Phrase()
        p.id = editingId
        p.shortcut = sc
        p.kind = kind
        p.phrase = phraseField.text.toString()
        p.note = noteField.text.toString().trim()
        p.pinned = if (pinned) 1 else 0
        p.useCount = loadedUseCount
        p.lastUsed = loadedLastUsed
        p.oSmartCase = overrideVals["smart"] ?: -1
        p.oAppendSpace = overrideVals["space"] ?: -1
        p.oTrigger = overrideVals["trigger"] ?: -1
        p.oInstant = overrideVals["instant"] ?: -1
        p.oWithinWords = overrideVals["within"] ?: -1
        p.oUndo = overrideVals["undo"] ?: -1
        val id = db.save(p)
        if (p.kind == 1) db.setListItems(id, items)
        Toast.makeText(this, "Saved “$sc”.", Toast.LENGTH_SHORT).show()
        finish()
    }
}
