package app.rusreader.data

import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/** Reads Russian aloud with the phone's own speech engine. Nothing leaves the phone unless the chosen voice is an online one. */
class RussianVoice(private val context: Context, private val look: Look) {
    enum class State { SLEEPING, STARTING, READY, NO_RUSSIAN, NO_ENGINE }
    private val _state = MutableStateFlow(State.SLEEPING)
    val state: StateFlow<State> = _state
    private val _now = MutableStateFlow<Int?>(null)
    /** The number of the piece being read, or null. */
    val now: StateFlow<Int?> = _now

    private var tts: TextToSpeech? = null
    private var queue: List<Pair<Int, String>> = emptyList()
    private var slow = false
    private var onEnd: (() -> Unit)? = null
    private var turn = 0
    private val ui = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs).setOnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) interrupt() }.build()
    /** The headphones were pulled out: the phone must not go on aloud. */
    private val unplugged = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) = interrupt() }
    private var listening = false
    private fun listen(on: Boolean) { if (on == listening) return; listening = on; runCatching { if (on) context.registerReceiver(unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)) else context.unregisterReceiver(unplugged) } }

    fun say(text: String, slowly: Boolean = false) = play(listOf(0 to text), slowly) {}

    /** Reads the pieces one after another; [now] tells which. [end] is called when the last one is over or something else on the phone took the sound, not when it is stopped here. */
    fun play(pieces: List<Pair<Int, String>>, slowly: Boolean = false, end: () -> Unit) {
        stop()
        // An engine refuses a text longer than its limit without a word.
        queue = pieces.filter { it.second.isNotBlank() }.flatMap { (n, s) -> cut(s, TextToSpeech.getMaxSpeechInputLength() - 1).map { n to it } }; slow = slowly; onEnd = end
        if (queue.isEmpty()) return
        when (_state.value) {
            State.READY -> begin()
            State.STARTING -> {}
            else -> start()
        }
    }

    private fun start() {
        _state.value = State.STARTING
        tts?.shutdown()
        tts = TextToSpeech(context) { ok -> ui.post {
            val t = tts
            if (ok != TextToSpeech.SUCCESS || t == null) { _state.value = State.NO_ENGINE; queue = emptyList(); return@post }
            val can = runCatching { t.setLanguage(RU) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (can == TextToSpeech.LANG_MISSING_DATA || can == TextToSpeech.LANG_NOT_SUPPORTED) { _state.value = State.NO_RUSSIAN; queue = emptyList(); return@post }
            (voices().firstOrNull { it.name == look.voice } ?: voices().firstOrNull())?.let { v -> runCatching { t.voice = v } }
            t.setAudioAttributes(attrs)
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                private fun mine(id: String?, f: (Int) -> Unit) { val (r, n) = id?.split(':')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 } ?: return; ui.post { if (r == turn) f(n) } }
                override fun onStart(id: String?) = mine(id) { _now.value = queue.getOrNull(it)?.first }
                override fun onDone(id: String?) = mine(id) { over(it) }
                @Deprecated("Deprecated in Java") override fun onError(id: String?) = mine(id) { over(it) }
            })
            _state.value = State.READY; begin()
        } }
    }

    private fun over(i: Int) { if (i == queue.lastIndex) interrupt() }
    private fun interrupt() { val end = onEnd; stop(); end?.invoke() }

    private fun begin() {
        val t = tts ?: return
        turn++; audio?.requestAudioFocus(focus); listen(true)
        t.setSpeechRate(look.rate * if (slow) 0.6f else 1f)
        val bad = queue.withIndex().count { (i, p) -> t.speak(p.second, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "$turn:$i") == TextToSpeech.ERROR }
        if (bad == queue.size) interrupt()
    }

    fun stop() { turn++; queue = emptyList(); onEnd = null; _now.value = null; tts?.stop(); audio?.abandonAudioFocusRequest(focus); listen(false) }
    fun close() { stop(); tts?.shutdown(); tts = null; _state.value = State.SLEEPING }

    /** The Russian voices on this phone, the best and offline ones first. */
    fun voices(): List<Voice> = runCatching { tts?.voices.orEmpty().filter { it.locale.language == "ru" && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features } }.getOrDefault(emptyList())
        .sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.isNetworkConnectionRequired }.thenBy { it.name })
    fun warm() { if (_state.value == State.SLEEPING) start() }
    fun choose(name: String) { look.voice = name; if (_state.value == State.READY) voices().firstOrNull { it.name == name }?.let { tts?.voice = it } }

    companion object {
        /** Pieces of at most [max] letters, cut at the end of a sentence or at least between words. */
        internal fun cut(s: String, max: Int): List<String> {
            val out = ArrayList<String>(); var rest = s
            while (rest.length > max) { val head = rest.take(max); val at = head.lastIndexOfAny(charArrayOf('.', '!', '?', '…')).takeIf { it > max / 2 } ?: head.lastIndexOf(' ').takeIf { it > 0 } ?: (max - 1); out += rest.take(at + 1); rest = rest.drop(at + 1) }
            return (out + rest).filter { it.isNotBlank() }
        }
        val RU: Locale = Locale.forLanguageTag("ru-RU")
        fun install() = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
