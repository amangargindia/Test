package app.focusproject.tts

/**
 * Turns text into pieces to speak, each with the pause that should follow it, so reading sounds like a person
 * reading and not one long breath:
 *  - a paragraph or heading ends with a long pause, a line (a list item) with a medium one, a sentence with a short one;
 *  - lines without end punctuation (headings, list items) get a full stop, so the voice falls at the end;
 *  - sentences are split at real sentence ends only, not after "Dr.", "e.g.", "3." in "3.5" or initials;
 *  - very long sentences are split at a semicolon, colon or dash, never mid-phrase;
 *  - symbols are said as words ("&" as "and", "%" as "percent", "e.g." as "for example") in English.
 * Both voices use it: the natural voice makes each piece on its own and plays the pause as silence; the phone
 * voice gets each piece as an utterance followed by a silent one.
 */
object Prosody {
    data class Piece(val text: String, val pauseMs: Int)

    const val SENTENCE_MS = 260
    const val LINE_MS = 420
    const val PARAGRAPH_MS = 700
    const val CLAUSE_MS = 160
    private const val LONG = 180

    /** Pieces of [text]; blank lines are paragraph breaks, single line breaks are line breaks. */
    fun pieces(text: String, lang: String = "en"): List<Piece> {
        val out = mutableListOf<Piece>()
        val paragraphs = text.replace("\r", "").split(Regex("\n\\s*\n")).map { it.trim() }.filter { it.isNotEmpty() }
        paragraphs.forEachIndexed { pi, para ->
            val lines = para.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
            lines.forEachIndexed { li, line ->
                val clean = finish(normalize(line, lang))
                if (clean.isEmpty()) return@forEachIndexed
                val sentences = sentences(clean).flatMap { splitLong(it) }
                sentences.forEachIndexed { si, (s, clause) ->
                    val pause = when {
                        si < sentences.lastIndex -> if (clause) CLAUSE_MS else SENTENCE_MS
                        li < lines.lastIndex -> LINE_MS
                        pi < paragraphs.lastIndex -> PARAGRAPH_MS
                        else -> 0
                    }
                    out += Piece(s, pause)
                }
            }
        }
        return out
    }

    /** Adds a full stop to a line that ends without punctuation, so the voice falls at its end. */
    fun finish(line: String): String {
        val t = line.trim()
        if (t.isEmpty()) return t
        return if (t.last().isLetterOrDigit() || t.last() == ')' || t.last() == '"' && t.dropLast(1).lastOrNull()?.isLetterOrDigit() == true) "$t." else t
    }

    private val abbreviations = setOf(
        "mr", "mrs", "ms", "dr", "prof", "sr", "jr", "st", "vs", "etc", "e.g", "i.e", "eg", "ie", "no", "fig", "approx",
        "ch", "sec", "vol", "pp", "p", "ca", "cf", "al", "inc", "ltd", "co", "mt", "dept", "est",
    )

    /** Splits at sentence ends: ". ", "! ", "? " or "..." followed by a new sentence; not after abbreviations or initials. */
    fun sentences(text: String): List<String> {
        val out = mutableListOf<String>()
        var start = 0
        val m = Regex("""([.!?…]+)(["')\]]*)\s+""").findAll(text)
        for (r in m) {
            val end = r.range.last + 1
            val before = text.substring(start, r.range.first)
            val word = before.substringAfterLast(' ').trimStart('(', '"', '\'').lowercase()
            val next = text.getOrNull(end)
            val dot = r.groupValues[1] == "."
            val isAbbrev = dot && (word in abbreviations || (word.length == 1 && word[0].isLetter()))
            if (isAbbrev || (next != null && next.isLowerCase())) continue
            out += text.substring(start, end).trim()
            start = end
        }
        if (start < text.length) text.substring(start).trim().takeIf { it.isNotEmpty() }?.let { out += it }
        return out
    }

    /** A sentence longer than [LONG] characters is split at "; ", ": " or " - " nearest its middle (second = clause pause). */
    private fun splitLong(s: String): List<Pair<String, Boolean>> {
        if (s.length <= LONG) return listOf(s to false)
        val cuts = Regex("""[;:]\s|\s[-–—]\s""").findAll(s).map { it.range.first + 1 }.toList()
        val mid = s.length / 2
        val at = cuts.minByOrNull { kotlin.math.abs(it - mid) } ?: return listOf(s to false)
        val a = s.substring(0, at).trim().trimEnd('-', '–', '—').trim()
        val b = s.substring(at).trim().trimStart('-', '–', '—').trim()
        if (a.length < 20 || b.length < 20) return listOf(s to false)
        return splitLong(a).map { it.first to true } + splitLong(b)
    }

    /** Symbols and shorthand said as words. Word expansions are English only; other languages keep their text. */
    fun normalize(line: String, lang: String = "en"): String {
        var s = line
        s = s.replace(Regex("""\s*(->|→|=>)\s*"""), if (lang == "en") " to " else ", ")
        s = s.replace(Regex("""\s+[–—]\s+|\s+--\s+"""), ", ")
        s = s.replace(Regex("""\s*\(([^()]{1,80})\)\s*"""), ", $1, ")           // asides are said as asides
        s = s.replace(Regex("""\s*…\s*|\.{3,}"""), "... ")
        if (lang == "en") {
            s = s.replace(Regex("""\be\.g\.,?""", RegexOption.IGNORE_CASE), "for example,")
            s = s.replace(Regex("""\bi\.e\.,?""", RegexOption.IGNORE_CASE), "that is,")
            s = s.replace(Regex("""\betc\.(?=\s+\p{Lu})"""), "et cetera.")
            s = s.replace(Regex("""\betc\.?"""), "et cetera")
            s = s.replace(Regex("""\bvs\.?\s""", RegexOption.IGNORE_CASE), "versus ")
            s = s.replace(Regex("""\s*&\s*"""), " and ")
            s = s.replace(Regex("""(\d)\s*%"""), "$1 percent")
            s = s.replace(Regex("""(\d)\s*°C\b"""), "$1 degrees Celsius")
            s = s.replace(Regex("""\s*\+\s*(?=\d)"""), " plus ")
            s = s.replace(Regex("""(\d)\s*=\s*(\d)"""), "$1 equals $2")
        }
        s = s.replace(Regex("""\s*,\s*,+"""), ",").replace(Regex("""\s+([,.;:!?])"""), "$1")
        s = s.replace(Regex("""^[,\s]+"""), "").replace(Regex("""\s{2,}"""), " ").trim()
        return s.replace(Regex(""",\s*([.!?])$"""), "$1").trimEnd(',').trim()
    }
}
