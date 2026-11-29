package com.oscarvelz.lemma

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** One saved shortcut. kind: 0 = phrase, 1 = list (its items live in list_items). */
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
    var oUndo: Int = -1
)

class LemmaDb(ctx: Context) : SQLiteOpenHelper(ctx.applicationContext, "lemma.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE phrases(id INTEGER PRIMARY KEY AUTOINCREMENT, shortcut TEXT NOT NULL," +
                " phrase TEXT NOT NULL DEFAULT '', note TEXT NOT NULL DEFAULT '', kind INTEGER NOT NULL DEFAULT 0," +
                " o_smart INTEGER NOT NULL DEFAULT -1, o_space INTEGER NOT NULL DEFAULT -1," +
                " o_trigger INTEGER NOT NULL DEFAULT -1, o_instant INTEGER NOT NULL DEFAULT -1," +
                " o_within INTEGER NOT NULL DEFAULT -1, o_undo INTEGER NOT NULL DEFAULT -1)"
        )
        db.execSQL(
            "CREATE TABLE list_items(id INTEGER PRIMARY KEY AUTOINCREMENT, phrase_id INTEGER NOT NULL," +
                " text TEXT NOT NULL, sort INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL("CREATE INDEX idx_phrases_shortcut ON phrases(shortcut)")
        // First-run examples so the engine can be tried the minute it is on.
        insertSeed(db, "ty", "thank you")
        insertSeed(db, "sig", "Oscar Velasquez\nSubstance Abuse Counselor")
        insertSeed(db, "gm", "Good morning. How are you today?")
    }

    private fun insertSeed(db: SQLiteDatabase, shortcut: String, phrase: String) {
        val v = ContentValues()
        v.put("shortcut", shortcut); v.put("phrase", phrase)
        db.insert("phrases", null, v)
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {}

    private fun fromCursor(c: android.database.Cursor): Phrase {
        val p = Phrase()
        p.id = c.getLong(0); p.shortcut = c.getString(1); p.phrase = c.getString(2)
        p.note = c.getString(3); p.kind = c.getInt(4)
        p.oSmartCase = c.getInt(5); p.oAppendSpace = c.getInt(6); p.oTrigger = c.getInt(7)
        p.oInstant = c.getInt(8); p.oWithinWords = c.getInt(9); p.oUndo = c.getInt(10)
        return p
    }

    private val cols = arrayOf(
        "id", "shortcut", "phrase", "note", "kind",
        "o_smart", "o_space", "o_trigger", "o_instant", "o_within", "o_undo"
    )

    fun allPhrases(): List<Phrase> {
        val out = ArrayList<Phrase>()
        readableDatabase.query("phrases", cols, null, null, null, null, "shortcut COLLATE NOCASE").use { c ->
            while (c.moveToNext()) out.add(fromCursor(c))
        }
        return out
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
            "phrases", cols, "shortcut LIKE ? OR phrase LIKE ? OR note LIKE ?",
            arrayOf(q, q, q), null, null, "shortcut COLLATE NOCASE"
        ).use { c -> while (c.moveToNext()) out.add(fromCursor(c)) }
        return out
    }

    fun suggestionsFor(word: String, limit: Int): List<Phrase> {
        if (word.length < 2) return emptyList()
        val out = ArrayList<Phrase>()
        readableDatabase.query(
            "phrases", cols, "shortcut LIKE ? AND shortcut <> ? COLLATE NOCASE",
            arrayOf("$word%", word), null, null, "length(shortcut), shortcut COLLATE NOCASE", limit.toString()
        ).use { c -> while (c.moveToNext()) out.add(fromCursor(c)) }
        return out
    }

    fun save(p: Phrase): Long {
        val v = ContentValues()
        v.put("shortcut", p.shortcut); v.put("phrase", p.phrase); v.put("note", p.note); v.put("kind", p.kind)
        v.put("o_smart", p.oSmartCase); v.put("o_space", p.oAppendSpace); v.put("o_trigger", p.oTrigger)
        v.put("o_instant", p.oInstant); v.put("o_within", p.oWithinWords); v.put("o_undo", p.oUndo)
        val db = writableDatabase
        return if (p.id == 0L) db.insert("phrases", null, v)
        else { db.update("phrases", v, "id = ?", arrayOf(p.id.toString())); p.id }
    }

    fun delete(id: Long) {
        val db = writableDatabase
        db.delete("phrases", "id = ?", arrayOf(id.toString()))
        db.delete("list_items", "phrase_id = ?", arrayOf(id.toString()))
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
        db.delete("list_items", "phrase_id = ?", arrayOf(phraseId.toString()))
        items.forEachIndexed { i, text ->
            val v = ContentValues()
            v.put("phrase_id", phraseId); v.put("text", text); v.put("sort", i)
            db.insert("list_items", null, v)
        }
    }

    fun count(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM phrases", null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }
}
