package com.oscarvelz.lemma

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * "Search Lemma" in the text-selection menu of other apps: the selected text
 * is treated as a shortcut; if it matches, the selection is replaced with the
 * phrase. If it does not match, all phrases are offered. Two states live
 * here (the phrases, and one list's items) and the back button unwinds
 * them one at a time, like everywhere else in the house.
 */
class ProcessTextActivity : Activity() {

    private lateinit var db: LemmaDb
    private lateinit var box: LinearLayout
    private var readOnly: Boolean = false
    private var selected: String = ""
    /** The list whose items are on screen, when the second state is showing. */
    private var openList: Phrase? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.boot(this)
        db = LemmaDb(this)
        selected = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.trim() ?: ""
        readOnly = intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)

        val match = if (selected.isNotEmpty()) db.findByShortcut(selected) else null
        if (match != null && match.kind == 0 && !readOnly) {
            var raw = match.phrase
            val prefs = Prefs(this)
            if (eff(match.oSmartCase, prefs.smartCase)) raw = Variables.smartCase(selected, raw)
            val (body, _) = Variables.apply(raw, this)
            db.markUsed(match.id)
            finishWith(body)
            return
        }

        val root = Ui.root(this)
        Ui.title(root, "Buscar en Lemma")
        Ui.subtitle(
            root,
            if (selected.isEmpty()) "Elige una frase."
            else "Ningún atajo coincide con «$selected». Elige una frase para insertarla."
        )
        val card = Ui.card(root)
        if (readOnly) {
            // Named, not silent: in a read-only field nothing here can be
            // delivered, and the screen says so before offering anything.
            Ui.text(
                card,
                "Esta app solo deja que Lemma lea la selección. Aquí no se puede reemplazar nada.",
                13f, Ui.MUTED
            )
        }
        box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        card.addView(box)
        renderPhrases()
        Ui.navRow(card, "Cancelar") { finish() }
    }

    @Deprecated("Deprecated in the framework; the house routes it by hand")
    override fun onBackPressed() {
        // Back from a list's items returns to the phrases, not out of the
        // surface: the back button takes you back, one state at a time.
        if (openList != null) {
            openList = null
            renderPhrases()
        } else {
            @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    private fun ellip(s: String, max: Int): String {
        val flat = s.replace('\n', ' ')
        return if (flat.length > max) flat.take(max) + "…" else flat
    }

    private fun renderPhrases() {
        box.removeAllViews()
        val list = if (selected.isEmpty()) db.allPhrases()
        else db.search(selected).ifEmpty { db.allPhrases() }
        val counts = db.listItemCounts()
        for (p in list) {
            val c = Ui.rowCard(box)
            val head = LinearLayout(this)
            head.orientation = LinearLayout.HORIZONTAL
            head.gravity = android.view.Gravity.CENTER_VERTICAL
            val sc = TextView(this)
            sc.text = p.shortcut
            sc.textSize = 16f
            sc.setTextColor(Ui.GOLD)
            sc.setTypeface(sc.typeface, android.graphics.Typeface.BOLD)
            sc.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            head.addView(sc)
            val tag = when (p.kind) {
                1 -> "lista · ${counts[p.id] ?: 0}"
                2 -> "acción · ${Actions.decode(p.phrase).size} pasos"
                3 -> "imagen"
                else -> ""
            }
            if (tag.isNotEmpty()) {
                val t = TextView(this)
                t.text = tag
                t.textSize = 12f
                t.setTextColor(Ui.MUTED)
                head.addView(t)
            }
            c.addView(head)
            when (p.kind) {
                0 -> {
                    Ui.text(c, ellip(p.phrase, 90), 14f)
                    if (!readOnly) {
                        Ui.pressable(c)
                        c.setOnClickListener {
                            val (body, _) = Variables.apply(p.phrase, this)
                            db.markUsed(p.id)
                            finishWith(body)
                        }
                    }
                }
                1 -> {
                    Ui.pressable(c)
                    c.setOnClickListener {
                        openList = p
                        renderItems(p)
                    }
                }
                2 -> Ui.text(c, "Las acciones se ejecutan al escribir, no desde aquí.", 13f, Ui.MUTED)
                3 -> Ui.text(c, "Las imágenes se pegan al escribir, no desde aquí.", 13f, Ui.MUTED)
            }
        }
        if (list.isEmpty()) Ui.text(box, "Aún no hay frases. Créalas en la app de Lemma.", 14f, Ui.MUTED)
    }

    private fun renderItems(p: Phrase) {
        box.removeAllViews()
        Ui.navRow(box, "‹  Todas las frases") {
            openList = null
            renderPhrases()
        }
        val items = db.listItems(p.id)
        if (items.isEmpty()) {
            Ui.text(box, "Esta lista está vacía.", 14f, Ui.MUTED)
            return
        }
        for (item in items) {
            val ic = Ui.rowCard(box)
            Ui.text(ic, ellip(item, 90), 14f)
            if (!readOnly) {
                Ui.pressable(ic)
                ic.setOnClickListener {
                    val (body, _) = Variables.apply(item, this)
                    db.markUsed(p.id)
                    finishWith(body)
                }
            }
        }
    }

    private fun finishWith(text: String) {
        val out = Intent()
        out.putExtra(Intent.EXTRA_PROCESS_TEXT, text)
        setResult(RESULT_OK, out)
        finish()
    }
}
