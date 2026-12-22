package app.focusproject.life

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.focusproject.FocusApp
import app.focusproject.ai.AiClient
import app.focusproject.ai.AssistantPrefs
import app.focusproject.ai.NoteIndex
import app.focusproject.data.LifeChunk
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import app.focusproject.study.AiChat
import app.focusproject.study.AiSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Life written out as passages for searching: entries by section, people, quotes, and one digest per day with that day's money, plans, trackers and study. */
object LifeDocs {
    data class Doc(val source: String, val kind: String, val title: String, val texts: List<String>, val day: Long? = null, val ref: String? = null) {
        val stamp: String get() = (title + "\u0000" + texts.joinToString("\u0001")).hashCode().toString(36) + "." + texts.sumOf { it.length }
    }

    private val full = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH)
    fun date(day: Long): String = LocalDate.ofEpochDay(day).format(full)

    private fun cut(text: String, max: Int = 900): List<String> {
        val out = ArrayList<String>(); val cur = StringBuilder()
        for (p in text.split(Regex("\n\\s*\n")).flatMap { if (it.length <= max) listOf(it) else it.split(Regex("(?<=[.!?])\\s+")) }) {
            if (cur.isNotEmpty() && cur.length + p.length > max) { out += cur.toString().trim(); cur.clear() }
            cur.append(p).append("\n\n")
        }
        if (cur.isNotBlank()) out += cur.toString().trim()
        return out
    }

    fun build(w: World): List<Doc> {
        val out = ArrayList<Doc>()
        fun one(i: LifeItem, title: String, text: String) { if (text.isNotBlank()) out += Doc("item:${i.id}", i.kind, title, cut(text), i.day, i.id) }
        for (i in w.items) when (i.kind) {
            LifeKind.JOURNAL -> {
                val day = i.day ?: continue
                val head = "Journal, ${date(day)}" + (if (i.title.isNotBlank()) ", \"${i.title}\"" else "") + (LifeLogic.moodWords.getOrNull(i.amount.toInt())?.takeIf { it.isNotBlank() }?.let { ", mood $it" } ?: "")
                val texts = Sections.split(i.body).flatMap { s -> cut(s.text.replace(Regex("""!\[[^]]*]\([^)]*\)"""), "(photo)")).map { head + (s.title?.let { ", section $it" } ?: "") + "\n" + it } }
                if (texts.isNotEmpty()) out += Doc("item:${i.id}", i.kind, i.title.ifBlank { "Journal, ${LifeLogic.dayLabel(day)}" }, texts, day, i.id)
            }
            LifeKind.PERSON -> one(i, i.title, "Person: ${i.title}" + (if (i.tag.isNotBlank()) " (${i.tag})" else "") + (LifeLogic.birthday(i)?.let { (m, d, y) -> ". Birthday $d ${Month.of(m).getDisplayName(TextStyle.FULL, Locale.ENGLISH)}${y?.let { " $it" } ?: ""}" } ?: "") + ". " + i.body)
            LifeKind.QUOTE -> one(i, "Quote" + if (i.title.isNotBlank()) ", ${i.title}" else "", "Quote: \"${i.body}\" ${i.title}")
            LifeKind.BOOK -> one(i, i.title, "Book: ${i.title} by ${i.extra.ifBlank { "unknown" }}. ${when (i.tag) { "DONE" -> "Finished"; "READING" -> "Reading now"; else -> "To read" }}." + (if (i.amount > 0) " Rated ${i.amount.toInt()}/5." else "") + " " + i.body)
            LifeKind.FIND -> one(i, i.title, "Saved find: ${i.title}. ${i.tag} ${i.url} ${i.body}")
            LifeKind.GOAL -> one(i, i.title, "Goal: ${i.title}. " + (if (i.amount > 0) "Target ${LifeLogic.money(i.amount)} ${i.extra}, so far ${LifeLogic.money(i.amount2)}. " else "") + (i.day?.let { "Due ${date(it)}. " } ?: "") + if (i.flag) "Done." else "Open.")
            LifeKind.EVENT -> if (i.body.isNotBlank() || i.day == null || i.day > LifeLogic.today()) one(i, i.title, "Event: ${i.title}, ${i.day?.let(::date) ?: ""}. ${i.body}")
            LifeKind.WARLOG -> if (i.body.isNotBlank()) one(i, i.title, "War on ${i.title}, ${i.day?.let(::date) ?: ""}: ${when (i.tag) { "URGE" -> "an urge"; "WIN" -> "a win"; else -> "note" }}. ${i.body}")
            LifeKind.BADHABIT -> one(i, i.title, "Habit being broken: ${i.title}. ${if (i.tag == "ACTIVE") "Clean since ${i.day?.let(::date)}" else "Won"}. Why: ${i.body}. Slips: " +
                w.items.filter { it.kind == LifeKind.SLIP && it.ref == i.id }.sortedByDescending { it.day }.take(30).joinToString("; ") { "${it.day?.let { d -> LocalDate.ofEpochDay(d) } ?: ""} ${it.body}" }.ifBlank { "none" })
            LifeKind.DEBT -> one(i, i.title, "Debt: ${if (i.tag == "OWE") "the user owes ${i.title}" else "${i.title} owes the user"} ${LifeLogic.money(i.amount)}, ${if (i.flag) "settled" else "still open " + LifeLogic.money(LifeLogic.debtOpen(i, w.tx))}. ${i.body}")
            LifeKind.SUBSCRIPTION -> one(i, i.title, "Subscription: ${i.title}, ${LifeLogic.money(i.amount)} ${i.tag.lowercase()}, next renewal ${i.day?.let(::date) ?: "none"}. ${if (LifeLogic.subLive(i)) "" else "Not active."} ${i.body}")
            LifeKind.BILL -> one(i, i.title, "${if (i.flag) "Expected income" else "Bill"}: ${i.title}, ${LifeLogic.money(i.amount)}, ${i.tag.lowercase()}, next ${i.day?.let(::date) ?: "none"}. ${i.body}")
            else -> {}
        }
        w.items.filter { it.kind == LifeKind.LISTITEM }.groupBy { it.tag }.forEach { (n, l) -> out += Doc("list:$n", LifeKind.LISTITEM, n, cut("List \"$n\": " + l.joinToString("; ") { it.title + if (it.flag) " (done)" else "" }), null, l.first().id) }
        // One digest a day, so "what did I do on", "how much did I spend when" and patterns over days can all be found.
        val zone = java.time.ZoneId.systemDefault()
        val focus = HashMap<Long, HashMap<String, Long>>()
        w.segments.filter { it.type == app.focusproject.data.SegmentType.FOCUS && it.endedAt != null }.forEach { r -> focus.getOrPut(World.epochDay(r.startedAt, zone)) { HashMap() }.merge(r.taskId, r.endedAt!! - r.startedAt, Long::plus) }
        val days = (w.byDay.filterValues { l -> l.any { it.kind in DAY_KINDS } }.keys + w.txByDay.keys + focus.keys + w.off.keys.map { it.toEpochDay() }).toSortedSet()
        for (d in days) {
            val here = w.byDay[d].orEmpty()
            val text = buildString {
                append("The day ${date(d)}. ")
                w.off[LocalDate.ofEpochDay(d)]?.let { append("Off day: $it. ") }
                here.filter { it.kind == LifeKind.EVENT || it.kind == LifeKind.TASK }.takeIf { it.isNotEmpty() }?.let { l -> append("Plans: " + l.joinToString("; ") { it.title + if (it.flag) " (done)" else "" } + ". ") }
                w.txByDay[d]?.let { l -> append("Money: " + l.joinToString("; ") { t -> "${if (t.kind == Tx.EXPENSE) "spent" else if (t.kind == Tx.INCOME) "received" else "moved"} ${LifeLogic.money(t.amount)}" + LifeLogic.categoryPath(w.categories, t.categoryId).let { if (it.isBlank()) "" else " on $it" } +
                    (if (t.note.isNotBlank()) " (${t.note})" else "") + (if (t.person.isNotBlank()) " with ${t.person}" else "") + (if (t.avoidable) ", avoidable" else "") + if (t.wastage) ", wasted" else "" } + ". ") }
                here.filter { it.kind == LifeKind.TRACK }.takeIf { it.isNotEmpty() }?.let { l -> append("Tracked: " + l.joinToString("; ") { t -> t.title + " " + (w.items.firstOrNull { it.id == t.ref }?.let { LifeLogic.trackerValue(it, t.amount) } ?: LifeLogic.money(t.amount)) + if (t.body.isNotBlank()) " (${t.body})" else "" } + ". ") }
                here.filter { it.kind == LifeKind.SLIP }.forEach { append("Slipped on ${it.title}${if (it.body.isNotBlank()) ": ${it.body}" else ""}. ") }
                focus[d]?.let { m -> append("Studied " + m.entries.sortedByDescending { it.value }.joinToString("; ") { "${w.tasks[it.key]?.title ?: "a task"} ${LifeLogic.span(it.value)}" } + ". ") }
                w.reviewsByDay[d]?.let { append("Reviewed ${it.size} flashcards. ") }
            }
            out += Doc("day:$d", "day", LifeLogic.dayLabel(d), cut(text), d, null)
        }
        return out
    }

    private val DAY_KINDS = setOf(LifeKind.EVENT, LifeKind.TASK, LifeKind.TRACK, LifeKind.SLIP)
}

