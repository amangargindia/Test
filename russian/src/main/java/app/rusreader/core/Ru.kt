package app.rusreader.core

/** Russian text: finding the words and comparing them. The same rules as rr_core.lua and lemma.js in Rus Reader. */
object Ru {
    class Token(val form: String, val start: Int, val end: Int)

    fun isLetter(c: Char) = c in 'А'..'я' || c == 'Ё' || c == 'ё'

    /** Every Russian word of [text]; a hyphenated word (кто-то) is one word. */
    fun tokenize(text: String): List<Token> {
        val out = ArrayList<Token>()
        var i = 0
        while (i < text.length) {
            if (!isLetter(text[i])) { i++; continue }
            var j = i
            while (true) {
                while (j < text.length && isLetter(text[j])) j++
                if (j + 1 < text.length && text[j] == '-' && isLetter(text[j + 1])) j++ else break
            }
            out += Token(text.substring(i, j), i, j)
            i = j
        }
        return out
    }

    /** Whether [text] is mostly Russian. */
    fun speaks(text: String): Boolean = text.count(Char::isLetter).let { n -> n > 0 && text.count(::isLetter) * 2 > n }

    /** Lower case, ё as е, no stress marks, trimmed. */
    fun norm(s: String?): String {
        if (s.isNullOrEmpty()) return ""
        val b = StringBuilder(s.length)
        for (c in s) when (c) {
            'Ё', 'ё' -> b.append('е')
            in 'А'..'Я' -> b.append(c + 32)
            in 'A'..'Z' -> b.append(c + 32)
            '\u0301' -> {}
            else -> b.append(c)
        }
        return b.trim().toString()
    }

    fun startsWithDash(s: String): Boolean = s.trimStart().firstOrNull().let { it == '-' || it == '\u2014' || it == '\u2013' }

    /** "Москва и Петербург|Moscow and St Petersburg" from the word sheet: the Russian and the English half. */
    fun example(s: String): Pair<String, String> = s.substringBefore('|').trim() to s.substringAfter('|', "").trim()
}
