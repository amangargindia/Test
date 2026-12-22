package app.focusproject.tts

import android.content.Context
import app.focusproject.voice.downloadFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** One person a voice model can speak as. [lang] is the eSpeak language used to read the text. */
data class Persona(val id: Int, val name: String, val lang: String)

/**
 * An open-source voice that runs on the phone through sherpa-onnx. Files come from the
 * sherpa-onnx collection on Hugging Face (Apache-2.0 / MIT models).
 */
data class NaturalVoice(
    val id: String,
    val label: String,
    val note: String,
    val repo: String,
    val sizeMb: Int,
    val kind: Kind,
    val modelFile: String,
    val speakers: List<Persona>,
) {
    enum class Kind { KOKORO, VITS }
}

object NaturalVoices {
    private fun k(id: Int, name: String, lang: String = "en-us") = Persona(id, name, lang)

    val all = listOf(
        NaturalVoice(
            "kokoro", "Kokoro", "The most natural. Needs a recent phone; starts speaking after a short pause.",
            "csukuangfj/kokoro-int8-multi-lang-v1_0", 175, NaturalVoice.Kind.KOKORO, "model.int8.onnx",
            // Ids are the model's own speaker table (checked against its metadata).
            listOf(
                k(3, "Heart, American woman"), k(2, "Bella, American woman"), k(6, "Nicole, American woman (soft)"),
                k(9, "Sarah, American woman"), k(10, "Sky, American woman"), k(16, "Michael, American man"),
                k(11, "Adam, American man"), k(15, "Liam, American man"), k(13, "Eric, American man"),
                k(21, "Emma, British woman", "en"), k(22, "Isabella, British woman", "en"), k(20, "Alice, British woman", "en"),
                k(26, "George, British man", "en"), k(27, "Lewis, British man", "en"), k(24, "Daniel, British man", "en"),
                k(31, "Alpha, Hindi woman", "hi"), k(32, "Beta, Hindi woman", "hi"), k(33, "Omega, Hindi man", "hi"), k(34, "Psi, Hindi man", "hi"),
            ),
        ),
        NaturalVoice("piper-amy", "Amy (Piper)", "Natural and fast on any phone. American woman.",
            "csukuangfj/vits-piper-en_US-amy-medium", 80, NaturalVoice.Kind.VITS, "en_US-amy-medium.onnx", listOf(Persona(0, "Amy", "en-us"))),
        NaturalVoice("piper-lessac", "Lessac (Piper)", "Natural and fast on any phone. American woman, clear.",
            "csukuangfj/vits-piper-en_US-lessac-medium", 80, NaturalVoice.Kind.VITS, "en_US-lessac-medium.onnx", listOf(Persona(0, "Lessac", "en-us"))),
        NaturalVoice("piper-ryan", "Ryan (Piper)", "Natural and fast on any phone. American man.",
            "csukuangfj/vits-piper-en_US-ryan-medium", 80, NaturalVoice.Kind.VITS, "en_US-ryan-medium.onnx", listOf(Persona(0, "Ryan", "en-us"))),
        NaturalVoice("piper-alba", "Alba (Piper)", "Natural and fast on any phone. Scottish woman.",
            "csukuangfj/vits-piper-en_GB-alba-medium", 80, NaturalVoice.Kind.VITS, "en_GB-alba-medium.onnx", listOf(Persona(0, "Alba", "en"))),
    )

    fun byId(id: String?) = all.firstOrNull { it.id == id }

    /** Files a voice does not need: notes, scripts, and Kokoro's Chinese extras. */
    fun skip(path: String) = path in setOf(".gitattributes", "README.md", "LICENSE", "MODEL_CARD") || path.endsWith(".py") || path.endsWith(".sh") ||
        path.startsWith("dict/") || path.endsWith("-zh.fst") || path == "lexicon-zh.txt"

    /** A file path in a Hugging Face URL: each part encoded, spaces as %20 (eSpeak has files like "Mr serious"). */
    fun encodePath(path: String) = path.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
}

sealed interface VoiceDownload {
    data object Idle : VoiceDownload
    data class Running(val id: String, val done: Long, val total: Long) : VoiceDownload
    data class Failed(val id: String, val message: String) : VoiceDownload
}

/** Voice files on this phone, under files/voices/<id>. A voice counts as installed once ".complete" exists. */
class VoiceStore(context: Context) {
    private val appContext = context.applicationContext
    val dir = File(context.filesDir, "voices").apply { mkdirs() }
    private val _state = MutableStateFlow<VoiceDownload>(VoiceDownload.Idle)
    val state: StateFlow<VoiceDownload> = _state
    private val _changed = MutableStateFlow(0)
    val changed: StateFlow<Int> = _changed

    fun folder(v: NaturalVoice) = File(dir, v.id)
    fun installed(v: NaturalVoice) = File(folder(v), ".complete").isFile
    fun installedVoices() = NaturalVoices.all.filter(::installed)

    fun delete(v: NaturalVoice) { folder(v).deleteRecursively(); _changed.value++ }

    fun cancel() {
        androidx.work.WorkManager.getInstance(appContext).cancelUniqueWork(WORK)
        _state.value = VoiceDownload.Idle
    }

    fun download(v: NaturalVoice) {
        if (_state.value is VoiceDownload.Running) return
        _state.value = VoiceDownload.Running(v.id, 0, v.sizeMb * 1_000_000L)
        val work = androidx.work.OneTimeWorkRequestBuilder<VoiceDownloadWorker>()
            .setInputData(androidx.work.workDataOf("voice" to v.id))
            .setConstraints(androidx.work.Constraints.Builder().setRequiredNetworkType(androidx.work.NetworkType.CONNECTED).build())
            .setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        androidx.work.WorkManager.getInstance(appContext).enqueueUniqueWork(WORK, androidx.work.ExistingWorkPolicy.KEEP, work)
    }

