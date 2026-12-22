package app.focusproject.life

import app.focusproject.FocusApp
import app.focusproject.power.Changes
import app.focusproject.notes.Recordings
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import app.focusproject.data.newId
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

/** Reads and writes the Life project. Everything the screens and the AI do to Life goes through here. */
class LifeStore(private val app: FocusApp) {
    private val dao get() = app.db.life()

    val items = dao.observeItems().stateIn(app.appScope, SharingStarted.Eagerly, emptyList())
    val tx = dao.observeTx().stateIn(app.appScope, SharingStarted.Eagerly, emptyList())

    suspend fun put(i: LifeItem): LifeItem {
        val old = if (i.kind == LifeKind.PERSON && i.title.isNotBlank()) dao.item(i.id)?.takeIf { it.title.isNotBlank() && it.title.trim() != i.title.trim() } else null
        if (old != null) renamed(old, i.title)
        return i.copy(updatedAt = System.currentTimeMillis()).also { dao.put(it); changed() }
    }

    /** A person has a new name: everywhere they are named with @ takes it, so their page keeps everything about them. */
    private suspend fun renamed(p: LifeItem, name: String) {
        val people = LifePeople.people(dao.ofKind(LifeKind.PERSON)); val now = System.currentTimeMillis()
        fun fix(s: String) = LifePeople.rename(s, p, name, people)
        val items = dao.allItems().filter { it.kind != LifeKind.PASSWORD && it.kind != LifeKind.DOC && it.id != p.id }.mapNotNull { x ->
            val title = if (x.kind == LifeKind.DEBT && x.title.trim().equals(p.title.trim(), true)) name.trim() else fix(x.title)
            x.copy(title = title, body = fix(x.body)).takeIf { it != x }?.copy(updatedAt = now)
        }
        if (items.isNotEmpty()) dao.insertItems(items)
        dao.allTx().mapNotNull { t -> t.copy(note = fix(t.note), person = LifePeople.renameField(t.person, p, name, people)).takeIf { it != t }?.copy(updatedAt = now) }.let { if (it.isNotEmpty()) dao.insertTxs(it) }
        val study = app.repo.dao
        study.allNotes().filter { it.deletedAt == null }.forEach { n -> n.copy(title = fix(n.title), body = fix(n.body)).takeIf { it != n }?.let { app.repo.saveNote(it) } }
        study.allTasks().filter { it.deletedAt == null }.forEach { t -> t.copy(title = fix(t.title), notes = fix(t.notes)).takeIf { it != t }?.let { app.repo.updateTask(t.id, it.title, it.notes, t.estimateMinutes, t.habitId) } }
    }
    suspend fun putTx(t: MoneyTx): MoneyTx = t.copy(updatedAt = System.currentTimeMillis()).also { dao.putTx(it); changed() }

    /** Soft delete: the row stays in the database (and in backups) with deletedAt set. */
    suspend fun delete(id: String) { dao.item(id)?.let { dao.put(it.copy(deletedAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis())); changed() } }
    suspend fun deleteTx(id: String) { dao.tx(id)?.let { dao.putTx(it.copy(deletedAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis())); changed() } }
    suspend fun restore(id: String) { dao.item(id)?.let { dao.put(it.copy(deletedAt = null, updatedAt = System.currentTimeMillis())); changed() } }
    suspend fun restoreTx(id: String) { dao.tx(id)?.let { dao.putTx(it.copy(deletedAt = null, updatedAt = System.currentTimeMillis())); changed() } }

    private fun changed() = app.changed(Changes.LIFE)

    /** Ticks a task or takes the tick away. A repeating one moves on to its next day instead. */
    suspend fun setDone(t: LifeItem, done: Boolean) {
        val next = if (done && t.tag != "NONE") LifeLogic.nextDue(t) else null
        if (next == null) { put(t.copy(flag = done)); return }
        // The day it was done on stays, as a finished one-off, so the calendar and the report still show it.
        put(t.copy(id = newId(), flag = true, tag = "NONE", createdAt = System.currentTimeMillis()))
        put(t.copy(day = next, at = t.at?.let { a -> a + LifeLogic.startOf(next) - LifeLogic.startOf(t.day!!) }))
    }

    // ---- the time tracker ----

    /** Starts timing [tracker]; whatever was being timed stops first, so two are never on at once. */
    suspend fun startTime(tracker: LifeItem, note: String = ""): LifeItem {
        stopTime()
        return put(LifeItem(kind = LifeKind.TRACK, ref = tracker.id, title = tracker.title, day = LifeLogic.today(), at = System.currentTimeMillis(), flag = true, body = note))
    }

