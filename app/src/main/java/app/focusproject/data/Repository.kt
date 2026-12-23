package app.focusproject.data

import androidx.room.withTransaction
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.time.ZoneId
import app.focusproject.study.Fsrs
import kotlin.math.max

/**
 * The command layer ("Action API"). The UI never writes to the database directly:
 * every change goes through one of these functions, runs in a transaction and is written
 * to the event log with its source. An AI assistant can later call the same functions.
 */
class Repository(private val db: AppDatabase) {
    val dao = db.dao()

    /** Called after every successful write with the name of the command. Used to plan backups and refresh widgets. */
    var onDataChanged: ((String) -> Unit)? = null

    /** A reward that was just earned: what was finished, and the reward. */
    data class EarnedReward(val reward: Reward, val what: String)
    /** Rewards earned by the latest changes, for the UI to celebrate. */
    val earnedRewards = kotlinx.coroutines.flow.MutableSharedFlow<EarnedReward>(extraBufferCapacity = 16)
    var onSegmentsChanged: (() -> Unit)? = null

    private suspend fun <T> command(
        name: String,
        source: String,
        args: Map<String, Any?>,
        block: suspend () -> T,
    ): T {
        val result = db.withTransaction {
            val r = block()
            dao.log(EventLog(source = source, command = name, payload = encode(args)))
            r
        }
        onDataChanged?.invoke(name)
        return result
    }

    private fun encode(args: Map<String, Any?>): String = buildJsonObject {
        args.forEach { (k, v) -> put(k, JsonPrimitive(v?.toString())) }
    }.toString()

    private fun now() = System.currentTimeMillis()

    // =================== Projects ===================

    suspend fun createProject(name: String, description: String, color: Long, firstPhaseName: String, source: String = SRC_USER): Project =
        command("createProject", source, mapOf("name" to name)) {
            val project = Project(name = name.trim(), description = description.trim(), color = color, status = ProjectStatus.ACTIVE)
            val phase = Phase(projectId = project.id, name = firstPhaseName.trim().ifEmpty { "Phase 1" }, status = PhaseStatus.ACTIVE, startedAt = now())
            dao.deactivateAllProjects(now())
            dao.upsertProject(project.copy(selectedPhaseId = phase.id))
            dao.upsertPhase(phase)
            project.copy(selectedPhaseId = phase.id)
        }

    suspend fun updateProject(id: String, name: String, description: String, color: Long, source: String = SRC_USER) =
        command("updateProject", source, mapOf("id" to id, "name" to name)) {
            val p = dao.project(id) ?: error("Project not found")
            dao.upsertProject(p.copy(name = name.trim(), description = description.trim(), color = color, updatedAt = now()))
        }

    suspend fun activateProject(id: String, source: String = SRC_USER) =
        command("activateProject", source, mapOf("id" to id)) {
            val p = dao.project(id) ?: error("Project not found")
            dao.deactivateAllProjects(now())
            dao.upsertProject(p.copy(status = ProjectStatus.ACTIVE, completedAt = null, updatedAt = now()))
        }

    suspend fun completeProject(id: String, source: String = SRC_USER) =
        command("completeProject", source, mapOf("id" to id)) {
            val p = dao.project(id) ?: error("Project not found")
            val t = now()
            dao.phases(id).filter { it.status != PhaseStatus.DONE }.forEach {
                dao.upsertPhase(it.copy(status = PhaseStatus.DONE, endedAt = t, updatedAt = t))
            }
            dao.upsertProject(p.copy(status = ProjectStatus.COMPLETED, completedAt = t, updatedAt = t))
            earn(RewardTarget.PROJECT, p.id, p.name)
        }

    suspend fun deleteProject(id: String, source: String = SRC_USER) =
        command("deleteProject", source, mapOf("id" to id)) {
            val p = dao.project(id) ?: error("Project not found")
            dao.upsertProject(p.copy(deletedAt = now(), status = ProjectStatus.INACTIVE, updatedAt = now()))
        }

    // =================== Phases ===================

    suspend fun createPhase(projectId: String, name: String, goal: String, copyHabitsFromPhaseId: String?, select: Boolean,
                            source: String = SRC_USER, unlockAfter: List<String> = emptyList()): Phase =
        command("createPhase", source, mapOf("projectId" to projectId, "name" to name, "copyFrom" to copyHabitsFromPhaseId, "unlockAfter" to unlockAfter)) {
            val order = dao.phases(projectId).size
            val phase = Phase(projectId = projectId, name = name.trim(), goal = goal.trim(), sortOrder = order, unlockAfter = unlockAfter.joinToString(","))
            dao.upsertPhase(phase)
            if (copyHabitsFromPhaseId != null) {
                dao.habits(copyHabitsFromPhaseId).forEach { h ->
                    dao.upsertHabit(h.copy(id = newId(), phaseId = phase.id, createdAt = now(), updatedAt = now()))
                }
            }
            if (select) selectPhaseInternal(projectId, phase.id)
            phase
        }

    suspend fun selectPhase(projectId: String, phaseId: String, source: String = SRC_USER) =
        command("selectPhase", source, mapOf("projectId" to projectId, "phaseId" to phaseId)) {
            selectPhaseInternal(projectId, phaseId)
        }

    private suspend fun selectPhaseInternal(projectId: String, phaseId: String) {
        val p = dao.project(projectId) ?: error("Project not found")
        val ph = dao.phase(phaseId) ?: error("Phase not found")
        if (ph.status == PhaseStatus.PLANNED && !PhaseUnlocks.isLocked(ph, dao.phases(projectId))) dao.upsertPhase(ph.copy(status = PhaseStatus.ACTIVE, startedAt = now(), updatedAt = now()))
        dao.upsertProject(p.copy(selectedPhaseId = phaseId, updatedAt = now()))
    }

    suspend fun updatePhase(id: String, name: String, goal: String, unlockAfter: List<String>? = null, source: String = SRC_USER) =
        command("updatePhase", source, mapOf("id" to id, "name" to name, "unlockAfter" to unlockAfter)) {
            val ph = dao.phase(id) ?: error("Phase not found")
            if (unlockAfter != null) require(!PhaseUnlocks.wouldCycle(id, unlockAfter, dao.phases(ph.projectId))) { "That would make phases wait on each other in a loop" }
            dao.upsertPhase(ph.copy(name = name.trim(), goal = goal.trim(), unlockAfter = unlockAfter?.joinToString(",") ?: ph.unlockAfter, updatedAt = now()))
        }

    /** Sets a phase's status. Returns the phases that opened because this one is now done. */
    suspend fun setPhaseStatus(id: String, status: String, source: String = SRC_USER): List<Phase> =
        command("setPhaseStatus", source, mapOf("id" to id, "status" to status)) {
            val ph = dao.phase(id) ?: error("Phase not found")
            val t = now()
            dao.upsertPhase(
                ph.copy(
                    status = status,
                    startedAt = ph.startedAt ?: if (status != PhaseStatus.PLANNED) t else null,
                    endedAt = if (status == PhaseStatus.DONE) t else null,
                    updatedAt = t,
                )
            )
            if (status == PhaseStatus.DONE && ph.status != PhaseStatus.DONE) earn(RewardTarget.PHASE, ph.id, ph.name)
            if (status != PhaseStatus.DONE) return@command emptyList()
            PhaseUnlocks.openedBy(ph, dao.phases(ph.projectId)).map { o ->
                o.copy(status = PhaseStatus.ACTIVE, startedAt = t, updatedAt = t).also { dao.upsertPhase(it) }
            }
        }

    suspend fun deletePhase(id: String, source: String = SRC_USER) =
        command("deletePhase", source, mapOf("id" to id)) {
            val ph = dao.phase(id) ?: error("Phase not found")
            val siblings = dao.phases(ph.projectId).filter { it.id != id }
            require(siblings.isNotEmpty()) { "A project needs at least one phase" }
            dao.upsertPhase(ph.copy(deletedAt = now(), updatedAt = now()))
            val p = dao.project(ph.projectId)
            if (p != null && p.selectedPhaseId == id) dao.upsertProject(p.copy(selectedPhaseId = siblings.last().id, updatedAt = now()))
        }

    // =================== Habits ===================

    suspend fun createHabit(phaseId: String, name: String, color: Long, icon: String, source: String = SRC_USER): Habit =
        command("createHabit", source, mapOf("phaseId" to phaseId, "name" to name)) {
            val ph = dao.phase(phaseId) ?: error("Phase not found")
            val h = Habit(phaseId = phaseId, projectId = ph.projectId, name = name.trim(), color = color, icon = icon, sortOrder = dao.habits(phaseId).size)
            dao.upsertHabit(h)
            h
        }

    suspend fun updateHabit(id: String, name: String, color: Long, icon: String, source: String = SRC_USER) =
        command("updateHabit", source, mapOf("id" to id, "name" to name)) {
            val h = dao.habit(id) ?: error("Habit not found")
            dao.upsertHabit(h.copy(name = name.trim(), color = color, icon = icon, updatedAt = now()))
        }

    suspend fun deleteHabit(id: String, source: String = SRC_USER) =
        command("deleteHabit", source, mapOf("id" to id)) {
            require(!isReviewHabit(id)) { "The \"$REVIEW_HABIT_NAME\" habit keeps your study time and cannot be deleted" }
            val h = dao.habit(id) ?: error("Habit not found")
            val t = now()
            dao.tasksOfHabit(id).forEach { dao.upsertTask(it.copy(deletedAt = t, updatedAt = t)) }
            dao.upsertHabit(h.copy(deletedAt = t, updatedAt = t))
        }

    suspend fun moveHabit(id: String, up: Boolean, source: String = SRC_USER) =
        command("moveHabit", source, mapOf("id" to id, "up" to up)) {
            val h = dao.habit(id) ?: error("Habit not found")
            val list = dao.habits(h.phaseId).toMutableList()
            val i = list.indexOfFirst { it.id == id }
            val j = if (up) i - 1 else i + 1
            if (i >= 0 && j in list.indices) {
                java.util.Collections.swap(list, i, j)
                list.forEachIndexed { idx, x -> dao.upsertHabit(x.copy(sortOrder = idx)) }
            }
        }

    // =================== Tasks ===================

    suspend fun createTask(habitId: String, title: String, notes: String, estimateMinutes: Int?, dependsOn: List<DepSpec> = emptyList(), source: String = SRC_USER): TaskItem =
        command("createTask", source, mapOf("habitId" to habitId, "title" to title, "deps" to dependsOn.size)) {
            val h = dao.habit(habitId) ?: error("A task must belong to a habit")
            require(!isReviewHabit(habitId)) { "The flashcard review habit has no tasks; choose another habit" }
            val t = TaskItem(
                habitId = habitId, phaseId = h.phaseId, projectId = h.projectId, title = title.trim(),
                notes = notes.trim(), estimateMinutes = estimateMinutes, sortOrder = dao.tasksOfHabit(habitId).size,
            )
            dao.upsertTask(t)
            if (dependsOn.isNotEmpty()) setDependenciesInternal(t.id, dependsOn)
            t
        }

