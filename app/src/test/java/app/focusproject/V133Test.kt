package app.focusproject

import android.content.Intent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.test.core.app.ActivityScenario
import app.focusproject.addons.AddOns
import app.focusproject.addons.RussianAddOn
import app.focusproject.ai.AssistantPrefs
import app.focusproject.data.Note
import app.focusproject.data.ProjectStatus
import app.focusproject.data.SessionMode
import app.focusproject.share.ShareActivity
import app.rusreader.core.Cloud
import app.rusreader.data.Rus
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import androidx.lifecycle.ViewModelProvider
import app.focusproject.ui.AppViewModel
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Focus, Plan, Notes and Cards inside Russian (1.33): an ordinary project, shown only there. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h840dp-mdpi")
class V133Test {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = org.robolectric.RuntimeEnvironment.getApplication() as FocusApp
    private var scenario: ActivityScenario<MainActivity>? = null

    /** One word and one story, invented. */
    private object Fake : Cloud {
        private const val DATA = """{"packed":{"v":5,"k":["id","word","meaning","rank","status","reps","lapses","easeFactor","interval","nextReview"],"rows":[["w1","дом","house",1,"learning",2,0,2.5,1,"2020-01-01"],["w2","старый","old",2,"new",0,0,2.5,0,""]]},"rules":{"gradReps":5}}"""
        private const val READER = """{"stories":[{"id":"s1","title":"Старый дом","createdAt":"2026-12-20T08:00:00.000Z","s":[{"ru":"Вот старый дом.","en":"Here is an old house.","gr":""}],"f":{"старый":["старый"],"дом":["дом"]},"n":[],"g":{},"sum":[]}]}"""
        private fun got(s: String) = Cloud.Got(Json.parseToJsonElement(s).jsonObject, "2026-12-22T00:00:00Z", false, """{"content":$s,"updatedAt":"2026-12-22T00:00:00Z"}""")
        override fun get(doc: String, since: String?) = when (doc) { "data" -> got(DATA); "reader" -> got(READER); else -> got("""{"ev":[]}""") }
        override fun put(doc: String, content: JsonObject, base: String?) = "2026-12-22T00:00:01Z"
        override fun refill() = Cloud.Asked(true, false, 204, "")
        override fun job(after: String?) = JsonObject(emptyMap())
        override fun history() = JsonArray(emptyList())
    }

    /**
     * AndroidX keeps the first app object of a process and gives it to every screen. On a phone there is only one; here each
     * test has its own, and the screen would work with the one of an earlier test.
     */
    private fun forgetApp() = androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory::class.java.getDeclaredField("_instance").apply { isAccessible = true }.set(null, null)

    @Before fun set() {
        forgetApp()
        app.prefs.onboardingDone = true; AssistantPrefs(app).keyPromptDismissedAt = 1
        runBlocking { app.repo.createProject("Life", "", 0xFF00AA00, "One"); app.repo.createProject("Making Focus", "", 0xFF0000AA, "One") }
        Rus.put(Rus(app, { "test-key" }, { Fake }, net = { true }).also { it.start() })
    }
    @After fun end() {
        AddOns.hide(); scenario?.close(); Rus.put(null); forgetApp()
        // The data is on disk for the whole run; other tests start from an empty app.
        app.prefs.onboardingDone = false; AssistantPrefs(app).keyPromptDismissedAt = 0; kotlin.concurrent.thread { runCatching { app.db.clearAllTables() } }.join(); app.getSharedPreferences("addons", 0).edit().clear().commit()
    }

