package app.focusproject.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.focusproject.BuildConfig
import app.focusproject.FocusApp
import app.focusproject.data.AppDatabase
import app.focusproject.data.Prefs
import app.focusproject.data.Repository
import app.focusproject.data.Snapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Keeps copies of all data in two places:
 *  1. The app's private storage (always available, lost on uninstall).
 *  2. A folder the user picks (survives uninstall and clearing app data).
 *
 * Every backup is a complete, human-readable JSON snapshot. Rotation keeps
 * 48 automatic, 30 daily and 12 monthly copies, plus every pre-update and pre-restore copy.
 */
class BackupManager(
    private val context: Context,
    private val db: AppDatabase,
    private val repo: Repository,
    private val prefs: Prefs,
) {
    private val mutex = Mutex()

    data class BackupEntry(val name: String, val time: Long, val kind: String, val size: Long, val uri: Uri?, val file: File?) {
        val location get() = if (uri != null) "Backup folder" else "App storage"
    }

    private val internalDir get() = File(context.filesDir, "backups").apply { mkdirs() }

    fun folder(): DocumentFile? = prefs.backupFolderUri?.let { DocumentFile.fromTreeUri(context, Uri.parse(it)) }
        ?.takeIf { it.canWrite() }

    fun setFolder(uri: Uri) {
        context.contentResolver.takePersistableUriPermission(
            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
        prefs.backupFolderUri = uri.toString()
    }

    /** Write a backup now. Returns null on success or an error message. */
    suspend fun backup(kind: String = KIND_AUTO): String? = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                val snap = repo.snapshot(BuildConfig.VERSION_NAME)
                val bytes = Repository.json.encodeToString(Snapshot.serializer(), snap).toByteArray()
                val kinds = mutableListOf(kind)
                val existing = listInternal()
                val today = day.format(Date())
                val month = monthFmt.format(Date())
                if (existing.none { it.kind == KIND_DAILY && day.format(Date(it.time)) == today }) kinds += KIND_DAILY
                if (existing.none { it.kind == KIND_MONTHLY && monthFmt.format(Date(it.time)) == month }) kinds += KIND_MONTHLY

                var folderError: String? = null
                for (k in kinds.distinct()) {
                    val name = "focus-${stamp.format(Date(snap.exportedAt))}-$k.json"
                    writeInternal(name, bytes)
                    folderError = writeFolder(name, bytes) ?: folderError
                }
                rotate()
                prefs.lastBackupAt = System.currentTimeMillis()
                prefs.lastBackupError = folderError
                folderError
            } catch (t: Throwable) {
                val msg = t.message ?: t.javaClass.simpleName
                prefs.lastBackupError = msg
                msg
            }
        }
    }

    /** Writes a full copy to a document the user picked, for example in Google Drive. */
    suspend fun exportTo(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = Repository.json.encodeToString(Snapshot.serializer(), repo.snapshot(BuildConfig.VERSION_NAME)).toByteArray()
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: error("Could not open the file")
            null
        }.getOrElse { it.message ?: it.javaClass.simpleName }
    }

    fun suggestedName(): String = "focus-${stamp.format(Date())}-copy.json"

    private fun writeInternal(name: String, bytes: ByteArray) {
        val tmp = File(internalDir, "$name.tmp")
        tmp.outputStream().use { it.write(bytes); it.fd.sync() }
        tmp.renameTo(File(internalDir, name))
    }

    private fun writeFolder(name: String, bytes: ByteArray): String? {
        val uriString = prefs.backupFolderUri ?: return "No backup folder selected"
        val dir = DocumentFile.fromTreeUri(context, Uri.parse(uriString))
        if (dir == null || !dir.canWrite()) return "Backup folder is not accessible. Pick it again in Settings."
        val file = dir.createFile("application/json", name) ?: return "Could not create a file in the backup folder"
        context.contentResolver.openOutputStream(file.uri, "w")?.use { it.write(bytes) }
            ?: return "Could not write to the backup folder"
        return null
    }

    fun listInternal(): List<BackupEntry> = internalDir.listFiles { f -> f.name.endsWith(".json") }.orEmpty()
        .mapNotNull { f -> parseName(f.name)?.let { (t, k) -> BackupEntry(f.name, t, k, f.length(), null, f) } }
        .sortedByDescending { it.time }

    fun listFolder(): List<BackupEntry> = folder()?.listFiles().orEmpty()
        .filter { it.name?.endsWith(".json") == true }
        .mapNotNull { d -> parseName(d.name!!)?.let { (t, k) -> BackupEntry(d.name!!, t, k, d.length(), d.uri, null) } }
        .sortedByDescending { it.time }

    fun listAll(): List<BackupEntry> = (listFolder() + listInternal()).sortedByDescending { it.time }

    private fun rotate() {
        fun prune(list: List<BackupEntry>, delete: (BackupEntry) -> Unit) {
            val limits = mapOf(KIND_AUTO to 48, KIND_DAILY to 30, KIND_MONTHLY to 12)
            list.groupBy { it.kind }.forEach { (kind, items) ->
                val keep = limits[kind] ?: return@forEach // pre-update / pre-restore / manual: never pruned
                items.sortedByDescending { it.time }.drop(keep).forEach(delete)
            }
        }
        prune(listInternal()) { it.file?.delete() }
        runCatching {
            val dir = folder() ?: return
            prune(listFolder()) { e -> dir.findFile(e.name)?.delete() }
        }
    }

    suspend fun read(entry: BackupEntry): Snapshot = withContext(Dispatchers.IO) {
        val text = if (entry.file != null) entry.file.readText()
        else context.contentResolver.openInputStream(entry.uri!!)!!.bufferedReader().use { it.readText() }
        Repository.json.decodeFromString(Snapshot.serializer(), text)
    }

    suspend fun readUri(uri: Uri): Snapshot = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
        Repository.json.decodeFromString(Snapshot.serializer(), text)
    }

    /** Restore: the current data is backed up first, so a restore can always be undone. */
    suspend fun restore(snapshot: Snapshot) {
        backup(KIND_PRE_RESTORE)
        repo.replaceAll(snapshot)
        backup(KIND_AUTO)
    }

    /** SQLite integrity check. Returns null when healthy. */
    suspend fun integrityCheck(): String? = withContext(Dispatchers.IO) {
        runCatching {
            db.openHelper.writableDatabase.query("PRAGMA quick_check").use { c ->
                if (c.moveToFirst()) c.getString(0).takeIf { it != "ok" } else "no result"
            }
        }.getOrElse { it.message ?: "integrity check failed" }
    }

    // ---------- scheduling ----------

    fun requestSoon() {
        val work = OneTimeWorkRequestBuilder<BackupWorker>().setInitialDelay(60, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork("backup-soon", ExistingWorkPolicy.KEEP, work)
    }

    fun schedulePeriodic() {
        val work = PeriodicWorkRequestBuilder<BackupWorker>(1, TimeUnit.HOURS)
            .setConstraints(Constraints.NONE).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("backup-hourly", ExistingPeriodicWorkPolicy.KEEP, work)
    }

    companion object {
        const val KIND_AUTO = "auto"
        const val KIND_DAILY = "daily"
        const val KIND_MONTHLY = "monthly"
        const val KIND_MANUAL = "manual"
        const val KIND_PRE_UPDATE = "preupdate"
        const val KIND_PRE_RESTORE = "prerestore"

        private val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
        private val day = SimpleDateFormat("yyyyMMdd", Locale.US)
        private val monthFmt = SimpleDateFormat("yyyyMM", Locale.US)
        private val nameRegex = Regex("""focus-(\d{8}-\d{6})-([a-z]+)(?: \(\d+\))?\.json""")

        fun parseName(name: String): Pair<Long, String>? {
            val m = nameRegex.matchEntire(name) ?: return null
            val t = runCatching { stamp.parse(m.groupValues[1])!!.time }.getOrNull() ?: return null
            return t to m.groupValues[2]
        }

        /**
         * Called before the database is opened. When the app was updated, the raw database files
         * are copied aside so a failed schema migration can never destroy data.
         */
        fun preUpdateCopy(context: Context, prefs: Prefs) {
            val current = BuildConfig.VERSION_CODE
            val last = prefs.lastVersionCode
            if (last != 0 && last != current) {
                val src = context.getDatabasePath(AppDatabase.NAME)
                if (src.exists()) {
                    val dest = File(context.filesDir, "pre-update/v$last-${System.currentTimeMillis()}").apply { mkdirs() }
                    listOf("", "-wal", "-shm").forEach { suffix ->
                        val f = File(src.path + suffix)
                        if (f.exists()) f.copyTo(File(dest, f.name), overwrite = true)
                    }
                }
            }
        }
    }
}

class BackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as FocusApp
        app.backup.backup(BackupManager.KIND_AUTO)
        app.repo.purgeTrash()
        runCatching { app.calendar.syncNow() }
        return Result.success()
    }
}
