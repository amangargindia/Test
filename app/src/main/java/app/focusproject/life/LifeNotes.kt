package app.focusproject.life

import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.notes.Markdown
import java.util.Locale

/**
 * Notes that are not about a day, and the notebooks they are in. A note is a [LifeItem] like everything else in Life, so
 * search, links, people, the recycle bin and backups know it already. What is worked out from the text of one is here.
 */
object LifeNotes {
    /** What a note is called: its title, else its first line of words. */
    fun name(i: LifeItem): String = LifeText.plain(i.title).trim().ifBlank { firstWords(i.body).take(80).trim() }.ifBlank { if (i.kind == LifeKind.NOTEBOOK) "Notebook" else "Untitled note" }

    private val signs = Regex("^\\s*(?:#{1,6}\\s+|>\\s?|[-*+]\\s+(?:\\[[ xX]]\\s*)?|\\d+[.)]\\s+)")
    private fun words(line: String) = Markdown.plainText(line.replace(signs, "")).trim()
    private fun firstWords(body: String): String { LifeText.plain(body.take(3000)).lineSequence().forEach { l -> val w = words(l); if (w.isNotEmpty()) return w }; return "" }

    /** A few lines of what is in a note, for a card: the words only, and not the line that already stands there as its name. */
    fun preview(i: LifeItem, max: Int = 260): String {
        val out = StringBuilder(); var skip = i.title.isBlank()
        for (l in LifeText.plain(i.body.take(4000)).lineSequence()) {
            val check = box.find(l)
            val w = words(l); if (w.isEmpty()) continue
            if (skip) { skip = false; continue }
            if (out.isNotEmpty()) out.append('\n')
            out.append(if (check != null || bullet.containsMatchIn(l)) "\u2022 $w" else w)
            if (out.length > max) break
        }
        return if (out.length > max) out.take(max).trimEnd().toString() + "\u2026" else out.toString()
    }

    private val box = Regex("^\\s*[-*+]\\s+\\[([ xX])]\\s*(.*)$"); private val bullet = Regex("^\\s*(?:[-*+]|\\d+[.)])\\s+\\S")
    /** How many boxes are ticked, and how many there are. */
    fun checks(body: String): Pair<Int, Int> { if ("[" !in body) return 0 to 0; var done = 0; var all = 0; body.lineSequence().forEach { l -> box.find(l)?.let { m -> if (m.groupValues[2].isNotBlank()) { all++; if (m.groupValues[1] != " ") done++ } } }; return done to all }
    /** The words of every box that is still open. */
    fun open(body: String): List<String> = if ("[" !in body) emptyList() else body.lineSequence().mapNotNull { l -> box.find(l)?.takeIf { it.groupValues[1] == " " }?.groupValues?.get(2)?.trim()?.takeIf { it.isNotEmpty() } }.toList()

    fun tags(i: LifeItem): List<String> = LifeDay.tags(i.body)

    // ---- notebooks ----

    /** Pictures a notebook's cover can have, by name (see ui/life/NotesKit.kt). */
    val COVERS = listOf("book", "idea", "work", "study", "home", "heart", "food", "travel", "code", "music", "sport", "money", "health", "star", "people", "art")

    fun books(items: List<LifeItem>): List<LifeItem> = items.filter { it.kind == LifeKind.NOTEBOOK }
    fun color(book: LifeItem): Int = LifeFacts.EVENT_COLORS[((if (book.amount2 >= 1) book.amount2.toInt() - 1 else book.id.hashCode())).mod(LifeFacts.EVENT_COLORS.size)]
    /** A colour no notebook has yet, or the one that is used least. */
    fun nextColor(books: List<LifeItem>): Int { val used = books.groupingBy { color(it) }.eachCount(); return LifeFacts.EVENT_COLORS.indices.minBy { used[LifeFacts.EVENT_COLORS[it]] ?: 0 } + 1 }

    /** What a notebook belongs to: a project, a habit, a person, a goal and so on. */
    fun belongs(book: LifeItem): LifeLinks.Target? = LifeText.link.find(book.url)?.let { LifeLinks.Target(it.groupValues[3], it.groupValues[4], it.groupValues[1], LifeLinks.KINDS[it.groupValues[3]].orEmpty()) }
    fun named(items: List<LifeItem>, name: String): LifeItem? { val n = name.trim(); return if (n.isEmpty()) null else books(items).let { l -> l.firstOrNull { it.title.trim().equals(n, true) } ?: l.filter { n.length > 2 && it.title.contains(n, true) }.minByOrNull { it.title.length } } }

