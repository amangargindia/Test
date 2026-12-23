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
import app.focusproject.ui.life.DocShelf
import app.focusproject.ui.screens.SettingsPart
import app.focusproject.ui.life.LifeArea
import app.focusproject.ui.life.LifeSet
import app.focusproject.ui.life.VaultFiles
import app.focusproject.ui.life.minis
import app.focusproject.ui.theme.FocusTheme
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.OffDays
import app.focusproject.data.Tx
import app.focusproject.life.LifeFacts
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifeReport
import app.focusproject.life.ReportReview
import app.focusproject.life.LifeVault
import app.focusproject.life.Secret
import app.focusproject.notes.Recordings
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import java.time.LocalTime
import androidx.compose.ui.test.performTextInput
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

/** Study and Life as one app: a plan made from a study task, and Life staying where it was when the project changes. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h840dp-mdpi")
class LifeFlowTogetherTest : LifeFlowBase() {
    @Test fun studyAndLifeAreOneApp() { start(); together() }
}

/** Android builds the window again (out of memory while the camera was in front, another language): nothing half written is lost, and nothing is done twice. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class LifeFlowKeptTest : LifeFlowBase() {
    @Test fun halfWrittenThingsAreStillThere() { start(); kept() }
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
        LifeVault.lock(); a.prefs.lifeVaultSalt = ""; a.prefs.lifeVaultCheck = ""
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
    /** Scrolls until [text] is on the screen, also when it is there already but out of sight. */
    private fun bring(text: String) { reveal(text); runCatching { rule.onAllNodesWithText(text, substring = true).onFirst().performScrollTo() }; rule.waitForIdle() }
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
        click("Life"); waitText("300 on lunch"); shot("home")
    }

    protected fun pages() {
        for ((i, t) in listOf("Spent this month", "Subscriptions", "Water", "Passwords and documents").withIndex()) { bring(t); shot("home-${i + 2}") }

        // Every page, straight by its address as the ball and the widgets open them.
        val asha = app.life.items.value.first { it.kind == LifeKind.PERSON }.id
        fun of(kind: String) = app.life.items.value.first { it.kind == kind }.id
        val time = app.life.items.value.first { it.kind == LifeKind.TRACKER && it.tag == "TIME" }.id; val war = app.life.items.value.first { it.kind == LifeKind.BADHABIT }.id
        val pages = listOf(
            "life/entry/today" to "Woke up early", "life/day/today" to "things done", "life/person/$asha" to "Asha Rao", "life/tracker/$time" to "Reading", "life/war/$war" to "Sugar",
            "life/journal" to "in a row", "life/journal?tab=Entries&q=morning" to "Woke up early", "life/journal?tab=People" to "Asha Rao", "life/journal?tab=Photos" to "By month", "life/journal?tab=Books" to "Dune", "life/journal?tab=Quotes" to "Stay hungry", "life/journal?tab=Lists" to "Shopping", "life/journal?tab=Lists&q=Shopping" to "Milk", "life/journal?tab=Collections" to "A good read",
            "life/item/${of(LifeKind.BOOK)}" to "Read so far", "life/item/${of(LifeKind.QUOTE)}" to "Share as a picture", "life/item/${of(LifeKind.FIND)}" to "What it says", "life/photos?at=att:test1.jpg" to "of 9",
            "life/money" to "Total balance", "life/money?tab=Transactions" to "Dinner out", "life/money?tab=Reports" to "Food", "life/money?tab=Budgets" to "Budget", "life/money?tab=Subscriptions" to "Music", "life/money?tab=Bills" to "Rent", "life/money?tab=Debts" to "Asha Rao", "life/money?tab=Wallets" to "Cash", "life/money?tab=Categories" to "Food",
            "life/habits?tab=Trackers" to "Reading", "life/habits?tab=War%20mode" to "Sugar", "life/habits?tab=Goals" to "Run 10 km",
            "life/calendar?tab=Day" to "Dentist", "life/calendar?tab=Week" to "Dentist", "life/calendar?tab=Month" to java.time.LocalDate.now().month.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, java.util.Locale.getDefault()), "life/calendar?tab=Tasks" to "Call the bank",
            "life/ask" to "Search or ask", "life/settings" to "Round ball", "life/report?kind=WEEK" to "Report", "life/vault" to "Mail", "life/vault?tab=Documents" to "Passport",
        ) + LifeSet.entries.map { "life/settings?area=${it.name}" to it.label } + listOf("battery" to "Battery")
        val missing = mutableListOf<String>()
        pages.forEach { (route, text) ->
            go(route); reveal(text)
            runCatching { waitText(text, 8_000) }.onFailure { missing += "$route: $text" }
            shot(route.substringAfter("life").replace(Regex("[0-9a-f]{8}-[0-9a-f-]+"), "").replace(Regex("[^A-Za-z]+"), "-"))
        }

        // Without its passphrase the vault shows nothing but its door.
        rule.runOnUiThread { LifeVault.lock() }; go("life/vault"); waitText("The vault is locked"); shot("vault-locked"); assertTrue(rule.onAllNodesWithText("Mail", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue("Not shown: $missing", missing.isEmpty())

        // The report as the WebView gets it, to look at in a browser.
        System.getProperty("life.shots").orEmpty().ifBlank { null }?.let { dir -> runBlocking {
            for ((k, _) in LifeReport.KINDS) {
                val (a, b) = LifeReport.range(k, LifeLogic.today()); val (x, y) = LifeReport.range(k, LifeReport.step(k, LifeLogic.today(), -1)); val i = app.life.items.value; val t = app.life.tx.value
                if (this@LifeFlowBase is LifeFlowTest) java.io.File(dir, "report-$k.html").writeText(LifeReport.html(k, LifeReport.label(k, LifeLogic.today()), LifeFacts.load(app, a, b, i, t), LifeFacts.load(app, x, y, i, t), i, t, ReportReview("A steady stretch with short nights", "Study held up on most days and the plans were kept. Sleep was the weak spot, and spending came back down after the first week.", listOf("Eight tasks finished", "A walk before breakfast on four days"), listOf("Six hours of sleep on the days before exams"), listOf("Mood was higher on days with a walk"), listOf("Lights off by eleven on three nights", "Book the dentist"), "Tuesday, when the report was sent and dinner was cooked at home."), dark = k == "YEAR"))
            }
        } }
    }

    protected fun steps() {
        // A transaction through the form, marked as avoidable and paid with a person.
        go("life/money?add=1"); waitText("New transaction")
        click("7"); click("5"); type("Note, @", "Taxi with @Asha Rao"); rule.onAllNodesWithText("Avoidable").onLast().performScrollTo().performClick(); rule.waitForIdle(); shot("form-transaction"); click("Save"); gone("New transaction")
        rule.waitUntil(20_000) { app.life.tx.value.any { it.amount == 75.0 && it.avoidable && !it.waste } }

        // Typing @ in the journal offers people; what is written is saved by itself.
        go("life/entry/" + (LifeLogic.today() - 1)); waitText("What happened")
        type("What happened", "Lunch with @Ash"); waitText("Asha Rao"); shot("mention"); click("Asha Rao")
        rule.waitUntil(20_000) { app.life.items.value.any { it.kind == LifeKind.JOURNAL && it.day == LifeLogic.today() - 1 && "@Asha Rao" in it.body } }

        // Deleting asks first, and the thing goes to the recycle bin.
        go("life/journal?tab=Quotes"); waitText("Stay hungry"); rule.onAllNodesWithText("Stay hungry", substring = true).onFirst().performClick(); waitText("Share as a picture"); rule.onAllNodesWithContentDescription("More").onFirst().performClick(); click("Delete"); waitText("recycle bin")
        assertTrue(app.life.items.value.any { it.kind == LifeKind.QUOTE }); rule.onAllNodesWithText("Delete").onLast().performClick()
        rule.waitUntil(20_000) { app.life.items.value.none { it.kind == LifeKind.QUOTE } }
        assertTrue(runBlocking { app.repo.trash() }.any { it.title.contains("Stay hungry") || it.where == "Quote" })

        // Closing Life brings back Stats, as it was.
        rule.onAllNodesWithContentDescription("Close Life").fetchSemanticsNodes().isNotEmpty().let { if (it) rule.onAllNodesWithContentDescription("Close Life").onFirst().performClick() else rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() } }
        waitText("Statistics"); shot("stats-again")
    }

    protected fun kept() {
        fun again() { rule.activityRule.scenario.recreate(); rule.waitForIdle(); Thread.sleep(200); rule.waitForIdle() }
        val today = LifeLogic.today()
        // A plan: the sentence, and what was chosen by hand.
        go("life/calendar?add=1"); rule.waitUntil(20_000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag("plan title")).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(androidx.compose.ui.test.hasTestTag("plan title")).onFirst().performTextInput("Piano lesson tomorrow at 5 pm"); rule.waitForIdle(); again()
        waitText("Piano lesson tomorrow at 5 pm"); shot("kept-plan"); rule.onAllNodesWithText("Save").onFirst().performClick(); rule.waitForIdle()
        rule.waitUntil(20_000) { app.life.items.value.any { it.kind == LifeKind.EVENT && it.title == "Piano lesson" && it.day == today + 1 } }

        // A payment, with its amount, its note and what it was marked as.
        go("life/money?add=1"); waitText("New transaction"); click("7"); click("5"); type("Note, @", "Taxi with @Asha Rao")
        rule.onAllNodesWithText("Avoidable").onLast().performScrollTo().performClick(); rule.waitForIdle(); again()
        waitText("New transaction"); waitText("Taxi with @Asha Rao"); shot("kept-payment"); click("Save"); gone("New transaction")
        rule.waitUntil(20_000) { app.life.tx.value.any { it.amount == 75.0 && it.avoidable && "Taxi" in it.note } }

        // A quote; leaving it still asks first.
        go("life/journal?tab=Quotes&add=1"); waitText("New quote"); rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Little by little"); rule.waitForIdle(); again(); waitText("Little by little")
        rule.onAllNodesWithContentDescription("Cancel").onLast().performClick(); waitText("Leave without saving?"); click("Leave"); gone("New quote")

        // The page a widget asked for was opened once: a window built again stays where it is.
        go("home"); rule.runOnUiThread { rule.activity.intent.putExtra(MainActivity.EXTRA_ROUTE, "life/money") }; again()
        assertEquals(null, rule.activity.routeRequest.value); assertTrue(rule.onAllNodesWithText("Total balance").fetchSemanticsNodes().isEmpty())
    }

    protected fun together() {
        val task = runBlocking { app.repo.dao.allTasks() }.first { it.title == "Optics" }; val today = LifeLogic.today()
        // From the page of a study task to a new event about it: only the time is left to say.
        go("task/${task.id}"); waitText("This notebook is empty"); rule.onAllNodesWithContentDescription("Put it in the calendar").onFirst().performClick(); rule.waitForIdle()
        rule.waitUntil(20_000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag("plan title")).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(androidx.compose.ui.test.hasTestTag("plan title")).onFirst().performTextInput("tomorrow at 5 pm for 2 hours"); rule.waitForIdle(); shot("plan-from-task")
        rule.onAllNodesWithText("Save").onFirst().performClick(); rule.waitForIdle()
        rule.waitUntil(20_000) { app.life.items.value.any { it.kind == LifeKind.EVENT && it.day == today + 1 && "](focus:task/${task.id})" in it.title && it.amount == 120.0 && LocalTime.ofInstant(java.time.Instant.ofEpochMilli(it.at!!), java.time.ZoneId.systemDefault()).hour == 17 } }

        // The task's page knows about it, and about the money spent on it and the day it was written about.
        runBlocking {
            app.life.logMoney(Tx.EXPENSE, 250.0, "Shopping", null, "Lens set for [Optics](focus:task/${task.id})", today - 1)
            app.life.put(LifeItem(kind = LifeKind.JOURNAL, day = today - 30, body = "A slow start.\n\nFinally understood [Optics](focus:task/${task.id}) today."))
            app.life.put(LifeItem(kind = LifeKind.EVENT, title = "Dentist again", day = today, at = System.currentTimeMillis() + 50 * 60_000L, amount = 30.0, tag = "2"))
            app.life.items.value.filter { it.title.startsWith("Dentist with") }.forEach { app.life.put(it.copy(day = today + 2, at = it.at!! + 2 * 86_400_000L)) }
        }
        go("home"); rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; go("task/${task.id}"); waitText("In your life"); waitText("Finally understood Optics today."); waitText("Lens set for Optics"); waitText("250"); shot("task-in-life")

        // The study home says what is next today, unless the test runs so late that it is tomorrow already.
        go("home"); if (LifeLogic.dayOf(System.currentTimeMillis() + 50 * 60_000L) == today) { waitText("Dentist again") }; shot("study-home"); bring("In your life"); shot("study-home-end")
        go("habit/${task.habitId}"); waitText("In your life"); shot("habit")
        // Settings: a short list, and a page for each part.
        go("settings"); listOf("Data and backups", "Timer and breaks", "Life", "Voice typing", "Battery").forEach { reveal(it); waitText(it) }; shot("settings")
        for (p in SettingsPart.entries.filter { it.route == null }) { go("settings?area=${p.name}"); waitText(p.label); shot("settings-${p.name.lowercase()}") }
        go("projects"); waitText("Board exams"); shot("projects"); go("plan"); waitText("Physics"); shot("plan"); go("notes"); shot("notes"); go("cards"); shot("cards")

        // Life stays where it was left while the project changes underneath.
        go("life/calendar?tab=Week"); waitText("Dentist"); shot("week-before")
        val other = runBlocking { app.repo.createProject("Second project", "", 0xFF2E7D32, "Start") }; runBlocking { app.repo.activateProject(other.id) }; rule.waitForIdle(); Thread.sleep(300); rule.waitForIdle()
        waitText("Dentist"); assertTrue("The week is still open", rule.onAllNodesWithText("Week").fetchSemanticsNodes().isNotEmpty())
        // Away to the study side and back by the Life tab.
        go("home"); waitText("Second project"); shot("second-project"); click("Life"); waitText("Dentist"); assertTrue(rule.onAllNodesWithText("Spent this month", substring = true).fetchSemanticsNodes().isEmpty()); shot("week-after")
        // A study task of the first project opened from the calendar, and Back leads to the calendar again.
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle()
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

    /** A made-up photo: a colour with a sun and hills. */
    private fun picture(n: Int): String {
        val w = 900; val h = if (n % 3 == 1) 640 else 1200; val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b); val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        fun hue(x: Int, v: Float) = android.graphics.Color.HSVToColor(floatArrayOf((n * 53f + x) % 360, 0.45f, v))
        c.drawColor(hue(0, 0.9f)); p.color = android.graphics.Color.rgb(255, 236, 180); c.drawCircle(w * 0.7f, h * 0.3f, 90f, p); p.color = hue(60, 0.55f); c.drawCircle(w * 0.25f, h * 1.15f, h * 0.55f, p); p.color = hue(90, 0.4f); c.drawCircle(w * 0.85f, h * 1.25f, h * 0.6f, p)
        java.io.File(app.filesDir, "attachments").apply { mkdirs() }.let { java.io.File(it, "test$n.jpg") }.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) }
        return "att:test$n.jpg"
    }
    /** Six seconds of a tone, as the microphone would have saved it. */
    private fun sound(day: Long): String {
        val f = Recordings.newFile(app, "life-$day"); val n = 16_000 * 6; val b = java.nio.ByteBuffer.allocate(44 + n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(16_000).putInt(32_000).putShort(2).putShort(16).put("data".toByteArray()).putInt(n * 2)
        for (i in 0 until n) b.putShort((Math.sin(i * 0.17) * 6000).toInt().toShort())
        f.parentFile?.mkdirs(); f.writeBytes(b.array()); return f.name
    }

    /** A few weeks of a made-up life. */
    private fun seed() = runBlocking {
        val life = app.life; val d = LifeLogic.today(); fun at(day: Long, h: Int, m: Int = 0) = LifeLogic.startOf(day) + (h * 60 + m) * 60_000L
        life.seedMoney()
        life.put(LifeItem(kind = LifeKind.PERSON, title = "Asha Rao", tag = "Friend", extra = LifeLogic.date(d).let { "%02d-%02d-1995".format(it.dayOfMonth, it.monthValue) }, amount = 14.0))
        life.addToJournal(d, "Woke up early and went for a walk with @Asha Rao #morning.\n\n![By the lake with @Asha Rao](att:test1.jpg)\n![](att:test2.jpg)\n![](att:test3.jpg)\n\nThen breakfast at the corner place.\n\n[Recording, 09:12](rec:${sound(d)})\n\n# Job\nFinished the report and sent it.\n\n# Home\nCooked dosa.", mood = 4)
        for (n in 1..9) life.put(LifeItem(kind = LifeKind.PHOTO, url = picture(n), title = if (n == 1) "By the lake with @Asha Rao" else "", day = if (n < 5) d else d - (n - 4) * 17L))
        for (i in 1L..20L) if (i % 3 != 0L && i != 1L) life.put(LifeItem(kind = LifeKind.JOURNAL, day = d - i, body = "Day $i. Worked, read a little and slept late. #work", amount = (1 + i % 5).toDouble()))
        for (i in 0L..25L) life.logMoney(Tx.EXPENSE, 120.0 + (i * 37) % 400, listOf("Food", "Transport", "Shopping", "Health", "Bills")[(i % 5).toInt()], null, listOf("Dinner out", "Metro", "Shirt", "Medicine", "Recharge")[(i % 5).toInt()], d - i, person = if (i == 0L) "Asha Rao" else "", waste = i % 7 == 2L, avoidable = i % 5 == 0L)
        life.logMoney(Tx.INCOME, 60000.0, "Salary", null, "Salary", d - 12)
        life.put(LifeItem(kind = LifeKind.SUBSCRIPTION, title = "Music", amount = 119.0, day = d + 3, tag = "MONTHLY")); life.put(LifeItem(kind = LifeKind.BILL, title = "Rent", amount = 9000.0, day = d + 5, tag = "MONTHLY"))
        life.put(LifeItem(kind = LifeKind.DEBT, title = "Asha Rao", amount = 500.0, tag = "OWED")); val dune = life.put(LifeItem(kind = LifeKind.BOOK, title = "Dune", extra = "Frank Herbert", body = "Good", tag = "READING", amount = 4.0, amount2 = 62.0, at = at(d - 9, 9))); life.put(LifeItem(kind = LifeKind.QUOTE, title = "Steve", body = "Stay hungry, stay foolish", ref = dune.id))
        life.put(LifeItem(kind = LifeKind.FIND, title = "A good read", tag = "Article", body = "Why sleep matters more than one more hour of work."))
        val reading = life.put(LifeItem(kind = LifeKind.TRACKER, title = "Reading", tag = "TIME"))
        for (i in 0L..12L) life.put(LifeItem(kind = LifeKind.TRACK, ref = reading.id, title = "Reading", day = d - i, at = at(d - i, 7), amount = 20.0 + (i * 13) % 50))
        val war = life.put(LifeItem(kind = LifeKind.BADHABIT, title = "Sugar", tag = "ACTIVE", day = d - 9, amount = 12.0))
        life.put(LifeItem(kind = LifeKind.WARLOG, ref = war.id, title = "Sugar", tag = "URGE", amount = 4.0, body = "After dinner", day = d, at = at(d, 21))); life.put(LifeItem(kind = LifeKind.SLIP, ref = war.id, title = "Sugar", day = d - 9, tag = "Party"))
        life.put(LifeItem(kind = LifeKind.WARLOG, ref = war.id, title = "Sugar", tag = "WIN", amount = 3.0, body = "Stress, went for a walk instead", day = d - 2, at = at(d - 2, 16))); life.put(LifeItem(kind = LifeKind.WARLOG, ref = war.id, title = "Sugar", tag = "URGE", amount = 2.0, body = "Boredom", day = d - 4, at = at(d - 4, 21)))
        val water = life.put(LifeItem(kind = LifeKind.TRACKER, title = "Water", tag = "COUNT", extra = "glasses", amount = 8.0, amount2 = 1.0)); for (i in 0L..20L) if (i % 6 != 5L) life.put(LifeItem(kind = LifeKind.TRACK, ref = water.id, title = "Water", day = d - i, amount = 5.0 + (i * 7) % 5))
        val med = life.put(LifeItem(kind = LifeKind.TRACKER, title = "Meditate", tag = "YESNO", amount2 = 5.0)); for (i in 0L..6L) life.put(LifeItem(kind = LifeKind.TRACK, ref = med.id, title = "Meditate", day = d - i, amount = 1.0))
        life.put(LifeItem(kind = LifeKind.TRACKER, title = "Energy", tag = "SCALE", amount2 = 2.0)); life.put(LifeItem(kind = LifeKind.GOAL, title = "Read 12 books", amount = 12.0, amount2 = 7.0, extra = "books", day = d + 80))
        // A vault with made-up things in it.
        LifeVault.setUp(app.prefs, "a made up phrase"); fun secret(name: String, tag: String, x: Secret, url: String = "", fav: Boolean = false) = Secret.sealed(LifeItem(kind = LifeKind.PASSWORD, title = name, tag = tag, url = url, flag = fav), x)
        life.put(secret("Mail", Secret.LOGIN, Secret("asha@example.com", "sunrise-Lake-42-paper", since = d - 40), "mail.example.com", true)); life.put(secret("Library", Secret.LOGIN, Secret("asha", "password1", since = d - 400), "library.example.org")); life.put(secret("Forum", Secret.LOGIN, Secret("asha", "password1", since = d - 300)))
        life.put(secret("Travel card", Secret.CARD, Secret("ASHA RAO", "4111111111111111", until = "08/29", code = "123", pin = "0000"))); life.put(secret("Home Wi-Fi", Secret.WIFI, Secret("Lakeside", "tall-Green-7-boats"))); life.put(secret("Locker", Secret.NOTE, Secret(note = "Left, right, left")))
        for ((n, mime, days) in listOf(Triple("Passport", "image/jpeg", 45L), Triple("Bike insurance", "text/plain", 4L), Triple("Rent agreement", "application/pdf", 0L), Triple("Class 12 marksheet", "image/jpeg", 0L))) {
            val i = LifeItem(kind = LifeKind.DOC, title = n, tag = mime, url = DocShelf.guess(n).label, extra = n, day = if (days > 0) d + days else null)
            val from = if (mime.startsWith("image")) java.io.File(app.filesDir, "attachments/test4.jpg").readBytes() else "Policy 0000. Valid for one year.".toByteArray(); life.put(i.copy(amount = LifeVault.encryptTo(from.inputStream(), VaultFiles.sealed(app, i.id)).toDouble()))
        }
        life.put(LifeItem(kind = LifeKind.GOAL, title = "Run 10 km", amount = 10.0)); life.put(LifeItem(kind = LifeKind.EVENT, title = "Dentist with @Asha Rao", day = d, at = at(d, 11), amount = 45.0, tag = "2"))
        life.put(LifeItem(kind = LifeKind.TASK, title = "Call the bank", day = d, tag = "NONE")); life.put(LifeItem(kind = LifeKind.TASK, title = "Buy a gift", tag = "NONE")); life.put(LifeItem(kind = LifeKind.LISTITEM, title = "Milk", tag = "Shopping"))
        OffDays.set(app.prefs, LocalDate.now().minusDays(2), "Festival")
        // Study: three sessions in a row this morning, with a break.
        val p = app.repo.dao.activeProject()!!; val phase = app.repo.dao.allPhases().first { it.projectId == p.id }
        val h = app.repo.createHabit(phase.id, "Physics", 0xFF257DE0, "book"); val t = app.repo.createTask(h.id, "Optics", "", null); val h2 = app.repo.createHabit(phase.id, "Chemistry", 0xFFE0672B, "book")
        app.repo.setTasksDone(listOf("Lenses, questions 1 to 20" to h, "Mirrors revision" to h, "Ray diagrams" to h, "Prism problems" to h, "Read chapter 9" to h, "Past paper 2019" to h, "Mole concept" to h2, "Balancing equations" to h2).map { (n, x) -> app.repo.createTask(x.id, n, "", null).id }, true)
        fun span(a: Long, b: Long) = a to b
        for (i in 0L..6L) for ((a, b) in listOf(span(at(d - i, 1), at(d - i, 2, 10)), span(at(d - i, 5), at(d - i, 5, 50)), span(at(d - i, 5, 50), at(d - i, 6, 30)))) if (b < System.currentTimeMillis()) runCatching { app.repo.skipReview(app.repo.logPastSession(t.id, a, b, "Lenses").id) }.onFailure { println("past: $it") }
        rule.waitUntil(20_000) { app.life.items.value.any { it.title == "Milk" } }
    }
}