/** Dates in a question: "last week", "in March", "yesterday", "12 December", "2025". */
object DateWords {
    private val months = Month.entries.associateBy { it.name.lowercase() } + Month.entries.associateBy { it.name.lowercase().take(3) }

    fun range(q: String, today: LocalDate = LocalDate.now()): Pair<Long, Long>? {
        val s = q.lowercase()
        fun d(a: LocalDate, b: LocalDate = a) = a.toEpochDay() to b.toEpochDay()
        val monday = today.with(DayOfWeek.MONDAY)
        Regex("""\b(\d{4})-(\d{2})-(\d{2})\b""").find(s)?.let { m -> runCatching { return d(LocalDate.parse(m.value)) } }
        Regex("""\b(\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?([a-z]{3,9})(?:\s+(\d{4}))?\b""").find(s)?.let { m -> months[m.groupValues[2]]?.let { mo ->
            runCatching { val y = m.groupValues[3].toIntOrNull(); var x = LocalDate.of(y ?: today.year, mo, m.groupValues[1].toInt()); if (y == null && x.isAfter(today)) x = x.minusYears(1); return d(x) } } }
        Regex("""\b(?:last|past)\s+(\d{1,3})\s+(day|week|month|year)s?\b""").find(s)?.let { m -> val n = m.groupValues[1].toLong()
            return d(when (m.groupValues[2]) { "day" -> today.minusDays(n - 1); "week" -> today.minusWeeks(n).plusDays(1); "month" -> today.minusMonths(n).plusDays(1); else -> today.minusYears(n).plusDays(1) }, today) }
        when {
            "day before yesterday" in s -> return d(today.minusDays(2))
            Regex("\\byesterday\\b").containsMatchIn(s) -> return d(today.minusDays(1))
            Regex("\\b(today|tonight)\\b").containsMatchIn(s) -> return d(today)
            "last week" in s -> return d(monday.minusWeeks(1), monday.minusDays(1))
            "this week" in s -> return d(monday, monday.plusDays(6))
            "last month" in s -> return today.minusMonths(1).let { d(it.withDayOfMonth(1), today.withDayOfMonth(1).minusDays(1)) }
            "this month" in s -> return d(today.withDayOfMonth(1), today.withDayOfMonth(1).plusMonths(1).minusDays(1))
            "last year" in s -> return d(LocalDate.of(today.year - 1, 1, 1), LocalDate.of(today.year - 1, 12, 31))
            "this year" in s -> return d(LocalDate.of(today.year, 1, 1), LocalDate.of(today.year, 12, 31))
        }
        // "may" is also a verb, so a bare month needs a word like "in" before it.
        Regex("""\b(?:in|during|for|since|of|from)\s+([a-z]{3,9})(?:\s+(\d{4}))?\b""").findAll(s).forEach { m -> months[m.groupValues[1]]?.let { mo ->
            var y = m.groupValues[2].toIntOrNull() ?: today.year; if (m.groupValues[2].isEmpty() && mo.value > today.monthValue) y--
            val f = LocalDate.of(y, mo, 1); return d(f, if (m.value.startsWith("since")) today else f.plusMonths(1).minusDays(1)) } }
        Regex("""\b(?:in|during|for)\s+(20\d{2})\b""").find(s)?.let { val y = it.groupValues[1].toInt(); return d(LocalDate.of(y, 1, 1), LocalDate.of(y, 12, 31)) }
        return null
    }
}

