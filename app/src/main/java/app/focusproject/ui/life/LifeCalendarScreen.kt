package app.focusproject.ui.life

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.life.LifeLogic
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import app.focusproject.data.TaskStatus
import app.focusproject.life.LifeFacts
import app.focusproject.life.LifePeople
import app.focusproject.life.LifeQuick
import app.focusproject.life.TimeBlocks
import app.focusproject.ui.OffColor
import app.focusproject.ui.OffDayBanner
import app.focusproject.ui.OutlinedTextField
import app.focusproject.ui.Routes
import app.focusproject.ui.rememberNow
import app.focusproject.ui.rememberOffDays

/** An all-day line on the calendar. Tapping opens [item] for editing, or goes to [go]. */
data class DayLine(val key: String, val title: String, val color: Color, val kind: String, val item: LifeItem? = null, val go: String = "")

private val HOUR: Dp = 60.dp
private val modes = listOf("Day", "Week", "Month", "Tasks")

/** What the calendar can show, each of which can be switched off. */
private val layers = listOf("focus" to "Study time", "time" to "Tracked time", LifeKind.TASK to "Tasks", LifeKind.EVENT to "Events", "money" to "Bills and subscriptions", "people" to "Birthdays")

/**
 * One calendar for everything. Study time is drawn by itself, at its real time, in the colour of its project, with
 * breaks inside the block; next to it Life tasks, events, tracked time, and all-day lines for bills, subscriptions,
 * birthdays, goals and days off.
 */
