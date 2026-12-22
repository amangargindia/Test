package app.focusproject.ui.life

import androidx.compose.animation.animateContentSize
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
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Sub
import app.focusproject.data.Tx
import app.focusproject.data.newId
import app.focusproject.life.Capture
import app.focusproject.life.LifeAi
import app.focusproject.life.LifeExport
import app.focusproject.life.LifeLogic
import app.focusproject.life.Mentions
import app.focusproject.life.World
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.OutlinedTextField
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private val moneyTabs = listOf("" to "Overview", "tx" to "Transactions", "subs" to "Subscriptions", "budgets" to "Budgets", "wallets" to "Wallets", "bills" to "Bills", "debts" to "Debts", "cats" to "Categories")

@Composable
fun MoneyPage(vm: AppViewModel, ln: LifeNav, start: String) {
    val w by vm.app.life.world.collectAsState(); val ctx = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(start) }
    var month by rememberSaveable { mutableStateOf(LocalDate.now().withDayOfMonth(1).toEpochDay()) }
    var filter by rememberSaveable { mutableStateOf("") }; var mark by rememberSaveable { mutableStateOf("") }; var wallet by rememberSaveable { mutableStateOf("") }; var cat by rememberSaveable { mutableStateOf("") }
    var repay by remember { mutableStateOf<LifeItem?>(null) }; var picks by remember { mutableStateOf<List<Pair<MoneyTx, String>>?>(null) }
    val add: Pair<String, () -> Unit> = when (tab) {
        "subs" -> "Subscription" to { ln.create(LifeKind.SUBSCRIPTION) }; "budgets" -> "Budget" to { ln.create(LifeKind.BUDGET) }; "wallets" -> "Wallet" to { ln.create(LifeKind.WALLET) }
        "bills" -> "Bill" to { ln.create(LifeKind.BILL) }; "debts" -> "Debt" to { ln.create(LifeKind.DEBT) }; "cats" -> "Category" to { ln.create(LifeKind.CATEGORY) }; else -> "Add" to { ln.tx() }
    }
    LifePage(Sec.MONEY, "Money", ln, root = true, add = add, actions = { IconButton(onClick = { LifeExport.share(ctx, "money.csv", LifeExport.moneyCsv(vm.app.life.items.value, vm.app.life.tx.value)) }) { Icon(Icons.Outlined.FileDownload, "Export transactions as CSV") } },
        header = { Pills(moneyTabs, tab, Modifier.padding(vertical = 6.dp)) { tab = it } }) {
        when (tab) {
            "tx" -> transactions(vm, w, ln, month, { month = it }, filter, { filter = it }, mark, { mark = it }, wallet, { wallet = it }, cat, { cat = it })
            "subs" -> subscriptions(vm, w, ln)
            "budgets" -> budgets(w, ln)
            "wallets" -> wallets(w, ln)
            "bills" -> bills(vm, w, ln)
            "debts" -> debts(w, ln) { repay = it }
            "cats" -> categories(w, ln)
            else -> overview(vm, w, ln, month, { month = it }, { c -> cat = c; mark = ""; tab = "tx" }, { m -> mark = m; cat = ""; tab = "tx" }, { tab = it }) { picks = it }
        }
    }
    repay?.let { RepaySheet(vm, w, it) { repay = null } }
    picks?.let { l -> LifeTheme(Sec.MONEY) { AvoidableSheet(vm, w, l) { picks = null } } }
}

// ---------------------------------------------------------------------------------------------------------------- overview