    /** Stops the running time log. Returns it, or null when nothing was running. */
    suspend fun stopTime(now: Long = System.currentTimeMillis()): LifeItem? {
        val run = LifeLogic.runningTime(dao.ofKind(LifeKind.TRACK)) ?: return null
        return put(run.copy(flag = false, amount = Math.round((now - run.at!!) / 6_000.0) / 10.0))
    }

    /** The person with this name, made if there is none. */
    suspend fun personNamed(name: String): LifeItem {
        val people = LifePeople.people(dao.ofKind(LifeKind.PERSON))
        return LifePeople.find("@" + name.trim(), people).firstOrNull { it.end >= name.trim().length }?.person ?: people.firstOrNull { it.title.equals(name.trim(), true) }
            ?: put(LifeItem(kind = LifeKind.PERSON, title = name.trim()))
    }

    suspend fun journal(day: Long): LifeItem? = dao.ofKind(LifeKind.JOURNAL).firstOrNull { it.day == day }

    private val entryLock = kotlinx.coroutines.sync.Mutex()

    /** Changes a day's entry, making it if there is none. One change at a time, so two writers never make two entries. */
    suspend fun editEntry(day: Long, change: (LifeItem) -> LifeItem): LifeItem = entryLock.withLock { put(change(journal(day) ?: LifeItem(kind = LifeKind.JOURNAL, day = day))) }

    /**
     * Saves what is in the editor. [base] is the text the editor started from; when something else added to the entry
     * meanwhile (quick add, sharing), that addition is kept after the user's text. Returns the text now stored.
     */
    suspend fun saveEntryText(day: Long, body: String, base: String): String = entryLock.withLock {
        val e = journal(day)
        if (e == null && body.isBlank()) return@withLock body
        val now = e?.body ?: ""
        val text = if (now != base && now != body && now.startsWith(base)) body.trimEnd() + now.removePrefix(base) else body
        if (e == null || text != now) put((e ?: LifeItem(kind = LifeKind.JOURNAL, day = day)).copy(body = text))
        text
    }

    /**
     * Moves the entry of one day to another, with that day's photos and recordings when [along]. When the other day has an
     * entry of its own, that one stays and this one goes under it.
     */
    suspend fun moveEntry(from: Long, to: Long, along: Boolean = true) {
        if (from == to) return
        entryLock.withLock {
            val e = journal(from); val there = journal(to)
            // The recordings first: one that finds its name taken gets a new one, which the text must know.
            val renamed = if (along) Recordings.move(app, "life-$from", "life-$to") else emptyMap()
            if (e != null) {
                val body = renamed.entries.fold(e.body) { t, (a, b) -> t.replace("(rec:$a.", "(rec:$b.") }
                if (there == null) put(e.copy(day = to, body = body)) else {
                    put(there.copy(body = listOf(there.body.trimEnd(), body.trim()).filter { it.isNotBlank() }.joinToString("\n\n"), title = there.title.ifBlank { e.title }, amount = if (there.amount > 0) there.amount else e.amount, flag = there.flag || e.flag))
                    delete(e.id)
                }
            }
            val inText = LifeText.pictures(e?.body.orEmpty()).toSet()
            dao.ofKind(LifeKind.PHOTO).filter { it.day == from && (along || it.url in inText) }.map { it.copy(day = to, updatedAt = System.currentTimeMillis()) }.let { if (it.isNotEmpty()) { dao.insertItems(it); changed() } }
        }
    }

    private suspend fun outOfText(p: LifeItem) = entryLock.withLock { val e = p.day?.let { journal(it) } ?: return@withLock; val t = LifeText.without(e.body, p.url); if (t != e.body) put(e.copy(body = t)) }
    /** A photo goes to the recycle bin, and out of the entry it is in. */
    suspend fun deletePhoto(p: LifeItem) { delete(p.id); outOfText(p) }
    /** A photo belongs to another day. */
    suspend fun movePhoto(p: LifeItem, day: Long) { if (day == p.day) return; outOfText(p); put(p.copy(day = day)) }

