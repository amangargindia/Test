package app.focusproject.ui.life

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.OffDays
import app.focusproject.data.Tx
import app.focusproject.life.Bin
import app.focusproject.life.DayFacts
import app.focusproject.life.LifeExport
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifeReminderService
import app.focusproject.life.World
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.Routes
import app.focusproject.ui.rememberNow
import java.time.LocalDate
import java.time.LocalTime

/** The front of Life: the day as a clock, money, what comes next, trackers, wars, and one line worth keeping. Everything on it can be tapped. */
@Composable
fun LifeHome(vm: AppViewModel, ln: LifeNav) {
    val life = vm.app.life; val ctx = LocalContext.current
    val w by life.world.collectAsState()
    val now = rememberNow(30_000); val today = remember(now) { LifeLogic.today() }
    val f = remember(w, today) { DayFacts.of(w, today) }
    var menu by remember { mutableStateOf(false) }; var bells by remember { mutableStateOf(false) }; var offAsk by remember { mutableStateOf(false) }; var offEnd by remember { mutableStateOf(false) }
    val hour = LocalTime.now().hour
    val greeting = when { hour < 5 -> "Still up?"; hour < 12 -> "Good morning"; hour < 17 -> "Good afternoon"; else -> "Good evening" }
    LifePage(Sec.TODAY, greeting, ln, root = true, subtitle = LocalDate.now().let { "${it.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())} ${it.dayOfMonth} ${it.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())}" }, actions = {
        IconButton(onClick = { ln.go("life/ask") }) { Icon(Icons.Outlined.Search, "Search or ask your life") }
        IconButton(onClick = { ln.go("life/report") }) { Icon(Icons.Outlined.BarChart, "Report") }
        IconButton(onClick = { bells = true }) { Icon(Icons.Outlined.Notifications, "Reminders") }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More") }
            DropdownMenu(menu, { menu = false }) {
                @Composable fun entry(t: String, i: ImageVector, go: () -> Unit) = DropdownMenuItem(text = { Text(t) }, leadingIcon = { Icon(i, null) }, onClick = { menu = false; go() })
                entry(if (vm.app.prefs.ball) "Hide the round button" else "Round button on every screen", Icons.Outlined.BlurOn) { val on = !vm.app.prefs.ball; app.focusproject.bubble.BallService.set(ctx, on); vm.toast(if (on) "Tap it anywhere on the phone. Hold it to say something." else "The round button is off") }
                entry(if (f.off == null) "Make today an off day" else "End today's off day", OffIcon) { if (f.off == null) offAsk = true else offEnd = true }
                entry("Vault", Icons.Outlined.Lock) { ln.go("life/vault") }
                entry("Talk to the assistant", Icons.Outlined.AutoAwesome) { vm.assistantOpen.value = true }
                entry("Export everything", Icons.Outlined.FileDownload) { LifeExport.shareZip(ctx, LifeExport.all(life.items.value, life.tx.value)) }
                entry("Recycle bin", Icons.Outlined.Delete) { ln.openMain(Routes.TRASH) }
            }
        }
    }) {
        item(key = "hero") { Rise(0) { Hero(w, f, today, now, ln) } }
        item(key = "say") { Rise(1) { SayBar(ln) } }
        item(key = "quick") { Rise(2) { QuickAdd(vm, w, ln, today) } }
        item(key = "mood") { Rise(3) { MoodCard(vm, f, today, ln) } }
        item(key = "money") { Rise(4) { MoneyCard(w, ln, today) } }
        item(key = "next") { Rise(5) {
            val ahead = remember(w, today) { aheadOf(w, today, 7) }
            LCard {
                CardHead("Coming up", Icons.Outlined.Event, Sec.CALENDAR.color(), "Calendar") { ln.section("life/calendar") }
                if (ahead.isEmpty()) Text("Nothing planned for the next week. Enjoy it, or plan something.", Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                ahead.take(6).forEach { AheadRow(it, vm, ln) }
                if (ahead.size > 6) TextButton(onClick = { ln.go("life/calendar?mode=tasks") }) { Text("${ahead.size - 6} more") }
            }
        } }
        val trackers = w.items.filter { it.kind == LifeKind.TRACKER }
        item(key = "track") { Rise(6) { Column {
            Row(Modifier.padding(start = 24.dp, end = 12.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) { Text("Trackers", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); TextButton(onClick = { ln.section("life/habits") }) { Text("All") } }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                trackers.forEach { t -> TrackerTile(vm, w, t, today, now, Modifier.width(158.dp)) { ln.go("life/tracker/${t.id}") } }
                NewTile("New tracker", Modifier.width(120.dp)) { ln.create(LifeKind.TRACKER) }
            }
        } } }
        val wars = w.items.filter { it.kind == LifeKind.BADHABIT && it.tag == "ACTIVE" }
        if (wars.isNotEmpty()) item(key = "war") { Rise(7) { LCard {
            CardHead("War mode", Icons.Outlined.Shield, Sec.HABITS.color(), "All") { ln.go("life/habits?tab=war") }
            wars.forEach { h -> Line(h.title, "Best ${LifeLogic.best(h)} days", lead = { Ring((LifeLogic.runDays(h).toFloat() / LifeLogic.best(h).coerceAtLeast(1)), size = 48.dp, stroke = 5.dp, color = Sec.HABITS.color()) { Text("${LifeLogic.runDays(h)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) } },
                end = { FilledTonalButton(onClick = { ln.go("life/war/${h.id}") }) { Text("Log") } }) { ln.go("life/war/${h.id}") } }
        } } }
        val quotes = w.items.filter { it.kind == LifeKind.QUOTE }
        if (quotes.isNotEmpty()) item(key = "quote") { var shift by remember { mutableStateOf(0) }; val q = quotes[Math.floorMod((today * 31 + shift).toInt(), quotes.size)]; QuoteCard(q, onNext = { shift++ }) { ln.edit(q.id) } }
        if (f.memories.isNotEmpty()) item(key = "mem") { LCard(onClick = { ln.day(f.memories.first().day!!) }) {
            CardHead("On this day", Icons.Outlined.History, Sec.JOURNAL.color())
            f.memories.take(3).forEach { m -> Text("${LifeLogic.date(m.day!!).year}", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary); Text(m.body.replace(Regex("""!\[[^]]*]\([^)]*\)|^#+ """, RegexOption.MULTILINE), "").trim().take(220), fontFamily = Serif, maxLines = 4, overflow = TextOverflow.Ellipsis) }
        } }
        item(key = "vault") { Row(Modifier.padding(16.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("Vault", "Passwords and documents", Modifier.weight(1f), Icons.Outlined.Lock, Sec.VAULT.color()) { ln.go("life/vault") }
            Stat("People", "${w.people.size} in your life", Modifier.weight(1f), Icons.Outlined.People, Sec.PEOPLE.color()) { ln.go("life/journal?tab=people") }
        } }
    }
    if (bells) RemindersSheet(vm) { bells = false }
    if (offAsk) LifeSheet("Make today an off day", { offAsk = false }) {
        Text("It does not break your streaks, and shows as an off day everywhere.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OffDays.REASONS.forEach { r -> Line(r, icon = OffIcon, tint = MaterialTheme.colorScheme.tertiary) { OffDays.set(vm.app.prefs, LocalDate.now(), r); offAsk = false } }
    }
    if (offEnd) ConfirmDelete("today's off day", f.off, onDismiss = { offEnd = false }) { vm.run { Bin.offDay(vm.app, LocalDate.now(), f.off ?: "") } }
}

@Composable
private fun Hero(w: World, f: DayFacts, today: Long, now: Long, ln: LifeNav) {
    val c = Sec.TODAY.color(); val s = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), shape = RoundedCornerShape(32.dp), color = s.surfaceContainerLowest) {
        Column(Modifier.background(Brush.verticalGradient(listOf(c.copy(alpha = 0.26f), c.copy(alpha = 0.04f)))).padding(bottom = 16.dp)) {
            WeekStrip(w, today, { ln.day(it) }, accent = c)
            if (f.off != null) OffTag(f.off, Modifier.align(Alignment.CenterHorizontally).padding(top = 2.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).press(label = "Open today's page") { ln.day(today) }, verticalAlignment = Alignment.CenterVertically) {
                val start = LocalDate.ofEpochDay(today).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                DayDial(f.blocks, start, size = 208.dp, now = now) {
                    Counting(f.focusMs / 60000.0, style = (if (f.focusMs >= 3_600_000) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall).copy(fontWeight = FontWeight.Bold)) { m -> LifeLogic.span((m * 60_000).toLong()) }
                    Text(if (f.focusMs > 0) "studied" else "of study yet", style = MaterialTheme.typography.labelSmall, color = s.onSurfaceVariant)
                }
                Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Fact(Icons.Outlined.Payments, LifeLogic.money(f.spent), "spent", Sec.MONEY.color())
                    Fact(Icons.Outlined.Style, "${f.reviews}", "cards" + (f.recall?.let { ", $it%" } ?: ""), Sec.QUOTES.color())
                    Fact(Icons.Outlined.TaskAlt, "${f.studyDone.size + f.tasks.count { it.flag }}", "done", Sec.CALENDAR.color())
                    Fact(Icons.Outlined.AutoStories, if (f.journals.isEmpty()) "Empty" else "${f.journals.sumOf { app.focusproject.life.LifeDay.words(it.body) }}", if (f.journals.isEmpty()) "page" else "words", Sec.JOURNAL.color())
                }
            }
            TextButton(onClick = { ln.day(today) }, Modifier.align(Alignment.CenterHorizontally)) { Text("Open today's page") }
        }
    }
}

@Composable
private fun Fact(icon: ImageVector, value: String, label: String, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp), tint = tint); Spacer(Modifier.width(8.dp))
        Column { Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1); Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
    }
}

