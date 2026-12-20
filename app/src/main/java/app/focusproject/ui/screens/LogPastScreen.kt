package app.focusproject.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.Subtask
import app.focusproject.data.TaskItem
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.Routes
import app.focusproject.ui.backOrHome
import app.focusproject.ui.formatDuration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Start and end of a session logged afterwards; an end at or before the start means it ran past midnight. */
internal fun pastSpan(date: LocalDate, start: LocalTime, end: LocalTime, zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Long> {
    val s = date.atTime(start).atZone(zone).toInstant().toEpochMilli()
    val endDate = if (end <= start) date.plusDays(1) else date
    val e = endDate.atTime(end).atZone(zone).toInstant().toEpochMilli()
    return s to e
}

/**
 * Logs time worked without the timer, for a task or one of its subtasks: the day, when it started and ended, and
 * what was done. It becomes a session like any other (stats, calendar, review).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogPastScreen(vm: AppViewModel, nav: NavHostController, taskId: String, subtaskId: String? = null) {
    val task by produceState<TaskItem?>(null, taskId) { value = vm.repo.dao.task(taskId) }
    val subtask by produceState<Subtask?>(null, subtaskId) { value = subtaskId?.let { vm.repo.dao.subtask(it) } }
    val now = remember { LocalTime.now().withSecond(0).withNano(0) }
    val roundedEnd = remember { now.minusMinutes((now.minute % 5).toLong()) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var end by remember { mutableStateOf(roundedEnd) }
    var start by remember { mutableStateOf(roundedEnd.minusMinutes(30)) }
    var goal by remember { mutableStateOf("") }
    LaunchedEffect(subtask?.id) { if (goal.isBlank()) subtask?.let { goal = "Finish: ${it.title}" } }
    var picking by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    // If the start is later than now today, it must have been yesterday (or the user picks another day).
    val (startMs, endMs) = pastSpan(date, start, end)
    val duration = endMs - startMs
    val future = endMs > System.currentTimeMillis() + 60_000
    val timeFmt = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

    Scaffold(topBar = {
        TopAppBar(title = { Text("Log time already worked") }, navigationIcon = {
            IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp).fillMaxSize().imePadding().verticalScroll(rememberScrollState())) {
            Text(task?.title ?: "", style = MaterialTheme.typography.headlineSmall)
            subtask?.let { Text("Subtask: ${it.title}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
            Text("Worked without starting the timer? Enter when it was, and it is logged just as if the timer had run: " +
                "stats, calendar and a review.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Gap(20)
            OutlinedButton(onClick = { picking = "date" }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.CalendarMonth, null); HGap()
                Text(if (date == LocalDate.now()) "Today" else date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)))
            }
            Gap(8)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picking = "start" }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Schedule, null); HGap(); Text("From ${start.format(timeFmt)}")
                }
                OutlinedButton(onClick = { picking = "end" }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Schedule, null); HGap(); Text("To ${end.format(timeFmt)}")
                }
            }
            Gap(8)
            Text("Focus time: ${formatDuration(duration)}" + if (end <= start) " (ends the next day)" else "",
                style = MaterialTheme.typography.titleMedium)
            if (future) Text("That time has not happened yet. Pick an earlier time or day.", color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
            Gap(16)
            OutlinedTextField(goal, { goal = it }, label = { Text("What did you work on?") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            error?.let { Gap(8); Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            Gap(24)
            Button(
                enabled = !saving && task != null && goal.isNotBlank() && !future && duration > 0,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                onClick = {
                    saving = true; error = null
                    vm.run {
                        try {
                            val s = vm.repo.logPastSession(taskId, startMs, endMs, goal, subtaskId)
                            nav.navigate(Routes.review(s.id)) { popUpTo(Routes.HOME) }
                        } catch (t: Throwable) {
                            error = t.message ?: "Could not log this time"
                        } finally { saving = false }
                    }
                },
            ) { Icon(Icons.Outlined.History, null); HGap(); Text("Log ${formatDuration(duration)}") }
        }
    }

    when (picking) {
        "date" -> {
            val state = rememberDatePickerState(
                initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
                selectableDates = object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long) =
                        !Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate().isAfter(LocalDate.now())
                },
            )
            DatePickerDialog(onDismissRequest = { picking = null },
                confirmButton = {
                    TextButton(onClick = {
                        state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                        picking = null
                    }) { Text("Set") }
                },
                dismissButton = { TextButton(onClick = { picking = null }) { Text("Cancel") } }) { DatePicker(state) }
        }
        "start", "end" -> {
            val initial = if (picking == "start") start else end
            val ctx = LocalContext.current
            val state = rememberTimePickerState(initial.hour, initial.minute, android.text.format.DateFormat.is24HourFormat(ctx))
            AlertDialog(
                onDismissRequest = { picking = null },
                title = { Text(if (picking == "start") "Started at" else "Ended at") },
                text = { Column(horizontalAlignment = Alignment.CenterHorizontally) { TimePicker(state) } },
                confirmButton = {
                    TextButton(onClick = {
                        val t = LocalTime.of(state.hour, state.minute)
                        if (picking == "start") start = t else end = t
                        picking = null
                    }) { Text("Set") }
                },
                dismissButton = { TextButton(onClick = { picking = null }) { Text("Cancel") } },
            )
        }
    }
}
