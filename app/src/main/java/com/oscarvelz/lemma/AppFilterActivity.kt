package com.oscarvelz.lemma

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout

/** Blacklist / whitelist picker: two modes, one list of apps. */
class AppFilterActivity : Activity() {

    private lateinit var prefs: Prefs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.boot(this)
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
        // Only apps that can be opened, asked the way Android intends: this
        // is why 1.2 no longer needs the view-all-packages permission.
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val pkgs = try {
            packageManager.queryIntentActivities(launcher, 0)
                .map { it.activityInfo.packageName }
                .distinct()
                .filter { it != packageName }
        } catch (_: Exception) { emptyList() }
        val apps = pkgs.mapNotNull { pkg ->
            try {
                val info = packageManager.getApplicationInfo(pkg, 0)
                pkg to packageManager.getApplicationLabel(info).toString()
            } catch (_: Exception) { null }
        }.sortedBy { it.second.lowercase() }
        for ((pkg, label) in apps) {
            Ui.switchRow(listCard, label, chosen.contains(pkg)) { on ->
                if (on) chosen.add(pkg) else chosen.remove(pkg)
                prefs.filterApps = chosen
            }
        }
        if (apps.isEmpty()) Ui.text(listCard, "No apps found.", 14f, Ui.MUTED)
    }
}
