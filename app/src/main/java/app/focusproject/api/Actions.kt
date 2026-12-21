package app.focusproject.api

import app.focusproject.life.LifeActions
import android.database.sqlite.SQLiteDatabase
import app.focusproject.BuildConfig
import app.focusproject.FocusApp
import app.focusproject.backup.BackupManager
import app.focusproject.data.BreakReasons
import app.focusproject.data.SyncBatch
import app.focusproject.data.Source
import app.focusproject.data.Mistake
import app.focusproject.data.SourceKind
import app.focusproject.data.AppDatabase
import app.focusproject.data.BreakReason
import app.focusproject.data.DependencyCriteria
import app.focusproject.data.GoalOutcome
import app.focusproject.data.Note
import app.focusproject.data.PhaseStatus
import app.focusproject.data.Repository
import app.focusproject.data.Repository.Companion.SRC_AI
import app.focusproject.data.SessionMode
import app.focusproject.data.RewardTarget
import app.focusproject.data.TaskStatus
import app.focusproject.data.Unlocks
import app.focusproject.data.KpiKind
import app.focusproject.data.TrashKind
import app.focusproject.kpi.KpiStats
import app.focusproject.stats.Insights
import app.focusproject.stats.Period
import app.focusproject.stats.Stats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Everything an AI can do with the app, in one catalogue. Each action has a name, a description
 * and a JSON schema for its arguments, so the same list serves the REST API, MCP (Claude and other
 * assistants) and a future in-app assistant. Writes go through the same command layer as the UI,
 * in transactions, and are written to the event log with source "ai".
 */
class Actions(private val app: FocusApp) {
    private val repo get() = app.repo
    private val dao get() = app.repo.dao
    private val json = Repository.json

    class Param(val name: String, val type: String, val description: String, val required: Boolean = false,
                val enum: List<String>? = null, val items: JsonObject? = null)

    class Action(val name: String, val description: String, val params: List<Param>, val write: Boolean,
                 val run: suspend (Args) -> JsonElement) {
        fun schema(): JsonObject = buildJsonObject {
            put("type", "object")
            put("properties", buildJsonObject {
                params.forEach { p ->
                    put(p.name, buildJsonObject {
                        put("type", p.type)
                        put("description", p.description)
                        p.enum?.let { e -> put("enum", JsonArray(e.map { JsonPrimitive(it) })) }
                        p.items?.let { put("items", it) }
                    })
                }
            })
            put("required", JsonArray(params.filter { it.required }.map { JsonPrimitive(it.name) }))
            put("additionalProperties", false)
        }
    }

    class Args(val o: JsonObject) {
        private fun raw(n: String) = o[n]?.takeUnless { it is JsonNull }
        fun strOrNull(n: String) = raw(n)?.jsonPrimitive?.contentOrNull
        fun str(n: String) = strOrNull(n) ?: throw IllegalArgumentException("Missing parameter '$n'")
        fun longOrNull(n: String) = raw(n)?.jsonPrimitive?.let { it.longOrNull ?: it.contentOrNull?.toDoubleOrNull()?.toLong() }
        fun intOrNull(n: String) = longOrNull(n)?.toInt()
        fun int(n: String) = intOrNull(n) ?: throw IllegalArgumentException("Missing parameter '$n'")
        fun long(n: String) = longOrNull(n) ?: throw IllegalArgumentException("Missing parameter '$n'")
        fun doubleOrNull(n: String) = raw(n)?.jsonPrimitive?.let { it.contentOrNull?.toDoubleOrNull() }
        fun boolOrNull(n: String) = raw(n)?.jsonPrimitive?.let { it.booleanOrNull ?: it.contentOrNull?.toBooleanStrictOrNull() }
        fun array(n: String) = raw(n)?.jsonArray ?: JsonArray(emptyList())
        fun obj(n: String) = raw(n) as? JsonObject ?: throw IllegalArgumentException("Parameter '$n' must be an object")
    }

