package app.rusreader

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.semantics.SemanticsActions
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The main pages on screens that are not an ordinary phone. Every one must open and keep its words whole. */
abstract class Shapes : Walk() {
    private val cut = sortedSetOf<String>()
    private fun look(name: String) {
        shot(name)
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().forEach { n ->
            val out = ArrayList<TextLayoutResult>(); n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(out)
            val r = out.firstOrNull() ?: return@forEach
            if ((0 until r.lineCount).any { r.isLineEllipsized(it) }) cut += "$name: ${n.config.getOrNull(SemanticsProperties.Text)?.joinToString()}"
        }
    }
    fun all() {
        start(); see("Поезд к морю"); look("1-today")
        tab("Stories"); see("Письмо из старого дома"); look("2-stories")
        tab("Cards"); see("cards due today"); look("3-cards"); tap("Start"); tap("Show the answer"); see("Good"); look("4-answer"); back()
        tab("Words"); see("письмо"); look("5-words"); tap("письмо"); look("6-word"); back()
        tab("Grammar"); look("7-grammar"); tap("Prepositional: where"); look("8-topic"); back()
        press("Progress"); look("9-progress"); back(); press("Settings"); look("a-settings"); back()
        tab("Today"); tap("Read"); page(); look("b-reader"); word("Мой"); look("c-wordcard"); press("Close"); turn(25); look("d-end")
        assertEquals("texts cut off", "", cut.joinToString("\n"))
    }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34], qualifiers = "w840dp-h390dp-land-xhdpi")
class LandscapeTest : Shapes() { @Test fun everyPage() = all() }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34], qualifiers = "w800dp-h1200dp-night-xhdpi")
class TabletTest : Shapes() { @Test fun everyPage() = all() }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34], qualifiers = "w360dp-h720dp-xhdpi")
class LargeFontTest : Shapes() { @Test fun everyPage() { RuntimeEnvironment.setFontScale(1.6f); all() } }
