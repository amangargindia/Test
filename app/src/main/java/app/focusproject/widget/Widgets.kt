package app.focusproject.widget

import app.focusproject.life.LifeText
import app.focusproject.life.LifePlan
import app.focusproject.data.quietly
import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionSendBroadcast
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.components.CircleIconButton
import androidx.glance.appwidget.components.FilledButton
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.color.ColorProviders
import androidx.glance.currentState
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
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.focusproject.FocusApp
import app.focusproject.MainActivity
import app.focusproject.R
import app.focusproject.data.GoalOutcome
import app.focusproject.data.LifeKind
import app.focusproject.data.OffDays
import app.focusproject.data.RewardTarget
import app.focusproject.data.SegmentType
import app.focusproject.data.SessionMode
import app.focusproject.data.SessionState
import app.focusproject.data.TaskItem
import app.focusproject.data.TaskStatus
import app.focusproject.data.Unlocks
import app.focusproject.life.LifeLogic
import app.focusproject.life.TimeBlocks
import app.focusproject.power.Awake
import app.focusproject.power.Changes
import app.focusproject.power.WorkLog
import app.focusproject.reminders.DueReminders
import app.focusproject.stats.FocusFacts
import app.focusproject.stats.Period
import app.focusproject.stats.Stats
import app.focusproject.study.StudyQueue
import app.focusproject.timer.TimerActionReceiver
import app.focusproject.ui.Routes
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/*
 * Home screen widgets. Each one loads its data inside the widget and reloads when [VERSION] in its
 * state changes, so a tick, a grade or a timer change shows at once without opening the app.
 */

private val VERSION = longPreferencesKey("version")

/**
 * Keeps the home screen widgets up to date without ever waking the phone. A change refreshes only the widgets that are on
 * the home screen and show that kind of data, several quick changes together; while Focus itself is open nobody sees the
 * home screen, so that waits until it is left. A new day is noticed by an alarm that waits for the phone to be in use.
 */
object WidgetUpdater {
    private var job: Job? = null
    private val waiting = mutableSetOf<String>()

    private class Kind(val receiver: Class<out GlanceAppWidgetReceiver>, val shows: Set<String>, val widget: () -> GlanceAppWidget)
    /** The project's colour, which every widget takes on, or a setting. */
    const val LOOK = "look"
    private val study = setOf(Changes.STUDY, Changes.NOTES, LOOK); private val life = setOf(Changes.LIFE, LOOK)
    private val all = listOf(
        Kind(TimerWidgetReceiver::class.java, study) { TimerWidget() }, Kind(TodayWidgetReceiver::class.java, study) { TodayWidget() },
        Kind(TasksWidgetReceiver::class.java, study) { TasksWidget() }, Kind(CardsWidgetReceiver::class.java, study) { CardsWidget() },
        Kind(CalendarWidgetReceiver::class.java, study) { CalendarWidget() }, Kind(QuickWidgetReceiver::class.java, setOf(LOOK)) { QuickWidget() },
        Kind(WalletWidgetReceiver::class.java, life) { WalletWidget() }, Kind(QuoteWidgetReceiver::class.java, life) { QuoteWidget() },
        Kind(LifeTodayWidgetReceiver::class.java, life) { LifeTodayWidget() }, Kind(NotesWidgetReceiver::class.java, life) { NotesWidget() },
    )

    private fun placed(context: Context, k: Kind) = runCatching { AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, k.receiver)).isNotEmpty() }.getOrDefault(false)

    fun request(app: FocusApp, what: Set<String>, delayMs: Long = 1200) = synchronized(this) {
        waiting += what
        if (Awake.app.value) return@synchronized
        job?.cancel()
        job = app.appScope.launch { delay(delayMs); flush(app) }
    }

    /** Refreshes what has been waiting. */
    suspend fun flush(app: FocusApp) {
        val what = synchronized(this) { waiting.toSet().also { waiting.clear() } }
        if (what.isNotEmpty()) refresh(app) { k -> k.shows.any { it in what } }
    }

    suspend fun refreshAll(context: Context) = refresh(context) { true }

    private suspend fun refresh(context: Context, wanted: (Kind) -> Boolean) {
        val todo = all.filter { wanted(it) && placed(context, it) }
        if (todo.isEmpty()) return
        app(context).workLog.time(WorkLog.WIDGETS) { todo.forEach { runCatching { refresh(context, it.widget()) } } }
        app(context).prefs.widgetsAt = System.currentTimeMillis()
    }

    suspend fun refresh(context: Context, widget: GlanceAppWidget) {
        GlanceAppWidgetManager(context).getGlanceIds(widget.javaClass).forEach { id -> refresh(context, widget, id) }
    }

    suspend fun refresh(context: Context, widget: GlanceAppWidget, id: GlanceId) {
        updateAppWidgetState(context, id) { it[VERSION] = (it[VERSION] ?: 0L) + 1 }
        widget.update(context, id)
    }

    fun start(app: FocusApp) {
        newDay(app)
        // The phone is taken up again: a widget that is an hour old says "today" and "overdue" by what is true now.
        app.appScope.launch { Awake.screen.drop(1).collect { on -> if (on && System.currentTimeMillis() - app.prefs.widgetsAt > 3_600_000L) { delay(800); if (!Awake.app.value) refreshAll(app) } } }
    }

    /** Midnight, when a widget is on the home screen: an alarm that does not wake the phone, but goes off when it is next in use. */
    fun newDay(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(context, 4440, Intent(context, NewDayReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (all.none { placed(context, it) }) return am.cancel(pi)
        am.set(AlarmManager.RTC, startOfDay(LocalDate.now().plusDays(1)) + 30_000, pi)
    }
}

/** A new day began: the widgets say so, and the next midnight is set. */
class NewDayReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync(); val a = app(context)
        a.appScope.launch { try { runCatching { WidgetUpdater.refreshAll(a) } } finally { runCatching { WidgetUpdater.newDay(a) }; pending.finish() } }
    }
}

/** Every Focus widget: once one is on the home screen, midnight matters. */
abstract class FocusWidgetReceiver : GlanceAppWidgetReceiver() {
    override fun onEnabled(context: Context) { super.onEnabled(context); runCatching { WidgetUpdater.newDay(context) } }
}

