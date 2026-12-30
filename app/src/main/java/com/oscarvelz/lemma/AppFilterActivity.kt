package com.oscarvelz.lemma

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Blacklist / whitelist picker: two modes, one searchable list of apps. */
class AppFilterActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var listBox: LinearLayout
    private lateinit var modeLine: TextView
    private lateinit var warnLine: TextView
    private var apps: List<Pair<String, String>> = emptyList()
    private val chosen = HashSet<String>()
    private var query: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.boot(this)
        prefs = Prefs(this)
        chosen.addAll(prefs.filterApps)
        val root = Ui.root(this)
        Ui.title(root, "Dónde trabaja Lemma")
        Ui.subtitle(root, "Elige el modo y luego marca las apps.")

        val modeCard = Ui.card(root)
        Ui.switchRow(modeCard, "Solo en las apps elegidas", prefs.filterMode == 1) {
            prefs.filterMode = if (it) 1 else 0
            // The list below is re-read, not rebuilt: flipping the mode
            // used to recreate the whole screen and throw away the user's
            // place in a list of a hundred apps.
            renderModeLine()
        }
        modeLine = Ui.text(modeCard, "", 13f, Ui.MUTED)
        warnLine = Ui.text(modeCard, "", 13f, Ui.RED_SOFT)
        renderModeLine()

        val listCard = Ui.card(root)
        val search = Ui.searchField(listCard, "Buscar apps")
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { query = s?.toString()?.trim()?.lowercase() ?: ""; renderList() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        listBox = LinearLayout(this)
        listBox.orientation = LinearLayout.VERTICAL
        listCard.addView(listBox)

        // Only apps that can be opened, asked the way Android intends: this
        // is why 1.2 no longer needs the view-all-packages permission.
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val pkgs = try {
            packageManager.queryIntentActivities(launcher, 0)
                .map { it.activityInfo.packageName }
                .distinct()
                .filter { it != packageName }
        } catch (_: Exception) { emptyList() }
        apps = pkgs.mapNotNull { pkg ->
            try {
                val info = packageManager.getApplicationInfo(pkg, 0)
                pkg to packageManager.getApplicationLabel(info).toString()
            } catch (_: Exception) { null }
        }.sortedBy { it.second.lowercase() }
        renderList()
    }

    override fun onResume() {
        super.onResume()
        Ui.ensureTheme(this)
    }

    private fun renderModeLine() {
        if (!::modeLine.isInitialized) return
        // The mode is stated once, here, in the mode's own card.
        modeLine.text = if (prefs.filterMode == 0) {
            "Trabaja en todas partes menos en las apps marcadas."
        } else {
            "Trabaja solo en las apps marcadas."
        }
        // The silent total shutdown, named: whitelist mode with nothing
        // marked means Lemma works nowhere, and the screen says so.
        if (prefs.filterMode == 1 && chosen.isEmpty()) {
            warnLine.text = "Ninguna app marcada: Lemma no se expandirá en ninguna parte."
            warnLine.visibility = View.VISIBLE
        } else {
            warnLine.visibility = View.GONE
        }
    }

    private fun renderList() {
        if (!::listBox.isInitialized) return
        listBox.removeAllViews()
        val shown = if (query.isEmpty()) apps
        else apps.filter { it.second.lowercase().contains(query) }
        if (shown.isEmpty()) {
            Ui.text(listBox, if (apps.isEmpty()) "No se encontraron apps." else "Nada coincide con «$query».", 14f, Ui.MUTED)
            return
        }
        for ((pkg, label) in shown) {
            val host = Ui.rowCard(listBox)
            host.orientation = LinearLayout.HORIZONTAL
            host.gravity = android.view.Gravity.CENTER_VERTICAL
            host.minimumHeight = Ui.dp(this, 52)
            val icon = ImageView(this)
            try { icon.setImageDrawable(packageManager.getApplicationIcon(pkg)) } catch (_: Exception) {}
            val ilp = LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32))
            ilp.rightMargin = Ui.dp(this, 10)
            host.addView(icon, ilp)
            val tv = TextView(this)
            tv.text = label
            tv.textSize = 15f
            tv.setTextColor(Ui.TEXT)
            tv.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            host.addView(tv)
            val sw = android.widget.Switch(this)
            sw.isChecked = chosen.contains(pkg)
            val states = arrayOf(
                intArrayOf(android.R.attr.state_checked),
                intArrayOf(-android.R.attr.state_checked)
            )
            sw.thumbTintList = android.content.res.ColorStateList(states, intArrayOf(Ui.GOLD, Ui.MUTED))
            sw.trackTintList = android.content.res.ColorStateList(states, intArrayOf(Ui.GOLD_TINT, Ui.SUNKEN))
            sw.setOnCheckedChangeListener { _, on ->
                if (on) chosen.add(pkg) else chosen.remove(pkg)
                prefs.filterApps = chosen
                renderModeLine()
            }
            host.addView(sw)
        }
    }
}
