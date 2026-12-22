package app.focusproject.ui.life

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.TaskStatus
import app.focusproject.data.Tx
import app.focusproject.life.Capture
import app.focusproject.life.LifeLogic
import app.focusproject.life.TimeBlock
import app.focusproject.life.TimeBlocks
import app.focusproject.life.World
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.OutlinedTextField
import app.focusproject.ui.rememberNow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

private fun startOf(day: Long): Long = LocalDate.ofEpochDay(day).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
private fun blocksOf(w: World, day: Long, now: Long) = TimeBlocks.between(w, startOf(day), startOf(day + 1), now)

/** Something that belongs to a day but not to an hour. */
data class AllDay(val title: String, val icon: ImageVector, val color: Color, val go: (LifeNav) -> Unit, val done: Boolean = false)

@Composable
private fun allDayOf(w: World, day: Long): List<AllDay> {
    val event = Sec.CALENDAR.color(); val money = Sec.MONEY.color(); val people = Sec.PEOPLE.color(); val goal = Sec.HABITS.color(); val study = Sec.QUOTES.color()
    return remember(w, day) {
        val d = LocalDate.ofEpochDay(day); val out = ArrayList<AllDay>()
        w.people.forEach { p -> LifeLogic.birthday(p)?.let { (m, x, _) -> if (m == d.monthValue && x == d.dayOfMonth) out += AllDay("${p.title}'s birthday", Icons.Outlined.Cake, people, { it.person(p.id) }) } }
        w.byDay[day].orEmpty().forEach { i -> when (i.kind) {
            LifeKind.EVENT -> if (i.at == null) out += AllDay(i.title, Icons.Outlined.Event, Color(TimeBlocks.EVENT_COLORS[(i.tag.toIntOrNull() ?: 0).mod(TimeBlocks.EVENT_COLORS.size)]), { it.edit(i.id) })
            LifeKind.TASK -> if (i.at == null) out += AllDay(i.title, if (i.flag) Icons.Outlined.TaskAlt else Icons.Outlined.RadioButtonUnchecked, event, { it.edit(i.id) }, i.flag)
            LifeKind.BILL -> if (i.tag != "DONE") out += AllDay(i.title + " " + LifeLogic.money(i.amount), Icons.Outlined.ReceiptLong, money, { it.edit(i.id) })
            LifeKind.SUBSCRIPTION -> if (LifeLogic.subLive(i)) out += AllDay(i.title + " " + LifeLogic.money(i.amount), Icons.Outlined.Autorenew, money, { it.edit(i.id) })
            LifeKind.GOAL -> if (!i.flag) out += AllDay(i.title, Icons.Outlined.Flag, goal, { it.edit(i.id) })
        } }
        w.tasks.values.filter { it.deletedAt == null && it.dueDate != null && World.epochDay(it.dueDate) == day }.forEach { t -> out += AllDay(t.title, if (t.status == TaskStatus.DONE) Icons.Outlined.TaskAlt else Icons.Outlined.School, study, { it.openMain("task/${t.id}") }, t.status == TaskStatus.DONE) }
        val tx = w.txByDay[day].orEmpty(); val spent = tx.filter { it.kind == Tx.EXPENSE }.sumOf { it.amount }; val got = tx.filter { it.kind == Tx.INCOME }.sumOf { it.amount }
        if (spent > 0) out += AllDay("${LifeLogic.money(-spent)}", Icons.Outlined.Payments, money, { it.day(day) }); if (got > 0) out += AllDay("+${LifeLogic.money(got)}", Icons.Outlined.South, money, { it.day(day) })
        out
    }
}

