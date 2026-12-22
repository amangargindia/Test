package app.focusproject.life

/**
 * Parts of a journal entry. A line "# Job" starts a section named Job that runs to the next such line; the text before
 * the first one has no name. "#Job" alone on a line counts too when there is text under it (without any, it is a tag).
 */
object Sections {
    data class Part(val title: String?, val text: String)

    private val heading = Regex("^#\\s+(\\S.*?)\\s*#*\\s*$")
    private val tight = Regex("^#([\\p{L}][\\p{L}\\p{N}_-]*)\\s*$")

    fun split(body: String): List<Part> {
        val lines = body.lines(); val out = ArrayList<Part>()
        var title: String? = null; val cur = ArrayList<String>(); var fence = false
        fun flush() { val t = cur.joinToString("\n").trim('\n'); if (title != null || t.isNotBlank()) out += Part(title, t); cur.clear() }
        lines.forEachIndexed { n, l ->
            if (l.trimStart().startsWith("```")) fence = !fence
            val h = if (fence) null else heading.find(l)?.groupValues?.get(1)
                ?: tight.find(l)?.groupValues?.get(1)?.takeIf { lines.getOrNull(n + 1)?.trim()?.let { x -> x.isNotEmpty() && !x.startsWith("#") } == true }
            if (h != null) { flush(); title = h } else cur += l
        }
        flush()
        return out
    }

    fun join(parts: List<Part>): String = parts.filter { it.title != null || it.text.isNotBlank() }
        .joinToString("\n\n") { p -> if (p.title == null) p.text.trim() else "# ${p.title}" + if (p.text.isBlank()) "\n" else "\n${p.text.trimEnd()}" }.trimEnd('\n').let { if (parts.lastOrNull()?.text?.isBlank() == true && parts.last().title != null) it + "\n" else it }

    fun titles(body: String): List<String> = split(body).mapNotNull { it.title }

    /** The body with the text of part [index] replaced. */
    fun replace(body: String, index: Int, text: String): String = split(body).let { p -> if (index !in p.indices) body else join(p.mapIndexed { i, x -> if (i == index) x.copy(text = text) else x }) }

    /** The body with a new, empty section at the end. */
    fun add(body: String, title: String): String = body.trimEnd().let { if (it.isEmpty()) "# $title\n" else "$it\n\n# $title\n" }

    /** The text of every section called [title] (any case). */
    fun of(body: String, title: String): String? = split(body).filter { it.title.equals(title, true) }.takeIf { it.isNotEmpty() }?.joinToString("\n\n") { it.text }
}
