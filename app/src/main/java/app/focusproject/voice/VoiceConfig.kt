package app.focusproject.voice

import app.focusproject.data.Prefs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale

/** Every voice typing setting. Defaults suit dictating study notes on a mid-range phone. */
@Serializable
data class VoiceConfig(
    /** "whisper" (on this phone) or "android" (the phone's own recogniser). */
    val engine: String = ENGINE_WHISPER,
    /** Id from [WhisperModels.all]; null until one is downloaded and chosen. */
    val model: String? = null,
    /**
     * Spoken language code, or "auto" to detect it each time. Detection on short phrases often
     * guesses wrong and writes nonsense, so the phone's language is the default.
     */
    val language: String = phoneLanguage(),
    /** Write English whatever language is spoken. */
    val translate: Boolean = false,
    /** CPU threads; 0 picks a good number for this phone. */
    val threads: Int = 0,
    /** 1 is greedy decoding (fastest); 2 to 8 is beam search (slower, a little more accurate). */
    val beamSize: Int = 1,
    /** Candidates tried when greedy decoding falls back to sampling. */
    val bestOf: Int = 2,
    val temperature: Float = 0f,
    /** Raised by this much and retried when the text looks wrong; 0 turns retries off. */
    val temperatureInc: Float = 0.2f,
    /** Words and spellings to expect, such as subject terms and names. */
    val prompt: String = "",
    /** Do not write sounds such as [music] or (coughs). */
    val suppressNonSpeech: Boolean = true,
    /** Above this probability a phrase is treated as silence. */
    val noSpeechThreshold: Float = 0.6f,
    /** Use the Silero voice detector (a 1 MB download) to skip silence inside a phrase. */
    val vad: Boolean = false,
    val vadThreshold: Float = 0.5f,
    /** A pause this long ends a phrase, which is then written. */
    val pauseMs: Int = 900,
    /** A phrase is written after this long even without a pause. */
    val maxPhraseSeconds: Int = 20,
    /** How far above background noise counts as speech, in decibels. Lower hears quieter voices. */
    val sensitivityDb: Float = 9f,
    /** Faster attention maths; turn off only if text comes out garbled. */
    val flashAttention: Boolean = true,
    /** Trade a little accuracy for speed on short phrases. */
    val fastMode: Boolean = false,
    /** Keep the model in memory between dictations (faster start, uses memory). */
    val keepLoaded: Boolean = true,
    /** Read the recognised phrase aloud in the flashcard assistant. */
    val speakBack: Boolean = true,
    /** Which microphone to record from: see [Mics.choices]. */
    val mic: String = Mics.AUTO,
    /** Settings format; older saved settings are brought up to date on load. */
    val version: Int = CURRENT,
) {
    companion object {
        const val ENGINE_WHISPER = "whisper"
        const val ENGINE_ANDROID = "android"
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        const val CURRENT = 2

        fun load(prefs: Prefs): VoiceConfig =
            prefs.voiceJson?.let { runCatching { upgrade(json.decodeFromString(serializer(), it.withVersion())) }.getOrNull() } ?: VoiceConfig()

        /** Saved settings without a version are version 1. */
        private fun String.withVersion() = if ("\"version\"" in this) this else trimEnd().removeSuffix("}") + ",\"version\":1}"

        /**
         * Version 1 detected the language of every phrase, which wrote random words on short
         * phrases; it now uses the phone's language unless chosen again.
         */
        fun upgrade(c: VoiceConfig): VoiceConfig {
            var u = c
            if (u.version < 2) u = u.copy(language = if (u.language == "auto") phoneLanguage() else u.language, version = 2)
            return u
        }

        /** The phone's language if Whisper knows it, else English. */
        fun phoneLanguage(): String = when (val l = Locale.getDefault().language) { "iw" -> "he"; "in" -> "id"; "ji" -> "yi"; else -> l }.let { if (it in languages) it else "en" }

        fun save(prefs: Prefs, c: VoiceConfig) { prefs.voiceJson = json.encodeToString(serializer(), c) }

        /** Languages Whisper knows, by code. */
        val languages: List<String> = ("en zh de es ru ko fr ja pt tr pl ca nl ar sv it id hi fi vi he uk el ms cs ro da hu ta no th ur hr bg lt la mi ml " +
            "cy sk te fa lv bn sr az sl kn et mk br eu is hy ne mn bs kk sq sw gl mr pa si km sn yo so af oc ka be tg sd gu am yi lo uz fo ht ps tk " +
            "nn mt sa lb my bo tl mg as tt haw ln ha ba jw su yue").split(" ")

        fun languageName(code: String): String = when (code) {
            "auto" -> "Detect automatically"
            "jw" -> "Javanese"
            "yue" -> "Cantonese"
            "haw" -> "Hawaiian"
            else -> Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH).ifBlank { code }
        }
    }
}
