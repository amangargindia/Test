package app.focusproject.power

import android.content.Context
import androidx.core.content.edit

/**
 * Counts the changes to each kind of data, so work in the background (a backup, an upload, a search index) knows whether
 * there is anything new since it last ran, and stays asleep when there is not.
 */
class Changes(context: Context) {
    private val sp = context.getSharedPreferences("changes", Context.MODE_PRIVATE)

    @Synchronized fun mark(vararg what: String) = sp.edit { what.forEach { putLong("n:$it", sp.getLong("n:$it", 0) + 1) } }

    /** The settings as they are now: counted as a change only when they differ from last time. */
    @Synchronized fun settings(all: String): Boolean {
        val h = all.hashCode()
        if (sp.getInt("settingsHash", 0) == h) return false
        sp.edit { putInt("settingsHash", h) }; mark(SETTINGS)
        return true
    }

    /** The counts [job] should remember when it is done, or null when nothing it looks at has changed since last time. */
    @Synchronized fun news(job: String, vararg what: String): Map<String, Long>? =
        what.associateWith { sp.getLong("n:$it", 0) }.takeIf { m -> m.any { (k, n) -> sp.getLong("d:$job:$k", -1) != n } }

    /** [seen] is what [news] gave when the job began: a change made while it ran is still news to the next one. */
    @Synchronized fun done(job: String, seen: Map<String, Long>) = sp.edit { seen.forEach { (k, n) -> putLong("d:$job:$k", n) } }

    /** Runs [work] when there is news for [job], and remembers it when it went well. Returns whether it ran. */
    suspend fun work(job: String, vararg what: String, work: suspend () -> Boolean): Boolean {
        val seen = news(job, *what) ?: return false
        if (work()) done(job, seen)
        return true
    }

    companion object {
        /** Projects, tasks, sessions, cards. */ const val STUDY = "study"
        const val NOTES = "notes"
        const val LIFE = "life"
        const val SETTINGS = "settings"
    }
}
