package app.focusproject

import android.content.ContentProvider
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.IntentFilter
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.Message
import android.os.MessageQueue
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.test.core.app.ApplicationProvider
import app.focusproject.backup.BackupManager
import app.focusproject.backup.DriveApi
import app.focusproject.backup.DriveSync
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.Repository
import app.focusproject.data.SessionMode
import app.focusproject.data.SessionState
import app.focusproject.data.Snapshot
import app.focusproject.power.Changes
import app.focusproject.power.Housekeeping
import app.focusproject.power.HousekeepingWorker
import app.focusproject.power.WorkLog
import app.focusproject.strict.AppBlocks
import app.focusproject.strict.AppLockService
import app.focusproject.strict.StrictLock
import app.focusproject.timer.TimerService
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** What runs while nobody is using the app: counted, so it cannot creep back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BatteryTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val app get() = context as FocusApp

    // The lock and the blocks are shared by the whole process: a block left running here would guard the next test's phone.
    @Before @After fun clean() {
        listOf("strict", "app_blocks").forEach { context.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit() }
        StrictLock.resetForTests(); AppBlocks.resetForTests()
    }

    /**
     * Whether the next thing on the main thread is WorkManager noting that a job was planned. The app plans its jobs while it
     * starts and the notes come whenever they are ready, so they can fall into any test.
     */
    private fun ofTheStart(): Boolean {
        val next = MessageQueue::class.java.getDeclaredField("mMessages").apply { isAccessible = true }.get(Looper.getMainLooper().queue) as Message?
        return next?.callback?.javaClass?.name?.startsWith("androidx.lifecycle.LiveData") == true
    }

    /** Lets [ms] of time pass, one millisecond for each thing the main thread does; returns how many things it did. */
    private fun pass(ms: Long): Int {
        val end = SystemClock.elapsedRealtime() + ms; var n = 0
        val main = shadowOf(Looper.getMainLooper())
        while (SystemClock.elapsedRealtime() < end) {
            val next = main.nextScheduledTaskTime
            val left = end - SystemClock.elapsedRealtime()
            if (!next.isZero && next.toMillis() <= SystemClock.uptimeMillis()) { if (!ofTheStart()) n++; main.runOneTask(); ShadowSystemClock.advanceBy(Duration.ofMillis(1)) }
            else ShadowSystemClock.advanceBy(Duration.ofMillis(if (next.isZero) left else (next.toMillis() - SystemClock.uptimeMillis()).coerceIn(1, left)))
        }
        return n
    }

    private fun lockService() = Robolectric.buildService(AppLockService::class.java).create().get().also { s ->
        AppLockService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(s)
    }

    @Test fun `the app lock does nothing once every block is over`() {
        val blocks = AppBlocks.of(context)
        blocks.block(listOf("com.example.game"), 1000)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        assertTrue(!blocks.active)
        val s = lockService()
        val n = pass(10_000)
        println("BATTERY idle, a block long over: $n steps in 10 s")
        s.onDestroy()
        assertTrue("$n steps in ten idle seconds", n <= 4)
    }

    @Test fun `a running block is looked at calmly`() {
        AppBlocks.of(context).block(listOf("com.example.game"), 3_600_000)
        val s = lockService()
        val n = pass(30_000)
        println("BATTERY block running: $n steps in 30 s")
        s.onDestroy()
        assertTrue("$n steps in thirty seconds of a block", n <= 20)
    }

    /** As [pass], for work that also waits for other threads (the database): each quiet moment is given a little real time. */
    private fun live(ms: Long): Int {
        val end = SystemClock.elapsedRealtime() + ms; var n = 0; var quiet = 0
        val main = shadowOf(Looper.getMainLooper())
        while (SystemClock.elapsedRealtime() < end) {
            val next = main.nextScheduledTaskTime
            if (!next.isZero && next.toMillis() <= SystemClock.uptimeMillis()) { main.runOneTask(); n++; quiet = 0; continue }
            if (quiet++ < 6) { Thread.sleep(3); continue }
            quiet = 0
            val left = end - SystemClock.elapsedRealtime()
            ShadowSystemClock.advanceBy(Duration.ofMillis(if (next.isZero) left else (next.toMillis() - SystemClock.uptimeMillis()).coerceIn(1, left)))
        }
        return n
    }

    // ---------------- the study timer ----------------

    @Test fun `an hour of study wakes the timer about once a minute`() = runBlocking {
        val p = project("Exam"); val task = task(p.id)
        app.repo.startSession(task, SessionMode.STOPWATCH, "Read", null, null)
        val c = Robolectric.buildService(TimerService::class.java).create().startCommand(0, 0)
        live(5_000)
        val nm = shadowOf(context.getSystemService(android.app.NotificationManager::class.java))
        val before = nm.allNotifications.size
        val n = live(3_600_000)
        println("BATTERY an hour of the study timer: $n steps")
        // Each look asks the database five times and saves the time: a dozen short steps on the main thread.
        assertTrue("$n steps in an hour", n in 60..2_000)
        assertEquals("the notification was put up again and again", before, nm.allNotifications.size)
        val s = app.repo.dao.runningSession()!!
        assertTrue("the last sign of life was not kept", app.repo.pulse!!.last(s.id) >= s.startedAt)
        assertEquals("a sign of life every minute must not touch the sessions: every page that shows them would read them all again", s.startedAt, s.lastHeartbeat)
        app.repo.abandonSession("test"); c.destroy(); Unit
    }

    @Test fun `a session goes on when only Focus was closed, and pauses when the phone was off`() = runBlocking {
        val p = project("Exam"); val task = task(p.id)
        val s = app.repo.startSession(task, SessionMode.STOPWATCH, "Read", null, null)
        val t = System.currentTimeMillis()
        suspend fun longAgo() {
            app.repo.dao.segments(s.id).single().let { app.repo.dao.upsertSegment(it.copy(startedAt = t - 30 * 60_000L)) }
            app.repo.dao.upsertSession(app.repo.dao.session(s.id)!!.copy(startedAt = t - 30 * 60_000L, lastHeartbeat = t - 30 * 60_000L))
            app.repo.pulse!!.beat(s.id, t - 20 * 60_000L)
        }
        android.provider.Settings.Global.putInt(context.contentResolver, android.provider.Settings.Global.BOOT_COUNT, 7)
        app.timer.alive(); longAgo()
        app.timer.restoreAfterProcessStart()
        assertEquals("the phone was on all the time", SessionState.FOCUS, app.repo.dao.session(s.id)!!.state)
        android.provider.Settings.Global.putInt(context.contentResolver, android.provider.Settings.Global.BOOT_COUNT, 8)
        app.timer.restoreAfterProcessStart()
        assertEquals("after a restart the time it was off is a break", SessionState.BREAK, app.repo.dao.session(s.id)!!.state)
        app.repo.abandonSession("test"); Unit
    }

    // ---------------- work that waits for news ----------------

    @Test fun `a job sleeps until something it looks at changes`() {
        val c = app.changes
        c.mark(Changes.STUDY)
        val seen = c.news("job", Changes.STUDY, Changes.LIFE)!!
        c.mark(Changes.STUDY)   // while it runs
        c.done("job", seen)
        assertNotNull("a change made during the job is still news", c.news("job", Changes.STUDY, Changes.LIFE))
        c.done("job", c.news("job", Changes.STUDY, Changes.LIFE)!!)
        assertNull(c.news("job", Changes.STUDY, Changes.LIFE))
        c.mark(Changes.NOTES)
        assertNull("notes are not its business", c.news("job", Changes.STUDY, Changes.LIFE))
        assertTrue(c.settings("a")); assertFalse("the same settings are no change", c.settings("a")); assertTrue(c.settings("b"))
    }

    @Test fun `housekeeping does only what is new`() = runBlocking {
        project("Exam"); app.life.put(LifeItem(kind = LifeKind.QUOTE, title = "Slow is smooth"))
        assertTrue(Housekeeping.run(app).containsAll(listOf(WorkLog.BACKUP, WorkLog.LIFE)))
        assertEquals("nothing changed, nothing is done", emptyList<String>(), Housekeeping.run(app))
        app.life.put(LifeItem(kind = LifeKind.QUOTE, title = "Smooth is fast"))
        assertEquals(listOf(WorkLog.BACKUP, WorkLog.LIFE), Housekeeping.run(app))
        app.prefs.lastBackupAt = 5   // a note a job keeps about itself
        assertEquals(emptyList<String>(), Housekeeping.run(app))
        val rows = app.workLog.rows()
        assertEquals(2, rows.first { it.what == WorkLog.BACKUP }.times)
    }

    @Test fun `the work steps aside while Focus is open and forgets nothing`() = runBlocking {
        project("Exam"); app.life.put(LifeItem(kind = LifeKind.QUOTE, title = "Slow is smooth"))
        assertEquals("a page is open, nothing is done", emptyList<String>(), Housekeeping.run(app) { true })
        var asked = 0
        val some = Housekeeping.run(app) { asked++ > 2 }
        assertTrue("opened halfway: the rest waits", WorkLog.LIFE !in some)
        assertTrue("and is done the next time", WorkLog.LIFE in Housekeeping.run(app))
        assertEquals(emptyList<String>(), Housekeeping.run(app))
        assertFalse("nobody waits for ever", Housekeeping.giveWay(app, 3))
        val page = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).create().start()
        app.life.put(LifeItem(kind = LifeKind.QUOTE, title = "Smooth is fast"))
        fun job(tries: Int) = androidx.work.testing.TestListenableWorkerBuilder<HousekeepingWorker>(context).setRunAttemptCount(tries).build()
        assertEquals(androidx.work.ListenableWorker.Result.retry(), job(0).doWork())
        assertNotNull(app.changes.news(WorkLog.LIFE, Changes.LIFE))
        assertEquals(androidx.work.ListenableWorker.Result.success(), job(3).doWork())
        assertNull(app.changes.news(WorkLog.LIFE, Changes.LIFE))
        page.stop().destroy(); Unit
    }

    @Test fun `the log of work adds up by day and forgets old days`() {
        val log = app.workLog; val today = java.time.LocalDate.now().toEpochDay()
        log.add("x", 40, today - 40); log.add("x", 100, today - 3); log.add("x", 20, today); log.add("x", 30, today); log.add("y", 5, today)
        assertEquals(listOf(WorkLog.Row("x", 2, 50), WorkLog.Row("y", 1, 5)), log.rows(1, today).filter { it.what in listOf("x", "y") })
        assertEquals(150L, log.rows(7, today).first { it.what == "x" }.ms)
        log.add("x", 1, today + 1)
        assertEquals("days older than a month are gone", 151L, log.rows(90, today + 1).first { it.what == "x" }.ms)
    }

    // ---------------- backups: only what is new, and all of it comes back ----------------

    private suspend fun task(projectId: String): String {
        val phase = app.repo.dao.allPhases().first { it.projectId == projectId }; val habit = app.repo.createHabit(phase.id, "Habit", 0xFF33B679, "math")
        return app.repo.createTask(habit.id, "Task", "", 60).id
    }
    private suspend fun project(name: String) = app.repo.createProject(name, "", 0xFF3F51B5, "Phase 1")

    private fun picture(name: String, size: Int) = File(context.filesDir, "attachments").apply { mkdirs() }.let { File(it, name) }.apply { writeBytes(ByteArray(size) { (it * 7 + size).toByte() }) }

    @Test fun `Drive gets each file once and gives everything back`() = runBlocking {
        val drive = FakeDrive(); val sync = DriveSync(app) { drive }
        project("Exam"); val a = picture("a.jpg", 5_000); picture("b.jpg", 7_000)
        val body = a.readBytes()
        assertNull(sync.backupNow())
        assertEquals(setOf("attachments/a.jpg", "attachments/b.jpg"), drive.sent.filter { it.startsWith("attachments/") }.toSet())
        assertTrue(DriveSync.LATEST in drive.names("Focus backups"))
        assertTrue(sync.nothingNew())
        drive.sent.clear(); picture("c.jpg", 900); app.life.put(LifeItem(kind = LifeKind.QUOTE, title = "New"))
        assertFalse(sync.nothingNew())
        assertNull(sync.backupNow())
        assertEquals("only the new picture goes up", listOf("attachments/c.jpg"), drive.sent.filter { it.startsWith("attachments/") })
        assertEquals("one small zip, copied by Drive itself", 1, drive.sent.count { it.endsWith(".zip") })
        assertEquals(1, drive.names("Focus backups").count { it == DriveSync.LATEST })
        // A new phone: no data, no files.
        File(context.filesDir, "attachments").deleteRecursively(); project("Other")
        sync.restore(sync.listBackups().first(), withSettings = false)
        assertEquals(listOf("Exam"), app.repo.dao.allProjects().filter { it.deletedAt == null }.map { it.name })
        assertArrayEquals(body, a.readBytes()); assertEquals(900, File(a.parentFile, "c.jpg").length())
        assertEquals("New", app.db.life().liveItems().first { it.kind == LifeKind.QUOTE }.title)
    }

    @Test fun `a Drive backup of an older version still comes back, and nothing gets out of its folder`() = runBlocking {
        val drive = FakeDrive(); val sync = DriveSync(app) { drive }
        project("Old")
        val zip = File(context.cacheDir, "old.zip")
        ZipOutputStream(zip.outputStream()).use { z ->
            fun add(n: String, b: ByteArray) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() }
            add("data.json", Repository.json.encodeToString(Snapshot.serializer(), app.repo.snapshot("1.30.0")).toByteArray())
            add("attachments/old.jpg", ByteArray(123)); add("attachments/../../evil.txt", ByteArray(4)); add("other/x", ByteArray(4))
        }
        val folder = drive.createFolder(DriveSync.FOLDER); val id = drive.upload(folder, "focus-2026-11-01_08-00.zip", "application/zip", zip, null)
        project("Newer")
        sync.restore(DriveSync.Remote(id, "focus-2026-11-01_08-00.zip", zip.length(), ""), withSettings = false)
        assertEquals(listOf("Old"), app.repo.dao.allProjects().filter { it.deletedAt == null }.map { it.name })
        assertEquals(123, File(context.filesDir, "attachments/old.jpg").length())
        assertFalse(File(context.filesDir, "evil.txt").exists() || File(context.filesDir.parentFile, "evil.txt").exists())
    }

    @Test fun `a failed upload keeps its news for the next time`() = runBlocking {
        val drive = FakeDrive(); val sync = DriveSync(app) { drive }
        project("Exam"); picture("a.jpg", 100)
        drive.broken = true
        assertNotNull(sync.backupNow()); assertFalse(sync.nothingNew())
        drive.broken = false
        assertNull(sync.backupNow()); assertTrue("attachments/a.jpg" in drive.sent)
    }

    @Test fun `the backup folder gets each file once and gives everything back`() = runBlocking {
        val docs = FakeDocs.install(context); val root = docs.root
        app.prefs.backupFolderUri = DocumentsContract.buildTreeDocumentUri(FakeDocs.AUTHORITY, FakeDocs.TOP).toString()
        project("Exam"); picture("a.jpg", 3_000); val deep = File(context.filesDir, "sources/s1").apply { mkdirs() }; File(deep, "book.pdf").writeBytes(ByteArray(50) { 3 })
        assertNull(app.backup.backup(BackupManager.KIND_AUTO))
        assertEquals(3_000, File(root, "focus-files/attachments/a.jpg").length()); assertEquals(50, File(root, "focus-files/sources/s1/book.pdf").length())
        assertEquals("one automatic, one daily, one monthly copy", 3, root.list()!!.count { it.endsWith(".json.gz") })
        // A second run with one new and one changed picture copies those two.
        picture("b.jpg", 10); picture("a.jpg", 2_000); docs.created.clear()
        assertNull(app.backup.backup(BackupManager.KIND_AUTO))
        assertEquals(listOf("a.jpg", "b.jpg"), docs.created.filter { it.endsWith(".jpg") }.sorted())
        assertEquals(2_000, File(root, "focus-files/attachments/a.jpg").length()); assertEquals(listOf("a.jpg", "b.jpg"), File(root, "focus-files/attachments").list()!!.sorted())
        docs.created.clear(); assertNull(app.backup.backup(BackupManager.KIND_AUTO))
        assertEquals("nothing new, no file copied", emptyList<String>(), docs.created.filter { !it.endsWith(".json.gz") })
        // A new phone finds it all again.
        val newest = app.backup.listFolder().first()
        File(context.filesDir, "attachments").deleteRecursively(); File(context.filesDir, "sources").deleteRecursively(); project("Other")
        app.backup.restore(app.backup.read(newest))
        assertEquals(listOf("Exam"), app.repo.dao.allProjects().filter { it.deletedAt == null }.map { it.name })
        assertEquals(2_000, File(context.filesDir, "attachments/a.jpg").length()); assertEquals(50, File(context.filesDir, "sources/s1/book.pdf").length())
    }

    @Test fun `copies are packed, and the old large ones too, with nothing lost`() = runBlocking {
        project("Exam"); repeat(300) { app.life.put(LifeItem(kind = LifeKind.QUOTE, title = "Quote number $it", body = "Slow is smooth and smooth is fast")) }
        val dir = File(context.filesDir, "backups"); val snap = app.repo.snapshot("1.30.0"); val plain = Repository.json.encodeToString(Snapshot.serializer(), snap)
        val old = File(dir.apply { mkdirs() }, "focus-20261201-101010-manual.json").apply { writeText(plain) }; val before = app.backup.listInternal().first { it.kind == "manual" }
        val raw = File(context.filesDir, "pre-update/v38-1/focus.db").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(300_000) { (it % 251).toByte() }) }; val small = File(raw.parentFile, "focus.db-shm").apply { writeBytes(ByteArray(10)) }
        File(dir, "focus-20261201-111111-auto.json.gz.tmp").writeText("cut off")
        app.backup.backup(BackupManager.KIND_AUTO)
        val new = app.backup.listInternal().first { it.kind == BackupManager.KIND_AUTO }
        assertTrue("${new.size} of ${plain.length}", new.name.endsWith(".json.gz") && new.size * 5 < plain.length)
        assertFalse("what was cut off is of no use", dir.list()!!.any { it.endsWith(".tmp") })
        assertEquals("a plain copy and a raw file", 2, app.backup.packOld()); assertEquals(0, app.backup.packOld())
        assertFalse(old.exists() || raw.exists()); assertTrue(small.exists())
        java.util.zip.GZIPInputStream(File(raw.path + ".gz").inputStream()).use { z -> assertTrue(z.readBytes().withIndex().all { (i, b) -> b == (i % 251).toByte() }) }
        val after = app.backup.listInternal().first { it.kind == "manual" }; assertEquals(before.time, after.time)
        assertEquals("the same content", snap, app.backup.read(after)); assertEquals("a list made before it was packed still works", snap, app.backup.read(before))
        assertEquals(snap.lifeItems.size, app.backup.read(new).lifeItems.size)
    }

    @Test fun `a full backup folder costs that copy and nothing else`() = runBlocking {
        val docs = FakeDocs.install(context); app.prefs.backupFolderUri = DocumentsContract.buildTreeDocumentUri(FakeDocs.AUTHORITY, FakeDocs.TOP).toString()
        val dir = File(context.filesDir, "backups").apply { mkdirs() }; (0 until 60).forEach { File(dir, "focus-20260101-0000%02d-auto.json".format(it)).writeText("{}") }
        File(context.filesDir, "attachments/a.jpg").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(900)) }
        docs.full = true; app.backup.backup(BackupManager.KIND_AUTO); val said = app.backup.backup(BackupManager.KIND_AUTO)
        assertTrue(said, said!!.startsWith("Could not write to the backup folder")); assertEquals(said, app.prefs.lastBackupError)
        assertEquals("no half of a file in the folder", emptyList<String>(), docs.root.walkTopDown().filter { it.isFile }.map { it.name }.toList())
        val left = app.backup.listInternal(); assertEquals("those on the phone are tidied", 48, left.count { it.kind == BackupManager.KIND_AUTO }); assertTrue(left.any { it.kind == BackupManager.KIND_MONTHLY })
        docs.full = false; assertNull(app.backup.backup(BackupManager.KIND_MANUAL)); assertTrue(docs.root.list()!!.any { "-manual.json.gz" in it }); assertEquals(900, File(docs.root, "focus-files/attachments/a.jpg").length())
    }

    @Test fun `old copies are cleared but never the ones made by hand or before a restore`() = runBlocking {
        val docs = FakeDocs.install(context); val root = docs.root
        app.prefs.backupFolderUri = DocumentsContract.buildTreeDocumentUri(FakeDocs.AUTHORITY, FakeDocs.TOP).toString()
        (0 until 60).forEach { File(root, "focus-20260101-0000%02d-auto.json".format(it)).writeText("{}") }
        listOf("manual", "prerestore", "preupdate").forEach { k -> File(root, "focus-20250101-000000-$k.json").writeText("{}") }
        File(root, "my own file.txt").writeText("keep")
        app.backup.backup(BackupManager.KIND_AUTO)
        val left = root.list()!!
        for (n in listOf("auto.json", "auto.json.gz", "auto (1).json", "auto.json.gz (1)", "auto.json (2).gz", "auto.json.gz.bin")) assertEquals(n, "auto", BackupManager.parseName("focus-20261222-170000-$n")?.second)
        for (n in listOf("focus-20261222-170000-auto.json.gz.tmp", "focus-20261222-170000-auto.json.tmp", "focus-latest.zip", "my focus-20261222-170000-auto.json")) assertNull(n, BackupManager.parseName(n))
        assertEquals("the new packed one and 47 of the old", 48, left.count { it.endsWith("-auto.json") } + left.count { it.endsWith("-auto.json.gz") }); assertEquals(1, left.count { it.endsWith("-auto.json.gz") })
        assertTrue(left.toList().containsAll(listOf("focus-20250101-000000-manual.json", "focus-20250101-000000-prerestore.json", "focus-20250101-000000-preupdate.json", "my own file.txt")))
    }
}

