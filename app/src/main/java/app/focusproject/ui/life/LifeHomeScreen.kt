package app.focusproject.ui.life

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.life.DayFacts
import app.focusproject.life.LifeExport
import app.focusproject.life.LifeFacts
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifePeople
import app.focusproject.life.LifeQuick
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Bar
import app.focusproject.ui.Gap
import app.focusproject.ui.OffDayBanner
import app.focusproject.ui.OffDayDialog
import app.focusproject.ui.OutlinedTextField
import app.focusproject.ui.Routes
import app.focusproject.ui.TapBars
import app.focusproject.ui.rememberNow
import app.focusproject.ui.rememberOffDays
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** The front page of Life: the day at a glance, money, habits and what is coming, each a tap from its own page. */
@Composable
fun LifeHomeScreen(vm: AppViewModel, nav: NavHostController) {
    val life = vm.app.life
    val items by life.items.collectAsState()
    val tx by life.tx.collectAsState()
    val off = rememberOffDays(vm.app.prefs)
    val today = LifeLogic.today()
    val facts by produceState<DayFacts?>(null, items, tx, today, off) { value = runCatching { LifeFacts.load(vm.app, today, today, items, tx).first() }.getOrNull() }
    val people = remember(items) { LifePeople.people(items) }
    var markOff by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { life.seedMoney() }

    LifeScaffold("Life", nav, root = true, actions = {
        IconButton(onClick = { nav.navigate("life/ask") }) { Icon(Icons.Outlined.Search, "Search or ask your life") }
        LifeMenu(vm, nav, items, tx) { markOff = true }
    }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            item(key = "head") {
                Text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM")), Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.headlineSmall)
                off[LocalDate.now()]?.let { r -> OffDayBanner(r, Modifier.padding(16.dp, 8.dp)) { vm.run { vm.app.trashBox.offDay(LocalDate.now()) } } }
                QuickAdd(vm, items, tx)
            }
            LifeLogic.runningTime(items)?.let { r -> item(key = "timer") { RunningTimeCard(vm, r) } }
            item(key = "today") { TodayCard(vm, nav, items, facts, today) }
            item(key = "money") { MoneyCard(vm, nav, items, tx) }
            item(key = "habits") { HabitsCard(vm, nav, items, today) }
            item(key = "coming") { ComingUp(nav, items, today) }
            val quotes = items.filter { it.kind == LifeKind.QUOTE && it.body.isNotBlank() }
            if (quotes.isNotEmpty()) item(key = "quote") {
                var n by remember { mutableStateOf(java.util.Random().nextInt(100_000)) }
                val q = quotes[n % quotes.size]
                LifeCard(null, onClick = { n++ }) {
                    Row { Icon(Icons.Outlined.FormatQuote, null, tint = LifeArea.JOURNAL.color)
                        Column(Modifier.padding(start = 10.dp)) { Text(q.body, style = MaterialTheme.typography.bodyLarge, fontStyle = FontStyle.Italic)
                            val by = q.title.ifBlank { items.firstOrNull { it.id == q.ref }?.title.orEmpty() }
                            if (by.isNotBlank()) Text(by, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                }
            }
            val touch = LifePeople.overdue(items, tx, today).take(4)
            if (touch.isNotEmpty()) item(key = "touch") {
                LifeCard("Get in touch", icon = Icons.Outlined.People, tint = LifeArea.JOURNAL.color) {
                    touch.forEach { (p, d) -> Row(Modifier.fillMaxWidth().clickable { nav.navigate("life/person/${p.id}") }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(p, 32); Text(p.title, Modifier.weight(1f).padding(start = 10.dp)); Text("$d days", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                    } }
                }
            }
            val memories = facts?.life?.onThisDay.orEmpty()
            if (memories.isNotEmpty()) item(key = "memory") {
                LifeCard("On this day", icon = Icons.Outlined.History, tint = LifeArea.JOURNAL.color) {
                    memories.take(3).forEach { e -> Column(Modifier.fillMaxWidth().clickable { nav.navigate("life/entry/${e.day}") }.padding(vertical = 4.dp)) {
                        Text("${LifeLogic.date(e.day!!).year}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        MentionText(e.body, people, maxLines = 3, onPerson = { nav.navigate("life/person/${it.id}") })
                    } }
                }
            }
            item(key = "vault") { LifeCard("Vault", icon = LifeArea.VAULT.icon, tint = LifeArea.VAULT.color, onClick = { nav.navigate("life/vault") }) { Text("Passwords and documents, locked with your passphrase", style = MaterialTheme.typography.bodyMedium) }; Gap(24) }
        }
    }
    if (markOff) OffDayDialog(vm.app.prefs) { markOff = false }
}

/** Everything that is not a page of its own: report, reminders, export, the recycle bin and settings. */
@Composable
private fun LifeMenu(vm: AppViewModel, nav: NavHostController, items: List<LifeItem>, tx: List<MoneyTx>, onOff: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current
    IconButton(onClick = { open = true }) { Icon(Icons.Outlined.MoreVert, "Life menu") }
    DropdownMenu(open, { open = false }) {
        @Composable fun entry(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, go: () -> Unit) = DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(icon, null) }, onClick = { open = false; go() })
        entry("Report", Icons.Outlined.Assessment) { nav.navigate("life/report") }
        entry("Reminders", Icons.Outlined.Alarm) { nav.navigate("life/settings") }
        entry("Ask your life", Icons.Outlined.AutoAwesome) { nav.navigate("life/ask") }
        entry("Mark a day off", Icons.Outlined.BeachAccess, onOff)
        entry("Export as CSV files", Icons.Outlined.FileDownload) { LifeExport.shareZip(context, LifeExport.all(items, tx)) }
        entry("Recycle bin", Icons.Outlined.DeleteOutline) { vm.openInApp(Routes.TRASH) }
        entry("Life settings", Icons.Outlined.Settings) { nav.navigate("life/settings") }
    }
}

/** One box for anything. Known phrases are read on the phone; the rest is read by the AI. Always shown before saving. */
@Composable
private fun QuickAdd(vm: AppViewModel, items: List<LifeItem>, tx: List<MoneyTx>) {
    var text by remember { mutableStateOf("") }
    var drafts by remember { mutableStateOf<List<LifeQuick.Draft>?>(null) }
    val job = rememberAiJob(vm)
    fun read() {
        val lines = LifeQuick.lines(text); if (lines.isEmpty()) return
        val own = lines.map { LifeQuick.local(it, items, tx) }
        if (own.all { it != null }) { drafts = own.filterNotNull(); return }
        if (!app.focusproject.life.LifeAi(vm.app).ready) { drafts = own.zip(lines).map { (d, l) -> d ?: LifeQuick.Draft("Journal", l, journal = l) }; return }
        job.start { ai -> drafts = ai.quick(text, items, tx).ifEmpty { vm.toast("Nothing to save was found in that"); null } }
    }
    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().padding(16.dp, 8.dp), label = { Text("Add anything") }, placeholder = { Text("300 on lunch, slept 7 h, call @Asha tomorrow") }, maxLines = 5,
        trailingIcon = { if (job.busy) CircularProgressIndicator(Modifier.padding(12.dp).width(20.dp), strokeWidth = 2.dp) else if (text.isNotBlank()) IconButton(onClick = ::read) { Icon(Icons.AutoMirrored.Outlined.Send, "Read and add") } })
    drafts?.let { list ->
        val keep = remember(list) { androidx.compose.runtime.mutableStateListOf<Boolean>().apply { addAll(list.map { true }) } }
        AlertDialog(onDismissRequest = { drafts = null }, title = { Text("Add ${if (list.size == 1) "this" else "these"}?") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) { list.forEachIndexed { i, d ->
                Row(Modifier.fillMaxWidth().clickable { keep[i] = !keep[i] }, verticalAlignment = Alignment.CenterVertically) { Checkbox(keep[i], { keep[i] = it }); Column { Text(d.label, style = MaterialTheme.typography.labelLarge); Text(d.detail, style = MaterialTheme.typography.bodyMedium) } }
            } }
        }, confirmButton = { TextButton(enabled = keep.any { it }, onClick = {
            val chosen = list.filterIndexed { i, _ -> keep[i] }; drafts = null; text = ""
            vm.run { saveDrafts(vm, chosen); vm.toast("Added ${chosen.joinToString { it.label.lowercase() }}") }
        }) { Text("Add") } }, dismissButton = { TextButton(onClick = { drafts = null }) { Text("Cancel") } })
    }
}

