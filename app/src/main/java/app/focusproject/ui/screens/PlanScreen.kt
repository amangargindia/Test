package app.focusproject.ui.screens

import app.focusproject.ui.ConfirmDelete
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
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import app.focusproject.data.DependencyCriteria
import app.focusproject.data.Repository
import app.focusproject.data.TaskDependency
import app.focusproject.data.TaskTime
import app.focusproject.data.Unlocks
import app.focusproject.ui.formatDuration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.FlowRow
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
import app.focusproject.data.PhaseUnlocks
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
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Spacer
import app.focusproject.ui.NotesButton
import app.focusproject.ui.CardsButton
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.HorizontalDivider

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanScreen(vm: AppViewModel, nav: NavHostController) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val phases by vm.phases.collectAsStateWithLifecycle()
    val phase by vm.selectedPhase.collectAsStateWithLifecycle()
    val habits by vm.habits.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    val times by vm.taskTimes.collectAsStateWithLifecycle()
    val locks by vm.locks.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val noteCounts by vm.noteCounts.collectAsStateWithLifecycle()
    val cardCounts by vm.cardCounts.collectAsStateWithLifecycle()
    var seriesFor by remember { mutableStateOf<Habit?>(null) }
    var rewardSpot by remember { mutableStateOf<RewardSpot?>(null) }

    var editHabit by remember { mutableStateOf<Habit?>(null) }
    var exportHabit by remember { mutableStateOf<Habit?>(null) }
    var newHabit by remember { mutableStateOf(false) }
    var editTask by remember { mutableStateOf<TaskItem?>(null) }
    var newTaskFor by remember { mutableStateOf<Habit?>(null) }
    var editPhase by remember { mutableStateOf<Phase?>(null) }
    var newPhase by remember { mutableStateOf(false) }
    var phaseMenu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val collapsed by vm.collapsedHabits.collectAsStateWithLifecycle()
    val subtasks by vm.subtasks.collectAsStateWithLifecycle()
    // Long press a task to start selecting; taps then add or remove tasks until the bar is closed.
    var selected by remember { mutableStateOf(setOf<String>()) }
    var moving by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }
    val select: (TaskItem) -> Unit = { t -> selected = if (t.id in selected) selected - t.id else selected + t.id }

    Scaffold(
        topBar = {
            if (selected.isNotEmpty()) app.focusproject.ui.TaskSelectionBar(selected.size,
                onClose = { selected = emptySet() },
                onMove = { moving = true },
                onDone = { val ids = selected.toList(); selected = emptySet(); vm.run { vm.repo.setTasksDone(ids, true) } },
                onDelete = {
                    val ids = selected.toList()
                    confirmDelete = "Delete ${ids.size} task${if (ids.size == 1) "" else "s"}? Logged sessions are kept, and the recycle bin can bring them back." to {
                        selected = emptySet(); vm.run { vm.repo.deleteTasks(ids) }
                    }
                },
            ) else TopAppBar(
                title = { Text("Plan") },
                actions = {
                    IconButton(onClick = { nav.navigate(Routes.CALENDAR) }) { Icon(Icons.Outlined.CalendarMonth, "Calendar") }
                    IconButton(onClick = { nav.navigate(Routes.ROADMAP) }) { Icon(Icons.Outlined.AccountTree, "Roadmap") }
                    if (phase != null) Box {
                        IconButton(onClick = { phaseMenu = true }) { Icon(Icons.Outlined.MoreVert, "Phase options") }
                        DropdownMenu(phaseMenu, { phaseMenu = false }) {
                            DropdownMenuItem(text = { Text("Edit phase") }, onClick = { phaseMenu = false; editPhase = phase })
                            DropdownMenuItem(text = { Text("Reward for finishing this phase") }, onClick = { phaseMenu = false; rewardSpot = RewardSpot(app.focusproject.data.RewardTarget.PHASE, phase!!.id, phase!!.name) })
                            project?.let { p -> DropdownMenuItem(text = { Text("Reward for finishing the project") }, onClick = { phaseMenu = false; rewardSpot = RewardSpot(app.focusproject.data.RewardTarget.PROJECT, p.id, p.name) }) }
                            if (phase!!.status != PhaseStatus.DONE)
                                DropdownMenuItem(text = { Text("Mark phase done") }, onClick = { phaseMenu = false; vm.run {
                                    val opened = vm.repo.setPhaseStatus(phase!!.id, PhaseStatus.DONE)
                                    if (opened.isNotEmpty()) vm.toast("Unlocked: " + opened.joinToString(", ") { it.name })
                                } })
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
                            label = { Text(p.name + when { p.status == PhaseStatus.DONE -> " (done)"; PhaseUnlocks.isLocked(p, phases) -> " (locked)"; else -> "" }) },
                        )
                    }
                    FilterChip(selected = false, onClick = { newPhase = true }, label = { Text("New phase") }, leadingIcon = { Icon(Icons.Outlined.Add, null) })
                }
                phase?.let { ph -> PhaseUnlocks.waitingOn(ph, phases).takeIf { ph.status != PhaseStatus.DONE && it.isNotEmpty() } }?.let { w ->
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Lock, null)
                            HGap(8)
                            Text("Locked. Opens when ${w.joinToString(" and ") { it.name }} ${if (w.size == 1) "is" else "are"} done. You can still plan it.",
                                style = MaterialTheme.typography.bodyMedium)
                        }
                    }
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
                        h, tasks.filter { it.habitId == h.id }, times, locks, taskById, noteCounts, cardCounts,
                        runningTaskId = running?.taskId, canStart = running == null && selected.isEmpty(),
                        vm = vm, subtasks = subtasks, selected = selected, onSelect = select,
                        collapsed = h.id in collapsed, onCollapse = { vm.toggleCollapsed(h.id) },
                        onEdit = { editHabit = h },
                        onReward = { rewardSpot = RewardSpot(app.focusproject.data.RewardTarget.HABIT, h.id, h.name) },
                        onMove = { up -> vm.run { vm.repo.moveHabit(h.id, up) } },
                        isFirst = idx == 0, isLast = idx == habits.lastIndex,
                        onDelete = { confirmDelete = "Delete ${h.name} and its tasks? Logged sessions are kept." to { vm.run { vm.repo.deleteHabit(h.id) } } },
                        onAddTask = { newTaskFor = h },
                        onAddSeries = { seriesFor = h },
                        onToggle = { t -> vm.toggleTask(t) },
                        onTask = { if (selected.isNotEmpty()) select(it) else editTask = it },
                        onStart = { nav.navigate(Routes.start(it.id)) },
                        onHabitBook = { nav.navigate(Routes.habit(h.id)) },
                        onExport = { exportHabit = h },
                        onNotes = { nav.navigate(Routes.task(it.id, "notes")) },
                        onCards = { nav.navigate(Routes.task(it.id, "cards")) },
                    )
                }
            }
        }
    }

    if (moving) app.focusproject.ui.MoveTasksDialog(vm, selected, onDone = { moving = false; selected = emptySet() }, onDismiss = { moving = false })
    exportHabit?.let { h -> HabitExportDialog(vm, h, project?.name, phases.firstOrNull { it.id == h.phaseId }?.name) { exportHabit = null } }
        if (newHabit || editHabit != null) HabitDialog(editHabit, onDismiss = { newHabit = false; editHabit = null }) { name, color, icon ->
        val e = editHabit
        vm.run { if (e == null) vm.repo.createHabit(phase!!.id, name, color, icon) else vm.repo.updateHabit(e.id, name, color, icon) }
        newHabit = false; editHabit = null
    }
    rewardSpot?.let { RewardDialog(vm, it) { rewardSpot = null } }
    if (newTaskFor != null || editTask != null) {
        TaskEditDialog(vm, project?.id, habits, editTask, newTaskFor) { newTaskFor = null; editTask = null }
    }
    seriesFor?.let { h ->
        SeriesDialog(h, tasks.filter { it.habitId == h.id }.maxByOrNull { it.sortOrder }, onDismiss = { seriesFor = null }) { pattern, from, to, chain, criteria, minutes, est, after ->
            vm.run {
                val made = vm.repo.createTaskSeries(h.id, pattern, from, to, chain, criteria, minutes, est, after)
                vm.toast("Added ${made.size} tasks")
            }
            seriesFor = null
        }
    }
    if (newPhase || editPhase != null) PhaseDialog(editPhase, phases, onDismiss = { newPhase = false; editPhase = null }) { name, goal, copyFrom, after ->
        val e = editPhase
        vm.run {
            if (e == null) vm.repo.createPhase(project!!.id, name, goal, copyFrom, select = after.isEmpty(), unlockAfter = after)
            else vm.repo.updatePhase(e.id, name, goal, after)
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
    h: Habit, tasks: List<TaskItem>, times: Map<String, TaskTime>, locks: Map<String, Unlocks.Lock>, taskById: Map<String, TaskItem>,
    noteCounts: Map<String, Int>, cardCounts: Map<String, Int>, runningTaskId: String?, canStart: Boolean, isFirst: Boolean, isLast: Boolean,
    onEdit: () -> Unit, onReward: () -> Unit, onMove: (Boolean) -> Unit, onDelete: () -> Unit, onAddTask: () -> Unit, onAddSeries: () -> Unit,
    onToggle: (TaskItem) -> Unit, onTask: (TaskItem) -> Unit, onStart: (TaskItem) -> Unit, onNotes: (TaskItem) -> Unit, onCards: (TaskItem) -> Unit,
    onHabitBook: () -> Unit = {},
    onExport: () -> Unit = {},
    vm: AppViewModel? = null, subtasks: Map<String, List<app.focusproject.data.Subtask>> = emptyMap(),
    selected: Set<String> = emptySet(), onSelect: (TaskItem) -> Unit = {},
    collapsed: Boolean = false, onCollapse: () -> Unit = {},
) {
    var menu by remember { mutableStateOf(false) }
    var showLocked by rememberSaveable(h.id) { mutableStateOf(false) }
    var showDone by rememberSaveable(h.id + "d") { mutableStateOf(false) }
    val done = tasks.filter { it.status == TaskStatus.DONE }.sortedByDescending { it.completedAt ?: 0 }
    val locked = tasks.filter { it.status != TaskStatus.DONE && it.id in locks }
    val open = tasks.filter { it.status != TaskStatus.DONE && it.id !in locks }
    // The "Reviewing flashcards" habit has no tasks: its time is the flashcard study recorded on it.
    val reviewHabit = app.focusproject.data.Repository.isReviewHabit(h.id)
    val reviewTime = times[app.focusproject.data.Repository.reviewTaskId(h.id)]
    val total = tasks.sumOf { times[it.id]?.focusMs ?: 0 } + (reviewTime?.focusMs ?: 0)
    val color = h.color.asColor()

    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(habitIcon(h.icon), null, tint = color)
                HGap(12)
                Column(Modifier.weight(1f)) {
                    Text(h.name, style = MaterialTheme.typography.titleMedium)
                    Text(if (reviewHabit) "${formatDuration(total)} total  ·  ${reviewTime?.sessions ?: 0} study sessions"
                        else "${formatDuration(total)} total  ·  ${done.size} of ${tasks.size} done",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onHabitBook) { Icon(Icons.AutoMirrored.Outlined.MenuBook, "Notes and cards of ${h.name}") }
                app.focusproject.ui.CollapseButton(collapsed, h.name, onCollapse)
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Habit options") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("Notes and flashcards") }, onClick = { menu = false; onHabitBook() })
                        DropdownMenuItem(text = { Text("Export as text or PDF") }, onClick = { menu = false; onExport() })
                        DropdownMenuItem(text = { Text("Edit habit") }, onClick = { menu = false; onEdit() })
                        DropdownMenuItem(text = { Text("Reward for finishing it") }, onClick = { menu = false; onReward() })
                        DropdownMenuItem(text = { Text("Add a numbered series") }, onClick = { menu = false; onAddSeries() })
                        if (!isFirst) DropdownMenuItem(text = { Text("Move up") }, onClick = { menu = false; onMove(true) })
                        if (!isLast) DropdownMenuItem(text = { Text("Move down") }, onClick = { menu = false; onMove(false) })
                        // Every project keeps its flashcard review habit, so it cannot be deleted.
                        if (!reviewHabit) DropdownMenuItem(text = { Text("Delete habit") }, onClick = { menu = false; onDelete() })
                    }
                }
            }
            if (collapsed) return@Column
            if (tasks.isNotEmpty()) LinearProgressIndicator(
                progress = { done.size / tasks.size.toFloat() }, color = color,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            open.forEachIndexed { i, t ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 52.dp, end = 16.dp))
                TaskRow(t, times[t.id], noteCounts[t.id] ?: 0, cardCounts[t.id] ?: 0, color, running = t.id == runningTaskId, canStart = canStart,
                    onToggle = { onToggle(t) }, onClick = { onTask(t) }, onStart = { onStart(t) }, onNotes = { onNotes(t) }, onCards = { onCards(t) },
                    selected = t.id in selected, onLongClick = { onSelect(t) })
                if (vm != null) app.focusproject.ui.SubtaskChecklist(vm, subtasks[t.id].orEmpty())
            }
            if (open.isEmpty() && tasks.isNotEmpty() && locked.isEmpty()) Text("Every task here is done.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp, 8.dp))

            if (locked.isNotEmpty()) {
                SectionToggle(Icons.Outlined.Lock, "Up next (${locked.size})", showLocked) { showLocked = !showLocked }
                if (showLocked) locked.forEach { t ->
                    val waiting = locks[t.id]!!.waitingOn.joinToString("; ") { d ->
                        "${taskById[d.dependsOnTaskId]?.title ?: "a task"} ${DependencyCriteria.label(d.criteria, d.minutes)}"
                    }
                    Row(Modifier.fillMaxWidth().clickable { onTask(t) }.padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        HGap(16)
                        Column(Modifier.weight(1f)) {
                            Text(t.title, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Unlocks when $waiting", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        NotesButton(noteCounts[t.id] ?: 0) { onNotes(t) }
                        CardsButton(cardCounts[t.id] ?: 0) { onCards(t) }
                        Spacer(Modifier.size(48.dp))
                    }
                }
            }
            if (done.isNotEmpty()) {
                SectionToggle(Icons.Outlined.TaskAlt, "Completed (${done.size})", showDone) { showDone = !showDone }
                if (showDone) done.forEachIndexed { i, t ->
                    if (i > 0) HorizontalDivider(Modifier.padding(start = 52.dp, end = 16.dp))
                    TaskRow(t, times[t.id], noteCounts[t.id] ?: 0, cardCounts[t.id] ?: 0, color, running = false, canStart = false,
                        onToggle = { onToggle(t) }, onClick = { onTask(t) }, onStart = {}, onNotes = { onNotes(t) }, onCards = { onCards(t) },
                        selected = t.id in selected, onLongClick = { onSelect(t) })
                }
            }
            Row(Modifier.padding(start = 8.dp)) {
                TextButton(onClick = onAddTask) { Icon(Icons.Outlined.Add, null); HGap(4); Text("Add task") }
                TextButton(onClick = onAddSeries) { Icon(Icons.Outlined.PlaylistAdd, null); HGap(4); Text("Add series") }
            }
        }
    }
}

