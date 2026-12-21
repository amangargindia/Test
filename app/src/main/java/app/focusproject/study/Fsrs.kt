package app.focusproject.study

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * FSRS-5, the Free Spaced Repetition Scheduler (the algorithm Anki uses). Each card has a
 * stability (days until recall falls to 90%) and a difficulty (1 to 10). Reviews update both, and
 * the next interval is chosen so recall at review time matches [Params.retention].
 *
 * Everything here is a pure function of the card's review history, so any device that has the
 * same reviews computes exactly the same schedule. That is what makes merging reviews done on
 * another device (such as a Kindle) safe: replay them all in time order.
 */
object Fsrs {
    const val AGAIN = 1; const val HARD = 2; const val GOOD = 3; const val EASY = 4

    const val NEW = "NEW"; const val LEARNING = "LEARNING"; const val REVIEW = "REVIEW"; const val RELEARNING = "RELEARNING"

    /** The published FSRS-5 default weights, trained on millions of reviews. */
    val DEFAULT_W = doubleArrayOf(
        0.40255, 1.18385, 3.173, 15.69105, 7.1949, 0.5345, 1.4604, 0.0046, 1.54575, 0.1192,
        1.01925, 1.9395, 0.11, 0.29605, 2.2698, 0.2315, 2.9898, 0.51655, 0.6621,
    )
    private const val DECAY = -0.5
    private const val FACTOR = 19.0 / 81.0
    private const val MIN = 60_000L
    private const val DAY = 86_400_000L

    data class Params(
        /** Wanted chance of remembering a card when it comes back (0.7 to 0.97). */
        val retention: Double = 0.9,
        val maxIntervalDays: Int = 36_500,
        /** New cards: minutes between first answers before they graduate. */
        val learningStepsMin: List<Int> = listOf(1, 10),
        /** Forgotten cards: minutes before they return to day intervals. */
        val relearningStepsMin: List<Int> = listOf(10),
        val fuzz: Boolean = true,
        val w: DoubleArray = DEFAULT_W,
    )

    /** Scheduling state of one card. */
    data class State(
        val state: String = NEW,
        val stability: Double = 0.0,
        val difficulty: Double = 0.0,
        val step: Int = 0,
        val due: Long = 0,
        val lastReview: Long? = null,
        val reps: Int = 0,
        val lapses: Int = 0,
        /** Days until due, as last scheduled (0 while learning). */
        val intervalDays: Double = 0.0,
    )

    /** Probability of recall after [days] for a card of [stability]. */
    fun retrievability(days: Double, stability: Double): Double =
        if (stability <= 0) 0.0 else (1 + FACTOR * days / stability).pow(DECAY)

    fun nextIntervalDays(stability: Double, p: Params): Int {
        val raw = stability / FACTOR * (p.retention.pow(1 / DECAY) - 1)
        return raw.roundToInt().coerceIn(1, p.maxIntervalDays)
    }

    private fun initStability(g: Int, w: DoubleArray) = max(w[g - 1], 0.1)
    private fun initDifficulty(g: Int, w: DoubleArray) = (w[4] - exp(w[5] * (g - 1)) + 1).coerceIn(1.0, 10.0)

    private fun nextDifficulty(d: Double, g: Int, w: DoubleArray): Double {
        val delta = -w[6] * (g - 3)
        val damped = d + delta * (10 - d) / 9
        val reverted = w[7] * initDifficulty(EASY, w) + (1 - w[7]) * damped
        return reverted.coerceIn(1.0, 10.0)
    }

    private fun recallStability(d: Double, s: Double, r: Double, g: Int, w: DoubleArray): Double {
        val hard = if (g == HARD) w[15] else 1.0
        val easy = if (g == EASY) w[16] else 1.0
        return s * (exp(w[8]) * (11 - d) * s.pow(-w[9]) * (exp(w[10] * (1 - r)) - 1) * hard * easy + 1)
    }

    private fun forgetStability(d: Double, s: Double, r: Double, w: DoubleArray): Double =
        min(w[11] * d.pow(-w[12]) * ((s + 1).pow(w[13]) - 1) * exp(w[14] * (1 - r)), s)

    /** Same-day reviews (learning steps) change stability less. */
    private fun shortTermStability(s: Double, g: Int, w: DoubleArray): Double = s * exp(w[17] * (g - 3 + w[18]))

    /** A deterministic fuzz in [-f, f] days so cards added together do not all return on one day. */
    private fun fuzzed(days: Int, seed: String, p: Params): Int {
        if (!p.fuzz || days < 3) return days
        val range = when { days < 7 -> 1; days < 20 -> max(1, (days * 0.15).roundToInt()); else -> max(2, (days * 0.05).roundToInt()) }
        val h = (seed.hashCode().toLong() and 0x7fffffff) % (2 * range + 1) - range
        return (days + h.toInt()).coerceIn(2, p.maxIntervalDays)
    }

