package app.focusproject.ui.life

import app.focusproject.life.LifeNotes
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.unlessCancelled
import app.focusproject.calendar.CalendarSync
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.LinkPreview
import app.focusproject.life.LifeLinks
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifePeople
import app.focusproject.life.LifeText
import app.focusproject.notes.Attachments
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.Gap
import app.focusproject.ui.MarkdownView
import app.focusproject.ui.OutlinedTextField
import app.focusproject.ui.Routes
import app.focusproject.ui.appear
import app.focusproject.ui.calendar.DayPicker
import app.focusproject.ui.grown
import java.io.File

/*
 * The shelves of the journal: books, quotes, lists and saved finds. Each kind of thing has a page and an editor of its
 * own, over the whole screen, made for what it is.
 */

/** Opens the page of one thing kept in Life. */
@Composable
fun ItemScreen(vm: AppViewModel, nav: NavHostController, id: String) {
    val items by vm.app.life.items.collectAsState(); val it = items.firstOrNull { x -> x.id == id }
    when (it?.kind) {
        LifeKind.BOOK -> BookScreen(vm, nav, it, items)
        LifeKind.QUOTE -> QuoteScreen(vm, nav, it, items)
        LifeKind.NOTE -> NoteScreen(vm, nav, it.id)
        LifeKind.NOTEBOOK -> NotebookScreen(vm, nav, it.id)
        LifeKind.FIND -> SavedScreen(vm, nav, it, items)
        LifeKind.LISTNAME -> ListPage(vm, nav, it.title, items)
        null -> LifeScaffold("Not here", nav) { p -> Box(Modifier.padding(p)) { Hint("This is not here any more. It may be in the recycle bin.") } }
        else -> LifeScaffold(LifeKind.label(it.kind), nav) { p -> LazyColumn(Modifier.padding(p)) { item { LifeCard(LifeText.plain(it.title).ifBlank { LifeKind.label(it.kind) }) { it.day?.let { d -> Text(LifeLogic.dayLabel(d), color = MaterialTheme.colorScheme.onSurfaceVariant) }; if (it.body.isNotBlank()) MarkdownView(LifeText.plain(it.body)) } }; item { WrittenAbout(vm, nav, items, it) } } }
    }
}

private fun linkKind(k: String) = when (k) { LifeKind.BOOK -> "book"; LifeKind.FIND -> "find"; LifeKind.LISTNAME -> "list"; LifeKind.PERSON -> "person"; LifeKind.GOAL -> "goal"; LifeKind.TRACKER -> "tracker"; LifeKind.EVENT -> "event"; LifeKind.TASK -> "todo"; else -> k }

/** Where else in Life something is linked to. Nothing is shown when nothing does. */
@Composable
internal fun WrittenAbout(vm: AppViewModel, nav: NavHostController, items: List<LifeItem>, i: LifeItem) {
    val l = remember(items, i.id) { LifeLinks.backlinks(items, linkKind(i.kind), i.id) }; val people = remember(items) { LifePeople.people(items) }
    val name = remember(i.title, i.body) { LifeText.plain(i.title).ifBlank { LifeNotes.preview(i, 60) } }
    LifeCard(if (l.isEmpty()) "Notes about it" else "Linked from", icon = if (l.isEmpty()) LifeArea.NOTES.icon else Icons.Outlined.Link, tint = if (l.isEmpty()) LifeArea.NOTES.color else LifeArea.JOURNAL.color, action = { if (LifeLinks.route(linkKind(i.kind), i.id) != null) TextButton(onClick = { nav.newNote(title = name, text = LifeText.linkTo(linkKind(i.kind), i.id, name) + "\n\n") }) { Text("New note") } }) {
        if (l.isEmpty()) Text("What you write about it anywhere, with @, shows here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        l.take(12).forEachIndexed { n, x -> if (n > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Column(Modifier.fillMaxWidth().clickable { nav.navigate(LifeLinks.home(x)) }.padding(vertical = 8.dp)) { Text(if (x.kind == LifeKind.JOURNAL) LifeLogic.dayLabel(x.day) else LifeKind.label(x.kind), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); MentionText(LifeLinks.wordsAbout(x, setOf("${linkKind(i.kind)}/${i.id}")).take(300), people, maxLines = 3) } }
    }
}

/** The menu of a page about one thing. */
@Composable
private fun PageMenu(what: String, onEdit: () -> Unit, onDelete: () -> Unit, more: @Composable ColumnScope.(close: () -> Unit) -> Unit = {}) {
    var open by remember { mutableStateOf(false) }; var ask by remember { mutableStateOf(false) }
    IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, "Edit") }
    Box { IconButton(onClick = { open = true }) { Icon(Icons.Outlined.MoreVert, "More") }; DropdownMenu(open, { open = false }) { more { open = false }; DropdownMenuItem(text = { Text("Delete", color = MaterialTheme.colorScheme.error) }, leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) }, onClick = { open = false; ask = true }) } }
    if (ask) ConfirmDelete(what, onDismiss = { ask = false }, onConfirm = onDelete)
}

@Composable
private fun AddFab(tint: Color, label: String, icon: ImageVector = Icons.Outlined.Add, onClick: () -> Unit) = FloatingActionButton(onClick = onClick, containerColor = tint, contentColor = Color.White) { Icon(icon, label) }

// ------------------------------------------------------------------------------------------------------------------ books

private val states = listOf("READING" to "Reading", "TO_READ" to "To read", "DONE" to "Finished")

/** A book's own cover, or one made from its name. */
@Composable
private fun Cover(b: LifeItem, modifier: Modifier) {
    val pic = rememberPicture(b.url, 480); val c = Color(CalendarSync.taskColor(b.id))
    Box(modifier.aspectRatio(0.66f).clip(RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 12.dp, bottomEnd = 12.dp)).background(Brush.linearGradient(listOf(lerp(c, Color.Black, 0.1f), lerp(c, Color.Black, 0.5f))))) {
        if (pic != null) Image(pic.asImageBitmap(), b.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else { Box(Modifier.fillMaxHeight().width(5.dp).background(Color.Black.copy(alpha = 0.22f)))
            Column(Modifier.fillMaxSize().padding(start = 12.dp, end = 8.dp, top = 12.dp, bottom = 10.dp)) { Text(b.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontFamily = FontFamily.Serif, color = Color.White, maxLines = 5, overflow = TextOverflow.Ellipsis); if (b.extra.isNotBlank()) Text(b.extra, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis) } }
    }
}