    suspend fun updateTask(id: String, title: String, notes: String, estimateMinutes: Int?, habitId: String, source: String = SRC_USER) =
        command("updateTask", source, mapOf("id" to id, "title" to title, "habitId" to habitId)) {
            val t = dao.task(id) ?: error("Task not found")
            val h = dao.habit(habitId) ?: error("A task must belong to a habit")
            dao.upsertTask(
                t.copy(title = title.trim(), notes = notes.trim(), estimateMinutes = estimateMinutes,
                    habitId = h.id, phaseId = h.phaseId, projectId = h.projectId, updatedAt = now())
            )
        }

    /** Changes a task's status and returns the tasks this unlocked, so the UI can announce them. */
    suspend fun setTaskStatus(id: String, status: String, source: String = SRC_USER): List<TaskItem> =
        command("setTaskStatus", source, mapOf("id" to id, "status" to status)) {
            val t = dao.task(id) ?: error("Task not found")
            val before = currentLocks(t.projectId)
            dao.upsertTask(t.copy(status = status, completedAt = if (status == TaskStatus.DONE) now() else null, updatedAt = now()))
            if (status == TaskStatus.DONE && t.status != TaskStatus.DONE) {
                earn(RewardTarget.TASK, t.id, t.title)
                val habitTasks = dao.tasksOfHabit(t.habitId).filter { it.deletedAt == null }
                if (habitTasks.isNotEmpty() && habitTasks.all { it.id == t.id || it.status == TaskStatus.DONE })
                    dao.habit(t.habitId)?.let { earn(RewardTarget.HABIT, it.id, "every task in ${it.name}") }
                val projectTasks = dao.allTasksOfProject(t.projectId).filter { it.deletedAt == null }
                val phaseTasks = projectTasks.filter { it.phaseId == t.phaseId }
                if (phaseTasks.all { it.id == t.id || it.status == TaskStatus.DONE })
                    dao.phase(t.phaseId)?.let { earn(RewardTarget.PHASE, it.id, "every task in ${it.name}") }
            }
            val after = currentLocks(t.projectId)
            (before.keys - after.keys).mapNotNull { dao.task(it) }
        }

    /** Marks a reward as earned (once) and tells the UI. */
    private suspend fun earn(type: String, targetId: String, what: String) {
        val r = dao.rewardFor(type, targetId) ?: return
        if (r.earnedAt != null) return
        val e = r.copy(earnedAt = now(), updatedAt = now())
        dao.upsertReward(e)
        earnedRewards.tryEmit(EarnedReward(e, what))
    }

    /** Sets, changes or (with blank [text]) removes the reward for finishing a task, habit, phase or project. */
    suspend fun setReward(targetType: String, targetId: String, text: String, source: String = SRC_USER): Reward? =
        command("setReward", source, mapOf("type" to targetType, "id" to targetId)) {
            require(targetType in listOf(RewardTarget.TASK, RewardTarget.HABIT, RewardTarget.PHASE, RewardTarget.PROJECT)) { "Unknown reward target $targetType" }
            val projectId = when (targetType) {
                RewardTarget.TASK -> dao.task(targetId)?.projectId
                RewardTarget.HABIT -> dao.habit(targetId)?.projectId
                RewardTarget.PHASE -> dao.phase(targetId)?.projectId
                else -> dao.project(targetId)?.id
            } ?: error("Not found")
            val cur = dao.rewardFor(targetType, targetId)
            when {
                text.isBlank() -> { cur?.takeIf { it.deletedAt == null }?.let { dao.upsertReward(it.copy(deletedAt = now(), updatedAt = now())); db.life().putTrash(TrashEntry(type = TrashBox.REWARD, title = it.text, place = "Reward", payload = it.id, deletedBy = sourceName(source))) }; null }
                cur != null -> cur.copy(text = text.trim(), updatedAt = now()).also { dao.upsertReward(it) }
                else -> Reward(projectId = projectId, targetType = targetType, targetId = targetId, text = text.trim()).also { dao.upsertReward(it) }
            }
        }

    suspend fun claimReward(id: String, source: String = SRC_USER) = command("claimReward", source, mapOf("id" to id)) {
        val r = dao.allRewards().firstOrNull { it.id == id } ?: error("Reward not found")
        dao.upsertReward(r.copy(claimedAt = now(), updatedAt = now()))
    }

    /** Sets or clears ([due] null) a task's due date, as the start of that day in milliseconds. */
    suspend fun setTaskDue(id: String, due: Long?, source: String = SRC_USER) = command("setTaskDue", source, mapOf("id" to id, "due" to due)) {
        val t = dao.task(id) ?: error("Task not found")
        dao.upsertTask(t.copy(dueDate = due, updatedAt = now()))
    }

    /** Locked tasks of a project, computed from the database. */
    suspend fun currentLocks(projectId: String): Map<String, Unlocks.Lock> {
        val tasks = dao.allTasksOfProject(projectId).filter { it.deletedAt == null }
        return Unlocks.locks(tasks, dao.dependencies(), dao.taskTimes().associateBy { it.taskId })
    }

    data class DepSpec(val dependsOnTaskId: String, val criteria: String = DependencyCriteria.COMPLETED, val minutes: Int? = null)

    /** Replaces all dependencies of a task. Refuses a dependency that would create a cycle. */
    suspend fun setTaskDependencies(taskId: String, deps: List<DepSpec>, source: String = SRC_USER) =
        command("setTaskDependencies", source, mapOf("taskId" to taskId, "deps" to deps.joinToString { "${it.dependsOnTaskId}:${it.criteria}:${it.minutes}" })) {
            setDependenciesInternal(taskId, deps)
        }

    private suspend fun setDependenciesInternal(taskId: String, deps: List<DepSpec>) {
        dao.task(taskId) ?: error("Task not found")
        val t = now()
        dao.clearDependenciesOf(taskId, t)
        val existing = dao.dependencies()
        deps.distinctBy { it.dependsOnTaskId }.forEach { d ->
            dao.task(d.dependsOnTaskId) ?: error("The task it depends on was not found")
            require(d.criteria in DependencyCriteria.all) { "Unknown criteria ${d.criteria}" }
            require(d.criteria != DependencyCriteria.TIME_SPENT || (d.minutes ?: 0) > 0) { "Give the minutes of focus needed" }
            require(!Unlocks.wouldCycle(taskId, d.dependsOnTaskId, existing)) { "That would make tasks wait on each other in a loop" }
            dao.upsertDependency(TaskDependency(taskId = taskId, dependsOnTaskId = d.dependsOnTaskId, criteria = d.criteria,
                minutes = if (d.criteria == DependencyCriteria.TIME_SPENT) d.minutes else null, createdAt = t))
        }
    }

    /**
     * Adds a numbered series such as "Chapter 1" to "Chapter 12" in one go. With [chain], each task
     * unlocks when the previous one meets [criteria], so only the next one shows in the list.
     * Use {n} in [pattern] for the number; without it the number is appended.
     */
    suspend fun createTaskSeries(
        habitId: String, pattern: String, from: Int, to: Int, chain: Boolean,
        criteria: String = DependencyCriteria.COMPLETED, minutes: Int? = null, estimateMinutes: Int? = null,
        afterTaskId: String? = null, source: String = SRC_USER,
    ): List<TaskItem> = command("createTaskSeries", source, mapOf("habitId" to habitId, "pattern" to pattern, "from" to from, "to" to to, "chain" to chain)) {
        require(!isReviewHabit(habitId)) { "The flashcard review habit has no tasks; choose another habit" }
        require(to >= from) { "The last number must be at least the first" }
        require(to - from < 500) { "At most 500 tasks at once" }
        val h = dao.habit(habitId) ?: error("A task must belong to a habit")
        var order = dao.tasksOfHabit(habitId).size
        var previous: String? = afterTaskId
        (from..to).map { n ->
            val title = if (pattern.contains("{n}")) pattern.replace("{n}", n.toString()) else "${pattern.trim()} $n"
            val task = TaskItem(habitId = habitId, phaseId = h.phaseId, projectId = h.projectId, title = title.trim(),
                estimateMinutes = estimateMinutes, sortOrder = order++)
            dao.upsertTask(task)
            if (chain && previous != null) setDependenciesInternal(task.id, listOf(DepSpec(previous!!, criteria, minutes)))
            previous = task.id
            task
        }
    }

    suspend fun deleteTask(id: String, source: String = SRC_USER) =
        command("deleteTask", source, mapOf("id" to id)) {
            val t = dao.task(id) ?: error("Task not found")
            dao.upsertTask(t.copy(deletedAt = now(), updatedAt = now()))
        }

    /** Moves tasks to another habit (any phase of the same project, or another project). Their notes and cards follow. */
    suspend fun moveTasks(ids: List<String>, habitId: String, source: String = SRC_USER) =
        command("moveTasks", source, mapOf("ids" to ids.size, "habitId" to habitId)) {
            require(!isReviewHabit(habitId)) { "Tasks cannot go into the flashcard review habit" }
            val h = dao.habit(habitId) ?: error("Habit not found")
            var order = dao.tasksOfHabit(habitId).size
            val t = now()
            for (id in ids) {
                val task = dao.task(id) ?: continue
                if (task.habitId == habitId) continue
                dao.upsertTask(task.copy(habitId = h.id, phaseId = h.phaseId, projectId = h.projectId, sortOrder = order++, updatedAt = t))
                dao.everyNoteOfTask(id).forEach { dao.upsertNote(it.copy(habitId = h.id, phaseId = h.phaseId, projectId = h.projectId, updatedAt = t)) }
                dao.everyDeckOfTask(id).forEach { dao.upsertDeck(it.copy(habitId = h.id, projectId = h.projectId, updatedAt = t)) }
                dao.everyCardOfTask(id).filter { it.habitId != null }.forEach { dao.upsertCard(it.copy(habitId = h.id, updatedAt = t)) }
            }
        }

    suspend fun setTasksDone(ids: List<String>, done: Boolean, source: String = SRC_USER) =
        command("setTasksDone", source, mapOf("ids" to ids.size, "done" to done)) {
            val t = now()
            for (id in ids) {
                val task = dao.task(id) ?: continue
                if ((task.status == TaskStatus.DONE) == done) continue
                dao.upsertTask(task.copy(status = if (done) TaskStatus.DONE else TaskStatus.TODO, completedAt = if (done) t else null, updatedAt = t))
            }
        }

    /** Stars or unstars tasks; starred tasks are listed first. */
    suspend fun setTasksStarred(ids: List<String>, starred: Boolean, source: String = SRC_USER) =
        command("setTasksStarred", source, mapOf("ids" to ids.size, "starred" to starred)) {
            val t = now()
            ids.forEach { id -> dao.task(id)?.takeIf { it.starred != starred }?.let { dao.upsertTask(it.copy(starred = starred, updatedAt = t)) } }
        }

    suspend fun setHabitStarred(id: String, starred: Boolean, source: String = SRC_USER) =
        command("setHabitStarred", source, mapOf("id" to id, "starred" to starred)) {
            val h = dao.habit(id) ?: error("Habit not found")
            dao.upsertHabit(h.copy(starred = starred, updatedAt = now()))
        }

    suspend fun deleteTasks(ids: List<String>, source: String = SRC_USER) =
        command("deleteTasks", source, mapOf("ids" to ids.size)) {
            val t = now()
            ids.forEach { id -> dao.task(id)?.let { dao.upsertTask(it.copy(deletedAt = t, updatedAt = t)) } }
        }

    // =================== Subtasks ===================

