package app.focusproject.ui.life

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import app.focusproject.life.DayFacts
import app.focusproject.life.LifeFacts
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifePeople
import app.focusproject.life.LifeText
import app.focusproject.life.TimeBlocks
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.OffColor
import app.focusproject.ui.OffDayBanner
import app.focusproject.ui.OffDayDialog
import app.focusproject.ui.Routes
import app.focusproject.ui.appear
import app.focusproject.ui.counted
import app.focusproject.ui.grown
import app.focusproject.ui.rememberOffDays

val moodIcons: List<ImageVector> = listOf(Icons.Outlined.Mood, Icons.Outlined.SentimentVeryDissatisfied, Icons.Outlined.SentimentDissatisfied, Icons.Outlined.SentimentNeutral, Icons.Outlined.SentimentSatisfied, Icons.Outlined.SentimentVerySatisfied)

/** Five faces. Tapping the chosen one again clears it. */
@Composable
fun MoodRow(mood: Int, onPick: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        (1..5).forEach { m -> IconToggleButton(mood == m, { onPick(if (mood == m) 0 else m) }, Modifier.size(44.dp)) { Icon(moodIcons[m], LifeLogic.moodWords[m], Modifier.size(28.dp), tint = if (mood == m) LifeArea.JOURNAL.color else MaterialTheme.colorScheme.onSurfaceVariant) } }
        if (mood in 1..5) Text(LifeLogic.moodWords[mood], Modifier.padding(start = 6.dp), softWrap = false, maxLines = 1, style = MaterialTheme.typography.labelLarge)
    }
}

