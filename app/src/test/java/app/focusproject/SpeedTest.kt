package app.focusproject

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.focusproject.data.*
import app.focusproject.life.*
import app.focusproject.stats.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import kotlin.random.Random

/** How long the heavy readers take with three years of a busy life in the database. Only runs with -PspeedTest; it prints, it does not judge. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = FocusApp::class)
class SpeedTest {
    private val app: FocusApp get() = ApplicationProvider.getApplicationContext<Application>() as FocusApp
    @Before fun only() = assumeTrue(System.getProperty("speedTest") != null)

    @Test fun measure(): Unit = runBlocking {
        val r = Random(7); val today = LifeLogic.today(); val day0 = today - 1095; val dao = app.repo.dao; val life = app.db.life()
        // The study side: 4 projects, 24 habits, 2,000 tasks, 3,000 sessions, 900 notes of about 3 kB, 40,000 card answers.
        val projects = (0 until 4).map { Project(id = "p$it", name = "Project $it", status = if (it == 0) "ACTIVE" else "INACTIVE") }
        val phases = projects.map { Phase(id = "h${it.id}", projectId = it.id, name = "Phase", sortOrder = 0) }
        val habits = (0 until 24).map { Habit(id = "b$it", projectId = "p${it % 4}", phaseId = "hp${it % 4}", name = "Habit $it", color = 0xFF3F6BD8, sortOrder = it) }
        val tasks = (0 until 2000).map { val h = habits[it % 24]; val at = LifeLogic.startOf(day0 + it % 1090) + 40_000_000L; TaskItem(id = "t$it", projectId = h.projectId, phaseId = h.phaseId, habitId = h.id, title = "Task number $it", status = if (it % 5 == 0) TaskStatus.TODO else TaskStatus.DONE, completedAt = if (it % 5 == 0) null else at, createdAt = at - 86_400_000L) }
        dao.insertProjects(projects); dao.insertPhases(phases); dao.insertHabits(habits); dao.insertTasks(tasks)
        val sessions = (0 until 3000).map { val t = tasks[r.nextInt(2000)]; val at = LifeLogic.startOf(day0 + it * 1095L / 3000) + (7 + it % 3 * 4) * 3_600_000L; Session(id = "s$it", taskId = t.id, habitId = t.habitId, phaseId = t.phaseId, projectId = t.projectId, mode = "POMODORO", state = "ENDED", startedAt = at, endedAt = at + 6_000_000L, focusMs = 5_400_000L, reviewed = true, goal = "", zoneId = "UTC", lastHeartbeat = at) }
        dao.insertSessions(sessions)
        dao.insertSegments(sessions.flatMap { s -> (0 until 4).flatMap { k -> val a = s.startedAt + k * 1_500_000L; listOf(Segment(id = "${s.id}f$k", sessionId = s.id, type = SegmentType.FOCUS, startedAt = a, endedAt = a + 1_350_000L), Segment(id = "${s.id}b$k", sessionId = s.id, type = SegmentType.BREAK, startedAt = a + 1_350_000L, endedAt = a + 1_500_000L)) } })
        val words = "river study morning walk with the long chapter about light and water, then a call and a plan for the week. ".repeat(28)
        dao.insertNotes((0 until 900).map { val h = habits[it % 24]; val at = LifeLogic.startOf(day0 + it) + 50_000_000L; Note(id = "n$it", projectId = h.projectId, habitId = h.id, title = "Note $it", body = "$it $words", createdAt = at, updatedAt = at) })
        dao.insertDecks(listOf(Deck(id = "d", projectId = "p0", name = "Deck"))); dao.insertCards((0 until 1500).map { Card(id = "c$it", deckId = "d", front = "Front $it", back = "Back $it") })
        (0 until 40_000).chunked(4000).forEach { c -> dao.insertCardReviews(c.map { CardReview(id = "r$it", cardId = "c${it % 1500}", at = LifeLogic.startOf(day0 + it * 1095L / 40_000) + 60_000_000L + it, grade = 1 + it % 4, intervalBefore = 1.0, intervalAfter = 3.0) }) }
        // Life: 900 journal days, 2,500 photos, 6,000 payments, 9,000 tracker logs, 1,500 tasks and events, and the small shelves.
        val cats = (0 until 40).map { LifeItem(id = "k$it", kind = LifeKind.CATEGORY, title = "Category $it", tag = if (it < 34) Tx.EXPENSE else Tx.INCOME, ref = if (it in 12..33) "k${it % 12}" else null) }
        val wallets = (0 until 5).map { LifeItem(id = "w$it", kind = LifeKind.WALLET, title = "Wallet $it", amount = 1000.0, extra = "INR") }
        val trackers = (0 until 8).map { LifeItem(id = "tr$it", kind = LifeKind.TRACKER, title = "Tracker $it", tag = LifeLogic.trackerTypes[it % 6], amount = 5.0) }
        val people = (0 until 60).map { LifeItem(id = "pp$it", kind = LifeKind.PERSON, title = "Person $it", extra = "%02d-%02d".format(1 + it % 12, 1 + it % 28)) }
        fun at(d: Long, h: Int) = LifeLogic.startOf(d) + h * 3_600_000L
        val items = cats + wallets + trackers + people +
            (0 until 900).map { val d = day0 + it * 1095L / 900; LifeItem(id = "j$it", kind = LifeKind.JOURNAL, day = d, body = "## Morning\n$words\n#tag${it % 30} met @Person ${it % 60}", amount = (1 + it % 5).toDouble(), createdAt = at(d, 21)) } +
            (0 until 2500).map { val d = day0 + it % 1090; LifeItem(id = "ph$it", kind = LifeKind.PHOTO, day = d, url = "attachments/x$it.jpg", createdAt = at(d, 12)) } +
            (0 until 9000).map { val d = day0 + it % 1090; val t = trackers[it % 8]; LifeItem(id = "l$it", kind = LifeKind.TRACK, ref = t.id, title = t.title, day = d, amount = (it % 9).toDouble(), at = if (t.tag == "TIME") at(d, 9) else null, createdAt = at(d, 10)) } +
            (0 until 1500).map { val d = day0 + it % 1100; LifeItem(id = "e$it", kind = if (it % 2 == 0) LifeKind.EVENT else LifeKind.TASK, title = "Plan $it", day = d, at = if (it % 3 == 0) at(d, 11) else null, tag = if (it % 2 == 0) "${it % 7}" else "NONE", extra = if (it % 40 == 0) "{\"rule\":\"WEEKLY\"}" else "", createdAt = at(d, 8)) } +
            (0 until 600).map { LifeItem(id = "q$it", kind = if (it % 3 == 0) LifeKind.BOOK else if (it % 3 == 1) LifeKind.QUOTE else LifeKind.FIND, title = "Kept $it", body = "Some words that were worth keeping, number $it", createdAt = at(day0 + it, 15)) }
        items.chunked(2000).forEach { life.insertItems(it) }
        (0 until 6000).map { val d = day0 + it % 1090; MoneyTx(id = "m$it", kind = if (it % 9 == 0) Tx.INCOME else if (it % 31 == 0) Tx.TRANSFER else Tx.EXPENSE, walletId = "w${it % 5}", toWalletId = if (it % 31 == 0) "w${(it + 1) % 5}" else null, categoryId = "k${it % 40}", amount = 10.0 + it % 700, day = d, note = "Payment $it", person = if (it % 10 == 0) "Person ${it % 60}" else "", createdAt = at(d, 13)) }.chunked(2000).forEach { life.insertTxs(it) }

        // -PseedTo=<file> only makes the database, to try the app with it on a phone or emulator (docs/HANDOFF.md).
        System.getProperty("seedTo")?.let { to -> app.db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }; app.getDatabasePath(AppDatabase.NAME).copyTo(java.io.File(to), overwrite = true); return@runBlocking }

        val out = StringBuilder()
        suspend fun time(name: String, times: Int = 5, block: suspend () -> Any?) { block(); val l = (0 until times).map { val a = System.nanoTime(); block(); (System.nanoTime() - a) / 1e6 }.sorted(); out.appendLine("%-34s %8.1f ms".format(name, l[l.size / 2])) }
        time("read all items") { life.liveItems() }; time("read all payments") { life.liveTx() }
        val li = life.liveItems(); val tx = life.liveTx()
        time("facts of today") { LifeFacts.load(app, today, today, li, tx) }
        time("facts of a month") { LifeFacts.load(app, today - 30, today, li, tx) }
        time("facts of a year", 3) { LifeFacts.load(app, today - 364, today, li, tx) }
        val year = LifeFacts.load(app, today - 364, today, li, tx)
        time("report page of a year", 3) { LifeReport.html("YEAR", "2026", year, year, li, tx, null, { null }) }
        time("day index of a month") { DayIndex(li, tx, today - 40, today + 40) }
        time("total of all wallets") { LifeLogic.total(li, tx) }
        time("people named in the journal") { val p = LifePeople.people(li); li.filter { it.kind == LifeKind.JOURNAL }.sumOf { LifePeople.find(it.body, p).size } }
        time("search index, all documents", 3) { LifeIndex.documents(li, tx) }
        time("study home: every row, as before") { dao.observeSegmentRows(0, Long.MAX_VALUE).first() }
        val pid = projects.first().id; val end = LocalDate.now()
        time("study home: its numbers") { FocusFacts.once(dao, pid, end, emptySet()) }
        suspend fun page(p: Period): StatsPage { val from = Insights.previousWindow(p, end)?.from ?: 0L; val to = if (p == Period.PROJECT) Long.MAX_VALUE else Stats.window(p, end).to
            return StatsPage.of(StatsPage.Source(pid, from to to, dao.observeRowsOf(pid, from, to).first(), dao.observeAnswersOf(pid, from, to).first(), dao.observeSpansOf(pid).first()), p, end, null, dao.sessionsOf(pid, 0, Long.MAX_VALUE), dao.reviewsOf(pid, from, to).associateBy { it.sessionId }, dao.allTasksOfProject(pid), emptyMap(), emptySet()) }
        time("statistics: a week") { page(Period.WEEK) }; time("statistics: a year", 3) { page(Period.YEAR) }; time("statistics: the project", 3) { page(Period.PROJECT) }
        time("notes tab: every note") { dao.observeAllNotes().first() }; time("note editor: names of the notes") { dao.observeNoteNames().first() }
        // One tick or one autosave: how long until the screens have the new list.
        val seen = kotlinx.coroutines.channels.Channel<List<LifeItem>>(kotlinx.coroutines.channels.Channel.CONFLATED)
        val job = launch(kotlinx.coroutines.Dispatchers.Default) { app.life.items.collect { seen.send(it) } }
        while (seen.receive().size < 1000) Unit
        var n = 0; time("life: a change until it shows") { val x = life.item(li[n++ * 7].id)!!.copy(title = "Changed $n"); app.life.put(x); while (seen.receive().none { it.title == "Changed $n" }) Unit }
        job.cancel()
        time("plans of a month") { LifePlan.expand(li, today - 40, today + 40) }
        println("SPEED\n$out"); java.io.File(System.getProperty("speedOut") ?: "build/speed.txt").apply { parentFile?.mkdirs(); writeText(out.toString()) }
    }
}
