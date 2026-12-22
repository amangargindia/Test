package app.focusproject.ui.life

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.Sub
import app.focusproject.data.Tx
import app.focusproject.life.LifeLogic
import app.focusproject.life.TimeBlocks
import app.focusproject.life.World
import app.focusproject.notes.Attachments
import app.focusproject.ui.AppViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private fun secOf(kind: String) = when (kind) {
    LifeKind.PERSON -> Sec.PEOPLE; LifeKind.QUOTE -> Sec.QUOTES; LifeKind.BOOK, LifeKind.FIND, LifeKind.LISTITEM -> Sec.JOURNAL; LifeKind.EVENT, LifeKind.TASK -> Sec.CALENDAR
    LifeKind.TRACKER, LifeKind.TRACK, LifeKind.BADHABIT, LifeKind.WARLOG, LifeKind.SLIP, LifeKind.GOAL -> Sec.HABITS; else -> Sec.MONEY
}
private fun num(v: Double) = if (v == 0.0) "" else LifeLogic.money(v).replace(",", "")
private fun word(tag: String) = when (tag) { "NONE", "" -> "Once"; "DAILY" -> "Daily"; "WEEKLY" -> "Weekly"; "MONTHLY" -> "Monthly"; "QUARTERLY" -> "Every 3 months"; "HALFYEARLY" -> "Every 6 months"; "YEARLY" -> "Yearly"; else -> tag.lowercase().replaceFirstChar { it.uppercase() } }

