package app.focusproject.stats

import app.focusproject.data.FocusSpan
import app.focusproject.data.GoalOutcome
import app.focusproject.data.Review
import app.focusproject.data.SegmentRow
import app.focusproject.data.SegmentType
import app.focusproject.data.Session
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

enum class Period(val label: String) { DAY("Day"), WEEK("Week"), MONTH("Month"), YEAR("Year"), PHASE("Phase"), PROJECT("Project") }

data class Window(val from: Long, val to: Long, val startDate: LocalDate, val endDate: LocalDate)

data class ClippedSegment(val row: SegmentRow, val start: Long, val end: Long) { val ms get() = end - start }

data class StatsResult(
    val focusMs: Long,
    val breakMs: Long,
    val sessionCount: Int,
    val avgSessionMs: Long,
    val focusRatio: Float,
    val byDay: List<Pair<LocalDate, Long>>,
    val byHabit: List<Pair<String, Long>>,
    val byTask: List<Pair<String, Long>>,
    val byPhase: List<Pair<String, Long>>,
    val breakReasons: List<Triple<String, Int, Long>>,
    val goalRate: Float?,
    val avgFocus: Float?,
    val avgEnergy: Float?,
    val avgSatisfaction: Float?,
    val bestDay: Pair<LocalDate, Long>?,
    val activeDays: Int,
    val longestSessionMs: Long,
    val segments: List<ClippedSegment>,
)

object Stats {
    private val zone get() = ZoneId.systemDefault()

