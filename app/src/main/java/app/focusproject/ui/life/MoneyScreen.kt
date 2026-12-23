package app.focusproject.ui.life

import app.focusproject.ui.LocalDay
import app.focusproject.ui.FollowToday
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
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
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifePeople
import app.focusproject.life.LifeText
import app.focusproject.life.MoneyMath
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.LocalMotion
import app.focusproject.ui.Sheet
import app.focusproject.ui.appear
import app.focusproject.ui.calendar.MonthBar
import app.focusproject.ui.counted
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/** Everything the Money pages read, worked out once for all of them. */
class MoneyData(val items: List<LifeItem>, val tx: List<MoneyTx>) {
    val wallets = items.filter { it.kind == LifeKind.WALLET }
    val cats = items.filter { it.kind == LifeKind.CATEGORY }
    val cat = cats.associateBy { it.id }
    val wallet = wallets.associateBy { it.id }
    val people = LifePeople.people(items)
    val months: Map<YearMonth, List<MoneyTx>> by lazy { tx.groupBy { YearMonth.from(LifeLogic.date(it.day)) } }
    val dues by lazy { LifeLogic.dues(items).filter { it.day != null }.sortedBy { it.day } }
    val budgets by lazy { MoneyMath.budgets(items, tx) }
    /** Balances in one pass over the payments, whatever the number of wallets. */
    val balances: Map<String, Double> by lazy {
        val b = HashMap<String, Double>(); wallets.forEach { b[it.id] = it.amount }
        tx.forEach { t -> b[t.walletId]?.let { v -> b[t.walletId] = v + if (t.kind == Tx.INCOME) t.amount else -t.amount }; if (t.kind == Tx.TRANSFER) t.toWalletId?.let { w -> b[w]?.let { v -> b[w] = v + t.amount } } }
        b
    }
    val total get() = wallets.filter { !it.flag }.sumOf { balances[it.id] ?: 0.0 }
}
@Composable fun rememberMoney(vm: AppViewModel): MoneyData { val items by vm.app.life.items.collectAsState(); val tx by vm.app.life.tx.collectAsState(); return remember(items, tx, LocalDay.current) { MoneyData(items, tx) } }

/** Pages of Money that open on their own, from the overview, from Planning, the round ball or a widget. */
internal val moneyPages = listOf("Reports", "Budgets", "Bills", "Subscriptions", "Debts", "Wallets", "Categories")

/**
 * Money: an overview, the payments of a month, and what is planned. Each opens the page behind it (reports, budgets,
 * bills, subscriptions, debts, wallets, categories), so nothing is a tab in a long row of tabs.
 */
@Composable
fun MoneyScreen(vm: AppViewModel, nav: NavHostController, startTab: String = "", startAdd: Boolean = false) {
    LaunchedEffect(Unit) { vm.app.life.seedMoney() }
    if (startTab in moneyPages) { MoneyPage(vm, nav, startTab); return }
    val m = rememberMoney(vm); val prefs = vm.app.prefs
    var tab by rememberSaveable { mutableIntStateOf(if (startTab == "Transactions") 1 else if (startTab == "Planning") 2 else 0) }
    var month by rememberSaveable(stateSaver = monthSaver) { mutableStateOf(YearMonth.now()) }
    FollowToday(month, { YearMonth.from(it) }) { month = it }
    var filter by remember { mutableStateOf(TxFilter()) }
    var edit by rememberOpenTx(); var add by rememberSaveable { mutableStateOf(false) }
    var added by rememberSaveable { mutableStateOf(!startAdd) }
    LaunchedEffect(Unit) { if (!added) { added = true; add = true } }
    LifeScaffold("Money", nav, settings = LifeArea.MONEY, actions = { IconButton(onClick = { prefs.moneyHidden = !prefs.moneyHidden }) { Icon(if (LocalHideMoney.current) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (LocalHideMoney.current) "Show amounts" else "Hide amounts") } },
        fab = { FloatingActionButton(onClick = { add = true }, containerColor = LifeArea.MONEY.color, contentColor = Color.White) { Icon(Icons.Outlined.Add, "Add") } }) { pad ->
        Column(Modifier.padding(pad)) {
            Segments(listOf("Overview", "Transactions", "Planning"), tab, tint = LifeArea.MONEY.color) { tab = it }
            Sliding(tab) { t -> when (t) {
                0 -> Overview(vm, nav, m, onAll = { w -> filter = TxFilter(wallet = w); month = YearMonth.now(); tab = 1 }, onPlan = { tab = 2 }) { edit = it }
                1 -> Payments(nav, m, month, { month = it }, filter, { filter = it }) { edit = it }
                else -> Planning(vm, nav, m)
            } }
        }
    }
    if (add || edit != null) TxDialog(vm, edit, m.wallets, m.cats, startWallet = filter.wallet) { add = false; edit = null }
}
internal val monthSaver = androidx.compose.runtime.saveable.Saver<YearMonth, String>({ it.toString() }, { YearMonth.parse(it) })

