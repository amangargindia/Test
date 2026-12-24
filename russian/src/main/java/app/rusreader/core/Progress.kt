package app.rusreader.core

import kotlin.math.max
import kotlin.math.min

/** Streaks, counts and the words that are hard, worked out as the website does (progress.js). */
class Progress(core: Core, local: Map<String, LocalDay> = emptyMap(), finished: Collection<String> = emptyList(), val today: String = core.clock.today()) {
    /** What only this phone knows about a day. */
    class LocalDay(val seconds: Int = 0, val grammar: Int = 0)
    class Day(val day: String, var reviews: Int = 0, var again: Int = 0, var learned: Int = 0, var sorted: Int = 0, var stories: Int = 0, var delivered: Int = 0, var minutes: Int = 0) {
        val active get() = reviews > 0 || sorted > 0 || stories > 0
    }
    class Hard(val word: Word, val score: Double)
    class Milestone(val day: String, val word: String, val what: String)
    class Month(val month: String, var learned: Int = 0, var reviews: Int = 0, var stories: Int = 0)

    private val days = HashMap<String, Day>()
    private fun at(d: String) = days.getOrPut(d) { Day(d) }

    val words = core.words.words
    val learned = words.filter { it.learnedHere }
    val months: List<Month>
    val hardest: List<Hard>
    val milestones: List<Milestone>
    val streak: Int
    val best: Int
    val activeDays: Int
    val todayDone: Boolean
    val last14: List<Day>
    val known: Int
    val learningNow: Int
    val queued: Int
    val mature: Int

    init {
        core.words.activity.forEach { (d, a) -> at(d).let { it.reviews += a[0]; it.again += a[1]; it.learned += a[2]; it.sorted += a[4]; it.stories += a[5]; it.delivered += a[7] } }
        // Changes still on their way to the word list count already.
        core.events.filter { it.id !in core.words.applied }.forEach { e -> when (e.kind) {
            "v" -> at(e.day).let { it.reviews++; if (e.s("g") == "again") it.again++ }
        } }
        local.forEach { (d, l) -> at(d).minutes += (l.seconds + 30) / 60 }
        // The website counts only the stories read on it; [finished] are the moments every story was finished, on any device.
        finished.mapNotNull { Days.ms(it) }.map { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString() }.groupingBy { it }.eachCount()
            .forEach { (d, n) -> at(d).let { it.stories = max(it.stories, n) } }
        months = HashMap<String, Month>().also { m ->
            learned.forEach { w -> m.getOrPut(w.date("firstKnownAt").take(7)) { Month(w.date("firstKnownAt").take(7)) }.learned++ }
            days.values.forEach { d -> m.getOrPut(d.day.take(7)) { Month(d.day.take(7)) }.let { it.reviews += d.reviews; it.stories += d.stories + d.delivered } }
        }.values.filter { it.learned + it.reviews + it.stories > 0 }.sortedByDescending { it.month }.take(12)
        hardest = words.map { Hard(it, difficulty(it)) }.filter { it.score > 0 }.sortedWith(compareByDescending<Hard> { it.score }.thenByDescending { it.word.count("lapses") }).take(10)
        milestones = words.flatMap { w -> listOfNotNull(
            w.date("firstKnownAt").takeIf { it.isNotEmpty() }?.let { d -> Milestone(d, w.word, if (w.learnedHere) "learned in ${w.count("daysToLearn").toInt()} days" else "already known") },
            w.date("matureAt").takeIf { it.isNotEmpty() }?.let { Milestone(it, w.word, "remembered for three weeks") },
            w.date("learningStartedAt").takeIf { it.isNotEmpty() }?.let { Milestone(it, w.word, "started learning") },
        ) }.sortedByDescending { it.day }.take(400)
        val active = days.values.filter { it.active }.map { it.day }.toSet()
        var n = 0; var c = if (today in active) today else Days.add(today, -1)
        while (c in active) { n++; c = Days.add(c, -1) }
        var run = 0; var top = 0; var prev = ""
        active.sorted().forEach { d -> run = if (prev.isNotEmpty() && Days.add(prev, 1) == d) run + 1 else 1; top = max(top, run); prev = d }
        streak = n; best = max(top, n); activeDays = active.size; todayDone = today in active
        last14 = (13 downTo 0).map { days[Days.add(today, -it)] ?: Day(Days.add(today, -it)) }
        val now = words.filter { core.words.index[it.key] === it }.groupingBy { core.raw(it.key) }.eachCount()
        val extra = core.everyWord().drop(words.size).groupingBy { core.raw(it.key) }.eachCount()
        fun count(s: String) = (now[s] ?: 0) + (extra[s] ?: 0)
        known = count("known"); learningNow = count("learning"); queued = count(Status.QUEUED); mature = words.count { it.status == "known" && it.date("matureAt").isNotEmpty() }
    }

    fun learnedSince(days: Int) = Days.add(today, 1 - days).let { from -> learned.count { it.date("firstKnownAt") >= from } }
    fun sum(n: Int, of: (Day) -> Int) = Days.add(today, 1 - n).let { from -> days.values.filter { it.day in from..today }.sumOf(of) }
    fun day(d: String): Day? = days[d]
    /** Of the last 30 days' answers, how many were not Again. */
    val recall: Int? get() = sum(30) { it.reviews }.takeIf { it > 0 }?.let { r -> ((r - sum(30) { it.again }) * 100.0 / r).toInt().coerceIn(0, 100) }

    companion object {
        /** Went through Learning before it was first Known, and was not simply sorted as already known. */
        val Word.learnedHere get() = date("firstKnownAt").let { k -> val s = date("learningStartedAt"); k.isNotEmpty() && s.isNotEmpty() && s <= k }
        fun difficulty(w: Word): Double = if (w.count("reviewCount") <= 0) 0.0 else
            Math.round((w.count("lapses") * 2 + w.count("relapses") * 3 + max(0.0, 2.5 - w.card.ease) * 4 + min(30.0, w.count("daysToLearn")) / 10) * 100) / 100.0
    }
}