@Composable
private fun SectionToggle(icon: ImageVector, label: String, open: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        HGap(12)
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, if (open) "Collapse" else "Expand", tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TaskRow(
    t: TaskItem, time: TaskTime?, notes: Int, cards: Int, color: Color, running: Boolean, canStart: Boolean,
    onToggle: () -> Unit, onClick: () -> Unit, onStart: () -> Unit, onNotes: () -> Unit, onCards: () -> Unit,
    selected: Boolean = false, onLongClick: () -> Unit = {},
) {
    val done = t.status == TaskStatus.DONE
    Row(Modifier.fillMaxWidth()
        .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Select")
        .padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = done, onCheckedChange = { onToggle() })
        Column(Modifier.weight(1f)) {
            Text(t.title, style = MaterialTheme.typography.bodyLarge,
                textDecoration = if (done) TextDecoration.LineThrough else null,
                color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            val parts = buildList {
                val ms = time?.focusMs ?: 0
                if (ms > 0) add(formatDuration(ms) + if (t.estimateMinutes != null) " of ${t.estimateMinutes}m" else "")
                else t.estimateMinutes?.let { add("Estimate ${it}m") }
                time?.sessions?.takeIf { it > 0 }?.let { add("$it session" + if (it == 1) "" else "s") }
                if (running) add("Running now")
                if (!done) t.dueDate?.let { d ->
                    val days = dueInDays(d)
                    add(when { days < 0 -> "Overdue, was due ${formatDueDate(d)}"; else -> "Due ${formatDueDate(d)}" })
                }
            }
            val overdue = !done && t.dueDate?.let { dueInDays(it) < 0 } == true
            if (parts.isNotEmpty()) Text(parts.joinToString("  ·  "), style = MaterialTheme.typography.labelSmall,
                color = when { overdue -> MaterialTheme.colorScheme.error; running -> color; else -> MaterialTheme.colorScheme.onSurfaceVariant })
        }
        // Fixed slots on the right, so the buttons line up from row to row whatever the title's length.
        NotesButton(notes, onNotes)
        CardsButton(cards, onCards)
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            if (!done && canStart) IconButton(onClick = onStart) { Icon(Icons.Outlined.PlayArrow, "Start timer", tint = color) }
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

/**
 * Loads what a task dialog needs (dependencies, reward), shows it, and saves everything. Used by
 * Plan and Roadmap. [presetDeps] pre-fills dependencies of a new task.
 */
@Composable
fun TaskEditDialog(
    vm: app.focusproject.ui.AppViewModel, projectId: String?, habits: List<Habit>, existing: TaskItem?, newFor: Habit?,
    presetDeps: List<Repository.DepSpec> = emptyList(), initialTitle: String = "", initialNotes: String = "",
    onCreated: (String) -> Unit = {}, onClose: () -> Unit,
) {
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    var loaded by remember(existing?.id) { mutableStateOf<Pair<List<TaskDependency>, String>?>(if (existing == null) emptyList<TaskDependency>() to "" else null) }
    LaunchedEffect(existing?.id) {
        if (existing != null) loaded = vm.repo.dao.dependenciesOf(existing.id) to
            (vm.repo.dao.rewardFor(app.focusproject.data.RewardTarget.TASK, existing.id)?.text ?: "")
    }
    val subs = remember(existing?.id) { androidx.compose.runtime.mutableStateListOf<SubDraft>() }
    var subs0 by remember(existing?.id) { mutableStateOf<List<app.focusproject.data.Subtask>?>(if (existing == null) emptyList() else null) }
    LaunchedEffect(existing?.id) {
        if (existing != null) vm.repo.dao.subtasksOf(existing.id).also { l -> subs0 = l; subs.clear(); subs.addAll(l.map { SubDraft(it.id, it.title, it.done) }) }
    }
    val (deps0, reward0) = loaded ?: return
    val before = subs0 ?: return
    TaskDialog(existing, habits, newFor ?: habits.firstOrNull { it.id == existing?.habitId },
        subtasks = subs, initialTitle = initialTitle, initialNotes = initialNotes,
        candidates = taskById.values.filter { it.deletedAt == null && it.projectId == projectId }.sortedBy { it.sortOrder },
        existingDeps = deps0, presetDeps = presetDeps, existingReward = reward0,
        onDismiss = onClose,
        onDelete = existing?.let { t -> { vm.run { vm.repo.deleteTask(t.id) }; onClose() } },
    ) { title, notes, est, habitId, deps, due, reward ->
        vm.run {
            val id = if (existing == null) vm.repo.createTask(habitId, title, notes, est, deps).id.also(onCreated)
            else { vm.repo.updateTask(existing.id, title, notes, est, habitId); vm.repo.setTaskDependencies(existing.id, deps); existing.id }
            if (due != existing?.dueDate) vm.repo.setTaskDue(id, due)
            if (reward.trim() != reward0) vm.repo.setReward(app.focusproject.data.RewardTarget.TASK, id, reward)
            saveSubtasks(vm, id, before, subs.toList())
        }
        onClose()
    }
}

/** A subtask as edited in the task dialog; [id] is null until it is saved. */
data class SubDraft(val id: String?, val title: String, val done: Boolean = false)

/** Writes the dialog's subtask list: new ones are added, changed ones updated, removed ones deleted, order kept. */
suspend fun saveSubtasks(vm: app.focusproject.ui.AppViewModel, taskId: String, before: List<app.focusproject.data.Subtask>, after: List<SubDraft>) {
    val keep = after.mapNotNull { it.id }.toSet()
    before.filter { it.id !in keep }.forEach { vm.repo.deleteSubtask(it.id) }
    val old = before.associateBy { it.id }
    after.filter { it.title.isNotBlank() }.forEachIndexed { i, d ->
        val o = d.id?.let { old[it] }
        val id = if (o == null) vm.repo.addSubtask(taskId, d.title).id else o.id
        if (o == null && d.done) vm.repo.updateSubtask(id, done = true)
        if (o != null && (o.title != d.title.trim() || o.done != d.done)) vm.repo.updateSubtask(id, d.title, d.done)
        if (o == null || o.sortOrder != i) vm.repo.dao.subtask(id)?.let { vm.repo.dao.upsertSubtask(it.copy(sortOrder = i)) }
    }
}

/** Checklist editor inside the task dialog. */
@Composable
private fun SubtaskEditor(subs: androidx.compose.runtime.snapshots.SnapshotStateList<SubDraft>) {
    Text("Subtasks", style = MaterialTheme.typography.labelLarge)
    subs.forEachIndexed { i, d ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(d.done, { subs[i] = d.copy(done = it) })
            OutlinedTextField(d.title, { subs[i] = d.copy(title = it) }, singleLine = true, modifier = Modifier.weight(1f),
                placeholder = { Text("Subtask") })
            if (i > 0) IconButton(onClick = { subs.removeAt(i); subs.add(i - 1, d) }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Outlined.ExpandLess, "Move up")
            }
            IconButton(onClick = { subs.removeAt(i) }, modifier = Modifier.size(36.dp)) { Icon(Icons.Outlined.Close, "Remove subtask") }
        }
    }
    var draft by remember { mutableStateOf("") }
    OutlinedTextField(draft, { draft = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        label = { Text("Add a subtask") },
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { if (draft.isNotBlank()) { subs.add(SubDraft(null, draft.trim())); draft = "" } }),
        trailingIcon = { IconButton(enabled = draft.isNotBlank(), onClick = { subs.add(SubDraft(null, draft.trim())); draft = "" }) { Icon(Icons.Outlined.Add, "Add subtask") } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskDialog(
    existing: TaskItem?, habits: List<Habit>, initialHabit: Habit?, candidates: List<TaskItem>, existingDeps: List<TaskDependency>,
    onDismiss: () -> Unit, onDelete: (() -> Unit)?,
    presetDeps: List<Repository.DepSpec> = emptyList(), existingReward: String = "",
    subtasks: androidx.compose.runtime.snapshots.SnapshotStateList<SubDraft>? = null,
    initialTitle: String = "", initialNotes: String = "",
    onSave: (String, String, Int?, String, List<Repository.DepSpec>, Long?, String) -> Unit,
) {
    var due by remember { mutableStateOf(existing?.dueDate) }
    var reward by remember { mutableStateOf(existingReward) }
    var pickDue by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf(existing?.title ?: initialTitle) }
    var notes by remember { mutableStateOf(existing?.notes ?: initialNotes) }
    var est by remember { mutableStateOf(existing?.estimateMinutes) }
    var habitId by remember { mutableStateOf(initialHabit?.id ?: habits.firstOrNull()?.id) }
    var deps by remember(existingDeps) { mutableStateOf(existingDeps.map { Repository.DepSpec(it.dependsOnTaskId, it.criteria, it.minutes) } + presetDeps) }
    var picking by remember { mutableStateOf(false) }
    val others = candidates.filter { it.id != existing?.id }
    val byId = candidates.associateBy { it.id }
    // The usual case: the newest task of the habit, for example Chapter 1 when adding Chapter 2.
    val suggestion = if (existing == null) others.filter { it.habitId == habitId }.maxByOrNull { it.sortOrder } else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New task" else "Edit task") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(title, { title = it }, label = { Text("Task, for example Chapter 2") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Gap()
                OutlinedTextField(notes, { notes = it }, label = { Text("Short description (optional)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                Gap()
                if (subtasks != null) { SubtaskEditor(subtasks); Gap() }
                NumberField("Estimate in minutes (optional)", est, { est = it }, Modifier.fillMaxWidth())
                Gap()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AssistChip(onClick = { pickDue = true }, label = { Text(due?.let { "Due ${formatDueDate(it)}" } ?: "Add due date") },
                        leadingIcon = { Icon(Icons.Outlined.Event, null, Modifier.size(18.dp)) })
                    if (due != null) IconButton(onClick = { due = null }) { Icon(Icons.Outlined.Close, "Remove due date") }
                }
                OutlinedTextField(reward, { reward = it }, label = { Text("Reward for finishing it (optional)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), leadingIcon = { Icon(Icons.Outlined.EmojiEvents, null) })
                Gap(12)
                Text("Habit", style = MaterialTheme.typography.labelLarge)
                habits.forEach { h ->
                    Row(Modifier.fillMaxWidth().clickable { habitId = h.id }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = habitId == h.id, onClick = { habitId = h.id })
                        Icon(habitIcon(h.icon), null, tint = h.color.asColor())
                        HGap(8)
                        Text(h.name)
                    }
                }
                Gap(12)
                Text("Depends on", style = MaterialTheme.typography.labelLarge)
                Text("The task stays under Up next until every condition is met.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                deps.forEachIndexed { i, d ->
                    DependencyEditor(byId[d.dependsOnTaskId]?.title ?: "Missing task", d,
                        onChange = { nd -> deps = deps.toMutableList().also { it[i] = nd } },
                        onRemove = { deps = deps.filterIndexed { j, _ -> j != i } })
                }
                if (suggestion != null && deps.none { it.dependsOnTaskId == suggestion.id }) {
                    AssistChip(onClick = { deps = deps + Repository.DepSpec(suggestion.id) },
                        label = { Text("Unlock after ${suggestion.title}") }, leadingIcon = { Icon(Icons.Outlined.Lock, null, Modifier.size(18.dp)) })
                }
                TextButton(onClick = { picking = true }, enabled = others.isNotEmpty()) { Icon(Icons.Outlined.Add, null); HGap(4); Text("Add dependency") }
                if (onDelete != null) {
                    Gap()
                    var confirm by remember { mutableStateOf(false) }
                    TextButton(onClick = { confirm = true }) { Text("Delete task", color = MaterialTheme.colorScheme.error) }
                    if (confirm) ConfirmDelete("this task", existing?.title, onDismiss = { confirm = false }) { onDelete() }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && habitId != null && deps.all { it.criteria != DependencyCriteria.TIME_SPENT || (it.minutes ?: 0) > 0 },
                onClick = { onSave(title, notes, est, habitId!!, deps, due, reward) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (pickDue) {
        val state = rememberDatePickerState(initialSelectedDateMillis = (due ?: System.currentTimeMillis()).let { localDayToUtc(it) })
        DatePickerDialog(onDismissRequest = { pickDue = false },
            confirmButton = { TextButton(onClick = { state.selectedDateMillis?.let { due = utcDayToLocal(it) }; pickDue = false }) { Text("Set") } },
            dismissButton = { TextButton(onClick = { pickDue = false }) { Text("Cancel") } }) { DatePicker(state) }
    }
    if (picking) TaskPicker(others.filter { o -> deps.none { it.dependsOnTaskId == o.id } }, habits, onDismiss = { picking = false }) {
        deps = deps + Repository.DepSpec(it.id); picking = false
    }
}

@Composable
private fun DependencyEditor(taskTitle: String, d: Repository.DepSpec, onChange: (Repository.DepSpec) -> Unit, onRemove: () -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(start = 12.dp, end = 4.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(taskTitle, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                IconButton(onClick = onRemove) { Icon(Icons.Outlined.Close, "Remove dependency") }
            }
            Text("Unlocks when it is", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(DependencyCriteria.COMPLETED to "Completed", DependencyCriteria.STARTED to "Started", DependencyCriteria.TIME_SPENT to "Time spent").forEach { (c, l) ->
                    FilterChip(selected = d.criteria == c, onClick = { onChange(d.copy(criteria = c, minutes = if (c == DependencyCriteria.TIME_SPENT) d.minutes ?: 60 else null)) }, label = { Text(l) })
                }
            }
            if (d.criteria == DependencyCriteria.TIME_SPENT)
                NumberField("Minutes of focus on it", d.minutes, { onChange(d.copy(minutes = it)) }, Modifier.fillMaxWidth().padding(end = 8.dp))
        }
    }
}

@Composable
private fun TaskPicker(tasks: List<TaskItem>, habits: List<Habit>, onDismiss: () -> Unit, onPick: (TaskItem) -> Unit) {
    var query by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Depends on which task?") },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, label = { Text("Search") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Gap()
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    val shown = tasks.filter { query.isBlank() || it.title.contains(query, true) }
                    habits.forEach { h ->
                        val list = shown.filter { it.habitId == h.id }.sortedBy { it.sortOrder }
                        if (list.isNotEmpty()) {
                            item { Text(h.name, style = MaterialTheme.typography.labelLarge, color = h.color.asColor(), modifier = Modifier.padding(top = 8.dp)) }
                            items(list.size) { i ->
                                val t = list[i]
                                Text(t.title + if (t.status == TaskStatus.DONE) " (done)" else "",
                                    modifier = Modifier.fillMaxWidth().clickable { onPick(t) }.padding(vertical = 10.dp))
                            }
                        }
                    }
                    val orphan = shown.filter { t -> habits.none { it.id == t.habitId } }
                    if (orphan.isNotEmpty()) {
                        item { Text("Other phases", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp)) }
                        items(orphan.size) { i -> Text(orphan[i].title, modifier = Modifier.fillMaxWidth().clickable { onPick(orphan[i]) }.padding(vertical = 10.dp)) }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Adds "Chapter 1" to "Chapter N" at once, each unlocking after the previous one. */
@Composable
fun SeriesDialog(habit: Habit, lastTask: TaskItem?, onDismiss: () -> Unit, onSave: (String, Int, Int, Boolean, String, Int?, Int?, String?) -> Unit) {
    var pattern by remember { mutableStateOf("Chapter {n}") }
    var from by remember { mutableStateOf<Int?>(1) }
    var to by remember { mutableStateOf<Int?>(10) }
    var chain by remember { mutableStateOf(true) }
    var criteria by remember { mutableStateOf(DependencyCriteria.COMPLETED) }
    var minutes by remember { mutableStateOf<Int?>(60) }
    var est by remember { mutableStateOf<Int?>(null) }
    var afterLast by remember { mutableStateOf(lastTask != null && lastTask.status != TaskStatus.DONE) }
    val f = from ?: 0; val t = to ?: 0
    val preview = if (f <= t && pattern.isNotBlank()) listOf(f, f + 1, t).distinct().filter { it <= t }.map {
        if (pattern.contains("{n}")) pattern.replace("{n}", "$it") else "${pattern.trim()} $it"
    } else emptyList()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a series to ${habit.name}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(pattern, { pattern = it }, label = { Text("Name, {n} is the number") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Gap()
                Row {
                    NumberField("From", from, { from = it }, Modifier.weight(1f)); HGap()
                    NumberField("To", to, { to = it }, Modifier.weight(1f))
                }
                if (preview.isNotEmpty()) Text(preview.joinToString(", ", postfix = if (t - f > 2) " ..." else ""),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                Gap()
                NumberField("Estimate per task in minutes (optional)", est, { est = it }, Modifier.fillMaxWidth())
                Gap(12)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Unlock one after another")
                        Text("Only the next one shows; the rest wait under Up next.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(chain, { chain = it })
                }
                if (chain) {
                    Gap()
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(DependencyCriteria.COMPLETED to "When completed", DependencyCriteria.STARTED to "When started", DependencyCriteria.TIME_SPENT to "After time spent").forEach { (c, l) ->
                            FilterChip(selected = criteria == c, onClick = { criteria = c }, label = { Text(l) })
                        }
                    }
                    if (criteria == DependencyCriteria.TIME_SPENT) NumberField("Minutes of focus", minutes, { minutes = it }, Modifier.fillMaxWidth())
                    if (lastTask != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(afterLast, { afterLast = it })
                        Text("First one waits for ${lastTask.title}")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = pattern.isNotBlank() && from != null && to != null && f <= t && t - f < 500 &&
                (!chain || criteria != DependencyCriteria.TIME_SPENT || (minutes ?: 0) > 0),
                onClick = { onSave(pattern, f, t, chain, criteria, minutes, est, if (chain && afterLast) lastTask?.id else null) }) { Text("Add ${if (t >= f) t - f + 1 else 0}") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PhaseDialog(existing: Phase?, phases: List<Phase>, onDismiss: () -> Unit, onSave: (String, String, String?, List<String>) -> Unit) {
    var name by remember { mutableStateOf(existing?.name ?: "Phase ${phases.size + 1}") }
    var after by remember { mutableStateOf(existing?.let { PhaseUnlocks.prereqs(it) }.orEmpty().toSet()) }
    val others = phases.filter { it.id != existing?.id && it.deletedAt == null }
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
                if (others.isNotEmpty()) {
                    Gap(12)
                    Text("Opens after", style = MaterialTheme.typography.labelLarge)
                    Text("This phase stays locked until the phases you pick are done, then starts by itself.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        others.forEach { o ->
                            val loop = existing != null && o.id !in after && PhaseUnlocks.wouldCycle(existing.id, after + o.id, phases)
                            FilterChip(o.id in after, { after = if (o.id in after) after - o.id else after + o.id }, enabled = !loop,
                                label = { Text(o.name + if (loop) " (would loop)" else "") })
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name, goal, if (copy) previous?.id else null, after.toList()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Due dates are stored as the start of the local day; the date picker works in UTC days. */
fun localDayToUtc(ms: Long): Long = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    .atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
fun utcDayToLocal(ms: Long): Long = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneOffset.UTC).toLocalDate()
    .atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

/** "today", "tomorrow", "Mon 22 Dec", with the year when it is not this year. */
fun formatDueDate(ms: Long): String {
    val d = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    val today = java.time.LocalDate.now()
    return when (d) {
        today -> "today"
        today.plusDays(1) -> "tomorrow"
        today.minusDays(1) -> "yesterday"
        else -> d.format(java.time.format.DateTimeFormatter.ofPattern(if (d.year == today.year) "EEE d MMM" else "d MMM yyyy"))
    }
}

/** Days from today to the due date: negative when overdue. */
fun dueInDays(ms: Long): Long = java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(),
    java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate())


/**
 * A habit with all its tasks and their descriptions: shown as text you can select or copy in one tap,
 * or shared as a PDF (to Files, Drive, a chat...).
 */
@Composable
private fun HabitExportDialog(vm: AppViewModel, habit: Habit, project: String?, phase: String?, onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val doc by androidx.compose.runtime.produceState<app.focusproject.export.HabitExport.Doc?>(null, habit.id) {
        value = vm.repo.dao.tasksOfHabit(habit.id).let { ts ->
            app.focusproject.export.HabitExport.doc(habit.name, project, phase, ts, ts.associate { it.id to vm.repo.dao.subtasksOf(it.id) })
        }
    }
    val text = remember(doc) { doc?.let { app.focusproject.export.HabitExport.text(it) }.orEmpty() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export ${habit.name}") },
        text = {
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(if (doc == null) "Loading..." else text, Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {
            Row {
                TextButton(enabled = doc != null, onClick = {
                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(text))
                    vm.toast("Copied ${doc?.items?.size ?: 0} tasks")
                }) { Text("Copy text") }
                TextButton(enabled = doc != null, onClick = {
                    val d = doc ?: return@TextButton
                    scope.launch {
                        runCatching {
                            val f = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.focusproject.export.HabitExport.pdf(context, d) }
                            val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".exports", f)
                            val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("application/pdf")
                                .putExtra(android.content.Intent.EXTRA_STREAM, uri).putExtra(android.content.Intent.EXTRA_SUBJECT, habit.name)
                                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            context.startActivity(android.content.Intent.createChooser(send, "Share ${habit.name} as PDF"))
                        }.onFailure { vm.toast("The PDF could not be made: ${it.message}") }
                    }
                }) { Text("Share PDF") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
