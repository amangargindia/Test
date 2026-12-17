package app.focusproject.ui.screens

import androidx.compose.material3.TextButton
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.Style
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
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

private enum class NoteFilter(val label: String) { ALL("All"), PINNED("Pinned"), NOTEBOOKS("Task notebooks"), LOOSE("Not in a task") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(vm: AppViewModel, nav: NavHostController) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val all by remember { vm.repo.dao.observeAllNotes() }.collectAsState(emptyList())
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val query by vm.noteSearch.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf(NoteFilter.ALL) }

    // Searching looks through every project; browsing shows the active one.
    val scoped = if (query.isNotBlank()) all else all.filter { it.projectId == project?.id }
    val matches = scoped.filter { n -> query.isBlank() || n.title.contains(query, true) || n.body.contains(query, true) }
    val tags = remember(scoped) { scoped.flatMap { Markdown.tags(it.body) }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(12).map { it.key } }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Notes") }, actions = {
                if (project != null) IconButton(onClick = { nav.navigate(Routes.note("new", ai = true)) }) { Icon(Icons.Outlined.AutoAwesome, "Write a note with AI") }
            })
        },
        floatingActionButton = {
            if (project != null) FloatingActionButton(onClick = { nav.navigate(Routes.note("new")) }) { Icon(Icons.Outlined.Add, "New note") }
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp)) {
            item {
                OutlinedTextField(query, { vm.noteSearch.value = it }, placeholder = { Text("Search all notes") }, singleLine = true,
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { vm.noteSearch.value = "" }) { Icon(Icons.Outlined.Close, "Clear search") } },
                    modifier = Modifier.fillMaxWidth())
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NoteFilter.entries.forEach { f -> FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) }) }
                    tags.forEach { t -> AssistChip(onClick = { vm.noteSearch.value = "#$t" }, label = { Text("#$t") }) }
                }
            }
            if (filter == NoteFilter.NOTEBOOKS) {
                val books = matches.filter { it.taskId != null }.groupBy { it.taskId!! }.entries.sortedByDescending { e -> e.value.maxOf { it.updatedAt } }
                if (books.isEmpty()) item { EmptyState(Icons.AutoMirrored.Outlined.MenuBook, "No task notebooks yet", "Tap the notebook icon beside a task in Plan to start one.") }
                items(books, key = { it.key }) { (taskId, notes) ->
                    val task = taskById[taskId]
                    val habit = task?.habitId?.let { habitById[it] }
                    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { nav.navigate(Routes.task(taskId)) }) {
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
                val shown = matches.filter {
                    when (filter) { NoteFilter.PINNED -> it.pinned; NoteFilter.LOOSE -> it.taskId == null; else -> true }
                }
                if (shown.isEmpty()) item {
                    if (query.isNotBlank()) EmptyState(Icons.Outlined.Search, "Nothing found", "No note contains \"$query\".")
                    else EmptyState(Icons.Outlined.StickyNote2, "No notes", "Keep ideas, formulas and plans here. Notes for a single task live in its notebook.")
                }
                items(shown, key = { it.id }) { n -> NoteCard(n, query, taskById[n.taskId ?: ""]?.title, n.habitId?.let { habitById[it] }?.color) { nav.navigate(Routes.note(n.id)) } }
            }
        }
    }
}

