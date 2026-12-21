package com.oscarvelz.lemma

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** One saved shortcut. kind: 0 = phrase, 1 = list (its items live in list_items), 2 = action (its steps are encoded in the phrase text, see Actions), 3 = image (the phrase text holds the image's file name in the app's private storage, see Images). */
data class Phrase(
    var id: Long = 0,
    var shortcut: String = "",
    var phrase: String = "",
    var note: String = "",
    var kind: Int = 0,
    // Per-phrase overrides: -1 = follow the global setting, 0 = off, 1 = on.
    var oSmartCase: Int = -1,
    var oAppendSpace: Int = -1,
    var oTrigger: Int = -1,
    var oInstant: Int = -1,
    var oWithinWords: Int = -1,
    var oUndo: Int = -1,
    // Organisation and use: pinned phrases lead every list; the counters let
    // the assistant put the phrases Oscar actually uses first.
    var pinned: Int = 0,
    var useCount: Long = 0,
    var lastUsed: Long = 0,
    // The user's own filing: one category name per shortcut, empty = none.
    var category: String = ""
)

class LemmaDb(ctx: Context) : SQLiteOpenHelper(ctx.applicationContext, "lemma.db", null, 3) {

    // Every write bumps the version counter in Prefs, so the engine's
    // in-memory copy of the book knows when to reload.
    private val prefs = Prefs(ctx.applicationContext)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE phrases(id INTEGER PRIMARY KEY AUTOINCREMENT, shortcut TEXT NOT NULL," +
                " phrase TEXT NOT NULL DEFAULT '', note TEXT NOT NULL DEFAULT '', kind INTEGER NOT NULL DEFAULT 0," +
                " o_smart INTEGER NOT NULL DEFAULT -1, o_space INTEGER NOT NULL DEFAULT -1," +
                " o_trigger INTEGER NOT NULL DEFAULT -1, o_instant INTEGER NOT NULL DEFAULT -1," +
                " o_within INTEGER NOT NULL DEFAULT -1, o_undo INTEGER NOT NULL DEFAULT -1," +
                " pinned INTEGER NOT NULL DEFAULT 0, use_count INTEGER NOT NULL DEFAULT 0," +
                " last_used INTEGER NOT NULL DEFAULT 0, category TEXT NOT NULL DEFAULT '')"
        )
        db.execSQL(
            "CREATE TABLE list_items(id INTEGER PRIMARY KEY AUTOINCREMENT, phrase_id INTEGER NOT NULL," +
                " text TEXT NOT NULL, sort INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL("CREATE INDEX idx_phrases_shortcut ON phrases(shortcut)")
        // First-run examples so the engine can be tried the minute it is on.
        // Neutral placeholders: a fresh install must never open holding a
        // real person's name as a "sample".
        insertSeed(db, "ty", "thank you", "")
        insertSeed(db, "sig", "Your Name\nYour role", "Example signature. Edit it with your own name.")
        insertSeed(db, "gm", "Good morning. How are you today?", "")
    }

    private fun insertSeed(db: SQLiteDatabase, shortcut: String, phrase: String, note: String) {
        val v = ContentValues()
        v.put("shortcut", shortcut); v.put("phrase", phrase); v.put("note", note)
        db.insert("phrases", null, v)
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        if (old < 2) {
            db.execSQL("ALTER TABLE phrases ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE phrases ADD COLUMN use_count INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE phrases ADD COLUMN last_used INTEGER NOT NULL DEFAULT 0")
        }
        if (old < 3) {
            db.execSQL("ALTER TABLE phrases ADD COLUMN category TEXT NOT NULL DEFAULT ''")
        }
    }

    private fun fromCursor(c: android.database.Cursor): Phrase {
        val p = Phrase()
        p.id = c.getLong(0); p.shortcut = c.getString(1); p.phrase = c.getString(2)
        p.note = c.getString(3); p.kind = c.getInt(4)
        p.oSmartCase = c.getInt(5); p.oAppendSpace = c.getInt(6); p.oTrigger = c.getInt(7)
        p.oInstant = c.getInt(8); p.oWithinWords = c.getInt(9); p.oUndo = c.getInt(10)
        p.pinned = c.getInt(11); p.useCount = c.getLong(12); p.lastUsed = c.getLong(13)
        p.category = c.getString(14) ?: ""
        return p
    }

    private val cols = arrayOf(
        "id", "shortcut", "phrase", "note", "kind",
        "o_smart", "o_space", "o_trigger", "o_instant", "o_within", "o_undo",
        "pinned", "use_count", "last_used", "category"
    )

    private val listOrder = "pinned DESC, use_count DESC, last_used DESC, shortcut COLLATE NOCASE"

    fun allPhrases(): List<Phrase> {
        val out = ArrayList<Phrase>()
        readableDatabase.query("phrases", cols, null, null, null, null, listOrder).use { c ->
            while (c.moveToNext()) out.add(fromCursor(c))
        }
        return out
    }

    fun getById(id: Long): Phrase? {
        readableDatabase.query("phrases", cols, "id = ?", arrayOf(id.toString()), null, null, null).use { c ->
            return if (c.moveToFirst()) fromCursor(c) else null
        }
    }

    fun findByShortcut(shortcut: String): Phrase? {
        readableDatabase.query(
            "phrases", cols, "shortcut = ? COLLATE NOCASE", arrayOf(shortcut), null, null, null
        ).use { c -> return if (c.moveToFirst()) fromCursor(c) else null }
    }

