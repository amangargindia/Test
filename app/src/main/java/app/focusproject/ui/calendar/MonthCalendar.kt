package app.focusproject.ui.calendar

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.focusproject.life.LifeLogic
import app.focusproject.ui.LocalMotion
import app.focusproject.ui.Sheet
import app.focusproject.ui.life.Thumb
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/*
 * The one calendar of the app. The Life calendar's month, the journal, the study calendar and every date picker are
 * this file: they differ only in the marks they put on a day. Swipe or use the arrows to change month; tap the name of
 * the month to jump to any month of any year. The first day of the week comes from Settings.
 */

/** What a day carries. Each screen fills in what it has. */
data class DayMark(
    val fill: Color? = null, val dots: List<Color> = emptyList(), val lines: List<Pair<String, Color>> = emptyList(), val note: String = "",
    val bar: List<Pair<Color, Float>> = emptyList(), val ring: Color? = null, val image: String? = null, val said: String = "",
)
private val NONE = DayMark()

/** ROUND: a small calendar for picking a day. SQUARE: shaded squares, for heat, moods and photos. TALL: a page of days with what is on them. */
enum class DayLook { ROUND, SQUARE, TALL }

private const val FIRST_YEAR = 1900
private fun pageOf(m: YearMonth) = (m.year - FIRST_YEAR) * 12 + m.monthValue - 1
private fun monthOf(p: Int): YearMonth = YearMonth.of(FIRST_YEAR + p / 12, p % 12 + 1)

/** How many weeks a month touches: four to six. */
fun monthWeeks(m: YearMonth, first: DayOfWeek = LifeLogic.firstDay): Int = ((m.atDay(1).dayOfWeek.value - first.value + 7) % 7 + m.lengthOfMonth() + 6) / 7

/** The days of a month with those before and after it that fill six weeks. A page shows [monthWeeks] of them. */
fun monthDays(m: YearMonth, first: DayOfWeek = LifeLogic.firstDay): List<LocalDate> {
    val s = m.atDay(1).with(java.time.temporal.TemporalAdjusters.previousOrSame(first)); return (0L until 42L).map { s.plusDays(it) }
}

@Composable
fun MonthCalendar(month: YearMonth, onMonth: (YearMonth) -> Unit, modifier: Modifier = Modifier, look: DayLook = DayLook.ROUND, selected: LocalDate? = null, tall: Dp = 92.dp,
                  actions: @Composable RowScope.() -> Unit = {}, mark: (LocalDate) -> DayMark = { NONE }, onDay: (LocalDate) -> Unit) {
    val today = LocalDate.now(); val here = YearMonth.from(today)
    // What is on the page: 0 the days, 1 the months of a year, 2 the years.
    var level by remember { mutableIntStateOf(0) }; val choosing = level > 0
    var year by remember(month.year) { mutableIntStateOf(month.year) }
    val pager = rememberPagerState(pageOf(month)) { 2400 }
    val shown by rememberUpdatedState(month); val tell by rememberUpdatedState(onMonth)
    val still = LocalMotion.current == 0f
    LaunchedEffect(month) { val p = pageOf(month); if (pager.currentPage != p) { if (kotlin.math.abs(pager.currentPage - p) == 1 && !still) pager.animateScrollToPage(p) else pager.scrollToPage(p) } }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { if (monthOf(it) != shown && !pager.isScrollInProgress) tell(monthOf(it)) } }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = when (level) { 0 -> "Choose a month"; 1 -> "Choose a year"; else -> "Back to the days" }) { if (level == 0) year = month.year; level = (level + 1) % 3 }.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (level == 2) "Years" else if (choosing) "$year" else month.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault()) + if (month.year == today.year) "" else " ${month.year}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Icon(Icons.Outlined.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.weight(1f))
            actions()
            if (month != here) IconButton(onClick = { level = 0; onMonth(here) }) { Icon(Icons.Outlined.Today, "This month") }
            if (level < 2) {
                IconButton(onClick = { if (choosing) year-- else onMonth(month.minusMonths(1)) }) { Icon(Icons.Outlined.ChevronLeft, if (choosing) "Previous year" else "Previous month") }
                IconButton(onClick = { if (choosing) year++ else onMonth(month.plusMonths(1)) }) { Icon(Icons.Outlined.ChevronRight, if (choosing) "Next year" else "Next month") }
            }
        }
        val ms = (LocalMotion.current * 440).toInt()
        AnimatedContent(level, transitionSpec = { val out = targetState > initialState; (fadeIn(tween(ms)) + scaleIn(tween(ms), if (out) 1.08f else 0.94f)) togetherWith (fadeOut(tween(ms / 2)) + scaleOut(tween(ms), if (out) 0.94f else 1.08f)) }, label = "months") { l ->
            if (l == 2) YearGrid(year) { year = it; level = 1 }
            else if (l == 1) MonthGrid(year, month) { level = 0; onMonth(it) }
            else Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
                    (0L..6L).forEach { i -> val d = LifeLogic.firstDay.plus(i); Text(d.getDisplayName(TextStyle.NARROW_STANDALONE, Locale.getDefault()), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (d.value > 5) 0.7f else 1f)) }
                }
                HorizontalPager(pager, Modifier.fillMaxWidth().then(if (still) Modifier else Modifier.animateContentSize(tween(ms))), beyondViewportPageCount = 0, verticalAlignment = Alignment.Top, key = { it }) { p ->
                    val m = monthOf(p); val days = remember(p, LifeLogic.firstDay) { monthDays(m).take(monthWeeks(m) * 7) }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) { days.chunked(7).forEach { week -> Row(Modifier.fillMaxWidth()) { week.forEach { d ->
                        DayCell(d, YearMonth.from(d) == m, d == today, d == selected, look, mark(d), tall, Modifier.weight(1f)) { onDay(d) }
                    } } } }
                }
            }
        }
    }
}

