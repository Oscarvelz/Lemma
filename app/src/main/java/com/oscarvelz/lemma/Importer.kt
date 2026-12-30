package com.oscarvelz.lemma

import android.content.Context
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipInputStream

/** The one rule for a shortcut that can ever fire: the engine matches a
 *  word of letters, digits and underscores, so a shortcut is exactly that. */
object ShortcutRule {
    fun valid(sc: String): Boolean =
        sc.isNotEmpty() && sc.all { it.isLetterOrDigit() || it == '_' }

    const val MESSAGE =
        "Un atajo solo puede usar letras, números y _. Cualquier otra cosa nunca podrá emparejarse al escribir."
}

/**
 * Import, rebuilt in 1.6 around one principle: the file is recognized by
 * its content before anything is read from it, and what cannot be
 * recognized is refused whole. The 1.5 importer read any picked file as
 * text and parsed a Texpand backup ZIP as CSV, manufacturing 26 phrases
 * of garbage behind a success message.
 *
 * Three formats are known: a Lemma backup (JSON), a Texpand backup (a
 * ZIP of protobuf records, measured in texpand-work/BACKUP-FORMAT.md),
 * and CSV (shortcut,phrase[,note]) that passes a sanity gate.
 */
object Importer {

    private const val REFUSAL =
        "Ese archivo no es un respaldo de Lemma, ni de Texpand, ni un CSV de atajos y frases. No se importó nada."

    fun import(ctx: Context, db: LemmaDb, bytes: ByteArray): String {
        if (bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            return importTexpand(ctx, db, bytes)
        }
        val text = decodeStrict(bytes) ?: return REFUSAL
        val trimmed = text.trim()
        return if (trimmed.startsWith("{")) importLemmaJson(ctx, db, trimmed)
        else importCsv(db, text)
    }

    /** Strict UTF-8: binary that is not text fails here, never becomes mush. */
    private fun decodeStrict(bytes: ByteArray): String? {
        return try {
            val dec = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            dec.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: Exception) {
            null
        }
    }

    // ------------------------------------------------------------ Lemma JSON

