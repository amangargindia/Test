package app.focusproject

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.focusproject.data.AppDatabase
import app.focusproject.data.Mistake
import app.focusproject.data.Note
import app.focusproject.data.Repository
import app.focusproject.data.Snapshot
import app.focusproject.data.Source
import app.focusproject.data.SourceKind
import app.focusproject.data.SourceTarget
import app.focusproject.data.TrashKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MistakesTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: Repository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).allowMainThreadQueries().build()
        repo = Repository(db)
    }

    @After fun tearDown() = db.close()

    @Test fun mistakesLinkHabitsTasksNotesAndSources() = runBlocking {
        val p = repo.createProject("Exams", "", 0xFF3F51B5, "Phase 1")
        val h = repo.createHabit(p.selectedPhaseId!!, "Mathematics", 0xFF33B679, "math")
        val t = repo.createTask(h.id, "Class 6", "", 60)
        // A task sets the habit; text is trimmed.
        val m = repo.saveMistake(Mistake(projectId = p.id, title = "  Sign error  ", taskId = t.id, lesson = " Check signs when moving terms "))
        assertEquals("Sign error", m.title)
        assertEquals(h.id, m.habitId)
        assertEquals("Check signs when moving terms", m.lesson)
        // Notes attach and detach; the note itself is unchanged.
        val n = Note(projectId = p.id, title = "Moving terms")
        repo.saveNote(n)
        repo.attachNoteToMistake(m.id, n.id)
        repo.attachNoteToMistake(m.id, n.id)
        assertEquals(1, db.dao().allMistakeNotes().size)
        assertNull(db.dao().note(n.id)!!.taskId)
        // Sources link to mistakes, and saving the source from its own dialog keeps that link.
        val s = repo.saveSource(Source(projectId = p.id, title = "NCERT", kind = SourceKind.BOOK, url = "https://example.org"), emptySet(), emptySet())
        repo.linkSource(s.id, SourceTarget.MISTAKE, m.id)
        repo.saveSource(s.copy(title = "NCERT Maths"), setOf(h.id), emptySet())
        assertEquals(setOf(SourceTarget.MISTAKE, SourceTarget.HABIT), db.dao().linksOfSource(s.id).map { it.targetType }.toSet())
        repo.detachNoteFromMistake(m.id, n.id)
        assertTrue(db.dao().allMistakeNotes().isEmpty())
        // Learned, then deleted to the bin and restored with its links.
        repo.saveMistake(m.copy(learned = true))
        assertTrue(db.dao().mistake(m.id)!!.learned)
        repo.attachNoteToMistake(m.id, n.id)
        repo.deleteMistake(m.id)
        assertTrue(repo.trash().any { it.kind == TrashKind.MISTAKE && it.id == m.id })
        repo.restoreItem(TrashKind.MISTAKE, m.id)
        assertNull(db.dao().mistake(m.id)!!.deletedAt)
        assertEquals(1, db.dao().allMistakeNotes().size)
        // A name is required.
        assertTrue(runCatching { repo.saveMistake(Mistake(projectId = p.id, title = " ")) }.isFailure)
    }

    @Test fun backupsKeepMistakes() = runBlocking {
        val p = repo.createProject("Exams", "", 0xFF3F51B5, "Phase 1")
        val m = repo.saveMistake(Mistake(projectId = p.id, title = "Rushed the last question"))
        val n = Note(projectId = p.id, title = "Time plan"); repo.saveNote(n)
        repo.attachNoteToMistake(m.id, n.id)
        val json = Repository.json.encodeToString(Snapshot.serializer(), repo.snapshot("test"))
        repo.replaceAll(Repository.json.decodeFromString(Snapshot.serializer(), json))
        assertEquals(listOf("Rushed the last question"), db.dao().allMistakes().map { it.title })
        assertEquals(1, db.dao().allMistakeNotes().size)
    }
}
