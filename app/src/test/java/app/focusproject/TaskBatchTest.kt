package app.focusproject

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.focusproject.data.AppDatabase
import app.focusproject.data.Note
import app.focusproject.data.Repository
import app.focusproject.data.TaskStatus
import app.focusproject.export.HabitExport
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Subtasks, moving and deleting several tasks at once, and the protected review habit (1.9.0). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TaskBatchTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: Repository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = Repository(db)
    }

    @After fun tearDown() = db.close()

    @Test fun subtasksAddTickReorderDeleteAndBackUp() = runBlocking {
        val p = repo.createProject("Board exams", "", 0xFF3F51B5, "Phase 1")
        val h = repo.createHabit(p.selectedPhaseId!!, "Mathematics", 0xFF33B679, "math")
        val t = repo.createTask(h.id, "Class 6", "", 60)
        val a = repo.addSubtask(t.id, " Read chapter ")
        val b = repo.addSubtask(t.id, "Solve exercises")
        assertEquals("Read chapter", a.title)
        repo.updateSubtask(a.id, done = true)
        repo.moveSubtask(b.id, up = true)
        assertEquals(listOf("Solve exercises", "Read chapter"), repo.dao.subtasksOf(t.id).map { it.title })
        assertTrue(repo.dao.subtask(a.id)!!.done)

        val text = HabitExport.text(HabitExport.doc(h.name, p.name, null, listOf(t), mapOf(t.id to repo.dao.subtasksOf(t.id))))
        assertTrue(text, text.contains("    [ ] Solve exercises\n    [x] Read chapter"))

        repo.createTask(h.id, "Class 7", "Done already", null).also { repo.setTasksDone(listOf(it.id), true) }
        val all = HabitExport.doc(h.name, p.name, null, repo.dao.tasksOfHabit(h.id).let { ts -> ts }, mapOf(t.id to repo.dao.subtasksOf(t.id)))
        val open = HabitExport.filter(all, done = false, descriptions = false, subtasks = false)
        assertEquals(listOf("Class 6"), open.items.map { it.title })
        assertTrue(open.items.all { it.description.isEmpty() && it.subtasks.isEmpty() })
        assertEquals(2, HabitExport.filter(all).items.size)

        val snap = repo.snapshot("test")
        assertEquals(2, snap.subtasks.size)
        repo.deleteSubtask(b.id)
        assertEquals(1, repo.dao.subtasksOf(t.id).size)
        repo.replaceAll(snap)
        assertEquals(2, repo.dao.subtasksOf(t.id).size)
    }

    @Test fun severalTasksMoveWithTheirNotesAndCards() = runBlocking {
        val p = repo.createProject("Board exams", "", 0xFF3F51B5, "Phase 1")
        val maths = repo.createHabit(p.selectedPhaseId!!, "Mathematics", 0xFF33B679, "math")
        val physics = repo.createHabit(p.selectedPhaseId!!, "Physics", 0xFF039BE5, "science")
        val t1 = repo.createTask(maths.id, "Class 6", "", null)
        val t2 = repo.createTask(maths.id, "Class 7", "", null)
        repo.saveNote(Note(projectId = p.id, habitId = maths.id, taskId = t1.id, title = "Formulas"))
        val card = repo.createCard(null, "2 + 2", "4", taskId = t2.id).first()

        repo.moveTasks(listOf(t1.id, t2.id), physics.id)
        assertEquals(physics.id, repo.dao.task(t1.id)!!.habitId)
        assertEquals(physics.id, repo.dao.task(t2.id)!!.habitId)
        assertEquals(physics.id, repo.dao.allNotes().single().habitId)
        assertEquals(t2.id, repo.dao.card(card.id)!!.taskId)

        repo.setTasksDone(listOf(t1.id, t2.id), true)
        assertTrue(listOf(t1.id, t2.id).all { repo.dao.task(it)!!.status == TaskStatus.DONE })
        repo.deleteTasks(listOf(t1.id))
        assertNotNull(repo.dao.task(t1.id)!!.deletedAt)
    }

    @Test fun theReviewHabitCannotBeDeleted() = runBlocking {
        val p = repo.createProject("Board exams", "", 0xFF3F51B5, "Phase 1")
        val h = repo.ensureReviewHabit(p.id)!!
        val failed = runCatching { repo.deleteHabit(h.id) }.isFailure
        assertTrue(failed)
        assertEquals(null, repo.dao.habit(h.id)!!.deletedAt)
    }

    @Test fun starredTasksAndHabitsAreKeptAndBackedUp() = runBlocking {
        val p = repo.createProject("Board exams", "", 0xFF3F51B5, "Phase 1")
        val h = repo.createHabit(p.selectedPhaseId!!, "Mathematics", 0xFF33B679, "math")
        val a = repo.createTask(h.id, "Class 6", "", null)
        val b = repo.createTask(h.id, "Class 7", "", null)
        repo.setTasksStarred(listOf(b.id), true)
        repo.setHabitStarred(h.id, true)
        assertTrue(repo.dao.task(b.id)!!.starred)
        assertEquals(false, repo.dao.task(a.id)!!.starred)
        assertTrue(repo.dao.habit(h.id)!!.starred)
        val snap = repo.snapshot("test")
        repo.setTasksStarred(listOf(b.id), false)
        repo.replaceAll(snap)
        assertTrue(repo.dao.task(b.id)!!.starred)
    }
}
