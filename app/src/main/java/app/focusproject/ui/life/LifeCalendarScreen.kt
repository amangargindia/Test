package app.focusproject.ui.life

import app.focusproject.ui.FollowToday
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import app.focusproject.data.unlessCancelled
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.SegmentRow
import app.focusproject.data.TaskStatus
import app.focusproject.life.DayIndex
import app.focusproject.life.LifeFacts
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifePeople
import app.focusproject.life.LifePlan
import app.focusproject.life.LifeText
import app.focusproject.life.LifeWhen
import app.focusproject.life.TimeBlocks
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.LocalMotion
import app.focusproject.ui.OffColor
import app.focusproject.ui.OffDayBanner
import app.focusproject.ui.OutlinedTextField
import app.focusproject.ui.Routes
import app.focusproject.ui.Sheet
import app.focusproject.ui.appear
import app.focusproject.ui.calendar.DayLook
import app.focusproject.ui.calendar.DayMark
import app.focusproject.ui.calendar.MonthCalendar
import app.focusproject.ui.calendar.monthDays
import app.focusproject.ui.calendar.monthWeeks
import app.focusproject.ui.rememberNow
import app.focusproject.ui.rememberOffDays
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** An all-day line on the calendar. Tapping opens [item] for editing, or goes to [go]. */
data class DayLine(val key: String, val title: String, val color: Color, val kind: String, val item: LifeItem? = null, val go: String = "")

private val HOUR: Dp = 60.dp
private val modes = listOf("Day", "Week", "Month", "Tasks")

/** What the calendar can show, each of which can be switched off. */
private val layers = listOf("focus" to "Study time", "time" to "Tracked time", LifeKind.TASK to "Tasks", LifeKind.EVENT to "Events", "money" to "Bills, subscriptions and debts", "spent" to "Money spent", "people" to "Birthdays", "goal" to "Goals and slips")

/** What the days on show need, gathered once. */
private class Shown(val vm: AppViewModel, val items: List<LifeItem>, val tx: List<MoneyTx>, val off: Map<LocalDate, String>, val hidden: Set<String>, val now: Long, val noAmounts: Boolean)

/**
 * One calendar for everything. Study time is drawn by itself, at its real time, in the colour of its project, with
 * breaks inside the block; next to it Life tasks, events, tracked time, and all-day lines for bills, subscriptions,
 * birthdays, goals, money spent and days off. Swipe to move; the month is the app's shared calendar.
 */
