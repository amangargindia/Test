package app.focusproject.ui.life

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import app.focusproject.life.LifeExport
import app.focusproject.life.LifeLogic
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.EmptyState
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.OutlinedTextField
import app.focusproject.ui.SectionTitle
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private val tabNames = listOf("Transactions", "Wallets", "Budgets", "Bills", "Debts", "Categories", "Reports")

/** The Money module: wallets, transactions, categories, budgets, bills, debts and reports. */
@Composable
fun MoneyScreen(vm: AppViewModel, nav: NavHostController) {
    val life = vm.app.life
    val items by life.items.collectAsState()
    val tx by life.tx.collectAsState()
    var tab by remember { mutableStateOf(0) }
    var addTx by remember { mutableStateOf<MoneyTx?>(null) }
    var newTx by remember { mutableStateOf(false) }
    var addItem by remember { mutableStateOf<LifeItem?>(null) }
    var newKind by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { life.seedMoney() }
    val context = LocalContext.current
    val wallets = remember(items) { items.filter { it.kind == LifeKind.WALLET } }
    val cats = remember(items) { items.filter { it.kind == LifeKind.CATEGORY } }

    LifeScaffold("Money", nav, actions = {
        IconButton(onClick = { LifeExport.share(context, "money.csv", LifeExport.moneyCsv(items, tx)) }) { Icon(Icons.Outlined.FileDownload, "Export transactions as CSV") }
    }, fab = {
        FloatingActionButton(onClick = {
            when (tab) {
                0 -> newTx = true; 1 -> newKind = LifeKind.WALLET; 2 -> newKind = LifeKind.BUDGET; 3 -> newKind = LifeKind.BILL
                4 -> newKind = LifeKind.DEBT; 5 -> newKind = LifeKind.CATEGORY; else -> newTx = true
            }
        }) { Icon(Icons.Outlined.Add, "Add") }
    }) { pad ->
        Column(Modifier.padding(pad)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Total balance", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(LifeLogic.money(LifeLogic.total(items, tx)), style = MaterialTheme.typography.headlineSmall)
                }
                Text("${wallets.size} wallet${if (wallets.size == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall)
            }
            ScrollableTabRow(tab, edgePadding = 8.dp) { tabNames.forEachIndexed { i, n -> Tab(tab == i, { tab = i }, text = { Text(n) }) } }
            when (tab) {
                0 -> TransactionsTab(items, tx, wallets, cats, onEdit = { addTx = it }, onDay = { nav.navigate("life/day/$it") })
                1 -> WalletsTab(wallets, tx, onEdit = { addItem = it })
                2 -> BudgetsTab(items, tx, onEdit = { addItem = it })
                3 -> BillsTab(vm, items, onEdit = { addItem = it })
                4 -> DebtsTab(vm, items, tx, onEdit = { addItem = it })
                5 -> CategoriesTab(cats, onEdit = { addItem = it }, onNew = { parent -> addItem = LifeItem(kind = LifeKind.CATEGORY, tag = Tx.EXPENSE, ref = parent, title = "") })
                else -> ReportsTab(items, tx)
            }
        }
    }
    if (newTx || addTx != null) TxDialog(vm, addTx, wallets, cats) { newTx = false; addTx = null }
    val editing = addItem ?: newKind?.let { LifeItem(kind = it, title = "", day = if (it == LifeKind.BILL) LifeLogic.today() else null, tag = when (it) { LifeKind.BILL -> "MONTHLY"; LifeKind.BUDGET -> "MONTH"; LifeKind.DEBT -> "OWED"; LifeKind.CATEGORY -> Tx.EXPENSE; else -> "" }) }
    if (editing != null) MoneyItemDialog(vm, editing, wallets, cats, isNew = addItem == null || addItem?.title.isNullOrBlank() && addItem?.kind == LifeKind.CATEGORY) { addItem = null; newKind = null }
}

// ---------------------------------------------------------------------------------------------------------------- transactions

