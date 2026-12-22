package app.focusproject.ui.life

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.focusproject.FocusApp
import app.focusproject.life.LifeLogic
import app.focusproject.life.TimeBlock
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * The look of Life. Each part of it has one colour that its pages, icons and charts share, so you know where you are.
 * The chart colours are a set checked for colour-blind readers in this order, in light and in dark.
 */

enum class Sec(val label: String, val light: Long, val dark: Long, val icon: ImageVector) {
    TODAY("Today", 0xFF6A4CE2, 0xFF9887EF, Icons.Outlined.WbTwilight),
    JOURNAL("Journal", 0xFF6A4CE2, 0xFF9887EF, Icons.Outlined.AutoStories),
    MONEY("Money", 0xFF00917A, 0xFF00A888, Icons.Outlined.Savings),
    HABITS("Habits", 0xFFE05F1B, 0xFFE76624, Icons.Outlined.Shield),
    CALENDAR("Calendar", 0xFF257DE0, 0xFF338CED, Icons.Outlined.CalendarMonth),
    PEOPLE("People", 0xFFD1487F, 0xFFE24D8B, Icons.Outlined.People),
    QUOTES("Quotes", 0xFFB67C00, 0xFFD28E05, Icons.Outlined.FormatQuote),
    VAULT("Vault", 0xFF5B6B7C, 0xFF8FA1B3, Icons.Outlined.Lock);
}

private val SERIES_LIGHT = listOf(0xFF257DE0, 0xFFF47230, 0xFF00B894, 0xFFF2A600, 0xFFEE7FAC, 0xFF008A17, 0xFF6A4CE2).map { Color(it) }
private val SERIES_DARK = listOf(0xFF338CED, 0xFFE76624, 0xFF00A888, 0xFFD28E05, 0xFFE24D8B, 0xFF0AAC23, 0xFF9887EF).map { Color(it) }

@Composable fun seriesColors(): List<Color> = if (isSystemInDarkTheme()) SERIES_DARK else SERIES_LIGHT
@Composable fun otherColor(): Color = MaterialTheme.colorScheme.outline
@Composable fun Sec.color(): Color = Color(if (isSystemInDarkTheme()) dark else light)

val GOOD = Color(0xFF0AAC23); val WARN = Color(0xFFFBB315); val BAD = Color(0xFFDC3C3D)

/** From low to high: cool to warm, with a neutral middle. Used for moods, always next to a face or a word. */
@Composable fun moodColor(m: Int): Color = when (m) { 1 -> Color(0xFF257DE0); 2 -> Color(0xFF84B9F3); 3 -> if (isSystemInDarkTheme()) Color(0xFF9A98A3) else Color(0xFFBDBBC6); 4 -> Color(0xFFF9B27F); 5 -> Color(0xFFF47230); else -> MaterialTheme.colorScheme.surfaceVariant }

/** Gives a part of Life its own colours, derived from its one colour, for light and for dark. */
@Composable
fun LifeTheme(sec: Sec, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    // In the dark a card is lighter than the page, as in the light: the two lowest surfaces change places.
    val scheme = remember(sec, dark) { dynamicColorScheme(Color(sec.light), dark, style = PaletteStyle.TonalSpot).let { if (dark) it.copy(surfaceContainerLowest = it.surfaceContainer, surfaceContainerLow = it.surfaceContainerLowest) else it } }
    MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, content = content)
}

val Serif: FontFamily = FontFamily.Serif

@Composable fun motion(): Float = (LocalContext.current.applicationContext as? FocusApp)?.prefs?.animationScale ?: 1f

/** Tap with a small press-in and a tick, so things feel like objects. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.press(onLong: (() -> Unit)? = null, label: String? = null, onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val down by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) 0.965f else 1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium), label = "press")
    val haptic = LocalHapticFeedback.current
    graphicsLayer { scaleX = s; scaleY = s }.combinedClickable(interactionSource = src, indication = null, onClickLabel = label,
        onLongClick = onLong?.let { f -> { haptic.performHapticFeedback(HapticFeedbackType.LongPress); f() } }, onClick = onClick)
}

/** Content that rises into place the first time it is shown; [index] staggers a list. */
@Composable
fun Rise(index: Int = 0, content: @Composable () -> Unit) {
    val m = motion()
    val a = remember { Animatable(if (m == 0f) 1f else 0f) }
    LaunchedEffect(Unit) { if (a.value < 1f) { kotlinx.coroutines.delay((index.coerceAtMost(8) * 45 * m).toLong()); a.animateTo(1f, tween((380 * m).toInt().coerceAtLeast(1), easing = FastOutSlowInEasing)) } }
    Box(Modifier.graphicsLayer { alpha = a.value; translationY = (1 - a.value) * 48f }) { content() }
}