    fun search(query: String): List<Phrase> {
        val q = "%$query%"
        val out = ArrayList<Phrase>()
        readableDatabase.query(
            "phrases", cols, "shortcut LIKE ? OR phrase LIKE ? OR note LIKE ? OR category LIKE ?",
            arrayOf(q, q, q, q), null, null, listOrder
        ).use { c -> while (c.moveToNext()) out.add(fromCursor(c)) }
        // The hint promises what the eye sees: a list is found by the text
        // of its items, and an action by the names of its steps, not by
        // the storage encoding of either.
        val seen = out.map { it.id }.toHashSet()
        val needle = query.lowercase()
        for (p in allPhrases()) {
            if (p.id in seen) continue
            val hit = when (p.kind) {
                1 -> listItems(p.id).any { it.lowercase().contains(needle) }
                2 -> Actions.decode(p.phrase).any {
                    Actions.describe(it).lowercase().contains(needle)
                }
                else -> false
            }
            if (hit) { out.add(p); seen.add(p.id) }
        }
        return out
    }

    /**
     * Near shortcuts, ranked: starts with what was typed first, then contains
     * it, then the typed letters appear in order inside the shortcut. The old
     * prefix-only search missed most near misses.
     */
    fun suggestionsFor(word: String, limit: Int): List<Phrase> {
        if (word.length < 2) return emptyList()
        val w = word.lowercase()
        fun isSubsequence(needle: String, hay: String): Boolean {
            var i = 0
            for (ch in hay) if (i < needle.length && ch == needle[i]) i++
            return i == needle.length
        }
        return allPhrases()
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

    fun save(p: Phrase): Long {
        val v = ContentValues()
        v.put("shortcut", p.shortcut); v.put("phrase", p.phrase); v.put("note", p.note); v.put("kind", p.kind)
        v.put("o_smart", p.oSmartCase); v.put("o_space", p.oAppendSpace); v.put("o_trigger", p.oTrigger)
        v.put("o_instant", p.oInstant); v.put("o_within", p.oWithinWords); v.put("o_undo", p.oUndo)
        v.put("pinned", p.pinned); v.put("category", p.category)
        val db = writableDatabase
        val id = if (p.id == 0L) {
            // The counters belong to a new record only. On update they are
            // markUsed's alone: an editor saving its load-time copy used to
            // rewind the live counters of a phrase expanded while editing.
            v.put("use_count", p.useCount); v.put("last_used", p.lastUsed)
            db.insert("phrases", null, v)
        } else {
            db.update("phrases", v, "id = ?", arrayOf(p.id.toString())); p.id
        }
        prefs.bumpDbVersion()
        return id
    }

    /** A phrase and its list items, written as one fact or not at all. */
    fun saveWithItems(p: Phrase, items: List<String>?): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val id = save(p)
            if (items != null) setListItems(id, items)
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    /** Count one real use, so the lists can put the living phrases first. */
    fun markUsed(id: Long) {
        if (id <= 0) return
        val db = writableDatabase
        db.execSQL(
            "UPDATE phrases SET use_count = use_count + 1, last_used = ? WHERE id = ?",
            arrayOf<Any>(System.currentTimeMillis(), id)
        )
        prefs.bumpDbVersion()
    }

    fun delete(id: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("phrases", "id = ?", arrayOf(id.toString()))
            db.delete("list_items", "phrase_id = ?", arrayOf(id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        prefs.bumpDbVersion()
    }

    /** The whole book, for the Remove-all door: both tables, one transaction. */
    fun deleteAll() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("list_items", null, null)
            db.delete("phrases", null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        prefs.bumpDbVersion()
    }

    /** Item counts for every list at once: one query, not one per row. */
    fun listItemCounts(): Map<Long, Int> {
        val out = HashMap<Long, Int>()
        readableDatabase.rawQuery(
            "SELECT phrase_id, COUNT(*) FROM list_items GROUP BY phrase_id", null
        ).use { c -> while (c.moveToNext()) out[c.getLong(0)] = c.getInt(1) }
        return out
    }

    /** The first item of every list at once, for the Home rows. */
    fun listFirstItems(): Map<Long, String> {
        val out = HashMap<Long, String>()
        readableDatabase.rawQuery(
            "SELECT phrase_id, text FROM list_items WHERE (phrase_id, sort) IN " +
                "(SELECT phrase_id, MIN(sort) FROM list_items GROUP BY phrase_id)", null
        ).use { c -> while (c.moveToNext()) out[c.getLong(0)] = c.getString(1) }
        return out
    }

    fun listItems(phraseId: Long): List<String> {
        val out = ArrayList<String>()
        readableDatabase.query(
            "list_items", arrayOf("text"), "phrase_id = ?", arrayOf(phraseId.toString()),
            null, null, "sort, id"
        ).use { c -> while (c.moveToNext()) out.add(c.getString(0)) }
        return out
    }

    fun setListItems(phraseId: Long, items: List<String>) {
        val db = writableDatabase
        val ownTx = !db.inTransaction()
        if (ownTx) db.beginTransaction()
        try {
            db.delete("list_items", "phrase_id = ?", arrayOf(phraseId.toString()))
            items.forEachIndexed { i, text ->
                val v = ContentValues()
                v.put("phrase_id", phraseId); v.put("text", text); v.put("sort", i)
                db.insert("list_items", null, v)
            }
            if (ownTx) db.setTransactionSuccessful()
        } finally {
            if (ownTx) db.endTransaction()
        }
        prefs.bumpDbVersion()
    }

    /** The category names in use, in the user's own spelling, A to Z. */
    fun categories(): List<String> {
        val out = ArrayList<String>()
        readableDatabase.rawQuery(
            "SELECT DISTINCT category FROM phrases WHERE category <> '' ORDER BY category COLLATE NOCASE", null
        ).use { c -> while (c.moveToNext()) out.add(c.getString(0)) }
        return out
    }

    fun count(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM phrases", null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }
}