    private inline fun <reified T> enc(v: T): JsonElement = json.encodeToJsonElement(v)
    private fun ok(msg: String = "ok") = buildJsonObject { put("ok", true); put("message", msg) }
    private fun iso(ms: Long?) = ms?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toOffsetDateTime().toString() }
    private fun color(s: String?): Long? = s?.removePrefix("#")?.let { h ->
        val v = h.toLong(16); if (h.length <= 6) 0xFF000000 or v else v
    }

    private fun s(name: String, d: String, req: Boolean = false, enum: List<String>? = null) = Param(name, "string", d, req, enum)
    private fun i(name: String, d: String, req: Boolean = false) = Param(name, "integer", d, req)
    private fun b(name: String, d: String, req: Boolean = false) = Param(name, "boolean", d, req)

    private val depItems = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("task_id", buildJsonObject { put("type", "string"); put("description", "The task this one waits for") })
            put("criteria", buildJsonObject { put("type", "string"); put("enum", JsonArray(DependencyCriteria.all.map { JsonPrimitive(it) })) })
            put("minutes", buildJsonObject { put("type", "integer"); put("description", "Focus minutes needed, for TIME_SPENT") })
        })
        put("required", JsonArray(listOf(JsonPrimitive("task_id"))))
    }

    private fun deps(a: JsonArray) = a.map { e ->
        val o = e.jsonObject
        Repository.DepSpec(o["task_id"]!!.jsonPrimitive.content, o["criteria"]?.jsonPrimitive?.contentOrNull ?: DependencyCriteria.COMPLETED,
            o["minutes"]?.jsonPrimitive?.longOrNull?.toInt())
    }

    private suspend fun taskJson(projectId: String): JsonArray {
        val tasks = dao.allTasksOfProject(projectId).filter { it.deletedAt == null }
        val times = dao.taskTimes().associateBy { it.taskId }
        val locks = Unlocks.locks(tasks, dao.dependencies(), times)
        val deps = dao.dependencies().groupBy { it.taskId }
        val notes = dao.allNotes().filter { it.deletedAt == null && it.taskId != null }.groupingBy { it.taskId!! }.eachCount()
        return buildJsonArray {
            tasks.sortedWith(compareBy({ it.habitId }, { it.sortOrder })).forEach { t ->
                add(buildJsonObject {
                    put("id", t.id); put("title", t.title); put("habit_id", t.habitId); put("phase_id", t.phaseId)
                    put("status", t.status); put("locked", t.id in locks)
                    put("focus_minutes", (times[t.id]?.focusMs ?: 0) / 60_000); put("sessions", times[t.id]?.sessions ?: 0)
                    t.estimateMinutes?.let { put("estimate_minutes", it) }
                    if (t.notes.isNotBlank()) put("description", t.notes)
                    put("notebook_notes", notes[t.id] ?: 0)
                    deps[t.id]?.let { ds -> putJsonArray("depends_on") { ds.forEach { d -> add(buildJsonObject { put("task_id", d.dependsOnTaskId); put("criteria", d.criteria); d.minutes?.let { put("minutes", it) } }) } } }
                    t.completedAt?.let { put("completed_at", iso(it)) }
                })
            }
        }
    }

    private suspend fun projectJson(projectId: String): JsonObject {
        val p = dao.project(projectId) ?: throw IllegalArgumentException("Project not found")
        return buildJsonObject {
            put("project", enc(p))
            put("phases", enc(dao.phases(projectId)))
            put("habits", enc(dao.allHabits().filter { it.projectId == projectId && it.deletedAt == null }))
            put("tasks", taskJson(projectId))
        }
    }

    private suspend fun timerJson(): JsonElement {
        val s = dao.runningSession() ?: return buildJsonObject { put("running", false) }
        val open = dao.openSegment(s.id)
        val now = System.currentTimeMillis()
        return buildJsonObject {
            put("running", true); put("session", enc(s)); put("task", dao.task(s.taskId)?.title ?: "")
            put("state", s.state)
            put("current_segment_minutes", (now - (open?.startedAt ?: now)) / 60_000)
            put("focus_minutes_so_far", (s.focusMs + if (s.state == "FOCUS") now - (open?.startedAt ?: now) else 0) / 60_000)
        }
    }

    private suspend fun statsJson(period: Period, anchor: LocalDate): JsonObject {
        val project = dao.activeProject()
        // Every period covers the active project only, as on the Stats screen.
        val all = dao.observeSegmentRows(0, Long.MAX_VALUE).first().filter { it.projectId == project?.id }
        val rows = if (period == Period.PHASE) all.filter { it.phaseId == project?.selectedPhaseId } else all
        val now = System.currentTimeMillis()
        val window = if (period == Period.PHASE || period == Period.PROJECT) Stats.spanOf(rows, now) else Stats.window(period, anchor)
        val sessions = dao.observeSessions().first().filter { it.projectId == project?.id }
        val reviews = dao.observeReviews().first().associateBy { it.sessionId }
        val r = Stats.compute(rows, sessions, reviews, window, now)
        val prev = Insights.previousWindow(period, anchor)?.let { Stats.compute(rows, sessions, reviews, it, now) }
        val habits = dao.allHabits().associateBy { it.id }
        val tasks = dao.observeAllTasks().first().filter { it.projectId == project?.id }
        val cardIds = project?.let { dao.cardsOfProject(it.id) }.orEmpty().map { it.id }.toHashSet()
        val d = Insights.compute(r, window, sessions, reviews, tasks, dao.observeCardReviews().first().filter { it.cardId in cardIds }, prev, habits.mapValues { it.value.name }, now)
        val byTaskName = tasks.associateBy { it.id }
        return buildJsonObject {
            put("period", period.name); put("from", window.startDate.toString()); put("to", window.endDate.toString())
            put("focus_minutes", r.focusMs / 60_000); put("break_minutes", r.breakMs / 60_000); put("sessions", r.sessionCount)
            put("focus_ratio", r.focusRatio); put("avg_session_minutes", r.avgSessionMs / 60_000); put("longest_session_minutes", r.longestSessionMs / 60_000)
            r.goalRate?.let { put("goal_rate", it) }
            r.avgFocus?.let { put("avg_focus_rating", it) }; r.avgEnergy?.let { put("avg_energy_rating", it) }; r.avgSatisfaction?.let { put("avg_satisfaction_rating", it) }
            put("active_days", r.activeDays)
            prev?.let { put("previous_period_focus_minutes", it.focusMs / 60_000) }
            putJsonArray("by_day") { r.byDay.forEach { (day, ms) -> add(buildJsonObject { put("date", day.toString()); put("focus_minutes", ms / 60_000) }) } }
            putJsonArray("by_habit") { r.byHabit.forEach { (id, ms) -> add(buildJsonObject { put("habit_id", id); put("habit", habits[id]?.name ?: ""); put("focus_minutes", ms / 60_000) }) } }
            putJsonArray("by_task") { r.byTask.take(30).forEach { (id, ms) -> add(buildJsonObject { put("task_id", id); put("task", byTaskName[id]?.title ?: ""); put("focus_minutes", ms / 60_000) }) } }
            putJsonArray("by_hour_minutes") { d.byHour.forEach { add(JsonPrimitive(it / 60_000)) } }
            putJsonArray("avg_by_weekday_minutes") { d.byWeekday.forEach { (w, ms) -> add(buildJsonObject { put("weekday", w.name); put("minutes", ms / 60_000) }) } }
            putJsonArray("session_lengths") { d.lengths.forEach { (l, n) -> add(buildJsonObject { put("bucket", l); put("sessions", n) }) } }
            putJsonArray("break_reasons") { r.breakReasons.forEach { (k, n, ms) -> add(buildJsonObject { put("reason", k); put("label", BreakReasons.label(k) ?: k); put("count", n); put("minutes", ms / 60_000) }) } }
            put("goal_outcomes", buildJsonObject { d.goalCounts.forEach { (k, v) -> put(k, v) } })
            put("tasks_completed", d.tasksCompleted)
            d.cardRetention?.let { put("flashcard_recall", it); put("flashcard_reviews", d.cardReviews) }
            putJsonArray("insights") { d.insights.forEach { add(buildJsonObject { put("title", it.title); put("detail", it.body); put("kind", it.kind.name) }) } }
        }
    }

    private suspend fun sql(query: String, limit: Int): JsonElement = withContext(Dispatchers.IO) {
        val q = query.trim().trimEnd(';')
        val head = q.lowercase().substringBefore(' ')
        require(head in listOf("select", "with", "explain") || q.lowercase().startsWith("pragma table_info")) { "Only SELECT, WITH, EXPLAIN and PRAGMA table_info are allowed" }
        require(!q.contains(';')) { "One statement at a time" }
        val path = app.getDatabasePath(AppDatabase.NAME).path
        // A separate connection that SQLite itself keeps read-only.
        SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("PRAGMA query_only = 1", null).close()
            db.rawQuery(q, null).use { c ->
                buildJsonObject {
                    putJsonArray("columns") { c.columnNames.forEach { add(JsonPrimitive(it)) } }
                    var n = 0
                    putJsonArray("rows") {
                        while (n < limit && c.moveToNext()) {
                            add(buildJsonArray {
                                for (k in 0 until c.columnCount) add(when (c.getType(k)) {
                                    android.database.Cursor.FIELD_TYPE_NULL -> JsonNull
                                    android.database.Cursor.FIELD_TYPE_INTEGER -> JsonPrimitive(c.getLong(k))
                                    android.database.Cursor.FIELD_TYPE_FLOAT -> JsonPrimitive(c.getDouble(k))
                                    android.database.Cursor.FIELD_TYPE_BLOB -> JsonPrimitive("<blob>")
                                    else -> JsonPrimitive(c.getString(k))
                                })
                            })
                            n++
                        }
                    }
                    put("truncated", !c.isAfterLast && c.count > n)
                }
            }
        }
    }

    /** Built-in reason keys; the user's own reasons are accepted by name too (see list_break_reasons). */
    private val reasonHelp = "A built-in key (REST, FOOD, DISTRACTION, PHONE, INTERRUPTION, POMODORO, OTHER) or the name of one of the user's own reasons from list_break_reasons"

    val all: List<Action> = listOf(
        // ------------------------------- reading -------------------------------
        Action("get_overview", "Start here. The active project with its phases, habits and tasks (status, locked state, dependencies, focus minutes), the running timer, today's focus and the time zone.", emptyList(), false) {
            val p = dao.activeProject()
            val now = System.currentTimeMillis()
            val today = Stats.window(Period.DAY, LocalDate.now())
            val todayMs = dao.observeSegmentRows(today.from, today.to).first().filter { it.type == "FOCUS" && it.projectId == p?.id }
                .sumOf { minOf(it.endedAt ?: now, today.to) - maxOf(it.startedAt, today.from) }
            buildJsonObject {
                put("app_version", BuildConfig.VERSION_NAME); put("now", iso(now)); put("time_zone", ZoneId.systemDefault().id)
                put("hierarchy", "Project > Phase > Habit > Task > Session > Segment. Tasks always belong to a habit; habits to a phase.")
                put("today_focus_minutes", todayMs / 60_000)
                put("timer", timerJson())
                if (p != null) put("active", projectJson(p.id)) else put("active", JsonNull)
            }
        },
        Action("list_projects", "All projects with their status. Several can be open; the ACTIVE one is the project shown in the app.", emptyList(), false) { enc(dao.allProjects().filter { it.deletedAt == null }) },
        Action("get_project", "One project with its phases, habits and tasks.", listOf(s("project_id", "Project id", true)), false) { projectJson(it.str("project_id")) },
        Action("get_timer", "The running session, if any.", emptyList(), false) { timerJson() },
        Action("list_sessions", "Sessions, newest first, with optional filters. Times are epoch milliseconds.",
            listOf(i("from", "Start time, epoch ms"), i("to", "End time, epoch ms"), s("project_id", "Only this project"), s("task_id", "Only this task"), i("limit", "Maximum rows, default 50")), false) { a ->
            val from = a.longOrNull("from") ?: 0; val to = a.longOrNull("to") ?: Long.MAX_VALUE
            val list = dao.observeSessions().first().filter { it.startedAt in from until to }
                .filter { s -> a.strOrNull("project_id")?.let { s.projectId == it } ?: true }
                .filter { s -> a.strOrNull("task_id")?.let { s.taskId == it } ?: true }
                .take(a.intOrNull("limit") ?: 50)
            val reviews = dao.observeReviews().first().associateBy { it.sessionId }
            buildJsonArray { list.forEach { s -> add(buildJsonObject { put("session", enc(s)); put("started_local", iso(s.startedAt)); reviews[s.id]?.let { put("review", enc(it)) } }) } }
        },
        Action("get_session", "One session with its focus and break segments and its review.", listOf(s("session_id", "Session id", true)), false) { a ->
            val s = dao.session(a.str("session_id")) ?: throw IllegalArgumentException("Session not found")
            buildJsonObject { put("session", enc(s)); put("segments", enc(dao.segments(s.id))); dao.review(s.id)?.let { put("review", enc(it)) } }
        },
        Action("get_stats", "Statistics and plain-language insights for a period: totals, per day, habit, task, hour and weekday, break reasons, goals, ratings and flashcard recall.",
            listOf(s("period", "Period to analyse", true, Period.entries.map { it.name }), s("date", "A date inside the period, YYYY-MM-DD; default today")), false) { a ->
            statsJson(Period.valueOf(a.str("period").uppercase()), a.strOrNull("date")?.let(LocalDate::parse) ?: LocalDate.now())
        },
        Action("search_notes", "Notes (Markdown), newest first. Filter by text and/or by task notebook.",
            listOf(s("query", "Text to look for in title or body"), s("task_id", "Only this task's notebook"), i("limit", "Maximum notes, default 30")), false) { a ->
            val q = a.strOrNull("query")
            val list = (if (q.isNullOrBlank()) dao.allNotes().filter { it.deletedAt == null } else dao.searchNotes(q))
                .filter { n -> a.strOrNull("task_id")?.let { n.taskId == it } ?: true }
                .sortedByDescending { it.updatedAt }.take(a.intOrNull("limit") ?: 30)
            enc(list)
        },
        Action("get_note", "One note.", listOf(s("note_id", "Note id", true)), false) { a -> enc(dao.note(a.str("note_id")) ?: throw IllegalArgumentException("Note not found")) },
        Action("list_decks", "Flashcard decks with card and due counts.", emptyList(), false) {
            val counts = dao.observeDeckCounts(System.currentTimeMillis()).first().associateBy { it.deckId }
            buildJsonArray { dao.decks().forEach { d -> add(buildJsonObject { put("deck", enc(d)); put("cards", counts[d.id]?.total ?: 0); put("due", counts[d.id]?.due ?: 0) }) } }
        },
        Action("list_cards", "Cards of a deck with their spaced-repetition state.", listOf(s("deck_id", "Deck id", true)), false) { a -> enc(dao.cards(a.str("deck_id"))) },
        Action("list_events", "The audit log of every change, with its source (user, ai, system). Use after_id to read only new events.",
            listOf(i("after_id", "Return events after this id"), i("limit", "Maximum events, default 100")), false) { a ->
            enc(dao.eventsAfter(a.longOrNull("after_id") ?: 0, a.intOrNull("limit") ?: 100))
        },
        Action("get_schema", "The database tables and columns, for writing query_sql.", emptyList(), false) {
            sql("SELECT name, sql FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT IN ('room_master_table','android_metadata')", 100)
        },
        Action("query_sql", "Run a read-only SQL query (SQLite) on the full database for any analysis. Times are epoch ms; rows with deletedAt set are in the trash.",
            listOf(s("sql", "One SELECT or WITH statement", true), i("limit", "Maximum rows, default 500")), false) { a -> sql(a.str("sql"), (a.intOrNull("limit") ?: 500).coerceIn(1, 5000)) },
        Action("export_all", "Every table as one JSON document (the same format as backups).", emptyList(), false) { enc(repo.snapshot(BuildConfig.VERSION_NAME)) },

        // ------------------------------- projects and phases -------------------------------
        Action("create_project", "Create a project with its first phase and make it the active one.",
            listOf(s("name", "Name", true), s("description", "Description"), s("color", "Colour as #RRGGBB; the app takes this colour"), s("first_phase", "Name of the first phase")), true) { a ->
            enc(repo.createProject(a.str("name"), a.strOrNull("description") ?: "", color(a.strOrNull("color")) ?: 0xFF3F6BD8, a.strOrNull("first_phase") ?: "Phase 1", SRC_AI))
        },
        Action("update_project", "Rename or recolour a project.", listOf(s("project_id", "Project id", true), s("name", "New name"), s("description", "New description"), s("color", "#RRGGBB")), true) { a ->
            val p = dao.project(a.str("project_id")) ?: throw IllegalArgumentException("Project not found")
            repo.updateProject(p.id, a.strOrNull("name") ?: p.name, a.strOrNull("description") ?: p.description, color(a.strOrNull("color")) ?: p.color, SRC_AI); ok()
        },
        Action("activate_project", "Switch the app to a project (it becomes the one shown; the others stay open).", listOf(s("project_id", "Project id", true)), true) { a -> repo.activateProject(a.str("project_id"), SRC_AI); ok() },
        Action("complete_project", "Mark a project completed. In the app this plays the ending.", listOf(s("project_id", "Project id", true)), true) { a -> repo.completeProject(a.str("project_id"), SRC_AI); ok() },
        Action("create_phase", "Add a phase to a project.", listOf(s("project_id", "Project id", true), s("name", "Name", true), s("goal", "Goal of the phase"),
            s("copy_habits_from_phase_id", "Copy the habits of this phase"), b("select", "Make it the selected phase")), true) { a ->
            enc(repo.createPhase(a.str("project_id"), a.str("name"), a.strOrNull("goal") ?: "", a.strOrNull("copy_habits_from_phase_id"), a.boolOrNull("select") ?: false, SRC_AI))
        },
        Action("select_phase", "Select the phase shown in the app.", listOf(s("project_id", "Project id", true), s("phase_id", "Phase id", true)), true) { a -> repo.selectPhase(a.str("project_id"), a.str("phase_id"), SRC_AI); ok() },
        Action("update_phase", "Rename a phase, change its goal, or set the phases it opens after (comma-separated phase ids; empty for none).",
            listOf(s("phase_id", "Phase id", true), s("name", "Name"), s("goal", "Goal"), s("unlock_after", "Phase ids this phase opens after, comma separated")), true) { a ->
            val ph = dao.phase(a.str("phase_id")) ?: throw IllegalArgumentException("Phase not found")
            repo.updatePhase(ph.id, a.strOrNull("name") ?: ph.name, a.strOrNull("goal") ?: ph.goal,
                a.strOrNull("unlock_after")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }, source = SRC_AI); ok()
        },
        Action("set_phase_status", "Plan, start or finish a phase.", listOf(s("phase_id", "Phase id", true), s("status", "New status", true, listOf(PhaseStatus.PLANNED, PhaseStatus.ACTIVE, PhaseStatus.DONE))), true) { a ->
            repo.setPhaseStatus(a.str("phase_id"), a.str("status"), SRC_AI); ok()
        },

        // ------------------------------- habits and tasks -------------------------------
        Action("create_habit", "Add a habit (a category such as Mathematics) to a phase.", listOf(s("phase_id", "Phase id", true), s("name", "Name", true), s("color", "#RRGGBB"), s("icon", "Icon key, for example book, math, code")), true) { a ->
            enc(repo.createHabit(a.str("phase_id"), a.str("name"), color(a.strOrNull("color")) ?: 0xFF33B679, a.strOrNull("icon") ?: "book", SRC_AI))
        },
        Action("update_habit", "Rename or recolour a habit.", listOf(s("habit_id", "Habit id", true), s("name", "Name"), s("color", "#RRGGBB"), s("icon", "Icon key")), true) { a ->
            val h = dao.habit(a.str("habit_id")) ?: throw IllegalArgumentException("Habit not found")
            repo.updateHabit(h.id, a.strOrNull("name") ?: h.name, color(a.strOrNull("color")) ?: h.color, a.strOrNull("icon") ?: h.icon, SRC_AI); ok()
        },
        Action("delete_habit", "Delete a habit and its tasks (logged sessions are kept; the recycle bin keeps them for ever).", listOf(s("habit_id", "Habit id", true)), true) { a -> repo.deleteHabit(a.str("habit_id"), SRC_AI); ok() },
        Action("create_task", "Add a task to a habit, optionally locked until other tasks meet a condition.",
            listOf(s("habit_id", "Habit id", true), s("title", "Title", true), s("description", "Short description"), i("estimate_minutes", "Estimate"),
                Param("depends_on", "array", "Tasks this one waits for", items = depItems)), true) { a ->
            enc(repo.createTask(a.str("habit_id"), a.str("title"), a.strOrNull("description") ?: "", a.intOrNull("estimate_minutes"), deps(a.array("depends_on")), SRC_AI))
        },
        Action("create_task_series", "Add numbered tasks at once, such as Chapter 1 to Chapter 12, each unlocking after the previous.",
            listOf(s("habit_id", "Habit id", true), s("pattern", "Name with {n} for the number, for example 'Chapter {n}'", true), i("from", "First number", true), i("to", "Last number", true),
                b("chain", "Each waits for the previous; default true"), s("criteria", "How each unlocks", enum = DependencyCriteria.all), i("minutes", "For TIME_SPENT"),
                i("estimate_minutes", "Estimate per task"), s("after_task_id", "The first one waits for this task")), true) { a ->
            enc(repo.createTaskSeries(a.str("habit_id"), a.str("pattern"), a.int("from"), a.int("to"), a.boolOrNull("chain") ?: true,
                a.strOrNull("criteria") ?: DependencyCriteria.COMPLETED, a.intOrNull("minutes"), a.intOrNull("estimate_minutes"), a.strOrNull("after_task_id"), SRC_AI))
        },
        Action("update_task", "Change a task's title, description, estimate or habit.", listOf(s("task_id", "Task id", true), s("title", "Title"), s("description", "Description"),
            i("estimate_minutes", "Estimate"), s("habit_id", "Move to this habit")), true) { a ->
            val t = dao.task(a.str("task_id")) ?: throw IllegalArgumentException("Task not found")
            repo.updateTask(t.id, a.strOrNull("title") ?: t.title, a.strOrNull("description") ?: t.notes, a.intOrNull("estimate_minutes") ?: t.estimateMinutes, a.strOrNull("habit_id") ?: t.habitId, SRC_AI); ok()
        },
        Action("set_task_status", "Mark a task to do, doing or done. Returns the tasks this unlocked.", listOf(s("task_id", "Task id", true), s("status", "New status", true, listOf(TaskStatus.TODO, TaskStatus.DOING, TaskStatus.DONE))), true) { a ->
            buildJsonObject { put("unlocked", enc(repo.setTaskStatus(a.str("task_id"), a.str("status"), SRC_AI))) }
        },
        Action("set_task_dependencies", "Replace the conditions a task waits for. An empty list unlocks it.", listOf(s("task_id", "Task id", true), Param("depends_on", "array", "Conditions", true, items = depItems)), true) { a ->
            repo.setTaskDependencies(a.str("task_id"), deps(a.array("depends_on")), SRC_AI); ok()
        },
        Action("delete_task", "Delete a task (kept in the recycle bin for ever; logged sessions stay).", listOf(s("task_id", "Task id", true)), true) { a -> repo.deleteTask(a.str("task_id"), SRC_AI); ok() },
        Action("set_task_due", "Set a task's due date (YYYY-MM-DD, in the phone's time zone), or clear it with an empty date. The phone reminds the user each morning about tasks due that day or overdue.",
            listOf(s("task_id", "Task id", true), s("date", "YYYY-MM-DD, or empty to clear", true)), true) { a ->
            val date = a.str("date").trim()
            val due = if (date.isEmpty()) null else runCatching { java.time.LocalDate.parse(date) }.getOrElse { throw IllegalArgumentException("Use the date format YYYY-MM-DD") }
                .atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            repo.setTaskDue(a.str("task_id"), due, SRC_AI); ok()
        },
        Action("list_rewards", "Rewards the user set for finishing tasks, habits, phases or projects, with when each was earned and claimed.", emptyList(), false) {
            enc(dao.allRewards().filter { it.deletedAt == null })
        },
        Action("set_reward", "Set the reward the user gets for finishing a task, habit (all its tasks), phase (all its tasks) or project. Empty text removes it.",
            listOf(s("target_type", "What it is for", true, listOf(RewardTarget.TASK, RewardTarget.HABIT, RewardTarget.PHASE, RewardTarget.PROJECT)),
                s("target_id", "Id of that task, habit, phase or project", true), s("text", "The reward, for example: an hour of gaming", true)), true) { a ->
            repo.setReward(a.str("target_type"), a.str("target_id"), a.str("text"), SRC_AI)?.let { enc(it) } ?: ok()
        },

        // ------------------------------- timer -------------------------------
        Action("start_session", "Start the timer on a task. The phone shows the running timer at once.",
            listOf(s("task_id", "Task id", true), s("goal", "What this session should achieve", true), s("mode", "Timer mode", false, listOf(SessionMode.STOPWATCH, SessionMode.POMODORO)),
                i("focus_minutes", "Pomodoro focus length"), i("break_minutes", "Pomodoro break length")), true) { a ->
            val mode = a.strOrNull("mode") ?: SessionMode.STOPWATCH
            app.timer.start(a.str("task_id"), mode, a.str("goal"), a.intOrNull("focus_minutes") ?: app.prefs.defaultFocusMinutes, a.intOrNull("break_minutes") ?: app.prefs.defaultBreakMinutes, SRC_AI)
            timerJson()
        },
        Action("list_break_reasons", "The break reasons the user can choose: built-in ones and their own from Settings, with keys and whether each counts as a distraction.", emptyList(), false) {
            buildJsonObject { putJsonArray("reasons") { BreakReasons.selectable().forEach { o -> add(buildJsonObject {
                put("key", o.key); put("name", o.label); put("distraction", BreakReasons.isDistraction(o.key)) }) } } }
        },
        Action("start_break", "Pause the running session for a break.", listOf(s("reason", "Why. $reasonHelp")), true) { a ->
            app.timer.startBreak(BreakReasons.parse(a.strOrNull("reason")), source = SRC_AI); timerJson()
        },
        Action("resume_focus", "End the break and return to focus. The break reason is required.", listOf(s("reason", "Why the break happened. $reasonHelp", true), s("note", "Free text")), true) { a ->
            app.timer.resume(BreakReasons.parse(a.str("reason")) ?: BreakReason.OTHER.name, a.strOrNull("note") ?: "", SRC_AI); timerJson()
        },
        Action("end_session", "Stop the running session. The app then asks the user for a review unless submit_review is called.", listOf(s("break_reason", "If ending during a break, its reason. $reasonHelp")), true) { a ->
            enc(app.timer.end(BreakReasons.parse(a.strOrNull("break_reason")), source = SRC_AI))
        },
        Action("abandon_session", "Throw away the running session without a review. Nothing is counted; it goes to the trash and can be restored.", emptyList(), true) { a ->
            app.timer.abandon(SRC_AI); ok()
        },
        Action("submit_review", "Save the review of an ended session.", listOf(s("session_id", "Session id", true), s("goal_outcome", "Was the goal met", true, listOf(GoalOutcome.YES, GoalOutcome.PARTLY, GoalOutcome.NO)),
            i("focus", "1 to 5", true), i("energy", "1 to 5", true), i("satisfaction", "1 to 5", true), s("reflection", "Free text")), true) { a ->
            repo.submitReview(a.str("session_id"), a.str("goal_outcome"), a.int("focus").coerceIn(1, 5), a.int("energy").coerceIn(1, 5), a.int("satisfaction").coerceIn(1, 5), a.strOrNull("reflection") ?: "", SRC_AI); ok()
        },
        Action("edit_segment_times", "Correct the start and end of a finished focus or break segment.", listOf(s("segment_id", "Segment id", true), i("started_at", "Epoch ms", true), i("ended_at", "Epoch ms", true)), true) { a ->
            repo.editSegmentTimes(a.str("segment_id"), a.long("started_at"), a.long("ended_at"), SRC_AI); ok()
        },
        Action("delete_session", "Delete a finished session (kept in the trash).", listOf(s("session_id", "Session id", true)), true) { a -> repo.deleteSession(a.str("session_id"), SRC_AI); ok() },

        // ------------------------------- notes and flashcards -------------------------------
        Action("create_note", "Write a Markdown note, optionally in a task's notebook.", listOf(s("title", "Title", true), s("body", "Markdown body"), s("task_id", "Put it in this task's notebook"), b("pinned", "Pin it")), true) { a ->
            val task = a.strOrNull("task_id")?.let { dao.task(it) ?: throw IllegalArgumentException("Task not found") }
            val projectId = task?.projectId ?: dao.activeProject()?.id ?: throw IllegalArgumentException("No active project")
            val n = Note(projectId = projectId, title = a.str("title"), body = a.strOrNull("body") ?: "", taskId = task?.id, habitId = task?.habitId, phaseId = task?.phaseId, pinned = a.boolOrNull("pinned") ?: false)
            repo.saveNote(n, SRC_AI); enc(n)
        },
        Action("update_note", "Change a note. Give only what changes; append adds text to the end.", listOf(s("note_id", "Note id", true), s("title", "Title"), s("body", "Replace the body"), s("append", "Add to the end"), b("pinned", "Pin")), true) { a ->
            val n = dao.note(a.str("note_id")) ?: throw IllegalArgumentException("Note not found")
            val body = a.strOrNull("body") ?: n.body
            val next = n.copy(title = a.strOrNull("title") ?: n.title, body = a.strOrNull("append")?.let { body.trimEnd() + "\n\n" + it } ?: body, pinned = a.boolOrNull("pinned") ?: n.pinned)
            repo.saveNote(next, SRC_AI); enc(next)
        },
        Action("delete_note", "Delete a note (kept in the recycle bin for ever).", listOf(s("note_id", "Note id", true)), true) { a -> repo.deleteNote(a.str("note_id"), SRC_AI); ok() },
        Action("create_deck", "Create a flashcard deck in the active project.", listOf(s("name", "Name", true), s("description", "Description"), s("habit_id", "Belongs to this habit"), s("task_id", "Belongs to this task")), true) { a ->
            val projectId = dao.activeProject()?.id ?: throw IllegalArgumentException("No active project")
            enc(repo.createDeck(projectId, a.str("name"), a.strOrNull("description") ?: "", a.strOrNull("habit_id"), a.strOrNull("task_id"), SRC_AI))
        },
        Action("create_cards", "Add flashcards in one call, under a task (preferred) or a deck. Front and back are Markdown. Set reverse to also add the back-to-front card.",
            listOf(s("task_id", "The task the cards are about"), s("deck_id", "A deck, if not filed under a task"), Param("cards", "array", "Cards to add", true, items = buildJsonObject {
                put("type", "object")
                put("properties", buildJsonObject {
                    put("front", buildJsonObject { put("type", "string") }); put("back", buildJsonObject { put("type", "string") })
                    put("reverse", buildJsonObject { put("type", "boolean"); put("description", "Also add the reverse card") })
                })
                put("required", JsonArray(listOf(JsonPrimitive("front"), JsonPrimitive("back"))))
            })), true) { a ->
            val taskId = a.strOrNull("task_id"); val deckId = a.strOrNull("deck_id")
            if (taskId == null && deckId == null) throw IllegalArgumentException("Give task_id or deck_id")
            val made = a.array("cards").flatMap { e ->
                val o = e.jsonObject
                repo.createCard(deckId, o["front"]!!.jsonPrimitive.content, o["back"]?.jsonPrimitive?.contentOrNull ?: "", taskId = taskId,
                    reverse = o["reverse"]?.jsonPrimitive?.booleanOrNull == true, source = SRC_AI)
            }
            buildJsonObject { put("created", made.size); put("card_ids", JsonArray(made.map { JsonPrimitive(it.id) })) }
        },
        Action("list_task_cards", "The flashcards of one task with their FSRS state (stability in days, difficulty 1 to 10, due).", listOf(s("task_id", "Task id", true)), false) { a ->
            enc(dao.cardsOfTask(a.str("task_id")))
        },
        Action("update_card", "Change a card's text or suspend it. Its reverse card follows.", listOf(s("card_id", "Card id", true), s("front", "Front", true), s("back", "Back", true), b("suspended", "Suspend")), true) { a ->
            repo.updateCard(a.str("card_id"), a.str("front"), a.str("back"), a.boolOrNull("suspended"), SRC_AI); ok()
        },
        Action("add_reverse_card", "Add the back-to-front card for a card.", listOf(s("card_id", "Card id", true)), true) { a -> enc(repo.addReverse(a.str("card_id"), SRC_AI)) },
        Action("move_card", "File a card (and its reverse) under another task.", listOf(s("card_id", "Card id", true), s("task_id", "Task id", true)), true) { a ->
            repo.moveCard(a.str("card_id"), a.str("task_id"), SRC_AI); ok()
        },
        Action("review_card", "Record an answer for a card: 1 again, 2 hard, 3 good, 4 easy. FSRS reschedules it.", listOf(s("card_id", "Card id", true), i("grade", "1 to 4", true)), true) { a ->
            enc(repo.reviewCard(a.str("card_id"), a.int("grade"), source = SRC_AI))
        },
        Action("delete_card", "Delete a card (a front card takes its reverse with it).", listOf(s("card_id", "Card id", true)), true) { a -> repo.deleteCard(a.str("card_id"), SRC_AI); ok() },

        // ------------------------------- sync (Kindle and other devices) -------------------------------
        Action("sync_pull", "Changes to cards, decks, notes and reviews after a cursor, plus the active project's tasks and habits. Start with since=0; repeat with the returned cursor while more is true.",
            listOf(i("since", "Cursor from the last pull, 0 the first time", true), i("limit", "Rows per table, default 2000")), false) { a ->
            enc(repo.syncPull(a.long("since").coerceAtLeast(0), (a.intOrNull("limit") ?: 2000).coerceIn(1, 5000)))
        },
        Action("sync_push", "Send changes made on another device: reviews (added once each by id, then the cards are rescheduled by replaying every review) and edited cards, decks and notes (latest edit wins). Safe to repeat.",
            listOf(Param("batch", "object", "A SyncBatch: deviceId plus any of cards, decks, notes, reviews, in the same shape sync_pull returns", true)), true) { a ->
            val batch = json.decodeFromJsonElement(SyncBatch.serializer(), a.obj("batch"))
            enc(repo.syncPush(batch))
        },

        // ------------------------------- subtasks -------------------------------
        Action("list_subtasks", "The checklist of a task.", listOf(s("task_id", "Task id", true)), false) { a ->
            enc(dao.allSubtasks().filter { it.taskId == a.str("task_id") && it.deletedAt == null }.sortedBy { it.sortOrder })
        },
        Action("add_subtask", "Add a checklist item to a task.", listOf(s("task_id", "Task id", true), s("title", "Title", true)), true) { a ->
            enc(repo.addSubtask(a.str("task_id"), a.str("title"), SRC_AI))
        },
        Action("update_subtask", "Rename a subtask or tick it off.", listOf(s("subtask_id", "Subtask id", true), s("title", "New title"), b("done", "Ticked off")), true) { a ->
            repo.updateSubtask(a.str("subtask_id"), a.strOrNull("title"), a.boolOrNull("done"), SRC_AI); ok()
        },
        Action("delete_subtask", "Delete a subtask (kept in the recycle bin).", listOf(s("subtask_id", "Subtask id", true)), true) { a -> repo.deleteSubtask(a.str("subtask_id"), SRC_AI); ok() },

        // ------------------------------- KPIs -------------------------------
        Action("list_kpis", "KPIs (daily measures) of a project with their statistics: success rate, streaks, days since the last slip, totals and averages. Entries are in the kpi_entries table (day = days since 1970-01-01).",
            listOf(s("project_id", "Project id; default the active project"), b("with_entries", "Also return every day's value")), false) { a ->
            val pid = a.strOrNull("project_id") ?: dao.activeProject()?.id ?: throw IllegalArgumentException("No active project")
            val today = LocalDate.now()
            buildJsonArray {
                dao.kpisOf(pid).filter { it.deletedAt == null }.forEach { k ->
                    val entries = dao.entriesOf(k.id)
                    val st = KpiStats.summary(k, entries, today, Instant.ofEpochMilli(k.createdAt).atZone(ZoneId.systemDefault()).toLocalDate())
                    add(buildJsonObject {
                        put("kpi", enc(k)); put("goal", KpiStats.goal(k))
                        put("stats", buildJsonObject {
                            put("recorded_days", st.recorded); put("good_days", st.good); put("slips", st.slips); st.rate?.let { put("success_rate", it) }
                            put("streak", st.streak); put("best_streak", st.bestStreak); st.sinceSlip?.let { put("days_since_slip", it) }
                            put("total", st.total); st.average?.let { put("average", it) }; st.last7?.let { put("last_7_days", it) }; st.last30?.let { put("last_30_days", it) }
                        })
                        entries.firstOrNull { it.day == today.toEpochDay() }?.let { put("today", it.value) }
                        if (a.boolOrNull("with_entries") == true) putJsonArray("entries") { entries.sortedBy { it.day }.forEach { e -> add(buildJsonObject { put("date", LocalDate.ofEpochDay(e.day).toString()); put("value", e.value); if (e.note.isNotBlank()) put("note", e.note) }) } }
                    })
                }
            }
        },
        Action("list_mistakes", "List the mistake log: each mistake with its habit, task, what happened, the lesson, whether it is learned, and its linked notes and sources.",
            listOf(s("project_id", "Default the active project")), false) { a ->
            val pid = a.strOrNull("project_id") ?: dao.activeProject()?.id
            val notes = dao.allMistakeNotes().groupBy { it.mistakeId }
            val srcs = dao.allSourceLinks().filter { it.targetType == "MISTAKE" }.groupBy { it.targetId }
            buildJsonObject {
                put("mistakes", kotlinx.serialization.json.JsonArray(dao.allMistakes().filter { it.deletedAt == null && (pid == null || it.projectId == pid) }.map { m ->
                    buildJsonObject {
                        put("id", m.id); put("title", m.title); m.habitId?.let { put("habit_id", it) }; m.taskId?.let { put("task_id", it) }
                        put("details", m.details); put("lesson", m.lesson); put("learned", m.learned); put("created_at", m.createdAt)
                        put("note_ids", kotlinx.serialization.json.JsonArray(notes[m.id].orEmpty().map { kotlinx.serialization.json.JsonPrimitive(it.noteId) }))
                        put("source_ids", kotlinx.serialization.json.JsonArray(srcs[m.id].orEmpty().map { kotlinx.serialization.json.JsonPrimitive(it.sourceId) }))
                    }
                }))
            }
        },
        Action("log_mistake", "Log a mistake to learn from, attributed to a habit and/or task (a task sets its habit).",
            listOf(s("title", "The mistake in a few words", true), s("habit_id", "Habit id"), s("task_id", "Task id"), s("details", "What happened"),
                s("lesson", "What to do differently"), s("project_id", "Default the active project")), true) { a ->
            val pid = a.strOrNull("project_id") ?: dao.activeProject()?.id ?: throw IllegalArgumentException("No active project")
            enc(repo.saveMistake(Mistake(projectId = pid, title = a.str("title"), habitId = a.strOrNull("habit_id"), taskId = a.strOrNull("task_id"),
                details = a.strOrNull("details") ?: "", lesson = a.strOrNull("lesson") ?: ""), SRC_AI))
        },
        Action("update_mistake", "Change a mistake: name, habit, task, what happened, lesson, or mark it learned.",
            listOf(s("mistake_id", "Mistake id", true), s("title", "Name"), s("habit_id", "Habit id"), s("task_id", "Task id, or empty to remove"), s("details", "What happened"),
                s("lesson", "The lesson"), b("learned", "Learned")), true) { a ->
            val m = dao.mistake(a.str("mistake_id")) ?: throw IllegalArgumentException("Mistake not found")
            enc(repo.saveMistake(m.copy(title = a.strOrNull("title") ?: m.title, habitId = a.strOrNull("habit_id") ?: m.habitId,
                taskId = a.strOrNull("task_id")?.let { it.ifBlank { null } } ?: m.taskId, details = a.strOrNull("details") ?: m.details,
                lesson = a.strOrNull("lesson") ?: m.lesson, learned = a.boolOrNull("learned") ?: m.learned), SRC_AI))
        },
        Action("attach_note_to_mistake", "Attach a note to a mistake (or detach it with detach=true).",
            listOf(s("mistake_id", "Mistake id", true), s("note_id", "Note id", true), b("detach", "Remove the link")), true) { a ->
            if (a.boolOrNull("detach") == true) repo.detachNoteFromMistake(a.str("mistake_id"), a.str("note_id"), SRC_AI)
            else repo.attachNoteToMistake(a.str("mistake_id"), a.str("note_id"), SRC_AI)
            ok()
        },
        Action("delete_mistake", "Move a mistake to the recycle bin (it can be restored).", listOf(s("mistake_id", "Mistake id", true)), true) { a ->
            repo.deleteMistake(a.str("mistake_id"), SRC_AI); ok()
        },
        Action("list_sources", "List sources: long-term references (PDFs, videos, articles, textbooks), with the habits and tasks each is linked to.",
            listOf(s("project_id", "Default the active project")), false) { a ->
            val pid = a.strOrNull("project_id") ?: dao.activeProject()?.id
            val links = dao.allSourceLinks().groupBy { it.sourceId }
            buildJsonObject {
                put("sources", kotlinx.serialization.json.JsonArray(dao.allSources().filter { it.deletedAt == null && (pid == null || it.projectId == pid) }.map { x ->
                    buildJsonObject {
                        put("id", x.id); put("title", x.title); put("kind", x.kind); put("url", x.url); put("has_file", x.file.isNotBlank())
                        put("author", x.author); put("description", x.description); put("starred", x.starred)
                        put("links", kotlinx.serialization.json.JsonArray(links[x.id].orEmpty().map { l -> buildJsonObject { put("type", l.targetType); put("id", l.targetId) } }))
                    }
                }))
            }
        },
        Action("create_source", "Add a source from a link (a YouTube video, an article, a PDF link, a book page). Files can only be uploaded by the user.",
            listOf(s("title", "Title", true), s("url", "Link", true), s("kind", "Type", false, SourceKind.all), s("author", "Author or channel"),
                s("description", "What it is for"), s("habit_id", "Link to this habit"), s("task_id", "Link to this task"), s("project_id", "Default the active project")), true) { a ->
            val pid = a.strOrNull("project_id") ?: dao.activeProject()?.id ?: throw IllegalArgumentException("No active project")
            val url = a.str("url")
            enc(repo.saveSource(Source(projectId = pid, title = a.str("title"), url = url,
                kind = a.strOrNull("kind")?.uppercase() ?: SourceKind.guess(url), author = a.strOrNull("author") ?: "",
                description = a.strOrNull("description") ?: ""), setOfNotNull(a.strOrNull("habit_id")), setOfNotNull(a.strOrNull("task_id")), SRC_AI))
        },
        Action("link_source", "Link a source to a habit, a task, a mistake or a note (or unlink it with unlink=true).",
            listOf(s("source_id", "Source id", true), s("target_type", "HABIT, TASK, MISTAKE or NOTE", true, listOf("HABIT", "TASK", "MISTAKE", "NOTE")),
                s("target_id", "Habit, task, mistake or note id", true), b("unlink", "Remove the link")), true) { a ->
            if (a.boolOrNull("unlink") == true) repo.unlinkSource(a.str("source_id"), a.str("target_id"), SRC_AI)
            else repo.linkSource(a.str("source_id"), a.str("target_type").uppercase(), a.str("target_id"), SRC_AI)
            ok()
        },
        Action("set_to_learn", "Mark a note, source, flashcard or mistake as To learn (value=false takes the mark off). For a mistake, To learn means not learned yet.",
            listOf(s("type", "What it is", true, listOf("NOTE", "SOURCE", "CARD", "MISTAKE")), s("id", "Its id", true), b("value", "true to mark (the default), false to unmark")), true) { a ->
            repo.setToLearn(a.str("type").uppercase(), a.str("id"), a.boolOrNull("value") ?: true, SRC_AI); ok()
        },
        Action("delete_source", "Move a source to the recycle bin (it can be restored).", listOf(s("source_id", "Source id", true)), true) { a ->
            repo.deleteSource(a.str("source_id"), SRC_AI); ok()
        },
        Action("create_kpi", "Create a KPI: a daily measure. YES_NO (did it happen) or NUMBER (an amount). negative=true for something to avoid. target: daily goal for NUMBER (a limit when negative).",
            listOf(s("name", "Name", true), s("kind", "Type", true, listOf(KpiKind.YES_NO, KpiKind.NUMBER)), b("negative", "Something to avoid"),
                s("unit", "Unit for numbers, e.g. pages"), Param("target", "number", "Daily goal or limit (NUMBER only)"), s("habit_id", "Attach to this habit"), s("project_id", "Default the active project")), true) { a ->
            val pid = a.strOrNull("project_id") ?: dao.activeProject()?.id ?: throw IllegalArgumentException("No active project")
            enc(repo.createKpi(pid, a.strOrNull("habit_id"), a.str("name"), a.str("kind").uppercase(), a.boolOrNull("negative") ?: false, a.strOrNull("unit") ?: "", a.doubleOrNull("target"), SRC_AI))
        },
        Action("update_kpi", "Change a KPI's name, habit, unit, target or direction (its type stays).",
            listOf(s("kpi_id", "KPI id", true), s("name", "Name"), b("negative", "Something to avoid"), s("unit", "Unit"), Param("target", "number", "Daily goal or limit; negative number removes it"), s("habit_id", "Habit id, or empty for the whole project")), true) { a ->
            val k = dao.kpi(a.str("kpi_id")) ?: throw IllegalArgumentException("KPI not found")
            val t = a.doubleOrNull("target")
            repo.updateKpi(k.copy(name = a.strOrNull("name") ?: k.name, negative = a.boolOrNull("negative") ?: k.negative, unit = a.strOrNull("unit") ?: k.unit,
                target = if (t == null) k.target else t.takeIf { it >= 0 }, habitId = a.strOrNull("habit_id")?.let { it.ifBlank { null } } ?: k.habitId), SRC_AI); ok()
        },
        Action("delete_kpi", "Delete a KPI (kept in the recycle bin with its entries).", listOf(s("kpi_id", "KPI id", true)), true) { a -> repo.deleteKpi(a.str("kpi_id"), SRC_AI); ok() },
        Action("record_kpi", "Record a KPI's value for a day (1 yes / 0 no, or the amount). Replaces that day. Omit value to clear the day.",
            listOf(s("kpi_id", "KPI id", true), Param("value", "number", "Value; omit to clear"), s("date", "YYYY-MM-DD; default today"), s("note", "Note")), true) { a ->
            repo.recordKpi(a.str("kpi_id"), a.strOrNull("date")?.let(LocalDate::parse) ?: LocalDate.now(), a.doubleOrNull("value"), a.strOrNull("note") ?: "", SRC_AI); ok()
        },

        // ------------------------------- time worked without the timer -------------------------------
        Action("log_past_session", "Log focus time that happened without the timer, exactly like a timed session (stats, calendar, review). Refused if it overlaps logged time or is in the future.",
            listOf(s("task_id", "Task id", true), s("start", "Start, ISO local date-time like 2026-03-01T14:00 or epoch ms", true), s("end", "End, same format", true),
                s("goal", "What was worked on", true), s("subtask_id", "Subtask id")), true) { a ->
            fun t(v: String): Long = v.toLongOrNull() ?: runCatching { java.time.OffsetDateTime.parse(v).toInstant().toEpochMilli() }.getOrNull()
                ?: java.time.LocalDateTime.parse(v).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            enc(repo.logPastSession(a.str("task_id"), t(a.str("start")), t(a.str("end")), a.str("goal"), a.strOrNull("subtask_id"), SRC_AI))
        },

        // ------------------------------- recycle bin -------------------------------
        Action("list_trash", "Everything in the recycle bin (it is never emptied).", emptyList(), false) {
            buildJsonArray { repo.trash().forEach { t -> add(buildJsonObject { put("kind", t.kind.name); put("id", t.id); put("title", t.title); put("where", t.where); put("deleted_at", iso(t.deletedAt)); put("deleted_by", t.deletedBy) }) } }
        },
        Action("restore_item", "Bring something back from the recycle bin.", listOf(s("kind", "Kind from list_trash", true, TrashKind.entries.map { it.name }), s("id", "Id", true)), true) { a ->
            repo.restoreItem(TrashKind.valueOf(a.str("kind").uppercase()), a.str("id"), SRC_AI); ok()
        },
        Action("list_ai_actions", "The log of tools the in-app assistant has run, oldest first after a cursor.", listOf(i("after_id", "Return entries after this id"), i("limit", "Maximum, default 100")), false) { a ->
            enc(dao.assistantActionsAfter(a.longOrNull("after_id") ?: 0, a.intOrNull("limit") ?: 100))
        },

        // ------------------------------- safety -------------------------------
        Action("backup_now", "Write a backup now, to app storage and the chosen backup folder.", emptyList(), true) {
            val err = app.backup.backup(BackupManager.KIND_MANUAL)
            buildJsonObject { put("ok", err == null || err.startsWith("No backup folder")); err?.let { put("message", it) } }
        },
    ) + LifeActions.build(app)

    private val byName = all.associateBy { it.name }

    /** Actions the current settings allow. */
    fun allowed(): List<Action> = if (app.prefs.apiAllowWrites) all else all.filter { !it.write }

    fun find(name: String): Action? = byName[name]

    suspend fun call(name: String, args: JsonObject, allowWrites: Boolean = app.prefs.apiAllowWrites): JsonElement {
        val a = byName[name] ?: throw NoSuchElementException("Unknown action '$name'")
        if (a.write && !allowWrites) throw SecurityException("Changes by AI are turned off in Settings")
        return a.run(Args(args))
    }
}
