package app.focusproject

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.hasSetTextAction
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.focusproject.ai.AssistantPrefs
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.TimeZone

/** Focus stays in memory overnight. In the morning everything on the screen is about the new day, and so is what a tap writes. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class NextDayTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<FocusApp>()
    private val zone = TimeZone.getDefault()

    /** Where view models are made, the first application is kept for as long as the process lives. A phone has only one; every test has its own. */
    private fun forgetApp() { ViewModelProvider.AndroidViewModelFactory::class.java.getDeclaredField("_instance").run { isAccessible = true; set(null, null) } }
    @Before fun alone() = forgetApp()
    @After fun back() { TimeZone.setDefault(zone); forgetApp() }

    private fun until(what: String, done: () -> Boolean) = try { rule.waitUntil(20_000) { done() } } catch (e: Throwable) { throw AssertionError("Not seen: $what. Screen:\n" + runCatching { rule.onAllNodes(androidx.compose.ui.test.isRoot()).printToString(maxDepth = 40) }.getOrElse { "$it" }.take(6_000), e) }
    private fun seen(text: String) = until(text) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun title(d: LocalDate) = d.format(DateTimeFormatter.ofPattern("EEEE, d MMMM"))
    private fun logs() = runBlocking { app.db.life().ofKind(LifeKind.TRACK) }.sortedBy { it.day }

    @Test fun theMorningAfterIsANewDay() {
        // Two time zones whose dates are never the same stand in for the night.
        TimeZone.setDefault(TimeZone.getTimeZone("Etc/GMT+12")); val evening = LocalDate.now()
        app.prefs.onboardingDone = true; AssistantPrefs(app).keyPromptDismissedAt = 1L
        runBlocking { app.life.put(LifeItem(kind = LifeKind.TRACKER, title = "Vitamins", tag = "COUNT", amount = 1.0)) }
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, "life")).use { s ->
            fun to(what: SemanticsMatcher) = until(what.description) { runCatching { rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(what) }.isSuccess }
            fun tap() { to(hasText("Vitamins")); rule.onAllNodesWithText("Vitamins").onFirst().performSemanticsAction(SemanticsActions.OnClick); rule.waitForIdle() }
            // Something half written is still there in the morning.
            seen(title(evening)); rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Call the bank"); rule.waitForIdle()
            tap(); until("a log for the evening") { logs().map { it.day to it.amount } == listOf(evening.toEpochDay() to 1.0) }
            // Nothing is on its way any more that would draw the page again by itself.
            repeat(20) { rule.waitForIdle(); Thread.sleep(50) }

            s.moveToState(Lifecycle.State.CREATED); TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati")); val morning = LocalDate.now()
            s.moveToState(Lifecycle.State.RESUMED); rule.waitForIdle()
            seen(title(morning)); assertEquals(0, rule.onAllNodesWithText(title(evening)).fetchSemanticsNodes().size)
            tap(); until("a log for the morning, and the one of the evening as it was") { logs().map { it.day to it.amount } == listOf(evening.toEpochDay() to 1.0, morning.toEpochDay() to 1.0) }
            to(hasSetTextAction()); seen("Call the bank")
        }
    }
}
