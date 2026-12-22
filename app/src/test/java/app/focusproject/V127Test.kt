package app.focusproject

import android.app.Application
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.focusproject.calendar.CalendarSync
import app.focusproject.data.AppDatabase
import app.focusproject.data.Note
import app.focusproject.data.Repository
import app.focusproject.data.SegmentRow
import app.focusproject.data.SegmentType
import app.focusproject.notes.ListContinue
import app.focusproject.notes.Markdown
import app.focusproject.stats.Stats
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class V127Test {
    private fun typeEnter(text: String, at: Int): TextFieldValue? {
        val old = TextFieldValue(text, TextRange(at))
        val new = TextFieldValue(text.substring(0, at) + "\n" + text.substring(at), TextRange(at + 1))
        return ListContinue.apply(old, new)
    }

    @Test fun listsContinueOnEnter() {
        assertEquals("- one\n- ", typeEnter("- one", 5)!!.text)
        assertEquals("1. a\n2. ", typeEnter("1. a", 4)!!.text)
        assertEquals("- [ ] ", typeEnter("- [x] a", 7)!!.text.substringAfter("\n"))
        assertEquals("> q\n> ", typeEnter("> q", 3)!!.text)
        // An empty item ends the list.
        assertEquals("- one\n", typeEnter("- one\n- ", 8)!!.text)
        // Plain text is left alone.
        assertNull(typeEnter("hello", 5))
    }

    @Test fun formulasReadableInPreviews() {
        assertEquals("Area is (a)/(b) and x²", Markdown.plainText("Area is \$\\frac{a}{b}\$ and \$x^2\$"))
        assertTrue(Markdown.plainText("\$\\alpha + \\sqrt{x}\$").contains("α + √(x)"))
    }

    @Test fun taskColoursAreStableAndNeverGraphite() {
        assertEquals(CalendarSync.taskColor("abc"), CalendarSync.taskColor("abc"))
        val colours = (1..40).map { CalendarSync.taskColor("task-$it") }.toSet()
        assertTrue(colours.size >= 6)
        assertTrue(CalendarSync.GRAPHITE !in colours)
    }

    @Test fun offDaysKeepTheStreak() {
        val zone = ZoneId.systemDefault()
        fun row(d: LocalDate): SegmentRow {
            val s = d.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
            return SegmentRow("s$d", "x$d", SegmentType.FOCUS, s, s + 3_600_000, null, "t", "h", "ph", "p")
        }
        val today = LocalDate.of(2026, 12, 20)
        val rows = listOf(today.minusDays(4), today.minusDays(3), today.minusDays(1), today).map(::row)
        assertEquals(2, Stats.streaks(rows, today, off = emptySet()).first)
        assertEquals(4, Stats.streaks(rows, today, off = setOf(today.minusDays(2))).first)
    }

    @Test fun abandonedSessionIsGoneButRestorable() {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).allowMainThreadQueries().build()
        try { runBlocking {
            val repo = Repository(db)
            val p = repo.createProject("P", "", 0xFF3F51B5, "Phase 1")
            val h = repo.createHabit(p.selectedPhaseId!!, "Maths", 0xFF33B679, "m")
            val t = repo.createTask(h.id, "Ch 1", "", null)
            val s = repo.startSession(t.id, "STOPWATCH", "goal", null, null)
            repo.abandonSession()
            assertNull(repo.dao.runningSession())
            assertNull(repo.dao.observeUnreviewedSession().first())
            assertTrue(repo.dao.session(s.id)!!.deletedAt != null)
        } } finally { db.close() }
    }

    @Test fun noteKeepsMarkerAndPractice() {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).allowMainThreadQueries().build()
        try { runBlocking {
            val repo = Repository(db)
            val p = repo.createProject("P", "", 0xFF3F51B5, "Phase 1")
            repo.saveNote(Note(id = "n1", projectId = p.id, title = "T", cardsMade = true, practice = "What is 2+2?"))
            val n = repo.dao.note("n1")!!
            assertTrue(n.cardsMade); assertEquals("What is 2+2?", n.practice)
            assertNotEquals("", Markdown.plainText(n.body + "x"))
        } } finally { db.close() }
    }
}