@Composable
fun LCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, onLong: (() -> Unit)? = null, color: Color = MaterialTheme.colorScheme.surfaceContainerLowest, padding: Dp = 18.dp, content: @Composable ColumnScope.() -> Unit) {
    val base = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).let { if (onClick != null) it.press(onLong) { onClick() } else it }
    Surface(base, shape = RoundedCornerShape(26.dp), color = color, tonalElevation = 0.dp, shadowElevation = 0.dp) { Column(Modifier.padding(padding), content = content) }
}

@Composable
fun CardHead(title: String, icon: ImageVector? = null, tint: Color = MaterialTheme.colorScheme.primary, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { IconBubble(icon, tint, 30.dp); Spacer(Modifier.width(10.dp)) }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
fun IconBubble(icon: ImageVector, tint: Color, size: Dp = 40.dp, filled: Boolean = false, description: String? = null) {
    Box(Modifier.size(size).clip(CircleShape).background(if (filled) tint else tint.copy(alpha = 0.16f)), Alignment.Center) {
        Icon(icon, description, Modifier.size(size * 0.55f), tint = if (filled) onColor(tint) else tint)
    }
}

fun onColor(c: Color): Color = if (0.299 * c.red + 0.587 * c.green + 0.114 * c.blue > 0.62) Color(0xFF1B1B1F) else Color.White

@Composable
fun Pill(text: String, selected: Boolean, icon: ImageVector? = null, color: Color = MaterialTheme.colorScheme.primary, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    val bg by androidx.compose.animation.animateColorAsState(if (selected) color else MaterialTheme.colorScheme.surfaceContainerHigh, label = "pill")
    val fg = if (selected) onColor(color) else MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.press(onLong) { onClick() }.heightIn(min = 40.dp).clip(CircleShape).background(bg).padding(horizontal = 16.dp, vertical = 9.dp).semantics(mergeDescendants = true) { this.selected = selected }, verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp), tint = fg); Spacer(Modifier.width(6.dp)) }
        Text(text, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
fun Pills(options: List<Pair<String, String>>, selected: String, modifier: Modifier = Modifier, inset: Dp = 16.dp, onSelect: (String) -> Unit) {
    val scroll = rememberScrollState(); val at = remember { androidx.compose.runtime.mutableStateMapOf<String, IntRange>() }; val m = motion()
    // The chosen one is always in view, also when the page opens on a tab far to the right.
    LaunchedEffect(selected, at[selected], scroll.maxValue) { at[selected]?.let { r -> val to = ((r.first + r.last) / 2 - scroll.viewportSize / 2).coerceIn(0, scroll.maxValue.takeIf { it < Int.MAX_VALUE } ?: 0); if (m == 0f) scroll.scrollTo(to) else scroll.animateScrollTo(to) } }
    Row(modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = inset), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (k, l) -> Box(Modifier.onPlaced { c -> val x = c.positionInParent().x.toInt(); val r = x..x + c.size.width; if (at[k] != r) at[k] = r }) { Pill(l, k == selected) { onSelect(k) } } }
    }
}


