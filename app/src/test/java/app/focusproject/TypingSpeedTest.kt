package app.focusproject

import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.focusproject.ai.AssistantPrefs
import app.focusproject.data.*
import app.focusproject.life.LifeLogic
import app.focusproject.ui.*
import app.focusproject.ui.life.*
import app.focusproject.ui.theme.FocusTheme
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
 * What one typed letter costs the main thread, in every text field, with three years of a busy life in the database: a letter that
 * looks through all of them makes typing stick. Only runs with -PspeedTest; it prints, it does not judge. -PspeedPages=life,notes
 * looks at some pages only.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h840dp-mdpi")
class TypingSpeedTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<FocusApp>()
    private val out = StringBuilder()
    // Not in the Android library the tests are compiled against, but the simulator runs on a Java that has it.
    private val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
    private val read = Class.forName("java.lang.management.ThreadMXBean").getMethod("getCurrentThreadCpuTime")
    private fun cpu() = read.invoke(bean) as Long

    @Before fun only() = assumeTrue(System.getProperty("speedTest") != null)

    private fun settle(): Long { val from = cpu(); var quiet = 0; var last = from; val end = System.currentTimeMillis() + 20_000; while (quiet < 4 && System.currentTimeMillis() < end) { rule.waitForIdle(); Thread.sleep(60); val now = cpu(); if (now - last < 6_000_000) quiet++ else quiet = 0; last = now }; return cpu() - from }

    /** Types [text] letter by letter into every field on the screen, and notes what each letter cost. */
    private fun type(name: String, text: String) {
        settle(); val main = Thread.currentThread(); val n = rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size
        if (n == 0) { out.appendLine("%-34s no text field".format(name)); return }
        for (i in 0 until minOf(n, 6)) try {
            val field = rule.onAllNodes(hasSetTextAction())[i]; val c = field.fetchSemanticsNode().config
            val label = (c.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: c.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } ?: c.getOrNull(SemanticsProperties.EditableText)?.text).orEmpty().take(26).replace('\n', ' ')
            runCatching { field.performScrollTo() }; runCatching { field.performClick() }; settle()
            val seen = HashMap<String, Int>(); var samples = 0; var on = true
            val watch = Thread { while (on) { if (main.state == Thread.State.RUNNABLE) { samples++; main.stackTrace.firstOrNull { it.className.startsWith("app.focusproject") && "SpeedTest" !in it.className }?.let { f -> seen.merge(f.className.substringAfterLast('.') + "." + f.methodName, 1, Int::plus) } }; Thread.sleep(1) } }.apply { start() }
            val each = text.map { l -> val from = cpu(); rule.onAllNodes(hasSetTextAction())[i].performTextInput(l.toString()); rule.waitForIdle(); (cpu() - from) / 1e6 }
            val after = settle() / 1e6; on = false; watch.join(); val total = each.sum() + after
            out.appendLine("%-34s %-26s %5.0f ms a letter, worst %5.0f, then %5.0f   %s".format(name, label, each.sorted()[each.size / 2], each.max(), after, seen.entries.sortedByDescending { it.value }.take(4).joinToString("  ") { "${it.key} ${(it.value * total / samples.coerceAtLeast(1)).toInt()}" }))
            runCatching { rule.onAllNodes(hasSetTextAction())[i].performTextClearance() }
        } catch (e: Throwable) { out.appendLine("%-34s field %d: %s".format(name, i, e.message.orEmpty().lines().first().take(90))) }
    }
    private fun say(title: String) { java.io.File(System.getProperty("speedOut") ?: "build/typing-$title.txt").apply { parentFile?.mkdirs(); writeText(out.toString()) } }
    private fun fill() { runBlocking { BusyLife.fill(app) }; app.prefs.onboardingDone = true; app.prefs.linkPreviews = false; AssistantPrefs(app).keyPromptDismissedAt = 1L }

    @Test fun pages() {
        fill(); val today = LifeLogic.today(); val words = "Taxi home with @Person"
        val pages = System.getProperty("speedPages")?.split(',') ?: ("life life/entry/$today life/entry/${today - 3} life/note/ln1 life/note/new life/notes life/journal life/journal?tab=People life/journal?tab=Quotes life/journal?tab=Lists life/journal?tab=Saved life/money?add=1 life/money?tab=Transactions " +
            "life/calendar?add=1 life/calendar?tab=Tasks life/vault life/ask?q= life/tracker/tr0 notes note/n0 note/new cards card/d/new card/d/c0 assistant task/t0 logpast/t0 projects app_blocks").split(' ')
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            lateinit var a: MainActivity; sc.onActivity { a = it }; settle()
            for (p in pages) { a.routeRequest.value = MainActivity.RouteRequest(p); type(p, if (p == "life") "spent 250 taxi home" else words); say("pages") }
        }
        say("pages")
    }

    @Test fun forms() {
        fill(); val vm = AppViewModel(app); val d = LifeLogic.today(); var page by mutableStateOf<Pair<Int, @Composable () -> Unit>?>(null)
        ActivityScenario.launch(ComponentActivity::class.java).use { sc ->
            sc.onActivity { act -> act.setContent { FocusTheme { val host = remember { OverlayHost() }; val snack = remember { SnackbarHostState() }
                CompositionLocalProvider(LocalMotion provides 0f, LocalOverlay provides host) { Surface(Modifier.fillMaxSize()) { Box { page?.let { (n, content) -> key(n) { content() } }; OverlayPages(host, snack) } } } } } }
            rule.waitUntil(60_000) { rule.waitForIdle(); app.life.items.value.size > 10_000 && app.life.tx.value.size > 5_000 }
            fun look(name: String, text: String = "Taxi home with @Person", content: @Composable () -> Unit) { page = (page?.first ?: 0) + 1 to content; type(name, text) }
            @Composable fun items() = rememberMoney(vm).items
            look("payment") { val m = rememberMoney(vm); TxDialog(vm, null, m.wallets, m.cats) {} }
            look("category") { MoneyItemDialog(vm, LifeItem(kind = LifeKind.CATEGORY, tag = Tx.EXPENSE), rememberMoney(vm), true, {}) {} }
            look("bill") { MoneyItemDialog(vm, LifeItem(kind = LifeKind.BILL, tag = "MONTHLY", day = d + 3), rememberMoney(vm), true, {}) {} }
            look("debt") { MoneyItemDialog(vm, LifeItem(kind = LifeKind.DEBT, tag = "OWE"), rememberMoney(vm), true, {}) {} }
            look("plan", "Gym with @Person every Mon 7am") { PlanDialog(vm, LifeItem(kind = LifeKind.EVENT, day = d, amount = 60.0), items()) {} }
            look("person") { PersonEditor(vm, LifeItem(kind = LifeKind.PERSON), items()) {} }
            look("book") { BookEditor(vm, LifeItem(kind = LifeKind.BOOK, tag = "TO_READ"), items()) {} }
            look("quote") { QuoteEditor(vm, LifeItem(kind = LifeKind.QUOTE), items()) {} }
            look("saved") { SavedEditor(vm, app.life.items.value.first { it.kind == LifeKind.FIND }, items()) {} }
            look("tracker") { TrackerEditor(vm, LifeItem(kind = LifeKind.TRACKER, title = "Water", tag = "COUNT"), items()) {} }
            look("goal") { TrackerEditor(vm, LifeItem(kind = LifeKind.GOAL), items()) {} }
        }
        say("forms")
    }
}
