package app.focusproject

import android.app.Application
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.focusproject.bubble.bubbleClock
import app.focusproject.data.AppDatabase
import app.focusproject.data.Mistake
import app.focusproject.data.Repository
import app.focusproject.data.Source
import app.focusproject.data.SourceTarget
import app.focusproject.study.CardWriter
import app.focusproject.ui.notePages
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 1.23.0: sources on notes, pages in notes, To learn marks, the bubble clock, several AI cards at once. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class V123Test {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    private fun <T> withRepo(block: suspend (Repository) -> T): T {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).allowMainThreadQueries().build()
        return try { runBlocking { block(Repository(db)) } } finally { db.close() }
    }

    @Test fun version12To13KeepsNotesAndAddsToLearn() {
        val name = "v13.db"
        helper.createDatabase(name, 12).apply {
            execSQL("INSERT INTO notes (id,projectId,title,body,pinned,createdAt,updatedAt,syncSeq) VALUES ('n','p','Formulas','a+b',0,1,1,0)")
            close()
        }
        helper.runMigrationsAndValidate(name, 13, true).close()
        val db = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java, name).addMigrations(app.focusproject.data.MIGRATION_17_18).allowMainThreadQueries().build()
        runBlocking {
            val n = db.dao().allNotes().single()
            assertEquals("Formulas", n.title)
            assertFalse(n.toLearn)
        }
        db.close()
    }

    @Test fun sourcesAttachToNotesAndEditingKeepsTheLink() = withRepo { repo ->
        val p = repo.createProject("P", "", 0xFF3F51B5, "Phase 1")
        val note = app.focusproject.data.Note(projectId = p.id, title = "Optics", body = "")
        repo.saveNote(note)
        val src = repo.saveSource(Source(projectId = p.id, title = "Lecture", url = "https://example.com/v"), emptySet(), emptySet())
        repo.linkSource(src.id, SourceTarget.NOTE, note.id)
        // Saving the source from its dialog (habits and tasks only) keeps the note link.
        repo.saveSource(src.copy(title = "Lecture 1"), emptySet(), emptySet())
        val links = repo.dao.linksOfSource(src.id)
        assertEquals(listOf(SourceTarget.NOTE to note.id), links.map { it.targetType to it.targetId })
        // Given explicitly, the note links are replaced.
        repo.saveSource(src, emptySet(), emptySet(), noteIds = emptySet())
        assertTrue(repo.dao.linksOfSource(src.id).isEmpty())
    }

    @Test fun toLearnMarksEveryKindAndSurvivesEdits() = withRepo { repo ->
        val p = repo.createProject("P", "", 0xFF3F51B5, "Phase 1")
        val h = repo.createHabit(p.selectedPhaseId!!, "H", 0xFF33B679, "h")
        val t = repo.createTask(h.id, "T", "", 60)
        val note = app.focusproject.data.Note(projectId = p.id, title = "N", body = "x").also { repo.saveNote(it) }
        val src = repo.saveSource(Source(projectId = p.id, title = "S", url = "https://example.com"), emptySet(), emptySet())
        val card = repo.createCard(null, "Q", "A", taskId = t.id).single()
        val m = Mistake(projectId = p.id, title = "Sign error", habitId = h.id).also { repo.saveMistake(it) }

        repo.setToLearn("NOTE", note.id, true)
        repo.setToLearn("SOURCE", src.id, true)
        repo.setToLearn("CARD", card.id, true)
        repo.setToLearn("MISTAKE", m.id, true)
        assertTrue(repo.dao.note(note.id)!!.toLearn)
        assertTrue(repo.dao.source(src.id)!!.toLearn)
        assertTrue(repo.dao.card(card.id)!!.toLearn)
        assertFalse(repo.dao.mistake(m.id)!!.learned)

        // Editing the text keeps the mark.
        repo.updateCard(card.id, "Q2", "A2")
        assertTrue(repo.dao.card(card.id)!!.toLearn)
        repo.setToLearn("MISTAKE", m.id, false)
        assertTrue(repo.dao.mistake(m.id)!!.learned)
        repo.setToLearn("CARD", card.id, false)
        assertFalse(repo.dao.card(card.id)!!.toLearn)
    }

    @Test fun notePagesFindsAttachedHtmlOnly() {
        val body = "Intro\n\n[Lens demo](att:abc.html)\n\n![pic](att:p.jpg)\n\n[Paper](att:x.pdf)\n\n[Lens demo](att:abc.html)"
        assertEquals(listOf("Lens demo" to "attachments/abc.html"), notePages(body))
        assertTrue(notePages("no pages").isEmpty())
    }

    @Test fun bubbleClockAlwaysShowsSeconds() {
        assertEquals("0:05", bubbleClock(5_000))
        assertEquals("12:34", bubbleClock((12 * 60 + 34) * 1000L))
        assertEquals("1:18:42", bubbleClock(((60 + 18) * 60 + 42) * 1000L))
        // Seconds turned off in Settings: whole minutes, never mistaken for minutes and seconds.
        assertEquals("25m", bubbleClock((25 * 60 + 9) * 1000L, seconds = false))
        assertEquals("1h18", bubbleClock(((60 + 18) * 60 + 42) * 1000L, seconds = false))
    }

    @Test fun severalAiCardsAreAllKept() {
        val cards = CardWriter.parseCards("""{"cards":[{"front":"mg to g?","back":"1000 mg = 1 g"},{"front":"kg to t?","back":"1000 kg = 1 t"}]}""")
        assertEquals(2, cards.size)
        assertEquals("kg to t?", cards[1].front)
    }
}
