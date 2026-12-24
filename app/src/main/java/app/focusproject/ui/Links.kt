package app.focusproject.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import app.focusproject.data.LifeItem
import app.focusproject.life.LifeLinks
import app.focusproject.life.LifePeople
import app.focusproject.life.LifeText

/** Opens `focus:` and `person:` links inside the app and everything else as before. */
@Composable
fun AppLinks(vm: AppViewModel, content: @Composable () -> Unit) {
    val outer = LocalUriHandler.current
    val own = remember(outer, vm) { object : UriHandler { override fun openUri(uri: String) { if (!vm.openLink(uri)) outer.openUri(uri) } } }
    CompositionLocalProvider(LocalUriHandler provides own, content = content)
}

/**
 * How a text looks while it is being written: @names in colour, and a link as its name only, with the address behind it
 * hidden. With [live] Markdown looks like what it will be. The text itself is not changed.
 */
class WritingLook(private val people: List<LifeItem>, private val known: Color, private val unknown: Color, private val marks: List<IntRange> = emptyList(), private val mark: Color = Color.Unspecified, private val live: Color? = null, private val quiet: Color = Color.Unspecified) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val links = if ("](focus:" in text.text) LifeText.link.findAll(text.text).toList() else emptyList()
        // Pieces of the text that stay, in order: what is between links, and the names of the links.
        class Piece(val from: Int, val to: Int, val at: Int, val rawEnd: Int)
        val pieces = mutableListOf<Piece>(); val out = AnnotatedString.Builder(); var i = 0; var n = 0
        fun keep(a: Int, b: Int, rawEnd: Int = b, style: SpanStyle? = null) { pieces += Piece(a, b, n, rawEnd); out.append(text.subSequence(a, b)); style?.let { out.addStyle(it, n, n + b - a) }; n += b - a }
        links.forEach { m -> if (m.range.first > i) keep(i, m.range.first); keep(m.range.first + 1, m.range.first + 1 + m.groupValues[1].length, m.range.last + 1, SpanStyle(color = known, fontWeight = FontWeight.SemiBold, background = known.copy(alpha = 0.12f))); i = m.range.last + 1 }
        if (i < text.length || pieces.isEmpty()) keep(i, text.length)
        // Headings, lists and bold words look like themselves while they are written; the signs stay, but step back.
        live?.let { c -> LiveText.styles(out.toAnnotatedString().text, c, quiet).forEach { (s, a, b) -> out.addStyle(s, a, b) } }
        val total = n
        val map = if (links.isEmpty()) OffsetMapping.Identity else object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int { val p = pieces.lastOrNull { offset >= it.from } ?: return 0; return (p.at + (offset.coerceAtMost(p.to) - p.from)).coerceIn(0, total) }
            // The end of a link's name is the end of the whole link, so typing after it stays outside.
            override fun transformedToOriginal(offset: Int): Int { val p = pieces.lastOrNull { offset > it.at } ?: pieces.first(); val o = p.from + (offset - p.at); return if (o >= p.to) p.rawEnd.coerceAtMost(text.length) else if (offset == 0) 0 else o }
        }
        LifePeople.find(text.text, people).forEach { m ->
            val a = map.originalToTransformed(m.start); val b = map.originalToTransformed(m.end)
            if (b > a) out.addStyle(SpanStyle(color = if (m.person != null) known else unknown, fontWeight = if (m.person != null) FontWeight.SemiBold else null), a, b)
        }
        marks.forEach { r -> if (r.last < text.length) { val a = map.originalToTransformed(r.first); val b = map.originalToTransformed(r.last + 1); if (b > a) out.addStyle(SpanStyle(background = mark), a, b) } }
        return TransformedText(out.toAnnotatedString(), map)
    }
    override fun equals(other: Any?) = other is WritingLook && other.people === people && other.known == known && other.marks == marks && other.live == live
    override fun hashCode() = people.size * 31 + marks.hashCode()
}

/** One backspace at the end of a link takes away the whole link, not its last bracket. */
fun wholeLinks(old: TextFieldValue, new: TextFieldValue): TextFieldValue {
    if ("](focus:" !in old.text || new.text.length != old.text.length - 1) return new
    val at = new.selection.end
    if (at !in 0..new.text.length || old.text.substring(0, at) != new.text.substring(0, at)) return new
    val hit = LifeText.link.findAll(old.text).firstOrNull { it.range.last == at } ?: return new
    return TextFieldValue(old.text.removeRange(hit.range), TextRange(hit.range.first))
}

/** Puts a link where "@que" was typed. */
fun putLink(value: TextFieldValue, typing: LifePeople.Typing, t: LifeLinks.Target): TextFieldValue {
    val end = value.selection.end.coerceIn(typing.at + 1, value.text.length); val rest = value.text.substring(end)
    val head = value.text.substring(0, typing.at) + LifeText.linkTo(t.kind, t.id, t.name) + if (rest.startsWith(" ") || rest.startsWith("\n")) "" else " "
    return TextFieldValue(head + rest, TextRange(head.length + if (rest.startsWith(" ")) 1 else 0))
}
