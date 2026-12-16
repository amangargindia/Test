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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Coffee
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
import androidx.compose.material3.OutlinedTextField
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
fun StartSessionScreen(vm: AppViewModel, nav: NavHostController, taskId: String) {
    val prefs = vm.app.prefs
    val task by produceState<TaskItem?>(null, taskId) { value = vm.repo.dao.task(taskId) }
    val habit by produceState<Habit?>(null, task) { value = task?.let { vm.repo.dao.habit(it.habitId) } }
    var mode by remember { mutableStateOf(prefs.defaultMode) }
    var focusMin by remember { mutableStateOf<Int?>(prefs.defaultFocusMinutes) }
    var breakMin by remember { mutableStateOf<Int?>(prefs.defaultBreakMinutes) }
    var goal by remember { mutableStateOf("") }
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
            Text(task?.title ?: "", style = MaterialTheme.typography.headlineMedium)
            Gap(24)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(mode == SessionMode.POMODORO, { mode = SessionMode.POMODORO }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Pomodoro") }
                SegmentedButton(mode == SessionMode.STOPWATCH, { mode = SessionMode.STOPWATCH }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Stopwatch") }
            }
            Gap(16)
            if (mode == SessionMode.POMODORO) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NumberField("Focus minutes", focusMin, { focusMin = it }, Modifier.weight(1f))
                    NumberField("Break minutes", breakMin, { breakMin = it }, Modifier.weight(1f))
                }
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
            Gap(24)
            val valid = goal.isNotBlank() && (mode == SessionMode.STOPWATCH || ((focusMin ?: 0) > 0 && (breakMin ?: 0) > 0))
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
                            vm.app.timer.start(taskId, mode, goal, focusMin, breakMin)
                            nav.navigate(Routes.TIMER) { popUpTo(Routes.HOME) }
                        } finally { starting = false }
                    }
                },
            ) { Icon(Icons.Outlined.PlayArrow, null); HGap(8); Text("Start") }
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
    val now = rememberNow(250)
    var askReason by remember { mutableStateOf(false) }
    var confirmEnd by remember { mutableStateOf(false) }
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
    val focusMs = segments.filter { it.type == SegmentType.FOCUS }.sumOf { (it.endedAt ?: now) - it.startedAt }
    val breakMs = segments.filter { it.type == SegmentType.BREAK }.sumOf { (it.endedAt ?: now) - it.startedAt }
    val openMs = open?.let { now - it.startedAt } ?: 0L
    val limitMs: Long? = if (s.mode == SessionMode.POMODORO) ((if (onBreak) s.breakMinutes else s.focusMinutes) ?: 0) * 60_000L else null
    val habit = habitById[s.habitId]
    val task = taskById[s.taskId]
    val accent = if (onBreak) MaterialTheme.colorScheme.secondary else (habit?.color?.asColor() ?: MaterialTheme.colorScheme.primary)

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
    val animated by animateFloatAsState(progress, label = "progress")

    Scaffold(topBar = {
        TopAppBar(title = { Text(if (onBreak) "Break" else "Focus") }, navigationIcon = {
            IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        })
    }) { pad ->
        Column(
            Modifier.padding(pad).padding(24.dp).fillMaxSize().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                habit?.let { Icon(habitIcon(it.icon), null, tint = it.color.asColor()); HGap(8) }
                Text("${habit?.name ?: ""} · ${task?.title ?: ""}", style = MaterialTheme.typography.titleMedium)
            }
            Gap(24)
            val track = MaterialTheme.colorScheme.surfaceVariant
            Box(Modifier.fillMaxWidth(0.8f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val w = 14.dp.toPx()
                    val inset = w / 2
                    val sz = Size(size.width - w, size.height - w)
                    drawArc(track, -90f, 360f, false, Offset(inset, inset), sz, style = Stroke(w))
                    drawArc(accent, -90f, 360f * animated, false, Offset(inset, inset), sz, style = Stroke(w, cap = StrokeCap.Round))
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
        }
    }

    if (askReason) BreakReasonDialog(
        title = "Why did you take a break?",
        initial = BreakReason.of(open?.reasonCategory),
        confirm = "Resume",
        onDismiss = { askReason = false },
    ) { reason, text ->
        askReason = false
        vm.run { vm.app.timer.resume(reason, text) }
    }
    if (confirmEnd) {
        if (onBreak) BreakReasonDialog(
            title = "End session. Why did you take this last break?",
            initial = BreakReason.of(open?.reasonCategory),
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
fun BreakReasonDialog(
    title: String, initial: BreakReason?, confirm: String, onDismiss: () -> Unit, onConfirm: (BreakReason, String) -> Unit,
) {
    var reason by remember { mutableStateOf(initial?.takeIf { it != BreakReason.DEVICE_OFF } ?: initial) }
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                val options = (BreakReason.selectable + listOfNotNull(initial?.takeIf { it == BreakReason.DEVICE_OFF })).distinct()
                FlowChips(options.map { it.label }, options.indexOf(reason)) { reason = options[it] }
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
