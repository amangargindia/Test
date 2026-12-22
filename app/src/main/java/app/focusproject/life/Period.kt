package app.focusproject.life

import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.Tx
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

/** Every day from [from] to [to] (never past today) with its facts, and what they add up to. Both the report page and its printed form read this. */
class Period(val w: World, val kind: String, val from: Long, val to: Long, now: Long = System.currentTimeMillis()) {
    val today = LifeLogic.today()
    val last = minOf(to, today).coerceAtLeast(from)
    val days: List<DayFacts> = (from..last).map { DayFacts.of(w, it, now = now) }
    val focusMs = days.sumOf { it.focusMs }
    val sessions = days.sumOf { it.sessions }
    val spent = days.sumOf { it.spent }
    val earned = days.sumOf { it.earned }
    val avoidable = days.sumOf { it.avoidable }
    val wastage = days.sumOf { it.wastage }
    val reviews = days.sumOf { it.reviews }
    val remembered = days.sumOf { it.remembered }
    val recall: Int? = if (reviews > 0) remembered * 100 / reviews else null
    val moods = days.filter { it.mood > 0 }.map { it.day to it.mood }
    val mood: Double? = moods.map { it.second }.average().takeIf { moods.isNotEmpty() }
    val words = days.sumOf { d -> d.journals.sumOf { LifeDay.words(it.body) } }
    val tasksDone = days.sumOf { d -> d.studyDone.size + d.tasks.count { it.flag } }
    val events = days.sumOf { it.events.size }
    val off = days.count { it.off != null }
    val tx = days.flatMap { it.tx }
    val byProject = sum(days.flatMap { it.byProject })
    val byTask = sum(days.flatMap { it.byTask })
    val people: List<Pair<LifeItem, Int>> = days.flatMap { it.people }.groupBy { it.id }.map { it.value.first() to it.value.size }.sortedByDescending { it.second }
    val trackers: List<Pair<LifeItem, List<LifeItem>>> = days.flatMap { it.tracks }.groupBy { it.ref }.mapNotNull { (id, l) -> w.items.firstOrNull { it.id == id && it.kind == LifeKind.TRACKER }?.let { it to l } }
    val empty = days.all { it.empty }

    private fun sum(l: List<Pair<String, Long>>) = l.groupBy { it.first }.map { it.key to it.value.sumOf { x -> x.second } }.sortedByDescending { it.second }

    /** Spending by main category name, most first. */
    fun categories() = tx.filter { it.kind == Tx.EXPENSE && !it.excluded }.groupBy { w.topCategory(it)?.title ?: "Uncategorised" }.map { it.key to it.value.sumOf { t -> t.amount } }.sortedByDescending { it.second }

    /** The days in columns: one for each day, or for a year one for each month. */
    fun columns(value: (DayFacts) -> Double): List<Pair<String, Double>> {
        fun name(d: Long) = LocalDate.ofEpochDay(d).let { "${it.dayOfMonth} ${it.month.name.take(3).lowercase().replaceFirstChar { c -> c.uppercase() }}" }
        return if (kind != "YEAR") days.map { name(it.day) to value(it) } else days.groupBy { LocalDate.ofEpochDay(it.day).month }.map { (m, l) -> m.name.lowercase().replaceFirstChar { it.uppercase() } to l.sumOf(value) }
    }

    /** Study minutes for each hour (0 to 23) of each weekday (0 = Monday). */
    fun hours(): Array<DoubleArray> {
        val out = Array(7) { DoubleArray(24) }; val zone = ZoneId.systemDefault()
        days.forEach { d -> val dow = LocalDate.ofEpochDay(d.day).dayOfWeek.value - 1; val start = LocalDate.ofEpochDay(d.day).atStartOfDay(zone).toInstant().toEpochMilli()
            d.blocks.filter { it.kind == TimeBlocks.FOCUS }.forEach { b -> (0..23).forEach { h -> val a = start + h * 3_600_000L; val o = minOf(b.end, a + 3_600_000L) - maxOf(b.start, a); if (o > 0) out[dow][h] += o / 60_000.0 } } }
        return out
    }

    /** The same length of time just before this one, for comparing. */
    fun before(): Period {
        val f = LocalDate.ofEpochDay(from); val p = when (kind) { "WEEK" -> f.minusWeeks(1); "MONTH" -> f.minusMonths(1); "YEAR" -> f.minusYears(1); else -> f.minusDays(1) }.toEpochDay()
        return Period(w, kind, p, minOf(p + (last - from), from - 1))
    }

    companion object {
        fun of(w: World, kind: String, day: Long): Period { val (a, b) = range(kind, day); return Period(w, kind, a, b) }
        fun range(kind: String, day: Long): Pair<Long, Long> {
            val d = LocalDate.ofEpochDay(day)
            return when (kind) { "WEEK" -> d.with(DayOfWeek.MONDAY).toEpochDay().let { it to it + 6 }; "MONTH" -> d.withDayOfMonth(1).let { it.toEpochDay() to it.plusMonths(1).toEpochDay() - 1 }; "YEAR" -> d.withDayOfYear(1).let { it.toEpochDay() to it.plusYears(1).toEpochDay() - 1 }; else -> day to day }
        }
    }
}
