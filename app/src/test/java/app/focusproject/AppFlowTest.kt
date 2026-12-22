package app.focusproject

import app.focusproject.data.Repository
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import app.focusproject.data.SegmentType
import app.focusproject.data.SessionState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Drives the real app end to end on the JVM: onboarding, plan, a full timer session with a break,
 * the review, every tab and every statistics period, notes, settings, and the project ending.
 * Catches crashes in every screen and checks the data written along the way.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class AppFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<FocusApp>()

    private fun waitText(text: String, timeout: Long = 10_000) {
        try {
            rule.waitUntil(timeout) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        } catch (t: Throwable) {
            val tree = runCatching { rule.onRoot(useUnmergedTree = false).printToString(maxDepth = 60) }.getOrElse { "tree unavailable: $it" }
            throw AssertionError("Text not found: '$text'. Screen:\n$tree", t)
        }
    }

    private fun click(text: String) {
        System.err.println("STEP click $text"); waitText(text)
        rule.onAllNodesWithText(text, substring = false).onFirst().performScrollToSafe().performClick()
        rule.waitForIdle()
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.performScrollToSafe() =
        also { runCatching { performScrollTo() } }

    private fun type(label: String, value: String) {
        waitText(label)
        rule.onNode(hasSetTextAction() and hasText(label, substring = true)).performTextReplacement(value)
        rule.waitForIdle()
    }

    private fun waitDb(timeout: Long = 10_000, cond: suspend () -> Boolean) =
        rule.waitUntil(timeout) { runBlocking { cond() } }

    /** Lets the menu close and the app write, then checks [cond]. */
    private fun settle(cond: suspend () -> Boolean) {
        repeat(50) {
            if (runBlocking { cond() }) return
            rule.mainClock.advanceTimeBy(200); rule.waitForIdle(); Thread.sleep(50)
        }
        assertTrue("condition not met", runBlocking { cond() })
    }

    @Test fun wholeAppFlow() {
        val dao = app.repo.dao

        // ---------- onboarding ----------
        click("Skip for now (not recommended)")
        type("Project name", "Board exams")
        click("Create project")
        waitDb { dao.activeProject() != null }
        click("Finish")
        waitText("Board exams")

        // ---------- several projects: add one from the Home drop-down, switch back ----------
        rule.onNodeWithContentDescription("Switch project").performClick()
        rule.waitForIdle()
        click("New project")
        type("Name", "Russian course")
        click("Save")
        settle { dao.activeProject()?.name == "Russian course" }
        waitText("2 projects open")
        rule.onNodeWithContentDescription("Switch project").performClick()
        rule.waitForIdle()
        click("Board exams")
        settle { dao.activeProject()?.name == "Board exams" }
        // The other project stays open, not paused or finished.
        assertEquals("INACTIVE", runBlocking { dao.allProjects().first { it.name == "Russian course" }.status })

        // ---------- plan: habit and task ----------
        click("Plan")
        rule.onNodeWithContentDescription("Add habit").performClick()
        type("Name, for example Mathematics", "Mathematics")
        click("Save")
        waitDb { dao.activeProject()!!.selectedPhaseId!!.let { ph -> dao.habits(ph).any { !Repository.isReviewHabit(it.id) } } }
        waitText("Mathematics")
        click("Add task")
        // The task sheet: title first, Save is the send button at the bottom right.
        type("What do you need to do?", "Class 6")
        rule.onNodeWithContentDescription("Save").performClick()
        rule.waitForIdle()
        waitText("Class 6")
        // "Class 6" can still be the sheet's own title field: wait for the task itself.
        waitDb { dao.activeProject()!!.selectedPhaseId!!.let { ph -> dao.habits(ph).filter { !Repository.isReviewHabit(it.id) }.any { dao.tasksOfHabit(it.id).isNotEmpty() } } }
        val phaseId = runBlocking { dao.activeProject()!!.selectedPhaseId!! }
        val habit = runBlocking { dao.habits(phaseId).single { !Repository.isReviewHabit(it.id) } }
        val task = runBlocking { dao.tasksOfHabit(habit.id).single() }
        assertEquals(phaseId, task.phaseId)

        // ---------- start a session from the Focus tab ----------
        // Regression: the Home tab must leave the Plan screen, also after a round trip through
        // another tab (it used to restore the tab just left, so the tap seemed to do nothing).
        click("Focus")
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("Add habit").fetchSemanticsNodes().isEmpty() }
        click("Plan"); waitText("Add task")
        click("Stats"); waitText("Statistics")
        // The Stats screen has its own "Focus" label, so press the tab itself.
        rule.onAllNodes(hasText("Focus") and hasClickAction()).onFirst().performClick(); rule.waitForIdle()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Statistics").fetchSemanticsNodes().isEmpty() && rule.onAllNodesWithContentDescription("Add habit").fetchSemanticsNodes().isEmpty() }
        // Life's card comes before the tasks on Home, so on this small screen the task is further down.
        rule.waitUntil(10_000) {
            val lists = rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())
            lists.fetchSemanticsNodes().indices.forEach { i -> runCatching { lists[i].performScrollToNode(hasText("Class 6")) } }
            rule.onAllNodesWithText("Class 6").fetchSemanticsNodes().isNotEmpty()
        }
        click("Class 6")
        waitText("New session")
        click("Stopwatch")
        type("Goal for this session", "Solve exercise 4")
        click("Start")
        waitDb { dao.runningSession() != null }
        waitText("Take a break")
        click("Take a break")
        waitDb { dao.runningSession()?.state == SessionState.BREAK }
        click("Resume focus")
        click("Phone")
        click("Resume")
        waitDb { dao.runningSession()?.state == SessionState.FOCUS }
        click("End session")
        rule.onAllNodesWithText("End session").fetchSemanticsNodes() // dialog open
        rule.onAllNodesWithText("End session")[1].performClick()
        waitDb { dao.runningSession() == null }

        // ---------- review appears automatically ----------
        waitText("How did it go?")
        click("Partly")
        listOf(4, 3, 5).forEachIndexed { i, n -> rule.onAllNodesWithText("$n")[i].performScrollToSafe().performClick(); rule.waitForIdle() }
        click("Save")
        val session = runBlocking { dao.allSessions().single() }
        waitDb { dao.review(session.id) != null }
        val segs = runBlocking { dao.segments(session.id) }
        assertEquals(listOf(SegmentType.FOCUS, SegmentType.BREAK, SegmentType.FOCUS), segs.map { it.type })
        assertEquals("PHONE", segs[1].reasonCategory)
        assertEquals("Solve exercise 4", session.goal)

        // ---------- stats: every period ----------
        click("Stats")
        waitText("Statistics")
        listOf("Day", "Week", "Month", "Year", "Phase", "Project").forEach { click(it) }

        // ---------- logs and detail ----------
        click("Logs")
        click("Mathematics · Class 6")
        waitText("Timeline")
        rule.onNodeWithContentDescription("Back").performClick()
        waitText("Mathematics · Class 6")
        rule.onNodeWithContentDescription("Back").performClick()
        waitText("Statistics")

        // ---------- notes, with autosave ----------
        click("Notes")
        rule.onNodeWithContentDescription("New note").performClick()
        type("Title", "Formulas")
        rule.waitUntil(5_000) { runBlocking { dao.allNotes().isNotEmpty() } }
        // Write with AI (in the More menu): without a key the dialog points to the AI writer settings.
        rule.onNodeWithContentDescription("More").performClick()
        click("Write with AI")
        waitText("Add an API key in AI writer settings first")
        click("AI writer settings")
        waitText("AI writer")
        rule.onNodeWithContentDescription("Back").performClick()
        waitText("Formulas")
        rule.onNodeWithContentDescription("Back").performClick()
        waitText("Formulas")

        // ---------- flashcards ----------
        click("Cards")
        rule.onNodeWithContentDescription("New card").performClick()
        click("Class 6")
        type("Question", "Area of a circle")
        type("Answer", "pi r squared")
        click("Save")
        waitDb { dao.allCards().size == 1 && dao.allCards().single().taskId != null }
        click("Study")
        click("Show answer")
        click("Good")
        waitDb { dao.allCards().single().reps == 1 }
        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitForIdle()
        runCatching { rule.onNodeWithContentDescription("Back").performClick() }
        rule.waitForIdle()

        // ---------- settings ----------
        click("Focus")
        rule.onNodeWithContentDescription("Settings").performClick()
        waitText("Data and backups")
        click("Back up now")
        waitDb(15_000) { app.backup.listInternal().any { it.kind == "manual" } }
        rule.onNodeWithContentDescription("Back").performClick()

        // ---------- complete the project: the ending plays ----------
        rule.waitForIdle()
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("Projects").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Projects").performClick()
        rule.waitForIdle()
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("Options").fetchSemanticsNodes().size == 2 }
        // Two projects are open: use the options button on the Board exams row.
        val row = rule.onAllNodesWithText("Board exams").fetchSemanticsNodes().last().boundsInRoot
        val options = rule.onAllNodesWithContentDescription("Options")
        val i = options.fetchSemanticsNodes().indexOfFirst { kotlin.math.abs(it.boundsInRoot.center.y - row.center.y) < 60f }
        options[i.coerceAtLeast(0)].performClick()
        click("Complete project")
        rule.onAllNodesWithText("Complete")[0].let { } // dialog
        rule.onNode(hasText("Complete") and androidx.compose.ui.test.hasClickAction()).performClick()
        waitDb { dao.allProjects().single { it.name == "Board exams" }.status == "COMPLETED" }
        waitText("Board exams")
        // Tap through all scenes to the final frame.
        repeat(8) { runCatching { rule.onRoot().performClick() }; rule.mainClock.advanceTimeBy(3_000) }
        waitText("The End", 20_000)
        assertNotNull(runBlocking { dao.allProjects().single { it.name == "Board exams" }.completedAt })
    }
}
