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
        StepDef("cursor_start", "Mover el cursor al principio", "Cursor"),
        StepDef("cursor_end", "Mover el cursor al final", "Cursor"),
        StepDef("cursor_line_start", "Mover el cursor al principio de la línea", "Cursor"),
        StepDef("cursor_line_end", "Mover el cursor al final de la línea", "Cursor"),
        // Select
        StepDef("select_all", "Seleccionar todo el texto", "Seleccionar"),
        StepDef("select_before", "Seleccionar el texto antes del cursor", "Seleccionar"),
        StepDef("select_after", "Seleccionar el texto después del cursor", "Seleccionar"),
        StepDef("select_words_back", "Seleccionar palabras antes del cursor", "Seleccionar", 1),
        StepDef("select_words_fwd", "Seleccionar palabras después del cursor", "Seleccionar", 1),
        StepDef("select_line", "Seleccionar la línea", "Seleccionar"),
        StepDef("select_sentence", "Seleccionar la oración", "Seleccionar"),
        StepDef("select_none", "Poner el cursor al final de la selección", "Seleccionar"),
        // Clipboard
        StepDef("copy_all", "Copiar todo el texto", "Portapapeles"),
        StepDef("copy_before", "Copiar el texto antes del cursor", "Portapapeles"),
        StepDef("copy_after", "Copiar el texto después del cursor", "Portapapeles"),
        StepDef("copy_selection", "Copiar la selección", "Portapapeles"),
        StepDef("cut_all", "Cortar todo el texto", "Portapapeles"),
        StepDef("cut_before", "Cortar el texto antes del cursor", "Portapapeles"),
        StepDef("cut_after", "Cortar el texto después del cursor", "Portapapeles"),
        StepDef("cut_selection", "Cortar la selección", "Portapapeles"),
        StepDef("paste_clip", "Pegar el portapapeles", "Portapapeles"),
        // Delete
        StepDef("delete_all", "Borrar todo el texto", "Borrar"),
        StepDef("delete_before", "Borrar el texto antes del cursor", "Borrar"),
        StepDef("delete_after", "Borrar el texto después del cursor", "Borrar"),
        StepDef("delete_selection", "Borrar la selección", "Borrar"),
        StepDef("delete_line", "Borrar la línea", "Borrar"),
        StepDef("delete_words_back", "Borrar palabras antes del cursor", "Borrar", 1),
        StepDef("delete_words_fwd", "Borrar palabras después del cursor", "Borrar", 1),
        // Transform the whole field
        StepDef("upper_field", "Poner todo el campo en MAYÚSCULAS", "Transformar"),
        StepDef("lower_field", "Poner todo el campo en minúsculas", "Transformar"),
        StepDef("title_field", "Poner todo el campo en Tipo Título", "Transformar"),
        StepDef("clean_space", "Limpiar los espacios de más en el campo", "Transformar"),
        StepDef("clean_leading", "Quitar los espacios del principio del campo", "Transformar"),
        StepDef("clean_trailing", "Quitar los espacios del final del campo", "Transformar"),
        StepDef("list_bullet", "Convertir las líneas en lista con viñetas", "Transformar"),
        StepDef("list_numbered", "Convertir las líneas en lista numerada", "Transformar"),
        StepDef("sentence_field", "Poner todo el campo en tipo oración", "Transformar"),
        StepDef("upper_sel", "Poner la selección en MAYÚSCULAS", "Transformar"),
        StepDef("lower_sel", "Poner la selección en minúsculas", "Transformar"),
        StepDef("title_sel", "Poner la selección en Tipo Título", "Transformar"),
        StepDef("sentence_sel", "Poner la selección en tipo oración", "Transformar"),
        StepDef("join_lines", "Unir las líneas de la selección en una", "Transformar"),
        // Wrap the selection (or the word at the cursor)
        StepDef("wrap_angles", "Envolver en « »", "Envolver"),
        StepDef("wrap_quotes", "Envolver en “ ”", "Envolver"),
        StepDef("wrap_parens", "Envolver en ( )", "Envolver"),
        StepDef("wrap_brackets", "Envolver en [ ]", "Envolver"),
        // Insert and open
        StepDef("insert", "Insertar texto", "Insertar y abrir", 2),
        StepDef("duplicate", "Duplicar la selección o la línea", "Insertar y abrir"),
        StepDef("press_send", "Pulsar Intro / Enviar", "Insertar y abrir"),
        StepDef("share_field", "Compartir el texto del campo", "Insertar y abrir"),
        StepDef("email_field", "Enviar el texto del campo por correo", "Insertar y abrir"),
        // Count
        StepDef("count_words", "Contar palabras y caracteres", "Contar")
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
        stored.split('\n').filter { it.isNotBlank() }.map { line ->
            val i = line.indexOf(':')
            if (i < 0) AStep(line.trim())
            else {
                // The text to insert keeps its own spaces: trimming the
                // line glued "hola " to whatever came after it.
                val code = line.substring(0, i).trim()
                val param = line.substring(i + 1).removeSuffix("\r")
                AStep(code, if (code == "insert") param else param.trim())
            }
        }

    /** Side effects a step may need; the service provides the real ones. */
    interface Effects {
        fun readClip(): String
        fun writeClip(text: String)
        fun share(text: String)
        fun email(text: String)
        /** Ask for Enter/Send to be pressed once the final text is written. */
        fun pressEnter()
        /** Ask for a small report panel once the sequence has run. */
        fun report(text: String)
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

    // -------------------------------------------------- line/sentence math

    /** Start of the line that holds pos. */
    fun lineStart(text: String, pos: Int): Int {
        val p = pos.coerceIn(0, text.length)
        return text.lastIndexOf('\n', p - 1) + 1
    }

    /** End of the line that holds pos (the newline itself excluded). */
    fun lineEnd(text: String, pos: Int): Int {
        val p = pos.coerceIn(0, text.length)
        val i = text.indexOf('\n', p)
        return if (i < 0) text.length else i
    }

    /**
     * The sentence that holds pos, as a start to end pair. A boundary
     * is a . ! or ? followed by whitespace or the end, or a newline;
     * a dot between digits (3.5) is not a boundary.
     */
    fun sentenceSpan(text: String, pos: Int): Pair<Int, Int> {
        val p = pos.coerceIn(0, text.length)
        var start = 0
        var i = p - 1
        while (i >= 0) {
            val c = text[i]
            if (c == '\n') { start = i + 1; break }
            if ((c == '.' || c == '!' || c == '?') &&
                (i + 1 >= text.length || text[i + 1].isWhitespace())
            ) { start = i + 1; break }
            i--
        }
        while (start < text.length && (text[start] == ' ' || text[start] == '\t')) start++
        var end = text.length
        var j = p
        while (j < text.length) {
            val c = text[j]
            if (c == '\n') { end = j; break }
            if (c == '.' || c == '!' || c == '?') {
                val next = if (j + 1 < text.length) text[j + 1] else ' '
                if (next.isWhitespace() || next == '"' || next == '”' || next == '»' ||
                    next == ')' || next == ']' || j + 1 >= text.length
                ) {
                    var e = j + 1
                    while (e < text.length && (text[e] == '"' || text[e] == '”' || text[e] == '»' ||
                            text[e] == ')' || text[e] == ']')
                    ) e++
                    end = e
                    break
                }
            }
            j++
        }
        return start to end.coerceAtLeast(start)
    }

    /**
     * Sentence case: the first letter of each sentence is raised and
     * nothing else is touched, so names and acronyms (PSA, MSE)
     * survive exactly as written.
     */
    fun sentenceCase(s: String): String {
        val sb = StringBuilder(s)
        var atStart = true
        var i = 0
        while (i < sb.length) {
            val c = sb[i]
            when {
                atStart && c.isLetter() -> { sb.setCharAt(i, c.uppercaseChar()); atStart = false }
                c == '.' || c == '!' || c == '?' || c == '\n' -> atStart = true
                c.isLetterOrDigit() -> atStart = false
            }
            i++
        }
        return sb.toString()
    }

    /** Join single newlines inside [from, to) into spaces; paragraph breaks stay. */
    private fun joinRegion(text: String, from: Int, to: Int): String {
        val sb = StringBuilder()
        var i = from
        while (i < to) {
            val c = text[i]
            if (c == '\n' && (i == from || text[i - 1] != '\n') && (i + 1 >= to || text[i + 1] != '\n')) {
                if (sb.isNotEmpty() && sb[sb.length - 1] != ' ') sb.append(' ')
                i++
                while (i < to && (text[i] == ' ' || text[i] == '\t')) i++
            } else {
                sb.append(c); i++
            }
        }
        return text.substring(0, from) + sb.toString() + text.substring(to)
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
            "cursor_line_start" -> {
                val s = lineStart(st.text, st.selEnd)
                AState(st.text, s, s)
            }
            "cursor_line_end" -> {
                val e = lineEnd(st.text, st.selEnd)
                AState(st.text, e, e)
            }
            "select_all" -> AState(st.text, 0, st.text.length)
            "select_before" -> AState(st.text, 0, st.selEnd)
            "select_after" -> AState(st.text, st.selStart, st.text.length)
            "select_words_back" -> AState(st.text, wordStartBack(st.text, st.selStart, n), st.selEnd)
            "select_words_fwd" -> AState(st.text, st.selStart, wordEndFwd(st.text, st.selEnd, n))
            "select_line" -> AState(st.text, lineStart(st.text, st.selEnd), lineEnd(st.text, st.selEnd))
            "select_sentence" -> {
                val (f, t) = sentenceSpan(st.text, st.selEnd)
                AState(st.text, f, t)
            }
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
            "delete_line" -> {
                // The line and one of its newlines go, so no empty
                // line is left standing where it was.
                val ls = lineStart(st.text, st.selEnd)
                val le = lineEnd(st.text, st.selEnd)
                when {
                    le < st.text.length -> remove(st, ls, le + 1)
                    ls > 0 -> remove(st, ls - 1, le)
                    else -> remove(st, ls, le)
                }
            }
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
            "sentence_field" -> AState(sentenceCase(st.text), st.selStart, st.selEnd).clamped()
            "upper_sel", "lower_sel", "title_sel", "sentence_sel" -> {
                if (st.collapsed) st
                else {
                    val region = st.text.substring(st.selStart, st.selEnd)
                    val done = when (step.code) {
                        "upper_sel" -> region.uppercase()
                        "lower_sel" -> region.lowercase()
                        "title_sel" -> titleCase(region)
                        else -> sentenceCase(region)
                    }
                    AState(
                        st.text.substring(0, st.selStart) + done + st.text.substring(st.selEnd),
                        st.selStart, st.selStart + done.length
                    )
                }
            }
            "join_lines" -> {
                // The selection, or the whole field when nothing is
                // selected: its single newlines become spaces.
                val f = if (st.collapsed) 0 else st.selStart
                val t = if (st.collapsed) st.text.length else st.selEnd
                val joined = joinRegion(st.text, f, t)
                AState(joined, minOf(st.selStart, joined.length), minOf(st.selEnd, joined.length)).clamped()
            }
            "wrap_angles", "wrap_quotes", "wrap_parens", "wrap_brackets" -> {
                val (open, close) = when (step.code) {
                    "wrap_angles" -> "«" to "»"
                    "wrap_quotes" -> "“" to "”"
                    "wrap_parens" -> "(" to ")"
                    else -> "[" to "]"
                }
                // With no selection, the word at the cursor is wrapped.
                val f = if (st.collapsed) wordStartBack(st.text, st.selEnd, 1) else st.selStart
                val t = if (st.collapsed) wordEndFwd(st.text, st.selEnd, 1) else st.selEnd
                if (t <= f) st
                else AState(
                    st.text.substring(0, f) + open + st.text.substring(f, t) + close + st.text.substring(t),
                    f + open.length, t + open.length
                )
            }
            "duplicate" -> {
                if (!st.collapsed) {
                    val copy = st.text.substring(st.selStart, st.selEnd)
                    AState(
                        st.text.substring(0, st.selEnd) + copy + st.text.substring(st.selEnd),
                        st.selEnd, st.selEnd + copy.length
                    )
                } else {
                    // The line repeats below; the cursor follows it
                    // at the same column.
                    val ls = lineStart(st.text, st.selEnd)
                    val le = lineEnd(st.text, st.selEnd)
                    val line = st.text.substring(ls, le)
                    val col = st.selEnd - ls
                    val at = le
                    AState(
                        st.text.substring(0, at) + "\n" + line + st.text.substring(at),
                        at + 1 + col, at + 1 + col
                    )
                }
            }
            "press_send" -> { fx.pressEnter(); st }
            "count_words" -> {
                val region = if (st.collapsed) st.text else st.text.substring(st.selStart, st.selEnd)
                val words = region.split(Regex("\\s+")).count { it.isNotEmpty() }
                val lines = if (region.isEmpty()) 0 else region.count { it == '\n' } + 1
                val scope = if (st.collapsed) "El campo" else "La selección"
                fx.report("$scope: $words palabras · ${region.length} caracteres · $lines líneas")
                st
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
