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
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.focusproject.FocusApp
import app.focusproject.MainActivity
import app.focusproject.R
import app.focusproject.data.BreakReason
import app.focusproject.data.Note
import app.focusproject.data.SegmentType
import app.focusproject.data.SessionState
import app.focusproject.data.TaskItem
import app.focusproject.data.TaskStatus
import app.focusproject.ui.theme.FocusTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A small floating bubble over other apps: it shows the running timer, and a tap opens a panel to
 * take a break or resume, add a flashcard, or jot a note without leaving what you are reading.
 */
class BubbleService : LifecycleService(), SavedStateRegistryOwner {
    private val saved = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    private val app get() = application as FocusApp
    private lateinit var wm: WindowManager
    private var view: ComposeView? = null
    private lateinit var params: WindowManager.LayoutParams

    override fun onCreate() {
        saved.performAttach()
        saved.performRestore(null)
        super.onCreate()
        wm = getSystemService(WindowManager::class.java)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP || !Settings.canDrawOverlays(this)) { app.prefs.bubble = false; stopSelf(); return START_NOT_STICKY }
        val n = notification()
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(NOTE_ID, n)
        if (view == null) show()
        return START_STICKY
    }

    private fun show() {
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; x = app.prefs.bubbleX; y = app.prefs.bubbleY }
        val v = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@BubbleService)
            setViewTreeSavedStateRegistryOwner(this@BubbleService)
            setContent { FocusTheme { Bubble() } }
        }
        view = v
        wm.addView(v, params)
    }

    /** Collapsed: the window must not take the keyboard. Open: it must, so the fields can be typed in. */
    private fun setOpen(open: Boolean) {
        val v = view ?: return
        params.flags = if (open) WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        runCatching { wm.updateViewLayout(v, params) }
    }

    private fun moveBy(dx: Float, dy: Float) {
        val v = view ?: return
        params.x = (params.x + dx).toInt().coerceAtLeast(0)
        params.y = (params.y + dy).toInt().coerceAtLeast(0)
        runCatching { wm.updateViewLayout(v, params) }
    }

    private data class TimerLine(val title: String, val focusMs: Long, val onBreak: Boolean, val taskId: String)

    @Composable
    private fun Bubble() {
        var open by remember { mutableStateOf(false) }
        var timer by remember { mutableStateOf<TimerLine?>(null) }
        LaunchedEffect(Unit) {
            while (true) {
                val dao = app.repo.dao
                timer = dao.runningSession()?.let { s ->
                    val seg = dao.openSegment(s.id)
                    val now = System.currentTimeMillis()
                    val live = if (seg != null && seg.type == SegmentType.FOCUS) now - seg.startedAt else 0L
                    TimerLine(dao.task(s.taskId)?.title ?: "Focus", s.focusMs + live, s.state == SessionState.BREAK, s.taskId)
                }
                delay(1000)
            }
        }
        if (!open) {
            Surface(
                shape = CircleShape, color = MaterialTheme.colorScheme.primary, shadowElevation = 6.dp,
                modifier = Modifier.padding(4.dp).size(if (timer != null) 64.dp else 52.dp)
                    .pointerInput(Unit) {
                        detectDragGestures(onDragEnd = { app.prefs.bubbleX = params.x; app.prefs.bubbleY = params.y }) { change, d ->
                            change.consume(); moveBy(d.x, d.y)
                        }
                    },
                onClick = { open = true; setOpen(true) },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    val t = timer
                    if (t == null) Icon(Icons.Outlined.Style, "Open quick add", tint = MaterialTheme.colorScheme.onPrimary)
                    else Text(if (t.onBreak) "Break" else clock(t.focusMs), color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelLarge)
                }
            }
        } else {
            Panel(timer) { open = false; setOpen(false) }
        }
    }

    @Composable
    private fun Panel(timer: TimerLine?, onClose: () -> Unit) {
        val scope = rememberCoroutineScope()
        var front by remember { mutableStateOf("") }
        var back by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        var msg by remember { mutableStateOf<String?>(null) }
        var tasks by remember { mutableStateOf<List<TaskItem>>(emptyList()) }
        var target by remember { mutableStateOf(timer?.taskId ?: app.prefs.bubbleTaskId) }
        LaunchedEffect(Unit) {
            val p = app.repo.dao.activeProject()
            val locks = p?.let { app.repo.currentLocks(it.id).keys }.orEmpty()
            tasks = p?.let { app.repo.dao.allTasksOfProject(it.id) }.orEmpty()
                .filter { it.deletedAt == null && it.status != TaskStatus.DONE && it.id !in locks && it.phaseId == p?.selectedPhaseId }
            if (target == null || tasks.none { it.id == target }) target = timer?.taskId ?: tasks.firstOrNull()?.id
        }
        Card(Modifier.width(320.dp).padding(6.dp)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (timer == null) "Quick add" else timer.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "Close") }
                }
                if (timer != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (timer.onBreak) "On break" else clock(timer.focusMs) + " focused", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    if (timer.onBreak) TextButton(onClick = { scope.launch { runCatching { app.timer.resume(BreakReason.REST, "") } } }) {
                        Icon(Icons.Outlined.PlayArrow, null); Text(" Resume")
                    } else TextButton(onClick = { scope.launch { runCatching { app.timer.startBreak(BreakReason.REST) } } }) {
                        Icon(Icons.Outlined.Coffee, null); Text(" Break")
                    }
                }
                HorizontalDivider()
                Text("New flashcard", style = MaterialTheme.typography.labelLarge)
                if (tasks.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    tasks.forEach { t -> FilterChip(target == t.id, { target = t.id }, label = { Text(t.title, maxLines = 1) }) }
                }
                OutlinedTextField(front, { front = it }, Modifier.fillMaxWidth(), label = { Text("Question") }, maxLines = 3)
                OutlinedTextField(back, { back = it }, Modifier.fillMaxWidth(), label = { Text("Answer") }, maxLines = 4)
                Button(enabled = front.isNotBlank() && target != null, onClick = {
                    val t = target ?: return@Button
                    scope.launch {
                        msg = runCatching { app.repo.createCard(null, front, back, taskId = t) }
                            .fold({ app.prefs.bubbleTaskId = t; front = ""; back = ""; "Card saved" }, { it.message ?: "Not saved" })
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Save card") }
                HorizontalDivider()
                OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Quick note") }, maxLines = 4)
                TextButton(enabled = note.isNotBlank(), onClick = {
                    scope.launch {
                        msg = runCatching {
                            val p = app.repo.dao.activeProject() ?: error("No project")
                            val task = target?.let { app.repo.dao.task(it) }
                            app.repo.saveNote(Note(projectId = p.id, title = note.lineSequence().first().take(60), body = note,
                                taskId = task?.id, habitId = task?.habitId, phaseId = task?.phaseId))
                        }.fold({ note = ""; "Note saved" }, { it.message ?: "Not saved" })
                    }
                }) { Text("Save note") }
                msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                Row {
                    TextButton(onClick = { onClose(); startActivity(Intent(this@BubbleService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Text("Open Focus") }
                    TextButton(onClick = { app.prefs.bubble = false; stopSelf() }) { Text("Hide bubble") }
                }
            }
        }
    }

    private fun clock(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d".format(s / 3600, (s / 60) % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Floating bubble", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
        val stop = PendingIntent.getService(this, 1, Intent(this, BubbleService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle("Focus bubble is on")
            .setContentText("Drag it anywhere. Tap it to add a card or a note.")
            .setOngoing(true).setSilent(true)
            .addAction(0, "Hide bubble", stop)
            .build()
    }

    override fun onDestroy() {
        view?.let { runCatching { wm.removeView(it) } }
        view = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "bubble"
        private const val NOTE_ID = 4411
        private const val ACTION_STOP = "app.focusproject.BUBBLE_STOP"

        fun canShow(context: Context) = Settings.canDrawOverlays(context)

        /** The system screen where the user allows drawing over other apps. */
        fun permissionIntent(context: Context) =
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        fun start(context: Context) {
            if (!canShow(context)) return
            runCatching { context.startForegroundService(Intent(context, BubbleService::class.java)) }
        }

        fun stop(context: Context) { context.stopService(Intent(context, BubbleService::class.java)) }
    }
}
