package app.focusproject.voice

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What a speech input reports while running. All callbacks arrive on the main thread. */
interface SpeechListener {
    /** "listening", "writing" (a phrase is being transcribed) or "" when stopped. */
    fun onStatus(status: String) {}
    fun onLevel(level: Float) {}
    fun onPartial(text: String) {}
    /** After each phrase: what was heard and how long it took, for the microphone test. */
    fun onPhrase(info: PhraseInfo) {}
    /** The microphone being recorded from. */
    fun onMic(name: String) {}
    fun onFinal(text: String)
    fun onError(message: String)
}

/** One phrase as Whisper handled it. [dropped] says why nothing was written, if so. */
data class PhraseInfo(val text: String, val audioMs: Long, val writeMs: Long, val dropped: String? = null)

interface SpeechInput {
    fun start()
    fun stop()
}

/**
 * Whisper dictation: the microphone is read continuously, split into phrases at pauses, and each
 * phrase is transcribed on the phone while listening carries on.
 */
class WhisperInput(
    private val context: Context,
    private val engine: WhisperEngine,
    private val config: () -> VoiceConfig,
    private val listener: SpeechListener,
    /** While true the microphone is ignored, so the app's own voice is not written down. */
    private val mute: () -> Boolean = { false },
    /** Where to keep a recording of everything heard (null: no recording). Asked at each start. */
    private val recordTo: (() -> java.io.File?)? = null,
    /** False: only record (no Whisper model yet); the recording is written out later. */
    private val liveText: Boolean = true,
) : SpeechInput {
    private var scope: CoroutineScope? = null
    @Volatile private var running = false
    /** Whisper failed during this run. With a recording, listening goes on so nothing said is lost. */
    @Volatile var transcriptionFailed = false
        private set

    @SuppressLint("MissingPermission") // checked by the caller before start()
    override fun start() {
        if (running) return
        running = true
        transcriptionFailed = false
        val cfg = config()
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        scope = s
        val phrases = Channel<FloatArray>(Channel.UNLIMITED)
        var pending = 0
        listener.onStatus("listening")

        if (liveText) s.launch(Dispatchers.IO) { runCatching { engine.warmUp(cfg) } }
        // Transcriber: one phrase at a time, in order.
        s.launch {
            for (audio in phrases) {
                if (transcriptionFailed) continue
                pending++
                listener.onStatus("writing")
                val audioMs = audio.size * 1000L / RATE
                val began = System.currentTimeMillis()
                val result = runCatching { engine.transcribe(PhraseAudio.normalise(audio), cfg) }
                val writeMs = System.currentTimeMillis() - began
                pending--
                result.onSuccess { t ->
                    val text = t?.text.orEmpty()
                    val junk = text.isNotBlank() && Hallucinations.isJunk(text, audioMs, cfg.prompt)
                    listener.onPhrase(PhraseInfo(text, audioMs, writeMs, when { text.isBlank() -> "no speech"; junk -> "looked made up"; else -> null }))
                    if (text.isNotBlank() && !junk) listener.onFinal(text)
                }.onFailure {
                    transcriptionFailed = true
                    if (recordTo == null) { listener.onError(it.message ?: "Whisper failed"); stop(); return@launch }
                    // Keep recording: what is said is in the file and can be written out later.
                    listener.onError((it.message ?: "Whisper failed") + ". Still recording; it will be written out later.")
                }
                if (pending == 0) listener.onStatus(if (running) "listening" else "")
            }
            listener.onStatus("")
            scope = null
        }
        // Recorder.
        s.launch(Dispatchers.IO) {
            val frame = 480 // 30 ms
            val minBuf = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val mic = runCatching { Mics.open(context, cfg.mic, RATE, maxOf(minBuf, frame * 2 * 8)) }.getOrNull()
            if (mic == null) {
                withContext(Dispatchers.Main) { listener.onError("The microphone could not be opened"); stop() }
                return@launch
            }
            val rec = mic.record
            // With a headset the app's own voice does not reach the mic, so there is no need to stop listening while it talks.
            val echo = !Mics.noEcho(mic.device)
            withContext(Dispatchers.Main) { listener.onMic(Mics.label(mic.device)) }
            val ep = Endpointer(RATE, cfg.pauseMs, cfg.maxPhraseSeconds * 1000, cfg.sensitivityDb)
            val shorts = ShortArray(frame)
            val wav = runCatching { recordTo?.invoke()?.let { app.focusproject.notes.WavWriter(it, RATE) } }.getOrNull()
            var tick = 0
            var mutedUntil = 0L
            try {
                rec.startRecording()
                while (isActive && running) {
                    val n = rec.read(shorts, 0, frame, AudioRecord.READ_BLOCKING)
                    if (n <= 0) continue
                    // The recording keeps everything, including what is muted for transcription.
                    wav?.let { w -> runCatching { w.write(shorts, n) } }
                    val buf = FloatArray(n) { shorts[it] / 32768f }
                    val t = System.currentTimeMillis()
                    if (echo && mute()) mutedUntil = t + 250 // and a little after, for the echo
                    // Words already being said when the app starts talking are written, not thrown away.
                    if (t < mutedUntil) { ep.flush()?.let { if (liveText && !transcriptionFailed) phrases.trySend(it) }; continue }
                    ep.feed(buf)?.let { if (liveText && !transcriptionFailed) phrases.trySend(it) }
                    if (++tick % 3 == 0) { val l = ep.level; withContext(Dispatchers.Main) { listener.onLevel(l) } }
                }
            } finally {
                wav?.close()
                mic.close()
                ep.flush()?.let { if (liveText && !transcriptionFailed) phrases.trySend(it) }
                phrases.close()
            }
        }
    }

    /** True from a stop until the phrases already heard are written. */
    val stopping get() = !running && scope != null

    override fun stop() {
        // A second stop while the last phrases are still being written drops them.
        if (!running) { if (scope != null) cancel(); return }
        running = false
        // The recorder loop ends and closes the channel; queued phrases are still written.
        val s = scope
        s?.launch { kotlinx.coroutines.delay(60_000); s.cancel() } // safety net if a phrase hangs
    }

    companion object { const val RATE = 16_000 }

    /** Stops at once, dropping phrases not yet written. */
    fun cancel() { running = false; engine.abort(); scope?.cancel(); scope = null; listener.onStatus("") }
}

