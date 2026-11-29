package com.oscarvelz.lemma

import android.content.ClipboardManager
import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object Variables {
    const val CURSOR = "{cursor}"

    val TOKENS: List<Pair<String, String>> = listOf(
        "{cursor}" to "Cursor lands here",
        "{clipboard}" to "Clipboard contents",
        "{date}" to "Date, 2026-11-28",
        "{time}" to "Time, 14:30",
        "{datetime}" to "Date and time",
        "{date:MM/dd/yyyy}" to "Date, your own format",
        "{time:h:mm a}" to "Time, your own format",
        "{datetime:EEE, MMM d}" to "Date and time, your own format",
        "{day}" to "Day of month, 28",
        "{dayname}" to "Day name, Saturday",
        "{dayshort}" to "Day name, short",
        "{month}" to "Month, 11",
        "{monthname}" to "Month name, November",
        "{monthshort}" to "Month name, short",
        "{year}" to "Year, 2026",
        "{yy}" to "Year, 26",
        "{hour24}" to "Hour, 14",
        "{hour12}" to "Hour, 2",
        "{ampm}" to "AM / PM",
        "{min}" to "Minutes, 30",
        "{sec}" to "Seconds, 05"
    )

    /** Expand every token except {cursor}; returns text plus the cursor offset inside it, or -1. */
    fun apply(raw: String, ctx: Context): Pair<String, Int> {
        val now = Date()
        val cal = Calendar.getInstance()
        fun fmt(p: String) = SimpleDateFormat(p, Locale.getDefault()).format(now)
        var s = raw
        // Custom formats first: {date:MM/dd/yyyy}, {time:h:mm a},
        // {datetime:EEE, MMM d}. An invalid pattern is left untouched, so a
        // typo is visible instead of silently swallowing the phrase.
        s = Regex("\\{(date|time|datetime):([^{}]+)\\}").replace(s) { m ->
            try {
                SimpleDateFormat(m.groupValues[2].trim(), Locale.getDefault()).format(now)
            } catch (_: Exception) {
                m.value
            }
        }
        s = s.replace("{clipboard}", clipboardText(ctx))
        s = s.replace("{datetime}", fmt("yyyy-MM-dd HH:mm"))
        s = s.replace("{date}", fmt("yyyy-MM-dd"))
        s = s.replace("{time}", fmt("HH:mm"))
        s = s.replace("{dayname}", fmt("EEEE"))
        s = s.replace("{dayshort}", fmt("EEE"))
        s = s.replace("{day}", cal.get(Calendar.DAY_OF_MONTH).toString())
        s = s.replace("{monthname}", fmt("MMMM"))
        s = s.replace("{monthshort}", fmt("MMM"))
        s = s.replace("{month}", (cal.get(Calendar.MONTH) + 1).toString())
        s = s.replace("{year}", cal.get(Calendar.YEAR).toString())
        s = s.replace("{yy}", fmt("yy"))
        s = s.replace("{hour24}", fmt("HH"))
        s = s.replace("{hour12}", fmt("h"))
        s = s.replace("{ampm}", fmt("a"))
        s = s.replace("{min}", fmt("mm"))
        s = s.replace("{sec}", fmt("ss"))
        val cursorAt = s.indexOf(CURSOR)
        if (cursorAt >= 0) s = s.removeRange(cursorAt, cursorAt + CURSOR.length)
        return s to cursorAt
    }

    fun clipboardText(ctx: Context): String {
        return try {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString() ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    /** Smart case, from how the shortcut itself was typed. */
    fun smartCase(typed: String, phrase: String): String {
        if (typed.isEmpty() || phrase.isEmpty()) return phrase
        val letters = typed.filter { it.isLetter() }
        if (letters.isEmpty()) return phrase
        if (letters.all { it.isUpperCase() } && letters.length > 1) return phrase.uppercase(Locale.getDefault())
        if (typed[0].isUpperCase() && letters.drop(1).all { it.isLowerCase() }) {
            // Title-case every word while preserving the phrase's own spacing
            // and line breaks exactly.
            return Regex("\\S+").replace(phrase) { m ->
                m.value.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
            }
        }
        return phrase
    }
}
