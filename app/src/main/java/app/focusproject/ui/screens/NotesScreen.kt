package app.focusproject.ui.screens

import app.focusproject.ui.ConfirmDelete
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
    val matches = remember(scoped, query) { NoteSearch.rank(scoped, query) }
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
    // Show the part of the note around the search match, with the matching words marked.
    val mark = MaterialTheme.colorScheme.tertiaryContainer
    val snippet = remember(plain, query, mark) { NoteSearch.highlight(NoteSearch.snippet(plain, query), query, mark) }
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (n.pinned) Icon(Icons.Filled.PushPin, "Pinned", Modifier.padding(end = 6.dp).size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Text(n.title.ifBlank { "Untitled" }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                color?.let { ColorDot(it.asColor()) }
            }
            if (snippet.text.isNotBlank()) Text(snippet, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis,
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
