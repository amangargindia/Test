package app.focusproject.ui.screens

import app.focusproject.ui.many
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.SubdirectoryArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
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
import app.focusproject.data.DependencyCriteria
import app.focusproject.data.Habit
import app.focusproject.data.Repository
import app.focusproject.data.RewardTarget
import app.focusproject.data.TaskItem
import app.focusproject.data.TaskStatus
import app.focusproject.data.Unlocks
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ColorDot
import app.focusproject.ui.EmptyState
import app.focusproject.ui.HGap
import app.focusproject.ui.asColor
import app.focusproject.ui.backOrHome
import app.focusproject.ui.formatDuration

/**
 * The whole project laid out in steps: step 1 is what can be done now, each later step is what its
 * tasks wait on finishing. Plan tasks in any phase in advance and chain them here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoadmapScreen(vm: AppViewModel, nav: NavHostController) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val phases by vm.phases.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val deps by vm.dependencies.collectAsStateWithLifecycle()
    val locks by vm.locks.collectAsStateWithLifecycle()
    val times by vm.taskTimes.collectAsStateWithLifecycle()
    val rewards by vm.rewards.collectAsStateWithLifecycle()
    var phaseFilter by remember { mutableStateOf<String?>(null) }
    var edit by app.focusproject.ui.life.rememberOpenOf<TaskItem>()
    var adding by remember { mutableStateOf<Pair<Habit?, List<Repository.DepSpec>>?>(null) }
    var rewardSpot by remember { mutableStateOf<RewardSpot?>(null) }

    val p = project
    val phaseIds = phases.map { it.id }.toSet()
    val phaseName = phases.associate { it.id to it.name }
    // Every habit of the project; with more than one phase, the phase is shown with the name.
    val habits = habitById.values.filter { it.projectId == p?.id && it.deletedAt == null && it.phaseId in phaseIds && (phaseFilter == null || it.phaseId == phaseFilter) }
        .sortedWith(compareBy({ phases.indexOfFirst { ph -> ph.id == it.phaseId } }, { it.sortOrder }))
        .map { if (phases.size > 1) it.copy(name = "${it.name} (${phaseName[it.phaseId]})") else it }
    val tasks = taskById.values.filter { it.projectId == p?.id && it.deletedAt == null && it.phaseId in phaseIds && (phaseFilter == null || it.phaseId == phaseFilter) }
    val steps = remember(tasks, deps) { Unlocks.steps(tasks, deps) }
    val live = deps.filter { it.deletedAt == null }
    val unlocks = live.groupBy({ it.dependsOnTaskId }, { it.taskId })
    val waits = live.groupBy { it.taskId }
    val rewardOf = rewards.filter { it.deletedAt == null }.associateBy { it.targetType to it.targetId }
    val byStep = tasks.groupBy { steps[it.id] ?: 0 }.toSortedMap()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Column { Text("Roadmap"); p?.let { Text(it.name, style = MaterialTheme.typography.bodySmall) } } },
                navigationIcon = { IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                actions = {
                    if (p != null) IconButton(onClick = { rewardSpot = RewardSpot(RewardTarget.PROJECT, p.id, p.name) }) { Icon(Icons.Outlined.EmojiEvents, "Project reward") }
                },
            )
        },
        floatingActionButton = {
            if (habits.isNotEmpty()) ExtendedFloatingActionButton(onClick = { adding = null to emptyList() },
                icon = { Icon(Icons.Outlined.Add, null) }, text = { Text("Plan a task") })
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(phaseFilter == null, { phaseFilter = null }, label = { Text("All phases") })
                    phases.forEach { ph -> FilterChip(phaseFilter == ph.id, { phaseFilter = ph.id }, label = { Text(ph.name) }) }
                }
            }
            item {
                val done = tasks.count { it.status == TaskStatus.DONE }
                val est = tasks.filter { it.status != TaskStatus.DONE }.sumOf { it.estimateMinutes ?: 0 }
                Text("${many(tasks.size, "task")} in ${many(byStep.size, "step")}  ·  $done done" + if (est > 0) "  ·  about ${formatDuration(est * 60_000L)} planned left" else "",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Tap a task to edit it or what it waits on. Use the arrow on a task to plan what comes after it.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (habits.isEmpty()) item { EmptyState(Icons.Outlined.Add, "Nothing to plan yet", "Add a habit in Plan first; tasks go inside habits.") }
            byStep.forEach { (step, list) ->
                item(key = "s$step") {
                    Text(if (step == 0) "Step 1: no waiting" else "Step ${step + 1}: after step $step",
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp))
                }
                items(list.sortedWith(compareBy({ habitById[it.habitId]?.sortOrder ?: 0 }, { it.sortOrder })), key = { it.id }) { t ->
                    val h = habitById[t.habitId]
                    val done = t.status == TaskStatus.DONE
                    val locked = t.id in locks
                    OutlinedCard(Modifier.fillMaxWidth().clickable { edit = t },
                        colors = if (done) CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant) else CardDefaults.outlinedCardColors()) {
                        Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(when { done -> Icons.Outlined.CheckCircle; locked -> Icons.Outlined.Lock; else -> Icons.Outlined.LockOpen }, null,
                                tint = if (done) h?.color?.asColor() ?: MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                            HGap(10)
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    h?.let { ColorDot(it.color.asColor(), 8); HGap(6) }
                                    Text(t.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                                    if (rewardOf[RewardTarget.TASK to t.id] != null) { HGap(4); Icon(Icons.Outlined.EmojiEvents, "Has a reward", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.tertiary) }
                                }
                                val info = buildList {
                                    h?.let { add(it.name + if (phases.size > 1) " · ${phaseName[it.phaseId]}" else "") }
                                    times[t.id]?.focusMs?.takeIf { it > 0 }?.let { add(formatDuration(it)) }
                                    t.estimateMinutes?.let { if (!done) add("est. ${it}m") }
                                    if (!done) t.dueDate?.let { add((if (dueInDays(it) < 0) "overdue " else "due ") + formatDueDate(it)) }
                                }
                                Text(info.joinToString("  ·  "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                waits[t.id]?.let { ws ->
                                    Text("After " + ws.joinToString(", ") { d -> (taskById[d.dependsOnTaskId]?.title ?: "?") + when (d.criteria) {
                                        DependencyCriteria.STARTED -> " (started)"; DependencyCriteria.TIME_SPENT -> " (${d.minutes}m)"; else -> "" } },
                                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                unlocks[t.id]?.let { us ->
                                    Text("Unlocks " + us.mapNotNull { taskById[it]?.takeIf { x -> x.deletedAt == null }?.title }.joinToString(", "),
                                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            IconButton(onClick = { adding = habitById[t.habitId] to listOf(Repository.DepSpec(t.id)) }) {
                                Icon(Icons.Outlined.SubdirectoryArrowRight, "Plan a task after ${t.title}")
                            }
                        }
                    }
                }
            }
            val goals = rewards.filter { it.deletedAt == null && it.projectId == p?.id && it.targetType != RewardTarget.TASK }
            if (goals.isNotEmpty()) {
                item { Text("Rewards", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp)) }
                items(goals, key = { it.id }) { r ->
                    val name = when (r.targetType) {
                        RewardTarget.HABIT -> habitById[r.targetId]?.name; RewardTarget.PHASE -> phaseName[r.targetId]; else -> p?.name
                    } ?: "?"
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.EmojiEvents, null, tint = if (r.earnedAt != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            HGap(10)
                            Column(Modifier.weight(1f)) {
                                Text(r.text)
                                Text("For finishing the ${rewardTargetLabel(r.targetType)} $name" + when {
                                    r.claimedAt != null -> "  ·  taken"; r.earnedAt != null -> "  ·  earned"; else -> "" },
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    edit?.let { t -> TaskEditDialog(vm, p?.id, habits, t, null) { edit = null } }
    adding?.let { (h, pre) ->
        TaskEditDialog(vm, p?.id, habits, null, h?.let { x -> habits.firstOrNull { it.id == x.id } } ?: habits.firstOrNull(), presetDeps = pre) { adding = null }
    }
    rewardSpot?.let { RewardDialog(vm, it) { rewardSpot = null } }
}
