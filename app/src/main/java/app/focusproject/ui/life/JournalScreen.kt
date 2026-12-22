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
import app.focusproject.life.LifePeople
import app.focusproject.life.LifeSections
import app.focusproject.data.MoneyTx
import app.focusproject.notes.Attachments
import app.focusproject.ui.ConfirmDelete
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

private val tabs = listOf("Entries", "People", "Photos", "Books", "Quotes", "Lists", "Collections")

/** The Journal: daily entries, people, photos, books, quotes, lists (groceries too) and saved finds. */
@Composable
fun JournalScreen(vm: AppViewModel, nav: NavHostController, startTab: String = "", startAdd: Boolean = false, query: String = "") {
    val items by vm.app.life.items.collectAsState()
    var tab by rememberSaveable { mutableStateOf(tabs.indexOf(startTab).coerceAtLeast(0)) }
    var editing by remember { mutableStateOf<LifeItem?>(null) }
    var listName by rememberSaveable { mutableStateOf<String?>(null) }
    var newList by remember { mutableStateOf(false) }
    var photo by remember { mutableStateOf<LifeItem?>(null) }
    val life = vm.app.life
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris -> if (uris.isNotEmpty()) vm.run { uris.forEach { life.put(LifeItem(kind = LifeKind.PHOTO, url = Attachments.importImage(context, it), day = LifeLogic.today())) } } }
    fun add() {
        when (tab) {
            0 -> nav.navigate("life/entry/${LifeLogic.today()}"); 1 -> editing = LifeItem(kind = LifeKind.PERSON); 2 -> pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            3 -> editing = LifeItem(kind = LifeKind.BOOK, tag = "TO_READ"); 4 -> editing = LifeItem(kind = LifeKind.QUOTE); 5 -> newList = true; else -> editing = LifeItem(kind = LifeKind.FIND)
        }
    }
    var added by rememberSaveable { mutableStateOf(!startAdd) }
    LaunchedEffect(Unit) { if (!added) { added = true; add() } }

    LifeScaffold("Journal", nav, fab = {
        if (tab == 0) Column(horizontalAlignment = Alignment.End) {
            androidx.compose.material3.SmallFloatingActionButton(onClick = { nav.navigate("life/entry/${LifeLogic.today()}?voice=1") }) { Icon(Icons.Outlined.Mic, "Speak today's entry") }
            Gap(8); FloatingActionButton(onClick = ::add) { Icon(Icons.Outlined.Edit, "Write today's entry") }
        } else FloatingActionButton(onClick = ::add) { Icon(Icons.Outlined.Add, "Add") }
    }) { pad ->
        Column(Modifier.padding(pad)) {
            ScrollableTabRow(tab, edgePadding = 8.dp) { tabs.forEachIndexed { i, n -> Tab(tab == i, { tab = i }, text = { Text(n) }) } }
            when (tab) {
                0 -> EntriesTab(nav, items, query)
                1 -> PeopleTab(nav, items, vm.app.life.tx.collectAsState().value)
                2 -> PhotosTab(items) { photo = it }
                3 -> BooksTab(items) { editing = it }
                4 -> QuotesTab(items) { editing = it }
                5 -> ListsTab(vm, items, listName, { listName = it })
                else -> FindsTab(items, onOpen = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) { editing = it }
            }
        }
    }
    editing?.let { JournalDialog(vm, it, items) { editing = null } }
    photo?.let { PhotoDialog(vm, it) { photo = null } }
    if (newList) {
        var name by remember { mutableStateOf("") }
        FormDialog("New list", canSave = name.isNotBlank(), onDismiss = { newList = false }, onSave = { vm.run { life.put(LifeItem(kind = LifeKind.LISTNAME, title = name.trim())) }; listName = name.trim(); newList = false }) {
            Field(name, { name = it }, "Name (groceries, to watch, gift ideas)")
        }
    }
}