/** Changes a view for the one beside it, moving the way the switch above it moved. Each keeps its own scrolling. */
@Composable
fun Sliding(at: Int, content: @Composable (Int) -> Unit) {
    val ms = (LocalMotion.current * 480).toInt(); val kept = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    AnimatedContent(at, Modifier.fillMaxSize(), transitionSpec = { val d = if (targetState > initialState) 1 else -1; (slideInHorizontally(tween(ms)) { d * it / 4 } + fadeIn(tween(ms))) togetherWith (slideOutHorizontally(tween(ms)) { -d * it / 4 } + fadeOut(tween(ms / 2))) }, label = "views") { t -> kept.SaveableStateProvider(t) { content(t) } }
}

// ---------------------------------------------------------------------------------------------------------------- overview

@Composable
private fun Overview(vm: AppViewModel, nav: NavHostController, m: MoneyData, onAll: (String?) -> Unit, onPlan: () -> Unit, onEdit: (MoneyTx) -> Unit) {
    val now = YearMonth.now(); val (from, to) = LifeLogic.period("MONTH", LocalDate.now()); val today = LifeLogic.today()
    val parts = categoryParts(remember(m) { LifeLogic.byCategory(m.items, m.tx, from, to) }, m.cat)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        item(key = "total") { TotalCard(m, Modifier.appear(0)) }
        item(key = "trend") { MoneyCard("Spending", Modifier.appear(1), "Report", { nav.navigate("life/money?tab=Reports") }) { SpendingTrend(m) } }
        if (parts.isNotEmpty()) item(key = "where") { MoneyCard("Where it went", Modifier.appear(2), "Report", { nav.navigate("life/money?tab=Reports") }) {
            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) { Donut(parts) { Text("This month", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(cash(parts.sumOf { it.value }), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1) } }
            PartRows(parts) { p -> nav.navigate("life/money?tab=Reports") }
        } }
        item(key = "wallets") { MoneyCard("Wallets", Modifier.appear(3), "Manage", { nav.navigate("life/money?tab=Wallets") }) { m.wallets.take(5).forEachIndexed { i, w -> if (i > 0) CardLine(); MoneyRow(w.title, if (w.flag) "Not in the total" else "", cash(m.balances[w.id] ?: 0.0), onClick = { onAll(w.id) }) { AreaDot(walletIcon(w), walletColor(w), 40) } } } }
        val next = m.dues.filter { it.day!! <= today + 14 }.take(3)
        if (next.isNotEmpty()) item(key = "next") { MoneyCard("Next payments", Modifier.appear(4), "Planning", onPlan) { next.forEachIndexed { i, d -> if (i > 0) CardLine(); DueRow(vm, m, d) { nav.navigate("life/money?tab=${if (d.kind == LifeKind.BILL) "Bills" else "Subscriptions"}") } } } }
        item(key = "recent") { MoneyCard("Latest", Modifier.appear(5), "See all", { onAll(null) }) {
            if (m.tx.isEmpty()) Hint("No payments yet. Tap + to add one, or tell the assistant: \"spent 450 on dinner\".")
            m.tx.take(5).forEachIndexed { i, t -> if (i > 0) CardLine(); TxRow(t, m.cat, m.wallet, day = true) { onEdit(t) } }
        } }
    }
}

