package app.focusproject.strict

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings

/**
 * The focus lock: while it runs, only allowed apps can be used and other apps'
 * notifications are held back. It is started with a session and cannot be turned off before its time is up,
 * not even by ending the session; it can only be made longer.
 *
 * Time is counted with the phone's uptime clock, not the wall clock, so changing the date or time does not shorten
 * it. The time left is saved every half minute; after a restart the lock continues with what was left (the time
 * the phone was off does not count).
 */
class StrictLock(private val prefs: SharedPreferences, private val clock: Clock = Clock.System) {

    interface Clock {
        fun elapsed(): Long
        fun boot(): Int
        fun wall(): Long
        object System : Clock {
            override fun elapsed() = SystemClock.elapsedRealtime()
            override fun boot() = 0
            override fun wall() = java.lang.System.currentTimeMillis()
        }
    }

    /** Saves the time left. It may be called as often as wanted: with [every] it writes only when the last save is that old. */
    @Synchronized fun checkpoint(every: Long = 0) {
        if (!prefs.getBoolean(ACTIVE, false)) return
        val left = remainingMs()
        if (left <= 0) { clear(); return }
        if (every > 0 && clock.elapsed() - prefs.getLong(ANCHOR, 0) in 0 until every) return
        prefs.edit().putLong(REMAINING, left).putLong(ANCHOR, clock.elapsed()).putInt(BOOT, clock.boot()).apply()
    }

    @Synchronized fun remainingMs(): Long {
        if (!prefs.getBoolean(ACTIVE, false)) return 0
        val saved = prefs.getLong(REMAINING, 0)
        // After a restart the uptime clock starts again: continue from what was saved.
        if (prefs.getInt(BOOT, -1) != clock.boot() || clock.elapsed() < prefs.getLong(ANCHOR, 0)) {
            prefs.edit().putLong(ANCHOR, clock.elapsed()).putInt(BOOT, clock.boot()).apply()
            return saved
        }
        return (saved - (clock.elapsed() - prefs.getLong(ANCHOR, 0))).coerceAtLeast(0)
    }

    val active: Boolean get() = remainingMs() > 0
    val appsLocked: Boolean get() = active && prefs.getBoolean(APPS, false)
    val notificationsBlocked: Boolean get() = active && prefs.getBoolean(NOTIFS, false)
    val silence: Boolean get() = notificationsBlocked && prefs.getBoolean(DND, false)
    /** When the lock ends, for display only. */
    val endsAt: Long get() = clock.wall() + remainingMs()

    /**
     * Starts a lock of [durationMs], or makes a running one longer; what is already on stays on (a lock is never
     * weakened while it runs).
     */
    @Synchronized fun start(durationMs: Long, apps: Boolean, notifications: Boolean, silence: Boolean) {
        require(durationMs > 0) { "The lock needs a length" }
        if (!apps && !notifications) return
        val running = active
        val left = maxOf(remainingMs(), durationMs.coerceAtMost(MAX_MS))
        prefs.edit()
            .putBoolean(ACTIVE, true).putLong(REMAINING, left).putLong(ANCHOR, clock.elapsed()).putInt(BOOT, clock.boot())
            .putBoolean(APPS, apps || (running && prefs.getBoolean(APPS, false)))
            .putBoolean(NOTIFS, notifications || (running && prefs.getBoolean(NOTIFS, false)))
            .putBoolean(DND, silence || (running && prefs.getBoolean(DND, false)))
            .putInt(REV, prefs.getInt(REV, 0) + 1).apply()
    }

    @Synchronized fun extend(ms: Long) {
        if (!active) return
        require(ms > 0) { "A lock can only be made longer" }
        val left = maxOf(remainingMs(), (remainingMs() + ms).coerceAtMost(MAX_MS))
        prefs.edit().putLong(REMAINING, left).putLong(ANCHOR, clock.elapsed()).putInt(BOOT, clock.boot()).putInt(REV, prefs.getInt(REV, 0) + 1).apply()
    }

    /** Launchers and keyboards in use when the lock started: they stay usable (others installed later do not). */
    var homeAtStart: Set<String>
        get() = prefs.getStringSet(HOME, emptySet())!!
        set(v) { prefs.edit().putStringSet(HOME, v).apply() }