/** Search by meaning and words over everything in Life, and answers written from what it finds, with sources. */
class LifeIndex(private val app: FocusApp) {
    private val dao get() = app.db.life()
    private val settings = AiSettings(app)

    data class Hit(val chunk: LifeChunk, val score: Double)
    data class Answer(val text: String, val sources: List<Hit>)

    /** Brings the index up to date: only passages of things that changed are written and embedded again. */
    suspend fun update(world: World? = null): Int {
        val docs = LifeDocs.build(world ?: app.life.worldNow())
        val state = dao.chunkState().associateBy { it.source }
        (state.keys - docs.map { it.source }.toSet()).forEach { dao.dropChunks(it) }
        val model = NoteIndex(app).usableModel()
        val stale = docs.filter { d -> state[d.source].let { s -> s == null || s.stamp != d.stamp || (model != null && (s.embedded == 0 || s.model != model)) } }
        for (batch in stale.chunked(24)) {
            val chunks = batch.flatMap { d -> d.texts.mapIndexed { i, t -> LifeChunk("${d.source}#$i", d.source, d.kind, d.title, t, d.day, d.ref, d.stamp) } }
            val vectors = model?.let { m -> runCatching { AiClient(settings).embed(chunks.map { it.text.take(NoteIndex.MAX_EMBED_CHARS) }, m) }.onFailure { NoteIndex(app).refuse(m) }.getOrNull() }
            batch.forEach { dao.dropChunks(it.source) }
            dao.insertChunks(chunks.mapIndexed { i, c -> vectors?.getOrNull(i)?.let { c.copy(vector = NoteIndex.pack(it), model = model!!) } ?: c })
        }
        return stale.size
    }

