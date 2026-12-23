package app.focusproject.ui.screens

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.TaskAlt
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.data.SourceKind
import app.focusproject.data.SourceTarget
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.HtmlPreview
import app.focusproject.ui.LinkDots
import app.focusproject.ui.LinkedTabs
import app.focusproject.ui.Routes
import kotlinx.coroutines.launch

fun sourceRoute(id: String) = "source/$id"

/**
 * One source on its own page. Swipe (or tap Linked) for everything it is linked to: notes, mistakes, habits
 * and tasks. Links are not one-off: a source can be on any number of each at the same time.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourceScreen(vm: AppViewModel, nav: NavHostController, id: String) {
    val context = LocalContext.current
    val sources by vm.sources.collectAsStateWithLifecycle()
    val links by vm.sourceLinks.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val allMistakes by vm.mistakes.collectAsStateWithLifecycle()
    val allNotes by remember { vm.repo.dao.observeAllNotes() }.collectAsState(emptyList())
    val s = sources.firstOrNull { it.id == id }
    var editing by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var pickNote by remember { mutableStateOf(false) }
    var pickMistake by remember { mutableStateOf(false) }
    var newMistake by rememberSaveable { mutableStateOf(false) }
    val mine = links.filter { it.sourceId == id }
    val notes = mine.filter { it.targetType == SourceTarget.NOTE }.mapNotNull { l -> allNotes.firstOrNull { it.id == l.targetId && it.deletedAt == null } }
    val mistakes = mine.filter { it.targetType == SourceTarget.MISTAKE }.mapNotNull { l -> allMistakes.firstOrNull { it.id == l.targetId && it.deletedAt == null } }
    val habits = mine.filter { it.targetType == SourceTarget.HABIT }.mapNotNull { habitById[it.targetId] }
    val tasks = mine.filter { it.targetType == SourceTarget.TASK }.mapNotNull { taskById[it.targetId] }
    val pager = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()
    fun open() { if (s != null && !SourceFiles.open(context, s)) vm.toast("No app here can open it") }

    Scaffold(topBar = {
        TopAppBar(title = { Text(s?.title ?: "Source", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
            actions = {
                if (s != null) {
                    IconButton(onClick = { open() }) { Icon(Icons.Outlined.OpenInNew, "Open") }
                    IconButton(onClick = { editing = true }) { Icon(Icons.Outlined.Edit, "Edit") }
                    IconButton(onClick = { deleting = true }) { Icon(Icons.Outlined.Delete, "Delete") }
                }
            })
    }) { pad ->
        if (s == null) { Text("This source is gone.", Modifier.padding(pad).padding(16.dp)); return@Scaffold }
        Column(Modifier.padding(pad).fillMaxSize()) {
            LinkedTabs(pager, "Source", mistakes = mistakes.size, notes = notes.size + habits.size + tasks.size)
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.Top) { page ->
                if (page == 0) LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(sourceIcon(s.kind), null, tint = MaterialTheme.colorScheme.primary); HGap(8)
                            Text(listOfNotNull(SourceKind.label(s.kind), s.author.ifBlank { null }).joinToString("  ·  "),
                                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (s.toLearn) { HGap(8); Icon(Icons.Outlined.School, "To learn", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary) }
                        }
                        Gap(8)
                        Text(s.title, style = MaterialTheme.typography.headlineSmall)
                        if (s.url.isNotBlank()) Text(s.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (s.description.isNotBlank()) { Gap(8); Text(s.description, style = MaterialTheme.typography.bodyMedium) }
                        Gap(12)
                        OutlinedButton(onClick = { open() }) { Icon(Icons.Outlined.OpenInNew, null, Modifier.size(18.dp)); HGap(6); Text("Open") }
                        if (SourceFiles.isPage(s)) HtmlPreview("sources/${s.file}", { open() }, Modifier.padding(top = 12.dp), height = 360.dp)
                        val n = notes.size + mistakes.size + habits.size + tasks.size
                        if (n > 0) TextButton(onClick = { scope.launch { pager.animateScrollToPage(1) } }) {
                            LinkDots(mistakes = mistakes.size, notes = notes.size + habits.size + tasks.size); HGap(8)
                            Text("$n linked: swipe or tap to see")
                        }
                    }
                } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 48.dp)) {
                    item {
                        LinkHeader("Notes", Icons.AutoMirrored.Outlined.StickyNote2) { TextButton(onClick = { pickNote = true }) { Text("Attach") } }
                        if (notes.isEmpty()) Hint("No notes yet. A note can be on a habit or task and on this source at the same time.")
                    }
                    items(notes, key = { "n" + it.id }) { n ->
                        LinkRow(n.title.ifBlank { "Untitled" }, { nav.navigate(Routes.note(n.id)) }) { vm.run { vm.repo.unlinkSource(id, n.id) } }
                    }
                    item {
                        Gap(12)
                        LinkHeader("Mistakes", Icons.Outlined.ReportProblem) {
                            TextButton(onClick = { pickMistake = true }) { Text("Attach") }
                            TextButton(onClick = { newMistake = true }) { Icon(Icons.Outlined.Add, null, Modifier.size(16.dp)); Text("New") }
                        }
                        if (mistakes.isEmpty()) Hint("No mistakes linked.")
                    }
                    items(mistakes, key = { "m" + it.id }) { m ->
                        LinkRow(m.title, { nav.navigate(mistakeRoute(m.id)) }) { vm.run { vm.repo.unlinkSource(id, m.id) } }
                    }
                    item {
                        Gap(12)
                        LinkHeader("Habits and tasks", Icons.Outlined.TaskAlt) { TextButton(onClick = { editing = true }) { Text("Change") } }
                        if (habits.isEmpty() && tasks.isEmpty()) Hint("Not on any habit or task.")
                    }
                    items(habits, key = { "h" + it.id }) { h -> LinkRow("Habit: ${h.name}", null) { vm.run { vm.repo.unlinkSource(id, h.id) } } }
                    items(tasks, key = { "t" + it.id }) { t -> LinkRow(t.title, { nav.navigate(Routes.task(t.id)) }) { vm.run { vm.repo.unlinkSource(id, t.id) } } }
                }
            }
        }
    }
    if (s != null && editing) SourceForm(vm, s, s.projectId) { editing = false }
    if (s != null && deleting) ConfirmDelete(s.title, null, onDismiss = { deleting = false }) {
        deleting = false; vm.run { vm.repo.deleteSource(id) }; nav.popBackStack()
    }
    if (pickNote) NotePicker(allNotes.filter { it.deletedAt == null && notes.none { n -> n.id == it.id } }, "Attach a note", { pickNote = false }) { n ->
        pickNote = false; vm.run { vm.repo.linkSource(id, SourceTarget.NOTE, n.id) }
    }
    if (pickMistake) MistakePicker(vm, "Attach a mistake", onDismiss = { pickMistake = false }) { m ->
        pickMistake = false; vm.run { vm.repo.linkSource(id, SourceTarget.MISTAKE, m.id) }
    }
    if (s != null && newMistake) MistakeForm(vm, null, s.projectId) { mid ->
        newMistake = false; if (mid != null) vm.run { vm.repo.linkSource(id, SourceTarget.MISTAKE, mid) }
    }
}

@Composable
private fun LinkHeader(title: String, icon: ImageVector, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary); HGap(8)
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) { actions() }
    }
}

@Composable
private fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun LinkRow(title: String, onOpen: (() -> Unit)?, onUnlink: () -> Unit) {
    Row(Modifier.fillMaxWidth().let { if (onOpen != null) it.clickable(onClick = onOpen) else it }.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        IconButton(onClick = onUnlink) { Icon(Icons.Outlined.LinkOff, "Unlink $title", Modifier.size(18.dp)) }
    }
}