@Composable
private fun TransactionsTab(items: List<LifeItem>, tx: List<MoneyTx>, wallets: List<LifeItem>, cats: List<LifeItem>, onEdit: (MoneyTx) -> Unit, onDay: (Long) -> Unit) {
    var anchor by remember { mutableStateOf(LocalDate.now().withDayOfMonth(1)) }
    var query by remember { mutableStateOf("") }
    var walletFilter by remember { mutableStateOf<String?>(null) }
    var catFilter by remember { mutableStateOf<String?>(null) }
    val (from, to) = LifeLogic.period("MONTH", anchor)
    val catMap = remember(cats) { cats.associateBy { it.id } }
    val walletMap = remember(wallets) { wallets.associateBy { it.id } }
    val shown = remember(tx, from, to, query, walletFilter, catFilter, catMap) {
        tx.filter { it.day in from..to && (walletFilter == null || it.walletId == walletFilter || it.toWalletId == walletFilter) &&
            (catFilter == null || it.categoryId in LifeLogic.childrenOf(cats, catFilter!!)) &&
            (query.isBlank() || listOf(it.note, it.person, it.eventTag, LifeLogic.categoryPath(catMap, it.categoryId)).any { s -> s.contains(query, true) } || it.amount.toString().contains(query)) }
    }
    LazyColumn(Modifier.fillMaxWidth()) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
                IconButton(onClick = { anchor = anchor.minusMonths(1) }) { Icon(Icons.Outlined.ChevronLeft, "Previous month") }
                Text("${anchor.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${anchor.year}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = { anchor = anchor.plusMonths(1) }) { Icon(Icons.Outlined.ChevronRight, "Next month") }
            }
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column { Text("Income", style = MaterialTheme.typography.labelSmall); Text(LifeLogic.money(shown.filter { it.kind == Tx.INCOME && !it.excluded }.sumOf { it.amount }), color = MaterialTheme.colorScheme.primary) }
                Column { Text("Expense", style = MaterialTheme.typography.labelSmall); Text(LifeLogic.money(shown.filter { it.kind == Tx.EXPENSE && !it.excluded }.sumOf { it.amount }), color = MaterialTheme.colorScheme.error) }
                Column { Text("Net", style = MaterialTheme.typography.labelSmall); Text(LifeLogic.money(shown.filter { it.kind == Tx.INCOME && !it.excluded }.sumOf { it.amount } - shown.filter { it.kind == Tx.EXPENSE && !it.excluded }.sumOf { it.amount })) }
            }
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), singleLine = true, label = { Text("Search note, person, category, event") })
            Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) { PickItem("Wallet", wallets, walletFilter, { walletFilter = it }, none = "all") }
                Box(Modifier.weight(1f)) { PickItem("Category", cats.filter { it.ref == null }, catFilter, { catFilter = it }, none = "all") }
            }
        }
        if (shown.isEmpty()) item { Hint("No transactions this month. Tap + to add one, or tell the assistant: \"spent 450 on dinner\".") }
        val byDay = shown.groupBy { it.day }.toSortedMap(compareByDescending { it })
        byDay.forEach { (day, list) ->
            item(key = "d$day") { Text(LifeLogic.dayLabel(day) + "   " + LifeLogic.money(list.sumOf { if (it.kind == Tx.INCOME) it.amount else if (it.kind == Tx.EXPENSE) -it.amount else 0.0 }),
                Modifier.clickable { onDay(day) }.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
            items(list, key = { it.id }) { t ->
                val sub = listOfNotNull(walletMap[t.walletId]?.title?.let { w -> if (t.kind == Tx.TRANSFER) "$w to ${walletMap[t.toWalletId]?.title ?: "?"}" else w },
                    t.note.takeIf { it.isNotBlank() }, t.person.takeIf { it.isNotBlank() }, t.eventTag.takeIf { it.isNotBlank() }?.let { "#$it" }).joinToString("  ·  ")
                LifeRow(title = if (t.kind == Tx.TRANSFER) "Transfer" else LifeLogic.categoryPath(catMap, t.categoryId).ifBlank { "Uncategorised" }, subtitle = sub + if (t.excluded) "  ·  not in reports" else "",
                    trailing = (if (t.kind == Tx.EXPENSE) "-" else if (t.kind == Tx.INCOME) "+" else "") + LifeLogic.money(t.amount), onClick = { onEdit(t) })
            }
        }
        item { Gap(80) }
    }
}

