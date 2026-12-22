package app.focusproject.ui.life

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Sub
import app.focusproject.data.Tx
import app.focusproject.life.LifeLogic
import app.focusproject.life.TimeBlocks
import app.focusproject.life.World
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.MarkdownView
import app.focusproject.ui.MentionText
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

// ---------------------------------------------------------------------------------------------------------------- icons and colours that mean something

private val catIcons: List<Pair<String, ImageVector>> = listOf(
    "grocer" to Icons.Outlined.ShoppingBasket, "coffee" to Icons.Outlined.Coffee, "snack" to Icons.Outlined.Coffee, "restaurant" to Icons.Outlined.Restaurant, "food" to Icons.Outlined.Restaurant, "drink" to Icons.Outlined.LocalBar,
    "fuel" to Icons.Outlined.LocalGasStation, "taxi" to Icons.Outlined.LocalTaxi, "transport" to Icons.Outlined.DirectionsBus, "rent" to Icons.Outlined.Home, "electric" to Icons.Outlined.Bolt, "internet" to Icons.Outlined.Wifi, "phone" to Icons.Outlined.PhoneAndroid,
    "bill" to Icons.Outlined.ReceiptLong, "cloth" to Icons.Outlined.Checkroom, "electronic" to Icons.Outlined.Devices, "household" to Icons.Outlined.Chair, "shopping" to Icons.Outlined.ShoppingBag, "doctor" to Icons.Outlined.MedicalServices, "medicine" to Icons.Outlined.Medication,
    "fitness" to Icons.Outlined.FitnessCenter, "health" to Icons.Outlined.FavoriteBorder, "book" to Icons.AutoMirrored.Outlined.MenuBook, "course" to Icons.Outlined.School, "fee" to Icons.Outlined.School, "education" to Icons.Outlined.School, "movie" to Icons.Outlined.Movie,
    "game" to Icons.Outlined.SportsEsports, "subscription" to Icons.Outlined.Autorenew, "entertain" to Icons.Outlined.TheaterComedy, "ticket" to Icons.Outlined.ConfirmationNumber, "stay" to Icons.Outlined.Hotel, "travel" to Icons.Outlined.Flight, "gift" to Icons.Outlined.CardGiftcard,
    "donat" to Icons.Outlined.VolunteerActivism, "family" to Icons.Outlined.FamilyRestroom, "salary" to Icons.Outlined.Work, "business" to Icons.Outlined.Storefront, "interest" to Icons.AutoMirrored.Outlined.TrendingUp, "pet" to Icons.Outlined.Pets, "invest" to Icons.AutoMirrored.Outlined.TrendingUp, "beauty" to Icons.Outlined.Spa,
)
fun categoryIcon(name: String?): ImageVector { val n = name.orEmpty().lowercase(); return catIcons.firstOrNull { it.first in n }?.second ?: Icons.Outlined.Category }

fun walletIcon(name: String): ImageVector = name.lowercase().let { n -> when { "cash" in n -> Icons.Outlined.Payments; "bank" in n || "account" in n -> Icons.Outlined.AccountBalance; "saving" in n -> Icons.Outlined.Savings; "card" in n || "credit" in n -> Icons.Outlined.CreditCard; else -> Icons.Outlined.AccountBalanceWallet } }

fun trackerIcon(t: LifeItem): ImageVector = (t.title + " " + t.extra).lowercase().let { n -> when {
    "water" in n || "glass" in n -> Icons.Outlined.LocalDrink; "sleep" in n -> Icons.Outlined.Bedtime; "walk" in n || "step" in n -> Icons.Outlined.DirectionsWalk; "run" in n -> Icons.Outlined.DirectionsRun; "weight" in n || "kg" in n -> Icons.Outlined.MonitorWeight
    "read" in n || "page" in n -> Icons.AutoMirrored.Outlined.MenuBook; "gym" in n || "exercise" in n || "workout" in n -> Icons.Outlined.FitnessCenter; "medit" in n -> Icons.Outlined.SelfImprovement; "mood" in n || "energy" in n -> Icons.Outlined.Mood; "phone" in n || "screen" in n -> Icons.Outlined.PhoneAndroid
    t.tag == "DURATION" -> Icons.Outlined.Timer; t.tag == "YESNO" -> Icons.Outlined.CheckCircle; t.tag == "SCALE" -> Icons.Outlined.Speed; else -> Icons.Outlined.Insights } }