@Composable
internal fun BooksPage(vm: AppViewModel, nav: NavHostController, startAdd: Boolean) {
    val items by vm.app.life.items.collectAsState(); val books = remember(items) { items.filter { it.kind == LifeKind.BOOK } }; val quotes = remember(items) { items.filter { it.kind == LifeKind.QUOTE && it.ref != null }.groupingBy { it.ref }.eachCount() }
    var at by rememberSaveable { mutableIntStateOf(-1) }; var new by rememberSaveable { mutableStateOf(startAdd) }; val tint = Shelf.BOOKS.tint
    val here = if (at >= 0) at else if (books.any { it.tag == "READING" } || books.isEmpty()) 0 else if (books.any { it.tag != "DONE" }) 1 else 2
    val shown = books.filter { b -> when (here) { 0 -> b.tag == "READING"; 2 -> b.tag == "DONE"; else -> b.tag != "READING" && b.tag != "DONE" } }.sortedByDescending { it.day?.times(86_400_000) ?: it.updatedAt }
    LifeScaffold("Books", nav, fab = { AddFab(tint, "Add a book") { new = true } }) { pad ->
        Column(Modifier.padding(pad)) {
            Segments(states.mapIndexed { i, s -> s.second + books.count { b -> if (i == 1) b.tag != "READING" && b.tag != "DONE" else b.tag == s.first }.let { if (it > 0) "  $it" else "" } }, here, tint = tint) { at = it }
            if (shown.isEmpty()) Hint(when { books.isEmpty() -> "Books you want to read, are reading and have read, with your notes, quotes and stars."; here == 0 -> "No book open right now."; here == 1 -> "Nothing waiting to be read."; else -> "Finished books stand here." })
            else if (here == 0) LazyColumn { items(shown, key = { it.id }) { b ->
                Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).appear(shown.indexOf(b)).clip(RoundedCornerShape(22.dp)).clickable { nav.navigate("life/item/${b.id}") }, shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) { Row(Modifier.padding(14.dp)) {
                    Cover(b, Modifier.width(84.dp)); Column(Modifier.weight(1f).padding(start = 16.dp)) {
                        Text(b.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis); if (b.extra.isNotBlank()) Text(b.extra, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f).height(8.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)) { Box(Modifier.fillMaxHeight().fillMaxWidth((b.amount2 / 100).toFloat().coerceIn(0f, 1f) * grown(b.id)).background(tint, CircleShape)) }; Text("${b.amount2.toInt()}%", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.labelLarge) }
                        Text(listOfNotNull(b.at?.let { "since ${LifeLogic.dayWords(LifeLogic.dayOf(it))}" }, quotes[b.id]?.let { "$it quote${if (it == 1) "" else "s"}" }).joinToString("  ·  "), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } }
            }; item { Gap(90) } }
            else LazyVerticalGrid(GridCells.Adaptive(100.dp), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { items(shown, key = { it.id }) { b ->
                Column(Modifier.appear(shown.indexOf(b)).clickable { nav.navigate("life/item/${b.id}") }) { Cover(b, Modifier.fillMaxWidth()); Text(b.title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis); if (b.amount > 0) Stars(b.amount.toInt(), size = 16) else Text(b.extra, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            } }
        }
    }
    if (new) BookEditor(vm, LifeItem(kind = LifeKind.BOOK, tag = states[here].first), items) { new = false }
}

/** What happens to a book's dates and progress when it is started, finished or put back. */
internal fun bookTo(b: LifeItem, state: String): LifeItem = when (state) {
    b.tag -> b
    "READING" -> b.copy(tag = state, at = b.at ?: System.currentTimeMillis(), day = null, amount2 = if (b.amount2 >= 100) 0.0 else b.amount2)
    "DONE" -> b.copy(tag = state, day = LifeLogic.today(), amount2 = 100.0)
    else -> b.copy(tag = state, day = null)
}

@Composable
private fun BookScreen(vm: AppViewModel, nav: NavHostController, b: LifeItem, items: List<LifeItem>) {
    val life = vm.app.life; var edit by rememberSaveable { mutableStateOf(false) }; var quote by rememberOpen(); var pick by remember { mutableStateOf("") }; val tint = Shelf.BOOKS.tint
    val quotes = remember(items, b.id) { items.filter { it.kind == LifeKind.QUOTE && it.ref == b.id } }; val people = remember(items) { LifePeople.people(items) }
    var read by remember(b.amount2) { mutableFloatStateOf(b.amount2.toFloat()) }
    LifeScaffold("", nav, actions = { PageMenu("\"${b.title}\"", { edit = true }, { vm.run { life.delete(b.id) }; nav.popBackStack() }) }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            item(key = "head") { Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                Cover(b, Modifier.width(124.dp)); Column(Modifier.weight(1f).padding(start = 20.dp)) { Text(b.title, style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Serif); if (b.extra.isNotBlank()) Text(b.extra, Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant); Stars(b.amount.toInt(), Modifier.padding(top = 14.dp).offset(x = (-2).dp)) { n -> vm.run { life.put(b.copy(amount = n.toDouble())) } } }
            } }
            item(key = "state") {
                Segments(states.map { it.second }, states.indexOfFirst { it.first == b.tag }.let { if (it < 0) 1 else it }, Modifier.padding(top = 8.dp), tint) { i -> vm.run { life.put(bookTo(b, states[i].first)) } }
                if (b.tag == "READING") Column(Modifier.padding(horizontal = 20.dp)) { Row { Text("Read so far", Modifier.weight(1f)); Text("${read.toInt()}%", style = MaterialTheme.typography.titleSmall) }; Slider(read, { read = it }, valueRange = 0f..100f, onValueChangeFinished = { vm.run { val n = read.toInt().toDouble(); life.put(if (n >= 100) bookTo(b, "DONE") else b.copy(amount2 = n)) } }, colors = SliderDefaults.colors(thumbColor = tint, activeTrackColor = tint, inactiveTrackColor = tint.copy(alpha = 0.25f))) }
                b.at?.let { EditRow(Icons.Outlined.PlayCircle, "Started", value = LifeLogic.dayLabel(LifeLogic.dayOf(it)), onClick = { pick = "from" }) }
                if (b.tag == "DONE") EditRow(Icons.Outlined.CheckCircle, "Finished", value = LifeLogic.dayLabel(b.day), onClick = { pick = "to" })
            }
            if (b.body.isNotBlank()) item(key = "notes") { LifeCard("Notes", onClick = { edit = true }) { MentionText(b.body, people, style = MaterialTheme.typography.bodyLarge, onPerson = { nav.navigate("life/person/${it.id}") }) } }
            item(key = "quotes") { LifeCard("Quotes", icon = Icons.Outlined.FormatQuote, tint = Shelf.QUOTES.tint, action = { TextButton(onClick = { quote = LifeItem(kind = LifeKind.QUOTE, ref = b.id, title = b.extra) }) { Text("Add") } }) {
                if (quotes.isEmpty()) Text("Lines from the book worth keeping.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                quotes.forEach { q -> Text("\u201C${q.body}\u201D", Modifier.fillMaxWidth().clickable { nav.navigate("life/item/${q.id}") }.padding(vertical = 8.dp), fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic) }
            } }
            item(key = "links") { WrittenAbout(vm, nav, items, b); Gap(60) }
        }
    }
    if (edit) BookEditor(vm, b, items) { edit = false }
    quote?.let { QuoteEditor(vm, it, items) { quote = null } }
    when (pick) { "from" -> DayPicker(LifeLogic.dayOf(b.at!!), { pick = "" }, title = "Started on") { d -> vm.run { life.put(b.copy(at = LifeLogic.date(d).atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())) } }; "to" -> DayPicker(b.day ?: LifeLogic.today(), { pick = "" }, title = "Finished on") { d -> vm.run { life.put(b.copy(day = d)) } } }
}