/** The full-screen form for everything in Life except journal pages, payments and the vault. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditPage(vm: AppViewModel, ln: LifeNav, id: String?, startKind: String, startDay: Long?, startMinute: Int?, startRef: String?, startTag: String?, startText: String) {
    val life = vm.app.life; val w by life.world.collectAsState(); val ctx = LocalContext.current; val zone = ZoneId.systemDefault()
    if (!w.loaded) { LifeTheme(Sec.TODAY) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {} }; return }
    val old = remember(id) { id?.let { x -> w.items.firstOrNull { it.id == x } } }
    if (id != null && old == null) { LifePage(Sec.TODAY, "", ln) { item { EmptyState(Icons.Outlined.SearchOff, "This is not here any more", "It may be in the recycle bin.") } }; return }
    // Things with a page of their own open there instead.
    if (old?.kind == LifeKind.JOURNAL) { LaunchedEffect(id) { ln.nav.popBackStack(); ln.go("life/day/${old.day ?: LifeLogic.today()}?tab=entry&entry=${old.id}") }; return }
    if (old?.kind == LifeKind.PASSWORD || old?.kind == LifeKind.DOC) { LaunchedEffect(id) { ln.nav.popBackStack(); ln.go("life/vault") }; return }
    var kind by rememberSaveable { mutableStateOf(old?.kind ?: startKind.ifBlank { LifeKind.TASK }) }
    val base = remember { old ?: LifeItem(kind = kind, day = startDay, ref = startRef, tag = startTag ?: when (kind) { LifeKind.TRACKER -> "COUNT"; LifeKind.BADHABIT -> "ACTIVE"; LifeKind.BUDGET, LifeKind.BILL, LifeKind.SUBSCRIPTION -> if (kind == LifeKind.BUDGET) "MONTH" else "MONTHLY"; LifeKind.CATEGORY -> Tx.EXPENSE; LifeKind.DEBT -> "OWED"; LifeKind.EVENT -> "0"; LifeKind.TASK -> "NONE"; LifeKind.BOOK -> "TO_READ"; else -> "" }) }
    val quote = kind == LifeKind.QUOTE
    var title by rememberSaveable { mutableStateOf(old?.title ?: if (quote) "" else startText) }; var body by rememberSaveable { mutableStateOf(old?.body ?: if (quote) startText else "") }; var url by rememberSaveable { mutableStateOf(base.url) }; var tag by rememberSaveable { mutableStateOf(base.tag) }; var extra by rememberSaveable { mutableStateOf(base.extra) }
    var amount by rememberSaveable { mutableStateOf(num(base.amount)) }; var amount2 by rememberSaveable { mutableStateOf(num(base.amount2)) }; var state by rememberSaveable { mutableStateOf(base.amount2.toInt()) }
    var day by rememberSaveable { mutableStateOf(base.day ?: when (kind) { LifeKind.EVENT, LifeKind.TASK, LifeKind.BADHABIT, LifeKind.TRACK, LifeKind.WARLOG, LifeKind.SLIP, LifeKind.BILL, LifeKind.SUBSCRIPTION -> LifeLogic.today(); else -> null }) }
    var minute by rememberSaveable { mutableStateOf(old?.at?.takeIf { kind in setOf(LifeKind.EVENT, LifeKind.TASK, LifeKind.TRACK, LifeKind.WARLOG, LifeKind.SLIP) }?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalTime().toSecondOfDay() / 60 } ?: startMinute) }
    var ref by rememberSaveable { mutableStateOf(base.ref) }; var flag by rememberSaveable { mutableStateOf(base.flag) }; var pickTime by remember { mutableStateOf(false) }
    val timed = kind == LifeKind.EVENT || kind == LifeKind.TASK; val v = LifeLogic.calc(amount); val people = w.people; val name = LifeKind.label(kind)
    val can = when (kind) { LifeKind.QUOTE -> body.isNotBlank(); LifeKind.BUDGET -> v != null && v > 0; LifeKind.TRACK -> v != null; LifeKind.WARLOG, LifeKind.SLIP -> true; LifeKind.BILL, LifeKind.SUBSCRIPTION, LifeKind.DEBT -> title.isNotBlank() && v != null && v > 0; else -> title.isNotBlank() } && (amount.isBlank() || v != null)
    FormPage(secOf(kind), if (old == null) "New ${name.lowercase()}" else name, ln, can, vm = vm, deleteWhat = "this ${name.lowercase()}", deleteDetail = old?.let { it.title.ifBlank { it.body.take(60) } }, onDelete = old?.let { o -> { life.delete(o.id) } },
        onSave = {
            val at = when { minute != null && day != null -> LocalDate.ofEpochDay(day!!).atStartOfDay(zone).plusMinutes(minute!!.toLong()).toInstant().toEpochMilli(); timed || kind == LifeKind.TRACK -> null; kind == LifeKind.BOOK && tag == "DONE" -> base.at?.takeIf { base.tag == "DONE" } ?: System.currentTimeMillis(); else -> base.at }
            val item = base.copy(kind = kind, title = title.trim().ifBlank { if (kind == LifeKind.BUDGET) w.categories[ref]?.title ?: "Overall" else "" }, body = body.trim(), url = url.trim(), tag = tag.trim(), extra = extra.trim(), day = day, ref = ref?.ifBlank { null }, flag = flag, at = at,
                amount = when (kind) { LifeKind.BADHABIT -> base.amount; else -> v ?: 0.0 }, amount2 = when (kind) { LifeKind.SUBSCRIPTION -> state.toDouble(); LifeKind.GOAL -> LifeLogic.calc(amount2) ?: 0.0; else -> base.amount2 })
            // Ticking a repeating task here moves it on, as it does everywhere else.
            if (kind == LifeKind.TASK && flag && old?.flag == false && tag !in setOf("", "NONE")) life.tick(item.copy(flag = false)) else life.put(item)
            if (kind == LifeKind.TRACKER || kind == LifeKind.BADHABIT) w.items.filter { it.ref == base.id && it.title != item.title && it.kind in setOf(LifeKind.TRACK, LifeKind.WARLOG, LifeKind.SLIP, LifeKind.TIMING) }.forEach { life.put(it.copy(title = item.title), true) }
            if (kind == LifeKind.PERSON && old != null && old.title != item.title) vm.toast("Texts that say @${old.title} keep the old name")
        }) {
        when (kind) {
            LifeKind.EVENT, LifeKind.TASK -> {
                if (old == null || old.kind in setOf(LifeKind.EVENT, LifeKind.TASK)) Pills(listOf(LifeKind.EVENT to "Event", LifeKind.TASK to "Task"), kind, inset = 0.dp) { if (it != kind) { kind = it; tag = if (it == LifeKind.EVENT) "0" else "NONE" } }
                Field(title, { title = it }, "What", hint = "Lunch with @...")
                Label("When"); DayPills(day ?: LifeLogic.today(), future = true) { day = it }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("All day", minute == null) { minute = null }; Pill(minute?.let { "%02d:%02d".format(it / 60, it % 60) } ?: "Set a time", minute != null, Icons.Outlined.Schedule) { pickTime = true } }
                if (minute != null) { Label("How long"); Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(15, 30, 45, 60, 90, 120, 180).forEach { n -> Pill(LifeLogic.span(n * 60_000L), v?.toInt() == n || (v == null && n == 30)) { amount = "$n" } } }; Field(amount, { amount = it }, "Or minutes") }
                if (kind == LifeKind.TASK) { Label("Repeat"); Pills(LifeLogic.repeats.map { it to word(it) }, tag.ifBlank { "NONE" }, inset = 0.dp) { tag = it }; if (old != null) Toggle("Done", "", Icons.Outlined.TaskAlt, flag, GOOD) { flag = it } }
                else { Label("Colour"); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { TimeBlocks.EVENT_COLORS.forEachIndexed { i, c -> val on = (tag.toIntOrNull() ?: 0) == i; Box(Modifier.weight(1f, false).aspectRatio(1f).widthIn(max = 40.dp).clip(CircleShape).background(Color(c)).let { if (on) it.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else it }.clickable { tag = "$i" }.semantics { contentDescription = "Colour ${i + 1}" }) } } }
                Field(body, { body = it }, "Notes", singleLine = false, minLines = 3)
            }
            LifeKind.PERSON -> {
                val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) vm.run { ref = Attachments.importImage(ctx, u) } }
                Column(Modifier.fillMaxWidth().press(label = "Choose photo") { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, horizontalAlignment = Alignment.CenterHorizontally) { Avatar(title.ifBlank { "?" }, ref, 108.dp); Text(if (ref == null) "Add a photo" else "Change photo", Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge) }
                Field(title, { title = it }, "Name"); if (people.any { it.id != old?.id && it.title.equals(title.trim(), true) }) Text("There is already someone with this name.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Birthday(extra) { extra = it }; Field(tag, { tag = it }, "Who they are to you", hint = "Sister, colleague, friend from school"); Field(body, { body = it }, "Notes: what they like, gift ideas, anything", singleLine = false, minLines = 4)
            }
            LifeKind.BOOK -> { Field(title, { title = it }, "Title"); Field(extra, { extra = it }, "Author"); Pills(listOf("TO_READ" to "To read", "READING" to "Reading", "DONE" to "Finished"), tag, inset = 0.dp) { tag = it }; Label("Rating"); Row { (1..5).forEach { n -> IconButton(onClick = { amount = if (v?.toInt() == n) "" else "$n" }) { Icon(if ((v ?: 0.0) >= n) Icons.Filled.Star else Icons.Outlined.StarBorder, "$n of 5", Modifier.size(32.dp), tint = Sec.QUOTES.color()) } } }; Field(body, { body = it }, "Notes", singleLine = false, minLines = 4)
                if (old != null) { val q = w.items.filter { it.kind == LifeKind.QUOTE && it.ref == old.id }; Label("Quotes from it"); q.forEach { x -> QuoteCard(x) { ln.edit(x.id) } }; OutlinedButton(onClick = { ln.create(LifeKind.QUOTE, ref = old.id) }) { Text("Add a quote") } } }
            LifeKind.QUOTE -> { Field(body, { body = it }, "The quote", singleLine = false, minLines = 5); Field(title, { title = it }, "Who said it, or where"); val books = w.items.filter { it.kind == LifeKind.BOOK }; if (books.isNotEmpty()) { Label("From a book"); Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { books.sortedByDescending { it.id == ref }.forEach { b -> Pill(b.title.take(28), b.id == ref, kindIcon(LifeKind.BOOK)) { ref = if (ref == b.id) null else b.id } } } }
                if (old != null) OutlinedButton(onClick = { val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, "\u201C$body\u201D" + if (title.isNotBlank()) "\n$title" else ""); runCatching { ctx.startActivity(android.content.Intent.createChooser(i, "Share quote")) } }) { Text("Share") } }
            LifeKind.FIND -> { Field(title, { title = it }, "What is it"); Field(url, { url = it }, "Link"); if (url.isNotBlank()) TextButton(onClick = { openUrl(ctx, url) }) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(18.dp)); Text("  Open") }; Label("Kind"); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { (w.items.filter { it.kind == LifeKind.FIND }.map { it.tag }.filter { it.isNotBlank() } + listOf("Article", "Video", "Place", "Idea", "Product")).distinctBy { it.lowercase() }.take(12).forEach { t -> Pill(t, t.equals(tag, true)) { tag = if (tag.equals(t, true)) "" else t } } }; Field(tag, { tag = it }, "Or another kind"); Field(body, { body = it }, "Why it is worth keeping", singleLine = false, minLines = 3) }
            LifeKind.LISTITEM -> { Field(title, { title = it }, "Item"); Field(tag, { tag = it }, "List"); Toggle("Done", "", Icons.Outlined.Check, flag, GOOD) { flag = it } }
            LifeKind.TRACKER -> { Field(title, { title = it }, "What do you want to track?", hint = "Walk, water, sleep, energy"); Label("How is it measured?")
                listOf("DURATION" to "Start and stop a timer, or enter minutes", "COUNT" to "One tap adds one", "AMOUNT" to "Enter a number", "SCALE" to "A score out of ten", "YESNO" to "Did it happen today?").forEach { (k, sub) -> val on = tag == k; Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer).clickable { tag = k }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) { Icon(when (k) { "DURATION" -> Icons.Outlined.Timer; "COUNT" -> Icons.Outlined.PlusOne; "AMOUNT" -> Icons.Outlined.Numbers; "SCALE" -> Icons.Outlined.Speed; else -> Icons.Outlined.CheckCircle }, null, tint = MaterialTheme.colorScheme.primary); Column(Modifier.weight(1f).padding(start = 14.dp)) { Text(trackerWord(k), style = MaterialTheme.typography.titleSmall); Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }; RadioButton(on, { tag = k }) } }
                if (tag == "COUNT" || tag == "AMOUNT") Field(extra, { extra = it }, "Unit", hint = "glasses, km, kg"); if (tag != "YESNO" && tag != "SCALE") Field(amount, { amount = it }, if (tag == "DURATION") "Daily goal in minutes (optional)" else "Daily goal (optional)") }
            LifeKind.TRACK -> { val t = w.items.firstOrNull { it.id == base.ref }; Text(t?.title ?: base.title, style = MaterialTheme.typography.titleLarge); Field(amount, { amount = it }, if (t?.tag == "DURATION") "Minutes" else if (t?.tag == "YESNO") "1 for yes, 0 for no" else "Value " + t?.extra.orEmpty()); DayPills(day ?: LifeLogic.today()) { day = it }; Row { Pill(minute?.let { "Started %02d:%02d".format(it / 60, it % 60) } ?: "Add a start time", minute != null, Icons.Outlined.Schedule) { pickTime = true } }; Field(body, { body = it }, "Note", singleLine = false) }
            LifeKind.BADHABIT -> { Field(title, { title = it }, "What are you fighting?"); Field(body, { body = it }, "Why it matters to you", singleLine = false, minLines = 3); Text("You will see this when an urge comes.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant); Label("Clean since"); DayPills(day ?: LifeLogic.today()) { day = it } }
            LifeKind.WARLOG, LifeKind.SLIP -> { Text(base.title, style = MaterialTheme.typography.titleLarge); if (kind == LifeKind.WARLOG) Pills(listOf("URGE" to "Urge", "WIN" to "Win", "NOTE" to "Note"), tag, inset = 0.dp) { tag = it }; if (kind == LifeKind.WARLOG && tag == "URGE") { Label("Strength"); Pills((1..5).map { "$it" to "$it" }, v?.toInt()?.toString().orEmpty(), inset = 0.dp) { amount = it } }; DayPills(day ?: LifeLogic.today()) { day = it }; Row { Pill(minute?.let { "At %02d:%02d".format(it / 60, it % 60) } ?: "Time", minute != null, Icons.Outlined.Schedule) { pickTime = true } }; Field(body, { body = it }, if (kind == LifeKind.SLIP) "What set it off" else "Text", singleLine = false, minLines = 3) }
            LifeKind.GOAL -> { Field(title, { title = it }, "What do you want to reach?"); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Box(Modifier.weight(1f)) { Field(amount, { amount = it }, "Target") }; Box(Modifier.weight(1f)) { Field(extra, { extra = it }, "Unit") } }; if (ref == null) Field(amount2, { amount2 = it }, "Reached so far"); Label("Follow a wallet"); Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { w.wallets.forEach { x -> Pill(x.title, x.id == ref, walletIcon(x.title)) { ref = if (ref == x.id) null else x.id } } }
                Label("By when"); Row { Pill("No date", day == null) { day = null }; Spacer(Modifier.width(8.dp)); if (day == null) Pill("Set a date", false, Icons.Outlined.CalendarMonth) { day = LifeLogic.today() + 90 } }; day?.let { d -> DayPills(d, future = true) { day = it } }; Field(body, { body = it }, "Notes", singleLine = false, minLines = 2); if (old != null) Toggle("Reached", "", Icons.Outlined.Flag, flag, GOOD) { flag = it } }
            LifeKind.WALLET -> { Field(title, { title = it }, "Name", hint = "Cash, bank, savings"); Field(amount, { amount = it }, "Opening balance"); Field(extra, { extra = it }, "Currency"); Toggle("Leave out of the total", "For money that is not yours to spend", Icons.Outlined.VisibilityOff, flag) { flag = it }; if (old != null) Text("Balance now: ${LifeLogic.money(LifeLogic.balance(old, w.tx))}", style = MaterialTheme.typography.titleMedium) }
            LifeKind.CATEGORY -> { Field(title, { title = it }, "Name"); if (base.ref == null) Pills(listOf(Tx.EXPENSE to "Money out", Tx.INCOME to "Money in"), tag, inset = 0.dp) { tag = it }; Label("Inside"); Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Nothing, it is a main one", ref == null) { ref = null }; w.categories.values.filter { it.tag == tag && it.ref == null && it.id != old?.id }.forEach { c -> Pill(c.title, c.id == ref, categoryIcon(c.title)) { ref = c.id } } } }
            LifeKind.BUDGET -> { Field(amount, { amount = it }, "Limit"); Pills(listOf("MONTH" to "Every month", "WEEK" to "Every week"), tag, inset = 0.dp) { tag = it }; Label("For"); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Pill("All spending", ref == null, Icons.Outlined.AllInclusive) { ref = null; title = "" }; w.categories.values.filter { it.tag == Tx.EXPENSE && it.ref == null }.forEach { c -> Pill(c.title, c.id == ref, categoryIcon(c.title)) { ref = c.id; title = c.title } } }
                val months = (1..3).map { k -> LifeLogic.period("MONTH", LocalDate.now().minusMonths(k.toLong())).let { (a, b) -> LifeLogic.spent(w.tx, ref?.let { LifeLogic.childrenOf(w.categories.values.toList(), it) }, a, b) } }.filter { it > 0 }; if (months.isNotEmpty()) Text("You spent about ${LifeLogic.money(Math.round(months.average()).toDouble())} a month on this lately.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            LifeKind.BILL, LifeKind.SUBSCRIPTION -> { val sub = kind == LifeKind.SUBSCRIPTION
                Field(title, { title = it }, "Name", hint = if (sub) "The service you pay for" else "Rent, electricity, salary"); Field(amount, { amount = it }, "Amount"); Label(if (sub) "Paid" else "Repeats"); Pills(if (sub) LifeLogic.subRepeats else listOf("NONE", "WEEKLY", "MONTHLY", "YEARLY").map { it to word(it) }, tag, inset = 0.dp) { tag = it }
                if (sub && v != null && v > 0) Text("${LifeLogic.money(Math.round(LifeLogic.perMonth(v, tag) * 12).toDouble())} a year", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                Label(if (sub) "Next renewal" else "Next due"); DayPills(day ?: LifeLogic.today(), future = true) { day = it }
                if (sub) { Label("State"); Pills(listOf(Sub.ACTIVE to "Active", Sub.TRIAL to "Free trial", Sub.PAUSED to "Paused", Sub.CANCELLED to "Cancelled").map { "${it.first}" to it.second }, "$state", inset = 0.dp) { state = it.toInt() }; Toggle("Log payments by itself", "On each renewal day a payment is added", Icons.Outlined.Autorenew, flag) { flag = it }; Field(url, { url = it }, "Link to manage or cancel it") } else Toggle("This is income", "Such as a salary", Icons.Outlined.South, flag) { flag = it }
                Label("Wallet"); Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { w.wallets.forEach { x -> Pill(x.title, x.id == ref, walletIcon(x.title)) { ref = if (ref == x.id) null else x.id } } }
                Label("Category"); val type = if (!sub && flag) Tx.INCOME else Tx.EXPENSE; FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { val top = w.categories[extra]?.let { it.ref ?: it.id }; w.categories.values.filter { it.tag == type && it.ref == null }.forEach { c -> Pill(c.title, c.id == top, categoryIcon(c.title)) { extra = if (extra == c.id) "" else c.id } }; if (top != null) w.categories.values.filter { it.ref == top }.forEach { c -> Pill(c.title, c.id == extra, categoryIcon(c.title)) { extra = if (extra == c.id) top else c.id } } }
                Field(body, { body = it }, "Notes", singleLine = false) }
            LifeKind.DEBT -> { Pills(listOf("OWED" to "They owe me", "OWE" to "I owe them"), tag, inset = 0.dp) { tag = it }; Field(title, { title = it.removePrefix("@") }, "Who"); val near = people.filter { it.title.contains(title.trim(), true) && !it.title.equals(title.trim(), true) }.take(10); if (near.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { near.forEach { p -> Pill(p.title, false) { title = p.title } } }; Field(amount, { amount = it }, "Amount"); Label("Pay back by"); Row { Pill("No date", day == null) { day = null }; Spacer(Modifier.width(8.dp)); if (day == null) Pill("Set a date", false, Icons.Outlined.CalendarMonth) { day = LifeLogic.today() + 30 } }; day?.let { d -> DayPills(d, future = true) { day = it } }; Field(body, { body = it }, "What for", singleLine = false)
                if (old != null) { Toggle("Settled", "Still open: ${LifeLogic.money(LifeLogic.debtOpen(old, w.tx))}", Icons.Outlined.Handshake, flag, GOOD) { flag = it }; w.tx.filter { it.debtId == old.id }.forEach { t -> TxRow(t, w) { ln.tx(t.id) } } } }
            else -> { Field(title, { title = it }, "Name"); Field(body, { body = it }, "Text", singleLine = false, minLines = 3) }
        }
        if (old != null && old.kind !in setOf(LifeKind.WALLET, LifeKind.CATEGORY)) Text("Added ${LifeLogic.dayLabel(World.epochDay(old.createdAt)).replaceFirstChar { it.lowercase() }}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (pickTime) PickTime(minute, { pickTime = false }) { minute = it; pickTime = false; if (timed && amount.isBlank()) amount = "60" }
}

/** A birthday by day and month; the year is optional. Kept as "yyyy-MM-dd" or "--MM-dd". */
@Composable
private fun Birthday(value: String, onChange: (String) -> Unit) {
    val b = LifeLogic.birthday(LifeItem(kind = LifeKind.PERSON, extra = value)); var open by remember { mutableStateOf(false) }
    Label("Birthday")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill(b?.let { (m, d, y) -> "$d ${java.time.Month.of(m).getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())}" + (y?.let { " $it" } ?: "") } ?: "Not set", b != null, Icons.Outlined.Cake) { open = true }
        if (b != null && b.third != null) Pill("Without the year", false) { onChange("--%02d-%02d".format(b.first, b.second)) }
        if (b != null) Pill("Clear", false, Icons.Outlined.Close) { onChange("") }
    }
    if (open) PickDay(b?.let { (m, d, y) -> LocalDate.of(y ?: 2000, m, d).toEpochDay() } ?: LocalDate.of(1995, 1, 1).toEpochDay(), { open = false }) { onChange(LocalDate.ofEpochDay(it).toString()); open = false }
}