/** A number that counts up to its value when it changes. */
@Composable
fun Counting(value: Double, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.displaySmall, color: Color = Color.Unspecified, format: (Double) -> String = LifeLogic::money) {
    val m = motion()
    val a = remember { Animatable(if (m == 0f) 1f else 0f) }
    var from by remember { mutableStateOf(0.0) }; var to by remember { mutableStateOf(value) }
    LaunchedEffect(value) { if (value != to) { from = to; to = value; a.snapTo(if (m == 0f) 1f else 0f) }; a.animateTo(1f, tween((700 * m).toInt().coerceAtLeast(1), easing = FastOutSlowInEasing)) }
    // The last frame is the exact number, never a rounded one.
    val shown = if (a.value >= 1f) value else Math.rint(from + (to - from) * a.value)
    Text(format(shown), modifier, style = style, color = color, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun grow(key: Any?): Float {
    val m = motion()
    val a = remember(key) { Animatable(if (m == 0f) 1f else 0f) }
    LaunchedEffect(key) { a.animateTo(1f, tween((650 * m).toInt().coerceAtLeast(1), easing = FastOutSlowInEasing)) }
    return a.value
}

/** Progress as a ring with something in the middle. Past full it turns to the warning colour when [limit] is set. */
@Composable
fun Ring(fraction: Float, modifier: Modifier = Modifier, size: Dp = 72.dp, stroke: Dp = 8.dp, color: Color = MaterialTheme.colorScheme.primary, limit: Boolean = false, track: Color = MaterialTheme.colorScheme.surfaceContainerHighest, content: @Composable BoxScope.() -> Unit = {}) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween((700 * motion()).toInt()), label = "ring")
    val c = if (limit && fraction >= 1f) BAD else if (limit && fraction >= 0.8f) WARN else color
    Box(modifier.size(size), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = stroke.toPx(); val r = Size(this.size.width - w, this.size.height - w); val o = Offset(w / 2, w / 2)
            drawArc(track, 0f, 360f, false, o, r, style = Stroke(w))
            if (f > 0f) drawArc(c, -90f, 360f * f, false, o, r, style = Stroke(w, cap = StrokeCap.Round))
        }
        content()
    }
}

@Composable
fun Meter(fraction: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween((600 * motion()).toInt()), label = "meter")
    Canvas(modifier.fillMaxWidth().height(height)) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(color.copy(alpha = 0.18f), cornerRadius = r)
        if (f > 0f) drawRoundRect(color, size = Size(maxOf(size.width * f, size.height), size.height), cornerRadius = r)
    }
}

/**
 * One series of bars. Tap or drag across it to read a bar; its label and value show above. [marks] are drawn as a
 * pale column behind the bar (off days). Labels are given for a few bars only.
 */
@Composable
fun MiniBars(values: List<Double>, labels: (Int) -> String, format: (Double) -> String, modifier: Modifier = Modifier, height: Dp = 96.dp, color: Color = MaterialTheme.colorScheme.primary, axis: List<Pair<Int, String>> = emptyList(), marks: Set<Int> = emptySet(), highlight: Int = -1, idle: String = "") {
    var at by remember(values.size) { mutableStateOf(-1) }
    val g = grow(values.size)
    val faint = MaterialTheme.colorScheme.surfaceContainerHighest; val mark = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)
    val peak = values.maxOrNull()?.takeIf { it > 0 } ?: 1.0
    Column(modifier) {
        Text(if (at in values.indices) labels(at) + "   " + format(values[at]) else idle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.heightIn(min = 18.dp))
        Canvas(Modifier.fillMaxWidth().height(height).semantics { contentDescription = "Bar chart. " + values.indices.filter { values[it] > 0 }.takeLast(12).joinToString("; ") { labels(it) + " " + format(values[it]) } }
            .pointerInput(values.size) { detectTapGestures(onTap = { o -> ((o.x / size.width) * values.size).toInt().coerceIn(0, values.size - 1).let { at = if (it == at) -1 else it } }) }) {
            if (values.isEmpty()) return@Canvas
            val slot = size.width / values.size; val w = (slot - 2.dp.toPx()).coerceIn(1f, 22.dp.toPx()); val r = minOf(4.dp.toPx(), w / 2)
            values.forEachIndexed { i, v ->
                val x = slot * i + (slot - w) / 2
                if (i in marks) drawRect(mark, Offset(slot * i, 0f), Size(slot, size.height))
                val h = if (v > 0) maxOf((v / peak).toFloat() * size.height * g, 3f) else 2f
                val c = if (v <= 0) faint else if (at == i || (at < 0 && (highlight < 0 || highlight == i))) color else color.copy(alpha = 0.45f)
                // Rounded at the end of the data, square on the baseline.
                val p = Path().apply { val t = size.height - h; val q = minOf(r, h); moveTo(x, size.height); lineTo(x, t + q); quadraticTo(x, t, x + q, t); lineTo(x + w - q, t); quadraticTo(x + w, t, x + w, t + q); lineTo(x + w, size.height); close() }
                drawPath(p, c)
            }
        }
        if (axis.isNotEmpty()) AxisLabels(axis, values.size)
    }
}

