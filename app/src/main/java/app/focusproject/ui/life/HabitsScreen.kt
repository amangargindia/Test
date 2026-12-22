package app.focusproject.ui.life

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.life.LifeLogic
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.ui.graphics.Color
import app.focusproject.life.LifeFacts
import app.focusproject.life.LifePeople
import app.focusproject.life.TimeBlocks
import app.focusproject.ui.SectionTitle
import app.focusproject.ui.TapBars
import app.focusproject.ui.Bar as TapBar

private val tabs = listOf("Trackers", "War mode", "Goals")

/** The Habits module: trackers (time trackers too), bad habits you are at war with, and goals. */
@Composable
fun HabitsScreen(vm: AppViewModel, nav: NavHostController, startTab: String = "", startAdd: Boolean = false) {
    val life = vm.app.life
    val items by life.items.collectAsState()
    val tx by life.tx.collectAsState()
    var tab by rememberSaveable { mutableStateOf(tabs.indexOf(startTab).coerceAtLeast(0)) }
    var editing by remember { mutableStateOf<LifeItem?>(null) }
    var logging by remember { mutableStateOf<LifeItem?>(null) }
    var progress by remember { mutableStateOf<LifeItem?>(null) }
    var warlog by remember { mutableStateOf<LifeItem?>(null) }
    var slipping by remember { mutableStateOf<LifeItem?>(null) }
    fun add() { editing = when (tab) { 0 -> LifeItem(kind = LifeKind.TRACKER, tag = "COUNT"); 1 -> LifeItem(kind = LifeKind.BADHABIT, tag = "ACTIVE", day = LifeLogic.today()); else -> LifeItem(kind = LifeKind.GOAL) } }
    var added by rememberSaveable { mutableStateOf(!startAdd) }
    LaunchedEffect(Unit) { if (!added) { added = true; add() } }
    LifeScaffold("Habits", nav, fab = { FloatingActionButton(onClick = ::add) { Icon(Icons.Outlined.Add, "Add") } }) { pad ->
        Column(Modifier.padding(pad)) {
            TabRow(tab) { tabs.forEachIndexed { i, n -> Tab(tab == i, { tab = i }, text = { Text(n) }) } }
            val today = LifeLogic.today()
            LazyColumn {
                when (tab) {
                    0 -> {
                        val trackers = items.filter { it.kind == LifeKind.TRACKER }
                        val running = LifeLogic.runningTime(items)
                        running?.let { r -> item(key = "run") { RunningTimeCard(vm, r) } }
                        if (trackers.isEmpty()) item { Hint("Track anything: water, sleep, weight, a daily yes or no, or time spent on reading, gaming or anything else with a time tracker. Tap + to make one.") }
                        items(trackers, key = { it.id }) { t ->
                            val logs = items.filter { it.kind == LifeKind.TRACK && it.ref == t.id }
                            val v = LifeLogic.trackerDay(t, logs, today)
                            LifeCard(null, onClick = { nav.navigate("life/tracker/${t.id}") }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(t.title, style = MaterialTheme.typography.titleMedium)
                                        Text((if (v == null) "Not logged today" else "Today " + LifeLogic.trackerValue(t, v)) + (if (t.amount > 0) " of " + LifeLogic.trackerValue(t, t.amount) else ""), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (t.tag == "TIME") { val on = running?.ref == t.id
                                        FilledTonalButton(onClick = { vm.run { if (on) life.stopTime() else life.startTime(t) } }) { Icon(if (on) Icons.Outlined.Stop else Icons.Outlined.PlayArrow, null); Text(if (on) "Stop" else "Start") }
                                    } else FilledTonalButton(onClick = { logging = t }) { Text("Log") }
                                }
                                if (t.amount > 0) { Gap(8); Bar(((v ?: 0.0) / t.amount).toFloat(), LifeArea.HABITS.color) }
                                Gap(8); WeekDots(t, logs, today)
                            }
                        }
                    }
                    1 -> {
                        val habits = items.filter { it.kind == LifeKind.BADHABIT }.sortedBy { it.tag != "ACTIVE" }
                        if (habits.isEmpty()) item { Hint("War mode: pick a habit you want to break. The counter shows clean days. Log urges and the times you resisted, and if you slip, log what set it off; the run restarts but your best run stays.") }
                        items(habits, key = { it.id }) { h -> WarCard(vm, items, h, onOpen = { nav.navigate("life/war/${h.id}") }, onLog = { warlog = h }, onSlip = { slipping = h }) }
                    }
                    else -> {
                        val goals = items.filter { it.kind == LifeKind.GOAL }.sortedBy { it.flag }
                        if (goals.isEmpty()) item { Hint("Goals with a target and a date: save 50,000, read 20 books, run 100 km. Log progress as you go.") }
                        items(goals, key = { it.id }) { g ->
                            val wallet = g.ref?.let { r -> items.firstOrNull { it.id == r && it.kind == LifeKind.WALLET } }
                            val have = if (wallet != null) LifeLogic.balance(wallet, tx) else g.amount2
                            val frac = if (g.amount > 0) (have / g.amount).toFloat().coerceIn(0f, 1f) else if (g.flag) 1f else 0f
                            LifeCard(null, onClick = { editing = g }) {
                                Row { Text(g.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text(if (g.flag) "Done" else g.day?.let { "by ${LifeLogic.dayLabel(it)}" } ?: "") }
                                Gap(6); Bar(frac, LifeArea.HABITS.color); Gap(4)
                                if (g.amount > 0) Text("${LifeLogic.money(have)} of ${LifeLogic.money(g.amount)} ${g.extra}" + if (wallet != null) "  ·  saving in ${wallet.title}" else "")
                                val left = g.day?.let { it - today }
                                if (g.amount > 0 && !g.flag && left != null && left > 0 && have < g.amount) Text("Needs ${LifeLogic.money((g.amount - have) / (left.coerceAtLeast(1) / 30.0).coerceAtLeast(1.0))} a month to finish on time", style = MaterialTheme.typography.bodySmall)
                                Row {
                                    if (!g.flag && g.amount > 0 && wallet == null) TextButton(onClick = { progress = g }) { Text("Add progress") }
                                    if (!g.flag) TextButton(onClick = { vm.run { life.put(g.copy(flag = true)) } }) { Text("Mark done") }
                                }
                            }
                        }
                    }
                }
                item { Gap(90) }
            }
        }
    }
    editing?.let { HabitDialog(vm, it, items) { editing = null } }
    logging?.let { TrackDialog(vm, it) { logging = null } }
    warlog?.let { WarLogDialog(vm, it) { warlog = null } }
    slipping?.let { SlipDialog(vm, it) { slipping = null } }
    progress?.let { g ->
        var v by remember { mutableStateOf("") }
        val amt = LifeLogic.parseAmount(v)
        FormDialog("Progress: ${g.title}", canSave = amt != null, onDismiss = { progress = null }, onSave = {
            vm.run { val n = g.amount2 + amt!!; life.put(g.copy(amount2 = n, flag = g.amount > 0 && n >= g.amount)) }; progress = null
        }) { AmountField(v, { v = it }, "Add (${g.extra.ifBlank { "units" }})") }
    }
}

/** The last seven days of a tracker, with the weekday under each bar. */
@Composable
private fun WeekDots(t: LifeItem, logs: List<LifeItem>, today: Long) {
    val week = (6 downTo 0).map { d -> (today - d) to LifeLogic.trackerDay(t, logs, today - d) }
    val peak = week.maxOf { it.second ?: 0.0 }.coerceAtLeast(if (t.amount > 0) t.amount else 0.001)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        week.forEach { (d, v) -> Column(Modifier.width(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.height(28.dp), contentAlignment = Alignment.BottomCenter) { Box(Modifier.width(12.dp).fillMaxHeight(((v ?: 0.0) / peak).toFloat().coerceIn(0.1f, 1f)).background(if ((v ?: 0.0) > 0) LifeArea.HABITS.color else MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))) }
            Text(LifeLogic.date(d).dayOfWeek.name.take(1), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } }
    }
}

