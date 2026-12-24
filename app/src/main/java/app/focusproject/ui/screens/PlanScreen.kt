package app.focusproject.ui.screens

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.ContentCopy
import app.focusproject.ui.life.Editor
import app.focusproject.ui.life.rememberOpenOf
import androidx.compose.foundation.lazy.items
import app.focusproject.ui.CardPiece
import app.focusproject.ui.rememberTick
import app.focusproject.ui.glide
import app.focusproject.ui.LocalMotion
import app.focusproject.data.unlessCancelled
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AssistChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedCard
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material3.Surface
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import app.focusproject.ui.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import app.focusproject.ui.EmptyState
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.NumberField
import app.focusproject.ui.Routes
import app.focusproject.ui.asColor
import app.focusproject.ui.habitIcon
import kotlinx.coroutines.launch
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.filled.Star
import app.focusproject.ui.TextField
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material3.InputChip
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.foundation.layout.Spacer
import app.focusproject.ui.NotesButton
import app.focusproject.ui.CardsButton
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.HorizontalDivider

/** The plan. [inside] an add-on it is also the Focus page: today on top, and the buttons on the page instead of a bar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanScreen(vm: AppViewModel, nav: NavHostController, inside: Boolean = false) {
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
    var seriesFor by rememberOpenOf<Habit>()
    var rewardSpot by remember { mutableStateOf<RewardSpot?>(null) }

    var editHabit by rememberOpenOf<Habit>()
    var exportHabit by rememberOpenOf<Habit>()
    var newHabit by rememberSaveable { mutableStateOf(false) }
    var editTask by rememberOpenOf<TaskItem>()
    var newTaskFor by rememberOpenOf<Habit>()
    var editPhase by rememberOpenOf<Phase>()
    var newPhase by rememberSaveable { mutableStateOf(false) }
    var phaseMenu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val collapsed by vm.collapsedHabits.collectAsStateWithLifecycle()
    val subtasks by vm.subtasks.collectAsStateWithLifecycle()
    // Long press a task to start selecting; taps then add or remove tasks until the bar is closed.
    var selected by remember { mutableStateOf(setOf<String>()) }
    var moving by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }
    val parts = remember(tasks, locks) { tasks.groupBy { it.habitId }.mapValues { HabitTasks(it.value, locks) } }
    // Whose waiting and finished tasks are shown.
    var openLocked by rememberSaveable { mutableStateOf(listOf<String>()) }; var openDone by rememberSaveable { mutableStateOf(listOf<String>()) }
    val select: (TaskItem) -> Unit = { t -> selected = if (t.id in selected) selected - t.id else selected + t.id }

    val phaseOptions: @Composable () -> Unit = {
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
    }
    Scaffold(
        contentWindowInsets = if (inside) androidx.compose.foundation.layout.WindowInsets(0) else androidx.compose.material3.ScaffoldDefaults.contentWindowInsets,
        topBar = {
            if (selected.isNotEmpty()) app.focusproject.ui.TaskSelectionBar(selected.size, inside = inside,
                onClose = { selected = emptySet() },
                onMove = { moving = true },
                onDone = { val ids = selected.toList(); selected = emptySet(); vm.run { vm.repo.setTasksDone(ids, true) } },
                onStar = {
                    val ids = selected.toList(); selected = emptySet()
                    val star = ids.any { taskById[it]?.starred != true }
                    vm.run { vm.repo.setTasksStarred(ids, star) }
                },
                onDelete = {
                    val ids = selected.toList()
                    confirmDelete = "Delete ${ids.size} task${if (ids.size == 1) "" else "s"}? Logged sessions are kept, and the recycle bin can bring them back." to {
                        selected = emptySet(); vm.run { vm.repo.deleteTasks(ids) }
                    }
                },
            ) else if (!inside) TopAppBar(
                title = { Text("Plan") },
                actions = {
                    IconButton(onClick = { nav.navigate(Routes.CALENDAR) }) { Icon(Icons.Outlined.CalendarMonth, "Calendar") }
                    IconButton(onClick = { nav.navigate(Routes.ROADMAP) }) { Icon(Icons.Outlined.AccountTree, "Roadmap") }
                    phaseOptions()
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
            if (inside) item(key = "today") { TodayTop(vm, nav, project?.id, phaseOptions) }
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
            if (inside && habits.isNotEmpty() && habits.all { app.focusproject.data.Repository.isReviewHabit(it.id) }) item(key = "hint") {
                Text("Add a habit such as Listening, then tasks in it. Each task can be timed.", Modifier.padding(4.dp, 4.dp, 4.dp, 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (habits.isEmpty()) item {
                EmptyState(Icons.Outlined.Checklist, "No habits yet", "A habit is a category such as Mathematics. Tasks such as Class 6 go inside it.")
            }
            // Every row is an entry of the list, so a habit with a hundred tasks costs no more than the rows on the screen.
            habits.forEachIndexed { idx, h ->
                val p = parts[h.id] ?: HabitTasks.NONE; val shut = h.id in collapsed; val color = h.color.asColor()
                val canStart = running == null && selected.isEmpty()
                // The "Reviewing flashcards" habit has no tasks: its time is the flashcard study recorded on it.
                val review = app.focusproject.data.Repository.isReviewHabit(h.id)
                item(key = h.id) {
                    HabitHead(glide(), h, p, times, review, vm, collapsed = shut, onCollapse = { vm.toggleCollapsed(h.id) }, isFirst = idx == 0, isLast = idx == habits.lastIndex,
                        onEdit = { editHabit = h },
                        onStar = { vm.run { vm.repo.setHabitStarred(h.id, !h.starred) } },
                        onReward = { rewardSpot = RewardSpot(app.focusproject.data.RewardTarget.HABIT, h.id, h.name) },
                        onMove = { up -> vm.run { vm.repo.moveHabit(h.id, up) } },
                        onDelete = { confirmDelete = "Delete ${h.name} and its tasks? Logged sessions are kept." to { vm.run { vm.repo.deleteHabit(h.id) } } },
                        onAddSeries = { seriesFor = h },
                        onHabitBook = { nav.navigate(Routes.habit(h.id)) },
                        onExport = { exportHabit = h },
                    )
                }
                if (shut) return@forEachIndexed
                val row: @Composable (TaskItem, Boolean, Boolean) -> Unit = { t, line, start ->
                    if (line) HorizontalDivider(Modifier.padding(start = 52.dp, end = 16.dp))
                    TaskRow(t, times[t.id], noteCounts[t.id] ?: 0, cardCounts[t.id] ?: 0, color, running = t.id == running?.taskId, canStart = start,
                        onToggle = { vm.toggleTask(t) }, onClick = { if (selected.isNotEmpty()) select(t) else editTask = t }, onStart = { nav.navigate(Routes.start(t.id)) },
                        onNotes = { nav.navigate(Routes.task(t.id, "notes")) }, onCards = { nav.navigate(Routes.task(t.id, "cards")) },
                        selected = t.id in selected, onLongClick = { select(t) })
                }
                items(p.open, key = { it.id }) { t -> CardPiece(glide()) {
                    row(t, t !== p.open.first(), canStart)
                    app.focusproject.ui.SubtaskChecklist(vm, subtasks[t.id].orEmpty(), onStart = if (canStart) { sub -> nav.navigate(Routes.start(t.id, sub.id)) } else null)
                } }
                if (p.open.isEmpty() && p.all.isNotEmpty() && p.locked.isEmpty()) item(key = h.id + "-clear") { CardPiece(glide()) {
                    Text("Every task here is done.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp, 8.dp))
                } }
                if (p.locked.isNotEmpty()) {
                    val open = h.id in openLocked
                    item(key = h.id + "-locked") { CardPiece(glide()) { SectionToggle(Icons.Outlined.Lock, "Up next (${p.locked.size})", open) { openLocked = if (open) openLocked - h.id else openLocked + h.id } } }
                    if (open) items(p.locked, key = { it.id }) { t -> CardPiece(glide()) {
                        LockedRow(t, locks[t.id], taskById, noteCounts[t.id] ?: 0, cardCounts[t.id] ?: 0, { if (selected.isNotEmpty()) select(t) else editTask = t },
                            { nav.navigate(Routes.task(t.id, "notes")) }, { nav.navigate(Routes.task(t.id, "cards")) })
                    } }
                }
                if (p.done.isNotEmpty()) {
                    val open = h.id in openDone
                    item(key = h.id + "-done") { CardPiece(glide()) { SectionToggle(Icons.Outlined.TaskAlt, "Completed (${p.done.size})", open) { openDone = if (open) openDone - h.id else openDone + h.id } } }
                    if (open) items(p.done, key = { it.id }) { t -> CardPiece(glide()) { row(t, t !== p.done.first(), false) } }
                }
                item(key = h.id + "-foot") { CardPiece(glide().padding(bottom = 6.dp), last = true) {
                    if (review) Gap(8) else Row(Modifier.padding(start = 8.dp, bottom = 8.dp)) {
                        TextButton(onClick = { newTaskFor = h }) { Icon(Icons.Outlined.Add, null); HGap(4); Text("Add task") }
                        TextButton(onClick = { seriesFor = h }) { Icon(Icons.Outlined.PlaylistAdd, null); HGap(4); Text("Add series") }
                    }
                } }
            }
        }
    }

    if (moving) app.focusproject.ui.MoveTasksDialog(vm, selected, onDone = { moving = false; selected = emptySet() }, onDismiss = { moving = false })
    exportHabit?.let { h -> HabitExportDialog(vm, h, project?.name, phases.firstOrNull { it.id == h.phaseId }?.name) { exportHabit = null } }
    if (newHabit || editHabit != null) HabitForm(editHabit, onDismiss = { newHabit = false; editHabit = null }) { name, color, icon ->
        val e = editHabit
        vm.run { if (e == null) vm.repo.createHabit(phase!!.id, name, color, icon) else vm.repo.updateHabit(e.id, name, color, icon) }
        newHabit = false; editHabit = null
    }
    rewardSpot?.let { RewardDialog(vm, it) { rewardSpot = null } }
    if (newTaskFor != null || editTask != null) {
        TaskEditDialog(vm, project?.id, habits, editTask, newTaskFor) { newTaskFor = null; editTask = null }
    }
    seriesFor?.let { h ->
        SeriesForm(h, tasks.filter { it.habitId == h.id }.maxByOrNull { it.sortOrder }, onDismiss = { seriesFor = null }) { pattern, from, to, chain, criteria, minutes, est, after ->
            vm.run {
                val made = vm.repo.createTaskSeries(h.id, pattern, from, to, chain, criteria, minutes, est, after)
                vm.toast("Added ${made.size} tasks")
            }
            seriesFor = null
        }
    }
    if (newPhase || editPhase != null) PhaseForm(editPhase, phases, onDismiss = { newPhase = false; editPhase = null }) { name, goal, copyFrom, after ->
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

/** The top of the Focus page inside an add-on: today's numbers, what comes next, and small buttons for the rest. */
@Composable
private fun TodayTop(vm: AppViewModel, nav: NavHostController, projectId: String?, phaseOptions: @Composable () -> Unit) {
    val facts by vm.focusFacts.collectAsStateWithLifecycle(); val off = app.focusproject.ui.rememberOffDays(vm.app.prefs)
    Column(Modifier.padding(top = 8.dp, bottom = 8.dp)) {
        LockBanner(); HeldSummary()
        CardPiece(first = true, last = true) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                app.focusproject.ui.LabeledValue("Focus today", formatDuration(facts.todayMs))
                app.focusproject.ui.LabeledValue("Sessions", "${facts.sessionsToday}")
                app.focusproject.ui.LabeledValue("Day streak", "${facts.streak}")
            }
            // On a narrow phone the buttons share what is left instead of pushing the last one out.
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { nav.navigate(Routes.STATS) }) { Icon(Icons.Outlined.BarChart, null, Modifier.size(18.dp)); HGap(6); Text("Stats", maxLines = 1, softWrap = false) }
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                    Row(Modifier.weight(1f), Arrangement.End, Alignment.CenterVertically) {
                        val each = Modifier.weight(1f, fill = false)
                        IconButton(onClick = { vm.assistantOpen.value = true }, each) { Icon(Icons.Outlined.AutoAwesome, "Assistant") }
                        IconButton(onClick = { nav.navigate("kpis") }, each) { Icon(Icons.Outlined.Insights, "KPIs") }
                        IconButton(onClick = { nav.navigate(Routes.CALENDAR) }, each) { Icon(Icons.Outlined.CalendarMonth, "Calendar") }
                        IconButton(onClick = { nav.navigate(Routes.ROADMAP) }, each) { Icon(Icons.Outlined.AccountTree, "Roadmap") }
                        Box(each) { phaseOptions() }
                    }
                }
            }
        }
        app.focusproject.ui.life.NextPlan(vm, Modifier.padding(top = 8.dp))
        off[app.focusproject.ui.LocalDay.current]?.let { app.focusproject.ui.OffDayBanner(it, Modifier.padding(top = 8.dp)) }
        KpiTodayCard(vm, nav, projectId)
    }
}

