package app.focusproject.ui.screens

import androidx.compose.foundation.layout.Box
import app.focusproject.ui.glide
import androidx.compose.foundation.layout.size

import androidx.compose.foundation.layout.Spacer

import androidx.compose.material.icons.outlined.RadioButtonUnchecked

import androidx.compose.material.icons.outlined.TaskAlt

import androidx.compose.material.icons.outlined.Checklist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.life.planIt
import app.focusproject.ui.life.InLife
import androidx.compose.material.icons.outlined.EditCalendar
import app.focusproject.ui.EmptyState
import app.focusproject.ui.Routes
import app.focusproject.ui.SectionTitle
import app.focusproject.ui.backOrHome

/** Notes and flashcards that belong to a habit as a whole rather than to one task. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HabitBookScreen(vm: AppViewModel, nav: NavHostController, habitId: String) {
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val habit = habitById[habitId]
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val notes by remember(habitId) { vm.repo.dao.observeNotesOfHabit(habitId) }.collectAsState(emptyList())
    val cards by remember(habitId) { vm.repo.dao.observeCardsOfHabit(habitId) }.collectAsState(emptyList())
    var deckId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(habitId, cards.size) { deckId = vm.repo.dao.deckOfHabit(habitId)?.id }
    val noteCounts by vm.noteCounts.collectAsStateWithLifecycle()
    val cardCounts by vm.cardCounts.collectAsStateWithLifecycle()
    var tab by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    // Every task of the habit: open ones first (starred on top), then completed ones.
    val tasks = remember(taskById, habitId) {
        taskById.values.filter { it.habitId == habitId && it.deletedAt == null }
            .sortedWith(compareBy<app.focusproject.data.TaskItem> { it.status == app.focusproject.data.TaskStatus.DONE }
                .thenByDescending { it.starred }.thenBy { it.sortOrder })
    }
    val habitNotes = notes.filter { it.taskId == null }
    Scaffold(topBar = {
        Column {
            TopAppBar(
                title = { Text(habit?.name ?: "Habit", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                actions = { habit?.let { h -> IconButton(onClick = { vm.planIt("habit", h.id, h.name) }) { Icon(Icons.Outlined.EditCalendar, "Put it in the calendar") } } },
            )
            androidx.compose.material3.PrimaryTabRow(selectedTabIndex = tab) {
                listOf("Tasks (${tasks.size})", "Habit notes (${habitNotes.size})", "Cards (${cards.size})").forEachIndexed { i, label ->
                    androidx.compose.material3.Tab(tab == i, { tab = i }, text = { Text(label, maxLines = 1) })
                }
            }
        }
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 48.dp)) {
            when (tab) {
                0 -> {
                    item(key = "kpis") { HabitKpiSection(vm, nav, habitId) }
                    item(key = "life") { InLife(vm, remember(tasks) { tasks.mapTo(mutableSetOf("habit/$habitId")) { "task/${it.id}" } }, Modifier.padding(vertical = 6.dp)) }
                    habit?.let { h -> item(key = "sources") { LinkedSources(vm, app.focusproject.data.SourceTarget.HABIT, habitId, h.projectId) } }
                    habit?.let { h -> item(key = "mistakes") { LinkedMistakes(vm, nav, h.projectId, habitId, null) } }
                    if (tasks.isEmpty()) item { EmptyState(Icons.Outlined.Checklist, "No tasks yet", "Add tasks to this habit in Plan.") }
                    var shownDoneHeader = false
                    tasks.forEach { t ->
                        val done = t.status == app.focusproject.data.TaskStatus.DONE
                        if (done && !shownDoneHeader) { shownDoneHeader = true; item(key = "done-header") { SectionTitle("Completed") } }
                        item(key = t.id) {
                            Card(glide().fillMaxWidth().padding(vertical = 3.dp).clickable { nav.navigate(Routes.task(t.id, "notes")) }) {
                                Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(if (done) Icons.Outlined.TaskAlt else Icons.Outlined.RadioButtonUnchecked, if (done) "Done" else "Open",
                                        Modifier.size(20.dp), tint = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.size(12.dp))
                                    if (t.starred) app.focusproject.ui.StarMark()
                                    Text(t.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        textDecoration = if (done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                                        color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                                    app.focusproject.ui.NotesButton(noteCounts[t.id] ?: 0) { nav.navigate(Routes.task(t.id, "notes")) }
                                    app.focusproject.ui.CardsButton(cardCounts[t.id] ?: 0) { nav.navigate(Routes.task(t.id, "cards")) }
                                }
                            }
                        }
                    }
                }
                1 -> {
                    item {
                        OutlinedButton(onClick = { nav.navigate(Routes.note("new", habitId = habitId)) }, Modifier.fillMaxWidth()) {
                            Icon(Icons.Outlined.Add, null); Text(" Habit note")
                        }
                    }
                    if (habitNotes.isEmpty()) item {
                        EmptyState(Icons.AutoMirrored.Outlined.MenuBook, "No habit notes", "Notes for the habit as a whole, not for one task, appear here.")
                    }
                    items(habitNotes, key = { it.id }) { n -> Box(glide()) { NoteCard(n, "", null, null) { nav.navigate(Routes.note(n.id)) } } }
                }
                else -> {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(onClick = { nav.navigate(Routes.card(null, "new", habitId = habitId)) }, Modifier.weight(1f)) {
                                Icon(Icons.Outlined.Add, null); Text(" Flashcard")
                            }
                            deckId?.takeIf { cards.isNotEmpty() }?.let { d ->
                                TextButton(onClick = { nav.navigate(Routes.study(d)) }) { Icon(Icons.Outlined.School, null); Text(" Study") }
                            }
                        }
                    }
                    if (cards.isEmpty()) item {
                        EmptyState(Icons.Outlined.Style, "No habit flashcards", "Add cards here, or select text in a habit note and choose Make flashcard.")
                    }
                    items(cards, key = { it.id }) { c ->
                        Card(glide().fillMaxWidth().padding(vertical = 4.dp).clickable { nav.navigate(Routes.card(c.deckId, c.id)) }) {
                            Column(Modifier.padding(14.dp)) {
                                c.taskId?.let { taskById[it] }?.let { Text(it.title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                                Text(app.focusproject.notes.Markdown.plainText(c.front), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (c.back.isNotBlank()) Text(app.focusproject.notes.Markdown.plainText(c.back), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
