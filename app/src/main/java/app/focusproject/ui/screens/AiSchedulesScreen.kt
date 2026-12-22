package app.focusproject.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import app.focusproject.ui.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.ai.AiScheduler
import app.focusproject.data.AiRepeat
import app.focusproject.data.AiSchedule
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.backOrHome
import java.text.DateFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Date

/** AI tasks that run by themselves at set times, with the daily advice first. Each fires as an alarm-priority notification. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiSchedulesScreen(vm: AppViewModel, nav: NavHostController) {
    val list by vm.aiSchedules.collectAsStateWithLifecycle()
    val sorted = remember(list) { list.sortedWith(compareBy({ it.kind != AiScheduler.ADVICE }, { it.minuteOfDay })) }
    var editing by remember { mutableStateOf<AiSchedule?>(null) }
    var creating by remember { mutableStateOf(false) }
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
                                Text(AiScheduler.describe(s) + (s.nextRunAt?.takeIf { s.enabled }?.let { " · next " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it)) } ?: ""),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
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
    if (creating || editing != null) ScheduleDialog(editing, onDismiss = { creating = false; editing = null }) { s -> save(s); creating = false; editing = null }
    deleting?.let { s ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete \"${s.title}\"?") }, text = { Text("It stops running and goes to the recycle bin, where you can put it back.") },
            confirmButton = { TextButton(onClick = { vm.run { app.focusproject.life.Bin.schedule(vm.app, s) }; deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } })
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ScheduleDialog(existing: AiSchedule?, onDismiss: () -> Unit, onSave: (AiSchedule) -> Unit) {
    val advice = existing?.kind == AiScheduler.ADVICE
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var prompt by remember { mutableStateOf(existing?.prompt ?: "") }
    var repeat by remember { mutableStateOf(existing?.repeat ?: AiRepeat.DAILY) }
    var days by remember { mutableStateOf(existing?.days ?: 0) }
    var day by remember { mutableStateOf(existing?.onceDay ?: LocalDate.now().toEpochDay()) }
    val time = rememberTimePickerState((existing?.minuteOfDay ?: 20 * 60) / 60, (existing?.minuteOfDay ?: 20 * 60) % 60, android.text.format.DateFormat.is24HourFormat(LocalContext.current))
    var pickDate by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New scheduled task" else "Edit ${existing.title}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (!advice) {
                    OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
                    Gap(4)
                    OutlinedTextField(prompt, { prompt = it }, Modifier.fillMaxWidth(), label = { Text("What should the AI do then?") }, minLines = 3,
                        placeholder = { Text("Check today's KPIs, tell me which are missing, and plan tomorrow morning") })
                    Gap()
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(AiRepeat.ONCE to "Once", AiRepeat.DAILY to "Every day", AiRepeat.WEEKDAYS to "Weekdays", AiRepeat.WEEKLY to "Some days")
                            .forEach { (k, l) -> FilterChip(repeat == k, { repeat = k }, label = { Text(l) }) }
                    }
                    if (repeat == AiRepeat.WEEKLY) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        DayOfWeek.entries.forEach { d ->
                            val bit = 1 shl (d.value - 1)
                            FilterChip(days and bit != 0, { days = days xor bit }, label = { Text(d.name.take(2).lowercase().replaceFirstChar { it.uppercase() }) })
                        }
                    }
                    if (repeat == AiRepeat.ONCE) OutlinedButton(onClick = { pickDate = true }) { Text(LocalDate.ofEpochDay(day).toString()) }
                }
                TimePicker(time)
            }
        },
        confirmButton = {
            TextButton(enabled = advice || (title.isNotBlank() && prompt.isNotBlank() && (repeat != AiRepeat.WEEKLY || days != 0)), onClick = {
                val base = existing ?: AiSchedule(title = "", prompt = "")
                onSave(base.copy(title = title.trim().ifBlank { base.title }, prompt = prompt.trim().ifBlank { base.prompt }, repeat = if (advice) AiRepeat.DAILY else repeat,
                    days = days, onceDay = if (repeat == AiRepeat.ONCE) day else null, minuteOfDay = time.hour * 60 + time.minute, enabled = true))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (pickDate) {
        val st = rememberDatePickerState(initialSelectedDateMillis = LocalDate.ofEpochDay(day).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(onDismissRequest = { pickDate = false }, confirmButton = {
            TextButton(onClick = { st.selectedDateMillis?.let { day = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay() }; pickDate = false }) { Text("Set") }
        }) { DatePicker(st) }
    }
}