/** Opens the page where anything can be said in one breath. */
@Composable
private fun SayBar(ln: LifeNav) {
    Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp).press(label = "Say or type anything") { ln.go("life/capture") }.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerLowest).heightIn(min = 56.dp).padding(start = 20.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Say anything: \"spent 300 on lunch with @...\"", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        IconBubble(Icons.Outlined.Mic, MaterialTheme.colorScheme.primary, 44.dp, filled = true)
    }
}

@Composable
private fun QuickAdd(vm: AppViewModel, w: World, ln: LifeNav, today: Long) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp)) {
        @Composable fun b(t: String, i: ImageVector, c: Color, go: () -> Unit) = Column(Modifier.width(74.dp).press(label = t) { go() }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            IconBubble(i, c, 50.dp); Spacer(Modifier.height(5.dp)); Text(t, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
        b("Expense", Icons.Outlined.Payments, Sec.MONEY.color()) { ln.tx(kind = Tx.EXPENSE) }
        b("Write", Icons.Outlined.EditNote, Sec.JOURNAL.color()) { ln.day(today, "entry") }
        b("Event", Icons.Outlined.Event, Sec.CALENDAR.color()) { ln.create(LifeKind.EVENT, today) }
        b("Task", Icons.Outlined.TaskAlt, Sec.CALENDAR.color()) { ln.create(LifeKind.TASK, today) }
        b("Person", Icons.Outlined.PersonAdd, Sec.PEOPLE.color()) { ln.create(LifeKind.PERSON) }
        b("Quote", Icons.Outlined.FormatQuote, Sec.QUOTES.color()) { ln.create(LifeKind.QUOTE) }
        b("Book", Icons.Outlined.MenuBook, Sec.JOURNAL.color()) { ln.create(LifeKind.BOOK, tag = "READING") }
        b("Save", Icons.Outlined.BookmarkBorder, Sec.JOURNAL.color()) { ln.create(LifeKind.FIND) }
    }
}

@Composable
fun MoodRow(mood: Int, size: androidx.compose.ui.unit.Dp = 46.dp, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        (1..5).forEach { m -> Column(Modifier.weight(1f).press(label = "Mood: " + LifeLogic.moodWords[m]) { onPick(m) }, horizontalAlignment = Alignment.CenterHorizontally) {
            MoodFace(m, size = size, selected = mood == 0 || mood == m); Text(LifeLogic.moodWords[m], Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, color = if (mood == m) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        } }
    }
}

@Composable
private fun MoodCard(vm: AppViewModel, f: DayFacts, today: Long, ln: LifeNav) {
    LCard {
        CardHead(if (f.mood == 0) "How is today?" else "Today feels ${LifeLogic.moodWords[f.mood].lowercase()}", action = if (f.journals.isEmpty()) "Write" else "Open") { ln.day(today, "entry") }
        Spacer(Modifier.height(8.dp))
        MoodRow(f.mood) { m -> vm.run { vm.app.life.let { l -> val j = l.journalFor(today) ?: LifeItem(kind = LifeKind.JOURNAL, day = today); l.put(j.copy(amount = if (j.amount.toInt() == m) 0.0 else m.toDouble())) } } }
    }
}

@Composable
private fun MoneyCard(w: World, ln: LifeNav, today: Long) {
    val (from, to) = remember(today) { LifeLogic.period("MONTH", LocalDate.ofEpochDay(today)) }
    val month = remember(w.tx, from) { w.tx.filter { it.day in from..to } }
    val perDay = remember(month) { (from..today).map { d -> month.filter { it.day == d && it.kind == Tx.EXPENSE && !it.excluded }.sumOf { it.amount } } }
    val colors = rememberCategoryColors(w); val slices = slicesOf(w, month, colors, otherColor()); val total = perDay.sum()
    val prev = remember(w.tx, from) { LocalDate.ofEpochDay(from).minusMonths(1).let { p -> LifeLogic.spent(w.tx, null, p.toEpochDay(), minOf(p.toEpochDay() + (today - from), from - 1)) } }
    LifeTheme(Sec.MONEY) {
        LCard(onClick = { ln.section("life/money") }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Total balance", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Counting(LifeLogic.total(w.items, w.tx), style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
                }
                Box(Modifier.press(label = "Add transaction") { ln.tx() }) { IconBubble(Icons.Outlined.Add, MaterialTheme.colorScheme.primary, 48.dp, filled = true, description = "Add transaction") }
            }
            Spacer(Modifier.height(10.dp))
            MiniBars(perDay, { shortDay(from + it) }, LifeLogic::money, height = 72.dp, highlight = perDay.lastIndex, marks = perDay.indices.filter { w.off[LocalDate.ofEpochDay(from + it)] != null }.toSet(),
                idle = "Spent ${LifeLogic.money(total)} this month" + if (prev > 0) ", " + (Math.round((total / prev - 1) * 100).let { p -> if (p == 0L) "same as last month by now" else "${Math.abs(p)}% ${if (p > 0) "more" else "less"} than last month by now" }) else "", axis = listOf(0 to "1", perDay.lastIndex to "today").distinctBy { it.first })
            if (slices.isNotEmpty()) {
                Spacer(Modifier.height(12.dp)); StackBar(slices); Spacer(Modifier.height(6.dp))
                slices.sortedByDescending { it.value }.take(4).forEach { s -> Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(10.dp).clip(CircleShape).background(s.color)); Text(s.label, Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium); Text(LifeLogic.money(s.value), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium) } }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Transactions" to "tx", "Budgets" to "budgets", "Subscriptions" to "subs", "Bills" to "bills", "Debts" to "debts").forEach { (n, t) -> OutlinedButton(onClick = { ln.go("life/money?tab=$t") }) { Text(n) } }
            }
        }
    }
}

