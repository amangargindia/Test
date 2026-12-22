package app.rusreader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import app.rusreader.core.*
import app.rusreader.data.Look
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Reading: turning pages in every way, tapping words, finishing. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34], qualifiers = "w400dp-h840dp-mdpi")
class ReaderTest : Walk() {
    private fun open(auto: Boolean = false) { start(auto); tap("Read"); page() }
    private fun at(): String = rule.onAllNodes(hasText("of", true) or hasText("The end")).fetchSemanticsNodes()
        .flatMap { n -> if (SemanticsProperties.Text in n.config) n.config[SemanticsProperties.Text].map { it.text } else emptyList() }.last { Regex("""\d+ of \d+|The end""").matches(it) }

    @Test fun pagesTurn() {
        open(); val seen = arrayListOf(at())
        repeat(4) { turn(1); seen += at() }
        assertEquals(listOf("1 of 2", "2 of 2", "The end", "The end", "The end"), seen)
    }
    @Test fun marginsTurn() {
        open(); val seen = arrayListOf(at())
        repeat(3) { rule.onRoot().performTouchInput { click(Offset(width * 0.97f, height * 0.5f)) }; rule.mainClock.advanceTimeBy(600); until { true }; seen += at() }
        rule.onRoot().performTouchInput { swipeRight() }; until { true }; seen += at()
        repeat(2) { rule.onRoot().performTouchInput { click(Offset(width * 0.03f, height * 0.5f)) }; rule.mainClock.advanceTimeBy(600); until { true }; seen += at() }
        assertEquals(listOf("1 of 2", "2 of 2", "The end", "The end", "2 of 2", "1 of 2", "1 of 2"), seen)
    }

    private fun status(w: String) = rus.core.status(w)
    @Test fun tappingWords() {
        open(); assertEquals(Status.NEW, status("туда"))
        word("туда"); assertEquals("a new word becomes Learning", Status.LEARNING, status("туда")); see("there")
        word("туда"); assertEquals(Status.KNOWN, status("туда")); word("туда"); assertEquals(Status.NEW, status("туда"))
        word("городе"); assertEquals("a known word is only looked up", Status.KNOWN, status("город")); see("here: городе"); press("Close")
        assertEquals(3, rus.core.events.size)
        // The margin closes the card first and turns the page only the next time.
        word("море", else_ = "моря"); rule.onRoot().performTouchInput { click(Offset(width * 0.97f, 300f)) }; rule.mainClock.advanceTimeBy(600); until { true }; assertEquals("1 of 2", at())
    }

    @Test fun aHeldWordStaysAsItIs() {
        open(); val p = place("туда"); rule.onRoot().performTouchInput { longClick(p) }; rule.waitForIdle(); see("Word page"); assertEquals(Status.NEW, status("туда")); assertEquals(0, rus.core.events.size)
        tap("Learning"); assertEquals(Status.LEARNING, status("туда")); tap("Word page"); see("In your stories"); back(); page()
    }

    @Test fun autoKnownWithUndo() {
        open(auto = true); word("туда"); press("Close"); turn(1)
        assertEquals(Status.LEARNING, status("туда")); assertEquals("untouched new words of the page left behind", Status.KNOWN, status("поезд")); see("now known"); tap("Undo"); assertEquals(Status.NEW, status("поезд")); assertEquals(Status.LEARNING, status("туда"))
    }

    @Test fun finishing() {
        open(); turn(2); tap("I have read it"); assertNotNull(rus.core.isDone("s-sea")); see("Finished"); swipeTo("Next: Письмо"); see("Next: Письмо")
        until("sent at once") { cloud.doc("kobox")!!["ev"].arr!!.any { it.obj!!["k"].str == "d" } }
        until("asked for another, as only one is left") { cloud.calls.contains("refill") }
    }

    @Test fun theBookmarkStays() {
        open(); turn(1); assertEquals("2 of 2", at()); back(); until { rus.shelf.value.getValue("s-sea").pos > 0 }; see("Continue reading"); tap("Read on"); until("page 2") { runCatching { at() }.getOrNull() == "2 of 2" }
    }

    @Test fun oneLongText() {
        start { look.paged = false }; tap("Read"); until { rule.onAllNodesWithText("Поезд к морю").fetchSemanticsNodes().isNotEmpty() }; until { places("туда") != null }
        word("туда"); assertEquals(Status.LEARNING, status("туда")); press("Close"); shot("scroll"); swipeTo("I have read it"); tap("I have read it", true); see("Finished"); shot("scroll-end")
    }

    @Test fun aNewSizeKeepsThePlace() {
        open(); turn(1); val was = rus.shelf.value.getValue("s-sea").pos; rule.runOnUiThread { rus.look.size = 34 }; until("more pages") { println("STEP " + at()); at().substringAfterLast(' ').toInt() > 2 }; println("STEP " + at())
        assertNotEquals("1", at().take(1)); assertTrue(kotlin.math.abs(rus.shelf.value.getValue("s-sea").pos - was) < 25); shot("large"); rule.runOnUiThread { rus.look.page = Look.Page.PAPER }; rule.waitForIdle(); shot("paper"); rule.runOnUiThread { rus.look.page = Look.Page.NIGHT }; rule.waitForIdle(); shot("nightpage")
    }

    @Test fun everyLineIsWhole() {
        // No page may be taller than the room it has, at any size of letters.
        open(); for (n in listOf(15, 18, 21, 25, 30, 36)) { rule.runOnUiThread { rus.look.size = n }; until { true }; Thread.sleep(60); until { true }
            val seen = StringBuilder(); var guard = 0; while (guard++ < 30) { val floor = rule.onAllNodes(hasText("of", true)).fetchSemanticsNodes().last().positionInRoot.y
                rule.onAllNodes(SemanticsMatcher.keyIsDefined(app.rusreader.ui.WordPlace), true).fetchSemanticsNodes().filter { it.positionInRoot.x in 0f..200f }.forEach { assertTrue("size $n: ${it.positionInRoot.y + it.size.height} below $floor", it.positionInRoot.y + it.size.height <= floor + 1); seen.append('.') }
                if (at().let { it == "The end" || it.substringBefore(' ') == it.substringAfterLast(' ') }) break; turn(1) }
            assertTrue(seen.isNotEmpty()); repeat(20) { if (!at().startsWith("1 ")) turn(1, "Previous page") } }
    }
}
