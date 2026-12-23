package app.focusproject.ui.life

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import app.focusproject.data.newId
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifePeople
import app.focusproject.life.LifeQuick
import app.focusproject.life.LifeText
import app.focusproject.life.MoneyLook
import app.focusproject.life.MoneyMath
import app.focusproject.notes.Attachments
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.FieldMic
import app.focusproject.ui.LocalMotion
import app.focusproject.ui.Sheet
import app.focusproject.ui.calendar.DayPicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The page for money moving: the amount on keys of its own that also add up, the category as a picture to tap, and the
 * rest a line each. Everything can be changed later, the date too.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TxDialog(vm: AppViewModel, existing: MoneyTx?, wallets: List<LifeItem>, cats: List<LifeItem>, defaultDay: Long? = null, person: String = "", startWallet: String? = null, onDone: () -> Unit) {
    val life = vm.app.life; val prefs = vm.app.prefs; val context = LocalContext.current; val focus = LocalFocusManager.current
    val all by life.tx.collectAsState(); val items by life.items.collectAsState(); val people = remember(items) { LifePeople.people(items) }
    var kind by rememberSaveable { mutableStateOf(existing?.kind ?: Tx.EXPENSE) }
    var amount by rememberSaveable { mutableStateOf(existing?.amount?.let { LifeLogic.money(it).replace(",", "") } ?: "") }
    var wallet by rememberSaveable { mutableStateOf(existing?.walletId ?: startWallet ?: prefs.moneyWallet.takeIf { id -> wallets.any { it.id == id } } ?: wallets.firstOrNull()?.id) }
    var toWallet by rememberSaveable { mutableStateOf(existing?.toWalletId) }
    var cat by rememberSaveable { mutableStateOf(existing?.categoryId) }
    var day by rememberSaveable { mutableStateOf(existing?.day ?: defaultDay ?: LifeLogic.today()) }
    var note by rememberSaveable { mutableStateOf(existing?.note.orEmpty().lines().filterNot { LifeText.isMedia(it) }.joinToString("\n").trim()) }
    var photos by rememberSaveable { mutableStateOf(LifeText.pictures(existing?.note.orEmpty())) }
    var who by rememberSaveable { mutableStateOf(existing?.person ?: person) }
    var event by rememberSaveable { mutableStateOf(existing?.eventTag ?: "") }
    var excluded by rememberSaveable { mutableStateOf(existing?.excluded ?: false) }
    var avoidable by rememberSaveable { mutableStateOf(existing?.avoidable ?: false) }
    var waste by rememberSaveable { mutableStateOf(existing?.waste ?: false) }
    // Until a category is picked by hand, the one used before for the same words is filled in.
    var picked by rememberSaveable { mutableStateOf(existing != null) }
    var keys by rememberSaveable { mutableStateOf(existing == null) }
    var more by rememberSaveable { mutableStateOf(existing != null && (existing.eventTag.isNotBlank() || existing.excluded)) }
    var open by rememberSaveable { mutableStateOf("") }
    val job = rememberAiJob(vm)
    val byId = remember(cats) { cats.associateBy { it.id } }
    val sum = MoneyMath.eval(amount)
    val type = if (kind == Tx.INCOME) Tx.INCOME else Tx.EXPENSE
    val own = remember(cats, type) { cats.filter { it.tag == type } }
    val tint = when (kind) { Tx.INCOME -> moneyIn; Tx.TRANSFER -> lookColor(0); else -> chartOut }
    LaunchedEffect(note, kind) {
        if (picked || note.length < 3 || kind == Tx.TRANSFER) return@LaunchedEffect
        val guess = withContext(Dispatchers.Default) { LifeLogic.guessCategory(LifeText.plain(note), kind, all) ?: MoneyLook.guess(note)?.let { l -> own.firstOrNull { MoneyLook.of(it, byId).icon == l.icon }?.id } }
        if (!picked && guess != null) cat = guess
    }
    fun words(p: String) {
        val d = (LifeQuick.local(p, items, all) ?: LifeQuick.local("spent $p", items, all))?.tx
        if (d == null) { note = listOf(note, p).filter { it.isNotBlank() }.joinToString(" "); return }
        kind = d.kind; amount = LifeLogic.money(d.amount).replace(",", ""); note = d.note.replaceFirstChar { it.uppercase() }; day = d.day; wallet = d.walletId; if (d.person.isNotBlank()) who = d.person; d.categoryId?.let { cat = it; picked = true }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(6)) { uris -> if (uris.isNotEmpty()) vm.run { uris.forEach { photos = photos + Attachments.importImage(context, it) } } }
    fun read(src: String) = job.start { ai ->
        val r = ai.receipt(Attachments.file(context, src) ?: error("The picture could not be read"), cats)
        if (r.amount > 0) amount = LifeLogic.money(r.amount).replace(",", ""); note = listOf(note, r.shop, r.lines).filter { it.isNotBlank() }.joinToString("\n"); day = r.day; r.category?.let { cat = it; picked = true }; kind = Tx.EXPENSE
    }
    fun built(): MoneyTx = (existing ?: MoneyTx(kind = kind, walletId = wallet!!, amount = sum!!, day = day)).copy(kind = kind, walletId = wallet!!, toWalletId = if (kind == Tx.TRANSFER) toWallet else null, categoryId = if (kind == Tx.TRANSFER) null else cat, amount = sum!!, day = day,
        note = (listOf(note.trim()) + photos.map { LifeText.pictureLine(it) }).filter { it.isNotBlank() }.joinToString("\n"), person = who.split(',').map { it.trim().removePrefix("@") }.filter { it.isNotEmpty() }.joinToString(", "), eventTag = event.trim().removePrefix("#"),
        excluded = excluded, avoidable = kind == Tx.EXPENSE && avoidable, waste = kind == Tx.EXPENSE && waste)
    val ready = sum != null && sum > 0 && wallet != null && (kind != Tx.TRANSFER || (toWallet != null && toWallet != wallet))
    Editor(if (existing == null) "New transaction" else "Edit transaction", onDone, canSave = ready, tint = tint, state = listOf(kind, amount, wallet, toWallet, cat, day, note, photos, who, event, excluded, avoidable, waste),
        onSave = { val t = built(); if (existing == null) prefs.moneyWallet = t.walletId; vm.run { life.putTx(t) }; onDone() },
        actions = {
            if (existing != null) Box {
                IconButton(onClick = { open = "menu" }) { Icon(Icons.Outlined.MoreVert, "More") }
                DropdownMenu(open == "menu", { open = "" }) {
                    DropdownMenuItem({ Text("Same again today") }, { open = ""; if (ready) { val t = built(); vm.run { life.putTx(t.copy(billId = null, debtId = null, id = newId(), day = LifeLogic.today(), createdAt = System.currentTimeMillis())) }; onDone() } }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) })
                    if (kind != Tx.TRANSFER && existing.billId == null) DropdownMenuItem({ Text("Repeats every month") }, { open = ""; if (ready) { val t = built(); val next = LifeLogic.date(t.day).plusMonths(1).toEpochDay()
                        vm.run { val b = life.put(LifeItem(kind = LifeKind.BILL, title = LifeText.plain(t.note).lineSequence().firstOrNull { it.isNotBlank() }?.take(40) ?: byId[t.categoryId]?.title ?: "Payment", amount = t.amount, day = next, tag = "MONTHLY", ref = t.walletId, extra = t.categoryId.orEmpty(), flag = t.kind == Tx.INCOME)); life.putTx(t.copy(billId = b.id)); vm.toast("Next on ${LifeLogic.dayWords(next)}. It is under Bills in Planning.") }; onDone() } }, leadingIcon = { Icon(Icons.Outlined.EventRepeat, null) })
                    DropdownMenuItem({ Text("Delete", color = MaterialTheme.colorScheme.error) }, { open = "delete" }, leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) })
                }
            }
        },
        bottom = { val ms = (LocalMotion.current * 400).toInt(); AnimatedVisibility(keys, enter = expandVertically(androidx.compose.animation.core.tween(ms)), exit = shrinkVertically(androidx.compose.animation.core.tween(ms))) { AmountKeys(amount, tint, { amount = it }) { keys = false } } }) {
        Segments(listOf("Expense", "Income", "Transfer"), when (kind) { Tx.INCOME -> 1; Tx.TRANSFER -> 2; else -> 0 }, tint = tint) { i -> val k = listOf(Tx.EXPENSE, Tx.INCOME, Tx.TRANSFER)[i]; if (k != kind) { kind = k; cat = null; picked = false } }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).clickable(onClickLabel = "Change the amount") { focus.clearFocus(); keys = true }.padding(horizontal = 14.dp, vertical = 10.dp).semantics { contentDescription = "Amount " + amount.ifBlank { "0" } }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (LifeLogic.sign.isNotBlank()) Text(LifeLogic.sign.trim() + " ", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(amount.ifBlank { "0" }.replace('*', '\u00D7').replace('/', '\u00F7'), style = if (amount.length > 10) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.displayMedium, fontWeight = FontWeight.SemiBold, color = if (amount.isBlank()) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.StartEllipsis)
                    if (keys) Box(Modifier.padding(start = 4.dp).size(2.dp, 34.dp).background(tint))
                }
                if (amount.drop(1).any { it in "+-*/" } && sum != null) Text("= " + LifeLogic.cash(sum), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FieldMic { words(it) }
        }
        if (kind != Tx.TRANSFER) {
            val quick = remember(own, all, cat) { val often = MoneyMath.often(all, kind, own.map { it.id }.toSet(), 4); (listOfNotNull(cat) + often + own.filter { it.ref == null }.map { it.id }).distinct().take(4).mapNotNull { byId[it] } }
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
                quick.forEach { c -> CatTile(c, byId, c.id == cat, Modifier.weight(1f)) { cat = if (cat == c.id) null else c.id; picked = true } }
                Tile("All", Icons.Outlined.Apps, MaterialTheme.colorScheme.onSurfaceVariant, false, Modifier.weight(1f)) { focus.clearFocus(); open = "category" }
            }
        }
        EditLine()
        val w = wallets.firstOrNull { it.id == wallet }
        EditRow(walletIcon(w), if (kind == Tx.TRANSFER) "From" else "Wallet", value = w?.title ?: "Choose", tint = walletColor(w), onClick = { open = "wallet" })
        if (kind == Tx.TRANSFER) { EditLine(); val t = wallets.firstOrNull { it.id == toWallet }; EditRow(if (t == null) Icons.Outlined.AccountBalanceWallet else walletIcon(t), "To", value = t?.title ?: "Choose", tint = if (t == null) MaterialTheme.colorScheme.onSurfaceVariant else walletColor(t), onClick = { open = "to" }) }
        EditLine()
        EditRow(Icons.Outlined.CalendarToday, "Date", value = LifeLogic.dayLabel(day), onClick = { focus.clearFocus(); open = "day" })
        EditLine()
        Writing(note, { note = it }, "Note, @ for people", Modifier.onFocusChanged { if (it.isFocused) keys = false }, icon = Icons.Outlined.Notes)
        if (sum == null) remember(note) { Regex("(?<![\\p{L}\\p{N}])\\d[\\d,]*(?:\\.\\d{1,2})?(?![\\p{L}\\p{N}])").find(note)?.value?.replace(",", "") }?.let { n -> AssistChip(onClick = { amount = n; note = note.replace(Regex("\\s*" + Regex.escape(n) + "\\s*"), " ").trim() }, label = { Text("Use $n as the amount") }, modifier = Modifier.padding(start = 60.dp)) }
        if (existing == null && note.isBlank() && kind != Tx.TRANSFER) {
            // What is paid again and again, one tap each.
            val again = remember(kind) { all.filter { it.kind == kind && it.note.isNotBlank() && '\n' !in it.note && it.billId == null && it.day > LifeLogic.today() - 120 }.groupBy { it.note.trim().lowercase() }.values.filter { it.size > 1 }.sortedByDescending { it.size }.take(4).map { l -> l.maxBy { it.day } } }
            if (again.isNotEmpty()) FlowRow(Modifier.padding(start = 60.dp, end = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { again.forEach { r -> AssistChip(onClick = { note = r.note; cat = r.categoryId; wallet = r.walletId; if (amount.isBlank()) amount = LifeLogic.money(r.amount).replace(",", ""); who = r.person; picked = true }, label = { Text("${LifeText.plain(r.note).take(20)}  ${LifeLogic.money(r.amount)}") }) } }
        }
        if (job.busy) Text("Working", Modifier.padding(start = 60.dp), style = MaterialTheme.typography.bodySmall)
        else if (cat == null && note.isNotBlank() && kind != Tx.TRANSFER && app.focusproject.life.LifeAi(vm.app).ready) TextButton(onClick = { job.start { ai -> ai.category(LifeText.plain(note), sum ?: 0.0, kind, cats)?.let { cat = it.id; picked = true } ?: vm.toast("No category fits that note") } }, Modifier.padding(start = 48.dp)) { Text("Pick category with AI") }
        EditLine()
        // Whoever the note mentions is on this payment too, and on that person's page.
        val said = remember(note, people) { if ('@' in note) LifePeople.find(note, people).mapNotNull { it.person?.title } else emptyList() }
        val names = (who.split(',').map { it.trim().removePrefix("@") }.filter { it.isNotEmpty() } + said).distinctBy { it.lowercase() }
        EditRow(Icons.Outlined.PersonOutline, "With", value = if (names.isEmpty()) "Nobody" else names.joinToString(", "), onClick = { focus.clearFocus(); open = "people" })
        EditLine()
        EditRow(Icons.Outlined.PhotoCamera, "Photo or receipt", value = if (photos.isEmpty()) "Add" else "${photos.size}", onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
        if (photos.isNotEmpty()) Row(Modifier.padding(start = 60.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { photos.take(4).forEach { p -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Thumb(p, "Receipt", Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)), 240)
            Row { if (existing == null && !job.busy) Icon(Icons.Outlined.DocumentScanner, "Read this receipt", Modifier.clip(CircleShape).clickable { read(p) }.padding(6.dp).size(20.dp), tint = MaterialTheme.colorScheme.primary); Icon(Icons.Outlined.Close, "Take this photo off", Modifier.clip(CircleShape).clickable { photos = photos - p }.padding(6.dp).size(20.dp)) }
        } } }
        if (kind == Tx.EXPENSE) { EditLine(); Row(Modifier.padding(start = 60.dp, end = 16.dp, top = 6.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(avoidable, { avoidable = !avoidable; if (avoidable) waste = false }, label = { Text("Avoidable") }); FilterChip(waste, { waste = !waste; if (waste) avoidable = false }, label = { Text("Waste") })
        } }
        EditLine()
        EditRow(if (more) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, if (more) "Less" else "Event, reports", onClick = { more = !more })
        if (more) {
            Writing(event, { event = it.replace("\n", "") }, "Event or trip, to see what it cost in all", Modifier.onFocusChanged { if (it.isFocused) keys = false }, singleLine = true, icon = Icons.Outlined.Luggage)
            val tags = remember { all.sortedByDescending { it.day }.map { it.eventTag }.filter { it.isNotBlank() }.distinct().take(5) }
            if (event.isBlank() && tags.isNotEmpty()) FlowRow(Modifier.padding(start = 60.dp, end = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { tags.forEach { t -> AssistChip(onClick = { event = t }, label = { Text(t) }) } }
            EditRow(Icons.Outlined.PieChartOutline, "Leave out of reports", onClick = { excluded = !excluded }) { androidx.compose.material3.Switch(excluded, { excluded = it }) }
        }
        Spacer(Modifier.height(24.dp))
    }
    when (open) {
        "category" -> CategorySheet(vm, cats, type, cat, { open = "" }) { cat = it?.id; picked = true }
        "wallet", "to" -> { val to = open == "to"; ChoiceSheet(if (to) "To wallet" else if (kind == Tx.TRANSFER) "From wallet" else "Wallet", wallets.filter { !to || it.id != wallet }.map { Choice(it.id, it.title, LifeLogic.cash(LifeLogic.balance(it, all)), walletIcon(it), walletColor(it)) }, if (to) toWallet else wallet, { open = "" }) { if (to) toWallet = it else { wallet = it; if (toWallet == it) toWallet = null } } }
        "day" -> DayPicker(day, { open = "" }, title = "When was it?") { day = it }
        "people" -> PeopleSheet(vm, who.split(',').map { it.trim().removePrefix("@") }.filter { it.isNotEmpty() }, { open = "" }) { who = it.joinToString(", ") }
        "delete" -> ConfirmDelete("this transaction", null, onDismiss = { open = "" }) { vm.run { life.deleteTx(existing!!.id) }; onDone() }
    }
}

/** Keys for an amount, with the four sums, so a split bill needs no other app. Long press on the arrow clears it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AmountKeys(value: String, tint: Color, onChange: (String) -> Unit, onDone: () -> Unit) {
    fun last() = value.takeLastWhile { it !in "+-*/" }
    fun key(k: String) { onChange(when (k) {
        "back" -> value.dropLast(1)
        "+", "-", "*", "/" -> if (value.isEmpty()) "" else value.trimEnd('+', '-', '*', '/', '.') + k
        "." -> if ('.' in last()) value else value + if (last().isEmpty()) "0." else "."
        else -> if (value.length >= 16 || last().substringAfter('.', "").length >= 2) value else if (last() == "0") value.dropLast(1) + k else value + k
    }) }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(listOf("7", "8", "9", "/"), listOf("4", "5", "6", "*"), listOf("1", "2", "3", "-"), listOf(".", "0", "back", "+")).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEach { k ->
                val sum = k in "+-*/"
                Box(Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(16.dp)).background(if (sum) tint.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHighest).combinedClickable(onLongClick = if (k == "back") ({ onChange("") }) else null) { key(k) }, contentAlignment = Alignment.Center) {
                    if (k == "back") Icon(Icons.Outlined.Backspace, "Delete a digit") else Text(when (k) { "/" -> "\u00F7"; "*" -> "\u00D7"; "-" -> "\u2212"; else -> k }, style = MaterialTheme.typography.titleLarge)
                }
            } } }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------- categories

