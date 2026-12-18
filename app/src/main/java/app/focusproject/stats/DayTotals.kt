package app.focusproject.stats

import app.focusproject.data.SegmentRow
import app.focusproject.data.SegmentType
import app.focusproject.data.TaskItem
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Focus time and planned tasks per calendar day, for the calendar heat map. */
object DayTotals {
    /** Focus milliseconds per day between [from] and [to] (inclusive); a session over midnight is split. */
    fun focusByDay(rows: List<SegmentRow>, from: LocalDate, to: LocalDate, now: Long, zone: ZoneId = ZoneId.systemDefault()): Map<LocalDate, Long> {
        val out = HashMap<LocalDate, Long>()
        for (r in rows) {
            if (r.type != SegmentType.FOCUS) continue
            var start = r.startedAt
            val end = r.endedAt ?: now
            while (start < end) {
                val day = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
                val dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val stop = minOf(end, dayEnd)
                if (!day.isBefore(from) && !day.isAfter(to)) out[day] = (out[day] ?: 0L) + (stop - start)
                start = stop
            }
        }
        return out
    }

    /** Heat level 0 to 4: none, under 30 minutes, under an hour, under two hours, two hours or more. */
    fun level(ms: Long): Int = when {
        ms <= 0 -> 0
        ms < 30 * 60_000L -> 1
        ms < 60 * 60_000L -> 2
        ms < 120 * 60_000L -> 3
        else -> 4
    }

    fun day(ms: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    /** Open tasks due on each day, and tasks finished on each day. */
    fun dueByDay(tasks: List<TaskItem>, zone: ZoneId = ZoneId.systemDefault()): Map<LocalDate, List<TaskItem>> =
        tasks.filter { it.deletedAt == null && it.dueDate != null }.groupBy { day(it.dueDate!!, zone) }

    fun doneByDay(tasks: List<TaskItem>, zone: ZoneId = ZoneId.systemDefault()): Map<LocalDate, List<TaskItem>> =
        tasks.filter { it.deletedAt == null && it.completedAt != null }.groupBy { day(it.completedAt!!, zone) }

    /** The days shown for [month]: whole weeks from Monday, so 4 to 6 rows of 7. */
    fun grid(month: YearMonth): List<List<LocalDate>> {
        val first = month.atDay(1)
        val start = first.minusDays((first.dayOfWeek.value - 1).toLong())
        val last = month.atEndOfMonth()
        val weeks = mutableListOf<List<LocalDate>>()
        var d = start
        while (!d.isAfter(last)) { weeks += (0 until 7).map { d.plusDays(it.toLong()) }; d = d.plusDays(7) }
        return weeks
    }
}