@Composable
internal fun ColorPick(selected: Int, onPick: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { LifeFacts.EVENT_COLORS.forEachIndexed { i, c ->
        Box(Modifier.size(34.dp).background(Color(c), CircleShape).clickable(onClickLabel = "Colour ${i + 1}") { onPick(if (selected == i + 1) 0 else i + 1) }, contentAlignment = Alignment.Center) { if (selected == i + 1) Icon(Icons.Outlined.Check, "Chosen", tint = Color.White) }
    } }
}

@Composable
internal fun TrackDialog(vm: AppViewModel, t: LifeItem, existing: LifeItem? = null, onDone: () -> Unit) {
    var v by remember { mutableStateOf(existing?.let { LifeLogic.money(it.amount).replace(",", "") } ?: if (t.tag == "YESNO") "1" else "") }
    var note by remember { mutableStateOf(existing?.body ?: "") }
    var day by remember { mutableStateOf(existing?.day ?: LifeLogic.today()) }
    var from by remember { mutableStateOf(existing?.at?.let { TimeBlocks.at(it) } ?: "") }
    val amt = LifeLogic.parseAmount(v); val start = from.takeIf { it.isNotBlank() }?.let { parseTime(it) }
    val timed = t.tag == "TIME"
    FormDialog((if (existing == null) "Log " else "Edit ") + t.title, canSave = amt != null && (from.isBlank() || start != null), onDismiss = onDone,
        extra = { if (existing != null) DeleteButton("this log of ${t.title}") { vm.run { vm.app.life.delete(existing.id) }; onDone() } }, onSave = {
            val at = if (timed) (start ?: java.time.LocalTime.NOON).let { LifeLogic.date(day).atTime(it).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() } else null
            vm.run { vm.app.life.put((existing ?: LifeItem(kind = LifeKind.TRACK, ref = t.id)).copy(title = t.title, day = day, amount = amt!!, body = note.trim(), at = at, flag = false)) }; onDone()
        }) {
        if (t.tag == "YESNO") Chips(listOf("1" to "Yes", "0" to "No"), v) { v = it }
        else AmountField(v, { v = it }, when (t.tag) { "DURATION", "TIME" -> "Minutes"; "SCALE" -> "Score 1 to 10"; else -> "Amount" + t.extra.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty() })
        if (timed) TimeField(from, { from = it }, "Started at (for example 18:30)")
        DayButton(day, { day = it })
        Field(note, { note = it }, "Note")
    }
}

