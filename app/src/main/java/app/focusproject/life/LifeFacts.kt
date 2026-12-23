package app.focusproject.life

import app.focusproject.FocusApp
import app.focusproject.calendar.CalendarSync
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.OffDays
import app.focusproject.data.SegmentRow
import app.focusproject.data.SegmentType
import app.focusproject.data.TaskStatus
import app.focusproject.data.Tx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Everything one day held, across Life and the study side: what the journal, the report and the AI are given. */
data class DayFacts(
    val day: Long,
    val life: LifeDay.Summary,
    val focusMin: Long = 0, val breakMin: Long = 0, val sessions: Int = 0,
    val byProject: List<Slice> = emptyList(), val byHabit: List<Slice> = emptyList(), val byTask: List<Slice> = emptyList(),
    val blocks: List<TimeBlocks.Block> = emptyList(),
    val cards: Int = 0, val cardsRight: Int = 0,
    val notes: List<Pair<String, String>> = emptyList(),
    val studyDone: List<Done> = emptyList(), val mistakes: List<String> = emptyList(), val kpis: List<String> = emptyList(),
    val quotes: List<LifeItem> = emptyList(), val books: List<LifeItem> = emptyList(), val finds: List<LifeItem> = emptyList(),
    val photos: List<LifeItem> = emptyList(), val warlogs: List<LifeItem> = emptyList(), val timeLogs: List<Slice> = emptyList(),
    val off: String? = null, val pages: List<LifeItem> = emptyList(),
) {
    data class Slice(val name: String, val minutes: Long, val color: Int)
    /** A study task finished on the day: where it belongs, when it was finished and the time that went into it that day. */
    data class Done(val id: String, val title: String, val project: String, val habit: String, val color: Int, val at: Long, val minutes: Long)

    val isEmpty get() = focusMin == 0L && cards == 0 && notes.isEmpty() && studyDone.isEmpty() && mistakes.isEmpty() && kpis.isEmpty() && quotes.isEmpty() && books.isEmpty() && finds.isEmpty() &&
        photos.isEmpty() && warlogs.isEmpty() && timeLogs.isEmpty() && off == null && pages.isEmpty() && life.journal == null && life.tx.isEmpty() && life.tasks.isEmpty() && life.tracks.isEmpty() && life.slips.isEmpty() &&
        life.bills.isEmpty() && life.birthdays.isEmpty()

    /** The day in words, for the AI and the search index. */
    fun text(journal: Boolean = true): String = buildString {
        val d = LifeLogic.date(day)
        appendLine("${d.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }} $d")
        off?.let { appendLine("Off day: $it") }
        if (focusMin > 0) appendLine("Studied ${LifeLogic.minutes(focusMin)} in $sessions session${if (sessions == 1) "" else "s"}: " + byTask.take(8).joinToString("; ") { "${it.name} ${LifeLogic.minutes(it.minutes)}" })
        if (cards > 0) appendLine("Flashcards: $cards answered, ${cardsRight * 100 / cards}% remembered")
        if (studyDone.isNotEmpty()) appendLine("Study tasks finished: " + studyDone.joinToString("; ") { it.title })
        if (notes.isNotEmpty()) appendLine("Study notes written or changed: " + notes.take(12).joinToString("; ") { it.second })
        if (pages.isNotEmpty()) appendLine("Notes begun: " + pages.take(8).joinToString("; ") { LifeNotes.name(it) })
        if (mistakes.isNotEmpty()) appendLine("Mistakes logged: " + mistakes.joinToString("; "))
        if (kpis.isNotEmpty()) appendLine("KPIs: " + kpis.joinToString("; "))
        if (life.spent > 0 || life.earned > 0) appendLine("Money: spent ${LifeLogic.money(life.spent)}, received ${LifeLogic.money(life.earned)}" + life.tx.filter { it.note.isNotBlank() }.take(12).joinToString("") { "; ${it.note} ${LifeLogic.money(it.amount)}" + (if (it.waste) " (waste)" else if (it.avoidable) " (avoidable)" else "") })
        if (life.tasks.isNotEmpty()) appendLine("Plans: " + life.tasks.joinToString("; ") { (if (it.flag) "[done] " else "") + it.title })
        if (timeLogs.isNotEmpty()) appendLine("Time tracked: " + timeLogs.joinToString("; ") { "${it.name} ${LifeLogic.minutes(it.minutes)}" })
        val other = life.tracks.filter { it.at == null }
        if (other.isNotEmpty()) appendLine("Trackers: " + other.joinToString("; ") { "${it.title} ${LifeLogic.money(it.amount)}" })
        if (warlogs.isNotEmpty() || life.slips.isNotEmpty()) appendLine("War mode: " + (warlogs.map { "${it.title}, ${it.tag.lowercase()} ${it.body}" } + life.slips.map { "slipped on ${it.title} ${it.body}" }).joinToString("; "))
        if (quotes.isNotEmpty()) appendLine("Quotes saved: " + quotes.joinToString(" | ") { it.body.take(160) })
        if (books.isNotEmpty()) appendLine("Books added: " + books.joinToString("; ") { it.title })
        if (finds.isNotEmpty()) appendLine("Finds saved: " + finds.joinToString("; ") { it.title })
        if (life.birthdays.isNotEmpty()) appendLine("Birthdays: " + life.birthdays.joinToString { it.title })
        if (life.bills.isNotEmpty()) appendLine("Due: " + life.bills.joinToString("; ") { "${it.title} ${LifeLogic.money(it.amount)}" })
        life.journal?.takeIf { journal }?.let { j ->
            if (j.amount > 0) appendLine("Mood: ${LifeLogic.moodWords.getOrElse(j.amount.toInt()) { "" }}")
            appendLine("Journal: " + j.body)
        }
    }.trim()
}

