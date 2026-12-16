package app.focusproject.voice

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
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
    fun onFinal(text: String)
    fun onError(message: String)
}

interface SpeechInput {
    fun start()
    fun stop()
}

/**
 * Whisper dictation: the microphone is read continuously, split into phrases at pauses, and each
 * phrase is transcribed on the phone while listening carries on.
 */
class WhisperInput(
    private val engine: WhisperEngine,
    private val config: () -> VoiceConfig,
    private val listener: SpeechListener,
    /** While true the microphone is ignored, so the app's own voice is not written down. */
    private val mute: () -> Boolean = { false },
) : SpeechInput {
    private var scope: CoroutineScope? = null
    @Volatile private var running = false

    @SuppressLint("MissingPermission") // checked by the caller before start()
    override fun start() {
        if (running) return
        running = true
        val cfg = config()
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        scope = s
        val phrases = Channel<FloatArray>(Channel.UNLIMITED)
        var pending = 0
        listener.onStatus("listening")

        s.launch(Dispatchers.IO) { engine.warmUp(cfg) }
        // Transcriber: one phrase at a time, in order.
        s.launch {
            for (audio in phrases) {
                pending++
                listener.onStatus("writing")
                val result = runCatching { engine.transcribe(audio, cfg) }
                pending--
                result.onSuccess { t -> t?.text?.takeIf { it.isNotBlank() }?.let(listener::onFinal) }
                    .onFailure { listener.onError(it.message ?: "Whisper failed"); stop(); return@launch }
                if (pending == 0) listener.onStatus(if (running) "listening" else "")
            }
            listener.onStatus("")
        }
        // Recorder.
        s.launch(Dispatchers.IO) {
            val rate = 16_000
            val frame = 480 // 30 ms
            val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT)
            val rec = runCatching {
                AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT,
                    maxOf(minBuf, frame * 4 * 8))
            }.getOrNull()
            if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) {
                withContext(Dispatchers.Main) { listener.onError("The microphone could not be opened"); stop() }
                return@launch
            }
            val ep = Endpointer(rate, cfg.pauseMs, cfg.maxPhraseSeconds * 1000, cfg.sensitivityDb)
            val buf = FloatArray(frame)
            var tick = 0
            var mutedUntil = 0L
            try {
                rec.startRecording()
                while (isActive && running) {
                    val n = rec.read(buf, 0, frame, AudioRecord.READ_BLOCKING)
                    if (n <= 0) continue
                    val t = System.currentTimeMillis()
                    if (mute()) mutedUntil = t + 350 // and a little after, for the echo
                    if (t < mutedUntil) { ep.reset(); continue }
                    ep.feed(buf.copyOf(n))?.let { phrases.trySend(it) }
                    if (++tick % 3 == 0) { val l = ep.level; withContext(Dispatchers.Main) { listener.onLevel(l) } }
                }
            } finally {
                runCatching { rec.stop() }; rec.release()
                ep.flush()?.let { phrases.trySend(it) }
                phrases.close()
            }
        }
    }

    override fun stop() {
        if (!running) return
        running = false
        // The recorder loop ends and closes the channel; queued phrases are still written.
        val s = scope
        s?.launch { kotlinx.coroutines.delay(60_000); s.cancel() } // safety net if a phrase hangs
    }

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
