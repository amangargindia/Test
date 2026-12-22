package app.focusproject.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.study.CardStats
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.SectionTitle
import app.focusproject.ui.backOrHome
import app.focusproject.ui.formatDuration
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Flashcard statistics, like Anki's: today, what is due, reviews, time, card types, intervals, buttons, retention, hours. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardStatsScreen(vm: AppViewModel, nav: NavHostController) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val reviews by remember(project?.id) { project?.let { vm.repo.dao.observeCardReviewsOf(it.id) } ?: kotlinx.coroutines.flow.flowOf(emptyList()) }.collectAsState(emptyList())
    val decks by remember(project?.id) { project?.let { vm.repo.dao.observeDecks(it.id) } ?: kotlinx.coroutines.flow.flowOf(emptyList()) }.collectAsState(emptyList())
    var deckId by rememberSaveable { mutableStateOf<String?>(null) }
    var range by rememberSaveable { mutableStateOf(30) }
    val cards by produceState(emptyList<app.focusproject.data.Card>(), project?.id, reviews.size) {
        value = project?.let { vm.repo.dao.cardsOfProject(it.id) }.orEmpty()
    }
    // With the days it was worked out for: the charts never cut a month's numbers into a year.
    val shown by app.focusproject.ui.rememberWorked(remember { range to CardStats.summary(emptyList(), emptyList(), System.currentTimeMillis(), daysBack = range, daysAhead = range) }, cards, reviews, deckId, range) {
        range to CardStats.summary(cards.filter { deckId == null || it.deckId == deckId }, reviews, System.currentTimeMillis(), daysBack = range, daysAhead = range)
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Flashcard statistics") },
            navigationIcon = { IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val (over, s) = shown
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(deckId == null, { deckId = null }, label = { Text("All decks") })
                    decks.filter { it.deletedAt == null }.forEach { d -> FilterChip(deckId == d.id, { deckId = d.id }, label = { Text(d.name, maxLines = 1) }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(30 to "1 month", 90 to "3 months", 365 to "1 year").forEach { (d, l) -> FilterChip(range == d, { range = d }, label = { Text(l) }) }
                }
            }
            item {
                StatCard("Today") {
                    val t = s.today
                    Text(if (t.reviews == 0) "No cards studied yet today." else
                        "Studied ${t.cards} card${if (t.cards == 1) "" else "s"} in ${formatDuration(t.ms)} (${t.reviews} answers).",
                        style = MaterialTheme.typography.bodyLarge)
                    if (t.reviews > 0) Text("Again: ${t.again} (${pct(t.again.toDouble() / t.reviews)})" +
                        (if (t.matureTotal > 0) "  ·  mature cards correct: ${pct(t.matureCorrect.toDouble() / t.matureTotal)}" else ""),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tile("Streak", "${s.streakDays} day${if (s.streakDays == 1) "" else "s"}", Modifier.weight(1f))
                    Tile("Days studied", "${s.studiedDays} of $over", Modifier.weight(1f))
                }
                Gap(8)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tile("Retention", s.retention.all?.let { pct(it) } ?: "-", Modifier.weight(1f))
                    Tile("Per card", s.averageMsPerCard?.let { "%.1f s".format(it / 1000.0) } ?: "-", Modifier.weight(1f))
                }
            }
            item {
                StatCard("Due ahead") {
                    val total = s.forecast.sum()
                    Text("$total due in the next $over days" + (if (s.overdue > 0) ", ${s.overdue} overdue (counted today)" else "") +
                        (s.forecast.getOrNull(1)?.let { ".  Tomorrow: $it" } ?: ""), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Gap(8)
                    val bars = buckets(s.forecast, over)
                    BarChart(bars.map { listOf(it.second.toFloat()) }, listOf(MaterialTheme.colorScheme.primary),
                        labelOf = { i -> "${bars[i].first}: ${bars[i].second} due" }, axisStart = "Today", axisEnd = "+$over d")
                }
            }
            item {
                StatCard("Reviews") {
                    val totals = s.days.sumOf { it.total }
                    Text("$totals answers in $over days, ${"%.1f".format(totals.toDouble() / over)} a day on average",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Gap(8)
                    val shades = shades(4)
                    val kinds = CardStats.ReviewKind.entries
                    val grouped = groupDays(s.days, over)
                    BarChart(grouped.map { g -> kinds.map { k -> (g.second[k] ?: 0).toFloat() } }, shades,
                        labelOf = { i -> grouped[i].first + ": " + kinds.joinToString(", ") { k -> "${grouped[i].second[k] ?: 0} ${k.label.lowercase()}" } },
                        axisStart = "-$over d", axisEnd = "Today")
                    Legend(kinds.map { it.label }, shades)
                }
            }
            item {
                StatCard("Time studying") {
                    val ms = s.days.sumOf { it.ms }
                    Text("${formatDuration(ms)} in $over days. It also counts as time on the \"Reviewing flashcards\" habit.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Gap(8)
                    val grouped = groupTime(s.days, over)
                    BarChart(grouped.map { listOf(it.second / 60_000f) }, listOf(MaterialTheme.colorScheme.primary),
                        labelOf = { i -> "${grouped[i].first}: ${formatDuration(grouped[i].second)}" }, axisStart = "-$over d", axisEnd = "Today")
                }
            }
            item {
                StatCard("Card types") {
                    val kinds = CardStats.Kind.entries
                    val shades = shades(4)
                    val total = s.counts.values.sum().coerceAtLeast(1)
                    Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))) {
                        kinds.forEachIndexed { i, k ->
                            val n = s.counts[k] ?: 0
                            if (n > 0) Box(Modifier.weight(n.toFloat()).fillMaxSize().padding(end = 2.dp).background(shades[i]))
                        }
                        if (s.counts.values.sum() == 0) Box(Modifier.weight(1f).fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant))
                    }
                    Gap(8)
                    kinds.forEachIndexed { i, k ->
                        val n = s.counts[k] ?: 0
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                            Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(shades[i])); HGap(8)
                            Text(k.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text("$n  (${pct(n.toDouble() / total)})", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (s.suspended > 0) Text("${s.suspended} suspended", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Young: interval under 21 days. Mature: 21 days or more.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                StatCard("Intervals") {
                    Text("How long until each card you have learned comes back", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Gap(8)
                    BarChart(s.intervals.map { listOf(it.second.toFloat()) }, listOf(MaterialTheme.colorScheme.primary),
                        labelOf = { i -> "${s.intervals[i].first}: ${s.intervals[i].second} cards" },
                        axisStart = s.intervals.first().first, axisEnd = s.intervals.last().first)
                }
            }
            item {
                StatCard("Answer buttons") {
                    val shades = shades(4)
                    val names = listOf("Again", "Hard", "Good", "Easy")
                    listOf(CardStats.Kind.LEARNING, CardStats.Kind.YOUNG, CardStats.Kind.MATURE).forEach { k ->
                        val b = s.buttons[k] ?: return@forEach
                        Text("${k.label}: ${b.total} answers" + (b.correct?.let { ", ${pct(it)} correct" } ?: ""), style = MaterialTheme.typography.labelLarge)
                        Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).padding(vertical = 1.dp)) {
                            if (b.total == 0) Box(Modifier.weight(1f).fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant))
                            (1..4).forEach { g -> val n = b.counts[g] ?: 0; if (n > 0) Box(Modifier.weight(n.toFloat()).fillMaxSize().padding(end = 2.dp).background(shades[g - 1])) }
                        }
                        Gap(8)
                    }
                    Legend(names, shades)
                }
            }
            item {
                StatCard("True retention") {
                    val r = s.retention
                    Text("Cards you were reviewing (not learning) that you remembered, last $over days", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Gap(6)
                    RetentionRow("Young", r.youngPassed, r.youngTotal)
                    RetentionRow("Mature", r.maturePassed, r.matureTotal)
                    RetentionRow("All", r.youngPassed + r.maturePassed, r.youngTotal + r.matureTotal)
                }
            }
            item {
                StatCard("Hours") {
                    val best = s.hours.filter { it.reviews >= 5 }.maxByOrNull { it.rate ?: 0.0 }
                    Text(best?.let { "You remember best around ${it.hour}:00 (${pct(it.rate ?: 0.0)} correct)." } ?: "Answers by hour of the day.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Gap(8)
                    BarChart(s.hours.map { listOf(it.reviews.toFloat()) }, listOf(MaterialTheme.colorScheme.primary),
                        labelOf = { i -> val h = s.hours[i]; "${h.hour}:00: ${h.reviews} answers" + (h.rate?.let { ", ${pct(it)} correct" } ?: "") },
                        axisStart = "0:00", axisEnd = "23:00")
                }
            }
        }
    }
}

private fun pct(x: Double) = "${(x * 100).roundToInt()}%"

/** Steps of one hue, light to dark, for ordered groups (new to mature, again to easy). */
@Composable
private fun shades(n: Int): List<Color> {
    val p = MaterialTheme.colorScheme.primary
    return (0 until n).map { i -> p.copy(alpha = 0.3f + 0.7f * i / (n - 1).coerceAtLeast(1)) }
}

/** Forecast days into bars: one per day for a month, per week for three months, per month for a year. */
private fun buckets(values: List<Int>, range: Int): List<Pair<String, Int>> {
    val size = when { range <= 31 -> 1; range <= 92 -> 7; else -> 30 }
    return values.chunked(size).mapIndexed { i, c ->
        val label = when (size) { 1 -> if (i == 0) "Today" else "In $i day${if (i == 1) "" else "s"}"; 7 -> "Week ${i + 1}"; else -> "Month ${i + 1}" }
        label to c.sum()
    }
}

private val dayFmt = DateTimeFormatter.ofPattern("d MMM")

private fun groupDays(days: List<CardStats.Day>, range: Int): List<Pair<String, Map<CardStats.ReviewKind, Int>>> {
    val size = when { range <= 31 -> 1; range <= 92 -> 7; else -> 30 }
    return days.chunked(size).map { c ->
        val label = if (size == 1) c.first().date.format(dayFmt) else "${c.first().date.format(dayFmt)} to ${c.last().date.format(dayFmt)}"
        label to CardStats.ReviewKind.entries.associateWith { k -> c.sumOf { it.byKind[k] ?: 0 } }
    }
}

private fun groupTime(days: List<CardStats.Day>, range: Int): List<Pair<String, Long>> {
    val size = when { range <= 31 -> 1; range <= 92 -> 7; else -> 30 }
    return days.chunked(size).map { c ->
        (if (size == 1) c.first().date.format(dayFmt) else "${c.first().date.format(dayFmt)} to ${c.last().date.format(dayFmt)}") to c.sumOf { it.ms }
    }
}

@Composable
private fun StatCard(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            SectionTitle(title)
            content()
        }
    }
}

