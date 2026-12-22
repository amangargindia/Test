package app.focusproject.cloud

import app.focusproject.backup.BackupManager
import android.content.Context
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.focusproject.FocusApp
import app.focusproject.power.Changes
import app.focusproject.power.WorkLog
import app.focusproject.study.AiSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/** Where the shared document lives: RusReader's Supabase function. Read and written with compare-and-set. */
interface StackCloud {
    class Doc(val content: JsonObject?, val updatedAt: String?)
    /** Throws [CloudError] on failure. */
    fun get(): Doc
    /** Returns the new updatedAt, or null when someone else wrote first (conflict). */
    fun put(content: JsonObject, base: String?): String?
}

class CloudError(message: String) : Exception(message)

class SupabaseStack(private val token: String, private val base: String = CloudSync.URL) : StackCloud {
    private fun open(url: String, method: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = method; connectTimeout = 30_000; readTimeout = 60_000
        setRequestProperty("x-lexi-token", token)
        setRequestProperty("Accept", "application/json")
    }

    private fun HttpURLConnection.read(): Pair<Int, String> {
        val code = responseCode
        val text = (if (code in 200..299) inputStream else errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        return code to text
    }

    private fun fail(code: Int, text: String): Nothing = throw CloudError(
        when (code) {
            401, 403 -> "The sync key was refused. Paste the same GitHub token Rus Reader uses."
            404 -> "The sync service was not found."
            else -> "Sync service error $code" + (runCatching { Json.parseToJsonElement(text).jsonObject["error"]?.let { " (${(it as? JsonPrimitive)?.contentOrNull})" } }.getOrNull() ?: "")
        })

    override fun get(): StackCloud.Doc {
        val (code, text) = open("$base?doc=stack", "GET").read()
        if (code !in 200..299) fail(code, text)
        val o = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrElse { throw CloudError("The sync service sent something unreadable.") }
        val content = o["content"] as? JsonObject
        return StackCloud.Doc(content, (o["updatedAt"] as? JsonPrimitive)?.contentOrNull)
    }

    override fun put(content: JsonObject, base: String?): String? {
        val body = buildJsonObject {
            put("doc", "stack"); put("content", content)
            put("baseUpdatedAt", base?.let { JsonPrimitive(it) } ?: JsonNull)
        }.toString()
        val c = open(this.base, "POST").apply { doOutput = true; setRequestProperty("Content-Type", "application/json") }
        c.outputStream.use { it.write(body.toByteArray()) }
        val (code, text) = c.read()
        if (code == 409) return null
        if (code !in 200..299) fail(code, text)
        return runCatching { (Json.parseToJsonElement(text).jsonObject["updatedAt"] as? JsonPrimitive)?.contentOrNull }.getOrNull() ?: ""
    }
}

/**
 * Keeps this phone's flashcards and notes in step with the Kindle (RusReader plugin) through the shared "stack"
 * document in Supabase. See [StackDoc] for the rules. Runs in the background and from Settings.
 */
class CloudSync(private val app: FocusApp, private val cloudFor: (String) -> StackCloud = { SupabaseStack(it) }) {
    private val prefs get() = app.prefs
    private val secrets = app.getSharedPreferences(AiSettings.SECRETS_FILE, Context.MODE_PRIVATE)
    private val lock = Mutex()

    var token: String
        get() = secrets.getString("cloudToken", "") ?: ""
        set(v) = secrets.edit { putString("cloudToken", v.trim()) }

    /** Syncs once. Returns null on success, otherwise a message for the person. */
    suspend fun syncNow(): String? = lock.withLock {
        withContext(Dispatchers.IO) {
            val key = token
            if (key.isBlank()) return@withContext "Add the sync key first."
            if (app.startupProblem != null) return@withContext BackupManager.WAITING
            fresh = false
            val seen = app.changes.news(WorkLog.CLOUD, Changes.STUDY, Changes.NOTES)
            val error = runCatching { run(cloudFor(key)) }.exceptionOrNull()?.let { (it as? CloudError)?.message ?: "Sync failed: ${it.message ?: it::class.simpleName}" }
            if (error == null) {
                prefs.cloudLastOk = System.currentTimeMillis(); prefs.cloudLastError = null
                prefs.cloudQuiet = if (fresh) 0 else (prefs.cloudQuiet + 1).coerceAtMost(3)
                seen?.let { app.changes.done(WorkLog.CLOUD, it) }
            } else prefs.cloudLastError = error
            error
        }
    }

