package app.focusproject.study

import app.focusproject.data.Card
import app.focusproject.data.CardReview
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Flashcard statistics in the spirit of Anki's: what is due ahead, what was reviewed and for how long, how the cards
 * are spread over new / learning / young / mature, interval sizes, answer buttons, true retention and the hours of the
 * day that go best. Pure functions over cards and their review log, so they are easy to test.
 */
object CardStats {
    /** A card counts as mature once its interval reaches 21 days (as in Anki). */
    const val MATURE_DAYS = 21.0

    enum class Kind(val label: String) { NEW("New"), LEARNING("Learning"), YOUNG("Young"), MATURE("Mature") }

    fun kindOf(c: Card): Kind = when {
        c.state == Fsrs.NEW || c.reps == 0 -> Kind.NEW
        c.state == Fsrs.LEARNING || c.state == Fsrs.RELEARNING -> Kind.LEARNING
        c.intervalDays >= MATURE_DAYS -> Kind.MATURE
        else -> Kind.YOUNG
    }

    /** What kind of answer a review was, by the interval the card had before it. */
    enum class ReviewKind(val label: String) { LEARN("Learn"), RELEARN("Relearn"), YOUNG("Young"), MATURE("Mature") }

    fun reviewKindOf(r: CardReview, previousLapsed: Boolean = false): ReviewKind = when {
        r.intervalBefore < 1.0 -> if (previousLapsed) ReviewKind.RELEARN else ReviewKind.LEARN
        r.intervalBefore >= MATURE_DAYS -> ReviewKind.MATURE
        else -> ReviewKind.YOUNG
    }

    data class Today(val cards: Int, val reviews: Int, val ms: Long, val again: Int, val matureCorrect: Int, val matureTotal: Int)

    data class Day(val date: LocalDate, val byKind: Map<ReviewKind, Int>, val ms: Long) { val total get() = byKind.values.sum() }

    data class Retention(val youngPassed: Int, val youngTotal: Int, val maturePassed: Int, val matureTotal: Int) {
        val young get() = if (youngTotal == 0) null else youngPassed.toDouble() / youngTotal
        val mature get() = if (matureTotal == 0) null else maturePassed.toDouble() / matureTotal
        val all get() = (youngTotal + matureTotal).takeIf { it > 0 }?.let { (youngPassed + maturePassed).toDouble() / it }
    }

    data class Buttons(val counts: Map<Int, Int>) {
        val total get() = counts.values.sum()
        fun share(grade: Int) = if (total == 0) 0.0 else (counts[grade] ?: 0).toDouble() / total
        /** Share answered without Again: Anki's "correct". */
        val correct get() = if (total == 0) null else 1.0 - share(Fsrs.AGAIN)
    }

    data class Hour(val hour: Int, val reviews: Int, val passed: Int) { val rate get() = if (reviews == 0) null else passed.toDouble() / reviews }

    data class Summary(
        val today: Today,
        val counts: Map<Kind, Int>,
        val suspended: Int,
        /** Due per day from today on (index 0 = today, overdue included). */
        val forecast: List<Int>,
        val overdue: Int,
        val days: List<Day>,
        val intervals: List<Pair<String, Int>>,
        val buttons: Map<Kind, Buttons>,
        val retention: Retention,
        val hours: List<Hour>,
        val streakDays: Int,
        val studiedDays: Int,
        val averageMsPerCard: Long?,
    )

    /** Interval buckets for the histogram: label and the upper bound in days (exclusive). */
    val INTERVAL_BUCKETS = listOf("1 d" to 2.0, "2-3 d" to 4.0, "4-7 d" to 8.0, "1-2 wk" to 15.0, "2-4 wk" to 31.0,
        "1-3 mo" to 91.0, "3-6 mo" to 181.0, "6 mo+" to Double.MAX_VALUE)