/** A habit's tasks, sorted into what can be done now, what waits for another task and what is done. */
internal class HabitTasks(val all: List<TaskItem>, locks: Map<String, Unlocks.Lock>) {
    val done = all.filter { it.status == TaskStatus.DONE }.sortedByDescending { it.completedAt ?: 0 }
    val locked = all.filter { it.status != TaskStatus.DONE && it.id in locks }
    val open = all.filter { it.status != TaskStatus.DONE && it.id !in locks }
    companion object { val NONE = HabitTasks(emptyList(), emptyMap()) }
}

/** The top of a habit's card: its name, its time, how much of it is done, and its menu. */
@Composable
private fun HabitHead(
    modifier: Modifier, h: Habit, p: HabitTasks, times: Map<String, TaskTime>, review: Boolean, vm: AppViewModel, collapsed: Boolean, onCollapse: () -> Unit, isFirst: Boolean, isLast: Boolean,
    onEdit: () -> Unit, onStar: () -> Unit, onReward: () -> Unit, onMove: (Boolean) -> Unit, onDelete: () -> Unit, onAddSeries: () -> Unit, onHabitBook: () -> Unit, onExport: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val reviewTime = times[app.focusproject.data.Repository.reviewTaskId(h.id)]
    val total = p.all.sumOf { times[it.id]?.focusMs ?: 0 } + (reviewTime?.focusMs ?: 0)
    val color = h.color.asColor()
    CardPiece(modifier.padding(top = 6.dp, bottom = if (collapsed) 6.dp else 0.dp), first = true, last = collapsed) {
        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = if (collapsed) 8.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(habitIcon(h.icon), null, tint = color)
            HGap(12)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (h.starred) app.focusproject.ui.StarMark(18)
                    Text(h.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
                    HabitKpiButton(vm, h.id, h.name)
                }
                Text(if (review) "${formatDuration(total)} total  ·  ${reviewTime?.sessions ?: 0} study sessions"
                    else "${formatDuration(total)} total  ·  ${p.done.size} of ${p.all.size} done",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onHabitBook) { Icon(Icons.AutoMirrored.Outlined.MenuBook, "Notes and cards of ${h.name}") }
            app.focusproject.ui.CollapseButton(collapsed, h.name, onCollapse)
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Habit options") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("Notes and flashcards") }, onClick = { menu = false; onHabitBook() })
                    DropdownMenuItem(text = { Text("Export as text or PDF") }, onClick = { menu = false; onExport() })
                    DropdownMenuItem(text = { Text(if (h.starred) "Remove star" else "Star, keep it at the top") }, onClick = { menu = false; onStar() })
                    DropdownMenuItem(text = { Text("Edit habit") }, onClick = { menu = false; onEdit() })
                    DropdownMenuItem(text = { Text("Reward for finishing it") }, onClick = { menu = false; onReward() })
                    DropdownMenuItem(text = { Text("Add a numbered series") }, onClick = { menu = false; onAddSeries() })
                    if (!isFirst) DropdownMenuItem(text = { Text("Move up") }, onClick = { menu = false; onMove(true) })
                    if (!isLast) DropdownMenuItem(text = { Text("Move down") }, onClick = { menu = false; onMove(false) })
                    // Every project keeps its flashcard review habit, so it cannot be deleted.
                    if (!review) DropdownMenuItem(text = { Text("Delete habit") }, onClick = { menu = false; onDelete() })
                }
            }
        }
        if (!collapsed && p.all.isNotEmpty()) {
            val share by androidx.compose.animation.core.animateFloatAsState(p.done.size / p.all.size.toFloat(), androidx.compose.animation.core.tween((LocalMotion.current * 900).toInt()), label = "share")
            LinearProgressIndicator(progress = { share }, color = color, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
        }
    }
}

