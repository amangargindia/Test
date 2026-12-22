package app.focusproject.backup

import kotlinx.coroutines.ensureActive
import java.util.zip.GZIPOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.Deflater
import java.util.zip.CheckedInputStream
import java.util.zip.CRC32
import java.io.OutputStream
import java.io.InputStream
import kotlinx.serialization.json.decodeFromStream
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
 * Every backup is a complete snapshot as JSON, packed with gzip (before 1.31 plain; both are read). Rotation keeps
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

    /** A damaged database was put aside and nothing has taken its place yet: a backup of the empty one would only push good ones out. */
    private val waiting get() = (context as? FocusApp ?: context.applicationContext as? FocusApp)?.startupProblem != null

    /** Write a backup now. Returns null on success or an error message. */
    suspend fun backup(kind: String = KIND_AUTO): String? = withContext(Dispatchers.IO) {
        if (waiting) return@withContext WAITING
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
                // What is left of a backup that was cut off (the phone was switched off, Android closed Focus): never whole, so of no use.
                internalDir.listFiles()?.filter { it.name.endsWith(".tmp") }?.forEach { it.delete() }
                // Written once, straight to the disk (a copy of everything in memory as well could be too much for the phone); the others are copies of it.
                var first: File? = null
                for (k in kinds.distinct()) {
                    val name = "focus-${stamp.format(Date(snap.exportedAt))}-$k.json.gz"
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
                        fill(new, f)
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
        tmp.outputStream().use { o -> val z = Packed(o); z.buffered(1 shl 16).let { b -> Repository.json.encodeToStream(Snapshot.serializer(), snap, b); b.flush() }; z.finish(); o.fd.sync() }
        return File(internalDir, name).also { check(tmp.renameTo(it)) { "The backup could not be put in place" } }
    }

    private fun writeFolder(name: String, from: File): String? {
        val uriString = prefs.backupFolderUri ?: return "No backup folder selected"
        val dir = DocumentFile.fromTreeUri(context, Uri.parse(uriString))
        if (dir == null || !dir.canWrite()) return "Backup folder is not accessible. Pick it again in Settings."
        // Not named as JSON or as gzip: some folders would then add an ending of their own.
        val file = dir.createFile("application/octet-stream", name) ?: return "Could not create a file in the backup folder"
        // A folder that is full or was just taken away costs this one copy: those on the phone are still made and tidied.
        return runCatching { fill(file, from) }.exceptionOrNull()?.let { "Could not write to the backup folder: ${it.message ?: it.javaClass.simpleName}" }
    }

    /** Fills a file just made in the folder. Half of one is of no use, and the next try would put another beside it, so it goes again. */
    private fun fill(new: DocumentFile, from: File) {
        try { (context.contentResolver.openOutputStream(new.uri, "w") ?: error("it cannot be opened")).use { o -> from.inputStream().use { it.copyTo(o, 1 shl 16) } } }
        catch (e: Throwable) { runCatching { new.delete() }; throw e }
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

    /**
     * Makes the copies of before 1.31, and the raw files put aside at updates, as small as the new ones. What was packed is
     * read back and compared before the large file goes. Returns how many were done, at most [most] at a time.
     */
    suspend fun packOld(most: Int = 12): Int = withContext(Dispatchers.IO) {
        mutex.withLock {
            val copies = internalDir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().sortedByDescending { it.length() }
            val raw = File(context.filesDir, "pre-update").walkTopDown().filter { it.isFile && it.length() > 100_000 && !it.name.endsWith(".gz") && !it.name.endsWith(".tmp") }.toList()
            (copies + raw).take(most).count { f -> ensureActive(); runCatching { pack(f) }.getOrDefault(false) }
        }
    }

    private fun pack(f: File): Boolean {
        val tmp = File(f.path + ".gz.tmp"); val sum = CRC32(); val back = CRC32()
        try {
            tmp.outputStream().use { o -> val z = Packed(o); CheckedInputStream(f.inputStream(), sum).use { it.copyTo(z, 1 shl 16) }; z.finish(); o.fd.sync() }
            val size = GZIPInputStream(tmp.inputStream(), 1 shl 16).use { z -> val b = ByteArray(1 shl 16); var n = 0L; while (true) { val r = z.read(b); if (r < 0) break; back.update(b, 0, r); n += r }; n }
            if (size != f.length() || sum.value != back.value) return false
            tmp.setLastModified(f.lastModified())
            return tmp.renameTo(File(f.path + ".gz")) && f.delete()
        } finally { tmp.delete() }
    }

    fun listInternal(): List<BackupEntry> = internalDir.listFiles().orEmpty()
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
        // It may have been packed since the list was made.
        entry.file?.let { f -> if (f.exists()) f else File(f.path + ".gz") }?.inputStream()?.use { snapshotOf(it) } ?: read(entry.uri!!)
    }

    suspend fun readUri(uri: Uri): Snapshot = withContext(Dispatchers.IO) { read(uri) }

    private fun read(uri: Uri): Snapshot = (context.contentResolver.openInputStream(uri) ?: error("The file could not be opened")).use { snapshotOf(it) }

    /** Restore: the current data is backed up first, so a restore can always be undone. When that copy cannot be written, nothing is touched. */
    suspend fun restore(snapshot: Snapshot) {
        if (!waiting) {
            val from = System.currentTimeMillis() / 1000 * 1000
            val problem = backup(KIND_PRE_RESTORE)
            check(listInternal().any { it.kind == KIND_PRE_RESTORE && it.time >= from }) { "What is on this phone could not be saved first, so nothing was changed. ${problem.orEmpty()}" }
        }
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
        const val WAITING = "Choose the backup to go on with first."
        const val KIND_AUTO = "auto"
        const val KIND_DAILY = "daily"
        const val KIND_MONTHLY = "monthly"
        const val KIND_MANUAL = "manual"
        const val KIND_PRE_UPDATE = "preupdate"
        const val KIND_PRE_RESTORE = "prerestore"

        private val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
        private val day = SimpleDateFormat("yyyyMMdd", Locale.US)
        private val monthFmt = SimpleDateFormat("yyyyMM", Locale.US)
        // As this phone wrote it, or with what a file app adds of its own: a number for a second copy, another ending. Not one that was cut off (.tmp).
        private val nameRegex = Regex("""focus-(\d{8}-\d{6})-([a-z]+)(?: \(\d+\))?\.json(?: \(\d+\))?(?:\.gz)?(?: \(\d+\))?(?:\.(?:gz|gzip|bin|json|txt))?""")

        /** Gzip at its fastest: writing a tenth of the bytes saves more time than packing takes. */
        private class Packed(to: OutputStream) : GZIPOutputStream(to, 1 shl 16) { init { def.setLevel(Deflater.BEST_SPEED) } }

        /** A backup, packed or (before 1.31) not. Read piece by piece: a few years of data as one text takes more memory than some phones give an app. */
        @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
        fun snapshotOf(from: InputStream): Snapshot {
            val b = from.buffered(1 shl 16); b.mark(2); val packed = b.read() == 0x1f && b.read() == 0x8b; b.reset()
            return Repository.json.decodeFromStream(Snapshot.serializer(), if (packed) GZIPInputStream(b, 1 shl 16) else b)
        }

        /** What made a backup, in words. */
        fun label(kind: String) = when (kind) {
            KIND_AUTO -> "Automatic"; KIND_DAILY -> "Daily"; KIND_MONTHLY -> "Monthly"; KIND_MANUAL -> "Made by hand"
            KIND_PRE_UPDATE -> "Before an update"; KIND_PRE_RESTORE -> "Before a restore"; else -> kind
        }

        fun parseName(name: String): Pair<Long, String>? {
            val m = nameRegex.matchEntire(name) ?: return null
            val t = runCatching { stamp.parse(m.groupValues[1])!!.time }.getOrNull() ?: return null
            return t to m.groupValues[2]
        }

        /**
         * Called before the database is opened. When the app was updated, the raw database files
         * are copied aside so a failed schema migration can never destroy data. Once for each update: when Focus is closed
         * before its first start is over, the next one keeps that copy, which is of the database as the old version left it.
         */
        fun preUpdateCopy(context: Context, prefs: Prefs) {
            val last = prefs.lastVersionCode
            val src = context.getDatabasePath(AppDatabase.NAME)
            if (last == 0 || last == BuildConfig.VERSION_CODE || !src.exists()) return
            val updated = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }.getOrDefault(0L)
            val all = File(context.filesDir, "pre-update").apply { mkdirs() }; val name = "v$last-"
            if (updated > 0 && all.list().orEmpty().any { it.startsWith(name) && (it.removePrefix(name).toLongOrNull() ?: 0L) >= updated }) return
            // Under another name until it is whole.
            val half = File(all, "half").apply { deleteRecursively(); mkdirs() }
            listOf("", "-wal", "-shm").map { File(src.path + it) }.filter { it.exists() }.forEach { it.copyTo(File(half, it.name), overwrite = true) }
            half.renameTo(File(all, name + System.currentTimeMillis()))
        }
    }
}
