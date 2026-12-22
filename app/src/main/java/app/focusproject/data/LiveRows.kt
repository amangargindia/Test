package app.focusproject.data

import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow

/** How many live rows a table has and their change times added up: two lists with the same print hold the same rows. */
data class RowsPrint(val n: Int, val sum: Long)

/**
 * All live rows of a table, sorted by [order], as a flow that costs little when one row changes. Room's own flow reads the
 * whole table again after every write: with years of journal text that is a pause at every tick and every autosave. Here
 * only the rows changed [since] the last look are read and put in their place. The table's [print] then says whether that
 * was everything. If not (a backup was restored, or the phone's clock was set back) all of it is read again, so what the
 * screens show can never stay different from what is stored.
 */
fun <T> liveRows(
    db: RoomDatabase, table: String, order: Comparator<T>,
    all: suspend () -> List<T>, since: suspend (Long) -> List<T>, print: suspend () -> RowsPrint,
    id: (T) -> String, at: (T) -> Long, gone: (T) -> Boolean,
): Flow<List<T>> = flow {
    var have: List<T>? = null; var seen = 0L
    suspend fun fresh(): List<T> = all().sortedWith(order).also { l -> seen = maxOf(seen, l.maxOfOrNull(at) ?: 0L) }
    /** [old] with what changed since put in its place; null when that does not add up to what is stored. */
    suspend fun step(old: List<T>): List<T>? {
        val changed = since(seen); val now = print()
        // A row read before and not changed since is the same one: nothing to do for it.
        val known = HashMap<String, T>(changed.size * 2); if (changed.isNotEmpty()) { val ids = changed.mapTo(HashSet()) { id(it) }; old.forEach { if (id(it) in ids) known[id(it)] = it } }
        val news = changed.filter { c -> val k = known[id(c)]; if (k == null) !gone(c) else c != k }
        val next = if (news.isEmpty()) old else {
            val ids = news.mapTo(HashSet()) { id(it) }
            val out = ArrayList<T>(old.size + news.size); old.filterTo(out) { id(it) !in ids }; news.filterTo(out) { !gone(it) }
            out.sortWith(order); out
        }
        if (next.size != now.n || next.sumOf(at) != now.sum) return null
        seen = maxOf(seen, changed.maxOfOrNull(at) ?: 0L)
        return next
    }
    db.invalidationTracker.createFlow(table).conflate().collect {
        val old = have
        // Something can be written between the two reads of a step: a second look then has it.
        val next = if (old == null) fresh() else step(old) ?: step(old) ?: fresh()
        if (next !== old) { have = next; emit(next) }
    }
}
