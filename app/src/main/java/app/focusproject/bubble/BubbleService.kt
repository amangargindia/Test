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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material3.Button
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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

    /**
     * Collapsed: a small bubble where the user left it, which must not take the keyboard.
     * Open: a full-width panel near the top of the screen (so it is never cut off at an edge and the
     * keyboard does not cover it), which takes the keyboard so the fields can be typed in.
     */
    private fun setOpen(open: Boolean) {
        val v = view ?: return
        if (open) {
            params.flags = WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            params.width = WindowManager.LayoutParams.MATCH_PARENT
            params.x = 0
            params.y = (resources.displayMetrics.density * 40).toInt()
            params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        } else {
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            params.gravity = Gravity.TOP or Gravity.START
            params.width = WindowManager.LayoutParams.WRAP_CONTENT
            params.x = app.prefs.bubbleX
            params.y = app.prefs.bubbleY
        }
        runCatching { wm.updateViewLayout(v, params) }
    }

    private fun moveBy(dx: Float, dy: Float) {
        val v = view ?: return
        val m = resources.displayMetrics
        val size = (72 * m.density).toInt()
        params.x = (params.x + dx).toInt().coerceIn(0, (m.widthPixels - size).coerceAtLeast(0))
        params.y = (params.y + dy).toInt().coerceIn(0, (m.heightPixels - size).coerceAtLeast(0))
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
        var tab by remember { mutableStateOf(if (app.prefs.bubbleTab == "note") 1 else 0) }
        var front by remember { mutableStateOf("") }
        var back by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        var msg by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
        var saved by remember { mutableStateOf(0) }
        var tasks by remember { mutableStateOf<List<TaskItem>>(emptyList()) }
        var habits by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
        // Cards and notes go to the running task unless another is chosen.
        var target by remember { mutableStateOf(timer?.taskId ?: app.prefs.bubbleTaskId) }
        var choosing by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            val p = app.repo.dao.activeProject()
            val locks = p?.let { app.repo.currentLocks(it.id).keys }.orEmpty()
            val all = p?.let { app.repo.dao.allTasksOfProject(it.id) }.orEmpty().filter { it.deletedAt == null }
            habits = p?.let { pr -> app.repo.dao.allHabits().filter { it.projectId == pr.id }.associate { it.id to it.name } }.orEmpty()
            // The running task always counts, even if it is in another phase or locked.
            tasks = all.filter { it.id == timer?.taskId || (it.status != TaskStatus.DONE && it.id !in locks && it.phaseId == p?.selectedPhaseId) }
                .sortedBy { it.id != timer?.taskId }
            if (target == null || tasks.none { it.id == target }) target = timer?.taskId ?: tasks.firstOrNull()?.id
        }
        LaunchedEffect(msg) { if (msg != null) { delay(2500); msg = null } }
        val maxH = (resources.displayMetrics.heightPixels / resources.displayMetrics.density * 0.5f).dp
        val focus = remember { androidx.compose.ui.focus.FocusRequester() }
        LaunchedEffect(tab) { runCatching { delay(150); focus.requestFocus() } }
        Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp), elevation = androidx.compose.material3.CardDefaults.cardElevation(8.dp)) {
            Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 10.dp)) {
                // Header: the timer and break / resume.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        if (timer != null) {
                            Text(if (timer.onBreak) "On break" else clock(timer.focusMs), style = MaterialTheme.typography.titleLarge)
                            Text(timer.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else Text("Quick add", style = MaterialTheme.typography.titleLarge)
                    }
                    if (timer != null) {
                        if (timer.onBreak) IconButton(onClick = { scope.launch { runCatching { app.timer.resume(BreakReason.REST, "") } } }) {
                            Icon(Icons.Outlined.PlayArrow, "Resume")
                        } else IconButton(onClick = { scope.launch { runCatching { app.timer.startBreak(BreakReason.REST) } } }) {
                            Icon(Icons.Outlined.Coffee, "Take a break")
                        }
                    }
                    IconButton(onClick = { onClose(); startActivity(Intent(this@BubbleService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) {
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Open Focus")
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "Close") }
                }
                Column(Modifier.padding(end = 8.dp).heightIn(max = maxH).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf("Flashcard" to Icons.Outlined.Style, "Note" to Icons.Outlined.EditNote).forEachIndexed { i, (label, icon) ->
                            SegmentedButton(tab == i, { tab = i; app.prefs.bubbleTab = if (i == 1) "note" else "card" },
                                SegmentedButtonDefaults.itemShape(i, 2), icon = { Icon(icon, null, Modifier.size(18.dp)) }) { Text(label) }
                        }
                    }
                    // Where it goes: the running task by default.
                    val t = tasks.firstOrNull { it.id == target }
                    Row(Modifier.fillMaxWidth().clickable { choosing = !choosing }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.TaskAlt, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(start = 8.dp)) {
                            Text(t?.title ?: "No task", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(when {
                                t == null -> "Open a phase with tasks in Focus"
                                t.id == timer?.taskId -> "Running now" + (habits[t.habitId]?.let { "  ·  $it" } ?: "")
                                else -> habits[t.habitId] ?: ""
                            }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(if (choosing) "Done" else "Change", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    if (choosing) Column {
                        tasks.forEach { x ->
                            Row(Modifier.fillMaxWidth().clickable { target = x.id; choosing = false }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                androidx.compose.material3.RadioButton(target == x.id, { target = x.id; choosing = false })
                                Column {
                                    Text(x.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text((if (x.id == timer?.taskId) "Running now  ·  " else "") + (habits[x.habitId] ?: ""),
                                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    if (tab == 0) {
                        OutlinedTextField(front, { front = it }, Modifier.fillMaxWidth().focusRequester(focus), label = { Text("Question") }, maxLines = 4)
                        OutlinedTextField(back, { back = it }, Modifier.fillMaxWidth(), label = { Text("Answer") }, maxLines = 6)
                        Button(enabled = front.isNotBlank() && target != null, onClick = {
                            val id = target ?: return@Button
                            scope.launch {
                                msg = runCatching { app.repo.createCard(null, front.trim(), back.trim(), taskId = id) }
                                    .fold({ app.prefs.bubbleTaskId = id; front = ""; back = ""; saved++; focus.requestFocus(); true to "Card saved. Write the next one." },
                                        { false to (it.message ?: "Not saved") })
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Save card") }
                    } else {
                        OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth().focusRequester(focus), label = { Text("Note") },
                            placeholder = { Text("The first line becomes the title") }, minLines = 4, maxLines = 10)
                        Button(enabled = note.isNotBlank(), onClick = {
                            scope.launch {
                                msg = runCatching {
                                    val p = app.repo.dao.activeProject() ?: error("No project")
                                    val task = target?.let { app.repo.dao.task(it) }
                                    val first = note.lineSequence().first().trim().removePrefix("#").trim()
                                    app.repo.saveNote(Note(projectId = p.id, title = first.take(60), body = note.trim(),
                                        taskId = task?.id, habitId = task?.habitId, phaseId = task?.phaseId ?: p.selectedPhaseId))
                                    task?.id?.let { app.prefs.bubbleTaskId = it }
                                }.fold({ note = ""; true to "Note saved" + (target?.let { id -> tasks.firstOrNull { it.id == id }?.let { " to ${it.title}" } } ?: "") },
                                    { false to (it.message ?: "Not saved") })
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Save note") }
                    }
                    msg?.let { (ok, text) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (ok) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline, null, Modifier.size(18.dp),
                                tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                            Text("  $text", style = MaterialTheme.typography.bodySmall, color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                        }
                    }
                    TextButton(onClick = { app.prefs.bubble = false; stopSelf() }) { Text("Hide the bubble") }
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