@Composable
internal fun BookEditor(vm: AppViewModel, b: LifeItem, items: List<LifeItem>, onDone: () -> Unit) {
    val people = remember(items) { LifePeople.people(items) }; val context = LocalContext.current; val tint = Shelf.BOOKS.tint
    var title by rememberSaveable { mutableStateOf(b.title) }; var author by rememberSaveable { mutableStateOf(b.extra) }; var state by rememberSaveable { mutableStateOf(b.tag.ifBlank { "TO_READ" }) }; var cover by rememberSaveable { mutableStateOf(b.url) }; var stars by rememberSaveable { mutableIntStateOf(b.amount.toInt()) }; var body by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(b.body)) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) vm.run { cover = Attachments.importImage(context, u) } }
    Editor(if (items.any { it.id == b.id }) "Edit book" else "New book", onDone, { vm.run { vm.app.life.put(bookTo(b.copy(tag = b.tag.ifBlank { "NEW" }), state).copy(title = title.trim(), extra = author.trim(), url = cover, amount = stars.toDouble(), body = body.text.trim())) }; onDone() }, title.isNotBlank(), state = listOf(title, author, state, cover, stars, body.text), tint = tint) {
        Row(Modifier.padding(start = 20.dp, end = 4.dp, top = 8.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.clickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Cover(b.copy(title = title.ifBlank { "Title" }, extra = author, url = cover), Modifier.width(96.dp)) }; TextButton(onClick = { if (cover.isBlank()) pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) else cover = "" }) { Text(if (cover.isBlank()) "Add cover" else "No cover") } }
            Column(Modifier.weight(1f)) { Naming(title, { title = it }, "Title"); Naming(author, { author = it }, "Author", style = MaterialTheme.typography.bodyLarge); Stars(stars, Modifier.padding(start = 12.dp, top = 4.dp)) { stars = it } }
        }
        Segments(states.map { it.second }, states.indexOfFirst { it.first == state }.coerceAtLeast(0), tint = tint) { state = states[it].first }
        EditLine(); Noting(body, { body = it }, "What you think of it, @ for people and links", people, items, Modifier.padding(horizontal = 4.dp), minLines = 5)
    }
}

// ----------------------------------------------------------------------------------------------------------------- quotes

private val grounds = listOf(0xFF4527A0 to 0xFF7E57C2, 0xFF00695C to 0xFF26A69A, 0xFF283593 to 0xFF5C6BC0, 0xFF6D4C41 to 0xFFA1887F, 0xFFAD1457 to 0xFFEC407A, 0xFF37474F to 0xFF78909C).map { Color(it.first) to Color(it.second) }
private fun ground(q: LifeItem) = grounds[Math.floorMod(q.id.hashCode(), grounds.size)]
private fun by(q: LifeItem, items: List<LifeItem>): String = listOfNotNull(q.title.takeIf { it.isNotBlank() }?.let { LifeText.plain(it).removePrefix("@") }, q.ref?.let { r -> items.firstOrNull { it.id == r } }?.title?.takeIf { !it.equals(q.title, true) }).joinToString(", ")

@Composable
internal fun QuotesPage(vm: AppViewModel, nav: NavHostController, startAdd: Boolean) {
    val items by vm.app.life.items.collectAsState(); val all = remember(items) { items.filter { it.kind == LifeKind.QUOTE } }; var new by rememberSaveable { mutableStateOf(startAdd) }; var q by rememberSaveable { mutableStateOf("") }
    // Who said each one, worked out once and not again for every letter that is typed.
    val who = remember(all) { val from = all.mapNotNullTo(HashSet()) { it.ref }; val books = items.filter { it.id in from }; all.associate { it.id to by(it, books) } }
    val shown = remember(all, q) { all.filter { q.isBlank() || it.body.contains(q, true) || who[it.id].orEmpty().contains(q, true) }.sortedByDescending { it.flag } }
    LifeScaffold("Quotes", nav, fab = { AddFab(Shelf.QUOTES.tint, "Add a quote") { new = true } }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            if (all.isEmpty()) item { Hint("Lines worth keeping, from books and from people. One of them greets you on the Life home page each day.") }
            if (all.size > 6) item { OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(16.dp, 4.dp), singleLine = true, placeholder = { Text("Find a quote") }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, shape = CircleShape) }
            items(shown, key = { it.id }) { x -> val (a, b) = ground(x)
                Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).appear(shown.indexOf(x)).clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(a, b))).clickable { nav.navigate("life/item/${x.id}") }) {
                    // Beside the words, never under them.
                    Icon(Icons.Outlined.FormatQuote, null, Modifier.padding(start = 14.dp, top = 14.dp).size(30.dp), tint = Color.White.copy(alpha = 0.55f))
                    Column(Modifier.padding(start = 56.dp, end = 20.dp, top = 18.dp, bottom = 18.dp)) { Text(LifeText.plain(x.body), style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, color = Color.White, maxLines = 8, overflow = TextOverflow.Ellipsis); who[x.id]?.takeIf { it.isNotBlank() }?.let { Text(it, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.88f)) } }
                    if (x.flag) Icon(Icons.Outlined.Star, "Favourite", Modifier.align(Alignment.BottomEnd).padding(16.dp).size(20.dp), tint = Color(0xFFFFD54F))
                } }
            item { Gap(90) }
        }
    }
    if (new) QuoteEditor(vm, LifeItem(kind = LifeKind.QUOTE), items) { new = false }
}

