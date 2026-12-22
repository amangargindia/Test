package app.focusproject.ui.life

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.life.LifeAi
import app.focusproject.life.LifeLogic
import app.focusproject.life.World
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.rememberNow
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

private fun logsOf(w: World, id: String) = w.items.filter { it.kind == LifeKind.TRACK && it.ref == id }
private fun hourOf(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).hour
fun elapsed(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return (if (s >= 3600) "${s / 3600}:" else "") + "%02d:%02d".format(s / 60 % 60, s % 60) }

/** How many days up to today have a value, without a gap. Today may still be empty; off days never break it. */
fun streakOf(w: World, days: Set<Long>, today: Long): Int { var n = 0; var d = today; while (true) { if (d in days) n++ else if (d != today && w.off[LocalDate.ofEpochDay(d)] == null) break; d--; if (today - d > 4000) break }; return n }

@Composable
fun HabitsPage(vm: AppViewModel, ln: LifeNav, start: String) {
    val w by vm.app.life.world.collectAsState(); var tab by rememberSaveable { mutableStateOf(start) }; val now = rememberNow(if (w.items.any { it.kind == LifeKind.TIMING }) 1000 else 30_000); val today = LifeLogic.today()
    val add: Pair<String, () -> Unit> = when (tab) { "war" -> "New war" to { ln.create(LifeKind.BADHABIT) }; "goals" -> "Goal" to { ln.create(LifeKind.GOAL) }; else -> "Tracker" to { ln.create(LifeKind.TRACKER) } }
    LifePage(Sec.HABITS, "Habits", ln, root = true, add = add, header = { Pills(listOf("" to "Trackers", "war" to "War mode", "goals" to "Goals"), tab, Modifier.padding(vertical = 6.dp)) { tab = it } }) {
        when (tab) { "war" -> wars(vm, w, ln); "goals" -> goals(vm, w, ln); else -> trackers(vm, w, ln, today, now) }
    }
}

// ---------------------------------------------------------------------------------------------------------------- trackers

private fun LazyListScope.trackers(vm: AppViewModel, w: World, ln: LifeNav, today: Long, now: Long) {
    val all = w.items.filter { it.kind == LifeKind.TRACKER }
    if (all.isEmpty()) { item(key = "none") { EmptyState(Icons.Outlined.Insights, "Measure what matters", "Count glasses of water, time your walks with a timer, score your energy, or tick a daily yes.", "Make a tracker") { ln.create(LifeKind.TRACKER) } }
        item(key = "ideas") { LCard { CardHead("Start with one of these"); listOf(Triple("Walk", "DURATION", ""), Triple("Water", "COUNT", "glasses"), Triple("Sleep", "DURATION", ""), Triple("Energy", "SCALE", ""), Triple("Weight", "AMOUNT", "kg"), Triple("Meditate", "YESNO", "")).forEach { (t, k, u) -> val x = LifeItem(kind = LifeKind.TRACKER, title = t, tag = k, extra = u); Line(t, trackerWord(k), trackerIcon(x), Sec.HABITS.color()) { vm.run { vm.app.life.put(x) } } } } }; return }
    val times = all.filter { it.tag == "DURATION" }
    if (times.isNotEmpty()) item(key = "time") { TimeSplit(w, times, today) }
    all.chunked(2).forEach { two -> item(key = two.first().id) { Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { two.forEach { t -> TrackerTile(vm, w, t, today, now, Modifier.weight(1f)) { ln.go("life/tracker/${t.id}") } }; if (two.size == 1) NewTile("New tracker", Modifier.weight(1f)) { ln.create(LifeKind.TRACKER) } } } }
}

fun trackerWord(k: String) = when (k) { "DURATION" -> "Time, with a timer"; "COUNT" -> "Count"; "AMOUNT" -> "Amount"; "SCALE" -> "Score from 1 to 10"; "YESNO" -> "Yes or no"; else -> "" }

/** Where the tracked hours of this week went. */
@Composable
private fun TimeSplit(w: World, times: List<LifeItem>, today: Long) {
    val monday = LocalDate.ofEpochDay(today).with(DayOfWeek.MONDAY).toEpochDay(); val sum = times.map { t -> t to logsOf(w, t.id).filter { it.day != null && it.day in monday..today }.sumOf { it.amount } }.filter { it.second > 0 }.sortedByDescending { it.second }
    if (sum.isEmpty()) return
    val top = sum.first().second
    LCard { CardHead("Time this week", Icons.Outlined.Timer, action = LifeLogic.span((sum.sumOf { it.second } * 60_000).toLong())); sum.take(6).forEach { (t, m) -> Column(Modifier.padding(vertical = 5.dp)) { Row { Text(t.title, Modifier.weight(1f)); Text(LifeLogic.span((m * 60_000).toLong()), fontWeight = FontWeight.Medium) }; Spacer(Modifier.height(4.dp)); Meter((m / top).toFloat(), MaterialTheme.colorScheme.primary, height = 6.dp) } } }
}