    private fun clear() {
        prefs.edit().putBoolean(ACTIVE, false).putLong(REMAINING, 0).putBoolean(APPS, false).putBoolean(NOTIFS, false).putBoolean(DND, false).apply()
    }

    // ---- settings that are not the lock itself ----

    /** Apps the person chose to keep usable during a lock. Settings-like apps are never in it (see [LockPolicy]). */
    var allowed: Set<String>
        get() = prefs.getStringSet(ALLOWED, emptySet())!!.filterNot { LockPolicy.isNeverAllowable(it) }.toSet()
        set(v) {
            // During a lock the list can only get shorter: adding an app then would be a way out.
            val now = allowed
            val next = if (active) v.intersect(now) else v
            prefs.edit().putStringSet(ALLOWED, next.filterNot { LockPolicy.isNeverAllowable(it) }.toSet()).apply()
        }

    var defaultApps: Boolean
        get() = prefs.getBoolean("defaultApps", false)
        set(v) { prefs.edit().putBoolean("defaultApps", v).apply() }
    var defaultNotifications: Boolean
        get() = prefs.getBoolean("defaultNotifications", false)
        set(v) { prefs.edit().putBoolean("defaultNotifications", v).apply() }
    var defaultSilence: Boolean
        get() = prefs.getBoolean("defaultSilence", false)
        set(v) { prefs.edit().putBoolean("defaultSilence", v).apply() }
    var defaultMinutes: Int
        get() = prefs.getInt("defaultMinutes", 50)
        set(v) { prefs.edit().putInt("defaultMinutes", v).apply() }

    /** Notifications held back during the last lock, per app label, shown once it ends. */
    fun recordHeld(app: String) {
        val m = held().toMutableMap(); m[app] = (m[app] ?: 0) + 1
        prefs.edit().putString(HELD, m.entries.joinToString("\n") { "${it.key}\t${it.value}" }).apply()
    }
    fun held(): Map<String, Int> = prefs.getString(HELD, "")!!.lines().mapNotNull { l ->
        val (k, v) = l.split('\t').takeIf { it.size == 2 } ?: return@mapNotNull null
        v.toIntOrNull()?.let { k to it }
    }.toMap()
    fun clearHeld() { prefs.edit().remove(HELD).apply() }

    /**
     * Calls [l] when a lock starts, is changed or ends, or the allowed apps change. Saving the time left never calls it:
     * the services save it while they listen, and would otherwise wake themselves without end.
     */
    fun listen(l: () -> Unit) = signals.add(l)
    fun unlisten(l: () -> Unit) = signals.remove(l)
    private val signals = Signals(prefs) { it == null || it == REV || it == ACTIVE || it == APPS || it == NOTIFS || it == DND || it == ALLOWED }

    companion object {
        private const val REV = "rev"
        private const val ACTIVE = "active"; private const val REMAINING = "remaining"; private const val ANCHOR = "anchor"
        private const val BOOT = "boot"; private const val APPS = "apps"; private const val NOTIFS = "notifications"
        private const val DND = "dnd"; private const val ALLOWED = "allowed"; private const val HELD = "held"
        private const val HOME = "home"
        /** Longest lock: a day, so a mistake (or many extensions) cannot keep the phone locked for longer. */
        const val MAX_MS = 24 * 3_600_000L

        @Volatile private var instance: StrictLock? = null
        /** Tests only: each test has a fresh app, so the shared lock must be read again. */
        @androidx.annotation.VisibleForTesting fun resetForTests() { instance = null }
        fun of(context: Context): StrictLock = instance ?: synchronized(this) {
            instance ?: StrictLock(context.applicationContext.getSharedPreferences("strict", Context.MODE_PRIVATE), DeviceClock(context.applicationContext)).also { instance = it }
        }
    }

    private class DeviceClock(private val context: Context) : Clock {
        override fun elapsed() = SystemClock.elapsedRealtime()
        override fun boot() = runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT) }.getOrDefault(0)
        override fun wall() = System.currentTimeMillis()
    }
}

