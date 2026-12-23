package app.focusproject.ui.screens

import app.focusproject.ui.many
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ViewTimeline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.data.SegmentRow
import app.focusproject.data.SegmentType
import app.focusproject.data.TaskItem
import app.focusproject.data.TaskStatus
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ColorDot
import app.focusproject.ui.EmptyState
import app.focusproject.ui.HGap
import app.focusproject.ui.asColor
import app.focusproject.ui.backOrHome
import app.focusproject.ui.formatDuration
import app.focusproject.ui.rememberNow
import app.focusproject.ui.rememberWorked
import app.focusproject.ui.toLocalDate
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** One stretch of focus or break, with what it was for. */
private data class Block(val start: Long, val end: Long, val focus: Boolean, val taskId: String, val habitId: String)

/** A task's place on the timeline. */
private data class TaskSpan(val taskId: String, val first: Long, val last: Long, val focusMs: Long, val worked: Set<LocalDate>)

private class TimelinePage(val byDay: Map<LocalDate, List<Block>>, val spans: List<TaskSpan>)

private fun timelinePage(rows: List<SegmentRow>, tasks: Map<String, TaskItem>, from: Long, now: Long, zone: ZoneId): TimelinePage {
    val blocks = rows.mapNotNull { r -> val end = r.endedAt ?: now; if (end < from) null else Block(maxOf(r.startedAt, from), end, r.type == SegmentType.FOCUS, r.taskId, r.habitId) }
    // A block over midnight is split so each day shows its own part.
    val days = HashMap<LocalDate, MutableList<Block>>()
    blocks.forEach { b ->
        var start = b.start
        while (start < b.end) {
            val d = start.toLocalDate(); val dayEnd = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            days.getOrPut(d) { ArrayList() } += b.copy(start = start, end = minOf(b.end, dayEnd)); start = dayEnd
        }
    }
    val spans = blocks.filter { it.focus }.groupBy { it.taskId }.map { (id, l) ->
        val t = tasks[id]; val end = l.maxOf { it.end }
        TaskSpan(id, l.minOf { it.start }, maxOf(t?.completedAt?.takeIf { t.status == TaskStatus.DONE } ?: end, end), l.sumOf { it.end - it.start }, l.mapTo(HashSet()) { it.start.toLocalDate() })
    }.sortedBy { it.first }
    return TimelinePage(days.toSortedMap(compareByDescending { it }), spans)
}

