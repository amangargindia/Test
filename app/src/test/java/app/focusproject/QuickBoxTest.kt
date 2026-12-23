package app.focusproject

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.focusproject.ai.AssistantPrefs
import app.focusproject.data.LifeKind
import app.focusproject.data.Tx
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The box at the top of the Life home. It reads what is typed away from the screen, so a quick thumb is ahead of it: what is saved is always the whole line. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h840dp-mdpi")
class QuickBoxTest {
    /** With this dispatcher nothing that was read arrives while the clock stands still: the slowest phone there is. */
    @OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class) @get:Rule val rule = createEmptyComposeRule(StandardTestDispatcher())
    private val app get() = ApplicationProvider.getApplicationContext<FocusApp>()

    private fun forgetApp() { ViewModelProvider.AndroidViewModelFactory::class.java.getDeclaredField("_instance").run { isAccessible = true; set(null, null) } }
    @Before fun alone() { forgetApp(); app.prefs.onboardingDone = true; AssistantPrefs(app).keyPromptDismissedAt = 1L; runBlocking { app.life.seedMoney() } }
    @After fun back() = forgetApp()

    private fun until(what: String, done: () -> Boolean) = try { rule.waitUntil(20_000) { done() } } catch (e: Throwable) { throw AssertionError("Not seen: $what. Screen: " + rule.onAllNodesWithText("250", substring = true).fetchSemanticsNodes().joinToString { n -> n.config.filter { it.key.name.contains("Text") }.joinToString { it.key.name + "=" + it.value } }, e) }
    private fun shown(text: String) = until(text) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun box() = rule.onAllNodes(hasSetTextAction()).onFirst()
    private fun payments() = runBlocking { app.db.life().allTx() }.filter { it.deletedAt == null }.map { Triple(it.kind, it.amount, it.note) }

    @Test fun theWholeLineIsSaved() {
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, "life")).use {
            until("the box") { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() && app.life.items.value.any { it.kind == LifeKind.WALLET } }
            box().performTextInput("spent 250 on taxi"); shown("250, taxi")
            // Two more words, and the button before they could be read.
            rule.mainClock.autoAdvance = false; box().performTextInput(" back home"); rule.onNodeWithContentDescription("Add").performSemanticsAction(SemanticsActions.OnClick); rule.mainClock.autoAdvance = true
            until("the payment: ${payments()}") { payments().isNotEmpty() }; assertEquals(listOf(Triple(Tx.EXPENSE, 250.0, "taxi back home")), payments())
            // The box is empty again and ready for the next line.
            until("an empty box") { rule.onAllNodesWithText("250, taxi", substring = true).fetchSemanticsNodes().isEmpty() }
            box().performTextInput("got 900 from Asha"); shown("900, Asha"); rule.onNodeWithContentDescription("Add").performClick()
            until("the income") { payments().size == 2 }; assertEquals(Triple(Tx.INCOME, 900.0, "Asha"), payments().first { it.first == Tx.INCOME })
        }
    }
}
