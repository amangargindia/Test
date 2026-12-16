package app.focusproject

import app.focusproject.data.Card
import app.focusproject.data.DependencyCriteria
import app.focusproject.data.TaskDependency
import app.focusproject.data.TaskItem
import app.focusproject.data.TaskStatus
import app.focusproject.data.TaskTime
import app.focusproject.data.Unlocks
import app.focusproject.study.Srs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyLogicTest {
    private fun task(id: String, status: String = TaskStatus.TODO) = TaskItem(id = id, habitId = "h", phaseId = "ph", projectId = "p", title = id, status = status)

    @Test fun lockedUntilDependencyMeetsCriteria() {
        val deps = listOf(
            TaskDependency(taskId = "c2", dependsOnTaskId = "c1"),
            TaskDependency(taskId = "c3", dependsOnTaskId = "c2", criteria = DependencyCriteria.TIME_SPENT, minutes = 30),
        )
        var tasks = listOf(task("c1"), task("c2"), task("c3"))
        assertEquals(setOf("c2", "c3"), Unlocks.locks(tasks, deps, emptyMap()).keys)

        tasks = listOf(task("c1", TaskStatus.DONE), task("c2"), task("c3"))
        assertEquals(setOf("c3"), Unlocks.locks(tasks, deps, emptyMap()).keys)

        val times = mapOf("c2" to TaskTime("c2", 30 * 60_000L, 1))
        assertTrue(Unlocks.locks(tasks, deps, times).isEmpty())
    }

    @Test fun deletedDependencyUnlocksAndCyclesAreRefused() {
        val deps = listOf(TaskDependency(taskId = "b", dependsOnTaskId = "a"), TaskDependency(taskId = "c", dependsOnTaskId = "b"))
        val tasks = listOf(task("a").copy(deletedAt = 1), task("b"), task("c"))
        assertEquals(setOf("c"), Unlocks.locks(tasks, deps, emptyMap()).keys)
        assertTrue(Unlocks.wouldCycle("a", "c", deps))
        assertTrue(Unlocks.wouldCycle("a", "a", deps))
        assertFalse(Unlocks.wouldCycle("c", "a", deps))
    }

    @Test fun spacedRepetitionGrowsIntervals() {
        val now = 1_000_000_000L
        var c = Card(deckId = "d", front = "2+2", back = "4", due = now)
        c = Srs.answer(c, Srs.GOOD, now)          // learning step, 10 min
        assertEquals(now + 10 * 60_000L, c.due)
        c = Srs.answer(c, Srs.GOOD, now)          // graduates to 1 day
        assertEquals(1.0, c.intervalDays, 0.0)
        c = Srs.answer(c, Srs.GOOD, now)          // 2.5 days
        assertEquals(2.5, c.intervalDays, 0.01)
        val lapsed = Srs.answer(c, Srs.AGAIN, now)
        assertEquals(1, lapsed.lapses)
        assertEquals(0.0, lapsed.intervalDays, 0.0)
        assertTrue(lapsed.ease < c.ease)
        assertTrue(Srs.answer(c, Srs.EASY, now).intervalDays > Srs.answer(c, Srs.GOOD, now).intervalDays)
    }
}
