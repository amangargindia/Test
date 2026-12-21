package app.focusproject

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.focusproject.strict.LockPolicy
import app.focusproject.strict.StrictLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class StrictLockTest {
    private class FakeClock(var up: Long = 1_000_000, var bootN: Int = 1, var wallMs: Long = 1_700_000_000_000) : StrictLock.Clock {
        override fun elapsed() = up
        override fun boot() = bootN
        override fun wall() = wallMs
    }

    private fun lock(clock: FakeClock, name: String = "t") = StrictLock(
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences(name, Context.MODE_PRIVATE).also { it.edit().clear().commit() }, clock)

    @Test fun countsDownOnUptimeAndIgnoresTheWallClock() {
        val c = FakeClock(); val l = lock(c)
        l.start(30 * 60_000L, apps = true, notifications = true, silence = false)
        assertTrue(l.appsLocked && l.notificationsBlocked)
        c.wallMs += 24 * 3_600_000L     // changing the date does nothing
        assertEquals(30 * 60_000L, l.remainingMs())
        c.up += 10 * 60_000L
        assertEquals(20 * 60_000L, l.remainingMs())
        c.up += 21 * 60_000L
        assertFalse(l.active); assertFalse(l.appsLocked)
    }

    @Test fun survivesARestartWithTheTimeLeft() {
        val c = FakeClock(); val l = lock(c)
        l.start(30 * 60_000L, apps = true, notifications = false, silence = false)
        c.up += 5 * 60_000L; l.checkpoint()
        c.up += 60_000L                  // a minute after the last checkpoint, the phone restarts
        c.bootN++; c.up = 20_000
        assertEquals(25 * 60_000L, l.remainingMs())
        c.up += 60_000L
        assertEquals(24 * 60_000L, l.remainingMs())
        assertTrue(l.appsLocked)
    }

    @Test fun cannotBeWeakenedOnlyExtended() {
        val c = FakeClock(); val l = lock(c)
        l.start(30 * 60_000L, apps = true, notifications = true, silence = true)
        l.start(5 * 60_000L, apps = false, notifications = false, silence = false)   // ignored: nothing to lock
        l.start(5 * 60_000L, apps = false, notifications = true, silence = false)
        assertEquals(30 * 60_000L, l.remainingMs())
        assertTrue(l.appsLocked && l.silence)
        l.extend(15 * 60_000L)
        assertEquals(45 * 60_000L, l.remainingMs())
    }

    @Test fun allowedAppsOnlyShrinkDuringALockAndNeverIncludeSettings() {
        val c = FakeClock(); val l = lock(c)
        l.allowed = setOf("org.wikipedia", "com.android.settings", "com.android.vending")
        assertEquals(setOf("org.wikipedia"), l.allowed)
        l.start(10 * 60_000L, apps = true, notifications = false, silence = false)
        l.allowed = setOf("org.wikipedia", "com.instagram.android")
        assertEquals(setOf("org.wikipedia"), l.allowed)
        l.allowed = emptySet()
        assertEquals(emptySet<String>(), l.allowed)
        c.up += 11 * 60_000L
        l.allowed = setOf("com.instagram.android")
        assertEquals(setOf("com.instagram.android"), l.allowed)
    }

    @Test fun policyLetsThroughOnlyWhatIsAllowed() {
        val own = "app.focusproject.daksh"
        fun ok(p: String) = LockPolicy.allowed(p, own, setOf("net.oneplus.launcher"), setOf("com.google.android.inputmethod.latin"), setOf("org.wikipedia", "com.android.settings"))
        assertTrue(ok(own)); assertTrue(ok("net.oneplus.launcher")); assertTrue(ok("com.android.systemui"))
        assertTrue(ok("com.google.android.inputmethod.latin")); assertTrue(ok("org.wikipedia")); assertTrue(ok("com.google.android.dialer"))
        assertFalse(ok("com.android.settings")); assertFalse(ok("com.instagram.android")); assertFalse(ok("com.oplus.safecenter"))
        assertTrue(LockPolicy.keepNotification("x", own, android.app.Notification.CATEGORY_CALL, emptySet()))
        assertFalse(LockPolicy.keepNotification("com.whatsapp", own, android.app.Notification.CATEGORY_MESSAGE, emptySet()))
    }

    @Test fun fullScreenAppsGoHomeAndFloatingOnesAreCovered() {
        val allowed = { p: String -> p == "app.focusproject.daksh" }
        val full = LockPolicy.plan(listOf(LockPolicy.Win("com.instagram.android", 0, 0, 1080, 2400)), 1080, 2400, allowed)
        assertTrue(full.goHome); assertEquals(1, full.cover.size)
        val split = listOf(LockPolicy.Win("app.focusproject.daksh", 0, 0, 1080, 1200), LockPolicy.Win("com.google.android.youtube", 0, 1200, 1080, 2400))
        val s = LockPolicy.plan(split, 1080, 2400, allowed)
        assertFalse(s.goHome); assertEquals(listOf(split[1]), s.cover)
        val pip = LockPolicy.plan(listOf(LockPolicy.Win("com.google.android.youtube", 600, 1800, 1040, 2050)), 1080, 2400, allowed)
        assertFalse(pip.goHome); assertTrue(pip.blocked)
        assertFalse(LockPolicy.plan(listOf(LockPolicy.Win("app.focusproject.daksh", 0, 0, 1080, 2400)), 1080, 2400, allowed).blocked)
    }

    @Test fun heldNotificationsAreCountedPerApp() {
        val l = lock(FakeClock())
        l.recordHeld("WhatsApp"); l.recordHeld("WhatsApp"); l.recordHeld("Instagram")
        assertEquals(mapOf("WhatsApp" to 2, "Instagram" to 1), l.held())
        l.clearHeld(); assertTrue(l.held().isEmpty())
    }
}
