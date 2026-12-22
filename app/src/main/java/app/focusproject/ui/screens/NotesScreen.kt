package app.focusproject.ui.screens

import app.focusproject.ui.glide
import app.focusproject.ui.theme.marker
import app.focusproject.data.unlessCancelled
import app.focusproject.data.SourceTarget
import app.focusproject.ui.ConfirmDelete
import androidx.compose.material3.TextButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.InsertLink
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import app.focusproject.ui.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import app.focusproject.ui.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.data.Note
import app.focusproject.data.newId
import app.focusproject.notes.DictationState
import app.focusproject.notes.Markdown
import app.focusproject.notes.MicButton
import app.focusproject.notes.insertPhrase
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ColorDot
import app.focusproject.ui.EmptyState
import app.focusproject.ui.HGap
import app.focusproject.ui.MarkdownView
import app.focusproject.ui.Routes
import app.focusproject.ui.asColor
import app.focusproject.ui.backOrHome
import app.focusproject.ui.formatDate
import app.focusproject.ui.formatDuration
import app.focusproject.ui.habitIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.AddTask
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PushPin

private enum class NoteFilter(val label: String) { ALL("All"), PINNED("Pinned"), NOTEBOOKS("Task notebooks"), LOOSE("Not in a task"), TO_LEARN("To learn"), PAGES("With pages") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(vm: AppViewModel, nav: NavHostController) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val all by remember { vm.repo.dao.observeAllNotes() }.collectAsState(null)
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val query by vm.noteSearch.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf(NoteFilter.ALL) }
    // Link dots on each note: how many sources and mistakes it is linked to (on top of its habit or task).
    val noteSourceLinks by vm.sourceLinks.collectAsStateWithLifecycle()
    val noteMistakeLinks by vm.mistakeNotes.collectAsStateWithLifecycle()
    val liveMistakes by vm.mistakes.collectAsStateWithLifecycle()
    val sourcesPerNote = remember(noteSourceLinks) { noteSourceLinks.filter { it.targetType == SourceTarget.NOTE }.groupingBy { it.targetId }.eachCount() }
    val mistakesPerNote = remember(noteMistakeLinks, liveMistakes) {
        val live = liveMistakes.filter { it.deletedAt == null }.map { it.id }.toSet()
        noteMistakeLinks.filter { it.mistakeId in live }.groupingBy { it.noteId }.eachCount()
    }
    var tab by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    var addingSource by remember { mutableStateOf(false) }
    var addingMistake by remember { mutableStateOf(false) }
    var pickMistake by remember { mutableStateOf(false) }
    // AI search: ranks notes by meaning (embeddings) mixed with words; "Ask" answers from the notes.
    var aiSearch by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var aiHits by remember { mutableStateOf<List<app.focusproject.ai.NoteIndex.Hit>?>(null) }
    var aiBusy by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf<app.focusproject.ai.NoteIndex.Answer?>(null) }
    var asking by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.compose.runtime.LaunchedEffect(query, aiSearch) {
        answer = null
        if (!aiSearch || query.isBlank() || query.startsWith("#")) { aiHits = null; return@LaunchedEffect }
        kotlinx.coroutines.delay(150)
        aiBusy = true
        // By words at once, by meaning when the typing rests.
        val index = app.focusproject.ai.NoteIndex(vm.app)
        app.focusproject.data.quietly("Notes") { index.search(query, 40, meaning = false) }?.let { aiHits = it }
        kotlinx.coroutines.delay(400)
        app.focusproject.data.quietly("Notes") { index.search(query, 40) }?.let { aiHits = it }
        aiBusy = false
    }
    // Long press a note to select it; then taps add or remove notes until the bar is closed.
    var selected by remember { mutableStateOf(setOf<String>()) }
    var pickTask by remember { mutableStateOf(false) }
    var pickHabit by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }
    fun toggle(id: String) { selected = if (id in selected) selected - id else selected + id }
    fun place(n: Note): String? {
        val task = n.taskId?.let { taskById[it] }
        val habit = (task?.habitId ?: n.habitId)?.let { habitById[it] }
        return listOfNotNull(habit?.name, task?.title).joinToString("  ›  ").ifBlank { null }
    }
    /** Re-files the selected notes under a task, a habit, or nothing. */
    fun refile(taskId: String?, habitId: String?) {
        val ids = selected.toList(); selected = emptySet()
        vm.run {
            val task = taskId?.let { vm.repo.dao.task(it) }
            val habit = (task?.habitId ?: habitId)?.let { habitById[it] }
            ids.forEach { id ->
                val n = vm.repo.dao.note(id) ?: return@forEach
                vm.repo.saveNote(n.copy(taskId = task?.id, habitId = habit?.id,
                    phaseId = task?.phaseId ?: habit?.phaseId ?: n.phaseId, projectId = task?.projectId ?: habit?.projectId ?: n.projectId))
            }
            vm.toast("Moved ${ids.size} note" + if (ids.size == 1) "" else "s")
        }
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    // Searching looks through every project; browsing shows the active one. Both away from the typing.
    val list by app.focusproject.ui.rememberWorked<NoteList?>(null, all, query, project?.id) { all?.let { l -> NoteList.of(if (query.isNotBlank()) l else l.filter { it.projectId == project?.id }, query) } }
    val scoped = list?.notes.orEmpty(); val matches = list?.found.orEmpty(); val tags = list?.tags.orEmpty()
    // Pages a note holds: HTML files attached in its text, then page sources attached to it.
    val pageSources by vm.sources.collectAsStateWithLifecycle()
    val pageLinks by vm.sourceLinks.collectAsStateWithLifecycle()
    val notePageSources = remember(pageSources, pageLinks) {
        val byId = pageSources.filter { SourceFiles.isPage(it) }.associateBy { it.id }
        pageLinks.filter { it.targetType == app.focusproject.data.SourceTarget.NOTE }.mapNotNull { l -> byId[l.sourceId]?.let { l.targetId to (it.title to "sources/${it.file}") } }
            .groupBy({ it.first }, { it.second })
    }
    val pagesOf: (Note) -> List<Pair<String, String>> = { n -> app.focusproject.ui.notePages(n.body) + notePageSources[n.id].orEmpty() }

    Scaffold(
        topBar = {
            if (selected.isNotEmpty()) TopAppBar(
                title = { Text("${selected.size} selected") },
                navigationIcon = { IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Outlined.Close, "End selection") } },
                actions = {
                    IconButton(onClick = { pickTask = true }) { Icon(Icons.Outlined.AddTask, "Attach to a task") }
                    IconButton(onClick = { pickHabit = true }) { Icon(Icons.AutoMirrored.Outlined.MenuBook, "Attach to a habit") }
                    IconButton(onClick = { pickMistake = true }) { Icon(Icons.Outlined.ReportProblem, "Attach to a mistake") }
                    IconButton(onClick = {
                        val ids = selected.toList(); selected = emptySet()
                        vm.run {
                            val notes = ids.mapNotNull { vm.repo.dao.note(it) }
                            val pin = notes.any { !it.pinned }
                            notes.forEach { vm.repo.saveNote(it.copy(pinned = pin)) }
                        }
                    }) { Icon(Icons.Outlined.PushPin, "Pin or unpin") }
                    IconButton(onClick = {
                        val ids = selected.toList()
                        vm.run {
                            val notes = ids.mapNotNull { vm.repo.dao.note(it) }
                            val mark = notes.any { !it.toLearn }
                            notes.forEach { vm.repo.setToLearn("NOTE", it.id, mark) }
                            vm.toast(if (mark) "Marked To learn" else "Taken off To learn")
                        }
                    }) { Icon(Icons.Outlined.School, "Mark or unmark To learn") }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, "Delete") }
                },
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            ) else Column {
                TopAppBar(title = { Text("Notes") }, actions = {
                    if (project != null && tab == 0) IconButton(onClick = { nav.navigate(Routes.note("new", ai = true)) }) { Icon(Icons.Outlined.AutoAwesome, "Write a note with AI") }
                })
                androidx.compose.material3.PrimaryTabRow(selectedTabIndex = tab) {
                    androidx.compose.material3.Tab(tab == 0, { tab = 0 }, text = { Text("Notes") })
                    androidx.compose.material3.Tab(tab == 1, { tab = 1; selected = emptySet() }, text = { Text("Sources") })
                    androidx.compose.material3.Tab(tab == 2, { tab = 2; selected = emptySet() }, text = { Text("Mistakes") })
                }
            }
        },
        floatingActionButton = {
            if (project != null) FloatingActionButton(onClick = { when (tab) { 1 -> addingSource = true; 2 -> addingMistake = true; else -> nav.navigate(Routes.note("new")) } }) {
                Icon(Icons.Outlined.Add, when (tab) { 1 -> "New source"; 2 -> "Log a mistake"; else -> "New note" })
            }
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp)) {
            item {
                OutlinedTextField(query, { vm.noteSearch.value = it }, placeholder = { Text(if (tab == 2) "Search mistakes" else if (tab == 1) "Search sources" else if (aiSearch) "Search notes by meaning, or ask" else "Search all notes") }, singleLine = true,
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { vm.noteSearch.value = "" }) { Icon(Icons.Outlined.Close, "Clear search") } },
                    modifier = Modifier.fillMaxWidth())
                if (tab == 1) {
                    SourcesPane(vm, nav, query, addingSource) { addingSource = false }
                    return@item
                }
                if (tab == 2) {
                    MistakesPane(vm, nav, query, addingMistake) { addingMistake = false }
                    return@item
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = aiSearch, onClick = { aiSearch = !aiSearch }, label = { Text("AI search") },
                        leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(16.dp)) })
                    NoteFilter.entries.forEach { f -> FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) }) }
                    tags.forEach { t -> AssistChip(onClick = { vm.noteSearch.value = "#$t" }, label = { Text("#$t") }) }
                }
                if (aiSearch && query.isNotBlank() && !query.startsWith("#")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (aiBusy) { androidx.compose.material3.CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp); HGap(8) }
                        Text(if (aiBusy) "Searching by meaning" else "Ranked by meaning and words", Modifier.weight(1f),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        androidx.compose.material3.FilledTonalButton(enabled = !asking, onClick = {
                            asking = true; answer = null
                            scope.launch {
                                answer = runCatching { app.focusproject.ai.NoteIndex(vm.app).ask(query, project?.id) }.unlessCancelled()
                                    .getOrElse { app.focusproject.ai.NoteIndex.Answer("Could not answer: ${it.message ?: "no AI key?"}", emptyList()) }
                                asking = false
                            }
                        }) { Text(if (asking) "Asking..." else "Ask your notes") }
                    }
                    answer?.let { a ->
                        Card(Modifier.fillMaxWidth().padding(vertical = 8.dp), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                            Column(Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(18.dp)); HGap(6)
                                    Text("From your notes", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                    IconButton(onClick = { answer = null }) { Icon(Icons.Outlined.Close, "Close answer") }
                                }
                                MarkdownView(a.text, Modifier.fillMaxWidth(), previews = vm.app.links)
                                a.sources.forEachIndexed { i, h ->
                                    Text("[${i + 1}] " + h.note.title.ifBlank { h.note.body.take(50) }, style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth().clickable { nav.navigate(Routes.note(h.note.id)) }.padding(vertical = 4.dp))
                                }
                            }
                        }
                    }
                }
            }
            if (tab != 0 || list == null) return@LazyColumn
            if (filter == NoteFilter.NOTEBOOKS) {
                val books = matches.filter { it.taskId != null }.groupBy { it.taskId!! }.entries.sortedByDescending { e -> e.value.maxOf { it.updatedAt } }
                if (books.isEmpty()) item { EmptyState(Icons.AutoMirrored.Outlined.MenuBook, "No task notebooks yet", "Tap the notebook icon beside a task in Plan to start one.") }
                items(books, key = { it.key }) { (taskId, notes) ->
                    val task = taskById[taskId]
                    val habit = task?.habitId?.let { habitById[it] }
                    Card(glide().fillMaxWidth().padding(vertical = 4.dp).clickable { nav.navigate(Routes.task(taskId)) }) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(habit?.let { habitIcon(it.icon) } ?: Icons.AutoMirrored.Outlined.MenuBook, null, tint = habit?.color?.asColor() ?: MaterialTheme.colorScheme.primary)
                            HGap(12)
                            Column(Modifier.weight(1f)) {
                                Text(task?.title ?: "Task", style = MaterialTheme.typography.titleMedium)
                                Text("${habit?.name ?: ""}  ·  ${notes.size} note${if (notes.size == 1) "" else "s"}", style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            } else {
                val ranked = aiHits?.let { hits -> hits.map { it.note }.distinctBy { it.id }.filter { n -> scoped.any { it.id == n.id } } } ?: matches
                val shown = ranked.filter {
                    when (filter) {
                        NoteFilter.PINNED -> it.pinned; NoteFilter.LOOSE -> it.taskId == null
                        NoteFilter.PAGES -> pagesOf(it).isNotEmpty()
                        NoteFilter.TO_LEARN -> it.toLearn
                        else -> true
                    }
                }
                if (shown.isEmpty()) item {
                    if (filter == NoteFilter.TO_LEARN) EmptyState(Icons.Outlined.School, "Nothing to learn",
                        "Mark a note To learn from its menu (or several at once with a long press) to keep it here until you have learned it.")
                    else if (filter == NoteFilter.PAGES) EmptyState(Icons.Outlined.Code, "No notes with pages",
                        "Notes with an attached HTML page (a saved Claude artifact, say) or a linked page source show here, with the page running.")
                    else if (query.isNotBlank()) EmptyState(Icons.Outlined.Search, "Nothing found", "No note contains \"$query\".")
                    else EmptyState(Icons.Outlined.StickyNote2, "No notes", "Keep ideas, formulas and plans here. Notes for a single task live in its notebook.")
                }
                items(shown, key = { it.id }) { n ->
                    val open = { if (selected.isNotEmpty()) toggle(n.id) else nav.navigate(Routes.note(n.id)) }
                    Box(glide()) { NoteCard(n, query, place(n), n.habitId?.let { habitById[it] }?.color, selected = n.id in selected,
                        onLongClick = { toggle(n.id) }, sources = sourcesPerNote[n.id] ?: 0, mistakes = mistakesPerNote[n.id] ?: 0, pages = if (filter == NoteFilter.PAGES) pagesOf(n) else emptyList(),
                        onPage = { (title, path) -> if (!app.focusproject.ui.HtmlViewerActivity.open(context, path, title)) vm.toast("Could not open the page") }) { open() } }
                }
            }
        }
    }
    if (pickTask) TaskPickerDialog(vm, "Attach ${selected.size} note${if (selected.size == 1) "" else "s"} to", onDismiss = { pickTask = false }) { t ->
        pickTask = false; refile(t.id, t.habitId)
    }
    if (pickMistake) MistakePickerDialog(vm, "Attach ${selected.size} note${if (selected.size == 1) "" else "s"} to a mistake", onDismiss = { pickMistake = false }) { m ->
        pickMistake = false
        val ids = selected.toList(); selected = emptySet()
        vm.run { ids.forEach { vm.repo.attachNoteToMistake(m.id, it) }; vm.toast("Attached to ${m.title}") }
    }
    if (pickHabit) HabitPickerDialog(vm, "Attach to a habit", onDismiss = { pickHabit = false }) { h -> pickHabit = false; refile(null, h.id) }
    if (confirmDelete) app.focusproject.ui.ConfirmDelete("${selected.size} note" + if (selected.size == 1) "" else "s", null, onDismiss = { confirmDelete = false }) {
        val ids = selected.toList(); selected = emptySet(); confirmDelete = false
        vm.run { ids.forEach { vm.repo.deleteNote(it) } }
    }
}