@Composable
fun LifeCalendarScreen(vm: AppViewModel, nav: NavHostController, startTab: String = "", startAdd: Boolean = false) {
    val life = vm.app.life
    val items by life.items.collectAsState()
    val taskById by vm.taskById.collectAsState()
    val projects by vm.projects.collectAsState()
    val off = rememberOffDays(vm.app.prefs)
    var mode by rememberSaveable { mutableStateOf(modes.indexOf(startTab).coerceAtLeast(0)) }
    var anchorDay by rememberSaveable { mutableStateOf(LifeLogic.today()) }
    val anchor = LocalDate.ofEpochDay(anchorDay)
    var hidden by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<LifeItem?>(null) }
    var seen by remember { mutableStateOf<TimeBlocks.Block?>(null) }
    var log by remember { mutableStateOf<LifeItem?>(null) }
    var pickDay by remember { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val now = rememberNow().let { it - it % 60_000 }
    val days = remember(mode, anchor) {
        when (mode) { 1 -> anchor.with(DayOfWeek.MONDAY).let { m -> (0..6).map { m.plusDays(it.toLong()) } }
            2 -> anchor.withDayOfMonth(1).let { f -> val s = f.with(DayOfWeek.MONDAY); (0 until 42).map { s.plusDays(it.toLong()) } }; else -> listOf(anchor) }
    }
    val from = LifeLogic.startOf(days.first().toEpochDay()); val to = LifeLogic.startOf(days.last().toEpochDay() + 1)
    val rows by remember(from, to) { vm.repo.dao.observeSegmentRows(from, to) }.collectAsState(emptyList())
    val blocks: Map<LocalDate, List<TimeBlocks.Block>> = remember(rows, items, taskById, projects, days, now, hidden) {
        val names = projects.associateBy { it.id }; val track = LifeFacts.trackColor(items)
        val timed = items.filter { it.at != null }
        days.associateWith { d ->
            val s = LifeLogic.startOf(d.toEpochDay()); val e = LifeLogic.startOf(d.toEpochDay() + 1)
            (TimeBlocks.sessions(rows.filter { it.startedAt < e && (it.endedAt ?: now) > s }, s, e, now, { taskById[it.taskId]?.title ?: "Focus" }, { names[it.projectId]?.name ?: "" }, { (names[it.projectId]?.color ?: 0xFF3F6BD8).toInt() }) +
                TimeBlocks.life(timed, d.toEpochDay(), now, LifeFacts::eventColor, track)).filter { it.kind !in hidden.split(',') }.sortedBy { it.start }
        }
    }
    val lines: Map<LocalDate, List<DayLine>> = remember(items, days, off, hidden) { days.associateWith { d -> dayLines(items, d, off[d]).filter { it.kind !in hidden.split(',') } } }
    val shift = { n: Long -> anchorDay = (when (mode) { 1 -> anchor.plusWeeks(n); 2 -> anchor.plusMonths(n); else -> anchor.plusDays(n) }).toEpochDay() }
    val newAt = { d: LocalDate, minute: Int? -> editing = LifeItem(kind = LifeKind.TASK, day = d.toEpochDay(), at = minute?.let { d.atTime(LocalTime.of(it / 60, it % 60)).atZone(zone).toInstant().toEpochMilli() }, amount = if (minute != null) 60.0 else 0.0, tag = "NONE") }
    var added by rememberSaveable { mutableStateOf(!startAdd) }
    LaunchedEffect(Unit) { if (!added) { added = true; newAt(LocalDate.now(), null) } }

    LifeScaffold("Calendar", nav, actions = {
        IconButton(onClick = { anchorDay = LifeLogic.today() }) { Icon(Icons.Outlined.Today, "Today") }
        IconButton(onClick = { nav.navigate("life/day/$anchorDay") }) { Icon(LifeArea.JOURNAL.icon, "Page of this day") }
    }, fab = { FloatingActionButton(onClick = { newAt(anchor, null) }) { Icon(Icons.Outlined.Add, "Add") } }) { pad ->
        Column(Modifier.padding(pad)) {
            TabRow(mode) { modes.forEachIndexed { i, n -> Tab(mode == i, { mode = i }, text = { Text(n) }) } }
            if (mode == 3) { TasksTab(vm, items, { editing = it }, { vm.openInApp(Routes.task(it)) }); return@Column }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { shift(-1) }) { Icon(Icons.Outlined.ChevronLeft, "Previous") }
                Text(when (mode) { 0 -> LifeLogic.dayLabel(anchorDay); 1 -> "${days.first().dayOfMonth} ${days.first().month.getDisplayName(TextStyle.SHORT, Locale.getDefault())} to ${days.last().dayOfMonth} ${days.last().month.getDisplayName(TextStyle.SHORT, Locale.getDefault())}"
                    else -> "${anchor.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${anchor.year}" }, Modifier.weight(1f).clickable { pickDay = true }.padding(8.dp), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                IconButton(onClick = { shift(1) }) { Icon(Icons.Outlined.ChevronRight, "Next") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                layers.forEach { (k, n) -> val on = k !in hidden.split(','); FilterChip(on, { hidden = (if (on) hidden.split(',') + k else hidden.split(',') - k).filter { it.isNotEmpty() }.joinToString(",") }, label = { Text(n) }) }
            }
            off[anchor]?.takeIf { mode == 0 }?.let { r -> OffDayBanner(r, Modifier.padding(12.dp, 4.dp)) }
            if (mode == 0) { val f = blocks[anchor].orEmpty().filter { it.kind == "focus" }; if (f.isNotEmpty()) Text(f.groupBy { it.sub }.entries.joinToString("  ·  ") { (n, l) -> "$n ${LifeLogic.minutes(l.sumOf { it.focus }.toLong())}" }, Modifier.padding(horizontal = 16.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            fun open(l: DayLine) { if (l.item != null) editing = l.item else if (l.go.startsWith("life/person")) nav.navigate(l.go) else if (l.go.isNotBlank()) nav.toArea(l.go) }
            if (mode == 2) MonthGrid(days, anchor, blocks, lines, off) { anchorDay = it.toEpochDay(); mode = 0 }
            else TimeGrid(days, blocks, lines, off, now, onBlock = { seen = it }, onLine = ::open, onEmpty = { d, m -> newAt(d, m) }, onDay = { anchorDay = it.toEpochDay(); mode = 0 })
        }
    }
    editing?.let { TaskDialog(vm, it, items) { editing = null } }
    log?.let { l -> items.firstOrNull { it.id == l.ref }?.let { t -> TrackDialog(vm, t, l) { log = null } } }
    if (pickDay) DayPicker(anchorDay, { pickDay = false }) { anchorDay = it }
    seen?.let { b ->
        if (b.kind == LifeKind.TASK || b.kind == LifeKind.EVENT) { seen = null; editing = b.item; return@let }
        val task = rows.firstOrNull { it.sessionId == b.sessionId }?.taskId
        AlertDialog(onDismissRequest = { seen = null }, title = { Text(b.title) }, text = { Column {
            if (b.sub.isNotBlank()) Text(b.sub); Text("${clock(b.start)} to ${clock(b.end)}")
            Text(LifeLogic.minutes(b.focus.toLong()) + (if (b.kind == "focus") " of focus" else "")); if (b.breaks.isNotEmpty()) Text("${b.breaks.size} break${if (b.breaks.size == 1) "" else "s"}, ${LifeLogic.minutes(b.breaks.sumOf { it.last - it.first }.toLong())}")
        } }, confirmButton = { TextButton(onClick = { seen = null }) { Text("Close") } }, dismissButton = {
            if (task != null) TextButton(onClick = { seen = null; vm.openInApp(Routes.task(task)) }) { Text("Open task") }
            else if (b.item != null && !b.item.flag) TextButton(onClick = { seen = null; log = b.item }) { Text("Edit") }
        })
    }
}

/** The all-day lines of a day, the most important first. */
internal fun dayLines(items: List<LifeItem>, d: LocalDate, off: String?): List<DayLine> {
    val e = d.toEpochDay(); val out = mutableListOf<DayLine>()
    off?.let { out += DayLine("off", "Day off: $it", OffColor, "off") }
    LifePeople.people(items).forEach { p -> LifeLogic.nextBirthday(p, d)?.let { (on, age) -> if (on == d) out += DayLine("p${p.id}", "${p.title}'s birthday" + (age?.takeIf { it > 0 }?.let { ", $it" } ?: ""), Color(0xFFD5539B), "people", go = "life/person/${p.id}") } }
    items.forEach { i -> if (i.day == e) when (i.kind) {
        LifeKind.EVENT -> if (i.at == null) out += DayLine(i.id, i.title, Color(LifeFacts.eventColor(i)), i.kind, i)
        LifeKind.TASK -> if (i.at == null) out += DayLine(i.id, (if (i.flag) "Done: " else "") + i.title, Color(LifeFacts.eventColor(i)), i.kind, i)
        LifeKind.BILL -> if (i.tag != "DONE") out += DayLine(i.id, (if (i.flag) "Income: " else "Bill: ") + "${i.title} ${LifeLogic.money(i.amount)}", LifeArea.MONEY.color, "money", go = "life/money?tab=Bills")
        LifeKind.SUBSCRIPTION -> if (!i.flag) out += DayLine(i.id, "Renews: ${i.title} ${LifeLogic.money(i.amount)}", LifeArea.MONEY.color, "money", go = "life/money?tab=Subscriptions")
        LifeKind.DEBT -> if (!i.flag) out += DayLine(i.id, "Debt due: ${i.title}", LifeArea.MONEY.color, "money", go = "life/money?tab=Debts")
        LifeKind.GOAL -> if (!i.flag) out += DayLine(i.id, "Goal due: ${i.title}", LifeArea.HABITS.color, "goal", go = "life/habits?tab=Goals")
        LifeKind.SLIP -> out += DayLine(i.id, "Slipped: ${i.title}", Color(0xFF8D3B3B), "goal", go = "life/habits?tab=War%20mode")
    } }
    items.filter { it.kind == LifeKind.SUBSCRIPTION && !it.flag && it.at != null && LifeLogic.dayOf(it.at!!) == e }.forEach { out += DayLine("t${it.id}", "Trial ends: ${it.title}", LifeArea.MONEY.color, "money", go = "life/money?tab=Subscriptions") }
    return out
}

@Composable
private fun TimeGrid(days: List<LocalDate>, blocks: Map<LocalDate, List<TimeBlocks.Block>>, lines: Map<LocalDate, List<DayLine>>, off: Map<LocalDate, String>, now: Long, onBlock: (TimeBlocks.Block) -> Unit, onLine: (DayLine) -> Unit, onEmpty: (LocalDate, Int) -> Unit, onDay: (LocalDate) -> Unit) {
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    // Opens at the first thing of the day, or at seven.
    val first = blocks.values.flatten().minOfOrNull { it.start }?.let { (it / 60 - 1).coerceIn(0, 12) } ?: 7
    LaunchedEffect(days) { scroll.scrollTo(with(density) { (HOUR * first).roundToPx() }) }
    val today = LocalDate.now(); val wide = days.size == 1
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().heightIn(max = 170.dp).verticalScroll(rememberScrollState())) {
            Box(Modifier.width(38.dp))
            days.forEach { d -> Column(Modifier.weight(1f).padding(horizontal = 1.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (!wide) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(if (d in off) OffColor.copy(alpha = 0.25f) else Color.Transparent).clickable { onDay(d) }.padding(2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), style = MaterialTheme.typography.labelSmall)
                    Text("${d.dayOfMonth}", style = MaterialTheme.typography.titleSmall, color = if (d == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                }
                lines[d].orEmpty().filter { it.kind != "off" || !wide }.forEach { b -> Chip(b, if (wide) 13 else 9) { onLine(b) } }
            } }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Column(Modifier.width(38.dp)) { (0..23).forEach { h -> Box(Modifier.height(HOUR)) { if (h > 0) Text("%02d:00".format(h), Modifier.offset(y = (-7).dp).padding(start = 4.dp), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) } } }
            days.forEach { d ->
                val list = blocks[d].orEmpty(); val lanes = TimeBlocks.lanes(list)
                BoxWithConstraints(Modifier.weight(1f).height(HOUR * 24).background(if (d in off) OffColor.copy(alpha = 0.08f) else Color.Transparent)) {
                    Column(Modifier.fillMaxSize()) { (0..23).forEach { h -> Box(Modifier.fillMaxWidth().height(HOUR).clickable(onClickLabel = "Add at $h:00") { onEmpty(d, h * 60) }) { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)) } } }
                    list.forEachIndexed { i, b ->
                        val (lane, width) = lanes[i]; val w = maxWidth / width
                        // A short block keeps its place; it is only drawn tall enough to see, never tall enough to push others aside.
                        val room = list.drop(i + 1).filter { it.start >= b.end }.minOfOrNull { it.start }?.let { HOUR * ((it - b.start) / 60f) } ?: 100.dp
                        val tall = maxOf(HOUR * (b.minutes / 60f), minOf(18.dp, room).coerceAtLeast(4.dp))
                        BlockBox(b, Modifier.offset(x = w * lane, y = HOUR * (b.start / 60f)).width(w).height(tall).padding(start = 1.dp, end = 1.dp, bottom = 1.dp), tall, wide) { onBlock(b) }
                    }
                    if (d == today) { val n = java.time.Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalTime(); Box(Modifier.offset(y = HOUR * (n.hour + n.minute / 60f)).fillMaxWidth().height(2.dp).background(MaterialTheme.colorScheme.error)) }
                }
            }
        }
    }
}