@Composable
fun LifeCalendarScreen(vm: AppViewModel, nav: NavHostController, startTab: String = "", startAdd: String = "", startItem: String = "") {
    val life = vm.app.life; val prefs = vm.app.prefs
    val items by life.items.collectAsState(); val tx by life.tx.collectAsState()
    val off = rememberOffDays(prefs); val tick by prefs.changes.collectAsState()
    val hidden = remember(tick) { prefs.calendarHidden.split(',').filter { it.isNotEmpty() }.toSet() }
    var mode by rememberSaveable { mutableIntStateOf(modes.indexOf(startTab).takeIf { it >= 0 } ?: prefs.calendarView.coerceIn(0, 3)) }
    var anchorDay by rememberSaveable { mutableLongStateOf(LifeLogic.today()) }
    val anchor = LocalDate.ofEpochDay(anchorDay)
    var month by rememberSaveable { mutableStateOf(YearMonth.from(anchor)) }
    var wide by rememberSaveable { mutableStateOf(false) }
    var editing by rememberOpen()
    var seen by remember { mutableStateOf<TimeBlocks.Block?>(null) }
    var log by rememberOpen()
    var filter by remember { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val now = rememberNow(30_000).let { it - it % 60_000 }
    val shown = Shown(vm, items, tx, off, hidden, now, LocalHideMoney.current)
    val go = { d: LocalDate -> anchorDay = d.toEpochDay(); month = YearMonth.from(d) }
    FollowToday(anchorDay, { it.toEpochDay() }) { go(LocalDate.ofEpochDay(it)) }
    fun newAt(d: LocalDate, minute: Int?, kind: String, title: String = "") { editing = LifeItem(kind = kind, title = title, day = d.toEpochDay(), at = minute?.let { d.atTime(LocalTime.of(it.coerceIn(0, 1439) / 60, it.coerceIn(0, 1439) % 60)).atZone(zone).toInstant().toEpochMilli() }, amount = if (minute != null) prefs.eventMinutes.toDouble() else 0.0, tag = if (kind == LifeKind.EVENT) "0" else "NONE") }
    // "1" asks for an empty new event; anything else is what it is about, such as a link to a study task.
    var added by rememberSaveable { mutableStateOf(startAdd.isBlank()) }
    LaunchedEffect(Unit) { if (!added) { added = true; newAt(LocalDate.now(), null, LifeKind.EVENT, if (startAdd == "1") "" else "$startAdd ") } }
    // Opened from a reminder or a link: its day, and the thing itself.
    var found by rememberSaveable { mutableStateOf(startItem.isBlank()) }
    LaunchedEffect(startItem, items.isEmpty()) { if (!found) items.firstOrNull { it.id == startItem }?.let { i -> found = true; i.day?.let { go(LifeLogic.date(if (LifePlan.of(i).rule != "NONE") LifeLogic.today() else it)) }; editing = i } }

    LifeScaffold("Calendar", nav, settings = LifeArea.CALENDAR, actions = {
        if (mode != 3) { IconButton(onClick = { go(LocalDate.now()) }) { Icon(Icons.Outlined.Today, "Today") }; IconButton(onClick = { filter = true }) { Icon(Icons.Outlined.FilterList, "What to show") } }
    }, fab = { FloatingActionButton(onClick = { newAt(anchor, null, if (mode == 3) LifeKind.TASK else LifeKind.EVENT) }, containerColor = LifeArea.CALENDAR.color, contentColor = Color.White) { Icon(Icons.Outlined.Add, "Add") } }) { pad ->
        Column(Modifier.padding(pad)) {
            Segments(modes, mode, tint = LifeArea.CALENDAR.color) { mode = it }
            fun open(l: DayLine) { if (l.item != null) editing = l.item else if (l.go.startsWith("life/person") || l.go.startsWith("life/vault")) nav.navigate(l.go) else if (l.go.isNotBlank()) nav.toArea(l.go) }
            when (mode) {
                3 -> TasksTab(vm, items, { editing = it }, { vm.openInApp(it) })
                2 -> BoxWithConstraints(Modifier.fillMaxSize()) {
                    val marks = monthMarks(shown, month)
                    // The weeks fill the page; a small screen scrolls instead of squeezing the days.
                    val tall = ((maxHeight - 82.dp) / monthWeeks(month)).coerceAtLeast(74.dp)
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { MonthCalendar(month, { month = it }, look = DayLook.TALL, selected = null, tall = tall, mark = { marks(it) }) { go(it); mode = 0 } }
                }
                else -> {
                    val span = if (mode == 0) 1 else 7
                    val first = if (mode == 0) anchor else LifeLogic.weekStart(anchor)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Show the month") { month = YearMonth.from(anchor); wide = !wide }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (mode == 0) LifeLogic.dayLabel(anchorDay) else "${short(first)} to ${short(first.plusDays(6))}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Icon(if (wide) Icons.Outlined.ArrowDropUp else Icons.Outlined.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { nav.navigate("life/day/$anchorDay") }) { Icon(LifeArea.JOURNAL.icon, "Page of this day", tint = LifeArea.JOURNAL.ink) }
                    }
                    AnimatedVisibility(wide, enter = expandVertically(), exit = shrinkVertically()) { val marks = monthMarks(shown, month); MonthCalendar(month, { month = it }, Modifier.padding(horizontal = 8.dp), selected = anchor, mark = { d -> marks(d).let { m -> DayMark(fill = m.fill?.copy(alpha = 0.25f), dots = m.lines.map { it.second }.distinct() + m.bar.map { it.first }.take(1)) } }) { go(it) } }
                    AnimatedVisibility(mode == 0 && !wide) { WeekStrip(anchor, off) { go(it) } }
                    Days(shown, span, first, { d -> go(if (mode == 0) d else if (LifeLogic.weekStart(LocalDate.now()) == d) LocalDate.now() else d) }, onBlock = { if (it.kind == LifeKind.TASK || it.kind == LifeKind.EVENT) editing = it.item else seen = it }, onLine = ::open, onEmpty = { d, m -> newAt(d, m, LifeKind.EVENT) }, onDay = { go(it); mode = 0 })
                }
            }
        }
    }
    editing?.let { PlanDialog(vm, it, items) { editing = null } }
    log?.let { l -> items.firstOrNull { it.id == l.ref }?.let { t -> TrackDialog(vm, t, l) { log = null } } }
    if (filter) Sheet({ filter = false }) { Column(Modifier.padding(bottom = 16.dp)) {
        Text("What to show", Modifier.padding(horizontal = 24.dp).padding(bottom = 6.dp), style = MaterialTheme.typography.titleLarge)
        layers.forEach { (k, n) -> val on = k !in hidden; val flip = { prefs.calendarHidden = (if (on) hidden + k else hidden - k).joinToString(",") }; EditRow(null, n, onClick = flip) { Switch(on, { flip() }) } }
    } }
    seen?.let { b -> BlockSheet(vm, b, { seen = null }) { log = it } }
}

private fun short(d: LocalDate) = "${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())}"

