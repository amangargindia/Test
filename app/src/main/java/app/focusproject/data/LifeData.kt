package app.focusproject.data

import kotlinx.coroutines.flow.Flow
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.serialization.Serializable

/*
 * The Life project. It is not a Project/Phase/Habit/Task: it is a set of modules that share two tables.
 *
 *  - life_items: one row per thing, told apart by `kind` (see LifeKind). Generic columns keep one DAO, one backup
 *    path and one search for every module. What each column means for each kind is in docs/LIFE_PROJECT.md.
 *  - money_tx: money transactions, apart because they are summed and filtered all the time.
 *
 * Rows are soft-deleted (deletedAt), like everything else in the app.
 */
@Serializable
@Entity(tableName = "life_items", indices = [Index("kind"), Index("day"), Index("ref")])
data class LifeItem(
    @PrimaryKey val id: String = newId(),
    val kind: String,
    val title: String = "",
    val body: String = "",
    val url: String = "",
    val tag: String = "",
    val amount: Double = 0.0,
    val amount2: Double = 0.0,
    /** A calendar day, as epoch day. */
    val day: Long? = null,
    /** A point in time, epoch ms. */
    val at: Long? = null,
    val flag: Boolean = false,
    /** Another item's id (a category's parent, a tracker for its entries, a book for its quotes). */
    val ref: String? = null,
    val extra: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
)

@Serializable
@Entity(tableName = "money_tx", indices = [Index("day"), Index("walletId"), Index("categoryId")])
data class MoneyTx(
    @PrimaryKey val id: String = newId(),
    /** EXPENSE, INCOME or TRANSFER. A repayment of a debt is an EXPENSE or INCOME with debtId set. */
    val kind: String,
    val walletId: String,
    val toWalletId: String? = null,
    val categoryId: String? = null,
    val amount: Double,
    val day: Long,
    val note: String = "",
    val person: String = "",
    val eventTag: String = "",
    val billId: String? = null,
    val debtId: String? = null,
    /** Left out of reports and budgets (a loan, a refund, a mistake), but the wallet still moves. */
    @androidx.room.ColumnInfo(defaultValue = "0") val excluded: Boolean = false,
    /** The user could have done without it. */
    @androidx.room.ColumnInfo(defaultValue = "0") val avoidable: Boolean = false,
    /** Money wasted: a fine, food thrown away, a thing never used. */
    @androidx.room.ColumnInfo(defaultValue = "0") val waste: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
)

/**
 * A passage of Life in the search index (see life/LifeIndex.kt), with its meaning vector when the AI service gives one.
 * Built again from the other tables at any time, so it is not in backups. Passwords are never put here.
 */
@Entity(tableName = "life_chunks", indices = [Index("source")])
data class LifeChunk(
    @PrimaryKey val id: String,
    /** "item:<id>", "tx:<id>" or "day:<epoch day>". */
    val source: String,
    val kind: String,
    val text: String,
    val day: Long? = null,
    val vector: ByteArray? = null,
    val model: String = "",
    /** A print of everything the source's passages were made from, to know when to redo them. */
    val stamp: Long,
)

/** A passage without its vector: what word search and the list of results need. */
data class Passage(val id: String, val source: String, val kind: String, val text: String, val day: Long?)
data class PassageText(val id: String, val text: String)
class PassageVector(val id: String, val vector: ByteArray)
/** What the index holds of a source: a print of the text it was made from. */
data class SourceStamp(val source: String, val stamp: Long)

/** Something deleted that has no deletedAt of its own (a recording, an off day, a scheduled AI task): enough to put it back. */
@Serializable
@Entity(tableName = "trash_box")
data class TrashEntry(
    @PrimaryKey val id: String = newId(),
    /** What it is; see data/TrashBox.kt. */
    val type: String,
    val title: String,
    @androidx.room.ColumnInfo(name = "place") val place: String = "",
    val payload: String,
    val deletedAt: Long = System.currentTimeMillis(),
    val deletedBy: String = "You",
    /** Set when it was put back; the row stays. */
    val restoredAt: Long? = null,
)

