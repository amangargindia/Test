package app.focusproject.life

import app.focusproject.FocusApp
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Repository
import app.focusproject.data.TaskStatus
import app.focusproject.data.Tx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Links from one thing in the app to another, written into any text as `[name](focus:kind/id)` (see [LifeText]).
 * Typing @ offers people first, then projects, habits, tasks and the things kept in Life.
 */
object LifeLinks {
    data class Target(val kind: String, val id: String, val name: String, val sub: String)

    /** What each kind is called. The study side's own three, then Life's. */
    val KINDS = linkedMapOf("task" to "Study task", "habit" to "Study habit", "project" to "Project", "event" to "Event", "todo" to "Life task", "book" to "Book", "goal" to "Goal", "tracker" to "Tracker", "find" to "Saved", "list" to "List", "note" to "Study note", "lifenote" to "Note", "notebook" to "Notebook", "person" to "Person")
    private val LIFE = mapOf(LifeKind.EVENT to "event", LifeKind.TASK to "todo", LifeKind.BOOK to "book", LifeKind.GOAL to "goal", LifeKind.TRACKER to "tracker", LifeKind.FIND to "find", LifeKind.LISTNAME to "list", LifeKind.NOTE to "lifenote", LifeKind.NOTEBOOK to "notebook")

    @Volatile private var study: List<Target> = emptyList()
    @Volatile private var loadedAt = 0L

    /** Everything that can be linked to from the study side. Kept for half a minute, so typing a name does not read the database at every letter. */
    private suspend fun studySide(app: FocusApp): List<Target> {
        val now = System.currentTimeMillis()
        if (now - loadedAt < 30_000) return study
        val dao = app.repo.dao
        val projects = dao.allProjects().filter { it.deletedAt == null }.associateBy { it.id }
        val habits = dao.allHabits().filter { it.deletedAt == null && it.projectId in projects && !Repository.isReviewHabit(it.id) }.associateBy { it.id }
        val tasks = dao.allTasks().filter { it.deletedAt == null && it.habitId in habits }.sortedByDescending { it.updatedAt }.sortedBy { it.status == TaskStatus.DONE }
        study = projects.values.map { Target("project", it.id, it.name, "Project") } + habits.values.map { Target("habit", it.id, it.name, "Habit in ${projects[it.projectId]?.name.orEmpty()}") } +
            tasks.map { Target("task", it.id, it.title, (if (it.status == TaskStatus.DONE) "Finished, " else "") + habits[it.habitId]?.name.orEmpty()) } +
            dao.noteNames().map { Target("note", it.id, it.title, "Study note") }
        loadedAt = now
        return study
    }

    /** The projects that are going on. */
    suspend fun projects(app: FocusApp): List<Target> = runCatching { studySide(app) }.getOrDefault(emptyList()).filter { it.kind == "project" }

    fun rank(name: String, q: String): Int? = when { name.startsWith(q, true) -> 0; name.split(' ', '-', '(').any { it.startsWith(q, true) } -> 1; q.length > 2 && name.contains(q, true) -> 2; else -> null }

    /** What matches [query], the closest first. Nothing before a letter is typed: a bare @ is for people. */
    suspend fun find(app: FocusApp, query: String, items: List<LifeItem>, limit: Int = 8): List<Target> = withContext(Dispatchers.Default) {
        val q = query.trim(); if (q.isEmpty()) return@withContext emptyList()
        val books = LifeNotes.books(items).associateBy { it.id }
        val own = items.asSequence().filter { it.kind in LIFE && (it.title.isNotBlank() || it.kind == LifeKind.NOTE) && !(it.kind == LifeKind.TASK && it.flag) }.map { Target(LIFE.getValue(it.kind), it.id, if (it.kind == LifeKind.NOTE) LifeNotes.name(it) else LifeText.plain(it.title), LifeKind.label(it.kind) + (books[it.ref]?.let { b -> " in ${b.title}" } ?: "") + (it.day?.takeIf { _ -> it.kind == LifeKind.EVENT || it.kind == LifeKind.TASK }?.let { d -> ", " + LifeLogic.dayLabel(d) } ?: "")) }
        (runCatching { studySide(app) }.getOrDefault(emptyList()).asSequence() + own).mapNotNull { t -> rank(t.name, q)?.let { it to t } }.sortedBy { it.first }.map { it.second }.distinctBy { it.kind to it.id }.take(limit).toList()
    }

    /** The first thing in a text that is linked to, of a kind. */
    fun ids(text: String, kind: String? = null): List<Pair<String, String>> = if ("focus:" !in text) emptyList() else LifeText.link.findAll(text).map { it.groupValues[3] to it.groupValues[4] }.filter { kind == null || it.first == kind }.toList()

