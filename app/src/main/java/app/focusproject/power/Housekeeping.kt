package app.focusproject.power

import androidx.work.BackoffPolicy
import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.focusproject.notes.Shrink
import app.focusproject.FocusApp
import app.focusproject.ai.NoteIndex
import app.focusproject.backup.BackupManager
import java.util.concurrent.TimeUnit

/**
 * All the work that can wait, done together in one go: a backup, the two search indexes, the calendar. The first change
 * asks for it; it runs a quarter of an hour later, or when Focus is left, and only the parts whose data really changed do
 * anything. It never starts on a low battery, waits for the charger when that is chosen on the Battery page, and steps
 * aside while Focus is on the screen.
 */
object Housekeeping {
    private const val SOON = "housekeeping"
    private const val NET = "housekeeping-twice-daily"
    /** Backups are at least this far apart, however much changes. */
    private const val GAP = 30 * 60_000L

    /** How often a job steps aside before it goes on anyway: after 10, 20 and 30 minutes. */
    private const val WAITS = 3
    const val WAIT_MINUTES = 10L

    @Volatile private var askedUntil = 0L

    /**
     * Whether a job that can wait should, because Focus is on the screen or on its way there. Android holds the jobs of an
     * app that is not used back and starts them the moment it is opened, just when its first page needs the phone.
     */
    fun giveWay(app: FocusApp, attempt: Int): Boolean = attempt < WAITS && (Awake.app.value || runCatching {
        ActivityManager.RunningAppProcessInfo().also { ActivityManager.getMyMemoryState(it) }.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }.getOrDefault(false))

    fun limits(app: FocusApp, net: NetworkType = NetworkType.NOT_REQUIRED): Constraints = Constraints.Builder()
        .setRequiresBatteryNotLow(true).setRequiredNetworkType(net).setRequiresCharging(app.prefs.workCharging).build()

    /** At the start of the app: the safety net, in case a wait was lost, and an end to the separate jobs of older versions. */
    fun start(app: FocusApp) {
        val wm = WorkManager.getInstance(app)
        if (app.prefs.jobsVersion < 1) { listOf("backup-soon", "backup-hourly", "note-index", "life-index").forEach { wm.cancelUniqueWork(it) }; app.prefs.jobsVersion = 1 }
        plan(app)
        if (app.changes.news(WorkLog.BACKUP, Changes.STUDY, Changes.NOTES, Changes.LIFE) != null) soon(app)
    }

    /** Sets the twice-daily net, again when the limits change. */
    fun plan(app: FocusApp) = WorkManager.getInstance(app).enqueueUniquePeriodicWork(NET, ExistingPeriodicWorkPolicy.UPDATE,
        PeriodicWorkRequestBuilder<HousekeepingWorker>(12, TimeUnit.HOURS).setConstraints(limits(app)).setInitialDelay(6, TimeUnit.HOURS).setBackoffCriteria(BackoffPolicy.LINEAR, WAIT_MINUTES, TimeUnit.MINUTES).build()).let { }

    /** Something changed. Asking again before it has run costs nothing. */
    fun soon(app: FocusApp, minutes: Long = 15) {
        val now = SystemClock.elapsedRealtime()
        if (now < askedUntil) return
        askedUntil = now + minutes * 60_000
        enqueue(app, minutes * 60, ExistingWorkPolicy.KEEP)
    }

    /** Focus was left. The phone is awake now, so what changed is looked after now rather than waking it again later. */
    fun left(app: FocusApp) {
        if (System.currentTimeMillis() - app.prefs.lastBackupAt < GAP || app.changes.news(WorkLog.BACKUP, Changes.STUDY, Changes.NOTES, Changes.LIFE) == null) return
        enqueue(app, 20, ExistingWorkPolicy.REPLACE)
    }

    private fun enqueue(app: FocusApp, seconds: Long, policy: ExistingWorkPolicy) {
        runCatching { WorkManager.getInstance(app).enqueueUniqueWork(SOON, policy, OneTimeWorkRequestBuilder<HousekeepingWorker>().setInitialDelay(seconds, TimeUnit.SECONDS).setConstraints(limits(app)).setBackoffCriteria(BackoffPolicy.LINEAR, WAIT_MINUTES, TimeUnit.MINUTES).build()) }
    }

    /** Does what there is to do. Returns the names of the parts that ran. [stop] is asked before each part; what was left out is still news to the next time. */
    suspend fun run(app: FocusApp, stop: () -> Boolean = { false }): List<String> {
        askedUntil = 0L
        val ran = mutableListOf<String>()
        val c = app.changes; val log = app.workLog
        suspend fun part(name: String, vararg what: String, work: suspend () -> Boolean) { if (!stop() && c.work(name, *what) { log.time(name) { runCatching { work() }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it; false } } }) ran += name }
        // Once a week the whole file is read through, so damage is found while there are good backups to go back to.
        val week = 7 * 86_400_000L
        if (app.startupProblem == null && System.currentTimeMillis() - app.prefs.checkedAt !in 0 until week && !stop()) log.time(WorkLog.CHECK) { if (app.healthy()) app.prefs.checkedAt = System.currentTimeMillis() }.also { ran += WorkLog.CHECK }
        // Before the backup, so it carries the smaller files.
        if (!stop()) runCatching { val from = SystemClock.elapsedRealtime(); if (Shrink.goOn(app)) { log.add(WorkLog.SHRINK, SystemClock.elapsedRealtime() - from); ran += WorkLog.SHRINK } }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
        // The first name is the job, so a job that failed or was stopped has its news kept for the next time.
        part(WorkLog.BACKUP, Changes.STUDY, Changes.NOTES, Changes.LIFE) { val from = System.currentTimeMillis(); app.backup.backup(BackupManager.KIND_AUTO); app.backup.packOld(); app.prefs.lastBackupAt >= from }
        // On the charger there is time to wait when the AI service says to slow down.
        val patience = if (app.getSystemService(android.os.BatteryManager::class.java)?.isCharging == true) 6 else 0
        part(WorkLog.NOTES, Changes.NOTES) { NoteIndex(app).prepare(patience); true }
        part(WorkLog.LIFE, Changes.LIFE) { app.lifeIndex.prepare(patience); true }
        if (app.prefs.calendarId >= 0 && app.repo.dao.segmentsToSync().isNotEmpty() && !stop()) { log.time(WorkLog.CALENDAR) { runCatching { app.calendar.syncNow() } }; ran += WorkLog.CALENDAR }
        return ran
    }
}

class HousekeepingWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as FocusApp; var stopped = false
        Housekeeping.run(app) { stopped = stopped || Housekeeping.giveWay(app, runAttemptCount); stopped }
        return if (stopped) Result.retry() else Result.success()
    }
}
