package app.focusproject

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.focusproject.data.AppDatabase
import app.focusproject.data.Mistake
import app.focusproject.data.Note
import app.focusproject.data.Repository
import app.focusproject.data.Source
import app.focusproject.data.SourceTarget
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Notes, mistakes and sources link to each other in every direction. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class V126Test {
    @Test fun notesMistakesAndSourcesInterlink() {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).allowMainThreadQueries().build()
        try { runBlocking {
            val repo = Repository(db)
            val p = repo.createProject("P", "", 0xFF3F51B5, "Phase 1")
            val note = Note(projectId = p.id, title = "Long division").also { repo.saveNote(it) }
            val m = Mistake(projectId = p.id, title = "Dropped a digit").also { repo.saveMistake(it) }
            // Source dialog: link a note and a mistake at once.
            val src = repo.saveSource(Source(projectId = p.id, title = "Method video", url = "https://example.com/v"), emptySet(), emptySet(),
                mistakeIds = setOf(m.id), noteIds = setOf(note.id))
            // Note page: attach the note to the mistake.
            repo.attachNoteToMistake(m.id, note.id)

            val links = repo.dao.linksOfSource(src.id).map { it.targetType to it.targetId }.toSet()
            assertEquals(setOf(SourceTarget.MISTAKE to m.id, SourceTarget.NOTE to note.id), links)
            assertEquals(listOf(note.id), repo.dao.allMistakeNotes().filter { it.mistakeId == m.id }.map { it.noteId })

            // Unlinking the mistake in the source dialog keeps the note link.
            repo.saveSource(src, emptySet(), emptySet(), mistakeIds = emptySet(), noteIds = setOf(note.id))
            assertEquals(listOf(SourceTarget.NOTE to note.id), repo.dao.linksOfSource(src.id).map { it.targetType to it.targetId })
        } } finally { db.close() }
    }

    /** Links add up: a note on a habit stays there when it is also linked to a mistake and a source, and the same for the others. */
    @Test fun linksAreNotOneOff() {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).allowMainThreadQueries().build()
        try { runBlocking {
            val repo = Repository(db)
            val p = repo.createProject("P", "", 0xFF3F51B5, "Phase 1")
            val h = repo.createHabit(p.selectedPhaseId!!, "Maths", 0xFF33B679, "m")
            val note = Note(projectId = p.id, habitId = h.id, title = "Fractions").also { repo.saveNote(it) }
            val m1 = Mistake(projectId = p.id, habitId = h.id, title = "Flipped the fraction").also { repo.saveMistake(it) }
            val m2 = Mistake(projectId = p.id, title = "Forgot to simplify").also { repo.saveMistake(it) }
            val src = repo.saveSource(Source(projectId = p.id, title = "Book", url = "https://example.com/b"), setOf(h.id), emptySet())
            val src2 = repo.saveSource(Source(projectId = p.id, title = "Video", url = "https://example.com/v"), emptySet(), emptySet())

            repo.attachNoteToMistake(m1.id, note.id); repo.attachNoteToMistake(m2.id, note.id)
            repo.linkSource(src.id, SourceTarget.NOTE, note.id); repo.linkSource(src2.id, SourceTarget.NOTE, note.id)
            repo.linkSource(src.id, SourceTarget.MISTAKE, m1.id)

            // The note keeps its habit and has both mistakes and both sources.
            assertEquals(h.id, repo.dao.note(note.id)?.habitId)
            assertEquals(setOf(m1.id, m2.id), repo.dao.allMistakeNotes().filter { it.noteId == note.id }.map { it.mistakeId }.toSet())
            assertEquals(2, listOf(src.id, src2.id).count { s -> repo.dao.linksOfSource(s).any { it.targetId == note.id } })
            // The source stays on its habit as well as on the note and the mistake; the mistake keeps its habit.
            assertEquals(setOf(h.id, note.id, m1.id), repo.dao.linksOfSource(src.id).map { it.targetId }.toSet())
            assertEquals(h.id, repo.dao.mistake(m1.id)?.habitId)
            // Editing the source's habits leaves its note and mistake links alone.
            repo.saveSource(src, emptySet(), emptySet())
            assertEquals(setOf(note.id, m1.id), repo.dao.linksOfSource(src.id).map { it.targetId }.toSet())
        } } finally { db.close() }
    }
}
