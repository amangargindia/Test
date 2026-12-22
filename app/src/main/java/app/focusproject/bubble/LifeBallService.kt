package app.focusproject.bubble

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.focusproject.FocusApp
import app.focusproject.MainActivity
import app.focusproject.R
import app.focusproject.ui.life.LifeArea
import app.focusproject.ui.life.minis
import app.focusproject.ui.theme.FocusTheme

/**
 * The round ball: always on screen while it is turned on in Life settings, over any app. A tap opens the parts of Life
 * as balls, each with its pages as smaller balls beside it; one tap on any of them opens Focus right there.
 */
class LifeBallService : LifecycleService(), SavedStateRegistryOwner {
    private val saved = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    private val prefs get() = (application as FocusApp).prefs
    private lateinit var wm: WindowManager
    private var view: FrameLayout? = null
    private lateinit var params: WindowManager.LayoutParams
    private var open by mutableStateOf(false)

    override fun onCreate() {
        saved.performAttach(); saved.performRestore(null)
        super.onCreate()
        wm = getSystemService(WindowManager::class.java)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val n = notification()
        runCatching { if (Build.VERSION.SDK_INT >= 34) startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(NOTE_ID, n) }
        if (intent?.action == ACTION_STOP || !canShow(this)) { if (intent?.action == ACTION_STOP) prefs.lifeBall = false; stopSelf(); return START_NOT_STICKY }
        if (view == null) runCatching { show() }.onFailure { view = null; stopSelf() }
        return START_STICKY
    }

    private fun show() {
        params = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, CLOSED, PixelFormat.TRANSLUCENT)
            .apply { gravity = Gravity.TOP or Gravity.START }
        place()
        val v = object : FrameLayout(this) {
            // Back closes the open balls; the closed ball never takes keys.
            override fun dispatchKeyEvent(e: KeyEvent): Boolean = if (open && e.keyCode == KeyEvent.KEYCODE_BACK) { if (e.action == KeyEvent.ACTION_UP) toggle(false); true } else super.dispatchKeyEvent(e)
        }
        v.setViewTreeLifecycleOwner(this); v.setViewTreeSavedStateRegistryOwner(this)
        v.addView(ComposeView(this).apply { setContent { FocusTheme { if (open) Balls(::go) { toggle(false) } else Ball() } } })
        wm.addView(v, params); view = v
    }

    /** Puts the closed ball where it was left, or at the right edge the first time, and always inside the screen. */
    private fun place() {
        val m = resources.displayMetrics; val size = (BALL * m.density).toInt()
        params.x = (if (prefs.lifeBallX < 0) m.widthPixels - size else prefs.lifeBallX).coerceIn(0, (m.widthPixels - size).coerceAtLeast(0))
        params.y = prefs.lifeBallY.coerceIn((24 * m.density).toInt(), (m.heightPixels - size * 2).coerceAtLeast(1))
    }

    private fun toggle(value: Boolean) {
        open = value
        val v = view ?: return
        if (value) { params.width = WindowManager.LayoutParams.MATCH_PARENT; params.height = WindowManager.LayoutParams.MATCH_PARENT; params.x = 0; params.y = 0; params.flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN }
        else { params.width = WindowManager.LayoutParams.WRAP_CONTENT; params.height = WindowManager.LayoutParams.WRAP_CONTENT; params.flags = CLOSED; place() }
        runCatching { wm.updateViewLayout(v, params) }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) { super.onConfigurationChanged(newConfig); if (view != null && !open) toggle(false) }

    private fun go(route: String) {
        toggle(false)
        startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, route).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    @Composable
    private fun Ball() {
        Surface(onClick = { toggle(true) }, shape = CircleShape, color = LifeArea.JOURNAL.color, shadowElevation = 6.dp, modifier = Modifier.padding(4.dp).size((BALL - 8).dp).pointerInput(Unit) {
            detectDragGestures(onDragEnd = {
                // It rests at the nearer side, out of the way of what is on screen.
                val w = resources.displayMetrics.widthPixels; val size = (BALL * resources.displayMetrics.density).toInt()
                prefs.lifeBallX = if (params.x + size / 2 < w / 2) 0 else w - size; prefs.lifeBallY = params.y.coerceAtLeast(0)
                place(); view?.let { runCatching { wm.updateViewLayout(it, params) } }
            }) { change, d -> change.consume(); params.x += d.x.toInt(); params.y += d.y.toInt(); view?.let { runCatching { wm.updateViewLayout(it, params) } } }
        }) { Box(contentAlignment = Alignment.Center) { Icon(Icons.Outlined.AutoStories, "Open Life", tint = Color.White) } }
    }

    override fun onDestroy() { view?.let { runCatching { wm.removeView(it) } }; view = null; super.onDestroy() }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Life ball", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
        fun intent(i: Intent, code: Int) = PendingIntent.getService(this, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_w_note).setContentTitle("Life ball is on").setContentText("Tap the ball to open a part of Life").setOngoing(true).setSilent(true)
            .addAction(0, "Turn off", intent(Intent(this, LifeBallService::class.java).setAction(ACTION_STOP), 1)).build()
    }

    companion object {
        private const val CHANNEL = "lifeball"
        private const val NOTE_ID = 4412
        private const val ACTION_STOP = "app.focusproject.LIFE_BALL_STOP"
        private const val BALL = 58
        private const val CLOSED = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

        fun canShow(context: Context) = Settings.canDrawOverlays(context)
        fun permissionIntent(context: Context) = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        fun start(context: Context) { if (canShow(context)) runCatching { context.startForegroundService(Intent(context, LifeBallService::class.java)) } }
        fun stop(context: Context) { context.stopService(Intent(context, LifeBallService::class.java)) }
    }
}

/** The open balls: one row for each part of Life. */
@Composable
internal fun Balls(onGo: (String) -> Unit, onClose: () -> Unit) {
    val grow = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, tween(160)) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)).clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close", onClick = onClose), contentAlignment = Alignment.Center) {
        Column(Modifier.systemBarsPadding().verticalScroll(rememberScrollState()).padding(vertical = 16.dp).scale(grow.value), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            LifeArea.entries.forEach { a ->
                Row(verticalAlignment = Alignment.Top) {
                    BallItem(a.label, a.icon, a.color, 62, Modifier.padding(start = 12.dp)) { onGo(a.route) }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        a.minis.forEach { m -> BallItem(m.label, m.icon, a.color.copy(alpha = 0.85f), 48) { onGo(m.route) } }
                    }
                }
            }
            Surface(onClick = onClose, shape = CircleShape, color = Color.White, modifier = Modifier.align(Alignment.CenterHorizontally).size(48.dp)) { Box(contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Close, "Close", tint = Color.Black) } }
        }
    }
}

@Composable
private fun BallItem(label: String, icon: ImageVector, color: Color, size: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.width((size + 20).dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(onClick = onClick, shape = CircleShape, color = color, modifier = Modifier.size(size.dp)) { Box(contentAlignment = Alignment.Center) { Icon(icon, label, Modifier.size((size * 0.46f).dp), tint = Color.White) } }
        Text(label, Modifier.padding(top = 3.dp), color = Color.White, fontSize = if (size > 50) 12.sp else 11.sp, lineHeight = 13.sp, textAlign = TextAlign.Center, maxLines = 2, style = MaterialTheme.typography.labelMedium)
    }
}
