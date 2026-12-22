package app.focusproject.ui.screens

import app.focusproject.ui.theme.marker
import androidx.compose.material.icons.outlined.PhotoCamera
import app.focusproject.data.unlessCancelled
import app.focusproject.ui.LinkDots
import app.focusproject.ui.LinkedTabs
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.clickable
import android.media.MediaPlayer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.outlined.Functions
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.AddTask
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertLink
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Style
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import app.focusproject.ui.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import app.focusproject.ui.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import app.focusproject.notes.ListContinue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.data.SourceTarget
import app.focusproject.study.AiSettings
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material.icons.outlined.Add
import app.focusproject.data.Note
import app.focusproject.data.newId
import app.focusproject.notes.Attachments
import app.focusproject.notes.DictationState
import app.focusproject.notes.Markdown
import app.focusproject.notes.MarkdownStyle
import app.focusproject.notes.MicButton
import app.focusproject.notes.NoteLinks
import app.focusproject.notes.Recordings
import app.focusproject.notes.insertPhrase
import app.focusproject.notes.dictationBlocker
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.HGap
import app.focusproject.ui.Gap
import app.focusproject.ui.SectionTitle
import app.focusproject.ui.ToLearnChip
import app.focusproject.ui.MathBlockView
import app.focusproject.ui.MarkdownView
import app.focusproject.ui.Routes
import app.focusproject.ui.backOrHome
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File