fun kindIcon(kind: String): ImageVector = when (kind) {
    LifeKind.JOURNAL -> Icons.Outlined.AutoStories; LifeKind.PERSON -> Icons.Outlined.Person; LifeKind.BOOK -> Icons.AutoMirrored.Outlined.MenuBook; LifeKind.QUOTE -> Icons.Outlined.FormatQuote; LifeKind.FIND -> Icons.Outlined.BookmarkBorder; LifeKind.LISTITEM, LifeKind.LISTNAME -> Icons.Outlined.Checklist
    LifeKind.TASK -> Icons.Outlined.TaskAlt; LifeKind.EVENT -> Icons.Outlined.Event; LifeKind.TRACKER, LifeKind.TRACK -> Icons.Outlined.Insights; LifeKind.BADHABIT, LifeKind.WARLOG, LifeKind.SLIP -> Icons.Outlined.Shield; LifeKind.GOAL -> Icons.Outlined.Flag
    LifeKind.WALLET -> Icons.Outlined.AccountBalanceWallet; LifeKind.BILL -> Icons.Outlined.ReceiptLong; LifeKind.DEBT -> Icons.Outlined.Handshake; LifeKind.SUBSCRIPTION -> Icons.Outlined.Autorenew; LifeKind.BUDGET -> Icons.Outlined.PieChart; LifeKind.CATEGORY -> Icons.Outlined.Category
    "money" -> Icons.Outlined.Payments; "note" -> Icons.Outlined.StickyNote2; "study", "focus" -> Icons.Outlined.School; "day" -> Icons.Outlined.Today; else -> Icons.Outlined.Circle
}
@Composable fun kindColor(kind: String): Color = when (kind) {
    LifeKind.JOURNAL, LifeKind.BOOK, LifeKind.FIND, LifeKind.LISTITEM, "note" -> Sec.JOURNAL.color(); LifeKind.PERSON -> Sec.PEOPLE.color(); LifeKind.QUOTE -> Sec.QUOTES.color(); LifeKind.TASK, LifeKind.EVENT, "day", "study" -> Sec.CALENDAR.color()
    LifeKind.TRACKER, LifeKind.TRACK, LifeKind.BADHABIT, LifeKind.WARLOG, LifeKind.SLIP, LifeKind.GOAL -> Sec.HABITS.color(); else -> Sec.MONEY.color()
}

/** The colour of each main spending category. It goes by what was spent over all time, so changing the month never repaints one. */
@Composable
fun rememberCategoryColors(w: World): Map<String, Color> {
    val cs = seriesColors()
    return remember(w.tx, w.categories, cs) {
        val sum = HashMap<String, Double>(); w.tx.forEach { t -> if (t.kind == Tx.EXPENSE && !t.excluded) w.topCategory(t)?.let { sum.merge(it.id, t.amount, Double::plus) } }
        sum.entries.sortedByDescending { it.value }.map { it.key }.take(cs.size).sortedWith(compareBy({ w.categories[it]?.createdAt }, { it })).mapIndexed { i, id -> id to cs[i] }.toMap()
    }
}

/** Spending by main category for [tx]: the coloured ones in their fixed order, everything else as Other. */
fun slicesOf(w: World, tx: List<MoneyTx>, colors: Map<String, Color>, other: Color): List<Slice> {
    val by = tx.filter { it.kind == Tx.EXPENSE && !it.excluded }.groupBy { w.topCategory(it)?.id }.mapValues { it.value.sumOf { t -> t.amount } }
    val named = colors.entries.mapNotNull { (id, c) -> by[id]?.takeIf { it > 0 }?.let { Slice(id, w.categories[id]?.title ?: "", it, c) } }
    val rest = by.filterKeys { it !in colors.keys }.values.sum()
    return named + if (rest > 0) listOf(Slice("other", "Other", rest, other)) else emptyList()
}

// ---------------------------------------------------------------------------------------------------------------- rows

