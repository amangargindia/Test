package app.focusproject.calendar

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.focusproject.FocusApp
import app.focusproject.power.WorkLog
import app.focusproject.data.BreakReason
import app.focusproject.data.GoalOutcome
import app.focusproject.data.Prefs
import app.focusproject.data.Repository
import app.focusproject.data.SegmentType
import app.focusproject.data.SyncState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Mirrors every closed focus and break segment as a colour-coded event on a Google calendar
 * chosen by the user. Writes go through Android's calendar provider, and Android's own
 * Google account sync uploads them to Google Calendar. No sign-in or API key is needed.
 */
class CalendarSync(private val context: Context, private val repo: Repository, private val prefs: Prefs) {

    data class CalendarInfo(val id: Long, val name: String, val account: String, val accountType: String, val color: Int)

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun calendars(): List<CalendarInfo> {
        if (!hasPermission()) return emptyList()
        val out = mutableListOf<CalendarInfo>()
        val proj = arrayOf(
            CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_COLOR,
        )
        val sel = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR}"
        context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, proj, sel, null, null)?.use { c ->
            while (c.moveToNext()) out += CalendarInfo(c.getLong(0), c.getString(1) ?: "Calendar", c.getString(2) ?: "", c.getString(3) ?: "", c.getInt(4))
        }
        return out.sortedWith(compareByDescending<CalendarInfo> { it.accountType == GOOGLE }.thenBy { it.name })
    }

    /** Event colours the calendar's account supports (Google offers 11). */
    private fun eventColors(cal: CalendarInfo): List<Pair<String, Int>> {
        val out = mutableListOf<Pair<String, Int>>()
        val sel = "${CalendarContract.Colors.ACCOUNT_NAME}=? AND ${CalendarContract.Colors.ACCOUNT_TYPE}=? AND ${CalendarContract.Colors.COLOR_TYPE}=${CalendarContract.Colors.TYPE_EVENT}"
        runCatching {
            context.contentResolver.query(
                CalendarContract.Colors.CONTENT_URI, arrayOf(CalendarContract.Colors.COLOR_KEY, CalendarContract.Colors.COLOR),
                sel, arrayOf(cal.account, cal.accountType), null,
            )?.use { c -> while (c.moveToNext()) out += c.getString(0) to c.getInt(1) }
        }
        return out
    }

    private fun nearest(colors: List<Pair<String, Int>>, argb: Int): Pair<String, Int>? = colors.minByOrNull { (_, c) ->
        val dr = ((c shr 16) and 0xFF) - ((argb shr 16) and 0xFF)
        val dg = ((c shr 8) and 0xFF) - ((argb shr 8) and 0xFF)
        val db = (c and 0xFF) - (argb and 0xFF)
        dr * dr * 3 + dg * dg * 4 + db * db * 2
    }

    fun requestSync() {
        val work = OneTimeWorkRequestBuilder<CalendarWorker>().setInitialDelay(3, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork("calendar-sync", ExistingWorkPolicy.APPEND_OR_REPLACE, work)
    }

    /** Writes all pending segments. Returns the number synced. */
    suspend fun syncNow(): Int = withContext(Dispatchers.IO) {
        val calId = prefs.calendarId
        if (calId < 0 || !hasPermission()) return@withContext 0
        val cal = calendars().firstOrNull { it.id == calId } ?: return@withContext 0
        val colors = eventColors(cal).ifEmpty { GOOGLE_PALETTE }
        // Colours changed (one colour per task, breaks in graphite): rewrite the events already in the calendar once.
        if (prefs.calendarColorsVersion < COLORS_VERSION) {
            repo.dao.allSegments().filter { it.endedAt != null && it.deletedAt == null && it.calendarEventId != null && it.syncState == SyncState.SYNCED }
                .forEach { repo.dao.upsertSegment(it.copy(syncState = SyncState.PENDING)) }
            prefs.calendarColorsVersion = COLORS_VERSION
        }
        val dao = repo.dao
        var n = 0
        for (seg in dao.segmentsToSync()) {
            val cr = context.contentResolver
            if (seg.syncState == SyncState.DELETE_PENDING || seg.deletedAt != null) {
                seg.calendarEventId?.let { id -> runCatching { cr.delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), null, null) } }
                dao.upsertSegment(seg.copy(syncState = SyncState.NONE, calendarEventId = null))
                n++; continue
            }
            val session = dao.session(seg.sessionId) ?: continue
            val habit = dao.habit(session.habitId)
            val task = dao.task(session.taskId)
            val review = dao.review(session.id)
            val isFocus = seg.type == SegmentType.FOCUS
            val reason = app.focusproject.data.BreakReasons.label(seg.reasonCategory)
            val project = dao.project(session.projectId)
            val sub = session.subtaskId?.let { dao.subtask(it)?.title }
            val title = if (isFocus) focusTitle(task?.title, habit?.name, project?.name, sub)
            else "Break · ${reason ?: "Break"}${if (seg.reasonText.isNotBlank()) " (${seg.reasonText})" else ""}"
            val (start, end) = span(seg.startedAt, seg.endedAt ?: seg.startedAt)
            val desc = buildString {
                appendLine("Goal: ${session.goal}")
                appendLine("Mode: ${if (session.mode == "POMODORO") "Pomodoro" else "Stopwatch"}")
                if (review != null) {
                    val outcome = when (review.goalOutcome) { GoalOutcome.YES -> "achieved"; GoalOutcome.PARTLY -> "partly achieved"; else -> "not achieved" }
                    appendLine("Outcome: goal $outcome")
                    appendLine("Focus ${review.focusRating}/5 · Energy ${review.energyRating}/5 · Satisfaction ${review.satisfactionRating}/5")
                    if (review.reflection.isNotBlank()) appendLine("Reflection: ${review.reflection}")
                }
                append("Recorded by Focus")
            }
            val colorArgb = when {
                !isFocus -> GRAPHITE
                prefs.calendarSingleFocusColor -> SAGE
                else -> taskColor(session.taskId)
            }
            val values = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calId)
                put(CalendarContract.Events.TITLE, title)
                put(CalendarContract.Events.DESCRIPTION, desc)
                put(CalendarContract.Events.DTSTART, start)
                put(CalendarContract.Events.DTEND, end)
                putNull(CalendarContract.Events.DURATION)
                put(CalendarContract.Events.ALL_DAY, 0)
                put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                put(CalendarContract.Events.AVAILABILITY, if (isFocus) CalendarContract.Events.AVAILABILITY_BUSY else CalendarContract.Events.AVAILABILITY_FREE)
                nearest(colors, colorArgb)?.let { put(CalendarContract.Events.EVENT_COLOR_KEY, it.first) }
                    ?: put(CalendarContract.Events.EVENT_COLOR, colorArgb)
            }
            val ok = runCatching {
                val existing = seg.calendarEventId
                val updated = existing?.let { cr.update(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, it), values, null, null) } ?: 0
                val id = if (updated > 0) existing!! else cr.insert(CalendarContract.Events.CONTENT_URI, values)?.let { ContentUris.parseId(it) }
                if (id != null) dao.upsertSegment(seg.copy(calendarEventId = id, syncState = SyncState.SYNCED))
                id != null
            }.getOrDefault(false)
            if (ok) n++
        }
        n
    }

    /** Re-queue every segment as new events, e.g. after choosing a different calendar. */
    suspend fun resyncAll() {
        val dao = repo.dao
        dao.allSegments().filter { it.endedAt != null && it.deletedAt == null }.forEach {
            dao.upsertSegment(it.copy(syncState = SyncState.PENDING, calendarEventId = null))
        }
        requestSync()
    }

    companion object {
        /** Task first (after its subtask, if the session was for one), then habit, then project: "Chapter 2 · Physics · Class 11". */
        fun focusTitle(task: String?, habit: String?, project: String?, subtask: String? = null): String =
            listOf(subtask, task, habit, project).mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }.joinToString(" · ").ifEmpty { "Focus" }

        /**
         * Event start and end, rounded to the minute so one segment ends exactly where the next begins and the
         * calendar shows an unbroken run of focus and breaks. Every event lasts at least a minute, so the
         * calendar always shows its end time.
         */
        fun span(startedAt: Long, endedAt: Long): Pair<Long, Long> {
            val m = 60_000L
            val s = (startedAt + m / 2) / m * m
            val e = (endedAt + m / 2) / m * m
            return s to maxOf(e, s + m)
        }

        /** Google Calendar's eleven event colours (key, colour), used when the phone does not list them. */
        val GOOGLE_PALETTE = listOf(
            "1" to 0xFF7986CB.toInt(), "2" to 0xFF33B679.toInt(), "3" to 0xFF8E24AA.toInt(), "4" to 0xFFE67C73.toInt(),
            "5" to 0xFFF6BF26.toInt(), "6" to 0xFFF4511E.toInt(), "7" to 0xFF039BE5.toInt(), "8" to 0xFF616161.toInt(),
            "9" to 0xFF3F51B5.toInt(), "10" to 0xFF0B8043.toInt(), "11" to 0xFFD50000.toInt(),
        )
        /** Colours for tasks: every palette colour but graphite, which belongs to breaks. */
        private val TASK_COLORS = GOOGLE_PALETTE.filter { it.first != "8" }.map { it.second }
        const val COLORS_VERSION = 2

        /** The same task always gets the same colour, on every phone. */
        fun taskColor(taskId: String): Int {
            var h = 0
            for (c in taskId) h = h * 31 + c.code
            return TASK_COLORS[Math.floorMod(h, TASK_COLORS.size)]
        }

        const val GOOGLE = "com.google"
        const val GRAPHITE = 0xFF616161.toInt()
        const val SAGE = 0xFF33B679.toInt()
    }
}

class CalendarWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as FocusApp
        app.workLog.time(WorkLog.CALENDAR) { runCatching { app.calendar.syncNow() } }
        return Result.success()
    }
}