    suspend fun search(query: String, limit: Int = 12, world: World? = null): List<Hit> = withContext(Dispatchers.Default) {
        if (query.isBlank()) return@withContext emptyList()
        update(world)
        val all = dao.chunks()
        val range = DateWords.range(query)
        val inRange = range?.let { (a, b) -> all.filter { it.day != null && it.day in a..b } }
        // Asking about a time with nothing in it still searches everything, rather than find nothing.
        val pool = inRange?.takeIf { it.isNotEmpty() } ?: all
        if (pool.isEmpty()) return@withContext emptyList()
        val lexical = NoteIndex.Bm25(pool.map { it.text }).scores(query)
        val model = pool.firstOrNull { it.vector != null }?.model
        val q = model?.let { m -> runCatching { AiClient(settings).embed(listOf(query), m).first() }.getOrNull() }
        val semantic = pool.map { c -> if (q != null && c.vector != null && c.model == model) NoteIndex.cosine(q, NoteIndex.unpack(c.vector)) else null }
        val combined = NoteIndex.combine(lexical, semantic)
        val today = LifeLogic.today()
        pool.indices.map { i -> Hit(pool[i], combined[i] + (if (inRange?.isNotEmpty() == true) 0.05 else 0.0) + (pool[i].day?.let { 0.02 / (1 + (today - it).coerceAtLeast(0) / 30.0) } ?: 0.0) * if (combined[i] > 0) 1 else 0) }
            .filter { it.score > 0 }.sortedByDescending { it.score }.take(limit)
    }

    /** Answers from the passages found plus worked-out totals, naming its sources as [1], [2]. [before] is the talk so far. */
    suspend fun ask(question: String, before: List<Pair<String, String>> = emptyList()): Answer {
        val w = app.life.worldNow()
        val hits = search(if (before.isEmpty()) question else before.last().first + " " + question, 14, w)
        val context = hits.mapIndexed { i, h -> "[${i + 1}] ${h.chunk.title}\n${h.chunk.text.take(1200)}" }.joinToString("\n\n")
        val text = AiChat(settings).complete(
            "You answer questions about the user's own life from their records: journal, people, money, plans, trackers and study. Use only the passages and the figures given; never guess. " +
                "Cite passages you use as [1], [2] matching their numbers. The figures are exact totals worked out by the app: use them for sums, never add up passages yourself. " +
                "If the records do not say, say so, and say what they do contain. Be warm, short and concrete, in the user's language, in Markdown, with no emoji. Today is ${LifeDocs.date(LifeLogic.today())}.",
            (if (before.isEmpty()) "" else "Earlier in this talk:\n" + before.takeLast(4).joinToString("\n") { "Q: ${it.first}\nA: ${it.second.take(600)}" } + "\n\n") +
                "Question: $question\n\nFigures:\n${LifeFigures.text(w, DateWords.range(question))}\n\nPassages:\n${context.ifBlank { "(none found)" }}", json = false)
        return Answer(text.trim(), hits)
    }

