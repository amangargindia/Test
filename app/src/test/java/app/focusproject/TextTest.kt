package app.focusproject

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import app.focusproject.life.LifeText
import app.focusproject.life.MoneyMath
import app.focusproject.notes.Markdown
import app.focusproject.ui.life.EntryDoc
import app.focusproject.ui.wholeLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Random

/** What is written is never changed by being shown or edited, and no text can break the page it is on. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TextTest {
    private val lines = listOf("", "", " ", "a", "A longer line of words.", "# Morning", "## ", "![](att:one.jpg)", "![At the sea](att:two.jpg)", "![x](att:three.mp4)", "[Voice](rec:a.wav)", "[2 min](rec:b.m4a)", "- [ ] milk", "- [x] eggs", "* star", "1. one", "> said", "```", "~~~", "| a | b |", "|---|---|",
        "\$\$", "\$x^2\$", "\\[ \\frac{1}{2} \\]", "\\(a", "**bold** and *thin*", "**", "***", "_", "`code", "[link](https://example.org)", "[Asha](focus:person/a1)", "[](focus:task/)", "[a](", "<b>", "#tag @Asha", "\t", "\uD83D", "https://example.org/a_b_c?x=1&y=(2)", "\\frac{\\frac{", "{", "}", "\u200F", "a\\", "---", "===", "&amp;")
    private fun text(r: Random) = buildString { val n = r.nextInt(9); repeat(n) { i -> append(lines[r.nextInt(lines.size)]); if (r.nextInt(5) == 0) append(' ').append(lines[r.nextInt(lines.size)]); if (i < n - 1 || r.nextBoolean()) append('\n') } }
    private fun words(t: String) = t.split('\n').filter { it.isNotBlank() && !LifeText.isMedia(it) }
    private fun media(t: String) = t.split('\n').filter { LifeText.isMedia(it) }.map { it.trim() }

    /** Without an empty line that only is a place to type: before the first attachment, after the last, between a recording and a photo. */
    private fun tidy(t: String): String {
        val l = t.split('\n').map { if (LifeText.isMedia(it)) it.trim() else it }; if (l.size == 1) return l[0]; fun picture(s: String?) = s != null && LifeText.pictures(s).isNotEmpty()
        return l.filterIndexed { i, x -> val a = l.getOrNull(i - 1); val b = l.getOrNull(i + 1); !(x.isEmpty() && (a == null || LifeText.isMedia(a)) && (b == null || LifeText.isMedia(b)) && !(picture(a) && picture(b))) }.joinToString("\n")
    }

    @Test fun anEntryIsNeverChangedByBeingOpened() {
        val r = Random(11); repeat(6_000) { val t = text(r); val d = EntryDoc(t); assertEquals(tidy(t), tidy(d.text())); val once = d.text(); assertEquals(once, EntryDoc(once).text()); d.load("$t\nmore"); assertEquals(tidy("$t\nmore"), tidy(d.text())) }
    }

    @Test fun attachingMovingAndRemovingLosesNoWords() {
        val r = Random(12)
        repeat(3_000) { n ->
            val t = text(r); val d = EntryDoc(t); val box = d.pieces.filterIsInstance<EntryDoc.Words>().let { it[r.nextInt(it.size)] }
            box.value = box.value.copy(selection = TextRange(r.nextInt(box.value.text.length + 1)))
            d.attach(listOf("![](att:new$n.jpg)", "![](att:new$n-2.jpg)"), box)
            assertEquals("attached to: $t", words(t), words(d.text())); assertEquals((media(t) + listOf("![](att:new$n.jpg)", "![](att:new$n-2.jpg)")).sorted(), media(d.text()).sorted())
            val pics = d.pieces.filterIsInstance<EntryDoc.Pictures>(); val p = pics[r.nextInt(pics.size)]; val up = r.nextBoolean()
            if (d.canMove(p, up)) { val before = d.text(); d.move(p, up); assertEquals("moved in: $before", words(before), words(d.text())); assertEquals(media(before).sorted(), media(d.text()).sorted()) }
            val left = d.pieces.filterIsInstance<EntryDoc.Pictures>().first(); val before = d.text(); d.picture(left, 0) { null }
            assertEquals("taken out of: $before", words(before), words(d.text())); assertEquals(media(before).size - 1, media(d.text()).size)
        }
    }

    @Test fun noTextBreaksTheReader() {
        val r = Random(13); val end = System.currentTimeMillis() + 15_000; var n = 0
        while (n < 12_000 && System.currentTimeMillis() < end) { val t = text(r); n++
            try { Markdown.parse(t); Markdown.inline(t); Markdown.plainText(t); Markdown.speakable(t); Markdown.texToText(t); Markdown.withMathAsText(t); Markdown.mathRanges(t); Markdown.urls(t); Markdown.tags(t); repeat(3) { Markdown.formulaAt(t, r.nextInt(t.length + 1)) }; Markdown.toggleCheck(t, r.nextInt(10))
                if (t.isNotEmpty()) { val at = r.nextInt(t.length); wholeLinks(TextFieldValue(t, TextRange(at + 1)), TextFieldValue(t.removeRange(at, at + 1), TextRange(at))) }
            } catch (e: Throwable) { throw AssertionError("\"${t.replace("\n", "\\n")}\"", e) } }
        assertTrue("only $n", n > 1_000)
    }

    @Test fun sumsAreWorkedOut() {
        assertEquals(200.0, MoneyMath.eval("120+80")!!, 0.0); assertEquals(136.5, MoneyMath.eval("3x45.50")!!, 0.0); assertEquals(14.0, MoneyMath.eval("2+3*4")!!, 0.0); assertEquals(90.0, MoneyMath.eval("100-10+")!!, 0.0); assertEquals(null, MoneyMath.eval("5/0")); assertEquals(null, MoneyMath.eval("1..2"))
        val r = Random(14); val keys = "0123456789.+-*/x, "; repeat(20_000) { val s = String(CharArray(r.nextInt(14)) { keys[r.nextInt(keys.length)] }); MoneyMath.eval(s)?.let { assertTrue("$s gave $it", it.isFinite()) } }
    }
}