@Composable
fun Tile(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, selected: Boolean, modifier: Modifier = Modifier, size: Int = 48, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).background(if (selected) tint.copy(alpha = 0.14f) else Color.Transparent).then(if (selected) Modifier.border(1.5.dp, tint, RoundedCornerShape(16.dp)) else Modifier).padding(vertical = 8.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AreaDot(icon, tint, size)
        Text(label, Modifier.padding(top = 5.dp), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 2, minLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
@Composable
fun CatTile(c: LifeItem, cats: Map<String, LifeItem>, selected: Boolean, modifier: Modifier = Modifier, size: Int = 48, label: String = c.title, onClick: () -> Unit) { val l = MoneyLook.of(c, cats); Tile(label, lookIcons[l.icon] ?: Icons.Outlined.Category, lookColor(l.color), selected, modifier, size, onClick) }

/**
 * Every category as a picture, four to a row. One with parts inside opens below its row. Typing finds any of them and
 * makes a new one on the spot. [parents]: only main categories, for a budget.
 */
@Composable
fun CategorySheet(vm: AppViewModel, cats: List<LifeItem>, kind: String, selected: String?, onDismiss: () -> Unit, title: String = "Category", none: String? = null, parents: Boolean = false, onPick: (LifeItem?) -> Unit) {
    val own = remember(cats, kind) { cats.filter { it.tag == kind } }; val byId = remember(cats) { cats.associateBy { it.id } }
    var find by remember { mutableStateOf("") }
    var inside by remember { mutableStateOf(selected?.let { byId[it] }?.let { it.ref ?: it.id }?.takeIf { p -> own.any { it.ref == p } }) }
    var making by rememberOpen()
    fun choose(c: LifeItem?) { onDismiss(); onPick(c) }
    Sheet(onDismiss) {
        Column {
            Text(title, Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.titleLarge)
            Writing(find, { find = it }, "Find, or name a new one", Modifier.padding(horizontal = 4.dp), singleLine = true, icon = Icons.Outlined.Search)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(bottom = 16.dp)) {
                val q = find.trim()
                val top = own.filter { it.ref == null }
                val tiles: List<LifeItem?> = if (q.isNotEmpty()) own.filter { (!parents || it.ref == null) && LifeLogic.categoryPath(byId, it.id).contains(q, true) } else (if (none != null) listOf(null) else emptyList()) + top
                (tiles.map<LifeItem?, Any> { it ?: "none" } + if (q.isNotEmpty() && own.any { it.title.equals(q, true) }) emptyList() else listOf("new")).chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { x -> when (x) {
                            is LifeItem -> CatTile(x, byId, x.id == selected || x.id == inside && q.isEmpty() || byId[selected]?.ref == x.id && q.isEmpty(), Modifier.weight(1f)) { if (!parents && q.isEmpty() && own.any { it.ref == x.id }) { if (inside == x.id) choose(x) else inside = x.id } else choose(x) }
                            "none" -> Tile(none!!, Icons.Outlined.DoneAll, MaterialTheme.colorScheme.primary, selected == null, Modifier.weight(1f)) { choose(null) }
                            else -> Tile(if (q.isEmpty()) "New" else "New: $q", Icons.Outlined.Add, MaterialTheme.colorScheme.onSurfaceVariant, false, Modifier.weight(1f)) { making = LifeItem(kind = LifeKind.CATEGORY, title = q.replaceFirstChar { it.uppercase() }, tag = kind) }
                        } }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                    val p = row.filterIsInstance<LifeItem>().firstOrNull { it.id == inside }
                    if (p != null && q.isEmpty() && !parents) Surface(Modifier.fillMaxWidth().padding(vertical = 6.dp), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Column(Modifier.padding(6.dp)) { (listOf<LifeItem?>(p) + own.filter { it.ref == p.id } + null).chunked(4).forEach { r -> Row(Modifier.fillMaxWidth()) {
                            r.forEach { c -> if (c == null) Tile("New", Icons.Outlined.Add, MaterialTheme.colorScheme.onSurfaceVariant, false, Modifier.weight(1f), 40) { making = LifeItem(kind = LifeKind.CATEGORY, title = "", tag = kind, ref = p.id) } else CatTile(c, byId, c.id == selected, Modifier.weight(1f), 40, if (c == p) "In general" else c.title) { choose(c) } }
                            repeat(4 - r.size) { Spacer(Modifier.weight(1f)) }
                        } } }
                    }
                }
            }
        }
    }
    making?.let { m -> CategoryEditor(vm, m, cats, isNew = true, { making = null }) { choose(it) } }
}