@Composable
fun AxisLabels(axis: List<Pair<Int, String>>, n: Int) {
    androidx.compose.ui.layout.Layout(content = { axis.forEach { Text(it.second, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) } }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) { ms, c ->
        val ps = ms.map { it.measure(c.copy(minWidth = 0)) }; val slot = c.maxWidth.toFloat() / n.coerceAtLeast(1)
        layout(c.maxWidth, ps.maxOfOrNull { it.height } ?: 0) { var edge = -1; ps.forEachIndexed { k, p -> val x = (slot * axis[k].first + slot / 2 - p.width / 2).toInt().coerceIn(0, (c.maxWidth - p.width).coerceAtLeast(0)); if (x > edge) { p.place(x, 0); edge = x + p.width + 6 } } }
    }
}

/** A line with a soft area under it. Tap to read a point. Nulls are gaps. */
@Composable
fun AreaLine(values: List<Double?>, labels: (Int) -> String, format: (Double) -> String, modifier: Modifier = Modifier, height: Dp = 96.dp, color: Color = MaterialTheme.colorScheme.primary, axis: List<Pair<Int, String>> = emptyList(), zero: Boolean = false, idle: String = "") {
    var at by remember(values.size) { mutableStateOf(-1) }
    val g = grow(values.size); val surface = MaterialTheme.colorScheme.surfaceContainerLowest; val grid = MaterialTheme.colorScheme.outlineVariant
    val known = values.filterNotNull()
    val lo = (known.minOrNull() ?: 0.0).let { if (zero) minOf(0.0, it) else it }; val hi = (known.maxOrNull() ?: 1.0).let { if (it <= lo) lo + 1 else it }
    Column(modifier) {
        Text(at.takeIf { it in values.indices }?.let { i -> labels(i) + "   " + (values[i]?.let(format) ?: "nothing logged") } ?: idle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.heightIn(min = 18.dp))
        Canvas(Modifier.fillMaxWidth().height(height).semantics { contentDescription = "Line chart. " + values.indices.filter { values[it] != null }.takeLast(12).joinToString("; ") { labels(it) + " " + format(values[it]!!) } }
            .pointerInput(values.size) { detectTapGestures { o -> if (values.isNotEmpty()) ((o.x / size.width) * values.size).toInt().coerceIn(0, values.size - 1).let { at = if (it == at) -1 else it } } }) {
            if (known.isEmpty()) return@Canvas
            val pad = 6.dp.toPx(); val slot = size.width / values.size
            fun x(i: Int) = slot * i + slot / 2
            fun y(v: Double) = pad + (size.height - 2 * pad) * (1 - ((v - lo) / (hi - lo)).toFloat())
            drawLine(grid, Offset(0f, size.height - 1), Offset(size.width, size.height - 1), 1f)
            var run = ArrayList<Offset>()
            fun flush() {
                if (run.size == 1) drawCircle(color, 3.dp.toPx(), run[0])
                if (run.size > 1) {
                    val line = Path().apply { moveTo(run[0].x, run[0].y); for (k in 1 until run.size) lineTo(run[k].x, run[k].y) }
                    val area = Path().apply { addPath(line); lineTo(run.last().x, size.height); lineTo(run[0].x, size.height); close() }
                    drawContext.canvas.save(); drawContext.canvas.clipRect(0f, 0f, size.width * g, size.height)
                    drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), color.copy(alpha = 0.02f))))
                    drawPath(line, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                    drawContext.canvas.restore()
                }
                run = ArrayList()
            }
            // A few empty days do not break the line; a longer silence does. With gaps, every real value gets its dot.
            var last = -1
            values.forEachIndexed { i, v -> if (v != null) { if (last >= 0 && i - last > 4) flush(); run += Offset(x(i), y(v)); last = i } }
            flush()
            if (known.size < values.size && values.size <= 60) values.forEachIndexed { i, v -> if (v != null && x(i) <= size.width * g) drawCircle(color, 2.5.dp.toPx(), Offset(x(i), y(v))) }
            val pick = if (at in values.indices) at else values.indexOfLast { it != null }
            values.getOrNull(pick)?.let { v -> if (at >= 0) drawLine(grid, Offset(x(pick), 0f), Offset(x(pick), size.height), 1.dp.toPx()); drawCircle(surface, 6.dp.toPx(), Offset(x(pick), y(v))); drawCircle(color, 4.dp.toPx(), Offset(x(pick), y(v))) }
        }
        if (axis.isNotEmpty()) AxisLabels(axis, values.size)
    }
}

