package app.focusproject.widget

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.ButtonDefaults
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionSendBroadcast
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.color.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.focusproject.FocusApp
import app.focusproject.MainActivity
import app.focusproject.R
import app.focusproject.data.SegmentType
import app.focusproject.data.SessionMode
import app.focusproject.data.SessionState
import app.focusproject.data.TaskStatus
import app.focusproject.data.Unlocks
import app.focusproject.stats.Period
import app.focusproject.stats.Stats
import app.focusproject.timer.TimerActionReceiver
import app.focusproject.ui.Routes
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Refreshes every widget shortly after data changes (several quick changes cause one refresh). */
object WidgetUpdater {
    private var job: Job? = null

    fun request(app: FocusApp, delayMs: Long = 1500) {
        synchronized(this) {
            job?.cancel()
            job = app.appScope.launch {
                delay(delayMs)
                runCatching {
                    TimerWidget().updateAll(app)
                    TodayWidget().updateAll(app)
                    TasksWidget().updateAll(app)
                }
            }
        }
    }
}

private fun app(context: Context) = context.applicationContext as FocusApp

private fun openApp(context: Context, route: String? = null, timer: Boolean = false, resume: Boolean = false, end: Boolean = false): Action =
    actionStartActivity(Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        route?.let { putExtra(MainActivity.EXTRA_ROUTE, it) }
        if (timer) putExtra(MainActivity.EXTRA_OPEN_TIMER, true)
        putExtra(MainActivity.EXTRA_RESUME, resume)
        putExtra(MainActivity.EXTRA_END, end)
        // Distinct data so each button keeps its own pending intent.
        data = android.net.Uri.parse("focus://widget/${route ?: ""}/$timer/$resume/$end")
    })

/** Widget colours follow the active project's colour, like the app. */
private suspend fun colors(context: Context): ColorProviders? {
    val a = app(context)
    val seed = a.repo.dao.activeProject()?.color?.takeIf { a.prefs.useProjectColor } ?: return null
    val c = Color(seed.toInt())
    return androidx.glance.material3.ColorProviders(
        light = dynamicColorScheme(c, false, style = PaletteStyle.Fidelity),
        dark = dynamicColorScheme(c, true, style = PaletteStyle.Fidelity),
    )
}

@Composable
private fun Themed(colors: ColorProviders?, content: @Composable () -> Unit) =
    if (colors != null) GlanceTheme(colors = colors, content = content) else GlanceTheme(content = content)

private fun fmt(ms: Long): String {
    val m = ms / 60_000
    return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
}

@Composable
private fun Card(modifier: GlanceModifier = GlanceModifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(20.dp).padding(14.dp)) { content() }
}

