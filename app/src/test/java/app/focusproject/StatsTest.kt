package app.focusproject

import app.focusproject.data.GoalOutcome
import app.focusproject.data.Review
import app.focusproject.data.SegmentRow
import app.focusproject.data.SegmentType
import app.focusproject.data.Session
import app.focusproject.stats.Period
import app.focusproject.stats.Stats
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone

class StatsTest {
    init { TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata")) }
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(d: LocalDate, h: Int, m: Int = 0) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private val day = LocalDate.of(2026, 12, 14) // a Monday

    private fun row(id: String, type: String, s: Long, e: Long, habit: String = "h1", session: String = "s1", reason: String? = null) =
        SegmentRow(id, session, type, s, e, reason, "t1", habit, "p1", "pr1")

    private fun session(id: String, start: Long) = Session(id = id, taskId = "t1", habitId = "h1", phaseId = "p1", projectId = "pr1",
        mode = "STOPWATCH", goal = "g", startedAt = start, zoneId = "Asia/Kolkata", lastHeartbeat = start, state = "ENDED")

    @Test fun totalsRatiosAndBreakdowns() {
        val rows = listOf(
            row("a", SegmentType.FOCUS, at(day, 9), at(day, 10)),
            row("b", SegmentType.BREAK, at(day, 10), at(day, 10, 15), reason = "PHONE"),
            row("c", SegmentType.FOCUS, at(day, 10, 15), at(day, 11), habit = "h2"),
        )
        val w = Stats.window(Period.DAY, day)
        val r = Stats.compute(rows, listOf(session("s1", at(day, 9))),
            mapOf("s1" to Review("s1", GoalOutcome.PARTLY, 4, 2, 3)), w)
        assertEquals(105 * 60_000L, r.focusMs)
        assertEquals(15 * 60_000L, r.breakMs)
        assertEquals(0.875f, r.focusRatio, 0.001f)
        assertEquals(listOf("h1" to 60 * 60_000L, "h2" to 45 * 60_000L), r.byHabit)
        assertEquals("PHONE", r.breakReasons.single().first)
        assertEquals(0.5f, r.goalRate!!, 0.001f)
        assertEquals(1, r.sessionCount)
    }

    @Test fun segmentsCrossingMidnightAreSplitAcrossDays() {
        val rows = listOf(row("a", SegmentType.FOCUS, at(day, 23), at(day.plusDays(1), 1)))
        val r = Stats.compute(rows, emptyList(), emptyMap(), Stats.window(Period.WEEK, day))
        assertEquals(7, r.byDay.size)
        assertEquals(60 * 60_000L, r.byDay[0].second)
        assertEquals(60 * 60_000L, r.byDay[1].second)
        // The day view clips to the day.
        val d = Stats.compute(rows, emptyList(), emptyMap(), Stats.window(Period.DAY, day))
        assertEquals(60 * 60_000L, d.focusMs)
    }

    @Test fun windowsAlignToCalendar() {
        val w = Stats.window(Period.WEEK, LocalDate.of(2026, 12, 17))
        assertEquals(LocalDate.of(2026, 12, 14), w.startDate)
        assertEquals(LocalDate.of(2026, 12, 20), w.endDate)
        val m = Stats.window(Period.MONTH, LocalDate.of(2026, 2, 10))
        assertEquals(28, m.endDate.dayOfMonth)
        val y = Stats.window(Period.YEAR, LocalDate.of(2026, 6, 1))
        assertEquals(LocalDate.of(2026, 12, 31), y.endDate)
    }

    @Test fun streaks() {
        val today = LocalDate.of(2026, 12, 16)
        val rows = listOf(10, 11, 12, 15, 16).map { d ->
            val date = LocalDate.of(2026, 12, d)
            row("x$d", SegmentType.FOCUS, at(date, 9), at(date, 10))
        }
        assertEquals(2 to 3, Stats.streaks(rows, today))
    }

    @Test fun streakCountsBothDaysOfASessionPastMidnight() {
        val d15 = LocalDate.of(2026, 12, 15)
        val rows = listOf(row("late", SegmentType.FOCUS, at(d15, 23), at(d15.plusDays(1), 1)))
        assertEquals(2 to 2, Stats.streaks(rows, LocalDate.of(2026, 12, 16)))
    }
}