/**
 * When the work happened: each day as a 24-hour strip of focus coloured by habit, and each task as a
 * bar from when it was first worked on to when it was finished.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimelineScreen(vm: AppViewModel, nav: NavHostController) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val now = rememberNow(60_000)
    var range by remember { mutableIntStateOf(1) } // 0 today, 1 week, 2 month, 3 whole project
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    val from = when (range) {
        0 -> today.atStartOfDay(zone).toInstant().toEpochMilli()
        1 -> today.minusDays(6).atStartOfDay(zone).toInstant().toEpochMilli()
        2 -> today.minusDays(29).atStartOfDay(zone).toInstant().toEpochMilli()
        else -> 0L
    }
    val rows by remember(project?.id, from) { vm.repo.dao.observeRowsOf(project?.id ?: "", from, Long.MAX_VALUE) }.collectAsState(emptyList())
    // Only a running session needs the clock.
    val tick = if (rows.any { it.endedAt == null }) now else 0L
    val page by rememberWorked(TimelinePage(emptyMap(), emptyList()), rows, taskById, from, tick) { timelinePage(rows, taskById, from, System.currentTimeMillis(), zone) }
    val byDay = page.byDay; val spans = page.spans
    val axisStart = spans.minOfOrNull { it.first } ?: from
    val axisEnd = maxOf(now, spans.maxOfOrNull { it.last } ?: now)
    val track = MaterialTheme.colorScheme.surfaceVariant
    val breakColor = MaterialTheme.colorScheme.outlineVariant
    val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM")

    Scaffold(topBar = {
        TopAppBar(title = { Text("Timeline") },
            navigationIcon = { IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } })
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Today", "7 days", "30 days", "Whole project").forEachIndexed { i, l -> FilterChip(range == i, { range = i }, label = { Text(l) }) }
                }
            }
            if (byDay.isEmpty()) item { EmptyState(Icons.Outlined.ViewTimeline, "No sessions in this range", "Start a timer on a task and it appears here.") }
            if (spans.isNotEmpty()) {
                item { Text("Tasks", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp)) }
                item {
                    Text("Each bar runs from the first session to when the task was finished (or the latest session). Darker marks are the days worked.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(spans, key = { "t" + it.taskId }) { sp ->
                    val t = taskById[sp.taskId]
                    val h = t?.habitId?.let { habitById[it] }
                    val color = h?.color?.asColor() ?: MaterialTheme.colorScheme.primary
                    val calendarDays = ChronoUnit.DAYS.between(sp.first.toLocalDate(), sp.last.toLocalDate()) + 1
                    val desc = "${t?.title}: ${formatDuration(sp.focusMs)} of focus over ${many(sp.worked.size, "day")}, " +
                        "from ${sp.first.toLocalDate().format(dayFmt)} to ${sp.last.toLocalDate().format(dayFmt)}"
                    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = desc }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ColorDot(color, 8); HGap(6)
                            Text(t?.title ?: "Deleted task", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(formatDuration(sp.focusMs), style = MaterialTheme.typography.labelLarge)
                        }
                        Canvas(Modifier.fillMaxWidth().height(14.dp).padding(vertical = 2.dp)) {
                            val span = (axisEnd - axisStart).coerceAtLeast(1).toFloat()
                            fun x(ms: Long) = (ms - axisStart) / span * size.width
                            drawRoundRect(track, size = size, cornerRadius = CornerRadius(4f, 4f))
                            val x0 = x(sp.first); val x1 = maxOf(x(sp.last), x0 + 4f)
                            drawRoundRect(color.copy(alpha = 0.35f), Offset(x0, 0f), Size(x1 - x0, size.height), CornerRadius(4f, 4f))
                            sp.worked.forEach { d ->
                                val ds = d.atStartOfDay(zone).toInstant().toEpochMilli()
                                val a = x(maxOf(ds, sp.first)); val b = maxOf(x(minOf(ds + 86_400_000L, sp.last)), a + 3f)
                                drawRect(color, Offset(a, 0f), Size(b - a, size.height))
                            }
                        }
                        Text("${sp.first.toLocalDate().format(dayFmt)} to ${sp.last.toLocalDate().format(dayFmt)}  ·  ${many(calendarDays.toInt(), "day")}, worked on ${sp.worked.size}" +
                            if (t?.status == TaskStatus.DONE) "  ·  finished" else "",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (byDay.isNotEmpty()) {
                item { Text("Days", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp)) }
                items(byDay.entries.take(60).toList(), key = { "d" + it.key }) { (day, list) ->
                    val dayStart = day.atStartOfDay(zone).toInstant().toEpochMilli()
                    val focus = list.filter { it.focus }.sumOf { it.end - it.start }
                    val perTask = list.filter { it.focus }.groupBy { it.taskId }.mapValues { e -> e.value.sumOf { it.end - it.start } }.entries.sortedByDescending { it.value }
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Row {
                                Text(if (day == today) "Today" else day.format(dayFmt), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                Text("${formatDuration(focus)} focus", style = MaterialTheme.typography.labelLarge)
                            }
                            Canvas(Modifier.fillMaxWidth().height(22.dp).padding(vertical = 4.dp)) {
                                val w = size.width
                                drawRoundRect(track, size = size, cornerRadius = CornerRadius(4f, 4f))
                                list.forEach { b ->
                                    val a = (b.start - dayStart) / 86_400_000f * w
                                    val e = maxOf((b.end - dayStart) / 86_400_000f * w, a + 2f)
                                    val c = if (b.focus) habitById[b.habitId]?.color?.asColor() ?: Color.Gray else breakColor
                                    drawRect(c, Offset(a, if (b.focus) 0f else size.height * 0.35f), Size(e - a, if (b.focus) size.height else size.height * 0.3f))
                                }
                                listOf(6, 12, 18).forEach { hr -> drawLine(Color.Gray.copy(alpha = 0.5f), Offset(w * hr / 24f, 0f), Offset(w * hr / 24f, size.height), 1f) }
                            }
                            Row {
                                listOf("0", "6", "12", "18", "24").forEachIndexed { i, l ->
                                    Text(l, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f), textAlign = if (i == 4) androidx.compose.ui.text.style.TextAlign.End else null)
                                }
                            }
                            perTask.take(5).forEach { (id, ms) ->
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                                    ColorDot(taskById[id]?.habitId?.let { habitById[it] }?.color?.asColor() ?: Color.Gray, 8); HGap(6)
                                    Text(taskById[id]?.title ?: "Deleted task", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(formatDuration(ms), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
