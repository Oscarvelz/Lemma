package com.oscarvelz.lemma

/**
 * Actions: Lemma's third kind of shortcut. Where a phrase inserts text, an
 * action runs a sequence of steps over the field being typed in: move the
 * cursor, select, copy, cut, delete, transform. The idea is the one Texpand
 * sold as Premium and then took away; here it is free, on-device, and ours.
 *
 * An action is stored in the phrase book as kind 2, its steps encoded in the
 * phrase text, one step per line: `code` or `code:param`.
 */
data class AStep(val code: String, val param: String = "")

data class StepDef(
    val code: String,
    val label: String,
    val family: String,
    val paramKind: Int = 0 // 0 = none, 1 = a word count, 2 = text to insert
)

/** The field as the engine sees it while a sequence runs. */
data class AState(val text: String, val selStart: Int, val selEnd: Int) {
    fun clamped(): AState {
        val s = selStart.coerceIn(0, text.length)
        val e = selEnd.coerceIn(s, text.length)
        return AState(text, s, e)
    }
    val collapsed: Boolean get() = selStart == selEnd
}

object Actions {

    val CATALOG: List<StepDef> = listOf(
        // Cursor
        StepDef("cursor_start", "Move cursor to the start", "Cursor"),
        StepDef("cursor_end", "Move cursor to the end", "Cursor"),
        // Select
        StepDef("select_all", "Select all the text", "Select"),
        StepDef("select_before", "Select the text before the cursor", "Select"),
        StepDef("select_after", "Select the text after the cursor", "Select"),
        StepDef("select_words_back", "Select words before the cursor", "Select", 1),
        StepDef("select_words_fwd", "Select words after the cursor", "Select", 1),
        StepDef("select_none", "Place the cursor at the end of the selection", "Select"),
        // Clipboard
        StepDef("copy_all", "Copy all the text", "Clipboard"),
        StepDef("copy_before", "Copy the text before the cursor", "Clipboard"),
        StepDef("copy_after", "Copy the text after the cursor", "Clipboard"),
        StepDef("copy_selection", "Copy the selection", "Clipboard"),
        StepDef("cut_all", "Cut all the text", "Clipboard"),
        StepDef("cut_before", "Cut the text before the cursor", "Clipboard"),
        StepDef("cut_after", "Cut the text after the cursor", "Clipboard"),
        StepDef("cut_selection", "Cut the selection", "Clipboard"),
        StepDef("paste_clip", "Paste the clipboard", "Clipboard"),
        // Delete
        StepDef("delete_all", "Delete all the text", "Delete"),
        StepDef("delete_before", "Delete the text before the cursor", "Delete"),
        StepDef("delete_after", "Delete the text after the cursor", "Delete"),
        StepDef("delete_selection", "Delete the selection", "Delete"),
        StepDef("delete_words_back", "Delete words before the cursor", "Delete", 1),
        StepDef("delete_words_fwd", "Delete words after the cursor", "Delete", 1),
        // Transform the whole field
        StepDef("upper_field", "Make the whole field UPPERCASE", "Transform"),
        StepDef("lower_field", "Make the whole field lowercase", "Transform"),
        StepDef("title_field", "Make the whole field Title Case", "Transform"),
        StepDef("clean_space", "Clean extra spaces in the field", "Transform"),
        StepDef("clean_leading", "Remove spaces at the start of the field", "Transform"),
        StepDef("clean_trailing", "Remove spaces at the end of the field", "Transform"),
        StepDef("list_bullet", "Turn the lines into a bullet list", "Transform"),
        StepDef("list_numbered", "Turn the lines into a numbered list", "Transform"),
        // Insert and open
        StepDef("insert", "Insert text", "Insert and open", 2),
        StepDef("share_field", "Share the text of the field", "Insert and open"),
        StepDef("email_field", "Email the text of the field", "Insert and open")
    )

    fun def(code: String): StepDef? = CATALOG.firstOrNull { it.code == code }

    fun describe(step: AStep): String {
        val d = def(step.code) ?: return step.code
        return when (d.paramKind) {
            1 -> "${d.label}: ${step.param.ifEmpty { "1" }}"
            2 -> "${d.label}: ${step.param.take(30)}"
            else -> d.label
        }
    }

    fun encode(steps: List<AStep>): String =
        steps.joinToString("\n") { if (it.param.isEmpty()) it.code else "${it.code}:${it.param}" }

