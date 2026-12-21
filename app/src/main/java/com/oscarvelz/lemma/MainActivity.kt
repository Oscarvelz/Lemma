package com.oscarvelz.lemma

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : Activity() {

    private lateinit var db: LemmaDb
    private lateinit var prefs: Prefs
    private lateinit var listBox: LinearLayout
    private var phrasesLabel: android.widget.TextView? = null
    private var headerCard: LinearLayout? = null
    private var setupCard: LinearLayout? = null
    private var searchField: EditText? = null
    private var query: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.boot(this)
        db = LemmaDb(this)
        prefs = Prefs(this)
        CompanionService.start(this)
        Persistence.armWatchdog(this)
        buildUi()
        askNotificationsOnce()
    }

    override fun onResume() {
        super.onResume()
        Ui.ensureTheme(this)
        renderHeader()
        renderSetup()
        refreshList()
    }

    /**
     * Android 13+ lets the user silence an app that never asks. Lemma's
     * repair alert rides on notifications, so the permission is asked
     * once, here, where the user first lands.
     */
    private fun askNotificationsOnce() {
        if (Build.VERSION.SDK_INT < 33) return
        if (prefs.askedNotifPermission) return
        prefs.askedNotifPermission = true
        if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            try { requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 910) } catch (_: Exception) {}
        }
    }

    private fun buildUi() {
        val root = Ui.root(this)

        // Header: the medallion, the name, and one status line. It is
        // rendered by renderHeader() and re-rendered on every resume, so
        // the state it shows is the live one, never a photograph taken
        // when the screen was built.
        headerCard = Ui.card(root)
        renderHeader()

        // First run: while either half of the setup is missing, Home
        // carries the steps themselves, each with its door. When both
        // pass, the card is gone and the header alone carries the state.
        setupCard = Ui.card(root)
        renderSetup()

        // Create: the making of new things, one territory.
        val create = Ui.card(root)
        Ui.sectionLabel(create, "Create")
        Ui.button(create, "New phrase") { startActivity(Intent(this, PhraseEditActivity::class.java)) }
        val tier2 = Ui.rowOfTwo(create)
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
        Ui.ghostButton(rightCell, "New image") { startActivity(Intent(this, ImageEditActivity::class.java)) }
        Ui.navRow(create, "New phrase from the clipboard") {
            val clip = Variables.clipboardText(this)
            if (clip.isBlank()) {
                Toast.makeText(this, "The clipboard is empty. Copy some text first.", Toast.LENGTH_LONG).show()
            } else {
                val i = Intent(this, PhraseEditActivity::class.java)
                i.putExtra("prefill_phrase", clip)
                startActivity(i)
            }
        }

        // Doors and data: where the app takes you, and where its book moves.
        val doors = Ui.card(root)
        Ui.sectionLabel(doors, "Doors and data")
        Ui.navRow(doors, "Open the assistant") {
            // A door into a dead engine used to fail in total silence. When
            // the engine is off, the door leads to the repair screen.
            if (EngineState.engineOn(this)) CompanionService.showAssistant(this)
            else startActivity(Intent(this, SurvivalActivity::class.java))
        }
        Ui.navRow(doors, "Survival — keep the engine alive") { startActivity(Intent(this, SurvivalActivity::class.java)) }
        Ui.navRow(doors, "Import or restore") { pickImport() }
        Ui.navRow(doors, "Export") {
            Ui.choose(
                this, "Export",
                listOf("CSV (phrases only)", "Full backup (everything)")
            ) { which -> pickExport(csv = which == 0) }
        }
        Ui.navRow(doors, "Settings") { startActivity(Intent(this, SettingsActivity::class.java)) }

        // Your phrases: the search lives inside the card, and so do the rows.
        val searchCard = Ui.card(root)
        phrasesLabel = Ui.sectionLabel(searchCard, "Your phrases")
        Ui.text(searchCard, "Tap a row to edit it. Hold it to delete it.", 12f, Ui.MUTED)
        val search = Ui.field(searchCard, "Search shortcuts, phrases, notes…")
        searchField = search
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
     * The setup steps, present only while one of them fails: turn on
     * accessibility, allow unrestricted battery. Each step is a row with
     * its number and its door; the last line tells the user how to know
     * it worked.
     */
    private fun renderSetup() {
        val card = setupCard ?: return
        card.removeAllViews()
        val a11y = Persistence.accessibilityEnabled(this)
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val batteryOk = pm.isIgnoringBatteryOptimizations(packageName)
        if (a11y && batteryOk) {
            card.visibility = View.GONE
            return
        }
        card.visibility = View.VISIBLE
        Ui.sectionLabel(card, "Set up Lemma")
        var step = 0
        if (!a11y) {
            step++
            Ui.text(card, "Step $step. Turn on accessibility, so Lemma can watch for your shortcuts.", 14f, Ui.TEXT)
            Ui.button(card, "Open accessibility settings") {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        if (!batteryOk) {
            step++
            Ui.text(card, "Step $step. Let Lemma use the battery without restrictions, so the phone does not put it to sleep.", 14f, Ui.TEXT)
            Ui.button(card, "Ask for unrestricted battery") {
                val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                i.data = Uri.parse("package:$packageName")
                startActivity(i)
            }
        }
        Ui.text(card, "Then type gm in any app: the greeting expands, and you know it works.", 13f, Ui.MUTED)
    }

    /**
     * The header, drawn from the one liveness truth (EngineState) that
     * Survival also reads. When the engine is off the whole card is the
     * door to Survival, and its border says so; when it is on, the card
     * is not a dead button.
     */
    private fun renderHeader() {
        val header = headerCard ?: return
        header.removeAllViews()
        val alive = EngineState.engineOn(this)
        val headRow = LinearLayout(this)
        headRow.orientation = LinearLayout.HORIZONTAL
        headRow.gravity = android.view.Gravity.CENTER_VERTICAL
        val icon = android.widget.ImageView(this)
        try { icon.setImageResource(R.drawable.ic_medallion) } catch (_: Exception) {}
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
        val total = db.count()
        phrasesLabel?.text = "YOUR PHRASES · $total"
        val items = if (query.isEmpty()) db.allPhrases() else db.search(query)
        if (items.isEmpty()) {
            // An empty library and a failed search are different facts and
            // get different states, each with its way forward.
            if (query.isEmpty() && total == 0) {
                Ui.text(listBox, "No phrases yet.", 14f, Ui.MUTED)
                Ui.ghostButton(listBox, "New phrase") {
                    startActivity(Intent(this, PhraseEditActivity::class.java))
                }
            } else {
                Ui.text(listBox, "Nothing matches “$query”.", 14f, Ui.MUTED)
                Ui.navRow(listBox, "Clear the search") { searchField?.setText("") }
            }
            return
        }
        val counts = db.listItemCounts()
        val firstItems = db.listFirstItems()
        for (p in items) {
            val c = Ui.rowCard(listBox)
            val headRow = LinearLayout(this)
            headRow.orientation = LinearLayout.HORIZONTAL
            headRow.gravity = android.view.Gravity.CENTER_VERTICAL
            if (p.kind == 3) {
                val iv = android.widget.ImageView(this)
                try {
                    val bmp = android.graphics.BitmapFactory.decodeFile(Images.file(this, p.phrase).absolutePath)
                    if (bmp != null) iv.setImageBitmap(bmp)
                } catch (_: Exception) {}
                val ilp = LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40))
                ilp.rightMargin = Ui.dp(this, 10)
                headRow.addView(iv, ilp)
            }
            val sc = android.widget.TextView(this)
            sc.text = p.shortcut
            sc.textSize = 16f
            sc.setTextColor(Ui.GOLD)
            sc.setTypeface(sc.typeface, android.graphics.Typeface.BOLD)
            sc.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            headRow.addView(sc)
            val tagText = when (p.kind) {
                1 -> "list · ${counts[p.id] ?: 0}"
                2 -> "action · ${Actions.decode(p.phrase).size} steps"
                3 -> "image"
                else -> ""
            }
            if (tagText.isNotEmpty()) {
                val tagTv = android.widget.TextView(this)
                tagTv.text = tagText
                tagTv.textSize = 11f
                tagTv.setTextColor(Ui.GOLD)
                val tb = android.graphics.drawable.GradientDrawable()
                tb.setColor(Ui.GOLD_TINT)
                tb.cornerRadius = Ui.dp(this, 8).toFloat()
                tb.setStroke(1, Ui.borderOf(Ui.GOLD))
                tagTv.background = tb
                tagTv.setPadding(Ui.dp(this, 8), Ui.dp(this, 3), Ui.dp(this, 8), Ui.dp(this, 3))
                headRow.addView(tagTv)
            }
            if (p.pinned == 1) {
                val star = android.widget.TextView(this)
                star.text = "★"
                star.textSize = 14f
                star.setTextColor(Ui.GOLD)
                star.gravity = android.view.Gravity.CENTER
                val slp = LinearLayout.LayoutParams(Ui.dp(this, 24), LinearLayout.LayoutParams.WRAP_CONTENT)
                headRow.addView(star, slp)
            }
            c.addView(headRow)
            // One body line: the row is a door, not a data dump. The full
            // text, the note and the counters live in the editor.
            val bodyText = when (p.kind) {
                0 -> p.phrase
                1 -> firstItems[p.id] ?: ""
                2 -> Actions.decode(p.phrase).take(3).joinToString("  ·  ") { Actions.describe(it) }
                else -> ""
            }
            if (bodyText.isNotEmpty()) {
                val body = Ui.text(c, bodyText, 14f, Ui.TEXT)
                body.maxLines = 1
                body.ellipsize = android.text.TextUtils.TruncateAt.END
            }
            if (p.note.isNotEmpty()) {
                val note = Ui.text(c, p.note, 12f, Ui.MUTED)
                note.setTypeface(note.typeface, android.graphics.Typeface.ITALIC)
                note.maxLines = 1
                note.ellipsize = android.text.TextUtils.TruncateAt.END
            }
            Ui.pressable(c)
            c.setOnClickListener {
                val i = Intent(
                    this, when (p.kind) {
                        2 -> ActionEditActivity::class.java
                        3 -> ImageEditActivity::class.java
                        else -> PhraseEditActivity::class.java
                    }
                )
                i.putExtra("id", p.id)
                startActivity(i)
            }
            c.setOnLongClickListener {
                Ui.confirm(
                    this, "Delete “${p.shortcut}”?", null,
                    confirmLabel = "Delete", danger = true
                ) {
                    if (p.kind == 3) Images.delete(this, p.phrase)
                    db.delete(p.id)
                    refreshList()
                }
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

    private fun writeTo(uri: Uri, content: String) {
        contentResolver.openOutputStream(uri, "wt")?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
        Toast.makeText(this, "Saved.", Toast.LENGTH_SHORT).show()
    }

    /**
     * The file is read as bytes and recognized by its content (see
     * Importer): until 1.6 it was read as text whatever it was, and a
     * Texpand backup ZIP was shredded into 26 garbage phrases behind a
     * success message.
     */
    private fun importFrom(uri: Uri) {
        val bytes = try {
            contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } catch (_: Exception) {
            null
        }
        if (bytes == null) {
            Ui.inform(this, "Import", "That file could not be opened. Nothing was imported.")
            return
        }
        val report = Importer.import(this, db, bytes)
        Ui.inform(this, "Import", report)
        refreshList()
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
        rootObj.put("version", 3)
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
            if (p.kind == 3) {
                // Format 3: an image shortcut carries its picture, encoded.
                val bytes = Images.read(this, p.phrase)
                if (bytes != null) {
                    o.put("image64", android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP))
                    o.put("imageExt", p.phrase.substringAfterLast('.', "jpg"))
                }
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