@Composable
private fun Tile(label: String, value: String, modifier: Modifier) {
    Card(modifier) {
        Column(Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
private fun RetentionRow(label: String, passed: Int, total: Int) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(if (total == 0) "-" else "${pct(passed.toDouble() / total)}  ($passed of $total)", style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Legend(names: List<String>, colors: List<Color>) {
    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        names.forEachIndexed { i, n ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(colors[i])); HGap(4)
                Text(n, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * Thin vertical bars (stacked when a bar has several values), rounded at the top, on a faint baseline. Tap a bar to
 * see its value written above the chart.
 */
@Composable
private fun BarChart(bars: List<List<Float>>, colors: List<Color>, labelOf: (Int) -> String, axisStart: String, axisEnd: String) {
    var picked by remember(bars.size) { mutableStateOf<Int?>(null) }
    val max = (bars.maxOfOrNull { it.sum() } ?: 0f).coerceAtLeast(1f)
    val axis = MaterialTheme.colorScheme.outlineVariant
    val gap = MaterialTheme.colorScheme.surfaceContainerLow
    Text(picked?.let { labelOf(it) } ?: "Tap a bar to see it. Highest: ${if (max % 1f == 0f) max.toInt().toString() else "%.1f".format(max)}",
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Gap(4)
    Canvas(Modifier.fillMaxWidth().height(120.dp).pointerInput(bars.size) {
        detectTapGestures { o -> if (bars.isNotEmpty()) picked = (o.x / (size.width.toFloat() / bars.size)).toInt().coerceIn(0, bars.size - 1) }
    }) {
        val slot = size.width / bars.size.coerceAtLeast(1)
        val w = (slot * 0.7f).coerceIn(2f, 28.dp.toPx())
        drawLine(axis, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
        bars.forEachIndexed { i, values ->
            var top = size.height
            val x = i * slot + (slot - w) / 2
            values.forEachIndexed { k, v ->
                if (v <= 0f) return@forEachIndexed
                val h = size.height * v / max
                val color = colors[k.coerceAtMost(colors.size - 1)].let { if (picked != null && picked != i) it.copy(alpha = it.alpha * 0.45f) else it }
                drawRoundRect(color, Offset(x, top - h), Size(w, h), CornerRadius(minOf(w / 2, 3.dp.toPx())))
                top -= h
                if (k < values.size - 1) drawRect(gap, Offset(x, top - 1.dp.toPx()), Size(w, 1.dp.toPx()))
            }
        }
    }
    Row(Modifier.fillMaxWidth()) {
        Text(axisStart, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(axisEnd, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
