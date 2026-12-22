package app.focusproject.life

import app.focusproject.FocusApp
import app.focusproject.calendar.CalendarSync
import app.focusproject.data.CardReview
import app.focusproject.data.Habit
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.Mistake
import app.focusproject.data.MoneyTx
import app.focusproject.data.Note
import app.focusproject.data.OffDays
import app.focusproject.data.Project
import app.focusproject.data.SegmentRow
import app.focusproject.data.SegmentType
import app.focusproject.data.TaskItem
import app.focusproject.data.TaskStatus
import app.focusproject.data.Tx
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Everything the app knows, read once: Life and the study side together. Screens, the report and the AI all read a day from here. */
data class World(
    val items: List<LifeItem> = emptyList(),
    val tx: List<MoneyTx> = emptyList(),
    val segments: List<SegmentRow> = emptyList(),
    val tasks: Map<String, TaskItem> = emptyMap(),
    val habits: Map<String, Habit> = emptyMap(),
    val projects: Map<String, Project> = emptyMap(),
    val reviews: List<CardReview> = emptyList(),
    val notes: List<Note> = emptyList(),
    val mistakes: List<Mistake> = emptyList(),
    val off: Map<LocalDate, String> = emptyMap(),
    val loaded: Boolean = false,
) {
    val people by lazy { items.filter { it.kind == LifeKind.PERSON } }
    /** Categories by id, the ones used most lately first, then in the order they were made; "Other" always last. */
    val categories: Map<String, LifeItem> by lazy {
        val all = items.filter { it.kind == LifeKind.CATEGORY }.asReversed(); val parent = all.associate { it.id to it.ref }; val uses = HashMap<String, Int>()
        tx.sortedByDescending { it.day }.take(300).forEach { t -> t.categoryId?.let { c -> uses.merge(c, 1, Int::plus); parent[c]?.let { uses.merge(it, 1, Int::plus) } } }
        all.sortedWith(compareBy<LifeItem>({ it.title.startsWith("Other", true) }, { -(uses[it.id] ?: 0) }, { it.createdAt })).associateBy { it.id }
    }
    val wallets by lazy { items.filter { it.kind == LifeKind.WALLET } }
    val byDay by lazy { items.filter { it.day != null }.groupBy { it.day!! } }
    val txByDay by lazy { tx.groupBy { it.day } }
    val reviewsByDay by lazy { reviews.groupBy { epochDay(it.at) } }

    /** The main category a transaction belongs to. */
    fun topCategory(t: MoneyTx): LifeItem? = categories[t.categoryId]?.let { c -> c.ref?.let { categories[it] } ?: c }

    companion object {
        fun epochDay(ms: Long, zone: ZoneId = ZoneId.systemDefault()): Long = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().toEpochDay()

        @Suppress("UNCHECKED_CAST")
        fun observe(app: FocusApp): Flow<World> {
            val dao = app.repo.dao
            return combine(listOf<Flow<Any?>>(app.life.items, app.life.tx, dao.observeSegmentRows(0, Long.MAX_VALUE), dao.observeAllTasks(), dao.observeAllHabits(),
                dao.observeProjects(), dao.observeCardReviews(), dao.observeAllNotes(), dao.observeMistakes(), app.prefs.changes)) { a ->
                World(a[0] as List<LifeItem>, a[1] as List<MoneyTx>, a[2] as List<SegmentRow>, (a[3] as List<TaskItem>).associateBy { it.id }, (a[4] as List<Habit>).associateBy { it.id },
                    (a[5] as List<Project>).associateBy { it.id }, a[6] as List<CardReview>, a[7] as List<Note>, a[8] as List<Mistake>, OffDays.load(app.prefs), true)
            }
        }
    }
}

/** One coloured stretch of time on a calendar or a day dial. [parts] are the real pieces when short breaks were bridged. */
data class TimeBlock(
    val key: String, val title: String, val sub: String, val start: Long, val end: Long, val color: Int, val kind: String,
    /** The Life item behind it, or the study task's id. */
    val item: LifeItem? = null, val taskId: String? = null, val activeMs: Long = end - start,
)

