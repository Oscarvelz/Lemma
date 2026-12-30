package com.oscarvelz.lemma

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Live truth about whether the engine can work, and one door per broken thing. */
class SurvivalActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var box: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.boot(this)
        prefs = Prefs(this)
        box = Ui.root(this)
        Ui.title(box, "Supervivencia")
        Ui.subtitle(box, "Por qué se detiene Lemma y la reparación de cada causa. Revisado en vivo, ahora.")
        CompanionService.start(this)
        Persistence.armWatchdog(this)
    }

    override fun onResume() {
        super.onResume()
        Ui.ensureTheme(this)
        render()
    }

    private fun fmt(ts: Long): String =
        if (ts == 0L) "nunca" else SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(ts))

    /**
     * A status sentence: the prose wears the text color, and the state is
     * carried by one short colored word at its head. Until 1.6 whole
     * sentences were painted full green or red, and when every line is
     * the state color, no line is.
     */
    private fun stateLine(parent: LinearLayout, word: String, ok: Boolean, rest: String) {
        // The state word stands on its own line and the explanation
        // under it, full width, left aligned (Oscar, 2026-12-21, on the
        // Battery card). Word and explanation used to share one row, so
        // the explanation wrapped inside the narrow column beside the
        // word and its last line landed mid-field, reading as a centered
        // paragraph: class 17 of the wrap law, in his screenshot.
        val w = TextView(this)
        w.text = word
        w.textSize = 15f
        w.setTextColor(if (ok) Ui.GREEN else Ui.RED)
        w.setTypeface(w.typeface, android.graphics.Typeface.BOLD)
        parent.addView(w)
        val r = TextView(this)
        r.text = rest
        r.textSize = 14f
        r.setTextColor(Ui.MUTED)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = Ui.dp(this, 2)
        parent.addView(r, lp)
    }

    private fun render() {
        // Rebuild only the status cards (children after the subtitle).
        while (box.childCount > 2) box.removeViewAt(2)

        val a11yEnabled = Persistence.accessibilityEnabled(this)
        val connected = EngineState.connected
        val c1 = Ui.card(box)
        Ui.statusTitle(c1, "Accesibilidad", a11yEnabled)
        if (a11yEnabled) {
            stateLine(c1, "Encendida.", true, "El interruptor está encendido en Ajustes.")
        } else {
            stateLine(c1, "Apagada.", false, "Sin esto, nada puede expandirse.")
            Ui.button(c1, "Abrir los ajustes de accesibilidad") {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        val c2 = Ui.card(box)
        Ui.statusTitle(c2, "Conexión del motor", connected)
        when {
            connected -> stateLine(c2, "Conectado.", true, "Desde ${fmt(prefs.serviceConnectedAt)}.")
            a11yEnabled -> stateLine(
                c2, "No conectado.", false,
                "El interruptor está encendido, pero el motor no está enlazado. Apaga y enciende la accesibilidad una vez."
            )
            else -> stateLine(c2, "No conectado.", false, "Enciende primero la accesibilidad.")
        }

        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val unrestricted = pm.isIgnoringBatteryOptimizations(packageName)
        val c3 = Ui.card(box)
        Ui.statusTitle(c3, "Batería", unrestricted)
        if (unrestricted) {
            stateLine(c3, "Sin restricciones.", true, "El teléfono no dormirá a Lemma.")
            // Nothing is broken here, so the door is a quiet row, not the
            // loudest element on the screen.
            Ui.navRow(c3, "Abrir los ajustes de batería de Lemma") {
                val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                i.data = Uri.parse("package:$packageName")
                startActivity(i)
            }
        } else {
            stateLine(c3, "Restringida.", false, "Esta es la razón usual por la que las apps de expansión mueren al rato.")
            Ui.button(c3, "Pedir batería sin restricciones") {
                val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                i.data = Uri.parse("package:$packageName")
                startActivity(i)
            }
            Ui.ghostButton(c3, "Abrir los ajustes de batería de Lemma") {
                val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                i.data = Uri.parse("package:$packageName")
                startActivity(i)
            }
        }

        val c4 = Ui.card(box)
        Ui.sectionLabel(c4, "Señales de vida")
        // What this card is for, said once, in one line (1.9.21,
        // Oscar's condition for keeping it): the reading earned its
        // place by cornering real faults, but it is a diagnostic,
        // not a dashboard. It stands folded, explains itself, and
        // opens only when there is something to read.
        Ui.text(
            c4,
            "Lo último que vio el motor, escrito al momento. Si una expansión falla, la falla se lee aquí en vez de adivinarse.",
            13f, Ui.MUTED
        )
        Ui.navRow(c4, if (prefs.signsOpen) "Ocultar la lectura" else "Mostrar la lectura") {
            prefs.signsOpen = !prefs.signsOpen
            render()
        }
        val signsBody = LinearLayout(this)
        signsBody.orientation = LinearLayout.VERTICAL
        signsBody.visibility = if (prefs.signsOpen) View.VISIBLE else View.GONE
        c4.addView(signsBody)
        figure(signsBody, "Última expansión", fmt(prefs.lastExpansionAt))
        if (prefs.lastExpansionApp.isNotEmpty()) figure(signsBody, "App de la última expansión", appLabel(prefs.lastExpansionApp))
        figure(signsBody, "Expansiones en total", prefs.expansionsTotal.toString())
        figure(signsBody, "Última revisión automática", fmt(prefs.lastWatchdogAt))
        if (prefs.probeAt > 0) {
            // The event probe (1.9.5): what the engine last saw, so a
            // field where nothing works can be read instead of guessed.
            figure(signsBody, "Último evento", fmt(prefs.probeAt))
            if (prefs.probePkg.isNotEmpty()) figure(signsBody, "App del evento", appLabel(prefs.probePkg))
            if (prefs.probeType.isNotEmpty()) figure(signsBody, "Tipo de evento", prefs.probeType)
            figure(
                signsBody, "Campo encontrado",
                if (prefs.probeNode) {
                    if (prefs.probeEditable) "sí, editable" else "sí, no editable"
                } else "no"
            )
            if (prefs.probeClass.isNotEmpty()) figure(signsBody, "Clase del campo", prefs.probeClass)
            figure(signsBody, "Texto que traía el evento", prefs.probePayload.toString())
            if (prefs.probeText >= 0) figure(signsBody, "Texto leído", prefs.probeText.toString())
            if (prefs.probeStage.isNotEmpty()) figure(signsBody, "Hasta dónde llegó", prefs.probeStage)
            // The match-check records, one per app (1.9.9), newest
            // first: each app keeps its own last word and gates, so
            // typing in one app no longer erases another's reading.
            if (prefs.probeWordsJson.isNotEmpty()) {
                try {
                    val map = org.json.JSONObject(prefs.probeWordsJson)
                    val rows = mutableListOf<Triple<String, org.json.JSONObject, Long>>()
                    val keys = map.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val rec = map.optJSONObject(k) ?: continue
                        rows.add(Triple(k, rec, rec.optLong("at", 0)))
                    }
                    rows.sortByDescending { it.third }
                    for ((pkgName, rec, _) in rows.take(4)) {
                        val gate = rec.optString("g", "")
                        val word = rec.optString("w", "")
                        var value = if (word.isNotEmpty()) {
                            "palabra \u201C$word\u201D" +
                                " \u00B7 atajo ${if (rec.optBoolean("f")) "sí" else "no"}" +
                                " \u00B7 disparador ${if (rec.optBoolean("t")) "sí" else "no"}" +
                                if (gate.isNotEmpty()) " \u00B7 puerta $gate" else ""
                        } else {
                            // No word ever formed in this app: the
                            // diary alone speaks (event kind, cursor,
                            // text length at the handler).
                            "evento ${rec.optString("k", "texto")} \u00B7 cursor ${rec.optInt("s", -1)}" +
                                " \u00B7 texto ${rec.optInt("l", 0)} \u00B7 no llegó palabra"
                        }
                        val undo = rec.optString("u", "")
                        if (undo.isNotEmpty()) value += " \u00B7 deshacer $undo"
                        figure(signsBody, appLabel(pkgName), value)
                    }
                } catch (_: Exception) { }
            }
            if (prefs.probeUndo.isNotEmpty()) figure(signsBody, "Deshacer", prefs.probeUndo)
            if (prefs.probePvShowAt > 0) {
                val secs = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                figure(signsBody, "Vista previa mostrada", "“${prefs.probePvShowWord}” · ${secs.format(Date(prefs.probePvShowAt))}")
                if (prefs.probePvHideAt > 0) figure(signsBody, "Vista previa ocultada", "${prefs.probePvHide} · ${secs.format(Date(prefs.probePvHideAt))}")
            }
            if (prefs.probePvLog.isNotEmpty() && prefs.probePvLog != "[]") {
                val lines = try { org.json.JSONArray(prefs.probePvLog) } catch (_: Exception) { org.json.JSONArray() }
                val sb = StringBuilder()
                for (i in 0 until lines.length()) {
                    if (sb.isNotEmpty()) sb.append("\n")
                    sb.append(lines.optString(i))
                }
                if (sb.isNotEmpty()) figure(signsBody, "Registro de la vista previa", sb.toString())
            }
        }
        if (prefs.overlayFailures > 0) {
            figure(signsBody, "Paneles que no pudieron abrirse", "${prefs.overlayFailures}, último ${fmt(prefs.lastOverlayFailureAt)}")
        }
        if (prefs.restartFailures > 0) {
            figure(signsBody, "Reinicios que el teléfono rechazó", prefs.restartFailures.toString())
        }
        val fails = prefs.failures()
        if (fails.isNotEmpty()) {
            Ui.text(signsBody, "Apps donde la expansión ha fallado:", 14f, Ui.TEXT, bold = true)
            for ((pkg, n) in fails.take(6)) {
                val at = prefs.failureAt(pkg)
                val rowLay = Ui.rowCard(signsBody)
                Ui.text(rowLay, "${appLabel(pkg)} — $n veces${if (at > 0) ", última ${fmt(at)}" else ""}", 13f, Ui.MUTED)
            }
            Ui.ghostButton(signsBody, "Borrar la lista de fallos") { prefs.clearFailures(); render() }
        }
        val pasteFirst = prefs.pasteFirstApps()
        if (pasteFirst.isNotEmpty()) {
            Ui.text(signsBody, "En estas apps Lemma pega el texto, porque escribirlo ahí no funcionó:", 14f, Ui.TEXT, bold = true)
            for (pkg in pasteFirst.take(6)) {
                val rowLay = Ui.rowCard(signsBody)
                Ui.text(rowLay, appLabel(pkg), 13f, Ui.MUTED)
            }
        }

        val c5 = Ui.card(box)
        Ui.sectionLabel(c5, "Los límites honestos")
        limitRow(c5, "Forzar detención", "Ninguna app puede deshacerlo. Abre Lemma una vez y vuelve.")
        limitRow(c5, "Accesibilidad apagada", "Solo tú puedes encenderla de nuevo. Lemma puede darse cuenta y señalar aquí.")
        limitRow(
            c5, "Campos no estándar",
            "Gmail, Docs, Word, OneNote, Outlook, Evernote, Samsung Notes, Firefox, Termux. La expansión puede fallar ahí; el asistente es la entrada."
        )
        if (Build.VERSION.SDK_INT >= 31) {
            Ui.valueRow(c5, "Versión de Android", Build.VERSION.RELEASE ?: "")
        }
    }

    /**
     * One figure per row-card: label left, the number right. A long
     * value stacks instead: label on its own line, the value under it
     * at full width. Until 1.9.3 a long unbreakable value (a package
     * name) took its whole measured width and crushed the label into
     * a column a word wide, which wrapped word by word down the card
     * (Oscar's screenshot of the Signs of life card, 2026-12-21).
     */
    private fun figure(parent: LinearLayout, label: String, value: String) {
        val rowLay = Ui.rowCard(parent)
        if (value.length > 26) {
            Ui.text(rowLay, label, 14f, Ui.MUTED)
            val v = Ui.text(rowLay, value, 14f, Ui.TEXT)
            val lp = v.layoutParams as? LinearLayout.LayoutParams
            if (lp != null) {
                lp.topMargin = Ui.dp(this, 2)
                v.layoutParams = lp
            }
        } else {
            Ui.valueRow(rowLay, label, value)
        }
    }

    /** One limit per row: a short name, one short line. Saying much with little. */
    private fun limitRow(parent: LinearLayout, title: String, line: String) {
        val rowLay = Ui.rowCard(parent)
        Ui.text(rowLay, title, 14f, Ui.TEXT, bold = true)
        Ui.text(rowLay, line, 13f, Ui.MUTED)
    }

    private fun appLabel(pkg: String): String {
        return try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            pkg
        }
    }
}
