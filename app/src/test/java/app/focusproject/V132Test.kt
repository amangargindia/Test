package app.focusproject

import android.content.Intent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import app.focusproject.addons.AddOns
import app.focusproject.addons.RussianAddOn
import app.focusproject.ai.AssistantPrefs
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Rus Reader as the project "Russian" (1.32): one hook, its own world, Focus untouched. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h840dp-mdpi")
class V132Test {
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
        app.prefs.onboardingDone = false; AssistantPrefs(app).keyPromptDismissedAt = 0; kotlin.concurrent.thread { runCatching { app.db.clearAllTables() } }.join()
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
        val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); File(dir, "V132-$name.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun switcher() { rule.onNodeWithContentDescription("Switch project").performClick(); rule.waitForIdle() }

    private fun back() { scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }

    /** One long walk in one activity, as in a day of use. */
    @Test fun fromFocusToRussianAndBack() {
        // Without a tap on it, nothing of Russian is even started.
        val r = Rus.get(app); Rus.put(null)
        launch(); wait("Making Focus"); tab("Plan"); tab("Focus"); assertEquals(null, Rus.running); Rus.put(r)

        // It is a project in the switcher.
        switcher(); wait("Stories, words and cards"); shot("switcher"); tap("Russian")
        wait("Старый дом"); assertTrue(RussianAddOn.open.value); assertFalse("Focus is hidden from screen readers beneath", there("Plan")); shot("russian")
        // Its own switcher leads back to a project of Focus.
        tap("Russian"); wait("All projects"); tap("Life"); wait("Старый дом", gone = true); wait("Making Focus", gone = true); assertFalse(RussianAddOn.open.value)
        assertEquals("Life", runBlocking { app.repo.dao.activeProject()!!.name })

        // The page of all projects lists it; Focus starts on it again; Back leaves it.
        switcher(); wait("1 card due, 1 story to read"); shot("switcher-live"); tap("All projects"); wait("1 card due"); shot("projects"); tap("1 card due"); wait("Старый дом")
        assertTrue("the next start opens on it", Rus.wasOpen(app)); scenario!!.recreate(); wait("Старый дом")
        back(); wait("Старый дом", gone = true); assertFalse(Rus.wasOpen(app)); back()

        // A notification opens its page, a widget of Focus closes it.
        scenario!!.onActivity { it.routeRequest.value = MainActivity.RouteRequest(AddOns.route("russian", "cards")) }; wait("Test my learning words"); assertTrue(RussianAddOn.open.value)
        scenario!!.onActivity { it.routeRequest.value = MainActivity.RouteRequest("plan") }; wait("Test my learning words", gone = true); assertFalse(RussianAddOn.open.value)
        assertFalse("an add-on taken out: nothing happens", AddOns.follow("addon/gone/page"))
        back()

        // A running session stays in reach, and Back from the timer leads to Russian again.
        runBlocking { val ph = app.repo.dao.activeProject()!!.selectedPhaseId!!; val h = app.repo.createHabit(ph, "Maths", 0xFF00AA00, "book"); app.repo.startSession(app.repo.createTask(h.id, "Sums", "", null).id, SessionMode.STOPWATCH, "", null, null) }
        wait("Focus session running"); switcher(); tap("Russian"); wait("Test my learning words"); assertEquals("one bar", 1, rule.onAllNodesWithText("Focus session running", substring = true).fetchSemanticsNodes().size); shot("timer")
        tap("Focus session running"); wait("Test my learning words", gone = true); assertFalse(RussianAddOn.open.value)
        back(); wait("Test my learning words"); assertTrue(RussianAddOn.open.value)
    }

    @Test fun itsFilesAreBackedUpButNotTheKey() {
        val files = AddOns.files(app); assertEquals(setOf("russian"), files.keys); val r = Rus.get(app); runBlocking { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() }
        r.useKey("a-key-typed-by-hand-00000"); assertFalse(app.filesDir.walk().any { it.isFile && "a-key-typed-by-hand" in runCatching { it.readText() }.getOrDefault("") })
        assertTrue(files["russian"]!!.path.endsWith("russian/keep")); r.lock()
    }

    @Test fun aRestoreLeavesItAloneWhenItWasNeverUsed() {
        Rus.put(null); val f = AddOns.files(app).values.single(); f.deleteRecursively()
        assertEquals(7, runBlocking { AddOns.restoring { f.mkdirs(); java.io.File(f, "x.json").writeText("{}"); 7 } }); assertEquals(null, Rus.running)
        assertTrue("what the backup brought is there for the first opening", java.io.File(f, "x.json").exists())
    }

    private fun share(text: String, subject: String = "") = org.robolectric.Robolectric.buildActivity(ShareActivity::class.java,
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).putExtra(Intent.EXTRA_SUBJECT, subject)).setup()

    @Test fun sharedRussianCanBeRead() {
        assertEquals(null, RussianAddOn.offer("An English page", "")); assertEquals("Look it up in Russian", RussianAddOn.offer("доме", "")!!.title)
        val a = share("Мы живём в старом доме. https://example.org/a", "Наш дом"); wait("Add to Focus"); wait("Read it in Russian"); tap("Read it in Russian")
        val i = org.robolectric.Shadows.shadowOf(app).nextStartedActivity; assertEquals("addon/russian/addtext", i.getStringExtra(MainActivity.EXTRA_ROUTE)); assertTrue(a.get().isFinishing); a.close()
        launch(i.getStringExtra(MainActivity.EXTRA_ROUTE)); wait("Мы живём в старом доме."); wait("Наш дом"); assertFalse("without the address", there("example.org")); tap("Read it: 5 words"); wait("1 of 1"); shot("shared")
        val b = share("A page in English https://example.org"); wait("Add to Focus"); assertFalse(there("in Russian")); b.close()
    }

    @Test fun shortcutsOnTheIcon() {
        launch(); val m = app.getSystemService(android.content.pm.ShortcutManager::class.java); assertEquals(listOf("Russian cards", "Read Russian"), m.dynamicShortcuts.sortedBy { it.rank }.map { it.shortLabel })
        assertTrue(m.dynamicShortcuts.all { it.intent!!.getStringExtra(MainActivity.EXTRA_ROUTE)!!.startsWith("addon/russian/") })
    }
}