/** Google Drive, in memory. */
class FakeDrive : DriveApi {
    private class F(val id: String, val name: String, val folder: String?, var body: ByteArray?)
    private val all = mutableListOf<F>(); val sent = mutableListOf<String>(); var broken = false; private var n = 0
    private fun put(name: String, folder: String?, body: ByteArray?) = F("id${n++}", name, folder, body).also { all += it }.id
    fun names(folder: String) = all.first { it.name == folder }.let { f -> all.filter { it.folder == f.id }.map { it.name } }
    override fun exists(id: String) = all.any { it.id == id }
    override fun findFolder(name: String, parent: String?) = all.firstOrNull { it.name == name && it.body == null && it.folder == parent }?.id
    override fun createFolder(name: String, parent: String?) = put(name, parent, null)
    override fun list(folder: String) = all.filter { it.folder == folder && it.body != null }.map { DriveSync.Remote(it.id, it.name, it.body!!.size.toLong(), it.id) }
    override fun upload(folder: String, name: String, mime: String, file: File, existingId: String?): String {
        if (broken) error("Google Drive error 503")
        sent += name; val b = if (file.isFile) file.readBytes() else ByteArray(0)
        return all.firstOrNull { it.id == existingId }?.let { it.body = b; it.id } ?: put(name, folder, b)
    }
    override fun copy(id: String, name: String, folder: String) = put(name, folder, all.first { it.id == id }.body)
    override fun download(id: String, to: File) { to.writeBytes(all.first { it.id == id }.body!!) }
    override fun delete(id: String) { all.removeAll { it.id == id } }
}

