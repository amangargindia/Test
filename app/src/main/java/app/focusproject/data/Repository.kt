package app.focusproject.data

import androidx.room.withTransaction
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.time.ZoneId

/**
 * The command layer ("Action API"). The UI never writes to the database directly:
 * every change goes through one of these functions, runs in a transaction and is written
 * to the event log with its source. An AI assistant can later call the same functions.
 */
class Repository(private val db: AppDatabase) {
    val dao = db.dao()

    /** Called after every successful write. Used to schedule backups and calendar sync. */
    var onDataChanged: (() -> Unit)? = null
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
        onDataChanged?.invoke()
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
        }

    suspend fun deleteProject(id: String, source: String = SRC_USER) =
        command("deleteProject", source, mapOf("id" to id)) {
            val p = dao.project(id) ?: error("Project not found")
            dao.upsertProject(p.copy(deletedAt = now(), status = ProjectStatus.INACTIVE, updatedAt = now()))
        }

    // =================== Phases ===================

    suspend fun createPhase(projectId: String, name: String, goal: String, copyHabitsFromPhaseId: String?, select: Boolean, source: String = SRC_USER): Phase =
        command("createPhase", source, mapOf("projectId" to projectId, "name" to name, "copyFrom" to copyHabitsFromPhaseId)) {
            val order = dao.phases(projectId).size
            val phase = Phase(projectId = projectId, name = name.trim(), goal = goal.trim(), sortOrder = order)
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
        if (ph.status == PhaseStatus.PLANNED) dao.upsertPhase(ph.copy(status = PhaseStatus.ACTIVE, startedAt = now(), updatedAt = now()))
        dao.upsertProject(p.copy(selectedPhaseId = phaseId, updatedAt = now()))
    }

    suspend fun updatePhase(id: String, name: String, goal: String, source: String = SRC_USER) =
        command("updatePhase", source, mapOf("id" to id, "name" to name)) {
            val ph = dao.phase(id) ?: error("Phase not found")
            dao.upsertPhase(ph.copy(name = name.trim(), goal = goal.trim(), updatedAt = now()))
        }

    suspend fun setPhaseStatus(id: String, status: String, source: String = SRC_USER) =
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

    suspend fun createTask(habitId: String, title: String, notes: String, estimateMinutes: Int?, source: String = SRC_USER): TaskItem =
        command("createTask", source, mapOf("habitId" to habitId, "title" to title)) {
            val h = dao.habit(habitId) ?: error("A task must belong to a habit")
            val t = TaskItem(
                habitId = habitId, phaseId = h.phaseId, projectId = h.projectId, title = title.trim(),
                notes = notes.trim(), estimateMinutes = estimateMinutes, sortOrder = dao.tasksOfHabit(habitId).size,
            )
            dao.upsertTask(t)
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

    suspend fun setTaskStatus(id: String, status: String, source: String = SRC_USER) =
        command("setTaskStatus", source, mapOf("id" to id, "status" to status)) {
            val t = dao.task(id) ?: error("Task not found")
            dao.upsertTask(t.copy(status = status, completedAt = if (status == TaskStatus.DONE) now() else null, updatedAt = now()))
        }

    suspend fun deleteTask(id: String, source: String = SRC_USER) =
        command("deleteTask", source, mapOf("id" to id)) {
            val t = dao.task(id) ?: error("Task not found")
            dao.upsertTask(t.copy(deletedAt = now(), updatedAt = now()))
        }

    // =================== Sessions (timer) ===================

    suspend fun startSession(taskId: String, mode: String, goal: String, focusMinutes: Int?, breakMinutes: Int?, source: String = SRC_USER): Session =
        command("startSession", source, mapOf("taskId" to taskId, "mode" to mode, "goal" to goal)) {
            require(dao.runningSession() == null) { "A session is already running" }
            val task = dao.task(taskId) ?: error("Task not found")
            val t = now()
            val s = Session(
                taskId = task.id, habitId = task.habitId, phaseId = task.phaseId, projectId = task.projectId,
                mode = mode, goal = goal.trim(),
                focusMinutes = if (mode == SessionMode.POMODORO) focusMinutes else null,
                breakMinutes = if (mode == SessionMode.POMODORO) breakMinutes else null,
                state = SessionState.FOCUS, startedAt = t, zoneId = ZoneId.systemDefault().id, lastHeartbeat = t,
            )
            dao.upsertSession(s)
            dao.upsertSegment(Segment(sessionId = s.id, type = SegmentType.FOCUS, startedAt = t))
            if (task.status == TaskStatus.TODO) dao.upsertTask(task.copy(status = TaskStatus.DOING, updatedAt = t))
            s
        }

    /** Close the open focus segment and open a break. The reason is asked when focus resumes. */
    suspend fun startBreak(at: Long = now(), reason: BreakReason? = null, source: String = SRC_USER) =
        command("startBreak", source, mapOf("at" to at, "reason" to reason?.name)) {
            val s = dao.runningSession() ?: error("No running session")
            if (s.state != SessionState.FOCUS) return@command
            // A break can never begin before the focus segment it interrupts.
            val start = maxOf(at, dao.openSegment(s.id)?.startedAt ?: at)
            closeOpenSegment(s.id, start)
            dao.upsertSegment(Segment(sessionId = s.id, type = SegmentType.BREAK, startedAt = start, reasonCategory = reason?.name))
            dao.upsertSession(recomputed(s).copy(state = SessionState.BREAK, lastHeartbeat = start, updatedAt = now()))
            onSegmentsChanged?.invoke()
        }

    suspend fun resumeFocus(reason: BreakReason, reasonText: String, source: String = SRC_USER) =
        command("resumeFocus", source, mapOf("reason" to reason.name, "text" to reasonText)) {
            val s = dao.runningSession() ?: error("No running session")
            if (s.state != SessionState.BREAK) return@command
            val t = now()
            dao.openSegment(s.id)?.let {
                dao.upsertSegment(it.copy(endedAt = t, reasonCategory = reason.name, reasonText = reasonText.trim(), syncState = SyncState.PENDING, updatedAt = t))
            }
            dao.upsertSegment(Segment(sessionId = s.id, type = SegmentType.FOCUS, startedAt = t))
            dao.upsertSession(recomputed(s).copy(state = SessionState.FOCUS, lastHeartbeat = t, updatedAt = t))
            onSegmentsChanged?.invoke()
        }

    /** Ends the session. A break still open is closed and keeps the reason given here (if any). */
    suspend fun endSession(at: Long = now(), breakReason: BreakReason? = null, breakText: String = "", source: String = SRC_USER): Session? =
        command("endSession", source, mapOf("at" to at)) {
            val s = dao.runningSession() ?: return@command null
            val open = dao.openSegment(s.id)
            if (open != null) {
                val reason = if (open.type == SegmentType.BREAK) (breakReason?.name ?: open.reasonCategory ?: BreakReason.OTHER.name) else null
                dao.upsertSegment(open.copy(endedAt = maxOf(at, open.startedAt), reasonCategory = reason ?: open.reasonCategory,
                    reasonText = if (open.type == SegmentType.BREAK && breakText.isNotBlank()) breakText.trim() else open.reasonText,
                    syncState = SyncState.PENDING, updatedAt = now()))
            }
            val ended = recomputed(s).copy(state = SessionState.ENDED, endedAt = at, lastHeartbeat = at, updatedAt = now())
            dao.upsertSession(ended)
            onSegmentsChanged?.invoke()
            ended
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

    suspend fun setBreakReason(segmentId: String, reason: BreakReason, text: String, source: String = SRC_USER) =
        command("setBreakReason", source, mapOf("segmentId" to segmentId, "reason" to reason.name)) {
            val seg = dao.segment(segmentId) ?: error("Segment not found")
            dao.upsertSegment(seg.copy(reasonCategory = reason.name, reasonText = text.trim(),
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

    suspend fun heartbeat() {
        dao.runningSession()?.let { dao.heartbeat(it.id, now()) }
    }

    /**
     * Called after a reboot or when the app starts. If the device was off for a while, the time
     * since the last heartbeat is turned into a break marked "Device was off" instead of silently
     * counting it as focus.
     */
    suspend fun recoverAfterGap(maxGapMs: Long = 5 * 60_000L) {
        val s = dao.runningSession() ?: return
        val gap = now() - s.lastHeartbeat
        if (gap > maxGapMs && s.state == SessionState.FOCUS) {
            startBreak(at = s.lastHeartbeat, reason = BreakReason.DEVICE_OFF, source = SRC_SYSTEM)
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

    // =================== Notes ===================

    suspend fun saveNote(note: Note, source: String = SRC_USER) =
        command("saveNote", source, mapOf("id" to note.id, "title" to note.title)) {
            val existing = dao.note(note.id)
            dao.upsertNote(note.copy(createdAt = existing?.createdAt ?: note.createdAt, updatedAt = now()))
        }

    suspend fun deleteNote(id: String, source: String = SRC_USER) =
        command("deleteNote", source, mapOf("id" to id)) {
            val n = dao.note(id) ?: error("Note not found")
            dao.upsertNote(n.copy(deletedAt = now(), updatedAt = now()))
        }

    suspend fun purgeTrash() {
        val before = now() - 30L * 24 * 3600 * 1000
        dao.purgeNotes(before)
        dao.purgeTasks(before)
    }

    // =================== Restore ===================

    suspend fun replaceAll(snapshot: Snapshot) {
        db.withTransaction {
            dao.clearEvents(); dao.clearReviews(); dao.clearSegments(); dao.clearSessions(); dao.clearNotes()
            dao.clearTasks(); dao.clearHabits(); dao.clearPhases(); dao.clearProjects()
            dao.insertProjects(snapshot.projects); dao.insertPhases(snapshot.phases); dao.insertHabits(snapshot.habits)
            dao.insertTasks(snapshot.tasks); dao.insertSessions(snapshot.sessions); dao.insertSegments(snapshot.segments)
            dao.insertReviews(snapshot.reviews); dao.insertNotes(snapshot.notes); dao.insertEvents(snapshot.events)
            dao.log(EventLog(source = SRC_SYSTEM, command = "restore", payload = "{\"exportedAt\":\"${snapshot.exportedAt}\"}"))
        }
        onDataChanged?.invoke()
    }

    suspend fun snapshot(appVersion: String): Snapshot = db.withTransaction {
        Snapshot(
            schemaVersion = Snapshot.SCHEMA_VERSION, appVersion = appVersion, exportedAt = now(),
            projects = dao.allProjects(), phases = dao.allPhases(), habits = dao.allHabits(), tasks = dao.allTasks(),
            sessions = dao.allSessions(), segments = dao.allSegments(), reviews = dao.allReviews(), notes = dao.allNotes(),
            events = dao.allEvents(),
        )
    }

    companion object {
        const val SRC_USER = "user"
        const val SRC_AI = "ai"
        const val SRC_SYSTEM = "system"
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
) {
    companion object { const val SCHEMA_VERSION = 1 }
}