private fun isDark(context: Context) =
    (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

private suspend fun todayFocus(a: FocusApp, now: Long): Long {
    val w = Stats.window(Period.DAY, LocalDate.now())
    val rows = a.repo.dao.observeSegmentRows(w.from, w.to).first()
    return rows.filter { it.type == SegmentType.FOCUS }.sumOf { minOf(it.endedAt ?: now, w.to) - maxOf(it.startedAt, w.from) }.coerceAtLeast(0)
}

// =============================== Timer ===============================

class TimerWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(120.dp, 60.dp), DpSize(250.dp, 110.dp)))

    private data class State(
        val running: Boolean, val onBreak: Boolean, val task: String, val habit: String, val color: Color?,
        val goal: String, val base: Long, val countDown: Boolean, val today: Long, val lastTaskId: String?, val lastTask: String?,
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val a = app(context)
        val dao = a.repo.dao
        val now = System.currentTimeMillis()
        val s = dao.runningSession()
        val state = if (s != null) {
            val task = dao.task(s.taskId)
            val habit = dao.habit(s.habitId)
            val open = dao.openSegment(s.id)
            val inSegment = now - (open?.startedAt ?: now)
            val onBreak = s.state == SessionState.BREAK
            val pomodoro = s.mode == SessionMode.POMODORO
            // Pomodoro counts down the current block; a stopwatch counts total focus up; a break counts up.
            val (elapsed, countDown) = when {
                onBreak && pomodoro && s.breakMinutes != null -> -(s.breakMinutes * 60_000L - inSegment) to true
                onBreak -> inSegment to false
                pomodoro && s.focusMinutes != null -> -(s.focusMinutes * 60_000L - inSegment) to true
                else -> (s.focusMs + inSegment) to false
            }
            State(true, onBreak, task?.title ?: "Task", habit?.name ?: "", habit?.color?.let { Color(it.toInt()) }, s.goal,
                SystemClock.elapsedRealtime() - elapsed, countDown, todayFocus(a, now), null, null)
        } else {
            val last = a.repo.dao.observeSessions().first().firstOrNull()
            val lastTask = last?.let { dao.task(it.taskId) }?.takeIf { it.deletedAt == null && it.status != TaskStatus.DONE }
            State(false, false, "", "", null, "", 0, false, todayFocus(a, now), lastTask?.id, lastTask?.title)
        }
        val colors = colors(context)
        val textArgb = (if (isDark(context)) Color(0xFFECECEC) else Color(0xFF1B1B1F)).toArgb()
        provideContent {
            Themed(colors) {
                val wide = LocalSize.current.width >= 240.dp
                Card(GlanceModifier.clickable(openApp(context, timer = state.running, route = if (state.running) null else Routes.HOME))) {
                    if (state.running) Column(GlanceModifier.fillMaxSize()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(GlanceModifier.size(10.dp).cornerRadius(5.dp).background(ColorProvider(state.color ?: Color.Gray))) {}
                            Spacer(GlanceModifier.width(8.dp))
                            Text(if (state.onBreak) "On break" else state.task, maxLines = 1,
                                style = TextStyle(color = GlanceTheme.colors.onSurface, fontWeight = FontWeight.Medium, fontSize = 14.sp))
                        }
                        AndroidRemoteViews(RemoteViews(context.packageName, R.layout.widget_chronometer).apply {
                            setChronometer(R.id.chrono, state.base, null, true)
                            setChronometerCountDown(R.id.chrono, state.countDown)
                            setTextColor(R.id.chrono, textArgb)
                        })
                        if (wide && state.goal.isNotBlank()) Text("Goal: ${state.goal}", maxLines = 1,
                            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
                        Spacer(GlanceModifier.defaultWeight())
                        Row(GlanceModifier.fillMaxWidth()) {
                            if (state.onBreak) Button("Resume", openApp(context, timer = true, resume = true), colors = primaryButton())
                            else Button("Break", actionSendBroadcast(Intent(context, TimerActionReceiver::class.java).setAction(TimerActionReceiver.ACTION_BREAK)), colors = primaryButton())
                            Spacer(GlanceModifier.width(8.dp))
                            Button("End", openApp(context, timer = true, end = true), colors = secondaryButton())
                        }
                    } else Column(GlanceModifier.fillMaxSize()) {
                        Text("Ready to focus", style = TextStyle(color = GlanceTheme.colors.onSurface, fontWeight = FontWeight.Medium, fontSize = 14.sp))
                        Text("Today ${fmt(state.today)}", style = TextStyle(color = GlanceTheme.colors.onSurface, fontWeight = FontWeight.Bold, fontSize = 26.sp))
                        Spacer(GlanceModifier.defaultWeight())
                        if (state.lastTaskId != null) Button(if (wide) "Start ${state.lastTask}" else "Start",
                            openApp(context, route = Routes.start(state.lastTaskId)), colors = primaryButton(), maxLines = 1)
                        else Button("Open", openApp(context, route = Routes.PLAN), colors = primaryButton())
                    }
                }
            }
        }
    }
}

@Composable private fun primaryButton() = ButtonDefaults.buttonColors(backgroundColor = GlanceTheme.colors.primary, contentColor = GlanceTheme.colors.onPrimary)
@Composable private fun secondaryButton() = ButtonDefaults.buttonColors(backgroundColor = GlanceTheme.colors.secondaryContainer, contentColor = GlanceTheme.colors.onSecondaryContainer)

class TimerWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = TimerWidget() }

// =============================== Today ===============================