/** A folder on the phone as Android's file picker hands it out. (Robolectric cannot run a real DocumentsProvider, so this answers its questions itself.) */
class FakeDocs : ContentProvider() {
    val root by lazy { File(context!!.cacheDir, "picked").apply { deleteRecursively(); mkdirs() } }
    val created = mutableListOf<String>()
    private fun f(id: String) = if (id == TOP) root else File(root, id.removePrefix("$TOP/"))
    private fun MatrixCursor.row(id: String) { val f = f(id); addRow(columnNames.map { when (it) {
        Document.COLUMN_DOCUMENT_ID -> id; Document.COLUMN_DISPLAY_NAME -> f.name; Document.COLUMN_SIZE -> f.length(); Document.COLUMN_LAST_MODIFIED -> f.lastModified()
        Document.COLUMN_MIME_TYPE -> if (f.isDirectory) Document.MIME_TYPE_DIR else "application/octet-stream"
        Document.COLUMN_FLAGS -> Document.FLAG_SUPPORTS_WRITE or Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_RENAME or Document.FLAG_DIR_SUPPORTS_CREATE; else -> null } }) }
    override fun onCreate() = true
    override fun query(uri: Uri, p: Array<out String>?, sel: String?, args: Array<out String>?, sort: String?): Cursor {
        val id = DocumentsContract.getDocumentId(uri); val c = MatrixCursor(p)
        if (uri.lastPathSegment == "children") f(id).list().orEmpty().sorted().forEach { c.row("$id/$it") } else if (f(id).exists()) c.row(id)
        return c
    }
    var full = false
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = if (full && 'w' in mode) throw java.io.FileNotFoundException("No space left") else ParcelFileDescriptor.open(f(DocumentsContract.getDocumentId(uri)), ParcelFileDescriptor.parseMode(mode))
    @Suppress("DEPRECATION")
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val uri = extras!!.getParcelable<Uri>("uri")!!; val id = DocumentsContract.getDocumentId(uri); val name = extras.getString(Document.COLUMN_DISPLAY_NAME).orEmpty()
        fun at(doc: String) = Bundle().apply { putParcelable("uri", DocumentsContract.buildDocumentUriUsingTree(uri, doc)) }
        return when (method) {
            // As the phone's own files do: a name that is taken gets a number.
            "android:createDocument" -> {
                val plain = name.substringBeforeLast('.'); val ext = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
                val free = generateSequence(0) { it + 1 }.map { if (it == 0) name else "$plain ($it)$ext" }.first { !File(f(id), it).exists() }
                File(f(id), free).let { if (extras.getString(Document.COLUMN_MIME_TYPE) == Document.MIME_TYPE_DIR) it.mkdirs() else it.createNewFile() }; created += name; at("$id/$free")
            }
            "android:deleteDocument" -> { f(id).delete(); Bundle() }
            "android:renameDocument" -> { check(f(id).renameTo(File(f(id).parentFile, name))); at(id.substringBeforeLast('/') + "/$name") }
            else -> Bundle()
        }
    }
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, v: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0

    companion object {
        const val AUTHORITY = "com.example.files"; const val TOP = "primary:Focus"
        fun install(context: Context): FakeDocs {
            // Android asks whether a documents provider stands behind the address.
            val me = ComponentName(context, FakeDocs::class.java)
            shadowOf(context.packageManager).apply {
                addOrUpdateProvider(ProviderInfo().apply { packageName = me.packageName; name = me.className; authority = AUTHORITY; exported = true; applicationInfo = context.applicationInfo })
                addIntentFilterForProvider(me, IntentFilter(DocumentsContract.PROVIDER_INTERFACE))
            }
            return Robolectric.buildContentProvider(FakeDocs::class.java).create(AUTHORITY).get()
        }
    }
}

/** Android refuses a class with an illegal method name; the Kotlin compiler can leave one behind (see Overlay.kt). */
class CompiledCodeTest {
    @Test fun `no class carries a leftover of the compiler`() {
        val at = File(app.focusproject.data.LifeItem::class.java.protectionDomain.codeSource.location.toURI())
        val mark = "NON_LOCAL_RETURN$".toByteArray(Charsets.ISO_8859_1)
        fun ByteArray.has(m: ByteArray): Boolean { outer@ for (i in 0..size - m.size) { for (j in m.indices) if (this[i + j] != m[j]) continue@outer; return true }; return false }
        val bad = mutableListOf<String>(); var n = 0
        if (at.isDirectory) at.walkTopDown().filter { it.extension == "class" }.forEach { n++; if (it.readBytes().has(mark)) bad += it.name }
        else ZipFile(at).use { z -> z.entries().asSequence().filter { it.name.endsWith(".class") }.forEach { e -> n++; if (z.getInputStream(e).readBytes().has(mark)) bad += e.name } }
        assertTrue("the classes were found", n > 500)
        assertEquals(emptyList<String>(), bad)
    }
}
