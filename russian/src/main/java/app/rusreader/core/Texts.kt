package app.rusreader.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Finds the dictionary word of any form with Rus Reader's own form index (every form of every word in the sheet, made with
 * pymorphy3). The index is read through once per question and not kept in memory.
 */
class Forms(private val open: () -> InputStream) {
    private fun lines(use: (word: String, forms: String) -> Unit) = GZIPInputStream(open()).bufferedReader().useLines { l ->
        l.forEach { s -> val t = s.indexOf('\t'); if (t > 0) use(s.substring(0, t), s.substring(t + 1)) }
    }

    /** Each of [wanted] (normalised) that is a form of a word in the sheet, with those words. */
    fun find(wanted: Set<String>): Map<String, List<String>> {
        val out = HashMap<String, MutableList<String>>()
        if (wanted.isEmpty()) return out
        lines { word, forms ->
            val key = Ru.norm(word)
            fun hit(f: String) { if (f in wanted) out.getOrPut(f) { ArrayList(2) }.let { if (key !in it) it += key } }
            hit(key); forms.splitToSequence(' ').forEach(::hit)
        }
        return out
    }

    /** All forms of the given dictionary words. */
    fun of(words: Set<String>): Map<String, List<String>> {
        val out = HashMap<String, List<String>>()
        lines { word, forms -> val key = Ru.norm(word); if (key in words) out[key] = (out[key].orEmpty() + key + forms.split(' ')).filter { it.isNotBlank() }.distinct() }
        return out
    }
}

/** Makes stories out of texts the story job did not prepare: a text of your own, or one from the old history. */
class TextMaker(private val core: Core, private val forms: Forms) {
    /** The word table of [sentences]: each form with its dictionary words, a word in use first, then the more frequent. */
    private fun table(sentences: List<String>): Pair<Map<String, List<String>>, Set<String>> {
        val seen = HashSet<String>(); val capital = HashSet<String>(); val small = HashSet<String>()
        for (s in sentences) Ru.tokenize(s).forEachIndexed { i, t ->
            val f = Ru.norm(t.form); seen += f
            // A capital letter inside a sentence (and not after an opening quote or dash) points to a name.
            if (t.form[0].isUpperCase()) { if (i > 0 && s.substring(0, t.start).trimEnd().lastOrNull()?.let { it.isLetterOrDigit() || it == ',' } == true) capital += f } else small += f
        }
        val found = forms.find(seen)
        val table = HashMap<String, List<String>>(); val names = HashSet<String>()
        for (f in seen) {
            val l = (found[f].orEmpty() + listOfNotNull(core.words.forms[f], f.takeIf { core.row(f) != null })).distinct()
                .sortedWith(compareBy({ if (it == f && core.row(it) != null) 0 else 1 }, { if (core.status(it) == Status.NEW) 1 else 0 }, { core.row(it)?.rank ?: 999_999 }))
            if (l.isNotEmpty()) table[f] = l else if (f in capital && f !in small) names += f
        }
        return table to names
    }

    /** The dictionary word of one form met outside the stories; the form itself when it is not known. */
    fun lemma(form: String): String = Ru.norm(form).let { f -> table(listOf(f)).first[f]?.firstOrNull() ?: f }

    private fun build(id: String, title: String, created: String, s: List<JsonObject>, sum: List<String>, breaks: List<Int>): JsonObject {
        val (table, names) = table(s.map { it["ru"].str.orEmpty() })
        return jsonOf("id" to id, "title" to title, "createdAt" to created, "s" to s, "f" to JsonObject(table.mapValues { prim(it.value) }), "n" to names.toList(), "g" to JsonObject(emptyMap()), "sum" to sum,
            "p" to breaks.takeIf { it.isNotEmpty() }?.let { b -> JsonArray(b.map { JsonPrimitive(it) }) })
    }

    fun own(id: String, title: String, text: String, created: String): JsonObject {
        val s = ArrayList<JsonObject>(); val breaks = ArrayList<Int>()
        for (para in text.replace("\r", "").split('\n').map { it.trim() }.filter { it.isNotEmpty() }) { breaks += s.size; split(para).forEach { s += jsonOf("ru" to it, "en" to "", "gr" to "") } }
        val name = title.trim().ifEmpty { text.trim().lineSequence().first().let { l -> if (l.length <= 60) l else Ru.tokenize(l).take(5).lastOrNull()?.let { l.take(it.end) } ?: l.take(40) } }
        return build(id, name, created, s, emptyList(), breaks)
    }

    /** A row of the cloud's story history, or null when it has no text. */
    fun past(row: JsonObject): JsonObject? {
        val s = row["blocks"].arr.orEmpty().mapNotNull { b -> b.obj?.let { jsonOf("ru" to plain(it["ru"].str), "en" to it["en"].str.orEmpty(), "gr" to it["gr"].str.orEmpty()) } }.filter { !it["ru"].str.isNullOrBlank() }
        val id = row["client_id"].str?.takeIf { it.isNotEmpty() } ?: row["id"].num?.toLong()?.toString() ?: return null
        if (s.isEmpty()) return null
        return build(Story.PAST + id, plain(row["title"].str).ifBlank { "Story" }, Days.ms(row["created_at"].str)?.let { Days.iso(it) } ?: row["created_at"].str.orEmpty(), s, row["grammar_summary"].arr.orEmpty().mapNotNull { it.str }, emptyList())
    }

    companion object {
        /** The story job marks target words with [[ ]]. */
        fun plain(s: String?) = s.orEmpty().replace("[[", "").replace("]]", "").trim()

        private val end = Regex("""[.!?…]+[»"”)]*(?=\s+[—–\-«"“(А-ЯЁA-Z0-9])""")
        private val short = Regex("""(?:^|[\s(])(?:[А-ЯЁA-Z]|т|г|гг|ул|им|др|пр|стр|руб|тыс|млн|см|см|напр|проф)\.$""")

        /** The sentences of a paragraph. Initials and common abbreviations do not end one. */
        fun split(para: String): List<String> {
            val out = ArrayList<String>(); var from = 0
            for (m in end.findAll(para)) {
                val cut = m.range.last + 1
                if (m.value == "." && short.containsMatchIn(para.substring(from, cut))) continue
                out += para.substring(from, cut).trim(); from = cut
            }
            out += para.substring(from).trim()
            return out.filter { it.isNotEmpty() }
        }
    }
}
