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
        Ui.title(box, "Survival")
        Ui.subtitle(box, "Why Lemma stops, and the repair for each cause. Checked live, now.")
        CompanionService.start(this)
        Persistence.armWatchdog(this)
    }

    override fun onResume() {
        super.onResume()
        Ui.ensureTheme(this)
        render()
    }

    private fun fmt(ts: Long): String =
        if (ts == 0L) "never" else SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(ts))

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
        Ui.statusTitle(c1, "Accessibility", a11yEnabled)
        if (a11yEnabled) {
            stateLine(c1, "On.", true, "The switch is on in Settings.")
        } else {
            stateLine(c1, "Off.", false, "Without this, nothing can expand.")
            Ui.button(c1, "Open accessibility settings") {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        val c2 = Ui.card(box)
        Ui.statusTitle(c2, "Engine connection", connected)
        when {
            connected -> stateLine(c2, "Connected.", true, "Since ${fmt(prefs.serviceConnectedAt)}.")
            a11yEnabled -> stateLine(
                c2, "Not connected.", false,
                "The switch is on, but the engine is not bound. Toggle accessibility off and on once."
            )
            else -> stateLine(c2, "Not connected.", false, "Turn accessibility on first.")
        }

        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val unrestricted = pm.isIgnoringBatteryOptimizations(packageName)
        val c3 = Ui.card(box)
        Ui.statusTitle(c3, "Battery", unrestricted)
        if (unrestricted) {
            stateLine(c3, "Unrestricted.", true, "The phone will not put Lemma to sleep.")
            // Nothing is broken here, so the door is a quiet row, not the
            // loudest element on the screen.
            Ui.navRow(c3, "Open battery settings for Lemma") {
                val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                i.data = Uri.parse("package:$packageName")
                startActivity(i)
            }
        } else {
            stateLine(c3, "Restricted.", false, "This is the usual reason expansion apps die after a while.")
            Ui.button(c3, "Ask for unrestricted battery") {
                val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                i.data = Uri.parse("package:$packageName")
                startActivity(i)
            }
            Ui.ghostButton(c3, "Open battery settings for Lemma") {
                val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                i.data = Uri.parse("package:$packageName")
                startActivity(i)
            }
        }

        val c4 = Ui.card(box)
        Ui.sectionLabel(c4, "Signs of life")
        // What this card is for, said once, in one line (1.9.21,
        // Oscar's condition for keeping it): the reading earned its
        // place by cornering real faults, but it is a diagnostic,
        // not a dashboard. It stands folded, explains itself, and
        // opens only when there is something to read.
        Ui.text(
            c4,
            "What the engine last saw, written down as it happens. If an expansion ever fails, the fault can be read here instead of guessed.",
            13f, Ui.MUTED
        )
        Ui.navRow(c4, if (prefs.signsOpen) "Hide the reading" else "Show the reading") {
            prefs.signsOpen = !prefs.signsOpen
            render()
        }
        val signsBody = LinearLayout(this)
        signsBody.orientation = LinearLayout.VERTICAL
        signsBody.visibility = if (prefs.signsOpen) View.VISIBLE else View.GONE
        c4.addView(signsBody)
        figure(signsBody, "Last expansion", fmt(prefs.lastExpansionAt))
        if (prefs.lastExpansionApp.isNotEmpty()) figure(signsBody, "Last expansion app", appLabel(prefs.lastExpansionApp))
        figure(signsBody, "Expansions in total", prefs.expansionsTotal.toString())
        figure(signsBody, "Last automatic check", fmt(prefs.lastWatchdogAt))
        if (prefs.probeAt > 0) {
            // The event probe (1.9.5): what the engine last saw, so a
            // field where nothing works can be read instead of guessed.
            figure(signsBody, "Last event", fmt(prefs.probeAt))
            if (prefs.probePkg.isNotEmpty()) figure(signsBody, "Event app", appLabel(prefs.probePkg))
            if (prefs.probeType.isNotEmpty()) figure(signsBody, "Event kind", prefs.probeType)
            figure(
                signsBody, "Field found",
                if (prefs.probeNode) {
                    if (prefs.probeEditable) "yes, editable" else "yes, not editable"
                } else "no"
            )
            if (prefs.probeClass.isNotEmpty()) figure(signsBody, "Field class", prefs.probeClass)
            figure(signsBody, "Text the event carried", prefs.probePayload.toString())
            if (prefs.probeText >= 0) figure(signsBody, "Text read", prefs.probeText.toString())
            if (prefs.probeStage.isNotEmpty()) figure(signsBody, "How far it got", prefs.probeStage)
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
                            "word \u201C$word\u201D" +
                                " \u00B7 shortcut ${if (rec.optBoolean("f")) "yes" else "no"}" +
                                " \u00B7 trigger ${if (rec.optBoolean("t")) "yes" else "no"}" +
                                if (gate.isNotEmpty()) " \u00B7 gate $gate" else ""
                        } else {
                            // No word ever formed in this app: the
                            // diary alone speaks (event kind, cursor,
                            // text length at the handler).
                            "${rec.optString("k", "text")} event \u00B7 cursor ${rec.optInt("s", -1)}" +
                                " \u00B7 text ${rec.optInt("l", 0)} \u00B7 no word reached"
                        }
                        val undo = rec.optString("u", "")
                        if (undo.isNotEmpty()) value += " \u00B7 undo $undo"
                        figure(signsBody, appLabel(pkgName), value)
                    }
                } catch (_: Exception) { }
            }
            if (prefs.probeUndo.isNotEmpty()) figure(signsBody, "Undo", prefs.probeUndo)
            if (prefs.probePvShowAt > 0) {
                val secs = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                figure(signsBody, "Preview last shown", "“${prefs.probePvShowWord}” · ${secs.format(Date(prefs.probePvShowAt))}")
                if (prefs.probePvHideAt > 0) figure(signsBody, "Preview last hidden", "${prefs.probePvHide} · ${secs.format(Date(prefs.probePvHideAt))}")
            }
            if (prefs.probePvLog.isNotEmpty() && prefs.probePvLog != "[]") {
                val lines = try { org.json.JSONArray(prefs.probePvLog) } catch (_: Exception) { org.json.JSONArray() }
                val sb = StringBuilder()
                for (i in 0 until lines.length()) {
                    if (sb.isNotEmpty()) sb.append("\n")
                    sb.append(lines.optString(i))
                }
                if (sb.isNotEmpty()) figure(signsBody, "Preview log", sb.toString())
            }
        }
        if (prefs.overlayFailures > 0) {
            figure(signsBody, "Panels that failed to open", "${prefs.overlayFailures}, last ${fmt(prefs.lastOverlayFailureAt)}")
        }
        if (prefs.restartFailures > 0) {
            figure(signsBody, "Restarts the phone refused", prefs.restartFailures.toString())
        }
        val fails = prefs.failures()
        if (fails.isNotEmpty()) {
            Ui.text(signsBody, "Apps where expansion has failed:", 14f, Ui.TEXT, bold = true)
            for ((pkg, n) in fails.take(6)) {
                val at = prefs.failureAt(pkg)
                val rowLay = Ui.rowCard(signsBody)
                Ui.text(rowLay, "${appLabel(pkg)} — $n times${if (at > 0) ", last ${fmt(at)}" else ""}", 13f, Ui.MUTED)
            }
            Ui.ghostButton(signsBody, "Clear the failure list") { prefs.clearFailures(); render() }
        }
        val pasteFirst = prefs.pasteFirstApps()
        if (pasteFirst.isNotEmpty()) {
            Ui.text(signsBody, "In these apps Lemma pastes the text, because typing it in did not work there:", 14f, Ui.TEXT, bold = true)
            for (pkg in pasteFirst.take(6)) {
                val rowLay = Ui.rowCard(signsBody)
                Ui.text(rowLay, appLabel(pkg), 13f, Ui.MUTED)
            }
        }

        val c5 = Ui.card(box)
        Ui.sectionLabel(c5, "The honest limits")
        limitRow(c5, "Force Stop", "No app can undo it. Open Lemma once and it comes back.")
        limitRow(c5, "Accessibility switched off", "Only you can switch it on again. Lemma can notice, and point here.")
        limitRow(
            c5, "Non-standard fields",
            "Gmail, Docs, Word, OneNote, Outlook, Evernote, Samsung Notes, Firefox, Termux. Expansion can fail there; the assistant is the way in."
        )
        if (Build.VERSION.SDK_INT >= 31) {
            Ui.valueRow(c5, "Android version", Build.VERSION.RELEASE ?: "")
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
