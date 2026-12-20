package app.focusproject.notes

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em

/**
 * Live preview while writing: the Markdown stays as typed (so the cursor never jumps), but headings
 * grow, bold is bold, links and tags are coloured and the markup characters fade. Matches of
 * [find] are highlighted too.
 */
class MarkdownStyle(
    private val primary: Color,
    private val secondary: Color,
    private val tertiary: Color,
    private val faint: Color,
    private val codeBackground: Color,
    private val highlight: Color,
    private val find: String = "",
    /** Lines (by character range) where the markup stays visible: the ones being edited. Null shows all markup. */
    private val reveal: IntRange? = null,
) : VisualTransformation {

    override fun filter(text: AnnotatedString): TransformedText {
        val styled = style(text.text)
        if (reveal == null) return TransformedText(styled, OffsetMapping.Identity)
        val (hidden, bullets) = concealed(text.text, reveal)
        if (hidden.isEmpty() && bullets.isEmpty()) return TransformedText(styled, OffsetMapping.Identity)
        val b = AnnotatedString.Builder()
        var at = 0
        fun copy(to: Int) {
            var i = at
            while (i < to) {
                if (i in bullets) { b.append(styled.subSequence(i, i + 1).let { AnnotatedString("\u2022", it.spanStyles) }); i++ }
                else { val next = bullets.filter { it in (i + 1) until to }.minOrNull() ?: to; b.append(styled.subSequence(i, next)); i = next }
            }
        }
        for (r in hidden) { copy(r.first); at = r.last + 1 }
        copy(text.length)
        return TransformedText(b.toAnnotatedString(), Concealed(hidden, text.length))
    }

    /** Maps cursor positions between the full text and the text with markup taken out. */
    class Concealed(private val hidden: List<IntRange>, private val length: Int) : OffsetMapping {
        private val removed = hidden.sumOf { it.last - it.first + 1 }
        override fun originalToTransformed(offset: Int): Int {
            var sub = 0
            for (r in hidden) { if (offset <= r.first) break; sub += minOf(offset, r.last + 1) - r.first }
            return (offset - sub).coerceIn(0, length - removed)
        }
        override fun transformedToOriginal(offset: Int): Int {
            var o = offset
            for (r in hidden) { if (r.first < o) o += r.last - r.first + 1 else break }
            return o.coerceIn(0, length)
        }
    }

    /**
     * What to take out on lines outside [reveal] (heading and quote marks, the `**`, `*`, `~~`, `==`
     * and backticks around words, `[[ ]]`, and a link's address), and where a list dash becomes a dot.
     */
    fun concealed(s: String, reveal: IntRange): Pair<List<IntRange>, Set<Int>> {
        val out = mutableListOf<IntRange>()
        val bullets = mutableSetOf<Int>()
        var lineStart = 0
        var inCode = false
        for (line in s.split('\n')) {
            val end = lineStart + line.length
            val t = line.trimStart()
            val open = reveal.first <= end && reveal.last >= lineStart
            when {
                t.startsWith("```") -> inCode = !inCode
                inCode || open || image.matches(line) -> {}
                else -> {
                    heading.find(line)?.let { m -> out += lineStart until lineStart + m.groupValues[1].length + 1 }
                    quote.find(line)?.let { m -> out += lineStart + m.range.first..lineStart + m.range.last }
                    plainBullet.find(line)?.let { m -> bullets += lineStart + m.groups[1]!!.range.first }
                    fun pair(re: Regex, mark: Int) = re.findAll(line).forEach { m ->
                        out += lineStart + m.range.first until lineStart + m.range.first + mark
                        out += lineStart + m.range.last + 1 - mark..lineStart + m.range.last
                    }
                    pair(bold, 2); pair(italic, 1); pair(strike, 2); pair(mark, 2); pair(code, 1); pair(noteLink, 2)
                    mdLink.findAll(line).forEach { m ->
                        out += lineStart + m.range.first until lineStart + m.range.first + 1
                        out += lineStart + m.groups[1]!!.range.last + 1..lineStart + m.range.last
                    }
                }
            }
            lineStart = end + 1
        }
        // Nothing inside a formula is hidden: `*` and `_` there are maths, not emphasis.
        val maths = Markdown.mathRanges(s).map { it.first }
        // Sort and merge, so overlapping marks (a link inside bold) never count twice.
        val merged = mutableListOf<IntRange>()
        for (r in out.filter { r -> !r.isEmpty() && maths.none { m -> r.first <= m.last && m.first <= r.last } }.sortedBy { it.first }) {
            val last = merged.lastOrNull()
            if (last != null && r.first <= last.last + 1) merged[merged.size - 1] = last.first..maxOf(last.last, r.last) else merged += r
        }
        return merged to bullets.filter { b -> merged.none { b in it } }.toSet()
    }

    fun style(s: String): AnnotatedString {
        val b = AnnotatedString.Builder(s)
        fun span(style: SpanStyle, from: Int, to: Int) { if (from < to && to <= s.length) b.addStyle(style, from, to) }
        val fade = SpanStyle(color = faint)
        var lineStart = 0
        var inCode = false
        for (line in s.split('\n')) {
            val end = lineStart + line.length
            val t = line.trimStart()
            when {
                t.startsWith("```") -> { inCode = !inCode; span(fade, lineStart, end) }
                inCode -> span(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground), lineStart, end)
                else -> {
                    heading.find(line)?.let { m ->
                        val level = m.groupValues[1].length
                        span(SpanStyle(fontWeight = FontWeight.Bold, fontSize = (if (level == 1) 1.5 else if (level == 2) 1.3 else 1.12).em), lineStart, end)
                        span(fade, lineStart, lineStart + m.groupValues[1].length + 1)
                    }
                    listMark.find(line)?.let { m -> span(SpanStyle(color = primary, fontWeight = FontWeight.Bold), lineStart + m.range.first, lineStart + m.range.last + 1) }
                    if (t.startsWith(">")) span(SpanStyle(fontStyle = FontStyle.Italic, color = faint), lineStart, end)
                    if (image.matches(line)) span(SpanStyle(color = secondary, fontSize = 0.85.em), lineStart, end)
                    inline(line, lineStart, ::span)
                }
            }
            lineStart = end + 1
        }
        // Formulas are tinted so they stand out from the words; the preview under the editor draws them.
        Markdown.mathRanges(s).forEach { (r, _) ->
            span(SpanStyle(color = tertiary, background = codeBackground, fontStyle = FontStyle.Normal, fontWeight = FontWeight.Normal), r.first, r.last + 1)
        }
        if (find.isNotBlank()) {
            var i = s.indexOf(find, ignoreCase = true)
            while (i >= 0) { span(SpanStyle(background = highlight), i, i + find.length); i = s.indexOf(find, i + find.length, ignoreCase = true) }
        }
        return b.toAnnotatedString()
    }

    private fun inline(line: String, off: Int, span: (SpanStyle, Int, Int) -> Unit) {
        val fade = SpanStyle(color = faint)
        fun pair(re: Regex, style: SpanStyle, mark: Int) = re.findAll(line).forEach { m ->
            span(style, off + m.range.first, off + m.range.last + 1)
            span(fade, off + m.range.first, off + m.range.first + mark); span(fade, off + m.range.last + 1 - mark, off + m.range.last + 1)
        }
        pair(bold, SpanStyle(fontWeight = FontWeight.Bold), 2)
        pair(italic, SpanStyle(fontStyle = FontStyle.Italic), 1)
        pair(strike, SpanStyle(textDecoration = TextDecoration.LineThrough), 2)
        pair(mark, SpanStyle(background = highlight), 2)
        pair(code, SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground), 1)
        pair(noteLink, SpanStyle(color = tertiary, fontWeight = FontWeight.Medium), 2)
        link.findAll(line).forEach { m -> span(SpanStyle(color = primary, textDecoration = TextDecoration.Underline), off + m.range.first, off + m.range.last + 1) }
        tag.findAll(line).forEach { m -> span(SpanStyle(color = secondary), off + m.range.first, off + m.range.last + 1) }
    }

    companion object {
        private val heading = Regex("^(#{1,6})\\s")
        private val listMark = Regex("^\\s*(?:[-*+](?: \\[[ xX]])?|\\d+[.)])(?=\\s)")
        private val image = Regex("^\\s*!\\[[^\\]]*]\\([^)]*\\)\\s*$")
        private val bold = Regex("\\*\\*[^*\\n]+\\*\\*|__[^_\\n]+__")
        private val italic = Regex("(?<![*\\w])\\*[^*\\s][^*\\n]*\\*(?!\\*)")
        private val strike = Regex("~~[^~\\n]+~~")
        private val mark = Regex("==[^=\\n]+==")
        private val code = Regex("`[^`\\n]+`")
        private val noteLink = Regex("\\[\\[[^\\]\\n]+]]")
        private val link = Regex("(?<!!)\\[[^\\]\\n]+]\\([^)\\n]+\\)|https?://\\S+")
        private val tag = Regex("(?<![\\w#])#[A-Za-z][\\w-]*")
        private val quote = Regex("^\\s*> ?")
        private val plainBullet = Regex("^\\s*([-*+])\\s(?!\\[[ xX]])")
        private val mdLink = Regex("(?<!!)\\[([^\\]\\n]+)]\\([^)\\n]+\\)")
    }
}