/** Years to choose from, for days long ago such as a birthday. */
@Composable
private fun YearGrid(year: Int, onPick: (Int) -> Unit) {
    val first = FIRST_YEAR; val now = LocalDate.now().year; val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState(((year - first) / 4 * 4 - 8).coerceAtLeast(0))
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(androidx.compose.foundation.lazy.grid.GridCells.Fixed(4), Modifier.fillMaxWidth().height(264.dp).padding(8.dp), grid) {
        items(now + 30 - first) { i -> val y = first + i
            Box(Modifier.padding(4.dp).height(44.dp).clip(RoundedCornerShape(14.dp)).background(if (y == year) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh).clickable { onPick(y) }, contentAlignment = Alignment.Center) { Text("$y", style = MaterialTheme.typography.titleSmall, color = if (y == year) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) }
        }
    }
}

/** The twelve months of [year] to choose from. */
@Composable
fun MonthGrid(year: Int, month: YearMonth, onPick: (YearMonth) -> Unit) {
    val here = YearMonth.now()
    Column(Modifier.fillMaxWidth().padding(8.dp)) {
        (1..12).chunked(3).forEach { row -> Row(Modifier.fillMaxWidth()) { row.forEach { m ->
            val ym = YearMonth.of(year, m)
            Box(Modifier.weight(1f).padding(4.dp).height(56.dp).clip(RoundedCornerShape(16.dp)).background(if (ym == month) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)
                .then(if (ym == here && ym != month) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)) else Modifier).clickable { onPick(ym) }, contentAlignment = Alignment.Center) {
                Text(ym.month.getDisplayName(TextStyle.SHORT_STANDALONE, Locale.getDefault()), style = MaterialTheme.typography.titleSmall, color = if (ym == month) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
            }
        } } }
    }
}

/** A month between two arrows, for pages that show a month at a time without its days. Its name opens the months of the year. */
@Composable
fun MonthBar(month: YearMonth, onMonth: (YearMonth) -> Unit, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    var open by remember { mutableStateOf(false) }; var year by remember(open) { mutableIntStateOf(month.year) }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onMonth(month.minusMonths(1)) }) { Icon(Icons.Outlined.ChevronLeft, "Previous month") }
        Row(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Choose a month") { open = true }.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(month.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault()) + if (month.year == LocalDate.now().year) "" else " ${month.year}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Icon(Icons.Outlined.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = { onMonth(month.plusMonths(1)) }) { Icon(Icons.Outlined.ChevronRight, "Next month") }
        Spacer(Modifier.weight(1f)); actions()
    }
    if (open) Sheet({ open = false }) {
        Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("$year", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = { year-- }) { Icon(Icons.Outlined.ChevronLeft, "Previous year") }; IconButton(onClick = { year++ }) { Icon(Icons.Outlined.ChevronRight, "Next year") }
            }
            MonthGrid(year, month) { open = false; onMonth(it) }
        }
    }
}

