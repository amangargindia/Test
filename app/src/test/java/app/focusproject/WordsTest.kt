package app.focusproject

import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.Tx
import app.focusproject.life.LifeDates
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifePeople
import app.focusproject.life.LifePlan
import app.focusproject.life.LifeQuick
import app.focusproject.life.LifeSections
import app.focusproject.life.LifeText
import app.focusproject.life.LifeWhen
import app.focusproject.life.TimeBlocks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.util.Random

/** Everything that reads what the user writes: that it understands plain words, and that no text can break it. */
class WordsTest {
    private val monday = LocalDate.of(2026, 7, 13); private val today = monday.toEpochDay()
    private val items = listOf(LifeItem(id = "w", kind = LifeKind.WALLET, title = "Cash"), LifeItem(id = "u", kind = LifeKind.WALLET, title = "UPI"), LifeItem(id = "f", kind = LifeKind.CATEGORY, title = "Food", tag = Tx.EXPENSE),
        LifeItem(id = "a", kind = LifeKind.PERSON, title = "Asha Rao"), LifeItem(id = "s", kind = LifeKind.TRACKER, title = "Sleep", tag = "DURATION"), LifeItem(id = "h2o", kind = LifeKind.TRACKER, title = "Water", tag = "COUNT", extra = "glasses"), LifeItem(id = "y", kind = LifeKind.TRACKER, title = "Yoga", tag = "YESNO"))
    private fun q(s: String) = LifeQuick.local(s, items, emptyList(), monday)
    private fun p(s: String) = LifeWhen.parse(s, monday, LocalTime.of(10, 0))

    @Test fun quickAddUnderstandsPlans() {
        q("Dentist tomorrow 5 pm at Main Street, remind me an hour before")!!.item!!.let { assertEquals(LifeKind.EVENT, it.kind); assertEquals("Dentist", it.title); assertEquals(today + 1, it.day); assertEquals("17:00", TimeBlocks.at(it.at!!)); val x = LifePlan.of(it); assertEquals("Main Street", x.place); assertEquals(listOf(60), x.remind) }
        q("Submit the form by Friday")!!.item!!.let { assertEquals(LifeKind.TASK, it.kind); assertEquals("Submit the form", it.title); assertEquals(today + 4, it.day) }
        q("remind me to water the plants every Monday at 8 am")!!.item!!.let { assertEquals("WEEKLY", it.tag); assertEquals("08:00", TimeBlocks.at(it.at!!)); assertEquals("Water the plants", it.title) }
        q("call @Asha at 5")!!.item!!.let { assertEquals(LifeKind.EVENT, it.kind); assertEquals("17:00", TimeBlocks.at(it.at!!)); assertTrue("@Asha" in it.title) }
        // Not plans: what happened, and what is only said.
        assertNull(q("I met Ravi yesterday at 5")); assertNull(q("today was a long day")); assertNull(q("the weather was strange")); assertNull(q("We went to the lake on Sunday"))
    }

    @Test fun quickAddUnderstandsMoneyAndTrackers() {
        q("300 on lunch")!!.tx!!.let { assertEquals(300.0, it.amount, 0.0); assertEquals(Tx.EXPENSE, it.kind); assertEquals("lunch", it.note) }
        q("slept 7 h 30")!!.item!!.let { assertEquals("s", it.ref); assertEquals(450.0, it.amount, 0.0) }
        q("slept 7.5 hours yesterday")!!.item!!.let { assertEquals(450.0, it.amount, 0.0); assertEquals(today - 1, it.day) }
        q("water 3")!!.item!!.let { assertEquals("h2o", it.ref); assertEquals(3.0, it.amount, 0.0) }
        q("drank 2 glasses of water")!!.item!!.let { assertEquals("h2o", it.ref); assertEquals(2.0, it.amount, 0.0) }
        q("did yoga")!!.item!!.let { assertEquals("y", it.ref); assertEquals(1.0, it.amount, 0.0) }
    }

    @Test fun plansAreReadAsPeopleWriteThem() {
        p("Lunch with @Asha at Blue Tokai next Friday 1 to 2:30 pm, remind me an hour before").let { assertEquals("Lunch with @Asha", it.title); assertEquals(LocalTime.of(13, 0), it.time); assertEquals(90, it.minutes); assertEquals("Blue Tokai", it.place); assertEquals(60, it.remind); assertEquals(today + 11, it.day) }
        p("Trip to Goa 24 to 27 December").let { assertEquals(LocalDate.of(2026, 12, 24).toEpochDay(), it.day); assertEquals(LocalDate.of(2026, 12, 27).toEpochDay(), it.endDay) }
        p("Gym every weekday at 6 am").let { assertEquals("WEEKDAYS", it.rule); assertEquals(LocalTime.of(6, 0), it.time); assertEquals("Gym", it.title) }
        p("Read 3 to 5 pages").let { assertNull(it.time); assertEquals("Read 3 to 5 pages", it.title) }
        p("Call mum").let { assertTrue(!it.any); assertTrue(!it.saidDay) }
        assertTrue(!p("Call mum at 5").saidDay); assertTrue(p("Call mum today at 5").saidDay)
    }