    suspend fun addSubtask(taskId: String, title: String, source: String = SRC_USER): Subtask =
        command("addSubtask", source, mapOf("taskId" to taskId)) {
            require(title.isNotBlank()) { "The subtask is empty" }
            dao.task(taskId) ?: error("Task not found")
            Subtask(taskId = taskId, title = title.trim(), sortOrder = dao.subtasksOf(taskId).size).also { dao.upsertSubtask(it) }
        }

    suspend fun updateSubtask(id: String, title: String? = null, done: Boolean? = null, source: String = SRC_USER) =
        command("updateSubtask", source, mapOf("id" to id, "done" to done)) {
            val st = dao.subtask(id) ?: error("Subtask not found")
            val t = now()
            val nowDone = done ?: st.done
            val credit = if (nowDone && !st.done) creditSplit(st, t) else 0L
            dao.upsertSubtask(st.copy(title = title?.trim()?.ifBlank { null } ?: st.title, done = nowDone,
                spentMs = st.spentMs + credit, doneAt = if (nowDone) (if (st.done) st.doneAt else t) else null, updatedAt = t))
        }

    /**
     * Ticking a subtask off during a session of its task (or within 12 hours after one) gives it the focus time
     * since the session started or since the previous subtask was ticked off in it. A session started for one
     * subtask counts for that subtask on its own, so nothing is split from it.
     */
    private suspend fun creditSplit(st: Subtask, t: Long): Long {
        val running = dao.runningSession()
        val s = when {
            running != null -> running.takeIf { it.taskId == st.taskId }
            else -> dao.lastEndedSessionOfTask(st.taskId)?.takeIf { t - (it.endedAt ?: 0) < 12 * 3_600_000L }
        } ?: return 0
        if (s.subtaskId != null) return 0
        val focus = focusSoFar(s, t)
        val credit = (focus - s.splitFocusMs).coerceAtLeast(0)
        dao.upsertSession(s.copy(splitFocusMs = focus, updatedAt = t))
        return credit
    }

    /** Focus time of a session up to [t], counting the focus segment still running. */
    private suspend fun focusSoFar(s: Session, t: Long): Long =
        dao.segments(s.id).filter { it.type == SegmentType.FOCUS }.sumOf { (it.endedAt ?: t) - it.startedAt }

    suspend fun deleteSubtask(id: String, source: String = SRC_USER) =
        command("deleteSubtask", source, mapOf("id" to id)) {
            val st = dao.subtask(id) ?: error("Subtask not found")
            dao.upsertSubtask(st.copy(deletedAt = now(), updatedAt = now()))
        }

    suspend fun moveSubtask(id: String, up: Boolean, source: String = SRC_USER) =
        command("moveSubtask", source, mapOf("id" to id, "up" to up)) {
            val st = dao.subtask(id) ?: error("Subtask not found")
            val list = dao.subtasksOf(st.taskId).toMutableList()
            val i = list.indexOfFirst { it.id == id }; val j = if (up) i - 1 else i + 1
            if (i >= 0 && j in list.indices) {
                java.util.Collections.swap(list, i, j)
                list.forEachIndexed { idx, x -> dao.upsertSubtask(x.copy(sortOrder = idx)) }
            }
        }

    // =================== Reviewing flashcards (a habit without tasks) ===================

    /**
     * Every project has a habit "Reviewing flashcards". It has no tasks: time spent studying cards is recorded as
     * sessions on the habit itself (their task id is [reviewTaskId], which is not a real task). The habit follows
     * the selected phase so it is always shown in Plan. Returns null when the project has no phase yet.
     */
    suspend fun ensureReviewHabit(projectId: String): Habit? {
        val project = dao.project(projectId) ?: return null
        val phases = dao.phases(projectId).filter { it.deletedAt == null }
        val phase = phases.firstOrNull { it.id == project.selectedPhaseId } ?: phases.lastOrNull() ?: return null
        val id = reviewHabitId(projectId)
        val h = dao.habit(id)
        return when {
            h == null -> Habit(id = id, phaseId = phase.id, projectId = projectId, name = REVIEW_HABIT_NAME, color = project.color,
                icon = "cards", sortOrder = 10_000).also { dao.upsertHabit(it) }
            h.phaseId != phase.id || h.deletedAt != null || h.archived ->
                h.copy(phaseId = phase.id, deletedAt = null, archived = false, updatedAt = now()).also { dao.upsertHabit(it) }
            else -> h
        }
    }

    /**
     * Before 1.11.2 flashcard study time went to the project that was active when the study screen closed, so it
     * could land in a project whose cards were never studied. This moves each such session to the project whose
     * cards were answered in it (most answers wins). Run once. Returns the number of sessions moved.
     */
    suspend fun repairReviewTimeProjects(): Int {
        val deckProject = dao.allDecks().associate { it.id to it.projectId }
        val cardProject = dao.allCards().mapNotNull { c -> c.deckId?.let { d -> deckProject[d]?.let { c.id to it } } }.toMap()
        val answers = dao.allCardReviews().filter { it.deviceId != "kindle" }.sortedBy { it.at }
        val study = dao.allSessions().filter { it.deletedAt == null && isReviewTask(it.taskId) }.sortedBy { it.startedAt }
        var moved = 0
        study.forEachIndexed { i, s ->
            val until = minOf(study.getOrNull(i + 1)?.startedAt ?: Long.MAX_VALUE, s.startedAt + 6 * 3_600_000L)
            val owner = answers.filter { it.at >= s.startedAt && it.at < until }.mapNotNull { cardProject[it.cardId] }
                .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: return@forEachIndexed
            if (owner == s.projectId) return@forEachIndexed
            val h = ensureReviewHabit(owner) ?: return@forEachIndexed
            dao.upsertSession(s.copy(projectId = owner, habitId = h.id, phaseId = h.phaseId, taskId = reviewTaskId(h.id), updatedAt = now()))
            moved++
        }
        return moved
    }

    /**
     * Records [activeMs] of flashcard study, started at [startedAt], as a finished session of the project's
     * "Reviewing flashcards" habit. Skipped while the timer runs (that time already counts for the running task).
     * Returns the session, or null when nothing was recorded.
     */
    suspend fun recordReviewTime(projectId: String, startedAt: Long, activeMs: Long, cards: Int): Session? {
        if (activeMs < 1000 || dao.runningSession() != null) return null
        return command("recordReviewTime", SRC_USER, mapOf("ms" to activeMs, "cards" to cards)) {
            val h = ensureReviewHabit(projectId) ?: return@command null
            val end = startedAt + activeMs
            val s = Session(taskId = reviewTaskId(h.id), habitId = h.id, phaseId = h.phaseId, projectId = projectId,
                mode = SessionMode.STOPWATCH, goal = "Reviewed $cards card${if (cards == 1) "" else "s"}",
                state = SessionState.ENDED, startedAt = startedAt, endedAt = end, focusMs = activeMs,
                zoneId = ZoneId.systemDefault().id, lastHeartbeat = end, reviewed = true)
            dao.upsertSession(s)
            dao.upsertSegment(Segment(sessionId = s.id, type = SegmentType.FOCUS, startedAt = startedAt, endedAt = end))
            s
        }
    }

    // =================== Mistakes ===================

    /** Logs a new mistake or saves changes. A task sets the habit; a habit must be in the mistake's project. */
    suspend fun saveMistake(m: Mistake, source: String = SRC_USER): Mistake =
        command(if (dao.mistake(m.id) == null) "logMistake" else "updateMistake", source, mapOf("id" to m.id, "title" to m.title)) {
            require(m.title.isNotBlank()) { "A mistake needs a name" }
            val old = dao.mistake(m.id)
            val task = m.taskId?.let { dao.task(it) ?: error("Task not found") }
            val habitId = task?.habitId ?: m.habitId
            val habit = habitId?.let { dao.habit(it) ?: error("Habit not found") }
            val projectId = old?.projectId ?: task?.projectId ?: habit?.projectId ?: m.projectId
            if (habit != null) require(habit.projectId == projectId) { "That habit is in another project" }
            m.copy(title = m.title.trim(), details = m.details.trim(), lesson = m.lesson.trim(), habitId = habitId, projectId = projectId,
                createdAt = old?.createdAt ?: m.createdAt, updatedAt = now()).also { dao.upsertMistake(it) }
        }

    /** To the recycle bin; its notes, sources and links stay and come back with it. */
    suspend fun deleteMistake(id: String, source: String = SRC_USER) = command("deleteMistake", source, mapOf("id" to id)) {
        val m = dao.mistake(id) ?: error("Mistake not found")
        dao.upsertMistake(m.copy(deletedAt = now(), updatedAt = now()))
    }

    suspend fun attachNoteToMistake(mistakeId: String, noteId: String, source: String = SRC_USER) =
        command("attachNoteToMistake", source, mapOf("id" to mistakeId, "noteId" to noteId)) {
            require(dao.mistake(mistakeId)?.deletedAt == null) { "Mistake not found" }
            dao.upsertMistakeNote(MistakeNote(MistakeNote.idOf(mistakeId, noteId), mistakeId, noteId))
        }

    suspend fun detachNoteFromMistake(mistakeId: String, noteId: String, source: String = SRC_USER) =
        command("detachNoteFromMistake", source, mapOf("id" to mistakeId, "noteId" to noteId)) { dao.deleteMistakeNote(MistakeNote.idOf(mistakeId, noteId)) }

    // =================== To learn ===================

    /**
     * Marks a note, source, card or mistake as "To learn" (or takes the mark off). For a mistake this is the
     * opposite of its "learned" switch. [type] is NOTE, SOURCE, CARD or MISTAKE.
     */
    suspend fun setToLearn(type: String, id: String, value: Boolean, source: String = SRC_USER) =
        command("setToLearn", source, mapOf("type" to type, "id" to id, "value" to value)) {
            when (type.uppercase()) {
                "NOTE" -> { val n = dao.note(id) ?: error("Note not found"); put(n.copy(toLearn = value, updatedAt = now())) }
                "SOURCE" -> { val s = dao.source(id) ?: error("Source not found"); dao.upsertSource(s.copy(toLearn = value, updatedAt = now())) }
                "CARD" -> { val c = dao.card(id) ?: error("Card not found"); put(c.copy(toLearn = value, updatedAt = now())) }
                "MISTAKE" -> { val m = dao.mistake(id) ?: error("Mistake not found"); dao.upsertMistake(m.copy(learned = !value, updatedAt = now())) }
                else -> error("Mark a note, source, card or mistake")
            }
        }

    // =================== Sources ===================

