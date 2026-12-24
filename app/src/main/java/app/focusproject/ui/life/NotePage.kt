package app.focusproject.ui.life

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavHostController
import app.focusproject.data.*
import app.focusproject.life.*
import app.focusproject.notes.Attachments
import app.focusproject.ui.*
import app.focusproject.ui.screens.NoteCardsPage
import app.focusproject.ui.screens.wrap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What a note is tied to: what links to it, what was paid for it, and what it links to itself. */
private class Ties(val from: LifeLinks.Around, val to: List<LifeLinks.Target>) { val count get() = from.items.size + from.tx.size + to.size }

/**
 * A note: its name, its words with photos and recordings between them, and under them everything it is tied to. Saves by
 * itself, and is only made once there is something in it. [startId] "new" begins one, in notebook [startBook].
 */
@Composable
fun NoteScreen(vm: AppViewModel, nav: NavHostController, startId: String, voice: Boolean = false, startBook: String = "", startTitle: String = "", startText: String = "") {
    val app = vm.app; val life = app.life; val prefs = app.prefs; val context = LocalContext.current; val focus = LocalFocusManager.current
    val new = startId == "new"; val id = rememberSaveable { if (new) newId() else startId }
    val items by life.items.collectAsState(); val tx by life.tx.collectAsState(); val item = remember(items, id) { items.firstOrNull { it.id == id && it.kind == LifeKind.NOTE } }
    if (item == null && !new) { LifeScaffold("Note", nav) { pad -> Box(Modifier.padding(pad)) { Hint("This note is not here. It may be in the recycle bin.") } }; return }
    val people = remember(items) { LifePeople.people(items) }
    var wanted by rememberSaveable { mutableStateOf(when { startBook == LOOSE -> null; startBook.isNotBlank() -> startBook; else -> usualBook(prefs, items) }) }
    val bookId = if (item != null) item.ref else wanted; val book = remember(items, bookId) { items.firstOrNull { it.id == bookId && it.kind == LifeKind.NOTEBOOK } }; val color = book?.let(::bookColor) ?: LifeArea.NOTES.color

    // The name is saved like the text: a moment after the last letter, and when the page is left.
    var title by rememberSaveable { mutableStateOf(item?.title ?: startTitle) }; var known by rememberSaveable { mutableStateOf(item?.title ?: startTitle.trim()) }; var words by remember { mutableStateOf<() -> String>({ startText }) }; var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(item?.title) { item?.title?.let { t -> if (t != known) { if (title.trim() == known) title = t; known = t } } }
    /** A page begun for something (an event, a person, "Meeting") is not a note until more was done with it than opening it. */
    suspend fun untouched(text: String) = !asked && title.trim() == startTitle.trim() && text.trim() == startText.trim() && life.note(id) == null
    suspend fun saveTitle() { val t = title.trim(); if (t == known) return; known = t; life.editNote(id, wanted) { it.copy(title = t, body = it.body.ifBlank { words() }) } }
    suspend fun saveText(t: String, base: String): String { if (untouched(t)) return t
        val first = life.note(id) == null; val stored = life.saveNoteText(id, t, if (first) "" else base, wanted)
        if (first && title.isNotBlank() && life.note(id) != null) { known = title.trim(); life.editNote(id, wanted) { it.copy(title = title.trim()) } }
        return stored }
    LaunchedEffect(Unit) { snapshotFlow { title }.collectLatest { if (it.trim() != known) { delay(700); withContext(NonCancellable) { saveTitle() } } } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { app.appScope.launch { saveTitle() } }
    DisposableEffect(Unit) { onDispose { app.appScope.launch { saveTitle() } } }

    var part by rememberSaveable { mutableStateOf("all") }; var speak by rememberSaveable { mutableStateOf(voice) }
    val home = remember { PaperHome(noteAudio(id), LifeLogic.today(), id, color, "Write here. @Name links a person, a task or a project, #tag groups notes.", "It stays with the note", { title.ifBlank { "A note" } }, { prefs.noteAudio }) { t, base -> saveText(t, base) } }
    SideEffect { home.tint = color }
    val paper = rememberPaper(vm, home, item?.body, part, reading = item != null && item.body.isNotBlank() && prefs.noteOpens == "READ"); val sounds = rememberSounds()
    SideEffect { words = { paper.body } }
    var begun by rememberSaveable { mutableStateOf(!new) }
    LaunchedEffect(Unit) { if (!begun) { begun = true; if (startText.isNotBlank()) paper.replaceAll(startText); if (!voice) paper.write() } }
    val placed by remember { derivedStateOf { LifeText.pictures(paper.body).toSet() } }
    val photos = remember(items, id, placed) { items.filter { it.kind == LifeKind.PHOTO && (it.ref == id || it.url in placed) } }
    val sections by remember { derivedStateOf { LifeSections.of(paper.body) } }
    LaunchedEffect(part, sections.size) { if (part != "all" && (part.removePrefix("s:").toIntOrNull() ?: 99) >= sections.size) part = "all" }
    val ties by produceState<Ties?>(null, items, tx, id) { value = withContext(Dispatchers.Default) { Ties(LifeLinks.around(items, tx, setOf("lifenote/$id")), LifeText.link.findAll(item?.body.orEmpty()).map { LifeLinks.Target(it.groupValues[3], it.groupValues[4], it.groupValues[1], LifeLinks.KINDS[it.groupValues[3]] ?: "Journal") }.distinctBy { it.kind + it.id }.toList()) } }

    var menu by remember { mutableStateOf(false) }; var shape by remember { mutableStateOf(false) }; var move by remember { mutableStateOf(false) }; var choose by remember { mutableStateOf(false) }; var send by remember { mutableStateOf(false) }; var delete by remember { mutableStateOf(false) }
    var cards by rememberSaveable { mutableStateOf(false) }; var drafts by remember { mutableStateOf<List<LifeQuick.Draft>?>(null) }; var filed by remember { mutableStateOf<LifeAi.Filed?>(null) }; var busy by remember { mutableStateOf(false) }; val job = rememberAiJob(vm)
    val name = { LifeNotes.name(LifeItem(kind = LifeKind.NOTE, title = title, body = paper.body)) }; val empty = paper.body.isBlank() && title.isBlank()
    /** Everything written is stored first, so what is made of the note is made of all of it. */
    suspend fun stored() { asked = true; if (life.note(id) == null && !empty) saveText(paper.body, ""); saveTitle(); paper.save() }

    Tinted(color) {
        LifeScaffold(book?.let { LifeText.plain(it.title) } ?: "No notebook", nav, onTitle = { move = true }, actions = {
            IconButton(onClick = { vm.run { stored(); if (life.note(id) != null) life.editNote(id) { it.copy(flag = !it.flag) } } }, enabled = !empty) { Icon(if (item?.flag == true) Icons.Filled.PushPin else Icons.Outlined.PushPin, if (item?.flag == true) "Take the pin off" else "Pin", Modifier.graphicsLayer { rotationZ = if (item?.flag == true) 0f else 30f }, tint = if (item?.flag == true) MaterialTheme.colorScheme.primary else LocalContentColor.current) }
            IconButton(onClick = { if (paper.reading) paper.write() else { paper.reading = true; focus.clearFocus() } }) { Icon(if (paper.reading) Icons.Outlined.Edit else Icons.Outlined.MenuBook, if (paper.reading) "Write" else "Read") }
            Box { IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Note menu") }
                DropdownMenu(menu, { menu = false }) {
                    @Composable fun entry(label: String, icon: ImageVector, go: () -> Unit) = DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(icon, null) }, onClick = { menu = false; go() })
                    if (!empty) {
                        entry("Put in the calendar", Icons.Outlined.Event) { vm.run { stored(); vm.planIt("lifenote", id, name()) } }
                        val open = LifeNotes.open(paper.body)
                        if (open.isNotEmpty()) entry(if (open.size == 1) "Make a task of the open line" else "Make tasks of ${open.size} open lines", Icons.Outlined.TaskAlt) { vm.run { stored(); drafts = open.map { l -> LifeQuick.local("task: $l", items, tx)?.let { d -> if (d.item?.kind == LifeKind.TASK && l.lowercase() == d.item.title.lowercase()) d.copy(detail = d.item.title, item = d.item.copy(day = null, at = null)) else d } ?: LifeQuick.Draft("Task", l, item = LifeItem(kind = LifeKind.TASK, title = l, tag = "NONE")) } } }
                        entry("Mention in today's journal", LifeArea.JOURNAL.icon) { vm.run { stored(); life.addToJournal(LifeLogic.today(), LifeText.linkTo("lifenote", id, name())); vm.toast("It is in today's entry") } }
                        entry("Make flashcards", Icons.Outlined.Style) { vm.run { stored(); cards = true } }
                        entry("Copy to study notes", Icons.Outlined.School) { vm.run { stored(); toStudy(vm, name(), paper.body)?.let { vm.openInApp(Routes.note(it)) } } }
                        entry("Share", Icons.Outlined.Share) { send = true }
                    }
                    entry("Notes settings", Icons.Outlined.Settings) { nav.navigate("life/settings?area=NOTES") }
                    if (item != null) DropdownMenuItem(text = { Text("Delete note", color = MaterialTheme.colorScheme.error) }, leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) }, onClick = { menu = false; delete = true })
                } }
        }) { pad ->
            @OptIn(ExperimentalLayoutApi::class) val typing = WindowInsets.isImeVisible
            Column(Modifier.padding(top = pad.calculateTopPadding()).fillMaxSize().navigationBarsPadding().imePadding()) {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    Writing(title, { title = it.replace('\n', ' ') }, "Title", Modifier.padding(horizontal = 4.dp).testTag("note title"), MaterialTheme.typography.headlineSmall, voice = false, keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next))
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(item?.let { "Changed ${whenShort(it.updatedAt)}" } ?: "New note", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (paper.body.isNotBlank()) Text("  \u00B7", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Words { paper.body }; Spacer(Modifier.weight(1f))
                        if (sections.count { it.title.isNotBlank() } > 1) Row(Modifier.clip(RoundedCornerShape(12.dp)).clickable { choose = true }.padding(start = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(part.removePrefix("s:").toIntOrNull()?.let { sections.getOrNull(it) }?.let { it.title.ifBlank { "Start" } } ?: "Whole note", Modifier.widthIn(max = 150.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis); Icon(Icons.Outlined.ArrowDropDown, "Choose a part of the note", tint = MaterialTheme.colorScheme.primary) }
                    }
                    val (done, all) = remember(paper.body) { LifeNotes.checks(paper.body) }; if (all > 1) ChecksLine(done, all, Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
                    PaperBody(paper, nav, people, photos, sounds, "note", "Also in this note".takeIf { part == "all" }, begin = true) { nav.navigate("life/notes?q=%23$it") }
                    if (paper.body.isBlank() && !paper.dictation.listening) Starts { n, t -> if (title.isBlank() && n != "Checklist") title = n; paper.replaceAll(t); paper.write() }
                    PaperRest(paper, if (ties?.count == 0) 200 else 90)
                    if (!typing) ties?.takeIf { it.count > 0 }?.let { TiedTo(vm, nav, items, id, it) }
                }
                PaperTools(paper, people, items, speak, job.busy, { speak = false }, tools = {
                    IconButton(onClick = { paper.format { LiveText.lead(it, "- [ ] ") } }) { Icon(Icons.Outlined.Checklist, "Checklist") }
                    Box { IconButton(onClick = { shape = true }) { Icon(Icons.Outlined.TextFormat, "Headings, lists and bold") }
                        DropdownMenu(shape, { shape = false }) {
                            @Composable fun form(label: String, icon: ImageVector, how: (androidx.compose.ui.text.input.TextFieldValue) -> androidx.compose.ui.text.input.TextFieldValue) = DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(icon, null) }, onClick = { shape = false; paper.format(how) })
                            form("Heading", Icons.Outlined.Title) { LiveText.lead(it, "## ") }; form("Bold", Icons.Outlined.FormatBold) { wrap(it, "**") }; form("List", Icons.Outlined.FormatListBulleted) { LiveText.lead(it, "- ") }
                            form("Numbered list", Icons.Outlined.FormatListNumbered) { LiveText.lead(it, "1. ") }; form("Quote", Icons.Outlined.FormatQuote) { LiveText.lead(it, "> ") }
                        } }
                }) { close ->
                    @Composable fun ai(label: String, go: suspend (LifeAi) -> Unit) = DropdownMenuItem(text = { Text(label) }, onClick = { close(); job.start { stored(); go(it) } })
                    if (paper.body.isNotBlank()) {
                        ai("Tidy the text") { ai -> paper.change("Tidied") { ai.tidy(it, "note") } }
                        ai("Sort under headings") { ai -> paper.change("Under headings") { ai.headings(it) } }
                        ai("Short version at the top") { ai -> paper.proposal = Paper.Proposal("In short", ai.gist(name(), LifeText.plain(paper.body)), top = true) }
                        ai("Find the tasks in it") { ai -> drafts = ai.tasksIn(LifeText.plain(paper.body), items, tx).ifEmpty { vm.toast("Nothing to do was found in it"); null } }
                        ai("Name it and file it") { ai -> filed = ai.file(LifeText.plain(paper.body), LifeNotes.books(items)) }
                    }
                    DropdownMenuItem(text = { Text(if (book != null) "Ask this notebook" else "Ask your life") }, onClick = { close(); nav.navigate("life/ask" + (book?.let { "?book=${it.id}" } ?: "")) })
                }
            }
        }

        if (move) BookSheet(vm, items, bookId, "Notebook", { move = false }) { b -> wanted = b; vm.run { life.moveNotes(listOf(id), b) } }
        if (choose) ChoiceSheet("Show", listOf(Choice("all", "Whole note", "${LifeDay.words(paper.body)} words", LifeArea.NOTES.icon, color)) + sections.mapIndexed { i, s -> Choice("s:$i", s.title.ifBlank { "Start" }, "${LifeDay.words(LifeSections.text(paper.body, s))} words") }, part, { choose = false }) { part = it }
        if (send) ChoiceSheet("Share \"${name()}\"", listOf(Choice("text", "As text", "Into a message or another app", Icons.Outlined.Subject, color), Choice("pdf", "As a PDF", "With its photos, ready to print", Icons.Outlined.PictureAsPdf, color), Choice("file", "As a file", "Markdown, for other note apps", Icons.Outlined.Description, color)), null, { send = false }) { how ->
            val n = LifeItem(id = id, kind = LifeKind.NOTE, title = title, body = paper.body, ref = bookId, createdAt = item?.createdAt ?: System.currentTimeMillis(), updatedAt = item?.updatedAt ?: System.currentTimeMillis())
            when (how) { "text" -> shareWords(context, LifeNotes.markdown(n).trim()); "file" -> LifeExport.share(context, LifeNotes.fileName(name()) + ".md", LifeNotes.markdown(n), "text/markdown"); else -> if (!busy) { busy = true; vm.run { try { sharePdf(vm, context, name(), listOf(n), color = LifeNotes.color(book ?: LifeItem(kind = LifeKind.NOTEBOOK))) } finally { busy = false } } } }
        }
        if (delete) ConfirmDelete("\"${name()}\"", "Its photos and recordings stay with it and come back with it.", onDismiss = { delete = false }) { known = title.trim(); paper.forget(); nav.popBackStack(); vm.run { life.delete(id) } }
        if (cards) NoteCardsPage(vm, name(), LifeText.plain(paper.body), false, null, null, null, book?.title, onSetup = { cards = false; vm.openInApp(Routes.AI_CARDS) }) { cards = false }
        drafts?.let { l -> DraftSheet("Things to do in this note", l, color, { drafts = null }) { some -> drafts = null; vm.run { saveDrafts(vm, some.map { d -> d.item?.let { i -> d.copy(item = i.copy(body = listOf(i.body, "From " + LifeText.linkTo("lifenote", id, name())).filter { it.isNotBlank() }.joinToString("\n\n"))) } ?: d }); vm.toast(if (some.size == 1) "Added to your tasks" else "${some.size} added to your tasks") } } }
        filed?.let { f -> FileSheet(f, items, color, { filed = null }) { t, b, tags -> filed = null; title = t; if (tags.isNotEmpty()) paper.append(tags.joinToString(" ") { "#$it" }); vm.run { val to = b.takeIf { it.isNotBlank() }?.let { life.notebookNamed(it, true).id }; stored(); if (to != null) { wanted = to; life.moveNotes(listOf(id), to) } } } }
        PaperOverlays(paper, photos, sounds) { part = "all" }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Starts(onStart: (String, String) -> Unit) = FlowRow(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).appear(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { LifeNotes.STARTS.forEach { (n, t) -> Idea(n) { onStart(n, t) } } }

/** What a note is tied to: tasks made of it (to tick here), plans, days and payments that name it, and what it names itself. */
@Composable
private fun TiedTo(vm: AppViewModel, nav: NavHostController, items: List<LifeItem>, id: String, t: Ties) {
    var all by rememberSaveable { mutableStateOf(false) }; val keys = setOf("lifenote/$id"); val c = MaterialTheme.colorScheme
    @Composable fun line(icon: ImageVector, color: androidx.compose.ui.graphics.Color, text: String, sub: String, off: Boolean = false, end: @Composable () -> Unit = {}, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        AreaDot(icon, color, 34); Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, textDecoration = if (off) TextDecoration.LineThrough else null, color = if (off) c.onSurfaceVariant else c.onSurface); if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }; end() }
    LifeCard("Tied to this note", Modifier.appear(), icon = Icons.Outlined.Hub) {
        val from = t.from.items; (if (all) from else from.take(5)).forEach { i -> val (icon, area) = kindLook(i.kind); val task = i.kind == LifeKind.TASK
            line(icon, area.color, if (task) LifeText.plain(i.title) else LifeLinks.wordsAbout(i, keys), LifeKind.label(i.kind) + (i.day?.let { ", ${LifeLogic.dayWords(it)}" } ?: ""), task && i.flag, { if (task) Checkbox(i.flag, { on -> vm.run { vm.app.life.setDone(i, on) } }) }) { val to = LifeLinks.home(i); if (LifeArea.entries.any { it.route == to.substringBefore('?') }) nav.toArea(to, true) else nav.navigate(to) } }
        if (from.size > 5) TextButton(onClick = { all = !all }) { Text(if (all) "Show fewer" else "Show all ${from.size}") }
        if (t.from.tx.isNotEmpty()) line(LifeArea.MONEY.icon, LifeArea.MONEY.color, if (t.from.tx.size == 1) LifeText.plain(t.from.tx[0].note) else "${t.from.tx.size} payments", "The last one ${LifeLogic.dayWords(t.from.tx[0].day)}", end = { Text(cash(kotlin.math.abs(t.from.spent)), style = MaterialTheme.typography.titleSmall) }) { nav.toArea("life/money?tab=Transactions", true) }
        if (t.to.isNotEmpty()) { if (from.isNotEmpty() || t.from.tx.isNotEmpty()) HorizontalDivider(Modifier.padding(vertical = 6.dp), color = c.outlineVariant.copy(alpha = 0.6f)); Text("Named in it", Modifier.padding(bottom = 2.dp), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
            t.to.take(12).forEach { x -> line(linkIcon(x.kind), c.primary, x.name, x.sub) { vm.openLink("focus:${x.kind}/${x.id}") } } }
    }
}