private fun LazyListScope.overview(vm: AppViewModel, w: World, ln: LifeNav, monthDay: Long, onMonth: (Long) -> Unit, onCat: (String) -> Unit, onMark: (String) -> Unit, onTab: (String) -> Unit, onPicks: (List<Pair<MoneyTx, String>>) -> Unit) {
    val m = LocalDate.ofEpochDay(monthDay); val (from, to) = LifeLogic.period("MONTH", m); val today = LifeLogic.today(); val upTo = minOf(to, maxOf(today, from))
    item(key = "bal") {
        val c = MaterialTheme.colorScheme
        Surface(Modifier.fillMaxWidth().padding(16.dp, 4.dp), shape = RoundedCornerShape(30.dp), color = c.primaryContainer) {
            Column(Modifier.background(Brush.linearGradient(listOf(c.primary.copy(alpha = 0.32f), Color.Transparent))).padding(20.dp)) {
                Text("Total balance", style = MaterialTheme.typography.labelLarge, color = c.onPrimaryContainer)
                Counting(LifeLogic.total(w.items, w.tx), color = c.onPrimaryContainer, style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold))
                val line = remember(w.tx, w.items, from, upTo) { LifeLogic.balances(w.items, w.tx, from, upTo) }
                if (line.size > 1) AreaLine(line, { shortDay(from + it) }, LifeLogic::money, height = 74.dp, idle = "Balance through ${monthName(m)}")
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    w.wallets.forEach { wal -> Row(Modifier.press { ln.edit(wal.id) }.clip(CircleShape).background(c.surface.copy(alpha = 0.55f)).padding(12.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(walletIcon(wal.title), null, Modifier.size(18.dp)); Text("  ${wal.title}  ", style = MaterialTheme.typography.labelLarge); Text(LifeLogic.money(LifeLogic.balance(wal, w.tx)), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    } }
                }
            }
        }
    }
    item(key = "month") { Stepper(monthName(m), { onMonth(m.minusMonths(1).toEpochDay()) }, { onMonth(m.plusMonths(1).toEpochDay()) }) }
    item(key = "flow") {
        val l = remember(w.tx, from) { w.tx.filter { it.day in from..to } }; val out = l.filter { it.kind == Tx.EXPENSE && !it.excluded }; val spent = out.sumOf { it.amount }; val inc = LifeLogic.income(w.tx, from, to)
        LCard {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Stat(LifeLogic.money(inc), "Came in", Modifier.weight(1f), Icons.Outlined.South); Stat(LifeLogic.money(spent), "Went out", Modifier.weight(1f), Icons.Outlined.North, Sec.HABITS.color()); Stat(LifeLogic.money(inc - spent), "Kept", Modifier.weight(1f), Icons.Outlined.Savings) }
            Spacer(Modifier.height(12.dp))
            val per = (from..to).map { d -> out.filter { it.day == d }.sumOf { it.amount } }; val n = (upTo - from + 1).toInt().coerceAtLeast(1)
            MiniBars(per, { shortDay(from + it) }, LifeLogic::money, idle = "About ${LifeLogic.money(Math.round(spent / n).toDouble())} a day, most on ${per.withIndex().maxByOrNull { it.value }?.takeIf { it.value > 0 }?.let { shortDay(from + it.index) } ?: "no day yet"}",
                axis = listOf(0, 7, 14, 21, 28).filter { it < per.size }.map { it to "${it + 1}" }, marks = per.indices.filter { w.off[LocalDate.ofEpochDay(from + it)] != null }.toSet())
        }
    }
    item(key = "cats") {
        val colors = rememberCategoryColors(w); val slices = slicesOf(w, w.tx.filter { it.day in from..to }, colors, otherColor()); var pick by remember(from) { mutableStateOf<String?>(null) }; val total = slices.sumOf { it.value }
        LCard(Modifier.animateContentSize()) {
            CardHead("Spending by category", Icons.Outlined.DonutLarge)
            if (slices.isEmpty()) Text("Nothing spent in ${monthName(m)}.", Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            else {
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), Alignment.Center) { Donut(slices, size = 190.dp, selected = pick, onPick = { pick = it }) {
                    val s = slices.firstOrNull { it.key == pick }
                    Text(s?.label ?: "Spent", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(LifeLogic.money(s?.value ?: total), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold); if (s != null) Text("${Math.round(s.value / total * 100)}%", style = MaterialTheme.typography.labelMedium)
                } }
                slices.sortedByDescending { it.value }.forEach { s -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { if (pick == s.key && s.key != "other") onCat(s.key) else pick = s.key }.padding(vertical = 7.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Icon(if (s.key == "other") Icons.Outlined.MoreHoriz else categoryIcon(s.label), null, Modifier.size(18.dp), tint = s.color); Text(s.label, Modifier.weight(1f).padding(start = 10.dp)); Text("${Math.round(s.value / total * 100)}%   ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(LifeLogic.money(s.value), fontWeight = FontWeight.Medium) }
                    Spacer(Modifier.height(5.dp)); Meter((s.value / total).toFloat(), s.color, height = 6.dp)
                    if (pick == s.key && s.key != "other") {
                        w.tx.filter { it.kind == Tx.EXPENSE && !it.excluded && it.day in from..to && w.topCategory(it)?.id == s.key }.groupBy { it.categoryId }.map { w.categories[it.key]?.title.orEmpty() to it.value.sumOf { t -> t.amount } }.sortedByDescending { it.second }.takeIf { it.size > 1 }?.forEach { (n, v) -> Row(Modifier.padding(start = 28.dp, top = 5.dp)) { Text(n, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); Text(LifeLogic.money(v), style = MaterialTheme.typography.bodyMedium) } }
                        TextButton(onClick = { onCat(s.key) }) { Text("See these transactions") }
                    }
                } }
            }
        }
    }
    item(key = "leaks") {
        val av = LifeLogic.avoidable(w.tx, from, to); val wa = LifeLogic.wastage(w.tx, from, to); val scope = rememberCoroutineScope(); val ai = remember { LifeAi(vm.app) }; var busy by remember { mutableStateOf(false) }
        LCard {
            CardHead("Could have stayed with you", Icons.Outlined.RemoveShoppingCart, Sec.QUOTES.color())
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Stat(LifeLogic.money(av), "Avoidable", Modifier.weight(1f), Icons.Outlined.RemoveShoppingCart, Sec.QUOTES.color()) { onMark("avoidable") }; Stat(LifeLogic.money(wa), "Wasted", Modifier.weight(1f), Icons.Outlined.DeleteSweep, BAD) { onMark("wastage") } }
            val six = remember(w.tx) { (5 downTo 0).map { k -> LifeLogic.period("MONTH", LocalDate.now().withDayOfMonth(1).minusMonths(k.toLong())).let { (a, b) -> w.tx.filter { it.day in a..b && it.kind == Tx.EXPENSE && !it.excluded && (it.avoidable || it.wastage) }.sumOf { it.amount } } } }
            if (six.any { it > 0 }) { Spacer(Modifier.height(10.dp)); MiniBars(six, { k -> monthName(LocalDate.now().minusMonths(5L - k)) }, LifeLogic::money, height = 56.dp, color = Sec.QUOTES.color(), idle = "Last six months", axis = six.indices.map { it to LocalDate.now().minusMonths(5L - it).month.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }) }
            if (ai.ready) TextButton(enabled = !busy, onClick = { busy = true; scope.launch { runCatching { ai.avoidable(w, from, to) }.onSuccess(onPicks).onFailure { vm.toast(it.message ?: "The AI did not answer") }; busy = false } }) { Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(18.dp)); Text(if (busy) "  Looking" else "  Find ones I missed") }
        }
    }
    item(key = "ai") { val ai = remember { LifeAi(vm.app) }; AiCard("Money insight", "What stands out in ${m.month.getDisplayName(TextStyle.FULL, Locale.getDefault())}?", vm, from, "money:$from") { ai.money(w, m, it) } }
    item(key = "more") {
        val subs = w.items.filter { it.kind == LifeKind.SUBSCRIPTION && LifeLogic.subLive(it) }; val owe = w.items.filter { it.kind == LifeKind.DEBT && !it.flag }
        Row(Modifier.padding(16.dp, 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat(LifeLogic.money(Math.round(subs.sumOf { LifeLogic.perMonth(it.amount, it.tag) }).toDouble()), "a month on ${subs.size} subscription${if (subs.size == 1) "" else "s"}", Modifier.weight(1f), Icons.Outlined.Autorenew) { onTab("subs") }
            Stat(LifeLogic.money(owe.filter { it.tag == "OWED" }.sumOf { LifeLogic.debtOpen(it, w.tx) } - owe.filter { it.tag == "OWE" }.sumOf { LifeLogic.debtOpen(it, w.tx) }), "owed to you, less what you owe", Modifier.weight(1f), Icons.Outlined.Handshake) { onTab("debts") }
        }
    }
    item(key = "year") {
        val ms = (5 downTo 0).map { LocalDate.now().withDayOfMonth(1).minusMonths(it.toLong()) }; val c = MaterialTheme.colorScheme.primary; val o = Sec.HABITS.color()
        LCard {
            CardHead("Six months", Icons.Outlined.BarChart)
            Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) { Key("Came in", c); Key("Went out", o) }
            val v = ms.map { x -> LifeLogic.period("MONTH", x).let { (a, b) -> LifeLogic.income(w.tx, a, b) to LifeLogic.spent(w.tx, null, a, b) } }; val top = v.maxOf { maxOf(it.first, it.second) }.coerceAtLeast(1.0)
            ms.forEachIndexed { i, x -> Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { Text(x.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()), Modifier.width(44.dp), style = MaterialTheme.typography.labelMedium); Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) { Amt(v[i].first, top, c); Amt(v[i].second, top, o) } } }
        }
    }
    val events = w.tx.filter { it.eventTag.isNotBlank() && it.kind == Tx.EXPENSE }.groupBy { it.eventTag }.map { it.key to it.value.sumOf { t -> t.amount } }.sortedByDescending { it.second }
    if (events.isNotEmpty()) item(key = "events") { LCard { CardHead("Events and trips", Icons.Outlined.Flight); events.take(8).forEach { (e, v) -> Line("#$e", trailing = LifeLogic.money(v)) } } }
}

