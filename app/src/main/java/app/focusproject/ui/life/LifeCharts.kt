package app.focusproject.ui.life

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.life.LifeLogic
import app.focusproject.life.TimeBlocks
import app.focusproject.ui.Gap
import androidx.compose.foundation.clickable

/** Eight colours that stay apart for colour-blind eyes, always used in this order; a ninth part becomes "Other". */
private val lightSeries = listOf(0xFF257DE0, 0xFFF47230, 0xFF00B894, 0xFFF2A600, 0xFFEE7FAC, 0xFF008A17, 0xFF6A4CE2, 0xFFEC4647).map { Color(it) }
private val darkSeries = listOf(0xFF338CED, 0xFFE76624, 0xFF00A888, 0xFFD28E05, 0xFFE24D8B, 0xFF0AAC23, 0xFF9887EF, 0xFFEB6263).map { Color(it) }

@Composable
fun seriesColors(): List<Color> = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) lightSeries else darkSeries

val OTHER_COLOR = Color(0xFF9AA0A6)

/** Biggest parts first, the rest added up as "Other". */
fun topParts(parts: List<Pair<String, Double>>, n: Int = 5): List<Pair<String, Double>> {
    val sorted = parts.filter { it.second > 0 }.sortedByDescending { it.second }
    return if (sorted.size <= n + 1) sorted else sorted.take(n) + ("Other" to sorted.drop(n).sumOf { it.second })
}

/** One bar split into parts with a 2 dp gap, and a legend with each part's value. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PartsBar(parts: List<Pair<String, Double>>, colors: List<Color> = seriesColors(), value: (Double) -> String = { LifeLogic.money(it) }) {
    val total = parts.sumOf { it.second }.takeIf { it > 0 } ?: return
    fun color(i: Int) = if (parts[i].first == "Other") OTHER_COLOR else colors[i % colors.size]
    Row(Modifier.fillMaxWidth().height(14.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        parts.forEachIndexed { i, (_, v) -> Box(Modifier.weight((v / total).toFloat().coerceAtLeast(0.01f)).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(color(i))) }
    }
    Gap(8)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        parts.forEachIndexed { i, (n, v) -> Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(color(i), RoundedCornerShape(3.dp)))
            Text("  $n  ${value(v)}", style = MaterialTheme.typography.labelMedium)
        } }
    }
}

/** 24 hours in one strip: where the time went, coloured like the calendar, with what took the most of it. Tap a block for its hours. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DayRibbon(blocks: List<TimeBlocks.Block>, modifier: Modifier = Modifier) {
    var picked by remember(blocks) { mutableStateOf<TimeBlocks.Block?>(null) }
    val real = blocks.filter { it.kind == "focus" || it.kind == "time" || it.kind == LifeKind.EVENT || it.kind == LifeKind.TASK }
    Column(modifier) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
            val w = maxWidth
            real.forEach { b ->
                Box(Modifier.padding(start = w * (b.start / 1440f)).size((w * (b.minutes / 1440f)).coerceAtLeast(3.dp), 34.dp).padding(vertical = if (b.kind == "focus") 0.dp else 6.dp)
                    .clip(RoundedCornerShape(3.dp)).background(Color(b.color)).clickable { picked = if (picked == b) null else b })
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) { listOf("0", "6", "12", "18", "24").forEach { Text(it, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        val names = remember(blocks) { real.filter { it.minutes > 0 }.groupBy { it.title to it.color }.map { (k, l) -> k to l.sumOf { it.minutes } }.sortedByDescending { it.second }.take(4) }
        picked?.let { Text("${clock(it.start)} to ${clock(it.end)}  ${it.title}" + (if (it.sub.isNotBlank()) ", ${it.sub}" else ""), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium) }
            ?: FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) { names.forEach { (k, m) -> Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).background(Color(k.second), RoundedCornerShape(3.dp))); Text("  ${k.first}  ${app.focusproject.life.LifeLogic.minutes(m.toLong())}", Modifier.widthIn(max = 220.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            } } }
    }
}

fun clock(min: Int): String = "%02d:%02d".format((min / 60).coerceAtMost(24), min % 60)

internal val moodSteps = listOf(0xFFCCE3FD, 0xFF9DC8F7, 0xFF6AABF1, 0xFF338CED, 0xFF1757AC).map { Color(it) }

/** What the shades of mood mean, and [also] one more colour used beside them. */
@Composable
internal fun MoodScale(modifier: Modifier = Modifier, also: Pair<String, Color>? = null) = Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    val ink = MaterialTheme.colorScheme.onSurfaceVariant; val type = MaterialTheme.typography.labelSmall
    @Composable fun dab(c: Color) = Box(Modifier.size(12.dp).background(c, RoundedCornerShape(3.dp)))
    Text(app.focusproject.life.LifeLogic.moodWords[1], style = type, color = ink); moodSteps.forEach { dab(it) }; Text(app.focusproject.life.LifeLogic.moodWords[5], style = type, color = ink)
    also?.let { (name, c) -> Spacer(Modifier.width(8.dp)); dab(c); Text(name, style = type, color = ink) }
}

/** The year in days, one square each, darker for a better mood. */
@Composable
fun YearInPixels(entries: List<LifeItem>, year: Int, onDay: (Long) -> Unit) {
    val mood = remember(entries) { entries.filter { it.day != null }.associate { it.day!! to it.amount.toInt() } }
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        (1..12).forEach { m ->
            val first = java.time.LocalDate.of(year, m, 1)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(first.month.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()), Modifier.width(14.dp), fontSize = 10.sp, lineHeight = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                (1..31).forEach { d ->
                    if (d > first.lengthOfMonth()) Box(Modifier.weight(1f).height(12.dp)) else {
                        val day = first.withDayOfMonth(d).toEpochDay(); val v = mood[day]
                        Box(Modifier.weight(1f).height(12.dp).clip(RoundedCornerShape(2.dp)).background(if (v == null) empty else if (v == 0) OTHER_COLOR.copy(alpha = 0.6f) else moodSteps[(v - 1).coerceIn(0, 4)]).clickable { onDay(day) })
                    }
                }
            }
        }
        MoodScale(Modifier.padding(top = 4.dp), "Written, no mood" to OTHER_COLOR.copy(alpha = 0.6f))
    }
}
