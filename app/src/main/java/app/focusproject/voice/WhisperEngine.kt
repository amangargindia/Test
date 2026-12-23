package app.focusproject.voice

import android.os.Build
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Result of one phrase: the text and the language Whisper heard. */
data class Transcript(val text: String, val language: String)

/**
 * Runs Whisper on this phone. One model is loaded at a time and all work happens on one
 * background thread, so phrases are written in the order they were spoken.
 */
class WhisperEngine(private val store: ModelStore) {
    @OptIn(ExperimentalCoroutinesApi::class)
    private val thread = Dispatchers.IO.limitedParallelism(1)
    private val lock = Mutex()
    private var ptr = 0L
    private var loadedPath: String? = null
    private var loadedFlash = true

    /** Null if Whisper can run here, otherwise why not. */
    val unsupportedReason: String? by lazy {
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
        when {
            abi != "arm64-v8a" && abi != "x86_64" -> "Whisper needs a 64-bit phone"
            abi == "arm64-v8a" && !cpuHasFeatures("asimdhp", "asimddp") ->
                "This phone's processor is older than 2018 and too slow for Whisper. Use the phone's recogniser in Voice settings."
            !libraryLoaded -> "The Whisper library could not be loaded"
            else -> null
        }
    }

    private val libraryLoaded: Boolean by lazy { runCatching { System.loadLibrary("focuswhisper") }.isSuccess }

    private fun cpuHasFeatures(vararg names: String): Boolean = runCatching {
        val features = File("/proc/cpuinfo").readLines().firstOrNull { it.startsWith("Features") }?.substringAfter(':')?.trim()?.split(' ').orEmpty().toSet()
        names.all { it in features }
    }.getOrDefault(true)

    fun systemInfo(): String = if (unsupportedReason == null) runCatching { WhisperNative.systemInfo() }.getOrDefault("") else ""

    private fun ensureLoaded(cfg: VoiceConfig): Long {
        unsupportedReason?.let { error(it) }
        val model = WhisperModels.byId(cfg.model) ?: error("Choose a Whisper model in Voice settings")
        val file = store.file(model)
        if (!file.isFile) error("The ${model.label} model is not downloaded")
        if (ptr != 0L && loadedPath == file.path && loadedFlash == cfg.flashAttention) return ptr
        release()
        ptr = WhisperNative.init(file.path, cfg.flashAttention)
        if (ptr == 0L) error("The model file could not be opened. Delete and download it again.")
        loadedPath = file.path; loadedFlash = cfg.flashAttention
        return ptr
    }

    /** Loads the model ahead of time so the first phrase is quick. */
    suspend fun warmUp(cfg: VoiceConfig) = withContext(thread) { lock.withLock { runCatching { ensureLoaded(cfg) } } }

    suspend fun transcribe(audio: FloatArray, cfg: VoiceConfig): Transcript? = withContext(thread) {
        lock.withLock {
            val p = ensureLoaded(cfg)
            val threads = if (cfg.threads > 0) cfg.threads else defaultThreads()
            val vad = if (cfg.vad && store.vadFile.isFile) store.vadFile.path else null
            // fastMode shrinks the audio window to the phrase length (at least 384 of 1500 frames).
            val audioCtx = if (cfg.fastMode) (audio.size / 160 / 2 + 64).coerceIn(384, 1500) else 0
            val englishOnly = WhisperModels.byId(cfg.model)?.englishOnly == true
            val raw = WhisperNative.transcribe(
                p, audio, threads, if (englishOnly) "en" else cfg.language, cfg.translate && !englishOnly,
                cfg.beamSize, cfg.bestOf, cfg.temperature, cfg.temperatureInc, cfg.prompt.ifBlank { null },
                cfg.suppressNonSpeech, cfg.noSpeechThreshold, vad, cfg.vadThreshold, audioCtx,
            ) ?: return@withLock null
            val lang = raw.substringBefore('\n')
            Transcript(clean(raw.substringAfter('\n')), lang)
        }.also { if (!cfg.keepLoaded) release() }
    }

    /** Stops a phrase that is being transcribed. */
    fun abort() { if (ptr != 0L) WhisperNative.abort(ptr) }

    /** Lets the model go when no phrase is being written; the next phrase loads it again. */
    suspend fun rest() = withContext(thread) { if (lock.tryLock()) try { release() } finally { lock.unlock() } }

    fun release() {
        if (ptr != 0L) { WhisperNative.free(ptr); ptr = 0L; loadedPath = null }
    }

    companion object {
        /**
         * Whisper runs best on the phone's fast cores; past four threads the slow cores join in and
         * every phrase waits for them.
         */
        fun defaultThreads(): Int = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

        /** Whisper writes "[BLANK_AUDIO]" or "(music)" for non-speech, and sometimes leading spaces. */
        fun clean(text: String): String = text
            .replace(Regex("""\[[A-Z _]+]"""), "")
            .replace(Regex("""^\s*\((?:music|silence|inaudible|applause|laughs?|coughs?)\)\s*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}
