package app.rusreader.core

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

enum class Grade(val key: String) { AGAIN("again"), GOOD("good"), KNOW("graduate") }

/** The flashcard rules of Rus Reader (applyCardRating and computeNextSm2Interval on the website, Core.apply_rating on the Kindle). Do not change them here alone. */
object Srs {
    private fun round2(x: Double) = floor(x * 100 + 0.5) / 100

    fun nextInterval(c: Card): Int = when {
        c.interval < 1 -> 1
        c.interval == 1 -> if (c.lapses >= 3) 2 else 3
        else -> max(c.interval + 1, min(365, floor(c.interval * max(1.3, c.ease) + 0.5).toInt()))
    }

    /** What the answer [g] makes of the card, and what happened to it. */
    fun rate(c: Card, g: Grade, today: String, needed: Int, full: Boolean = false): Pair<Card, Outcome> = when {
        // With every learning place taken, a forgotten word stays Known and only comes back today ([full]).
        g == Grade.AGAIN && full && c.status == "known" -> c.copy(lapses = c.lapses + 1, ease = max(1.3, round2(c.ease - 0.2)), interval = 0, last = "", next = today) to Outcome.KEPT
        g == Grade.AGAIN -> c.copy(lapses = c.lapses + 1, ease = max(1.3, round2(c.ease - 0.2)), interval = 0, last = "", next = today, reps = 0, status = "learning") to Outcome.AGAIN
        g == Grade.KNOW -> {
            val iv = max(c.interval, if (c.lapses >= 3) 4 else 7)
            c.copy(status = "known", reps = max(c.reps, needed), interval = iv, next = Days.add(today, iv), last = today) to Outcome.GRADUATED
        }
        c.status == "learning" -> {
            val reps = if (c.last != today) c.reps + 1 else c.reps
            if (reps >= needed) { val iv = if (c.lapses >= 3) 2 else 3; c.copy(status = "known", reps = reps, last = today, interval = iv, next = Days.add(today, iv)) to Outcome.GRADUATED }
            else c.copy(reps = reps, last = today, interval = 1, next = Days.add(today, 1)) to Outcome.STEP
        }
        c.last != today -> {
            val up = c.copy(reps = c.reps + 1, ease = min(3.0, round2(c.ease + 0.05)))
            val iv = nextInterval(up)
            up.copy(interval = iv, next = Days.add(today, iv), last = today) to Outcome.ADVANCED
        }
        else -> c to Outcome.SAME_DAY
    }

    /** What choosing a status does to the card. A word set to Learning waits for a place, which the website gives it. */
    fun afterStatus(c: Card, to: String, today: String, needed: Int): Card = when (to) {
        "known" -> { val iv = max(c.interval, 7); c.copy(status = "known", reps = max(c.reps, needed), interval = iv, next = Days.add(today, iv), last = today) }
        "learning" -> if (c.status == "learning") c else c.copy(status = Status.QUEUED)
        else -> c.copy(status = if (to == "ignored") "ignored" else "new", reps = 0, interval = 0, next = "", last = "")
    }

    enum class Outcome(val key: String) { AGAIN("again"), KEPT("again_kept_known"), GRADUATED("graduated"), STEP("learning_step"), ADVANCED("known_advanced"), SAME_DAY("known_same_day") }
}
