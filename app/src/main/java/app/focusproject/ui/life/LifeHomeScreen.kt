package app.focusproject.ui.life

import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.life.LifeExport
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifeReport
import app.focusproject.life.LifeReminderService
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.OutlinedTextField
import app.focusproject.ui.SectionTitle
import java.time.LocalDate

private data class Module(val route: String, val label: String, val about: String, val icon: ImageVector)

/** The front page of the Life project: today, the modules, search across everything, report and export. */
@Composable
fun LifeHomeScreen(vm: AppViewModel, nav: NavHostController) {
    val life = vm.app.life
    val items by life.items.collectAsState()
    val tx by life.tx.collectAsState()
    val context = LocalContext.current
    var q by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<Pair<List<LifeItem>, List<MoneyTx>>?>(null) }
    var month by remember { mutableStateOf(LocalDate.now().withDayOfMonth(1)) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(q) { hits = if (q.length < 2) null else life.search(q) }
    val today = LifeLogic.today()
    val modules = listOf(
        Module("life/journal", "Journal", "Entries, people, books, quotes, lists", Icons.Outlined.MenuBook),
        Module("life/money", "Money", "Wallets, budgets, bills, debts", Icons.Outlined.AccountBalanceWallet),
        Module("life/habits", "Habits", "Trackers, war mode, goals", Icons.Outlined.Favorite),
        Module("life/calendar", "Calendar", "Day, week, month, all in one", Icons.Outlined.CalendarMonth),
        Module("life/vault", "Vault", "Passwords and documents", Icons.Outlined.Lock),
    )
    LifeScaffold("Life", nav, root = true) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            item {
                Button(onClick = { vm.assistantOpen.value = true }, Modifier.fillMaxWidth().padding(16.dp, 8.dp)) {
                    Icon(Icons.Outlined.Mic, null); Text("  Tell the assistant: \"spent 300 on lunch\", \"journal: ...\", \"drank 2 glasses\"")
                }
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true, label = { Text("Search everything in Life") })
            }
            hits?.let { (li, lt) ->
                if (li.isEmpty() && lt.isEmpty()) item { Hint("Nothing found.") }
                items(li.take(40), key = { "h" + it.id }) { i -> LifeRow(i.title.ifBlank { i.body.take(60) }, subtitle = i.kind + (i.day?.let { "  ·  " + LifeLogic.dayLabel(it) } ?: ""), onClick = {
                    nav.navigate(when (i.kind) { LifeKind.JOURNAL, LifeKind.PERSON, LifeKind.BOOK, LifeKind.QUOTE, LifeKind.FIND, LifeKind.LISTITEM -> "life/journal"; LifeKind.TASK, LifeKind.EVENT -> "life/calendar"
                        LifeKind.TRACKER, LifeKind.BADHABIT, LifeKind.GOAL -> "life/habits"; LifeKind.DOC -> "life/vault"; else -> "life/money" }) }) }
                items(lt.take(20), key = { "t" + it.id }) { t -> LifeRow(t.note.ifBlank { "Transaction" }, subtitle = LifeLogic.dayLabel(t.day), trailing = LifeLogic.money(t.amount), onClick = { nav.navigate("life/money") }) }
            } ?: run {
                item {
                    Card(Modifier.fillMaxWidth().padding(16.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            SectionTitle("Today")
                            TextButton(onClick = { nav.navigate("life/day/$today") }) { Text("Open today's page") }
                            val bd = items.filter { it.kind == LifeKind.PERSON }.mapNotNull { p -> LifeLogic.nextBirthday(p)?.let { p to it } }.filter { it.second.first.toEpochDay() <= today + 7 }.sortedBy { it.second.first }
                            bd.forEach { (p, n) -> Text("Birthday: ${p.title}, ${LifeLogic.dayLabel(n.first.toEpochDay())}") }
                            val bills = items.filter { it.kind == LifeKind.BILL && it.tag != "DONE" && (it.day ?: Long.MAX_VALUE) <= today + 3 }
                            bills.forEach { Text((if (it.flag) "Income due: " else "Bill due: ") + "${it.title} ${LifeLogic.money(it.amount)} (${LifeLogic.dayLabel(it.day)})") }
                            val tasks = items.filter { it.kind == LifeKind.TASK && !it.flag && it.day != null && it.day!! <= today }
                            tasks.take(6).forEach { Text("Task: ${it.title}" + if (it.day!! < today) " (overdue)" else "") }
                            val wars = items.filter { it.kind == LifeKind.BADHABIT && it.tag == "ACTIVE" }
                            wars.forEach { Text("War: ${it.title}, ${LifeLogic.runDays(it)} clean days") }
                            val untracked = items.filter { it.kind == LifeKind.TRACKER && items.none { l -> l.kind == LifeKind.TRACK && l.ref == it.id && l.day == today } }
                            if (untracked.isNotEmpty()) Text("Not logged yet: " + untracked.joinToString { it.title })
                            if (items.none { it.kind == LifeKind.JOURNAL && it.day == today }) Text("No journal entry today.")
                            if (bd.isEmpty() && bills.isEmpty() && tasks.isEmpty() && wars.isEmpty() && untracked.isEmpty()) Text("Nothing urgent.")
                            val (f, t) = LifeLogic.period("MONTH", LocalDate.now())
                            if (items.any { it.kind == LifeKind.WALLET }) Text("This month: spent ${LifeLogic.money(LifeLogic.spent(tx, null, f, t))}, income ${LifeLogic.money(LifeLogic.income(tx, f, t))}")
                        }
                    }
                }
                items(modules, key = { it.route }) { m ->
                    LifeRow(m.label, subtitle = m.about, onClick = { nav.navigate(m.route) }, leading = { Icon(m.icon, null) })
                }
                item {
                    var showDeleted by remember { mutableStateOf(false) }
                    var deleted by remember { mutableStateOf<Pair<List<LifeItem>, List<MoneyTx>>>(emptyList<LifeItem>() to emptyList()) }
                    LaunchedEffect(showDeleted, items.size, tx.size) { if (showDeleted) deleted = life.deletedRecent() }
                    Card(Modifier.fillMaxWidth().padding(16.dp, 0.dp)) { Column(Modifier.padding(16.dp)) {
                        TextButton(onClick = { showDeleted = !showDeleted }) { Text(if (showDeleted) "Hide recently deleted" else "Recently deleted") }
                        if (showDeleted) {
                            if (deleted.first.isEmpty() && deleted.second.isEmpty()) Text("Nothing deleted.")
                            deleted.first.forEach { i -> Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Text((i.title.ifBlank { i.body.take(40) }) + "  (${i.kind})", Modifier.weight(1f)); TextButton(onClick = { vm.run { life.restore(i.id) } }) { Text("Restore") } } }
                            deleted.second.forEach { t -> Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Text("${t.note.ifBlank { "Transaction" }} ${LifeLogic.money(t.amount)}", Modifier.weight(1f)); TextButton(onClick = { vm.run { life.restoreTx(t.id) } }) { Text("Restore") } } }
                        }
                    } }
                }
                item {
                    Card(Modifier.fillMaxWidth().padding(16.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            SectionTitle("Report and export")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { month = month.minusMonths(1) }) { Text("<") }
                                Text("${month.month} ${month.year}".lowercase().replaceFirstChar { it.uppercase() }, Modifier.weight(1f).padding(top = 10.dp))
                                OutlinedButton(onClick = { month = month.plusMonths(1) }) { Text(">") }
                            }
                            Gap(8)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { printReport(context, LifeReport.html(month, items, tx), "Life report ${month.year}-${month.monthValue}") }) { Text("Print or PDF") }
                                OutlinedButton(onClick = { LifeExport.share(context, "life-report-${month.year}-${month.monthValue}.html", LifeReport.html(month, items, tx), "text/html") }) { Text("Share HTML") }
                            }
                            Text("Share HTML, then choose Email or Send to Kindle.", style = MaterialTheme.typography.bodySmall)
                            Gap(8)
                            OutlinedButton(onClick = { LifeExport.shareZip(context, LifeExport.all(items, tx)) }) { Text("Export everything as CSV files (for Google Sheets)") }
                            Gap(8)
                            OutlinedButton(onClick = { vm.assistantOpen.value = true; message = "Ask: \"Analyse my last month: money, habits and mood, and what to change.\"" }) {
                                Icon(Icons.Outlined.AutoAwesome, null); Text("  Analyse with the assistant")
                            }
                            message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                            Gap(12)
                            SectionTitle("Reminders")
                            val prefs = vm.app.prefs
                            var morning by remember { mutableStateOf(prefs.lifeReminderHour) }
                            var evening by remember { mutableStateOf(prefs.lifeEveningHour) }
                            Text("Morning: bills, birthdays, tasks", style = MaterialTheme.typography.bodySmall)
                            Chips(listOf(-1, 7, 8, 9, 10).map { it.toString() to if (it < 0) "Off" else "$it:00" }, morning.toString()) { morning = it.toInt(); prefs.lifeReminderHour = morning; LifeReminderService.schedule(context) }
                            Text("Evening check-in: journal, trackers, war mode", style = MaterialTheme.typography.bodySmall)
                            Chips(listOf(-1, 20, 21, 22).map { it.toString() to if (it < 0) "Off" else "$it:00" }, evening.toString()) { evening = it.toInt(); prefs.lifeEveningHour = evening; LifeReminderService.schedule(context) }
                        }
                    }
                }
            }
        }
    }
}

private fun printReport(context: android.content.Context, html: String, name: String) {
    val web = WebView(context)
    web.webViewClient = object : WebViewClient() {
        override fun onPageFinished(view: WebView, url: String?) {
            val pm = context.getSystemService(android.content.Context.PRINT_SERVICE) as PrintManager
            pm.print(name, view.createPrintDocumentAdapter(name), PrintAttributes.Builder().build())
        }
    }
    web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
}
