package app.focusproject

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.focusproject.ai.AssistantPrefs
import app.focusproject.api.Actions
import app.focusproject.data.AppDatabase
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.OffDays
import app.focusproject.data.SegmentRow
import app.focusproject.data.SegmentType
import app.focusproject.data.TrashBox
import app.focusproject.data.TrashKind
import app.focusproject.data.Tx
import app.focusproject.life.DayFacts
import app.focusproject.life.LifeDates
import app.focusproject.life.LifeDay
import app.focusproject.life.LifeFacts
import app.focusproject.life.LifeIndex
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifePeople
import app.focusproject.life.LifeQuick
import app.focusproject.life.LifeReport
import app.focusproject.life.LifeSections
import app.focusproject.life.ReportReview
import app.focusproject.life.TimeBlocks
import app.focusproject.ui.life.repeating
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import kotlin.random.Random

/** Life, rebuilt in 1.30: people, sections, time blocks, quick add, search, subscriptions, report, recycle bin. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class V130Test {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)
    private val app get() = ApplicationProvider.getApplicationContext<FocusApp>()
    private val monday = LocalDate.of(2026, 12, 21)
    private val today = monday.toEpochDay()
    private fun person(name: String, id: String = name) = LifeItem(id = id, kind = LifeKind.PERSON, title = name)

    @Test fun migration16to17KeepsEverything() {
        helper.createDatabase("m17.db", 16).apply {
            execSQL("INSERT INTO money_tx (id,kind,walletId,amount,day,note,person,eventTag,excluded,createdAt,updatedAt) VALUES ('t','EXPENSE','w',5.0,1,'x','','',0,1,1)")
            close()
        }
        helper.runMigrationsAndValidate("m17.db", 17, true).close()
        val db = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java, "m17.db").allowMainThreadQueries().build()
        runBlocking { val t = db.life().liveTx().single(); assertEquals(5.0, t.amount, 0.0); assertFalse(t.avoidable); assertFalse(t.waste); assertTrue(db.life().allTrash().isEmpty()) }
        db.close()
    }

    // ---- people ----

    @Test fun mentionsFindTheRightPerson() {
        val people = listOf(person("Asha"), person("Asha Rao"), person("Ravi Kumar"), person("Zoë"))
        fun names(s: String) = LifePeople.find(s, people).map { it.person?.title ?: "?${it.name}" }
        assertEquals(listOf("Asha Rao", "Asha"), names("Lunch with @Asha Rao, then @asha called"))
        assertEquals(listOf("Ravi Kumar"), names("(@Ravi) paid"))
        assertEquals(listOf("Zoë", "?Meera"), names("@zoë and @Meera"))
        assertTrue(names("mail me at a.b@asha.com").isEmpty())
        assertEquals(listOf("?Ashanti"), names("@Ashanti"))
        assertEquals(listOf("Meera"), LifePeople.unknown("@Meera and @meera and @Asha", people))
    }

    @Test fun aNewNameIsTakenEverywhere() = runBlocking {
        val life = app.life; val p = life.put(person("Asha Rao", "rn")); val other = life.put(person("Asha Rao Iyer", "rn2"))
        val e = life.put(LifeItem(kind = LifeKind.QUOTE, title = "x", body = "@Asha Rao, then @asha rao iyer. mail asha@rao.in and Asha Rao without the sign"))
        val debt = life.put(LifeItem(kind = LifeKind.DEBT, title = "Asha Rao", amount = 5.0)); val pay = life.putTx(MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 1.0, day = today, note = "Tea with @Asha Rao", person = "Ravi, Asha Rao"))
        life.put(p.copy(title = "Asha Menon"))
        val dao = app.db.life()
        assertEquals("@Asha Menon, then @asha rao iyer. mail asha@rao.in and Asha Rao without the sign", dao.item(e.id)!!.body)
        assertEquals("Asha Menon", dao.item(debt.id)!!.title); assertEquals("Asha Rao Iyer", dao.item(other.id)!!.title)
        assertEquals("Tea with @Asha Menon", dao.tx(pay.id)!!.note); assertEquals("Ravi, Asha Menon", dao.tx(pay.id)!!.person)
        listOf(p.id, other.id, e.id, debt.id).forEach { life.delete(it) }; life.deleteTx(pay.id)
    }

    @Test fun typingAnAtSignOffersAndCompletesNames() {
        val people = listOf(person("Asha Rao"), person("Ravi Kumar"))
        // In the middle of a text, not only at its end: this is what was broken.
        val text = "Met @as at the station"
        val t = LifePeople.typing(text, 7, people)!!
        assertEquals("as", t.query)
        assertEquals(listOf("Asha Rao"), LifePeople.suggest(t, people).map { it.title })
        val (done, cursor) = LifePeople.complete(text, t, 7, "Asha Rao")
        assertEquals("Met @Asha Rao at the station", done); assertEquals("Met @Asha Rao ".length, cursor)
        assertEquals(2, LifePeople.suggest(LifePeople.typing("@", 1, people)!!, people).size)
        assertEquals(listOf("Ravi Kumar"), LifePeople.suggest(LifePeople.typing("@kum", 4, people)!!, people).map { it.title })
        assertNull(LifePeople.typing("a@b", 3, people)); assertNull(LifePeople.typing("@Asha Rao went", 14, people)); assertNull(LifePeople.typing("no", 2, people))
        assertNotNull(LifePeople.typing("@Asha R", 7, people)); assertNotNull(LifePeople.typing("@Newname", 8, people))
    }

    @Test fun aPersonsPageHoldsEverythingAboutThem() {
        val p = person("Asha Rao"); val q = person("Asha Roy")
        val items = listOf(p, q,
            LifeItem(kind = LifeKind.JOURNAL, day = today - 3, body = "Tea with @Asha Rao"), LifeItem(kind = LifeKind.JOURNAL, day = today - 2, body = "Tea with @Asha Roy"),
            LifeItem(kind = LifeKind.PHOTO, day = today - 1, body = "@Asha Rao on the hill", url = "x"), LifeItem(kind = LifeKind.EVENT, day = today + 4, title = "Movie with @Asha Rao"),
            LifeItem(kind = LifeKind.DEBT, title = "Asha Rao", amount = 100.0))
        val tx = listOf(MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 50.0, day = today - 5, person = "Asha Rao"), MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 60.0, day = today, note = "gift for @Asha Roy"))
        val page = LifePeople.page(p, items, tx)
        assertEquals(1, page.entries.size); assertEquals(1, page.photos.size); assertEquals(1, page.plans.size); assertEquals(1, page.debts.size); assertEquals(50.0, page.payments.single().amount, 0.0)
        assertEquals(today - 1, page.lastDay(today))
        assertEquals(1, LifePeople.page(q, items, tx).payments.size)
        val touch = items.map { if (it.id == p.id) it.copy(amount = 1.0) else it }
        assertEquals(listOf("Asha Rao" to 1L), LifePeople.overdue(touch, tx, today).map { it.first.title to it.second })
    }

    // ---- sections ----

    @Test fun headingsMakeSectionsAndEditingOneLeavesTheRest() {
        val body = "Woke early.\n\n# Job\nMeeting.\n## Detail\nLong one.\n\n# Home\nCooked."
        val s = LifeSections.of(body)
        assertEquals(listOf("", "Job", "Home"), s.map { it.title })
        assertEquals("Meeting.\n## Detail\nLong one.", LifeSections.text(body, s[1]))
        val changed = LifeSections.replace(body, s[1], "Quiet day.")
        assertEquals("Woke early.\n\n# Job\nQuiet day.\n\n# Home\nCooked.", changed)
        assertEquals("", LifeSections.text("# Job\n", LifeSections.of("# Job\n").single()))
        assertTrue(LifeSections.of("no headings, only a #tag").isEmpty())
        assertEquals("# Health\n", LifeSections.add("", "Health"))
        // Any text: the pieces always make the whole again.
        val r = Random(7)
        repeat(300) {
            val b = (0 until r.nextInt(1, 12)).joinToString("\n") { listOf("# A", "## b", "text", "", "# Job #", "#tag here").random(r) }
            val l = LifeSections.of(b)
            if (l.isNotEmpty()) assertTrue(b, l.first().start == 0 || b.substring(0, l.first().start).isBlank())
            if (l.isNotEmpty()) assertEquals(b, l.last().end, b.length)
            l.zipWithNext().forEach { (x, y) -> assertEquals(b, x.end, y.start) }
        }
    }

    @Test fun nothingWrittenElsewhereIsLostWhileTheEditorIsOpen() = runBlocking {
        val a = app; val d = today - 900
        assertEquals("One", a.life.saveEntryText(d, "One", ""))
        a.life.addToJournal(d, "Shared text")
        assertEquals("One two\n\nShared text", a.life.saveEntryText(d, "One two", "One"))
        a.life.addToJournal(d, "Fixed the bug", section = "Job"); a.life.addToJournal(d, "Second", section = "job")
        val e = a.life.journal(d)!!
        assertTrue(e.body.endsWith("# Job\nFixed the bug\nSecond")); assertEquals(1, a.db.life().ofKind(LifeKind.JOURNAL).count { it.day == d })
        // A name as people and assistants write it; one that cannot be found again as a heading does not cost the words.
        a.life.addToJournal(d, "Third", section = " # Job "); a.life.addToJournal(d, "Kept too", section = "C#")
        a.life.journal(d)!!.body.let { assertTrue(it, "Second\nThird" in it && it.endsWith("Kept too")) }
    }

    // ---- time blocks ----

    private fun at(h: Int, m: Int = 0) = LifeLogic.startOf(today) + (h * 60 + m) * 60_000L
    private fun seg(session: String, from: Long, to: Long?, type: String = SegmentType.FOCUS) = SegmentRow("s$from", session, type, from, to, null, "t", "h", "p", "pr")
    private fun blocks(vararg r: SegmentRow) = TimeBlocks.sessions(r.toList(), at(0), at(24), at(23), { "Study" }, { "" }, { 1 })

    @Test fun oneSessionIsOneBlockAndShortBreaksDoNotPushItAside() {
        // 25 minutes, a 5 minute break, 25 minutes, then another session right after: three things in a row, one lane.
        val b = blocks(seg("a", at(9), at(9, 25)), seg("a", at(9, 25), at(9, 30), SegmentType.BREAK), seg("a", at(9, 30), at(9, 55)), seg("b", at(9, 55), at(9, 58)), seg("c", at(9, 58), at(11)))
        assertEquals(listOf(540 to 595, 595 to 598, 598 to 660), b.map { it.start to it.end })
        assertEquals(50, b[0].focus); assertEquals(listOf(565..570), b[0].breaks)
        assertTrue(TimeBlocks.lanes(b).all { it == 0 to 1 })
    }

    @Test fun onlyRealOverlapMakesLanes() {
        fun k(s: Int, e: Int) = TimeBlocks.Block("$s", "x", "", s, e, 0, "x")
        assertEquals(listOf(0 to 2, 1 to 2, 0 to 1), TimeBlocks.lanes(listOf(k(60, 120), k(90, 100), k(120, 180))))
        val r = Random(3)
        repeat(200) {
            val l = (0 until r.nextInt(1, 14)).map { val s = r.nextInt(0, 1300); k(s, s + r.nextInt(1, 120)) }.sortedBy { it.start }
            val lanes = TimeBlocks.lanes(l)
            for (i in l.indices) {
                assertTrue(lanes[i].first < lanes[i].second)
                val clash = l.indices.filter { j -> j != i && l[j].start < l[i].end && l[i].start < l[j].end }
                if (clash.isEmpty() && l.none { it.start < l[i].start && it.end > l[i].start }) clash.forEach { assertTrue(lanes[it].first != lanes[i].first) }
                clash.forEach { j -> assertTrue("$l", lanes[j].first != lanes[i].first); assertEquals(lanes[i].second, lanes[j].second) }
                if (clash.isEmpty()) assertTrue(lanes[i].first < lanes[i].second)
            }
        }
    }

    @Test fun aLongBreakSplitsAndMidnightCuts() {
        val b = blocks(seg("a", at(0) - 30 * 60_000, at(1)), seg("a", at(1), at(3), SegmentType.BREAK), seg("a", at(3), at(4)))
        assertEquals(listOf(0 to 60, 180 to 240), b.map { it.start to it.end })
    }

    // ---- quick add, dates ----

    private val money = listOf(LifeItem(id = "w", kind = LifeKind.WALLET, title = "Cash"), LifeItem(id = "u", kind = LifeKind.WALLET, title = "UPI"), LifeItem(id = "f", kind = LifeKind.CATEGORY, title = "Food", tag = Tx.EXPENSE))

    @Test fun quickAddReadsPlainWords() {
        val items = money + person("Asha Rao")
        fun q(s: String) = LifeQuick.local(s, items, emptyList(), monday)
        q("spent 450 on food with @Asha yesterday from UPI")!!.tx!!.let { assertEquals(450.0, it.amount, 0.0); assertEquals("u", it.walletId); assertEquals("f", it.categoryId); assertEquals(today - 1, it.day); assertEquals("Asha Rao", it.person) }
        q("paid 1.5k for shoes")!!.tx!!.let { assertEquals(1500.0, it.amount, 0.0) }
        q("got 2,000 from Ravi")!!.tx!!.let { assertEquals(Tx.INCOME, it.kind); assertEquals(2000.0, it.amount, 0.0) }
        q("remind me to call the bank tomorrow at 5 pm")!!.item!!.let { assertEquals(LifeKind.TASK, it.kind); assertEquals("Call the bank", it.title); assertEquals(today + 1, it.day); assertEquals("17:00", TimeBlocks.at(it.at!!)) }
        assertEquals("A calm day", q("journal: A calm day")!!.journal)
        q("quote Stay hungry by Steve")!!.item!!.let { assertEquals("Stay hungry", it.body); assertEquals("Steve", it.title) }
        assertNull(q("the weather was strange"))
    }

    @Test fun datesInQuestions() {
        fun p(s: String) = LifeDates.parse(s, monday)?.let { it.from - today to it.to - today }
        assertEquals(-1L to -1L, p("what did I do yesterday")); assertEquals(-7L to -1L, p("How was my last week?")); assertEquals(0L to 0L, p("today"))
        assertEquals(LocalDate.of(2026, 3, 1).toEpochDay() - today to LocalDate.of(2026, 3, 31).toEpochDay() - today, p("How was March?"))
        assertNull(p("When did I last meet Asha?")); assertNull(p("may I march on")); assertEquals(p("How was March?"), p("money in mar"))
    }

    // ---- search over Life ----

    @Test fun searchFindsEntriesAndNeverPasswords() = runBlocking {
        val a = app
        a.life.put(LifeItem(kind = LifeKind.JOURNAL, day = today - 800, body = "# Trip\nClimbed the lighthouse at Alleppey\n# Food\nAppam for lunch"))
        a.life.put(LifeItem(kind = LifeKind.PASSWORD, title = "Lighthouse bank", extra = "blob"))
        a.life.put(LifeItem(kind = LifeKind.DOC, title = "Lighthouse passport"))
        a.lifeIndex.update()
        val hits = a.lifeIndex.search("lighthouse", range = null)
        assertTrue(hits.isNotEmpty()); assertTrue(hits.first().text.contains("Alleppey"))
        assertTrue(hits.none { it.kind == LifeKind.PASSWORD || it.kind == LifeKind.DOC })
        val docs = LifeIndex.documents(a.db.life().liveItems(), a.db.life().liveTx())
        assertTrue(docs.none { it.kind == LifeKind.PASSWORD || it.kind == LifeKind.DOC })
        assertTrue(LifeIndex.cut("word ".repeat(1000)).all { it.length <= 1000 })
        // Without a key it still answers, from what it found.
        assertTrue(a.lifeIndex.ask("lighthouse").let { it.sources.isNotEmpty() && it.text.isNotBlank() })
    }

    // ---- money ----

    @Test fun subscriptionsRepeatAndCountPerMonth() = runBlocking {
        val a = app; a.life.seedMoney()
        val s = a.life.put(LifeItem(kind = LifeKind.SUBSCRIPTION, title = "Music", amount = 119.0, day = LifeLogic.today(), tag = "MONTHLY"))
        assertTrue(LifeLogic.dues(listOf(s)).isNotEmpty()); a.life.payBill(s)
        assertEquals(LocalDate.now().plusMonths(1).toEpochDay(), a.db.life().item(s.id)!!.day)
        assertTrue(a.db.life().liveTx().any { it.billId == s.id && it.kind == Tx.EXPENSE })
        assertEquals(100.0, LifeLogic.monthly(s.copy(amount = 1200.0, tag = "YEARLY")), 0.001)
        assertTrue(LifeLogic.dues(listOf(s.copy(flag = true))).isEmpty())
        val tx = (0L..2L).map { MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 199.0, day = monday.minusMonths(it).toEpochDay(), note = "Cloud storage") } + MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 40.0, day = today, note = "Tea")
        assertEquals(listOf("Cloud storage"), repeating(tx, emptyList(), monday).map { it.note })
        assertTrue(repeating(tx, listOf(LifeItem(kind = LifeKind.SUBSCRIPTION, title = "cloud storage")), monday).isEmpty())
    }

    @Test fun avoidableAndWasteAreCounted() {
        val tx = listOf(MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 10.0, day = today, avoidable = true), MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 7.0, day = today, avoidable = true, waste = true), MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 99.0, day = today))
        assertEquals(17.0, LifeLogic.avoidable(tx, today, today), 0.0); assertEquals(7.0, LifeLogic.wasted(tx, today, today), 0.0)
    }

    // ---- time tracker, tasks ----

    @Test fun onlyOneTimeTrackerRunsAndItsTimeIsKept() = runBlocking {
        val a = app
        val x = a.life.put(LifeItem(kind = LifeKind.TRACKER, title = "Reading", tag = "TIME")); val y = a.life.put(LifeItem(kind = LifeKind.TRACKER, title = "Gaming", tag = "TIME"))
        val first = a.life.startTime(x); a.life.startTime(y)
        val logs = a.db.life().ofKind(LifeKind.TRACK).filter { it.ref == x.id || it.ref == y.id }
        assertEquals(1, logs.count { it.flag }); assertFalse(logs.first { it.id == first.id }.flag)
        val run = logs.first { it.flag }
        assertEquals(90.0, a.life.stopTime(run.at!! + 90 * 60_000L)!!.amount, 0.01)
        assertNull(a.life.stopTime())
    }

    @Test fun aRepeatingTaskKeepsTheDayItWasDone() = runBlocking {
        val a = app; val d = today
        val t = a.life.put(LifeItem(kind = LifeKind.TASK, title = "Water plants 130", day = d, tag = "WEEKLY", at = at(8)))
        a.life.setDone(t, true)
        val all = a.db.life().ofKind(LifeKind.TASK).filter { it.title == "Water plants 130" }
        assertEquals(setOf(d to true, d + 7 to false), all.map { it.day to it.flag }.toSet())
        assertEquals("08:00", TimeBlocks.at(all.first { !it.flag }.at!!))
    }

    // ---- recycle bin ----

    @Test fun everythingDeletedGoesToTheBinAndComesBack() = runBlocking {
        val a = app
        suspend fun entry(type: String) = a.db.life().allTrash().last { it.type == type && it.restoredAt == null }
        suspend fun back(type: String) { val e = entry(type); assertTrue(a.repo.trash().any { it.kind == TrashKind.OTHER && it.id == e.id }); a.repo.restoreItem(TrashKind.OTHER, e.id); assertTrue(a.repo.trash().none { it.id == e.id }) }

        val d = LocalDate.of(2026, 1, 26)
        OffDays.set(a.prefs, d, "Festival"); a.trashBox.offDay(d)
        assertNull(OffDays.load(a.prefs)[d]); back(TrashBox.OFF_DAY); assertEquals("Festival", OffDays.load(a.prefs)[d]); OffDays.remove(a.prefs, d)

        val f = File(a.filesDir, "recordings/x130/a.wav").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(100) { it.toByte() }) }
        a.trashBox.recording(f); assertFalse(f.exists()); back(TrashBox.RECORDING); assertEquals(100L, f.length())

        val p = AssistantPrefs(a); val m = AssistantPrefs.Memory("m130", "Exam | in May", 5L); p.memories = p.memories + m
        a.trashBox.memory(m); assertTrue(p.memories.none { it.id == "m130" }); back(TrashBox.MEMORY); assertEquals("Exam | in May", p.memories.first { it.id == "m130" }.text)

        val project = a.repo.createProject("Bin 130", "", 0, "Phase 1")
        val habit = a.repo.createHabit(a.repo.dao.allPhases().first { it.projectId == project.id }.id, "H", 0xFF257DE0, "book"); val task = a.repo.createTask(habit.id, "T", "", null)
        a.trashBox.draftCard("Front | one\nline", "Back", task.id); back(TrashBox.DRAFT_CARD); assertTrue(a.repo.dao.allCards().any { it.front == "Front | one\nline" && it.back == "Back" && it.taskId == task.id })
        a.repo.setReward("PROJECT", project.id, "A trip"); a.repo.setReward("PROJECT", project.id, ""); assertNull(a.repo.dao.rewardFor("PROJECT", project.id))
        back(TrashBox.REWARD); assertEquals("A trip", a.repo.dao.rewardFor("PROJECT", project.id)?.text)
    }

    // ---- the day and the report ----

    @Test fun aDaysFactsAndEveryReportHoldWhatHappened() = runBlocking {
        val a = app; a.life.seedMoney(); val d = LifeLogic.today()
        a.life.logMoney(Tx.EXPENSE, 321.0, "Food", null, "<b>dosa</b>", d, avoidable = true)
        a.life.put(LifeItem(kind = LifeKind.QUOTE, title = "Rumi", body = "Try not to resist the changes")); a.life.addToJournal(d, "Report test entry")
        a.life.put(LifeItem(kind = LifeKind.EVENT, title = "Dentist", day = d, at = LifeLogic.startOf(d) + 10 * 3_600_000L, amount = 45.0))
        val items = a.life.items.first { l -> l.any { it.title == "Dentist" } }; val tx = a.life.tx.first { l -> l.any { it.amount == 321.0 } }
        val f = LifeFacts.load(a, d, d, items, tx).single()
        assertTrue(f.quotes.any { it.title == "Rumi" }); assertTrue(f.life.spent >= 321.0); assertTrue(f.blocks.any { it.title == "Dentist" && it.minutes == 45 }); assertTrue(f.text().contains("Report test entry"))
        for ((k, _) in LifeReport.KINDS) for (dark in listOf(false, true)) {
            val (from, to) = LifeReport.range(k, d); assertTrue(d in from..to)
            val html = LifeReport.html(k, LifeReport.label(k, d), LifeFacts.load(a, from, to, items, tx), emptyList(), items, tx, ReportReview("A good week", "Good <week>", listOf("Slept well")), dark = dark)
            assertTrue(html.contains("321")); assertFalse("notes are escaped", html.contains("<b>dosa")); assertTrue(html.contains("Good &lt;week&gt;")); assertTrue(html.contains("Slept well")); assertFalse("nothing to tap", html.contains("<script")); assertTrue(html.trimEnd().endsWith("</html>"))
        }
        // An empty stretch still makes a page.
        assertTrue(LifeReport.html("WEEK", "x", (0L..6L).map { DayFacts(d - 5000 + it, LifeDay.build(emptyList(), emptyList(), d - 5000 + it)) }, emptyList(), emptyList(), emptyList()).contains("</html>"))
    }

    @Test fun assistantHasTheNewLifeTools() = runBlocking {
        val a = app; val actions = Actions(a).all.associateBy { it.name }
        listOf("life_recall", "add_subscription", "start_time_tracker", "stop_time_tracker", "log_war").forEach { assertNotNull(it, actions[it]) }
        assertTrue("Life tools never delete", actions.keys.none { it.startsWith("delete_life") || it == "delete_expense" })
    }
}