/** Listeners for the few keys of [prefs] that [wanted] names. */
internal class Signals(private val prefs: SharedPreferences, private val wanted: (String?) -> Boolean) {
    private val all = java.util.concurrent.ConcurrentHashMap<() -> Unit, SharedPreferences.OnSharedPreferenceChangeListener>()
    fun add(l: () -> Unit) { if (all.containsKey(l)) return; val x = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (wanted(key)) l() }; all[l] = x; prefs.registerOnSharedPreferenceChangeListener(x) }
    fun remove(l: () -> Unit) { all.remove(l)?.let { prefs.unregisterOnSharedPreferenceChangeListener(it) } }
}

/** Which apps and windows a lock lets through. Pure, so it is tested without a phone. */
object LockPolicy {
    /**
     * Apps that could switch the lock off, stop Focus or remove it: they are never allowed during a lock, even if
     * chosen. Settings (accessibility and notification access, app info, force stop), installers and app stores
     * (uninstall), and OnePlus / OPPO phone managers (force stop, auto-launch).
     */
    val neverAllowable = setOf(
        "com.android.settings", "com.oplus.settings", "com.oneplus.settings",
        "com.android.packageinstaller", "com.google.android.packageinstaller", "com.android.vending",
        "com.oneplus.security", "com.coloros.safecenter", "com.oplus.safecenter", "com.coloros.phonemanager", "com.oplus.phonemanager",
        "com.oplus.battery", "com.coloros.oppoguardelf", "com.heytap.market", "com.oppo.market",
        "com.google.android.apps.wellbeing", "com.oplus.wellbeing",
    )

    /** Always usable: the phone's own UI, calls and emergencies, and permission prompts. */
    val alwaysAllowed = setOf(
        "android", "com.android.systemui", "com.android.phone", "com.android.server.telecom", "com.android.dialer",
        "com.google.android.dialer", "com.android.incallui", "com.oplus.incallui", "com.android.emergency",
        "com.google.android.apps.safetyhub", "com.android.permissioncontroller", "com.google.android.permissioncontroller",
        "com.android.contacts", "com.google.android.contacts",
    )

    fun allowed(pkg: String, own: String, home: Set<String>, keyboards: Set<String>, chosen: Set<String>): Boolean =
        pkg == own || pkg in alwaysAllowed || (!isNeverAllowable(pkg) && (pkg in home || pkg in keyboards || pkg in chosen))

    /** Settings-like apps, including phone makers' own settings apps under other names. */
    fun isNeverAllowable(pkg: String): Boolean =
        pkg in neverAllowable || pkg.endsWith(".settings") || pkg.contains(".settings.") || pkg.endsWith(".packageinstaller")

    /** Notifications that are never held back: Focus's own, calls, alarms and the system's. */
    fun keepNotification(pkg: String, own: String, category: String?, chosen: Set<String>): Boolean =
        pkg == own || pkg in alwaysAllowed || category == android.app.Notification.CATEGORY_CALL ||
            category == android.app.Notification.CATEGORY_ALARM || (pkg in chosen && !isNeverAllowable(pkg))

    /** A window on screen. [overlay]: drawn over other apps (chat heads, floating players), not an app screen. */
    data class Win(val pkg: String?, val left: Int, val top: Int, val right: Int, val bottom: Int, val overlay: Boolean = false) {
        val area: Long get() = (right - left).coerceAtLeast(0).toLong() * (bottom - top).coerceAtLeast(0)
    }

    /** What to do: go home (a blocked app fills most of the screen) and which areas to cover. */
    data class Plan(val goHome: Boolean, val cover: List<Win>) { val blocked get() = goHome || cover.isNotEmpty() }

    /**
     * App windows on screen in, a plan out. A blocked window that fills most of the screen is sent home and the
     * whole screen is covered meanwhile; a smaller one (split screen, floating window, picture in picture) is
     * covered where it is, so an allowed app beside it stays usable.
     */
    fun plan(windows: List<Win>, screenW: Int, screenH: Int, allowed: (String) -> Boolean): Plan {
        val blocked = windows.filter { w -> w.pkg != null && !allowed(w.pkg) && w.area > 0 }
        if (blocked.isEmpty()) return Plan(false, emptyList())
        val screen = screenW.toLong() * screenH
        // Going home only helps for an app screen; an overlay stays over the home screen, so it is covered instead.
        val big = blocked.any { !it.overlay && it.area * 10 >= screen * 6 }
        return if (big) Plan(true, listOf(Win(null, 0, 0, screenW, screenH))) else Plan(false, blocked)
    }
}
