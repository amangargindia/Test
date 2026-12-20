package app.focusproject.timer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.focusproject.ai.AiScheduler
import app.focusproject.FocusApp
import kotlinx.coroutines.launch

private fun BroadcastReceiver.async(context: Context, block: suspend (FocusApp) -> Unit) {
    val pending = goAsync()
    val app = context.applicationContext as FocusApp
    app.appScope.launch {
        try { block(app) } finally { pending.finish() }
    }
}

/** Fires at the end of a Pomodoro focus block or break, even in Doze. */
class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = async(context) { app ->
        if (app.repo.dao.runningSession() != null) {
            runCatching { TimerService.start(app) }
            app.timer.checkPomodoro()
        }
    }
}

/** Notification button actions that need no screen. */
class TimerActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = async(context) { app ->
        when (intent.action) {
            ACTION_BREAK -> app.timer.startBreak()
        }
    }

    companion object { const val ACTION_BREAK = "app.focusproject.BREAK" }
}

/** After a reboot or app update, bring back a session that was running. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = async(context) { app ->
        app.timer.restoreAfterProcessStart()
        runCatching { AiScheduler.sync(app) }
    }
}