/** The balance on the colour of Money, with this month's money in and out under it. */
@Composable
internal fun TotalCard(m: MoneyData, modifier: Modifier = Modifier) {
    val (from, to) = LifeLogic.period("MONTH", LocalDate.now()); val safe = remember(m) { LifeLogic.safePerDay(m.items, m.tx) }
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp).clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(Color(0xFF065F46), Color(0xFF0B8043)))).padding(20.dp)) {
        Text("Total balance", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f))
        Text(cash(counted(m.total)), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
        Gap(14)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.13f)).padding(horizontal = 14.dp, vertical = 10.dp)) {
            @Composable fun part(name: String, v: String, icon: androidx.compose.ui.graphics.vector.ImageVector, w: Modifier) = Column(w) {
                Row(verticalAlignment = Alignment.CenterVertically) { Icon(icon, null, Modifier.size(14.dp), tint = Color.White.copy(alpha = 0.85f)); Text(" $name", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f), maxLines = 1) }
                Text(v, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            part("In this month", cash(LifeLogic.income(m.tx, from, to)), Icons.Outlined.SouthWest, Modifier.weight(1f)); part("Out", cash(LifeLogic.spent(m.tx, null, from, to)), Icons.Outlined.NorthEast, Modifier.weight(1f))
            if (safe != null) part("Safe a day", cash(safe.coerceAtLeast(0.0)), Icons.Outlined.VerifiedUser, Modifier.weight(1f))
        }
    }
}

