package app.focusproject.api

import app.focusproject.BuildConfig
import app.focusproject.FocusApp
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * A small HTTP server on the phone that lets an AI read and control the app.
 *
 *   GET  /                      what this is (no data)
 *   GET  /v1/health             liveness
 *   GET  /v1/openapi.json       OpenAPI 3 description of every action (for tools such as GPT actions)
 *   GET  /v1/actions            the action catalogue with JSON schemas
 *   POST /v1/actions/{name}     run an action; body is a JSON object of arguments
 *   POST /mcp                   Model Context Protocol (streamable HTTP, JSON responses)
 *
 * Every request except the first three needs "Authorization: Bearer <token>" (or ?token=).
 * By default it listens on this phone only (127.0.0.1); the Wi-Fi option opens it to the local network.
 */
class ApiServer(private val app: FocusApp) {
    private val actions = Actions(app)
    private val json = Json { prettyPrint = false; encodeDefaults = true }
    @Volatile private var server: ServerSocket? = null
    private var pool = Executors.newFixedThreadPool(4)

    val running get() = server?.isClosed == false

    @Synchronized
    fun start(port: Int, lan: Boolean) {
        stop()
        if (pool.isShutdown) pool = Executors.newFixedThreadPool(4)
        val s = ServerSocket()
        s.reuseAddress = true
        s.bind(InetSocketAddress(if (lan) InetAddress.getByName("0.0.0.0") else InetAddress.getLoopbackAddress(), port))
        server = s
        Thread({
            while (!s.isClosed) {
                val c = runCatching { s.accept() }.getOrNull() ?: break
                pool.execute { runCatching { handle(c) }; runCatching { c.close() } }
            }
        }, "focus-api").apply { isDaemon = true }.start()
    }

    @Synchronized
    fun stop() {
        runCatching { server?.close() }
        server = null
    }

    // ------------------------------------------------------------------ HTTP

