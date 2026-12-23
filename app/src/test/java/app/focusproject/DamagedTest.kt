package app.focusproject

import org.robolectric.Shadows.shadowOf
import app.focusproject.data.Prefs
import android.app.Application
import android.app.Instrumentation
import androidx.test.core.app.ApplicationProvider
import app.focusproject.backup.BackupManager
import app.focusproject.data.AppDatabase
import app.focusproject.data.Damage
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.RandomAccessFile

/** A database file that has gone bad on the phone's storage: Android deletes such a file, Focus keeps it and goes on with a backup. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DamagedTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val file get() = context.getDatabasePath(AppDatabase.NAME)

    private suspend fun fill(d: AppDatabase) {
        d.life().insertItems((0 until 4000).map { LifeItem(id = "x$it", kind = LifeKind.JOURNAL, title = "Day $it", body = "Words of the day $it ".repeat(20), day = it.toLong()) })
        d.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
    }
    private fun spoil(from: Int, step: Int) = RandomAccessFile(file, "rw").use { f -> val junk = ByteArray(4096) { (it * 31 + 7).toByte() }; for (p in from until (f.length() / 4096).toInt() step step) { f.seek(p * 4096L); f.write(junk) } }

    @Test fun aDamagedFileIsReportedAndNeverDeleted(): Unit = runBlocking {
        AppDatabase.build(context).also { fill(it); it.close() }; val size = file.length()
        for ((from, step) in listOf(40 to 3, 0 to 1_000_000)) {
            // Pages in the middle; then the very first one, without which it is no database at all.
            spoil(from, step); val said = mutableListOf<String>(); val d = AppDatabase.build(context) { said += it }
            assertTrue("Reading says so instead of finding nothing", runCatching { d.life().liveItems() }.isFailure); assertTrue("The app is told", said.isNotEmpty())
            assertTrue("The file is still there, whole", file.exists() && file.length() == size); runCatching { d.close() }
        }
    }

    @Test @Config(application = FocusApp::class) fun theNextStartPutsItAsideAndABackupTakesItsPlace(): Unit = runBlocking {
        val first = context as FocusApp; var again = 0; Damage.startAgain = { again++ }
        fill(first.db); assertTrue(first.backup.backup() in listOf(null, "No backup folder selected")); val good = first.backup.listInternal().first()
        first.db.close(); val size = file.length(); val damage = Damage(first); damage.found("Tree 5 page 123"); assertTrue(damage.isFound)

        // Focus starts again. The old file lies in a folder of its own, and the new one is empty.
        val next = Instrumentation.newApplication(FocusApp::class.java, context) as FocusApp; next.onCreate()
        assertEquals("Tree 5 page 123", next.startupProblem); assertTrue(!damage.isFound)
        val kept = File(context.filesDir, "damaged").walkTopDown().filter { it.name == AppDatabase.NAME }.toList(); assertEquals(1, kept.size); assertEquals(size, kept[0].length())
        assertEquals(0, next.db.life().liveItems().size)
        // An empty app is not backed up: that would push the good ones out.
        val had = next.backup.listInternal().size; assertEquals(BackupManager.WAITING, next.backup.backup()); assertEquals(had, next.backup.listInternal().size)

        // It asks again at every start until a backup was chosen.
        assertEquals("Tree 5 page 123", Damage(context).putAside())
        next.backup.restore(next.backup.read(good)); next.recovered()
        assertEquals(4000, next.db.life().liveItems().size); assertNull(next.startupProblem); assertNull(Damage(context).putAside())
        assertTrue(next.backup.backup() in listOf(null, "No backup folder selected")); next.db.close()
    }

    @Test fun anUpdatePutsTheRawFileAsideOnce(): Unit = runBlocking {
        AppDatabase.build(context).also { fill(it); it.close() }; val prefs = Prefs(context); val dir = File(context.filesDir, "pre-update"); val now = System.currentTimeMillis()
        val installed = shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName)
        BackupManager.preUpdateCopy(context, prefs); assertNull("A first start is no update", dir.list())
        prefs.lastVersionCode = BuildConfig.VERSION_CODE - 1; installed.lastUpdateTime = now - 60_000
        BackupManager.preUpdateCopy(context, prefs); val first = dir.listFiles()!!.single(); assertEquals(file.length(), File(first, AppDatabase.NAME).length())
        // Focus was closed before that start was over: the file on the phone may be of the new version by now, so the copy stays as it is.
        BackupManager.preUpdateCopy(context, prefs); assertEquals(listOf(first), dir.listFiles()!!.toList())
        // The update after that, with half a copy left from a phone that was switched off.
        installed.lastUpdateTime = System.currentTimeMillis() + 1; Thread.sleep(3); File(dir, "half").mkdirs(); File(dir, "half/${AppDatabase.NAME}").writeText("cut off")
        BackupManager.preUpdateCopy(context, prefs); assertEquals(2, dir.list()!!.size); assertTrue("half" !in dir.list()!!)
        assertTrue(dir.listFiles()!!.all { File(it, AppDatabase.NAME).length() == file.length() })
        prefs.lastVersionCode = BuildConfig.VERSION_CODE; BackupManager.preUpdateCopy(context, prefs); assertEquals(2, dir.list()!!.size)
    }

    @Test @Config(application = FocusApp::class) fun aRestoreFirstSavesWhatIsThere(): Unit = runBlocking {
        val app = context as FocusApp; fill(app.db); app.backup.backup(); val good = app.backup.listInternal().first(); val snap = app.backup.read(good)
        // The folder of the backups cannot be written to: nothing may be replaced then.
        val dir = File(app.filesDir, "backups"); val aside = File(app.filesDir, "backups-aside"); assertTrue(dir.renameTo(aside)); dir.writeText("in the way")
        app.db.life().insertItems(listOf(LifeItem(id = "new", kind = LifeKind.JOURNAL, title = "Written since", day = 1L)))
        assertNotNull(runCatching { app.backup.restore(snap) }.exceptionOrNull()); assertNotNull(app.db.life().item("new"))
        assertTrue(dir.delete() && aside.renameTo(dir)); app.backup.restore(snap)
        assertNull(app.db.life().item("new")); assertTrue(app.backup.listInternal().any { it.kind == BackupManager.KIND_PRE_RESTORE })
    }
}
