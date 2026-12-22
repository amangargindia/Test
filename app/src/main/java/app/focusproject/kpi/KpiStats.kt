package app.focusproject.kpi

import app.focusproject.data.Kpi
import app.focusproject.data.KpiEntry
import app.focusproject.data.KpiKind
import java.time.LocalDate

/** How a recorded day went for a KPI. */
enum class DayResult { GOOD, SLIP, RECORDED }

/**
 * Statistics of one KPI from its daily entries. Pure, so it is tested without a phone.
 *
 * A day is GOOD or a SLIP when the KPI says what good is:
 *  - yes or no: "yes" is good, or for a KPI to avoid, "no" is good;
 *  - a number with a target: at least the target, or for a KPI to avoid, at most the target (a limit);
 *  - a number to avoid without a target: zero is good.
 * A number to reach without a target has no good or bad days (RECORDED); its totals and averages still count.
 */
object KpiStats {
    fun result(kpi: Kpi, value: Double): DayResult = when {
        kpi.kind == KpiKind.YES_NO -> if ((value > 0) != kpi.negative) DayResult.GOOD else DayResult.SLIP
        kpi.target != null -> if (if (kpi.negative) value <= kpi.target else value >= kpi.target) DayResult.GOOD else DayResult.SLIP
        kpi.negative -> if (value <= 0.0) DayResult.GOOD else DayResult.SLIP
        else -> DayResult.RECORDED
    }

    /** Whether good and bad days exist for this KPI (see [result]). */
    fun judged(kpi: Kpi) = kpi.kind == KpiKind.YES_NO || kpi.target != null || kpi.negative

    data class Summary(
        /** Days from the first entry (or creation) to today. */
        val days: Int,
        val recorded: Int,
        val good: Int,
        val slips: Int,
        /** Good days out of recorded days, 0..1; null when nothing is judged or recorded. */
        val rate: Double?,
        /** Good days in a row up to today (today not yet recorded does not break it). */
        val streak: Int,
        val bestStreak: Int,
        /** For numbers: sum, average per recorded day, lowest and highest. */
        val total: Double,
        val average: Double?,
        val min: Double?,
        val max: Double?,
        /** Days since the last slip, for KPIs to avoid; null if there never was one. */
        val sinceSlip: Int?,
        /** Last 7 and 30 days, recorded days only: average (numbers) or share of good days (yes or no). */
        val last7: Double?,
        val last30: Double?,
    )

    fun summary(kpi: Kpi, entries: List<KpiEntry>, today: LocalDate, createdDay: LocalDate? = null): Summary {
        val byDay = entries.filter { it.day <= today.toEpochDay() }.associateBy { it.day }
        val first = listOfNotNull(byDay.keys.minOrNull(), createdDay?.toEpochDay()).minOrNull() ?: today.toEpochDay()
        val days = (today.toEpochDay() - first + 1).toInt().coerceAtLeast(1)
        val values = byDay.values.map { it.value }
        val results = byDay.mapValues { result(kpi, it.value.value) }
        val good = results.values.count { it == DayResult.GOOD }
        val slips = results.values.count { it == DayResult.SLIP }
        val judged = judged(kpi)

        // Streak: back from today (or yesterday when today is not recorded yet), every day GOOD.
        var streak = 0
        var d = today.toEpochDay()
        if (results[d] == null) d--
        while (results[d] == DayResult.GOOD) { streak++; d-- }
        var best = 0; var run = 0
        for (day in first..today.toEpochDay()) {
            if (results[day] == DayResult.GOOD) { run++; best = maxOf(best, run) } else run = 0
        }
        val lastSlip = results.filterValues { it == DayResult.SLIP }.keys.maxOrNull()

        fun window(n: Int): Double? {
            val from = today.toEpochDay() - n + 1
            val inside = byDay.filterKeys { it >= from }
            if (inside.isEmpty()) return null
            return if (kpi.kind == KpiKind.YES_NO) inside.values.count { result(kpi, it.value) == DayResult.GOOD }.toDouble() / inside.size
            else inside.values.map { it.value }.average()
        }

        return Summary(
            days = days, recorded = byDay.size, good = good, slips = slips,
            rate = if (judged && byDay.isNotEmpty()) good.toDouble() / byDay.size else null,
            streak = if (judged) streak else 0, bestStreak = if (judged) best else 0,
            total = values.sum(), average = values.takeIf { it.isNotEmpty() }?.average(),
            min = values.minOrNull(), max = values.maxOrNull(),
            sinceSlip = if (kpi.negative) lastSlip?.let { (today.toEpochDay() - it).toInt() } else null,
            last7 = window(7), last30 = window(30),
        )
    }

    /** "12", "12.5", "0.25": numbers as people write them. */
    fun format(v: Double): String =
        if (v == Math.rint(v) && kotlin.math.abs(v) < 1e12) v.toLong().toString() else "%.2f".format(v).trimEnd('0').trimEnd('.')

    /** How a value reads: "Yes", "No", "12 pages". */
    fun display(kpi: Kpi, v: Double): String =
        if (kpi.kind == KpiKind.YES_NO) (if (v > 0) "Yes" else "No") else format(v) + if (kpi.unit.isNotBlank()) " ${kpi.unit}" else ""

    /** What good means for this KPI, in words. */
    fun goal(kpi: Kpi): String = when {
        kpi.kind == KpiKind.YES_NO -> if (kpi.negative) "Avoid: a good day is \"No\"" else "Do it: a good day is \"Yes\""
        kpi.target != null && kpi.negative -> "Limit: at most ${display(kpi, kpi.target)} a day"
        kpi.target != null -> "Goal: at least ${display(kpi, kpi.target)} a day"
        kpi.negative -> "Avoid: a good day is 0"
        else -> "Measure: tracked without a goal"
    }
}
