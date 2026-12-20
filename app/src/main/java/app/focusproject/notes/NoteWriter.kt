package app.focusproject.notes

import app.focusproject.study.AiChat
import app.focusproject.study.AiSettings
import app.focusproject.study.CardWriter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/** What the AI should do with a note. */
enum class NoteAiMode(val label: String, val needsNote: Boolean, val hint: String) {
    WRITE("Write a new note", false, "What should the note cover? For example: the Krebs cycle, steps and why each matters"),
    TIDY("Tidy into study notes", true, "Anything to keep in mind (optional)"),
    SUMMARISE("Summarise", true, "How short, or what to focus on (optional)"),
    EXPAND("Explain and add examples", true, "Which parts need more (optional)"),
    ASK("Ask anything about this note", true, "For example: turn this into a table, or add a section on exceptions"),
}

/** A note the AI wrote: [title] may be blank when it kept the old one. */
data class AiNote(val title: String, val markdown: String)

/**
 * Writes or rewrites notes with the same OpenAI-compatible service as the card writer. Replies
 * are Markdown in the app's note format, and nothing is saved until the user accepts it.
 */
class NoteWriter(private val settings: AiSettings) {
    suspend fun write(mode: NoteAiMode, instructions: String, title: String, body: String, topic: String?): AiNote {
        if (mode.needsNote && body.isBlank() && mode != NoteAiMode.ASK) throw CardWriter.Failed("The note is empty. Write something first, or choose Write a new note.")
        if (mode == NoteAiMode.WRITE && instructions.isBlank()) throw CardWriter.Failed("Say what the note should cover")
        val reply = AiChat(settings).complete(SYSTEM, userPrompt(mode, instructions, title, body, topic))
        return parse(reply) ?: throw CardWriter.Failed("The AI did not send a note back")
    }

    companion object {
        val SYSTEM = """
            You write study notes for a student, in Markdown. Use what fits: "## " headings, short paragraphs,
            "- " bullet lists, **bold** for key terms, numbered steps, and simple tables. No emoji. Keep facts correct;
            if you are unsure of something, say so in the note instead of guessing. When rewriting the student's note,
            keep every fact, name and number they wrote, fix spelling and grammar, and do not invent sources.
            The note may come from speech recognition, so it can ramble or repeat itself.
            ${app.focusproject.study.CardWriter.MATH_RULE}
            Reply with JSON only: {"title": "a short title", "markdown": "the whole note"}.
        """.trimIndent()

        fun userPrompt(mode: NoteAiMode, instructions: String, title: String, body: String, topic: String?) = buildString {
            topic?.takeIf { it.isNotBlank() }?.let { append("Subject or task: ").append(it).append("\n") }
            when (mode) {
                NoteAiMode.WRITE -> append("Write a new study note about: ").append(instructions.trim())
                NoteAiMode.TIDY -> append("Rewrite this note as clear, well organised study notes.")
                NoteAiMode.SUMMARISE -> append("Summarise this note: a two or three sentence summary, then the key points as a list.")
                NoteAiMode.EXPAND -> append("Expand this note: explain each idea more clearly and add a concrete example where it helps.")
                NoteAiMode.ASK -> append("Change this note as asked: ").append(instructions.trim())
            }
            if (mode != NoteAiMode.WRITE && mode != NoteAiMode.ASK && instructions.isNotBlank()) append("\nAlso: ").append(instructions.trim())
            if (mode != NoteAiMode.WRITE || body.isNotBlank()) {
                append("\n\nCurrent title: ").append(title.ifBlank { "(none)" })
                append("\nCurrent note:\n").append(body)
            }
        }

        /** Reads the reply; a model that ignored the JSON format still gives a usable note. */
        fun parse(reply: String): AiNote? {
            val text = reply.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            runCatching {
                val o = Json.parseToJsonElement(text).jsonObject
                val md = (o["markdown"] as? JsonPrimitive)?.contentOrNull ?: (o["note"] as? JsonPrimitive)?.contentOrNull ?: (o["body"] as? JsonPrimitive)?.contentOrNull
                if (!md.isNullOrBlank()) return AiNote((o["title"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty(), md.trim())
            }
            return text.takeIf { it.isNotBlank() && !it.startsWith("{") }?.let { AiNote("", it) }
        }
    }
}