/** Where a block goes in a day column: its lane of [lanes], from minute [top] to minute [bottom] as drawn. */
data class Placed(val block: TimeBlock, val lane: Int, val lanes: Int, val top: Float, val bottom: Float)

/** Turns recorded time into blocks, and blocks into places on a day. */
object TimeBlocks {
    const val FOCUS = "focus"
    /** Breaks shorter than this inside one task do not split its block. */
    const val BRIDGE_MS = 15 * 60_000L
    val EVENT_COLORS = listOf(0xFF257DE0, 0xFF6A4CE2, 0xFFF47230, 0xFF00A888, 0xFFE24D8B, 0xFFD28E05, 0xFF0AAC23, 0xFFEC4647).map { it.toInt() }

    /** The colour of a study block: its habit's, else its project's, else one fixed to the task. */
    fun colorOf(r: SegmentRow, w: World): Int = (w.habits[r.habitId]?.color ?: w.projects[r.projectId]?.color)?.toInt() ?: CalendarSync.taskColor(r.taskId)

    /** Everything with a time between [from] and [to]: study sessions, events, tasks with an hour, and time trackers. */
    fun between(w: World, from: Long, to: Long, now: Long = System.currentTimeMillis()): List<TimeBlock> {
        val out = ArrayList<TimeBlock>()
        // Study: consecutive stretches on one task become one block, so a session with short breaks is one block, not five.
        var cur: TimeBlock? = null
        for (r in w.segments.filter { it.type == SegmentType.FOCUS && it.startedAt < to && (it.endedAt ?: now) > from }.sortedBy { it.startedAt }) {
            val s = maxOf(r.startedAt, from); val e = minOf(r.endedAt ?: now, to)
            if (e <= s) continue
            val c = cur
            if (c != null && c.taskId == r.taskId && s - c.end < BRIDGE_MS) cur = c.copy(end = maxOf(c.end, e), activeMs = c.activeMs + (e - s))
            else {
                c?.let { out += it }
                cur = TimeBlock("seg${r.id}", w.tasks[r.taskId]?.title ?: "Focus", w.projects[r.projectId]?.name.orEmpty(), s, e, colorOf(r, w), FOCUS, taskId = r.taskId)
            }
        }
        cur?.let { out += it }
        w.items.forEach { i ->
            val at = i.at ?: return@forEach
            when (i.kind) {
                LifeKind.EVENT, LifeKind.TASK -> {
                    val len = (i.amount.takeIf { it > 0 } ?: 30.0) * 60_000
                    clip(at, at + len.toLong(), from, to)?.let { (s, e) ->
                        out += TimeBlock(i.id, i.title, if (i.kind == LifeKind.TASK) (if (i.flag) "Done" else "Task") else "Event", s, e,
                            if (i.kind == LifeKind.EVENT) EVENT_COLORS[(i.tag.toIntOrNull() ?: 0).mod(EVENT_COLORS.size)] else CalendarSync.taskColor(i.id), i.kind, i)
                    }
                }
                LifeKind.TRACK -> clip(at, at + (i.amount * 60_000).toLong(), from, to)?.let { (s, e) ->
                    out += TimeBlock(i.id, i.title, "Tracked", s, e, trackerColor(i.ref ?: i.id, i.title), LifeKind.TRACK, i)
                }
                LifeKind.TIMING -> clip(at, now, from, to)?.let { (s, e) -> out += TimeBlock(i.id, i.title, "Running", s, e, trackerColor(i.ref ?: i.id, i.title), LifeKind.TIMING, i) }
            }
        }
        return out.sortedBy { it.start }
    }

    private fun clip(s: Long, e: Long, from: Long, to: Long): Pair<Long, Long>? = maxOf(s, from).let { a -> minOf(e, to).let { b -> if (b > a) a to b else null } }

