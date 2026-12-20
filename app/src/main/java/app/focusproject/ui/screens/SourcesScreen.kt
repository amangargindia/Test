package app.focusproject.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import app.focusproject.ui.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.data.Source
import app.focusproject.data.SourceKind
import app.focusproject.data.SourceLink
import app.focusproject.data.SourceTarget
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.EmptyState
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import java.io.File

/** Source files live in the app's own storage, so they stay when the original is moved or deleted. */
object SourceFiles {
    fun dir(context: Context) = File(context.filesDir, "sources").apply { mkdirs() }

    /** Copies a picked document in; returns the stored name, its display name and its type. */
    fun copyIn(context: Context, uri: Uri, sourceId: String): Triple<String, String, String> {
        val cr = context.contentResolver
        val display = runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: "file"
        val mime = cr.getType(uri) ?: "application/octet-stream"
        val ext = display.substringAfterLast('.', "").take(8).filter { it.isLetterOrDigit() }.ifBlank { if (mime == "application/pdf") "pdf" else "bin" }
        val name = "$sourceId.$ext"
        cr.openInputStream(uri)!!.use { input -> File(dir(context), name).outputStream().use { input.copyTo(it) } }
        return Triple(name, display, mime)
    }

    /** True when the source is an HTML file that runs in the app's own viewer. */
    fun isPage(s: Source) = s.file.isNotBlank() && app.focusproject.ui.HtmlViewerActivity.isHtml(s.file, s.mime)

