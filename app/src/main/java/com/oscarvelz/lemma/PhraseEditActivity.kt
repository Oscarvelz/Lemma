package com.oscarvelz.lemma

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class PhraseEditActivity : Activity() {

    private lateinit var db: LemmaDb
    private lateinit var prefs: Prefs
    private var editingId: Long = 0

    private lateinit var shortcutField: EditText
    private lateinit var phraseField: EditText
    private lateinit var noteField: EditText
    private lateinit var itemsField: EditText
    private lateinit var kindValue: TextView
    private lateinit var titleView: TextView
    private lateinit var mainLabel: TextView
    private lateinit var errorLine: TextView
    private var kindPos: Int = 0
    private var pinnedSwitch: Switch? = null
    private lateinit var phraseCard: LinearLayout
    private lateinit var itemsCard: LinearLayout
    private lateinit var varsCard: LinearLayout
    private var pinned: Boolean = false
    private var category: String = ""
    private var categorySetter: ((String) -> Unit)? = null

    // Undo and redo for the two long text fields (Oscar's order,
    // 2026-12-22: the classic arrows). One history per field; the
    // arrows act on the field touched last.
    private var phraseHistory: FieldHistory? = null
    private var itemsHistory: FieldHistory? = null
    private var activeHistory: FieldHistory? = null
    private val undoButtons = ArrayList<ImageView>()
    private val redoButtons = ArrayList<ImageView>()

    private inner class FieldHistory(val field: EditText) {
        // A state is (text, selection start, selection end). A
        // Triple, not a data class: Kotlin forbids a nested class
        // inside an inner class, as the 1.9.27 build taught.
        private val undoStack = ArrayDeque<Triple<String, Int, Int>>()
        private val redoStack = ArrayDeque<Triple<String, Int, Int>>()
        private var restoring = false
        private var pendingPre: Triple<String, Int, Int>? = null
        private var lastEditAt = 0L

        val canUndo: Boolean get() = undoStack.isNotEmpty()
        val canRedo: Boolean get() = redoStack.isNotEmpty()

        init {
            field.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
                    if (!restoring) {
                        pendingPre = Triple(field.text.toString(), field.selectionStart, field.selectionEnd)
                    }
                }
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (restoring) return
                    val pre = pendingPre ?: return
                    pendingPre = null
                    val now = System.currentTimeMillis()
                    // A typing burst is one step: only the state
                    // before the burst began goes on the stack.
                    if (now - lastEditAt >= 800 || undoStack.isEmpty()) {
                        undoStack.addLast(pre)
                        if (undoStack.size > 100) undoStack.removeFirst()
                    }
                    lastEditAt = now
                    redoStack.clear()
                    activeHistory = this@FieldHistory
                    refreshArrows()
                }
            })
            field.setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus) {
                    activeHistory = this@FieldHistory
                    refreshArrows()
                }
            }
        }

        private fun current() = Triple(field.text.toString(), field.selectionStart, field.selectionEnd)

        private fun restore(st: Triple<String, Int, Int>) {
            restoring = true
            field.setText(st.first)
            val a = st.second.coerceIn(0, st.first.length)
            val b = st.third.coerceIn(0, st.first.length)
            try { field.setSelection(a, b) } catch (_: Exception) {}
            restoring = false
            refreshArrows()
        }

        fun undo() {
            if (undoStack.isEmpty()) return
            val st = undoStack.removeLast()
            redoStack.addLast(current())
            restore(st)
        }

        fun redo() {
            if (redoStack.isEmpty()) return
            val st = redoStack.removeLast()
            undoStack.addLast(current())
            restore(st)
        }
    }

    /** A card header with the classic arrows at its right end. */
    private fun headerWithArrows(card: LinearLayout, label: String) {
        val rowLay = LinearLayout(this)
        rowLay.orientation = LinearLayout.HORIZONTAL
        rowLay.gravity = android.view.Gravity.CENTER_VERTICAL
        val tv = TextView(this)
        tv.text = label.uppercase()
        tv.textSize = 12f
        tv.setTextColor(Ui.GOLD)
        tv.setTypeface(tv.typeface, android.graphics.Typeface.BOLD)
        tv.letterSpacing = 0.12f
        tv.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        rowLay.addView(tv)
        val undoBtn = arrowButton(R.drawable.ic_undo, "Deshacer") { activeHistory?.undo() }
        val redoBtn = arrowButton(R.drawable.ic_redo, "Rehacer") { activeHistory?.redo() }
        undoButtons.add(undoBtn)
        redoButtons.add(redoBtn)
        rowLay.addView(undoBtn)
        val gap = View(this)
        gap.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 8), 1)
        rowLay.addView(gap)
        rowLay.addView(redoBtn)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = Ui.dp(this, 10)
        card.addView(rowLay, lp)
    }

    private fun arrowButton(iconRes: Int, desc: String, onClick: () -> Unit): ImageView {
        val iv = ImageView(this)
        try { iv.setImageResource(iconRes) } catch (_: Exception) {}
        iv.contentDescription = desc
        iv.setPadding(Ui.dp(this, 7), Ui.dp(this, 7), Ui.dp(this, 7), Ui.dp(this, 7))
        val lp = LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36))
        iv.layoutParams = lp
        iv.setOnClickListener { onClick() }
        return iv
    }

    private fun refreshArrows() {
        val h = activeHistory
        for (b in undoButtons) paintArrow(b, h?.canUndo == true)
        for (b in redoButtons) paintArrow(b, h?.canRedo == true)
    }

    private fun paintArrow(iv: ImageView, enabled: Boolean) {
        // Ui.box is private to Ui; the chips build their own ground
        // the same way, and so do the arrows.
        val bg = android.graphics.drawable.GradientDrawable()
        bg.cornerRadius = Ui.dp(this, 10).toFloat()
        if (enabled) {
            bg.setColor(Ui.GOLD_TINT)
            bg.setStroke(1, Ui.borderOf(Ui.GOLD))
            iv.setColorFilter(Ui.GOLD, android.graphics.PorterDuff.Mode.SRC_IN)
            iv.alpha = 1f
        } else {
            bg.setColor(Ui.SUNKEN)
            bg.setStroke(1, Ui.STROKE)
            iv.setColorFilter(Ui.MUTED, android.graphics.PorterDuff.Mode.SRC_IN)
            iv.alpha = 0.55f
        }
        iv.background = bg
    }

    // Per-phrase overrides: -1 follow global, 0 off, 1 on. The labels are
    // the Settings labels verbatim, in the Settings order: two surfaces
    // describing one system speak one dialect.
    private val overrideVals = HashMap<String, Int>()
    private val overrideValueIcons = HashMap<String, ImageView>()
    private lateinit var overridesBox: LinearLayout
    private lateinit var overridesSummary: LinearLayout
    private lateinit var overridesSummaryTv: TextView

    private val overrideLabels = listOf(
        "trigger" to "Expandir con espacio o puntuación",
        "space" to "Añadir un espacio tras la frase",
        "smart" to "Mayúsculas inteligentes (ty / Ty / TY)",
        "instant" to "Expandir al instante, sin disparador",
        "within" to "Expandir dentro de las palabras",
        "undo" to "Borrar justo después deshace"
    )

    /** The live global each override follows, for the row to say which. */
    private fun globalOf(key: String): Boolean = when (key) {
        "trigger" -> prefs.expandOnTrigger
        "space" -> prefs.appendSpace
        "smart" -> prefs.smartCase
        "instant" -> prefs.instantDefault
        "within" -> prefs.withinWords
        else -> prefs.undoOnBackspace
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.boot(this)
        db = LemmaDb(this)
        prefs = Prefs(this)
        editingId = intent.getLongExtra("id", 0)
        buildUi()
        if (editingId != 0L) loadExisting()
        else intent.getStringExtra("prefill_phrase")?.let { phraseField.setText(it) }
        // Histories attach after the load, so the loaded text is
        // the floor the first undo returns to, not a step itself.
        phraseHistory = FieldHistory(phraseField)
        itemsHistory = FieldHistory(itemsField)
        activeHistory = phraseHistory
        refreshArrows()
    }

    override fun onResume() {
        super.onResume()
        Ui.ensureTheme(this)
    }

    private fun buildUi() {
        val screen = Ui.pinnedScreen(this)
        val root = screen.column
        titleView = Ui.title(root, if (editingId == 0L) "Frase nueva" else "Editar frase")
        Ui.subtitle(root, "El atajo es la palabra pequeña. La frase es lo que Lemma escribe.")

        val main = Ui.card(root)
        mainLabel = Ui.sectionLabel(main, "La frase")
        shortcutField = Ui.field(main, "Atajo, por ejemplo ty")
        // Type: a house row that opens a house choice, not a stock spinner.
        val kindRow = Ui.rowCard(main)
        kindRow.orientation = LinearLayout.HORIZONTAL
        kindRow.gravity = android.view.Gravity.CENTER_VERTICAL
        kindRow.minimumHeight = Ui.dp(this, 52)
        val kindLabel = TextView(this)
        kindLabel.text = "Tipo"
        kindLabel.textSize = 15f
        kindLabel.setTextColor(Ui.TEXT)
        kindLabel.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        kindRow.addView(kindLabel)
        kindValue = TextView(this)
        kindValue.text = "Frase"
        kindValue.textSize = 15f
        kindValue.setTextColor(Ui.GOLD)
        kindRow.addView(kindValue)
        Ui.pressable(kindRow)
        kindRow.setOnClickListener {
            Ui.choose(this, "Tipo", listOf("Frase", "Lista de frases"), selectedIndex = kindPos) { which ->
                kindPos = which
                kindValue.text = if (which == 0) "Frase" else "Lista de frases"
                applyKindVisibility(which)
            }
        }
        // The way to an action exists only while this record is unsaved;
        // on a saved record the row read as a conversion and was an
        // abandonment. Leaving with typed work asks first, and the editor
        // stays underneath: back returns here, draft intact.
        if (editingId == 0L) {
            Ui.navRow(main, "Cambiar a una acción") {
                val dirty = phraseField.text.toString().isNotBlank() ||
                    itemsField.text.toString().isNotBlank()
                if (dirty) {
                    Ui.confirm(
                        this, "¿Dejar esta frase sin guardar?",
                        "El texto que escribiste se queda aquí, sin guardar, y la acción se abre con el mismo atajo.",
                        confirmLabel = "Abrir la acción"
                    ) { openActionEditor() }
                } else {
                    openActionEditor()
                }
            }
        }
        noteField = Ui.field(main, "Nota (opcional)")
        categorySetter = Ui.categoryRow(this, main, db, "") { category = it }
        pinnedSwitch = Ui.switchRow(main, "Fijar al principio de cada lista", false) { pinned = it }
        errorLine = Ui.text(main, "", 13f, Ui.RED_SOFT)
        errorLine.visibility = View.GONE

        phraseCard = Ui.card(root)
        headerWithArrows(phraseCard, "Texto de la frase")
        phraseField = Ui.field(phraseCard, "Frase: el texto completo", multi = true)

        itemsCard = Ui.card(root)
        headerWithArrows(itemsCard, "Elementos de la lista")
        Ui.text(itemsCard, "Uno por línea. Al tocar el atajo, se ofrece la lista.", 12f, Ui.MUTED)
        itemsField = Ui.field(itemsCard, "Elementos, uno por línea", multi = true)
        itemsCard.visibility = View.GONE

        varsCard = Ui.card(root)
        Ui.sectionLabel(varsCard, "Variables")
        // What these are, said once (Oscar, 2026-12-21: the card did
        // not show what it was, and without something to read he
        // could not know what the tokens do). One short explanation,
        // then the grid.
        // Short, and with air under it (Oscar, 2026-12-21: the first
        // version said the same in twice the words and sat glued to
        // the grid; brevity and breathing are both the wrap law).
        // The chips' own small lines name what each token names, so
        // the explanation does not have to.
        val varsHelp = Ui.text(
            varsCard,
            "Toca una para insertarla. Cuando la frase se expande, la ficha se reemplaza por lo que nombra. La línea pequeña bajo cada una es el ejemplo de hoy.",
            13f, Ui.MUTED
        )
        (varsHelp.layoutParams as? LinearLayout.LayoutParams)?.let {
            it.bottomMargin = Ui.dp(this, 10)
            varsHelp.layoutParams = it
        }
        for (pair in Variables.TOKENS.chunked(2)) {
            val rowLay = LinearLayout(this)
            rowLay.orientation = LinearLayout.HORIZONTAL
            for ((idx, td) in pair.withIndex()) {
                val (token, desc) = td
                val chip = LinearLayout(this)
                chip.orientation = LinearLayout.VERTICAL
                chip.gravity = android.view.Gravity.CENTER_VERTICAL
                val bg = android.graphics.drawable.GradientDrawable()
                bg.setColor(Ui.GOLD_TINT)
                bg.cornerRadius = Ui.dp(this, 10).toFloat()
                bg.setStroke(1, Ui.borderOf(Ui.GOLD))
                chip.background = bg
                chip.minimumHeight = Ui.dp(this, 48)
                chip.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8))
                val t1 = TextView(this)
                t1.text = token
                // A token never wraps (Oscar's grid photo, 2026-12-21:
                // the two format tokens broke mid-word and their row
                // towered over the rest). Long tokens step down in
                // size instead, and the whole grid keeps one rhythm.
                t1.setSingleLine(true)
                t1.textSize = when {
                    token.length >= 19 -> 11f
                    token.length >= 14 -> 12f
                    else -> 13f
                }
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
                // Both cells of a row share the row's height
                // (MATCH_PARENT), so a token that wraps to two lines
                // no longer leaves its neighbour shorter, and only
                // the first cell carries the gap between them: until
                // now both did, and the right column sat inset.
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                if (idx == 0) lp.rightMargin = Ui.dp(this, 8)
                lp.bottomMargin = Ui.dp(this, 8)
                rowLay.addView(chip, lp)
            }
            if (pair.size == 1) {
                val filler = View(this)
                filler.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                rowLay.addView(filler)
            }
            varsCard.addView(rowLay)
        }

        val over = Ui.card(root)
        Ui.sectionLabel(over, "Solo esta frase")
        // What this card is, said once (Oscar, 2026-12-21: the card
        // did not show what it was). These are the same behaviours
        // Settings governs for every phrase; here they can be bent
        // for this one alone.
        // Short, and with air under it (Oscar, 2026-12-21, same
        // order as the Variables card: say it with less, and let
        // it breathe).
        val overHelp = Ui.text(
            over,
            "Esto sigue a Ajustes en cada frase. Cambia uno aquí y solo cambia esta frase.",
            13f, Ui.MUTED
        )
        (overHelp.layoutParams as? LinearLayout.LayoutParams)?.let {
            it.bottomMargin = Ui.dp(this, 10)
            overHelp.layoutParams = it
        }
        overridesSummary = Ui.rowCard(over)
        overridesSummaryTv = TextView(this)
        overridesSummaryTv.textSize = 14f
        overridesSummaryTv.setTextColor(Ui.MUTED)
        overridesSummary.addView(overridesSummaryTv)
        paintSummary()
        Ui.pressable(overridesSummary)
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
            l.textSize = 15f
            l.setTextColor(Ui.TEXT)
            l.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            rowLay.addView(l)
            // An icon, not loose text (Oscar's order, 2026-12-22):
            // a globe when the row follows Settings, a check when
            // it is on, an X when it is off; the colour carries
            // whether the state it shows is on or off.
            val v = ImageView(this)
            v.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 26), Ui.dp(this, 26))
            rowLay.addView(v)
            overrideValueIcons[key] = v
            paintOverrideValue(key)
            Ui.pressable(rowLay)
            rowLay.setOnClickListener { pickOverride(key, label) }
        }

        if (editingId != 0L) {
            val danger = Ui.card(root, gapBefore = 12)
            Ui.sectionLabel(danger, "Peligro", Ui.RED_SOFT)
            Ui.dangerButton(danger, "Eliminar esta frase") {
                Ui.confirm(
                    this, "¿Eliminar «${shortcutField.text}»?", null,
                    confirmLabel = "Eliminar", danger = true
                ) { db.delete(editingId); finish() }
            }
        }

        Ui.button(screen.bar, "Guardar") { save() }
    }

    private fun openActionEditor() {
        val i = Intent(this, ActionEditActivity::class.java)
        i.putExtra("prefill_shortcut", shortcutField.text.toString().trim())
        startActivity(i)
        // No finish(): the back button returns to this editor, draft intact.
    }

    private fun applyKindVisibility(kind: Int) {
        if (!::phraseCard.isInitialized) return
        phraseCard.visibility = if (kind == 0) View.VISIBLE else View.GONE
        itemsCard.visibility = if (kind == 1) View.VISIBLE else View.GONE
        // The Variables card writes into the phrase field; while a list is
        // being edited that field is not on screen, and a live control
        // aimed at a hidden field is a trap. The card follows the field.
        if (::varsCard.isInitialized) varsCard.visibility = if (kind == 0) View.VISIBLE else View.GONE
        if (::titleView.isInitialized) {
            titleView.text = when {
                kind == 1 && editingId == 0L -> "Lista nueva"
                kind == 1 -> "Editar lista"
                editingId == 0L -> "Frase nueva"
                else -> "Editar frase"
            }
        }
        if (::mainLabel.isInitialized) mainLabel.text = if (kind == 1) "LA LISTA" else "LA FRASE"
    }

    /** The row's state as an icon: shape says where the value
     *  comes from, colour says whether it is on. The words live on
     *  as the icon's description, for anyone who asks the phone. */
    private fun paintOverrideValue(key: String) {
        val iv = overrideValueIcons[key] ?: return
        val v = overrideVals[key] ?: -1
        val srcIn = android.graphics.PorterDuff.Mode.SRC_IN
        when (v) {
            1 -> {
                iv.setImageResource(R.drawable.ic_check)
                iv.setColorFilter(Ui.GOLD, srcIn)
                iv.contentDescription = "Encendido"
            }
            0 -> {
                iv.setImageResource(R.drawable.ic_x)
                iv.setColorFilter(Ui.MUTED, srcIn)
                iv.contentDescription = "Apagado"
            }
            else -> {
                val on = globalOf(key)
                iv.setImageResource(R.drawable.ic_globe)
                iv.setColorFilter(if (on) Ui.GOLD else Ui.MUTED, srcIn)
                iv.contentDescription = "Sigue a Ajustes (${if (on) "encendido" else "apagado"})"
            }
        }
    }

    private fun pickOverride(key: String, label: String) {
        val cur = overrideVals[key] ?: -1
        Ui.choose(
            this, label,
            listOf("Sigue a Ajustes", "Apagado", "Encendido"),
            selectedIndex = cur + 1
        ) { which ->
            val v = which - 1
            overrideVals[key] = v
            paintOverrideValue(key)
            // The summary state is re-judged after every pick, so setting
            // everything back to Follow global restores the collapsed row.
            refreshOverridesSummary()
        }
    }

    private fun refreshOverridesSummary() {
        val allFollow = overrideVals.values.all { it == -1 }
        overridesSummary.visibility = if (allFollow) View.VISIBLE else View.GONE
        overridesBox.visibility = if (allFollow) View.GONE else View.VISIBLE
        paintSummary()
    }

    /** The summary says how many behaviours this phrase has taken
     *  into its own hands (1.9.22): a static line that always read
     *  "all follow" even after one was changed was a small lie. */
    private fun paintSummary() {
        if (!::overridesSummaryTv.isInitialized) return
        val changed = overrideVals.values.count { it != -1 }
        overridesSummaryTv.text = if (changed == 0)
            "Las seis siguen a Ajustes: toca para cambiar una"
        else
            "$changed cambiadas para esta frase: toca para ver ${if (changed == 1) "la" else "las"}"
    }

    private fun loadExisting() {
        val p = db.getById(editingId) ?: return
        pinned = p.pinned == 1
        pinnedSwitch?.isChecked = pinned
        shortcutField.setText(p.shortcut)
        phraseField.setText(p.phrase)
        noteField.setText(p.note)
        category = p.category
        categorySetter?.invoke(p.category)
        kindPos = p.kind
        kindValue.text = if (p.kind == 1) "Lista de frases" else "Frase"
        applyKindVisibility(p.kind)
        if (p.kind == 1) itemsField.setText(db.listItems(p.id).joinToString("\n"))
        val loaded = mapOf(
            "smart" to p.oSmartCase, "space" to p.oAppendSpace, "trigger" to p.oTrigger,
            "instant" to p.oInstant, "within" to p.oWithinWords, "undo" to p.oUndo
        )
        for ((k, v) in loaded) {
            overrideVals[k] = v
            paintOverrideValue(k)
        }
        refreshOverridesSummary()
    }

    private fun showError(msg: String, focus: EditText? = null) {
        errorLine.text = msg
        errorLine.visibility = View.VISIBLE
        focus?.requestFocus()
    }

    private fun save() {
        val sc = shortcutField.text.toString().trim()
        if (!ShortcutRule.valid(sc)) {
            showError(ShortcutRule.MESSAGE, shortcutField)
            return
        }
        if (sc.length < prefs.minCommandLength) {
            showError("Los comandos necesitan al menos ${prefs.minCommandLength} caracteres. Ese largo es una decisión de Ajustes.", shortcutField)
            return
        }
        val kind = kindPos
        val items = itemsField.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (kind == 0 && phraseField.text.toString().isBlank()) {
            showError("Escribe la frase a la que este atajo se expande.", phraseField)
            return
        }
        if (kind == 1 && items.isEmpty()) {
            showError("Una lista necesita al menos un elemento, uno por línea.", itemsField)
            return
        }
        val clash = db.findByShortcut(sc)
        if (clash != null && clash.id != editingId) {
            showError("«$sc» ya existe. Edita ese.", shortcutField)
            return
        }
        errorLine.visibility = View.GONE
        val existing = if (editingId != 0L) db.getById(editingId) else null
        val p = existing ?: Phrase()
        p.shortcut = sc
        p.kind = kind
        p.phrase = if (kind == 0) phraseField.text.toString() else ""
        p.note = noteField.text.toString().trim()
        p.category = category
        p.pinned = if (pinned) 1 else 0
        p.oSmartCase = overrideVals["smart"] ?: -1
        p.oAppendSpace = overrideVals["space"] ?: -1
        p.oTrigger = overrideVals["trigger"] ?: -1
        p.oInstant = overrideVals["instant"] ?: -1
        p.oWithinWords = overrideVals["within"] ?: -1
        p.oUndo = overrideVals["undo"] ?: -1
        // A new record with no category is offered to the sorter, and
        // the toast names where it landed. A categorized save teaches
        // the sorter the owner's hand.
        val bodyText = if (kind == 1) items.joinToString(" ") else p.phrase
        var autoCat: String? = null
        if (existing == null && p.category.isEmpty()) {
            autoCat = AutoSort.classify(prefs, sc, bodyText, kind)
            if (autoCat != null) p.category = autoCat!!
        }
        if (p.category.isNotEmpty()) AutoSort.learn(prefs, p.category, bodyText)
        // The phrase and its items are one fact, written in one transaction.
        db.saveWithItems(p, if (kind == 1) items else null)
        Toast.makeText(
            this,
            if (autoCat != null) "Guardado «$sc». Ordenado en $autoCat." else "Guardado «$sc».",
            Toast.LENGTH_SHORT
        ).show()
        finish()
    }
}
