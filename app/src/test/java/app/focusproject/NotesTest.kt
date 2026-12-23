package app.focusproject

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.core.app.ApplicationProvider
import app.focusproject.data.*
import app.focusproject.life.*
import app.focusproject.ui.LiveText
import app.focusproject.ui.life.usualBook
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Notes and notebooks: how they are kept, found, linked, moved, deleted and brought back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotesTest {
    private val app get() = ApplicationProvider.getApplicationContext<FocusApp>()
    private val life get() = app.life; private val dao get() = app.db.life()
    @Before @After fun clean() { kotlin.concurrent.thread { app.db.clearAllTables() }.join(); app.prefs.noteBook = "" }

    private suspend fun book(name: String, url: String = "", color: Int = 1) = life.put(LifeItem(kind = LifeKind.NOTEBOOK, title = name, url = url, amount2 = color.toDouble()))
    private suspend fun note(title: String, body: String = "", book: String? = null, pin: Boolean = false) = life.put(LifeItem(kind = LifeKind.NOTE, title = title, body = body, ref = book, flag = pin))

    @Test fun aNoteIsMadeOnlyWithSomethingInIt() = runBlocking {
        val b = book("Work")
        assertEquals("", life.saveNoteText("n1", "", "", b.id)); assertNull("an empty page leaves nothing behind", life.note("n1"))
        assertEquals("Call Ben", life.saveNoteText("n1", "Call Ben", "", b.id)); assertEquals(b.id, life.note("n1")!!.ref); assertEquals(LifeKind.NOTE, life.note("n1")!!.kind)
        // Another page (the quick box, the assistant) added to it while it was being written.
        life.addToNote("n1", "From the assistant"); val now = life.saveNoteText("n1", "Call Ben tomorrow", "Call Ben")
        assertTrue(now, now.startsWith("Call Ben tomorrow") && "From the assistant" in now); assertEquals(now, life.note("n1")!!.body)
        // The name, the pin and the text saved at the same moment all stay.
        listOf(async { life.editNote("n1") { it.copy(title = "Phone") } }, async { life.editNote("n1") { it.copy(flag = true) } }, async { life.saveNoteText("n1", "$now!", now) }).awaitAll()
        life.note("n1")!!.let { assertEquals("Phone", it.title); assertTrue(it.flag); assertEquals("$now!", it.body); assertEquals(b.id, it.ref) }
        val at = life.note("n1")!!.updatedAt; life.editNote("n1") { it }; assertEquals("nothing changed, nothing is written", at, life.note("n1")!!.updatedAt)
    }

    @Test fun namesAndFirstLines() {
        fun n(t: String, b: String) = LifeItem(kind = LifeKind.NOTE, title = t, body = b)
        assertEquals("Trip", LifeNotes.name(n(" Trip ", "x"))); assertEquals("Milk and bread", LifeNotes.name(n("", "\n![picture](att:a.jpg)\n## Milk and **bread**\nmore")))
        assertEquals("Buy milk", LifeNotes.name(n("", "- [ ] Buy milk"))); assertEquals("Untitled note", LifeNotes.name(n("", "\n![picture](att:a.jpg)")))
        assertEquals("the line that is its name is not said twice", "\u2022 Eggs", LifeNotes.preview(n("", "Shopping\n- [x] Eggs"))); assertEquals("Ask Ben", LifeNotes.preview(n("Plan", "Ask [Ben](focus:event/1)")))
        assertEquals(1 to 3, LifeNotes.checks("- [x] a\n- [ ] b\n  - [ ] c\n- [ ] \n- d")); assertEquals(listOf("b", "c"), LifeNotes.open("- [x] a\n- [ ] b\n  - [ ] c\n- [ ] "))
        assertEquals("Q1 plan", LifeNotes.fileName(" Q1/ plan? ")); assertEquals("Untitled", LifeNotes.fileName("..."))
    }

    @Test fun notebooksAreFoundByNameAndNeverTwice() = runBlocking {
        val work = book("Work ideas")
        assertEquals("a part of the name will do for a spoken one", work.id, life.notebookNamed("work").id); assertNotEquals("but not for one named on purpose", work.id, life.notebookNamed("Work", true).id)
        assertEquals(1, List(6) { async { life.notebookNamed("Travel").id } }.awaitAll().toSet().size); assertEquals(3, LifeNotes.books(dao.liveItems()).size)
        val hues = LifeNotes.books(dao.liveItems()).map(LifeNotes::color); assertEquals("each its own colour while there are some left", hues.size, hues.toSet().size)
        app.prefs.noteBook = work.id; assertEquals(work.id, usualBook(app.prefs, dao.liveItems())); app.prefs.noteBook = "gone"; assertNull(usualBook(app.prefs, dao.liveItems()))
        app.prefs.noteBook = "LAST"; assertNull(usualBook(app.prefs, dao.liveItems())); note("x", book = work.id); assertEquals(work.id, usualBook(app.prefs, dao.liveItems()))
    }

    @Test fun orderAndSearch() {
        val b = LifeItem(id = "b", kind = LifeKind.NOTEBOOK, title = "Garden", createdAt = 1); val c = LifeItem(id = "c", kind = LifeKind.NOTEBOOK, title = "attic", createdAt = 5)
        fun n(id: String, t: String, body: String, made: Long, ref: String? = null, pin: Boolean = false) = LifeItem(id = id, kind = LifeKind.NOTE, title = t, body = body, createdAt = made, updatedAt = 100 - made, ref = ref, flag = pin)
        val l = listOf(n("1", "Roses", "Water them", 1, "b"), n("2", "apples", "Prune in winter, water less", 2, "gone"), n("3", "", "Water the roses", 3, "b", true))
        assertEquals(listOf("3", "1", "2"), LifeNotes.sort(l, "CHANGED").map { it.id }); assertEquals(listOf("3", "2", "1"), LifeNotes.sort(l, "CREATED", false).map { it.id }); assertEquals(listOf("2", "1", "3"), LifeNotes.sort(l, "NAME", false).map { it.id })
        assertEquals("in the name first", listOf("1", "3"), LifeNotes.find(l, "roses water").map { it.id }); assertEquals("the notebook's name counts", listOf("1", "3"), LifeNotes.find(l, "garden", mapOf("b" to b)).map { it.id })
        assertTrue(LifeNotes.around(l[1], "less").contains("water less"))
        val by = LifeNotes.byBook(l + b + c); assertEquals("in a notebook that is gone is in none", listOf("2"), by[null]!!.map { it.id }); assertEquals(2, by["b"]!!.size)
        assertEquals(listOf("b", "c"), LifeNotes.order(listOf(c, b), by, "USED").map { it.id }); assertEquals(listOf("c", "b"), LifeNotes.order(listOf(b, c), by, "NAME").map { it.id }); assertEquals(listOf("c", "b"), LifeNotes.order(listOf(b, c), by, "MADE").map { it.id })
    }

    @Test fun aNotebookGoesAndComesBackWithItsNotes() = runBlocking {
        val b = book("Trip"); val a = note("Hotel", book = b.id); val z = note("Food", book = b.id); val other = note("Else")
        life.deleteNotebook(b.id, true); assertEquals(listOf(other.id), dao.liveItems().map { it.id })
        app.repo.restoreItem(TrashKind.LIFE, b.id); assertEquals(setOf(a.id, z.id, other.id, b.id), dao.liveItems().map { it.id }.toSet()); assertEquals(b.id, life.note(a.id)!!.ref)
        life.deleteNotebook(b.id, false); assertNotNull("its notes stay", life.note(a.id)); assertNull(dao.liveItems().firstOrNull { it.id == b.id }); assertEquals(3, LifeNotes.byBook(dao.liveItems())[null]!!.size)
        app.repo.restoreItem(TrashKind.LIFE, b.id); assertTrue("the notebook is back", dao.liveItems().any { it.id == b.id })
        val c = book("Work"); life.moveNotes(listOf(a.id, z.id), c.id); assertEquals(2, LifeNotes.byBook(dao.liveItems())[c.id]!!.size); life.moveNotes(listOf(a.id), null); assertNull(life.note(a.id)!!.ref)
    }

    @Test fun linksLeadBothWays() = runBlocking {
        val e = life.put(LifeItem(kind = LifeKind.EVENT, title = "Dentist", day = LifeLogic.today())); val n = note("Teeth", "Before\nAsk about it, see ${LifeText.linkTo("event", e.id, "Dentist")}")
        val b = book("House", LifeText.linkTo("project", "p1", "Renovation")); val day = LifeLogic.today()
        life.addToJournal(day, "Read ${LifeText.linkTo("lifenote", n.id, "Teeth")} again"); val task = life.put(LifeItem(kind = LifeKind.TASK, title = "Call them", body = "From ${LifeText.linkTo("lifenote", n.id, "Teeth")}", tag = "NONE")); val items = dao.liveItems()
        assertEquals("the event knows its note", listOf(n.id), LifeLinks.backlinks(items, "event", e.id).map { it.id })
        val pay = MoneyTx(kind = Tx.EXPENSE, walletId = "w", amount = 40.0, day = day, note = "Paste ${LifeText.linkTo("lifenote", n.id, "Teeth")}")
        val around = LifeLinks.around(items, listOf(pay), setOf("lifenote/${n.id}")); assertEquals(setOf(LifeKind.JOURNAL, LifeKind.TASK), around.items.map { it.kind }.toSet()); assertEquals(40.0, kotlin.math.abs(around.spent), 0.0)
        assertEquals("Ask about it, see Dentist", LifeLinks.wordsAbout(n, setOf("event/${e.id}")))
        assertEquals("a project knows the notebook that belongs to it", listOf(b.id), LifeLinks.around(items, emptyList(), setOf("project/p1")).items.map { it.id }); assertEquals("Renovation", LifeNotes.belongs(b)!!.name)
        assertEquals("life/note/${n.id}", LifeLinks.route("lifenote", n.id)); assertEquals("life/notebook/${b.id}", LifeLinks.home(b)); assertTrue(LifeLinks.find(app, "tee", items, 5).any { it.kind == "lifenote" && it.id == n.id })
        assertEquals(task.id, LifeLinks.backlinks(items, "lifenote", n.id).first { it.kind == LifeKind.TASK }.id)
    }

    @Test fun searchKnowsNotesAndStaysInTheNotebook() = runBlocking {
        val b = book("Garden"); val a = note("Roses", "The red ones need water every morning", b.id); note("Roof", "Water comes in when it rains"); life.put(LifeItem(kind = LifeKind.PASSWORD, title = "water company", body = "secret"))
        val all = app.lifeIndex.search("water", 10); assertEquals(2, all.map { it.source.substringBefore('#') }.distinct().size); assertTrue(all.none { "secret" in it.text })
        assertEquals(listOf("item:${a.id}"), app.lifeIndex.search("water", 10, within = setOf(a.id)).map { it.source.substringBefore('#') }.distinct())
        assertTrue("a notebook's name leads to its notes", app.lifeIndex.search("garden", 5).any { it.source.startsWith("item:${a.id}") })
        assertTrue(app.lifeIndex.search("water", 10, kinds = setOf(LifeKind.JOURNAL)).isEmpty())
    }

    @Test fun peopleDaysAndTheAssistantKnowThem() = runBlocking {
        val ben = life.put(LifeItem(kind = LifeKind.PERSON, title = "Ben")); val n = note("Gifts", "@Ben likes tea"); note("Other", "nothing")
        assertEquals(listOf(n.id), LifePeople.page(ben, dao.liveItems(), emptyList(), emptyList(), emptyList()).written.map { it.id })
        val f = LifeFacts.load(app, LifeLogic.today(), LifeLogic.today()).first(); assertEquals(2, f.pages.size); assertTrue("Gifts" in f.text())
        life.put(ben.copy(title = "Benjamin")); assertTrue(life.note(n.id)!!.body, "@Benjamin likes tea" in life.note(n.id)!!.body)
    }

    @Test fun exportHasAFileForEach() = runBlocking {
        val b = book("Work/2026"); note("Plan", "- [ ] one", b.id); note("Plan", "two", b.id); note("", "Loose words\nmore"); val files = LifeExport.noteFiles(dao.liveItems())
        assertEquals(setOf("notes/Work 2026/Plan.md", "notes/Work 2026/Plan (2).md", "notes/Loose words.md"), files.keys); assertEquals("# Plan\n\n- [ ] one\n", files["notes/Work 2026/Plan.md"])
        assertEquals(setOf("Plan.md", "Plan (2).md"), LifeExport.noteFiles(dao.liveItems(), dao.liveItems().filter { it.ref == b.id }).keys)
        val html = NotesHtml.page("Work", listOf(LifeItem(kind = LifeKind.NOTE, title = "A <b>", body = "## Head\n- [x] **done**\n1. one\n![picture](att:a.jpg)\n![picture](att:gone.jpg)\n[Recording](rec:a.m4a)\n[Ben](focus:event/1) & more"), LifeItem(kind = LifeKind.NOTE, body = "Only words")), LifeFacts.EVENT_COLORS[0]) { if ("gone" in it) null else "data:x" }
        for (s in listOf("A &lt;b&gt;", "<h3>Head</h3>", "class=\"box on\"", "<b>done</b>", "1.", "<img src=\"data:x\">", "<b class=\"link\">Ben</b> &amp; more", "2 notes")) assertTrue("$s in\n$html", s in html)
        assertEquals(1, Regex("<img").findAll(html).count()); assertFalse("Recording" in html); assertEquals("the first line is not said twice", 1, Regex("Only words").findAll(html).count())
    }

    @Test fun aSpokenNoteFindsItsNotebook() = runBlocking {
        val b = book("Work"); val d = LifeQuick.local("note in Work: ask about the budget", dao.liveItems(), emptyList())!!; assertEquals("Note", d.label); assertEquals(b.id, d.item!!.ref); assertTrue("ask about the budget" in d.item!!.body + d.item!!.title)
        for (said in listOf("note-taking went well today", "notes from Ben arrived", "noted")) assertNotEquals(said, "Note", LifeQuick.local(said, dao.liveItems(), emptyList())?.label)
    }

    @Test fun photosOfANoteStayWithIt() = runBlocking {
        val day = LifeLogic.today(); val n = note("Wall", "![picture](att:w.jpg)"); val p = life.put(LifeItem(kind = LifeKind.PHOTO, url = "att:w.jpg", day = day, ref = n.id)); life.addToJournal(day, "Hello")
        life.moveEntry(day, day - 3, true); assertEquals("moving the day leaves it", day, dao.item(p.id)!!.day)
        life.deletePhoto(p); assertFalse("the picture leaves the text too", "w.jpg" in life.note(n.id)!!.body)
    }

    // ---- writing ----

    private fun v(t: String): TextFieldValue { val a = t.indexOf('|'); val b = t.lastIndexOf('|'); return if (a == b) TextFieldValue(t.replace("|", ""), TextRange(a)) else TextFieldValue(t.replace("|", ""), TextRange(a, b - 1)) }
    private fun s(v: TextFieldValue) = if (v.selection.collapsed) v.text.substring(0, v.selection.start) + "|" + v.text.substring(v.selection.start) else v.text.substring(0, v.selection.min) + "|" + v.text.substring(v.selection.min, v.selection.max) + "|" + v.text.substring(v.selection.max)

    @Test fun signsBeforeLines() {
        assertEquals("- [ ] |", s(LiveText.lead(v("|"), "- [ ] "))); assertEquals("a\n- [ ] mi|lk\nb", s(LiveText.lead(v("a\nmi|lk\nb"), "- [ ] "))); assertEquals("a second tap takes it off", "mi|lk", s(LiveText.lead(v("- [ ] mi|lk"), "- [ ] ")))
        assertEquals("one sign in place of another", "- [ ] mi|lk", s(LiveText.lead(v("- mi|lk"), "- [ ] "))); assertEquals("## Hea|d", s(LiveText.lead(v("- Hea|d"), "## "))); assertEquals("  - su|b", s(LiveText.lead(v("  > su|b"), "- ")))
        assertEquals("|1. a\n2. b\n\n3. c|", s(LiveText.lead(v("a|\nb\n\nc|"), "1. "))); assertEquals("|a\nb|", s(LiveText.lead(v("|- a\n- b|"), "- ")))
    }

    @Test fun boxesAreTickedInTheText() {
        val t = "Shop\n- [ ] milk\n- [x] eggs"; val at = LiveText.boxes(t)[0]; assertEquals("Shop\n- [x] milk\n- [x] eggs", LiveText.tick(t, at)); assertEquals(t, LiveText.tick(LiveText.tick(t, at), at))
        assertEquals(2, LiveText.boxes(t).size)
    }

    @Test fun nothingWrittenIsLostInBackups() = runBlocking {
        val b = book("Keep"); val n = note("Me", "too", b.id); val before = dao.liveItems().sortedBy { it.id }
        app.backup.backup("manual"); val good = app.backup.read(app.backup.listInternal().first { it.kind == "manual" }); kotlin.concurrent.thread { app.db.clearAllTables() }.join(); assertTrue(dao.liveItems().isEmpty())
        app.repo.replaceAll(good); assertEquals(before, dao.liveItems().sortedBy { it.id }); assertEquals(b.id, life.note(n.id)!!.ref)
    }
}
