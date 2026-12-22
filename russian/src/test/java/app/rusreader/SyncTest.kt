package app.rusreader

import app.rusreader.core.*
import app.rusreader.data.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** What reaches the cloud, what comes back, and what happens when things go wrong in between. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34])
class SyncTest {
    private lateinit var cloud: FakeCloud
    private val t0 = World.now
    private val here = java.util.concurrent.Executor { it.run() }.asCoroutineDispatcher()
    @Before fun set() { World.now = t0; androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(World.ctx); cloud = World.cloud() }
    @After fun end() { World.now = t0; Rus.put(null) }

    private fun with(key: String? = "test-key", f: suspend TestScope.(Rus) -> Unit) = runTest(UnconfinedTestDispatcher()) {
        val d = UnconfinedTestDispatcher(testScheduler); val r = World.rus(cloud, key, here, d); r.look.autoSync = false; r.start(); r.awaitReady()
        try { f(r) } finally { r.scope.coroutineContext[kotlinx.coroutines.Job]!!.cancel() }
    }
    private fun TestScope.again(key: String? = "test-key"): Rus { val d = UnconfinedTestDispatcher(testScheduler); return World.rus(cloud, key, here, d, clear = false).also { it.start() } }
    private fun box() = Outbox.of(cloud.doc("kobox"))
    private suspend fun fails(code: String, f: suspend () -> Unit): RrError { try { f() } catch (e: RrError) { assertEquals(code, e.code); return e }; fail("expected $code"); throw IllegalStateException() }

    @Test fun firstSyncBringsEverything() = with { r ->
        assertEquals(0, r.core.words.words.size)
        val got = r.syncNow()
        assertEquals(World.sheet.size, r.core.words.words.size); assertEquals(2, got.unread); assertEquals(setOf("s-letter", "s-sea", "s-cat"), got.fresh.toSet())
        assertTrue(r.shelf.value.getValue("s-cat").done.isNotEmpty())
        assertEquals("nothing was changed, so nothing is written", 0, cloud.calls.count { it.startsWith("put") })
    }

    @Test fun onlyChangesTravel() = with { r ->
        r.syncNow(); r.change { setStatus("тёплый".let(Ru::norm), Status.KNOWN) }; r.change { review("письмо", Grade.GOOD) }
        assertEquals(2, r.unsent); cloud.calls.clear()
        val got = r.syncNow()
        assertEquals(2, got.sent); assertEquals(0, r.unsent); assertEquals(listOf("s", "v"), box().map { it.kind })
        assertEquals("still laid over the old word list", 2, r.core.pending); assertEquals(Status.KNOWN, r.core.status(Ru.norm("тёплый")))
        cloud.calls.clear(); r.syncNow(); assertEquals(0, cloud.calls.count { it.startsWith("put") })
        assertTrue("the phone never writes the word list or the stories", cloud.calls.none { it == "put data" || it == "put reader" })
    }

    @Test fun otherDevicesEventsStay() = with { r ->
        cloud.put("kobox", jsonOf("v" to 1, "ev" to listOf(jsonOf("id" to "kindle-1", "at" to "2026-12-22T09:00:00.000Z", "k" to "s", "l" to "свет", "to" to "known", "m" to "light", "extra" to "kept"))))
        r.syncNow(); assertEquals(Status.KNOWN, r.core.status("свет"))
        r.change { review("письмо", Grade.GOOD) }; r.syncNow()
        assertEquals(2, box().size); assertEquals("kept", box().first { it.id == "kindle-1" }.s("extra"))
    }

    @Test fun someoneElseWritesFirst() = with { r ->
        r.syncNow(); r.change { review("письмо", Grade.GOOD) }; cloud.conflicts = 3; r.syncNow(); assertEquals(1, box().size)
        r.change { review("вопрос", Grade.GOOD) }; cloud.conflicts = 9
        assertEquals("outbox", fails("RR-SYNC-409") { r.syncNow() }.step); cloud.conflicts = 0
        assertEquals("nothing is lost", 1, r.unsent); r.syncNow(); assertEquals(2, box().size)
    }

    @Test fun tapsDuringASyncStay() = with { r ->
        r.syncNow(); r.change { review("письмо", Grade.GOOD) }
        var once = true
        cloud.during = { if (it == "put kobox" && once) { once = false; r.change { review("вопрос", Grade.KNOW) }; assertFalse("already on its way", r.canUndo(r.core.events.first())); assertFalse(r.undo(r.core.events.first())); assertTrue(r.canUndo(r.core.events.last())) } }
        r.syncNow(); cloud.during = null
        assertEquals(1, box().size); assertEquals(2, r.core.events.size); assertEquals(1, r.unsent)
        r.syncNow(); assertEquals(2, box().size)
    }

