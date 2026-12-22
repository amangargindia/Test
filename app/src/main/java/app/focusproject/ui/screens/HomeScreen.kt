package app.focusproject.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.data.PhaseStatus
import app.focusproject.data.SessionState
import app.focusproject.data.TaskStatus
import app.focusproject.stats.Period
import app.focusproject.stats.Stats
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.EmptyState
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.LabeledValue
import app.focusproject.ui.Routes
import app.focusproject.ui.SectionTitle
import app.focusproject.ui.asColor
import app.focusproject.ui.formatDuration
import app.focusproject.ui.habitIcon
import app.focusproject.ui.rememberNow
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Add
import java.time.LocalDate
import app.focusproject.ui.NotesButton
import app.focusproject.ui.CardsButton
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.automirrored.outlined.MenuBook

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: AppViewModel, nav: NavHostController) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val phases by vm.phases.collectAsStateWithLifecycle()
    val phase by vm.selectedPhase.collectAsStateWithLifecycle()
    val habits by vm.habits.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val locks by vm.locks.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    val everySession by vm.sessions.collectAsStateWithLifecycle()
    val sessions = remember(everySession, project?.id) { everySession.filter { it.projectId == project?.id } }
    val reviews by vm.reviews.collectAsStateWithLifecycle()

    val now = rememberNow(30_000)
    val today = Stats.window(Period.DAY, LocalDate.now())
    val todayEvery by remember(today.from) { vm.repo.dao.observeSegmentRows(today.from, today.to) }.collectAsState(emptyList())
    val everyRow by remember { vm.repo.dao.observeSegmentRows(0, Long.MAX_VALUE) }.collectAsState(emptyList())
    val todayRows = remember(todayEvery, project?.id) { todayEvery.filter { it.projectId == project?.id } }
    val allRows = remember(everyRow, project?.id) { everyRow.filter { it.projectId == project?.id } }
    val todayStats = remember(todayRows, sessions, reviews, now) { Stats.compute(todayRows, sessions, reviews, today, now) }
    val homeApp = androidx.compose.ui.platform.LocalContext.current.applicationContext as app.focusproject.FocusApp
    val homeOffChanges by homeApp.prefs.changes.collectAsState()
    val off = remember(homeOffChanges) { app.focusproject.data.OffDays.load(homeApp.prefs) }
    val streak = remember(allRows, off) { Stats.streaks(allRows, off = off.keys).first }
    // The last 16 weeks of focus, as on the Stats screen.
    val heat = remember(allRows, sessions, reviews, today.from) {
        val end = LocalDate.now()
        val start = end.minusWeeks(16).plusDays(1)
        val zone = java.time.ZoneId.systemDefault()
        val w = app.focusproject.stats.Window(start.atStartOfDay(zone).toInstant().toEpochMilli(),
            end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), start, end)
        Stats.compute(allRows, sessions, reviews, w, System.currentTimeMillis()).byDay
    }
    val collapsed by vm.collapsedHabits.collectAsStateWithLifecycle()
    val noteCounts by vm.noteCounts.collectAsStateWithLifecycle()
    val cardCounts by vm.cardCounts.collectAsStateWithLifecycle()
    val subtasks by vm.subtasks.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf(setOf<String>()) }
    var moving by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }
    fun select(id: String) { selected = if (id in selected) selected - id else selected + id }

    // Once, if no AI key is set: offer the assistant and show where to get a free key.
    var aiPrompt by remember { mutableStateOf(vm.assistant.assistant.settings.key.isBlank() && vm.assistant.assistant.prefs.keyPromptDismissedAt == 0L) }
    if (aiPrompt) AiKeyDialog(vm.assistant.assistant.settings, onDismiss = {
        aiPrompt = false; vm.assistant.assistant.prefs.keyPromptDismissedAt = System.currentTimeMillis()
    }) { aiPrompt = false; vm.assistant.assistant.prefs.keyPromptDismissedAt = System.currentTimeMillis(); vm.assistantOpen.value = true }

    Scaffold(
        topBar = {
            if (selected.isNotEmpty()) app.focusproject.ui.TaskSelectionBar(selected.size,
                onClose = { selected = emptySet() }, onMove = { moving = true },
                onDone = { val ids = selected.toList(); selected = emptySet(); vm.run { vm.repo.setTasksDone(ids, true) } },
                onStar = {
                    val ids = selected.toList(); selected = emptySet()
                    val star = ids.any { id -> tasks.firstOrNull { it.id == id }?.starred != true }
                    vm.run { vm.repo.setTasksStarred(ids, star) }
                },
                onDelete = { confirmDelete = true },
            ) else TopAppBar(
                title = { ProjectSwitcher(vm, nav, project) },
                actions = {
                    IconButton(onClick = { vm.assistantOpen.value = true }) { Icon(Icons.Outlined.AutoAwesome, "Assistant") }
                    IconButton(onClick = { nav.navigate("kpis") }) { Icon(Icons.Outlined.Insights, "KPIs") }
                    IconButton(onClick = { nav.navigate(Routes.PROJECTS) }) { Icon(Icons.Outlined.FolderSpecial, "Projects") }
                    IconButton(onClick = { nav.navigate(Routes.SETTINGS) }) { Icon(Icons.Outlined.Settings, "Settings") }
                },
            )
        },
    ) { pad ->
        if (project == null) {
            Column(Modifier.padding(pad).fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                EmptyState(Icons.Outlined.FolderSpecial, "No project open", "Create a project, or open one, to start.")
                Button(onClick = { nav.navigate(Routes.PROJECTS) }) { Text("Open projects") }
            }
            return@Scaffold
        }
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
            item { LockBanner(); HeldSummary() }
            item {
                PhaseSelector(vm, phases.map { it.id to it.name + if (it.status == PhaseStatus.DONE) " (done)" else "" }, phase?.id, phase?.name)
                Gap(12)
            }
            running?.let { s ->
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        modifier = Modifier.fillMaxWidth().clickable { nav.navigate(Routes.TIMER) },
                    ) {
                        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Timer, null, Modifier.size(32.dp))
                            HGap(16)
                            Column(Modifier.weight(1f)) {
                                Text(if (s.state == SessionState.BREAK) "On break" else "Focusing", style = MaterialTheme.typography.titleLarge)
                                Text(s.goal, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            FilledTonalButton(onClick = { nav.navigate(Routes.TIMER) }) { Text("Open") }
                        }
                    }
                    Gap(12)
                }
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(20.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        LabeledValue("Focus today", formatDuration(todayStats.focusMs))
                        LabeledValue("Sessions", "${todayStats.sessionCount}")
                        LabeledValue("Day streak", "$streak")
                    }
                }
            }
            off[java.time.LocalDate.now()]?.let { r -> item { app.focusproject.ui.OffDayBanner(r, Modifier.padding(top = 8.dp)) } }
            item { KpiTodayCard(vm, nav, project?.id) }
            if (heat.any { it.second > 0 }) item {
                SectionTitle("Last 16 weeks")
                Box(Modifier.clickable { nav.navigate(Routes.CALENDAR) }) { Heatmap(heat, MaterialTheme.colorScheme.primary, off.keys) }
            }
            item { SectionTitle("Start a session") }
            if (habits.isEmpty()) {
                item {
                    EmptyState(Icons.Outlined.Checklist, "No habits in this phase", "Add habits and tasks in Plan, then start a timer here.")
                    Button(onClick = { nav.navigate(Routes.PLAN) }, modifier = Modifier.fillMaxWidth()) { Text("Open Plan") }
                }
            }
            habits.forEach { h ->
                // Locked tasks wait in Plan until what they depend on is done.
                val open = tasks.filter { it.habitId == h.id && it.status != TaskStatus.DONE && it.id !in locks }
                val shut = h.id in collapsed
                item(key = h.id) {
                    Row(Modifier.fillMaxWidth().clickable { vm.toggleCollapsed(h.id) }.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(habitIcon(h.icon), null, tint = h.color.asColor())
                        HGap(8)
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (h.starred) app.focusproject.ui.StarMark(18)
                                Text(h.name, style = MaterialTheme.typography.titleMedium)
                            }
                            if (shut) Text("${open.size} open task" + if (open.size == 1) "" else "s", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { nav.navigate(Routes.habit(h.id)) }) {
                            Icon(Icons.AutoMirrored.Outlined.MenuBook, "Notes and cards of ${h.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        app.focusproject.ui.CollapseButton(shut, h.name) { vm.toggleCollapsed(h.id) }
                    }
                }
                if (shut) return@forEach
                if (app.focusproject.data.Repository.isReviewHabit(h.id)) item(key = h.id + "-study") {
                    // This habit has no tasks: studying the cards is the work, and its time is recorded here.
                    androidx.compose.material3.TextButton(onClick = { nav.navigate(Routes.study("all")) }, modifier = Modifier.padding(start = 24.dp)) {
                        Text("Study flashcards")
                    }
                } else if (open.isEmpty()) item(key = h.id + "-empty") {
                    Text("No open tasks", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 32.dp, bottom = 4.dp))
                }
                if (open.isNotEmpty()) item(key = h.id + "-tasks") {
                    Card(Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                        open.forEachIndexed { i, t ->
                            if (i > 0) HorizontalDivider(Modifier.padding(start = 48.dp, end = 12.dp))
                            val sel = t.id in selected
                            Row(Modifier.fillMaxWidth()
                                .background(if (sel) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                                .combinedClickable(
                                    onClick = { if (selected.isNotEmpty()) select(t.id) else if (running == null) nav.navigate(Routes.start(t.id)) else nav.navigate(Routes.task(t.id)) },
                                    onLongClick = { select(t.id) }, onLongClickLabel = "Select")
                                .padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                // Tick a task done straight from Home; it moves to Completed in Plan.
                                androidx.compose.material3.Checkbox(checked = false, onCheckedChange = { vm.toggleTask(t) })
                                Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (t.starred) app.focusproject.ui.StarMark()
                                        Text(t.title, style = MaterialTheme.typography.bodyLarge)
                                    }
                                    if (t.status == TaskStatus.DOING) Text("In progress", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                NotesButton(noteCounts[t.id] ?: 0) { nav.navigate(Routes.task(t.id, "notes")) }
                                CardsButton(cardCounts[t.id] ?: 0) { nav.navigate(Routes.task(t.id, "cards")) }
                                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                                    if (running == null && selected.isEmpty()) Icon(Icons.Outlined.PlayArrow, "Start", tint = h.color.asColor())
                                }
                            }
                            app.focusproject.ui.SubtaskChecklist(vm, subtasks[t.id].orEmpty(), startPadding = 48,
                                onStart = if (running == null && selected.isEmpty()) { s -> nav.navigate(Routes.start(t.id, s.id)) } else null)
                        }
                    }
                }
            }
        }
    }
    if (moving) app.focusproject.ui.MoveTasksDialog(vm, selected, onDone = { moving = false; selected = emptySet() }, onDismiss = { moving = false })
    if (confirmDelete) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete ${selected.size} task" + if (selected.size == 1) "?" else "s?") },
        text = { Text("Logged sessions are kept, and the recycle bin can bring them back.") },
        confirmButton = { androidx.compose.material3.TextButton(onClick = {
            val ids = selected.toList(); selected = emptySet(); confirmDelete = false; vm.run { vm.repo.deleteTasks(ids) }
        }) { Text("Delete") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
}

@Composable
fun PhaseSelector(vm: AppViewModel, phases: List<Pair<String, String>>, selectedId: String?, selectedName: String?) {
    var open by remember { mutableStateOf(false) }
    val project by vm.activeProject.collectAsStateWithLifecycle()
    Box {
        AssistChip(
            onClick = { open = true },
            label = { Text(selectedName ?: "Select phase") },
            trailingIcon = { Icon(Icons.Outlined.ArrowDropDown, null) },
        )
        DropdownMenu(open, onDismissRequest = { open = false }) {
            phases.forEach { (id, name) ->
                DropdownMenuItem(
                    text = { Text(name, style = if (id == selectedId) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium) },
                    onClick = {
                        open = false
                        project?.let { p -> vm.run { vm.repo.selectPhase(p.id, id) } }
                    },
                )
            }
        }
    }
}


/**
 * The project name at the top of Home is a drop-down: every unfinished project is listed and one tap
 * switches the whole app to it. Several projects can be on the go at once; a timer running in one
 * keeps running while another is shown.
 */
@Composable
private fun ProjectSwitcher(vm: AppViewModel, nav: NavHostController, project: app.focusproject.data.Project?) {
    val projects by vm.projects.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    val open_ = projects.filter { it.deletedAt == null && it.status != app.focusproject.data.ProjectStatus.COMPLETED }.sortedBy { it.name.lowercase() }
    Box {
        Row(Modifier.clickable { open = true }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            project?.let { app.focusproject.ui.ColorDot(it.color.asColor(), 12); HGap(8) }
            Column(Modifier.weight(1f, fill = false)) {
                Text(project?.name ?: "Choose a project", maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (open_.size > 1) "${open_.size} projects open, tap to switch" else "Tap to switch or add a project",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Outlined.ArrowDropDown, "Switch project")
        }
        DropdownMenu(open, { open = false }) {
            open_.forEach { p ->
                val here = p.id == project?.id
                DropdownMenuItem(
                    leadingIcon = { app.focusproject.ui.ColorDot(p.color.asColor(), 12) },
                    text = {
                        Column {
                            Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = if (here) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyLarge)
                            if (running?.projectId == p.id) Text("Timer running", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    },
                    trailingIcon = { if (here) Icon(Icons.Outlined.Check, "Shown now") },
                    onClick = { open = false; if (!here) vm.run { vm.repo.activateProject(p.id) } },
                )
            }
            app.focusproject.addons.AddOns.all.forEach { a ->
                DropdownMenuItem(leadingIcon = { app.focusproject.ui.ColorDot(a.color, 12) }, text = { Text(a.name) }, onClick = { open = false; app.focusproject.addons.AddOns.show(a) })
            }
            androidx.compose.material3.HorizontalDivider()
            DropdownMenuItem(leadingIcon = { Icon(Icons.Outlined.Add, null) }, text = { Text("New project") },
                onClick = { open = false; nav.navigate(Routes.PROJECTS + "?create=1") })
            DropdownMenuItem(leadingIcon = { Icon(Icons.Outlined.FolderSpecial, null) }, text = { Text("All projects") },
                onClick = { open = false; nav.navigate(Routes.PROJECTS) })
        }
    }
}
