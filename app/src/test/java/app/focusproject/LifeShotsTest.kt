package app.focusproject

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.runComposition
import androidx.navigation.compose.composable
import app.focusproject.bubble.BallMenu
import app.focusproject.bubble.ballItems
import app.focusproject.data.*
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifeReport
import app.focusproject.life.Period
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.life.LifeLayer
import app.focusproject.ui.screens.CalendarScreen
import app.focusproject.ui.screens.HomeScreen
import app.focusproject.ui.screens.StatsScreen
import app.focusproject.ui.screens.TimelineScreen
import app.focusproject.widget.QuoteWidget
import app.focusproject.widget.WalletWidget
import app.focusproject.ui.theme.FocusTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

/** Sixty days of an invented life, to look at pages with something in them. */
object SampleLife {
    fun fill(app: FocusApp) = runBlocking(Dispatchers.IO) {
        val d = app.repo.dao; val l = app.db.life(); val zone = ZoneId.systemDefault(); val now = LocalDate.now(); val today = now.toEpochDay(); val r = Random(11)
        fun at(day: Long, h: Int, m: Int = 0) = LocalDate.ofEpochDay(day).atTime(h, m).atZone(zone).toInstant().toEpochMilli()
        d.insertProjects(listOf(Project("p1", "Board exams", color = 0xFF3F6BD8, status = ProjectStatus.ACTIVE, selectedPhaseId = "f1"), Project("p2", "Spanish", color = 0xFFE2603A)))
        d.insertPhases(listOf(Phase("f1", "p1", "Autumn"), Phase("f2", "p2", "Basics")))
        d.insertHabits(listOf(Habit("h1", "f1", "p1", "Physics", 0xFF7A4FD0), Habit("h2", "f1", "p1", "Chemistry", 0xFF12906A), Habit("h3", "f2", "p2", "Vocabulary", 0xFFE2603A)))
        val tasks = listOf("Optics problems" to "h1", "Thermodynamics" to "h1", "Organic reactions" to "h2", "Chapter 4 verbs" to "h3")
        d.insertTasks(tasks.mapIndexed { i, (t, h) -> TaskItem("t$i", h, if (h == "h3") "f2" else "f1", if (h == "h3") "p2" else "p1", t, dueDate = at(today + i - 1, 12), status = if (i == 3) TaskStatus.DONE else TaskStatus.TODO, completedAt = if (i == 3) at(today, 9) else null) })
        l.put(LifeItem("w1", LifeKind.WALLET, "Cash", amount = 26000.0, extra = "INR")); l.put(LifeItem("w2", LifeKind.WALLET, "Bank", amount = 52000.0, extra = "INR"))
        app.life.seedMoney(); val cats = l.ofKind(LifeKind.CATEGORY); fun cat(n: String) = cats.first { it.title.startsWith(n) }.id
        listOf("Asha Verma" to "--%02d-%02d".format(now.plusDays(3).monthValue, now.plusDays(3).dayOfMonth), "Ravi" to "1998-07-21", "Mina" to "", "Tomas Weber" to "1990-02-11", "Zoya" to "").forEachIndexed { i, (n, b) -> l.put(LifeItem("pp$i", LifeKind.PERSON, n, extra = b, body = if (i == 0) "Friend from school. Likes ceramics and long walks." else "")) }
        l.put(LifeItem("tr1", LifeKind.TRACKER, "Walk", tag = "DURATION", amount = 40.0)); l.put(LifeItem("tr2", LifeKind.TRACKER, "Water", tag = "COUNT", extra = "glasses", amount = 8.0)); l.put(LifeItem("tr3", LifeKind.TRACKER, "Energy", tag = "SCALE")); l.put(LifeItem("tr4", LifeKind.TRACKER, "Meditate", tag = "YESNO")); l.put(LifeItem("tr5", LifeKind.TRACKER, "Sleep", tag = "DURATION"))
        l.put(LifeItem("war", LifeKind.BADHABIT, "Scrolling at night", tag = "ACTIVE", day = today - 12, amount = 9.0, body = "I want my mornings back", createdAt = at(today - 60, 9)))
        l.put(LifeItem(kind = LifeKind.SLIP, ref = "war", title = "Scrolling at night", at = at(today - 12, 23, 20), day = today - 12, body = "Stress")); l.put(LifeItem(kind = LifeKind.SLIP, ref = "war", title = "Scrolling at night", at = at(today - 30, 22), day = today - 30, body = "Boredom"))
        listOf(1, 3, 4, 8, 9).forEach { k -> l.put(LifeItem(kind = LifeKind.WARLOG, ref = "war", title = "Scrolling at night", tag = "URGE", at = at(today - k, 22, k * 5), day = today - k, amount = (k % 5 + 1).toDouble(), body = if (k % 2 == 0) "Stress" else "Phone in bed")) }
        val spends = listOf(Triple("Lunch", "Restaurants", 180), Triple("Vegetables and milk", "Groceries", 420), Triple("Bus pass", "Public", 60), Triple("Coffee with @Ravi", "Coffee", 150), Triple("Medicine", "Medicine", 230), Triple("Novel", "Books", 399), Triple("Movie night with @Asha", "Movies", 520), Triple("Headphones", "Electronics", 1890), Triple("Petrol", "Fuel", 500))
        val texts = listOf("Slow morning, then a good run at the optics problems. Lunch with @Asha by the lake.\n\n# Job\nThe review went better than I feared. Two small changes left.\n\n# Family\nCalled home. Dad is planting tomatoes again.\n\n#gratitude", "Tired, but I kept my hour of chemistry. Evening walk with @Ravi, we talked about moving.", "A day that got away from me. Too much phone, too little sleep.", "Everything clicked today: finished the thermodynamics set and cooked for @Mina.")
        for (k in 59 downTo 0) { val day = today - k; val off = k % 13 == 5
            if (off) OffDays.set(app.prefs, LocalDate.ofEpochDay(day), if (k % 2 == 0) "Travel" else "Rest")
            if (!off) repeat(1 + r.nextInt(3)) { n -> val t = r.nextInt(tasks.size); val s = at(day, 8 + n * 4, r.nextInt(50)); val e = s + (25 + r.nextInt(70)) * 60_000L; if (e < System.currentTimeMillis()) { val h = tasks[t].second; d.upsertSession(Session(id = "s$k-$n", taskId = "t$t", habitId = h, phaseId = if (h == "h3") "f2" else "f1", projectId = if (h == "h3") "p2" else "p1", mode = "STOPWATCH", goal = "", zoneId = zone.id, startedAt = s, endedAt = e, state = SessionState.ENDED, lastHeartbeat = e, focusMs = e - s)); d.upsertSegment(Segment("g$k-$n", "s$k-$n", SegmentType.FOCUS, s, e)) } }
            if (k % 3 != 1) l.put(LifeItem("j$k", LifeKind.JOURNAL, title = if (k % 4 == 0) "Optics and lake light" else "", body = texts[k % texts.size], day = day, amount = (1 + r.nextInt(5)).coerceAtLeast(if (k < 3) 4 else 1).toDouble(), flag = k == 4, createdAt = at(day, 21)))
            repeat(r.nextInt(4)) { val (n, c, a) = spends[r.nextInt(spends.size)]; l.putTx(MoneyTx(kind = Tx.EXPENSE, walletId = if (r.nextBoolean()) "w1" else "w2", categoryId = cat(c), amount = (a * (0.8 + r.nextDouble() * 0.5)).toInt().toDouble(), day = day, note = n, avoidable = r.nextInt(6) == 0, wastage = r.nextInt(14) == 0)) }
            if (LocalDate.ofEpochDay(day).dayOfMonth == 1) l.putTx(MoneyTx(kind = Tx.INCOME, walletId = "w2", categoryId = cat("Salary"), amount = 24000.0, day = day, note = "Salary"))
            if (k % 2 == 0) l.put(LifeItem(kind = LifeKind.TRACK, ref = "tr1", title = "Walk", day = day, at = at(day, 6, 40), amount = 20.0 + r.nextInt(40))); l.put(LifeItem(kind = LifeKind.TRACK, ref = "tr2", title = "Water", day = day, amount = 4.0 + r.nextInt(5))); if (k % 3 != 0) l.put(LifeItem(kind = LifeKind.TRACK, ref = "tr3", title = "Energy", day = day, amount = 4.0 + r.nextInt(6))); if (k % 4 != 0) l.put(LifeItem(kind = LifeKind.TRACK, ref = "tr4", title = "Meditate", day = day, amount = 1.0))
            l.put(LifeItem(kind = LifeKind.TRACK, ref = "tr5", title = "Sleep", day = day, at = at(day, 0, 20), amount = 380.0 + r.nextInt(80)))
            if (k % 2 == 0) d.insertCardReviews((0 until 6 + r.nextInt(20)).map { CardReview(cardId = "c", at = at(day, 7, it), grade = if (r.nextInt(6) == 0) 1 else 3, intervalBefore = 1.0, intervalAfter = 3.0) })
        }
        l.put(LifeItem("e1", LifeKind.EVENT, "Lunch with @Asha Verma", day = today, at = at(today, 13), amount = 60.0, tag = "4")); l.put(LifeItem("e2", LifeKind.EVENT, "Dentist", day = today + 1, at = at(today + 1, 17), amount = 30.0, tag = "2")); l.put(LifeItem("e3", LifeKind.EVENT, "Concert", day = today + 4, tag = "1"))
        l.put(LifeItem("k1", LifeKind.TASK, "Return library books", day = today, tag = "NONE")); l.put(LifeItem("k2", LifeKind.TASK, "Call the bank", day = today - 2, at = at(today - 2, 11), tag = "NONE")); l.put(LifeItem("k3", LifeKind.TASK, "Water plants", day = today, tag = "WEEKLY", flag = true)); l.put(LifeItem("k4", LifeKind.TASK, "Plan the trip with @Ravi", day = today + 5, tag = "NONE"))
        l.put(LifeItem("b1", LifeKind.BILL, "Electricity", amount = 1240.0, day = today + 2, tag = "MONTHLY", ref = "w2", extra = cat("Electricity"))); l.put(LifeItem("b2", LifeKind.BILL, "Rent", amount = 9000.0, day = today - 1, tag = "MONTHLY", ref = "w2"))
        listOf(Triple("Music", 119.0, 6L), Triple("Cloud storage", 130.0, 17L), Triple("Film club", 499.0, 1L)).forEachIndexed { i, (n, a, x) -> l.put(LifeItem("sub$i", LifeKind.SUBSCRIPTION, n, amount = a, day = today + x, tag = if (i == 1) "YEARLY" else "MONTHLY", ref = "w2", url = "example.org")) }
        l.put(LifeItem("d1", LifeKind.DEBT, "Ravi", amount = 1500.0, tag = "OWED", body = "Train tickets")); l.put(LifeItem("bu1", LifeKind.BUDGET, "Food", ref = cat("Food"), amount = 6000.0, tag = "MONTH")); l.put(LifeItem("bu2", LifeKind.BUDGET, "Overall", amount = 9000.0, tag = "MONTH"))
        l.put(LifeItem("g1", LifeKind.GOAL, "New laptop", amount = 90000.0, ref = "w2", day = today + 160, extra = "INR")); l.put(LifeItem("g2", LifeKind.GOAL, "Read 20 books", amount = 20.0, amount2 = 13.0, extra = "books", day = today + 60))
        l.put(LifeItem("bk1", LifeKind.BOOK, "The Overstory", extra = "Richard Powers", tag = "READING")); l.put(LifeItem("bk2", LifeKind.BOOK, "Middlemarch", extra = "George Eliot", tag = "TO_READ")); l.put(LifeItem("bk3", LifeKind.BOOK, "Emma", extra = "Jane Austen", tag = "DONE", amount = 4.0, at = at(today, 10)))
        l.put(LifeItem("q1", LifeKind.QUOTE, "George Eliot", body = "It is never too late to be what you might have been.", ref = "bk2")); l.put(LifeItem("q2", LifeKind.QUOTE, "Seneca", body = "We suffer more often in imagination than in reality."))
        l.put(LifeItem("ln", LifeKind.LISTNAME, "Groceries")); listOf("Milk", "Eggs", "Bread", "Limes").forEachIndexed { i, x -> l.put(LifeItem("li$i", LifeKind.LISTITEM, x, tag = "Groceries", flag = i == 2)) }
        l.put(LifeItem("fi", LifeKind.FIND, "How rivers bend", url = "https://example.org/rivers", tag = "Article", body = "A short essay on meanders."))
        d.upsertNote(Note(id = "n1", projectId = "p1", title = "Lens formula", body = "1/f = 1/v - 1/u"))
    }
}

