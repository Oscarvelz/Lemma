package com.oscarvelz.lemma

import android.content.ClipboardManager
import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object Variables {
    const val CURSOR = "{cursor}"

    // The examples are computed from today, every time: until 1.6 they
    // were frozen strings from the day the file was written ("Date,
    // 2026-11-28" on every day after), leftover scaffolding on a live
    // surface.
    val TOKENS: List<Pair<String, String>>
        get() {
            val now = Date()
            val cal = Calendar.getInstance()
            fun fmt(p: String) = SimpleDateFormat(p, Locale.getDefault()).format(now)
            return listOf(
                "{cursor}" to "El cursor cae aquí",
                "{clipboard}" to "Contenido del portapapeles",
                "{date}" to "Fecha, ${fmt("yyyy-MM-dd")}",
                "{time}" to "Hora, ${fmt("HH:mm")}",
                "{datetime}" to "Fecha y hora",
                "{date:MM/dd/yyyy}" to "Fecha, con tu formato",
                "{time:h:mm a}" to "Hora, con tu formato",
                "{datetime:EEE, MMM d}" to "Fecha y hora, con tu formato",
                "{day}" to "Día del mes, ${cal.get(Calendar.DAY_OF_MONTH)}",
                "{dayname}" to "Nombre del día, ${fmt("EEEE")}",
                "{dayshort}" to "Nombre del día, corto",
                "{month}" to "Mes, ${cal.get(Calendar.MONTH) + 1}",
                "{monthname}" to "Nombre del mes, ${fmt("MMMM")}",
                "{monthshort}" to "Nombre del mes, corto",
                "{year}" to "Año, ${cal.get(Calendar.YEAR)}",
                "{yy}" to "Año, ${fmt("yy")}",
                "{hour24}" to "Hora, ${fmt("HH")}",
                "{hour12}" to "Hora, ${fmt("h")}",
                "{ampm}" to "AM / PM",
                "{min}" to "Minutos, ${fmt("mm")}",
                "{sec}" to "Segundos, ${fmt("ss")}"
            )
        }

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

    /**
     * Smart case, from how the shortcut itself was typed. A capital
     * on the shortcut raises only the phrase's first letter, and the
     * rest of the phrase comes out exactly as it was saved.
     *
     * Until 1.9.39 a capitalized shortcut title-cased every word of
     * the phrase, and an all-caps shortcut shouted the whole phrase.
     * Both misfired without any intent from the owner: the keyboard
     * capitalizes the first word of a field on its own, and some
     * fields force caps on everything typed in them, so a correctly
     * saved phrase landed reformatted (Oscar's report, 2026-12-29,
     * with his photo: "Tu Objetivo Es Ayudarme A Escribir Mejor…").
     * A capital is a weak signal; it now buys one letter, not a
     * reformat.
     */
    fun smartCase(typed: String, phrase: String): String {
        if (typed.isEmpty() || phrase.isEmpty()) return phrase
        if (!typed[0].isUpperCase()) return phrase
        return phrase.replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
        }
    }
}