/** Parts of a whole in one bar, with small gaps. Its names and values are listed under it. */
@Composable
fun StackBar(slices: List<Slice>, height: androidx.compose.ui.unit.Dp = 14.dp) {
    val total = slices.sumOf { it.value }.takeIf { it > 0 } ?: return
    Row(Modifier.fillMaxWidth().height(height), horizontalArrangement = Arrangement.spacedBy(2.dp)) { slices.filter { it.value / total > 0.004 }.forEach { Box(Modifier.weight((it.value / total).toFloat()).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(it.color)) } }
}

@Composable
fun QuoteCard(q: LifeItem, onNext: (() -> Unit)? = null, onOpen: () -> Unit) {
    val c = Sec.QUOTES.color()
    LCard(onClick = onOpen, color = c.copy(alpha = 0.16f)) {
        Icon(Icons.Outlined.FormatQuote, null, Modifier.size(28.dp), tint = c)
        Text(q.body, Modifier.padding(vertical = 6.dp), fontFamily = Serif, fontSize = 20.sp, lineHeight = 28.sp, fontStyle = FontStyle.Italic, maxLines = 10, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) { Text(q.title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant); if (onNext != null) IconButton(onClick = onNext) { Icon(Icons.Outlined.Shuffle, "Another quote") } }
    }
}