/** Helpers for typing `[[` links to other notes. */
object NoteLinks {
    /** The title typed so far after an unclosed `[[` just before [cursor], or null when not inside one. */
    fun query(text: String, cursor: Int): String? {
        val before = text.substring(0, cursor.coerceIn(0, text.length))
        val open = before.lastIndexOf("[[")
        if (open < 0) return null
        val typed = before.substring(open + 2)
        if ("]]" in typed || '\n' in typed || typed.length > 60) return null
        return typed
    }

    /** Titles that match what was typed: starts-with first, then contains. */
    fun suggest(query: String, titles: List<String>, limit: Int = 6): List<String> {
        val q = query.trim()
        val distinct = titles.filter { it.isNotBlank() }.distinct()
        if (q.isEmpty()) return distinct.take(limit)
        return (distinct.filter { it.startsWith(q, true) } + distinct.filter { !it.startsWith(q, true) && it.contains(q, true) }).take(limit)
    }

    /** Completes the link at [cursor] with [title]. Returns the new text and cursor. */
    fun complete(text: String, cursor: Int, title: String): Pair<String, Int> {
        val c = cursor.coerceIn(0, text.length)
        val open = text.lastIndexOf("[[", c - 1).takeIf { it >= 0 } ?: return text to c
        // Text right after the cursor that already closes the link is replaced too.
        val after = text.substring(c)
        val closing = if (after.startsWith("]]")) 2 else 0
        val out = text.substring(0, open) + "[[" + title + "]]" + after.substring(closing)
        return out to (open + title.length + 4)
    }
}

