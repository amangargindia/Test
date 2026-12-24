package app.focusproject.backup

import app.focusproject.addons.AddOns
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
import app.focusproject.power.Changes
import app.focusproject.power.Housekeeping
import app.focusproject.power.WorkLog
import kotlinx.serialization.json.encodeToStream
import java.util.zip.ZipOutputStream
import kotlin.coroutines.resume

/**
 * Automatic backup to the user's Google Drive, in a folder named "Focus backups".
 *
 * Each run uploads one small zip with all the data (data.json: every project, task, session, note, card, review and Life
 * entry; settings.json: every setting; the raw settings files) and makes focus-latest.zip a copy of it. Pictures,
 * recordings, sources and documents go up once each, into the folder "files" beside it, so a run sends only what is new;
 * nothing changed means nothing is sent. The installed app file (APK) goes up once per version, so the app itself can be
 * reinstalled from Drive. Whisper voice models are left out: they are downloaded again from Voice settings.
 *
 * Only the drive.file permission is asked for: the app sees just the files it created.
 */
class DriveSync(private val app: FocusApp, private val open: (suspend () -> DriveApi)? = null) {
    private val prefs = app.prefs
    private val mutex = Mutex()
    private suspend fun drive(): DriveApi = open?.invoke() ?: GoogleDrive(token())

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
        if (app.startupProblem != null) return@withContext BackupManager.WAITING
        mutex.withLock {
            val seen = app.changes.news(WorkLog.DRIVE, *EVERYTHING)
            val zip = File(app.cacheDir, "focus-drive.zip")
            try {
                val drive = drive()
                val folder = folder(drive)
                val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date())
                val later = sendFiles(drive, folder)
                writeZip(zip)
                val existing = drive.list(folder)
                val id = drive.upload(folder, "focus-$stamp.zip", "application/zip", zip, null)
                // Drive makes the second copy itself; only if it cannot is the file sent again.
                val old = existing.filter { it.name == LATEST }
                if (runCatching { drive.copy(id, LATEST, folder) }.isSuccess) old.forEach { drive.delete(it.id) }
                else drive.upload(folder, LATEST, "application/zip", zip, old.firstOrNull()?.id)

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
                if (seen != null && !later) app.changes.done(WorkLog.DRIVE, seen)
                null
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                val msg = t.message ?: t.javaClass.simpleName
                prefs.driveLastError = msg
                msg
            } finally { zip.delete() }
        }
    }

    /** The folders of files that belong to the data, by the name they have in the backup. */
    private fun roots(): Map<String, File> = mapOf("attachments" to Attachments.dir(app), "sources" to SourceFiles.dir(app),
        "recordings" to File(app.filesDir, "recordings"), "life-docs" to File(app.filesDir, "life-docs")) + AddOns.files(app)   // documents are already encrypted with the vault passphrase

    /** Sends the pictures, recordings, sources and documents Drive does not have yet. True when some wait for Wi-Fi. */
    private fun sendFiles(drive: DriveApi, folder: String): Boolean {
        val all = roots().flatMap { (name, dir) -> dir.walkTopDown().filter { it.isFile && !it.name.endsWith(".pending") }.map { "$name/" + it.relativeTo(dir).path.replace(File.separatorChar, '/') to it }.toList() }
        val sent = app.getSharedPreferences("drive_files", Context.MODE_PRIVATE)
        if (all.all { (n, f) -> sent.getLong(n, -1) == f.length() }) return false
        val into = drive.findFolder(FILES, folder) ?: drive.createFolder(FILES, folder)
        // On a new phone, or after the folder was replaced: what is already there is not sent again.
        val there = drive.list(into).groupBy { it.name }
        val todo = all.filter { (n, f) -> there[n].orEmpty().none { it.size == f.length() } }
        val later = metered() && todo.sumOf { it.second.length() } > METERED_LIMIT
        sent.edit().apply { clear(); all.filter { it !in todo }.forEach { (n, f) -> putLong(n, f.length()) } }.apply()
        if (later) return true
        for ((n, f) in todo) { drive.upload(into, n, "application/octet-stream", f, there[n]?.firstOrNull()?.id); sent.edit().putLong(n, f.length()).apply() }
        return false
    }

    private fun metered() = runCatching { app.getSystemService(android.net.ConnectivityManager::class.java).isActiveNetworkMetered }.getOrDefault(false)

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    private suspend fun writeZip(out: File) {
        val snap = app.repo.snapshot(BuildConfig.VERSION_NAME)
        ZipOutputStream(out.outputStream().buffered(1 shl 16)).use { z ->
            fun add(name: String, write: (java.io.OutputStream) -> Unit) { z.putNextEntry(ZipEntry(name)); write(z); z.closeEntry() }
            add("data.json") { Repository.json.encodeToStream(Snapshot.serializer(), snap, it) }
            add("settings.json") { it.write(prefs.exportAll().toString().toByteArray()) }
            File(app.applicationInfo.dataDir, "shared_prefs").listFiles().orEmpty().filter { it.isFile && it.name != "${AiSettings.SECRETS_FILE}.xml" }.forEach { f -> add("shared_prefs/${f.name}") { it.write(f.readBytes()) } }
            add("README.txt") { it.write(("Focus backup made ${Date()} by app version ${BuildConfig.VERSION_NAME}.\n" +
                "data.json holds all study and life data; settings.json holds the settings.\n" +
                "Pictures, recordings, sources and documents are in the folder \"$FILES\" beside this file.\n" +
                "Restore it in Focus: Settings, Google Drive, Restore.\n").toByteArray()) }
        }
    }

    private fun folder(drive: DriveApi): String {
        prefs.driveFolderId?.let { id -> if (drive.exists(id)) return id }
        val id = drive.findFolder(FOLDER) ?: drive.createFolder(FOLDER)
        prefs.driveFolderId = id
        return id
    }

    // ---------------------------------------------------------------- restore

    suspend fun listBackups(): List<Remote> = withContext(Dispatchers.IO) {
        val drive = drive()
        drive.list(folder(drive)).filter { it.name.endsWith(".zip") }.sortedWith(compareBy<Remote> { it.name != LATEST }.thenByDescending { it.name })
    }

    /** Where a file of a backup belongs on this phone, or null for a name that has no business there. */
    private fun place(name: String): File? {
        val dir = roots()[name.substringBefore('/')] ?: return null
        val rel = name.substringAfter('/', "")
        if (rel.isBlank() || rel.split('/').any { it == ".." || it.isBlank() }) return null
        return File(dir, rel)
    }

    /** Replaces all data (and, with [withSettings], the settings) with a backup from Drive, and brings back the files this phone does not have. */
    suspend fun restore(remote: Remote, withSettings: Boolean) = withContext(Dispatchers.IO) { AddOns.restoring { bring(remote, withSettings) } }

    private suspend fun bring(remote: Remote, withSettings: Boolean) {
        val drive = drive()
        var snap: Snapshot? = null
        var settings: JsonObject? = null
        val zip = File(app.cacheDir, "focus-restore.zip")
        try {
            drive.download(remote.id, zip)
            ZipInputStream(zip.inputStream().buffered(1 shl 16)).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    when (e.name) {
                        "data.json" -> snap = BackupManager.snapshotOf(z)
                        "settings.json" -> settings = Json.parseToJsonElement(z.readBytes().decodeToString()).jsonObject
                        // Backups from before 1.31 carry the files inside the zip.
                        else -> place(e.name)?.let { f -> f.parentFile?.mkdirs(); f.outputStream().use { z.copyTo(it) } }
                    }
                }
            }
        } finally { zip.delete() }
        val data = snap ?: error("This backup has no data.json")
        drive.findFolder(FILES, folder(drive))?.let { id ->
            for (r in drive.list(id)) { val f = place(r.name) ?: continue; if (!f.exists() || f.length() != r.size) { f.parentFile?.mkdirs(); drive.download(r.id, f) } }
        }
        app.backup.restore(data)
        if (withSettings) settings?.let { prefs.importAll(it) }
    }

    // ---------------------------------------------------------------- scheduling

    /** Nothing has changed since the last upload that worked. */
    fun nothingNew() = prefs.driveLastOk > 0 && app.changes.news(WorkLog.DRIVE, *EVERYTHING) == null

    fun schedule() {
        if (!prefs.driveEnabled) return
        val net = if (prefs.driveWifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val work = PeriodicWorkRequestBuilder<DriveWorker>(prefs.driveEveryHours.coerceAtLeast(1).toLong(), TimeUnit.HOURS)
            .setConstraints(Housekeeping.limits(app, net))
            .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .setInputData(androidx.work.workDataOf(CAN_WAIT to true))
            .build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, work)
    }

    fun runSoon() {
        if (!prefs.driveEnabled) return
        val work = OneTimeWorkRequestBuilder<DriveWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(app).enqueueUniqueWork(ONCE, ExistingWorkPolicy.REPLACE, work)
    }

    companion object {
        const val SCOPE = "https://www.googleapis.com/auth/drive.file"
        const val FOLDER = "Focus backups"
        const val LATEST = "focus-latest.zip"
        const val FILES = "files"
        /** More than this waits for Wi-Fi when the connection is paid by the megabyte. */
        private const val METERED_LIMIT = 25L * 1024 * 1024
        private val EVERYTHING = arrayOf(Changes.STUDY, Changes.NOTES, Changes.LIFE, Changes.SETTINGS)
        const val KEEP_BACKUPS = 30
        const val KEEP_APKS = 3
        private const val PERIODIC = "drive-backup"
        /** The backup of every day, not the one asked for by hand. */
        const val CAN_WAIT = "canWait"
        private const val ONCE = "drive-backup-now"
    }
}

class DriveWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as FocusApp
        if (!app.prefs.driveEnabled || app.drive.nothingNew()) return Result.success()
        if (inputData.getBoolean(DriveSync.CAN_WAIT, false) && Housekeeping.giveWay(app, runAttemptCount)) return Result.retry()
        val error = app.workLog.time(WorkLog.DRIVE) { app.drive.backupNow() } ?: return Result.success()
        // Missing consent will not fix itself; anything else (network, Google busy) is retried later.
        return if ("permission" in error || "sign-in" in error || "rejected" in error) Result.success() else Result.retry()
    }
}

/** The few things asked of Google Drive, so the backup can be tried without Google. */
interface DriveApi {
    fun exists(id: String): Boolean
    fun findFolder(name: String, parent: String? = null): String?
    fun createFolder(name: String, parent: String? = null): String
    fun list(folder: String): List<DriveSync.Remote>
    /** Returns the id of the file. */
    fun upload(folder: String, name: String, mime: String, file: File, existingId: String?): String
    fun copy(id: String, name: String, folder: String): String
    fun download(id: String, to: File)
    fun delete(id: String)
}

/** Drive REST v3. */
internal class GoogleDrive(private val token: String) : DriveApi {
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

    override fun exists(id: String) = runCatching {
        val o = Json.parseToJsonElement(open("$base/$id?fields=id,trashed", "GET").body()).jsonObject
        o["trashed"]?.jsonPrimitive?.content != "true"
    }.getOrDefault(false)

