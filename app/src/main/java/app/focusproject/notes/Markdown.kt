package app.focusproject.notes

/**
 * A small Markdown parser for notes and flashcards. Notes are stored as plain Markdown text,
 * so they stay searchable and readable by any tool or AI; this only decides how they look.
 *
 * Supported: headings, paragraphs, bullet and numbered lists, task checkboxes, quotes, fenced
 * code, horizontal rules, tables, and inline bold, italic, strikethrough, highlight, code,
 * links, bare URLs, [[note links]] and #tags.
 */
object Markdown {
    sealed interface Block { val line: Int }
    data class Heading(override val line: Int, val level: Int, val text: String) : Block
    data class Paragraph(override val line: Int, val text: String) : Block
    data class Bullet(override val line: Int, val indent: Int, val text: String, val number: Int?) : Block
    data class Check(override val line: Int, val indent: Int, val text: String, val checked: Boolean) : Block
    data class Quote(override val line: Int, val text: String) : Block
    data class Code(override val line: Int, val lang: String, val text: String) : Block
    /** [aligns] per column: "left", "center", "right" or null, from the rule line (`:--`, `:-:`, `--:`). */
    data class Table(override val line: Int, val header: List<String>, val rows: List<List<String>>,
                     val aligns: List<String?> = emptyList()) : Block
    data class Rule(override val line: Int) : Block
    /** A picture on its own line: `![alt](src)`. */
    data class Image(override val line: Int, val alt: String, val src: String) : Block
    /** Display maths: `$$ ... $$` or `\[ ... \]`, on one line or several. */
    data class MathBlock(override val line: Int, val tex: String) : Block
    data class Blank(override val line: Int) : Block

    private val heading = Regex("^(#{1,6})\\s+(.*)$")
    private val check = Regex("^(\\s*)[-*+]\\s+\\[([ xX])]\\s+(.*)$")
    private val bullet = Regex("^(\\s*)[-*+]\\s+(.*)$")
    private val numbered = Regex("^(\\s*)(\\d+)[.)]\\s+(.*)$")
    private val rule = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")
    private val image = Regex("^\\s*!\\[([^\\]]*)]\\(([^)\\s]+)\\)\\s*$")
    private val tableSep = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$")

