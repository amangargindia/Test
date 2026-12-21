package app.focusproject.ui.life

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Alignment
import app.focusproject.life.LifeDay
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.life.LifeLogic
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.OutlinedTextField
import java.time.LocalDate

private val tabs = listOf("Entries", "People", "Books", "Quotes", "Lists", "Collections")

/** The Journal module: daily entries with @people, people and birthdays, books, quotes, lists (groceries too) and saved finds. */
@Composable
fun JournalScreen(vm: AppViewModel, nav: NavHostController, startTab: Int = 0) {
    val items by vm.app.life.items.collectAsState()
    var tab by remember { mutableStateOf(startTab) }
    var editing by remember { mutableStateOf<LifeItem?>(null) }
    var listName by remember { mutableStateOf<String?>(null) }
    var newList by remember { mutableStateOf(false) }
    val life = vm.app.life
    val context = LocalContext.current

    LifeScaffold("Journal", nav, fab = {
        FloatingActionButton(onClick = {
            editing = when (tab) {
                0 -> items.firstOrNull { it.kind == LifeKind.JOURNAL && it.day == LifeLogic.today() } ?: LifeItem(kind = LifeKind.JOURNAL, day = LifeLogic.today())
                1 -> LifeItem(kind = LifeKind.PERSON); 2 -> LifeItem(kind = LifeKind.BOOK, tag = "TO_READ"); 3 -> LifeItem(kind = LifeKind.QUOTE)
                4 -> { newList = true; null }
                else -> LifeItem(kind = LifeKind.FIND)
            }
        }) { Icon(Icons.Outlined.Add, "Add") }
    }) { pad ->
        Column(Modifier.padding(pad)) {
            ScrollableTabRow(tab, edgePadding = 8.dp) { tabs.forEachIndexed { i, n -> Tab(tab == i, { tab = i }, text = { Text(n) }) } }
            when (tab) {
                0 -> EntriesTab(items, { editing = it }, { nav.navigate("life/day/$it") })
                1 -> PeopleTab(items) { editing = it }
                2 -> BooksTab(items) { editing = it }
                3 -> QuotesTab(items) { editing = it }
                4 -> ListsTab(vm, items, listName, { listName = it })
                else -> FindsTab(items, onOpen = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) { editing = it }
            }
        }
    }
    editing?.let { JournalDialog(vm, it, items) { editing = null } }
    if (newList) {
        var name by remember { mutableStateOf("") }
        FormDialog("New list", canSave = name.isNotBlank(), onDismiss = { newList = false }, onSave = { vm.run { life.put(LifeItem(kind = LifeKind.LISTNAME, title = name.trim())) }; listName = name.trim(); newList = false }) {
            Field(name, { name = it }, "Name (groceries, to watch, gift ideas)")
        }
    }
}

@Composable
private fun EntriesTab(items: List<LifeItem>, onEdit: (LifeItem) -> Unit, onDay: (Long) -> Unit) {
    var q by remember { mutableStateOf("") }
    var tag by remember { mutableStateOf("") }
    var onlyStars by remember { mutableStateOf(false) }
    val all = items.filter { it.kind == LifeKind.JOURNAL }
    val tags = all.flatMap { LifeDay.tags(it.body) }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(12).map { it.key }
    val people = items.filter { it.kind == LifeKind.PERSON }
    val entries = all.filter { (q.isBlank() || it.body.contains(q, true) || it.title.contains(q, true)) && (tag.isBlank() || tag in LifeDay.tags(it.body)) && (!onlyStars || it.flag) }
        .sortedWith(compareByDescending<LifeItem> { it.day })
    val today = LifeLogic.today()
    val last30 = (29 downTo 0).map { d -> all.firstOrNull { it.day == today - d }?.amount ?: 0.0 }
    val memories = all.filter { e -> e.day != null && e.day!! < today && LifeLogic.date(e.day!!).let { d -> LifeLogic.date(today).let { t -> d.monthValue == t.monthValue && d.dayOfMonth == t.dayOfMonth } } }
    LazyColumn {
        item {
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(16.dp, 8.dp), singleLine = true, label = { Text("Search entries") })
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("${LifeDay.writingStreak(items)} day streak", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text("${all.size} entries  ·  ${all.sumOf { LifeDay.words(it.body) }} words", style = MaterialTheme.typography.bodySmall)
            }
            if (last30.any { it > 0 }) {
                Text("Mood, last 30 days", Modifier.padding(16.dp, 8.dp, 16.dp, 2.dp), style = MaterialTheme.typography.labelSmall)
                Row(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.Bottom) {
                    last30.forEach { m -> Box(Modifier.weight(1f).padding(horizontal = 0.5.dp).fillMaxHeight((m / 5.0).toFloat().coerceIn(0.05f, 1f)).background(if (m <= 0) MaterialTheme.colorScheme.surfaceVariant else if (m >= 4) MaterialTheme.colorScheme.primary else if (m <= 2) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary)) }
                }
                val rated = last30.filter { it > 0 }
                Text("Average ${"%.1f".format(rated.average())} of 5 over ${rated.size} rated days", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall)
            }
            if (memories.isNotEmpty()) Text("On this day: " + memories.take(3).joinToString("  ·  ") { "${LifeLogic.date(it.day!!).year}: ${it.body.take(60)}" }, Modifier.padding(16.dp, 8.dp), style = MaterialTheme.typography.bodySmall)
            Row(Modifier.padding(horizontal = 12.dp)) {
                androidx.compose.material3.FilterChip(onlyStars, { onlyStars = !onlyStars }, label = { Text("Favourites") })
            }
            if (tags.isNotEmpty()) Row(Modifier.padding(horizontal = 12.dp).horizontalScroll(rememberScrollState())) { Chips(listOf("" to "All tags") + tags.map { it to "#$it" }, tag) { tag = it } }
        }
        if (entries.isEmpty()) item { Hint("No entries. Tap + and speak: today's entry opens, and everything you say goes in. Write @Name to link a person and #tag to group entries.") }
        items(entries, key = { it.id }) { e ->
            LifeRow((if (e.flag) "* " else "") + LifeLogic.dayLabel(e.day) + (e.title.takeIf { it.isNotBlank() }?.let { "  ·  $it" } ?: ""), subtitle = e.body.take(160),
                trailing = LifeLogic.moodWords.getOrNull(e.amount.toInt()).orEmpty(), onClick = { onEdit(e) }, onLongClick = { e.day?.let(onDay) })
        }
    }
}