    /** A tracker's own colour. Sleep fills a third of every day, so it is a quiet one, and no tracker is red, which means trouble elsewhere. */
    fun trackerColor(id: String, title: String = ""): Int = if (isSleep(title)) SLEEP else EVENT_COLORS[Math.floorMod(id.hashCode(), EVENT_COLORS.size - 1)]
    fun isSleep(title: String) = Regex("\\b(sleep|slept|nap)\\b", RegexOption.IGNORE_CASE).containsMatchIn(title)
    const val SLEEP = 0xFF7C86B8.toInt()

    /**
     * Lays out one day. Lanes come from real times only: two blocks sit side by side only if they really ran at the
     * same time. A very short block is drawn up to [minMinutes] tall, but never over the next block in its lane.
     */
    fun place(blocks: List<TimeBlock>, dayStart: Long, minMinutes: Float = 22f): List<Placed> {
        val list = blocks.sortedWith(compareBy({ it.start }, { -it.end }))
        fun min(ms: Long) = ((ms - dayStart) / 60_000f).coerceIn(0f, 1440f)
        val lane = IntArray(list.size); val lanes = IntArray(list.size) { 1 }
        var i = 0
        while (i < list.size) {
            // A group is a run of blocks that overlap each other, directly or through another.
            val ends = ArrayList<Long>(); var j = i; var groupEnd = list[i].end
            while (j < list.size && (j == i || list[j].start < groupEnd)) {
                val free = ends.indexOfFirst { it <= list[j].start }
                if (free >= 0) { ends[free] = list[j].end; lane[j] = free } else { ends += list[j].end; lane[j] = ends.size - 1 }
                groupEnd = maxOf(groupEnd, list[j].end); j++
            }
            for (k in i until j) lanes[k] = ends.size
            i = j
        }
        return list.mapIndexed { k, b ->
            val top = min(b.start); val real = min(b.end)
            // The next thing drawn where this one is: any later block whose lanes touch this one's width.
            val a0 = lane[k].toFloat() / lanes[k]; val a1 = (lane[k] + 1f) / lanes[k]
            val next = (k + 1 until list.size).firstOrNull { n -> list[n].start >= b.end && lane[n].toFloat() / lanes[n] < a1 && (lane[n] + 1f) / lanes[n] > a0 }?.let { min(list[it].start) } ?: 1440f
            Placed(b, lane[k], lanes[k], top, maxOf(real, minOf(top + minMinutes, next)))
        }
    }
}

