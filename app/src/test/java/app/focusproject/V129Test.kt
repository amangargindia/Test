package app.focusproject

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.focusproject.data.MIGRATION_17_18
import app.focusproject.data.AppDatabase
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import app.focusproject.life.LifeDay
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifeReminders
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class V129Test {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)
    private val app get() = ApplicationProvider.getApplicationContext<FocusApp>()
    private val today = LocalDate.of(2026, 12, 21).toEpochDay()

    @Test fun migration15to16KeepsTransactions() {
        helper.createDatabase("m16.db", 15).apply {
            execSQL("INSERT INTO money_tx (id,kind,walletId,amount,day,note,person,eventTag,createdAt,updatedAt) VALUES ('t','EXPENSE','w',5.0,1,'x','','',1,1)")
            close()
        }
        helper.runMigrationsAndValidate("m16.db", 16, true).close()
        val db = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java, "m16.db").addMigrations(MIGRATION_17_18).allowMainThreadQueries().build()
        runBlocking { val t = db.life().liveTx().single(); assertEquals(5.0, t.amount, 0.0); assertFalse(t.excluded) }
        db.close()
    }

    @Test fun excludedTransactionsLeaveReportsButMoveTheWallet() {
        val w = LifeItem(id = "w", kind = LifeKind.WALLET, title = "Cash", amount = 100.0)
        val tx = listOf(MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 30.0, day = today), MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 20.0, day = today, excluded = true),
            MoneyTx(kind = Tx.INCOME, walletId = "w", amount = 7.0, day = today, excluded = true))
        assertEquals(30.0, LifeLogic.spent(tx, null, today, today), 0.0)
        assertEquals(0.0, LifeLogic.income(tx, today, today), 0.0)
        assertEquals(57.0, LifeLogic.balance(w, tx), 0.0)
        assertEquals(30.0, LifeDay.build(listOf(w), tx, today).spent, 0.0)
    }

    @Test fun transfersNeverChangeTheTotalAndBalancesAddUp() {
        val r = Random(42)
        val wallets = (0 until 4).map { LifeItem(id = "w$it", kind = LifeKind.WALLET, title = "W$it", amount = r.nextInt(0, 5000).toDouble()) }
        val tx = (0 until 400).map {
            val k = listOf(Tx.EXPENSE, Tx.INCOME, Tx.TRANSFER)[r.nextInt(3)]; val a = wallets[r.nextInt(4)]; var b = wallets[r.nextInt(4)]
            if (k == Tx.TRANSFER && a.id == b.id) b = wallets[(wallets.indexOf(a) + 1) % 4]
            MoneyTx(kind = k, walletId = a.id, toWalletId = if (k == Tx.TRANSFER) b.id else null, amount = r.nextInt(1, 900).toDouble(), day = today - r.nextInt(0, 100))
        }
        val flows = tx.sumOf { if (it.kind == Tx.INCOME) it.amount else if (it.kind == Tx.EXPENSE) -it.amount else 0.0 }
        assertEquals(wallets.sumOf { it.amount } + flows, LifeLogic.total(wallets, tx), 0.001)
        assertEquals(wallets.sumOf { it.amount } + flows, wallets.sumOf { LifeLogic.balance(it, tx) }, 0.001)
    }

    @Test fun budgetsCountSubcategories() {
        val cats = listOf(LifeItem(id = "f", kind = LifeKind.CATEGORY, title = "Food", tag = Tx.EXPENSE), LifeItem(id = "r", kind = LifeKind.CATEGORY, title = "Restaurants", tag = Tx.EXPENSE, ref = "f"), LifeItem(id = "o", kind = LifeKind.CATEGORY, title = "Other", tag = Tx.EXPENSE))
        val tx = listOf(MoneyTx(kind = Tx.EXPENSE, walletId = "w", categoryId = "r", amount = 40.0, day = today), MoneyTx(kind = Tx.EXPENSE, walletId = "w", categoryId = "f", amount = 10.0, day = today), MoneyTx(kind = Tx.EXPENSE, walletId = "w", categoryId = "o", amount = 99.0, day = today))
        assertEquals(50.0, LifeLogic.spent(tx, LifeLogic.childrenOf(cats, "f"), today, today), 0.0)
        assertEquals("Food / Restaurants", LifeLogic.categoryPath(cats.associateBy { it.id }, "r"))
    }

    @Test fun tagsWordsAndStreak() {
        assertEquals(listOf("family", "work-life"), LifeDay.tags("Dinner #Family and #work-life, #family again. Not a&#39;tag, issue#5"))
        assertEquals(4, LifeDay.words("one  two\nthree four"))
        val e = { d: Long -> LifeItem(kind = LifeKind.JOURNAL, day = d, body = "x") }
        assertEquals(3, LifeDay.writingStreak(listOf(e(today), e(today - 1), e(today - 2), e(today - 4)), today))
        assertEquals(2, LifeDay.writingStreak(listOf(e(today - 1), e(today - 2)), today))
        assertEquals(0, LifeDay.writingStreak(listOf(e(today - 3)), today))
    }

    @Test fun daySummaryGathersEverything() {
        val items = listOf(
            LifeItem(kind = LifeKind.JOURNAL, day = today, body = "today"), LifeItem(kind = LifeKind.JOURNAL, day = today - 365, body = "last year"),
            LifeItem(kind = LifeKind.TASK, day = today, title = "Call", flag = true), LifeItem(kind = LifeKind.TASK, day = today + 1, title = "Tomorrow"),
            LifeItem(kind = LifeKind.PERSON, title = "Asha", extra = "21-12-1990"), LifeItem(kind = LifeKind.SLIP, day = today, title = "Sugar"),
        )
        val s = LifeDay.build(items, listOf(MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 12.0, day = today)), today)
        assertEquals("today", s.journal?.body); assertEquals(1, s.tasks.size); assertEquals(1, s.birthdays.size); assertEquals(1, s.onThisDay.size); assertEquals(12.0, s.spent, 0.0)
        assertEquals("Spent 12. 1 task done. 1 slip.", LifeDay.line(s))
    }

    @Test fun remindersSayTheRightThings() {
        val items = listOf(
            LifeItem(kind = LifeKind.BILL, title = "Rent", amount = 9000.0, day = today + 1, tag = "MONTHLY"), LifeItem(kind = LifeKind.BILL, title = "Far", day = today + 9),
            LifeItem(kind = LifeKind.BILL, title = "Paid", day = today, tag = "DONE"), LifeItem(kind = LifeKind.PERSON, title = "Asha", extra = "22-12-1990"),
            LifeItem(id = "t", kind = LifeKind.TRACKER, title = "Water", tag = "COUNT"), LifeItem(kind = LifeKind.BADHABIT, title = "Sugar", tag = "ACTIVE", day = today - 5),
        )
        val morning = LifeReminders.compose(items, today, false)
        assertTrue(morning.any { it.startsWith("Bill due tomorrow: Rent") }); assertTrue(morning.any { it.contains("Birthday tomorrow: Asha (turns 36)") })
        assertEquals(2, morning.size)
        val night = LifeReminders.compose(items, today, true)
        assertTrue(night.contains("No journal entry yet today.")); assertTrue(night.any { it.startsWith("Not logged: Water") }); assertTrue(night.any { it.contains("5 clean days") })
        assertTrue(LifeReminders.compose(items + LifeItem(kind = LifeKind.JOURNAL, day = today) + LifeItem(kind = LifeKind.TRACK, ref = "t", day = today), today, true).none { it.startsWith("No journal") || it.startsWith("Not logged") })
    }

    @Test fun deletedThingsCanAlwaysBeBroughtBack() = runBlocking {
        val a = app
        val i = a.life.put(LifeItem(kind = LifeKind.FIND, title = "Article"))
        a.life.seedMoney(); a.life.logMoney(Tx.EXPENSE, 5.0, null, null, "gum", LifeLogic.today())
        val t = a.life.tx.first { it.isNotEmpty() }.first()
        a.life.delete(i.id); a.life.deleteTx(t.id)
        val (di, dt) = a.life.deletedRecent()
        assertTrue(di.any { it.id == i.id }); assertTrue(dt.any { it.id == t.id })
        a.life.restore(i.id); a.life.restoreTx(t.id)
        assertTrue(a.life.deletedRecent().let { (x, y) -> x.none { it.id == i.id } && y.none { it.id == t.id } })
    }

    @Test fun payingABillMovesItAndLogsTheTransaction() = runBlocking {
        val a = app
        a.life.seedMoney()
        val bill = a.life.put(LifeItem(kind = LifeKind.BILL, title = "Phone", amount = 499.0, day = today, tag = "MONTHLY"))
        a.life.payBill(bill)
        assertEquals(LocalDate.of(2027, 1, 21).toEpochDay(), a.db.life().item(bill.id)!!.day)
        assertTrue(a.db.life().liveTx().any { it.billId == bill.id && it.amount == 499.0 })
        val once = a.life.put(LifeItem(kind = LifeKind.BILL, title = "Fine", amount = 10.0, day = today, tag = "NONE"))
        a.life.payBill(once)
        assertEquals("DONE", a.db.life().item(once.id)!!.tag)
    }
}