@Composable
private fun PeopleTab(items: List<LifeItem>, onEdit: (LifeItem) -> Unit) {
    val people = items.filter { it.kind == LifeKind.PERSON }.sortedBy { LifeLogic.nextBirthday(it)?.first ?: LocalDate.MAX }
    val entries = items.filter { it.kind == LifeKind.JOURNAL }
    LazyColumn {
        if (people.isEmpty()) item { Hint("Add the people in your life, with birthdays. Mention them in the journal with @Name and their page lists everything you wrote about them.") }
        items(people, key = { it.id }) { p ->
            val nb = LifeLogic.nextBirthday(p)
            val n = LifeLogic.mentions(entries, p).size
            LifeRow(p.title, subtitle = listOfNotNull(nb?.let { (d, age) -> "Birthday ${LifeLogic.dayLabel(d.toEpochDay())}" + (age?.let { " (turns $it)" } ?: "") }, if (n > 0) "$n mention${if (n == 1) "" else "s"}" else null).joinToString("  ·  "), onClick = { onEdit(p) })
        }
    }
}

@Composable
private fun BooksTab(items: List<LifeItem>, onEdit: (LifeItem) -> Unit) {
    val books = items.filter { it.kind == LifeKind.BOOK }
    val quotes = items.filter { it.kind == LifeKind.QUOTE }
    val names = mapOf("READING" to "Reading now", "TO_READ" to "To read", "DONE" to "Finished")
    LazyColumn {
        if (books.isEmpty()) item { Hint("Track books: to read, reading, finished. Quotes you save can be linked to a book.") }
        names.forEach { (st, label) ->
            val l = books.filter { it.tag == st }
            if (l.isNotEmpty()) {
                item(key = st) { Text(label, Modifier.padding(16.dp, 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
                items(l, key = { it.id }) { b -> LifeRow(b.title, subtitle = listOf(b.extra, "${quotes.count { it.ref == b.id }} quotes", if (b.amount > 0) "${b.amount.toInt()}/5" else "").filter { it.isNotBlank() && it != "0 quotes" }.joinToString("  ·  "), onClick = { onEdit(b) }) }
            }
        }
    }
}

@Composable
private fun QuotesTab(items: List<LifeItem>, onEdit: (LifeItem) -> Unit) {
    val quotes = items.filter { it.kind == LifeKind.QUOTE }
    LazyColumn {
        if (quotes.isEmpty()) item { Hint("Save quotes you want to keep, with the book or person they come from.") }
        items(quotes, key = { it.id }) { q -> LifeRow("\u201C" + q.body.take(240) + "\u201D", subtitle = q.title, onClick = { onEdit(q) }) }
    }
}

@Composable
private fun ListsTab(vm: AppViewModel, items: List<LifeItem>, current: String?, onPick: (String?) -> Unit) {
    val life = vm.app.life
    val names = (items.filter { it.kind == LifeKind.LISTNAME }.map { it.title } + items.filter { it.kind == LifeKind.LISTITEM }.map { it.tag }).distinct().filter { it.isNotBlank() }
    val sel = current?.takeIf { it in names } ?: names.firstOrNull()
    var add by remember { mutableStateOf("") }
    Column {
        if (names.isEmpty()) Hint("No lists. Tap + to make one, such as Groceries, then add items by voice. \"Add milk and eggs to groceries\" works in the assistant.")
        if (names.isNotEmpty()) ScrollableTabRow(names.indexOf(sel).coerceAtLeast(0), edgePadding = 8.dp) { names.forEach { n -> Tab(n == sel, { onPick(n) }, text = { Text(n) }) } }
        if (sel != null) {
            Row(Modifier.padding(16.dp, 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                OutlinedTextField(add, { add = it }, Modifier.weight(1f), singleLine = true, label = { Text("Add to $sel") })
                IconButton(onClick = { if (add.isNotBlank()) { val t = add; add = ""; vm.run { t.split(Regex(",|\\band\\b|\\n")).map { it.trim() }.filter { it.isNotEmpty() }.forEach { life.put(LifeItem(kind = LifeKind.LISTITEM, tag = sel, title = it)) } } } }) { Icon(Icons.Outlined.Add, "Add item") }
            }
            val its = items.filter { it.kind == LifeKind.LISTITEM && it.tag == sel }.sortedBy { it.flag }
            LazyColumn {
                items(its, key = { it.id }) { it ->
                    LifeRow(it.title, onClick = { vm.run { life.put(it.copy(flag = !it.flag)) } },
                        leading = { Icon(if (it.flag) Icons.Outlined.Check else Icons.Outlined.CheckBoxOutlineBlank, if (it.flag) "Done" else "Not done") },
                        trailing = if (it.flag) "done" else "", onLongClick = { vm.run { life.delete(it.id) } })
                }
                item {
                    Row(Modifier.padding(horizontal = 16.dp)) {
                        if (its.any { it.flag }) TextButton(onClick = { vm.run { its.filter { it.flag }.forEach { life.delete(it.id) } } }) { Text("Clear done") }
                        TextButton(onClick = { vm.run { its.forEach { life.delete(it.id) }; items.filter { it.kind == LifeKind.LISTNAME && it.title == sel }.forEach { life.delete(it.id) } }; onPick(null) }) { Text("Delete list", color = MaterialTheme.colorScheme.error) }
                    }
                    Hint("Tap to tick. Long-press an item to remove it.")
                }
            }
        }
    }
}

@Composable
private fun FindsTab(items: List<LifeItem>, onOpen: (String) -> Unit, onEdit: (LifeItem) -> Unit) {
    val finds = items.filter { it.kind == LifeKind.FIND }
    var cat by remember { mutableStateOf("") }
    val cats = finds.map { it.tag }.filter { it.isNotBlank() }.distinct()
    LazyColumn {
        if (finds.isEmpty()) item { Hint("A place for things you find: articles, videos, ideas, places. Add a link and a short summary, and tag them to keep them apart.") }
        if (cats.isNotEmpty()) item { Row(Modifier.padding(horizontal = 12.dp)) { Chips(listOf("" to "All") + cats.map { it to it }, cat) { cat = it } } }
        items(finds.filter { cat.isBlank() || it.tag == cat }, key = { it.id }) { f ->
            LifeRow(f.title, subtitle = listOf(f.tag, f.body.take(100)).filter { it.isNotBlank() }.joinToString("  ·  "), onClick = { onEdit(f) },
                leading = if (f.url.isNotBlank()) ({ IconButton(onClick = { onOpen(f.url) }) { Icon(Icons.Outlined.OpenInNew, "Open link") } }) else null)
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------- editor

@Composable
internal fun JournalDialog(vm: AppViewModel, item: LifeItem, all: List<LifeItem>, onDone: () -> Unit) {
    val life = vm.app.life
    var title by remember { mutableStateOf(item.title) }
    var body by remember { mutableStateOf(item.body) }
    var extra by remember { mutableStateOf(item.extra) }
    var tag by remember { mutableStateOf(item.tag) }
    var url by remember { mutableStateOf(item.url) }
    var mood by remember { mutableStateOf(item.amount.toInt()) }
    var day by remember { mutableStateOf(item.day ?: LifeLogic.today()) }
    var ref by remember { mutableStateOf(item.ref) }
    var fav by remember { mutableStateOf(item.flag) }
    val exists = all.any { it.id == item.id }
    val kind = item.kind
    val label = when (kind) { LifeKind.JOURNAL -> "journal entry"; LifeKind.PERSON -> "person"; LifeKind.BOOK -> "book"; LifeKind.QUOTE -> "quote"; else -> "find" }
    val people = all.filter { it.kind == LifeKind.PERSON }
    val canSave = when (kind) { LifeKind.JOURNAL, LifeKind.QUOTE -> body.isNotBlank(); else -> title.isNotBlank() }
    FormDialog((if (exists) "Edit " else "New ") + label, canSave = canSave, onDismiss = onDone,
        extra = { if (exists) TextButton(onClick = { vm.run { life.delete(item.id) }; onDone() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        onSave = { vm.run { life.put(item.copy(title = title.trim(), body = body.trim(), extra = extra.trim(), tag = tag.trim(), url = url.trim(), amount = if (kind == LifeKind.JOURNAL || kind == LifeKind.BOOK) mood.toDouble() else item.amount, day = if (kind == LifeKind.JOURNAL) day else item.day, ref = ref, flag = if (kind == LifeKind.JOURNAL) fav else item.flag)) }; onDone() }) {
        when (kind) {
            LifeKind.JOURNAL -> {
                DayButton(day, { day = it })
                Chips(LifeLogic.moodWords.mapIndexed { i, w -> i.toString() to w.ifBlank { "No mood" } }, mood.toString()) { mood = it.toInt() }
                Field(title, { title = it }, "Title (optional)")
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("Gratitude" to "\n\nGrateful for:\n- ", "Highlights" to "\n\nHighlights:\n- ", "Lesson" to "\n\nWhat I learned: ", "Tomorrow" to "\n\nTomorrow I will: ", "Daily review" to "\n\nWent well: \nWent badly: \nChange: ").forEach { (n, t) ->
                        androidx.compose.material3.AssistChip(onClick = { body = (body + t).trimStart() }, label = { Text(n) }, modifier = Modifier.padding(end = 6.dp))
                    }
                }
                Field(body, { body = it }, "What happened. Use @Name for people and #tag for topics", singleLine = false, minLines = 6)
                Text("${LifeDay.words(body)} words" + LifeDay.tags(body).takeIf { it.isNotEmpty() }?.let { "  ·  " + it.joinToString(" ") { t -> "#$t" } }.orEmpty(), style = MaterialTheme.typography.bodySmall)
                Chips(listOf("n" to "Normal", "y" to "Favourite"), if (fav) "y" else "n") { fav = it == "y" }
                val m = Regex("@(\\p{L}[\\p{L}\\p{N}]*)$").find(body)?.groupValues?.get(1)
                if (m != null) people.filter { it.title.startsWith(m, true) && !it.title.equals(m, true) }.take(4).forEach { p -> TextButton(onClick = { body = body.removeSuffix(m) + p.title }) { Text("@${p.title}") } }
            }
            LifeKind.PERSON -> {
                Field(title, { title = it }, "Name")
                Field(extra, { extra = it }, "Birthday (day-month-year, e.g. 14-03-1990, or day-month)")
                Field(body, { body = it }, "Notes: how you know them, gift ideas, anything", singleLine = false, minLines = 4)
                if (exists) {
                    val n = LifeLogic.mentions(all.filter { it.kind == LifeKind.JOURNAL }, item)
                    Text(if (n.isEmpty()) "No journal entries mention them yet." else "Mentioned in ${n.size} entr${if (n.size == 1) "y" else "ies"}: " + n.take(5).joinToString(", ") { LifeLogic.dayLabel(it.day) })
                }
            }
            LifeKind.BOOK -> {
                Field(title, { title = it }, "Title")
                Field(extra, { extra = it }, "Author")
                Chips(listOf("TO_READ" to "To read", "READING" to "Reading", "DONE" to "Finished"), tag) { tag = it }
                Chips((0..5).map { it.toString() to if (it == 0) "No rating" else "$it / 5" }, mood.toString()) { mood = it.toInt() }
                Field(body, { body = it }, "Notes", singleLine = false, minLines = 3)
            }
            LifeKind.QUOTE -> {
                Field(body, { body = it }, "Quote", singleLine = false, minLines = 4)
                Field(title, { title = it }, "Said by or source")
                PickItem("Book", all.filter { it.kind == LifeKind.BOOK }, ref, { ref = it }, none = "none")
            }
            else -> {
                Field(title, { title = it }, "What is it")
                Field(url, { url = it }, "Link (optional)")
                Field(tag, { tag = it }, "Category (article, video, place, idea)")
                Field(body, { body = it }, "Summary", singleLine = false, minLines = 3)
            }
        }
    }
}
