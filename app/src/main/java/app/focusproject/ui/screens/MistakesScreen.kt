package app.focusproject.ui.screens

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.MarkdownView
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
    if (adding && project != null) MistakeForm(vm, null, project!!.id, onDone = { id -> onAddingDone(); if (id != null) nav.navigate(mistakeRoute(id)) })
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

/** One mistake: what happened, the lesson, where, its sources and its notes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MistakeScreen(vm: AppViewModel, nav: NavHostController, id: String) {
    val m by remember(id) { vm.repo.dao.observeMistake(id) }.collectAsState(null)
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val links by vm.mistakeNotes.collectAsStateWithLifecycle()
    val allNotes by remember { vm.repo.dao.observeAllNotes() }.collectAsState(emptyList())
    var editing by rememberSaveable { mutableStateOf(false) }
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
        if (editing) MistakeForm(vm, x, x.projectId) { editing = false }
        if (attach) {
            val choices = allNotes.filter { it.deletedAt == null && it.projectId == x.projectId && mine.none { n -> n.id == it.id } }.sortedByDescending { it.updatedAt }
            NotePicker(choices, "Attach a note", { attach = false }) { n -> attach = false; vm.run { vm.repo.attachNoteToMistake(id, n.id) } }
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
    var adding by rememberSaveable { mutableStateOf(false) }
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
    if (adding) MistakeForm(vm, null, projectId, presetHabit = habitId, presetTask = taskId) { adding = false }
}