object LifeKind {
    const val JOURNAL = "journal"        // day, title, body, amount = mood 1-5 (0 = none)
    const val PERSON = "person"          // title = name, body = notes, extra = birthday "yyyy-MM-dd" or "--MM-dd", tag = relation, url = photo (att:), amount = keep in touch every N days, ref = phone number
    const val BOOK = "book"              // title, extra = author, tag = TO_READ | READING | DONE, amount = stars, amount2 = percent read, at = started, day = finished, url = cover
    const val QUOTE = "quote"            // body = quote, title = who/where, ref = book id, flag = favourite, url = where it was found
    const val FIND = "find"              // title, url, body = summary, tag = category, flag = looked at
    const val LISTITEM = "listitem"      // tag = list name, title, flag = done
    const val LISTNAME = "listname"      // title = list name
    const val TASK = "task"              // title, day, at = start, amount = minutes, flag = done, tag = repeat rule (see LifePlan), extra = LifePlan as JSON
    const val EVENT = "event"            // title, day, at = start, amount = minutes, tag = colour index, extra = LifePlan as JSON (place, reminders, repeat, last day)
    const val TRACKER = "tracker"        // title, tag = COUNT|AMOUNT|YESNO|SCALE|DURATION|TIME, extra = unit, amount = daily goal, amount2 = colour (1 = the first of EVENT_COLORS)
    const val TRACK = "track"            // ref = tracker, day, amount = value, body = note; TIME: at = start, amount = minutes, flag = still running
    const val BADHABIT = "badhabit"      // title, day = start of the current run, tag = ACTIVE|WON, amount = best run (days), body = why
    const val SLIP = "slip"              // ref = bad habit, at, body = trigger
    const val WARLOG = "warlog"          // ref = bad habit, day, at, tag = URGE|WIN|NOTE, amount = strength 1-5, body
    const val GOAL = "goal"              // title, amount = target, amount2 = progress, day = due, flag = reached, extra = unit, ref = the savings wallet that fills it
    const val WALLET = "wallet"          // title, amount = opening balance, extra = currency, flag = counts in the total (stored inverted: flag = hidden)
    const val CATEGORY = "category"      // title, tag = EXPENSE|INCOME, ref = parent id, extra = icon name
    const val BUDGET = "budget"          // ref = category (null = overall), amount = limit, tag = WEEK|MONTH
    const val BILL = "bill"              // title, amount, day = next due, tag = NONE|WEEKLY|MONTHLY|YEARLY, flag = income, ref = wallet, extra = category id, at = the day of the month it was first due when that is 29-31
    const val SUBSCRIPTION = "subscription" // title, amount, day = next charge, tag = WEEKLY|MONTHLY|QUARTERLY|YEARLY, flag = cancelled, ref = wallet, extra = category id, url = link, body = note, at = trial ends (a time), or the day of the month as for a bill (a number up to 31)
    const val DEBT = "debt"              // title = person, amount = total, tag = OWE|OWED, flag = closed, body = note
    const val PHOTO = "photo"            // url = att: address, title = caption (with @people), day, ref = the note it is in (none: it is the day's)
    const val DOC = "doc"                // title, extra = stored file name, tag = mime, day = valid until, url = shelf, amount = size in bytes, body = its number and note, encrypted
    const val REVIEW = "review"          // a report's review: title = its headline, tag = DAY|WEEK|MONTH|YEAR, day = first day, body = JSON
    const val NOTE = "lifenote"          // title, body, ref = notebook (none = loose), flag = pinned. A photo in it is a PHOTO row with ref = the note
    const val NOTEBOOK = "notebook"      // title, body = what it is for, amount2 = colour (1 = the first of EVENT_COLORS), extra = name of its picture, url = a link to what it belongs to
    const val PASSWORD = "password"      // title, url, tag = LOGIN|CARD|WIFI|NOTE, flag = favourite, extra = encrypted {user, password, note}

