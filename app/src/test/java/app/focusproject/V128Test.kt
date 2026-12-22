package app.focusproject

import androidx.test.core.app.ApplicationProvider
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import app.focusproject.life.LifeExport
import app.focusproject.life.LifeLogic
import app.focusproject.life.DayFacts
import app.focusproject.life.LifeDay
import app.focusproject.life.LifeReport
import app.focusproject.life.LifeVault
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class V128Test {
    private fun app() = ApplicationProvider.getApplicationContext<FocusApp>()
    private fun wallet(id: String = "w", amount: Double = 1000.0) = LifeItem(id = id, kind = LifeKind.WALLET, title = "Cash", amount = amount)

    @Test fun amountsAreReadFromSpeech() {
        assertEquals(450.0, LifeLogic.parseAmount("450")!!, 0.0)
        assertEquals(1250.5, LifeLogic.parseAmount("1,250.50")!!, 0.0)
        assertEquals(300.0, LifeLogic.parseAmount("rupees 300 only")!!, 0.0)
        assertNull(LifeLogic.parseAmount("nothing"))
    }

    @Test fun walletBalanceFollowsTransactions() {
        val tx = listOf(
            MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 100.0, day = 1),
            MoneyTx(kind = Tx.INCOME, walletId = "w", amount = 50.0, day = 1),
            MoneyTx(kind = Tx.TRANSFER, walletId = "w", toWalletId = "v", amount = 200.0, day = 1),
        )
        assertEquals(750.0, LifeLogic.balance(wallet(), tx), 0.001)
        assertEquals(200.0, LifeLogic.balance(wallet("v", 0.0), tx), 0.001)
        assertEquals(950.0, LifeLogic.total(listOf(wallet(), wallet("v", 0.0)), tx), 0.001)
    }

    @Test fun hiddenWalletsAreLeftOutOfTheTotal() {
        val items = listOf(wallet(), wallet("v", 500.0).copy(flag = true))
        assertEquals(1000.0, LifeLogic.total(items, emptyList()), 0.001)
    }

    @Test fun debtsShrinkWithRepayments() {
        val d = LifeItem(id = "d", kind = LifeKind.DEBT, title = "Ravi", amount = 1000.0, tag = "OWED")
        assertEquals(600.0, LifeLogic.debtOpen(d, listOf(MoneyTx(kind = Tx.INCOME, walletId = "w", amount = 400.0, day = 1, debtId = "d"))), 0.001)
    }

    @Test fun billsRepeat() {
        val day = LocalDate.of(2026, 1, 31).toEpochDay()
        assertEquals(LocalDate.of(2026, 2, 28).toEpochDay(), LifeLogic.nextDue(LifeItem(kind = LifeKind.BILL, tag = "MONTHLY", day = day)))
        assertNull(LifeLogic.nextDue(LifeItem(kind = LifeKind.BILL, tag = "NONE", day = day)))
    }

    @Test fun birthdaysInSeveralFormats() {
        assertEquals(Triple(3, 14, 1990), LifeLogic.birthday(LifeItem(kind = LifeKind.PERSON, extra = "1990-03-14")))
        assertEquals(Triple(3, 14, 1990), LifeLogic.birthday(LifeItem(kind = LifeKind.PERSON, extra = "14-03-1990")))
        assertEquals(Triple(3, 14, null), LifeLogic.birthday(LifeItem(kind = LifeKind.PERSON, extra = "14-03")))
        assertNull(LifeLogic.birthday(LifeItem(kind = LifeKind.PERSON, extra = "soon")))
        val next = LifeLogic.nextBirthday(LifeItem(kind = LifeKind.PERSON, extra = "14-03-1990"), LocalDate.of(2026, 3, 15))!!
        assertEquals(LocalDate.of(2027, 3, 14), next.first); assertEquals(37, next.second)
    }

    @Test fun peopleAreFoundInEntries() {
        val p = LifeItem(kind = LifeKind.PERSON, title = "Asha")
        val e = listOf(LifeItem(kind = LifeKind.JOURNAL, body = "Lunch with @Asha today"), LifeItem(kind = LifeKind.JOURNAL, body = "Ashan came"), LifeItem(kind = LifeKind.JOURNAL, body = "asha called"))
        assertEquals(2, LifeLogic.mentions(e, p).size)
    }

    @Test fun periodsCoverWholeMonthWeekYear() {
        val (f, t) = LifeLogic.period("MONTH", LocalDate.of(2026, 2, 10))
        assertEquals(LocalDate.of(2026, 2, 1).toEpochDay(), f); assertEquals(LocalDate.of(2026, 2, 28).toEpochDay(), t)
        val (wf, wt) = LifeLogic.period("WEEK", LocalDate.of(2026, 12, 23))
        assertEquals(LocalDate.of(2026, 12, 21).toEpochDay(), wf); assertEquals(6, wt - wf)
    }

    @Test fun vaultEncryptsAndOnlyOpensWithThePassphrase() {
        val prefs = app().prefs
        LifeVault.lock()
        LifeVault.setUp(prefs, "correct horse battery")
        val sealed = LifeVault.encryptText("hunter2")
        assertFalse(sealed.contains("hunter2"))
        assertEquals("hunter2", LifeVault.decryptText(sealed))
        LifeVault.lock()
        assertFalse(LifeVault.unlock(prefs, "wrong phrase"))
        assertTrue(LifeVault.unlock(prefs, "correct horse battery"))
        assertEquals("hunter2", LifeVault.decryptText(sealed))
        LifeVault.lock()
    }

    @Test fun moneyLoggedThroughTheStoreAndSurvivesABackupRestore() = runBlocking {
        val a = app()
        a.life.seedMoney()
        val msg = a.life.logMoney(Tx.EXPENSE, 450.0, "Food", null, "dinner", LifeLogic.today(), person = "Asha")
        assertTrue(msg.isNotBlank())
        a.life.put(LifeItem(kind = LifeKind.JOURNAL, day = LifeLogic.today(), body = "Dinner with @Asha"))
        assertEquals(1, a.life.tx.first { it.isNotEmpty() }.size)
        val snap = a.repo.snapshot("test")
        assertEquals(1, snap.moneyTx.size); assertTrue(snap.lifeItems.any { it.kind == LifeKind.JOURNAL })
        a.repo.replaceAll(snap.copy(moneyTx = emptyList(), lifeItems = emptyList(), schemaVersion = 8))   // an older backup leaves Life alone
        assertEquals(1, a.repo.snapshot("test").moneyTx.size)
        a.repo.replaceAll(snap)
        assertEquals(1, a.repo.snapshot("test").moneyTx.size)
    }

    @Test fun deletedRowsAreRestorable() = runBlocking {
        val a = app()
        val i = a.life.put(LifeItem(kind = LifeKind.QUOTE, body = "Stay hungry"))
        a.life.delete(i.id)
        assertTrue(a.life.items.first { l -> l.none { it.id == i.id } }.none { it.id == i.id })
        a.life.restore(i.id)
        assertTrue(a.life.search("hungry").first.any { it.id == i.id })
    }

    @Test fun passwordsNeverAppearInSearch() = runBlocking {
        val a = app()
        a.life.put(LifeItem(kind = LifeKind.PASSWORD, title = "Bank", extra = "secret-blob"))
        assertTrue(a.life.search("Bank").first.none { it.kind == LifeKind.PASSWORD })
    }

    @Test fun exportsAndReportContainTheData() {
        val items = listOf(wallet(), LifeItem(kind = LifeKind.CATEGORY, id = "c", title = "Food", tag = Tx.EXPENSE), LifeItem(kind = LifeKind.JOURNAL, day = LocalDate.now().toEpochDay(), body = "Good day, <b>nice</b>"))
        val tx = listOf(MoneyTx(kind = Tx.EXPENSE, walletId = "w", categoryId = "c", amount = 99.0, day = LocalDate.now().toEpochDay(), note = "tea, with milk"))
        val csv = LifeExport.moneyCsv(items, tx)
        assertTrue(csv.lines().first().startsWith("date,type,amount")); assertTrue(csv.contains("\"tea, with milk\""))
        val html = LocalDate.now().toEpochDay().let { d -> LifeReport.html("DAY", LifeReport.label("DAY", d), listOf(DayFacts(d, LifeDay.build(items, tx, d))), emptyList(), items, tx) }
        assertTrue(html.contains("Food")); assertTrue(html.contains("&lt;b&gt;nice")); assertEquals(7, LifeExport.all(items, tx).size)
    }

    @Test fun assistantCanLogLifeThings() = runBlocking {
        val a = app()
        val actions = app.focusproject.api.Actions(a).all.associateBy { it.name }
        listOf("log_expense", "journal_entry", "track", "log_slip", "add_list_item", "life_overview").forEach { assertNotNull(it, actions[it]) }
    }
}
