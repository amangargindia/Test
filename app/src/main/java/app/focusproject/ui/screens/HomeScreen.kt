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
    val streak = remember(allRows) { Stats.streaks(allRows).first }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { ProjectSwitcher(vm, nav, project) },
                actions = {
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
                item(key = h.id) {
                    Row(Modifier.padding(top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(habitIcon(h.icon), null, tint = h.color.asColor())
                        HGap(8)
                        Text(h.name, style = MaterialTheme.typography.titleMedium)
                    }
                }
                if (app.focusproject.data.Repository.isReviewHabit(h.id)) item(key = h.id + "-study") {
                    // This habit has no tasks: studying the cards is the work, and its time is recorded here.
                    androidx.compose.material3.TextButton(onClick = { nav.navigate(Routes.study("all")) }, modifier = Modifier.padding(start = 24.dp)) {
                        Text("Study flashcards")
                    }
                } else if (open.isEmpty()) item(key = h.id + "-empty") {
                    Text("No open tasks", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 32.dp, bottom = 4.dp))
                }
                items(open, key = { it.id }) { t ->
                    Card(
                        Modifier.fillMaxWidth().padding(vertical = 3.dp)
                            .clickable(enabled = running == null) { nav.navigate(Routes.start(t.id)) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Row(Modifier.padding(start = 4.dp, end = 16.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            // Tick a task done straight from Home; it moves to Completed in Plan.
                            androidx.compose.material3.Checkbox(checked = false, onCheckedChange = { vm.toggleTask(t) })
                            Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                                Text(t.title, style = MaterialTheme.typography.bodyLarge)
                                if (t.status == TaskStatus.DOING) Text("In progress", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                            if (running == null) Icon(Icons.Outlined.PlayArrow, "Start", tint = h.color.asColor())
                        }
                    }
                }
            }
        }
    }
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
            androidx.compose.material3.HorizontalDivider()
            DropdownMenuItem(leadingIcon = { Icon(Icons.Outlined.Add, null) }, text = { Text("New project") },
                onClick = { open = false; nav.navigate(Routes.PROJECTS + "?create=1") })
            DropdownMenuItem(leadingIcon = { Icon(Icons.Outlined.FolderSpecial, null) }, text = { Text("All projects") },
                onClick = { open = false; nav.navigate(Routes.PROJECTS) })
        }
    }
}
