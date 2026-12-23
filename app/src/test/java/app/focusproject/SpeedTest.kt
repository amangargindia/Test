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

/** How long the heavy readers take with three years of a busy life in the database. Only runs with -PspeedTest; it prints, it does not judge. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = FocusApp::class)
class SpeedTest {
    private val app: FocusApp get() = ApplicationProvider.getApplicationContext<Application>() as FocusApp
    @Before fun only() = assumeTrue(System.getProperty("speedTest") != null)

    @Test fun measure(): Unit = runBlocking {
        BusyLife.fill(app); val today = LifeLogic.today(); val dao = app.repo.dao; val life = app.db.life()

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
        val folk = LifePeople.people(li); val shots = li.filter { it.kind == LifeKind.PHOTO }
        time("people page: all 60 of them") { LifePeople.seen(li, tx) }; time("one person's page") { LifePeople.page(folk[3], li, tx) }; time("photo albums by person") { LifePeople.albums(shots, folk) }
        time("search index, all documents", 3) { LifeIndex.documents(li, tx) }
        time("study home: every row, as before") { dao.observeSegmentRows(0, Long.MAX_VALUE).first() }
        val pid = "p0"; val end = LocalDate.now()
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
