package app.focusproject.power

import kotlin.coroutines.resume
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.delay
import android.os.Looper
import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.PowerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Whether anyone is looking: clocks, checks and pictures that only matter to someone looking stop without it. */
object Awake {
    private val screenOn = MutableStateFlow(true)
    private val appOpen = MutableStateFlow(false)
    /** The phone's screen is on. */
    val screen: StateFlow<Boolean> = screenOn
    /** A page of Focus is on screen. */
    val app: StateFlow<Boolean> = appOpen

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { screenOn.value = intent.action != Intent.ACTION_SCREEN_OFF }
    }

    /** Returns when the main thread has nothing left to do: the page that was opening is drawn. */
    private suspend fun idle() = suspendCancellableCoroutine { c -> Looper.getMainLooper().queue.addIdleHandler { if (c.isActive) c.resume(Unit); false } }

    /**
     * Returns once the first page is drawn, or after a few seconds whatever happens. What can wait waits for this: reading
     * a great deal at the same moment makes the page wait for the database, and for the memory it uses up.
     */
    suspend fun calm() { withTimeoutOrNull(15_000) { delay(1_500); idle(); delay(600); idle(); delay(300); idle() } }

    fun start(app: Application) {
        screenOn.value = runCatching { app.getSystemService(PowerManager::class.java).isInteractive }.getOrDefault(true)
        runCatching { app.registerReceiver(receiver, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF) }) }
        appOpen.value = false
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private var shown = 0
            override fun onActivityStarted(activity: Activity) { shown++; appOpen.value = true }
            override fun onActivityStopped(activity: Activity) { shown = (shown - 1).coerceAtLeast(0); if (shown == 0 && !activity.isChangingConfigurations) appOpen.value = false }
            override fun onActivityCreated(activity: Activity, state: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }
}
