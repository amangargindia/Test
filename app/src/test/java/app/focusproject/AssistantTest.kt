package app.focusproject

import androidx.test.core.app.ApplicationProvider
import app.focusproject.ai.Assistant
import app.focusproject.ai.AssistantMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.ServerSocket
import kotlin.concurrent.thread
import java.util.concurrent.ConcurrentLinkedQueue

/** Runs the assistant against a scripted fake AI service: tool calls, logging, modes, memory and the request shape. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AssistantTest {
    private val app get() = ApplicationProvider.getApplicationContext<FocusApp>()
    private lateinit var server: ServerSocket
    private val replies = ConcurrentLinkedQueue<String>()
    private val requests = ConcurrentLinkedQueue<JsonObject>()
    private lateinit var assistant: Assistant

    @Before fun setUp() {
        server = ServerSocket(0)
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                sock.use { so ->
                    val inp = so.getInputStream().buffered()
                    fun line(): String { val b = StringBuilder(); while (true) { val c = inp.read(); if (c < 0 || c == '\n'.code) break; if (c != '\r'.code) b.append(c.toChar()) }; return b.toString() }
                    var len = 0
                    while (true) { val l = line(); if (l.isEmpty()) break; if (l.lowercase().startsWith("content-length:")) len = l.substringAfter(':').trim().toInt() }
                    val buf = ByteArray(len); var r = 0; while (r < len) { val n = inp.read(buf, r, len - r); if (n < 0) break; r += n }
                    requests += Json.parseToJsonElement(String(buf)).jsonObject
                    val body = (replies.poll() ?: answer("Done.")).toByteArray()
                    so.getOutputStream().apply {
                        write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(body); flush()
                    }
                }
            }
        }
        assistant = Assistant(app)
        assistant.settings.baseUrl = "http://127.0.0.1:${server.localPort}/v1"
        assistant.settings.model = "test-model"
        assistant.settings.key = "test-key"
        assistant.prefs.mode = AssistantMode.ACT
        assistant.prefs.memories = emptyList()
    }

    @After fun tearDown() = server.close()

    private fun answer(text: String) = """{"choices":[{"message":{"role":"assistant","content":${Json.encodeToString(kotlinx.serialization.json.JsonPrimitive(text))}}}]}"""
    private fun call(id: String, name: String, args: String) =
        """{"choices":[{"message":{"role":"assistant","content":null,"tool_calls":[{"id":"$id","type":"function","function":{"name":"$name","arguments":${Json.encodeToString(kotlinx.serialization.json.JsonPrimitive(args))}},"extra_content":{"google":{"thought_signature":"sig-$id"}}}]}}]}"""

    @Test fun createsThingsThroughToolsAndLogsEverything() = runBlocking {
        replies += call("c1", "create_project", """{"name":"Board exams"}""")
        replies += call("c2", "query_sql", """{"sql":"SELECT COUNT(*) AS n FROM projects"}""")
        replies += call("c3", "remember", """{"text":"Board exams start on 1 March"}""")
        replies += answer("Created your project.")
        val out = assistant.send("chat1", emptyList(), "Make a project for my board exams")
        assertEquals("Created your project.", out.last()["content"]!!.jsonPrimitive.content)
        assertTrue(app.repo.dao.allProjects().any { it.name == "Board exams" })

        val log = app.repo.dao.assistantActionsAfter(0, 100).filter { it.chatId == "chat1" }
        assertEquals(listOf("create_project", "query_sql", "remember"), log.map { it.tool })
        assertTrue(log[0].write && log[0].ok); assertFalse(log[1].write)
        assertTrue(app.repo.dao.eventsAfter(0, 1000).any { it.source == "ai" && it.command == "createProject" })
        assertEquals("Board exams start on 1 March", assistant.prefs.memories.single().text)
        assertEquals("Make a project for my board exams", app.repo.dao.assistantChat("chat1")!!.title)

        // The request shape: system prompt first, tools without additionalProperties, thought signatures echoed back.
        val first = requests.first()
        val sys = first["messages"]!!.jsonArray[0].jsonObject
        assertEquals("system", sys["role"]!!.jsonPrimitive.content)
        assertTrue(sys["content"]!!.jsonPrimitive.content.contains("query_sql"))
        assertFalse(first["tools"].toString().contains("additionalProperties"))
        assertFalse(first["tools"].toString().contains("sync_push"))
        val last = requests.last()
        assertTrue(last.toString().contains("sig-c1"))
        assertTrue(last["messages"]!!.jsonArray.any { it.jsonObject["role"]!!.jsonPrimitive.content == "tool" && it.jsonObject["tool_call_id"]!!.jsonPrimitive.content == "c2" })
        // The memory reaches the next system prompt.
        assertTrue(assistant.systemPrompt().contains("1 March"))
    }

    @Test fun errorsGoBackToTheModel() = runBlocking {
        replies += call("e1", "query_sql", """{"sql":"DELETE FROM tasks"}""")
        replies += answer("That is not allowed.")
        assistant.send("chat2", emptyList(), "Delete all tasks with SQL")
        val toolMsg = requests.last()["messages"]!!.jsonArray.last().jsonObject
        assertTrue(toolMsg["content"]!!.jsonPrimitive.content.contains("\"ok\":false"))
        assertFalse(app.repo.dao.assistantActionsAfter(0, 100).single { it.chatId == "chat2" }.ok)
    }

    @Test fun askModeWaitsForTheUserAndReadModeHidesChanges() = runBlocking {
        assistant.prefs.mode = AssistantMode.ASK
        replies += call("a1", "create_project", """{"name":"Declined"}""")
        replies += answer("Okay, I did not.")
        var asked = 0
        assistant.send("chat3", emptyList(), "Make a project", approve = { _, _ -> asked++; false })
        assertEquals(1, asked)
        assertFalse(app.repo.dao.allProjects().any { it.name == "Declined" })

        assistant.prefs.mode = AssistantMode.READ
        assertFalse(assistant.tools().toString().contains("\"create_project\""))
        assertTrue(assistant.tools().toString().contains("\"query_sql\""))
        replies += call("r1", "create_project", """{"name":"Sneaky"}""")
        replies += answer("I cannot change things in read-only mode.")
        assistant.send("chat4", emptyList(), "Make a project")
        assertFalse(app.repo.dao.allProjects().any { it.name == "Sneaky" })
    }

    @Test fun kpiAndPastSessionToolsWork() = runBlocking {
        val p = app.repo.createProject("P", "", 0xFF000000, "Phase")
        val h = app.repo.createHabit(p.selectedPhaseId!!, "Maths", 0xFF33B679, "m")
        val t = app.repo.createTask(h.id, "Algebra", "", 60)
        replies += call("k1", "create_kpi", """{"name":"Pages","kind":"NUMBER","target":20,"unit":"pages","project_id":"${p.id}"}""")
        replies += answer("ok")
        assistant.send("chat5", emptyList(), "Track pages")
        val k = app.repo.dao.kpisOf(p.id).single()
        val start = java.time.LocalDateTime.now().minusHours(3).withNano(0).withSecond(0)
        replies += call("k2", "record_kpi", """{"kpi_id":"${k.id}","value":25}""")
        replies += call("k3", "log_past_session", """{"task_id":"${t.id}","start":"$start","end":"${start.plusMinutes(45)}","goal":"Exercises"}""")
        replies += call("k4", "list_kpis", """{"project_id":"${p.id}"}""")
        replies += answer("ok")
        assistant.send("chat5", emptyList(), "Record and log")
        assertEquals(25.0, app.repo.dao.entriesOf(k.id).single().value, 0.0)
        assertEquals(45 * 60_000L, app.repo.dao.observeSessions().first().single { it.taskId == t.id }.focusMs)
        assertTrue(app.repo.dao.assistantActionsAfter(0, 100).filter { it.chatId == "chat5" }.all { it.ok })
    }
}
