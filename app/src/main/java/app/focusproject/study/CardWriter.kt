package app.focusproject.study

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A ready-made card style the user can start from and then change. */
data class CardTemplate(val name: String, val text: String)

/**
 * Settings for the AI card writer. Any service that speaks the OpenAI chat completions format
 * works (OpenAI, OpenRouter, a local server). The key lives in its own file, "secrets", which is
 * left out of every backup: Android backup, device transfer, the backup folder and Google Drive.
 */
class AiSettings(context: Context) {
    private val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val secrets = context.getSharedPreferences(SECRETS_FILE, Context.MODE_PRIVATE)

    var baseUrl: String
        get() = sp.getString("aiBaseUrl", null)?.takeIf { it.isNotBlank() } ?: DEFAULT_URL
        set(v) = sp.edit { putString("aiBaseUrl", v.trim().trimEnd('/')) }
    var model: String
        get() = sp.getString("aiModel", null)?.takeIf { it.isNotBlank() } ?: DEFAULT_MODEL
        set(v) = sp.edit { putString("aiModel", v.trim()) }
    var template: String
        get() = sp.getString("aiTemplate", null)?.takeIf { it.isNotBlank() } ?: TEMPLATES.first().text
        set(v) = sp.edit { putString("aiTemplate", v) }
    /** Use the AI writer for "make cards from that". Off falls back to the offline maker. */
    var enabled: Boolean
        get() = sp.getBoolean("aiCardsEnabled", true)
        set(v) = sp.edit { putBoolean("aiCardsEnabled", v) }
    var key: String
        get() = secrets.getString("aiKey", "") ?: ""
        set(v) = secrets.edit { putString("aiKey", v.trim()) }

    val ready get() = enabled && key.isNotBlank() && baseUrl.isNotBlank() && model.isNotBlank()

    companion object {
        const val SECRETS_FILE = "secrets"
        const val DEFAULT_URL = "https://api.openai.com/v1"
        const val DEFAULT_MODEL = "gpt-6-luna"
        val TEMPLATES = listOf(
            CardTemplate("Question, answer and examples", """
                Front: one clear question that tests a single idea. Start with What, Why, How or When where it fits.
                Back: the answer in one or two short sentences, then a blank line, then "Example:" and one concrete example.
                If a second example really helps, add it on a new line starting with "Example:".
            """.trimIndent()),
            CardTemplate("Short and sharp", """
                Front: a short question, under 12 words.
                Back: the answer in as few words as possible. No examples.
            """.trimIndent()),
            CardTemplate("Explain why", """
                Front: a "Why" or "How" question about the idea.
                Back: the answer in two or three sentences that give the reason, then a blank line and "Example:" with one example.
            """.trimIndent()),
            CardTemplate("Term and definition", """
                Front: just the term.
                Back: the definition in one sentence, then a blank line and "Example:" with one example of the term in use.
            """.trimIndent()),
        )
    }
}

/**
 * Turns messy speech into clean flashcards with a chat model. What is said can be in any order,
 * repeat itself or mix several facts; the model sorts it into cards that follow the user's
 * template. Cards come back as drafts for the user to check before anything is saved.
 */
/** The quick choices in the card editor's "Explain to AI" section. */
enum class CardKind(val label: String, val instruction: String) {
    CONCEPT("Concept", "Ask a question that checks understanding of the concept itself: what it is, why it holds or how it works. " +
        "The back gives the answer in one to three sentences."),
    EXAMPLE("Example", "Give a concrete example on the front and ask what it shows, which rule or idea it illustrates, or what " +
        "category it belongs to. The back names the idea and says briefly why the example fits."),
    PRACTICE("Practice", "Write a short practice problem that applies the idea, with specific values or a specific case, " +
        "that can be solved in a minute or two. The back gives the answer and the key steps."),
}

class CardWriter(private val settings: AiSettings) {

    /** Why the AI gave nothing, in words for the user. [code] is what the service answered with, -1 for an answer that made no sense. */
    class Failed(message: String, val code: Int = 0) : IOException(message) {
        /** The service or the model cannot do this, now or later. Being offline, slow or over a limit is not that. */
        val no get() = code in setOf(-1, 400, 403, 404, 405, 410, 415, 422, 501)
    }

