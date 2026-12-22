package app.focusproject.ui.screens

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import app.focusproject.data.unlessCancelled
import app.focusproject.ui.ConfirmDelete
import app.focusproject.notes.Attachments
import app.focusproject.ui.MarkdownView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import app.focusproject.ui.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.data.Mistake
import app.focusproject.data.SourceTarget
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.EmptyState
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.Routes
import app.focusproject.ui.SectionTitle
import app.focusproject.ui.backOrHome
import java.text.DateFormat
import java.util.Date

fun mistakeRoute(id: String) = "mistake/$id"

/** The Mistakes tab of Notes: every mistake logged is one less to repeat. */
@Composable
fun MistakesPane(vm: AppViewModel, nav: NavHostController, query: String, adding: Boolean, onAddingDone: () -> Unit) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val mistakes by vm.mistakes.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val links by vm.sourceLinks.collectAsStateWithLifecycle()
    val notesOf by vm.mistakeNotes.collectAsStateWithLifecycle()
    var habitFilter by remember { mutableStateOf<String?>(null) }
    var openOnly by remember { mutableStateOf(false) }
    val q = query.trim().lowercase()
    val inProject = mistakes.filter { q.isNotEmpty() || it.projectId == project?.id }
    val shown = inProject.filter { m ->
        (habitFilter == null || m.habitId == habitFilter) && (!openOnly || !m.learned) &&
            (q.isEmpty() || listOf(m.title, m.details, m.lesson).any { q in it.lowercase() })
    }
    val habitsUsed = inProject.mapNotNull { it.habitId }.distinct().mapNotNull { habitById[it] }
    Column {
        Card(Modifier.fillMaxWidth().padding(vertical = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Lightbulb, null, tint = MaterialTheme.colorScheme.onTertiaryContainer); HGap(12)
                Column(Modifier.weight(1f)) {
                    Text("Learn from your mistakes", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
                    val total = inProject.size
                    Text(if (total == 0) "Log every mistake you make. The more you log, the more you learn: each one is a lesson you will not have to learn twice."
                        else "$total logged, ${inProject.count { it.learned }} learned. The more you log, the better.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(openOnly, { openOnly = !openOnly }, label = { Text("To learn") })
            habitsUsed.forEach { h -> FilterChip(habitFilter == h.id, { habitFilter = if (habitFilter == h.id) null else h.id }, label = { Text(h.name) }) }
        }
        if (shown.isEmpty() && inProject.isNotEmpty()) EmptyState(Icons.Outlined.ReportProblem, "None match", "Try another filter or search.")
        shown.forEach { m ->
            MistakeCard(m, listOfNotNull(m.habitId?.let { habitById[it]?.name }, m.taskId?.let { taskById[it]?.title }).joinToString("  ›  "),
                notes = notesOf.count { it.mistakeId == m.id }, sources = links.count { it.targetType == SourceTarget.MISTAKE && it.targetId == m.id }) {
                nav.navigate(mistakeRoute(m.id))
            }
        }
    }
    if (adding && project != null) MistakeDialog(vm, null, project!!.id, onDone = { id -> onAddingDone(); if (id != null) nav.navigate(mistakeRoute(id)) })
}

@Composable
fun MistakeCard(m: Mistake, where: String, notes: Int, sources: Int, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (m.learned) Icons.Outlined.CheckCircle else Icons.Outlined.ReportProblem, null,
                tint = if (m.learned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
            HGap(12)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(m.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    app.focusproject.ui.LinkDots(sources = sources, notes = notes, modifier = Modifier.padding(start = 8.dp))
                }
                if (where.isNotBlank()) Text(where, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (m.lesson.isNotBlank()) Text("Lesson: " + m.lesson, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val extra = listOfNotNull(notes.takeIf { it > 0 }?.let { "$it note" + if (it == 1) "" else "s" }, sources.takeIf { it > 0 }?.let { "$it source" + if (it == 1) "" else "s" },
                    DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(m.createdAt)))
                Text(extra.joinToString("  ·  "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Logs a new mistake or edits one: its name, where it happened (habit, task), what happened and the lesson. */
@Composable
fun MistakeDialog(vm: AppViewModel, existing: Mistake?, projectId: String, presetHabit: String? = null, presetTask: String? = null, onDone: (String?) -> Unit) {
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    var title by remember { mutableStateOf(existing?.title ?: "") }
    val split = remember { Attachments.splitPictures(existing?.details ?: "") }
    var details by remember { mutableStateOf(split.first) }
    var pictures by remember { mutableStateOf(split.second) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun addPicture(uri: android.net.Uri) = scope.launch {
        runCatching { Attachments.importImage(context, uri) }.unlessCancelled().onSuccess { pictures = pictures + it }.onFailure { vm.toast(it.message ?: "The picture could not be added") }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris -> uris.forEach { addPicture(it) } }
    var cameraUri by rememberSaveable { mutableStateOf<android.net.Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) cameraUri?.let { addPicture(it) } }
    var lesson by remember { mutableStateOf(existing?.lesson ?: "") }
    var taskId by remember { mutableStateOf(existing?.taskId ?: presetTask) }
    var habitId by remember { mutableStateOf(existing?.habitId ?: presetHabit ?: presetTask?.let { taskById[it]?.habitId }) }
    var pickTask by remember { mutableStateOf(false) }
    var pickHabit by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { onDone(null) },
        icon = { Icon(Icons.Outlined.ReportProblem, null) },
        title = { Text(if (existing == null) "Log a mistake" else "Edit mistake") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("The mistake, in a few words") }, singleLine = true,
                    placeholder = { Text("Forgot the sign when moving terms") })
                Text("Where it happened", style = MaterialTheme.typography.labelLarge)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    habitId?.let { h -> InputChip(true, { habitId = null; taskId = null }, label = { Text(habitById[h]?.name ?: "Habit") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.MenuBook, null, Modifier.size(16.dp)) },
                        trailingIcon = { Icon(Icons.Outlined.Close, "Remove habit", Modifier.size(16.dp)) }) }
                    taskId?.let { t -> InputChip(true, { taskId = null }, label = { Text(taskById[t]?.title ?: "Task", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Outlined.TaskAlt, null, Modifier.size(16.dp)) },
                        trailingIcon = { Icon(Icons.Outlined.Close, "Remove task", Modifier.size(16.dp)) }) }
                }
                Row {
                    TextButton(onClick = { pickHabit = true }) { Text(if (habitId == null) "Choose habit" else "Change habit") }
                    TextButton(onClick = { pickTask = true }) { Text(if (taskId == null) "Choose task" else "Change task") }
                }
                OutlinedTextField(details, { details = it }, Modifier.fillMaxWidth(), label = { Text("What happened (optional)") }, minLines = 2, maxLines = 6)
                if (pictures.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pictures.forEach { src -> PictureThumb(src) { pictures = pictures - src } }
                }
                Row {
                    TextButton(onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Icon(Icons.Outlined.Image, null, Modifier.size(18.dp)); HGap(6); Text("Add picture")
                    }
                    TextButton(onClick = {
                        runCatching {
                            val f = java.io.File(java.io.File(context.cacheDir, "exports").apply { mkdirs() }, "mistake-photo.jpg")
                            val u = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".exports", f)
                            cameraUri = u; camera.launch(u)
                        }.onFailure { vm.toast("No camera app here") }
                    }) { Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(18.dp)); HGap(6); Text("Take photo") }
                }
                OutlinedTextField(lesson, { lesson = it }, Modifier.fillMaxWidth(), label = { Text("What I will do differently (optional)") }, minLines = 2, maxLines = 6)
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = {
                val m = (existing ?: Mistake(projectId = projectId, title = title)).copy(title = title, details = Attachments.joinPictures(details, pictures), lesson = lesson, habitId = habitId, taskId = taskId)
                onDone(m.id)
                vm.run { vm.repo.saveMistake(m) }
            }) { Text(if (existing == null) "Log it" else "Save") }
        },
        dismissButton = { TextButton(onClick = { onDone(null) }) { Text("Cancel") } },
    )
    if (pickHabit) HabitPickerDialog(vm, "Which habit?", onDismiss = { pickHabit = false }) { h ->
        pickHabit = false
        if (habitId != h.id) taskId = taskId?.takeIf { taskById[it]?.habitId == h.id }
        habitId = h.id
    }
    if (pickTask) TaskPickerDialog(vm, "Which task?", onDismiss = { pickTask = false }) { t -> pickTask = false; taskId = t.id; habitId = t.habitId }
}