    fun open(context: Context, s: Source): Boolean = runCatching {
        if (isPage(s)) return app.focusproject.ui.HtmlViewerActivity.open(context, "sources/${s.file}", s.title)
        val intent = if (s.file.isNotBlank()) {
            val f = File(dir(context), s.file)
            val uri = FileProvider.getUriForFile(context, context.packageName + ".exports", f)
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, s.mime.ifBlank { "*/*" }).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else Intent(Intent.ACTION_VIEW, Uri.parse(s.url))
        context.startActivity(Intent.createChooser(intent, s.title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    fun size(context: Context, s: Source): Long = if (s.file.isBlank()) 0 else File(dir(context), s.file).length()
}

fun sourceIcon(kind: String): ImageVector = when (kind) {
    SourceKind.PDF -> Icons.Outlined.PictureAsPdf
    SourceKind.VIDEO -> Icons.Outlined.PlayCircle
    SourceKind.ARTICLE -> Icons.AutoMirrored.Outlined.Article
    SourceKind.BOOK -> Icons.AutoMirrored.Outlined.MenuBook
    SourceKind.PAGE -> Icons.Outlined.Code
    else -> Icons.Outlined.LibraryBooks
}

/** The Sources tab of Notes: long-term references, kept apart from your notes. */
@Composable
fun SourcesPane(vm: AppViewModel, nav: NavHostController, query: String, adding: Boolean, onAddingDone: () -> Unit) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val sources by vm.sources.collectAsStateWithLifecycle()
    val allNotesForLinks by remember { vm.repo.dao.observeAllNotes() }.collectAsState(emptyList())
    val noteById = remember(allNotesForLinks) { allNotesForLinks.filter { it.deletedAt == null }.associateBy { it.id } }
    val links by vm.sourceLinks.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    var kind by remember { mutableStateOf<String?>(null) }
    var toLearnOnly by remember { mutableStateOf(false) }
    val allPaneMistakes by vm.mistakes.collectAsStateWithLifecycle()
    val paneMistakes = remember(allPaneMistakes) { allPaneMistakes.filter { it.deletedAt == null }.associateBy { it.id } }
    var editing by remember { mutableStateOf<Source?>(null) }
    val context = LocalContext.current
    val q = query.trim().lowercase()
    val shown = sources.filter { s ->
        (q.isNotEmpty() || s.projectId == project?.id) && (kind == null || s.kind == kind) && (!toLearnOnly || s.toLearn) &&
            (q.isEmpty() || listOf(s.title, s.author, s.description, s.url).any { q in it.lowercase() })
    }
    Column {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(kind == null && !toLearnOnly, { kind = null; toLearnOnly = false }, label = { Text("All") })
            FilterChip(toLearnOnly, { toLearnOnly = !toLearnOnly }, label = { Text("To learn") }, leadingIcon = { Icon(Icons.Outlined.School, null, Modifier.size(16.dp)) })
            SourceKind.all.forEach { k -> FilterChip(kind == k, { kind = if (kind == k) null else k }, label = { Text(SourceKind.label(k)) },
                leadingIcon = { Icon(sourceIcon(k), null, Modifier.size(16.dp)) }) }
        }
        if (shown.isEmpty()) EmptyState(Icons.Outlined.LibraryBooks, if (q.isNotEmpty()) "No source found" else "No sources yet",
            "Sources are the references you study from: PDFs, YouTube videos, articles, textbooks and HTML pages such as saved Claude artifacts, which run inside the app. Add one with the plus button and link it to habits or tasks.")
        shown.forEach { s ->
            val linked = links.filter { it.sourceId == s.id }.mapNotNull { l ->
                when (l.targetType) {
                    SourceTarget.HABIT -> habitById[l.targetId]?.name
                    SourceTarget.TASK -> taskById[l.targetId]?.title
                    SourceTarget.NOTE -> noteById[l.targetId]?.let { "Note: " + it.title.ifBlank { "Untitled" } }
                    SourceTarget.MISTAKE -> paneMistakes[l.targetId]?.let { "Mistake: " + it.title }
                    else -> null
                }
            }
            val mine = links.filter { it.sourceId == s.id }
            SourceCard(s, linked, notes = mine.count { it.targetType == SourceTarget.NOTE && it.targetId in noteById },
                mistakes = mine.count { it.targetType == SourceTarget.MISTAKE && it.targetId in paneMistakes },
                onOpen = { if (!SourceFiles.open(context, s)) vm.toast("No app here can open it") }, onShow = { nav.navigate(sourceRoute(s.id)) })
        }
    }
    if (adding && project != null) SourceDialog(vm, null, project!!.id) { onAddingDone() }
    editing?.let { s -> SourceDialog(vm, s, s.projectId) { editing = null } }
}

@Composable
private fun SourceCard(s: Source, linked: List<String>, notes: Int, mistakes: Int, onOpen: () -> Unit, onShow: () -> Unit) {
    // Tap: the source's page, with what it is linked to a swipe away. The button opens the file or link itself.
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onShow)) {
        Row(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(sourceIcon(s.kind), null, tint = MaterialTheme.colorScheme.primary)
            HGap(12)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (s.starred) { Icon(Icons.Outlined.Star, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.tertiary); HGap(4) }
                    if (s.toLearn) { Icon(Icons.Outlined.School, "To learn", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.tertiary); HGap(4) }
                    Text(s.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    app.focusproject.ui.LinkDots(mistakes = mistakes, notes = notes, modifier = Modifier.padding(start = 8.dp))
                }
                Text(listOfNotNull(SourceKind.label(s.kind), s.author.ifBlank { null },
                    if (SourceFiles.isPage(s)) "runs in the app" else if (s.file.isNotBlank()) "file" else Uri.parse(s.url).host).joinToString("  ·  "),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (s.description.isNotBlank()) Text(s.description, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (SourceFiles.isPage(s)) app.focusproject.ui.HtmlPreview("sources/${s.file}", onOpen, Modifier.padding(top = 8.dp, end = 10.dp), height = 180.dp)
                if (linked.isNotEmpty()) Text("Linked: " + linked.joinToString(", "), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onOpen) { Icon(Icons.Outlined.OpenInNew, "Open ${s.title}") }
        }
    }
}

/** Adds or edits a source: a link or a file, what it is, and the habits and tasks it is for. */
@Composable
fun SourceDialog(vm: AppViewModel, existing: Source?, projectId: String, presetHabit: String? = null, presetTask: String? = null, presetMistake: String? = null,
                 presetNote: String? = null, onDone: () -> Unit) {
    val context = LocalContext.current
    val links by vm.sourceLinks.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val id = remember { existing?.id ?: app.focusproject.data.newId() }
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var url by remember { mutableStateOf(existing?.url ?: "") }
    var kind by remember { mutableStateOf(existing?.kind ?: SourceKind.ARTICLE) }
    var kindTouched by remember { mutableStateOf(existing != null) }
    var author by remember { mutableStateOf(existing?.author ?: "") }
    var description by remember { mutableStateOf(existing?.description ?: "") }
    var starred by remember { mutableStateOf(existing?.starred ?: false) }
    var toLearn by remember { mutableStateOf(existing?.toLearn ?: false) }
    var file by remember { mutableStateOf(existing?.file ?: "") }
    var mime by remember { mutableStateOf(existing?.mime ?: "") }
    var fileLabel by remember { mutableStateOf(if (existing?.file?.isNotBlank() == true) "Attached file" else "") }
    val current = remember(links) { links.filter { it.sourceId == id } }
    var habits by remember { mutableStateOf(current.filter { it.targetType == SourceTarget.HABIT }.map { it.targetId }.toSet() + listOfNotNull(presetHabit)) }
    var tasks by remember { mutableStateOf(current.filter { it.targetType == SourceTarget.TASK }.map { it.targetId }.toSet() + listOfNotNull(presetTask)) }
    var notes by remember { mutableStateOf(current.filter { it.targetType == SourceTarget.NOTE }.map { it.targetId }.toSet() + listOfNotNull(presetNote)) }
    var mistakes by remember { mutableStateOf(current.filter { it.targetType == SourceTarget.MISTAKE }.map { it.targetId }.toSet() + listOfNotNull(presetMistake)) }
    val allMistakes by vm.mistakes.collectAsStateWithLifecycle()
    val mistakeById = remember(allMistakes) { allMistakes.filter { it.deletedAt == null }.associateBy { it.id } }
    var pickNote by remember { mutableStateOf(false) }
    var pickMistake by remember { mutableStateOf(false) }
    val allNotes by remember { vm.repo.dao.observeAllNotes() }.collectAsState(emptyList())
    val noteById = remember(allNotes) { allNotes.filter { it.deletedAt == null }.associateBy { it.id } }
    var pickHabit by remember { mutableStateOf(false) }
    var pickTask by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { SourceFiles.copyIn(context, uri, id) }.onSuccess { (name, display, m) ->
            file = name; mime = m; fileLabel = display
            if (title.isBlank()) title = display.substringBeforeLast('.')
            if (!kindTouched) kind = if (app.focusproject.ui.HtmlViewerActivity.isHtml(display, m)) SourceKind.PAGE else if (m == "application/pdf") SourceKind.PDF else if (m.startsWith("video")) SourceKind.VIDEO else SourceKind.BOOK
        }.onFailure { vm.toast("Could not copy the file: ${it.message}") }
    }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(if (existing == null) "New source" else "Source") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.OutlinedTextField(url, { url = it; if (!kindTouched && file.isBlank()) kind = SourceKind.guess(it) }, Modifier.fillMaxWidth(),
                    label = { Text("Link (YouTube, article, PDF...)") }, singleLine = true, leadingIcon = { Icon(Icons.Outlined.Link, null) })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Icon(Icons.Outlined.AttachFile, null); HGap(6); Text(if (file.isBlank()) "Upload a file" else "Replace file") }
                    HGap(8)
                    if (file.isNotBlank()) Text(fileLabel, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Title") }, singleLine = true)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SourceKind.all.forEach { k -> FilterChip(kind == k, { kind = k; kindTouched = true }, label = { Text(SourceKind.label(k)) },
                        leadingIcon = { Icon(sourceIcon(k), null, Modifier.size(16.dp)) }) }
                }
                OutlinedTextField(author, { author = it }, Modifier.fillMaxWidth(), label = { Text("Author or channel (optional)") }, singleLine = true)
                OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(), label = { Text("What it is for (optional)") },
                    placeholder = { Text("Chapters to read, timestamps, why it matters") }, minLines = 2, maxLines = 5)
                Row(Modifier.clickable { starred = !starred }, verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (starred) Icons.Outlined.Star else Icons.Outlined.StarOutline, null, tint = MaterialTheme.colorScheme.tertiary); HGap(6)
                    Text(if (starred) "Key source" else "Mark as a key source", style = MaterialTheme.typography.bodyMedium)
                }
                Row(Modifier.clickable { toLearn = !toLearn }, verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(toLearn, { toLearn = it })
                    Text("To learn", style = MaterialTheme.typography.bodyMedium)
                }
                Text("Linked to", style = MaterialTheme.typography.labelLarge)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    habits.forEach { h -> InputChip(true, { habits = habits - h }, label = { Text(habitById[h]?.name ?: "Habit") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.MenuBook, null, Modifier.size(16.dp)) },
                        trailingIcon = { Icon(Icons.Outlined.Close, "Unlink", Modifier.size(16.dp)) }) }
                    tasks.forEach { t -> InputChip(true, { tasks = tasks - t }, label = { Text(taskById[t]?.title ?: "Task", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Outlined.TaskAlt, null, Modifier.size(16.dp)) },
                        trailingIcon = { Icon(Icons.Outlined.Close, "Unlink", Modifier.size(16.dp)) }) }
                    mistakes.filter { it in mistakeById }.forEach { m -> InputChip(true, { mistakes = mistakes - m }, label = { Text(mistakeById[m]?.title ?: "Mistake", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Outlined.ReportProblem, null, Modifier.size(16.dp)) },
                        trailingIcon = { Icon(Icons.Outlined.Close, "Unlink", Modifier.size(16.dp)) }) }
                    notes.filter { it in noteById }.forEach { n -> InputChip(true, { notes = notes - n }, label = { Text(noteById[n]?.title?.ifBlank { "Untitled" } ?: "Note", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Outlined.Description, null, Modifier.size(16.dp)) },
                        trailingIcon = { Icon(Icons.Outlined.Close, "Unlink", Modifier.size(16.dp)) }) }
                }
                Row {
                    TextButton(onClick = { pickHabit = true }) { Icon(Icons.Outlined.Add, null); Text("Habit") }
                    TextButton(onClick = { pickTask = true }) { Icon(Icons.Outlined.Add, null); Text("Task") }
                    TextButton(onClick = { pickNote = true }) { Icon(Icons.Outlined.Add, null); Text("Note") }
                    TextButton(onClick = { pickMistake = true }) { Icon(Icons.Outlined.Add, null); Text("Mistake") }
                }
                if (existing != null) TextButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error); HGap(6)
                    Text("Delete source", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && (url.isNotBlank() || file.isNotBlank()), onClick = {
                val s = (existing ?: Source(id = id, projectId = projectId, title = title)).copy(title = title, url = url, kind = kind, author = author,
                    description = description, starred = starred, file = file, mime = mime, toLearn = toLearn)
                onDone()
                vm.run { vm.repo.saveSource(s, habits, tasks,
                    // Links to deleted mistakes stay, as for notes.
                    mistakeIds = mistakes + current.filter { it.targetType == SourceTarget.MISTAKE && it.targetId !in mistakeById }.map { it.targetId },
                    // Links to deleted notes stay, so restoring a note brings its sources back.
                    noteIds = notes + current.filter { it.targetType == SourceTarget.NOTE && it.targetId !in noteById }.map { it.targetId }) }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
    if (pickHabit) HabitPickerDialog(vm, "Link to a habit", onDismiss = { pickHabit = false }) { h -> pickHabit = false; habits = habits + h.id }
    if (pickTask) TaskPickerDialog(vm, "Link to a task", onDismiss = { pickTask = false }) { t -> pickTask = false; tasks = tasks + t.id }
    if (pickMistake) MistakePickerDialog(vm, "Link to a mistake", onDismiss = { pickMistake = false }) { m -> pickMistake = false; mistakes = mistakes + m.id }
    if (pickNote) NotePickerDialog(noteById.values.filter { it.projectId == projectId }, "Link to a note", onDismiss = { pickNote = false }) { n -> pickNote = false; notes = notes + n.id }
    if (confirmDelete && existing != null) app.focusproject.ui.ConfirmDelete(existing.title, null, onDismiss = { confirmDelete = false }) {
        confirmDelete = false; onDone()
        vm.run { vm.repo.deleteSource(existing.id) }
    }
}

/**
 * On a habit's, task's, mistake's or note's page: the sources linked to it, to open in one tap, a way to add or link
 * one, and to unlink one. [hideWhenEmpty] leaves out the whole section when nothing is linked (notes).
 */
@Composable
fun LinkedSources(vm: AppViewModel, targetType: String, targetId: String, projectId: String, hideWhenEmpty: Boolean = false, previews: Boolean = false) {
    val sources by vm.sources.collectAsStateWithLifecycle()
    val links by vm.sourceLinks.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val mine = remember(sources, links, targetId) {
        val ids = links.filter { it.targetId == targetId }.map { it.sourceId }.toSet()
        sources.filter { it.id in ids }
    }
    var linking by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Source?>(null) }
    if (hideWhenEmpty && mine.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            app.focusproject.ui.SectionTitle("Sources", Modifier.weight(1f))
            TextButton(onClick = { linking = true }) { Icon(Icons.Outlined.Add, null); HGap(4); Text("Attach") }
        }
        if (mine.isEmpty()) Text("No sources linked. Link the PDFs, videos, articles or textbooks you study from.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        mine.forEach { s ->
            Row(Modifier.fillMaxWidth().clickable { if (!SourceFiles.open(context, s)) vm.toast("No app here can open it") }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(sourceIcon(s.kind), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary); HGap(10)
                Column(Modifier.weight(1f)) {
                    Text(s.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sub = listOf(SourceKind.label(s.kind), s.author, s.description).filter { it.isNotBlank() }.joinToString(" · ")
                    Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Outlined.OpenInNew, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                IconButton(onClick = { editing = s }) { Icon(Icons.Outlined.Edit, "Edit ${s.title}", Modifier.size(18.dp)) }
                IconButton(onClick = { vm.run { vm.repo.unlinkSource(s.id, targetId) } }) { Icon(Icons.Outlined.LinkOff, "Unlink ${s.title}", Modifier.size(18.dp)) }
            }
            // On a note's Sources page, pages run in a live preview.
            if (previews && SourceFiles.isPage(s)) app.focusproject.ui.HtmlPreview("sources/${s.file}",
                { if (!SourceFiles.open(context, s)) vm.toast("No app here can open it") }, Modifier.padding(bottom = 8.dp), height = 200.dp)
        }
    }
    editing?.let { s -> SourceDialog(vm, s, s.projectId) { editing = null } }
    if (linking) AttachSourceDialog(vm, targetType, targetId, projectId) { linking = false }
}

/**
 * Picks sources to attach to a habit, task, mistake or note: search the project's sources, tap to attach (several in
 * a row), or add a new one (a link or a file) that comes attached.
 */
@Composable
fun AttachSourceDialog(vm: AppViewModel, targetType: String, targetId: String, projectId: String, onDismiss: () -> Unit) {
    val sources by vm.sources.collectAsStateWithLifecycle()
    val links by vm.sourceLinks.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    val linked = remember(links, targetId) { links.filter { it.targetId == targetId }.map { it.sourceId }.toSet() }
    val choices = remember(sources, query) {
        val q = query.trim()
        sources.filter { q.isEmpty() || it.title.contains(q, true) || it.author.contains(q, true) || it.description.contains(q, true) }
            .sortedWith(compareByDescending<Source> { it.starred }.thenByDescending { it.updatedAt })
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Attach sources") }, text = {
        Column {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text("Search sources") }, singleLine = true)
            TextButton(onClick = { adding = true }) { Icon(Icons.Outlined.Add, null); HGap(4); Text("New source (link or file)") }
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                if (sources.isEmpty()) Text("No sources yet. Add one with New source.", style = MaterialTheme.typography.bodySmall)
                else if (choices.isEmpty()) Text("No source matches.", style = MaterialTheme.typography.bodySmall)
                choices.forEach { s ->
                    val on = s.id in linked
                    Row(Modifier.fillMaxWidth().clickable {
                        vm.run { if (on) vm.repo.unlinkSource(s.id, targetId) else vm.repo.linkSource(s.id, targetType, targetId) }
                    }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(sourceIcon(s.kind), null, Modifier.size(20.dp)); HGap(10)
                        Column(Modifier.weight(1f)) {
                            Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (s.author.isNotBlank()) Text(s.author, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        androidx.compose.material3.Checkbox(on, null)
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } })
    if (adding) SourceDialog(vm, null, projectId, presetHabit = targetId.takeIf { targetType == SourceTarget.HABIT },
        presetTask = targetId.takeIf { targetType == SourceTarget.TASK }, presetMistake = targetId.takeIf { targetType == SourceTarget.MISTAKE },
        presetNote = targetId.takeIf { targetType == SourceTarget.NOTE }) { adding = false }
}

/** Picks one note, newest first, with a search box. */
@Composable
fun NotePickerDialog(notes: Collection<app.focusproject.data.Note>, title: String, onDismiss: () -> Unit, onPick: (app.focusproject.data.Note) -> Unit) {
    var q by remember { mutableStateOf("") }
    val shown = remember(notes, q) {
        notes.filter { q.isBlank() || it.title.contains(q, true) || it.body.contains(q, true) }.sortedByDescending { it.updatedAt }.take(100)
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column {
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), placeholder = { Text("Search notes") }, singleLine = true)
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                if (shown.isEmpty()) Text("No note found.", Modifier.padding(vertical = 8.dp))
                shown.forEach { n ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(n) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Description, null, Modifier.size(20.dp)); HGap(10)
                        Text(n.title.ifBlank { "Untitled" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