class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val a = app(context)
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val w = app.focusproject.stats.Window(Stats.window(Period.DAY, today.minusDays(6)).from, Stats.window(Period.DAY, today).to, today.minusDays(6), today)
        val rows = a.repo.dao.observeSegmentRows(w.from, w.to).first()
        val allRows = a.repo.dao.observeSegmentRows(0, Long.MAX_VALUE).first()
        val sessions = a.repo.dao.observeSessions().first()
        val reviews = a.repo.dao.observeReviews().first().associateBy { it.sessionId }
        val week = Stats.compute(rows, sessions, reviews, w, now)
        val todayMs = week.byDay.lastOrNull()?.second ?: 0
        val streak = Stats.streaks(allRows, today, now).first
        val todaySessions = sessions.count { it.startedAt >= Stats.window(Period.DAY, today).from }
        val colors = colors(context)
        provideContent {
            Themed(colors) {
                val tall = LocalSize.current.height >= 150.dp
                Card(GlanceModifier.clickable(openApp(context, route = Routes.STATS))) {
                    Column(GlanceModifier.fillMaxSize()) {
                        Text("Today", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
                        Text(fmt(todayMs), style = TextStyle(color = GlanceTheme.colors.onSurface, fontWeight = FontWeight.Bold, fontSize = 30.sp))
                        Text("$todaySessions session${if (todaySessions == 1) "" else "s"}  ·  streak $streak d" +
                            (week.goalRate?.let { "  ·  goals ${(it * 100).toInt()}%" } ?: ""), maxLines = 1,
                            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
                        if (tall) {
                            Spacer(GlanceModifier.defaultWeight())
                            val max = (week.byDay.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1L)
                            val barArea = 48
                            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                                week.byDay.forEach { (d, ms) ->
                                    Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                                        val h = (barArea * ms / max).toInt().coerceAtLeast(if (ms > 0) 3 else 1)
                                        Box(GlanceModifier.width(14.dp).height(h.dp).cornerRadius(4.dp)
                                            .background(if (d == today) GlanceTheme.colors.primary else GlanceTheme.colors.secondary)) {}
                                        Text(d.dayOfWeek.name.take(1), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 10.sp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = TodayWidget() }

// =============================== Tasks ===============================

class TasksWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    private data class Item(val id: String, val title: String, val habit: String, val color: Color, val ms: Long)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val a = app(context)
        val dao = a.repo.dao
        val project = dao.activeProject()
        val phase = project?.selectedPhaseId?.let { dao.phase(it) }
        val habits = phase?.let { dao.habits(it.id) } ?: emptyList()
        val all = project?.let { dao.allTasksOfProject(it.id) }?.filter { it.deletedAt == null } ?: emptyList()
        val times = dao.taskTimes().associateBy { it.taskId }
        val locks = Unlocks.locks(all, dao.dependencies(), times)
        val running = dao.runningSession()?.taskId
        val items = habits.flatMap { h ->
            all.filter { it.habitId == h.id && it.status != TaskStatus.DONE && it.id !in locks }.sortedBy { it.sortOrder }
                .map { Item(it.id, it.title, h.name, Color(h.color.toInt()), times[it.id]?.focusMs ?: 0) }
        }
        val waiting = all.count { it.id in locks && it.phaseId == phase?.id }
        val colors = colors(context)
        provideContent {
            Themed(colors) {
                Card {
                    Column(GlanceModifier.fillMaxSize()) {
                        Row(GlanceModifier.fillMaxWidth().clickable(openApp(context, route = Routes.PLAN)), verticalAlignment = Alignment.CenterVertically) {
                            Column(GlanceModifier.defaultWeight()) {
                                Text(phase?.name ?: "No phase", maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurface, fontWeight = FontWeight.Bold, fontSize = 16.sp))
                                Text("${items.size} open" + if (waiting > 0) ", $waiting up next" else "", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
                            }
                        }
                        Spacer(GlanceModifier.height(8.dp))
                        if (items.isEmpty()) Text("Nothing open. Add tasks in Plan.", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp))
                        LazyColumn {
                            items(items, itemId = { it.id.hashCode().toLong() }) { t ->
                                Row(GlanceModifier.fillMaxWidth().padding(vertical = 6.dp)
                                    .clickable(openApp(context, route = if (t.id == running) null else Routes.start(t.id), timer = t.id == running)),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Box(GlanceModifier.size(10.dp).cornerRadius(5.dp).background(ColorProvider(t.color))) {}
                                    Spacer(GlanceModifier.width(10.dp))
                                    Column(GlanceModifier.defaultWeight()) {
                                        Text(t.title, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp))
                                        Text(t.habit + if (t.id == running) "  ·  running" else "", maxLines = 1,
                                            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp))
                                    }
                                    if (t.ms > 0) Text(fmt(t.ms), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

class TasksWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = TasksWidget() }
