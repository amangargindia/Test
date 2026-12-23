package app.focusproject.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import app.focusproject.addons.AddOnProject
import app.focusproject.addons.AddOns
import app.focusproject.life.LifeLinks
import app.focusproject.ai.AssistantSession
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.focusproject.FocusApp
import app.focusproject.data.Habit
import app.focusproject.data.OffDays
import app.focusproject.data.Phase
import app.focusproject.data.Project
import app.focusproject.data.Review
import app.focusproject.data.Session
import app.focusproject.data.TaskDependency
import app.focusproject.data.TaskItem
import app.focusproject.data.TaskTime
import app.focusproject.data.TaskStatus
import app.focusproject.data.Unlocks
import app.focusproject.power.days
import app.focusproject.stats.FocusFacts
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModel(application: Application) : AndroidViewModel(application) {
    val app = application as FocusApp
    val repo = app.repo
    private val dao = repo.dao

    private fun <T> StateFlowOf(flow: kotlinx.coroutines.flow.Flow<T>, initial: T): StateFlow<T> =
        // Sorting and grouping happen away from the main thread, which only gets the result.
        flow.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    val projects = StateFlowOf(dao.observeProjects(), emptyList())
    val activeProject: StateFlow<Project?> = StateFlowOf(dao.observeActiveProject(), null)

    val phases: StateFlow<List<Phase>> = StateFlowOf(
        dao.observeActiveProject().flatMapLatest { p -> if (p == null) flowOf(emptyList()) else dao.observePhases(p.id) }, emptyList(),
    )

    val selectedPhase: StateFlow<Phase?> = StateFlowOf(
        combine(activeProject, phases) { p, list -> list.firstOrNull { it.id == p?.selectedPhaseId } ?: list.lastOrNull() }, null,
    )

    val habits: StateFlow<List<Habit>> = StateFlowOf(
        selectedPhase.flatMapLatest { ph -> if (ph == null) flowOf(emptyList()) else dao.observeHabits(ph.id).map { l -> l.sortedByDescending { it.starred } } }, emptyList(),
    )

    val tasks: StateFlow<List<TaskItem>> = StateFlowOf(
        selectedPhase.flatMapLatest { ph -> if (ph == null) flowOf(emptyList()) else dao.observeTasksOfPhase(ph.id).map { l -> l.sortedByDescending { it.starred } } }, emptyList(),
    )

    /** Lookup tables, including deleted items, so old logs always show names. */
    val habitById: StateFlow<Map<String, Habit>> = StateFlowOf(dao.observeAllHabits().map { l -> l.associateBy { it.id } }, emptyMap())
    val taskById: StateFlow<Map<String, TaskItem>> = StateFlowOf(dao.observeAllTasks().map { l -> l.associateBy { it.id } }, emptyMap())

    val running: StateFlow<Session?> = StateFlowOf(dao.observeRunningSession(), null)
    val unreviewed: StateFlow<Session?> = StateFlowOf(dao.observeUnreviewedSession(), null)
    val sessions: StateFlow<List<Session>> = StateFlowOf(dao.observeSessions(), emptyList())
    val reviews: StateFlow<Map<String, Review>> = StateFlowOf(dao.observeReviews().map { l -> l.associateBy { it.sessionId } }, emptyMap())

    /** The numbers at the top of the Focus page. Kept while other pages are open, so coming back shows them at once. */
    val focusFacts: StateFlow<FocusFacts> = StateFlowOf(
        combine(dao.observeActiveProject().map { it?.id }, days(), app.prefs.changes.map { OffDays.load(app.prefs).keys }) { p, d, off -> Triple(p, d, off) }.distinctUntilChanged()
            .flatMapLatest { (p, d, off) -> if (p == null) flowOf(FocusFacts()) else FocusFacts.follow(dao, p, d, off) }, FocusFacts(),
    )

    /** The Statistics page as it was left, to show at once when it is opened again. */
    @Volatile var lastStats: app.focusproject.stats.StatsPage? = null

    /** Focus time per task (closed segments). */
    val taskTimes: StateFlow<Map<String, TaskTime>> = StateFlowOf(dao.observeTaskTimes().map { l -> l.associateBy { it.taskId } }, emptyMap())
    val dependencies: StateFlow<List<TaskDependency>> = StateFlowOf(dao.observeDependencies(), emptyList())
    val rewards: StateFlow<List<app.focusproject.data.Reward>> = StateFlowOf(dao.observeAllRewards(), emptyList())
    val cardCounts: StateFlow<Map<String, Int>> = StateFlowOf(dao.observeCardCounts().map { l -> l.associate { it.taskId to it.n } }, emptyMap())
    val noteCounts: StateFlow<Map<String, Int>> = StateFlowOf(dao.observeNoteCounts().map { l -> l.associate { it.taskId to it.n } }, emptyMap())

    /** Locked tasks of the whole database (a dependency can point to another habit or phase). */
    val locks: StateFlow<Map<String, Unlocks.Lock>> = StateFlowOf(
        combine(taskById, dependencies, taskTimes) { tasks, deps, times -> Unlocks.locks(tasks.values.filter { it.deletedAt == null }, deps, times) },
        emptyMap(),
    )

    /** Complete a task and announce what it unlocked. */
    fun toggleTask(t: TaskItem) = run {
        val done = t.status == TaskStatus.DONE
        val unlocked = repo.setTaskStatus(t.id, if (done) TaskStatus.TODO else TaskStatus.DONE)
        if (unlocked.isNotEmpty()) toast("Unlocked: " + unlocked.joinToString { it.title })
    }

    /** Focus time per subtask from sessions started for it (closed segments). */
    val subtaskTimes: StateFlow<Map<String, Long>> =
        StateFlowOf(dao.observeSubtaskSessionTimes().map { l -> l.associate { it.subtaskId to it.ms } }, emptyMap())

    /** Tasks whose subtask list was folded away; remembered between launches. */
    fun isSubtasksFolded(taskId: String) = uiPrefs.getStringSet("foldedSubtasks", emptySet())!!.contains(taskId)
    fun setSubtasksFolded(taskId: String, folded: Boolean) {
        val now = uiPrefs.getStringSet("foldedSubtasks", emptySet())!!.toMutableSet()
        if (folded) now += taskId else now -= taskId
        uiPrefs.edit().putStringSet("foldedSubtasks", now).apply()
    }

    /** Open subtasks of every task, grouped by task. */
    val subtasks: StateFlow<Map<String, List<app.focusproject.data.Subtask>>> =
        StateFlowOf(dao.observeAllSubtasks().map { l -> l.groupBy { it.taskId } }, emptyMap())

    /** KPIs of every project (screens keep the active project's), and their entries by KPI. */
    val kpis: StateFlow<List<app.focusproject.data.Kpi>> = StateFlowOf(dao.observeKpis(), emptyList())
    val kpiEntries: StateFlow<Map<String, List<app.focusproject.data.KpiEntry>>> =
        StateFlowOf(dao.observeKpiEntries().map { l -> l.groupBy { it.kpiId } }, emptyMap())

    private val uiPrefs = application.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE)
    /** Habits folded shut on Home and Plan; one set, so folding a habit in one place folds it in both. */
    val collapsedHabits = kotlinx.coroutines.flow.MutableStateFlow(uiPrefs.getStringSet("collapsed_habits", emptySet())!!.toSet())
    fun toggleCollapsed(habitId: String) {
        val next = collapsedHabits.value.let { if (habitId in it) it - habitId else it + habitId }
        collapsedHabits.value = next
        uiPrefs.edit().putStringSet("collapsed_habits", next).apply()
    }

    // ---- Life: a layer over the rest of the app ----

    /** Which Life page to show; [nonce] tells two requests for the same page apart. */
    data class LifeOpen(val route: String, val nonce: Long = System.nanoTime())

    /** Life is drawn on top of whatever screen is open while this is set. Closing it shows that screen as it was. */
    val life = kotlinx.coroutines.flow.MutableStateFlow<LifeOpen?>(null)
    /** Opens Life at [route], or with no route where it was left. */
    fun openLife(route: String = "") { AddOns.hide(); life.value = LifeOpen(route) }
    fun closeLife() { life.value = null }

    /** Goes from Life to a screen of the study side: Life closes and the screen opens. */
    val appRoutes = MutableSharedFlow<String>(extraBufferCapacity = 4)
    fun openInApp(route: String) { cameFromLife = life.value != null; closeLife(); appRoutes.tryEmit(route) }
    /** The next page opened on the study side was opened from Life, so Back from it leads there again. */
    var cameFromLife = false
    /** The page that was under Life then: coming back down to it opens Life again. */
    var underLife: String? = null

    /** From an add-on to a screen of Focus, such as the running timer; coming back down to where it lay opens it again. */
    fun leaveAddOn(a: app.focusproject.addons.AddOn, route: String) { fromAddOn = a; a.hide(); appRoutes.tryEmit(route) }
    var fromAddOn: app.focusproject.addons.AddOn? = null
    /** Where on the way back an add-on opens again; while it is set, the page on screen was opened from one. */
    var underAddOn by androidx.compose.runtime.mutableStateOf<Pair<String?, app.focusproject.addons.AddOn>?>(null)
    val addOnProject by lazy { AddOnProject(app, repo) }

    /** Opens a link written in a text (`focus:task/...`). False when it is not one of the app's own. */
    fun openLink(uri: String): Boolean {
        val to = when { uri.startsWith("person:") -> "person" to uri.removePrefix("person:"); uri.startsWith("focus:") -> uri.removePrefix("focus:").let { it.substringBefore('/') to it.substringAfter('/', "") }; else -> return false }
        val route = LifeLinks.route(to.first, to.second)
        if (route == null) { toast("This link leads nowhere any more"); return true }
        viewModelScope.launch {
            val dao = repo.dao
            val there = when (to.first) { "task" -> dao.task(to.second)?.let { it.deletedAt == null } ?: false; "habit" -> habitById.value[to.second].let { it == null || it.deletedAt == null }; "project" -> dao.project(to.second)?.let { it.deletedAt == null } ?: false
                "day" -> true; "note" -> dao.note(to.second)?.let { it.deletedAt == null } ?: false; else -> app.db.life().item(to.second)?.let { it.deletedAt == null } ?: false }
            if (!there) { toast("That was deleted. It may still be in the recycle bin."); return@launch }
            if (to.first == "project") repo.activateProject(to.second)
            if (route.startsWith("life")) openLife(route) else openInApp(route)
        }
        return true
    }

    /** Search text of the Notes tab, kept here so a #tag tapped in a note can set it. */
    /** The assistant pop-up, open over any screen. */
    val assistantOpen = kotlinx.coroutines.flow.MutableStateFlow(false)
    val noteSearch = kotlinx.coroutines.flow.MutableStateFlow("")

    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** Sessions whose review screen was already opened automatically in this process. */
    val autoOpenedReviews: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())

    /** Run a command; any failure is shown as a message instead of crashing. */
    init {
        // Every project has its "Reviewing flashcards" habit, in the selected phase.
        viewModelScope.launch {
            dao.observeActiveProject().map { p -> p?.let { it.id to it.selectedPhaseId } }.distinctUntilChanged().collect { key ->
                key?.let { runCatching { repo.ensureReviewHabit(it.first) } }
            }
        }
    }

    fun run(block: suspend () -> Unit) {
        viewModelScope.launch {
            try { block() } catch (t: kotlinx.coroutines.TimeoutCancellationException) { messages.tryEmit("That took too long. Try again.") } catch (c: kotlinx.coroutines.CancellationException) { throw c }
            catch (t: Throwable) { android.util.Log.w("Focus", t); messages.tryEmit(t.message ?: "Something went wrong") }
        }
    }

    fun toast(msg: String) { messages.tryEmit(msg) }

    /** The assistant conversation; it lives here so it keeps running while other screens are open. */
    val assistant: AssistantSession get() = app.assistantSession
    val assistantChats by lazy { StateFlowOf(dao.observeAssistantChats(), emptyList()) }
    val mistakes by lazy { StateFlowOf(dao.observeMistakes(), emptyList()) }
    val mistakeNotes by lazy { StateFlowOf(dao.observeMistakeNotes(), emptyList()) }
    val sources by lazy { StateFlowOf(dao.observeSources(), emptyList()) }
    val sourceLinks by lazy { StateFlowOf(dao.observeSourceLinks(), emptyList()) }
    val aiSchedules by lazy { StateFlowOf(dao.observeAiSchedules(), emptyList()) }
    val assistantLog by lazy { StateFlowOf(dao.observeAssistantActions(1000), emptyList()) }
}