data class Slice(val key: String, val label: String, val value: Double, val color: Color)

/** Parts of a whole. Every part is also named with its value beside or under the ring, so colour never stands alone. */
@Composable
fun Donut(slices: List<Slice>, modifier: Modifier = Modifier, size: Dp = 148.dp, selected: String? = null, onPick: (String?) -> Unit = {}, center: @Composable () -> Unit = {}) {
    val total = slices.sumOf { it.value }.takeIf { it > 0 } ?: 1.0
    val g = grow(slices.map { it.key }); val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(modifier.size(size), Alignment.Center) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Ring chart. " + slices.joinToString("; ") { it.label + " " + Math.round(it.value / total * 100) + "%" } }.pointerInput(slices) {
            detectTapGestures { o ->
                val dx = o.x - this.size.width / 2f; val dy = o.y - this.size.height / 2f
                var a = Math.toDegrees(Math.atan2(dy.toDouble(), dx.toDouble())) + 90; if (a < 0) a += 360
                var acc = 0.0; val hit = slices.firstOrNull { acc += it.value / total * 360; a <= acc }
                onPick(if (hit?.key == selected) null else hit?.key)
            }
        }) {
            val w = 20.dp.toPx(); val pad = 4.dp.toPx(); val r = Size(this.size.width - w - 2 * pad, this.size.height - w - 2 * pad); val o = Offset(w / 2 + pad, w / 2 + pad)
            if (slices.isEmpty()) { drawArc(track, 0f, 360f, false, o, r, style = Stroke(w)); return@Canvas }
            val gap = if (slices.size > 1) (2.dp.toPx() / (r.width / 2) * 180 / PI).toFloat() else 0f
            var a = -90f
            slices.forEach { s ->
                val sweep = (s.value / total * 360).toFloat() * g
                val on = selected == null || selected == s.key
                drawArc(if (on) s.color else s.color.copy(alpha = 0.3f), a + gap / 2, (sweep - gap).coerceAtLeast(0.6f), false, o, r, style = Stroke(if (selected == s.key) w + 2 * pad else w))
                a += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) { center() }
    }
}

/**
 * The day as a clock of 24 hours: midnight at the top, everything with a time drawn at its hour in its own colour,
 * the part of the day still to come left pale, and a hand at now.
 */
@Composable
fun DayDial(blocks: List<TimeBlock>, dayStart: Long, modifier: Modifier = Modifier, size: Dp = 220.dp, now: Long? = null, ink: Color = MaterialTheme.colorScheme.onSurface, track: Color = MaterialTheme.colorScheme.surfaceContainerHighest, center: @Composable () -> Unit = {}) {
    val g = grow(dayStart)
    Box(modifier.size(size), Alignment.Center) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Clock of the day. " + blocks.take(12).joinToString("; ") { it.title + ", " + LifeLogic.span(it.activeMs) } }) {
            val w = 18.dp.toPx(); val edge = 16.dp.toPx(); val side = this.size.width - w - 2 * edge; val r = Size(side, side); val o = Offset(w / 2 + edge, w / 2 + edge); val c = Offset(this.size.width / 2, this.size.height / 2)
            fun ang(ms: Long) = ((ms - dayStart) / 86_400_000f).coerceIn(0f, 1f) * 360f - 90f
            drawArc(track, 0f, 360f, false, o, r, style = Stroke(w))
            if (now != null) drawArc(ink.copy(alpha = 0.10f), -90f, ang(now) + 90f, false, o, r, style = Stroke(w))
            blocks.forEach { b -> val a = ang(b.start); val sweep = ((ang(b.end) - a) * g).coerceAtLeast(1.6f); drawArc(Color(b.color), a, sweep, false, o, r, style = Stroke(w)) }
            for (h in 0 until 24) {
                val a = (h * 15 - 90) * PI / 180; val big = h % 6 == 0; val r1 = side / 2 - w / 2 - (if (big) 9.dp else 5.dp).toPx(); val r2 = side / 2 - w / 2 - 3.dp.toPx()
                drawLine(ink.copy(alpha = if (big) 0.7f else 0.25f), c + Offset((cos(a) * r1).toFloat(), (sin(a) * r1).toFloat()), c + Offset((cos(a) * r2).toFloat(), (sin(a) * r2).toFloat()), (if (big) 2.dp else 1.dp).toPx(), StrokeCap.Round)
            }
            if (now != null) { val a = ang(now) * PI / 180; val p = c + Offset((cos(a) * side / 2).toFloat(), (sin(a) * side / 2).toFloat()); drawCircle(ink, 7.dp.toPx(), p); drawCircle(Color(0xFFDC3C3D), 4.5.dp.toPx(), p) }
        }
        listOf("0" to Alignment.TopCenter, "6" to Alignment.CenterEnd, "12" to Alignment.BottomCenter, "18" to Alignment.CenterStart).forEach { (t, a) -> Text(t, Modifier.align(a), fontSize = 10.sp, lineHeight = 12.sp, color = ink.copy(alpha = 0.7f)) }
        Column(horizontalAlignment = Alignment.CenterHorizontally) { center() }
    }
}