    /**
     * Saves a new or changed source and sets its links to exactly [habitIds] and [taskIds], and to [mistakeIds]
     * and [noteIds] when given (null keeps those links as they are).
     */
    suspend fun saveSource(src: Source, habitIds: Set<String>, taskIds: Set<String>, source: String = SRC_USER, mistakeIds: Set<String>? = null,
                           noteIds: Set<String>? = null): Source =
        command(if (dao.source(src.id) == null) "createSource" else "updateSource", source, mapOf("id" to src.id, "title" to src.title)) {
            require(src.title.isNotBlank()) { "A source needs a title" }
            require(src.kind in SourceKind.all) { "Unknown source type" }
            val old = dao.source(src.id)
            val saved = src.copy(title = src.title.trim(), url = src.url.trim(), author = src.author.trim(),
                createdAt = old?.createdAt ?: src.createdAt, updatedAt = now())
            dao.upsertSource(saved)
            val have = dao.linksOfSource(src.id)
            // Mistake links are kept unless given: the source dialog edits habits and tasks.
            val mistakes = mistakeIds ?: have.filter { it.targetType == SourceTarget.MISTAKE }.map { it.targetId }.toSet()
            val notes = noteIds ?: have.filter { it.targetType == SourceTarget.NOTE }.map { it.targetId }.toSet()
            val want = habitIds.map { SourceTarget.HABIT to it } + taskIds.map { SourceTarget.TASK to it } + mistakes.map { SourceTarget.MISTAKE to it } +
                notes.map { SourceTarget.NOTE to it }
            have.filter { l -> want.none { it.second == l.targetId } }.forEach { dao.deleteSourceLink(it.id) }
            want.filter { w -> have.none { it.targetId == w.second } }.forEach { (type, target) ->
                dao.upsertSourceLink(SourceLink(SourceLink.idOf(src.id, target), src.id, type, target))
            }
            saved
        }

    /** Links one more habit, task, mistake or note to a source. */
    suspend fun linkSource(sourceId: String, targetType: String, targetId: String, source: String = SRC_USER) =
        command("linkSource", source, mapOf("id" to sourceId, "target" to targetId)) {
            require(dao.source(sourceId)?.deletedAt == null) { "Source not found" }
            require(targetType in SourceTarget.all) { "Link to a habit, a task, a mistake or a note" }
            dao.upsertSourceLink(SourceLink(SourceLink.idOf(sourceId, targetId), sourceId, targetType, targetId))
        }

    suspend fun unlinkSource(sourceId: String, targetId: String, source: String = SRC_USER) =
        command("unlinkSource", source, mapOf("id" to sourceId, "target" to targetId)) { dao.deleteSourceLink(SourceLink.idOf(sourceId, targetId)) }

    /** To the recycle bin; its file and links stay and come back with it. */
    suspend fun deleteSource(id: String, source: String = SRC_USER) = command("deleteSource", source, mapOf("id" to id)) {
        val x = dao.source(id) ?: error("Source not found")
        dao.upsertSource(x.copy(deletedAt = now(), updatedAt = now()))
    }

    // =================== KPIs ===================

    suspend fun createKpi(projectId: String, habitId: String?, name: String, kind: String, negative: Boolean, unit: String, target: Double?,
                          source: String = SRC_USER): Kpi =
        command("createKpi", source, mapOf("name" to name, "kind" to kind, "negative" to negative)) {
            require(name.isNotBlank()) { "A KPI needs a name" }
            require(kind == KpiKind.YES_NO || kind == KpiKind.NUMBER) { "Unknown KPI type" }
            require(target == null || (target.isFinite() && target >= 0)) { "The target must be a number of 0 or more" }
            if (habitId != null) require(dao.habit(habitId)?.projectId == projectId) { "That habit is not in this project" }
            Kpi(projectId = projectId, habitId = habitId, name = name.trim(), kind = kind, negative = negative, unit = unit.trim(),
                target = if (kind == KpiKind.NUMBER) target else null, sortOrder = dao.kpisOf(projectId).size).also { dao.upsertKpi(it) }
        }

    /** Changes a KPI's name, habit, unit, target or direction. Its type stays (entries would not fit another). */
    suspend fun updateKpi(k: Kpi, source: String = SRC_USER) = command("updateKpi", source, mapOf("id" to k.id, "name" to k.name)) {
        val old = dao.kpi(k.id) ?: error("KPI not found")
        require(k.name.isNotBlank()) { "A KPI needs a name" }
        require(k.target == null || (k.target.isFinite() && k.target >= 0)) { "The target must be a number of 0 or more" }
        if (k.habitId != null) require(dao.habit(k.habitId)?.projectId == old.projectId) { "That habit is not in this project" }
        dao.upsertKpi(k.copy(name = k.name.trim(), unit = k.unit.trim(), kind = old.kind, projectId = old.projectId,
            target = if (old.kind == KpiKind.NUMBER) k.target else null, createdAt = old.createdAt, updatedAt = now()))
    }

    /** To the recycle bin; its entries stay and come back with it. */
    suspend fun deleteKpi(id: String, source: String = SRC_USER) = command("deleteKpi", source, mapOf("id" to id)) {
        val k = dao.kpi(id) ?: error("KPI not found")
        dao.upsertKpi(k.copy(deletedAt = now(), updatedAt = now()))
    }

    /** Records [value] for [day] (1 or 0 for yes or no), replacing what that day had. Null clears the day. */
    suspend fun recordKpi(kpiId: String, day: java.time.LocalDate, value: Double?, note: String = "", source: String = SRC_USER) =
        command("recordKpi", source, mapOf("id" to kpiId, "day" to day.toString(), "value" to value)) {
            val k = dao.kpi(kpiId)?.takeIf { it.deletedAt == null } ?: error("KPI not found")
            require(!day.isAfter(java.time.LocalDate.now())) { "A day in the future cannot be recorded yet" }
            val id = KpiEntry.idOf(kpiId, day.toEpochDay())
            if (value == null) {
                // A number is kept in the recycle bin; a yes or no is one tap to give again.
                if (k.kind != KpiKind.YES_NO) dao.entriesOf(kpiId).firstOrNull { it.id == id }?.let { e ->
                    db.life().putTrash(TrashEntry(type = TrashBox.KPI_ENTRY, title = "${k.name}: ${e.value} on $day", place = "KPI entry", payload = "$kpiId|$day|${e.value}|${e.note}", deletedBy = sourceName(source)))
                }
                dao.deleteKpiEntry(id); return@command
            }
            require(value.isFinite()) { "Not a number" }
            val v = if (k.kind == KpiKind.YES_NO) (if (value > 0) 1.0 else 0.0) else value
            dao.upsertKpiEntry(KpiEntry(id, kpiId, day.toEpochDay(), v, note.trim(), now()))
        }

    // =================== Logging time after the fact ===================

    /**
     * Records a session that happened without the timer, from [start] to [end], exactly as the timer would have:
     * a finished session with one focus segment, waiting for its review, on the calendar like any other.
     * Refused if it overlaps time already logged, or lies in the future.
     */
    suspend fun logPastSession(taskId: String, start: Long, end: Long, goal: String, subtaskId: String? = null, source: String = SRC_USER): Session =
        command("logPastSession", source, mapOf("taskId" to taskId, "start" to start, "end" to end, "subtaskId" to subtaskId)) {
            val t = now()
            require(end > start) { "The end must be after the start" }
            require(end <= t + 60_000) { "That time has not happened yet" }
            require(end - start <= 24 * 3_600_000L) { "A session can be at most 24 hours" }
            require(goal.isNotBlank()) { "Say what you worked on" }
            val task = dao.task(taskId)?.takeIf { it.deletedAt == null } ?: error("Task not found")
            if (subtaskId != null) require(dao.subtask(subtaskId)?.taskId == taskId) { "That subtask is not part of this task" }
            dao.segmentOverlapping(start, end, t)?.let { seg ->
                val other = dao.session(seg.sessionId)?.let { dao.task(it.taskId)?.title } ?: "another session"
                val f = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
                error("This overlaps time already logged for \"$other\" (${f.format(java.util.Date(seg.startedAt))} to ${f.format(java.util.Date(seg.endedAt ?: t))}). Pick a time around it.")
            }
            val s = Session(
                taskId = task.id, habitId = task.habitId, phaseId = task.phaseId, projectId = task.projectId,
                mode = SessionMode.STOPWATCH, goal = goal.trim(), state = SessionState.ENDED, startedAt = start, endedAt = end,
                focusMs = end - start, zoneId = ZoneId.systemDefault().id, lastHeartbeat = end, subtaskId = subtaskId,
            )
            dao.upsertSession(s)
            dao.upsertSegment(Segment(sessionId = s.id, type = SegmentType.FOCUS, startedAt = start, endedAt = end, syncState = SyncState.PENDING))
            if (task.status == TaskStatus.TODO) dao.upsertTask(task.copy(status = TaskStatus.DOING, updatedAt = t))
            onSegmentsChanged?.invoke()
            s
        }

    // =================== Sessions (timer) ===================

    suspend fun startSession(taskId: String, mode: String, goal: String, focusMinutes: Int?, breakMinutes: Int?, source: String = SRC_USER,
                             subtaskId: String? = null): Session =
        command("startSession", source, mapOf("taskId" to taskId, "mode" to mode, "goal" to goal, "subtaskId" to subtaskId)) {
            require(dao.runningSession() == null) { "A session is already running" }
            val task = dao.task(taskId) ?: error("Task not found")
            if (subtaskId != null) require(dao.subtask(subtaskId)?.taskId == taskId) { "That subtask is not part of this task" }
            val t = now()
            val s = Session(
                taskId = task.id, habitId = task.habitId, phaseId = task.phaseId, projectId = task.projectId,
                mode = mode, goal = goal.trim(),
                focusMinutes = if (mode == SessionMode.POMODORO) focusMinutes else null,
                breakMinutes = if (mode == SessionMode.POMODORO) breakMinutes else null,
                state = SessionState.FOCUS, startedAt = t, zoneId = ZoneId.systemDefault().id, lastHeartbeat = t,
                subtaskId = subtaskId,
            )
            dao.upsertSession(s)
            dao.upsertSegment(Segment(sessionId = s.id, type = SegmentType.FOCUS, startedAt = t))
            if (task.status == TaskStatus.TODO) dao.upsertTask(task.copy(status = TaskStatus.DOING, updatedAt = t))
            s
        }

    /** Close the open focus segment and open a break. The reason is asked when focus resumes. */
    suspend fun startBreak(at: Long = now(), reason: BreakReason?, source: String = SRC_USER) = startBreak(at, reason?.name, source)

    suspend fun startBreak(at: Long = now(), reason: String? = null, source: String = SRC_USER) =
        command("startBreak", source, mapOf("at" to at, "reason" to reason)) {
            val s = dao.runningSession() ?: error("No running session")
            if (s.state != SessionState.FOCUS) return@command
            // A break can never begin before the focus segment it interrupts.
            val start = maxOf(at, dao.openSegment(s.id)?.startedAt ?: at)
            closeOpenSegment(s.id, start)
            dao.upsertSegment(Segment(sessionId = s.id, type = SegmentType.BREAK, startedAt = start, reasonCategory = reason))
            dao.upsertSession(recomputed(s).copy(state = SessionState.BREAK, lastHeartbeat = start, updatedAt = now()))
            onSegmentsChanged?.invoke()
        }

    suspend fun resumeFocus(reason: BreakReason, reasonText: String, source: String = SRC_USER) = resumeFocus(reason.name, reasonText, source)

    /** [reason] is a break reason key: a built-in name or a custom reason's key (see [BreakReasons]). */
    suspend fun resumeFocus(reason: String, reasonText: String, source: String = SRC_USER) =
        command("resumeFocus", source, mapOf("reason" to reason, "text" to reasonText)) {
            val s = dao.runningSession() ?: error("No running session")
            if (s.state != SessionState.BREAK) return@command
            val t = now()
            dao.openSegment(s.id)?.let {
                dao.upsertSegment(it.copy(endedAt = t, reasonCategory = reason, reasonText = reasonText.trim(), syncState = SyncState.PENDING, updatedAt = t))
            }
            dao.upsertSegment(Segment(sessionId = s.id, type = SegmentType.FOCUS, startedAt = t))
            dao.upsertSession(recomputed(s).copy(state = SessionState.FOCUS, lastHeartbeat = t, updatedAt = t))
            onSegmentsChanged?.invoke()
        }

