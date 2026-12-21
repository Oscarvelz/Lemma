package com.oscarvelz.lemma

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout

/**
 * "Search Lemma" in the text-selection menu of other apps: the selected text
 * is treated as a shortcut; if it matches, the selection is replaced with the
 * phrase. If it does not match, all phrases are offered.
 */
class ProcessTextActivity : Activity() {

    private lateinit var db: LemmaDb

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.boot(this)
        db = LemmaDb(this)
        val selected = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.trim() ?: ""
        val readOnly = intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)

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
        Ui.title(root, "Search Lemma")
        Ui.subtitle(root, if (selected.isEmpty()) "Pick a phrase." else "No shortcut matches “$selected”. Pick a phrase to insert.")
        val list = if (selected.isEmpty()) db.allPhrases() else db.search(selected).ifEmpty { db.allPhrases() }
        val box = LinearLayout(this); box.orientation = LinearLayout.VERTICAL
        root.addView(box)
        for (p in list) {
            val c = Ui.card(box)
            Ui.text(c, p.shortcut, 16f, Ui.GOLD, bold = true)
            if (p.kind == 0) {
                Ui.text(c, p.phrase.take(90), 14f)
                c.setOnClickListener {
                    if (readOnly) finish() else {
                        val (body, _) = Variables.apply(p.phrase, this)
                        db.markUsed(p.id)
                        finishWith(body)
                    }
                }
            } else {
                Ui.text(c, "List of ${db.listItems(p.id).size} phrases", 13f, Ui.MUTED)
                c.setOnClickListener {
                    box.removeAllViews()
                    for (item in db.listItems(p.id)) {
                        val ic = Ui.card(box)
                        Ui.text(ic, item.take(90), 14f)
                        ic.setOnClickListener {
                            if (readOnly) finish() else {
                                val (body, _) = Variables.apply(item, this)
                                db.markUsed(p.id)
                                finishWith(body)
                            }
                        }
                    }
                }
            }
        }
        Ui.ghostButton(root, "Cancel") { finish() }
    }

    private fun finishWith(text: String) {
        val out = Intent()
        out.putExtra(Intent.EXTRA_PROCESS_TEXT, text)
        setResult(RESULT_OK, out)
        finish()
    }
}
