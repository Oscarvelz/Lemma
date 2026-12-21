package com.oscarvelz.lemma

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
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
    private lateinit var summaryLine: TextView
    private var pinSwitch: android.widget.Switch? = null
    private var pinned: Boolean = false
    private var openFamily: String = "Select"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.boot(this)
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
        } else {
            intent.getStringExtra("prefill_shortcut")?.let {
                if (it.isNotEmpty()) shortcutField.setText(it)
            }
        }
    }

    private fun buildUi() {
        val screen = Ui.pinnedScreen(this)
        val root = screen.column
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
        buildCatalogue(add)

        if (editingId != 0L) {
            Ui.spacer(root, 24)
            val danger = Ui.card(root)
            Ui.sectionLabel(danger, "Danger")
            Ui.dangerButton(danger, "Delete this action") {
                AlertDialog.Builder(this)
                    .setTitle("Delete “${shortcutField.text}”?")
                    .setPositiveButton("Delete") { _, _ -> db.delete(editingId); finish() }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }

        summaryLine = TextView(this)
        summaryLine.textSize = 12f
        summaryLine.setTextColor(Ui.MUTED)
        summaryLine.setPadding(0, 0, 0, Ui.dp(this, 6))
        summaryLine.visibility = View.GONE
        screen.bar.addView(summaryLine)
        Ui.button(screen.bar, "Save") { save() }
        renderSteps()
    }

    /** The catalogue as collapsible families; one open at a time. */
    private fun buildCatalogue(host: LinearLayout) {
        host.removeAllViews()
        Ui.sectionLabel(host, "Add a step")
        val families = Actions.CATALOG.map { it.family }.distinct()
        for (family in families) {
            val defs = Actions.CATALOG.filter { it.family == family }
            val header = Ui.rowCard(host)
            header.orientation = LinearLayout.HORIZONTAL
            header.gravity = Gravity.CENTER_VERTICAL
            header.minimumHeight = Ui.dp(this, 52)
            val hl = TextView(this)
            hl.text = family
            hl.textSize = 15f
            hl.setTextColor(Ui.TEXT)
            hl.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            header.addView(hl)
            val count = TextView(this)
            count.text = "${defs.size}  ${if (family == openFamily) "▾" else "›"}"
            count.textSize = 13f
            count.setTextColor(Ui.MUTED)
            header.addView(count)
            val grid = LinearLayout(this)
            grid.orientation = LinearLayout.VERTICAL
            grid.visibility = if (family == openFamily) View.VISIBLE else View.GONE
            host.addView(grid)
            header.setOnClickListener {
                openFamily = if (openFamily == family) "" else family
                buildCatalogue(host)
            }
            for (pair in defs.chunked(2)) {
                val rowLay = LinearLayout(this)
                rowLay.orientation = LinearLayout.HORIZONTAL
                for (def in pair) {
                    val chip = LinearLayout(this)
                    chip.orientation = LinearLayout.VERTICAL
                    chip.gravity = Gravity.CENTER_VERTICAL
                    val bg = android.graphics.drawable.GradientDrawable()
                    bg.setColor(Ui.GOLD_TINT)
                    bg.cornerRadius = Ui.dp(this, 10).toFloat()
                    chip.background = bg
                    chip.minimumHeight = Ui.dp(this, 44)
                    chip.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6))
                    val t1 = TextView(this)
                    t1.text = def.label
                    t1.textSize = 13f
                    t1.setTextColor(Ui.GOLD)
                    t1.setTypeface(t1.typeface, android.graphics.Typeface.BOLD)
                    chip.addView(t1)
                    chip.setOnClickListener { onPickStep(def) }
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
                grid.addView(rowLay)
            }
        }
    }

    private fun renderSteps() {
        if (!::stepsBox.isInitialized) return
        stepsBox.removeAllViews()
        if (steps.isEmpty()) {
            Ui.text(stepsBox, "No steps yet. Add the first one below.", 14f, Ui.MUTED)
        } else {
            steps.forEachIndexed { i, step ->
                val rowLay = Ui.rowCard(stepsBox)
                rowLay.orientation = LinearLayout.HORIZONTAL
                rowLay.gravity = Gravity.CENTER_VERTICAL
                rowLay.minimumHeight = Ui.dp(this, 52)
                val badge = TextView(this)
                badge.text = (i + 1).toString()
                badge.textSize = 12f
                badge.setTextColor(Ui.GOLD)
                badge.setTypeface(badge.typeface, android.graphics.Typeface.BOLD)
                badge.gravity = Gravity.CENTER
                val bb = android.graphics.drawable.GradientDrawable()
                bb.shape = android.graphics.drawable.GradientDrawable.OVAL
                bb.setColor(Ui.GOLD_TINT)
                badge.background = bb
                val blp = LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24))
                blp.rightMargin = Ui.dp(this, 10)
                rowLay.addView(badge, blp)
                val name = TextView(this)
                val def = Actions.def(step.code)
                name.text = def?.label ?: step.code
                name.textSize = 15f
                name.setTextColor(Ui.TEXT)
                name.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                rowLay.addView(name)
                val paramText = when {
                    step.code == "insert" -> step.param.take(20)
                    step.param.isNotEmpty() -> "${step.param} words"
                    else -> ""
                }
                if (paramText.isNotEmpty()) {
                    val pv = TextView(this)
                    pv.text = paramText
                    pv.textSize = 12f
                    pv.setTextColor(Ui.GOLD)
                    pv.setPadding(0, 0, Ui.dp(this, 6), 0)
                    rowLay.addView(pv)
                }
                smallButton(rowLay, "↑") { if (i > 0) { steps[i] = steps[i - 1]; steps[i - 1] = step; renderSteps() } }
                smallButton(rowLay, "↓") { if (i < steps.size - 1) { steps[i] = steps[i + 1]; steps[i + 1] = step; renderSteps() } }
                smallButton(rowLay, "✕") { steps.removeAt(i); renderSteps() }
            }
        }
        if (::summaryLine.isInitialized) {
            if (steps.isEmpty()) {
                summaryLine.visibility = View.GONE
            } else {
                summaryLine.visibility = View.VISIBLE
                summaryLine.text = "${steps.size} steps · first: ${Actions.describe(steps.first())}"
            }
        }
    }

    private fun smallButton(parent: LinearLayout, label: String, onClick: () -> Unit) {
        val tv = TextView(this)
        tv.text = label
        tv.textSize = 16f
        tv.setTextColor(Ui.GOLD)
        tv.gravity = Gravity.CENTER
        val lp = LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 44))
        tv.setOnClickListener { onClick() }
        parent.addView(tv, lp)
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
        val clash = db.findByShortcut(shortcut)
        if (clash != null && clash.id != editingId) {
            Toast.makeText(this, "“$shortcut” already exists. Edit that one instead.", Toast.LENGTH_LONG).show()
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