/** A face for a mood from 1 (low) to 5 (great), drawn, so it follows the theme. */
@Composable
fun MoodFace(level: Int, modifier: Modifier = Modifier, size: Dp = 40.dp, selected: Boolean = true) {
    val c = moodColor(level); val ink = if (level == 0 || (!selected && isSystemInDarkTheme())) MaterialTheme.colorScheme.onSurface else Color(0xFF1B1B1F)
    val fill by androidx.compose.animation.animateColorAsState(if (selected) c else c.copy(alpha = 0.25f), label = "mood")
    Canvas(modifier.size(size)) {
        val s = this.size.width; drawCircle(fill)
        val k = ink.copy(alpha = if (selected) 0.85f else 0.5f)
        drawCircle(k, s * 0.055f, Offset(s * 0.35f, s * 0.42f)); drawCircle(k, s * 0.055f, Offset(s * 0.65f, s * 0.42f))
        val bend = (if (level == 0) 0f else (level - 3) / 2f) * s * 0.16f
        val m = Path().apply { moveTo(s * 0.31f, s * 0.65f - bend * 0.4f); quadraticTo(s * 0.5f, s * 0.65f + bend * 1.6f, s * 0.69f, s * 0.65f - bend * 0.4f) }
        drawPath(m, k, style = Stroke(s * 0.055f, cap = StrokeCap.Round))
    }
}

/** The person's photo, or their initials on their own colour. */
@Composable
fun Avatar(name: String, photo: String?, size: Dp = 44.dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current; val cs = seriesColors()
    val pic by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, photo) {
        value = photo?.takeIf { it.isNotBlank() }?.let { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { app.focusproject.notes.Attachments.load(ctx, it, 400)?.let { b -> b.asImageBitmap() } }.getOrNull() } }
    }
    val c = cs[Math.floorMod(name.trim().lowercase().hashCode(), cs.size)]
    Box(modifier.size(size).clip(CircleShape).background(c.copy(alpha = 0.22f)), Alignment.Center) {
        val p = pic
        if (p != null) androidx.compose.foundation.Image(p, name, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        else Text(name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.let { w -> (w.firstOrNull()?.take(1).orEmpty() + (if (w.size > 1) w.last().take(1) else "")).uppercase() }, fontSize = (size.value * 0.36f).sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(32.dp, 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconBubble(icon, MaterialTheme.colorScheme.primary, 72.dp)
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(16.dp)); androidx.compose.material3.Button(onClick = onAction) { Text(action) } }
    }
}

/** A figure with its name under it. */
@Composable
fun Stat(value: String, label: String, modifier: Modifier = Modifier, icon: ImageVector? = null, tint: Color = MaterialTheme.colorScheme.primary, onClick: (() -> Unit)? = null) {
    Surface(modifier.let { if (onClick != null) it.press { onClick() } else it }, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(14.dp)) {
            if (icon != null) { Icon(icon, null, Modifier.size(18.dp), tint = tint); Spacer(Modifier.height(6.dp)) }
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
    }
}

/** The mark of an off day, the same everywhere: a small labelled tag. */
@Composable
fun OffTag(reason: String, modifier: Modifier = Modifier) {
    Row(modifier.clip(CircleShape).background(offTint()).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(OffIcon, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.tertiary); Spacer(Modifier.width(5.dp))
        Text("Off day" + reason.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
val OffIcon: ImageVector get() = Icons.Outlined.BeachAccess
