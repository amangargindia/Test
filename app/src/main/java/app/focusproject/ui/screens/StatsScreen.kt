package app.focusproject.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focusproject.data.BreakReason
import app.focusproject.data.SegmentType
import app.focusproject.stats.Period
import app.focusproject.stats.Stats
import app.focusproject.stats.StatsResult
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.BreakColor
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.LabeledValue
import app.focusproject.ui.SectionTitle
import app.focusproject.ui.asColor
import app.focusproject.ui.formatDay
import app.focusproject.ui.formatDuration
import app.focusproject.ui.formatHours
import app.focusproject.ui.formatTime
import app.focusproject.ui.rememberNow
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(vm: AppViewModel) {
    var period by remember { mutableStateOf(Period.WEEK) }
    var anchor by remember { mutableStateOf(LocalDate.now()) }
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val phase by vm.selectedPhase.collectAsStateWithLifecycle()
    val phases by vm.phases.collectAsStateWithLifecycle()
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val reviews by vm.reviews.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val now = rememberNow(30_000)

    val allRows by remember { vm.repo.dao.observeSegmentRows(0, Long.MAX_VALUE) }.collectAsState(emptyList())
    val scoped = remember(allRows, period, project?.id, phase?.id) {
        when (period) {
            Period.PHASE -> allRows.filter { it.phaseId == phase?.id }
            Period.PROJECT -> allRows.filter { it.projectId == project?.id }
            else -> allRows
        }
    }
    val window = remember(period, anchor, scoped, now) {
        if (period == Period.PHASE || period == Period.PROJECT) Stats.spanOf(scoped, now) else Stats.window(period, anchor)
    }
    val result = remember(scoped, sessions, reviews, window, now) { Stats.compute(scoped, sessions, reviews, window, now) }
    val streaks = remember(allRows, now) { Stats.streaks(allRows, now = now) }

    Scaffold(topBar = { TopAppBar(title = { Text("Statistics") }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Period.entries.forEach { p -> FilterChip(p == period, { period = p }, label = { Text(p.label) }) }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val timeBased = period != Period.PHASE && period != Period.PROJECT
                if (timeBased) IconButton(onClick = { anchor = Stats.shift(period, anchor, -1) }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Previous") }
                Text(
                    when (period) {
                        Period.DAY -> formatDay(anchor)
                        Period.WEEK -> "${window.startDate.format(DateTimeFormatter.ofPattern("d MMM"))} to ${window.endDate.format(DateTimeFormatter.ofPattern("d MMM yyyy"))}"
                        Period.MONTH -> anchor.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
                        Period.YEAR -> anchor.year.toString()
                        Period.PHASE -> (phase?.name ?: "No phase") + " · ${project?.name ?: ""}"
                        Period.PROJECT -> project?.name ?: "No project"
                    },
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (timeBased) IconButton(onClick = { anchor = Stats.shift(period, anchor, 1) }, enabled = Stats.window(period, anchor).to < System.currentTimeMillis()) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Next")
                }
            }
            if (period == Period.PHASE && phases.size > 1) {
                Text("Showing the selected phase. Change it on the Focus or Plan tab.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Gap()
            }

            SummaryCard(result, streaks)

            when (period) {
                Period.DAY -> {
                    SectionTitle("Timeline")
                    DayTimeline(result, habitById.mapValues { it.value.color.asColor() })
                }
                Period.YEAR -> {
                    SectionTitle("Focus per month")
                    val months = result.byDay.groupBy { it.first.monthValue }.toSortedMap().map { (m, v) ->
                        java.time.Month.of(m).name.take(3).lowercase().replaceFirstChar { it.uppercase() } to v.sumOf { it.second }
                    }
                    BarChart(months, MaterialTheme.colorScheme.primary)
                    SectionTitle("Every day")
                    Heatmap(result.byDay, MaterialTheme.colorScheme.primary)
                }
                Period.MONTH -> {
                    SectionTitle("Focus per day")
                    BarChart(result.byDay.map { it.first.dayOfMonth.toString() to it.second }, MaterialTheme.colorScheme.primary, labelEvery = 5)
                    SectionTitle("Calendar")
                    Heatmap(result.byDay, MaterialTheme.colorScheme.primary)
                }
                else -> {
                    SectionTitle("Focus per day")
                    val fmt = if (result.byDay.size <= 7) DateTimeFormatter.ofPattern("EEE") else DateTimeFormatter.ofPattern("d/M")
                    BarChart(result.byDay.map { it.first.format(fmt) to it.second }, MaterialTheme.colorScheme.primary,
                        labelEvery = maxOf(1, result.byDay.size / 7))
                }
            }

            if (result.byHabit.isNotEmpty()) {
                SectionTitle("By habit")
                HBars(result.byHabit.map { (id, ms) -> Triple(habitById[id]?.name ?: "Deleted habit", ms, habitById[id]?.color?.asColor() ?: Color.Gray) }, result.focusMs)
            }
            if (period == Period.PROJECT && result.byPhase.size > 1) {
                SectionTitle("By phase")
                val names = phases.associate { it.id to it.name }
                HBars(result.byPhase.map { (id, ms) -> Triple(names[id] ?: "Phase", ms, MaterialTheme.colorScheme.tertiary) }, result.focusMs)
            }
            if (result.byTask.isNotEmpty()) {
                SectionTitle("Top tasks")
                HBars(result.byTask.take(8).map { (id, ms) ->
                    val t = taskById[id]
                    Triple(t?.title ?: "Deleted task", ms, habitById[t?.habitId]?.color?.asColor() ?: Color.Gray)
                }, result.focusMs)
            }
            if (result.breakReasons.isNotEmpty()) {
                SectionTitle("Break reasons")
                HBars(result.breakReasons.map { (k, n, ms) -> Triple("${BreakReason.of(k)?.label ?: k} ($n)", ms, BreakColor) }, result.breakMs)
            }
            if (result.avgFocus != null) {
                SectionTitle("Session ratings")
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        LabeledValue("Focus", "%.1f".format(result.avgFocus))
                        LabeledValue("Energy", "%.1f".format(result.avgEnergy))
                        LabeledValue("Satisfaction", "%.1f".format(result.avgSatisfaction))
                    }
                }
            }
            Gap(32)
        }
    }
}