    /** Ends the session. A break still open is closed and keeps the reason given here (if any). */
    suspend fun endSession(at: Long = now(), breakReason: BreakReason?, breakText: String = "", source: String = SRC_USER): Session? =
        endSession(at, breakReason?.name, breakText, source)

    suspend fun endSession(at: Long = now(), breakReason: String? = null, breakText: String = "", source: String = SRC_USER): Session? =
        command("endSession", source, mapOf("at" to at)) {
            val s = dao.runningSession() ?: return@command null
            val open = dao.openSegment(s.id)
            if (open != null) {
                val reason = if (open.type == SegmentType.BREAK) (breakReason ?: open.reasonCategory ?: BreakReason.OTHER.name) else null
                dao.upsertSegment(open.copy(endedAt = maxOf(at, open.startedAt), reasonCategory = reason ?: open.reasonCategory,
                    reasonText = if (open.type == SegmentType.BREAK && breakText.isNotBlank()) breakText.trim() else open.reasonText,
                    syncState = SyncState.PENDING, updatedAt = now()))
            }
            val ended = recomputed(s).copy(state = SessionState.ENDED, endedAt = at, lastHeartbeat = at, updatedAt = now())
            dao.upsertSession(ended)
            onSegmentsChanged?.invoke()
            ended
        }

    /** Throws away the running session: it ends now and goes to the recycle bin, where it can be restored. Nothing is asked. */
    suspend fun abandonSession(source: String = SRC_USER): Session? =
        command("abandonSession", source, emptyMap()) {
            val s = dao.runningSession() ?: return@command null
            val t = now()
            dao.openSegment(s.id)?.let { dao.upsertSegment(it.copy(endedAt = maxOf(t, it.startedAt), syncState = SyncState.NONE, updatedAt = t)) }
            dao.segments(s.id).forEach {
                dao.upsertSegment(it.copy(deletedAt = t, syncState = if (it.calendarEventId != null) SyncState.DELETE_PENDING else SyncState.NONE, updatedAt = t))
            }
            val gone = s.copy(state = SessionState.ENDED, endedAt = t, lastHeartbeat = t, reviewed = true, deletedAt = t, updatedAt = t)
            dao.upsertSession(gone)
            onSegmentsChanged?.invoke()
            gone
        }

    suspend fun submitReview(sessionId: String, outcome: String, focus: Int, energy: Int, satisfaction: Int, reflection: String, source: String = SRC_USER) =
        command("submitReview", source, mapOf("sessionId" to sessionId, "outcome" to outcome)) {
            val s = dao.session(sessionId) ?: error("Session not found")
            val existing = dao.review(sessionId)
            dao.upsertReview(
                Review(sessionId, outcome, focus, energy, satisfaction, reflection.trim(),
                    createdAt = existing?.createdAt ?: now(), updatedAt = now())
            )
            dao.upsertSession(s.copy(reviewed = true, updatedAt = now()))
            // Re-sync calendar descriptions so they include the review.
            dao.segments(sessionId).filter { it.syncState == SyncState.SYNCED }.forEach {
                dao.upsertSegment(it.copy(syncState = SyncState.PENDING, updatedAt = now()))
            }
            onSegmentsChanged?.invoke()
        }

    suspend fun skipReview(sessionId: String, source: String = SRC_USER) =
        command("skipReview", source, mapOf("sessionId" to sessionId)) {
            val s = dao.session(sessionId) ?: error("Session not found")
            dao.upsertSession(s.copy(reviewed = true, updatedAt = now()))
        }

    suspend fun updateSessionGoal(sessionId: String, goal: String, source: String = SRC_USER) =
        command("updateSessionGoal", source, mapOf("sessionId" to sessionId, "goal" to goal)) {
            val s = dao.session(sessionId) ?: error("Session not found")
            dao.upsertSession(s.copy(goal = goal.trim(), updatedAt = now()))
        }

    suspend fun setBreakReason(segmentId: String, reason: BreakReason, text: String, source: String = SRC_USER) = setBreakReason(segmentId, reason.name, text, source)

    suspend fun setBreakReason(segmentId: String, reason: String, text: String, source: String = SRC_USER) =
        command("setBreakReason", source, mapOf("segmentId" to segmentId, "reason" to reason)) {
            val seg = dao.segment(segmentId) ?: error("Segment not found")
            dao.upsertSegment(seg.copy(reasonCategory = reason, reasonText = text.trim(),
                syncState = if (seg.endedAt != null) SyncState.PENDING else seg.syncState, updatedAt = now()))
            onSegmentsChanged?.invoke()
        }

    /** Edit a closed segment's times. Totals are recomputed and the calendar event is updated. */
    suspend fun editSegmentTimes(segmentId: String, startedAt: Long, endedAt: Long, source: String = SRC_USER) =
        command("editSegmentTimes", source, mapOf("segmentId" to segmentId, "start" to startedAt, "end" to endedAt)) {
            require(endedAt > startedAt) { "End must be after start" }
            val seg = dao.segment(segmentId) ?: error("Segment not found")
            require(seg.endedAt != null) { "A running segment cannot be edited" }
            dao.upsertSegment(seg.copy(startedAt = startedAt, endedAt = endedAt, syncState = SyncState.PENDING, updatedAt = now()))
            val s = dao.session(seg.sessionId) ?: return@command
            val segs = dao.segments(s.id)
            dao.upsertSession(recomputed(s).copy(startedAt = segs.minOf { it.startedAt }, endedAt = if (s.state == SessionState.ENDED) segs.maxOf { it.endedAt ?: it.startedAt } else null, updatedAt = now()))
            onSegmentsChanged?.invoke()
        }

    suspend fun deleteSegment(segmentId: String, source: String = SRC_USER) =
        command("deleteSegment", source, mapOf("segmentId" to segmentId)) {
            val seg = dao.segment(segmentId) ?: error("Segment not found")
            require(seg.endedAt != null) { "A running segment cannot be deleted" }
            dao.upsertSegment(seg.copy(deletedAt = now(), syncState = if (seg.calendarEventId != null) SyncState.DELETE_PENDING else SyncState.NONE, updatedAt = now()))
            dao.session(seg.sessionId)?.let { dao.upsertSession(recomputed(it).copy(updatedAt = now())) }
            onSegmentsChanged?.invoke()
        }

    suspend fun deleteSession(sessionId: String, source: String = SRC_USER) =
        command("deleteSession", source, mapOf("sessionId" to sessionId)) {
            val s = dao.session(sessionId) ?: error("Session not found")
            require(s.state == SessionState.ENDED) { "End the session before deleting it" }
            val t = now()
            dao.segments(sessionId).forEach {
                dao.upsertSegment(it.copy(deletedAt = t, syncState = if (it.calendarEventId != null) SyncState.DELETE_PENDING else SyncState.NONE, updatedAt = t))
            }
            dao.upsertSession(s.copy(deletedAt = t, updatedAt = t))
            onSegmentsChanged?.invoke()
        }

    /**
     * Where the last sign of life of the running session is kept. Not in the database when there is somewhere else: a
     * write there every minute made every page and widget that shows sessions read all of them again, every minute.
     */
    interface Pulse { fun last(session: String): Long; fun beat(session: String, at: Long) }
    var pulse: Pulse? = null

    suspend fun heartbeat() {
        val s = dao.runningSession() ?: return
        pulse?.beat(s.id, now()) ?: dao.heartbeat(s.id, now())
    }

    /**
     * Called after a reboot or when the app starts. If the device was off for a while, the time
     * since the last heartbeat is turned into a break marked "Device was off" instead of silently
     * counting it as focus.
     */
    suspend fun recoverAfterGap(maxGapMs: Long = 5 * 60_000L) {
        val s = dao.runningSession() ?: return
        val last = maxOf(s.lastHeartbeat, pulse?.last(s.id) ?: 0L)
        val gap = now() - last
        if (gap > maxGapMs && s.state == SessionState.FOCUS) {
            startBreak(at = last, reason = BreakReason.DEVICE_OFF, source = SRC_SYSTEM)
        }
    }

    private suspend fun closeOpenSegment(sessionId: String, at: Long) {
        dao.openSegment(sessionId)?.let {
            dao.upsertSegment(it.copy(endedAt = maxOf(at, it.startedAt), syncState = SyncState.PENDING, updatedAt = now()))
        }
    }

    private suspend fun recomputed(s: Session): Session {
        val segs = dao.segments(s.id)
        val f = segs.filter { it.type == SegmentType.FOCUS && it.endedAt != null }.sumOf { it.endedAt!! - it.startedAt }
        val b = segs.filter { it.type == SegmentType.BREAK && it.endedAt != null }.sumOf { it.endedAt!! - it.startedAt }
        return s.copy(focusMs = f, breakMs = b)
    }

    // =================== Sync order ===================

    /** Which device this database belongs to, stamped on reviews made here. */
    var deviceId: String = "phone"
    /** Spaced repetition settings, supplied by the app. */
    var fsrsParams: () -> Fsrs.Params = { Fsrs.Params() }

    private val seq = java.util.concurrent.atomic.AtomicLong(-1)

    /**
     * A strictly increasing number for every change to cards, decks, notes and reviews. Another device
     * asks for "everything after N" and never misses a change, whatever its own clock says.
     */
    private suspend fun nextSeq(): Long {
        if (seq.get() < 0) seq.compareAndSet(-1, dao.maxSyncSeq() ?: 0)
        return seq.updateAndGet { max(it + 1, now() * 1000) }
    }

    private suspend fun put(n: Note) = dao.upsertNote(n.copy(syncSeq = nextSeq()))
    private suspend fun put(d: Deck) = dao.upsertDeck(d.copy(syncSeq = nextSeq()))
    private suspend fun put(c: Card) = dao.upsertCard(c.copy(syncSeq = nextSeq()))
    private suspend fun put(r: CardReview) = dao.insertCardReview(r.copy(syncSeq = nextSeq()))

    // =================== Notes ===================

    suspend fun saveNote(note: Note, source: String = SRC_USER) =
        command("saveNote", source, mapOf("id" to note.id, "title" to note.title)) {
            val existing = dao.note(note.id)
            put(note.copy(createdAt = existing?.createdAt ?: note.createdAt, updatedAt = now()))
        }

    suspend fun deleteNote(id: String, source: String = SRC_USER) =
        command("deleteNote", source, mapOf("id" to id)) {
            val n = dao.note(id) ?: error("Note not found")
            put(n.copy(deletedAt = now(), updatedAt = now()))
        }

    // =================== Flashcards ===================

    suspend fun createDeck(projectId: String, name: String, description: String = "", habitId: String? = null, taskId: String? = null, source: String = SRC_USER): Deck =
        command("createDeck", source, mapOf("projectId" to projectId, "name" to name)) {
            dao.project(projectId) ?: error("Project not found")
            val d = Deck(projectId = projectId, name = name.trim(), description = description.trim(), habitId = habitId, taskId = taskId)
            put(d); d
        }

