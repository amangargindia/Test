package app.rusreader.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import app.rusreader.core.Story

/** A paragraph laid out for the width of the page. Word marks are drawn under it, so a new status never lays it out again. */
class Block(val layout: TextLayoutResult, val words: List<Span>, val lines: List<Span>) {
    /** [n]: number of the word or the sentence in the story. */
    class Span(val n: Int, val from: Int, val to: Int)
    val text: String get() = layout.layoutInput.text.text

    fun top(line: Int) = layout.getLineTop(line)
    fun bottom(line: Int) = layout.getLineBottom(line)

    /** Where a stretch of the text stands, one box per line. */
    fun boxes(s: Span): List<Rect> {
        val a = layout.getLineForOffset(s.from); val b = layout.getLineForOffset((s.to - 1).coerceAtLeast(s.from))
        return (a..b).map { l ->
            val from = maxOf(s.from, layout.getLineStart(l)); val to = minOf(s.to, layout.getLineEnd(l, true))
            Rect(layout.getBoundingBox(from).left, top(l), layout.getBoundingBox((to - 1).coerceAtLeast(from)).right, bottom(l))
        }
    }

    /** The word under a finger, with [slack] pixels around it. */
    fun at(p: Offset, slack: Float): Int? {
        val o = layout.getOffsetForPosition(p)
        return words.filter { o >= it.from - 1 && o <= it.to + 1 }.firstOrNull { w -> boxes(w).any { it.inflate(slack).let { r -> p.x in r.left..r.right } && p.y in it.top..it.bottom } }?.n
    }
}

/** A story cut into pages. Page numbers change with the letters; the place in the story is kept as a word number. */
class Book(val blocks: List<Block>, val pages: List<Page>, val gap: Float) {
    class Slice(val block: Int, val from: Int, val to: Int)
    class Page(val slices: List<Slice>, val words: IntRange)

    fun pageOf(word: Int): Int = pages.indexOfLast { !it.words.isEmpty() && it.words.first <= word }.coerceAtLeast(0)
    fun blockOf(word: Int): Int = blocks.indexOfLast { b -> b.words.isNotEmpty() && b.words.first().n <= word }.coerceAtLeast(0)
    fun textOf(p: Page): String = p.slices.joinToString("\n") { s -> val l = blocks[s.block].layout; blocks[s.block].text.substring(l.getLineStart(s.from), l.getLineEnd(s.to)).trim() }

    companion object {
        fun make(story: Story, m: TextMeasurer, title: TextStyle, body: TextStyle, width: Int, height: Int, gap: Float): Book {
            val c = Constraints(maxWidth = width.coerceAtLeast(1))
            val byLine = story.tokens.withIndex().groupBy { it.value.sentence }
            val blocks = ArrayList<Block>()
            blocks += Block(m.measure(AnnotatedString(story.title), title, constraints = c), emptyList(), emptyList())
            for (p in story.paragraphs) {
                val sb = StringBuilder(); val words = ArrayList<Block.Span>(); val lines = ArrayList<Block.Span>()
                for (i in p) {
                    if (sb.isNotEmpty()) sb.append(' ')
                    val at = sb.length; val ru = story.sentences[i].ru
                    byLine[i].orEmpty().forEach { (n, t) -> words += Block.Span(n, at + t.start, at + t.end) }
                    sb.append(ru); if (ru.isNotEmpty()) lines += Block.Span(i, at, sb.length)
                }
                if (sb.isNotEmpty()) blocks += Block(m.measure(AnnotatedString(sb.toString()), body.copy(textIndent = TextIndent(firstLine = body.fontSize * 1.2f)), constraints = c), words, lines)
            }
            return Book(blocks, cut(blocks, height.toFloat(), gap), gap)
        }

        private fun cut(blocks: List<Block>, height: Float, gap: Float): List<Page> {
            val pages = ArrayList<Page>(); var slices = ArrayList<Slice>(); var y = 0f
            fun close() {
                if (slices.isEmpty()) return
                val ns = slices.flatMap { s -> val b = blocks[s.block]; val a = b.layout.getLineStart(s.from); val z = b.layout.getLineEnd(s.to); b.words.filter { it.from in a until z }.map { it.n } }
                pages += Page(slices, if (ns.isEmpty()) IntRange.EMPTY else ns.first()..ns.last()); slices = ArrayList(); y = 0f
            }
            blocks.forEachIndexed { i, b ->
                var from = 0; val n = b.layout.lineCount
                while (from < n) {
                    if (slices.isNotEmpty()) y += if (i == 1) gap * 2 else gap
                    var to = from - 1
                    while (to + 1 < n && y + b.bottom(to + 1) - b.top(from) <= height) to++
                    // One line of a longer paragraph alone at the foot of a page looks lost.
                    if (to == from && n - from > 2 && slices.isNotEmpty()) to = from - 1
                    // Nor does the last line alone at the head of the next.
                    if (to == n - 2 && to - from >= 2) to--
                    if (to < from) { if (slices.isNotEmpty()) { close(); continue }; to = from }
                    slices += Slice(i, from, to); y += b.bottom(to) - b.top(from); from = to + 1
                    if (from < n) close()
                }
            }
            close()
            return pages
        }
    }
}
