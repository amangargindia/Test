package app.focusproject.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.data.TaskItem
import app.focusproject.data.TaskStatus
import app.focusproject.stats.DayTotals
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.Routes
import app.focusproject.ui.SectionTitle
import app.focusproject.ui.asColor
import app.focusproject.ui.backOrHome
import app.focusproject.ui.formatDuration
import app.focusproject.ui.rememberNow
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * A month calendar: each day is shaded by the time focused on it (a heat map), and marked when
 * tasks are due. Tap a day to see what is planned for it, what was finished and how long was spent.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(vm: AppViewModel, nav: NavHostController, start: String? = null) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    var selected by rememberSaveable { mutableStateOf(start?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today) }
    var month by remember { mutableStateOf(YearMonth.from(selected)) }
    val zone = ZoneId.systemDefault()
    val weeks = remember(month) { DayTotals.grid(month) }
    val from = weeks.first().first()
    val to = weeks.last().last()
    val rows by remember(from, to) {
        vm.repo.dao.observeSegmentRows(from.atStartOfDay(zone).toInstant().toEpochMilli(), to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
    }.collectAsState(emptyList())
    val now = rememberNow(60_000)
    val pid = project?.id
    val focus = remember(rows, pid, from, to, now) { DayTotals.focusByDay(rows.filter { it.projectId == pid }, from, to, now) }
    val tasks = remember(taskById, pid) { taskById.values.filter { it.projectId == pid && it.deletedAt == null } }
    val due = remember(tasks) { DayTotals.dueByDay(tasks) }
    val done = remember(tasks) { DayTotals.doneByDay(tasks) }
    val prefChanges by vm.app.prefs.changes.collectAsState()
    val off = remember(prefChanges) { app.focusproject.data.OffDays.load(vm.app.prefs) }
    var offAsk by remember { mutableStateOf(false) }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Calendar") },
            navigationIcon = { IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
            actions = { TextButton(onClick = { selected = today; month = YearMonth.from(today) }) { Text("Today") } })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 48.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.Outlined.ChevronLeft, "Previous month") }
                    Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), Modifier.weight(1f), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = { month = month.plusMonths(1) }) { Icon(Icons.Outlined.ChevronRight, "Next month") }
                }
                Row(Modifier.fillMaxWidth()) {
                    java.time.DayOfWeek.entries.forEach { d ->
                        Text(d.getDisplayName(TextStyle.NARROW, Locale.getDefault()), Modifier.weight(1f), textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Gap(4)
            }
            items(weeks, key = { it.first().toString() }) { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { d ->
                        DayCell(d, inMonth = d.month == month.month, isToday = d == today, isSelected = d == selected,
                            level = DayTotals.level(focus[d] ?: 0L),
                            dueOpen = due[d].orEmpty().count { it.status != TaskStatus.DONE },
                            overdue = d.isBefore(today) && due[d].orEmpty().any { it.status != TaskStatus.DONE },
                            off = off[d], modifier = Modifier.weight(1f)) {
                            selected = d
                            if (d.month != month.month) month = YearMonth.from(d)
                        }
                    }
                }
            }
            item { Legend() }
            item {
                val ms = focus[selected] ?: 0L
                SectionTitle(selected.format(DateTimeFormatter.ofPattern("EEEE d MMMM")))
                Text(if (ms > 0) "Focused ${formatDuration(ms)}" else if (selected.isAfter(today)) "Not yet" else "No focus time",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                app.focusproject.ui.life.OffBanner(vm.app, selected, Modifier.padding(vertical = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { vm.openLife("life/day/${selected.toEpochDay()}") }) { Icon(Icons.Outlined.WbTwilight, null, Modifier.size(18.dp)); Text("  The whole day") }
                    if (selected !in off) TextButton(onClick = { offAsk = true }) { Icon(app.focusproject.ui.life.OffIcon, null, Modifier.size(18.dp)); Text("  Make it an off day") }
                }
            }
            val dueHere = due[selected].orEmpty().sortedBy { it.status == TaskStatus.DONE }
            val doneHere = done[selected].orEmpty().filter { t -> dueHere.none { it.id == t.id } }
            if (dueHere.isEmpty() && doneHere.isEmpty()) item {
                Text("Nothing is due on this day. Give a task a due date in Plan to see it here.", Modifier.padding(vertical = 12.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (dueHere.isNotEmpty()) item { SectionTitle("Due") }
            items(dueHere, key = { "d" + it.id }) { t -> TaskLine(t, habitById[t.habitId]?.name, habitById[t.habitId]?.color?.asColor()) { nav.navigate(Routes.task(t.id)) } }
            if (doneHere.isNotEmpty()) item { SectionTitle("Finished") }
            items(doneHere, key = { "f" + it.id }) { t -> TaskLine(t, habitById[t.habitId]?.name, habitById[t.habitId]?.color?.asColor()) { nav.navigate(Routes.task(t.id)) } }
        }
    }
    if (offAsk) app.focusproject.ui.life.OffSheet(vm.app, selected) { offAsk = false }
}

/** The shade for a heat level, from the theme's primary colour. */
@Composable
fun heatColor(level: Int): Color {
    val p = MaterialTheme.colorScheme.primary
    return when (level) {
        0 -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        1 -> p.copy(alpha = 0.22f)
        2 -> p.copy(alpha = 0.42f)
        3 -> p.copy(alpha = 0.68f)
        else -> p
    }
}

@Composable
private fun DayCell(d: LocalDate, inMonth: Boolean, isToday: Boolean, isSelected: Boolean, level: Int, dueOpen: Int, overdue: Boolean, off: String?,
                    modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    var m = modifier.padding(2.dp).aspectRatio(1f).clip(shape).background(if (off != null && level == 0) app.focusproject.ui.life.offTint() else heatColor(level)).clickable(onClick = onClick)
    if (isSelected) m = m.border(2.dp, scheme.tertiary, shape) else if (isToday) m = m.border(1.5.dp, scheme.primary, shape)
    Box(m, contentAlignment = Alignment.Center) {
        if (off != null) Icon(app.focusproject.ui.life.OffIcon, "Off day: $off", Modifier.align(Alignment.TopEnd).padding(3.dp).size(13.dp), tint = if (level >= 3) scheme.onPrimary else scheme.tertiary)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${d.dayOfMonth}", style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                color = when {
                    level >= 3 -> scheme.onPrimary
                    !inMonth -> scheme.onSurfaceVariant.copy(alpha = 0.45f)
                    else -> scheme.onSurface
                })
            if (dueOpen > 0) Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(minOf(dueOpen, 3)) {
                    Box(Modifier.size(5.dp).clip(CircleShape).background(if (overdue) scheme.error else if (level >= 3) scheme.onPrimary else scheme.tertiary))
                }
            }
        }
    }
}

@Composable
private fun Legend() {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
        Text("Less", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        HGap(4)
        (0..4).forEach { Box(Modifier.padding(1.dp).size(12.dp).clip(RoundedCornerShape(3.dp)).background(heatColor(it))) }
        HGap(4)
        Text("More focus", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        HGap(12)
        Box(Modifier.size(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiary))
        HGap(4)
        Text("Due", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        HGap(12)
        Icon(app.focusproject.ui.life.OffIcon, null, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.tertiary)
        HGap(3)
        Text("Off", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TaskLine(t: TaskItem, habit: String?, color: Color?, onClick: () -> Unit) {
    val finished = t.status == TaskStatus.DONE
    Card(Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (finished) Icons.Outlined.CheckCircle else if (t.dueDate != null) Icons.Outlined.Event else Icons.Outlined.RadioButtonUnchecked, null,
                tint = color ?: MaterialTheme.colorScheme.primary)
            HGap(10)
            Column(Modifier.weight(1f)) {
                Text(t.title, style = MaterialTheme.typography.bodyLarge, textDecoration = if (finished) TextDecoration.LineThrough else null)
                habit?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}
