package app.focusproject.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import app.focusproject.data.BreakReason
import app.focusproject.data.Habit
import app.focusproject.data.Phase
import app.focusproject.data.Project
import app.focusproject.data.SegmentRow
import app.focusproject.data.SegmentType
import app.focusproject.data.TaskItem
import app.focusproject.data.TaskStatus
import app.focusproject.stats.Stats
import app.focusproject.stats.StatsResult
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Routes
import app.focusproject.ui.asColor
import app.focusproject.ui.formatDate
import app.focusproject.ui.formatDay
import app.focusproject.ui.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters

private data class Film(
    val project: Project,
    val phases: List<Pair<Phase, StatsResult>>,
    val habits: List<Pair<Habit, Long>>,
    val total: StatsResult,
    val longestStreak: Int,
    val bestWeek: Pair<java.time.LocalDate, Long>?,
    val credits: List<Pair<TaskItem, Long>>,
    val start: Long,
    val end: Long,
)

private const val SCENES = 7
private val Gold = Color(0xFFE8D9A8)
private val Dim = Color(0xFF9A9A9A)

/**
 * The project's ending, played like the end of a film: letterboxed, slow fades, real numbers,
 * narrated by the app's voice. Tap to move to the next scene.
 */
@Composable
fun CinematicScreen(vm: AppViewModel, nav: NavHostController, projectId: String) {
    val film by produceState<Film?>(null, projectId) { value = load(vm, projectId) }
    var scene by remember { mutableIntStateOf(0) }
    var replay by remember { mutableIntStateOf(0) }
    BackHandler { vm.app.speaker.stop(); nav.navigate(Routes.HOME) { popUpTo(0) } }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(remember { MutableInteractionSource() }, null) { if (scene < SCENES - 1) scene++ },
        contentAlignment = Alignment.Center,
    ) {
        val f = film ?: return@Box
        LaunchedEffect(scene, replay) {
            narrate(vm, f, scene)
            val hold = when (scene) {
                0 -> 6000L
                1 -> 9000L
                2 -> 4500L * f.phases.size.coerceAtLeast(1)
                3 -> 7000L
                4 -> 9000L
                5 -> 4000L + 1400L * f.credits.size.coerceAtMost(40)
                else -> Long.MAX_VALUE
            }
            delay(hold)
            if (scene < SCENES - 1) scene++
        }
        // 2.39:1 letterbox frame
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val landscape = maxWidth > maxHeight
            Box(
                Modifier.fillMaxWidth().then(if (landscape) Modifier.aspectRatio(2.39f) else Modifier.height(maxHeight * 0.72f)),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = scene to replay,
                    transitionSpec = { fadeIn(tween(1400)) togetherWith fadeOut(tween(900)) },
                    label = "scene",
                ) { (s, _) ->
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        when (s) {
                            0 -> TitleCard(f)
                            1 -> NumbersCard(f)
                            2 -> ChaptersCard(f)
                            3 -> CastCard(f)
                            4 -> HighlightsCard(f)
                            5 -> Credits(f)
                            else -> FinalFrame(f, onReplay = { scene = 0; replay++ }, onDone = { nav.navigate(Routes.HOME) { popUpTo(0) } })
                        }
                    }
                }
            }
        }
    }
}