    @Test fun undoBeforeAndAfterSending() = with { r ->
        r.syncNow(); val e = r.change { setStatus("свет", Status.KNOWN) }!!
        assertTrue(r.undo(e)); assertNotEquals(Status.KNOWN, r.core.status("свет")); r.syncNow(); assertEquals(0, box().size)
        val f = r.change { setStatus("свет", Status.KNOWN) }!!; r.syncNow(); assertFalse(r.undo(f)); assertEquals(Status.KNOWN, r.core.status("свет"))
    }

    @Test fun offlineKeepsEverything() = with { r ->
        r.syncNow(); cloud.offline = true; r.change { review("письмо", Grade.GOOD) }; r.finished("s-sea"); r.setTags("s-sea", listOf("Море", "#Поезд"))
        fails("RR-NET-01") { r.syncNow() }; assertEquals(3, r.unsent)
        val s = again(); s.awaitReady()
        assertEquals("after a restart", 3, s.core.events.size); assertEquals(listOf("море", "поезд"), s.core.tags("s-sea")); assertNotNull(s.core.isDone("s-sea"))
        cloud.offline = false; s.syncNow(); assertEquals(3, box().size)
    }

    @Test fun aRestartKnowsWhatStillHasToGo() = with { r ->
        r.syncNow(); r.change { review("письмо", Grade.GOOD) }; r.syncNow(); r.change { review("вопрос", Grade.GOOD) }; assertEquals(1, r.unsent)
        val s = again(); s.start(); s.awaitReady()
        assertEquals("one of the two had arrived", 1, s.unsent); assertEquals(2, s.core.events.size)
        s.syncNow(); assertEquals(0, s.unsent); val t = again(); t.start(); t.awaitReady(); assertEquals(0, t.unsent)
    }

    @Test fun halfASyncStillShowsWhatCame() = with { r ->
        r.syncNow(); assertEquals(5, r.core.needed)
        cloud.put("data", World.data(need = 7)); cloud.during = { if (it == "get kobox") throw java.net.SocketTimeoutException("slow") }
        fails("RR-NET-02") { r.syncNow() }; assertEquals(7, r.core.needed)
        cloud.during = null; r.syncNow(); assertEquals(7, r.core.needed)
    }

    @Test fun anEmptyWordListIsNotBelieved() = with { r ->
        r.syncNow(); cloud.put("data", jsonOf("rules" to jsonOf("gradReps" to 3))); r.syncNow()
        assertEquals(World.sheet.size, r.core.words.words.size); val s = again(); s.awaitReady(); assertEquals(World.sheet.size, s.core.words.words.size)
    }

    @Test fun appliedChangesGiveWay() = with { r ->
        r.syncNow(); val e = r.change { setStatus("свет", Status.KNOWN) }!!; r.syncNow()
        // The website applied it and then the word was reset there.
        cloud.put("data", World.data(applied = listOf(e.id))); r.syncNow()
        assertEquals(0, r.core.pending); assertEquals("queued on the website", Status.LEARNING, r.core.status("свет"))
        World.now += 4 * 86_400_000L; r.syncNow(); assertEquals("old applied events are cleared away", 0, box().size)
    }

    @Test fun storiesStayWhenTheCloudLetsGo() = with { r ->
        r.syncNow(); val doc = cloud.doc("reader")!!
        cloud.put("reader", JsonObject(doc + ("stories" to JsonArray(doc["stories"].arr!!.filter { it.obj!!["id"].str == "s-letter" })))); r.syncNow()
        assertEquals(3, r.shelf.value.size); assertEquals("Поезд к морю", r.story("s-sea")!!.title); assertEquals(3, r.allStories().size)
        val s = again(); s.awaitReady(); assertEquals("Поезд к морю", s.story("s-sea")!!.title)
    }

    @Test fun finishedElsewhere() = with { r ->
        r.syncNow(); r.shelve("s-sea") { it.copy(pos = 20) }
        cloud.put("kobox", jsonOf("v" to 1, "ev" to listOf(jsonOf("id" to "k-9", "at" to "2026-12-22T09:00:00.000Z", "k" to "d", "sid" to "s-sea")))); r.syncNow()
        assertTrue(r.shelf.value.getValue("s-sea").done.isNotEmpty()); assertEquals(0, r.shelf.value.getValue("s-sea").pos); assertEquals("s-letter", r.next()!!.id)
    }

