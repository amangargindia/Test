package app.focusproject

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import app.focusproject.ui.AppRoot
import app.focusproject.ui.theme.FocusTheme

class MainActivity : ComponentActivity() {
    /** Request coming from the notification: open the timer, optionally with resume or end. */
    data class TimerRequest(val resume: Boolean, val end: Boolean, val nonce: Long = System.nanoTime())

    val timerRequest = mutableStateOf<TimerRequest?>(null)

    /** A screen to open, from a widget (for example the start screen of a task). */
    data class RouteRequest(val route: String, val nonce: Long = System.nanoTime())
    val routeRequest = mutableStateOf<RouteRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        setContent { FocusTheme { AppRoot(this) } }
    }

    override fun onResume() {
        super.onResume()
        // Coming back from the "draw over other apps" screen starts the bubble if it was asked for.
        if ((application as FocusApp).prefs.bubble) app.focusproject.bubble.BubbleService.start(this)
        runCatching { (application as FocusApp).cloud.onAppOpened() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        intent?.getStringExtra(EXTRA_ROUTE)?.let { routeRequest.value = RouteRequest(it) }
        if (intent?.getBooleanExtra(EXTRA_OPEN_TIMER, false) == true) {
            timerRequest.value = TimerRequest(intent.getBooleanExtra(EXTRA_RESUME, false), intent.getBooleanExtra(EXTRA_END, false))
        }
    }

    companion object {
        const val EXTRA_OPEN_TIMER = "openTimer"
        const val EXTRA_RESUME = "resume"
        const val EXTRA_END = "end"
        const val EXTRA_ROUTE = "route"
    }
}