    companion object {
        /** Soon after a change, once things are quiet. */
        fun schedule(context: Context) {
            runCatching { WorkManager.getInstance(context).enqueueUniqueWork("life-index", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<LifeIndexWorker>().setInitialDelay(3, TimeUnit.MINUTES).build()) }
        }
    }
}

class LifeIndexWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result { runCatching { LifeIndex(applicationContext as FocusApp).update() }; return Result.success() }
}

/** Totals the AI must not work out for itself. */
object LifeFigures {
    fun text(w: World, range: Pair<Long, Long>?): String = buildString {
        val today = LocalDate.now()
        fun cats(l: List<MoneyTx>) = l.groupBy { w.topCategory(it)?.title ?: "Uncategorised" }.map { it.key to it.value.sumOf { t -> t.amount } }.sortedByDescending { it.second }.take(8).joinToString(", ") { "${it.first} ${LifeLogic.money(it.second)}" }
        fun period(name: String, f: Long, t: Long) {
            val out = w.tx.filter { it.kind == Tx.EXPENSE && !it.excluded && it.day in f..t }; val inc = LifeLogic.income(w.tx, f, t)
            val focus = w.segments.filter { it.type == app.focusproject.data.SegmentType.FOCUS && World.epochDay(it.startedAt) in f..t }.sumOf { (it.endedAt ?: System.currentTimeMillis()) - it.startedAt }
            val moods = w.items.filter { it.kind == LifeKind.JOURNAL && it.day in f..t && it.amount > 0 }.map { it.amount }
            if (out.isEmpty() && inc == 0.0 && focus == 0L && moods.isEmpty()) return
            append("$name: spent ${LifeLogic.money(out.sumOf { it.amount })} (${cats(out)}); avoidable ${LifeLogic.money(LifeLogic.avoidable(w.tx, f, t))}; wasted ${LifeLogic.money(LifeLogic.wastage(w.tx, f, t))}; received ${LifeLogic.money(inc)}; studied ${LifeLogic.span(focus)}")
            if (moods.isNotEmpty()) append("; average mood ${"%.1f".format(Locale.ENGLISH, moods.average())} of 5 over ${moods.size} days")
            val tr = w.items.filter { it.kind == LifeKind.TRACK && it.day in f..t }.groupBy { it.ref }
            w.items.filter { it.kind == LifeKind.TRACKER && it.id in tr }.forEach { k -> val l = tr.getValue(k.id); val d = l.groupBy { it.day }
                append("; ${k.title} " + (if (k.tag == "SCALE") "average ${"%.1f".format(Locale.ENGLISH, l.map { it.amount }.average())}/10" else if (k.tag == "YESNO") "${d.count { (_, x) -> LifeLogic.dayValue(k, x) > 0 }} days yes" else "total ${LifeLogic.trackerValue(k, l.sumOf { it.amount })}") + " on ${d.size} days") }
            appendLine(".")
        }
        range?.let { (f, t) -> period("Asked period, ${LocalDate.ofEpochDay(f)} to ${LocalDate.ofEpochDay(t)}", f, t) }
        for (i in 0L..5L) { val m = today.minusMonths(i); val (f, t) = LifeLogic.period("MONTH", m); period("${m.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} ${m.year}", f, t) }
        if (w.wallets.isNotEmpty()) appendLine("Balances now: " + w.wallets.joinToString("; ") { "${it.title} ${LifeLogic.money(LifeLogic.balance(it, w.tx))}" } + ".")
        w.items.filter { it.kind == LifeKind.BADHABIT && it.tag == "ACTIVE" }.takeIf { it.isNotEmpty() }?.let { l -> appendLine("Clean days: " + l.joinToString("; ") { "${it.title} ${LifeLogic.runDays(it)} (best ${LifeLogic.best(it)})" } + ".") }
    }.ifBlank { "(no figures yet)" }
}