@Composable fun Key(text: String, color: Color) { Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(10.dp).clip(CircleShape).background(color)); Text(text, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelMedium) } }
@Composable private fun Amt(v: Double, top: Double, c: Color) { Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight((v / top).toFloat().coerceIn(0.01f, 1f)).height(10.dp).clip(RoundedCornerShape(0.dp, 4.dp, 4.dp, 0.dp)).background(c)); Text(LifeLogic.money(v), Modifier.padding(start = 6.dp).widthIn(min = 56.dp), style = MaterialTheme.typography.labelSmall); val rest = 1.0001f - (v / top).toFloat().coerceIn(0.01f, 1f); Spacer(Modifier.weight(rest)) } }

@Composable
private fun AvoidableSheet(vm: AppViewModel, w: World, picks: List<Pair<MoneyTx, String>>, onDismiss: () -> Unit) {
    val on = remember { mutableStateMapOf<String, Boolean>() }
    LifeSheet(if (picks.isEmpty()) "Nothing looks avoidable" else "Were these avoidable?", onDismiss) {
        if (picks.isEmpty()) Text("The AI found nothing to suggest for this month.")
        picks.forEach { (t, why) -> Line(t.note.ifBlank { LifeLogic.categoryPath(w.categories, t.categoryId) }, why + "  \u00b7  " + LifeLogic.dayLabel(t.day), trailing = LifeLogic.money(t.amount), lead = { Checkbox(on[t.id] == true, { on[t.id] = it }) }) { on[t.id] = on[t.id] != true } }
        if (picks.isNotEmpty()) Button(enabled = on.any { it.value }, onClick = { vm.run { picks.filter { on[it.first.id] == true }.forEach { vm.app.life.putTx(it.first.copy(avoidable = true)) } }; onDismiss() }, modifier = Modifier.fillMaxWidth()) { Text("Mark as avoidable") }
    }
}

// ---------------------------------------------------------------------------------------------------------------- transactions

