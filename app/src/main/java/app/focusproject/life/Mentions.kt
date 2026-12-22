package app.focusproject.life

import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind

/**
 * People written with @ in any text. "@Asha Verma was here" is matched against the people the user has, longest name
 * first, so names with spaces work; "@Asha" alone finds Asha Verma when only one person has that first name. A name
 * nobody has yet ("@Ravi", "@Ravi_Kumar") is reported by [unknown] so it can become a person.
 */
object Mentions {
    data class Hit(val start: Int, val end: Int, val name: String, val person: LifeItem?)

    private fun part(c: Char) = c.isLetterOrDigit() || c == '_'
    private val word = Regex("[\\p{L}][\\p{L}\\p{N}_'-]*")

    /** Names each person answers to: the full name, and the first name when it is theirs alone. */
    private fun names(people: List<LifeItem>): List<Pair<String, LifeItem>> {
        val live = people.filter { it.kind == LifeKind.PERSON && it.title.isNotBlank() }
        val firsts = live.groupBy { it.title.trim().substringBefore(' ').lowercase() }
        return live.flatMap { p ->
            val full = p.title.trim(); val first = full.substringBefore(' ')
            listOfNotNull(full to p, (first to p).takeIf { first != full && firsts[first.lowercase()]?.size == 1 })
        }.sortedByDescending { it.first.length }
    }

    fun find(text: String, people: List<LifeItem>): List<Hit> {
        if ('@' !in text) return emptyList()
        val known = names(people); val out = ArrayList<Hit>()
        var i = text.indexOf('@')
        while (i >= 0) {
            var next = i + 1
            // An @ inside a word is an email address, not a person.
            if (i == 0 || !part(text[i - 1])) {
                val hit = known.firstOrNull { (n, _) ->
                    text.regionMatches(i + 1, n, 0, n.length, ignoreCase = true) && (i + 1 + n.length >= text.length || !part(text[i + 1 + n.length]))
                }
                if (hit != null) { out += Hit(i, i + 1 + hit.first.length, hit.second.title, hit.second); next = out.last().end }
                else word.matchAt(text, i + 1)?.let { m ->
                    val w = m.value.trimEnd('-', '\'', '_')
                    if (w.length >= 2) {
                        val name = w.replace('_', ' ')
                        val p = known.firstOrNull { it.first.equals(name, true) }?.second
                        out += Hit(i, i + 1 + w.length, p?.title ?: name, p); next = out.last().end
                    }
                }
            }
            i = if (next < text.length) text.indexOf('@', next) else -1
        }
        return out
    }

    /** Names written with @ that no person has. */
    fun unknown(text: String, people: List<LifeItem>): List<String> = find(text, people).filter { it.person == null }.map { it.name }.distinctBy { it.lowercase() }

    /** The mention being typed at [cursor]: where its @ is and what follows it so far. Null when none is. */
    fun typing(text: String, cursor: Int): Pair<Int, String>? {
        val c = cursor.coerceIn(0, text.length)
        val at = text.lastIndexOf('@', c - 1).takeIf { it >= 0 && c > 0 } ?: return null
        if (at > 0 && part(text[at - 1])) return null
        val q = text.substring(at + 1, c)
        // Names can hold a space or two; a new line, a stop or a third space ends the mention.
        if (q.length > 40 || q.count { it == ' ' } > 2 || q.any { !(part(it) || it == ' ' || it == '\'' || it == '-') } || q.startsWith(' ')) return null
        return at to q
    }

    /** People to offer for what has been typed after the @, best first. */
    fun suggest(query: String, people: List<LifeItem>, recent: List<String> = emptyList()): List<LifeItem> {
        val q = query.trim()
        val live = people.filter { it.kind == LifeKind.PERSON && it.title.isNotBlank() }
        val rank = recent.withIndex().associate { it.value to it.index }
        return live.filter { p -> q.isEmpty() || p.title.startsWith(q, true) || p.title.split(' ').any { it.startsWith(q, true) } }
            .sortedWith(compareBy({ !it.title.startsWith(q, true) }, { rank[it.id] ?: Int.MAX_VALUE }, { it.title.lowercase() }))
    }

    /** Puts [name] in place of the mention being typed. Returns the text and where the cursor goes. */
    fun complete(text: String, cursor: Int, name: String): Pair<String, Int> {
        val c = cursor.coerceIn(0, text.length)
        val (at, _) = typing(text, c) ?: return text to c
        val tail = text.substring(c)
        val put = "@$name" + if (tail.startsWith(" ")) "" else " "
        return text.substring(0, at) + put + tail to (at + put.length + if (tail.startsWith(" ")) 1 else 0)
    }

    /** Whether [text] is about [p]: "@Name", "@First", or the full name as a whole word. */
    fun about(p: LifeItem, text: String, people: List<LifeItem>): Boolean {
        if (text.isBlank()) return false
        if (find(text, people).any { it.person?.id == p.id }) return true
        val name = p.title.trim().takeIf { it.length > 1 } ?: return false
        return Regex("(?<![\\p{L}\\p{N}@])" + Regex.escape(name) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE).containsMatchIn(text)
    }

    /** Text a person can be written in, for each kind of Life item. */
    fun textOf(i: LifeItem): String = when (i.kind) {
        LifeKind.PASSWORD, LifeKind.INSIGHT, LifeKind.BIN, LifeKind.PERSON, LifeKind.DOC -> ""
        else -> i.title + "\n" + i.body
    }
}
