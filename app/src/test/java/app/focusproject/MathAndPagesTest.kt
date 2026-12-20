package app.focusproject

import android.app.Application
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.focusproject.data.Source
import app.focusproject.data.SourceKind
import app.focusproject.notes.Markdown
import app.focusproject.ui.HtmlViewerActivity
import app.focusproject.ui.MathRender
import app.focusproject.ui.screens.SourceFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MathAndPagesTest {
    private fun maths(text: String) = Markdown.inline(text).filterIsInstance<Markdown.Math>()

    @Test fun inlineMathInDollarsAndParentheses() {
        assertEquals(listOf(Markdown.Math("x^2 + y_1")), maths("so \$x^2 + y_1\$ holds"))
        assertEquals(listOf(Markdown.Math("\\frac{a}{b}")), maths("a fraction \\(\\frac{a}{b}\\) here"))
        // Display marks inside a sentence are drawn at text size, as part of it.
        assertEquals(listOf(Markdown.Math("E=mc^2", display = false)), maths("big \$\$E=mc^2\$\$ one"))
        // Underscores and stars inside maths are not italics.
        val spans = Markdown.inline("\$a_1 * b_2\$")
        assertEquals(1, spans.size); assertTrue(spans[0] is Markdown.Math)
    }

    @Test fun pricesAndEscapesStayText() {
        assertTrue(maths("it costs \$5 and \$10 now").isEmpty())
        assertTrue(maths("between \$ 3 and 4 \$").isEmpty())
        assertTrue(maths("a \\\$ sign and \\\$ another").isEmpty())
        assertEquals("a \$ sign", (Markdown.inline("a \\\$ sign").single() as Markdown.Plain).text)
    }

    @Test fun displayBlocksOnOneOrManyLines() {
        val b = Markdown.parse("Intro\n\$\$\n\\int_0^1 x\\,dx\n= \\frac12\n\$\$\nAfter")
        val m = b.filterIsInstance<Markdown.MathBlock>().single()
        assertEquals("\\int_0^1 x\\,dx\n= \\frac12", m.tex)
        assertEquals("After", (b.last() as Markdown.Paragraph).text)
        assertEquals("a+b", Markdown.parse("\$\$a+b\$\$").filterIsInstance<Markdown.MathBlock>().single().tex)
        assertEquals("c", Markdown.parse("\\[ c \\]").filterIsInstance<Markdown.MathBlock>().single().tex)
        // An unclosed block stays a paragraph rather than swallowing the note.
        assertTrue(Markdown.parse("\$\$ open\nmore text").none { it is Markdown.MathBlock })
    }

    @Test fun formulasDrawAndBadLatexFallsBack() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val d = MathRender.drawable(ctx, "\\frac{a}{b} + \\sqrt{x}", 40f, 0xFF000000.toInt(), display = false)
        assertNotNull(d); assertTrue(d!!.intrinsicWidth > 0 && d.intrinsicHeight > 0)
        assertNull(MathRender.drawable(ctx, "\\nosuchcommand{a}", 40f, 0xFF000000.toInt(), display = false))
    }

    @Test fun viewerOnlyShowsTheAppsOwnFolders() {
        assertEquals("https://appassets.androidplatform.net/sources/a.html", HtmlViewerActivity.urlFor("sources/a.html"))
        assertNotNull(HtmlViewerActivity.urlFor("attachments/b.html"))
        assertNull(HtmlViewerActivity.urlFor("databases/focus.db"))
        assertNull(HtmlViewerActivity.urlFor("sources/../shared_prefs/x.xml"))
        assertNull(HtmlViewerActivity.urlFor("sources/"))
        assertTrue(HtmlViewerActivity.isHtml("Artifact.HTML"))
        assertTrue(HtmlViewerActivity.isHtml("x.bin", "text/html"))
        assertFalse(HtmlViewerActivity.isHtml("notes.pdf", "application/pdf"))
        assertEquals("HTML page", SourceKind.label(SourceKind.PAGE))
        assertTrue(SourceFiles.isPage(Source(projectId = "p", title = "t", kind = SourceKind.PAGE, file = "id.html", mime = "text/html")))
        assertFalse(SourceFiles.isPage(Source(projectId = "p", title = "t", url = "https://example.com/a.html")))
    }

    @Test fun viewerOpensAPage() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        File(ctx.filesDir, "sources").apply { mkdirs() }.resolve("p.html").writeText("<html><head><title>Hi</title></head><body>Hi</body></html>")
        ActivityScenario.launch<HtmlViewerActivity>(HtmlViewerActivity.intent(ctx, "sources/p.html", "Page")).use { s ->
            s.onActivity { a -> assertFalse(a.isFinishing) }
        }
        ActivityScenario.launch<HtmlViewerActivity>(HtmlViewerActivity.intent(ctx, "databases/x", "Bad")).use { s ->
            assertEquals(androidx.lifecycle.Lifecycle.State.DESTROYED, s.state)
        }
    }
}
