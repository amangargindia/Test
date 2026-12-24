package app.focusproject.ui.life

import app.focusproject.data.quietly
import app.focusproject.ui.theme.marker
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.staggeredgrid.*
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.life.*
import app.focusproject.ui.*
import app.focusproject.ui.screens.NoteSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/*
 * General notes, apart from the days of the journal: the notes page with its notebooks, the page of one notebook, and
 * the editor of a notebook. The note itself is in NotePage.kt.
 */

/** The notes that are being chosen on a page. */
@Stable
internal class Chosen(state: MutableState<List<String>>) {
    var ids by state
    val any get() = ids.isNotEmpty()
    fun flip(id: String) { ids = if (id in ids) ids - id else ids + id }
    fun clear() { ids = emptyList() }
}
@Composable internal fun rememberChosen(): Chosen { val s = rememberNames { emptyList() }; return remember { Chosen(s) } }

/** Some notes under one heading. [words]: what to show of each instead of its beginning. */
private class NotePart(val title: String, val notes: List<LifeItem>, val words: Map<String, AnnotatedString> = emptyMap(), val order: Boolean = false, val wide: Boolean = false)

@Composable
fun NotesScreen(vm: AppViewModel, nav: NavHostController, tab: String = "", query: String = "") = when {
    tab.equals("Notebooks", true) -> AllBooks(vm, nav)
    else -> NotesHome(vm, nav, tab.equals("All", true), query)
}

/** The notes page: a box to search, the notebooks, what is pinned, and the notes. [all]: every note, without the notebooks. */
@Composable
private fun NotesHome(vm: AppViewModel, nav: NavHostController, all: Boolean, query: String) {
    val items by vm.app.life.items.collectAsState(); val prefs = vm.app.prefs; val tick by prefs.changes.collectAsState()
    val notes = remember(items, tick) { LifeNotes.sort(items.filter { it.kind == LifeKind.NOTE }, prefs.notesSort, pinned = false) }; val by = remember(items) { LifeNotes.byBook(items) }
    val books = remember(items, tick) { LifeNotes.order(LifeNotes.books(items), by, prefs.notebookOrder) }; val bookById = remember(books) { books.associateBy { it.id } }
    val chosen = rememberChosen(); var q by rememberSaveable { mutableStateOf(query) }; var edit by rememberOpen(); val found = rememberFound(vm, notes, bookById, q)
    val cols = (LocalConfiguration.current.screenWidthDp / 118).coerceIn(3, 7)
    val parts = if (q.isNotBlank()) found.parts else if (all) listOf(NotePart("${notes(notes.size)}", notes.sortedByDescending { it.flag }, order = true)) else {
        val pinned = notes.filter { it.flag }; val rest = notes.filter { !it.flag }
        listOf(NotePart("Pinned", pinned, wide = pinned.size == 1), NotePart(when (prefs.notesSort) { "CREATED" -> "Newest"; "NAME" -> "By name"; else -> "Recent" }, rest.take(RECENT), order = true))
    }
    ChoosingScaffold(vm, nav, if (all) "All notes" else "Notes", items, chosen, settings = LifeArea.NOTES, fab = { NewFabs(LifeArea.NOTES.color) { v -> nav.newNote(voice = v) } }) { pad ->
        NoteGrid(vm, nav, pad, chosen, bookById, parts, head = {
            item(key = "search", span = StaggeredGridItemSpan.FullLine) {
                OutlinedTextField(q, { q = it; if (it.isNotBlank()) chosen.clear() }, Modifier.fillMaxWidth().padding(vertical = 4.dp), singleLine = true, placeholder = { Text("Search your notes") }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, shape = CircleShape,
                    trailingIcon = if (q.isNotEmpty()) ({ IconButton(onClick = { q = "" }) { Icon(Icons.Outlined.Close, "Clear the search") } }) else null)
            }
            if (q.isNotBlank()) {
                val hit = books.filter { b -> q.trim().split(' ').all { w -> b.title.contains(w, true) || b.body.contains(w, true) } }
                if (hit.isNotEmpty()) item(key = "books", span = StaggeredGridItemSpan.FullLine) { Shelf(hit.take(cols), by, cols, Modifier.padding(top = 6.dp)) { nav.navigate("life/notebook/${it.id}") } }
                item(key = "ask", span = StaggeredGridItemSpan.FullLine) { Surface(onClick = { nav.navigate("life/ask?q=${Uri.encode(q.trim())}") }, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) { Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.TravelExplore, null, tint = MaterialTheme.colorScheme.primary); Text("Look for \"${q.trim()}\" everywhere in Life", Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) } } }
                if (found.done && found.parts.all { it.notes.isEmpty() }) item(key = "nothing", span = StaggeredGridItemSpan.FullLine) { Hint("No note has these words.") }
            } else if (!all) {
                item(key = "booksHead", span = StaggeredGridItemSpan.FullLine) { Head("Notebooks") { if (books.isNotEmpty()) TextButton(onClick = { nav.navigate("life/notes?tab=Notebooks") }) { Text(if (books.size == 1) "Open" else "All ${books.size}") } } }
                item(key = "books", span = StaggeredGridItemSpan.FullLine) { Shelf(books.take(cols * 2 - 1), by, cols, Modifier.appear(1), onNew = { edit = newBook(books) }) { nav.navigate("life/notebook/${it.id}") } }
            }
            if (notes.isEmpty() && q.isBlank()) item(key = "empty", span = StaggeredGridItemSpan.FullLine) { FirstNotes(Modifier.appear(2)) { title, text -> nav.newNote(title = title, text = text) } }
        }, foot = {
            if (!all && q.isBlank() && notes.count { !it.flag } > RECENT) item(key = "more", span = StaggeredGridItemSpan.FullLine) { TextButton(onClick = { nav.navigate("life/notes?tab=All") }) { Text("All ${notes.size} notes") } }
        })
    }
    edit?.let { b -> NotebookEditor(vm, b, items, { edit = null }) { id -> edit = null; nav.navigate("life/notebook/$id") } }
}