    fun window(period: Period, anchor: LocalDate): Window {
        val (s, e) = when (period) {
            Period.DAY -> anchor to anchor
            Period.WEEK -> anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { it to it.plusDays(6) }
            Period.MONTH -> anchor.withDayOfMonth(1).let { it to it.plusMonths(1).minusDays(1) }
            Period.YEAR -> anchor.withDayOfYear(1).let { it to it.plusYears(1).minusDays(1) }
            else -> anchor to anchor
        }
        return Window(s.atStartOfDay(zone).toInstant().toEpochMilli(), e.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), s, e)
    }

    fun shift(period: Period, anchor: LocalDate, by: Int): LocalDate = when (period) {
        Period.DAY -> anchor.plusDays(by.toLong())
        Period.WEEK -> anchor.plusWeeks(by.toLong())
        Period.MONTH -> anchor.plusMonths(by.toLong())
        Period.YEAR -> anchor.plusYears(by.toLong())
        else -> anchor
    }

    /** Window spanning a set of rows (used for phase and project scopes). */
    fun spanOf(rows: List<SegmentRow>, now: Long): Window {
        val today = LocalDate.now()
        if (rows.isEmpty()) return window(Period.DAY, today)
        val s = rows.minOf { it.startedAt }
        val e = rows.maxOf { it.endedAt ?: now }
        val sd = java.time.Instant.ofEpochMilli(s).atZone(zone).toLocalDate()
        val ed = java.time.Instant.ofEpochMilli(e).atZone(zone).toLocalDate()
        return Window(sd.atStartOfDay(zone).toInstant().toEpochMilli(), ed.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), sd, ed)
    }

    fun compute(
        rows: List<SegmentRow>,
        sessions: List<Session>,
        reviews: Map<String, Review>,
        window: Window,
        now: Long = System.currentTimeMillis(),
    ): StatsResult {
        val clipped = rows.mapNotNull { r ->
            val s = maxOf(r.startedAt, window.from)
            val e = minOf(r.endedAt ?: now, window.to)
            if (e > s) ClippedSegment(r, s, e) else null
        }
        val focus = clipped.filter { it.row.type == SegmentType.FOCUS }
        val breaks = clipped.filter { it.row.type == SegmentType.BREAK }
        val focusMs = focus.sumOf { it.ms }
        val breakMs = breaks.sumOf { it.ms }

        // Focus per calendar day, splitting segments that cross midnight.
        val perDay = linkedMapOf<LocalDate, Long>()
        var d = window.startDate
        while (!d.isAfter(window.endDate)) { perDay[d] = 0L; d = d.plusDays(1) }
        focus.forEach { c ->
            var cur = c.start
            while (cur < c.end) {
                val day = java.time.Instant.ofEpochMilli(cur).atZone(zone).toLocalDate()
                val next = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val part = minOf(next, c.end) - cur
                perDay[day] = (perDay[day] ?: 0L) + part
                cur = minOf(next, c.end)
            }
        }

        val sessionIds = clipped.map { it.row.sessionId }.toSet()
        val inScope = sessions.filter { it.id in sessionIds }
        val sessionFocus = focus.groupBy { it.row.sessionId }.mapValues { (_, v) -> v.sumOf { it.ms } }
        val revs = inScope.mapNotNull { reviews[it.id] }
        fun avg(f: (Review) -> Int) = if (revs.isEmpty()) null else revs.map(f).average().toFloat()

        val bestDay = perDay.entries.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.toPair()

        return StatsResult(
            focusMs = focusMs,
            breakMs = breakMs,
            sessionCount = inScope.size,
            avgSessionMs = if (sessionFocus.isEmpty()) 0 else sessionFocus.values.average().toLong(),
            focusRatio = if (focusMs + breakMs == 0L) 0f else focusMs.toFloat() / (focusMs + breakMs),
            byDay = perDay.toList(),
            byHabit = focus.groupBy { it.row.habitId }.map { (k, v) -> k to v.sumOf { it.ms } }.sortedByDescending { it.second },
            byTask = focus.groupBy { it.row.taskId }.map { (k, v) -> k to v.sumOf { it.ms } }.sortedByDescending { it.second },
            byPhase = focus.groupBy { it.row.phaseId }.map { (k, v) -> k to v.sumOf { it.ms } }.sortedByDescending { it.second },
            breakReasons = breaks.groupBy { it.row.reasonCategory ?: "OTHER" }
                .map { (k, v) -> Triple(k, v.size, v.sumOf { it.ms }) }.sortedByDescending { it.third },
            goalRate = if (revs.isEmpty()) null else revs.map {
                when (it.goalOutcome) { GoalOutcome.YES -> 1f; GoalOutcome.PARTLY -> 0.5f; else -> 0f }
            }.average().toFloat(),
            avgFocus = avg { it.focusRating },
            avgEnergy = avg { it.energyRating },
            avgSatisfaction = avg { it.satisfactionRating },
            bestDay = bestDay,
            activeDays = perDay.count { it.value > 0 },
            longestSessionMs = sessionFocus.values.maxOrNull() ?: 0,
            segments = clipped,
        )
    }

    /** Current and longest streak of days with any focus. Days in [off] neither count nor break a streak. */
    fun streaks(rows: List<SegmentRow>, today: LocalDate = LocalDate.now(), now: Long = System.currentTimeMillis(), off: Set<LocalDate> = emptySet()): Pair<Int, Int> =
        streaksOf(rows.filter { it.type == SegmentType.FOCUS }.map { FocusSpan(it.startedAt, it.endedAt) }, today, now, off)

    /** The same from nothing but when the focus was. */
    fun streaksOf(focus: List<FocusSpan>, today: LocalDate = LocalDate.now(), now: Long = System.currentTimeMillis(), off: Set<LocalDate> = emptySet()): Pair<Int, Int> {
        val days = java.util.TreeSet<LocalDate>()
        focus.forEach { r ->
            // Every calendar day the segment touches counts, so a session past midnight keeps the streak.
            var d = java.time.Instant.ofEpochMilli(r.startedAt).atZone(zone).toLocalDate()
            val last = java.time.Instant.ofEpochMilli(maxOf(r.startedAt, r.endedAt ?: now)).atZone(zone).toLocalDate()
            while (!d.isAfter(last)) { days += d; d = d.plusDays(1) }
        }
        if (days.isEmpty()) return 0 to 0
        var longest = 1; var run = 1
        val list = days.toList()
        for (i in 1 until list.size) {
            var gap = list[i - 1].plusDays(1)
            while (gap.isBefore(list[i]) && gap in off) gap = gap.plusDays(1)
            run = if (gap == list[i]) run + 1 else 1
            longest = maxOf(longest, run)
        }
        var current = 0
        var cur = if (days.contains(today) || today in off) today else today.minusDays(1)
        while (true) {
            if (days.contains(cur)) current++ else if (cur !in off) break
            cur = cur.minusDays(1)
        }
        return current to longest
    }
}