    fun day(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    /**
     * Everything at once for [cards] (deleted ones are left out) and their [reviews], looking [daysBack] days back and
     * [daysAhead] days ahead from [now].
     */
    fun summary(cards: List<Card>, reviews: List<CardReview>, now: Long, daysBack: Int = 30, daysAhead: Int = 30,
                zone: ZoneId = ZoneId.systemDefault()): Summary {
        val live = cards.filter { it.deletedAt == null }
        val ids = live.map { it.id }.toSet()
        val log = reviews.filter { it.cardId in ids }.sortedBy { it.at }
        val today = day(now, zone)
        val todayLog = log.filter { day(it.at, zone) == today }

        // A review is a relearn when the card's previous answer was Again on a card that was being reviewed.
        val lapsedBefore = HashMap<String, Boolean>()
        val kinds = log.associate { r ->
            val k = reviewKindOf(r, lapsedBefore[r.cardId] == true)
            lapsedBefore[r.cardId] = r.grade == Fsrs.AGAIN && r.intervalBefore >= 1.0 || (lapsedBefore[r.cardId] == true && r.intervalAfter < 1.0)
            r.id to k
        }

        val matureToday = todayLog.filter { kinds[it.id] == ReviewKind.MATURE }
        val todaySum = Today(
            cards = todayLog.map { it.cardId }.distinct().size, reviews = todayLog.size,
            ms = todayLog.sumOf { (it.durationMs ?: 0L).coerceAtMost(60_000L) },
            again = todayLog.count { it.grade == Fsrs.AGAIN },
            matureCorrect = matureToday.count { it.grade > Fsrs.AGAIN }, matureTotal = matureToday.size,
        )

        val active = live.filter { !it.suspended }
        val counts = Kind.entries.associateWith { k -> active.count { kindOf(it) == k } }

        val forecast = MutableList(daysAhead) { 0 }
        var overdue = 0
        for (c in active) {
            if (kindOf(c) == Kind.NEW) continue
            val d = ChronoUnit.DAYS.between(today, day(c.due, zone)).toInt()
            if (d < 0) overdue++
            val i = d.coerceAtLeast(0)
            if (i < daysAhead) forecast[i]++
        }

        val from = today.minusDays((daysBack - 1).toLong())
        val byDay = log.filter { !day(it.at, zone).isBefore(from) }.groupBy { day(it.at, zone) }
        val days = (0 until daysBack).map { i ->
            val d = from.plusDays(i.toLong())
            val rs = byDay[d].orEmpty()
            Day(d, ReviewKind.entries.associateWith { k -> rs.count { kinds[it.id] == k } }, rs.sumOf { (it.durationMs ?: 0L).coerceAtMost(60_000L) })
        }

        val reviewing = active.filter { kindOf(it) == Kind.YOUNG || kindOf(it) == Kind.MATURE }
        val intervals = INTERVAL_BUCKETS.mapIndexed { i, (label, upper) ->
            val lower = if (i == 0) 0.0 else INTERVAL_BUCKETS[i - 1].second
            label to reviewing.count { it.intervalDays >= lower && it.intervalDays < upper }
        }

        val window = log.filter { !day(it.at, zone).isBefore(from) }
        fun buttonsOf(f: (ReviewKind) -> Boolean) = Buttons((1..4).associateWith { g -> window.count { f(kinds[it.id]!!) && it.grade == g } })
        val buttons = mapOf(
            Kind.LEARNING to buttonsOf { it == ReviewKind.LEARN || it == ReviewKind.RELEARN },
            Kind.YOUNG to buttonsOf { it == ReviewKind.YOUNG },
            Kind.MATURE to buttonsOf { it == ReviewKind.MATURE },
        )
        val young = window.filter { kinds[it.id] == ReviewKind.YOUNG }
        val mature = window.filter { kinds[it.id] == ReviewKind.MATURE }
        val retention = Retention(young.count { it.grade > Fsrs.AGAIN }, young.size, mature.count { it.grade > Fsrs.AGAIN }, mature.size)

        val hours = (0 until 24).map { h ->
            val rs = window.filter { Instant.ofEpochMilli(it.at).atZone(zone).hour == h }
            Hour(h, rs.size, rs.count { it.grade > Fsrs.AGAIN })
        }

        val studied = log.map { day(it.at, zone) }.toSet()
        var streak = 0
        var d = if (today in studied) today else today.minusDays(1)
        while (d in studied) { streak++; d = d.minusDays(1) }
        val timed = log.mapNotNull { it.durationMs?.coerceAtMost(60_000L) }

        return Summary(todaySum, counts, live.count { it.suspended }, forecast, overdue, days, intervals, buttons, retention, hours,
            streak, studied.count { !it.isBefore(from) }, if (timed.isEmpty()) null else timed.sum() / timed.size)
    }
}
