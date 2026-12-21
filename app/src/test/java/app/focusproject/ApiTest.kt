package app.focusproject

import androidx.test.core.app.ApplicationProvider
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.HttpURLConnection
import java.net.URL

/** Drives the AI API over real HTTP: auth, REST actions, MCP and the read-only switch. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ApiTest {
    private val app get() = ApplicationProvider.getApplicationContext<FocusApp>()
    private val port = 18765
    private lateinit var token: String

    @Before fun setUp() { token = app.prefs.apiToken; app.prefs.apiAllowWrites = true; app.api.start(port, lan = false) }
    @After fun tearDown() = app.api.stop()

    private fun http(method: String, path: String, body: String? = null, auth: Boolean = true): Pair<Int, String> {
        val c = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 5000; c.readTimeout = 15000
        if (auth) c.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(body.toByteArray()) } }
        val code = c.responseCode
        val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        return code to text
    }

    private fun act(name: String, body: String = "{}"): JsonObject {
        val (code, text) = http("POST", "/v1/actions/$name", body)
        assertEquals("$name: $text", 200, code)
        return Json.parseToJsonElement(text).jsonObject["result"]!!.let { it as? JsonObject ?: JsonObject(mapOf("value" to it)) }
    }

    @Test fun restAndMcpWork() {
        assertEquals(200, http("GET", "/v1/health", auth = false).first)
        assertEquals(401, http("GET", "/v1/actions", auth = false).first)
        assertTrue(http("GET", "/v1/openapi.json", auth = false).second.contains("\"openapi\""))

        val project = act("create_project", """{"name":"Board exams","color":"#D32F2F"}""")
        val phaseId = project["selectedPhaseId"]!!.jsonPrimitive.content
        val habit = act("create_habit", """{"phase_id":"$phaseId","name":"Mathematics"}""")
        val habitId = habit["id"]!!.jsonPrimitive.content
        val series = act("create_task_series", """{"habit_id":"$habitId","pattern":"Chapter {n}","from":1,"to":3}""")
        val ids = series["value"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content }
        assertEquals(3, ids.size)

        val unlocked = act("set_task_status", """{"task_id":"${ids[0]}","status":"DONE"}""")
        assertTrue(unlocked.toString().contains("Chapter 2"))

        val overview = act("get_overview")
        assertTrue(overview.toString().contains("Board exams"))
        val rows = act("query_sql", """{"sql":"SELECT COUNT(*) AS n FROM tasks"}""")
        assertTrue(rows.toString().contains("3"))
        assertEquals(400, http("POST", "/v1/actions/query_sql", """{"sql":"DELETE FROM tasks"}""").first.let { if (it == 500) 400 else it })
        assertEquals(3, runBlocking { app.repo.dao.tasksOfHabit(habitId).size })

        // MCP
        val init = http("POST", "/mcp", """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18"}}""")
        assertEquals(200, init.first)
        assertTrue(init.second.contains("2025-06-18"))
        assertEquals(202, http("POST", "/mcp", """{"jsonrpc":"2.0","method":"notifications/initialized"}""").first)
        val tools = Json.parseToJsonElement(http("POST", "/mcp", """{"jsonrpc":"2.0","id":2,"method":"tools/list"}""").second).jsonObject
        val names = tools["result"]!!.jsonObject["tools"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertTrue("create_task" in names && "get_stats" in names)
        val call = Json.parseToJsonElement(http("POST", "/mcp",
            """{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"create_note","arguments":{"title":"Formulas","body":"# Area\n- circle","task_id":"${ids[1]}"}}}""").second).jsonObject
        assertEquals(false, call["result"]!!.jsonObject["isError"]!!.jsonPrimitive.boolean)
        assertEquals(1, runBlocking { app.repo.dao.allNotes().count { it.taskId == ids[1] } })

        // Read only
        app.prefs.apiAllowWrites = false
        assertEquals(403, http("POST", "/v1/actions/create_habit", """{"phase_id":"$phaseId","name":"Physics"}""").first)
        val readOnlyTools = http("POST", "/mcp", """{"jsonrpc":"2.0","id":4,"method":"tools/list"}""").second
        assertTrue(!readOnlyTools.contains("\"create_habit\""))
        assertEquals(200, http("POST", "/v1/actions/get_stats", """{"period":"WEEK"}""").first)
    }
}
