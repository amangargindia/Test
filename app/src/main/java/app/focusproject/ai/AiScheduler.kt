package app.focusproject.ai

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.focusproject.FocusApp
import app.focusproject.power.WorkLog
import app.focusproject.MainActivity
import app.focusproject.R
import app.focusproject.data.AiRepeat
import app.focusproject.data.AiSchedule
import app.focusproject.data.newId
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Runs AI tasks at their time: one exact alarm for the next one wakes a worker, which runs every task that is
 * due through the assistant (a new chat each time), posts its answer as a notification and sets the next alarm.
 */
object AiScheduler {
    const val CHANNEL = "ai"
    const val ADVICE = "ADVICE"
    const val ADVICE_PROMPT = "Daily advice: look at my data (yesterday, the last 7 days, today's plan, open tasks and reviews, KPIs, " +
        "flashcards due) and give me today's advice: where I stand, what to focus on first and one thing to change. " +
        "Take care of obvious things yourself."

    /** When [s] runs next, strictly after [after]; null when it will not run again. */
    fun nextRun(s: AiSchedule, after: ZonedDateTime): Long? {
        if (!s.enabled) return null
        val time = LocalTime.of((s.minuteOfDay / 60).coerceIn(0, 23), (s.minuteOfDay % 60).coerceIn(0, 59))
        val zone = after.zone
        if (s.repeat == AiRepeat.ONCE) {
            val at = LocalDate.ofEpochDay(s.onceDay ?: return null).atTime(time).atZone(zone)
            return if (at.isAfter(after) && (s.lastRunAt == null || s.lastRunAt < at.toInstant().toEpochMilli())) at.toInstant().toEpochMilli() else null
        }
        var day = after.toLocalDate()
        repeat(9) {
            val at = day.atTime(time).atZone(zone)
            val ok = when (s.repeat) {
                AiRepeat.DAILY -> true
                AiRepeat.WEEKDAYS -> day.dayOfWeek != DayOfWeek.SATURDAY && day.dayOfWeek != DayOfWeek.SUNDAY
                AiRepeat.WEEKLY -> s.days and (1 shl (day.dayOfWeek.value - 1)) != 0
                else -> false
            }
            if (ok && at.isAfter(after)) return at.toInstant().toEpochMilli()
            day = day.plusDays(1)
        }
        return null
    }

    fun describe(s: AiSchedule): String {
        val t = "%02d:%02d".format(s.minuteOfDay / 60, s.minuteOfDay % 60)
        return when (s.repeat) {
            AiRepeat.ONCE -> "Once, ${s.onceDay?.let { LocalDate.ofEpochDay(it) } ?: "?"} at $t"
            AiRepeat.DAILY -> "Every day at $t"
            AiRepeat.WEEKDAYS -> "Weekdays at $t"
            else -> DayOfWeek.entries.filter { s.days and (1 shl (it.value - 1)) != 0 }
                .joinToString(", ") { it.name.take(3).lowercase().replaceFirstChar { c -> c.uppercase() } } + " at $t"
        }
    }

    /** Adds the daily advice the first time (08:00, on); the person can change or switch it off. */
    suspend fun ensureAdvice(app: FocusApp) {
        val dao = app.repo.dao
        if (dao.aiSchedules().none { it.kind == ADVICE }) {
            dao.upsertAiSchedule(AiSchedule(title = "Daily advice", prompt = ADVICE_PROMPT, minuteOfDay = 8 * 60, kind = ADVICE, createdBy = "app"))
        }
    }

    /** Recomputes every next run and sets the alarm for the earliest. Call after any change and at start-up. */
    suspend fun sync(app: FocusApp) {
        val dao = app.repo.dao
        val now = ZonedDateTime.now()
        var earliest: Long? = null
        for (s in dao.aiSchedules()) {
            // A run that was missed (phone off) is kept so it runs now; otherwise move on to the next time.
            val keep = s.enabled && s.nextRunAt != null && s.nextRunAt <= now.toInstant().toEpochMilli() && (s.lastRunAt ?: 0) < s.nextRunAt
            val next = if (keep) s.nextRunAt else nextRun(s, now)
            if (next != s.nextRunAt) dao.upsertAiSchedule(s.copy(nextRunAt = next))
            if (next != null && (earliest == null || next < earliest)) earliest = next
        }
        val am = app.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(app, 7401, Intent(app, AiAlarmReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (earliest == null) { am.cancel(pi); return }
        val at = maxOf(earliest, System.currentTimeMillis() + 1000)
        setAlarm(app, at, pi)
    }

    /**
     * An alarm-clock alarm: the highest priority Android has. It is never delayed by battery saving or Doze and shows
     * the alarm icon. Falls back to an exact alarm if the phone refuses.
     */
    fun setAlarm(context: Context, at: Long, pi: PendingIntent) {
        val am = context.getSystemService(AlarmManager::class.java)
        val show = PendingIntent.getActivity(context, 7403, Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, "ai_schedules"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        runCatching { am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), pi) }
            .recoverCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
            .onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
    }

    fun runNow(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork("ai-schedules", ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<AiScheduleWorker>().setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST).build())
    }

