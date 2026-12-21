package com.oscarvelz.lemma

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader

class MainActivity : Activity() {

    private lateinit var db: LemmaDb
    private lateinit var prefs: Prefs
    private lateinit var listBox: LinearLayout
    private var phrasesLabel: android.widget.TextView? = null
    private var headerCard: LinearLayout? = null
    private var query: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.boot(this)
        db = LemmaDb(this)
        prefs = Prefs(this)
        CompanionService.start(this)
        Persistence.armWatchdog(this)
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        Ui.ensureTheme(this)
        renderHeader()
        refreshList()
    }

    private fun buildUi() {
        val root = Ui.root(this)

        // Header: the medallion, the name, and one status line. It is
        // rendered by renderHeader() and re-rendered on every resume, so
        // the state it shows is the live one, never a photograph taken
        // when the screen was built.
        headerCard = Ui.card(root)
        renderHeader()

        // Library: one filled action, two creation paths, then quiet rows.
        val actions = Ui.card(root)
        Ui.sectionLabel(actions, "Library")
        Ui.button(actions, "New phrase") { startActivity(Intent(this, PhraseEditActivity::class.java)) }
        val tier2 = Ui.rowOfTwo(actions)
        val leftCell = LinearLayout(this)
        leftCell.orientation = LinearLayout.VERTICAL
        leftCell.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        (leftCell.layoutParams as LinearLayout.LayoutParams).rightMargin = Ui.dp(this, 8)
        tier2.addView(leftCell)
        val rightCell = LinearLayout(this)
        rightCell.orientation = LinearLayout.VERTICAL
        rightCell.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        tier2.addView(rightCell)
        Ui.ghostButton(leftCell, "New action") { startActivity(Intent(this, ActionEditActivity::class.java)) }
        Ui.ghostButton(rightCell, "From clipboard") {
            val clip = Variables.clipboardText(this)
            if (clip.isBlank()) {
                Toast.makeText(this, "The clipboard is empty. Copy some text first.", Toast.LENGTH_LONG).show()
            } else {
                val i = Intent(this, PhraseEditActivity::class.java)
                i.putExtra("prefill_phrase", clip)
                startActivity(i)
            }
        }
        Ui.spacer(actions, 6)
        Ui.navRow(actions, "Open the assistant") { CompanionService.showAssistant(this) }
        Ui.navRow(actions, "Survival — keep the engine alive") { startActivity(Intent(this, SurvivalActivity::class.java)) }
        Ui.navRow(actions, "Import or restore") { pickImport() }
        Ui.navRow(actions, "Export") {
            AlertDialog.Builder(this)
                .setTitle("Export")
                .setItems(arrayOf("CSV (shortcuts and phrases)", "Full backup (everything)")) { _, which ->
                    pickExport(csv = which == 0)
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
        Ui.navRow(actions, "Settings") { startActivity(Intent(this, SettingsActivity::class.java)) }

        // Your phrases: the search lives inside the card, and so do the rows.
        val searchCard = Ui.card(root)
        phrasesLabel = Ui.sectionLabel(searchCard, "Your phrases")
        val search = Ui.field(searchCard, "Search shortcuts, phrases, notes…")
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { query = s?.toString()?.trim() ?: ""; refreshList() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })

        listBox = LinearLayout(this)
        listBox.orientation = LinearLayout.VERTICAL
        searchCard.addView(listBox)

        // First run of 1.4: two example actions so the new kind can be tried
        // the minute it lands. sel3 selects the last three words; cp3 selects
        // and copies them.
        if (!prefs.seededActions) {
            if (db.allPhrases().none { it.kind == 2 }) {
                val sel = Phrase()
                sel.shortcut = "sel3"
                sel.kind = 2
                sel.phrase = Actions.encode(listOf(AStep("select_words_back", "3")))
                sel.note = "Example action: select the last three words"
                db.save(sel)
                val cp = Phrase()
                cp.shortcut = "cp3"
                cp.kind = 2
                cp.phrase = Actions.encode(listOf(AStep("select_words_back", "3"), AStep("copy_selection")))
                cp.note = "Example action: copy the last three words"
                db.save(cp)
            }
            prefs.seededActions = true
        }
    }

    /**
     * The header, drawn from the same live checks Survival uses. When the
     * engine is off the whole card is the door to Survival, and its border
     * says so; when it is on, the card is not a dead button.
     */
    private fun renderHeader() {
        val header = headerCard ?: return
        header.removeAllViews()
        val alive = prefs.serviceAlive && Persistence.accessibilityEnabled(this)
        val headRow = LinearLayout(this)
        headRow.orientation = LinearLayout.HORIZONTAL
        headRow.gravity = android.view.Gravity.CENTER_VERTICAL
        val icon = android.widget.ImageView(this)
        try { icon.setImageResource(R.mipmap.ic_launcher_foreground) } catch (_: Exception) {}
        val ilp = LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48))
        ilp.rightMargin = Ui.dp(this, 14)
        headRow.addView(icon, ilp)
        val headText = LinearLayout(this)
        headText.orientation = LinearLayout.VERTICAL
        val name = android.widget.TextView(this)
        name.text = "Lemma"
        name.textSize = 24f
        name.setTextColor(Ui.GOLD)
        name.setTypeface(name.typeface, android.graphics.Typeface.BOLD)
        headText.addView(name)
        val statusLine = LinearLayout(this)
        statusLine.orientation = LinearLayout.HORIZONTAL
        statusLine.gravity = android.view.Gravity.CENTER_VERTICAL
        val dot = View(this)
        val dd = android.graphics.drawable.GradientDrawable()
        dd.shape = android.graphics.drawable.GradientDrawable.OVAL
        dd.setColor(if (alive) Ui.GREEN else Ui.RED)
        dot.background = dd
        val dlp = LinearLayout.LayoutParams(Ui.dp(this, 9), Ui.dp(this, 9))
        dlp.rightMargin = Ui.dp(this, 8)
        statusLine.addView(dot, dlp)
        val st = android.widget.TextView(this)
        st.text = if (alive) "Engine on" else "Engine off — tap to repair"
        st.textSize = 13f
        st.setTextColor(Ui.MUTED)
        statusLine.addView(st)
        headText.addView(statusLine)
        headRow.addView(headText)
        header.addView(headRow)
        val hb = android.graphics.drawable.GradientDrawable()
        hb.setColor(Ui.CARD)
        hb.cornerRadius = Ui.dp(this, 16).toFloat()
        if (alive) {
            hb.setStroke(1, Ui.STROKE)
            header.background = hb
            header.setOnClickListener(null)
            header.isClickable = false
        } else {
            hb.setStroke(1, android.graphics.Color.argb(115, android.graphics.Color.red(Ui.RED), android.graphics.Color.green(Ui.RED), android.graphics.Color.blue(Ui.RED)))
            header.background = hb
            header.setOnClickListener { startActivity(Intent(this, SurvivalActivity::class.java)) }
        }
    }

    private fun refreshList() {
        if (!::listBox.isInitialized) return
        listBox.removeAllViews()
        phrasesLabel?.text = "YOUR PHRASES · ${db.count()}"
        val items = if (query.isEmpty()) db.allPhrases() else db.search(query)
        if (items.isEmpty()) {
            Ui.text(listBox, "No phrases found.", 14f, Ui.MUTED)
            return
        }
        for (p in items) {
            val c = Ui.rowCard(listBox)
            val headRow = LinearLayout(this)
            headRow.orientation = LinearLayout.HORIZONTAL
            headRow.gravity = android.view.Gravity.CENTER_VERTICAL
            val sc = android.widget.TextView(this)
            sc.text = p.shortcut
            sc.textSize = 16f
            sc.setTextColor(Ui.GOLD)
            sc.setTypeface(sc.typeface, android.graphics.Typeface.BOLD)
            sc.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            headRow.addView(sc)
            val tagText = when (p.kind) {
                1 -> "list · ${db.listItems(p.id).size}"
                2 -> "action · ${Actions.decode(p.phrase).size} steps"
                else -> ""
            }
            if (tagText.isNotEmpty()) {
                val tagTv = android.widget.TextView(this)
                tagTv.text = tagText
                tagTv.textSize = 12f
                tagTv.setTextColor(Ui.MUTED)
                headRow.addView(tagTv)
            }
            if (p.pinned == 1) {
                val star = android.widget.TextView(this)
                star.text = "  ★"
                star.textSize = 14f
                star.setTextColor(Ui.GOLD)
                headRow.addView(star)
            }
            c.addView(headRow)
            if (p.kind == 0) {
                val body = Ui.text(c, p.phrase, 14f, Ui.TEXT)
                body.maxLines = 3
                body.ellipsize = android.text.TextUtils.TruncateAt.END
            }
            if (p.kind == 2) {
                val summary = Actions.decode(p.phrase).take(3).joinToString("  ·  ") { Actions.describe(it) }
                if (summary.isNotEmpty()) Ui.text(c, summary, 13f, Ui.MUTED)
            }
            if (p.note.isNotEmpty()) Ui.text(c, p.note, 12f, Ui.MUTED)
            if (p.useCount > 0) Ui.text(c, "Used ${p.useCount} times", 12f, Ui.MUTED)
            c.setOnClickListener {
                val i = Intent(this, if (p.kind == 2) ActionEditActivity::class.java else PhraseEditActivity::class.java)
                i.putExtra("id", p.id)
                startActivity(i)
            }
            c.setOnLongClickListener {
                AlertDialog.Builder(this)
                    .setTitle("Delete “${p.shortcut}”?")
                    .setPositiveButton("Delete") { _, _ -> db.delete(p.id); refreshList() }
                    .setNegativeButton("Cancel", null)
                    .show()
                true
            }
        }
    }

    // ------------------------------------------------------------ import/export

    private fun pickImport() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "*/*"
        startActivityForResult(i, REQ_IMPORT)
    }

    private fun pickExport(csv: Boolean) {
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = if (csv) "text/csv" else "application/json"
        i.putExtra(Intent.EXTRA_TITLE, if (csv) "lemma-phrases.csv" else "lemma-backup.json")
        startActivityForResult(i, if (csv) REQ_EXPORT_CSV else REQ_EXPORT_JSON)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        when (requestCode) {
            REQ_IMPORT -> importFrom(uri)
            REQ_EXPORT_CSV -> writeTo(uri, buildCsv())
            REQ_EXPORT_JSON -> writeTo(uri, buildBackup())
        }
    }

    private fun readAll(uri: Uri): String {
        val sb = StringBuilder()
        contentResolver.openInputStream(uri)?.use { input ->
            BufferedReader(InputStreamReader(input, Charsets.UTF_8)).forEachLine { sb.append(it).append('\n') }
        }
        return sb.toString()
    }

    private fun writeTo(uri: Uri, content: String) {
        contentResolver.openOutputStream(uri, "wt")?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
        Toast.makeText(this, "Saved.", Toast.LENGTH_SHORT).show()
    }

    private fun importFrom(uri: Uri) {
        val raw = readAll(uri).trim()
        var added = 0; var updated = 0
        try {
            if (raw.startsWith("{")) {
                val rootObj = JSONObject(raw)
                val arr = rootObj.getJSONArray("phrases")
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val sc = o.getString("shortcut")
                    val existing = db.findByShortcut(sc)
                    val p = existing ?: Phrase()
                    p.shortcut = sc
                    p.phrase = o.optString("phrase", "")
                    p.note = o.optString("note", "")
                    p.kind = o.optInt("kind", 0)
                    // Backup format 2 carries the per-phrase settings and the
                    // pin; format 1 files simply do not have these keys.
                    if (o.has("oSmartCase")) p.oSmartCase = o.optInt("oSmartCase", -1)
                    if (o.has("oAppendSpace")) p.oAppendSpace = o.optInt("oAppendSpace", -1)
                    if (o.has("oTrigger")) p.oTrigger = o.optInt("oTrigger", -1)
                    if (o.has("oInstant")) p.oInstant = o.optInt("oInstant", -1)
                    if (o.has("oWithinWords")) p.oWithinWords = o.optInt("oWithinWords", -1)
                    if (o.has("oUndo")) p.oUndo = o.optInt("oUndo", -1)
                    if (o.has("pinned")) p.pinned = o.optInt("pinned", 0)
                    val id = db.save(p)
                    val items = o.optJSONArray("items")
                    if (p.kind == 1 && items != null) {
                        val list = ArrayList<String>()
                        for (j in 0 until items.length()) list.add(items.getString(j))
                        db.setListItems(id, list)
                    }
                    if (existing == null) added++ else updated++
                }
            } else {
                // CSV: shortcut,phrase[,note] — the format Texpand exports.
                // Parsed as a whole document, so a quoted phrase may contain
                // commas and line breaks; 1.0 read it line by line and cut
                // those phrases apart.
                for (cells in parseCsv(raw)) {
                    if (cells.size < 2) continue
                    val sc = cells[0].trim()
                    if (sc.isEmpty() || sc.equals("shortcut", true)) continue
                    val existing = db.findByShortcut(sc)
                    val p = existing ?: Phrase()
                    p.shortcut = sc
                    p.phrase = cells[1]
                    if (cells.size > 2) p.note = cells[2]
                    db.save(p)
                    if (existing == null) added++ else updated++
                }
            }
            Toast.makeText(this, "Imported: $added new, $updated updated.", Toast.LENGTH_LONG).show()
            refreshList()
        } catch (e: Exception) {
            Toast.makeText(this, "That file could not be read: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    /** A whole-document CSV reader: quotes protect commas and line breaks. */
    private fun parseCsv(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        var cur = StringBuilder()
        var inQuotes = false
        var i = 0
        fun endCell() { row.add(cur.toString()); cur = StringBuilder() }
        fun endRow() { endCell(); if (row.any { it.isNotBlank() }) rows.add(row); row = ArrayList() }
        while (i < text.length) {
            val ch = text[i]
            when {
                inQuotes && ch == '"' && i + 1 < text.length && text[i + 1] == '"' -> { cur.append('"'); i++ }
                ch == '"' -> inQuotes = !inQuotes
                !inQuotes && ch == ',' -> endCell()
                !inQuotes && ch == '\n' -> endRow()
                !inQuotes && ch == '\r' -> Unit
                else -> cur.append(ch)
            }
            i++
        }
        if (cur.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    private fun csvCell(s: String): String =
        if (s.contains(',') || s.contains('"') || s.contains('\n')) "\"" + s.replace("\"", "\"\"") + "\"" else s

    private fun buildCsv(): String {
        val sb = StringBuilder("shortcut,phrase,note\n")
        for (p in db.allPhrases()) {
            if (p.kind != 0) continue
            sb.append(csvCell(p.shortcut)).append(',').append(csvCell(p.phrase)).append(',').append(csvCell(p.note)).append('\n')
        }
        return sb.toString()
    }

    private fun buildBackup(): String {
        val rootObj = JSONObject()
        rootObj.put("app", "Lemma")
        rootObj.put("version", 2)
        val arr = JSONArray()
        for (p in db.allPhrases()) {
            val o = JSONObject()
            o.put("shortcut", p.shortcut); o.put("phrase", p.phrase); o.put("note", p.note); o.put("kind", p.kind)
            o.put("oSmartCase", p.oSmartCase); o.put("oAppendSpace", p.oAppendSpace)
            o.put("oTrigger", p.oTrigger); o.put("oInstant", p.oInstant)
            o.put("oWithinWords", p.oWithinWords); o.put("oUndo", p.oUndo)
            o.put("pinned", p.pinned)
            if (p.kind == 1) {
                val items = JSONArray()
                db.listItems(p.id).forEach { items.put(it) }
                o.put("items", items)
            }
            arr.put(o)
        }
        rootObj.put("phrases", arr)
        return rootObj.toString(2)
    }

    companion object {
        private const val REQ_IMPORT = 501
        private const val REQ_EXPORT_CSV = 502
        private const val REQ_EXPORT_JSON = 503
    }
}