/** Black or white, whichever reads better on the colour. */
internal fun inkOn(c: Color): Color = if (c.luminance() > 0.25f) Color(0xFF191919) else Color.White

@Composable
private fun BlockBox(b: TimeBlocks.Block, modifier: Modifier, tall: Dp, wide: Boolean, onClick: () -> Unit) {
    val c = Color(b.color); val shape = RoundedCornerShape(6.dp); val done = b.kind == LifeKind.TASK && b.item?.flag == true
    val ink = if (b.kind == "focus" || b.kind == LifeKind.EVENT) inkOn(c) else MaterialTheme.colorScheme.onSurface
    Box(modifier.clip(shape).background(MaterialTheme.colorScheme.surface).background(if (b.kind == "focus" || b.kind == LifeKind.EVENT) c else c.copy(alpha = if (done) 0.12f else 0.28f)).clickable(onClick = onClick)) {
        // Breaks: a lighter band inside the block, at the time they were taken.
        b.breaks.forEach { r -> Box(Modifier.offset(y = tall * ((r.first - b.start).toFloat() / b.minutes)).fillMaxWidth().height(tall * ((r.last - r.first).toFloat() / b.minutes)).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.45f))) }
        if (b.kind != "focus" && b.kind != LifeKind.EVENT) Box(Modifier.width(4.dp).fillMaxSize().background(c))
        if (tall >= 13.dp) Column(Modifier.padding(start = if (b.kind == "focus" || b.kind == LifeKind.EVENT) 5.dp else 8.dp, end = 3.dp, top = if (tall < 22.dp) 0.dp else 2.dp)) {
            Text(b.title, fontSize = if (wide) 13.sp else 9.sp, lineHeight = if (wide) 15.sp else 11.sp, color = ink, maxLines = if (tall < 34.dp) 1 else 3, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium, textDecoration = if (done) TextDecoration.LineThrough else null)
            if (wide && tall >= 38.dp) Text("${clock(b.start)} to ${clock(b.end)}" + (if (b.kind == "focus") ", ${LifeLogic.minutes(b.focus.toLong())}" else "") + (if (b.sub.isNotBlank()) "  ·  ${b.sub}" else ""), fontSize = 11.sp, lineHeight = 13.sp, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Chip(b: DayLine, size: Int, onClick: () -> Unit) {
    Text(b.title, Modifier.fillMaxWidth().padding(vertical = 1.dp).clip(RoundedCornerShape(6.dp)).background(b.color).clickable(onClick = onClick).padding(horizontal = if (size > 10) 10.dp else 3.dp, vertical = if (size > 10) 4.dp else 1.dp), fontSize = size.sp, lineHeight = (size + 2).sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = inkOn(b.color))
}

@Composable
private fun MonthGrid(days: List<LocalDate>, anchor: LocalDate, blocks: Map<LocalDate, List<TimeBlocks.Block>>, lines: Map<LocalDate, List<DayLine>>, off: Map<LocalDate, String>, onDay: (LocalDate) -> Unit) {
    val today = LocalDate.now()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 4.dp)) {
        Row { DayOfWeek.entries.forEach { Text(it.getDisplayName(TextStyle.NARROW, Locale.getDefault()), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center) } }
        days.chunked(7).filter { w -> w.any { it.month == anchor.month } }.forEach { week ->
            Row(Modifier.fillMaxWidth()) { week.forEach { d ->
                val l = lines[d].orEmpty().filter { it.kind != "off" }.map { it.title.removePrefix("Renews: ").removePrefix("Bill: ").removePrefix("Slipped: ") to it.color } + blocks[d].orEmpty().filter { it.kind != "focus" && it.kind != "time" }.map { it.title to Color(it.color) }
                val focus = blocks[d].orEmpty().filter { it.kind == "focus" }
                Column(Modifier.weight(1f).height(92.dp).padding(1.dp).clip(RoundedCornerShape(8.dp)).background(if (d in off) OffColor.copy(alpha = 0.3f) else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (d.month == anchor.month) 1f else 0.35f)).then(if (d == today) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)) else Modifier).clickable { onDay(d) }.padding(3.dp)) {
                    Row { Text("${d.dayOfMonth}", Modifier.weight(1f), fontSize = 11.sp, color = if (d == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, fontWeight = if (d == today) FontWeight.Bold else null); if (d in off) Text("off", fontSize = 9.sp) else if (focus.isNotEmpty()) Text("%.1f h".format(focus.sumOf { it.focus } / 60.0), fontSize = 9.sp) }
                    l.take(3).forEach { (t, c) -> Text(t, Modifier.fillMaxWidth().padding(top = 1.dp).clip(RoundedCornerShape(3.dp)).background(c).padding(horizontal = 2.dp), fontSize = 8.sp, lineHeight = 11.sp, maxLines = 1, overflow = TextOverflow.Clip, color = inkOn(c)) }
                    if (l.size > 3) Text("+${l.size - 3}", fontSize = 8.sp, lineHeight = 10.sp)
                    if (focus.isNotEmpty()) { Box(Modifier.weight(1f)); Row(Modifier.fillMaxWidth().height(5.dp), horizontalArrangement = Arrangement.spacedBy(1.dp)) { focus.groupBy { it.color }.forEach { (c, g) -> Box(Modifier.weight(g.sumOf { it.focus }.coerceAtLeast(1).toFloat()).fillMaxSize().clip(RoundedCornerShape(2.dp)).background(Color(c))) } } }
                }
            } }
        }
        Gap(90)
    }
}

