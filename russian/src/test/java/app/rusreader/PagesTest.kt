package app.rusreader

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import app.rusreader.core.*
import app.rusreader.data.Look
import app.rusreader.data.Rus
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The other pages, used as a person would. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34], qualifiers = "w400dp-h840dp-xhdpi")
class PagesTest : Walk() {
    private fun type(label: String, text: String) { rule.onAllNodes(hasSetTextAction()).filterToOne(hasText(label, true) or hasContentDescription(label, true) or hasAnyDescendant(hasText(label, true))).performTextReplacement(text); rule.waitForIdle() }

    @Test fun firstRunLocked() {
        start(key = null); see("Russian, one story at a time"); shot("welcome"); tap("Unlock with your PIN"); shot("unlock"); tap("I have the sync key itself"); rule.onAllNodes(hasSetTextAction()).onLast().performTextReplacement("typed-key-000000000000"); tap("Use this key")
        until("first sync") { rus.look.lastSync > 0 && !rus.sync.value.busy }; until { rule.onAllNodesWithText("Поезд к морю", true).fetchSemanticsNodes().isNotEmpty() }; assertFalse(rus.locked.value)
    }

    @Test fun offlineFirstRun() { start(key = null); cloud.offline = true; rule.runOnUiThread { rus.useKey("k-0000000000000000000000") }; rule.runOnUiThread { rus.syncByHand() }; until { rus.say.value != null }; see("No connection"); shot("welcome-offline") }

    @Test fun cardsBySwiping() {
        start(); tab("Cards"); tap("Start"); val first = (rus.kept["sitting"] as app.rusreader.ui.Sitting).word!!; tap("Show the answer")
        rule.onRoot().performTouchInput { swipe(center, centerLeft.copy(x = 10f), 250) }; until { rus.core.events.isNotEmpty() }; assertEquals("again", rus.core.events.last().s("g")); assertEquals(first, rus.core.events.last().s("l"))
        press("Undo the last answer"); assertEquals(0, rus.core.events.size); tap("Show the answer".takeIf { t -> rule.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty() } ?: "Good")
        repeat(80) { if (rule.onAllNodesWithText("Well done").fetchSemanticsNodes().isEmpty()) { if (rule.onAllNodesWithText("Show the answer").fetchSemanticsNodes().isNotEmpty()) tap("Show the answer"); tap("Good") } }
        see("Well done"); shot("sitting-end"); assertEquals(0, rus.core.deck(Core.Deck.DUE).size); tap("Close"); see("Nothing is due"); shot("cards-done"); tab("Today"); shot("today-done")
    }

    @Test fun englishFirstAndListenFirst() { start { look.side = Look.Side.ENGLISH }; tab("Cards"); tap("Start"); shot("card-english"); back(); rule.runOnUiThread { rus.look.side = Look.Side.LISTEN }; tap("Start"); see("Listen, and say what it means"); shot("card-listen") }

    @Test fun sorting() {
        start(); tab("Words"); tap("Sort new words"); val w = rus.core.toSort(); tap("I know it"); assertEquals(Status.KNOWN, rus.core.status(w[0].key)); tap("Learn it"); assertEquals(Status.LEARNING, rus.core.status(w[1].key)); tap("Ignore"); assertEquals(Status.IGNORED, rus.core.status(w[2].key))
        press("Undo"); assertEquals(Status.NEW, rus.core.status(w[2].key)); tap("Skip"); see(w[3].word)
    }

    @Test fun searchingAndAdding() {
        start(); tab("Words"); rule.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("улицами"); until("by form") { rule.onAllNodesWithText("улица").fetchSemanticsNodes().isNotEmpty() }; shot("search")
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("to write"); until("by meaning") { rule.onAllNodesWithText("писать").fetchSemanticsNodes().isNotEmpty() }
    }

    /** On a small screen: on larger ones Robolectric never comes to rest with a text field in a dialog, also with nothing but Material's own. */
    @Test @Config(qualifiers = "+w320dp-h470dp-mdpi") fun addingAWordAndANote() {
        start(); tab("Words"); rule.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("балалайка"); until { rule.onAllNodesWithText("Not in the list").fetchSemanticsNodes().isNotEmpty() }; tap("Add it"); shot("add"); rule.onAllNodes(hasSetTextAction())[1].performTextReplacement("samovar"); see("Type the word in Russian letters."); rule.onAllNodes(hasSetTextAction())[1].performTextReplacement("балалайка"); rule.onAllNodes(hasSetTextAction()).onLast().performTextReplacement("balalaika"); tap("Add")
        assertEquals(Status.LEARNING, rus.core.status("балалайка")); see("balalaika"); assertEquals("balalaika", rus.core.events.last().s("m"))
        press("Your note"); rule.onAllNodes(hasSetTextAction()).onLast().performTextReplacement("three strings"); tap("Save"); see("three strings"); assertEquals("three strings", rus.notes.value["балалайка"])
    }

