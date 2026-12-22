package app.focusproject.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.focusproject.data.Habit
import app.focusproject.data.Repository
import app.focusproject.data.Subtask

/** Opens the task's notebook; the badge counts its notes. */
@Composable
fun NotesButton(count: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(36.dp)) {
        BadgedBox(badge = { if (count > 0) Badge { Text("$count") } }) {
            Icon(Icons.Outlined.EditNote, "Notebook", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

/** Opens the task's flashcards; the badge counts its cards. */
@Composable
fun CardsButton(count: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(36.dp)) {
        BadgedBox(badge = { if (count > 0) Badge { Text("$count") } }) {
            Icon(Icons.Outlined.Style, "Flashcards", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

/** Small filled star shown before a starred task or habit. */
@Composable
fun StarMark(size: Int = 16) {
    Icon(Icons.Filled.Star, "Starred", Modifier.padding(end = 4.dp).size(size.dp), tint = MaterialTheme.colorScheme.tertiary)
}

/** Chevron that folds a habit shut. */
@Composable
fun CollapseButton(collapsed: Boolean, name: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(if (collapsed) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess, if (collapsed) "Show tasks of $name" else "Hide tasks of $name")
    }
}

/**
 * A task's subtasks, shown under it: tick one off (it gets the focus time since the last one was ticked, when a
 * session of the task is running or just ended), see the time spent on each, and start a session for one.
 * Open by default; "2 of 5 subtasks" folds them away.
 */
@Composable
fun SubtaskChecklist(vm: AppViewModel, subs: List<Subtask>, startPadding: Int = 52, onStart: ((Subtask) -> Unit)? = null) {
    if (subs.isEmpty()) return
    val key = subs.first().taskId
    var open by androidx.compose.runtime.saveable.rememberSaveable(key) { mutableStateOf(!vm.isSubtasksFolded(key)) }
    val times by vm.subtaskTimes.collectAsState()
    Column(Modifier.padding(start = startPadding.dp, end = 8.dp)) {
        Row(Modifier.clickable { open = !open; vm.setSubtasksFolded(key, !open) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${subs.count { it.done }} of ${subs.size} subtasks", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary)
            Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, if (open) "Hide subtasks" else "Show subtasks",
                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        }
        Folding(open) { subs.forEach { s ->
            Row(Modifier.fillMaxWidth().clickable { vm.run { vm.repo.updateSubtask(s.id, done = !s.done) } }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(s.done, { vm.run { vm.repo.updateSubtask(s.id, done = it) } }, Modifier.size(36.dp))
                Text(s.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                    textDecoration = if (s.done) TextDecoration.LineThrough else null,
                    color = if (s.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                val ms = s.spentMs + (times[s.id] ?: 0L)
                if (ms >= 60_000) Text(formatDuration(ms), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (onStart != null && !s.done) IconButton(onClick = { onStart(s) }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Outlined.PlayArrow, "Start a session for ${s.title}", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                }
            }
        } }
    }
}

/** Top bar shown while tasks are selected with a long press. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskSelectionBar(count: Int, onClose: () -> Unit, onMove: () -> Unit, onDone: () -> Unit, onDelete: () -> Unit, onStar: (() -> Unit)? = null) {
    TopAppBar(
        title = { Text("$count selected") },
        navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "End selection") } },
        actions = {
            if (onStar != null) IconButton(onClick = onStar) { Icon(Icons.Outlined.StarOutline, "Star or unstar") }
            IconButton(onClick = onMove) { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, "Move to another habit") }
            IconButton(onClick = onDone) { Icon(Icons.Outlined.DoneAll, "Mark done") }
            IconButton(onClick = onDelete) { Icon(Icons.Outlined.DeleteOutline, "Delete") }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    )
}

/** Moves the selected tasks, with their notes and cards, to another habit of the project. */
@Composable
fun MoveTasksDialog(vm: AppViewModel, ids: Set<String>, onDone: () -> Unit, onDismiss: () -> Unit) {
    val habits = remember { mutableStateOf<List<Pair<Habit, String>>>(emptyList()) }
    androidx.compose.runtime.LaunchedEffect(ids) {
        val first = ids.firstOrNull()?.let { vm.repo.dao.task(it) } ?: return@LaunchedEffect
        habits.value = vm.repo.dao.phases(first.projectId).flatMap { ph ->
            vm.repo.dao.habits(ph.id).filter { !Repository.isReviewHabit(it.id) }.map { it to ph.name }
        }
    }
    var pick by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move ${ids.size} task" + if (ids.size == 1) "" else "s") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Their notes and flashcards move with them.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                habits.value.forEach { (h, phase) ->
                    Row(Modifier.fillMaxWidth().clickable { pick = h.id }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(pick == h.id, { pick = h.id })
                        Icon(habitIcon(h.icon), null, tint = h.color.asColor())
                        HGap(8)
                        Column {
                            Text(h.name)
                            if (phase.isNotBlank()) Text(phase, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = pick != null, onClick = {
                val target = pick!!
                vm.run { vm.repo.moveTasks(ids.toList(), target); vm.toast("Moved") }
                onDone()
            }) { Text("Move") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