    /** Pieces that these readers look for, broken in every way a tired thumb can. */
    private val bits = listOf("at", "on", "from", "to", "till", "until", "every", "by", "in", "for", "next", "last", "the", "a", "an", "remind me", "before", "after", "@", "@Asha", "@@", "#", "#x", "[", "](", "[a](focus:task/1)", "![](att:x.jpg)", "(rec:a.wav)", "[x](focus:person/a)", "today", "tomorrow", "yesterday", "monday", "sat",
        "31 feb", "30/2/26", "99/99", "0", "00", "24:00", "25:61", "12 am", "12 pm", "0:00", "13 pm", "9.75", "7 h 90", "1e9", "99999999999999999999", "-5", "\u20B9", "$", "1,00,000", "k", "300k", "paid", "spent", "got", "slept", "water", "Yoga", "yoga done", "quote", "journal:", "feb 29", "29 february 2027", "2026-13-45", "2026-02-30", "0000-00-00",
        "month", "week", "days", "year", "minutes", "h", "half", "an hour and a half", "noon", "midnight", "evening", "#Morning", "# ", "##", "\n", "\t", "\u0000", "\uD83D", "\uDE00", "\u200D", "\u0915\u094D", "\u0416", "\u0130", "...", ",", ";", ":", "-", "\u2013", "(", ")", "*", "\\", "\"", "'", "365 days", "9999 years", "in 9999999999 days", "every 0 weeks", "until 31 feb", "for 0 nights", "the 31st", "the 0th", "the 99th")

    @Test fun noTextBreaksTheReaders() {
        val r = Random(20260713); val people = LifePeople.people(items); val times = listOf(LocalTime.MIDNIGHT, LocalTime.of(23, 59), LocalTime.NOON); val days = listOf(monday, LocalDate.of(2028, 2, 29), LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 1))
        val end = System.currentTimeMillis() + 12_000; var n = 0
        while (n < 60_000 && System.currentTimeMillis() < end) {
            val s = buildString { repeat(1 + r.nextInt(9)) { append(if (r.nextInt(12) == 0) r.nextInt(100_000).toString() else bits[r.nextInt(bits.size)]); if (r.nextInt(6) != 0) append(' ') } }
            val on = days[r.nextInt(days.size)]; n++
            try {
                val plan = LifeWhen.read(s, on, times[r.nextInt(3)]); LifeWhen.say(plan)
                plan.spans.forEach { check(it.first >= 0 && it.last < s.length) { "a span outside the text" } }
                plan.minutes?.let { check(it >= 0) { "a length below zero" } }; plan.endDay?.let { check(it >= plan.day!!) { "ends before it starts" } }
                LifePlan.set(LifeItem(kind = LifeKind.EVENT, title = plan.title), LifeKind.EVENT, plan.day, plan.time, plan.minutes ?: 0, LifePlan(plan.place, listOfNotNull(plan.remind), plan.rule ?: "NONE", plan.endDay, plan.until)).let { LifePlan.of(it); it.day?.let { d -> LifePlan.expand(listOf(it), d, d + 40) } }
                LifeQuick.lines(s).forEach { l -> LifeQuick.read(l, items, emptyList(), on)?.let { d -> d.tx?.let { t -> check(t.amount.isFinite() && t.amount > 0) { "an amount that is none" } } } }
                LifeDates.parse(s, on)?.let { check(it.from <= it.to) { "a range that ends before it starts" } }
                LifePeople.find(s, people).forEach { check(it.start in 0..s.length && it.end in it.start..s.length) { "a name outside the text" } }
                val plain = LifeText.plain(s); LifeText.pictures(s); LifeText.sounds(s); LifeText.isMedia(s); LifeText.without(s, "att:x.jpg"); LifeText.plain(plain)
                LifeSections.of(s).forEach { LifeSections.text(s, it) }; LifeLogic.parseAmount(s)
            } catch (e: Throwable) { throw AssertionError("\"${s.replace("\n", "\\n")}\" on $on", e) }
        }
        assertTrue("only $n texts were tried", n > 2_000)
    }
}