/** A quote over the whole screen, and what can be done with it: shared as a picture, learnt as a flashcard. */
@Composable
private fun QuoteScreen(vm: AppViewModel, nav: NavHostController, q: LifeItem, items: List<LifeItem>) {
    var edit by rememberSaveable { mutableStateOf(false) }; val (a, b) = ground(q); val who = by(q, items); val context = LocalContext.current; val book = items.firstOrNull { it.id == q.ref }; val people = remember(items) { LifePeople.people(items) }
    val person = remember(q.title, people) { LifePeople.find("@" + LifeText.plain(q.title).removePrefix("@"), people).firstOrNull()?.person }
    LifeScaffold("", nav, actions = { IconButton(onClick = { vm.run { vm.app.life.put(q.copy(flag = !q.flag)) } }) { Icon(if (q.flag) Icons.Outlined.Star else Icons.Outlined.StarBorder, if (q.flag) "Favourite" else "Make it a favourite", tint = if (q.flag) Color(0xFFF4A100) else LocalContentColor.current) }; PageMenu("this quote", { edit = true }, { vm.run { vm.app.life.delete(q.id) }; nav.popBackStack() }) }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            item(key = "quote") { Box(Modifier.fillMaxWidth().padding(12.dp).heightIn(min = 340.dp).clip(RoundedCornerShape(30.dp)).background(Brush.linearGradient(listOf(a, b)))) {
                Icon(Icons.Outlined.FormatQuote, null, Modifier.padding(20.dp).size(56.dp), tint = Color.White.copy(alpha = 0.45f))
                Column(Modifier.fillMaxWidth().align(Alignment.Center).padding(start = 28.dp, end = 28.dp, top = 88.dp, bottom = 56.dp)) { Text(LifeText.plain(q.body), style = if (q.body.length < 140) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, color = Color.White); if (who.isNotBlank()) Text(who, Modifier.padding(top = 24.dp), style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.9f)) }
            } }
            item(key = "do") {
                EditRow(Icons.Outlined.Image, "Share as a picture", tint = Shelf.QUOTES.tint, onClick = { runCatching { shareFile(context, quotePicture(context, LifeText.plain(q.body), who, a, b), "image/png") }.onFailure { vm.toast("The picture could not be made") } })
                EditRow(Icons.Outlined.Style, "Make a flashcard of it", tint = Shelf.QUOTES.tint, onClick = { vm.openInApp(Routes.card(null, "new", front = LifeText.plain(q.body) + if (who.isBlank()) "" else "\n\n$who")) })
                if (book != null) EditRow(Icons.Outlined.MenuBook, book.title, tint = Shelf.BOOKS.tint, onClick = { nav.navigate("life/item/${book.id}") })
                if (person != null) EditRow(Icons.Outlined.Person, person.title, tint = Shelf.PEOPLE.tint, onClick = { nav.navigate("life/person/${person.id}") })
                if (q.url.startsWith("http")) EditRow(Icons.Outlined.OpenInNew, "Where it is from", tint = Shelf.SAVED.tint, onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(q.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } })
                Text("Saved ${LifeLogic.dayWords(LifeLogic.dayOf(q.createdAt))}", Modifier.padding(20.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Gap(40)
            }
        }
    }
    if (edit) QuoteEditor(vm, q, items) { edit = false }
}

@Composable
internal fun QuoteEditor(vm: AppViewModel, q: LifeItem, items: List<LifeItem>, onDone: () -> Unit) {
    var body by rememberSaveable { mutableStateOf(q.body) }; var who by rememberSaveable { mutableStateOf(q.title) }; var ref by rememberSaveable { mutableStateOf(q.ref) }; var books by rememberSaveable { mutableStateOf(false) }; var names by rememberSaveable { mutableStateOf(false) }; val (a, b) = ground(q)
    val white = Color.White
    Editor(if (items.any { it.id == q.id }) "Edit quote" else "New quote", onDone, { vm.run { vm.app.life.put(q.copy(body = body.trim().trim('"', '\u201C', '\u201D'), title = who.trim(), ref = ref)) }; onDone() }, body.isNotBlank(), state = listOf(body, who, ref), tint = Shelf.QUOTES.tint) {
        Column(Modifier.padding(12.dp).fillMaxWidth().heightIn(min = 280.dp).clip(RoundedCornerShape(28.dp)).background(Brush.linearGradient(listOf(a, b))).padding(24.dp)) {
            Icon(Icons.Outlined.FormatQuote, null, Modifier.size(48.dp), tint = white.copy(alpha = 0.5f))
            BasicTextField(body, { body = it }, Modifier.fillMaxWidth().padding(top = 8.dp), textStyle = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Serif, color = white), cursorBrush = SolidColor(white), minLines = 4, decorationBox = { inner -> Box { if (body.isEmpty()) Text("The words, just as they were", style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Serif, color = white.copy(alpha = 0.7f)); inner() } })
            BasicTextField(who, { who = it }, Modifier.fillMaxWidth().padding(top = 20.dp), textStyle = MaterialTheme.typography.titleMedium.copy(color = white), cursorBrush = SolidColor(white), singleLine = true, decorationBox = { inner -> Box { if (who.isEmpty()) Text("Who said it, or where", style = MaterialTheme.typography.titleMedium, color = white.copy(alpha = 0.75f)); inner() } })
        }
        val said = remember(items) { items.filter { it.kind == LifeKind.PERSON || it.kind == LifeKind.QUOTE }.map { it.title.trim() }.filter { it.isNotBlank() }.distinct().sorted() }
        if (said.isNotEmpty()) EditRow(Icons.Outlined.Person, "Someone quoted before", onClick = { names = true })
        EditRow(Icons.Outlined.MenuBook, "From a book", value = items.firstOrNull { it.id == ref }?.title ?: "none", onClick = { books = true })
        if (names) NameSheet("Who said it", "Name", said, who, { names = false }) { who = it }
    }
    if (books) ChoiceSheet("From which book", listOf(Choice("", "No book")) + items.filter { it.kind == LifeKind.BOOK }.map { Choice(it.id, it.title, it.extra) }, ref ?: "", { books = false }) { id -> ref = id.ifEmpty { null }; if (who.isBlank()) items.firstOrNull { it.id == id }?.let { who = it.extra } }
}

