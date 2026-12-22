package app.focusproject.ui.screens

import app.focusproject.ui.many
import app.focusproject.ui.appear
import app.focusproject.ui.LocalMotion
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import app.focusproject.ui.glide
import app.focusproject.ui.Folding
import app.focusproject.data.unlessCancelled
import app.focusproject.ui.ConfirmDelete
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import app.focusproject.ui.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.data.Deck
import app.focusproject.data.Habit
import app.focusproject.data.TaskItem
import app.focusproject.notes.DictationState
import app.focusproject.notes.Markdown
import app.focusproject.notes.MicButton
import app.focusproject.notes.insertPhrase
import app.focusproject.study.Fsrs
import app.focusproject.study.StudyQueue
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.EmptyState
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.MarkdownView
import app.focusproject.ui.Routes
import app.focusproject.ui.asColor
import app.focusproject.ui.backOrHome
import app.focusproject.ui.rememberNow
import kotlinx.coroutines.flow.emptyFlow
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import app.focusproject.data.Card as FlashCard

private fun startOfToday() = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

/** Status of a card in a few words. */
fun cardStatus(c: FlashCard, now: Long): String = when {
    c.suspended -> "Suspended"
    c.state == Fsrs.NEW -> "New"
    c.due <= now -> if (c.state == Fsrs.REVIEW) "Due now" else "Learning, due now"
    c.state != Fsrs.REVIEW -> "Learning, next in " + Fsrs.describe(c.due - now)
    else -> "Next in " + Fsrs.describe(c.due - now) + "  ·  remembered for ${c.stability.roundToInt().coerceAtLeast(1)} d"
}

