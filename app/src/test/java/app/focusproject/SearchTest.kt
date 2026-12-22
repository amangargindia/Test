package app.focusproject

import androidx.test.core.app.ApplicationProvider
import app.focusproject.ai.AssistantPrefs
import app.focusproject.ai.Embeddings
import app.focusproject.ai.NoteIndex
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.Note
import app.focusproject.life.LifeIndex
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifePlan
import app.focusproject.study.AiSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.ServerSocket
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.thread

/** Search by meaning against a fake AI service: what it is asked, what is kept, and what makes it stop. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SearchTest {
    private val app get() = ApplicationProvider.getApplicationContext<FocusApp>()
    private lateinit var server: ServerSocket
    /** The texts of every request, and the codes to answer the next ones with. */
    private val asked = ConcurrentLinkedQueue<List<String>>(); private val codes = ConcurrentLinkedQueue<Int>()
    @Volatile private var slow = 0L; @Volatile private var size = 1536

    /** Words that mean the same get the same place in the vector. */
    private val sense = listOf(listOf("beach", "sea", "seaside", "shore", "waves"), listOf("rent", "landlord", "flat"), listOf("doctor", "dentist", "clinic"), listOf("cell", "biology", "leaf"))
    private fun vector(text: String): String { val low = text.lowercase(); val v = FloatArray(size) { if (it < sense.size && sense[it].any { w -> w in low }) 0.9f else if (it == 9) 0.05f else 0f }; return v.joinToString(",", "[", "]") }

    @Before fun start() {
        runBlocking(Dispatchers.IO) { app.db.clearAllTables() }
        server = ServerSocket(0)
        thread(isDaemon = true) { while (!server.isClosed) { val so = runCatching { server.accept() }.getOrNull() ?: break; thread(isDaemon = true) { runCatching { so.use {
            val inp = so.getInputStream().buffered()
            fun line(): String { val b = StringBuilder(); while (true) { val c = inp.read(); if (c < 0 || c == '\n'.code) break; if (c != '\r'.code) b.append(c.toChar()) }; return b.toString() }
            line(); var len = 0
            while (true) { val l = line(); if (l.isEmpty()) break; if (l.lowercase().startsWith("content-length:")) len = l.substringAfter(':').trim().toInt() }
            val texts = Json.parseToJsonElement(String(inp.readNBytes(len))).jsonObject["input"]!!.jsonArray.map { it.jsonPrimitive.content }
            asked += texts; if (slow > 0) Thread.sleep(slow)
            val code = codes.poll() ?: 200
            val body = (if (code == 200) texts.withIndex().joinToString(",", "{\"data\":[", "]}") { (i, t) -> "{\"index\":$i,\"embedding\":${vector(t)}}" } else "{\"error\":{\"message\":\"no\"}}").toByteArray()
            so.getOutputStream().apply { write("HTTP/1.1 $code X\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(body); flush() }
        } } } } }
        AiSettings(app).apply { baseUrl = "http://127.0.0.1:${server.localPort}/v1"; key = "test-key" }
        AssistantPrefs(app).apply { embedModel = "text-embedding-3-small"; embedRefusedAt = 0; embedRefusedKey = "" }
    }
    @After fun stop() { server.close(); AiSettings(app).key = "" }

    private val today = LifeLogic.today()
    private suspend fun entry(day: Long, text: String) = app.life.put(LifeItem(kind = LifeKind.JOURNAL, day = day, body = text))

    @Test fun meaningFindsWhatWordsDoNot() = runBlocking {
        entry(today - 40, "We walked along the shore until it was dark"); entry(today - 41, "Paid the landlord, and fixed the tap"); entry(today - 42, "Nothing much, read a little")
        assertTrue(app.lifeIndex.search("seaside", range = null, meaning = false).isEmpty())
        val hits = app.lifeIndex.search("seaside", range = null)
        assertTrue(hits.first().text.contains("shore"))
        // The question again costs nothing, and neither do passages that have their vectors.
        val n = asked.size; app.lifeIndex.search("Seaside ", range = null); assertEquals(n, asked.size)
        assertEquals(0, app.lifeIndex.vectors.state().missing)
        val note = Note(projectId = "p", title = "Photosynthesis", body = "Happens in the leaf"); app.repo.dao.upsertNote(note)
        assertEquals(note.id, NoteIndex(app).search("biology").first().note.id)
    }

    @Test fun onlyARealNoStopsTheAsking() = runBlocking {
        entry(today - 1, "Waves all day")
        val v = app.lifeIndex.vectors; app.lifeIndex.update()
        // Too many requests, a fault of theirs: tried again the next time.
        codes += 429; assertEquals(0, v.fill()); codes += 503; assertEquals(0, v.fill())
        assertTrue(v.state().model)
        // Offline: the same.
        val url = AiSettings(app).baseUrl; AiSettings(app).baseUrl = "http://127.0.0.1:1/v1"; assertEquals(0, v.fill()); assertTrue(v.state().model); AiSettings(app).baseUrl = url
        // Left half way, as when another letter is typed.
        slow = 400; val job = async(Dispatchers.Default) { v.fill() }; delay(150); job.cancel(CancellationException("typed on")); job.join(); slow = 0
        assertTrue(v.state().model)
        assertEquals(1, v.fill())
        // It has no embeddings: not asked again today, and words still find everything.
        entry(today - 2, "Another day"); app.lifeIndex.update(); codes += 404; assertEquals(0, v.fill()); assertFalse(v.state().model)
        val n = asked.size; assertEquals(0, v.fill()); assertEquals(1, app.lifeIndex.search("waves", range = null).size); assertEquals(n, asked.size)
    }

    @Test fun onlyWordsThatChangedAreAskedForAgain() = runBlocking {
        val e = entry(today - 3, "# Morning\nThe sea was calm\n# Evening\nCooked rice"); app.lifeIndex.prepare()
        assertEquals(2, asked.sumOf { it.size })
        app.life.put(e.copy(body = "# Morning\nThe sea was calm\n# Evening\nCooked pasta")); app.lifeIndex.prepare()
        assertEquals(3, asked.sumOf { it.size }); assertTrue(asked.last().single().contains("pasta"))
        // A tick or a new mood that changes no passage asks for nothing.
        val n = asked.size; app.life.put(e.copy(body = "# Morning\nThe sea was calm\n# Evening\nCooked pasta", flag = true)); app.lifeIndex.prepare(); assertEquals(n, asked.size)
        app.life.delete(e.id); app.lifeIndex.prepare(); assertEquals(0, app.db.life().chunkCount())
    }

    @Test fun vectorsAreKeptSmallAndOldOnesAreMadeSmall() = runBlocking {
        entry(today - 4, "The dentist was kind"); app.lifeIndex.prepare()
        val mark = "text-embedding-3-small" + Embeddings.SMALL
        assertEquals(768, app.db.life().chunkVectors(mark, "", 9).single().vector.size)
        // As it was stored before: every number at full size.
        val full = FloatArray(1536) { if (it == 2) 0.9f else if (it == 9) 0.05f else 0f }; val id = app.db.life().chunksOf(listOf("item:" + app.life.itemsNow().single().id)).single().id
        app.db.life().setChunkVector(id, null, NoteIndex.pack(full), "text-embedding-3-small")
        val n = asked.size; app.lifeIndex.vectors.fill(); assertEquals(n, asked.size)
        val made = app.db.life().chunkVectors(mark, "", 9).single().vector
        assertEquals(768, made.size); assertEquals(1.0, Embeddings.alike(made, Embeddings.small(full, "text-embedding-3-small")), 1e-9)
        assertTrue(app.lifeIndex.search("clinic", range = null).single().text.contains("dentist"))
    }

    @Test fun smallVectorsKeepTheOrder() {
        val r = java.util.Random(5); fun v() = FloatArray(1000) { r.nextGaussian().toFloat() }
        repeat(20) { val a = v(); val b = FloatArray(1000) { i -> a[i] + r.nextGaussian().toFloat() }; val c = v()
            assertEquals(NoteIndex.cosine(a, b), Embeddings.alike(Embeddings.small(a, "x"), Embeddings.small(b, "x")), 0.01); assertTrue(Embeddings.alike(Embeddings.small(a, "x"), Embeddings.small(b, "x")) > Embeddings.alike(Embeddings.small(a, "x"), Embeddings.small(c, "x"))) }
        assertEquals(0.0, Embeddings.alike(ByteArray(3), ByteArray(3)), 0.0); assertEquals(0.0, Embeddings.alike(ByteArray(3) { 1 }, ByteArray(4) { 1 }), 0.0)
    }

    @Test fun documentsAreInPlainWords() {
        val event = LifeItem(kind = LifeKind.EVENT, title = "Lunch with [Asha](focus:person/a1)", day = today, extra = LifePlan(place = "Blue Tokai", rule = "WEEKLY").json())
        val review = LifeItem(kind = LifeKind.REVIEW, tag = "WEEK", title = "A slow week", day = today, body = """{"summary":"You rested","wins":["Slept well"]}""")
        val photos = LifeItem(kind = LifeKind.JOURNAL, day = today, body = "![](att:one.jpg)")
        val docs = LifeIndex.documents(listOf(event, review, photos), emptyList())
        docs.first { it.kind == LifeKind.EVENT }.let { assertEquals("Lunch with Asha", it.title); assertTrue(it.text.contains("Blue Tokai")); assertTrue(it.text.contains("every week")) }
        docs.first { it.kind == LifeKind.REVIEW }.let { assertTrue(it.text.contains("Slept well")); assertFalse(it.text.contains("{")) }
        assertNull(docs.firstOrNull { it.kind == LifeKind.JOURNAL })
        // The same thing has the same print; another word gives another.
        assertEquals(docs[0].stamp, LifeIndex.documents(listOf(event), emptyList())[0].stamp); assertFalse(docs[0].stamp == LifeIndex.documents(listOf(event.copy(title = "Lunch")), emptyList())[0].stamp)
    }
}
