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

private val tabs = listOf("Trackers", "War mode", "Goals")

/** The Habits module: trackers you log, bad habits you are at war with (clean-day streaks, slips, triggers), and goals. */
@Composable
fun HabitsScreen(vm: AppViewModel, nav: NavHostController) {
    val life = vm.app.life
    val items by life.items.collectAsState()
    val tx by life.tx.collectAsState()
    var tab by remember { mutableStateOf(0) }
    var editing by remember { mutableStateOf<LifeItem?>(null) }
    var logging by remember { mutableStateOf<LifeItem?>(null) }
    var slipping by remember { mutableStateOf<LifeItem?>(null) }
    var progress by remember { mutableStateOf<LifeItem?>(null) }
    LifeScaffold("Habits", nav, fab = {
        FloatingActionButton(onClick = { editing = when (tab) { 0 -> LifeItem(kind = LifeKind.TRACKER, tag = "COUNT"); 1 -> LifeItem(kind = LifeKind.BADHABIT, tag = "ACTIVE", day = LifeLogic.today()); else -> LifeItem(kind = LifeKind.GOAL) } }) { Icon(Icons.Outlined.Add, "Add") }
    }) { pad ->
        Column(Modifier.padding(pad)) {
            TabRow(tab) { tabs.forEachIndexed { i, n -> Tab(tab == i, { tab = i }, text = { Text(n) }) } }
            val today = LifeLogic.today()
            LazyColumn {
                when (tab) {
                    0 -> {
                        val trackers = items.filter { it.kind == LifeKind.TRACKER }
                        if (trackers.isEmpty()) item { Hint("Track anything: water, sleep, weight, pages read, a daily yes or no. Tap + to make a tracker, then log it here or say \"I drank 3 glasses of water\" to the assistant.") }
                        items(trackers, key = { it.id }) { t ->
                            val logs = items.filter { it.kind == LifeKind.TRACK && it.ref == t.id }
                            val todayLogs = logs.filter { it.day == today }
                            val sum = todayLogs.sumOf { it.amount }
                            val streak = generateSequence(today) { it - 1 }.takeWhile { d -> logs.any { it.day == d } || (d == today) }.count { d -> logs.any { it.day == d } }
                            val last7 = (0..6).count { d -> logs.any { it.day == today - d } }
                            val week = (6 downTo 0).map { d -> logs.filter { it.day == today - d }.sumOf { it.amount } }
                            val peak = week.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
                            Row(Modifier.padding(start = 16.dp, top = 4.dp).height(22.dp), verticalAlignment = Alignment.Bottom) {
                                week.forEach { v -> Box(Modifier.width(10.dp).padding(end = 2.dp).fillMaxHeight((v / peak).toFloat().coerceIn(0.08f, 1f)).background(if (v > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)) }
                            }
                            LifeRow(t.title, subtitle = (if (todayLogs.isEmpty()) "Not logged today" else "Today: " + LifeLogic.trackerValue(t, if (t.tag == "SCALE" || t.tag == "YESNO") todayLogs.last().amount else sum)) + "  ·  $last7 of the last 7 days",
                                trailing = if (streak > 1) "$streak day streak" else "", onClick = { logging = t }, onLongClick = { editing = t })
                        }
                        if (trackers.isNotEmpty()) item { Hint("Tap a tracker to log it. Long-press to edit or delete.") }
                    }
                    1 -> {
                        val habits = items.filter { it.kind == LifeKind.BADHABIT }.sortedBy { it.tag != "ACTIVE" }
                        item { Hint("War mode: pick a habit you want to break. The counter shows clean days. If you slip, log it honestly with the trigger; the run restarts but your best run stays.") }
                        items(habits, key = { it.id }) { h ->
                            val slips = items.filter { it.kind == LifeKind.SLIP && it.ref == h.id }
                            val active = h.tag == "ACTIVE"
                            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                                Column(Modifier.padding(16.dp)) {
                                    Text(h.title, style = MaterialTheme.typography.titleMedium)
                                    if (h.body.isNotBlank()) Text("Why: " + h.body, style = MaterialTheme.typography.bodySmall)
                                    Gap(6)
                                    Text(if (active) "${LifeLogic.runDays(h)} clean day${if (LifeLogic.runDays(h) == 1L) "" else "s"}" else "Won", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                                    Text("Best run ${LifeLogic.best(h)} days  ·  ${slips.size} slip${if (slips.size == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall)
                                    val triggers = slips.map { it.body.trim().lowercase() }.filter { it.isNotBlank() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(3)
                                    if (triggers.isNotEmpty()) Text("Common triggers: " + triggers.joinToString(", ") { "${it.key} (${it.value})" }, style = MaterialTheme.typography.bodySmall)
                                    Row {
                                        if (active) OutlinedButton(onClick = { slipping = h }) { Text("I slipped") }
                                        TextButton(onClick = { editing = h }) { Text("Edit") }
                                        if (active) TextButton(onClick = { vm.run { life.put(h.copy(tag = "WON", amount = LifeLogic.best(h).toDouble())) } }) { Text("Mark won") }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        val goals = items.filter { it.kind == LifeKind.GOAL }.sortedBy { it.flag }
                        if (goals.isEmpty()) item { Hint("Goals with a target and a date: save 50,000, read 20 books, run 100 km. Log progress as you go.") }
                        items(goals, key = { it.id }) { g ->
                            val wallet = g.ref?.let { r -> items.firstOrNull { it.id == r && it.kind == LifeKind.WALLET } }
                            val have = if (wallet != null) LifeLogic.balance(wallet, tx) else g.amount2
                            val frac = if (g.amount > 0) (have / g.amount).toFloat().coerceIn(0f, 1f) else if (g.flag) 1f else 0f
                            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                                Column(Modifier.padding(16.dp)) {
                                    Row { Text(g.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text(if (g.flag) "Done" else g.day?.let { "by ${LifeLogic.dayLabel(it)}" } ?: "") }
                                    Gap(6); Bar(frac, MaterialTheme.colorScheme.primary); Gap(4)
                                    if (g.amount > 0) Text("${LifeLogic.money(have)} of ${LifeLogic.money(g.amount)} ${g.extra}" + if (wallet != null) "  ·  saving in ${wallet.title}" else "")
                                    val left = g.day?.let { it - today }
                                    if (g.amount > 0 && !g.flag && left != null && left > 0 && have < g.amount) Text("Needs ${LifeLogic.money((g.amount - have) / (left.coerceAtLeast(1) / 30.0).coerceAtLeast(1.0))} a month to finish on time", style = MaterialTheme.typography.bodySmall)
                                    Row {
                                        if (!g.flag && g.amount > 0 && wallet == null) TextButton(onClick = { progress = g }) { Text("Add progress") }
                                        if (!g.flag) TextButton(onClick = { vm.run { life.put(g.copy(flag = true)) } }) { Text("Mark done") }
                                        TextButton(onClick = { editing = g }) { Text("Edit") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    editing?.let { HabitDialog(vm, it, items) { editing = null } }
    logging?.let { t ->
        var v by remember { mutableStateOf(if (t.tag == "YESNO") "1" else "") }
        var note by remember { mutableStateOf("") }
        val amt = LifeLogic.parseAmount(v)
        FormDialog("Log ${t.title}", canSave = amt != null, onDismiss = { logging = null }, onSave = {
            vm.run { life.put(LifeItem(kind = LifeKind.TRACK, ref = t.id, title = t.title, day = LifeLogic.today(), amount = amt!!, body = note.trim())) }; logging = null
        }) {
            if (t.tag == "YESNO") Chips(listOf("1" to "Yes", "0" to "No"), v) { v = it }
            else AmountField(v, { v = it }, when (t.tag) { "DURATION" -> "Minutes"; "SCALE" -> "Score 1 to 10"; else -> "Amount" + t.extra.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty() })
            Field(note, { note = it }, "Note")
        }
    }
    slipping?.let { h ->
        var why by remember { mutableStateOf("") }
        FormDialog("Log a slip: ${h.title}", confirm = "Log slip", onDismiss = { slipping = null }, onSave = {
            vm.run {
                life.put(LifeItem(kind = LifeKind.SLIP, ref = h.id, title = h.title, at = System.currentTimeMillis(), day = LifeLogic.today(), body = why.trim()))
                life.put(h.copy(amount = LifeLogic.best(h).toDouble(), day = LifeLogic.today()))
            }
            slipping = null
        }) {
            Text("The run of ${LifeLogic.runDays(h)} days is kept as your best if it is the longest. A slip is data, not failure.")
            Field(why, { why = it }, "What triggered it (stress, boredom, a place, a person)", singleLine = false)
        }
    }
    progress?.let { g ->
        var v by remember { mutableStateOf("") }
        val amt = LifeLogic.parseAmount(v)
        FormDialog("Progress: ${g.title}", canSave = amt != null, onDismiss = { progress = null }, onSave = {
            vm.run { val n = g.amount2 + amt!!; life.put(g.copy(amount2 = n, flag = g.amount > 0 && n >= g.amount)) }; progress = null
        }) { AmountField(v, { v = it }, "Add (${g.extra.ifBlank { "units" }})") }
    }
}

@Composable
private fun HabitDialog(vm: AppViewModel, item: LifeItem, all: List<LifeItem>, onDone: () -> Unit) {
    val life = vm.app.life
    var title by remember { mutableStateOf(item.title) }
    var tag by remember { mutableStateOf(item.tag) }
    var extra by remember { mutableStateOf(item.extra) }
    var body by remember { mutableStateOf(item.body) }
    var target by remember { mutableStateOf(if (item.amount > 0) LifeLogic.money(item.amount).replace(",", "") else "") }
    var day by remember { mutableStateOf(item.day ?: LifeLogic.today()) }
    var due by remember { mutableStateOf(item.day != null) }
    var ref by remember { mutableStateOf(item.ref) }
    val exists = all.any { it.id == item.id }
    FormDialog((if (exists) "Edit " else "New ") + when (item.kind) { LifeKind.TRACKER -> "tracker"; LifeKind.BADHABIT -> "habit to break"; else -> "goal" }, canSave = title.isNotBlank(), onDismiss = onDone,
        extra = { if (exists) TextButton(onClick = { vm.run { life.delete(item.id) }; onDone() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        onSave = {
            vm.run { life.put(item.copy(title = title.trim(), tag = tag, extra = extra.trim(), body = body.trim(), day = if (item.kind == LifeKind.GOAL) (if (due) day else null) else if (item.kind == LifeKind.BADHABIT) day else item.day,
                amount = if (item.kind == LifeKind.GOAL) (LifeLogic.parseAmount(target) ?: 0.0) else item.amount, ref = if (item.kind == LifeKind.GOAL) ref else item.ref)) }
            onDone()
        }) {
        Field(title, { title = it }, "Name")
        when (item.kind) {
            LifeKind.TRACKER -> {
                Chips(listOf("COUNT" to "Count", "AMOUNT" to "Amount", "YESNO" to "Yes / no", "SCALE" to "Scale 1-10", "DURATION" to "Minutes"), tag) { tag = it }
                if (tag == "COUNT" || tag == "AMOUNT") Field(extra, { extra = it }, "Unit (glasses, km, kg)")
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
