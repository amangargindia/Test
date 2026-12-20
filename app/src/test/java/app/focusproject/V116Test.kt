package app.focusproject

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.focusproject.ai.AiScheduler
import app.focusproject.ai.NoteIndex
import app.focusproject.data.AiRepeat
import app.focusproject.data.AiSchedule
import app.focusproject.data.AppDatabase
import app.focusproject.data.Note
import app.focusproject.data.Repository
import app.focusproject.data.Source
import app.focusproject.data.SourceKind
import app.focusproject.data.SourceTarget
import app.focusproject.data.TrashKind
import app.focusproject.strict.AppBlockPolicy
import app.focusproject.strict.AppBlocks
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class V116Test {
    private lateinit var db: AppDatabase
    private lateinit var repo: Repository
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = Repository(db)
    }

    @After fun tearDown() = db.close()

    // ---------- App blocks ----------

    private class FakeClock(var elapsed: Long = 1_000, var boot: Int = 1, var wall: Long = 1_700_000_000_000, var auto: Boolean = true) : AppBlocks.Clock {
        override fun elapsed() = elapsed
        override fun boot() = boot
        override fun wall() = wall
        override fun autoTime() = auto
        fun pass(ms: Long) { elapsed += ms; wall += ms }
    }

    private fun blocks(clock: FakeClock): AppBlocks =
        AppBlocks(ctx.getSharedPreferences("blocks-test-${System.nanoTime()}", Context.MODE_PRIVATE), clock)

    private val hour = 3_600_000L

    @Test fun blockCountsDownAndEnds() {
        val c = FakeClock(); val b = blocks(c)
        b.block(listOf("com.game"), 5 * hour)
        assertEquals(setOf("com.game"), b.blocked())
        c.pass(2 * hour); b.checkpoint()
        assertEquals(3 * hour, b.leftMs("com.game"))
        c.pass(3 * hour)
        assertFalse(b.active)
    }

    @Test fun changingTheClockDoesNotEndABlock() {
        val c = FakeClock(); val b = blocks(c)
        b.block(listOf("com.game"), 5 * hour); b.checkpoint()
        c.wall += 30L * 24 * hour // the user sets the date a month ahead
        assertEquals(5 * hour, b.leftMs("com.game"))
    }

    @Test fun restartCountsOffTimeOnlyWithNetworkTime() {
        val prefs = ctx.getSharedPreferences("blocks-restart", Context.MODE_PRIVATE)
        val c = FakeClock()
        AppBlocks(prefs, c).apply { block(listOf("a"), 10 * hour); checkpoint() }
        // Off for 2 hours, network time on at both ends: credited.
        c.boot = 2; c.elapsed = 500; c.wall += 2 * hour
        assertEquals(8 * hour, AppBlocks(prefs, c).leftMs("a"))
        AppBlocks(prefs, c).checkpoint()
        // Off again with automatic time off: nothing credited, however far the clock moved.
        c.auto = false; c.boot = 3; c.elapsed = 100; c.wall += 50 * hour
        assertEquals(8 * hour, AppBlocks(prefs, c).leftMs("a"))
    }

    @Test fun blocksOnlyGetLongerAndAreCapped() {
        val c = FakeClock(); val b = blocks(c)
        b.block(listOf("a"), 10 * hour)
        b.block(listOf("a"), 1 * hour)
        assertEquals(10 * hour, b.leftMs("a"))
        b.extend("a", 2 * hour)
        assertEquals(12 * hour, b.leftMs("a"))
        assertTrue(runCatching { b.extend("a", -hour) }.isFailure)
        b.extend("a", 1000 * 24 * hour)
        assertEquals(AppBlocks.MAX_MS, b.leftMs("a"))
        b.block(listOf("b"), 1000 * 24 * hour)
        assertEquals(AppBlocks.MAX_MS, b.leftMs("b"))
    }

    @Test fun policyKeepsTheAppAndSettingsUsable() {
        assertFalse(AppBlockPolicy.blockable("app.focusproject", "app.focusproject", emptySet()))
        assertFalse(AppBlockPolicy.blockable("com.android.settings", "app.focusproject", emptySet()))
        assertFalse(AppBlockPolicy.blockable("com.bank", "app.focusproject", setOf("com.bank")))
        assertTrue(AppBlockPolicy.blockable("com.instagram.android", "app.focusproject", emptySet()))
        val marker = listOf("Blocks apps while a focus lock")
        assertTrue(AppBlockPolicy.guardedScreen("com.android.settings", sequenceOf("Focus", "Blocks apps while a focus lock or an app block you set is running."), marker))
        assertFalse(AppBlockPolicy.guardedScreen("com.android.settings", sequenceOf("Wi-Fi"), marker))
        assertFalse(AppBlockPolicy.guardedScreen("com.instagram.android", sequenceOf("Blocks apps while a focus lock"), marker))
    }

    // ---------- AI schedules ----------

    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0) = ZonedDateTime.of(y, m, d, h, min, 0, 0, zone)
    private fun ms(z: ZonedDateTime) = z.toInstant().toEpochMilli()

    @Test fun dailyRunsTodayOrTomorrow() {
        val s = AiSchedule(title = "t", prompt = "p", repeat = AiRepeat.DAILY, minuteOfDay = 8 * 60)
        assertEquals(ms(at(2026, 12, 21, 8)), AiScheduler.nextRun(s, at(2026, 12, 21, 7)))
        assertEquals(ms(at(2026, 12, 22, 8)), AiScheduler.nextRun(s, at(2026, 12, 21, 8)))
        assertNull(AiScheduler.nextRun(s.copy(enabled = false), at(2026, 12, 21, 7)))
    }

    @Test fun weekdaysSkipTheWeekend() {
        val s = AiSchedule(title = "t", prompt = "p", repeat = AiRepeat.WEEKDAYS, minuteOfDay = 19 * 60 + 30)
        // 2026-12-25 is a Friday: after its run, next is Monday the 28th.
        assertEquals(ms(at(2026, 12, 28, 19, 30)), AiScheduler.nextRun(s, at(2026, 12, 25, 20)))
    }

    @Test fun weeklyUsesChosenDays() {
        val tueThu = (1 shl 1) or (1 shl 3)
        val s = AiSchedule(title = "t", prompt = "p", repeat = AiRepeat.WEEKLY, minuteOfDay = 6 * 60, days = tueThu)
        // Monday the 21st: next is Tuesday the 22nd, then Thursday the 24th.
        assertEquals(ms(at(2026, 12, 22, 6)), AiScheduler.nextRun(s, at(2026, 12, 21, 12)))
        assertEquals(ms(at(2026, 12, 24, 6)), AiScheduler.nextRun(s, at(2026, 12, 22, 6)))
        assertNull(AiScheduler.nextRun(s.copy(days = 0), at(2026, 12, 21, 12)))
    }

    @Test fun onceRunsOnlyOnce() {
        val day = LocalDate.of(2026, 12, 30).toEpochDay()
        val s = AiSchedule(title = "t", prompt = "p", repeat = AiRepeat.ONCE, minuteOfDay = 10 * 60, onceDay = day)
        assertEquals(ms(at(2026, 12, 30, 10)), AiScheduler.nextRun(s, at(2026, 12, 21, 12)))
        assertNull(AiScheduler.nextRun(s, at(2026, 12, 30, 11)))
        assertNull(AiScheduler.nextRun(s.copy(lastRunAt = ms(at(2026, 12, 30, 10)) + 1000), at(2026, 12, 21, 12)))
    }

    // ---------- Notes index ----------

    @Test fun chunksAndVectors() {
        val long = (1..60).joinToString("\n\n") { "Paragraph $it about thermodynamics and entropy in closed systems." }
        val chunks = NoteIndex.chunk(Note(projectId = "p", title = "Physics", body = long))
        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.isNotBlank() })
        val v = floatArrayOf(0.5f, -1f, 2f)
        assertTrue(v.contentEquals(NoteIndex.unpack(NoteIndex.pack(v))))
        assertEquals(1.0, NoteIndex.cosine(v, v), 1e-6)
        assertEquals(0.0, NoteIndex.cosine(floatArrayOf(1f, 0f), floatArrayOf(0f, 1f)), 1e-6)
    }

    @Test fun bm25RanksTheRightPassageFirst() {
        val docs = listOf("Photosynthesis turns light into chemical energy", "The French revolution began in 1789", "Mitochondria make energy for the cell")
        val s = NoteIndex.Bm25(docs).scores("revolution france 1789")
        assertEquals(1, s.indices.maxBy { s[it] })
        val e = NoteIndex.Bm25(docs).scores("energy")
        assertEquals(0.0, e[1], 0.0)
    }

    @Test fun combineMixesMeaningAndWords() {
        val lexical = doubleArrayOf(0.0, 5.0, 1.0)
        // Without vectors, words decide.
        val noVectors = NoteIndex.combine(lexical, listOf(null, null, null))
        assertEquals(1, noVectors.indices.maxBy { noVectors[it] })
        // A passage with no shared words but the closest meaning still ranks.
        val mixed = NoteIndex.combine(lexical, listOf(0.95, 0.2, 0.3))
        assertTrue(mixed[0] > 0)
        assertTrue(mixed[0] > mixed[2])
    }

    // ---------- Sources ----------

    @Test fun sourcesLinkToHabitsAndTasksAndGoToTheBin() = runBlocking {
        val p = repo.createProject("Exams", "", 0xFF3F51B5, "Phase 1")
        val h = repo.createHabit(p.selectedPhaseId!!, "Physics", 0xFF33B679, "science")
        val t = repo.createTask(h.id, "Chapter 4", "", 60)
        val s = repo.saveSource(Source(projectId = p.id, title = "  HC Verma  ", kind = SourceKind.BOOK, url = "https://example.org/hcv"), setOf(h.id), setOf(t.id))
        assertEquals("HC Verma", s.title)
        assertEquals(setOf(h.id, t.id), db.dao().linksOfSource(s.id).map { it.targetId }.toSet())
        // Saving again with fewer links removes the dropped one.
        repo.saveSource(s, setOf(h.id), emptySet())
        assertEquals(listOf(SourceTarget.HABIT), db.dao().linksOfSource(s.id).map { it.targetType })
        repo.linkSource(s.id, SourceTarget.TASK, t.id)
        assertEquals(2, db.dao().linksOfSource(s.id).size)
        repo.unlinkSource(s.id, t.id)
        assertEquals(1, db.dao().linksOfSource(s.id).size)
        // Delete: to the recycle bin with its links kept; restore brings it back.
        repo.deleteSource(s.id)
        assertTrue(repo.trash().any { it.kind == TrashKind.SOURCE && it.id == s.id })
        repo.restoreItem(TrashKind.SOURCE, s.id)
        assertNull(db.dao().source(s.id)!!.deletedAt)
        assertEquals(1, db.dao().linksOfSource(s.id).size)
        // A source needs a title.
        assertTrue(runCatching { repo.saveSource(Source(projectId = p.id, title = " "), emptySet(), emptySet()) }.isFailure)
    }

    @Test fun backupsKeepSourcesAndSchedules() = runBlocking {
        val p = repo.createProject("Exams", "", 0xFF3F51B5, "Phase 1")
        val s = repo.saveSource(Source(projectId = p.id, title = "Lecture", kind = SourceKind.guess("https://youtu.be/x"), url = "https://youtu.be/x"), emptySet(), emptySet())
        assertEquals(SourceKind.VIDEO, s.kind)
        db.dao().upsertAiSchedule(AiSchedule(title = "Weekly review", prompt = "Review my week"))
        val snap = repo.snapshot("test")
        val json = Repository.json.encodeToString(app.focusproject.data.Snapshot.serializer(), snap)
        repo.replaceAll(Repository.json.decodeFromString(app.focusproject.data.Snapshot.serializer(), json))
        assertEquals(listOf("Lecture"), db.dao().allSources().map { it.title })
        assertEquals(listOf("Weekly review"), db.dao().aiSchedules().map { it.title })
    }

    @Test fun guessesTheKindFromALink() {
        assertEquals(SourceKind.VIDEO, SourceKind.guess("https://www.youtube.com/watch?v=abc"))
        assertEquals(SourceKind.PDF, SourceKind.guess("https://example.org/notes.pdf?dl=1"))
        assertEquals(SourceKind.ARTICLE, SourceKind.guess("https://example.org/post"))
        assertEquals(SourceKind.OTHER, SourceKind.guess("my shelf"))
    }
}