private fun ink(c: Color) = if (c.luminance() > 0.25f) Color(0xFF191919) else Color.White

@Composable
private fun DayCell(d: LocalDate, inside: Boolean, today: Boolean, selected: Boolean, look: DayLook, m: DayMark, tall: Dp, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val said = d.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy")) + (if (m.said.isNotBlank()) ", ${m.said}" else "")
    val read = Modifier.clearAndSetSemantics { contentDescription = said; this.selected = selected; onClick { onClick(); true } }
    if (look == DayLook.TALL) {
        val shape = RoundedCornerShape(10.dp)
        Column(modifier.height(tall).padding(1.dp).clip(shape).background(if (selected) c.primary.copy(alpha = 0.16f) else m.fill?.copy(alpha = 0.24f) ?: if (inside) c.surfaceContainerLow else Color.Transparent)
            .then(if (selected) Modifier.border(1.5.dp, c.primary, shape) else Modifier).clickable(onClick = onClick).then(read).padding(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(20.dp).background(if (today) c.primary else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) { Text("${d.dayOfMonth}", fontSize = 11.sp, lineHeight = 13.sp, fontWeight = if (today) FontWeight.Bold else FontWeight.Medium, color = if (today) c.onPrimary else if (inside) c.onSurface else c.onSurfaceVariant.copy(alpha = 0.5f)) }
                Text(m.note, Modifier.weight(1f), fontSize = 9.sp, lineHeight = 11.sp, textAlign = TextAlign.End, maxLines = 1, color = c.onSurfaceVariant)
            }
            val room = ((tall.value - 34f) / 13f).toInt().coerceAtLeast(1)
            val fits = if (m.lines.size > room) room - 1 else room
            m.lines.take(fits).forEach { (t, col) -> Text(t, Modifier.fillMaxWidth().padding(top = 1.dp).clip(RoundedCornerShape(4.dp)).background(col.copy(alpha = if (inside) 1f else 0.5f)).padding(horizontal = 3.dp), fontSize = 9.sp, lineHeight = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip, color = ink(col)) }
            if (m.lines.size > fits) Text("+${m.lines.size - fits}", fontSize = 9.sp, lineHeight = 11.sp, color = c.onSurfaceVariant)
            if (m.bar.isNotEmpty()) { Spacer(Modifier.weight(1f)); Row(Modifier.fillMaxWidth().height(4.dp), horizontalArrangement = Arrangement.spacedBy(1.dp)) { m.bar.forEach { (col, w) -> Box(Modifier.weight(w.coerceAtLeast(0.01f)).fillMaxHeight().background(col, RoundedCornerShape(2.dp))) } } }
        }
        return
    }
    val round = look == DayLook.ROUND; val shape = if (round) CircleShape else RoundedCornerShape(10.dp)
    val ground = when { selected && round -> c.primary; m.fill != null -> m.fill; round -> Color.Transparent; else -> c.surfaceContainerHigh.copy(alpha = if (inside) 0.7f else 0.25f) }
    val line = when { selected && !round -> c.primary; today -> c.primary; m.ring != null -> m.ring; else -> null }
    Box(modifier.aspectRatio(1f).padding(if (round) 3.dp else 2.dp).clip(shape).background(if (inside) ground else ground.copy(alpha = ground.alpha * 0.4f)).then(if (line != null && !(selected && round)) Modifier.border(if (selected) 2.5.dp else 1.5.dp, line, shape) else Modifier).clickable(onClick = onClick).then(read), contentAlignment = Alignment.Center) {
        if (m.image != null && inside) { Thumb(m.image, "", Modifier.fillMaxSize(), 160, onClick); Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f))) }
        val on = when { m.image != null && inside -> Color.White; selected && round -> c.onPrimary; !inside -> c.onSurfaceVariant.copy(alpha = 0.45f); m.fill != null && m.fill.alpha > 0.6f -> ink(m.fill); else -> c.onSurface }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${d.dayOfMonth}", style = MaterialTheme.typography.labelLarge, fontWeight = if (today || selected) FontWeight.Bold else FontWeight.Medium, color = on, maxLines = 1)
            if (m.note.isNotBlank()) Text(m.note, fontSize = 9.sp, lineHeight = 10.sp, color = on, maxLines = 1)
            if (m.dots.isNotEmpty() && inside) Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { m.dots.take(3).forEach { Box(Modifier.size(5.dp).background(if ((selected && round) || (m.fill != null && m.fill.alpha > 0.6f) || m.image != null) on else it, CircleShape)) } }
        }
    }
}

