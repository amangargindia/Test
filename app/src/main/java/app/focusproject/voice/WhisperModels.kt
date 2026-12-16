package app.focusproject.voice

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

/** A Whisper model file that can be downloaded. Sizes are in megabytes. */
data class WhisperModel(val id: String, val label: String, val sizeMb: Int, val englishOnly: Boolean, val note: String) {
    val file get() = "ggml-$id.bin"
    val url get() = "${WhisperModels.BASE}/$file"
}

object WhisperModels {
    const val BASE = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main"
    const val VAD_URL = "https://huggingface.co/ggml-org/whisper-vad/resolve/main/ggml-silero-v5.1.2.bin"
    const val VAD_FILE = "ggml-silero-v5.1.2.bin"
    const val RECOMMENDED = "small-q5_1"

    val all = listOf(
        WhisperModel("tiny-q5_1", "Tiny", 32, false, "Fastest, rough accuracy"),
        WhisperModel("tiny.en-q5_1", "Tiny, English only", 32, true, "Fastest, rough accuracy"),
        WhisperModel("base-q5_1", "Base", 60, false, "Fast, fair accuracy"),
        WhisperModel("base.en-q5_1", "Base, English only", 60, true, "Fast, fair accuracy"),
        WhisperModel("small-q5_1", "Small", 190, false, "Recommended balance of speed and accuracy"),
        WhisperModel("small.en-q5_1", "Small, English only", 190, true, "Recommended for English only"),
        WhisperModel("medium-q5_0", "Medium", 539, false, "Accurate, slow on most phones"),
        WhisperModel("medium.en-q5_0", "Medium, English only", 539, true, "Accurate, slow on most phones"),
        WhisperModel("large-v3-turbo-q5_0", "Large v3 Turbo", 574, false, "Most accurate; needs a fast phone"),
        WhisperModel("large-v3-turbo-q8_0", "Large v3 Turbo (higher precision)", 874, false, "Most accurate; needs a fast phone with 8 GB memory"),
    )

    fun byId(id: String?) = all.firstOrNull { it.id == id }
}

sealed interface DownloadState {
    data object Idle : DownloadState
    data class Running(val id: String, val done: Long, val total: Long) : DownloadState
    data class Failed(val id: String, val message: String) : DownloadState
}

/**
 * Model files on this phone, under files/whisper. Downloads resume where they stopped and only
 * become visible once complete, so a half-downloaded model is never loaded.
 */
class ModelStore(context: Context, private val scope: CoroutineScope) {
    val dir = File(context.filesDir, "whisper").apply { mkdirs() }
    private val _state = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val state: StateFlow<DownloadState> = _state
    private val _changed = MutableStateFlow(0)
    /** Bumps when a file is added or removed. */
    val changed: StateFlow<Int> = _changed
    private var job: Job? = null

    fun file(m: WhisperModel) = File(dir, m.file)
    fun installed(m: WhisperModel) = file(m).isFile
    fun installedModels() = WhisperModels.all.filter(::installed)
    val vadFile get() = File(dir, WhisperModels.VAD_FILE)

    fun delete(m: WhisperModel) { file(m).delete(); File(dir, m.file + ".part").delete(); _changed.value++ }

    fun cancel() { job?.cancel(); _state.value = DownloadState.Idle }

    /** Starts downloading [m] (and the voice detector) unless a download is running. [onDone] runs on success. */
    fun download(m: WhisperModel, onDone: () -> Unit = {}) {
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.IO) {
            try {
                if (!vadFile.isFile) runCatching { fetch(WhisperModels.VAD_URL, vadFile, m.id) }
                fetch(m.url, file(m), m.id)
                _state.value = DownloadState.Idle
                _changed.value++
                onDone()
            } catch (t: Throwable) {
                if (isActive) _state.value = DownloadState.Failed(m.id, t.message ?: t.javaClass.simpleName)
            }
        }
    }

    private suspend fun fetch(url: String, target: File, id: String) {
        val part = File(target.path + ".part")
        var location = url
        repeat(6) { // follow redirects ourselves, keeping the Range header
            val have = if (part.exists()) part.length() else 0L
            val c = (URL(location).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000; readTimeout = 30_000
                setRequestProperty("User-Agent", "FocusStudy/1 (Android)")
                if (have > 0) setRequestProperty("Range", "bytes=$have-")
            }
            when (val code = c.responseCode) {
                in 300..399 -> { location = URL(URL(location), c.getHeaderField("Location")).toString(); c.disconnect(); return@repeat }
                416 -> { c.disconnect(); part.renameTo(target); return } // already complete
                200, 206 -> {
                    val resume = code == 206
                    val start = if (resume) have else 0L
                    val total = start + c.contentLengthLong.coerceAtLeast(0)
                    RandomAccessFile(part, "rw").use { out ->
                        if (!resume) out.setLength(0)
                        out.seek(start)
                        c.inputStream.use { input ->
                            val buf = ByteArray(256 * 1024)
                            var done = start
                            var last = 0L
                            while (true) {
                                if (!kotlinx.coroutines.currentCoroutineContext().isActive) throw kotlinx.coroutines.CancellationException()
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                done += n
                                if (done - last > 512 * 1024) { last = done; _state.value = DownloadState.Running(id, done, total) }
                            }
                            if (total > 0 && done < total) error("Download stopped early; try again to continue")
                        }
                    }
                    if (!part.renameTo(target)) error("Could not save the model")
                    return
                }
                else -> { c.disconnect(); error("Server answered $code") }
            }
        }
        error("Too many redirects")
    }
}
