package app.focusproject.life

import androidx.room.withTransaction
import app.focusproject.FocusApp
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import app.focusproject.data.liveRows
import app.focusproject.data.newId
import app.focusproject.notes.Recordings
import app.focusproject.power.Awake
import app.focusproject.power.Changes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingCommand
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Reads and writes the Life project. Everything the screens and the AI do to Life goes through here. */
class LifeStore(private val app: FocusApp) {
    private val dao get() = app.db.life()

    /** What [items] and [tx] hold before the first read: nothing is known yet, which is not the same as nothing being there. */
    object NotRead : AbstractList<Nothing>() {
        override val size get() = 0
        override fun get(index: Int): Nothing = throw IndexOutOfBoundsException()
        override fun equals(other: Any?) = this === other
        override fun hashCode() = 7
    }

    private val itemOrder = Comparator<LifeItem> { a, b -> (b.day ?: 0L).compareTo(a.day ?: 0L).let { if (it != 0) it else b.createdAt.compareTo(a.createdAt) }.let { if (it != 0) it else a.id.compareTo(b.id) } }
    private val txOrder = Comparator<MoneyTx> { a, b -> b.day.compareTo(a.day).let { if (it != 0) it else b.createdAt.compareTo(a.createdAt) }.let { if (it != 0) it else a.id.compareTo(b.id) } }

    /**
     * The rows are in memory while Focus is on screen or something listens to them, and for five minutes after that. When
     * nothing listens yet they are read when the first page is drawn, so that page has the database to itself.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val wanted = SharingStarted { listeners ->
        combine(listeners, Awake.app) { n, open -> if (n > 0) 2 else if (open) 1 else 0 }.distinctUntilChanged()
            .transformLatest { if (it > 0) { if (it == 1) Awake.calm(); emit(SharingCommand.START) } else { delay(5 * 60_000L); emit(SharingCommand.STOP_AND_RESET_REPLAY_CACHE) } }
    }

    /** Everything in Life for the screens, newest day first. It follows a change a moment later: what acts on the data reads [itemsNow]. */
    val items: StateFlow<List<LifeItem>> = liveRows(app.db, "life_items", itemOrder, { dao.liveItems() }, { dao.itemsSince(it) }, { dao.itemsPrint() }, { it.id }, { it.updatedAt }, { it.deletedAt != null })
        .stateIn(app.appScope, wanted, NotRead)
    val tx: StateFlow<List<MoneyTx>> = liveRows(app.db, "money_tx", txOrder, { dao.liveTx() }, { dao.txSince(it) }, { dao.txPrint() }, { it.id }, { it.updatedAt }, { it.deletedAt != null })
        .stateIn(app.appScope, wanted, NotRead)

    /** True once both have been read. */
    val read: Flow<Boolean> = combine(items, tx) { i, t -> i !== NotRead && t !== NotRead }.distinctUntilChanged()
    val isRead get() = items.value !== NotRead && tx.value !== NotRead