    suspend fun write(speech: String, topic: String? = null): List<Draft> {
        val content = AiChat(settings).complete(systemPrompt(settings.template), userPrompt(speech, topic))
        return parseCards(content).ifEmpty { throw Failed("The AI found nothing to make a card from") }
    }

    /** One card about what the student described, in the chosen [kind]. */
    suspend fun explain(description: String, kind: CardKind, topic: String? = null): Draft {
        val content = AiChat(settings).complete(explainPrompt(kind), explainUserPrompt(description, topic))
        return parseCards(content).firstOrNull() ?: throw Failed("The AI found nothing to make a card from")
    }

    /** Like [explain], but keeps every card the AI wrote (it sometimes splits a big idea into several). */
    suspend fun explainAll(description: String, kind: CardKind, topic: String? = null, material: String? = null): List<Draft> {
        val content = AiChat(settings).complete(explainPrompt(kind), explainUserPrompt(description, topic, material))
        return parseCards(content).ifEmpty { throw Failed("The AI found nothing to make a card from") }
    }

    /** Several cards from a written note. */
    suspend fun fromNote(title: String, body: String, topic: String? = null): List<Draft> {
        val content = AiChat(settings).complete(notePrompt(settings.template), noteUserPrompt(title, body, topic))
        return parseCards(content).ifEmpty { throw Failed("The AI found nothing in this note to make a card from") }
    }

    companion object {
        /** How the AI writes maths: the app draws LaTeX in cards and notes. */
        const val MATH_RULE = "Write any mathematics in LaTeX: \$...\$ inside a sentence, \$\$...\$\$ for a formula on its own line. Plain words need no LaTeX."

        /** The longest stretch of a note sent to the AI. */
        const val NOTE_LIMIT = 12_000

        fun explainPrompt(kind: CardKind) = """
            A student tells you, in their own words and often through speech recognition, a fact, idea or skill
            they want flashcards about. Work out what they mean. Write one flashcard, unless they ask for a number of
            cards or for several things (a list, a range, "and so on"): then write that many, one idea per card, at most 15.
            When they attach material (pages), take the facts from it.
            Correct obvious speech recognition mistakes. Keep the front short and clear; keep the back focused.

            Kind of card: ${kind.label}
            ${kind.instruction}

            $MATH_RULE

            Reply with JSON only, in this shape:
            {"cards": [{"front": "...", "back": "..."}]}
        """.trimIndent()

        fun notePrompt(template: String) = """
            You turn a student's written note into flashcards. Pick the facts, definitions, rules and ideas worth
            remembering and write one card per idea, at most 15 cards. Do not invent facts that are not in the note,
            except for examples when the card style asks for them. Skip headings, to-dos and anything not worth learning.

            Card style chosen by the student:
            $template

            $MATH_RULE

            Reply with JSON only, in this shape:
            {"cards": [{"front": "...", "back": "...", "reverse": false}]}
        """.trimIndent()

        fun explainUserPrompt(description: String, topic: String?, material: String? = null) = buildString {
            if (!topic.isNullOrBlank()) append("Topic: ").append(topic.trim()).append("\n\n")
            append("What the cards are about:\n").append(description.trim().ifEmpty { "The most important facts in the attached material." })
            if (!material.isNullOrBlank()) append("\n\nAttached material:\n").append(material.trim())
        }

        fun noteUserPrompt(title: String, body: String, topic: String?) = buildString {
            if (!topic.isNullOrBlank()) append("Topic: ").append(topic.trim()).append("\n")
            if (title.isNotBlank()) append("Note title: ").append(title.trim()).append("\n")
            append("\nNote:\n").append(body.trim().take(NOTE_LIMIT))
        }

        fun systemPrompt(template: String) = """
            You turn a student's spoken notes into flashcards. The notes come from speech recognition: they may be
            out of order, repeat themselves, change their mind, contain filler words or say "question" and "answer"
            in odd places. Work out the facts the student means and write one card per idea. Correct obvious
            speech recognition mistakes. Do not invent facts that are not in the notes, except for examples
            when the card style asks for them. Skip anything that is not a fact worth learning.

            Card style chosen by the student:
            $template

            $MATH_RULE

            Reply with JSON only, in this shape:
            {"cards": [{"front": "...", "back": "...", "reverse": false}]}
            Set "reverse" to true only if the student asked for a reverse card for that idea.
        """.trimIndent()

        fun userPrompt(speech: String, topic: String?) = buildString {
            if (!topic.isNullOrBlank()) append("Topic: ").append(topic.trim()).append("\n\n")
            append("Spoken notes:\n").append(speech.trim())
        }

        /** A plain sentence for an HTTP error, with the service's own message when it sent one. */
        fun describe(code: Int, body: String): String {
            val msg = runCatching {
                val o = Json.parseToJsonElement(body).jsonObject
                ((o["error"] as? JsonObject)?.get("message") ?: o["message"] ?: o["error"])?.jsonPrimitive?.content
            }.getOrNull()?.take(200)
            val what = when (code) {
                401, 403 -> "The API key was not accepted"
                404 -> "The address or model name was not found"
                429 -> "The AI service says too many requests, or the account has no credit left"
                in 500..599 -> "The AI service had a problem ($code). Try again in a minute"
                else -> "The AI service answered with error $code"
            }
            return if (msg.isNullOrBlank()) what else "$what: $msg"
        }

        /** Reads the model's reply. Tolerates code fences, extra text around the JSON and a bare list. */
        fun parseCards(content: String): List<Draft> {
            val text = content.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val element = runCatching { Json.parseToJsonElement(text) }.getOrNull()
                ?: Regex("""\{[\s\S]*\}|\[[\s\S]*\]""").find(text)?.let { runCatching { Json.parseToJsonElement(it.value) }.getOrNull() }
                ?: return emptyList()
            val list = when (element) {
                is JsonArray -> element
                is JsonObject -> (element["cards"] ?: element["flashcards"]) as? JsonArray ?: if ("front" in element) JsonArray(listOf(element)) else null
                else -> null
            } ?: return emptyList()
            return list.mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                fun str(vararg k: String) = k.firstNotNullOfOrNull { (o[it] as? JsonPrimitive)?.contentOrNull?.trim() }.orEmpty()
                var back = str("back", "answer")
                // Some models put examples in their own field even when asked not to.
                val examples = when (val ex = o["examples"] ?: o["example"]) {
                    is JsonArray -> ex.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
                    is JsonPrimitive -> listOfNotNull(ex.contentOrNull?.trim())
                    else -> emptyList()
                }.filter { it.isNotBlank() && it !in back }
                if (examples.isNotEmpty()) back += "\n\n" + examples.joinToString("\n") { "Example: ${it.removePrefix("Example:").trim()}" }
                Draft(str("front", "question"), back, (o["reverse"] as? JsonPrimitive)?.booleanOrNull ?: false).takeIf { it.complete }
            }
        }
    }
}

