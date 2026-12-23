package app.focusproject.life

/**
 * What can stand inside a text besides words. All of it is ordinary Markdown, so the text stays readable anywhere:
 * - a link to something in the app: `[Read chapter 4](focus:task/<id>)`
 * - a picture or a video on a line of its own: `![caption](att:<name>.jpg)`
 * - a recording on a line of its own: `[Recording](rec:<name>.wav)`
 */
object LifeText {
    val link = Regex("""\[([^\]\n]+)]\((focus:([a-z]+)/([^)\s]+))\)""")
    val picture = Regex("""^[ \t]*!\[([^\]\n]*)]\((att:[^)\s]+)\)[ \t]*$""")
    val sound = Regex("""^[ \t]*\[([^\]\n]*)]\(rec:([^)\s]+)\)[ \t]*$""")

    fun isMedia(line: String) = picture.matches(line) || sound.matches(line)
    fun isVideo(src: String) = src.substringAfterLast('.').lowercase() in setOf("mp4", "webm", "3gp", "mkv", "mov")

    /** Only the words: links as their names, no pictures and no recordings. For counting, searching, exports and the AI. */
    fun plain(text: String): String {
        if ("](" !in text) return text
        val out = StringBuilder(); var gap = false
        text.split('\n').forEach { l -> if (isMedia(l)) gap = true else {
            // A picture between two paragraphs leaves one gap behind, not three.
            if (gap && l.isBlank() && (out.isEmpty() || out.endsWith("\n\n"))) return@forEach
            gap = false; out.append(link.replace(l) { it.groupValues[1] }).append('\n')
        } }
        return out.toString().removeSuffix("\n").let { if (text.endsWith("\n")) it else it.trimEnd('\n') }
    }

    /** The addresses of the pictures and videos in a text, in order. */
    fun pictures(text: String): List<String> = if ("att:" !in text) emptyList() else text.split('\n').mapNotNull { picture.find(it)?.groupValues?.get(2) }
    fun sounds(text: String): List<String> = if ("rec:" !in text) emptyList() else text.split('\n').mapNotNull { sound.find(it)?.groupValues?.get(1 + 1) }

    /** The text without the photo or video at this address. */
    fun without(text: String, address: String): String = if (address !in text) text else text.split('\n').filterNot { picture.find(it)?.groupValues?.get(2) == address }.joinToString("\n")
    /** A recording's name without its folder and ending: it is the same recording before and after it was made smaller. */
    fun stem(file: String) = file.substringAfterLast('/').substringBeforeLast('.')

    fun pictureLine(src: String, caption: String = "") = "![${caption.replace("[", "(").replace("]", ")").replace('\n', ' ')}]($src)"
    fun soundLine(file: String, name: String = "Recording") = "[$name](rec:$file)"
    fun linkTo(kind: String, id: String, name: String) = "[${name.replace("[", "(").replace("]", ")").replace('\n', ' ').trim()}](focus:$kind/$id)"

    /** One piece of an entry: words, or what is attached between them. */
    sealed interface Block {
        data class Words(val text: String) : Block
        data class Pictures(val items: List<Pair<String, String>>) : Block // address to caption
        data class Sound(val file: String, val name: String) : Block
    }

    /** The text as blocks. There is always a block of words at the end and between attachments, so there is a place to type. */
    fun blocks(text: String): List<Block> {
        val out = mutableListOf<Block>(); val words = mutableListOf<String>()
        fun flush() { out += Block.Words(words.joinToString("\n")); words.clear() }
        var last = false
        text.split('\n').forEach { l ->
            val p = picture.find(l); val s = if (p == null) sound.find(l) else null
            if (p == null && s == null) { words += l; last = false; return@forEach }
            val item = p?.let { it.groupValues[2] to it.groupValues[1] }
            val before = out.lastOrNull()
            // Pictures on lines right after each other are one set to swipe through.
            if (item != null && last && before is Block.Pictures) { out[out.size - 1] = Block.Pictures(before.items + item); return@forEach }
            flush()
            out += if (item != null) Block.Pictures(listOf(item)) else Block.Sound(s!!.groupValues[2], s.groupValues[1])
            last = true
        }
        flush()
        return out
    }

    /** The lines each block puts into the text. */
    fun lines(blocks: List<Block>): List<List<String>> = blocks.mapIndexed { i, b -> when (b) {
        // An empty place to type between two attachments, before the first or after the last, is not part of the text.
        is Block.Words -> if (b.text.isNotEmpty() || blocks.size == 1 || (i > 0 && i < blocks.size - 1 && blocks[i - 1] is Block.Pictures && blocks[i + 1] is Block.Pictures)) b.text.split('\n') else emptyList()
        is Block.Pictures -> b.items.map { (src, cap) -> pictureLine(src, cap) }
        is Block.Sound -> listOf(soundLine(b.file, b.name))
    } }
    /** The opposite of [blocks]. */
    fun join(blocks: List<Block>): String = lines(blocks).flatten().joinToString("\n")

    /** Attachments swapped for short marks before a text goes to the AI, and put back afterwards; one it lost goes to the end. */
    fun shield(text: String): Pair<String, List<String>> {
        val kept = mutableListOf<String>()
        val t = text.split('\n').joinToString("\n") { l -> if (isMedia(l)) { kept += l; "[[${kept.size}]]" } else link.replace(l) { kept += it.value; "[[${kept.size}]]" } }
        return t to kept
    }
    fun unshield(text: String, kept: List<String>): String {
        var t = text
        kept.forEachIndexed { i, l -> t = if ("[[${i + 1}]]" in t) t.replace("[[${i + 1}]]", l) else t.trimEnd() + (if (isMedia(l)) "\n" else " ") + l }
        return t
    }
}