    val searchable = listOf(JOURNAL, PERSON, BOOK, QUOTE, FIND, LISTITEM, TASK, EVENT, TRACKER, BADHABIT, GOAL, DOC, PASSWORD, BILL, DEBT, SUBSCRIPTION, PHOTO, WARLOG, TRACK, SLIP, NOTE, NOTEBOOK)

    /** What a kind is called in the app. */
    fun label(kind: String): String = when (kind) {
        JOURNAL -> "Journal entry"; PERSON -> "Person"; BOOK -> "Book"; QUOTE -> "Quote"; FIND -> "Find"; LISTITEM -> "List item"; LISTNAME -> "List"
        TASK -> "Life task"; EVENT -> "Event"; TRACKER -> "Tracker"; TRACK -> "Tracker log"; BADHABIT -> "War mode"; SLIP -> "Slip"; WARLOG -> "War log"
        GOAL -> "Goal"; WALLET -> "Wallet"; CATEGORY -> "Category"; BUDGET -> "Budget"; BILL -> "Bill"; SUBSCRIPTION -> "Subscription"; DEBT -> "Debt"
        PHOTO -> "Photo"; DOC -> "Document"; PASSWORD -> "Password"; NOTE -> "Note"; NOTEBOOK -> "Notebook"; REVIEW -> "Report review"; else -> kind.replaceFirstChar { it.uppercase() }
    }
}

object Tx {
    const val EXPENSE = "EXPENSE"
    const val INCOME = "INCOME"
    const val TRANSFER = "TRANSFER"
}

