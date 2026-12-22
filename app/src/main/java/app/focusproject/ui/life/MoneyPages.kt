package app.focusproject.ui.life

import app.focusproject.ui.FollowToday
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import app.focusproject.life.LifeExport
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifeText
import app.focusproject.life.MoneyLook
import app.focusproject.life.MoneyMath
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.Gap
import app.focusproject.ui.MarkdownView
import app.focusproject.ui.Sheet
import app.focusproject.ui.appear
import app.focusproject.ui.calendar.DayPicker
import app.focusproject.ui.counted
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/** A page of Money that stands on its own: its list, and a plus that adds to it. */
@Composable
internal fun MoneyPage(vm: AppViewModel, nav: NavHostController, page: String) {
    val m = rememberMoney(vm); val context = LocalContext.current
    var edit by rememberOpen(); var tx by rememberOpenTx()
    val fresh = when (page) {
        "Wallets" -> LifeItem(kind = LifeKind.WALLET, title = "", extra = m.wallets.firstOrNull()?.extra ?: "INR"); "Budgets" -> LifeItem(kind = LifeKind.BUDGET, title = "", tag = "MONTH")
        "Bills" -> LifeItem(kind = LifeKind.BILL, title = "", tag = "MONTHLY", day = LifeLogic.today()); "Subscriptions" -> LifeItem(kind = LifeKind.SUBSCRIPTION, title = "", tag = "MONTHLY", day = LifeLogic.today())
        "Debts" -> LifeItem(kind = LifeKind.DEBT, title = "", tag = "OWED", day = LifeLogic.today()); "Categories" -> LifeItem(kind = LifeKind.CATEGORY, title = "", tag = Tx.EXPENSE); else -> null
    }
    LifeScaffold(if (page == "Debts") "Debts and loans" else page, nav, actions = { if (page == "Reports") IconButton(onClick = { LifeExport.share(context, "money.csv", LifeExport.moneyCsv(m.items, m.tx)) }) { Icon(Icons.Outlined.FileDownload, "Export transactions as CSV") } },
        fab = { fresh?.let { f -> FloatingActionButton(onClick = { edit = f.copy(id = app.focusproject.data.newId()) }, containerColor = LifeArea.MONEY.color, contentColor = Color.White) { Icon(Icons.Outlined.Add, "Add") } } }) { pad ->
        Box(Modifier.padding(pad)) { when (page) {
            "Wallets" -> WalletsPage(vm, m) { edit = it }
            "Budgets" -> BudgetsPage(m, { edit = fresh }) { edit = it }
            "Bills" -> BillsPage(vm, m) { edit = it }
            "Subscriptions" -> SubscriptionsPage(vm, m) { edit = it }
            "Debts" -> DebtsPage(vm, nav, m) { edit = it }
            "Categories" -> CategoriesPage(m) { edit = it }
            else -> ReportsPage(vm, nav, m) { tx = it }
        } }
    }
    edit?.let { e -> MoneyItemDialog(vm, e, m, m.items.none { it.id == e.id }, { t -> tx = t }) { edit = null } }
    tx?.let { t -> TxDialog(vm, t, m.wallets, m.cats) { tx = null } }
}

@Composable private fun Page(content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) = LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp), content = content)
@Composable private fun Head(text: String, end: String = "") = Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 2.dp)) { Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant); if (end.isNotBlank()) Text(end, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }

/** Two or three numbers side by side on a card. */
@Composable
private fun Numbers(vararg n: Pair<String, String>, modifier: Modifier = Modifier) = MoneyCard(null, modifier) { Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) { n.forEach { (v, name) ->
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Text(v, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1); Text(name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) }
} } }

// ---------------------------------------------------------------------------------------------------------------- wallets

