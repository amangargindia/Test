package app.focusproject

import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import app.focusproject.life.DayFacts
import app.focusproject.life.LifeDay
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifeReport
import app.focusproject.life.ReportReview
import app.focusproject.life.TimeBlocks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import kotlin.random.Random

/** The reports, made from a year of invented days. With -PlifeShots they are also written out, to look at in a browser. */
class ReportTest {
    private val today = LifeLogic.today()
    private val r = Random(7)
    private val lots = LifeLogic.date(today).withDayOfYear(1).minusYears(1).toEpochDay()..today

    private val items: List<LifeItem> = buildList {
        add(LifeItem(id = "w", kind = LifeKind.WALLET, title = "Cash", amount = 90_000.0))
        listOf("Food and drink", "Transport", "Shopping", "Bills and utilities", "Health", "Entertainment", "Education", "Gifts and donations").forEachIndexed { i, n -> add(LifeItem(id = "c$i", kind = LifeKind.CATEGORY, title = n, tag = Tx.EXPENSE)) }
        add(LifeItem(id = "inc", kind = LifeKind.CATEGORY, title = "Salary", tag = Tx.INCOME)); add(LifeItem(id = "b0", kind = LifeKind.BUDGET, tag = "MONTH", ref = "c0", amount = 4000.0)); add(LifeItem(id = "b1", kind = LifeKind.BUDGET, tag = "MONTH", ref = "c2", amount = 1500.0))
        add(LifeItem(id = "p1", kind = LifeKind.PERSON, title = "Asha Rao")); add(LifeItem(id = "p2", kind = LifeKind.PERSON, title = "Ben"))
        add(LifeItem(id = "t1", kind = LifeKind.TRACKER, title = "Water", tag = "COUNT", amount = 8.0, amount2 = 1.0, extra = "glasses")); add(LifeItem(id = "t2", kind = LifeKind.TRACKER, title = "Meditate", tag = "YESNO", amount2 = 5.0))
        add(LifeItem(id = "t3", kind = LifeKind.TRACKER, title = "Energy", tag = "SCALE", amount2 = 2.0)); add(LifeItem(id = "t4", kind = LifeKind.TRACKER, title = "Sleep", tag = "DURATION", amount = 450.0, amount2 = 4.0)); add(LifeItem(id = "t5", kind = LifeKind.TRACKER, title = "Reading before bed", tag = "TIME", amount = 20.0, amount2 = 6.0))
        add(LifeItem(id = "h", kind = LifeKind.BADHABIT, title = "Sugar", tag = "ACTIVE", day = today - 9, amount = 21.0)); add(LifeItem(id = "g", kind = LifeKind.GOAL, title = "Read 12 books", amount = 12.0, amount2 = 7.0, extra = "books", day = today + 9))
        for (d in lots) {
            if (r.nextInt(10) < 7) add(LifeItem(kind = LifeKind.JOURNAL, day = d, amount = (1 + r.nextInt(3) + r.nextInt(3)).toDouble(), flag = r.nextInt(30) == 0, body = listOf(
                "Woke up early and went for a walk with @Asha Rao #morning. Then breakfast at the corner place, and two good hours on the hard chapter before anyone else was up.", "# Study\nFinished the problem set, slowly. The last three were hard.\n\n# People\nCalled @Ben in the evening. He is moving in spring. #friends",
                "A tired day. Slept badly and it showed. Did the small things, left the big one for tomorrow. #tired", "Cooked dosa with @Asha Rao & watched a film. Nothing much else, and that was fine. #home")[r.nextInt(4)]))
            add(LifeItem(kind = LifeKind.TRACK, ref = "t1", day = d, amount = (4 + r.nextInt(6)).toDouble())); if (r.nextBoolean()) add(LifeItem(kind = LifeKind.TRACK, ref = "t2", day = d, amount = 1.0))
            if (r.nextInt(5) > 0) add(LifeItem(kind = LifeKind.TRACK, ref = "t3", day = d, amount = (3 + r.nextInt(7)).toDouble())); add(LifeItem(kind = LifeKind.TRACK, ref = "t4", day = d, amount = 360.0 + r.nextInt(150))); if (r.nextInt(3) == 0) add(LifeItem(kind = LifeKind.TRACK, ref = "t5", day = d, amount = 10.0 + r.nextInt(30)))
            if (r.nextInt(4) == 0) add(LifeItem(kind = LifeKind.EVENT, title = listOf("Dentist with @Asha Rao", "Library, second floor", "Family dinner", "Exam: linear algebra")[r.nextInt(4)], day = d, at = LifeLogic.startOf(d) + (9 + r.nextInt(9)) * 3_600_000L, amount = 60.0, tag = "${r.nextInt(6)}"))
            if (r.nextInt(3) == 0) add(LifeItem(kind = LifeKind.TASK, title = listOf("Call the bank", "Buy a gift for @Ben", "Send the form", "Clean the desk")[r.nextInt(4)], day = d, flag = r.nextInt(4) > 0))
            if (r.nextInt(9) == 0) add(LifeItem(kind = LifeKind.PHOTO, url = "att:p$d", title = listOf("Dinner", "The walk with @Asha Rao", "")[r.nextInt(3)], day = d)); if (r.nextInt(12) == 0) add(LifeItem(kind = LifeKind.WARLOG, ref = "h", tag = if (r.nextBoolean()) "WIN" else "URGE", day = d)); if (r.nextInt(40) == 0) add(LifeItem(kind = LifeKind.SLIP, ref = "h", day = d))
            if (r.nextInt(45) == 0) add(LifeItem(kind = LifeKind.BOOK, title = "A book about ${listOf("rivers", "numbers", "cities")[r.nextInt(3)]}", extra = "A. Writer", tag = "DONE", amount = (3 + r.nextInt(3)).toDouble(), day = d))
        }
    }
    private val tx: List<MoneyTx> = lots.flatMap { d -> List(r.nextInt(3)) { MoneyTx(kind = Tx.EXPENSE, walletId = "w", categoryId = "c${minOf(r.nextInt(8), r.nextInt(8))}", amount = (40 + r.nextInt(500)).toDouble(), day = d, note = listOf("Lunch", "Cab home", "Coffee with @Ben", "")[r.nextInt(4)], person = if (r.nextInt(8) == 0) "Asha Rao" else "", avoidable = r.nextInt(7) == 0, waste = r.nextInt(15) == 0) } +
        if (LifeLogic.date(d).dayOfMonth == 1) listOf(MoneyTx(kind = Tx.INCOME, walletId = "w", categoryId = "inc", amount = 12_000.0, day = d, note = "Salary")) else emptyList() }
    private val projects = listOf(Triple("Mathematics", 0xFF3F51B5.toInt(), "Linear algebra"), Triple("Russian", 0xFF00897B.toInt(), "Vocabulary, unit 4"), Triple("Thesis", 0xFFE67C73.toInt(), "Chapter two"), Triple("Physics", 0xFF3F51B5.toInt(), "Problem set"))
    private val days: Map<Long, DayFacts> = run {
        val byDay = items.filter { it.day != null }.groupBy { it.day!! }; val fixed = items.filter { it.day == null }; val money = tx.groupBy { it.day }
        lots.associateWith { d ->
            val blocks = if (r.nextInt(8) == 0) emptyList() else buildList { var at = 7 * 60 + r.nextInt(120); repeat(1 + r.nextInt(4)) { val p = projects[minOf(r.nextInt(4), r.nextInt(4))]; val len = 30 + r.nextInt(90); if (at + len < 1430) add(TimeBlocks.Block("$d$at", p.third, p.first, at, at + len, p.second, "focus", if (len > 60) listOf(at + 25..at + 30) else emptyList())); at += len + 20 + r.nextInt(200) } }
            fun slices(name: (TimeBlocks.Block) -> String) = blocks.groupBy(name).map { (n, l) -> DayFacts.Slice(n, l.sumOf { it.focus }.toLong(), l[0].color) }.sortedByDescending { it.minutes }
            val cards = if (r.nextInt(4) == 0) 0 else r.nextInt(60); val here = byDay[d].orEmpty()
            DayFacts(d, LifeDay.build(here + fixed, money[d].orEmpty(), d), blocks.sumOf { it.focus }.toLong(), blocks.sumOf { b -> b.breaks.sumOf { it.last - it.first } }.toLong(), blocks.size, slices { it.sub }, emptyList(), slices { it.title }, blocks, cards, (cards * (0.7 + r.nextDouble() * 0.25)).toInt(),
                studyDone = List(r.nextInt(3)) { val p = projects[r.nextInt(4)]; DayFacts.Done("$d$it", "${p.third}, exercise ${1 + r.nextInt(40)}", p.first, "Practice", p.second, 0, 30) }, notes = if (r.nextInt(3) == 0) listOf("n$d" to "Notes on ${projects[r.nextInt(4)].third.lowercase()}") else emptyList(),
                quotes = if (r.nextInt(20) == 0) listOf(LifeItem(kind = LifeKind.QUOTE, title = "Rumi", body = "Try not to resist the changes that come your way.")) else emptyList(), photos = here.filter { it.kind == LifeKind.PHOTO }, warlogs = here.filter { it.kind == LifeKind.WARLOG }, off = if (r.nextInt(24) == 0) "Festival" else null)
        }
    }
    private val review = ReportReview("Steady study, short nights, and a calmer second half", "You studied on most days and kept nearly every plan. Sleep was the weak spot, above all before the two exams, and spending came back down once the gifts were bought.",
        listOf("Study on 26 days, most of it before noon", "Thirty-four tasks finished, twice as many as last time", "Three evenings with @Asha Rao"), listOf("Under six hours of sleep on five nights", "Eating out was a third of all spending"), listOf("Mood was higher on days with a walk"),
        listOf("Lights off by eleven on three nights a week", "Set a limit of 1,500 for eating out"), "Saturday the 12th: the walk by the river, after the exam was over.")
    private fun facts(kind: String, day: Long): List<DayFacts> { val (a, b) = LifeReport.range(kind, day); return (a..b).map { days[it] ?: DayFacts(it, LifeDay.build(emptyList(), emptyList(), it)) } }

