package app.focusproject.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.data.Habit
import app.focusproject.data.Phase
import app.focusproject.data.PhaseStatus
import app.focusproject.data.TaskItem
import app.focusproject.data.TaskStatus
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ColorPicker
import app.focusproject.ui.EmptyState
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.HabitPalette
import app.focusproject.ui.IconPicker
import app.focusproject.ui.NumberField
import app.focusproject.ui.Routes
import app.focusproject.ui.asColor
import app.focusproject.ui.habitIcon

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanScreen(vm: AppViewModel, nav: NavHostController) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val phases by vm.phases.collectAsStateWithLifecycle()
    val phase by vm.selectedPhase.collectAsStateWithLifecycle()
    val habits by vm.habits.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()

    var editHabit by remember { mutableStateOf<Habit?>(null) }
    var newHabit by remember { mutableStateOf(false) }
    var editTask by remember { mutableStateOf<TaskItem?>(null) }
    var newTaskFor by remember { mutableStateOf<Habit?>(null) }
    var editPhase by remember { mutableStateOf<Phase?>(null) }
    var newPhase by remember { mutableStateOf(false) }
    var phaseMenu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Plan") },
                actions = {
                    if (phase != null) Box {
                        IconButton(onClick = { phaseMenu = true }) { Icon(Icons.Outlined.MoreVert, "Phase options") }
                        DropdownMenu(phaseMenu, { phaseMenu = false }) {
                            DropdownMenuItem(text = { Text("Edit phase") }, onClick = { phaseMenu = false; editPhase = phase })
                            if (phase!!.status != PhaseStatus.DONE)
                                DropdownMenuItem(text = { Text("Mark phase done") }, onClick = { phaseMenu = false; vm.run { vm.repo.setPhaseStatus(phase!!.id, PhaseStatus.DONE) } })
                            else
                                DropdownMenuItem(text = { Text("Reopen phase") }, onClick = { phaseMenu = false; vm.run { vm.repo.setPhaseStatus(phase!!.id, PhaseStatus.ACTIVE) } })
                            DropdownMenuItem(text = { Text("Delete phase") }, onClick = {
                                phaseMenu = false
                                val ph = phase!!
                                confirmDelete = "Delete ${ph.name}? Its habits and tasks are hidden. Logged sessions are kept." to { vm.run { vm.repo.deletePhase(ph.id) } }
                            })
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (phase != null) ExtendedFloatingActionButton(
                onClick = { newHabit = true },
                icon = { Icon(Icons.Outlined.Add, "Add habit") },
                text = { Text("Habit") },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp)) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    phases.forEach { p ->
                        FilterChip(
                            selected = p.id == phase?.id,
                            onClick = { project?.let { pr -> vm.run { vm.repo.selectPhase(pr.id, p.id) } } },
                            label = { Text(p.name + if (p.status == PhaseStatus.DONE) " (done)" else "") },
                        )
                    }
                    FilterChip(selected = false, onClick = { newPhase = true }, label = { Text("New phase") }, leadingIcon = { Icon(Icons.Outlined.Add, null) })
                }
                phase?.goal?.takeIf { it.isNotBlank() }?.let {
                    Text("Goal: $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
                Gap(8)
            }
            if (habits.isEmpty()) item {
                EmptyState(Icons.Outlined.Checklist, "No habits yet", "A habit is a category such as Mathematics. Tasks such as Class 6 go inside it.")
            }
            habits.forEachIndexed { idx, h ->
                item(key = h.id) {
                    HabitCard(
                        h, tasks.filter { it.habitId == h.id }, canStart = running == null,
                        onEdit = { editHabit = h },
                        onMove = { up -> vm.run { vm.repo.moveHabit(h.id, up) } },
                        isFirst = idx == 0, isLast = idx == habits.lastIndex,
                        onDelete = { confirmDelete = "Delete ${h.name} and its tasks? Logged sessions are kept." to { vm.run { vm.repo.deleteHabit(h.id) } } },
                        onAddTask = { newTaskFor = h },
                        onToggle = { t -> vm.run { vm.repo.setTaskStatus(t.id, if (t.status == TaskStatus.DONE) TaskStatus.TODO else TaskStatus.DONE) } },
                        onTask = { editTask = it },
                        onStart = { nav.navigate(Routes.start(it.id)) },
                    )
                }
            }
        }
    }

    if (newHabit || editHabit != null) HabitDialog(editHabit, onDismiss = { newHabit = false; editHabit = null }) { name, color, icon ->
        val e = editHabit
        vm.run { if (e == null) vm.repo.createHabit(phase!!.id, name, color, icon) else vm.repo.updateHabit(e.id, name, color, icon) }
        newHabit = false; editHabit = null
    }
    if (newTaskFor != null || editTask != null) TaskDialog(editTask, habits, newTaskFor ?: habits.firstOrNull { it.id == editTask?.habitId },
        onDismiss = { newTaskFor = null; editTask = null },
        onDelete = editTask?.let { t -> { vm.run { vm.repo.deleteTask(t.id) }; editTask = null } },
    ) { title, notes, est, habitId ->
        val e = editTask
        vm.run { if (e == null) vm.repo.createTask(habitId, title, notes, est) else vm.repo.updateTask(e.id, title, notes, est, habitId) }
        newTaskFor = null; editTask = null
    }
    if (newPhase || editPhase != null) PhaseDialog(editPhase, phases, onDismiss = { newPhase = false; editPhase = null }) { name, goal, copyFrom ->
        val e = editPhase
        vm.run {
            if (e == null) vm.repo.createPhase(project!!.id, name, goal, copyFrom, select = true) else vm.repo.updatePhase(e.id, name, goal)
        }
        newPhase = false; editPhase = null
    }
    confirmDelete?.let { (msg, action) ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { action(); confirmDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun HabitCard(
    h: Habit, tasks: List<TaskItem>, canStart: Boolean, isFirst: Boolean, isLast: Boolean,
    onEdit: () -> Unit, onMove: (Boolean) -> Unit, onDelete: () -> Unit, onAddTask: () -> Unit,
    onToggle: (TaskItem) -> Unit, onTask: (TaskItem) -> Unit, onStart: (TaskItem) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(habitIcon(h.icon), null, tint = h.color.asColor())
                HGap(12)
                Text(h.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text("${tasks.count { it.status == TaskStatus.DONE }}/${tasks.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Habit options") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("Edit habit") }, onClick = { menu = false; onEdit() })
                        if (!isFirst) DropdownMenuItem(text = { Text("Move up") }, onClick = { menu = false; onMove(true) })
                        if (!isLast) DropdownMenuItem(text = { Text("Move down") }, onClick = { menu = false; onMove(false) })
                        DropdownMenuItem(text = { Text("Delete habit") }, onClick = { menu = false; onDelete() })
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            tasks.forEach { t ->
                val done = t.status == TaskStatus.DONE
                Row(Modifier.fillMaxWidth().clickable { onTask(t) }.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = done, onCheckedChange = { onToggle(t) })
                    Column(Modifier.weight(1f)) {
                        Text(t.title, style = MaterialTheme.typography.bodyLarge,
                            textDecoration = if (done) TextDecoration.LineThrough else null,
                            color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                        t.estimateMinutes?.let { Text("Estimate ${it} min", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    if (!done && canStart) IconButton(onClick = { onStart(t) }) { Icon(Icons.Outlined.PlayArrow, "Start timer", tint = h.color.asColor()) }
                }
            }
            TextButton(onClick = onAddTask, modifier = Modifier.padding(start = 8.dp)) {
                Icon(Icons.Outlined.Add, null); HGap(4); Text("Add task")
            }
        }
    }
}

@Composable
fun HabitDialog(existing: Habit?, onDismiss: () -> Unit, onSave: (String, Long, String) -> Unit) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var color by remember { mutableStateOf(existing?.color ?: HabitPalette.random().second) }
    var icon by remember { mutableStateOf(existing?.icon ?: "book") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New habit" else "Edit habit") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text("Name, for example Mathematics") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Gap(16)
                Text("Colour (also used on Google Calendar)", style = MaterialTheme.typography.labelLarge)
                Gap()
                ColorPicker(color) { color = it }
                Gap(16)
                Text("Icon", style = MaterialTheme.typography.labelLarge)
                IconPicker(icon, color.asColor()) { icon = it }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name, color, icon) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun TaskDialog(
    existing: TaskItem?, habits: List<Habit>, initialHabit: Habit?, onDismiss: () -> Unit, onDelete: (() -> Unit)?,
    onSave: (String, String, Int?, String) -> Unit,
) {
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var est by remember { mutableStateOf(existing?.estimateMinutes) }
    var habitId by remember { mutableStateOf(initialHabit?.id ?: habits.firstOrNull()?.id) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New task" else "Edit task") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(title, { title = it }, label = { Text("Task, for example Class 6") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Gap()
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                Gap()
                NumberField("Estimate in minutes (optional)", est, { est = it }, Modifier.fillMaxWidth())
                Gap(12)
                Text("Habit", style = MaterialTheme.typography.labelLarge)
                habits.forEach { h ->
                    Row(Modifier.fillMaxWidth().clickable { habitId = h.id }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.RadioButton(selected = habitId == h.id, onClick = { habitId = h.id })
                        Icon(habitIcon(h.icon), null, tint = h.color.asColor())
                        HGap(8)
                        Text(h.name)
                    }
                }
                if (onDelete != null) {
                    Gap()
                    TextButton(onClick = onDelete) { Text("Delete task", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = { TextButton(enabled = title.isNotBlank() && habitId != null, onClick = { onSave(title, notes, est, habitId!!) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun PhaseDialog(existing: Phase?, phases: List<Phase>, onDismiss: () -> Unit, onSave: (String, String, String?) -> Unit) {
    var name by remember { mutableStateOf(existing?.name ?: "Phase ${phases.size + 1}") }
    var goal by remember { mutableStateOf(existing?.goal ?: "") }
    val previous = phases.lastOrNull()
    var copy by remember { mutableStateOf(existing == null && previous != null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New phase" else "Edit phase") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Gap()
                OutlinedTextField(goal, { goal = it }, label = { Text("Goal of this phase (optional)") }, modifier = Modifier.fillMaxWidth())
                if (existing == null && previous != null) {
                    Gap(12)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Copy habits from ${previous.name}", Modifier.weight(1f))
                        Switch(copy, { copy = it })
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name, goal, if (copy) previous?.id else null) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
