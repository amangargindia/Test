package app.focusproject.export

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import app.focusproject.data.Habit
import app.focusproject.data.TaskItem
import app.focusproject.data.TaskStatus
import java.io.File

/** Plain-text and PDF export of one habit with all its tasks and their descriptions. */
object HabitExport {
    fun text(habit: Habit, tasks: List<TaskItem>): String {
        val list = tasks.filter { it.deletedAt == null }.sortedBy { it.sortOrder }
        val sb = StringBuilder()
        sb.append(habit.name.trim()).append('\n')
        sb.append("${list.size} task${if (list.size == 1) "" else "s"}, ${list.count { it.status == TaskStatus.DONE }} done\n")
        list.forEachIndexed { i, t ->
            sb.append('\n').append("${i + 1}. ").append(t.title.trim())
            if (t.status == TaskStatus.DONE) sb.append(" [done]")
            t.estimateMinutes?.let { sb.append(" (").append(it).append(" min)") }
            sb.append('\n')
            if (t.notes.isNotBlank()) t.notes.trim().lines().forEach { sb.append("   ").append(it).append('\n') }
        }
        return sb.toString().trimEnd() + "\n"
    }

    /** Writes the text as an A4 PDF in the cache folder and returns the file. */
    fun pdf(context: Context, habit: Habit, text: String): File {
        val w = 595; val h = 842; val margin = 48
        val body = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f; color = 0xFF111111.toInt() }
        val title = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f; typeface = Typeface.DEFAULT_BOLD; color = 0xFF111111.toInt() }
        val width = w - 2 * margin
        val lines = text.lines()
        val doc = PdfDocument()
        var pageNo = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, pageNo).create())
        var y = margin.toFloat()
        fun draw(s: String, paint: TextPaint, gap: Float) {
            val layout = StaticLayout.Builder.obtain(s.ifEmpty { " " }, 0, s.ifEmpty { " " }.length, paint, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
            // Draw in page-sized slices so a paragraph taller than one page is split, not clipped.
            val pageH = (h - 2 * margin).toFloat()
            var offset = 0f
            while (true) {
                if (y >= h - margin) {
                    doc.finishPage(page); pageNo++
                    page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, pageNo).create()); y = margin.toFloat()
                }
                val room = h - margin - y
                val remaining = layout.height - offset
                // A paragraph that fits on a fresh page moves there whole; a longer one is split.
                if (remaining > room && y > margin && remaining <= pageH) { y = h.toFloat(); continue }
                val slice = minOf(room, remaining)
                page.canvas.save()
                page.canvas.clipRect(margin.toFloat(), y, (margin + width).toFloat(), y + slice)
                page.canvas.translate(margin.toFloat(), y - offset); layout.draw(page.canvas); page.canvas.restore()
                offset += slice; y += slice
                if (offset >= layout.height) break
            }
            y += gap
        }
        lines.forEachIndexed { i, l -> if (i == 0) draw(l, title, 8f) else draw(l, body, 2f) }
        doc.finishPage(page)
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val name = habit.name.replace(Regex("[^A-Za-z0-9]+"), "_").trim('_').ifBlank { "habit" }
        val f = File(dir, "$name.pdf")
        f.outputStream().use { doc.writeTo(it) }
        doc.close()
        return f
    }
}