    private class Request(val method: String, val path: String, val query: Map<String, String>, val headers: Map<String, String>, val body: ByteArray)

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(b.toChar())
            if (sb.length > 16_384) throw IllegalStateException("Header too long")
        }
    }

    private fun read(socket: Socket): Request? {
        socket.soTimeout = 15_000
        val input = BufferedInputStream(socket.getInputStream())
        val line = readLine(input) ?: return null
        val parts = line.split(' ')
        if (parts.size < 2) return null
        val headers = HashMap<String, String>()
        while (true) {
            val h = readLine(input) ?: break
            if (h.isEmpty()) break
            val i = h.indexOf(':')
            if (i > 0) headers[h.substring(0, i).trim().lowercase()] = h.substring(i + 1).trim()
        }
        val len = headers["content-length"]?.toIntOrNull() ?: 0
        require(len <= 4_000_000) { "Body too large" }
        val body = ByteArray(len)
        var off = 0
        while (off < len) { val n = input.read(body, off, len - off); if (n < 0) break; off += n }
        val target = parts[1]
        val path = target.substringBefore('?')
        val query = target.substringAfter('?', "").split('&').filter { it.contains('=') }.associate {
            URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8")
        }
        return Request(parts[0].uppercase(), path, query, headers, body)
    }

    private fun respond(socket: Socket, status: Int, body: String, type: String = "application/json", extra: Map<String, String> = emptyMap()) {
        val bytes = body.toByteArray()
        val reason = mapOf(200 to "OK", 202 to "Accepted", 204 to "No Content", 400 to "Bad Request", 401 to "Unauthorized",
            403 to "Forbidden", 404 to "Not Found", 405 to "Method Not Allowed", 500 to "Internal Server Error")[status] ?: "OK"
        val head = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: $type; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Headers: Authorization, Content-Type, Mcp-Session-Id, Mcp-Protocol-Version\r\n")
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            extra.forEach { (k, v) -> append("$k: $v\r\n") }
            append("\r\n")
        }
        socket.getOutputStream().apply { write(head.toByteArray()); write(bytes); flush() }
    }

    private fun authorised(r: Request): Boolean {
        val given = r.headers["authorization"]?.removePrefix("Bearer ")?.trim() ?: r.query["token"] ?: return false
        return MessageDigest.isEqual(given.toByteArray(), app.prefs.apiToken.toByteArray())
    }

    private fun error(msg: String) = buildJsonObject { put("ok", false); put("error", msg) }.toString()

    private fun handle(socket: Socket) {
        val r = runCatching { read(socket) }.getOrElse { respond(socket, 400, error(it.message ?: "Bad request")); return } ?: return
        if (r.method == "OPTIONS") return respond(socket, 204, "")
        when {
            r.path == "/" && r.method == "GET" -> respond(socket, 200, buildJsonObject {
                put("name", "Focus"); put("version", BuildConfig.VERSION_NAME)
                put("about", "Local API of the Focus app. Send Authorization: Bearer <token> from the app's Settings.")
                putJsonArray("endpoints") { listOf("GET /v1/health", "GET /v1/openapi.json", "GET /v1/actions", "POST /v1/actions/{name}", "POST /mcp").forEach { add(JsonPrimitive(it)) } }
            }.toString())
            r.path == "/v1/health" -> respond(socket, 200, buildJsonObject { put("ok", true) }.toString())
            r.path == "/v1/openapi.json" -> respond(socket, 200, openApi(r.headers["host"]).toString())
            !authorised(r) -> respond(socket, 401, error("Missing or wrong token. Copy it from Settings, AI access."), extra = mapOf("WWW-Authenticate" to "Bearer"))
            r.path == "/v1/actions" && r.method == "GET" -> respond(socket, 200, buildJsonArray {
                actions.allowed().forEach { a -> add(buildJsonObject { put("name", a.name); put("description", a.description); put("changes_data", a.write); put("parameters", a.schema()) }) }
            }.toString())
            r.path.startsWith("/v1/actions/") && r.method == "POST" -> {
                val name = r.path.removePrefix("/v1/actions/")
                val args = if (r.body.isEmpty()) JsonObject(emptyMap()) else runCatching { json.parseToJsonElement(String(r.body)).jsonObject }
                    .getOrElse { return respond(socket, 400, error("Body must be a JSON object")) }
                runCatching { runBlocking { actions.call(name, args) } }.fold(
                    { respond(socket, 200, buildJsonObject { put("ok", true); put("result", it) }.toString()) },
                    { e -> respond(socket, when (e) { is NoSuchElementException -> 404; is SecurityException -> 403; is IllegalArgumentException, is IllegalStateException -> 400; else -> 500 }, error(e.message ?: e.javaClass.simpleName)) },
                )
            }
            r.path == "/mcp" && r.method == "POST" -> mcp(socket, r)
            r.path == "/mcp" -> respond(socket, 405, error("Use POST for MCP"), extra = mapOf("Allow" to "POST"))
            else -> respond(socket, 404, error("Not found"))
        }
    }

    // ------------------------------------------------------------------ MCP

    private val protocolVersions = listOf("2025-06-18", "2025-03-26", "2024-11-05")

    private fun mcp(socket: Socket, r: Request) {
        val msg = runCatching { json.parseToJsonElement(String(r.body)) }.getOrElse {
            return respond(socket, 400, rpcError(JsonNull, -32700, "Parse error").toString())
        }
        if (msg is JsonArray) {
            val replies = msg.mapNotNull { rpc(it.jsonObject) }
            return if (replies.isEmpty()) respond(socket, 202, "") else respond(socket, 200, JsonArray(replies).toString())
        }
        val reply = rpc(msg.jsonObject) ?: return respond(socket, 202, "")
        respond(socket, 200, reply.toString())
    }

    private fun rpcError(id: JsonElement, code: Int, message: String) = buildJsonObject {
        put("jsonrpc", "2.0"); put("id", id); putJsonObject("error") { put("code", code); put("message", message) }
    }

    private fun rpcResult(id: JsonElement, result: JsonElement) = buildJsonObject { put("jsonrpc", "2.0"); put("id", id); put("result", result) }

    /** Handles one JSON-RPC message; notifications return null. */
    private fun rpc(m: JsonObject): JsonObject? {
        val id = m["id"] ?: return null
        val params = (m["params"] as? JsonObject) ?: JsonObject(emptyMap())
        return when (m["method"]?.jsonPrimitive?.contentOrNull) {
            "initialize" -> {
                val asked = params["protocolVersion"]?.jsonPrimitive?.contentOrNull
                rpcResult(id, buildJsonObject {
                    put("protocolVersion", if (asked in protocolVersions) asked else protocolVersions.first())
                    putJsonObject("capabilities") { putJsonObject("tools") { put("listChanged", false) } }
                    putJsonObject("serverInfo") { put("name", "focus"); put("title", "Focus study tracker"); put("version", BuildConfig.VERSION_NAME) }
                    put("instructions", "Focus is a study tracker with several projects; the ACTIVE project is the one shown in the app. Call get_overview first. Hierarchy: Project > Phase > Habit > Task > Session > Segment. " +
                        "Times are epoch milliseconds. Use get_stats for analysis and query_sql for anything else (read-only). Every change you make is logged with source 'ai'.")
                })
            }
            "ping" -> rpcResult(id, JsonObject(emptyMap()))
            "tools/list" -> rpcResult(id, buildJsonObject {
                putJsonArray("tools") {
                    actions.allowed().forEach { a ->
                        add(buildJsonObject {
                            put("name", a.name); put("description", a.description); put("inputSchema", a.schema())
                            putJsonObject("annotations") { put("readOnlyHint", !a.write); put("destructiveHint", a.name.startsWith("delete")) }
                        })
                    }
                }
            })
            "tools/call" -> {
                val name = params["name"]?.jsonPrimitive?.contentOrNull ?: return rpcError(id, -32602, "Missing tool name")
                val args = (params["arguments"] as? JsonObject) ?: JsonObject(emptyMap())
                runCatching { runBlocking { actions.call(name, args) } }.fold(
                    { res -> rpcResult(id, buildJsonObject {
                        putJsonArray("content") { add(buildJsonObject { put("type", "text"); put("text", res.toString()) }) }
                        if (res is JsonObject) put("structuredContent", res)
                        put("isError", false)
                    }) },
                    { e -> if (e is NoSuchElementException) rpcError(id, -32602, e.message ?: "Unknown tool") else rpcResult(id, buildJsonObject {
                        putJsonArray("content") { add(buildJsonObject { put("type", "text"); put("text", "Error: ${e.message ?: e.javaClass.simpleName}") }) }
                        put("isError", true)
                    }) },
                )
            }
            "resources/list" -> rpcResult(id, buildJsonObject { putJsonArray("resources") {} })
            "prompts/list" -> rpcResult(id, buildJsonObject { putJsonArray("prompts") {} })
            else -> rpcError(id, -32601, "Method not found")
        }
    }

    // ------------------------------------------------------------------ OpenAPI

    private fun openApi(host: String?): JsonObject = buildJsonObject {
        put("openapi", "3.1.0")
        putJsonObject("info") { put("title", "Focus"); put("version", BuildConfig.VERSION_NAME); put("description", "Read and control the Focus study tracker. Call get_overview first.") }
        putJsonArray("servers") { add(buildJsonObject { put("url", "http://${host ?: "127.0.0.1:${app.prefs.apiPort}"}") }) }
        putJsonObject("components") {
            putJsonObject("securitySchemes") { putJsonObject("bearer") { put("type", "http"); put("scheme", "bearer") } }
        }
        putJsonArray("security") { add(buildJsonObject { putJsonArray("bearer") {} }) }
        putJsonObject("paths") {
            actions.allowed().forEach { a ->
                putJsonObject("/v1/actions/${a.name}") {
                    putJsonObject("post") {
                        put("operationId", a.name); put("summary", a.description.take(300))
                        putJsonObject("requestBody") { put("required", a.params.any { it.required }); putJsonObject("content") { putJsonObject("application/json") { put("schema", a.schema()) } } }
                        putJsonObject("responses") { putJsonObject("200") { put("description", "Result as JSON: {ok, result}") } }
                    }
                }
            }
        }
    }
}
