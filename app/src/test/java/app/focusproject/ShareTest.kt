package app.focusproject

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.focusproject.data.SourceKind
import app.focusproject.notes.Attachments
import app.focusproject.notes.Markdown
import app.focusproject.share.ShareText
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ShareTest {
    @Test fun linksAndTitles() {
        val t = "Great explainer on eigenvalues https://youtu.be/abc123?t=5."
        assertEquals("https://youtu.be/abc123?t=5", ShareText.firstUrl(t))
        assertEquals("Great explainer on eigenvalues", ShareText.noteTitle("", t, null))
        assertEquals("Subject wins", ShareText.noteTitle("Subject wins", t, null))
        assertEquals("example.com", ShareText.noteTitle("", "https://www.example.com/a", null))
        assertEquals("lecture3", ShareText.noteTitle("", "", "lecture3.pdf"))
        assertEquals("Great explainer on eigenvalues", ShareText.sourceTitle("", t, "https://youtu.be/abc123?t=5"))
        assertNull(ShareText.firstUrl("no link here"))
    }

    @Test fun bodiesAndKinds() {
        assertEquals("hello\n\n![p](att:a.jpg)\n\n[doc](att:b.pdf)", ShareText.noteBody("hello", listOf("![p](att:a.jpg)", "[doc](att:b.pdf)")))
        assertEquals("old\n\nnew", ShareText.append("old\n\n", "new"))
        assertEquals("new", ShareText.append("", "new"))
        assertEquals(SourceKind.PAGE, ShareText.kindFor("artifact.html", ""))
        assertEquals(SourceKind.PDF, ShareText.kindFor("x", "application/pdf"))
        assertEquals(SourceKind.BOOK, ShareText.kindFor("novel.epub", ""))
        assertEquals(SourceKind.VIDEO, ShareText.kindFor("clip", "video/mp4"))
        assertEquals(SourceKind.OTHER, ShareText.kindFor("data.csv", "text/csv"))
    }

    @Test fun anyFileBecomesANoteAttachment() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val pdf = File(ctx.cacheDir, "Lecture 3 [slides].pdf").apply { writeBytes(byteArrayOf(37, 80, 68, 70)) }
        val i = Attachments.importAny(ctx, Uri.fromFile(pdf))
        assertFalse(i.image)
        assertTrue(i.src.startsWith("att:") && i.src.endsWith(".pdf"))
        assertEquals("Lecture 3 (slides)", i.name)
        assertTrue(Attachments.file(ctx, i.src)!!.readBytes().contentEquals(byteArrayOf(37, 80, 68, 70)))
        // In a note the line is a link the note view turns into a file card.
        val line = Attachments.markdown(i)
        assertEquals(1, Markdown.parse(line).filterIsInstance<Markdown.Paragraph>().size)
        val page = File(ctx.cacheDir, "graph.html").apply { writeText("<p>hi</p>") }
        assertTrue(Attachments.importAny(ctx, Uri.fromFile(page)).src.endsWith(".html"))
    }
}