/**
 * Writing and reading one note. Live preview while writing, pictures, dictation that also keeps a
 * recording, reading aloud, find in the note, `[[` link suggestions, and turning a selection into
 * a task or a flashcard. A note can belong to a task or to a habit.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorScreen(vm: AppViewModel, nav: NavHostController, noteId: String, newTaskId: String? = null, newTitle: String? = null,
                     startVoice: Boolean = false, startAi: Boolean = false, newHabitId: String? = null, newMistakeId: String? = null) {
    val app = vm.app
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Saveable, so coming back from another screen finds the same new note rather than a blank one.
    val id = rememberSaveable { if (noteId == "new") newId() else noteId }
    var loaded by remember { mutableStateOf(false) }
    var original by remember { mutableStateOf<Note?>(null) }
    var title by remember { mutableStateOf(newTitle ?: "") }
    var body by remember { mutableStateOf(TextFieldValue("")) }
    var pinned by remember { mutableStateOf(false) }
    var toLearn by remember { mutableStateOf(false) }
    var cardsMade by remember { mutableStateOf(false) }
    var practice by remember { mutableStateOf("") }
    var taskId by remember { mutableStateOf(newTaskId) }
    var habitId by remember { mutableStateOf(newHabitId) }
    var reading by remember { mutableStateOf(false) }
    var pickTask by remember { mutableStateOf(false) }
    var pickHabit by remember { mutableStateOf(false) }
    var pickMistake by remember { mutableStateOf(false) }
    var pickSource by remember { mutableStateOf(false) }
    var newSource by remember { mutableStateOf(false) }
    var newMistake by remember { mutableStateOf(false) }
    val mistakeLinks by vm.mistakeNotes.collectAsStateWithLifecycle()
    val allMistakes by vm.mistakes.collectAsStateWithLifecycle()
    val myMistakes = remember(mistakeLinks, allMistakes, id) { mistakeLinks.filter { it.noteId == id }.mapNotNull { l -> allMistakes.firstOrNull { it.id == l.mistakeId } } }
    // Two pages: the note, and (swipe to the left, or tap the tab) the sources and mistakes linked to it.
    val pager = androidx.compose.foundation.pager.rememberPagerState { 3 }
    val pagerScope = rememberCoroutineScope()
    val noteSources by vm.sourceLinks.collectAsStateWithLifecycle()
    val sourceCount = remember(noteSources, id) { noteSources.count { it.targetType == SourceTarget.NOTE && it.targetId == id } }
    val dictation = remember { DictationState() }
    var aiOpen by rememberSaveable { mutableStateOf(startAi) }
    var confirmDeleteNote by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var finding by remember { mutableStateOf(false) }
    var find by remember { mutableStateOf("") }
    var findAt by remember { mutableIntStateOf(0) }
    var makeTask by remember { mutableStateOf<String?>(null) }
    var aiCards by remember { mutableStateOf(false) }
    var speaking by remember { mutableStateOf(false) }
    var recordingsTick by remember { mutableIntStateOf(0) }
    /** The note as it was before AI text went in, until the user edits again. */
    var beforeAi by remember { mutableStateOf<Pair<String, String>?>(null) }
    val noteNames by remember { vm.repo.dao.observeNoteNames().map { l -> l.filter { it.id != id }.map { it.title } }.distinctUntilChanged() }.collectAsState(emptyList())

    // A note written from a mistake's page belongs to that mistake (a link to a note never saved shows nowhere).
    LaunchedEffect(newMistakeId) { newMistakeId?.let { runCatching { vm.repo.attachNoteToMistake(it, id) }.unlessCancelled() } }
    LaunchedEffect(id) {
        vm.repo.dao.note(id)?.let { n ->
            original = n; title = n.title; body = TextFieldValue(n.body); pinned = n.pinned; toLearn = n.toLearn; cardsMade = n.cardsMade; practice = n.practice; taskId = n.taskId; habitId = n.habitId
            reading = n.body.isNotBlank()
        }
        loaded = true
    }

    fun build(o: Note?, t: String, b: String, pin: Boolean, tid: String?, hid: String?, pid: String?): Note? {
        val task = tid?.let { taskById[it] }
        val habit = (task?.habitId ?: hid)?.let { habitById[it] }
        val projectId = o?.projectId ?: task?.projectId ?: habit?.projectId ?: pid ?: return null
        return (o ?: Note(id = id, projectId = projectId, title = t)).copy(
            title = t, body = b, pinned = pin, taskId = tid, toLearn = toLearn, cardsMade = cardsMade, practice = practice,
            habitId = task?.habitId ?: hid, phaseId = task?.phaseId ?: habit?.phaseId ?: o?.phaseId,
        )
    }
    fun changed(o: Note?, t: String, b: String, pin: Boolean, tid: String?, hid: String?) =
        if (o == null) t.isNotBlank() || b.isNotBlank() else o.title != t || o.body != b || o.pinned != pin || o.toLearn != toLearn || o.cardsMade != cardsMade || o.practice != practice || o.taskId != tid || o.habitId != hid
    fun saveNow() = vm.run { build(original, title, body.text, pinned, taskId, habitId, project?.id)?.let { vm.repo.saveNote(it); original = it } }

    LaunchedEffect(title, body.text, pinned, toLearn, cardsMade, practice, taskId, habitId, loaded) {
        if (!loaded || !changed(original, title, body.text, pinned, taskId, habitId)) return@LaunchedEffect
        delay(500)
        build(original, title, body.text, pinned, taskId, habitId, project?.id)?.let { vm.repo.saveNote(it); original = it }
    }
    // Leaving the screen saves at once, so the last keystrokes are never lost.
    val latest by rememberUpdatedState(listOf(title, body.text, pinned, taskId, habitId, original, project?.id, loaded))
    DisposableEffect(Unit) {
        onDispose {
            val l = latest
            @Suppress("UNCHECKED_CAST")
            if (l[7] != true || !changed(l[5] as Note?, l[0] as String, l[1] as String, l[2] as Boolean, l[3] as String?, l[4] as String?)) return@onDispose
            build(l[5] as Note?, l[0] as String, l[1] as String, l[2] as Boolean, l[3] as String?, l[4] as String?, l[6] as String?)
                ?.let { n -> vm.app.appScope.launch { vm.repo.saveNote(n) } }
            app.speaker.stop()
        }
    }
    // Reading aloud: follow the speaker so the button shows Stop while it talks.
    LaunchedEffect(speaking) { while (speaking) { delay(600); if (!app.speaker.isSpeaking()) speaking = false } }

    fun openNoteLink(t: String) = vm.run {
        val target = vm.repo.dao.noteByTitle(t)
        if (target != null) nav.navigate(Routes.note(target.id)) else nav.navigate(Routes.note("new", taskId, t))
    }
    fun insertAtCursor(text: String) {
        val c = body.selection.end.coerceIn(0, body.text.length)
        val before = body.text.substring(0, c)
        val pre = if (before.isEmpty() || before.endsWith("\n")) "" else "\n"
        val t = before + pre + text + "\n" + body.text.substring(c)
        body = TextFieldValue(t, TextRange((before + pre + text + "\n").length))
    }
    fun readAloud(text: String) {
        if (speaking) { app.speaker.stop(); speaking = false; return }
        val words = Markdown.speakable(text)
        if (words.isBlank()) { vm.toast("Nothing to read"); return }
        app.speaker.say(words, force = true); speaking = true
    }
    /**
     * "Make a flashcard": with the AI writer set up, the AI reads the note (or only [selection]) and drafts the cards
     * on the New card screen; without it, the selection (or the title) becomes the front to finish by hand.
     */
    fun makeCard(selection: String) = vm.run {
        build(original, title, body.text, pinned, taskId, habitId, project?.id)?.let { vm.repo.saveNote(it); original = it }
        val ai = AiSettings(vm.app).ready && (selection.isNotBlank() || body.text.isNotBlank())
        nav.navigate(Routes.card(null, "new", taskId, original?.id ?: id,
            (if (ai) selection else selection.ifBlank { title }).take(if (ai) 4000 else 300), habitId = if (taskId == null) habitId else null, ai = ai))
    }
    val matches = remember(body.text, find) {
        if (find.isBlank()) emptyList() else generateSequence(body.text.indexOf(find, ignoreCase = true).takeIf { it >= 0 }) { prev ->
            body.text.indexOf(find, prev + find.length, ignoreCase = true).takeIf { it >= 0 }
        }.toList()
    }
    fun goToMatch(i: Int) {
        if (matches.isEmpty()) return
        findAt = ((i % matches.size) + matches.size) % matches.size
        reading = false
        body = body.copy(selection = TextRange(matches[findAt], matches[findAt] + find.length))
    }
    // Any files: pictures go in as pictures, HTML pages run in the app, other files open in an app that can show them.
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            val lines = uris.mapNotNull { u -> runCatching { Attachments.markdown(Attachments.importAny(context, u)) }.unlessCancelled().onFailure { vm.toast(it.message ?: "A file could not be added") }.getOrNull() }
            if (lines.isNotEmpty()) { reading = false; insertAtCursor("\n" + lines.joinToString("\n\n") + "\n") }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            runCatching { Attachments.importImage(context, uri) }.unlessCancelled()
                .onSuccess { src -> reading = false; insertAtCursor("![picture]($src)") }
                .onFailure { vm.toast(it.message ?: "The picture could not be added") }
        }
    }

    // "Add a picture": the camera or the gallery.
    var choosePicture by remember { mutableStateOf(false) }
    var cameraUri by rememberSaveable { mutableStateOf<android.net.Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = cameraUri
        if (ok && u != null) scope.launch {
            runCatching { Attachments.importImage(context, u) }.unlessCancelled()
                .onSuccess { src -> reading = false; insertAtCursor("![photo]($src)") }
                .onFailure { vm.toast(it.message ?: "The photo could not be added") }
        }
    }
    fun takePhoto() = runCatching {
        val f = java.io.File(java.io.File(context.cacheDir, "exports").apply { mkdirs() }, "note-photo-${System.currentTimeMillis()}.jpg")
        val u = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".exports", f)
        cameraUri = u; camera.launch(u)
    }.onFailure { vm.toast("No camera app here") }
    if (choosePicture) androidx.compose.material3.AlertDialog(onDismissRequest = { choosePicture = false },
        icon = { Icon(Icons.Outlined.Image, null) }, title = { Text("Add a picture") },
        text = {
            Column {
                androidx.compose.material3.ListItem(headlineContent = { Text("Take a photo") },
                    leadingContent = { Icon(Icons.Outlined.PhotoCamera, null) },
                    modifier = Modifier.clickable { choosePicture = false; takePhoto() })
                androidx.compose.material3.ListItem(headlineContent = { Text("Choose from the gallery") },
                    leadingContent = { Icon(Icons.Outlined.Image, null) },
                    modifier = Modifier.clickable { choosePicture = false; picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
            }
        },
        confirmButton = {}, dismissButton = { TextButton(onClick = { choosePicture = false }) { Text("Cancel") } })

    // Reading: scrolling the text up takes the bars away for a full-screen note; scrolling back down brings them back.
    var barsHidden by remember { mutableStateOf(false) }
    val hideBars = remember {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                if (available.y < -12f) barsHidden = true else if (available.y > 12f) barsHidden = false
                return androidx.compose.ui.geometry.Offset.Zero
            }
        }
    }
    val fullScreen = barsHidden && reading && pager.currentPage == 0
    Scaffold(modifier = Modifier.nestedScroll(hideBars), topBar = {
      androidx.compose.animation.AnimatedVisibility(!fullScreen) {
        TopAppBar(
            title = {
                val t = taskId?.let { taskById[it] }
                val h = habitId?.let { habitById[it] }
                var attach by remember { mutableStateOf(false) }
                // A note has one home (a task or a habit) and, on top of that, any number of sources and mistakes.
                val extra = sourceCount + myMistakes.size
                AssistChip(onClick = { attach = true }, label = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text((t?.title ?: h?.let { "Habit: ${it.name}" } ?: if (extra > 0) "Linked" else "Attach") + if (extra > 0) " +$extra" else "",
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        LinkDots(sources = sourceCount, mistakes = myMistakes.size, modifier = Modifier.padding(start = 6.dp))
                    }
                }, leadingIcon = { Icon(Icons.AutoMirrored.Outlined.MenuBook, null, Modifier.size(18.dp)) })
                DropdownMenu(attach, { attach = false }) {
                    if (t != null) DropdownMenuItem(text = { Text("Open the task") }, onClick = { attach = false; nav.navigate(Routes.task(t.id)) })
                    DropdownMenuItem(text = { Text(if (t != null || h != null) "Move to another task" else "Attach to a task") }, onClick = { attach = false; pickTask = true })
                    DropdownMenuItem(text = { Text(if (t != null || h != null) "Move to another habit" else "Attach to a habit") }, onClick = { attach = false; pickHabit = true })
                    DropdownMenuItem(text = { Text(if (myMistakes.isEmpty()) "Attach to a mistake" else "Attach to another mistake") }, onClick = { attach = false; pickMistake = true })
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text(if (sourceCount == 0) "Attach a source" else "Attach another source") }, leadingIcon = { Icon(Icons.Outlined.LibraryBooks, null) }, onClick = { attach = false; pickSource = true })
                    DropdownMenuItem(text = { Text("New source for this note") }, leadingIcon = { Icon(Icons.Outlined.Add, null) }, onClick = { attach = false; saveNow(); newSource = true })
                    DropdownMenuItem(text = { Text("New mistake from this note") }, leadingIcon = { Icon(Icons.Outlined.ReportProblem, null) }, onClick = { attach = false; saveNow(); newMistake = true })
                    myMistakes.forEach { m -> DropdownMenuItem(text = { Text("Open mistake: ${m.title}", maxLines = 1) }, onClick = { attach = false; nav.navigate(mistakeRoute(m.id)) }) }
                    if (extra > 0) DropdownMenuItem(text = { Text("See everything linked") }, onClick = { attach = false; pagerScope.launch { pager.animateScrollToPage(1) } })
                    if (t != null || h != null) DropdownMenuItem(text = { Text(if (t != null) "Detach from the task" else "Detach from the habit") }, onClick = { attach = false; taskId = null; habitId = null })
                }
            },
            navigationIcon = { IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
            actions = {
                IconButton(onClick = { readAloud(body.text) }) {
                    Icon(if (speaking) Icons.Outlined.Stop else Icons.AutoMirrored.Outlined.VolumeUp, if (speaking) "Stop reading" else "Read aloud")
                }
                IconButton(onClick = { finding = !finding; if (!finding) find = "" }) { Icon(Icons.Outlined.Search, "Find in note") }
                IconButton(onClick = { reading = !reading }) {
                    Icon(if (reading) Icons.Outlined.Edit else Icons.Outlined.Visibility, if (reading) "Edit" else "Read")
                }
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("Write with AI") }, leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null) }, onClick = { menu = false; aiOpen = true })
                    DropdownMenuItem(text = { Text("Make a flashcard") }, leadingIcon = { Icon(Icons.Outlined.Style, null) }, onClick = {
                        menu = false; makeCard(body.text.substring(body.selection.min, body.selection.max).trim())
                    })
                    DropdownMenuItem(text = { Text("Make cards with AI") }, leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null) }, onClick = {
                        menu = false
                        if (body.text.isBlank()) vm.toast("Write the note first") else { saveNow(); aiCards = true }
                    })
                    DropdownMenuItem(text = { Text("Attach a source") }, leadingIcon = { Icon(Icons.Outlined.LibraryBooks, null) }, onClick = {
                        menu = false; pickSource = true
                    })
                    DropdownMenuItem(text = { Text("Attach files") }, leadingIcon = { Icon(Icons.Outlined.AttachFile, null) }, onClick = {
                        menu = false; filePicker.launch(arrayOf("*/*"))
                    })
                    DropdownMenuItem(text = { Text("Add a picture") }, leadingIcon = { Icon(Icons.Outlined.Image, null) }, onClick = {
                        menu = false; choosePicture = true
                    })
                    DropdownMenuItem(text = { Text(if (toLearn) "Take off To learn" else "Mark To learn") }, leadingIcon = { Icon(Icons.Outlined.School, null) },
                        onClick = { menu = false; toLearn = !toLearn })
                    DropdownMenuItem(text = { Text(if (cardsMade) "Take off Flashcards made" else "Mark Flashcards made") }, leadingIcon = { Icon(Icons.Outlined.Style, null) },
                        onClick = { menu = false; cardsMade = !cardsMade })
                    DropdownMenuItem(text = { Text(if (pinned) "Unpin" else "Pin") }, leadingIcon = { Icon(if (pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, null) },
                        onClick = { menu = false; pinned = !pinned })
                    DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(Icons.Outlined.Share, null) }, onClick = {
                        menu = false
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/markdown")
                            .putExtra(android.content.Intent.EXTRA_SUBJECT, title).putExtra(android.content.Intent.EXTRA_TEXT, "# $title\n\n${body.text}")
                        context.startActivity(android.content.Intent.createChooser(send, "Share note"))
                    })
                    if (original != null) DropdownMenuItem(text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) }, onClick = { menu = false; confirmDeleteNote = true })
                }
            },
        )
      }
    }, floatingActionButton = {
        // Always at hand, as in Google Keep: write or extend this note with AI.
        androidx.compose.material3.SmallFloatingActionButton(onClick = { aiOpen = true },
            modifier = Modifier.imePadding().padding(bottom = if (reading) 24.dp else 80.dp)) {
            Icon(Icons.Outlined.AutoAwesome, "Write with AI")
        }
    }) { pad ->
        val clear = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
        )
        val linkedCount = sourceCount + myMistakes.size
        Column(Modifier.padding(pad).fillMaxSize()) {
        androidx.compose.animation.AnimatedVisibility(!fullScreen) {
        LinkedTabs(pager, "Note", sources = sourceCount, mistakes = myMistakes.size, practice = practice.lines().count { it.isNotBlank() })
        }
        androidx.compose.foundation.pager.HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.Top) { page ->
        if (page == 2) {
            Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp)) {
                Text("Practice questions for this note. They stay on this page and never show in the note or the notes list. One per line; write the answer after it if you like.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                androidx.compose.material3.TextField(practice, { v -> practice = v }, Modifier.fillMaxWidth().weight(1f),
                    placeholder = { Text("What is ...?") }, colors = clear,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            }
            return@HorizontalPager
        }
        if (page == 1) {
            val pid = original?.projectId ?: project?.id
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                if (pid == null) Text("Choose a project first.", Modifier.padding(16.dp))
                else {
                    LinkedSources(vm, SourceTarget.NOTE, id, pid, previews = true)
                    // Mistakes this note belongs to: open, detach, attach another or log a new one.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionTitle("Mistakes", Modifier.weight(1f))
                        TextButton(onClick = { saveNow(); pickMistake = true }) { Icon(Icons.Outlined.Link, null); HGap(4); Text("Attach") }
                        TextButton(onClick = { saveNow(); newMistake = true }) { Icon(Icons.Outlined.Add, null); HGap(4); Text("New") }
                    }
                    if (myMistakes.isEmpty()) Text("Not attached to a mistake. Attach it to one this note explains, or log a new one.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    myMistakes.forEach { m ->
                        Row(Modifier.fillMaxWidth().clickable { nav.navigate(mistakeRoute(m.id)) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.ReportProblem, null, Modifier.size(20.dp), tint = if (m.learned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error); HGap(10)
                            Column(Modifier.weight(1f)) {
                                Text(m.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (m.lesson.isNotBlank()) Text(m.lesson, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { vm.run { vm.repo.detachNoteFromMistake(m.id, id) } }) { Icon(Icons.Outlined.LinkOff, "Detach ${m.title}", Modifier.size(18.dp)) }
                        }
                    }
                }
                Gap(72)
            }
            return@HorizontalPager
        }
        Column(Modifier.fillMaxSize().imePadding()) {
            if (toLearn) ToLearnChip(Modifier.padding(start = 16.dp, top = 4.dp)) { toLearn = false }
            if (reading) Text(title.ifBlank { "Untitled" }, style = MaterialTheme.typography.headlineSmall,
                color = if (title.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp))
            else TextField(title, { title = it }, placeholder = { Text("Title") }, textStyle = MaterialTheme.typography.titleLarge,
                colors = clear, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            if (finding) Surface(tonalElevation = 2.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(find, { find = it; findAt = 0 }, Modifier.weight(1f).padding(vertical = 4.dp), singleLine = true,
                        placeholder = { Text("Find in this note") })
                    Text(if (find.isBlank()) "" else if (matches.isEmpty()) "0" else "${findAt + 1}/${matches.size}", Modifier.padding(horizontal = 6.dp),
                        style = MaterialTheme.typography.labelMedium)
                    IconButton(onClick = { goToMatch(findAt - 1) }, enabled = matches.isNotEmpty()) { Icon(Icons.Outlined.KeyboardArrowUp, "Previous match") }
                    IconButton(onClick = { goToMatch(findAt + 1) }, enabled = matches.isNotEmpty()) { Icon(Icons.Outlined.KeyboardArrowDown, "Next match") }
                    IconButton(onClick = { finding = false; find = "" }) { Icon(Icons.Outlined.Close, "Close find") }
                }
            }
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
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 72.dp)) {
                    if (body.text.isBlank()) Text("Empty. Tap the pencil to write.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // Long press to select and copy, as in any reader.
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        MarkdownView(body.text, previews = if (vm.app.prefs.linkPreviews) vm.app.links else null,
                            onToggle = { line -> body = body.copy(text = Markdown.toggleCheck(body.text, line)) },
                            onNoteLink = { openNoteLink(it) },
                            onTag = { vm.noteSearch.value = "#$it"; nav.navigate(Routes.NOTES) { popUpTo(Routes.HOME) } })
                    }
                    if (linkedCount > 0) TextButton(onClick = { pagerScope.launch { pager.animateScrollToPage(1) } }, modifier = Modifier.padding(top = 8.dp)) {
                        Icon(Icons.Outlined.LibraryBooks, null, Modifier.size(18.dp)); HGap(6)
                        Text(listOfNotNull(sourceCount.takeIf { it > 0 }?.let { "$it source${if (it == 1) "" else "s"}" },
                            myMistakes.size.takeIf { it > 0 }?.let { "$it mistake${if (it == 1) "" else "s"}" }).joinToString(" and ") + " linked: swipe or tap to see")
                    }
                }
            } else {
                val scheme = MaterialTheme.colorScheme
                // The lines under the cursor keep their Markdown marks; every other line shows only the result.
                val txt = body.text
                // While a selection is being dragged the revealed lines stay put; otherwise the text would
                // change width under the handles and the selection would jump.
                val cursor = remember { mutableStateOf(0..0) }
                if (body.selection.collapsed) {
                    val from = txt.lastIndexOf('\n', (body.selection.min - 1).coerceAtLeast(-1)).let { if (body.selection.min == 0) 0 else it + 1 }
                    val to = txt.indexOf('\n', body.selection.max).let { if (it < 0) txt.length else it }
                    cursor.value = from..to
                }
                val revealFrom = cursor.value.first.coerceIn(0, txt.length)
                val revealTo = cursor.value.last.coerceIn(revealFrom, txt.length)
                val styler = remember(scheme, find, revealFrom, revealTo) {
                    MarkdownStyle(scheme.primary, scheme.secondary, scheme.tertiary, scheme.outline, scheme.surfaceVariant, scheme.marker, find,
                        reveal = revealFrom..revealTo)
                }
                androidx.compose.material3.TextField(body, { v -> body = ListContinue.apply(body, v) ?: v },
                    placeholder = { Text("Write in Markdown: # heading, **bold**, - [ ] to-do, [[another note]], #tag") },
                    textStyle = MaterialTheme.typography.bodyLarge, colors = clear, modifier = Modifier.fillMaxWidth().weight(1f),
                    visualTransformation = styler,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                // The formula under the cursor, drawn, so LaTeX can be checked while it is written.
                val formula = remember(body.text, body.selection) { if (body.selection.collapsed) Markdown.formulaAt(body.text, body.selection.start) else null }
                if (formula != null) Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Text("Formula preview", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        MathBlockView(formula, MaterialTheme.typography.bodyLarge)
                    }
                }
                if (dictation.partial.isNotBlank()) Text(dictation.partial, style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
                // [[ suggestions: the titles of other notes that match what is typed.
                val q = NoteLinks.query(body.text, body.selection.end)
                if (q != null && body.selection.collapsed) {
                    val titles = remember(noteNames, q) { NoteLinks.suggest(q, noteNames) }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        titles.forEach { t -> SuggestionChip(onClick = { val (txt, c) = NoteLinks.complete(body.text, body.selection.end, t); body = TextFieldValue(txt, TextRange(c)) }, label = { Text(t, maxLines = 1) }) }
                        if (q.isNotBlank() && titles.none { it.equals(q.trim(), true) }) SuggestionChip(onClick = {
                            val (txt, c) = NoteLinks.complete(body.text, body.selection.end, q.trim()); body = TextFieldValue(txt, TextRange(c))
                        }, label = { Text("New note: ${q.trim()}", maxLines = 1) })
                    }
                }
                // A selection can become a task or a flashcard, or be read aloud.
                if (!body.selection.collapsed) {
                    val sel = body.text.substring(body.selection.min, body.selection.max).trim()
                    if (sel.isNotEmpty()) Surface(tonalElevation = 3.dp) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { makeTask = sel.take(200) }) { Icon(Icons.Outlined.AddTask, null, Modifier.size(18.dp)); Text(" Make task") }
                            TextButton(onClick = { makeCard(sel) }) { Icon(Icons.Outlined.Style, null, Modifier.size(18.dp)); Text(" Make flashcard") }
                            TextButton(onClick = { readAloud(sel) }) { Icon(Icons.AutoMirrored.Outlined.VolumeUp, null, Modifier.size(18.dp)); Text(" Read") }
                        }
                    }
                }
                FormatBar(dictation, startVoice, recordTo = { if (app.prefs.keepDictationAudio) Recordings.newFile(app, id).also { recordingsTick++ } else null },
                    onError = { vm.toast(it) }, onDictated = { phrase ->
                        val (t, c) = insertPhrase(body.text, body.selection.end, phrase)
                        body = TextFieldValue(t, TextRange(c))
                    }, onImage = { choosePicture = true },
                    onFile = { filePicker.launch(arrayOf("*/*")) }) { edit -> body = edit(body) }
            }
            RecordingsPanel(vm, id, recordingsTick + (if (dictation.listening) 1 else 0)) { text -> reading = false; val (t, c) = insertPhrase(body.text, body.text.length, text); body = TextFieldValue(t, TextRange(c)) }
            HorizontalDivider()
            val words = remember(body.text) { Markdown.plainText(body.text).split(' ').count { it.isNotBlank() } }
            Text("$words words" + if (original != null) "  ·  saved" else "", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }
        }
        }
    }
    val notePid = original?.projectId ?: project?.id
    if (newSource && notePid != null) SourceDialog(vm, null, notePid, presetHabit = habitId.takeIf { taskId == null }, presetTask = taskId, presetNote = id) { newSource = false }
    if (newMistake && notePid != null) MistakeDialog(vm, null, notePid, presetHabit = habitId, presetTask = taskId) { mid ->
        newMistake = false
        if (mid != null) vm.run { vm.repo.attachNoteToMistake(mid, id); vm.toast("Mistake logged with this note attached") }
    }
    if (pickSource) {
        val pid = original?.projectId ?: project?.id
        if (pid == null) { pickSource = false; vm.toast("Pick a project first") }
        else AttachSourceDialog(vm, SourceTarget.NOTE, id, pid) { pickSource = false; reading = true }
    }
    if (confirmDeleteNote) ConfirmDelete("this note", title.ifBlank { null }, onDismiss = { confirmDeleteNote = false }) {
        vm.run { vm.repo.deleteNote(id); nav.backOrHome() }
    }
    if (aiOpen) AiNoteDialog(
        title = title, body = body.text, topic = taskId?.let { taskById[it]?.title } ?: habitId?.let { habitById[it]?.name },
        onSetup = { aiOpen = false; nav.navigate(Routes.AI_CARDS) },
        onDismiss = { aiOpen = false },
    ) { newTitle2, markdown, replace ->
        aiOpen = false
        beforeAi = title to body.text
        val text = if (replace || body.text.isBlank()) markdown else body.text.trimEnd() + "\n\n" + markdown
        body = TextFieldValue(text, TextRange(text.length))
        if (newTitle2.isNotBlank() && (title.isBlank() || replace)) title = newTitle2
        reading = true
    }
    if (pickTask) TaskPickerDialog(vm, "Attach this note to", onDismiss = { pickTask = false }) { t ->
        pickTask = false
        taskId = t.id; habitId = t.habitId
        if (title.isBlank()) title = "Untitled"
        saveNow()
    }
    if (pickMistake) MistakePickerDialog(vm, "Attach this note to a mistake", onDismiss = { pickMistake = false }) { m ->
        pickMistake = false
        saveNow()
        vm.run { vm.repo.attachNoteToMistake(m.id, id); vm.toast("Attached to ${m.title}") }
    }
    if (pickHabit) HabitPickerDialog(vm, "Attach this note to a habit", onDismiss = { pickHabit = false }) { h ->
        pickHabit = false
        taskId = null; habitId = h.id
        if (title.isBlank()) title = "Untitled"
        saveNow()
    }
    if (aiCards) {
        val sel = body.text.substring(body.selection.min, body.selection.max).trim()
        NoteCardsDialog(vm, title = title, text = sel.ifBlank { body.text }, fromSelection = sel.isNotBlank(),
            taskId = taskId, habitId = habitId, noteId = original?.id ?: id,
            topic = taskId?.let { taskById[it]?.title } ?: habitId?.let { habitById[it]?.name },
            onSetup = { aiCards = false; nav.navigate(Routes.AI_CARDS) }, onDismiss = { aiCards = false })
    }
    makeTask?.let { start ->
        TaskFromTextDialog(vm, start, defaultHabit = taskId?.let { taskById[it]?.habitId } ?: habitId, noteTitle = title, onDismiss = { makeTask = null })
    }
}

