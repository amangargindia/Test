package app.focusproject.bubble

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import android.window.OnBackInvokedDispatcher
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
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
import app.focusproject.data.LifeKind
import app.focusproject.life.LifeLogic
import app.focusproject.life.Mentions
import app.focusproject.life.World
import app.focusproject.ui.theme.FocusTheme
import kotlinx.coroutines.delay

/**
 * A round button that stays on the screen over every app. A tap opens the ball: every part of Focus in a ring, and
 * the tabs inside each. A long press goes straight to "say anything". It can be dragged and rests at the nearer side.
 */
class BallService : LifecycleService(), SavedStateRegistryOwner {
    private val saved = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    private val app get() = application as FocusApp
    private lateinit var wm: WindowManager
    private var ball: FrameLayout? = null
    private var menu: FrameLayout? = null
    private lateinit var params: WindowManager.LayoutParams
    private var touched by mutableIntStateOf(0)

    override fun onCreate() { saved.performAttach(); saved.performRestore(null); super.onCreate(); wm = getSystemService(WindowManager::class.java) }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val ok = runCatching { if (Build.VERSION.SDK_INT >= 34) startForeground(NOTE_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(NOTE_ID, notification()) }.isSuccess
        if (intent?.action == ACTION_OFF) app.prefs.ball = false
        if (!ok || !app.prefs.ball || !Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        if (ball == null) show()
        return START_STICKY
    }

    private fun window(content: @Composable () -> Unit) = object : FrameLayout(this) {
        override fun dispatchKeyEvent(e: KeyEvent): Boolean { if (e.keyCode == KeyEvent.KEYCODE_BACK && menu != null) { if (e.action == KeyEvent.ACTION_UP) close(); return true }; return super.dispatchKeyEvent(e) }
    }.apply {
        setViewTreeLifecycleOwner(this@BallService); setViewTreeSavedStateRegistryOwner(this@BallService)
        addView(ComposeView(this@BallService).apply { setContent { FocusTheme { content() } } })
    }

    private fun px(dp: Int) = (dp * resources.displayMetrics.density).toInt()
    private fun screen(): Pair<Int, Int> = if (Build.VERSION.SDK_INT >= 30) wm.currentWindowMetrics.bounds.let { it.width() to it.height() } else resources.displayMetrics.let { it.widthPixels to it.heightPixels }

    private fun place() { val (w, h) = screen(); params.x = if (app.prefs.ballRight) w - px(SIZE) else 0; params.y = ((h - px(SIZE)) * app.prefs.ballDown).toInt().coerceIn(0, (h - px(SIZE)).coerceAtLeast(0)) }

    private fun show() {
        params = WindowManager.LayoutParams(px(SIZE), px(SIZE), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START }
        place()
        val v = window { Ball() }
        if (runCatching { wm.addView(v, params) }.isSuccess) ball = v else stopSelf()
    }

    private fun move(dx: Float, dy: Float) { val v = ball ?: return; val (w, h) = screen(); params.x = (params.x + dx).toInt().coerceIn(0, w - px(SIZE)); params.y = (params.y + dy).toInt().coerceIn(0, h - px(SIZE)); runCatching { wm.updateViewLayout(v, params) } }

    /** Let go: it slides to the nearer side and stays there. */
    private fun rest() {
        val (w, h) = screen(); val right = params.x + px(SIZE) / 2 > w / 2; app.prefs.ballRight = right; app.prefs.ballDown = params.y / (h - px(SIZE)).coerceAtLeast(1).toFloat()
        ValueAnimator.ofInt(params.x, if (right) w - px(SIZE) else 0).apply { duration = 180; addUpdateListener { a -> params.x = a.animatedValue as Int; ball?.let { runCatching { wm.updateViewLayout(it, params) } } }; start() }
    }

    override fun onConfigurationChanged(newConfig: Configuration) { super.onConfigurationChanged(newConfig); ball?.let { place(); runCatching { wm.updateViewLayout(it, params) } } }

    @Composable
    private fun Ball() {
        val haptic = LocalHapticFeedback.current; var idle by remember { mutableStateOf(false) }
        // It fades when left alone, so it does not cover what is being read.
        LaunchedEffect(touched) { idle = false; delay(2500); idle = true }
        val a by animateFloatAsState(if (idle) 0.55f else 1f, label = "idle")
        Box(Modifier.size(SIZE.dp).padding(5.dp).alpha(a).shadow(6.dp, CircleShape).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF6A4CE2), Color(0xFF257DE0), Color(0xFF00917A))))
            .semantics { role = Role.Button; contentDescription = "Focus ball. Opens every part of Focus."; onClick { openMenu(); true } }
            .pointerInput(Unit) { detectTapGestures(onPress = { touched++ }, onLongPress = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); go("life/capture") }) { openMenu() } }
            .pointerInput(Unit) { detectDragGestures(onDragEnd = { rest(); touched++ }, onDragCancel = { rest() }) { c, d -> c.consume(); move(d.x, d.y) } }, Alignment.Center) {
            Icon(Icons.Outlined.BlurOn, null, Modifier.size(26.dp), tint = Color.White)
        }
    }

    private fun openMenu() {
        if (menu != null) return
        val p = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT)
        val v = window {
            val w by app.life.world.collectAsState()
            val items = remember(w) { ballItems(LifeLogic.today(), recentPeople(w)) }
            BallMenu(items, onClose = ::close, onGo = ::go)
        }
        if (runCatching { wm.addView(v, p) }.isFailure) return
        menu = v; ball?.visibility = android.view.View.GONE
        if (Build.VERSION.SDK_INT >= 33) v.post { v.findOnBackInvokedDispatcher()?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { close() } }
    }

    /** The people met last come first. */
    private fun recentPeople(w: World) = (w.items.asSequence().filter { it.kind == LifeKind.JOURNAL || it.kind == LifeKind.EVENT }.take(60).flatMap { Mentions.find(it.title + " " + it.body, w.people).mapNotNull { m -> m.person } }.toList() + w.people).distinctBy { it.id }

    private fun close() { menu?.let { runCatching { wm.removeView(it) } }; menu = null; ball?.visibility = android.view.View.VISIBLE; touched++ }

    private fun go(route: String) {
        close()
        runCatching { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_ROUTE, route)) }
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Focus ball", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_timer).setContentTitle("Focus ball").setContentText("Tap the ball to open any part of Focus. Hold it to say something.")
            .setContentIntent(PendingIntent.getActivity(this, 31, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, "Turn off", PendingIntent.getService(this, 32, Intent(this, BallService::class.java).setAction(ACTION_OFF), PendingIntent.FLAG_IMMUTABLE)).setOngoing(true).setSilent(true).build()
    }

    override fun onDestroy() { menu?.let { runCatching { wm.removeView(it) } }; ball?.let { runCatching { wm.removeView(it) } }; menu = null; ball = null; super.onDestroy() }

    companion object {
        private const val SIZE = 62
        private const val CHANNEL = "ball"
        private const val NOTE_ID = 4412
        private const val ACTION_OFF = "app.focusproject.BALL_OFF"

        fun canShow(c: Context) = Settings.canDrawOverlays(c)
        fun start(c: Context) { if (canShow(c)) runCatching { c.startForegroundService(Intent(c, BallService::class.java)) } }

        /** Turns it on or off; when Android has not allowed it yet, its permission screen opens and the ball appears on coming back. */
        fun set(c: Context, on: Boolean) {
            (c.applicationContext as FocusApp).prefs.ball = on
            if (!on) c.stopService(Intent(c, BallService::class.java)) else if (canShow(c)) start(c) else runCatching { c.startActivity(BubbleService.permissionIntent(c)) }
        }
    }
}