private suspend fun load(vm: AppViewModel, projectId: String): Film? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
    val dao = vm.repo.dao
    val project = dao.project(projectId) ?: return@withContext null
    val phases = dao.phases(projectId)
    val rows: List<SegmentRow> = dao.observeRowsOf(projectId, 0, Long.MAX_VALUE).first()
    val sessions = dao.sessionsOfProject(projectId)
    val reviews = dao.allReviews().associateBy { it.sessionId }
    val window = Stats.spanOf(rows, System.currentTimeMillis())
    val total = Stats.compute(rows, sessions, reviews, window)
    val habits = dao.allHabits().associateBy { it.id }
    // Habits with the same name across phases are the same character.
    val habitTotals = total.byHabit.mapNotNull { (id, ms) -> habits[id]?.let { it to ms } }
        .groupBy { it.first.name }.map { (_, list) -> list.first().first to list.sumOf { it.second } }.sortedByDescending { it.second }
    val phaseStats = phases.map { ph ->
        val pr = rows.filter { it.phaseId == ph.id }
        ph to Stats.compute(pr, sessions, reviews, Stats.spanOf(pr, System.currentTimeMillis()))
    }
    val weeks = total.byDay.groupBy { it.first.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
        .map { (w, d) -> w to d.sumOf { it.second } }.maxByOrNull { it.second }?.takeIf { it.second > 0 }
    val taskTime = total.byTask.toMap()
    val credits = dao.allTasksOfProject(projectId).filter { it.deletedAt == null && it.status == TaskStatus.DONE }
        .map { it to (taskTime[it.id] ?: 0L) }.sortedBy { it.first.completedAt ?: 0 }
    Film(
        project, phaseStats, habitTotals, total, Stats.streaks(rows, off = app.focusproject.data.OffDays.load(vm.app.prefs).keys).second, weeks, credits,
        start = rows.minOfOrNull { it.startedAt } ?: project.createdAt,
        end = project.completedAt ?: System.currentTimeMillis(),
    )
}

private fun narrate(vm: AppViewModel, f: Film, scene: Int) {
    val sp = vm.app.speaker
    val hours = f.total.focusMs / 3_600_000
    when (scene) {
        0 -> sp.say(f.project.name + ".", force = true)
        1 -> sp.say("$hours hours of deep work. ${f.total.sessionCount} sessions, across ${f.total.activeDays} days.", force = true)
        2 -> sp.say("It was told in ${f.phases.size} chapters.", force = true)
        3 -> f.habits.firstOrNull()?.let { sp.say("Starring ${f.habits.joinToString(", ") { it.first.name }}.", force = true) }
        4 -> sp.say("The longest session lasted ${f.total.longestSessionMs / 60_000} minutes.", force = true)
        5 -> {}
        else -> sp.say("This project is complete. Well done.", force = true)
    }
}

@Composable
private fun FadeLine(text: String, delayMs: Int, style: androidx.compose.ui.text.TextStyle, color: Color = Color.White) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(delayMs.toLong()); a.animateTo(1f, tween(1600, easing = FastOutSlowInEasing)) }
    Text(text, Modifier.alpha(a.value).padding(vertical = 6.dp), style = style, color = color, textAlign = TextAlign.Center)
}

private val serif = FontFamily.Serif

@Composable
private fun TitleCard(f: Film) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FadeLine(f.project.name, 300, MaterialTheme.typography.displaySmall.copy(fontFamily = serif, letterSpacing = 2.sp))
        FadeLine("${formatDate(f.start)}  to  ${formatDate(f.end)}", 2200, MaterialTheme.typography.titleMedium.copy(letterSpacing = 3.sp), Dim)
    }
}

@Composable
private fun CountUp(target: Long, label: String, format: (Long) -> String, delayMs: Int) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(delayMs.toLong()); a.animateTo(1f, tween(2600, easing = FastOutSlowInEasing)) }
    Column(Modifier.alpha((a.value * 3).coerceAtMost(1f)).padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(format((target * a.value).toLong()), style = MaterialTheme.typography.displaySmall.copy(fontFamily = serif), color = Gold)
        Text(label.uppercase(), style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 3.sp), color = Dim)
    }
}

@Composable
private fun NumbersCard(f: Film) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        CountUp(f.total.focusMs, "hours of focus", { "%.1f".format(it / 3_600_000.0) }, 200)
        Row(horizontalArrangement = Arrangement.Center) {
            CountUp(f.total.sessionCount.toLong(), "sessions", { it.toString() }, 1400)
            CountUp(f.total.activeDays.toLong(), "days", { it.toString() }, 2200)
            CountUp(f.longestStreak.toLong(), "day streak", { it.toString() }, 3000)
        }
    }
}