private const val WEEKS = 12_000
private val FIRST_DAY: LocalDate = LocalDate.of(1900, 1, 1) // a Monday

/** One week in a row, for pages about a single day. Swipe for other weeks. */
@Composable
fun WeekStrip(day: LocalDate, modifier: Modifier = Modifier, mark: (LocalDate) -> DayMark = { NONE }, onDay: (LocalDate) -> Unit) {
    val first = LifeLogic.firstDay; val today = LocalDate.now()
    fun start(p: Int) = FIRST_DAY.with(java.time.temporal.TemporalAdjusters.previousOrSame(first)).plusWeeks(p.toLong())
    fun page(d: LocalDate) = ChronoUnit.WEEKS.between(start(0), d).toInt()
    val pager = rememberPagerState(page(day)) { WEEKS }; val still = LocalMotion.current == 0f
    LaunchedEffect(day, first) { val p = page(day); if (pager.currentPage != p) { if (kotlin.math.abs(pager.currentPage - p) == 1 && !still) pager.animateScrollToPage(p) else pager.scrollToPage(p) } }
    HorizontalPager(pager, modifier.fillMaxWidth(), beyondViewportPageCount = 0, key = { it }) { p ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) { (0L..6L).forEach { i -> val d = start(p).plusDays(i)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(d.dayOfWeek.getDisplayName(TextStyle.NARROW_STANDALONE, Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                DayCell(d, true, d == today, d == day, DayLook.ROUND, mark(d), 0.dp, Modifier.widthIn(max = 52.dp)) { onDay(d) }
            }
        } }
    }
}

/** Picks a day. One tap picks it and closes; the usual days have a button of their own. */
@Composable
fun DayPicker(day: Long, onDismiss: () -> Unit, clear: (() -> Unit)? = null, title: String = "Pick a day", latest: Long = Long.MAX_VALUE, window: Boolean = false, mark: (LocalDate) -> DayMark = { NONE }, onPick: (Long) -> Unit) {
    val start = LocalDate.ofEpochDay(day); val today = LocalDate.now()
    var month by remember { mutableStateOf(YearMonth.from(start)) }
    fun pick(d: LocalDate) { if (d.toEpochDay() > latest) return; onDismiss(); onPick(d.toEpochDay()) }
    Sheet(onDismiss, window) {
        Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
            Text(title, Modifier.padding(start = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.titleLarge)
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Yesterday" to today.minusDays(1), "Today" to today, "Tomorrow" to today.plusDays(1)).filter { it.second.toEpochDay() <= latest }.forEach { (n, d) -> FilterChip(d == start, { pick(d) }, label = { Text(n, maxLines = 1) }) }
                clear?.let { AssistChip(onClick = { onDismiss(); it() }, label = { Text("None") }) }
            }
            MonthCalendar(month, { month = it }, selected = start, mark = mark) { pick(it) }
            val gap = ChronoUnit.DAYS.between(today, start)
            Text(LifeLogic.dayLabel(day) + when { gap > 1 -> ", in $gap days"; gap < -1 -> ", ${-gap} days ago"; else -> "" }, Modifier.padding(start = 12.dp, top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Picks a time on a clock face, or by typing it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePick(time: LocalTime, onDismiss: () -> Unit, title: String = "Pick a time", clear: (() -> Unit)? = null, clearLabel: String = "All day", onPick: (LocalTime) -> Unit) {
    val st = rememberTimePickerState(time.hour, time.minute, android.text.format.DateFormat.is24HourFormat(androidx.compose.ui.platform.LocalContext.current))
    var typed by remember { mutableStateOf(false) }
    Sheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge); TextButton(onClick = { typed = !typed }) { Text(if (typed) "Clock" else "Type it") } }
            Spacer(Modifier.height(12.dp))
            if (typed) TimeInput(st) else TimePicker(st)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                clear?.let { TextButton(onClick = { onDismiss(); it() }) { Text(clearLabel) } }
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Button(onClick = { onDismiss(); onPick(LocalTime.of(st.hour, st.minute)) }) { Text("Set") }
            }
        }
    }
}
