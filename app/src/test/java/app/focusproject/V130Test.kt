package app.focusproject

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.focusproject.data.AppDatabase
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MIGRATION_17_18
import app.focusproject.data.MoneyTx
import app.focusproject.data.OffDays
import app.focusproject.data.Project
import app.focusproject.data.SegmentRow
import app.focusproject.data.SegmentType
import app.focusproject.data.Sub
import app.focusproject.data.TaskItem
import app.focusproject.data.TrashKind
import app.focusproject.data.Tx
import app.focusproject.api.Actions
import app.focusproject.bubble.ballItems
import app.focusproject.bubble.ballSpot
import app.focusproject.life.Bin
import app.focusproject.life.Capture
import app.focusproject.life.DateWords
import app.focusproject.life.DayFacts
import app.focusproject.life.LifeActions
import app.focusproject.life.LifeDocs
import app.focusproject.life.LifeIndex
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifeReport
import app.focusproject.life.Mentions
import app.focusproject.life.Period
import app.focusproject.life.PersonLinks
import app.focusproject.life.Sections
import app.focusproject.life.TimeBlock
import app.focusproject.life.TimeBlocks
import app.focusproject.life.World
import app.focusproject.ui.life.streakOf
import app.focusproject.widget.quoteFor
import kotlinx.coroutines.launch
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
import java.time.ZoneOffset
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class V130Test {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)
    private val app get() = ApplicationProvider.getApplicationContext<FocusApp>()
    private fun person(name: String, id: String = name) = LifeItem(id = id, kind = LifeKind.PERSON, title = name)

    @Test fun migration16to17KeepsEverything() {
        helper.createDatabase("m17.db", 16).apply {
            execSQL("INSERT INTO money_tx (id,kind,walletId,amount,day,note,person,eventTag,excluded,createdAt,updatedAt) VALUES ('t','EXPENSE','w',5.0,1,'x','','',1,1,1)")
            execSQL("INSERT INTO life_items (id,kind,title,body,url,tag,amount,amount2,flag,extra,createdAt,updatedAt) VALUES ('j','journal','Hi','Text','','',4,0,0,'',1,1)")
            close()
        }
        helper.runMigrationsAndValidate("m17.db", 17, true).close()
        val db = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java, "m17.db").addMigrations(MIGRATION_17_18).allowMainThreadQueries().build()
        runBlocking {
            val t = db.life().liveTx().single(); assertTrue(t.excluded); assertFalse(t.avoidable); assertFalse(t.wastage)
            assertEquals("Text", db.life().liveItems().single().body); assertTrue(db.life().chunks().isEmpty())
        }
        db.close()
    }

    /** Two builds were called 1.30.0. A phone that had the other one keeps everything it wrote there. */
    @Test fun theOtherVersion17OpensToo() {
        helper.createDatabase("o17.db", 16).apply {
            execSQL("ALTER TABLE money_tx ADD COLUMN avoidable INTEGER NOT NULL DEFAULT 0"); execSQL("ALTER TABLE money_tx ADD COLUMN waste INTEGER NOT NULL DEFAULT 0")
            execSQL("CREATE TABLE life_chunks (id TEXT NOT NULL, source TEXT NOT NULL, kind TEXT NOT NULL, text TEXT NOT NULL, day INTEGER, vector BLOB, model TEXT NOT NULL, stamp INTEGER NOT NULL, PRIMARY KEY(id))")
            execSQL("CREATE INDEX index_life_chunks_source ON life_chunks (source)")
            execSQL("CREATE TABLE trash_box (id TEXT NOT NULL, type TEXT NOT NULL, title TEXT NOT NULL, place TEXT NOT NULL, payload TEXT NOT NULL, deletedAt INTEGER NOT NULL, deletedBy TEXT NOT NULL, restoredAt INTEGER, PRIMARY KEY(id))")
            execSQL("INSERT INTO trash_box VALUES ('b','OFFDAY','Rest','','{}',1,'You',NULL)"); execSQL("INSERT INTO life_chunks VALUES ('c','item:j','journal','Text',1,NULL,'',1)")
            execSQL("INSERT INTO money_tx (id,kind,walletId,amount,day,note,person,eventTag,excluded,avoidable,waste,createdAt,updatedAt) VALUES ('t','EXPENSE','w',5.0,1,'Fine','','',0,0,1,1,2)")
            fun row(id: String, kind: String, title: String, tag: String = "", day: Long? = null, at: Long? = null, flag: Int = 0, ref: String? = null, body: String = "", url: String = "") =
                execSQL("INSERT INTO life_items (id,kind,title,body,url,tag,amount,amount2,day,at,flag,ref,extra,createdAt,updatedAt) VALUES (?,?,?,?,?,?,9,0,?,?,?,?,'',1,1)", arrayOf<Any?>(id, kind, title, body, url, tag, day, at, flag, ref))
            row("j", "journal", "Hi", day = 1, body = "Text"); row("p1", "photo", "The lake", day = 1, ref = "j", url = "att:a.jpg"); row("p2", "photo", "", day = 5, url = "att:b.jpg")
            row("r", "tracker", "Guitar", "TIME"); row("r1", "track", "", day = 1, at = 100, ref = "r"); row("r2", "track", "", day = 2, at = 200, flag = 1, ref = "r")
            row("s1", "subscription", "Music", "MONTHLY", day = 9); row("s2", "subscription", "Old", "YEARLY", day = 9, flag = 1); row("s3", "subscription", "New", "MONTHLY", day = 9, at = Long.MAX_VALUE)
            version = 17; close()
        }
        helper.runMigrationsAndValidate("o17.db", 18, false, MIGRATION_17_18).close()
        // The real way in: Room checks that every table is as this app expects.
        val db = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java, "o17.db").addMigrations(MIGRATION_17_18).allowMainThreadQueries().build()
        runBlocking {
            val t = db.life().liveTx().single(); assertTrue(t.wastage); assertEquals("Fine", t.note); assertEquals(2L, t.updatedAt)
            val i = db.life().liveItems().associateBy { it.id }
            assertEquals("DURATION", i["r"]!!.tag); assertEquals("track", i["r1"]!!.kind); assertEquals(9.0, i["r1"]!!.amount, 0.0); assertEquals("timing", i["r2"]!!.kind); assertEquals(200L, i["r2"]!!.at)
            assertEquals(listOf(Sub.ACTIVE, Sub.CANCELLED, Sub.TRIAL), listOf("s1", "s2", "s3").map { i[it]!!.amount2.toInt() }); assertTrue(listOf("s1", "s2", "s3").none { i[it]!!.flag })
            assertEquals("Text\n\n![The lake](att:a.jpg)", i["j"]!!.body); assertEquals("![](att:b.jpg)", i.values.single { it.kind == "journal" && it.day == 5L }.body)
            assertTrue(db.life().chunks().isEmpty())
        }
        db.openHelper.readableDatabase.query("SELECT title FROM trash_box").use { assertTrue(it.moveToFirst()); assertEquals("Rest", it.getString(0)) }
        db.close()
    }

    @Test fun mentionsFindTheRightPerson() {
        val people = listOf(person("Asha Verma"), person("Asha"), person("Ravi Kumar"), person("Mina"))
        assertEquals(listOf("Asha Verma", "Mina"), Mentions.find("Met @Asha Verma and @mina.", people).map { it.person!!.title })
        assertEquals("Asha", Mentions.find("@Asha came", people).single().person!!.title)
        assertEquals("a first name alone is enough when it is unique", "Ravi Kumar", Mentions.find("with @ravi, late", people).single().person!!.title)
        assertTrue("an email is not a person", Mentions.find("write to me@mina.org", people).isEmpty())
        assertEquals("Minal is not Mina", listOf("Minal"), Mentions.unknown("@Minal called", people))
        assertEquals("Neha Rao", Mentions.unknown("@Neha_Rao called", people).single())
        assertTrue(Mentions.find("no names @ all, 5 @ 3", people).isEmpty())
    }

    @Test fun mentionTypingAndCompleting() {
        val people = listOf(person("Asha Verma"), person("Ravi"))
        assertEquals(4 to "As", Mentions.typing("Met @As", 7))
        assertNull(Mentions.typing("a@b", 3)); assertNull(Mentions.typing("Met @Asha. Then", 15)); assertNull(Mentions.typing("", 0))
        assertEquals(listOf("Asha Verma"), Mentions.suggest("ver", people).map { it.title })
        assertEquals("Met @Asha Verma today" to 16, Mentions.complete("Met @As today", 7, "Asha Verma"))
        assertEquals("@Ravi " to 6, Mentions.complete("@", 1, "Ravi"))
    }

    @Test fun mentioningSomeoneNewCreatesThem() = runBlocking {
        app.life.put(LifeItem(kind = LifeKind.EVENT, title = "Lunch with @Zoya", day = 20000))
        app.life.put(LifeItem(kind = LifeKind.JOURNAL, body = "@zoya again", day = 20001))
        val z = app.db.life().ofKind(LifeKind.PERSON).filter { it.title.equals("zoya", true) }
        assertEquals(1, z.size)
        val page = PersonLinks.of(z.single(), World(items = app.db.life().liveItems()))
        assertEquals(setOf(LifeKind.EVENT, LifeKind.JOURNAL), page.links.map { it.kind }.toSet())
    }

    @Test fun aPersonIsMetOnceAndStaysDeleted() = runBlocking {
        val e = app.life.put(LifeItem("e", LifeKind.JOURNAL, day = 1, body = "Tea"))
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { repeat(12) { launch { app.life.meet("Tea with @Noor") } } }
        fun noor() = runBlocking { app.db.life().ofKind(LifeKind.PERSON).filter { it.title == "Noor" } }
        assertEquals("twelve saves at once add one person", 1, noor().size)
        app.life.put(e.copy(body = "Tea with @Noor")); app.life.delete(noor().single().id)
        app.life.put(e.copy(body = "Tea with @Noor, again")); assertTrue("an old entry does not bring them back", noor().isEmpty())
        Thread.sleep(5); app.life.put(LifeItem(kind = LifeKind.JOURNAL, day = 2, body = "Saw @Noor")); assertEquals("a new one does", 1, noor().size)
    }

    @Test fun personPageGathersPaymentsAndPhotosOfThem() {
        val a = person("Asha"); val b = person("Bo")
        val w = World(items = listOf(a, b, LifeItem(kind = LifeKind.JOURNAL, day = 5, body = "# Trip\nWith @Asha ![](att:one.jpg)\n# Work\n@Bo ![](att:two.jpg)")),
            tx = listOf(MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 9.0, day = 6, note = "gift @Asha"), MoneyTx(kind = Tx.INCOME, walletId = "w", amount = 4.0, day = 7, person = "asha")))
        val p = PersonLinks.of(a, w)
        assertEquals(listOf("att:one.jpg"), p.photos.map { it.first }); assertEquals(9.0, p.paid, 0.0); assertEquals(4.0, p.received, 0.0); assertEquals(7L, p.lastSeen)
        assertEquals(listOf("att:two.jpg"), PersonLinks.of(b, w).photos.map { it.first })
    }

    @Test fun sectionsSplitReplaceAndJoin() {
        val body = "Woke early.\n\n# Job\nShipped it.\n## Detail\nmore\n\n# Family\nCalled home."
        assertEquals(listOf(null, "Job", "Family"), Sections.split(body).map { it.title })
        assertEquals("Shipped it.\n## Detail\nmore", Sections.of(body, "job"))
        assertEquals(body, Sections.join(Sections.split(body)))
        assertEquals("Woke early.\n\n# Job\nNew\n\n# Family\nCalled home.", Sections.replace(body, 1, "New"))
        assertEquals("#Job alone with text under it is a section; without, it is a tag", listOf("Job"), Sections.titles("#Job\ntext\n#tag\n"))
        assertTrue(Sections.titles("```\n# not a heading\n```").isEmpty())
        assertEquals(listOf("Job", "Gym"), Sections.titles(Sections.add("# Job\nx", "Gym")))
        // Editing one section never loses text in another, whatever is typed.
        val r = Random(7); var cur = body
        repeat(200) { val n = Sections.split(cur).size; val i = r.nextInt(n); val before = Sections.split(cur); cur = Sections.replace(cur, i, "line ${r.nextInt()}\n\nmore"); val after = Sections.split(cur)
            assertEquals(before.map { it.title }, after.map { it.title }); before.indices.filter { it != i }.forEach { k -> assertEquals(before[k].text, after[k].text) } }
    }

    private fun block(k: String, s: Int, e: Int) = TimeBlock(k, k, "", s * 60_000L, e * 60_000L, 0, "x")

    @Test fun blocksAreSideBySideOnlyWhenTheyOverlap() {
        val short = TimeBlocks.place(listOf(block("a", 600, 602), block("b", 602, 604), block("c", 604, 660)), 0)
        assertTrue("back to back is never side by side", short.all { it.lanes == 1 })
        short.zipWithNext().forEach { (x, y) -> assertTrue("a short block never covers the next one", x.bottom <= y.top) }
        val two = TimeBlocks.place(listOf(block("a", 600, 660), block("b", 630, 700), block("c", 700, 720)), 0)
        assertEquals(listOf(2, 2, 1), two.map { it.lanes }); assertEquals(setOf(0, 1), two.take(2).map { it.lane }.toSet())
        assertEquals("a lone short block is tall enough to read", 22f, TimeBlocks.place(listOf(block("a", 600, 601)), 0).single().let { it.bottom - it.top })
        val r = Random(3)
        repeat(300) {
            val l = (0 until 12).map { k -> r.nextInt(0, 1300).let { block("$k", it, it + r.nextInt(1, 130)) } }
            val p = TimeBlocks.place(l, 0)
            for (x in p) for (y in p) if (x !== y && x.top < y.bottom && y.top < x.bottom) {
                val apart = (x.lane + 1f) / x.lanes <= y.lane.toFloat() / y.lanes + 1e-4 || (y.lane + 1f) / y.lanes <= x.lane.toFloat() / x.lanes + 1e-4
                assertTrue("drawn on top of each other: $x $y", apart)
            }
        }
    }

    @Test fun studySessionWithShortBreaksIsOneBlockInItsColour() {
        fun seg(id: String, s: Int, e: Int, task: String) = SegmentRow(id = id, sessionId = "s", type = SegmentType.FOCUS, startedAt = s * 60_000L, endedAt = e * 60_000L, reasonCategory = null, taskId = task, habitId = "h", phaseId = "f", projectId = "p")
        val w = World(segments = listOf(seg("1", 60, 85, "t"), seg("2", 90, 115, "t"), seg("3", 118, 130, "u"), seg("4", 200, 220, "t")), projects = mapOf("p" to Project(id = "p", name = "Exam", color = 0xFF112233)))
        val b = TimeBlocks.between(w, 0, 86_400_000)
        assertEquals(listOf(60L to 115L, 118L to 130L, 200L to 220L), b.map { it.start / 60_000 to it.end / 60_000 })
        assertEquals("the break is not counted as study", 50 * 60_000L, b.first().activeMs)
        assertEquals(0xFF112233.toInt(), b.first().color); assertEquals("Exam", b.first().sub)
    }

    @Test fun dayFactsSeeTheWholeDay() {
        val d = LocalDate.of(2026, 12, 21); val day = d.toEpochDay(); val at = d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val w = World(items = listOf(LifeItem(id = "b", kind = LifeKind.PERSON, title = "Asha", extra = "1990-12-21"), LifeItem(kind = LifeKind.JOURNAL, day = day, amount = 4.0, body = "saw @Asha"),
            LifeItem(kind = LifeKind.EVENT, day = day, title = "Dentist"), LifeItem(kind = LifeKind.QUOTE, body = "q", createdAt = at + 5)),
            tx = listOf(MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 10.0, day = day, avoidable = true), MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 3.0, day = day, wastage = true), MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 99.0, day = day - 1)),
            off = mapOf(d to "Sick"))
        val f = DayFacts.of(w, day, ZoneOffset.UTC)
        assertEquals(13.0, f.spent, 0.0); assertEquals(10.0, f.avoidable, 0.0); assertEquals(3.0, f.wastage, 0.0); assertEquals("Sick", f.off); assertEquals(4, f.mood)
        assertEquals(1, f.birthdays.size); assertEquals(1, f.events.size); assertEquals(1, f.quotes.size); assertEquals("Asha", f.people.single().title)
        assertTrue(DayFacts.of(World(), day, ZoneOffset.UTC).empty)
    }

    @Test fun trackerTimerKeepsTheMinutes() = runBlocking {
        val t = app.life.put(LifeItem(kind = LifeKind.TRACKER, title = "Walking", tag = "DURATION"))
        val run = app.life.startTiming(t); assertEquals("one clock per tracker", run.id, app.life.startTiming(t).id)
        val min = app.life.stopTiming(run.copy(at = run.at!! - 90 * 60_000), run.at!!)
        assertEquals(90.0, min, 0.1)
        assertEquals(90.0, app.db.life().ofKind(LifeKind.TRACK).filter { it.ref == t.id }.sumOf { it.amount }, 0.1)
        assertTrue(app.db.life().ofKind(LifeKind.TIMING).none { it.ref == t.id })
        assertFalse("a stopped clock is not rubbish", app.repo.trash().any { it.id == run.id })
    }

    @Test fun subscriptionsRollAndCost() = runBlocking {
        val today = LifeLogic.today(); val first = LocalDate.ofEpochDay(today).minusDays(1).minusMonths(2)
        val wallet = app.life.put(LifeItem(kind = LifeKind.WALLET, title = "Card", amount = 100.0))
        val s = app.life.put(LifeItem(kind = LifeKind.SUBSCRIPTION, title = "Music", amount = 10.0, tag = "MONTHLY", ref = wallet.id, day = first.toEpochDay(), flag = true))
        val paused = app.life.put(LifeItem(kind = LifeKind.SUBSCRIPTION, title = "Gym", amount = 5.0, tag = "MONTHLY", ref = wallet.id, day = today - 40, flag = true, amount2 = Sub.PAUSED.toDouble()))
        // Several at once, as when the app starts while a screen opens: each renewal is paid once.
        kotlinx.coroutines.coroutineScope { repeat(4) { launch(kotlinx.coroutines.Dispatchers.Default) { app.life.rollSubscriptions(today) } } }
        assertEquals("never twice", 0, app.life.rollSubscriptions(today))
        val paid = app.db.life().liveTx().filter { it.billId == s.id }
        assertTrue(app.db.life().item(s.id)!!.day!! > today); assertEquals(paused.day, app.db.life().item(paused.id)!!.day)
        assertEquals(3, paid.size); assertEquals(30.0, paid.sumOf { it.amount }, 0.0)
        assertEquals(10.0, LifeLogic.perMonth(120.0, "YEARLY"), 0.001); assertEquals(10.0, LifeLogic.perMonth(30.0, "QUARTERLY"), 0.001)
    }

    @Test fun everythingDeletedIsInTheBinAndComesBack() = runBlocking {
        val life = app.life
        val i = life.put(LifeItem(kind = LifeKind.QUOTE, body = "Less, but better")); val t = life.putTx(MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 7.0, day = 20000, note = "Tea"))
        life.delete(i.id); life.deleteTx(t.id)
        val list = life.put(LifeItem(kind = LifeKind.LISTNAME, title = "Shop")); val milk = life.put(LifeItem(kind = LifeKind.LISTITEM, title = "Milk", tag = "Shop")); life.delete(list.id)
        var bin = app.repo.trash()
        assertEquals(TrashKind.LIFE, bin.single { it.id == i.id }.kind); assertEquals(TrashKind.MONEY, bin.single { it.id == t.id }.kind)
        assertTrue("a list's items are part of the list", bin.none { it.id == milk.id }); assertEquals("You", bin.single { it.id == i.id }.deletedBy.replaceFirstChar { it.uppercase() })
        app.repo.restoreItem(TrashKind.LIFE, i.id); app.repo.restoreItem(TrashKind.MONEY, t.id); app.repo.restoreItem(TrashKind.LIFE, list.id)
        assertNull(app.db.life().item(i.id)!!.deletedAt); assertNull(app.db.life().tx(t.id)!!.deletedAt); assertNull(app.db.life().item(milk.id)!!.deletedAt)

        val f = File(app.filesDir, "recordings/x/rec-1.wav").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(9)) }
        Bin.recording(app, f); assertFalse(f.exists())
        val d = LocalDate.of(2026, 5, 5); OffDays.set(app.prefs, d, "Sick"); Bin.offDay(app, d, "Sick"); assertNull(OffDays.load(app.prefs)[d])
        bin = app.repo.trash().filter { it.kind == TrashKind.OTHER }; assertEquals(2, bin.size)
        bin.forEach { app.repo.restoreItem(it.kind, it.id) }
        assertEquals(9L, f.length()); assertEquals("Sick", OffDays.load(app.prefs)[d]); assertTrue(app.repo.trash().none { it.kind == TrashKind.OTHER })
    }

    @Test fun datesInQuestions() {
        val t = LocalDate.of(2026, 12, 22)
        fun r(q: String) = DateWords.range(q, t)?.let { LocalDate.ofEpochDay(it.first).toString() to LocalDate.ofEpochDay(it.second).toString() }
        assertEquals("2026-12-14" to "2026-12-20", r("What did I do last week?")); assertEquals("2026-03-01" to "2026-03-31", r("how much did I spend in March"))
        assertEquals("2026-12-21" to "2026-12-21", r("yesterday")); assertEquals("2026-05-12" to "2026-05-12", r("on 12 May")); assertEquals("2025-12-31" to "2025-12-31", r("on 31st December"))
        assertEquals("2026-12-16" to "2026-12-22", r("last 7 days")); assertNull(r("who may help me with this")); assertEquals("2025-01-01" to "2025-12-31", r("in 2025"))
    }

    @Test fun lifeIndexFindsThingsAndKeepsSecretsOut() = runBlocking {
        val day = LifeLogic.today()
        app.life.put(LifeItem(kind = LifeKind.JOURNAL, day = day, body = "# Job\nThe interview at the harbour office went well.\n# Home\nPainted the balcony."))
        app.life.put(LifeItem(kind = LifeKind.PASSWORD, title = "Harbour bank", extra = "secret"))
        app.life.put(LifeItem(kind = LifeKind.DOC, title = "Harbour passport"))
        app.life.putTx(MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 42.0, day = day, note = "paint brushes"))
        val ix = LifeIndex(app)
        val hits = ix.search("harbour interview")
        assertTrue(hits.first().chunk.text.contains("section Job")); assertTrue(hits.none { it.chunk.text.contains("passport") || it.chunk.text.contains("bank") })
        assertTrue(ix.search("paint brushes").any { it.chunk.source == "day:$day" })
        assertEquals("nothing changed, nothing rewritten", 0, ix.update())
        val j = app.db.life().ofKind(LifeKind.JOURNAL).first { "harbour" in it.body }; app.life.delete(j.id); ix.update()
        assertTrue(ix.search("interview").none { it.chunk.ref == j.id })
        assertNotNull(LifeDocs.build(World()))
    }

    @Test fun calculatorAndBalances() {
        assertEquals(165.5, LifeLogic.calc("120+45.5")!!, 0.0); assertEquals(14.0, LifeLogic.calc("2+3*4")!!, 0.0); assertEquals(5.0, LifeLogic.calc("5+")!!, 0.0); assertNull(LifeLogic.calc("4/0")); assertNull(LifeLogic.calc("abc")); assertNull(LifeLogic.calc(""))
        val w = LifeItem(id = "w", kind = LifeKind.WALLET, title = "Cash", amount = 100.0)
        assertEquals(listOf(100.0, 70.0, 70.0, 90.0), LifeLogic.balances(listOf(w), listOf(MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 30.0, day = 11), MoneyTx(kind = Tx.INCOME, walletId = "w", amount = 20.0, day = 13)), 10, 13))
    }

    // ---- say anything ----

    private val said = World(items = listOf(
        LifeItem("w1", LifeKind.WALLET, "Cash"), LifeItem("c1", LifeKind.CATEGORY, "Food", tag = Tx.EXPENSE), LifeItem("c2", LifeKind.CATEGORY, "Restaurants", tag = Tx.EXPENSE, ref = "c1"),
        LifeItem("asha", LifeKind.PERSON, "Asha"), LifeItem("sl", LifeKind.TRACKER, "Sleep", tag = "DURATION"), LifeItem("wa", LifeKind.TRACKER, "Water", tag = "COUNT", extra = "glasses"), LifeItem("g", LifeKind.LISTNAME, "Groceries")))
    private val tue = LocalDate.of(2026, 12, 22)

    @Test fun oneBreathBecomesSeveralEntries() {
        val l = Capture.local(said, "Spent 300 on lunch with @Asha, slept 7 hours and drank 3 glasses of water", tue)
        assertEquals(3, l.size)
        l[0].tx!!.let { assertEquals(300.0, it.amount, 0.0); assertEquals("c2", it.categoryId); assertEquals("w1", it.walletId); assertEquals("Asha", it.person) }
        assertEquals("sl", l[1].item!!.ref); assertEquals(420.0, l[1].item!!.amount, 0.0)
        assertEquals("wa", l[2].item!!.ref); assertEquals(3.0, l[2].item!!.amount, 0.0)
    }

    @Test fun whoItWasWithDoesNotDecideTheCategory() {
        val w = said.copy(tx = listOf(MoneyTx("t", Tx.EXPENSE, "w1", categoryId = "c1", amount = 90.0, day = 1, note = "Coffee with @Asha")))
        assertEquals("c2", Capture.category(w, "Lunch with @Asha")); assertEquals("learned from last time", "c1", Capture.category(w, "Coffee"))
    }

    @Test fun plansGetTheirDayAndHour() {
        val e = Capture.local(said, "Dentist tomorrow at 5", tue).single().item!!
        assertEquals(LifeKind.EVENT, e.kind); assertEquals("Dentist", e.title); assertEquals(tue.plusDays(1).toEpochDay(), e.day)
        assertEquals("at 5 is the afternoon", 17, java.time.Instant.ofEpochMilli(e.at!!).atZone(java.time.ZoneId.systemDefault()).hour)
        val t = Capture.local(said, "Remind me to call the bank on Friday", tue).single().item!!
        assertEquals(LifeKind.TASK, t.kind); assertEquals("Call the bank", t.title); assertEquals(LocalDate.of(2026, 12, 25).toEpochDay(), t.day)
        val m = Capture.local(said, "Add oat milk to groceries", tue).single().item!!
        assertEquals(LifeKind.LISTITEM, m.kind); assertEquals("Groceries", m.tag); assertEquals("Oat milk", m.title)
        assertEquals("anything else is a journal line", LifeKind.JOURNAL, Capture.local(said, "The lake was silver", tue).single().item!!.kind)
    }

    @Test fun capturedJournalTextIsAddedNotReplaced() = runBlocking {
        val day = LocalDate.now(); app.life.put(LifeItem("j1", LifeKind.JOURNAL, day = day.toEpochDay(), body = "Morning."))
        Capture.save(app, listOf(Capture.journal("evening too", day), Capture.journal("not this", day).copy(on = false)))
        assertEquals("Morning.\n\nEvening too", app.life.journalFor(day.toEpochDay())!!.body)
    }

    // ---- reports, streaks, the ball, widgets ----

    @Test fun periodsCoverTheRightDays() {
        fun r(k: String, d: LocalDate) = Period.range(k, d.toEpochDay()).let { LocalDate.ofEpochDay(it.first).toString() to LocalDate.ofEpochDay(it.second).toString() }
        assertEquals("2026-12-22" to "2026-12-22", r("DAY", tue)); assertEquals("2026-12-21" to "2026-12-27", r("WEEK", tue)); assertEquals("2026-12-01" to "2026-12-31", r("MONTH", tue)); assertEquals("2026-01-01" to "2026-12-31", r("YEAR", tue))
        val w = World(tx = listOf(MoneyTx("a", Tx.EXPENSE, "w1", amount = 100.0, day = tue.toEpochDay(), avoidable = true), MoneyTx("b", Tx.EXPENSE, "w1", amount = 40.0, day = tue.toEpochDay() - 7), MoneyTx("c", Tx.EXPENSE, "w1", amount = 900.0, day = tue.toEpochDay(), excluded = true)))
        val p = Period.of(w, "WEEK", tue.toEpochDay())
        assertEquals(100.0, p.categories().sumOf { it.second }, 0.0); assertEquals(40.0, p.before().categories().sumOf { it.second }, 0.0)
        val html = LifeReport.html(p, "A <good> week"); assertTrue("text is escaped", "A &lt;good&gt; week" in html); assertFalse("<good>" in html)
    }

    @Test fun offDaysDoNotBreakAStreak() {
        val t = LifeLogic.today(); val w = World(off = mapOf(LocalDate.ofEpochDay(t - 2) to "Travel"))
        assertEquals(3, streakOf(w, setOf(t, t - 1, t - 3), t)); assertEquals(2, streakOf(World(), setOf(t, t - 1, t - 3), t)); assertEquals("today is not over yet", 1, streakOf(World(), setOf(t - 1), t))
    }

    @Test fun ballPlacesEverythingApartAndEveryRouteExists() {
        for (n in 2..8) { val p = (0 until n).map { ballSpot(it, n, 118f) }
            p.forEachIndexed { i, a -> p.drop(i + 1).forEach { b -> assertTrue("$n items overlap", Math.hypot((a.first - b.first).toDouble(), (a.second - b.second).toDouble()) > 76) } } }
        assertEquals("the first is at the top", -118f, ballSpot(0, 7, 118f).second, 0.01f)
        val items = ballItems(20444, (1..9).map { person("P$it") }); assertEquals(7, items.size)
        items.forEach { assertTrue("${it.name} has ${it.inside.size}", it.inside.size in 2..8) }
        val life = listOf("life", "life/journal", "life/day", "life/person", "life/money", "life/tx", "life/habits", "life/calendar", "life/edit", "life/ask", "life/report", "life/capture", "life/vault")
        (items + items.flatMap { it.inside }).filter { it.route.startsWith("life") }.forEach { b -> assertTrue(b.route, b.route.substringBefore('?').let { r -> r in life || r.substringBeforeLast('/') in life }) }
    }

    @Test fun quotesTakeTurns() {
        val q = (1..5).map { LifeItem("q$it", LifeKind.QUOTE, body = "Q$it") }
        assertNull(quoteFor(emptyList(), 1, 0)); assertEquals("all are shown before one comes back", 5, (0L..4L).map { quoteFor(q, 100, it)!!.id }.toSet().size)
        assertEquals("the same all day", quoteFor(q, 100, 0), quoteFor(q.reversed(), 100, 0)); assertTrue(quoteFor(q, 100, 0) != quoteFor(q, 101, 0))
    }

    @Test fun assistantCanDoTheNewThings() = runBlocking {
        val acts = LifeActions.build(app).associateBy { it.name }
        suspend fun go(n: String, vararg p: Pair<String, String>) = acts.getValue(n).run(Actions.Args(kotlinx.serialization.json.JsonObject(p.associate { it.first to kotlinx.serialization.json.JsonPrimitive(it.second) }))).toString()
        // Straight after one another: each step sees what the one before it added.
        listOf("Tent", "Rope", "Lamp").forEach { go("add_list_item", "list" to "Camping", "item" to it) }
        assertEquals("one list, not three", 1, app.db.life().ofKind(LifeKind.LISTNAME).count { it.title == "Camping" })
        go("tick_list_item", "item" to "Lamp"); assertTrue(app.db.life().ofKind(LifeKind.LISTITEM).single { it.title == "Lamp" }.flag)
        go("add_debt", "person" to "Omar", "amount" to "300", "direction" to "OWED"); go("repay_debt", "person" to "Omar", "amount" to "200")
        assertFalse("100 is still open", app.db.life().ofKind(LifeKind.DEBT).single { it.title == "Omar" }.flag)
        go("repay_debt", "person" to "Omar", "amount" to "100"); assertTrue("paid back", app.db.life().ofKind(LifeKind.DEBT).single { it.title == "Omar" }.flag)
        go("add_life_task", "title" to "Book the ferry"); go("complete_life_task", "title" to "ferry"); assertTrue(app.db.life().ofKind(LifeKind.TASK).single { it.title == "Book the ferry" }.flag)
        go("add_bad_habit", "name" to "Smoking"); go("log_war", "habit" to "Smoking", "kind" to "URGE", "text" to "After lunch", "strength" to "4")
        app.db.life().ofKind(LifeKind.WARLOG).single().let { assertEquals("URGE", it.tag); assertEquals(4.0, it.amount, 0.0) }
        go("add_subscription", "name" to "Music", "amount" to "119", "next_renewal" to LocalDate.now().plusDays(9).toString()); go("change_subscription", "name" to "Music", "state" to "PAUSED")
        assertEquals(Sub.PAUSED.toDouble(), app.db.life().ofKind(LifeKind.SUBSCRIPTION).single().amount2, 0.0)
        go("log_expense", "amount" to "250", "note" to "Taxi home with @Asha"); go("mark_spending", "payment" to "taxi", "avoidable" to "true")
        assertTrue(app.db.life().liveTx().single { "Taxi" in it.note }.avoidable)
        assertTrue("found by meaning of the words", "Taxi" in go("life_recall", "question" to "taxi with asha")); assertTrue("Taxi" in go("about_person", "name" to "Asha"))
    }
}
