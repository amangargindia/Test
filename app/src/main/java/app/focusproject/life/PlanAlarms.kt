package app.focusproject.life

import android.app.AlarmManager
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
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Reminders of events and tasks, at the minutes before them that were chosen. One alarm is set at a time: the next one due. */
object PlanAlarms {
    private const val CHANNEL = "life_plans"

    data class Due(val at: Long, val item: LifeItem, val before: Int)

    /** Every reminder that falls after [from] and up to [to]. */
    fun due(items: List<LifeItem>, from: Long, to: Long): List<Due> {
        val a = LifeLogic.dayOf(from); val b = LifeLogic.dayOf(to) + 8
        return LifePlan.expand(items.filter { (it.kind == LifeKind.EVENT || it.kind == LifeKind.TASK && !it.flag) && it.extra.startsWith("{") }, a, b).flatMap { i ->
            val day = i.day ?: return@flatMap emptyList()
            // An all-day plan is reminded of from nine in the morning.
            val start = i.at ?: (LifeLogic.startOf(day) + 9 * 3_600_000L)
            LifePlan.of(i).remind.map { Due(start - LifePlan.lead(it, i.at == null) * 60_000L, i, it) }.distinctBy { it.at }
        }.filter { it.at in (from + 1)..to }.sortedBy { it.at }
    }

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    fun start(app: FocusApp) {
        app.appScope.launch {
            app.tables("life_items").debounce(800).map { app.db.life().planned() }.distinctUntilChanged().collect { runCatching { schedule(app, it) } }
        }
    }

    private fun schedule(app: FocusApp, items: List<LifeItem>, now: Long = System.currentTimeMillis()) {
        val pi = PendingIntent.getBroadcast(app, 4420, Intent(app, PlanAlarmReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val am = app.getSystemService(AlarmManager::class.java)
        val next = due(items, now, now + 60L * 86_400_000L).firstOrNull() ?: return am.cancel(pi)
        runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, pi) }.onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, pi) }
    }

    suspend fun fire(app: FocusApp, now: Long = System.currentTimeMillis()) {
        val items = app.db.life().planned()
        // Anything missed in the last half hour (the phone was off) is still worth saying; older than that is not.
        val from = maxOf(app.prefs.planAlarmAt, now - 30 * 60_000L); app.prefs.planAlarmAt = now
        val nm = app.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Events and tasks", NotificationManager.IMPORTANCE_HIGH))
        due(items, from, now).forEach { d ->
            val i = d.item; val p = LifePlan.of(i)
            val open = PendingIntent.getActivity(app, i.id.hashCode(), Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, "life/calendar?tab=Day&item=${i.id}"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            nm.notify(i.id.hashCode(), NotificationCompat.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_stat_timer).setContentTitle(LifeText.plain(i.title))
                .setContentText(listOf(LifeLogic.dayLabel(i.day) + (i.at?.let { " at ${TimeBlocks.at(it)}" } ?: ""), p.place).filter { it.isNotBlank() }.joinToString("  ·  "))
                .setContentIntent(open).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_EVENT).apply {
                    // A plan about a study task can start its timer from here.
                    LifeLinks.ids("${i.title}\n${i.body}", "task").firstOrNull()?.let { (_, id) -> addAction(0, "Start the timer", PendingIntent.getActivity(app, "start$id".hashCode(), Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, "start/$id"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)) }
                }.build())
        }
        schedule(app, items, now)
    }
}

class PlanAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync(); val app = context.applicationContext as FocusApp
        app.appScope.launch { try { runCatching { app.workLog.time(WorkLog.REMINDERS) { PlanAlarms.fire(app) } } } finally { pending.finish() } }
    }
}
