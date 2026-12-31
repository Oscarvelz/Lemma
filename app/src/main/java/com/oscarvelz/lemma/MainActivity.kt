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
    private var updateCard: LinearLayout? = null
    private var searchField: EditText? = null
    private var query: String = ""
    private var captionView: android.widget.TextView? = null
    private var filterBox: LinearLayout? = null
    private var createBox: LinearLayout? = null

    // The bottom tabs, as in the original app: the essentials below, one
    // ficha per kind. 0 phrases and lists, 1 images, 2 actions, 3 clipboard.
    private var tab: Int = 0
    private var tabCells: List<LinearLayout> = emptyList()
    private var categoryFilter: String? = null
    private var shownCount: Int = PAGE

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
        renderUpdate()
        refreshList()
        // The update watch looks on opening, throttled inside, and
        // repaints its card when the look lands (1.9.40).
        UpdateCheck.maybe(this) { renderUpdate() }
    }

    // Android lets only the focused window read the clipboard, and
    // onResume comes before the focus: returning to this shelf after
    // copying something elsewhere showed an empty clipboard.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && tab == 3) refreshList()
    }

    /** The update card: the news of a newer Lemma, with its door. */
    private fun renderUpdate() {
        val card = updateCard ?: return
        card.removeAllViews()
        val name = prefs.updateName
        // Judged against what is installed now: after updating, the card
        // kept announcing the version already in hand for hours.
        if (name.isEmpty() || prefs.updateUrl.isEmpty() ||
            !UpdateCheck.newer(name, UpdateCheck.installedName(this))
        ) {
            card.visibility = View.GONE
            return
        }
        card.visibility = View.VISIBLE
        Ui.sectionLabel(card, "Versión nueva")
        Ui.text(card, "Lemma $name ya salió.", 15f, Ui.TEXT, bold = true)
        Ui.explain(card, "El archivo se descarga y el instalador del sistema te pide la confirmación final.")
        lateinit var btn: android.widget.Button
        btn = Ui.button(card, "Descargar e instalar") {
            btn.isEnabled = false
            btn.text = "Descargando…"
            UpdateCheck.downloadAndInstall(this) { ok ->
                if (!ok) Toast.makeText(this, "La descarga falló. Inténtalo de nuevo.", Toast.LENGTH_LONG).show()
                renderUpdate()
            }
        }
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
        // Home's shell, built for the tab bar the design brief settled:
        // the content scrolls, and under a full-width hairline sits the
        // plinth, a SUNKEN base the width of the screen, radius zero,
        // carrying the four tabs. It is architecture, not a card.
        val outer = LinearLayout(this)
        outer.orientation = LinearLayout.VERTICAL
        outer.setBackgroundColor(Ui.BG)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(Ui.dp(this, 16), Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 20))
        val scroll = android.widget.ScrollView(this)
        scroll.setBackgroundColor(Ui.BG)
        scroll.addView(root)
        outer.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        val hairline = View(this)
        hairline.setBackgroundColor(Ui.STROKE)
        outer.addView(hairline, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)))
        val barBox = LinearLayout(this)
        barBox.orientation = LinearLayout.HORIZONTAL
        barBox.setBackgroundColor(Ui.SUNKEN)
        barBox.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8))
        barBox.setOnApplyWindowInsetsListener { v, insets ->
            v.setPadding(
                Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12),
                Ui.dp(this, 8) + insets.systemWindowInsetBottom
            )
            insets
        }
        outer.addView(barBox)
        setContentView(outer)

        // The shelves are reached by their tabs alone. A sideways
        // swipe that travelled between them in a loop shipped in
        // 1.9.30 and was removed in 1.9.32 by Oscar's word the same
        // morning: "I don't need it." The tap keeps its short
        // settle-in; no gesture travels.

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

        // The update watch's card (1.9.40): it stands only while a
        // newer version of Lemma is known to exist, carrying the
        // news and its door, and is gone the rest of the time.
        updateCard = Ui.card(root)
        renderUpdate()

        // The open shelf's creation door lives here, between setup and
        // the library, inside its own territory. renderCreate() draws
        // it for the shelf in front: creation belongs to the shelf,
        // never to a global card.
        createBox = Ui.card(root)

        // Your phrases: the search lives inside the card, and so do the rows.
        val searchCard = Ui.card(root)
        phrasesLabel = Ui.sectionLabel(searchCard, "Tus frases")
        captionView = Ui.text(searchCard, "Toca una fila para editarla. Manténla para eliminarla.", 12f, Ui.MUTED)
        // The search stands first and the category below it
        // (Oscar's order, 2026-12-22): the field you type in leads,
        // the filter follows.
        val search = Ui.searchField(searchCard, "Buscar atajos, frases, notas")
        searchField = search
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim() ?: ""
                shownCount = PAGE
                refreshList()
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        filterBox = LinearLayout(this)
        filterBox?.orientation = LinearLayout.VERTICAL
        searchCard.addView(filterBox)

        // The premium divider closes the controls and opens the
        // list (Oscar's mark on his photo, 2026-12-22): the accent
        // at 45%, fading at both ends (wrap law rule 16).
        Ui.premiumDivider(searchCard)

        listBox = LinearLayout(this)
        listBox.orientation = LinearLayout.VERTICAL
        searchCard.addView(listBox)

        // Doors and data no longer sits on this screen: it lives behind
        // the icon in the header's top right corner (see showDoors()).

        // First run of 1.4: two example actions so the new kind can be tried
        // the minute it lands. sel3 selects the last three words; cp3 selects
        // and copies them.
        if (!prefs.seededActions) {
            if (db.allPhrases().none { it.kind == 2 }) {
                val sel = Phrase()
                sel.shortcut = "sel3"
                sel.kind = 2
                sel.phrase = Actions.encode(listOf(AStep("select_words_back", "3")))
                sel.note = "Acción de ejemplo: seleccionar las últimas tres palabras"
                db.save(sel)
                val cp = Phrase()
                cp.shortcut = "cp3"
                cp.kind = 2
                cp.phrase = Actions.encode(listOf(AStep("select_words_back", "3"), AStep("copy_selection")))
                cp.note = "Acción de ejemplo: copiar las últimas tres palabras"
                db.save(cp)
            }
            prefs.seededActions = true
        }

        // The tab cells: an engraved-line icon over its label, centered,
        // in the plinth. renderTabs() dresses the active one as a keycap.
        val tabIcons = listOf(
            R.drawable.ic_tab_phrases, R.drawable.ic_tab_images,
            R.drawable.ic_tab_actions, R.drawable.ic_tab_clipboard
        )
        val tabNames = listOf("Frases", "Imágenes", "Acciones", "Portapapeles")
        val cells = ArrayList<LinearLayout>()
        for (i in tabNames.indices) {
            val cell = LinearLayout(this)
            cell.orientation = LinearLayout.VERTICAL
            cell.gravity = android.view.Gravity.CENTER
            val clp = LinearLayout.LayoutParams(0, Ui.dp(this, 56), 1f)
            clp.leftMargin = Ui.dp(this, 2)
            clp.rightMargin = Ui.dp(this, 2)
            cell.layoutParams = clp
            cell.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 5))
            cell.contentDescription = "Ficha ${tabNames[i]}"
            val icon = android.widget.ImageView(this)
            icon.setImageResource(tabIcons[i])
            cell.addView(icon, LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24)))
            val label = android.widget.TextView(this)
            label.text = tabNames[i]
            label.textSize = 11f
            label.gravity = android.view.Gravity.CENTER
            val llp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            llp.topMargin = Ui.dp(this, 3)
            cell.addView(label, llp)
            cell.setOnClickListener {
                if (tab != i) goToTab(i, if (i > tab) 1 else -1)
            }
            cells.add(cell)
            barBox.addView(cell)
        }
        tabCells = cells
    }

    /**
     * Travel to a shelf, wrapping at the ends: the shelves form a
     * loop, so the next shelf after Clipboard is Phrases again.
     * [dir] is the side the new shelf enters from, +1 when travel
     * moves forward through the loop, -1 when it moves back.
     */
    private fun goToTab(next: Int, dir: Int) {
        val target = ((next % 4) + 4) % 4
        if (target == tab) return
        tab = target
        shownCount = PAGE
        refreshList()
        animateShelf(dir)
    }

    /**
     * The shelf settles in from the side of travel instead of
     * cutting hard: a short slide with a fade, on the creation
     * door and the library card together. The header and the
     * setup card stand still; they are not part of the shelf.
     */
    private fun animateShelf(dir: Int) {
        val scale = try {
            android.provider.Settings.Global.getFloat(
                contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
            )
        } catch (_: Exception) { 1f }
        if (scale == 0f) return
        val card = listBox?.parent as? View
        for (v in listOfNotNull(createBox, card)) {
            v.animate().cancel()
            v.translationX = dir * Ui.dp(this, 56).toFloat()
            v.alpha = 0f
            v.animate()
                .translationX(0f)
                .alpha(1f)
                .setDuration(190)
                .setInterpolator(android.view.animation.DecelerateInterpolator())
                .start()
        }
    }

    private fun renderTabs() {
        val tint20 = android.graphics.Color.argb(
            51,
            android.graphics.Color.red(Ui.GOLD),
            android.graphics.Color.green(Ui.GOLD),
            android.graphics.Color.blue(Ui.GOLD)
        )
        for ((i, cell) in tabCells.withIndex()) {
            val active = i == tab
            val icon = cell.getChildAt(0) as android.widget.ImageView
            val label = cell.getChildAt(1) as android.widget.TextView
            // The active Actions cell carries the filled front chevron.
            if (i == 2) {
                icon.setImageResource(if (active) R.drawable.ic_tab_actions_active else R.drawable.ic_tab_actions)
            }
            icon.setColorFilter(
                if (active) Ui.GOLD else Ui.MUTED,
                android.graphics.PorterDuff.Mode.SRC_IN
            )
            label.setTextColor(if (active) Ui.GOLD else Ui.MUTED)
            label.setTypeface(label.typeface, if (active) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
            cell.isSelected = active
            fun cellBg(color: Int, withBorder: Boolean): android.graphics.drawable.GradientDrawable {
                val d = android.graphics.drawable.GradientDrawable()
                d.setColor(color)
                d.cornerRadius = Ui.dp(this, 12).toFloat()
                if (withBorder) d.setStroke(1, Ui.borderOf(Ui.GOLD))
                return d
            }
            val states = android.graphics.drawable.StateListDrawable()
            states.addState(
                intArrayOf(android.R.attr.state_pressed),
                if (active) cellBg(tint20, true) else cellBg(Ui.CARD, false)
            )
            states.addState(
                intArrayOf(),
                if (active) cellBg(Ui.GOLD_TINT, true) else cellBg(android.graphics.Color.TRANSPARENT, false)
            )
            cell.background = states
        }
        // Search and the editing caption belong to the library tabs; the
        // clipboard tab carries its own instructions.
        val lib = tab != 3
        searchField?.visibility = if (lib) View.VISIBLE else View.GONE
        captionView?.text = if (lib) {
            "Toca una fila para editarla. Manténla para eliminarla."
        } else {
            "Toca una copia para devolverla al portapapeles. Mantén una copia guardada para eliminarla."
        }
    }

    /**
     * The open shelf's creation door: one filled primary action, drawn
     * for the shelf in front. While setup is incomplete its repair owns
     * the filled treatment, and the door steps down to tint, so the
     * screen never carries two filled gold actions at once.
     */
    private fun renderCreate() {
        val box = createBox ?: return
        box.removeAllViews()
        if (tab == 3) {
            box.visibility = View.GONE
            return
        }
        box.visibility = View.VISIBLE
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val setupDone = Persistence.accessibilityEnabled(this) &&
            pm.isIgnoringBatteryOptimizations(packageName)
        val label = when (tab) {
            1 -> "Imagen nueva"
            2 -> "Acción nueva"
            else -> "Frase nueva"
        }
        val target = when (tab) {
            1 -> ImageEditActivity::class.java
            2 -> ActionEditActivity::class.java
            else -> PhraseEditActivity::class.java
        }
        box.addView(doorGroup(label, setupDone) { startActivity(Intent(this, target)) })
        if (tab == 0) {
            // The two bubbles breathe: a real gap between the filled
            // door and the clipboard row under it.
            val row = Ui.navRow(box, "Frase nueva desde el portapapeles") {
                val clip = Variables.clipboardText(this)
                if (clip.isBlank()) {
                    Toast.makeText(this, "El portapapeles está vacío. Copia un texto primero.", Toast.LENGTH_LONG).show()
                } else {
                    val i = Intent(this, PhraseEditActivity::class.java)
                    i.putExtra("prefill_phrase", clip)
                    startActivity(i)
                }
            }
            (row.layoutParams as? LinearLayout.LayoutParams)?.topMargin = Ui.dp(this, 12)
        }
    }

    /**
     * The creation door as one centered group: the plus and the label
     * sit together in the middle of the button, not a plus stranded at
     * the left edge with the label centered without it.
     */
    private fun doorGroup(label: String, filled: Boolean, onClick: () -> Unit): LinearLayout {
        val host = LinearLayout(this)
        host.orientation = LinearLayout.HORIZONTAL
        host.gravity = android.view.Gravity.CENTER
        host.minimumHeight = Ui.dp(this, 52)
        fun grad(top: Int, bottom: Int): android.graphics.drawable.GradientDrawable {
            val d = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(top, bottom)
            )
            d.cornerRadius = Ui.dp(this, 12).toFloat()
            return d
        }
        fun tintBox(pressed: Boolean): android.graphics.drawable.GradientDrawable {
            val d = android.graphics.drawable.GradientDrawable()
            d.setColor(if (pressed) Ui.pressedTintOf(Ui.GOLD) else Ui.GOLD_TINT)
            d.cornerRadius = Ui.dp(this, 12).toFloat()
            d.setStroke(1, Ui.borderOf(Ui.GOLD))
            return d
        }
        val states = android.graphics.drawable.StateListDrawable()
        if (filled) {
            states.addState(intArrayOf(android.R.attr.state_pressed), grad(Ui.ACCENT_LO, Ui.ACCENT_HI))
            states.addState(intArrayOf(), grad(Ui.ACCENT_HI, Ui.ACCENT_LO))
        } else {
            states.addState(intArrayOf(android.R.attr.state_pressed), tintBox(true))
            states.addState(intArrayOf(), tintBox(false))
        }
        host.background = states
        val fg = if (filled) Ui.ON_ACCENT else Ui.GOLD
        val plus = android.widget.ImageView(this)
        plus.setImageResource(R.drawable.ic_plus)
        plus.setColorFilter(fg, android.graphics.PorterDuff.Mode.SRC_IN)
        host.addView(plus, LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)))
        val tv = android.widget.TextView(this)
        tv.text = label
        tv.textSize = 15f
        tv.setTextColor(fg)
        tv.setTypeface(tv.typeface, android.graphics.Typeface.BOLD)
        val tlp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        tlp.leftMargin = Ui.dp(this, 8)
        host.addView(tv, tlp)
        host.setOnClickListener { onClick() }
        return host
    }

    /**
     * Doors and data, behind the header's corner icon: the assistant,
     * Survival, import, export and settings, in one house list.
     */
    private fun showDoors() {
        val paused = prefs.enginePaused
        Ui.choose(
            this, "Puertas y datos",
            listOf(
                // The owner's off switch, first in the doors: one tap
                // turns Lemma off, one tap turns it back on.
                if (paused) "Encender Lemma" else "Apagar Lemma",
                "Abrir el asistente",
                "Supervivencia: mantener vivo el motor",
                "Importar o restaurar",
                "Exportar",
                "Ajustes"
            ),
            iconRes = R.drawable.ic_doors,
            itemIcons = listOf(
                R.drawable.ic_power, R.drawable.ic_medallion, R.drawable.ic_heart,
                R.drawable.ic_import, R.drawable.ic_export, R.drawable.ic_sliders
            )
        ) { which ->
            when (which) {
                0 -> {
                    prefs.enginePaused = !paused
                    CompanionService.start(this)
                    renderHeader()
                }
                // A door into a dead engine used to fail in total
                // silence. When the engine is off, it leads to repair.
                1 -> when {
                    // Paused by the owner: Survival would find nothing
                    // broken. The switch is on this very screen.
                    prefs.enginePaused -> Toast.makeText(
                        this, "Lemma está en pausa. Enciéndelo para abrir el asistente.", Toast.LENGTH_LONG
                    ).show()
                    EngineState.engineOn(this) -> CompanionService.showAssistant(this)
                    else -> startActivity(Intent(this, SurvivalActivity::class.java))
                }
                2 -> startActivity(Intent(this, SurvivalActivity::class.java))
                3 -> pickImport()
                4 -> Ui.choose(
                    this, "Exportar",
                    listOf("CSV (solo frases)", "Respaldo completo (todo)")
                ) { w -> pickExport(csv = w == 0) }
                5 -> startActivity(Intent(this, SettingsActivity::class.java))
            }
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
        Ui.sectionLabel(card, "Prepara Lemma")
        var step = 0
        var filledUsed = false
        if (!a11y) {
            step++
            val row = Ui.rowCard(card)
            Ui.text(row, "Paso $step. Enciende la accesibilidad, para que Lemma pueda vigilar tus atajos.", 15f, Ui.TEXT)
            Ui.button(row, "Abrir los ajustes de accesibilidad") {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            filledUsed = true
        }
        if (!batteryOk) {
            step++
            val row = Ui.rowCard(card)
            Ui.text(row, "Paso $step. Deja que Lemma use la batería sin restricciones, para que el teléfono no lo duerma.", 15f, Ui.TEXT)
            // One filled action per screen: while the first step waits,
            // the second step's door wears tint.
            if (filledUsed) {
                Ui.ghostButton(row, "Pedir batería sin restricciones") {
                    val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    i.data = Uri.parse("package:$packageName")
                    startActivity(i)
                }
            } else {
                Ui.button(row, "Pedir batería sin restricciones") {
                    val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    i.data = Uri.parse("package:$packageName")
                    startActivity(i)
                }
            }
        }
        Ui.text(card, "Luego escribe gm en cualquier app: el saludo se expande y sabes que funciona.", 12f, Ui.MUTED)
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
        val paused = prefs.enginePaused
        val alive = EngineState.engineOn(this) && !paused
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
        name.textSize = 22f
        name.setTextColor(Ui.GOLD)
        name.setTypeface(name.typeface, android.graphics.Typeface.BOLD)
        headText.addView(name)
        val statusLine = LinearLayout(this)
        statusLine.orientation = LinearLayout.HORIZONTAL
        statusLine.gravity = android.view.Gravity.CENTER_VERTICAL
        val dot = View(this)
        val dd = android.graphics.drawable.GradientDrawable()
        dd.shape = android.graphics.drawable.GradientDrawable.OVAL
        dd.setColor(if (paused) Ui.GOLD else if (alive) Ui.GREEN else Ui.RED)
        dot.background = dd
        val dlp = LinearLayout.LayoutParams(Ui.dp(this, 9), Ui.dp(this, 9))
        dlp.rightMargin = Ui.dp(this, 8)
        statusLine.addView(dot, dlp)
        val st = android.widget.TextView(this)
        st.text = when {
            paused -> "En pausa: toca para encender"
            alive -> "Motor encendido"
            else -> "Motor apagado: toca para reparar"
        }
        st.textSize = 12f
        st.setTextColor(Ui.MUTED)
        statusLine.addView(st)
        headText.addView(statusLine)
        headRow.addView(headText, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        // The doors live in the top right corner now, behind one icon
        // that holds them: tap it and they appear.
        val doorsBtn = LinearLayout(this)
        doorsBtn.orientation = LinearLayout.VERTICAL
        doorsBtn.gravity = android.view.Gravity.CENTER
        val dbBg = android.graphics.drawable.GradientDrawable()
        dbBg.setColor(Ui.GOLD_TINT)
        dbBg.cornerRadius = Ui.dp(this, 12).toFloat()
        dbBg.setStroke(1, Ui.borderOf(Ui.GOLD))
        doorsBtn.background = dbBg
        doorsBtn.contentDescription = "Puertas y datos"
        val doorsIcon = android.widget.ImageView(this)
        doorsIcon.setImageResource(R.drawable.ic_doors)
        doorsIcon.setColorFilter(Ui.GOLD, android.graphics.PorterDuff.Mode.SRC_IN)
        doorsBtn.addView(doorsIcon, LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24)))
        Ui.pressable(doorsBtn, 12)
        doorsBtn.setOnClickListener { showDoors() }
        headRow.addView(doorsBtn, LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)))
        header.addView(headRow)
        val hb = android.graphics.drawable.GradientDrawable()
        hb.setColor(Ui.CARD)
        hb.cornerRadius = Ui.dp(this, 16).toFloat()
        if (paused) {
            // Paused is the owner's own switch, not a failure: the card
            // wears the plain border and a tap turns Lemma back on.
            hb.setStroke(1, Ui.STROKE)
            header.background = hb
            header.setOnClickListener {
                prefs.enginePaused = false
                CompanionService.start(this)
                renderHeader()
            }
        } else if (alive) {
            hb.setStroke(1, Ui.STROKE)
            header.background = hb
            header.setOnClickListener(null)
            header.isClickable = false
        } else {
            // The off-state card is a door, so it answers the finger: the
            // same red-tinted border, with a pressed state under it.
            val stroke = android.graphics.Color.argb(115, android.graphics.Color.red(Ui.RED), android.graphics.Color.green(Ui.RED), android.graphics.Color.blue(Ui.RED))
            val normal = android.graphics.drawable.GradientDrawable()
            normal.setColor(Ui.CARD)
            normal.cornerRadius = Ui.dp(this, 16).toFloat()
            normal.setStroke(1, stroke)
            val pressed = android.graphics.drawable.GradientDrawable()
            pressed.setColor(Ui.RED_TINT)
            pressed.cornerRadius = Ui.dp(this, 16).toFloat()
            pressed.setStroke(1, stroke)
            val states = android.graphics.drawable.StateListDrawable()
            states.addState(intArrayOf(android.R.attr.state_pressed), pressed)
            states.addState(intArrayOf(), normal)
            header.background = states
            header.setOnClickListener { startActivity(Intent(this, SurvivalActivity::class.java)) }
        }
    }

    private fun refreshList() {
        if (!::listBox.isInitialized) return
        listBox.removeAllViews()
        renderTabs()
        renderCreate()
        if (tab == 3) {
            renderClipboard()
            return
        }
        // Only this tab's kinds are on this shelf.
        val kinds = when (tab) {
            1 -> setOf(3)
            2 -> setOf(2)
            else -> setOf(0, 1)
        }
        val all = db.allPhrases().filter { it.kind in kinds }
        phrasesLabel?.text = when (tab) {
            1 -> "IMÁGENES · ${all.size}"
            2 -> "ACCIONES · ${all.size}"
            else -> "FRASES · ${all.size}"
        }
        // A filter chosen on another shelf may not exist on this one;
        // a filter that matches nothing here is dropped, not carried.
        val cf0 = categoryFilter
        if (cf0 != null && all.none { it.category == cf0 }) categoryFilter = null
        renderFilter(all)
        var items = if (query.isEmpty()) all else db.search(query).filter { it.kind in kinds }
        val cf = categoryFilter
        if (cf != null) items = items.filter { it.category == cf }
        if (items.isEmpty()) {
            // An empty shelf, a failed search and an empty category are
            // three different facts, each with its way forward.
            when {
                query.isNotEmpty() -> {
                    Ui.text(listBox, "Nada coincide con «$query».", 14f, Ui.MUTED)
                    Ui.navRow(listBox, "Borrar la búsqueda") { searchField?.setText("") }
                }
                cf != null -> {
                    Ui.text(listBox, "Nada de esta categoría aquí.", 14f, Ui.MUTED)
                    Ui.navRow(listBox, "Mostrar todo") {
                        categoryFilter = null
                        shownCount = PAGE
                        refreshList()
                    }
                }
                else -> {
                    // No second creation door in the empty state: the
                    // shelf's own door above the library is the one door.
                    Ui.text(
                        listBox, when (tab) {
                            1 -> "Aún no hay imágenes."
                            2 -> "Aún no hay acciones."
                            else -> "Aún no hay frases."
                        }, 14f, Ui.MUTED
                    )
                }
            }
            return
        }
        val counts = db.listItemCounts()
        val firstItems = db.listFirstItems()
        // The list is built a page at a time. Until 1.7 every row of a
        // 480-phrase book was built as real views inside one ScrollView,
        // and scrolling that mountain is what froze on Oscar's phone.
        for (p in items.take(shownCount)) {
            val c = Ui.rowCard(listBox)
            val headRow = LinearLayout(this)
            headRow.orientation = LinearLayout.HORIZONTAL
            headRow.gravity = android.view.Gravity.CENTER_VERTICAL
            if (p.kind == 3) {
                val iv = android.widget.ImageView(this)
                try {
                    // The thumbnail is decoded at thumbnail size; decoding
                    // the full picture for a 40dp slot cost real frames.
                    val path = Images.file(this, p.phrase).absolutePath
                    val opts = android.graphics.BitmapFactory.Options()
                    opts.inJustDecodeBounds = true
                    android.graphics.BitmapFactory.decodeFile(path, opts)
                    var sample = 1
                    val target = Ui.dp(this, 48)
                    while (opts.outWidth / (sample * 2) >= target && opts.outHeight / (sample * 2) >= target) sample *= 2
                    opts.inJustDecodeBounds = false
                    opts.inSampleSize = sample
                    val bmp = android.graphics.BitmapFactory.decodeFile(path, opts)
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
                1 -> "lista · ${counts[p.id] ?: 0}"
                2 -> "acción · ${Actions.decode(p.phrase).size} pasos"
                3 -> "imagen"
                else -> ""
            }
            // The tags are small print now, not pills: two bordered boxes
            // on one line ate the row's air and its width (Oscar's
            // screenshot, 2026-12-21). Plain text, gold for the kind,
            // muted for the category.
            if (tagText.isNotEmpty()) {
                val tagTv = android.widget.TextView(this)
                tagTv.text = tagText
                tagTv.textSize = 11f
                tagTv.setTextColor(Ui.GOLD)
                headRow.addView(tagTv)
            }
            // Under its own filter the category names itself on every
            // row: pure repetition, so it is only printed under All.
            if (p.category.isNotEmpty() && categoryFilter == null) {
                val catTv = android.widget.TextView(this)
                catTv.text = p.category
                catTv.textSize = 11f
                catTv.setTextColor(Ui.MUTED)
                catTv.maxLines = 1
                catTv.ellipsize = android.text.TextUtils.TruncateAt.END
                val clp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                clp.leftMargin = Ui.dp(this, 8)
                headRow.addView(catTv, clp)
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
                    this, "¿Eliminar «${p.shortcut}»?", null,
                    confirmLabel = "Eliminar", danger = true
                ) {
                    if (p.kind == 3) Images.delete(this, p.phrase)
                    db.delete(p.id)
                    refreshList()
                }
                true
            }
        }
        if (items.size > shownCount) {
            Ui.navRow(listBox, "Mostrar más (${items.size - shownCount} más)") {
                shownCount += PAGE
                refreshList()
            }
        }
    }

    /** The category chips of this shelf: All, each category in use, No category. */
    /**
     * The category filter: one selector row that breathes, not a strip
     * of chips crowded against the search field (Oscar's screenshots,
     * 2026-12-21). The row names the standing selection with its count;
     * tapping it opens the chooser, where every category carries its
     * count and the biggest lead.
     */
    private fun renderFilter(tabItems: List<Phrase>) {
        val box = filterBox ?: return
        box.removeAllViews()
        val counts = tabItems.filter { it.category.isNotEmpty() }
            .groupingBy { it.category }.eachCount()
        if (counts.isEmpty()) {
            box.visibility = View.GONE
            return
        }
        box.visibility = View.VISIBLE
        val current = when (val cf = categoryFilter) {
            null -> "Todo · ${tabItems.size}"
            "" -> "Sin categoría · ${tabItems.count { it.category.isEmpty() }}"
            else -> "$cf · ${counts[cf] ?: 0}"
        }
        // The filter row wears its own dress (Oscar, 2026-12-22):
        // a tag at the left and the accent in its border and its
        // chevron, so it never reads as a twin of the search field
        // above it. Its ground is the common row ground: the solid
        // accent tint it wore first stood out too much, by his word
        // the same morning; the design stayed, only the ground
        // quieted.
        val host = Ui.rowCard(box)
        host.orientation = LinearLayout.HORIZONTAL
        host.gravity = android.view.Gravity.CENTER_VERTICAL
        host.minimumHeight = Ui.dp(this, 52)
        val bg = android.graphics.drawable.GradientDrawable()
        bg.setColor(Ui.SUNKEN)
        bg.cornerRadius = Ui.dp(this, 12).toFloat()
        bg.setStroke(Ui.dp(this, 1), Ui.borderOf(Ui.GOLD))
        host.background = bg
        val tag = android.widget.ImageView(this)
        try { tag.setImageResource(R.drawable.ic_tag) } catch (_: Exception) {}
        tag.setColorFilter(Ui.GOLD, android.graphics.PorterDuff.Mode.SRC_IN)
        val tlp = LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20))
        tlp.rightMargin = Ui.dp(this, 10)
        host.addView(tag, tlp)
        val label = android.widget.TextView(this)
        label.text = "Categoría: $current"
        label.textSize = 15f
        label.setTextColor(Ui.TEXT)
        label.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        host.addView(label)
        val chev = android.widget.TextView(this)
        chev.text = "›"
        chev.textSize = 20f
        chev.setTextColor(Ui.GOLD)
        host.addView(chev)
        Ui.pressable(host)
        host.setOnClickListener {
            val labels = ArrayList<String>()
            val values = ArrayList<String?>()
            labels.add("Todo · ${tabItems.size}"); values.add(null)
            val cats = counts.entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
            for (e in cats) { labels.add("${e.key} · ${e.value}"); values.add(e.key) }
            val unc = tabItems.count { it.category.isEmpty() }
            if (unc > 0) { labels.add("Sin categoría · $unc"); values.add("") }
            Ui.choose(this, "Filtrar por categoría", labels) { which ->
                categoryFilter = values[which]
                shownCount = PAGE
                refreshList()
            }
        }
    }

    /** The Clipboard shelf: what is on the clipboard now, and the saved copies. */
    private fun renderClipboard() {
        filterBox?.visibility = View.GONE
        val copies = prefs.clipHistory()
        phrasesLabel?.text = "PORTAPAPELES · ${copies.size}"
        val now = Variables.clipboardText(this)
        if (now.isNotBlank() && copies.none { it == now }) {
            // This shelf's own door, first in the shelf: capture, not
            // creation, so it wears tint, not the filled treatment.
            val saveRow = Ui.rowCard(listBox)
            saveRow.gravity = android.view.Gravity.CENTER
            saveRow.minimumHeight = Ui.dp(this, 48)
            val sb = android.graphics.drawable.GradientDrawable()
            sb.setColor(Ui.GOLD_TINT)
            sb.cornerRadius = Ui.dp(this, 12).toFloat()
            sb.setStroke(1, Ui.borderOf(Ui.GOLD))
            saveRow.background = sb
            val st = android.widget.TextView(this)
            st.text = "Guardar el portapapeles actual como copia"
            st.textSize = 15f
            st.setTextColor(Ui.GOLD)
            saveRow.addView(st)
            Ui.pressable(saveRow)
            saveRow.setOnClickListener {
                prefs.addClip(now)
                refreshList()
            }
        }
        if (now.isNotBlank()) {
            val c = Ui.rowCard(listBox)
            val head = Ui.text(c, "En el portapapeles ahora", 12f, Ui.GOLD)
            head.setTypeface(head.typeface, android.graphics.Typeface.BOLD)
            val body = Ui.text(c, now, 14f, Ui.TEXT)
            body.maxLines = 2
            body.ellipsize = android.text.TextUtils.TruncateAt.END
        }
        if (copies.isEmpty()) {
            Ui.text(listBox, "Aún no hay copias guardadas. Las copias que guardes desde el asistente caen aquí.", 14f, Ui.MUTED)
            return
        }
        for (copy in copies) {
            val c = Ui.rowCard(listBox)
            val body = Ui.text(c, copy, 14f, Ui.TEXT)
            body.maxLines = 2
            body.ellipsize = android.text.TextUtils.TruncateAt.END
            Ui.pressable(c)
            c.setOnClickListener {
                val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("lemma", copy))
                Toast.makeText(this, "Copiado.", Toast.LENGTH_SHORT).show()
            }
            c.setOnLongClickListener {
                Ui.confirm(
                    this, "¿Eliminar esta copia guardada?", null,
                    confirmLabel = "Eliminar", danger = true
                ) {
                    prefs.removeClip(copy)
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
        // A backup that was not written must never say it was, and a
        // full disk or a cloud folder that refuses must not close the app.
        val ok = try {
            contentResolver.openOutputStream(uri, "wt")?.use {
                it.write(content.toByteArray(Charsets.UTF_8))
                true
            } ?: false
        } catch (_: Exception) { false }
        if (ok) Toast.makeText(this, "Guardado.", Toast.LENGTH_SHORT).show()
        else Ui.inform(this, "Exportar", "El archivo no se pudo guardar. Elige otra carpeta e inténtalo de nuevo.")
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
            Ui.inform(this, "Importar", "Ese archivo no se pudo abrir. No se importó nada.")
            return
        }
        val report = Importer.import(this, db, bytes)
        Ui.inform(this, "Importar", report)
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
            o.put("category", p.category)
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
        private const val PAGE = 50
        private const val REQ_IMPORT = 501
        private const val REQ_EXPORT_CSV = 502
        private const val REQ_EXPORT_JSON = 503
    }
}
