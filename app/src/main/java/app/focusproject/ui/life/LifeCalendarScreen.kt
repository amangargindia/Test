package app.focusproject.ui.life

import androidx.compose.foundation.background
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
import app.focusproject.calendar.CalendarSync
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.SegmentType
import app.focusproject.life.LifeLogic
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** One thing on the calendar: a block with a real start and length, or an all-day line. */
data class CalBlock(val key: String, val title: String, val startMin: Int, val endMin: Int, val color: Color, val source: LifeItem? = null, val kind: String = "")

private val HOUR: Dp = 56.dp
private val EVENT_COLORS = listOf(0xFF039BE5, 0xFF8E24AA, 0xFFE67C73, 0xFF3F51B5, 0xFF0B8043, 0xFFF4511E, 0xFF7986CB).map { Color(it) }

/**
 * The native calendar: one module for everything. Day, week and month views. Focus sessions are drawn at their real
 * length (a task keeps one colour, breaks are graphite), next to Life tasks and events, bills, and birthdays.
 */
@Composable
fun LifeCalendarScreen(vm: AppViewModel, nav: NavHostController) {
    val life = vm.app.life
    val items by life.items.collectAsState()
    val taskById by vm.taskById.collectAsState()
    var mode by remember { mutableStateOf(0) }
    var anchor by remember { mutableStateOf(LocalDate.now()) }
    var editing by remember { mutableStateOf<LifeItem?>(null) }
    val zone = ZoneId.systemDefault()
    val days = remember(mode, anchor) {
        when (mode) { 0 -> listOf(anchor); 1 -> anchor.with(DayOfWeek.MONDAY).let { m -> (0..6).map { m.plusDays(it.toLong()) } }
            else -> anchor.withDayOfMonth(1).let { f -> val s = f.with(DayOfWeek.MONDAY); (0 until 42).map { s.plusDays(it.toLong()) } } }
    }
    val from = days.first().atStartOfDay(zone).toInstant().toEpochMilli()
    val to = days.last().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val rows by remember(from, to) { vm.repo.dao.observeSegmentRows(from, to) }.collectAsState(emptyList())

    fun blocksFor(d: LocalDate): List<CalBlock> {
        val start = d.atStartOfDay(zone).toInstant().toEpochMilli(); val end = start + 86_400_000L
        val out = mutableListOf<CalBlock>()
        rows.forEach { r ->
            val s = maxOf(r.startedAt, start); val e = minOf(r.endedAt ?: System.currentTimeMillis(), end)
            if (e > s) {
                val brk = r.type == SegmentType.BREAK
                out += CalBlock("seg${r.id}", if (brk) "Break" else taskById[r.taskId]?.title ?: "Focus", ((s - start) / 60000).toInt(), ((e - start) / 60000).toInt().coerceAtLeast(((s - start) / 60000).toInt() + 10),
                    if (brk) Color(CalendarSync.GRAPHITE) else Color(CalendarSync.taskColor(r.taskId)), kind = if (brk) "break" else "focus")
            }
        }
        items.filter { (it.kind == LifeKind.TASK || it.kind == LifeKind.EVENT) && it.day == d.toEpochDay() && it.at != null }.forEach { i ->
            val mins = (java.time.Instant.ofEpochMilli(i.at!!).atZone(zone).toLocalTime().toSecondOfDay() / 60)
            val len = i.amount.toInt().takeIf { it > 0 } ?: 30
            out += CalBlock(i.id, (if (i.kind == LifeKind.TASK && i.flag) "Done: " else "") + i.title, mins, (mins + len).coerceAtMost(1440), if (i.kind == LifeKind.EVENT) EVENT_COLORS[(i.tag.toIntOrNull() ?: 0).mod(EVENT_COLORS.size)] else Color(CalendarSync.taskColor(i.id)), i, i.kind)
        }
        return out.sortedBy { it.startMin }
    }
    fun allDayFor(d: LocalDate): List<CalBlock> {
        val e = d.toEpochDay(); val out = mutableListOf<CalBlock>()
        items.filter { (it.kind == LifeKind.TASK || it.kind == LifeKind.EVENT) && it.day == e && it.at == null }.forEach { out += CalBlock(it.id, (if (it.flag) "Done: " else "") + it.title, 0, 0, if (it.kind == LifeKind.EVENT) EVENT_COLORS[0] else Color(CalendarSync.taskColor(it.id)), it, it.kind) }
        items.filter { it.kind == LifeKind.BILL && it.tag != "DONE" && it.day == e }.forEach { out += CalBlock("b${it.id}", (if (it.flag) "Income: " else "Bill: ") + it.title, 0, 0, Color(0xFFF4B400), null, "bill") }
        items.filter { it.kind == LifeKind.PERSON }.forEach { p -> LifeLogic.birthday(p)?.let { (m, dd, _) -> if (m == d.monthValue && dd == d.dayOfMonth) out += CalBlock("p${p.id}", "Birthday: ${p.title}", 0, 0, Color(0xFFE67C73), null, "birthday") } }
        return out
    }
    val shift = { n: Long -> anchor = when (mode) { 0 -> anchor.plusDays(n); 1 -> anchor.plusWeeks(n); else -> anchor.plusMonths(n) } }
    val newAt = { d: LocalDate, minute: Int? -> editing = LifeItem(kind = LifeKind.TASK, day = d.toEpochDay(), at = minute?.let { d.atTime(LocalTime.of(it / 60, it % 60)).atZone(zone).toInstant().toEpochMilli() }, amount = if (minute != null) 60.0 else 0.0, tag = "NONE") }

    LifeScaffold("Calendar", nav, actions = { TextButton(onClick = { nav.navigate("life/day/${anchor.toEpochDay()}") }) { Text("Day page") }; TextButton(onClick = { anchor = LocalDate.now() }) { Text("Today") } }, fab = { FloatingActionButton(onClick = { newAt(anchor, null) }) { Icon(Icons.Outlined.Add, "Add") } }) { pad ->
        Column(Modifier.padding(pad)) {
            TabRow(mode) { listOf("Day", "Week", "Month").forEachIndexed { i, n -> Tab(mode == i, { mode = i }, text = { Text(n) }) } }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { shift(-1) }) { Icon(Icons.Outlined.ChevronLeft, "Previous") }
                Text(when (mode) { 0 -> LifeLogic.dayLabel(anchor.toEpochDay()); 1 -> "${days.first().dayOfMonth} ${days.first().month.getDisplayName(TextStyle.SHORT, Locale.getDefault())} to ${days.last().dayOfMonth} ${days.last().month.getDisplayName(TextStyle.SHORT, Locale.getDefault())}"
                    else -> "${anchor.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${anchor.year}" }, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = { shift(1) }) { Icon(Icons.Outlined.ChevronRight, "Next") }
            }
            if (mode == 2) MonthGrid(days, anchor, items, ::allDayFor, ::blocksFor) { anchor = it; mode = 0 }
            else TimeGrid(days, ::blocksFor, ::allDayFor, onBlock = { editing = it.source }, onEmpty = { d, m -> newAt(d, m) }, onDay = { anchor = it; mode = 0 })
        }
    }
    editing?.let { TaskDialog(vm, it, items) { editing = null } }
}

