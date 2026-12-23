package app.focusproject

import app.focusproject.notes.Attachments
import android.view.KeyEvent
import app.focusproject.bubble.BackFrame
import org.robolectric.shadows.ShadowToast
import org.robolectric.Shadows.shadowOf
import org.robolectric.Robolectric
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContracts
import app.focusproject.ui.openFirst
import app.focusproject.ui.SteadyActivity
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.core.app.ApplicationProvider
import app.focusproject.data.*
import app.focusproject.life.*
import app.focusproject.notes.Recordings
import app.focusproject.notes.Shrink
import app.focusproject.stats.FocusFacts
import app.focusproject.stats.Period
import app.focusproject.stats.Stats
import app.focusproject.ui.Fold
import app.focusproject.ui.WritingLook
import app.focusproject.ui.calendar.monthDays
import app.focusproject.ui.calendar.monthWeeks
import app.focusproject.ui.life.*
import app.focusproject.ui.putLink
import app.focusproject.ui.showsPage
import app.focusproject.ui.theme.marker
import app.focusproject.ui.wholeLinks
import app.focusproject.widget.LifeTodayWidget
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random

/** Version 1.31: plans that repeat, links, the vault, lists, money and what happens to a day's photos and recordings. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class V131Test {
    private val app get() = ApplicationProvider.getApplicationContext<FocusApp>()
    private fun d(s: String) = LocalDate.parse(s).toEpochDay()
    private fun at(day: Long, h: Int, m: Int = 0) = LifeLogic.date(day).atTime(h, m).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun event(day: Long, h: Int? = null, min: Int = 60, p: LifePlan = LifePlan(), title: String = "E") = LifePlan.set(LifeItem(title = title, kind = LifeKind.EVENT), LifeKind.EVENT, day, h?.let { LocalTime.of(it, 0) }, min, p)
    private fun days(i: LifeItem, from: String, to: String) = LifePlan.expand(listOf(i), d(from), d(to)).map { LifeLogic.date(it.day!!).toString().drop(5) }

    // ---- plans ----

    @Test fun plansRepeatOnTheRightDays() {
        assertEquals("the 31st is the last day of a shorter month", listOf("01-31", "02-28", "03-31", "04-30"), days(event(d("2026-01-31"), 9, p = LifePlan(rule = "MONTHLY")), "2026-01-01", "2026-05-01"))
        assertEquals("29 February comes every year", listOf("02-29", "02-28", "02-28", "02-28", "02-29"), days(event(d("2024-02-29"), p = LifePlan(rule = "YEARLY")), "2024-01-01", "2028-12-31"))
        assertEquals("Monday, Wednesday, Friday", listOf("01-05", "01-07", "01-09", "01-12"), days(event(d("2026-01-05"), 7, p = LifePlan(rule = "DAYS:135")), "2026-01-01", "2026-01-13"))
        assertEquals("every two weeks", listOf("01-05", "01-19", "02-02"), days(event(d("2026-01-05"), 7, p = LifePlan(rule = "BIWEEKLY")), "2026-01-01", "2026-02-10"))
        assertEquals("up to a last day, without the one that was taken out", listOf("01-05", "01-07", "01-08"), days(event(d("2026-01-05"), 7, p = LifePlan(rule = "DAILY", until = d("2026-01-08"), skip = listOf(d("2026-01-06")))), "2026-01-01", "2026-02-10"))
        assertEquals("a Friday's next weekday is Monday", d("2026-01-12"), LifePlan.next("WEEKDAYS", d("2026-01-09"))); assertNull(LifePlan.next("NONE", 5))
        assertEquals("31 January, then 28 February, then 31 March", d("2026-03-31"), LifePlan.next("MONTHLY", d("2026-02-28"), d("2026-01-31")))
        // Every day it falls on keeps its hour, also where the clocks change in between.
        LifePlan.expand(listOf(event(d("2026-03-01"), 9, p = LifePlan(rule = "WEEKLY"))), d("2026-03-01"), d("2026-11-30")).forEach { assertEquals("${it.day}", at(it.day!!, 9), it.at) }
    }

    @Test fun aPlanOfSeveralDaysIsOnEachOfThem() {
        val trip = event(d("2026-05-29"), p = LifePlan(endDay = d("2026-06-01")), title = "Trip")
        val l = LifePlan.expand(listOf(trip), d("2026-05-31"), d("2026-06-30"))
        assertEquals("a month that begins in the middle of it", listOf("Trip (day 3 of 4)", "Trip (day 4 of 4)"), l.map { it.title }); assertEquals(setOf(trip.id), l.map { it.id }.toSet())
        assertEquals("an editor changes the plan, not a copy of it", trip, LifePlan.original(l[1], listOf(trip)))
    }

    @Test fun aPlanIsReadBackAsItWasWritten() {
        val r = Random(5)
        repeat(300) {
            val p = LifePlan(if (r.nextBoolean()) "Café \"Röst\", 2nd floor" else "", List(r.nextInt(4)) { r.nextInt(3000) }.distinct().sorted(), LifePlan.RULES[r.nextInt(7)].first, null, if (r.nextBoolean()) 21_000 else null, List(r.nextInt(3)) { 20_000L + it })
            val e = LifePlan.set(LifeItem(title = "x", kind = LifeKind.EVENT), LifeKind.EVENT, 20_000, LocalTime.of(r.nextInt(24), r.nextInt(60)), 45, p, 3)
            assertEquals(p.copy(until = p.until.takeIf { p.rule != "NONE" }), LifePlan.of(e)); assertEquals("3", e.tag); assertEquals(45.0, e.amount, 0.0)
            val t = LifePlan.set(e, LifeKind.TASK, 20_000, null, 45, p); assertEquals("a task keeps its rule in its tag", p.rule, t.tag); assertEquals(p.rule, LifePlan.of(t).rule); assertNull(t.at)
        }
        for (bad in listOf("{", "{\"remind\":7}", "{\"rule\":[1]}", "not json", "{\"end\":\"soon\"}")) LifePlan.of(LifeItem(kind = LifeKind.EVENT, extra = bad))
        val none = LifePlan.set(event(20_000, 9, p = LifePlan(remind = listOf(10), rule = "DAILY")), LifeKind.EVENT, null, LocalTime.NOON, 30, LifePlan(remind = listOf(10), rule = "DAILY")); assertNull("nothing repeats without a day", none.at); assertEquals("", none.extra)
        val def = LifePlan.defaults(LifeItem(kind = LifeKind.EVENT, day = 20_000, at = at(20_000, 9)), 60, 10); assertEquals(60.0, def.amount, 0.0); assertEquals(listOf(10), LifePlan.of(def).remind)
        assertEquals("what was said stays", listOf(30), LifePlan.of(LifePlan.defaults(event(20_000, 9, p = LifePlan(remind = listOf(30))), 60, 10)).remind)
    }

    @Test fun remindersComeInOrderAndOnlyOnce() {
        val day = d("2026-06-10"); val meet = event(day, 10, p = LifePlan(remind = listOf(10, 60)), title = "Meeting"); val whole = event(day, p = LifePlan(remind = listOf(0)), title = "Holiday")
        val done = LifePlan.set(LifeItem(title = "Done", kind = LifeKind.TASK, flag = true), LifeKind.TASK, day, LocalTime.of(11, 0), 0, LifePlan(remind = listOf(5)))
        val daily = event(d("2026-06-01"), 7, p = LifePlan(remind = listOf(15), rule = "DAILY"), title = "Run")
        val l = PlanAlarms.due(listOf(meet, whole, done, daily), at(day, 0), at(day + 1, 0) - 1)
        assertEquals(listOf("Run" to at(day, 6, 45), "Meeting" to at(day, 9), "Holiday" to at(day, 9), "Meeting" to at(day, 9, 50)), l.map { it.item.title to it.at }.sortedWith(compareBy({ it.second }, { it.first != "Meeting" })))
        val (a, b) = at(day, 8) to at(day, 9, 30); val all = PlanAlarms.due(listOf(meet, daily), at(day, 0), at(day + 2, 0))
        assertEquals("cut anywhere, none is lost and none comes twice", all, PlanAlarms.due(listOf(meet, daily), at(day, 0), a) + PlanAlarms.due(listOf(meet, daily), a, b) + PlanAlarms.due(listOf(meet, daily), b, at(day + 2, 0)))
        val trip = event(day, p = LifePlan(remind = listOf(10, 720)), title = "Trip")
        assertEquals("a few minutes before mean nothing for a whole day", listOf(at(day - 1, 21), at(day, 9)), PlanAlarms.due(listOf(trip), at(day - 1, 0), at(day + 1, 0)).map { it.at })
        assertEquals(listOf("On the day, 09:00", "The day before, 21:00", "The day before, 09:00", "7 days before, 09:00"), listOf(10, 720, 1440, 10080).map { LifePlan.remindName(it, true) })
        assertEquals("a day before, for a plan a week away", at(day - 1, 10), PlanAlarms.due(listOf(event(day, 10, p = LifePlan(remind = listOf(1440)))), at(day - 2, 0), at(day - 1, 12)).single().at)
    }

    @Test fun aPartyPastMidnightIsOnBothDays() {
        val day = d("2026-06-10"); val party = event(day, 22, 240, title = "Party"); val ix = DayIndex(listOf(party), emptyList(), day - 3, day + 3)
        fun blocks(on: Long, i: DayIndex = ix) = TimeBlocks.life(i.timedOn(on), on, 0, { 1 }, { 1 }).map { it.start to it.end }
        assertEquals(listOf(22 * 60 to 1440), blocks(day)); assertEquals(listOf(0 to 120), blocks(day + 1)); assertEquals(emptyList<Pair<Int, Int>>(), blocks(day + 2))
        assertEquals("also when the page begins with the second day", listOf(0 to 120), blocks(day + 1, DayIndex(listOf(party), emptyList(), day + 1, day + 7)))
        assertEquals("but it is only one plan", 1, ix.on(day).size + ix.on(day + 1).size)
        assertEquals("ending at midnight is not past it", emptyList<Pair<Int, Int>>(), TimeBlocks.life(DayIndex(listOf(event(day, 22, 120)), emptyList(), day, day + 1).timedOn(day + 1), day + 1, 0, { 1 }, { 1 }).map { it.start to it.end })
    }

    @Test fun aDayKnowsEverythingOnIt() {
        val a = d("2026-02-01"); val b = d("2026-03-31")
        val ben = LifeItem(kind = LifeKind.PERSON, title = "Ben", extra = "1990-02-14"); val leap = LifeItem(kind = LifeKind.PERSON, title = "Leap", extra = "02-29"); val gym = event(d("2026-01-05"), 7, p = LifePlan(rule = "WEEKLY"), title = "Gym")
        val x = DayIndex(listOf(ben, leap, gym), listOf(MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 40.0, day = a), MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 2.5, day = a), MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 900.0, day = a, excluded = true), MoneyTx(kind = Tx.INCOME, walletId = "w", amount = 70.0, day = a)), a, b)
        assertEquals(42.5, x.spent[a]!!, 0.0); assertEquals(listOf("Ben" to 36), x.birthdays[d("2026-02-14")]!!.map { it.first.title to it.second }); assertEquals(1, x.birthdays.values.flatten().count { it.first.title == "Leap" })
        assertEquals("every Monday of two months", 9, (a..b).sumOf { x.on(it).size }); assertTrue((a..b).filter { x.on(it).isNotEmpty() }.all { LifeLogic.date(it).dayOfWeek == DayOfWeek.MONDAY })
    }

    @Test fun aPlanMovedToAnotherDayKeepsItsHour() {
        val e = event(d("2026-03-20"), 18); val m = e.moveTo(d("2026-11-03")); assertEquals(d("2026-11-03"), m.day); assertEquals(at(d("2026-11-03"), 18), m.at)
        val loose = LifeItem(kind = LifeKind.TASK, title = "Some day").moveTo(900); assertEquals(900L, loose.day); assertNull(loose.at)
        val l = ofDay(listOf(event(900, 15, title = "b"), event(900, title = "c"), event(900, 8, title = "a"), event(899, 23, 180, title = "x")), 900); assertEquals("by the clock, then those of the whole day", listOf("a", "b", "c"), l.map { it.title })
    }

    // ---- trackers ----

    @Test fun runsOfDaysAreCountedFairly() {
        val t = LifeItem(id = "t", kind = LifeKind.TRACKER, tag = "COUNT", amount = 8.0); fun log(day: Long, v: Double, id: String = "t", made: Long = day) = LifeItem(kind = LifeKind.TRACK, ref = id, day = day, amount = v, createdAt = made)
        val by = LifeLogic.trackerDays(t, listOf(log(10, 5.0), log(10, 3.0), log(9, 9.0), log(8, 8.0), log(7, 7.0), log(10, 99.0, "other")))
        assertEquals(mapOf(10L to 8.0, 9L to 9.0, 8L to 8.0, 7L to 7.0), by); assertEquals(3, LifeLogic.trackerStreak(t, by, 10)); assertEquals("a day that is not over does not break it", 3, LifeLogic.trackerStreak(t, by, 11)); assertEquals(0, LifeLogic.trackerStreak(t, by, 12))
        val s = LifeItem(id = "s", kind = LifeKind.TRACKER, tag = "SCALE"); assertEquals("of a scale the last answer counts", 4.0, LifeLogic.trackerDays(s, listOf(log(5, 9.0, "s", 1), log(5, 4.0, "s", 2)))[5]!!, 0.0)
        val day = LifeLogic.today(); assertEquals("saved today", "saved " + LifeLogic.dayWords(day)); assertEquals("tomorrow", LifeLogic.dayWords(day + 1))
        assertEquals(listOf("Stress" to 3, "Bored after lunch" to 1), triggers(listOf("Stress", "stress.", "Long day, a lot of stress at work and no sleep", "Bored after lunch").map { LifeItem(kind = LifeKind.WARLOG, body = it) }))
    }

    @Test fun theTodayWidgetShowsRepeatsAndPlainWords() = runBlocking<Unit> {
        val life = app.life; val today = LifeLogic.today()
        life.put(event(today - 14, 7, p = LifePlan(rule = "WEEKLY"), title = "Class with [Asha](focus:person/p1)").copy(id = "w1"))
        life.put(event(today - 1, title = "Fair", p = LifePlan(endDay = today + 1)).copy(id = "w2")); life.put(event(today - 13, 8, p = LifePlan(rule = "WEEKLY"), title = "Other day").copy(id = "w3"))
        val shown = LifeTodayWidget().load(app).second.map { it.second }
        assertTrue("$shown", "Class with Asha" in shown && "Fair (day 2 of 3)" in shown && "Other day" !in shown)
    }

    @Test fun theMorningMessageNamesPapersThatRunOut() {
        val t = d("2026-06-10"); fun doc(n: String, left: Long) = LifeItem(kind = LifeKind.DOC, title = n, day = t + left)
        assertEquals(listOf("Passport runs out in 60 days", "Ticket runs out in 1 day", "Permit runs out today"), LifeReminders.compose(listOf(doc("Passport", 60), doc("Card", 45), doc("Ticket", 1), doc("Permit", 0), doc("Old", -3)), t, false))
        assertEquals("Ran out" to 2, validity(doc("x", -3), t)!!.let { it.first.take(7) to it.second }); assertEquals("1 day left" to 2, validity(doc("x", 1), t)); assertEquals(1, validity(doc("x", 90), t)!!.second); assertEquals(0, validity(doc("x", 900), t)!!.second); assertNull(validity(LifeItem(kind = LifeKind.DOC), t))
    }

    // ---- links ----

    @Test fun studyAndLifeFindEachOther() {
        val optics = "[Optics](focus:task/t1)"
        val items = listOf(LifeItem(id = "j", kind = LifeKind.JOURNAL, day = 5, body = "A slow start.\nThen $optics went well.\nDinner."), LifeItem(id = "e", kind = LifeKind.EVENT, day = 9, title = "Exam on $optics"), LifeItem(id = "o", kind = LifeKind.TASK, day = 7, title = "Buy a lens for [Physics](focus:habit/h1)"), LifeItem(id = "x", kind = LifeKind.TASK, title = "[Other](focus:task/t11)"))
        val tx = listOf(MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 250.0, day = 5, note = "Lens for $optics"), MoneyTx(kind = Tx.INCOME, walletId = "w", amount = 50.0, day = 6, note = "$optics, sold the old one"), MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 9.0, day = 6, note = "Bus"))
        val a = LifeLinks.around(items, tx, setOf("task/t1")); assertEquals(listOf("e", "j"), a.items.map { it.id }); assertEquals(200.0, a.spent, 0.0); assertEquals(listOf("e", "o", "j"), LifeLinks.around(items, tx, setOf("task/t1", "habit/h1")).items.map { it.id }); assertTrue(LifeLinks.around(items, tx, setOf("task/none")).empty)
        assertEquals("only the paragraph that is about it", "Then Optics went well.", LifeLinks.wordsAbout(items[0], setOf("task/t1"))); assertEquals("Exam on Optics", LifeLinks.wordsAbout(items[1], setOf("task/t1")))
        assertEquals(listOf("task" to "t1"), LifeLinks.ids("${items[0].body} (focus:x)")); assertEquals(0, LifeLinks.rank("Optics", "opt")); assertEquals(1, LifeLinks.rank("Wave optics", "opt")); assertEquals(2, LifeLinks.rank("Biooptics", "opt")); assertNull(LifeLinks.rank("Optics", "x"))
        // Everything kept in Life has a page to go to, and what is sealed leads only to the locked door.
        LifeKind::class.java.declaredFields.filter { it.type == String::class.java }.map { it.isAccessible = true; it.get(null) as String }.forEach { k -> assertTrue(k, LifeLinks.home(LifeItem(id = "i", kind = k, ref = "r", day = 4, tag = "MONTH", url = "att:x.jpg")).startsWith("life")) }
        assertEquals("life/vault", LifeLinks.home(LifeItem(kind = LifeKind.PASSWORD))); assertEquals("life/vault", LifeLinks.home(LifeItem(kind = LifeKind.DOC)))
    }

    @Test fun theCursorStaysRightAroundLinks() {
        val people = listOf(LifeItem(kind = LifeKind.PERSON, title = "Asha Rao")); val r = Random(11)
        val parts = listOf("[Optics](focus:task/a1)", "@Asha Rao", " and ", "\n", "walk", "[](x)", "[a](focus:habit/b)", "(", "@", "x ")
        repeat(400) {
            val text = List(r.nextInt(8)) { parts[r.nextInt(parts.size)] }.joinToString("")
            val marks = if (text.length > 4) listOf(0..2, 3 until text.length) else emptyList()
            val t = WritingLook(people, Color.Red, Color.Gray, marks, Color.Yellow).filter(AnnotatedString(text)); val m = t.offsetMapping; val shown = t.text.length
            var last = 0
            for (o in 0..text.length) { val x = m.originalToTransformed(o); assertTrue("$text at $o: $x", x in last..shown); last = x }
            last = 0
            for (o in 0..shown) { val x = m.transformedToOriginal(o); assertTrue("$text back from $o: $x", x in last..text.length); last = x }
            assertEquals("the end is the end", text.length, m.transformedToOriginal(shown)); assertFalse("no address is shown", "](focus:" in t.text.text)
        }
        val typed = TextFieldValue("Read @opt later", TextRange(9)); val done = putLink(typed, LifePeople.typingLong(typed.text, 9)!!, LifeLinks.Target("task", "t1", "Optics [2]", ""))
        assertEquals("Read [Optics (2)](focus:task/t1) later", done.text); assertEquals("behind the link and its space", done.text.indexOf("later"), done.selection.end)
        val end = done.text.indexOf(")", 20) + 1; val one = TextFieldValue(done.text.removeRange(end - 1, end), TextRange(end - 1)); val gone = wholeLinks(TextFieldValue(done.text, TextRange(end)), one)
        assertEquals("one backspace takes the whole link", "Read  later", gone.text); assertEquals(5, gone.selection.end)
    }

    // ---- the vault ----

    @Test fun aSecretKeepsWhatItHad() {
        var s = Secret("me", "one", "a \"note\"\nwith lines", "12/29", "123", "0000", 5); assertEquals(s, Secret.of(s.json()))
        assertEquals("the same password is not a new one", s, s.withPass("one", 9)); (2..9).forEach { s = s.withPass("p$it", it.toLong()) }
        assertEquals(listOf("p8", "p7", "p6", "p5", "p4"), s.old.map { it.pass }); assertEquals(9L, s.since); assertEquals(s, Secret.of(s.json())); assertEquals("a box from the first version", Secret("u", "p", "n"), Secret.of("{\"u\":\"u\",\"p\":\"p\",\"n\":\"n\"}"))
        assertEquals("4111 1111 1111 1111", Secret.grouped("4111111111111111")); assertEquals("3782 822463 10005", Secret.grouped("378282246310005")); assertEquals("12 34", Secret.grouped("12 34"))
        assertEquals(listOf("Visa", "Mastercard", "Mastercard", "Amex", "Mir", "RuPay", ""), listOf("4111", "5500", "2221", "3782", "2200", "6071", "").map { Secret.brand(it) })
    }

    @Test fun passwordsAreJudgedFairly() {
        fun g(p: String) = PasswordCheck.grade(p)
        val easy = listOf("", "123456", "password", "Password1", "qwerty123", "aaaaaaaaaaaa", "abcdefghijkl", "P@ssw0rd!"); easy.forEach { assertTrue("$it is ${g(it)}", g(it) <= PasswordCheck.Grade.WEAK) }
        repeat(60) { n -> val p = PasswordCheck.make(18); assertEquals(18, p.length); assertTrue(p, g(p) >= PasswordCheck.Grade.GOOD); assertTrue(p, p.any { it.isUpperCase() } && p.any { it.isLowerCase() } && p.any { it.isDigit() } && p.any { !it.isLetterOrDigit() }); assertTrue(p, p.none { it in "0O1lI" })
            assertTrue(PasswordCheck.make(8 + n % 12, digits = false, signs = false).all { it.isLetter() }); val say = PasswordCheck.make(20, say = true); assertTrue(say, Regex("([a-z]{4}-){4}\\d\\d").matches(say)) }
        val h = PasswordCheck.health(listOf(Triple("a", "Bank", "Same-Long-Phrase-77x"), Triple("b", "Shop", "Same-Long-Phrase-77x"), Triple("c", "Mail", "123456"), Triple("d", "Blog", "zT7#pQ2!vK9@mN4$"), Triple("e", "Empty", "")))
        assertEquals(setOf("c"), h.weak); assertEquals(mapOf("a" to listOf("Shop"), "b" to listOf("Bank")), h.twice); assertEquals(4, h.of); assertEquals(25, h.score); assertEquals(100, PasswordCheck.health(emptyList()).score)
    }

    @Test fun theVaultLocksItselfAndOnlyItsPhraseOpensIt() {
        val p = app.prefs; LifeVault.setUp(p, "green river 9"); LifeVault.openFor = 60_000
        val box = LifeVault.encryptText("secret"); assertEquals("secret", LifeVault.decryptText(box)); assertFalse("never the same twice", box == LifeVault.encryptText("secret"))
        ShadowSystemClock.advanceBy(Duration.ofSeconds(50)); assertTrue(LifeVault.unlocked); LifeVault.touch(); ShadowSystemClock.advanceBy(Duration.ofSeconds(50)); assertTrue("touched since", LifeVault.unlocked); assertEquals(10_000L, LifeVault.left)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(11)); assertFalse(LifeVault.unlocked); assertTrue("closed for good", runCatching { LifeVault.decryptText(box) }.isFailure); assertNull(Secret.open(LifeItem(kind = LifeKind.PASSWORD, extra = box)))
        assertFalse(LifeVault.unlock(p, "green river 8")); assertTrue(LifeVault.unlock(p, "green river 9")); assertEquals("secret", LifeVault.decryptText(box))
        val b = android.util.Base64.decode(box, android.util.Base64.NO_WRAP).also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }; assertTrue("a box that was tampered with does not open", runCatching { LifeVault.decrypt(b) }.isFailure)
        LifeVault.lock(); LifeVault.openFor = 5 * 60_000L
        assertEquals(listOf(DocShelf.IDENTITY, DocShelf.MONEY, DocShelf.HEALTH, DocShelf.STUDY, DocShelf.TRAVEL, DocShelf.OTHER), listOf("My_Passport_scan.pdf", "bank-statement-may.pdf", "Blood test.pdf", "Marksheet 12.jpg", "Flight ticket.pdf", "IMG_2210.jpg").map { DocShelf.guess(it) })
    }

    // ---- shelves ----

    @Test fun listsAndBooksReadAsMeant() {
        assertEquals(listOf("milk", "eggs", "brown bread"), listParts("milk, eggs and brown bread")); assertEquals(listOf("Sandwich"), listParts(" - Sandwich ")); assertEquals(emptyList<String>(), listParts(" , "))
        val items = listOf(LifeItem(kind = LifeKind.LISTNAME, title = "Groceries"), LifeItem(kind = LifeKind.LISTITEM, title = "milk", tag = "groceries "), LifeItem(kind = LifeKind.LISTITEM, title = "Dune", tag = "To watch")); assertEquals(setOf("groceries", "to watch"), listNames(items).map { it.lowercase() }.toSet()); assertEquals(2, listNames(items).size)
        val b = LifeItem(kind = LifeKind.BOOK, title = "Dune", tag = "TO_READ"); val r = bookTo(b, "READING"); assertNotNull(r.at); assertNull(r.day); val f = bookTo(r.copy(amount2 = 40.0), "DONE"); assertEquals(LifeLogic.today(), f.day); assertEquals(100.0, f.amount2, 0.0); assertEquals(r.at, f.at)
        assertEquals("read again from the start", 0.0, bookTo(f, "READING").amount2, 0.0); assertEquals(f, bookTo(f, "DONE"))
        assertEquals("Woke early. Then a walk.", opening("# Morning\n![](att:a.jpg)\nWoke early.\n\nThen a walk.")); assertEquals(setOf(HomeCard.MONEY, HomeCard.QUOTE), HomeCard.hidden("MONEY,QUOTE,GONE,"))
        val page = "<html><head><style>p{}</style><script>var a='<p>no</p>'</script></head><nav><p>Menu one two three four five six seven eight nine</p></nav><body>" + listOf("first", "second", "third", "fourth").joinToString("") { "<p>The $it real paragraph has quite a few words in it &amp; says something.</p>" } + "</body></html>"
        val w = app.links.words(page)!!; assertTrue(w, w.startsWith("The first real paragraph") && "& says" in w && "Menu" !in w && "no</p>" !in w); assertNull(app.links.words("<p>Too short.</p>"))
    }

    // ---- money ----

    @Test fun categoriesLookTheSameEverywhere() {
        val food = LifeItem(id = "f", kind = LifeKind.CATEGORY, title = "Food and drink"); val coffee = LifeItem(id = "c", kind = LifeKind.CATEGORY, title = "Coffee", ref = "f"); val odd = LifeItem(id = "o", kind = LifeKind.CATEGORY, title = "Zzyzx"); val cats = listOf(food, coffee, odd).associateBy { it.id }
        val f = MoneyLook.of(food, cats); assertEquals("food", f.icon); assertEquals("a subcategory has its own picture in its parent's colour", MoneyLook.Look("cafe", f.color), MoneyLook.of(coffee, cats))
        val mine = MoneyLook.Look("pets", 2); assertEquals(mine, MoneyLook.of(food.copy(extra = MoneyLook.write(mine)), cats)); assertEquals(mine, MoneyLook.chosen(MoneyLook.write(mine))); assertNull(MoneyLook.chosen("look:gone:1")); assertNull(MoneyLook.chosen("")); assertTrue(MoneyLook.of(odd, cats).color in 0..7); assertEquals(-1, MoneyLook.of(null, cats).color)
    }

    @Test fun theBalanceNoticeSaysWhatIsTrue() {
        val w = LifeItem(id = "w", kind = LifeKind.WALLET, title = "Cash", amount = 1000.0); val v = LifeItem(id = "v", kind = LifeKind.WALLET, title = "Bank", amount = 500.0); val hidden = LifeItem(id = "h", kind = LifeKind.WALLET, title = "Savings", amount = 9000.0, flag = true); val t = d("2026-06-10")
        val tx = listOf(MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 100.0, day = t), MoneyTx(kind = Tx.EXPENSE, walletId = "v", amount = 30.0, day = t - 3), MoneyTx(kind = Tx.TRANSFER, walletId = "w", toWalletId = "v", amount = 200.0, day = t), MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 7.0, day = t - 40))
        val one = WalletNotice.text("w", listOf(w, v, hidden), tx, t)!!; assertTrue(one.title, one.title.startsWith("Cash") && one.title.endsWith(LifeLogic.cash(693.0))); assertEquals("Today ${LifeLogic.cash(100.0)} spent, this month ${LifeLogic.cash(100.0)}", one.body)
        val all = WalletNotice.text("total", listOf(w, v, hidden), tx, t)!!; assertTrue(all.title, all.title.endsWith(LifeLogic.cash(1363.0))); assertEquals("Today ${LifeLogic.cash(100.0)} spent, this month ${LifeLogic.cash(130.0)}", all.body)
        assertNull(WalletNotice.text("", listOf(w), tx, t)); assertNull("its wallet is gone", WalletNotice.text("x", listOf(w), tx, t))
    }

    // ---- a day's photos and recordings ----

    @Test fun aDaysPhotosAndRecordingsGoWithIt() = runBlocking {
        val life = app.life; val a = d("2026-04-02"); val b = d("2026-04-09")
        fun rec(day: Long, name: String) = File(Recordings.dir(app, "life-$day").apply { mkdirs() }, name).apply { writeBytes(ByteArray(3244)) }
        rec(a, "20260402-080000.wav"); rec(a, "20260402-090000.m4a"); rec(b, "20260402-080000.wav")
        life.put(LifeItem(kind = LifeKind.PHOTO, day = a, url = "att:p1.jpg")); life.put(LifeItem(kind = LifeKind.PHOTO, day = a, url = "att:loose.jpg"))
        life.saveEntryText(a, "Before\n![Us](att:p1.jpg)\nAfter\n[Recording](rec:20260402-080000.wav)\n[Recording](rec:20260402-090000.m4a)", ""); life.saveEntryText(b, "Already here", "")
        life.moveEntry(a, b); assertNull(life.journal(a)); val text = life.journal(b)!!.body
        assertEquals("Already here\n\nBefore\n![Us](att:p1.jpg)\nAfter\n[Recording](rec:20260402-080000-2.wav)\n[Recording](rec:20260402-090000.m4a)", text)
        LifeText.sounds(text).forEach { assertNotNull(it, Recordings.find(app, "life-$b", it)) }; assertEquals(0, Recordings.list(app, "life-$a").size); assertEquals("nothing was written over", 3, Recordings.list(app, "life-$b").size)
        assertEquals(setOf("att:p1.jpg", "att:loose.jpg"), life.itemsNow().filter { it.kind == LifeKind.PHOTO && it.day == b }.map { it.url }.toSet())
        assertNotNull("found again after it was made smaller", Recordings.find(app, "life-$b", "20260402-090000.wav"))
        val p1 = life.itemsNow().first { it.url == "att:p1.jpg" }; life.movePhoto(p1, a); assertEquals("a photo that moves leaves the text", false, "p1.jpg" in life.journal(b)!!.body); assertEquals(a, app.db.life().item(p1.id)!!.day)
        life.deletePhoto(life.itemsNow().first { it.url == "att:loose.jpg" }); assertEquals(1, life.itemsNow().count { it.kind == LifeKind.PHOTO })
    }

    @Test fun smallerSizesAreGuessedWell() {
        val film = Shrink.Clip(1920, 1080, 60_000, 90_000_000); assertTrue(Shrink.worth(film, 720)); assertTrue(Shrink.guessVideo(film, 720) in 15_000_000..19_000_000); assertFalse("already small", Shrink.worth(Shrink.Clip(1280, 720, 60_000, 15_000_000), 720)); assertTrue("never bigger than it was", Shrink.guessVideo(Shrink.Clip(640, 360, 60_000, 1_000_000), 1080) <= 1_000_000)
        val x = FloatArray(48_000) { kotlin.math.sin(it * 0.02f) }; val y = Shrink.resample(x, 48_000, 16_000); assertEquals(16_000, y.size); for (i in 0 until 16_000 step 997) assertEquals(x[i * 3], y[i], 0.001f); assertEquals(24_000, Shrink.resample(FloatArray(8_000), 8_000, 24_000).size); assertEquals(0, Shrink.resample(FloatArray(0), 8_000, 16_000).size)
    }

    // ---- calendar, colours, days off, errors ----

    @Test fun everyMonthFitsItsWeeks() {
        for (first in listOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY, DayOfWeek.SATURDAY)) for (n in 0L until 60) { val m = YearMonth.of(2024, 1).plusMonths(n); val days = monthDays(m, first); val weeks = monthWeeks(m, first)
            assertEquals(first, days[0].dayOfWeek); assertTrue("$m has its first day", m.atDay(1) in days.take(7)); assertTrue("$m has its last day", m.atEndOfMonth() in days.take(weeks * 7)); assertTrue("$m has no empty week", m.atEndOfMonth() in days.subList((weeks - 1) * 7, weeks * 7)) }
    }

    @Test fun wordsCanBeReadOnEveryColour() {
        fun contrast(a: Color, b: Color): Float { val x = a.luminance(); val y = b.luminance(); return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f) }
        for (ground in listOf(Color(0xFFFBF8FF), Color(0xFF121318))) for (c in LifeArea.entries.map { it.color } + Shelf.entries.map { it.tint } + DocShelf.entries.map { it.tint }) assertTrue("$c on $ground", contrast(c.readableOn(ground), ground) >= 4.5f)
        // What lies under marked words, in every project colour.
        for (dark in listOf(false, true)) for (seed in listOf(0xFF3F51B5, 0xFF2E7D32, 0xFFB71C1C, 0xFFFFEB3B, 0xFF000000, 0xFFFFFFFF, 0xFF6D4C41, 0xFF00BCD4)) { val s = dynamicColorScheme(Color(seed), dark, style = PaletteStyle.Fidelity)
            val m = s.marker; assertTrue("$seed dark=$dark: ${contrast(s.onSurface, m)}", contrast(s.onSurface, m) >= 4.5f); assertEquals("solid", 1f, m.alpha, 0f) }
    }

    @Test fun aRowThatLeavesFoldsUpWhereItWas() {
        val f = Fold<String> { it }; f.take(listOf("a", "b", "c", "d")); assertEquals(listOf("a", "b", "c", "d"), f.drawn); assertTrue("nothing moves the first time", f.states.values.all { it.isIdle && it.currentState })
        // Ticked off in the middle, at the start and at the end: each stays by the neighbour it had, on its way out.
        f.take(listOf("a", "c", "d")); assertEquals(listOf("a", "b", "c", "d"), f.drawn); assertFalse(f.states.getValue("b").targetState)
        f.take(listOf("c")); assertEquals(listOf("a", "b", "c", "d"), f.drawn); assertEquals(setOf("a", "b", "d"), f.states.filterValues { !it.targetState }.keys)
        // One that comes back while it is leaving turns round, a new one unfolds.
        f.take(listOf("b", "c", "e")); assertTrue(f.states.getValue("b").targetState); val e = f.states.getValue("e"); assertTrue(!e.currentState && e.targetState); assertEquals(listOf("a", "b", "c", "d", "e").sorted(), f.drawn.sorted()); assertEquals("each once", f.drawn.size, f.drawn.toSet().size)
        assertTrue("those that stay keep their order", f.drawn.filter { it in setOf("b", "c", "e") } == listOf("b", "c", "e"))
        // Those that are gone are forgotten at the next change.
        val g = Fold<String> { it }; g.take(listOf("a")); g.states["a"] = MutableTransitionState(false); g.take(listOf("b")); assertEquals(listOf("b"), g.drawn); assertEquals(setOf("b"), g.states.keys)
        // Whatever happens, every row of now is drawn once and in order.
        val r = Random(4); val h = Fold<Int> { "$it" }; repeat(300) { val now = (0 until 12).shuffled(r).take(r.nextInt(13)); h.take(now); assertEquals(now, h.drawn.filter { it in now }); assertEquals(h.drawn.size, h.drawn.toSet().size); assertTrue(h.drawn.all { "$it" in h.states }) }
    }

    @Test fun oneBadDayOffDoesNotLoseTheOthers() {
        app.prefs.offDays = "{\"2026-01-05\":\"Sick\",\"soon\":\"x\",\"2026-13-40\":\"y\"}"; assertEquals(mapOf(LocalDate.parse("2026-01-05") to "Sick"), OffDays.load(app.prefs).toMap())
        OffDays.set(app.prefs, LocalDate.parse("2026-01-06"), " "); assertEquals("Other", OffDays.load(app.prefs)[LocalDate.parse("2026-01-06")]); app.prefs.offDays = "broken"; assertTrue(OffDays.load(app.prefs).isEmpty()); app.prefs.offDays = ""
    }

    @Test fun aPageIsKnownByWhatItShows() {
        fun shows(pattern: String?, to: String, vararg args: Pair<String, String>) = showsPage(pattern, android.os.Bundle().apply { args.forEach { (k, v) -> putString(k, v) } }, to)
        val entry = "life/entry/{day}?tab={tab}&voice={voice}"
        assertTrue(shows(entry, "life/entry/20809", "day" to "20809", "tab" to "", "voice" to ""))
        assertFalse("another day is another page", shows(entry, "life/entry/20808", "day" to "20809", "tab" to "", "voice" to ""))
        assertFalse("so is dictating", shows(entry, "life/entry/20809?voice=1", "day" to "20809", "tab" to "", "voice" to ""))
        assertTrue(shows("life/item/{id}", "life/item/a:b%20c", "id" to "a:b c")); assertFalse(shows("life/item/{id}", "life/item/a:d", "id" to "a:b"))
        assertTrue(shows("start/{taskId}?sub={sub}", "start/t1", "taskId" to "t1")); assertFalse(shows("start/{taskId}?sub={sub}", "start/t1?sub=s", "taskId" to "t1"))
        assertFalse(shows("note/{id}", "task/x", "id" to "x")); assertFalse(shows(null, "home")); assertTrue(shows("home", "home"))
        assertTrue("left out is the usual part", showsPage("task/{id}?tab={tab}", android.os.Bundle().apply { putString("id", "x"); putString("tab", "notes") }, "task/x") { "notes" })
    }

    @Test fun aCancelledJobEndsAndAFailedOneIsQuiet() {
        assertNull(quietly { error("no") }); assertEquals(3, quietly { 3 }); assertTrue("a cancellation goes on", runCatching { quietly { throw CancellationException("gone") } }.exceptionOrNull() is CancellationException)
        assertNull("too slow is only a failure", runBlocking { quietly { withTimeout(1) { kotlinx.coroutines.delay(5_000) } } }); assertTrue(runCatching { Result.failure<Int>(CancellationException("gone")).unlessCancelled() }.isFailure); assertTrue(Result.failure<Int>(IllegalStateException()).unlessCancelled().isFailure)
        assertTrue(runBlocking { runCatching { withTimeout(1) { kotlinx.coroutines.delay(5_000) } } }.unlessCancelled().exceptionOrNull() is TimeoutCancellationException)
    }

    @Test fun theStudyHomeCountsWhatStatisticsCounts() {
        val r = Random(2); val today = LocalDate.now(); val zone = java.time.ZoneId.systemDefault(); val now = System.currentTimeMillis()
        val rows = (0 until 200).flatMap { n -> val s = today.minusDays(r.nextLong(150)).atTime(r.nextInt(23), r.nextInt(60)).atZone(zone).toInstant().toEpochMilli(); val e = s + (5 + r.nextLong(50)) * 60_000
            if (e > now) emptyList() else listOf(SegmentRow("g$n", "s$n", SegmentType.FOCUS, s, e, null, "t", "h", "f", "p")) }
        val w = FocusFacts.window(today); val f = FocusFacts.of(rows.filter { it.startedAt < w.to && it.endedAt!! > w.from }, rows.map { FocusSpan(it.startedAt, it.endedAt) }, w, emptySet(), now); val whole = Stats.compute(rows, emptyList(), emptyMap(), Stats.window(Period.DAY, today), now)
        assertEquals(FocusFacts.DAYS, f.days.size); assertEquals(today, f.days.last().first); assertEquals(whole.focusMs, f.todayMs); assertEquals(Stats.streaks(rows, today, now).first, f.streak)
    }

    @Test fun backClosesTheOpenBallAndIsLeftToTheAppBelowOtherwise() {
        var open = true; var closed = 0; val f = BackFrame(app, { open }) { closed++; open = false }
        fun back(what: Int) = f.dispatchKeyEvent(KeyEvent(what, KeyEvent.KEYCODE_BACK))
        assertTrue(back(KeyEvent.ACTION_DOWN)); assertEquals("on letting go, as everywhere", 0, closed); assertTrue(back(KeyEvent.ACTION_UP)); assertEquals(1, closed)
        assertFalse(back(KeyEvent.ACTION_DOWN)); assertFalse(back(KeyEvent.ACTION_UP)); assertEquals(1, closed)
        // In a window: it asks when it opens and stops asking when it closes, as often as wanted.
        val c = Robolectric.buildActivity(android.app.Activity::class.java).setup(); c.get().setContentView(f); shadowOf(android.os.Looper.getMainLooper()).idle()
        repeat(3) { open = !open; f.listen() }; c.pause().stop().destroy()
    }

    @Test fun aFullPhoneLeavesNoHalfOfAPicture() {
        val f = File(app.cacheDir, "new.jpg"); fun fails(write: (java.io.OutputStream) -> Boolean) = runCatching { Attachments.whole(f, write) }.exceptionOrNull()?.message
        // Android's picture writer answers false; a plain copy throws.
        assertEquals("There is not enough free space on this phone", fails { it.write(ByteArray(500)); false }); assertFalse(f.exists())
        assertEquals("ENOSPC", fails { it.write(ByteArray(500)); throw java.io.IOException("ENOSPC") }); assertFalse(f.exists())
        assertNull(fails { it.write(ByteArray(500)); true }); assertEquals(500, f.length())
    }

    @Test fun aPhoneWithoutAFileAppOrACameraSaysSo() {
        shadowOf(app as android.app.Application).checkActivities(true)
        val a = Robolectric.buildActivity(PickActivity::class.java).setup().get(); fun idle() = shadowOf(android.os.Looper.getMainLooper()).idle()
        a.pick.launch(null); idle(); assertEquals("It is as if the person had gone back", listOf<Any?>(null), a.got); assertTrue(ShadowToast.getTextOfLatestToast().contains("No app for files"))
        a.pick.launch(null); idle(); assertEquals("And can be asked again", listOf<Any?>(null, null), a.got)
        a.camera.launch(android.net.Uri.parse("content://x/y")); idle(); assertEquals(false, a.got.last()); assertTrue(ShadowToast.getTextOfLatestToast().contains("camera"))
        // Whoever has another way still gets to know.
        for (i in listOf<() -> Unit>({ a.admin.launch(Intent("no.such").putExtra(SteadyActivity.OWN_WAY, true)) }, { a.startActivity(Intent("no.such")) })) assertTrue(runCatching { i() }.exceptionOrNull() is android.content.ActivityNotFoundException)
        assertFalse(a.openFirst(Intent("no.such"), Intent("no.such.either"))); assertTrue(a.openFirst(Intent("no.such"), Intent(a, MainActivity::class.java)))
    }
}

class PickActivity : SteadyActivity() {
    val got = mutableListOf<Any?>()
    val pick = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { got += it }
    val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { got += it }
    val admin = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { got += it }
}