/** Formatting buttons that wrap the selection or start a line, plus dictation and pictures. */
@Composable
private fun FormatBar(dictation: DictationState, startVoice: Boolean, recordTo: () -> File?, onError: (String) -> Unit, onDictated: (String) -> Unit,
                      onImage: () -> Unit, onFile: () -> Unit, apply: ((TextFieldValue) -> TextFieldValue) -> Unit) {
    Surface(tonalElevation = 2.dp) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            MicButton(dictation, onError, startVoice, recordTo, onDictated)
            IconButton(onClick = onImage) { Icon(Icons.Outlined.Image, "Add a picture") }
            IconButton(onClick = onFile) { Icon(Icons.Outlined.AttachFile, "Attach files") }
            IconButton(onClick = { apply { wrap(it, "**") } }) { Icon(Icons.Outlined.FormatBold, "Bold") }
            IconButton(onClick = { apply { wrap(it, "*") } }) { Icon(Icons.Outlined.FormatItalic, "Italic") }
            IconButton(onClick = { apply { linePrefix(it, "## ") } }) { Icon(Icons.Outlined.Title, "Heading") }
            IconButton(onClick = { apply { linePrefix(it, "- ") } }) { Icon(Icons.AutoMirrored.Outlined.FormatListBulleted, "Bullet list") }
            IconButton(onClick = { apply { linePrefix(it, "- [ ] ") } }) { Icon(Icons.Outlined.CheckBox, "Checkbox") }
            IconButton(onClick = { apply { linePrefix(it, "> ") } }) { Icon(Icons.Outlined.FormatQuote, "Quote") }
            IconButton(onClick = { apply { wrap(it, "`") } }) { Icon(Icons.Outlined.Code, "Code") }
            Box {
                var mathMenu by remember { mutableStateOf(false) }
                IconButton(onClick = { mathMenu = true }) { Icon(Icons.Outlined.Functions, "Maths formula (LaTeX)") }
                DropdownMenu(mathMenu, { mathMenu = false }) {
                    DropdownMenuItem(text = { Text("Formula in the line   \$x^2\$") }, onClick = { mathMenu = false; apply { wrap(it, "$") } })
                    DropdownMenuItem(text = { Text("Formula on its own line   \$\$ \$\$") }, onClick = { mathMenu = false; apply { wrap(it, "\n$$\n", "\n$$\n") } })
                }
            }
            IconButton(onClick = { apply { wrap(it, "[", "](https://)") } }) { Icon(Icons.Outlined.InsertLink, "Link") }
            IconButton(onClick = { apply { wrap(it, "[[", "]]") } }) { Icon(Icons.AutoMirrored.Outlined.MenuBook, "Link to a note") }
        }
    }
}

