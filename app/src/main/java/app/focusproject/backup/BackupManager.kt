package app.focusproject.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.documentfile.provider.DocumentFile
import app.focusproject.BuildConfig
import app.focusproject.FocusApp
import app.focusproject.data.AppDatabase
import app.focusproject.data.Prefs
import app.focusproject.data.Repository
import app.focusproject.data.Snapshot
import kotlinx.serialization.json.encodeToStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
                val kinds = mutableListOf(kind)
                val existing = listInternal()
                val today = day.format(Date())
                val month = monthFmt.format(Date())
                if (existing.none { it.kind == KIND_DAILY && day.format(Date(it.time)) == today }) kinds += KIND_DAILY
                if (existing.none { it.kind == KIND_MONTHLY && monthFmt.format(Date(it.time)) == month }) kinds += KIND_MONTHLY

                var folderError: String? = null
                // Written once, straight to the disk (a copy of everything in memory as well could be too much for the phone); the others are copies of it.
                var first: File? = null
                for (k in kinds.distinct()) {
                    val name = "focus-${stamp.format(Date(snap.exportedAt))}-$k.json"
                    val f = first?.let { from -> File(internalDir, name).also { if (it != from) from.copyTo(it, overwrite = true) } } ?: writeInternal(name, snap).also { first = it }
                    folderError = writeFolder(name, f) ?: folderError
                }
                rotate()
                val filesError = runCatching { mirrorFiles() }.exceptionOrNull()?.let { "Could not copy the attached files: ${it.message ?: it.javaClass.simpleName}" }
                folderError = folderError ?: filesError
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

    /** The folders of files that belong to the data but are not in the JSON: pictures and files in notes, source files, recordings. */
    private fun fileRoots(): List<Pair<String, File>> = listOf(
        "attachments" to File(context.filesDir, "attachments"),
        "sources" to File(context.filesDir, "sources"),
        "recordings" to File(context.filesDir, "recordings"),
        "life-docs" to File(context.filesDir, "life-docs"),
    ) + app.focusproject.addons.AddOns.files(context).toList()

    private fun subdir(parent: DocumentFile, name: String): DocumentFile? =
        children(parent).firstOrNull { it.name == name && it.dir }?.let { DocumentFile.fromTreeUri(context, it.uri) } ?: parent.createDirectory(name)

    /**
     * Copies attachments, source files (PDFs and pages) and recordings into "focus-files" in the backup folder: only what
     * is new, as each copied file is remembered. Once a week the folder itself is looked through, in case something there
     * went missing. Nothing is ever deleted there.
     */
    private fun mirrorFiles() {
        val dir = folder() ?: return
        val files = fileRoots().filter { it.second.isDirectory }.flatMap { (name, root) ->
            root.walkTopDown().filter { it.isFile && !it.name.endsWith(".pending") }.map { name + "/" + it.relativeTo(root).path.replace(File.separatorChar, '/') to it }.toList()
        }
        val copied = context.getSharedPreferences("copied_files", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val check = copied.getString("folder", null) != prefs.backupFolderUri || now - copied.getLong("checked", 0) !in 0..7 * 86_400_000L
        val todo = if (check) files else files.filter { (path, f) -> copied.getLong("f:$path", -1) != f.length() }
        if (todo.isEmpty() && !check) return
        val done = copied.edit()
        if (check) done.clear()
        try {
            val root = subdir(dir, FILES_DIR) ?: return
            for ((folder, list) in todo.groupBy { it.first.substringBeforeLast('/') }) {
                val into = folder.split('/').fold<String, DocumentFile?>(root) { d, part -> d?.let { subdir(it, part) } } ?: continue
                val there = children(into).associateBy { it.name }
                for ((path, f) in list) {
                    val old = there[f.name]
                    if (old == null || old.size != f.length()) {
                        // The old copy goes only after the new one is safely written.
                        val new = into.createFile("application/octet-stream", f.name) ?: continue
                        val ok = context.contentResolver.openOutputStream(new.uri, "w")?.use { o -> f.inputStream().use { it.copyTo(o, 1 shl 16) }; true } ?: false
                        if (!ok) continue
                        if (old != null) { DocumentsContract.deleteDocument(context.contentResolver, old.uri); runCatching { new.renameTo(f.name) } }
                    }
                    done.putLong("f:$path", f.length())
                }
            }
            if (check) done.putString("folder", prefs.backupFolderUri).putLong("checked", now)
        } finally { done.apply() }
    }

    /** Brings back attachments, sources and recordings from the backup folder that this phone does not have. Returns how many. */
    suspend fun restoreFiles(): Int = withContext(Dispatchers.IO) { app.focusproject.addons.AddOns.restoring { bringFiles() } }

    private fun bringFiles(): Int {
        val dir = folder() ?: return 0
        fun find(d: DocumentFile, name: String) = children(d).firstOrNull { it.name == name && it.dir }?.let { DocumentFile.fromTreeUri(context, it.uri) }
        val root = find(dir, FILES_DIR) ?: return 0
        var n = 0
        fun walk(d: DocumentFile, into: File) {
            for (c in children(d)) {
                val nm = c.name
                if (nm.contains("..") || nm.contains('/')) continue
                if (c.dir) DocumentFile.fromTreeUri(context, c.uri)?.let { walk(it, File(into, nm).apply { mkdirs() }) }
                else {
                    val dest = File(into, nm)
                    if (dest.exists() && dest.length() == c.size) continue
                    context.contentResolver.openInputStream(c.uri)?.use { i -> dest.outputStream().use { i.copyTo(it) } }
                    n++
                }
            }
        }
        for ((name, local) in fileRoots()) find(root, name)?.let { local.mkdirs(); walk(it, local) }
        return n
    }

    /** Writes a full copy to a document the user picked, for example in Google Drive. */
    suspend fun exportTo(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
            context.contentResolver.openOutputStream(uri, "wt")?.buffered(1 shl 16)?.use { Repository.json.encodeToStream(Snapshot.serializer(), repo.snapshot(BuildConfig.VERSION_NAME), it) } ?: error("Could not open the file")
            null
        }.getOrElse { it.message ?: it.javaClass.simpleName }
    }

    fun suggestedName(): String = "focus-${stamp.format(Date())}-copy.json"

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    private fun writeInternal(name: String, snap: Snapshot): File {
        val tmp = File(internalDir, "$name.tmp")
        tmp.outputStream().use { o -> o.buffered(1 shl 16).let { b -> Repository.json.encodeToStream(Snapshot.serializer(), snap, b); b.flush() }; o.fd.sync() }
        return File(internalDir, name).also { check(tmp.renameTo(it)) { "The backup could not be put in place" } }
    }

    private fun writeFolder(name: String, from: File): String? {
        val uriString = prefs.backupFolderUri ?: return "No backup folder selected"
        val dir = DocumentFile.fromTreeUri(context, Uri.parse(uriString))
        if (dir == null || !dir.canWrite()) return "Backup folder is not accessible. Pick it again in Settings."
        val file = dir.createFile("application/json", name) ?: return "Could not create a file in the backup folder"
        context.contentResolver.openOutputStream(file.uri, "w")?.use { o -> from.inputStream().use { it.copyTo(o, 1 shl 16) } }
            ?: return "Could not write to the backup folder"
        return null
    }

    private class Child(val name: String, val uri: Uri, val size: Long, val dir: Boolean)

    /** What is in a folder: one question to the phone's file provider, where asking each file for its name and size is two more for every file. */
    private fun children(dir: DocumentFile): List<Child> {
        val out = mutableListOf<Child>()
        val all = DocumentsContract.buildChildDocumentsUriUsingTree(dir.uri, DocumentsContract.getDocumentId(dir.uri))
        context.contentResolver.query(all, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE, Document.COLUMN_MIME_TYPE), null, null, null)?.use { c ->
            while (c.moveToNext()) out += Child(c.getString(1) ?: continue, DocumentsContract.buildDocumentUriUsingTree(dir.uri, c.getString(0)), if (c.isNull(2)) 0 else c.getLong(2), c.getString(3) == Document.MIME_TYPE_DIR)
        }
        return out
    }

    fun listInternal(): List<BackupEntry> = internalDir.listFiles { f -> f.name.endsWith(".json") }.orEmpty()
        .mapNotNull { f -> parseName(f.name)?.let { (t, k) -> BackupEntry(f.name, t, k, f.length(), null, f) } }
        .sortedByDescending { it.time }

    fun listFolder(): List<BackupEntry> = folder()?.let { children(it) }.orEmpty()
        .mapNotNull { d -> parseName(d.name)?.let { (t, k) -> BackupEntry(d.name, t, k, d.size, d.uri, null) } }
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
            prune(listFolder()) { e -> e.uri?.let { runCatching { DocumentsContract.deleteDocument(context.contentResolver, it) } } }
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
        runCatching { restoreFiles() }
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

    companion object {
        const val FILES_DIR = "focus-files"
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