/** A category: its name, picture, colour and the category it is in. The picture follows the name until one is chosen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoryEditor(vm: AppViewModel, item: LifeItem, cats: List<LifeItem>, isNew: Boolean, onDismiss: () -> Unit, onSaved: (LifeItem) -> Unit = {}) {
    val life = vm.app.life; val byId = remember(cats) { cats.associateBy { it.id } }
    var name by rememberSaveable { mutableStateOf(item.title) }; var type by rememberSaveable { mutableStateOf(item.tag.ifBlank { Tx.EXPENSE }) }; var parent by rememberSaveable { mutableStateOf(item.ref) }
    var look by rememberSaveable { mutableStateOf(MoneyLook.chosen(item.extra)) }; var open by rememberSaveable { mutableStateOf("") }
    val made = item.copy(title = name.trim(), tag = type, ref = parent, extra = look?.let { MoneyLook.write(it) } ?: item.extra.takeUnless { it.startsWith("look:") }.orEmpty())
    val shown = MoneyLook.of(made, byId); val tint = lookColor(shown.color)
    val hasInside = cats.any { it.ref == item.id }
    Editor(if (isNew) "New category" else "Edit category", onDismiss, canSave = name.isNotBlank(), tint = tint, state = listOf(name, type, parent, look), onSave = { vm.run { val c = life.put(made); onSaved(c) }; onDismiss() },
        actions = { if (!isNew) IconButton(onClick = { open = "menu" }) { Icon(Icons.Outlined.MoreVert, "More"); DropdownMenu(open == "menu", { open = "" }) {
            DropdownMenuItem({ Text("Merge into another") }, { open = "merge" }, leadingIcon = { Icon(Icons.Outlined.CallMerge, null) })
            DropdownMenuItem({ Text("Delete", color = MaterialTheme.colorScheme.error) }, { open = "delete" }, leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) })
        } } }) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) { AreaDot(lookIcons[shown.icon] ?: Icons.Outlined.Category, tint, 64); Naming(name, { name = it }, "Name") }
        if (parent == null && isNew) Segments(listOf("Expense", "Income"), if (type == Tx.INCOME) 1 else 0, tint = tint) { type = if (it == 1) Tx.INCOME else Tx.EXPENSE }
        if (!hasInside) EditRow(Icons.Outlined.AccountTree, "Inside", value = byId[parent]?.title ?: "Nothing, a main one", onClick = { open = "parent" })
        Text("Colour", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleSmall)
        FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { ((0..7) + -1).forEach { c -> Box(Modifier.size(44.dp).clip(CircleShape).clickable { look = shown.copy(color = c) }.semantics { contentDescription = "Colour ${c + 1}" }.padding(5.dp).then(if (c == shown.color) Modifier.border(3.dp, lookColor(c).copy(alpha = 0.45f), CircleShape) else Modifier).padding(5.dp).background(lookColor(c), CircleShape)) } }
        Text("Picture", Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp), style = MaterialTheme.typography.titleSmall)
        MoneyLook.icons.map { it.first }.chunked(6).forEach { r -> Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) { r.forEach { i ->
            Box(Modifier.weight(1f).height(54.dp).padding(3.dp).clip(RoundedCornerShape(14.dp)).background(if (i == shown.icon) tint.copy(alpha = 0.2f) else Color.Transparent).clickable { look = shown.copy(icon = i) }, contentAlignment = Alignment.Center) { Icon(lookIcons.getValue(i), i, tint = if (i == shown.icon) tint else MaterialTheme.colorScheme.onSurfaceVariant) }
        }; repeat(6 - r.size) { Spacer(Modifier.weight(1f)) } } }
        Spacer(Modifier.height(24.dp))
    }
    val others = cats.filter { it.tag == type && it.id != item.id }
    fun rows(l: List<LifeItem>) = l.map { val k = MoneyLook.of(it, byId); Triple(it, k, LifeLogic.categoryPath(byId, it.id)) }
    when (open) {
        "parent" -> ChoiceSheet("Inside which category?", listOf(Choice("", "None, a main category", icon = Icons.Outlined.Apps)) + rows(others.filter { it.ref == null }).map { (c, k, _) -> Choice(c.id, c.title, icon = lookIcons[k.icon], tint = lookColor(k.color)) }, parent ?: "", { open = "" }) { parent = it.ifEmpty { null } }
        "merge" -> ChoiceSheet("Move its payments to", rows(others.filter { it.ref != item.id }).sortedBy { it.third }.map { (c, k, p) -> Choice(c.id, p, icon = lookIcons[k.icon], tint = lookColor(k.color)) }, null, { open = "" }) { to -> vm.run { life.mergeCategory(item.id, to); vm.toast("Merged") }; onDismiss() }
        "delete" -> ConfirmDelete("\"${item.title}\"", if (hasInside) "The categories inside it stay, as main ones. Its payments stay, without a category." else "Its payments stay, without a category.", onDismiss = { open = "" }) { vm.run { life.dropCategory(item.id) }; onDismiss() }
    }
}

/** Who was there: everybody known, to tick off, and a new name to add. Used by payments, events and photos. */
@Composable
fun PeopleSheet(vm: AppViewModel, chosen: List<String>, onDismiss: () -> Unit, one: Boolean = false, title: String = "Who with?", onChange: (List<String>) -> Unit) {
    val life = vm.app.life; val items by life.items.collectAsState(); val people = remember(items) { LifePeople.people(items).sortedBy { it.title.lowercase() } }
    var names by remember { mutableStateOf(chosen) }; var find by remember { mutableStateOf("") }
    fun set(l: List<String>) { names = l; onChange(l); if (one) onDismiss() }
    fun on(n: String) = names.any { it.equals(n, true) }
    Sheet(onDismiss) {
        Column(Modifier.padding(bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) { Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge); TextButton(onClick = onDismiss) { Text("Done") } }
            Writing(find, { find = it.replace("\n", "") }, "Find, or type a new name", Modifier.padding(horizontal = 4.dp), singleLine = true, icon = Icons.Outlined.Search)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                val q = find.trim().removePrefix("@")
                if (q.length > 1 && people.none { it.title.equals(q, true) }) MoneyRow("Add $q", "New in People", onClick = { val n = q.replaceFirstChar { it.uppercase() }; find = ""; set(if (one) listOf(n) else names + n); vm.run { life.personNamed(n) } }) { AreaDot(Icons.Outlined.PersonAdd, MaterialTheme.colorScheme.primary, 40) }
                // Names written before that are not in People stay on the list, so they can be taken off.
                (names.filter { n -> people.none { it.title.equals(n, true) } }.map { LifeItem(kind = LifeKind.PERSON, title = it) } + people).filter { q.isEmpty() || it.title.contains(q, true) }.forEach { p ->
                    MoneyRow(p.title, onClick = { set(if (one) listOf(p.title) else if (on(p.title)) names.filterNot { it.equals(p.title, true) } else names + p.title) }, trailing = { if (!one) Checkbox(on(p.title), null) }) { Avatar(p, 40) }
                }
                if (people.isEmpty() && q.isEmpty()) Hint("Type a name to add the first person. Payments, events and photos with them are gathered on their page.")
            }
        }
    }
}