/**
 * The note's dictation recordings: play one, write it out again with Whisper (for when the phone
 * stopped part way, or the text came out wrong), or delete it.
 */
@Composable
fun RecordingsPanel(vm: AppViewModel, noteId: String, tick: Int, onText: (String) -> Unit) {
    val app = vm.app
    var files by remember { mutableStateOf<List<File>>(emptyList()) }
    var open by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick, reload) { files = Recordings.list(app, noteId) }
    var playing by remember { mutableStateOf<File?>(null) }
    var progress by remember { mutableStateOf<Pair<File, Float>?>(null) }
    var confirm by remember { mutableStateOf<File?>(null) }
    val player = remember { arrayOfNulls<MediaPlayer>(1) }
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) { onDispose { player[0]?.release() } }
    if (files.isEmpty()) return
    Surface(tonalElevation = 1.dp) {
        Column(Modifier.fillMaxWidth()) {
            TextButton(onClick = { open = !open }, Modifier.padding(horizontal = 8.dp)) {
                Text("${files.size} dictation recording${if (files.size == 1) "" else "s"}" + if (open) "" else ", tap to see")
            }
            if (open) files.forEach { f ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(f.nameWithoutExtension.replace('-', ' '), style = MaterialTheme.typography.bodyMedium)
                        Text("${Recordings.seconds(f) / 60}:${"%02d".format(Recordings.seconds(f) % 60)}", style = MaterialTheme.typography.labelSmall)
                        progress?.takeIf { it.first == f }?.let { LinearProgressIndicator(progress = { it.second }, modifier = Modifier.fillMaxWidth()) }
                    }
                    IconButton(onClick = {
                        player[0]?.release(); player[0] = null
                        if (playing == f) { playing = null } else runCatching {
                            player[0] = MediaPlayer().apply { setDataSource(f.path); prepare(); setOnCompletionListener { playing = null }; start() }
                            playing = f
                        }.onFailure { vm.toast("The recording could not be played") }
                    }) { Icon(if (playing == f) Icons.Outlined.Stop else Icons.Outlined.PlayArrow, if (playing == f) "Stop" else "Play") }
                    TextButton(onClick = {
                        if (dictationBlocker(app) != null) { vm.toast("Set up Whisper in Voice settings to write out recordings"); return@TextButton }
                        progress = f to 0f
                        scope.launch {
                            val parts = StringBuilder()
                            runCatching { Recordings.transcribe(app, f, { progress = f to it }) { parts.append(it).append(' ') } }.unlessCancelled()
                                .onFailure { vm.toast(it.message ?: "Whisper failed") }
                            progress = null
                            if (parts.isNotBlank()) onText(parts.toString().trim()) else vm.toast("No speech found in the recording")
                        }
                    }, enabled = progress == null) { Text("Write out") }
                    IconButton(onClick = { confirm = f }) { Icon(Icons.Outlined.Delete, "Delete recording") }
                }
            }
        }
    }
    confirm?.let { f ->
        ConfirmDelete("this recording", onDismiss = { confirm = null }) { player[0]?.release(); player[0] = null; playing = null; vm.run { app.trashBox.recording(f); reload++ } }
    }
}

