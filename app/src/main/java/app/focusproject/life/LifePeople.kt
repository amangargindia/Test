package app.focusproject.life

import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Note
import app.focusproject.data.TaskItem

/** @mentions of people: finding them in text, suggesting names while typing, and gathering a person's page. */
object LifePeople {
    /** One "@Name" in a text. [person] is null when nobody has that name yet. */
    data class Mention(val start: Int, val end: Int, val name: String, val person: LifeItem?)

    private fun wordChar(c: Char) = c.isLetterOrDigit() || c == '_'
    private val token = Regex("\\p{L}[\\p{L}\\p{N}_'-]*")

    fun people(items: List<LifeItem>): List<LifeItem> = items.filter { it.kind == LifeKind.PERSON && it.title.isNotBlank() }

    /**
     * Every @mention. The longest full name wins ("@Asha Rao" before "@Asha"); a first name alone also counts when
     * only one person has it. An @ inside a word (an e-mail address) is not a mention.
     */
    fun find(text: String, people: List<LifeItem>): List<Mention> {
        if ('@' !in text) return emptyList()
        val byLength = people.filter { it.title.isNotBlank() }.sortedByDescending { it.title.trim().length }
        val out = mutableListOf<Mention>()
        var i = text.indexOf('@')
        while (i >= 0) {
            var next = i + 1
            if (i == 0 || !wordChar(text[i - 1])) {
                val full = byLength.firstOrNull { p -> val n = p.title.trim(); text.startsWith(n, i + 1, true) && (i + 1 + n.length >= text.length || !wordChar(text[i + 1 + n.length])) }
                if (full != null) { next = i + 1 + full.title.trim().length; out += Mention(i, next, full.title.trim(), full) }
                else token.matchAt(text, i + 1)?.let { m ->
                    val name = m.value.trimEnd('-', '\'')
                    val named = byLength.filter { firstName(it).equals(name, true) || it.title.replace(" ", "").equals(name.replace("_", ""), true) }
                    next = i + 1 + name.length
                    out += Mention(i, next, name.replace('_', ' '), named.singleOrNull())
                }
            }
            i = text.indexOf('@', next)
        }
        return out
    }

    /** The text with every @mention of [p] written with their new name. [people] still has the old one. */
    fun rename(text: String, p: LifeItem, name: String, people: List<LifeItem>): String {
        val hits = find(text, people).filter { it.person?.id == p.id }
        return hits.foldRight(text) { m, s -> s.substring(0, m.start) + "@" + name.trim() + s.substring(m.end) }
    }

    /** The same for the person field of a payment, which holds one name or several. */
    fun renameField(field: String, p: LifeItem, name: String, people: List<LifeItem>): String =
        field.split(Regex("(?<=[,&;])|(?=[,&;])")).joinToString("") { part ->
            val n = part.trim().removePrefix("@")
            val theirs = n.isNotEmpty() && (n.equals(p.title.trim(), true) || (n.equals(firstName(p), true) && people.count { firstName(it).equals(n, true) } == 1))
            if (theirs) part.takeWhile { it == ' ' } + name.trim() + part.takeLastWhile { it == ' ' } else part
        }

    fun firstName(p: LifeItem) = p.title.trim().substringBefore(' ')

    /** Names written with @ that belong to nobody yet. */
    fun unknown(text: String, people: List<LifeItem>): List<String> = find(text, people).filter { it.person == null }.map { it.name }.distinctBy { it.lowercase() }

    // ---- while typing ----

    /** The @word the cursor is in: where its @ is, and what is typed after it. Null when there is none. */
    data class Typing(val at: Int, val query: String)