    @Test fun tagsAndFilters() {
        start(); tab("Stories"); press("Tags and more for Поезд", true); rule.onAllNodes(hasSetTextAction()).onLast().performTextReplacement("Море"); tap("Add"); back(); assertEquals(listOf("море"), rus.core.tags("s-sea"))
        tap("море", true); see("1 story"); assertEquals(0, rule.onAllNodesWithText("Письмо из старого дома").fetchSemanticsNodes().size); shot("filtered")
    }

    @Test fun aTextOfYourOwn() {
        start(); tab("Stories"); tap("Add a text"); val f = rule.onAllNodes(hasSetTextAction()); f.onLast().performTextReplacement("Вчера я читал старую книгу. Книга была странная."); tap("Read it", true); page(); see("known"); word("читал"); see("here: читал"); shot("own"); press("Close"); back(); see("Вчера я читал")
        until("only the tap may leave the phone") { rus.core.events.none { it.kind == "d" || it.kind == "t" } }
    }

    @Test fun followingAStory() {
        start { firstLook = 50; everyLook = 60_000 }; cloud.jobs = ArrayDeque(listOf(jsonOf("found" to false), jsonOf("found" to true, "id" to 7, "status" to "in_progress", "createdAt" to "2026-12-22T18:30:01.000Z", "runAge" to 95, "progress" to jsonOf("stage" to "Checking every word", "of" to 2, "story" to 1, "attempts" to 3, "attempt" to 2, "ageSeconds" to 4, "log" to listOf(jsonOf("text" to "Asked for a story"), jsonOf("text" to "Counted the new words"))))))
        tab("Stories"); tap("Make a story"); until { rule.onAllNodesWithText("Checking every word", true).fetchSemanticsNodes().isNotEmpty() }; shot("making"); if (rule.onAllNodesWithText("Counted the new words").fetchSemanticsNodes().isEmpty()) tap("Making a story"); see("Counted the new words"); see("Story 1 of 2, try 2 of 3"); shot("making-page")
    }

    @Test fun settingsReachTheOutbox() {
        start(); press("Settings"); tap(Setting.by.getValue("readerAutoKnown").label, true); assertTrue(rus.core.flag("readerAutoKnown")); assertEquals("r", rus.core.events.last().kind); shot("settings-2")
        tap("Log"); shot("log"); back(); assertFalse(left)
    }

    @Test fun ownSwitcher() { start(); tap("Russian"); see("Making Focus"); shot("switcher"); tap("Making Focus"); assertEquals(listOf("2"), opened) }

    @Test fun backLeavesFromToday() { start(); tab("Words"); back(); assertFalse(left); see("Learning now"); back(); assertTrue(left) }

    /** Everything that can be pressed says what it is and is big enough for a finger. */
    @Test fun everyButtonHasAName() {
        start(); val bad = ArrayList<String>()
        fun look(page: String) { rule.waitForIdle(); val d = rule.density.density
            rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().forEach { n -> val c = n.config
                val name = (if (SemanticsProperties.ContentDescription in c) c[SemanticsProperties.ContentDescription].joinToString() else "") + (if (SemanticsProperties.Text in c) c[SemanticsProperties.Text].joinToString { it.text } else "") + (if (SemanticsProperties.EditableText in c) "field" else "") + (c[SemanticsActions.OnClick].label ?: "")
                if (name.isBlank()) bad += "$page: no name at ${n.boundsInRoot}"
                if (maxOf(n.touchBoundsInRoot.height, n.size.height.toFloat()) / d < 40 && n.boundsInRoot.height > 0) bad += "$page: '${name.take(40)}' only ${(n.touchBoundsInRoot.height / d).toInt()} high" } }
        for (t in listOf("Today", "Stories", "Cards", "Words", "Grammar")) { tab(t); look(t) }
        press("Settings"); look("Settings"); back(); press("Progress"); look("Progress"); back(); tab("Today"); tap("Read"); page(); look("Reader"); word("далеко"); look("Word card"); press("Letters and page"); look("Look")
        assertEquals(emptyList<String>(), bad)
    }
}
