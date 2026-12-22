package app.focusproject

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.focusproject.data.TaskItem
import app.focusproject.data.TaskStatus
import app.focusproject.export.HabitExport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class HabitExportTest {
    private fun task(title: String, order: Int, notes: String = "", done: Boolean = false, minutes: Int? = null, deleted: Boolean = false) =
        TaskItem(habitId = "h", phaseId = "p", projectId = "pr", title = title, notes = notes, sortOrder = order,
            status = if (done) TaskStatus.DONE else TaskStatus.TODO, estimateMinutes = minutes, deletedAt = if (deleted) 1L else null)

    private val tasks = listOf(
        task("Chapter 2", 2, "Integration by parts.\nDo exercise 4.", minutes = 90),
        task("Chapter 1", 1, done = true),
        task("Old", 0, deleted = true),
    )

    @Test fun textListsEveryTaskInOrderWithItsDescription() {
        val d = HabitExport.doc("Mathematics", "Board exams", "Phase 1", tasks)
        val t = HabitExport.text(d)
        assertEquals("""
            Mathematics
            Board exams  ›  Phase 1
            2 tasks, 1 done

            1. [x] Chapter 1  (done)

            2. [ ] Chapter 2  (1 h 30 min)
                Integration by parts.
                Do exercise 4.
        """.trimIndent() + "\n", t)
    }

    @Test fun pdfIsWritten() {
        val ctx: Application = ApplicationProvider.getApplicationContext()
        // The JVM test runner has no PDF engine; on a phone this runs for real.
        org.junit.Assume.assumeTrue(runCatching {
            android.graphics.pdf.PdfDocument().apply { finishPage(startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(10, 10, 1).create())); close() }
        }.isSuccess)
        val many = (1..60).map { task("Task $it", it, "A description that is long enough to wrap onto a second line in the PDF. ".repeat(3)) }
        val f = HabitExport.pdf(ctx, HabitExport.doc("Russian / grammar", null, null, many))
        assertTrue(f.isFile && f.length() > 0)
        assertEquals("Russian_grammar.pdf", f.name)
    }
}