    /** Lists the voice's files on Hugging Face and fetches those missing. Returns null on success, or the error. */
    suspend fun runDownload(v: NaturalVoice, attempt: Int, progress: (Long, Long) -> Unit): String? = try {
        val files = listFiles(v.repo).filterNot { NaturalVoices.skip(it.first) }
        if (files.none { it.first == v.modelFile }) error("The voice files have moved; update the app")
        val total = files.sumOf { it.second }
        val folder = folder(v).apply { mkdirs() }
        val have = files.sumOf { (p, size) -> File(folder, p).takeIf { it.length() == size }?.length() ?: 0L }
        if (dir.usableSpace < total - have + 20_000_000L) error("Not enough free space: ${(total - have) / 1_000_000 + 20} MB needed")
        var done = have
        _state.value = VoiceDownload.Running(v.id, done, total)
        for ((path, size) in files) {
            val target = File(folder, path)
            if (target.length() == size) continue
            target.delete()
            val before = done
            downloadFile("https://huggingface.co/${v.repo}/resolve/main/${NaturalVoices.encodePath(path)}", target) { d, _ ->
                _state.value = VoiceDownload.Running(v.id, before + d, total); progress(before + d, total)
            }
            done = before + size
            _state.value = VoiceDownload.Running(v.id, done, total); progress(done, total)
        }
        File(folder, ".complete").writeText(System.currentTimeMillis().toString())
        _state.value = VoiceDownload.Idle
        _changed.value++
        null
    } catch (t: kotlinx.coroutines.CancellationException) {
        _state.value = VoiceDownload.Idle; throw t
    } catch (t: Throwable) {
        val msg = when (t) {
            is java.net.UnknownHostException -> "No internet connection"
            is java.net.SocketTimeoutException -> "The connection is too slow or stopped"
            else -> t.message ?: t.javaClass.simpleName
        }
        android.util.Log.w("Focus", "Voice download failed (attempt $attempt)", t)
        _state.value = VoiceDownload.Failed(v.id, if (attempt < MAX_TRIES) "$msg. Trying again..." else msg)
        msg
    }

    /** (path, size) of every file in a Hugging Face model repository. */
    private fun listFiles(repo: String): List<Pair<String, Long>> {
        val c = URL("https://huggingface.co/api/models/$repo/tree/main?recursive=true").openConnection() as HttpURLConnection
        c.connectTimeout = 30_000; c.readTimeout = 60_000
        c.setRequestProperty("User-Agent", "FocusStudy/1 (Android)")
        try {
            if (c.responseCode != 200) error("The voice list could not be read (error ${c.responseCode})")
            val text = c.inputStream.bufferedReader().use { it.readText() }
            return Json.parseToJsonElement(text).jsonArray.map { it.jsonObject }
                .filter { it["type"]?.jsonPrimitive?.content == "file" }
                .map { it["path"]!!.jsonPrimitive.content to (it["size"]?.jsonPrimitive?.long ?: 0L) }
        } finally { c.disconnect() }
    }

    companion object {
        const val MAX_TRIES = 5
        private const val WORK = "natural-voice-download"
    }
}

/** Downloads a voice in the background with a progress notification; retries and resumes. */
class VoiceDownloadWorker(ctx: Context, params: androidx.work.WorkerParameters) : androidx.work.CoroutineWorker(ctx, params) {
    private val nm = ctx.getSystemService(android.app.NotificationManager::class.java)

    private fun note(text: String, done: Long, total: Long, ongoing: Boolean): android.app.Notification {
        nm.createNotificationChannel(android.app.NotificationChannel(CHANNEL, "Voice model downloads", android.app.NotificationManager.IMPORTANCE_LOW))
        val pct = if (total > 0) (done * 100 / total).toInt() else 0
        return androidx.core.app.NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(app.focusproject.R.drawable.ic_stat_timer)
            .setContentTitle("Natural voice")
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
        val v = NaturalVoices.byId(inputData.getString("voice")) ?: return Result.failure()
        runCatching { setForeground(info("Downloading ${v.label}", 0, 0)) }
        var lastShown = 0L
        for (attempt in 1..VoiceStore.MAX_TRIES) {
            val err = app.voices.runDownload(v, attempt) { done, total ->
                val now = System.currentTimeMillis()
                if (now - lastShown > 1000) {
                    lastShown = now
                    runCatching { nm.notify(NOTE_ID, note("${v.label}: ${done / 1_000_000} of ${total / 1_000_000} MB", done, total, true)) }
                }
            }
            if (err == null) {
                // Switch to it if no natural voice was in use yet.
                if (NaturalVoices.byId(app.prefs.naturalVoice)?.let(app.voices::installed) != true) {
                    app.prefs.naturalVoice = v.id; app.prefs.naturalSpeaker = v.speakers.first().id
                }
                nm.notify(DONE_ID, note("${v.label} is ready.", 0, 0, false))
                return Result.success()
            }
            if ("space" in err || "moved" in err) break
            kotlinx.coroutines.delay(5_000L * attempt)
        }
        val msg = (app.voices.state.value as? VoiceDownload.Failed)?.message?.removeSuffix(". Trying again...") ?: "Download failed"
        nm.notify(DONE_ID, note("Download failed: $msg. Open Settings, Spoken coach to try again; it continues where it stopped.", 0, 0, false))
        return Result.failure()
    }

    companion object {
        const val CHANNEL = "models"
        const val NOTE_ID = 4311
        const val DONE_ID = 4312
    }
}
