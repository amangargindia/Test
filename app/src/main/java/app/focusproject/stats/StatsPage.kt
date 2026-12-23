package app.focusproject.stats

import app.focusproject.data.AnswerBrief
import app.focusproject.data.FocusSpan
import app.focusproject.data.Review
import app.focusproject.data.SegmentRow
import app.focusproject.data.Session
import app.focusproject.data.TaskItem
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Everything the Statistics page shows for one period, worked out in one go away from the main thread. */
class StatsPage(
    val project: String, val period: Period, val anchor: LocalDate, val window: Window,
    val result: StatsResult, val previous: StatsResult?, val deep: Deep, val streaks: Pair<Int, Int>,
) {
    /** What a page was read from, and for which project and stretch of time: a page is never made from another period's rows. */
    class Source(val project: String, val span: Pair<Long, Long>, val rows: List<SegmentRow>, val answers: List<AnswerBrief>, val every: List<FocusSpan>)

    companion object {
        fun of(
            s: Source, period: Period, anchor: LocalDate, phase: String?, sessions: List<Session>, reviews: Map<String, Review>, tasks: List<TaskItem>,
            habits: Map<String, String>, off: Set<LocalDate>, now: Long = System.currentTimeMillis(),
        ): StatsPage {
            val rows = if (period == Period.PHASE) s.rows.filter { it.phaseId == phase } else s.rows
            val window = if (period == Period.PHASE || period == Period.PROJECT) Stats.spanOf(rows, now) else Stats.window(period, anchor)
            val result = Stats.compute(rows, sessions, reviews, window, now)
            // The period before, cut at the same point, so a week in progress compares fairly.
            val previous = Insights.previousWindow(period, anchor)?.let { prev ->
                val to = minOf(prev.to, prev.from + minOf(now, window.to) - window.from).coerceAtLeast(prev.from + 1)
                Stats.compute(rows, sessions, reviews, Window(prev.from, to, prev.startDate, Instant.ofEpochMilli(to - 1).atZone(ZoneId.systemDefault()).toLocalDate()), now)
            }
            return StatsPage(s.project, period, anchor, window, result, previous, Insights.compute(result, window, sessions, reviews, tasks, s.answers, previous, habits, now), Stats.streaksOf(s.every, now = now, off = off))
        }
    }
}