/** Drafts to look through before they are saved; each can be left out. */
@Composable
internal fun DraftSheet(title: String, drafts: List<LifeQuick.Draft>, tint: androidx.compose.ui.graphics.Color, onDismiss: () -> Unit, onSave: (List<LifeQuick.Draft>) -> Unit) {
    val left = remember(drafts) { mutableStateListOf<Int>() }; val n = drafts.size - left.size
    FormDialog(title, n > 0, "Add $n", onDismiss, icon = Icons.Outlined.TaskAlt, tint = tint, onSave = { onSave(drafts.filterIndexed { i, _ -> i !in left }) }) {
        drafts.forEachIndexed { i, d -> val on = i !in left; val (icon, c) = draftLook(d)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (on) c.copy(alpha = 0.1f) else MaterialTheme.colorScheme.surfaceContainerLow).clickable { if (on) left += i else left -= i }.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, d.label, tint = c.readableOn(MaterialTheme.colorScheme.surface)); Text(LifeText.plain(d.detail), Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis, textDecoration = if (on) null else TextDecoration.LineThrough); Checkbox(on, null, Modifier.padding(12.dp)) } }
    }
}

/** The name, notebook and tags the AI proposes, to change before they are taken. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FileSheet(f: LifeAi.Filed, items: List<LifeItem>, tint: androidx.compose.ui.graphics.Color, onDismiss: () -> Unit, onSave: (String, String, List<String>) -> Unit) {
    var title by remember { mutableStateOf(f.title) }; var book by remember { mutableStateOf(f.book) }; val tags = remember { mutableStateListOf<String>().apply { addAll(f.tags) } }
    val new = book.isNotBlank() && LifeNotes.books(items).none { it.title.trim().equals(book.trim(), true) }
    FormDialog("Name it and file it", title.isNotBlank(), onDismiss = onDismiss, icon = Icons.Outlined.AutoAwesome, tint = tint, onSave = { onSave(title.trim(), book.trim(), tags.toList()) }) {
        Field(title, { title = it }, "Name"); Field(book, { book = it }, if (new) "Notebook (a new one)" else "Notebook")
        if (f.tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { f.tags.forEach { t -> FilterChip(t in tags, { if (t in tags) tags -= t else tags += t }, label = { Text("#$t") }) } }
    }
}

/** A note as a study note, with its photos; what was recorded stays here. Returns its id. */
private suspend fun toStudy(vm: AppViewModel, title: String, body: String): String? {
    val p = vm.repo.dao.activeProject() ?: run { vm.toast("Start a study project first"); return null }
    val n = Note(projectId = p.id, title = title, body = body.lineSequence().filterNot { LifeText.isMedia(it) && LifeText.sounds(it).isNotEmpty() }.joinToString("\n").trim())
    vm.repo.saveNote(n); return n.id
}

/** Makes a PDF of notes and hands it on; a phone that cannot make one by itself opens the print page, which can. */
internal suspend fun sharePdf(vm: AppViewModel, context: Context, name: String, notes: List<LifeItem>, color: Int = LifeNotes.color(notes.firstNotNullOfOrNull { n -> vm.app.life.items.value.firstOrNull { it.id == n.ref } } ?: LifeItem(id = "", kind = LifeKind.NOTEBOOK))) {
    val html = withContext(Dispatchers.IO) { NotesHtml.page(name, notes, color) { picture(context, it, 1000) } }; val file = LifeNotes.fileName(name)
    pdfFile(context, html, file)?.let { LifeExport.send(context, it, "application/pdf") } ?: run { vm.toast("Choose \"Save as PDF\" as the printer."); withContext(Dispatchers.Main) { printPage(context, html, file) } }
}