    suspend fun updateDeck(id: String, name: String, description: String, source: String = SRC_USER) =
        command("updateDeck", source, mapOf("id" to id, "name" to name)) {
            val d = dao.deck(id) ?: error("Deck not found")
            put(d.copy(name = name.trim(), description = description.trim(), updatedAt = now()))
        }

    suspend fun deleteDeck(id: String, source: String = SRC_USER) =
        command("deleteDeck", source, mapOf("id" to id)) {
            val d = dao.deck(id) ?: error("Deck not found")
            val t = now()
            dao.cards(id).forEach { put(it.copy(deletedAt = t, updatedAt = t)) }
            put(d.copy(deletedAt = t, updatedAt = t))
        }

    /** The deck that holds a task's cards, created on first use. */
    private suspend fun taskDeck(taskId: String): Deck {
        dao.deckOfTask(taskId)?.let { return it }
        val t = dao.task(taskId) ?: error("Task not found")
        val d = Deck(projectId = t.projectId, name = t.title, habitId = t.habitId, taskId = t.id)
        put(d); return d
    }

    private suspend fun habitDeck(habitId: String): Deck {
        dao.deckOfHabit(habitId)?.let { return it }
        val h = dao.habit(habitId) ?: error("Habit not found")
        val d = Deck(projectId = h.projectId, name = h.name, habitId = h.id)
        put(d); return d
    }

    /**
     * Adds a card. Give [taskId] to file it under that task (its deck is created if needed), or a [deckId].
     * With [reverse], a second card asks the back and expects the front. Returns the cards created.
     */
    suspend fun createCard(
        deckId: String?, front: String, back: String, taskId: String? = null, noteId: String? = null,
        reverse: Boolean = false, source: String = SRC_USER, habitId: String? = null,
    ): List<Card> = command("createCard", source, mapOf("deckId" to deckId, "taskId" to taskId, "habitId" to habitId, "reverse" to reverse)) {
        require(front.isNotBlank()) { "The front of the card is empty" }
        val deck = when {
            taskId != null -> taskDeck(taskId)
            deckId != null -> dao.deck(deckId) ?: error("Deck not found")
            habitId != null -> habitDeck(habitId)
            else -> error("Give a task or a deck")
        }
        val hid = habitId ?: deck.habitId ?: taskId?.let { dao.task(it)?.habitId }
        val c = Card(deckId = deck.id, front = front.trim(), back = back.trim(), taskId = taskId ?: deck.taskId, noteId = noteId, habitId = hid)
        put(c)
        if (reverse && back.isNotBlank()) {
            val r = Card(deckId = deck.id, front = back.trim(), back = front.trim(), taskId = c.taskId, noteId = noteId, reverseOf = c.id, habitId = hid)
            put(r); listOf(c, r)
        } else listOf(c)
    }

    /** Adds the reverse of a card if it has none. */
    suspend fun addReverse(cardId: String, source: String = SRC_USER): Card =
        command("addReverse", source, mapOf("id" to cardId)) {
            val c = dao.card(cardId) ?: error("Card not found")
            require(c.reverseOf == null) { "This card is already a reverse card" }
            dao.reverseCard(c.id) ?: Card(deckId = c.deckId, front = c.back, back = c.front, taskId = c.taskId, noteId = c.noteId, reverseOf = c.id).also { put(it) }
        }

    /** Edits a card; its reverse card (if any) gets the same text, swapped. */
    suspend fun updateCard(id: String, front: String, back: String, suspended: Boolean? = null, source: String = SRC_USER) =
        command("updateCard", source, mapOf("id" to id)) {
            val c = dao.card(id) ?: error("Card not found")
            put(c.copy(front = front.trim(), back = back.trim(), suspended = suspended ?: c.suspended, updatedAt = now()))
            val mirror = if (c.reverseOf != null) dao.card(c.reverseOf) else dao.reverseCard(c.id)
            mirror?.takeIf { it.deletedAt == null }?.let { put(it.copy(front = back.trim(), back = front.trim(), updatedAt = now())) }
        }

    /** Moves a card (and its reverse) to another task. */
    suspend fun moveCard(id: String, taskId: String, source: String = SRC_USER) =
        command("moveCard", source, mapOf("id" to id, "taskId" to taskId)) {
            val deck = taskDeck(taskId)
            val c = dao.card(id) ?: error("Card not found")
            listOfNotNull(c, dao.reverseCard(c.id)).forEach { put(it.copy(deckId = deck.id, taskId = taskId, updatedAt = now())) }
        }

    /** Deletes a card; deleting a front card also deletes its reverse. */
    suspend fun deleteCard(id: String, source: String = SRC_USER) =
        command("deleteCard", source, mapOf("id" to id)) {
            val c = dao.card(id) ?: error("Card not found")
            put(c.copy(deletedAt = now(), updatedAt = now()))
            dao.reverseCard(c.id)?.let { put(it.copy(deletedAt = now(), updatedAt = now())) }
        }

    private fun Card.fsrs() = Fsrs.State(state, stability, difficulty, step, due, lastReviewedAt, reps, lapses, intervalDays)
    private fun Card.with(s: Fsrs.State, t: Long) = copy(state = s.state, stability = s.stability, difficulty = s.difficulty, step = s.step,
        due = s.due, lastReviewedAt = s.lastReview, reps = s.reps, lapses = s.lapses, intervalDays = s.intervalDays, updatedAt = t)

    /** What each answer would do to a card now, for the answer buttons. */
    fun preview(c: Card, at: Long = now()): Map<Int, Long> =
        (Fsrs.AGAIN..Fsrs.EASY).associateWith { Fsrs.review(c.fsrs(), it, at, fsrsParams(), "${c.id}:${c.reps}").due - at }

    /** Records an answer (1 again, 2 hard, 3 good, 4 easy) and reschedules the card with FSRS. */
    suspend fun reviewCard(id: String, grade: Int, durationMs: Long? = null, source: String = SRC_USER): Card =
        command("reviewCard", source, mapOf("id" to id, "grade" to grade)) {
            require(grade in 1..4) { "Grade must be 1 (again) to 4 (easy)" }
            val c = dao.card(id) ?: error("Card not found")
            val t = now()
            val s = Fsrs.review(c.fsrs(), grade, t, fsrsParams(), "${c.id}:${c.reps}")
            val next = c.with(s, t)
            put(next)
            put(CardReview(cardId = id, at = t, grade = grade, intervalBefore = c.intervalDays, intervalAfter = s.intervalDays,
                state = s.state, stability = s.stability, difficulty = s.difficulty,
                elapsedDays = c.lastReviewedAt?.let { (t - it) / 86_400_000.0 }, durationMs = durationMs, deviceId = deviceId))
            next
        }

    /** Rebuilds a card's schedule from all its answers, in time order, on whatever device they were made. */
    private suspend fun replayCard(c: Card): Card {
        val reviews = dao.reviewsOfCard(c.id)
        val s = Fsrs.replay(c.id, reviews.map { it.at to it.grade }, fsrsParams(), c.createdAt)
        return if (reviews.isEmpty()) c.copy(state = Fsrs.NEW, stability = 0.0, difficulty = 0.0, step = 0, reps = 0, lapses = 0, intervalDays = 0.0, due = c.createdAt)
        else c.with(s, max(c.updatedAt, reviews.last().at))
    }

    /** Cards reviewed with the version 2 scheduler move to FSRS by replaying their history. Returns how many. */
    suspend fun convertCardsToFsrs(): Int {
        val todo = dao.cardsToConvert()
        if (todo.isEmpty()) return 0
        db.withTransaction { todo.forEach { put(replayCard(it)) } }
        onDataChanged?.invoke("convertCards")
        return todo.size
    }

    // =================== Sync with other devices ===================

    /** Everything about cards, decks, notes and reviews changed after [since], plus tasks for context. */
    suspend fun syncPull(since: Long, limit: Int = 2000): SyncBatch = db.withTransaction {
        val cards = dao.cardsAfter(since, limit); val decks = dao.decksAfter(since, limit)
        val notes = dao.notesAfter(since, limit); val reviews = dao.reviewsAfter(since, limit)
        val pages = listOf(cards.map { it.syncSeq }, decks.map { it.syncSeq }, notes.map { it.syncSeq }, reviews.map { it.syncSeq })
        // When a page is full, stop at the lowest full-page end so nothing in between is skipped.
        val fullEnds = pages.filter { it.size >= limit }.map { it.last() }
        val full = fullEnds.isNotEmpty()
        val cursor = if (full) fullEnds.min() else (pages.flatten().maxOrNull() ?: since).coerceAtLeast(since)
        val project = dao.activeProject()
        SyncBatch(
            cursor = cursor, more = full, serverTime = now(), deviceId = deviceId,
            cards = cards.filter { it.syncSeq <= cursor }, decks = decks.filter { it.syncSeq <= cursor },
            notes = notes.filter { it.syncSeq <= cursor }, reviews = reviews.filter { it.syncSeq <= cursor },
            tasks = project?.let { p -> dao.allTasks().filter { it.projectId == p.id && it.deletedAt == null } }.orEmpty(),
            habits = project?.let { p -> dao.allHabits().filter { it.projectId == p.id && it.deletedAt == null } }.orEmpty(),
        )
    }

    /**
     * Takes changes from another device. Reviews are added once each (by id) and the affected cards are
     * rescheduled by replaying every review in time order, so answers from both devices count. Edited cards,
     * decks and notes follow "latest edit wins" by updatedAt. Safe to send the same batch twice.
     */
    suspend fun syncPush(batch: SyncBatch, source: String = SRC_SYNC): SyncResult = command("syncPush", source, mapOf("device" to batch.deviceId)) {
        var accepted = 0
        batch.decks.forEach { d -> val cur = dao.deck(d.id); if (cur == null || d.updatedAt > cur.updatedAt) { put(d); accepted++ } }
        batch.notes.forEach { n -> val cur = dao.note(n.id); if (cur == null || n.updatedAt > cur.updatedAt) { put(n); accepted++ } }
        val touched = mutableSetOf<String>()
        batch.cards.forEach { c ->
            val cur = dao.card(c.id)
            if (cur == null || c.updatedAt > cur.updatedAt) {
                // Content and deletion come from the newer copy; the schedule is always recomputed from reviews below.
                put((cur ?: c).copy(front = c.front, back = c.back, suspended = c.suspended, deletedAt = c.deletedAt, deckId = c.deckId,
                    taskId = c.taskId, noteId = c.noteId, reverseOf = c.reverseOf, updatedAt = c.updatedAt))
                touched += c.id; accepted++
            }
        }
        batch.reviews.forEach { r ->
            if (dao.cardReview(r.id) == null && dao.card(r.cardId) != null) { put(r.copy(deviceId = r.deviceId ?: batch.deviceId)); touched += r.cardId; accepted++ }
        }
        touched.forEach { id -> dao.card(id)?.let { put(replayCard(it)) } }
        SyncResult(accepted = accepted, cursor = seq.get().coerceAtLeast(0), rescheduled = touched.size)
    }

