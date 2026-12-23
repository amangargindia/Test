package app.focusproject.addons

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.data.Project
import app.focusproject.data.ProjectStatus
import app.focusproject.data.Repository
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.screens.CardsScreen
import app.focusproject.ui.screens.NotesScreen
import app.focusproject.ui.screens.PlanScreen
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The tasks, sessions, notes and cards of an add-on: an ordinary project of Focus with the add-on's name. It is made when
 * its Focus or Notes page is first opened, and it is only shown inside the add-on. Without the add-on it is a project
 * like any other again, with everything in it.
 */
class AddOnProject(context: Context, private val repo: Repository) {
    private val kept = context.getSharedPreferences("addons", Context.MODE_PRIVATE)
    private val one = Mutex()

    /** As state: a new project is on show a moment before it is known whose it is, and the page has to notice. */
    private val ids = mutableStateMapOf<String, String>().apply { AddOns.all.forEach { a -> kept.getString("project_${a.id}", null)?.let { put(a.id, it) } } }

    fun idOf(a: AddOn): String? = ids[a.id]
    private fun link(a: AddOn, id: String) { kept.edit().putString("project_${a.id}", id).apply(); ids[a.id] = id }
    /** The add-on a project belongs to, or null for one of Focus's own. */
    fun owner(projectId: String?): AddOn? = projectId?.let { id -> AddOns.all.firstOrNull { idOf(it) == id } }
    fun open(p: Project) = p.deletedAt == null && p.status != ProjectStatus.COMPLETED

    /** Shows its project across the app (the timer, the widgets, the assistant). [make] it if there is none; one of the same name is taken over. */
    suspend fun enter(a: AddOn, make: Boolean): Unit = one.withLock {
        if (leaving || !a.open.value) return
        val dao = repo.dao; val now = dao.activeProject()
        var p = idOf(a)?.let { dao.project(it) }?.takeIf { it.deletedAt == null }
        if (p == null) {
            p = dao.allProjects().filter { open(it) && it.name.trim().equals(a.name, ignoreCase = true) }.maxByOrNull { it.updatedAt }
                ?: if (!make) return else repo.createProject(a.name, "", a.color.toArgb().toLong() and 0xFFFFFFFFL, "Phase 1")
            link(a, p.id)
        }
        if (now != null && now.id != p.id && owner(now.id) == null) kept.edit().putString("before", now.id).apply()
        if (dao.activeProject()?.id != p.id) repo.activateProject(p.id)
    }

    /** Set from the moment it is left until it is closed, so that its project is not put back in between. */
    private var leaving = false

    /** Leaves [a] for project [to], or for the one that was shown before. It is closed only when that one is on show, or it would open again at once. */
    suspend fun leave(a: AddOn, to: String? = null, onShow: suspend (String?) -> Unit) {
        leaving = true
        try { one.withLock { if (to != null) repo.activateProject(to) else before() }; onShow(repo.dao.activeProject()?.id) } finally { a.hide(); leaving = false }
    }
    private suspend fun before() {
        val dao = repo.dao; if (owner(dao.activeProject()?.id) == null) return
        val others = dao.allProjects().filter { open(it) && owner(it.id) == null }; val before = kept.getString("before", null)
        val next = others.firstOrNull { it.id == before } ?: others.maxByOrNull { it.updatedAt }
        if (next != null) repo.activateProject(next.id) else dao.deactivateAllProjects(System.currentTimeMillis())
    }
}

/** What Focus lends an add-on: the Focus page with the whole plan on it, and notes and cards on one page. */
internal fun studyPages(a: AddOn, vm: AppViewModel, nav: NavHostController) = listOf(
    AddOn.Page("focus", "Focus", Icons.Outlined.Timer, Icons.Filled.Timer) { Study(a, vm) { PlanScreen(vm, nav, inside = true) } },
    AddOn.Page("notes", "Notes", Icons.Outlined.StickyNote2, Icons.Filled.StickyNote2) { Study(a, vm) { NotesAndCards(vm, nav) } },
)

/** Waits until the add-on's project is the one on show. */
@Composable
private fun Study(a: AddOn, vm: AppViewModel, page: @Composable () -> Unit) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    LaunchedEffect(project?.id) { vm.run { vm.addOnProject.enter(a, make = true) } }
    // Cards as white sheets, like the add-on's own.
    MaterialTheme(MaterialTheme.colorScheme.let { it.copy(surfaceContainerHighest = it.surfaceContainer) }) {
        if (project != null && vm.addOnProject.idOf(a) == project?.id) page() else Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
    }
}

@Composable
private fun NotesAndCards(vm: AppViewModel, nav: NavHostController) {
    var tab by rememberSaveable { mutableIntStateOf(0) }; val kept = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize()) {
        PrimaryTabRow(tab) { listOf("Notes", "Cards", "Sources", "Mistakes").forEachIndexed { i, n -> Tab(tab == i, { tab = i }, Modifier.height(48.dp)) {
            BasicText(n, Modifier.padding(horizontal = 4.dp), MaterialTheme.typography.titleSmall.copy(color = LocalContentColor.current, textAlign = TextAlign.Center), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, autoSize = TextAutoSize.StepBased(9.sp, MaterialTheme.typography.titleSmall.fontSize, 0.5.sp))
        } } }
        kept.SaveableStateProvider(tab == 1) { if (tab == 1) CardsScreen(vm, nav, inside = true) else NotesScreen(vm, nav, inside = if (tab == 0) 0 else tab - 1) }
    }
}