    /**
     * The card after an answer of [g] at [now]. [seed] (card id plus review count) makes the fuzz
     * reproducible.
     */
    fun review(s: State, g: Int, now: Long, p: Params = Params(), seed: String = ""): State {
        require(g in AGAIN..EASY) { "Grade must be 1 to 4" }
        val w = p.w
        val elapsedDays = s.lastReview?.let { max(0.0, (now - it) / DAY.toDouble()) } ?: 0.0
        val reps = s.reps + 1
        fun learningStep(steps: List<Int>, step: Int, state: String, stab: Double, diff: Double): State {
            val mins = steps.getOrElse(step) { steps.lastOrNull() ?: 10 }
            return State(state, stab, diff, step, now + mins * MIN, now, reps, s.lapses, 0.0)
        }
        fun graduate(stab: Double, diff: Double, minDays: Int = 1, lapses: Int = s.lapses): State {
            val days = fuzzed(max(minDays, nextIntervalDays(stab, p)), seed, p)
            return State(REVIEW, stab, diff, 0, now + days * DAY, now, reps, lapses, days.toDouble())
        }

        return when (s.state) {
            NEW -> {
                val stab = initStability(g, w); val diff = initDifficulty(g, w)
                val steps = p.learningStepsMin
                when {
                    g == EASY || steps.isEmpty() -> graduate(stab, diff)
                    g == AGAIN -> learningStep(steps, 0, LEARNING, stab, diff)
                    g == HARD -> State(LEARNING, stab, diff, 0, now + hardDelay(steps, 0) * MIN, now, reps, s.lapses, 0.0)
                    else -> if (steps.size > 1) learningStep(steps, 1, LEARNING, stab, diff) else graduate(stab, diff)
                }
            }
            LEARNING, RELEARNING -> {
                val steps = if (s.state == LEARNING) p.learningStepsMin else p.relearningStepsMin
                // A learning card left for a day or more is treated like a review.
                val stab = if (elapsedDays >= 1) recallOrForget(s, g, elapsedDays, w) else shortTermStability(s.stability, g, w)
                val diff = nextDifficulty(s.difficulty, g, w)
                when (g) {
                    AGAIN -> learningStep(steps, 0, s.state, stab, diff)
                    HARD -> State(s.state, stab, diff, s.step, now + hardDelay(steps, s.step) * MIN, now, reps, s.lapses, 0.0)
                    GOOD -> if (s.step + 1 < steps.size) learningStep(steps, s.step + 1, s.state, stab, diff) else graduate(stab, diff)
                    else -> graduate(stab, diff, minDays = if (s.state == LEARNING) 2 else 1)
                }
            }
            else -> { // REVIEW
                val r = retrievability(elapsedDays, s.stability)
                val diff = nextDifficulty(s.difficulty, g, w)
                if (g == AGAIN) {
                    val stab = forgetStability(s.difficulty, s.stability, r, w)
                    val steps = p.relearningStepsMin
                    if (steps.isEmpty()) graduate(stab, diff, lapses = s.lapses + 1)
                    else State(RELEARNING, stab, diff, 0, now + steps[0] * MIN, now, reps, s.lapses + 1, 0.0)
                } else {
                    val hardS = recallStability(s.difficulty, s.stability, r, HARD, w)
                    val goodS = recallStability(s.difficulty, s.stability, r, GOOD, w)
                    val easyS = recallStability(s.difficulty, s.stability, r, EASY, w)
                    // Keep the answers in order: hard <= good < easy.
                    var hardI = nextIntervalDays(hardS, p)
                    var goodI = nextIntervalDays(goodS, p)
                    hardI = min(hardI, goodI)
                    goodI = max(goodI, hardI + 1)
                    val easyI = max(nextIntervalDays(easyS, p), goodI + 1)
                    val (stab, days) = when (g) { HARD -> hardS to hardI; GOOD -> goodS to goodI; else -> easyS to easyI }
                    val f = fuzzed(days, seed, p).coerceAtLeast(if (g == HARD) 1 else 2)
                    State(REVIEW, stab, diff, 0, now + f * DAY, now, reps, s.lapses, f.toDouble())
                }
            }
        }
    }

    private fun recallOrForget(s: State, g: Int, days: Double, w: DoubleArray): Double {
        val r = retrievability(days, s.stability)
        return if (g == AGAIN) forgetStability(s.difficulty, s.stability, r, w) else recallStability(s.difficulty, s.stability, r, g, w)
    }

    private fun hardDelay(steps: List<Int>, step: Int): Int {
        val cur = steps.getOrElse(step) { steps.lastOrNull() ?: 10 }
        val next = steps.getOrNull(step + 1)
        return if (step == 0 && next != null) (cur + next) / 2 else (cur * 1.5).roundToInt().coerceAtMost(cur + 24 * 60)
    }

    /** Rebuilds a card's state from its whole history of (time, grade) answers. */
    fun replay(cardId: String, reviews: List<Pair<Long, Int>>, p: Params = Params(), createdAt: Long = 0): State =
        reviews.sortedBy { it.first }.foldIndexed(State(due = createdAt)) { i, s, (at, g) -> review(s, g, at, p, "$cardId:$i") }

    /** Text for how long until a card returns, for the answer buttons. */
    fun describe(ms: Long): String = when {
        ms < 60 * MIN -> "${max(1, ms / MIN)} min"
        ms < DAY -> "${(ms + 30 * MIN) / (60 * MIN)} h"
        ms < 30 * DAY -> "${(ms + DAY / 2) / DAY} d"
        ms < 365 * DAY -> "${"%.1f".format(ms / (30.0 * DAY))} mo"
        else -> "${"%.1f".format(ms / (365.0 * DAY))} y"
    }
}
