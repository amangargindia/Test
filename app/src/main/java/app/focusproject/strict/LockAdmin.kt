package app.focusproject.strict

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.os.UserManager
import android.provider.Settings
import android.view.inputmethod.InputMethodManager

/**
 * Phone administrator for the focus lock.
 *
 * As an ordinary device administrator (switched on in the app), Focus cannot be uninstalled or force-stopped
 * without first switching the administrator off, and that is in Settings, which a lock blocks.
 *
 * As the phone's owner (set once with a computer, see docs/FOCUS_LOCK.md), Focus also, only while a lock runs:
 * blocks starting in safe mode, USB debugging, other users and guest mode, uninstalling apps and the app
 * controls in Settings. Everything is lifted again when the lock ends.
 */
class LockAdmin : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        if (StrictLock.of(context).active || AppBlocks.of(context).active) "A focus lock or app block is running. Switching this off now is not possible; it stays on until the lock ends."
        else "Focus can be uninstalled once this is switched off."

    override fun onEnabled(context: Context, intent: Intent) = LockControl.sync(context)

    companion object {
        fun component(context: Context) = ComponentName(context, LockAdmin::class.java)
    }
}

/** User restrictions the phone owner applies during a lock, and lifts after. Separate from Android, so tested. */
object Hardening {
    interface Owner {
        val isOwner: Boolean
        fun add(restriction: String)
        fun clear(restriction: String)
        fun blockUninstall(blocked: Boolean)
    }

    val restrictions: List<String> = buildList {
        add(UserManager.DISALLOW_SAFE_BOOT)
        add(UserManager.DISALLOW_DEBUGGING_FEATURES)
        add(UserManager.DISALLOW_ADD_USER)
        add(UserManager.DISALLOW_APPS_CONTROL)
        add(UserManager.DISALLOW_UNINSTALL_APPS)
        if (Build.VERSION.SDK_INT >= 28) add(UserManager.DISALLOW_USER_SWITCH)
    }

    /** Applies or lifts the restrictions to match the lock. Safe to call any number of times. */
    fun sync(lockActive: Boolean, owner: Owner) {
        if (!owner.isOwner) return
        for (r in restrictions) runCatching { if (lockActive) owner.add(r) else owner.clear(r) }
        runCatching { owner.blockUninstall(lockActive) }
    }

    fun owner(context: Context): Owner {
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        val admin = LockAdmin.component(context)
        return object : Owner {
            override val isOwner get() = runCatching { dpm.isDeviceOwnerApp(context.packageName) }.getOrDefault(false)
            override fun add(restriction: String) = dpm.addUserRestriction(admin, restriction)
            override fun clear(restriction: String) = dpm.clearUserRestriction(admin, restriction)
            override fun blockUninstall(blocked: Boolean) = dpm.setUninstallBlocked(admin, context.packageName, blocked)
        }
    }
}

/** Everything that starts, extends and keeps up a lock, so each path does the same. */
object LockControl {
    fun start(context: Context, minutes: Int, apps: Boolean, notifications: Boolean, silence: Boolean) {
        val lock = StrictLock.of(context)
        if (!lock.active) {
            lock.clearHeld()
            lock.homeAtStart = defaultHome(context) + keyboards(context)
        }
        lock.start(minutes * 60_000L, apps, notifications, silence && notifications)
        sync(context)
    }

    fun extend(context: Context, minutes: Int) {
        StrictLock.of(context).extend(minutes * 60_000L)
        sync(context)
    }

    /** Brings the owner restrictions and the end alarm in line with the lock. Called often; cheap. */
    fun sync(context: Context) {
        val lock = StrictLock.of(context)
        lock.checkpoint()
        val blocks = AppBlocks.of(context)
        blocks.checkpoint()
        Hardening.sync(lock.active || blocks.active, Hardening.owner(context))
        scheduleEnd(context, lock, blocks)
    }

    /** Blocks apps for a long time (extend-only) and protects Focus meanwhile. */
    fun block(context: Context, packages: Collection<String>, durationMs: Long) {
        AppBlocks.of(context).block(packages, durationMs)
        sync(context)
    }

    fun extendBlock(context: Context, pkg: String, ms: Long) {
        AppBlocks.of(context).extend(pkg, ms)
        sync(context)
    }

    private fun scheduleEnd(context: Context, lock: StrictLock, blocks: AppBlocks) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(context, 7301, Intent(context, LockEndReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val left = (listOf(lock.remainingMs()) + blocks.remaining().values).filter { it > 0 }.minOrNull() ?: 0
        if (left <= 0) { am.cancel(pi); return }
        val at = SystemClock.elapsedRealtime() + left + 1000
        runCatching { am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi) }
            .onFailure { am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi) }
    }

    /** The launcher set as the home screen now, and the phone's own launchers. */
    fun defaultHome(context: Context): Set<String> {
        val pm = context.packageManager
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val current = runCatching { pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName }.getOrNull()
        val system = runCatching {
            pm.queryIntentActivities(home, 0).filter { it.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0 }
                .map { it.activityInfo.packageName }
        }.getOrDefault(emptyList())
        return (system + listOfNotNull(current?.takeIf { it != "android" })).toSet() - LockPolicy.neverAllowable
    }

    /** The keyboard in use and the phone's own keyboards; another installed keyboard is not a way out. */
    fun keyboards(context: Context): Set<String> {
        val current = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')
        }.getOrNull()
        val system = runCatching {
            context.getSystemService(InputMethodManager::class.java).enabledInputMethodList
                .filter { it.serviceInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0 }.map { it.packageName }
        }.getOrDefault(emptyList())
        return (system + listOfNotNull(current)).toSet() - LockPolicy.neverAllowable
    }
}

/** Fires when a lock should end (and after it is made longer, it simply sets itself again). */
class LockEndReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = LockControl.sync(context)
}

/** After a restart or an update: the lock carries on with the time that was left. */
class LockBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = LockControl.sync(context)
}
