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

    @Query("SELECT * FROM notes WHERE taskId = :taskId AND deletedAt IS NULL ORDER BY pinned DESC, updatedAt DESC")
    fun observeNotesOfTask(taskId: String): Flow<List<Note>>

    // Notes on the habit itself and on any of its tasks (also notes written before a note kept its habit).
    @Query("SELECT * FROM notes WHERE deletedAt IS NULL AND (habitId = :habitId OR taskId IN (SELECT id FROM tasks WHERE habitId = :habitId)) ORDER BY taskId IS NOT NULL, pinned DESC, updatedAt DESC")
    fun observeNotesOfHabit(habitId: String): Flow<List<Note>>

    @Query("SELECT * FROM cards WHERE deletedAt IS NULL AND reverseOf IS NULL AND (habitId = :habitId OR taskId IN (SELECT id FROM tasks WHERE habitId = :habitId)) ORDER BY taskId IS NOT NULL, createdAt")
    fun observeCardsOfHabit(habitId: String): Flow<List<Card>>

    @Query("SELECT * FROM decks WHERE habitId = :habitId AND taskId IS NULL AND deletedAt IS NULL LIMIT 1")
    suspend fun deckOfHabit(habitId: String): Deck?

    @Query("SELECT * FROM notes WHERE deletedAt IS NULL ORDER BY pinned DESC, updatedAt DESC")
    fun observeAllNotes(): Flow<List<Note>>

    @Query("""SELECT * FROM notes WHERE deletedAt IS NULL AND (title LIKE '%' || :q || '%' OR body LIKE '%' || :q || '%')
              ORDER BY pinned DESC, updatedAt DESC""")
    suspend fun searchNotes(q: String): List<Note>

    @Query("SELECT * FROM notes WHERE deletedAt IS NULL AND title = :title COLLATE NOCASE LIMIT 1")
    suspend fun noteByTitle(title: String): Note?

    @Query("SELECT taskId, COUNT(*) AS n FROM notes WHERE deletedAt IS NULL AND taskId IS NOT NULL GROUP BY taskId")
    fun observeNoteCounts(): Flow<List<NoteCount>>

    // ---------- time per task ----------
    @Query("SELECT taskId, SUM(focusMs) AS focusMs, COUNT(*) AS sessions FROM sessions WHERE deletedAt IS NULL GROUP BY taskId")
    fun observeTaskTimes(): Flow<List<TaskTime>>

    @Query("SELECT taskId, SUM(focusMs) AS focusMs, COUNT(*) AS sessions FROM sessions WHERE deletedAt IS NULL GROUP BY taskId")
    suspend fun taskTimes(): List<TaskTime>

    // ---------- task dependencies ----------
    @Query("SELECT * FROM task_dependencies WHERE deletedAt IS NULL")
    fun observeDependencies(): Flow<List<TaskDependency>>

    @Query("SELECT * FROM task_dependencies WHERE deletedAt IS NULL")
    suspend fun dependencies(): List<TaskDependency>

    @Query("SELECT * FROM task_dependencies WHERE taskId = :taskId AND deletedAt IS NULL")
    suspend fun dependenciesOf(taskId: String): List<TaskDependency>

    @Query("UPDATE task_dependencies SET deletedAt = :now WHERE taskId = :taskId AND deletedAt IS NULL")
    suspend fun clearDependenciesOf(taskId: String, now: Long)

    @Upsert suspend fun upsertDependency(d: TaskDependency)

    // ---------- flashcards ----------
    @Query("SELECT * FROM decks WHERE projectId = :projectId AND deletedAt IS NULL ORDER BY name COLLATE NOCASE")
    fun observeDecks(projectId: String): Flow<List<Deck>>

    @Query("SELECT * FROM decks WHERE deletedAt IS NULL ORDER BY name COLLATE NOCASE")
    suspend fun decks(): List<Deck>

    @Query("SELECT * FROM decks WHERE id = :id")
    suspend fun deck(id: String): Deck?

    @Query("SELECT * FROM decks WHERE id = :id")
    fun observeDeck(id: String): Flow<Deck?>

    @Upsert suspend fun upsertDeck(d: Deck)

    @Query("SELECT * FROM cards WHERE deckId = :deckId AND deletedAt IS NULL ORDER BY createdAt")
    fun observeCards(deckId: String): Flow<List<Card>>

    @Query("SELECT * FROM cards WHERE deckId = :deckId AND deletedAt IS NULL ORDER BY createdAt")
    suspend fun cards(deckId: String): List<Card>

    @Query("SELECT * FROM cards WHERE deckId = :deckId AND deletedAt IS NULL AND suspended = 0 AND due <= :now ORDER BY due")
    suspend fun dueCards(deckId: String, now: Long): List<Card>

    @Query("SELECT * FROM cards WHERE id = :id")
    suspend fun card(id: String): Card?

    @Upsert suspend fun upsertCard(c: Card)

    @Query("SELECT * FROM cards WHERE taskId = :taskId AND deletedAt IS NULL ORDER BY createdAt")
    fun observeCardsOfTask(taskId: String): kotlinx.coroutines.flow.Flow<List<Card>>
    @Query("SELECT * FROM cards WHERE taskId = :taskId AND deletedAt IS NULL ORDER BY createdAt")
    suspend fun cardsOfTask(taskId: String): List<Card>
    @Query("SELECT * FROM cards WHERE reverseOf = :cardId AND deletedAt IS NULL LIMIT 1")
    suspend fun reverseCard(cardId: String): Card?
    @Query("SELECT * FROM decks WHERE taskId = :taskId AND deletedAt IS NULL LIMIT 1")
    suspend fun deckOfTask(taskId: String): Deck?
    @Query("SELECT taskId, COUNT(*) AS n FROM cards WHERE taskId IS NOT NULL AND deletedAt IS NULL GROUP BY taskId")
    fun observeCardCounts(): kotlinx.coroutines.flow.Flow<List<NoteCount>>
    @Query("SELECT id FROM card_reviews WHERE id LIKE 'kr:%'")
    suspend fun kindleAnswerIds(): List<String>

    @Query("SELECT * FROM card_reviews WHERE cardId = :cardId ORDER BY at, id")
    suspend fun reviewsOfCard(cardId: String): List<CardReview>
    @Query("SELECT * FROM card_reviews WHERE id = :id")
    suspend fun cardReview(id: String): CardReview?
    @Query("SELECT * FROM cards WHERE state = 'NEW' AND reps > 0")
    suspend fun cardsToConvert(): List<Card>
    /** Cards answered for the first time since [from] (counts against the new-cards limit). */
    @Query("SELECT COUNT(DISTINCT r.cardId) FROM card_reviews r WHERE r.at >= :from AND NOT EXISTS (SELECT 1 FROM card_reviews p WHERE p.cardId = r.cardId AND p.at < :from)")
    suspend fun newCardsStudiedSince(from: Long): Int
    @Query("SELECT * FROM cards WHERE deletedAt IS NULL AND deckId IN (SELECT id FROM decks WHERE projectId = :projectId AND deletedAt IS NULL)")
    suspend fun cardsOfProject(projectId: String): List<Card>
    @Query("SELECT * FROM cards WHERE deletedAt IS NULL AND deckId IN (SELECT id FROM decks WHERE projectId = :projectId AND deletedAt IS NULL)")
    fun observeCardsOfProject(projectId: String): kotlinx.coroutines.flow.Flow<List<Card>>

    // ---------- sync ----------
    @Query("SELECT MAX(m) FROM (SELECT MAX(syncSeq) AS m FROM cards UNION ALL SELECT MAX(syncSeq) FROM decks UNION ALL SELECT MAX(syncSeq) FROM notes UNION ALL SELECT MAX(syncSeq) FROM card_reviews)")
    suspend fun maxSyncSeq(): Long?
    @Query("SELECT * FROM cards WHERE syncSeq > :since ORDER BY syncSeq LIMIT :limit") suspend fun cardsAfter(since: Long, limit: Int): List<Card>
    @Query("SELECT * FROM decks WHERE syncSeq > :since ORDER BY syncSeq LIMIT :limit") suspend fun decksAfter(since: Long, limit: Int): List<Deck>
    @Query("SELECT * FROM notes WHERE syncSeq > :since ORDER BY syncSeq LIMIT :limit") suspend fun notesAfter(since: Long, limit: Int): List<Note>
    @Query("SELECT * FROM card_reviews WHERE syncSeq > :since ORDER BY syncSeq LIMIT :limit") suspend fun reviewsAfter(since: Long, limit: Int): List<CardReview>

    @Insert suspend fun insertCardReview(r: CardReview)

    @Query("""SELECT deckId, COUNT(*) AS total, SUM(CASE WHEN due <= :now AND suspended = 0 THEN 1 ELSE 0 END) AS due
              FROM cards WHERE deletedAt IS NULL GROUP BY deckId""")
    fun observeDeckCounts(now: Long): Flow<List<DeckCount>>

    @Query("SELECT * FROM card_reviews ORDER BY at")
    fun observeCardReviews(): Flow<List<CardReview>>

    // ---------- link previews ----------
    @Query("SELECT * FROM link_previews WHERE url = :url")
    suspend fun linkPreview(url: String): LinkPreview?

    @Upsert suspend fun upsertLinkPreview(p: LinkPreview)

    // ---------- event log ----------
    @Insert suspend fun log(e: EventLog)

    // ---------- backup and restore (raw table access) ----------
    @Query("SELECT * FROM projects") suspend fun allProjects(): List<Project>
    @Query("SELECT * FROM phases") suspend fun allPhases(): List<Phase>
    @Query("SELECT * FROM habits") suspend fun allHabits(): List<Habit>
    @Query("SELECT * FROM tasks") suspend fun allTasks(): List<TaskItem>
    @Query("SELECT * FROM sessions") suspend fun allSessions(): List<Session>
    @Query("SELECT * FROM segments") suspend fun allSegments(): List<Segment>
    @Query("SELECT * FROM segments WHERE deletedAt IS NULL ORDER BY startedAt") fun observeAllSegments(): Flow<List<Segment>>
    @Query("SELECT * FROM reviews") suspend fun allReviews(): List<Review>
    @Query("SELECT * FROM notes") suspend fun allNotes(): List<Note>
    @Query("SELECT * FROM event_log ORDER BY id") suspend fun allEvents(): List<EventLog>
    @Query("SELECT * FROM event_log WHERE command LIKE 'delete%' OR command = 'cloudApply' OR command = 'syncPush' OR command = 'restore' ORDER BY id DESC LIMIT 3000")
    suspend fun deletionEvents(): List<EventLog>
    @Query("SELECT * FROM event_log WHERE id > :afterId ORDER BY id LIMIT :limit") suspend fun eventsAfter(afterId: Long, limit: Int): List<EventLog>
    @Query("SELECT * FROM task_dependencies") suspend fun allDependencies(): List<TaskDependency>
    @Query("SELECT * FROM decks") suspend fun allDecks(): List<Deck>
    @Query("SELECT * FROM cards") suspend fun allCards(): List<Card>
    @Query("SELECT c.id FROM cards c JOIN decks d ON d.id = c.deckId WHERE d.projectId = :projectId")
    fun observeProjectCardIds(projectId: String): Flow<List<String>>
    @Query("SELECT * FROM card_reviews") suspend fun allCardReviews(): List<CardReview>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertProjects(x: List<Project>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertPhases(x: List<Phase>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertHabits(x: List<Habit>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertTasks(x: List<TaskItem>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertSessions(x: List<Session>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertSegments(x: List<Segment>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertReviews(x: List<Review>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertNotes(x: List<Note>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertEvents(x: List<EventLog>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertDependencies(x: List<TaskDependency>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertDecks(x: List<Deck>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertCards(x: List<Card>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertCardReviews(x: List<CardReview>)

    @Query("DELETE FROM projects") suspend fun clearProjects()
    @Query("DELETE FROM phases") suspend fun clearPhases()
    @Query("DELETE FROM habits") suspend fun clearHabits()
    @Query("DELETE FROM tasks") suspend fun clearTasks()
    @Query("DELETE FROM sessions") suspend fun clearSessions()
    @Query("DELETE FROM segments") suspend fun clearSegments()
    @Query("DELETE FROM reviews") suspend fun clearReviews()
    @Query("DELETE FROM notes") suspend fun clearNotes()
    @Query("DELETE FROM event_log") suspend fun clearEvents()
    @Query("DELETE FROM task_dependencies") suspend fun clearDependencies()
    @Query("DELETE FROM decks") suspend fun clearDecks()
    @Query("DELETE FROM cards") suspend fun clearCards()
    @Query("DELETE FROM card_reviews") suspend fun clearCardReviews()
    @Query("DELETE FROM rewards") suspend fun clearRewards()

    // ----- rewards -----
    @Upsert suspend fun upsertReward(r: Reward)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertRewards(l: List<Reward>)
    @Query("SELECT * FROM rewards") suspend fun allRewards(): List<Reward>
    @Query("SELECT * FROM rewards WHERE targetType = :type AND targetId = :id AND deletedAt IS NULL LIMIT 1") suspend fun rewardFor(type: String, id: String): Reward?
    @Query("SELECT * FROM rewards WHERE projectId = :projectId AND deletedAt IS NULL ORDER BY createdAt") fun observeRewards(projectId: String): kotlinx.coroutines.flow.Flow<List<Reward>>
    @Query("SELECT * FROM rewards WHERE deletedAt IS NULL ORDER BY createdAt") fun observeAllRewards(): kotlinx.coroutines.flow.Flow<List<Reward>>


    // ----- subtasks (version 6) -----
    @Query("SELECT * FROM subtasks WHERE taskId = :taskId AND deletedAt IS NULL ORDER BY sortOrder, createdAt")
    fun observeSubtasks(taskId: String): kotlinx.coroutines.flow.Flow<List<Subtask>>
    @Query("SELECT * FROM subtasks WHERE deletedAt IS NULL ORDER BY sortOrder, createdAt")
    fun observeAllSubtasks(): kotlinx.coroutines.flow.Flow<List<Subtask>>
    @Query("SELECT * FROM subtasks WHERE taskId = :taskId AND deletedAt IS NULL ORDER BY sortOrder, createdAt")
    suspend fun subtasksOf(taskId: String): List<Subtask>
    @Query("SELECT * FROM subtasks WHERE id = :id") suspend fun subtask(id: String): Subtask?
    @Query("SELECT * FROM subtasks") suspend fun allSubtasks(): List<Subtask>
    @Upsert suspend fun upsertSubtask(s: Subtask)

    /** Focus time of sessions started for a subtask, per subtask (closed segments; the running one is added live). */
    @Query("SELECT s.subtaskId AS subtaskId, SUM(g.endedAt - g.startedAt) AS ms FROM segments g JOIN sessions s ON s.id = g.sessionId WHERE s.subtaskId IS NOT NULL AND s.deletedAt IS NULL AND g.deletedAt IS NULL AND g.type = 'FOCUS' AND g.endedAt IS NOT NULL GROUP BY s.subtaskId")
    fun observeSubtaskSessionTimes(): kotlinx.coroutines.flow.Flow<List<SubtaskTime>>

    @Query("SELECT * FROM sessions WHERE taskId = :taskId AND deletedAt IS NULL AND endedAt IS NOT NULL ORDER BY endedAt DESC LIMIT 1")
    suspend fun lastEndedSessionOfTask(taskId: String): Session?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertSubtasks(l: List<Subtask>)
    @Query("DELETE FROM subtasks") suspend fun clearSubtasks()
    @Query("SELECT * FROM subtasks WHERE deletedAt IS NOT NULL") suspend fun deletedSubtasks(): List<Subtask>
    @Query("SELECT * FROM segments WHERE deletedAt IS NOT NULL") suspend fun deletedSegments(): List<Segment>
    @Query("SELECT * FROM rewards WHERE deletedAt IS NOT NULL") suspend fun deletedRewards(): List<Reward>

    // ----- KPIs (version 9) -----
    @Query("SELECT * FROM kpis WHERE deletedAt IS NULL ORDER BY sortOrder, createdAt") fun observeKpis(): kotlinx.coroutines.flow.Flow<List<Kpi>>
    @Query("SELECT * FROM kpis WHERE id = :id") suspend fun kpi(id: String): Kpi?
    @Query("SELECT * FROM kpis WHERE id = :id") fun observeKpi(id: String): kotlinx.coroutines.flow.Flow<Kpi?>
    @Query("SELECT * FROM kpis") suspend fun allKpis(): List<Kpi>
    @Query("SELECT * FROM kpis WHERE projectId = :projectId AND deletedAt IS NULL") suspend fun kpisOf(projectId: String): List<Kpi>
    // Mistakes
    @Query("SELECT * FROM mistakes WHERE deletedAt IS NULL ORDER BY createdAt DESC") fun observeMistakes(): kotlinx.coroutines.flow.Flow<List<Mistake>>
    @Query("SELECT * FROM mistake_notes") fun observeMistakeNotes(): kotlinx.coroutines.flow.Flow<List<MistakeNote>>
    @Query("SELECT * FROM mistakes WHERE id = :id") suspend fun mistake(id: String): Mistake?
    @Query("SELECT * FROM mistakes WHERE id = :id") fun observeMistake(id: String): kotlinx.coroutines.flow.Flow<Mistake?>
    @Query("SELECT * FROM mistakes") suspend fun allMistakes(): List<Mistake>
    @Query("SELECT * FROM mistake_notes") suspend fun allMistakeNotes(): List<MistakeNote>
    @Upsert suspend fun upsertMistake(m: Mistake)
    @Upsert suspend fun upsertMistakeNote(l: MistakeNote)
    @Query("DELETE FROM mistake_notes WHERE id = :id") suspend fun deleteMistakeNote(id: String)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertMistakes(l: List<Mistake>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertMistakeNotes(l: List<MistakeNote>)
    @Query("DELETE FROM mistakes") suspend fun clearMistakes()
    @Query("DELETE FROM mistake_notes") suspend fun clearMistakeNotes()

    // Sources
    @Query("SELECT * FROM sources WHERE deletedAt IS NULL ORDER BY starred DESC, updatedAt DESC") fun observeSources(): kotlinx.coroutines.flow.Flow<List<Source>>
    @Query("SELECT * FROM source_links") fun observeSourceLinks(): kotlinx.coroutines.flow.Flow<List<SourceLink>>
    @Query("SELECT * FROM sources WHERE id = :id") suspend fun source(id: String): Source?
    @Query("SELECT * FROM sources") suspend fun allSources(): List<Source>
    @Query("SELECT * FROM source_links") suspend fun allSourceLinks(): List<SourceLink>
    @Query("SELECT * FROM source_links WHERE sourceId = :sourceId") suspend fun linksOfSource(sourceId: String): List<SourceLink>
    @Upsert suspend fun upsertSource(s: Source)
    @Upsert suspend fun upsertSourceLink(l: SourceLink)
    @Query("DELETE FROM source_links WHERE id = :id") suspend fun deleteSourceLink(id: String)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertSources(l: List<Source>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertSourceLinks(l: List<SourceLink>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAiSchedules(l: List<AiSchedule>)
    @Query("DELETE FROM sources") suspend fun clearSources()
    @Query("DELETE FROM source_links") suspend fun clearSourceLinks()
    @Query("DELETE FROM ai_schedules") suspend fun clearAiSchedules()
    @Upsert suspend fun upsertKpi(k: Kpi)
    @Query("SELECT * FROM kpi_entries") fun observeKpiEntries(): kotlinx.coroutines.flow.Flow<List<KpiEntry>>
    @Query("SELECT * FROM kpi_entries WHERE kpiId = :kpiId ORDER BY day") fun observeEntriesOf(kpiId: String): kotlinx.coroutines.flow.Flow<List<KpiEntry>>
    @Query("SELECT * FROM kpi_entries WHERE kpiId = :kpiId ORDER BY day") suspend fun entriesOf(kpiId: String): List<KpiEntry>
    @Query("SELECT * FROM kpi_entries") suspend fun allKpiEntries(): List<KpiEntry>
    @Upsert suspend fun upsertKpiEntry(e: KpiEntry)
    @Query("DELETE FROM kpi_entries WHERE id = :id") suspend fun deleteKpiEntry(id: String)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertKpis(l: List<Kpi>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertKpiEntries(l: List<KpiEntry>)
    @Query("DELETE FROM kpis") suspend fun clearKpis()
    @Query("DELETE FROM kpi_entries") suspend fun clearKpiEntries()

    /** A focus or break segment overlapping [start, end) (a running one counts up to [now]), for logging past time. */
    @Query("SELECT g.* FROM segments g JOIN sessions s ON s.id = g.sessionId WHERE g.deletedAt IS NULL AND s.deletedAt IS NULL AND g.startedAt < :end AND COALESCE(g.endedAt, :now) > :start ORDER BY g.startedAt LIMIT 1")
    suspend fun segmentOverlapping(start: Long, end: Long, now: Long): Segment?

    // ---------- AI assistant ----------
    @Query("SELECT * FROM assistant_chats ORDER BY updatedAt DESC") fun observeAssistantChats(): Flow<List<AssistantChat>>
    @Query("SELECT * FROM assistant_chats WHERE id = :id") suspend fun assistantChat(id: String): AssistantChat?
    @Upsert suspend fun upsertAssistantChat(c: AssistantChat)
    @Query("DELETE FROM assistant_chats WHERE id = :id") suspend fun deleteAssistantChat(id: String)
    @Insert suspend fun logAssistantAction(a: AssistantAction): Long
    @Query("SELECT * FROM assistant_actions ORDER BY id DESC LIMIT :limit") fun observeAssistantActions(limit: Int): Flow<List<AssistantAction>>
    @Query("SELECT * FROM assistant_actions WHERE id > :afterId ORDER BY id LIMIT :limit") suspend fun assistantActionsAfter(afterId: Long, limit: Int): List<AssistantAction>

    // ---------- AI schedules ----------
    @Query("SELECT * FROM ai_schedules ORDER BY minuteOfDay") fun observeAiSchedules(): Flow<List<AiSchedule>>
    @Query("SELECT * FROM ai_schedules") suspend fun aiSchedules(): List<AiSchedule>
    @Query("SELECT * FROM ai_schedules WHERE id = :id") suspend fun aiSchedule(id: String): AiSchedule?
    @Upsert suspend fun upsertAiSchedule(s: AiSchedule)
    @Query("DELETE FROM ai_schedules WHERE id = :id") suspend fun deleteAiSchedule(id: String)

    // ---------- notes index ----------
    @Query("SELECT * FROM note_chunks") suspend fun noteChunks(): List<NoteChunk>
    @Query("SELECT noteId, MIN(noteUpdatedAt) AS at, MIN(CASE WHEN vector IS NULL THEN 0 ELSE 1 END) AS embedded, MAX(model) AS model FROM note_chunks GROUP BY noteId") suspend fun noteChunkState(): List<NoteChunkState>
    @Upsert suspend fun upsertNoteChunks(c: List<NoteChunk>)
    @Query("DELETE FROM note_chunks WHERE noteId = :noteId") suspend fun deleteNoteChunks(noteId: String)
    @Query("DELETE FROM note_chunks") suspend fun clearNoteChunks()
}


data class SubtaskTime(val subtaskId: String, val ms: Long)

data class NoteChunkState(val noteId: String, val at: Long, val embedded: Int, val model: String)