/** Loads data for a widget, again whenever the widget's version changes. Null while loading. */
@Composable
private fun <T> rememberWidgetData(load: suspend () -> T): T? {
    val version = currentState(VERSION) ?: 0L
    val data by produceState<T?>(null, version) { value = quietly("widget") { load() } }
    return data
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
        data = android.net.Uri.parse("focus://widget/${android.net.Uri.encode(route ?: "")}/$timer/$resume/$end")
    })

private fun breakAction(context: Context) =
    actionSendBroadcast(Intent(context, TimerActionReceiver::class.java).setAction(TimerActionReceiver.ACTION_BREAK))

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

private fun isDark(context: Context) =
    (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

private fun startOfDay(d: LocalDate) = d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

// ------------------------------- building blocks -------------------------------

@Composable
private fun Panel(modifier: GlanceModifier = GlanceModifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(24.dp).padding(14.dp)) { content() }
}

@Composable
private fun Icon(res: Int, tint: ColorProvider = GlanceTheme.colors.onSurfaceVariant, size: Int = 16, description: String? = null) =
    Image(ImageProvider(res), description, GlanceModifier.size(size.dp), colorFilter = ColorFilter.tint(tint))

@Composable
private fun Label(text: String, size: TextUnit = 12.sp, color: ColorProvider = GlanceTheme.colors.onSurfaceVariant, bold: Boolean = false, lines: Int = 1, modifier: GlanceModifier = GlanceModifier) =
    Text(text, modifier, maxLines = lines, style = TextStyle(color = color, fontSize = size, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal))

@Composable
private fun Title(text: String, size: TextUnit = 15.sp, modifier: GlanceModifier = GlanceModifier) =
    Text(text, modifier, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = size, fontWeight = FontWeight.Medium))

@Composable
private fun Dot(color: Color?, size: Int = 10) =
    Box(GlanceModifier.size(size.dp).cornerRadius((size / 2).dp).background(ColorProvider(color ?: Color.Gray))) {}

/** A small rounded chip: icon and text, used for due, cards and rewards. */
@Composable
private fun Chip(icon: Int, text: String, action: Action, tint: ColorProvider = GlanceTheme.colors.onSecondaryContainer, bg: ColorProvider = GlanceTheme.colors.secondaryContainer) {
    Row(GlanceModifier.background(bg).cornerRadius(12.dp).padding(horizontal = 8.dp, vertical = 5.dp).clickable(action), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, tint, 14)
        Spacer(GlanceModifier.width(4.dp))
        Label(text, 12.sp, tint)
    }
}

@Composable
private fun Loading() = Panel { Label("Loading", 13.sp) }

// ------------------------------- shared data -------------------------------

private data class Summary(
    val todayMs: Long, val streak: Int, val sessionsToday: Int, val goalRate: Float?, val week: List<Pair<LocalDate, Long>>,
    val dueToday: Int, val overdue: Int, val cardsDue: Int, val reward: String?,
)

private suspend fun todayFocus(a: FocusApp, now: Long): Long {
    val w = Stats.window(Period.DAY, LocalDate.now())
    val rows = a.repo.dao.activeProject()?.let { a.repo.dao.observeRowsOf(it.id, w.from, w.to).first() }.orEmpty()
    return rows.filter { it.type == SegmentType.FOCUS }.sumOf { minOf(it.endedAt ?: now, w.to) - maxOf(it.startedAt, w.from) }.coerceAtLeast(0)
}

/** Cards that would be studied now: due reviews and today's share of new cards. */
private suspend fun studyQueue(a: FocusApp): StudyQueue? {
    val project = a.repo.dao.activeProject() ?: return null
    val pool = a.repo.dao.cardsOfProject(project.id)
    val newLeft = a.prefs.newCardsPerDay - a.repo.dao.newCardsStudiedSince(startOfDay(LocalDate.now()))
    return StudyQueue(pool, System.currentTimeMillis(), newLeft)
}

/** The unearned reward closest to being earned, as "text, N tasks to go". */
private suspend fun nextReward(a: FocusApp): String? {
    val project = a.repo.dao.activeProject() ?: return null
    val tasks = a.repo.dao.allTasksOfProject(project.id).filter { it.deletedAt == null }
    fun left(f: (TaskItem) -> Boolean) = tasks.count { f(it) && it.status != TaskStatus.DONE }
    return a.repo.dao.allRewards().filter { it.projectId == project.id && it.deletedAt == null && it.earnedAt == null }
        .mapNotNull { r ->
            val n = when (r.targetType) {
                RewardTarget.TASK -> left { it.id == r.targetId }
                RewardTarget.HABIT -> left { it.habitId == r.targetId }
                RewardTarget.PHASE -> left { it.phaseId == r.targetId }
                else -> left { true }
            }
            if (n == 0) null else r.text to n
        }.minByOrNull { it.second }?.let { (text, n) -> "$text, $n task${if (n == 1) "" else "s"} to go" }
}

private suspend fun summary(a: FocusApp): Summary {
    val now = System.currentTimeMillis()
    val today = LocalDate.now()
    val dao = a.repo.dao
    val w = FocusFacts.window(today, 7)
    val project = dao.activeProject()
    val pid = project?.id
    // The same numbers as on the Focus page, days off included, from this week's rows and no others.
    val facts = if (pid == null) FocusFacts() else FocusFacts.once(dao, pid, today, OffDays.load(a.prefs).keys, 7, now)
    val met = pid?.let { dao.reviewsOf(it, w.from, w.to) }.orEmpty().map { when (it.goalOutcome) { GoalOutcome.YES -> 1f; GoalOutcome.PARTLY -> 0.5f; else -> 0f } }
    val tasks = project?.let { dao.allTasksOfProject(it.id) }.orEmpty()
    val (due, overdue) = DueReminders.dueTasks(tasks, today, pid?.let { a.repo.currentLocks(it).keys }.orEmpty())
    return Summary(
        facts.todayMs, facts.streak, facts.sessionsToday, met.takeIf { it.isNotEmpty() }?.average()?.toFloat(), facts.days,
        due.size, overdue.size, studyQueue(a)?.remaining ?: 0, nextReward(a),
    )
}

// =============================== Timer ===============================

class TimerWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(120.dp, 60.dp), DpSize(250.dp, 110.dp), DpSize(250.dp, 220.dp)))

    private data class Next(val id: String, val title: String, val color: Color?)
    private data class State(
        val running: Boolean, val onBreak: Boolean, val task: String, val habit: String, val color: Color?,
        val goal: String, val base: Long, val countDown: Boolean, val today: Long, val streak: Int, val next: List<Next>,
    )

    private suspend fun load(context: Context): State {
        val a = app(context)
        val dao = a.repo.dao
        val now = System.currentTimeMillis()
        val s = dao.runningSession()
        val project = dao.activeProject()
        val all = project?.let { dao.allTasksOfProject(it.id) }?.filter { it.deletedAt == null }.orEmpty()
        val locks = Unlocks.locks(all, dao.dependencies(), dao.taskTimes().associateBy { it.taskId })
        val habits = all.map { it.habitId }.distinct().mapNotNull { dao.habit(it) }.associateBy { it.id }
        // Suggestions: the last task worked on, then overdue and due tasks, then the rest in plan order.
        val lastId = project?.let { dao.lastTaskOf(it.id) }
        val today = startOfDay(LocalDate.now())
        val next = all.filter { it.status != TaskStatus.DONE && it.id !in locks && it.id != s?.taskId && it.phaseId == project?.selectedPhaseId }
            .sortedWith(compareBy({ it.id != lastId }, { it.dueDate ?: Long.MAX_VALUE }, { it.sortOrder }))
            .take(3).map { Next(it.id, it.title, habits[it.habitId]?.color?.let { c -> Color(c.toInt()) }) }
        val streak = project?.let { Stats.streaksOf(dao.observeSpansOf(it.id).first(), LocalDate.now(), now, OffDays.load(a.prefs).keys).first } ?: 0
        if (s == null) return State(false, false, "", "", null, "", 0, false, todayFocus(a, now), streak, next)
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
        return State(true, onBreak, task?.title ?: "Task", habit?.name ?: "", habit?.color?.let { Color(it.toInt()) }, s.goal,
            SystemClock.elapsedRealtime() - elapsed, countDown, todayFocus(a, now), streak, next.filter { it.id != s.taskId })
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val colors = colors(context)
        val textArgb = (if (isDark(context)) Color(0xFFECECEC) else Color(0xFF1B1B1F)).toArgb()
        provideContent {
            Themed(colors) {
                val state = rememberWidgetData { load(context) } ?: return@Themed Loading()
                val size = LocalSize.current
                val wide = size.width >= 240.dp
                val tall = size.height >= 200.dp
                Panel(GlanceModifier.clickable(openApp(context, timer = state.running, route = if (state.running) null else Routes.HOME))) {
                    if (state.running) Column(GlanceModifier.fillMaxSize()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Dot(state.color)
                            Spacer(GlanceModifier.width(8.dp))
                            Column {
                                Title(if (state.onBreak) "On break" else state.task, 14.sp)
                                if (wide && state.habit.isNotBlank()) Label(if (state.onBreak) state.task else state.habit, 11.sp)
                            }
                        }
                        AndroidRemoteViews(RemoteViews(context.packageName, R.layout.widget_chronometer).apply {
                            setChronometer(R.id.chrono, state.base, null, true)
                            setChronometerCountDown(R.id.chrono, state.countDown)
                            setTextColor(R.id.chrono, textArgb)
                        })
                        if (wide && state.goal.isNotBlank()) Label("Goal: ${state.goal}", lines = if (tall) 2 else 1)
                        if (tall) {
                            Spacer(GlanceModifier.height(6.dp))
                            Label("Today ${fmt(state.today)}  ·  streak ${state.streak} d")
                            state.next.firstOrNull()?.let { Label("Next: ${it.title}") }
                        }
                        Spacer(GlanceModifier.defaultWeight())
                        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            if (state.onBreak) {
                                if (wide) FilledButton("Resume", openApp(context, timer = true, resume = true), icon = ImageProvider(R.drawable.ic_w_play))
                                else CircleIconButton(ImageProvider(R.drawable.ic_w_play), "Resume", openApp(context, timer = true, resume = true),
                                    backgroundColor = GlanceTheme.colors.primary, contentColor = GlanceTheme.colors.onPrimary)
                            } else {
                                if (wide) FilledButton("Break", breakAction(context), icon = ImageProvider(R.drawable.ic_w_coffee))
                                else CircleIconButton(ImageProvider(R.drawable.ic_w_coffee), "Take a break", breakAction(context),
                                    backgroundColor = GlanceTheme.colors.primary, contentColor = GlanceTheme.colors.onPrimary)
                            }
                            Spacer(GlanceModifier.width(8.dp))
                            CircleIconButton(ImageProvider(R.drawable.ic_w_stop), "End session", openApp(context, timer = true, end = true),
                                backgroundColor = GlanceTheme.colors.secondaryContainer, contentColor = GlanceTheme.colors.onSecondaryContainer)
                        }
                    } else Column(GlanceModifier.fillMaxSize()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Label("Today", 12.sp, modifier = GlanceModifier.defaultWeight())
                            Icon(R.drawable.ic_w_flame, GlanceTheme.colors.primary, 14)
                            Label(" ${state.streak} d", 12.sp, GlanceTheme.colors.primary, bold = true)
                        }
                        Label(fmt(state.today), 28.sp, GlanceTheme.colors.onSurface, bold = true)
                        if (tall && state.next.size > 1) {
                            Spacer(GlanceModifier.height(4.dp))
                            Label("Start a task", 12.sp)
                            state.next.forEach { n ->
                                Row(GlanceModifier.fillMaxWidth().padding(vertical = 4.dp).clickable(openApp(context, route = Routes.start(n.id))),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Dot(n.color, 8)
                                    Spacer(GlanceModifier.width(8.dp))
                                    Title(n.title, 13.sp, GlanceModifier.defaultWeight())
                                    Icon(R.drawable.ic_w_play, GlanceTheme.colors.primary, 18, "Start ${n.title}")
                                }
                            }
                        } else {
                            Spacer(GlanceModifier.defaultWeight())
                            val first = state.next.firstOrNull()
                            if (first != null) {
                                if (wide) FilledButton("Start ${first.title}", openApp(context, route = Routes.start(first.id)), icon = ImageProvider(R.drawable.ic_w_play), maxLines = 1)
                                else CircleIconButton(ImageProvider(R.drawable.ic_w_play), "Start ${first.title}", openApp(context, route = Routes.start(first.id)),
                                    backgroundColor = GlanceTheme.colors.primary, contentColor = GlanceTheme.colors.onPrimary)
                            } else FilledButton("Plan", openApp(context, route = Routes.PLAN))
                        }
                    }
                }
            }
        }
    }
}