/** A day from above: everything the app knows about it, put together by itself. Things can be added and ticked here too. */
@Composable
fun DayOverview(vm: AppViewModel, nav: NavHostController, f: DayFacts?, items: List<LifeItem>, day: Long, onOff: () -> Unit, onPhotos: (List<LifeItem>, Int) -> Unit, onWrite: () -> Unit) {
    var newTx by rememberSaveable { mutableStateOf(false) }
    var editTx by rememberOpenTx()
    var editTask by rememberOpen()
    val life = vm.app.life
    // Straight from where days off are kept, so a day that was just marked is not asked about again.
    val off = rememberOffDays(vm.app.prefs)[LifeLogic.date(day)]
    val people = remember(items) { LifePeople.people(items) }
    val byId = remember(items) { items.associateBy { it.id } }; val wallets = remember(items) { items.filter { it.kind == LifeKind.WALLET } }
    val toPerson: (LifeItem) -> Unit = { nav.navigate("life/person/${it.id}") }
    LazyColumn(Modifier.fillMaxSize()) {
        if (f == null) { item { Hint("Putting the day together.") }; return@LazyColumn }
        val s = f.life
        off?.let { r -> item(key = "off") { OffDayBanner(r, Modifier.padding(16.dp, 6.dp)) { vm.run { vm.app.trashBox.offDay(LifeLogic.date(day)) } } } }
        if (s.birthdays.isNotEmpty()) item(key = "birthdays") { LifeCard("Birthdays", Modifier.appear(), icon = Icons.Outlined.Cake, tint = LifeArea.JOURNAL.color) { s.birthdays.forEach { p -> Row(Modifier.fillMaxWidth().clickable { toPerson(p) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { Avatar(p, 32); Text(p.title, Modifier.padding(start = 10.dp)) } } } }
        item(key = "glance") { Glance(f, Modifier.appear()) { nav.toArea("life/calendar?tab=Day") } }
        val ticked = s.tasks.filter { it.kind == LifeKind.TASK && it.flag }
        if (f.studyDone.isNotEmpty() || ticked.isNotEmpty()) item(key = "done") { DoneCard(f.studyDone, ticked, s.tasks.count { it.kind == LifeKind.TASK && !it.flag }, Modifier.appear(1), { vm.openInApp(Routes.task(it.id)) }) { editTask = it } }
        item(key = "plans") {
            LifeCard("Plans", Modifier.appear(2), icon = Icons.Outlined.Event, tint = LifeArea.CALENDAR.color, action = { TextButton(onClick = { editTask = LifeItem(kind = LifeKind.TASK, day = day, tag = "NONE") }) { Text("Add") } }) {
                val open = s.tasks.filter { it.kind == LifeKind.EVENT || !it.flag }
                if (open.isEmpty()) Text(if (ticked.isEmpty()) "Nothing planned." else "Everything planned is done.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                open.forEach { t -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { editTask = t }, verticalAlignment = Alignment.CenterVertically) {
                    if (t.kind == LifeKind.TASK) Checkbox(t.flag, { v -> vm.run { life.setDone(byId[t.id] ?: t, v) } }) else Box(Modifier.padding(horizontal = 12.dp).size(4.dp, 34.dp).background(Color(LifeFacts.eventColor(t)), RoundedCornerShape(2.dp)))
                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) { MentionText(t.title, people, style = MaterialTheme.typography.bodyLarge, maxLines = 2, onPerson = toPerson); t.at?.let { a -> Text(TimeBlocks.at(a) + (if (t.kind == LifeKind.EVENT && t.amount > 0) " to " + TimeBlocks.at(a + (t.amount * 60_000).toLong()) else ""), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                } }
            }
        }
        item(key = "money") {
            MoneyCard("Money", Modifier.appear(3), more = "Add", onMore = { newTx = true }) {
                if (s.tx.isEmpty() && s.bills.isEmpty()) Text("Nothing spent or received.", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Stat(cash(s.spent), "spent"); if (s.earned > 0) Stat(cash(s.earned), "received", color = moneyIn)
                    val av = s.tx.filter { it.avoidable || it.waste }.sumOf { it.amount }; if (av > 0) Stat(cash(av), "avoidable or wasted")
                }
                val walletById = wallets.associateBy { it.id }
                s.tx.forEachIndexed { i, t -> if (i > 0) CardLine(); TxRow(t, byId, walletById) { editTx = t } }
                s.bills.forEach { b -> CardLine(); MoneyRow(b.title, "Due today", cash(b.amount), onClick = { nav.toArea("life/money?tab=${if (b.kind == LifeKind.SUBSCRIPTION) "Subscriptions" else "Bills"}") }) { AreaDot(Icons.Outlined.EventRepeat, amber, 42) } }
            }
        }
        if (f.cards > 0 || f.mistakes.isNotEmpty() || f.kpis.isNotEmpty() || f.byTask.isNotEmpty() || f.timeLogs.isNotEmpty()) item(key = "study") { StudyCard(f, Modifier.appear(4)) }
        if (s.tracks.any { it.at == null } || s.slips.isNotEmpty() || f.warlogs.isNotEmpty()) item(key = "habits") {
            LifeCard("Habits", Modifier.appear(5), icon = LifeArea.HABITS.icon, tint = LifeArea.HABITS.color, onClick = { nav.toArea("life/habits") }) {
                s.tracks.filter { it.at == null }.forEach { t -> Pair2(t.title, (byId[t.ref]?.let { LifeLogic.trackerValue(it, t.amount) } ?: LifeLogic.money(t.amount)), t.body) }
                f.warlogs.forEach { Pair2(it.title, warWord(it.tag), it.body) }
                s.slips.forEach { Pair2(it.title, "slipped", it.body, MaterialTheme.colorScheme.error) }
            }
        }
        item(key = "journal") {
            LifeCard("Journal", Modifier.appear(6), icon = LifeArea.JOURNAL.icon, tint = LifeArea.JOURNAL.color, onClick = onWrite) {
                val words = s.journal?.let { LifeText.plain(it.body) }.orEmpty()
                if (words.isBlank()) Text("Nothing written for this day. Tap to write.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else MentionText(words.replace(Regex("(?m)^#+[ \\t]+"), "").replace(Regex("\n{2,}"), "\n"), people, maxLines = 8, onPerson = toPerson, onTag = { nav.navigate("life/journal?tab=Entries&q=%23$it") })
            }
        }
        if (f.photos.isNotEmpty()) item(key = "photos") { PictureSet(f.photos.map { it.url to it.title }, height = 220.dp) { onPhotos(f.photos, it) } }
        if (f.pages.isNotEmpty()) item(key = "pages") { LifeCard(if (f.pages.size == 1) "A note from this day" else "Notes from this day", Modifier.appear(7), icon = LifeArea.NOTES.icon, tint = LifeArea.NOTES.color) { NoteLines(f.pages.take(12).map { byId[it.id] ?: it }, items) { nav.navigate("life/note/${it.id}") } } }
        if (f.notes.isNotEmpty()) item(key = "notes") { LifeCard("Study notes", icon = Icons.Outlined.StickyNote2, tint = LifeArea.CALENDAR.color) { f.notes.take(12).forEach { (id, t) -> Text(t, Modifier.fillMaxWidth().clickable { vm.openInApp(Routes.note(id)) }.padding(vertical = 7.dp), maxLines = 1, overflow = TextOverflow.Ellipsis) } } }
        if (f.quotes.isNotEmpty()) item(key = "quotes") { LifeCard("Quotes saved", icon = Icons.Outlined.FormatQuote, tint = LifeArea.JOURNAL.color) { f.quotes.forEach { q -> Column(Modifier.fillMaxWidth().clickable { nav.navigate("life/item/${q.id}") }.padding(vertical = 6.dp)) { Text("\u201C${q.body}\u201D", style = MaterialTheme.typography.bodyLarge, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic); if (q.title.isNotBlank()) Text(q.title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } } } }
        if (f.books.isNotEmpty() || f.finds.isNotEmpty()) item(key = "saved") { LifeCard("Saved", icon = Icons.Outlined.Bookmark, tint = LifeArea.JOURNAL.color) { (f.books + f.finds).forEach { x -> Pair2(x.title, if (x.kind == LifeKind.BOOK) "Book" else x.tag, "", onClick = { nav.navigate("life/item/${x.id}") }) } } }
        if (s.onThisDay.isNotEmpty()) item(key = "before") {
            LifeCard("On this day", icon = Icons.Outlined.History, tint = LifeArea.JOURNAL.color) { s.onThisDay.take(4).forEach { e -> Column(Modifier.fillMaxWidth().clickable { nav.navigate("life/entry/${e.day}") }.padding(vertical = 6.dp)) { Text("${LifeLogic.date(e.day!!).year}", style = MaterialTheme.typography.labelLarge, color = LifeArea.JOURNAL.ink); Text(LifeText.plain(e.body), maxLines = 4, overflow = TextOverflow.Ellipsis) } } }
        }
        item(key = "doors") {
            Surface(Modifier.fillMaxWidth().padding(16.dp, 8.dp), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) { Column(Modifier.padding(vertical = 6.dp)) {
                DoorRow(Icons.Outlined.Assessment, "Report of this day", "To read, print or save as a PDF", LifeArea.HOME.color) { nav.navigate("life/report?day=$day&kind=DAY") }
                DoorRow(Icons.Outlined.BeachAccess, if (off == null) "Mark as day off" else "Day off: $off", if (off == null) "Rest does not break your streak" else "Tap to change it or take it back", OffColor, onClick = onOff)
            } }
            Gap(40)
        }
    }
    if (newTx || editTx != null) TxDialog(vm, editTx, wallets, items.filter { it.kind == LifeKind.CATEGORY }, defaultDay = day) { newTx = false; editTx = null }
    editTask?.let { t -> PlanDialog(vm, byId[t.id] ?: t, items) { editTask = null } }
}

/** A name on the left and what it came to on the right, with a word under the name. */
@Composable
private fun Pair2(name: String, value: String, sub: String = "", color: Color = Color.Unspecified, onClick: (() -> Unit)? = null) = Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis); if (sub.isNotBlank()) Text(LifeText.plain(sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
    Text(value, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleSmall, color = color)
}

/** The day in four numbers and one line of its hours. */
@Composable
private fun Glance(f: DayFacts, modifier: Modifier, onHours: () -> Unit) {
    val done = f.studyDone.size + f.life.tasks.count { it.kind == LifeKind.TASK && it.flag }
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(LifeLogic.minutes(counted(f.focusMin.toDouble()).toLong()), "studied", Icons.Outlined.School, LifeArea.CALENDAR.color, Modifier.weight(1f)); Tile("${counted(done.toDouble()).toInt()}", if (done == 1) "thing done" else "things done", Icons.Outlined.TaskAlt, LifeArea.MONEY.color, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(cash(f.life.spent), "spent", LifeArea.MONEY.icon, LifeArea.HABITS.color, Modifier.weight(1f))
            val m = f.life.journal?.amount?.toInt()?.coerceIn(0, 5) ?: 0
            if (m > 0) Tile(LifeLogic.moodWords[m], "the day felt", moodIcons[m], LifeArea.JOURNAL.color, Modifier.weight(1f)) else Tile("${f.cards}", "cards answered", Icons.Outlined.Layers, LifeArea.JOURNAL.color, Modifier.weight(1f))
        }
        if (f.blocks.any { it.kind != LifeKind.TASK || it.minutes > 0 }) Surface(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable(onClick = onHours), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) { Box(Modifier.padding(14.dp)) { DayRibbon(f.blocks) } }
    }
}

@Composable
private fun Tile(value: String, label: String, icon: ImageVector, tint: Color, modifier: Modifier) = Row(modifier.background(tint.copy(alpha = 0.13f), RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, null, Modifier.size(26.dp), tint = tint); Column(Modifier.padding(start = 12.dp)) { Text(value, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
}

/**
 * What was finished: how many, a bar of whose they were, and each project's tasks on a line in its colour, with the hour
 * and the time that went into them. A long list shows its first ones.
 */
@Composable
fun DoneCard(study: List<DayFacts.Done>, own: List<LifeItem>, open: Int, modifier: Modifier = Modifier, onStudy: (DayFacts.Done) -> Unit, onOwn: (LifeItem) -> Unit) {
    val groups = remember(study) { study.groupBy { it.project.ifBlank { "Study" } }.entries.sortedByDescending { it.value.size } }; val total = study.size + own.size; val tint = LifeArea.MONEY.color
    LifeCard(null, modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val g = grown(total); val track = MaterialTheme.colorScheme.surfaceContainerHighest
            Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize().padding(4.dp)) { val w = 7.dp.toPx(); drawArc(track, 0f, 360f, false, style = Stroke(w)); drawArc(tint, -90f, 360f * g * total / (total + open).coerceAtLeast(1), false, style = Stroke(w, cap = StrokeCap.Round)) }
                Text("$total", style = MaterialTheme.typography.titleLarge)
            }
            Column(Modifier.padding(start = 14.dp)) { Text(if (total == 1) "One thing done" else "$total things done", style = MaterialTheme.typography.titleMedium)
                Text(listOfNotNull(study.sumOf { it.minutes }.takeIf { it > 0 }?.let { "${LifeLogic.minutes(it)} on them" }, if (open > 0) "$open of today's plans still open" else null).joinToString("  ·  ").ifBlank { if (groups.size > 1) "In ${groups.size} projects" else groups.firstOrNull()?.key ?: "Your own list" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (groups.size + (if (own.isEmpty()) 0 else 1) > 1) Row(Modifier.fillMaxWidth().padding(top = 12.dp).height(8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            groups.forEach { (_, l) -> Box(Modifier.weight(l.size.toFloat()).fillMaxHeight().background(Color(l.first().color), RoundedCornerShape(4.dp))) }; if (own.isNotEmpty()) Box(Modifier.weight(own.size.toFloat()).fillMaxHeight().background(LifeArea.CALENDAR.color, RoundedCornerShape(4.dp)))
        }
        groups.forEach { (name, l) -> DoneGroup(name, l.size, Color(l.first().color), l, { it.id }) { d -> DoneRow(d.title, listOfNotNull(d.habit.takeIf { it.isNotBlank() && it != d.title }, TimeBlocks.at(d.at), d.minutes.takeIf { it > 0 }?.let { LifeLogic.minutes(it) }).joinToString("  ·  ")) { onStudy(d) } } }
        if (own.isNotEmpty()) DoneGroup("My list", own.size, LifeArea.CALENDAR.color, own, { it.id }) { t -> DoneRow(LifeText.plain(t.title), t.at?.let { TimeBlocks.at(it) }.orEmpty()) { onOwn(t) } }
    }
}

@Composable
private fun <T> DoneGroup(name: String, n: Int, color: Color, list: List<T>, id: (T) -> String, row: @Composable (T) -> Unit) {
    var all by rememberSaveable(name) { mutableStateOf(false) }; val line = color.copy(alpha = 0.35f)
    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(12.dp).background(color, RoundedCornerShape(4.dp))); Text(name, Modifier.weight(1f).padding(start = 10.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis); Text("$n", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    (if (all) list else list.take(5)).forEachIndexed { i, x -> key(id(x)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).appear(i)) {
            // The line that joins them, and the tick on it.
            Box(Modifier.width(24.dp).fillMaxHeight().drawBehind { val cx = 12.dp.toPx(); drawLine(line, Offset(cx, 0f), Offset(cx, if (i == (if (all) list.size else minOf(5, list.size)) - 1) 20.dp.toPx() else size.height), 2.dp.toPx()) }, contentAlignment = Alignment.TopCenter) {
                Box(Modifier.padding(top = 9.dp).size(20.dp).background(color, CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Check, null, Modifier.size(14.dp), tint = if (color.luminance() > 0.45f) Color(0xFF191919) else Color.White) }
            }
            Box(Modifier.weight(1f).padding(start = 10.dp)) { row(x) }
        }
    } }
    if (list.size > 5) TextButton(onClick = { all = !all }, contentPadding = PaddingValues(horizontal = 12.dp)) { Text(if (all) "Show fewer" else "${list.size - 5} more") }
}

@Composable
private fun DoneRow(title: String, sub: String, onClick: () -> Unit) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 7.dp)) {
    Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis); if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Where the study time went, how the cards went, and what was noted. */
@Composable
private fun StudyCard(f: DayFacts, modifier: Modifier) = LifeCard("Time and study", modifier, icon = Icons.Outlined.School, tint = LifeArea.CALENDAR.color) {
    if (f.focusMin > 0) Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) { Stat(LifeLogic.minutes(f.focusMin), "studied"); Stat(LifeLogic.minutes(f.breakMin), "breaks"); Stat("${f.sessions}", if (f.sessions == 1) "session" else "sessions") }
    val most = maxOf(f.byTask.maxOfOrNull { it.minutes } ?: 0, f.timeLogs.maxOfOrNull { it.minutes } ?: 0, 1); val g = grown(f.day)
    (f.byTask.take(8) + f.timeLogs.take(6)).forEach { b -> Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row { Text(b.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium); Text(LifeLogic.minutes(b.minutes), Modifier.padding(start = 10.dp), style = MaterialTheme.typography.labelLarge) }
        Box(Modifier.padding(top = 4.dp).fillMaxWidth((b.minutes.toFloat() / most * g).coerceIn(0.01f, 1f)).height(6.dp).background(Color(b.color), RoundedCornerShape(3.dp)))
    } }
    if (f.cards > 0) Pair2("Flashcards", "${f.cards}", "${f.cardsRight * 100 / f.cards}% remembered")
    f.kpis.forEach { k -> Pair2(k.substringBefore(": "), k.substringAfter(": ")) }
    f.mistakes.forEach { Pair2(it, "noted", "Mistake") }
}

internal fun warWord(tag: String) = when (tag) { "WIN" -> "resisted"; "URGE" -> "urge"; else -> "note" }