@Composable
internal fun NoteCard(n: Note, query: String, taskTitle: String?, color: Long?, onClick: () -> Unit) {
    val plain = remember(n.body) { Markdown.plainText(n.body) }
    // Show the part of the note around the search match.
    val snippet = if (query.isNotBlank()) plain.indexOf(query, ignoreCase = true).takeIf { it >= 0 }?.let { i ->
        val from = (i - 60).coerceAtLeast(0)
        (if (from > 0) "..." else "") + plain.substring(from, (i + query.length + 120).coerceAtMost(plain.length))
    } ?: plain else plain
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (n.pinned) Icon(Icons.Filled.PushPin, "Pinned", Modifier.padding(end = 6.dp).size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Text(n.title.ifBlank { "Untitled" }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                color?.let { ColorDot(it.asColor()) }
            }
            if (snippet.isNotBlank()) Text(snippet, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                if (taskTitle != null) {
                    Icon(Icons.AutoMirrored.Outlined.MenuBook, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.outline)
                    HGap(4)
                    Text(taskTitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    Text("  ·  ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                }
                Text(formatDate(n.updatedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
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
            items(notes, key = { it.id }) { n -> NoteCard(n, "", null, null) { nav.navigate(Routes.note(n.id)) } }
        }
    }
}

/**
 * Markdown note editor. Saves half a second after each change and again when leaving.
 * Edit shows the source with a formatting bar and dictation; Read renders it, with ticking
 * checkboxes, note links and link previews.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorScreen(vm: AppViewModel, nav: NavHostController, noteId: String, newTaskId: String? = null, newTitle: String? = null,
                     startVoice: Boolean = false, startAi: Boolean = false) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Saveable, so coming back from another screen finds the same new note rather than a blank one.
    val id = rememberSaveable { if (noteId == "new") newId() else noteId }
    var loaded by remember { mutableStateOf(false) }
    var original by remember { mutableStateOf<Note?>(null) }
    var title by remember { mutableStateOf(newTitle ?: "") }
    var body by remember { mutableStateOf(TextFieldValue("")) }
    var pinned by remember { mutableStateOf(false) }
    var taskId by remember { mutableStateOf(newTaskId) }
    var reading by remember { mutableStateOf(false) }
    var pickTask by remember { mutableStateOf(false) }
    val dictation = remember { DictationState() }
    var aiOpen by rememberSaveable { mutableStateOf(startAi) }
    /** The note as it was before AI text went in, until the user edits again. */
    var beforeAi by remember { mutableStateOf<Pair<String, String>?>(null) }

    LaunchedEffect(id) {
        vm.repo.dao.note(id)?.let { n ->
            original = n; title = n.title; body = TextFieldValue(n.body); pinned = n.pinned; taskId = n.taskId
            reading = n.body.isNotBlank()
        }
        loaded = true
    }

    fun build(o: Note?, t: String, b: String, pin: Boolean, tid: String?, pid: String?): Note? {
        val task = tid?.let { taskById[it] }
        val projectId = o?.projectId ?: task?.projectId ?: pid ?: return null
        return (o ?: Note(id = id, projectId = projectId, title = t)).copy(
            title = t, body = b, pinned = pin, taskId = tid,
            habitId = task?.habitId ?: o?.habitId, phaseId = task?.phaseId ?: o?.phaseId,
        )
    }
    fun changed(o: Note?, t: String, b: String, pin: Boolean) =
        if (o == null) t.isNotBlank() || b.isNotBlank() else o.title != t || o.body != b || o.pinned != pin

    LaunchedEffect(title, body.text, pinned, loaded) {
        if (!loaded || !changed(original, title, body.text, pinned)) return@LaunchedEffect
        delay(500)
        build(original, title, body.text, pinned, taskId, project?.id)?.let { vm.repo.saveNote(it); original = it }
    }
    // Leaving the screen saves at once, so the last keystrokes are never lost.
    val latest by rememberUpdatedState(Snapshot(title, body.text, pinned, taskId, original, project?.id, loaded))
    DisposableEffect(Unit) {
        onDispose {
            val l = latest
            if (!l.loaded || !changed(l.original, l.title, l.body, l.pinned)) return@onDispose
            build(l.original, l.title, l.body, l.pinned, l.taskId, l.projectId)?.let { n -> vm.app.appScope.launch { vm.repo.saveNote(n) } }
        }
    }

    fun openNoteLink(t: String) = vm.run {
        val target = vm.repo.dao.noteByTitle(t)
        if (target != null) nav.navigate(Routes.note(target.id)) else nav.navigate(Routes.note("new", taskId, t))
    }

    Scaffold(topBar = {
        TopAppBar(
            title = {
                val t = taskId?.let { taskById[it] }
                if (t != null) AssistChip(onClick = { nav.navigate(Routes.task(t.id)) }, label = { Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.MenuBook, null, Modifier.size(18.dp)) })
                else AssistChip(onClick = { pickTask = true }, label = { Text("Attach to a task") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.MenuBook, null, Modifier.size(18.dp)) })
            },
            navigationIcon = { IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
            actions = {
                IconButton(onClick = { aiOpen = true }) { Icon(Icons.Outlined.AutoAwesome, "Write with AI") }
                IconButton(onClick = { reading = !reading }) {
                    Icon(if (reading) Icons.Outlined.Edit else Icons.Outlined.Visibility, if (reading) "Edit" else "Read")
                }
                IconButton(onClick = {
                    val sel = body.text.substring(body.selection.min, body.selection.max).trim()
                    val front = sel.ifBlank { title }.take(300)
                    vm.run {
                        // The card links back to this note, so save it first.
                        build(original, title, body.text, pinned, taskId, project?.id)?.let { vm.repo.saveNote(it); original = it }
                        nav.navigate(Routes.card(null, "new", taskId, original?.id ?: id, front))
                    }
                }) { Icon(Icons.Outlined.Style, "Make a flashcard") }
                IconButton(onClick = { pinned = !pinned }) { Icon(if (pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, "Pin") }
                IconButton(onClick = {
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/markdown")
                        .putExtra(android.content.Intent.EXTRA_SUBJECT, title).putExtra(android.content.Intent.EXTRA_TEXT, "# $title\n\n${body.text}")
                    context.startActivity(android.content.Intent.createChooser(send, "Share note"))
                }) { Icon(Icons.Outlined.Share, "Share") }
                if (original != null) IconButton(onClick = { vm.run { vm.repo.deleteNote(id); nav.backOrHome() } }) { Icon(Icons.Outlined.Delete, "Delete") }
            },
        )
    }) { pad ->
        val clear = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
        )
        Column(Modifier.padding(pad).fillMaxSize().imePadding()) {
            TextField(title, { title = it }, placeholder = { Text("Title") }, textStyle = MaterialTheme.typography.headlineSmall,
                colors = clear, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            beforeAi?.let { (t, b) ->
                Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Written with AI. Check it before you rely on it.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { title = t; body = TextFieldValue(b); beforeAi = null }) { Text("Undo") }
                        TextButton(onClick = { beforeAi = null }) { Text("Keep") }
                    }
                }
            }
            if (reading) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    if (body.text.isBlank()) Text("Empty. Tap the pencil to write.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MarkdownView(body.text, previews = if (vm.app.prefs.linkPreviews) vm.app.links else null,
                        onToggle = { line -> body = body.copy(text = Markdown.toggleCheck(body.text, line)) },
                        onNoteLink = { openNoteLink(it) },
                        onTag = { vm.noteSearch.value = "#$it"; nav.navigate(Routes.NOTES) { popUpTo(Routes.HOME) } })
                }
            } else {
                FormatBar(dictation, startVoice, onError = { vm.toast(it) }, onDictated = { phrase ->
                    val (t, c) = insertPhrase(body.text, body.selection.end, phrase)
                    body = TextFieldValue(t, TextRange(c))
                }) { edit -> body = edit(body) }
                if (dictation.partial.isNotBlank()) Text(dictation.partial, style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                TextField(body, { body = it }, placeholder = { Text("Write in Markdown: # heading, **bold**, - [ ] to-do, [[another note]], #tag") },
                    textStyle = MaterialTheme.typography.bodyLarge, colors = clear, modifier = Modifier.fillMaxWidth().weight(1f),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            }
            HorizontalDivider()
            val words = remember(body.text) { Markdown.plainText(body.text).split(' ').count { it.isNotBlank() } }
            Text("$words words" + if (original != null) "  ·  saved" else "", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        }
    }
    if (aiOpen) AiNoteDialog(
        title = title, body = body.text, topic = taskId?.let { taskById[it]?.title },
        onSetup = { aiOpen = false; nav.navigate(Routes.AI_CARDS) },
        onDismiss = { aiOpen = false },
    ) { newTitle, markdown, replace ->
        aiOpen = false
        beforeAi = title to body.text
        val text = if (replace || body.text.isBlank()) markdown else body.text.trimEnd() + "\n\n" + markdown
        body = TextFieldValue(text, TextRange(text.length))
        if (newTitle.isNotBlank() && (title.isBlank() || replace)) title = newTitle
        reading = true
    }
    if (pickTask) TaskPickerDialog(vm, "Attach this note to", onDismiss = { pickTask = false }) { t ->
        pickTask = false
        taskId = t.id
        vm.run { build(original, title.ifBlank { "Untitled" }, body.text, pinned, t.id, project?.id)?.let { vm.repo.saveNote(it); original = it } }
    }
}

private data class Snapshot(val title: String, val body: String, val pinned: Boolean, val taskId: String?, val original: Note?, val projectId: String?, val loaded: Boolean)

/** Formatting buttons that wrap the selection or start a line, plus the dictation button. */
@Composable
private fun FormatBar(dictation: DictationState, startVoice: Boolean, onError: (String) -> Unit, onDictated: (String) -> Unit, apply: ((TextFieldValue) -> TextFieldValue) -> Unit) {
    Surface(tonalElevation = 2.dp) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            MicButton(dictation, onError, startVoice, onDictated)
            IconButton(onClick = { apply { wrap(it, "**") } }) { Icon(Icons.Outlined.FormatBold, "Bold") }
            IconButton(onClick = { apply { wrap(it, "*") } }) { Icon(Icons.Outlined.FormatItalic, "Italic") }
            IconButton(onClick = { apply { linePrefix(it, "## ") } }) { Icon(Icons.Outlined.Title, "Heading") }
            IconButton(onClick = { apply { linePrefix(it, "- ") } }) { Icon(Icons.AutoMirrored.Outlined.FormatListBulleted, "Bullet list") }
            IconButton(onClick = { apply { linePrefix(it, "- [ ] ") } }) { Icon(Icons.Outlined.CheckBox, "Checkbox") }
            IconButton(onClick = { apply { linePrefix(it, "> ") } }) { Icon(Icons.Outlined.FormatQuote, "Quote") }
            IconButton(onClick = { apply { wrap(it, "`") } }) { Icon(Icons.Outlined.Code, "Code") }
            IconButton(onClick = { apply { wrap(it, "[", "](https://)") } }) { Icon(Icons.Outlined.InsertLink, "Link") }
            IconButton(onClick = { apply { wrap(it, "[[", "]]") } }) { Icon(Icons.AutoMirrored.Outlined.MenuBook, "Link to a note") }
        }
    }
}

private fun wrap(v: TextFieldValue, left: String, right: String = left): TextFieldValue {
    val s = v.selection.min; val e = v.selection.max
    val text = v.text.substring(0, s) + left + v.text.substring(s, e) + right + v.text.substring(e)
    return TextFieldValue(text, if (s == e) TextRange(s + left.length) else TextRange(s + left.length, e + left.length))
}

private fun linePrefix(v: TextFieldValue, prefix: String): TextFieldValue {
    val start = v.text.lastIndexOf('\n', (v.selection.min - 1).coerceAtLeast(0)).let { if (it < 0 || v.selection.min == 0) 0 else it + 1 }
    val text = v.text.substring(0, start) + prefix + v.text.substring(start)
    return TextFieldValue(text, TextRange(v.selection.start + prefix.length, v.selection.end + prefix.length))
}
