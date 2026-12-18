package app.focusproject

import app.focusproject.data.Card
import app.focusproject.data.CardReview
import app.focusproject.data.SegmentRow
import app.focusproject.data.SegmentType
import app.focusproject.notes.MarkdownStyle
import app.focusproject.stats.DayTotals
import app.focusproject.study.CardStats
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class CardStatsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 12, 18)
    private fun at(d: LocalDate, h: Int) = d.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
    private val now = at(today, 20)
    private val day = 86_400_000L

    private fun card(id: String, state: String, interval: Double, dueInDays: Int, reps: Int = 3, suspended: Boolean = false) =
        Card(id = id, deckId = "d", front = id, back = id, state = state, intervalDays = interval, reps = reps,
            due = now + dueInDays * day, suspended = suspended)

    @Test fun countsForecastButtonsAndRetention() {
        val cards = listOf(
            card("new", "NEW", 0.0, 0, reps = 0),
            card("learn", "LEARNING", 0.0, 0),
            card("young", "REVIEW", 5.0, 2),
            card("mature", "REVIEW", 40.0, -3),
            card("sus", "REVIEW", 40.0, 1, suspended = true),
        )
        val reviews = listOf(
            CardReview(id = "r1", cardId = "young", at = at(today, 9), grade = 3, intervalBefore = 2.0, intervalAfter = 5.0, durationMs = 8_000),
            CardReview(id = "r2", cardId = "mature", at = at(today, 10), grade = 1, intervalBefore = 30.0, intervalAfter = 0.0, durationMs = 300_000),
            CardReview(id = "r3", cardId = "mature", at = at(today, 11), grade = 3, intervalBefore = 0.0, intervalAfter = 40.0, durationMs = 4_000),
            CardReview(id = "r4", cardId = "learn", at = at(today.minusDays(1), 9), grade = 2, intervalBefore = 0.0, intervalAfter = 0.0),
            CardReview(id = "r5", cardId = "gone", at = at(today, 9), grade = 3, intervalBefore = 1.0, intervalAfter = 2.0),
        )
        val s = CardStats.summary(cards, reviews, now, daysBack = 30, daysAhead = 30, zone = zone)

        assertEquals(mapOf(CardStats.Kind.NEW to 1, CardStats.Kind.LEARNING to 1, CardStats.Kind.YOUNG to 1, CardStats.Kind.MATURE to 1), s.counts)
        assertEquals(1, s.suspended)
        assertEquals(1, s.overdue)
        assertEquals(2, s.forecast[0]) // learning card due now and the overdue mature one
        assertEquals(1, s.forecast[2])

        assertEquals(3, s.today.reviews)
        assertEquals(2, s.today.cards)
        assertEquals(1, s.today.again)
        assertEquals(8_000L + 60_000L + 4_000L, s.today.ms) // a long pause counts as a minute at most

        // The answer after a lapse is a relearn, not a learn.
        val todayRow = s.days.last()
        assertEquals(1, todayRow.byKind[CardStats.ReviewKind.RELEARN])
        assertEquals(1, todayRow.byKind[CardStats.ReviewKind.MATURE])
        assertEquals(1, todayRow.byKind[CardStats.ReviewKind.YOUNG])
        assertEquals(30, s.days.size)

        assertEquals(1, s.retention.youngPassed); assertEquals(1, s.retention.youngTotal)
        assertEquals(0, s.retention.maturePassed); assertEquals(1, s.retention.matureTotal)
        assertEquals(0.5, s.retention.all!!, 1e-9)
        assertEquals(2, s.buttons[CardStats.Kind.LEARNING]!!.total)

        assertEquals(2, s.streakDays)
        assertEquals(2, s.studiedDays)
        assertEquals(1, s.intervals.first { it.first == "4-7 d" }.second)
        assertEquals(1, s.intervals.first { it.first == "1-3 mo" }.second)
    }

    @Test fun emptyIsSafe() {
        val s = CardStats.summary(emptyList(), emptyList(), now, zone = zone)
        assertEquals(0, s.today.reviews)
        assertEquals(null, s.retention.all)
        assertEquals(null, s.averageMsPerCard)
        assertEquals(0, s.streakDays)
    }

    @Test fun dayTotalsSplitAtMidnightAndGridStartsMonday() {
        val rows = listOf(SegmentRow("a", "s", SegmentType.FOCUS, at(today, 23), at(today.plusDays(1), 1), null, "t", "h", "p", "pr"),
            SegmentRow("b", "s", SegmentType.BREAK, at(today, 10), at(today, 12), null, "t", "h", "p", "pr"))
        val m = DayTotals.focusByDay(rows, today, today.plusDays(1), now, zone)
        assertEquals(3_600_000L, m[today]); assertEquals(3_600_000L, m[today.plusDays(1)])
        assertEquals(listOf(0, 1, 2, 3, 4), listOf(0L, 60_000L, 40 * 60_000L, 90 * 60_000L, 3 * 3_600_000L).map(DayTotals::level))
        val g = DayTotals.grid(YearMonth.of(2026, 12))
        assertEquals(LocalDate.of(2026, 11, 30), g.first().first())
        assertTrue(g.all { it.size == 7 })
        assertTrue(g.last().contains(LocalDate.of(2026, 12, 31)))
    }

    @Test fun livePreviewHidesMarkupOutsideTheEditedLineAndKeepsTheCursorInBounds() {
        val c = Color.Black
        val text = "# Title\n**bold** and [[Link]]\n- item\nediting **here**"
        val editing = text.lastIndexOf("editing")
        val t = MarkdownStyle(c, c, c, c, c, c, reveal = editing..text.length).filter(AnnotatedString(text))
        val shown = t.text.text
        assertTrue(shown, shown.startsWith("Title\nbold and Link\n\u2022 item\n"))
        assertTrue(shown.endsWith("editing **here**"))
        for (o in 0..text.length) {
            val tr = t.offsetMapping.originalToTransformed(o)
            assertTrue("o=$o -> $tr", tr in 0..shown.length)
        }
        for (o in 0..shown.length) assertTrue(t.offsetMapping.transformedToOriginal(o) in 0..text.length)
        assertEquals(editing - (text.length - shown.length), t.offsetMapping.originalToTransformed(editing))
    }
}
