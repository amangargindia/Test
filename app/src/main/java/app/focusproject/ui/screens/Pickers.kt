package app.focusproject.ui.screens

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focusproject.data.*
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ColorDot
import app.focusproject.ui.HGap
import app.focusproject.ui.asColor
import app.focusproject.ui.habitIcon
import app.focusproject.ui.life.EditRow
import app.focusproject.ui.life.FindSheet
import app.focusproject.ui.life.FoundRow
import app.focusproject.ui.life.NothingFound

/*
 * Lists to find one thing in: a task, a habit, a note, a mistake, a source. They come up from the bottom with a box to
 * search them, and lie over the form they were opened from.
 */

/** Tasks under their habits, in the order of the plan, with a box to search them. */
@Composable
fun TaskSheet(title: String, tasks: List<TaskItem>, habits: List<Habit>, onDismiss: () -> Unit, empty: String = "No task has this name.", under: @Composable () -> Unit = {}, onPick: (TaskItem) -> Unit) {
    val byHabit = remember(tasks) { tasks.groupBy { it.habitId } }
    val order = remember(byHabit, habits) { habits.map { it.id to it } .filter { it.first in byHabit } + byHabit.keys.filter { k -> habits.none { it.id == k } }.map { it to null } }
    FindSheet(title, "Find a task", onDismiss, under = { under() }) { q ->
        var any = false
        order.forEach { (id, h) ->
            val shown = byHabit[id].orEmpty().filter { q.isEmpty() || it.title.contains(q, true) || h?.name?.contains(q, true) == true }.sortedWith(compareBy({ it.status == TaskStatus.DONE }, { it.sortOrder }))
            if (shown.isEmpty()) return@forEach
            any = true
            item(key = "h$id") { Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { if (h != null) { ColorDot(h.color.asColor()); HGap(10) }; Text(h?.name ?: "Other phases", style = MaterialTheme.typography.titleSmall) } }
            items(shown, key = { it.id }) { t -> val done = t.status == TaskStatus.DONE; FoundRow(if (done) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, t.title, h?.color?.asColor() ?: MaterialTheme.colorScheme.primary, if (done) "Done" else "") { onPick(t) } }
        }
        if (!any) item { NothingFound(if (tasks.isEmpty()) "No tasks. Add tasks in Plan first." else empty) }
    }
}

/** A task of the active project. Locked ones are left out until asked for. */
@Composable
fun TaskPicker(vm: AppViewModel, title: String, onDismiss: () -> Unit, onPick: (TaskItem) -> Unit) {
    val project by vm.activeProject.collectAsStateWithLifecycle(); val habitById by vm.habitById.collectAsStateWithLifecycle(); val taskById by vm.taskById.collectAsStateWithLifecycle(); val locks by vm.locks.collectAsStateWithLifecycle()
    var all by rememberSaveable { mutableStateOf(false) }
    val mine = remember(taskById, project?.id) { taskById.values.filter { it.projectId == project?.id && it.deletedAt == null } }; val locked = remember(mine, locks) { mine.count { it.id in locks } }
    val tasks = remember(mine, locks, all) { mine.filter { all || it.id !in locks } }; val habits = remember(habitById) { habitById.values.sortedBy { it.sortOrder } }
    TaskSheet(title, tasks, habits, onDismiss, under = { if (locked > 0) TextButton(onClick = { all = !all }, Modifier.padding(start = 12.dp)) { Text(if (all) "Hide locked tasks" else "Show $locked locked task${if (locked == 1) "" else "s"}") } }, onPick = onPick)
}

/** A habit of the active project. */
@Composable
fun HabitPicker(vm: AppViewModel, title: String, onDismiss: () -> Unit, onPick: (Habit) -> Unit) {
    val project by vm.activeProject.collectAsStateWithLifecycle(); val habitById by vm.habitById.collectAsStateWithLifecycle(); val phases by vm.phases.collectAsStateWithLifecycle()
    val phaseName = remember(phases) { phases.associate { it.id to it.name } }
    val habits = remember(habitById, project?.id) { habitById.values.filter { it.projectId == project?.id && it.deletedAt == null }.sortedBy { it.sortOrder } }
    FindSheet(title, if (habits.size > 8) "Find a habit" else null, onDismiss) { q ->
        val shown = habits.filter { q.isEmpty() || it.name.contains(q, true) }
        items(shown, key = { it.id }) { h -> FoundRow(habitIcon(h.icon), h.name, h.color.asColor(), phaseName[h.phaseId].orEmpty()) { onPick(h) } }
        if (shown.isEmpty()) item { NothingFound(if (habits.isEmpty()) "No habits yet. Add one in Plan." else "No habit has this name.") }
    }
}