    /** What is stored at this moment. */
    suspend fun itemsNow(): List<LifeItem> = dao.liveItems().sortedWith(itemOrder)
    suspend fun txNow(): List<MoneyTx> = dao.liveTx()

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
        study.notesNaming().forEach { n -> n.copy(title = fix(n.title), body = fix(n.body)).takeIf { it != n }?.let { app.repo.saveNote(it) } }
        study.tasksNaming().forEach { t -> t.copy(title = fix(t.title), notes = fix(t.notes)).takeIf { it != t }?.let { app.repo.updateTask(t.id, it.title, it.notes, t.estimateMinutes, t.habitId) } }
    }
    suspend fun putTx(t: MoneyTx): MoneyTx = t.copy(updatedAt = System.currentTimeMillis()).also { dao.putTx(it); changed() }

    /** Soft delete: the row stays in the database (and in backups) with deletedAt set. */
    suspend fun delete(id: String) { dao.item(id)?.let { dao.put(it.copy(deletedAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis())); changed() } }
    suspend fun deleteTx(id: String) { dao.tx(id)?.let { dao.putTx(it.copy(deletedAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis())); changed() } }
    suspend fun restore(id: String) { dao.item(id)?.let { dao.put(it.copy(deletedAt = null, updatedAt = System.currentTimeMillis())); changed() } }
    suspend fun restoreTx(id: String) { dao.tx(id)?.let { dao.putTx(it.copy(deletedAt = null, updatedAt = System.currentTimeMillis())); changed() } }

    private fun changed() = app.changed(Changes.LIFE)

    /** Ticks a task or takes the tick away. A repeating one moves on to its next day instead. */
    suspend fun setDone(task: LifeItem, done: Boolean) = dueLock.withLock {
        // As it is stored now. Tapped twice: it has moved on already, and the second tap must not take it another step.
        val t = dao.item(task.id) ?: task; if (t.day != task.day) return@withLock
        val next = if (done && t.tag != "NONE") LifeLogic.nextDue(t) else null
        if (next == null) { put(t.copy(flag = done)); return@withLock }
        app.db.withTransaction {
            // The day it was done on stays, as a finished one-off, so the calendar and the report still show it.
            put(t.copy(id = newId(), flag = true, tag = "NONE", createdAt = System.currentTimeMillis()))
            put(t.copy(day = next, at = t.at?.let { a -> a + LifeLogic.startOf(next) - LifeLogic.startOf(t.day!!) }))
        }
    }

    /** One at a time for whatever moves a due day on: a second tap waits, and then finds that it is done. */
    private val dueLock = Mutex()

    // ---- the time tracker ----

    /** Starts timing [tracker]; whatever was being timed stops first, so two are never on at once. */
    suspend fun startTime(tracker: LifeItem, note: String = ""): LifeItem {
        stopTime()
        return put(LifeItem(kind = LifeKind.TRACK, ref = tracker.id, title = tracker.title, day = LifeLogic.today(), at = System.currentTimeMillis(), flag = true, body = note))
    }

    /** Stops the running time log. Returns it, or null when nothing was running. */
    suspend fun stopTime(now: Long = System.currentTimeMillis()): LifeItem? {
        val run = LifeLogic.runningTime(dao.flagged(LifeKind.TRACK)) ?: return null
        return put(run.copy(flag = false, amount = Math.round((now - run.at!!) / 6_000.0) / 10.0))
    }

    /** The person with this name, made if there is none. */
    suspend fun personNamed(name: String): LifeItem {
        val people = LifePeople.people(dao.ofKind(LifeKind.PERSON))
        return LifePeople.find("@" + name.trim(), people).firstOrNull { it.end >= name.trim().length }?.person ?: people.firstOrNull { it.title.equals(name.trim(), true) }
            ?: put(LifeItem(kind = LifeKind.PERSON, title = name.trim()))
    }

    suspend fun journal(day: Long): LifeItem? = dao.ofKindOn(LifeKind.JOURNAL, day).firstOrNull()

    private val entryLock = Mutex()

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
            app.db.withTransaction {
            if (e != null) {
                val body = renamed.entries.fold(e.body) { t, (a, b) -> t.replace("(rec:$a.", "(rec:$b.") }
                if (there == null) put(e.copy(day = to, body = body)) else {
                    put(there.copy(body = listOf(there.body.trimEnd(), body.trim()).filter { it.isNotBlank() }.joinToString("\n\n"), title = there.title.ifBlank { e.title }, amount = if (there.amount > 0) there.amount else e.amount, flag = there.flag || e.flag))
                    delete(e.id)
                }
            }
            val inText = LifeText.pictures(e?.body.orEmpty()).toSet()
            dao.ofKindOn(LifeKind.PHOTO, from).filter { it.ref == null && along || it.url in inText }.map { it.copy(day = to, updatedAt = System.currentTimeMillis()) }.let { if (it.isNotEmpty()) { dao.insertItems(it); changed() } }
            }
        }
    }

    private suspend fun outOfText(p: LifeItem) {
        // A photo in a note has a day of its own, and may be in that day's entry as well.
        p.ref?.let { id -> noteLock.withLock { note(id)?.let { n -> val t = LifeText.without(n.body, p.url); if (t != n.body) put(n.copy(body = t)) } } }
        entryLock.withLock { val e = p.day?.let { journal(it) } ?: return@withLock; val t = LifeText.without(e.body, p.url); if (t != e.body) put(e.copy(body = t)) }
    }
    /** A photo goes to the recycle bin, and out of the entry or the note it is in. */
    suspend fun deletePhoto(p: LifeItem) { delete(p.id); outOfText(p) }
    /** A photo belongs to another day. */
    suspend fun movePhoto(p: LifeItem, day: Long) { if (day == p.day) return; if (p.ref == null) outOfText(p); put(p.copy(day = day)) }

    /** Adds text to a day's entry (made if there is none), at the end or in the section named [section]. */
    suspend fun addToJournal(day: Long, text: String, section: String? = null, mood: Int? = null): LifeItem = editEntry(day) { e ->
        val name = section.orEmpty().lineSequence().first().trim().trimStart('#').trim(); fun named(b: String) = LifeSections.of(b).firstOrNull { it.title.equals(name, true) }
        val b = if (name.isEmpty() || named(e.body) != null) e.body else LifeSections.add(e.body, name)
        // A name that cannot be a heading must not cost the words: they go to the end then.
        val body = (if (name.isEmpty()) null else named(b))?.let { s -> LifeSections.replace(b, s, (LifeSections.text(b, s).trimEnd() + "\n" + text).trim()) } ?: (e.body.trimEnd() + "\n\n" + text).trim()
        e.copy(body = body, amount = mood?.toDouble() ?: e.amount)
    }

    // ---- notes and notebooks ----

    private val noteLock = Mutex()
    suspend fun note(id: String): LifeItem? = dao.item(id)?.takeIf { it.kind == LifeKind.NOTE && it.deletedAt == null }

    /** Changes a note, making it in notebook [book] if there is none with this id. One change at a time, as for a day's entry. */
    suspend fun editNote(id: String, book: String? = null, change: (LifeItem) -> LifeItem): LifeItem = noteLock.withLock { val old = dao.item(id); val n = old ?: LifeItem(id = id, kind = LifeKind.NOTE, ref = book); change(n).let { if (it == old) it else put(it) } }

    /**
     * Saves what is in the editor, as [saveEntryText] does for a day: what was added to the note meanwhile stays, after the
     * user's text. A note is only made once something is in it, in notebook [book]. Returns the text now stored.
     */
    suspend fun saveNoteText(id: String, body: String, base: String, book: String? = null): String = noteLock.withLock {
        val e = dao.item(id); if (e == null && body.isBlank()) return@withLock body
        val now = e?.body ?: ""
        val text = if (now != base && now != body && now.startsWith(base)) body.trimEnd() + now.removePrefix(base) else body
        if (e == null || text != now) put((e ?: LifeItem(id = id, kind = LifeKind.NOTE, ref = book)).copy(body = text))
        text
    }

    /** Adds text to the end of a note. */
    suspend fun addToNote(id: String, text: String): LifeItem = editNote(id) { it.copy(body = (it.body.trimEnd() + "\n\n" + text.trim()).trim()) }

    /** Puts notes in another notebook, or in none. When they were changed stays as it was for whoever sorts by it. */
    suspend fun moveNotes(ids: Collection<String>, book: String?) = noteLock.withLock { app.db.withTransaction { ids.forEach { id -> dao.item(id)?.takeIf { it.kind == LifeKind.NOTE && it.ref != book }?.let { put(it.copy(ref = book)) } } } }

    /** The notebook with this name, made if there is none. Not [exact]: one whose name has it in it will do. */
    suspend fun notebookNamed(name: String, exact: Boolean = false): LifeItem = noteLock.withLock {
        val all = dao.ofKind(LifeKind.NOTEBOOK)
        (if (exact) all.firstOrNull { it.title.trim().equals(name.trim(), true) } else LifeNotes.named(all, name)) ?: put(LifeItem(kind = LifeKind.NOTEBOOK, title = name.trim(), amount2 = LifeNotes.nextColor(all).toDouble(), extra = LifeNotes.COVERS[0]))
    }

    /** A notebook goes to the recycle bin: with its notes, which come back with it, or without them, and then they are in no notebook. */
    suspend fun deleteNotebook(id: String, withNotes: Boolean) = noteLock.withLock {
        val now = System.currentTimeMillis()
        app.db.withTransaction {
            dao.ofKind(LifeKind.NOTE).filter { it.ref == id }.map { if (withNotes) it.copy(deletedAt = now, updatedAt = now) else it.copy(ref = null, updatedAt = now) }.let { if (it.isNotEmpty()) dao.insertItems(it) }
            dao.item(id)?.let { dao.put(it.copy(deletedAt = now, updatedAt = now)) }
        }
        changed()
    }

    private val seedLock = Mutex()
    /** Wallet "Cash" and the default categories, once, the first time Money is opened. Asked from two places at once it still happens once. */
    suspend fun seedMoney() = seedLock.withLock {
        val wallet = dao.ofKind(LifeKind.WALLET).isEmpty(); val categories = dao.ofKind(LifeKind.CATEGORY).isEmpty()
        if (!wallet && !categories) return@withLock
        app.db.withTransaction {
            if (wallet) dao.put(LifeItem(kind = LifeKind.WALLET, title = "Cash", extra = "INR"))
            if (categories) dao.insertItems(LifeLogic.defaultCategories.flatMap { (type, parent, subs) ->
                val p = LifeItem(kind = LifeKind.CATEGORY, title = parent, tag = type)
                listOf(p) + subs.map { LifeItem(kind = LifeKind.CATEGORY, title = it, tag = type, ref = p.id) }
            })
        }
        changed()
    }

    // ---- by name, for the AI and quick logging ----

    private fun List<LifeItem>.named(kind: String, name: String?) =
        if (name.isNullOrBlank()) null else filter { it.kind == kind }.let { l -> l.firstOrNull { it.title.equals(name.trim(), true) } ?: l.firstOrNull { it.title.contains(name.trim(), true) } }

    suspend fun walletNamed(name: String?): LifeItem? { seedMoney(); val all = dao.ofKind(LifeKind.WALLET); return all.named(LifeKind.WALLET, name) ?: all.minByOrNull { it.createdAt } }
    suspend fun categoryNamed(name: String?, type: String): LifeItem? =
        dao.ofKind(LifeKind.CATEGORY).filter { it.tag == type }.let { l -> l.named(LifeKind.CATEGORY, name) }

    /** Moves everything of category [from] (payments, categories inside it, budgets, bills) to [to], then puts [from] in the bin. */
    suspend fun mergeCategory(from: String, to: String) {
        if (from == to) return
        val now = System.currentTimeMillis(); val live = dao.liveItems()
        // What was inside goes into the main category that [to] belongs to.
        val main = live.firstOrNull { it.id == to }?.ref ?: to
        app.db.withTransaction {
        dao.insertTxs(dao.liveTx().filter { it.categoryId == from }.map { it.copy(categoryId = to, updatedAt = now) })
        dao.insertItems(live.mapNotNull { x -> when {
            x.kind == LifeKind.CATEGORY && x.ref == from -> x.copy(ref = main.takeIf { m -> m != x.id }, updatedAt = now)
            x.kind == LifeKind.BUDGET && x.ref == from -> x.copy(ref = main, updatedAt = now)
            (x.kind == LifeKind.BILL || x.kind == LifeKind.SUBSCRIPTION) && x.extra == from -> x.copy(extra = to, updatedAt = now)
            else -> null
        } })
        delete(from)
        }
    }
    /** Deletes a category; what was inside it becomes a main category of its own. */
    suspend fun dropCategory(id: String) = app.db.withTransaction {
        dao.insertItems(dao.ofKind(LifeKind.CATEGORY).filter { it.ref == id }.map { it.copy(ref = null, updatedAt = System.currentTimeMillis()) })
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

    /** Money paid back on a debt: a payment that no report counts, for it was neither earned nor spent. The debt closes when nothing is open. Returns what still is. */
    suspend fun repay(debt: LifeItem, amount: Double, walletId: String, day: Long = LifeLogic.today()): Double = dueLock.withLock {
        require(amount > 0) { "The amount must be more than zero" }
        val name = debt.title.removePrefix("@").trim()
        app.db.withTransaction {
            putTx(MoneyTx(kind = if (debt.tag == "OWE") Tx.EXPENSE else Tx.INCOME, walletId = walletId, amount = amount, day = day, note = "Repayment $name", person = name, debtId = debt.id, excluded = true))
            val now = dao.item(debt.id) ?: debt; val left = LifeLogic.debtOpen(now, dao.repayments(debt.id))
            if (left <= 0.005) put(now.copy(flag = true))
            left.coerceAtLeast(0.0)
        }
    }

    /**
     * Marks a bill paid: logs the transaction and moves a repeating bill to its next due date. False when there was nothing
     * to pay any more: it was paid a moment ago (a second tap, or from another place) or it is gone.
     */
    suspend fun payBill(bill: LifeItem): Boolean = dueLock.withLock {
        val due = dao.item(bill.id)?.takeIf { it.deletedAt == null && it.day == bill.day && it.tag != "DONE" } ?: return@withLock false
        val w = dao.ofKind(LifeKind.WALLET).firstOrNull { it.id == due.ref } ?: walletNamed(null) ?: error("No wallet")
        app.db.withTransaction {
            putTx(MoneyTx(kind = if (LifeLogic.isIncome(due)) Tx.INCOME else Tx.EXPENSE, walletId = w.id, categoryId = due.extra.ifBlank { null }, amount = due.amount, day = LifeLogic.today(), note = due.title, billId = due.id))
            put(LifeLogic.moved(due) ?: due.copy(tag = "DONE"))
        }
        true
    }

    /** A subscription charge or bill that is skipped this time: only the date moves on. */
    suspend fun skipDue(bill: LifeItem) = dueLock.withLock { dao.item(bill.id)?.takeIf { it.deletedAt == null && it.day == bill.day }?.let { b -> LifeLogic.moved(b)?.let { put(it) } }; Unit }

    /** The most recently deleted rows, so they can be brought back. Nothing here is ever erased for good. */
    suspend fun deletedRecent(n: Int = 40): Pair<List<LifeItem>, List<MoneyTx>> =
        dao.deletedItems().sortedByDescending { it.deletedAt }.take(n) to dao.deletedTx().sortedByDescending { it.deletedAt }.take(n)

    suspend fun search(q: String): Pair<List<LifeItem>, List<MoneyTx>> {
        val like = "%${q.trim()}%"
        return dao.search(like) to dao.searchTx(like)
    }
}