/** Picks a habit of the active project. */
@Composable
fun HabitPickerDialog(vm: AppViewModel, title: String, onDismiss: () -> Unit, onPick: (app.focusproject.data.Habit) -> Unit) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val habits = habitById.values.filter { it.projectId == project?.id && it.deletedAt == null }.sortedBy { it.sortOrder }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (habits.isEmpty()) Text("No habits yet. Add one in Plan.")
            habits.forEach { h -> TextButton(onClick = { onPick(h) }, Modifier.fillMaxWidth()) { Text(h.name, Modifier.fillMaxWidth()) } }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

/** Turns selected text into a task with the full task dialog: habit, description, due date, subtasks and more. */
@Composable
fun TaskFromTextDialog(vm: AppViewModel, start: String, defaultHabit: String?, noteTitle: String, onDismiss: () -> Unit) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val all by vm.habits.collectAsStateWithLifecycle()
    val habits = all.filter { !app.focusproject.data.Repository.isReviewHabit(it.id) }
    val lines = start.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val first = lines.firstOrNull().orEmpty().removePrefix("- ").removePrefix("[ ] ").take(120)
    val rest = lines.drop(1).joinToString("\n")
    val from = if (noteTitle.isNotBlank()) "From the note [[${noteTitle}]]" else ""
    TaskEditDialog(vm, project?.id, habits, null, habits.firstOrNull { it.id == defaultHabit },
        initialTitle = first, initialNotes = listOf(rest, from).filter { it.isNotBlank() }.joinToString("\n\n"),
        onCreated = { vm.toast("Task added") }, onClose = onDismiss)
}



