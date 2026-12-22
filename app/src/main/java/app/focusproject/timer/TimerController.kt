package app.focusproject.timer

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import app.focusproject.FocusApp
import app.focusproject.MainActivity
import app.focusproject.R
import app.focusproject.data.BreakReason
import app.focusproject.data.SegmentType
import app.focusproject.data.SessionMode
import app.focusproject.data.SessionState

/**
 * Single entry point for everything the timer does. The truth lives in the database;
 * this class keeps the foreground service, alarms and voice in step with it.
 */
class TimerController(private val app: FocusApp) {
    private val repo get() = app.repo
    private val dao get() = app.repo.dao

    suspend fun start(taskId: String, mode: String, goal: String, focusMinutes: Int?, breakMinutes: Int?, source: String = "user",
                      subtaskId: String? = null) {
        val s = repo.startSession(taskId, mode, goal, focusMinutes, breakMinutes, source, subtaskId)
        TimerService.start(app)
        scheduleNextAlarm()
        if (app.prefs.speakStart) {
            val task = dao.task(taskId)
            val lead = if (mode == SessionMode.POMODORO) "Starting a ${focusMinutes} minute focus block" else "Stopwatch started"
            val sub = subtaskId?.let { dao.subtask(it)?.title }
            app.speaker.say("$lead on ${sub ?: task?.title ?: "your task"}. Your goal: ${s.goal}")
        }
    }

    suspend fun startBreak(reason: BreakReason?, auto: Boolean = false, source: String = "user") = startBreak(reason?.name, auto, source)

    suspend fun startBreak(reason: String? = null, auto: Boolean = false, source: String = "user") {
        repo.startBreak(reason = reason, source = if (auto) "system" else source)
        TimerService.refresh(app)
        scheduleNextAlarm()
        if (app.prefs.speakTransitions) {
            val s = dao.runningSession()
            val txt = if (s?.mode == SessionMode.POMODORO && auto) "Focus block complete. Take a ${s.breakMinutes} minute break." else "Break started."
            app.speaker.say(txt)
        }
    }

    suspend fun resume(reason: BreakReason, text: String, source: String = "user") = resume(reason.name, text, source)

    /** [reason] is a break reason key (see [app.focusproject.data.BreakReasons]). */
    suspend fun resume(reason: String, text: String, source: String = "user") {
        repo.resumeFocus(reason, text, source)
        TimerService.refresh(app)
        scheduleNextAlarm()
        if (app.prefs.speakTransitions) app.speaker.say("Back to focus.")
    }

    suspend fun end(breakReason: BreakReason?, breakText: String = "", source: String = "user"): app.focusproject.data.Session? = end(breakReason?.name, breakText, source)

    suspend fun end(breakReason: String? = null, breakText: String = "", source: String = "user"): app.focusproject.data.Session? {
        val ended = repo.endSession(breakReason = breakReason, breakText = breakText, source = source)
        cancelAlarm()
        TimerService.stop(app)
        if (ended != null && app.prefs.speakEnd) {
            val mins = ended.focusMs / 60_000
            app.speaker.say("Session ended. $mins minutes of focus. How did it go?")
        }
        return ended
    }

    /** Abandons the running session: no review, nothing counted. It sits in the recycle bin. */
    suspend fun abandon(source: String = "user") {
        repo.abandonSession(source)
        cancelAlarm()
        TimerService.stop(app)
    }

    /** Called by the alarm and by the service tick: performs any due Pomodoro transition. */
    suspend fun checkPomodoro() {
        val s = dao.runningSession() ?: return
        if (s.mode != SessionMode.POMODORO) return
        val open = dao.openSegment(s.id) ?: return
        val now = System.currentTimeMillis()
        when {
            s.state == SessionState.FOCUS && open.type == SegmentType.FOCUS -> {
                val due = open.startedAt + (s.focusMinutes ?: 25) * 60_000L
                if (now >= due) {
                    repo.startBreak(at = due, reason = BreakReason.POMODORO, source = "system")
                    TimerService.refresh(app)
                    alert("Focus block complete", "Take a ${s.breakMinutes ?: 5} minute break.")
                    if (app.prefs.speakTransitions) app.speaker.say("Focus block complete. Take a ${s.breakMinutes ?: 5} minute break.")
                    scheduleNextAlarm()
                }
            }
            s.state == SessionState.BREAK && open.type == SegmentType.BREAK -> {
                val due = open.startedAt + (s.breakMinutes ?: 5) * 60_000L
                if (now >= due && !app.breakOverAnnounced.contains(open.id)) {
                    app.breakOverAnnounced.add(open.id)
                    alert("Break is over", "Tap to get back to focus.")
                    if (app.prefs.speakTransitions) app.speaker.say("Break is over. Time to get back to focus.")
                }
            }
        }
    }

    suspend fun scheduleNextAlarm() {
        val s = dao.runningSession() ?: return cancelAlarm()
        if (s.mode != SessionMode.POMODORO) return cancelAlarm()
        val open = dao.openSegment(s.id) ?: return cancelAlarm()
        val minutes = if (open.type == SegmentType.FOCUS) s.focusMinutes ?: 25 else s.breakMinutes ?: 5
        val at = open.startedAt + minutes * 60_000L
        val am = app.getSystemService(AlarmManager::class.java)
        val pi = alarmIntent()
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun cancelAlarm() {
        app.getSystemService(AlarmManager::class.java).cancel(alarmIntent())
    }

    private fun alarmIntent(): PendingIntent = PendingIntent.getBroadcast(
        app, 1, Intent(app, TimerAlarmReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun alert(title: String, text: String) {
        val open = PendingIntent.getActivity(
            app, 2, Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(app, FocusApp.CH_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .build()
        runCatching { app.getSystemService(NotificationManager::class.java).notify(ALERT_ID, n) }
    }

    private fun boot() = runCatching { android.provider.Settings.Global.getInt(app.contentResolver, android.provider.Settings.Global.BOOT_COUNT) }.getOrDefault(-1)

    /** Called every minute while a session runs, so that after a restart of the phone it is known until when it was on. */
    suspend fun alive() { repo.heartbeat(); boot().let { if (app.prefs.timerBoot != it) app.prefs.timerBoot = it } }

    /** After the process starts (app opened, reboot, crash): resume service and alarms for a running session. */
    suspend fun restoreAfterProcessStart() {
        // Not restarted since the session was last seen: the phone only slept, or Android closed Focus to make room. It went on.
        if (boot().let { it < 0 || it != app.prefs.timerBoot }) repo.recoverAfterGap()
        if (dao.runningSession() != null) {
            runCatching { TimerService.start(app) }
            checkPomodoro()
            scheduleNextAlarm()
        }
    }

    companion object { const val ALERT_ID = 2 }
}