/** Saves checked drafts; trackers the AI named for the first time are made once. */
internal suspend fun saveDrafts(vm: AppViewModel, drafts: List<LifeQuick.Draft>) {
    val life = vm.app.life
    val made = HashMap<String, String>()
    drafts.forEach { d ->
        d.newTracker?.let { t -> made.getOrPut(t.title.lowercase()) { life.put(t).id } }
        when {
            d.journal != null -> life.addToJournal(d.day, d.journal)
            d.tx != null -> life.putTx(d.tx)
            d.item != null -> life.put(d.newTracker?.let { d.item.copy(ref = made[it.title.lowercase()]) } ?: d.item)
        }
    }
}

@Composable
internal fun RunningTimeCard(vm: AppViewModel, r: LifeItem) {
    val now = rememberNow(1000, r.at ?: 0L)
    LifeCard(null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AreaDot(Icons.Outlined.Timer, LifeArea.HABITS.color)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(r.title, style = MaterialTheme.typography.titleMedium)
                val s = ((now - (r.at ?: now)) / 1000).coerceAtLeast(0)
                Text("%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60), style = MaterialTheme.typography.headlineSmall)
            }
            FilledTonalButton(onClick = { vm.run { vm.app.life.stopTime() } }) { Icon(Icons.Outlined.Stop, null); Text("Stop") }
        }
    }
}