/** Every flashcard of the project, grouped by habit and task. Cards live with the task they are about. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardsScreen(vm: AppViewModel, nav: NavHostController) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val now = rememberNow(60_000)
    val cards by remember(project?.id) { project?.let { vm.repo.dao.observeCardsOfProject(it.id) } ?: emptyFlow() }.collectAsState(emptyList())
    val decks by remember(project?.id) { project?.let { vm.repo.dao.observeDecks(it.id) } ?: emptyFlow() }.collectAsState(emptyList())
    var settings by remember { mutableStateOf(false) }
    var pickTask by remember { mutableStateOf<String?>(null) } // "card" or "voice"
    var newToday by remember { mutableIntStateOf(0) }
    LaunchedEffect(cards.size, now / 600_000) { newToday = vm.repo.dao.newCardsStudiedSince(startOfToday()) }
    val newLeft = (vm.app.prefs.newCardsPerDay - newToday).coerceAtLeast(0)
    val live = cards.filter { !it.suspended }
    val due = live.count { it.state != Fsrs.NEW && it.due <= now }
    val newAvail = minOf(newLeft, live.count { it.state == Fsrs.NEW })
    val byTask = cards.filter { it.taskId != null }.groupBy { it.taskId!! }
    val loose = decks.filter { it.taskId == null }
    val looseCounts = cards.filter { it.taskId == null }.groupBy { it.deckId }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Flashcards") }, actions = {
                IconButton(onClick = { nav.navigate(Routes.CARD_STATS) }) { Icon(Icons.Outlined.BarChart, "Statistics") }
                IconButton(onClick = { settings = true }) { Icon(Icons.Outlined.Settings, "Study settings") }
            })
        },
        floatingActionButton = {
            if (project != null) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ExtendedFloatingActionButton(onClick = { pickTask = "voice" }, icon = { Icon(Icons.Outlined.RecordVoiceOver, "Voice card assistant") }, text = { Text("Speak") })
                ExtendedFloatingActionButton(onClick = { pickTask = "card" }, icon = { Icon(Icons.Outlined.Add, "New card") }, text = { Text("Card") })
            }
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp)) {
            item {
                ElevatedCard(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (due + newAvail == 0) "All caught up" else "$due due, $newAvail new", style = MaterialTheme.typography.titleLarge)
                            Text("${many(cards.size, "card")} in ${many(byTask.size, "task")}  ·  ${live.count { it.state == Fsrs.REVIEW && it.stability >= 21 }} well learned",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (due + newAvail > 0) Button(onClick = { nav.navigate(Routes.study("all")) }) { Text("Study") }
                    }
                }
            }
            val toLearn = cards.filter { it.toLearn && it.deletedAt == null }
            if (toLearn.isNotEmpty()) item(key = "to-learn") {
                var open by remember { mutableStateOf(false) }
                Column(glide()) { Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { open = !open },
                    colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.School, null); HGap(10)
                        Column(Modifier.weight(1f)) {
                            Text("To learn", style = MaterialTheme.typography.titleMedium)
                            Text("${toLearn.size} card${if (toLearn.size == 1) "" else "s"} marked  ·  tap to ${if (open) "hide" else "show"}", style = MaterialTheme.typography.labelMedium)
                        }
                        FilledTonalButton(onClick = { nav.navigate(Routes.study("tolearn")) }) { Text("Practise") }
                    }
                }
                Folding(open) { toLearn.forEach { c -> CardRow(c, now, c.taskId?.let { taskById[it]?.title }) { nav.navigate(Routes.card(c.deckId, c.id)) } } } }
            }
            if (cards.isEmpty()) item {
                EmptyState(Icons.Outlined.Layers, "No flashcards yet",
                    "Open a task in Plan and tap its card icon, or tap Card or Speak here. Cards come back just before you would forget them.")
            }
            val groups = byTask.entries.groupBy { taskById[it.key]?.habitId }
            groups.entries.sortedBy { habitById[it.key ?: ""]?.name ?: "~" }.forEach { (habitId, entries) ->
                val habit = habitId?.let { habitById[it] }
                item(key = "h-$habitId") {
                    Row(glide().padding(top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Layers, null, tint = habit?.color?.asColor() ?: MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        HGap(8)
                        Text(habit?.name ?: "Other tasks", style = MaterialTheme.typography.titleSmall)
                    }
                }
                items(entries.sortedBy { taskById[it.key]?.title }, key = { "t-" + it.key }) { (taskId, list) ->
                    val task = taskById[taskId]
                    val d = list.count { !it.suspended && it.state != Fsrs.NEW && it.due <= now }
                    val n = list.count { !it.suspended && it.state == Fsrs.NEW }
                    Card(glide().fillMaxWidth().padding(vertical = 3.dp).clickable { nav.navigate(Routes.task(taskId, "cards")) }) {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(task?.title ?: "Deleted task", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(many(list.size, "card") + (if (n > 0) "  ·  $n new" else ""), style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (d + n > 0) FilledTonalButton(onClick = { nav.navigate(Routes.study("task:$taskId")) }) { Text(if (d > 0) "$d due" else "Learn") }
                        }
                    }
                }
            }
            if (loose.isNotEmpty()) {
                item { Text("Decks not tied to a task", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)) }
                items(loose, key = { it.id }) { d ->
                    Card(Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable { nav.navigate(Routes.deck(d.id)) }) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(d.name, style = MaterialTheme.typography.titleMedium)
                                Text(many(looseCounts[d.id]?.size ?: 0, "card"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
    if (settings) StudySettingsDialog(vm) { settings = false }
    pickTask?.let { what ->
        TaskPickerDialog(vm, title = if (what == "voice") "Which task are the cards about?" else "Card for which task?", onDismiss = { pickTask = null }) { t ->
            pickTask = null
            nav.navigate(if (what == "voice") Routes.cardAssistant(t.id) else Routes.card(null, "new", t.id))
        }
    }
}

/** Picks a task of the active project, grouped by habit, with search. */
@Composable
fun TaskPickerDialog(vm: AppViewModel, title: String, onDismiss: () -> Unit, onPick: (TaskItem) -> Unit) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val locks by vm.locks.collectAsStateWithLifecycle()
    var q by remember { mutableStateOf("") }
    var showLocked by remember { mutableStateOf(false) }
    val tasks = taskById.values.filter { it.projectId == project?.id && it.deletedAt == null && (showLocked || it.id !in locks) && (q.isBlank() || it.title.contains(q, true)) }
        .sortedWith(compareBy({ habitById[it.habitId]?.sortOrder ?: 0 }, { it.status == "DONE" }, { it.sortOrder }))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, label = { Text("Search tasks") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (locks.isNotEmpty()) TextButton(onClick = { showLocked = !showLocked }) {
                    Text(if (showLocked) "Hide locked tasks" else "Show ${locks.size} locked task${if (locks.size == 1) "" else "s"}")
                }
                Gap()
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    var last: String? = null
                    tasks.forEach { t ->
                        if (t.habitId != last) {
                            last = t.habitId
                            val h: Habit? = habitById[t.habitId]
                            item(key = "h" + t.habitId) { Text(h?.name ?: "", style = MaterialTheme.typography.labelLarge, color = h?.color?.asColor() ?: MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)) }
                        }
                        item(key = t.id) {
                            Text(t.title, Modifier.fillMaxWidth().clickable { onPick(t) }.padding(vertical = 10.dp, horizontal = 4.dp),
                                color = if (t.status == "DONE") MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    if (tasks.isEmpty()) item { Text("No tasks. Add tasks in Plan first.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Spaced repetition settings. */
@Composable
fun StudySettingsDialog(vm: AppViewModel, onDismiss: () -> Unit) {
    val prefs = vm.app.prefs
    @Suppress("UNUSED_VARIABLE") val tick by prefs.changes.collectAsState()
    var steps by remember { mutableStateOf(prefs.learningSteps) }
    var relearn by remember { mutableStateOf(prefs.relearningSteps) }
    AlertDialog(
        onDismissRequest = { prefs.learningSteps = steps; prefs.relearningSteps = relearn; onDismiss() },
        title = { Text("Study settings") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Cards are scheduled with FSRS, the algorithm Anki uses. It learns how fast you forget each card.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Gap()
                Text("Target recall: ${(prefs.fsrsRetention * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge)
                Slider(prefs.fsrsRetention, { prefs.fsrsRetention = (it * 100).roundToInt() / 100f }, valueRange = 0.75f..0.97f)
                Text("Higher means you remember more and review more often. 90% suits most study.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Gap()
                Text("New cards per day: ${prefs.newCardsPerDay}", style = MaterialTheme.typography.labelLarge)
                Slider(prefs.newCardsPerDay.toFloat(), { prefs.newCardsPerDay = it.roundToInt() }, valueRange = 0f..200f)
                Gap()
                OutlinedTextField(steps, { steps = it }, label = { Text("Learning steps (minutes)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(relearn, { relearn = it }, label = { Text("Relearning steps (minutes)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Gap()
                Text("Longest interval: ${prefs.maxIntervalDays / 365} years", style = MaterialTheme.typography.labelLarge)
                Slider(prefs.maxIntervalDays.toFloat(), { prefs.maxIntervalDays = (it / 365).roundToInt().coerceAtLeast(1) * 365 }, valueRange = 365f..36500f)
            }
        },
        confirmButton = { TextButton(onClick = { prefs.learningSteps = steps; prefs.relearningSteps = relearn; onDismiss() }) { Text("Done") } },
    )
}

/** The cards of one task: due summary, study, add, speak, and the list. */
@Composable
fun TaskCardsPane(vm: AppViewModel, nav: NavHostController, taskId: String, modifier: Modifier = Modifier) {
    val cards by remember(taskId) { vm.repo.dao.observeCardsOfTask(taskId) }.collectAsState(emptyList())
    val now = rememberNow(60_000)
    val due = cards.count { !it.suspended && it.state != Fsrs.NEW && it.due <= now }
    val new = cards.count { !it.suspended && it.state == Fsrs.NEW }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("$due due  ·  $new new", style = MaterialTheme.typography.titleMedium)
                    Text(many(cards.size, "card"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = { nav.navigate(Routes.cardAssistant(taskId)) }) { Icon(Icons.Outlined.RecordVoiceOver, null); HGap(6); Text("Speak") }
                HGap(8)
                Button(onClick = { nav.navigate(Routes.study("task:$taskId")) }, enabled = due + new > 0) { Icon(Icons.Outlined.School, null); HGap(6); Text("Study") }
            }
        }
        if (cards.isEmpty()) item {
            EmptyState(Icons.Outlined.Layers, "No cards for this task", "Tap Card to write one, or Speak to make cards by voice: say \"question\", then \"answer\".")
        }
        items(cards, key = { it.id }) { c -> Box(glide()) { CardRow(c, now) { nav.navigate(Routes.card(c.deckId, c.id)) } } }
    }
}

@Composable
fun CardRow(c: FlashCard, now: Long, taskTitle: String? = null, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick)) {
        Row(Modifier.padding(16.dp)) {
            Column(Modifier.weight(1f)) {
                Text(Markdown.plainText(c.front), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(Markdown.plainText(c.back), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(listOfNotNull(taskTitle, cardStatus(c, now)).joinToString("  ·  "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                if (c.toLearn) app.focusproject.ui.ToLearnBadge(Modifier.padding(top = 2.dp))
            }
            if (c.reverseOf != null) Icon(Icons.Outlined.SwapHoriz, "Reverse card", tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(18.dp))
        }
    }
}

/** A deck that is not tied to a task (from before cards belonged to tasks). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeckScreen(vm: AppViewModel, nav: NavHostController, deckId: String) {
    val deck by remember(deckId) { vm.repo.dao.observeDeck(deckId) }.collectAsState(null)
    val cards by remember(deckId) { vm.repo.dao.observeCards(deckId) }.collectAsState(emptyList())
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val now = rememberNow(60_000)
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val due = cards.count { !it.suspended && (it.state == Fsrs.NEW || it.due <= now) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(deck?.name ?: "Deck", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                actions = {
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Deck options") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text("Rename deck") }, leadingIcon = { Icon(Icons.Outlined.Edit, null) }, onClick = { menu = false; rename = true })
                            DropdownMenuItem(text = { Text("Delete deck") }, leadingIcon = { Icon(Icons.Outlined.Delete, null) }, onClick = { menu = false; confirmDelete = true })
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { nav.navigate(Routes.card(deckId, "new")) }, icon = { Icon(Icons.Outlined.Add, "New card") }, text = { Text("Card") })
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("$due to study  ·  ${many(cards.size, "card")}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Button(onClick = { nav.navigate(Routes.study(deckId)) }, enabled = due > 0) { Icon(Icons.Outlined.School, null); HGap(6); Text("Study") }
                }
                Text("Tip: open a card and choose a task to file it there.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(cards, key = { it.id }) { c -> Box(glide()) { CardRow(c, now, c.taskId?.let { taskById[it]?.title }) { nav.navigate(Routes.card(deckId, c.id)) } } }
        }
    }
    if (rename && deck != null) {
        var name by remember { mutableStateOf(deck!!.name) }
        AlertDialog(onDismissRequest = { rename = false }, title = { Text("Rename deck") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { vm.run { vm.repo.updateDeck(deckId, name, deck!!.description) }; rename = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { rename = false }) { Text("Cancel") } })
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete deck") },
        text = { Text("Delete ${deck?.name} and its ${many(cards.size, "card")}? They stay in the recycle bin and can be put back.") },
        confirmButton = { TextButton(onClick = { vm.run { vm.repo.deleteDeck(deckId); nav.backOrHome() }; confirmDelete = false }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
}

/**
 * Writes or edits a card. A new card belongs to [taskId] (or [deckId] for an old deck).
 * "Also add reverse card" makes the back-to-front card too. "Save and add another" keeps the screen open.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardEditorScreen(vm: AppViewModel, nav: NavHostController, deckId: String?, cardId: String, taskId: String? = null, noteId: String? = null, front0: String? = null, habitId: String? = null,
                     aiFromNote: Boolean = false) {
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    var front by remember { mutableStateOf(TextFieldValue(if (aiFromNote) "" else front0 ?: "")) }
    var back by remember { mutableStateOf(TextFieldValue("")) }
    var existing by remember { mutableStateOf<FlashCard?>(null) }
    var hasReverse by remember { mutableStateOf(false) }
    var task by remember { mutableStateOf(taskId) }
    var reverse by remember { mutableStateOf(false) }
    var toLearn by remember { mutableStateOf(false) }
    var added by remember { mutableIntStateOf(0) }
    var pickTask by remember { mutableStateOf(false) }
    val frontMic = remember { DictationState() }
    val backMic = remember { DictationState() }
    LaunchedEffect(cardId) {
        if (cardId != "new") vm.repo.dao.card(cardId)?.let {
            existing = it; task = it.taskId; toLearn = it.toLearn
            front = TextFieldValue(it.front); back = TextFieldValue(it.back)
            hasReverse = it.reverseOf != null || vm.repo.dao.reverseCard(it.id) != null
        }
    }
    /** More cards the AI wrote beyond the one in the editor, and which of them to save with it. */
    var extra by remember { mutableStateOf<List<app.focusproject.study.Draft>>(emptyList()) }
    var keep by remember { mutableStateOf<Set<Int>>(emptySet()) }
    fun takeDrafts(cards: List<app.focusproject.study.Draft>) {
        val first = cards.firstOrNull() ?: run { vm.toast("The AI writer returned nothing"); return }
        front = TextFieldValue(first.front); back = TextFieldValue(first.back)
        extra = cards.drop(1); keep = extra.indices.toSet()
    }
    fun save(again: Boolean) = vm.run {
        val e = existing
        if (e == null) {
            val made = vm.repo.createCard(deckId, front.text, back.text, taskId = task, noteId = noteId, reverse = reverse, habitId = if (task == null) habitId else null).toMutableList()
            val more = extra.filterIndexed { i, _ -> i in keep }.filter { it.front.isNotBlank() }
            more.forEach { d -> made += vm.repo.createCard(deckId, d.front, d.back, taskId = task, noteId = noteId, reverse = reverse, habitId = if (task == null) habitId else null) }
            if (toLearn) made.forEach { vm.repo.setToLearn("CARD", it.id, true) }
            if (more.isNotEmpty()) { added += more.size * (if (reverse) 2 else 1); vm.toast("${more.size + 1} cards added") }
            extra = emptyList(); keep = emptySet()
        } else {
            vm.repo.updateCard(e.id, front.text, back.text)
            if (toLearn != e.toLearn) vm.repo.setToLearn("CARD", e.id, toLearn)
            if (task != null && task != e.taskId) vm.repo.moveCard(e.id, task!!)
        }
        if (again) { front = TextFieldValue(""); back = TextFieldValue(""); added += if (reverse) 2 else 1 } else nav.backOrHome()
    }
    var writing by remember { mutableStateOf(false) }
    val aiScope = androidx.compose.runtime.rememberCoroutineScope()
    // From a note: the AI reads it (or the selected part) and drafts the cards; only once, not on every return.
    var fromNoteDone by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var readingNote by remember { mutableStateOf(false) }
    LaunchedEffect(aiFromNote, noteId) {
        if (!aiFromNote || noteId == null || fromNoteDone) return@LaunchedEffect
        fromNoteDone = true
        val n = vm.repo.dao.note(noteId) ?: return@LaunchedEffect
        val text = front0?.takeIf { it.isNotBlank() } ?: n.body
        readingNote = true
        runCatching { app.focusproject.study.CardWriter(app.focusproject.study.AiSettings(vm.app)).fromNote(n.title, text, task?.let { taskById[it]?.title }) }.unlessCancelled()
            .onSuccess { takeDrafts(it) }
            .onFailure { vm.toast("The AI writer did not work. ${it.message}") }
        readingNote = false
    }
    /** Lets the AI writer tidy or finish the card: a question alone gets an answer. */
    fun writeWithAi() {
        val ai = app.focusproject.study.AiSettings(vm.app)
        if (!ai.ready) { vm.toast("Set up the AI writer first"); nav.navigate(Routes.AI_CARDS); return }
        if (front.text.isBlank() && back.text.isBlank()) { vm.toast("Write or dictate the question first"); return }
        writing = true
        aiScope.launch {
            val topic = task?.let { taskById[it]?.title }
            runCatching {
                val w = app.focusproject.study.CardWriter(ai)
                // A question with no answer yet is answered (the tidy-up prompt only uses what it is given).
                if (back.text.isBlank()) w.explainAll(front.text, app.focusproject.study.CardKind.CONCEPT, topic) else w.write("Question: ${front.text}\nAnswer: ${back.text}", topic)
            }.unlessCancelled()
                .onSuccess { cards -> takeDrafts(cards) }
                .onFailure { vm.toast("The AI writer did not work. ${it.message}") }
            writing = false
        }
    }
    // Pages attached as context for "Explain to AI": (name, readable text).
    var material by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    fun attachText(name: String, html: String) {
        val text = app.focusproject.study.PageText.extract(html)
        if (text.isBlank()) { vm.toast("Nothing readable in $name"); return }
        material = material.filter { it.first != name } + (name to text)
    }
    val pageFile = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) aiScope.launch {
            runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val name = ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null } ?: "Page"
                    name to (ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().take(3_000_000).toByteArray().decodeToString() } ?: "")
                }
            }.unlessCancelled().onSuccess { (n, html) -> attachText(n, html) }.onFailure { vm.toast("Could not read the file: ${it.message}") }
        }
    }
    val allSources by vm.sources.collectAsStateWithLifecycle()
    var cardNote by remember { mutableStateOf<app.focusproject.data.Note?>(null) }
    LaunchedEffect(noteId) { cardNote = noteId?.let { vm.repo.dao.note(it) } }
    // Pages already in the app: page sources, and the pages of the note this card comes from.
    val pageChoices = remember(allSources, cardNote) {
        cardNote?.body?.let { app.focusproject.ui.notePages(it) }.orEmpty() +
            allSources.filter { SourceFiles.isPage(it) }.map { it.title to "sources/${it.file}" }
    }
    fun attachStored(name: String, path: String) = aiScope.launch {
        runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { java.io.File(ctx.filesDir, path).readText() } }.unlessCancelled()
            .onSuccess { attachText(name, it) }.onFailure { vm.toast("Could not read $name") }
    }
    var explainOpen by remember { mutableStateOf(cardId == "new") }
    var explainText by remember { mutableStateOf("") }
    var explaining by remember { mutableStateOf<app.focusproject.study.CardKind?>(null) }
    /** "Explain to AI": the student says what the card is about, the AI writes one card of the chosen kind. */
    fun explainWithAi(kind: app.focusproject.study.CardKind) {
        val ai = app.focusproject.study.AiSettings(vm.app)
        if (!ai.ready) { vm.toast("Set up the AI writer first"); nav.navigate(Routes.AI_CARDS); return }
        val what = explainText.ifBlank { listOf(front.text, back.text).filter { it.isNotBlank() }.joinToString("\n") }
        if (what.isBlank() && material.isEmpty()) { vm.toast("Say or type what the card is about, or attach a page, first"); return }
        explaining = kind
        aiScope.launch {
            runCatching { app.focusproject.study.CardWriter(ai).explainAll(what, kind, task?.let { taskById[it]?.title }, app.focusproject.study.PageText.combine(material)) }.unlessCancelled()
                .onSuccess { takeDrafts(it) }
                .onFailure { vm.toast("The AI writer did not work. ${it.message}") }
            explaining = null
        }
    }
    var confirmCard by remember { mutableStateOf<app.focusproject.data.Card?>(null) }
    confirmCard?.let { c ->
        ConfirmDelete("this card", c.front.take(120), onDismiss = { confirmCard = null }) { vm.run { vm.repo.deleteCard(c.id); nav.backOrHome() } }
    }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (existing == null) "New card" else "Edit card") },
            navigationIcon = { IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
            actions = {
                existing?.let { c -> IconButton(onClick = { confirmCard = c }) { Icon(Icons.Outlined.Delete, "Delete card") } }
            },
        )
    }, floatingActionButton = {
        androidx.compose.material3.SmallFloatingActionButton(onClick = { if (!writing) writeWithAi() }, modifier = Modifier.imePadding()) {
            if (writing) androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Icon(Icons.Outlined.AutoAwesome, "Write with AI")
        }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AssistChip(onClick = { pickTask = true }, label = { Text(task?.let { taskById[it]?.title } ?: "Choose a task", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Outlined.TaskAlt, null, Modifier.size(18.dp)) })
                HGap(8)
                if (task != null) TextButton(onClick = { nav.navigate(Routes.task(task!!, "cards")) }) { Text("Open task") }
            }
            if (added > 0) Text("$added added", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            if (readingNote) Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); HGap(10)
                Text(if (front0.isNullOrBlank()) "The AI is reading the note and writing cards" else "The AI is writing cards from the selected text",
                    style = MaterialTheme.typography.bodyMedium)
            }
            ExplainToAi(explainOpen, { explainOpen = it }, explainText, { explainText = it }, explaining, ::explainWithAi,
                attached = material.map { it.first }, choices = pageChoices, onPickFile = { pageFile.launch(arrayOf("text/html", "application/xhtml+xml", "*/*")) },
                onPick = { (n, p) -> attachStored(n, p) }, onRemove = { n -> material = material.filter { it.first != n } })
            Gap(8)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Front", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                MicButton(frontMic, { vm.toast(it) }) { p -> val (t, c) = insertPhrase(front.text, front.selection.end, p); front = TextFieldValue(t, TextRange(c)) }
            }
            androidx.compose.material3.OutlinedTextField(front, { front = it }, placeholder = { Text(frontMic.partial.ifBlank { "Question" }) }, minLines = 3, modifier = Modifier.fillMaxWidth())
            Gap(16)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Back", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                MicButton(backMic, { vm.toast(it) }) { p -> val (t, c) = insertPhrase(back.text, back.selection.end, p); back = TextFieldValue(t, TextRange(c)) }
            }
            androidx.compose.material3.OutlinedTextField(back, { back = it }, placeholder = { Text(backMic.partial.ifBlank { "Answer" }) }, minLines = 4, modifier = Modifier.fillMaxWidth())
            if (existing == null && extra.isNotEmpty()) MoreAiCards(extra, keep, { keep = it }, onEdit = { i ->
                // Swap: the chosen card goes into the editor, the editor's card takes its place in the list.
                val d = extra[i]
                extra = extra.toMutableList().also { it[i] = app.focusproject.study.Draft(front.text, back.text) }
                front = TextFieldValue(d.front); back = TextFieldValue(d.back)
            }, onRemove = { i -> extra = extra.filterIndexed { j, _ -> j != i }; keep = keep.filter { it != i }.map { if (it > i) it - 1 else it }.toSet() })
            Gap(8)
            Row(Modifier.fillMaxWidth().clickable { toLearn = !toLearn }, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.School, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary); HGap(8)
                Text("To learn" + if (existing == null && extra.isNotEmpty()) " (all the cards saved)" else "", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(toLearn, { toLearn = it })
            }
            val e = existing
            when {
                e == null -> Row(Modifier.fillMaxWidth().clickable { reverse = !reverse }, verticalAlignment = Alignment.CenterVertically) {
                    Text("Also add reverse card (asks the answer, expects the question)", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(reverse, { reverse = it })
                }
                e.reverseOf != null -> Text("This is a reverse card. Editing it also edits the card it mirrors.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                !hasReverse -> TextButton(onClick = { vm.run { vm.repo.addReverse(e.id); hasReverse = true; vm.toast("Reverse card added") } }) {
                    Icon(Icons.Outlined.SwapHoriz, null); HGap(6); Text("Add reverse card")
                }
                else -> Text("Has a reverse card; edits apply to both.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (e != null && e.state != Fsrs.NEW) Text("${cardStatus(e, System.currentTimeMillis())}  ·  difficulty ${"%.1f".format(e.difficulty)} of 10  ·  ${e.reps} answers, ${e.lapses} forgotten",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(vertical = 8.dp))
            Gap(16)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val n = 1 + (if (existing == null) extra.indices.count { it in keep } else 0)
                Button(onClick = { save(false) }, enabled = front.text.isNotBlank() && (task != null || deckId != null)) { Text(if (n > 1) "Save $n cards" else "Save") }
                if (existing == null) OutlinedButton(onClick = { save(true) }, enabled = front.text.isNotBlank() && (task != null || deckId != null)) { Text("Save and add another") }
            }
        }
    }
    if (pickTask) TaskPickerDialog(vm, "File under which task?", onDismiss = { pickTask = false }) { task = it.id; pickTask = false }
}

