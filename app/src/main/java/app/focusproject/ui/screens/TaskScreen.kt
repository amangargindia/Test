package app.focusproject.ui.screens

import app.focusproject.ui.many
import androidx.compose.foundation.layout.Box
import app.focusproject.ui.glide
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.data.DependencyCriteria
import app.focusproject.data.TaskStatus
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.life.planIt
import app.focusproject.ui.life.InLife
import androidx.compose.material.icons.outlined.EditCalendar
import app.focusproject.ui.EmptyState
import app.focusproject.ui.HGap
import app.focusproject.ui.Routes
import app.focusproject.ui.asColor
import app.focusproject.ui.backOrHome
import app.focusproject.ui.formatDuration

/**
 * Everything about one task in one place: its status, time and dependencies, its notebook and its
 * flashcards. Notes and cards made here belong to the task, and link back to it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskScreen(vm: AppViewModel, nav: NavHostController, taskId: String, initialTab: String) {
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val times by vm.taskTimes.collectAsStateWithLifecycle()
    val locks by vm.locks.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    val noteCounts by vm.noteCounts.collectAsStateWithLifecycle()
    val cardCounts by vm.cardCounts.collectAsStateWithLifecycle()
    val notes by remember(taskId) { vm.repo.dao.observeNotesOfTask(taskId) }.collectAsState(emptyList())
    var tab by rememberSaveable { mutableIntStateOf(if (initialTab == "cards") 1 else 0) }
    val task = taskById[taskId]
    val habit = task?.habitId?.let { habitById[it] }
    val lock = locks[taskId]
    val time = times[taskId]

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(task?.title ?: "Task", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(habit?.name, time?.focusMs?.takeIf { it > 0 }?.let { formatDuration(it) + " focused" },
                            time?.sessions?.takeIf { it > 0 }?.let { many(it, "session") }).joinToString("  ·  "),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = { IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                actions = {
                    if (task != null) IconButton(onClick = { vm.planIt("task", taskId, task.title) }) { Icon(Icons.Outlined.EditCalendar, "Put it in the calendar") }
                    if (task != null && task.status != TaskStatus.DONE && running == null && lock == null)
                        IconButton(onClick = { nav.navigate("start/$taskId") }) { Icon(Icons.Outlined.PlayArrow, "Start timer", tint = habit?.color?.asColor() ?: MaterialTheme.colorScheme.primary) }
                },
            )
        },
        floatingActionButton = {
            if (tab == 0) ExtendedFloatingActionButton(onClick = { nav.navigate(Routes.note("new", taskId)) },
                icon = { Icon(Icons.Outlined.Add, "New note in notebook") }, text = { Text("Note") })
            else ExtendedFloatingActionButton(onClick = { nav.navigate(Routes.card(null, "new", taskId)) },
                icon = { Icon(Icons.Outlined.Add, "New card") }, text = { Text("Card") })
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (task != null) Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(TaskStatus.TODO to "To do", TaskStatus.DOING to "Doing", TaskStatus.DONE to "Done").forEach { (s, l) ->
                    FilterChip(task.status == s, { vm.run {
                        val unlocked = vm.repo.setTaskStatus(taskId, s)
                        if (unlocked.isNotEmpty()) vm.toast("Unlocked: " + unlocked.joinToString { it.title })
                    } }, label = { Text(l) }, modifier = Modifier.padding(end = 6.dp))
                }
            }
            if (lock != null) Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                HGap(8)
                Text("Unlocks when " + lock.waitingOn.joinToString("; ") { d -> "${taskById[d.dependsOnTaskId]?.title ?: "a task"} ${DependencyCriteria.label(d.criteria, d.minutes)}" },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(tab == 0, { tab = 0 }, text = { Text("Notes (${noteCounts[taskId] ?: 0})") })
                Tab(tab == 1, { tab = 1 }, text = { Text("Flashcards (${cardCounts[taskId] ?: 0})") })
            }
            if (tab == 0) LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp)) {
                item(key = "life") { InLife(vm, remember(taskId) { setOf("task/$taskId") }, Modifier.padding(bottom = 8.dp)) }
                task?.let { t -> item(key = "sources") { LinkedSources(vm, app.focusproject.data.SourceTarget.TASK, taskId, t.projectId) } }
                task?.let { t -> item(key = "mistakes") { LinkedMistakes(vm, nav, t.projectId, t.habitId, taskId) } }
                if (notes.isEmpty()) item {
                    EmptyState(Icons.AutoMirrored.Outlined.MenuBook, "This notebook is empty",
                        "Notes here belong to ${task?.title ?: "this task"}. Write in Markdown or dictate with the microphone.")
                }
                items(notes, key = { it.id }) { n -> Box(glide()) { NoteCard(n, "", null, null) { nav.navigate(Routes.note(n.id)) } } }
            } else TaskCardsPane(vm, nav, taskId, Modifier.fillMaxWidth())
        }
    }
}
