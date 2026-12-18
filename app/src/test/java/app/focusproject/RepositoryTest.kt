package app.focusproject

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.focusproject.data.AppDatabase
import app.focusproject.data.BreakReason
import app.focusproject.data.GoalOutcome
import app.focusproject.data.PhaseStatus
import app.focusproject.data.ProjectStatus
import app.focusproject.data.Repository
import app.focusproject.data.SegmentType
import app.focusproject.data.SessionMode
import app.focusproject.data.SessionState
import app.focusproject.data.Snapshot
import app.focusproject.data.SyncState
import app.focusproject.data.TaskStatus
import kotlinx.coroutines.runBlocking
import app.focusproject.data.RewardTarget
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: Repository
    private var changes = 0

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = Repository(db)
        repo.onDataChanged = { changes++ }
    }

    @After fun tearDown() = db.close()

    private suspend fun seed(): Triple<String, String, String> {
        val p = repo.createProject("Board exams", "", 0xFF3F51B5, "Phase 1")
        val phaseId = p.selectedPhaseId!!
        val h = repo.createHabit(phaseId, "Mathematics", 0xFF33B679, "math")
        val t = repo.createTask(h.id, "Class 6", "", 60)
        return Triple(p.id, h.id, t.id)
    }

    @Test fun flashcardReviewTimeGoesToTheReviewHabit() = runBlocking {
        val (projectId, _, taskId) = seed()
        val h = repo.ensureReviewHabit(projectId)!!
        assertEquals(Repository.REVIEW_HABIT_NAME, h.name)
        assertEquals(h.id, repo.ensureReviewHabit(projectId)!!.id) // made once
        assertNull(repo.recordReviewTime(projectId, 1_000L, 500L, 1)) // under a second: nothing
        val s = repo.recordReviewTime(projectId, 10_000L, 120_000L, 12)!!
        assertEquals(Repository.reviewTaskId(h.id), s.taskId)
        assertEquals(h.id, s.habitId)
        assertEquals(SessionState.ENDED, s.state)
        assertEquals(120_000L, s.focusMs)
        assertTrue(Repository.isReviewTask(s.taskId))
        // While the timer runs the time already counts for the running task, so nothing more is recorded.
        repo.startSession(taskId, SessionMode.STOPWATCH, "work", null, null)
        assertNull(repo.recordReviewTime(projectId, 200_000L, 60_000L, 3))
        assertEquals(1, repo.dao.allSessions().count { it.habitId == h.id })
    }

    @Test fun subtasksGetTheirTimeWhenTickedAndCanHaveTheirOwnSessions() = runBlocking {
        val (_, _, taskId) = seed()
        val a = repo.addSubtask(taskId, "Read 3.1"); val b = repo.addSubtask(taskId, "Read 3.2"); val c = repo.addSubtask(taskId, "Exercises")
        val s = repo.startSession(taskId, SessionMode.STOPWATCH, "Chapter 3", null, null)
        // Pretend the session has run for 10 minutes.
        val open = repo.dao.openSegment(s.id)!!
        repo.dao.upsertSegment(open.copy(startedAt = open.startedAt - 600_000))
        repo.updateSubtask(a.id, done = true)
        val spentA = repo.dao.subtask(a.id)!!.spentMs
        assertTrue("$spentA", spentA in 599_000..620_000)
        assertNotNull(repo.dao.subtask(a.id)!!.doneAt)
        repo.updateSubtask(b.id, done = true)          // straight after: almost nothing more
        assertTrue(repo.dao.subtask(b.id)!!.spentMs < 5_000)
        repo.endSession()
        repo.updateSubtask(c.id, done = true)          // after the session: what was left of it
        assertTrue(repo.dao.subtask(c.id)!!.spentMs < 5_000)
        // Unticking keeps the time; ticking again does not count it twice.
        repo.updateSubtask(a.id, done = false); repo.updateSubtask(a.id, done = true)
        assertTrue(repo.dao.subtask(a.id)!!.spentMs < spentA + 5_000)
        // A session for one subtask counts for it, and is not split.
        val d = repo.addSubtask(taskId, "Summary")
        val sd = repo.startSession(taskId, SessionMode.STOPWATCH, "Summary", null, null, subtaskId = d.id)
        assertEquals(d.id, sd.subtaskId)
        val od = repo.dao.openSegment(sd.id)!!
        repo.dao.upsertSegment(od.copy(startedAt = od.startedAt - 300_000))
        repo.endSession()
        repo.updateSubtask(d.id, done = true)
        assertEquals(0L, repo.dao.subtask(d.id)!!.spentMs)
        val times = repo.dao.observeSubtaskSessionTimes().first().associate { it.subtaskId to it.ms }
        assertTrue(times[d.id]!! >= 300_000)
        // Another task's subtask cannot be the session's subtask.
        assertTrue(runCatching { repo.startSession(taskId, SessionMode.STOPWATCH, "x", null, null, subtaskId = "nope") }.isFailure)
        Unit
    }

    @Test fun reviewTimeRecordedInTheWrongProjectIsMovedToTheCardsProject() = runBlocking {
        val (projectA, _, taskA) = seed()
        val card = repo.createCard(null, "hola", "hello", taskId = taskA).single()
        val projectB = repo.createProject("Other", "", 0xFF009688, "Phase 1").id
        // Old behaviour: cards of A studied, but the time went to B (active when the screen closed).
        val s = repo.recordReviewTime(projectB, 1_000_000L, 90_000L, 1)!!
        repo.dao.insertCardReview(app.focusproject.data.CardReview(cardId = card.id, at = 1_030_000L, grade = 3, intervalBefore = 0.0, intervalAfter = 1.0))
        assertEquals(1, repo.repairReviewTimeProjects())
        val moved = repo.dao.session(s.id)!!
        assertEquals(projectA, moved.projectId); assertEquals(Repository.reviewHabitId(projectA), moved.habitId)
        assertEquals(Repository.reviewTaskId(moved.habitId), moved.taskId)
        assertEquals(0, repo.repairReviewTimeProjects())   // nothing left to move
        Unit
    }

    @Test fun kindleAnswersAreReplayedThroughFsrs() = runBlocking {
        val (projectId, _, taskId) = seed()
        val card = repo.createCard(null, "hola", "hello", taskId = taskId).single()
        val t0 = card.createdAt
        val answers = listOf(
            app.focusproject.cloud.StackDoc.KindleAnswer("kr:${card.id}:1:0", card.id, t0 + 60_000, app.focusproject.study.Fsrs.GOOD),
            app.focusproject.cloud.StackDoc.KindleAnswer("kr:${card.id}:2:0", card.id, t0 + 3 * 86_400_000L, app.focusproject.study.Fsrs.GOOD),
        )
        repo.cloudApply(emptyList(), emptyList(), emptyList(), answers)
        val c = repo.dao.card(card.id)!!
        val reviews = repo.dao.reviewsOfCard(card.id)
        assertEquals(2, reviews.size); assertTrue(reviews.all { it.deviceId == "kindle" })
        assertEquals(2, c.reps); assertTrue(c.intervalDays > 3.0); assertTrue(c.stability > 0.0)
        assertEquals(c.intervalDays, reviews.last().intervalAfter, 1e-9)
        assertTrue(c.updatedAt >= t0)
        assertEquals(answers.map { it.id }.toSet(), repo.cloudLocal().knownAnswers)
        // the same answers again change nothing
        repo.cloudApply(emptyList(), emptyList(), emptyList(), answers)
        assertEquals(2, repo.dao.reviewsOfCard(card.id).size); assertEquals(2, repo.dao.card(card.id)!!.reps)
        Unit
    }

    @Test fun hierarchyIsEnforcedAndDenormalised() = runBlocking {
        val (projectId, habitId, taskId) = seed()
        val project = repo.dao.project(projectId)!!
        assertEquals(ProjectStatus.ACTIVE, project.status)
        val phase = repo.dao.phase(project.selectedPhaseId!!)!!
        assertEquals(PhaseStatus.ACTIVE, phase.status)
        val task = repo.dao.task(taskId)!!
        assertEquals(habitId, task.habitId)
        assertEquals(phase.id, task.phaseId)
        assertEquals(projectId, task.projectId)
        // A task cannot exist without a habit.
        val failed = runCatching { repo.createTask("missing-habit", "x", "", null) }
        assertTrue(failed.isFailure)
        // Every command is in the audit log.
        assertTrue(repo.dao.allEvents().any { it.command == "createTask" })
        assertEquals(3, changes) // the failed command did not count
    }

    @Test fun onlyOneProjectIsActive() = runBlocking {
        val a = repo.createProject("A", "", 1, "P1")
        val b = repo.createProject("B", "", 1, "P1")
        assertEquals(ProjectStatus.INACTIVE, repo.dao.project(a.id)!!.status)
        assertEquals(ProjectStatus.ACTIVE, repo.dao.project(b.id)!!.status)
        repo.activateProject(a.id)
        assertEquals(a.id, repo.dao.activeProject()!!.id)
    }

    @Test fun newPhaseCanCopyHabits() = runBlocking {
        val (projectId, _, _) = seed()
        val first = repo.dao.project(projectId)!!.selectedPhaseId!!
        val second = repo.createPhase(projectId, "Phase 2", "", copyHabitsFromPhaseId = first, select = true)
        val copied = repo.dao.habits(second.id)
        assertEquals(listOf("Mathematics"), copied.map { it.name })
        assertEquals(second.id, repo.dao.project(projectId)!!.selectedPhaseId)
        assertTrue(repo.dao.tasksOfHabit(copied.first().id).isEmpty())
    }

    @Test fun fullSessionLifecycle() = runBlocking {
        val (_, _, taskId) = seed()
        val s = repo.startSession(taskId, SessionMode.POMODORO, "Finish chapter 3", 25, 5)
        assertEquals(TaskStatus.DOING, repo.dao.task(taskId)!!.status)
        assertTrue(runCatching { repo.startSession(taskId, SessionMode.STOPWATCH, "x", null, null) }.isFailure)

        Thread.sleep(20)
        repo.startBreak()
        assertEquals(SessionState.BREAK, repo.dao.session(s.id)!!.state)
        Thread.sleep(20)
        repo.resumeFocus(BreakReason.PHONE, "call")
        Thread.sleep(20)
        val ended = repo.endSession()!!

        val segs = repo.dao.segments(s.id)
        assertEquals(listOf(SegmentType.FOCUS, SegmentType.BREAK, SegmentType.FOCUS), segs.map { it.type })
        assertTrue(segs.all { it.endedAt != null })
        assertEquals(BreakReason.PHONE.name, segs[1].reasonCategory)
        assertEquals("call", segs[1].reasonText)
        assertTrue(segs.all { it.syncState == SyncState.PENDING })
        // Segments are contiguous and totals equal the sum of segments.
        assertEquals(segs[0].endedAt, segs[1].startedAt)
        assertEquals(segs[1].endedAt, segs[2].startedAt)
        val focus = segs.filter { it.type == SegmentType.FOCUS }.sumOf { it.endedAt!! - it.startedAt }
        assertEquals(focus, ended.focusMs)
        assertEquals(segs[1].endedAt!! - segs[1].startedAt, ended.breakMs)
        assertEquals(SessionState.ENDED, ended.state)
        assertNull(repo.dao.runningSession())
        assertFalse(ended.reviewed)

        repo.submitReview(s.id, GoalOutcome.PARTLY, 4, 3, 5, "ok")
        assertTrue(repo.dao.session(s.id)!!.reviewed)
        assertEquals(GoalOutcome.PARTLY, repo.dao.review(s.id)!!.goalOutcome)
    }

    @Test fun endingDuringBreakKeepsReason() = runBlocking {
        val (_, _, taskId) = seed()
        val s = repo.startSession(taskId, SessionMode.STOPWATCH, "Goal", null, null)
        repo.startBreak()
        repo.endSession(breakReason = BreakReason.FOOD, breakText = "lunch")
        val last = repo.dao.segments(s.id).last()
        assertEquals(SegmentType.BREAK, last.type)
        assertEquals(BreakReason.FOOD.name, last.reasonCategory)
        assertNotNull(last.endedAt)
    }

    @Test fun deviceOffGapBecomesBreak() = runBlocking {
        val (_, _, taskId) = seed()
        val s = repo.startSession(taskId, SessionMode.STOPWATCH, "Goal", null, null)
        // Pretend the phone was off: focus began 30 minutes ago, last heartbeat 20 minutes ago.
        val t = System.currentTimeMillis()
        val focus = repo.dao.segments(s.id).single()
        repo.dao.upsertSegment(focus.copy(startedAt = t - 30 * 60_000L))
        repo.dao.upsertSession(repo.dao.session(s.id)!!.copy(startedAt = t - 30 * 60_000L, lastHeartbeat = t - 20 * 60_000L))
        repo.recoverAfterGap()
        val now = repo.dao.session(s.id)!!
        assertEquals(SessionState.BREAK, now.state)
        val segs = repo.dao.segments(s.id)
        assertEquals(listOf(SegmentType.FOCUS, SegmentType.BREAK), segs.map { it.type })
        assertEquals(BreakReason.DEVICE_OFF.name, segs[1].reasonCategory)
        assertEquals(10 * 60_000L, segs[0].endedAt!! - segs[0].startedAt)
        assertEquals(t - 20 * 60_000L, segs[1].startedAt)
    }

    @Test fun editAndDeleteKeepTotalsConsistent() = runBlocking {
        val (_, _, taskId) = seed()
        val s = repo.startSession(taskId, SessionMode.STOPWATCH, "Goal", null, null)
        repo.startBreak()
        repo.resumeFocus(BreakReason.REST, "")
        repo.endSession()
        val segs = repo.dao.segments(s.id)
        val base = segs.first().startedAt
        repo.editSegmentTimes(segs[0].id, base, base + 30 * 60_000L)
        assertEquals(30 * 60_000L + (segs[2].endedAt!! - segs[2].startedAt), repo.dao.session(s.id)!!.focusMs)

        // Simulate the segment being on the calendar, then delete the session.
        repo.dao.upsertSegment(repo.dao.segment(segs[0].id)!!.copy(calendarEventId = 42, syncState = SyncState.SYNCED))
        repo.deleteSession(s.id)
        val after = repo.dao.segment(segs[0].id)!!
        assertNotNull(after.deletedAt)
        assertEquals(SyncState.DELETE_PENDING, after.syncState)
    }

    @Test fun snapshotRoundTripsThroughJson() = runBlocking {
        val (_, _, taskId) = seed()
        val s = repo.startSession(taskId, SessionMode.POMODORO, "Goal \"quoted\"", 25, 5)
        repo.startBreak(); repo.resumeFocus(BreakReason.OTHER, "x"); repo.endSession()
        repo.submitReview(s.id, GoalOutcome.YES, 5, 5, 5, "line1\nline2")

        val snap = repo.snapshot("test")
        val json = Repository.json.encodeToString(Snapshot.serializer(), snap)
        val back = Repository.json.decodeFromString(Snapshot.serializer(), json)
        assertEquals(snap.copy(events = emptyList()), back.copy(events = emptyList()))
        assertEquals(snap.events.size, back.events.size)

        // Wipe and restore into a fresh database.
        val db2 = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).allowMainThreadQueries().build()
        val repo2 = Repository(db2)
        repo2.replaceAll(back)
        assertEquals(snap.sessions, repo2.dao.allSessions())
        assertEquals(snap.segments.sortedBy { it.id }, repo2.dao.allSegments().sortedBy { it.id })
        assertEquals(snap.reviews, repo2.dao.allReviews())
        db2.close()
    }

    @Test fun seriesChainsTasksAndCompletionUnlocksTheNext() = runBlocking {
        val (_, habitId, _) = seed()
        val tasks = repo.createTaskSeries(habitId, "Chapter {n}", 1, 4, chain = true)
        assertEquals(listOf("Chapter 1", "Chapter 2", "Chapter 3", "Chapter 4"), tasks.map { it.title })
        val projectId = tasks[0].projectId
        assertEquals(tasks.drop(1).map { it.id }.toSet(), repo.currentLocks(projectId).keys)
        val unlocked = repo.setTaskStatus(tasks[0].id, TaskStatus.DONE)
        assertEquals(listOf("Chapter 2"), unlocked.map { it.title })
        val cycle = runCatching { repo.setTaskDependencies(tasks[0].id, listOf(Repository.DepSpec(tasks[3].id))) }
        assertTrue(cycle.isFailure)
    }

    @Test fun cardsReviewAndVersion1BackupsStillRestore() = runBlocking {
        val (projectId, _, _) = seed()
        val deck = repo.createDeck(projectId, "Formulas")
        val card = repo.createCard(deck.id, "Area of a circle", "pi r^2").first()
        repo.reviewCard(card.id, 3)
        val snap = repo.snapshot("test")
        assertEquals(1, snap.cardReviews.size)
        // A version 1 backup has none of the new lists.
        val v1 = Repository.json.encodeToString(Snapshot.serializer(), snap)
            .replace(Regex(",\"dependencies\":\\[.*$"), "}")
        val restored = Repository.json.decodeFromString(Snapshot.serializer(), v1)
        repo.replaceAll(restored)
        assertEquals(0, db.dao().allCards().size)
        assertEquals(snap.tasks.size, db.dao().allTasks().size)
    }

    @Test fun taskCardsUseFsrsAndSyncIsIdempotent() = runBlocking {
        val (_, _, taskId) = seed()
        val made = repo.createCard(null, "What is osmosis?", "Water crossing a membrane", taskId = taskId, reverse = true)
        assertEquals(2, made.size)
        assertEquals(taskId, made[1].taskId)
        assertEquals(made[0].id, made[1].reverseOf)
        val after = repo.reviewCard(made[0].id, 3)
        assertTrue(after.due > System.currentTimeMillis())
        assertTrue(after.stability > 0)

        val pulled = repo.syncPull(0)
        assertEquals(2, pulled.cards.size)
        assertEquals(1, pulled.reviews.size)
        // Pushing the same reviews again (another device re-sending) changes nothing.
        repo.syncPush(pulled.copy(deviceId = "kindle-1"))
        assertEquals(1, db.dao().reviewsOfCard(made[0].id).size)
        assertEquals(after.due, db.dao().card(made[0].id)!!.due)
        assertTrue(repo.syncPull(pulled.cursor).cards.none { it.id == made[1].id })

        repo.deleteCard(made[0].id)
        assertTrue(db.dao().card(made[1].id)!!.deletedAt != null)
    }

    @Test fun rewardsAreEarnedOnceWhenTasksHabitsAndPhasesFinish() = runBlocking {
        val (projectId, habitId, taskId) = seed()
        val second = repo.createTask(habitId, "Class 7", "", 30)
        val phaseId = db.dao().task(taskId)!!.phaseId
        repo.setReward(RewardTarget.TASK, taskId, "Ten minutes of music")
        repo.setReward(RewardTarget.HABIT, habitId, "Ice cream")
        repo.setReward(RewardTarget.PHASE, phaseId, "Film night")
        repo.setReward(RewardTarget.PROJECT, projectId, "Trip")
        val earned = mutableListOf<Repository.EarnedReward>()
        val job = launch(kotlinx.coroutines.Dispatchers.Unconfined) { repo.earnedRewards.collect { earned += it } }

        repo.setTaskStatus(taskId, TaskStatus.DONE)
        assertEquals(listOf("Ten minutes of music"), earned.map { it.reward.text })
        repo.setTaskStatus(taskId, TaskStatus.TODO)
        repo.setTaskStatus(taskId, TaskStatus.DONE)
        assertEquals("Earned only once", 1, earned.size)

        repo.setTaskStatus(second.id, TaskStatus.DONE)
        assertEquals(listOf("Ten minutes of music", "Ice cream", "Film night"), earned.map { it.reward.text })
        repo.completeProject(projectId)
        assertEquals("Trip", earned.last().reward.text)
        job.cancel()

        val music = db.dao().rewardFor(RewardTarget.TASK, taskId)!!
        assertTrue(music.earnedAt != null && music.claimedAt == null)
        repo.claimReward(music.id)
        assertTrue(db.dao().rewardFor(RewardTarget.TASK, taskId)!!.claimedAt != null)
        // A blank reward removes it, and rewards travel with backups.
        repo.setReward(RewardTarget.HABIT, habitId, " ")
        assertEquals(null, db.dao().rewardFor(RewardTarget.HABIT, habitId))
        val snap = repo.snapshot("test")
        assertEquals(4, snap.rewards.size)
        repo.replaceAll(Repository.json.decodeFromString(Snapshot.serializer(), Repository.json.encodeToString(Snapshot.serializer(), snap)))
        assertEquals(4, db.dao().allRewards().size)
    }

    @Test fun dueDatesAndRoadmapSteps() = runBlocking {
        val (_, habitId, taskId) = seed()
        val today = java.time.LocalDate.of(2026, 3, 10)
        val zone = java.time.ZoneId.systemDefault()
        fun day(d: java.time.LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
        val b = repo.createTask(habitId, "B", "", null, listOf(Repository.DepSpec(taskId)))
        val c = repo.createTask(habitId, "C", "", null, listOf(Repository.DepSpec(b.id)))
        val d = repo.createTask(habitId, "D", "", null, listOf(Repository.DepSpec(taskId)))
        repo.setTaskDue(taskId, day(today))
        repo.setTaskDue(b.id, day(today.minusDays(2)))
        repo.setTaskDue(c.id, day(today.plusDays(3)))
        repo.setTaskDue(d.id, day(today.minusDays(1)))
        repo.setTaskStatus(d.id, TaskStatus.DONE)
        val tasks = db.dao().allTasks()
        val (dueToday, overdue) = app.focusproject.reminders.DueReminders.dueTasks(tasks, today)
        assertEquals(listOf("Class 6"), dueToday.map { it.title })
        assertEquals(listOf("B"), overdue.map { it.title })
        repo.setTaskDue(c.id, null)
        assertEquals(null, db.dao().task(c.id)!!.dueDate)

        val steps = app.focusproject.data.Unlocks.steps(tasks, db.dao().dependencies())
        assertEquals(mapOf(taskId to 0, b.id to 1, c.id to 2, d.id to 1), steps)
    }
}

