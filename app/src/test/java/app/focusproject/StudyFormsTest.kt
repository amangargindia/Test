package app.focusproject

import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import app.focusproject.ai.AiScheduler
import app.focusproject.data.*
import app.focusproject.study.AiSettings
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.LocalMotion
import app.focusproject.ui.LocalOverlay
import app.focusproject.ui.MoveTasksDialog
import app.focusproject.ui.OverlayHost
import app.focusproject.ui.OverlayPages
import app.focusproject.ui.life.FormDialog
import app.focusproject.ui.life.Writing
import app.focusproject.ui.screens.*
import app.focusproject.ui.theme.FocusTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The pages and sheets where projects, habits, tasks, KPIs, mistakes, sources and scheduled tasks are written: each opens, keeps what is typed, and saves it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h840dp-mdpi")
class StudyFormsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<FocusApp>()
    private lateinit var vm: AppViewModel
    private lateinit var project: Project
    private lateinit var phases: List<Phase>
    private lateinit var habits: List<Habit>
    private lateinit var tasks: List<TaskItem>
    private lateinit var note: Note
    private lateinit var mistake: Mistake
    private lateinit var source: Source

    private var page by mutableStateOf<Pair<Int, @Composable () -> Unit>?>(null)
    private var step = 0

    /** A small project with a bit of everything, and an empty screen on which the forms are opened one after another. */
    private fun begin() {
        vm = AppViewModel(app); val repo = app.repo; app.prefs.linkPreviews = false
        runBlocking {
            project = repo.createProject("Board exams", "Class 12, six subjects", 0xFF3949AB, "Basics")
            val first = repo.dao.phases(project.id).single(); val maths = repo.createHabit(first.id, "Mathematics", 0xFFF4511E, "math"); val physics = repo.createHabit(first.id, "Physics", 0xFF0B8043, "science")
            repo.createPhase(project.id, "Past papers", "All papers of the last ten years", null, select = false); repo.createPhase(project.id, "Revision", "", null, select = false)
            val one = repo.createTask(maths.id, "Relations and functions", "", 90); repo.createTask(maths.id, "Matrices", "", null, listOf(Repository.DepSpec(one.id))); repo.createTask(physics.id, "Electric charges", "", 45)
            repo.setTasksDone(listOf(one.id), true)
            mistake = repo.saveMistake(Mistake(projectId = project.id, title = "Forgot to change the sign", details = "Moved a term over the equals sign and kept its sign.", lesson = "Write every step on its own line.", habitId = maths.id, taskId = one.id))
            source = repo.saveSource(Source(projectId = project.id, title = "Lecture 4: matrices", url = "https://example.com/lecture-4", kind = SourceKind.VIDEO, author = "Open lectures", description = "From minute 12: the determinant.", starred = true), setOf(maths.id), emptySet())
            note = Note(projectId = project.id, title = "Formulas", body = "# Area\n\nThe area of a circle is pi r squared.", habitId = maths.id); repo.saveNote(note)
            phases = repo.dao.phases(project.id); habits = repo.dao.habits(first.id).filter { !Repository.isReviewHabit(it.id) }; tasks = repo.dao.allTasks()
        }
        rule.setContent { FocusTheme {
            val host = remember { OverlayHost() }; val snack = remember { SnackbarHostState() }
            CompositionLocalProvider(LocalMotion provides 0f, LocalOverlay provides host) { Surface(Modifier.fillMaxSize()) {
                // What the lists read is loaded before the first of them opens.
                val a by vm.activeProject.collectAsStateWithLifecycle(); val t by vm.taskById.collectAsStateWithLifecycle(); val h by vm.habitById.collectAsStateWithLifecycle(); val s by vm.sources.collectAsStateWithLifecycle(); val m by vm.mistakes.collectAsStateWithLifecycle()
                loaded = a != null && t.isNotEmpty() && h.isNotEmpty() && s.isNotEmpty() && m.isNotEmpty()
                Box { page?.let { (n, content) -> key(n) { content() } }; OverlayPages(host, snack) }
            } }
        } }
        rule.waitUntil(30_000) { loaded }
    }
    private var loaded = false

    private fun open(content: @Composable () -> Unit) { rule.runOnUiThread { page = (page?.first ?: 0) + 1 to content }; rule.waitForIdle() }
    private fun close() { rule.runOnUiThread { page = null }; rule.waitForIdle() }
    private fun seen(text: String) = try { rule.waitUntil(15_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() } } catch (e: Throwable) { shot("FAILED"); throw AssertionError("\"$text\" is not on the screen", e) }
    private fun gone(text: String) = rule.waitUntil(15_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty() }
    private fun click(text: String) { seen(text); rule.onAllNodesWithText(text).onFirst().also { runCatching { it.performScrollTo() } }.performClick(); rule.waitForIdle() }
    private fun type(hint: String, value: String) { seen(hint); rule.onAllNodes(hasSetTextAction() and hasText(hint, substring = true)).onFirst().also { runCatching { it.performScrollTo() } }.performTextReplacement(value); rule.waitForIdle() }
    private fun beside() { rule.onAllNodesWithContentDescription("Close").onFirst().performClick(); rule.waitForIdle() }

    /** With -PlifeShots=<folder>: a picture of what is on the screen. */
    private fun shot(name: String) {
        val dir = System.getProperty("life.shots").orEmpty().ifBlank { return }
        rule.waitForIdle(); rule.runOnUiThread {
            val v = rule.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); val c = v.resources.configuration
            File(dir).mkdirs(); File(dir, "f%s%02d-%s.png".format(if (c.isNightModeActive) "y" else if (c.screenWidthDp < 380) "s" else "", step++, name)).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
    }

    // ---------- every form opens ----------

    @Test fun everyFormOpens() = everyForm()
    @Test @Config(qualifiers = "w400dp-h840dp-night-mdpi") fun everyFormOpensInTheDark() = everyForm()
    @Test @Config(qualifiers = "w340dp-h600dp-mdpi") fun everyFormOpensOnASmallPhone() = everyForm()

    private fun everyForm() {
        begin()
        fun look(name: String, vararg words: String, content: @Composable () -> Unit) { open(content); words.forEach { seen(it) }; shot(name) }
        val nothing: () -> Unit = {}
        look("project-new", "New project", "First phase") { ProjectForm(null, nothing) { _, _, _, _ -> } }
        look("project-edit", "Board exams", "Class 12") { ProjectForm(project, nothing) { _, _, _, _ -> } }
        look("phase-new", "New phase", "Past papers", "Opens after") { PhaseForm(null, phases, nothing) { _, _, _, _ -> } }
        look("phase-edit", "Edit phase", "All papers") { PhaseForm(phases[1], phases, nothing) { _, _, _, _ -> } }
        look("habit-new", "New habit", "Icon") { HabitForm(null, nothing) { _, _, _ -> } }
        look("habit-edit", "Mathematics") { HabitForm(habits[0], nothing) { _, _, _ -> } }
        look("series", "Add 10", "Chapter 1", "6 more", "Chapter 10") { SeriesForm(habits[0], tasks.first { it.title == "Matrices" }, nothing) { _, _, _, _, _, _, _, _ -> } }
        look("kpi-new", "New KPI", "A good day") { KpiForm(null, habits, null, nothing) { _, _, _, _, _, _ -> } }
        look("kpi-number", "20 pages or more", "Mathematics") { KpiForm(Kpi(projectId = project.id, habitId = habits[0].id, name = "Pages read", kind = KpiKind.NUMBER, unit = "pages", target = 20.0), habits, null, nothing) { _, _, _, _, _, _ -> } }
        look("mistake-new", "Log a mistake", "What happened") { MistakeForm(vm, null, project.id) {} }
        look("mistake-edit", "Forgot to change the sign", "Mathematics", "Relations and functions") { MistakeForm(vm, mistake, project.id) {} }
        look("source-new", "New source", "Upload a file") { SourceForm(vm, null, project.id, onDone = nothing) }
        look("source-edit", "Lecture 4", "Open lectures", "Mathematics") { SourceForm(vm, source, project.id, onDone = nothing) }
        look("schedule-new", "New scheduled task", "Next: ", "Week in review") { ScheduleForm(null, nothing) {} }
        look("schedule-days", "Pick the days") { ScheduleForm(AiSchedule(title = "Week in review", prompt = "Look at the last 7 days.", repeat = AiRepeat.WEEKLY, minuteOfDay = 19 * 60 + 30), nothing) {} }
        look("schedule-advice", "looks at yesterday") { ScheduleForm(AiSchedule(title = "Daily advice", prompt = "", kind = AiScheduler.ADVICE, minuteOfDay = 7 * 60), nothing) {} }
        look("ai-note-no-key", "Add an API key in AI writer settings first") { AiNotePage("Formulas", note.body, null, nothing, nothing) { _, _, _ -> } }
        AiSettings(app).key = "made-up"
        look("ai-note", "Write with AI", "Sends this note") { AiNotePage("Formulas", note.body, null, nothing, nothing) { _, _, _ -> } }
        AiSettings(app).key = ""
        look("ai-cards-no-key", "Set up the AI writer first") { NoteCardsPage(vm, "Formulas", note.body, false, null, habits[0].id, note.id, null, nothing, nothing) }
        look("ai-key", "Connect an AI", "Google Gemini", "Paste the key") { AiKeyDialog(AiSettings(app), nothing, nothing) }
        look("task", "Edit task", "Matrices") { TaskEditDialog(vm, project.id, habits, tasks.first { it.title == "Matrices" }, null, onClose = nothing) }

        look("sheet-reward", "Reward", "A long walk") { RewardDialog(vm, RewardSpot(RewardTarget.TASK, tasks[0].id, tasks[0].title), nothing) }
        look("sheet-break", "Why did you take a break?", "Details") { BreakReasonDialog("Why did you take a break?", null, "Resume", nothing) { _, _ -> } }
        look("sheet-study", "Study settings", "Target recall") { StudySettingsDialog(vm, nothing) }
        look("sheet-move", "Move 2 tasks to", "Physics") { MoveTasksDialog(vm, tasks.take(2).map { it.id }.toSet(), nothing, nothing) }
        look("pick-task", "Which task?", "Relations and functions", "Electric charges") { TaskPicker(vm, "Which task?", nothing) {} }
        look("pick-habit", "Which habit?", "Mathematics", "Basics") { HabitPicker(vm, "Which habit?", nothing) {} }
        look("pick-mistake", "Which mistake?", "Forgot to change the sign") { MistakePicker(vm, "Which mistake?", nothing) {} }
        look("pick-note", "Attach a note", "Formulas") { NotePicker(listOf(note), "Attach a note", nothing) {} }
        look("pick-source", "Attach sources", "Lecture 4", "New source") { SourcePicker(vm, SourceTarget.HABIT, habits[0].id, project.id, nothing) }
        close(); gone("Attach sources")
    }

    // ---------- nothing typed is lost ----------

    @Test fun aSheetThatWasWrittenInAsksBeforeItGoes() {
        begin(); var left = 0; var text by mutableStateOf("")
        val sheet: @Composable () -> Unit = { FormDialog("A thought", onDismiss = { left++; close0() }, onSave = {}) { Writing(text, { text = it }, "Write it down") } }
        // Nothing written: a tap beside it puts it away at once.
        open(sheet); seen("A thought"); beside(); gone("A thought"); assertEquals(1, left)
        open(sheet); type("Write it down", "Half a sentence"); beside()
        seen("Leave without saving?"); assertEquals("still there", 1, left); shot("ask-to-leave")
        click("Keep editing"); gone("Leave without saving?"); seen("Half a sentence")
        // What was taken back is not something to lose.
        rule.onNodeWithText("Half a sentence").performTextReplacement(""); rule.waitForIdle(); beside(); gone("A thought"); assertEquals(2, left)
        open(sheet); type("Write it down", "Another one"); beside(); click("Leave"); gone("A thought"); assertEquals(3, left)
        // The page's own Cancel is a decision, not a slip.
        text = ""; open(sheet); type("Write it down", "Again"); click("Cancel"); gone("A thought"); assertEquals(4, left)
    }
    private fun close0() { page = null }

    @Test fun aPageThatWasWrittenInAsksToo() {
        begin(); var left = 0
        open { MistakeForm(vm, null, project.id) { left++; close0() } }
        type("The mistake, in a few words", "Read the question too fast"); rule.onNodeWithContentDescription("Cancel").performClick(); rule.waitForIdle()
        seen("Leave without saving?"); click("Keep editing"); seen("Read the question too fast"); assertEquals(0, left)
        click("Log it"); rule.waitUntil(15_000) { rule.waitForIdle(); runBlocking { app.db.dao().allMistakes().any { it.title == "Read the question too fast" } } }; assertEquals(1, left)
    }

    // ---------- what is saved is what was written ----------

    @Test fun aMistakeOfATaskIsUnderItsHabitToo() {
        begin(); open { MistakeForm(vm, null, project.id, presetTask = tasks[2].id) { close0() } }
        seen("Electric charges"); seen("Physics"); type("The mistake, in a few words", "Mixed up the units"); click("Log it")
        rule.waitUntil(15_000) { rule.waitForIdle(); runBlocking { app.db.dao().allMistakes().any { it.title == "Mixed up the units" && it.taskId == tasks[2].id && it.habitId == habits[1].id } } }
    }

    @Test fun aSeriesIsShownBeforeItIsMade() {
        begin(); var made: List<Any?>? = null
        open { SeriesForm(habits[0], null, {}) { p, f, t, c, k, m, e, a -> made = listOf(p, f, t, c, k, m, e, a) } }
        type("Chapter {n}", "Paper {n}, by hand"); seen("Paper 1, by hand"); type("To", "3"); seen("Paper 3, by hand"); gone("more")
        type("From", "5"); seen("The last number must be at least the first"); rule.onNodeWithText("Add 0").assertIsNotEnabled()
        type("From", "2"); rule.onNodeWithText("Add 2").assertIsEnabled().performClick(); rule.waitForIdle()
        assertEquals(listOf("Paper {n}, by hand", 2, 3, true, DependencyCriteria.COMPLETED, 60, null, null), made)
    }

    @Test fun aKpiSaysWhatAGoodDayIs() {
        begin(); var saved: List<Any?>? = null
        open { KpiForm(null, habits, habits[1].id, {}) { n, k, neg, u, t, h -> saved = listOf(n, k, neg, u, t, h) } }
        type("Pages read", "Time on the phone"); click("A number"); click("Less is better"); type("Unit (optional)", "hours"); type("Daily limit", "1,5")
        seen("1.5 hours or less"); seen("More than 1.5 hours"); click("Save")
        assertEquals(listOf("Time on the phone", KpiKind.NUMBER, true, "hours", 1.5, habits[1].id), saved)
    }

    @Test fun aScheduledTaskBeginsFromAnIdea() {
        begin(); var saved: AiSchedule? = null
        open { ScheduleForm(null, {}) { saved = it } }
        rule.onNodeWithText("Save").assertIsNotEnabled(); click("Morning plan"); click("Some days"); seen("Pick the days"); rule.onNodeWithText("Save").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Monday").performClick(); rule.onNodeWithContentDescription("Thursday").performClick(); rule.waitForIdle(); seen("Next: "); click("Save")
        assertEquals("Morning plan", saved!!.title); assertTrue(saved!!.prompt.isNotBlank()); assertEquals(AiRepeat.WEEKLY, saved!!.repeat); assertEquals(0b1001, saved!!.days)
    }

    // ---------- the files of sources ----------

    @Test fun aFileIsNeverWrittenOverAndAnEarlierOneComesBack() = runBlocking {
        fun doc(name: String, text: String) = Uri.fromFile(File(app.cacheDir, name).apply { writeText(text) })
        fun here(name: String) = File(SourceFiles.dir(app), name)
        val repo = app.repo; val p = repo.createProject("Board exams", "", 0xFF3949AB, "Basics")
        val a = SourceFiles.copyIn(app, doc("a.txt", "first edition"), "book"); val b = SourceFiles.copyIn(app, doc("b.txt", "second edition"), "book")
        assertTrue(a.file != b.file); assertEquals("first edition", here(a.file).readText()); assertEquals("second edition", here(b.file).readText())
        // A form left without saving takes only its own copies with it.
        SourceFiles.forget(app, listOf(b.file)); assertTrue(here(a.file).exists()); assertFalse(here(b.file).exists())
        // Saved with another file: the earlier one is in the recycle bin, and putting it back keeps the later one there.
        val s = Source(id = "book", projectId = p.id, title = "The book", file = a.file, mime = "text/plain"); repo.saveSource(s, emptySet(), emptySet())
        val c = SourceFiles.copyIn(app, doc("c.txt", "third edition"), "book"); repo.saveSource(s.copy(file = c.file), emptySet(), emptySet()); app.trashBox.sourceFile(s)
        suspend fun bin() = app.db.life().allTrash().filter { it.type == TrashBox.SOURCE_FILE && it.restoredAt == null }
        assertEquals(listOf("The book"), bin().map { it.title })
        repo.restoreItem(TrashKind.OTHER, bin().single().id); assertEquals("first edition", here(repo.dao.source("book")!!.file).readText())
        assertEquals("third edition", bin().map { here(it.payload.split("|")[1]).readText() }.single())
    }

    @Test fun aSourceKeepsTheLinksThatWereNotTouched() {
        begin(); val repo = app.repo; fun links() = runBlocking { repo.dao.linksOfSource(source.id).map { it.targetId }.toSet() }
        // A link to a deleted note is not shown, and one that arrives from elsewhere while the form is open is not known to it. Both stay.
        runBlocking { val now = repo.dao.source(source.id)!!; repo.saveSource(now, setOf(habits[0].id), setOf(tasks[0].id), mistakeIds = setOf(mistake.id), noteIds = setOf(note.id)); repo.deleteNote(note.id) }
        open { SourceForm(vm, source, project.id) { close0() } }
        seen("Mathematics"); assertTrue(rule.onAllNodesWithText("Formulas").fetchSemanticsNodes().isEmpty()); runBlocking { repo.linkSource(source.id, SourceTarget.TASK, tasks[2].id) }
        rule.onNodeWithText("Mathematics").also { it.performScrollTo() }.performClick(); rule.waitForIdle(); click("Save"); gone("Lecture 4")
        rule.waitUntil(15_000) { rule.waitForIdle(); habits[0].id !in links() }; assertEquals(setOf(tasks[0].id, tasks[2].id, mistake.id, note.id), links())
    }

    @Test fun onlyTheBeginningOfABigFileIsRead() {
        var given = 0L
        val big = object : java.io.InputStream() {
            override fun read(): Int { given++; return 65 }
            override fun read(b: ByteArray, off: Int, len: Int): Int { b.fill(65, off, off + len); given += len; return len }
        }
        assertEquals(3_000_000, big.upTo(3_000_000).size); assertTrue(given < 3_100_000); assertEquals("abc", "abc".byteInputStream().upTo(10).decodeToString())
    }
}
