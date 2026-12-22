package app.focusproject.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import app.focusproject.data.Prefs
import java.util.Locale
import java.util.UUID

/**
 * Voice output. Uses Android's TextToSpeech with the best installed voice: it prefers
 * high-quality neural voices (for example Google's "network" or premium voices) and lets
 * the user pick any installed engine and voice. Speech ducks other audio while it plays.
 */
class Speaker(private val context: Context, private val prefs: Prefs, private val voices: VoiceStore? = null) {
    private var tts: TextToSpeech? = null
    private var ready = false
    private val queue = mutableListOf<String>()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attrs).build()

    private val naturalLazy = lazy {
        NaturalSpeaker(attrs, onIdle = { audio.abandonAudioFocusRequest(focusRequest); if (!naturalBusyOrPhone()) notice.hide() },
            fallback = { text -> phoneSay(text) })
    }
    private val natural: NaturalSpeaker by naturalLazy

    private val clock = android.os.Handler(android.os.Looper.getMainLooper())
    private val restSoon = Runnable { if (isSpeaking() || app.focusproject.power.Awake.app.value) restLater() else rest() }
    private fun restLater() { clock.removeCallbacks(restSoon); clock.postDelayed(restSoon, 120_000) }

    /** Nothing has been said for a while: the phone's speech engine and the natural voice go back to sleep. The next words wake them. */
    fun rest() {
        if (isSpeaking()) return
        clock.removeCallbacks(restSoon)
        synchronized(this) { tts?.shutdown(); tts = null; ready = false }
        if (naturalLazy.isInitialized() && !natural.loading) natural.rest()
    }
    /** Media notification with Stop while a note is read aloud. */
    private val notice by lazy { ReadAloudNotice(context) }
    private val phonePending = java.util.concurrent.atomic.AtomicInteger(0)
    private fun naturalBusyOrPhone(): Boolean = phonePending.get() > 0 || (voices != null && natural.speaking)

    private fun phoneSay(text: String) = synchronized(this) {
        ensure()
        if (ready) speakNow(text) else queue += text
    }

    /** True while the natural voice is loading into memory. */
    val naturalLoading get() = naturalChoice() != null && natural.loading

    /** Loads the chosen natural voice in the background, so speaking starts sooner. */
    fun warmUp() { naturalChoice()?.let { (v, f, p) -> natural.warm(v, f, p) } }

    /** The downloaded voice to use, or null to use the phone's engine. */
    private fun naturalChoice(): Triple<NaturalVoice, java.io.File, Persona>? {
        if (!prefs.ttsNatural || voices == null) return null
        val v = NaturalVoices.byId(prefs.naturalVoice)?.takeIf { voices.installed(it) } ?: return null
        val p = v.speakers.firstOrNull { it.id == prefs.naturalSpeaker } ?: v.speakers.first()
        return Triple(v, voices.folder(v), p)
    }

    /** Why the natural voice is not speaking, if it failed to load. */
    val naturalError get() = if (naturalChoice() != null) natural.lastError else null

    @Synchronized
    private fun ensure() {
        if (tts != null) return
        val listener = TextToSpeech.OnInitListener { status ->
            synchronized(this) {
                ready = status == TextToSpeech.SUCCESS
                if (ready) {
                    configure()
                    queue.forEach { speakNow(it) }
                }
                queue.clear()
            }
        }
        tts = if (prefs.ttsEngine != null) TextToSpeech(context, listener, prefs.ttsEngine) else TextToSpeech(context, listener)
    }

    private fun configure() {
        val t = tts ?: return
        t.setAudioAttributes(attrs)
        t.setSpeechRate(prefs.ttsRate)
        t.setPitch(prefs.ttsPitch)
        val chosen = prefs.ttsVoice?.let { name -> runCatching { t.voices?.firstOrNull { it.name == name } }.getOrNull() }
        (chosen ?: bestVoice(t))?.let { t.voice = it }
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { utteranceEnded() }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) { utteranceEnded() }
            override fun onStop(id: String?, interrupted: Boolean) { utteranceEnded() }
        })
    }

    private fun bestVoice(t: TextToSpeech): Voice? = runCatching {
        val lang = Locale.getDefault().language
        t.voices.orEmpty()
            .filter { it.locale.language == lang && !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
            .maxByOrNull { it.quality * 10 - it.latency + (if (it.isNetworkConnectionRequired) 0 else 1) }
    }.getOrNull()

    private fun utteranceEnded() {
        // Music and other audio come back only after the last piece, not in the pauses between pieces.
        if (phonePending.decrementAndGet() <= 0) {
            phonePending.set(0)
            audio.abandonAudioFocusRequest(focusRequest)
            if (voices == null || !natural.speaking) notice.hide()
            restLater()
        }
    }

    /** Reading a note aloud (asked for by the person): shown as a media notification with Stop. */
    fun say(text: String, force: Boolean = false) {
        if (!prefs.ttsEnabled && !force) return
        if (force && text.length > 40) runCatching { notice.show(text) }
        naturalChoice()?.let { (v, folder, p) ->
            if (natural.lastError == null) { // after a failure, the phone voice speaks until settings change
                audio.requestAudioFocus(focusRequest)
                natural.say(text, v, folder, p, prefs.ttsRate)
                return
            }
        }
        phoneSay(text)
    }

    /** Each piece is its own utterance, followed by a silent one for its pause (see [Prosody]). */
    private fun speakNow(text: String) {
        audio.requestAudioFocus(focusRequest)
        val rate = prefs.ttsRate.coerceIn(0.5f, 2f)
        val pieces = Prosody.pieces(text, java.util.Locale.getDefault().language).ifEmpty { listOf(Prosody.Piece(text, 0)) }
        for (p in pieces) {
            phonePending.incrementAndGet()
            if (tts?.speak(p.text, TextToSpeech.QUEUE_ADD, null, UUID.randomUUID().toString()) != TextToSpeech.SUCCESS) utteranceEnded()
            if (p.pauseMs > 0) {
                phonePending.incrementAndGet()
                if (tts?.playSilentUtterance((p.pauseMs / rate).toLong(), TextToSpeech.QUEUE_ADD, UUID.randomUUID().toString()) != TextToSpeech.SUCCESS) utteranceEnded()
            }
        }
    }

    fun stop() {
        tts?.stop(); if (naturalChoice() != null) natural.stop()
        phonePending.set(0); notice.hide()
    }

    /** True while something is being spoken or waiting to be spoken. */
    fun isSpeaking(): Boolean = synchronized(this) { queue.isNotEmpty() } || tts?.isSpeaking == true ||
        (voices != null && prefs.ttsNatural && natural.speaking)

    /**
     * True while the phone is making sound, for muting the microphone. Unlike [isSpeaking] it is
     * false while a natural voice is still preparing the next sentence, so the user can talk then.
     */
    fun isAudible(): Boolean = tts?.isSpeaking == true || (voices != null && natural.playing)

    /** Re-create the engine after settings change (engine, voice, rate). */
    @Synchronized
    fun reload() {
        tts?.shutdown(); tts = null; ready = false
        if (voices != null) { natural.stop(); natural.clearError() }
        ensure()
        warmUp()
    }

    data class VoiceOption(val name: String, val label: String)

    fun engines(): List<Pair<String, String>> = runCatching {
        ensure(); tts?.engines?.map { it.name to it.label }.orEmpty()
    }.getOrDefault(emptyList())

    fun voices(): List<VoiceOption> = runCatching {
        val lang = Locale.getDefault().language
        tts?.voices.orEmpty()
            .filter { it.locale.language == lang }
            .sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.name })
            .map { v ->
                val q = when {
                    v.quality >= Voice.QUALITY_VERY_HIGH -> "very high"
                    v.quality >= Voice.QUALITY_HIGH -> "high"
                    else -> "normal"
                }
                val net = if (v.isNetworkConnectionRequired) ", online" else ""
                VoiceOption(v.name, "${v.locale.displayName} · $q$net · ${v.name}")
            }
    }.getOrDefault(emptyList())
}
