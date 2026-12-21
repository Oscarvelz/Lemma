package com.oscarvelz.lemma

import android.content.Context
import android.content.SharedPreferences

/** Global settings and live survival state, in one small store. */
class Prefs(ctx: Context) {
    private val sp: SharedPreferences =
        ctx.applicationContext.getSharedPreferences("lemma_prefs", Context.MODE_PRIVATE)

    // Expansion behaviour (global defaults; each phrase can override).
    var smartCase: Boolean get() = sp.getBoolean("smart_case", true); set(v) = put("smart_case", v)
    var appendSpace: Boolean get() = sp.getBoolean("append_space", true); set(v) = put("append_space", v)
    var expandOnTrigger: Boolean get() = sp.getBoolean("on_trigger", true); set(v) = put("on_trigger", v)
    var instantDefault: Boolean get() = sp.getBoolean("instant", false); set(v) = put("instant", v)
    var withinWords: Boolean get() = sp.getBoolean("within_words", false); set(v) = put("within_words", v)
    var undoOnBackspace: Boolean get() = sp.getBoolean("undo", true); set(v) = put("undo", v)
    var previewEnabled: Boolean get() = sp.getBoolean("preview", true); set(v) = put("preview", v)
    var previewSeconds: Int get() = sp.getInt("preview_seconds", 5); set(v) = sp.edit().putInt("preview_seconds", v).apply()
    var suggestionsEnabled: Boolean get() = sp.getBoolean("suggestions", true); set(v) = put("suggestions", v)
    var suggestionMax: Int get() = sp.getInt("suggestion_max", 6); set(v) = sp.edit().putInt("suggestion_max", v).apply()

    // Overlay presentation: opacity as a percent, position 0 = next to the
    // text field, 1 = middle of the screen, 2 = near the top.
    var overlayOpacity: Int get() = sp.getInt("overlay_opacity", 94); set(v) = sp.edit().putInt("overlay_opacity", v).apply()
    var overlayPosition: Int get() = sp.getInt("overlay_position", 0); set(v) = sp.edit().putInt("overlay_position", v).apply()

    // Safety: never expand inside a password field unless the user says so.
    var workInPasswords: Boolean get() = sp.getBoolean("work_in_passwords", false); set(v) = put("work_in_passwords", v)

    // One-time seed of the two example actions (1.4).
    var seededActions: Boolean get() = sp.getBoolean("seeded_actions", false); set(v) = put("seeded_actions", v)

    // Appearance: the chosen theme (see Themes). 0 = Obsidian Gold.
    var themeId: Int get() = sp.getInt("theme_id", 0); set(v) = sp.edit().putInt("theme_id", v).apply()

    // Per-app replacement road, learned from real attempts:
    // 0 = unknown, 1 = set-text works, 2 = paste works better here.
    fun road(pkg: String): Int = sp.getInt("road_$pkg", 0)
    fun setRoad(pkg: String, road: Int) = sp.edit().putInt("road_$pkg", road).apply()
    fun pasteFirstApps(): List<String> {
        val out = ArrayList<String>()
        for ((k, v) in sp.all) if (k.startsWith("road_") && v is Int && v == 2) out.add(k.removePrefix("road_"))
        return out.sorted()
    }

    // Clipboard copies, saved only at honest moments: when the user asks, or
    // when the assistant is opened and the clipboard can actually be read.
    // Android does not let an app watch the clipboard from the background,
    // so Lemma keeps copies, not a promised complete history.
    fun clipHistory(): List<String> {
        val raw = sp.getString("clip_history", "") ?: return emptyList()
        if (raw.isEmpty()) return emptyList()
        return try {
            val arr = org.json.JSONArray(raw)
            val out = ArrayList<String>()
            for (i in 0 until arr.length()) out.add(arr.getString(i))
            out
        } catch (_: Exception) { emptyList() }
    }

    fun addClip(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        val list = clipHistory().filter { it != t }.toMutableList()
        list.add(0, t)
        val arr = org.json.JSONArray()
        list.take(15).forEach { arr.put(it) }
        sp.edit().putString("clip_history", arr.toString()).apply()
    }

    // App filter: mode 0 = blacklist (work everywhere except), 1 = whitelist (work only in).
    var filterMode: Int get() = sp.getInt("filter_mode", 0); set(v) = sp.edit().putInt("filter_mode", v).apply()
    var filterApps: Set<String>
        get() = sp.getStringSet("filter_apps", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("filter_apps", v).apply()

    fun appAllowed(pkg: String): Boolean {
        if (pkg == "com.oscarvelz.lemma") return false
        val listed = filterApps.contains(pkg)
        return if (filterMode == 0) !listed else listed
    }

    // Survival state.
    var serviceConnectedAt: Long get() = sp.getLong("svc_connected_at", 0); set(v) = sp.edit().putLong("svc_connected_at", v).apply()
    var serviceAlive: Boolean get() = sp.getBoolean("svc_alive", false); set(v) = put("svc_alive", v)
    var lastExpansionAt: Long get() = sp.getLong("last_expansion", 0); set(v) = sp.edit().putLong("last_expansion", v).apply()
    var lastExpansionApp: String get() = sp.getString("last_expansion_app", "") ?: ""; set(v) = sp.edit().putString("last_expansion_app", v).apply()
    var lastWatchdogAt: Long get() = sp.getLong("last_watchdog", 0); set(v) = sp.edit().putLong("last_watchdog", v).apply()
    var expansionsTotal: Long get() = sp.getLong("expansions_total", 0); set(v) = sp.edit().putLong("expansions_total", v).apply()
    var lastAccessibilityAlertAt: Long
        get() = sp.getLong("last_a11y_alert", 0)
        set(v) = sp.edit().putLong("last_a11y_alert", v).apply()

    fun failureAt(pkg: String): Long = sp.getLong("fail_at_$pkg", 0)

    fun noteFailure(pkg: String) {
        val key = "fail_$pkg"
        sp.edit().putInt(key, sp.getInt(key, 0) + 1).putLong("fail_at_$pkg", System.currentTimeMillis()).apply()
    }

    fun failures(): List<Pair<String, Int>> {
        val out = ArrayList<Pair<String, Int>>()
        for ((k, v) in sp.all) if (k.startsWith("fail_") && !k.startsWith("fail_at_") && v is Int && v > 0) {
            out.add(k.removePrefix("fail_") to v)
        }
        return out.sortedByDescending { it.second }
    }

    fun clearFailures() {
        val e = sp.edit()
        for (k in sp.all.keys) if (k.startsWith("fail_")) e.remove(k)
        e.apply()
    }

    private fun put(key: String, v: Boolean) = sp.edit().putBoolean(key, v).apply()
}

/** Resolve a per-phrase override (-1 follow, 0 off, 1 on) against the global value. */
fun eff(override: Int, global: Boolean): Boolean = when (override) {
    0 -> false
    1 -> true
    else -> global
}
