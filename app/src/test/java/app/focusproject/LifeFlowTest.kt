package app.focusproject

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import app.focusproject.data.LifeKind
import app.focusproject.ui.AppViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Opens every Life screen in the real app, adds things through the forms, and checks nothing crashes and the data lands. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class LifeFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    /** The app instance the screen itself uses. */
    private val app get() = rule.activity.application as FocusApp

    /** The data lives on disk for the whole run: put it back to a fresh install so AppFlowTest can onboard. */
    @org.junit.After fun resetInstall() {
        val a = rule.activity.application as FocusApp
        a.prefs.onboardingDone = false
        kotlin.concurrent.thread { runCatching { a.db.clearAllTables() } }.join()
    }

    private fun waitText(text: String, timeout: Long = 15_000) = rule.waitUntil(timeout) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    /** Lazy lists only compose what is on screen, so scroll the first scrollable list until the text exists. */
    private fun reveal(text: String) {
        if (rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()) return
        rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().forEachIndexed { i, _ ->
            runCatching { rule.onAllNodes(hasScrollAction())[i].performScrollToNode(hasText(text, substring = true)) }
            if (rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()) return
        }
    }
    private fun click(text: String) { reveal(text); waitText(text); rule.onAllNodesWithText(text, substring = false).onFirst().also { runCatching { it.performScrollTo() } }.performClick(); rule.waitForIdle() }
    private fun type(label: String, value: String) { waitText(label); rule.onAllNodes(hasSetTextAction() and hasText(label, substring = true)).onFirst().performTextReplacement(value); rule.waitForIdle() }
    private fun gone(text: String) = rule.waitUntil(15_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty() }
    private fun tap(description: String) { rule.waitUntil(15_000) { rule.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty() }; rule.onAllNodesWithContentDescription(description).onFirst().performClick(); rule.waitForIdle() }
    private fun described(d: String) = rule.onAllNodesWithContentDescription(d).fetchSemanticsNodes().isNotEmpty()
    private fun until(what: String, ok: suspend () -> Boolean) = runCatching { rule.waitUntil(15_000) { rule.waitForIdle(); runBlocking { ok() } } }.onFailure { throw AssertionError(what) }

    @Test fun aDayInLife() {
        app.prefs.animationScale = 0f; ViewModelProvider(rule.activity)[AppViewModel::class.java].assistant.assistant.prefs.keyPromptDismissedAt = 1
        // Another test in the same run may already have finished onboarding; then go straight to the tabs.
        val onboarding = runCatching { rule.waitUntil(8_000) { rule.onAllNodesWithText("Skip for now", substring = true).fetchSemanticsNodes().isNotEmpty() } }.isSuccess
        if (onboarding) {
            click("Skip for now (not recommended)")
            type("Project name", "Board exams"); click("Create project")
            until("no project") { app.repo.dao.activeProject() != null }
            click("Finish"); waitText("Board exams")
        }
        val life = app.db.life()

        // Life opens over Stats, and closing it gives Stats back.
        click("Stats"); waitText("Statistics")
        click("Life"); waitText("Open today's page")
        tap("Close Life"); waitText("Statistics")
        assertTrue("Life is closed", rule.onAllNodesWithText("Open today's page").fetchSemanticsNodes().isEmpty())
        click("Life"); waitText("Open today's page")

        // A page of the journal: a heading becomes a tab, and a new name becomes a person.
        click("Write"); rule.waitUntil(20_000) { described("Journal text") || described("Write") }; if (!described("Journal text")) tap("Write")
        rule.onAllNodesWithContentDescription("Journal text").onFirst().performTextReplacement("Lunch with @Asha today.\n\n# Job\nThe review went well.")
        click("Done"); waitText("Job")
        until("the entry was not saved") { life.ofKind(LifeKind.JOURNAL).any { "review went well" in it.body } }
        until("Asha was not added") { life.ofKind(LifeKind.PERSON).any { it.title == "Asha" } }
        rule.onAllNodesWithText("Job").onFirst().performClick(); waitText("The review went well.")
        tap("Back"); waitText("Expense")

        // Money: typed on the keypad, marked avoidable, with the same person in the note.
        click("Expense"); waitText("New transaction")
        for (k in "450") click("$k")
        rule.onAllNodes(hasSetTextAction() and hasText("Note", substring = true)).onFirst().performTextReplacement("Dinner with @Asha"); rule.waitForIdle()
        click("Avoidable"); click("Save"); gone("New transaction")
        until("the payment was not saved") { life.liveTx().any { it.amount == 450.0 && it.avoidable && "Dinner" in it.note } }

        // The person's page has both.
        app.let { a -> val id = runBlocking { life.ofKind(LifeKind.PERSON).first { it.title == "Asha" }.id }; rule.runOnUiThread { ViewModelProvider(rule.activity)[AppViewModel::class.java].openLife("life/person/$id") }; a }
        reveal("Dinner with"); waitText("Dinner with"); waitText("Lunch with")

        // Deleting asks first, and what is deleted is in the recycle bin.
        tap("Edit Asha"); tap("Delete"); waitText("recycle bin"); assertTrue("not before the answer", runBlocking { life.ofKind(LifeKind.PERSON).any { it.title == "Asha" } })
        rule.onAllNodesWithText("Delete").onFirst().performClick(); rule.waitForIdle()
        until("Asha was not deleted") { life.ofKind(LifeKind.PERSON).none { it.title == "Asha" } }
        assertTrue(runBlocking { app.repo.trash().any { it.title == "Asha" } })
    }
}