/** The quote drawn as a picture to send to someone. */
internal fun quotePicture(context: Context, text: String, who: String, a: Color, b: Color): File {
    fun Color.int() = android.graphics.Color.rgb((red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt())
    val w = 1080; val side = 110; val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL) }
    fun lay(size: Float) = StaticLayout.Builder.obtain(text, 0, text.length, TextPaint(p).apply { textSize = size }, w - side * 2).setLineSpacing(0f, 1.25f).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
    var size = 74f; var l = lay(size); while (l.height > 1500 && size > 30f) { size -= 4f; l = lay(size) }
    val h = (l.height + 560).coerceIn(1080, 2200); val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(bmp)
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), a.int(), b.int(), Shader.TileMode.CLAMP) })
    c.drawText("\u201C", side - 14f, 270f, TextPaint(p).apply { textSize = 300f; alpha = 90 })
    c.save(); c.translate(side.toFloat(), (h - l.height) / 2f - 10f); l.draw(c); c.restore()
    if (who.isNotBlank()) c.drawText(android.text.TextUtils.ellipsize(who, TextPaint(p).apply { textSize = 42f }, (w - side * 2).toFloat(), android.text.TextUtils.TruncateAt.END).toString(), side.toFloat(), h - 110f, TextPaint(p).apply { textSize = 42f; typeface = Typeface.DEFAULT_BOLD; alpha = 230 })
    return File(File(context.cacheDir, "exports").apply { mkdirs() }, "quote.png").also { f -> f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }; bmp.recycle() }
}

// ------------------------------------------------------------------------------------------------------------------ lists

internal fun listNames(items: List<LifeItem>): List<String> = (items.filter { it.kind == LifeKind.LISTNAME }.map { it.title.trim() } + items.filter { it.kind == LifeKind.LISTITEM }.map { it.tag.trim() }).filter { it.isNotBlank() }.distinctBy { it.lowercase() }

internal fun listIcon(name: String): ImageVector { val n = name.lowercase(); fun has(vararg w: String) = w.any { it in n }
    return when { has("grocer", "shop", "buy", "market") -> Icons.Outlined.ShoppingCart; has("watch", "film", "movie", "series") -> Icons.Outlined.Movie; has("gift", "wish") -> Icons.Outlined.CardGiftcard; has("pack", "travel", "trip") -> Icons.Outlined.Luggage; has("read", "book") -> Icons.Outlined.MenuBook; has("idea") -> Icons.Outlined.Lightbulb; has("medic", "health") -> Icons.Outlined.MedicalServices; has("home", "house", "repair") -> Icons.Outlined.Home; has("eat", "food", "recipe", "cook") -> Icons.Outlined.Restaurant; else -> Icons.Outlined.Checklist } }

/** "milk, eggs and bread" is three things. */
internal fun listParts(t: String): List<String> = t.split(Regex(",|\\n|;|\\s+and\\s+")).map { it.trim().removePrefix("- ") }.filter { it.isNotEmpty() }

@Composable
internal fun ListsPage(vm: AppViewModel, nav: NavHostController, name: String, startAdd: Boolean) {
    val items by vm.app.life.items.collectAsState()
    if (name.isNotBlank()) { ListPage(vm, nav, name, items); return }
    val names = remember(items) { listNames(items) }; val things = remember(items) { items.filter { it.kind == LifeKind.LISTITEM }.groupBy { it.tag.trim().lowercase() } }; var new by rememberSaveable { mutableStateOf(startAdd) }; val tint = Shelf.LISTS.tint
    fun open(n: String) = nav.navigate("life/journal?tab=Lists&q=${Uri.encode(n)}")
    fun make(n: String) { vm.run { if (names.none { it.equals(n, true) }) vm.app.life.put(LifeItem(kind = LifeKind.LISTNAME, title = n)) }; open(n) }
    val ideas = remember(names) { listOf("Groceries", "To watch", "Gift ideas", "Packing").filter { s -> names.none { it.equals(s, true) } } }
    LifeScaffold("Lists", nav, fab = { AddFab(tint, "New list") { new = true } }) { pad ->
        if (names.isEmpty()) Column(Modifier.padding(pad)) { Hint("Groceries, films to watch, things to pack. Add to a list by voice too: \"Add milk and eggs to groceries\" works in the assistant and in quick add.")
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ideas.forEach { n -> AssistChip({ make(n) }, { Text(n) }, leadingIcon = { Icon(listIcon(n), null, Modifier.size(18.dp), tint) }) }
            }
        }
        LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.padding(pad), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(names, key = { it.lowercase() }) { n -> val l = things[n.lowercase()].orEmpty(); val left = l.filter { !it.flag }
                Column(Modifier.appear(names.indexOf(n)).clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).clickable { open(n) }.padding(16.dp).heightIn(min = 136.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { AreaDot(listIcon(n), tint, 40); Spacer(Modifier.weight(1f)); Text(if (l.isEmpty()) "empty" else if (left.isEmpty()) "all done" else "${left.size} left", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Text(n, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(left.take(4).joinToString { it.title }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis); Spacer(Modifier.weight(1f))
                    if (l.isNotEmpty()) Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(5.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)) { Box(Modifier.fillMaxHeight().fillMaxWidth((l.size - left.size) / l.size.toFloat() * grown(n)).background(tint, CircleShape)) }
                } }
        }
    }
    if (new) NameSheet("New list", "Name", ideas, "", { new = false }, none = null) { n -> make(n) }
}

