package app.focusproject.ui.screens

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.BoxWithConstraints
import app.focusproject.ui.appear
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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.outlined.ViewTimeline
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focusproject.data.SegmentType
import app.focusproject.stats.Period
import app.focusproject.stats.Stats
import app.focusproject.stats.StatsPage
import app.focusproject.stats.StatsResult
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Bar
import app.focusproject.ui.ChartCard
import app.focusproject.ui.Legend
import app.focusproject.ui.LineChart
import app.focusproject.ui.Routes
import app.focusproject.ui.SegmentedBar
import app.focusproject.ui.Series
import app.focusproject.ui.TapBars
import app.focusproject.stats.Insight
import app.focusproject.stats.Insights
import app.focusproject.data.GoalOutcome
import androidx.navigation.NavHostController
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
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
import kotlinx.coroutines.flow.combine
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(vm: AppViewModel, nav: NavHostController, onBack: (() -> Unit)? = null) {
    var period by rememberSaveable { mutableStateOf(Period.WEEK) }
    var anchor by rememberSaveable { mutableStateOf(LocalDate.now()) }
    app.focusproject.ui.FollowToday(anchor, { it }) { anchor = it }
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val phase by vm.selectedPhase.collectAsStateWithLifecycle()
    val phases by vm.phases.collectAsStateWithLifecycle()
    val reviews by vm.reviews.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val allSessions by vm.sessions.collectAsStateWithLifecycle()
    val offDays = app.focusproject.ui.rememberOffDays(vm.app.prefs)
    val now = rememberNow(30_000)

    // Every period shows the active project only, and only its own stretch of time is read, with the period before it.
    val span = remember(period, anchor) { if (period == Period.PHASE || period == Period.PROJECT) 0L to Long.MAX_VALUE else (Insights.previousWindow(period, anchor)?.from ?: 0L) to Stats.window(period, anchor).to }
    val source by remember(project?.id, span) {
        val id = project?.id ?: ""; val dao = vm.repo.dao
        combine(dao.observeRowsOf(id, span.first, span.second), dao.observeAnswersOf(id, span.first, span.second), dao.observeSpansOf(id)) { rows, answers, every -> StatsPage.Source(id, span, rows, answers, every) }
    }.collectAsState(null)
    // With nothing running the clock changes nothing but the point the last period is compared at.
    val tick = if (source?.rows?.any { it.endedAt == null } == true) now else now / 600_000
    val page by app.focusproject.ui.rememberWorked(vm.lastStats?.takeIf { it.period == period && it.anchor == anchor && it.project == (project?.id ?: "") }, source, allSessions, reviews, taskById, habitById, offDays, phase?.id, period, anchor, tick) {
        val s = source?.takeIf { it.project == (project?.id ?: "") && it.span == span } ?: return@rememberWorked null
        StatsPage.of(s, period, anchor, phase?.id, allSessions.filter { it.projectId == s.project }, reviews, taskById.values.filter { it.projectId == s.project }, habitById.mapValues { it.value.name }, offDays.keys).also { vm.lastStats = it }
    }
    val primary = MaterialTheme.colorScheme.primary
    val habitColor = { id: String -> habitById[id]?.color?.asColor() ?: Color.Gray }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Statistics") }, navigationIcon = { if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } }, actions = {
            TextButton(onClick = { nav.navigate(Routes.TIMELINE) }) { Icon(Icons.Outlined.ViewTimeline, null); HGap(6); Text("Timeline") }
            TextButton(onClick = { nav.navigate(Routes.LOGS) }) { Icon(Icons.Outlined.History, null); HGap(6); Text("Logs") }
        })
    }) { pad ->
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
                        Period.WEEK -> Stats.window(period, anchor).let { w -> "${w.startDate.format(DateTimeFormatter.ofPattern("d MMM"))} to ${w.endDate.format(DateTimeFormatter.ofPattern("d MMM yyyy"))}" }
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

            // Drawn as it was worked out: the charts of a month never stand under the title of a year.
            val p = page ?: return@Column
            val period = p.period; val window = p.window; val result = p.result; val previous = p.previous; val deep = p.deep; val streaks = p.streaks
            offDays.filterKeys { it >= window.startDate && it <= window.endDate }.takeIf { it.isNotEmpty() }?.let { off ->
                app.focusproject.ui.OffDayBanner(if (off.size == 1) off.values.first() else off.values.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.joinToString(", ") { "${it.key} ${it.value}" },
                    Modifier.padding(bottom = 8.dp), if (off.size == 1) "Day off" + (if (period == Period.DAY) "" else ", ${off.keys.first().format(DateTimeFormatter.ofPattern("d MMM"))}") else "${off.size} days off")
            }
            SummaryCard(result, previous, streaks)
            OffDaysCard(vm, vm.app.prefs, offDays)

            if (deep.insights.isNotEmpty()) {
                SectionTitle("Insights")
                deep.insights.forEach { InsightCard(it) }
            }

            when (period) {
                Period.DAY -> {
                    SectionTitle("Timeline")
                    DayTimeline(result, habitById.mapValues { it.value.color.asColor() })
                }
                Period.YEAR -> {
                    val months = result.byDay.groupBy { it.first.monthValue }.toSortedMap().map { (m, v) ->
                        Bar(java.time.Month.of(m).getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()), listOf(primary to v.sumOf { it.second }))
                    }
                    ChartCard("Focus per month") { TapBars(months, ::formatHours) }
                    ChartCard("Every day", "Darker means more focus.") { Heatmap(result.byDay, primary, offDays.keys) }
                }
                else -> {
                    val fmt = when {
                        result.byDay.size <= 7 -> DateTimeFormatter.ofPattern("EEE")
                        result.byDay.size <= 31 -> DateTimeFormatter.ofPattern("d")
                        else -> DateTimeFormatter.ofPattern("d/M")
                    }
                    val order = result.byHabit.map { it.first }
                    val bars = deep.dayHabit.map { (day, parts) ->
                        Bar(day.format(fmt), order.mapNotNull { id -> parts[id]?.let { habitColor(id) to it } },
                            tooltip = "${formatDay(day)}: ${formatDuration(parts.values.sum())}" +
                                parts.entries.sortedByDescending { it.value }.joinToString("") { "\n${habitById[it.key]?.name ?: "Habit"} ${formatDuration(it.value)}" })
                    }
                    ChartCard("Focus per day", "Coloured by habit.") {
                        TapBars(bars, ::formatHours, labelEvery = maxOf(1, bars.size / 8))
                        if (order.size >= 2) { Gap(8); Legend(order.map { (habitById[it]?.name ?: "Habit") to habitColor(it) }) }
                    }
                    if (period == Period.MONTH) ChartCard("Calendar", "Darker means more focus.") { Heatmap(result.byDay, primary, offDays.keys) }
                }
            }

            if (period != Period.DAY && deep.cumulative.size > 2 && result.focusMs > 0) ChartCard("Running total", "Total focus so far in this period.") {
                LineChart(deep.cumulative.map { it.first.format(DateTimeFormatter.ofPattern("d/M")) },
                    listOf(Series("Total", primary, deep.cumulative.map { it.second / 3_600_000f })), { "%.1fh".format(it) }, minY = 0f,
                    labelEvery = maxOf(1, deep.cumulative.size / 5))
            }

            if (result.focusMs > 0) {
                ChartCard("When you focus", "Focus by hour of day.") {
                    TapBars((0 until 24).map { h -> Bar(if (h % 6 == 0) "$h:00" else "", listOf(primary to deep.byHour[h]), tooltip = "$h:00 to ${h + 1}:00: ${formatDuration(deep.byHour[h])}") },
                        ::formatDuration, height = 110)
                }
                if (period != Period.DAY) ChartCard("Average by weekday") {
                    TapBars(deep.byWeekday.map { (d, ms) -> Bar(d.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()), listOf(primary to ms)) },
                        ::formatDuration, height = 110)
                }
                if (result.sessionCount > 0) ChartCard("Session length", "How long your sessions run.") {
                    TapBars(deep.lengths.map { (l, n) -> Bar(l, listOf(primary to n.toLong()), tooltip = "$l: $n session${if (n == 1) "" else "s"}") },
                        { "$it" }, height = 110)
                }
            }

            if (deep.goalCounts.values.sum() > 0) ChartCard("Session goals") {
                SegmentedBar(listOf(
                    Triple("Met", deep.goalCounts[GoalOutcome.YES] ?: 0, primary),
                    Triple("Partly", deep.goalCounts[GoalOutcome.PARTLY] ?: 0, primary.copy(alpha = 0.6f)),
                    Triple("Not met", deep.goalCounts[GoalOutcome.NO] ?: 0, primary.copy(alpha = 0.3f)),
                    Triple("Not reviewed", deep.goalCounts["NONE"] ?: 0, MaterialTheme.colorScheme.outlineVariant),
                ))
            }

            if (deep.ratingTrend.size >= 2) ChartCard("Ratings over time", "Average per day, 1 to 5.") {
                LineChart(deep.ratingTrend.map { it.first.format(DateTimeFormatter.ofPattern("d/M")) }, listOf(
                    Series("Focus", primary, deep.ratingTrend.map { it.second }),
                    Series("Satisfaction", MaterialTheme.colorScheme.tertiary, deep.ratingTrend.map { it.third }),
                ), { "%.1f".format(it) }, minY = 1f, maxY = 5f, labelEvery = maxOf(1, deep.ratingTrend.size / 5))
            }

            if (result.byHabit.isNotEmpty()) {
                SectionTitle("By habit")
                HBars(result.byHabit.map { (id, ms) -> Triple(habitById[id]?.name ?: "Deleted habit", ms, habitColor(id)) }, result.focusMs)
            }
            if (period == Period.PROJECT && result.byPhase.size > 1) {
                SectionTitle("By phase")
                val names = phases.associate { it.id to it.name }
                HBars(result.byPhase.map { (id, ms) -> Triple(names[id] ?: "Phase", ms, primary) }, result.focusMs)
            }
            if (result.byTask.isNotEmpty()) {
                SectionTitle("Top tasks")
                HBars(result.byTask.take(8).map { (id, ms) ->
                    val t = taskById[id]
                    Triple((t?.title ?: "Deleted task") + if (t?.status == app.focusproject.data.TaskStatus.DONE) " (done)" else "", ms, habitColor(t?.habitId ?: ""))
                }, result.focusMs)
            }
            if (result.breakReasons.isNotEmpty()) {
                SectionTitle("Break reasons")
                HBars(result.breakReasons.map { (k, n, ms) -> Triple("${app.focusproject.data.BreakReasons.label(k) ?: k} ($n)", ms, BreakColor) }, result.breakMs)
            }

            if (result.avgFocus != null || deep.tasksCompleted > 0 || deep.cardReviews > 0) {
                SectionTitle("Progress")
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        if (result.avgFocus != null) Row(Modifier.fillMaxWidth()) {
                            LabeledValue("Focus rating", "%.1f".format(result.avgFocus), Modifier.weight(1f))
                            LabeledValue("Energy", "%.1f".format(result.avgEnergy), Modifier.weight(1f))
                            LabeledValue("Satisfaction", "%.1f".format(result.avgSatisfaction), Modifier.weight(1f))
                        }
                        if (deep.tasksCompleted > 0 || deep.cardReviews > 0) {
                            Gap(16)
                            Row(Modifier.fillMaxWidth()) {
                                LabeledValue("Tasks done", "${deep.tasksCompleted}", Modifier.weight(1f))
                                LabeledValue("Time per task", deep.avgTimePerCompletedTaskMs?.let { formatDuration(it) } ?: "None", Modifier.weight(1f))
                                LabeledValue("Card recall", deep.cardRetention?.let { "${(it * 100).toInt()}% of ${deep.cardReviews}" } ?: "None", Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            TextButton(onClick = { nav.navigate(Routes.LOGS) }, modifier = Modifier.padding(vertical = 8.dp)) { Text("See every session in Logs") }
            Gap(24)
        }
    }
}

@Composable
private fun InsightCard(i: Insight) {
    val (icon, tint) = when (i.kind) {
        Insight.Kind.GOOD -> Icons.AutoMirrored.Outlined.TrendingUp to MaterialTheme.colorScheme.primary
        Insight.Kind.WATCH -> Icons.Outlined.ReportProblem to MaterialTheme.colorScheme.error
        Insight.Kind.NEUTRAL -> Icons.Outlined.Lightbulb to MaterialTheme.colorScheme.tertiary
    }
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).appear()) {
        Row(Modifier.padding(16.dp)) {
            Icon(icon, null, tint = tint)
            HGap(12)
            Column {
                Text(i.title, style = MaterialTheme.typography.titleSmall)
                Text(i.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SummaryCard(r: StatsResult, previous: StatsResult?, streaks: Pair<Int, Int>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Focus", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(formatDuration(app.focusproject.ui.counted(r.focusMs.toDouble()).toLong()), style = MaterialTheme.typography.displaySmall)
                previous?.takeIf { it.focusMs > 0 }?.let { p ->
                    val change = ((r.focusMs - p.focusMs) * 100 / p.focusMs).toInt()
                    HGap(12)
                    Text((if (change >= 0) "+" else "") + "$change% vs same point last period", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
                }
            }
            Gap(12)
            Row(Modifier.fillMaxWidth()) {
                LabeledValue("Breaks", formatDuration(r.breakMs), Modifier.weight(1f))
                LabeledValue("Sessions", "${r.sessionCount}", Modifier.weight(1f))
                LabeledValue("Focus ratio", "${(r.focusRatio * 100).toInt()}%", Modifier.weight(1f))
            }
            Gap(16)
            Row(Modifier.fillMaxWidth()) {
                LabeledValue("Avg session", formatDuration(r.avgSessionMs), Modifier.weight(1f))
                LabeledValue("Longest", formatDuration(r.longestSessionMs), Modifier.weight(1f))
                LabeledValue("Goals met", r.goalRate?.let { "${(it * 100).toInt()}%" } ?: "None", Modifier.weight(1f))
            }
            Gap(16)
            Row(Modifier.fillMaxWidth()) {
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
    val max = (items.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1L); val grow = app.focusproject.ui.grown(items.size)
    Card(Modifier.fillMaxWidth().appear()) {
        Column(Modifier.padding(16.dp)) {
            items.forEach { (label, ms, c) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${formatDuration(ms)}  ${if (total > 0) (ms * 100 / total) else 0}%", style = MaterialTheme.typography.labelMedium)
                }
                Gap(4)
                Box(Modifier.fillMaxWidth().height(8.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))) {
                    Box(Modifier.fillMaxWidth(ms.toFloat() / max * grow).height(8.dp).background(c, RoundedCornerShape(4.dp)))
                }
                Gap(10)
            }
        }
    }
}

/** A month or year of days as a contribution-style grid, one column per week. */
@Composable
fun Heatmap(days: List<Pair<LocalDate, Long>>, color: Color, off: Set<LocalDate> = emptySet()) {
    if (days.isEmpty()) return
    val offColor = app.focusproject.ui.OffColor
    val max = (days.maxOf { it.second }).coerceAtLeast(1L)
    val empty = MaterialTheme.colorScheme.surfaceVariant
    val first = days.first().first
    val offset = first.dayOfWeek.value - 1
    val weeks = (days.size + offset + 6) / 7; val grow = app.focusproject.ui.grown(days.size)
    Card(Modifier.fillMaxWidth()) {
        // A few weeks grow to fill the card; a year keeps small squares and scrolls, with today in view.
        BoxWithConstraints(Modifier.fillMaxWidth().padding(16.dp)) {
            val side = ((maxWidth + 2.dp) / weeks).coerceIn(14.dp, 24.dp); val roll = rememberScrollState()
            LaunchedEffect(roll.maxValue) { roll.scrollTo(roll.maxValue) }
            Canvas(Modifier.horizontalScroll(roll).width(side * weeks).height(side * 7)) {
                val step = side.toPx(); val cell = step - 2.dp.toPx()
                days.forEachIndexed { i, (d, v) ->
                    val idx = i + offset
                    val x = (idx / 7) * step; val y = (idx % 7) * step
                    // The weeks light up one after the other.
                    val lit = (grow * (weeks + 8) - idx / 7).div(8f).coerceIn(0f, 1f)
                    val c = if (v == 0L) empty else color.copy(alpha = (0.25f + 0.75f * v / max) * lit)
                    drawRoundRect(if (v == 0L && d in off) offColor else c, Offset(x, y), Size(cell, cell), CornerRadius(2.dp.toPx()))
                    if (v > 0L && d in off) drawRoundRect(offColor, Offset(x + 1, y + 1), Size(cell - 2, cell - 2), CornerRadius(2.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                }
            }
        }
        if (days.any { it.first in off }) Row(Modifier.padding(start = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(12.dp).height(12.dp).background(offColor)); HGap(6); Text("Day off", style = MaterialTheme.typography.labelSmall)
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


/** Days off with a reason: they keep the streak alive. Add one for any date, remove it again. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun OffDaysCard(vm: AppViewModel, prefs: app.focusproject.data.Prefs, offDays: Map<java.time.LocalDate, String>) {
    var adding by remember { mutableStateOf(false) }
    var undo by remember { mutableStateOf<LocalDate?>(null) }
    var all by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Off days", style = MaterialTheme.typography.titleMedium)
                    Text("A day off with a reason keeps your streak going.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { adding = true }) { Text("Add") }
            }
            val shown = offDays.entries.sortedByDescending { it.key }.let { if (all) it else it.take(4) }
            shown.forEach { (d, reason) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(d.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    IconButton(onClick = { undo = d }) { Icon(Icons.Outlined.Close, "Remove this off day") }
                }
            }
            if (offDays.size > 4) TextButton(onClick = { all = !all }) { Text(if (all) "Show fewer" else "Show all ${offDays.size}") }
        }
    }
    if (adding) app.focusproject.ui.OffDayDialog(prefs) { adding = false }
    undo?.let { d -> app.focusproject.ui.ConfirmDelete("this day off", "$d, ${offDays[d].orEmpty()}", onDismiss = { undo = null }) { vm.run { vm.app.trashBox.offDay(d) } } }
}
