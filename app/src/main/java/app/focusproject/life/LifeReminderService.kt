package app.focusproject.life

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import app.focusproject.FocusApp
import app.focusproject.power.WorkLog
import app.focusproject.MainActivity
import app.focusproject.R
import app.focusproject.ai.AiScheduler
import java.time.LocalDateTime
import java.time.ZoneId

/** Two daily notifications: a morning one (bills, birthdays, tasks) and an evening check-in (journal, trackers, war mode). */
object LifeReminderService {
    const val CHANNEL = "life_reminders"
    // Their own numbers: 4411 and 4412 belong to the bubble and the ball, whose notifications these would replace.
    private const val MORNING_ID = 4415
    private const val EVENING_ID = 4416

    /** Sets the next alarm: whichever of the morning and evening hours comes first. */
    fun schedule(context: Context) {
        val prefs = (context.applicationContext as FocusApp).prefs
        val now = LocalDateTime.now()
        val times = listOf(prefs.lifeReminderHour, prefs.lifeEveningHour).filter { it in 0..23 }.map { h ->
            var t = now.toLocalDate().atTime(h, 0); if (!t.isAfter(now)) t = t.plusDays(1); t
        }
        val next = times.minOrNull() ?: return
        val pi = PendingIntent.getBroadcast(context, 4410, Intent(context, LifeReminderReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        AiScheduler.setAlarm(context, next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), pi)
    }

    suspend fun notify(context: Context) {
        val app = context.applicationContext as FocusApp
        val evening = LocalDateTime.now().hour >= 15
        if (evening && app.prefs.lifeEveningHour !in 0..23) return
        if (!evening && app.prefs.lifeReminderHour !in 0..23) return
        val lines = LifeReminders.compose(app.db.life().liveItems(), LifeLogic.today(), evening, app.db.life().liveTx())
        if (lines.isEmpty()) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Life reminders", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, "life"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(if (evening) EVENING_ID else MORNING_ID, NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle(if (evening) "Evening check-in" else "Life today").setContentText(lines.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n"))).setContentIntent(open).setAutoCancel(true).build())
    }
}

class LifeReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        kotlin.concurrent.thread {
            try { kotlinx.coroutines.runBlocking { runCatching { (context.applicationContext as FocusApp).workLog.time(WorkLog.REMINDERS) { LifeReminderService.notify(context) } } } }
            finally { LifeReminderService.schedule(context); pending.finish() }
        }
    }
}
