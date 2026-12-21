package com.oscarvelz.lemma

import org.json.JSONObject

/**
 * The automatic sorter. Two sources of knowledge: a seed of generic
 * keyword profiles, distilled from the families of the owner's own
 * book (no private text, only the shapes), and a learned model the
 * app builds on the device from every category the owner assigns or
 * confirms, so the sorter keeps learning his hand after the seed.
 *
 * A manual category is law: the sorter only ever touches records
 * that have none, and only when one category clearly wins.
 */
object AutoSort {

    private val SEED: Map<String, List<String>> = mapOf(
        "Prompts · Writing" to listOf(
            "write this better", "say this better", "express the same", "expresar lo mismo",
            "mejores palabras", "better words", "diary entry", "skilled writer", "storyteller",
            "como escritor", "escritor hábil", "write a document", "essay on"
        ),
        "Prompts · Correction" to listOf(
            "grammar", "gramática", "spelling", "ortografía", "proofread", "misspelling",
            "corrija", "fallacies", "falacias", "correct only", "correct and improve",
            "correct punctuation", "check the logic", "lógica de mi"
        ),
        "Prompts · Analysis" to listOf(
            "rank ", "cite only", "cite relevant", "dissect", "divide this content",
            "divide the data", "pivotal ideas", "in-depth analysis", "debate",
            "interpretations", "arguments found", "extract the most powerful arguments"
        ),
        "Prompts · Questions" to listOf(
            "q/a", "cloze", "questions", "preguntas", "deep questions"
        ),
        "Prompts · Mnemonics" to listOf("mnemonic", "mnemotec"),
        "Prompts · Follow-ups" to listOf(
            "are you sure", "did you follow", "continue from", "reset conversation",
            "do not paraphrase", "you left the task", "reassess", "keep in mind"
        ),
        "Prompts · Language" to listOf(
            "translat", "traduc", "synonym", "antonym", "sinónim", "sinonim",
            "verb tenses", "tiempos verbales", "spanish equivalent", "morphology",
            "morfolog", "linguist", "analyse the following word", "analyze the following word"
        ),
        "Prompts · Images" to listOf(
            "replicate", "image resolution", "elevate the image", "selfie", "watch band",
            "extract the woman", "extract the man", "swap it", "swap this", "pose like",
            "outfit", "masterpiece, best quality"
        ),
        "Prompts · Research" to listOf(
            "fact check", "find me", "search online", "deep search", "universities", "ph.d"
        ),
        "Anki & HTML" to listOf(
            "<small", "<span", "<font", "<fc:", "<mark", "<sub", "<sup",
            "[c::", "[c1::", "[c2::", "^_", "❁", "➢ chapter", "• &&"
        ),
        "Selling" to listOf(
            "marketplace", "still available", "read all the information",
            "lea toda la información", "listing", "zelle"
        )
    )

    private val UUID_FILE = Regex(
        "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png|webp)$",
        RegexOption.IGNORE_CASE
    )

    private val STOP = setOf(
        "this", "that", "with", "from", "your", "yours", "para", "como", "este", "esta",
        "esto", "una", "los", "las", "del", "por", "con", "text", "texto", "following",
        "provide", "using", "used", "make", "made", "will", "would", "should", "there",
        "their", "them", "then", "than", "into", "about", "sobre", "todo", "toda"
    )

    fun wordsOf(text: String): List<String> =
        Regex("[a-záéíóúñü]{4,}")
            .findAll(text.lowercase())
            .map { it.value }
            .filter { it !in STOP }
            .distinct()
            .toList()

    /** The learned model: category -> (word -> times seen with it). */
    fun model(prefs: Prefs): Map<String, Map<String, Int>> {
        val raw = prefs.autoSortModel
        if (raw.isEmpty()) return emptyMap()
        return try {
            val root = JSONObject(raw)
            val out = HashMap<String, Map<String, Int>>()
            val cats = root.keys()
            while (cats.hasNext()) {
                val cat = cats.next()
                val words = root.getJSONObject(cat)
                val m = HashMap<String, Int>()
                val ks = words.keys()
                while (ks.hasNext()) {
                    val w = ks.next()
                    m[w] = words.optInt(w, 0)
                }
                out[cat] = m
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun store(prefs: Prefs, model: Map<String, Map<String, Int>>) {
        val root = JSONObject()
        for ((cat, words) in model) {
            val o = JSONObject()
            // Only the strongest words are kept, so the model stays lean.
            for ((w, c) in words.entries.sortedByDescending { it.value }.take(300)) o.put(w, c)
            root.put(cat, o)
        }
        prefs.autoSortModel = root.toString()
    }

    /** Learn one categorized record's words. */
    fun learn(prefs: Prefs, category: String, text: String) {
        if (category.isEmpty()) return
        val m = model(prefs).toMutableMap()
        val words = (m[category] ?: emptyMap()).toMutableMap()
        for (w in wordsOf(text)) words[w] = (words[w] ?: 0) + 1
        m[category] = words
        store(prefs, m)
    }

    /** Rebuild the learned model from the whole categorized library. */
    fun teachFromLibrary(prefs: Prefs, db: LemmaDb) {
        val m = HashMap<String, MutableMap<String, Int>>()
        for (p in db.allPhrases()) {
            if (p.category.isEmpty() || p.kind == 2 || p.kind == 3) continue
            val text = if (p.kind == 1) db.listItems(p.id).joinToString(" ") else p.phrase
            val words = m.getOrPut(p.category) { HashMap() }
            for (w in wordsOf(text)) words[w] = (words[w] ?: 0) + 1
        }
        store(prefs, m)
    }

    /**
     * The sorter's verdict for one record, or null when nothing wins
     * clearly. Kind and shape rules first, then keyword scoring from
     * the seed and the learned model together.
     */
    fun classify(prefs: Prefs, shortcut: String, text: String, kind: Int): String? {
        if (kind == 2) return "Actions"
        if (kind == 3) return "Images"
        val t = text.trim()
        if (UUID_FILE.matches(t)) return "Images"
        val low = t.lowercase()
        val letters = low.replace(Regex("[^a-záéíóúñü]"), "")
        if (t.length <= 14 && letters.length <= 3) return "Symbols & emoji"
        val scores = HashMap<String, Int>()
        fun add(cat: String, pts: Int) {
            scores[cat] = (scores[cat] ?: 0) + pts
        }
        for ((cat, keys) in SEED) {
            for (k in keys) if (low.contains(k)) add(cat, if (k.length >= 8) 3 else 2)
        }
        for ((cat, words) in model(prefs)) {
            for ((w, c) in words) if (c >= 2 && low.contains(w)) add(cat, 1)
        }
        val best = scores.entries.maxByOrNull { it.value } ?: return null
        val second = scores.entries.filter { it.key != best.key }.maxOfOrNull { it.value } ?: 0
        return if (best.value >= 3 && best.value > second) best.key else null
    }

    /**
     * Sort every record that has no category. Returns (sorted, left).
     * Records the owner placed by hand are never touched.
     */
    fun sortLibrary(prefs: Prefs, db: LemmaDb): Pair<Int, Int> {
        teachFromLibrary(prefs, db)
        var sorted = 0
        var left = 0
        for (p in db.allPhrases()) {
            if (p.category.isNotEmpty()) continue
            val text = if (p.kind == 1) db.listItems(p.id).joinToString(" ") else p.phrase
            val cat = classify(prefs, p.shortcut, text, p.kind)
            if (cat != null) {
                p.category = cat
                db.save(p)
                sorted++
            } else {
                left++
            }
        }
        return Pair(sorted, left)
    }
}
