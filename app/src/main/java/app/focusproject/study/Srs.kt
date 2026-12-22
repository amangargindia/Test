package app.focusproject.study

import app.focusproject.data.Card
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Spaced repetition, a variant of SM-2 with four answers (again, hard, good, easy).
 * New cards step through 1 minute and 10 minutes before graduating to days.
 */
object Srs {
    const val AGAIN = 1; const val HARD = 2; const val GOOD = 3; const val EASY = 4
    private const val MIN = 60_000L
    private const val DAY = 24 * 60 * MIN
    private const val MIN_EASE = 1.3

    fun label(grade: Int) = when (grade) { AGAIN -> "Again"; HARD -> "Hard"; GOOD -> "Good"; else -> "Easy" }

    /** The card after answering [grade] at time [now]. */
    fun answer(card: Card, grade: Int, now: Long = System.currentTimeMillis()): Card {
        val learning = card.intervalDays < 1.0
        var ease = card.ease
        var interval: Double
        var lapses = card.lapses
        val dueIn: Long
        if (learning) {
            when (grade) {
                AGAIN -> { interval = 0.0; dueIn = 1 * MIN }
                HARD -> { interval = 0.0; dueIn = 6 * MIN }
                GOOD -> if (card.reps == 0) { interval = 0.0; dueIn = 10 * MIN } else { interval = 1.0; dueIn = DAY }
                else -> { interval = 4.0; dueIn = 4 * DAY }
            }
        } else {
            when (grade) {
                AGAIN -> { lapses++; ease = max(MIN_EASE, ease - 0.2); interval = 0.0; dueIn = 10 * MIN }
                HARD -> { ease = max(MIN_EASE, ease - 0.15); interval = max(card.intervalDays + 1, card.intervalDays * 1.2); dueIn = (interval * DAY).roundToLong() }
                GOOD -> { interval = max(card.intervalDays + 1, card.intervalDays * ease); dueIn = (interval * DAY).roundToLong() }
                else -> { ease += 0.15; interval = max(card.intervalDays + 2, card.intervalDays * ease * 1.3); dueIn = (interval * DAY).roundToLong() }
            }
        }
        return card.copy(
            intervalDays = interval, ease = ease, lapses = lapses, reps = card.reps + 1,
            due = now + dueIn, lastReviewedAt = now, updatedAt = now,
        )
    }

    /** Short text for when the card would come back, shown on each answer button. */
    fun preview(card: Card, grade: Int, now: Long = System.currentTimeMillis()): String {
        val ms = answer(card, grade, now).due - now
        return when {
            ms < 60 * MIN -> "${ms / MIN} min"
            ms < DAY -> "${ms / (60 * MIN)} h"
            ms < 30 * DAY -> "${(ms + DAY / 2) / DAY} d"
            ms < 365 * DAY -> "${"%.1f".format(ms / (30.0 * DAY))} mo"
            else -> "${"%.1f".format(ms / (365.0 * DAY))} y"
        }
    }
}