/** What is on each day of a month and the edges of its neighbours. */
@Composable
private fun monthMarks(s: Shown, month: YearMonth): (LocalDate) -> DayMark {
    val days = remember(month, LifeLogic.firstDay) { monthDays(month.minusMonths(1)).first() to monthDays(month.plusMonths(1)).last() }
    val from = days.first.toEpochDay(); val to = days.second.toEpochDay()
    val rows by remember(from, to) { s.vm.repo.dao.observeSegmentRows(LifeLogic.startOf(from), LifeLogic.startOf(to + 1)) }.collectAsState(emptyList())
    val index = remember(s.items, s.tx, from, to) { DayIndex(s.items, s.tx, from, to) }
    val projects by s.vm.projects.collectAsState()
    val byDay = remember(rows) { rows.groupBy { LifeLogic.dayOf(it.startedAt) } }
    val made = remember(index, byDay, projects, s.off, s.hidden, s.noAmounts) { HashMap<LocalDate, DayMark>() }
    return { d -> made.getOrPut(d) {
        val blocks = blocksOf(s, index, byDay[d.toEpochDay()].orEmpty() + byDay[d.toEpochDay() - 1].orEmpty(), d, emptyMap(), projects.associate { it.id to (it.name to it.color.toInt()) })
        val focus = blocks.filter { it.kind == "focus" }; val h = focus.sumOf { it.focus } / 60.0
        val lines = dayLines(index, d, null, s.noAmounts).filter { it.kind !in s.hidden && it.kind != "spent" }.map { short(it.title) to it.color } + blocks.filter { it.kind == LifeKind.EVENT || it.kind == LifeKind.TASK }.map { LifeText.plain(it.title) to Color(it.color) }
        DayMark(if (d in s.off) OffColor else null, lines = lines, note = if (d in s.off) "off" else if (h >= 0.05) "%.1f h".format(h) else "", bar = focus.groupBy { it.color }.map { (c, g) -> Color(c) to g.sumOf { it.focus }.coerceAtLeast(1).toFloat() },
            said = (listOfNotNull(s.off[d]?.let { "day off" }) + lines.map { it.first }).joinToString(", "))
    } }
}
private fun short(t: String) = listOf("Renews: ", "Bill: ", "Slipped: ", "Income: ", "Goal due: ").fold(t) { a, p -> a.removePrefix(p) }

/** The timed blocks of one day: study sessions, events, tasks and tracked time. */
private fun blocksOf(s: Shown, index: DayIndex, rows: List<SegmentRow>, d: LocalDate, tasks: Map<String, String>, projects: Map<String, Pair<String, Int>>): List<TimeBlocks.Block> {
    val e = d.toEpochDay(); val a = LifeLogic.startOf(e); val b = LifeLogic.startOf(e + 1)
    return (TimeBlocks.sessions(rows.filter { it.startedAt < b && (it.endedAt ?: s.now) > a }, a, b, s.now, { tasks[it.taskId] ?: "Focus" }, { projects[it.projectId]?.first ?: "" }, { projects[it.projectId]?.second ?: 0xFF3F6BD8.toInt() }) +
        TimeBlocks.life(index.timedOn(e), e, s.now, LifeFacts::eventColor, LifeFacts.trackColor(s.items))).filter { it.kind !in s.hidden }.sortedBy { it.start }
}

/** The all-day lines of a day, the most important first. With [noAmounts] the bills are there without what they cost, and what was spent is not. */
internal fun dayLines(index: DayIndex, d: LocalDate, off: String?, noAmounts: Boolean = false): List<DayLine> {
    fun sum(v: Double) = if (noAmounts) "" else " " + LifeLogic.cash(v)
    val e = d.toEpochDay(); val out = mutableListOf<DayLine>(); val money = LifeArea.MONEY.color
    off?.let { out += DayLine("off", "Day off: $it", OffColor, "off") }
    index.birthdays[e].orEmpty().forEach { (p, age) -> out += DayLine("p${p.id}", "${p.title}'s birthday" + (age?.takeIf { it > 0 }?.let { ", $it" } ?: ""), Color(0xFFD5539B), "people", go = "life/person/${p.id}") }
    index.on(e).forEach { i -> when (i.kind) {
        LifeKind.EVENT -> if (i.at == null) out += DayLine(i.id, LifeText.plain(i.title), Color(LifeFacts.eventColor(i)), i.kind, i)
        LifeKind.TASK -> if (i.at == null) out += DayLine(i.id, (if (i.flag) "Done: " else "") + LifeText.plain(i.title), Color(LifeFacts.eventColor(i)), i.kind, i)
        LifeKind.BILL -> if (i.tag != "DONE") out += DayLine(i.id, (if (i.flag) "Income: " else "Bill: ") + "${i.title}${sum(i.amount)}", money, "money", go = "life/money?tab=Bills")
        LifeKind.SUBSCRIPTION -> if (!i.flag) out += DayLine(i.id, "Renews: ${i.title}${sum(i.amount)}", money, "money", go = "life/money?tab=Subscriptions")
        LifeKind.DEBT -> if (!i.flag) out += DayLine(i.id, "Debt due: ${i.title}", money, "money", go = "life/money?tab=Debts")
        LifeKind.GOAL -> if (!i.flag) out += DayLine(i.id, "Goal due: ${i.title}", LifeArea.HABITS.color, "goal", go = "life/habits?tab=Goals")
        LifeKind.SLIP -> out += DayLine(i.id, "Slipped: ${i.title}", Color(0xFF8D3B3B), "goal", go = "life/habits?tab=War%20mode")
        LifeKind.DOC -> out += DayLine(i.id, "Runs out: ${i.title}", LifeArea.VAULT.color, "money", go = "life/vault")
    } }
    index.trials[e].orEmpty().forEach { out += DayLine("t${it.id}", "Trial ends: ${it.title}", money, "money", go = "life/money?tab=Subscriptions") }
    index.spent[e]?.takeIf { it > 0 && !noAmounts }?.let { out += DayLine("spent", "Spent ${LifeLogic.cash(it)}", Color(0xFFB26A00), "spent", go = "life/money?tab=Transactions") }
    return out
}

