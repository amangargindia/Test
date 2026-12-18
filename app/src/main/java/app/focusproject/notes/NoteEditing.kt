package app.focusproject.notes

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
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
) : VisualTransformation {

    override fun filter(text: AnnotatedString): TransformedText = TransformedText(style(text.text), OffsetMapping.Identity)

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
