package com.oscarvelz.lemma

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.LinearLayout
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

    private fun render() {
        // Rebuild only the status cards (children after the subtitle).
        while (box.childCount > 2) box.removeViewAt(2)

        val a11yEnabled = Persistence.accessibilityEnabled(this)
        val c1 = Ui.card(box)
        Ui.statusTitle(c1, "Accessibility", a11yEnabled)
        Ui.text(
            c1,
            if (a11yEnabled) "On. Lemma can watch your typing." else "Off. Without this, nothing can expand.",
            14f, if (a11yEnabled) Ui.GREEN else Ui.RED
        )
        if (!a11yEnabled) Ui.button(c1, "Open accessibility settings") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        val c2 = Ui.card(box)
        Ui.statusTitle(c2, "Engine connection", prefs.serviceAlive)
        Ui.text(
            c2,
            if (prefs.serviceAlive) "Connected since ${fmt(prefs.serviceConnectedAt)}."
            else "Not connected. If accessibility is on, toggle it off and on once.",
            14f, if (prefs.serviceAlive) Ui.GREEN else Ui.RED
        )

        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val unrestricted = pm.isIgnoringBatteryOptimizations(packageName)
        val c3 = Ui.card(box)
        Ui.statusTitle(c3, "Battery", unrestricted)
        Ui.text(
            c3,
            if (unrestricted) "Unrestricted. The phone will not put Lemma to sleep."
            else "Restricted. This is the usual reason expansion apps die after a while.",
            14f, if (unrestricted) Ui.GREEN else Ui.RED
        )
        if (!unrestricted) Ui.button(c3, "Ask for unrestricted battery") {
            val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            i.data = Uri.parse("package:$packageName")
            startActivity(i)
        }
        Ui.ghostButton(c3, "Open battery settings for Lemma") {
            val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            i.data = Uri.parse("package:$packageName")
            startActivity(i)
        }

        val c4 = Ui.card(box)
        Ui.sectionLabel(c4, "Signs of life")
        Ui.valueRow(c4, "Last expansion", fmt(prefs.lastExpansionAt))
        if (prefs.lastExpansionApp.isNotEmpty()) Ui.valueRow(c4, "Last expansion app", appLabel(prefs.lastExpansionApp))
        Ui.valueRow(c4, "Expansions in total", prefs.expansionsTotal.toString())
        Ui.valueRow(c4, "Last watchdog check", fmt(prefs.lastWatchdogAt))
        val fails = prefs.failures()
        if (fails.isNotEmpty()) {
            Ui.text(c4, "Apps where expansion has failed:", 14f, Ui.RED, bold = true)
            for ((pkg, n) in fails.take(6)) {
                val at = prefs.failureAt(pkg)
                Ui.text(c4, "· ${appLabel(pkg)} — $n times${if (at > 0) ", last ${fmt(at)}" else ""}", 13f, Ui.MUTED)
            }
            Ui.ghostButton(c4, "Clear the failure list") { prefs.clearFailures(); render() }
        }
        val pasteFirst = prefs.pasteFirstApps()
        if (pasteFirst.isNotEmpty()) {
            Ui.text(c4, "Learned: in these apps Lemma pastes first, because typing the text in did not land:", 14f, Ui.GOLD, bold = true)
            for (pkg in pasteFirst.take(6)) Ui.text(c4, "· ${appLabel(pkg)}", 13f, Ui.MUTED)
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
