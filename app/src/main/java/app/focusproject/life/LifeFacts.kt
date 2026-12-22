package app.focusproject.life

import app.focusproject.FocusApp
import app.focusproject.calendar.CalendarSync
import app.focusproject.data.CardReview
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.OffDays
import app.focusproject.data.SegmentType
import app.focusproject.data.TaskStatus
import app.focusproject.data.Tx
import kotlinx.coroutines.Dispatchers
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
    val off: String? = null,
) {
    data class Slice(val name: String, val minutes: Long, val color: Int)
    /** A study task finished on the day: where it belongs, when it was finished and the time that went into it that day. */
    data class Done(val id: String, val title: String, val project: String, val habit: String, val color: Int, val at: Long, val minutes: Long)

    val isEmpty get() = focusMin == 0L && cards == 0 && notes.isEmpty() && studyDone.isEmpty() && mistakes.isEmpty() && kpis.isEmpty() && quotes.isEmpty() && books.isEmpty() && finds.isEmpty() &&
        photos.isEmpty() && warlogs.isEmpty() && timeLogs.isEmpty() && off == null && life.journal == null && life.tx.isEmpty() && life.tasks.isEmpty() && life.tracks.isEmpty() && life.slips.isEmpty() &&
        life.bills.isEmpty() && life.birthdays.isEmpty()

    /** The day in words, for the AI and the search index. */
    fun text(journal: Boolean = true): String = buildString {
        val d = LifeLogic.date(day)
        appendLine("${d.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }} $d")
        off?.let { appendLine("Off day: $it") }
        if (focusMin > 0) appendLine("Studied ${LifeLogic.minutes(focusMin)} in $sessions session${if (sessions == 1) "" else "s"}: " + byTask.take(8).joinToString("; ") { "${it.name} ${LifeLogic.minutes(it.minutes)}" })
        if (cards > 0) appendLine("Flashcards: $cards answered, ${cardsRight * 100 / cards}% remembered")
        if (studyDone.isNotEmpty()) appendLine("Study tasks finished: " + studyDone.joinToString("; ") { it.title })
        if (notes.isNotEmpty()) appendLine("Notes written or changed: " + notes.take(12).joinToString("; ") { it.second })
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

    /** The facts of every day from [from] to [to], oldest first. */
    suspend fun load(app: FocusApp, from: Long, to: Long, items: List<LifeItem>? = null, tx: List<MoneyTx>? = null): List<DayFacts> = withContext(Dispatchers.Default) {
        val dao = app.repo.dao
        val li = items ?: app.db.life().liveItems(); val lt = tx ?: app.db.life().liveTx()
        val now = System.currentTimeMillis()
        val start = LifeLogic.startOf(from); val end = LifeLogic.startOf(to + 1)
        fun inRange(ms: Long?) = ms != null && ms in start until end
        val rows = dao.observeSegmentRows(start, end).first()
        val projects = dao.allProjects().associateBy { it.id }
        val habits = dao.allHabits().associateBy { it.id }
        val tasks = dao.allTasks().associateBy { it.id }
        val reviews: Map<Long, List<CardReview>> = dao.allCardReviews().filter { inRange(it.at) }.groupBy { LifeLogic.dayOf(it.at) }
        val notes = dao.allNotes().filter { it.deletedAt == null && inRange(it.updatedAt) }.groupBy { LifeLogic.dayOf(it.updatedAt) }
        val done = tasks.values.filter { it.deletedAt == null && it.status == TaskStatus.DONE && inRange(it.completedAt) }.groupBy { LifeLogic.dayOf(it.completedAt!!) }
        val mistakes = dao.allMistakes().filter { it.deletedAt == null && inRange(it.createdAt) }.groupBy { LifeLogic.dayOf(it.createdAt) }
        val kpis = dao.allKpis().filter { it.deletedAt == null }.associateBy { it.id }
        val kpiEntries = dao.allKpiEntries().filter { it.day in from..to && it.kpiId in kpis }.groupBy { it.day }
        val off = OffDays.load(app.prefs)
        val created = li.filter { inRange(it.createdAt) }.groupBy { LifeLogic.dayOf(it.createdAt) }
        val byDay = li.filter { it.day != null && it.day in from..to }.groupBy { it.day!! }
        val color = trackColor(li)
        (from..to).map { d ->
            val s = LifeLogic.startOf(d); val e = LifeLogic.startOf(d + 1)
            val r = rows.filter { it.startedAt < e && (it.endedAt ?: now) > s }
            fun ms(x: app.focusproject.data.SegmentRow) = (minOf(x.endedAt ?: now, e) - maxOf(x.startedAt, s)).coerceAtLeast(0)
            val focus = r.filter { it.type == SegmentType.FOCUS }
            fun slices(key: (app.focusproject.data.SegmentRow) -> String, name: (String) -> String, col: (String) -> Int) =
                focus.groupBy(key).map { (id, l) -> DayFacts.Slice(name(id), l.sumOf(::ms) / 60_000, col(id)) }.sortedByDescending { it.minutes }
            val here = byDay[d].orEmpty(); val made = created[d].orEmpty()
            val logs = li.filter { it.kind == LifeKind.TRACK && it.at != null && it.day == d && it.ref != null }
            DayFacts(d, LifeDay.build(li, lt, d), focus.sumOf(::ms) / 60_000, r.filter { it.type == SegmentType.BREAK }.sumOf(::ms) / 60_000, focus.map { it.sessionId }.distinct().size,
                slices({ it.projectId }, { projects[it]?.name ?: "Project" }, { (projects[it]?.color ?: 0xFF3F6BD8).toInt() }),
                slices({ it.habitId }, { habits[it]?.name ?: "Habit" }, { (habits[it]?.color ?: 0xFF3F6BD8).toInt() }),
                slices({ it.taskId }, { tasks[it]?.title ?: "Focus" }, { CalendarSync.taskColor(it) }),
                (TimeBlocks.sessions(r, s, e, now, { tasks[it.taskId]?.title ?: "Focus" }, { projects[it.projectId]?.name ?: "" }, { (projects[it.projectId]?.color ?: 0xFF3F6BD8).toInt() }) +
                    TimeBlocks.life(li, d, now, ::eventColor, color)).sortedBy { it.start },
                reviews[d].orEmpty().size, reviews[d].orEmpty().count { it.grade > 1 },
                notes[d].orEmpty().map { it.id to it.title.ifBlank { "Untitled note" } },
                done[d].orEmpty().sortedBy { it.completedAt }.map { t ->
                    val h = habits[t.habitId]; val p = h?.let { projects[it.projectId] }
                    DayFacts.Done(t.id, t.title, p?.name.orEmpty(), h?.name.orEmpty(), (h?.color ?: p?.color ?: 0xFF3F6BD8).toInt(), t.completedAt ?: s, focus.filter { it.taskId == t.id }.sumOf(::ms) / 60_000)
                }, mistakes[d].orEmpty().map { it.title },
                kpiEntries[d].orEmpty().map { k -> val def = kpis.getValue(k.kpiId); "${def.name}: " + if (def.kind == "YES_NO") (if (k.value > 0) "yes" else "no") else LifeLogic.money(k.value) + (if (def.unit.isBlank()) "" else " ${def.unit}") },
                made.filter { it.kind == LifeKind.QUOTE }, made.filter { it.kind == LifeKind.BOOK }, made.filter { it.kind == LifeKind.FIND },
                here.filter { it.kind == LifeKind.PHOTO }, here.filter { it.kind == LifeKind.WARLOG },
                logs.groupBy { it.ref!! }.map { (id, l) -> DayFacts.Slice(l.first().title, l.sumOf { LifeLogic.timeMinutes(it, now) }.toLong(), color(l.first())) }.sortedByDescending { it.minutes },
                off[LifeLogic.date(d)])
        }
    }
}