private const val RECENT = 40
internal fun newBook(books: List<LifeItem>) = LifeItem(kind = LifeKind.NOTEBOOK, amount2 = LifeNotes.nextColor(books).toDouble(), extra = LifeNotes.COVERS[0])

private class Found(val parts: List<NotePart>, val done: Boolean)
/** What a search finds: by words at once, and by meaning when the typing rests. */
@Composable
private fun rememberFound(vm: AppViewModel, notes: List<LifeItem>, books: Map<String, LifeItem>, q: String): Found {
    val mark = MaterialTheme.colorScheme.marker; var found by remember { mutableStateOf(Found(emptyList(), false)) }
    LaunchedEffect(q, notes, books) {
        if (q.isBlank()) { found = Found(emptyList(), false); return@LaunchedEffect }
        delay(90); val hit = withContext(Dispatchers.Default) { LifeNotes.find(notes, q, books).take(100) }
        val words = withContext(Dispatchers.Default) { hit.associate { it.id to NoteSearch.highlight(LifeNotes.around(it, q), q, mark) } }
        val first = NotePart(if (hit.isEmpty()) "" else "${hit.size} found", hit, words); found = Found(listOf(first), true)
        if (q.trim().length < 4) return@LaunchedEffect
        delay(500); val ids = hit.mapTo(HashSet()) { it.id }; val live = notes.associateBy { it.id }
        val near = quietly("Search") { vm.app.lifeIndex.search(q, 8, range = null, kinds = setOf(LifeKind.NOTE), perSource = 1) }.orEmpty().mapNotNull { h -> live[h.source.removePrefix("item:").substringBefore('#')]?.takeIf { it.id !in ids } }.distinctBy { it.id }
        if (near.isNotEmpty()) found = Found(listOf(first, NotePart("Close to it", near)), true)
    }
    return found
}

@Composable
private fun Head(title: String, action: @Composable RowScope.() -> Unit = {}) = Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) { Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant); action() }