    fun typing(text: String, cursor: Int, people: List<LifeItem>): Typing? {
        val c = cursor.coerceIn(0, text.length)
        val at = text.lastIndexOf('@', c - 1).takeIf { it >= 0 && c - it <= 41 } ?: return null
        if (at > 0 && wordChar(text[at - 1])) return null
        val q = text.substring(at + 1, c)
        if (q.any { it == '\n' } || q.startsWith(" ")) return null
        if (q.isNotEmpty() && !q.first().isLetter()) return null
        // After a space it is only still a name when a longer name goes on that way.
        if (' ' in q && people.none { it.title.trim().startsWith(q, true) && !it.title.trim().equals(q.trim(), true) }) return null
        if (q.any { !it.isLetterOrDigit() && it != ' ' && it != '-' && it != '\'' && it != '_' && it != '.' }) return null
        return Typing(at, q)
    }

    /** The same for the name of a thing, which may have spaces and other signs in it: up to four words after the @, on one line. */
    fun typingLong(text: String, cursor: Int): Typing? {
        val c = cursor.coerceIn(0, text.length); val at = text.lastIndexOf('@', c - 1).takeIf { it >= 0 && c - it <= 41 } ?: return null
        if (at > 0 && wordChar(text[at - 1])) return null
        val q = text.substring(at + 1, c)
        if (q.isEmpty() || q.startsWith(" ") || q.endsWith("  ") || '\n' in q || ']' in q || q.count { it == ' ' } > 3 || !q.first().isLetterOrDigit()) return null
        return Typing(at, q)
    }

    /** People whose name (or any part of it) starts with what is typed; for a bare @, the most recently used first. */
    fun suggest(t: Typing, people: List<LifeItem>, limit: Int = 6): List<LifeItem> {
        val q = t.query.trim()
        if (q.isEmpty()) return people.sortedByDescending { it.updatedAt }.take(limit)
        return people.filter { p -> p.title.startsWith(q, true) || p.title.split(' ').any { it.startsWith(q, true) } }
            .sortedBy { if (it.title.startsWith(q, true)) 0 else 1 }.take(limit)
    }

    /** The text with the name put in after the @, and where the cursor goes. */
    fun complete(text: String, t: Typing, cursor: Int, name: String): Pair<String, Int> {
        val end = cursor.coerceIn(t.at + 1, text.length)
        val rest = text.substring(end)
        val gap = if (rest.startsWith(" ") || rest.startsWith("\n") || (rest.isNotEmpty() && !wordChar(rest[0]))) "" else " "
        val head = text.substring(0, t.at) + "@" + name.trim() + gap
        return head + rest to head.length + if (gap.isEmpty() && rest.startsWith(" ")) 1 else 0
    }

    // ---- a person's page ----

    data class Page(
        val entries: List<LifeItem>, val photos: List<LifeItem>, val plans: List<LifeItem>, val other: List<LifeItem>,
        val debts: List<LifeItem>, val payments: List<MoneyTx>, val notes: List<Note>, val studyTasks: List<TaskItem>,
    ) {
        /** The latest day anything with them happened. */
        fun lastDay(today: Long = LifeLogic.today()): Long? =
            (entries.mapNotNull { it.day } + photos.mapNotNull { it.day } + plans.mapNotNull { it.day } + other.mapNotNull { it.day } + payments.map { it.day }).filter { it <= today }.maxOrNull()
    }

    fun isAbout(text: String, p: LifeItem, people: List<LifeItem>) = '@' in text && find(text, people).any { it.person?.id == p.id }

    /** A payment is about someone when they are in its person field (one name or several), or @mentioned in the note. */
    fun isAbout(t: MoneyTx, p: LifeItem, people: List<LifeItem>): Boolean =
        t.person.split(',', '&', ';').any { it.trim().removePrefix("@").let { n -> n.equals(p.title.trim(), true) || (n.isNotEmpty() && n.equals(firstName(p), true) && people.count { x -> firstName(x).equals(n, true) } == 1) } } || isAbout(t.note, p, people)

