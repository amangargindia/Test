package app.focusproject.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em

/** Markdown that looks like what it will be while it is written. The text is never changed for it. */
object LiveText {
    private inline fun lines(t: String, each: (Int, Int) -> Unit) { var a = 0; while (a <= t.length) { val e = t.indexOf('\n', a).let { if (it < 0) t.length else it }; each(a, e); a = e + 1 } }
    private fun digits(t: String, a: Int, e: Int): Int { var i = a; while (i < e && i - a < 4 && t[i].isDigit()) i++; return if (i > a && i + 1 < e && (t[i] == '.' || t[i] == ')') && t[i + 1] == ' ') i + 1 else -1 }
    /** Where the character between the brackets of "- [ ]" is, on a line that begins at [a]; -1 when it is no such line. */
    private fun box(t: String, a: Int, e: Int): Int { var i = a; while (i < e && (t[i] == ' ' || t[i] == '\t')) i++; return if (i + 4 < e + 0 && t[i] in "-*+" && t[i + 1] == ' ' && t[i + 2] == '[' && t[i + 3] in " xX" && t[i + 4] == ']' && (i + 5 == e || t[i + 5] == ' ')) i + 3 else -1 }

    /** Every box of a checklist: where its tick is, or would be. */
    fun boxes(t: String): List<Int> { if ("[" !in t) return emptyList(); val out = ArrayList<Int>(); lines(t) { a, e -> box(t, a, e).let { if (it >= 0) out += it } }; return out }
    fun tick(t: String, at: Int): String = if (at !in t.indices) t else t.substring(0, at) + (if (t[at] == ' ') 'x' else ' ') + t.substring(at + 1)

    /** One backspace right after a box takes all of it away, not its last bracket. */
    fun wholeBox(old: TextFieldValue, new: TextFieldValue): TextFieldValue? {
        if (new.text.length != old.text.length - 1 || "[" !in old.text) return null
        val at = new.selection.end; if (at !in 0..new.text.length) return null
        val a = old.text.lastIndexOf('\n', at - 1) + 1; val e = old.text.indexOf('\n', a).let { if (it < 0) old.text.length else it }
        val b = box(old.text, a, e); if (b < 0 || at != b + 2 || old.text.getOrNull(at) != ' ' || new.text != old.text.removeRange(at, at + 1)) return null
        return TextFieldValue(old.text.removeRange(b - 3, at + 1), TextRange(b - 3))
    }

    private val sign = Regex("^(\\s*)(- \\[[ xX]] ?|[-*+] |\\d+[.)] |> ?|#{1,6} )")
    /** Gives the chosen lines a sign at their start ("- [ ] ", "- ", "1. ", "> ", "## ") in place of one they have, or takes it off when all have it. */
    fun lead(v: TextFieldValue, lead: String): TextFieldValue {
        val t = v.text; val a = if (v.selection.min == 0) 0 else t.lastIndexOf('\n', v.selection.min - 1) + 1; val b = t.indexOf('\n', v.selection.max).let { if (it < 0) t.length else it }
        val lines = t.substring(a, b).split('\n')
        fun has(l: String): Boolean { val s = sign.find(l)?.groupValues?.get(2) ?: return false; return when { lead.startsWith("- [") -> s.startsWith("- ["); lead == "- " -> s.length == 2 && s[0] in "-*+"; lead[0].isDigit() -> s[0].isDigit(); else -> s[0] == lead[0] } }
        val full = lines.filter { it.isNotBlank() }; val off = full.isNotEmpty() && full.all(::has); var n = 0
        val out = lines.map { l -> if (l.isBlank() && lines.size > 1) l else { val m = sign.find(l); val indent = m?.groupValues?.get(1) ?: l.takeWhile { it == ' ' || it == '\t' }; val rest = if (m != null) l.substring(m.value.length) else l.substring(indent.length); n++; indent + (if (off) "" else if (lead[0].isDigit()) "$n. " else lead) + rest } }
        val new = out.joinToString("\n"); val back = b - v.selection.max
        return TextFieldValue(t.substring(0, a) + new + t.substring(b), if (v.selection.collapsed) TextRange((a + new.length - back).coerceIn(a, a + new.length)) else TextRange(a, a + new.length))
    }

    data class Styled(val style: SpanStyle, val from: Int, val to: Int)
    private val BIG = listOf(1.35f, 1.22f, 1.12f, 1.05f, 1f, 1f)

    /** The looks of a text: [accent] for the signs of lists, [quiet] for signs that only shape the words. */
    fun styles(t: String, accent: Color, quiet: Color): List<Styled> {
        val out = ArrayList<Styled>(); val faint = SpanStyle(color = quiet.copy(alpha = 0.55f))
        lines(t) { a, e ->
            var i = a; while (i < e && (t[i] == ' ' || t[i] == '\t')) i++
            if (i >= e) return@lines
            when (val ch = t[i]) {
                '#' -> { var n = i; while (n < e && t[n] == '#') n++; if (n - i <= 6 && n < e && t[n] == ' ') { out += Styled(SpanStyle(fontWeight = FontWeight.Bold, fontSize = BIG[n - i - 1].em), a, e); out += Styled(faint, i, n) } }
                '>' -> { out += Styled(SpanStyle(fontStyle = FontStyle.Italic, color = quiet), i, e); out += Styled(SpanStyle(color = accent, fontWeight = FontWeight.Bold), i, i + 1) }
                '-', '*', '+' -> { val b = box(t, a, e)
                    if (b >= 0) { out += Styled(SpanStyle(color = Color.Transparent), i, b + 2); if (t[b] != ' ' && b + 2 < e) out += Styled(SpanStyle(color = quiet, textDecoration = TextDecoration.LineThrough), b + 2, e) }
                    else if (i + 1 < e && t[i + 1] == ' ') out += Styled(SpanStyle(color = accent, fontWeight = FontWeight.Black), i, i + 1) }
                else -> if (ch.isDigit()) digits(t, i, e).let { if (it > 0) out += Styled(SpanStyle(color = accent, fontWeight = FontWeight.SemiBold), i, it) }
            }
        }
        // **bold** on one line.
        var p = t.indexOf("**")
        while (p >= 0) {
            val q = t.indexOf("**", p + 2); if (q < 0) break
            val nl = t.indexOf('\n', p)
            if (q == p + 2 || nl in p until q || t[p + 2].isWhitespace()) { p = if (nl in p until q) t.indexOf("**", nl) else t.indexOf("**", p + 2); continue }
            out += Styled(SpanStyle(fontWeight = FontWeight.Bold), p + 2, q); out += Styled(faint, p, p + 2); out += Styled(faint, q, q + 2)
            p = t.indexOf("**", q + 2)
        }
        return out
    }
}