@Composable
private fun EntriesTab(nav: NavHostController, items: List<LifeItem>, query: String) {
    var q by rememberSaveable { mutableStateOf(query.takeIf { !it.startsWith("#") }.orEmpty()) }
    var tag by rememberSaveable { mutableStateOf(query.takeIf { it.startsWith("#") }?.drop(1).orEmpty()) }
    var section by rememberSaveable { mutableStateOf("") }
    var onlyStars by rememberSaveable { mutableStateOf(false) }
    val all = remember(items) { items.filter { it.kind == LifeKind.JOURNAL }.sortedByDescending { it.day } }
    val people = remember(items) { LifePeople.people(items) }
    val tags = remember(all) { all.flatMap { LifeDay.tags(it.body) }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(12).map { it.key } }
    val sections = remember(all) { usedSections(all).take(10) }
    val photos = remember(items) { items.filter { it.kind == LifeKind.PHOTO }.groupBy { it.day } }
    val entries = all.filter { e -> (q.isBlank() || e.body.contains(q, true) || e.title.contains(q, true)) && (tag.isBlank() || tag in LifeDay.tags(e.body)) && (!onlyStars || e.flag) && (section.isBlank() || LifeSections.of(e.body).any { it.title.equals(section, true) }) }
    val today = LifeLogic.today()
    LazyColumn {
        item {
            LifeCard(null, tint = LifeArea.JOURNAL.color) {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Stat("${LifeDay.writingStreak(items)}", "day streak"); Stat("${all.size}", "entries"); Stat(LifeLogic.money(all.sumOf { LifeDay.words(it.body) }.toDouble()), "words")
                    all.filter { it.amount > 0 && it.day != null && it.day > today - 30 }.takeIf { it.isNotEmpty() }?.let { l -> Stat("%.1f".format(l.map { it.amount }.average()), "mood, 30 days") }
                }
                Gap(12); YearInPixels(all, LocalDate.now().year) { nav.navigate("life/entry/$it") }
            }
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(16.dp, 4.dp), singleLine = true, label = { Text("Search entries") })
            Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(onlyStars, { onlyStars = !onlyStars }, label = { Text("Favourites") })
                sections.forEach { s -> FilterChip(section == s, { section = if (section == s) "" else s }, label = { Text(s) }) }
                tags.forEach { t -> FilterChip(tag == t, { tag = if (tag == t) "" else t }, label = { Text("#$t") }) }
            }
        }
        if (entries.isEmpty()) item { Hint(if (all.isEmpty()) "No entries yet. Tap the pencil to write, or the microphone to speak. Write @Name to link a person, #tag to group entries, and # Heading to split the day into parts." else "No entry matches.") }
        items(entries, key = { it.id }) { e ->
            val d = LifeLogic.date(e.day ?: 0)
            LifeCard(null, onClick = { nav.navigate("life/entry/${e.day}" + if (section.isNotBlank()) "?tab=${Uri.encode(section)}" else "") }) {
                Row {
                    Column(Modifier.width(52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${d.dayOfMonth}", style = MaterialTheme.typography.headlineSmall, color = LifeArea.JOURNAL.ink)
                        Text(d.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()) + if (d.year != LocalDate.now().year) " ${d.year % 100}" else "", style = MaterialTheme.typography.labelMedium)
                        if (e.amount > 0) Icon(moodIcons[e.amount.toInt().coerceIn(0, 5)], LifeLogic.moodWords[e.amount.toInt().coerceIn(0, 5)], Modifier.padding(top = 4.dp), tint = LifeArea.JOURNAL.color)
                        if (e.flag) Icon(Icons.Outlined.Star, "Favourite", tint = Color(0xFFF4A100))
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        if (e.title.isNotBlank()) Text(e.title, style = MaterialTheme.typography.titleMedium)
                        val secs = LifeSections.of(e.body)
                        val shown = secs.firstOrNull { it.title.equals(section, true) && section.isNotBlank() }?.let { LifeSections.text(e.body, it) } ?: e.body
                        MentionText(shown.replace(Regex("(?m)^#+[ \\t]+"), "").replace(Regex("\n{2,}"), "\n"), people, maxLines = 5, onPerson = { nav.navigate("life/person/${it.id}") }, onTag = { tag = it })
                        if (secs.any { it.title.isNotBlank() }) Text(secs.filter { it.title.isNotBlank() }.joinToString("  ·  ") { it.title }, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        photos[e.day]?.let { l -> Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { l.take(4).forEach { p -> Thumb(p.url, p.title, Modifier.size(56.dp)) { nav.navigate("life/entry/${e.day}") } } } }
                    }
                }
            }
        }
        item { Gap(150) }
    }
}

@Composable
private fun PeopleTab(nav: NavHostController, items: List<LifeItem>, tx: List<MoneyTx>) {
    var q by rememberSaveable { mutableStateOf("") }
    val people = remember(items) { LifePeople.people(items) }
    val counts by produceState<Map<String, Pair<Int, Long?>>>(emptyMap(), items, tx) { value = withContext(Dispatchers.Default) { people.associate { p -> LifePeople.page(p, items, tx).let { g -> p.id to (g.entries.size to g.lastDay()) } } } }
    val today = LifeLogic.today()
    LazyColumn {
        if (people.isEmpty()) item { Hint("Add the people in your life. Then write @Name anywhere in the app, in the journal, an event, a payment, a note or a photo's caption, and it shows on their page.") }
        if (people.size > 8) item { OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(16.dp, 8.dp), singleLine = true, label = { Text("Find a person") }) }
        items(people.filter { q.isBlank() || it.title.contains(q, true) || it.tag.contains(q, true) }.sortedBy { it.title.lowercase() }, key = { it.id }) { p ->
            val nb = LifeLogic.nextBirthday(p)?.takeIf { it.first.toEpochDay() <= today + 30 }
            val (n, last) = counts[p.id] ?: (0 to null)
            LifeRow(p.title, subtitle = listOfNotNull(p.tag.takeIf { it.isNotBlank() }, nb?.let { "Birthday ${LifeLogic.dayLabel(it.first.toEpochDay())}" }, if (n > 0) "$n entr${if (n == 1) "y" else "ies"}" else null, last?.let { "last ${LifeLogic.dayLabel(it)}" }).joinToString("  ·  "),
                onClick = { nav.navigate("life/person/${p.id}") }, leading = { Avatar(p) })
        }
        item { Gap(80) }
    }
}