object LifeFacts {
    val EVENT_COLORS = listOf(0xFF039BE5, 0xFF8E24AA, 0xFFE67C73, 0xFF3F51B5, 0xFF0B8043, 0xFFF4511E, 0xFF7986CB).map { it.toInt() }
    fun eventColor(i: LifeItem): Int = if (i.kind == LifeKind.EVENT) EVENT_COLORS[(i.tag.toIntOrNull() ?: 0).mod(EVENT_COLORS.size)] else CalendarSync.taskColor(i.id)
    fun trackColor(items: List<LifeItem>): (LifeItem) -> Int {
        val byId = items.filter { it.kind == LifeKind.TRACKER }.associateBy { it.id }
        return { log -> byId[log.ref]?.let { t -> if (t.amount2 > 0) EVENT_COLORS[(t.amount2.toInt() - 1).mod(EVENT_COLORS.size)] else CalendarSync.taskColor(t.id) } ?: CalendarSync.taskColor(log.ref ?: log.id) }
    }

    /** The facts of every day from [from] to [to], oldest first. Only the rows of those days are read, and each is put in its day once. */
    suspend fun load(app: FocusApp, from: Long, to: Long, items: List<LifeItem>? = null, tx: List<MoneyTx>? = null): List<DayFacts> = withContext(Dispatchers.Default) {
        val dao = app.repo.dao; val n = (to - from + 1).toInt()
        val li = items ?: app.db.life().liveItems(); val lt = tx ?: app.db.life().liveTx()
        val now = System.currentTimeMillis()
        // Where each day begins, so a moment finds its day without asking the calendar each time (days are not all 24 hours long).
        val starts = LongArray(n + 1) { LifeLogic.startOf(from + it) }; val start = starts[0]; val end = starts[n]
        fun at(ms: Long): Int { val i = java.util.Arrays.binarySearch(starts, ms); return if (i >= 0) i else -i - 2 }
        fun <T> sorted(l: List<T>, ms: (T) -> Long): Array<List<T>> { val out = Array<List<T>>(n) { emptyList() }; l.groupBy { at(ms(it)) }.forEach { (k, v) -> if (k in 0 until n) out[k] = v }; return out }

        val projects = dao.allProjects().associateBy { it.id }; val habits = dao.allHabits().associateBy { it.id }
        val tasks = dao.tasksBetween(start, end).associateBy { it.id }
        val rows = Array(n) { ArrayList<SegmentRow>() }
        dao.observeSegmentRows(start, end).first().forEach { r -> val e = r.endedAt ?: now; if (e > r.startedAt) for (k in at(maxOf(r.startedAt, start))..at(minOf(e, end) - 1).coerceAtMost(n - 1)) rows[k] += r }
        val answers = sorted(dao.answersBetween(start, end)) { it.at }
        val notes = sorted(dao.notesBetween(start, end)) { it.at }; val mistakes = sorted(dao.mistakesBetween(start, end)) { it.at }
        val done = sorted(tasks.values.filter { it.deletedAt == null && it.status == TaskStatus.DONE && it.completedAt != null && it.completedAt in start until end }) { it.completedAt!! }
        val kpis = dao.kpisBetween(from, to).groupBy { it.day }
        val off = OffDays.load(app.prefs)
        val kept = sorted(li.filter { (it.kind == LifeKind.QUOTE || it.kind == LifeKind.BOOK || it.kind == LifeKind.FIND || it.kind == LifeKind.NOTE) && it.createdAt in start until end }) { it.createdAt }
        // What a day holds beside its summary, and the time logs that touch it: one started before midnight is on both days.
        val shown = HashMap<Long, ArrayList<LifeItem>>(); val timed = Array(n) { ArrayList<LifeItem>() }
        li.forEach { i ->
            if ((i.kind == LifeKind.PHOTO || i.kind == LifeKind.WARLOG) && i.day != null && i.day in from..to) shown.getOrPut(i.day) { ArrayList() } += i
            else if (i.kind == LifeKind.TRACK && i.at != null && (i.flag || i.amount > 0)) { val e = if (i.flag) now else i.at + (i.amount * 60_000).toLong(); if (i.at < end && e > start) for (k in at(maxOf(i.at, start))..at(minOf(e, end) - 1).coerceAtMost(n - 1)) timed[k] += i }
        }
        val color = trackColor(li); val plain = 0xFF3F6BD8
        val late = LifePlan.expand(li, from - 1, to).filter(TimeBlocks::overnight).groupBy { it.day!! }
        LifeDay.days(li, lt, from, to).mapIndexed { k, life ->
            ensureActive()
            val d = life.day; val s = starts[k]; val e = starts[k + 1]; val r = rows[k]
            fun ms(x: SegmentRow) = (minOf(x.endedAt ?: now, e) - maxOf(x.startedAt, s)).coerceAtLeast(0)
            val focus = r.filter { it.type == SegmentType.FOCUS }
            fun slices(key: (SegmentRow) -> String, name: (String) -> String, col: (String) -> Int) =
                focus.groupBy(key).map { (id, l) -> DayFacts.Slice(name(id), l.sumOf(::ms) / 60_000, col(id)) }.sortedByDescending { it.minutes }
            val here: List<LifeItem> = shown[d].orEmpty()
            DayFacts(d, life, focus.sumOf(::ms) / 60_000, r.filter { it.type == SegmentType.BREAK }.sumOf(::ms) / 60_000, focus.map { it.sessionId }.distinct().size,
                slices({ it.projectId }, { projects[it]?.name ?: "Project" }, { (projects[it]?.color ?: plain).toInt() }),
                slices({ it.habitId }, { habits[it]?.name ?: "Habit" }, { (habits[it]?.color ?: plain).toInt() }),
                slices({ it.taskId }, { tasks[it]?.title ?: "Focus" }, { CalendarSync.taskColor(it) }),
                (TimeBlocks.sessions(r, s, e, now, { tasks[it.taskId]?.title ?: "Focus" }, { projects[it.projectId]?.name ?: "" }, { (projects[it.projectId]?.color ?: plain).toInt() }) +
                    TimeBlocks.life(life.tasks + late[d - 1].orEmpty() + timed[k], d, now, ::eventColor, color)).sortedBy { it.start },
                answers[k].size, answers[k].count { it.grade > 1 },
                notes[k].map { it.id to it.title.ifBlank { "Untitled note" } },
                done[k].sortedBy { it.completedAt }.map { t ->
                    val h = habits[t.habitId]; val p = h?.let { projects[it.projectId] }
                    DayFacts.Done(t.id, t.title, p?.name.orEmpty(), h?.name.orEmpty(), (h?.color ?: p?.color ?: plain).toInt(), t.completedAt ?: s, focus.filter { it.taskId == t.id }.sumOf(::ms) / 60_000)
                }, mistakes[k].map { it.title },
                kpis[d].orEmpty().map { v -> "${v.name}: " + if (v.kind == "YES_NO") (if (v.value > 0) "yes" else "no") else LifeLogic.money(v.value) + (if (v.unit.isBlank()) "" else " ${v.unit}") },
                kept[k].filter { it.kind == LifeKind.QUOTE }, kept[k].filter { it.kind == LifeKind.BOOK }, kept[k].filter { it.kind == LifeKind.FIND },
                here.filter { it.kind == LifeKind.PHOTO }, here.filter { it.kind == LifeKind.WARLOG },
                life.tracks.filter { it.at != null && it.ref != null }.groupBy { it.ref!! }.map { (_, l) -> DayFacts.Slice(l.first().title, l.sumOf { LifeLogic.timeMinutes(it, now) }.toLong(), color(l.first())) }.sortedByDescending { it.minutes },
                off[LifeLogic.date(d)], kept[k].filter { it.kind == LifeKind.NOTE })
        }
    }
}
