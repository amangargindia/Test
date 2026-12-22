package app.focusproject.timer

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import app.focusproject.FocusApp
import app.focusproject.MainActivity
import app.focusproject.R
import app.focusproject.data.SegmentType
import app.focusproject.data.SessionMode
import app.focusproject.data.SessionState
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Foreground service that keeps the process alive while a session runs and shows the
 * live timer in the notification. It holds no state of its own: everything is read from
 * the database, so if Android kills it nothing is lost.
 */
class TimerService : LifecycleService() {
    private val app get() = application as FocusApp
    private var loop: Job? = null
    private var forgottenWarned = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        // startForeground must be called promptly after every startForegroundService call.
        if (loop == null) {
            startInForeground(placeholder())
            shown = null
            loop = lifecycleScope.launch { run() }
        } else { shown = null; nudge.trySend(Unit) }   // something changed (a break, a resume, another goal): look again now
        return START_STICKY
    }

    private fun startInForeground(n: Notification) {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIF_ID, n, type)
    }

    /**
     * The clock in the notification runs by itself (Android draws it), so this only looks in when something is due: the end
     * of a block or a break, and once a minute to note that the phone is on.
     */
    private suspend fun run() {
        while (lifecycleScope.isActive) {
            if (!render()) { loop = null; stopSelfCleanly(); return }
            app.timer.checkPomodoro()
            app.timer.alive()
            checkForgotten()
            withTimeoutOrNull(untilNext()) { nudge.receive() }
        }
    }

    private val nudge = Channel<Unit>(Channel.CONFLATED)

    private suspend fun untilNext(): Long {
        val s = app.repo.dao.runningSession() ?: return 0
        if (s.mode != SessionMode.POMODORO) return MINUTE
        val open = app.repo.dao.openSegment(s.id) ?: return MINUTE
        val length = if (open.type == SegmentType.FOCUS) s.focusMinutes ?: 25 else s.breakMinutes ?: 5
        val left = open.startedAt + length * MINUTE - System.currentTimeMillis()
        return if (left > 0) minOf(MINUTE, left + 100) else MINUTE
    }

    /** What the notification says now, so it is not put up again when nothing in it is different. */
    private var shown: String? = null

    /** Returns false when no session is running. */
    private suspend fun render(): Boolean {
        val dao = app.repo.dao
        val s = dao.runningSession() ?: return false
        val open = dao.openSegment(s.id)
        val task = dao.task(s.taskId)
        val habit = dao.habit(s.habitId)
        val now = System.currentTimeMillis()
        val onBreak = s.state == SessionState.BREAK

        val b = NotificationCompat.Builder(this, FocusApp.CH_TIMER)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp())
            .setContentTitle(if (onBreak) "On break" else "${habit?.name ?: ""} · ${task?.title ?: ""}")
            .setContentText(if (onBreak) "Tap to resume focus" else "Goal: ${s.goal}")
            .setUsesChronometer(true)
            .setShowWhen(true)

        if (open != null) {
            val pomodoroLimit = when {
                s.mode != SessionMode.POMODORO -> null
                open.type == SegmentType.FOCUS -> s.focusMinutes ?: 25
                else -> s.breakMinutes ?: 5
            }
            if (pomodoroLimit != null && now < open.startedAt + pomodoroLimit * 60_000L) {
                b.setWhen(open.startedAt + pomodoroLimit * 60_000L).setChronometerCountDown(true)
            } else if (open.type == SegmentType.FOCUS) {
                b.setWhen(now - (s.focusMs + (now - open.startedAt))).setChronometerCountDown(false)
            } else {
                b.setWhen(open.startedAt).setChronometerCountDown(false)
            }
        }

        if (onBreak) {
            b.addAction(0, "Resume", openApp(resume = true))
        } else {
            b.addAction(0, "Break", action(TimerActionReceiver.ACTION_BREAK))
        }
        b.addAction(0, "End", openApp(end = true))
        val says = "$onBreak|${habit?.name}|${task?.title}|${s.goal}|${open?.id}|${open?.startedAt}|${open != null && s.mode == SessionMode.POMODORO && now < open.startedAt + (if (onBreak) s.breakMinutes ?: 5 else s.focusMinutes ?: 25) * MINUTE}"
        if (says == shown) return true
        shown = says
        startInForeground(b.build())
        return true
    }

    private suspend fun checkForgotten() {
        if (forgottenWarned) return
        val s = app.repo.dao.runningSession() ?: return
        val limit = app.prefs.forgottenTimerHours * 3_600_000L
        if (System.currentTimeMillis() - s.startedAt > limit) {
            forgottenWarned = true
            app.timer.alert("Still working?", "This session has been running for over ${app.prefs.forgottenTimerHours} hours.")
        }
    }

    private fun placeholder(): Notification = NotificationCompat.Builder(this, FocusApp.CH_TIMER)
        .setSmallIcon(R.drawable.ic_stat_timer)
        .setContentTitle("Focus session")
        .setOngoing(true)
        .setSilent(true)
        .setContentIntent(openApp())
        .build()

    private fun openApp(resume: Boolean = false, end: Boolean = false): PendingIntent {
        val i = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_OPEN_TIMER, true)
            .putExtra(MainActivity.EXTRA_RESUME, resume)
            .putExtra(MainActivity.EXTRA_END, end)
        val code = 10 + (if (resume) 1 else 0) + (if (end) 2 else 0)
        return PendingIntent.getActivity(this, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun action(a: String): PendingIntent = PendingIntent.getBroadcast(
        this, a.hashCode(), Intent(this, TimerActionReceiver::class.java).setAction(a),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun stopSelfCleanly() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
        loop = null
    }

    companion object {
        const val NOTIF_ID = 1
        private const val MINUTE = 60_000L

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, TimerService::class.java))
        }

        fun refresh(context: Context) = start(context)

        fun stop(context: Context) {
            context.stopService(Intent(context, TimerService::class.java))
            context.getSystemService(NotificationManager::class.java).cancel(NOTIF_ID)
        }
    }
}