@Composable
internal fun NoteCard(n: Note, query: String, taskTitle: String?, color: Long?, selected: Boolean = false, onLongClick: (() -> Unit)? = null,
                      pages: List<Pair<String, String>> = emptyList(), onPage: (Pair<String, String>) -> Unit = {}, sources: Int = 0, mistakes: Int = 0,
                      onClick: () -> Unit) {
    val plain = remember(n.body) { Markdown.plainText(n.body) }
    // Show the part of the note around the search match, with the matching words marked.
    val mark = MaterialTheme.colorScheme.marker
    val snippet = remember(plain, query, mark) { NoteSearch.highlight(NoteSearch.snippet(plain, query), query, mark) }
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).combinedClickable(onClick = onClick, onLongClick = onLongClick),
        colors = if (selected) androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            else androidx.compose.material3.CardDefaults.cardColors()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selected) Icon(Icons.Outlined.CheckCircle, "Selected", Modifier.padding(end = 6.dp).size(18.dp), tint = MaterialTheme.colorScheme.primary)
                if (n.pinned) Icon(Icons.Filled.PushPin, "Pinned", Modifier.padding(end = 6.dp).size(18.dp), tint = MaterialTheme.colorScheme.primary)
                if (n.toLearn) Icon(Icons.Outlined.School, "To learn", Modifier.padding(end = 6.dp).size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
                if (n.cardsMade) Icon(Icons.Outlined.Style, "Flashcards made", Modifier.padding(end = 6.dp).size(18.dp), tint = MaterialTheme.colorScheme.secondary)
                Text(n.title.ifBlank { "Untitled" }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                app.focusproject.ui.LinkDots(sources = sources, mistakes = mistakes, modifier = Modifier.padding(horizontal = 6.dp))
                color?.let { ColorDot(it.asColor()) }
            }
            if (snippet.text.isNotBlank()) Text(snippet, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val pictures = remember(n.body) { Regex("!\\[[^]]*]\\([^)]*\\)").findAll(n.body).count() }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                if (pictures > 0) {
                    Icon(Icons.Outlined.Image, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.outline)
                    Text(" $pictures  ·  ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, maxLines = 1, softWrap = false)
                }
                if (taskTitle != null) {
                    Icon(Icons.AutoMirrored.Outlined.MenuBook, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.outline)
                    HGap(4)
                    // The place shortens with an ellipsis; the date always stays on one line.
                    Text(taskTitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Text("  ·  ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, maxLines = 1, softWrap = false)
                }
                Text(formatDate(n.updatedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, maxLines = 1, softWrap = false)
            }
            // "With pages": the note's first page runs right in the list; the rest are named.
            pages.firstOrNull()?.let { p -> app.focusproject.ui.HtmlPreview(p.second, { onPage(p) }, Modifier.padding(top = 8.dp), height = 180.dp) }
            pages.drop(1).forEach { p ->
                Text(p.first.ifBlank { "Page" }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().clickable { onPage(p) }.padding(top = 6.dp))
            }
        }
    }
}

/** The notebook of one task: all its notes in one place. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotebookScreen(vm: AppViewModel, nav: NavHostController, taskId: String) {
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val times by vm.taskTimes.collectAsStateWithLifecycle()
    val notes by remember(taskId) { vm.repo.dao.observeNotesOfTask(taskId) }.collectAsState(emptyList())
    val task = taskById[taskId]
    val habit = task?.habitId?.let { habitById[it] }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(task?.title ?: "Notebook", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(habit?.name, times[taskId]?.focusMs?.takeIf { it > 0 }?.let { formatDuration(it) + " focused" }).joinToString("  ·  "),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = { IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { nav.navigate(Routes.note("new", taskId)) },
                icon = { Icon(Icons.Outlined.Add, "New note in notebook") }, text = { Text("Note") })
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp)) {
            if (notes.isEmpty()) item {
                EmptyState(Icons.AutoMirrored.Outlined.MenuBook, "This notebook is empty",
                    "Notes here belong to ${task?.title ?: "this task"} only. Write in Markdown or dictate with the microphone.")
            }
            items(notes, key = { it.id }) { n -> Box(glide()) { NoteCard(n, "", null, null) { nav.navigate(Routes.note(n.id)) } } }
        }
    }
}

/** Wraps the selection in [left] and [right]. */
internal fun wrap(v: TextFieldValue, left: String, right: String = left): TextFieldValue {
    val s = v.selection.min; val e = v.selection.max
    val text = v.text.substring(0, s) + left + v.text.substring(s, e) + right + v.text.substring(e)
    return TextFieldValue(text, if (s == e) TextRange(s + left.length) else TextRange(s + left.length, e + left.length))
}

internal fun linePrefix(v: TextFieldValue, prefix: String): TextFieldValue {
    val start = v.text.lastIndexOf('\n', (v.selection.min - 1).coerceAtLeast(0)).let { if (it < 0 || v.selection.min == 0) 0 else it + 1 }
    val text = v.text.substring(0, start) + prefix + v.text.substring(start)
    return TextFieldValue(text, TextRange(v.selection.start + prefix.length, v.selection.end + prefix.length))
}

/** The notes a page looks at, those found in them, and their most used tags. */
private class NoteList(val notes: List<Note>, val found: List<Note>, val tags: List<String>) {
    companion object {
        fun of(notes: List<Note>, query: String) = NoteList(notes, NoteSearch.rank(notes, query), notes.flatMap { Markdown.tags(it.body) }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(12).map { it.key })
    }
}

/** Searching notes: every word must appear, title matches come first. */
internal object NoteSearch {
    fun words(query: String) = query.trim().split(Regex("\\s+")).filter { it.isNotBlank() }

    fun rank(notes: List<Note>, query: String): List<Note> {
        val w = words(query)
        if (w.isEmpty()) return notes
        return notes.filter { n -> w.all { n.title.contains(it, true) || n.body.contains(it, true) } }
            .sortedWith(compareByDescending<Note> { n -> w.count { n.title.contains(it, true) } }.thenByDescending { it.pinned }.thenByDescending { it.updatedAt })
    }

    fun snippet(plain: String, query: String): String {
        val i = words(query).map { plain.indexOf(it, ignoreCase = true) }.filter { it >= 0 }.minOrNull() ?: return plain
        val from = (i - 60).coerceAtLeast(0)
        return (if (from > 0) "..." else "") + plain.substring(from, (i + 180).coerceAtMost(plain.length))
    }

    fun highlight(text: String, query: String, color: androidx.compose.ui.graphics.Color) = androidx.compose.ui.text.buildAnnotatedString {
        append(text)
        words(query).forEach { w ->
            var at = text.indexOf(w, ignoreCase = true)
            while (at >= 0) {
                addStyle(androidx.compose.ui.text.SpanStyle(background = color), at, at + w.length)
                at = text.indexOf(w, at + w.length, ignoreCase = true)
            }
        }
    }
}
