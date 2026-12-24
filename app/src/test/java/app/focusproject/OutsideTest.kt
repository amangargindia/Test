package app.focusproject

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToString
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.focusproject.ai.AssistantPrefs
import app.focusproject.data.LifeKind
import app.focusproject.data.SessionMode
import app.focusproject.life.LifeLogic
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.openPage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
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

/** Taps on widgets, notifications and the round ball while the app is open: what they name is in front afterwards, it is about today, and it does what the button says. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class OutsideTest {
    /** With this dispatcher, what waited for the database goes on in the main thread, as it does on a phone. */
    @OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class) @get:Rule val rule = createEmptyComposeRule(StandardTestDispatcher())
    private val app get() = ApplicationProvider.getApplicationContext<FocusApp>()
    private val zone = TimeZone.getDefault()

    /** See NextDayTest: every test has an application of its own. */
    private fun forgetApp() { ViewModelProvider.AndroidViewModelFactory::class.java.getDeclaredField("_instance").run { isAccessible = true; set(null, null) } }
    @Before fun alone() { forgetApp(); app.prefs.onboardingDone = true; AssistantPrefs(app).keyPromptDismissedAt = 1L }
    @After fun back() { TimeZone.setDefault(zone); forgetApp() }

    private fun until(what: String, done: () -> Boolean) = try { rule.waitUntil(20_000) { done() } } catch (e: Throwable) { throw AssertionError("Not seen: $what (${e.message?.take(200)}). Screen:\n" + runCatching { rule.onAllNodes(isRoot()).printToString(maxDepth = 40) }.getOrElse { "$it" }.take(6_000)) }
    private fun seen(text: String) = until(text) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun open(route: String) = ActivityScenario.launch<MainActivity>(ask(route)).also { rule.waitForIdle() }
    private fun ask(route: String) = Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, route)
    /** The app is open already, as it is for most taps. */
    private fun ActivityScenario<MainActivity>.tap(i: Intent) { onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, i) }; rule.waitForIdle() }
    private fun <T> ActivityScenario<MainActivity>.has(what: (MainActivity) -> T): T { var r: Result<T>? = null; onActivity { a -> r = runCatching { what(a) } }; return r!!.getOrThrow() }
    private fun ActivityScenario<MainActivity>.life() = has { ViewModelProvider(it)[AppViewModel::class.java].life.value != null }

    private fun entries() = runBlocking { app.db.life().ofKind(LifeKind.JOURNAL) }.filter { it.deletedAt == null }.associate { LocalDate.ofEpochDay(it.day!!) to it.body }
    private fun write(text: String) { until("somewhere to write") { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }; rule.onAllNodes(hasSetTextAction()).onLast().performTextInput(text); rule.waitForIdle() }

    @Test fun writingInTheJournalIsAboutToday() {
        // Two time zones whose dates are never the same stand in for the night.
        TimeZone.setDefault(TimeZone.getTimeZone("Etc/GMT+12")); val evening = LocalDate.now()
        open("life/entry/today").use { s ->
            write("Early to bed."); until("the evening is saved") { entries() == mapOf(evening to "Early to bed.") }
            // That page stays in front over night. In the morning the same button is tapped.
            s.moveToState(Lifecycle.State.CREATED); TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati")); val morning = LocalDate.now(); s.moveToState(Lifecycle.State.RESUMED)
            s.tap(ask("life/entry/today")); write("Slept well."); until("the morning has a page of its own: ${entries()}") { entries() == mapOf(evening to "Early to bed.", morning to "Slept well.") }

            // Another day is looked at on the page itself, and then the button is tapped again.
            val other = morning.minusDays(if (morning.dayOfWeek == LifeLogic.firstDay) -1 else 1)
            rule.onAllNodes(hasContentDescription(other.format(DateTimeFormatter.ofPattern("d MMMM")), substring = true)).onFirst().performSemanticsAction(SemanticsActions.OnClick); rule.waitForIdle()
            s.tap(ask("life/entry/today")); write(" Then a walk."); until("both on the same day: ${entries()}") { entries()[morning].orEmpty().let { "Slept well." in it && "Then a walk." in it } }
            // The ball lies over the app itself: tapped in the middle of writing, before that has been saved.
            write(" Quick."); s.tap(ask("life/entry/today")); write(" After."); until("nothing is lost in between: ${entries()}") { entries()[morning].orEmpty().let { t -> listOf("Slept well.", "Then a walk.", "Quick.", "After.").all { it in t } } }
            assertEquals(setOf(evening, morning), entries().filterValues { it.isNotBlank() }.keys)
        }
    }

    @Test fun whatIsAskedForComesInFrontOfLife() {
        val task = runBlocking { val p = app.repo.createProject("Board exams", "", 0xFF3F51B5, "Phase 1"); val h = app.repo.createHabit(p.selectedPhaseId!!, "Physics", 0xFF33B679, "math"); app.repo.createTask(h.id, "Optics", "", 60) }
        val timer = Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_TIMER, true)
        open("home").use { s ->
            seen("Board exams")
            // The page is there already, under Life.
            s.tap(ask("life")); until("Life is open") { s.life() }; s.tap(ask("home")); until("Life makes room for the page") { !s.life() }
            s.tap(ask("task/${task.id}?tab=notes")); seen("This notebook is empty"); s.tap(ask("life")); until("Life again") { s.life() }; s.tap(ask("task/${task.id}?tab=notes")); until("Life makes room for the task") { !s.life() }; seen("This notebook is empty")
            // A link in Life to the page that lies under it. Back from the next page is only Back.
            s.tap(ask("life")); until("Life again") { s.life() }; s.has { ViewModelProvider(it)[AppViewModel::class.java].openInApp("task/${task.id}?tab=notes") }; rule.waitForIdle(); until("Life makes room for a link") { !s.life() }
            s.tap(ask("habit/${task.habitId}")); s.has { it.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle(); seen("This notebook is empty"); assertFalse("Life does not open out of nowhere", s.life())

            // The notification of the running timer, with the timer's page under Life.
            runBlocking { app.timer.start(task.id, SessionMode.STOPWATCH, "Ten questions", null, null) }
            s.tap(timer); seen("Ten questions"); s.tap(ask("life")); until("Life over the timer") { s.life() }; s.tap(Intent(timer)); until("Life makes room for the timer") { !s.life() }; seen("Ten questions")
            s.tap(ask("life")); until("Life over the timer") { s.life() }; s.tap(Intent(timer).putExtra(MainActivity.EXTRA_END, true)); until("the question whether to end it") { !s.life() && rule.onAllNodesWithText("End session", substring = true).fetchSemanticsNodes().isNotEmpty() }

            // It has ended since, and an old widget still offers to end it: the next session is not asked about that.
            runBlocking { app.repo.endSession(breakReason = null as String?) }; rule.waitForIdle()
            s.tap(Intent(timer).putExtra(MainActivity.EXTRA_END, true)); until("an old wish is forgotten") { s.has { it.timerRequest.value } == null }
        }
    }

    @Test fun whatIsHalfWrittenStays() {
        fun fields(what: String) = rule.onAllNodes(hasSetTextAction() and hasText(what)).fetchSemanticsNodes().size
        fun ActivityScenario<MainActivity>.back() { has { it.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
        fun there(why: String) = until("the payment that was begun, $why") { fields("Taxi home") == 1 }
        open("life/money?add=1").use { s ->
            seen("New transaction"); until("its fields") { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }; rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Taxi home"); there("as written")
            fun tap(route: String) { s.tap(ask(route)); repeat(40) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle() } }
            tap("life/money?add=1"); there("asked for once more")
            // Something else is asked for, and looked at; the payment is underneath.
            tap("life/journal?tab=Quotes&add=1"); seen("New quote"); assertEquals(0, fields("Taxi home")); s.back(); until("the quote is put away") { rule.onAllNodesWithText("New quote").fetchSemanticsNodes().isEmpty() }; s.back(); there("after a quote")
            tap("life/entry/today"); until("the journal") { fields("Taxi home") == 0 }; s.back(); there("after the journal")
            // Life is put away with it, and comes back in different ways.
            for (again in listOf("life", "life/money", "life/money?add=1")) { tap("stats"); until("the statistics") { !s.life() && fields("Taxi home") == 0 }; tap(again); there("by $again") }
            tap("stats"); until("the statistics") { !s.life() }; tap("life/calendar?tab=Week"); until("the week") { s.life() && rule.onAllNodesWithText("Week").fetchSemanticsNodes().isNotEmpty() }; assertEquals(0, fields("Taxi home")); s.back(); there("after the calendar")
        }
    }

    @Test fun aButtonDoesItsThingEachTime() {
        lateinit var nav: NavHostController
        ActivityScenario.launch(ComponentActivity::class.java).use { s ->
            s.onActivity { a -> a.setContent { nav = rememberNavController(); NavHost(nav, "home") {
                fun page(route: String, vararg parts: String) = composable(route, parts.map { navArgument(it) { defaultValue = "" } }) { }
                page("home"); page("note/{id}?voice={voice}", "voice"); page("card/{deck}/{id}"); page("study/{deck}"); page("start/{task}"); page("life/entry/{day}?tab={tab}&voice={voice}", "tab", "voice"); page("life/day/{day}"); page("life/report?day={day}&kind={kind}", "day", "kind")
            } } }; rule.waitForIdle()
            fun go(route: String): Boolean { var r = false; rule.runOnIdle { r = nav.openPage(route) }; rule.waitForIdle(); return r }
            fun top() = nav.currentBackStackEntry!!.id
            fun depth(): Int { var n = 0; rule.runOnIdle { @Suppress("RestrictedApi") run { n = nav.currentBackStack.value.count { it.destination.route != null } } }; return n }
            fun home() = rule.runOnIdle { nav.popBackStack("home", false) }.also { rule.waitForIdle() }
            /** Whether [again], asked for while [first] is in front, is a page made afresh, and whether the first one stays under it. */
            fun after(first: String, again: String): Pair<String, Int> { home(); assertTrue(go(first)); val t = top(); val d = depth(); assertTrue(go(again)); return (if (top() == t) "same" else "fresh") to depth() - d }

            // A place to come back to stays as it is.
            assertEquals("same" to 0, after("start/t", "start/t")); assertEquals("same" to 0, after("note/n", "note/n")); assertEquals("fresh" to 1, after("note/n", "note/m")); assertEquals("same" to 0, after("home", "home"))
            // A blank note and a recording are begun each time.
            assertEquals("fresh" to 0, after("note/new", "note/new")); assertEquals("fresh" to 0, after("note/new?voice=1", "note/new?voice=1")); assertEquals("a card is saved by hand, so it is still being written", "same" to 0, after("card/-/new", "card/-/new")); assertEquals("the note being read is still under it", "fresh" to 1, after("note/n", "note/new"))
            assertEquals("fresh" to 0, after("life/entry/today?voice=1", "life/entry/today?voice=1"))
            // Pages that may show another day by now, or cards that were due before, make room for what is asked.
            for ((a, b) in listOf("life/entry/today" to "life/entry/today", "life/entry/20000" to "life/entry/today?voice=1", "life/day/today" to "life/entry/today", "life/entry/today" to "life/day/today", "life/report" to "life/report", "life/report?day=20000&kind=WEEK" to "life/report", "study/all" to "study/all", "study/d" to "study/all")) assertEquals("$a, then $b", "fresh" to 0, after(a, b))
            home(); val t = top(); assertFalse("an address that leads nowhere", go("gone/x")); assertEquals(t, top()); assertNotEquals(0, depth())
        }
    }
}