@Composable
private fun TodayCard(vm: AppViewModel, nav: NavHostController, items: List<LifeItem>, f: DayFacts?, today: Long) {
    val entry = items.firstOrNull { it.kind == LifeKind.JOURNAL && it.day == today }
    LifeCard("Today", icon = LifeArea.JOURNAL.icon, tint = LifeArea.JOURNAL.color, onClick = { nav.navigate("life/entry/$today") }, action = { TextButton(onClick = { nav.navigate("life/day/$today") }) { Text("Open today's page") } }) {
        MoodRow(entry?.amount?.toInt() ?: 0) { m -> vm.run { vm.app.life.editEntry(today) { it.copy(amount = m.toDouble()) } } }
        Gap(8)
        if (entry == null || entry.body.isBlank()) Text("Nothing written yet. Tap to write or speak.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        else MentionText(entry.body, remember(items) { LifePeople.people(items) }, maxLines = 3, onPerson = { nav.navigate("life/person/${it.id}") })
        f?.let { d ->
            Gap(10)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Stat(LifeLogic.minutes(d.focusMin), "studied"); Stat("${d.cards}", "cards"); Stat(LifeLogic.money(d.life.spent), "spent")
                Stat("${d.life.tasks.count { it.kind == LifeKind.TASK && it.flag } + d.studyDone.size}", "tasks done")
            }
            if (d.blocks.isNotEmpty()) { Gap(10); DayRibbon(d.blocks) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoneyCard(vm: AppViewModel, nav: NavHostController, items: List<LifeItem>, tx: List<MoneyTx>) {
    val today = LifeLogic.today()
    val (from, to) = LifeLogic.period("MONTH", LocalDate.now())
    var add by remember { mutableStateOf(false) }
    LifeCard("Money", icon = LifeArea.MONEY.icon, tint = LifeArea.MONEY.color, onClick = { nav.toArea("life/money") }, action = { FilledTonalButton(onClick = { add = true }) { Icon(Icons.Outlined.Add, null); Text("Transaction") } }) {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column { Text("Total balance", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(LifeLogic.money(LifeLogic.total(items, tx)), style = MaterialTheme.typography.headlineMedium) }
        }
        Gap(8)
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Stat(LifeLogic.money(LifeLogic.spent(tx, null, from, to)), "spent this month"); Stat(LifeLogic.money(LifeLogic.income(tx, from, to)), "received")
            LifeLogic.safePerDay(items, tx)?.let { Stat(LifeLogic.money(it.coerceAtLeast(0.0)), "safe to spend a day") }
        }
        val days = (today - 13..today).map { d -> val v = LifeLogic.spent(tx, null, d, d); Bar("${LifeLogic.date(d).dayOfMonth}", listOf(seriesColors()[0] to Math.round(v)), "${LifeLogic.dayLabel(d)}: ${LifeLogic.money(v)}") }
        if (days.any { it.total > 0 }) { Gap(12); Text("Spending, last 14 days", style = MaterialTheme.typography.labelMedium); TapBars(days, { LifeLogic.money(it.toDouble()) }, labelEvery = 2, height = 90) }
        val cats = LifeLogic.byCategory(items, tx, from, to).map { it.first to it.third }
        if (cats.isNotEmpty()) { Gap(12); Text("This month by category", style = MaterialTheme.typography.labelMedium); Gap(6); PartsBar(topParts(cats)) }
        Gap(8)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Transactions", "Budgets", "Wallets", "Bills", "Subscriptions", "Debts", "Reports").forEach { t -> AssistChip(onClick = { nav.toArea("life/money?tab=$t") }, label = { Text(t) }) }
        }
    }
    if (add) TxDialog(vm, null, items.filter { it.kind == LifeKind.WALLET }, items.filter { it.kind == LifeKind.CATEGORY }) { add = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HabitsCard(vm: AppViewModel, nav: NavHostController, items: List<LifeItem>, today: Long) {
    val trackers = items.filter { it.kind == LifeKind.TRACKER }
    val logs = items.filter { it.kind == LifeKind.TRACK }
    val wars = items.filter { it.kind == LifeKind.BADHABIT && it.tag == "ACTIVE" }
    var logging by remember { mutableStateOf<LifeItem?>(null) }
    var warlog by remember { mutableStateOf<LifeItem?>(null) }
    LifeCard("Habits", icon = LifeArea.HABITS.icon, tint = LifeArea.HABITS.color, onClick = { nav.toArea("life/habits") }) {
        if (trackers.isEmpty() && wars.isEmpty()) Text("Track water, sleep or time spent on anything, or declare war on a habit you want to break.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            trackers.forEach { t ->
                val v = LifeLogic.trackerDay(t, logs, today)
                AssistChip(onClick = { if (t.tag == "TIME") vm.run { if (LifeLogic.runningTime(items)?.ref == t.id) vm.app.life.stopTime() else vm.app.life.startTime(t) } else logging = t },
                    label = { Text(t.title + (v?.let { "  " + LifeLogic.trackerValue(t, it) } ?: "")) }, leadingIcon = { Icon(if (t.tag == "TIME") Icons.Outlined.Timer else if (v == null) Icons.Outlined.Add else Icons.Outlined.TaskAlt, null, tint = if (v != null) LifeArea.HABITS.color else MaterialTheme.colorScheme.onSurfaceVariant) })
            }
        }
        wars.forEach { h -> Row(Modifier.fillMaxWidth().clickable { nav.navigate("life/war/${h.id}") }.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(h.title, style = MaterialTheme.typography.titleSmall); Text("${LifeLogic.runDays(h)} clean days, next mark at ${LifeLogic.nextMilestone(LifeLogic.runDays(h))}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            TextButton(onClick = { warlog = h }) { Text("Log") }
        } }
    }
    logging?.let { TrackDialog(vm, it) { logging = null } }
    warlog?.let { WarLogDialog(vm, it) { warlog = null } }
}

@Composable
private fun ComingUp(nav: NavHostController, items: List<LifeItem>, today: Long) {
    data class Line(val day: Long, val text: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val color: Color, val go: String)
    val lines = remember(items, today) {
        val l = mutableListOf<Line>()
        items.filter { (it.kind == LifeKind.TASK && !it.flag || it.kind == LifeKind.EVENT) && it.day != null && (it.day!! in today..today + 7 || it.kind == LifeKind.TASK && it.day!! < today) }
            .forEach { l += Line(it.day!!, it.title, if (it.kind == LifeKind.EVENT) Icons.Outlined.Event else Icons.Outlined.TaskAlt, LifeArea.CALENDAR.color, "life/calendar?tab=${if (it.kind == LifeKind.TASK) "Tasks" else "Day"}") }
        LifeLogic.dues(items).filter { it.day != null && it.day!! <= today + 7 }.forEach { l += Line(it.day!!, "${it.title} ${LifeLogic.money(it.amount)}", LifeArea.MONEY.icon, LifeArea.MONEY.color, "life/money?tab=${if (it.kind == LifeKind.SUBSCRIPTION) "Subscriptions" else "Bills"}") }
        LifePeople.people(items).forEach { p -> LifeLogic.nextBirthday(p)?.let { (d, age) -> if (d.toEpochDay() <= today + 14) l += Line(d.toEpochDay(), "Birthday: ${p.title}" + (age?.let { " turns $it" } ?: ""), Icons.Outlined.Cake, LifeArea.JOURNAL.color, "life/person/${p.id}") } }
        l.sortedBy { it.day }.take(9)
    }
    LifeCard("Coming up", icon = LifeArea.CALENDAR.icon, tint = LifeArea.CALENDAR.color, onClick = { nav.toArea("life/calendar") }) {
        if (lines.isEmpty()) Text("Nothing in the next seven days.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        lines.forEach { x -> Row(Modifier.fillMaxWidth().clickable { if (x.go.startsWith("life/person")) nav.navigate(x.go) else nav.toArea(x.go) }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(x.icon, null, tint = x.color); Text(x.text, Modifier.weight(1f).padding(horizontal = 12.dp), maxLines = 2)
            Text(if (x.day < today) "overdue" else LifeLogic.dayLabel(x.day), style = MaterialTheme.typography.labelMedium, color = if (x.day < today) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        } }
    }
}
