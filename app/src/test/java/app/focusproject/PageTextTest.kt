package app.focusproject

import app.focusproject.study.CardKind
import app.focusproject.study.CardWriter
import app.focusproject.study.PageText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageTextTest {
    @Test fun visibleTextWithoutStylesOrTags() {
        val html = "<html><head><style>p{color:red}</style><script>var x=1</script></head><body><h1>Metric units</h1>" +
            "<p>1 km = 1000 m &amp; 1 m = 100 cm.</p>" + "<p>${"More words here. ".repeat(30)}</p></body></html>"
        val t = PageText.extract(html)
        assertTrue(t.startsWith("Metric units\n1 km = 1000 m & 1 m = 100 cm."))
        assertFalse("color:red" in t)
        assertFalse("var x" in t) // enough visible text: scripts are left out
    }

    @Test fun scriptOnlyArtifactKeepsItsScript() {
        val html = "<div id=\"root\"></div><script>const units = ['mm','cm','dm','m','dam','hm','km'];</script>"
        val t = PageText.extract(html)
        assertTrue("'dam','hm','km'" in t)
    }

    @Test fun severalPagesShareTheLimit() {
        val c = PageText.combine(listOf("A" to "x".repeat(100), "B" to "y".repeat(100)), limit = 100)!!
        assertEquals(2, Regex("--- [AB] ---").findAll(c).count())
        assertEquals(50, c.count { it == 'x' })
    }

    @Test fun explainAsksForAsManyCardsAsRequestedAndUsesMaterial() {
        assertTrue("at most 15" in CardWriter.explainPrompt(CardKind.CONCEPT))
        assertFalse("exactly one" in CardWriter.explainPrompt(CardKind.CONCEPT))
        val u = CardWriter.explainUserPrompt("", "Units", "mm to km table")
        assertTrue("Attached material:\nmm to km table" in u)
        assertTrue("attached material" in u)
    }
}
