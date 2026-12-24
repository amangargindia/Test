package app.rusreader.core

/** One story on the shelf: also those the cloud has let go of, the old history and texts of your own. */
data class ShelfItem(val id: String, val title: String, val created: String, val words: Int = 0, val done: String = "", val pos: Int = 0, val opened: String = "", val tags: List<String> = emptyList()) {
    val local get() = id.startsWith(Story.OWN) || id.startsWith(Story.PAST)
    /** How far you have read, 0 to 1. */
    val part get() = if (words <= 0) 0f else (pos.toFloat() / words).coerceIn(0f, 1f)
}

object Shelf {
    enum class Show(val label: String) { ALL("All"), UNREAD("Unread"), READ("Read") }

    /** What to list, by the date each was made. */
    fun list(core: Core, items: Collection<ShelfItem>, show: Show = Show.ALL, tag: String? = null, oldest: Boolean = false, query: String = ""): List<ShelfItem> {
        val q = Ru.norm(query)
        return items.filter { i ->
            (show == Show.ALL || isDone(core, i) == (show == Show.READ)) && (tag == null || tag in tags(core, i)) && (q.isEmpty() || q in Ru.norm(i.title) || tags(core, i).any { q in it })
        }.sortedWith(compareBy<ShelfItem> { it.created }.let { if (oldest) it else it.reversed() }.thenBy { it.id })
    }
    fun isDone(core: Core, i: ShelfItem) = i.done.isNotEmpty() || (!i.local && core.isDone(i.id) != null)
    fun tags(core: Core, i: ShelfItem) = if (i.local) i.tags else core.tags(i.id)
    fun allTags(core: Core, items: Collection<ShelfItem>): List<Pair<String, Int>> = items.flatMap { tags(core, it) }.groupingBy { it }.eachCount().toList().sortedBy { it.first }
}