@Composable
private fun SummaryCard(r: StatsResult, streaks: Pair<Int, Int>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                LabeledValue("Focus", formatDuration(r.focusMs), Modifier.weight(1f))
                LabeledValue("Breaks", formatDuration(r.breakMs), Modifier.weight(1f))
                LabeledValue("Sessions", "${r.sessionCount}", Modifier.weight(1f))
            }
            Gap(16)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                LabeledValue("Focus ratio", "${(r.focusRatio * 100).toInt()}%", Modifier.weight(1f))
                LabeledValue("Avg session", formatDuration(r.avgSessionMs), Modifier.weight(1f))
                LabeledValue("Goals met", r.goalRate?.let { "${(it * 100).toInt()}%" } ?: "None", Modifier.weight(1f))
            }
            Gap(16)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                LabeledValue("Active days", "${r.activeDays}", Modifier.weight(1f))
                LabeledValue("Streak", "${streaks.first} d", Modifier.weight(1f))
                LabeledValue("Best streak", "${streaks.second} d", Modifier.weight(1f))
            }
            r.bestDay?.let {
                Gap(12)
                Text("Best day: ${formatDay(it.first)}, ${formatDuration(it.second)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun BarChart(data: List<Pair<String, Long>>, color: Color, labelEvery: Int = 1) {
    val max = (data.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1L)
    val grid = MaterialTheme.colorScheme.outlineVariant
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Peak ${formatHours(max)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Gap(8)
            Canvas(Modifier.fillMaxWidth().height(140.dp)) {
                val n = data.size.coerceAtLeast(1)
                val slot = size.width / n
                val bw = (slot * 0.66f).coerceAtMost(40.dp.toPx())
                drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
                data.forEachIndexed { i, (_, v) ->
                    val h = size.height * v / max
                    if (h > 0) drawRoundRect(color, Offset(i * slot + (slot - bw) / 2, size.height - h), Size(bw, h), CornerRadius(4.dp.toPx()))
                }
            }
            Gap(4)
            Row(Modifier.fillMaxWidth()) {
                data.forEachIndexed { i, (label, _) ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (i % labelEvery == 0) Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun HBars(items: List<Triple<String, Long, Color>>, total: Long) {
    val max = (items.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1L)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            items.forEach { (label, ms, c) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${formatDuration(ms)}  ${if (total > 0) (ms * 100 / total) else 0}%", style = MaterialTheme.typography.labelMedium)
                }
                Gap(4)
                Box(Modifier.fillMaxWidth().height(8.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))) {
                    Box(Modifier.fillMaxWidth(ms.toFloat() / max).height(8.dp).background(c, RoundedCornerShape(4.dp)))
                }
                Gap(10)
            }
        }
    }
}

/** A month or year of days as a contribution-style grid, one column per week. */
@Composable
fun Heatmap(days: List<Pair<LocalDate, Long>>, color: Color) {
    if (days.isEmpty()) return
    val max = (days.maxOf { it.second }).coerceAtLeast(1L)
    val empty = MaterialTheme.colorScheme.surfaceVariant
    val first = days.first().first
    val offset = first.dayOfWeek.value - 1
    val weeks = (days.size + offset + 6) / 7
    Card(Modifier.fillMaxWidth()) {
        Box(Modifier.padding(16.dp).horizontalScroll(rememberScrollState())) {
            Canvas(Modifier.width((weeks * 14).dp).height((7 * 14).dp)) {
                val cell = 12.dp.toPx(); val step = 14.dp.toPx()
                days.forEachIndexed { i, (_, v) ->
                    val idx = i + offset
                    val x = (idx / 7) * step; val y = (idx % 7) * step
                    val c = if (v == 0L) empty else color.copy(alpha = 0.25f + 0.75f * v / max)
                    drawRoundRect(c, Offset(x, y), Size(cell, cell), CornerRadius(2.dp.toPx()))
                }
            }
        }
    }
}

@Composable
private fun DayTimeline(r: StatsResult, habitColors: Map<String, Color>) {
    if (r.segments.isEmpty()) {
        Text("Nothing recorded on this day.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val start = r.segments.minOf { it.start }
    val end = r.segments.maxOf { it.end }
    val span = (end - start).coerceAtLeast(1L)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Canvas(Modifier.fillMaxWidth().height(36.dp)) {
                r.segments.forEach { c ->
                    val x = size.width * (c.start - start) / span
                    val w = (size.width * c.ms / span).coerceAtLeast(2f)
                    val col = if (c.row.type == SegmentType.BREAK) BreakColor else habitColors[c.row.habitId] ?: Color.Gray
                    drawRect(col, Offset(x, 0f), Size(w, size.height))
                }
            }
            Gap(4)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(start), style = MaterialTheme.typography.labelSmall)
                Text(formatTime(end), style = MaterialTheme.typography.labelSmall)
            }
            Gap(8)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(12.dp).height(12.dp).background(MaterialTheme.colorScheme.primary)); HGap(6)
                Text("Focus (habit colour)", style = MaterialTheme.typography.labelSmall); HGap(16)
                Box(Modifier.width(12.dp).height(12.dp).background(BreakColor)); HGap(6)
                Text("Break", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
