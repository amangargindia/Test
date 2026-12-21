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
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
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

    private fun waitText(text: String, timeout: Long = 40_000) = rule.waitUntil(timeout) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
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
    private fun gone(text: String) = rule.waitUntil(40_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty() }
    private fun back() { rule.onAllNodesWithContentDescription("Back").onFirst().performClick(); rule.waitForIdle() }

    @Test fun everyLifeScreenOpensAndSaves() {
        // Another test in the same run may already have finished onboarding; then go straight to the tabs.
        val onboarding = runCatching { rule.waitUntil(8_000) { rule.onAllNodesWithText("Skip for now", substring = true).fetchSemanticsNodes().isNotEmpty() } }.isSuccess
        if (onboarding) {
            click("Skip for now (not recommended)")
            type("Project name", "Board exams"); click("Create project")
            rule.waitUntil(40_000) { runBlocking { app.repo.dao.activeProject() != null } }
            click("Finish"); waitText("Board exams")
        }

        click("Life"); waitText("Open today's page")

        // Money: opens with the default wallet and categories, then a transaction through the form.
        click("Money"); waitText("Total balance")
        rule.onNodeWithContentDescription("Add").performClick(); rule.waitForIdle()
        waitText("New transaction")
        type("Amount", "450"); type("Note", "Dinner out")
        click("Save")
        gone("New transaction"); waitText("Dinner out")
        for (tab in listOf("Wallets", "Budgets", "Bills", "Debts", "Categories", "Reports")) { click(tab); rule.waitForIdle() }
        waitText("Spending by category")
        back()

        // Journal: an entry, then every tab.
        click("Journal"); waitText("Entries")
        rule.onNodeWithContentDescription("Add").performClick(); rule.waitForIdle()
        waitText("New journal entry")
        type("What happened", "Lunch with @Asha #family")
        click("Save")
        gone("New journal entry"); waitText("Lunch with")
        for (tab in listOf("People", "Books", "Quotes", "Lists", "Collections")) { click(tab); rule.waitForIdle() }
        back()

        // Habits.
        click("Habits"); waitText("Trackers")
        for (tab in listOf("War mode", "Goals")) { click(tab); rule.waitForIdle() }
        back()

        // Calendar: day, week, month.
        click("Calendar"); waitText("Day page")
        for (m in listOf("Week", "Month", "Day")) { click(m); rule.waitForIdle() }
        click("Day page"); waitText("Add the day's facts")
        back(); back()

        // Vault gate.
        click("Vault"); waitText("Choose a passphrase")
        back()

        // Today's page.
        click("Open today's page"); waitText("Journal"); waitText("Dinner out")
        assertTrue(true)
    }
}
