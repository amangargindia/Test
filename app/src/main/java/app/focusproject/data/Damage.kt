package app.focusproject.data

import android.content.Context
import android.content.Intent
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A database file that has gone bad. What Android does with one is delete it, and the app would then open empty without a
 * word. Here the file is kept: the moment SQLite finds the damage it is noted, Focus starts again, puts the file into a
 * folder of its own, opens a new one and shows the recovery page, where a backup is chosen.
 */
class Damage(private val context: Context) {
    // Plain files, not settings: they belong to this phone only and must not travel with a backup.
    private val found = File(context.noBackupFilesDir, "damage-found")
    private val waiting = File(context.noBackupFilesDir, "damage-waiting")

    /** The open database is damaged; from the next start on it is out of the way. */
    val isFound get() = found.exists()

    fun found(what: String) { if (!found.exists()) runCatching { found.writeText(what.ifBlank { "damaged" }) } }

    /** At the start, before the database is opened: a damaged one is put aside. Returns what was wrong until [over] is called, else null. */
    fun putAside(): String? {
        if (found.exists()) {
            val db = context.getDatabasePath(AppDatabase.NAME)
            val into = File(context.filesDir, "damaged/" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())).apply { mkdirs() }
            val moved = listOf("-wal", "-shm", "").map { File(db.path + it) }.filter { it.exists() }.all { it.renameTo(File(into, it.name)) }
            if (moved && found.copyTo(waiting, overwrite = true).exists()) found.delete()
        }
        return if (waiting.exists()) waiting.readText() else null
    }

    /** A backup has taken its place, or the person goes on without one. */
    fun over() { waiting.delete() }

    companion object {
        /** Focus starts again from nothing: everything in memory belongs to the damaged file. */
        internal var startAgain: (Context) -> Unit = { c ->
            c.packageManager.getLaunchIntentForPackage(c.packageName)?.component?.let { c.startActivity(Intent.makeRestartActivityTask(it)); Runtime.getRuntime().exit(0) }
        }
    }
}

/** Opens the database as Room does, except that a damaged file is reported instead of deleted. */
internal class KeepsDamaged(private val onDamaged: (String) -> Unit) : SupportSQLiteOpenHelper.Factory {
    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        val room = configuration.callback
        val callback = object : SupportSQLiteOpenHelper.Callback(room.version) {
            override fun onConfigure(db: SupportSQLiteDatabase) = room.onConfigure(db)
            override fun onCreate(db: SupportSQLiteDatabase) = room.onCreate(db)
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = room.onUpgrade(db, oldVersion, newVersion)
            override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = room.onDowngrade(db, oldVersion, newVersion)
            override fun onOpen(db: SupportSQLiteDatabase) = room.onOpen(db)
            override fun onCorruption(db: SupportSQLiteDatabase) = onDamaged("SQLite found a damaged page")
        }
        return FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(configuration.context).name(configuration.name)
            .noBackupDirectory(configuration.useNoBackupDirectory).allowDataLossOnRecovery(false).callback(callback).build())
    }
}
