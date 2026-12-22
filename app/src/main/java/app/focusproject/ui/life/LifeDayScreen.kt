package app.focusproject.ui.life

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.SegmentType
import app.focusproject.data.Tx
import app.focusproject.life.LifeDay
import app.focusproject.life.LifeLogic
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.SectionTitle
import java.time.LocalDate
import java.time.ZoneId

/** One day across every module: the journal entry, money, tasks, trackers, slips, bills, birthdays, focus time and memories. */
@Composable
fun LifeDayScreen(vm: AppViewModel, nav: NavHostController, startDay: Long) {
    val life = vm.app.life
    val items by life.items.collectAsState()
    val tx by life.tx.collectAsState()
    val taskById by vm.taskById.collectAsState()
    var day by remember { mutableStateOf(startDay) }
    var editJournal by remember { mutableStateOf<LifeItem?>(null) }
    var editTx by remember { mutableStateOf<MoneyTx?>(null) }
    var newTx by remember { mutableStateOf(false) }
    var editTask by remember { mutableStateOf<LifeItem?>(null) }
    val zone = ZoneId.systemDefault()
    val from = LocalDate.ofEpochDay(day).atStartOfDay(zone).toInstant().toEpochMilli()
    val rows by remember(from) { vm.repo.dao.observeSegmentRows(from, from + 86_400_000L) }.collectAsState(emptyList())
    val s = remember(items, tx, day) { LifeDay.build(items, tx, day) }
    val focus = rows.filter { it.type == SegmentType.FOCUS }
    val focusMin = focus.sumOf { (minOf(it.endedAt ?: System.currentTimeMillis(), from + 86_400_000L) - maxOf(it.startedAt, from)).coerceAtLeast(0) } / 60000
    val wallets = items.filter { it.kind == LifeKind.WALLET }
    val cats = items.filter { it.kind == LifeKind.CATEGORY }
    val catMap = cats.associateBy { it.id }

    LifeScaffold("Day", nav) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { day-- }) { Icon(Icons.Outlined.ChevronLeft, "Previous day") }
                    Text(LifeLogic.dayLabel(day) + "  ·  " + LocalDate.ofEpochDay(day).toString(), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = { day++ }) { Icon(Icons.Outlined.ChevronRight, "Next day") }
                }
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Focus ${focusMin / 60} h ${focusMin % 60} min")
                    if (s.spent > 0) Text("Spent ${LifeLogic.money(s.spent)}", color = MaterialTheme.colorScheme.error)
                    if (s.earned > 0) Text("Earned ${LifeLogic.money(s.earned)}", color = MaterialTheme.colorScheme.primary)
                }
                s.birthdays.forEach { Text("Birthday: ${it.title}", Modifier.padding(16.dp, 4.dp), color = MaterialTheme.colorScheme.primary) }
                s.bills.forEach { Text((if (it.flag) "Income due: " else "Bill due: ") + "${it.title} ${LifeLogic.money(it.amount)}", Modifier.padding(16.dp, 4.dp)) }
            }
            item {
                Card(Modifier.fillMaxWidth().padding(16.dp, 8.dp)) { Column(Modifier.padding(16.dp)) {
                    SectionTitle("Journal")
                    val j = s.journal
                    if (j == null) Text("Nothing written for this day.") else {
                        if (j.amount > 0) Text("Mood: " + LifeLogic.moodWords.getOrElse(j.amount.toInt()) { "" }, style = MaterialTheme.typography.labelMedium)
                        Text(j.body.ifBlank { j.title })
                        val tags = LifeDay.tags(j.body); if (tags.isNotEmpty()) Text(tags.joinToString("  ") { "#$it" }, color = MaterialTheme.colorScheme.primary)
                    }
                    Row {
                        TextButton(onClick = { editJournal = j ?: LifeItem(kind = LifeKind.JOURNAL, day = day) }) { Text(if (j == null) "Write" else "Edit") }
                        val line = LifeDay.line(s, focusMin)
                        if (line.isNotBlank() && j?.body?.contains(line) != true) TextButton(onClick = {
                            vm.run { life.put((j ?: LifeItem(kind = LifeKind.JOURNAL, day = day)).let { it.copy(body = (it.body.trimEnd() + "\n\n" + line).trim()) }) }
                        }) { Text("Add the day's facts") }
                    }
                } }
            }
            item {
                Card(Modifier.fillMaxWidth().padding(16.dp, 8.dp)) { Column(Modifier.padding(16.dp)) {
                    SectionTitle("Money")
                    if (s.tx.isEmpty()) Text("No transactions.")
                    s.tx.forEach { t -> Row(Modifier.fillMaxWidth()) {
                        TextButton(onClick = { editTx = t }, modifier = Modifier.weight(1f)) { Text((if (t.kind == Tx.TRANSFER) "Transfer" else LifeLogic.categoryPath(catMap, t.categoryId).ifBlank { "Uncategorised" }) + (t.note.takeIf { it.isNotBlank() }?.let { "  ·  $it" } ?: ""), maxLines = 1) }
                        Text((if (t.kind == Tx.EXPENSE) "-" else if (t.kind == Tx.INCOME) "+" else "") + LifeLogic.money(t.amount), Modifier.padding(top = 12.dp))
                    } }
                    TextButton(onClick = { newTx = true }) { Text("Add transaction") }
                } }
            }
            item {
                Card(Modifier.fillMaxWidth().padding(16.dp, 8.dp)) { Column(Modifier.padding(16.dp)) {
                    SectionTitle("Tasks and events")
                    if (s.tasks.isEmpty()) Text("Nothing planned.")
                    s.tasks.forEach { t -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { editTask = t }, modifier = Modifier.weight(1f)) { Text((if (t.flag) "Done: " else "") + t.title, maxLines = 1) }
                        if (t.kind == LifeKind.TASK) TextButton(onClick = { vm.run { life.put(t.copy(flag = !t.flag)) } }) { Text(if (t.flag) "Undo" else "Done") }
                    } }
                    TextButton(onClick = { editTask = LifeItem(kind = LifeKind.TASK, day = day, tag = "NONE") }) { Text("Add task or event") }
                } }
            }
            if (s.tracks.isNotEmpty() || s.slips.isNotEmpty()) item {
                Card(Modifier.fillMaxWidth().padding(16.dp, 8.dp)) { Column(Modifier.padding(16.dp)) {
                    SectionTitle("Habits")
                    s.tracks.forEach { t -> val tr = items.firstOrNull { it.id == t.ref }; Text("${t.title}: " + (tr?.let { LifeLogic.trackerValue(it, t.amount) } ?: LifeLogic.money(t.amount))) }
                    s.slips.forEach { Text("Slip: ${it.title}" + it.body.takeIf { b -> b.isNotBlank() }?.let { b -> " ($b)" }.orEmpty(), color = MaterialTheme.colorScheme.error) }
                } }
            }
            if (focus.isNotEmpty()) item {
                Card(Modifier.fillMaxWidth().padding(16.dp, 8.dp)) { Column(Modifier.padding(16.dp)) {
                    SectionTitle("Focus")
                    focus.groupBy { it.taskId }.map { (id, l) -> (taskById[id]?.title ?: "Focus") to l.sumOf { (minOf(it.endedAt ?: System.currentTimeMillis(), from + 86_400_000L) - maxOf(it.startedAt, from)).coerceAtLeast(0) } / 60000 }
                        .sortedByDescending { it.second }.forEach { (n, m) -> Text("$n: $m min") }
                } }
            }
            if (s.onThisDay.isNotEmpty()) item {
                Card(Modifier.fillMaxWidth().padding(16.dp, 8.dp)) { Column(Modifier.padding(16.dp)) {
                    SectionTitle("On this day")
                    s.onThisDay.take(4).forEach { e -> Text(LifeLogic.date(e.day!!).year.toString(), style = MaterialTheme.typography.labelMedium); Text(e.body.take(240)); Gap(6) }
                } }
            }
            item { Gap(40) }
        }
    }
    editJournal?.let { JournalDialog(vm, it, items) { editJournal = null } }
    if (newTx || editTx != null) TxDialog(vm, editTx, wallets, cats, defaultDay = day) { newTx = false; editTx = null }
    editTask?.let { TaskDialog(vm, it, items) { editTask = null } }
}
