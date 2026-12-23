package app.focusproject.bubble

import app.focusproject.ui.rememberNow
import app.focusproject.data.Repository

import app.focusproject.data.Habit

import androidx.compose.material.icons.outlined.AddTask
import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.outlined.AutoAwesome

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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import app.focusproject.ai.Assistant
import app.focusproject.data.Note
import app.focusproject.data.SegmentType
import app.focusproject.data.SessionState
import app.focusproject.data.TaskItem
import app.focusproject.data.TaskStatus
import app.focusproject.ui.theme.FocusTheme
import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.focus.onFocusChanged
import androidx.core.content.ContextCompat
import app.focusproject.data.SessionMode
import app.focusproject.data.newId
import app.focusproject.notes.PendingTranscripts
import app.focusproject.notes.Recordings
import app.focusproject.notes.insertPhrase
import app.focusproject.voice.PhraseInfo
import app.focusproject.voice.SpeechListener
import app.focusproject.voice.WhisperInput
import app.focusproject.voice.VoiceConfig
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A floating bubble over other apps that stays on while it is turned on in Settings. It shows the
 * running timer; a tap opens a panel to start or pause the timer and to add a flashcard or a note,
 * typed or spoken. Dictation lives in the service, not the panel, so it keeps recording when the
 * panel is minimised. A spoken note is also saved as a recording in the note, and written out later
 * if Whisper could not do it at the time.
 */
class BubbleService : LifecycleService(), SavedStateRegistryOwner {
    private val saved = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    private val app get() = application as FocusApp
    private lateinit var wm: WindowManager
    private var view: BackFrame? = null
    private lateinit var params: WindowManager.LayoutParams

    // The panel's contents live here so they survive minimising.
    private var open by mutableStateOf(false)
    private var tab by mutableStateOf(0)
    private var front by mutableStateOf("")
    private var back by mutableStateOf("")
    private var note by mutableStateOf("")
    private var taskTitle by mutableStateOf("")
    private var taskNotes by mutableStateOf("")
    private var taskHabit by mutableStateOf<String?>(null)
    private var target by mutableStateOf<String?>(null)
    private var msg by mutableStateOf<Pair<Boolean, String>?>(null)

    // Dictation.
    private var input: WhisperInput? = null
    private var listening by mutableStateOf(false)
    private var writing by mutableStateOf(false)
    private var level by mutableFloatStateOf(0f)
    private var recordStart by mutableStateOf(0L)
    /** Field the words go into: 0 question, 1 answer, 2 note, 3 new task, 4 its description. */
    private var field by mutableStateOf(0)
    private var lastCardField = 0
    /** The note being drafted: its id is fixed so recordings made for it are kept with it. */
    private var draftNoteId = newId()
    /** Recordings made for the draft note, and whether their words are all in the draft. */
    private val draftRecordings = LinkedHashMap<File, Boolean>()
    private var recordingNow: File? = null
    private var draftRecordingCount by mutableStateOf(0)

