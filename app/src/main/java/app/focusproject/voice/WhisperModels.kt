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
    private val appContext = context.applicationContext
    private val prefs = (appContext as? app.focusproject.FocusApp)?.prefs ?: app.focusproject.data.Prefs(appContext)
    val dir = File(context.filesDir, "whisper").apply { mkdirs() }
    private val _state = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val state: StateFlow<DownloadState> = _state
    private val _changed = MutableStateFlow(0)
    /** Bumps when a file is added or removed. */
    val changed: StateFlow<Int> = _changed
    private var job: Job? = null

    companion object {
        const val MAX_TRIES = 5
        private const val WORK = "whisper-model-download"
    }

    fun file(m: WhisperModel) = File(dir, m.file)
    fun installed(m: WhisperModel) = file(m).isFile
    fun installedModels() = WhisperModels.all.filter(::installed)
    val vadFile get() = File(dir, WhisperModels.VAD_FILE)

    fun delete(m: WhisperModel) { file(m).delete(); File(dir, m.file + ".part").delete(); _changed.value++ }

    fun cancel() {
        androidx.work.WorkManager.getInstance(appContext).cancelUniqueWork(WORK)
        job?.cancel(); _state.value = DownloadState.Idle
    }

    /**
     * Downloads [m] (and the voice detector) in a background job with a progress notification, so it
     * carries on with the screen off or the app closed. It retries and resumes on its own.
     */
    fun download(m: WhisperModel, @Suppress("UNUSED_PARAMETER") onDone: () -> Unit = {}) {
        if (_state.value is DownloadState.Running) return
        _state.value = DownloadState.Running(m.id, 0, m.sizeMb * 1_000_000L)
        val work = androidx.work.OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setInputData(androidx.work.workDataOf("model" to m.id))
            .setConstraints(androidx.work.Constraints.Builder().setRequiredNetworkType(androidx.work.NetworkType.CONNECTED).build())
            .setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        androidx.work.WorkManager.getInstance(appContext).enqueueUniqueWork(WORK, androidx.work.ExistingWorkPolicy.KEEP, work)
    }

    /** The download itself, run by [ModelDownloadWorker]. Returns null on success, or the error. */
    suspend fun runDownload(m: WhisperModel, attempt: Int, progress: (Long, Long) -> Unit): String? {
        _state.value = DownloadState.Running(m.id, File(file(m).path + ".part").length(), m.sizeMb * 1_000_000L)
        return try {
            val free = dir.usableSpace
            val need = m.sizeMb * 1_000_000L - File(file(m).path + ".part").length() + 20_000_000L
            if (free < need) error("Not enough free space: ${need / 1_000_000} MB needed, ${free / 1_000_000} MB free")
            if (!vadFile.isFile) runCatching { fetch(WhisperModels.VAD_URL, vadFile, m.id, null) }
            fetch(m.url, file(m), m.id, progress)
            // Use the new model unless one that is already downloaded is selected.
            val cfg = VoiceConfig.load(prefs)
            val current = WhisperModels.byId(cfg.model)
            if (current == null || !installed(current))
                VoiceConfig.save(prefs, cfg.copy(model = m.id, engine = VoiceConfig.ENGINE_WHISPER))
            _state.value = DownloadState.Idle
            _changed.value++
            null
        } catch (t: kotlinx.coroutines.CancellationException) {
            _state.value = DownloadState.Idle; throw t
        } catch (t: Throwable) {
            val msg = describe(t)
            android.util.Log.w("Focus", "Model download failed (attempt $attempt)", t)
            _state.value = DownloadState.Failed(m.id, if (attempt < MAX_TRIES) "$msg. Trying again..." else msg)
            msg
        }
    }

    private fun describe(t: Throwable): String = when (t) {
        is java.net.UnknownHostException -> "No internet connection (could not reach ${t.message ?: "the server"})"
        is java.net.SocketTimeoutException -> "The connection is too slow or stopped"
        is javax.net.ssl.SSLException -> "Secure connection failed: ${t.message}"
        is java.io.IOException -> t.message?.let { "Network error: $it" } ?: "Network error (${t.javaClass.simpleName})"
        else -> t.message ?: t.javaClass.simpleName
    }

    private suspend fun fetch(url: String, target: File, id: String, progress: ((Long, Long) -> Unit)?) =
        downloadFile(url, target) { done, total -> if (progress != null) { _state.value = DownloadState.Running(id, done, total); progress(done, total) } }
}