/** The calendar: what was planned next to what really happened. Study time, trackers, events, tasks, payments, birthdays and off days in one place. */
@Composable
fun CalendarPage(vm: AppViewModel, ln: LifeNav, start: String, startDay: Long?) {
    val w by vm.app.life.world.collectAsState(); var mode by rememberSaveable { mutableStateOf(start.ifBlank { "day" }) }; var day by rememberSaveable { mutableStateOf(startDay ?: LifeLogic.today()) }; val now = rememberNow(30_000); val today = LifeLogic.today()
    val d = LocalDate.ofEpochDay(day); val zoom = with(LocalDensity.current) { 58.dp }; val scroll = rememberScrollState(with(LocalDensity.current) { (zoom * maxOf(LocalTime.now().hour - 3, 0)).roundToPx() })
    fun move(n: Long) { day = when (mode) { "week" -> day + 7 * n; "month" -> d.withDayOfMonth(1).plusMonths(n).toEpochDay(); else -> day + n } }
    LifeTheme(Sec.CALENDAR) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) { Box { Column(Modifier.fillMaxSize()) {
        PageTop("Calendar", ln, root = true, actions = { if (day != today && mode != "tasks") TextButton(onClick = { day = today }) { Text("Today") } })
        Pills(listOf("day" to "Day", "week" to "Week", "month" to "Month", "tasks" to "Tasks"), mode, Modifier.padding(vertical = 4.dp)) { mode = it }
        if (mode != "tasks") Stepper(when (mode) { "week" -> d.with(DayOfWeek.MONDAY).toEpochDay().let { "${shortDay(it)} to ${shortDay(it + 6)}" }; "month" -> monthName(d); else -> LifeLogic.dayLabel(day) }, { move(-1) }, { move(1) })
        when (mode) {
            "week" -> { val mon = d.with(DayOfWeek.MONDAY).toEpochDay(); Grid(w, (0..6).map { mon + it }, now, scroll, zoom, ln, { x -> day = x; mode = "day" }) }
            "month" -> Month(w, d, ln) { x -> day = x; mode = "day" }
            "tasks" -> Tasks(vm, w, ln)
            else -> { WeekStrip(w, day, { day = it }); Grid(w, listOf(day), now, scroll, zoom, ln, { ln.day(it) }) }
        }
    }
        AddButton(if (mode == "tasks") "Task" else "Event", Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 18.dp, bottom = 84.dp)) { ln.create(if (mode == "tasks") LifeKind.TASK else LifeKind.EVENT, if (mode == "tasks") today else day) }
    } } }
}

