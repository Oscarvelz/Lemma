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
        val e = EditText(this)
        e.hint = hint
        e.setTextColor(Ui.TEXT)
        e.setHintTextColor(Ui.MUTED)
        if (multi) { e.minLines = 3; e.setSingleLine(false) } else e.setSingleLine(true)
        parent.addView(e)
        return e
    }

    private fun labeledSpinner(parent: LinearLayout, label: String, options: List<String>): Spinner {
        Ui.text(parent, label, 13f, Ui.MUTED)
        val sp = Spinner(this)
        sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, options)
        sp.setBackgroundColor(Ui.CARD)
        parent.addView(sp)
        return sp
    }

    private fun buildUi() {
        val root = Ui.root(this)
        Ui.title(root, if (editingId == 0L) "New phrase" else "Edit phrase")
        Ui.subtitle(root, "The shortcut is the small word. The phrase is what Lemma writes.")

        val main = Ui.card(root)
        shortcutField = field(main, "Shortcut, e.g. ty")
        kindSpinner = labeledSpinner(main, "Kind", listOf("Phrase", "List of phrases"))
        phraseField = field(main, "Phrase — the full text", multi = true)
        Ui.text(main, "For a list, write the items below instead, one per line.", 12f, Ui.MUTED)
        itemsField = field(main, "List items, one per line", multi = true)
        noteField = field(main, "Note (optional)")
        pinnedSwitch = Ui.switchRow(main, "Pin to the top of every list", false) { pinned = it }

        val vars = Ui.card(root)
        Ui.text(vars, "Insert a variable into the phrase", 14f, Ui.GOLD, bold = true)
        for ((token, desc) in Variables.TOKENS) {
            val b = Ui.ghostButton(vars, "$token — $desc") {
                val pos = phraseField.selectionStart.coerceAtLeast(0)
                phraseField.text.insert(pos, token)
            }
            b.textSize = 13f
        }

        val over = Ui.card(root)
        Ui.text(over, "This phrase only (follow = use the global setting)", 14f, Ui.GOLD, bold = true)
        val opts = listOf("Follow global", "Off", "On")
        overrideSpinners["smart"] = labeledSpinner(over, "Smart case", opts)
        overrideSpinners["space"] = labeledSpinner(over, "Append space", opts)
        overrideSpinners["trigger"] = labeledSpinner(over, "Expand with space / punctuation", opts)
        overrideSpinners["instant"] = labeledSpinner(over, "Expand instantly", opts)
        overrideSpinners["within"] = labeledSpinner(over, "Expand inside words", opts)
        overrideSpinners["undo"] = labeledSpinner(over, "Backspace undoes", opts)

        Ui.button(root, "Save") { save() }
        if (editingId != 0L) {
            Ui.ghostButton(root, "Delete this phrase") { db.delete(editingId); finish() }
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
