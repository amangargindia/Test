package app.focusproject.stats

import app.focusproject.data.BreakReason
import app.focusproject.data.CardReview
import app.focusproject.data.GoalOutcome
import app.focusproject.data.Review
import app.focusproject.data.SegmentType
import app.focusproject.data.Session
import app.focusproject.data.TaskItem
import app.focusproject.data.TaskStatus
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Deeper analysis on top of [StatsResult]: patterns, trends, comparisons and plain-language findings. */
data class Deep(
    /** Focus per hour of day (0-23), summed over the window. */
    val byHour: LongArray,
    /** Average focus per weekday (Monday first), over the weekdays the window contains. */
    val byWeekday: List<Pair<DayOfWeek, Long>>,
    /** Sessions by length: label to count. */
    val lengths: List<Pair<String, Int>>,
    /** Focus per day per habit, for stacked bars. */
    val dayHabit: List<Pair<LocalDate, Map<String, Long>>>,
    /** Running total of focus by day. */
    val cumulative: List<Pair<LocalDate, Long>>,
    /** Average session ratings per day that has reviews: focus, energy, satisfaction. */
    val ratingTrend: List<Triple<LocalDate, Float, Float>>,
    val goalCounts: Map<String, Int>,
    val tasksCompleted: Int,
    val avgTimePerCompletedTaskMs: Long?,
    val cardReviews: Int,
    val cardRetention: Float?,
    val previous: StatsResult?,
    val insights: List<Insight>,
)

data class Insight(val title: String, val body: String, val kind: Kind) {
    enum class Kind { GOOD, NEUTRAL, WATCH }
}

