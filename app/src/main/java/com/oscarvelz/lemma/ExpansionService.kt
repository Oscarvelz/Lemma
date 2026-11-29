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

    // State for the pending preview match and for backspace-undo.
    private var pending: Phrase? = null
    private var pendingTyped: String = ""
    private var lastUndo: UndoState? = null

    private data class UndoState(
        val pkg: String, val beforeText: String, val afterText: String,
        val beforeSel: Int, val at: Long
    )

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
                    if (p.kind == 1) { showChooser(p, node, start, sel - 1, pkg); return }
                    expand(node, p, typed = word, start = start, end = sel, trigger = trigger, pkg = pkg)
                    return
                }
                // Expansion inside a longer word, when allowed.
                if (prefs.withinWords) {
                    for (len in word.length - 1 downTo 2) {
                        val suffix = word.substring(word.length - len)
                        val sp = db.findByShortcut(suffix) ?: continue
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

        if (setText(node, newText, newSel)) {
            noteSuccess(pkg); return
        }
        // Road 2: select the shortcut and paste, then restore the clipboard.
        if (pasteReplace(node, start, end, insertion, newSel)) {
            noteSuccess(pkg); return
        }
        prefs.noteFailure(pkg)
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

    private fun noteSuccess(pkg: String) {
        prefs.lastExpansionAt = System.currentTimeMillis()
        prefs.lastExpansionApp = pkg
        prefs.expansionsTotal = prefs.expansionsTotal + 1
    }

    /** Insert arbitrary text into the currently focused field (assistant / chooser). */
    private fun insertIntoField(text: String) {
        val node = focusedEditNode() ?: return
        val cur = node.text?.toString() ?: ""
        var sel = node.textSelectionStart
        var selEnd = node.textSelectionEnd
        if (sel < 0) { sel = cur.length; selEnd = cur.length }
        if (selEnd < sel) selEnd = sel
        val (body, cursorInBody) = Variables.apply(text, this)
        val newText = cur.substring(0, sel) + body + cur.substring(selEnd.coerceAtMost(cur.length))
        val newSel = sel + if (cursorInBody >= 0) cursorInBody else body.length
        if (!setText(node, newText, newSel)) {
            pasteReplace(node, sel, selEnd, body, newSel)
        }
        noteSuccess(curPkg)
    }

    // ---------------------------------------------------------------- overlays

    private fun card(): LinearLayout {
        val lay = LinearLayout(this)
        lay.orientation = LinearLayout.VERTICAL
        val bg = GradientDrawable()
        bg.setColor(Color.rgb(24, 23, 29))
        bg.cornerRadius = 36f
        bg.setStroke(2, Color.rgb(216, 164, 65))
        lay.background = bg
        lay.setPadding(28, 20, 28, 20)
        return lay
    }

    private fun row(text: String, size: Float = 16f, bold: Boolean = false): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = size
        tv.setTextColor(Color.rgb(242, 237, 228))
        if (bold) tv.setTypeface(tv.typeface, android.graphics.Typeface.BOLD)
        tv.setPadding(10, 14, 10, 14)
        return tv
    }

    private fun overlayParams(width: Int, focusable: Boolean): WindowManager.LayoutParams {
        val type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        val flags = if (focusable) 0 else
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        val lp = WindowManager.LayoutParams(width, WindowManager.LayoutParams.WRAP_CONTENT, type, flags, PixelFormat.TRANSLUCENT)
        lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        lp.y = 260
        return lp
    }

    private fun showPreview(p: Phrase) {
        hidePreview()
        val lay = card()
        val label = if (p.kind == 1) "${p.shortcut}  ·  list…" else "${p.shortcut}  →  ${p.phrase.take(60)}"
        val tv = row(label, 15f, bold = true)
        tv.setTextColor(Color.rgb(216, 164, 65))
        tv.setOnClickListener {
            val node = focusedEditNode() ?: return@setOnClickListener
            val (word, start) = wordBefore(curText, curSel)
            if (word.isNotEmpty()) {
                if (p.kind == 1) showChooser(p, node, start, curSel, curPkg)
                else expand(node, p, word, start, curSel, null, curPkg)
            }
        }
        lay.addView(tv)
        try { wm?.addView(lay, overlayParams(WindowManager.LayoutParams.WRAP_CONTENT, false)) } catch (_: Exception) { return }
        previewView = lay
        schedulePreviewHide()
    }

    private fun showSuggestionChip(matches: List<Phrase>, word: String) {
        hidePreview()
        val lay = card()
        val tv = row("⌕  ${matches.size} shortcuts for “$word”", 15f, bold = true)
        tv.setTextColor(Color.rgb(216, 164, 65))
        tv.setOnClickListener { showSuggestionList(matches) }
        lay.addView(tv)
        try { wm?.addView(lay, overlayParams(WindowManager.LayoutParams.WRAP_CONTENT, false)) } catch (_: Exception) { return }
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
        lay.addView(row(title, 15f, bold = true).apply { setTextColor(Color.rgb(216, 164, 65)) })
        val scroll = ScrollView(this)
        val inner = LinearLayout(this); inner.orientation = LinearLayout.VERTICAL
        items.forEachIndexed { i, item ->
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
        val items = matches.map { "${it.shortcut}  →  ${it.phrase.take(50)}" }
        showPanel("Suggestions", items) { i ->
            val node = focusedEditNode() ?: return@showPanel
            val (word, start) = wordBefore(curText, curSel)
            if (word.isNotEmpty()) {
                val p = matches[i]
                if (p.kind == 1) showChooser(p, node, start, curSel, curPkg)
                else expand(node, p, word, start, curSel, null, curPkg)
            }
        }
    }

    private fun showChooser(p: Phrase, node: AccessibilityNodeInfo, start: Int, end: Int, pkg: String) {
        val items = db.listItems(p.id)
        if (items.isEmpty()) return
        val capturedStart = start; val capturedEnd = end
        showPanel(p.shortcut, items) { i ->
            val n = focusedEditNode() ?: return@showPanel
            var body = items[i]
            if (eff(p.oSmartCase, prefs.smartCase)) body = Variables.smartCase(p.shortcut, body)
            val (withVars, cursorInBody) = Variables.apply(body, this)
            var insertion = withVars
            if (eff(p.oAppendSpace, prefs.appendSpace)) insertion += " "
            val before = n.text?.toString() ?: curText
            val s = capturedStart.coerceAtMost(before.length)
            val e = capturedEnd.coerceAtMost(before.length)
            val newText = before.substring(0, s) + insertion + before.substring(e)
            val newSel = s + if (cursorInBody >= 0) cursorInBody else insertion.length
            if (!setText(n, newText, newSel)) pasteReplace(n, s, e, insertion, newSel)
            noteSuccess(pkg)
        }
    }

    /** The Text Input Assistant: every phrase, searchable, tap to insert. */
    fun showAssistant() {
        hidePanel(); hidePreview()
        val lay = card()
        lay.addView(row("Lemma assistant", 16f, bold = true).apply { setTextColor(Color.rgb(216, 164, 65)) })
        val search = EditText(this)
        search.hint = "Search phrases…"
        search.setTextColor(Color.rgb(242, 237, 228))
        search.setHintTextColor(Color.rgb(150, 143, 130))
        search.textSize = 15f
        lay.addView(search)
        val scroll = ScrollView(this)
        val inner = LinearLayout(this); inner.orientation = LinearLayout.VERTICAL
        scroll.addView(inner)
        scroll.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 560)
        lay.addView(scroll)
        fun fill(list: List<Phrase>) {
            inner.removeAllViews()
            for (p in list) {
                val label = if (p.kind == 1) "${p.shortcut}  ·  list" else "${p.shortcut}  →  ${p.phrase.take(50)}"
                val tv = row(label, 16f)
                tv.setOnClickListener {
                    hidePanel()
                    if (p.kind == 1) {
                        val items = db.listItems(p.id)
                        showPanel(p.shortcut, items) { i -> insertIntoField(items[i]) }
                    } else insertIntoField(p.phrase)
                }
                inner.addView(tv)
            }
            if (list.isEmpty()) inner.addView(row("No phrases yet. Create them in the Lemma app.", 14f))
        }
        fill(db.allPhrases())
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) {
                val q = s?.toString()?.trim() ?: ""
                fill(if (q.isEmpty()) db.allPhrases() else db.search(q))
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        val close = row("Close", 14f)
        close.setOnClickListener { hidePanel() }
        lay.addView(close)
        try { wm?.addView(lay, overlayParams(820, true)) } catch (_: Exception) { return }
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