/** Opens every Life page with a full life in it. With -Pshots=<folder> it also saves a picture of each. */
abstract class LifeShots(private val theme: String) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val pages = listOf("home" to "life", "journal" to "life/journal", "moods" to "life/journal?tab=moods", "people" to "life/journal?tab=people", "quotes" to "life/journal?tab=quotes", "books" to "life/journal?tab=books", "lists" to "life/journal?tab=lists", "saved" to "life/journal?tab=saved",
        "day" to "life/day/{t}", "entry" to "life/day/{t}?tab=entry", "section" to "life/day/{t}?tab=Job", "person" to "life/person/pp0", "money" to "life/money", "tx" to "life/money?tab=tx", "subs" to "life/money?tab=subs", "budgets" to "life/money?tab=budgets", "wallets" to "life/money?tab=wallets", "bills" to "life/money?tab=bills", "debts" to "life/money?tab=debts", "cats" to "life/money?tab=cats", "newtx" to "life/tx",
        "habits" to "life/habits", "war" to "life/habits?tab=war", "goals" to "life/habits?tab=goals", "tracker" to "life/tracker/tr1", "warpage" to "life/war/war", "cal" to "life/calendar?mode=day", "week" to "life/calendar?mode=week", "month" to "life/calendar?mode=month", "tasks" to "life/calendar?mode=tasks",
        "event" to "life/edit?id=e1", "newsub" to "life/edit?kind=subscription", "newtracker" to "life/edit?kind=tracker", "newperson" to "life/edit?id=pp1", "ask" to "life/ask", "askq" to "life/ask?q=lake", "capture" to "life/capture?text=Spent%20320%20on%20lunch%20with%20%40Ravi%0ADentist%20tomorrow%20at%205%20pm%0AWalked%2030%20minutes", "rday" to "life/report?kind=DAY", "rweek" to "life/report?kind=WEEK", "rmonth" to "life/report?kind=MONTH", "ryear" to "life/report?kind=YEAR", "vault" to "life/vault")

    private fun snap(name: String) { val out = System.getProperty("shots.dir").orEmpty(); val v = rule.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); rule.runOnUiThread { v.draw(Canvas(b)) }; File(out).mkdirs(); File(out, "$theme-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } }

    @Test fun everyPageOpens() {
        val app = rule.activity.application as FocusApp; SampleLife.fill(app); app.prefs.animationScale = 0f
        val out = System.getProperty("shots.dir").orEmpty(); val only = System.getProperty("shots.only").orEmpty().split(',').filter { it.isNotBlank() }
        val vm = AppViewModel(app); vm.assistant.assistant.prefs.keyPromptDismissedAt = 1; var req by mutableStateOf<AppViewModel.LifeRequest?>(null)
        var ball by mutableStateOf<String?>(null); var main by mutableStateOf<String?>(null)
        rule.setContent { FocusTheme { androidx.compose.runtime.key(req?.at) { LifeLayer(vm, req, SnackbarHostState()) {} }
            main?.let { m -> androidx.compose.runtime.key(m) { val nav = androidx.navigation.compose.rememberNavController()
                androidx.navigation.compose.NavHost(nav, "x") { composable("x") { when (m) { "mainhome" -> HomeScreen(vm, nav); "maincal" -> CalendarScreen(vm, nav, LocalDate.now().minusDays(5).toString()); "mainstats" -> StatsScreen(vm, nav); else -> TimelineScreen(vm, nav) } } } } }
            ball?.let { b -> androidx.compose.runtime.key(b) { val l = ballItems(LifeLogic.today(), app.life.world.value.people); BallMenu(l, l.firstOrNull { it.name == b }, {}, {}) } } } }
        val t = LifeLogic.today(); var n = 0
        pages.filter { only.isEmpty() || it.first in only }.forEach { (name, route) ->
            runCatching {
                n++; req = AppViewModel.LifeRequest(route.replace("{t}", "$t"), n.toLong())
                rule.waitForIdle(); rule.waitUntil(20_000) { app.life.world.value.loaded }
                // Data is read on other threads: let it land, then let the page settle.
                repeat(if (out.isEmpty()) 2 else 5) { Thread.sleep(60); rule.mainClock.advanceTimeBy(400); rule.waitForIdle() }
                if (out.isNotEmpty()) snap(name)
            }.onFailure { throw AssertionError("The page $name ($route) failed", it) }
        }
        for (b in listOf("", "Journal", "Money", "People")) if (only.isEmpty() || "ball$b" in only) { ball = b; rule.waitForIdle(); rule.mainClock.advanceTimeBy(1500); rule.waitForIdle(); if (out.isNotEmpty()) snap("ball$b"); n++ }
        ball = null
        for (m in listOf("mainhome", "maincal", "mainstats", "maintime")) if (only.isEmpty() || m in only) { main = m; n++; rule.waitForIdle(); repeat(if (out.isEmpty()) 2 else 6) { Thread.sleep(80); rule.mainClock.advanceTimeBy(500); rule.waitForIdle() }; if (out.isNotEmpty()) snap(m) }
        if (out.isNotEmpty() && (only.isEmpty() || "print" in only)) { n++; val w = runBlocking { app.life.worldNow() }; listOf("DAY", "MONTH").forEach { k -> File(out, "report-$k.html").writeText(LifeReport.html(Period.of(w, k, t), "A steady month. Most of the study came before ten in the morning.")) } }
        assertTrue(n > 0)
    }

    /** The two Life widgets, drawn the way a launcher draws them. */
    @OptIn(androidx.glance.ExperimentalGlanceApi::class)
    @Test fun widgetsShowTheirData() {
        val app = rule.activity.application as FocusApp; SampleLife.fill(app); val out = System.getProperty("shots.dir").orEmpty()
        fun texts(v: android.view.View): List<String> = if (v is android.widget.TextView) listOf(v.text.toString()) else if (v is android.view.ViewGroup) (0 until v.childCount).flatMap { texts(v.getChildAt(it)) } else emptyList()
        fun draw(name: String, w: GlanceAppWidget, wide: Int, high: Int, state: Preferences): List<String> {
            val d = rule.activity.resources.displayMetrics.density; var t = emptyList<String>()
            // The first drawing says "Loading"; the one after it has the data, as on a home screen.
            fun shown(rv: android.widget.RemoteViews): Boolean { var l = false; rule.runOnUiThread { l = texts(rv.apply(rule.activity, android.widget.FrameLayout(rule.activity))).any { it == "Loading" } }; return !l }
            val rv = runBlocking { withTimeout(20_000) { w.runComposition(rule.activity, sizes = listOf(DpSize(wide.dp, high.dp)), state = state).first { shown(it) } } }
            rule.runOnUiThread { val v = rv.apply(rule.activity, android.widget.FrameLayout(rule.activity)); val x = (wide * d).toInt(); val y = (high * d).toInt()
                v.measure(android.view.View.MeasureSpec.makeMeasureSpec(x, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(y, android.view.View.MeasureSpec.EXACTLY)); v.layout(0, 0, x, y); t = texts(v)
                if (out.isNotEmpty()) { val b = Bitmap.createBitmap(x, y, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File(out).mkdirs(); File(out, "$theme-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } } }
            return t
        }
        val key = stringPreferencesKey("wallet"); val hide = booleanPreferencesKey("hide")
        val bank = runBlocking { app.life.worldNow().let { w -> LifeLogic.money(LifeLogic.balance(w.wallets.first { it.id == "w2" }, w.tx)) } }
        draw("wwallet", WalletWidget(), 180, 110, preferencesOf(key to "w2")).let { t -> assertTrue("$t", t.any { bank in it } && t.any { "Bank" in it }) }
        draw("wwalletwide", WalletWidget(), 320, 110, preferencesOf()).let { t -> assertTrue("$t", t.any { "All wallets" in it }) }
        draw("wwallethidden", WalletWidget(), 180, 110, preferencesOf(key to "w2", hide to true)).let { t -> assertTrue("a private amount is not shown: $t", t.none { bank in it }) }
        val a = draw("wquote", QuoteWidget(), 320, 140, preferencesOf()); val b = draw("wquote2", QuoteWidget(), 320, 140, preferencesOf(longPreferencesKey("turn") to 1L))
        assertTrue("$a", a.any { it.length > 20 }); assertTrue("a tap gives another quote", a != b)
    }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34], qualifiers = "w400dp-h1500dp-xhdpi") class LifeShotsLightTest : LifeShots("light")
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34], qualifiers = "w400dp-h1500dp-night-xhdpi") class LifeShotsDarkTest : LifeShots("dark")
