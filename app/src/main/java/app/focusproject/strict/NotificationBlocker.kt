package app.focusproject.strict

import android.app.Notification
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Holds back notifications during a lock. Notifications of apps that are not allowed are snoozed
 * until the lock ends, so they come back afterwards and nothing is lost; ones already showing when the lock starts
 * are snoozed too. Calls, alarms, the system and Focus itself always come through.
 *
 * With "silence" on, the phone is also put in Do Not Disturb (priority only: starred contacts, repeat callers and
 * alarms still ring) for the lock, so a sound cannot play in the moment before a notification is snoozed. The
 * previous mode is restored when the lock ends.
 */
class NotificationBlocker : NotificationListenerService() {
    private val lock by lazy { StrictLock.of(this) }
    private val blocks by lazy { AppBlocks.of(this) }
    private val main = Handler(Looper.getMainLooper())
    private var connected = false
    private var wasBlocking = false
    /** Kept on disk, so Do Not Disturb is undone even if Focus was restarted during the lock. */
    private val dnd by lazy { getSharedPreferences("strict_dnd", MODE_PRIVATE) }
    private var silenced: Boolean
        get() = dnd.getBoolean("silenced", false)
        set(v) { dnd.edit().putBoolean("silenced", v).apply() }
    private var prior: Int
        get() = dnd.getInt("prior", INTERRUPTION_FILTER_ALL)
        set(v) { dnd.edit().putInt("prior", v).apply() }

    private val tick = object : Runnable {
        override fun run() {
            lock.checkpoint(30_000)
            runCatching { apply() }
            // Only to put the sound mode back when the time is up; a lock that starts or changes says so itself.
            if (lock.notificationsBlocked) main.postDelayed(this, minOf(60_000L, lock.remainingMs() + 60))
        }
    }
    private val changed: () -> Unit = { main.post { main.removeCallbacks(tick); main.post(tick) } }

    override fun onListenerConnected() {
        connected = true
        alive = true
        lock.listen(changed)
        blocks.listen(changed)
        main.post(tick)
    }

    override fun onListenerDisconnected() {
        connected = false
        alive = false
        lock.unlisten(changed)
        blocks.unlisten(changed)
        main.removeCallbacksAndMessages(null)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        if (lock.notificationsBlocked) runCatching { hold(sbn) } else runCatching { holdBlocked(sbn) }
    }

    private fun apply() {
        if (!connected) return
        val blocking = lock.notificationsBlocked
        if (blocking && !wasBlocking) runCatching { activeNotifications?.forEach { hold(it) } }
        if (!blocking && blocks.active) runCatching { activeNotifications?.forEach { holdBlocked(it) } }
        if (lock.silence && !silenced) {
            runCatching { prior = currentInterruptionFilter; requestInterruptionFilter(INTERRUPTION_FILTER_PRIORITY); silenced = true }
        }
        if (!blocking && silenced) {
            // Back to how it was, unless the person changed it meanwhile.
            runCatching {
                val back = prior.takeIf { it > 0 && it != INTERRUPTION_FILTER_PRIORITY } ?: INTERRUPTION_FILTER_ALL
                if (currentInterruptionFilter == INTERRUPTION_FILTER_PRIORITY) requestInterruptionFilter(back)
            }
            silenced = false
        }
        wasBlocking = blocking
    }

    private fun hold(sbn: StatusBarNotification) {
        val n = sbn.notification ?: return
        if (LockPolicy.keepNotification(sbn.packageName, packageName, n.category, lock.allowed)) return
        // Ongoing ones (music players, downloads) cannot be snoozed; the app lock covers the app itself.
        if (sbn.isOngoing || (n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) return
        snooze(sbn)
        lock.recordHeld(label(sbn.packageName))
    }

    /** A blocked app's notification waits until its block ends. */
    private fun holdBlocked(sbn: StatusBarNotification) {
        val left = blocks.leftMs(sbn.packageName)
        if (left <= 0 || sbn.isOngoing || (sbn.notification.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) return
        if (runCatching { snoozeNotification(sbn.key, left + 3000) }.isFailure) runCatching { cancelNotification(sbn.key) }
    }

    private fun snooze(sbn: StatusBarNotification) {
        val until = lock.remainingMs() + 3000
        val ok = runCatching { snoozeNotification(sbn.key, until) }.isSuccess
        // A phone that does not snooze: take it down instead; it is counted and shown after the lock.
        if (!ok) runCatching { cancelNotification(sbn.key) }
    }

    private fun label(pkg: String) = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    companion object {
        @Volatile var alive = false; private set
    }
}
