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
 * Speaks with a downloaded open-source voice. Text is split into sentences; each one is made on a
 * background thread and played as soon as it is ready, so long text starts quickly. One voice is
 * kept loaded; changing the voice or speaker loads the new one on the next sentence.
 */
class NaturalSpeaker(private val attrs: AudioAttributes, private val onIdle: () -> Unit, private val fallback: (String) -> Unit = {}) {
    private data class Job(val text: String, val voice: NaturalVoice, val folder: File, val persona: Persona, val speed: Float, val generation: Int)

    private val queue = LinkedBlockingQueue<Job>()
    private val generation = AtomicInteger(0)
    @Volatile private var busy = false
    @Volatile private var track: AudioTrack? = null
    private var tts: OfflineTts? = null
    private var loadedKey: String? = null
    private var worker: Thread? = null

    /** Last load error, shown in settings. Null when the voice works. */
    @Volatile var lastError: String? = null; private set

    val speaking get() = busy || queue.isNotEmpty()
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
        sentences(text).forEach { queue.put(Job(it, voice, folder, persona, speed, g)) }
        ensureWorker()
    }

    /** Stops now and drops anything waiting. */
    fun stop() {
        generation.incrementAndGet()
        queue.clear()
        runCatching { track?.pause(); track?.flush() }
    }

    fun release() {
        stop()
        synchronized(this) { tts?.release(); tts = null; loadedKey = null }
    }

    @Synchronized
    private fun ensureWorker() {
        if (worker?.isAlive == true) return
        worker = Thread({ loop() }, "natural-voice").apply { isDaemon = true; priority = Thread.NORM_PRIORITY + 1; start() }
    }

    private fun loop() {
        while (true) {
            val job = queue.poll(30, java.util.concurrent.TimeUnit.SECONDS) ?: break
            if (job.generation != generation.get()) continue
            busy = job.text.isNotEmpty()
            try {
                val engine = engineFor(job)
                if (engine == null) { if (job.text.isNotEmpty()) fallback(job.text); continue }
                if (job.text.isEmpty()) continue
                val audio = engine.generate(job.text, job.persona.id, job.speed.coerceIn(0.5f, 2f))
                if (audio.samples.isEmpty()) error("The voice made no sound")
                if (job.generation == generation.get()) try { playing = true; play(audio.samples, audio.sampleRate) } finally { playing = false }
            } catch (t: Throwable) {
                lastError = t.message ?: t.javaClass.simpleName
                android.util.Log.w("Focus", "Natural voice failed", t)
                // Say it with the phone's voice rather than staying silent.
                if (job.text.isNotEmpty() && job.generation == generation.get()) fallback(job.text)
            } finally {
                busy = false
                if (queue.isEmpty()) onIdle()
            }
        }
        synchronized(this) { worker = null }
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

    private fun play(samples: FloatArray, rate0: Int) {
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
        // A short gap between sentences, then let the buffer drain.
        if (g == generation.get()) {
            val gap = FloatArray(minOf(rate / 8, chunk))
            write(gap, 0, gap.size)
            Thread.sleep(150)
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