    @Test fun aTextAddedDuringASyncStays() = with { r ->
        r.syncNow(); cloud.put("reader", cloud.doc("reader")!!); var id = ""
        cloud.during = { if (it == "get kobox") r.scope.launch { id = r.addText("Моё", "Я читаю письмо. Свет горит.") } }; r.syncNow(); cloud.during = null
        assertTrue(id in r.shelf.value); assertEquals(2, r.story(id)!!.sentences.size)
        r.removeText(id); assertFalse(id in r.shelf.value); assertNull(r.story(id))
        r.removeText("s-sea"); assertTrue("a story of Rus Reader is never removed", "s-sea" in r.shelf.value)
    }

    @Test fun ownThingsNeverLeaveThePhone() = with { r ->
        r.syncNow(); val id = r.addText("", "Секретный текст про кота."); r.finished(id); r.setTags(id, listOf("мой")); r.setNote("письмо", "my note"); r.study("nom") { it.copy(state = Study.State.DONE) }; r.syncNow()
        assertEquals(0, box().size); assertEquals(listOf("мой"), Shelf.tags(r.core, r.shelf.value.getValue(id)))
        val s = again(); s.awaitReady(); assertEquals("my note", s.notes.value["письмо"]); assertEquals(Study.State.DONE, s.studies.value["nom"]!!.state); assertTrue(s.shelf.value.getValue(id).done.isNotEmpty())
    }

    @Test fun damagedFilesArePutAside() = with { r ->
        r.syncNow(); r.change { review("письмо", Grade.GOOD) }
        File(r.box.cloud, "data.json").writeText("{\"content\": {broken"); File(r.box.keep, "shelf.json").writeText("nonsense")
        val s = again(); s.awaitReady(); assertEquals("the outbox is untouched", 1, s.core.events.size); assertEquals(0, s.core.words.words.size)
        assertTrue(r.box.keep.list()!!.any { it.startsWith("shelf.json.bad") }); s.syncNow()
        assertEquals(World.sheet.size, s.core.words.words.size); assertEquals(3, s.shelf.value.size); assertEquals(1, box().size)
    }

    @Test fun unlocking() = with(key = null) { r ->
        assertTrue(r.locked.value); fails("RR-KEY-00") { r.syncNow() }
        val token = "invented-key-for-this-test-0001"; val pin = "4821"
        val vault = """{"g":"$token","k":"other"}""".toByteArray().mapIndexed { i, b -> "%02x".format(b.toInt() xor pin[i % 4].code) }.joinToString("")
        assertEquals(token, Vault.syncKey("return \"$vault\"\n", pin)); fails("RR-PIN-01") { Vault.syncKey("return \"$vault\"", "1111") }; fails("RR-PIN-03") { Vault.syncKey("<html>", pin) }
        r.useKey(token); assertFalse(r.locked.value); r.syncNow(); val s = again(null); assertEquals(token, s.syncKey)
        assertFalse("not in a file that is backed up", File(World.ctx.filesDir, "russian").walk().any { it.isFile && token in it.readText() } || File(World.ctx.applicationInfo.dataDir, "shared_prefs").walk().any { it.isFile && token in it.readText() })
        r.lock(); assertTrue(r.locked.value)
    }

    @Test fun makingAStory() = with { r ->
        r.syncNow(); val new = World.story("s-new", Triple("Новый день", "2026-12-22T18:31:00.000Z", "Утром было тихо.|It was quiet in the morning.|\"утром\" — Instrumental, time of day"), r.core, r.forms)
        val run = { state: String, more: Array<Pair<String, Any?>> -> jsonOf("found" to true, "id" to 7, "status" to state, "createdAt" to "2026-12-22T18:30:01.000Z", *more) }
        cloud.jobs = ArrayDeque(listOf(jsonOf("found" to false), jsonOf("found" to false), run("queued", arrayOf()), run("in_progress", arrayOf("progress" to jsonOf("stage" to "Checking every word", "of" to 1, "story" to 1, "attempts" to 3, "attempt" to 2, "ageSeconds" to 4))), run("completed", arrayOf("conclusion" to "success"))))
        val seen = ArrayList<String>(); val j = r.scope.launch { r.making.collect { m -> m?.stage?.let { if (seen.lastOrNull() != it.text) seen += it.text; if (it.text == "Checking every word") cloud.put("reader", cloud.doc("reader")!!.let { d -> JsonObject(d + ("stories" to JsonArray(d["stories"].arr!! + new))) }) } } }
        r.makeStory(); advanceUntilIdle(); j.cancel()
        assertEquals("s-new", r.making.value!!.ready); assertTrue(seen.toString(), seen.containsAll(listOf("Asking GitHub to start the story job", "Waiting for GitHub to start the job", "Checking every word", "Done")))
        assertEquals(1, cloud.calls.count { it == "refill" }); r.dismissMaking(); assertNull(r.making.value)
    }