/** Notebooks in rows, with the place for a new one after the last. */
@Composable
private fun Shelf(books: List<LifeItem>, by: Map<String?, List<LifeItem>>, cols: Int, modifier: Modifier = Modifier, onNew: (() -> Unit)? = null, onOpen: (LifeItem) -> Unit) = Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
    (books.map<LifeItem, LifeItem?> { it } + if (onNew != null) listOf(null) else emptyList()).chunked(cols).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        row.forEach { b -> if (b == null) NewBookTile(Modifier.weight(1f)) { onNew?.invoke() } else BookTile(LifeText.plain(b.title), bookColor(b), coverIcon(b.extra), notes(by[b.id]?.size ?: 0), Modifier.weight(1f)) { onOpen(b) } }
        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
    } }
}

/** Two buttons to begin a note: by speaking, and by writing. */
@Composable
private fun NewFabs(color: Color, onNew: (Boolean) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    SmallFloatingActionButton(onClick = { onNew(true) }) { Icon(Icons.Outlined.Mic, "Speak a note") }
    Spacer(Modifier.width(10.dp)); FloatingActionButton(onClick = { onNew(false) }, containerColor = color, contentColor = inkOn(color)) { Icon(Icons.Outlined.Edit, "Write a note") }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FirstNotes(modifier: Modifier = Modifier, onStart: (String, String) -> Unit) = Column(modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 20.dp)) {
    Text("Nothing here yet", style = MaterialTheme.typography.titleMedium)
    Text("Write anything that is not about one day: ideas, plans, lists, what someone told you. @ links a person, a task or a project, and what links here shows up in the note.", Modifier.padding(top = 4.dp, bottom = 14.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { LifeNotes.STARTS.forEach { (n, t) -> Idea(n) { onStart(if (n == "Checklist") "" else n, t) } } }
}

/** Notes as cards or lines, under their headings. A long press begins to choose. */
@Composable
private fun NoteGrid(vm: AppViewModel, nav: NavHostController, pad: PaddingValues, chosen: Chosen, books: Map<String, LifeItem>, parts: List<NotePart>, head: LazyStaggeredGridScope.() -> Unit, foot: LazyStaggeredGridScope.() -> Unit = {}) {
    val prefs = vm.app.prefs; val tick by prefs.changes.collectAsState(); val cards = remember(tick) { prefs.notesView != "LIST" }; var order by remember { mutableStateOf(false) }
    LazyVerticalStaggeredGrid(if (cards) StaggeredGridCells.Adaptive(156.dp) else StaggeredGridCells.Adaptive(420.dp), Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 150.dp), verticalItemSpacing = 8.dp, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        head()
        parts.forEachIndexed { p, part -> if (part.notes.isNotEmpty()) {
            if (part.title.isNotBlank()) item(key = "part$p", span = StaggeredGridItemSpan.FullLine) { Head(part.title) { if (part.order) {
                IconButton(onClick = { order = true }) { Icon(Icons.Outlined.SwapVert, "Order of the notes", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                IconButton(onClick = { prefs.notesView = if (cards) "LIST" else "CARDS" }) { Icon(if (cards) Icons.Outlined.ViewAgenda else Icons.Outlined.GridView, if (cards) "Show as a list" else "Show as cards", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            } } }
            items(part.notes, key = { it.id }, span = { if (part.wide) StaggeredGridItemSpan.FullLine else StaggeredGridItemSpan.SingleLane }) { n -> NoteTile(n, books[n.ref], cards, glide(), part.words[n.id], if (chosen.any) n.id in chosen.ids else null, { chosen.flip(n.id) }) { if (chosen.any) chosen.flip(n.id) else nav.navigate("life/note/${n.id}") } }
        } }
        foot()
    }
    if (order) ChoiceSheet("Order of the notes", LifeNotes.SORTS.map { (k, n) -> Choice(k, n) }, prefs.notesSort, { order = false }) { prefs.notesSort = it }
}

/** A page of notes whose bar turns into what can be done with the chosen ones. */
@Composable
private fun ChoosingScaffold(vm: AppViewModel, nav: NavHostController, title: String, items: List<LifeItem>, chosen: Chosen, settings: LifeArea? = null, actions: @Composable RowScope.() -> Unit = {}, fab: @Composable () -> Unit, content: @Composable (PaddingValues) -> Unit) {
    val life = vm.app.life; val context = LocalContext.current; val mine = remember(items, chosen.ids) { items.filter { it.id in chosen.ids && it.kind == LifeKind.NOTE } }; var move by remember { mutableStateOf(false) }; var delete by remember { mutableStateOf(false) }
    // What went away meanwhile is not chosen any more.
    LaunchedEffect(mine.size) { if (chosen.any && mine.size != chosen.ids.size) chosen.ids = mine.map { it.id } }
    BackHandler(chosen.any) { chosen.clear() }
    LifeScaffold(if (chosen.any) "${chosen.ids.size} chosen" else title, nav, settings = settings, onStop = if (chosen.any) ({ chosen.clear() }) else null, fab = { AnimatedVisibility(!chosen.any) { fab() } }, actions = {
        if (!chosen.any) actions() else {
            val pin = mine.any { !it.flag }
            IconButton(onClick = { move = true }) { Icon(Icons.Outlined.DriveFileMove, "Move to a notebook") }
            IconButton(onClick = { val l = mine; chosen.clear(); vm.run { l.forEach { n -> life.editNote(n.id) { it.copy(flag = pin) } } } }) { Icon(Icons.Outlined.PushPin, if (pin) "Pin" else "Take the pins off") }
            IconButton(onClick = { shareWords(context, mine.joinToString("\n\n---\n\n") { LifeNotes.markdown(it).trim() }) }) { Icon(Icons.Outlined.Share, "Share") }
            IconButton(onClick = { delete = true }) { Icon(Icons.Outlined.Delete, "Delete") }
        }
    }, content = content)
    if (move) BookSheet(vm, items, mine.map { it.ref }.distinct().singleOrNull(), onDismiss = { move = false }) { b -> val ids = chosen.ids; chosen.clear(); vm.run { life.moveNotes(ids, b); vm.toast(if (b == null) "Taken out of the notebook" else "Moved") } }
    if (delete) ConfirmDelete(if (mine.size == 1) "\"${LifeNotes.name(mine[0])}\"" else notes(mine.size), onDismiss = { delete = false }) { val ids = mine.map { it.id }; chosen.clear(); vm.run { ids.forEach { life.delete(it) } } }
}

internal fun shareWords(context: android.content.Context, text: String) { runCatching { context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text), "Share").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }

// -------------------------------------------------------------------------------------------------------------- notebooks

/** Every notebook, and the notes that are in none. */
@Composable
private fun AllBooks(vm: AppViewModel, nav: NavHostController) {
    val items by vm.app.life.items.collectAsState(); val prefs = vm.app.prefs; val tick by prefs.changes.collectAsState(); val by = remember(items) { LifeNotes.byBook(items) }
    val books = remember(items, tick) { LifeNotes.order(LifeNotes.books(items), by, prefs.notebookOrder) }; var edit by rememberOpen(); var order by remember { mutableStateOf(false) }; val loose = by[null]?.size ?: 0
    LifeScaffold("Notebooks", nav, actions = { IconButton(onClick = { order = true }) { Icon(Icons.Outlined.SwapVert, "Order of the notebooks") } }, fab = { FloatingActionButton(onClick = { edit = newBook(books) }, containerColor = LifeArea.NOTES.color, contentColor = inkOn(LifeArea.NOTES.color)) { Icon(Icons.Outlined.Add, "New notebook") } }) { pad ->
        LazyVerticalGrid(GridCells.Adaptive(104.dp), Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(books, key = { it.id }) { b -> BookTile(LifeText.plain(b.title), bookColor(b), coverIcon(b.extra), notes(by[b.id]?.size ?: 0), Modifier.animateItem()) { nav.navigate("life/notebook/${b.id}") } }
            if (loose > 0) item(key = LOOSE) { BookTile("In no notebook", MaterialTheme.colorScheme.surfaceContainerHighest, Icons.Outlined.LayersClear, notes(loose), Modifier.animateItem()) { nav.navigate("life/notebook/$LOOSE") } }
            if (books.isEmpty()) item(key = "new") { NewBookTile { edit = newBook(books) } }
        }
    }
    if (order) ChoiceSheet("Order of the notebooks", LifeNotes.BOOK_SORTS.map { (k, n) -> Choice(k, n) }, prefs.notebookOrder, { order = false }) { prefs.notebookOrder = it }
    edit?.let { b -> NotebookEditor(vm, b, items, { edit = null }) { id -> edit = null; nav.navigate("life/notebook/$id") } }
}

/** The address of the notes that are in no notebook. */
internal const val LOOSE = "loose"

/** One notebook: what it is for, what it belongs to, and its notes. In its own colour. */
@Composable
fun NotebookScreen(vm: AppViewModel, nav: NavHostController, id: String) {
    val life = vm.app.life; val context = LocalContext.current; val items by life.items.collectAsState(); val prefs = vm.app.prefs; val tick by prefs.changes.collectAsState()
    val b = remember(items, id) { items.firstOrNull { it.id == id && it.kind == LifeKind.NOTEBOOK } }; val none = id == LOOSE
    if (b == null && !none) { LifeScaffold("Notebook", nav) { pad -> Box(Modifier.padding(pad)) { Hint("This notebook is not here. It may be in the recycle bin.") } }; return }
    val color = b?.let(::bookColor) ?: LifeArea.NOTES.color; val notes = remember(items, id, tick) { LifeNotes.sort(LifeNotes.byBook(items)[if (none) null else id].orEmpty(), prefs.notesSort) }
    val chosen = rememberChosen(); var searching by rememberSaveable { mutableStateOf(false) }; var q by rememberSaveable { mutableStateOf("") }; val found = rememberFound(vm, notes, emptyMap(), if (searching) q else "")
    var menu by remember { mutableStateOf(false) }; var edit by rememberSaveable { mutableStateOf(false) }; var delete by remember { mutableStateOf(false) }; var busy by remember { mutableStateOf(false) }; val name = b?.let { LifeText.plain(it.title) } ?: "In no notebook"
    fun pdf() { menu = false; if (busy) return; busy = true; vm.run { try { sharePdf(vm, context, name, notes) } finally { busy = false } } }
    Tinted(color) {
        ChoosingScaffold(vm, nav, "", items, chosen, fab = { NewFabs(color) { v -> nav.newNote(b?.id ?: LOOSE, v) } }, actions = {
            if (busy) CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), strokeWidth = 2.dp)
            if (notes.isNotEmpty()) IconButton(onClick = { searching = !searching; q = "" }) { Icon(if (searching) Icons.Outlined.SearchOff else Icons.Outlined.Search, if (searching) "Close the search" else "Search this notebook") }
            if (b != null) IconButton(onClick = { edit = true }) { Icon(Icons.Outlined.Edit, "Edit notebook") }
            Box { IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Notebook menu") }; DropdownMenu(menu, { menu = false }) {
                @Composable fun entry(label: String, icon: ImageVector, go: () -> Unit) = DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(icon, null) }, onClick = { menu = false; go() })
                if (notes.isNotEmpty() && b != null) entry("Ask this notebook", Icons.Outlined.AutoAwesome) { nav.navigate("life/ask?book=${b.id}") }
                if (notes.isNotEmpty()) { entry("Share as a PDF", Icons.Outlined.PictureAsPdf) { pdf() }; entry("Export as files", Icons.Outlined.FileDownload) { vm.run { LifeExport.shareZip(context, withContext(Dispatchers.Default) { LifeExport.noteFiles(items, notes) }, "Notes ${LifeNotes.fileName(name)}") } } }
                entry("Notes settings", Icons.Outlined.Settings) { nav.navigate("life/settings?area=NOTES") }
                if (b != null) DropdownMenuItem(text = { Text("Delete notebook", color = MaterialTheme.colorScheme.error) }, leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) }, onClick = { menu = false; delete = true })
            } }
        }) { pad ->
            NoteGrid(vm, nav, pad, chosen, emptyMap(), if (searching && q.isNotBlank()) found.parts else listOf(NotePart(notes(notes.size), notes, order = true)), head = {
                item(key = "cover", span = StaggeredGridItemSpan.FullLine) { Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 6.dp).appear(), verticalAlignment = Alignment.CenterVertically) {
                    BookTile("", if (b == null) MaterialTheme.colorScheme.surfaceContainerHighest else color, b?.let { coverIcon(it.extra) } ?: Icons.Outlined.LayersClear, "", Modifier.width(76.dp), if (b != null) ({ edit = true }) else null)
                    Column(Modifier.weight(1f).padding(start = 16.dp)) {
                        Text(name, style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        val people = remember(items) { LifePeople.people(items) }; val open = remember(notes) { notes.sumOf { LifeNotes.checks(it.body).let { (d, a) -> a - d } } }
                        if (!b?.body.isNullOrBlank()) MentionText(b!!.body, people, Modifier.padding(top = 4.dp), onPerson = { nav.navigate("life/person/${it.id}") })
                        if (open > 0) Text(if (open == 1) "1 thing still to tick" else "$open things still to tick", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        b?.let(LifeNotes::belongs)?.let { t -> Row(Modifier.padding(top = 8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable { vm.openLink("focus:${t.kind}/${t.id}") }.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(linkIcon(t.kind), t.sub, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary); Text(t.name, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
                    }
                } }
                if (searching) item(key = "search", span = StaggeredGridItemSpan.FullLine) { OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(vertical = 4.dp), singleLine = true, placeholder = { Text("Search this notebook") }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, shape = CircleShape) }
                if (searching && q.isNotBlank() && found.done && found.parts.all { it.notes.isEmpty() }) item(key = "nothing", span = StaggeredGridItemSpan.FullLine) { Hint("No note in it has these words.") }
                if (notes.isEmpty()) item(key = "empty", span = StaggeredGridItemSpan.FullLine) { FirstNotes(Modifier.appear(1)) { t, x -> nav.newNote(b?.id ?: LOOSE, title = t, text = x) } }
            })
        }
        if (edit && b != null) NotebookEditor(vm, b, items, { edit = false }) { edit = false }
        if (delete && b != null) {
            fun go(along: Boolean) { nav.popBackStack(); vm.run { life.deleteNotebook(b.id, along); vm.toast(if (along && notes.isNotEmpty()) "$name and its notes are in the recycle bin" else "$name is in the recycle bin") } }
            if (notes.isEmpty()) ConfirmDelete("the notebook \"$name\"", onDismiss = { delete = false }) { go(false) }
            else ChoiceSheet("Delete \"$name\"?", listOf(Choice("keep", "Only the notebook", "Its ${notes(notes.size)} stay, in no notebook", Icons.Outlined.LayersClear, color), Choice("all", "The notebook and its ${notes(notes.size)}", "They go to the recycle bin and come back together", Icons.Outlined.Delete, MaterialTheme.colorScheme.error)), null, { delete = false }) { go(it == "all") }
        }
    }
}

/** A notebook: its name, what it is for, its look, and what in the app it belongs to. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NotebookEditor(vm: AppViewModel, b: LifeItem, items: List<LifeItem>, onDismiss: () -> Unit, onSaved: (String) -> Unit) {
    val exists = remember { items.any { it.id == b.id } }; val people = remember(items) { LifePeople.people(items) }
    var name by rememberSaveable { mutableStateOf(b.title) }; var about by rememberSaveable(stateSaver = androidx.compose.ui.text.input.TextFieldValue.Saver) { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(b.body)) }
    var hue by rememberSaveable { mutableIntStateOf(LifeFacts.EVENT_COLORS.indexOf(LifeNotes.color(b)) + 1) }; var cover by rememberSaveable { mutableStateOf(b.extra.ifBlank { LifeNotes.COVERS[0] }) }; var link by rememberSaveable { mutableStateOf(b.url) }; var pick by remember { mutableStateOf(false) }
    val color = Color(LifeFacts.EVENT_COLORS[(hue - 1).mod(LifeFacts.EVENT_COLORS.size)]); val belongs = LifeNotes.belongs(b.copy(url = link))
    val twin = name.isNotBlank() && LifeNotes.books(items).any { it.id != b.id && it.title.trim().equals(name.trim(), true) }
    Tinted(color) { Editor(if (exists) "Edit notebook" else "New notebook", onDismiss, { vm.run { val n = vm.app.life.put(b.copy(title = name.trim(), body = about.text.trim(), amount2 = hue.toDouble(), extra = cover, url = link)); onSaved(n.id) } }, name.isNotBlank() && !twin, if (exists) "Save" else "Make it", listOf(name, about.text, hue, cover, link), color) {
        Row(Modifier.padding(start = 20.dp, end = 4.dp, top = 12.dp), verticalAlignment = Alignment.Top) {
            BookTile(name.ifBlank { "Name" }, color, coverIcon(cover), "", Modifier.width(104.dp))
            Column(Modifier.weight(1f)) { Naming(name, { name = it }, "Name"); if (twin) Text("There is one with this name already", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        }
        Noting(about, { about = it }, "What it is for, if you like", people, items, Modifier.padding(horizontal = 4.dp, vertical = 6.dp), minLines = 2)
        Part("Colour"); FlowRow(Modifier.padding(horizontal = 20.dp)) { ColorPick(hue) { if (it > 0) hue = it } }
        Part("Cover")
        FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { LifeNotes.COVERS.forEach { c -> val on = c == cover
            Box(Modifier.size(46.dp).clip(CircleShape).background(if (on) color else Color.Transparent).clickable(onClickLabel = "Cover: $c") { cover = c }, contentAlignment = Alignment.Center) { Icon(coverIcon(c), c, tint = if (on) inkOn(color) else MaterialTheme.colorScheme.onSurfaceVariant) } } }
        Part("Belongs to", "A project, a habit, a person, a goal. The notebook then shows on its page, and this one leads there.")
        if (belongs == null) EditRow(Icons.Outlined.Link, "Nothing", onClick = { pick = true }) else EditRow(linkIcon(belongs.kind), belongs.name, value = "", tint = MaterialTheme.colorScheme.primary, onClick = { pick = true }) { IconButton(onClick = { link = "" }) { Icon(Icons.Outlined.Close, "It belongs to nothing") } }
        Gap(40)
    } }
    if (pick) LinkSheet(vm, items, "What does it belong to?", { pick = false }, without = setOf("lifenote", "notebook")) { t -> link = LifeText.linkTo(t.kind, t.id, t.name) }
}

/** Finds anything in the app to link to: a person, a project, a habit, a task, or something in Life. */
@Composable
internal fun LinkSheet(vm: AppViewModel, items: List<LifeItem>, title: String, onDismiss: () -> Unit, without: Set<String> = emptySet(), onPick: (LifeLinks.Target) -> Unit) = FindSheet(title, "Its name", onDismiss) { q ->
    item(key = "found") {
        val people = remember(items) { LifePeople.people(items) }
        val found by produceState(emptyList<LifeLinks.Target>(), q) { value = (people.filter { if (q.isEmpty()) it.flag else LifeLinks.rank(it.title, q) != null }.take(if (q.isEmpty()) 0 else 4).map { LifeLinks.Target("person", it.id, it.title, "Person") } + if (q.isEmpty()) LifeLinks.projects(vm.app) else LifeLinks.find(vm.app, q, items, 14)).filter { it.kind !in without }.distinctBy { it.kind to it.id } }
        Column { found.forEach { t -> FoundRow(linkIcon(t.kind), t.name, MaterialTheme.colorScheme.primary, t.sub) { onDismiss(); onPick(t) } }; if (found.isEmpty()) NothingFound(if (q.isEmpty()) "Write the first letters of a name." else "Nothing has this name.") }
    }
}