/**
 * "Make cards with AI" from a note: the AI drafts cards from the note (or the selected part), the user
 * unticks the ones they do not want, and the rest are saved under the note's task or habit with the note as source.
 */
@Composable
private fun NoteCardsDialog(
    vm: AppViewModel, title: String, text: String, fromSelection: Boolean, taskId: String?, habitId: String?, noteId: String,
    topic: String?, onSetup: () -> Unit, onDismiss: () -> Unit,
) {
    val ai = remember { app.focusproject.study.AiSettings(vm.app) }
    var drafts by remember { mutableStateOf<List<app.focusproject.study.Draft>?>(null) }
    var keep by remember { mutableStateOf(setOf<Int>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf(taskId) }
    var pickTask by remember { mutableStateOf(false) }
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        if (!ai.ready) return@LaunchedEffect
        runCatching { app.focusproject.study.CardWriter(ai).fromNote(title, text, topic) }.unlessCancelled()
            .onSuccess { drafts = it; keep = it.indices.toSet() }
            .onFailure { error = it.message ?: "The AI writer did not work" }
    }
    if (pickTask) TaskPickerDialog(vm, "Put the cards under", onDismiss = { pickTask = false }) { t -> pickTask = false; target = t.id }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Cards from this note") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                when {
                    !ai.ready -> Text("Set up the AI writer first: choose a service and add your key.")
                    error != null -> Text(error!!, color = MaterialTheme.colorScheme.error)
                    drafts == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); HGap(12)
                        Text(if (fromSelection) "Reading the selected part of the note" else "Reading the note")
                    }
                    else -> {
                        AssistChip(onClick = { pickTask = true }, label = {
                            Text(target?.let { taskById[it]?.title } ?: if (habitId != null) "Under the note's habit" else "Choose a task",
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        })
                        Text("${keep.size} of ${drafts!!.size} chosen", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        drafts!!.forEachIndexed { i, d ->
                            Row(Modifier.fillMaxWidth().clickable { keep = if (i in keep) keep - i else keep + i }.padding(vertical = 4.dp)) {
                                Checkbox(i in keep, { keep = if (it) keep + i else keep - i })
                                Column(Modifier.weight(1f).padding(top = 12.dp)) {
                                    MarkdownView(d.front, textStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                                    MarkdownView(d.back, textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            when {
                !ai.ready -> TextButton(onClick = onSetup) { Text("Set up") }
                drafts != null -> TextButton(enabled = keep.isNotEmpty() && !saving && (target != null || habitId != null), onClick = {
                    saving = true
                    val chosen = drafts!!.filterIndexed { i, _ -> i in keep }
                    vm.run {
                        chosen.forEach { d ->
                            vm.repo.createCard(null, d.front, d.back, taskId = target, noteId = noteId, reverse = d.reverse,
                                habitId = if (target == null) habitId else null)
                        }
                        vm.toast("${chosen.size} card${if (chosen.size == 1) "" else "s"} added")
                        onDismiss()
                    }
                }) { Text("Add ${keep.size}") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("Cancel") } },
    )
}
