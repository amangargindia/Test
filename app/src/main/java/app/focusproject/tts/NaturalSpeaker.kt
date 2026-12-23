package app.focusproject.tts

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicInteger

/**
 * Speaks with a downloaded open-source voice. Text is split into pieces by [Prosody], each with the pause that
 * follows it. One thread makes the sound of the next piece while another plays the current one, so the gaps
 * between sentences are the chosen pauses and not the time it takes to make the next sentence. One voice is kept
 * loaded; changing the voice or speaker loads the new one on the next piece.
 */
class NaturalSpeaker(private val attrs: AudioAttributes, private val onIdle: () -> Unit, private val fallback: (String) -> Unit = {}) {
    private data class Job(val text: String, val voice: NaturalVoice, val folder: File, val persona: Persona, val speed: Float, val generation: Int,
                           val pauseMs: Int = 0)
    private class Clip(val samples: FloatArray, val rate: Int, val pauseMs: Int, val generation: Int)

    private val queue = LinkedBlockingQueue<Job>()
    /** Made, waiting to be played; at most two ahead, so stopping drops little work. */
    private val clips = java.util.concurrent.ArrayBlockingQueue<Clip>(2)
    private var player: Thread? = null
    private val generation = AtomicInteger(0)
    @Volatile private var busy = false
    @Volatile private var track: AudioTrack? = null
    private var tts: OfflineTts? = null
    private var loadedKey: String? = null
    private var worker: Thread? = null

    /** Last load error, shown in settings. Null when the voice works. */
    @Volatile var lastError: String? = null; private set

    val speaking get() = busy || queue.isNotEmpty() || clips.isNotEmpty() || playing
    /** True only while sound comes out (not while the next sentence is being made). */
    @Volatile var playing = false; private set
    /** True while a voice model is being loaded into memory (Kokoro can take several seconds). */
    @Volatile var loading = false; private set

    /** Loads the voice in the background so the first sentence starts sooner. */
    fun warm(voice: NaturalVoice, folder: File, persona: Persona) {
        queue.put(Job("", voice, folder, persona, 1f, generation.get()))
        ensureWorker()
    }

    fun clearError() { lastError = null }

    fun say(text: String, voice: NaturalVoice, folder: File, persona: Persona, speed: Float) {
        val g = generation.get()
        val s = speed.coerceIn(0.5f, 2f)
        Prosody.pieces(text, persona.lang).forEach { queue.put(Job(it.text, voice, folder, persona, s, g, (it.pauseMs / s).toInt())) }
        ensureWorker()
    }

    /** Stops now and drops anything waiting. */
    fun stop() {
        generation.incrementAndGet()
        queue.clear()
        clips.clear()
        runCatching { track?.pause(); track?.flush() }
    }

    fun release() {
        stop()
        synchronized(this) { tts?.release(); tts = null; loadedKey = null }
    }

    @Synchronized
    private fun ensureWorker() {
        if (player?.isAlive != true) player = Thread({ playLoop() }, "natural-voice-play").apply { isDaemon = true; priority = Thread.MAX_PRIORITY - 1; start() }
        if (worker?.isAlive == true) return
        worker = Thread({ loop() }, "natural-voice").apply { isDaemon = true; priority = Thread.NORM_PRIORITY + 1; start() }
    }

    /** Set when the voice should be let go as soon as nothing is being said. */
    @Volatile private var resting = false

    /** Lets the voice go (it holds hundreds of megabytes) once nothing is being said; the next sentence loads it again. */
    fun rest() { if (worker?.isAlive == true) resting = true }