    private fun importLemmaJson(ctx: Context, db: LemmaDb, raw: String): String {
        val root = try {
            JSONObject(raw)
        } catch (_: Exception) {
            return REFUSAL
        }
        val arr = try {
            root.getJSONArray("phrases")
        } catch (_: Exception) {
            return REFUSAL
        }
        // A category-only backup applies categories to the records that
        // already exist and touches nothing else: not the texts, not the
        // notes, not the settings. It exists so a library can be sorted
        // from outside without risking a single letter of it.
        if (root.optBoolean("categoryOnly", false)) {
            var updated = 0; var skipped = 0
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val sc = o.optString("shortcut", "")
                val cat = o.optString("category", "")
                val existing = if (sc.isEmpty()) null else db.findByShortcut(sc)
                if (existing == null || cat.isEmpty()) { skipped++; continue }
                existing.category = cat
                db.save(existing)
                updated++
            }
            return report("Categorías aplicadas.", 0, updated, skipped)
        }
        var added = 0; var updated = 0; var skipped = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val sc = o.optString("shortcut", "")
            if (!ShortcutRule.valid(sc)) { skipped++; continue }
            val kind = o.optInt("kind", 0)
            val existing = db.findByShortcut(sc)
            val p = existing ?: Phrase()
            p.shortcut = sc
            p.note = o.optString("note", "")
            if (o.has("category")) p.category = o.optString("category", "")
            p.kind = kind
            if (o.has("oSmartCase")) p.oSmartCase = o.optInt("oSmartCase", -1)
            if (o.has("oAppendSpace")) p.oAppendSpace = o.optInt("oAppendSpace", -1)
            if (o.has("oTrigger")) p.oTrigger = o.optInt("oTrigger", -1)
            if (o.has("oInstant")) p.oInstant = o.optInt("oInstant", -1)
            if (o.has("oWithinWords")) p.oWithinWords = o.optInt("oWithinWords", -1)
            if (o.has("oUndo")) p.oUndo = o.optInt("oUndo", -1)
            if (o.has("pinned")) p.pinned = o.optInt("pinned", 0)
            var items: List<String>? = null
            when (kind) {
                1 -> {
                    p.phrase = ""
                    val ja = o.optJSONArray("items")
                    val list = ArrayList<String>()
                    if (ja != null) for (j in 0 until ja.length()) list.add(ja.getString(j))
                    items = list
                }
                3 -> {
                    val b64 = o.optString("image64", "")
                    if (b64.isEmpty()) { skipped++; continue }
                    val data = try {
                        android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                    } catch (_: Exception) { null }
                    val name = data?.let { Images.storeBytes(ctx, it, "." + o.optString("imageExt", "jpg")) }
                    if (name == null) { skipped++; continue }
                    if (existing != null && existing.kind == 3 && existing.phrase != name) {
                        Images.delete(ctx, existing.phrase)
                    }
                    p.phrase = name
                }
                else -> p.phrase = o.optString("phrase", "")
            }
            db.saveWithItems(p, items)
            if (existing == null) added++ else updated++
        }
        return report("Respaldo de Lemma importado.", added, updated, skipped)
    }

    // ------------------------------------------------------------------ CSV

    private fun importCsv(db: LemmaDb, text: String): String {
        var added = 0; var updated = 0; var skipped = 0; var conflicts = 0
        var validRows = 0
        for (cells in parseCsv(text)) {
            if (cells.size < 2) continue
            val sc = cells[0].trim()
            if (sc.isEmpty() || sc.equals("shortcut", true)) continue
            if (!ShortcutRule.valid(sc)) { skipped++; continue }
            validRows++
            val existing = db.findByShortcut(sc)
            if (existing != null && existing.kind != 0) {
                // A CSV row carries plain text only; writing it over a list
                // or an action would leave the record wearing the wrong
                // kind with its insides replaced.
                conflicts++
                continue
            }
            val p = existing ?: Phrase()
            p.shortcut = sc
            p.kind = 0
            p.phrase = cells[1]
            if (cells.size > 2) p.note = cells[2]
            db.save(p)
            if (existing == null) added++ else updated++
        }
        if (validRows == 0) return REFUSAL
        val extra = ArrayList<String>()
        if (conflicts > 0) extra.add("$conflicts omitidos: el nombre ya pertenece a una lista, una acción o una imagen.")
        if (skipped > 0) extra.add("$skipped omitidos: atajos que Lemma no puede emparejar.")
        return report("CSV importado.", added, updated, 0, extra)
    }

    /** A whole-document CSV reader: quotes protect commas and line breaks. */
    fun parseCsv(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        var cur = StringBuilder()
        var inQuotes = false
        var i = 0
        fun endCell() { row.add(cur.toString()); cur = StringBuilder() }
        fun endRow() { endCell(); if (row.any { it.isNotBlank() }) rows.add(row); row = ArrayList() }
        while (i < text.length) {
            val ch = text[i]
            when {
                inQuotes && ch == '"' && i + 1 < text.length && text[i + 1] == '"' -> { cur.append('"'); i++ }
                ch == '"' -> inQuotes = !inQuotes
                !inQuotes && ch == ',' -> endCell()
                !inQuotes && ch == '\n' -> endRow()
                !inQuotes && ch == '\r' -> Unit
                else -> cur.append(ch)
            }
            i++
        }
        if (cur.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    // ------------------------------------------------------------- Texpand

    /** Texpand action tokens, as measured in the other app's backup, and
     *  the Lemma step each one becomes. Tokens outside this map are
     *  counted as skipped steps, never guessed. */
    private val TEXPAND_STEPS = mapOf(
        "move_cursor_to_start_action" to "cursor_start",
        "move_cursor_to_end_action" to "cursor_end",
        "select_all_text_on_field_action" to "select_all",
        "select_text_before_action" to "select_before",
        "select_text_after_cursor_action" to "select_after",
        "copy_text_on_field_action" to "copy_all",
        "copy_text_before_cursor_action" to "copy_before",
        "copy_text_after_cursor_action" to "copy_after",
        "cut_text_on_field_action" to "cut_all",
        "cut_text_before_cursor_action" to "cut_before",
        "cut_text_after_cursor_action" to "cut_after",
        "paste_text_on_field_action" to "paste_clip",
        "delete_all_text_on_field_action" to "delete_all",
        "delete_text_before_cursor_action" to "delete_before",
        "delete_text_after_cursor_action" to "delete_after",
        "upper_case_text_on_field_action" to "upper_field",
        "lower_case_text_on_field_action" to "lower_field",
        "convert_to_bullet_list_action" to "list_bullet",
        "convert_to_numbered_list_action" to "list_numbered",
        "share_text_action" to "share_field",
        "email_text_action" to "email_field"
    )

    private val ACTION_PATTERN = Regex("(\\[[a-z_]+_action\\]\\s*)+")
    private val TOKEN_PATTERN = Regex("\\[([a-z_]+_action)\\]")

    private fun importTexpand(ctx: Context, db: LemmaDb, bytes: ByteArray): String {
        // Read the whole ZIP first: entry name to bytes, images apart.
        val entries = LinkedHashMap<String, ByteArray>()
        val images = HashMap<String, ByteArray>()
        val zip = ZipInputStream(ByteArrayInputStream(bytes))
        try {
            var total = 0L
            var e = zip.nextEntry
            while (e != null) {
                val data = zip.readBytes()
                total += data.size
                if (total > 64L * 1024 * 1024) {
                    try { zip.close() } catch (_: Exception) {}
                    return "Ese respaldo es demasiado grande para ser un respaldo de frases. No se importó nada."
                }
                if (e.name.startsWith("images/")) {
                    images[e.name.substringAfterLast('/')] = data
                } else if (!e.isDirectory) {
                    entries[e.name] = data
                }
                zip.closeEntry()
                e = zip.nextEntry
            }
        } catch (_: Exception) {
            try { zip.close() } catch (_: Exception) {}
            return REFUSAL
        }
        try { zip.close() } catch (_: Exception) {}
        if (entries.isEmpty()) return REFUSAL

        var phrases = 0; var lists = 0; var actions = 0; var imageCount = 0
        var updated = 0; var skipped = 0; var skippedSteps = 0
        for ((_, data) in entries) {
            val fields = parseProto(data)
            val scBytes = fields[1]?.firstOrNull() as? ByteArray
            val shortcut = scBytes?.let { decodeStrict(it) }
            if (shortcut == null || !ShortcutRule.valid(shortcut)) { skipped++; continue }
            val text = (fields[2]?.firstOrNull() as? ByteArray)?.let { decodeStrict(it) } ?: ""
            val items = fields[8]?.mapNotNull { (it as? ByteArray)?.let { b -> decodeStrict(b) } } ?: emptyList()
            val existing = db.findByShortcut(shortcut)
            val p = existing ?: Phrase()
            p.shortcut = shortcut
            var listItems: List<String>? = null
            when {
                items.isNotEmpty() && text.isEmpty() -> {
                    p.kind = 1; p.phrase = ""; listItems = items; lists++
                }
                images.containsKey(text) -> {
                    val imgBytes = images[text]!!
                    val ext = "." + text.substringAfterLast('.', "webp")
                    val name = Images.storeBytes(ctx, imgBytes, ext)
                    if (name == null) { skipped++; continue }
                    if (existing != null && existing.kind == 3) Images.delete(ctx, existing.phrase)
                    p.kind = 3; p.phrase = name; imageCount++
                }
                text.isNotEmpty() && ACTION_PATTERN.matches(text.trim()) -> {
                    val steps = ArrayList<AStep>()
                    for (m in TOKEN_PATTERN.findAll(text)) {
                        val mapped = TEXPAND_STEPS[m.groupValues[1]]
                        if (mapped != null) steps.add(AStep(mapped)) else skippedSteps++
                    }
                    if (steps.isEmpty()) { skipped++; continue }
                    p.kind = 2; p.phrase = Actions.encode(steps); actions++
                }
                text.isNotEmpty() -> {
                    p.kind = 0; p.phrase = text; phrases++
                }
                else -> { skipped++; continue }
            }
            db.saveWithItems(p, listItems)
            if (existing != null) updated++
        }
        val lines = ArrayList<String>()
        lines.add("Respaldo de Texpand importado.")
        if (phrases > 0) lines.add("Frases: $phrases.")
        if (lists > 0) lines.add("Listas: $lists.")
        if (actions > 0) lines.add("Acciones: $actions.")
        if (imageCount > 0) lines.add("Imágenes: $imageCount.")
        if (updated > 0) lines.add("Ya estaban y se actualizaron: $updated.")
        if (skipped > 0) lines.add("Omitidos: $skipped (atajos que Lemma no puede emparejar, o registros que no pudo leer).")
        if (skippedSteps > 0) lines.add("Pasos de acción sin equivalente en Lemma, omitidos: $skippedSteps.")
        if (phrases + lists + actions + imageCount == 0) return REFUSAL
        return lines.joinToString("\n")
    }

    /** A minimal protobuf wire reader: field numbers to their values. */
    private fun parseProto(buf: ByteArray): Map<Int, List<Any>> {
        val out = HashMap<Int, MutableList<Any>>()
        var i = 0
        fun varint(): Long {
            var v = 0L; var s = 0
            while (i < buf.size) {
                val b = buf[i].toInt() and 0xFF
                i++
                v = v or ((b and 0x7F).toLong() shl s)
                s += 7
                if (b and 0x80 == 0) break
            }
            return v
        }
        while (i < buf.size) {
            val tag = varint().toInt()
            val fn = tag ushr 3
            when (tag and 7) {
                0 -> out.getOrPut(fn) { ArrayList() }.add(varint())
                2 -> {
                    val len = varint().toInt()
                    if (len < 0 || i + len > buf.size) return out
                    out.getOrPut(fn) { ArrayList() }.add(buf.copyOfRange(i, i + len))
                    i += len
                }
                1 -> { if (i + 8 > buf.size) return out; i += 8 }
                5 -> { if (i + 4 > buf.size) return out; i += 4 }
                else -> return out
            }
        }
        return out
    }

    // --------------------------------------------------------------- report

    private fun report(
        head: String, added: Int, updated: Int, skipped: Int,
        extra: List<String> = emptyList()
    ): String {
        val lines = ArrayList<String>()
        lines.add(head)
        lines.add("Nuevos: $added. Actualizados: $updated.")
        if (skipped > 0) lines.add("Omitidos: $skipped.")
        lines.addAll(extra)
        return lines.joinToString("\n")
    }
}
