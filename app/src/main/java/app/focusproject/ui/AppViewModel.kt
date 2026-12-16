package app.focusproject.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.focusproject.FocusApp
import app.focusproject.data.Habit
import app.focusproject.data.Phase
import app.focusproject.data.Project
import app.focusproject.data.Review
import app.focusproject.data.Session
import app.focusproject.data.TaskItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModel(application: Application) : AndroidViewModel(application) {
    val app = application as FocusApp
    val repo = app.repo
    private val dao = repo.dao

    private fun <T> StateFlowOf(flow: kotlinx.coroutines.flow.Flow<T>, initial: T): StateFlow<T> =
        flow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    val projects = StateFlowOf(dao.observeProjects(), emptyList())
    val activeProject: StateFlow<Project?> = StateFlowOf(dao.observeActiveProject(), null)

    val phases: StateFlow<List<Phase>> = StateFlowOf(
        dao.observeActiveProject().flatMapLatest { p -> if (p == null) flowOf(emptyList()) else dao.observePhases(p.id) }, emptyList(),
    )

    val selectedPhase: StateFlow<Phase?> = StateFlowOf(
        combine(activeProject, phases) { p, list -> list.firstOrNull { it.id == p?.selectedPhaseId } ?: list.lastOrNull() }, null,
    )

    val habits: StateFlow<List<Habit>> = StateFlowOf(
        selectedPhase.flatMapLatest { ph -> if (ph == null) flowOf(emptyList()) else dao.observeHabits(ph.id) }, emptyList(),
    )

    val tasks: StateFlow<List<TaskItem>> = StateFlowOf(
        selectedPhase.flatMapLatest { ph -> if (ph == null) flowOf(emptyList()) else dao.observeTasksOfPhase(ph.id) }, emptyList(),
    )

    /** Lookup tables, including deleted items, so old logs always show names. */
    val habitById: StateFlow<Map<String, Habit>> = StateFlowOf(dao.observeAllHabits().map { l -> l.associateBy { it.id } }, emptyMap())
    val taskById: StateFlow<Map<String, TaskItem>> = StateFlowOf(dao.observeAllTasks().map { l -> l.associateBy { it.id } }, emptyMap())

    val running: StateFlow<Session?> = StateFlowOf(dao.observeRunningSession(), null)
    val unreviewed: StateFlow<Session?> = StateFlowOf(dao.observeUnreviewedSession(), null)
    val sessions: StateFlow<List<Session>> = StateFlowOf(dao.observeSessions(), emptyList())
    val reviews: StateFlow<Map<String, Review>> = StateFlowOf(dao.observeReviews().map { l -> l.associateBy { it.sessionId } }, emptyMap())

    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** Sessions whose review screen was already opened automatically in this process. */
    val autoOpenedReviews: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())

    /** Run a command; any failure is shown as a message instead of crashing. */
    fun run(block: suspend () -> Unit) {
        viewModelScope.launch {
            try { block() } catch (t: Throwable) { messages.tryEmit(t.message ?: "Something went wrong") }
        }
    }

    fun toast(msg: String) { messages.tryEmit(msg) }
}