fun clockOf(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalTime().toString().take(5)
fun monthName(d: LocalDate): String = d.month.getDisplayName(TextStyle.FULL, Locale.getDefault()) + if (d.year == LocalDate.now().year) "" else " ${d.year}"
fun shortDay(day: Long): String = LocalDate.ofEpochDay(day).let { "${it.dayOfMonth} ${it.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())}" }

@Composable
fun Line(title: String, sub: String = "", icon: ImageVector? = null, tint: Color = MaterialTheme.colorScheme.primary, trailing: String = "", trailingColor: Color = MaterialTheme.colorScheme.onSurface, strike: Boolean = false, lead: (@Composable () -> Unit)? = null, end: (@Composable () -> Unit)? = null, onLong: (() -> Unit)? = null, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().let { if (onClick != null) it.press(onLong) { onClick() } else it }.heightIn(min = 52.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (lead != null) { lead(); Spacer(Modifier.width(12.dp)) } else if (icon != null) { IconBubble(icon, tint); Spacer(Modifier.width(12.dp)) }
        Column(Modifier.weight(1f)) {
            MentionText(title, style = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (strike) TextDecoration.LineThrough else null), color = if (strike) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface, maxLines = 2)
            if (sub.isNotBlank()) MentionText(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
        if (trailing.isNotBlank()) Text(trailing, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleSmall, color = trailingColor, maxLines = 1)
        end?.invoke()
    }
}

@Composable
fun TxRow(t: MoneyTx, w: World, onClick: () -> Unit) {
    val cat = w.categories[t.categoryId]; val wal = w.wallets.firstOrNull { it.id == t.walletId }?.title.orEmpty()
    val colors = rememberCategoryColors(w); val top = w.topCategory(t)
    val sub = listOfNotNull(if (t.kind == Tx.TRANSFER) "$wal to ${w.wallets.firstOrNull { it.id == t.toWalletId }?.title ?: "?"}" else (cat?.title ?: "Uncategorised").takeIf { t.note.isNotBlank() }, wal.takeIf { t.kind != Tx.TRANSFER }, t.person.takeIf { it.isNotBlank() && !t.note.contains(it, true) }?.let { "@$it" }, t.eventTag.takeIf { it.isNotBlank() }?.let { "#$it" }, "not in reports".takeIf { t.excluded }).joinToString("  \u00b7  ")
    Line(t.note.ifBlank { if (t.kind == Tx.TRANSFER) "Transfer" else cat?.title ?: "Uncategorised" }, sub, if (t.kind == Tx.TRANSFER) Icons.Outlined.SwapHoriz else categoryIcon(if (cat?.ref != null) cat.title + " " + top?.title else cat?.title), colors[top?.id] ?: if (t.kind == Tx.INCOME) Sec.MONEY.color() else otherColor(),
        trailing = (if (t.kind == Tx.EXPENSE) "\u2212" else if (t.kind == Tx.INCOME) "+" else "") + LifeLogic.money(t.amount), trailingColor = if (t.kind == Tx.INCOME) Sec.MONEY.color() else MaterialTheme.colorScheme.onSurface,
        end = if (t.avoidable || t.wastage) ({ SpendMark(t) }) else null, onClick = onClick)
}

/** Avoidable and wasted, as small icons with their names for screen readers. */
@Composable
fun SpendMark(t: MoneyTx) {
    Row(Modifier.padding(start = 6.dp)) {
        if (t.avoidable) Icon(Icons.Outlined.RemoveShoppingCart, "Avoidable", Modifier.size(18.dp), tint = Sec.QUOTES.color())
        if (t.wastage) Icon(Icons.Outlined.DeleteSweep, "Wasted", Modifier.size(18.dp), tint = BAD)
    }
}

/** One thing coming up. */
data class Ahead(val day: Long, val at: Long?, val title: String, val sub: String, val kind: String, val item: LifeItem)

fun aheadOf(w: World, from: Long, days: Int): List<Ahead> {
    val out = ArrayList<Ahead>()
    w.items.forEach { i ->
        when (i.kind) {
            LifeKind.EVENT -> if (i.day != null && i.day in from..from + days) out += Ahead(i.day, i.at, i.title, i.at?.let { clockOf(it) + (if (i.amount > 0) ", ${LifeLogic.span((i.amount * 60_000).toLong())}" else "") } ?: "All day", i.kind, i)
            LifeKind.TASK -> if (i.day != null && !i.flag && i.day <= from + days) out += Ahead(maxOf(i.day, from), i.at?.takeIf { i.day >= from }, i.title, if (i.day < from) "Overdue since ${LifeLogic.dayLabel(i.day)}" else i.at?.let { clockOf(it) } ?: "Task", i.kind, i)
            LifeKind.BILL -> if (i.tag != "DONE" && i.day != null && i.day <= from + days) out += Ahead(maxOf(i.day, from), null, i.title, (if (i.day < from) "${if (i.flag) "Income" else "Bill"} was due ${LifeLogic.dayLabel(i.day).lowercase()}" else if (i.flag) "Income due" else "Bill due") + "  \u00b7  " + LifeLogic.money(i.amount), i.kind, i)
            LifeKind.SUBSCRIPTION -> if (LifeLogic.subLive(i) && i.day != null && i.day in from..from + days) out += Ahead(i.day, null, i.title, (if (i.amount2.toInt() == Sub.TRIAL) "Trial ends" else "Renews") + "  \u00b7  " + LifeLogic.money(i.amount), i.kind, i)
            LifeKind.PERSON -> LifeLogic.nextBirthday(i, LocalDate.ofEpochDay(from))?.let { (d, age) -> if (d.toEpochDay() <= from + days) out += Ahead(d.toEpochDay(), null, i.title + "'s birthday", age?.let { "Turns $it" } ?: "Birthday", i.kind, i) }
            LifeKind.GOAL -> if (!i.flag && i.day != null && i.day in from..from + days) out += Ahead(i.day, null, i.title, "Goal due", i.kind, i)
        }
    }
    return out.sortedWith(compareBy({ it.day }, { it.at ?: 0L }))
}

@Composable
fun AheadRow(a: Ahead, vm: AppViewModel, ln: LifeNav, showDay: Boolean = true) {
    val i = a.item
    Line(a.title, (if (showDay) (if (a.sub.startsWith("Overdue") || " was due " in a.sub) "" else LifeLogic.dayLabel(a.day) + "  \u00b7  ") else "") + a.sub, if (i.kind == LifeKind.PERSON) Icons.Outlined.Cake else kindIcon(a.kind), if (i.kind == LifeKind.EVENT) Color(TimeBlocks.EVENT_COLORS[(i.tag.toIntOrNull() ?: 0).mod(TimeBlocks.EVENT_COLORS.size)]) else kindColor(a.kind),
        lead = if (i.kind == LifeKind.TASK) ({ TickBox(i, vm) }) else if (i.kind == LifeKind.PERSON) ({ Avatar(i.title, i.ref, 40.dp) }) else null,
        end = if (i.kind == LifeKind.BILL) ({ TextButton(onClick = { vm.run { vm.app.life.payBill(i); vm.toast("${i.title}: ${if (i.flag) "received" else "paid"} ${LifeLogic.money(i.amount)}") } }) { Text(if (i.flag) "Received" else "Pay") } }) else null,
        onClick = { if (i.kind == LifeKind.PERSON) ln.person(i.id) else ln.edit(i.id) })
}

@Composable
fun TickBox(t: LifeItem, vm: AppViewModel) { Box(Modifier.size(40.dp), Alignment.Center) { Checkbox(t.flag, { vm.run { vm.app.life.tick(t) } }) } }

/** Text the AI writes on request, kept until its facts change. Hidden when there is no AI key and nothing was written. */
@Composable
fun AiCard(title: String, prompt: String, vm: AppViewModel, key: Any?, keptKey: String?, modifier: Modifier = Modifier, make: suspend (Boolean) -> String) {
    val ai = remember { app.focusproject.life.LifeAi(vm.app) }
    var text by remember(key) { mutableStateOf<String?>(null) }
    var busy by remember(key) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(key) { if (keptKey != null) text = ai.kept(keptKey)?.body }
    if (!ai.ready && text == null) return
    fun ask(fresh: Boolean) { busy = true; scope.launch { runCatching { make(fresh) }.onSuccess { text = it }.onFailure { vm.toast(it.message ?: "The AI did not answer") }; busy = false } }
    LCard(modifier, color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)) {
        CardHead(title, Icons.Outlined.AutoAwesome)
        if (text != null) { Spacer(Modifier.height(4.dp)); MarkdownView(text!!, textStyle = MaterialTheme.typography.bodyMedium) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (busy) { CircularProgressIndicator(Modifier.padding(8.dp).size(20.dp), strokeWidth = 2.dp); Text("Thinking", style = MaterialTheme.typography.bodySmall) }
            else if (ai.ready) TextButton(onClick = { ask(text != null) }) { Text(if (text == null) prompt else "Write again") }
        }
    }
}

/** Seven days across: the day of the month in a ring that fills with what was done, off days in their own colour. */
@Composable
fun WeekStrip(w: World, selected: Long, onPick: (Long) -> Unit, ink: Color = MaterialTheme.colorScheme.onSurface, accent: Color = MaterialTheme.colorScheme.primary) {
    val today = LifeLogic.today(); val monday = LocalDate.ofEpochDay(selected).with(java.time.DayOfWeek.MONDAY).toEpochDay()
    val focus = remember(w.segments, monday) { (0..6).map { d -> w.segments.filter { it.type == app.focusproject.data.SegmentType.FOCUS && World.epochDay(it.startedAt) == monday + d }.sumOf { (it.endedAt ?: System.currentTimeMillis()) - it.startedAt } } }
    val top = focus.max().coerceAtLeast(3_600_000L)
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        (0..6).forEach { k ->
            val d = monday + k; val date = LocalDate.ofEpochDay(d); val off = w.off[date]; val sel = d == selected
            Column(Modifier.weight(1f).press(label = "Open $date") { onPick(d) }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = ink.copy(alpha = 0.7f))
                Spacer(Modifier.height(4.dp))
                Ring(focus[k].toFloat() / top, size = 40.dp, stroke = 3.dp, color = accent, track = ink.copy(alpha = 0.12f)) {
                    Box(Modifier.size(32.dp).clip(CircleShape).background(if (sel) accent else if (off != null) MaterialTheme.colorScheme.tertiaryContainer else Color.Transparent), Alignment.Center) {
                        Text("${date.dayOfMonth}", style = MaterialTheme.typography.labelLarge, fontWeight = if (d == today) FontWeight.Bold else FontWeight.Medium, color = if (sel) onColor(accent) else if (off != null) MaterialTheme.colorScheme.onTertiaryContainer else ink.copy(alpha = if (d > today) 0.5f else 1f))
                    }
                }
                Row(Modifier.height(12.dp).padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (off != null) Icon(OffIcon, "Off day: $off", Modifier.size(11.dp), tint = MaterialTheme.colorScheme.tertiary)
                    if (w.byDay[d]?.any { it.kind == LifeKind.JOURNAL } == true) Box(Modifier.size(5.dp).clip(CircleShape).background(Sec.JOURNAL.color()))
                    if (w.byDay[d]?.any { it.kind == LifeKind.EVENT } == true) Box(Modifier.size(5.dp).clip(CircleShape).background(Sec.CALENDAR.color()))
                    if (w.txByDay[d]?.any { it.kind == Tx.EXPENSE } == true) Box(Modifier.size(5.dp).clip(CircleShape).background(Sec.MONEY.color()))
                }
            }
        }
    }
}

/** A labelled switch row used in forms. */
@Composable
fun Toggle(title: String, sub: String, icon: ImageVector, on: Boolean, tint: Color = MaterialTheme.colorScheme.primary, onChange: (Boolean) -> Unit) {
    Surface(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable { onChange(!on) }, color = if (on) tint.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = if (on) tint else MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.bodyLarge); if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            androidx.compose.material3.Switch(on, onChange)
        }
    }
}

@Composable
fun Label(text: String, modifier: Modifier = Modifier) { Text(text, modifier, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }

/** Left and right through months, weeks or days. */
@Composable
fun Stepper(text: String, onPrev: () -> Unit, onNext: () -> Unit, modifier: Modifier = Modifier, onTap: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrev) { Icon(Icons.Outlined.ChevronLeft, "Previous") }
        Text(text, Modifier.weight(1f).let { if (onTap != null) it.clickable { onTap() } else it }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
        IconButton(onClick = onNext) { Icon(Icons.Outlined.ChevronRight, "Next") }
    }
}