/** Keeps a list going when Enter is pressed: `- `, `* `, `1. `, `- [ ] ` and `> ` carry over to the next line. */
object ListContinue {
    private val marker = Regex("^(\\s*)(?:([-*+])\\s+(?:\\[[ xX]]\\s+)?|(\\d+)([.)])\\s+|(>)\\s?)")

    /**
     * [old] is the text before the keystroke and [new] the text after it. When a single line break was typed at the end of
     * a list line, returns the text with the next marker in place (or, on an empty item, with the marker removed so the
     * list ends). Otherwise null, and [new] is used unchanged.
     */
    fun apply(old: TextFieldValue, new: TextFieldValue): TextFieldValue? {
        if (!new.selection.collapsed || new.text.length != old.text.length + 1) return null
        val at = new.selection.start - 1
        if (at < 0 || new.text[at] != '\n' || new.text.removeRange(at, at + 1) != old.text) return null
        val lineStart = new.text.lastIndexOf('\n', at - 1).let { it + 1 }
        val line = new.text.substring(lineStart, at)
        val m = marker.find(line) ?: return null
        val content = line.substring(m.value.length)
        if (content.isBlank()) {
            // An empty item: Enter again ends the list.
            val t = new.text.removeRange(lineStart, at + 1)
            return TextFieldValue(t, TextRange(lineStart))
        }
        val next = when {
            m.groups[5] != null -> "> "
            m.groups[3] != null -> "${m.groupValues[1]}${m.groupValues[3].toInt() + 1}${m.groupValues[4]} "
            else -> {
                val box = if (Regex("^\\s*[-*+]\\s+\\[[ xX]]\\s").containsMatchIn(line)) "[ ] " else ""
                "${m.groupValues[1]}${m.groupValues[2]} $box"
            }
        }
        val t = new.text.substring(0, new.selection.start) + next + new.text.substring(new.selection.start)
        return TextFieldValue(t, TextRange(new.selection.start + next.length))
    }
}
