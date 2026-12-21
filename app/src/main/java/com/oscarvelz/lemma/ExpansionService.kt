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
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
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

    private data class UndoState(
        val pkg: String, val beforeText: String, val afterText: String,
        val beforeSel: Int, val at: Long
    )

    // Where the assistant was opened from, so its insertion can find the
    // field again even when opening the panel moved the input focus.
    private data class TargetSnapshot(
        val pkg: String, val text: String, val sel: Int, val selEnd: Int, val at: Long
    )
    private var assistantTarget: TargetSnapshot? = null

    private val assistantReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            if (intent.action == ACTION_SHOW_ASSISTANT) showAssistant()
        }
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
        prefs.serviceAlive = true
        prefs.serviceConnectedAt = System.currentTimeMillis()
        // This dynamic receiver is the ONLY door for the assistant broadcast.
        // A manifest receiver relaying the same action re-sent it forever:
        // the panel rebuilt itself dozens of times a second, flickering,
        // and no tap ever landed (found live on the 1.5.0 phone test).
        val f = IntentFilter(ACTION_SHOW_ASSISTANT)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(assistantReceiver, f, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION") registerReceiver(assistantReceiver, f)
        }
        CompanionService.start(this)
        Persistence.armWatchdog(this)
    }

    override fun onDestroy() {
        try { unregisterReceiver(assistantReceiver) } catch (_: Exception) {}
        if (::prefs.isInitialized) prefs.serviceAlive = false
        hidePreview(); hidePanel()
        Persistence.scheduleRestart(this)
        super.onDestroy()
    }

    override fun onInterrupt() {}

    // ---------------------------------------------------------------- events

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == applicationContext.packageName) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED,
            AccessibilityEvent.TYPE_VIEW_CLICKED,
            AccessibilityEvent.TYPE_VIEW_FOCUSED,
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> Unit
            else -> return
        }
        if (!prefs.appAllowed(pkg)) { hidePreview(); return }
        val node = focusedEditNode() ?: run { hidePreview(); return }
        // Password fields are out of bounds unless the user opts in: there
        // is nothing to gain by expanding text where a password is typed.
        if (node.isPassword && !prefs.workInPasswords) { hidePreview(); pending = null; return }
        val bounds = Rect()
        try { node.getBoundsInScreen(bounds) } catch (_: Exception) {}
        if (bounds.width() > 0) lastBounds = bounds
        val text = node.text?.toString() ?: ""
        val sel = node.textSelectionStart
        curPkg = pkg; curText = text; curSel = sel

        if (event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {
            if (tryUndo(node, text)) return
            handleTextChange(node, text, sel, pkg)
        }
    }

    private fun focusedEditNode(): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        val focused = try { root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) } catch (_: Exception) { null }
        if (focused != null && focused.isEditable) return focused
        return findEditable(root)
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
        // Was a trigger just typed after a word?
        if (sel >= 2 && text[sel - 1] in TRIGGERS) {
            val trigger = text[sel - 1]
            val (word, start) = wordBefore(text, sel - 1)
            if (word.isNotEmpty()) {
                val p = db.findByShortcut(word)
                if (p != null && eff(p.oTrigger, prefs.expandOnTrigger)) {
                    if (p.kind == 1) { showChooser(p, node, start, sel - 1, pkg, trigger); return }
                    if (p.kind == 2) { runAction(node, p, start, sel, start + word.length + 1, pkg); return }
                    expand(node, p, typed = word, start = start, end = sel, trigger = trigger, pkg = pkg)
                    return
                }
                // Expansion inside a longer word, when allowed.
                if (prefs.withinWords) {
                    for (len in word.length - 1 downTo 2) {
                        val suffix = word.substring(word.length - len)
                        val sp = db.findByShortcut(suffix) ?: continue
                        if (sp.kind != 0) continue
                        if (!eff(sp.oWithinWords, prefs.withinWords)) continue
                        if (!eff(sp.oTrigger, prefs.expandOnTrigger)) continue
                        expand(node, sp, typed = suffix, start = sel - 1 - len, end = sel, trigger = trigger, pkg = pkg)
                        return
                    }
                }
            }
        }
        // No trigger: instant expansion, or a preview waiting for a tap.
        val (word, start) = wordBefore(text, sel)
        if (word.isEmpty()) { hidePreview(); pending = null; return }
        val p = db.findByShortcut(word)
        if (p != null) {
            if (p.kind == 0 && eff(p.oInstant, prefs.instantDefault)) {
                expand(node, p, typed = word, start = start, end = sel, trigger = null, pkg = pkg)
                return
            }
            if (prefs.previewEnabled) {
                pending = p; pendingTyped = word
                showPreview(p)
            }
            return
        }
        pending = null
        if (prefs.suggestionsEnabled && word.length >= 2) {
            val s = db.suggestionsFor(word, prefs.suggestionMax)
            if (s.isNotEmpty()) { showSuggestionChip(s, word); return }
        }
        hidePreview()
    }

    // -------------------------------------------------------------- expansion

    private fun expand(
        node: AccessibilityNodeInfo, p: Phrase, typed: String,
        start: Int, end: Int, trigger: Char?, pkg: String
    ) {
        hidePreview(); hidePanel()
        var body = p.phrase
        if (eff(p.oSmartCase, prefs.smartCase)) body = Variables.smartCase(typed, body)
        val (withVars, cursorInBody) = Variables.apply(body, this)
        var insertion = withVars
        var cursorOffset = if (cursorInBody >= 0) cursorInBody else insertion.length
        if (trigger != null && trigger in PUNCT) {
            insertion += trigger; cursorOffset += 1
        }
        if (trigger == ' ' && eff(p.oAppendSpace, prefs.appendSpace)) {
            insertion += " "
            if (cursorInBody < 0) cursorOffset += 1
        }
        val before = curText
        val newText = before.substring(0, start) + insertion + before.substring(end.coerceAtMost(before.length))
        val newSel = start + cursorOffset
        lastUndo = if (eff(p.oUndo, prefs.undoOnBackspace))
            UndoState(pkg, before, newText, start + typed.length + if (trigger != null) 1 else 0, System.currentTimeMillis())
        else null

        if (tryReplace(node, pkg, newText, newSel, start, end, insertion)) {
            noteSuccess(pkg, p.id); showUndoChip(); return
        }
        prefs.noteFailure(pkg)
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
        return node.text?.toString() == newText
    }

    /**
     * Run an action's steps over a field state and write the result back
     * once. Clipboard and share steps act as the sequence reaches them.
     */
    private fun executeSteps(node: AccessibilityNodeInfo, p: Phrase, fieldText: String, init: AState): Boolean {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val fx = object : Actions.Effects {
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
        if (setTextRange(node, st.text, st.selStart, st.selEnd)) return true
        // Degraded road: paste the resulting text over the whole field.
        return pasteReplace(node, 0, fieldText.length, st.text, st.selEnd)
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
        val ok = executeSteps(node, p, fieldText, AState(base, cs, cs))
        if (ok) {
            val after = node.text?.toString() ?: base
            lastUndo = if (eff(p.oUndo, prefs.undoOnBackspace))
                UndoState(pkg, fieldText, after, undoBeforeSel, System.currentTimeMillis())
            else null
            noteSuccess(pkg, p.id)
            showUndoChip()
        } else prefs.noteFailure(pkg)
    }

    /** An action tapped in the assistant: run it on the field it came from. */
    private fun runActionOnTarget(p: Phrase) {
        var node = focusedEditNode()
        val target = assistantTarget
        if (node != null && target != null && System.currentTimeMillis() - target.at < 120_000) {
            val focusedText = node.text?.toString() ?: ""
            if (focusedText != target.text) {
                val root = rootInActiveWindow
                val recovered = if (root != null) findEditableByText(root, target.text) else null
                if (recovered != null) node = recovered
            }
        }
        if (node == null) { if (curPkg.isNotEmpty()) prefs.noteFailure(curPkg); return }
        val cur = node.text?.toString() ?: ""
        var sel = node.textSelectionStart
        var selEnd = node.textSelectionEnd
        if (target != null && cur == target.text && System.currentTimeMillis() - target.at < 120_000) {
            sel = target.sel; selEnd = target.selEnd
        }
        if (sel < 0) { sel = cur.length; selEnd = cur.length }
        sel = sel.coerceIn(0, cur.length)
        selEnd = selEnd.coerceIn(sel, cur.length)
        val ok = executeSteps(node, p, cur, AState(cur, sel, selEnd))
        if (ok) {
            val after = node.text?.toString() ?: cur
            lastUndo = if (eff(p.oUndo, prefs.undoOnBackspace))
                UndoState(curPkg, cur, after, sel, System.currentTimeMillis())
            else null
            noteSuccess(curPkg, p.id)
            showUndoChip()
        } else if (curPkg.isNotEmpty()) prefs.noteFailure(curPkg)
    }

    private fun setText(node: AccessibilityNodeInfo, newText: String, newSel: Int): Boolean {
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
        val ok = try { node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) } catch (_: Exception) { false }
        if (!ok) return false
        setSelection(node, newSel)
        node.refresh()
        val after = node.text?.toString()
        return after == newText
    }

    private fun setSelection(node: AccessibilityNodeInfo, pos: Int) {
        val args = Bundle()
        args.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, pos)
        args.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, pos)
        try { node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args) } catch (_: Exception) {}
    }

    private fun pasteReplace(
        node: AccessibilityNodeInfo, start: Int, end: Int, insertion: String, newSel: Int
    ): Boolean {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val saved = try { cm.primaryClip } catch (_: Exception) { null }
        cm.setPrimaryClip(ClipData.newPlainText("lemma", insertion))
        val selArgs = Bundle()
        selArgs.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start)
        selArgs.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end)
        val selected = try { node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs) } catch (_: Exception) { false }
        val pasted = selected && try { node.performAction(AccessibilityNodeInfo.ACTION_PASTE) } catch (_: Exception) { false }
        handler.postDelayed({
            try {
                if (saved != null) cm.setPrimaryClip(saved) else cm.setPrimaryClip(ClipData.newPlainText("", ""))
            } catch (_: Exception) {}
        }, 700)
        if (pasted) {
            node.refresh()
            val after = node.text?.toString() ?: ""
            if (after.contains(insertion.trim())) { setSelection(node, newSel); return true }
        }
        return pasted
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
            if (pasteReplace(node, selStart, selEnd, insertion, newSel)) return true
            if (setText(node, newText, newSel)) { prefs.setRoad(pkg, 1); return true }
            return false
        }
        if (setText(node, newText, newSel)) { prefs.setRoad(pkg, 1); return true }
        if (pasteReplace(node, selStart, selEnd, insertion, newSel)) { prefs.setRoad(pkg, 2); return true }
        return false
    }

    private fun tryUndo(node: AccessibilityNodeInfo, text: String): Boolean {
        val u = lastUndo ?: return false
        if (System.currentTimeMillis() - u.at > 10_000) { lastUndo = null; return false }
        // One backspace right after the expansion: the text lost exactly one char at the end of the phrase.
        if (text == u.afterText.dropLast(1) || (u.afterText.isNotEmpty() && text == u.afterText.substring(0, u.afterText.length - 1))) {
            lastUndo = null
            setText(node, u.beforeText, u.beforeSel)
            return true
        }
        if (text != u.afterText) lastUndo = null
        return false
    }

    private fun noteSuccess(pkg: String, phraseId: Long? = null) {
        prefs.lastExpansionAt = System.currentTimeMillis()
        prefs.lastExpansionApp = pkg
        prefs.expansionsTotal = prefs.expansionsTotal + 1
        if (phraseId != null) db.markUsed(phraseId)
    }

    private fun findEditableByText(node: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        if (node.isEditable && node.text?.toString() == text) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findEditableByText(child, text)?.let { return it }
        }
        return null
    }

    /** Insert arbitrary text into the currently focused field (assistant / chooser). */
    private fun insertIntoField(text: String, phraseId: Long? = null) {
        var node = focusedEditNode()
        val target = assistantTarget
        if (node != null && target != null && System.currentTimeMillis() - target.at < 120_000) {
            val focusedText = node.text?.toString() ?: ""
            if (focusedText != target.text) {
                // The panel moved the focus; recover the field it came from by
                // the exact text it held when the assistant opened.
                val root = rootInActiveWindow
                val recovered = if (root != null) findEditableByText(root, target.text) else null
                if (recovered != null) node = recovered
            }
        }
        if (node == null) { if (curPkg.isNotEmpty()) prefs.noteFailure(curPkg); return }
        val cur = node.text?.toString() ?: ""
        var sel = node.textSelectionStart
        var selEnd = node.textSelectionEnd
        if (target != null && cur == target.text && (sel < 0 || System.currentTimeMillis() - target.at < 120_000)) {
            sel = target.sel; selEnd = target.selEnd
        }
        if (sel < 0) { sel = cur.length; selEnd = cur.length }
        sel = sel.coerceIn(0, cur.length)
        selEnd = selEnd.coerceIn(sel, cur.length)
        val (body, cursorInBody) = Variables.apply(text, this)
        val newText = cur.substring(0, sel) + body + cur.substring(selEnd)
        val newSel = sel + if (cursorInBody >= 0) cursorInBody else body.length
        val ok = tryReplace(node, curPkg, newText, newSel, sel, selEnd, body)
        if (ok) noteSuccess(curPkg, phraseId)
        else if (curPkg.isNotEmpty()) prefs.noteFailure(curPkg)
    }

    // ---------------------------------------------------------------- overlays

    private fun card(): LinearLayout {
        // Every overlay is built here, so every overlay wears the theme the
        // user chose, read fresh at the moment the surface is born.
        if (::prefs.isInitialized) Ui.applyTheme(Themes.byId(prefs.themeId))
        val lay = LinearLayout(this)
        lay.orientation = LinearLayout.VERTICAL
        val bg = GradientDrawable()
        bg.setColor(Ui.CARD)
        if (::prefs.isInitialized) bg.alpha = (prefs.overlayOpacity.coerceIn(50, 100) * 255) / 100
        bg.cornerRadius = 36f
        bg.setStroke(2, Ui.STROKE)
        lay.background = bg
        lay.setPadding(28, 20, 28, 20)
        return lay
    }

    /** A hairline between panel rows: order, nothing floating loose. */
    private fun sep(parent: LinearLayout) {
        val v = View(this)
        v.setBackgroundColor(Ui.STROKE)
        v.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 2)
        parent.addView(v)
    }

    private fun row(text: String, size: Float = 16f, bold: Boolean = false): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = size
        tv.setTextColor(Ui.TEXT)
        if (bold) tv.setTypeface(tv.typeface, android.graphics.Typeface.BOLD)
        tv.setPadding(10, 14, 10, 14)
        return tv
    }

    private fun overlayParams(width: Int, focusable: Boolean, anchorToField: Boolean = false): WindowManager.LayoutParams {
        val type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        val flags = if (focusable) 0 else
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        val lp = WindowManager.LayoutParams(width, WindowManager.LayoutParams.WRAP_CONTENT, type, flags, PixelFormat.TRANSLUCENT)
        val position = if (::prefs.isInitialized) prefs.overlayPosition else 0
        val b = lastBounds
        if (anchorToField && position == 0 && b != null) {
            // Next to the field being typed in: below it when there is room,
            // above it when the keyboard is in the way.
            val screenH = resources.displayMetrics.heightPixels
            lp.gravity = Gravity.TOP or Gravity.START
            lp.x = b.left.coerceAtLeast(0)
            lp.y = if (b.bottom + 240 < screenH) b.bottom + 16 else (b.top - 220).coerceAtLeast(0)
            return lp
        }
        when (position) {
            1 -> { lp.gravity = Gravity.CENTER; lp.y = 0 }
            2 -> { lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; lp.y = 140 }
            else -> { lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; lp.y = 260 }
        }
        return lp
    }

    private fun showPreview(p: Phrase) {
        hidePreview()
        val lay = card()
        val flat = p.phrase.replace('\n', ' ')
        val shown = if (flat.length > 60) flat.take(60) + "…" else flat
        val label = when (p.kind) {
            1 -> "${p.shortcut}  ·  list…"
            2 -> "${p.shortcut}  →  action · ${Actions.decode(p.phrase).size} steps"
            else -> "${p.shortcut}  →  $shown"
        }
        val tv = row(label, 15f, bold = true)
        tv.setTextColor(Ui.GOLD)
        tv.setOnClickListener {
            val node = focusedEditNode() ?: return@setOnClickListener
            val (word, start) = wordBefore(curText, curSel)
            if (word.isNotEmpty()) {
                if (p.kind == 1) showChooser(p, node, start, curSel, curPkg)
                else if (p.kind == 2) runAction(node, p, start, curSel, start + word.length, curPkg)
                else expand(node, p, word, start, curSel, null, curPkg)
            }
        }
        lay.addView(tv)
        try { wm?.addView(lay, overlayParams(WindowManager.LayoutParams.WRAP_CONTENT, false, anchorToField = true)) } catch (_: Exception) { return }
        previewView = lay
        schedulePreviewHide()
    }

    /**
     * After a successful insertion, the preview slot does not vanish: for
     * the preview window it offers the undo where the eye already is.
     */
    private fun showUndoChip() {
        if (lastUndo == null) return
        hidePreview()
        val lay = card()
        val tv = row("Inserted  ·  tap to undo", 15f, bold = true)
        tv.setTextColor(Ui.GOLD)
        tv.setOnClickListener { undoNow() }
        lay.addView(tv)
        try { wm?.addView(lay, overlayParams(WindowManager.LayoutParams.WRAP_CONTENT, false, anchorToField = true)) } catch (_: Exception) { return }
        previewView = lay
        schedulePreviewHide()
    }

    private fun undoNow() {
        val u = lastUndo ?: return
        if (System.currentTimeMillis() - u.at > 30_000) return
        val node = focusedEditNode() ?: return
        hidePreview()
        if (setText(node, u.beforeText, u.beforeSel)) lastUndo = null
    }

    private fun showSuggestionChip(matches: List<Phrase>, word: String) {
        hidePreview()
        val lay = card()
        val tv = row("⌕  ${matches.size} shortcuts for “$word”", 15f, bold = true)
        tv.setTextColor(Ui.GOLD)
        tv.setOnClickListener { showSuggestionList(matches) }
        lay.addView(tv)
        try { wm?.addView(lay, overlayParams(WindowManager.LayoutParams.WRAP_CONTENT, false, anchorToField = true)) } catch (_: Exception) { return }
        previewView = lay
        schedulePreviewHide()
    }

    private fun schedulePreviewHide() {
        hidePreviewRunnable?.let { handler.removeCallbacks(it) }
        val r = Runnable { hidePreview() }
        hidePreviewRunnable = r
        handler.postDelayed(r, (prefs.previewSeconds * 1000).toLong())
    }

    private fun showPanel(title: String, items: List<String>, onPick: (Int) -> Unit) {
        hidePanel(); hidePreview()
        val lay = card()
        lay.addView(row(title, 15f, bold = true).apply { setTextColor(Ui.GOLD) })
        val scroll = ScrollView(this)
        val inner = LinearLayout(this); inner.orientation = LinearLayout.VERTICAL
        items.forEachIndexed { i, item ->
            if (i > 0) sep(inner)
            val tv = row(item, 16f)
            tv.setOnClickListener { hidePanel(); onPick(i) }
            inner.addView(tv)
        }
        scroll.addView(inner)
        scroll.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 520)
        lay.addView(scroll)
        val close = row("Close", 14f)
        close.setOnClickListener { hidePanel() }
        lay.addView(close)
        try { wm?.addView(lay, overlayParams(760, false)) } catch (_: Exception) { return }
        panelView = lay
    }

    private fun showSuggestionList(matches: List<Phrase>) {
        val items = matches.map {
            when (it.kind) {
                1 -> "${it.shortcut}  ·  list"
                2 -> "${it.shortcut}  ·  action · ${Actions.decode(it.phrase).size} steps"
                else -> "${it.shortcut}  →  ${it.phrase.replace('\n', ' ').take(50)}"
            }
        }
        showPanel("Suggestions", items) { i ->
            val node = focusedEditNode() ?: return@showPanel
            val (word, start) = wordBefore(curText, curSel)
            if (word.isNotEmpty()) {
                val p = matches[i]
                if (p.kind == 1) showChooser(p, node, start, curSel, curPkg)
                else if (p.kind == 2) runAction(node, p, start, curSel, start + word.length, curPkg)
                else expand(node, p, word, start, curSel, null, curPkg)
            }
        }
    }

    private fun showChooser(
        p: Phrase, node: AccessibilityNodeInfo, start: Int, end: Int, pkg: String,
        trigger: Char? = null
    ) {
        val items = db.listItems(p.id)
        if (items.isEmpty()) return
        val capturedStart = start
        // A typed trigger is consumed and re-appended to the chosen item
        // below; without this the field would keep its own copy as well.
        val capturedEnd = if (trigger != null) end + 1 else end
        val shownItems = items.map { it.replace('\n', ' ') }
        showPanel(p.shortcut, shownItems) { i ->
            val n = focusedEditNode() ?: return@showPanel
            var body = items[i]
            if (eff(p.oSmartCase, prefs.smartCase)) body = Variables.smartCase(p.shortcut, body)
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
            val before = n.text?.toString() ?: curText
            val s = capturedStart.coerceIn(0, before.length)
            val e = capturedEnd.coerceIn(s, before.length)
            val newText = before.substring(0, s) + insertion + before.substring(e)
            val newSel = s + cursorOffset
            lastUndo = if (eff(p.oUndo, prefs.undoOnBackspace))
                UndoState(pkg, before, newText, s + p.shortcut.length + if (trigger != null) 1 else 0, System.currentTimeMillis())
            else null
            val ok = tryReplace(n, pkg, newText, newSel, s, e, insertion)
            if (ok) { noteSuccess(pkg, p.id); showUndoChip() } else prefs.noteFailure(pkg)
        }
    }

    /** The Text Input Assistant: every phrase, searchable, tap to insert. */
    fun showAssistant() {
        hidePanel(); hidePreview()
        // Remember the field this assistant is for, before the panel exists.
        val targetNode = focusedEditNode()
        assistantTarget = if (targetNode != null) {
            val t = targetNode.text?.toString() ?: curText
            var s = targetNode.textSelectionStart
            var e = targetNode.textSelectionEnd
            if (s < 0) { s = t.length; e = t.length }
            if (e < s) e = s
            TargetSnapshot(curPkg, t, s, e, System.currentTimeMillis())
        } else null
        // An honest clipboard moment: the assistant is open, so the current
        // clipboard can be read; keep a copy for later.
        val clipNow = Variables.clipboardText(this)
        if (clipNow.isNotBlank()) prefs.addClip(clipNow)
        val lay = card()
        lay.addView(row("Lemma assistant", 16f, bold = true).apply { setTextColor(Ui.GOLD) })
        val search = EditText(this)
        search.hint = "Search phrases…"
        search.setTextColor(Ui.TEXT)
        search.setHintTextColor(Ui.MUTED)
        search.textSize = 15f
        val searchBg = GradientDrawable()
        searchBg.setColor(Ui.SUNKEN)
        searchBg.cornerRadius = 24f
        searchBg.setStroke(2, Ui.STROKE)
        search.background = searchBg
        search.setPadding(24, 16, 24, 16)
        lay.addView(search)
        val scroll = ScrollView(this)
        val inner = LinearLayout(this); inner.orientation = LinearLayout.VERTICAL
        scroll.addView(inner)
        scroll.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 560)
        lay.addView(scroll)
        fun fill(list: List<Phrase>, query: String = "") {
            inner.removeAllViews()
            var firstRow = true
            fun addRow(tv: TextView) {
                if (!firstRow) sep(inner)
                firstRow = false
                inner.addView(tv)
            }
            if (query.isEmpty()) {
                val clip = Variables.clipboardText(this)
                if (clip.isNotBlank()) {
                    val tv = row("Clipboard  →  ${clip.replace('\n', ' ').take(50)}", 16f)
                    tv.setTextColor(Ui.GOLD)
                    tv.setOnClickListener {
                        hidePanel()
                        handler.postDelayed({ insertIntoField(clip) }, 40)
                    }
                    addRow(tv)
                    val saveTv = row("Save the current clipboard as a copy", 14f)
                    saveTv.setOnClickListener {
                        val now = Variables.clipboardText(this)
                        if (now.isNotBlank()) { prefs.addClip(now); fill(db.allPhrases()) }
                    }
                    addRow(saveTv)
                }
                for (saved in prefs.clipHistory()) {
                    if (saved == clip) continue
                    val tv = row("Saved copy  →  ${saved.replace('\n', ' ').take(50)}", 15f)
                    tv.setOnClickListener {
                        hidePanel()
                        handler.postDelayed({ insertIntoField(saved) }, 40)
                    }
                    addRow(tv)
                }
            }
            for (p in list) {
                val pin = if (p.pinned == 1) "★  " else ""
                val label = when (p.kind) {
                    1 -> "$pin${p.shortcut}  ·  list"
                    2 -> "$pin${p.shortcut}  ·  action · ${Actions.decode(p.phrase).size} steps"
                    else -> "$pin${p.shortcut}  →  ${p.phrase.replace('\n', ' ').take(50)}"
                }
                val tv = row(label, 16f)
                tv.setOnClickListener {
                    hidePanel()
                    if (p.kind == 2) {
                        handler.postDelayed({ runActionOnTarget(p) }, 40)
                    } else if (p.kind == 1) {
                        val items = db.listItems(p.id)
                        val shown = items.map { it.replace('\n', ' ') }
                        showPanel(p.shortcut, shown) { i ->
                            handler.postDelayed({ insertIntoField(items[i], p.id) }, 40)
                        }
                    } else {
                        handler.postDelayed({ insertIntoField(p.phrase, p.id) }, 40)
                    }
                }
                addRow(tv)
            }
            if (list.isEmpty()) addRow(row("No phrases yet. Create them in the Lemma app.", 14f))
        }
        fill(db.allPhrases())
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
            if (partial.isNotEmpty() && db.findByShortcut(partial) == null) {
                search.setText(partial)
                search.setSelection(partial.length)
            }
        }
        val close = row("Close", 14f)
        close.setOnClickListener { hidePanel() }
        lay.addView(close)
        try { wm?.addView(lay, overlayParams(820, true, anchorToField = true)) } catch (_: Exception) { return }
        panelView = lay
    }

    private fun hidePreview() {
        previewView?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        previewView = null
    }

    private fun hidePanel() {
        panelView?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        panelView = null
    }
}