/** An urge, a time it was resisted, or just a note, on the war with a habit. */
@Composable
internal fun WarLogDialog(vm: AppViewModel, h: LifeItem, existing: LifeItem? = null, onDone: () -> Unit) {
    var kind by remember { mutableStateOf(existing?.tag ?: "URGE") }
    var strength by remember { mutableStateOf(existing?.amount?.toInt()?.takeIf { it > 0 }?.toString() ?: "3") }
    var text by remember { mutableStateOf(existing?.body ?: "") }
    FormDialog("${h.title}: log", canSave = kind != "NOTE" || text.isNotBlank(), onDismiss = onDone, extra = { if (existing != null) DeleteButton("this log") { vm.run { vm.app.life.delete(existing.id) }; onDone() } }, onSave = {
        vm.run { vm.app.life.put((existing ?: LifeItem(kind = LifeKind.WARLOG, ref = h.id, day = LifeLogic.today(), at = System.currentTimeMillis())).copy(title = h.title, tag = kind, amount = if (kind == "NOTE") 0.0 else strength.toDouble(), body = text.trim())) }; onDone()
    }) {
        Chips(listOf("URGE" to "Urge", "WIN" to "I resisted", "NOTE" to "Note"), kind) { kind = it }
        if (kind != "NOTE") { Text("How strong was it?", style = MaterialTheme.typography.labelLarge); Chips((1..5).map { "$it" to "$it" }, strength) { strength = it } }
        Field(text, { text = it }, "What was going on (place, mood, who with)", singleLine = false, minLines = 3)
    }
}

