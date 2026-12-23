package app.focusproject

import androidx.test.core.app.ApplicationProvider
import app.focusproject.api.Actions
import app.focusproject.data.*
import app.focusproject.life.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** What is kept in Life and how the screens follow it: nothing missed, nothing done twice, nothing half done. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LifeStoreTest {
    private val app get() = ApplicationProvider.getApplicationContext<FocusApp>()
    private val dao get() = app.db.life()

    private suspend fun shown(what: String, sees: (List<LifeItem>) -> Boolean) = try { withTimeout(10_000) { app.life.items.first(sees) } } catch (e: kotlinx.coroutines.TimeoutCancellationException) { throw AssertionError("The screens never saw: $what. They have ${app.life.items.value.map { it.title }}") }

    @Test fun `the screens follow every kind of change`() = runBlocking {
        val life = app.life; val d = LifeLogic.today()
        val follow = launch(Dispatchers.Default) { life.items.collect {} }
        shown("an empty Life") { it !== LifeStore.NotRead && it.isEmpty() }
        val a = life.put(LifeItem(kind = LifeKind.TASK, title = "A", day = d)); val b = life.put(LifeItem(kind = LifeKind.TASK, title = "B", day = d + 1))
        val l = shown("two tasks") { it.size == 2 }
        assertEquals("newest day first", listOf("B", "A"), l.map { it.title })
        life.put(a.copy(title = "A again"))
        val m = shown("the new title") { x -> x.any { it.title == "A again" } }
        assertEquals(2, m.size); assertSame("a row that did not change is not made anew", l.first { it.id == b.id }, m.first { it.id == b.id })
        life.delete(b.id); shown("the deletion") { it.size == 1 }
        life.restore(b.id); shown("the return") { it.size == 2 }
        // Written with an older time than anything seen: a backup brought back, or a phone whose clock was set back.
        dao.put(LifeItem(id = "old", kind = LifeKind.TASK, title = "From a backup", day = d, createdAt = 1_000, updatedAt = 1_000)); shown("a row with an old time") { it.size == 3 }
        dao.put(dao.item("old")!!.copy(title = "Changed on a clock set back", updatedAt = 900)); shown("a change with an older time still") { x -> x.any { it.title.startsWith("Changed on") } }
        dao.put(dao.item("old")!!.copy(deletedAt = 800, updatedAt = 800)); shown("a deletion with an old time") { it.size == 2 }
        follow.cancel()
        assertEquals("what is stored and what is shown are the same", life.itemsNow(), shown("everything") { it.size == 2 })
    }

    @Test fun `the first wallet and the categories are made once`() = runBlocking {
        val go = CompletableDeferred<Unit>()
        val jobs = (0 until 12).map { async(Dispatchers.Default) { go.await(); app.life.seedMoney() } }; go.complete(Unit); jobs.awaitAll()
        assertEquals(1, dao.ofKind(LifeKind.WALLET).size)
        val c = dao.ofKind(LifeKind.CATEGORY); assertEquals("a category came twice", c.size, c.distinctBy { Triple(it.tag, it.ref, it.title) }.size)
        assertEquals(LifeLogic.defaultCategories.sumOf { 1 + it.third.size }, c.size)
    }

    @Test fun `a bill tapped twice is paid once`() = runBlocking {
        val life = app.life; life.seedMoney(); val d = LifeLogic.today()
        val b = life.put(LifeItem(kind = LifeKind.BILL, title = "Rent", amount = 100.0, tag = "MONTHLY", day = d))
        val paid = (0 until 6).map { async(Dispatchers.Default) { life.payBill(b) } }.awaitAll()
        assertEquals(1, paid.count { it }); assertEquals(1, life.txNow().count { it.note == "Rent" })
        assertEquals(LifeLogic.nextDue(b), dao.item(b.id)!!.day)
        // The next month is another bill to pay.
        assertTrue(life.payBill(dao.item(b.id)!!)); assertEquals(2, life.txNow().count { it.note == "Rent" })
        val once = life.put(LifeItem(kind = LifeKind.BILL, title = "Fine", amount = 5.0, tag = "NONE", day = d))
        assertTrue(life.payBill(once)); assertFalse("paid already", life.payBill(once)); assertEquals("DONE", dao.item(once.id)!!.tag)
        assertFalse("deleted meanwhile", life.payBill(life.put(LifeItem(kind = LifeKind.BILL, title = "Gone", amount = 5.0, tag = "NONE", day = d)).also { life.delete(it.id) }))
    }

    @Test fun `a repeating task ticked twice moves on once`() = runBlocking {
        val life = app.life; val d = LifeLogic.today()
        val t = life.put(LifeItem(kind = LifeKind.TASK, title = "Water the plants", day = d, tag = "DAILY"))
        (0 until 5).map { async(Dispatchers.Default) { life.setDone(t, true) } }.awaitAll()
        val all = dao.ofKind(LifeKind.TASK); assertEquals(2, all.size); assertEquals(d + 1, dao.item(t.id)!!.day); assertEquals(1, all.count { it.flag && it.day == d })
    }

    @Test fun `a balance is right whatever happens to it`() = runBlocking {
        val life = app.life; val r = kotlin.random.Random(3); val d = LifeLogic.today()
        val w = List(3) { life.put(LifeItem(kind = LifeKind.WALLET, title = "W$it", amount = 100.0 * it, extra = "INR")) }
        val have = w.associate { it.id to it.amount }.toMutableMap()
        repeat(150) {
            val a = w[r.nextInt(3)]; val b = w.filter { it.id != a.id }[r.nextInt(2)]; val sum = r.nextInt(1, 5000) / 100.0
            when (r.nextInt(3)) {
                0 -> { life.putTx(MoneyTx(kind = Tx.EXPENSE, walletId = a.id, amount = sum, day = d - r.nextInt(90))); have[a.id] = have[a.id]!! - sum }
                1 -> { life.putTx(MoneyTx(kind = Tx.INCOME, walletId = a.id, amount = sum, day = d - r.nextInt(90))); have[a.id] = have[a.id]!! + sum }
                else -> { life.putTx(MoneyTx(kind = Tx.TRANSFER, walletId = a.id, toWalletId = b.id, amount = sum, day = d)); have[a.id] = have[a.id]!! - sum; have[b.id] = have[b.id]!! + sum }
            }
        }
        val tx = life.txNow(); w.forEach { assertEquals(it.title, have[it.id]!!, LifeLogic.balance(it, tx), 0.001) }
        assertEquals("moving money makes none", have.values.sum(), LifeLogic.total(life.itemsNow(), tx), 0.001)
    }

    @Test fun `what an AI sends is checked before it is saved`() = runBlocking {
        val today = LocalDate.of(2026, 12, 22)
        assertEquals(today.toEpochDay(), LifeActions.day(null, today)); assertEquals(LocalDate.of(2026, 3, 4).toEpochDay(), LifeActions.day("2026-03-04", today))
        assertEquals("a date with a time after it", LocalDate.of(2026, 3, 4).toEpochDay(), LifeActions.day("2026-03-04T10:00", today))
        assertEquals("words are understood too", today.toEpochDay() + 1, LifeActions.day("tomorrow", today))
        assertTrue("nonsense is refused, not saved as today", runCatching { LifeActions.day("2026-13-45", today) }.isFailure)
        fun clock(s: String?) = LifeActions.at(today.toEpochDay(), s)?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalTime().toString() }
        assertEquals("09:30", clock("9:30")); assertEquals("21:30", clock("9:30 pm")); assertEquals("00:15", clock("12:15 am")); assertEquals("07:00", clock("7am")); assertNull(clock(" "))
        assertTrue(runCatching { clock("25:00") }.isFailure); assertTrue(runCatching { clock("soon") }.isFailure)
        // An event, seen again in the agenda with what else there is.
        val all = Actions(app).all.associateBy { it.name }; val d = LifeLogic.today()
        suspend fun run(name: String, vararg a: Pair<String, String>) = all.getValue(name).run(Actions.Args(JsonObject(a.associate { it.first to JsonPrimitive(it.second) }))).toString()
        run("add_life_event", "title" to "Dentist", "date" to LocalDate.ofEpochDay(d + 2).toString(), "time" to "10:00", "place" to "Main Street", "remind_minutes_before" to "30")
        run("add_life_task", "title" to "Call the bank", "date" to LocalDate.ofEpochDay(d + 1).toString())
        run("add_person", "name" to "Asha", "birthday" to "--" + LocalDate.ofEpochDay(d + 3).toString().drop(5)); run("add_person", "name" to "asha", "notes" to "Likes tea")
        val agenda = run("life_agenda")
        listOf("10:00 Dentist at Main Street", "task: Call the bank", "birthday: Asha").forEach { assertTrue("$it is missing in $agenda", it in agenda) }
        val p = dao.ofKind(LifeKind.PERSON).single(); assertEquals("Likes tea", p.body); assertTrue(p.extra.startsWith("--"))
        assertEquals(30, LifePlan.of(dao.ofKind(LifeKind.EVENT).single()).remind.single())
        listOf("add_life_event" to arrayOf("title" to "X", "date" to "someday"), "add_debt" to arrayOf("person" to "Ben", "amount" to "0", "direction" to "OWE"), "list_life" to arrayOf("kind" to "password"), "list_life" to arrayOf("kind" to "doc"))
            .forEach { (n, a) -> assertTrue("$n should refuse ${a.toList()}", runCatching { run(n, *a) }.isFailure) }
        // Two repayments that clear a debt close it.
        app.life.seedMoney(); run("add_debt", "person" to "Ben", "amount" to "50", "direction" to "OWED"); run("repay_debt", "person" to "Ben", "amount" to "20")
        assertFalse(dao.ofKind(LifeKind.DEBT).single().flag); run("repay_debt", "person" to "Ben", "amount" to "30"); assertTrue(dao.ofKind(LifeKind.DEBT).single().flag)
        assertNotNull(run("life_overview"))
    }

    @Test fun aDebtIsPaidBackAndClosesByItself() = runBlocking {
        val life = app.life; life.seedMoney(); val wallet = life.itemsNow().first { it.kind == LifeKind.WALLET }
        val debt = life.put(LifeItem(kind = LifeKind.DEBT, title = "@Asha", amount = 100.0, tag = "OWED", day = LifeLogic.today()))
        val before = LifeLogic.balance(wallet, life.txNow()); val spent = LifeLogic.income(life.txNow(), 0, Long.MAX_VALUE)
        assertEquals(60.0, life.repay(debt, 40.0, wallet.id), 0.001); assertFalse(life.itemsNow().first { it.id == debt.id }.flag)
        assertEquals(0.0, life.repay(debt, 60.0, wallet.id), 0.001); assertTrue(life.itemsNow().first { it.id == debt.id }.flag)
        // The money is in the wallet, but it was not earned.
        assertEquals(before + 100, LifeLogic.balance(wallet, life.txNow()), 0.001); assertEquals(spent, LifeLogic.income(life.txNow(), 0, Long.MAX_VALUE), 0.001)
        assertEquals(setOf("Asha"), life.txNow().filter { it.debtId == debt.id }.map { it.person }.toSet())
    }
}