    /** The notes, by the id of the notebook they are in; null for those in none, or in one that is gone. */
    fun byBook(items: List<LifeItem>): Map<String?, List<LifeItem>> { val live = books(items).mapTo(HashSet()) { it.id }; return items.filter { it.kind == LifeKind.NOTE }.groupBy { n -> n.ref?.takeIf { it in live } } }

    // ---- order and search ----

    val BOOK_SORTS = listOf("USED" to "Used last", "NAME" to "Name", "MADE" to "Newest")
    /** Notebooks in the order wished for; [by] is what [byBook] gives. */
    fun order(books: List<LifeItem>, by: Map<String?, List<LifeItem>>, how: String): List<LifeItem> = when (how) {
        "NAME" -> books.sortedBy { it.title.lowercase(Locale.getDefault()) }; "MADE" -> books.sortedByDescending { it.createdAt }
        else -> books.sortedByDescending { b -> maxOf(b.createdAt, by[b.id]?.maxOfOrNull { it.updatedAt } ?: 0L) }
    }

    val SORTS = listOf("CHANGED" to "Last changed", "CREATED" to "Newest", "NAME" to "Name")
    fun sort(notes: List<LifeItem>, how: String, pinned: Boolean = true): List<LifeItem> {
        val by: Comparator<LifeItem> = when (how) { "NAME" -> compareBy { name(it).lowercase(Locale.getDefault()) }; "CREATED" -> compareByDescending { it.createdAt }; else -> compareByDescending { it.updatedAt } }
        return notes.sortedWith(if (pinned) compareByDescending<LifeItem> { it.flag }.then(by) else by)
    }

    /** The notes that have every word, those with it in their name first. */
    fun find(notes: List<LifeItem>, query: String, books: Map<String, LifeItem> = emptyMap()): List<LifeItem> {
        val w = query.trim().split(' ', '\n').filter { it.isNotBlank() }; if (w.isEmpty()) return notes
        return notes.mapNotNull { n -> val t = LifeText.plain(n.title); val b = LifeText.plain(n.body); val book = books[n.ref]?.title.orEmpty()
            if (w.all { t.contains(it, true) || b.contains(it, true) || book.contains(it, true) }) n to w.count { t.contains(it, true) } else null }.sortedByDescending { it.second }.map { it.first }
    }

    /** The words around the first hit, on one line. */
    fun around(i: LifeItem, query: String): String {
        val b = preview(i.copy(title = i.title.ifBlank { " " }).let { if (i.title.isBlank()) i else it }, 20_000).replace('\n', ' '); val at = query.trim().split(' ').filter { it.isNotBlank() }.mapNotNull { w -> b.indexOf(w, ignoreCase = true).takeIf { it >= 0 } }.minOrNull() ?: return b.take(200)
        val from = (at - 50).coerceAtLeast(0); return (if (from > 0) "\u2026" else "") + b.substring(from, (from + 200).coerceAtMost(b.length))
    }

    /** A new note begun for something: "Meeting", "Plan", and what is written there to start with. */
    val STARTS = listOf(
        "Checklist" to "- [ ] ",
        "Meeting" to "People: \n\n## What was said\n- \n\n## To do\n- [ ] ",
        "Plan" to "## Goal\n\n\n## Steps\n- [ ] \n\n## What could go wrong\n- ",
        "Idea" to "## The idea\n\n\n## Why it is good\n- \n\n## First step\n- [ ] ",
        "Pros and cons" to "## For\n- \n\n## Against\n- \n\n## Decision\n",
    )

    /** A name for a file: only signs every system takes. */
    fun fileName(s: String) = s.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]+"), " ").replace(Regex("\\s+"), " ").trim().trim('.').take(80).trim().ifBlank { "Untitled" }

    /** A note as a page of its own, with its name at the top. */
    fun markdown(i: LifeItem): String = (if (i.title.isBlank()) "" else "# ${LifeText.plain(i.title).trim()}\n\n") + LifeText.plain(i.body).trim() + "\n"
}
