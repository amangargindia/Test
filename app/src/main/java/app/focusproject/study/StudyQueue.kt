package app.focusproject.study

import app.focusproject.data.Card

/**
 * The order of one study session. Cards in learning come first when due, then reviews, with new
 * cards mixed in (one after every [newEvery] reviews) up to [newLimit]. A card and its reverse are
 * not shown in the same session. Cards still learning come back later in the session.
 */
class StudyQueue(pool: List<Card>, now: Long, newLimit: Int, private val newEvery: Int = 4) {
    private val learning = ArrayList<Card>()
    private val main = ArrayDeque<Card>()
    private val shownPairs = HashSet<String>()
    var answered = 0; private set

    init {
        val active = pool.filter { !it.suspended && it.deletedAt == null }
        val due = active.filter { it.state != Fsrs.NEW && it.due <= now }.sortedWith(compareBy({ it.state == Fsrs.REVIEW }, { it.due }))
        val new = active.filter { it.state == Fsrs.NEW }.sortedBy { it.createdAt }.let(::onePerPair).take(newLimit.coerceAtLeast(0))
        val reviews = ArrayDeque(due); val fresh = ArrayDeque(new)
        var sinceNew = 0
        while (reviews.isNotEmpty() || fresh.isNotEmpty()) {
            if (fresh.isNotEmpty() && (reviews.isEmpty() || sinceNew >= newEvery)) { main.addLast(fresh.removeFirst()); sinceNew = 0 }
            else { main.addLast(reviews.removeFirst()); sinceNew++ }
        }
    }

    /** New cards: if both sides of a pair are new, only the front comes today. */
    private fun onePerPair(cards: List<Card>): List<Card> {
        val ids = cards.map { it.id }.toSet()
        return cards.filter { it.reverseOf == null || it.reverseOf !in ids }
    }

    private fun pair(c: Card) = c.reverseOf ?: c.id

    val remaining: Int get() = main.size + learning.size

    /** The next card, or null when the session is over. A learning card waits until due unless nothing else is left. */
    fun next(now: Long): Card? {
        learning.sortBy { it.due }
        learning.firstOrNull()?.takeIf { it.due <= now }?.let { return it }
        while (main.isNotEmpty()) {
            val c = main.first()
            if (pair(c) in shownPairs && c.id !in shownIds) { main.removeFirst(); continue }
            return c
        }
        return learning.firstOrNull()
    }

    private val shownIds = HashSet<String>()

    /** Records that [before] was answered and became [after]. */
    fun answer(before: Card, after: Card, now: Long, sameSessionMs: Long = 60 * 60_000L) {
        answered++
        shownPairs += pair(before); shownIds += before.id
        main.removeAll { it.id == before.id }
        learning.removeAll { it.id == before.id }
        if (after.state == Fsrs.LEARNING || after.state == Fsrs.RELEARNING) {
            if (after.due - now <= sameSessionMs) learning += after
        }
    }
}
