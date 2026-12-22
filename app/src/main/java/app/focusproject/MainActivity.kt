package app.focusproject

import app.focusproject.ui.SteadyActivity
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.focusproject.ui.AppRoot
import app.focusproject.ui.theme.FocusTheme

class MainActivity : SteadyActivity() {
    /** Request coming from the notification: open the timer, optionally with resume or end. */
    data class TimerRequest(val resume: Boolean, val end: Boolean, val nonce: Long = System.nanoTime())

    val timerRequest = mutableStateOf<TimerRequest?>(null)

    /** A screen to open, from a widget (for example the start screen of a task). */
    data class RouteRequest(val route: String, val nonce: Long = System.nanoTime())
    val routeRequest = mutableStateOf<RouteRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Built again by Android, or opened from the list of recent apps, it still carries what it was first opened for:
        // that was done then, and doing it again would jump to a widget's page out of nowhere.
        if (savedInstanceState == null && (intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) handle(intent)
        app.focusproject.addons.AddOns.pin(this)
        windowed.value = app.focusproject.strict.StrictLock.of(this).active && (isInMultiWindowMode || isInPictureInPictureMode)
        setContent {
            FocusTheme {
                // During a focus lock, Focus is used full screen, not in a pop-up or split view.
                if (windowed.value) Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Focus opens full screen only", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                        Text("Close the pop-up or split view and open Focus from the home screen.", textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                    }
                } else AppRoot(this)
            }
        }
    }

    /**
     * Turning the phone, dark mode in the evening or a larger font do not build the window again (see the manifest):
     * everything on it follows by itself, and nothing half written is lost. Only the icons of the status bar are asked for here.
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        enableEdgeToEdge()
    }

    /** True while a focus lock runs and Focus is in a pop-up, split screen or picture in picture. */
    private val windowed = mutableStateOf(false)

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        windowed.value = app.focusproject.strict.StrictLock.of(this).active && (isInMultiWindowMode || isInPictureInPictureMode)
    }

    override fun onResume() {
        super.onResume()
        windowed.value = app.focusproject.strict.StrictLock.of(this).active && (isInMultiWindowMode || isInPictureInPictureMode)
        runCatching { app.focusproject.strict.LockControl.sync(this) }
        // Coming back from the "draw over other apps" screen starts the bubble if it was asked for.
        if ((application as FocusApp).prefs.bubble) app.focusproject.bubble.BubbleService.start(this)
        if ((application as FocusApp).prefs.lifeBall) app.focusproject.bubble.LifeBallService.start(this)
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