@Composable
fun NewTile(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(modifier.press(label = label) { onClick() }.height(148.dp), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) { Icon(Icons.Outlined.Add, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.height(6.dp)); Text(label, style = MaterialTheme.typography.labelLarge) }
    }
}

@Composable
fun RemindersSheet(vm: AppViewModel, onDismiss: () -> Unit) {
    val prefs = vm.app.prefs; val ctx = LocalContext.current
    var morning by remember { mutableStateOf(prefs.lifeReminderHour) }; var evening by remember { mutableStateOf(prefs.lifeEveningHour) }
    LifeSheet("Reminders", onDismiss) {
        Text("Morning: bills, renewals, birthdays and tasks of the day", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Pills(listOf(-1, 6, 7, 8, 9, 10).map { it.toString() to if (it < 0) "Off" else "$it:00" }, morning.toString(), inset = 0.dp) { morning = it.toInt(); prefs.lifeReminderHour = morning; LifeReminderService.schedule(ctx) }
        Text("Evening: journal, trackers and war mode", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Pills(listOf(-1, 19, 20, 21, 22, 23).map { it.toString() to if (it < 0) "Off" else "$it:00" }, evening.toString(), inset = 0.dp) { evening = it.toInt(); prefs.lifeEveningHour = evening; LifeReminderService.schedule(ctx) }
    }
}