/** Everything that happened on one day, across the whole app. */
data class DayFacts(
    val day: Long,
    val off: String?,
    val journals: List<LifeItem>,
    val events: List<LifeItem>,
    val tasks: List<LifeItem>,
    val birthdays: List<LifeItem>,
    val bills: List<LifeItem>,
    val tx: List<MoneyTx>,
    val spent: Double, val earned: Double, val avoidable: Double, val wastage: Double,
    val blocks: List<TimeBlock>,
    val focusMs: Long,
    /** Study time by task, longest first. */
    val byTask: List<Pair<String, Long>>,
    val byProject: List<Pair<String, Long>>,
    val sessions: Int,
    val studyDone: List<TaskItem>,
    val studyDue: List<TaskItem>,
    val reviews: Int, val remembered: Int, val reviewMs: Long,
    val tracks: List<LifeItem>,
    val slips: List<LifeItem>,
    val warLogs: List<LifeItem>,
    val quotes: List<LifeItem>,
    val finds: List<LifeItem>,
    val books: List<LifeItem>,
    val people: List<LifeItem>,
    val notes: List<Note>,
    val mistakes: List<Mistake>,
    val listDone: List<LifeItem>,
    val memories: List<LifeItem>,
) {
    val mood: Int get() = journals.firstOrNull { it.amount > 0 }?.amount?.toInt() ?: 0
    val recall: Int? get() = if (reviews > 0) remembered * 100 / reviews else null
    val empty: Boolean get() = journals.isEmpty() && events.isEmpty() && tasks.isEmpty() && birthdays.isEmpty() && bills.isEmpty() && tx.isEmpty() && focusMs == 0L && studyDone.isEmpty() && reviews == 0 &&
        tracks.isEmpty() && slips.isEmpty() && warLogs.isEmpty() && quotes.isEmpty() && finds.isEmpty() && books.isEmpty() && notes.isEmpty() && mistakes.isEmpty() && off == null

    companion object {
        fun of(w: World, day: Long, zone: ZoneId = ZoneId.systemDefault(), now: Long = System.currentTimeMillis()): DayFacts {
            val d = LocalDate.ofEpochDay(day)
            val from = d.atStartOfDay(zone).toInstant().toEpochMilli(); val to = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            fun inDay(ms: Long?) = ms != null && ms in from until to
            val here = w.byDay[day].orEmpty()
            val made = w.items.filter { inDay(it.createdAt) }
            val tx = w.txByDay[day].orEmpty(); val out = tx.filter { it.kind == Tx.EXPENSE && !it.excluded }
            val rows = w.segments.filter { it.type == SegmentType.FOCUS && it.startedAt < to && (it.endedAt ?: now) > from }
            fun ms(r: SegmentRow) = (minOf(r.endedAt ?: now, to) - maxOf(r.startedAt, from)).coerceAtLeast(0)
            val rev = w.reviewsByDay[day].orEmpty()
            val journals = here.filter { it.kind == LifeKind.JOURNAL }.sortedBy { it.createdAt }
            val plans = here.filter { it.kind == LifeKind.EVENT || it.kind == LifeKind.TASK }.sortedBy { it.at ?: 0L }
            val withText = journals + plans + here.filter { it.kind == LifeKind.WARLOG || it.kind == LifeKind.TRACK }
            val named = (withText.flatMap { Mentions.find(Mentions.textOf(it), w.people) } + tx.flatMap { Mentions.find(it.note, w.people) }).mapNotNull { it.person } +
                w.people.filter { p -> tx.any { it.person.equals(p.title, true) } }
            return DayFacts(day, w.off[d], journals, plans.filter { it.kind == LifeKind.EVENT }, plans.filter { it.kind == LifeKind.TASK },
                w.people.filter { p -> LifeLogic.birthday(p)?.let { (m, x, _) -> m == d.monthValue && (x == d.dayOfMonth || (m == 2 && x == 29 && d.dayOfMonth == 28 && !d.isLeapYear)) } == true },
                here.filter { (it.kind == LifeKind.BILL && it.tag != "DONE") || (it.kind == LifeKind.SUBSCRIPTION && LifeLogic.subLive(it)) },
                tx, out.sumOf { it.amount }, tx.filter { it.kind == Tx.INCOME && !it.excluded }.sumOf { it.amount }, out.filter { it.avoidable }.sumOf { it.amount }, out.filter { it.wastage }.sumOf { it.amount },
                TimeBlocks.between(w, from, to, now), rows.sumOf(::ms),
                rows.groupBy { it.taskId }.map { (k, v) -> k to v.sumOf(::ms) }.sortedByDescending { it.second }, rows.groupBy { it.projectId }.map { (k, v) -> k to v.sumOf(::ms) }.sortedByDescending { it.second },
                rows.map { it.sessionId }.distinct().size,
                w.tasks.values.filter { it.deletedAt == null && it.status == TaskStatus.DONE && inDay(it.completedAt) }, w.tasks.values.filter { it.deletedAt == null && it.status != TaskStatus.DONE && inDay(it.dueDate) },
                rev.size, rev.count { it.grade > 1 }, rev.sumOf { it.durationMs ?: 0L },
                here.filter { it.kind == LifeKind.TRACK }, here.filter { it.kind == LifeKind.SLIP }, here.filter { it.kind == LifeKind.WARLOG },
                made.filter { it.kind == LifeKind.QUOTE }, made.filter { it.kind == LifeKind.FIND }, w.items.filter { it.kind == LifeKind.BOOK && ((it.tag == "DONE" && inDay(it.at)) || inDay(it.createdAt)) },
                named.distinctBy { it.id }, w.notes.filter { inDay(it.createdAt) }, w.mistakes.filter { inDay(it.createdAt) },
                w.items.filter { it.kind == LifeKind.LISTITEM && it.flag && inDay(it.updatedAt) },
                w.items.filter { it.kind == LifeKind.JOURNAL && it.day != null && it.day < day && LifeLogic.date(it.day).let { x -> x.monthValue == d.monthValue && x.dayOfMonth == d.dayOfMonth } }.sortedByDescending { it.day })
        }
    }
}