/**
 * Downloads [url] to [target], resuming a ".part" file left by an earlier try and following
 * redirects by hand so the Range header is kept. The file only appears once it is complete.
 */
suspend fun downloadFile(url: String, target: File, progress: ((Long, Long) -> Unit)? = null) {
    val part = File(target.path + ".part")
    target.parentFile?.mkdirs()
    var location = url
    repeat(6) { // follow redirects ourselves, keeping the Range header
        val have = if (part.exists()) part.length() else 0L
        val c = (URL(location).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 30_000; readTimeout = 90_000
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
                            if (done - last > 256 * 1024) { last = done; progress?.invoke(done, total) }
                        }
                        if (total > 0 && done < total) error("Download stopped early; try again to continue")
                    }
                }
                if (!part.renameTo(target)) error("Could not save the file")
                return
            }
            else -> { c.disconnect(); error(if (code == 404) "File not found on the server (404)" else "Server answered $code") }
        }
    }
    error("Too many redirects")
}

/** Runs a model download in the background with a progress notification; retries and resumes. */
class ModelDownloadWorker(ctx: Context, params: androidx.work.WorkerParameters) : androidx.work.CoroutineWorker(ctx, params) {
    private val nm = ctx.getSystemService(android.app.NotificationManager::class.java)

    private fun note(text: String, done: Long, total: Long, ongoing: Boolean): android.app.Notification {
        nm.createNotificationChannel(android.app.NotificationChannel(CHANNEL, "Voice model downloads", android.app.NotificationManager.IMPORTANCE_LOW))
        val pct = if (total > 0) (done * 100 / total).toInt() else 0
        return androidx.core.app.NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(app.focusproject.R.drawable.ic_stat_timer)
            .setContentTitle("Whisper voice model")
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .apply { if (ongoing) setProgress(100, pct, total <= 0) }
            .build()
    }

    private fun info(text: String, done: Long, total: Long) = androidx.work.ForegroundInfo(
        NOTE_ID, note(text, done, total, true),
        if (android.os.Build.VERSION.SDK_INT >= 29) android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
    )

    override suspend fun getForegroundInfo() = info("Starting download", 0, 0)

    override suspend fun doWork(): Result {
        val app = applicationContext as app.focusproject.FocusApp
        val m = WhisperModels.byId(inputData.getString("model")) ?: return Result.failure()
        runCatching { setForeground(info("Downloading ${m.label}", 0, 0)) }
        var lastShown = 0L
        for (attempt in 1..ModelStore.MAX_TRIES) {
            val err = app.models.runDownload(m, attempt) { done, total ->
                val now = System.currentTimeMillis()
                if (now - lastShown > 1000) {
                    lastShown = now
                    runCatching { nm.notify(NOTE_ID, note("${m.label}: ${done / 1_000_000} of ${total / 1_000_000} MB", done, total, true)) }
                }
            }
            if (err == null) {
                nm.notify(DONE_ID, note("${m.label} is ready. Voice typing works offline now.", 0, 0, false))
                return Result.success()
            }
            if ("space" in err || "404" in err) break
            kotlinx.coroutines.delay(5_000L * attempt)
        }
        val msg = (app.models.state.value as? DownloadState.Failed)?.message?.removeSuffix(". Trying again...") ?: "Download failed"
        nm.notify(DONE_ID, note("Download failed: $msg. Open Voice settings to try again; it continues where it stopped.", 0, 0, false))
        return Result.failure()
    }

    companion object {
        const val CHANNEL = "models"
        const val NOTE_ID = 4301
        const val DONE_ID = 4302
    }
}