    /** Runs one task now: a new chat with its prompt. Returns the chat id and the assistant's answer. */
    suspend fun run(app: FocusApp, s: AiSchedule, assistant: Assistant = Assistant(app)): Pair<String, String> {
        val chatId = newId()
        val prompt = "Scheduled task \"${s.title}\" (${describe(s)}), running now on its own while the user is not in the chat. " +
            "Do it fully, then end with a short summary (two sentences at most) for the notification.\n\nTask: ${s.prompt}"
        val history = assistant.send(chatId, emptyList(), prompt, approve = { _, _ -> false })
        val answer = history.lastOrNull { it["role"]?.jsonPrimitive?.contentOrNull == "assistant" }?.get("content")
            ?.let { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
        return chatId to answer
    }

    fun channel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "AI tasks and daily advice", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Arrives at the time you set, as an alarm-priority notification"
                enableVibration(true)
            })
    }

    fun notify(context: Context, id: String, title: String, text: String, chatId: String?, working: Boolean = false) {
        val nm = context.getSystemService(NotificationManager::class.java)
        channel(context)
        val open = PendingIntent.getActivity(context, id.hashCode(),
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_ROUTE, if (chatId != null) "assistant?chat=$chatId" else "assistant"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val plain = text.replace(Regex("[*_#`>]"), "").replace(Regex("\n{2,}"), "\n").trim()
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_ai)
            .setContentTitle(title)
            .setContentText(plain.lineSequence().firstOrNull().orEmpty())
            .setStyle(NotificationCompat.BigTextStyle().bigText(plain.take(1500)))
            .setContentIntent(open).setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .apply { if (working) setProgress(0, 0, true).setOnlyAlertOnce(false) else setOnlyAlertOnce(true) }
            .build()
        runCatching { nm.notify(id.hashCode(), n) }
    }
}

/** The alarm went off: tell the person at once that the task is starting, then do it in the background. */
class AiAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext as FocusApp
        kotlin.concurrent.thread {
            try {
                kotlinx.coroutines.runBlocking {
                    val now = System.currentTimeMillis()
                    app.repo.dao.aiSchedules().filter { it.enabled && it.nextRunAt != null && it.nextRunAt <= now + 60_000 }.forEach { s ->
                        AiScheduler.notify(app, s.id, if (s.kind == AiScheduler.ADVICE) "Today's advice" else s.title, "Working on it now...", null, working = true)
                    }
                }
            } catch (_: Throwable) {
            } finally {
                AiScheduler.runNow(context); pending.finish()
            }
        }
    }
}

class AiScheduleWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result { val app = applicationContext as FocusApp; return app.workLog.time(WorkLog.AI) { run(app) } }

    private suspend fun run(app: FocusApp): Result {
        val dao = app.repo.dao
        val now = System.currentTimeMillis()
        val assistant = Assistant(app)
        for (s in dao.aiSchedules().filter { it.enabled && it.nextRunAt != null && it.nextRunAt <= now + 60_000 }) {
            val title = if (s.kind == AiScheduler.ADVICE) "Today's advice" else s.title
            // Mark it as run first, so a crash or a retry does not run it twice.
            dao.upsertAiSchedule(s.copy(lastRunAt = now, nextRunAt = AiScheduler.nextRun(s.copy(lastRunAt = now), ZonedDateTime.ofInstant(Instant.ofEpochMilli(maxOf(now, s.nextRunAt!!)), ZoneId.systemDefault())), updatedAt = now))
            if (assistant.settings.key.isBlank()) {
                AiScheduler.notify(app, s.id, title, "Add an AI key to get this: open the assistant and tap \"Add a free AI key\".", null)
                continue
            }
            val (chatId, answer) = runCatching { AiScheduler.run(app, s, assistant) }.getOrElse { e ->
                AiScheduler.notify(app, s.id, "$title did not run", e.message ?: "Something went wrong", null)
                dao.aiSchedule(s.id)?.let { dao.upsertAiSchedule(it.copy(lastResult = "Failed: ${e.message}")) }
                continue
            }
            dao.aiSchedule(s.id)?.let { dao.upsertAiSchedule(it.copy(lastChatId = chatId, lastResult = answer.take(500))) }
            AiScheduler.notify(app, s.id, title, answer.ifBlank { "Done. Tap to see what it did." }, chatId)
        }
        AiScheduler.sync(app)
        return Result.success()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        AiScheduler.channel(applicationContext)
        val n = NotificationCompat.Builder(applicationContext, AiScheduler.CHANNEL).setSmallIcon(R.drawable.ic_stat_ai)
            .setContentTitle("AI assistant is working").setOngoing(true).build()
        return if (android.os.Build.VERSION.SDK_INT >= 29) ForegroundInfo(7402, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else ForegroundInfo(7402, n)
    }
}