/** One tracker: today's value, the week behind it, and one button that logs. */
@Composable
fun TrackerTile(vm: AppViewModel, w: World, t: LifeItem, today: Long, now: Long, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val logs = remember(w.items, t.id) { logsOf(w, t.id) }; val here = logs.filter { it.day == today }; val running = w.items.firstOrNull { it.kind == LifeKind.TIMING && it.ref == t.id }; val haptic = LocalHapticFeedback.current; var ask by remember { mutableStateOf(false) }
    val v = LifeLogic.dayValue(t, here) + if (running != null) (now - (running.at ?: now)) / 60_000.0 else 0.0; val c = Sec.HABITS.color(); val live = running != null
    Surface(modifier.press { onOpen() }.height(148.dp), shape = RoundedCornerShape(24.dp), color = if (live) c.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerLowest) { Column(Modifier.padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Icon(trackerIcon(t), null, Modifier.size(20.dp), tint = c); Text(t.title, Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                if (live) RunningClock(running!!) else Text(if (here.isEmpty()) "\u2013" else when (t.tag) { "DURATION" -> LifeLogic.span((v * 60_000).toLong()); "YESNO" -> if (v > 0) "Yes" else "No"; "SCALE" -> "${v.toInt()}"; else -> LifeLogic.money(v) }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(when { live -> "running"; t.amount > 0 && t.tag != "SCALE" && t.tag != "YESNO" -> "of ${if (t.tag == "DURATION") LifeLogic.span((t.amount * 60_000).toLong()) else LifeLogic.money(t.amount) + " " + t.extra}"; here.isEmpty() -> "not today"; t.tag == "SCALE" -> "out of 10"; else -> t.extra.ifBlank { "today" } }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            val done = t.tag == "YESNO" && v > 0
            Box(Modifier.press(label = when { live -> "Stop ${t.title}"; t.tag == "DURATION" -> "Start ${t.title}"; else -> "Log ${t.title}" }) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                when (t.tag) {
                    "DURATION" -> vm.run { if (running != null) { val m = vm.app.life.stopTiming(running); vm.toast("${t.title}: ${LifeLogic.span((m * 60_000).toLong())}") } else vm.app.life.startTiming(t) }
                    "COUNT" -> vm.run { vm.app.life.put(track(t, 1.0)) }
                    "YESNO" -> vm.run { val old = here.maxByOrNull { it.createdAt }; if (old != null) vm.app.life.put(old.copy(amount = if (done) 0.0 else 1.0)) else vm.app.life.put(track(t, 1.0)) }
                    else -> ask = true
                }
            }) { IconBubble(when { live -> Icons.Outlined.Stop; t.tag == "DURATION" -> Icons.Outlined.PlayArrow; t.tag == "YESNO" -> Icons.Outlined.Check; else -> Icons.Outlined.Add }, c, 44.dp, filled = live || done || t.tag == "DURATION") }
        }
        Spacer(Modifier.height(10.dp)); val week = (6 downTo 0).map { k -> LifeLogic.dayValue(t, logs.filter { it.day == today - k }) }; val top = maxOf(week.max(), t.amount.takeIf { t.tag != "SCALE" } ?: 10.0, 1.0)
        Row(Modifier.fillMaxWidth().height(18.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) { week.forEach { x -> Box(Modifier.weight(1f).fillMaxHeight((x / top).toFloat().coerceIn(0.14f, 1f)).clip(RoundedCornerShape(3.dp)).background(if (x > 0) c else MaterialTheme.colorScheme.surfaceContainerHighest)) } }
    } }
    if (ask) LogSheet(vm, t, LifeLogic.today()) { ask = false }
}

@Composable
fun RunningClock(running: LifeItem, big: Boolean = false) { val now = rememberNow(1000); Text(elapsed(now - (running.at ?: now)), style = if (big) MaterialTheme.typography.displayLarge else MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1) }

private fun track(t: LifeItem, v: Double, day: Long = LifeLogic.today(), at: Long? = null, note: String = "") = LifeItem(kind = LifeKind.TRACK, ref = t.id, title = t.title, day = day, at = at, amount = v, body = note)

@Composable
fun LogSheet(vm: AppViewModel, t: LifeItem, startDay: Long, onDismiss: () -> Unit) {
    var v by remember { mutableStateOf("") }; var note by remember { mutableStateOf("") }; var day by remember { mutableStateOf(startDay) }; var from by remember { mutableStateOf<Int?>(null) }; var pick by remember { mutableStateOf(false) }; val a = LifeLogic.calc(v)
    LifeTheme(Sec.HABITS) { LifeSheet(t.title, onDismiss) {
        when (t.tag) {
            "SCALE" -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) { (1..10).forEach { n -> Box(Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(14.dp)).background(if (a != null && n <= a) MaterialTheme.colorScheme.primary.copy(alpha = 0.3f + 0.07f * n) else MaterialTheme.colorScheme.surfaceContainerHighest).clickable { v = "$n" }, Alignment.Center) { Text("$n", fontWeight = FontWeight.SemiBold) } } }
            "YESNO" -> Pills(listOf("1" to "Yes", "0" to "No"), v, inset = 0.dp) { v = it }
            else -> { Field(v, { v = it }, if (t.tag == "DURATION") "Minutes" else "Amount" + t.extra.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty())
                val q = if (t.tag == "DURATION") listOf(5, 15, 30, 45, 60, 90) else listOf(1, 2, 3, 5, 10); Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { q.forEach { n -> Pill(if (t.tag == "DURATION") LifeLogic.span(n * 60_000L) else "$n", v == "$n") { v = "$n" } } } }
        }
        DayPills(day) { day = it }
        if (t.tag == "DURATION") Row { Pill(from?.let { "From %02d:%02d".format(it / 60, it % 60) } ?: "Add a start time to see it in the calendar", from != null, Icons.Outlined.Schedule) { pick = true } }
        Field(note, { note = it }, "Note", singleLine = false)
        Button(enabled = a != null && (a > 0 || t.tag == "YESNO"), modifier = Modifier.fillMaxWidth(), onClick = { val at = from?.let { LocalDate.ofEpochDay(day).atStartOfDay(ZoneId.systemDefault()).plusMinutes(it.toLong()).toInstant().toEpochMilli() }; vm.run { vm.app.life.put(track(t, a!!, day, at, note.trim())) }; onDismiss() }) { Text("Log") }
    } }
    if (pick) PickTime(from, { pick = false }) { from = it; pick = false }
}

