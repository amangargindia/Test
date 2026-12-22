package app.focusproject

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.onLast
import app.focusproject.ai.AssistantPrefs
import app.focusproject.bubble.Balls
import app.focusproject.ui.life.LifeArea
import app.focusproject.ui.life.minis
import app.focusproject.ui.theme.FocusTheme
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.OffDays
import app.focusproject.data.Tx
import app.focusproject.life.LifeFacts
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifeReport
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Opens every Life screen in the real app at the size of a phone, and checks nothing crashes and the data shows. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h840dp-mdpi")
class LifeFlowTest : LifeFlowBase() {
    @Test fun everyLifeScreenOpens() { start(); pages() }
}

/** The same walk in the dark. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h840dp-night-mdpi")
class LifeFlowDarkTest : LifeFlowBase() {
    @Test fun everyLifeScreenOpensInTheDark() { start(); pages() }
}

/** What the round ball opens: every part of Life, and its pages, can be tapped. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h840dp-mdpi")
class LifeFlowBallTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    @Test fun ballsLeadToPages() {
        val went = mutableListOf<String>(); var closed = false
        rule.setContent { FocusTheme { Balls({ went += it }) { closed = true } } }; rule.waitForIdle()
        System.getProperty("life.shots").orEmpty().ifBlank { null }?.let { d -> java.io.File(d).mkdirs(); rule.runOnUiThread { val v = rule.activity.window.decorView; val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); java.io.File(d, "z-balls.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } } }
        LifeArea.entries.forEach { a -> rule.onNodeWithText(a.label).assertExists(); a.minis.forEach { m -> rule.onAllNodesWithText(m.label).onFirst().assertExists() } }
        rule.onNodeWithContentDescription(LifeArea.MONEY.label).performClick(); rule.onNodeWithContentDescription("Renewals").performScrollTo().performClick(); rule.onNodeWithContentDescription("Close").performClick()
        assertEquals(listOf(LifeArea.MONEY.route, "life/money?tab=Subscriptions"), went); assertTrue(closed)
    }
}

/**
 * Adds, tags and deletes through the forms. On the small default screen: at phone sizes the simulator never settles
 * on any Material dialog that holds a text field, not even an empty one outside this app.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class LifeFlowStepsTest : LifeFlowBase() {
    @Test fun formsMentionsAndDeleting() { start(); steps() }
}

@OptIn(ExperimentalTestApi::class)
abstract class LifeFlowBase {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    /** The app instance the screen itself uses. */
    private val app get() = rule.activity.application as FocusApp

    /** The data lives on disk for the whole run: put it back to a fresh install so AppFlowTest can onboard. */
    @org.junit.After fun resetInstall() {
        val a = rule.activity.application as FocusApp
        a.prefs.onboardingDone = false
        kotlin.concurrent.thread { runCatching { a.db.clearAllTables() } }.join()
    }

    private fun waitText(text: String, timeout: Long = 25_000) {
        runCatching { rule.waitUntil(timeout) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() } }
            .onFailure { shot("FAILED"); throw AssertionError("\"$text\" is not on the screen") }
    }
    /** Lazy lists only compose what is on screen, so scroll the first scrollable list until the text exists. */
    private fun reveal(text: String) {
        if (rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()) return
        rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().forEachIndexed { i, _ ->
            runCatching { rule.onAllNodes(hasScrollAction())[i].performScrollToNode(hasText(text, substring = true)) }
            if (rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()) return
        }
    }
    private fun click(text: String) { reveal(text); waitText(text); rule.onAllNodesWithText(text, substring = false).onFirst().also { runCatching { it.performScrollTo() } }.performClick(); rule.waitForIdle() }
    private fun type(label: String, value: String) { waitText(label); rule.onAllNodes(hasSetTextAction() and hasText(label, substring = true)).onFirst().performTextReplacement(value); rule.waitForIdle() }
    private fun gone(text: String) = rule.waitUntil(40_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty() }
    private fun back() { rule.onAllNodesWithContentDescription("Back").onFirst().performClick(); rule.waitForIdle() }

    protected fun start() {
        AssistantPrefs(this.app).keyPromptDismissedAt = 1L   // the "Connect an AI" offer has its own test
        // Another test in the same run may already have finished onboarding; then go straight to the tabs.
        val onboarding = runCatching { rule.waitUntil(8_000) { rule.onAllNodesWithText("Skip for now", substring = true).fetchSemanticsNodes().isNotEmpty() } }.isSuccess
        if (onboarding) {
            click("Skip for now (not recommended)")
            type("Project name", "Board exams"); click("Create project")
            rule.waitUntil(40_000) { runBlocking { app.repo.dao.activeProject() != null } }
            shot("onboarding"); click("Finish"); waitText("Board exams")
        }

        seed()
        rule.runOnUiThread { rule.activity.routeRequest.value = MainActivity.RouteRequest("home") }; rule.waitForIdle()
        // Stats is open underneath; Life opens over it.
        click("Stats"); waitText("Statistics"); shot("stats")
        click("Life"); waitText("Open today's page"); shot("home")
    }

    protected fun pages() {
        reveal("Total balance"); shot("home-2"); reveal("Coming up"); shot("home-3")

        // Every page, straight by its address as the ball and the widgets open them.
        val asha = app.life.items.value.first { it.kind == LifeKind.PERSON }.id
        val time = app.life.items.value.first { it.kind == LifeKind.TRACKER && it.tag == "TIME" }.id; val war = app.life.items.value.first { it.kind == LifeKind.BADHABIT }.id
        val pages = listOf(
            "life/entry/today" to "Job", "life/day/today" to "Dinner out", "life/person/$asha" to "Asha Rao", "life/tracker/$time" to "Reading", "life/war/$war" to "Sugar",
            "life/journal?tab=Entries" to "Entries", "life/journal?tab=People" to "Asha Rao", "life/journal?tab=Photos" to "Photos", "life/journal?tab=Books" to "Dune", "life/journal?tab=Quotes" to "Stay hungry", "life/journal?tab=Lists" to "Lists", "life/journal?tab=Collections" to "Collections",
            "life/money?tab=Transactions" to "Dinner out", "life/money?tab=Reports" to "Food", "life/money?tab=Budgets" to "Budget", "life/money?tab=Subscriptions" to "Music", "life/money?tab=Bills" to "Rent", "life/money?tab=Debts" to "Asha Rao", "life/money?tab=Wallets" to "Cash", "life/money?tab=Categories" to "Food",
            "life/habits?tab=Trackers" to "Reading", "life/habits?tab=War%20mode" to "Sugar", "life/habits?tab=Goals" to "Run 10 km",
            "life/calendar?tab=Day" to "Dentist", "life/calendar?tab=Week" to "Week", "life/calendar?tab=Month" to "Month", "life/calendar?tab=Tasks" to "Call the bank",
            "life/ask" to "Search or ask", "life/settings" to "Round ball", "life/vault" to "Choose a passphrase", "life/report?kind=WEEK" to "Report",
        )
        val missing = mutableListOf<String>()
        pages.forEach { (route, text) ->
            go(route); reveal(text)
            runCatching { waitText(text, 8_000) }.onFailure { missing += "$route: $text" }
            shot(route.substringAfter("life/").substringBefore(asha).substringBefore(time).substringBefore(war).replace(Regex("[^A-Za-z]+"), "-"))
        }

        assertTrue("Not shown: $missing", missing.isEmpty())

        // The report as the WebView gets it, to look at in a browser.
        System.getProperty("life.shots").orEmpty().ifBlank { null }?.let { dir -> runBlocking {
            for ((k, _) in LifeReport.KINDS) {
                val (a, b) = LifeReport.range(k, LifeLogic.today()); val (x, y) = LifeReport.range(k, LifeReport.step(k, LifeLogic.today(), -1)); val i = app.life.items.value; val t = app.life.tx.value
                if (this@LifeFlowBase is LifeFlowTest) java.io.File(dir, "report-$k.html").writeText(LifeReport.html(k, LifeReport.label(k, LifeLogic.today()), LifeFacts.load(app, a, b, i, t), LifeFacts.load(app, x, y, i, t), i, t, "A steady stretch. **Sleep** was the weak spot.", dark = k == "MONTH"))
            }
        } }
    }

    protected fun steps() {
        // A transaction through the form, marked as avoidable and paid with a person.
        go("life/money?add=1"); waitText("New transaction")
        type("Amount", "75"); type("Note", "Taxi with @Asha Rao"); rule.onAllNodesWithText("Avoidable").onLast().performScrollTo().performClick(); rule.waitForIdle(); shot("form-transaction"); click("Save"); gone("New transaction")
        rule.waitUntil(20_000) { app.life.tx.value.any { it.amount == 75.0 && it.avoidable && !it.waste } }

        // Typing @ in the journal offers people; what is written is saved by itself.
        go("life/entry/" + (LifeLogic.today() - 1)); waitText("What happened")
        type("What happened", "Lunch with @Ash"); waitText("Asha Rao"); shot("mention"); click("Asha Rao")
        rule.waitUntil(20_000) { app.life.items.value.any { it.kind == LifeKind.JOURNAL && it.day == LifeLogic.today() - 1 && "@Asha Rao" in it.body } }

        // Deleting asks first, and the thing goes to the recycle bin.
        go("life/journal?tab=Quotes"); waitText("Stay hungry"); click("Steve"); click("Delete"); waitText("recycle bin")
        assertTrue(app.life.items.value.any { it.kind == LifeKind.QUOTE }); rule.onAllNodesWithText("Delete").onLast().performClick()
        rule.waitUntil(20_000) { app.life.items.value.none { it.kind == LifeKind.QUOTE } }
        assertTrue(runBlocking { app.repo.trash() }.any { it.title.contains("Stay hungry") || it.where == "Quote" })

        // Closing Life brings back Stats, as it was.
        rule.onAllNodesWithContentDescription("Close Life").fetchSemanticsNodes().isNotEmpty().let { if (it) rule.onAllNodesWithContentDescription("Close Life").onFirst().performClick() else rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() } }
        waitText("Statistics"); shot("stats-again")
    }

    private var step = 0
    private fun shot(name: String) {
        val dir = System.getProperty("life.shots").orEmpty().ifBlank { return }
        runCatching {
            rule.runOnUiThread {
                val v = rule.activity.window.decorView
                val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b))
                java.io.File(dir).mkdirs(); java.io.File(dir, (if (this is LifeFlowStepsTest) "s" else if (this is LifeFlowDarkTest) "y" else "") + "%02d-%s.png".format(step++, name)).outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            }
        }.onFailure { println("shot $name: $it") }
    }

    private fun go(route: String) { rule.runOnUiThread { rule.activity.routeRequest.value = MainActivity.RouteRequest(route) }; rule.waitForIdle(); Thread.sleep(150); rule.waitForIdle() }

    /** A few weeks of a made-up life. */
    private fun seed() = runBlocking {
        val life = app.life; val d = LifeLogic.today(); fun at(day: Long, h: Int, m: Int = 0) = LifeLogic.startOf(day) + (h * 60 + m) * 60_000L
        life.seedMoney()
        life.put(LifeItem(kind = LifeKind.PERSON, title = "Asha Rao", tag = "Friend", extra = LifeLogic.date(d).let { "%02d-%02d-1995".format(it.dayOfMonth, it.monthValue) }, amount = 14.0))
        life.addToJournal(d, "Woke up early and went for a walk with @Asha Rao #morning.\n\n# Job\nFinished the report and sent it.\n\n# Home\nCooked dosa.", mood = 4)
        for (i in 1L..20L) if (i % 3 != 0L && i != 1L) life.put(LifeItem(kind = LifeKind.JOURNAL, day = d - i, body = "Day $i. Worked, read a little and slept late. #work", amount = (1 + i % 5).toDouble()))
        for (i in 0L..25L) life.logMoney(Tx.EXPENSE, 120.0 + (i * 37) % 400, listOf("Food", "Transport", "Shopping", "Health", "Bills")[(i % 5).toInt()], null, listOf("Dinner out", "Metro", "Shirt", "Medicine", "Recharge")[(i % 5).toInt()], d - i, person = if (i == 0L) "Asha Rao" else "", waste = i % 7 == 2L, avoidable = i % 5 == 0L)
        life.logMoney(Tx.INCOME, 60000.0, "Salary", null, "Salary", d - 12)
        life.put(LifeItem(kind = LifeKind.SUBSCRIPTION, title = "Music", amount = 119.0, day = d + 3, tag = "MONTHLY")); life.put(LifeItem(kind = LifeKind.BILL, title = "Rent", amount = 9000.0, day = d + 5, tag = "MONTHLY"))
        life.put(LifeItem(kind = LifeKind.DEBT, title = "Asha Rao", amount = 500.0, tag = "OWED")); life.put(LifeItem(kind = LifeKind.BOOK, title = "Dune", body = "Good")); life.put(LifeItem(kind = LifeKind.QUOTE, title = "Steve", body = "Stay hungry, stay foolish"))
        val reading = life.put(LifeItem(kind = LifeKind.TRACKER, title = "Reading", tag = "TIME"))
        for (i in 0L..12L) life.put(LifeItem(kind = LifeKind.TRACK, ref = reading.id, title = "Reading", day = d - i, at = at(d - i, 7), amount = 20.0 + (i * 13) % 50))
        val war = life.put(LifeItem(kind = LifeKind.BADHABIT, title = "Sugar", tag = "ACTIVE", day = d - 9, amount = 12.0))
        life.put(LifeItem(kind = LifeKind.WARLOG, ref = war.id, title = "Sugar", tag = "URGE", amount = 4.0, body = "After dinner", day = d, at = at(d, 21))); life.put(LifeItem(kind = LifeKind.SLIP, ref = war.id, title = "Sugar", day = d - 9, tag = "Party"))
        life.put(LifeItem(kind = LifeKind.GOAL, title = "Run 10 km", amount = 10.0)); life.put(LifeItem(kind = LifeKind.EVENT, title = "Dentist with @Asha Rao", day = d, at = at(d, 11), amount = 45.0, tag = "2"))
        life.put(LifeItem(kind = LifeKind.TASK, title = "Call the bank", day = d, tag = "NONE")); life.put(LifeItem(kind = LifeKind.TASK, title = "Buy a gift", tag = "NONE")); life.put(LifeItem(kind = LifeKind.LISTITEM, title = "Milk", tag = "Shopping"))
        OffDays.set(app.prefs, LocalDate.now().minusDays(2), "Festival")
        // Study: three sessions in a row this morning, with a break.
        val p = app.repo.dao.activeProject()!!; val phase = app.repo.dao.allPhases().first { it.projectId == p.id }
        val h = app.repo.createHabit(phase.id, "Physics", 0xFF257DE0, "book"); val t = app.repo.createTask(h.id, "Optics", "", null)
        fun span(a: Long, b: Long) = a to b
        for (i in 0L..6L) for ((a, b) in listOf(span(at(d - i, 1), at(d - i, 2, 10)), span(at(d - i, 5), at(d - i, 5, 50)), span(at(d - i, 5, 50), at(d - i, 6, 30)))) if (b < System.currentTimeMillis()) runCatching { app.repo.skipReview(app.repo.logPastSession(t.id, a, b, "Lenses").id) }.onFailure { println("past: $it") }
        rule.waitUntil(20_000) { app.life.items.value.any { it.title == "Milk" } }
    }
}
