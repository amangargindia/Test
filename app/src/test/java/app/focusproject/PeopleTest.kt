package app.focusproject

import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.life.LifePeople
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Who is named where: one go through everything must find the same as the plain way, person by person. */
class PeopleTest {
    /** The plain way: slow, and easy to see that it is right. */
    private object Plainly {
        private fun word(c: Char) = c.isLetterOrDigit() || c == '_'
        private val token = Regex("\\p{L}[\\p{L}\\p{N}_'-]*")
        private fun first(p: LifeItem) = p.title.trim().substringBefore(' ')
        fun find(text: String, people: List<LifeItem>): List<LifePeople.Mention> {
            val byLength = people.sortedByDescending { it.title.trim().length }; val out = mutableListOf<LifePeople.Mention>(); var i = text.indexOf('@')
            while (i >= 0) {
                var next = i + 1
                if (i == 0 || !word(text[i - 1])) {
                    val full = byLength.firstOrNull { p -> val n = p.title.trim(); text.startsWith(n, i + 1, true) && (i + 1 + n.length >= text.length || !word(text[i + 1 + n.length])) }
                    if (full != null) { next = i + 1 + full.title.trim().length; out += LifePeople.Mention(i, next, full.title.trim(), full) }
                    else token.matchAt(text, i + 1)?.let { m -> val name = m.value.trimEnd('-', '\''); next = i + 1 + name.length
                        out += LifePeople.Mention(i, next, name.replace('_', ' '), byLength.filter { first(it).equals(name, true) || it.title.replace(" ", "").equals(name.replace("_", ""), true) }.singleOrNull()) }
                }
                i = text.indexOf('@', next)
            }
            return out
        }
        fun about(text: String, p: LifeItem, people: List<LifeItem>) = find(text, people).any { it.person?.id == p.id }
        fun about(t: MoneyTx, p: LifeItem, people: List<LifeItem>) = about(t.note, p, people) || t.person.split(',', '&', ';').map { it.trim().removePrefix("@") }.any { n -> n.isNotEmpty() && (n.equals(p.title.trim(), true) || (n.equals(first(p), true) && people.count { first(it).equals(n, true) } == 1)) }
        fun entry(e: LifeItem, p: LifeItem, people: List<LifeItem>): Boolean { val re = Regex("(?<![\\p{L}\\p{N}])@?" + Regex.escape(p.title.trim()) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
            return re.containsMatchIn(e.body) || re.containsMatchIn(e.title) || about(e.body, p, people) }
    }

    private val names = listOf("Asha", "Asha Rao", "asha rao b", "Ben", "Ben Ito", "BEN", "\u00C9lodie", "Ira O'Neil", "Jean-Luc", "Mum", "Dad 2", "\u03A3\u03BF\u03C6\u03AF\u03B1\u03C2", "\u0130pek", "\u674E\u96F7", "Zo\u00EB van Dam", "Ana", "Ana Maria", " Kim ", "x", "Dr. Who", "Stra\u00DFe", "(home)")
    private val between = listOf(" ", " ", " ", "", ", ", ".", "\n", "_", "-", "'", " & ", ";", "@", " @", " @", " @", "@@", "#", "1", "s", "(", ")", " and ", " met ", "mail", "\uD83D\uDE00", "\u00E9")
    private fun Random.text(people: List<LifeItem>, n: Int) = buildString { repeat(1 + nextInt(n)) { append(between[nextInt(between.size)]); val s = people[nextInt(people.size)].title.let { if (nextInt(3) == 0) it.trim().substringBefore(' ') else it }
        append(when (nextInt(6)) { 0 -> s.uppercase(); 1 -> s.lowercase(); 2 -> s.replace(" ", ""); 3 -> s.replace(' ', '_'); else -> s }) }; append(between[nextInt(between.size)]) }

