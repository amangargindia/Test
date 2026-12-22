package app.rusreader

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.rusreader.core.*
import app.rusreader.data.Look
import app.rusreader.data.Rus
import app.rusreader.ui.Links
import app.rusreader.ui.RussianApp
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Walks through the whole Russian project on a fake cloud. With -PrussianShots=<folder> every page is also saved as a picture. */
abstract class Walk {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    lateinit var cloud: FakeCloud; lateinit var rus: Rus; var left = false; val opened = ArrayList<String>()

    @Before fun set() { androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(World.ctx) }
    @After fun end() { Rus.put(null) }

    fun start(autoKnown: Boolean = false, key: String? = "test-key", before: Rus.() -> Unit = {}) {
        cloud = World.cloud(autoKnown); rus = World.rus(cloud, key); rus.before(); Rus.put(rus)
        rule.runOnUiThread { rus.start() }
        rule.setContent { RussianApp(rus, Links(listOf(Links.Project("1", "Life"), Links.Project("2", "Making Focus")), { opened += it }, { opened += "all" }, { opened += "new" }), 0f) { left = true } }
        until { rus.ready.value && (key == null || (!rus.sync.value.busy && rus.look.lastSync > 0)) }
    }
    fun until(what: String = "", ok: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (true) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); rule.waitForIdle()
            if (ok()) return
            if (System.currentTimeMillis() > end) { shot("99-stuck"); fail("waited in vain: $what\n" + rus.log.text() + "\n" + cloud.calls) }
            Thread.sleep(15)
        }
    }
    fun shot(name: String) {
        rule.waitForIdle()
        val dir = System.getProperty("russian.shots").orEmpty().ifBlank { return } ; File(dir).mkdirs()
        rule.runOnUiThread { val v = rule.activity.window.decorView; val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b); v.draw(c); dialog()?.window?.decorView?.let { d -> c.drawColor(0x55000000); c.save(); c.translate((v.width - d.width) / 2f, (v.height - d.height) / 2f); d.draw(c); c.restore() }; File(dir, "${javaClass.simpleName}-$name.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
    }
    fun see(text: String, sub: Boolean = true) = rule.onAllNodesWithText(text, sub).onFirst().assertExists("not on the page: $text")
    fun tap(text: String, sub: Boolean = false) { val n = rule.onAllNodesWithText(text, sub).onFirst(); if (!n.isDisplayed()) n.performScrollTo(); n.performClick(); rule.waitForIdle() }
    fun press(label: String, sub: Boolean = false) { val n = rule.onAllNodesWithContentDescription(label, sub).onFirst(); if (!n.isDisplayed()) n.performScrollTo(); n.performClick(); rule.waitForIdle() }
    fun dialog() = org.robolectric.shadows.ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }
    fun back() { rule.runOnUiThread { (dialog() as? androidx.activity.ComponentDialog)?.onBackPressedDispatcher?.onBackPressed() ?: rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
    fun tab(name: String) { rule.onAllNodes(hasText(name) and hasClickAction() and SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).onLast().performClick(); rule.waitForIdle() }
}

abstract class WalkAll : Walk() {
    fun all() {
        start(); rule.runOnUiThread { with(rus) { study("dat-prep") { it.copy(state = Study.State.STUDYING, since = World.TODAY, row = 4, right = 9, wrong = 2) }; study("pre-place") { it.copy(state = Study.State.STUDYING, since = World.TODAY, row = 7) }; study("nom") { it.copy(state = Study.State.DONE, done = World.TODAY) }; setNote("письмо", "Remember: писать, to write.") } }
        see("Поезд к морю"); see("Learning now"); shot("01-today")
        tab("Stories"); see("Письмо из старого дома"); shot("02-stories")
        press("Tags and more for Кот", true); see("животные"); shot("03-tags"); back()
        tap("Add a text"); shot("04-addtext"); back()
        tab("Cards"); see("cards due today"); shot("05-cards"); tap("Start"); see("Show the answer"); shot("06-card"); tap("Show the answer"); see("Good"); shot("07-answer"); tap("Good"); shot("08-next"); back()
        tab("Words"); see("письмо"); shot("09-words"); tap("письмо"); until("examples") { rule.onAllNodesWithText("In your stories", true).fetchSemanticsNodes().isNotEmpty() }; shot("10-word"); back()
        tap("Sort new words"); shot("11-sort"); back()
        tab("Grammar"); until("counts") { rule.onAllNodesWithText("in stories", true).fetchSemanticsNodes().isNotEmpty() }; shot("12-grammar")
        tap("Prepositional: where"); until("examples") { rule.onAllNodesWithText("Practise", true).fetchSemanticsNodes().isNotEmpty() }; shot("13-topic"); tap("Practise", true); until("questions") { rule.onAllNodesWithText("?", true).fetchSemanticsNodes().isNotEmpty() }; shot("14-practice"); back(); back()
        press("Progress"); shot("15-progress"); back(); press("Settings"); shot("16-settings"); back()
        tab("Today"); tap("Read"); page(); shot("17-reader")
        word("далеко"); shot("18-wordcard"); word("городе"); shot("19-wordcard-other"); press("Close")
        press("Letters and page"); shot("20-look"); back()
        turn(6); see("I have read it"); see("Grammar in this story")
        shot("21-end"); tap("I have read it"); see("Finished"); see("Next: Письмо"); shot("22-finished"); swipeTo("Next: Письмо"); tap("Next: Письмо", true); page(); shot("23-next"); word("письме"); tap("Translation"); shot("24-translated"); press("Close")
        press("Read aloud"); shot("25-aloud")
    }
}

/** Waits for the laid-out page of the reader. */
fun Walk.page() = until("the page") { rule.onAllNodesWithText("1 of", true).fetchSemanticsNodes().isNotEmpty() }
/** Turns pages with the action a screen reader would use; stops at the end by itself. */
fun Walk.turn(times: Int, way: String = "Next page") = repeat(times) {
    val width = rule.onRoot().fetchSemanticsNode().size.width
    val n = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)).fetchSemanticsNodes().firstOrNull { it.positionInRoot.x in 0f..width / 2f } ?: return@repeat
    rule.runOnUiThread { n.config[SemanticsActions.CustomActions].first { it.label == way }.action() }; until { true }
}
/** Scrolls the end page of the reader by hand: inside a pager the test library's own scrolling never ends. */
fun Walk.swipeTo(text: String) = repeat(12) { if (!rule.onAllNodesWithText(text, true).onFirst().isDisplayed()) { rule.onRoot().performTouchInput { swipeUp(centerY * 1.3f, centerY * 0.7f, 200) }; rule.waitForIdle() } }
/** Where a word stands on the screen, or null when it is not there. */
fun Walk.places(form: String): androidx.compose.ui.geometry.Offset? {
    val width = rule.onRoot().fetchSemanticsNode().size.width
    return rule.onAllNodes(SemanticsMatcher.keyIsDefined(app.rusreader.ui.WordPlace), useUnmergedTree = true).fetchSemanticsNodes().firstNotNullOfOrNull { n -> if (n.positionInRoot.x < 0 || n.positionInRoot.x >= width) null else n.config[app.rusreader.ui.WordPlace](form)?.let { it + n.positionInRoot } }
}
fun Walk.place(form: String) = places(form) ?: throw AssertionError("not on this page: $form")
/** Taps a word where it stands on the page. */
fun Walk.word(form: String, else_: String = form) { val at = places(form) ?: place(else_); rule.onRoot().performTouchInput { click(at) }; rule.mainClock.advanceTimeBy(600); rule.waitForIdle() }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34], qualifiers = "w400dp-h840dp-xhdpi")
class DayWalkTest : WalkAll() { @Test fun everyPage() = all() }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34], qualifiers = "w400dp-h840dp-night-xhdpi")
class NightWalkTest : WalkAll() { @Test fun everyPage() = all() }