/** A task that waits for others, with what it waits for. */
@Composable
private fun LockedRow(t: TaskItem, lock: Unlocks.Lock?, taskById: Map<String, TaskItem>, notes: Int, cards: Int, onClick: () -> Unit, onNotes: () -> Unit, onCards: () -> Unit) {
    val waiting = lock?.waitingOn.orEmpty().joinToString("; ") { d -> "${taskById[d.dependsOnTaskId]?.title ?: "a task"} ${DependencyCriteria.label(d.criteria, d.minutes)}" }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        HGap(16)
        Column(Modifier.weight(1f)) {
            Text(t.title, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Unlocks when $waiting", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        NotesButton(notes, onNotes)
        CardsButton(cards, onCards)
        Spacer(Modifier.size(48.dp))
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
    var ticked by rememberTick(t.id); val done = (t.status == TaskStatus.DONE) != ticked
    Row(Modifier.fillMaxWidth()
        .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Select")
        .padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = done, onCheckedChange = { ticked = true; onToggle() })
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (t.starred) app.focusproject.ui.StarMark()
                Text(t.title, style = MaterialTheme.typography.bodyLarge,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                    color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            }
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
    val subs = rememberSaveable(existing?.id, saver = SubDraft.kept) { androidx.compose.runtime.mutableStateListOf<SubDraft>() }; var filled by rememberSaveable(existing?.id) { mutableStateOf(existing == null) }
    var subs0 by remember(existing?.id) { mutableStateOf<List<app.focusproject.data.Subtask>?>(if (existing == null) emptyList() else null) }
    LaunchedEffect(existing?.id) {
        if (existing != null) vm.repo.dao.subtasksOf(existing.id).also { l -> subs0 = l; if (!filled) { subs.clear(); subs.addAll(l.map { SubDraft(it.id, it.title, it.done) }); filled = true } }
    }
    val star = rememberSaveable(existing?.id) { mutableStateOf(existing?.starred ?: false) }
    val (deps0, reward0) = loaded ?: return
    val before = subs0 ?: return
    TaskDialog(existing, habits, newFor ?: habits.firstOrNull { it.id == existing?.habitId },
        subtasks = subs, initialTitle = initialTitle, initialNotes = initialNotes, starred = star,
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
            if (star.value != (existing?.starred ?: false)) vm.repo.setTasksStarred(listOf(id), star.value)
        }
        onClose()
    }
}

/** A subtask as edited in the task dialog; [id] is null until it is saved. */
data class SubDraft(val id: String?, val title: String, val done: Boolean = false) {
    companion object {
        /** Keeps the list with the window: each as "id|done|title". */
        val kept = androidx.compose.runtime.saveable.listSaver<androidx.compose.runtime.snapshots.SnapshotStateList<SubDraft>, String>({ l -> l.map { "${it.id.orEmpty()}|${it.done}|${it.title}" } },
            { l -> androidx.compose.runtime.mutableStateListOf<SubDraft>().apply { l.forEach { s -> val (id, done, title) = s.split("|", limit = 3); add(SubDraft(id.ifEmpty { null }, title, done == "true")) } } })
    }
}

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

/** Checklist inside the task sheet: tick, rename, reorder, remove, and add with the keyboard's Done key. */
@Composable
private fun SubtaskEditor(subs: androidx.compose.runtime.snapshots.SnapshotStateList<SubDraft>, adding: Boolean, onAdded: () -> Unit) {
    val plain = sheetFieldColors()
    subs.forEachIndexed { i, d ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(d.done, { subs[i] = d.copy(done = it) })
            TextField(d.title, { subs[i] = d.copy(title = it) }, singleLine = true, modifier = Modifier.weight(1f), colors = plain,
                textStyle = MaterialTheme.typography.bodyMedium.copy(textDecoration = if (d.done) TextDecoration.LineThrough else null),
                placeholder = { Text("Subtask") })
            if (i > 0) IconButton(onClick = { subs.removeAt(i); subs.add(i - 1, d) }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Outlined.ExpandLess, "Move up", Modifier.size(18.dp))
            }
            var ask by remember(d) { mutableStateOf(false) }
            IconButton(onClick = { if (d.id == null) subs.remove(d) else ask = true }, modifier = Modifier.size(32.dp)) { Icon(Icons.Outlined.Close, "Remove subtask", Modifier.size(18.dp)) }
            if (ask) ConfirmDelete("this subtask", d.title, onDismiss = { ask = false }) { subs.remove(d) }
        }
    }
    if (adding || subs.isNotEmpty()) {
        var draft by rememberSaveable { mutableStateOf("") }
        val focus = remember { androidx.compose.ui.focus.FocusRequester() }
        LaunchedEffect(adding) { if (adding) runCatching { focus.requestFocus() } }
        fun add() { if (draft.isNotBlank()) { subs.add(SubDraft(null, draft.trim())); draft = "" }; onAdded() }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Add, null, Modifier.padding(horizontal = 12.dp).size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            TextField(draft, { draft = it }, singleLine = true, colors = plain, textStyle = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).focusRequester(focus), placeholder = { Text("Add a subtask") },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { add() }))
        }
    }
}