    override fun onCreate() {
        saved.performAttach()
        saved.performRestore(null)
        super.onCreate()
        wm = getSystemService(WindowManager::class.java)
        tab = when (app.prefs.bubbleTab) { "note" -> 1; "task" -> 2; "ai" -> 3; else -> 0 }
        target = app.prefs.bubbleTaskId
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP || !Settings.canDrawOverlays(this)) { stopRecording(); app.prefs.bubble = false; stopSelf(); return START_NOT_STICKY }
        when (intent?.action) {
            ACTION_MIC -> { foreground(mic = true); if (view == null) show(); beginRecording() }
            ACTION_MIC_DENIED -> { foreground(mic = false); msg = false to "Allow the microphone for Focus to dictate" }
            else -> { foreground(mic = listening); if (view == null) show() }
        }
        return START_STICKY
    }

    /** Runs in the foreground; with [mic] also as a microphone service so recording goes on in the background. */
    private fun foreground(mic: Boolean) {
        val n = notification(mic)
        val micType = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        val ok = runCatching {
            when {
                Build.VERSION.SDK_INT >= 34 -> startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or (if (mic) micType else 0))
                Build.VERSION.SDK_INT >= 30 && mic -> startForeground(NOTE_ID, n, micType)
                else -> startForeground(NOTE_ID, n)
            }
        }.isSuccess
        if (!ok) runCatching {
            if (Build.VERSION.SDK_INT >= 34) startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(NOTE_ID, n)
        }
    }

    private fun show() {
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; x = app.prefs.bubbleX; y = app.prefs.bubbleY }
        // Back closes the open panel; what was typed in it is kept.
        val v = BackFrame(this, { open }) { showPanel(false) }.apply {
            setViewTreeLifecycleOwner(this@BubbleService)
            setViewTreeSavedStateRegistryOwner(this@BubbleService)
            addView(ComposeView(this@BubbleService).apply { setContent { FocusTheme { Bubble() } } })
        }
        view = v
        wm.addView(v, params)
        if (open) showPanel(true)
    }

    /**
     * Collapsed: a small bubble where the user left it, which must not take the keyboard.
     * Open: a full-width panel near the top of the screen (so it is never cut off at an edge and the
     * keyboard does not cover it), which takes the keyboard so the fields can be typed in.
     */
    private fun showPanel(value: Boolean) {
        open = value
        val v = view ?: return
        if (value) {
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
        runCatching { wm.updateViewLayout(v, params) }; v.listen()
    }

    private fun moveBy(dx: Float, dy: Float) {
        val v = view ?: return
        val m = resources.displayMetrics
        val size = (72 * m.density).toInt()
        params.x = (params.x + dx).toInt().coerceIn(0, (m.widthPixels - size).coerceAtLeast(0))
        params.y = (params.y + dy).toInt().coerceIn(0, (m.heightPixels - size).coerceAtLeast(0))
        runCatching { wm.updateViewLayout(v, params) }
    }

    // =================== Dictation ===================

    /** The mic was tapped: stop, or ask the invisible screen to get the permission and start recording. */
    private fun toggleMic() {
        if (listening) { stopRecording(); return }
        // Words go only where the tapped mic is (set by the button), never where the keyboard happens to be.
        if (tab == 1) field = 2
        if (tab != 1 && PendingTranscripts.whisperConfig(app) == null) {
            msg = false to (app.whisper.unsupportedReason ?: "Download a Whisper model first: Focus, Settings, Voice typing")
            return
        }
        // The permission question would appear under the open panel, so make room for it.
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) showPanel(false)
        runCatching { startActivity(Intent(this, BubbleMicActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)) }
            .onFailure { msg = false to "The microphone could not be started" }
    }

    /** Starts recording. Called once the invisible screen has made sure the microphone is allowed. */
    private fun beginRecording() {
        if (listening) return
        val cfg = PendingTranscripts.whisperConfig(app)
        val forNote = field == 2
        if (!forNote && cfg == null) { msg = false to "Download a Whisper model first: Focus, Settings, Voice typing"; foreground(mic = false); return }
        val noteId = draftNoteId
        lifecycleScope.launch {
            // Where a spoken note goes, kept with the recording in case the words have to be written out later.
            val file = if (forNote) runCatching {
                val p = app.repo.dao.activeProject() ?: error("No project")
                val task = target?.let { app.repo.dao.task(it) }
                Recordings.newFile(app, noteId).also { f ->
                    PendingTranscripts.mark(f, PendingTranscripts.Target(noteId, task?.projectId ?: p.id, task?.id, task?.habitId, task?.phaseId ?: p.selectedPhaseId))
                    PendingTranscripts.hold(f)
                    draftRecordings[f] = false
                    draftRecordingCount = draftRecordings.size
                }
            }.getOrNull() else null
            if (forNote && file == null) { msg = false to "Open a project in Focus first"; foreground(mic = false); return@launch }
            recordingNow = file
            val live = cfg != null
            recordingLive = live
            val w = WhisperInput(this@BubbleService, app.whisper, { cfg ?: VoiceConfig.load(app.prefs) }, object : SpeechListener {
                override fun onStatus(status: String) {
                    writing = status == "writing"
                    if (status.isEmpty()) finished()
                }
                override fun onLevel(level: Float) { this@BubbleService.level = level }
                override fun onPhrase(info: PhraseInfo) {}
                override fun onFinal(text: String) { addWords(text) }
                override fun onError(message: String) { msg = false to message }
            }, recordTo = if (file != null) ({ file }) else null, liveText = live)
            input = w
            listening = true
            recordStart = System.currentTimeMillis()
            if (!live) msg = true to "Recording. No Whisper model yet, so it will be written out into the note once one is downloaded."
            w.start()
        }
    }

    private fun addWords(text: String) {
        when (field) {
            0 -> front = insertPhrase(front, front.length, text).first
            1 -> back = insertPhrase(back, back.length, text).first
            3 -> taskTitle = insertPhrase(taskTitle, taskTitle.length, text).first
            4 -> taskNotes = insertPhrase(taskNotes, taskNotes.length, text).first
            else -> note = insertPhrase(note, note.length, text).first
        }
    }

    private fun stopRecording() {
        if (!listening) return
        listening = false
        input?.stop()
    }

    /** Recording and writing have both ended. */
    private fun finished() {
        val w = input ?: return
        listening = false
        writing = false
        input = null
        // A recording whose writing was stopped early is written out in full later.
        recordingNow?.let { f -> draftRecordings[f] = recordingLive && !w.transcriptionFailed && !cancelled }
        cancelled = false
        recordingNow = null
        foreground(mic = false)
    }

    /** "Stop writing" was tapped: the rest of the recording is written out later instead. */
    private var cancelled = false
    /** The current recording is being written out as it goes (a Whisper model is ready). */
    private var recordingLive = true

    private suspend fun saveNote(): Pair<Boolean, String> {
        // Stop and let the last words be written before saving.
        if (listening) stopRecording()
        val until = System.currentTimeMillis() + 30_000
        while (input != null && System.currentTimeMillis() < until) delay(200)
        return runCatching {
            val p = app.repo.dao.activeProject() ?: error("No project")
            val task = target?.let { app.repo.dao.task(it) }
            val text = note.trim()
            val title = text.lineSequence().firstOrNull()?.trim()?.removePrefix("#")?.trim().orEmpty()
                .ifBlank { "Voice note, " + java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale.getDefault()).format(java.util.Date()) }
            app.repo.saveNote(Note(id = draftNoteId, projectId = task?.projectId ?: p.id, title = title.take(60), body = text,
                taskId = task?.id, habitId = task?.habitId, phaseId = task?.phaseId ?: p.selectedPhaseId))
            task?.id?.let { app.prefs.bubbleTaskId = it }
            // Recordings whose words are all in the note are done; the rest are written out later.
            for ((f, complete) in draftRecordings) {
                if (complete) PendingTranscripts.done(f)
                PendingTranscripts.release(f)
            }
            val later = draftRecordings.keys.count { PendingTranscripts.isPending(it) }
            val n = draftRecordings.size
            draftRecordings.clear(); draftRecordingCount = 0
            draftNoteId = newId()
            note = ""
            app.appScope.launch { runCatching { PendingTranscripts.run(app) } }
            val where = task?.title?.let { " to $it" } ?: ""
            "Note saved$where" + when {
                later > 0 -> ". The recording is kept in the note and will be written out when Whisper can."
                n > 0 -> ", with its recording"
                else -> ""
            }
        }.fold({ true to it }, { false to (it.message ?: "Not saved") })
    }

    // =================== Panel ===================

    /** [since] is when the focus time shown would have been nought; standing still during a break. */
    private data class TimerLine(val title: String, val since: Long, val doneMs: Long, val onBreak: Boolean, val taskId: String) {
        fun focusMs(now: Long) = if (onBreak) doneMs else now - since
    }

    @Composable
    private fun Bubble() {
        // Told by the database when a session starts, pauses or ends; between those only the clock moves, and only while it is seen.
        val session by remember { app.repo.dao.observeRunningSession() }.collectAsState(null)
        val timer by produceState<TimerLine?>(null, session?.id, session?.state, session?.focusMs, session?.taskId) {
            val s = session
            value = if (s == null) null else runCatching {
                val seg = app.repo.dao.openSegment(s.id)?.takeIf { it.type == SegmentType.FOCUS }
                TimerLine(app.repo.dao.task(s.taskId)?.title ?: "Focus", (seg?.startedAt ?: 0L) - s.focusMs, s.focusMs, s.state == SessionState.BREAK || seg == null, s.taskId)
            }.getOrNull()
        }
        if (!open) {
            val rec = listening
            Surface(
                shape = CircleShape, color = if (rec) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, shadowElevation = 6.dp,
                modifier = Modifier.padding(4.dp).size(if (timer != null || rec) 64.dp else 52.dp)
                    .pointerInput(Unit) {
                        detectDragGestures(onDragEnd = { app.prefs.bubbleX = params.x; app.prefs.bubbleY = params.y }) { change, d ->
                            change.consume(); moveBy(d.x, d.y)
                        }
                    },
                onClick = { showPanel(true) },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    val t = timer
                    val on = if (rec) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary
                    when {
                        rec -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Outlined.Mic, "Recording, tap to open", Modifier.size(22.dp), tint = on)
                            RecClock(on)
                        }
                        t == null -> Icon(Icons.Outlined.Style, "Open quick add", tint = on)
                        t.onBreak -> Text("Break", color = on, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        // Seconds always show, so a running timer visibly moves (over an hour: 1:18:42).
                        else -> { val c = bubbleClock(t.focusMs(ticking(t)), app.prefs.bubbleSeconds)
                            Text(c, color = on, style = if (c.length > 5) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge, maxLines = 1) }
                    }
                }
            }
        } else {
            Panel(timer) { showPanel(false) }
        }
    }

    /** The time now, moving on when the figure shown does: every second, or every minute without seconds. */
    @Composable
    private fun ticking(t: TimerLine): Long = rememberNow(if (app.prefs.bubbleSeconds || open) 1000 else 60_000, t.since)

    @Composable
    private fun RecClock(color: androidx.compose.ui.graphics.Color) {
        val now = rememberNow(1000, recordStart)
        Text(bubbleClock(now - recordStart), color = color, style = MaterialTheme.typography.labelSmall)
    }

    @Composable
    private fun Panel(timer: TimerLine?, onClose: () -> Unit) {
        val scope = rememberCoroutineScope()
        var tasks by remember { mutableStateOf<List<TaskItem>>(emptyList()) }
        var habits by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
        var phaseHabits by remember { mutableStateOf<List<Habit>>(emptyList()) }
        var choosing by remember { mutableStateOf(false) }
        var saving by remember { mutableStateOf(false) }
        LaunchedEffect(timer?.taskId) {
            val p = app.repo.dao.activeProject()
            val locks = p?.let { app.repo.currentLocks(it.id).keys }.orEmpty()
            val all = p?.let { app.repo.dao.allTasksOfProject(it.id) }.orEmpty().filter { it.deletedAt == null }
            habits = p?.let { pr -> app.repo.dao.allHabits().filter { it.projectId == pr.id }.associate { it.id to it.name } }.orEmpty()
            phaseHabits = p?.selectedPhaseId?.let { app.repo.dao.habits(it) }.orEmpty()
                .filter { it.deletedAt == null && !Repository.isReviewHabit(it.id) }
            // The running task always counts, even if it is in another phase or locked.
            // The running task may belong to another open project.
            val runningTask = timer?.taskId?.let { id -> all.firstOrNull { it.id == id } ?: app.repo.dao.task(id) }
            if (runningTask != null && runningTask.projectId != p?.id) {
                habits = habits + app.repo.dao.allHabits().filter { it.id == runningTask.habitId }.associate { it.id to it.name }
            }
            tasks = (listOfNotNull(runningTask) + all.filter { it.id != runningTask?.id && it.status != TaskStatus.DONE && it.id !in locks && it.phaseId == p?.selectedPhaseId })
            // Cards and notes go to the running task unless another is chosen.
            if (timer != null && !listening) target = timer.taskId
            if (target == null || tasks.none { it.id == target }) target = timer?.taskId ?: tasks.firstOrNull()?.id
        }
        LaunchedEffect(msg) { if (msg != null) { delay(4000); msg = null } }
        val maxH = (resources.displayMetrics.heightPixels / resources.displayMetrics.density * 0.5f).dp
        val focus = remember { androidx.compose.ui.focus.FocusRequester() }
        LaunchedEffect(tab) { if (!listening) runCatching { delay(150); focus.requestFocus() } }
        Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp), elevation = androidx.compose.material3.CardDefaults.cardElevation(8.dp)) {
            Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 10.dp)) {
                // Header: the timer with start, pause and resume.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        if (timer != null) {
                            Text(if (timer.onBreak) "Paused" else clock(timer.focusMs(ticking(timer))), style = MaterialTheme.typography.titleLarge)
                            Text(timer.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else {
                            Text("Quick add", style = MaterialTheme.typography.titleLarge)
                            Text("Timer not running", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    when {
                        timer == null -> IconButton(enabled = target != null, onClick = {
                            val id = target ?: return@IconButton
                            scope.launch {
                                msg = runCatching { app.timer.start(id, SessionMode.STOPWATCH, "", null, null) }
                                    .fold({ true to "Timer started" + (tasks.firstOrNull { it.id == id }?.let { " on ${it.title}" } ?: "") },
                                        { false to (it.message ?: "The timer could not start") })
                            }
                        }) { Icon(Icons.Outlined.PlayArrow, "Start the timer on the chosen task") }
                        timer.onBreak -> IconButton(onClick = { scope.launch { runCatching { app.timer.resume(BreakReason.REST, "") } } }) {
                            Icon(Icons.Outlined.PlayArrow, "Resume the timer")
                        }
                        else -> IconButton(onClick = { scope.launch { runCatching { app.timer.startBreak(BreakReason.REST) } } }) {
                            Icon(Icons.Outlined.Pause, "Pause the timer")
                        }
                    }
                    IconButton(onClick = { onClose(); startActivity(Intent(this@BubbleService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) {
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Open Focus")
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, if (listening) "Minimise, recording goes on" else "Minimise") }
                }
                Column(Modifier.padding(end = 8.dp).heightIn(max = maxH).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf("Card" to Icons.Outlined.Style, "Note" to Icons.Outlined.EditNote, "Task" to Icons.Outlined.AddTask, "AI" to Icons.Outlined.AutoAwesome).forEachIndexed { i, (label, icon) ->
                            SegmentedButton(tab == i, { if (!listening) { tab = i; app.prefs.bubbleTab = when (i) { 1 -> "note"; 2 -> "task"; 3 -> "ai"; else -> "card" } } },
                                SegmentedButtonDefaults.itemShape(i, 4), icon = { Icon(icon, null, Modifier.size(18.dp)) }, enabled = !listening || tab == i) { Text(label) }
                        }
                    }
                    // Where it goes: the running task by default.
                    val t = tasks.firstOrNull { it.id == target }
                    if (tab < 2) Row(Modifier.fillMaxWidth().clickable { choosing = !choosing }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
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
                    if (choosing && tab < 2) Column {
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
                    if (listening || writing) MicStatus()
                    if (tab == 3) AiTab(focus, onClose)
                    else if (tab == 0) {
                        OutlinedTextField(front, { front = it }, Modifier.fillMaxWidth().focusRequester(focus),
                            label = { Text(if (listening && field == 0) "Question (speaking here)" else "Question") }, maxLines = 4, trailingIcon = { if (!listening) MicButton(0) })
                        OutlinedTextField(back, { back = it }, Modifier.fillMaxWidth(),
                            label = { Text(if (listening && field == 1) "Answer (speaking here)" else "Answer") }, maxLines = 6, trailingIcon = { if (!listening) MicButton(1) })
                        if (listening) Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Speaking into the ${if (field == 0) "question" else "answer"}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { field = 1 - field }) { Text(if (field == 0) "Switch to answer" else "Switch to question") }
                        }
                        Button(enabled = front.isNotBlank() && target != null && !writing, onClick = {
                            val id = target ?: return@Button
                            scope.launch {
                                msg = runCatching { app.repo.createCard(null, front.trim(), back.trim(), taskId = id) }
                                    .fold({ app.prefs.bubbleTaskId = id; front = ""; back = ""; field = 0; if (!listening) focus.requestFocus(); true to "Card saved. Write the next one." },
                                        { false to (it.message ?: "Not saved") })
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Save card") }
                    } else if (tab == 2) {
                        // A new task in the shown phase, under the chosen habit.
                        val habit = taskHabit?.takeIf { id -> phaseHabits.any { it.id == id } } ?: t?.habitId?.takeIf { id -> phaseHabits.any { it.id == id } }
                            ?: phaseHabits.firstOrNull()?.id
                        OutlinedTextField(taskTitle, { taskTitle = it }, Modifier.fillMaxWidth().focusRequester(focus),
                            label = { Text(if (listening && field == 3) "Task (speaking here)" else "Task") }, singleLine = true,
                            trailingIcon = { if (!listening) MicButton(3) })
                        OutlinedTextField(taskNotes, { taskNotes = it }, Modifier.fillMaxWidth(),
                            label = { Text(if (listening && field == 4) "Description (speaking here)" else "Description (optional)") }, maxLines = 4,
                            trailingIcon = { if (!listening) MicButton(4) })
                        if (phaseHabits.isEmpty()) Text("Add a habit in Plan first", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        else Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            phaseHabits.forEach { h ->
                                androidx.compose.material3.FilterChip(habit == h.id, { taskHabit = h.id }, label = { Text(h.name) })
                            }
                        }
                        Button(enabled = taskTitle.isNotBlank() && habit != null && !writing, onClick = {
                            val hid = habit ?: return@Button
                            scope.launch {
                                msg = runCatching { app.repo.createTask(hid, taskTitle.trim(), taskNotes.trim(), null) }
                                    .fold({ taskTitle = ""; taskNotes = ""; field = 3; if (!listening) focus.requestFocus(); true to "Task added to ${phaseHabits.firstOrNull { it.id == hid }?.name ?: "the habit"}" },
                                        { false to (it.message ?: "Not saved") })
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Add task") }
                    } else {
                        OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth().focusRequester(focus), label = { Text("Note") },
                            placeholder = { Text("The first line becomes the title") }, minLines = 4, maxLines = 10,
                            trailingIcon = { if (!listening) MicButton(2) })
                        if (draftRecordingCount > 0) Text("$draftRecordingCount recording${if (draftRecordingCount == 1) "" else "s"} will be kept with this note",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(enabled = (note.isNotBlank() || draftRecordingCount > 0) && !saving, onClick = {
                            saving = true
                            scope.launch { msg = saveNote(); saving = false }
                        }, modifier = Modifier.fillMaxWidth()) { Text(if (saving) "Saving..." else if (listening) "Stop and save note" else "Save note") }
                    }
                    msg?.let { (ok, text) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (ok) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline, null, Modifier.size(18.dp),
                                tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                            Text("  $text", style = MaterialTheme.typography.bodySmall, color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }

    private var aiInput by mutableStateOf("")

    /** The assistant in the bubble: the same conversation as in the app, short answers, approvals inline. */
    @Composable
    private fun AiTab(focus: androidx.compose.ui.focus.FocusRequester, onClose: () -> Unit) {
        val session = app.assistantSession
        val messages by session.messages.collectAsState()
        val busy by session.busy.collectAsState()
        val status by session.status.collectAsState()
        val error by session.error.collectAsState()
        val approval by session.approval.collectAsState()
        val chatId by session.chatId.collectAsState()
        val hasKey = session.assistant.settings.key.isNotBlank()
        if (!hasKey) {
            Text("Add an AI key in Focus first: open the assistant and follow the pop-up (free keys are suggested there).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val lines = messages.mapNotNull { m ->
            val role = (m["role"] as? kotlinx.serialization.json.JsonPrimitive)?.content
            val text = (m["content"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
            if (text == null || (role != "user" && role != "assistant")) null
            else (role == "user") to (if (text == Assistant.CHECK_IN) "Daily check-in" else text)
        }.takeLast(6)
        lines.forEach { (mine, text) ->
            Surface(color = if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Text(text.replace(Regex("[*_#`]"), "").take(if (mine) 300 else 1500), Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
        if (busy) Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
            Text("  " + (status ?: "Thinking"), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        approval?.let { a ->
            Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(8.dp)) {
                    Text("Allow this change?", style = MaterialTheme.typography.labelLarge)
                    Text(Assistant.label(a.name, a.args), style = MaterialTheme.typography.bodySmall)
                    Row {
                        TextButton(onClick = { session.answer(true) }) { Text("Allow") }
                        TextButton(onClick = { session.answer(false) }) { Text("Decline") }
                    }
                }
            }
        }
        error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        OutlinedTextField(aiInput, { aiInput = it }, Modifier.fillMaxWidth().focusRequester(focus), label = { Text("Ask or tell the assistant") },
            maxLines = 4, enabled = hasKey)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (busy) TextButton(onClick = { session.stop() }) { Text("Stop") }
            else Button(enabled = hasKey && aiInput.isNotBlank(), onClick = { session.send(aiInput); aiInput = "" }) { Text("Send") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { session.newChat() }) { Text("New chat") }
            TextButton(onClick = {
                onClose()
                startActivity(Intent(this@BubbleService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(MainActivity.EXTRA_ROUTE, "assistant?chat=$chatId"))
            }) { Text("Open") }
        }
    }

    @Composable
    private fun MicButton(forField: Int) {
        IconButton(onClick = { field = forField; if (forField < 2) lastCardField = forField; toggleMic() }) {
            Icon(Icons.Outlined.Mic, when (forField) { 0 -> "Speak the question"; 1 -> "Speak the answer"; 3 -> "Speak the task"; 4 -> "Speak the description"; else -> "Speak the note" })
        }
    }

    /** While recording: time, level, and a big stop button. */
    @Composable
    private fun MicStatus() {
        Surface(color = MaterialTheme.colorScheme.errorContainer, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Mic, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onErrorContainer)
                        Text(if (listening) "  Recording  " else "  Writing out the last words...", style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onErrorContainer)
                        if (listening) RecClock(MaterialTheme.colorScheme.onErrorContainer)
                    }
                    if (listening) {
                        Spacer(Modifier.size(4.dp))
                        LinearProgressIndicator(progress = { level.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.error, trackColor = MaterialTheme.colorScheme.surface)
                        Text("Keeps recording if you minimise the bubble", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
                if (!listening) TextButton(onClick = { cancelled = true; input?.stop() }) { Text("Stop writing") }
                if (listening) FilledTonalIconButton(onClick = { stopRecording() },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.error)) {
                    Icon(Icons.Outlined.Stop, "Stop recording", tint = MaterialTheme.colorScheme.onError)
                }
            }
        }
    }

    private fun clock(ms: Long): String = bubbleClock(ms, app.prefs.bubbleSeconds)


    private fun notification(mic: Boolean = false): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Floating bubble", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
        val openApp = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle(if (mic) "Recording from the bubble" else "Focus bubble")
            .setContentText(if (mic) "Tap the bubble to stop or to see the words." else "Tap the bubble to time, add a card or a note.")
            .setContentIntent(openApp)
            .setOngoing(true).setSilent(true)
            .build()
    }

    override fun onDestroy() {
        // A recording in progress is closed and stays waiting to be written out into its note.
        runCatching { input?.stop() }
        draftRecordings.keys.forEach { PendingTranscripts.release(it) }
        view?.let { runCatching { wm.removeView(it) } }
        view = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "bubble"
        private const val NOTE_ID = 4411
        private const val ACTION_STOP = "app.focusproject.BUBBLE_STOP"
        const val ACTION_MIC = "app.focusproject.BUBBLE_MIC"
        const val ACTION_MIC_DENIED = "app.focusproject.BUBBLE_MIC_DENIED"

        fun canShow(context: Context) = Settings.canDrawOverlays(context)

        /** The system screen where the user allows drawing over other apps. */
        fun permissionIntent(context: Context) =
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        fun start(context: Context) {
            if (!canShow(context)) return
            runCatching { context.startForegroundService(Intent(context, BubbleService::class.java)) }
        }

        /** Only from Settings: the bubble itself has no way to hide. */
        fun stop(context: Context) { context.stopService(Intent(context, BubbleService::class.java)) }
    }
}

/** The bubble's clock: m:ss, or h:mm:ss from an hour on; without [seconds], whole minutes (25m, 1h18). */
fun bubbleClock(ms: Long, seconds: Boolean = true): String {
    val s = (ms / 1000).coerceAtLeast(0)
    if (!seconds) return if (s >= 3600) "%dh%02d".format(s / 3600, (s / 60) % 60) else "${s / 60}m"
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}
