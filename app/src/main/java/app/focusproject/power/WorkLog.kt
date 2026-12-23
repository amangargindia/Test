package app.focusproject.power

import android.content.Context
import android.os.SystemClock
import androidx.core.content.edit
import java.time.LocalDate

/** What Focus did in the background: how often and for how long, by day. Shown on the Battery page. */
class WorkLog(context: Context) {
    private val sp = context.getSharedPreferences("work_log", Context.MODE_PRIVATE)

    data class Row(val what: String, val times: Int, val ms: Long)

    suspend fun <T> time(what: String, block: suspend () -> T): T {
        val from = SystemClock.elapsedRealtime()
        try { return block() } finally { add(what, SystemClock.elapsedRealtime() - from) }
    }

    @Synchronized fun add(what: String, ms: Long, day: Long = LocalDate.now().toEpochDay()) {
        val key = "$day|$what"; val old = row(what, sp.getString(key, null))
        sp.edit {
            if (sp.all.keys.none { it.startsWith("$day|") }) sp.all.keys.filter { (it.substringBefore('|').toLongOrNull() ?: 0) < day - KEEP }.forEach { remove(it) }
            putString(key, "${old.times + 1},${old.ms + ms.coerceAtLeast(0)}")
        }
    }

    /** The last [days] days together, the longest work first. */
    fun rows(days: Int = 1, today: Long = LocalDate.now().toEpochDay()): List<Row> = sp.all.entries
        .filter { (it.key.substringBefore('|').toLongOrNull() ?: 0) > today - days }
        .groupBy({ it.key.substringAfter('|') }) { row(it.key.substringAfter('|'), it.value as? String) }
        .map { (what, l) -> Row(what, l.sumOf { it.times }, l.sumOf { it.ms }) }.sortedByDescending { it.ms }

    private fun row(what: String, v: String?): Row = v.orEmpty().split(',').let { Row(what, it.getOrNull(0)?.toIntOrNull() ?: 0, it.getOrNull(1)?.toLongOrNull() ?: 0) }

    companion object {
        private const val KEEP = 30
        const val BACKUP = "Backup on this phone"; const val DRIVE = "Google Drive backup"; const val CLOUD = "Kindle sync"
        const val NOTES = "Search index of notes"; const val LIFE = "Search index of Life"; const val CALENDAR = "Google Calendar"
        const val CHECK = "Weekly check of the data"; const val SHRINK = "Making attachments smaller"; const val WIDGETS = "Widgets"; const val REMINDERS = "Reminders"; const val AI = "AI tasks"; const val TIMER = "Study timer"
    }
}
