package app.focusproject

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.focusproject.data.AppDatabase
import app.focusproject.data.Kpi
import app.focusproject.data.KpiEntry
import app.focusproject.data.KpiKind
import app.focusproject.data.Repository
import app.focusproject.data.SessionState
import app.focusproject.data.SyncState
import app.focusproject.data.TaskStatus
import app.focusproject.data.TrashKind
import app.focusproject.kpi.DayResult
import app.focusproject.kpi.KpiStats
import app.focusproject.ui.screens.pastSpan
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class KpiAndLogPastTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: Repository
    private var segmentChanges = 0

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = Repository(db)
        repo.onSegmentsChanged = { segmentChanges++ }
    }

    @After fun tearDown() = db.close()

    private suspend fun seed(): Triple<String, String, String> {
        val p = repo.createProject("Board exams", "", 0xFF3F51B5, "Phase 1")
        val h = repo.createHabit(p.selectedPhaseId!!, "Mathematics", 0xFF33B679, "math")
        val t = repo.createTask(h.id, "Class 6", "", 60)
        return Triple(p.id, h.id, t.id)
    }

    private fun throws(block: suspend () -> Unit): String = runBlocking {
        try { block(); fail("expected an error"); "" } catch (e: Throwable) { e.message ?: "" }
    }

    // ---------------- KPIs: data ----------------

    @Test fun recordReplacesTheDayAndNullClearsIt() = runBlocking {
        val (pid, hid, _) = seed()
        val k = repo.createKpi(pid, hid, "Pages read", KpiKind.NUMBER, false, "pages", 20.0)
        val today = LocalDate.now()
        repo.recordKpi(k.id, today, 12.0)
        repo.recordKpi(k.id, today, 25.0)
        repo.recordKpi(k.id, today.minusDays(1), 5.0)
        val all = db.dao().entriesOf(k.id)
        assertEquals(2, all.size)
        assertEquals(25.0, all.first { it.day == today.toEpochDay() }.value, 0.0)
        repo.recordKpi(k.id, today, null)
        assertEquals(listOf(today.minusDays(1).toEpochDay()), db.dao().entriesOf(k.id).map { it.day })
    }

    @Test fun yesNoIsStoredAsOneOrZeroAndHasNoTarget() = runBlocking {
        val (pid, _, _) = seed()
        val k = repo.createKpi(pid, null, "Phone in bed", KpiKind.YES_NO, true, "", 3.0)
        assertNull(k.target)
        repo.recordKpi(k.id, LocalDate.now(), 7.0)
        assertEquals(1.0, db.dao().entriesOf(k.id).single().value, 0.0)
        repo.recordKpi(k.id, LocalDate.now(), 0.0)
        assertEquals(0.0, db.dao().entriesOf(k.id).single().value, 0.0)
    }

    @Test fun refusesFutureDaysBadNamesAndForeignHabits() {
        val (pid, _, _) = runBlocking { seed() }
        val other = runBlocking {
            val p2 = repo.createProject("Other", "", 0xFF000000, "P")
            repo.createHabit(p2.selectedPhaseId!!, "Elsewhere", 0xFF33B679, "x")
        }
        val k = runBlocking { repo.createKpi(pid, null, "Water", KpiKind.NUMBER, false, "glasses", 8.0) }
        assertTrue(throws { repo.recordKpi(k.id, LocalDate.now().plusDays(1), 3.0) }.contains("future"))
        throws { repo.createKpi(pid, null, "  ", KpiKind.NUMBER, false, "", null) }
        throws { repo.createKpi(pid, other.id, "Mixed", KpiKind.NUMBER, false, "", null) }
        throws { repo.createKpi(pid, null, "Bad target", KpiKind.NUMBER, false, "", -1.0) }
    }

    @Test fun deleteGoesToTheRecycleBinAndRestoresWithItsEntries() = runBlocking {
        val (pid, _, _) = seed()
        val k = repo.createKpi(pid, null, "Sleep hours", KpiKind.NUMBER, false, "h", 7.0)
        repo.recordKpi(k.id, LocalDate.now(), 7.5)
        repo.deleteKpi(k.id)
        assertNotNull(db.dao().kpi(k.id)!!.deletedAt)
        assertTrue(throws { repo.recordKpi(k.id, LocalDate.now(), 6.0) }.contains("not found"))
        val item = repo.trash().single { it.kind == TrashKind.KPI }
        assertEquals("Sleep hours", item.title)
        repo.restoreItem(TrashKind.KPI, k.id)
        assertNull(db.dao().kpi(k.id)!!.deletedAt)
        assertEquals(7.5, db.dao().entriesOf(k.id).single().value, 0.0)
    }

    @Test fun updateKeepsTheKind() = runBlocking {
        val (pid, hid, _) = seed()
        val k = repo.createKpi(pid, null, "Problems", KpiKind.NUMBER, false, "", 10.0)
        repo.updateKpi(k.copy(name = "Problems solved", kind = KpiKind.YES_NO, habitId = hid, target = 15.0))
        val u = db.dao().kpi(k.id)!!
        assertEquals("Problems solved", u.name)
        assertEquals(KpiKind.NUMBER, u.kind)
        assertEquals(hid, u.habitId)
        assertEquals(15.0, u.target!!, 0.0)
    }

    @Test fun snapshotRoundTripKeepsKpisAndEntries() = runBlocking {
        val (pid, _, _) = seed()
        val k = repo.createKpi(pid, null, "Pages", KpiKind.NUMBER, false, "pages", null)
        repo.recordKpi(k.id, LocalDate.now(), 30.0)
        val snap = repo.snapshot("test")
        assertEquals(1, snap.kpis.size)
        assertEquals(1, snap.kpiEntries.size)
        db.dao().clearKpiEntries(); db.dao().clearKpis()
        repo.replaceAll(snap)
        assertEquals("Pages", db.dao().kpi(k.id)!!.name)
        assertEquals(30.0, db.dao().entriesOf(k.id).single().value, 0.0)
    }

    // ---------------- KPIs: statistics ----------------

    private val today = LocalDate.of(2026, 6, 15)
    private fun kpi(kind: String, negative: Boolean = false, target: Double? = null) =
        Kpi(id = "k", projectId = "p", habitId = null, name = "x", kind = kind, negative = negative, target = target)
    private fun e(daysAgo: Long, v: Double) = KpiEntry(KpiEntry.idOf("k", today.minusDays(daysAgo).toEpochDay()), "k",
        today.minusDays(daysAgo).toEpochDay(), v)

    @Test fun resultsFollowDirectionAndTarget() {
        assertEquals(DayResult.GOOD, KpiStats.result(kpi(KpiKind.YES_NO), 1.0))
        assertEquals(DayResult.SLIP, KpiStats.result(kpi(KpiKind.YES_NO), 0.0))
        assertEquals(DayResult.GOOD, KpiStats.result(kpi(KpiKind.YES_NO, negative = true), 0.0))
        assertEquals(DayResult.SLIP, KpiStats.result(kpi(KpiKind.YES_NO, negative = true), 1.0))
        assertEquals(DayResult.GOOD, KpiStats.result(kpi(KpiKind.NUMBER, target = 20.0), 20.0))
        assertEquals(DayResult.SLIP, KpiStats.result(kpi(KpiKind.NUMBER, target = 20.0), 19.0))
        assertEquals(DayResult.GOOD, KpiStats.result(kpi(KpiKind.NUMBER, negative = true, target = 2.0), 2.0))
        assertEquals(DayResult.SLIP, KpiStats.result(kpi(KpiKind.NUMBER, negative = true, target = 2.0), 3.0))
        assertEquals(DayResult.GOOD, KpiStats.result(kpi(KpiKind.NUMBER, negative = true), 0.0))
        assertEquals(DayResult.SLIP, KpiStats.result(kpi(KpiKind.NUMBER, negative = true), 1.0))
        assertEquals(DayResult.RECORDED, KpiStats.result(kpi(KpiKind.NUMBER), 5.0))
    }

    @Test fun streakSurvivesAnUnrecordedTodayButNotAGap() {
        val k = kpi(KpiKind.YES_NO)
        val s = KpiStats.summary(k, listOf(e(1, 1.0), e(2, 1.0), e(3, 1.0), e(5, 1.0), e(6, 1.0), e(7, 0.0)), today)
        assertEquals(3, s.streak)
        assertEquals(3, s.bestStreak)
        assertEquals(5, s.good); assertEquals(1, s.slips); assertEquals(6, s.recorded)
        assertEquals(5.0 / 6, s.rate!!, 1e-9)
        assertEquals(0, KpiStats.summary(k, listOf(e(0, 0.0), e(1, 1.0)), today).streak)
    }

    @Test fun negativeKpiCountsDaysSinceTheLastSlip() {
        val k = kpi(KpiKind.YES_NO, negative = true)
        val s = KpiStats.summary(k, listOf(e(0, 0.0), e(1, 0.0), e(4, 1.0), e(9, 1.0)), today)
        assertEquals(4, s.sinceSlip)
        assertEquals(2, s.streak)
        assertNull(KpiStats.summary(kpi(KpiKind.YES_NO), listOf(e(1, 0.0)), today).sinceSlip)
    }

    @Test fun numberStatsAndWindows() {
        val k = kpi(KpiKind.NUMBER, target = 10.0)
        val s = KpiStats.summary(k, listOf(e(0, 12.0), e(1, 8.0), e(10, 4.0), e(40, 100.0)), today)
        assertEquals(124.0, s.total, 0.0)
        assertEquals(31.0, s.average!!, 0.0)
        assertEquals(4.0, s.min!!, 0.0); assertEquals(100.0, s.max!!, 0.0)
        assertEquals(10.0, s.last7!!, 0.0)
        assertEquals(8.0, s.last30!!, 0.0)
        assertEquals(41, s.days)
        assertEquals(1, s.streak)
        // Untargeted numbers are measured, never judged.
        val m = KpiStats.summary(kpi(KpiKind.NUMBER), listOf(e(0, 3.0)), today)
        assertNull(m.rate); assertEquals(0, m.streak)
    }

    @Test fun futureEntriesAreIgnoredAndTextReads() {
        val k = kpi(KpiKind.NUMBER)
        assertEquals(1, KpiStats.summary(k, listOf(e(0, 1.0), e(-3, 9.0)), today).recorded)
        assertEquals("12", KpiStats.format(12.0))
        assertEquals("12.5", KpiStats.format(12.5))
        assertEquals("Yes", KpiStats.display(kpi(KpiKind.YES_NO), 1.0))
        assertEquals("Limit: at most 2 a day", KpiStats.goal(kpi(KpiKind.NUMBER, negative = true, target = 2.0)))
    }

    // ---------------- Logging time after the fact ----------------

    private val hour = 3_600_000L

    @Test fun loggedSessionLooksLikeATimedOne() = runBlocking {
        val (_, hid, tid) = seed()
        val end = System.currentTimeMillis() - 2 * hour
        val start = end - 90 * 60_000L
        val s = repo.logPastSession(tid, start, end, "  Chapter 3 exercises ")
        val stored = db.dao().session(s.id)!!
        assertEquals(SessionState.ENDED, stored.state)
        assertEquals(90 * 60_000L, stored.focusMs)
        assertEquals(hid, stored.habitId)
        assertEquals("Chapter 3 exercises", stored.goal)
        assertFalse(stored.reviewed)
        val seg = db.dao().segments(s.id).single()
        assertEquals(start, seg.startedAt); assertEquals(end, seg.endedAt)
        assertEquals(SyncState.PENDING, seg.syncState)
        assertEquals(TaskStatus.DOING, db.dao().task(tid)!!.status)
        assertEquals(1, segmentChanges)
    }

    @Test fun overlapsFutureAndNonsenseAreRefused() {
        val (_, _, tid) = runBlocking { seed() }
        val now = System.currentTimeMillis()
        runBlocking { repo.logPastSession(tid, now - 5 * hour, now - 4 * hour, "First") }
        assertTrue(throws { repo.logPastSession(tid, now - 4 * hour - 60_000, now - 3 * hour, "Clash") }.contains("overlaps"))
        assertTrue(throws { repo.logPastSession(tid, now - 6 * hour, now - 3 * hour, "Covers it") }.contains("overlaps"))
        // Touching ends are fine.
        runBlocking { repo.logPastSession(tid, now - 4 * hour, now - 3 * hour, "Right after") }
        assertTrue(throws { repo.logPastSession(tid, now + hour, now + 2 * hour, "Later") }.contains("not happened"))
        throws { repo.logPastSession(tid, now - hour, now - 2 * hour, "Backwards") }
        throws { repo.logPastSession(tid, now - 30 * hour, now - 2 * hour, "Too long") }
        throws { repo.logPastSession(tid, now - hour, now - 30 * 60_000, " ") }
    }

    @Test fun overlapWithARunningSessionIsRefused() {
        val (_, _, tid) = runBlocking { seed() }
        runBlocking { repo.startSession(tid, app.focusproject.data.SessionMode.STOPWATCH, "Live", null, null) }
        val now = System.currentTimeMillis()
        // Half a minute into the session: one that began in this very millisecond would only touch the logged time, which is fine.
        assertTrue(throws { repo.logPastSession(tid, now - 10 * 60_000, now + 30_000, "During") }.contains("overlaps"))
    }

    @Test fun subtaskMustBelongToTheTask() {
        val (_, hid, tid) = runBlocking { seed() }
        val sub = runBlocking { repo.addSubtask(tid, "Q1 to Q10") }
        val otherTask = runBlocking { repo.createTask(hid, "Class 7", "", 60) }
        val now = System.currentTimeMillis()
        val s = runBlocking { repo.logPastSession(tid, now - 2 * hour, now - hour, "Q1 to Q10", sub.id) }
        assertEquals(sub.id, runBlocking { db.dao().session(s.id)!!.subtaskId })
        assertTrue(throws { repo.logPastSession(otherTask.id, now - 4 * hour, now - 3 * hour, "Wrong", sub.id) }.contains("subtask"))
    }

    @Test fun spanPastMidnightEndsTheNextDay() {
        val zone = ZoneId.of("Asia/Kolkata")
        val d = LocalDate.of(2026, 3, 1)
        val (s, e) = pastSpan(d, LocalTime.of(23, 30), LocalTime.of(0, 45), zone)
        assertEquals(75 * 60_000L, e - s)
        val (s2, e2) = pastSpan(d, LocalTime.of(9, 0), LocalTime.of(10, 0), zone)
        assertEquals(hour, e2 - s2)
    }
}