object Insights {
    private val zone get() = ZoneId.systemDefault()
    private fun dateOf(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    val lengthBuckets = listOf("<15m" to 15, "15-30" to 30, "30-45" to 45, "45-60" to 60, "1-1.5h" to 90, "1.5h+" to Int.MAX_VALUE)

    fun compute(
        r: StatsResult,
        window: Window,
        sessions: List<Session>,
        reviews: Map<String, Review>,
        tasks: Collection<TaskItem>,
        cardReviews: List<CardReview>,
        previous: StatsResult?,
        habitNames: Map<String, String>,
        now: Long = System.currentTimeMillis(),
    ): Deep {
        val focus = r.segments.filter { it.row.type == SegmentType.FOCUS }

        // Hour of day, splitting segments at hour boundaries.
        val byHour = LongArray(24)
        focus.forEach { c ->
            var cur = c.start
            while (cur < c.end) {
                val z = Instant.ofEpochMilli(cur).atZone(zone)
                val nextHour = z.withMinute(0).withSecond(0).withNano(0).plusHours(1).toInstant().toEpochMilli()
                val end = minOf(nextHour, c.end)
                byHour[z.hour] += end - cur
                cur = end
            }
        }

        // Weekday averages: total per weekday divided by how many of that weekday the window has (up to today).
        val lastDay = minOf(window.endDate, dateOf(now))
        val dayCounts = HashMap<DayOfWeek, Int>()
        var d = window.startDate
        while (!d.isAfter(lastDay)) { dayCounts.merge(d.dayOfWeek, 1, Int::plus); d = d.plusDays(1) }
        val perWeekday = HashMap<DayOfWeek, Long>()
        r.byDay.forEach { (day, ms) -> perWeekday.merge(day.dayOfWeek, ms, Long::plus) }
        val byWeekday = DayOfWeek.entries.map { it to (perWeekday[it] ?: 0L) / (dayCounts[it] ?: 1).coerceAtLeast(1) }

        // Session lengths.
        val sessionFocus = focus.groupBy { it.row.sessionId }.mapValues { (_, v) -> v.sumOf { it.ms } }
        val lengths = lengthBuckets.mapIndexed { i, (label, max) ->
            val min = if (i == 0) 0 else lengthBuckets[i - 1].second
            label to sessionFocus.values.count { ms -> val m = ms / 60_000; m >= min && m < max }
        }

        // Stacked days by habit.
        val dayHabit = r.byDay.map { (day, _) -> day to HashMap<String, Long>() }.toMap(LinkedHashMap())
        focus.forEach { c ->
            var cur = c.start
            while (cur < c.end) {
                val day = dateOf(cur)
                val next = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val end = minOf(next, c.end)
                dayHabit[day]?.merge(c.row.habitId, end - cur, Long::plus)
                cur = end
            }
        }

        var running = 0L
        val cumulative = r.byDay.map { (day, ms) -> running += ms; day to running }

        val sessionIds = r.segments.map { it.row.sessionId }.toSet()
        val inScope = sessions.filter { it.id in sessionIds }
        val ratingTrend = inScope.mapNotNull { s -> reviews[s.id]?.let { dateOf(s.startedAt) to it } }
            .groupBy({ it.first }, { it.second }).toSortedMap()
            .map { (day, rs) -> Triple(day, rs.map { it.focusRating }.average().toFloat(), rs.map { it.satisfactionRating }.average().toFloat()) }

        val goalCounts = linkedMapOf(GoalOutcome.YES to 0, GoalOutcome.PARTLY to 0, GoalOutcome.NO to 0, "NONE" to 0)
        inScope.filter { it.endedAt != null }.forEach { s -> goalCounts.merge(reviews[s.id]?.goalOutcome ?: "NONE", 1, Int::plus) }

        val completed = tasks.filter { it.status == TaskStatus.DONE && it.deletedAt == null && (it.completedAt ?: 0) in window.from until window.to }
        val allFocusByTask = sessions.filter { it.deletedAt == null }.groupBy { it.taskId }.mapValues { (_, v) -> v.sumOf { it.focusMs } }
        val avgPerTask = completed.mapNotNull { allFocusByTask[it.id]?.takeIf { ms -> ms > 0 } }.takeIf { it.isNotEmpty() }?.average()?.toLong()

        val cards = cardReviews.filter { it.at in window.from until window.to }
        val retention = if (cards.isEmpty()) null else cards.count { it.grade > 1 } / cards.size.toFloat()

        val insights = findings(r, previous, byHour, byWeekday, sessionFocus, inScope, reviews, habitNames, completed.size, retention, window, now)

        return Deep(byHour, byWeekday, lengths, dayHabit.toList(), cumulative, ratingTrend, goalCounts,
            completed.size, avgPerTask, cards.size, retention, previous, insights)
    }

    private fun pct(a: Long, b: Long): Int? = if (b <= 0) null else (((a - b) * 100.0) / b).roundToInt()

    private fun hourLabel(h: Int): String = java.time.LocalTime.of(h, 0).format(java.time.format.DateTimeFormatter.ofPattern("h a", Locale.getDefault())).lowercase()

    private fun dur(ms: Long): String {
        val m = ms / 60_000
        return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
    }

    /** Plain-language findings, most useful first. Each needs enough data to be meaningful. */
    private fun findings(
        r: StatsResult, previous: StatsResult?, byHour: LongArray, byWeekday: List<Pair<DayOfWeek, Long>>,
        sessionFocus: Map<String, Long>, sessions: List<Session>, reviews: Map<String, Review>, habitNames: Map<String, String>,
        completed: Int, retention: Float?, window: Window, now: Long,
    ): List<Insight> {
        val out = ArrayList<Insight>()
        if (r.focusMs == 0L) return listOf(Insight("No focus recorded yet", "Start a session from the Focus or Plan tab and this page fills in.", Insight.Kind.NEUTRAL))

        // Change against the previous period.
        if (previous != null && previous.focusMs > 0) {
            val change = pct(r.focusMs, previous.focusMs)
            if (change != null && abs(change) >= 5) out += if (change > 0)
                Insight("Up $change% on last period", "${dur(r.focusMs)} of focus against ${dur(previous.focusMs)} at the same point last period.", Insight.Kind.GOOD)
            else Insight("Down ${-change}% on last period", "${dur(r.focusMs)} of focus against ${dur(previous.focusMs)} at the same point last period.", Insight.Kind.WATCH)
        }

        // Peak two-hour window.
        if (r.focusMs >= 2 * 3_600_000L) {
            val best = (0 until 24).maxByOrNull { h -> byHour[h] + byHour[(h + 1) % 24] }!!
            val share = ((byHour[best] + byHour[(best + 1) % 24]) * 100 / r.focusMs).toInt()
            out += Insight("You focus most from ${hourLabel(best)} to ${hourLabel((best + 2) % 24)}", "$share% of your focus falls in these two hours. Guard them for the hardest tasks.", Insight.Kind.NEUTRAL)
        }

        // Best weekday.
        val days = java.time.temporal.ChronoUnit.DAYS.between(window.startDate, window.endDate) + 1
        if (days >= 14) byWeekday.maxByOrNull { it.second }?.takeIf { it.second > 0 }?.let { (dow, ms) ->
            out += Insight("${dow.getDisplayName(TextStyle.FULL, Locale.getDefault())} is your strongest day", "On average ${dur(ms)} of focus.", Insight.Kind.NEUTRAL)
        }

        // Ratings by session length.
        val rated = sessions.mapNotNull { s -> reviews[s.id]?.let { (sessionFocus[s.id] ?: s.focusMs) to it } }
        if (rated.size >= 6) {
            val (long, short) = rated.partition { it.first >= 45 * 60_000L }
            if (long.size >= 3 && short.size >= 3) {
                val l = long.map { it.second.focusRating }.average(); val s = short.map { it.second.focusRating }.average()
                if (abs(l - s) >= 0.4) out += Insight(
                    if (l > s) "Longer sessions go better" else "Shorter sessions go better",
                    "Your focus rating averages ${"%.1f".format(l)} in sessions of 45 minutes or more and ${"%.1f".format(s)} in shorter ones.",
                    Insight.Kind.NEUTRAL)
            }
            // Time of day and focus quality.
            val morning = rated.filter { (_, rv) -> sessions.firstOrNull { it.id == rv.sessionId }?.let { Instant.ofEpochMilli(it.startedAt).atZone(zone).hour < 12 } == true }
            val later = rated - morning.toSet()
            if (morning.size >= 3 && later.size >= 3) {
                val m = morning.map { it.second.focusRating }.average(); val a = later.map { it.second.focusRating }.average()
                if (abs(m - a) >= 0.4) out += Insight(if (m > a) "Mornings rate higher" else "Afternoons and evenings rate higher",
                    "Focus rating ${"%.1f".format(maxOf(m, a))} against ${"%.1f".format(minOf(m, a))}.", Insight.Kind.NEUTRAL)
            }
        }

        // Break costs.
        val distracting = r.breakReasons.filter { it.first in listOf(BreakReason.PHONE.name, BreakReason.DISTRACTION.name, BreakReason.INTERRUPTION.name) }
        val lost = distracting.sumOf { it.third }
        if (lost >= 10 * 60_000L) out += Insight("${dur(lost)} went to the phone, distractions and interruptions",
            "${distracting.sumOf { it.second }} breaks. That is ${(lost * 100 / (r.focusMs + r.breakMs)).toInt()}% of your session time.", Insight.Kind.WATCH)
        if (r.focusRatio in 0.01f..0.75f && r.sessionCount >= 3) out += Insight("Breaks take ${100 - (r.focusRatio * 100).toInt()}% of session time",
            "Most people sustain 80% or more. Shorter breaks, or ending the session instead of pausing, would raise it.", Insight.Kind.WATCH)

        // Goals.
        r.goalRate?.let { g ->
            out += if (g >= 0.75f) Insight("You meet ${(g * 100).toInt()}% of your session goals", "Your goals are well sized. Consider stretching them a little.", Insight.Kind.GOOD)
            else if (g < 0.5f) Insight("Only ${(g * 100).toInt()}% of session goals met", "Smaller, more specific goals tend to be met more often.", Insight.Kind.WATCH)
            else Insight("${(g * 100).toInt()}% of session goals met", "About half: a healthy level of challenge.", Insight.Kind.NEUTRAL)
        }

        // Habit balance.
        if (r.byHabit.size >= 2) {
            val top = r.byHabit.first()
            val share = (top.second * 100 / r.focusMs).toInt()
            if (share >= 60) out += Insight("${habitNames[top.first] ?: "One habit"} takes $share% of your time",
                "The rest share ${100 - share}%. Check that this matches your plan.", Insight.Kind.NEUTRAL)
        }

        // Consistency.
        val elapsedDays = (java.time.temporal.ChronoUnit.DAYS.between(window.startDate, minOf(window.endDate, dateOf(now))) + 1).coerceAtLeast(1)
        if (elapsedDays >= 7) {
            val c = r.activeDays * 100 / elapsedDays
            out += if (c >= 80) Insight("Focused on ${r.activeDays} of $elapsedDays days", "Very consistent.", Insight.Kind.GOOD)
            else Insight("Focused on ${r.activeDays} of $elapsedDays days", "A short session on the empty days would keep momentum.", if (c < 50) Insight.Kind.WATCH else Insight.Kind.NEUTRAL)
        }

        if (completed > 0) out += Insight("$completed task${if (completed == 1) "" else "s"} completed", "In this period.", Insight.Kind.GOOD)
        retention?.let { out += Insight("Flashcard recall ${(it * 100).toInt()}%", if (it >= 0.85f) "Strong memory. You can add new cards." else "Recall below 85%: review more often or split hard cards.", if (it >= 0.85f) Insight.Kind.GOOD else Insight.Kind.WATCH) }
        return out
    }

    /** Previous window of the same length (for day, week, month and year). */
    fun previousWindow(period: Period, anchor: LocalDate): Window? =
        if (period == Period.PHASE || period == Period.PROJECT) null else Stats.window(period, Stats.shift(period, anchor, -1))
}