/**
 * One request to an OpenAI-compatible chat completions service with the user's AI settings.
 * Returns the reply's text; errors become [CardWriter.Failed] with a message fit to show.
 */
class AiChat(private val settings: AiSettings) {
    suspend fun complete(system: String, user: String, json: Boolean = true): String = withContext(Dispatchers.IO) {
        if (settings.key.isBlank()) throw CardWriter.Failed("Add your API key in AI writer settings")
        val body = buildJsonObject {
            put("model", settings.model)
            put("messages", buildJsonArray {
                add(buildJsonObject { put("role", "system"); put("content", system) })
                add(buildJsonObject { put("role", "user"); put("content", user) })
            })
            if (json) put("response_format", buildJsonObject { put("type", "json_object") })
        }
        val reply = post("${settings.baseUrl.trimEnd('/')}/chat/completions", body.toString())
        runCatching {
            Json.parseToJsonElement(reply).jsonObject["choices"]!!.jsonArray[0].jsonObject["message"]!!.jsonObject["content"]!!.jsonPrimitive.content
        }.getOrElse { throw CardWriter.Failed("The AI service sent an answer the app could not read") }
    }

    private fun post(url: String, json: String): String {
        val c = try { URL(url).openConnection() as HttpURLConnection } catch (e: Exception) { throw CardWriter.Failed("The address is not valid: $url") }
        c.requestMethod = "POST"
        c.connectTimeout = 20_000
        c.readTimeout = 120_000
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("Authorization", "Bearer ${settings.key}")
        try {
            c.outputStream.use { it.write(json.toByteArray()) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw CardWriter.Failed(CardWriter.describe(code, text))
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