/** One day or seven, hour by hour. */
@Composable
private fun Grid(w: World, days: List<Long>, now: Long, scroll: ScrollState, hour: Dp, ln: LifeNav, onDay: (Long) -> Unit) {
    val one = days.size == 1; val today = LifeLogic.today(); val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        if (one) { val off = w.off[LocalDate.ofEpochDay(days[0])]; val all = allDayOf(w, days[0])
            if (off != null) OffTag(off, Modifier.align(Alignment.CenterHorizontally).padding(vertical = 4.dp))
            if (all.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { all.forEach { a -> AllDayChip(a, ln) } }
        } else Row(Modifier.fillMaxWidth().padding(start = 38.dp, end = 6.dp)) { days.forEach { x -> val dt = LocalDate.ofEpochDay(x); val off = w.off[dt]; val all = allDayOf(w, x)
            Column(Modifier.weight(1f).press(label = "Open $dt") { onDay(x) }.padding(2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(dt.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                Box(Modifier.size(30.dp).clip(CircleShape).background(if (x == today) c.primary else if (off != null) c.tertiaryContainer else Color.Transparent), Alignment.Center) { Text("${dt.dayOfMonth}", style = MaterialTheme.typography.labelLarge, color = if (x == today) c.onPrimary else if (off != null) c.onTertiaryContainer else c.onSurface) }
                if (off != null) Icon(OffIcon, "Off day: $off", Modifier.size(12.dp), tint = c.tertiary)
                all.take(3).forEach { a -> Text(a.title, Modifier.fillMaxWidth().padding(top = 2.dp).clip(RoundedCornerShape(5.dp)).background(a.color.copy(alpha = 0.24f)).padding(3.dp, 1.dp), fontSize = 9.sp, lineHeight = 11.sp, maxLines = 1) }
                if (all.size > 3) Text("+${all.size - 3}", fontSize = 9.sp, color = c.onSurfaceVariant)
            } } }
        Row(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll).padding(end = 8.dp)) {
            Column(Modifier.width(38.dp)) { (0..23).forEach { h -> Box(Modifier.height(hour).fillMaxWidth(), Alignment.TopCenter) { if (h > 0) Text("%02d".format(h), Modifier.offset(y = (-8).dp), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant) } } }
            days.forEach { x -> DayColumn(w, x, now, hour, one, Modifier.weight(1f), ln) }
        }
    }
}

@Composable
private fun AllDayChip(a: AllDay, ln: LifeNav) {
    Row(Modifier.press { a.go(ln) }.clip(CircleShape).background(a.color.copy(alpha = 0.2f)).heightIn(min = 36.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) { Icon(a.icon, null, Modifier.size(16.dp), tint = a.color); Text(a.title, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge.copy(textDecoration = if (a.done) TextDecoration.LineThrough else null), maxLines = 1) }
}

/** A day's column of blocks. Two stand side by side only if they really ran at the same time. */
@Composable
fun DayColumn(w: World, day: Long, now: Long, hour: Dp, roomy: Boolean, modifier: Modifier, ln: LifeNav, fromHour: Int = 0, toHour: Int = 24, tapToAdd: Boolean = true) {
    val c = MaterialTheme.colorScheme; val off = w.off[LocalDate.ofEpochDay(day)] != null; val placed = remember(w, day, now / 60_000) { TimeBlocks.place(blocksOf(w, day, now), startOf(day), if (roomy) 22f else 16f) }; val line = c.outlineVariant.copy(alpha = 0.5f); val tint = c.tertiary.copy(alpha = 0.07f); val px = with(LocalDensity.current) { hour.toPx() }
    BoxWithConstraints(modifier.height(hour * (toHour - fromHour)).padding(horizontal = 1.dp).drawBehind { if (off) drawRect(tint); (0..(toHour - fromHour)).forEach { h -> drawLine(line, Offset(0f, px * h), Offset(size.width, px * h), 1f) } }
        .let { if (tapToAdd) it.semantics { contentDescription = "Tap an empty time to add an event" }.pointerInput(day) { detectTapGestures { o -> ln.create(LifeKind.EVENT, day, (fromHour * 60 + (o.y / px * 60).toInt()) / 30 * 30) } } else it }) {
        placed.filter { it.bottom > fromHour * 60 && it.top < toHour * 60 }.forEach { p -> val b = p.block; val cw = maxWidth / p.lanes; val top = (p.top - fromHour * 60).coerceAtLeast(0f); val len = p.bottom - fromHour * 60 - top; val color = Color(b.color); val soft = b.kind == LifeKind.EVENT || b.kind == LifeKind.TASK || TimeBlocks.isSleep(b.title)
            val h = hour * (len / 60f)
            Box(Modifier.offset(cw * p.lane, hour * (top / 60f)).size(cw, h).padding(1.dp).clip(RoundedCornerShape(if (roomy) 12.dp else 6.dp)).background(c.surfaceContainerLow).background(color.copy(alpha = if (soft) 0.26f else 0.85f)).let { if (b.kind == LifeKind.TIMING) it.border(2.dp, color, RoundedCornerShape(12.dp)) else it }
                .clickable(onClickLabel = "Open ${b.title}") { openBlock(b, ln) }) {
                if (soft) Box(Modifier.width(if (roomy) 5.dp else 3.dp).fillMaxHeight().background(color))
                val ink = if (soft) c.onSurface else onColor(color)
                Column(Modifier.padding(start = if (soft) (if (roomy) 13.dp else 5.dp) else if (roomy) 10.dp else 3.dp, end = 3.dp, top = if (h > 30.dp && roomy) 5.dp else 0.dp)) {
                    if (roomy) { Text(b.title + if (h < 40.dp) "   " + LifeLogic.span(b.activeMs) else "", style = MaterialTheme.typography.labelLarge, color = ink, maxLines = if (h > 70.dp) 2 else 1, overflow = TextOverflow.Ellipsis); if (h >= 40.dp) Text(listOf("${clockOf(b.start)} to ${if (b.kind == LifeKind.TIMING) "now" else clockOf(b.end)}", LifeLogic.span(b.activeMs), b.sub).filter { it.isNotBlank() }.joinToString("  \u00b7  "), style = MaterialTheme.typography.labelSmall, color = ink.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    else if (h > 14.dp) Text(b.title, fontSize = 9.sp, lineHeight = 10.sp, letterSpacing = 0.sp, color = ink, maxLines = (h / 11.dp).toInt().coerceIn(1, 6), overflow = TextOverflow.Ellipsis)
                }
                // A block taller than the screen says what it is at its end too.
                if (h > 260.dp) Text(b.title + if (roomy) "   " + LifeLogic.span(b.activeMs) else "", Modifier.align(Alignment.BottomStart).padding(if (roomy) 13.dp else 5.dp, 4.dp), style = if (roomy) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 0.sp), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (day == World.epochDay(now)) { val m = (now - startOf(day)) / 60_000f - fromHour * 60; if (m in 0f..(toHour - fromHour) * 60f) Row(Modifier.offset(y = hour * (m / 60f) - 4.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(9.dp).clip(CircleShape).background(BAD)); Box(Modifier.weight(1f).height(2.dp).background(BAD)) } }
    }
}

fun openBlock(b: TimeBlock, ln: LifeNav) { val i = b.item; when { b.taskId != null -> ln.openMain("task/${b.taskId}"); i == null -> {}; i.kind == LifeKind.TRACK -> ln.edit(i.id); i.kind == LifeKind.TIMING -> ln.go("life/tracker/${i.ref}"); else -> ln.edit(i.id) } }

/** A month: each day with its colours, what was spent, and off days filled in. */
@Composable
private fun Month(w: World, d: LocalDate, ln: LifeNav, onDay: (Long) -> Unit) {
    val first = d.withDayOfMonth(1); val start = first.with(DayOfWeek.MONDAY).toEpochDay(); val weeks = ((first.toEpochDay() - start + first.lengthOfMonth() + 6) / 7).toInt(); val today = LifeLogic.today(); val c = MaterialTheme.colorScheme; val zone = ZoneId.systemDefault()
    val focus = remember(w.segments, d.monthValue, d.year) { w.segments.filter { it.type == app.focusproject.data.SegmentType.FOCUS && it.startedAt in startOf(start) until startOf(start + weeks * 7) }.groupBy { World.epochDay(it.startedAt, zone) }.mapValues { (_, l) -> l.groupBy { TimeBlocks.colorOf(it, w) }.mapValues { e -> e.value.sumOf { s -> (s.endedAt ?: System.currentTimeMillis()) - s.startedAt } } } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp)) {
        Row { DayOfWeek.entries.forEach { Text(it.getDisplayName(TextStyle.SHORT, Locale.getDefault()), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, color = c.onSurfaceVariant) } }
        (0 until weeks).forEach { wk -> Row(Modifier.fillMaxWidth()) { (0..6).forEach { k -> val x = start + wk * 7 + k; val dt = LocalDate.ofEpochDay(x); val inM = dt.month == first.month; val off = w.off[dt]; val all = allDayOf(w, x); val f = focus[x].orEmpty(); val timed = w.byDay[x].orEmpty().filter { it.at != null && (it.kind == LifeKind.EVENT || it.kind == LifeKind.TASK) }
            Column(Modifier.weight(1f).height(92.dp).padding(1.5.dp).clip(RoundedCornerShape(12.dp)).background(if (off != null) c.tertiaryContainer.copy(alpha = if (inM) 0.8f else 0.3f) else if (inM) c.surfaceContainerLowest else Color.Transparent).let { if (x == today) it.border(2.dp, c.primary, RoundedCornerShape(12.dp)) else it }.clickable(onClickLabel = "Open $dt") { onDay(x) }.padding(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Text("${dt.dayOfMonth}", Modifier.padding(start = 2.dp).weight(1f), style = MaterialTheme.typography.labelMedium, fontWeight = if (x == today) FontWeight.Bold else FontWeight.Medium, color = c.onSurface.copy(alpha = if (inM) 1f else 0.4f)); if (off != null) Icon(OffIcon, "Off day: $off", Modifier.size(12.dp), tint = c.tertiary) }
                (timed.map { it.title to if (it.kind == LifeKind.EVENT) Color(TimeBlocks.EVENT_COLORS[(it.tag.toIntOrNull() ?: 0).mod(TimeBlocks.EVENT_COLORS.size)]) else Sec.CALENDAR.color() } + all.map { it.title to it.color }).let { l -> l.take(3).forEach { (t, col) -> Text(t, Modifier.fillMaxWidth().padding(top = 1.5.dp).clip(RoundedCornerShape(4.dp)).background(col.copy(alpha = 0.26f)).padding(horizontal = 3.dp), fontSize = 8.5.sp, lineHeight = 11.sp, maxLines = 1, color = c.onSurface) }; if (l.size > 3) Text("+${l.size - 3}", Modifier.padding(start = 3.dp), fontSize = 8.5.sp, lineHeight = 10.sp, color = c.onSurfaceVariant) }
                Spacer(Modifier.weight(1f))
                if (f.isNotEmpty()) Row(Modifier.fillMaxWidth((f.values.sum() / (6 * 3_600_000f)).coerceIn(0.12f, 1f)).height(5.dp), horizontalArrangement = Arrangement.spacedBy(1.dp)) { f.entries.sortedByDescending { it.value }.forEach { (col, ms) -> Box(Modifier.weight(ms.toFloat().coerceAtLeast(1f)).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(Color(col))) } }
            }
        } } }
        val inMonth = first.toEpochDay()..first.plusMonths(1).toEpochDay() - 1; val offs = w.off.filterKeys { it.toEpochDay() in inMonth }
        Row(Modifier.padding(6.dp, 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { Stat(LifeLogic.span(focus.filterKeys { it in inMonth }.values.sumOf { it.values.sum() }), "studied", Modifier.weight(1f), Icons.Outlined.School); Stat("${w.items.count { it.kind == LifeKind.EVENT && it.day != null && it.day in inMonth }}", "events", Modifier.weight(1f), Icons.Outlined.Event); Stat("${offs.size}", if (offs.size == 1) "off day" else "off days", Modifier.weight(1f), OffIcon, MaterialTheme.colorScheme.tertiary) }
        Text("The bar in a day is study time, in the colours of what you studied. Six hours fill it.", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        Spacer(Modifier.height(150.dp))
    }
}

// ---------------------------------------------------------------------------------------------------------------- tasks

/** All tasks: Life's own, and the study tasks that have a due date. Type "call the bank tomorrow at 5" and it lands on the right day. */
@Composable
private fun Tasks(vm: AppViewModel, w: World, ln: LifeNav) {
    var add by rememberSaveable { mutableStateOf("") }; var doneToo by rememberSaveable { mutableStateOf(false) }; val today = LifeLogic.today(); val all = w.items.filter { it.kind == LifeKind.TASK }; val open = all.filter { !it.flag }.sortedWith(compareBy({ it.day ?: Long.MAX_VALUE }, { it.at ?: 0 })); val study = w.tasks.values.filter { it.deletedAt == null && it.status != TaskStatus.DONE && it.dueDate != null }.map { it to World.epochDay(it.dueDate!!) }.filter { it.second <= today + 14 }.sortedBy { it.second }
    fun go() { val t = add.trim(); if (t.isEmpty()) return; add = ""; vm.run { t.lines().filter { it.isNotBlank() }.forEach { l -> vm.app.life.put(taskFrom(l, LocalDate.now())) } } }
    val groups = listOf("Overdue" to { d: Long? -> d != null && d < today }, "Today" to { d: Long? -> d == today }, "Tomorrow" to { d: Long? -> d == today + 1 }, "Next seven days" to { d: Long? -> d != null && d in today + 2..today + 8 }, "Later" to { d: Long? -> d != null && d > today + 8 }, "Someday" to { d: Long? -> d == null })
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 160.dp)) {
        item(key = "add") { Row(Modifier.padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { OutlinedTextField(add, { add = it }, Modifier.weight(1f), singleLine = true, shape = CircleShape, placeholder = { Text("Call the bank tomorrow at 5") }, keyboardActions = KeyboardActions(onAny = { go() })); Spacer(Modifier.width(8.dp)); FilledIconButton(enabled = add.isNotBlank(), onClick = { go() }) { Icon(Icons.Outlined.Add, "Add task") } }
            if (add.isNotBlank()) { val t = taskFrom(add, LocalDate.now()); Text(t.title + ", " + LifeLogic.dayLabel(t.day) + (t.at?.let { " at " + clockOf(it) } ?: ""), Modifier.padding(horizontal = 28.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) } }
        val doneToday = all.count { it.flag && World.epochDay(it.updatedAt) == today }; val dueToday = open.count { it.day != null && it.day <= today }
        if (doneToday + dueToday > 0) item(key = "ring") { LCard { Row(verticalAlignment = Alignment.CenterVertically) { Ring(doneToday.toFloat() / (doneToday + dueToday), size = 72.dp) { Text("$doneToday", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }; Column(Modifier.padding(start = 16.dp)) { Text(if (dueToday == 0) "All done for today" else "$dueToday to go today", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text("$doneToday done", color = MaterialTheme.colorScheme.onSurfaceVariant) } } } }
        if (open.isEmpty() && study.isEmpty()) item(key = "none") { EmptyState(Icons.Outlined.TaskAlt, "Nothing to do", "Add a task above. Say when, and it goes to that day.") }
        groups.forEach { (n, test) -> val l = open.filter { test(it.day) }; val s = study.filter { test(it.second) }; if (l.isNotEmpty() || s.isNotEmpty()) item(key = n) { LCard {
            CardHead(n, if (n == "Overdue") Icons.Outlined.WarningAmber else null, if (n == "Overdue") BAD else MaterialTheme.colorScheme.primary, action = if (n == "Overdue" && l.isNotEmpty()) "Move to today" else null) { vm.run { l.forEach { t -> vm.app.life.put(t.copy(day = today, at = t.at?.let { a -> a + (today - t.day!!) * 86_400_000L })) } } }
            l.forEach { t -> key(t.id) { Line(t.title, listOf(if (n == "Today" || n == "Tomorrow" || t.day == null) "" else LifeLogic.dayLabel(t.day), t.at?.let { clockOf(it) }.orEmpty(), if (t.tag in setOf("", "NONE")) "" else t.tag.lowercase()).filter { it.isNotBlank() }.joinToString("  \u00b7  "), lead = { TickBox(t, vm) }) { ln.edit(t.id) } } }
            s.forEach { (t, d) -> Line(t.title, listOf(w.projects[t.projectId]?.name.orEmpty(), if (d == today || d == today + 1) "" else LifeLogic.dayLabel(d)).filter { it.isNotBlank() }.joinToString("  \u00b7  "), Icons.Outlined.School, Sec.QUOTES.color()) { ln.openMain("task/${t.id}") } }
        } } }
        val done = all.filter { it.flag }.sortedByDescending { it.updatedAt }
        if (done.isNotEmpty()) item(key = "done") { LCard { CardHead("Done", Icons.Outlined.TaskAlt, GOOD, if (doneToo) "Hide" else "Show ${done.size}") { doneToo = !doneToo }; if (doneToo) done.take(80).forEach { t -> key(t.id) { Line(t.title, LifeLogic.dayLabel(World.epochDay(t.updatedAt)), strike = true, lead = { TickBox(t, vm) }) { ln.edit(t.id) } } } } }
    }
}

/** Reads the day and the hour out of a typed task. */
internal fun taskFrom(text: String, today: LocalDate): LifeItem {
    val d = Capture.day(text, today) ?: today; val at = Capture.time(text)
    return LifeItem(kind = LifeKind.TASK, title = Capture.bare(text).ifBlank { text }.replaceFirstChar { it.uppercase() }, day = d.toEpochDay(), at = at?.let { d.atTime(it).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }, amount = if (at != null) 30.0 else 0.0, tag = "NONE")
}
