package app.focusproject.life

import app.focusproject.FocusApp
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

/** Reads and writes the Life project. Everything the screens and the AI do to Life goes through here. */
class LifeStore(private val app: FocusApp) {
    private val dao get() = app.db.life()

    val items = dao.observeItems().stateIn(app.appScope, SharingStarted.Eagerly, emptyList())
    val tx = dao.observeTx().stateIn(app.appScope, SharingStarted.Eagerly, emptyList())

    suspend fun put(i: LifeItem): LifeItem = i.copy(updatedAt = System.currentTimeMillis()).also { dao.put(it); changed() }
    suspend fun putTx(t: MoneyTx): MoneyTx = t.copy(updatedAt = System.currentTimeMillis()).also { dao.putTx(it); changed() }

    /** Soft delete: the row stays in the database (and in backups) with deletedAt set. */
    suspend fun delete(id: String) { dao.item(id)?.let { dao.put(it.copy(deletedAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis())); changed() } }
    suspend fun deleteTx(id: String) { dao.tx(id)?.let { dao.putTx(it.copy(deletedAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis())); changed() } }
    suspend fun restore(id: String) { dao.item(id)?.let { dao.put(it.copy(deletedAt = null, updatedAt = System.currentTimeMillis())); changed() } }
    suspend fun restoreTx(id: String) { dao.tx(id)?.let { dao.putTx(it.copy(deletedAt = null, updatedAt = System.currentTimeMillis())); changed() } }

    private fun changed() { app.backup.requestSoon() }

    /** Wallet "Cash" and the default categories, once, the first time Money is opened. */
    suspend fun seedMoney() {
        val live = dao.liveItems()
        if (live.none { it.kind == LifeKind.WALLET }) dao.put(LifeItem(kind = LifeKind.WALLET, title = "Cash", extra = "INR"))
        if (live.none { it.kind == LifeKind.CATEGORY }) {
            LifeLogic.defaultCategories.forEach { (type, parent, subs) ->
                val p = LifeItem(kind = LifeKind.CATEGORY, title = parent, tag = type)
                dao.put(p)
                subs.forEach { dao.put(LifeItem(kind = LifeKind.CATEGORY, title = it, tag = type, ref = p.id)) }
            }
        }
        changed()
    }

    // ---- by name, for the AI and quick logging ----

    private fun List<LifeItem>.named(kind: String, name: String?) =
        if (name.isNullOrBlank()) null else filter { it.kind == kind }.let { l -> l.firstOrNull { it.title.equals(name.trim(), true) } ?: l.firstOrNull { it.title.contains(name.trim(), true) } }

    suspend fun walletNamed(name: String?): LifeItem? { seedMoney(); return dao.liveItems().named(LifeKind.WALLET, name) ?: dao.liveItems().firstOrNull { it.kind == LifeKind.WALLET } }
    suspend fun categoryNamed(name: String?, type: String): LifeItem? =
        dao.liveItems().filter { it.tag == type }.let { l -> l.named(LifeKind.CATEGORY, name) }

    /** Logs money moving. Returns a one-line summary. */
    suspend fun logMoney(kind: String, amount: Double, category: String?, wallet: String?, note: String, day: Long, person: String = "", event: String = ""): String {
        require(amount > 0) { "The amount must be more than zero" }
        val w = walletNamed(wallet) ?: error("No wallet")
        val c = if (kind == Tx.TRANSFER) null else categoryNamed(category, kind)
        putTx(MoneyTx(kind = kind, walletId = w.id, categoryId = c?.id, amount = amount, day = day, note = note, person = person, eventTag = event))
        return "${kind.lowercase()} ${LifeLogic.money(amount)}${c?.let { " in ${it.title}" } ?: ""} from ${w.title}"
    }

    /** Marks a bill paid: logs the transaction and moves a repeating bill to its next due date. */
    suspend fun payBill(bill: LifeItem) {
        val w = items.value.firstOrNull { it.id == bill.ref && it.kind == LifeKind.WALLET } ?: walletNamed(null) ?: error("No wallet")
        putTx(MoneyTx(kind = if (bill.flag) Tx.INCOME else Tx.EXPENSE, walletId = w.id, categoryId = bill.extra.ifBlank { null }, amount = bill.amount, day = LifeLogic.today(), note = bill.title, billId = bill.id))
        val next = LifeLogic.nextDue(bill)
        if (next != null) put(bill.copy(day = next)) else put(bill.copy(tag = "DONE"))
    }

    /** The most recently deleted rows, so they can be brought back. Nothing here is ever erased for good. */
    suspend fun deletedRecent(n: Int = 40): Pair<List<LifeItem>, List<MoneyTx>> =
        dao.allItems().filter { it.deletedAt != null }.sortedByDescending { it.deletedAt }.take(n) to dao.allTx().filter { it.deletedAt != null }.sortedByDescending { it.deletedAt }.take(n)

    suspend fun search(q: String): Pair<List<LifeItem>, List<MoneyTx>> {
        val like = "%${q.trim()}%"
        return dao.search(like) to dao.searchTx(like)
    }

    suspend fun journalFor(day: Long): LifeItem? = dao.ofKind(LifeKind.JOURNAL).firstOrNull { it.day == day }

    suspend fun today(): Long = LocalDate.now().toEpochDay()
}
