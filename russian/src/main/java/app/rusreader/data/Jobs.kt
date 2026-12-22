package app.rusreader.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.rusreader.R
import app.rusreader.core.Core
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/** Work in the background: a sync now and then so stories are there without a connection, and the daily reminder. */
object Jobs {
    private const val SYNC = "russian-sync"
    private const val SEND = "russian-send"
    private const val REMIND = "russian-remind"
    private fun net(wifi: Boolean) = Constraints.Builder().setRequiredNetworkType(if (wifi) NetworkType.UNMETERED else NetworkType.CONNECTED).build()

    /** [again]: the settings changed. Otherwise a reminder already planned is left alone: the app may have been started just to show it. */
    fun plan(c: Context, look: Look, again: Boolean = true) = runCatching {
        val w = WorkManager.getInstance(c)
        if (look.autoSync) w.enqueueUniquePeriodicWork(SYNC, ExistingPeriodicWorkPolicy.UPDATE, PeriodicWorkRequestBuilder<SyncWork>(4, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (look.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
            .setInitialDelay(2, TimeUnit.HOURS).build())
        else w.cancelUniqueWork(SYNC)
        if (look.remindAt >= 0) {
            val now = LocalDateTime.now(); var at = now.toLocalDate().atTime(look.remindAt / 60, look.remindAt % 60)
            if (!at.isAfter(now)) at = at.plusDays(1)
            w.enqueueUniquePeriodicWork(REMIND, if (again) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<RemindWork>(24, TimeUnit.HOURS).setInitialDelay(Duration.between(now, at).toMinutes(), TimeUnit.MINUTES).build())
        } else w.cancelUniqueWork(REMIND)
    }
    fun sendSoon(c: Context, wifi: Boolean) = runCatching {
        WorkManager.getInstance(c).enqueueUniqueWork(SEND, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<SyncWork>().setConstraints(net(wifi)).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES).build())
    }
}

class SyncWork(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result = withContext(Dispatchers.Main) {
        val r = Rus.get(applicationContext)
        if (r.syncKey == null) return@withContext Result.success()
        r.awaitReady()
        try {
            val got = r.syncNow()
            if (got.fresh.isNotEmpty() && r.look.tellReady && !r._seen) Notices.storyReady(applicationContext, r.shelf.value[got.fresh.last()]?.title.orEmpty())
            Result.success()
        } catch (e: app.rusreader.core.RrError) { if (e.code.startsWith("RR-NET") || e.code.startsWith("RR-SYNC-5") || e.code == "RR-SYNC-409") Result.retry() else Result.success() }
    }
}

class RemindWork(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result = withContext(Dispatchers.Main) {
        val r = Rus.get(applicationContext); r.awaitReady()
        // A phone asleep, summer time or a journey moves the hour; then tomorrow's reminder is planned anew.
        val late = java.time.Instant.ofEpochMilli(r.nowMs()).atZone(java.time.ZoneId.systemDefault()).let { it.hour * 60 + it.minute } - r.look.remindAt
        try { remind(r) } finally { if (late !in 0..30) Jobs.plan(applicationContext, r.look) }
        Result.success()
    }
    private fun remind(r: Rus) {
        if (r.look.reminded == r.today()) return
        if (r.progress().todayDone) return
        val due = r.core.deck(Core.Deck.DUE).size; val ready = r.core.unread().size
        val text = listOfNotNull(if (due > 0) "$due ${if (due == 1) "card" else "cards"} due" else null, if (ready > 0) "$ready ${if (ready == 1) "story" else "stories"} to read" else null).joinToString(", ")
        if (text.isNotEmpty()) Notices.show(applicationContext, 7102, "Time for Russian", text.replaceFirstChar { it.uppercase() }, if (due > 0) "cards" else "read")
        r.look.reminded = r.today()
    }
}

object Notices {
    private const val CHANNEL = "russian"
    fun storyReady(c: Context, title: String) = show(c, 7101, "A new story is ready", title, "read")
    fun show(c: Context, id: Int, title: String, text: String, page: String) = runCatching {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Russian", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "New stories and the daily reminder" })
        val open = Rus.opener(c, page)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        nm.notify(id, NotificationCompat.Builder(c, CHANNEL).setSmallIcon(R.drawable.rr_book).setContentTitle(title).setContentText(text).setAutoCancel(true)
            .apply { if (open != null) setContentIntent(PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)) }.build())
    }
}