/** Every task in one list: Life tasks by when they are due, and study tasks that have a date. */
@Composable
private fun TasksTab(vm: AppViewModel, items: List<LifeItem>, onEdit: (LifeItem) -> Unit, onStudy: (String) -> Unit) {
    val life = vm.app.life; val today = LifeLogic.today()
    val people = remember(items) { LifePeople.people(items) }
    val study by vm.taskById.collectAsState()
    var add by rememberSaveable { mutableStateOf("") }
    var showDone by rememberSaveable { mutableStateOf(false) }
    val tasks = items.filter { it.kind == LifeKind.TASK }
    val open = tasks.filter { !it.flag }.sortedWith(compareBy({ it.day ?: Long.MAX_VALUE }, { it.at ?: Long.MAX_VALUE }, { it.createdAt }))
    val groups = listOf("Overdue" to open.filter { it.day != null && it.day < today }, "Today" to open.filter { it.day == today }, "Tomorrow" to open.filter { it.day == today + 1 },
        "Next 7 days" to open.filter { it.day != null && it.day in today + 2..today + 7 }, "Later" to open.filter { it.day != null && it.day > today + 7 }, "No date" to open.filter { it.day == null })
    val due = study.values.filter { it.deletedAt == null && it.status != TaskStatus.DONE && it.dueDate != null && LifeLogic.dayOf(it.dueDate) <= today + 14 }.sortedBy { it.dueDate }
    fun save() { val d = LifeQuick.local("task $add", items, emptyList())?.item?.takeIf { it.kind == LifeKind.TASK } ?: LifeItem(kind = LifeKind.TASK, title = add.trim(), tag = "NONE"); vm.run { life.put(d) }; add = "" }
    LazyColumn {
        item {
            OutlinedTextField(add, { add = it }, Modifier.fillMaxWidth().padding(16.dp, 10.dp), singleLine = true, label = { Text("Add a task") }, placeholder = { Text("Call @Asha tomorrow at 6 pm") },
                trailingIcon = { if (add.isNotBlank()) IconButton(onClick = ::save) { Icon(Icons.Outlined.Add, "Add the task") } }, keyboardActions = KeyboardActions(onDone = { if (add.isNotBlank()) save() }), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done))
        }
        if (open.isEmpty()) item { Hint("No open tasks. Write one above; a day and a time in it are understood.") }
        groups.filter { it.second.isNotEmpty() }.forEach { (name, l) ->
            item(key = name) { Text("$name  ${l.size}", Modifier.padding(start = 16.dp, top = 10.dp), style = MaterialTheme.typography.titleSmall, color = if (name == "Overdue") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) }
            items(l, key = { it.id }) { t -> TaskRow(t, people, { v -> vm.run { life.setDone(t, v) } }) { onEdit(t) } }
        }
        if (due.isNotEmpty()) {
            item { Text("Study tasks due", Modifier.padding(start = 16.dp, top = 14.dp), style = MaterialTheme.typography.titleSmall) }
            items(due, key = { "s" + it.id }) { t -> LifeRow(t.title, subtitle = LifeLogic.dayLabel(LifeLogic.dayOf(t.dueDate!!)), onClick = { onStudy(t.id) }) }
        }
        val done = tasks.filter { it.flag }.sortedByDescending { it.updatedAt }
        if (done.isNotEmpty()) {
            item { TextButton(onClick = { showDone = !showDone }, Modifier.padding(8.dp)) { Text(if (showDone) "Hide finished" else "Show ${done.size} finished") } }
            if (showDone) items(done.take(100), key = { it.id }) { t -> TaskRow(t, people, { v -> vm.run { life.setDone(t, v) } }) { onEdit(t) } }
        }
        item { Gap(90) }
    }
}