@Composable
internal fun SlipDialog(vm: AppViewModel, h: LifeItem, onDone: () -> Unit) {
    var why by remember { mutableStateOf("") }
    val life = vm.app.life
    FormDialog("Log a slip: ${h.title}", confirm = "Log slip", onDismiss = onDone, onSave = {
        vm.run {
            life.put(LifeItem(kind = LifeKind.SLIP, ref = h.id, title = h.title, at = System.currentTimeMillis(), day = LifeLogic.today(), body = why.trim()))
            life.put(h.copy(amount = LifeLogic.best(h).toDouble(), day = LifeLogic.today()))
        }
        onDone()
    }) {
        Text("The run of ${LifeLogic.runDays(h)} days is kept as your best if it is the longest. A slip is data, not failure.")
        Field(why, { why = it }, "What triggered it (stress, boredom, a place, a person)", singleLine = false)
    }
}

@Composable
private fun WarCard(vm: AppViewModel, items: List<LifeItem>, h: LifeItem, onOpen: () -> Unit, onLog: () -> Unit, onSlip: () -> Unit) {
    val active = h.tag == "ACTIVE"; val run = LifeLogic.runDays(h); val next = LifeLogic.nextMilestone(run); val last = LifeLogic.lastMilestone(run)
    val logs = items.filter { it.kind == LifeKind.WARLOG && it.ref == h.id }
    LifeCard(null, onClick = onOpen) {
        Text(h.title, style = MaterialTheme.typography.titleMedium)
        Text(if (active) "$run clean day${if (run == 1L) "" else "s"}" else "Won", style = MaterialTheme.typography.headlineMedium)
        if (active) { Gap(6); Bar(((run - last).toFloat() / (next - last).coerceAtLeast(1)), LifeArea.HABITS.color); Text("Next mark: $next days", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Gap(4)
        Text("Best ${LifeLogic.best(h)} days  ·  ${logs.count { it.tag == "WIN" }} resisted  ·  ${many(logs.count { it.tag == "URGE" }, "urge")}  ·  ${many(items.count { it.kind == LifeKind.SLIP && it.ref == h.id }, "slip")}", style = MaterialTheme.typography.bodySmall)
        if (active) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilledTonalButton(onClick = onLog) { Text("Add log") }; OutlinedButton(onClick = onSlip) { Text("I slipped") } }
    }
}

/** One tracker: its history as bars, every log, and totals. */
@Composable
fun TrackerScreen(vm: AppViewModel, nav: NavHostController, id: String) {
    val items by vm.app.life.items.collectAsState()
    val t = items.firstOrNull { it.id == id }
    var edit by remember { mutableStateOf(false) }
    var log by remember { mutableStateOf<LifeItem?>(null) }
    var add by remember { mutableStateOf(false) }
    var span by rememberSaveable { mutableStateOf("30") }
    LifeScaffold(t?.title ?: "Tracker", nav, actions = { if (t != null) IconButton(onClick = { edit = true }) { Icon(Icons.Outlined.Edit, "Edit tracker") } }, fab = { if (t != null) FloatingActionButton(onClick = { add = true }) { Icon(Icons.Outlined.Add, "Add a log") } }) { pad ->
        if (t == null) { Column(Modifier.padding(pad)) { Hint("This tracker is not here. It may be in the recycle bin.") }; return@LifeScaffold }
        val today = LifeLogic.today()
        val logs = items.filter { it.kind == LifeKind.TRACK && it.ref == id }.sortedByDescending { it.at ?: (LifeLogic.startOf(it.day ?: 0) + it.createdAt % 86_400_000L) }
        val n = span.toInt(); val days = (today - n + 1..today).map { it to LifeLogic.trackerDay(t, logs, it) }; val had = days.mapNotNull { it.second }
        val time = t.tag == "TIME" || t.tag == "DURATION"; val level = t.tag == "SCALE" || t.tag == "AMOUNT"
        LazyColumn(Modifier.padding(pad)) {
            LifeLogic.runningTime(items)?.takeIf { it.ref == id }?.let { r -> item { RunningTimeCard(vm, r) } }
            item {
                LifeCard(null) {
                    Chips(listOf("7" to "Week", "30" to "30 days", "90" to "90 days", "365" to "Year"), span) { span = it }
                    Gap(8)
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        if (t.tag != "SCALE" && t.tag != "YESNO") Stat(LifeLogic.trackerValue(t, had.sum()), "in all")
                        if (t.tag != "YESNO") Stat(if (had.isEmpty()) "-" else LifeLogic.trackerValue(t, Math.round(had.average() * 10) / 10.0), "a logged day")
                        Stat("${had.count { it > 0 }}/$n", "days"); if (t.amount > 0) Stat("${had.count { it >= t.amount }}", "goals met")
                    }
                    Gap(10)
                    val color = if (t.amount2 > 0) Color(LifeFacts.EVENT_COLORS[(t.amount2.toInt() - 1).mod(LifeFacts.EVENT_COLORS.size)]) else LifeArea.HABITS.color
                    // Long spans are drawn as weeks, so the bars stay wide enough to tap.
                    val bars = days.chunked(if (n > 90) 7 else 1).map { c -> val v = c.mapNotNull { it.second }.let { l -> if (l.isEmpty()) 0.0 else if (level) l.average() else l.sum() }
                        TapBar(if (n <= 7) LifeLogic.date(c[0].first).dayOfWeek.name.take(2) else "${LifeLogic.date(c[0].first).dayOfMonth}/${LifeLogic.date(c[0].first).monthValue}", listOf(color to Math.round(v)), (if (c.size > 1) "Week of " else "") + LifeLogic.dayLabel(c[0].first) + ": " + LifeLogic.trackerValue(t, Math.round(v * 10) / 10.0)) }
                    TapBars(bars, { if (time) LifeLogic.minutes(it) else LifeLogic.money(it.toDouble()) }, labelEvery = if (n <= 7) 1 else if (n <= 30) 5 else if (n <= 90) 15 else 8)
                }
            }
            if (time && logs.any { it.at != null }) item {
                LifeCard("When in the day") {
                    val by = LongArray(24); logs.filter { it.at != null && (it.day ?: 0) > today - n }.forEach { l -> by[(l.at!!).let { a -> java.time.Instant.ofEpochMilli(a).atZone(java.time.ZoneId.systemDefault()).hour }] += LifeLogic.timeMinutes(l).toLong() }
                    TapBars(by.mapIndexed { h, m -> TapBar("$h", listOf(seriesColors()[0] to m), "$h:00: ${LifeLogic.minutes(m)}") }, { LifeLogic.minutes(it) }, labelEvery = 6, height = 80)
                }
            }
            if (logs.isEmpty()) item { Hint("No logs yet.") }
            items(logs.take(200), key = { it.id }) { l -> LifeRow(LifeLogic.trackerValue(t, if (l.at != null && l.flag) LifeLogic.timeMinutes(l) else l.amount), subtitle = listOf(LifeLogic.dayLabel(l.day), l.at?.let { TimeBlocks.at(it) } ?: "", if (l.flag && l.at != null) "running" else "", l.body).filter { it.isNotBlank() }.joinToString("  ·  "), onClick = { if (!(l.flag && l.at != null)) log = l }) }
            item { Gap(90) }
        }
        if (edit) HabitDialog(vm, t, items) { edit = false }
        if (add) TrackDialog(vm, t) { add = false }
        log?.let { TrackDialog(vm, t, it) { log = null } }
    }
}