/** One list: tap a line to tick it, its pencil to change it. Several things can be added at once with commas. */
@Composable
internal fun ListPage(vm: AppViewModel, nav: NavHostController, name: String, items: List<LifeItem>) {
    val life = vm.app.life; val tint = Shelf.LISTS.tint; val context = LocalContext.current
    val its = remember(items, name) { items.filter { it.kind == LifeKind.LISTITEM && it.tag.trim().equals(name.trim(), true) }.sortedBy { it.createdAt } }; val open = its.filter { !it.flag }; val done = its.filter { it.flag }.sortedByDescending { it.updatedAt }
    var add by rememberSaveable { mutableStateOf("") }; var menu by remember { mutableStateOf(false) }; var ask by remember { mutableStateOf<Pair<String, suspend () -> Unit>?>(null) }; var switch by remember { mutableStateOf(false) }; var rename by remember { mutableStateOf(false) }; var editing by remember { mutableStateOf<String?>(null) }; var showDone by rememberSaveable { mutableStateOf(true) }
    fun put() { val l = listParts(add); if (l.isEmpty()) return; add = ""; vm.run { val at = System.currentTimeMillis(); l.forEachIndexed { i, t -> life.put(LifeItem(kind = LifeKind.LISTITEM, tag = name, title = t, createdAt = at + i)) } } }
    LifeScaffold(name, nav, onTitle = { switch = true }, actions = {
        Box { IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "List menu") }; DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Outlined.Edit, null) }, onClick = { menu = false; rename = true })
            if (its.isNotEmpty()) DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(Icons.Outlined.Share, null) }, onClick = { menu = false; runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "$name\n" + open.joinToString("\n") { "- ${it.title}" }), null)) } })
            if (done.isNotEmpty()) { DropdownMenuItem(text = { Text("Use again: untick everything") }, leadingIcon = { Icon(Icons.Outlined.Replay, null) }, onClick = { menu = false; vm.run { done.forEach { life.put(it.copy(flag = false)) } } }); DropdownMenuItem(text = { Text("Clear what is done") }, leadingIcon = { Icon(Icons.Outlined.CleaningServices, null) }, onClick = { menu = false; ask = "the ${done.size} ticked thing${if (done.size == 1) "" else "s"}" to { done.forEach { life.delete(it.id) } } }) }
            DropdownMenuItem(text = { Text("Delete list", color = MaterialTheme.colorScheme.error) }, leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) }, onClick = { menu = false; ask = "the list $name and its ${its.size} things" to { its.forEach { life.delete(it.id) }; items.filter { it.kind == LifeKind.LISTNAME && it.title.trim().equals(name, true) }.forEach { life.delete(it.id) }; nav.popBackStack() } })
        } }
    }) { pad ->
        Column(Modifier.padding(top = pad.calculateTopPadding()).fillMaxSize().navigationBarsPadding().imePadding()) {
            if (its.isNotEmpty()) { val part by animateFloatAsState(done.size / its.size.toFloat(), label = "done"); Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) { Text(if (open.isEmpty()) "All ${its.size} done" else "${done.size} of ${its.size} done", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant); Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(6.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)) { Box(Modifier.fillMaxHeight().fillMaxWidth(part).background(tint, CircleShape)) } } }
            LazyColumn(Modifier.weight(1f)) {
                if (its.isEmpty()) item { Hint("Nothing here yet. Write below; commas make several things at once.") }
                items(open, key = { it.id }) { x -> ListLine(x, tint, editing == x.id, Modifier.animateItem(), { editing = x.id }, { t -> editing = null; if (t.isBlank()) ask = "\"${x.title}\"" to { life.delete(x.id) } else if (t != x.title) vm.run { life.put(x.copy(title = t.trim())) } }, { ask = "\"${x.title}\"" to { life.delete(x.id) }; editing = null }) { vm.run { life.put(x.copy(flag = true)) } } }
                if (done.isNotEmpty()) item(key = "done") { Row(Modifier.fillMaxWidth().clickable { showDone = !showDone }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) { Text("Done", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant); Icon(if (showDone) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, if (showDone) "Hide what is done" else "Show what is done", tint = MaterialTheme.colorScheme.onSurfaceVariant) } }
                if (showDone) items(done, key = { it.id }) { x -> ListLine(x, tint, editing == x.id, Modifier.animateItem(), { editing = x.id }, { t -> editing = null; if (t.isNotBlank() && t != x.title) vm.run { life.put(x.copy(title = t.trim())) } }, { ask = "\"${x.title}\"" to { life.delete(x.id) }; editing = null }) { vm.run { life.put(x.copy(flag = false)) } } }
            }
            Surface(tonalElevation = 3.dp) { Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(add, { v -> if (v.endsWith("\n")) { add = v.trimEnd('\n'); put() } else add = v }, Modifier.weight(1f), placeholder = { Text("Add to $name") }, shape = RoundedCornerShape(24.dp), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { put() }), maxLines = 3)
                FilledIconButton(onClick = ::put, Modifier.padding(start = 8.dp).size(48.dp), enabled = add.isNotBlank(), colors = IconButtonDefaults.filledIconButtonColors(containerColor = tint, contentColor = Color.White)) { Icon(Icons.Outlined.Add, "Add") }
            } }
        }
    }
    ask?.let { (what, go) -> ConfirmDelete(what, onDismiss = { ask = null }) { vm.run(go) } }
    if (switch) ChoiceSheet("Lists", listNames(items).map { n -> Choice(n, n, "${items.count { it.kind == LifeKind.LISTITEM && !it.flag && it.tag.trim().equals(n, true) }} left", listIcon(n), tint) }, name, { switch = false }) { n -> if (!n.equals(name, true)) { nav.popBackStack(); nav.navigate("life/journal?tab=Lists&q=${Uri.encode(n)}") } }
    if (rename) { var n by remember { mutableStateOf(name) }; FormDialog("Rename the list", n.isNotBlank() && (n.trim().equals(name, true) || listNames(items).none { it.equals(n.trim(), true) }), onDismiss = { rename = false }, onSave = { rename = false; val to = n.trim(); vm.run { items.filter { it.kind == LifeKind.LISTNAME && it.title.trim().equals(name, true) }.ifEmpty { listOf(LifeItem(kind = LifeKind.LISTNAME, title = name)) }.forEach { life.put(it.copy(title = to)) }; its.forEach { life.put(it.copy(tag = to)) } }; nav.popBackStack(); nav.navigate("life/journal?tab=Lists&q=${Uri.encode(to)}") }) { Field(n, { n = it }, "Name") } }
}