    @Test fun makingFails() = with { r ->
        r.syncNow(); cloud.asked = Cloud.Asked(false, false, 403, "no"); r.makeStory(); advanceUntilIdle(); assertEquals("RR-GH-403", r.making.value!!.error!!.code)
        r.dismissMaking(); cloud.asked = Cloud.Asked(true, false, 204, ""); cloud.jobs = ArrayDeque(listOf(jsonOf("found" to false), jsonOf("found" to true, "id" to 8, "status" to "completed", "conclusion" to "failure")))
        r.makeStory(); advanceUntilIdle(); assertEquals("RR-GH-JOB", r.making.value!!.error!!.code)
        r.dismissMaking(); r.makeStory(quiet = true); advanceUntilIdle(); assertNull("a quiet one does not complain", r.making.value)
    }

    @Test fun oldStories() = with { r ->
        r.syncNow(); fun row(id: Int, title: String, at: String) = jsonOf("id" to id, "title" to title, "created_at" to at, "blocks" to listOf(jsonOf("ru" to "Анна читала [[письмо]].", "en" to "Anna was reading a letter.", "gr" to "")), "grammar_summary" to listOf("Past tense"))
        cloud.past = JsonArray(listOf(row(1, "Старая история", "2026-10-01T10:00:00Z"), row(2, "Поезд к морю", "2026-12-20T08:20:00Z"), jsonOf("id" to 3, "title" to "Empty")))
        assertEquals(1, r.pastStories()); assertEquals(0, r.pastStories())
        val s = r.story(Story.PAST + "1")!!; assertEquals("Анна читала письмо.", s.sentences[0].ru); assertEquals("письмо", r.core.lemma(s, "письмо")); assertTrue(Shelf.isDone(r.core, r.shelf.value.getValue(s.id)))
    }

    @Test fun aSyncAMinuteAfterAChange() = with { r ->
        r.syncNow(); r.look.autoSync = true; r.change { review("письмо", Grade.GOOD) }; advanceTimeBy(40_000); r.change { review("вопрос", Grade.GOOD) }; advanceTimeBy(40_000); assertEquals(0, box().size); advanceTimeBy(21_000); assertEquals(2, box().size)
    }

    @Test fun aBackupComesBackWithoutLosingAnything() = with { r ->
        r.syncNow(); val id = r.addText("Моё", "Я читаю."); r.setNote("дом", "old"); r.setNote("письмо", "from the backup"); r.read(600); r.change { review("дорога", Grade.GOOD) }; r.shelve("s-letter") { it.copy(pos = 9) }
        val copy = File(World.ctx.cacheDir, "copy").also { it.deleteRecursively(); r.box.keep.copyRecursively(it) }
        r.removeText(id); r.setNote("дом", "new"); r.setNote("письмо", ""); r.change { review("письмо", Grade.GOOD) }; r.finished("s-letter")
        copy.copyRecursively(r.box.keep, overwrite = true); r.takeBack()
        assertEquals("new", r.notes.value["дом"]); assertEquals("from the backup", r.notes.value["письмо"]); assertTrue(id in r.shelf.value); assertEquals("Моё", r.story(id)!!.title)
        assertEquals(3, r.core.events.size); assertTrue(r.shelf.value.getValue("s-letter").done.isNotEmpty()); assertEquals(600, r.days.value.values.sumOf { it.seconds })
        val s = again(); s.awaitReady(); assertEquals(3, s.core.events.size); assertEquals("new", s.notes.value["дом"])
    }

    @Test fun theLogHoldsNoSecrets() = with { r -> r.syncNow(); r.change { review("письмо", Grade.GOOD) }; r.syncNow(); assertFalse(r.log.text().contains("test-key")); assertFalse(r.log.text().contains("письмо")) }
}