@Composable
private fun TimeGrid(days: List<LocalDate>, blocks: (LocalDate) -> List<CalBlock>, allDay: (LocalDate) -> List<CalBlock>, onBlock: (CalBlock) -> Unit, onEmpty: (LocalDate, Int) -> Unit, onDay: (LocalDate) -> Unit) {
    val scroll = rememberScrollState(initial = with(androidx.compose.ui.platform.LocalDensity.current) { (HOUR * 6).roundToPx() })
    val today = LocalDate.now()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth()) {
            Box(Modifier.width(40.dp))
            days.forEach { d -> Column(Modifier.weight(1f).clickable { onDay(d) }.padding(2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), style = MaterialTheme.typography.labelSmall)
                Text("${d.dayOfMonth}", style = MaterialTheme.typography.titleSmall, color = if (d == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                allDay(d).forEach { b -> Text(b.title, Modifier.fillMaxWidth().padding(1.dp).clip(RoundedCornerShape(4.dp)).background(b.color.copy(alpha = 0.85f)).clickable(enabled = b.source != null) { onBlock(b) }.padding(2.dp), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White) }
            } }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Column(Modifier.width(40.dp)) { (0..23).forEach { h -> Box(Modifier.height(HOUR)) { Text("%02d:00".format(h), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) } } }
            days.forEach { d ->
                val list = blocks(d)
                // Overlapping blocks share the width; everything else is full width, one under the other.
                val lanes = IntArray(list.size); val widths = IntArray(list.size) { 1 }
                var groupStart = 0; var groupEnd = -1; val laneEnds = mutableListOf<Int>()
                list.forEachIndexed { idx, b ->
                    if (b.startMin >= groupEnd && idx > groupStart) { for (k in groupStart until idx) widths[k] = laneEnds.size; groupStart = idx; laneEnds.clear() }
                    var lane = laneEnds.indexOfFirst { it <= b.startMin }
                    if (lane < 0) { laneEnds += b.endMin; lane = laneEnds.size - 1 } else laneEnds[lane] = b.endMin
                    lanes[idx] = lane; groupEnd = maxOf(if (idx == groupStart) 0 else groupEnd, b.endMin)
                }
                for (k in groupStart until list.size) widths[k] = laneEnds.size.coerceAtLeast(1)
                Box(Modifier.weight(1f).height(HOUR * 24).clickable { }) {
                    (0..23).forEach { h -> HorizontalDivider(Modifier.offset(y = HOUR * h), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)) }
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                        Column(Modifier.fillMaxSize()) { (0..23).forEach { h -> Box(Modifier.fillMaxWidth().height(HOUR).clickable { onEmpty(d, h * 60) }) } }
                        list.forEachIndexed { idx, b ->
                            val w = maxWidth / widths[idx]
                            Box(Modifier.offset(x = w * lanes[idx], y = HOUR * (b.startMin / 60f)).width(w).height((HOUR * ((b.endMin - b.startMin) / 60f)).coerceAtLeast(20.dp)).padding(1.dp)
                                .clip(RoundedCornerShape(4.dp)).background(b.color.copy(alpha = if (b.kind == "break") 0.6f else 0.9f)).clickable(enabled = b.source != null) { onBlock(b) }.padding(3.dp)) {
                                Text(b.title, fontSize = 11.sp, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (d == LocalDate.now()) { val n = LocalTime.now(); Box(Modifier.offset(y = HOUR * (n.hour + n.minute / 60f)).fillMaxWidth().height(2.dp).background(MaterialTheme.colorScheme.error)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthGrid(days: List<LocalDate>, anchor: LocalDate, items: List<LifeItem>, allDay: (LocalDate) -> List<CalBlock>, blocks: (LocalDate) -> List<CalBlock>, onDay: (LocalDate) -> Unit) {
    val today = LocalDate.now()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 4.dp)) {
        Row { DayOfWeek.entries.forEach { Text(it.getDisplayName(TextStyle.NARROW, Locale.getDefault()), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center) } }
        days.chunked(7).filter { w -> w.any { it.month == anchor.month } }.forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { d ->
                    val b = allDay(d) + blocks(d)
                    Column(Modifier.weight(1f).height(72.dp).padding(1.dp).clip(RoundedCornerShape(4.dp)).background(if (d == today) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (d.month == anchor.month) 0.5f else 0.2f)).clickable { onDay(d) }.padding(2.dp)) {
                        Text("${d.dayOfMonth}", fontSize = 11.sp)
                        b.take(3).forEach { Box(Modifier.fillMaxWidth().padding(top = 1.dp).height(8.dp).clip(RoundedCornerShape(2.dp)).background(it.color)) }
                        if (b.size > 3) Text("+${b.size - 3}", fontSize = 9.sp)
                    }
                }
            }
        }
        Gap(80)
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
    var repeat by remember { mutableStateOf(item.tag.ifBlank { "NONE" }) }
    var done by remember { mutableStateOf(item.flag) }
    var body by remember { mutableStateOf(item.body) }
    val exists = all.any { it.id == item.id }
    val t = time.takeIf { it.isNotBlank() }?.let { parseTime(it) }
    FormDialog(if (exists) "Edit" else "New task or event", canSave = title.isNotBlank() && (time.isBlank() || t != null), onDismiss = onDone,
        extra = { if (exists) TextButton(onClick = { vm.run { life.delete(item.id) }; onDone() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        onSave = {
            val at = t?.let { LocalDate.ofEpochDay(day).atTime(it).atZone(zone).toInstant().toEpochMilli() }
            val rolls = exists && kind == LifeKind.TASK && done && !item.flag && repeat != "NONE"
            vm.run { if (rolls) life.put(item.copy(kind = kind, title = title.trim(), day = LifeLogic.nextDue(item.copy(day = day, tag = repeat)) ?: day, at = at?.let { a -> a + ((LifeLogic.nextDue(item.copy(day = day, tag = repeat)) ?: day) - day) * 86_400_000L }, amount = minutes.filter { it.isDigit() }.toDoubleOrNull() ?: 0.0, tag = repeat, flag = false, body = body.trim())) else life.put(item.copy(kind = kind, title = title.trim(), day = day, at = at, amount = minutes.filter { it.isDigit() }.toDoubleOrNull() ?: 0.0, tag = if (kind == LifeKind.TASK) repeat else item.tag.ifBlank { "0" }, flag = done, body = body.trim())) }
            onDone()
        }) {
        Chips(listOf(LifeKind.TASK to "Task", LifeKind.EVENT to "Event"), kind) { kind = it }
        Field(title, { title = it }, "What")
        DayButton(day, { day = it })
        TimeField(time, { time = it }, "Start time (empty for all day)")
        Field(minutes, { minutes = it }, "Length in minutes")
        if (kind == LifeKind.TASK) {
            Chips(LifeLogic.repeats.map { it to it.lowercase().replaceFirstChar { c -> c.uppercase() } }, repeat) { repeat = it }
            if (exists) Chips(listOf("open" to "Open", "done" to "Done"), if (done) "done" else "open") { done = it == "done" }
        }
        Field(body, { body = it }, "Notes (groceries, packing list, anything)", singleLine = false, minLines = 3)
    }
}