/** A mistake of the active project. */
@Composable
fun MistakePicker(vm: AppViewModel, title: String, onDismiss: () -> Unit, onPick: (Mistake) -> Unit) {
    val project by vm.activeProject.collectAsStateWithLifecycle(); val all by vm.mistakes.collectAsStateWithLifecycle(); val list = remember(all, project?.id) { all.filter { it.projectId == project?.id } }
    FindSheet(title, if (list.isEmpty()) null else "Find a mistake", onDismiss) { q ->
        val shown = list.filter { q.isEmpty() || it.title.contains(q, true) || it.details.contains(q, true) || it.lesson.contains(q, true) }
        items(shown, key = { it.id }) { m -> FoundRow(if (m.learned) Icons.Outlined.CheckCircle else Icons.Outlined.ReportProblem, m.title, if (m.learned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, m.lesson) { onPick(m) } }
        if (shown.isEmpty()) item { NothingFound(if (list.isEmpty()) "No mistakes logged yet. Log one in Notes > Mistakes." else "No mistake has these words.") }
    }
}

/** A note, the last changed first; its words are searched too. */
@Composable
fun NotePicker(notes: Collection<Note>, title: String, onDismiss: () -> Unit, onPick: (Note) -> Unit) = FindSheet(title, "Find a note", onDismiss) { q ->
    val shown = notes.filter { q.isEmpty() || it.title.contains(q, true) || it.body.contains(q, true) }.sortedByDescending { it.updatedAt }.take(200)
    items(shown, key = { it.id }) { n -> FoundRow(Icons.Outlined.Description, n.title.ifBlank { "Untitled" }, MaterialTheme.colorScheme.primary, app.focusproject.notes.Markdown.plainText(n.body.take(240)).take(90)) { onPick(n) } }
    if (shown.isEmpty()) item { NothingFound(if (notes.isEmpty()) "No notes yet." else "No note has these words.") }
}

/**
 * Sources to attach to a habit, task, mistake or note: a tap attaches or lets go, several in a row, or a new one (a link
 * or a file) is made that comes attached.
 */
@Composable
fun SourcePicker(vm: AppViewModel, targetType: String, targetId: String, projectId: String, onDismiss: () -> Unit) {
    val sources by vm.sources.collectAsStateWithLifecycle(); val links by vm.sourceLinks.collectAsStateWithLifecycle(); var adding by rememberSaveable { mutableStateOf(false) }
    val linked = remember(links, targetId) { links.filter { it.targetId == targetId }.map { it.sourceId }.toSet() }
    FindSheet("Attach sources", if (sources.isEmpty()) null else "Find a source", onDismiss, action = { TextButton(onClick = onDismiss) { Text("Done") } }, under = { EditRow(Icons.Outlined.Add, "New source (link or file)", tint = MaterialTheme.colorScheme.primary, onClick = { adding = true }) }) { q ->
        val shown = sources.filter { q.isEmpty() || it.title.contains(q, true) || it.author.contains(q, true) || it.description.contains(q, true) }.sortedWith(compareByDescending<Source> { it.starred }.thenByDescending { it.updatedAt })
        items(shown, key = { it.id }) { s -> val on = s.id in linked; FoundRow(sourceIcon(s.kind), s.title, MaterialTheme.colorScheme.primary, s.author.ifBlank { SourceKind.label(s.kind) }, on) { vm.run { if (on) vm.repo.unlinkSource(s.id, targetId) else vm.repo.linkSource(s.id, targetType, targetId) } } }
        if (shown.isEmpty()) item { NothingFound(if (sources.isEmpty()) "No sources yet." else "No source has these words.") }
    }
    if (adding) SourceForm(vm, null, projectId, presetHabit = targetId.takeIf { targetType == SourceTarget.HABIT }, presetTask = targetId.takeIf { targetType == SourceTarget.TASK },
        presetMistake = targetId.takeIf { targetType == SourceTarget.MISTAKE }, presetNote = targetId.takeIf { targetType == SourceTarget.NOTE }) { adding = false }
}