    private fun loop() {
        var idle = 0
        while (true) {
            val job = queue.poll(10, java.util.concurrent.TimeUnit.SECONDS)
            if (job == null) {
                // Only this thread uses the engine, so it is this thread that lets it go: when asked to, or by itself after five minutes.
                if (resting || ++idle >= 30) synchronized(this) { if (queue.isEmpty()) { tts?.release(); tts = null; loadedKey = null; worker = null; resting = false; return } }
                continue
            }
            idle = 0; resting = false
            if (job.generation != generation.get()) continue
            busy = job.text.isNotEmpty()
            try {
                val engine = engineFor(job)
                if (engine == null) { if (job.text.isNotEmpty()) fallback(job.text); continue }
                if (job.text.isEmpty()) continue
                val audio = engine.generate(job.text, job.persona.id, job.speed)
                if (audio.samples.isEmpty()) error("The voice made no sound")
                // Waits while two pieces are already made: the player is behind, nothing is lost.
                while (job.generation == generation.get() &&
                    !clips.offer(Clip(trim(audio.samples), audio.sampleRate, job.pauseMs, job.generation), 200, java.util.concurrent.TimeUnit.MILLISECONDS)) Unit
            } catch (t: Throwable) {
                lastError = t.message ?: t.javaClass.simpleName
                android.util.Log.w("Focus", "Natural voice failed", t)
                // Say it with the phone's voice rather than staying silent.
                if (job.text.isNotEmpty() && job.generation == generation.get()) fallback(job.text)
            } finally {
                busy = false
                if (queue.isEmpty() && clips.isEmpty() && !playing) onIdle()
            }
        }
    }

    private fun playLoop() {
        while (true) {
            val clip = clips.poll(30, java.util.concurrent.TimeUnit.SECONDS) ?: if (busy || queue.isNotEmpty()) continue else break
            if (clip.generation != generation.get()) continue
            try {
                playing = true
                play(clip.samples, clip.rate, clip.pauseMs, last = queue.isEmpty() && clips.isEmpty() && !busy)
            } catch (t: Throwable) {
                lastError = t.message ?: t.javaClass.simpleName
                android.util.Log.w("Focus", "Natural voice could not play", t)
            } finally {
                playing = false
                if (queue.isEmpty() && clips.isEmpty() && !busy) onIdle()
            }
        }
        synchronized(this) { player = null }
    }

    /** Drops the near-silence voices leave at both ends, so the pause after each piece is the one chosen. */
    private fun trim(s: FloatArray): FloatArray {
        val quiet = 0.004f
        var a = 0; while (a < s.size && kotlin.math.abs(s[a]) < quiet) a++
        var b = s.size; while (b > a && kotlin.math.abs(s[b - 1]) < quiet) b--
        // Keep a few milliseconds so words do not start or end abruptly.
        val keep = 160
        return if (b <= a) s else s.copyOfRange(maxOf(0, a - keep), minOf(s.size, b + keep))
    }

    @Synchronized
    private fun engineFor(job: Job): OfflineTts? {
        val key = "${job.voice.id}/${job.persona.lang}"
        if (key == loadedKey && tts != null) return tts
        tts?.release(); tts = null; loadedKey = null
        return try {
            listOf(job.voice.modelFile, "tokens.txt", "espeak-ng-data").map { File(job.folder, it) }.firstOrNull { !it.exists() }?.let {
                error("The voice is missing ${it.name}; delete it in settings and download it again")
            }
            loading = true
            tts = OfflineTts(null, config(job.voice, job.folder, job.persona.lang))
            loadedKey = key
            lastError = null
            tts
        } catch (t: Throwable) {
            lastError = if (t is UnsatisfiedLinkError) "Natural voices are not available on this phone's processor" else (t.message ?: "The voice could not be loaded")
            android.util.Log.w("Focus", "Natural voice load failed", t)
            null
        } finally { loading = false }
    }

    /** Whether [track] takes 16-bit samples (the fallback for phones that refuse float audio). */
    private var trackPcm16 = false

