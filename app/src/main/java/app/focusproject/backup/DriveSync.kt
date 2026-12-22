package app.focusproject.backup

import app.focusproject.ui.screens.SourceFiles
import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.focusproject.study.AiSettings
import app.focusproject.BuildConfig
import app.focusproject.FocusApp
import app.focusproject.data.Repository
import app.focusproject.data.Snapshot
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import app.focusproject.notes.Attachments
import java.util.zip.ZipOutputStream
import kotlin.coroutines.resume

/**
 * Automatic backup to the user's Google Drive, in a folder named "Focus backups".
 *
 * Each run uploads one zip with everything needed to rebuild the app's state on a new phone
 * (data.json: every project, task, session, note, card and review; settings.json: every setting;
 * the raw settings files), replaces focus-latest.zip, and uploads the installed app file (APK)
 * once per version, so the app itself can be reinstalled from Drive. Whisper voice models are
 * left out: they are downloaded again from Voice settings.
 *
 * Only the drive.file permission is asked for: the app sees just the files it created.
 */
class DriveSync(private val app: FocusApp) {
    private val prefs = app.prefs
    private val mutex = Mutex()

    data class Remote(val id: String, val name: String, val size: Long, val modified: String)

    class NeedsConsent(val intent: android.app.PendingIntent?) : Exception("Google Drive needs your permission again. Open Settings and tap Connect Google Drive.")

    // ---------------------------------------------------------------- authorization