    private fun launch(route: String? = null) { scenario = ActivityScenario.launch(Intent(app, MainActivity::class.java).apply { route?.let { putExtra(MainActivity.EXTRA_ROUTE, it) } }); rule.waitForIdle() }
    private fun there(t: String) = rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(t: String, gone: Boolean = false) {
        val end = System.currentTimeMillis() + 15_000
        while (there(t) == gone) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); rule.mainClock.advanceTimeBy(50); rule.waitForIdle(); Thread.sleep(20); if (System.currentTimeMillis() >= end) shot("stuck-" + t.take(12)); assertTrue(if (gone) "still there: $t" else "not there: $t", System.currentTimeMillis() < end) }
    }
    private fun tap(t: String) { rule.onAllNodesWithText(t, substring = true).onLast().performClick(); rule.waitForIdle() }
    private fun tab(t: String) { rule.onAllNodes(hasText(t) and hasClickAction() and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).onLast().performClick(); rule.waitForIdle() }
    private fun shot(name: String) = scenario!!.onActivity { a ->
        val dir = System.getProperty("focus.shots").orEmpty().ifBlank { return@onActivity }; File(dir).mkdirs(); val v = a.window.decorView
        val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); File(dir, "V133-$name.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun switcher() { rule.onNodeWithContentDescription("Switch project").performClick(); rule.waitForIdle() }

    private fun back() { scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }

    private fun press(label: String) { rule.onAllNodes(androidx.compose.ui.test.hasContentDescription(label)).onLast().performClick(); rule.waitForIdle() }
    private fun active() = runBlocking { app.repo.dao.activeProject()?.name }
    private fun until(what: String, ok: () -> Boolean) { val end = System.currentTimeMillis() + 15_000; while (!ok()) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); rule.mainClock.advanceTimeBy(50); rule.waitForIdle(); Thread.sleep(20); if (System.currentTimeMillis() > end) { shot("stuck"); throw AssertionError(what) } } }
    private fun russian() { switcher(); tap("Russian"); wait("Старый дом") }
    private fun projects() = runBlocking { app.repo.dao.allProjects().filter { it.deletedAt == null } }

    @Test fun focusAndPlanAreOnePage() {
        launch(); wait("Making Focus"); russian(); assertEquals("nothing is made before it is wanted", 2, projects().size); assertEquals("Making Focus", active())
        tab("Focus"); wait("Focus today"); until("its project") { active() == "Russian" }; wait("New phase"); shot("focus-empty")
        val p = runBlocking { app.repo.dao.activeProject()!! }
        runBlocking { val h = app.repo.createHabit(p.selectedPhaseId!!, "Listening", 0xFF1C3FAA, "book"); val t = app.repo.createTask(h.id, "Podcast 1", "", 20); app.repo.createTask(h.id, "Podcast 2", "", null); app.repo.setTasksDone(listOf(app.repo.createTask(h.id, "Podcast 0", "", null).id), true); assertEquals(p.id, t.projectId) }
        wait("Podcast 1"); wait("Completed (1)"); wait("Add task"); shot("focus")
        // Statistics are a small button here, with a way back.
        tap("Stats"); wait("Statistics"); assertFalse(RussianAddOn.open.value); shot("stats"); assertEquals("no tabs of Focus under it", 0, rule.onAllNodesWithText("Plan").fetchSemanticsNodes().size); press("Back"); wait("Podcast 1"); assertTrue(RussianAddOn.open.value)
        for ((label, page) in listOf("Calendar" to "Calendar", "Roadmap" to "Roadmap", "KPIs" to "KPIs")) { press(label); until(page) { !RussianAddOn.open.value }; back(); wait("Podcast 1"); assertTrue(label, RussianAddOn.open.value) }
        // A form lies over it, and Back closes only the form.
        tap("Podcast 2"); wait("Edit task"); shot("form"); back(); wait("Edit task", gone = true); wait("Podcast 1"); assertTrue(RussianAddOn.open.value)

        // Built anew, it is still on this page. Back leads to Today, then to the project that was shown before.
        scenario!!.recreate(); wait("Podcast 1"); back(); wait("Старый дом"); back(); until("Focus") { !RussianAddOn.open.value }; wait("Making Focus"); assertEquals("Making Focus", active())
        switcher(); wait("All projects"); assertEquals("once in the list", 1, rule.onAllNodesWithText("Russian").fetchSemanticsNodes().size); shot("switcher"); tap("All projects"); wait("Keep as many"); assertEquals(1, rule.onAllNodesWithText("Russian").fetchSemanticsNodes().size); back()

        // Opened again it is the project on show at once, and nothing is made twice.
        russian(); until("shown again") { active() == "Russian" }; assertEquals(3, projects().size); tab("Focus"); wait("Podcast 1")
        // A widget about it opens this page, not the tab of Focus.
        tab("Grammar"); scenario!!.onActivity { it.routeRequest.value = MainActivity.RouteRequest("plan") }; wait("Podcast 1"); assertTrue(RussianAddOn.open.value)
        scenario!!.onActivity { it.routeRequest.value = MainActivity.RouteRequest("notes") }; wait("Mistakes"); assertTrue(RussianAddOn.open.value)
        // Another project from its own switcher.
        tap("Russian"); wait("All projects"); tap("Life"); until("Life") { active() == "Life" && !RussianAddOn.open.value }; rule.waitForIdle(); Thread.sleep(200); rule.waitForIdle(); assertFalse("it stays closed", RussianAddOn.open.value)
    }

    @Test fun aSessionFromStartToReview() {
        launch(); wait("Making Focus"); russian(); tab("Focus"); wait("New phase"); val p = runBlocking { app.repo.dao.activeProject()!! }
        val t = runBlocking { val h = app.repo.createHabit(p.selectedPhaseId!!, "Listening", 0xFF1C3FAA, "book"); app.repo.createTask(h.id, "Podcast 1", "", null) }; wait("Podcast 1")
        press("Start timer"); until("the start page") { !RussianAddOn.open.value }; back(); wait("Podcast 1"); assertTrue(RussianAddOn.open.value)
        runBlocking { app.repo.startSession(t.id, SessionMode.STOPWATCH, "", null, null) }; wait("Running now"); wait("Focus session running"); shot("running")
        assertEquals("the session is Russian's", p.id, runBlocking { app.repo.dao.runningSession()!!.projectId })
        tap("Focus session running"); until("the timer") { !RussianAddOn.open.value }; back(); wait("Podcast 1"); assertTrue(RussianAddOn.open.value)
        // A page that ends by going home, as the review does, ends in Russian.
        scenario!!.onActivity { it.routeRequest.value = MainActivity.RouteRequest("settings") }; until("settings") { !RussianAddOn.open.value }; back(); until("home is Russian") { RussianAddOn.open.value }; assertEquals("Russian", active())
    }

    @Test fun notesAndCardsAreOnePage() {
        launch(); wait("Making Focus"); russian(); tab("Notes"); wait("No notes"); until("its project") { active() == "Russian" }; val p = runBlocking { app.repo.dao.activeProject()!! }
        runBlocking { app.repo.saveNote(Note(title = "Verbs of motion", body = "идти, ходить", projectId = p.id)); app.repo.saveNote(Note(title = "Elsewhere", body = "x", projectId = projects().first { it.name == "Life" }.id)) }
        wait("Verbs of motion"); assertFalse("only its own", there("Elsewhere")); shot("notes")
        press("New note"); until("the editor") { !RussianAddOn.open.value }; back(); wait("Verbs of motion"); assertTrue(RussianAddOn.open.value)
        rule.onAllNodes(hasText("Cards") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).onFirst().performClick(); wait("All caught up"); shot("cards"); press("Statistics"); until("card statistics") { !RussianAddOn.open.value }; back(); wait("All caught up")
        tab("Sources"); wait("Search sources"); shot("sources"); tab("Mistakes"); wait("Search mistakes")
        // Its own word cards are still a tab of their own.
        tab("Cards"); wait("Test my learning words")
    }

    @Test fun aProjectOfThatNameIsTakenOver() {
        val old = runBlocking { val o = app.repo.createProject("russian ", "", 0xFF1C3FAA, "One"); val h = app.repo.createHabit(o.selectedPhaseId!!, "Old habit", 0xFF1C3FAA, "book"); app.repo.createTask(h.id, "Old task", "", null); app.repo.activateProject(projects().first { it.name == "Life" }.id); o }
        launch(); wait("Life"); switcher(); tap("Stories, words and cards"); wait("Старый дом"); tab("Focus"); wait("Old task"); assertEquals(old.id, runBlocking { app.repo.dao.activeProject()!!.id }); assertEquals(3, projects().size)
        // Without the add-on it is a project like any other.
        assertEquals(ProjectStatus.ACTIVE, runBlocking { app.repo.dao.project(old.id)!!.status })
    }

    /** On a busy phone the new project can be on show before it is linked to Russian: the page must not wait for ever. */
    @Test fun itsProjectIsNoticedLate() {
        launch(); wait("Making Focus"); russian(); var vm: AppViewModel? = null; scenario!!.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
        val p = runBlocking { app.repo.createProject("Something", "", 0xFF1C3FAA, "One") }; until("on show") { vm!!.activeProject.value?.id == p.id }
        // The same order as in the race: shown first, linked after, with no other change to redraw the page.
        runBlocking { app.repo.updateProject(p.id, "Russian", "", 0xFF1C3FAA) }; until("renamed") { vm!!.activeProject.value?.name == "Russian" }
        tab("Focus"); wait("New phase"); assertEquals(p.id, vm!!.addOnProject.idOf(RussianAddOn)); assertEquals(3, projects().size)
    }

    /** Left and opened again before it has faded away, many times: open means its project is on show, closed means the other one is. */
    @Test fun inAndOutQuickly() {
        launch(); wait("Making Focus"); russian(); tab("Focus"); wait("New phase"); tab("Today")
        repeat(12) { i ->
            back(); until("closed $i") { !RussianAddOn.open.value }; if (i % 3 == 0) rule.waitForIdle()
            scenario!!.onActivity { AddOns.show(RussianAddOn) }; until("in $i") { active() == "Russian" && RussianAddOn.open.value }
        }
        back(); until("out") { !RussianAddOn.open.value && active() == "Making Focus" }; rule.mainClock.advanceTimeBy(1000); rule.waitForIdle(); Thread.sleep(100); rule.waitForIdle()
        assertFalse(RussianAddOn.open.value); assertEquals("Making Focus", active())
        // Closed and opened in the same moment.
        russian(); until("in") { active() == "Russian" }
        runBlocking { app.repo.activateProject(projects().first { it.name == "Life" }.id) }; until("put right") { active() == "Russian" }
    }

    @Test fun backWithNoOtherProject() {
        runBlocking { projects().forEach { app.repo.deleteProject(it.id) } }; launch(); wait("No project open"); switcher(); tap("Russian"); wait("Старый дом"); tab("Focus"); until("its project") { active() == "Russian" }; wait("Focus today")
        back(); wait("Старый дом"); back(); wait("No project open"); assertFalse(RussianAddOn.open.value)
        rule.mainClock.advanceTimeBy(1000); rule.waitForIdle(); assertFalse("it does not open by itself", RussianAddOn.open.value)
    }

    @Test @Config(qualifiers = "w320dp-h570dp-night-xhdpi") fun sevenTabsOnASmallScreen() {
        launch(); wait("Making Focus"); russian(); tab("Focus"); wait("New phase"); shot("small-focus"); tab("Notes"); wait("Mistakes"); shot("small-notes")
        val width = rule.onRoot().fetchSemanticsNode().size.width; val tabs = rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasClickAction()).fetchSemanticsNodes().filter { it.positionInRoot.y > rule.onRoot().fetchSemanticsNode().size.height * 0.8f }
        assertEquals(7, tabs.size); assertTrue(tabs.all { it.positionInRoot.x >= 0 && it.positionInRoot.x + it.size.width <= width })
        tab("Grammar"); wait("Cases")
    }

    @Test fun selectingAndMessages() {
        launch(); wait("Making Focus"); russian(); tab("Focus"); wait("New phase"); val p = runBlocking { app.repo.dao.activeProject()!! }
        runBlocking { val h = app.repo.createHabit(p.selectedPhaseId!!, "Listening", 0xFF1C3FAA, "book"); app.repo.createTask(h.id, "Podcast 1", "", null) }; wait("Podcast 1")
        fun choose() { rule.onAllNodesWithText("Podcast 1").onLast().performTouchInput { longClick() }; rule.waitForIdle(); wait("1 selected") }
        // Back ends the selection first, and only then leaves the page.
        choose(); shot("selected"); back(); wait("1 selected", gone = true); wait("Podcast 1"); back(); wait("Старый дом"); tab("Focus"); wait("Podcast 1")
        choose(); press("Mark done"); wait("Completed (1)")
        scenario!!.onActivity { ViewModelProvider(it)[AppViewModel::class.java].toast("A message of Focus") }; wait("A message of Focus"); assertTrue(RussianAddOn.open.value)
        // The assistant opens over it and closes with Back.
        press("Assistant"); rule.mainClock.advanceTimeBy(1000); shot("assistant"); back(); wait("Completed (1)"); assertTrue(RussianAddOn.open.value)
    }

    /** Taps at random on both tabs, whatever they open; whatever happens, the way back ends in Russian or Focus, and the project on show is right. */
    @Test @Config(qualifiers = SMALL) fun anyTapsInAnyOrder() = anyTaps(33)
    @Test @Config(qualifiers = SMALL) fun anyTapsInAnotherOrder() = anyTaps(34)
    private fun anyTaps(seed: Int) {
        launch(); wait("Making Focus"); russian(); tab("Focus"); wait("New phase"); val p = runBlocking { app.repo.dao.activeProject()!! }
        runBlocking { val h = app.repo.createHabit(p.selectedPhaseId!!, "Listening", 0xFF1C3FAA, "book"); repeat(3) { app.repo.createTask(h.id, "Podcast $it", "", null) }; app.repo.saveNote(Note(title = "Verbs", body = "идти", projectId = p.id)) }
        val rnd = kotlin.random.Random(seed); val end = System.currentTimeMillis() + 40_000; var taps = 0; val said = mutableListOf<String>()
        while (System.currentTimeMillis() < end && taps < 400) {
            val nodes = rule.onAllNodes(hasClickAction()); val n = nodes.fetchSemanticsNodes(atLeastOneRootRequired = false)
            if (n.isEmpty() || rnd.nextInt(6) == 0) { if (RussianAddOn.open.value || rnd.nextBoolean()) scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() } }
            else { val i = rnd.nextInt(n.size); val what = n[i].config.toString().take(160); said += (n[i].config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: "") + "/" + (n[i].config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } ?: ""); if (!listOf("Lock", "Record", "Import", "Speak", "Dictate", "Delete").any { it in what }) runCatching { nodes[i].performClick() }.onFailure { e -> if (e !is AssertionError) throw AssertionError("tap $taps on $what", e) } }
            try { rule.mainClock.advanceTimeBy(400); rule.waitForIdle() } catch (e: Throwable) { throw AssertionError("after tap $taps: ${said.takeLast(6)} open=${RussianAddOn.open.value}", e) }; taps++
            if (scenario!!.state != androidx.lifecycle.Lifecycle.State.RESUMED) { scenario!!.close(); launch(); rule.waitForIdle() }
            if (taps % 25 == 0) { until("on show when $taps") { !RussianAddOn.open.value || active() == "Russian" }; if (!RussianAddOn.open.value) { scenario!!.onActivity { it.routeRequest.value = MainActivity.RouteRequest("addon/russian/" + if (rnd.nextBoolean()) "focus" else "notes") }; until("open again") { RussianAddOn.open.value } } }
        }
        println("taps: $taps"); assertTrue("$taps", taps > 60); assertEquals(1, projects().count { it.name == "Russian" })
    }
}

/** Dialogs with a text field never settle in the simulator at the size of a phone. */
private const val SMALL = "w320dp-h470dp-mdpi"