@Dao
interface LifeDao {
    // For [liveRows]: what changed since a moment, and a print of the whole table to check the result against.
    @Query("SELECT * FROM life_items WHERE updatedAt >= :at") suspend fun itemsSince(at: Long): List<LifeItem>
    @Query("SELECT COUNT(*) AS n, COALESCE(SUM(updatedAt), 0) AS sum FROM life_items WHERE deletedAt IS NULL") suspend fun itemsPrint(): RowsPrint
    @Query("SELECT * FROM money_tx WHERE deletedAt IS NULL AND debtId = :debt") suspend fun repayments(debt: String): List<MoneyTx>
    @Query("SELECT * FROM money_tx WHERE updatedAt >= :at") suspend fun txSince(at: Long): List<MoneyTx>
    @Query("SELECT COUNT(*) AS n, COALESCE(SUM(updatedAt), 0) AS sum FROM money_tx WHERE deletedAt IS NULL") suspend fun txPrint(): RowsPrint

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(i: LifeItem)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putTx(t: MoneyTx)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertItems(x: List<LifeItem>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertTxs(x: List<MoneyTx>)

    @Query("SELECT * FROM life_items WHERE id = :id") suspend fun item(id: String): LifeItem?
    @Query("SELECT * FROM money_tx WHERE id = :id") suspend fun tx(id: String): MoneyTx?
    @Query("SELECT * FROM life_items WHERE kind = :kind AND deletedAt IS NULL ORDER BY COALESCE(day, 0) DESC, createdAt DESC") suspend fun ofKind(kind: String): List<LifeItem>
    @Query("SELECT * FROM life_items WHERE kind = :kind AND day = :day AND deletedAt IS NULL ORDER BY createdAt DESC") suspend fun ofKindOn(kind: String, day: Long): List<LifeItem>
    /** Those of a kind with their flag set: the running time log, and no other of thousands. */
    @Query("SELECT * FROM life_items WHERE kind = :kind AND flag = 1 AND deletedAt IS NULL") suspend fun flagged(kind: String): List<LifeItem>
    /** Events and tasks that have something beyond their day, which is where reminders are kept. */
    @Query("SELECT * FROM life_items WHERE kind IN ('event', 'task') AND extra LIKE '{%' AND deletedAt IS NULL") suspend fun planned(): List<LifeItem>
    /** Everything whose words lead to something of the app, for the study side: it need not have all of Life in memory. */
    /** What may be on a day: its own plans, and events that repeat or last several days. */
    @Query("SELECT * FROM life_items WHERE deletedAt IS NULL AND ((kind = 'event' AND day <= :day AND (day = :day OR extra LIKE '{%')) OR (kind = 'task' AND flag = 0 AND day = :day))") fun observePlansNear(day: Long): Flow<List<LifeItem>>
    @Query("SELECT extra FROM life_items WHERE kind = 'wallet' AND deletedAt IS NULL ORDER BY createdAt LIMIT 1") suspend fun firstCurrency(): String?
    @Query("SELECT * FROM life_items WHERE deletedAt IS NULL") suspend fun liveItems(): List<LifeItem>
    /** Deleted ones too, for the names of things that point at them. */
    @Query("SELECT * FROM life_items WHERE kind = :kind") suspend fun everyOf(kind: String): List<LifeItem>
    @Query("SELECT * FROM money_tx WHERE deletedAt IS NULL ORDER BY day DESC, createdAt DESC") suspend fun liveTx(): List<MoneyTx>
    @Query("SELECT * FROM life_items") suspend fun allItems(): List<LifeItem>
    @Query("SELECT * FROM money_tx") suspend fun allTx(): List<MoneyTx>
    @Query("SELECT * FROM life_items WHERE deletedAt IS NOT NULL") suspend fun deletedItems(): List<LifeItem>
    @Query("SELECT * FROM money_tx WHERE deletedAt IS NOT NULL") suspend fun deletedTx(): List<MoneyTx>
    @Query("SELECT source, MIN(stamp) AS stamp FROM life_chunks GROUP BY source") suspend fun chunkStamps(): List<SourceStamp>
    @Query("SELECT id, source, kind, text, day FROM life_chunks") suspend fun passages(): List<Passage>
    @Query("SELECT * FROM life_chunks WHERE source IN (:sources)") suspend fun chunksOf(sources: List<String>): List<LifeChunk>
    @Query("SELECT COUNT(*) FROM life_chunks") suspend fun chunkCount(): Int
    @Query("SELECT id, text FROM life_chunks WHERE vector IS NULL OR model != :mark LIMIT :n") suspend fun chunksWithout(mark: String, n: Int): List<PassageText>
    @Query("SELECT COUNT(*) FROM life_chunks WHERE vector IS NULL OR model != :mark") suspend fun chunksMissing(mark: String): Int
    @Query("SELECT id, vector FROM life_chunks WHERE model = :mark AND vector IS NOT NULL AND id > :after ORDER BY id LIMIT :n") suspend fun chunkVectors(mark: String, after: String, n: Int): List<PassageVector>
    @Query("UPDATE life_chunks SET vector = :vector, model = :mark WHERE id = :id AND (:text IS NULL OR text = :text)") suspend fun setChunkVector(id: String, text: String?, vector: ByteArray, mark: String)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putChunks(x: List<LifeChunk>)
    @Query("DELETE FROM life_chunks WHERE source IN (:sources)") suspend fun dropChunks(sources: List<String>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putTrash(x: TrashEntry)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertTrash(x: List<TrashEntry>)
    @Query("SELECT * FROM trash_box WHERE id = :id") suspend fun trashEntry(id: String): TrashEntry?
    @Query("SELECT * FROM trash_box") suspend fun allTrash(): List<TrashEntry>
    @Query("DELETE FROM trash_box") suspend fun clearTrashTable()
    @Query("DELETE FROM life_items") suspend fun clearItems()
    @Query("DELETE FROM money_tx") suspend fun clearTx()

    @Query("""SELECT * FROM life_items WHERE deletedAt IS NULL AND kind NOT IN ('password', 'doc')
        AND (title LIKE :q OR body LIKE :q OR tag LIKE :q OR url LIKE :q) ORDER BY updatedAt DESC LIMIT 120""")
    suspend fun search(q: String): List<LifeItem>

    @Query("SELECT * FROM money_tx WHERE deletedAt IS NULL AND (note LIKE :q OR person LIKE :q OR eventTag LIKE :q) ORDER BY day DESC LIMIT 60")
    suspend fun searchTx(q: String): List<MoneyTx>
}
