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
    const val CHANNEL = "due"
    private const val NOTE_ID = 4401

    /** Schedules the reminder for [hour] o'clock every day. */
    fun schedule(context: Context, hour: Int = 8) {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(hour, 0)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val work = PeriodicWorkRequestBuilder<DueWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, work)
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
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Due dates", NotificationManager.IMPORTANCE_DEFAULT))
        val title = listOfNotNull(
            today.size.takeIf { it > 0 }?.let { "$it due today" },
            overdue.size.takeIf { it > 0 }?.let { "$it overdue" },
        ).joinToString(", ")
        val body = (today + overdue).joinToString("\n") { it.title }
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(NOTE_ID, NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_timer).setContentTitle("Tasks: $title")
            .setContentText(body.lineSequence().first()).setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open).setAutoCancel(true).build())
    }
}

class DueWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result { runCatching { DueReminders.notify(applicationContext) }; return Result.success() }
}
