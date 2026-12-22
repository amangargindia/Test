package app.focusproject.ui.screens

import app.focusproject.ui.glide
import app.focusproject.data.unlessCancelled
import app.focusproject.ui.ConfirmDelete
import android.app.TimePickerDialog
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.data.BreakReason
import app.focusproject.data.GoalOutcome
import app.focusproject.data.Segment
import app.focusproject.data.SegmentType
import app.focusproject.data.SessionMode
import app.focusproject.data.SessionState
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ColorDot
import app.focusproject.ui.EmptyState
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.Routes
import app.focusproject.ui.SectionTitle
import app.focusproject.ui.asColor
import app.focusproject.ui.backOrHome
import app.focusproject.ui.formatDay
import app.focusproject.ui.formatDuration
import app.focusproject.ui.formatTime
import app.focusproject.ui.toLocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogsScreen(vm: AppViewModel, nav: NavHostController) {
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val reviews by vm.reviews.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val project by vm.activeProject.collectAsStateWithLifecycle()
    var onlyProject by remember { mutableStateOf(true) }
    var habitFilter by remember { mutableStateOf<String?>(null) }
    var habitMenu by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        if (uri != null) scope.launch {
            runCatching {
                val csv = Exporter.csv(vm)
                withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(csv.toByteArray()) } }
                vm.toast("Exported")
            }.unlessCancelled().onFailure { vm.toast("Export failed: ${it.message}") }
        }
    }

    val grouped by app.focusproject.ui.rememberWorked<Map<java.time.LocalDate, List<app.focusproject.data.Session>>?>(null, sessions, onlyProject, project?.id, habitFilter) {
        sessions.filter { it.state == SessionState.ENDED && (!onlyProject || it.projectId == project?.id) && (habitFilter == null || it.habitId == habitFilter) }.groupBy { it.startedAt.toLocalDate() }
    }
    val projectHabits = remember(habitById, project?.id) { habitById.values.filter { it.projectId == project?.id && it.deletedAt == null }.distinctBy { it.name } }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Logs") },
            navigationIcon = { IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
            actions = {
            IconButton(onClick = { export.launch("focus-logs.csv") }) { Icon(Icons.Outlined.Download, "Export CSV") }
        })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(onlyProject, { onlyProject = !onlyProject }, label = { Text("This project") })
                    Box {
                        AssistChip(onClick = { habitMenu = true }, label = { Text(habitFilter?.let { habitById[it]?.name } ?: "All habits") })
                        DropdownMenu(habitMenu, { habitMenu = false }) {
                            DropdownMenuItem(text = { Text("All habits") }, onClick = { habitFilter = null; habitMenu = false })
                            projectHabits.forEach { h ->
                                DropdownMenuItem(text = { Text(h.name) }, leadingIcon = { ColorDot(h.color.asColor()) }, onClick = { habitFilter = h.id; habitMenu = false })
                            }
                        }
                    }
                }
            }
            if (grouped?.isEmpty() == true) item { EmptyState(Icons.Outlined.History, "No sessions yet", "Every finished session appears here.") }
            grouped.orEmpty().forEach { (day, list) ->
                item(key = day.toString()) {
                    Row(glide().fillMaxWidth().padding(top = 16.dp, bottom = 6.dp)) {
                        Text(formatDay(day), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                        Text(formatDuration(list.sumOf { it.focusMs }), style = MaterialTheme.typography.labelLarge)
                    }
                }
                items(list, key = { it.id }) { s ->
                    val h = habitById[s.habitId]
                    val r = reviews[s.id]
                    Card(glide().fillMaxWidth().padding(vertical = 3.dp).clickable { nav.navigate(Routes.log(s.id)) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            ColorDot(h?.color?.asColor() ?: MaterialTheme.colorScheme.outline)
                            HGap(12)
                            Column(Modifier.weight(1f)) {
                                Text("${h?.name ?: ""} · ${(taskById[s.taskId]?.title ?: if (app.focusproject.data.Repository.isReviewTask(s.taskId)) "Flashcard study" else "")}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(s.goal, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("${formatTime(s.startedAt)} to ${s.endedAt?.let { formatTime(it) } ?: ""} · ${if (s.mode == SessionMode.POMODORO) "Pomodoro" else "Stopwatch"}",
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(formatDuration(s.focusMs), style = MaterialTheme.typography.titleSmall)
                                Text(outcomeLabel(r?.goalOutcome), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

fun outcomeLabel(o: String?) = when (o) {
    GoalOutcome.YES -> "Goal met"
    GoalOutcome.PARTLY -> "Partly met"
    GoalOutcome.NO -> "Not met"
    else -> "No review"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogDetailScreen(vm: AppViewModel, nav: NavHostController, sessionId: String) {
    val session by remember(sessionId) { vm.repo.dao.observeSession(sessionId) }.collectAsState(null)
    val segments by remember(sessionId) { vm.repo.dao.observeSegments(sessionId) }.collectAsState(emptyList())
    val review by remember(sessionId) { vm.repo.dao.observeReview(sessionId) }.collectAsState(null)
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }
    var editSeg by remember { mutableStateOf<Segment?>(null) }
    var reasonSeg by remember { mutableStateOf<Segment?>(null) }
    val s = session

    Scaffold(topBar = {
        TopAppBar(title = { Text("Session") }, navigationIcon = {
            IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        }, actions = {
            if (s?.state == SessionState.ENDED) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, "Delete session") }
        })
    }) { pad ->
        if (s == null || s.deletedAt != null) return@Scaffold
        val h = habitById[s.habitId]
        Column(Modifier.padding(pad).padding(16.dp).fillMaxSize().verticalScroll(rememberScrollState())) {
            Text("${h?.name ?: ""} · ${(taskById[s.taskId]?.title ?: if (app.focusproject.data.Repository.isReviewTask(s.taskId)) "Flashcard study" else "")}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(formatDay(s.startedAt.toLocalDate()), style = MaterialTheme.typography.headlineSmall)
            Text("${formatDuration(s.focusMs)} focus · ${formatDuration(s.breakMs)} breaks", style = MaterialTheme.typography.bodyLarge)
            if (s.goal.isNotBlank()) {
                Gap(12)
                Text("Goal", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(s.goal)
            }
            SectionTitle("Review")
            if (review != null) {
                val r = review!!
                Text(outcomeLabel(r.goalOutcome), style = MaterialTheme.typography.titleSmall)
                Text("Focus ${r.focusRating}/5 · Energy ${r.energyRating}/5 · Satisfaction ${r.satisfactionRating}/5")
                if (r.reflection.isNotBlank()) Text(r.reflection, style = MaterialTheme.typography.bodyMedium)
            } else Text("No review", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (s.state == SessionState.ENDED) TextButton(onClick = { nav.navigate(Routes.review(s.id)) }) { Text(if (review == null) "Add review" else "Edit review") }
            SectionTitle("Timeline")
            segments.forEach { seg ->
                val isBreak = seg.type == SegmentType.BREAK
                Card(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (isBreak) Icons.Outlined.Coffee else Icons.Outlined.Timer, null,
                            tint = if (isBreak) MaterialTheme.colorScheme.outline else h?.color?.asColor() ?: MaterialTheme.colorScheme.primary)
                        HGap(12)
                        Column(Modifier.weight(1f)) {
                            Text("${if (isBreak) "Break" else "Focus"} · ${formatDuration((seg.endedAt ?: System.currentTimeMillis()) - seg.startedAt)}", style = MaterialTheme.typography.titleSmall)
                            Text("${formatTime(seg.startedAt)} to ${seg.endedAt?.let { formatTime(it) } ?: "now"}", style = MaterialTheme.typography.bodySmall)
                            if (isBreak) Text(app.focusproject.data.BreakReasons.label(seg.reasonCategory)?.let { it + if (seg.reasonText.isNotBlank()) ": ${seg.reasonText}" else "" } ?: "No reason",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (seg.endedAt != null) {
                            var menu by remember { mutableStateOf(false) }
                            var confirmSeg by remember { mutableStateOf(false) }
                            if (confirmSeg) ConfirmDelete("this part of the session", onDismiss = { confirmSeg = false }) { vm.run { vm.repo.deleteSegment(seg.id) } }
                            Box {
                                TextButton(onClick = { menu = true }) { Text("Edit") }
                                DropdownMenu(menu, { menu = false }) {
                                    DropdownMenuItem(text = { Text("Change times") }, onClick = { menu = false; editSeg = seg })
                                    if (isBreak) DropdownMenuItem(text = { Text("Change reason") }, onClick = { menu = false; reasonSeg = seg })
                                    DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; confirmSeg = true })
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete this session?") },
        text = { Text("It is removed from statistics and Google Calendar. You can put it back from the recycle bin.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; vm.run { vm.repo.deleteSession(sessionId); nav.backOrHome() } }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
    editSeg?.let { seg -> SegmentTimeDialog(seg, onDismiss = { editSeg = null }) { a, b -> editSeg = null; vm.run { vm.repo.editSegmentTimes(seg.id, a, b) } } }
    reasonSeg?.let { seg ->
        BreakReasonDialog("Break reason", seg.reasonCategory, "Save", onDismiss = { reasonSeg = null }) { r, t ->
            reasonSeg = null; vm.run { vm.repo.setBreakReason(seg.id, r, t) }
        }
    }
}

@Composable
private fun SegmentTimeDialog(seg: Segment, onDismiss: () -> Unit, onSave: (Long, Long) -> Unit) {
    val ctx = LocalContext.current
    var start by remember { mutableStateOf(seg.startedAt) }
    var end by remember { mutableStateOf(seg.endedAt!!) }
    fun pick(value: Long, set: (Long) -> Unit) {
        val z = Instant.ofEpochMilli(value).atZone(ZoneId.systemDefault())
        TimePickerDialog(ctx, { _, h, m -> set(z.withHour(h).withMinute(m).withSecond(0).toInstant().toEpochMilli()) }, z.hour, z.minute,
            android.text.format.DateFormat.is24HourFormat(ctx)).show()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change times") },
        text = {
            Column {
                OutlinedButton(onClick = { pick(start) { start = it } }, modifier = Modifier.fillMaxWidth()) { Text("Start ${formatTime(start)}") }
                Gap()
                OutlinedButton(onClick = { pick(end) { end = it } }, modifier = Modifier.fillMaxWidth()) { Text("End ${formatTime(end)}") }
                if (end <= start) Text("End must be after start", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(enabled = end > start, onClick = { onSave(start, end) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

object Exporter {
    private fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""

    suspend fun csv(vm: AppViewModel): String = withContext(Dispatchers.IO) {
        val dao = vm.repo.dao
        val habits = dao.allHabits().associateBy { it.id }
        val tasks = dao.allTasks().associateBy { it.id }
        val phases = dao.allPhases().associateBy { it.id }
        val projects = dao.allProjects().associateBy { it.id }
        val sessions = dao.allSessions().filter { it.deletedAt == null }.associateBy { it.id }
        val reviews = dao.allReviews().associateBy { it.sessionId }
        val sb = StringBuilder()
        sb.appendLine("segment_id,session_id,type,start_iso,end_iso,minutes,break_reason,break_detail,project,phase,habit,task,mode,goal,goal_outcome,focus_rating,energy_rating,satisfaction_rating,reflection")
        dao.allSegments().filter { it.deletedAt == null && it.endedAt != null }.sortedBy { it.startedAt }.forEach { seg ->
            val s = sessions[seg.sessionId] ?: return@forEach
            val r = reviews[s.id]
            sb.appendLine(listOf(
                seg.id, s.id, seg.type, Instant.ofEpochMilli(seg.startedAt).toString(), Instant.ofEpochMilli(seg.endedAt!!).toString(),
                "%.2f".format((seg.endedAt - seg.startedAt) / 60000.0), seg.reasonCategory ?: "", q(seg.reasonText),
                q(projects[s.projectId]?.name ?: ""), q(phases[s.phaseId]?.name ?: ""), q(habits[s.habitId]?.name ?: ""), q(tasks[s.taskId]?.title ?: if (app.focusproject.data.Repository.isReviewTask(s.taskId)) "Flashcard study" else ""),
                s.mode, q(s.goal), r?.goalOutcome ?: "", r?.focusRating?.toString() ?: "", r?.energyRating?.toString() ?: "",
                r?.satisfactionRating?.toString() ?: "", q(r?.reflection ?: ""),
            ).joinToString(","))
        }
        sb.toString()
    }
}
