package app.focusproject.ui.screens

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
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(habit?.name ?: "Habit", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
        )
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 48.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { nav.navigate(Routes.note("new", habitId = habitId)) }, Modifier.weight(1f)) {
                        Icon(Icons.Outlined.Add, null); Text(" Note")
                    }
                    OutlinedButton(onClick = { nav.navigate(Routes.card(null, "new", habitId = habitId)) }, Modifier.weight(1f)) {
                        Icon(Icons.Outlined.Add, null); Text(" Flashcard")
                    }
                }
            }
            item { SectionTitle("Notes") }
            if (notes.isEmpty()) item {
                EmptyState(Icons.AutoMirrored.Outlined.MenuBook, "No habit notes", "Notes for this habit and for any of its tasks appear here.")
            }
            items(notes, key = { it.id }) { n -> NoteCard(n, "", n.taskId?.let { taskById[it]?.title }, null) { nav.navigate(Routes.note(n.id)) } }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Flashcards", Modifier.weight(1f))
                    deckId?.takeIf { cards.isNotEmpty() }?.let { d ->
                        TextButton(onClick = { nav.navigate(Routes.study(d)) }) { Icon(Icons.Outlined.School, null); Text(" Study") }
                    }
                }
            }
            if (cards.isEmpty()) item {
                EmptyState(Icons.Outlined.Style, "No habit flashcards", "Add cards here, or select text in a habit note and choose Make flashcard.")
            }
            items(cards, key = { it.id }) { c ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { nav.navigate(Routes.card(c.deckId, c.id)) }) {
                    Column(Modifier.padding(14.dp)) {
                        c.taskId?.let { taskById[it] }?.let { Text(it.title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                        Text(c.front, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (c.back.isNotBlank()) Text(c.back, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