/** The phone's own recogniser, kept as an option in Voice settings. */
class AndroidInput(private val context: Context, private val listener: SpeechListener) : SpeechInput {
    private var recognizer: SpeechRecognizer? = null
    private var active = false

    val available: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context) ||
        (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context))

    override fun start() {
        if (active) return
        if (!available) { listener.onError("This phone has no speech recognition service"); return }
        active = true
        listener.onStatus("listening")
        listen()
    }

    override fun stop() {
        active = false
        recognizer?.stopListening(); recognizer?.destroy(); recognizer = null
        listener.onPartial(""); listener.onStatus("")
    }

    private fun create(): SpeechRecognizer =
        if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        else SpeechRecognizer.createSpeechRecognizer(context)

    private fun listen() {
        val r = recognizer ?: create().also { recognizer = it }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) { listener.onLevel(((rmsdB + 2) / 12f).coerceIn(0f, 1f)) }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onPartialResults(partial: Bundle?) {
                partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(listener::onPartial)
            }
            override fun onResults(results: Bundle?) {
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(listener::onFinal)
                listener.onPartial("")
                if (active) listen()
            }
            override fun onError(error: Int) {
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> if (active) listen()
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> if (active) { recognizer?.destroy(); recognizer = null; listen() }
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> { listener.onError("Microphone permission is needed"); stop() }
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> {
                        listener.onError("The phone's recogniser needs a connection. Switch to Whisper in Voice settings to dictate offline."); stop()
                    }
                    else -> { listener.onError("Speech recognition stopped (code $error)"); stop() }
                }
            }
        })
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
        })
    }
}