/** This month's spending against the last one's at the same day, and the line of both. */
@Composable
internal fun SpendingTrend(m: MoneyData, modifier: Modifier = Modifier) {
    val now = YearMonth.now(); val today = LocalDate.now()
    val a = remember(m) { MoneyMath.running(m.tx, now, today.toEpochDay()) }; val b = remember(m) { MoneyMath.running(m.tx, now.minusMonths(1)) }
    val spent = a.lastOrNull() ?: 0.0; val then = b.getOrNull(today.dayOfMonth - 1) ?: b.lastOrNull() ?: 0.0
    Column(modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(cash(counted(spent)), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            if (then > 0) { val d = Math.round((spent - then) / then * 100); Text(if (d == 0L) "  as last month by now" else "  ${Math.abs(d)}% ${if (d > 0) "more" else "less"} than last month by now", Modifier.padding(bottom = 5.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Gap(6)
        if (a.any { it > 0 } || b.any { it > 0 }) TrendChart(a, b, "This month" to "Last month", chartOut) { "${it + 1}" } else Text("The line of your spending appears here with the first payment.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------------------------------------------------------------------------------------------------------- transactions

data class TxFilter(val wallet: String? = null, val category: String? = null, val mark: String = "", val person: String = "", val query: String = "") {
    val count get() = listOf(wallet != null, category != null, mark.isNotEmpty(), person.isNotEmpty()).count { it }
    fun of(tx: List<MoneyTx>, m: MoneyData): List<MoneyTx> {
        val inside = category?.let { LifeLogic.childrenOf(m.cats, it) }; val p = person.takeIf { it.isNotEmpty() }?.let { n -> m.people.firstOrNull { it.title == n } }; val names = LifePeople.names(m.people); val q = query.trim()
        return tx.filter { t -> (wallet == null || t.walletId == wallet || t.toWalletId == wallet) && (inside == null || t.categoryId in inside) && (mark.isEmpty() || (mark == "avoidable" && t.avoidable) || (mark == "waste" && t.waste) || (mark == "none" && t.categoryId == null && t.kind != Tx.TRANSFER && t.debtId == null)) &&
            (person.isEmpty() || (p != null && p.id in names.inPayment(t)) || t.person.contains(person, true)) && (q.isEmpty() || listOf(t.note, t.person, t.eventTag, LifeLogic.categoryPath(m.cat, t.categoryId), m.wallet[t.walletId]?.title.orEmpty()).any { it.contains(q, true) } || LifeLogic.money(t.amount).replace(",", "").startsWith(q.replace(",", ""))) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Payments(nav: NavHostController, m: MoneyData, month: YearMonth, onMonth: (YearMonth) -> Unit, filter: TxFilter, onFilter: (TxFilter) -> Unit, onEdit: (MoneyTx) -> Unit) {
    var searching by rememberSaveable { mutableStateOf(false) }; var filtering by remember { mutableStateOf(false) }
    val all = searching && filter.query.isNotBlank()
    // A search looks through every month; otherwise it is one month at a time.
    val shown = remember(m, month, filter, all) { filter.of(if (all) m.tx else m.months[month].orEmpty(), m).take(600) }
    val days = remember(shown) { shown.groupBy { it.day }.toSortedMap(compareByDescending { it }).toList() }
    Column {
        MonthBar(month, onMonth, Modifier.padding(horizontal = 4.dp)) {
            IconButton(onClick = { searching = !searching; if (!searching) onFilter(filter.copy(query = "")) }) { Icon(if (searching) Icons.Outlined.SearchOff else Icons.Outlined.Search, if (searching) "Stop searching" else "Search payments") }
            IconButton(onClick = { filtering = true }) { BadgedBox(badge = { if (filter.count > 0) Badge { Text("${filter.count}") } }) { Icon(Icons.Outlined.FilterList, "Filter") } }
        }
        AnimatedVisibility(searching) { Surface(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) { Writing(filter.query, { onFilter(filter.copy(query = it.replace("\n", ""))) }, "Note, person, category, event, amount", singleLine = true, icon = Icons.Outlined.Search) } }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
            item(key = "sum") {
                if (filter.count > 0) FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    @Composable fun chip(t: String, off: TxFilter) = InputChip(true, { onFilter(off) }, { Text(t) }, trailingIcon = { Icon(Icons.Outlined.Close, "Remove", Modifier.size(16.dp)) })
                    filter.wallet?.let { chip(m.wallet[it]?.title ?: "Wallet", filter.copy(wallet = null)) }; filter.category?.let { chip(m.cat[it]?.title ?: "Category", filter.copy(category = null)) }
                    if (filter.mark.isNotEmpty()) chip(marks.first { it.first == filter.mark }.second, filter.copy(mark = "")); if (filter.person.isNotEmpty()) chip(filter.person, filter.copy(person = ""))
                }
                val inn = shown.filter { it.kind == Tx.INCOME && !it.excluded }.sumOf { it.amount }; val out = shown.filter { it.kind == Tx.EXPENSE && !it.excluded }.sumOf { it.amount }
                Surface(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) { Row(Modifier.padding(vertical = 14.dp)) {
                    @Composable fun part(n: String, v: String, c: Color, w: Modifier) = Column(w, horizontalAlignment = Alignment.CenterHorizontally) { Text(n, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(v, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = c, maxLines = 1) }
                    @Composable fun line() = Box(Modifier.width(1.dp).height(34.dp).align(Alignment.CenterVertically).background(MaterialTheme.colorScheme.outlineVariant))
                    part("In", cash(inn), if (inn > 0) moneyIn else Color.Unspecified, Modifier.weight(1f)); line(); part("Out", cash(out), Color.Unspecified, Modifier.weight(1f)); line(); part("Left over", cash(inn - out), Color.Unspecified, Modifier.weight(1f))
                } }
            }
            if (days.isEmpty()) item(key = "none") { Empty(Icons.Outlined.ReceiptLong, if (all) "Nothing found" else if (filter.count > 0) "Nothing fits this filter" else "Nothing in ${month.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault())}", if (all || filter.count > 0) "" else "Tap + to add a payment, or tell the assistant: \"spent 450 on dinner\".") }
            items(days, key = { "d${it.first}" }) { (day, list) -> DayCard(day, list, m, { nav.navigate("life/day/$day") }, { p -> nav.navigate("life/person/${p.id}") }, onEdit) }
        }
    }
    if (filtering) FilterSheet(m, filter, onFilter) { filtering = false }
}

private val marks = listOf("avoidable" to "Avoidable", "waste" to "Waste", "none" to "Without a category")

/** The payments of one day on a card, under its date. */
@Composable
private fun DayCard(day: Long, list: List<MoneyTx>, m: MoneyData, onDay: () -> Unit, onPerson: (LifeItem) -> Unit, onEdit: (MoneyTx) -> Unit) {
    val d = LifeLogic.date(day)
    Surface(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column {
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Open this day", onClick = onDay).padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${d.dayOfMonth}", Modifier.width(42.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(LifeLogic.dayLabel(day).takeIf { ' ' !in it } ?: d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()), style = MaterialTheme.typography.labelLarge)
                    Text(d.month.getDisplayName(TextStyle.FULL, Locale.getDefault()) + if (d.year != LocalDate.now().year) " ${d.year}" else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(cash(MoneyMath.net(list)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            CardLine(0.dp)
            list.forEachIndexed { i, t -> if (i > 0) CardLine(); TxRow(t, m.cat, m.wallet, onLong = LifePeople.names(m.people).inPayment(t).values.firstOrNull()?.let { p -> { onPerson(p) } }) { onEdit(t) } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(m: MoneyData, f: TxFilter, onFilter: (TxFilter) -> Unit, onDone: () -> Unit) {
    var x by remember { mutableStateOf(f) }
    fun set(n: TxFilter) { x = n; onFilter(n) }
    Sheet(onDone) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text("Show only", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge); if (x.count > 0) TextButton(onClick = { set(TxFilter(query = x.query)) }) { Text("Everything") }; TextButton(onClick = onDone) { Text("Done") } }
            LazyColumn {
                item {
                    @Composable fun group(t: String) = Text(t, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleSmall)
                    if (m.wallets.size > 1) { group("Wallet"); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { m.wallets.forEach { w -> FilterChip(x.wallet == w.id, { set(x.copy(wallet = if (x.wallet == w.id) null else w.id)) }, { Text(w.title) }, leadingIcon = { Icon(walletIcon(w), null, Modifier.size(18.dp)) }) } } }
                    group("Marked"); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { marks.forEach { (k, n) -> FilterChip(x.mark == k, { set(x.copy(mark = if (x.mark == k) "" else k)) }, { Text(n) }) } }
                    val who = remember(m) { val names = LifePeople.names(m.people); val ids = HashSet<String>(); m.tx.forEach { ids += names.inPayment(it).keys }; m.people.filter { it.id in ids }.take(12) }
                    if (who.isNotEmpty()) { group("With"); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { who.forEach { p -> FilterChip(x.person == p.title, { set(x.copy(person = if (x.person == p.title) "" else p.title)) }, { Text(p.title) }) } } }
                    group("Category")
                }
                items(m.cats.filter { it.ref == null }.chunked(4)) { r -> Row(Modifier.fillMaxWidth()) { r.forEach { c -> CatTile(c, m.cat, x.category == c.id, Modifier.weight(1f), 42) { set(x.copy(category = if (x.category == c.id) null else c.id)) } }; repeat(4 - r.size) { Spacer(Modifier.weight(1f)) } } }
            }
        }
    }
}

/** What a page shows when there is nothing on it yet. */
@Composable
fun Empty(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String = "", tint: Color = MaterialTheme.colorScheme.onSurfaceVariant, action: String = "", onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AreaDot(icon, tint, 72); Gap(14)
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (text.isNotBlank()) Text(text, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (action.isNotBlank()) FilledTonalButton(onClick = onAction, Modifier.padding(top = 14.dp)) { Text(action) }
    }
}

// ---------------------------------------------------------------------------------------------------------------- planning

@Composable
private fun Planning(vm: AppViewModel, nav: NavHostController, m: MoneyData) {
    val today = LifeLogic.today(); val whole = remember(m) { MoneyMath.whole(m.budgets) }
    fun go(p: String) = nav.navigate("life/money?tab=$p")
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        item(key = "budget") { MoneyCard("Budget", Modifier.appear(0), if (whole == null) "" else "All budgets", if (whole == null) null else ({ go("Budgets") })) {
            if (whole == null) Empty(Icons.Outlined.Savings, "No budget yet", "Set how much a month may cost, in all or for one category, and see every day what is left.", LifeArea.MONEY.color, "Set a budget") { go("Budgets") }
            else { BudgetArc(whole, Modifier.padding(top = 8.dp)); Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp)) {
                @Composable fun part(v: String, n: String) = Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Text(v, style = MaterialTheme.typography.titleMedium, maxLines = 1); Text(n, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                part(cash(whole.limit), "budget"); part(cash(whole.perDay), "a day from now"); part("${whole.daysLeft}", if (whole.daysLeft == 1L) "day left" else "days left")
            } }
        } }
        val next = m.dues.filter { it.day!! <= today + 31 }.take(4)
        item(key = "next") { MoneyCard("Next payments", Modifier.appear(1)) {
            if (next.isEmpty()) Hint("Nothing is due in the next month. Bills and subscriptions you add show here before they are due.")
            next.forEachIndexed { i, d -> if (i > 0) CardLine(); DueRow(vm, m, d) { go(if (d.kind == LifeKind.BILL) "Bills" else "Subscriptions") } }
        } }
        item(key = "doors") { MoneyCard(null, Modifier.appear(2)) {
            val bills = m.items.filter { it.kind == LifeKind.BILL && it.tag != "DONE" }; val subs = m.items.filter { it.kind == LifeKind.SUBSCRIPTION && !it.flag }; val debts = m.items.filter { it.kind == LifeKind.DEBT && !it.flag }
            val owed = debts.filter { it.tag == "OWED" }.sumOf { LifeLogic.debtOpen(it, m.tx) }; val owe = debts.filter { it.tag == "OWE" }.sumOf { LifeLogic.debtOpen(it, m.tx) }
            DoorRow(Icons.Outlined.Savings, "Budgets", if (m.budgets.isEmpty()) "How much a month may cost" else m.budgets.count { it.used >= 1f }.let { if (it == 0) "All within their limit" else "$it over the limit" }, lookColor(1), "${m.budgets.size}".takeIf { m.budgets.isNotEmpty() }.orEmpty()) { go("Budgets") }; CardLine()
            DoorRow(Icons.Outlined.EventRepeat, "Bills", if (bills.isEmpty()) "Rent, phone, salary" else "${bills.size} repeating", lookColor(0), if (bills.isEmpty()) "" else cash(bills.filter { !it.flag }.sumOf { LifeLogic.monthly(it) }) + " / mo") { go("Bills") }; CardLine()
            DoorRow(Icons.Outlined.Autorenew, "Subscriptions", if (subs.isEmpty()) "What renews by itself" else "${subs.size} running", lookColor(6), if (subs.isEmpty()) "" else cash(subs.sumOf { LifeLogic.monthly(it) }) + " / mo") { go("Subscriptions") }; CardLine()
            DoorRow(Icons.Outlined.Handshake, "Debts and loans", if (debts.isEmpty()) "Who owes whom" else listOfNotNull(owed.takeIf { it > 0 }?.let { "${cash(it)} owed to you" }, owe.takeIf { it > 0 }?.let { "you owe ${cash(it)}" }).joinToString(", "), lookColor(7)) { go("Debts") }; CardLine()
            DoorRow(Icons.Outlined.Category, "Categories", "Names, pictures and colours", lookColor(2)) { go("Categories") }
        } }
    }
}

/** A bill or renewal that is coming, with the button that pays it. */
@Composable
internal fun DueRow(vm: AppViewModel, m: MoneyData, d: LifeItem, onClick: () -> Unit) {
    val gap = d.day!! - LifeLogic.today(); val income = LifeLogic.isIncome(d)
    MoneyRow(d.title, "", cash(d.amount), when { gap < -1 -> "${-gap} days late"; gap == -1L -> "a day late"; gap == 0L -> "today"; gap == 1L -> "tomorrow"; gap < 15 -> "in $gap days"; else -> LifeLogic.dayLabel(d.day) },
        ink = if (income) moneyIn else Color.Unspecified, underInk = if (gap < 0 && !income) MaterialTheme.colorScheme.error else Color.Unspecified, onClick = onClick, trailing = {
            IconButton(onClick = { vm.run { vm.app.life.payBill(d); vm.toast("${d.title} ${if (income) "received" else "paid"}") } }, Modifier.padding(start = 4.dp)) { Icon(Icons.Outlined.CheckCircle, if (income) "Mark received" else "Mark paid", tint = LifeArea.MONEY.ink) }
        }) { m.cat[d.extra]?.let { CatIcon(it, m.cat, 40) } ?: AreaDot(if (d.kind == LifeKind.BILL) Icons.Outlined.EventRepeat else Icons.Outlined.Autorenew, lookColor(if (d.kind == LifeKind.BILL) 0 else 6), 40) }
}