/** One tracker in full: its timer, its history as bars, and what the numbers say. */
@Composable
fun TrackerPage(vm: AppViewModel, ln: LifeNav, id: String) {
    val w by vm.app.life.world.collectAsState(); val t = w.items.firstOrNull { it.id == id }; var log by remember { mutableStateOf(false) }; var span by rememberSaveable { mutableStateOf("30") }; val today = LifeLogic.today()
    if (t == null) { LifePage(Sec.HABITS, "Tracker", ln) { if (w.loaded) item { EmptyState(Icons.Outlined.Insights, "This tracker is not here any more", "It may be in the recycle bin.") } }; return }
    val logs = remember(w.items, id) { logsOf(w, id).sortedWith(compareByDescending<LifeItem> { it.day }.thenByDescending { it.at ?: it.createdAt }) }; val running = w.items.firstOrNull { it.kind == LifeKind.TIMING && it.ref == id }; val byDay = remember(logs) { logs.filter { it.day != null }.groupBy { it.day!! }.mapValues { LifeLogic.dayValue(t, it.value) } }
    fun fmt(v: Double) = LifeLogic.trackerValue(t, v)
    val time = t.tag == "DURATION"; val mean = t.tag == "SCALE"
    LifePage(Sec.HABITS, t.title, ln, subtitle = trackerWord(t.tag), add = "Log" to { log = true }, actions = { IconButton(onClick = { ln.edit(t.id) }) { Icon(Icons.Outlined.Edit, "Edit tracker") } }) {
        if (time) item(key = "timer") { LCard(color = if (running != null) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest) { Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (running != null) { RunningClock(running, true); Text("since ${clockOf(running.at ?: 0)}", color = MaterialTheme.colorScheme.onPrimaryContainer) } else Text("Ready when you are", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            Button(onClick = { vm.run { if (running != null) vm.toast("Logged ${LifeLogic.span((vm.app.life.stopTiming(running) * 60_000).toLong())}") else vm.app.life.startTiming(t) } }, Modifier.height(58.dp).widthIn(min = 180.dp)) { Icon(if (running != null) Icons.Outlined.Stop else Icons.Outlined.PlayArrow, null); Text(if (running != null) "  Stop and log" else "  Start timer", style = MaterialTheme.typography.titleMedium) }
            Text("It keeps counting when the app is closed, and shows in the calendar.", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        } } }
        item(key = "stats") { val week = (0..6).mapNotNull { byDay[today - it] }; val v = byDay.values
            Column(Modifier.padding(16.dp, 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Stat(byDay[today]?.let { fmt(it) } ?: "\u2013", "today", Modifier.weight(1f), Icons.Outlined.Today); Stat(if (week.isEmpty()) "\u2013" else fmt(if (mean) week.average() else week.sum()), if (mean) "average, 7 days" else "last 7 days", Modifier.weight(1f), Icons.Outlined.DateRange) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Stat("${streakOf(w, byDay.filterValues { it > 0 }.keys, today)}", "days in a row", Modifier.weight(1f), Icons.Outlined.LocalFireDepartment); if (t.tag == "YESNO") Stat("${(0..29).count { (byDay[today - it] ?: 0.0) > 0 }}", "of the last 30 days", Modifier.weight(1f), Icons.Outlined.CheckCircle)
                    else { Stat(if (v.isEmpty()) "\u2013" else fmt(v.average()), "on a usual day", Modifier.weight(1f), Icons.Outlined.Balance); Stat(v.maxOrNull()?.let { fmt(it) } ?: "\u2013", "best day", Modifier.weight(1f), Icons.Outlined.EmojiEvents) } }
            } }
        item(key = "chart") { LCard {
            CardHead("History", Icons.Outlined.BarChart); Pills(listOf("7" to "Week", "30" to "Month", "90" to "3 months", "365" to "Year"), span, Modifier.padding(vertical = 8.dp), inset = 0.dp) { span = it }
            val n = span.toInt(); val step = if (n == 365) 7 else if (n == 90) 3 else 1; val first = today - n + 1; val vals = (0 until n step step).map { k -> (0 until step).mapNotNull { byDay[first + k + it] }.let { l -> if (l.isEmpty()) 0.0 else if (mean) l.average() else l.sum() } }
            MiniBars(vals, { k -> shortDay(first + k * step) + if (step > 1) " to ${shortDay(minOf(today, first + k * step + step - 1))}" else "" }, ::fmt, height = 130.dp, highlight = vals.lastIndex, marks = if (step == 1) vals.indices.filter { w.off[LocalDate.ofEpochDay(first + it)] != null }.toSet() else emptySet(), idle = if (t.amount > 0) "Goal: ${fmt(t.amount)} a day" else "Tap a bar for its value", axis = listOf(0 to shortDay(first), vals.lastIndex to "today"))
        } }
        if (logs.size >= 5) item(key = "when") { LCard { CardHead("Which days", Icons.Outlined.DateRange); val dow = (1..7).map { d -> byDay.filterKeys { LocalDate.ofEpochDay(it).dayOfWeek.value == d }.values.let { if (it.isEmpty()) 0.0 else it.average() } }; MiniBars(dow, { DayOfWeek.of(it + 1).getDisplayName(TextStyle.FULL, Locale.getDefault()) }, ::fmt, height = 80.dp, idle = "Average by day of the week", axis = (0..6).map { it to DayOfWeek.of(it + 1).getDisplayName(TextStyle.SHORT, Locale.getDefault()) })
            if (time) { val h = DoubleArray(24); logs.forEach { l -> val at = l.at ?: return@forEach; var x = at; val e = at + (l.amount * 60_000).toLong(); while (x < e) { val nx = minOf(e, x - x % 3_600_000 + 3_600_000); h[hourOf(x)] += (nx - x) / 60_000.0; x = nx } }; if (h.any { it > 0 }) { Spacer(Modifier.height(16.dp)); CardHead("Which hours", Icons.Outlined.Schedule); MiniBars(h.toList(), { "%02d:00 to %02d:00".format(it, (it + 1) % 24) }, { LifeLogic.span((it * 60_000).toLong()) }, height = 80.dp, idle = "All time together", axis = listOf(0, 6, 12, 18).map { it to "%02d".format(it) }) } } } }
        if (logs.isNotEmpty()) item(key = "logs") { LCard { CardHead("Log", Icons.Outlined.History); logs.take(60).forEach { l -> Line(fmt(l.amount), listOf(LifeLogic.dayLabel(l.day), l.at?.let { a -> clockOf(a) + if (time) " to ${clockOf(a + (l.amount * 60_000).toLong())}" else "" }.orEmpty(), l.body).filter { it.isNotBlank() }.joinToString("  \u00b7  ")) { ln.edit(l.id) } } } }
    }
    if (log) LogSheet(vm, t, today) { log = false }
}

// ---------------------------------------------------------------------------------------------------------------- war mode

private fun LazyListScope.wars(vm: AppViewModel, w: World, ln: LifeNav) {
    val all = w.items.filter { it.kind == LifeKind.BADHABIT }.sortedBy { it.tag != "ACTIVE" }
    if (all.isEmpty()) item(key = "none") { EmptyState(Icons.Outlined.Shield, "Declare war on one habit", "Count clean days, log every urge you beat, and learn what sets you off. A slip restarts the count but never erases your best run.", "Choose the enemy") { ln.create(LifeKind.BADHABIT) } }
    items(all, key = { it.id }) { h -> val run = LifeLogic.runDays(h); val best = LifeLogic.best(h); val on = h.tag == "ACTIVE"; val logs = w.items.filter { it.ref == h.id && (it.kind == LifeKind.WARLOG || it.kind == LifeKind.SLIP) }; val c = MaterialTheme.colorScheme; var urge by remember { mutableStateOf(false) }
        Surface(Modifier.fillMaxWidth().padding(16.dp, 6.dp).press { ln.go("life/war/${h.id}") }, shape = RoundedCornerShape(30.dp), color = if (on) c.primaryContainer else c.surfaceContainerLowest) { Column(Modifier.background(Brush.linearGradient(listOf(c.primary.copy(alpha = if (on) 0.26f else 0f), Color.Transparent))).padding(20.dp)) { Row(verticalAlignment = Alignment.CenterVertically) {
            Ring(if (on) nextMark(run).let { (a, b) -> (run - a).toFloat() / (b - a) } else 1f, size = 92.dp, stroke = 9.dp) { if (on) Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("$run", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold); Text(if (run == 1L) "day" else "days", style = MaterialTheme.typography.labelSmall) } else Icon(Icons.Outlined.EmojiEvents, "Won", Modifier.size(36.dp), tint = c.primary) }
            Column(Modifier.weight(1f).padding(start = 18.dp)) { Text(h.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold); Text(if (on) "Next mark: ${nextMark(run).second} days  \u00b7  best $best" else "Won after $best days", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant); val beaten = logs.count { it.kind == LifeKind.WARLOG && it.tag != "NOTE" }; if (beaten > 0) Text("$beaten urge${if (beaten == 1) "" else "s"} beaten", style = MaterialTheme.typography.labelLarge, color = c.primary) }
        }
            if (on) { Spacer(Modifier.height(14.dp)); Fortnight(logs, h); Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button(onClick = { urge = true }, modifier = Modifier.weight(1f)) { Icon(Icons.Outlined.Waves, null, Modifier.size(18.dp)); Text("  I feel an urge") }; FilledTonalButton(onClick = { ln.go("life/war/${h.id}") }) { Text("Log") } } }
        } }
        if (urge) UrgeSheet(vm, w, h) { urge = false }
    }
}

