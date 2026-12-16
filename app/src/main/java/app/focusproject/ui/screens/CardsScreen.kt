package app.focusproject.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.data.Card as FlashCard
import app.focusproject.data.Deck
import app.focusproject.notes.DictationState
import app.focusproject.notes.Markdown
import app.focusproject.notes.MicButton
import app.focusproject.notes.insertPhrase
import app.focusproject.study.Srs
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

/** Flashcard decks of the active project. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardsScreen(vm: AppViewModel, nav: NavHostController) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val habits by vm.habits.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val now = rememberNow(60_000)
    val decks by remember(project?.id) { project?.let { vm.repo.dao.observeDecks(it.id) } ?: emptyFlow() }.collectAsState(emptyList())
    val counts by remember(now / 60_000) { vm.repo.dao.observeDeckCounts(now) }.collectAsState(emptyList())
    val countBy = counts.associateBy { it.deckId }
    var newDeck by remember { mutableStateOf(false) }
    val totalDue = decks.sumOf { countBy[it.id]?.due ?: 0 }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Flashcards") }) },
        floatingActionButton = {
            if (project != null) ExtendedFloatingActionButton(onClick = { newDeck = true }, icon = { Icon(Icons.Outlined.Add, "New deck") }, text = { Text("Deck") })
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp)) {
            if (decks.isEmpty()) item {
                EmptyState(Icons.Outlined.Layers, "No decks yet", "Make a deck per subject or chapter. Cards come back just before you would forget them.")
            } else item {
                ElevatedCard(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (totalDue == 0) "All caught up" else "$totalDue cards due", style = MaterialTheme.typography.titleLarge)
                            Text("${decks.size} decks, ${counts.sumOf { it.total }} cards", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (totalDue > 0) Button(onClick = { nav.navigate(Routes.study("all")) }) { Text("Study all") }
                    }
                }
            }
            items(decks, key = { it.id }) { d ->
                val c = countBy[d.id]
                val habit = d.habitId?.let { habitById[it] } ?: d.taskId?.let { taskById[it] }?.habitId?.let { habitById[it] }
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { nav.navigate(Routes.deck(d.id)) }) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Layers, null, tint = habit?.color?.asColor() ?: MaterialTheme.colorScheme.primary)
                        HGap(12)
                        Column(Modifier.weight(1f)) {
                            Text(d.name, style = MaterialTheme.typography.titleMedium)
                            Text(listOfNotNull(d.taskId?.let { taskById[it]?.title } ?: habit?.name, "${c?.total ?: 0} cards").joinToString("  ·  "),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if ((c?.due ?: 0) > 0) FilledTonalButton(onClick = { nav.navigate(Routes.study(d.id)) }) { Text("${c!!.due} due") }
                    }
                }
            }
        }
    }
    if (newDeck) DeckDialog(null, habits.map { it.id to it.name }, onDismiss = { newDeck = false }) { name, desc, habitId ->
        vm.run { val d = vm.repo.createDeck(project!!.id, name, desc, habitId); nav.navigate(Routes.deck(d.id)) }
        newDeck = false
    }
}

@Composable
private fun DeckDialog(existing: Deck?, habits: List<Pair<String, String>>, onDismiss: () -> Unit, onSave: (String, String, String?) -> Unit) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var desc by remember { mutableStateOf(existing?.description ?: "") }
    var habitId by remember { mutableStateOf(existing?.habitId) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New deck" else "Edit deck") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text("Name, for example Trigonometry") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Gap()
                OutlinedTextField(desc, { desc = it }, label = { Text("Description (optional)") }, modifier = Modifier.fillMaxWidth())
                if (existing == null && habits.isNotEmpty()) {
                    Gap(12)
                    Text("Habit (optional)", style = MaterialTheme.typography.labelLarge)
                    (listOf<Pair<String?, String>>(null to "None") + habits).forEach { (id, n) ->
                        Row(Modifier.fillMaxWidth().clickable { habitId = id }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(habitId == id, { habitId = id }); Text(n)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name, desc, habitId) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** One deck: its cards, and buttons to add and study. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeckScreen(vm: AppViewModel, nav: NavHostController, deckId: String) {
    val deck by remember(deckId) { vm.repo.dao.observeDeck(deckId) }.collectAsState(null)
    val cards by remember(deckId) { vm.repo.dao.observeCards(deckId) }.collectAsState(emptyList())
    val now = rememberNow(60_000)
    var menu by remember { mutableStateOf(false) }
    var editDeck by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val due = cards.count { !it.suspended && it.due <= now }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(deck?.name ?: "Deck", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                actions = {
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Deck options") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text("Edit deck") }, leadingIcon = { Icon(Icons.Outlined.Edit, null) }, onClick = { menu = false; editDeck = true })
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
                    Column(Modifier.weight(1f)) {
                        Text("$due due now", style = MaterialTheme.typography.titleMedium)
                        Text("${cards.size} cards, ${cards.count { it.intervalDays >= 21 }} well learned", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Button(onClick = { nav.navigate(Routes.study(deckId)) }, enabled = due > 0) { Icon(Icons.Outlined.School, null); HGap(6); Text("Study") }
                }
            }
            if (cards.isEmpty()) item { EmptyState(Icons.Outlined.Layers, "No cards", "Add a question on the front and the answer on the back. Markdown and dictation work here too.") }
            items(cards, key = { it.id }) { c ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { nav.navigate(Routes.card(deckId, c.id)) }) {
                    Column(Modifier.padding(16.dp)) {
                        Text(Markdown.plainText(c.front), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(Markdown.plainText(c.back), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(when {
                            c.suspended -> "Suspended"
                            c.reps == 0 -> "New"
                            c.due <= now -> "Due now"
                            else -> "Next in " + untilText(c.due - now)
                        }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }
    }
    if (editDeck && deck != null) DeckDialog(deck, emptyList(), onDismiss = { editDeck = false }) { name, desc, _ ->
        vm.run { vm.repo.updateDeck(deckId, name, desc) }; editDeck = false
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete deck") },
        text = { Text("Delete ${deck?.name} and its ${cards.size} cards? They stay in the trash for 30 days.") },
        confirmButton = { TextButton(onClick = { vm.run { vm.repo.deleteDeck(deckId); nav.backOrHome() }; confirmDelete = false }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
}

private fun untilText(ms: Long): String {
    val min = ms / 60_000
    return when {
        min < 60 -> "$min min"
        min < 24 * 60 -> "${min / 60} h"
        else -> "${(min + 12 * 60) / (24 * 60)} d"
    }
}

/** Edits a card. "Save and add another" keeps the screen open for quick entry. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardEditorScreen(vm: AppViewModel, nav: NavHostController, deckId: String, cardId: String) {
    var front by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue("")) }
    var back by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue("")) }
    var existing by remember { mutableStateOf<FlashCard?>(null) }
    var added by remember { mutableIntStateOf(0) }
    val frontMic = remember { DictationState() }
    val backMic = remember { DictationState() }
    LaunchedEffect(cardId) {
        if (cardId != "new") vm.repo.dao.card(cardId)?.let {
            existing = it
            front = androidx.compose.ui.text.input.TextFieldValue(it.front); back = androidx.compose.ui.text.input.TextFieldValue(it.back)
        }
    }
    fun save(again: Boolean) = vm.run {
        val e = existing
        if (e == null) vm.repo.createCard(deckId, front.text, back.text) else vm.repo.updateCard(e.id, front.text, back.text)
        if (again) { front = androidx.compose.ui.text.input.TextFieldValue(""); back = androidx.compose.ui.text.input.TextFieldValue(""); added++ }
        else nav.backOrHome()
    }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (existing == null) "New card" else "Edit card") },
            navigationIcon = { IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
            actions = {
                existing?.let { c -> IconButton(onClick = { vm.run { vm.repo.deleteCard(c.id); nav.backOrHome() } }) { Icon(Icons.Outlined.Delete, "Delete card") } }
            },
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
            if (added > 0) Text("$added added", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Front", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                MicButton(frontMic, { vm.toast(it) }) { p -> val (t, c) = insertPhrase(front.text, front.selection.end, p); front = androidx.compose.ui.text.input.TextFieldValue(t, androidx.compose.ui.text.TextRange(c)) }
            }
            OutlinedTextField(front, { front = it }, placeholder = { Text(frontMic.partial.ifBlank { "Question" }) }, minLines = 3, modifier = Modifier.fillMaxWidth())
            Gap(16)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Back", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                MicButton(backMic, { vm.toast(it) }) { p -> val (t, c) = insertPhrase(back.text, back.selection.end, p); back = androidx.compose.ui.text.input.TextFieldValue(t, androidx.compose.ui.text.TextRange(c)) }
            }
            OutlinedTextField(back, { back = it }, placeholder = { Text(backMic.partial.ifBlank { "Answer" }) }, minLines = 4, modifier = Modifier.fillMaxWidth())
            Gap(24)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { save(false) }, enabled = front.text.isNotBlank()) { Text("Save") }
                if (existing == null) OutlinedButton(onClick = { save(true) }, enabled = front.text.isNotBlank()) { Text("Save and add another") }
            }
        }
    }
}

/** A review session over the due cards of one deck, or of every deck ("all"). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudyScreen(vm: AppViewModel, nav: NavHostController, deckId: String) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    var queue by remember { mutableStateOf<List<FlashCard>?>(null) }
    var index by remember { mutableIntStateOf(0) }
    var revealed by remember { mutableStateOf(false) }
    var again by remember { mutableIntStateOf(0) }
    var reviewed by remember { mutableIntStateOf(0) }
    LaunchedEffect(deckId, project?.id) {
        val now = System.currentTimeMillis()
        val decks = if (deckId == "all") vm.repo.dao.decks().filter { it.projectId == project?.id }.map { it.id } else listOf(deckId)
        queue = decks.flatMap { vm.repo.dao.dueCards(it, now) }.sortedBy { it.due }
    }
    val q = queue
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Study") },
            navigationIcon = { IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(16.dp)) {
            if (q == null) return@Column
            if (index >= q.size) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(Icons.Outlined.TaskAlt, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
                    Gap(16)
                    Text(if (q.isEmpty()) "Nothing is due" else "Session done", style = MaterialTheme.typography.headlineSmall)
                    if (reviewed > 0) Text("$reviewed answers, ${reviewed - again} remembered", style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Gap(24)
                    Button(onClick = { nav.backOrHome() }) { Text("Done") }
                }
                return@Column
            }
            val card = q[index]
            LinearProgressIndicator(progress = { index / q.size.toFloat() }, modifier = Modifier.fillMaxWidth())
            Text("${q.size - index} left", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
            ElevatedCard(Modifier.fillMaxWidth().weight(1f).clickable(enabled = !revealed) { revealed = true },
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
                    MarkdownView(card.front, textStyle = MaterialTheme.typography.titleLarge)
                    AnimatedContent(revealed, label = "answer") { shown ->
                        if (shown) Column {
                            androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 16.dp))
                            MarkdownView(card.back)
                        } else Text("Tap to show the answer", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline,
                            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 32.dp))
                    }
                }
            }
            Gap(16)
            if (!revealed) Button(onClick = { revealed = true }, modifier = Modifier.fillMaxWidth()) { Text("Show answer") }
            else Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(Srs.AGAIN, Srs.HARD, Srs.GOOD, Srs.EASY).forEach { g ->
                    val label = Srs.label(g)
                    val content: @Composable () -> Unit = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(label); Text(Srs.preview(card, g), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    val click = {
                        vm.run {
                            val next = vm.repo.reviewCard(card.id, g)
                            reviewed++
                            // A forgotten card comes back at the end of this session.
                            if (g == Srs.AGAIN) { again++; queue = q + next }
                            index++; revealed = false
                        }
                    }
                    if (g == Srs.GOOD) Button(onClick = click, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { content() }
                    else OutlinedButton(onClick = click, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { content() }
                }
            }
        }
    }
}