    fun page(p: LifeItem, items: List<LifeItem>, tx: List<MoneyTx>, notes: List<Note> = emptyList(), tasks: List<TaskItem> = emptyList()): Page {
        val people = people(items)
        fun about(i: LifeItem) = isAbout(i.title, p, people) || isAbout(i.body, p, people)
        val entries = LifeLogic.mentions(items.filter { it.kind == LifeKind.JOURNAL }, p, people)
        return Page(
            entries.sortedByDescending { it.day },
            items.filter { it.kind == LifeKind.PHOTO && about(it) }.sortedByDescending { it.day },
            items.filter { (it.kind == LifeKind.EVENT || it.kind == LifeKind.TASK) && about(it) }.sortedByDescending { it.day },
            items.filter { it.kind in OTHER && about(it) }.sortedByDescending { it.day ?: (it.createdAt / 86_400_000L) },
            items.filter { it.kind == LifeKind.DEBT && (it.title.trim().removePrefix("@").equals(p.title.trim(), true) || about(it)) },
            tx.filter { isAbout(it, p, people) }.sortedByDescending { it.day },
            notes.filter { it.deletedAt == null && (isAbout(it.body, p, people) || isAbout(it.title, p, people)) }.sortedByDescending { it.updatedAt },
            tasks.filter { it.deletedAt == null && (isAbout(it.title, p, people) || isAbout(it.notes, p, people)) }.sortedByDescending { it.updatedAt },
        )
    }

    private val OTHER = setOf(LifeKind.QUOTE, LifeKind.FIND, LifeKind.LISTITEM, LifeKind.TRACK, LifeKind.SLIP, LifeKind.WARLOG, LifeKind.GOAL, LifeKind.BOOK, LifeKind.BILL, LifeKind.SUBSCRIPTION)

    /** People to get in touch with: "every N days" is set and it has been longer. Most overdue first, with days since. */
    fun overdue(items: List<LifeItem>, tx: List<MoneyTx>, today: Long = LifeLogic.today()): List<Pair<LifeItem, Long>> =
        people(items).filter { it.amount >= 1 }.mapNotNull { p ->
            val last = page(p, items, tx).lastDay(today) ?: LifeLogic.dayOf(p.createdAt)
            val gap = today - last
            if (gap >= p.amount.toLong()) p to gap else null
        }.sortedByDescending { it.second - it.first.amount }
}

/** Sections of a journal entry: every heading of the highest level used ("# Job") starts one. */
object LifeSections {
    data class Section(val title: String, val start: Int, val end: Int)

    private val heading = Regex("(?m)^(#{1,6})[ \\t]+(\\S.*?)[ \\t]*#*[ \\t]*$")

    /** The sections in order. Text before the first heading is a section with an empty title. No headings: empty list. */
    fun of(body: String): List<Section> {
        val all = heading.findAll(body).toList()
        if (all.isEmpty()) return emptyList()
        val level = all.minOf { it.groupValues[1].length }
        val top = all.filter { it.groupValues[1].length == level }
        val out = mutableListOf<Section>()
        if (body.substring(0, top.first().range.first).isNotBlank()) out += Section("", 0, top.first().range.first)
        top.forEachIndexed { i, m -> out += Section(m.groupValues[2].trim(), m.range.first, top.getOrNull(i + 1)?.range?.first ?: body.length) }
        return out
    }

    /** A section's own text, without its heading line. */
    fun text(body: String, s: Section): String {
        val raw = body.substring(s.start.coerceAtMost(body.length), s.end.coerceAtMost(body.length))
        return (if (s.title.isEmpty()) raw else raw.substringAfter('\n', "")).trimEnd('\n')
    }

    /** The whole entry with one section's text changed; the heading and everything else stay as they were. */
    fun replace(body: String, s: Section, text: String): String {
        val raw = body.substring(s.start, s.end)
        val head = if (s.title.isEmpty()) "" else raw.substringBefore('\n') + "\n"
        val last = s.end >= body.length
        return body.substring(0, s.start) + head + text.trimEnd('\n') + (if (last) "" else "\n\n") + body.substring(s.end)
    }

    /** Adds a section at the end. */
    fun add(body: String, title: String): String = (body.trimEnd() + "\n\n# ${title.trim()}\n").trimStart()
}