    /** What the Kindle cloud sync compares against: every deck, card and note, deleted ones included. */
    suspend fun cloudLocal(): app.focusproject.cloud.StackDoc.Local = db.withTransaction {
        val habits = dao.allHabits().associateBy { it.id }
        val phases = dao.allPhases().associateBy { it.id }
        val tasks = dao.allTasks().filter { it.deletedAt == null }.associate { t ->
            t.id to app.focusproject.cloud.StackDoc.TaskInfo(t.title, habits[t.habitId]?.name ?: "", phases[t.phaseId]?.name ?: "", t.habitId, t.phaseId)
        }
        app.focusproject.cloud.StackDoc.Local(dao.allDecks(), dao.allCards(), dao.allNotes(), dao.activeProject()?.id, tasks,
            dao.kindleAnswerIds().toSet())
    }

    /** Stores changes that came from the Kindle through the cloud, keeping the times they carry (so they are not sent back). */
    suspend fun cloudApply(decks: List<Deck>, cards: List<Card>, notes: List<Note>,
                           answers: List<app.focusproject.cloud.StackDoc.KindleAnswer> = emptyList()) =
        command("cloudApply", SRC_SYNC, mapOf("items" to (decks.size + cards.size + notes.size), "answers" to answers.size)) {
            decks.forEach { put(it) }; notes.forEach { put(it) }; cards.forEach { put(it) }
            // Answers given on the Kindle become reviews here, and each card's schedule is rebuilt by FSRS from all
            // its answers (phone and Kindle) in time order. The card is then newer, so the next write sends the
            // FSRS schedule back to the Kindle.
            val known = dao.kindleAnswerIds().toSet()
            val fresh = answers.filter { it.id !in known && dao.card(it.cardId) != null }
            fresh.forEach { a ->
                put(CardReview(id = a.id, cardId = a.cardId, at = a.at, grade = a.grade, intervalBefore = 0.0, intervalAfter = 0.0, deviceId = "kindle"))
            }
            val t = now()
            fresh.map { it.cardId }.distinct().forEach { id -> dao.card(id)?.let { replayAnswers(it, t) } }
        }

    /** Replays every answer of [c] through FSRS, fills in what each answer did, and stores the card as changed at [t]. */
    private suspend fun replayAnswers(c: Card, t: Long) {
        val reviews = dao.reviewsOfCard(c.id)
        if (reviews.isEmpty()) return
        val p = fsrsParams()
        var s = Fsrs.State(due = minOf(c.createdAt, reviews.first().at))
        reviews.forEachIndexed { i, r ->
            val before = s
            s = Fsrs.review(s, r.grade, r.at, p, "${c.id}:$i")
            if (r.deviceId == "kindle") dao.insertCardReviews(listOf(r.copy(intervalBefore = before.intervalDays, intervalAfter = s.intervalDays,
                state = s.state, stability = s.stability, difficulty = s.difficulty,
                elapsedDays = before.lastReview?.let { (r.at - it) / 86_400_000.0 })))
        }
        put(c.with(s, maxOf(t, c.updatedAt)))
    }

    // =================== Recycle bin ===================

    /** Puts back things kept in the trash box; set by the app (see data/TrashBox.kt). */
    var onRestoreOther: (suspend (TrashEntry) -> Unit)? = null

    /** Everything deleted, newest first, with who deleted it when the event log knows. */
    suspend fun trash(): List<TrashItem> = db.withTransaction {
        val events = dao.deletionEvents()
        // A delete command names the id it removed; the newest one for an id says who did it.
        val byId = HashMap<String, EventLog>()
        events.filter { it.command.startsWith("delete") }.forEach { e ->
            Regex("\"(?:id|sessionId|segmentId)\":\"([^\"]+)\"").find(e.payload)?.groupValues?.get(1)?.let { byId.putIfAbsent(it, e) }
        }
        val projects = dao.allProjects().associateBy { it.id }
        val decks = dao.allDecks().associateBy { it.id }
        val tasks = dao.allTasks().associateBy { it.id }
        fun who(id: String, deletedAt: Long, syncable: Boolean): String = byId[id]?.let { sourceName(it.source) }
            ?: if (syncable) "Kindle sync or another device" else "Not recorded"
        fun inProject(pid: String?) = projects[pid]?.name.orEmpty()
        val out = mutableListOf<TrashItem>()
        dao.deletedNotes().forEach { n ->
            out += TrashItem(TrashKind.NOTE, n.id, n.title.ifBlank { n.body.take(60).ifBlank { "Untitled note" } }, inProject(n.projectId), n.deletedAt!!, who(n.id, n.deletedAt, true))
        }
        val deletedDecks = decks.values.filter { it.deletedAt != null }
        deletedDecks.forEach { d -> out += TrashItem(TrashKind.DECK, d.id, d.name, inProject(d.projectId), d.deletedAt!!, who(d.id, d.deletedAt, true)) }
        // Cards that went with their deck, or a reverse side that went with its front, are restored with it, so they are not listed one by one.
        val cards = dao.deletedCards(); val fronts = cards.mapTo(HashSet()) { it.id }
        cards.filter { c -> (c.reverseOf == null || c.reverseOf !in fronts) && decks[c.deckId]?.let { it.deletedAt == null || it.deletedAt != c.deletedAt } != false }
            .forEach { c -> out += TrashItem(TrashKind.CARD, c.id, c.front.take(80), decks[c.deckId]?.name.orEmpty(), c.deletedAt!!, who(c.id, c.deletedAt, true)) }
        val habits = dao.allHabits().associateBy { it.id }
        habits.values.filter { it.deletedAt != null }.forEach { h -> out += TrashItem(TrashKind.HABIT, h.id, h.name, inProject(h.projectId), h.deletedAt!!, who(h.id, h.deletedAt, false)) }
        tasks.values.filter { t -> t.deletedAt != null && habits[t.habitId]?.deletedAt != t.deletedAt }
            .forEach { t -> out += TrashItem(TrashKind.TASK, t.id, t.title, habits[t.habitId]?.name.orEmpty(), t.deletedAt!!, who(t.id, t.deletedAt, false)) }
        dao.allPhases().filter { it.deletedAt != null }.forEach { ph -> out += TrashItem(TrashKind.PHASE, ph.id, ph.name, inProject(ph.projectId), ph.deletedAt!!, who(ph.id, ph.deletedAt, false)) }
        dao.deletedSessions().forEach { se ->
            out += TrashItem(TrashKind.SESSION, se.id, "Session: " + (tasks[se.taskId]?.title ?: "task"), java.text.DateFormat.getDateTimeInstance().format(java.util.Date(se.startedAt)), se.deletedAt!!, who(se.id, se.deletedAt, false))
        }
        projects.values.filter { it.deletedAt != null }.forEach { p -> out += TrashItem(TrashKind.PROJECT, p.id, p.name, "", p.deletedAt!!, who(p.id, p.deletedAt, false)) }
        dao.allKpis().filter { it.deletedAt != null }.forEach { k -> out += TrashItem(TrashKind.KPI, k.id, k.name, habits[k.habitId]?.name ?: inProject(k.projectId), k.deletedAt!!, who(k.id, k.deletedAt, false)) }
        dao.allMistakes().filter { it.deletedAt != null }.forEach { x -> out += TrashItem(TrashKind.MISTAKE, x.id, x.title, habits[x.habitId]?.name ?: inProject(x.projectId), x.deletedAt!!, who(x.id, x.deletedAt, false)) }
        dao.allSources().filter { it.deletedAt != null }.forEach { x -> out += TrashItem(TrashKind.SOURCE, x.id, x.title, inProject(x.projectId), x.deletedAt!!, who(x.id, x.deletedAt, false)) }
        dao.deletedSubtasks().filter { st -> tasks[st.taskId]?.deletedAt == null }
            .forEach { st -> out += TrashItem(TrashKind.SUBTASK, st.id, st.title, tasks[st.taskId]?.title.orEmpty(), st.deletedAt!!, who(st.id, st.deletedAt, false)) }
        dao.deletedSegments().forEach { g ->
            val mins = ((g.endedAt ?: g.startedAt) - g.startedAt) / 60_000
            out += TrashItem(TrashKind.SEGMENT, g.id, (if (g.type == SegmentType.BREAK) "Break" else "Focus") + ", $mins min",
                java.text.DateFormat.getDateTimeInstance().format(java.util.Date(g.startedAt)), g.deletedAt!!, who(g.id, g.deletedAt, false))
        }
        val life = db.life()
        life.deletedItems().filter { it.kind != LifeKind.WALLET || it.title.isNotBlank() }.forEach { i ->
            out += TrashItem(TrashKind.LIFE, i.id, if (i.kind == LifeKind.NOTE) app.focusproject.life.LifeNotes.name(i) else i.title.ifBlank { i.body.take(80).ifBlank { LifeKind.label(i.kind) } }, LifeKind.label(i.kind), i.deletedAt!!, "You")
        }
        val names = life.everyOf(LifeKind.CATEGORY).associateBy { it.id }
        life.deletedTx().forEach { x ->
            out += TrashItem(TrashKind.MONEY, x.id, app.focusproject.life.LifeLogic.money(x.amount) + (x.note.takeIf { it.isNotBlank() }?.let { ", $it" } ?: ""),
                listOfNotNull(x.kind.lowercase(), names[x.categoryId]?.title, java.time.LocalDate.ofEpochDay(x.day).toString()).joinToString(", "), x.deletedAt!!, "You")
        }
        life.allTrash().filter { it.restoredAt == null }.forEach { e -> out += TrashItem(TrashKind.OTHER, e.id, e.title, e.place, e.deletedAt, e.deletedBy) }
        out.sortedByDescending { it.deletedAt }
    }