/** A study session over "all" due cards of the project, one task ("task:<id>") or a deck. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudyScreen(vm: AppViewModel, nav: NavHostController, scope: String) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    var queue by remember { mutableStateOf<StudyQueue?>(null) }
    var card by remember { mutableStateOf<FlashCard?>(null) }
    var revealed by remember { mutableStateOf(false) }; var saving by remember { mutableStateOf(false) }
    var shownAt by remember { mutableLongStateOf(0L) }
    var again by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(0) }
    // Study time goes to the project's "Reviewing flashcards" habit: the time before each answer, at most a
    // minute per card (as Anki counts it), so a card left open while away does not count.
    val started = remember { System.currentTimeMillis() }
    // Time and answers per project: each card's time goes to the project its deck belongs to, never to whichever
    // project happens to be active when the screen closes.
    val perProject = remember { java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Int>>() }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            val totals = perProject.toMap()
            vm.app.appScope.launch {
                totals.forEach { (pid, v) -> if (v.first > 0) runCatching { vm.repo.recordReviewTime(pid, started, v.first, v.second) } }
            }
        }
    }
    LaunchedEffect(scope, project?.id) {
        val now = System.currentTimeMillis()
        val pool = when {
            scope == "all" -> project?.let { vm.repo.dao.cardsOfProject(it.id) }.orEmpty()
            // Practice of the marked cards: all of them now, due or not (answers still schedule them as usual).
            scope == "tolearn" -> project?.let { vm.repo.dao.cardsOfProject(it.id) }.orEmpty().filter { it.toLearn && !it.suspended }.map { it.copy(due = minOf(it.due, now)) }
            scope.startsWith("task:") -> vm.repo.dao.cardsOfTask(scope.removePrefix("task:"))
            else -> vm.repo.dao.cards(scope)
        }
        val newLeft = vm.app.prefs.newCardsPerDay - vm.repo.dao.newCardsStudiedSince(startOfToday())
        val q = StudyQueue(pool, now, newLeft)
        queue = q; total = q.remaining
        card = q.next(now); shownAt = System.currentTimeMillis()
    }
    val q = queue
    val title = if (scope.startsWith("task:")) taskById[scope.removePrefix("task:")]?.title ?: "Study" else if (scope == "tolearn") "To learn" else "Study"
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
            actions = { card?.let { c -> IconButton(onClick = { nav.navigate(Routes.card(c.deckId, c.id)) }) { Icon(Icons.Outlined.Edit, "Edit card") } } },
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(16.dp)) {
            if (q == null) return@Column
            val c = card
            if (c == null) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(Icons.Outlined.TaskAlt, null, Modifier.appear().size(64.dp), tint = MaterialTheme.colorScheme.primary)
                    Gap(16)
                    Text(if (q.answered == 0) "Nothing to study now" else "Session done", style = MaterialTheme.typography.headlineSmall)
                    if (q.answered > 0) Text("${q.answered} answers, ${q.answered - again} remembered", style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Gap(24)
                    Button(onClick = { nav.backOrHome() }) { Text("Done") }
                }
                return@Column
            }
            LinearProgressIndicator(progress = { (q.answered.toFloat() / (q.answered + q.remaining).coerceAtLeast(1)) }, modifier = Modifier.fillMaxWidth())
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${q.remaining} left", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                c.taskId?.let { taskById[it] }?.let { t ->
                    AssistChip(onClick = { nav.navigate(Routes.task(t.id, "cards")) }, label = { Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Outlined.TaskAlt, null, Modifier.size(16.dp)) })
                }
            }
            // The next card slides in while the answered one leaves, still showing its answer.
            val ms = (LocalMotion.current * 560).toInt()
            AnimatedContent(c to revealed, Modifier.fillMaxWidth().weight(1f), contentKey = { "${it.first.id} ${it.first.reps} ${it.first.lapses}" }, label = "card", transitionSpec = {
                if (ms == 0) EnterTransition.None togetherWith ExitTransition.None
                else (slideInHorizontally(tween(ms, easing = FastOutSlowInEasing)) { it / 2 } + fadeIn(tween(ms))) togetherWith (slideOutHorizontally(tween(ms, easing = FastOutSlowInEasing)) { -it / 2 } + fadeOut(tween(ms / 2)))
            }) { (c, open) ->
            ElevatedCard(Modifier.fillMaxSize().clickable(enabled = !open) { revealed = true },
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
                    if (c.state == Fsrs.NEW) Text("New card", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    MarkdownView(c.front, textStyle = MaterialTheme.typography.titleLarge)
                    AnimatedContent(open, label = "answer", transitionSpec = {
                        if (ms == 0) EnterTransition.None togetherWith ExitTransition.None else (slideInVertically(tween(ms, easing = FastOutSlowInEasing)) { it / 6 } + fadeIn(tween(ms))) togetherWith fadeOut(tween(ms / 4))
                    }) { shown ->
                        if (shown) Column {
                            HorizontalDivider(Modifier.padding(vertical = 16.dp))
                            MarkdownView(c.back)
                        } else Text("Tap to show the answer", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline,
                            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 32.dp))
                    }
                }
            }
            }
            Gap(16)
            if (!revealed) Button(onClick = { revealed = true }, modifier = Modifier.fillMaxWidth()) { Text("Show answer") }
            else {
                val preview = remember(c.id, c.reps) { vm.repo.preview(c) }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(Fsrs.AGAIN to "Again", Fsrs.HARD to "Hard", Fsrs.GOOD to "Good", Fsrs.EASY to "Easy").forEach { (g, label) ->
                        val content: @Composable () -> Unit = {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(label); Text(Fsrs.describe(preview[g] ?: 0), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        // One answer a card: a second tap while the first is being saved would count as another review.
                        val click = { if (!saving) { saving = true
                            vm.run { try {
                                val took = System.currentTimeMillis() - shownAt
                                val next = vm.repo.reviewCard(c.id, g, durationMs = took)
                                // The answer is saved first; then its time is added to its card's project.
                                runCatching {
                                    val pid = c.deckId?.let { vm.repo.dao.deck(it)?.projectId } ?: project?.id
                                    if (pid != null) perProject.merge(pid, took.coerceAtMost(60_000L) to 1) { x, y -> (x.first + y.first) to (x.second + y.second) }
                                }.unlessCancelled()
                                if (g == Fsrs.AGAIN) again++
                                val now = System.currentTimeMillis()
                                q.answer(c, next, now)
                                card = q.next(now); revealed = false; shownAt = System.currentTimeMillis()
                            } finally { saving = false } }
                        } }
                        if (g == Fsrs.GOOD) Button(onClick = click, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { content() }
                        else OutlinedButton(onClick = click, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { content() }
                    }
                }
            }
        }
    }
}


/** The card editor's "Explain to AI" section: a description box and the three kinds of card. */
@Composable
private fun ExplainToAi(
    open: Boolean, onOpen: (Boolean) -> Unit, text: String, onText: (String) -> Unit,
    busy: app.focusproject.study.CardKind?, onMake: (app.focusproject.study.CardKind) -> Unit,
    attached: List<String> = emptyList(), choices: List<Pair<String, String>> = emptyList(), onPickFile: () -> Unit = {},
    onPick: (Pair<String, String>) -> Unit = {}, onRemove: (String) -> Unit = {},
) {
    androidx.compose.material3.OutlinedCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clickable { onOpen(!open) }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            HGap(8)
            Text("Explain to AI", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(if (open) "Hide" else "Show", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        if (open) Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
            Text("Say what the card is about (or ask for several: \"make 5 cards on...\"), attach pages if you like, then pick the kind of card. The AI fills in the cards for you to check.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Gap(8)
            OutlinedTextField(text, onText, placeholder = { Text("For example: the chain rule for derivatives") }, minLines = 2,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "What the card is about" })
            // Pages as context: the AI takes its facts from them.
            var menu by remember { mutableStateOf(false) }
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                attached.forEach { n -> androidx.compose.material3.InputChip(true, { onRemove(n) }, label = { Text(n, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Outlined.Code, null, Modifier.size(16.dp)) },
                    trailingIcon = { Icon(androidx.compose.material.icons.Icons.Outlined.Clear, "Remove $n", Modifier.size(16.dp)) }) }
                Box {
                    TextButton(onClick = { menu = true }) { Icon(Icons.Outlined.AttachFile, null, Modifier.size(18.dp)); HGap(4); Text("Attach page") }
                    androidx.compose.material3.DropdownMenu(menu, { menu = false }) {
                        androidx.compose.material3.DropdownMenuItem(text = { Text("Choose an HTML file") }, leadingIcon = { Icon(Icons.Outlined.AttachFile, null) },
                            onClick = { menu = false; onPickFile() })
                        choices.forEach { c -> androidx.compose.material3.DropdownMenuItem(text = { Text(c.first.ifBlank { "Page" }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(Icons.Outlined.Code, null) }, onClick = { menu = false; onPick(c) }) }
                    }
                }
            }
            Gap(4)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                app.focusproject.study.CardKind.entries.forEach { kind ->
                    FilledTonalButton(onClick = { if (busy == null) onMake(kind) }, enabled = busy == null || busy == kind) {
                        if (busy == kind) androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Icon(when (kind) {
                            app.focusproject.study.CardKind.CONCEPT -> Icons.Outlined.Lightbulb
                            app.focusproject.study.CardKind.EXAMPLE -> Icons.Outlined.Category
                            app.focusproject.study.CardKind.PRACTICE -> Icons.Outlined.Calculate
                        }, null, Modifier.size(18.dp))
                        HGap(6); Text(kind.label)
                    }
                }
            }
        }
    }
}