/** The last fourteen days of a war as beads: clean, an urge beaten, or a slip. */
@Composable
private fun Fortnight(logs: List<LifeItem>, h: LifeItem) {
    val today = LifeLogic.today(); val born = World.epochDay(h.createdAt); val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { (13 downTo 0).forEach { k -> val d = today - k; val l = logs.filter { it.day == d }; val slip = l.any { it.kind == LifeKind.SLIP }; val won = l.any { it.kind == LifeKind.WARLOG && it.tag != "NOTE" }
        Box(Modifier.size(20.dp).clip(CircleShape).background(if (slip) BAD else if (d < born) c.surface.copy(alpha = 0.4f) else c.primary.copy(alpha = if (won) 1f else 0.38f)).semantics { contentDescription = LifeLogic.dayLabel(d) + ": " + if (slip) "slip" else if (won) "urge beaten" else if (d < born) "before the war" else "clean" }, Alignment.Center) { if (slip) Icon(Icons.Outlined.Close, null, Modifier.size(13.dp), tint = Color.White) else if (won) Icon(Icons.Outlined.Check, null, Modifier.size(13.dp), tint = onColor(c.primary)) } } }
}

private val marks = listOf(0L, 1, 3, 7, 14, 21, 30, 45, 60, 90, 120, 180, 270, 365)
fun nextMark(run: Long): Pair<Long, Long> { val b = marks.firstOrNull { it > run } ?: return (run / 365 * 365) to (run / 365 + 1) * 365; return marks.last { it <= run } to b }

