package app.focusproject.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.data.Note
import app.focusproject.data.newId
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ColorDot
import app.focusproject.ui.EmptyState
import app.focusproject.ui.Routes
import app.focusproject.ui.asColor
import app.focusproject.ui.backOrHome
import app.focusproject.ui.formatDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.emptyFlow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(vm: AppViewModel, nav: NavHostController) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val notes by remember(project?.id) { project?.let { vm.repo.dao.observeNotes(it.id) } ?: emptyFlow() }.collectAsState(emptyList())
    val habitById by vm.habitById.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { TopAppBar(title = { Text("Notes") }) },
        floatingActionButton = {
            if (project != null) FloatingActionButton(onClick = { nav.navigate(Routes.note("new")) }) { Icon(Icons.Outlined.Add, "New note") }
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
            if (notes.isEmpty()) item { EmptyState(Icons.Outlined.StickyNote2, "No notes", "Keep ideas, formulas and plans for this project here.") }
            items(notes, key = { it.id }) { n ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { nav.navigate(Routes.note(n.id)) }) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (n.pinned) { Icon(Icons.Filled.PushPin, "Pinned", Modifier.padding(end = 6.dp), tint = MaterialTheme.colorScheme.primary) }
                            Text(n.title.ifBlank { "Untitled" }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            n.habitId?.let { habitById[it] }?.let { ColorDot(it.color.asColor()) }
                        }
                        if (n.body.isNotBlank()) Text(n.body, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(formatDate(n.updatedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }
    }
}

/** Note editor. Saves automatically half a second after each change. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorScreen(vm: AppViewModel, nav: NavHostController, noteId: String) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val habits by vm.habits.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val id = remember { if (noteId == "new") newId() else noteId }
    var loaded by remember { mutableStateOf(noteId == "new") }
    var original by remember { mutableStateOf<Note?>(null) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var pinned by remember { mutableStateOf(false) }
    var habitId by remember { mutableStateOf<String?>(null) }
    var habitMenu by remember { mutableStateOf(false) }

    LaunchedEffect(noteId) {
        if (noteId != "new") vm.repo.dao.note(noteId)?.let { n ->
            original = n; title = n.title; body = n.body; pinned = n.pinned; habitId = n.habitId
        }
        loaded = true
    }
    LaunchedEffect(title, body, pinned, habitId, loaded) {
        if (!loaded) return@LaunchedEffect
        val p = original?.projectId ?: project?.id ?: return@LaunchedEffect
        if (original == null && title.isBlank() && body.isBlank()) return@LaunchedEffect
        if (original != null && original!!.title == title && original!!.body == body && original!!.pinned == pinned && original!!.habitId == habitId) return@LaunchedEffect
        delay(500)
        val n = (original ?: Note(id = id, projectId = p, title = title)).copy(title = title, body = body, pinned = pinned, habitId = habitId)
        vm.repo.saveNote(n)
        original = n
    }

    // Leaving the screen saves immediately, so the last keystrokes are never lost.
    val latest by androidx.compose.runtime.rememberUpdatedState(arrayOf(title, body, pinned, habitId, original, project?.id, loaded))
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            val (t, b, pin, hid, orig, pid, ok) = latest
            if (ok != true) return@onDispose
            val o = orig as Note?
            val projectId = o?.projectId ?: pid as String? ?: return@onDispose
            if (o == null && (t as String).isBlank() && (b as String).isBlank()) return@onDispose
            if (o != null && o.title == t && o.body == b && o.pinned == pin && o.habitId == hid) return@onDispose
            val n = (o ?: Note(id = id, projectId = projectId, title = t as String))
                .copy(title = t as String, body = b as String, pinned = pin as Boolean, habitId = hid as String?)
            vm.app.appScope.launch { vm.repo.saveNote(n) }
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = {},
            navigationIcon = { IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
            actions = {
                IconButton(onClick = { pinned = !pinned }) { Icon(if (pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, "Pin") }
                if (original != null) IconButton(onClick = { vm.run { vm.repo.deleteNote(id); nav.backOrHome() } }) { Icon(Icons.Outlined.Delete, "Delete") }
            },
        )
    }) { pad ->
        val clear = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
        )
        Column(Modifier.padding(pad).fillMaxSize().imePadding()) {
            Box(Modifier.padding(horizontal = 16.dp)) {
                AssistChip(onClick = { habitMenu = true }, label = { Text(habitId?.let { habitById[it]?.name } ?: "Link to a habit") },
                    leadingIcon = habitId?.let { habitById[it] }?.let { h -> { ColorDot(h.color.asColor()) } })
                DropdownMenu(habitMenu, { habitMenu = false }) {
                    DropdownMenuItem(text = { Text("No habit") }, onClick = { habitId = null; habitMenu = false })
                    habits.forEach { h -> DropdownMenuItem(text = { Text(h.name) }, onClick = { habitId = h.id; habitMenu = false }) }
                }
            }
            TextField(title, { title = it }, placeholder = { Text("Title") }, textStyle = MaterialTheme.typography.headlineSmall,
                colors = clear, modifier = Modifier.fillMaxWidth())
            TextField(body, { body = it }, placeholder = { Text("Write here") }, textStyle = MaterialTheme.typography.bodyLarge,
                colors = clear, modifier = Modifier.fillMaxWidth().weight(1f))
        }
    }
}

private operator fun <T> Array<T>.component6(): T = this[5]
private operator fun <T> Array<T>.component7(): T = this[6]
