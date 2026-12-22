package app.focusproject.life

import app.focusproject.FocusApp
import app.focusproject.data.EventLog
import app.focusproject.data.Sub
import app.focusproject.data.Repository
import app.focusproject.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId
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

    /** Life and the study side together, for the pages that show a whole day. Only kept up to date while something looks at it. */
    val world: StateFlow<World> by lazy { World.observe(app).flowOn(Dispatchers.Default).stateIn(app.appScope, SharingStarted.WhileSubscribed(20_000), World()) }
    /** A fresh read, for background work. */
    suspend fun worldNow(): World = World.observe(app).first()

    /** [typing]: the text is still being written, so half a name in it does not become a person yet. */
    suspend fun put(i: LifeItem, typing: Boolean = false): LifeItem = i.copy(updatedAt = System.currentTimeMillis()).also { dao.put(it); if (!typing) meet(Mentions.textOf(it), it.createdAt); changed() }
    suspend fun putTx(t: MoneyTx): MoneyTx = t.copy(updatedAt = System.currentTimeMillis()).also { dao.putTx(it); meet(it.note, it.createdAt); changed() }

    /**
     * Anyone written with @ who is not in People yet is added, so a mention always leads to a page. One at a time, so
     * two saves at once cannot add the same person twice. Someone deleted after the text was [written] stays deleted:
     * saving an old entry again must not bring them back.
     */
    suspend fun meet(text: String, written: Long = System.currentTimeMillis()) {
        if ('@' !in text) return
        meeting.withLock {
            val new = Mentions.unknown(text, dao.ofKind(LifeKind.PERSON)); if (new.isEmpty()) return
            val gone = dao.allItems().filter { it.kind == LifeKind.PERSON && (it.deletedAt ?: 0) > written }.map { it.title.lowercase() }.toSet()
            new.filter { it.lowercase() !in gone }.forEach { dao.put(LifeItem(kind = LifeKind.PERSON, title = it)) }
        }
    }
    private val meeting = Mutex()

    /** Soft delete: the row stays in the database (and in backups) and shows in the recycle bin. A list takes its items with it, a category its subcategories. */
    suspend fun delete(id: String, source: String = Repository.SRC_USER) {
        val i = dao.item(id) ?: return
        val t = System.currentTimeMillis()
        val with = dao.liveItems().filter { x -> (i.kind == LifeKind.LISTNAME && x.kind == LifeKind.LISTITEM && x.tag == i.title) || (i.kind == LifeKind.CATEGORY && x.kind == LifeKind.CATEGORY && x.ref == i.id) }
        (with + i).forEach { dao.put(it.copy(deletedAt = t, updatedAt = t)) }
        app.repo.dao.log(EventLog(source = source, command = "deleteLife", payload = "{\"id\":\"$id\"}"))
        changed()
    }
    suspend fun deleteTx(id: String, source: String = Repository.SRC_USER) {
        dao.tx(id)?.let { dao.putTx(it.copy(deletedAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis())) } ?: return
        app.repo.dao.log(EventLog(source = source, command = "deleteLifeMoney", payload = "{\"id\":\"$id\"}"))
        changed()
    }
    suspend fun restore(id: String) {
        val i = dao.item(id) ?: return
        if (i.kind == LifeKind.BIN) { Bin.restore(app, i); changed(); return }
        val t = System.currentTimeMillis()
        dao.allItems().filter { x -> x.id == id || (x.deletedAt != null && x.deletedAt == i.deletedAt && ((i.kind == LifeKind.LISTNAME && x.kind == LifeKind.LISTITEM && x.tag == i.title) || (i.kind == LifeKind.CATEGORY && x.ref == i.id))) }
            .forEach { dao.put(it.copy(deletedAt = null, updatedAt = t)) }
        changed()
    }
    suspend fun restoreTx(id: String) { dao.tx(id)?.let { dao.putTx(it.copy(deletedAt = null, updatedAt = System.currentTimeMillis())); changed() } }

    private fun changed() {
        app.backup.requestSoon()
        WidgetUpdater.request(app)
        LifeIndex.schedule(app)
    }

    // ---- time tracking ----

    /** Starts the clock on a tracker (nothing happens if it is running already). */
    suspend fun startTiming(tracker: LifeItem): LifeItem = dao.ofKind(LifeKind.TIMING).firstOrNull { it.ref == tracker.id }
        ?: put(LifeItem(kind = LifeKind.TIMING, ref = tracker.id, title = tracker.title, at = System.currentTimeMillis()))

    /** Stops it and keeps the time as an entry of the tracker, split at midnight. Under half a minute is not kept. Returns the minutes. */
    suspend fun stopTiming(timing: LifeItem, end: Long = System.currentTimeMillis(), note: String = ""): Double {
        val start = timing.at ?: end
        dao.put(timing.copy(kind = LifeKind.TIMING, deletedAt = end, flag = true, updatedAt = end))
        val zone = ZoneId.systemDefault(); var s = start; var total = 0.0
        while (end - start >= 30_000 && s < end) {
            val d = Instant.ofEpochMilli(s).atZone(zone).toLocalDate(); val e = minOf(end, d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
            val min = Math.round((e - s) / 600.0) / 100.0
            dao.put(LifeItem(kind = LifeKind.TRACK, ref = timing.ref, title = timing.title, day = d.toEpochDay(), at = s, amount = min, body = note)); total += min; s = e
        }
        changed()
        return total
    }

    // ---- subscriptions ----

    /** Logs the payments of subscriptions that log themselves and moves every passed renewal on. Safe to call any time. */
    suspend fun rollSubscriptions(today: Long = LifeLogic.today()): Int = rolling.withLock {
        var n = 0
        for (s in dao.ofKind(LifeKind.SUBSCRIPTION).filter { it.flag && LifeLogic.subLive(it) && it.day != null && it.day <= today }) {
            val w = dao.item(s.ref ?: "")?.takeIf { it.kind == LifeKind.WALLET && it.deletedAt == null } ?: walletNamed(null) ?: continue
            var cur = s
            while (cur.day!! <= today) {
                // The id is made from the renewal, so one renewal can never be logged twice, even by two devices.
                val id = "sub:${s.id}:${cur.day}"
                if (dao.tx(id) == null) { dao.putTx(MoneyTx(id = id, kind = Tx.EXPENSE, walletId = w.id, categoryId = s.extra.ifBlank { null }, amount = s.amount, day = cur.day!!, note = s.title, billId = s.id)); n++ }
                cur = cur.copy(day = LifeLogic.nextDue(cur) ?: break, amount2 = Sub.ACTIVE.toDouble())
            }
            dao.put(cur.copy(updatedAt = System.currentTimeMillis()))
        }
        if (n > 0) changed()
        n
    }
    private val rolling = Mutex()

    /** Ticks a Life task. A repeating one moves to its next day instead of staying done. */
    suspend fun tick(t: LifeItem) {
        val next = if (!t.flag && t.tag !in setOf("", "NONE")) LifeLogic.nextDue(t) else null
        if (next != null) put(t.copy(day = next, at = t.at?.let { a -> a + (next - t.day!!) * 86_400_000L })) else put(t.copy(flag = !t.flag))
    }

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
        val w = bill.ref?.let { dao.item(it) }?.takeIf { it.kind == LifeKind.WALLET && it.deletedAt == null } ?: walletNamed(null) ?: error("No wallet")
        putTx(MoneyTx(kind = if (bill.flag) Tx.INCOME else Tx.EXPENSE, walletId = w.id, categoryId = bill.extra.ifBlank { null }, amount = bill.amount, day = LifeLogic.today(), note = bill.title, billId = bill.id))
        val next = LifeLogic.nextDue(bill)
        if (next != null) put(bill.copy(day = next)) else put(bill.copy(tag = "DONE"))
    }

    /** The most recently deleted rows, so they can be brought back. Nothing here is ever erased for good. */
    suspend fun deletedRecent(n: Int = 40): Pair<List<LifeItem>, List<MoneyTx>> =
        dao.allItems().filter { it.deletedAt != null && it.kind != LifeKind.TIMING }.sortedByDescending { it.deletedAt }.take(n) to dao.allTx().filter { it.deletedAt != null }.sortedByDescending { it.deletedAt }.take(n)

    suspend fun search(q: String): Pair<List<LifeItem>, List<MoneyTx>> {
        val like = "%${q.trim()}%"
        return dao.search(like) to dao.searchTx(like)
    }

    suspend fun journalFor(day: Long): LifeItem? = dao.ofKind(LifeKind.JOURNAL).firstOrNull { it.day == day }

    suspend fun today(): Long = LocalDate.now().toEpochDay()
}
