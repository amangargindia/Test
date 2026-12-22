package app.focusproject

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.focusproject.data.AppDatabase
import app.focusproject.data.Note
import app.focusproject.data.Repository
import app.focusproject.data.TaskStatus
import app.focusproject.data.TrashKind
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

    /** The bin asks the database for deleted rows only; what went together with something bigger is listed under that. */
    @Test fun theRecycleBinListsEachThingOnce() = runBlocking<Unit> {
        val p = repo.createProject("Board exams", "", 0xFF3F51B5, "Phase 1")
        val h = repo.createHabit(p.selectedPhaseId!!, "Mathematics", 0xFF33B679, "math")
        val kept = repo.createTask(h.id, "Kept", "", null); val gone = repo.createTask(h.id, "Gone", "", null)
        val step = repo.addSubtask(kept.id, "A step taken out"); repo.addSubtask(kept.id, "A step that stays")
        val under = repo.addSubtask(gone.id, "Went before its task"); repo.deleteSubtask(step.id); repo.deleteSubtask(under.id); repo.deleteTask(gone.id)
        val t = 1_780_000_000_000L
        val whole = repo.logPastSession(kept.id, t, t + 3_600_000, "Sums"); val part = repo.logPastSession(kept.id, t + 86_400_000, t + 90_000_000, "Sums")
        val stretch = repo.dao.segments(part.id).first(); repo.deleteSegment(stretch.id); repo.deleteSession(whole.id)
        val card = repo.createCard(null, "2 + 2", "4", taskId = kept.id, reverse = true); repo.deleteCard(card.first().id)
        val note = Note(projectId = p.id, habitId = h.id, taskId = kept.id, title = "Formulas"); repo.saveNote(note); repo.deleteNote(note.id)

        val bin = repo.trash()
        assertEquals(setOf(TrashKind.SUBTASK to step.id, TrashKind.TASK to gone.id, TrashKind.SEGMENT to stretch.id, TrashKind.SESSION to whole.id, TrashKind.CARD to card.first().id, TrashKind.NOTE to note.id),
            bin.map { it.kind to it.id }.toSet())
        assertEquals("nothing twice", bin.size, bin.map { it.id }.toSet().size)
        assertEquals("You", bin.first { it.kind == TrashKind.NOTE }.deletedBy)
        bin.forEach { repo.restoreItem(it.kind, it.id) }
        assertEquals("only the step that was taken out before its task is still there", listOf(under.id), repo.trash().map { it.id })
        assertEquals("the reverse side came back with its front", card.map { it.id }.toSet(), repo.dao.cards(card.first().deckId!!).map { it.id }.toSet())
        assertEquals("a session has its timeline again", 1, repo.dao.segments(whole.id).size); assertEquals(3_600_000L, repo.dao.session(whole.id)!!.focusMs)
        assertEquals(1, repo.dao.segments(part.id).size); assertEquals(3_600_000L, repo.dao.session(part.id)!!.focusMs)
    }

    /** Up to 1.30 a habit came back without its tasks and a deck without its cards: the search for them left deleted rows out. */
    @Test fun whatWentTogetherComesBackTogether() = runBlocking<Unit> {
        val p = repo.createProject("Board exams", "", 0xFF3F51B5, "Phase 1")
        val h = repo.createHabit(p.selectedPhaseId!!, "Mathematics", 0xFF33B679, "math")
        val before = repo.createTask(h.id, "Taken out before", "", null); repo.deleteTask(before.id)
        repo.dao.upsertTask(repo.dao.task(before.id)!!.let { it.copy(deletedAt = it.deletedAt!! - 60_000) })
        val a = repo.createTask(h.id, "One", "", null); val b = repo.createTask(h.id, "Two", "", null)
        repo.deleteHabit(h.id)
        assertEquals("the habit stands for its tasks", listOf(TrashKind.HABIT, TrashKind.TASK), repo.trash().map { it.kind })
        repo.restoreItem(TrashKind.HABIT, h.id)
        assertEquals(setOf(a.id, b.id), repo.dao.tasksOfHabit(h.id).map { it.id }.toSet())

        val d = repo.createDeck(p.id, "Sums"); val cards = repo.createCard(d.id, "2 + 2", "4", reverse = true) + repo.createCard(d.id, "3 + 3", "6")
        repo.deleteDeck(d.id)
        assertEquals("the deck stands for its cards", listOf(TrashKind.DECK), repo.trash().map { it.kind }.filter { it != TrashKind.TASK })
        repo.restoreItem(TrashKind.DECK, d.id)
        assertEquals(cards.map { it.id }.toSet(), repo.dao.cards(d.id).map { it.id }.toSet())

        // A task is of no use in a habit, a phase and a project that are gone: they come back with it, without their other tasks.
        repo.createPhase(p.id, "Phase 2", "", null, false); repo.deleteTask(a.id); repo.dao.upsertTask(repo.dao.task(a.id)!!.let { it.copy(deletedAt = it.deletedAt!! - 60_000) })
        repo.deleteHabit(h.id); repo.deletePhase(h.phaseId); repo.deleteProject(p.id)
        repo.restoreItem(TrashKind.TASK, a.id)
        assertEquals(listOf(null, null, null), listOf(repo.dao.project(p.id)!!.deletedAt, repo.dao.phase(h.phaseId)!!.deletedAt, repo.dao.habit(h.id)!!.deletedAt))
        assertEquals(listOf(a.id), repo.dao.tasksOfHabit(h.id).map { it.id })

        // A reverse side deleted on its own can be found, and put back, on its own.
        val reverse = cards.first { it.reverseOf != null }; repo.deleteCard(reverse.id)
        assertEquals(listOf(reverse.id), repo.trash().filter { it.kind == TrashKind.CARD }.map { it.id })
        repo.restoreItem(TrashKind.CARD, reverse.id); assertEquals(cards.size, repo.dao.cards(d.id).size)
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
