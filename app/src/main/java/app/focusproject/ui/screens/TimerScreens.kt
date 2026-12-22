package app.focusproject.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import app.focusproject.ui.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.MainActivity
import app.focusproject.data.BreakReason
import app.focusproject.data.GoalOutcome
import app.focusproject.data.Habit
import app.focusproject.data.SegmentType
import app.focusproject.data.SessionMode
import app.focusproject.data.SessionState
import app.focusproject.data.TaskItem
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.FlowChips
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.NumberField
import app.focusproject.ui.RatingRow
import app.focusproject.ui.Routes
import app.focusproject.ui.asColor
import app.focusproject.ui.backOrHome
import app.focusproject.ui.formatDuration
import app.focusproject.ui.habitIcon
import app.focusproject.ui.rememberNow
import kotlinx.coroutines.flow.first

// ======================= Start session =======================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StartSessionScreen(vm: AppViewModel, nav: NavHostController, taskId: String, subtaskId: String? = null) {
    val prefs = vm.app.prefs
    val task by produceState<TaskItem?>(null, taskId) { value = vm.repo.dao.task(taskId) }
    val subtask by produceState<app.focusproject.data.Subtask?>(null, subtaskId) { value = subtaskId?.let { vm.repo.dao.subtask(it) } }
    val habit by produceState<Habit?>(null, task) { value = task?.let { vm.repo.dao.habit(it.habitId) } }
    var mode by remember { mutableStateOf(prefs.defaultMode) }
    var focusMin by remember { mutableStateOf<Int?>(prefs.defaultFocusMinutes) }
    var breakMin by remember { mutableStateOf<Int?>(prefs.defaultBreakMinutes) }
    var goal by remember { mutableStateOf("") }
    LaunchedEffect(subtask?.id) { if (goal.isBlank()) subtask?.let { goal = "Finish: ${it.title}" } }
    var starting by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    Scaffold(topBar = {
        TopAppBar(title = { Text("New session") }, navigationIcon = {
            IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp).fillMaxSize().imePadding().verticalScroll(rememberScrollState())) {
            habit?.let { h ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(habitIcon(h.icon), null, tint = h.color.asColor()); HGap(8)
                    Text(h.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (subtask != null) {
                Text(task?.title ?: "", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(subtask!!.title, style = MaterialTheme.typography.headlineMedium)
                Text("Subtask: this session's time counts for it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            } else Text(task?.title ?: "", style = MaterialTheme.typography.headlineMedium)
            Gap(24)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(mode == SessionMode.POMODORO, { mode = SessionMode.POMODORO }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Pomodoro") }
                SegmentedButton(mode == SessionMode.STOPWATCH, { mode = SessionMode.STOPWATCH }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Stopwatch") }
            }
            Gap(16)
            if (mode == SessionMode.POMODORO) {
                PomodoroSliders(focusMin ?: 25, breakMin ?: 5, { focusMin = it }, { breakMin = it })
                Gap(16)
            }
            OutlinedTextField(
                goal, { goal = it },
                label = { Text("Goal for this session") },
                placeholder = { Text("What will be done when this session ends?") },
                minLines = 3, modifier = Modifier.fillMaxWidth(),
            )
            Gap(8)
            Text("A clear goal is required. You will rate how it went at the end.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Gap(16)
            var strict by remember { mutableStateOf<StrictChoice?>(null) }
            StrictSessionSection(nav, if (mode == SessionMode.POMODORO) focusMin else null) { strict = it }
            Gap(24)
            val valid = strict != null && goal.isNotBlank() && (mode == SessionMode.STOPWATCH || ((focusMin ?: 0) > 0 && (breakMin ?: 0) > 0))
            Button(
                enabled = valid && !starting && task != null,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                onClick = {
                    if (Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                    ) notif.launch(Manifest.permission.POST_NOTIFICATIONS)
                    starting = true
                    prefs.defaultMode = mode
                    if (mode == SessionMode.POMODORO) { prefs.defaultFocusMinutes = focusMin!!; prefs.defaultBreakMinutes = breakMin!! }
                    vm.run {
                        try {
                            vm.app.timer.start(taskId, mode, goal, focusMin, breakMin, subtaskId = subtaskId)
                            strict?.start(ctx)
                            nav.navigate(Routes.TIMER) { popUpTo(Routes.HOME) }
                        } finally { starting = false }
                    }
                },
            ) { Icon(Icons.Outlined.PlayArrow, null); HGap(8); Text("Start") }
            TextButton(
                onClick = { nav.navigate("logpast/$taskId" + (subtaskId?.let { "?sub=$it" } ?: "")) },
                modifier = Modifier.fillMaxWidth(),
            ) { Icon(Icons.Outlined.History, null); HGap(8); Text("Already worked on this? Log the time") }
        }
    }
}

// ======================= Timer =======================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimerScreen(vm: AppViewModel, nav: NavHostController, activity: MainActivity) {
    val session by vm.running.collectAsStateWithLifecycle()
    val s = session
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    var askReason by remember { mutableStateOf(false) }
    var confirmEnd by remember { mutableStateOf(false) }
    var confirmAbandon by remember { mutableStateOf(false) }
    var editGoal by remember { mutableStateOf(false) }

    val request = activity.timerRequest.value
    LaunchedEffect(request, s?.id) {
        if (request != null && s != null) {
            if (request.resume && s.state == SessionState.BREAK) askReason = true
            if (request.end) confirmEnd = true
            activity.timerRequest.value = null
        }
    }

    if (s == null) {
        // The session ended (here or from the notification): go to its review, or home.
        LaunchedEffect(Unit) {
            val u = vm.repo.dao.observeUnreviewedSession().first()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                if (u != null && vm.autoOpenedReviews.add(u.id)) nav.navigate(Routes.review(u.id)) { popUpTo(Routes.HOME) }
                else nav.backOrHome()
            }
        }
        return
    }
    val segments by remember(s.id) { vm.repo.dao.observeSegments(s.id) }.collectAsState(emptyList())
    val open = segments.lastOrNull { it.endedAt == null }
    val onBreak = s.state == SessionState.BREAK
    // One tick a second, just when the seconds shown change.
    val now = rememberNow(1000, (open?.startedAt ?: 0L) - segments.filter { it.type == open?.type && it.endedAt != null }.sumOf { it.endedAt!! - it.startedAt })
    val focusMs = segments.filter { it.type == SegmentType.FOCUS }.sumOf { (it.endedAt ?: now) - it.startedAt }
    val breakMs = segments.filter { it.type == SegmentType.BREAK }.sumOf { (it.endedAt ?: now) - it.startedAt }
    val openMs = open?.let { now - it.startedAt } ?: 0L
    val limitMs: Long? = if (s.mode == SessionMode.POMODORO) ((if (onBreak) s.breakMinutes else s.focusMinutes) ?: 0) * 60_000L else null
    val habit = habitById[s.habitId]
    val task = taskById[s.taskId]
    val accent by androidx.compose.animation.animateColorAsState(if (onBreak) MaterialTheme.colorScheme.secondary else (habit?.color?.asColor() ?: MaterialTheme.colorScheme.primary),
        androidx.compose.animation.core.tween((app.focusproject.ui.LocalMotion.current * 1200).toInt()), label = "accent")

    val big: String
    val progress: Float
    if (limitMs != null && limitMs > 0) {
        val remaining = limitMs - openMs
        big = if (remaining >= 0) formatDuration(remaining, true) else "+" + formatDuration(-remaining, true)
        progress = (openMs.toFloat() / limitMs).coerceIn(0f, 1f)
    } else {
        big = formatDuration(if (onBreak) openMs else focusMs, true)
        progress = ((if (onBreak) openMs else focusMs) % 3_600_000L) / 3_600_000f
    }
    // The ring glides when it has somewhere to go (a break begins, the page opens). A second's worth is set without an
    // animation: it cannot be seen, and would keep the phone drawing the whole session long.
    val ring = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(progress) { if (kotlin.math.abs(progress - ring.value) > 0.02f) ring.animateTo(progress, androidx.compose.animation.core.tween(600)) else ring.snapTo(progress) }

    Scaffold(topBar = {
        TopAppBar(title = { Text(if (onBreak) "Break" else "Focus") }, navigationIcon = {
            IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        })
    }) { pad ->
        Column(
            Modifier.padding(pad).padding(24.dp).fillMaxSize().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LockBanner()
            Row(verticalAlignment = Alignment.CenterVertically) {
                habit?.let { Icon(habitIcon(it.icon), null, tint = it.color.asColor()); HGap(8) }
                Text("${habit?.name ?: ""} · ${task?.title ?: ""}", style = MaterialTheme.typography.titleMedium)
            }
            val allSubs by vm.subtasks.collectAsStateWithLifecycle()
            val subs = allSubs[s.taskId].orEmpty()
            subs.firstOrNull { it.id == s.subtaskId }?.let {
                Text(it.title, style = MaterialTheme.typography.titleLarge, color = accent)
            }
            Gap(24)
            val track = MaterialTheme.colorScheme.surfaceVariant
            Box(Modifier.fillMaxWidth(0.8f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val w = 14.dp.toPx()
                    val inset = w / 2
                    val sz = Size(size.width - w, size.height - w)
                    drawArc(track, -90f, 360f, false, Offset(inset, inset), sz, style = Stroke(w))
                    drawArc(accent, -90f, 360f * ring.value, false, Offset(inset, inset), sz, style = Stroke(w, cap = StrokeCap.Round))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(big, fontSize = 56.sp, fontWeight = FontWeight.Light, style = MaterialTheme.typography.displayMedium.copy(fontFeatureSettings = "tnum"))
                    Text(
                        when {
                            onBreak && limitMs != null -> "break remaining"
                            onBreak -> "on break"
                            limitMs != null -> "focus remaining"
                            else -> "focused"
                        },
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Gap(24)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(formatDuration(focusMs, true), style = MaterialTheme.typography.titleLarge); Text("Focus", style = MaterialTheme.typography.labelMedium)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(formatDuration(breakMs, true), style = MaterialTheme.typography.titleLarge); Text("Breaks", style = MaterialTheme.typography.labelMedium)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${segments.count { it.type == SegmentType.BREAK }}", style = MaterialTheme.typography.titleLarge); Text("Break count", style = MaterialTheme.typography.labelMedium)
                }
            }
            Gap(24)
            Row(Modifier.fillMaxWidth().clickable { editGoal = true }, verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text("Goal", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(s.goal, style = MaterialTheme.typography.bodyLarge)
                }
                Icon(Icons.Outlined.Edit, "Edit goal", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (subs.isNotEmpty()) {
                Gap(16)
                Text("Tick a subtask when it is done: it gets the focus time since the last one.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth())
                app.focusproject.ui.SubtaskChecklist(vm, subs, startPadding = 0)
            }
            Gap(32)
            if (onBreak) {
                Button(onClick = { askReason = true }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                    Icon(Icons.Outlined.PlayArrow, null); HGap(8); Text("Resume focus")
                }
            } else {
                FilledTonalButton(onClick = { vm.run { vm.app.timer.startBreak() } }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                    Icon(Icons.Outlined.Coffee, null); HGap(8); Text("Take a break")
                }
            }
            Gap(12)
            OutlinedButton(onClick = { confirmEnd = true }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Icon(Icons.Outlined.Stop, null); HGap(8); Text("End session")
            }
            TextButton(onClick = { confirmAbandon = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.Delete, null); HGap(8); Text("Abandon session")
            }
        }
    }
    if (confirmAbandon) AlertDialog(
        onDismissRequest = { confirmAbandon = false },
        title = { Text("Abandon this session?") },
        text = { Text("The time is not counted and you are not asked for a review. It goes to the recycle bin, where you can restore it.") },
        confirmButton = { TextButton(onClick = { confirmAbandon = false; vm.run { vm.app.timer.abandon() } }) { Text("Abandon") } },
        dismissButton = { TextButton(onClick = { confirmAbandon = false }) { Text("Keep going") } },
    )

    if (askReason) BreakReasonDialog(
        title = "Why did you take a break?",
        initial = open?.reasonCategory,
        confirm = "Resume",
        onDismiss = { askReason = false },
    ) { reason, text ->
        askReason = false
        vm.run { vm.app.timer.resume(reason, text) }
    }
    if (confirmEnd) {
        if (onBreak) BreakReasonDialog(
            title = "End session. Why did you take this last break?",
            initial = open?.reasonCategory,
            confirm = "End session",
            onDismiss = { confirmEnd = false },
        ) { reason, text ->
            confirmEnd = false
            vm.run { vm.app.timer.end(reason, text) }
        } else AlertDialog(
            onDismissRequest = { confirmEnd = false },
            title = { Text("End this session?") },
            text = { Text("You will be asked how it went.") },
            confirmButton = { TextButton(onClick = { confirmEnd = false; vm.run { vm.app.timer.end() } }) { Text("End session") } },
            dismissButton = { TextButton(onClick = { confirmEnd = false }) { Text("Keep going") } },
        )
    }
    if (editGoal) {
        var g by remember { mutableStateOf(s.goal) }
        AlertDialog(
            onDismissRequest = { editGoal = false },
            title = { Text("Session goal") },
            text = { OutlinedTextField(g, { g = it }, minLines = 3, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(enabled = g.isNotBlank(), onClick = { editGoal = false; vm.run { vm.repo.updateSessionGoal(s.id, g) } }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editGoal = false }) { Text("Cancel") } },
        )
    }
}

@Composable
/**
 * Asks why a break happened. [initial] and the answer are reason keys: built-in names or the user's own
 * reasons from Settings. A new reason can be added right here and is kept for next time.
 */
fun BreakReasonDialog(
    title: String, initial: String?, confirm: String, onDismiss: () -> Unit, onConfirm: (String, String) -> Unit,
) {
    var reason by remember { mutableStateOf(initial) }
    var text by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var tick by remember { mutableStateOf(0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                // The reason the break already has (device off, or one taken off the list) stays offered.
                val options = remember(tick) {
                    val list = app.focusproject.data.BreakReasons.selectable()
                    val extra = initial?.takeIf { k -> list.none { it.key == k } }?.let { k -> app.focusproject.data.BreakReasons.label(k)?.let { app.focusproject.data.BreakReasons.Option(k, it) } }
                    listOfNotNull(extra) + list
                }
                FlowChips(options.map { it.label } + "New reason", options.indexOfFirst { it.key == reason }) { i ->
                    if (i == options.size) adding = true else reason = options[i].key
                }
                if (adding) Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(newName, { newName = it }, label = { Text("New reason") }, singleLine = true, modifier = Modifier.weight(1f))
                    TextButton(enabled = newName.isNotBlank(), onClick = {
                        reason = app.focusproject.data.BreakReasons.add(newName); newName = ""; adding = false; tick++
                    }) { Text("Add") }
                }
                Gap(12)
                OutlinedTextField(text, { text = it }, label = { Text("Details (optional)") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(enabled = reason != null, onClick = { onConfirm(reason!!, text) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ======================= Review =======================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(vm: AppViewModel, nav: NavHostController, sessionId: String) {
    val session by remember(sessionId) { vm.repo.dao.observeSession(sessionId) }.collectAsState(null)
    val existing by produceState<app.focusproject.data.Review?>(null, sessionId) { value = vm.repo.dao.review(sessionId) }
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    var outcome by remember { mutableStateOf<String?>(null) }
    var focus by remember { mutableStateOf(0) }
    var energy by remember { mutableStateOf(0) }
    var satisfaction by remember { mutableStateOf(0) }
    var reflection by remember { mutableStateOf("") }
    LaunchedEffect(existing) {
        existing?.let { outcome = it.goalOutcome; focus = it.focusRating; energy = it.energyRating; satisfaction = it.satisfactionRating; reflection = it.reflection }
    }
    val s = session ?: return
    fun done() { nav.navigate(Routes.HOME) { popUpTo(Routes.HOME) { inclusive = true } } }

    Scaffold(topBar = { TopAppBar(title = { Text("How did it go?") }) }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp).fillMaxSize().imePadding().verticalScroll(rememberScrollState())) {
            Text(taskById[s.taskId]?.title ?: "", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("${formatDuration(s.focusMs)} focus · ${formatDuration(s.breakMs)} breaks", style = MaterialTheme.typography.headlineSmall)
            Gap(16)
            Text("Goal", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(s.goal, style = MaterialTheme.typography.bodyLarge)
            val allSubs by vm.subtasks.collectAsStateWithLifecycle()
            val subs = allSubs[s.taskId].orEmpty()
            if (subs.isNotEmpty()) {
                Gap(16)
                Text("Subtasks finished in this session? Tick them: they get its remaining focus time.", style = MaterialTheme.typography.labelLarge)
                app.focusproject.ui.SubtaskChecklist(vm, subs, startPadding = 0)
            }
            Gap(16)
            Text("Did you achieve it?", style = MaterialTheme.typography.labelLarge)
            Gap(6)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(GoalOutcome.YES to "Yes", GoalOutcome.PARTLY to "Partly", GoalOutcome.NO to "No").forEachIndexed { i, (k, label) ->
                    SegmentedButton(outcome == k, { outcome = k }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(label) }
                }
            }
            Gap(8)
            RatingRow("Focus quality", focus) { focus = it }
            RatingRow("Energy", energy) { energy = it }
            RatingRow("Satisfaction", satisfaction) { satisfaction = it }
            Gap(8)
            OutlinedTextField(reflection, { reflection = it }, label = { Text("Reflection (optional)") }, placeholder = { Text("What worked, what got in the way?") },
                minLines = 3, modifier = Modifier.fillMaxWidth())
            Gap(24)
            Button(
                enabled = outcome != null && focus > 0 && energy > 0 && satisfaction > 0,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                onClick = { vm.run { vm.repo.submitReview(s.id, outcome!!, focus, energy, satisfaction, reflection); done() } },
            ) { Text("Save") }
            if (!s.reviewed) TextButton(onClick = { vm.run { vm.repo.skipReview(s.id); done() } }, modifier = Modifier.fillMaxWidth()) { Text("Skip review") }
        }
    }
}

/** Focus and break length of a pomodoro, as sliders: focus 5 to 120 minutes in 5s, break 1 to 30 minutes. */
@Composable
fun PomodoroSliders(focus: Int, rest: Int, onFocus: (Int) -> Unit, onRest: (Int) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Focus", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text("$focus min", style = MaterialTheme.typography.titleMedium)
        }
        androidx.compose.material3.Slider(focus.coerceIn(5, 120).toFloat(), { onFocus((it / 5).roundToIntCompat() * 5) },
            valueRange = 5f..120f, steps = 22, modifier = Modifier.semantics { contentDescription = "Focus minutes" })
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Break", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text("$rest min", style = MaterialTheme.typography.titleMedium)
        }
        androidx.compose.material3.Slider(rest.coerceIn(1, 30).toFloat(), { onRest(it.roundToIntCompat()) },
            valueRange = 1f..30f, steps = 28, modifier = Modifier.semantics { contentDescription = "Break minutes" })
    }
}

private fun Float.roundToIntCompat() = kotlin.math.round(this).toInt()