/** The other cards the AI wrote in one go: each can be kept (ticked), moved into the editor, or dropped. */
@Composable
private fun MoreAiCards(cards: List<app.focusproject.study.Draft>, keep: Set<Int>, onKeep: (Set<Int>) -> Unit, onEdit: (Int) -> Unit, onRemove: (Int) -> Unit) {
    Gap(16)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary); HGap(6)
        Text("The AI made ${cards.size} more card${if (cards.size == 1) "" else "s"}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        TextButton(onClick = { onKeep(if (keep.size == cards.size) emptySet() else cards.indices.toSet()) }) { Text(if (keep.size == cards.size) "Untick all" else "Tick all") }
    }
    cards.forEachIndexed { i, d ->
        androidx.compose.material3.OutlinedCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Row(Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.Top) {
                androidx.compose.material3.Checkbox(i in keep, { on -> onKeep(if (on) keep + i else keep - i) })
                Column(Modifier.weight(1f).padding(top = 12.dp, bottom = 8.dp)) {
                    MarkdownView(d.front, textStyle = MaterialTheme.typography.bodyMedium)
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    MarkdownView(d.back, textStyle = MaterialTheme.typography.bodySmall)
                }
                Column {
                    IconButton(onClick = { onEdit(i) }) { Icon(Icons.Outlined.Edit, "Edit this card") }
                    IconButton(onClick = { onRemove(i) }) { Icon(androidx.compose.material.icons.Icons.Outlined.Clear, "Drop this card") }
                }
            }
        }
    }
    Text("Ticked cards are saved with the one above, under the same task.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