/** One war: the count, help for the moment an urge comes, and everything logged. */
@Composable
fun WarPage(vm: AppViewModel, ln: LifeNav, id: String) {
    val w by vm.app.life.world.collectAsState(); val h = w.items.firstOrNull { it.id == id }; var urge by remember { mutableStateOf(false) }; var slip by remember { mutableStateOf(false) }; var note by remember { mutableStateOf<String?>(null) }; var won by remember { mutableStateOf(false) }
    if (h == null) { LifePage(Sec.HABITS, "War", ln) { if (w.loaded) item { EmptyState(Icons.Outlined.Shield, "This war is not here any more", "It may be in the recycle bin.") } }; return }
    val logs = remember(w.items, id) { w.items.filter { it.ref == id && (it.kind == LifeKind.WARLOG || it.kind == LifeKind.SLIP) }.sortedByDescending { it.at ?: it.createdAt } }; val slips = logs.filter { it.kind == LifeKind.SLIP }; val urges = logs.filter { it.kind == LifeKind.WARLOG && it.tag == "URGE" }; val on = h.tag == "ACTIVE"; val run = LifeLogic.runDays(h); val best = LifeLogic.best(h)
    LifePage(Sec.HABITS, h.title, ln, actions = { IconButton(onClick = { ln.edit(h.id) }) { Icon(Icons.Outlined.Edit, "Edit") } }) {
        item(key = "ring") { Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Ring(if (on) nextMark(run).let { (a, b) -> (run - a).toFloat() / (b - a) } else 1f, size = 216.dp, stroke = 18.dp) { Column(horizontalAlignment = Alignment.CenterHorizontally) { if (on) { Counting(run.toDouble(), style = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Bold)) { "${Math.round(it)}" }; Text(if (run == 1L) "clean day" else "clean days") } else { Icon(Icons.Outlined.EmojiEvents, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary); Text("Won") } } }
            Text(if (on) "${nextMark(run).second - run} to go until ${nextMark(run).second} days" else "Your best run was $best days", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
            if (h.body.isNotBlank()) Text("\u201C${h.body}\u201D", Modifier.padding(horizontal = 36.dp, vertical = 8.dp), fontFamily = Serif, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } }
        if (on) item(key = "act") { Column(Modifier.padding(16.dp, 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { urge = true }, Modifier.fillMaxWidth().height(62.dp)) { Icon(Icons.Outlined.Waves, null); Text("  I feel an urge", style = MaterialTheme.typography.titleMedium) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { FilledTonalButton(onClick = { note = "WIN" }, Modifier.weight(1f)) { Text("Log a win") }; FilledTonalButton(onClick = { note = "NOTE" }, Modifier.weight(1f)) { Text("Add a note") }; OutlinedButton(onClick = { slip = true }, Modifier.weight(1f)) { Text("I slipped") } }
        } } else item(key = "again") { Button(onClick = { vm.run { vm.app.life.put(h.copy(tag = "ACTIVE", day = LifeLogic.today())) } }, Modifier.fillMaxWidth().padding(16.dp)) { Text("Fight it again") } }
        item(key = "stats") { Row(Modifier.padding(16.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { Stat("$best", "best run", Modifier.weight(1f), Icons.Outlined.EmojiEvents); Stat("${urges.size + logs.count { it.tag == "WIN" && it.kind == LifeKind.WARLOG }}", "urges beaten", Modifier.weight(1f), Icons.Outlined.Shield, GOOD); Stat("${slips.size}", if (slips.size == 1) "slip" else "slips", Modifier.weight(1f), Icons.Outlined.HeartBroken, BAD) } }
        item(key = "days") { LCard { CardHead("Last 12 weeks", Icons.Outlined.GridView); WarMap(h, slips, urges, ln) } }
        if (urges.size + slips.size >= 3) item(key = "hours") { LCard { CardHead("When it is hardest", Icons.Outlined.Schedule); val b = DoubleArray(24); (urges + slips).forEach { b[hourOf(it.at ?: it.createdAt)]++ }; MiniBars(b.toList(), { "%02d:00 to %02d:00".format(it, (it + 1) % 24) }, { "${it.toInt()} urge${if (it.toInt() == 1) "" else "s"} or slips" }, height = 80.dp, idle = "Most around %02d:00".format(b.indices.maxBy { b[it] }), axis = listOf(0, 6, 12, 18).map { it to "%02d".format(it) })
            val why = (slips + urges).map { it.body.trim().lowercase() }.filter { it.isNotBlank() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(5); if (why.isNotEmpty()) { Text("What sets it off", Modifier.padding(top = 12.dp, bottom = 6.dp), style = MaterialTheme.typography.labelLarge); Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { why.forEach { (k, n) -> Pill(k.take(40) + if (n > 1) "  $n" else "", false) {} } } } } }
        if (on) item(key = "ai") { val ai = remember { LifeAi(vm.app) }; AiCard("In your corner", "Talk me through it", vm, h.id + logs.size, null) { ai.coach(w, h, "") } }
        if (logs.isNotEmpty()) item(key = "log") { LCard { CardHead("War log", Icons.Outlined.History); logs.take(80).forEach { l -> val s = l.kind == LifeKind.SLIP; Line(if (s) "Slip" else warWord(l), listOf(LifeLogic.dayLabel(l.day), clockOf(l.at ?: l.createdAt), l.body).filter { it.isNotBlank() }.joinToString("  \u00b7  "), if (s) Icons.Outlined.HeartBroken else when (l.tag) { "WIN" -> Icons.Outlined.EmojiEvents; "URGE" -> Icons.Outlined.Waves; else -> Icons.Outlined.StickyNote2 }, if (s) BAD else warColor(l)) { ln.edit(l.id) } } } }
        if (on) item(key = "won") { TextButton(onClick = { won = true }, Modifier.padding(horizontal = 16.dp)) { Text("I have won this war") } }
    }
    if (urge) UrgeSheet(vm, w, h) { urge = false }
    if (won) LifeTheme(Sec.HABITS) { LifeSheet("Won after $run days?", { won = false }) { Text("It moves to your wins. You can fight it again any time."); Button(onClick = { won = false; vm.run { vm.app.life.put(h.copy(tag = "WON", amount = best.toDouble())) } }, Modifier.fillMaxWidth()) { Text("Yes, I won") } } }
    note?.let { k -> var text by remember(k) { mutableStateOf("") }; LifeTheme(Sec.HABITS) { LifeSheet(if (k == "WIN") "What did you do right?" else "Note to yourself", { note = null }) { Field(text, { text = it }, if (k == "WIN") "What helped" else "Note", singleLine = false, minLines = 3); Button(enabled = text.isNotBlank(), onClick = { note = null; vm.run { vm.app.life.put(warlog(h, k, text)) } }, modifier = Modifier.fillMaxWidth()) { Text("Save") } } } }
    if (slip) { var why by remember { mutableStateOf("") }; LifeTheme(Sec.HABITS) { LifeSheet("A slip is data", { slip = false }) {
        Text("Your $run day run is kept${if (run >= best) " as your best" else "; your best is still $best days"}. The count starts again today, and what you write here helps next time.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Triggers(logs) { why = it }; Field(why, { why = it }, "What set it off", singleLine = false)
        Button(onClick = { slip = false; vm.run { vm.app.life.put(LifeItem(kind = LifeKind.SLIP, ref = h.id, title = h.title, at = System.currentTimeMillis(), day = LifeLogic.today(), body = why.trim())); vm.app.life.put(h.copy(amount = best.toDouble(), day = LifeLogic.today())) } }, Modifier.fillMaxWidth()) { Text("Log it and start again") }
    } } }
}

private fun warlog(h: LifeItem, tag: String, text: String, strength: Int = 0) = LifeItem(kind = LifeKind.WARLOG, ref = h.id, title = h.title, tag = tag, at = System.currentTimeMillis(), day = LifeLogic.today(), body = text.trim(), amount = strength.toDouble())

@Composable
private fun Triggers(logs: List<LifeItem>, onPick: (String) -> Unit) { val l = (logs.map { it.body.trim() }.filter { it.isNotBlank() && it.length < 40 }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key } + listOf("Stress", "Boredom", "Tired", "Alone", "Phone in bed", "Argument")).distinctBy { it.lowercase() }.take(9); Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { l.forEach { t -> Pill(t, false) { onPick(t) } } } }

/** For the minute an urge is strongest: breathe with the circle, remember why, then log that it was beaten. */
@Composable
private fun UrgeSheet(vm: AppViewModel, w: World, h: LifeItem, onDismiss: () -> Unit) {
    var strength by remember { mutableIntStateOf(3) }; var text by remember { mutableStateOf("") }; var left by remember { mutableIntStateOf(60) }; LaunchedEffect(Unit) { while (left > 0) { delay(1000); left-- } }
    LifeTheme(Sec.HABITS) { LifeSheet("It will pass", onDismiss) {
        val m = motion(); val c = MaterialTheme.colorScheme.primary
        val size = if (m == 0f) 0.8f else rememberInfiniteTransition(label = "breath").animateFloat(0.55f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing), RepeatMode.Reverse), label = "breath").value
        Box(Modifier.fillMaxWidth().height(220.dp), Alignment.Center) { Box(Modifier.size(210.dp).scale(size).clip(CircleShape).background(c.copy(alpha = 0.18f))); Box(Modifier.size(150.dp).scale(size).clip(CircleShape).background(c.copy(alpha = 0.35f))); Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(if (left > 0) (if ((60 - left) / 4 % 2 == 0) "Breathe in" else "Breathe out") else "Well done", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold); if (left > 0) Text("$left s", style = MaterialTheme.typography.labelLarge) } }
        if (h.body.isNotBlank()) Text("You are doing this because: ${h.body}", fontFamily = Serif, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Text("How strong is it?", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { (1..5).forEach { n -> Box(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(16.dp)).background(if (n <= strength) Sec.QUOTES.color().copy(alpha = 0.3f + n * 0.13f) else MaterialTheme.colorScheme.surfaceContainerHighest).clickable { strength = n }, Alignment.Center) { Text("$n", fontWeight = FontWeight.SemiBold) } } }
        Triggers(w.items.filter { it.ref == h.id && it.body.isNotBlank() }) { text = it }; Field(text, { text = it }, "What brought it on", singleLine = false)
        Button(onClick = { vm.run { vm.app.life.put(warlog(h, "URGE", text, strength)); vm.toast("One more urge beaten") }; onDismiss() }, Modifier.fillMaxWidth().height(54.dp)) { Text("I beat it") }
    } }
}

/** Twelve weeks of days: clean, an urge beaten, or a slip. */
@Composable
private fun WarMap(h: LifeItem, slips: List<LifeItem>, urges: List<LifeItem>, ln: LifeNav) {
    val today = LifeLogic.today(); val start = LocalDate.ofEpochDay(today).with(DayOfWeek.MONDAY).toEpochDay() - 77; val s = slips.mapNotNull { it.day }.toSet(); val u = urges.mapNotNull { it.day }.toSet(); val first = minOf(h.day ?: today, World.epochDay(h.createdAt), s.minOrNull() ?: today); val c = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) { (0..11).forEach { wk -> Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) { (0..6).forEach { k -> val d = start + wk * 7 + k
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(5.dp)).background(when { d > today -> Color.Transparent; d in s -> BAD; d < first -> MaterialTheme.colorScheme.surfaceContainerHigh; else -> c.copy(alpha = 0.55f) }).let { if (d <= today) it.clickable(onClickLabel = shortDay(d) + if (d in s) ", slip" else if (d in u) ", urge beaten" else "") { ln.day(d) } else it }, Alignment.Center) { if (d in s) Icon(Icons.Outlined.Close, null, Modifier.size(12.dp), tint = Color.White) else if (d in u) Icon(Icons.Outlined.Check, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurface) } } } } }
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) { Key("Clean", c.copy(alpha = 0.55f)); Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.Check, null, Modifier.size(13.dp)); Text(" Urge beaten", style = MaterialTheme.typography.labelMedium) }; Key("Slip", BAD) }
}

