package com.oscarvelz.lemma

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * The action editor: a shortcut, and the sequence of steps it runs over the
 * field being typed in. Steps are added from the catalogue by family, and
 * each one can be moved or removed in place.
 */
class ActionEditActivity : Activity() {

    private lateinit var db: LemmaDb
    private var editingId: Long = 0
    private val steps = ArrayList<AStep>()
    private lateinit var stepsBox: LinearLayout
    private lateinit var shortcutField: EditText
    private lateinit var noteField: EditText
    private var pinSwitch: android.widget.Switch? = null
    private var pinned: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = LemmaDb(this)
        editingId = intent.getLongExtra("id", 0)
        buildUi()
        if (editingId != 0L) {
            val p = db.getById(editingId)
            if (p != null) {
                shortcutField.setText(p.shortcut)
                noteField.setText(p.note)
                pinned = p.pinned == 1
                pinSwitch?.isChecked = pinned
                steps.clear()
                steps.addAll(Actions.decode(p.phrase))
                renderSteps()
            }
        }
    }

    private fun buildUi() {
        val root = Ui.root(this)
        Ui.title(root, if (editingId == 0L) "New action" else "Edit action")
        Ui.subtitle(root, "Type the shortcut and the action runs over the text in the field: select, copy, delete, transform.")

        val main = Ui.card(root)
        Ui.sectionLabel(main, "The action")
        shortcutField = Ui.field(main, "Shortcut, e.g. sel3")
        noteField = Ui.field(main, "Note (optional)")
        pinSwitch = Ui.switchRow(main, "Pin to the top of every list", pinned) { pinned = it }

        val stepsCard = Ui.card(root)
        Ui.sectionLabel(stepsCard, "Steps, in the order they run")
        stepsBox = LinearLayout(this)
        stepsBox.orientation = LinearLayout.VERTICAL
        stepsCard.addView(stepsBox)
        renderSteps()

        val add = Ui.card(root)
        Ui.sectionLabel(add, "Add a step")
        var currentFamily = ""
        for (def in Actions.CATALOG) {
            if (def.family != currentFamily) {
                currentFamily = def.family
                Ui.text(add, currentFamily, 13f, Ui.MUTED, bold = true)
            }
            val b = Ui.ghostButton(add, def.label) { onPickStep(def) }
            b.textSize = 13f
        }

        Ui.button(root, "Save") { save() }
        if (editingId != 0L) {
            Ui.dangerButton(root, "Delete this action") { db.delete(editingId); finish() }
        }
    }

    private fun renderSteps() {
        if (!::stepsBox.isInitialized) return
        stepsBox.removeAllViews()
        if (steps.isEmpty()) {
            Ui.text(stepsBox, "No steps yet. Add the first one below.", 14f, Ui.MUTED)
            return
        }
        steps.forEachIndexed { i, step ->
            val rowLay = Ui.rowCard(stepsBox)
            rowLay.orientation = LinearLayout.HORIZONTAL
            rowLay.gravity = Gravity.CENTER_VERTICAL
            val tv = TextView(this)
            tv.text = "${i + 1}.  ${Actions.describe(step)}"
            tv.textSize = 14f
            tv.setTextColor(Ui.TEXT)
            tv.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            rowLay.addView(tv)
            smallButton(rowLay, "↑") { if (i > 0) { steps[i] = steps[i - 1]; steps[i - 1] = step; renderSteps() } }
            smallButton(rowLay, "↓") { if (i < steps.size - 1) { steps[i] = steps[i + 1]; steps[i + 1] = step; renderSteps() } }
            smallButton(rowLay, "✕") { steps.removeAt(i); renderSteps() }
        }
    }

    private fun smallButton(parent: LinearLayout, label: String, onClick: () -> Unit) {
        val tv = TextView(this)
        tv.text = label
        tv.textSize = 16f
        tv.setTextColor(Ui.GOLD)
        tv.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4))
        tv.setOnClickListener { onClick() }
        parent.addView(tv)
    }

    private fun onPickStep(def: StepDef) {
        when (def.paramKind) {
            1 -> {
                val input = EditText(this)
                input.inputType = InputType.TYPE_CLASS_NUMBER
                input.setText("3")
                input.setTextColor(Ui.TEXT)
                AlertDialog.Builder(this)
                    .setTitle(def.label)
                    .setMessage("How many words?")
                    .setView(input)
                    .setPositiveButton("Add") { _, _ ->
                        val n = input.text.toString().toIntOrNull()?.coerceIn(1, 99) ?: 3
                        steps.add(AStep(def.code, n.toString()))
                        renderSteps()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
            2 -> {
                val input = EditText(this)
                input.setTextColor(Ui.TEXT)
                AlertDialog.Builder(this)
                    .setTitle(def.label)
                    .setMessage("The text to insert. Variables like {date} work here too.")
                    .setView(input)
                    .setPositiveButton("Add") { _, _ ->
                        val t = input.text.toString()
                        if (t.isNotEmpty()) { steps.add(AStep(def.code, t)); renderSteps() }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
            else -> { steps.add(AStep(def.code)); renderSteps() }
        }
    }

    private fun save() {
        val shortcut = shortcutField.text.toString().trim()
        if (shortcut.isEmpty() || shortcut.contains(' ') || shortcut.contains('\n')) {
            Toast.makeText(this, "The shortcut must be one word, no spaces.", Toast.LENGTH_LONG).show()
            return
        }
        if (steps.isEmpty()) {
            Toast.makeText(this, "Add at least one step.", Toast.LENGTH_LONG).show()
            return
        }
        val existing = db.getById(editingId)
        val p = existing ?: Phrase()
        p.shortcut = shortcut
        p.phrase = Actions.encode(steps)
        p.note = noteField.text.toString().trim()
        p.kind = 2
        p.pinned = if (pinned) 1 else 0
        db.save(p)
        finish()
    }
}