/** The seven days around the one on show, to step to with a tap. */
@Composable
private fun WeekStrip(day: LocalDate, off: Map<LocalDate, String>, onDay: (LocalDate) -> Unit) {
    val s = LifeLogic.weekStart(day); val today = LocalDate.now(); val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp)) { (0L..6L).forEach { i -> val d = s.plusDays(i); val on = d == day
        Column(Modifier.weight(1f).padding(horizontal = 2.dp).clip(RoundedCornerShape(16.dp)).background(if (on) LifeArea.CALENDAR.color else if (d in off) OffColor.copy(alpha = 0.2f) else Color.Transparent).clickable { onDay(d) }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(d.dayOfWeek.getDisplayName(TextStyle.NARROW_STANDALONE, Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = if (on) Color.White else c.onSurfaceVariant)
            Text("${d.dayOfMonth}", style = MaterialTheme.typography.titleSmall, fontWeight = if (d == today || on) FontWeight.Bold else null, color = if (on) Color.White else if (d == today) c.primary else c.onSurface)
        }
    } }
}

/** Days or weeks to swipe through, sharing one place on the clock. */
@Composable
private fun Days(s: Shown, span: Int, first: LocalDate, onMove: (LocalDate) -> Unit, onBlock: (TimeBlocks.Block) -> Unit, onLine: (DayLine) -> Unit, onEmpty: (LocalDate, Int) -> Unit, onDay: (LocalDate) -> Unit) {
    val scroll = rememberScrollState(); val density = LocalDensity.current; val still = LocalMotion.current == 0f
    key(span, LifeLogic.firstDay) {
        val zero = remember { LifeLogic.weekStart(LocalDate.of(1900, 1, 8)) }
        fun page(d: LocalDate) = (ChronoUnit.DAYS.between(zero, d) / span).toInt()
        val pager = rememberPagerState(page(first)) { 73_000 / span }
        val at by rememberUpdatedState(first); val move by rememberUpdatedState(onMove)
        LaunchedEffect(first) { val p = page(first); if (pager.currentPage != p) { if (kotlin.math.abs(p - pager.currentPage) == 1 && !still) pager.animateScrollToPage(p) else pager.scrollToPage(p) } }
        LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { p -> val d = zero.plusDays(p.toLong() * span); if (d != at && !pager.isScrollInProgress) move(d) } }
        LaunchedEffect(Unit) { if (scroll.value == 0) scroll.scrollTo(with(density) { (HOUR * (LocalTime.now().hour - 2).coerceIn(5, 14)).roundToPx() }) }
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { it }) { p ->
            val start = zero.plusDays(p.toLong() * span); val days = remember(start) { (0L until span).map { start.plusDays(it) } }
            val a = start.toEpochDay(); val z = a + span - 1
            val rows by remember(a) { s.vm.repo.dao.observeSegmentRows(LifeLogic.startOf(a), LifeLogic.startOf(z + 1)) }.collectAsState(emptyList())
            val tasks by s.vm.taskById.collectAsState(); val projects by s.vm.projects.collectAsState()
            val index = remember(s.items, s.tx, a) { DayIndex(s.items, s.tx, a, z) }
            val names = remember(rows, tasks) { rows.mapNotNull { r -> tasks[r.taskId]?.let { r.taskId to it.title } }.toMap() }
            val blocks = remember(rows, index, names, projects, s.hidden, s.now) { val pr = projects.associate { it.id to (it.name to it.color.toInt()) }; days.associateWith { d -> blocksOf(s, index, rows, d, names, pr) } }
            val lines = remember(index, s.off, s.hidden, s.noAmounts) { days.associateWith { d -> dayLines(index, d, s.off[d], s.noAmounts).filter { it.kind !in s.hidden } } }
            TimeGrid(s.vm, days, blocks, lines, s.off, s.now, scroll, onBlock, onLine, onEmpty, onDay)
        }
    }
}