    @Test fun everyReportIsWholeStaticAndPrintable() {
        val dir = System.getProperty("life.shots").orEmpty().ifBlank { null }?.let { File(it).apply { mkdirs() } }
        val pic = "data:image/svg+xml;utf8," + "<svg xmlns=%22http://www.w3.org/2000/svg%22 viewBox=%220 0 10 10%22><rect width=%2210%22 height=%2210%22 fill=%22%238fb8de%22/><circle cx=%227%22 cy=%223%22 r=%221.4%22 fill=%22%23fff3c4%22/><path d=%22M0 8Q3 4 6 7T10 6V10H0Z%22 fill=%22%23476a6f%22/></svg>"
        for ((kind, _) in LifeReport.KINDS) for (back in listOf(0L, -1L)) for (dark in listOf(false, true)) {
            val day = LifeReport.step(kind, today, back); val html = LifeReport.html(kind, LifeReport.label(kind, day), facts(kind, day), facts(kind, LifeReport.step(kind, day, -1)), items, tx, review.takeIf { back != 0L }, { pic }, dark)
            if (!dark) dir?.let { File(it, "a4-$kind${if (back == 0L) "" else "-past"}.html").writeText(LifeReport.html(kind, LifeReport.label(kind, day), facts(kind, day), facts(kind, LifeReport.step(kind, day, -1)), items, tx, review.takeIf { back != 0L }, { pic }, paper = true)) }
            dir?.let { File(it, "r-$kind${if (back == 0L) "" else "-past"}${if (dark) "-dark" else ""}.html").writeText(html) }
            for (bad in listOf("<script", "onclick", "data-tip", "NaN", "Infinity", ">null", "null<", "<h3></h3>")) assertFalse("$kind has $bad", html.contains(bad))
            for (t in listOf("svg", "div", "section", "table", "tr", "td", "p", "g", "span", "b")) assertEquals("$kind: every <$t> is closed", Regex("<$t[ >]").findAll(html).count(), Regex("</$t>").findAll(html).count())
            assertTrue(html.contains("@page")); assertEquals(back != 0L, html.contains("Steady study"))
        }
        assertTrue(LifeReport.html("MONTH", "x", facts("MONTH", today), emptyList(), items, tx, null, parts = LifeReport.Parts(money = false)).let { !it.contains("Biggest payments") && !it.contains(">Spent<") && !it.contains("spending") })
        assertFalse(LifeReport.html("WEEK", "x", facts("WEEK", today - 7), emptyList(), items, tx, null, parts = LifeReport.Parts(journal = false, photos = false)).let { it.contains("Woke up early") || it.contains("<figure>") })
    }