    override fun findFolder(name: String, parent: String?): String? {
        val query = "name = '$name' and mimeType = 'application/vnd.google-apps.folder' and trashed = false" + (parent?.let { " and '$it' in parents" } ?: "")
        val o = Json.parseToJsonElement(open("$base?q=${q(query)}&fields=files(id)&spaces=drive", "GET").body()).jsonObject
        return o["files"]?.jsonArray?.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.content
    }

    override fun createFolder(name: String, parent: String?): String {
        val c = open("$base?fields=id", "POST")
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        c.outputStream.use { it.write("""{"name":${kotlinx.serialization.json.JsonPrimitive(name)},"mimeType":"application/vnd.google-apps.folder"${parent?.let { ""","parents":["$it"]""" } ?: ""}}""".toByteArray()) }
        return Json.parseToJsonElement(c.body()).jsonObject["id"]!!.jsonPrimitive.content
    }

    override fun list(folder: String): List<DriveSync.Remote> {
        val out = mutableListOf<DriveSync.Remote>()
        var page: String? = null
        do {
            val url = "$base?q=${q("'$folder' in parents and trashed = false")}&fields=nextPageToken,files(id,name,size,modifiedTime)&pageSize=1000" +
                (page?.let { "&pageToken=${q(it)}" } ?: "")
            val o = Json.parseToJsonElement(open(url, "GET").body()).jsonObject
            o["files"]?.jsonArray?.forEach { f ->
                val m = f.jsonObject
                out += DriveSync.Remote(m["id"]!!.jsonPrimitive.content, m["name"]!!.jsonPrimitive.content,
                    m["size"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0, m["modifiedTime"]?.jsonPrimitive?.content.orEmpty())
            }
            page = o["nextPageToken"]?.jsonPrimitive?.content
        } while (page != null)
        return out
    }

    /** Resumable upload: works for small files and for the app file alike. Replaces [existingId] when given. */
    override fun upload(folder: String, name: String, mime: String, file: File, existingId: String?): String {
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
        val answer = put.body()
        return existingId ?: runCatching { Json.parseToJsonElement(answer).jsonObject["id"]!!.jsonPrimitive.content }.getOrElse { throw Exception("Google Drive did not say where the file went") }
    }

    override fun copy(id: String, name: String, folder: String): String {
        val c = open("$base/$id/copy?fields=id", "POST")
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        c.outputStream.use { it.write("""{"name":${kotlinx.serialization.json.JsonPrimitive(name)},"parents":["$folder"]}""".toByteArray()) }
        return Json.parseToJsonElement(c.body()).jsonObject["id"]!!.jsonPrimitive.content
    }

    /** Straight to a file: a backup can be larger than what fits in memory. A broken download leaves the old file alone. */
    override fun download(id: String, to: File) {
        val c = open("$base/$id?alt=media", "GET")
        if (c.responseCode !in 200..299) c.body()
        val part = File(to.path + ".part")
        try {
            c.inputStream.use { i -> part.outputStream().use { i.copyTo(it, 1 shl 16) } }
            if (!part.renameTo(to)) throw Exception("The file ${to.name} could not be put in place")
        } finally { part.delete() }
    }

    override fun delete(id: String) { runCatching { open("$base/$id", "DELETE").body() } }
}