    private fun request() = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE))).build()

    /** Starts the consent flow from a screen. [onResult] gets null on success or an error message. */
    fun connect(activity: Activity, launch: (android.content.IntentSender) -> Unit, onResult: (String?) -> Unit) {
        Identity.getAuthorizationClient(activity).authorize(request())
            .addOnSuccessListener { r ->
                val pi = r.pendingIntent
                if (r.hasResolution() && pi != null) launch(pi.intentSender)
                else if (r.accessToken != null) { prefs.driveEnabled = true; prefs.driveLastError = null; schedule(); runSoon(); onResult(null) }
                else onResult("Google did not return access")
            }
            .addOnFailureListener { onResult(explain(it)) }
    }

    /** Call with the result of the consent screen started by [connect]. */
    fun onConsent(context: Context, data: Intent?): String? = try {
        val r: AuthorizationResult = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
        if (r.accessToken == null) "Google did not return access" else {
            prefs.driveEnabled = true; prefs.driveLastError = null; schedule(); runSoon(); null
        }
    } catch (t: Throwable) { explain(t) }

    fun disconnect() {
        prefs.driveEnabled = false
        WorkManager.getInstance(app).cancelUniqueWork(PERIODIC)
    }

    /** A fresh access token without any screen, or [NeedsConsent] when the user must approve again. */
    private suspend fun token(): String = suspendCancellableCoroutine { cont ->
        Identity.getAuthorizationClient(app).authorize(request())
            .addOnSuccessListener { r ->
                val t = r.accessToken
                if (r.hasResolution() || t == null) cont.resumeWith(Result.failure(NeedsConsent(r.pendingIntent)))
                else cont.resume(t)
            }
            .addOnFailureListener { cont.resumeWith(Result.failure(Exception(explain(it)))) }
    }

    private fun explain(t: Throwable): String {
        val m = t.message.orEmpty()
        return when {
            "UNREGISTERED_ON_API_CONSOLE" in m || m.startsWith("8:") || "[8]" in m ->
                "Google does not know this build of the app (error 8, UNREGISTERED_ON_API_CONSOLE). In Google Cloud Console, in the project that has the Drive API turned on, create an OAuth client of type Android with package app.focusproject and this app's signing SHA-1, and add your Google account as a test user on the consent screen. The SHA-1 is in docs/DRIVE_SIGN_IN.md."
            "10:" in m || "DEVELOPER_ERROR" in m -> "Google rejected this app. The app's Google Cloud OAuth client is not set up yet (package app.focusproject and the signing SHA-1)."
            "7:" in m || "NETWORK" in m -> "No connection to Google"
            else -> m.ifBlank { t.javaClass.simpleName }
        }
    }

    // ---------------------------------------------------------------- backup

    /** Runs one backup now. Returns null when it worked, otherwise what went wrong. */
    suspend fun backupNow(): String? = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                val drive = Api(token())
                val folder = folder(drive)
                val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date())
                val zip = File(app.cacheDir, "focus-drive.zip")
                writeZip(zip)
                val existing = drive.list(folder)
                drive.upload(folder, "focus-$stamp.zip", "application/zip", zip, null)
                drive.upload(folder, LATEST, "application/zip", zip, existing.firstOrNull { it.name == LATEST }?.id)
                zip.delete()

                val apkName = "Focus-${BuildConfig.VERSION_NAME}-${BuildConfig.VERSION_CODE}.apk"
                if (existing.none { it.name == apkName }) {
                    val apk = File(app.applicationInfo.sourceDir)
                    drive.upload(folder, apkName, "application/vnd.android.package-archive", apk, null)
                    prefs.driveApkName = apkName
                }
                // Keep the newest 30 dated backups and the newest 3 app files.
                val now = drive.list(folder)
                now.filter { it.name.startsWith("focus-") && it.name != LATEST }.sortedByDescending { it.name }.drop(KEEP_BACKUPS).forEach { drive.delete(it.id) }
                now.filter { it.name.endsWith(".apk") }.sortedByDescending { it.modified }.drop(KEEP_APKS).forEach { drive.delete(it.id) }
                prefs.driveLastOk = System.currentTimeMillis()
                prefs.driveLastError = null
                null
            } catch (t: Throwable) {
                val msg = t.message ?: t.javaClass.simpleName
                prefs.driveLastError = msg
                msg
            }
        }
    }

    private fun writeZip(out: File) {
        val snap = kotlinx.coroutines.runBlocking { app.repo.snapshot(BuildConfig.VERSION_NAME) }
        ZipOutputStream(out.outputStream().buffered()).use { z ->
            fun add(name: String, bytes: ByteArray) { z.putNextEntry(ZipEntry(name)); z.write(bytes); z.closeEntry() }
            add("data.json", Repository.json.encodeToString(Snapshot.serializer(), snap).toByteArray())
            add("settings.json", prefs.exportAll().toString().toByteArray())
            File(app.applicationInfo.dataDir, "shared_prefs").listFiles().orEmpty().filter { it.isFile && it.name != "${AiSettings.SECRETS_FILE}.xml" }.forEach { add("shared_prefs/${it.name}", it.readBytes()) }
            // Pictures in notes. Recordings are added below.
            Attachments.dir(app).listFiles().orEmpty().filter { it.isFile }.forEach { add("attachments/${it.name}", it.readBytes()) }
            // Source files (PDFs, HTML pages): streamed, as they can be large.
            SourceFiles.dir(app).listFiles().orEmpty().filter { it.isFile }.forEach { f ->
                z.putNextEntry(ZipEntry("sources/${f.name}")); f.inputStream().use { it.copyTo(z) }; z.closeEntry()
            }
            // Dictation recordings too, streamed: they can be large.
            File(app.filesDir, "recordings").walkTopDown().filter { it.isFile && !it.name.endsWith(".pending") }.forEach { f ->
                z.putNextEntry(ZipEntry("recordings/" + f.relativeTo(File(app.filesDir, "recordings")).path.replace(File.separatorChar, '/')))
                f.inputStream().use { it.copyTo(z) }; z.closeEntry()
            }
            // Life documents: already encrypted with the vault passphrase.
            File(app.filesDir, "life-docs").listFiles().orEmpty().filter { it.isFile }.forEach { f ->
                z.putNextEntry(ZipEntry("life-docs/${f.name}")); f.inputStream().use { it.copyTo(z) }; z.closeEntry()
            }
            add("README.txt", ("Focus backup made ${Date()} by app version ${BuildConfig.VERSION_NAME}.\n" +
                "data.json holds all study data; settings.json holds the settings.\n" +
                "Restore it in Focus: Settings, Google Drive, Restore.\n").toByteArray())
        }
    }

    private fun folder(drive: Api): String {
        prefs.driveFolderId?.let { id -> if (drive.exists(id)) return id }
        val id = drive.findFolder(FOLDER) ?: drive.createFolder(FOLDER)
        prefs.driveFolderId = id
        return id
    }

    // ---------------------------------------------------------------- restore

    suspend fun listBackups(): List<Remote> = withContext(Dispatchers.IO) {
        val drive = Api(token())
        drive.list(folder(drive)).filter { it.name.endsWith(".zip") }.sortedWith(compareBy<Remote> { it.name != LATEST }.thenByDescending { it.name })
    }

    /** Replaces all data (and, with [withSettings], the settings) with a backup from Drive. */
    suspend fun restore(remote: Remote, withSettings: Boolean) = withContext(Dispatchers.IO) {
        val drive = Api(token())
        var snap: Snapshot? = null
        var settings: JsonObject? = null
        ZipInputStream(drive.download(remote.id)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                when (e.name) {
                    "data.json" -> snap = Repository.json.decodeFromString(Snapshot.serializer(), z.readBytes().decodeToString())
                    "settings.json" -> settings = Json.parseToJsonElement(z.readBytes().decodeToString()).jsonObject
                    else -> if (e.name.startsWith("attachments/") && !e.name.contains("..")) {
                        val f = File(Attachments.dir(app), e.name.substringAfter('/'))
                        if (f.name.isNotBlank()) f.writeBytes(z.readBytes())
                    } else if (e.name.startsWith("recordings/") && !e.name.contains("..")) {
                        val f = File(File(app.filesDir, "recordings"), e.name.substringAfter('/'))
                        if (f.name.isNotBlank()) { f.parentFile?.mkdirs(); f.outputStream().use { z.copyTo(it) } }
                    } else if (e.name.startsWith("life-docs/") && !e.name.contains("..")) {
                        val f = File(File(app.filesDir, "life-docs"), e.name.substringAfter('/'))
                        if (f.name.isNotBlank()) { f.parentFile?.mkdirs(); f.outputStream().use { z.copyTo(it) } }
                    } else if (e.name.startsWith("sources/") && !e.name.contains("..")) {
                        val f = File(SourceFiles.dir(app), e.name.substringAfter('/'))
                        if (f.name.isNotBlank()) f.outputStream().use { z.copyTo(it) }
                    }
                }
            }
        }
        app.backup.restore(snap ?: error("This backup has no data.json"))
        if (withSettings) settings?.let { prefs.importAll(it) }
    }

    // ---------------------------------------------------------------- scheduling

    fun schedule() {
        if (!prefs.driveEnabled) return
        val net = if (prefs.driveWifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val work = PeriodicWorkRequestBuilder<DriveWorker>(prefs.driveEveryHours.coerceAtLeast(1).toLong(), TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(net).build())
            .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, work)
    }

    fun runSoon() {
        if (!prefs.driveEnabled) return
        val work = OneTimeWorkRequestBuilder<DriveWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(app).enqueueUniqueWork(ONCE, ExistingWorkPolicy.REPLACE, work)
    }

    // ---------------------------------------------------------------- Drive REST v3

    private class Api(private val token: String) {
        private val base = "https://www.googleapis.com/drive/v3/files"

        private fun open(url: String, method: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 30_000; readTimeout = 120_000
            setRequestProperty("Authorization", "Bearer $token")
        }

        private fun HttpURLConnection.body(): String {
            val code = responseCode
            val text = (if (code in 200..299) inputStream else errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
            if (code == 401) throw Exception("Google Drive sign-in expired. Tap Connect Google Drive again.")
            if (code !in 200..299) throw Exception("Google Drive error $code: " + runCatching {
                Json.parseToJsonElement(text).jsonObject["error"]!!.jsonObject["message"]!!.jsonPrimitive.content
            }.getOrDefault(text.take(200)))
            return text
        }

        private fun q(s: String) = URLEncoder.encode(s, "UTF-8")

        fun exists(id: String) = runCatching {
            val o = Json.parseToJsonElement(open("$base/$id?fields=id,trashed", "GET").body()).jsonObject
            o["trashed"]?.jsonPrimitive?.content != "true"
        }.getOrDefault(false)

        fun findFolder(name: String): String? {
            val query = "name = '$name' and mimeType = 'application/vnd.google-apps.folder' and trashed = false"
            val o = Json.parseToJsonElement(open("$base?q=${q(query)}&fields=files(id)&spaces=drive", "GET").body()).jsonObject
            return o["files"]?.jsonArray?.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.content
        }

        fun createFolder(name: String): String {
            val c = open("$base?fields=id", "POST")
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            c.outputStream.use { it.write("""{"name":${kotlinx.serialization.json.JsonPrimitive(name)},"mimeType":"application/vnd.google-apps.folder"}""".toByteArray()) }
            return Json.parseToJsonElement(c.body()).jsonObject["id"]!!.jsonPrimitive.content
        }

        fun list(folder: String): List<Remote> {
            val out = mutableListOf<Remote>()
            var page: String? = null
            do {
                val url = "$base?q=${q("'$folder' in parents and trashed = false")}&fields=nextPageToken,files(id,name,size,modifiedTime)&pageSize=1000" +
                    (page?.let { "&pageToken=${q(it)}" } ?: "")
                val o = Json.parseToJsonElement(open(url, "GET").body()).jsonObject
                o["files"]?.jsonArray?.forEach { f ->
                    val m = f.jsonObject
                    out += Remote(m["id"]!!.jsonPrimitive.content, m["name"]!!.jsonPrimitive.content,
                        m["size"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0, m["modifiedTime"]?.jsonPrimitive?.content.orEmpty())
                }
                page = o["nextPageToken"]?.jsonPrimitive?.content
            } while (page != null)
            return out
        }

        /** Resumable upload: works for small files and for the app file alike. Replaces [existingId] when given. */
        fun upload(folder: String, name: String, mime: String, file: File, existingId: String?) {
            val start = if (existingId == null) open("https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&fields=id", "POST")
            else open("https://www.googleapis.com/upload/drive/v3/files/$existingId?uploadType=resumable&fields=id", "POST").apply {
                setRequestProperty("X-HTTP-Method-Override", "PATCH")
            }
            start.doOutput = true
            start.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            start.setRequestProperty("X-Upload-Content-Type", mime)
            start.setRequestProperty("X-Upload-Content-Length", file.length().toString())
            val meta = if (existingId == null) """{"name":${kotlinx.serialization.json.JsonPrimitive(name)},"parents":["$folder"]}""" else "{}"
            start.outputStream.use { it.write(meta.toByteArray()) }
            start.body()
            val session = start.getHeaderField("Location") ?: throw Exception("Google Drive did not start the upload")
            val put = (URL(session).openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"; doOutput = true
                connectTimeout = 30_000; readTimeout = 300_000
                setFixedLengthStreamingMode(file.length())
                setRequestProperty("Content-Type", mime)
            }
            file.inputStream().use { inp -> put.outputStream.use { inp.copyTo(it, 256 * 1024) } }
            put.body()
        }

        fun download(id: String): InputStream {
            val bytes = ByteArrayOutputStream()
            val c = open("$base/$id?alt=media", "GET")
            if (c.responseCode !in 200..299) c.body()
            c.inputStream.use { it.copyTo(bytes) }
            return bytes.toByteArray().inputStream()
        }

        fun delete(id: String) { runCatching { open("$base/$id", "DELETE").body() } }
    }

    companion object {
        const val SCOPE = "https://www.googleapis.com/auth/drive.file"
        const val FOLDER = "Focus backups"
        const val LATEST = "focus-latest.zip"
        const val KEEP_BACKUPS = 30
        const val KEEP_APKS = 3
        private const val PERIODIC = "drive-backup"
        private const val ONCE = "drive-backup-now"
    }
}

class DriveWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as FocusApp
        if (!app.prefs.driveEnabled) return Result.success()
        val error = app.drive.backupNow() ?: return Result.success()
        // Missing consent will not fix itself; anything else (network, Google busy) is retried later.
        return if ("permission" in error || "sign-in" in error || "rejected" in error) Result.success() else Result.retry()
    }
}