    @Test fun reviewsAreKeptFoundAndReadBack() {
        val i = ReportReview.item(emptyList(), "MONTH", 100, review); assertEquals(LifeKind.REVIEW, i.kind); assertEquals(review.headline, i.title); assertEquals(review, ReportReview.of(i))
        val again = ReportReview.item(listOf(i), "MONTH", 100, review.copy(headline = "Changed")); assertEquals("the same item is used", i.id, again.id); assertNull(ReportReview.find(listOf(i), "WEEK", 100)); assertNull(ReportReview.find(listOf(i), "MONTH", 131))
        assertEquals("words that are no JSON are kept as they are", "Old words", ReportReview.of(i.copy(body = "Old words")).summary)
        val odd = ReportReview.of(kotlinx.serialization.json.Json.parseToJsonElement("""{"headline":"H","wins":"- one\n- two","watch":[1,null,"x"],"next":{"a":1}}""") as kotlinx.serialization.json.JsonObject)
        assertEquals(listOf("one", "two"), odd.wins); assertTrue("x" in odd.watch); assertTrue(odd.next.isEmpty()); assertTrue(review.text().contains("Went well: Study on 26 days"))
    }

    @Test fun anEmptyPeriodStillMakesAPage() { for ((k, _) in LifeReport.KINDS) { val (a, b) = LifeReport.range(k, 5000); val html = LifeReport.html(k, "x", (a..b).map { DayFacts(it, LifeDay.build(emptyList(), emptyList(), it)) }, emptyList(), emptyList(), emptyList()); assertTrue(html.contains("Nothing is recorded")); assertFalse(html.contains("NaN")); assertTrue(html.endsWith("</html>")) } }
}