/** The conditions of a task, kept with the window: each as "task|criteria|minutes"; none is kept as none. */
private val depsKept = androidx.compose.runtime.saveable.Saver<List<Repository.DepSpec>, String>({ l -> l.joinToString("\n") { "${it.dependsOnTaskId}|${it.criteria}|${it.minutes ?: ""}" } },
    { s -> s.split("\n").filter { it.isNotEmpty() }.map { d -> val (t, c, m) = d.split("|"); Repository.DepSpec(t, c, m.toIntOrNull()) } })

@Composable
private fun sheetFieldColors() = androidx.compose.material3.TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskDialog(
    existing: TaskItem?, habits: List<Habit>, initialHabit: Habit?, candidates: List<TaskItem>, existingDeps: List<TaskDependency>,
    onDismiss: () -> Unit, onDelete: (() -> Unit)?,
    presetDeps: List<Repository.DepSpec> = emptyList(), existingReward: String = "",
    subtasks: androidx.compose.runtime.snapshots.SnapshotStateList<SubDraft>? = null,
    initialTitle: String = "", initialNotes: String = "",
    starred: androidx.compose.runtime.MutableState<Boolean>? = null,
    onSave: (String, String, Int?, String, List<Repository.DepSpec>, Long?, String) -> Unit,
) {
    var due by rememberSaveable { mutableStateOf(existing?.dueDate) }; var reward by rememberSaveable { mutableStateOf(existingReward) }; var pickDue by rememberSaveable { mutableStateOf(false) }
    var title by rememberSaveable { mutableStateOf(existing?.title ?: initialTitle) }; var notes by rememberSaveable { mutableStateOf(existing?.notes ?: initialNotes) }; var est by rememberSaveable { mutableStateOf(existing?.estimateMinutes) }
    var habitId by rememberSaveable { mutableStateOf(initialHabit?.id ?: habits.firstOrNull()?.id) }; var picking by rememberSaveable { mutableStateOf(false) }
    var deps by rememberSaveable(stateSaver = depsKept) { mutableStateOf(existingDeps.map { Repository.DepSpec(it.dependsOnTaskId, it.criteria, it.minutes) } + presetDeps) }
    val others = candidates.filter { it.id != existing?.id }
    val byId = candidates.associateBy { it.id }
    // The usual case: the newest task of the habit, for example Chapter 1 when adding Chapter 2.
    val suggestion = if (existing == null) others.filter { it.habitId == habitId }.maxByOrNull { it.sortOrder } else null

    // Laid out like a quick-add sheet: the title first, details as small chips, Save at the bottom right.
    var habitMenu by remember { mutableStateOf(false) }
    var showEstimate by remember { mutableStateOf(est != null) }
    var showReward by remember { mutableStateOf(existingReward.isNotBlank()) }
    var showDeps by remember { mutableStateOf(deps.isNotEmpty()) }
    var addingSub by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val valid = title.isNotBlank() && habitId != null && deps.all { it.criteria != DependencyCriteria.TIME_SPENT || (it.minutes ?: 0) > 0 }
    val plain = sheetFieldColors()
    val titleFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { if (existing == null) runCatching { kotlinx.coroutines.delay(200); titleFocus.requestFocus() } }
    val habit = habits.firstOrNull { it.id == habitId }
    app.focusproject.ui.Sheet(onDismiss, writes = true) {
        Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            // Where it goes, and the overflow menu.
            Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    AssistChip(onClick = { habitMenu = true }, label = { Text(habit?.name ?: "Choose a habit") },
                        leadingIcon = { habit?.let { Icon(habitIcon(it.icon), null, tint = it.color.asColor(), modifier = Modifier.size(18.dp)) } },
                        trailingIcon = { Icon(Icons.Outlined.ExpandMore, null, Modifier.size(18.dp)) })
                    DropdownMenu(habitMenu, { habitMenu = false }) {
                        habits.forEach { h ->
                            DropdownMenuItem(text = { Text(h.name) }, onClick = { habitId = h.id; habitMenu = false },
                                leadingIcon = { Icon(habitIcon(h.icon), null, tint = h.color.asColor()) },
                                trailingIcon = { if (h.id == habitId) Icon(Icons.Outlined.Check, "Chosen") })
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(if (existing == null) "New task" else "Edit task", style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (onDelete != null) Box {
                    IconButton(onClick = { more = true }) { Icon(Icons.Outlined.MoreVert, "More") }
                    DropdownMenu(more, { more = false }) {
                        DropdownMenuItem(text = { Text("Delete task", color = MaterialTheme.colorScheme.error) }, onClick = { more = false; confirm = true })
                    }
                }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 4.dp)) {
                TextField(title, { title = it }, placeholder = { Text("What do you need to do?") }, colors = plain, singleLine = true,
                    textStyle = MaterialTheme.typography.titleLarge, modifier = Modifier.fillMaxWidth().focusRequester(titleFocus),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences))
                TextField(notes, { notes = it }, placeholder = { Text("Description") }, colors = plain,
                    textStyle = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences))
                if (subtasks != null) SubtaskEditor(subtasks, addingSub) { addingSub = false }
                Column(Modifier.padding(horizontal = 12.dp)) {
                    if (showEstimate) NumberField("Estimate in minutes", est, { est = it }, Modifier.fillMaxWidth().padding(vertical = 4.dp))
                    if (showReward) OutlinedTextField(reward, { reward = it }, label = { Text("Reward for finishing it") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), leadingIcon = { Icon(Icons.Outlined.EmojiEvents, null) })
                    if (showDeps) {
                        Text("Depends on", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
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
                    }
                }
            }
            HorizontalDivider()
            // The toolbar: each detail is one tap away; a tinted icon means it is set.
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                val on = MaterialTheme.colorScheme.primary
                val off = MaterialTheme.colorScheme.onSurfaceVariant
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    if (due != null) InputChip(selected = true, onClick = { pickDue = true }, label = { Text(formatDueDate(due!!)) },
                        leadingIcon = { Icon(Icons.Outlined.Event, null, Modifier.size(18.dp)) },
                        trailingIcon = { Icon(Icons.Outlined.Close, "Remove due date", Modifier.size(16.dp).clickable { due = null }) })
                    else IconButton(onClick = { pickDue = true }) { Icon(Icons.Outlined.Event, "Due date", tint = off) }
                    if (subtasks != null) IconButton(onClick = { addingSub = true }) { Icon(Icons.Outlined.Checklist, "Add subtask", tint = if (subtasks.isNotEmpty()) on else off) }
                    IconButton(onClick = { showEstimate = !showEstimate }) { Icon(Icons.Outlined.Timer, "Estimate", tint = if (est != null) on else off) }
                    IconButton(onClick = { showReward = !showReward }) { Icon(Icons.Outlined.EmojiEvents, "Reward", tint = if (reward.isNotBlank()) on else off) }
                    IconButton(onClick = { showDeps = !showDeps }) { Icon(Icons.Outlined.Lock, "Depends on", tint = if (deps.isNotEmpty()) on else off) }
                    if (starred != null) IconButton(onClick = { starred.value = !starred.value }) {
                        if (starred.value) Icon(Icons.Filled.Star, "Remove star", tint = MaterialTheme.colorScheme.tertiary)
                        else Icon(Icons.Outlined.StarOutline, "Star, keep it at the top", tint = off)
                    }
                }
                androidx.compose.material3.FilledIconButton(enabled = valid, onClick = { onSave(title, notes, est, habitId!!, deps, due, reward) }) {
                    Icon(Icons.AutoMirrored.Outlined.Send, "Save")
                }
            }
        }
    }
    if (confirm && onDelete != null) ConfirmDelete("this task", existing?.title, onDismiss = { confirm = false }) { onDelete() }
    if (pickDue) app.focusproject.ui.calendar.DayPicker(java.time.Instant.ofEpochMilli(due ?: System.currentTimeMillis()).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay(), { pickDue = false }, clear = { due = null }, title = "Due date") { due = java.time.LocalDate.ofEpochDay(it).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }
    if (picking) TaskSheet("Depends on which task?", others.filter { o -> deps.none { it.dependsOnTaskId == o.id } }, habits, onDismiss = { picking = false }) {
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(DependencyCriteria.COMPLETED to "Completed", DependencyCriteria.STARTED to "Started", DependencyCriteria.TIME_SPENT to "Time spent").forEach { (c, l) ->
                    FilterChip(selected = d.criteria == c, onClick = { onChange(d.copy(criteria = c, minutes = if (c == DependencyCriteria.TIME_SPENT) d.minutes ?: 60 else null)) }, label = { Text(l) })
                }
            }
            if (d.criteria == DependencyCriteria.TIME_SPENT)
                NumberField("Minutes of focus on it", d.minutes, { onChange(d.copy(minutes = it)) }, Modifier.fillMaxWidth().padding(end = 8.dp))
        }
    }
}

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
    val full by androidx.compose.runtime.produceState<app.focusproject.export.HabitExport.Doc?>(null, habit.id) {
        value = vm.repo.dao.tasksOfHabit(habit.id).let { ts ->
            app.focusproject.export.HabitExport.doc(habit.name, project, phase, ts, ts.associate { it.id to vm.repo.dao.subtasksOf(it.id) })
        }
    }
    var withDone by rememberSaveable { mutableStateOf(true) }
    var withDescriptions by rememberSaveable { mutableStateOf(true) }
    var withSubtasks by rememberSaveable { mutableStateOf(true) }
    val doc = remember(full, withDone, withDescriptions, withSubtasks) {
        full?.let { app.focusproject.export.HabitExport.filter(it, withDone, withDescriptions, withSubtasks) }
    }
    val text = remember(doc) { doc?.let { app.focusproject.export.HabitExport.text(it) }.orEmpty() }
    fun share() { val d = doc ?: return; scope.launch {
        runCatching {
            val f = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.focusproject.export.HabitExport.pdf(context, d) }
            val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".exports", f)
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("application/pdf")
                .putExtra(android.content.Intent.EXTRA_STREAM, uri).putExtra(android.content.Intent.EXTRA_SUBJECT, habit.name)
                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(android.content.Intent.createChooser(send, "Share ${habit.name} as PDF"))
        }.unlessCancelled().onFailure { vm.toast("The PDF could not be made: ${it.message}") }
    } }
    Editor("Export ${habit.name}", onDismiss, ::share, canSave = doc != null, confirm = "Share PDF", actions = {
        IconButton(enabled = doc != null, onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(text)); vm.toast("Copied ${doc?.items?.size ?: 0} tasks") }) { Icon(Icons.Outlined.ContentCopy, "Copy text") }
    }) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(withDone, { withDone = !withDone }, { Text("Completed tasks") }); FilterChip(withDescriptions, { withDescriptions = !withDescriptions }, { Text("Descriptions") }); FilterChip(withSubtasks, { withSubtasks = !withSubtasks }, { Text("Subtasks") })
        }
        // As it will stand on the page.
        androidx.compose.foundation.text.selection.SelectionContainer {
            Text(if (doc == null) "Loading..." else text, Modifier.fillMaxWidth().padding(16.dp).background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(20.dp)).padding(18.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
