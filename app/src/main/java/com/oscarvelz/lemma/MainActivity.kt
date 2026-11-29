package com.oscarvelz.lemma

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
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
    private var query: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = LemmaDb(this)
        prefs = Prefs(this)
        CompanionService.start(this)
        Persistence.armWatchdog(this)
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        refreshList()
    }

    private fun buildUi() {
        val root = Ui.root(this)
        Ui.title(root, "Lemma")
        Ui.subtitle(root, "Type a shortcut anywhere. Lemma writes the whole phrase.")

        val status = Ui.card(root)
        val alive = prefs.serviceAlive && Persistence.accessibilityEnabled(this)
        Ui.text(
            status,
            if (alive) "The engine is on." else "The engine is off. Open Survival and repair it.",
            15f, if (alive) Ui.GREEN else Ui.RED, bold = true
        )
        Ui.text(status, "${db.count()} phrases saved · ${prefs.expansionsTotal} expansions so far", 13f, Ui.MUTED)
        Ui.button(status, "Survival") { startActivity(Intent(this, SurvivalActivity::class.java)) }
        Ui.ghostButton(status, "Open the assistant (needs the engine on)") { CompanionService.showAssistant(this) }

        val actions = Ui.card(root)
        Ui.button(actions, "New phrase") { startActivity(Intent(this, PhraseEditActivity::class.java)) }
        Ui.ghostButton(actions, "Settings") { startActivity(Intent(this, SettingsActivity::class.java)) }
        Ui.ghostButton(actions, "Import CSV or backup") { pickImport() }
        Ui.ghostButton(actions, "Export CSV") { pickExport(csv = true) }
        Ui.ghostButton(actions, "Export full backup") { pickExport(csv = false) }

        val search = EditText(this)
        search.hint = "Search shortcuts, phrases, notes…"
        search.setTextColor(Ui.TEXT)
        search.setHintTextColor(Ui.MUTED)
        search.setSingleLine(true)
        root.addView(search)
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { query = s?.toString()?.trim() ?: ""; refreshList() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })

        listBox = LinearLayout(this)
        listBox.orientation = LinearLayout.VERTICAL
        root.addView(listBox)
    }

    private fun refreshList() {
        if (!::listBox.isInitialized) return
        listBox.removeAllViews()
        val items = if (query.isEmpty()) db.allPhrases() else db.search(query)
        if (items.isEmpty()) {
            Ui.text(listBox, "No phrases found.", 14f, Ui.MUTED)
            return
        }
        for (p in items) {
            val c = Ui.card(listBox)
            val head = if (p.kind == 1) "${p.shortcut}  ·  list of ${db.listItems(p.id).size}" else p.shortcut
            Ui.text(c, head, 16f, Ui.GOLD, bold = true)
            if (p.kind == 0) Ui.text(c, p.phrase, 14f, Ui.TEXT)
            if (p.note.isNotEmpty()) Ui.text(c, p.note, 13f, Ui.MUTED)
            c.setOnClickListener {
                val i = Intent(this, PhraseEditActivity::class.java)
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
                for (line in raw.lines()) {
                    if (line.isBlank()) continue
                    val cells = parseCsvLine(line)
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

    private fun parseCsvLine(line: String): List<String> {
        val out = ArrayList<String>()
        var cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                inQuotes && ch == '"' && i + 1 < line.length && line[i + 1] == '"' -> { cur.append('"'); i++ }
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> { out.add(cur.toString()); cur = StringBuilder() }
                else -> cur.append(ch)
            }
            i++
        }
        out.add(cur.toString())
        return out
    }

    private fun csvCell(s: String): String =
        if (s.contains(',') || s.contains('"') || s.contains('\n')) "\"" + s.replace("\"", "\"\"") + "\"" else s

    private fun buildCsv(): String {
        val sb = StringBuilder("shortcut,phrase,note\n")
        for (p in db.allPhrases()) {
            if (p.kind == 1) continue
            sb.append(csvCell(p.shortcut)).append(',').append(csvCell(p.phrase)).append(',').append(csvCell(p.note)).append('\n')
        }
        return sb.toString()
    }

    private fun buildBackup(): String {
        val rootObj = JSONObject()
        rootObj.put("app", "Lemma")
        rootObj.put("version", 1)
        val arr = JSONArray()
        for (p in db.allPhrases()) {
            val o = JSONObject()
            o.put("shortcut", p.shortcut); o.put("phrase", p.phrase); o.put("note", p.note); o.put("kind", p.kind)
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