/** The war with one habit: the run, everything logged, what sets it off, and help when an urge comes. */
@Composable
fun WarScreen(vm: AppViewModel, nav: NavHostController, id: String) {
    val life = vm.app.life
    val items by life.items.collectAsState()
    val h = items.firstOrNull { it.id == id }
    var edit by remember { mutableStateOf(false) }
    var add by remember { mutableStateOf(false) }
    var slip by remember { mutableStateOf(false) }
    var log by remember { mutableStateOf<LifeItem?>(null) }
    var help by rememberSaveable { mutableStateOf("") }
    val job = rememberAiJob(vm)
    LifeScaffold(h?.title ?: "War mode", nav, actions = { if (h != null) IconButton(onClick = { edit = true }) { Icon(Icons.Outlined.Edit, "Edit habit") } }) { pad ->
        if (h == null) { Column(Modifier.padding(pad)) { Hint("This habit is not here. It may be in the recycle bin.") }; return@LifeScaffold }
        val people = remember(items) { LifePeople.people(items) }
        val logs = items.filter { (it.kind == LifeKind.WARLOG || it.kind == LifeKind.SLIP) && it.ref == id }.sortedByDescending { it.at ?: 0 }
        LazyColumn(Modifier.padding(pad)) {
            item { WarCard(vm, items, h, {}, { add = true }, { slip = true }) }
            if (h.body.isNotBlank()) item { LifeCard("Why I am doing this") { Text(h.body, style = MaterialTheme.typography.bodyLarge) } }
            if (h.tag == "ACTIVE") item {
                LifeCard("Feeling an urge?", icon = Icons.Outlined.AutoAwesome, tint = LifeArea.HABITS.color, action = { if (job.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else TextButton(onClick = { job.start { ai -> help = ai.urge(h, items) } }) { Text("Help me now") } }) {
                    if (help.isBlank()) Text("Urges peak and pass within minutes. Tap for a plan made from your own reasons, triggers and wins.", color = MaterialTheme.colorScheme.onSurfaceVariant) else app.focusproject.ui.MarkdownView(help)
                }
            }
            if (logs.size >= 3) item {
                LifeCard("When it comes") {
                    val by = LongArray(24); logs.filter { it.tag != "NOTE" }.forEach { l -> l.at?.let { a -> by[java.time.Instant.ofEpochMilli(a).atZone(java.time.ZoneId.systemDefault()).hour]++ } }
                    TapBars(by.mapIndexed { i, c -> TapBar("$i", listOf(LifeArea.HABITS.color to c), "$i:00: $c") }, { "$it" }, labelEvery = 6, height = 80)
                    val triggers = logs.filter { it.kind == LifeKind.SLIP }.map { it.body.trim().lowercase() }.filter { it.isNotBlank() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(3)
                    if (triggers.isNotEmpty()) Text("Common triggers: " + triggers.joinToString(", ") { "${it.key} (${it.value})" }, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (logs.isNotEmpty()) item { SectionTitle("Log", Modifier.padding(start = 16.dp, top = 8.dp)) }
            items(logs, key = { it.id }) { l -> Column(Modifier.fillMaxWidth().clickable { log = l }.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text((if (l.kind == LifeKind.SLIP) "Slipped" else warWord(l.tag).replaceFirstChar { it.uppercase() } + if (l.amount > 0) ", strength ${l.amount.toInt()} of 5" else ""), style = MaterialTheme.typography.titleSmall, color = if (l.kind == LifeKind.SLIP) MaterialTheme.colorScheme.error else Color.Unspecified)
                Text(LifeLogic.dayLabel(l.day) + (l.at?.let { ", " + TimeBlocks.at(it) } ?: ""), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (l.body.isNotBlank()) MentionText(l.body, people, onPerson = { nav.navigate("life/person/${it.id}") })
            } }
            if (h.tag == "ACTIVE") item { TextButton(onClick = { vm.run { life.put(h.copy(tag = "WON", amount = LifeLogic.best(h).toDouble())) } }, Modifier.padding(8.dp)) { Text("Mark the war as won") } }
            else item { TextButton(onClick = { vm.run { life.put(h.copy(tag = "ACTIVE", day = LifeLogic.today())) } }, Modifier.padding(8.dp)) { Text("Take it up again") } }
            item { Gap(60) }
        }
        if (edit) HabitDialog(vm, h, items) { edit = false }
        if (add) WarLogDialog(vm, h) { add = false }
        if (slip) SlipDialog(vm, h) { slip = false }
        log?.let { l -> if (l.kind == LifeKind.WARLOG) WarLogDialog(vm, h, l) { log = null } else {
            var why by remember { mutableStateOf(l.body) }
            FormDialog("Slip on ${LifeLogic.dayLabel(l.day)}", onDismiss = { log = null }, extra = { DeleteButton("this slip", "The day count is not changed; edit \"Clean since\" for that.") { vm.run { life.delete(l.id) }; log = null } }, onSave = { vm.run { life.put(l.copy(body = why.trim())) }; log = null }) { Field(why, { why = it }, "What triggered it", singleLine = false) }
        } }
    }
}

@Composable
internal fun HabitDialog(vm: AppViewModel, item: LifeItem, all: List<LifeItem>, onDone: () -> Unit) {
    val life = vm.app.life
    var title by remember { mutableStateOf(item.title) }
    var tag by remember { mutableStateOf(item.tag) }
    var extra by remember { mutableStateOf(item.extra) }
    var body by remember { mutableStateOf(item.body) }
    var hue by remember { mutableStateOf(item.amount2.toInt()) }
    var target by remember { mutableStateOf(if (item.amount > 0 && item.kind != LifeKind.BADHABIT) LifeLogic.money(item.amount).replace(",", "") else "") }
    var day by remember { mutableStateOf(item.day ?: LifeLogic.today()) }
    var due by remember { mutableStateOf(item.day != null) }
    var ref by remember { mutableStateOf(item.ref) }
    val exists = all.any { it.id == item.id }
    FormDialog((if (exists) "Edit " else "New ") + when (item.kind) { LifeKind.TRACKER -> "tracker"; LifeKind.BADHABIT -> "habit to break"; else -> "goal" }, canSave = title.isNotBlank(), onDismiss = onDone,
        extra = { if (exists) DeleteButton("\"${item.title}\"") { vm.run { life.delete(item.id) }; onDone() } },
        onSave = {
            vm.run { life.put(item.copy(title = title.trim(), tag = tag, extra = extra.trim(), body = body.trim(), day = if (item.kind == LifeKind.GOAL) (if (due) day else null) else if (item.kind == LifeKind.BADHABIT) day else item.day,
                amount = if (item.kind != LifeKind.BADHABIT) (LifeLogic.parseAmount(target) ?: 0.0) else item.amount, amount2 = if (item.kind == LifeKind.TRACKER) hue.toDouble() else item.amount2, ref = if (item.kind == LifeKind.GOAL) ref else item.ref)) }
            onDone()
        }) {
        Field(title, { title = it }, "Name")
        when (item.kind) {
            LifeKind.TRACKER -> {
                Chips(listOf("COUNT" to "Count", "AMOUNT" to "Amount", "YESNO" to "Yes / no", "SCALE" to "Scale 1-10", "DURATION" to "Minutes", "TIME" to "Time tracker"), tag) { tag = it }
                if (tag == "TIME") Text("Start and stop it like a stopwatch. The time shows as a block in the calendar.", style = MaterialTheme.typography.bodySmall)
                if (tag == "COUNT" || tag == "AMOUNT") Field(extra, { extra = it }, "Unit (glasses, km, kg)")
                if (tag != "YESNO" && tag != "SCALE") AmountField(target, { target = it }, if (tag == "TIME" || tag == "DURATION") "Daily goal in minutes (optional)" else "Daily goal (optional)")
                if (tag == "TIME") { Text("Colour in the calendar", style = MaterialTheme.typography.labelLarge); ColorPick(hue) { hue = it } }
            }
            LifeKind.BADHABIT -> {
                DayButton(day, { day = it }, "Clean since")
                Field(body, { body = it }, "Why I am doing this", singleLine = false)
            }
            else -> {
                AmountField(target, { target = it }, "Target (leave empty for a plain checkbox goal)")
                Field(extra, { extra = it }, "Unit")
                PickItem("Savings wallet (progress follows its balance)", all.filter { it.kind == LifeKind.WALLET }, ref, { ref = it }, none = "none")
                Chips(listOf("no" to "No date", "yes" to "Has a date"), if (due) "yes" else "no") { due = it == "yes" }
                if (due) DayButton(day, { day = it }, "Due")
            }
        }
    }
}

private fun many(n: Int, what: String) = "$n $what" + if (n == 1) "" else "s"