@Composable
internal fun TxDialog(vm: AppViewModel, existing: MoneyTx?, wallets: List<LifeItem>, cats: List<LifeItem>, defaultDay: Long? = null, onDone: () -> Unit) {
    val life = vm.app.life
    var kind by remember { mutableStateOf(existing?.kind ?: Tx.EXPENSE) }
    var amount by remember { mutableStateOf(existing?.amount?.let { LifeLogic.money(it).replace(",", "") } ?: "") }
    var wallet by remember { mutableStateOf(existing?.walletId ?: wallets.firstOrNull()?.id) }
    var toWallet by remember { mutableStateOf(existing?.toWalletId) }
    var cat by remember { mutableStateOf(existing?.categoryId) }
    var day by remember { mutableStateOf(existing?.day ?: defaultDay ?: LifeLogic.today()) }
    var excluded by remember { mutableStateOf(existing?.excluded ?: false) }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var person by remember { mutableStateOf(existing?.person ?: "") }
    var event by remember { mutableStateOf(existing?.eventTag ?: "") }
    val catMap = remember(cats) { cats.associateBy { it.id } }
    val type = if (kind == Tx.INCOME) Tx.INCOME else Tx.EXPENSE
    val amt = LifeLogic.parseAmount(amount)
    FormDialog(if (existing == null) "New transaction" else "Edit transaction", canSave = amt != null && amt > 0 && wallet != null && (kind != Tx.TRANSFER || (toWallet != null && toWallet != wallet)),
        onDismiss = onDone,
        extra = { if (existing != null) TextButton(onClick = { vm.run { life.deleteTx(existing.id) }; onDone() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        onSave = {
            vm.run { life.putTx((existing ?: MoneyTx(kind = kind, walletId = wallet!!, amount = amt!!, day = day)).copy(kind = kind, walletId = wallet!!, toWalletId = if (kind == Tx.TRANSFER) toWallet else null,
                categoryId = if (kind == Tx.TRANSFER) null else cat, amount = amt!!, day = day, note = note.trim(), person = person.trim(), eventTag = event.trim().removePrefix("#"), excluded = excluded)) }
            onDone()
        }) {
        Chips(listOf(Tx.EXPENSE to "Expense", Tx.INCOME to "Income", Tx.TRANSFER to "Transfer"), kind) { kind = it; cat = null }
        if (existing == null && kind != Tx.TRANSFER) {
            // Quick fill from what you entered most before.
            val recent = remember(kind) { life.tx.value.filter { it.kind == kind && it.note.isNotBlank() }.groupBy { it.note.trim().lowercase() }.entries.sortedByDescending { it.value.size }.take(6).map { it.value.first() } }
            if (recent.isNotEmpty()) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                recent.forEach { r -> androidx.compose.material3.AssistChip(onClick = { note = r.note; cat = r.categoryId; wallet = r.walletId; amount = LifeLogic.money(r.amount).replace(",", ""); person = r.person }, label = { Text(r.note.take(18)) }) }
            }
        }
        AmountField(amount, { amount = it })
        PickItem(if (kind == Tx.TRANSFER) "From wallet" else "Wallet", wallets, wallet, { wallet = it })
        if (kind == Tx.TRANSFER) PickItem("To wallet", wallets.filter { it.id != wallet }, toWallet, { toWallet = it })
        else PickItem("Category", cats.filter { it.tag == type }.sortedBy { LifeLogic.categoryPath(catMap, it.id) }, cat, { cat = it }, none = "none", name = { LifeLogic.categoryPath(catMap, it.id) })
        DayButton(day, { day = it })
        Field(note, { note = it }, "Note", singleLine = false)
        Field(person, { person = it }, "Person involved")
        Field(event, { event = it }, "Event or trip (to see what it cost in total)")
        Chips(listOf("in" to "Counts in reports", "out" to "Leave out of reports"), if (excluded) "out" else "in") { excluded = it == "out" }
        if (existing != null) TextButton(onClick = { vm.run { life.putTx(existing.copy(id = app.focusproject.data.newId(), day = LifeLogic.today(), createdAt = System.currentTimeMillis())) }; onDone() }) { Text("Duplicate to today") }
    }
}

// ---------------------------------------------------------------------------------------------------------------- wallets

@Composable
private fun WalletsTab(wallets: List<LifeItem>, tx: List<MoneyTx>, onEdit: (LifeItem) -> Unit) {
    LazyColumn {
        if (wallets.isEmpty()) item { Hint("No wallets yet.") }
        items(wallets, key = { it.id }) { w ->
            LifeRow(w.title, subtitle = listOf(w.extra, if (w.flag) "not in the total" else "").filter { it.isNotBlank() }.joinToString("  ·  "),
                trailing = LifeLogic.money(LifeLogic.balance(w, tx)), onClick = { onEdit(w) })
        }
        item { Hint("Opening balance is the money in the wallet before the first transaction here. Tap a wallet to edit, hide it from the total or delete it.") }
    }
}

// ---------------------------------------------------------------------------------------------------------------- budgets

@Composable
private fun BudgetsTab(items: List<LifeItem>, tx: List<MoneyTx>, onEdit: (LifeItem) -> Unit) {
    val budgets = items.filter { it.kind == LifeKind.BUDGET }
    val cats = items.filter { it.kind == LifeKind.CATEGORY }
    val today = LocalDate.now()
    LazyColumn(Modifier.padding(horizontal = 16.dp)) {
        if (budgets.isEmpty()) item { Hint("No budgets. A budget is a limit for a category, or overall, for a week or a month.") }
        items(budgets, key = { it.id }) { b ->
            val (from, to) = LifeLogic.period(b.tag, today)
            val spent = LifeLogic.spent(tx, b.ref?.let { LifeLogic.childrenOf(cats, it) }, from, to)
            val frac = if (b.amount > 0) (spent / b.amount).toFloat() else 0f
            val color = when { frac >= 1f -> MaterialTheme.colorScheme.error; frac >= 0.8f -> Color(0xFFF4B400); else -> MaterialTheme.colorScheme.primary }
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { onEdit(b) }) {
                Column(Modifier.padding(16.dp)) {
                    Row { Text(b.title.ifBlank { "Overall" }, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text(if (b.tag == "WEEK") "this week" else "this month", style = MaterialTheme.typography.labelMedium) }
                    Gap(8)
                    Bar(frac.coerceIn(0f, 1f), color)
                    Gap(6)
                    Text("${LifeLogic.money(spent)} of ${LifeLogic.money(b.amount)}  ·  " + if (spent > b.amount) "${LifeLogic.money(spent - b.amount)} over" else "${LifeLogic.money(b.amount - spent)} left", style = MaterialTheme.typography.bodyMedium)
                    if (frac in 0.8f..1f) Text("Close to the limit", color = color, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
fun Bar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(10.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(5.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().clip(androidx.compose.foundation.shape.RoundedCornerShape(5.dp)).background(color))
    }
}

// ---------------------------------------------------------------------------------------------------------------- bills

@Composable
private fun BillsTab(vm: AppViewModel, items: List<LifeItem>, onEdit: (LifeItem) -> Unit) {
    val bills = items.filter { it.kind == LifeKind.BILL && it.tag != "DONE" }.sortedBy { it.day ?: Long.MAX_VALUE }
    val life = vm.app.life
    LazyColumn {
        if (bills.isEmpty()) item { Hint("No bills. Add rent, subscriptions, salary: they repeat on their own and remind you when due.") }
        items(bills, key = { it.id }) { b ->
            val late = (b.day ?: Long.MAX_VALUE) < LifeLogic.today()
            LifeRow(b.title, subtitle = "${if (b.flag) "Income" else "Bill"}  ·  ${LifeLogic.dayLabel(b.day)}" + if (b.tag != "NONE") "  ·  ${b.tag.lowercase()}" else "", trailing = LifeLogic.money(b.amount),
                onClick = { onEdit(b) },
                leading = { TextButton(onClick = { vm.run { life.payBill(b) } }) { Text(if (b.flag) "Received" else "Paid", color = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) } })
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------- debts

@Composable
private fun DebtsTab(vm: AppViewModel, items: List<LifeItem>, tx: List<MoneyTx>, onEdit: (LifeItem) -> Unit) {
    val debts = items.filter { it.kind == LifeKind.DEBT }.sortedBy { it.flag }
    var repay by remember { mutableStateOf<LifeItem?>(null) }
    val wallets = items.filter { it.kind == LifeKind.WALLET }
    val owe = debts.filter { it.tag == "OWE" && !it.flag }.sumOf { LifeLogic.debtOpen(it, tx) }
    val owed = debts.filter { it.tag == "OWED" && !it.flag }.sumOf { LifeLogic.debtOpen(it, tx) }
    LazyColumn {
        item { Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column { Text("You owe", style = MaterialTheme.typography.labelSmall); Text(LifeLogic.money(owe), color = MaterialTheme.colorScheme.error) }
            Column { Text("Owed to you", style = MaterialTheme.typography.labelSmall); Text(LifeLogic.money(owed), color = MaterialTheme.colorScheme.primary) }
        } }
        if (debts.isEmpty()) item { Hint("No debts or loans. Add money you owe or are owed, per person, and log repayments against it.") }
        items(debts, key = { it.id }) { d ->
            val open = LifeLogic.debtOpen(d, tx)
            LifeRow(d.title, subtitle = (if (d.tag == "OWE") "You owe" else "Owes you") + "  ·  total ${LifeLogic.money(d.amount)}" + if (d.flag) "  ·  settled" else "", trailing = if (d.flag) "" else LifeLogic.money(open),
                onClick = { onEdit(d) }, leading = if (!d.flag) ({ TextButton(onClick = { repay = d }) { Text("Repay") } }) else null)
        }
    }
    repay?.let { d ->
        var amount by remember { mutableStateOf("") }
        var wallet by remember { mutableStateOf(wallets.firstOrNull()?.id) }
        val amt = LifeLogic.parseAmount(amount)
        FormDialog("Repayment: ${d.title}", canSave = amt != null && amt > 0 && wallet != null, onDismiss = { repay = null }, onSave = {
            vm.run {
                val life = vm.app.life
                life.putTx(MoneyTx(kind = if (d.tag == "OWE") Tx.EXPENSE else Tx.INCOME, walletId = wallet!!, amount = amt!!, day = LifeLogic.today(), note = "Repayment ${d.title}", person = d.title, debtId = d.id))
                if (LifeLogic.debtOpen(d, life.tx.value) - amt <= 0.005) life.put(d.copy(flag = true))
            }
            repay = null
        }) {
            Text("Still open: ${LifeLogic.money(LifeLogic.debtOpen(d, tx))}")
            AmountField(amount, { amount = it })
            PickItem("Wallet", wallets, wallet, { wallet = it })
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------- categories

@Composable
private fun CategoriesTab(cats: List<LifeItem>, onEdit: (LifeItem) -> Unit, onNew: (String?) -> Unit) {
    LazyColumn {
        listOf(Tx.EXPENSE to "Expense categories", Tx.INCOME to "Income categories").forEach { (type, title) ->
            item(key = type) { SectionTitle(title, Modifier.padding(start = 16.dp, top = 8.dp)) }
            cats.filter { it.tag == type && it.ref == null }.forEach { p ->
                item(key = p.id) { LifeRow(p.title, trailing = "+ sub", onClick = { onEdit(p) }, leading = null,
                    onLongClick = { onNew(p.id) }) }
                items(cats.filter { it.ref == p.id }, key = { it.id }) { c -> LifeRow("    " + c.title, onClick = { onEdit(c) }) }
            }
        }
        item { Hint("Tap a category to rename or delete it. Long-press a main category to add a subcategory. The + button adds a main category.") }
    }
}

// ---------------------------------------------------------------------------------------------------------------- reports

@Composable
private fun ReportsTab(items: List<LifeItem>, tx: List<MoneyTx>) {
    var anchor by remember { mutableStateOf(LocalDate.now()) }
    var kind by remember { mutableStateOf("MONTH") }
    var drill by remember { mutableStateOf<String?>(null) }
    val cats = remember(items) { items.filter { it.kind == LifeKind.CATEGORY } }
    val catMap = remember(cats) { cats.associateBy { it.id } }
    val (from, to) = LifeLogic.period(kind, anchor)
    val inRange = tx.filter { it.day in from..to }
    val spent = inRange.filter { it.kind == Tx.EXPENSE && !it.excluded }
    val income = LifeLogic.income(tx, from, to)
    val total = spent.sumOf { it.amount }
    val shift = { n: Long -> anchor = when (kind) { "WEEK" -> anchor.plusWeeks(n); "YEAR" -> anchor.plusYears(n); else -> anchor.plusMonths(n) } }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
        Chips(listOf("WEEK" to "Week", "MONTH" to "Month", "YEAR" to "Year"), kind) { kind = it; drill = null }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { shift(-1) }) { Icon(Icons.Outlined.ChevronLeft, "Previous") }
            Text("${LifeLogic.dayLabel(from)} to ${LifeLogic.dayLabel(to)}", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            IconButton(onClick = { shift(1) }) { Icon(Icons.Outlined.ChevronRight, "Next") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column { Text("Income", style = MaterialTheme.typography.labelSmall); Text(LifeLogic.money(income), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium) }
            Column { Text("Spent", style = MaterialTheme.typography.labelSmall); Text(LifeLogic.money(total), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleMedium) }
            Column { Text("Net", style = MaterialTheme.typography.labelSmall); Text(LifeLogic.money(income - total), style = MaterialTheme.typography.titleMedium) }
        }
        val before = items.filter { it.kind == LifeKind.WALLET && !it.flag }.sumOf { it.amount } + tx.filter { it.day < from }.sumOf { if (it.kind == Tx.INCOME) it.amount else if (it.kind == Tx.EXPENSE) -it.amount else 0.0 }
        Text("Opening balance ${LifeLogic.money(before)}  ·  closing ${LifeLogic.money(before + income - total)}", style = MaterialTheme.typography.bodySmall)
        Gap(12)
        SectionTitle(if (drill == null) "Spending by category" else "Inside ${catMap[drill]?.title}")
        if (drill != null) TextButton(onClick = { drill = null }) { Text("Back to all") }
        val groups = if (drill == null) spent.groupBy { catMap[it.categoryId]?.let { c -> c.ref ?: c.id } ?: "none" }
            else spent.filter { catMap[it.categoryId]?.ref == drill || it.categoryId == drill }.groupBy { it.categoryId ?: "none" }
        groups.map { it.key to it.value.sumOf { t -> t.amount } }.sortedByDescending { it.second }.forEach { (id, v) ->
            Column(Modifier.fillMaxWidth().clickable(enabled = drill == null && id != "none") { drill = id }.padding(vertical = 6.dp)) {
                Row { Text(catMap[id]?.title ?: "Uncategorised", Modifier.weight(1f)); Text(LifeLogic.money(v)) }
                Bar(if (total > 0) (v / total).toFloat() else 0f, MaterialTheme.colorScheme.primary)
            }
        }
        if (groups.isEmpty()) Hint("Nothing spent in this period.") else Pie(groups.map { (catMap[it.key]?.title ?: "Uncategorised") to it.value.sumOf { t -> t.amount } }.sortedByDescending { it.second })
        if (kind != "YEAR") {
            Gap(8); SectionTitle("Spending per day")
            val perDay = (from..to).associateWith { d -> spent.filter { it.day == d }.sumOf { it.amount } }
            val peak = perDay.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
            Row(Modifier.fillMaxWidth().height(80.dp), verticalAlignment = Alignment.Bottom) {
                perDay.forEach { (_, v) -> Box(Modifier.weight(1f).padding(horizontal = 0.5.dp).fillMaxHeight((v / peak).toFloat().coerceIn(0.02f, 1f)).background(if (v > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.surfaceVariant)) }
            }
            val days = perDay.values.count { it > 0 }
            Text("Average per day ${LifeLogic.money(total / perDay.size.coerceAtLeast(1))}  ·  busiest day ${LifeLogic.money(perDay.values.maxOrNull() ?: 0.0)}  ·  $days spending days", style = MaterialTheme.typography.bodySmall)
        }
        Gap(12)
        SectionTitle("Last 6 months")
        val months = (5 downTo 0).map { LocalDate.now().withDayOfMonth(1).minusMonths(it.toLong()) }
        val maxV = months.maxOf { m -> val (f, t) = LifeLogic.period("MONTH", m); maxOf(LifeLogic.spent(tx, null, f, t), LifeLogic.income(tx, f, t)) }.coerceAtLeast(1.0)
        months.forEach { m ->
            val (f, t) = LifeLogic.period("MONTH", m)
            Column(Modifier.padding(vertical = 4.dp)) {
                Text(m.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()) + " ${m.year}", style = MaterialTheme.typography.labelMedium)
                Bar((LifeLogic.income(tx, f, t) / maxV).toFloat(), MaterialTheme.colorScheme.primary)
                Box(Modifier.height(3.dp))
                Bar((LifeLogic.spent(tx, null, f, t) / maxV).toFloat(), MaterialTheme.colorScheme.error)
            }
        }
        Text("Green: income. Red: spent.", style = MaterialTheme.typography.bodySmall)
        Gap(12)
        SectionTitle("Events and trips")
        val events = tx.filter { it.eventTag.isNotBlank() && it.kind == Tx.EXPENSE }.groupBy { it.eventTag }.map { it.key to it.value.sumOf { t -> t.amount } }.sortedByDescending { it.second }
        if (events.isEmpty()) Hint("Tag a transaction with an event (a trip, a wedding) to see its total cost here.")
        events.forEach { (e, v) -> Row(Modifier.padding(vertical = 2.dp)) { Text("#$e", Modifier.weight(1f)); Text(LifeLogic.money(v)) } }
        Gap(80)
    }
}

// ---------------------------------------------------------------------------------------------------------------- dialogs for wallets, budgets, bills, debts, categories

@Composable
private fun MoneyItemDialog(vm: AppViewModel, item: LifeItem, wallets: List<LifeItem>, cats: List<LifeItem>, isNew: Boolean, onDone: () -> Unit) {
    val life = vm.app.life
    var title by remember { mutableStateOf(item.title) }
    var amount by remember { mutableStateOf(if (item.amount != 0.0) LifeLogic.money(item.amount).replace(",", "") else "") }
    var tag by remember { mutableStateOf(item.tag) }
    var day by remember { mutableStateOf(item.day ?: LifeLogic.today()) }
    var ref by remember { mutableStateOf(item.ref) }
    var flag by remember { mutableStateOf(item.flag) }
    var extra by remember { mutableStateOf(item.extra) }
    var body by remember { mutableStateOf(item.body) }
    val amt = LifeLogic.parseAmount(amount)
    val exists = vm.app.life.items.value.any { it.id == item.id }
    val name = when (item.kind) { LifeKind.WALLET -> "wallet"; LifeKind.BUDGET -> "budget"; LifeKind.BILL -> "bill"; LifeKind.DEBT -> "debt or loan"; else -> "category" }
    val canSave = when (item.kind) { LifeKind.BUDGET -> amt != null && amt > 0; LifeKind.WALLET -> title.isNotBlank(); else -> title.isNotBlank() && (item.kind == LifeKind.CATEGORY || (amt != null && amt > 0)) }
    FormDialog((if (exists) "Edit " else "New ") + name, canSave = canSave, onDismiss = onDone,
        extra = { if (exists) TextButton(onClick = { vm.run { life.delete(item.id) }; onDone() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        onSave = {
            vm.run {
                life.put(item.copy(title = if (item.kind == LifeKind.BUDGET) (cats.firstOrNull { it.id == ref }?.title ?: "Overall") else title.trim(), amount = amt ?: 0.0, tag = tag, day = if (item.kind == LifeKind.BILL || item.kind == LifeKind.DEBT) day else item.day,
                    ref = ref, flag = flag, extra = extra.trim(), body = body.trim()))
            }
            onDone()
        }) {
        when (item.kind) {
            LifeKind.WALLET -> {
                Field(title, { title = it }, "Name (cash, bank, card, savings)")
                AmountField(amount, { amount = it }, "Opening balance")
                Field(extra, { extra = it }, "Currency (for example INR)")
                Chips(listOf("in" to "Counts in the total", "out" to "Left out of the total"), if (flag) "out" else "in") { flag = it == "out" }
            }
            LifeKind.BUDGET -> {
                PickItem("Category", cats.filter { it.tag == Tx.EXPENSE && it.ref == null }, ref, { ref = it }, none = "Overall")
                AmountField(amount, { amount = it }, "Limit")
                Chips(listOf("WEEK" to "Week", "MONTH" to "Month"), tag) { tag = it }
            }
            LifeKind.BILL -> {
                Field(title, { title = it }, "Name (rent, phone, salary)")
                AmountField(amount, { amount = it })
                DayButton(day, { day = it }, "Next due")
                Chips(listOf("NONE" to "Once", "WEEKLY" to "Weekly", "MONTHLY" to "Monthly", "YEARLY" to "Yearly"), tag) { tag = it }
                Chips(listOf("out" to "Bill", "in" to "Income"), if (flag) "in" else "out") { flag = it == "in" }
                PickItem("Wallet", wallets, ref, { ref = it }, none = "first wallet")
                PickItem("Category", cats.filter { it.tag == if (flag) Tx.INCOME else Tx.EXPENSE }, extra.ifBlank { null }, { extra = it ?: "" }, none = "none")
            }
            LifeKind.DEBT -> {
                Field(title, { title = it }, "Person")
                AmountField(amount, { amount = it }, "Total amount")
                Chips(listOf("OWED" to "They owe me", "OWE" to "I owe them"), tag) { tag = it }
                DayButton(day, { day = it })
                Field(body, { body = it }, "Note", singleLine = false)
                if (exists) Chips(listOf("open" to "Open", "done" to "Settled"), if (flag) "done" else "open") { flag = it == "done" }
            }
            else -> {
                Field(title, { title = it }, if (item.ref != null) "Subcategory name" else "Category name")
                if (item.ref == null && !exists) Chips(listOf(Tx.EXPENSE to "Expense", Tx.INCOME to "Income"), tag) { tag = it }
            }
        }
    }
}


private val pieColors = listOf(0xFF039BE5, 0xFFE67C73, 0xFF33B679, 0xFFF6BF26, 0xFF8E24AA, 0xFF3F51B5, 0xFFF4511E, 0xFF0B8043, 0xFF7986CB, 0xFF616161).map { Color(it) }

/** A donut of the biggest parts; the rest are grouped as Other. */
@Composable
fun Pie(parts: List<Pair<String, Double>>) {
    val total = parts.sumOf { it.second }.takeIf { it > 0 } ?: return
    val shown = parts.take(7) + (parts.drop(7).sumOf { it.second }.takeIf { it > 0 }?.let { listOf("Other" to it) } ?: emptyList())
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.Canvas(Modifier.height(120.dp).width(120.dp)) {
            var start = -90f
            shown.forEachIndexed { i, (_, v) ->
                val sweep = (v / total * 360).toFloat()
                drawArc(pieColors[i % pieColors.size], start, sweep, false, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 28.dp.toPx()))
                start += sweep
            }
        }
        Column(Modifier.padding(start = 12.dp)) {
            shown.forEachIndexed { i, (n, v) -> Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(10.dp).height(10.dp).background(pieColors[i % pieColors.size]))
                Text("  $n  ${(v / total * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
            } }
        }
    }
}
