package app.focusproject.stats

import app.focusproject.data.FocusDao
import app.focusproject.data.FocusSpan
import app.focusproject.data.SegmentRow
import app.focusproject.data.SegmentType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import java.time.LocalDate
import java.time.ZoneId

/** The numbers at the top of the Focus page and on the widgets, for one project. */
data class FocusFacts(
    val todayMs: Long = 0, val sessionsToday: Int = 0, val streak: Int = 0,
    /** Focus of each day shown, oldest first; the last one is today. */
    val days: List<Pair<LocalDate, Long>> = emptyList(),
) {
    companion object {
        /** The days before [today] that the Focus page draws, today included. */
        const val DAYS = 16 * 7

        fun window(today: LocalDate, days: Int = DAYS): Window {
            val zone = ZoneId.systemDefault(); val start = today.minusDays(days - 1L)
            return Window(start.atStartOfDay(zone).toInstant().toEpochMilli(), today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), start, today)
        }

        fun of(rows: List<SegmentRow>, spans: List<FocusSpan>, window: Window, off: Set<LocalDate>, now: Long): FocusFacts {
            val r = Stats.compute(rows, emptyList(), emptyMap(), window, now); val today = Stats.window(Period.DAY, window.endDate)
            return FocusFacts(r.byDay.lastOrNull()?.second ?: 0L, r.segments.filter { it.end > today.from }.distinctBy { it.row.sessionId }.size, Stats.streaksOf(spans, window.endDate, now, off).first, r.byDay)
        }

        suspend fun once(dao: FocusDao, project: String, today: LocalDate, off: Set<LocalDate>, days: Int = DAYS, now: Long = System.currentTimeMillis()): FocusFacts {
            val w = window(today, days); return of(dao.observeRowsOf(project, w.from, w.to).first(), dao.observeSpansOf(project).first(), w, off, now)
        }

        /** Follows what is written, and the clock while a session runs. With nothing running the numbers stand still, so nothing is worked out. */
        @OptIn(ExperimentalCoroutinesApi::class)
        fun follow(dao: FocusDao, project: String, today: LocalDate, off: Set<LocalDate>): Flow<FocusFacts> {
            val w = window(today)
            return combine(dao.observeRowsOf(project, w.from, w.to), dao.observeSpansOf(project)) { rows, spans -> rows to spans }.transformLatest { (rows, spans) ->
                val runs = rows.any { it.endedAt == null && it.type == SegmentType.FOCUS }
                do { emit(of(rows, spans, w, off, System.currentTimeMillis())); if (runs) delay(30_000) } while (runs)
            }
        }
    }
}
