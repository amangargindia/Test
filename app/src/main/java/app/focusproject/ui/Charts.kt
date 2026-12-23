package app.focusproject.ui

import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/*
 * Charts drawn with Canvas, following one set of rules: magnitude in a single hue, habits in their
 * own fixed colours, thin marks with rounded data ends, one axis per chart, recessive grid, a
 * legend whenever there are two or more series, and tap to read exact values.
 */

@Composable
fun ChartCard(title: String, subtitle: String? = null, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp).appear()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Gap(12)
            content()
        }
    }
}

/** One bar, possibly stacked from coloured parts. */
data class Bar(val label: String, val parts: List<Pair<Color, Long>>, val tooltip: String? = null) { val total get() = parts.sumOf { it.second } }

/**
 * Vertical bars. Tapping a bar shows its value above the chart and dims the others.
 * [format] turns a value into text.
 */
@Composable
fun TapBars(bars: List<Bar>, format: (Long) -> String, labelEvery: Int = 1, height: Int = 150, emptyText: String = "No data") {
    var selected by remember(bars.size) { mutableStateOf<Int?>(null) }
    val max = (bars.maxOfOrNull { it.total } ?: 0L).coerceAtLeast(1L)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val gap = MaterialTheme.colorScheme.surfaceContainerHighest
    if (bars.all { it.total == 0L }) {
        Text(emptyText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); return
    }
    val sel = selected?.let { bars.getOrNull(it) }
    val grow = grown("${bars.size} ${bars.first().label}")
    Text(sel?.let { it.tooltip ?: "${it.label}: ${format(it.total)}" } ?: "Peak ${format(max)}. Tap a bar for its value.",
        style = MaterialTheme.typography.labelMedium, color = if (sel != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
    Gap(8)
    Canvas(Modifier.fillMaxWidth().height(height.dp).pointerInput(bars) {
        detectTapGestures { o ->
            val i = (o.x / (size.width / bars.size.coerceAtLeast(1))).toInt().coerceIn(0, bars.lastIndex)
            selected = if (selected == i) null else i
        }
    }) {
        val n = bars.size.coerceAtLeast(1)
        val slot = size.width / n
        val bw = (slot * 0.62f).coerceAtMost(36.dp.toPx()).coerceAtLeast(2f)
        val r = minOf(4.dp.toPx(), bw / 2)
        // Recessive grid: quarter lines.
        for (q in 1..3) {
            val y = size.height * q / 4
            drawLine(grid.copy(alpha = 0.5f), Offset(0f, y), Offset(size.width, y), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
        }
        drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
        bars.forEachIndexed { i, b ->
            val alpha = if (selected == null || selected == i) 1f else 0.35f
            val x = i * slot + (slot - bw) / 2
            var top = size.height
            val drawn = b.parts.filter { it.second > 0 }
            // Each bar starts a little after the one before it.
            val up = ((grow * 1.6f) - 0.6f * i / n).coerceIn(0f, 1f)
            drawn.forEachIndexed { j, (c, v) ->
                val h = size.height * v / max * up
                val y = top - h
                val isTop = j == drawn.lastIndex
                val path = Path().apply {
                    addRoundRect(RoundRect(x, y, x + bw, top,
                        topLeftCornerRadius = CornerRadius(if (isTop) r else 0f), topRightCornerRadius = CornerRadius(if (isTop) r else 0f)))
                }
                drawPath(path, c.copy(alpha = alpha))
                // 2 dp gap between stacked parts.
                if (!isTop && h > 3.dp.toPx()) drawLine(gap, Offset(x, y), Offset(x + bw, y), 2.dp.toPx())
                top = y
            }
        }
    }
    Gap(4)
    Row(Modifier.fillMaxWidth()) {
        bars.forEachIndexed { i, b ->
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                // A label may be wider than its bar; its neighbours are left out, so there is room.
                if (i % labelEvery == 0) Text(b.label, if (labelEvery > 1) Modifier.wrapContentWidth(if (i == 0) Alignment.Start else if (i == bars.lastIndex) Alignment.End else Alignment.CenterHorizontally, unbounded = true) else Modifier, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

data class Series(val name: String, val color: Color, val values: List<Float?>)

/**
 * Line chart with a shared x axis. Tap to place a crosshair and read every series at that point.
 * Gaps (null) break the line.
 */
@Composable
fun LineChart(xLabels: List<String>, series: List<Series>, format: (Float) -> String, minY: Float? = null, maxY: Float? = null, height: Int = 150, labelEvery: Int = 1) {
    var selected by remember(xLabels.size) { mutableStateOf<Int?>(null) }
    val all = series.flatMap { it.values.filterNotNull() }
    if (all.isEmpty() || xLabels.isEmpty()) {
        Text("Not enough data yet", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); return
    }
    val lo = minY ?: all.min()
    val hi = (maxY ?: all.max()).let { if (it <= lo) lo + 1f else it }
    val grid = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surfaceContainerHighest
    val sel = selected; val grow = grown("${xLabels.size} ${xLabels.first()}")
    Text(if (sel != null) "${xLabels[sel]}: " + series.joinToString("  ·  ") { s -> "${s.name} ${s.values.getOrNull(sel)?.let(format) ?: "none"}" }
        else series.joinToString("  ·  ") { s -> "${s.name} ${s.values.lastOrNull { it != null }?.let(format) ?: ""}" } + ". Tap to inspect.",
        style = MaterialTheme.typography.labelMedium, color = if (sel != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
    Gap(8)
    Canvas(Modifier.fillMaxWidth().height(height.dp).pointerInput(xLabels) {
        detectTapGestures { o ->
            val step = if (xLabels.size > 1) size.width / (xLabels.size - 1f) else size.width.toFloat()
            val i = (o.x / step).let { kotlin.math.round(it).toInt() }.coerceIn(0, xLabels.lastIndex)
            selected = if (selected == i) null else i
        }
    }) {
        val step = if (xLabels.size > 1) size.width / (xLabels.size - 1) else 0f
        fun y(v: Float) = size.height - size.height * (v - lo) / (hi - lo)
        for (q in 0..4) {
            val yy = size.height * q / 4
            drawLine(grid.copy(alpha = if (q == 4) 1f else 0.5f), Offset(0f, yy), Offset(size.width, yy), 1f,
                pathEffect = if (q == 4) null else PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
        }
        sel?.let { drawLine(grid, Offset(it * step, 0f), Offset(it * step, size.height), 1.dp.toPx()) }
        // Drawn from left to right the first time.
        clipRect(left = -8.dp.toPx(), top = -8.dp.toPx(), right = size.width * grow + 8.dp.toPx(), bottom = size.height + 8.dp.toPx()) { series.forEach { s ->
            var path: Path? = null
            s.values.forEachIndexed { i, v ->
                if (v == null) { path?.let { drawPath(it, s.color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round)) }; path = null; return@forEachIndexed }
                val p = Offset(i * step, y(v))
                if (path == null) path = Path().apply { moveTo(p.x, p.y) } else path!!.lineTo(p.x, p.y)
            }
            path?.let { drawPath(it, s.color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round)) }
            // Points with a surface ring, so overlapping series stay distinct.
            s.values.forEachIndexed { i, v ->
                if (v != null && (s.values.size <= 31 || i == sel)) {
                    val c = Offset(i * step, y(v))
                    drawCircle(surface, 5.dp.toPx(), c)
                    drawCircle(s.color, if (i == sel) 4.5.dp.toPx() else 3.dp.toPx(), c)
                }
            }
        } }
    }
    Gap(4)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        xLabels.forEachIndexed { i, l -> if (i % labelEvery == 0 || i == xLabels.lastIndex) Text(l, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    if (series.size >= 2) { Gap(8); Legend(series.map { it.name to it.color }) }
}

/** A single horizontal bar split into labelled parts, with a legend underneath. */
@Composable
fun SegmentedBar(parts: List<Triple<String, Int, Color>>) {
    val total = parts.sumOf { it.second }.coerceAtLeast(1); val grow = grown()
    val gap = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(Modifier.fillMaxWidth().height(14.dp)) {
        var x = 0f
        val shown = parts.filter { it.second > 0 }
        shown.forEachIndexed { i, (_, n, c) ->
            val w = size.width * n / total * grow
            drawRoundRect(c, Offset(x, 0f), Size(w, size.height), CornerRadius(4.dp.toPx()))
            if (i > 0) drawLine(gap, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
            x += w
        }
    }
    Gap(10)
    Legend(parts.map { (l, n, c) -> "$l $n (${n * 100 / total}%)" to c })
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun Legend(items: List<Pair<String, Color>>) {
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { (label, c) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(c, RoundedCornerShape(2.dp)))
                HGap(6)
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
