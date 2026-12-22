package app.focusproject.export

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import app.focusproject.data.TaskItem
import app.focusproject.data.TaskStatus
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * One habit with all its tasks and their descriptions, as plain text to copy or as a PDF to share.
 * Tasks keep their order from the Plan; finished ones are marked.
 */
object HabitExport {
    data class Item(val number: Int, val title: String, val done: Boolean, val minutes: Int?, val due: Long?, val description: String,
                    val subtasks: List<Pair<String, Boolean>> = emptyList())
    data class Doc(val habit: String, val where: String, val items: List<Item>) {
        val done get() = items.count { it.done }
    }

    fun doc(habit: String, project: String?, phase: String?, tasks: List<TaskItem>,
            subtasks: Map<String, List<app.focusproject.data.Subtask>> = emptyMap()): Doc {
        val list = tasks.filter { it.deletedAt == null }.sortedWith(compareBy({ it.sortOrder }, { it.createdAt }))
        return Doc(habit.trim(), listOfNotNull(project?.trim()?.ifBlank { null }, phase?.trim()?.ifBlank { null }).joinToString("  ›  "),
            list.mapIndexed { i, t -> Item(i + 1, t.title.trim(), t.status == TaskStatus.DONE, t.estimateMinutes, t.dueDate, t.notes.trim(),
                subtasks[t.id].orEmpty().filter { it.deletedAt == null }.sortedBy { it.sortOrder }.map { it.title.trim() to it.done }) })
    }

    /** The same document without completed tasks, descriptions or subtasks, as chosen; tasks are numbered again. */
    fun filter(d: Doc, done: Boolean = true, descriptions: Boolean = true, subtasks: Boolean = true): Doc =
        d.copy(items = d.items.filter { done || !it.done }.mapIndexed { i, it ->
            it.copy(number = i + 1, description = if (descriptions) it.description else "", subtasks = if (subtasks) it.subtasks else emptyList())
        })

    private val dateFmt get() = SimpleDateFormat("d MMM yyyy", Locale.getDefault())

    private fun details(i: Item): String = listOfNotNull(
        if (i.done) "done" else null,
        i.minutes?.let { if (it >= 60) "${it / 60} h${if (it % 60 > 0) " ${it % 60} min" else ""}" else "$it min" },
        i.due?.let { "due " + dateFmt.format(Date(it)) },
    ).joinToString(", ")

    private fun summary(d: Doc) = "${d.items.size} task${if (d.items.size == 1) "" else "s"}, ${d.done} done"

    /** Plain text: title, where it sits, then numbered tasks with their descriptions indented. */
    fun text(d: Doc): String = buildString {
        append(d.habit).append('\n')
        if (d.where.isNotEmpty()) append(d.where).append('\n')
        append(summary(d)).append('\n')
        for (i in d.items) {
            append('\n').append(i.number).append(". ").append(if (i.done) "[x] " else "[ ] ").append(i.title)
            details(i).takeIf { it.isNotEmpty() }?.let { append("  (").append(it).append(')') }
            append('\n')
            if (i.description.isNotEmpty()) i.description.lines().forEach { append("    ").append(it).append('\n') }
            i.subtasks.forEach { (t, done) -> append("    ").append(if (done) "[x] " else "[ ] ").append(t).append('\n') }
        }
    }.trimEnd() + "\n"

    /** An A4 PDF in the app's cache folder, ready to share. */
    fun pdf(context: Context, d: Doc): File {
        val w = 595; val h = 842; val margin = 50f
        val width = (w - 2 * margin).toInt()
        fun paint(size: Float, bold: Boolean = false, color: Int = 0xFF1A1A1A.toInt()) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size; this.color = color; if (bold) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titleP = paint(22f, bold = true)
        val subP = paint(11f, color = 0xFF5F5F5F.toInt())
        val taskP = paint(12.5f, bold = true)
        val doneP = paint(12.5f, bold = true, color = 0xFF7A7A7A.toInt())
        val metaP = paint(10f, color = 0xFF6F6F6F.toInt())
        val bodyP = paint(11f, color = 0xFF2E2E2E.toInt())
        val footP = paint(9f, color = 0xFF8A8A8A.toInt())

        val pdf = PdfDocument()
        var n = 0
        var page: PdfDocument.Page? = null
        var y = 0f
        fun newPage() {
            page?.let { finish(pdf, it, n, d.habit, footP, w, h, margin) }
            n++
            page = pdf.startPage(PdfDocument.PageInfo.Builder(w, h, n).create())
            y = margin
        }
        fun layout(s: String, p: TextPaint, indent: Float = 0f) =
            StaticLayout.Builder.obtain(s, 0, s.length, p, (width - indent).toInt()).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
        fun draw(l: StaticLayout, indent: Float = 0f, after: Float = 0f) {
            if (y + l.height > h - margin - 20 && y > margin) newPage()
            val c = page!!.canvas
            c.save(); c.translate(margin + indent, y); l.draw(c); c.restore()
            y += l.height + after
        }

        newPage()
        draw(layout(d.habit, titleP), after = 4f)
        if (d.where.isNotEmpty()) draw(layout(d.where, subP), after = 2f)
        draw(layout(summary(d), subP), after = 14f)
        page!!.canvas.drawLine(margin, y - 7f, w - margin, y - 7f, Paint().apply { color = 0xFFDDDDDD.toInt(); strokeWidth = 1f })
        for (i in d.items) {
            val head = layout("${i.number}.  ${i.title}", if (i.done) doneP else taskP)
            val meta = details(i).takeIf { it.isNotEmpty() }?.let { layout(it, metaP, 18f) }
            // Keep a task's title with the start of its description.
            if (y + head.height + (meta?.height ?: 0) + 30 > h - margin - 20 && y > margin + 40) newPage()
            draw(head, after = 2f)
            meta?.let { draw(it, 18f, 2f) }
            if (i.description.isNotEmpty()) i.description.split(Regex("\n\\s*\n")).forEach { para ->
                draw(layout(para.trim(), bodyP, 18f), 18f, 4f)
            }
            i.subtasks.forEach { (t, done) -> draw(layout((if (done) "\u2611  " else "\u2610  ") + t, bodyP, 30f), 30f, 2f) }
            y += 10f
        }
        page?.let { finish(pdf, it, n, d.habit, footP, w, h, margin) }
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 86_400_000L) it.delete() }
        val name = d.habit.replace(Regex("[^\\p{L}\\p{N}]+"), "_").trim('_').ifBlank { "habit" }.take(60)
        val f = File(dir, "$name.pdf")
        f.outputStream().use { pdf.writeTo(it) }
        pdf.close()
        return f
    }

    private fun finish(pdf: PdfDocument, page: PdfDocument.Page, n: Int, habit: String, p: TextPaint, w: Int, h: Int, margin: Float) {
        val label = "$habit  ·  page $n"
        page.canvas.drawText(label, w - margin - p.measureText(label), h - margin / 2, p)
        pdf.finishPage(page)
    }
}
