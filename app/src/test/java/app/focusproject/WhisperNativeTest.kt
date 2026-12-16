package app.focusproject

import app.focusproject.voice.Endpointer
import app.focusproject.voice.WhisperEngine
import app.focusproject.voice.WhisperNative
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Runs the real whisper.cpp bridge when a host build is given with -PwhisperDir (see build.gradle.kts);
 * otherwise only the phrase splitter is tested.
 */
class WhisperNativeTest {
    private val dir = System.getProperty("whisper.dir").orEmpty()

    private fun wav(f: File): FloatArray {
        val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 12
        while (pos < b.limit()) {
            val id = String(ByteArray(4) { b.get(pos + it) }); val size = b.getInt(pos + 4)
            if (id == "data") return FloatArray(size / 2) { b.getShort(pos + 8 + it * 2) / 32768f }
            pos += 8 + size
        }
        error("no data")
    }

    @Test fun endpointerSplitsPhrasesAtPauses() {
        val ep = Endpointer(pauseMs = 600, maxMs = 10_000)
        val silence = FloatArray(480) { 0.0005f * kotlin.math.sin(it * 0.3f) }
        val tone = FloatArray(480) { 0.3f * kotlin.math.sin(it * 0.2f) }
        val phrases = mutableListOf<FloatArray>()
        fun run(f: FloatArray, n: Int) = repeat(n) { ep.feed(f)?.let(phrases::add) }
        run(silence, 50); run(tone, 30); run(silence, 30); run(tone, 2); run(silence, 30); run(tone, 40)
        ep.flush()?.let(phrases::add)
        // The 60 ms blip is too short to be a phrase; the two long ones are kept with their pre-roll.
        assertEquals(2, phrases.size)
        assertTrue(phrases[0].size >= 30 * 480)
        assertEquals("", WhisperEngine.clean(" [BLANK_AUDIO] "))
        assertEquals("Hello there.", WhisperEngine.clean("  Hello   there. "))
    }

    @Test fun whisperTranscribesSpeech() {
        assumeTrue("set -PwhisperDir to run", dir.isNotEmpty())
        System.load(File(dir, "build/libfocuswhisper.so").absolutePath)
        val audio = wav(File(dir, "jfk.wav"))

        val en = WhisperNative.init(File(dir, "tiny.en.bin").path, true)
        assertTrue(en != 0L)
        val r = WhisperNative.transcribe(en, audio, 4, "en", false, 1, 2, 0f, 0.2f, null, true, 0.6f, null, 0.5f, 0)
        assertNotNull(r)
        val text = WhisperEngine.clean(r!!.substringAfter('\n')).lowercase()
        println("tiny.en: $text")
        assertTrue(text, "ask not what your country can do for you" in text)
        WhisperNative.free(en)

        // Multilingual model: detect the language, beam search, a vocabulary prompt and the voice detector.
        val ml = WhisperNative.init(File(dir, "base.bin").path, true)
        assertTrue(WhisperNative.multilingual(ml))
        val r2 = WhisperNative.transcribe(ml, audio, 4, "auto", false, 3, 2, 0f, 0.2f, "Kennedy inaugural address.", true, 0.6f,
            File(dir, "vad.bin").path, 0.5f, 0)!!
        println("base auto+vad: ${r2.replace('\n', '|')}")
        assertEquals("en", r2.substringBefore('\n'))
        assertTrue("your country" in r2.lowercase())

        // Phrases split live, as on the phone.
        val ep = Endpointer()
        val phrases = mutableListOf<FloatArray>()
        audio.toList().chunked(480).forEach { c -> ep.feed(c.toFloatArray())?.let(phrases::add) }
        ep.flush()?.let(phrases::add)
        val joined = phrases.joinToString(" ") { WhisperEngine.clean(WhisperNative.transcribe(ml, it, 4, "en", false, 1, 2, 0f, 0.2f, null, true, 0.6f, null, 0.5f, 0)!!.substringAfter('\n')) }
        println("phrases ${phrases.size}: $joined")
        assertTrue(phrases.isNotEmpty())
        assertTrue("for your country" in joined.lowercase().replace(",", ""))
        WhisperNative.free(ml)
    }
}