@Composable
private fun ChaptersCard(f: Film) {
    var i by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (i < f.phases.size - 1) { delay(4500); i++ } }
    AnimatedContent(i, transitionSpec = { fadeIn(tween(1200)) togetherWith fadeOut(tween(800)) }, label = "chapter") { idx ->
        val (ph, st) = f.phases.getOrNull(idx) ?: return@AnimatedContent
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("CHAPTER ${idx + 1}", style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 6.sp), color = Dim)
            Text(ph.name, style = MaterialTheme.typography.headlineLarge.copy(fontFamily = serif), color = Color.White, textAlign = TextAlign.Center)
            Text("${formatDuration(st.focusMs)} of focus  ·  ${st.sessionCount} sessions", style = MaterialTheme.typography.titleMedium, color = Gold)
            st.bestDay?.let { Text("Best day: ${formatDay(it.first)}", style = MaterialTheme.typography.bodyMedium, color = Dim) }
        }
    }
}

@Composable
private fun CastCard(f: Film) {
    val max = f.habits.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FadeLine("STARRING", 0, MaterialTheme.typography.labelLarge.copy(letterSpacing = 6.sp), Dim)
        f.habits.take(6).forEachIndexed { i, (h, ms) ->
            val size = 18 + (16 * ms / max).toInt()
            FadeLine("${h.name}  ${formatDuration(ms)}", 600 + i * 700,
                MaterialTheme.typography.titleLarge.copy(fontFamily = serif, fontSize = size.sp), h.color.asColor().copy(alpha = 0.95f))
        }
    }
}

@Composable
private fun HighlightsCard(f: Film) {
    val t = f.total
    val topReason = t.breakReasons.firstOrNull()?.let { app.focusproject.data.BreakReasons.label(it.first) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FadeLine("HIGHLIGHTS", 0, MaterialTheme.typography.labelLarge.copy(letterSpacing = 6.sp), Dim)
        val body = MaterialTheme.typography.titleMedium.copy(fontFamily = serif)
        FadeLine("Longest session: ${formatDuration(t.longestSessionMs)}", 800, body)
        f.bestWeek?.let { FadeLine("Strongest week: from ${formatDay(it.first)}, ${formatDuration(it.second)}", 2000, body) }
        t.goalRate?.let { FadeLine("Goals met: ${(it * 100).toInt()}%", 3200, body) }
        FadeLine("Focus ratio: ${(t.focusRatio * 100).toInt()}%", 4400, body)
        topReason?.let { FadeLine("Most common break: $it", 5600, body, Dim) }
    }
}

@Composable
private fun Credits(f: Film) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val h = maxHeight
        val y = remember { Animatable(0f) }
        val lines = f.credits.size + 6
        LaunchedEffect(Unit) {
            y.animateTo(1f, tween((4000 + 1400 * f.credits.size.coerceAtMost(40)), easing = LinearEasing))
        }
        Column(
            Modifier.fillMaxWidth().graphicsLayer { translationY = (h.toPx()) - y.value * (h.toPx() + lines * 34.dp.toPx()) },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("CREDITS", style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 6.sp), color = Dim)
            Box(Modifier.height(24.dp))
            if (f.credits.isEmpty()) Text("Every unfinished task is a sequel.", color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontFamily = serif))
            f.credits.forEach { (task, ms) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.Center) {
                    Text(task.title, Modifier.weight(1f), textAlign = TextAlign.End, color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontFamily = serif))
                    Box(Modifier.width(24.dp))
                    Text(if (ms > 0) formatDuration(ms) else "", Modifier.weight(1f), color = Dim, style = MaterialTheme.typography.titleMedium)
                }
            }
            Box(Modifier.height(32.dp))
            Text("Written, directed and performed by you", color = Gold, style = MaterialTheme.typography.titleMedium.copy(fontFamily = serif))
        }
    }
}

@Composable
private fun FinalFrame(f: Film, onReplay: () -> Unit, onDone: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FadeLine("The End", 400, MaterialTheme.typography.displayMedium.copy(fontFamily = serif, fontWeight = FontWeight.Light))
        FadeLine(formatDuration(f.total.focusMs) + " well spent", 2000, MaterialTheme.typography.titleMedium.copy(letterSpacing = 2.sp), Gold)
        val a = remember { Animatable(0f) }
        LaunchedEffect(Unit) { delay(3500); a.animateTo(1f, tween(1200)) }
        Row(Modifier.alpha(a.value).padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onReplay) { Text("Replay", color = Color.White) }
            OutlinedButton(onClick = onDone) { Text("Done", color = Color.White) }
        }
    }
}
