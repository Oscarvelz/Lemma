package com.oscarvelz.lemma

import android.app.Activity
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Switch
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
    private var pinned: Boolean = false
    private var loadedUseCount: Long = 0
    private var loadedLastUsed: Long = 0
    private val overrideSpinners = HashMap<String, Spinner>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = LemmaDb(this)
        editingId = intent.getLongExtra("id", 0)
        buildUi()
        if (editingId != 0L) loadExisting()
        else intent.getStringExtra("prefill_phrase")?.let { phraseField.setText(it) }
    }

    private fun field(parent: LinearLayout, hint: String, multi: Boolean = false): EditText {
        return Ui.field(parent, hint, multi)
    }

    /** One labelled choice in its own row-card: label left, choice right. */
    private fun labeledSpinner(parent: LinearLayout, label: String, options: List<String>): Spinner {
        val rowLay = Ui.rowCard(parent)
        rowLay.orientation = LinearLayout.HORIZONTAL
        rowLay.gravity = android.view.Gravity.CENTER_VERTICAL
        val tv = android.widget.TextView(this)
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
        val root = Ui.root(this)
        Ui.title(root, if (editingId == 0L) "New phrase" else "Edit phrase")
        Ui.subtitle(root, "The shortcut is the small word. The phrase is what Lemma writes.")

        val main = Ui.card(root)
        Ui.sectionLabel(main, "The phrase")
        shortcutField = field(main, "Shortcut, e.g. ty")
        kindSpinner = labeledSpinner(main, "Kind", listOf("Phrase", "List of phrases"))
        phraseField = field(main, "Phrase — the full text", multi = true)
        Ui.text(main, "For a list, write the items below instead, one per line.", 12f, Ui.MUTED)
        itemsField = field(main, "List items, one per line", multi = true)
        noteField = field(main, "Note (optional)")
        pinnedSwitch = Ui.switchRow(main, "Pin to the top of every list", false) { pinned = it }

        val vars = Ui.card(root)
        Ui.sectionLabel(vars, "Variables — tap to insert into the phrase")
        // Two chips per row: compact, each chip its own small card with the
        // token in gold and what it does beneath it.
        for (pair in Variables.TOKENS.chunked(2)) {
            val rowLay = LinearLayout(this)
            rowLay.orientation = LinearLayout.HORIZONTAL
            for ((token, desc) in pair) {
                val chip = LinearLayout(this)
                chip.orientation = LinearLayout.VERTICAL
                val bg = android.graphics.drawable.GradientDrawable()
                bg.setColor(Ui.GOLD_TINT)
                bg.cornerRadius = Ui.dp(this, 12).toFloat()
                chip.background = bg
                chip.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8))
                val t1 = android.widget.TextView(this)
                t1.text = token
                t1.textSize = 13f
                t1.setTextColor(Ui.GOLD)
                t1.setTypeface(t1.typeface, android.graphics.Typeface.BOLD)
                chip.addView(t1)
                val t2 = android.widget.TextView(this)
                t2.text = desc
                t2.textSize = 11f
                t2.setTextColor(Ui.MUTED)
                chip.addView(t2)
                chip.setOnClickListener {
                    val pos = phraseField.selectionStart.coerceAtLeast(0)
                    phraseField.text.insert(pos, token)
                }
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                lp.rightMargin = Ui.dp(this, 8)
                lp.bottomMargin = Ui.dp(this, 8)
                rowLay.addView(chip, lp)
            }
            if (pair.size == 1) {
                val filler = android.view.View(this)
                filler.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                rowLay.addView(filler)
            }
            vars.addView(rowLay)
        }

        val over = Ui.card(root)
        Ui.sectionLabel(over, "This phrase only — follow means the global setting")
        val opts = listOf("Follow global", "Off", "On")
        overrideSpinners["smart"] = labeledSpinner(over, "Smart case", opts)
        overrideSpinners["space"] = labeledSpinner(over, "Append space", opts)
        overrideSpinners["trigger"] = labeledSpinner(over, "Expand with space / punctuation", opts)
        overrideSpinners["instant"] = labeledSpinner(over, "Expand instantly", opts)
        overrideSpinners["within"] = labeledSpinner(over, "Expand inside words", opts)
        overrideSpinners["undo"] = labeledSpinner(over, "Backspace undoes", opts)

        Ui.button(root, "Save") { save() }
        if (editingId != 0L) {
            Ui.dangerButton(root, "Delete this phrase") { db.delete(editingId); finish() }
        }
    }

    private fun spinVal(key: String): Int = (overrideSpinners[key]?.selectedItemPosition ?: 0) - 1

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
        if (p.kind == 1) itemsField.setText(db.listItems(p.id).joinToString("\n"))
        overrideSpinners["smart"]?.setSelection(p.oSmartCase + 1)
        overrideSpinners["space"]?.setSelection(p.oAppendSpace + 1)
        overrideSpinners["trigger"]?.setSelection(p.oTrigger + 1)
        overrideSpinners["instant"]?.setSelection(p.oInstant + 1)
        overrideSpinners["within"]?.setSelection(p.oWithinWords + 1)
        overrideSpinners["undo"]?.setSelection(p.oUndo + 1)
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
        p.oSmartCase = spinVal("smart"); p.oAppendSpace = spinVal("space"); p.oTrigger = spinVal("trigger")
        p.oInstant = spinVal("instant"); p.oWithinWords = spinVal("within"); p.oUndo = spinVal("undo")
        val id = db.save(p)
        if (p.kind == 1) db.setListItems(id, items)
        Toast.makeText(this, "Saved “$sc”.", Toast.LENGTH_SHORT).show()
        finish()
    }
}