@Composable
private fun ListLine(x: LifeItem, tint: Color, editing: Boolean, modifier: Modifier, onEdit: () -> Unit, onSaved: (String) -> Unit, onDelete: () -> Unit, onTick: () -> Unit) {
    val ink by animateColorAsState(if (x.flag) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurface, label = "ink")
    Row(modifier.fillMaxWidth().clickable(enabled = !editing, onClick = onTick).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (x.flag) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, if (x.flag) "Done" else "Not done", tint = if (x.flag) tint else MaterialTheme.colorScheme.outline)
        if (editing) { var t by remember { mutableStateOf(TextFieldValue(x.title, TextRange(x.title.length))) }; val focus = remember { androidx.compose.ui.focus.FocusRequester() }; LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            OutlinedTextField(t, { t = it }, Modifier.weight(1f).padding(8.dp).focusRequester(focus), singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { onSaved(t.text) }))
            IconButton(onClick = { onSaved(t.text) }) { Icon(Icons.Outlined.Check, "Save", tint = tint) }; IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, "Delete", tint = MaterialTheme.colorScheme.error) }
        } else { Text(LifeText.plain(x.title), Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 14.dp), color = ink, textDecoration = if (x.flag) TextDecoration.LineThrough else null); IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, "Change ${x.title}", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.outline) } }
    }
}

// ------------------------------------------------------------------------------------------------------------------ saved

@Composable
internal fun rememberPreview(vm: AppViewModel, url: String): LinkPreview? {
    val p by produceState<LinkPreview?>(null, url) { value = if (vm.app.prefs.linkPreviews && url.startsWith("http")) runCatching { vm.app.links.preview(url) }.unlessCancelled().getOrNull() else null }
    return p
}
@Composable
internal fun rememberLinkImage(vm: AppViewModel, p: LinkPreview?): Bitmap? { val b by produceState<Bitmap?>(null, p?.imageUrl) { value = p?.imageUrl?.let { runCatching { vm.app.links.image(it) }.unlessCancelled().getOrNull() } }; return b }
internal fun host(url: String) = runCatching { Uri.parse(url).host.orEmpty().removePrefix("www.") }.getOrDefault("")
/** An address to write or paste. What was copied is only looked at when Paste is tapped. */
@Composable
internal fun LinkBox(vm: AppViewModel, url: String, onChange: (String) -> Unit, hint: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    val clip = LocalContext.current.getSystemService(android.content.ClipboardManager::class.java)
    Writing(url, { onChange(it.replace("\n", "")) }, hint, Modifier.weight(1f), singleLine = true, voice = false, keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri), icon = Icons.Outlined.Link)
    if (url.isBlank()) TextButton(onClick = {
        clip?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.let { t -> Regex("https?://\\S+").find(t)?.value }?.let(onChange) ?: vm.toast("No link was copied")
    }, Modifier.padding(end = 12.dp)) { Text("Paste") }
}
private fun open(vm: AppViewModel, context: Context, url: String) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(if ("://" in url) url else "https://$url")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { vm.toast("No app opens this link") } }

