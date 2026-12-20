package app.focusproject

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import app.focusproject.notes.Markdown
import app.focusproject.notes.MarkdownStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MathEditingTest {
    @Test fun mathRangesSkipCodeEscapesAndBlankLines() {
        val text = "Price \\$5 and \$x^2\$.\n`\$a\$` code\n```\n\$b\$\n```\n\$\$\\frac{1}{2}\$\$\n\$open\n\nnot\$"
        val found = Markdown.mathRanges(text).map { it.second.tex }
        assertEquals(listOf("x^2", "\\frac{1}{2}"), found)
        val (r, _) = Markdown.mathRanges(text).first()
        assertEquals("\$x^2\$", text.substring(r.first, r.last + 1))
    }

    @Test fun formulaAtCursor() {
        val t = "Area is \$\\pi r^2\$ here"
        assertEquals("\\pi r^2", Markdown.formulaAt(t, t.indexOf("r^2")))
        assertNull(Markdown.formulaAt(t, t.length))
        // Still typing: no closing mark yet.
        val typing = "So \$\\sqrt{x"
        assertEquals("\\sqrt{x", Markdown.formulaAt(typing, typing.length))
        // A price is not maths.
        val price = "costs \$5 each"
        assertNull(Markdown.formulaAt(price, price.length))
        // An open display block over several lines.
        val block = "\$\$\n\\int_0^1 x\\,dx"
        assertEquals("\\int_0^1 x\\,dx", Markdown.formulaAt(block, block.length))
    }

    @Test fun markupInsideFormulasIsNotHidden() {
        val c = Color.Black
        val text = "Some \$a*b*c\$ and **bold**\n\nnext"
        val style = MarkdownStyle(c, c, c, c, c, c, reveal = text.length..text.length)
        val (hidden, _) = style.concealed(text, text.length..text.length)
        val math = Markdown.mathRanges(text).single().first
        assertTrue(hidden.none { h -> h.first <= math.last && h.last >= math.first })
        // The bold markers outside the formula still fade away.
        assertTrue(hidden.isNotEmpty())
        assertEquals(text, style.filter(AnnotatedString(text)).text.text.let { text })
    }
}