@Composable
private fun TaskRow(t: LifeItem, people: List<LifeItem>, onDone: (Boolean) -> Unit, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(t.flag, onDone)
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            MentionText(t.title, people, style = MaterialTheme.typography.bodyLarge, onPerson = { onClick() })
            val sub = listOfNotNull(t.day?.let { LifeLogic.dayLabel(it) }, t.at?.let { TimeBlocks.at(it) }, t.tag.takeIf { it != "NONE" && it.isNotBlank() }?.let { "repeats ${it.lowercase()}" }, t.body.takeIf { it.isNotBlank() }?.replace('\n', ' ')).joinToString("  ·  ")
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun TaskDialog(vm: AppViewModel, item: LifeItem, all: List<LifeItem>, onDone: () -> Unit) {
    val life = vm.app.life
    val zone = ZoneId.systemDefault()
    var title by remember { mutableStateOf(item.title) }
    var kind by remember { mutableStateOf(item.kind) }
    var day by remember { mutableStateOf(item.day ?: LifeLogic.today()) }
    var time by remember { mutableStateOf(item.at?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalTime().toString().take(5) } ?: "") }
    var minutes by remember { mutableStateOf(if (item.amount > 0) item.amount.toInt().toString() else "") }
    var repeat by remember { mutableStateOf(item.tag.takeIf { it in LifeLogic.repeats } ?: "NONE") }
    var done by remember { mutableStateOf(item.flag) }
    var dated by remember { mutableStateOf(item.day != null) }
    var hue by remember { mutableStateOf(if (item.kind == LifeKind.EVENT) item.tag.toIntOrNull() ?: 0 else 0) }
    var body by remember { mutableStateOf(item.body) }
    val exists = all.any { it.id == item.id }
    val t = time.takeIf { it.isNotBlank() }?.let { parseTime(it) }
    FormDialog(if (exists) "Edit" else "New task or event", canSave = title.isNotBlank() && (time.isBlank() || t != null), onDismiss = onDone,
        extra = { if (exists) DeleteButton("\"${item.title}\"") { vm.run { life.delete(item.id) }; onDone() } },
        onSave = {
            val d = if (dated || kind == LifeKind.EVENT) day else null
            val at = if (d == null) null else t?.let { LocalDate.ofEpochDay(d).atTime(it).atZone(zone).toInstant().toEpochMilli() }
            val next = item.copy(kind = kind, title = title.trim(), day = d, at = at, amount = minutes.filter { it.isDigit() }.toDoubleOrNull() ?: 0.0, body = body.trim(),
                tag = if (kind == LifeKind.TASK) (if (d == null) "NONE" else repeat) else hue.toString(), flag = if (kind == LifeKind.TASK) done && item.flag else false)
            // Ticking a repeating task moves it to its next day and keeps the finished day.
            vm.run { if (kind == LifeKind.TASK && done && !item.flag) life.setDone(next, true) else life.put(next) }
            onDone()
        }) {
        Chips(listOf(LifeKind.TASK to "Task", LifeKind.EVENT to "Event"), kind) { kind = it }
        Field(title, { title = it }, "What, with @people")
        if (kind == LifeKind.TASK) Chips(listOf("yes" to "On a day", "no" to "No date"), if (dated) "yes" else "no") { dated = it == "yes" }
        if (dated || kind == LifeKind.EVENT) {
            DayButton(day, { day = it })
            TimeField(time, { time = it }, "Start time (empty for all day)")
            if (time.isNotBlank()) Field(minutes, { minutes = it }, "Length in minutes")
        }
        if (kind == LifeKind.EVENT) ColorPick(hue + 1) { if (it > 0) hue = it - 1 }
        if (kind == LifeKind.TASK) {
            if (dated) Chips(LifeLogic.repeats.map { it to it.lowercase().replaceFirstChar { c -> c.uppercase() } }, repeat) { repeat = it }
            if (exists) Chips(listOf("open" to "Open", "done" to "Done"), if (done) "done" else "open") { done = it == "done" }
        }
        Field(body, { body = it }, "Notes (groceries, packing list, anything)", singleLine = false, minLines = 3)
    }
}
