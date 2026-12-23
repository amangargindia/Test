package app.focusproject.ui.screens

import app.focusproject.ui.life.rememberOpenOf
import androidx.compose.runtime.saveable.rememberSaveable
import app.focusproject.ui.formatTime
import app.focusproject.ui.toLocalDate
import app.focusproject.life.LifeLogic
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.ai.AiScheduler
import app.focusproject.data.AiSchedule
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.backOrHome

/** AI tasks that run by themselves at set times, with the daily advice first. Each fires as an alarm-priority notification. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiSchedulesScreen(vm: AppViewModel, nav: NavHostController) {
    val list by vm.aiSchedules.collectAsStateWithLifecycle()
    val sorted = remember(list) { list.sortedWith(compareBy({ it.kind != AiScheduler.ADVICE }, { it.minuteOfDay })) }
    var editing by rememberOpenOf<AiSchedule>()
    var creating by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<AiSchedule?>(null) }
    fun save(s: AiSchedule) = vm.run { vm.repo.dao.upsertAiSchedule(s.copy(nextRunAt = null, updatedAt = System.currentTimeMillis())); AiScheduler.sync(vm.app) }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Scheduled AI tasks") }, navigationIcon = {
            IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        })
    }, floatingActionButton = { FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Outlined.Add, "New scheduled task") } }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
            item {
                Text("At the time you set, the assistant runs the task on its own (it can act, by its change mode), and you get an " +
                    "alarm-priority notification with its answer. You can also just tell the assistant \"every evening at 9, check my KPIs\".",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Gap()
            }
            items(sorted, key = { it.id }) { s ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Alarm, null, tint = if (s.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            HGap(12)
                            Column(Modifier.weight(1f)) {
                                Text(s.title, style = MaterialTheme.typography.titleSmall)
                                Text(AiScheduler.describe(s) + (s.nextRunAt?.takeIf { s.enabled }?.let { " · next " + LifeLogic.dayWords(it.toLocalDate().toEpochDay()) + " at " + formatTime(it) } ?: ""),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            HGap(12)
                            Switch(s.enabled, { on -> save(s.copy(enabled = on)) })
                        }
                        if (s.kind != AiScheduler.ADVICE) Text(s.prompt, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (s.lastResult.isNotBlank()) {
                            Gap(4)
                            Text("Last: " + s.lastResult.replace(Regex("[*#_`]"), "").take(160), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.clickable(enabled = s.lastChatId != null) { nav.navigate("assistant?chat=${s.lastChatId}") })
                        }
                        Row {
                            TextButton(onClick = { editing = s }) { Icon(Icons.Outlined.Edit, null); HGap(4); Text("Edit") }
                            TextButton(onClick = {
                                vm.run { vm.repo.dao.upsertAiSchedule(s.copy(nextRunAt = System.currentTimeMillis())); AiScheduler.runNow(vm.app) }
                                vm.toast("Running now; a notification follows")
                            }) { Icon(Icons.Outlined.PlayArrow, null); HGap(4); Text("Run now") }
                            if (s.kind != AiScheduler.ADVICE) TextButton(onClick = { deleting = s }) { Icon(Icons.Outlined.Delete, null); HGap(4); Text("Delete") }
                        }
                    }
                }
            }
            item { Gap(80) }
        }
    }
    if (creating || editing != null) ScheduleForm(editing, onDismiss = { creating = false; editing = null }) { s -> save(s); creating = false; editing = null }
    deleting?.let { s ->
        app.focusproject.ui.ConfirmDelete("\"${s.title}\"", onDismiss = { deleting = null }) { vm.run { vm.app.trashBox.schedule(s) } }
    }
}

