package app.focusproject.strict

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings

/**
 * Long app blocks: chosen apps cannot be opened for hours, days or weeks, outside any focus session. A block can
 * only be made longer, never shortened or lifted, and it carries on after a restart.
 *
 * Time is counted with the uptime clock while the phone is on, so changing the date or time does not shorten a
 * block. Time while the phone was off counts only if the phone kept automatic (network) time on before and after
 * the restart, and only forward; otherwise it does not count, so a block can never end early.
 */
class AppBlocks(private val prefs: SharedPreferences, private val clock: Clock) {

    interface Clock {
        fun elapsed(): Long
        fun boot(): Int
        fun wall(): Long
        fun autoTime(): Boolean
    }

    /** Remaining time per package, after counting the time since the last save. */
    @Synchronized fun remaining(): Map<String, Long> {
        val saved = load()
        if (saved.isEmpty()) return emptyMap()
        val sameBoot = prefs.getInt(BOOT, -1) == clock.boot() && clock.elapsed() >= prefs.getLong(ANCHOR, 0)
        val passed = if (sameBoot) clock.elapsed() - prefs.getLong(ANCHOR, 0)
        else {
            // A restart: count the time it was off only with network time on at both ends, and never backwards.
            val credit = if (prefs.getBoolean(AUTO, false) && clock.autoTime()) (clock.wall() - prefs.getLong(WALL, clock.wall())).coerceIn(0, MAX_MS) else 0
            save(saved.mapValues { (it.value - credit).coerceAtLeast(0) }.filterValues { it > 0 })
            return load()
        }
        return saved.mapValues { (it.value - passed).coerceAtLeast(0) }.filterValues { it > 0 }
    }

    /**
     * Saves the time left (at boot, and now and then while a block runs). It may be called as often as wanted: with
     * [every] it writes only when the last save is that old. Once no block is left there is nothing to save.
     */
    @Synchronized fun checkpoint(every: Long = 0) {
        if (load().isEmpty()) { if (prefs.contains(MAP)) prefs.edit().remove(MAP).apply(); return }
        val sameBoot = prefs.getInt(BOOT, -1) == clock.boot()
        if (every > 0 && sameBoot && clock.elapsed() - prefs.getLong(ANCHOR, 0) in 0 until every && remaining().size == load().size) return
        save(remaining())
    }

    fun blocked(): Set<String> = remaining().keys
    val active: Boolean get() = remaining().isNotEmpty()
    fun leftMs(pkg: String): Long = remaining()[pkg] ?: 0
    fun endsAt(pkg: String): Long = clock.wall() + leftMs(pkg)

    /**
     * Blocks [packages] for [durationMs], or keeps a longer block that is already running (a block never gets
     * shorter). Packages that must stay usable are refused by the caller through [AppBlockPolicy].
     */
    @Synchronized fun block(packages: Collection<String>, durationMs: Long) {
        require(durationMs > 0) { "A block needs a length" }
        val now = remaining().toMutableMap()
        for (p in packages) now[p] = maxOf(now[p] ?: 0, durationMs.coerceAtMost(MAX_MS))
        save(now, changed = true)
    }

    /** Makes a running block longer; never shorter, at most [MAX_MS] in all from now. */
    @Synchronized fun extend(pkg: String, ms: Long) {
        require(ms > 0) { "A block can only be made longer" }
        val now = remaining().toMutableMap()
        val left = now[pkg] ?: return
        now[pkg] = maxOf(left, (left + ms).coerceAtMost(MAX_MS))
        save(now, changed = true)
    }

    private fun load(): Map<String, Long> = prefs.getString(MAP, "")!!.lines().mapNotNull { l ->
        val i = l.lastIndexOf('\t'); if (i <= 0) null else l.substring(i + 1).toLongOrNull()?.let { l.substring(0, i) to it }
    }.toMap()

    private fun save(m: Map<String, Long>, changed: Boolean = false) {
        prefs.edit().putString(MAP, m.entries.joinToString("\n") { "${it.key}\t${it.value}" })
            .putLong(ANCHOR, clock.elapsed()).putInt(BOOT, clock.boot()).putLong(WALL, clock.wall()).putBoolean(AUTO, clock.autoTime())
            .apply { if (changed) putInt(REV, prefs.getInt(REV, 0) + 1) }
            .commit()
    }

    /** Calls [l] when a block is made or made longer. Saving the time left never calls it (see [StrictLock.listen]). */
    fun listen(l: () -> Unit) = signals.add(l)
    fun unlisten(l: () -> Unit) = signals.remove(l)
    private val signals = Signals(prefs) { it == null || it == REV }

    companion object {
        private const val MAP = "blocks"; private const val ANCHOR = "anchor"; private const val BOOT = "boot"
        private const val WALL = "wall"; private const val AUTO = "autoTime"; private const val REV = "rev"
        /** The longest a block can be from now. */
        const val MAX_MS = 60L * 24 * 3_600_000

        @Volatile private var instance: AppBlocks? = null
        @androidx.annotation.VisibleForTesting fun resetForTests() { instance = null }
        fun of(context: Context): AppBlocks = instance ?: synchronized(this) {
            instance ?: AppBlocks(context.applicationContext.getSharedPreferences("app_blocks", Context.MODE_PRIVATE), DeviceClock(context.applicationContext)).also { instance = it }
        }
    }

    private class DeviceClock(private val context: Context) : Clock {
        override fun elapsed() = SystemClock.elapsedRealtime()
        override fun boot() = runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT) }.getOrDefault(0)
        override fun wall() = System.currentTimeMillis()
        override fun autoTime() = runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.AUTO_TIME) == 1 }.getOrDefault(false)
    }
}

/** What may be blocked for long, and the screens that would switch Focus off while a block runs. */
object AppBlockPolicy {
    /** Settings, installers and phone managers (needed to keep the phone usable), and Focus itself, cannot be blocked. */
    fun blockable(pkg: String, own: String, mustWork: Set<String>): Boolean =
        pkg != own && pkg !in mustWork && !LockPolicy.isNeverAllowable(pkg) && pkg !in LockPolicy.neverAllowable && pkg !in LockPolicy.alwaysAllowed

    /**
     * True when a Settings screen shows one of [markers] (the descriptions of Focus's accessibility service and phone
     * admin): those are the pages that switch them off, so they are closed while a block runs.
     */
    fun guardedScreen(pkg: String?, texts: Sequence<String>, markers: List<String>): Boolean {
        if (pkg == null || !(LockPolicy.isNeverAllowable(pkg) || pkg in LockPolicy.neverAllowable)) return false
        return texts.any { t -> markers.any { m -> m.isNotBlank() && t.contains(m, ignoreCase = true) } }
    }
}
