package app.focusproject

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.focusproject.ai.AssistantPrefs
import app.focusproject.data.*
import app.focusproject.life.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Every page of the notes in the real app, in light, in dark and on a small phone: what is shown, what a tap does, and nothing past the edges. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h840dp-mdpi")
class NotesPagesTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<FocusApp>()
    private lateinit var activity: MainActivity; private var scene: ActivityScenario<MainActivity>? = null
    private var step = 0

    @After fun reset() { scene?.close(); val a = app; a.prefs.onboardingDone = false; a.prefs.notesView = "CARDS"; a.prefs.noteBook = ""; a.prefs.noteOpens = "READ"; kotlin.concurrent.thread { runCatching { a.db.clearAllTables() } }.join() }

    private fun shot(name: String) {
        val dir = System.getProperty("life.shots").orEmpty().ifBlank { return }
        rule.waitForIdle(); rule.runOnUiThread {
            val v = activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); val c = v.resources.configuration
            File(dir).mkdirs(); File(dir, "n%s%02d-%s.png".format(if (c.isNightModeActive) "y" else if (c.screenWidthDp < 380) "s" else "", step++, name)).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
    }
    private fun there(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    /** Waits for the words; those further down a page are scrolled to. */
    private fun seen(text: String) {
        // Only pages: the strip of days slides sideways and has no end.
        val page = SemanticsMatcher("a page that scrolls") { n -> n.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.let { it.maxValue() < 20_000f } == true && n.config.contains(SemanticsActions.ScrollBy) }
        fun look(): Boolean { if (there(text)) return true; rule.onAllNodes(page).fetchSemanticsNodes().indices.forEach { i -> runCatching { rule.onAllNodes(page)[i].performScrollToNode(hasText(text, substring = true)) }; if (there(text)) return true }; return false }
        val end = System.currentTimeMillis() + 15_000; while (!look()) { rule.waitForIdle(); Thread.sleep(50); if (System.currentTimeMillis() > end) { shot("FAILED"); throw AssertionError("\"$text\" is not on the screen") } }
    }
    private fun edges(name: String) { val wide = activity.window.decorView.width.toFloat()
        rule.onAllNodes(SemanticsMatcher("can be tapped or typed in") { it.config.contains(SemanticsActions.OnClick) || it.config.contains(SemanticsActions.SetText) }).fetchSemanticsNodes().forEach { n ->
            var up = n.parent; var slides = false; while (up != null) { if (up.config.contains(SemanticsProperties.HorizontalScrollAxisRange)) slides = true; up = up.parent }
            val left = n.positionInRoot.x; val right = left + n.size.width
            if (!slides) assertTrue("$name: \"${n.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()}\" is at $left to $right of $wide", left >= -1f && right <= wide + 1f) } }
    private fun go(route: String, name: String, vararg words: String) { rule.runOnUiThread { activity.routeRequest.value = MainActivity.RouteRequest(route) }; rule.waitForIdle(); words.firstOrNull()?.let(::seen); shot(name); edges(name); words.forEach(::seen) }
    private fun tap(label: String) { rule.waitUntil(15_000) { rule.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty() }; rule.onAllNodesWithContentDescription(label).onLast().performClick(); rule.waitForIdle() }
    private fun press(text: String) { seen(text); rule.onAllNodesWithText(text, substring = true).onLast().also { runCatching { it.performScrollTo() } }.performClick(); rule.waitForIdle() }
    private fun back() { rule.runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
    private fun until(what: String, ok: () -> Boolean) = try { rule.waitUntil(15_000) { rule.waitForIdle(); ok() } } catch (e: Throwable) { shot("FAILED"); throw AssertionError(what, e) }
    private fun notes() = runBlocking { app.db.life().liveItems() }.filter { it.kind == LifeKind.NOTE }
    private fun put(i: LifeItem) = runBlocking { app.db.life().put(i); i }

    private fun picture(name: String, color: Int, wide: Int = 800, high: Int = 600): String { val f = File(app.filesDir, "attachments/$name").apply { parentFile!!.mkdirs() }
        val b = Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888); Canvas(b).drawPaint(android.graphics.Paint().apply { shader = android.graphics.LinearGradient(0f, 0f, wide.toFloat(), high.toFloat(), color, 0xFFFFE0B2.toInt(), android.graphics.Shader.TileMode.CLAMP) }); f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 85, it) }; return "att:$name" }

    private fun begin() {
        // Android keeps the first application it made a view model for; the runs in one process each have their own.
        Class.forName("androidx.lifecycle.ViewModelProvider\$AndroidViewModelFactory").declaredFields.filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type.name.endsWith("AndroidViewModelFactory") }.forEach { it.isAccessible = true; it.set(null, null) }
        app.prefs.onboardingDone = true; app.prefs.linkPreviews = false; AssistantPrefs(app).keyPromptDismissedAt = 1L; scene = ActivityScenario.launch(MainActivity::class.java); scene!!.onActivity { activity = it }; rule.waitForIdle(); }

    @Test fun pages() = walk()
    @Test @Config(qualifiers = "w400dp-h840dp-night-mdpi") fun pagesInTheDark() = walk()
    @Test @Config(qualifiers = "w340dp-h600dp-mdpi") fun pagesOnASmallPhone() = walk()

    private fun walk() {
        begin(); val today = LifeLogic.today(); val now = System.currentTimeMillis()
        go("life/notes", "empty", "Nothing here yet", "Meeting")
        val ben = put(LifeItem(kind = LifeKind.PERSON, title = "Ben Tan", tag = "Family", body = "Lives by the river.")); val trip = put(LifeItem(kind = LifeKind.EVENT, title = "Trip to the coast", day = today + 9, tag = "4", amount = 60.0))
        fun book(id: String, n: String, c: Int, cover: String, about: String = "", url: String = "") = put(LifeItem(id = id, kind = LifeKind.NOTEBOOK, title = n, amount2 = c.toDouble(), extra = cover, body = about, url = url))
        book("bh", "House", 5, "home", "Everything for the move, with @Ben Tan", LifeText.linkTo("person", ben.id, "Ben Tan")); book("bw", "Work", 4, "work"); book("bi", "Ideas", 2, "idea"); book("br", "Recipes that worked", 6, "food")
        val src = picture("wall.jpg", 0xFF5C6BC0.toInt()); var n = 0
        fun note(id: String, t: String, b: String, ref: String? = null, pin: Boolean = false) = put(LifeItem(id = id, kind = LifeKind.NOTE, title = t, body = b, ref = ref, flag = pin, createdAt = now - 86_400_000L * n, updatedAt = now - 5_400_000L * n++))
        note("move", "Moving list", "Before the end of the month.\n\n- [x] Call the movers\n- [x] New keys\n- [ ] Tell the bank about the new address\n- [ ] Paint the hall with @Ben Tan\n- [ ] Boxes from ${LifeText.linkTo("event", trip.id, "Trip to the coast")}\n\n## Colours\nThe hall in **light blue**, the kitchen stays white.\n\n![picture]($src)\n\n## Costs\n1. Movers\n2. Paint\n\n> Measure twice.", "bh", true)
        put(LifeItem(kind = LifeKind.PHOTO, url = src, day = today, ref = "move")); note("talk", "Talk with the team", "People: @Ben Tan\n\n## What was said\n- The date moves to spring\n- Nobody wants the old name\n\n## To do\n- [ ] Write the short version", "bw")
        note("app", "", "An app that tells me which plant needs water today, by the weather outside.", "bi"); note("soup", "Tomato soup", "Roast the tomatoes first. Forty minutes, low heat. #soup", "br"); note("wifi", "Router", "The box behind the shelf. Restart it with the small button.", "bh"); note("loose", "Books people told me about", "The one on rivers. The one about bread."); note("name", "Names for the boat", "Swift, Little Bear", null)
        runBlocking { app.life.addToJournal(today, "Went through ${LifeText.linkTo("lifenote", "move", "Moving list")} again, half is done."); app.life.put(LifeItem(kind = LifeKind.TASK, title = "Order boxes", tag = "NONE", day = today + 1, body = "From " + LifeText.linkTo("lifenote", "move", "Moving list")))
            app.life.seedMoney(); val w = app.db.life().liveItems().first { it.kind == LifeKind.WALLET }; app.life.putTx(MoneyTx(kind = Tx.EXPENSE, walletId = w.id, amount = 120.0, day = today, note = "Paint, ${LifeText.linkTo("lifenote", "move", "Moving list")}")) }

        go("life", "home"); seen("Talk with the team"); shot("home-notes"); edges("home")
        go("life/notes", "notes", "Notebooks", "House", "Pinned", "Moving list", "Recent", "Tomato soup")
        seen("Search your notes"); rule.onNodeWithText("Search your notes").performTextInput("water"); seen("1 found"); seen("everywhere in Life"); shot("search"); edges("search"); tap("Clear the search"); seen("Pinned")
        seen("Recent"); tap("Show as a list"); seen("Moving list"); shot("list"); edges("list"); rule.onAllNodesWithText("Moving list", substring = true).onFirst().performTouchInput { longClick() }; seen("1 chosen"); press("Talk with the team"); seen("2 chosen"); shot("chosen"); edges("chosen")
        tap("Move to a notebook"); seen("Recipes that worked"); shot("move-sheet"); back(); seen("2 chosen"); back(); seen("Pinned"); app.prefs.notesView = "CARDS"
        go("life/notes?tab=All", "all", "All notes", "7 notes"); go("life/notes?tab=Notebooks", "notebooks", "Recipes that worked", "In no notebook"); go("life/notebook/bh", "notebook", "Everything for the move", "Ben Tan", "3 things still to tick", "Router"); go("life/notebook/loose", "loose", "In no notebook", "Names for the boat")
        go("life/notebook/bh", "notebook-again", "Router"); tap("Edit notebook"); seen("Belongs to"); shot("notebook-edit"); edges("notebook-edit"); back()
        tap("Notebook menu"); press("Delete notebook"); seen("Its 2 notes stay"); shot("notebook-delete"); back()

        go("life/note/move", "note", "Moving list", "2 of 5", "Colours"); rule.onAllNodes(hasScrollAction()).onLast().performScrollToNode(hasText("Named in it")); rule.onNodeWithText("Named in it").performScrollTo(); shot("note-ties"); seen("Order boxes"); seen("Paint,"); seen("Trip to the coast"); edges("note")
        tap("Write"); shot("note-write"); edges("note-write"); tap("Headings, lists and bold"); seen("Numbered list"); shot("note-shapes"); press("Heading"); until("the last line is a heading now") { notes().first { it.id == "move" }.body.endsWith("## Measure twice.") }; tap("Note menu"); seen("Make tasks of 3 open lines"); shot("note-menu"); press("Make tasks of 3 open lines"); seen("Things to do in this note"); shot("note-tasks"); edges("note-tasks"); press("Add 3")
        until("three tasks that lead back") { runBlocking { app.db.life().liveItems() }.count { it.kind == LifeKind.TASK && "focus:lifenote/move" in it.body } == 4 }
        tap("Note menu"); press("Share"); seen("As a PDF"); shot("note-share"); back()

        // A new one: nothing is kept until something is in it, then the name and the words are, in the notebook it was begun in.
        go("life/note/new?book=bw", "new", "Work", "New note", "Meeting"); val before = notes().size; press("Meeting"); until("the start is kept") { notes().size == before + 1 }; notes().first { it.title == "Meeting" }.let { assertEquals("bw", it.ref); assertTrue("## What was said" in it.body) }
        rule.onNodeWithTag("note title").performTextReplacement("Budget"); until("the name is kept") { notes().any { it.title == "Budget" && it.ref == "bw" } }; shot("new-meeting"); back(); assertEquals(before + 1, notes().size)
        go("life/note/new", "new-empty", "No notebook"); back(); rule.waitForIdle(); assertEquals("a page left empty leaves nothing", before + 1, notes().size)
        // Begun for an event: opening the page and going back keeps nothing, one more word keeps all of it.
        fun forTrip() { go("life/calendar?tab=Day&item=${trip.id}", "event", "Trip to the coast"); press("Another note"); seen("New note") }
        forTrip(); back(); Thread.sleep(200); rule.waitForIdle(); assertEquals("opened and left", before + 1, notes().size)
        forTrip(); shot("event-note"); rule.onNodeWithTag("note title").performTextReplacement("Packing"); until("it is kept with its link") { notes().any { it.title == "Packing" && "focus:event/${trip.id}" in it.body } }; back()

        // Where notes show in the rest of Life.
        go("life/person/${ben.id}", "person", "Ben Tan"); seen("Moving list"); shot("person-notes"); edges("person")
        go("life/day/$today", "day"); seen("this day"); shot("day-notes")
        go("life/calendar?tab=Day&item=${trip.id}", "event-noted", "Packing", "Another note"); go("life/ask?book=bh", "ask", "Ask House"); go("life/settings?area=NOTES", "settings", "New notes go into", "Export every note")
        go("life/entry/$today", "journal", "Went through")
        go("life/note/loose", "note-delete", "Books people told me about"); tap("Note menu"); press("Delete note"); seen("recycle bin"); rule.onAllNodesWithText("Delete", substring = false).onLast().performClick(); until("it is in the bin") { notes().none { it.id == "loose" } }; rule.waitForIdle(); Thread.sleep(300); assertTrue("and stays there", notes().none { it.id == "loose" })
    }
}