    fun parse(text: String): List<Block> {
        val lines = text.split('\n')
        val out = ArrayList<Block>()
        var i = 0
        while (i < lines.size) {
            val raw = lines[i]
            val line = raw.trimEnd()
            when {
                line.trimStart().startsWith("```") -> {
                    val lang = line.trimStart().removePrefix("```").trim()
                    val start = i
                    val body = StringBuilder()
                    i++
                    while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                        if (body.isNotEmpty()) body.append('\n')
                        body.append(lines[i]); i++
                    }
                    out += Code(start, lang, body.toString())
                }
                mathOpen(line) != null -> {
                    val (open, close) = mathOpen(line)!!
                    val start = i
                    val first = line.trim().removePrefix(open)
                    if (first.trimEnd().endsWith(close) && first.trimEnd().length >= close.length) {
                        out += MathBlock(start, first.trimEnd().removeSuffix(close).trim())
                    } else {
                        val body = StringBuilder(first)
                        var closed = false
                        while (i + 1 < lines.size) {
                            i++
                            val l = lines[i].trimEnd()
                            if (l.endsWith(close)) { body.append('\n').append(l.removeSuffix(close)); closed = true; break }
                            body.append('\n').append(l)
                        }
                        if (closed) out += MathBlock(start, body.toString().trim())
                        else { i = start; out += Paragraph(start, line.trim()) }
                    }
                }
                line.isBlank() -> out += Blank(i)
                rule.matches(line) -> out += Rule(i)
                image.matches(line) -> image.find(line)!!.let { out += Image(i, it.groupValues[1], it.groupValues[2]) }
                heading.matches(line) -> heading.find(line)!!.let { out += Heading(i, it.groupValues[1].length, it.groupValues[2]) }
                check.matches(line) -> check.find(line)!!.let {
                    out += Check(i, it.groupValues[1].length / 2, it.groupValues[3], it.groupValues[2] != " ")
                }
                bullet.matches(line) -> bullet.find(line)!!.let { out += Bullet(i, it.groupValues[1].length / 2, it.groupValues[2], null) }
                numbered.matches(line) -> numbered.find(line)!!.let {
                    out += Bullet(i, it.groupValues[1].length / 2, it.groupValues[3], it.groupValues[2].toIntOrNull())
                }
                line.trimStart().startsWith(">") -> {
                    val start = i
                    val sb = StringBuilder(line.trimStart().removePrefix(">").trim())
                    while (i + 1 < lines.size && lines[i + 1].trimStart().startsWith(">")) {
                        i++; sb.append('\n').append(lines[i].trimStart().removePrefix(">").trim())
                    }
                    out += Quote(start, sb.toString())
                }
                line.contains('|') && i + 1 < lines.size && tableSep.matches(lines[i + 1]) -> {
                    val start = i
                    val header = cells(line)
                    val aligns = cells(lines[i + 1]).map { c ->
                        when { c.startsWith(':') && c.endsWith(':') -> "center"; c.endsWith(':') -> "right"; c.startsWith(':') -> "left"; else -> null }
                    }
                    i += 2
                    val rows = ArrayList<List<String>>()
                    while (i < lines.size && lines[i].contains('|') && lines[i].isNotBlank()) { rows += cells(lines[i]); i++ }
                    i--
                    out += Table(start, header, rows, aligns)
                }
                else -> {
                    val start = i
                    val sb = StringBuilder(line.trim())
                    while (i + 1 < lines.size && continuesParagraph(lines[i + 1], lines.getOrNull(i + 2))) {
                        i++; sb.append('\n').append(lines[i].trim())
                    }
                    out += Paragraph(start, sb.toString())
                }
            }
            i++
        }
        return out
    }

    /** The delimiters when [line] starts a display-maths block, else null. */
    private fun mathOpen(line: String): Pair<String, String>? {
        val t = line.trim()
        return when {
            t.startsWith("$$") -> "$$" to "$$"
            t.startsWith("\\[") -> "\\[" to "\\]"
            else -> null
        }
    }

    private fun cells(line: String) = line.trim().removePrefix("|").removeSuffix("|").split('|').map { it.trim() }

    private fun continuesParagraph(next: String, after: String?): Boolean {
        val l = next.trimEnd()
        if (l.isBlank()) return false
        if (l.trimStart().startsWith("```") || l.trimStart().startsWith(">") || mathOpen(l) != null) return false
        if (heading.matches(l) || check.matches(l) || bullet.matches(l) || numbered.matches(l) || rule.matches(l)) return false
        if (l.contains('|') && after != null && tableSep.matches(after)) return false
        return true
    }

    /** Toggles the checkbox on [line] of [text]. */
    fun toggleCheck(text: String, line: Int): String {
        val lines = text.split('\n').toMutableList()
        if (line !in lines.indices) return text
        val l = lines[line]
        lines[line] = when {
            Regex("\\[ ]").containsMatchIn(l) -> l.replaceFirst("[ ]", "[x]")
            Regex("\\[[xX]]").containsMatchIn(l) -> l.replaceFirst(Regex("\\[[xX]]"), "[ ]")
            else -> l
        }
        return lines.joinToString("\n")
    }

    // ---------------- inline ----------------

    sealed interface Span
    data class Plain(val text: String) : Span
    data class Styled(val style: Style, val children: List<Span>) : Span
    data class InlineCode(val text: String) : Span
    data class Link(val label: String, val url: String) : Span
    data class NoteLink(val title: String) : Span
    data class Tag(val name: String) : Span
    /** Maths in LaTeX: `$...$` or `\(...\)` inline, `$$...$$` shown larger. */
    data class Math(val tex: String, val display: Boolean = false) : Span

    enum class Style { BOLD, ITALIC, STRIKE, HIGHLIGHT }

    private val urlRe = Regex("""https?://[^\s<>()\[\]]+[^\s<>()\[\].,;:!?"']""")

    fun inline(text: String): List<Span> {
        val out = ArrayList<Span>()
        val plain = StringBuilder()
        fun flush() { if (plain.isNotEmpty()) { out += Plain(plain.toString()); plain.clear() } }
        var i = 0
        while (i < text.length) {
            val rest = text.substring(i)
            val c = text[i]
            val math = mathAt(text, i)
            if (math != null) { flush(); out += math.first; i = math.second; continue }
            // escaped character
            if (c == '\\' && i + 1 < text.length && text[i + 1] in "\\`*_~=[]#|$") { plain.append(text[i + 1]); i += 2; continue }
            if (c == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i) { flush(); out += InlineCode(text.substring(i + 1, end)); i = end + 1; continue }
            }
            if (rest.startsWith("[[")) {
                val end = text.indexOf("]]", i + 2)
                if (end > i + 2) { flush(); out += NoteLink(text.substring(i + 2, end).trim()); i = end + 2; continue }
            }
            if (c == '[' || (c == '!' && rest.startsWith("!["))) {
                val off = if (c == '!') 1 else 0
                val close = text.indexOf(']', i + off + 1)
                if (close > 0 && close + 1 < text.length && text[close + 1] == '(') {
                    val end = text.indexOf(')', close + 2)
                    if (end > 0) {
                        flush()
                        val label = text.substring(i + off + 1, close).ifBlank { text.substring(close + 2, end) }
                        out += Link(label, text.substring(close + 2, end).trim())
                        i = end + 1; continue
                    }
                }
            }
            val delim = listOf("**" to Style.BOLD, "__" to Style.BOLD, "~~" to Style.STRIKE, "==" to Style.HIGHLIGHT, "*" to Style.ITALIC, "_" to Style.ITALIC)
                .firstOrNull { (d, s) -> rest.startsWith(d) && (s != Style.ITALIC || d != "_" || i == 0 || !text[i - 1].isLetterOrDigit()) }
            if (delim != null) {
                val (d, style) = delim
                val end = findClose(text, i + d.length, d)
                if (end > i + d.length) {
                    flush()
                    out += Styled(style, inline(text.substring(i + d.length, end)))
                    i = end + d.length; continue
                }
            }
            if (rest.startsWith("http://") || rest.startsWith("https://")) {
                val m = urlRe.find(text, i)
                if (m != null && m.range.first == i) { flush(); out += Link(m.value, m.value); i = m.range.last + 1; continue }
            }
            if (c == '#' && (i == 0 || text[i - 1].isWhitespace()) && i + 1 < text.length && (text[i + 1].isLetterOrDigit() || text[i + 1] == '_')) {
                var end = i + 1
                while (end < text.length && (text[end].isLetterOrDigit() || text[end] == '_' || text[end] == '-' || text[end] == '/')) end++
                if (text.substring(i + 1, end).any { it.isLetter() }) { flush(); out += Tag(text.substring(i + 1, end)); i = end; continue }
            }
            plain.append(c); i++
        }
        flush()
        return out
    }

    /**
     * Maths starting at [i]: the span and the index after it, or null. A single `$` follows the usual
     * rule so prices stay text: no space just inside either `$`, and no digit right after the closing one.
     */
    fun mathAt(text: String, i: Int): Pair<Math, Int>? {
        fun closeAt(open: String, close: String, display: Boolean): Pair<Math, Int>? {
            if (!text.startsWith(open, i)) return null
            val end = text.indexOf(close, i + open.length)
            if (end <= i + open.length) return null
            val tex = text.substring(i + open.length, end)
            if (tex.isBlank()) return null
            return Math(tex.trim(), display) to end + close.length
        }
        if (text.startsWith("\\(", i)) return closeAt("\\(", "\\)", false)
        if (text.startsWith("\\[", i)) return closeAt("\\[", "\\]", false)
        if (text[i] != '$' || (i > 0 && text[i - 1] == '\\')) return null
        if (text.startsWith("$$", i)) return closeAt("$$", "$$", false)
        val first = text.getOrNull(i + 1) ?: return null
        if (first.isWhitespace() || first == '$') return null
        var j = text.indexOf('$', i + 1)
        while (j > 0) {
            val before = text[j - 1]
            val after = text.getOrNull(j + 1)
            if (before == '\\') { j = text.indexOf('$', j + 1); continue }
            if (before.isWhitespace() || (after != null && after.isDigit())) return null
            return Math(text.substring(i + 1, j), false) to j + 1
        }
        return null
    }

    /**
     * Every formula in a whole note, with where it sits (from the opening mark to the end of the closing
     * one). Used by the editor to tint formulas, keep its markup hiding out of them, and preview the one
     * under the cursor. Code blocks and inline code are skipped; a formula never crosses a blank line.
     */
    private val blankLine = Regex("\n\\s*\n")

    /** [text] with each formula replaced by its readable form (see [texToText]). */
    fun withMathAsText(text: String): String {
        if ('$' !in text && "\\(" !in text && "\\[" !in text) return text
        // Previews only need the start of a note, and a long note full of stray dollar signs must never slow a list down.
        val head = if (text.length > MATH_PREVIEW_LIMIT) text.substring(0, MATH_PREVIEW_LIMIT) else text
        return try {
            val sb = StringBuilder()
            var at = 0
            for ((r, m) in mathRanges(head)) {
                if (r.first < at || r.last + 1 > head.length) continue
                sb.append(head, at, r.first).append(texToText(m.tex)); at = r.last + 1
            }
            sb.append(head, at, head.length).toString() + (if (head.length < text.length) text.substring(head.length) else "")
        } catch (t: Throwable) {
            text
        }
    }

    private const val MATH_PREVIEW_LIMIT = 4000

    fun mathRanges(text: String): List<Pair<IntRange, Math>> {
        val out = ArrayList<Pair<IntRange, Math>>()
        // Code blocks are left alone.
        val fenced = ArrayList<IntRange>()
        var pos = 0
        var open = -1
        for (line in text.split('\n')) {
            if (line.trimStart().startsWith("```")) { if (open < 0) open = pos else { fenced += open..pos + line.length; open = -1 } }
            pos += line.length + 1
        }
        if (open >= 0) fenced += open..text.length
        var i = 0
        while (i < text.length) {
            fenced.firstOrNull { i in it }?.let { i = it.last + 1; continue }
            val c = text[i]
            if (c == '`') { val e = text.indexOf('`', i + 1); if (e > i && '\n' !in text.substring(i, e)) { i = e + 1; continue } }
            if (c == '\\' && i + 1 < text.length && text[i + 1] == '$') { i += 2; continue }
            val m = mathAt(text, i)
            if (m != null && !blankLine.containsMatchIn(text.substring(i, m.second))) {
                out += (i until m.second) to m.first
                i = m.second; continue
            }
            i++
        }
        return out
    }

    /**
     * The LaTeX of the formula the cursor is in, or of one being typed on the cursor's line whose closing
     * mark is not there yet; null elsewhere.
     */
    fun formulaAt(text: String, cursor: Int): String? {
        val c = cursor.coerceIn(0, text.length)
        mathRanges(text).firstOrNull { (r, _) -> c in r.first..r.last + 1 }?.let { return it.second.tex }
        val lineStart = text.lastIndexOf('\n', c - 1) + 1
        val before = text.substring(lineStart, c)
        // An unclosed opening mark on this line: count the unescaped dollars before the cursor.
        val dollars = Regex("""(?<!\\)\$""").findAll(before).map { it.range.first }.toList()
        // A lone dollar only counts once what follows looks like maths, so "costs $5 each" shows nothing.
        if (dollars.size % 2 == 1) return before.substring(dollars.last() + 1).trim().takeIf { t -> t.isNotBlank() && t.any { it in "\\^_{}=+-*/<>" } }
        // Inside a display block that spans lines and is still open.
        val para = text.substring(0, c).substringAfterLast("\n\n")
        val opens = Regex("""(?<!\\)\$\$""").findAll(para).count()
        if (opens % 2 == 1) return para.substringAfterLast("$$").trim().ifBlank { null }
        return null
    }

    private fun findClose(text: String, from: Int, d: String): Int {
        var j = text.indexOf(d, from)
        while (j > 0) {
            // A closing delimiter must follow non-space text, and "**" must not be mistaken for "*".
            val ok = !text[j - 1].isWhitespace() && !(d.length == 1 && j + 1 < text.length && text[j + 1] == d[0])
            if (ok) return j
            j = text.indexOf(d, j + d.length)
        }
        return -1
    }

    /** Every URL in [text], in order, without duplicates. */
    fun urls(text: String): List<String> = buildList {
        fun walk(spans: List<Span>) {
            spans.forEach { s ->
                when (s) {
                    is Link -> if (s.url.startsWith("http")) add(s.url)
                    is Styled -> walk(s.children)
                    else -> {}
                }
            }
        }
        parse(text).forEach { b ->
            when (b) {
                is Paragraph -> walk(inline(b.text))
                is Bullet -> walk(inline(b.text))
                is Check -> walk(inline(b.text))
                is Quote -> walk(inline(b.text))
                is Heading -> walk(inline(b.text))
                else -> {}
            }
        }
    }.distinct()

    /** Hash tags used in [text]. */
    fun tags(text: String): Set<String> = Regex("(?:^|\\s)#([\\p{L}\\p{N}_][\\p{L}\\p{N}_/-]*)").findAll(text)
        .map { it.groupValues[1] }.filter { t -> t.any { it.isLetter() } }.toSet()

    /**
     * The note as text to read aloud, keeping its shape for the voice's pauses: headings and paragraphs are
     * separated by a blank line, list items and other lines by a line break; a sentence wrapped over two lines is
     * joined back. Pictures, code and markup are left out; table rows are read cell by cell.
     */
    fun speakable(text: String): String {
        var inCode = false
        val out = StringBuilder()
        var prevProse = false
        for (l in text.lines()) {
            if (l.trimStart().startsWith("```")) { inCode = !inCode; continue }
            if (inCode || image.matches(l)) continue
            val trimmed = l.trim()
            if (trimmed.matches(Regex("^\\|?\\s*:?-{2,}.*"))) continue                        // table rule line
            val heading = trimmed.startsWith("#")
            val item = Regex("^([-*+]\\s|\\d+[.)]\\s|>)").containsMatchIn(trimmed) || trimmed.contains('|')
            val words = if (trimmed.contains('|')) trimmed.trim('|').split('|').map { it.trim() }.filter { it.isNotEmpty() }
                .joinToString(", ") { plainText(it) } else plainText(l)
            when {
                words.isBlank() -> { out.append("\n\n"); prevProse = false }
                heading -> { out.append("\n\n").append(words).append("\n\n"); prevProse = false }
                item -> { if (prevProse) out.append("\n"); out.append(words).append("\n"); prevProse = false }
                prevProse && !out.trimEnd().last().let { it in ".!?:;" } -> {
                    // A sentence wrapped onto the next line: join it back.
                    while (out.isNotEmpty() && out.last() == '\n') out.setLength(out.length - 1)
                    out.append(' ').append(words).append("\n"); prevProse = true
                }
                else -> { out.append(words).append("\n"); prevProse = true }
            }
        }
        return out.toString().replace(Regex("\n{3,}"), "\n\n").trim()
    }

    private val texWords = mapOf(
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε", "varepsilon" to "ε", "theta" to "θ", "lambda" to "λ", "mu" to "μ",
        "pi" to "π", "rho" to "ρ", "sigma" to "σ", "tau" to "τ", "phi" to "φ", "varphi" to "φ", "omega" to "ω", "Delta" to "Δ", "Omega" to "Ω", "Sigma" to "Σ",
        "Pi" to "Π", "Phi" to "Φ", "Theta" to "Θ", "cdot" to "·", "times" to "×", "div" to "÷", "pm" to "±", "mp" to "∓", "le" to "≤", "leq" to "≤", "ge" to "≥",
        "geq" to "≥", "ne" to "≠", "neq" to "≠", "approx" to "≈", "equiv" to "≡", "infty" to "∞", "sum" to "∑", "prod" to "∏", "int" to "∫", "to" to "→",
        "rightarrow" to "→", "Rightarrow" to "⇒", "leftarrow" to "←", "in" to "∈", "subset" to "⊂", "cup" to "∪", "cap" to "∩", "partial" to "∂", "nabla" to "∇",
        "degree" to "°", "circ" to "°", "ldots" to "…", "dots" to "…", "sin" to "sin", "cos" to "cos", "tan" to "tan", "log" to "log", "ln" to "ln", "lim" to "lim",
    )
    private val sup = "0123456789+-=()n".zip("⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻⁼⁽⁾ⁿ").toMap()
    private val sub = "0123456789+-=()".zip("₀₁₂₃₄₅₆₇₈₉₊₋₌₍₎").toMap()

    /** LaTeX turned into readable plain text for one-line previews: `\frac{a}{b}` becomes `(a)/(b)`, `x^2` becomes `x²`. */
    fun texToText(tex: String): String {
        var t = tex
        repeat(4) {
            t = t.replace(Regex("""\\[dt]?frac\s*\{([^{}]*)}\s*\{([^{}]*)}""")) { m -> "(${m.groupValues[1]})/(${m.groupValues[2]})" }
            t = t.replace(Regex("""\\sqrt\s*\{([^{}]*)}""")) { m -> "√(${m.groupValues[1]})" }
            t = t.replace(Regex("""\\(?:text|mathrm|mathbf|mathit|operatorname|vec|hat|bar|overline)\s*\{([^{}]*)}""")) { m -> m.groupValues[1] }
            t = t.replace(Regex("""\^\{([^{}]*)}""")) { m -> m.groupValues[1].let { x -> if (x.all { it in sup }) x.map { sup[it] }.joinToString("") else "^($x)" } }
            t = t.replace(Regex("""_\{([^{}]*)}""")) { m -> m.groupValues[1].let { x -> if (x.all { it in sub }) x.map { sub[it] }.joinToString("") else "_($x)" } }
        }
        t = t.replace(Regex("""\^([0-9n+\-])""")) { m -> sup[m.groupValues[1][0]]?.toString() ?: m.value }
        t = t.replace(Regex("""_([0-9])""")) { m -> sub[m.groupValues[1][0]].toString() }
        t = t.replace(Regex("""\\sqrt\s*(\w)""")) { m -> "√" + m.groupValues[1] }
        t = t.replace(Regex("""\\left|\\right|\\[,;:! ]|\\quad|\\qquad"""), " ")
        t = t.replace(Regex("""\\([A-Za-z]+)""")) { m -> texWords[m.groupValues[1]] ?: m.groupValues[1] }
        return t.replace("{", "").replace("}", "").replace("""\\""", " ").replace(Regex("""\s+"""), " ").trim()
    }

    /** Plain text for previews and search snippets. Formulas are shown as readable text, not LaTeX. */
    fun plainText(text: String): String = withMathAsText(text).lines().joinToString(" ") { l ->
        l.replace(Regex("^\\s*(#{1,6}|>|[-*+]\\s+\\[[ xX]]|[-*+]|\\d+[.)])\\s*"), "")
    }.replace(Regex("\\[\\[([^]]+)]]"), "$1")
        .replace(Regex("!\\[[^]]*]\\([^)]*\\)"), " ")   // pictures are not words
        .replace(Regex("\\[([^]]*)]\\(([^)]*)\\)"), "$1")
        .replace(Regex("(\\*\\*|__|~~|==|`)"), "")
        .replace(Regex("\\s+"), " ").trim()
}
