package app.focusproject.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface FocusDao {
    // ---------- projects ----------
    @Query("SELECT * FROM projects WHERE deletedAt IS NULL ORDER BY status = 'ACTIVE' DESC, createdAt DESC")
    fun observeProjects(): Flow<List<Project>>

    @Query("SELECT * FROM projects WHERE status = 'ACTIVE' AND deletedAt IS NULL LIMIT 1")
    fun observeActiveProject(): Flow<Project?>

    @Query("SELECT * FROM projects WHERE status = 'ACTIVE' AND deletedAt IS NULL LIMIT 1")
    suspend fun activeProject(): Project?

    @Query("SELECT * FROM projects WHERE id = :id")
    suspend fun project(id: String): Project?

    @Query("SELECT * FROM projects WHERE id = :id")
    fun observeProject(id: String): Flow<Project?>

    @Upsert suspend fun upsertProject(p: Project)

    @Query("UPDATE projects SET status = 'INACTIVE', updatedAt = :now WHERE status = 'ACTIVE'")
    suspend fun deactivateAllProjects(now: Long)

    // ---------- phases ----------
    @Query("SELECT * FROM phases WHERE projectId = :projectId AND deletedAt IS NULL ORDER BY sortOrder, createdAt")
    fun observePhases(projectId: String): Flow<List<Phase>>

    @Query("SELECT * FROM phases WHERE projectId = :projectId AND deletedAt IS NULL ORDER BY sortOrder, createdAt")
    suspend fun phases(projectId: String): List<Phase>

    @Query("SELECT * FROM phases WHERE id = :id")
    suspend fun phase(id: String): Phase?

    @Upsert suspend fun upsertPhase(p: Phase)

    // ---------- habits ----------
    @Query("SELECT * FROM habits WHERE phaseId = :phaseId AND deletedAt IS NULL ORDER BY sortOrder, createdAt")
    fun observeHabits(phaseId: String): Flow<List<Habit>>

    @Query("SELECT * FROM habits WHERE phaseId = :phaseId AND deletedAt IS NULL ORDER BY sortOrder, createdAt")
    suspend fun habits(phaseId: String): List<Habit>

    @Query("SELECT * FROM habits WHERE projectId = :projectId")
    fun observeAllHabitsOfProject(projectId: String): Flow<List<Habit>>

    @Query("SELECT * FROM habits")
    fun observeAllHabits(): Flow<List<Habit>>

    @Query("SELECT * FROM habits WHERE id = :id")
    suspend fun habit(id: String): Habit?

    @Upsert suspend fun upsertHabit(h: Habit)

    // ---------- tasks ----------
    @Query("SELECT * FROM tasks WHERE phaseId = :phaseId AND deletedAt IS NULL ORDER BY status = 'DONE', sortOrder, createdAt")
    fun observeTasksOfPhase(phaseId: String): Flow<List<TaskItem>>

    @Query("SELECT * FROM tasks WHERE habitId = :habitId AND deletedAt IS NULL ORDER BY sortOrder, createdAt")
    suspend fun tasksOfHabit(habitId: String): List<TaskItem>

    @Query("SELECT * FROM tasks")
    fun observeAllTasks(): Flow<List<TaskItem>>

    @Query("SELECT * FROM tasks WHERE projectId = :projectId")
    suspend fun allTasksOfProject(projectId: String): List<TaskItem>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun task(id: String): TaskItem?

    @Upsert suspend fun upsertTask(t: TaskItem)

    // ---------- sessions ----------
    @Query("SELECT * FROM sessions WHERE state != 'ENDED' AND deletedAt IS NULL LIMIT 1")
    fun observeRunningSession(): Flow<Session?>

    @Query("SELECT * FROM sessions WHERE state != 'ENDED' AND deletedAt IS NULL LIMIT 1")
    suspend fun runningSession(): Session?

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun session(id: String): Session?

    @Query("SELECT * FROM sessions WHERE id = :id")
    fun observeSession(id: String): Flow<Session?>

    @Query("SELECT * FROM sessions WHERE state = 'ENDED' AND reviewed = 0 AND deletedAt IS NULL ORDER BY endedAt DESC LIMIT 1")
    fun observeUnreviewedSession(): Flow<Session?>

    @Query("SELECT * FROM sessions WHERE deletedAt IS NULL ORDER BY startedAt DESC")
    fun observeSessions(): Flow<List<Session>>

    @Query("SELECT * FROM sessions WHERE projectId = :projectId AND deletedAt IS NULL ORDER BY startedAt")
    suspend fun sessionsOfProject(projectId: String): List<Session>

    @Upsert suspend fun upsertSession(s: Session)

    @Query("UPDATE sessions SET lastHeartbeat = :now WHERE id = :id")
    suspend fun heartbeat(id: String, now: Long)

    // ---------- segments ----------
    @Query("SELECT * FROM segments WHERE sessionId = :sessionId AND deletedAt IS NULL ORDER BY startedAt")
    suspend fun segments(sessionId: String): List<Segment>

    @Query("SELECT * FROM segments WHERE sessionId = :sessionId AND deletedAt IS NULL ORDER BY startedAt")
    fun observeSegments(sessionId: String): Flow<List<Segment>>

    @Query("SELECT * FROM segments WHERE sessionId = :sessionId AND endedAt IS NULL AND deletedAt IS NULL LIMIT 1")
    suspend fun openSegment(sessionId: String): Segment?

    @Query("SELECT * FROM segments WHERE id = :id")
    suspend fun segment(id: String): Segment?

    @Upsert suspend fun upsertSegment(s: Segment)

    @Query("SELECT * FROM segments WHERE syncState IN ('PENDING','DELETE_PENDING') AND endedAt IS NOT NULL")
    suspend fun segmentsToSync(): List<Segment>

    @Query(
        """SELECT seg.id AS id, seg.sessionId AS sessionId, seg.type AS type, seg.startedAt AS startedAt,
           seg.endedAt AS endedAt, seg.reasonCategory AS reasonCategory, s.taskId AS taskId, s.habitId AS habitId,
           s.phaseId AS phaseId, s.projectId AS projectId
           FROM segments seg JOIN sessions s ON s.id = seg.sessionId
           WHERE seg.deletedAt IS NULL AND s.deletedAt IS NULL
             AND seg.startedAt < :to AND (seg.endedAt IS NULL OR seg.endedAt > :from)
           ORDER BY seg.startedAt"""
    )
    fun observeSegmentRows(from: Long, to: Long): Flow<List<SegmentRow>>

    // ---------- reviews ----------
    @Query("SELECT * FROM reviews WHERE sessionId = :sessionId")
    suspend fun review(sessionId: String): Review?

    @Query("SELECT * FROM reviews WHERE sessionId = :sessionId")
    fun observeReview(sessionId: String): Flow<Review?>

    @Query("SELECT * FROM reviews")
    fun observeReviews(): Flow<List<Review>>

    @Upsert suspend fun upsertReview(r: Review)

    // ---------- notes ----------
    @Query("SELECT * FROM notes WHERE projectId = :projectId AND deletedAt IS NULL ORDER BY pinned DESC, updatedAt DESC")
    fun observeNotes(projectId: String): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun note(id: String): Note?

    @Upsert suspend fun upsertNote(n: Note)

    // ---------- event log ----------
    @Insert suspend fun log(e: EventLog)

    // ---------- backup and restore (raw table access) ----------
    @Query("SELECT * FROM projects") suspend fun allProjects(): List<Project>
    @Query("SELECT * FROM phases") suspend fun allPhases(): List<Phase>
    @Query("SELECT * FROM habits") suspend fun allHabits(): List<Habit>
    @Query("SELECT * FROM tasks") suspend fun allTasks(): List<TaskItem>
    @Query("SELECT * FROM sessions") suspend fun allSessions(): List<Session>
    @Query("SELECT * FROM segments") suspend fun allSegments(): List<Segment>
    @Query("SELECT * FROM reviews") suspend fun allReviews(): List<Review>
    @Query("SELECT * FROM notes") suspend fun allNotes(): List<Note>
    @Query("SELECT * FROM event_log ORDER BY id") suspend fun allEvents(): List<EventLog>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertProjects(x: List<Project>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertPhases(x: List<Phase>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertHabits(x: List<Habit>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertTasks(x: List<TaskItem>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertSessions(x: List<Session>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertSegments(x: List<Segment>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertReviews(x: List<Review>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertNotes(x: List<Note>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertEvents(x: List<EventLog>)

    @Query("DELETE FROM projects") suspend fun clearProjects()
    @Query("DELETE FROM phases") suspend fun clearPhases()
    @Query("DELETE FROM habits") suspend fun clearHabits()
    @Query("DELETE FROM tasks") suspend fun clearTasks()
    @Query("DELETE FROM sessions") suspend fun clearSessions()
    @Query("DELETE FROM segments") suspend fun clearSegments()
    @Query("DELETE FROM reviews") suspend fun clearReviews()
    @Query("DELETE FROM notes") suspend fun clearNotes()
    @Query("DELETE FROM event_log") suspend fun clearEvents()

    // ---------- trash purge (30 days) ----------
    @Query("DELETE FROM notes WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun purgeNotes(before: Long)
    @Query("DELETE FROM tasks WHERE deletedAt IS NOT NULL AND deletedAt < :before AND id NOT IN (SELECT taskId FROM sessions)") suspend fun purgeTasks(before: Long)
}
