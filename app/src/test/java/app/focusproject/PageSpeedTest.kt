package app.focusproject

import android.app.Application
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.focusproject.ai.AssistantPrefs
import app.focusproject.life.LifeLogic
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * What opening each page costs the main thread, with three years of a busy life in the database, and which of the app's
 * own functions take the time: whatever runs there is a moment in which the phone does not answer. Only runs with
 * -PspeedTest; it prints, it does not judge. -PspeedPages=life/journal,life/money looks at some pages only.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h840dp-mdpi")
class PageSpeedTest {
    @get:Rule val rule = createEmptyComposeRule()
    @Before fun only() = assumeTrue(System.getProperty("speedTest") != null)

    @Test fun measure() {
        val app = ApplicationProvider.getApplicationContext<Application>() as FocusApp; val today = LifeLogic.today()
        runBlocking { BusyLife.fill(app) }; app.prefs.onboardingDone = true; AssistantPrefs(app).keyPromptDismissedAt = 1L
        val pages = System.getProperty("speedPages")?.split(',') ?: ("home plan stats notes note/n0 cards calendar timeline habit/b0 task/t0 projects settings trash life life/journal life/journal?tab=Photos life/journal?tab=People life/journal?tab=Books " +
            "life/journal?tab=Quotes life/journal?tab=Lists life/journal?tab=Saved life/entry/$today life/day/${today - 3} life/person/pp1 life/notes life/notes?tab=All life/notes?tab=Notebooks life/notebook/nb1 life/note/ln1 life/money life/money?tab=Transactions life/money?tab=Planning life/money?tab=Reports life/money?tab=Budgets life/money?tab=Wallets " +
            "life/money?tab=Categories life/habits life/habits?tab=Goals life/tracker/tr0 life/calendar?tab=Day life/calendar?tab=Week life/calendar?tab=Month life/calendar?tab=Tasks life/vault life/ask?q=walk life/settings").split(' ')
        val main = Thread.currentThread(); val out = StringBuilder()
        // Not in the Android library the tests are compiled against, but the simulator runs on a Java that has it.
        val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null); val read = Class.forName("java.lang.management.ThreadMXBean").getMethod("getCurrentThreadCpuTime")
        fun cpu(): Long = read.invoke(bean) as Long
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            lateinit var a: MainActivity; sc.onActivity { a = it }
            fun settle() { var quiet = 0; var last = cpu(); while (quiet < 4) { rule.waitForIdle(); Thread.sleep(60); val now = cpu(); if (now - last < 6_000_000) quiet++ else quiet = 0; last = now } }
            settle()
            for (round in 0..2) for (p in pages) {
                val seen = HashMap<String, Int>(); var n = 0; var on = true; val from = cpu()
                // Looks at the main thread every other millisecond, and notes the innermost function of the app it is in.
                val watch = Thread { while (on) { if (main.state == Thread.State.RUNNABLE) { n++; main.stackTrace.firstOrNull { it.className.startsWith("app.focusproject") && "SpeedTest" !in it.className }?.let { f -> seen.merge(f.className.substringAfterLast('.').substringBefore("\$") + "." + (f.className.substringAfter('$', "").substringBefore('$').ifBlank { f.methodName }) + ":" + f.lineNumber, 1, Int::plus) } }; Thread.sleep(2) } }.apply { isDaemon = true; if (round == 2) start() }
                a.routeRequest.value = MainActivity.RouteRequest(p); settle(); val ms = (cpu() - from) / 1e6; on = false; if (round == 2) watch.join()
                if (round == 2) out.appendLine("%-30s %6.0f ms   %s".format(p, ms, seen.entries.sortedByDescending { it.value }.take(5).joinToString("  ") { "${it.key} ${(it.value * ms / n.coerceAtLeast(1)).toInt()}" }))
            }
        }
        println("PAGES\n$out"); java.io.File(System.getProperty("speedOut") ?: "build/pages.txt").apply { parentFile?.mkdirs(); writeText(out.toString()) }
    }
}
