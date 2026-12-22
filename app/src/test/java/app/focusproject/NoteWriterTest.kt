package app.focusproject

import androidx.test.core.app.ApplicationProvider
import app.focusproject.notes.NoteAiMode
import app.focusproject.notes.NoteWriter
import app.focusproject.study.AiSettings
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoteWriterTest {
    @Test fun readsReplies() {
        assertEquals("Osmosis", NoteWriter.parse("""{"title": "Osmosis", "markdown": "## What\nWater moves."}""")!!.title)
        assertEquals("## What\nWater moves.", NoteWriter.parse("```json\n{\"title\":\"\",\"markdown\":\"## What\\nWater moves.\"}\n```")!!.markdown)
        // A model that ignored the format: its text is the note.
        assertEquals("Just text", NoteWriter.parse("Just text")!!.markdown)
        assertEquals(null, NoteWriter.parse("{}"))
    }

    @Test fun promptsCarryTheNote() {
        val p = NoteWriter.userPrompt(NoteAiMode.TIDY, "", "Cells", "mitochondria make atp", "Biology")
        assertTrue(p.contains("Subject or task: Biology") && p.contains("mitochondria make atp") && p.contains("Current title: Cells"))
        val w = NoteWriter.userPrompt(NoteAiMode.WRITE, "the Krebs cycle", "", "", null)
        assertTrue(w.contains("Write a new study note about: the Krebs cycle") && !w.contains("Current note"))
    }

    @Test fun writesThroughTheService() = runBlocking {
        var sent = ""
        val server = ServerSocket(0)
        // A tiny stand-in for the AI service: reads one request and answers with a fixed note.
        thread(isDaemon = true) {
            server.accept().use { sock ->
                val input = sock.getInputStream().bufferedReader()
                var length = 0
                while (true) { val line = input.readLine() ?: break; if (line.isEmpty()) break
                    if (line.startsWith("Content-Length:", true)) length = line.substringAfter(':').trim().toInt() }
                sent = CharArray(length).also { var r = 0; while (r < length) r += input.read(it, r, length - r) }.concatToString()
                val reply = """{"choices":[{"message":{"content":"{\"title\":\"Krebs cycle\",\"markdown\":\"## Steps\\n- Citrate\"}"}}]}"""
                val bytes = reply.toByteArray()
                sock.getOutputStream().apply {
                    write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    write(bytes); flush()
                }
            }
        }
        try {
            val ai = AiSettings(ApplicationProvider.getApplicationContext())
            ai.baseUrl = "http://127.0.0.1:${server.localPort}/v1"; ai.model = "test-model"; ai.key = "k"
            val note = NoteWriter(ai).write(NoteAiMode.WRITE, "the Krebs cycle", "", "", "Biology")
            assertEquals("Krebs cycle", note.title)
            assertEquals("## Steps\n- Citrate", note.markdown)
            assertTrue(sent.contains("test-model") && sent.contains("Krebs cycle"))
        } finally { server.close() }
    }
}
