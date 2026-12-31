package com.oscarvelz.lemma

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The engine. Watches the focused text field in other apps, matches the word
 * before the cursor against the phrase book, and expands it. Two replacement
 * roads: set the field text through the node; if that does not verify, paste
 * from the clipboard and give the user's clipboard back.
 */
class ExpansionService : AccessibilityService() {

    private lateinit var db: LemmaDb
    private lateinit var prefs: Prefs
    private val handler = Handler(Looper.getMainLooper())
    private var wm: WindowManager? = null

    private var previewView: View? = null
    private var panelView: View? = null
    private var hidePreviewRunnable: Runnable? = null

    // The field we are currently watching.
    private var curPkg: String = ""
    private var curText: String = ""
    private var curSel: Int = -1
    private var lastBounds: Rect? = null

    // State for the pending preview match and for backspace-undo.
    private var pending: Phrase? = null
    private var pendingTyped: String = ""
    private var lastUndo: UndoState? = null

    // The undo's own echo (1.9.11, widened 1.9.12): restoring the
    // before-text puts the shortcut and its trigger back in the
    // field, and the events that restore generates would match them
    // and expand again on the spot: the text flickered and returned,
    // leaving everything intact (Oscar, 2026-12-21). One swallowed
    // event was not enough: a restore echoes more than once (the
    // text change, then the selection settling on the same text),
    // and the second echo re-expanded. So the restore leaves a
    // suppression window instead: while that package's field still
    // holds exactly the restored text, the matcher treats every
    // event from it as the echo, however many arrive. The window
    // ends when the field's text moves on or 1500 ms pass.
    private var echoPkg: String? = null
    private var echoText: String? = null
    private var echoUntil: Long = 0

    private data class UndoState(
        val pkg: String, val beforeText: String, val afterText: String,
        val beforeSel: Int, val at: Long,
        // Where the cursor stood right after the write, and whether the
        // automatic backspace-undo may fire at all. Actions never allow
        // it: their before and after differ by whole regions of text, so
        // a heuristic misfire restores a field the user just cleaned.
        // Their undo lives on the chip, where a tap is proof of intent.
        val afterSel: Int = 0, val autoUndo: Boolean = true
    )

    // Where the assistant was opened from, so its insertion can find the
    // field again even when opening the panel moved the input focus.
    private data class TargetSnapshot(
        val pkg: String, val text: String, val sel: Int, val selEnd: Int, val at: Long
    )
    private var assistantTarget: TargetSnapshot? = null

    // The assistant was opened over Lemma's own screen, where there is
    // no field to write in: a picked text is copied instead.
    private var assistantInLemma: Boolean = false

    // The app in front, read from window changes, and the app the
    // standing panel was opened over (1.9.41).
    private var frontPkg: String = ""
    private var panelHome: String = ""

    /** Every panel stands through here, so every panel knows its home. */
    private fun standPanel(view: View) {
        panelView = view
        panelHome = when {
            EngineState.uiForeground -> packageName
            frontPkg.isNotEmpty() -> frontPkg
            else -> curPkg
        }
    }