    fun decode(stored: String): List<AStep> =
        stored.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
            val i = line.indexOf(':')
            if (i < 0) AStep(line) else AStep(line.substring(0, i), line.substring(i + 1))
        }

    /** Side effects a step may need; the service provides the real ones. */
    interface Effects {
        fun readClip(): String
        fun writeClip(text: String)
        fun share(text: String)
        fun email(text: String)
    }

    // ------------------------------------------------------------ word math

    /** Start of the text n words before pos (words are runs of non-space). */
    fun wordStartBack(text: String, pos: Int, n: Int): Int {
        var i = pos.coerceIn(0, text.length)
        repeat(n.coerceAtLeast(1)) {
            while (i > 0 && text[i - 1].isWhitespace()) i--
            while (i > 0 && !text[i - 1].isWhitespace()) i--
        }
        return i
    }

    /** End of the text n words after pos. */
    fun wordEndFwd(text: String, pos: Int, n: Int): Int {
        var i = pos.coerceIn(0, text.length)
        repeat(n.coerceAtLeast(1)) {
            while (i < text.length && text[i].isWhitespace()) i++
            while (i < text.length && !text[i].isWhitespace()) i++
        }
        return i
    }

    // ------------------------------------------------------------- the steps

    private fun remove(st: AState, from: Int, to: Int): AState {
        val f = from.coerceIn(0, st.text.length)
        val t = to.coerceIn(f, st.text.length)
        return AState(st.text.removeRange(f, t), f, f)
    }

    private fun rangeOf(st: AState, which: String): Pair<Int, Int> = when (which) {
        "all" -> 0 to st.text.length
        "before" -> 0 to st.selStart
        "after" -> st.selEnd to st.text.length
        else -> st.selStart to st.selEnd // selection
    }

    fun apply(st0: AState, step: AStep, fx: Effects): AState {
        val st = st0.clamped()
        val n = step.param.toIntOrNull()?.coerceIn(1, 99) ?: 1
        return when (step.code) {
            "cursor_start" -> AState(st.text, 0, 0)
            "cursor_end" -> AState(st.text, st.text.length, st.text.length)
            "select_all" -> AState(st.text, 0, st.text.length)
            "select_before" -> AState(st.text, 0, st.selEnd)
            "select_after" -> AState(st.text, st.selStart, st.text.length)
            "select_words_back" -> AState(st.text, wordStartBack(st.text, st.selStart, n), st.selEnd)
            "select_words_fwd" -> AState(st.text, st.selStart, wordEndFwd(st.text, st.selEnd, n))
            "select_none" -> AState(st.text, st.selEnd, st.selEnd)
            "copy_all", "copy_before", "copy_after", "copy_selection" -> {
                val (f, t) = rangeOf(st, step.code.removePrefix("copy_"))
                if (t > f) fx.writeClip(st.text.substring(f, t))
                st
            }
            "cut_all", "cut_before", "cut_after", "cut_selection" -> {
                val (f, t) = rangeOf(st, step.code.removePrefix("cut_"))
                if (t > f) fx.writeClip(st.text.substring(f, t))
                remove(st, f, t)
            }
            "delete_all", "delete_before", "delete_after", "delete_selection" ->
                remove(st, rangeOf(st, step.code.removePrefix("delete_")).first, rangeOf(st, step.code.removePrefix("delete_")).second)
            "delete_words_back" ->
                if (!st.collapsed) remove(st, st.selStart, st.selEnd)
                else remove(st, wordStartBack(st.text, st.selStart, n), st.selStart)
            "delete_words_fwd" ->
                if (!st.collapsed) remove(st, st.selStart, st.selEnd)
                else remove(st, st.selEnd, wordEndFwd(st.text, st.selEnd, n))
            "paste_clip" -> {
                val clip = fx.readClip()
                if (clip.isEmpty()) st
                else AState(
                    st.text.substring(0, st.selStart) + clip + st.text.substring(st.selEnd),
                    st.selStart + clip.length, st.selStart + clip.length
                )
            }
            "insert" -> AState(
                st.text.substring(0, st.selStart) + step.param + st.text.substring(st.selEnd),
                st.selStart + step.param.length, st.selStart + step.param.length
            )
            "upper_field" -> AState(st.text.uppercase(), st.selStart, st.selEnd).clamped()
            "lower_field" -> AState(st.text.lowercase(), st.selStart, st.selEnd).clamped()
            "title_field" -> AState(titleCase(st.text), st.selStart, st.selEnd).clamped()
            "clean_space" -> {
                val cleaned = st.text.split('\n').joinToString("\n") { line ->
                    line.trim().replace(Regex("[ \\t]+"), " ")
                }
                AState(cleaned, minOf(st.selStart, cleaned.length), minOf(st.selEnd, cleaned.length)).clamped()
            }
            "clean_leading" -> {
                val lead = st.text.length - st.text.trimStart().length
                AState(st.text.trimStart(), (st.selStart - lead).coerceAtLeast(0), (st.selEnd - lead).coerceAtLeast(0)).clamped()
            }
            "clean_trailing" -> AState(st.text.trimEnd(), st.selStart, st.selEnd).clamped()
            "list_bullet" -> AState(
                st.text.split('\n').joinToString("\n") { line ->
                    if (line.isBlank() || line.trimStart().startsWith("•")) line else "• $line"
                }, st.selStart, st.selEnd
            ).clamped()
            "list_numbered" -> {
                var i = 0
                AState(
                    st.text.split('\n').joinToString("\n") { line ->
                        if (line.isBlank()) line else { i++; "$i. $line" }
                    }, st.selStart, st.selEnd
                ).clamped()
            }
            "share_field" -> { fx.share(st.text); st }
            "email_field" -> { fx.email(st.text); st }
            else -> st
        }
    }

    private fun titleCase(s: String): String {
        val sb = StringBuilder(s.length)
        var newWord = true
        for (ch in s) {
            when {
                ch.isLetter() -> { sb.append(if (newWord) ch.uppercaseChar() else ch.lowercaseChar()); newWord = false }
                else -> { sb.append(ch); newWord = true }
            }
        }
        return sb.toString()
    }
}
