package com.oscarvelz.lemma

import android.app.Activity
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.widget.LinearLayout

/** Blacklist / whitelist picker: two modes, one list of apps. */
class AppFilterActivity : Activity() {

    private lateinit var prefs: Prefs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        val root = Ui.root(this)
        Ui.title(root, "Where Lemma works")
        Ui.subtitle(root, "Pick the mode, then mark the apps.")

        val modeCard = Ui.card(root)
        Ui.switchRow(modeCard, "Only in the chosen apps (off = everywhere except the chosen)", prefs.filterMode == 1) {
            prefs.filterMode = if (it) 1 else 0
            recreate()
        }
        Ui.text(
            modeCard,
            if (prefs.filterMode == 0) "Mode: works everywhere EXCEPT the marked apps."
            else "Mode: works ONLY in the marked apps.",
            13f, Ui.MUTED
        )

        val listCard = Ui.card(root)
        val chosen = prefs.filterApps.toMutableSet()
        val apps = packageManager.getInstalledApplications(0)
            .filter { it.packageName != packageName }
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 || it.packageName.contains("chrome") || it.packageName.contains("gmail") }
            .sortedBy { packageManager.getApplicationLabel(it).toString().lowercase() }
        for (app in apps) {
            val label = packageManager.getApplicationLabel(app).toString()
            Ui.switchRow(listCard, label, chosen.contains(app.packageName)) { on ->
                if (on) chosen.add(app.packageName) else chosen.remove(app.packageName)
                prefs.filterApps = chosen
            }
        }
        if (apps.isEmpty()) Ui.text(listCard, "No apps found.", 14f, Ui.MUTED)
    }
}
