package app.focusproject.ui.life

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.SentimentDissatisfied
import androidx.compose.material.icons.outlined.SentimentNeutral
import androidx.compose.material.icons.outlined.SentimentSatisfied
import androidx.compose.material.icons.outlined.SentimentVeryDissatisfied
import androidx.compose.material.icons.outlined.SentimentVerySatisfied
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import app.focusproject.life.DayFacts
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifePeople
import app.focusproject.life.TimeBlocks
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.OffDayBanner
import app.focusproject.ui.OffDayDialog
import app.focusproject.ui.Routes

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
fun DayOverview(vm: AppViewModel, nav: NavHostController, f: DayFacts?, items: List<LifeItem>, day: Long, onWrite: () -> Unit) {
    var newTx by remember { mutableStateOf(false) }
    var editTx by remember { mutableStateOf<MoneyTx?>(null) }
    var editTask by remember { mutableStateOf<LifeItem?>(null) }
    var photo by remember { mutableStateOf<LifeItem?>(null) }
    var markOff by remember { mutableStateOf(false) }
    val life = vm.app.life
    val people = remember(items) { LifePeople.people(items) }
    val byId = remember(items) { items.associateBy { it.id } }
    val toPerson: (LifeItem) -> Unit = { nav.navigate("life/person/${it.id}") }
    LazyColumn {
        if (f == null) { item { Hint("Putting the day together.") }; return@LazyColumn }
        val s = f.life
        f.off?.let { r -> item { OffDayBanner(r, Modifier.padding(16.dp, 6.dp)) { vm.run { vm.app.trashBox.offDay(LifeLogic.date(day)) } } } }
        if (s.birthdays.isNotEmpty()) item { LifeCard("Birthdays", icon = Icons.Outlined.Cake, tint = LifeArea.JOURNAL.color) { s.birthdays.forEach { p -> Row(Modifier.fillMaxWidth().clickable { toPerson(p) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { Avatar(p, 32); Text(p.title, Modifier.padding(start = 10.dp)) } } } }
        item {
            LifeCard("Journal", icon = LifeArea.JOURNAL.icon, tint = LifeArea.JOURNAL.color, onClick = onWrite) {
                val j = s.journal
                if (j == null || j.body.isBlank()) Text("Nothing written for this day. Tap to write.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else MentionText(j.body, people, maxLines = 8, onPerson = toPerson, onTag = { nav.navigate("life/journal?tab=Entries&q=%23$it") })
            }
        }
        if (f.focusMin > 0 || f.blocks.isNotEmpty()) item {
            LifeCard("Time", icon = Icons.Outlined.School, tint = LifeArea.CALENDAR.color, onClick = { nav.toArea("life/calendar?tab=Day") }) {
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) { Stat(LifeLogic.minutes(f.focusMin), "studied"); Stat(LifeLogic.minutes(f.breakMin), "breaks"); Stat("${f.sessions}", "sessions") }
                Gap(10); DayRibbon(f.blocks)
                if (f.byTask.isNotEmpty()) Gap(8)
                f.byTask.take(8).forEach { Row(Modifier.fillMaxWidth()) { Text(it.name, Modifier.weight(1f), maxLines = 1); Text(LifeLogic.minutes(it.minutes), color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                f.timeLogs.forEach { Row(Modifier.fillMaxWidth()) { Text(it.name, Modifier.weight(1f), maxLines = 1); Text(LifeLogic.minutes(it.minutes) + " tracked", color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            }
        }
        item {
            LifeCard("Plans", icon = Icons.Outlined.Event, tint = LifeArea.CALENDAR.color, action = { TextButton(onClick = { editTask = LifeItem(kind = LifeKind.TASK, day = day, tag = "NONE") }) { Text("Add") } }) {
                if (s.tasks.isEmpty()) Text("Nothing planned.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                s.tasks.forEach { t -> Row(Modifier.fillMaxWidth().clickable { editTask = t }, verticalAlignment = Alignment.CenterVertically) {
                    if (t.kind == LifeKind.TASK) Checkbox(t.flag, { v -> vm.run { life.setDone(t, v) } }) else Icon(Icons.Outlined.Event, null, Modifier.padding(12.dp))
                    Text((t.at?.let { TimeBlocks.at(it) + "  " } ?: "") + t.title, Modifier.weight(1f))
                } }
            }
        }
        item {
            LifeCard("Money", icon = LifeArea.MONEY.icon, tint = LifeArea.MONEY.color, action = { TextButton(onClick = { newTx = true }) { Text("Add transaction") } }) {
                if (s.tx.isEmpty()) Text("No transactions.", color = MaterialTheme.colorScheme.onSurfaceVariant) else Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Stat(LifeLogic.money(s.spent), "spent"); if (s.earned > 0) Stat(LifeLogic.money(s.earned), "received")
                    val av = s.tx.filter { it.avoidable || it.waste }.sumOf { it.amount }; if (av > 0) Stat(LifeLogic.money(av), "avoidable or wasted")
                }
                s.tx.forEach { t -> Row(Modifier.fillMaxWidth().clickable { editTx = t }.padding(vertical = 5.dp)) {
                    Text(listOf(if (t.kind == Tx.TRANSFER) "Transfer" else LifeLogic.categoryPath(byId, t.categoryId).ifBlank { "Uncategorised" }, t.note).filter { it.isNotBlank() }.joinToString("  ·  "), Modifier.weight(1f), maxLines = 1)
                    Text((if (t.kind == Tx.EXPENSE) "-" else if (t.kind == Tx.INCOME) "+" else "") + LifeLogic.money(t.amount))
                } }
                s.bills.forEach { Text("Due: ${it.title} ${LifeLogic.money(it.amount)}", Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        if (f.cards > 0 || f.studyDone.isNotEmpty() || f.mistakes.isNotEmpty() || f.kpis.isNotEmpty()) item {
            LifeCard("Study", icon = Icons.Outlined.Layers, tint = LifeArea.CALENDAR.color) {
                if (f.cards > 0) Text("${f.cards} flashcards, ${f.cardsRight * 100 / f.cards}% remembered")
                f.studyDone.forEach { Text("Finished: $it") }; f.mistakes.forEach { Text("Mistake noted: $it") }; f.kpis.forEach { Text(it) }
            }
        }
        if (s.tracks.any { it.at == null } || s.slips.isNotEmpty() || f.warlogs.isNotEmpty()) item {
            LifeCard("Habits", icon = LifeArea.HABITS.icon, tint = LifeArea.HABITS.color, onClick = { nav.toArea("life/habits") }) {
                s.tracks.filter { it.at == null }.forEach { t -> Text("${t.title}: " + (byId[t.ref]?.let { LifeLogic.trackerValue(it, t.amount) } ?: LifeLogic.money(t.amount)) + if (t.body.isBlank()) "" else ", ${t.body}") }
                f.warlogs.forEach { Text("${it.title}: ${warWord(it.tag)}" + (if (it.body.isBlank()) "" else ", ${it.body}")) }
                s.slips.forEach { Text("Slipped: ${it.title}" + (if (it.body.isBlank()) "" else ", ${it.body}"), color = MaterialTheme.colorScheme.error) }
            }
        }
        if (f.photos.isNotEmpty()) item {
            LifeCard("Photos", icon = Icons.Outlined.PhotoLibrary, tint = LifeArea.JOURNAL.color) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { f.photos.forEach { p -> Thumb(p.url, p.title, Modifier.size(120.dp)) { photo = p } } }
            }
        }
        if (f.notes.isNotEmpty()) item { LifeCard("Notes", icon = Icons.Outlined.StickyNote2, tint = LifeArea.CALENDAR.color) { f.notes.take(12).forEach { (id, t) -> Text(t, Modifier.fillMaxWidth().clickable { vm.openInApp(Routes.note(id)) }.padding(vertical = 5.dp), maxLines = 1) } } }
        if (f.quotes.isNotEmpty()) item { LifeCard("Quotes saved", icon = Icons.Outlined.FormatQuote, tint = LifeArea.JOURNAL.color) { f.quotes.forEach { Text("\u201C${it.body}\u201D" + (if (it.title.isBlank()) "" else "  ${it.title}"), Modifier.padding(vertical = 4.dp)) } } }
        if (f.books.isNotEmpty() || f.finds.isNotEmpty()) item { LifeCard("Saved", icon = Icons.Outlined.Bookmark, tint = LifeArea.JOURNAL.color) { f.books.forEach { Text("Book: ${it.title}") }; f.finds.forEach { Text(it.title) } } }
        if (s.onThisDay.isNotEmpty()) item {
            LifeCard("On this day", icon = Icons.Outlined.History, tint = LifeArea.JOURNAL.color) { s.onThisDay.take(4).forEach { e -> Column(Modifier.fillMaxWidth().clickable { nav.navigate("life/entry/${e.day}") }.padding(vertical = 4.dp)) { Text("${LifeLogic.date(e.day!!).year}", style = MaterialTheme.typography.labelMedium); Text(e.body, maxLines = 4) } } }
        }
        item {
            Row(Modifier.padding(16.dp)) {
                TextButton(onClick = { nav.navigate("life/report?day=$day&kind=DAY") }) { Icon(Icons.Outlined.Receipt, null); Text("  Report of this day") }
                if (f.off == null) TextButton(onClick = { markOff = true }) { Text("Mark as day off") }
            }
            Gap(40)
        }
    }
    if (newTx || editTx != null) TxDialog(vm, editTx, items.filter { it.kind == LifeKind.WALLET }, items.filter { it.kind == LifeKind.CATEGORY }, defaultDay = day) { newTx = false; editTx = null }
    editTask?.let { TaskDialog(vm, it, items) { editTask = null } }
    photo?.let { PhotoDialog(vm, it) { photo = null } }
    if (markOff) OffDayDialog(vm.app.prefs, LifeLogic.date(day)) { markOff = false }
}

internal fun warWord(tag: String) = when (tag) { "WIN" -> "resisted"; "URGE" -> "urge"; else -> "note" }