@Composable
private fun PhotosTab(items: List<LifeItem>, onOpen: (LifeItem) -> Unit) {
    val byMonth = remember(items) { items.filter { it.kind == LifeKind.PHOTO }.sortedByDescending { it.day }.groupBy { LifeLogic.date(it.day ?: 0).withDayOfMonth(1) } }
    LazyColumn(Modifier.padding(horizontal = 12.dp)) {
        if (byMonth.isEmpty()) item { Hint("Photos added to journal entries, or here with +. Name people in the caption with @ and the photo shows on their page.") }
        byMonth.forEach { (m, l) ->
            item(key = "m$m") { Text(m.format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy")), Modifier.padding(4.dp, 12.dp, 4.dp, 4.dp), style = MaterialTheme.typography.titleSmall) }
            items(l.chunked(3), key = { it.first().id }) { row -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 3.dp)) { row.forEach { p -> Thumb(p.url, p.title, Modifier.weight(1f).aspectRatio(1f)) { onOpen(p) } }; repeat(3 - row.size) { Box(Modifier.weight(1f)) } } }
        }
        item { Gap(80) }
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
            val l = books.filter { it.tag == st || (st == "TO_READ" && it.tag !in names) }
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
    // What is about to be deleted: its name, and what to do.
    var ask by remember { mutableStateOf<Pair<String, suspend () -> Unit>?>(null) }
    ask?.let { (what, go) -> ConfirmDelete(what, onDismiss = { ask = null }) { vm.run(go) } }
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
                        trailing = if (it.flag) "done" else "", onLongClick = { ask = "\"${it.title}\"" to { life.delete(it.id) } })
                }
                item {
                    Row(Modifier.padding(horizontal = 16.dp)) {
                        if (its.any { it.flag }) TextButton(onClick = { ask = "the ticked items" to { its.filter { it.flag }.forEach { life.delete(it.id) } } }) { Text("Clear done") }
                        TextButton(onClick = { ask = "the list $sel and its ${its.size} items" to { its.forEach { life.delete(it.id) }; items.filter { it.kind == LifeKind.LISTNAME && it.title == sel }.forEach { life.delete(it.id) }; onPick(null) } }) { Text("Delete list", color = MaterialTheme.colorScheme.error) }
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
    var ref by remember { mutableStateOf(item.ref) }
    val exists = all.any { it.id == item.id }
    val kind = item.kind
    val label = when (kind) { LifeKind.PERSON -> "person"; LifeKind.BOOK -> "book"; LifeKind.QUOTE -> "quote"; else -> "find" }
    var every by remember { mutableStateOf(if (item.kind == LifeKind.PERSON) item.amount.toInt().toString() else "0") }
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.run { url = Attachments.importImage(context, uri) } }
    val canSave = when (kind) { LifeKind.QUOTE -> body.isNotBlank(); else -> title.isNotBlank() }
    FormDialog((if (exists) "Edit " else "New ") + label, canSave = canSave, onDismiss = onDone,
        extra = { if (exists) DeleteButton(if (kind == LifeKind.QUOTE) "this quote" else "\"${item.title}\"") { vm.run { life.delete(item.id) }; onDone() } },
        onSave = { vm.run { life.put(item.copy(title = title.trim(), body = body.trim(), extra = extra.trim(), tag = tag.trim(), url = url.trim(), amount = when (kind) { LifeKind.BOOK -> mood.toDouble(); LifeKind.PERSON -> every.toDouble(); else -> item.amount }, ref = ref)) }; onDone() }) {
        when (kind) {
            LifeKind.PERSON -> {
                Row(verticalAlignment = Alignment.CenterVertically) { Avatar(item.copy(title = title, url = url), 56); TextButton(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(if (url.isBlank()) "Add a photo" else "Change photo") }; if (url.isNotBlank()) TextButton(onClick = { url = "" }) { Text("No photo") } }
                Field(title, { title = it }, "Name")
                Field(tag, { tag = it }, "Who they are to you (friend, sister, colleague)")
                Field(extra, { extra = it }, "Birthday (day-month-year, e.g. 14-03-1990, or day-month)")
                Text("Remind me to keep in touch", style = MaterialTheme.typography.labelLarge)
                Chips(listOf("0" to "No", "7" to "Every week", "14" to "2 weeks", "30" to "Month", "90" to "3 months"), every) { every = it }
                Field(body, { body = it }, "Notes: how you know them, gift ideas, likes, anything", singleLine = false, minLines = 4)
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
