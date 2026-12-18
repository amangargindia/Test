package app.focusproject

import android.accessibilityservice.AccessibilityService
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.graphics.Rect
import android.os.UserManager
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.core.app.ApplicationProvider
import app.focusproject.strict.AppLockService
import app.focusproject.strict.Hardening
import app.focusproject.strict.LockAdmin
import app.focusproject.strict.LockControl
import app.focusproject.strict.StrictLock
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.time.Duration
import kotlin.random.Random

/**
 * Simulations of the focus lock: thousands of random days of restarts, clock changes, extensions and new sessions,
 * the phone-owner restrictions, and the app lock service reacting to windows as a phone would report them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class StrictLockSimulationTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    /** Lets time pass on the uptime clock (and runs what the main thread had planned meanwhile). */
    private fun pass(d: Duration) = ShadowLooper.idleMainLooper(d.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS)

    private class FakeClock(var up: Long = 5_000_000, var bootN: Int = 3, var wallMs: Long = 1_700_000_000_000) : StrictLock.Clock {
        override fun elapsed() = up
        override fun boot() = bootN
        override fun wall() = wallMs
    }

    @Before fun clean() {
        StrictLock.resetForTests()
        ctx.getSharedPreferences("strict", Context.MODE_PRIVATE).edit().clear().commit()
    }
    @After fun tidy() = clean()

    // ---------------- the lock's clock, randomised ----------------

    @Test fun randomDaysNeverEndALockEarlyNorWeakenIt() {
        val rnd = Random(20261218)
        repeat(3000) { run ->
            val c = FakeClock()
            val prefs = ctx.getSharedPreferences("sim$run", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
            val l = StrictLock(prefs, c)
            var owed = 0L                        // the least time the lock must still run
            var apps = false; var notifs = false
            repeat(60) {
                when (rnd.nextInt(8)) {
                    0 -> {   // a new session with a lock
                        val ms = (rnd.nextInt(1, 49) * 5) * 60_000L
                        val a = rnd.nextBoolean(); val n = rnd.nextBoolean() || !a
                        val wasActive = l.active
                        l.start(ms, a, n, rnd.nextBoolean())
                        owed = maxOf(owed, minOf(ms, StrictLock.MAX_MS))
                        apps = (wasActive && apps) || a; notifs = (wasActive && notifs) || n
                    }
                    1 -> if (l.active) { val ms = rnd.nextLong(1, 240) * 60_000L; l.extend(ms); owed = maxOf(owed, minOf(owed + ms, StrictLock.MAX_MS)) }
                    2 -> { val dt = rnd.nextLong(0, 3_600_000); c.up += dt; owed = (owed - dt).coerceAtLeast(0) }
                    3 -> l.checkpoint()
                    4 -> { l.checkpoint(); c.bootN++; c.up = rnd.nextLong(5_000, 60_000) }      // clean restart
                    5 -> { c.bootN++; c.up = rnd.nextLong(5_000, 60_000) }                     // power cut: no checkpoint
                    6 -> c.wallMs += rnd.nextLong(-86_400_000L * 400, 86_400_000L * 400)      // date and time changed
                    7 -> { val dt = rnd.nextLong(0, 5_000); c.up += dt; owed = (owed - dt).coerceAtLeast(0); l.checkpoint() }
                }
                val left = l.remainingMs()
                assertTrue("run $run: lock ended early ($left < $owed)", left >= owed)
                assertTrue("run $run: longer than a day", left <= StrictLock.MAX_MS)
                if (left > 0) {
                    if (apps) assertTrue("run $run: app lock weakened", l.appsLocked)
                    if (notifs) assertTrue("run $run: notification block weakened", l.notificationsBlocked)
                } else { apps = false; notifs = false }
            }
            // And it always ends: an hour more than a day after the last change, nothing is left.
            c.up += StrictLock.MAX_MS + 3_600_000
            assertFalse("run $run: never ended", l.active)
            prefs.edit().clear().commit()
        }
    }

    @Test fun extendingGoesPastTheCurrentEndButNotPastADay() {
        val c = FakeClock(); val l = StrictLock(ctx.getSharedPreferences("strict", Context.MODE_PRIVATE), c)
        l.start(30 * 60_000L, apps = true, notifications = false, silence = false)
        l.extend(90 * 60_000L)
        assertEquals(120 * 60_000L, l.remainingMs())
        repeat(30) { l.extend(240 * 60_000L) }
        assertEquals(StrictLock.MAX_MS, l.remainingMs())
        l.start(StrictLock.MAX_MS * 5, apps = true, notifications = true, silence = false)
        assertEquals(StrictLock.MAX_MS, l.remainingMs())
        assertTrue(runCatching { l.extend(-60_000) }.isFailure)
    }

    // ---------------- phone owner ----------------

    private class FakeOwner(override var isOwner: Boolean) : Hardening.Owner {
        val on = mutableSetOf<String>(); var uninstallBlocked = false; var calls = 0
        override fun add(restriction: String) { calls++; on += restriction }
        override fun clear(restriction: String) { calls++; on -= restriction }
        override fun blockUninstall(blocked: Boolean) { uninstallBlocked = blocked }
    }

    @Test fun ownerRestrictionsFollowTheLockExactly() {
        val o = FakeOwner(true)
        Hardening.sync(true, o); Hardening.sync(true, o)
        assertEquals(Hardening.restrictions.toSet(), o.on)
        assertTrue(UserManager.DISALLOW_SAFE_BOOT in o.on && UserManager.DISALLOW_DEBUGGING_FEATURES in o.on && UserManager.DISALLOW_USER_SWITCH in o.on)
        assertTrue(o.uninstallBlocked)
        Hardening.sync(false, o)
        assertTrue(o.on.isEmpty()); assertFalse(o.uninstallBlocked)
        val notOwner = FakeOwner(false)
        Hardening.sync(true, notOwner)
        assertEquals(0, notOwner.calls)
    }

    @Test fun asPhoneOwnerTheRealPolicyManagerGetsTheRestrictionsAndLosesThemAtTheEnd() {
        val dpm = ctx.getSystemService(DevicePolicyManager::class.java)
        shadowOf(dpm).setDeviceOwner(LockAdmin.component(ctx))
        shadowOf(dpm).setActiveAdmin(LockAdmin.component(ctx))
        LockControl.start(ctx, 25, apps = true, notifications = true, silence = false)
        val um = ctx.getSystemService(UserManager::class.java)
        val during = um.userRestrictions
        assertTrue(during.getBoolean(UserManager.DISALLOW_SAFE_BOOT))
        assertTrue(during.getBoolean(UserManager.DISALLOW_UNINSTALL_APPS))
        assertTrue(dpm.isUninstallBlocked(LockAdmin.component(ctx), ctx.packageName))
        // The lock runs out (uptime moves on), and the next sync lifts everything.
        pass(Duration.ofMinutes(26))
        pass(Duration.ofMinutes(26))
        LockControl.sync(ctx)
        assertFalse(StrictLock.of(ctx).active)
        val after = um.userRestrictions
        assertFalse(after.getBoolean(UserManager.DISALLOW_SAFE_BOOT))
        assertFalse(dpm.isUninstallBlocked(LockAdmin.component(ctx), ctx.packageName))
    }

    // ---------------- the app lock service, fed windows like a phone ----------------

    private fun window(pkg: String?, r: Rect, active: Boolean = true): AccessibilityWindowInfo {
        val w = AccessibilityWindowInfo.obtain()
        shadowOf(w).setType(AccessibilityWindowInfo.TYPE_APPLICATION)
        shadowOf(w).setBoundsInScreen(r)
        shadowOf(w).setActive(active)
        if (pkg != null) shadowOf(w).setRoot(AccessibilityNodeInfo.obtain().apply { packageName = pkg })
        return w
    }

    private fun screen(service: AppLockService): Rect = service.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds

    private fun covers(service: AppLockService) = (org.robolectric.util.ReflectionHelpers.getField<Any>(service, "covers") as List<*>).size

    private fun show(service: AppLockService, vararg w: AccessibilityWindowInfo, eventPkg: String? = null) {
        shadowOf(service).setWindowsOnDisplay(0, w.toList())
        service.onAccessibilityEvent(AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply { packageName = eventPkg ?: w.firstOrNull()?.root?.packageName })
    }

    @Test fun theServiceBlocksWhatItShouldAndNothingElse() {
        val lock = StrictLock.of(ctx)
        lock.allowed = setOf("org.wikipedia", "com.android.settings")
        LockControl.start(ctx, 30, apps = true, notifications = false, silence = false)
        val service = Robolectric.setupService(AppLockService::class.java)
        val s = screen(service)
        val full = Rect(0, 0, s.width(), s.height())

        // Focus itself and an allowed app: nothing happens.
        show(service, window(ctx.packageName, full))
        show(service, window("org.wikipedia", full))
        assertEquals(0, covers(service)); assertTrue(shadowOf(service).globalActionsPerformed.isEmpty())

        // A blocked app full screen: covered and sent home.
        show(service, window("com.instagram.android", full))
        assertEquals(1, covers(service))
        assertTrue(AccessibilityService.GLOBAL_ACTION_HOME in shadowOf(service).globalActionsPerformed)

        // Settings is blocked even though it was put on the allowed list.
        val homes = shadowOf(service).globalActionsPerformed.size
        pass(Duration.ofSeconds(1))
        show(service, window("com.android.settings", full))
        assertTrue(covers(service) >= 1)

        // Split screen: Focus on top, YouTube below. Only YouTube is covered; no trip home.
        val before = shadowOf(service).globalActionsPerformed.size
        show(service, window(ctx.packageName, Rect(0, 0, s.width(), s.height() / 2)), window("com.google.android.youtube", Rect(0, s.height() / 2, s.width(), s.height())))
        assertEquals(1, covers(service))
        assertEquals(before, shadowOf(service).globalActionsPerformed.size)

        // A floating window whose content cannot be read: the package comes from the last window event.
        show(service, window(ctx.packageName, full, active = false), window(null, Rect(10, 10, s.width() / 2, s.height() / 3), active = true), eventPkg = "com.zhiliaoapp.musically")
        assertEquals(1, covers(service))

        // The lock ends: covers go away and blocked apps open again.
        pass(Duration.ofMinutes(31))
        pass(Duration.ofSeconds(2))
        show(service, window("com.instagram.android", full))
        assertEquals(0, covers(service))
        assertTrue(homes > 0)
    }

    @Test fun theTickAloneLiftsCoversWhenTheLockRunsOut() {
        LockControl.start(ctx, 5, apps = true, notifications = false, silence = false)
        val service = Robolectric.setupService(AppLockService::class.java)
        org.robolectric.util.ReflectionHelpers.callInstanceMethod<Unit>(service, "onServiceConnected")
        val s = screen(service)
        show(service, window("com.instagram.android", Rect(0, 0, s.width(), s.height())))
        assertEquals(1, covers(service))
        pass(Duration.ofMinutes(4))
        assertEquals(1, covers(service))     // still locked: the cover stays, with no new window events
        pass(Duration.ofMinutes(2))
        assertEquals(0, covers(service))     // ended: the tick removed it
        assertFalse(StrictLock.of(ctx).active)
    }

    @Test fun otherAppsOverlaysAreCoveredButNotSentHome() {
        LockControl.start(ctx, 30, apps = true, notifications = false, silence = false)
        val service = Robolectric.setupService(AppLockService::class.java)
        val s = screen(service)
        val head = window("com.facebook.orca", Rect(0, 200, 180, 380)).also { shadowOf(it).setType(AccessibilityWindowInfo.TYPE_SYSTEM) }
        val bigFloat = window("com.example.floattube", Rect(0, 0, s.width(), s.height())).also { shadowOf(it).setType(AccessibilityWindowInfo.TYPE_SYSTEM) }
        show(service, window(ctx.packageName, Rect(0, 0, s.width(), s.height()), active = true), head)
        assertEquals(1, covers(service))
        show(service, window(ctx.packageName, Rect(0, 0, s.width(), s.height()), active = true), bigFloat)
        assertEquals(1, covers(service))
        assertTrue(shadowOf(service).globalActionsPerformed.isEmpty())
    }

    @Test fun makersSettingsAppsAreNeverAllowed() {
        for (p in listOf("com.android.settings", "com.nothing.settings", "com.oplus.settings.feature", "com.google.android.packageinstaller", "com.android.vending"))
            assertTrue(p, app.focusproject.strict.LockPolicy.isNeverAllowable(p))
        for (p in listOf("org.wikipedia", "com.google.android.apps.docs", "com.ankiweb.android"))
            assertFalse(p, app.focusproject.strict.LockPolicy.isNeverAllowable(p))
        val l = StrictLock.of(ctx); l.allowed = setOf("com.nothing.settings", "org.wikipedia")
        assertEquals(setOf("org.wikipedia"), l.allowed)
    }

    @Test fun theServiceSurvivesOddWindowsWithoutCrashing() {
        LockControl.start(ctx, 30, apps = true, notifications = false, silence = false)
        val service = Robolectric.setupService(AppLockService::class.java)
        show(service, window("com.instagram.android", Rect(0, 0, 0, 0)))                // empty window
        show(service, window("com.instagram.android", Rect(-500, -500, 99999, 99999))) // larger than the screen
        show(service)                                                                     // no windows at all
        service.onAccessibilityEvent(null)
        pass(Duration.ofSeconds(5))
        assertTrue(StrictLock.of(ctx).appsLocked)
    }

    @Test fun aLockSurvivesARestartOfTheService() {
        LockControl.start(ctx, 30, apps = true, notifications = true, silence = false)
        val first = Robolectric.buildService(AppLockService::class.java).create().get()
        first.onDestroy()
        val again = Robolectric.setupService(AppLockService::class.java)
        val s = screen(again)
        show(again, window("com.instagram.android", Rect(0, 0, s.width(), s.height())))
        assertEquals(1, covers(again))
        assertTrue(StrictLock.of(ctx).appsLocked)
    }
}