    /** Whether the running sync moved anything. */
    private var fresh = false

    /**
     * Whether a sync in the background is worth going on the network for. Something changed here: yes. Otherwise each one
     * that found nothing makes the next wait twice as long, up to six hours; opening Focus always looks.
     */
    fun due(now: Long = System.currentTimeMillis()): Boolean {
        if (app.changes.news(WorkLog.CLOUD, Changes.STUDY, Changes.NOTES) != null) return true
        val wait = (prefs.cloudEveryHours.coerceAtLeast(1) * 3_600_000L shl prefs.cloudQuiet.coerceIn(0, 3)).coerceAtMost(maxOf(6, prefs.cloudEveryHours) * 3_600_000L)
        return now - prefs.cloudLastOk !in 0 until wait - 10 * 60_000L
    }

    internal suspend fun run(cloud: StackCloud) {
        var rounds = 0
        repeat(4) {
            val remote = cloud.get()
            val local = app.repo.cloudLocal()
            val r = StackDoc.merge(remote.content, local)
            if (r.docChanged && cloud.put(r.doc, remote.updatedAt) == null) return@repeat   // someone wrote first: read again
            if (r.localChanges > 0) app.repo.cloudApply(r.decks, r.cards, r.notes, r.answers)
            if (r.docChanged || r.localChanges > 0) fresh = true
            // Kindle answers were replayed through FSRS: one more round sends the new schedule to the Kindle.
            if (r.answers.isNotEmpty() && rounds++ == 0) return@repeat
            return
        }
        throw CloudError("The Kindle and this phone kept writing at the same moment. Try again.")
    }

    fun schedule() {
        if (!prefs.cloudEnabled) { WorkManager.getInstance(app).cancelUniqueWork(PERIODIC); return }
        val net = if (prefs.cloudWifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val work = PeriodicWorkRequestBuilder<CloudWorker>(prefs.cloudEveryHours.coerceAtLeast(1).toLong(), TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(net).setRequiresBatteryNotLow(true).build())
            .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .setInputData(androidx.work.workDataOf(IF_DUE to true))
            .build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, work)
    }

    fun runSoon() {
        if (!prefs.cloudEnabled) return
        val net = if (prefs.cloudWifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val work = OneTimeWorkRequestBuilder<CloudWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(net).build()).build()
        WorkManager.getInstance(app).enqueueUniqueWork(ONCE, ExistingWorkPolicy.REPLACE, work)
    }

    private var lastOpenSync = 0L
    /** Called when the app comes to the front: a sync, unless one ran in the last five minutes. */
    fun onAppOpened() {
        if (!prefs.cloudEnabled || !prefs.cloudOnOpen || token.isBlank()) return
        val now = System.currentTimeMillis()
        if (now - lastOpenSync < 5 * 60_000 || now - prefs.cloudLastOk < 5 * 60_000) return
        lastOpenSync = now
        runSoon()
    }

    companion object {
        const val URL = "https://hwttvokywncjuohcwrcb.supabase.co/functions/v1/leximeter-sync"
        internal const val IF_DUE = "ifDue"
        private const val PERIODIC = "cloud-sync"
        private const val ONCE = "cloud-sync-now"
    }
}

class CloudWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as FocusApp
        if (!app.prefs.cloudEnabled || (inputData.getBoolean(CloudSync.IF_DUE, false) && !app.cloud.due())) return Result.success()
        val error = app.workLog.time(WorkLog.CLOUD) { app.cloud.syncNow() } ?: return Result.success()
        return if ("refused" in error || "Add the sync key" in error) Result.success() else Result.retry()
    }
}