@Composable
private fun WalletsPage(vm: AppViewModel, m: MoneyData, onEdit: (LifeItem) -> Unit) {
    var fix by rememberOpen(); val (from, to) = LifeLogic.period("MONTH", LocalDate.now())
    Page {
        item(key = "total") { Numbers(cash(m.total) to "in all wallets that count") }
        items(m.wallets, key = { it.id }) { w ->
            val c = walletColor(w); val own = m.tx.filter { it.day in from..to && (it.walletId == w.id || it.toWalletId == w.id) }
            val inn = own.sumOf { if (it.toWalletId == w.id && it.kind == Tx.TRANSFER || it.walletId == w.id && it.kind == Tx.INCOME) it.amount else 0.0 }; val out = own.sumOf { if (it.walletId == w.id && it.kind != Tx.INCOME) it.amount else 0.0 }
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp).clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(listOf(lerp(c, Color.Black, 0.42f), lerp(c, Color.Black, 0.18f)))).clickable { onEdit(w) }.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(walletIcon(w), null, tint = Color.White); Text(w.title, Modifier.weight(1f).padding(start = 10.dp), style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1)
                    Text(listOf(MoneyLook.wallets.firstOrNull { it.first == MoneyLook.walletKind(w) }?.second.orEmpty(), if (w.flag) "not in the total" else "").filter { it.isNotBlank() }.joinToString(", "), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
                }
                Text(cash(counted(m.balances[w.id] ?: 0.0)), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically) { Text("This month in ${cash(inn)}, out ${cash(out)}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.9f)); TextButton(onClick = { fix = w }) { Text("Correct", color = Color.White) } }
            }
        }
        item { Hint("\"Correct\" sets a wallet to what is really in it. Moving money between two wallets is a transaction of the kind Transfer.") }
    }
    fix?.let { w ->
        var v by remember { mutableStateOf("") }; val n = LifeLogic.parseAmount(v)
        FormDialog("What is in ${w.title} now?", canSave = n != null, onDismiss = { fix = null }, onSave = { vm.run { vm.app.life.adjustWallet(w, n!!) }; fix = null }) {
            Text("The app thinks ${LifeLogic.cash(m.balances[w.id] ?: 0.0)}. The difference is written down as a correction, which no report counts.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            AmountField(v, { v = it }, "Real balance")
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------- budgets

@Composable
private fun BudgetsPage(m: MoneyData, onNew: () -> Unit, onEdit: (LifeItem) -> Unit) {
    val whole = remember(m) { MoneyMath.whole(m.budgets) }
    Page {
        if (whole == null) { item { Empty(Icons.Outlined.Savings, "No budget yet", "A budget is a limit for one category, or for everything, for a week or a month. You see what is left each day, and are told when it runs out faster than the month.", LifeArea.MONEY.color, "Set a budget", onNew) }; return@Page }
        item(key = "whole") { MoneyCard(whole.name, Modifier.appear(0)) { BudgetArc(whole); Text("${cash(whole.spent)} of ${cash(whole.limit)}", Modifier.fillMaxWidth().padding(top = 6.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        item(key = "each") { MoneyCard(null, Modifier.appear(1)) { m.budgets.forEachIndexed { i, b ->
            if (i > 0) CardLine()
            Column(Modifier.fillMaxWidth().clickable { onEdit(b.item) }.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (b.item.ref == null) AreaDot(Icons.Outlined.DoneAll, LifeArea.MONEY.color, 40) else CatIcon(m.cat[b.item.ref], m.cat, 40); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) { Text(b.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium); Text((if (b.item.tag == "WEEK") "a week" else "a month") + ", ${b.daysLeft} ${if (b.daysLeft == 1L) "day" else "days"} left", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Column(horizontalAlignment = Alignment.End) { Text(cash(Math.abs(b.left)), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = if (b.left < 0) MaterialTheme.colorScheme.error else Color.Unspecified); Text(if (b.left < 0) "over" else "left", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                Gap(8); BudgetBar(b); Gap(4)
                val head = b.headingFor
                Text(when { b.left < 0 -> "${cash(b.spent)} of ${cash(b.limit)}"; head != null && head > b.limit * 1.05 -> "At this pace it ends at ${cash(head)}. ${cash(b.perDay)} a day keeps it."; else -> "${cash(b.perDay)} a day until it is used up" }, style = MaterialTheme.typography.bodySmall, color = if (b.left >= 0 && head != null && head > b.limit * 1.05) amber else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } } }
        item { Hint("The dark mark on a bar is today. A bar that has passed it is ahead of the calendar.") }
    }
}

// ---------------------------------------------------------------------------------------------------------------- bills and subscriptions

@Composable
private fun BillsPage(vm: AppViewModel, m: MoneyData, onEdit: (LifeItem) -> Unit) {
    val bills = m.items.filter { it.kind == LifeKind.BILL && it.tag != "DONE" }.sortedBy { it.day ?: Long.MAX_VALUE }; val done = m.items.filter { it.kind == LifeKind.BILL && it.tag == "DONE" }.sortedByDescending { it.day }.take(8)
    val today = LifeLogic.today(); val month = LifeLogic.period("MONTH", LocalDate.now()).second
    Page {
        if (bills.isEmpty()) item { Empty(Icons.Outlined.EventRepeat, "No bills yet", "Rent, phone, salary: they come back by themselves, stand in your calendar, and remind you when they are due.", lookColor(0)) }
        else item(key = "sum") { Numbers(cash(bills.filter { !it.flag && (it.day ?: 0) <= month }.sumOf { it.amount }) to "still to pay this month", cash(bills.filter { !it.flag }.sumOf { LifeLogic.monthly(it) }) to "bills a month", modifier = Modifier.appear(0)) }
        listOf("Late" to bills.filter { (it.day ?: today) < today }, "This month" to bills.filter { (it.day ?: today) in today..month }, "Later" to bills.filter { (it.day ?: today) > month }).filter { it.second.isNotEmpty() }.forEach { (n, l) ->
            item(key = n) { Head(n, cash(l.sumOf { if (it.flag) -it.amount else it.amount }.let { Math.abs(it) })); MoneyCard { l.forEachIndexed { i, b -> if (i > 0) CardLine(); DueRow(vm, m, b.copy(day = b.day ?: today)) { onEdit(b) } } } }
        }
        if (done.isNotEmpty()) item(key = "done") { Head("Finished"); MoneyCard { done.forEachIndexed { i, b -> if (i > 0) CardLine(); MoneyRow(b.title, LifeLogic.dayLabel(b.day), cash(b.amount), ink = MaterialTheme.colorScheme.onSurfaceVariant, onClick = { onEdit(b.copy(tag = "NONE")) }) { AreaDot(Icons.Outlined.Check, OTHER_COLOR, 40) } } } }
    }
}

/** What runs on by itself: what it costs a month and a year, when it renews next, and which to question. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubscriptionsPage(vm: AppViewModel, m: MoneyData, onEdit: (LifeItem) -> Unit) {
    val all = m.items.filter { it.kind == LifeKind.SUBSCRIPTION }; val live = all.filter { !it.flag }.sortedBy { it.day ?: Long.MAX_VALUE }; val off = all.filter { it.flag }
    val life = vm.app.life; val today = LifeLogic.today(); val context = LocalContext.current; val month = live.sumOf { LifeLogic.monthly(it) }
    val found = remember(m) { repeating(m.tx, all) }
    Page {
        if (all.isEmpty()) item { Empty(Icons.Outlined.Autorenew, "No subscriptions yet", "Streaming, apps, gym, cloud storage: see what it all costs, and be told before each one renews or a free trial ends.", lookColor(6)) }
        if (live.isNotEmpty()) item(key = "sum") { MoneyCard(null, Modifier.appear(0)) { Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            Row { Column(Modifier.weight(1f)) { Text(cash(counted(month)), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold); Text("a month, ${live.size} subscription${if (live.size == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }; Column(horizontalAlignment = Alignment.End) { Text(cash(month * 12), style = MaterialTheme.typography.titleLarge); Text("a year", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            if (live.size > 1) { Gap(12); val hide = LocalHideMoney.current; PartsBar(topParts(live.map { it.title to LifeLogic.monthly(it) })) { if (hide) "\u2022\u2022\u2022\u2022" else LifeLogic.cash(it) } }
        } } }
        items(live, key = { it.id }) { x ->
            val paid = m.tx.filter { it.billId == x.id }.sumOf { it.amount }; val gap = (x.day ?: today) - today
            MoneyCard {
                MoneyRow(x.title, (if (gap < 0) "was due " else "renews ") + LifeLogic.dayLabel(x.day), cash(x.amount), everyName(x.tag), onClick = { onEdit(x) }) { m.cat[x.extra]?.let { CatIcon(it, m.cat, 42) } ?: AreaDot(Icons.Outlined.Autorenew, lookColor(6), 42) }
                val trial = LifeLogic.trial(x)?.takeIf { it >= today }
                if (trial != null || paid > 0) Text(listOfNotNull(trial?.let { "Free trial until ${LifeLogic.dayWords(it)}" }, paid.takeIf { it > 0 }?.let { "${cash(it)} paid so far" }).joinToString(". "), Modifier.padding(start = 70.dp), style = MaterialTheme.typography.bodySmall, color = if (trial != null) amber else MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(Modifier.padding(start = 58.dp)) {
                    TextButton(onClick = { vm.run { life.payBill(x) } }) { Text("Mark paid") }; TextButton(onClick = { vm.run { life.skipDue(x) } }) { Text("Skip once") }
                    if (x.url.isNotBlank()) TextButton(onClick = { runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(x.url.let { if ("://" in it) it else "https://$it" })).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { vm.toast("The link could not be opened") } }) { Text("Manage") }
                    TextButton(onClick = { vm.run { life.put(x.copy(flag = true)) } }) { Text("Cancelled") }
                }
            }
        }
        // Payments that look like a subscription nobody has written down.
        if (found.isNotEmpty()) item(key = "found") { Head("These payments repeat"); MoneyCard { found.forEachIndexed { i, t -> if (i > 0) CardLine(); MoneyRow(t.note, "The same in each of the last months", cash(t.amount), "add", underInk = MaterialTheme.colorScheme.primary, onClick = { onEdit(LifeItem(kind = LifeKind.SUBSCRIPTION, title = t.note, amount = t.amount, day = LifeLogic.date(t.day).plusMonths(1).toEpochDay(), tag = "MONTHLY", ref = t.walletId, extra = t.categoryId.orEmpty())) }) { TxIcon(t, m.cat, 40) } } } }
        if (off.isNotEmpty()) item(key = "off") { Head("Cancelled, saving ${cash(off.sumOf { LifeLogic.monthly(it) })} a month"); MoneyCard { off.forEachIndexed { i, x -> if (i > 0) CardLine(); MoneyRow(x.title, everyName(x.tag), cash(x.amount), ink = MaterialTheme.colorScheme.onSurfaceVariant, onClick = { onEdit(x) }, trailing = { TextButton(onClick = { vm.run { life.put(x.copy(flag = false)) } }) { Text("Resume") } }) { AreaDot(Icons.Outlined.Block, OTHER_COLOR, 40) } } } }
    }
}

/** The latest of payments with the same note and about the same amount in three months in a row. */
internal fun repeating(tx: List<MoneyTx>, known: List<LifeItem>, today: LocalDate = LocalDate.now()): List<MoneyTx> {
    val months = (0L..3L).map { YearMonth.from(today).minusMonths(it) }
    return tx.filter { it.kind == Tx.EXPENSE && it.billId == null && it.debtId == null && it.note.isNotBlank() && known.none { k -> k.title.equals(it.note.trim(), true) } }.groupBy { it.note.trim().lowercase() }.values.mapNotNull { l ->
        val by = l.groupBy { YearMonth.from(LifeLogic.date(it.day)) }
        val run = months.windowed(3).firstOrNull { w -> w.all { by[it]?.size == 1 } } ?: return@mapNotNull null
        val v = run.map { by.getValue(it).first() }
        if (v.maxOf { it.amount } <= v.minOf { it.amount } * 1.15) v.first() else null
    }
}

private val every = listOf("NONE" to "Once", "WEEKLY" to "Every week", "MONTHLY" to "Every month", "QUARTERLY" to "Every 3 months", "YEARLY" to "Every year")
private fun everyName(tag: String) = every.firstOrNull { it.first == tag }?.second?.lowercase() ?: tag.lowercase()

// ---------------------------------------------------------------------------------------------------------------- debts

@Composable
private fun DebtsPage(vm: AppViewModel, nav: NavHostController, m: MoneyData, onEdit: (LifeItem) -> Unit) {
    val debts = m.items.filter { it.kind == LifeKind.DEBT }; var repay by rememberOpen()
    fun open(tag: String) = debts.filter { it.tag == tag && !it.flag }
    Page {
        if (debts.isEmpty()) item { Empty(Icons.Outlined.Handshake, "Nobody owes anybody", "Write down money you lent or borrowed. Each repayment goes against it, and it stands on the person's page too.", lookColor(7)) }
        else item(key = "sum") { Numbers(cash(open("OWED").sumOf { LifeLogic.debtOpen(it, m.tx) }) to "owed to you", cash(open("OWE").sumOf { LifeLogic.debtOpen(it, m.tx) }) to "you owe", modifier = Modifier.appear(0)) }
        listOf("They owe you" to open("OWED"), "You owe" to open("OWE"), "Settled" to debts.filter { it.flag }).filter { it.second.isNotEmpty() }.forEach { (n, l) -> item(key = n) { Head(n); MoneyCard { l.forEachIndexed { i, d ->
            if (i > 0) CardLine()
            val left = LifeLogic.debtOpen(d, m.tx); val p = m.people.firstOrNull { it.title.equals(d.title.removePrefix("@").trim(), true) }
            Column(Modifier.clickable { onEdit(d) }) {
                MoneyRow(d.title.removePrefix("@"), listOfNotNull(d.day?.let { "since ${LifeLogic.dayWords(it)}" }, LifeText.plain(d.body).lineSequence().firstOrNull { it.isNotBlank() }).joinToString(", "), if (d.flag) cash(d.amount) else cash(left), if (d.flag) "settled" else if (left < d.amount) "of ${cash(d.amount)}" else "", trailing = { if (!d.flag) FilledTonalButton(onClick = { repay = d }, Modifier.padding(start = 10.dp), contentPadding = PaddingValues(horizontal = 14.dp)) { Text("Repay") } }) { if (p != null) Box(Modifier.clip(androidx.compose.foundation.shape.CircleShape).clickable { nav.navigate("life/person/${p.id}") }) { Avatar(p, 42) } else AreaDot(Icons.Outlined.Person, lookColor(7), 42) }
                if (!d.flag && left < d.amount) Bar(((d.amount - left) / d.amount).toFloat().coerceIn(0f, 1f), chartIn, Modifier.padding(start = 70.dp, end = 16.dp, bottom = 12.dp))
            }
        } } } }
    }
    repay?.let { d ->
        val left = LifeLogic.debtOpen(d, m.tx)
        var amount by remember { mutableStateOf(LifeLogic.money(left).replace(",", "")) }; var wallet by remember { mutableStateOf(m.wallets.firstOrNull()?.id) }; var day by remember { mutableStateOf(LifeLogic.today()) }
        val amt = LifeLogic.parseAmount(amount)
        FormDialog(if (d.tag == "OWE") "Pay ${d.title} back" else "${d.title} pays back", canSave = amt != null && amt > 0 && wallet != null, onDismiss = { repay = null }, onSave = {
            val w = wallet!!; val on = day; vm.run { vm.app.life.repay(d, amt!!, w, on) }
            repay = null
        }) {
            Text("${LifeLogic.cash(left)} is still open.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            AmountField(amount, { amount = it }); PickItem(if (d.tag == "OWE") "From wallet" else "Into wallet", m.wallets, wallet, { wallet = it }); DayButton(day, { day = it })
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------- categories

@Composable
private fun CategoriesPage(m: MoneyData, onEdit: (LifeItem) -> Unit) {
    var type by rememberSaveable { mutableStateOf(Tx.EXPENSE) }
    val tops = m.cats.filter { it.tag == type && it.ref == null }
    Column {
        Segments(listOf("Expense", "Income"), if (type == Tx.INCOME) 1 else 0, tint = LifeArea.MONEY.color) { type = if (it == 1) Tx.INCOME else Tx.EXPENSE }
        Page {
            items(tops, key = { it.id }) { p ->
                val inside = m.cats.filter { it.ref == p.id }
                MoneyCard {
                    MoneyRow(p.title, if (inside.isEmpty()) "" else "${inside.size} inside", onClick = { onEdit(p) }, trailing = { IconButton(onClick = { onEdit(LifeItem(kind = LifeKind.CATEGORY, title = "", tag = type, ref = p.id)) }) { Icon(Icons.Outlined.Add, "Add a category inside ${p.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant) } }) { CatIcon(p, m.cat) }
                    inside.forEach { c -> Row(Modifier.fillMaxWidth().clickable { onEdit(c) }.padding(start = 34.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(2.dp).height(44.dp).background(MaterialTheme.colorScheme.outlineVariant)); Spacer(Modifier.width(16.dp)); CatIcon(c, m.cat, 30); Text(c.title, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium)
                    } }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------- reports

@Composable
private fun ReportsPage(vm: AppViewModel, nav: NavHostController, m: MoneyData, onEdit: (MoneyTx) -> Unit) {
    val job = rememberAiJob(vm); var advice by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf("MONTH") }; var anchorDay by rememberSaveable { mutableStateOf(LifeLogic.today()) }; var side by rememberSaveable { mutableStateOf(Tx.EXPENSE) }; var drill by rememberSaveable { mutableStateOf<String?>(null) }
    FollowToday(anchorDay, { it.toEpochDay() }) { anchorDay = it }
    val anchor = LifeLogic.date(anchorDay); val (from, to) = LifeLogic.period(kind, anchor)
    val inRange = remember(m, from, to) { m.tx.filter { it.day in from..to } }; val income = LifeLogic.income(inRange, from, to); val total = LifeLogic.spent(inRange, null, from, to)
    val shift = { n: Long -> anchorDay = when (kind) { "WEEK" -> anchor.plusWeeks(n); "YEAR" -> anchor.plusYears(n); else -> anchor.withDayOfMonth(1).plusMonths(n) }.toEpochDay() }
    val (bf, bt) = LifeLogic.period(kind, when (kind) { "WEEK" -> anchor.minusWeeks(1); "YEAR" -> anchor.minusYears(1); else -> anchor.withDayOfMonth(1).minusMonths(1) })
    Column {
        Segments(listOf("Week", "Month", "Year"), listOf("WEEK", "MONTH", "YEAR").indexOf(kind), tint = LifeArea.MONEY.color) { kind = listOf("WEEK", "MONTH", "YEAR")[it]; drill = null }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { shift(-1) }) { Icon(Icons.Outlined.ChevronLeft, "Previous") }
            Text(when (kind) { "YEAR" -> "${anchor.year}"; "MONTH" -> "${anchor.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault())} ${anchor.year}"; else -> "${LifeLogic.dayLabel(from)} to ${LifeLogic.dayWords(to)}" }, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            IconButton(onClick = { shift(1) }) { Icon(Icons.Outlined.ChevronRight, "Next") }
        }
        Page {
            item(key = "net") { MoneyCard { Column(Modifier.padding(horizontal = 16.dp)) {
                Text(if (income >= total) "Left over" else "Spent more than came in", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(cash(Math.abs(income - total)), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, color = if (income < total) MaterialTheme.colorScheme.error else Color.Unspecified)
                val before = remember(m, from) { m.wallets.filter { !it.flag }.let { live -> val ids = live.map { it.id }.toSet(); live.sumOf { it.amount } + m.tx.filter { it.day < from }.sumOf { t -> (if (t.walletId in ids) (if (t.kind == Tx.INCOME) t.amount else -t.amount) else 0.0) + (if (t.kind == Tx.TRANSFER && t.toWalletId in ids) t.amount else 0.0) } } }
                val moved = remember(m, from, to) { m.wallets.filter { !it.flag }.map { it.id }.toSet().let { ids -> inRange.sumOf { t -> (if (t.walletId in ids) (if (t.kind == Tx.INCOME) t.amount else -t.amount) else 0.0) + (if (t.kind == Tx.TRANSFER && t.toWalletId in ids) t.amount else 0.0) } } }
                Text("Started with ${cash(before)}, ended with ${cash(before + moved)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Gap(14)
                // The last six of these periods, so a number is never alone.
                val periods = (5 downTo 0).map { n -> when (kind) { "WEEK" -> anchor.minusWeeks(n.toLong()); "YEAR" -> anchor.minusYears(n.toLong()); else -> anchor.withDayOfMonth(1).minusMonths(n.toLong()) } }
                val bars = remember(m, kind, anchorDay) { periods.map { p -> val (a, b) = LifeLogic.period(kind, p); Triple(when (kind) { "WEEK" -> LifeLogic.date(a).let { "${it.dayOfMonth} ${it.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())}" }; "YEAR" -> "${p.year}"; else -> p.month.getDisplayName(TextStyle.SHORT_STANDALONE, Locale.getDefault()) }, LifeLogic.income(m.tx, a, b), LifeLogic.spent(m.tx, null, a, b)) } }
                InOutBars(bars, 5) { anchorDay = periods[it].toEpochDay() }
            } } }
            val rows = if (side == Tx.INCOME) inRange.filter { it.kind == Tx.INCOME && !it.excluded }.groupBy { t -> m.cat[t.categoryId]?.let { it.ref ?: it.id } }.map { (id, l) -> Triple(m.cat[id]?.title ?: "Uncategorised", id, l.sumOf { it.amount }) } else LifeLogic.byCategory(m.items, inRange, from, to)
            item(key = "cats") { MoneyCard("By category") {
                Segments(listOf("Expense", "Income"), if (side == Tx.INCOME) 1 else 0, tint = if (side == Tx.INCOME) chartIn else chartOut) { side = if (it == 1) Tx.INCOME else Tx.EXPENSE; drill = null }
                val parts = categoryParts(rows, m.cat, 7)
                if (parts.isEmpty()) Hint(if (side == Tx.INCOME) "Nothing came in here." else "Nothing was spent here.") else {
                    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) { Donut(parts, size = 190.dp) { Text(if (side == Tx.INCOME) "Income" else "Spent", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(cash(parts.sumOf { it.value }), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1) } }
                    PartRows(parts) { p -> if (p.id != "") drill = p.id ?: "none" }
                }
            } }
            if (side == Tx.EXPENSE && total > 0) {
                item(key = "shape") { MoneyCard("How it went") { Column(Modifier.padding(horizontal = 16.dp)) {
                    val was = LifeLogic.spent(m.tx, null, bf, bt); val days = (minOf(to, LifeLogic.today()) - from + 1).coerceAtLeast(1); val peak = inRange.filter { it.kind == Tx.EXPENSE && !it.excluded }.groupBy { it.day }.mapValues { e -> e.value.sumOf { it.amount } }.maxByOrNull { it.value }
                    @Composable fun line(n: String, v: String, sub: String = "") = Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) { Column(Modifier.weight(1f)) { Text(n, style = MaterialTheme.typography.bodyMedium); if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }; Text(v, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold) }
                    line("A day, on average", cash(total / days)); if (was > 0) line("Against the ${kind.lowercase()} before", "${if (total >= was) "+" else "\u2212"}${cash(Math.abs(total - was))}")
                    peak?.let { line("The dearest day", cash(it.value), LifeLogic.dayLabel(it.key)) }
                    val avoid = LifeLogic.avoidable(inRange, from, to); val lost = LifeLogic.wasted(inRange, from, to)
                    if (avoid > 0) line("Avoidable", cash(avoid), "${Math.round(avoid / total * 100)}% of spending"); if (lost > 0) line("Wasted", cash(lost), "${Math.round(lost / total * 100)}% of spending")
                } } }
                val who = m.people.map { p -> p to inRange.filter { t -> t.kind == Tx.EXPENSE && (t.person.isNotBlank() || '@' in t.note) && app.focusproject.life.LifePeople.isAbout(t, p, m.people) }.sumOf { it.amount } }.filter { it.second > 0 }.sortedByDescending { it.second }.take(6)
                if (who.isNotEmpty()) item(key = "who") { MoneyCard("With people") { who.forEachIndexed { i, (p, v) -> if (i > 0) CardLine(); MoneyRow(p.title, amount = cash(v), onClick = { nav.navigate("life/person/${p.id}") }) { Avatar(p, 38) } } } }
            }
            val events = m.tx.filter { it.eventTag.isNotBlank() && it.kind == Tx.EXPENSE }.groupBy { it.eventTag }.filter { e -> e.value.any { it.day in from..to } }.map { it.key to it.value }.sortedByDescending { e -> e.second.maxOf { it.day } }
            if (events.isNotEmpty()) item(key = "events") { MoneyCard("Events and trips") { events.forEachIndexed { i, (e, l) -> if (i > 0) CardLine(); MoneyRow(e, "${l.size} payments, ${LifeLogic.dayLabel(l.minOf { it.day })} to ${LifeLogic.dayWords(l.maxOf { it.day })}", cash(l.sumOf { it.amount })) { AreaDot(Icons.Outlined.Luggage, lookColor(5), 38) } } } }
            item(key = "ai") { MoneyCard("What stands out") { Column(Modifier.padding(horizontal = 16.dp)) {
                if (advice.isNotBlank()) MarkdownView(advice) else Text("The AI compares this month with the last one and names what to try.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { job.start { ai -> advice = ai.moneyAdvice(m.items, m.tx) } }, enabled = !job.busy) { Text(if (job.busy) "Reading your spending" else if (advice.isBlank()) "Ask" else "Ask again") }
            } } }
        }
    }
    drill?.let { id ->
        val inside = m.cat[id]?.let { LifeLogic.childrenOf(m.cats, it.id) }; val l = inRange.filter { it.kind == side && !it.excluded && if (inside == null) it.categoryId == null || it.categoryId !in m.cat else it.categoryId in inside }
        Sheet({ drill = null }) { Column {
            Row(Modifier.padding(horizontal = 20.dp).padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) { CatIcon(m.cat[id], m.cat, 44); Column(Modifier.padding(start = 14.dp)) { Text(m.cat[id]?.title ?: "Uncategorised", style = MaterialTheme.typography.titleLarge); Text("${cash(l.sumOf { it.amount })} in ${l.size} payments", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            LazyColumn(contentPadding = PaddingValues(bottom = 20.dp)) {
                val subs = l.groupBy { it.categoryId }.map { (c, x) -> Triple(if (c == id) "In general" else m.cat[c]?.title ?: "Uncategorised", c, x.sumOf { it.amount }) }
                if (subs.size > 1) item { val pal = seriesColors(); PartRows(subs.sortedByDescending { it.third }.take(8).mapIndexed { i, (n, c, v) -> Part(c, n, v, pal[i % 8], lookIcons[MoneyLook.of(m.cat[c], m.cat).icon]) }); CardLine(0.dp) }
                items(l, key = { it.id }) { t -> TxRow(t, m.cat, m.wallet, day = true) { onEdit(t) } }
            }
        } }
    }
}

@Composable
fun Bar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    val g = app.focusproject.ui.grown()
    Box(modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) { Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f) * g).height(8.dp).background(color, RoundedCornerShape(4.dp))) }
}

// ---------------------------------------------------------------------------------------------------------------- editors

/** The editor of a wallet, budget, bill, subscription, debt or category. Each looks like the thing it makes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoneyItemDialog(vm: AppViewModel, item: LifeItem, m: MoneyData, isNew: Boolean, onTx: (MoneyTx) -> Unit, onDone: () -> Unit) {
    if (item.kind == LifeKind.CATEGORY) { CategoryEditor(vm, item, m.cats, isNew, onDone); return }
    val life = vm.app.life; val prefs = vm.app.prefs; val today = LifeLogic.today()
    var title by rememberSaveable { mutableStateOf(item.title) }; var amount by rememberSaveable { mutableStateOf(if (item.amount != 0.0) LifeLogic.money(item.amount).replace(",", "") else "") }
    var tag by rememberSaveable { mutableStateOf(if (item.kind == LifeKind.WALLET && !isNew) MoneyLook.walletKind(item) else item.tag) }; var day by rememberSaveable { mutableStateOf(item.day ?: today) }; var ref by rememberSaveable { mutableStateOf(item.ref) }; var flag by rememberSaveable { mutableStateOf(item.flag) }
    var extra by rememberSaveable { mutableStateOf(item.extra) }; var body by rememberSaveable { mutableStateOf(item.body) }; var url by rememberSaveable { mutableStateOf(item.url) }; var trial by rememberSaveable { mutableStateOf(LifeLogic.trial(item)) }
    var notice by rememberSaveable { mutableStateOf(prefs.walletNotice == item.id) }; var open by rememberSaveable { mutableStateOf("") }
    val amt = LifeLogic.parseAmount(amount); val name = when (item.kind) { LifeKind.WALLET -> "wallet"; LifeKind.BUDGET -> "budget"; LifeKind.BILL -> "bill"; LifeKind.SUBSCRIPTION -> "subscription"; else -> "debt or loan" }
    val canSave = when (item.kind) { LifeKind.BUDGET -> amt != null && amt > 0; LifeKind.WALLET -> title.isNotBlank(); else -> title.isNotBlank() && amt != null && amt > 0 }
    val tint = when (item.kind) { LifeKind.BILL -> if (flag) moneyIn else lookColor(0); LifeKind.SUBSCRIPTION -> lookColor(6); LifeKind.DEBT -> if (tag == "OWE") chartOut else chartIn; LifeKind.WALLET -> walletColor(item.copy(title = title, tag = tag)); else -> LifeArea.MONEY.color }
    val made = item.copy(title = if (item.kind == LifeKind.BUDGET) (m.cat[ref]?.title ?: "Overall") else title.trim(), amount = amt ?: 0.0, tag = tag, day = if (item.kind == LifeKind.BILL || item.kind == LifeKind.DEBT || item.kind == LifeKind.SUBSCRIPTION) day else item.day,
        ref = ref, flag = flag, extra = extra.trim(), body = body.trim(), url = url.trim(),
        // The 31st stays the 31st after a short month, unless another day was picked here.
        at = if (item.kind == LifeKind.SUBSCRIPTION && trial != null) LifeLogic.startOf(trial!!) else item.at?.takeIf { it in 29..31 && day == item.day })
    Editor((if (isNew) "New " else "Edit ") + name, onDone, canSave = canSave, tint = tint, state = listOf(title, amount, tag, day, ref, flag, extra, body, url, trial, notice), onSave = {
        vm.run { life.put(made) }
        if (item.kind == LifeKind.WALLET) { if (notice) { askNotices(vm); prefs.walletNotice = made.id } else if (prefs.walletNotice == item.id) prefs.walletNotice = "" }
        onDone()
    }, actions = { if (!isNew) IconButton(onClick = { open = "delete" }) { Icon(Icons.Outlined.DeleteOutline, "Delete") } }) {
        @Composable fun big(hint: String = "0") = Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) { if (LifeLogic.sign.isNotBlank()) Text(LifeLogic.sign.trim(), Modifier.padding(start = 18.dp), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Writing(amount, { amount = it.replace("\n", "") }, hint, style = MaterialTheme.typography.displaySmall, singleLine = true, keyboard = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal), voice = true) }
        @Composable fun named(hint: String) = Writing(title, { title = it.replace("\n", "") }, hint, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.headlineSmall, singleLine = true)
        @Composable fun category(type: String) { val c = m.cat[extra]; EditRow(c?.let { lookIcons[MoneyLook.of(it, m.cat).icon] } ?: Icons.Outlined.Category, "Category", value = c?.title ?: "None", tint = c?.let { lookColor(MoneyLook.of(it, m.cat).color) } ?: MaterialTheme.colorScheme.onSurfaceVariant, onClick = { open = "category:$type" }) }
        @Composable fun wallet() { val w = m.wallet[ref]; EditRow(walletIcon(w), "Wallet", value = w?.title ?: "First one", tint = if (w == null) MaterialTheme.colorScheme.onSurfaceVariant else walletColor(w), onClick = { open = "wallet" }) }
        @Composable fun repeats(options: List<Pair<String, String>>) = EditRow(Icons.Outlined.Repeat, "Repeats", value = every.firstOrNull { it.first == tag }?.second ?: tag, onClick = { open = "every:" + options.joinToString(",") { it.first } })
        when (item.kind) {
            LifeKind.WALLET -> {
                Column(Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(listOf(lerp(tint, Color.Black, 0.42f), lerp(tint, Color.Black, 0.18f)))).padding(20.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { Icon(walletIcon(made), null, tint = Color.White); Text(title.ifBlank { "New wallet" }, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleMedium, color = Color.White) }; Gap(18); Text(LifeLogic.cash(LifeLogic.balance(made, m.tx)), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, color = Color.White) }
                named("Name of the wallet")
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) { MoneyLook.wallets.forEach { (k, n) -> val w = LifeItem(kind = LifeKind.WALLET, title = n, tag = k); Tile(n, walletIcon(w), walletColor(w), tag == k, Modifier.weight(1f), 40) { tag = k } } }
                EditLine(); EditRow(Icons.Outlined.Start, "In it before the first payment here"); big(); EditLine()
                Writing(extra, { extra = it.replace("\n", "").uppercase() }, "Currency, such as INR", Modifier.padding(start = 4.dp), singleLine = true, icon = Icons.Outlined.CurrencyExchange, voice = false); EditLine()
                EditRow(Icons.Outlined.Functions, "Counts in the total", onClick = { flag = !flag }) { Switch(!flag, { flag = !it }) }; EditLine()
                EditRow(Icons.Outlined.NotificationsNone, "Balance in the notifications", onClick = { notice = !notice }) { Switch(notice, { notice = it }) }
            }
            LifeKind.BUDGET -> {
                val c = m.cat[ref]; val usual = remember(ref) { MoneyMath.usual(m.tx, ref?.let { LifeLogic.childrenOf(m.cats, it) }) }?.let { if (tag == "WEEK") it * 12 / 52 else it }
                Row(Modifier.fillMaxWidth().clickable { open = "budget" }.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) { if (c == null) AreaDot(Icons.Outlined.DoneAll, tint, 56) else CatIcon(c, m.cat, 56); Column(Modifier.weight(1f).padding(start = 16.dp)) { Text("Budget for", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(c?.title ?: "Everything", style = MaterialTheme.typography.headlineSmall) }; Icon(Icons.Outlined.ExpandMore, "Choose a category") }
                big(); Segments(listOf("A week", "A month"), if (tag == "WEEK") 0 else 1, tint = tint) { tag = if (it == 0) "WEEK" else "MONTH" }
                if (usual != null) {
                    Text("You usually spend ${LifeLogic.cash(Math.round(usual).toDouble())} here. Take it, or ask a little less of yourself:", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(1.0 to "the same", 0.9 to "10% less", 0.8 to "20% less").forEach { (f, n) -> val v = nice(usual * f); AssistChip(onClick = { amount = LifeLogic.money(v).replace(",", "") }, label = { Text("${LifeLogic.cash(v)}, $n") }) } }
                }
                if (amt != null && amt > 0) Text("That is ${LifeLogic.cash(Math.floor(amt / if (tag == "WEEK") 7 else LocalDate.now().lengthOfMonth()))} a day.", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
            }
            LifeKind.BILL, LifeKind.SUBSCRIPTION -> {
                val bill = item.kind == LifeKind.BILL
                if (bill) Segments(listOf("I pay it", "I receive it"), if (flag) 1 else 0, tint = tint) { flag = it == 1; extra = "" }
                named(if (!bill) "Name, such as Netflix or gym" else if (flag) "Name, such as Salary" else "Name, such as Rent"); big(); EditLine()
                repeats(if (bill) every else every.drop(1)); EditLine(); EditRow(Icons.Outlined.CalendarToday, if (bill) "Next due" else "Renews next", value = LifeLogic.dayLabel(day), onClick = { open = "day" }); EditLine()
                if (!bill) { EditRow(Icons.Outlined.HourglassEmpty, "Free trial until", value = trial?.let { LifeLogic.dayLabel(it) } ?: "No trial", onClick = { open = "trial" }); EditLine() }
                category(if (bill && flag) Tx.INCOME else Tx.EXPENSE); EditLine(); wallet(); EditLine()
                if (!bill) { Writing(url, { url = it.replace("\n", "") }, "Page to manage or cancel it", Modifier.padding(start = 4.dp), singleLine = true, icon = Icons.Outlined.Link, voice = false); EditLine() }
                Writing(body, { body = it }, "Note", Modifier.padding(start = 4.dp), icon = Icons.Outlined.Notes)
                if (amt != null && amt > 0 && tag != "NONE") Text("Next: " + MoneyMath.coming(made, 3).joinToString(", ") { LifeLogic.dayLabel(it) } + ". " + LifeLogic.cash(LifeLogic.monthly(made) * 12) + " a year.", Modifier.padding(horizontal = 20.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                History("Paid before", m.tx.filter { it.billId == item.id }, m, onTx)
            }
            else -> {
                Segments(listOf("They owe me", "I owe them"), if (tag == "OWE") 1 else 0, tint = tint) { tag = if (it == 1) "OWE" else "OWED" }
                val p = m.people.firstOrNull { it.title.equals(title.removePrefix("@").trim(), true) }
                EditRow(null, "Who", value = title.ifBlank { "Choose" }, modifier = Modifier.padding(top = 4.dp), onClick = { open = "who" }) { p?.let { Spacer(Modifier.width(10.dp)); Avatar(it, 36) } }
                big(); EditLine(); EditRow(Icons.Outlined.CalendarToday, "Since", value = LifeLogic.dayLabel(day), onClick = { open = "day" }); EditLine()
                Writing(body, { body = it }, "What for", Modifier.padding(start = 4.dp), icon = Icons.Outlined.Notes); EditLine()
                if (!isNew) EditRow(Icons.Outlined.TaskAlt, "Settled", onClick = { flag = !flag }) { Switch(flag, { flag = it }) }
                History("Repayments", m.tx.filter { it.debtId == item.id }, m, onTx)
            }
        }
        Spacer(Modifier.height(28.dp))
    }
    when {
        open == "delete" -> ConfirmDelete("\"${item.title.ifBlank { "Overall" }}\"", if (item.kind == LifeKind.WALLET) "Its payments stay in the reports." else null, onDismiss = { open = "" }) { vm.run { life.delete(item.id) }; onDone() }
        open == "day" -> DayPicker(day, { open = "" }) { day = it }
        open == "trial" -> DayPicker(trial ?: (today + 30), { open = "" }, clear = { trial = null }, title = "The trial ends") { trial = it }
        open == "budget" -> CategorySheet(vm, m.cats, Tx.EXPENSE, ref, { open = "" }, "Budget for", none = "Everything", parents = true) { ref = it?.id }
        open.startsWith("category:") -> CategorySheet(vm, m.cats, open.substringAfter(':'), extra.ifBlank { null }, { open = "" }) { extra = it?.id.orEmpty() }
        open == "wallet" -> ChoiceSheet("Wallet", m.wallets.map { Choice(it.id, it.title, LifeLogic.cash(m.balances[it.id] ?: 0.0), walletIcon(it), walletColor(it)) }, ref, { open = "" }) { ref = it }
        open.startsWith("every:") -> ChoiceSheet("How often?", every.filter { it.first in open.substringAfter(':').split(',') }.map { Choice(it.first, it.second) }, tag, { open = "" }) { tag = it }
        open == "who" -> PeopleSheet(vm, listOf(title).filter { it.isNotBlank() }, { open = "" }, one = true, title = if (tag == "OWE") "Whom do you owe?" else "Who owes you?") { title = it.firstOrNull().orEmpty() }
    }
}

/** The payments that belong to a bill or a debt, on its own page. */
@Composable
private fun History(title: String, tx: List<MoneyTx>, m: MoneyData, onTx: (MoneyTx) -> Unit) {
    if (tx.isEmpty()) return
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 18.dp, bottom = 2.dp)) { Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Text(cash(tx.sumOf { it.amount }), style = MaterialTheme.typography.titleSmall) }
    tx.take(12).forEachIndexed { i, t -> if (i > 0) CardLine(); TxRow(t, m.cat, m.wallet, day = true) { onTx(t) } }
}

/** A round amount near [v]: 4 837 becomes 4 800. */
private fun nice(v: Double): Double { val step = when { v >= 100_000 -> 5_000.0; v >= 20_000 -> 1_000.0; v >= 2_000 -> 100.0; v >= 200 -> 10.0; else -> 1.0 }; return Math.round(v / step) * step }

/** Asks for the right to show notifications, where the phone wants to be asked. */
internal fun askNotices(vm: AppViewModel) { if (!app.focusproject.life.WalletNotice.allowed(vm.app)) vm.toast("Allow notifications for Focus in the phone's settings to see it") }