@Composable
internal fun SavedPage(vm: AppViewModel, nav: NavHostController, startAdd: Boolean) {
    val items by vm.app.life.items.collectAsState(); val all = remember(items) { items.filter { it.kind == LifeKind.FIND } }; var new by rememberSaveable { mutableStateOf(startAdd) }; var q by rememberSaveable { mutableStateOf("") }; var cat by rememberSaveable { mutableStateOf("") }; var seen by rememberSaveable { mutableIntStateOf(0) }; var pick by remember { mutableStateOf(false) }; val tint = Shelf.SAVED.tint
    val cats = remember(all) { all.filter { it.tag.isNotBlank() }.groupingBy { it.tag.trim() }.eachCount().entries.sortedByDescending { it.value } }
    val shown = remember(all, q, cat, seen) { all.filter { (cat.isBlank() || it.tag.trim().equals(cat, true)) && (seen == 0) == !it.flag && (q.isBlank() || listOf(it.title, it.body, it.url, it.tag).any { t -> t.contains(q, true) }) } }
    LifeScaffold("Saved", nav, fab = { AddFab(tint, "Save something") { new = true } }) { pad ->
        Column(Modifier.padding(pad)) {
            if (all.isEmpty()) { Hint("Articles, videos, places and ideas to come back to. Share a page to Focus from any app and it lands here with its picture; the AI can write down what it says."); return@Column }
            Segments(listOf("To look at", "Looked at"), seen, tint = tint) { seen = it }
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { OutlinedTextField(q, { q = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Find") }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, shape = CircleShape); if (cats.isNotEmpty()) Narrow(cat.ifBlank { "Category" }, cat.isNotBlank(), { cat = "" }) { pick = true } }
            LazyColumn {
                if (shown.isEmpty()) item { Hint(if (q.isBlank() && cat.isBlank()) (if (seen == 0) "Nothing waiting. Well done." else "What you have looked at moves here.") else "Nothing matches.") }
                items(shown, key = { it.id }) { f -> val p = rememberPreview(vm, f.url); val image = rememberLinkImage(vm, p)
                    Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).appear(shown.indexOf(f)).clip(RoundedCornerShape(20.dp)).clickable { nav.navigate("life/item/${f.id}") }, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) { Row(Modifier.padding(12.dp)) {
                        Column(Modifier.weight(1f).padding(4.dp)) {
                            Text(listOf(f.tag, host(f.url)).filter { it.isNotBlank() }.joinToString("  ·  ").ifBlank { LifeLogic.dayLabel(LifeLogic.dayOf(f.createdAt)) }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(LifeText.plain(f.title), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            LifeText.plain(f.body).ifBlank { p?.description.orEmpty() }.takeIf { it.isNotBlank() }?.let { Text(it, Modifier.padding(top = 3.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                        }
                        if (image != null) Image(image.asImageBitmap(), null, Modifier.padding(start = 10.dp).size(84.dp).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Crop) else Box(Modifier.padding(start = 10.dp).size(84.dp).background(tint.copy(alpha = 0.13f), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) { Icon(findIcon(f), null, Modifier.size(32.dp), tint = tint) }
                    } } }
                item { Gap(90) }
            }
        }
    }
    if (pick) ChoiceSheet("Categories", cats.map { Choice(it.key, it.key, "${it.value} saved") }, cat, { pick = false }) { cat = it }
    if (new) SavedEditor(vm, LifeItem(kind = LifeKind.FIND, tag = cat), items) { new = false }
}

private fun findIcon(f: LifeItem): ImageVector { val t = (f.tag + " " + f.url).lowercase(); return when { "video" in t || "youtu" in t -> Icons.Outlined.PlayCircle; "place" in t || "maps" in t || "restaurant" in t -> Icons.Outlined.Place; "idea" in t -> Icons.Outlined.Lightbulb; "recipe" in t || "food" in t -> Icons.Outlined.Restaurant; "music" in t || "song" in t -> Icons.Outlined.MusicNote; f.url.isNotBlank() -> Icons.Outlined.Article; else -> Icons.Outlined.Bookmark } }

@Composable
private fun SavedScreen(vm: AppViewModel, nav: NavHostController, f: LifeItem, items: List<LifeItem>) {
    val life = vm.app.life; val context = LocalContext.current; var edit by rememberSaveable { mutableStateOf(false) }; val p = rememberPreview(vm, f.url); val image = rememberLinkImage(vm, p); val job = rememberAiJob(vm); val tint = Shelf.SAVED.tint; val people = remember(items) { LifePeople.people(items) }
    LifeScaffold("", nav, actions = { if (f.url.isNotBlank()) IconButton(onClick = { runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "${f.title}\n${f.url}"), null)) } }) { Icon(Icons.Outlined.Share, "Share") }; PageMenu("\"${LifeText.plain(f.title)}\"", { edit = true }, { vm.run { life.delete(f.id) }; nav.popBackStack() }) }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            if (image != null) item(key = "image") { Image(image.asImageBitmap(), null, Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(max = 230.dp).clip(RoundedCornerShape(24.dp)).clickable { open(vm, context, f.url) }, contentScale = ContentScale.Crop) }
            item(key = "head") { Column(Modifier.padding(20.dp, 12.dp)) {
                Text(listOf(f.tag, p?.siteName ?: host(f.url), "saved ${LifeLogic.dayWords(LifeLogic.dayOf(f.createdAt))}").filter { it.isNotBlank() }.joinToString("  ·  "), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(LifeText.plain(f.title), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.headlineSmall)
                if (f.body.isBlank()) p?.description?.let { Text(it, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (f.url.isNotBlank()) Button(onClick = { open(vm, context, f.url) }, colors = ButtonDefaults.buttonColors(containerColor = tint, contentColor = Color.White)) { Icon(Icons.Outlined.OpenInNew, null, Modifier.size(18.dp)); Text("  Open") }
                    OutlinedButton(onClick = { vm.run { life.put(f.copy(flag = !f.flag)) } }) { Icon(if (f.flag) Icons.Outlined.Replay else Icons.Outlined.Check, null, Modifier.size(18.dp)); Text(if (f.flag) "  Look again" else "  Looked at") }
                }
            } }
            item(key = "notes") { LifeCard("What it says", icon = Icons.Outlined.Notes, tint = tint, action = { if (job.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else if (f.url.isNotBlank()) TextButton(onClick = { job.start { ai -> val words = vm.app.links.article(f.url) ?: p?.description ?: error("The page could not be read. Open it and write a line yourself."); val s = ai.page(f.title, words); life.put((vm.app.db.life().item(f.id) ?: f).let { it.copy(body = (it.body.trimEnd() + "\n\n" + s).trim()) }) } }) { Text("Sum up with AI") } }) {
                if (f.body.isBlank()) Text("Write why it was worth saving, or let the AI read the page and sum it up.", Modifier.clickable { edit = true }, color = MaterialTheme.colorScheme.onSurfaceVariant) else PeopleLinks(nav) { MarkdownView(mentionMarkdown(f.body, people)) }
            } }
            item(key = "links") { WrittenAbout(vm, nav, items, f); Gap(60) }
        }
    }
    if (edit) SavedEditor(vm, f, items) { edit = false }
}

@Composable
internal fun SavedEditor(vm: AppViewModel, f: LifeItem, items: List<LifeItem>, onDone: () -> Unit) {
    val people = remember(items) { LifePeople.people(items) }; val tint = Shelf.SAVED.tint
    var url by rememberSaveable { mutableStateOf(f.url) }; var title by rememberSaveable { mutableStateOf(f.title) }; var tag by rememberSaveable { mutableStateOf(f.tag) }; var body by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(f.body)) }; var pick by rememberSaveable { mutableStateOf(false) }
    // Only a finished address is looked up, not every letter of one.
    var asked by rememberSaveable { mutableStateOf(f.url) }; LaunchedEffect(url) { kotlinx.coroutines.delay(700); asked = url.trim() }
    val p = rememberPreview(vm, asked); val image = rememberLinkImage(vm, p)
    LaunchedEffect(p) { if (title.isBlank()) p?.title?.let { title = it } }
    Editor(if (items.any { it.id == f.id }) "Edit" else "Save something", onDone, { vm.run { vm.app.life.put(f.copy(title = title.trim().ifBlank { host(url).ifBlank { url.trim() } }, url = url.trim(), tag = tag.trim(), body = body.text.trim())) }; onDone() }, title.isNotBlank() || url.isNotBlank(), state = listOf(url, title, tag, body.text), tint = tint) {
        if (image != null) Image(image.asImageBitmap(), null, Modifier.fillMaxWidth().padding(16.dp, 4.dp).heightIn(max = 180.dp).clip(RoundedCornerShape(20.dp)), contentScale = ContentScale.Crop)
        LinkBox(vm, url, { url = it }, "Link, if there is one")
        EditLine(); Naming(title, { title = it }, "What is it", Modifier.padding(horizontal = 4.dp))
        EditRow(Icons.Outlined.Folder, "Category", value = tag.ifBlank { "none" }, onClick = { pick = true })
        EditLine(); Noting(body, { body = it }, "Why it is worth keeping, @ for people and links", people, items, Modifier.padding(horizontal = 4.dp), minLines = 5)
    }
    if (pick) NameSheet("Category", "New category", (items.filter { it.kind == LifeKind.FIND }.map { it.tag.trim() }.filter { it.isNotBlank() } + listOf("Article", "Video", "Place", "Idea")).distinctBy { it.lowercase() }, tag, { pick = false }) { tag = it }
}