// ---------------------------------------------------------------------------------------------------------------- goals

private fun LazyListScope.goals(vm: AppViewModel, w: World, ln: LifeNav) {
    val all = w.items.filter { it.kind == LifeKind.GOAL }.sortedBy { it.flag }; val today = LifeLogic.today()
    if (all.isEmpty()) item(key = "none") { EmptyState(Icons.Outlined.Flag, "Aim at something", "Save an amount, read a number of books, run a distance. A savings goal can follow a wallet by itself.", "Set a goal") { ln.create(LifeKind.GOAL) } }
    items(all, key = { it.id }) { g -> val wal = g.ref?.let { r -> w.wallets.firstOrNull { it.id == r } }; val have = if (wal != null) LifeLogic.balance(wal, w.tx) else g.amount2; val frac = if (g.flag) 1f else if (g.amount > 0) (have / g.amount).toFloat().coerceIn(0f, 1f) else 0f; val left = g.day?.let { it - today }; var more by remember { mutableStateOf(false) }; var steps by remember { mutableStateOf<List<String>>(emptyList()) }; var busy by remember { mutableStateOf(false) }; val ai = remember { LifeAi(vm.app) }
        LCard(Modifier.animateContentSize(), onClick = { ln.edit(g.id) }) { Row(verticalAlignment = Alignment.CenterVertically) {
            Ring(frac, size = 84.dp, stroke = 9.dp, color = if (g.flag) GOOD else MaterialTheme.colorScheme.primary) { if (g.flag) Icon(Icons.Outlined.Check, "Done", tint = GOOD) else Text("${Math.round(frac * 100)}%", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            Column(Modifier.weight(1f).padding(start = 16.dp)) { Text(g.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); if (g.amount > 0) Text("${LifeLogic.money(have)} of ${LifeLogic.money(g.amount)} ${g.extra}" + if (wal != null) ", in ${wal.title}" else ""); if (!g.flag && left != null) Text(if (left < 0) "Was due ${LifeLogic.dayLabel(g.day)}" else "$left day${if (left == 1L) "" else "s"} left" + if (g.amount > have && left > 0) ", needs ${LifeLogic.money(Math.ceil((g.amount - have) / (left / 30.0).coerceAtLeast(1.0)))} a month" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
            if (!g.flag) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp)) { if (g.amount > 0 && wal == null) FilledTonalButton(onClick = { more = true }) { Text("Add progress") }; TextButton(onClick = { vm.run { vm.app.life.put(g.copy(flag = true)); vm.toast("Goal reached") } }) { Text("Mark as reached") }; if (ai.ready) TextButton(enabled = !busy, onClick = { busy = true; vm.run { try { steps = ai.steps(g) } finally { busy = false } } }) { Text(if (busy) "Thinking" else "First steps") } }
            steps.forEach { s -> Line(s, icon = Icons.Outlined.AddTask, tint = Sec.CALENDAR.color()) { vm.run { vm.app.life.put(LifeItem(kind = LifeKind.TASK, title = s, day = today, tag = "NONE")); steps = steps - s; vm.toast("Added to today's tasks") } } } }
        if (more) LifeTheme(Sec.HABITS) { LifeSheet(g.title, { more = false }) { var v by remember { mutableStateOf("") }; val a = LifeLogic.calc(v); Field(v, { v = it }, "Add ${g.extra.ifBlank { "progress" }}"); Button(enabled = a != null, onClick = { more = false; vm.run { val n = g.amount2 + a!!; vm.app.life.put(g.copy(amount2 = n, flag = g.amount > 0 && n >= g.amount)); if (n >= g.amount) vm.toast("Goal reached") } }, modifier = Modifier.fillMaxWidth()) { Text("Add") } } } }
}