/** A small picture in the mistake form, with a button to take it out. */
@Composable
private fun PictureThumb(src: String, onRemove: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val bmp by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(null, src) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Attachments.load(context, src, 300) }
    }
    Box(Modifier.size(84.dp)) {
        bmp?.let { androidx.compose.foundation.Image(it.asImageBitmap(), "Picture", Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
        var ask by remember { mutableStateOf(false) }
        if (ask) ConfirmDelete("this picture", "It is taken off the mistake when you save.", restorable = null, onDismiss = { ask = false }) { onRemove() }
        IconButton(onClick = { ask = true }, modifier = Modifier.align(Alignment.TopEnd).size(28.dp)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f), CircleShape)) {
            Icon(Icons.Outlined.Close, "Remove picture", Modifier.size(16.dp))
        }
    }
}

/** One mistake: what happened, the lesson, where, its sources and its notes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MistakeScreen(vm: AppViewModel, nav: NavHostController, id: String) {
    val m by remember(id) { vm.repo.dao.observeMistake(id) }.collectAsState(null)
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val links by vm.mistakeNotes.collectAsStateWithLifecycle()
    val allNotes by remember { vm.repo.dao.observeAllNotes() }.collectAsState(emptyList())
    var editing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var attach by remember { mutableStateOf(false) }
    val sourceLinks by vm.sourceLinks.collectAsStateWithLifecycle()
    val pagerScope = rememberCoroutineScope()
    val mine = remember(links, allNotes, id) {
        val ids = links.filter { it.mistakeId == id }.map { it.noteId }.toSet()
        allNotes.filter { it.id in ids && it.deletedAt == null }
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Mistake") }, navigationIcon = {
            IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        }, actions = {
            IconButton(onClick = { editing = true }) { Icon(Icons.Outlined.Edit, "Edit mistake") }
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, "Delete mistake") }
        })
    }) { pad ->
        val x = m
        if (x == null || x.deletedAt != null) {
            EmptyState(Icons.Outlined.ReportProblem, "Not found", "This mistake was deleted. It is in the recycle bin.", Modifier.padding(pad))
            return@Scaffold
        }
        // Two pages: the mistake, and (swipe or tap Linked) its sources and notes.
        val pager = androidx.compose.foundation.pager.rememberPagerState { 2 }
        val sourceCount = sourceLinks.count { it.targetType == SourceTarget.MISTAKE && it.targetId == id }
        Column(Modifier.padding(pad).fillMaxSize()) {
        app.focusproject.ui.LinkedTabs(pager, "Mistake", sources = sourceCount, notes = mine.size)
        androidx.compose.foundation.pager.HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.Top) { page ->
        if (page == 0) LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 48.dp)) {
            item {
                Text(x.title, style = MaterialTheme.typography.headlineSmall)
                val habit = x.habitId?.let { habitById[it] }
                val task = x.taskId?.let { taskById[it] }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    habit?.let { h -> androidx.compose.material3.AssistChip(onClick = { nav.navigate(Routes.habit(h.id)) }, label = { Text(h.name) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.MenuBook, null, Modifier.size(16.dp)) }) }
                    task?.let { t -> androidx.compose.material3.AssistChip(onClick = { nav.navigate(Routes.task(t.id)) }, label = { Text(t.title, maxLines = 1) },
                        leadingIcon = { Icon(Icons.Outlined.TaskAlt, null, Modifier.size(16.dp)) }) }
                }
                Text("Logged " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(x.createdAt)),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth().clickable { vm.run { vm.repo.saveMistake(x.copy(learned = !x.learned)) } }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Learned", style = MaterialTheme.typography.titleSmall)
                        Text("Mark it once you are sure you will not repeat it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(x.learned, { v -> vm.run { vm.repo.saveMistake(x.copy(learned = v)) } })
                }
                SectionTitle("What happened")
                if (x.details.isBlank()) Text("Not written yet. Tap edit to describe it or add a picture.", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                else MarkdownView(x.details, textStyle = MaterialTheme.typography.bodyMedium)
                SectionTitle("The lesson")
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Row(Modifier.padding(12.dp)) {
                        Icon(Icons.Outlined.Lightbulb, null, Modifier.size(20.dp)); HGap(8)
                        Text(x.lesson.ifBlank { "What will you do differently next time? Tap edit to write it." }, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Gap(8)
                if (sourceCount + mine.size > 0) TextButton(onClick = { pagerScope.launch { pager.animateScrollToPage(1) } }) {
                    app.focusproject.ui.LinkDots(sources = sourceCount, notes = mine.size); HGap(8)
                    Text(listOfNotNull(sourceCount.takeIf { it > 0 }?.let { "$it source" + if (it == 1) "" else "s" },
                        mine.size.takeIf { it > 0 }?.let { "$it note" + if (it == 1) "" else "s" }).joinToString(" and ") + " linked: swipe or tap to see")
                }
            }
        } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 48.dp)) {
            item { LinkedSources(vm, SourceTarget.MISTAKE, id, x.projectId, previews = true) }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Notes", Modifier.weight(1f))
                    TextButton(onClick = { attach = true }) { Icon(Icons.Outlined.Link, null); HGap(4); Text("Attach") }
                    TextButton(onClick = { nav.navigate(Routes.note("new", x.taskId, habitId = if (x.taskId == null) x.habitId else null, mistakeId = id)) }) {
                        Icon(Icons.Outlined.Add, null); HGap(4); Text("New")
                    }
                }
                if (mine.isEmpty()) Text("No notes yet. Write down the right method, a worked example, or why it went wrong.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            mine.forEach { n ->
                item(key = "n:" + n.id) {
                    Row(Modifier.fillMaxWidth().clickable { nav.navigate(Routes.note(n.id)) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Outlined.StickyNote2, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary); HGap(10)
                        Column(Modifier.weight(1f)) {
                            Text(n.title.ifBlank { "Untitled note" }, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (n.body.isNotBlank()) Text(n.body.take(120), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { vm.run { vm.repo.detachNoteFromMistake(id, n.id) } }) { Icon(Icons.Outlined.Close, "Detach ${n.title}", Modifier.size(18.dp)) }
                    }
                }
            }
        }
        }
        }
        if (editing) MistakeDialog(vm, x, x.projectId) { editing = false }
        if (attach) {
            val choices = allNotes.filter { it.deletedAt == null && it.projectId == x.projectId && mine.none { n -> n.id == it.id } }.sortedByDescending { it.updatedAt }
            var q by remember { mutableStateOf("") }
            AlertDialog(onDismissRequest = { attach = false }, title = { Text("Attach a note") }, text = {
                Column {
                    OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search notes") })
                    Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                        choices.filter { q.isBlank() || it.title.contains(q, true) || it.body.contains(q, true) }.take(100).forEach { n ->
                            Text(n.title.ifBlank { n.body.take(50).ifBlank { "Untitled note" } }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth().clickable { attach = false; vm.run { vm.repo.attachNoteToMistake(id, n.id) } }.padding(vertical = 10.dp))
                        }
                    }
                }
            }, confirmButton = { TextButton(onClick = { attach = false }) { Text("Close") } })
        }
        if (confirmDelete) ConfirmDelete(x.title, null, onDismiss = { confirmDelete = false }) {
            confirmDelete = false
            vm.run { vm.repo.deleteMistake(id) }
            nav.backOrHome()
        }
    }
}

/** On a habit's or a task's page: its mistakes, and a way to log one there. */
@Composable
fun LinkedMistakes(vm: AppViewModel, nav: NavHostController, projectId: String, habitId: String?, taskId: String?) {
    val mistakes by vm.mistakes.collectAsStateWithLifecycle()
    val mine = mistakes.filter { m -> if (taskId != null) m.taskId == taskId else m.habitId == habitId }
    var adding by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Mistakes" + if (mine.isNotEmpty()) " (${mine.size})" else "", Modifier.weight(1f))
            TextButton(onClick = { adding = true }) { Icon(Icons.Outlined.Add, null); HGap(4); Text("Log") }
        }
        if (mine.isEmpty()) Text("No mistakes logged here yet. Log them as they happen and learn from each one.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        mine.take(20).forEach { m ->
            Row(Modifier.fillMaxWidth().clickable { nav.navigate(mistakeRoute(m.id)) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (m.learned) Icons.Outlined.CheckCircle else Icons.Outlined.ReportProblem, null, Modifier.size(20.dp),
                    tint = if (m.learned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error); HGap(10)
                Column(Modifier.weight(1f)) {
                    Text(m.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (m.lesson.isNotBlank()) Text(m.lesson, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    if (adding) MistakeDialog(vm, null, projectId, presetHabit = habitId, presetTask = taskId) { adding = false }
}

/** Picks a mistake, for attaching notes from the Notes list. */
@Composable
fun MistakePickerDialog(vm: AppViewModel, title: String, onDismiss: () -> Unit, onPick: (Mistake) -> Unit) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val mistakes by vm.mistakes.collectAsStateWithLifecycle()
    val list = mistakes.filter { it.projectId == project?.id }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            if (list.isEmpty()) Text("No mistakes logged yet. Log one in Notes > Mistakes.")
            list.forEach { m ->
                Row(Modifier.fillMaxWidth().clickable { onPick(m) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.ReportProblem, null, Modifier.size(20.dp)); HGap(10)
                    Text(m.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