    /**
     * Makes an audio track for [rate], trying the safest set-ups in turn. Some phones refused the
     * first one with "Invalid audio buffer size", so a refusal tries the next instead of failing.
     */
    private fun newTrack(rate: Int): Pair<AudioTrack, Boolean> {
        val errors = mutableListOf<String>()
        fun build(encoding: Int, bytes: Int?): AudioTrack? = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(encoding).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .apply { if (bytes != null) setBufferSizeInBytes(bytes) }
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build().takeIf { it.state == AudioTrack.STATE_INITIALIZED } ?: error("not initialised")
        }.onFailure { errors += it.message ?: it.javaClass.simpleName }.getOrNull()
        fun size(encoding: Int, frame: Int): Int? {
            val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, encoding)
            if (min <= 0) return null
            val want = maxOf(min, rate / 4 * frame)
            return (want + frame - 1) / frame * frame
        }
        build(AudioFormat.ENCODING_PCM_FLOAT, size(AudioFormat.ENCODING_PCM_FLOAT, 4))?.let { return it to false }
        build(AudioFormat.ENCODING_PCM_FLOAT, null)?.let { return it to false }
        build(AudioFormat.ENCODING_PCM_16BIT, size(AudioFormat.ENCODING_PCM_16BIT, 2))?.let { return it to true }
        build(AudioFormat.ENCODING_PCM_16BIT, null)?.let { return it to true }
        error("The phone refused to play the voice at $rate Hz (${errors.distinct().joinToString("; ")})")
    }

    private fun play(samples: FloatArray, rate0: Int, pauseMs: Int, last: Boolean) {
        if (samples.isEmpty()) return
        // A voice that does not say its rate is played at the rate Piper and Kokoro voices mostly use.
        val rate = if (rate0 in 4000..192000) rate0 else 22050
        val t = track?.takeIf { it.sampleRate == rate } ?: run {
            runCatching { track?.release() }
            track = null
            val (made, pcm16) = newTrack(rate)
            trackPcm16 = pcm16
            made.also { track = it }
        }
        t.play()
        val g = generation.get()
        var off = 0
        val chunk = rate / 10
        val shorts = if (trackPcm16) ShortArray(chunk) else null
        fun write(from: FloatArray, at: Int, n: Int): Int = if (shorts == null) t.write(from, at, n, AudioTrack.WRITE_BLOCKING) else {
            for (k in 0 until n) shorts[k] = (from[at + k].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            t.write(shorts, 0, n, AudioTrack.WRITE_BLOCKING)
        }
        while (off < samples.size && g == generation.get()) {
            val n = write(samples, off, minOf(chunk, samples.size - off))
            if (n <= 0) break
            off += n
        }
        // Sound came out, so an old error no longer applies.
        if (off > 0) lastError = null
        // The pause that follows this piece, as silence, so the next one starts on time.
        if (g == generation.get()) {
            var left = (rate.toLong() * pauseMs / 1000).toInt()
            val gap = FloatArray(chunk)
            while (left > 0 && g == generation.get()) { val n = write(gap, 0, minOf(chunk, left)); if (n <= 0) break; left -= n }
            // After the last piece, let the buffer play out before saying the voice is idle.
            if (last) { write(gap, 0, minOf(chunk, rate / 8)); Thread.sleep(150) }
        }
    }

    companion object {
        fun config(v: NaturalVoice, folder: File, lang: String): OfflineTtsConfig {
            fun f(name: String) = File(folder, name).path
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
            val model = when (v.kind) {
                NaturalVoice.Kind.KOKORO -> OfflineTtsModelConfig(
                    kokoro = OfflineTtsKokoroModelConfig(
                        model = f(v.modelFile), voices = f("voices.bin"), tokens = f("tokens.txt"), dataDir = f("espeak-ng-data"),
                        lexicon = if (lang == "en") f("lexicon-gb-en.txt") else f("lexicon-us-en.txt"), lang = lang,
                    ),
                    numThreads = threads,
                )
                NaturalVoice.Kind.VITS -> OfflineTtsModelConfig(
                    vits = OfflineTtsVitsModelConfig(model = f(v.modelFile), tokens = f("tokens.txt"), dataDir = f("espeak-ng-data")),
                    numThreads = threads,
                )
            }
            return OfflineTtsConfig(model = model, maxNumSentences = 1)
        }

        /** Splits text at sentence ends so the first sentence plays while the next is being made. */
        fun sentences(text: String): List<String> {
            val parts = text.trim().split(Regex("""(?<=[.!?])\s+|\n+""")).map { it.trim() }.filter { it.isNotEmpty() }
            // Join very short pieces ("Done.") onto the next one so speech does not sound choppy.
            val out = mutableListOf<String>()
            var carry = ""
            for (p in parts) {
                val s = if (carry.isEmpty()) p else "$carry $p"
                if (s.length < 25 && p != parts.last()) carry = s else { out += s; carry = "" }
            }
            if (carry.isNotEmpty()) out += carry
            return out
        }
    }
}