    /** Adds text to a day's entry (made if there is none), at the end or in the section named [section]. */
    suspend fun addToJournal(day: Long, text: String, section: String? = null, mood: Int? = null): LifeItem = editEntry(day) { e ->
        val body = if (section.isNullOrBlank()) (e.body.trimEnd() + "\n\n" + text).trim() else {
            val b = if (LifeSections.of(e.body).any { it.title.equals(section, true) }) e.body else LifeSections.add(e.body, section)
            val s = LifeSections.of(b).first { it.title.equals(section, true) }
            LifeSections.replace(b, s, (LifeSections.text(b, s).trimEnd() + "\n" + text).trim())
        }
        e.copy(body = body, amount = mood?.toDouble() ?: e.amount)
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

    /** Moves everything of category [from] (payments, categories inside it, budgets, bills) to [to], then puts [from] in the bin. */
    suspend fun mergeCategory(from: String, to: String) {
        if (from == to) return
        val now = System.currentTimeMillis(); val live = dao.liveItems()
        // What was inside goes into the main category that [to] belongs to.
        val main = live.firstOrNull { it.id == to }?.ref ?: to
        dao.insertTxs(dao.liveTx().filter { it.categoryId == from }.map { it.copy(categoryId = to, updatedAt = now) })
        dao.insertItems(live.mapNotNull { x -> when {
            x.kind == LifeKind.CATEGORY && x.ref == from -> x.copy(ref = main.takeIf { m -> m != x.id }, updatedAt = now)
            x.kind == LifeKind.BUDGET && x.ref == from -> x.copy(ref = main, updatedAt = now)
            (x.kind == LifeKind.BILL || x.kind == LifeKind.SUBSCRIPTION) && x.extra == from -> x.copy(extra = to, updatedAt = now)
            else -> null
        } })
        delete(from)
    }
    /** Deletes a category; what was inside it becomes a main category of its own. */
    suspend fun dropCategory(id: String) {
        dao.insertItems(dao.liveItems().filter { it.kind == LifeKind.CATEGORY && it.ref == id }.map { it.copy(ref = null, updatedAt = System.currentTimeMillis()) })
        delete(id)
    }
    /** Makes a wallet hold [balance] by writing the difference down as a payment that no report counts. */
    suspend fun adjustWallet(w: LifeItem, balance: Double) {
        val gap = Math.round((balance - LifeLogic.balance(w, dao.liveTx())) * 100) / 100.0
        if (gap != 0.0) putTx(MoneyTx(kind = if (gap > 0) Tx.INCOME else Tx.EXPENSE, walletId = w.id, amount = Math.abs(gap), day = LifeLogic.today(), note = "Balance corrected", excluded = true))
    }

    /** Logs money moving. Returns a one-line summary. */
    suspend fun logMoney(kind: String, amount: Double, category: String?, wallet: String?, note: String, day: Long, person: String = "", event: String = "", avoidable: Boolean = false, waste: Boolean = false): String {
        require(amount > 0) { "The amount must be more than zero" }
        val w = walletNamed(wallet) ?: error("No wallet")
        val c = if (kind == Tx.TRANSFER) null else categoryNamed(category, kind)
        putTx(MoneyTx(kind = kind, walletId = w.id, categoryId = c?.id, amount = amount, day = day, note = note, person = person, eventTag = event, avoidable = avoidable && kind == Tx.EXPENSE, waste = waste && kind == Tx.EXPENSE))
        return "${kind.lowercase()} ${LifeLogic.money(amount)}${c?.let { " in ${it.title}" } ?: ""} from ${w.title}"
    }

    /** Marks a bill paid: logs the transaction and moves a repeating bill to its next due date. */
    suspend fun payBill(bill: LifeItem) {
        val w = items.value.firstOrNull { it.id == bill.ref && it.kind == LifeKind.WALLET } ?: walletNamed(null) ?: error("No wallet")
        putTx(MoneyTx(kind = if (LifeLogic.isIncome(bill)) Tx.INCOME else Tx.EXPENSE, walletId = w.id, categoryId = bill.extra.ifBlank { null }, amount = bill.amount, day = LifeLogic.today(), note = bill.title, billId = bill.id))
        put(LifeLogic.moved(bill) ?: bill.copy(tag = "DONE"))
    }

    /** A subscription charge or bill that is skipped this time: only the date moves on. */
    suspend fun skipDue(bill: LifeItem) { LifeLogic.moved(bill)?.let { put(it) } }

    /** The most recently deleted rows, so they can be brought back. Nothing here is ever erased for good. */
    suspend fun deletedRecent(n: Int = 40): Pair<List<LifeItem>, List<MoneyTx>> =
        dao.allItems().filter { it.deletedAt != null }.sortedByDescending { it.deletedAt }.take(n) to dao.allTx().filter { it.deletedAt != null }.sortedByDescending { it.deletedAt }.take(n)

    suspend fun search(q: String): Pair<List<LifeItem>, List<MoneyTx>> {
        val like = "%${q.trim()}%"
        return dao.search(like) to dao.searchTx(like)
    }

    suspend fun today(): Long = LocalDate.now().toEpochDay()
}