@Composable
private fun TimeGrid(vm: AppViewModel, days: List<LocalDate>, blocks: Map<LocalDate, List<TimeBlocks.Block>>, lines: Map<LocalDate, List<DayLine>>, off: Map<LocalDate, String>, now: Long, scroll: androidx.compose.foundation.ScrollState, onBlock: (TimeBlocks.Block) -> Unit, onLine: (DayLine) -> Unit, onEmpty: (LocalDate, Int) -> Unit, onDay: (LocalDate) -> Unit) {
    val density = LocalDensity.current; val today = LocalDate.now(); val wide = days.size == 1; val c = MaterialTheme.colorScheme
    val rule = c.outlineVariant.copy(alpha = 0.5f); val haptic = LocalHapticFeedback.current
    Column(Modifier.fillMaxSize()) {
        if (wide) {
            off[days[0]]?.let { r -> OffDayBanner(r, Modifier.padding(12.dp, 4.dp)) }
            val f = blocks[days[0]].orEmpty().filter { it.kind == "focus" }
            if (f.isNotEmpty()) Text("Studied  " + f.groupBy { it.sub }.entries.joinToString("  ·  ") { (n, l) -> "$n ${LifeLogic.minutes(l.sumOf { it.focus }.toLong())}" }, Modifier.padding(horizontal = 16.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth().heightIn(max = 170.dp).verticalScroll(rememberScrollState())) {
            Box(Modifier.width(44.dp))
            days.forEach { d -> Column(Modifier.weight(1f).padding(horizontal = 1.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (!wide) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (d in off) OffColor.copy(alpha = 0.25f) else Color.Transparent).clickable { onDay(d) }.padding(2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                    Box(Modifier.size(26.dp).background(if (d == today) LifeArea.CALENDAR.color else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) { Text("${d.dayOfMonth}", style = MaterialTheme.typography.titleSmall, color = if (d == today) Color.White else c.onSurface) }
                }
                lines[d].orEmpty().filter { it.kind != "off" || !wide }.forEach { b -> Chip(b, if (wide) 13 else 9) { onLine(b) } }
            } }
        }
        HorizontalDivider(Modifier.padding(top = 2.dp), color = rule)
        Row(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Column(Modifier.width(44.dp)) { (0..23).forEach { h -> Box(Modifier.height(HOUR).fillMaxWidth()) { if (h > 0) Text("%02d:00".format(h), Modifier.align(Alignment.TopEnd).offset(y = (-7).dp).padding(end = 6.dp), fontSize = 10.sp, color = c.onSurfaceVariant) } } }
            days.forEach { d ->
                val list = blocks[d].orEmpty(); val lanes = remember(list) { TimeBlocks.lanes(list) }; val hourPx = with(density) { HOUR.toPx() }
                val touch = remember(d) { { y: Float -> onEmpty(d, ((y / hourPx * 60).toInt() / 30 * 30).coerceIn(0, 1410)) } }
                BoxWithConstraints(Modifier.weight(1f).height(HOUR * 24).background(if (d in off) OffColor.copy(alpha = 0.08f) else Color.Transparent)
                    .drawBehind { for (h in 0..23) drawLine(rule, Offset(0f, h * hourPx), Offset(size.width, h * hourPx), 1f); drawLine(rule, Offset(0f, 0f), Offset(0f, size.height), 1f) }.pointerInput(d) { detectTapGestures { touch(it.y) } }) {
                    list.forEachIndexed { i, b ->
                        val (lane, width) = lanes[i]; val w = maxWidth / width
                        // A short block keeps its place; it is only drawn tall enough to see, never tall enough to push others aside.
                        val room = list.drop(i + 1).filter { it.start >= b.end }.minOfOrNull { it.start }?.let { HOUR * ((it - b.start) / 60f) } ?: 100.dp
                        val tall = maxOf(HOUR * (b.minutes / 60f), minOf(18.dp, room).coerceAtLeast(4.dp))
                        // Held and dragged, an event or a task moves to another time of the day, in steps of a quarter of an hour.
                        val own = b.item?.takeIf { it.day == d.toEpochDay() && (it.kind == LifeKind.EVENT || it.kind == LifeKind.TASK) && LifePlan.of(it).rule == "NONE" && it.at != null }
                        var pulled by remember(b.key, b.start) { mutableFloatStateOf(0f) }; val step = (pulled / hourPx * 4).let { Math.round(it) } * 15
                        val hold = if (own == null) Modifier else Modifier.pointerInput(b.key, b.start) { detectDragGesturesAfterLongPress(onDragStart = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }, onDragCancel = { pulled = 0f }, onDragEnd = {
                            val by = (Math.round(pulled / hourPx * 4) * 15).coerceIn(-b.start, 1435 - b.start); if (by != 0) vm.run { vm.app.life.put(own.copy(at = own.at!! + by * 60_000L)) } else pulled = 0f
                        }) { ch, drag -> ch.consume(); pulled += drag.y } }
                        val y = HOUR * ((b.start + step).coerceIn(0, 1435) / 60f)
                        BlockBox(b, Modifier.offset(x = w * lane, y = y).width(w).height(tall).padding(start = 1.dp, end = 2.dp, bottom = 1.dp).then(hold), tall, wide, if (step != 0) clock(b.start + step) else null) { onBlock(b) }
                    }
                    if (d == today) { val n = java.time.Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalTime(); val y = HOUR * (n.hour + n.minute / 60f)
                        Box(Modifier.offset(y = y - 1.dp).fillMaxWidth().height(2.dp).background(c.error)); Box(Modifier.offset(x = (-4).dp, y = y - 5.dp).size(10.dp).background(c.error, CircleShape)) }
                }
            }
        }
    }
}

/** Black or white, whichever reads better on the colour. */
internal fun inkOn(c: Color): Color = if (c.luminance() > 0.25f) Color(0xFF191919) else Color.White

@Composable
private fun BlockBox(b: TimeBlocks.Block, modifier: Modifier, tall: Dp, wide: Boolean, moving: String?, onClick: () -> Unit) {
    val c = Color(b.color); val shape = RoundedCornerShape(8.dp); val done = b.kind == LifeKind.TASK && b.item?.flag == true; val solid = b.kind == "focus" || b.kind == LifeKind.EVENT
    val ink = if (solid) inkOn(c) else MaterialTheme.colorScheme.onSurface
    Box(modifier.clip(shape).background(MaterialTheme.colorScheme.surface).background(if (solid) c else c.copy(alpha = if (done) 0.12f else 0.28f)).clickable(onClick = onClick)) {
        // Breaks: a lighter band inside the block, at the time they were taken.
        b.breaks.forEach { r -> Box(Modifier.offset(y = tall * ((r.first - b.start).toFloat() / b.minutes)).fillMaxWidth().height(tall * ((r.last - r.first).toFloat() / b.minutes)).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.45f))) }
        if (!solid) Box(Modifier.width(4.dp).fillMaxSize().background(c))
        if (tall >= 13.dp) Column(Modifier.padding(start = if (solid) 6.dp else 9.dp, end = 3.dp, top = if (tall < 22.dp) 0.dp else 3.dp)) {
            Text((moving?.let { "$it  " } ?: "") + LifeText.plain(b.title), fontSize = if (wide) 13.sp else 9.sp, lineHeight = if (wide) 15.sp else 11.sp, color = ink, maxLines = if (tall < 34.dp) 1 else 3, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium, textDecoration = if (done) TextDecoration.LineThrough else null)
            if (wide && tall >= 38.dp) Text("${clock(b.start)} to ${clock(b.end)}" + (if (b.kind == "focus") ", ${LifeLogic.minutes(b.focus.toLong())}" else "") + (b.item?.let { LifePlan.of(it).place }?.takeIf { it.isNotBlank() } ?: b.sub).let { if (it.isNotBlank()) "  ·  $it" else "" }, fontSize = 11.sp, lineHeight = 13.sp, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Chip(b: DayLine, size: Int, onClick: () -> Unit) {
    Text(b.title, Modifier.fillMaxWidth().padding(vertical = 1.dp).clip(RoundedCornerShape(8.dp)).background(b.color).clickable(onClick = onClick).padding(horizontal = if (size > 10) 10.dp else 3.dp, vertical = if (size > 10) 5.dp else 1.dp), fontSize = size.sp, lineHeight = (size + 2).sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = inkOn(b.color))
}

/** A study session or tracked time, looked at. */
@Composable
private fun BlockSheet(vm: AppViewModel, b: TimeBlocks.Block, onClose: () -> Unit, onEdit: (LifeItem) -> Unit) {
    val task by produceState<String?>(null, b.sessionId) { value = b.sessionId?.let { runCatching { vm.repo.dao.session(it)?.taskId }.unlessCancelled().getOrNull() } }
    Sheet(onClose) { Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(14.dp).background(Color(b.color), RoundedCornerShape(4.dp))); Spacer(Modifier.width(12.dp)); Text(b.title, style = MaterialTheme.typography.titleLarge) }
        if (b.sub.isNotBlank()) Text(b.sub, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Stat("${clock(b.start)} to ${clock(b.end)}", "When"); Stat(LifeLogic.minutes(b.focus.toLong()), if (b.kind == "focus") "Of focus" else "Long")
            if (b.breaks.isNotEmpty()) Stat(LifeLogic.minutes(b.breaks.sumOf { it.last - it.first }.toLong()), "${b.breaks.size} break${if (b.breaks.size == 1) "" else "s"}")
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            b.sessionId?.let { s -> TextButton(onClick = { onClose(); vm.openInApp("log/$s") }) { Text("Session log") } }
            if (task != null) Button(onClick = { onClose(); vm.openInApp(Routes.task(task!!)) }) { Text("Open task") }
            else if (b.item != null && !b.item.flag) Button(onClick = { onClose(); onEdit(b.item) }) { Text("Edit") }
        }
    } }
}

/** Every task in one list: Life tasks by when they are due, and study tasks that have a date. */
@Composable
private fun TasksTab(vm: AppViewModel, items: List<LifeItem>, onEdit: (LifeItem) -> Unit, onStudy: (String) -> Unit) {
    val life = vm.app.life; val today = LifeLogic.today()
    val people = remember(items) { LifePeople.people(items) }
    val study by vm.taskById.collectAsState(); val habits by vm.habitById.collectAsState()
    var add by rememberSaveable { mutableStateOf("") }
    var showDone by rememberSaveable { mutableStateOf(false) }
    val tasks = remember(items) { items.filter { it.kind == LifeKind.TASK } }
    val open = remember(tasks) { tasks.filter { !it.flag }.sortedWith(compareBy({ it.day ?: Long.MAX_VALUE }, { it.at ?: Long.MAX_VALUE }, { it.createdAt })) }
    val groups = listOf("Overdue" to open.filter { it.day != null && it.day < today }, "Today" to open.filter { it.day == today }, "Tomorrow" to open.filter { it.day == today + 1 },
        "Next 7 days" to open.filter { it.day != null && it.day in today + 2..today + 7 }, "Later" to open.filter { it.day != null && it.day > today + 7 }, "No date" to open.filter { it.day == null })
    val due = remember(study, today) { study.values.filter { it.deletedAt == null && it.status != TaskStatus.DONE && it.dueDate != null && LifeLogic.dayOf(it.dueDate) <= today + 14 }.sortedBy { it.dueDate } }
    val doneToday = tasks.count { it.flag && LifeLogic.dayOf(it.updatedAt) == today }; val left = groups[0].second.size + groups[1].second.size
    val read = remember(add) { LifeWhen.parse(add) }
    fun save() { val d = PlanDraft(LifeItem(kind = LifeKind.TASK, tag = "NONE"), false, LifePlan()).also { it.title = androidx.compose.ui.text.input.TextFieldValue(add) }.build(); vm.run { life.put(d) }; add = "" }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            if (left + doneToday > 0) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                val part = doneToday.toFloat() / (left + doneToday); val p by androidx.compose.animation.core.animateFloatAsState(part, androidx.compose.animation.core.tween((LocalMotion.current * 900).toInt()), label = "done")
                Box(contentAlignment = Alignment.Center) { CircularProgressIndicator({ p }, Modifier.size(46.dp), color = LifeArea.CALENDAR.color, strokeWidth = 5.dp, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest); Text("$doneToday", style = MaterialTheme.typography.titleSmall) }
                Column(Modifier.padding(start = 14.dp)) { Text(if (left == 0) "All done for today" else "$left left for today", style = MaterialTheme.typography.titleMedium); Text("$doneToday finished today", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            OutlinedTextField(add, { add = it }, Modifier.fillMaxWidth().padding(16.dp, 6.dp), singleLine = true, label = { Text("Add a task") }, placeholder = { Text("Call @Asha tomorrow at 6 pm") }, supportingText = if (read.any) ({ Text(LifeWhen.say(read)) }) else null, shape = RoundedCornerShape(18.dp),
                trailingIcon = { if (add.isNotBlank()) IconButton(onClick = ::save) { Icon(Icons.Outlined.Add, "Add the task") } }, keyboardActions = KeyboardActions(onDone = { if (add.isNotBlank()) save() }), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done))
        }
        if (open.isEmpty()) item { Hint("No open tasks. Write one above; a day, a time and \"every Monday\" in it are understood.") }
        groups.filter { it.second.isNotEmpty() }.forEach { (name, l) ->
            item(key = name) { Row(Modifier.padding(start = 20.dp, top = 14.dp, bottom = 2.dp).animateItem(), verticalAlignment = Alignment.CenterVertically) {
                Text(name, style = MaterialTheme.typography.titleSmall, color = if (name == "Overdue") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface); Text("  ${l.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (name == "Overdue") { Spacer(Modifier.weight(1f)); TextButton(onClick = { vm.run { l.forEach { t -> life.put(t.moveTo(today)) } } }) { Text("Move to today") } }
            } }
            items(l, key = { it.id }) { t -> TaskSwipe(Modifier.animateItem(), onDone = { vm.run { life.setDone(t, true) } }, onLater = { vm.run { life.put(t.moveTo(maxOf(today, t.day ?: today) + 1)) }; vm.toast("Moved to " + LifeLogic.dayWords(maxOf(today, t.day ?: today) + 1)) }) {
                TaskRow(t, people, Modifier, { v -> vm.run { life.setDone(t, v) } }) { onEdit(t) } } }
        }
        if (due.isNotEmpty()) {
            item { Text("Study tasks due", Modifier.padding(start = 20.dp, top = 18.dp, bottom = 2.dp), style = MaterialTheme.typography.titleSmall) }
            items(due, key = { "s" + it.id }) { t -> val late = LifeLogic.dayOf(t.dueDate!!) < today
                Row(Modifier.fillMaxWidth().animateItem().clickable { onStudy("task/${t.id}?tab=notes") }.padding(start = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(false, { vm.toggleTask(t) }, colors = CheckboxDefaults.colors(uncheckedColor = Color((habits[t.habitId]?.color ?: 0xFF3F6BD8).toInt())))
                    Box(Modifier.size(4.dp, 30.dp).background(Color((habits[t.habitId]?.color ?: 0xFF3F6BD8).toInt()), RoundedCornerShape(5.dp)))
                    Column(Modifier.weight(1f).padding(start = 14.dp)) { Text(t.title, style = MaterialTheme.typography.bodyLarge); Text(listOfNotNull(LifeLogic.dayLabel(LifeLogic.dayOf(t.dueDate)), habits[t.habitId]?.name).joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
                    IconButton(onClick = { onStudy("start/${t.id}") }) { Icon(Icons.Outlined.PlayArrow, "Start the timer for ${t.title}", tint = LifeArea.CALENDAR.color) }
                } }
        }
        val done = tasks.filter { it.flag }.sortedByDescending { it.updatedAt }
        if (done.isNotEmpty()) {
            item { TextButton(onClick = { showDone = !showDone }, Modifier.padding(8.dp)) { Text(if (showDone) "Hide finished" else "Show ${done.size} finished") } }
            if (showDone) items(done.take(100), key = { it.id }) { t -> TaskRow(t, people, Modifier.animateItem(), { v -> vm.run { life.setDone(t, v) } }) { onEdit(t) } }
        }
        item { Gap(90) }
    }
}

/** The same task on another day, at the same time of it. */
internal fun LifeItem.moveTo(to: Long) = copy(day = to, at = at?.let { a -> day?.let { a + LifeLogic.startOf(to) - LifeLogic.startOf(it) } ?: a })

/** A task can be swept to the right when it is done, and to the left when it is for tomorrow. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskSwipe(modifier: Modifier, onDone: () -> Unit, onLater: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState(); val scope = rememberCoroutineScope(); val haptic = LocalHapticFeedback.current
    SwipeToDismissBox(state, modifier = modifier, onDismiss = { way ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress); if (way == SwipeToDismissBoxValue.StartToEnd) onDone() else if (way == SwipeToDismissBoxValue.EndToStart) onLater()
        // The row may stay (a task that comes back, or one that only moved down the list), so it goes back to its place.
        scope.launch { state.reset() }
    }, backgroundContent = {
        val done = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd; val color = if (done) moneyIn else LifeArea.CALENDAR.color
        if (state.dismissDirection != SwipeToDismissBoxValue.Settled) Row(Modifier.fillMaxSize().background(color.copy(alpha = 0.16f)).padding(horizontal = 24.dp), if (done) Arrangement.Start else Arrangement.End, Alignment.CenterVertically) {
            Icon(if (done) Icons.Outlined.TaskAlt else Icons.Outlined.Event, null, tint = color); Text(if (done) "Done" else "Tomorrow", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.labelLarge)
        }
    }) { Surface { content() } }
}

@Composable
internal fun TaskRow(t: LifeItem, people: List<LifeItem>, modifier: Modifier = Modifier, onDone: (Boolean) -> Unit, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current; val plan = remember(t) { LifePlan.of(t) }
    Row(modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(t.flag, { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onDone(it) }, colors = CheckboxDefaults.colors(checkedColor = LifeArea.CALENDAR.color))
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            MentionText(t.title, people, style = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (t.flag) TextDecoration.LineThrough else null, color = if (t.flag) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface), onPerson = { onClick() })
            val sub = listOfNotNull(t.day?.let { LifeLogic.dayLabel(it) }, t.at?.let { TimeBlocks.at(it) }, plan.rule.takeIf { it != "NONE" }?.let { LifePlan.ruleName(it).lowercase() }, plan.place.takeIf { it.isNotBlank() }, LifeText.plain(t.body).takeIf { it.isNotBlank() }?.replace('\n', ' ')).joinToString("  ·  ")
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = if (t.day != null && t.day < LifeLogic.today() && !t.flag) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (plan.remind.isNotEmpty() && !t.flag) Icon(Icons.Outlined.Notifications, "Has a reminder", Modifier.padding(end = 8.dp).size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
