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
    // The shortest command the user allows (Oscar's decision,
    // 2026-12-22): 1 or 2 characters. Below it, a word is not a
    // command while typing and cannot be created as one.
    var minCommandLength: Int get() = sp.getInt("min_command_length", 2); set(v) = sp.edit().putInt("min_command_length", v).apply()

    // Overlay presentation: opacity as a percent, position 0 = next to the
    // text field, 1 = middle of the screen, 2 = near the top.
    var overlayOpacity: Int get() = sp.getInt("overlay_opacity", 94); set(v) = sp.edit().putInt("overlay_opacity", v).apply()
    var overlayPosition: Int get() = sp.getInt("overlay_position", 0); set(v) = sp.edit().putInt("overlay_position", v).apply()

    // Safety: never expand inside a password field unless the user says so.
    var workInPasswords: Boolean get() = sp.getBoolean("work_in_passwords", false); set(v) = put("work_in_passwords", v)

    // One-time seed of the two example actions (1.4).
    var seededActions: Boolean get() = sp.getBoolean("seeded_actions", false); set(v) = put("seeded_actions", v)

    // The notification permission is asked once, on Home, not nagged.
    var askedNotifPermission: Boolean get() = sp.getBoolean("asked_notif", false); set(v) = put("asked_notif", v)

    // The update watch (1.9.40): whether the app may look for a new
    // version of itself, when it last looked, and what it found.
    var updateCheck: Boolean get() = sp.getBoolean("update_check", true); set(v) = put("update_check", v)
    var updateCheckedAt: Long get() = sp.getLong("update_checked_at", 0); set(v) = sp.edit().putLong("update_checked_at", v).apply()
    var updateName: String get() = sp.getString("update_name", "") ?: ""; set(v) = sp.edit().putString("update_name", v).apply()
    var updateUrl: String get() = sp.getString("update_url", "") ?: ""; set(v) = sp.edit().putString("update_url", v).apply()
    var updateNotifiedName: String get() = sp.getString("update_notified", "") ?: ""; set(v) = sp.edit().putString("update_notified", v).apply()

    // The owner's off switch, flipped from the doors menu: while true,
    // the engine ignores every field and draws nothing.
    var enginePaused: Boolean get() = sp.getBoolean("engine_paused", false); set(v) = put("engine_paused", v)

    // The auto-sorter's learned model (JSON: category -> word -> count).
    var autoSortModel: String
        get() = sp.getString("autosort_model", "") ?: ""
        set(v) { sp.edit().putString("autosort_model", v).apply() }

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

    /** Saved copies have a lifecycle: one can be removed, and all can go. */
    fun removeClip(text: String) {
        val list = clipHistory().filter { it != text }
        val arr = org.json.JSONArray()
        list.forEach { arr.put(it) }
        sp.edit().putString("clip_history", arr.toString()).apply()
    }

    fun clearClips() = sp.edit().remove("clip_history").apply()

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

    // Survival state. Whether the engine is connected is NOT stored here:
    // it lives in EngineState, in process memory, because a persisted flag
    // outlives the process and certifies a corpse. What is stored here is
    // display data (when it last connected) and counters.
    var serviceConnectedAt: Long get() = sp.getLong("svc_connected_at", 0); set(v) = sp.edit().putLong("svc_connected_at", v).apply()
    var lastExpansionAt: Long get() = sp.getLong("last_expansion", 0); set(v) = sp.edit().putLong("last_expansion", v).apply()
    var lastExpansionApp: String get() = sp.getString("last_expansion_app", "") ?: ""; set(v) = sp.edit().putString("last_expansion_app", v).apply()
    var lastWatchdogAt: Long get() = sp.getLong("last_watchdog", 0); set(v) = sp.edit().putLong("last_watchdog", v).apply()

    /** Whether Survival's Signs of life reading stands open (1.9.21).
     *  It starts folded: the reading is for the day something fails,
     *  not for every visit, and Oscar's choice is remembered. */
    var signsOpen: Boolean get() = sp.getBoolean("signs_open", false); set(v) = sp.edit().putBoolean("signs_open", v).apply()

    // The event probe (1.9.5): what the engine last SAW, written by the
    // handler and read in Survival. Three bubble cures missed because
    // the only witness was Oscar's "nothing"; the probe turns his next
    // test into numbers: did the event arrive, was a field found, did
    // the field or the event carry text, and how far did it get.
    var probeAt: Long get() = sp.getLong("probe_at", 0); set(v) = sp.edit().putLong("probe_at", v).apply()
    var probePkg: String get() = sp.getString("probe_pkg", "") ?: ""; set(v) = sp.edit().putString("probe_pkg", v).apply()
    var probeType: String get() = sp.getString("probe_type", "") ?: ""; set(v) = sp.edit().putString("probe_type", v).apply()
    var probeNode: Boolean get() = sp.getBoolean("probe_node", false); set(v) = sp.edit().putBoolean("probe_node", v).apply()
    var probeEditable: Boolean get() = sp.getBoolean("probe_editable", false); set(v) = sp.edit().putBoolean("probe_editable", v).apply()
    var probePayload: Int get() = sp.getInt("probe_payload", 0); set(v) = sp.edit().putInt("probe_payload", v).apply()
    var probeText: Int get() = sp.getInt("probe_text", -1); set(v) = sp.edit().putInt("probe_text", v).apply()
    var probeStage: String get() = sp.getString("probe_stage", "") ?: ""; set(v) = sp.edit().putString("probe_stage", v).apply()
    var probeClass: String get() = sp.getString("probe_class", "") ?: ""; set(v) = sp.edit().putString("probe_class", v).apply()

    // The match-check record (1.9.8): the last word of two or more
    // letters the engine actually saw at a cursor, whether it is a
    // shortcut, whether a trigger stood before the cursor, and whether
    // the expand-on-trigger gate was open for it. Four facts that name
    // the exact gate a silent field died at, which the throttled
    // last-event reading could not keep.
    var probeWord: String get() = sp.getString("probe_word", "") ?: ""; set(v) = sp.edit().putString("probe_word", v).apply()
    var probeWordFound: Boolean get() = sp.getBoolean("probe_word_found", false); set(v) = sp.edit().putBoolean("probe_word_found", v).apply()
    var probeWordTrigger: Boolean get() = sp.getBoolean("probe_word_trigger", false); set(v) = sp.edit().putBoolean("probe_word_trigger", v).apply()
    var probeWordGate: String get() = sp.getString("probe_word_gate", "") ?: ""; set(v) = sp.edit().putString("probe_word_gate", v).apply()
    var probeWordAt: Long get() = sp.getLong("probe_word_at", 0); set(v) = sp.edit().putLong("probe_word_at", v).apply()

    // The undo record (1.9.8): armed, fired, or lost, and why it was lost.
    var probeUndo: String get() = sp.getString("probe_undo", "") ?: ""; set(v) = sp.edit().putString("probe_undo", v).apply()
    // The preview's birth and death record (1.9.16): four cures for
    // its short life each removed a real killer and the card still
    // died young on Oscar's phone, so the card now confesses. Every
    // hide of a standing preview writes its cause and its second.
    var probePvShowWord: String get() = sp.getString("probe_pv_word", "") ?: ""; set(v) = sp.edit().putString("probe_pv_word", v).apply()
    var probePvShowAt: Long get() = sp.getLong("probe_pv_show_at", 0); set(v) = sp.edit().putLong("probe_pv_show_at", v).apply()
    var probePvHide: String get() = sp.getString("probe_pv_hide", "") ?: ""; set(v) = sp.edit().putString("probe_pv_hide", v).apply()
    var probePvHideAt: Long get() = sp.getLong("probe_pv_hide_at", 0); set(v) = sp.edit().putLong("probe_pv_hide_at", v).apply()
    // The preview's ring log (1.9.17): the last ten births, deaths
    // and taps, because a single last pair cannot show a flicker.
    var probePvLog: String get() = sp.getString("probe_pv_log", "") ?: ""; set(v) = sp.edit().putString("probe_pv_log", v).apply()

    // The match-check record per package (1.9.9): a JSON map, package
    // to {w, f, t, g, at}. The flat record of 1.9.8 was last-write-wins
    // across every app, so the words Oscar typed to report the failure
    // (in the Muse app) erased the Beeper reading before he could
    // photograph it. Per package, each app's reading stays put.
    var probeWordsJson: String get() = sp.getString("probe_words", "") ?: ""; set(v) = sp.edit().putString("probe_words", v).apply()
    var expansionsTotal: Long get() = sp.getLong("expansions_total", 0); set(v) = sp.edit().putLong("expansions_total", v).apply()

    /** One expansion, recorded in one write: the three facts can never be
     *  caught half-updated by a process death between separate writes. */
    fun noteExpansion(pkg: String) {
        sp.edit()
            .putLong("last_expansion", System.currentTimeMillis())
            .putString("last_expansion_app", pkg)
            .putLong("expansions_total", expansionsTotal + 1)
            .apply()
    }

    // Failures the status screens must be able to confess: a floating panel
    // that could not be shown, a restart the platform refused. Until 1.6
    // both were swallowed silently and Survival reported all green.
    var overlayFailures: Int get() = sp.getInt("overlay_failures", 0); private set(v) = sp.edit().putInt("overlay_failures", v).apply()
    var lastOverlayFailureAt: Long get() = sp.getLong("overlay_failure_at", 0); private set(v) = sp.edit().putLong("overlay_failure_at", v).apply()
    fun noteOverlayFailure() {
        sp.edit().putInt("overlay_failures", overlayFailures + 1)
            .putLong("overlay_failure_at", System.currentTimeMillis()).apply()
    }
    var restartFailures: Int get() = sp.getInt("restart_failures", 0); private set(v) = sp.edit().putInt("restart_failures", v).apply()
    fun noteRestartFailure() {
        sp.edit().putInt("restart_failures", restartFailures + 1).apply()
    }

    // A counter every phrase-book write bumps, so the engine can keep the
    // book in memory and reload only when it actually changed.
    var dbVersion: Long get() = sp.getLong("db_version", 0); set(v) = sp.edit().putLong("db_version", v).apply()
    fun bumpDbVersion() { dbVersion = dbVersion + 1 }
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