class TimerWidgetReceiver : FocusWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = TimerWidget() }

// =============================== Today ===============================

class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val colors = colors(context)
        provideContent {
            Themed(colors) {
                val s = rememberWidgetData { summary(app(context)) } ?: return@Themed Loading()
                val size = LocalSize.current
                val tall = size.height >= 150.dp
                val roomy = size.height >= 230.dp
                val today = LocalDate.now()
                Panel(GlanceModifier.clickable(openApp(context, route = Routes.STATS))) {
                    Column(GlanceModifier.fillMaxSize()) {
                        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Label("Today", 12.sp, modifier = GlanceModifier.defaultWeight())
                            Icon(R.drawable.ic_w_flame, GlanceTheme.colors.primary, 14)
                            Label(" ${s.streak} day streak", 12.sp, GlanceTheme.colors.primary, bold = true)
                        }
                        Label(fmt(s.todayMs), 30.sp, GlanceTheme.colors.onSurface, bold = true)
                        Label("${s.sessionsToday} session${if (s.sessionsToday == 1) "" else "s"}" + (s.goalRate?.let { "  ·  goals met ${(it * 100).toInt()}%" } ?: ""))
                        if (tall) {
                            Spacer(GlanceModifier.height(8.dp))
                            Row {
                                if (s.dueToday + s.overdue > 0) {
                                    Chip(R.drawable.ic_w_event, if (s.overdue > 0) "${s.overdue} overdue" + (if (s.dueToday > 0) ", ${s.dueToday} due" else "") else "${s.dueToday} due today",
                                        openApp(context, route = Routes.PLAN),
                                        if (s.overdue > 0) GlanceTheme.colors.onErrorContainer else GlanceTheme.colors.onSecondaryContainer,
                                        if (s.overdue > 0) GlanceTheme.colors.errorContainer else GlanceTheme.colors.secondaryContainer)
                                    Spacer(GlanceModifier.width(6.dp))
                                }
                                if (s.cardsDue > 0) Chip(R.drawable.ic_w_cards, "${s.cardsDue} cards", openApp(context, route = Routes.study("all")))
                            }
                        }
                        if (roomy && s.reward != null) {
                            Spacer(GlanceModifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(R.drawable.ic_w_trophy, GlanceTheme.colors.tertiary, 14)
                                Label(" ${s.reward}", 12.sp)
                            }
                        }
                        if (tall) {
                            Spacer(GlanceModifier.defaultWeight())
                            val max = (s.week.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1L)
                            val barArea = if (roomy) 56 else 40
                            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                                s.week.forEach { (d, ms) ->
                                    Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                                        val h = (barArea * ms / max).toInt().coerceAtLeast(if (ms > 0) 3 else 2)
                                        Box(GlanceModifier.width(14.dp).height(h.dp).cornerRadius(4.dp)
                                            .background(if (d == today) GlanceTheme.colors.primary else GlanceTheme.colors.secondaryContainer)) {}
                                        Label(d.dayOfWeek.name.take(1), 10.sp)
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

class TodayWidgetReceiver : FocusWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = TodayWidget() }

// =============================== Tasks ===============================

private val TASK_ID = ActionParameters.Key<String>("taskId")

/** Ticks a task off from the widget, then says what it unlocked and any reward earned. */
class CompleteTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val a = app(context)
        val id = parameters[TASK_ID] ?: return
        val title = a.repo.dao.task(id)?.title ?: return
        val earned = mutableListOf<String>()
        val listen = a.appScope.launch(kotlinx.coroutines.Dispatchers.Unconfined) { a.repo.earnedRewards.collect { earned += it.reward.text } }
        val unlocked = runCatching { a.repo.setTaskStatus(id, TaskStatus.DONE) }.getOrNull().orEmpty()
        listen.cancel()
        val say = buildString {
            append("Done: $title.")
            if (unlocked.isNotEmpty()) append(" Unlocked ${unlocked.joinToString { it.title }}.")
            earned.forEach { append(" You've earned your reward: $it.") }
        }
        a.speaker.say(say)
        WidgetUpdater.flush(app(context))
    }
}

class TasksWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    private data class Item(val id: String, val title: String, val habit: String, val color: Color, val ms: Long, val due: String?, val overdue: Boolean, val running: Boolean)
    private data class State(val phase: String, val items: List<Item>, val waiting: Int, val done: Int, val total: Int)

    private suspend fun load(context: Context): State {
        val a = app(context)
        val dao = a.repo.dao
        val project = dao.activeProject()
        val phase = project?.selectedPhaseId?.let { dao.phase(it) }
        val habits = phase?.let { dao.habits(it.id) }.orEmpty().associateBy { it.id }
        val all = project?.let { dao.allTasksOfProject(it.id) }?.filter { it.deletedAt == null }.orEmpty()
        val inPhase = all.filter { it.phaseId == phase?.id }
        val times = dao.taskTimes().associateBy { it.taskId }
        val locks = Unlocks.locks(all, dao.dependencies(), times)
        val running = dao.runningSession()?.taskId
        val today = LocalDate.now()
        val start = startOfDay(today)
        val items = inPhase.filter { it.status != TaskStatus.DONE && it.id !in locks && it.habitId in habits }
            .sortedWith(compareBy({ it.id != running }, { it.dueDate ?: Long.MAX_VALUE }, { habits[it.habitId]?.sortOrder ?: 0 }, { it.sortOrder }))
            .map { t ->
                val h = habits.getValue(t.habitId)
                val due = t.dueDate?.let { d ->
                    val days = java.time.temporal.ChronoUnit.DAYS.between(today, java.time.Instant.ofEpochMilli(d).atZone(ZoneId.systemDefault()).toLocalDate())
                    when { days < 0 -> "overdue"; days == 0L -> "due today"; days == 1L -> "due tomorrow"; days < 7 -> "due in $days days"; else -> null }
                }
                Item(t.id, t.title, h.name, Color(h.color.toInt()), times[t.id]?.focusMs ?: 0, due, (t.dueDate ?: Long.MAX_VALUE) < start, t.id == running)
            }
        return State(phase?.name ?: "No phase", items, inPhase.count { it.id in locks && it.status != TaskStatus.DONE },
            inPhase.count { it.status == TaskStatus.DONE }, inPhase.size)
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val colors = colors(context)
        provideContent {
            Themed(colors) {
                val s = rememberWidgetData { load(context) } ?: return@Themed Loading()
                Panel {
                    Column(GlanceModifier.fillMaxSize()) {
                        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(GlanceModifier.defaultWeight().clickable(openApp(context, route = Routes.PLAN))) {
                                Title(s.phase, 16.sp)
                                Label("${s.items.size} open  ·  ${s.done} of ${s.total} done")
                            }
                            CircleIconButton(ImageProvider(R.drawable.ic_w_add), "Plan a task", openApp(context, route = Routes.ROADMAP),
                                backgroundColor = GlanceTheme.colors.secondaryContainer, contentColor = GlanceTheme.colors.onSecondaryContainer)
                        }
                        if (s.total > 0) {
                            Spacer(GlanceModifier.height(6.dp))
                            LinearProgressIndicator(s.done.toFloat() / s.total, GlanceModifier.fillMaxWidth().height(4.dp),
                                color = GlanceTheme.colors.primary, backgroundColor = GlanceTheme.colors.secondaryContainer)
                        }
                        Spacer(GlanceModifier.height(6.dp))
                        if (s.items.isEmpty()) Label("Nothing open. Plan tasks in the app.", 13.sp)
                        LazyColumn {
                            items(s.items, itemId = { it.id.hashCode().toLong() }) { t ->
                                Row(GlanceModifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(GlanceModifier.clickable(actionRunCallback<CompleteTaskAction>(actionParametersOf(TASK_ID to t.id))).padding(end = 8.dp)) {
                                        Icon(R.drawable.ic_w_circle, ColorProvider(t.color), 22, "Mark ${t.title} done")
                                    }
                                    Column(GlanceModifier.defaultWeight().clickable(openApp(context, route = Routes.task(t.id)))) {
                                        Title(t.title, 14.sp)
                                        Row {
                                            Label(t.habit + (if (t.ms > 0) "  ·  ${fmt(t.ms)}" else ""), 11.sp)
                                            if (t.running) Label("  ·  running", 11.sp, GlanceTheme.colors.primary, bold = true)
                                            t.due?.let { Label("  ·  $it", 11.sp, if (t.overdue) GlanceTheme.colors.error else GlanceTheme.colors.onSurfaceVariant, bold = t.overdue) }
                                        }
                                    }
                                    Box(GlanceModifier.clickable(openApp(context, route = if (t.running) null else Routes.start(t.id), timer = t.running)).padding(start = 6.dp)) {
                                        Icon(if (t.running) R.drawable.ic_w_pause else R.drawable.ic_w_play, GlanceTheme.colors.primary, 22,
                                            if (t.running) "Open the timer" else "Start ${t.title}")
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

class TasksWidgetReceiver : FocusWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = TasksWidget() }

// =============================== Flashcards ===============================

private val SHOWN = stringPreferencesKey("shownCard")
private val CARD_ID = ActionParameters.Key<String>("cardId")
private val GRADE = ActionParameters.Key<Int>("grade")

/** Turns the card over on the widget. */
class ShowAnswerAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        updateAppWidgetState(context, glanceId) { it[SHOWN] = parameters[CARD_ID] ?: "" }
        CardsWidget().update(context, glanceId)
    }
}

/** Grades the card (FSRS reschedules it) and shows the next one. */
class GradeCardAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[CARD_ID] ?: return
        runCatching { app(context).repo.reviewCard(id, parameters[GRADE] ?: 3) }
        updateAppWidgetState(context, glanceId) { it.remove(SHOWN) }
        WidgetUpdater.flush(app(context))
    }
}

class CardsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    private data class State(val cardId: String?, val front: String, val back: String, val task: String?, val remaining: Int)

    private suspend fun load(context: Context): State {
        val a = app(context)
        val q = studyQueue(a) ?: return State(null, "", "", null, 0)
        val c = q.next(System.currentTimeMillis()) ?: return State(null, "", "", null, 0)
        return State(c.id, plain(c.front), plain(c.back), c.taskId?.let { a.repo.dao.task(it)?.title }, q.remaining)
    }

    /** Cards are Markdown; the widget shows plain text. */
    private fun plain(md: String) = md.replace(Regex("""[*_`#>]+"""), "").replace(Regex("""\[([^\]]*)]\([^)]*\)"""), "$1").trim()

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val colors = colors(context)
        provideContent {
            Themed(colors) {
                val s = rememberWidgetData { load(context) } ?: return@Themed Loading()
                val shown = currentState<Preferences>()[SHOWN] == s.cardId && s.cardId != null
                val tall = LocalSize.current.height >= 170.dp
                Panel {
                    Column(GlanceModifier.fillMaxSize()) {
                        Row(GlanceModifier.fillMaxWidth().clickable(openApp(context, route = Routes.CARDS)), verticalAlignment = Alignment.CenterVertically) {
                            Icon(R.drawable.ic_w_cards, GlanceTheme.colors.primary, 16)
                            Spacer(GlanceModifier.width(6.dp))
                            Title("Flashcards", 14.sp, GlanceModifier.defaultWeight())
                            Label(if (s.remaining > 0) "${s.remaining} to study" else "", 12.sp)
                        }
                        Spacer(GlanceModifier.height(8.dp))
                        if (s.cardId == null) {
                            Label("All done for now", 18.sp, GlanceTheme.colors.onSurface, bold = true)
                            Label("New cards and reviews appear here when due.", 12.sp, lines = 2)
                        } else {
                            s.task?.let { Label(it, 11.sp, GlanceTheme.colors.primary) }
                            Label(s.front, if (tall) 17.sp else 15.sp, GlanceTheme.colors.onSurface, bold = true, lines = if (tall) 4 else 2)
                            if (shown) {
                                Spacer(GlanceModifier.height(6.dp))
                                Label(s.back, 14.sp, GlanceTheme.colors.onSurfaceVariant, lines = if (tall) 5 else 2)
                            }
                            Spacer(GlanceModifier.defaultWeight())
                            if (!shown) FilledButton("Show answer", actionRunCallback<ShowAnswerAction>(actionParametersOf(CARD_ID to s.cardId)),
                                GlanceModifier.fillMaxWidth(), icon = ImageProvider(R.drawable.ic_w_eye))
                            else Row(GlanceModifier.fillMaxWidth()) {
                                listOf(1 to "Again", 2 to "Hard", 3 to "Good", 4 to "Easy").forEachIndexed { i, (g, label) ->
                                    if (i > 0) Spacer(GlanceModifier.width(4.dp))
                                    Box(GlanceModifier.defaultWeight().height(40.dp).cornerRadius(12.dp)
                                        .background(if (g == 1) GlanceTheme.colors.errorContainer else if (g == 3) GlanceTheme.colors.primary else GlanceTheme.colors.secondaryContainer)
                                        .clickable(actionRunCallback<GradeCardAction>(actionParametersOf(CARD_ID to s.cardId, GRADE to g))),
                                        contentAlignment = Alignment.Center) {
                                        Label(label, 13.sp, when (g) { 1 -> GlanceTheme.colors.onErrorContainer; 3 -> GlanceTheme.colors.onPrimary; else -> GlanceTheme.colors.onSecondaryContainer }, bold = true)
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

class CardsWidgetReceiver : FocusWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = CardsWidget() }

// =============================== Quick actions ===============================

class QuickWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    private data class State(val cardsDue: Int, val dueTasks: Int)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val colors = colors(context)
        provideContent {
            Themed(colors) {
                val s = rememberWidgetData {
                    val a = app(context)
                    val p = a.repo.dao.activeProject()
                    val tasks = p?.let { a.repo.dao.allTasksOfProject(it.id) }.orEmpty()
                    val (due, over) = DueReminders.dueTasks(tasks, locked = p?.let { a.repo.currentLocks(it.id).keys }.orEmpty())
                    State(studyQueue(a)?.remaining ?: 0, due.size + over.size)
                } ?: State(0, 0)
                val narrow = LocalSize.current.width < 220.dp
                Panel {
                    Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                        @Composable fun QuickButton(icon: Int, label: String, action: Action, badge: Int = 0) {
                            Column(GlanceModifier.defaultWeight().clickable(action), horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(GlanceModifier.size(44.dp).cornerRadius(22.dp).background(GlanceTheme.colors.secondaryContainer), contentAlignment = Alignment.Center) {
                                    Icon(icon, GlanceTheme.colors.onSecondaryContainer, 22, label)
                                }
                                if (!narrow) Label(if (badge > 0) "$label ($badge)" else label, 11.sp)
                            }
                        }
                        QuickButton(R.drawable.ic_w_note, "Note", openApp(context, route = Routes.note("new")))
                        QuickButton(R.drawable.ic_w_mic, "Voice note", openApp(context, route = Routes.note("new", voice = true)))
                        QuickButton(R.drawable.ic_w_cards, "Study", openApp(context, route = Routes.study("all")), s.cardsDue)
                        QuickButton(R.drawable.ic_w_event, "Due", openApp(context, route = Routes.PLAN), s.dueTasks)
                    }
                }
            }
        }
    }
}

class QuickWidgetReceiver : FocusWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = QuickWidget() }

// =============================== Calendar ===============================

/** This month as a heat map of focus time, with a dot on days that have tasks due. Tap to open the calendar. */
class CalendarWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    private data class State(val month: java.time.YearMonth, val weeks: List<List<LocalDate>>, val levels: Map<LocalDate, Int>,
                             val due: Set<LocalDate>, val total: Long, val seed: Color)

    private suspend fun load(context: Context): State {
        val a = app(context)
        val dao = a.repo.dao
        val project = dao.activeProject()
        val month = java.time.YearMonth.now()
        val weeks = app.focusproject.stats.DayTotals.grid(month)
        val from = weeks.first().first(); val to = weeks.last().last()
        val rows = project?.let { dao.observeRowsOf(it.id, startOfDay(from), startOfDay(to.plusDays(1))).first() }.orEmpty()
        val focus = app.focusproject.stats.DayTotals.focusByDay(rows, from, to, System.currentTimeMillis())
        val tasks = project?.let { dao.allTasksOfProject(it.id) }.orEmpty().filter { it.status != TaskStatus.DONE }
        val due = app.focusproject.stats.DayTotals.dueByDay(tasks).keys
        return State(month, weeks, focus.mapValues { app.focusproject.stats.DayTotals.level(it.value) }, due,
            focus.filterKeys { it.month == month.month }.values.sum(), Color((project?.color ?: 0xFF4F6D7AL).toInt()))
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val colors = colors(context)
        provideContent {
            Themed(colors) {
                val s = rememberWidgetData { load(context) } ?: return@Themed Loading()
                val size = LocalSize.current
                val light = dynamicColorScheme(s.seed, false, style = PaletteStyle.Fidelity)
                val dark = dynamicColorScheme(s.seed, true, style = PaletteStyle.Fidelity)
                fun heat(level: Int): ColorProvider = when (level) {
                    0 -> androidx.glance.color.ColorProvider(light.surfaceVariant.copy(alpha = 0.6f), dark.surfaceVariant.copy(alpha = 0.6f))
                    1 -> androidx.glance.color.ColorProvider(light.primary.copy(alpha = 0.22f), dark.primary.copy(alpha = 0.25f))
                    2 -> androidx.glance.color.ColorProvider(light.primary.copy(alpha = 0.42f), dark.primary.copy(alpha = 0.45f))
                    3 -> androidx.glance.color.ColorProvider(light.primary.copy(alpha = 0.68f), dark.primary.copy(alpha = 0.7f))
                    else -> androidx.glance.color.ColorProvider(light.primary, dark.primary)
                }
                val today = LocalDate.now()
                val cellH = ((size.height.value - 58) / s.weeks.size).coerceIn(12f, 44f)
                Panel(GlanceModifier.clickable(openApp(context, route = Routes.CALENDAR))) {
                    Column(GlanceModifier.fillMaxSize()) {
                        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Title(s.month.format(java.time.format.DateTimeFormatter.ofPattern("MMMM")), 15.sp, GlanceModifier.defaultWeight())
                            Label(if (s.total > 0) "${fmt(s.total)} focused" else "No focus yet", 11.sp)
                        }
                        Spacer(GlanceModifier.height(4.dp))
                        Row(GlanceModifier.fillMaxWidth()) {
                            java.time.DayOfWeek.entries.forEach { d ->
                                Box(GlanceModifier.defaultWeight(), contentAlignment = Alignment.Center) {
                                    Label(d.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()), 10.sp)
                                }
                            }
                        }
                        s.weeks.forEach { week ->
                            Row(GlanceModifier.fillMaxWidth()) {
                                week.forEach { d ->
                                    val level = s.levels[d] ?: 0
                                    val inMonth = d.month == s.month.month
                                    Box(GlanceModifier.defaultWeight().height(cellH.dp).padding(1.5.dp)) {
                                        Box(GlanceModifier.fillMaxSize().cornerRadius(5.dp).background(if (inMonth) heat(level) else ColorProvider(Color.Transparent)),
                                            contentAlignment = Alignment.Center) {
                                            if (inMonth) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                if (cellH >= 22) Label("${d.dayOfMonth}", 10.sp,
                                                    if (d == today) GlanceTheme.colors.primary.takeIf { level < 3 } ?: GlanceTheme.colors.onPrimary
                                                    else if (level >= 3) GlanceTheme.colors.onPrimary else GlanceTheme.colors.onSurfaceVariant,
                                                    bold = d == today)
                                                if (d in s.due) Box(GlanceModifier.size(4.dp).cornerRadius(2.dp)
                                                    .background(if (d.isBefore(today)) GlanceTheme.colors.error else GlanceTheme.colors.tertiary)) {}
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
    }
}

class CalendarWidgetReceiver : FocusWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = CalendarWidget() }

// =============================== Life ===============================

/** Which wallet a balance widget shows; empty for all of them together. */
internal val WALLET = stringPreferencesKey("wallet")
private val QUOTE_STEP = longPreferencesKey("quoteStep")

/** The balance of the wallet chosen when the widget was placed. The plus adds a transaction. */
class WalletWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    private data class State(val name: String, val balance: String, val spent: String, val low: Boolean)

    private suspend fun load(context: Context, id: String): State {
        val dao = app(context).db.life(); val items = dao.liveItems(); val tx = dao.liveTx()
        val w = items.firstOrNull { it.id == id && it.kind == LifeKind.WALLET }
        val today = LifeLogic.today(); val (from, to) = LifeLogic.period("MONTH", LocalDate.now())
        val own = if (w == null) tx else tx.filter { it.walletId == w.id }
        val b = if (w == null) LifeLogic.total(items, tx) else LifeLogic.balance(w, tx)
        return State(w?.title ?: "All wallets", LifeLogic.money(b) + (w?.extra?.takeIf { it.isNotBlank() }?.let { " $it" } ?: ""), "Today ${LifeLogic.money(LifeLogic.spent(own, null, today, today))}  ·  month ${LifeLogic.money(LifeLogic.spent(own, null, from, to))}", b < 0)
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val colors = colors(context)
        provideContent { Themed(colors) {
            val wallet = currentState(WALLET) ?: ""
            val version = currentState(VERSION) ?: 0L
            val s by produceState<State?>(null, version, wallet) { value = quietly("widget") { load(context, wallet) } }
            val st = s ?: return@Themed Loading()
            Panel(GlanceModifier.clickable(openApp(context, route = "life/money"))) { Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Column(GlanceModifier.defaultWeight()) {
                    Label(st.name, 13.sp, GlanceTheme.colors.primary, bold = true)
                    Label(st.balance, if (LocalSize.current.width > 200.dp) 26.sp else 20.sp, if (st.low) GlanceTheme.colors.error else GlanceTheme.colors.onSurface, bold = true)
                    if (LocalSize.current.height > 80.dp) Label(st.spent + " spent", 12.sp)
                }
                Box(GlanceModifier.size(44.dp).cornerRadius(22.dp).background(GlanceTheme.colors.primary).clickable(openApp(context, route = "life/money?add=1")), contentAlignment = Alignment.Center) { Icon(R.drawable.ic_w_add, GlanceTheme.colors.onPrimary, 22, "Add a transaction") }
            } }
        } }
    }
}

class WalletWidgetReceiver : FocusWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = WalletWidget() }

/** A quote from the user's own list, another one each day and with every tap. */
class QuoteWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val colors = colors(context)
        provideContent { Themed(colors) {
            val step = currentState(QUOTE_STEP) ?: 0L
            val list = rememberWidgetData { app(context).db.life().liveItems().let { all -> val byId = all.associateBy { it.id }; all.filter { it.kind == LifeKind.QUOTE && it.body.isNotBlank() }.sortedBy { it.id }.map { LifeText.plain(it.body) to it.title.ifBlank { it.ref?.let { r -> byId[r]?.title }.orEmpty() } } } } ?: return@Themed Loading()
            val tall = LocalSize.current.height
            if (list.isEmpty()) Panel(GlanceModifier.clickable(openApp(context, route = "life/journal?tab=Quotes&add=1"))) { Label("Save a quote in Life and it shows here. Tap to add one.", 14.sp, GlanceTheme.colors.onSurface, lines = 3) }
            else {
                // A shuffled order that changes daily, walked through by taps, so none repeats until all were seen.
                val (text, by) = list.shuffled(java.util.Random(LocalDate.now().toEpochDay()))[(step % list.size).toInt()]
                Panel(GlanceModifier.clickable(actionRunCallback<NextQuoteAction>())) { Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Label(text, if (text.length < 90 && tall > 110.dp) 18.sp else 14.sp, GlanceTheme.colors.onSurface, lines = ((tall.value - 50) / 19).toInt().coerceIn(2, 14))
                    if (by.isNotBlank()) { Spacer(GlanceModifier.height(6.dp)); Label(by, 12.sp, GlanceTheme.colors.primary) }
                } }
            }
        } }
    }
}

class NextQuoteAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        updateAppWidgetState(context, glanceId) { it[QUOTE_STEP] = (it[QUOTE_STEP] ?: 0L) + 1 }
        QuoteWidget().update(context, glanceId)
    }
}

class QuoteWidgetReceiver : FocusWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = QuoteWidget() }

/** Today in Life: birthdays, events, tasks and bills, with buttons to write, speak, add a payment and add a task. */
class LifeTodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    internal suspend fun load(context: Context): Pair<String?, List<Pair<String, String>>> {
        // Plans that repeat or last several days are laid out first, so today's turn of a weekly class is there too.
        val a = app(context); val today = LifeLogic.today(); val items = LifePlan.expand(a.db.life().liveItems(), today, today)
        val off = OffDays.load(a.prefs)[LocalDate.now()]
        val birthdays = items.filter { it.kind == LifeKind.PERSON && LifeLogic.nextBirthday(it)?.first == LocalDate.now() }.map { "Birthday" to it.title }
        val plans = items.filter { (it.kind == LifeKind.EVENT && it.day == today) || (it.kind == LifeKind.TASK && !it.flag && it.day != null && it.day <= today) }.sortedBy { it.at ?: 0L }
            .map { (it.at?.takeIf { _ -> it.day == today }?.let { t -> TimeBlocks.at(t) } ?: if (it.day!! < today) "Late" else if (it.kind == LifeKind.EVENT) "Event" else "Task") to LifeText.plain(it.title) }
        val dues = LifeLogic.dues(items).filter { it.day != null && it.day <= today }.map { "Due" to "${LifeText.plain(it.title)} ${LifeLogic.money(it.amount)}" }
        return off to birthdays + plans + dues
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val colors = colors(context)
        provideContent { Themed(colors) {
            val (off, lines) = rememberWidgetData { load(context) } ?: return@Themed Loading()
            val room = ((LocalSize.current.height.value - 100) / 20).toInt().coerceIn(1, 12)
            Panel { Column(GlanceModifier.fillMaxSize()) {
                Column(GlanceModifier.fillMaxWidth().defaultWeight().clickable(openApp(context, route = "life"))) {
                    Title(off?.let { "Day off: $it" } ?: "Life today")
                    if (lines.isEmpty()) Label("Nothing planned", 13.sp)
                    lines.take(room).forEach { (t, n) -> Row(GlanceModifier.fillMaxWidth().padding(top = 2.dp)) { Label(t, 12.sp, GlanceTheme.colors.primary, modifier = GlanceModifier.width(54.dp)); Label(n, 13.sp, GlanceTheme.colors.onSurface, modifier = GlanceModifier.defaultWeight()) } }
                    if (lines.size > room) Label("and ${lines.size - room} more", 11.sp)
                }
                Row(GlanceModifier.fillMaxWidth()) {
                    listOf(Triple(R.drawable.ic_w_note, "Write in the journal", "life/entry/today"), Triple(R.drawable.ic_w_mic, "Speak a journal entry", "life/entry/today?voice=1"), Triple(R.drawable.ic_w_wallet, "Add a transaction", "life/money?add=1"), Triple(R.drawable.ic_w_check_circle, "Add a task", "life/calendar?add=1")).forEach { (icon, name, route) ->
                        Box(GlanceModifier.defaultWeight(), contentAlignment = Alignment.Center) { Box(GlanceModifier.size(42.dp).cornerRadius(21.dp).background(GlanceTheme.colors.secondaryContainer).clickable(openApp(context, route = route)), contentAlignment = Alignment.Center) { Icon(icon, GlanceTheme.colors.onSecondaryContainer, 20, name) } }
                    }
                }
            } }
        } }
    }
}

/** The notes of Life: the pinned ones and the last ones, each a tap from being open, with buttons to write and to speak. */
class NotesWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    /** What a line needs: the address, the name and the notebook. */
    internal suspend fun load(context: Context): List<Triple<String, String, String>> {
        val items = app(context).db.life().liveItems(); val books = items.filter { it.kind == LifeKind.NOTEBOOK }.associateBy { it.id }
        return items.filter { it.kind == LifeKind.NOTE }.sortedWith(compareByDescending<app.focusproject.data.LifeItem> { it.flag }.thenByDescending { it.updatedAt }).take(12).map { Triple(it.id, app.focusproject.life.LifeNotes.name(it), books[it.ref]?.let { b -> LifeText.plain(b.title) }.orEmpty()) }
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val colors = colors(context)
        provideContent { Themed(colors) {
            val notes = rememberWidgetData { load(context) } ?: return@Themed Loading()
            val room = ((LocalSize.current.height.value - 62) / 27).toInt().coerceIn(1, 10)
            Panel { Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(GlanceModifier.defaultWeight().clickable(openApp(context, route = "life/notes"))) { Title("Notes") }
                    listOf(Triple(R.drawable.ic_w_mic, "Speak a note", "life/note/new?voice=1"), Triple(R.drawable.ic_w_add, "Write a note", "life/note/new")).forEach { (icon, say, route) ->
                        Box(GlanceModifier.padding(start = 6.dp)) { Box(GlanceModifier.size(36.dp).cornerRadius(18.dp).background(GlanceTheme.colors.secondaryContainer).clickable(openApp(context, route = route)), contentAlignment = Alignment.Center) { Image(ImageProvider(icon), say, GlanceModifier.size(18.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer)) } }
                    }
                }
                Spacer(GlanceModifier.height(4.dp))
                if (notes.isEmpty()) Label("Nothing here yet", 13.sp)
                notes.take(room).forEach { (id, name, book) -> Row(GlanceModifier.fillMaxWidth().padding(vertical = 4.dp).clickable(openApp(context, route = "life/note/$id")), verticalAlignment = Alignment.CenterVertically) {
                    Label(name, 13.sp, GlanceTheme.colors.onSurface, modifier = GlanceModifier.defaultWeight()); if (book.isNotBlank() && LocalSize.current.width.value > 200) Label(book.take(16), 11.sp, GlanceTheme.colors.primary, modifier = GlanceModifier.padding(start = 6.dp)) } }
            } }
        } }
    }
}

class NotesWidgetReceiver : FocusWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = NotesWidget() }

class LifeTodayWidgetReceiver : FocusWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = LifeTodayWidget() }