    private val assistantReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            if (intent.action == ACTION_SHOW_ASSISTANT && !prefs.enginePaused) showAssistant()
        }
    }
    private var receiverRegistered = false

    // The phrase book, held in memory. Until 1.6 every keystroke ran SQL:
    // a lookup for the word, and on any miss a full table read and sort
    // for suggestions, all on this service's main thread, in every app
    // the user typed in. The book now reloads only when Prefs.dbVersion
    // moves, which every write in the app bumps.
    private var bookVersion: Long = -1
    private var bookAll: List<Phrase> = emptyList()
    private var bookByShortcut: Map<String, Phrase> = emptyMap()
    private var bookListCounts: Map<Long, Int> = emptyMap()

    // Usage counters are written off the main thread, batched by the
    // executor; the visible bookkeeping (Prefs) stays immediate and atomic.
    private val io = java.util.concurrent.Executors.newSingleThreadExecutor()

    private fun ensureBook() {
        val v = prefs.dbVersion
        if (v == bookVersion) return
        bookVersion = v
        bookAll = db.allPhrases()
        bookByShortcut = bookAll.associateBy { it.shortcut.lowercase() }
        bookListCounts = db.listItemCounts()
    }

    private fun findShortcut(word: String): Phrase? {
        // The shortest-command setting stands at this one gate, so
        // every road that looks a word up (trigger, instant, within
        // words, the preview) honours it together: below the
        // length the user chose, a word is not a command while
        // typing. It does not appear, and it does not expand.
        if (word.length < prefs.minCommandLength) return null
        ensureBook()
        return bookByShortcut[word.lowercase()]
    }

    /** The same ranking Db.suggestionsFor documents, over the cached book. */
    private fun suggestions(word: String, limit: Int): List<Phrase> {
        if (word.length < 2) return emptyList()
        ensureBook()
        val w = word.lowercase()
        fun isSubsequence(needle: String, hay: String): Boolean {
            var i = 0
            for (ch in hay) if (i < needle.length && ch == needle[i]) i++
            return i == needle.length
        }
        return bookAll
            .filter { it.shortcut.lowercase() != w }
            .mapNotNull { p ->
                val s = p.shortcut.lowercase()
                val score = when {
                    s.startsWith(w) -> 0
                    s.contains(w) -> 1
                    isSubsequence(w, s) -> 2
                    w.length >= 3 && isSubsequence(s, w) -> 3
                    else -> return@mapNotNull null
                }
                score to p
            }
            .sortedWith(compareBy({ it.first }, { kotlin.math.abs(it.second.shortcut.length - word.length) }, { it.second.shortcut.lowercase() }))
            .take(limit)
            .map { it.second }
    }

    companion object {
        const val ACTION_SHOW_ASSISTANT = "com.oscarvelz.lemma.SHOW_ASSISTANT"
        private val TRIGGERS = setOf(' ', '.', ',', ';', ':', '?', '!', '\n')
        private val PUNCT = setOf('.', ',', ';', ':', '?', '!')
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        db = LemmaDb(this)
        prefs = Prefs(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        // The liveness truth is process-local (EngineState): a persisted
        // flag outlives the process and certifies a dead engine. The
        // timestamp stays in Prefs as display data only.
        EngineState.onConnected(System.currentTimeMillis())
        prefs.serviceConnectedAt = EngineState.connectedAt
        // This dynamic receiver is the ONLY door for the assistant broadcast.
        // A manifest receiver relaying the same action re-sent it forever:
        // the panel rebuilt itself dozens of times a second, flickering,
        // and no tap ever landed (found live on the 1.5.0 phone test).
        // Registration is guarded: a rebind in the same process runs this
        // again, and a double registration would outlive one unregister.
        if (!receiverRegistered) {
            val f = IntentFilter(ACTION_SHOW_ASSISTANT)
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(assistantReceiver, f, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION") registerReceiver(assistantReceiver, f)
            }
            receiverRegistered = true
        }
        CompanionService.start(this)
        Persistence.armWatchdog(this)
    }

    override fun onDestroy() {
        if (receiverRegistered) {
            try { unregisterReceiver(assistantReceiver) } catch (_: Exception) {}
            receiverRegistered = false
        }
        EngineState.onDisconnected()
        // No pending hide, clipboard restore or counter write may outlive
        // the service that owns it.
        handler.removeCallbacksAndMessages(null)
        hidePreviewRunnable = null
        hidePreview(); hidePanel()
        try { io.shutdown() } catch (_: Exception) {}
        CompanionService.start(this)
        Persistence.scheduleRestart(this)
        super.onDestroy()
    }

    override fun onInterrupt() {}

    // ---------------------------------------------------------------- events

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == applicationContext.packageName) {
            // Lemma's own screens never drive expansion, but a preview or
            // panel born over another app must not float into Lemma itself.
            // Only a window change hides them: the assistant's own search
            // field reports its typing under Lemma's package too, and the
            // panel must survive its own keystrokes.
            // And only while a real Lemma screen is in front (1.9.19):
            // Lemma's overlay windows carry Lemma's package too, and
            // adding one reports a window change for it, so this branch
            // was killing the preview with its own birth, in the same
            // second, again and again — the flicker under every report
            // since the first day. An overlay is not a screen;
            // EngineState.uiForeground, fed by the activity lifecycle,
            // is the difference.
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                EngineState.uiForeground
            ) {
                pvMark = "ventana propia de Lemma"
                hidePreview()
                // A panel opened from Lemma's own screen lives here
                // (1.9.41): its birth, and the screen regaining focus
                // when the doors box closes, both report a window of
                // Lemma's, and believing them closed the assistant in
                // the same instant it opened.
                if (panelHome != packageName) hidePanel()
            }
            return
        }
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED,
            AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED,
            AccessibilityEvent.TYPE_VIEW_CLICKED,
            AccessibilityEvent.TYPE_VIEW_FOCUSED,
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> Unit
            else -> return
        }
        // The world moved: a panel opened over one app is a stranger in
        // another, and its captured offsets belong to a field that is no
        // longer in front. Panels die when the window changes under them.
        // But the keyboard and the system bar are furniture of the app in
        // front, not a change of app (1.9.15): the keyboard's window state
        // churns as its suggestion strip settles after every word, and
        // treating that churn as a world change killed the preview within
        // a second of its appearing, in every app, however long its own
        // clock said it should stand (Oscar, 2026-12-21: "desaparece
        // inmediatamente igual", with 1.9.14's thirty seconds in place).
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && pkg != curPkg &&
            !isFurniturePkg(pkg)
        ) {
            pvMark = "cambió la ventana: $pkg"
            hidePreview()
        }
        // A panel belongs to the app it was opened over, which is not
        // always the app last typed in (1.9.41): opened from the tile
        // over an app with no field in use, the assistant closed when
        // the shade folded and that very app took its focus back.
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !isFurniturePkg(pkg)) {
            frontPkg = pkg
            if (pkg != panelHome && (panelHome == packageName || pkg != curPkg)) hidePanel()
        }
        // The probe stands in front of every gate (1.9.7): a text event
        // is recorded as received before anything can discard it, and
        // each gate leaves its name as the stage. Until now a blocked
        // or paused app left no trace at all, indistinguishable from
        // an event that never arrived.
        if (isTextEvent(event)) noteProbe(pkg, event, null, -1, "recibido")
        // The owner's off switch (the doors menu): while Lemma is turned
        // off, the engine sees nothing and draws nothing.
        if (prefs.enginePaused) {
            if (isTextEvent(event)) prefs.probeStage = "en pausa"
            pvMark = "en pausa"; hidePreview(); hidePanel(); pending = null; return
        }
        if (!prefs.appAllowed(pkg)) {
            if (isTextEvent(event)) prefs.probeStage = "bloqueado por el filtro de apps"
            pvMark = "filtro de apps"; hidePreview(); return
        }
        val node = eventEditNode(event) ?: focusedEditNode(pkg) ?: run {
            // Only a text event that finds no field means the field
            // is gone and the preview with it (1.9.14). A focus or
            // click echo that resolves no node says nothing about
            // the field the preview serves, and no longer kills it.
            if (isTextEvent(event)) {
                noteProbe(pkg, event, null, -1)
                pvMark = "se perdió el campo"
                hidePreview()
            }
            return
        }
        // Password fields are out of bounds unless the user opts in: there
        // is nothing to gain by expanding text where a password is typed.
        if (node.isPassword && !prefs.workInPasswords) {
            if (isTextEvent(event)) prefs.probeStage = "campo de contraseña"
            pvMark = "campo de contraseña"; hidePreview(); pending = null; return
        }
        val bounds = Rect()
        try { node.getBoundsInScreen(bounds) } catch (_: Exception) {}
        if (bounds.width() > 0) lastBounds = bounds
        var text = node.text?.toString() ?: ""
        // Some apps report a selection beyond the end of their text. Trusted
        // raw, that index crashed the engine inside this very method while
        // every status screen stayed green. It is coerced once, here, and
        // only the coerced value travels downstream.
        var sel = node.textSelectionStart.coerceIn(0, text.length)
        if (isTextEvent(event) && (node.textSelectionStart < 0 || node.textSelectionStart > text.length)) {
            // A field can report its text faithfully and its cursor not
            // at all (selection -1): Beeper's editor does exactly this,
            // and the coerced 0 left the matcher staring at the start of
            // the field forever, so no word ever formed there while the
            // same engine expanded everywhere else (Oscar's probe
            // photos, 2026-12-21: Beeper events arrive, text reads, and
            // no match record for Beeper exists). The event itself
            // knows where the cursor stands: a text change ends where
            // its added text ends, a selection change starts at
            // fromIndex.
            sel = when (event.eventType) {
                AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED ->
                    (event.fromIndex + event.addedCount).coerceIn(0, text.length)
                AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED ->
                    event.fromIndex.coerceIn(0, text.length)
                else -> sel
            }
        }
        if (text.isEmpty() && isTextEvent(event)) {
            // A field that cannot speak for itself: inside Beeper's
            // bubble the node reports no text at all, and every reader
            // downstream took that silence for an empty field, so
            // nothing ever matched there (Oscar, 2026-12-21: nothing
            // worked in the bubble, and Texpand worked). The event
            // itself carries the text it announces, and the cursor
            // stands where the announced change ended.
            val payload = try { event.text?.joinToString("") { it } ?: "" } catch (_: Exception) { "" }
            if (payload.isNotEmpty()) {
                text = payload
                sel = if (event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED)
                    event.fromIndex.coerceIn(0, text.length)
                else
                    (event.fromIndex + event.addedCount).coerceIn(0, text.length)
            }
        }
        if (isTextEvent(event)) noteProbe(pkg, event, node, text.length)
        curPkg = pkg; curText = text; curSel = sel
        if (isTextEvent(event)) {
            // The handler diary, per package: what kind of event this
            // was and where the cursor stood when the matcher got its
            // chance. Written before the undo and the matcher run, so
            // even an event that never reaches the matcher leaves its
            // numbers behind.
            val diary = org.json.JSONObject()
            diary.put("k", if (event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) "texto" else "selección")
            diary.put("s", sel); diary.put("l", text.length)
            probeMerge(pkg, diary)
        }

        if (event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {
            if (tryUndo(node, text, sel, pkg)) return
            handleTextChange(node, text, sel, pkg)
        } else if (event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED) {
            // A custom editor may report typing only as selection
            // movement, never as a text change; until 1.9.6 the engine
            // did not even subscribe to those events. A selection event
            // is processed only through the undo and the trigger: a
            // bare cursor move into old text must never expand on its
            // own, but a cursor standing right after a shortcut and
            // its trigger is a typing story, and it is answered.
            if (tryUndo(node, text, sel, pkg)) return
            if (sel >= 2 && text[sel - 1] in TRIGGERS) handleTextChange(node, text, sel, pkg)
        }
    }

    private fun isTextEvent(e: AccessibilityEvent): Boolean =
        e.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED ||
            e.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED

    /** Packages whose windows belong to the current app's furniture:
     *  the system bar and the keyboard on duty. Their window-state
     *  events say nothing about which app is in front. */
    private fun isFurniturePkg(pkg: String): Boolean {
        if (pkg == "com.android.systemui") return true
        val flat = try {
            android.provider.Settings.Secure.getString(
                contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD
            )
        } catch (_: Exception) { null }
        val ime = flat?.substringBefore('/')?.takeIf { it.isNotEmpty() }
        return pkg == ime
    }

    /**
     * The field the event itself names. A floating bubble or a second
     * window (Beeper's reply bubble, Oscar's report of 2026-12-21) is
     * not the active window, so deriving the field from the active
     * window's focus found nothing there and the engine stayed silent,
     * as if off, while working everywhere else. The event's own source
     * is the field that changed; it is trusted first, and the window
     * search remains as the fallback it always was.
     */
    private fun probeTypeName(t: Int): String = when (t) {
        AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> "texto cambiado"
        AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED -> "selección cambiada"
        AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> "ventana cambiada"
        AccessibilityEvent.TYPE_VIEW_CLICKED -> "tocado"
        AccessibilityEvent.TYPE_VIEW_FOCUSED -> "enfocado"
        AccessibilityEvent.TYPE_WINDOWS_CHANGED -> "ventanas cambiadas"
        else -> "tipo $t"
    }

    /**
     * Merge fields into one package's probe entry (1.9.10): the diary
     * (event kind, cursor, text length), the match record (word and
     * gates) and the undo record each write only their own fields, so
     * no writer erases another's evidence. At most eight packages are
     * kept; the oldest reading is dropped.
     */
    private fun probeMerge(pkg: String, fields: org.json.JSONObject) {
        try {
            val map = if (prefs.probeWordsJson.isEmpty()) org.json.JSONObject()
                else org.json.JSONObject(prefs.probeWordsJson)
            val rec = map.optJSONObject(pkg) ?: org.json.JSONObject()
            val keys = fields.keys()
            while (keys.hasNext()) { val k = keys.next(); rec.put(k, fields.get(k)) }
            rec.put("at", System.currentTimeMillis())
            map.put(pkg, rec)
            if (map.length() > 8) {
                var oldestKey: String? = null; var oldestAt = Long.MAX_VALUE
                val ks = map.keys()
                while (ks.hasNext()) {
                    val k = ks.next()
                    val a = map.optJSONObject(k)?.optLong("at", 0) ?: 0
                    if (a < oldestAt) { oldestAt = a; oldestKey = k }
                }
                if (oldestKey != null) map.remove(oldestKey)
            }
            prefs.probeWordsJson = map.toString()
        } catch (_: Exception) { }
    }

    /** The probe's handler-level write, throttled to one per second. */
    private fun noteProbe(pkg: String, event: AccessibilityEvent, node: AccessibilityNodeInfo?, textLen: Int, stage: String = "leído") {
        val now = System.currentTimeMillis()
        // Throttled to one write per second, with one exception: a
        // "read" that completes a "received" written moments earlier
        // always lands, or the front write would starve the very
        // reading it exists to announce.
        if (now - prefs.probeAt < 1000 && !(prefs.probeStage == "recibido" && stage == "leído")) return
        prefs.probeAt = now
        prefs.probePkg = pkg
        prefs.probeType = probeTypeName(event.eventType)
        prefs.probeNode = node != null
        prefs.probeEditable = node?.isEditable == true
        prefs.probePayload = try { event.text?.sumOf { it.length } ?: 0 } catch (_: Exception) { 0 }
        prefs.probeText = textLen
        prefs.probeClass = node?.className?.toString() ?: event.className?.toString() ?: ""
        prefs.probeStage = stage
    }

    private fun eventEditNode(event: AccessibilityEvent): AccessibilityNodeInfo? {
        val src = try { event.source } catch (_: Exception) { null } ?: return null
        if (src.isEditable) {
            try { src.refresh() } catch (_: Exception) {}
            return src
        }
        // A text change is its own proof: a node that just changed its
        // text IS a text field, whatever its flags say. Inside a web
        // hosted field (Beeper's bubble) the node does not call itself
        // editable; until 1.9.4 that answer ended the search here.
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {
            val carries = try { event.text?.any { it.isNotEmpty() } == true } catch (_: Exception) { false }
            if (carries) {
                try { src.refresh() } catch (_: Exception) {}
                return src
            }
        }
        // The named node is not always the field itself: inside a
        // bubble the event can name a node inside the field, or the
        // container around it. Walk up first, then search down.
        var up: AccessibilityNodeInfo? = try { src.parent } catch (_: Exception) { null }
        var hops = 0
        while (up != null && hops < 6) {
            if (up.isEditable) {
                try { up.refresh() } catch (_: Exception) {}
                return up
            }
            up = try { up.parent } catch (_: Exception) { null }
            hops++
        }
        return findEditable(src)
    }

    private fun focusedEditNode(pkg: String): AccessibilityNodeInfo? {
        val root = rootInActiveWindow
        if (root != null) {
            val focused = try { root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) } catch (_: Exception) { null }
            if (focused != null && focused.isEditable) return focused
            findEditable(root)?.let { return it }
        }
        // Every window the service can see, the event's own app first.
        // A floating bubble lives in a window of its own, and until
        // 1.9.3 only the active window was ever searched, so a field
        // inside a bubble stayed invisible even with its event in
        // hand. The service config now asks for the interactive
        // windows (flagRetrieveInteractiveWindows) so this list is
        // real; without the flag it comes back empty and the search
        // simply ends, as it did before.
        val wins = try { windows } catch (_: Exception) { null } ?: return null
        val ordered = wins.sortedWith(
            compareByDescending<AccessibilityWindowInfo> {
                try { it.root?.packageName?.toString() == pkg } catch (_: Exception) { false }
            }.thenByDescending { it.isActive }.thenByDescending { it.layer }
        )
        for (w in ordered) {
            val r = try { w.root } catch (_: Exception) { null } ?: continue
            val focused = try { r.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) } catch (_: Exception) { null }
            if (focused != null && focused.isEditable) return focused
            findEditable(r)?.let { return it }
        }
        return null
    }

    private fun findEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable && node.isFocused) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findEditable(child)?.let { return it }
        }
        return null
    }

    /** The word directly before the cursor, and where it starts. */
    private fun wordBefore(text: String, sel: Int): Pair<String, Int> {
        if (sel <= 0) return "" to sel
        var start = sel
        while (start > 0 && (text[start - 1].isLetterOrDigit() || text[start - 1] == '_')) start--
        return text.substring(start, sel) to start
    }

    private fun handleTextChange(node: AccessibilityNodeInfo, text: String, sel: Int, pkg: String) {
        if (sel < 0) return
        // Inside the undo's suppression window, an event from the
        // restored field holding the restored text is the restore's
        // own echo, not typing: it is not matched and not recorded.
        if (echoText != null) {
            if (pkg == echoPkg && text == echoText &&
                System.currentTimeMillis() < echoUntil
            ) return
            if (pkg == echoPkg) { echoText = null; echoPkg = null }
        }
        // The match-check record: what the matcher saw at this cursor,
        // kept unthrottled for any word of two or more letters, so a
        // field where nothing expands names its own failing gate.
        run {
            val trig = sel >= 1 && text[sel - 1] in TRIGGERS
            val (w, _) = if (trig) wordBefore(text, sel - 1) else wordBefore(text, sel)
            if (w.length >= 2) {
                val found = findShortcut(w)
                val gate = if (found != null) {
                    if (eff(found.oTrigger, prefs.expandOnTrigger)) "abierta" else "cerrada"
                } else ""
                val now = System.currentTimeMillis()
                prefs.probeWord = w
                prefs.probeWordFound = found != null
                prefs.probeWordTrigger = trig
                prefs.probeWordGate = gate
                prefs.probeWordAt = now
                // The same record, kept per package (1.9.9), merged
                // with the diary and undo fields (1.9.10).
                val rec = org.json.JSONObject()
                rec.put("w", w); rec.put("f", found != null); rec.put("t", trig)
                rec.put("g", gate)
                probeMerge(pkg, rec)
            }
        }
        // Was a trigger just typed after a word?
        if (sel >= 2 && text[sel - 1] in TRIGGERS) {
            val trigger = text[sel - 1]
            val (word, start) = wordBefore(text, sel - 1)
            if (word.isNotEmpty()) {
                val p = findShortcut(word)
                if (p != null) prefs.probeStage = "coincide: ${p.shortcut}"
                if (p != null && eff(p.oTrigger, prefs.expandOnTrigger)) {
                    if (p.kind == 1) { showChooser(p, node, start, sel - 1, pkg, trigger); return }
                    if (p.kind == 2) { runAction(node, p, start, sel, start + word.length + 1, pkg); return }
                    if (p.kind == 3) { expandImage(node, p, start, sel, pkg); return }
                    expand(node, p, typed = word, start = start, end = sel, trigger = trigger, pkg = pkg, fieldText = text)
                    return
                }
                // Expansion inside a longer word, when allowed.
                if (prefs.withinWords) {
                    for (len in word.length - 1 downTo 2) {
                        val suffix = word.substring(word.length - len)
                        val sp = findShortcut(suffix) ?: continue
                        if (sp.kind != 0) continue
                        if (!eff(sp.oWithinWords, prefs.withinWords)) continue
                        if (!eff(sp.oTrigger, prefs.expandOnTrigger)) continue
                        expand(node, sp, typed = suffix, start = sel - 1 - len, end = sel, trigger = trigger, pkg = pkg, fieldText = text)
                        return
                    }
                }
            }
        }
        // No trigger: instant expansion, or a preview waiting for a tap.
        val (word, start) = wordBefore(text, sel)
        if (word.isEmpty()) {
            // A reading that finds no word at the cursor disagrees
            // about the cursor, not necessarily about the word: if
            // the standing card's word still stands at its birth
            // place, the card stays and this reading passes.
            if (pvSpanHolds(text, pkg)) return
            graceHide("la palabra dejó el cursor"); pending = null; return
        }
        val p = findShortcut(word)
        if (p != null) {
            prefs.probeStage = "coincide: ${p.shortcut}"
            if (p.kind == 0 && eff(p.oInstant, prefs.instantDefault)) {
                expand(node, p, typed = word, start = start, end = sel, trigger = null, pkg = pkg, fieldText = text)
                return
            }
            if (prefs.previewEnabled) {
                pending = p; pendingTyped = word
                showPreview(p)
            } else {
                // Nothing will be drawn for this word; a chip drawn for the
                // previous word must not survive into a state it no longer
                // describes.
                pending = null
                pvMark = "vista previa apagada"
                hidePreview()
            }
            return
        }
        pending = null
        if (prefs.suggestionsEnabled && word.length in 2..10) {
            val s = suggestions(word, prefs.suggestionMax)
            // A count worth interrupting for is two or more near
            // shortcuts. One near shortcut is reached faster by typing
            // its next letter, and a chip that announces "1" on every
            // other keystroke is noise, in Oscar's verdict. The length
            // cap (1.9.12) is the same verdict one step further: a
            // token longer than any shortcut anyone types toward, a
            // pasted link fragment of 17 letters, "matched" six
            // shortcuts by subsequence and announced them over the
            // keyboard. A stem is short or it is not a stem.
            if (s.size >= 2) { showSuggestionChip(s, word); return }
        }
        // The same span rule at the other tail: a reading whose
        // cursor word is something else does not kill a card whose
        // own word still stands untouched at its birth place.
        if (pvSpanHolds(text, pkg)) return
        graceHide("la palabra no es atajo: $word")
    }

    // -------------------------------------------------------------- expansion

    private fun expand(
        node: AccessibilityNodeInfo, p: Phrase, typed: String,
        start: Int, end: Int, trigger: Char?, pkg: String,
        fieldText: String
    ) {
        pvMark = "se expandió"; hidePreview(); hidePanel()
        var body = p.phrase
        if (eff(p.oSmartCase, prefs.smartCase)) body = Variables.smartCase(typed, body)
        val (withVars, cursorInBody) = Variables.apply(body, this)
        var insertion = withVars
        var cursorOffset = if (cursorInBody >= 0) cursorInBody else insertion.length
        if (trigger != null && trigger in PUNCT) {
            insertion += trigger
            // {cursor} already names its place inside the phrase; the
            // punctuation lands after it and does not move it.
            if (cursorInBody < 0) cursorOffset += 1
        }
        if (trigger == ' ' && eff(p.oAppendSpace, prefs.appendSpace)) {
            insertion += " "
            if (cursorInBody < 0) cursorOffset += 1
        }
        // The text is read from the field at the moment of the act, never
        // from the snapshot the surface was drawn against: between the
        // drawing and the tap the user may have typed on, switched fields
        // or switched apps, and splicing stale offsets into a live field
        // writes the wrong text into the wrong place. A field that
        // reports no text at all (the mute bubble field) falls back to
        // the text the decision was made against in this same event;
        // until 1.9.4 the null ended the expansion in silence.
        val before = node.text?.toString() ?: fieldText
        if (start < 0 || end < start || end > before.length) return
        val newText = before.substring(0, start) + insertion + before.substring(end)
        val newSel = start + cursorOffset
        lastUndo = if (eff(p.oUndo, prefs.undoOnBackspace))
            UndoState(pkg, before, newText, start + typed.length + if (trigger != null) 1 else 0, System.currentTimeMillis(), afterSel = newSel)
        else null

        if (tryReplace(node, pkg, newText, newSel, start, end, insertion)) {
            prefs.probeStage = "expandida"
            noteSuccess(pkg, p.id); noteUndoArmed(); return
        }
        prefs.probeStage = "la escritura falló"
        prefs.noteFailure(pkg)
    }

    // --------------------------------------------------------------- images

    /**
     * An image shortcut typed: the picture goes on the clipboard as a
     * content Uri (with a read grant for the app in front), the typed
     * shortcut is selected, and a paste replaces it with the image. The
     * user's own clipboard comes back right after, guarded by the same
     * one-time label the text road uses. There is no text to verify
     * against, so the paste action's own answer is the verdict, and a
     * field that refuses images is remembered as a failure for that app.
     */
    private fun expandImage(
        node: AccessibilityNodeInfo, p: Phrase, start: Int, end: Int, pkg: String
    ) {
        hidePreview(); hidePanel()
        expandImageAt(node, p, start.coerceAtLeast(0), end.coerceAtLeast(start), pkg)
    }

    /** An image tapped in the assistant: paste it into the field it came from. */
    private fun pasteImageOnTarget(p: Phrase) {
        val resolved = resolveTargetNode() ?: run {
            assistantTarget?.let { prefs.noteFailure(it.pkg) }
            showPanelMessage("La imagen no se pegó", "No se pudo llegar a ese campo. Toca el campo y abre el asistente de nuevo.")
            return
        }
        val (node, target) = resolved
        val cur = node.text?.toString() ?: ""
        var sel = node.textSelectionStart
        var selEnd = node.textSelectionEnd
        if (target != null && cur == target.text) { sel = target.sel; selEnd = target.selEnd }
        if (sel < 0) { sel = cur.length; selEnd = cur.length }
        sel = sel.coerceIn(0, cur.length)
        selEnd = selEnd.coerceIn(sel, cur.length)
        val proxy = Phrase()
        proxy.id = p.id; proxy.phrase = p.phrase; proxy.kind = 3
        expandImageAt(node, proxy, sel, selEnd, target?.pkg ?: curPkg)
    }

    private fun expandImageAt(
        node: AccessibilityNodeInfo, p: Phrase, start: Int, end: Int, pkg: String
    ) {
        if (!Images.exists(this, p.phrase)) { prefs.noteFailure(pkg); return }
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val saved = try { cm.primaryClip } catch (_: Exception) { null }
        val uri = Images.uriFor(this, p.phrase)
        val token = "lemma-img:" + System.nanoTime()
        try {
            grantUriPermission(pkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            cm.setPrimaryClip(ClipData.newUri(contentResolver, token, uri))
        } catch (_: Exception) {
            prefs.noteFailure(pkg)
            return
        }
        val selArgs = Bundle()
        selArgs.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start)
        selArgs.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end)
        val selected = try { node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs) } catch (_: Exception) { false }
        val pasted = selected && try { node.performAction(AccessibilityNodeInfo.ACTION_PASTE) } catch (_: Exception) { false }
        handler.postDelayed({
            try {
                val nowLabel = cm.primaryClipDescription?.label?.toString()
                if (nowLabel == token) {
                    if (saved != null) cm.setPrimaryClip(saved) else cm.setPrimaryClip(ClipData.newPlainText("", ""))
                }
                revokeUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {}
        }, 1200)
        if (pasted) noteSuccess(pkg, p.id) else prefs.noteFailure(pkg)
    }

    // --------------------------------------------------------------- actions

    /** Set the whole field text and a selection range, verifying the text. */
    private fun setTextRange(node: AccessibilityNodeInfo, newText: String, selStart: Int, selEnd: Int): Boolean {
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
        val ok = try { node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) } catch (_: Exception) { false }
        if (!ok) return false
        val selArgs = Bundle()
        selArgs.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, selStart.coerceIn(0, newText.length))
        selArgs.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, selEnd.coerceIn(0, newText.length))
        try { node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs) } catch (_: Exception) {}
        node.refresh()
        // A node that reports no text cannot be verified by reading:
        // the action's own answer is the verdict (the mute-node rule,
        // 1.9.5; without it a web-hosted field failed every write on
        // paper even when the text had landed).
        val after = node.text?.toString()
        return after == newText || (after == null && ok)
    }

    /**
     * Run an action's steps over a field state and write the result back
     * once. Clipboard and share steps act as the sequence reaches them.
     */
    private fun executeSteps(node: AccessibilityNodeInfo, p: Phrase, fieldText: String, init: AState): AState? {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        // Enter and the count report are deferred until the final
        // text is written: pressed earlier, Enter would send the
        // field's old text, and a report shown mid-sequence would
        // describe a state the field never reached if the write
        // then failed.
        var wantEnter = false
        var reportText: String? = null
        val fx = object : Actions.Effects {
            override fun pressEnter() { wantEnter = true }
            override fun report(text: String) { reportText = text }
            override fun readClip(): String = Variables.clipboardText(this@ExpansionService)
            override fun writeClip(text: String) {
                try { cm.setPrimaryClip(ClipData.newPlainText("lemma", text)) } catch (_: Exception) {}
            }
            override fun share(text: String) {
                try {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(Intent.createChooser(send, null).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                } catch (_: Exception) {}
            }
            override fun email(text: String) {
                try {
                    val send = Intent(Intent.ACTION_SENDTO).apply {
                        data = android.net.Uri.parse("mailto:")
                        putExtra(Intent.EXTRA_TEXT, text)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(Intent.createChooser(send, null).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                } catch (_: Exception) { share(text) }
            }
        }
        var st = init.clamped()
        for (step in Actions.decode(p.phrase)) {
            val s = if (step.code == "insert") {
                val (body, _) = Variables.apply(step.param, this)
                AStep("insert", body.replace("%|", ""))
            } else step
            st = Actions.apply(st, s, fx)
        }
        val written = if (setTextRange(node, st.text, st.selStart, st.selEnd)) true
        // Degraded road: paste the resulting text over the whole field.
        else pasteReplace(node, 0, fieldText.length, st.text, st.selEnd, st.text)
        if (!written) return null
        if (wantEnter && android.os.Build.VERSION.SDK_INT >= 30) {
            // ACTION_IME_ENTER lives on the AccessibilityAction
            // class, not on the node (the first build taught this).
            try {
                node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            } catch (_: Exception) {}
        }
        reportText?.let { showPanelMessage("Conteo", it) }
        return st
    }

    /** An action typed as a shortcut: remove the shortcut (and its trigger), then run. */
    private fun runAction(
        node: AccessibilityNodeInfo, p: Phrase,
        cutStart: Int, cutEnd: Int, undoBeforeSel: Int, pkg: String
    ) {
        hidePreview(); hidePanel()
        val fieldText = node.text?.toString() ?: curText
        val cs = cutStart.coerceIn(0, fieldText.length)
        val ce = cutEnd.coerceIn(cs, fieldText.length)
        val base = fieldText.removeRange(cs, ce)
        val fin = executeSteps(node, p, fieldText, AState(base, cs, cs))
        if (fin != null) {
            node.refresh()
            val after = node.text?.toString() ?: fin.text
            // Delete undoes an action too, as in Texpand (Oscar,
            // 2026-12-21). Until 1.9.5 actions were excluded because
            // the old automatic undo guessed; the strict three-way
            // proof that replaced it in 1.9.1 is what makes this safe.
            // The proof needs the cursor the steps actually left: a
            // point cursor arms it, a standing selection does not.
            val armSel = if (fin.selStart == fin.selEnd) fin.selEnd else -1
            lastUndo = if (eff(p.oUndo, prefs.undoOnBackspace))
                UndoState(pkg, fieldText, after, undoBeforeSel, System.currentTimeMillis(), afterSel = armSel)
            else null
            prefs.probeStage = "la acción corrió"
            noteSuccess(pkg, p.id)
            noteUndoArmed()
        } else {
            prefs.probeStage = "la acción falló"
            prefs.noteFailure(pkg)
        }
    }

    /** An action tapped in the assistant: run it on the field it came from. */
    private fun runActionOnTarget(p: Phrase) {
        val resolved = resolveTargetNode()
        if (resolved == null) {
            assistantTarget?.let { prefs.noteFailure(it.pkg) }
            showPanelMessage("La acción no se ejecutó", "No se pudo llegar a ese campo. Toca el campo y abre el asistente de nuevo.")
            return
        }
        val (node, target) = resolved
        val pkg = target?.pkg ?: curPkg
        val cur = node.text?.toString() ?: ""
        var sel = node.textSelectionStart
        var selEnd = node.textSelectionEnd
        if (target != null && cur == target.text) {
            sel = target.sel; selEnd = target.selEnd
        }
        if (sel < 0) { sel = cur.length; selEnd = cur.length }
        sel = sel.coerceIn(0, cur.length)
        selEnd = selEnd.coerceIn(sel, cur.length)
        val fin = executeSteps(node, p, cur, AState(cur, sel, selEnd))
        if (fin != null) {
            node.refresh()
            val after = node.text?.toString() ?: fin.text
            val armSel = if (fin.selStart == fin.selEnd) fin.selEnd else -1
            lastUndo = if (eff(p.oUndo, prefs.undoOnBackspace))
                UndoState(pkg, cur, after, sel, System.currentTimeMillis(), afterSel = armSel)
            else null
            prefs.probeStage = "la acción corrió"
            noteSuccess(pkg, p.id)
            noteUndoArmed()
        } else if (pkg.isNotEmpty()) {
            prefs.probeStage = "la acción falló"
            prefs.noteFailure(pkg)
        }
    }

    private fun setText(node: AccessibilityNodeInfo, newText: String, newSel: Int): Boolean {
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
        val ok = try { node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) } catch (_: Exception) { false }
        if (!ok) return false
        setSelection(node, newSel)
        node.refresh()
        // The mute-node rule (see setTextRange): no text to read back
        // means the action's own answer decides.
        val after = node.text?.toString()
        return after == newText || after == null
    }

    private fun setSelection(node: AccessibilityNodeInfo, pos: Int) {
        val args = Bundle()
        args.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, pos)
        args.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, pos)
        try { node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args) } catch (_: Exception) {}
    }

    private fun pasteReplace(
        node: AccessibilityNodeInfo, start: Int, end: Int, insertion: String, newSel: Int,
        expected: String
    ): Boolean {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val saved = try { cm.primaryClip } catch (_: Exception) { null }
        // The clip carries a one-time label, so the delayed restore can
        // prove the clipboard still holds what THIS call put there before
        // giving the user's clip back. Until 1.6 the restore fired blind:
        // a copy made inside the window was overwritten by the old clip,
        // and the function reported the paste action's word as success
        // even when its own verification said the text never landed.
        val token = "lemma:" + System.nanoTime()
        cm.setPrimaryClip(ClipData.newPlainText(token, insertion))
        val selArgs = Bundle()
        selArgs.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start)
        selArgs.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end)
        val selected = try { node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs) } catch (_: Exception) { false }
        val pasted = selected && try { node.performAction(AccessibilityNodeInfo.ACTION_PASTE) } catch (_: Exception) { false }
        handler.postDelayed({
            try {
                val nowLabel = cm.primaryClipDescription?.label?.toString()
                if (nowLabel == token) {
                    if (saved != null) cm.setPrimaryClip(saved) else cm.setPrimaryClip(ClipData.newPlainText("", ""))
                }
            } catch (_: Exception) {}
        }, 700)
        if (!pasted) return false
        node.refresh()
        val after = node.text?.toString()
        // A node that reports no text cannot be verified by reading
        // (the mute-node rule, 1.9.5): the paste action's own answer
        // is the verdict there.
        if (after == null) {
            setSelection(node, newSel)
            return true
        }
        // The paste is proven against the field as it should now read,
        // not against the insertion merely being present somewhere in
        // it. Until 1.9.2 the test was "contains the insertion", which
        // a failed selection passes with honours: the paste lands at
        // the cursor, the field reads shortcut + expansion together,
        // and the road reported success (Oscar's report of 2026-12-21:
        // the command did not disappear). A wrong landing is repaired
        // once by the set-text road before anyone books a failure.
        if (after == expected) {
            setSelection(node, newSel)
            return true
        }
        return setText(node, expected, newSel)
    }

    /**
     * Both replacement roads, ordered by what this app taught us before:
     * where set-text failed and paste worked, paste goes first from then on,
     * and the lesson is kept per app.
     */
    private fun tryReplace(
        node: AccessibilityNodeInfo, pkg: String, newText: String, newSel: Int,
        selStart: Int, selEnd: Int, insertion: String
    ): Boolean {
        if (prefs.road(pkg) == 2) {
            if (pasteReplace(node, selStart, selEnd, insertion, newSel, newText)) return true
            if (setText(node, newText, newSel)) { prefs.setRoad(pkg, 1); return true }
            return false
        }
        if (setText(node, newText, newSel)) { prefs.setRoad(pkg, 1); return true }
        if (pasteReplace(node, selStart, selEnd, insertion, newSel, newText)) { prefs.setRoad(pkg, 2); return true }
        return false
    }

    private fun tryUndo(node: AccessibilityNodeInfo, text: String, sel: Int, pkg: String): Boolean {
        val u = lastUndo ?: return false
        // Actions never undo from a keystroke guess (see UndoState).
        if (!u.autoUndo) return false
        // Another app's field is never this expansion's field.
        if (pkg != u.pkg) { prefs.probeUndo = "perdido: otra app"; val r = org.json.JSONObject(); r.put("u", "perdido: otra app"); probeMerge(u.pkg, r); lastUndo = null; return false }
        if (System.currentTimeMillis() - u.at > 10_000) { prefs.probeUndo = "perdido: demasiado tarde"; val r = org.json.JSONObject(); r.put("u", "perdido: demasiado tarde"); probeMerge(u.pkg, r); lastUndo = null; return false }
        // The one true undo backspace, proven three ways: same field's
        // text, the cursor exactly one step behind where the expansion
        // left it, and the text missing exactly the character that stood
        // there. Until 1.9.1 the test was "the whole field equals the
        // after-text minus its last character", which any app that trims
        // or reformats its own field could trip, resurrecting whole
        // regions of deleted text: the field went crazy, in Oscar's word.
        val a = u.afterSel
        if (a in 1..u.afterText.length && sel == a - 1 &&
            text == u.afterText.removeRange(a - 1, a)
        ) {
            prefs.probeUndo = "disparado"
            val r = org.json.JSONObject(); r.put("u", "disparado"); probeMerge(u.pkg, r)
            lastUndo = null
            echoPkg = u.pkg; echoText = u.beforeText
            echoUntil = System.currentTimeMillis() + 1500
            setText(node, u.beforeText, u.beforeSel)
            return true
        }
        if (text != u.afterText) {
            prefs.probeUndo = "perdido: el texto del campo cambió"
            val r = org.json.JSONObject(); r.put("u", "perdido: el texto del campo cambió"); probeMerge(u.pkg, r)
            lastUndo = null
        }
        return false
    }

    private fun noteSuccess(pkg: String, phraseId: Long? = null) {
        // One atomic write for the visible facts; the usage counter goes
        // to the background executor, off the engine's main thread.
        prefs.noteExpansion(pkg)
        if (phraseId != null) {
            val id = phraseId
            try { io.execute { try { db.markUsed(id) } catch (_: Exception) {} } } catch (_: Exception) {}
        }
    }

    private fun findEditableByText(node: AccessibilityNodeInfo, text: String, pkg: String): AccessibilityNodeInfo? {
        if (node.isEditable && node.text?.toString() == text &&
            (pkg.isEmpty() || node.packageName?.toString() == pkg)
        ) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findEditableByText(child, text, pkg)?.let { return it }
        }
        return null
    }

    /**
     * The field an assistant tap belongs to, proven rather than assumed:
     * the focused field if it still holds the snapshot's text, else the
     * editable in the snapshot's own app whose text matches exactly.
     * Until 1.6 the recovery matched the first field with equal text in
     * any app (two empty fields were interchangeable), and success and
     * failure were booked against whatever app the last event touched.
     */
    private fun resolveTargetNode(): Pair<AccessibilityNodeInfo, TargetSnapshot?>? {
        if (assistantInLemma) return null
        var node = focusedEditNode(assistantTarget?.pkg ?: curPkg) ?: return null
        val target = assistantTarget
        if (target != null && System.currentTimeMillis() - target.at < 120_000) {
            val focusedText = node.text?.toString() ?: ""
            val focusedPkg = node.packageName?.toString() ?: ""
            if (focusedText != target.text || focusedPkg != target.pkg) {
                val root = rootInActiveWindow
                val recovered = if (root != null) findEditableByText(root, target.text, target.pkg) else null
                if (recovered != null) node = recovered
                else if (focusedPkg != target.pkg) return null
            }
        }
        return node to target
    }

    /** Insert arbitrary text into the field the assistant was opened for. */
    private fun insertIntoField(text: String, phraseId: Long? = null) {
        val resolved = resolveTargetNode()
        if (resolved == null && assistantTarget == null) {
            // Opened with no field to serve (Lemma's own screen, or an
            // app where nothing was being typed): the pick is copied,
            // not lost behind an error (1.9.41).
            val (body, _) = Variables.apply(text, this)
            val copied = try {
                (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("lemma", body))
                true
            } catch (_: Exception) { false }
            if (copied) showPanelMessage("Copiado", "Aquí no hay un campo donde escribirlo. Pégalo donde lo necesites.")
            else showPanelMessage("El texto no se copió", "Toca un campo y abre el asistente de nuevo.")
            return
        }
        if (resolved == null) {
            assistantTarget?.let { prefs.noteFailure(it.pkg) }
            showPanelMessage("El texto no se insertó", "No se pudo llegar a ese campo. Toca el campo y abre el asistente de nuevo.")
            return
        }
        val (node, target) = resolved
        val pkg = target?.pkg ?: curPkg
        val cur = node.text?.toString() ?: ""
        var sel = node.textSelectionStart
        var selEnd = node.textSelectionEnd
        if (target != null && cur == target.text) {
            sel = target.sel; selEnd = target.selEnd
        }
        if (sel < 0) { sel = cur.length; selEnd = cur.length }
        sel = sel.coerceIn(0, cur.length)
        selEnd = selEnd.coerceIn(sel, cur.length)
        val (body, cursorInBody) = Variables.apply(text, this)
        val newText = cur.substring(0, sel) + body + cur.substring(selEnd)
        val newSel = sel + if (cursorInBody >= 0) cursorInBody else body.length
        val ok = tryReplace(node, pkg, newText, newSel, sel, selEnd, body)
        if (ok) {
            // An insertion arms the same backspace undo as an expansion.
            // Until 1.9.8 this path never armed it: the undo chip its
            // caller shows rode on whatever state an earlier expansion
            // had left, and delete after an assistant insertion did
            // nothing (Oscar's Muse test, 2026-12-21: "failure in
            // both ends").
            if (prefs.undoOnBackspace)
                lastUndo = UndoState(pkg, cur, newText, sel, System.currentTimeMillis(), afterSel = newSel)
            noteSuccess(pkg, phraseId)
        }
        else if (pkg.isNotEmpty()) prefs.noteFailure(pkg)
    }

    // ---------------------------------------------------------------- overlays

    private fun card(): LinearLayout {
        // Every overlay is built here, so every overlay wears the theme the
        // user chose, read fresh at the moment the surface is born. The
        // geometry is the app's own, in dp: until 1.6 the overlays were a
        // second design system in raw pixels (radius 36, padding 28/20,
        // widths 760/820), tuned on one phone and wrong on every other.
        if (::prefs.isInitialized) Ui.applyTheme(Themes.byId(prefs.themeId))
        val lay = object : LinearLayout(this) {
            // The assistant and the record editor hold the focus, so
            // the back key arrives here and nowhere else; unanswered,
            // it left the phone's back dead until Close was tapped.
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && panelView === this) {
                    if (event.action == KeyEvent.ACTION_UP) hidePanel()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }
        lay.orientation = LinearLayout.VERTICAL
        val bg = GradientDrawable()
        bg.setColor(Ui.CARD)
        if (::prefs.isInitialized) bg.alpha = (prefs.overlayOpacity.coerceIn(50, 100) * 255) / 100
        bg.cornerRadius = Ui.dp(this, 16).toFloat()
        bg.setStroke(Ui.dp(this, 1), Ui.STROKE)
        lay.background = bg
        lay.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12))
        return lay
    }

    /** A hairline between panel rows: order, nothing floating loose. */
    private fun sep(parent: LinearLayout) {
        val v = View(this)
        v.setBackgroundColor(Ui.STROKE)
        v.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 1))
        parent.addView(v)
    }

    private fun row(text: String, size: Float = 15f, bold: Boolean = false): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = size
        tv.setTextColor(Ui.TEXT)
        if (bold) tv.setTypeface(tv.typeface, android.graphics.Typeface.BOLD)
        tv.setPadding(Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12))
        tv.contentDescription = text
        return tv
    }

    /** The one truncation rule for every floating surface: cut, and say so. */
    private fun ellip(s: String, max: Int): String {
        val flat = s.replace('\n', ' ')
        return if (flat.length > max) flat.take(max) + "…" else flat
    }

    /** A small icon door: the glyph at 20dp inside a 40dp touch
     *  host, tinted quiet. The danger of the trash lives in its
     *  confirmation, not in a red glyph shouting from every row. */
    private fun iconButton(res: Int, desc: String, onClick: () -> Unit): View {
        val iv = android.widget.ImageView(this)
        try { iv.setImageResource(res) } catch (_: Exception) {}
        iv.setColorFilter(Ui.MUTED, android.graphics.PorterDuff.Mode.SRC_IN)
        iv.contentDescription = desc
        iv.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10))
        iv.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40))
        val pressed = GradientDrawable()
        pressed.setColor(Ui.pressedTintOf(Ui.GOLD))
        pressed.cornerRadius = Ui.dp(this, 8).toFloat()
        val states = android.graphics.drawable.StateListDrawable()
        states.addState(intArrayOf(android.R.attr.state_pressed), pressed)
        states.addState(intArrayOf(), android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        iv.background = states
        iv.setOnClickListener { onClick() }
        return iv
    }

    /** A panel row answers the finger too: a pressed tint, like the app's rows. */
    private fun pressableRow(tv: TextView) {
        val pressed = GradientDrawable()
        pressed.setColor(Ui.pressedTintOf(Ui.GOLD))
        pressed.cornerRadius = Ui.dp(this, 8).toFloat()
        val states = android.graphics.drawable.StateListDrawable()
        states.addState(intArrayOf(android.R.attr.state_pressed), pressed)
        states.addState(intArrayOf(), android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        tv.background = states
    }

    /** Panel width: the screen minus its margins, never a tuned constant. */
    private fun panelWidth(): Int {
        val screen = resources.displayMetrics.widthPixels
        return (screen - Ui.dp(this, 32)).coerceAtLeast(Ui.dp(this, 200))
    }

    /**
     * The assistant never covers the field it serves. It takes the far
     * side of the screen: the top when the field rides low, the bottom
     * when the field rides high, as in search bars (Oscar's order,
     * 2026-12-21: the panel opened over his text and hid his writing).
     */
    /** Where the preview family sits (1.9.20, Oscar's order): clear
     *  of the field entirely. At the top of the screen when the
     *  field rides low, as chat fields do, and at the centre of the
     *  screen when the field rides high, as search bars do. The
     *  anchored years (above the field, below the field, measured
     *  to the pixel) always ended with the card touching the
     *  field's territory; his words: completely on top, or mostly
     *  at the centre, where it does not interfere with the field. */
    private fun freeParams(): WindowManager.LayoutParams {
        val lp = WindowManager.LayoutParams(
            panelWidth(), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        val b = lastBounds
        val screenH = resources.displayMetrics.heightPixels
        // The field rides high only when its whole body, down to
        // its bottom edge, sits in the upper half. Its centre
        // lied in the Muse app (Oscar's photo, 2026-12-22): the
        // composer sits at the screen's foot, but the node
        // reports a tall area whose centre reads "high", so the
        // chip took the centre and landed on the conversation,
        // right at the composer's edge. A tall report's bottom
        // still tells the truth: it reaches the screen's foot.
        if (b != null && b.bottom <= screenH / 2) {
            lp.gravity = Gravity.CENTER_VERTICAL or Gravity.CENTER_HORIZONTAL
        } else {
            lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            lp.y = Ui.dp(this, 48)
        }
        return lp
    }

    private fun assistantParams(): WindowManager.LayoutParams {
        val lp = WindowManager.LayoutParams(
            panelWidth(), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, 0, PixelFormat.TRANSLUCENT
        )
        val b = lastBounds
        val screenH = resources.displayMetrics.heightPixels
        // The same bottom-edge rule as freeParams: the field is
        // high only when its bottom edge is in the upper half.
        if (b != null && b.bottom <= screenH / 2) {
            lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            lp.y = Ui.dp(this, 88)
        } else {
            lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            lp.y = Ui.dp(this, 48)
        }
        return lp
    }

    /** A window that could not be shown is a fact Survival must confess. */
    private fun addOverlay(view: View, lp: WindowManager.LayoutParams): Boolean {
        return try {
            wm?.addView(view, lp)
            true
        } catch (_: Exception) {
            if (::prefs.isInitialized) prefs.noteOverlayFailure()
            false
        }
    }

    private var previewForId: Long = -1

    // The standing preview's birth span (1.9.18): the package, the
    // typed word and where in the field text it was born. The card
    // is pinned to this span, not to the cursor: chat fields emit
    // many readings per keystroke (composing settlements, selection
    // echoes, re-renders), and any single reading that disagreed
    // about the cursor killed the card however long its own clock
    // said it should stand. While the word still stands at its
    // birth place, as its own word, the card stands. It dies when
    // the word itself is edited away, when a trigger expands it,
    // when it is tapped, or when a real app change takes the front.
    // No timer kills it: Oscar's order is that it stays.
    private var pvPkg: String? = null
    private var pvWord: String = ""
    private var pvStart: Int = -1

    // The span a family list was opened from (1.9.41). Opening the list
    // takes the card down and clears the card's own span with it, so a
    // pick fell on whatever word the cursor was at and replaced that.
    private var listSpan: Triple<String, String, Int>? = null

    private fun pvSpanHolds(text: String, pkg: String): Boolean =
        spanHolds(text, pkg, pvPkg, pvWord, pvStart)

    private fun spanHolds(text: String, pkg: String, sPkg: String?, word: String, start: Int): Boolean {
        if (word.isEmpty() || start < 0 || sPkg != pkg) return false
        if (text.length < start + word.length) return false
        if (!text.regionMatches(start, word, 0, word.length)) return false
        val after = start + word.length
        if (after < text.length && (text[after].isLetterOrDigit() || text[after] == '_')) return false
        return true
    }

    private fun showPreview(p: Phrase) {
        cancelGrace()
        // A preview already standing for this very phrase is not
        // rebuilt (1.9.14): rebuilding on every echo of the same
        // word churned the card and restarted its clock, and the
        // card is a door to be tapped, not a hint to be glimpsed.
        if (previewView != null && previewForId == p.id) return
        pvMark = "otra palabra tomó el sitio"
        hidePreview()
        previewForId = p.id
        val lay = card()
        val label = when (p.kind) {
            1 -> "${p.shortcut}  ·  lista · ${bookListCounts[p.id] ?: db.listItems(p.id).size}"
            2 -> "${p.shortcut}  →  acción · ${Actions.decode(p.phrase).size} pasos"
            3 -> "${p.shortcut}  →  imagen"
            else -> "${p.shortcut}  →  ${ellip(p.phrase, 60)}"
        }
        val tv = row(label, 15f, bold = true)
        tv.setTextColor(Ui.GOLD)
        val tap = View.OnClickListener {
            // The tap acts on the field as it is NOW: the word is re-read
            // from the node and must still be this shortcut, or the tap
            // belongs to a state that no longer exists and does nothing.
            val node = focusedEditNode(curPkg) ?: run { notePvHide("toque: no se encontró el campo"); return@OnClickListener }
            val pkg = node.packageName?.toString() ?: run { notePvHide("toque: no se encontró el campo"); return@OnClickListener }
            val text = node.text?.toString() ?: run { notePvHide("toque: no se encontró el campo"); return@OnClickListener }
            val sel = node.textSelectionStart.coerceIn(0, text.length)
            val (word, start) = wordBefore(text, sel)
            // The tap has two doors (1.9.18): the word at the cursor,
            // as always, or the card's own birth span. The card is
            // pinned to its span and can stand while the cursor is
            // elsewhere in the field; a tap that only believed the
            // cursor would find its word moved and do nothing, and
            // the standing card would be a picture, not a door.
            val atCursor = word.isNotEmpty() && word.equals(p.shortcut, ignoreCase = true)
            val atSpan = !atCursor && pvSpanHolds(text, pkg) &&
                pvWord.equals(p.shortcut, ignoreCase = true)
            if (!atCursor && !atSpan) {
                notePvHide("toque: la palabra se había movido")
                return@OnClickListener
            }
            val tWord = if (atCursor) word else pvWord
            val tStart = if (atCursor) start else pvStart
            val tSel = if (atCursor) sel else pvStart + pvWord.length
            // A tap on a word with a family opens the family (1.9.20,
            // Oscar's order): he could see the phrases sharing a
            // command in the other app, and here the tap accepted
            // the one shown and inserted it while he was trying to
            // look at the rest. When other phrases share what he
            // typed, the tap shows them all, this one first; picking
            // from the list is the insert. A lone phrase inserts at
            // once, as before. A list (kind 1) keeps its own chooser.
            if (p.kind != 1) {
                val family = suggestions(tWord, prefs.suggestionMax).filter { it.id != p.id }
                if (family.isNotEmpty()) {
                    listSpan = if (atSpan) Triple(pkg, pvWord, pvStart) else null
                    showSuggestionList(listOf(p) + family, tWord)
                    return@OnClickListener
                }
            }
            when (p.kind) {
                1 -> showChooser(p, node, tStart, tSel, pkg)
                2 -> runAction(node, p, tStart, tSel, tStart + tWord.length, pkg)
                3 -> expandImage(node, p, tStart, tSel, pkg)
                else -> expand(node, p, tWord, tStart, tSel, null, pkg, text)
            }
        }
        // The whole card is the door, not just its text line
        // (1.9.17): a tap on the card's padding or its caption met
        // a layout with no listener and died in silence, leaving
        // not even a record. Oscar has been saying since the first
        // day that he cannot tap this box.
        tv.setOnClickListener(tap)
        lay.setOnClickListener(tap)
        // Holding the card opens this record in its editor (1.9.21):
        // edit anything you see, without hunting for it in the app.
        tv.setOnLongClickListener { openEditor(p); true }
        lay.setOnLongClickListener { openEditor(p); true }
        lay.addView(tv)
        // The card names its own door (1.9.14): Oscar, watching it
        // come and go, could not tell what it was or what it did.
        // One short muted line says what the tap does for this kind.
        // With a family behind the word, the tap chooses (1.9.20).
        val hasFamily = p.kind != 1 && pendingTyped.isNotEmpty() &&
            suggestions(pendingTyped, prefs.suggestionMax).any { it.id != p.id }
        val hint = row(
            when {
                p.kind == 1 -> "Toca para elegir"
                hasFamily -> "Toca para elegir"
                p.kind == 2 -> "Toca para ejecutar"
                else -> "Toca para insertar"
            }, 11f
        )
        hint.setTextColor(Ui.MUTED)
        lay.addView(hint)
        // The card sits clear of the field entirely (1.9.20):
        // top of the screen, or the centre when the field rides
        // high. The anchored years are over.
        if (!addOverlay(lay, freeParams())) return
        previewView = lay
        prefs.probePvShowWord = p.shortcut
        prefs.probePvShowAt = System.currentTimeMillis()
        pvLog("mostrada «${p.shortcut}»")
        // Pin the card to its birth span (1.9.18): the word the
        // matcher just read, at the place it read it. There is no
        // timer anymore: the thirty-second backstop of 1.9.14 is
        // gone, by Oscar's standing order that the card stays.
        val (bw, bs) = wordBefore(curText, curSel)
        pvPkg = curPkg
        pvWord = if (bw.isNotEmpty()) bw else p.shortcut
        pvStart = bs
    }

    private var chipHideRunnable: Runnable? = null

    // The chip is a door, not a preview: it exists to be tapped, so
    // it does not live on the preview's few seconds (1.9.12). It
    // stands for a full eight seconds while its word stands, and
    // the word changing, the field changing or a tap takes it down
    // through hidePreview like everything else.
    private fun scheduleChipHide() {
        chipHideRunnable?.let { handler.removeCallbacks(it) }
        val r = Runnable { pvMark = "se acabó el tiempo de la ficha"; hidePreview() }
        chipHideRunnable = r
        handler.postDelayed(r, 8_000)
    }

    /**
     * After a successful insertion, the preview slot does not vanish: for
     * the preview window it offers the undo where the eye already is.
     * The chip is part of the preview system, so the preview switch
     * governs it too.
     */
    /** The undo record's "armed", written at the one door every
     *  arming path shares. The undo chip that used to stand here is
     *  deleted (1.9.20, Oscar's order): backspace is his undo, he
     *  can reach his keyboard easily, and a second card asking to
     *  be tapped was furniture standing over his text. The record
     *  stays; Survival still reads how each undo ended. */
    private fun noteUndoArmed() {
        if (lastUndo == null) return
        prefs.probeUndo = "armado"
        val armedRec = org.json.JSONObject(); armedRec.put("u", "armado")
        probeMerge(lastUndo!!.pkg, armedRec)
    }

    private fun undoNow() {
        val u = lastUndo ?: return
        if (System.currentTimeMillis() - u.at > 30_000) { lastUndo = null; return }
        val node = focusedEditNode(u.pkg) ?: return
        pvMark = "se tocó deshacer"
        hidePreview()
        // Proven before it writes: the field in front must be the field the
        // expansion happened in, still holding the expansion's text. Until
        // 1.6 the undo wrote the old text into whatever field happened to
        // be focused, in whatever app.
        val nodePkg = node.packageName?.toString() ?: ""
        if (nodePkg != u.pkg) return
        if (node.text?.toString() != u.afterText) { lastUndo = null; return }
        echoPkg = u.pkg; echoText = u.beforeText
        echoUntil = System.currentTimeMillis() + 1500
        if (setText(node, u.beforeText, u.beforeSel)) lastUndo = null
    }

    // The stem and count the standing suggestion chip describes. While
    // the word being typed still grows from that stem and the count
    // still holds, the chip is already true and already up: rebuilding
    // it on every keystroke made it flicker and restart its own
    // countdown, so it seemed to vanish at once. A changed count is a
    // changed fact, and the chip is rebuilt for it.
    private var chipWord: String? = null
    private var chipCount: Int = 0

    private fun showSuggestionChip(matches: List<Phrase>, word: String) {
        val standing = chipWord
        if (previewView != null && standing != null && word.startsWith(standing) &&
            matches.size == chipCount
        ) return
        pvMark = "la ficha de sugerencias tomó el sitio"
        hidePreview()
        chipWord = word
        chipCount = matches.size
        val lay = card()
        val noun = if (matches.size == 1) "atajo" else "atajos"
        val tv = row("${matches.size} $noun para «$word»", 15f, bold = true)
        tv.setTextColor(Ui.GOLD)
        val open = View.OnClickListener { listSpan = null; showSuggestionList(matches, word) }
        tv.setOnClickListener(open)
        lay.setOnClickListener(open)
        lay.addView(tv)
        if (!addOverlay(lay, freeParams())) return
        previewView = lay
        scheduleChipHide()
    }

    private fun schedulePreviewHide() {
        hidePreviewRunnable?.let { handler.removeCallbacks(it) }
        val r = Runnable { pvMark = "se acabaron los segundos de la vista previa"; hidePreview() }
        hidePreviewRunnable = r
        handler.postDelayed(r, (prefs.previewSeconds * 1000).toLong())
    }

    private var panelHideRunnable: Runnable? = null

    private fun schedulePanelHide() {
        panelHideRunnable?.let { handler.removeCallbacks(it) }
        val r = Runnable { hidePanel() }
        panelHideRunnable = r
        // A chooser left open is a stranger in the next app and a trap for
        // stale offsets; it gets a generous but finite life. (The assistant
        // is exempt: it is read and searched, and it dies on window change.)
        handler.postDelayed(r, 45_000)
    }

    private fun showPanel(
        title: String, items: List<String>,
        onLongPick: ((Int) -> Unit)? = null,
        records: List<Phrase>? = null,
        onEditRecord: ((Phrase) -> Unit)? = null,
        onDeleteRecord: ((Phrase) -> Unit)? = null,
        onPick: (Int) -> Unit
    ) {
        hidePanel(); hidePreview()
        val lay = card()
        lay.addView(row(title, 15f, bold = true).apply { setTextColor(Ui.GOLD) })
        val scroll = ScrollView(this)
        val inner = LinearLayout(this); inner.orientation = LinearLayout.VERTICAL
        items.forEachIndexed { i, item ->
            if (i > 0) sep(inner)
            val tv = row(item, 15f)
            pressableRow(tv)
            tv.setOnClickListener { hidePanel(); onPick(i) }
            if (onLongPick != null) {
                tv.setOnLongClickListener { hidePanel(); onLongPick(i); true }
            }
            val rec = records?.getOrNull(i)
            if (rec == null) {
                inner.addView(tv)
            } else {
                // A row that names a record carries the record's own
                // doors at its right (Oscar's order, 2026-12-22):
                // edit it here, or delete it from here behind a
                // confirmation, without opening the app. The row
                // itself still picks; a hold still opens the app's
                // full editor.
                val host = LinearLayout(this)
                host.orientation = LinearLayout.HORIZONTAL
                host.gravity = android.view.Gravity.CENTER_VERTICAL
                tv.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                host.addView(tv)
                host.addView(iconButton(R.drawable.ic_edit, "Editar ${rec.shortcut}") { onEditRecord?.invoke(rec) })
                host.addView(iconButton(R.drawable.ic_trash, "Eliminar ${rec.shortcut}") { onDeleteRecord?.invoke(rec) })
                inner.addView(host)
            }
        }
        scroll.addView(inner)
        scroll.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 280))
        lay.addView(scroll)
        sep(lay)
        val close = row("Cerrar", 14f)
        close.setTextColor(Ui.MUTED)
        close.gravity = android.view.Gravity.CENTER
        close.setOnClickListener { hidePanel() }
        lay.addView(close)
        if (!addOverlay(lay, freeParams())) return
        standPanel(lay)
        schedulePanelHide()
    }

    /** A panel that only has something to say: a title, one line, Close. */
    private fun showPanelMessage(title: String, message: String) {
        hidePanel(); hidePreview()
        val lay = card()
        lay.addView(row(title, 15f, bold = true).apply { setTextColor(Ui.GOLD) })
        lay.addView(row(message, 14f))
        sep(lay)
        val close = row("Cerrar", 14f)
        close.setTextColor(Ui.MUTED)
        close.gravity = android.view.Gravity.CENTER
        close.setOnClickListener { hidePanel() }
        lay.addView(close)
        if (!addOverlay(lay, freeParams())) return
        standPanel(lay)
        schedulePanelHide()
    }

    /** A long press on anything Lemma shows opens that record in
     *  the app, at its own editor (Oscar's order, 2026-12-21: "a way
     *  to edit anything I see"). The floating surface closes and the
     *  app opens on exactly the record he was looking at. */
    private fun openEditor(p: Phrase) {
        hidePanel(); hidePreview()
        val cls = when (p.kind) {
            2 -> ActionEditActivity::class.java
            3 -> ImageEditActivity::class.java
            else -> PhraseEditActivity::class.java
        }
        val i = Intent(this, cls)
        i.putExtra("id", p.id)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { startActivity(i) } catch (_: Exception) { }
    }

    /** The one-line name a record wears in the floating lists. */
    private fun suggestionLabel(p: Phrase): String = when (p.kind) {
        1 -> "${p.shortcut}  ·  lista · ${bookListCounts[p.id] ?: 0}"
        2 -> "${p.shortcut}  ·  acción · ${Actions.decode(p.phrase).size} pasos"
        3 -> "${p.shortcut}  ·  imagen"
        else -> "${p.shortcut}  →  ${ellip(p.phrase, 50)}"
    }

    /** The premium line, drawn for a panel: the accent at 45% at
     *  its centre, fading at both ends (wrap law rule 16), the
     *  same stops as Ui.premiumDivider in the app. */
    private fun premiumSep(parent: LinearLayout) {
        val v = View(this)
        val c = Ui.borderOf(Ui.GOLD)
        v.background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(0, c, c, 0)
        )
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 1))
        lp.topMargin = Ui.dp(this, 2)
        lp.bottomMargin = Ui.dp(this, 10)
        parent.addView(v, lp)
    }

    /** One record's row in the floating list: its name, its pick,
     *  its hold for the app's full editor, and its two doors. */
    private fun recordRow(p: Phrase, matches: List<Phrase>, typed: String): View {
        val tv = row(suggestionLabel(p), 15f)
        pressableRow(tv)
        tv.setOnClickListener { hidePanel(); pickFromList(p) }
        tv.setOnLongClickListener { hidePanel(); openEditor(p); true }
        val host = LinearLayout(this)
        host.orientation = LinearLayout.HORIZONTAL
        host.gravity = Gravity.CENTER_VERTICAL
        tv.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        host.addView(tv)
        host.addView(iconButton(R.drawable.ic_edit, "Editar ${p.shortcut}") { showRecordEditor(p, matches, typed) })
        host.addView(iconButton(R.drawable.ic_trash, "Eliminar ${p.shortcut}") { showDeleteConfirm(p, matches, typed) })
        return host
    }

    /** A pick from the floating list lands on the word at the
     *  cursor, or on the standing card's pinned span when the
     *  cursor names no word (1.9.20): a family opened from the
     *  span door must still be able to land its pick. */
    private fun pickFromList(p: Phrase) {
        val node = focusedEditNode(curPkg) ?: return
        val pkg = node.packageName?.toString() ?: return
        val text = node.text?.toString() ?: return
        val sel = node.textSelectionStart.coerceIn(0, text.length)
        val (word, start) = wordBefore(text, sel)
        // A list opened from the card's span lands there or nowhere:
        // the word at the cursor is another word, and not to be touched.
        val span = listSpan
        if (span != null && !spanHolds(text, pkg, span.first, span.second, span.third)) return
        val w2 = span?.second ?: word
        val s2 = span?.third ?: start
        val e2 = if (span != null) span.third + span.second.length else sel
        if (w2.isNotEmpty()) {
            if (p.kind == 1) showChooser(p, node, s2, e2, pkg)
            else if (p.kind == 2) runAction(node, p, s2, e2, s2 + w2.length, pkg)
            else if (p.kind == 3) expandImage(node, p, s2, e2, pkg)
            else expand(node, p, w2, s2, e2, null, pkg, text)
        }
    }

    /** The floating list in two territories (Oscar's order,
     *  2026-12-22, correcting the per-row tag of 1.9.35 on his
     *  photo): the command itself stands alone at the top, and
     *  the guesses live below their own header, "Suggestions",
     *  with the premium line under the header, instead of a tag
     *  sharing each suggestion's row. With no command in the
     *  list, the header heads the panel itself. */
    private fun showSuggestionList(matches: List<Phrase>, typed: String = "") {
        ensureBook()
        hidePanel(); hidePreview()
        val exact = matches.filter { typed.isNotEmpty() && it.shortcut.equals(typed, ignoreCase = true) }
        val exactIds = exact.map { it.id }.toSet()
        val sugg = matches.filter { it.id !in exactIds }
        val lay = card()
        exact.forEachIndexed { i, p ->
            if (i > 0) sep(lay)
            lay.addView(recordRow(p, matches, typed))
        }
        if (sugg.isNotEmpty()) {
            val head = row("Sugerencias", 14f, bold = true)
            head.setTextColor(Ui.GOLD)
            if (exact.isNotEmpty()) {
                val hlp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                hlp.topMargin = Ui.dp(this, 10)
                head.layoutParams = hlp
            }
            lay.addView(head)
            premiumSep(lay)
            val scroll = ScrollView(this)
            val inner = LinearLayout(this); inner.orientation = LinearLayout.VERTICAL
            sugg.forEachIndexed { i, p ->
                if (i > 0) sep(inner)
                inner.addView(recordRow(p, matches, typed))
            }
            scroll.addView(inner)
            scroll.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 280))
            lay.addView(scroll)
        }
        sep(lay)
        val close = row("Cerrar", 14f)
        close.setTextColor(Ui.MUTED)
        close.gravity = Gravity.CENTER
        close.setOnClickListener { hidePanel() }
        lay.addView(close)
        if (!addOverlay(lay, freeParams())) return
        standPanel(lay)
        schedulePanelHide()
    }

    /** The confirmation the trash door stands behind (Oscar's
     *  order, 2026-12-22: delete from the window itself, "detrás
     *  de una ventana de confirmación por supuesto"). Cancel
     *  returns to the list untouched; Delete removes the record
     *  and the list reopens without it, or closes on a word when
     *  nothing remains. */
    private fun showDeleteConfirm(p: Phrase, matches: List<Phrase>, typed: String = "") {
        hidePanel(); hidePreview()
        val lay = card()
        lay.addView(row("¿Eliminar «${p.shortcut}»?", 15f, bold = true).apply { setTextColor(Ui.GOLD) })
        lay.addView(row(suggestionLabel(p), 14f))
        sep(lay)
        val buttons = LinearLayout(this)
        buttons.orientation = LinearLayout.HORIZONTAL
        val cancel = row("Cancelar", 14f)
        cancel.setTextColor(Ui.MUTED)
        cancel.gravity = android.view.Gravity.CENTER
        pressableRow(cancel)
        cancel.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        cancel.setOnClickListener { showSuggestionList(matches, typed) }
        buttons.addView(cancel)
        val del = row("Eliminar", 14f, bold = true)
        del.setTextColor(Ui.RED_SOFT)
        del.gravity = android.view.Gravity.CENTER
        pressableRow(del)
        del.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        del.setOnClickListener {
            if (p.kind == 3) Images.delete(this, p.phrase)
            db.delete(p.id)
            ensureBook()
            val rest = matches.filter { it.id != p.id }
            if (rest.isEmpty()) showPanelMessage("Eliminado", "«${p.shortcut}» ya no está.")
            else showSuggestionList(rest, typed)
        }
        buttons.addView(del)
        lay.addView(buttons)
        if (!addOverlay(lay, freeParams())) return
        standPanel(lay)
        schedulePanelHide()
    }

    /** The record's editor, in the window itself (Oscar's order,
     *  2026-12-22): the working core, the shortcut and the text,
     *  items or steps, edited and saved without opening the app.
     *  The full editor, with category and per-phrase overrides,
     *  stays one hold away on the same row. The window takes
     *  focus, as the assistant's does, so the fields can be typed
     *  in; typing keeps the panel alive. */
    private fun showRecordEditor(p: Phrase, matches: List<Phrase>, typed: String = "") {
        hidePanel(); hidePreview()
        val lay = card()
        lay.addView(row("Editar", 15f, bold = true).apply { setTextColor(Ui.GOLD) })
        fun fieldLabel(s: String) {
            val tv = row(s, 12f)
            tv.setTextColor(Ui.MUTED)
            tv.setPadding(Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 2))
            lay.addView(tv)
        }
        fun field(text: String, single: Boolean): EditText {
            val et = EditText(this)
            et.setText(text)
            et.setTextColor(Ui.TEXT)
            et.setHintTextColor(Ui.MUTED)
            et.textSize = 15f
            val bg = GradientDrawable()
            bg.setColor(Ui.SUNKEN)
            bg.cornerRadius = Ui.dp(this, 12).toFloat()
            bg.setStroke(Ui.dp(this, 1), Ui.STROKE)
            et.background = bg
            et.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10))
            if (single) {
                et.isSingleLine = true
            } else {
                et.minLines = 3
                et.maxLines = 6
                et.gravity = android.view.Gravity.TOP
                et.inputType = android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            }
            lay.addView(et)
            return et
        }
        fieldLabel("Atajo")
        val scField = field(p.shortcut, single = true)
        var bodyField: EditText? = null
        when (p.kind) {
            3 -> {
                val note = row("La imagen misma se cambia en la app; aquí le cambias el nombre a su atajo.", 13f)
                note.setTextColor(Ui.MUTED)
                lay.addView(note)
            }
            1 -> {
                fieldLabel("Elementos, uno por línea")
                bodyField = field(db.listItems(p.id).joinToString("\n"), single = false)
            }
            2 -> {
                fieldLabel("Pasos, uno por línea")
                bodyField = field(p.phrase, single = false)
            }
            else -> {
                fieldLabel("Frase")
                bodyField = field(p.phrase, single = false)
            }
        }
        val error = row("", 13f)
        error.setTextColor(Ui.RED_SOFT)
        error.visibility = View.GONE
        lay.addView(error)
        fun fail(msg: String) {
            error.text = msg
            error.visibility = View.VISIBLE
        }
        sep(lay)
        val buttons = LinearLayout(this)
        buttons.orientation = LinearLayout.HORIZONTAL
        val cancel = row("Cancelar", 14f)
        cancel.setTextColor(Ui.MUTED)
        cancel.gravity = android.view.Gravity.CENTER
        pressableRow(cancel)
        cancel.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        cancel.setOnClickListener { showSuggestionList(matches, typed) }
        buttons.addView(cancel)
        val save = row("Guardar", 14f, bold = true)
        save.setTextColor(Ui.GOLD)
        save.gravity = android.view.Gravity.CENTER
        pressableRow(save)
        save.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        save.setOnClickListener {
            val sc = scField.text.toString().trim()
            val body = bodyField?.text?.toString() ?: p.phrase
            val clash = if (ShortcutRule.valid(sc)) db.findByShortcut(sc) else null
            when {
                !ShortcutRule.valid(sc) -> fail(ShortcutRule.MESSAGE)
                sc.length < prefs.minCommandLength ->
                    fail("Los comandos necesitan al menos ${prefs.minCommandLength} caracteres (Ajustes).")
                clash != null && clash.id != p.id -> fail("«$sc» ya existe.")
                p.kind == 0 && body.isBlank() -> fail("La frase está vacía.")
                p.kind == 2 && body.isBlank() -> fail("Los pasos están vacíos.")
                else -> {
                    val updated: Phrase = when (p.kind) {
                        1 -> {
                            val items = body.lines().map { it.trim() }.filter { it.isNotEmpty() }
                            val copy = p.copy(shortcut = sc)
                            db.saveWithItems(copy, items)
                            copy
                        }
                        3 -> {
                            val copy = p.copy(shortcut = sc)
                            db.save(copy)
                            copy
                        }
                        else -> {
                            val copy = p.copy(shortcut = sc, phrase = body)
                            db.save(copy)
                            copy
                        }
                    }
                    ensureBook()
                    showSuggestionList(matches.map { if (it.id == p.id) updated else it }, typed)
                }
            }
        }
        buttons.addView(save)
        lay.addView(buttons)
        if (!addOverlay(lay, assistantParams())) return
        standPanel(lay)
        schedulePanelHide()
        val watcher = object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) { schedulePanelHide() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        }
        scField.addTextChangedListener(watcher)
        bodyField?.addTextChangedListener(watcher)
        scField.requestFocus()
        try { scField.setSelection(scField.text.length) } catch (_: Exception) {}
    }

    private fun showChooser(
        p: Phrase, node: AccessibilityNodeInfo, start: Int, end: Int, pkg: String,
        trigger: Char? = null
    ) {
        val items = db.listItems(p.id)
        if (items.isEmpty()) {
            // A list with no items used to answer its shortcut with total
            // silence: the trigger typed, nothing happened, nothing said.
            showPanelMessage(p.shortcut, "Esta lista está vacía. Añade sus elementos en la app de Lemma.")
            return
        }
        val capturedStart = start
        // A typed trigger is consumed and re-appended to the chosen item
        // below; without this the field would keep its own copy as well.
        val capturedEnd = if (trigger != null) end + 1 else end
        // What stands in that range now is what must still stand there at
        // the pick. Until 1.9.41 the test looked for the list's own
        // shortcut, so a list picked from the suggestions, where the word
        // typed is only near it, never inserted anything.
        val fieldNow = node.text?.toString() ?: curText
        val captured = if (capturedStart in 0..capturedEnd && capturedEnd <= fieldNow.length)
            fieldNow.substring(capturedStart, capturedEnd) else ""
        val typedWord = if (trigger != null) captured.dropLast(1) else captured
        val shownItems = items.map { it.replace('\n', ' ') }
        showPanel(p.shortcut, shownItems, onLongPick = { openEditor(p) }) { i ->
            val n = focusedEditNode(curPkg) ?: return@showPanel
            var body = items[i]
            if (eff(p.oSmartCase, prefs.smartCase)) body = Variables.smartCase(typedWord, body)
            val (withVars, cursorInBody) = Variables.apply(body, this)
            var insertion = withVars
            var cursorOffset = if (cursorInBody >= 0) cursorInBody else insertion.length
            // A list reached by a trigger keeps that trigger, exactly like a
            // plain phrase: punctuation is appended, a space follows the
            // append-space rule. In 1.0 the punctuation was silently lost.
            if (trigger != null && trigger in PUNCT) {
                insertion += trigger
                if (cursorInBody < 0) cursorOffset += 1
            }
            if (trigger == ' ' && eff(p.oAppendSpace, prefs.appendSpace)) {
                insertion += " "
                if (cursorInBody < 0) cursorOffset += 1
            }
            if (trigger == null && eff(p.oAppendSpace, prefs.appendSpace)) {
                insertion += " "
                if (cursorInBody < 0) cursorOffset += 1
            }
            val before = n.text?.toString() ?: return@showPanel
            val s = capturedStart.coerceIn(0, before.length)
            val e = capturedEnd.coerceIn(s, before.length)
            // The captured range must still hold the shortcut that opened
            // this chooser; if the field moved on while the panel was up,
            // the pick belongs to a state that no longer exists.
            if (captured.isEmpty() || before.substring(s, e) != captured) return@showPanel
            val newText = before.substring(0, s) + insertion + before.substring(e)
            val newSel = s + cursorOffset
            lastUndo = if (eff(p.oUndo, prefs.undoOnBackspace))
                UndoState(pkg, before, newText, e, System.currentTimeMillis(), afterSel = newSel)
            else null
            val ok = tryReplace(n, pkg, newText, newSel, s, e, insertion)
            if (ok) { noteSuccess(pkg, p.id); noteUndoArmed() } else prefs.noteFailure(pkg)
        }
    }

    /** The Text Input Assistant: every phrase, searchable, tap to insert. */
    fun showAssistant() {
        hidePanel(); hidePreview()
        // Remember the field this assistant is for, before the panel exists.
        assistantInLemma = EngineState.uiForeground
        val targetNode = if (assistantInLemma) null else focusedEditNode(curPkg)
        assistantTarget = if (targetNode != null) {
            val t = targetNode.text?.toString() ?: curText
            var s = targetNode.textSelectionStart
            var e = targetNode.textSelectionEnd
            if (s < 0) { s = t.length; e = t.length }
            if (e < s) e = s
            // The field's own package, not the last one typed in.
            val owner = targetNode.packageName?.toString() ?: curPkg
            TargetSnapshot(owner, t, s, e, System.currentTimeMillis())
        } else null
        // The clipboard is saved only when the user asks (the row below).
        // Until 1.6 every opening silently archived whatever was on the
        // clipboard, passwords and one-time codes included, into copies
        // that could never be deleted.
        val lay = card()
        lay.addView(row("Asistente de Lemma", 16f, bold = true).apply { setTextColor(Ui.GOLD) })
        val search = EditText(this)
        search.hint = "Buscar frases"
        search.setTextColor(Ui.TEXT)
        search.setHintTextColor(Ui.MUTED)
        search.textSize = 15f
        val searchBg = GradientDrawable()
        searchBg.setColor(Ui.SUNKEN)
        searchBg.cornerRadius = Ui.dp(this, 12).toFloat()
        searchBg.setStroke(Ui.dp(this, 1), Ui.STROKE)
        search.background = searchBg
        search.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10))
        // The same magnifier the app's search fields wear.
        val mag = getDrawable(R.drawable.ic_search)
        if (mag != null) {
            mag.setTint(Ui.MUTED)
            val ms = Ui.dp(this, 20)
            mag.setBounds(0, 0, ms, ms)
            search.setCompoundDrawables(mag, null, null, null)
            search.compoundDrawablePadding = Ui.dp(this, 10)
        }
        lay.addView(search)
        val scroll = ScrollView(this)
        val inner = LinearLayout(this); inner.orientation = LinearLayout.VERTICAL
        scroll.addView(inner)
        scroll.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 320))
        lay.addView(scroll)
        fun fill(list: List<Phrase>, query: String = "") {
            inner.removeAllViews()
            var firstRow = true
            fun addRow(v: View) {
                if (!firstRow) sep(inner)
                firstRow = false
                inner.addView(v)
            }
            if (query.isEmpty()) {
                val clip = Variables.clipboardText(this)
                if (clip.isNotBlank()) {
                    val tv = row("Portapapeles  →  ${ellip(clip, 50)}", 15f)
                    tv.setTextColor(Ui.GOLD)
                    tv.setOnClickListener {
                        hidePanel()
                        handler.postDelayed({ insertIntoField(clip) }, 40)
                    }
                    addRow(tv)
                    val saveTv = row("Guardar el portapapeles actual como copia", 14f)
                    saveTv.setOnClickListener {
                        val now = Variables.clipboardText(this)
                        if (now.isNotBlank()) { prefs.addClip(now); fill(db.allPhrases()) }
                    }
                    addRow(saveTv)
                }
                for (saved in prefs.clipHistory()) {
                    if (saved == clip) continue
                    val tv = row("Copia guardada  →  ${ellip(saved, 50)}", 15f)
                    tv.setOnClickListener {
                        hidePanel()
                        handler.postDelayed({ insertIntoField(saved) }, 40)
                    }
                    // A saved copy can be removed: hold the row.
                    tv.setOnLongClickListener {
                        prefs.removeClip(saved)
                        fill(db.allPhrases())
                        true
                    }
                    tv.contentDescription = "Copia guardada. Mantén para quitarla."
                    addRow(tv)
                }
            }
            // The panel is built a page at a time, like Home: with a book
            // of 556, building every row froze the panel the same way it
            // froze the Home list. Typing narrows the list; 60 rows are
            // always a finger away.
            for (p in list.take(60)) {
                val pin = if (p.pinned == 1) "★  " else ""
                if (p.kind == 3) {
                    // An image row carries its picture: a thumbnail at the
                    // left, the shortcut beside it.
                    val host = LinearLayout(this)
                    host.orientation = LinearLayout.HORIZONTAL
                    host.gravity = android.view.Gravity.CENTER_VERTICAL
                    val iv = android.widget.ImageView(this)
                    try {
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
                    host.addView(iv, ilp)
                    val tv = row("$pin${p.shortcut}  ·  imagen", 15f)
                    tv.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12))
                    host.addView(tv)
                    host.setOnClickListener {
                        hidePanel()
                        handler.postDelayed({ pasteImageOnTarget(p) }, 40)
                    }
                    host.setOnLongClickListener { openEditor(p); true }
                    addRow(host)
                    continue
                }
                val label = when (p.kind) {
                    1 -> "$pin${p.shortcut}  ·  lista · ${bookListCounts[p.id] ?: db.listItems(p.id).size}"
                    2 -> "$pin${p.shortcut}  ·  acción · ${Actions.decode(p.phrase).size} pasos"
                    else -> "$pin${p.shortcut}  →  ${ellip(p.phrase, 50)}"
                }
                val tv = row(label, 15f)
                pressableRow(tv)
                tv.setOnLongClickListener { openEditor(p); true }
                tv.setOnClickListener {
                    hidePanel()
                    if (p.kind == 2) {
                        handler.postDelayed({ runActionOnTarget(p) }, 40)
                    } else if (p.kind == 1) {
                        val items = db.listItems(p.id)
                        if (items.isEmpty()) {
                            showPanelMessage(p.shortcut, "Esta lista está vacía. Añade sus elementos en la app de Lemma.")
                        } else {
                            val shown = items.map { ellip(it, 60) }
                            showPanel(p.shortcut, shown, onLongPick = { openEditor(p) }) { i ->
                                handler.postDelayed({ insertIntoField(items[i], p.id) }, 40)
                            }
                        }
                    } else {
                        handler.postDelayed({ insertIntoField(p.phrase, p.id) }, 40)
                    }
                }
                addRow(tv)
            }
            if (list.size > 60) {
                addRow(row("${list.size - 60} más. Sigue escribiendo para acotar.", 14f))
            }
            if (list.isEmpty()) {
                // Two different facts, two different sentences: an empty
                // library is not a failed search.
                addRow(row(
                    if (query.isEmpty()) "Aún no hay frases. Créalas en la app de Lemma."
                    else "Nada coincide con «$query».",
                    14f
                ))
            }
        }
        ensureBook()
        fill(bookAll)
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) {
                val q = s?.toString()?.trim() ?: ""
                fill(if (q.isEmpty()) db.allPhrases() else db.search(q), q)
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        // Open already filtered when the field holds a half-typed shortcut:
        // one tap from summon to inserted phrase is the target.
        val target = assistantTarget
        if (target != null) {
            val (partial, _) = wordBefore(target.text, target.sel)
            // Only when it finds something: an ordinary word before the
            // cursor opened the assistant on "nothing matches".
            if (partial.isNotEmpty() && findShortcut(partial) == null && db.search(partial).isNotEmpty()) {
                search.setText(partial)
                search.setSelection(partial.length)
            }
        }
        sep(lay)
        val close = row("Cerrar", 14f)
        close.setTextColor(Ui.MUTED)
        close.gravity = android.view.Gravity.CENTER
        close.setOnClickListener { hidePanel() }
        lay.addView(close)
        // Android only lets the focused window read the clipboard, and
        // the rows above were built before this one had the focus, so
        // the clipboard row was missing. Filled once more on arrival.
        var focusSeen = false
        lay.viewTreeObserver.addOnWindowFocusChangeListener { has ->
            if (has && !focusSeen) {
                focusSeen = true
                if (search.text.isNullOrBlank()) { ensureBook(); fill(bookAll) }
            }
        }
        if (!addOverlay(lay, assistantParams())) return
        standPanel(lay)
    }

    // The cause the next hide of a standing preview will confess
    // (1.9.16). Paths that take a standing card down name themselves
    // here first; a hide with no mark reads "unmarked", which is
    // itself a finding.
    private var pvMark: String? = null

    private fun notePvHide(cause: String) {
        prefs.probePvHide = cause
        prefs.probePvHideAt = System.currentTimeMillis()
        pvLog(cause)
    }

    private fun pvLog(entry: String) {
        val arr = try {
            org.json.JSONArray(prefs.probePvLog.ifEmpty { "[]" })
        } catch (_: Exception) { org.json.JSONArray() }
        val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
            .format(java.util.Date())
        arr.put("$time $entry")
        while (arr.length() > 10) arr.remove(0)
        prefs.probePvLog = arr.toString()
    }

    // A word-driven hide is not believed at first sight (1.9.17):
    // a field negotiating its composing text with the keyboard can
    // report the word gone and back within a breath, and an instant
    // hide on the first reading made the card flicker, which Oscar
    // named instability. The hide waits 600 milliseconds; any new
    // card, and any real hide, cancels it.
    private var pvGraceRunnable: Runnable? = null

    private fun graceHide(cause: String) {
        pvGraceRunnable?.let { handler.removeCallbacks(it) }
        val r = Runnable { pvMark = cause; hidePreview() }
        pvGraceRunnable = r
        handler.postDelayed(r, 600)
    }

    private fun cancelGrace() {
        pvGraceRunnable?.let { handler.removeCallbacks(it) }
        pvGraceRunnable = null
    }

    private fun hidePreview() {
        val wasStanding = previewView != null
        cancelGrace()
        hidePreviewRunnable?.let { handler.removeCallbacks(it) }
        hidePreviewRunnable = null
        chipHideRunnable?.let { handler.removeCallbacks(it) }
        chipHideRunnable = null
        previewView?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        previewView = null
        previewForId = -1
        pvPkg = null; pvWord = ""; pvStart = -1
        chipWord = null
        chipCount = 0
        if (wasStanding) notePvHide(pvMark ?: "sin marca")
        pvMark = null
    }

    private fun hidePanel() {
        panelHideRunnable?.let { handler.removeCallbacks(it) }
        panelHideRunnable = null
        panelView?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        panelView = null
    }
}