private fun LazyListScope.transactions(vm: AppViewModel, w: World, ln: LifeNav, monthDay: Long, onMonth: (Long) -> Unit, q: String, onQ: (String) -> Unit, mark: String, onMark: (String) -> Unit, wallet: String, onWallet: (String) -> Unit, cat: String, onCat: (String) -> Unit) {
    val m = LocalDate.ofEpochDay(monthDay); val (from, to) = LifeLogic.period("MONTH", m)
    val kids = if (cat.isBlank()) null else LifeLogic.childrenOf(w.categories.values.toList(), cat)
    val shown = w.tx.filter { t -> (q.isNotBlank() || t.day in from..to) && (wallet.isBlank() || t.walletId == wallet || t.toWalletId == wallet) && (kids == null || t.categoryId in kids) &&
        (mark.isBlank() || (mark == "avoidable" && t.avoidable) || (mark == "wastage" && t.wastage) || t.kind == mark) &&
        (q.isBlank() || listOf(t.note, t.person, t.eventTag, LifeLogic.categoryPath(w.categories, t.categoryId)).any { it.contains(q, true) } || LifeLogic.money(t.amount).replace(",", "").contains(q)) }
    item(key = "top") {
        Column {
            Stepper(if (q.isBlank()) monthName(m) else "All months", { onMonth(m.minusMonths(1).toEpochDay()) }, { onMonth(m.plusMonths(1).toEpochDay()) })
            OutlinedTextField(q, onQ, Modifier.fillMaxWidth().padding(16.dp, 4.dp), singleLine = true, shape = CircleShape, placeholder = { Text("Search all transactions") }, leadingIcon = { Icon(Icons.Outlined.Search, null) })
            Pills(listOf("" to "All", Tx.EXPENSE to "Out", Tx.INCOME to "In", Tx.TRANSFER to "Moved", "avoidable" to "Avoidable", "wastage" to "Wasted"), mark, Modifier.padding(top = 6.dp)) { onMark(it) }
            if (w.wallets.size > 1) Pills(listOf("" to "Every wallet") + w.wallets.map { it.id to it.title }, wallet, Modifier.padding(top = 6.dp)) { onWallet(it) }
            if (cat.isNotBlank()) Row(Modifier.padding(16.dp, 6.dp)) { Pill((w.categories[cat]?.title ?: "Category") + "   \u00d7", true) { onCat("") } }
            val out = shown.filter { it.kind == Tx.EXPENSE && !it.excluded }.sumOf { it.amount }; val inc = shown.filter { it.kind == Tx.INCOME && !it.excluded }.sumOf { it.amount }
            Text("${shown.size} transaction${if (shown.size == 1) "" else "s"}  \u00b7  out ${LifeLogic.money(out)}  \u00b7  in ${LifeLogic.money(inc)}", Modifier.padding(22.dp, 8.dp, 16.dp, 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (shown.isEmpty()) item(key = "none") { EmptyState(Icons.Outlined.Payments, "No transactions here", "Add one, or say \"spent 450 on dinner with @...\" on the front page.", "Add transaction") { ln.tx() } }
    shown.groupBy { it.day }.toSortedMap(compareByDescending { it }).forEach { (d, l) -> item(key = "d$d") {
        LCard(padding = 14.dp) {
            Row(Modifier.fillMaxWidth().clickable { ln.day(d) }.padding(4.dp), verticalAlignment = Alignment.CenterVertically) { Text(LifeLogic.dayLabel(d), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold); w.off[LocalDate.ofEpochDay(d)]?.let { OffTag("") }; Text("  " + LifeLogic.money(l.sumOf { if (it.kind == Tx.INCOME) it.amount else if (it.kind == Tx.EXPENSE) -it.amount else 0.0 }), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            l.forEach { t -> TxRow(t, w) { ln.tx(t.id) } }
        }
    } }
}

// ---------------------------------------------------------------------------------------------------------------- subscriptions

private fun LazyListScope.subscriptions(vm: AppViewModel, w: World, ln: LifeNav) {
    val all = w.items.filter { it.kind == LifeKind.SUBSCRIPTION }; val live = all.filter { LifeLogic.subLive(it) }.sortedBy { it.day ?: Long.MAX_VALUE }; val today = LifeLogic.today(); val month = live.sumOf { LifeLogic.perMonth(it.amount, it.tag) }
    if (all.isEmpty()) { item(key = "none") { EmptyState(Icons.Outlined.Autorenew, "Know what renews, and when", "Add the things you pay for again and again. You see what they cost a year, get reminded before they renew, and they can log their own payments.", "Add a subscription") { ln.create(LifeKind.SUBSCRIPTION) } }; return }
    item(key = "sum") { LCard(color = MaterialTheme.colorScheme.primaryContainer) {
        Text("Every month", style = MaterialTheme.typography.labelLarge); Counting(Math.round(month).toDouble(), style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold))
        Text("${LifeLogic.money(Math.round(month * 12).toDouble())} a year on ${live.size} subscription${if (live.size == 1) "" else "s"}", color = MaterialTheme.colorScheme.onPrimaryContainer)
        // The next 30 days, each renewal a dot at its day.
        val soon = live.filter { it.day != null && it.day in today..today + 30 }
        if (soon.isNotEmpty()) { Spacer(Modifier.height(14.dp)); val c = MaterialTheme.colorScheme.primary; val t = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.25f)
            androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(18.dp)) { val y = size.height / 2; drawLine(t, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), 2.dp.toPx()); val r = 7.dp.toPx(); soon.forEach { drawCircle(c, r, androidx.compose.ui.geometry.Offset(r + (size.width - 2 * r) * (it.day!! - today) / 30f, y)) } }
            Row { Text("Today", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall); Text("in 30 days", style = MaterialTheme.typography.labelSmall) } }
    } }
    items(live + all.filter { !LifeLogic.subLive(it) }, key = { it.id }) { s ->
        val ctx = LocalContext.current; val st = s.amount2.toInt(); val left = s.day?.let { it - today }; val len = s.day?.let { d -> LifeLogic.nextDue(s)?.let { it - d } } ?: 30L; val on = LifeLogic.subLive(s)
        LCard(onClick = { ln.edit(s.id) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ring(if (on && left != null) 1f - (left.toFloat() / len).coerceIn(0f, 1f) else 0f, size = 52.dp, stroke = 4.dp) { Text(s.title.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(s.title, style = MaterialTheme.typography.titleMedium, color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(when (st) { Sub.PAUSED -> "Paused"; Sub.CANCELLED -> "Cancelled"; else -> (if (st == Sub.TRIAL) "Trial ends " else "Renews ") + (when (left) { null -> "someday"; 0L -> "today"; 1L -> "tomorrow"; else -> if (left < 0) "was due ${LifeLogic.dayLabel(s.day)}" else "in $left days, ${shortDay(s.day!!)}" }) }, style = MaterialTheme.typography.bodySmall, color = if (left != null && on && left <= 2) BAD else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) { Text(LifeLogic.money(s.amount), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text(LifeLogic.subRepeats.firstOrNull { it.first == s.tag }?.second?.lowercase().orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                if (on && !s.flag && left != null && left <= 3) TextButton(onClick = { vm.run { paySub(vm, s) } }) { Text("Paid") }
                TextButton(onClick = { vm.run { vm.app.life.put(s.copy(amount2 = (if (on) Sub.PAUSED else Sub.ACTIVE).toDouble(), day = if (on) s.day else nextFrom(s, today))) } }) { Text(if (on) "Pause" else "Start again") }
                if (st != Sub.CANCELLED) TextButton(onClick = { vm.run { vm.app.life.put(s.copy(amount2 = Sub.CANCELLED.toDouble())); vm.toast("${s.title} is marked as cancelled: ${LifeLogic.money(Math.round(LifeLogic.perMonth(s.amount, s.tag) * 12).toDouble())} a year saved") } }) { Text("Cancelled it") }
                if (s.url.isNotBlank()) TextButton(onClick = { openUrl(ctx, s.url) }) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(16.dp)); Text(" Manage") }
            }
        }
    }
    val found = guessSubs(w); if (found.isNotEmpty()) item(key = "guess") { LCard { CardHead("Looks like a subscription", Icons.Outlined.AutoAwesome); Text("You paid these about once a month. Tap one to track it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        found.forEach { (t, _) -> Line(t.note, "Last paid ${LifeLogic.dayLabel(t.day)}", Icons.Outlined.Autorenew, trailing = LifeLogic.money(t.amount)) { vm.run { val s = vm.app.life.put(LifeItem(kind = LifeKind.SUBSCRIPTION, title = t.note, amount = t.amount, tag = "MONTHLY", day = nextFrom(LifeItem(kind = LifeKind.SUBSCRIPTION, tag = "MONTHLY", day = t.day), LifeLogic.today() + 1), ref = t.walletId, extra = t.categoryId.orEmpty(), at = System.currentTimeMillis())); ln.edit(s.id) } } } } }
}

fun openUrl(ctx: android.content.Context, url: String) { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(if ("://" in url) url else "https://$url")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }

private fun nextFrom(s: LifeItem, day: Long): Long { var c = s; while (c.day != null && c.day!! < day) c = c.copy(day = LifeLogic.nextDue(c) ?: return day); return c.day ?: day }
private suspend fun paySub(vm: AppViewModel, s: LifeItem) {
    val l = vm.app.life; val wal = s.ref ?: l.walletNamed(null)?.id ?: error("No wallet")
    l.putTx(MoneyTx(id = "sub:${s.id}:${s.day}", kind = Tx.EXPENSE, walletId = wal, categoryId = s.extra.ifBlank { null }, amount = s.amount, day = LifeLogic.today(), note = s.title, billId = s.id)); l.put(s.copy(day = LifeLogic.nextDue(s) ?: s.day, amount2 = Sub.ACTIVE.toDouble()))
}

/** Payments with the same name and amount in at least three different months, not tracked yet. */
internal fun guessSubs(w: World): List<Pair<MoneyTx, Int>> {
    val known = w.items.filter { it.kind == LifeKind.SUBSCRIPTION || it.kind == LifeKind.BILL }.map { it.title.trim().lowercase() }.toSet()
    return w.tx.filter { it.kind == Tx.EXPENSE && it.note.isNotBlank() && it.billId == null && it.day > LifeLogic.today() - 200 }.groupBy { it.note.trim().lowercase() to it.amount }.filter { (k, l) -> k.first !in known && l.size <= 8 && l.map { LocalDate.ofEpochDay(it.day).let { d -> d.year * 12 + d.monthValue } }.distinct().size >= 3 && l.size <= l.map { LocalDate.ofEpochDay(it.day).monthValue }.distinct().size + 1 }
        .map { it.value.maxBy { t -> t.day } to it.value.size }.sortedByDescending { it.first.amount }.take(4)
}

// ---------------------------------------------------------------------------------------------------------------- budgets, wallets, bills, debts, categories

private fun LazyListScope.budgets(w: World, ln: LifeNav) {
    val l = w.items.filter { it.kind == LifeKind.BUDGET }; val now = LocalDate.now()
    if (l.isEmpty()) item(key = "none") { EmptyState(Icons.Outlined.PieChart, "Set a limit you can live with", "A budget is a limit for one category, or for everything, for a week or a month.", "Add a budget") { ln.create(LifeKind.BUDGET) } }
    items(l, key = { it.id }) { b ->
        val (from, to) = LifeLogic.period(b.tag, now); val spent = LifeLogic.spent(w.tx, b.ref?.let { LifeLogic.childrenOf(w.categories.values.toList(), it) }, from, to); val frac = if (b.amount > 0) (spent / b.amount).toFloat() else 0f; val left = to - now.toEpochDay() + 1; val gone = (now.toEpochDay() - from + 1).toFloat() / (to - from + 1)
        LCard(onClick = { ln.edit(b.id) }) { Row(verticalAlignment = Alignment.CenterVertically) {
            Ring(frac, size = 78.dp, limit = true) { Icon(if (b.ref == null) Icons.Outlined.AllInclusive else categoryIcon(b.title), null, tint = MaterialTheme.colorScheme.primary) }
            Column(Modifier.padding(start = 16.dp)) {
                Text(b.title.ifBlank { "Overall" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("${LifeLogic.money(spent)} of ${LifeLogic.money(b.amount)} ${if (b.tag == "WEEK") "this week" else "this month"}")
                Text(when { spent > b.amount -> "${LifeLogic.money(spent - b.amount)} over the limit"; else -> "${LifeLogic.money(Math.floor((b.amount - spent) / left))} a day for $left day${if (left == 1L) "" else "s"}" + if (frac > gone + 0.12f) ", spending fast" else "" }, style = MaterialTheme.typography.bodySmall, color = if (spent > b.amount) BAD else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } }
    }
}

private fun LazyListScope.wallets(w: World, ln: LifeNav) {
    items(w.wallets, key = { it.id }) { x ->
        val today = LifeLogic.today(); val line = remember(w.tx, x) { LifeLogic.balances(listOf(x.copy(flag = false)), w.tx, today - 29, today) }
        LCard(onClick = { ln.edit(x.id) }) {
            Row(verticalAlignment = Alignment.CenterVertically) { IconBubble(walletIcon(x.title), MaterialTheme.colorScheme.primary, 46.dp); Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Text(x.title, style = MaterialTheme.typography.titleMedium); Text(listOf(x.extra, if (x.flag) "not in the total" else "").filter { it.isNotBlank() }.joinToString("  \u00b7  "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }; Counting(LifeLogic.balance(x, w.tx), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)) }
            AreaLine(line, { shortDay(today - 29 + it) }, LifeLogic::money, height = 48.dp, idle = "Last 30 days")
        }
    }
    item(key = "h") { Text("A wallet's balance can sit on your home screen: long-press the home screen, Widgets, Focus, Wallet balance.", Modifier.padding(24.dp, 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

private fun LazyListScope.bills(vm: AppViewModel, w: World, ln: LifeNav) {
    val l = w.items.filter { it.kind == LifeKind.BILL && it.tag != "DONE" }.sortedBy { it.day ?: Long.MAX_VALUE }; val today = LifeLogic.today()
    if (l.isEmpty()) item(key = "none") { EmptyState(Icons.Outlined.ReceiptLong, "Never late again", "Add rent, electricity or a salary. They repeat on their own, show in the calendar and remind you.", "Add a bill") { ln.create(LifeKind.BILL) } }
    items(l, key = { it.id }) { b -> val late = (b.day ?: Long.MAX_VALUE) < today
        LCard(onClick = { ln.edit(b.id) }) { Row(verticalAlignment = Alignment.CenterVertically) { IconBubble(if (b.flag) Icons.Outlined.South else categoryIcon(b.title + " " + w.categories[b.extra]?.title), if (late) BAD else MaterialTheme.colorScheme.primary, 46.dp)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Text(b.title, style = MaterialTheme.typography.titleMedium); Text((if (late) "Late: " else "") + LifeLogic.dayLabel(b.day) + (if (b.tag != "NONE") "  \u00b7  ${b.tag.lowercase()}" else ""), style = MaterialTheme.typography.bodySmall, color = if (late) BAD else MaterialTheme.colorScheme.onSurfaceVariant); Text(LifeLogic.money(b.amount), fontWeight = FontWeight.SemiBold) }
            FilledTonalButton(onClick = { vm.run { vm.app.life.payBill(b); vm.toast("${b.title}: ${LifeLogic.money(b.amount)} ${if (b.flag) "received" else "paid"}") } }) { Text(if (b.flag) "Received" else "Paid") } } } }
}

private fun LazyListScope.debts(w: World, ln: LifeNav, onRepay: (LifeItem) -> Unit) {
    val l = w.items.filter { it.kind == LifeKind.DEBT }.sortedBy { it.flag }
    fun sum(t: String) = l.filter { it.tag == t && !it.flag }.sumOf { LifeLogic.debtOpen(it, w.tx) }
    if (l.isEmpty()) { item(key = "none") { EmptyState(Icons.Outlined.Handshake, "Settle up kindly", "Keep what you lent and borrowed, with every repayment. It shows on the person's page too.", "Add a debt") { ln.create(LifeKind.DEBT) } }; return }
    item(key = "sum") { Row(Modifier.padding(16.dp, 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { Stat(LifeLogic.money(sum("OWED")), "owed to you", Modifier.weight(1f), Icons.Outlined.South); Stat(LifeLogic.money(sum("OWE")), "you owe", Modifier.weight(1f), Icons.Outlined.North, Sec.HABITS.color()) } }
    items(l, key = { it.id }) { d -> val open = LifeLogic.debtOpen(d, w.tx); val p = w.people.firstOrNull { it.title.equals(d.title, true) }
        LCard(onClick = { ln.edit(d.id) }) { Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.press { p?.let { ln.person(it.id) } ?: ln.edit(d.id) }) { Avatar(d.title, p?.ref, 46.dp) }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Text(d.title, style = MaterialTheme.typography.titleMedium); Text(if (d.flag) "Settled" else if (d.tag == "OWE") "You owe ${LifeLogic.money(open)}" else "Owes you ${LifeLogic.money(open)}", color = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.height(6.dp)); Meter(if (d.amount > 0) (1 - open / d.amount).toFloat() else 1f, MaterialTheme.colorScheme.primary, height = 6.dp) }
            if (!d.flag) FilledTonalButton(onClick = { onRepay(d) }) { Text("Repay") }
        } } }
}

@Composable
private fun RepaySheet(vm: AppViewModel, w: World, d: LifeItem, onDismiss: () -> Unit) {
    val open = LifeLogic.debtOpen(d, w.tx); var amount by remember { mutableStateOf(LifeLogic.money(open).replace(",", "")) }; var wal by remember { mutableStateOf(w.wallets.firstOrNull()?.id.orEmpty()) }; val a = LifeLogic.calc(amount)
    LifeTheme(Sec.MONEY) { LifeSheet(if (d.tag == "OWE") "Pay ${d.title} back" else "${d.title} paid you back", onDismiss) {
        Text("Still open: ${LifeLogic.money(open)}")
        OutlinedTextField(amount, { amount = it }, Modifier.fillMaxWidth(), label = { Text("Amount") }, singleLine = true)
        if (w.wallets.size > 1) Pills(w.wallets.map { it.id to it.title }, wal, inset = 0.dp) { wal = it }
        Button(enabled = a != null && a > 0 && wal.isNotBlank(), modifier = Modifier.fillMaxWidth(), onClick = { vm.run { vm.app.life.let { l -> l.putTx(MoneyTx(kind = if (d.tag == "OWE") Tx.EXPENSE else Tx.INCOME, walletId = wal, amount = a!!, day = LifeLogic.today(), note = "Repayment ${d.title}", person = d.title, debtId = d.id)); if (open - a <= 0.005) l.put(d.copy(flag = true)) } }; onDismiss() }) { Text("Save") }
    } }
}

private fun LazyListScope.categories(w: World, ln: LifeNav) {
    listOf(Tx.EXPENSE to "Money out", Tx.INCOME to "Money in").forEach { (type, title) ->
        item(key = type) { Label(title, Modifier.padding(start = 24.dp, top = 10.dp)) }
        items(w.categories.values.filter { it.tag == type && it.ref == null }, key = { it.id }) { p ->
            val colors = rememberCategoryColors(w)
            LCard(padding = 14.dp) {
                Line(p.title, icon = categoryIcon(p.title), tint = colors[p.id] ?: otherColor(), end = { IconButton(onClick = { ln.create(LifeKind.CATEGORY, ref = p.id, tag = type) }) { Icon(Icons.Outlined.Add, "Add under ${p.title}") } }) { ln.edit(p.id) }
                val kids = w.categories.values.filter { it.ref == p.id }
                if (kids.isNotEmpty()) @OptIn(ExperimentalLayoutApi::class) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { kids.forEach { c -> Pill(c.title, false, categoryIcon(c.title)) { ln.edit(c.id) } } }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------- one transaction

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TxPage(vm: AppViewModel, ln: LifeNav, id: String?, startKind: String, startDay: Long?, startWallet: String?, startPerson: String) {
    val life = vm.app.life; val w by life.world.collectAsState()
    if (!w.loaded) { LifeTheme(Sec.MONEY) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {} }; return }
    val old = remember(id) { id?.let { x -> w.tx.firstOrNull { it.id == x } } }
    var kind by rememberSaveable { mutableStateOf(old?.kind ?: startKind.ifBlank { Tx.EXPENSE }) }; var amount by rememberSaveable { mutableStateOf(old?.amount?.let { LifeLogic.money(it).replace(",", "") } ?: "") }
    var wal by rememberSaveable { mutableStateOf(old?.walletId ?: startWallet ?: w.tx.firstOrNull()?.walletId?.takeIf { x -> w.wallets.any { it.id == x } } ?: w.wallets.firstOrNull()?.id.orEmpty()) }; var toWal by rememberSaveable { mutableStateOf(old?.toWalletId ?: w.wallets.firstOrNull { it.id != wal }?.id.orEmpty()) }
    var cat by rememberSaveable { mutableStateOf(old?.categoryId.orEmpty()) }; var catPicked by rememberSaveable { mutableStateOf(old != null) }; var day by rememberSaveable { mutableStateOf(old?.day ?: startDay ?: LifeLogic.today()) }
    var note by rememberSaveable { mutableStateOf(old?.note.orEmpty()) }; var person by rememberSaveable { mutableStateOf(old?.person ?: startPerson) }; var event by rememberSaveable { mutableStateOf(old?.eventTag.orEmpty()) }
    var avoid by rememberSaveable { mutableStateOf(old?.avoidable ?: false) }; var waste by rememberSaveable { mutableStateOf(old?.wastage ?: false) }; var out by rememberSaveable { mutableStateOf(old?.excluded ?: false) }; var more by rememberSaveable { mutableStateOf(old != null && (old.eventTag.isNotBlank() || old.excluded)) }
    var pad by rememberSaveable { mutableStateOf(old == null) }
    val value = LifeLogic.calc(amount); val type = if (kind == Tx.INCOME) Tx.INCOME else Tx.EXPENSE
    // What the note says picks the category until one is chosen by hand.
    LaunchedEffect(note, kind) { if (!catPicked && kind != Tx.TRANSFER) cat = Capture.category(w, note, type).orEmpty() }
    val tint = when (kind) { Tx.INCOME -> Sec.MONEY.color(); Tx.TRANSFER -> Sec.CALENDAR.color(); else -> Sec.HABITS.color() }
    val can = value != null && value > 0 && wal.isNotBlank() && (kind != Tx.TRANSFER || (toWal.isNotBlank() && toWal != wal))
    FormPage(Sec.MONEY, if (old == null) "New transaction" else "Transaction", ln, can, vm = vm, deleteWhat = "this transaction", deleteDetail = old?.let { "${it.note} ${LifeLogic.money(it.amount)}".trim() }, onDelete = old?.let { o -> { life.deleteTx(o.id) } },
        onSave = {
            val who = person.trim().removePrefix("@").ifBlank { Mentions.find(note, w.people).firstOrNull()?.name.orEmpty() }
            life.putTx((old ?: MoneyTx(kind = kind, walletId = wal, amount = value!!, day = day)).copy(kind = kind, walletId = wal, toWalletId = if (kind == Tx.TRANSFER) toWal else null, categoryId = if (kind == Tx.TRANSFER) null else cat.ifBlank { null }, amount = value!!, day = day, note = note.trim(), person = who, eventTag = event.trim().removePrefix("#"), excluded = out, avoidable = avoid && kind == Tx.EXPENSE, wastage = waste && kind == Tx.EXPENSE))
            if (who.isNotBlank() && w.people.none { it.title.equals(who, true) }) life.put(LifeItem(kind = LifeKind.PERSON, title = who))
        }, bottom = { if (pad) Keypad(amount, { amount = it }) { pad = false } }) {
        Row(Modifier.fillMaxWidth().clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(4.dp)) { listOf(Tx.EXPENSE to "Expense", Tx.INCOME to "Income", Tx.TRANSFER to "Transfer").forEach { (k, l) -> Box(Modifier.weight(1f).clip(CircleShape).background(if (k == kind) tint else Color.Transparent).clickable { if (kind != k) { kind = k; cat = ""; catPicked = false } }.heightIn(min = 42.dp), Alignment.Center) { Text(l, color = if (k == kind) onColor(tint) else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge) } } }
        Column(Modifier.fillMaxWidth().clickable { pad = !pad }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(amount.ifBlank { "0" }, fontSize = if (amount.length > 9) 38.sp else 56.sp, lineHeight = 60.sp, fontWeight = FontWeight.Bold, color = if (amount.isBlank()) MaterialTheme.colorScheme.outline else tint, maxLines = 1, overflow = TextOverflow.StartEllipsis)
            Text(if (amount.any { it in "+-*/\u00d7\u00f7\u2212" } && value != null) "= ${LifeLogic.money(value)}" else w.wallets.firstOrNull { it.id == wal }?.extra.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (old == null && note.isBlank() && kind != Tx.TRANSFER) {
            val recent = remember(kind, w.tx) { w.tx.filter { it.kind == kind && it.note.isNotBlank() && it.billId == null }.take(300).groupBy { it.note.trim().lowercase() }.entries.sortedByDescending { it.value.size }.take(8).map { it.value.first() } }
            if (recent.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { recent.forEach { r -> Pill(r.note.take(20) + "  " + LifeLogic.money(r.amount), false, categoryIcon(w.categories[r.categoryId]?.title)) { note = r.note; cat = r.categoryId.orEmpty(); catPicked = true; wal = r.walletId; if (amount.isBlank()) amount = LifeLogic.money(r.amount).replace(",", ""); person = r.person } } }
        }
        OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Note") }, placeholder = { Text("What for? Use @ for a person") }, shape = RoundedCornerShape(20.dp))
        if (kind != Tx.TRANSFER) {
            Label("Category"); val cats = w.categories.values.filter { it.tag == type }; val main = cats.filter { it.ref == null }; val top = w.categories[cat]?.let { it.ref ?: it.id }; val colors = rememberCategoryColors(w)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { main.forEach { c -> Pill(c.title, c.id == top, categoryIcon(c.title), color = colors[c.id] ?: MaterialTheme.colorScheme.primary) { cat = if (cat == c.id) "" else c.id; catPicked = true } } }
            val kids = cats.filter { it.ref == top }
            if (top != null && kids.isNotEmpty()) FlowRow(Modifier.padding(start = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { kids.forEach { c -> Pill(c.title, c.id == cat, categoryIcon(c.title)) { cat = if (cat == c.id) top else c.id; catPicked = true } } }
        }
        Label(if (kind == Tx.TRANSFER) "From" else "Wallet"); Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { w.wallets.forEach { x -> Pill(x.title, x.id == wal, walletIcon(x.title)) { wal = x.id } } }
        if (kind == Tx.TRANSFER) { Label("To"); if (w.wallets.size < 2) TextButton(onClick = { ln.create(LifeKind.WALLET) }) { Text("Add another wallet first") }; Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { w.wallets.filter { it.id != wal }.forEach { x -> Pill(x.title, x.id == toWal, walletIcon(x.title)) { toWal = x.id } } } }
        Label("When"); DayPills(day) { day = it }
        if (kind == Tx.EXPENSE) {
            Toggle("Avoidable", "It did not have to be spent", Icons.Outlined.RemoveShoppingCart, avoid, Sec.QUOTES.color()) { avoid = it }
            Toggle("Wastage", "It brought nothing", Icons.Outlined.DeleteSweep, waste, BAD) { waste = it }
        }
        if (w.people.isNotEmpty() || person.isNotBlank()) { Label("With"); Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val near = w.people.sortedByDescending { p -> w.tx.count { it.person.equals(p.title, true) } }; (near.filter { it.title.equals(person, true) } + near.filter { !it.title.equals(person, true) }).take(14).forEach { p -> Pill(p.title, p.title.equals(person, true)) { person = if (p.title.equals(person, true)) "" else p.title } }
        } }
        TextButton(onClick = { more = !more }) { Text(if (more) "Fewer details" else "More details") }
        if (more) {
            OutlinedTextField(event, { event = it }, Modifier.fillMaxWidth(), label = { Text("Trip or event, to see its total cost") }, singleLine = true, shape = RoundedCornerShape(20.dp))
            Toggle("Leave out of reports", "It still changes the balance", Icons.Outlined.VisibilityOff, out) { out = it }
        }
        if (old != null) OutlinedButton(onClick = { vm.run { life.putTx(old.copy(id = newId(), day = LifeLogic.today(), createdAt = System.currentTimeMillis())); vm.toast("Copied to today"); ln.back() } }, Modifier.fillMaxWidth()) { Text("Same again today") }
    }
}

/** Numbers and sums, big enough for a thumb. */
@Composable
private fun Keypad(value: String, onChange: (String) -> Unit, onDone: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        Column(Modifier.navigationBarsPadding().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("789\u00f7", "456\u00d7", "123\u2212", ".0<+").forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEach { k ->
                val op = k in "\u00f7\u00d7\u2212+"
                Box(Modifier.weight(1f).press(onLong = if (k == '<') ({ onChange("") }) else null, label = when (k) { '<' -> "Delete a digit"; '\u00f7' -> "Divide"; '\u00d7' -> "Times"; '\u2212' -> "Minus"; '+' -> "Plus"; else -> k.toString() }) {
                    onChange(when { k == '<' -> value.dropLast(1); op && value.isEmpty() -> value; op && value.last() in "\u00f7\u00d7\u2212+" -> value.dropLast(1) + k; k == '.' && '.' in value.takeLastWhile { it.isDigit() || it == '.' } -> value; value.length >= 18 -> value; else -> value + k })
                }.height(52.dp).clip(RoundedCornerShape(18.dp)).background(if (op) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest), Alignment.Center) {
                    if (k == '<') Icon(Icons.AutoMirrored.Outlined.Backspace, null) else Text(k.toString(), style = MaterialTheme.typography.titleLarge)
                }
            } } }
            TextButton(onClick = onDone, Modifier.fillMaxWidth()) { Text("Hide keypad") }
        }
    }
}

/** Today, yesterday, or any day. */
@Composable
fun DayPills(day: Long, future: Boolean = false, onChange: (Long) -> Unit) {
    val t = LifeLogic.today(); var open by remember { mutableStateOf(false) }; val quick = if (future) listOf(t to "Today", t + 1 to "Tomorrow", t + 7 to "In a week") else listOf(t to "Today", t - 1 to "Yesterday")
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { quick.forEach { (d, n) -> Pill(n, d == day) { onChange(d) } }; Pill(if (quick.any { it.first == day }) "Pick a day" else LifeLogic.dayLabel(day), quick.none { it.first == day }, Icons.Outlined.CalendarMonth) { open = true } }
    if (open) PickDay(day, { open = false }) { onChange(it); open = false }
}