    /** Puts a deleted item back, with whatever was deleted together with it. */
    suspend fun restoreItem(kind: TrashKind, id: String, source: String = SRC_USER) = command("restore${kind.name.lowercase().replaceFirstChar { it.uppercase() }}", source, mapOf("id" to id)) {
        val t = now()
        fun near(a: Long?, b: Long?) = a != null && b != null && kotlin.math.abs(a - b) <= 2000
        // What it is in must be there too, or it would be back and nowhere to be found.
        suspend fun around(projectId: String?, phaseId: String? = null, habitId: String? = null) {
            projectId?.let { dao.project(it) }?.takeIf { it.deletedAt != null }?.let { dao.upsertProject(it.copy(deletedAt = null, updatedAt = t)) }
            phaseId?.let { dao.phase(it) }?.takeIf { it.deletedAt != null }?.let { dao.upsertPhase(it.copy(deletedAt = null, updatedAt = t)) }
            habitId?.let { dao.habit(it) }?.takeIf { it.deletedAt != null }?.let { dao.upsertHabit(it.copy(deletedAt = null, updatedAt = t)) }
        }
        when (kind) {
            TrashKind.NOTE -> dao.note(id)?.let { put(it.copy(deletedAt = null, updatedAt = t)) }
            TrashKind.CARD -> dao.card(id)?.let { c ->
                put(c.copy(deletedAt = null, updatedAt = t))
                dao.deletedReversesOf(c.id).filter { near(it.deletedAt, c.deletedAt) }.forEach { put(it.copy(deletedAt = null, updatedAt = t)) }
                dao.deck(c.deckId)?.let { d -> if (d.deletedAt != null) put(d.copy(deletedAt = null, updatedAt = t)); around(d.projectId) }
            }
            TrashKind.DECK -> dao.deck(id)?.let { d ->
                dao.deletedCardsOf(id).filter { near(it.deletedAt, d.deletedAt) }.forEach { put(it.copy(deletedAt = null, updatedAt = t)) }
                put(d.copy(deletedAt = null, updatedAt = t)); around(d.projectId)
            }
            TrashKind.TASK -> dao.task(id)?.let { tk ->
                around(tk.projectId, tk.phaseId, tk.habitId)
                dao.upsertTask(tk.copy(deletedAt = null, updatedAt = t))
            }
            TrashKind.HABIT -> dao.habit(id)?.let { h ->
                dao.deletedTasksOf(id).filter { near(it.deletedAt, h.deletedAt) }.forEach { dao.upsertTask(it.copy(deletedAt = null, updatedAt = t)) }
                dao.upsertHabit(h.copy(deletedAt = null, updatedAt = t)); around(h.projectId, h.phaseId)
            }
            TrashKind.PHASE -> dao.phase(id)?.let { dao.upsertPhase(it.copy(deletedAt = null, updatedAt = t)); around(it.projectId) }
            TrashKind.SESSION -> dao.session(id)?.let { se ->
                dao.deletedSegmentsOf(id).filter { near(it.deletedAt, se.deletedAt) }.forEach { dao.upsertSegment(it.copy(deletedAt = null, syncState = SyncState.PENDING, updatedAt = t)) }
                dao.upsertSession(se.copy(deletedAt = null, updatedAt = t))
                onSegmentsChanged?.invoke()
            }
            TrashKind.PROJECT -> dao.project(id)?.let { dao.upsertProject(it.copy(deletedAt = null, updatedAt = t)) }
            TrashKind.KPI -> dao.kpi(id)?.let { dao.upsertKpi(it.copy(deletedAt = null, updatedAt = t)) }
            TrashKind.SOURCE -> dao.source(id)?.let { dao.upsertSource(it.copy(deletedAt = null, updatedAt = t)) }
            TrashKind.MISTAKE -> dao.mistake(id)?.let { dao.upsertMistake(it.copy(deletedAt = null, updatedAt = t)) }
            TrashKind.SUBTASK -> dao.subtask(id)?.let { dao.upsertSubtask(it.copy(deletedAt = null, updatedAt = t)) }
            TrashKind.SEGMENT -> dao.segment(id)?.let { g ->
                dao.upsertSegment(g.copy(deletedAt = null, syncState = SyncState.PENDING, updatedAt = t))
                dao.session(g.sessionId)?.let { dao.upsertSession(recomputed(it).copy(updatedAt = t)) }
                onSegmentsChanged?.invoke()
            }
            TrashKind.LIFE -> db.life().item(id)?.let { i ->
                db.life().put(i.copy(deletedAt = null, updatedAt = t))
                // A notebook comes back with the notes that went with it, and a note with the notebook it is in.
                if (i.kind == LifeKind.NOTEBOOK) db.life().deletedItems().filter { it.kind == LifeKind.NOTE && it.ref == id && near(it.deletedAt, i.deletedAt) }.map { it.copy(deletedAt = null, updatedAt = t) }.let { if (it.isNotEmpty()) db.life().insertItems(it) }
                if (i.kind == LifeKind.NOTE) i.ref?.let { db.life().item(it) }?.takeIf { it.deletedAt != null }?.let { db.life().put(it.copy(deletedAt = null, updatedAt = t)) }
            }
            TrashKind.MONEY -> db.life().tx(id)?.let { db.life().putTx(it.copy(deletedAt = null, updatedAt = t)) }
            TrashKind.OTHER -> db.life().trashEntry(id)?.let { e ->
                (onRestoreOther ?: error("This cannot be put back here")).invoke(e)
                db.life().putTrash(e.copy(restoredAt = t))
            }
        }
        Unit
    }

    private fun sourceName(source: String) = when (source) {
        SRC_USER -> "You"
        SRC_AI -> "An AI assistant (local API)"
        SRC_SYNC -> "Sync"
        SRC_SYSTEM -> "The app"
        else -> source
    }

    // =================== Restore ===================

    suspend fun replaceAll(snapshot: Snapshot) {
        db.withTransaction {
            dao.clearMistakeNotes(); dao.clearMistakes(); dao.clearSourceLinks(); dao.clearSources(); dao.clearAiSchedules(); dao.clearKpiEntries(); dao.clearKpis(); dao.clearSubtasks(); dao.clearRewards(); dao.clearCardReviews(); dao.clearCards(); dao.clearDecks(); dao.clearDependencies()
            dao.clearEvents(); dao.clearReviews(); dao.clearSegments(); dao.clearSessions(); dao.clearNotes()
            dao.clearTasks(); dao.clearHabits(); dao.clearPhases(); dao.clearProjects()
            dao.insertProjects(snapshot.projects); dao.insertPhases(snapshot.phases); dao.insertHabits(snapshot.habits)
            dao.insertTasks(snapshot.tasks); dao.insertSessions(snapshot.sessions); dao.insertSegments(snapshot.segments)
            dao.insertReviews(snapshot.reviews); dao.insertNotes(snapshot.notes); dao.insertEvents(snapshot.events)
            dao.insertDependencies(snapshot.dependencies); dao.insertDecks(snapshot.decks)
            dao.insertCards(snapshot.cards); dao.insertCardReviews(snapshot.cardReviews); dao.insertRewards(snapshot.rewards)
            dao.insertSubtasks(snapshot.subtasks)
            dao.insertKpis(snapshot.kpis); dao.insertKpiEntries(snapshot.kpiEntries)
            dao.insertMistakes(snapshot.mistakes); dao.insertMistakeNotes(snapshot.mistakeNotes)
            dao.insertSources(snapshot.sources); dao.insertSourceLinks(snapshot.sourceLinks); dao.insertAiSchedules(snapshot.aiSchedules)
            // Backups from before Life have no Life rows: keep what is on the phone rather than wipe it.
            if (snapshot.schemaVersion >= 9) { db.life().clearItems(); db.life().clearTx(); db.life().insertItems(snapshot.lifeItems); db.life().insertTxs(snapshot.moneyTx) }
            if (snapshot.schemaVersion >= 10) { db.life().clearTrashTable(); db.life().insertTrash(snapshot.trashBox) }
            dao.log(EventLog(source = SRC_SYSTEM, command = "restore", payload = "{\"exportedAt\":\"${snapshot.exportedAt}\"}"))
        }
        onDataChanged?.invoke("restore")
    }

    suspend fun snapshot(appVersion: String): Snapshot = db.withTransaction {
        Snapshot(
            schemaVersion = Snapshot.SCHEMA_VERSION, appVersion = appVersion, exportedAt = now(),
            projects = dao.allProjects(), phases = dao.allPhases(), habits = dao.allHabits(), tasks = dao.allTasks(),
            sessions = dao.allSessions(), segments = dao.allSegments(), reviews = dao.allReviews(), notes = dao.allNotes(),
            events = dao.allEvents(),
            dependencies = dao.allDependencies(), decks = dao.allDecks(), cards = dao.allCards(), cardReviews = dao.allCardReviews(), rewards = dao.allRewards(),
            subtasks = dao.allSubtasks(),
            kpis = dao.allKpis(), kpiEntries = dao.allKpiEntries(),
            mistakes = dao.allMistakes(), mistakeNotes = dao.allMistakeNotes(),
            sources = dao.allSources(), sourceLinks = dao.allSourceLinks(), aiSchedules = dao.aiSchedules(),
            lifeItems = db.life().allItems(), moneyTx = db.life().allTx(), trashBox = db.life().allTrash(),
        )
    }

    companion object {
        const val SRC_USER = "user"
        const val SRC_AI = "ai"
        const val SRC_SYSTEM = "system"
        const val SRC_SYNC = "sync"
        const val REVIEW_HABIT_NAME = "Reviewing flashcards"
        fun reviewHabitId(projectId: String) = "review-habit:$projectId"
        /** The task id of flashcard study sessions: not a real task, it stands for the habit itself. */
        fun reviewTaskId(habitId: String) = "review:$habitId"
        fun isReviewHabit(habitId: String) = habitId.startsWith("review-habit:")
        fun isReviewTask(taskId: String) = taskId.startsWith("review:")
        val json = Json { ignoreUnknownKeys = true; prettyPrint = false; encodeDefaults = true }
    }
}

@kotlinx.serialization.Serializable
data class Snapshot(
    val schemaVersion: Int,
    val appVersion: String,
    val exportedAt: Long,
    val projects: List<Project>,
    val phases: List<Phase>,
    val habits: List<Habit>,
    val tasks: List<TaskItem>,
    val sessions: List<Session>,
    val segments: List<Segment>,
    val reviews: List<Review>,
    val notes: List<Note>,
    val events: List<EventLog> = emptyList(),
    // Version 2. Defaults keep version 1 backups restorable.
    val dependencies: List<TaskDependency> = emptyList(),
    val decks: List<Deck> = emptyList(),
    val cards: List<Card> = emptyList(),
    val cardReviews: List<CardReview> = emptyList(),
    // Version 4.
    val rewards: List<Reward> = emptyList(),
    // Version 5 (database 6).
    val subtasks: List<Subtask> = emptyList(),
    // Version 6 (database 9).
    val kpis: List<Kpi> = emptyList(),
    val kpiEntries: List<KpiEntry> = emptyList(),
    // Version 7 (database 11). Source files themselves stay on the phone; the records are backed up.
    val sources: List<Source> = emptyList(),
    val sourceLinks: List<SourceLink> = emptyList(),
    val aiSchedules: List<AiSchedule> = emptyList(),
    // Version 8 (database 12).
    val mistakes: List<Mistake> = emptyList(),
    val mistakeNotes: List<MistakeNote> = emptyList(),
    // Version 9 (database 15): the Life project.
    val lifeItems: List<LifeItem> = emptyList(),
    val moneyTx: List<MoneyTx> = emptyList(),
    // Version 10 (database 17): deleted things that have no table of their own.
    val trashBox: List<TrashEntry> = emptyList(),
) {
    companion object { const val SCHEMA_VERSION = 10 }
}

/** Changes exchanged with another device, such as the Kindle companion. See docs/SYNC.md. */
@kotlinx.serialization.Serializable
data class SyncBatch(
    /** Pass back as `since` next time. */
    val cursor: Long = 0,
    /** True when more changes are waiting: pull again with the new cursor. */
    val more: Boolean = false,
    val serverTime: Long = 0,
    val deviceId: String = "",
    val cards: List<Card> = emptyList(),
    val decks: List<Deck> = emptyList(),
    val notes: List<Note> = emptyList(),
    val reviews: List<CardReview> = emptyList(),
    val tasks: List<TaskItem> = emptyList(),
    val habits: List<Habit> = emptyList(),
)

@kotlinx.serialization.Serializable
data class SyncResult(val accepted: Int, val cursor: Long, val rescheduled: Int)

enum class TrashKind(val label: String) { NOTE("Note"), CARD("Flashcard"), DECK("Deck"), TASK("Task"), HABIT("Habit"), PHASE("Phase"), SESSION("Session"), PROJECT("Project"), KPI("KPI"), SOURCE("Source"), MISTAKE("Mistake"),
    SUBTASK("Subtask"), SEGMENT("Part of a session"), LIFE("Life"), MONEY("Transaction"), OTHER("Other") }

/** One deleted thing in the recycle bin. [deletedBy] says who removed it, from the event log. */
data class TrashItem(val kind: TrashKind, val id: String, val title: String, val where: String, val deletedAt: Long, val deletedBy: String)
