package app.focusproject

import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import app.focusproject.life.LifeLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** The category filled in while a payment's note is typed: the right one, and without reading every earlier payment for each letter. */
class GuessTest {
    private fun tx(note: String, category: String?, kind: String = Tx.EXPENSE) = MoneyTx(kind = kind, walletId = "w", categoryId = category, amount = 1.0, day = 1, note = note)

    @Test fun theSameWordsBefore() {
        val all = listOf(tx("Taxi home", "travel"), tx("Lunch at the cafe", "food"), tx("Cafe with Asha", "food"), tx("Cafe", "work"), tx("Salary", "job", Tx.INCOME), tx("Taxi", null))
        fun g(note: String, kind: String = Tx.EXPENSE) = LifeLogic.guessCategory(note, kind, all)
        assertEquals("travel", g("taxi")); assertEquals("travel", g("TAXI, home!")); assertEquals("work", g("cafe")); assertEquals("food", g("cafe lunch"))
        assertEquals(null, g("salary")); assertEquals("job", g("salary", Tx.INCOME)); assertEquals(null, g("the")); assertEquals(null, g("bus")); assertEquals(null, LifeLogic.guessCategory("taxi", Tx.EXPENSE, emptyList()))
    }

    /** A payment that was just added, or put under another category, counts at once: the list is a new one then. */
    @Test fun aNewPaymentCountsAtOnce() {
        val before = listOf(tx("Gym", "sport")); assertEquals("sport", LifeLogic.guessCategory("gym", Tx.EXPENSE, before))
        assertEquals("health", LifeLogic.guessCategory("gym", Tx.EXPENSE, before.map { it.copy(categoryId = "health") })); assertEquals("sport", LifeLogic.guessCategory("gym", Tx.EXPENSE, before))
    }

    /** The same answer as reading all payments one by one, which is what it did before 1.31. */
    @Test fun nothingIsGuessedDifferently() {
        val r = Random(4); val words = "taxi home lunch cafe rent bus gym book shop milk the with asha phone bill".split(' ')
        fun note() = List(1 + r.nextInt(4)) { words[r.nextInt(words.size)] }.joinToString(" ")
        val all = List(3000) { tx(note(), if (r.nextInt(20) == 0) null else "c${r.nextInt(9)}", if (r.nextInt(4) == 0) Tx.INCOME else Tx.EXPENSE) }
        fun wordsOf(s: String) = s.lowercase().split(' ').filter { it.length > 2 && it !in setOf("the", "and", "for", "with", "from") }.toSet()
        fun scores(note: String, kind: String): Map<String, Double> { val w = wordsOf(note); return all.filter { it.kind == kind && it.categoryId != null }.map { it.categoryId!! to wordsOf(it.note) }.filter { (_, x) -> x.any { it in w } }
            .groupBy({ it.first }, { (_, x) -> if (x == w) 3.0 else x.count { it in w }.toDouble() / maxOf(x.size, w.size) }).mapValues { it.value.sum() } }
        repeat(300) { val n = note(); val kind = if (it % 3 == 0) Tx.INCOME else Tx.EXPENSE; val s = scores(n, kind); val g = LifeLogic.guessCategory(n, kind, all)
            if (s.isEmpty()) assertEquals(n, null, g) else assertTrue("$n: $g of $s", s.getValue(g!!) > s.values.max() - 1e-6) }
    }

    /** Years of payments: a letter costs far less than reading them all, which is done once. */
    @Test fun aLetterDoesNotReadEverything() {
        val r = Random(5); val all = List(60_000) { tx("Payment ${r.nextInt(30_000)} at shop ${r.nextInt(500)}", "c${it % 30}") }
        fun time(f: () -> Unit): Long { val t = System.nanoTime(); f(); return System.nanoTime() - t }
        val first = time { LifeLogic.guessCategory("payment", Tx.EXPENSE, all) }; val letters = List(20) { time { LifeLogic.guessCategory("4${it}7", Tx.EXPENSE, all) } }.sorted()
        assertTrue("a letter takes ${letters[10] / 1000} us, reading all of them ${first / 1000} us", letters[10] < first / 20)
    }
}
