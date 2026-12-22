package app.focusproject.reminders

import app.focusproject.data.ProjectStatus
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.focusproject.FocusApp
import app.focusproject.power.WorkLog
import app.focusproject.MainActivity
import app.focusproject.R
import app.focusproject.data.TaskItem
import app.focusproject.data.TaskStatus
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** A morning notification listing tasks of the active project that are due today or overdue. */
object DueReminders {
    private const val WORK = "due-reminder"
    const val CHANNEL = "due_alarm"
    private const val NOTE_ID = 4401

    /**
     * Sets the reminder for [hour] o'clock as an alarm-clock alarm (never delayed by battery saving); it sets the
     * next one each time it fires. Replaces the old background-work version.
     */
    fun schedule(context: Context, hour: Int = 8) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(hour, 0)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val pi = PendingIntent.getBroadcast(context, 4402, Intent(context, DueAlarmReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        app.focusproject.ai.AiScheduler.setAlarm(context, next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), pi)
    }

    /** Due today, then overdue, of open tasks with a due date. */
    fun dueTasks(tasks: List<TaskItem>, today: LocalDate = LocalDate.now(), locked: Set<String> = emptySet()): Pair<List<TaskItem>, List<TaskItem>> {
        val zone = ZoneId.systemDefault()
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val open = tasks.filter { it.deletedAt == null && it.status != TaskStatus.DONE && it.dueDate != null && it.id !in locked }
        return open.filter { it.dueDate!! in start until end } to open.filter { it.dueDate!! < start }.sortedBy { it.dueDate }
    }

    suspend fun notify(context: Context) {
        val app = context.applicationContext as FocusApp
        // Every open project counts, not only the one shown.
        val projects = app.repo.dao.allProjects().filter { it.deletedAt == null && it.status != ProjectStatus.COMPLETED }
        val today = mutableListOf<TaskItem>()
        val overdue = mutableListOf<TaskItem>()
        for (project in projects) {
            val (t, o) = dueTasks(app.repo.dao.allTasksOfProject(project.id), locked = app.repo.currentLocks(project.id).keys)
            today += t; overdue += o
        }
        if (today.isEmpty() && overdue.isEmpty()) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Due dates", NotificationManager.IMPORTANCE_HIGH))
        val title = listOfNotNull(
            today.size.takeIf { it > 0 }?.let { "$it due today" },
            overdue.size.takeIf { it > 0 }?.let { "$it overdue" },
        ).joinToString(", ")
        val body = (today + overdue).joinToString("\n") { it.title }
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(NOTE_ID, NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_timer).setContentTitle("Tasks: $title")
            .setContentText(body.lineSequence().first()).setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open).setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_REMINDER).build())
    }
}

class DueWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result { runCatching { DueReminders.notify(applicationContext) }; return Result.success() }
}

/** The morning alarm: show what is due, then set tomorrow's. */
class DueAlarmReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        kotlin.concurrent.thread {
            try { kotlinx.coroutines.runBlocking { runCatching { (context.applicationContext as FocusApp).workLog.time(WorkLog.REMINDERS) { DueReminders.notify(context) } } } }
            finally { DueReminders.schedule(context); pending.finish() }
        }
    }
}