/** A person's page: every place they appear, newest first. */
object PersonLinks {
    data class Link(val day: Long, val kind: String, val title: String, val text: String, val item: LifeItem? = null, val tx: MoneyTx? = null, val route: String? = null)
    data class Page(val links: List<Link>, val photos: List<Pair<String, Long>>, val paid: Double, val received: Double, val owed: Double, val owe: Double, val lastSeen: Long?)

    private val picture = Regex("""!\[[^]]*]\((att:[^)\s]+)\)""")

    fun of(p: LifeItem, w: World): Page {
        val links = ArrayList<Link>(); val photos = ArrayList<Pair<String, Long>>()
        for (i in w.items) {
            val t = Mentions.textOf(i)
            if (t.isBlank() || i.id == p.id) continue
            val hit = Mentions.about(p, t, w.people) || (i.kind == LifeKind.DEBT && i.title.equals(p.title, true)) || (i.kind == LifeKind.QUOTE && i.title.equals(p.title, true))
            if (!hit) continue
            val day = i.day ?: World.epochDay(i.createdAt)
            links += Link(day, i.kind, i.title.ifBlank { LifeKind.label(i.kind) }, i.body, i)
            // A photo belongs to the people named in its own section, or in the entry when it has none.
            if (i.kind == LifeKind.JOURNAL) Sections.split(i.body).let { parts -> parts.filter { parts.size == 1 || Mentions.about(p, (it.title ?: "") + "\n" + it.text, w.people) } }
                .forEach { s -> picture.findAll(s.text).forEach { photos += it.groupValues[1] to day } }
            else picture.findAll(i.body).forEach { photos += it.groupValues[1] to day }
        }
        val mine = w.tx.filter { it.person.equals(p.title, true) || Mentions.about(p, it.note, w.people) || Mentions.about(p, it.person, w.people) }
        mine.forEach { links += Link(it.day, "money", it.note.ifBlank { w.categories[it.categoryId]?.title ?: "Payment" }, "", tx = it) }
        w.notes.forEach { n -> if (Mentions.about(p, n.title + "\n" + n.body, w.people)) {
            links += Link(World.epochDay(n.updatedAt), "note", n.title.ifBlank { "Note" }, n.body, route = "note/${n.id}")
            if (Mentions.find(n.body, w.people).any { it.person?.id == p.id }) picture.findAll(n.body).forEach { photos += it.groupValues[1] to World.epochDay(n.updatedAt) }
        } }
        w.tasks.values.filter { it.deletedAt == null && Mentions.about(p, it.title + "\n" + it.notes, w.people) }.forEach { links += Link(World.epochDay(it.dueDate ?: it.createdAt), "study", it.title, it.notes, route = "task/${it.id}") }
        val debts = w.items.filter { it.kind == LifeKind.DEBT && !it.flag && it.title.equals(p.title, true) }
        val today = LifeLogic.today()
        return Page(links.sortedByDescending { it.day }, photos.distinctBy { it.first }.sortedByDescending { it.second },
            mine.filter { it.kind == Tx.EXPENSE }.sumOf { it.amount }, mine.filter { it.kind == Tx.INCOME }.sumOf { it.amount },
            debts.filter { it.tag == "OWED" }.sumOf { LifeLogic.debtOpen(it, w.tx) }, debts.filter { it.tag == "OWE" }.sumOf { LifeLogic.debtOpen(it, w.tx) },
            links.filter { it.day <= today && it.kind in setOf(LifeKind.JOURNAL, LifeKind.EVENT, "money") }.maxOfOrNull { it.day })
    }
}
