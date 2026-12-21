package com.oscarvelz.lemma

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * The action editor: a shortcut, and the sequence of steps it runs over the
 * field being typed in. Steps are added from the catalogue by family, each
 * one can be edited, moved or removed in place.
 */
class ActionEditActivity : Activity() {

    private lateinit var db: LemmaDb
    private var editingId: Long = 0
    private val steps = ArrayList<AStep>()
    private lateinit var stepsBox: LinearLayout
    private lateinit var shortcutField: EditText
    private lateinit var noteField: EditText
    private lateinit var summaryLine: TextView
    private lateinit var errorLine: TextView
    private var pinSwitch: android.widget.Switch? = null
    private var pinned: Boolean = false
    private var category: String = ""
    private var categorySetter: ((String) -> Unit)? = null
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
                category = p.category
                categorySetter?.invoke(p.category)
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

    override fun onResume() {
        super.onResume()
        Ui.ensureTheme(this)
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
        categorySetter = Ui.categoryRow(this, main, db, "") { category = it }
        pinSwitch = Ui.switchRow(main, "Pin to the top of every list", pinned) { pinned = it }
        errorLine = Ui.text(main, "", 13f, Ui.RED_SOFT)
        errorLine.visibility = View.GONE

        val stepsCard = Ui.card(root)
        Ui.sectionLabel(stepsCard, "Steps, in the order they run")
        stepsBox = LinearLayout(this)
        stepsBox.orientation = LinearLayout.VERTICAL
        stepsCard.addView(stepsBox)
        renderSteps()

        val add = Ui.card(root)
        buildCatalogue(add)

        if (editingId != 0L) {
            val danger = Ui.card(root, gapBefore = 12)
            Ui.sectionLabel(danger, "Danger", Ui.RED_SOFT)
            Ui.dangerButton(danger, "Delete this action") {
                Ui.confirm(
                    this, "Delete “${shortcutField.text}”?", null,
                    confirmLabel = "Delete", danger = true
                ) { db.delete(editingId); finish() }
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
            count.text = defs.size.toString()
            count.textSize = 13f
            count.setTextColor(Ui.MUTED)
            count.setPadding(0, 0, Ui.dp(this, 8), 0)
            header.addView(count)
            val chevron = TextView(this)
            chevron.text = if (family == openFamily) "▾" else "›"
            chevron.textSize = 15f
            chevron.setTextColor(Ui.MUTED)
            header.addView(chevron)
            val grid = LinearLayout(this)
            grid.orientation = LinearLayout.VERTICAL
            grid.visibility = if (family == openFamily) View.VISIBLE else View.GONE
            host.addView(grid)
            Ui.pressable(header)
            header.setOnClickListener {
                openFamily = if (openFamily == family) "" else family
                buildCatalogue(host)
            }
            // Chips are sized to their labels: a long label takes the whole
            // row instead of wrapping inside a half-width chip.
            var pendingShort: StepDef? = null
            fun chipRow(defsInRow: List<StepDef>) {
                val rowLay = LinearLayout(this)
                rowLay.orientation = LinearLayout.HORIZONTAL
                for (def in defsInRow) {
                    val chip = LinearLayout(this)
                    chip.orientation = LinearLayout.VERTICAL
                    chip.gravity = Gravity.CENTER_VERTICAL
                    val bg = android.graphics.drawable.GradientDrawable()
                    bg.setColor(Ui.GOLD_TINT)
                    bg.cornerRadius = Ui.dp(this, 10).toFloat()
                    bg.setStroke(1, Ui.borderOf(Ui.GOLD))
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
                if (defsInRow.size == 1) {
                    val filler = View(this)
                    filler.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    rowLay.addView(filler)
                }
                grid.addView(rowLay)
            }
            for (def in defs) {
                if (def.label.length > 26) {
                    pendingShort?.let { chipRow(listOf(it)); pendingShort = null }
                    val rowLay = LinearLayout(this)
                    rowLay.orientation = LinearLayout.HORIZONTAL
                    val chip = LinearLayout(this)
                    chip.orientation = LinearLayout.VERTICAL
                    chip.gravity = Gravity.CENTER_VERTICAL
                    val bg = android.graphics.drawable.GradientDrawable()
                    bg.setColor(Ui.GOLD_TINT)
                    bg.cornerRadius = Ui.dp(this, 10).toFloat()
                    bg.setStroke(1, Ui.borderOf(Ui.GOLD))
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
                    val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    lp.bottomMargin = Ui.dp(this, 8)
                    rowLay.addView(chip, lp)
                    grid.addView(rowLay)
                } else if (pendingShort == null) {
                    pendingShort = def
                } else {
                    chipRow(listOf(pendingShort!!, def))
                    pendingShort = null
                }
            }
            pendingShort?.let { chipRow(listOf(it)) }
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
                bb.setStroke(1, Ui.borderOf(Ui.GOLD))
                badge.background = bb
                val blp = LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24))
                blp.rightMargin = Ui.dp(this, 10)
                rowLay.addView(badge, blp)
                val def = Actions.def(step.code)
                val name = TextView(this)
                name.text = def?.label ?: step.code
                name.textSize = 15f
                name.setTextColor(Ui.TEXT)
                name.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                rowLay.addView(name)
                val paramText = when {
                    step.code == "insert" ->
                        if (step.param.length > 20) step.param.take(20) + "…" else step.param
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
                // A step with a parameter can be edited where it stands:
                // tap the step, its own dialog opens with the value in it.
                if (def != null && def.paramKind > 0) {
                    rowLay.setOnClickListener { editStep(i, def) }
                }
                stepButton(rowLay, "↑", "Move up", enabled = i > 0) {
                    steps[i] = steps[i - 1]; steps[i - 1] = step; renderSteps()
                }
                stepButton(rowLay, "↓", "Move down", enabled = i < steps.size - 1) {
                    steps[i] = steps[i + 1]; steps[i + 1] = step; renderSteps()
                }
                stepButton(rowLay, "✕", "Remove step", enabled = true, danger = true) {
                    steps.removeAt(i); renderSteps()
                }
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

    /** A real control cell for a step: tint ground, a border, a name a
     *  screen reader can say, and a dimmed face when the move is impossible. */
    private fun stepButton(
        parent: LinearLayout, label: String, description: String,
        enabled: Boolean, danger: Boolean = false, onClick: () -> Unit
    ) {
        val tv = TextView(this)
        tv.text = label
        tv.textSize = 15f
        tv.setTextColor(if (danger) Ui.RED_SOFT else Ui.GOLD)
        tv.gravity = Gravity.CENTER
        tv.contentDescription = description
        val bg = android.graphics.drawable.GradientDrawable()
        bg.setColor(if (danger) Ui.RED_TINT else Ui.GOLD_TINT)
        bg.cornerRadius = Ui.dp(this, 8).toFloat()
        bg.setStroke(1, Ui.borderOf(if (danger) Ui.RED else Ui.GOLD))
        tv.background = bg
        tv.alpha = if (enabled) 1f else 0.35f
        val lp = LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 44))
        lp.leftMargin = Ui.dp(this, 4)
        if (enabled) tv.setOnClickListener { onClick() }
        parent.addView(tv, lp)
    }

    private fun onPickStep(def: StepDef) {
        when (def.paramKind) {
            1 -> Ui.input(
                this, def.label, "How many words?", "3",
                numberOnly = true, okLabel = "Add"
            ) { v ->
                val n = v.toIntOrNull()?.coerceIn(1, 99) ?: 3
                steps.add(AStep(def.code, n.toString()))
                renderSteps()
            }
            2 -> Ui.input(
                this, def.label, "The text to insert. Variables like {date} work here too.", "",
                okLabel = "Add"
            ) { v ->
                if (v.isNotEmpty()) { steps.add(AStep(def.code, v)); renderSteps() }
            }
            else -> { steps.add(AStep(def.code)); renderSteps() }
        }
    }

    private fun editStep(index: Int, def: StepDef) {
        val step = steps[index]
        when (def.paramKind) {
            1 -> Ui.input(
                this, def.label, "How many words?", step.param.ifEmpty { "3" },
                numberOnly = true, okLabel = "Save"
            ) { v ->
                val n = v.toIntOrNull()?.coerceIn(1, 99) ?: 3
                steps[index] = AStep(def.code, n.toString())
                renderSteps()
            }
            2 -> Ui.input(
                this, def.label, "The text to insert. Variables like {date} work here too.", step.param,
                okLabel = "Save"
            ) { v ->
                if (v.isNotEmpty()) { steps[index] = AStep(def.code, v); renderSteps() }
            }
        }
    }

    private fun showError(msg: String) {
        errorLine.text = msg
        errorLine.visibility = View.VISIBLE
        shortcutField.requestFocus()
    }

    private fun save() {
        val shortcut = shortcutField.text.toString().trim()
        if (!ShortcutRule.valid(shortcut)) {
            showError(ShortcutRule.MESSAGE)
            return
        }
        if (steps.isEmpty()) {
            showError("Add at least one step.")
            return
        }
        val clash = db.findByShortcut(shortcut)
        if (clash != null && clash.id != editingId) {
            showError("“$shortcut” already exists. Edit that one instead.")
            return
        }
        errorLine.visibility = View.GONE
        val existing = if (editingId != 0L) db.getById(editingId) else null
        val p = existing ?: Phrase()
        p.shortcut = shortcut
        p.phrase = Actions.encode(steps)
        p.note = noteField.text.toString().trim()
        p.category = category
        p.kind = 2
        // A new action with no category is an Action; the sorter and
        // the owner agree on that one without a word.
        if (existing == null && p.category.isEmpty()) p.category = "Actions"
        p.pinned = if (pinned) 1 else 0
        db.save(p)
        Toast.makeText(this, "Saved “$shortcut”.", Toast.LENGTH_SHORT).show()
        finish()
    }
}
