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

    /** One form for a letter in any case, the same that equals and startsWith use when they ignore case. */
    private fun fold(c: Char) = c.uppercaseChar().lowercaseChar()
    private fun fold(s: String) = String(CharArray(s.length) { fold(s[it]) })

    /**
     * Everyone's names, made ready once and then looked for in any number of texts. Whatever asks about several people goes
     * through the texts a single time with this, and never once for each person: with 60 people and three years of days, that
     * was three seconds of work for one page (SpeedTest).
     */
    class Names internal constructor(people: List<LifeItem>) {
        private class One(val person: LifeItem, val name: String)
        private val all = people.filter { it.title.isNotBlank() }.map { One(it, it.title.trim()) }.sortedByDescending { it.name.length }
        private val byStart = all.groupBy { fold(it.name[0]) }; private val byName = all.groupBy { fold(it.name) }
        private val byFirst = all.groupBy { fold(firstName(it.person)) }; private val joined = all.groupBy { fold(it.person.title.replace(" ", "")) }

        /**
         * Every @mention. The longest full name wins ("@Asha Rao" before "@Asha"); a first name alone also counts when
         * only one person has it. An @ inside a word (an e-mail address) is not a mention.
         */
        fun find(text: String): List<Mention> {
            var i = text.indexOf('@'); if (i < 0) return emptyList()
            val out = ArrayList<Mention>(2)
            while (i >= 0) {
                var next = i + 1
                if (i == 0 || !wordChar(text[i - 1])) {
                    val full = text.getOrNull(i + 1)?.let { byStart[fold(it)] }?.firstOrNull { o -> text.startsWith(o.name, i + 1, true) && (i + 1 + o.name.length >= text.length || !wordChar(text[i + 1 + o.name.length])) }
                    if (full != null) { next = i + 1 + full.name.length; out += Mention(i, next, full.name, full.person) }
                    else token.matchAt(text, i + 1)?.let { m ->
                        val name = m.value.trimEnd('-', '\'')
                        val named = (byFirst[fold(name)].orEmpty() + joined[fold(name.replace("_", ""))].orEmpty()).distinct()
                        next = i + 1 + name.length
                        out += Mention(i, next, name.replace('_', ' '), named.singleOrNull()?.person)
                    }
                }
                i = text.indexOf('@', next)
            }
            return out
        }

        /** Everyone named with an @ in one of these texts, by id. */
        fun inText(text: String, more: String = ""): Map<String, LifeItem> {
            if ('@' !in text && '@' !in more) return emptyMap()
            val out = LinkedHashMap<String, LifeItem>()
            find(text).forEach { m -> m.person?.let { out[it.id] = it } }; find(more).forEach { m -> m.person?.let { out[it.id] = it } }
            return out
        }

        /** Everyone in a journal entry: named with an @, or by their whole name as words of its own. */
        fun inEntry(e: LifeItem): Map<String, LifeItem> {
            val out = LinkedHashMap(inText(e.body))
            for (t in arrayOf(e.title, e.body)) for (i in t.indices) if (i == 0 || !t[i - 1].isLetterOrDigit()) byStart[fold(t[i])]?.forEach { o ->
                val end = i + o.name.length
                if (t.startsWith(o.name, i, true) && (end >= t.length || !t[end].isLetterOrDigit())) out[o.person.id] = o.person
            }
            return out
        }

        /** Everyone a payment is about: in its person field, which holds one name or several, or named with an @ in the note. */
        fun inPayment(t: MoneyTx): Map<String, LifeItem> {
            if (t.person.isBlank()) return inText(t.note)
            val out = LinkedHashMap<String, LifeItem>()
            t.person.split(',', '&', ';').forEach { part -> val n = fold(part.trim().removePrefix("@"))
                byName[n]?.forEach { out[it.person.id] = it.person }; byFirst[n]?.singleOrNull()?.let { out[it.person.id] = it.person } }
            return out + inText(t.note)
        }
    }

    @Volatile private var ready: Pair<List<LifeItem>, Names>? = null

    /** The names of these people. Asking again with the same list, for every letter typed or every row shown, costs nothing. */
    fun names(people: List<LifeItem>): Names = ready?.takeIf { it.first === people }?.second ?: Names(people).also { ready = people to it }

    /** Every @mention in the text (see [Names.find]). */
    fun find(text: String, people: List<LifeItem>): List<Mention> = if ('@' !in text) emptyList() else names(people).find(text)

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
        val debts: List<LifeItem>, val payments: List<MoneyTx>, val notes: List<Note>, val studyTasks: List<TaskItem>, val written: List<LifeItem> = emptyList(),
    ) {
        /** The latest day anything with them happened. */
        fun lastDay(today: Long = LifeLogic.today()): Long? =
            (entries.mapNotNull { it.day } + photos.mapNotNull { it.day } + plans.mapNotNull { it.day } + other.mapNotNull { it.day } + payments.map { it.day }).filter { it <= today }.maxOrNull()
    }

    /** Everything about one person. For something about each of them, take [seen] or [albums]. */
    fun page(p: LifeItem, items: List<LifeItem>, tx: List<MoneyTx>, notes: List<Note> = emptyList(), tasks: List<TaskItem> = emptyList()): Page {
        val names = names(people(items))
        fun about(i: LifeItem) = p.id in names.inText(i.title, i.body)
        return Page(
            items.filter { it.kind == LifeKind.JOURNAL && p.id in names.inEntry(it) }.sortedByDescending { it.day },
            items.filter { it.kind == LifeKind.PHOTO && about(it) }.sortedByDescending { it.day },
            items.filter { (it.kind == LifeKind.EVENT || it.kind == LifeKind.TASK) && about(it) }.sortedByDescending { it.day },
            items.filter { it.kind in OTHER && about(it) }.sortedByDescending { it.day ?: (it.createdAt / 86_400_000L) },
            items.filter { it.kind == LifeKind.DEBT && (it.title.trim().removePrefix("@").equals(p.title.trim(), true) || about(it)) },
            tx.filter { p.id in names.inPayment(it) }.sortedByDescending { it.day },
            notes.filter { it.deletedAt == null && p.id in names.inText(it.title, it.body) }.sortedByDescending { it.updatedAt },
            tasks.filter { it.deletedAt == null && p.id in names.inText(it.title, it.notes) }.sortedByDescending { it.updatedAt },
            // Notes that name them, and every note of a notebook that is about them.
            items.filter { it.kind == LifeKind.NOTEBOOK && "(focus:person/${p.id})" in it.url }.mapTo(HashSet()) { it.id }.let { theirs -> items.filter { it.kind == LifeKind.NOTE && (it.ref in theirs || about(it)) } }.sortedByDescending { it.updatedAt },
        )
    }

    private val OTHER = setOf(LifeKind.QUOTE, LifeKind.FIND, LifeKind.LISTITEM, LifeKind.TRACK, LifeKind.SLIP, LifeKind.WARLOG, LifeKind.GOAL, LifeKind.BOOK, LifeKind.BILL, LifeKind.SUBSCRIPTION)

    /** How often someone is in the journal, and the last day anything happened with them. */
    class Seen { var entries = 0; var last: Long? = null }

    /** That for everyone, by id, in one go through everything. Who is nowhere is not in it. */
    fun seen(items: List<LifeItem>, tx: List<MoneyTx>, today: Long = LifeLogic.today()): Map<String, Seen> {
        val names = names(people(items)); val out = HashMap<String, Seen>()
        fun mark(who: Map<String, LifeItem>, day: Long?, entry: Boolean = false) = who.keys.forEach { id ->
            val s = out.getOrPut(id) { Seen() }; if (entry) s.entries++
            if (day != null && day <= today && day > (s.last ?: Long.MIN_VALUE)) s.last = day
        }
        items.forEach { i -> if (i.kind == LifeKind.JOURNAL) mark(names.inEntry(i), i.day, true) else if (i.kind in WITH || i.kind in OTHER) mark(names.inText(i.title, i.body), i.day) }
        tx.forEach { mark(names.inPayment(it), it.day) }
        return out
    }

    private val WITH = setOf(LifeKind.PHOTO, LifeKind.EVENT, LifeKind.TASK)

    /** The photos with each person named in their captions, the person with the most first. */
    fun albums(photos: List<LifeItem>, people: List<LifeItem>): List<Pair<LifeItem, List<LifeItem>>> {
        val names = names(people); val by = HashMap<String, MutableList<LifeItem>>()
        photos.forEach { x -> names.inText(x.title, x.body).keys.forEach { by.getOrPut(it) { ArrayList() } += x } }
        return people.mapNotNull { p -> by[p.id]?.let { p to it } }.sortedByDescending { it.second.size }
    }

    /** People to get in touch with: "every N days" is set and it has been longer. Most overdue first, with days since. */
    fun overdue(items: List<LifeItem>, tx: List<MoneyTx>, today: Long = LifeLogic.today()): List<Pair<LifeItem, Long>> {
        val asked = people(items).filter { it.amount >= 1 }.ifEmpty { return emptyList() }; val seen = seen(items, tx, today)
        return asked.map { p -> p to today - (seen[p.id]?.last ?: LifeLogic.dayOf(p.createdAt)) }.filter { (p, gap) -> gap >= p.amount.toLong() }.sortedByDescending { it.second - it.first.amount }
    }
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
