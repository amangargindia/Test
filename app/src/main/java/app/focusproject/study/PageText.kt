package app.focusproject.study

/**
 * The readable text of an HTML page, to give the AI as context. Saved Claude artifacts often keep their content in
 * scripts (React), so when the page shows little plain text the script text is included as well.
 */
object PageText {
    private val comments = Regex("<!--[\\s\\S]*?-->")
    private val styles = Regex("<style\\b[\\s\\S]*?</style>", RegexOption.IGNORE_CASE)
    private val scripts = Regex("<script\\b[^>]*>([\\s\\S]*?)</script>", RegexOption.IGNORE_CASE)
    private val blocks = Regex("</?(p|div|br|li|tr|h[1-6]|section|article|table|ul|ol)\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val tags = Regex("<[^>]+>")
    private val longTokens = Regex("[A-Za-z0-9+/=]{200,}") // embedded images and the like

    fun extract(html: String, limit: Int = 12_000): String {
        val clean = html.replace(comments, " ").replace(styles, " ")
        val code = scripts.findAll(clean).map { it.groupValues[1] }.joinToString("\n").replace(longTokens, " ").trim()
        val visible = clean.replace(scripts, " ").replace(blocks, "\n").replace(tags, " ").let(::decode)
            .lines().map { it.replace(Regex("[ \\t]+"), " ").trim() }.filter { it.isNotEmpty() }.joinToString("\n")
        val text = if (visible.length >= 400 || code.isBlank()) visible
            else (visible + "\n\nPage script (the content may be in it):\n" + code.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")).trim()
        return text.take(limit)
    }

    private fun decode(s: String) = s.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
        .replace("&#39;", "'").replace("&amp;", "&")

    /** Several pages as one block for the prompt, sharing [limit] characters. */
    fun combine(pages: List<Pair<String, String>>, limit: Int = 12_000): String? {
        if (pages.isEmpty()) return null
        val each = limit / pages.size
        return pages.joinToString("\n\n") { (name, text) -> "--- $name ---\n" + text.take(each) }
    }
}
