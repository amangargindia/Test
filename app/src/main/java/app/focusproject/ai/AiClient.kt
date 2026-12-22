package app.focusproject.ai

import app.focusproject.study.AiSettings
import app.focusproject.study.CardWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A service whose free or paid key works with the assistant (all speak the OpenAI chat format). */
data class AiProvider(
    val name: String,
    val baseUrl: String,
    val model: String,
    val keyPage: String,
    val free: Boolean,
    val steps: String,
    /** Model for meaning-based note search; empty when the service has none. */
    val embedModel: String = "",
)

object AiProviders {
    val GEMINI = AiProvider(
        "Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-2.5-flash",
        "https://aistudio.google.com/apikey", true, embedModel = "gemini-embedding-001", steps =
        "Free with any Google account, no card needed. Open the page, sign in, tap \"Create API key\", copy it and paste it here. " +
            "On the free tier Google may use what you send to improve its products, and there is a daily limit (plenty for a study day).",
    )
    val GROQ = AiProvider(
        "Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile",
        "https://console.groq.com/keys", true,
        "Free account, very fast. Sign up, open API Keys, tap \"Create API Key\", copy and paste it here.",
    )
    val OPENROUTER = AiProvider(
        "OpenRouter", "https://openrouter.ai/api/v1", "meta-llama/llama-3.3-70b-instruct:free",
        "https://openrouter.ai/keys", true, embedModel = "openai/text-embedding-3-small", steps =
        "One key for many models; models whose name ends in \":free\" cost nothing (with a daily limit). Sign up, create a key, paste it here, then use \"Load models\" to pick one.",
    )
    val OPENAI = AiProvider(
        "OpenAI", AiSettings.DEFAULT_URL, AiSettings.DEFAULT_MODEL,
        "https://platform.openai.com/api-keys", false, embedModel = "text-embedding-3-small", steps =
        "Paid: needs credit on the account. Create a key on the page and paste it here.",
    )
    val all = listOf(GEMINI, GROQ, OPENROUTER, OPENAI)

    fun of(baseUrl: String) = all.firstOrNull { baseUrl.trimEnd('/').equals(it.baseUrl, ignoreCase = true) }
}

/** Chat completions with tools, and the model list, on any OpenAI-compatible service. */
class AiClient(private val settings: AiSettings) {
    companion object {
        /** Service and model pairs that refused tools with reasoning on; remembered while the app runs. */
        private val noReasoningModels = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    }

    /** Sends [messages] (system prompt first) with [tools]; returns the reply message object. */
    suspend fun chat(messages: JsonArray, tools: JsonArray?): JsonObject = withContext(Dispatchers.IO) {
        if (settings.key.isBlank()) throw CardWriter.Failed("No AI key yet. Add one to use the assistant.")
        fun body(noReasoning: Boolean) = buildJsonObject {
            put("model", settings.model)
            put("messages", messages)
            if (tools != null && tools.isNotEmpty()) { put("tools", tools); put("tool_choice", "auto") }
            if (noReasoning) put("reasoning_effort", "none")
        }.toString()
        val key = settings.baseUrl + "|" + settings.model
        val reply = try {
            request("POST", "/chat/completions", body(key in noReasoningModels))
        } catch (e: CardWriter.Failed) {
            // Some reasoning models (OpenAI) take tools on this endpoint only with reasoning turned off.
            if (key in noReasoningModels || e.message?.contains("reasoning_effort") != true) throw e
            noReasoningModels += key
            request("POST", "/chat/completions", body(true))
        }
        runCatching { Json.parseToJsonElement(reply).jsonObject["choices"]!!.jsonArray[0].jsonObject["message"]!!.jsonObject }
            .getOrElse { throw CardWriter.Failed("The AI service sent an answer the app could not read") }
    }

    /** Meaning vectors for [texts] from the service's embeddings endpoint, in the same order. */
    suspend fun embed(texts: List<String>, model: String): List<FloatArray> = withContext(Dispatchers.IO) {
        if (settings.key.isBlank()) throw CardWriter.Failed("No AI key yet")
        val body = buildJsonObject {
            put("model", model)
            put("input", kotlinx.serialization.json.JsonArray(texts.map { kotlinx.serialization.json.JsonPrimitive(it) }))
        }
        val text = request("POST", "/embeddings", body.toString())
        runCatching {
            val data = Json.parseToJsonElement(text).jsonObject["data"]!!.jsonArray.map { it.jsonObject }
            data.sortedBy { it["index"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0 }
                .map { o -> o["embedding"]!!.jsonArray.let { a -> FloatArray(a.size) { i -> a[i].jsonPrimitive.content.toFloat() } } }
        }.getOrElse { throw CardWriter.Failed("The AI service sent embeddings the app could not read", -1) }
            .also { if (it.size != texts.size) throw CardWriter.Failed("The AI service sent the wrong number of embeddings", -1) }
    }

    /** Model ids the key can use. */
    suspend fun models(): List<String> = withContext(Dispatchers.IO) {
        val text = request("GET", "/models", null)
        runCatching {
            Json.parseToJsonElement(text).jsonObject["data"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content.removePrefix("models/") }.sorted()
        }.getOrElse { throw CardWriter.Failed("The AI service sent a model list the app could not read") }
    }

    private fun request(method: String, path: String, json: String?): String {
        val url = settings.baseUrl.trimEnd('/') + path
        val c = try { URL(url).openConnection() as HttpURLConnection } catch (e: Exception) { throw CardWriter.Failed("The address is not valid: $url") }
        c.requestMethod = method
        c.connectTimeout = 20_000
        c.readTimeout = 180_000
        c.setRequestProperty("Authorization", "Bearer ${settings.key}")
        c.setRequestProperty("Content-Type", "application/json")
        try {
            if (json != null) { c.doOutput = true; c.outputStream.use { it.write(json.toByteArray()) } }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw CardWriter.Failed(CardWriter.describe(code, text), code)
            return text
        } catch (e: CardWriter.Failed) {
            throw e
        } catch (e: java.net.UnknownHostException) {
            throw CardWriter.Failed("No internet connection, or the address is wrong")
        } catch (e: java.net.SocketTimeoutException) {
            throw CardWriter.Failed("The AI service took too long to answer")
        } catch (e: IOException) {
            throw CardWriter.Failed("Could not reach the AI service: ${e.message ?: "network error"}")
        } finally {
            c.disconnect()
        }
    }
}