    @Test fun oneGoFindsTheSameAsPersonByPerson() {
        val r = Random(20261223); val today = 20_000L
        repeat(60) { round ->
            val people = names.shuffled(r).take(1 + r.nextInt(names.size)).mapIndexed { i, n -> LifeItem(id = "p$i", kind = LifeKind.PERSON, title = n, amount = r.nextInt(3) * 5.0, createdAt = (today - r.nextInt(40)) * 86_400_000L) }
            val kinds = listOf(LifeKind.JOURNAL, LifeKind.JOURNAL, LifeKind.PHOTO, LifeKind.EVENT, LifeKind.TASK, LifeKind.QUOTE, LifeKind.TRACK, LifeKind.DEBT, LifeKind.CATEGORY)
            val items = people + (0 until 70).map { LifeItem(id = "i$it", kind = kinds[r.nextInt(kinds.size)], day = (today - 60 + r.nextInt(70)).takeIf { r.nextInt(8) != 0 }, title = if (r.nextInt(2) == 0) r.text(people, 3) else "", body = r.text(people, 6), createdAt = today * 86_400_000L) }
            val tx = (0 until 40).map { MoneyTx(id = "t$it", kind = "EXPENSE", walletId = "w", amount = 1.0, day = today - 60 + r.nextInt(70), note = if (r.nextInt(2) == 0) r.text(people, 3) else "", person = if (r.nextInt(2) == 0) r.text(people, 2) else people[r.nextInt(people.size)].title) }
            val texts = items.flatMap { listOf(it.title, it.body) }
            texts.forEach { assertEquals("round $round: \"$it\"", Plainly.find(it, people), LifePeople.find(it, people)) }

            val seen = LifePeople.seen(items, tx, today); val photos = items.filter { it.kind == LifeKind.PHOTO }; val albums = LifePeople.albums(photos, people).associate { it.first.id to it.second.map { p -> p.id } }
            people.forEach { p ->
                fun about(i: LifeItem) = Plainly.about(i.title, p, people) || Plainly.about(i.body, p, people)
                val entries = items.filter { it.kind == LifeKind.JOURNAL && Plainly.entry(it, p, people) }; val paid = tx.filter { Plainly.about(it, p, people) }
                val rest = items.filter { it.kind != LifeKind.JOURNAL && it.kind != LifeKind.DEBT && it.kind != LifeKind.CATEGORY && it.kind != LifeKind.PERSON && about(it) }
                val last = (entries.mapNotNull { it.day } + rest.mapNotNull { it.day } + paid.map { it.day }).filter { it <= today }.maxOrNull(); val page = LifePeople.page(p, items, tx)
                val at = "round $round, ${p.title} among ${people.map { it.title }}"
                assertEquals(at, entries.map { it.id }.toSet(), page.entries.map { it.id }.toSet()); assertEquals(at, paid.map { it.id }.toSet(), page.payments.map { it.id }.toSet()); assertEquals(at, last, page.lastDay(today))
                assertEquals(at, entries.size, seen[p.id]?.entries ?: 0); assertEquals(at, last, seen[p.id]?.last); assertEquals(at, photos.filter(::about).map { it.id }, albums[p.id].orEmpty())
            }
            val late = people.filter { it.amount >= 1 }.map { p -> p.id to today - (seen[p.id]?.last ?: (p.createdAt / 86_400_000L)) }.filter { (id, gap) -> gap >= people.first { it.id == id }.amount }.toMap()
            assertEquals(late, LifePeople.overdue(items, tx, today).associate { it.first.id to it.second })
        }
    }

    /** Sixty people used to cost sixty times as much as one: three seconds of work each time the page was opened. */
    @Test fun everyoneCostsAboutAsMuchAsOne() {
        val people = (0 until 60).map { LifeItem(id = "p$it", kind = LifeKind.PERSON, title = "Friend number $it") }; val words = "A day like most of them, with work, a walk and some reading in the evening. ".repeat(12)
        val texts = (0 until 900).map { LifeItem(id = "j$it", kind = LifeKind.JOURNAL, day = it.toLong(), body = words + "Met @Friend number ${it % 60}.") }
        fun cost(n: Int) = (1..6).minOf { val t = System.nanoTime(); LifePeople.seen(people.take(n) + texts, emptyList()); (System.nanoTime() - t) / 1e6 }
        cost(60); val one = cost(1); val all = cost(60)
        assertTrue("one person $one ms, sixty $all ms", all < one * 12 + 25)
    }
}