    /** Everything in Life that links to this. */
    fun backlinks(items: List<LifeItem>, kind: String, id: String): List<LifeItem> { val key = "focus:$kind/$id)"; return items.filter { it.kind != LifeKind.PASSWORD && (key in it.body || key in it.title || it.kind == LifeKind.NOTEBOOK && key in it.url) }.sortedByDescending { it.day ?: LifeLogic.dayOf(it.createdAt) } }

    /** What in Life has to do with something of the study side, the latest first, and the payments made for it. */
    data class Around(val items: List<LifeItem>, val tx: List<MoneyTx>) {
        val empty get() = items.isEmpty() && tx.isEmpty()
        val spent get() = tx.sumOf { if (it.kind == Tx.INCOME) -it.amount else it.amount }
    }
    /** [keys] are "task/id", "habit/id", "project/id". */
    fun around(items: List<LifeItem>, tx: List<MoneyTx>, keys: Set<String>): Around {
        fun hit(t: String) = ids(t).any { "${it.first}/${it.second}" in keys }
        return Around(items.filter { it.kind != LifeKind.PASSWORD && it.kind != LifeKind.DOC && (hit(it.title) || hit(it.body) || it.kind == LifeKind.NOTEBOOK && hit(it.url)) }.sortedByDescending { it.day ?: LifeLogic.dayOf(it.createdAt) }, tx.filter { hit(it.note) }.sortedByDescending { it.day })
    }
    /** The words of a thing that lead to one of [keys]: that paragraph of a journal entry or a note, else its name. */
    fun wordsAbout(i: LifeItem, keys: Set<String>): String =
        i.body.split('\n').firstOrNull { l -> ids(l).any { "${it.first}/${it.second}" in keys } }?.takeIf { i.kind == LifeKind.JOURNAL || i.kind == LifeKind.NOTE || i.title.isBlank() }?.let { LifeText.plain(it).trim().trimStart('#', '-', '>', ' ') } ?: if (i.kind == LifeKind.NOTE) LifeNotes.name(i) else LifeText.plain(i.title.ifBlank { i.body })

    /** The page where something in Life is kept. */
    fun home(i: LifeItem): String = when (i.kind) {
        LifeKind.JOURNAL -> "life/entry/${i.day}"; LifeKind.PHOTO -> "life/photos?at=" + android.net.Uri.encode(i.url); LifeKind.PERSON -> "life/person/${i.id}"
        LifeKind.TASK -> "life/calendar?tab=Tasks&item=${i.id}"; LifeKind.EVENT -> "life/calendar?tab=Day&item=${i.id}"
        LifeKind.TRACKER -> "life/tracker/${i.id}"; LifeKind.TRACK -> "life/tracker/${i.ref}"; LifeKind.BADHABIT -> "life/war/${i.id}"; LifeKind.SLIP, LifeKind.WARLOG -> "life/war/${i.ref}"
        LifeKind.GOAL -> "life/habits?tab=Goals"; LifeKind.BILL -> "life/money?tab=Bills"; LifeKind.SUBSCRIPTION -> "life/money?tab=Subscriptions"; LifeKind.DEBT -> "life/money?tab=Debts"
        LifeKind.LISTITEM -> "life/journal?tab=Lists&q=" + android.net.Uri.encode(i.tag); LifeKind.REVIEW -> "life/report?day=${i.day}&kind=${i.tag}"; LifeKind.DOC, LifeKind.PASSWORD -> "life/vault"
        LifeKind.NOTE -> "life/note/${i.id}"; LifeKind.NOTEBOOK -> "life/notebook/${i.id}"
        LifeKind.WALLET, LifeKind.CATEGORY, LifeKind.BUDGET -> "life/money"; else -> "life/item/${i.id}"
    }

    /** The route a link leads to: on the study side, or starting with "life" for Life. */
    fun route(kind: String, id: String): String? = when (kind) {
        "task" -> "task/$id?tab=notes"; "habit" -> "habit/$id"; "project" -> "home"; "note" -> "note/$id"
        "person" -> "life/person/$id"; "event", "todo" -> "life/calendar?tab=Day&item=$id"; "book", "find" -> "life/item/$id"
        "goal" -> "life/habits?tab=Goals"; "tracker" -> "life/tracker/$id"; "list" -> "life/journal?tab=Lists"; "lifenote" -> "life/note/$id"; "notebook" -> "life/notebook/$id"; "day" -> "life/day/$id"; else -> null
    }
}
