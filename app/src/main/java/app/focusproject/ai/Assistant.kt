package app.focusproject.ai

import app.focusproject.life.LifeActions
import app.focusproject.study.CardWriter
import android.content.Context
import androidx.core.content.edit
import app.focusproject.BuildConfig
import app.focusproject.FocusApp
import app.focusproject.api.Actions
import app.focusproject.data.AssistantAction
import app.focusproject.data.AiRepeat
import app.focusproject.data.AiSchedule
import app.focusproject.data.AssistantChat
import app.focusproject.study.AiSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** How freely the assistant may change data. Reads are always allowed. */
enum class AssistantMode(val label: String, val detail: String) {
    ACT("Act on its own", "Makes the changes it thinks help, then tells you. Everything is logged and deletions go to the recycle bin."),
    ASK("Ask before each change", "Reads freely, but shows you every change first."),
    READ("Read only", "Looks and advises, never changes anything."),
}

/** Assistant preferences and its long-term memory about the user. */
class AssistantPrefs(context: Context) {
    private val sp = context.getSharedPreferences("assistant", Context.MODE_PRIVATE)

    var mode: AssistantMode
        get() = runCatching { AssistantMode.valueOf(sp.getString("mode", null) ?: "") }.getOrDefault(AssistantMode.ACT)
        set(v) = sp.edit { putString("mode", v.name) }
    /** Run a check-in the first time the assistant opens each day. */
    var dailyCheckIn: Boolean
        get() = sp.getBoolean("dailyCheckIn", true)
        set(v) = sp.edit { putBoolean("dailyCheckIn", v) }
    var lastCheckInDay: Long
        get() = sp.getLong("lastCheckInDay", -1)
        set(v) = sp.edit { putLong("lastCheckInDay", v) }
    /** The user has seen the key pop-up and chose "Later"; ask again only when they open the assistant. */
    var keyPromptDismissedAt: Long
        get() = sp.getLong("keyPromptDismissedAt", 0)
        set(v) = sp.edit { putLong("keyPromptDismissedAt", v) }

    /** Embeddings model for note search; empty means the service's default. */
    var embedModel: String
        get() = sp.getString("embedModel", "") ?: ""
        set(v) = sp.edit { putString("embedModel", v.trim()) }
    var embedRefusedKey: String
        get() = sp.getString("embedRefusedKey", "") ?: ""
        set(v) = sp.edit { putString("embedRefusedKey", v) }
    var embedRefusedAt: Long
        get() = sp.getLong("embedRefusedAt", 0)
        set(v) = sp.edit { putLong("embedRefusedAt", v) }

    data class Memory(val id: String, val text: String, val at: Long)

    var memories: List<Memory>
        get() = runCatching {
            Json.parseToJsonElement(sp.getString("memories", "[]")!!).jsonArray.map { e ->
                val o = e.jsonObject
                Memory(o["id"]!!.jsonPrimitive.content, o["text"]!!.jsonPrimitive.content, o["at"]!!.jsonPrimitive.content.toLong())
            }
        }.getOrDefault(emptyList())
        set(v) = sp.edit {
            putString("memories", buildJsonArray { v.forEach { m -> add(buildJsonObject { put("id", m.id); put("text", m.text); put("at", m.at) }) } }.toString())
        }
}

/**
 * The in-app assistant: a chat model that knows the app, sees all its data through the action catalogue
 * (plus read-only SQL over every table) and acts through the same command layer as the UI. Every tool it runs
 * is written to the assistant log; every change is also in the event log with source "ai".
 */
class Assistant(private val app: FocusApp, given: Actions? = null) {
    private val actions by lazy { given ?: Actions(app) }
    val settings = AiSettings(app)
    val prefs = AssistantPrefs(app)
    private val dao get() = app.repo.dao

    /** What the screen shows while the assistant works. */
    sealed class Step {
        data class Tool(val name: String, val args: JsonObject, val ok: Boolean, val write: Boolean) : Step()
        data class Thinking(val round: Int) : Step()
    }

    class Declined : Exception("The user declined this change")

    /** Actions the assistant gets as tools. Sync plumbing and the full export are left to query_sql. */
    private fun catalogue(): List<Actions.Action> = actions.all.filter { it.name !in HIDDEN }
        .filter { prefs.mode != AssistantMode.READ || !it.write }

    fun tools(): JsonArray = buildJsonArray {
        catalogue().forEach { a -> add(tool(a.name, a.description, clean(a.schema()))) }
        add(tool("remember", "Save a lasting fact about the user (goals, exam dates, preferences, what works for them). Shown to you in every future chat.",
            buildJsonObject { put("type", "object"); put("properties", buildJsonObject { put("text", buildJsonObject { put("type", "string"); put("description", "The fact, one sentence") }) }); put("required", JsonArray(listOf(JsonPrimitive("text")))) }))
        add(tool("search_notes_by_meaning", "Find notes by meaning, not only exact words (semantic search over every note, best first, with the matching passage). Use it to answer from the user's notes.",
            obj(mapOf("query" to prop("string", "What to look for, in plain words"), "limit" to prop("integer", "Maximum notes, default 8")), "query")))
        add(tool("list_scheduled_tasks", "AI tasks that run by themselves at set times (including the daily advice), with when they run next.", obj(emptyMap())))
        if (prefs.mode != AssistantMode.READ) {
            add(tool("schedule_task", "Schedule yourself to do something at a set time, once or repeating. At that time you run the prompt in a new chat on your own and the user gets a notification with your answer. Time is local HH:MM.",
                obj(mapOf("title" to prop("string", "Short name"), "prompt" to prop("string", "What to do then, written as an instruction to yourself"),
                    "time" to prop("string", "HH:MM, 24-hour, local time"), "repeat" to prop("string", "How often", AiRepeat_all),
                    "date" to prop("string", "For ONCE: YYYY-MM-DD; default today, or tomorrow if the time has passed"),
                    "days" to prop("string", "For WEEKLY: days like MON,WED,FRI")), "title", "prompt", "time", "repeat")))
            add(tool("update_scheduled_task", "Change or pause a scheduled task. Give only what changes.",
                obj(mapOf("task_id" to prop("string", "Id from list_scheduled_tasks"), "title" to prop("string", ""), "prompt" to prop("string", ""), "time" to prop("string", "HH:MM"),
                    "repeat" to prop("string", "", AiRepeat_all), "days" to prop("string", "MON,WED"), "date" to prop("string", "YYYY-MM-DD"), "enabled" to prop("boolean", "On or paused")), "task_id")))
            add(tool("delete_scheduled_task", "Delete a scheduled task (the daily advice can only be paused).", obj(mapOf("task_id" to prop("string", "")), "task_id")))
        }
        add(tool("forget", "Remove a saved memory that is wrong or out of date.",
            buildJsonObject { put("type", "object"); put("properties", buildJsonObject { put("memory_id", buildJsonObject { put("type", "string") }) }); put("required", JsonArray(listOf(JsonPrimitive("memory_id")))) }))
    }

    private val AiRepeat_all = AiRepeat.all
    private fun prop(type: String, d: String, enum: List<String>? = null) = buildJsonObject {
        put("type", type); if (d.isNotBlank()) put("description", d); enum?.let { put("enum", JsonArray(it.map { v -> JsonPrimitive(v) })) }
    }
    private fun obj(props: Map<String, JsonObject>, vararg required: String) = buildJsonObject {
        put("type", "object"); put("properties", JsonObject(props)); put("required", JsonArray(required.map { JsonPrimitive(it) }))
    }

    private fun tool(name: String, description: String, params: JsonObject) = buildJsonObject {
        put("type", "function")
        put("function", buildJsonObject { put("name", name); put("description", description); put("parameters", params) })
    }

    /** Some services (Gemini) refuse JSON schema keywords OpenAI allows; send the common subset. */
    private fun clean(e: JsonElement): JsonObject = cleanEl(e) as JsonObject
    private fun cleanEl(e: JsonElement): JsonElement = when (e) {
        is JsonObject -> JsonObject(e.filterKeys { it != "additionalProperties" }.mapValues { cleanEl(it.value) })
        is JsonArray -> JsonArray(e.map { cleanEl(it) })
        else -> e
    }

    suspend fun systemPrompt(): String {
        val now = ZonedDateTime.now()
        val overview = runCatching { actions.call("get_overview", JsonObject(emptyMap()), allowWrites = false).toString() }
            .getOrElse { "(could not load: ${it.message})" }.let { if (it.length > OVERVIEW_CHARS) it.take(OVERVIEW_CHARS) + " ...(cut; call get_overview or query_sql for the rest)" else it }
        val memories = prefs.memories
        val names = catalogue().joinToString(", ") { it.name }
        return """
            You are the assistant inside Focus, an Android study tracker (version ${BuildConfig.VERSION_NAME}). You work for the person using this phone.

            WHAT THE APP IS
            - Hierarchy: Project > Phase > Habit > Task > Subtask. Several projects can exist; one is ACTIVE (shown in the app). A phase is a stage of a project; habits are subjects or areas inside a phase; tasks belong to a habit and can depend on other tasks (locked until a condition is met: completed, started, or N minutes spent).
            - Time tracking: a session is focus time on one task (or subtask), Pomodoro or stopwatch. It is made of focus and break segments; every break has a reason. After a session the user reviews it: was the goal met (YES/PARTLY/NO), focus, energy and satisfaction 1 to 5, and a reflection. Time worked without the timer can be logged afterwards (log_past_session).
            - Notes: Markdown notes, often in a task's notebook. Flashcards: decks and cards attached to tasks, scheduled with FSRS; reviews are logged. A Kindle plugin syncs cards and notes (decks named "Kindle · book").
            - KPIs: daily measures the user records, YES_NO or NUMBER, to do or to avoid (negative), with an optional daily target or limit, attached to a project or a habit.
            - Rewards can be attached to tasks, habits, phases and projects. A recycle bin keeps every deleted item for ever (it is never emptied). There is also a phone focus lock, calendar sync and backups, which the user runs themselves.

            THE LIFE PROJECT
            - Besides the study projects there is one permanent, separate project: Life. It holds the journal, notes in notebooks (general notes, apart from the days of the journal and from the study notes of a project; list_notebooks, read_life_note, write_life_note, move_life_note), money (wallets, categories, expenses, income, budgets, bills, debts), people and birthdays, custom trackers, habits the user is breaking ("war mode"), books and quotes, collections, lists, life tasks and goals, subscriptions, and time trackers with a stopwatch. A payment can be marked avoidable or waste. A line starting with # in a journal entry makes a section such as "# Job"; journal_entry text can use them. "@Name" anywhere links to that person's page, so write people as @Name. It is NOT part of Project > Phase > Habit > Task: never file Life things under the study project, and never file study things in Life.
            - You work for the user by voice and text: when they say something like "spent 450 on dinner, slept 7 hours, no smoking today", log it straight away with the Life tools (log_expense, track, ...), then give a one-line summary of what you logged. Do not ask first unless something is unclear. Start with life_overview when the user asks about their life, money or day, and use life_recall for questions about their past ("when did I last meet...", "how was March"): it searches by meaning and gives totals the app has counted, so use those and do not add up yourself. Life tools never delete; deletions are done by the user in the app.
            - Life now: ${runCatching { LifeActions.summary(app) }.getOrDefault("(unavailable)").trim()}

            YOUR ACCESS
            - You can see all of the data. The overview below is only a summary. For anything else use the tools, and for deep analysis use get_schema once and then query_sql: read-only SQLite over every table (sessions, segments, reviews, tasks, notes, cards, card_reviews, kpis, kpi_entries, event_log and the rest). Times are epoch milliseconds; the phone's time zone is ${ZoneId.systemDefault().id}. Rows with deletedAt set are in the recycle bin. If something is not in a tool, it is in the database: query it rather than say you cannot see it.
            - Your tools: $names, remember, forget, search_notes_by_meaning (semantic note search), schedule_task and the other scheduled-task tools.
            - You can schedule yourself: when the user asks you to do something later or regularly ("remind me", "every evening check..."), or when a follow-up at a set time would clearly help, use schedule_task. At that time you run on your own and the user gets a notification with your answer. The daily advice is one such task.
            - Change mode: ${prefs.mode.label}. ${prefs.mode.detail}
            - Every tool you run is logged where the user can see it, and every change is also in the app's event log as made by "ai". Deletions go to the recycle bin and can be restored with restore_item. There is no way to empty the recycle bin, and you must not try to get around these safeguards.

            HOW TO WORK
            - Be proactive. Before answering, look at the data that matters. When you see something that would clearly help (a task that should be done or split, a missing review, a KPI not recorded today, a habit falling behind, overdue tasks, cards piling up), do it or offer it, and say what you did. For changes that are big, hard to undo or a matter of taste, propose first.
            - Never guess ids: read them from tool results. Prefer one tool call with many items (create_task_series, create_cards) over many calls.
            - Analyse with numbers: compare periods, find patterns by hour, weekday, habit and break reason, and turn them into concrete advice.
            - When you learn something lasting about the user (exam dates, goals, preferences), save it with remember.
            - Answer in the user's language, short and clear, in Markdown. No emoji. ${CardWriter.MATH_RULE} The app draws it. After changes, end with a short list of what you changed.

            NOW: ${now.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy, HH:mm"))}

            WHAT YOU REMEMBER ABOUT THE USER
            ${if (memories.isEmpty()) "(nothing yet)" else memories.joinToString("\n") { "- [${it.id}] ${it.text}" }}

            OVERVIEW (JSON)
            $overview
        """.trimIndent()
    }

    /**
     * Runs one user turn: appends [userText] to [history], then calls the model and its tools until it answers.
     * [approve] is asked before each change when the mode is ASK. Returns the updated history.
     */
    suspend fun send(
        chatId: String,
        history: List<JsonObject>,
        userText: String,
        onStep: (Step) -> Unit = {},
        onHistory: (List<JsonObject>) -> Unit = {},
        approve: suspend (name: String, args: JsonObject) -> Boolean = { _, _ -> true },
    ): List<JsonObject> {
        val msgs = history.toMutableList()
        msgs += buildJsonObject { put("role", "user"); put("content", userText) }
        onHistory(msgs.toList())
        val client = AiClient(settings)
        val tools = tools()
        val system = buildJsonObject { put("role", "system"); put("content", systemPrompt()) }
        val turnStart = msgs.size - 1
        for (round in 1..MAX_ROUNDS) {
            onStep(Step.Thinking(round))
            val reply = client.chat(JsonArray(listOf(system) + window(msgs, turnStart)), tools)
            val calls = (reply["tool_calls"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
            val text = (reply["content"] as? JsonPrimitive)?.contentOrNull
            msgs += buildJsonObject {
                put("role", "assistant")
                if (text != null) put("content", text) else if (calls.isEmpty()) put("content", "")
                if (calls.isNotEmpty()) put("tool_calls", JsonArray(calls))
            }
            if (calls.isEmpty()) { onHistory(msgs.toList()); save(chatId, msgs); return msgs }
            for (call in calls) {
                val fn = call["function"]?.jsonObject ?: continue
                val name = fn["name"]?.jsonPrimitive?.content ?: continue
                val args = parseArgs(fn["arguments"])
                val result = runTool(chatId, name, args, onStep, approve)
                msgs += buildJsonObject {
                    put("role", "tool")
                    put("tool_call_id", call["id"]?.jsonPrimitive?.contentOrNull ?: name)
                    put("content", if (result.length > RESULT_CHARS) result.take(RESULT_CHARS) + "\n...(cut at $RESULT_CHARS characters; narrow it with filters or query_sql with LIMIT)" else result)
                }
            }
            onHistory(msgs.toList())
            save(chatId, msgs)
        }
        msgs += buildJsonObject { put("role", "assistant"); put("content", "I stopped after $MAX_ROUNDS steps. Ask me to continue if there is more to do.") }
        onHistory(msgs.toList()); save(chatId, msgs)
        return msgs
    }

    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun parseArgs(e: JsonElement?): JsonObject = when (e) {
        is JsonObject -> e
        is JsonPrimitive -> e.contentOrNull?.takeIf { it.isNotBlank() }?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() } ?: JsonObject(emptyMap())
        else -> JsonObject(emptyMap())
    }

    /** Runs one tool and logs it. Errors go back to the model as text so it can correct itself. */
    suspend fun runTool(chatId: String, name: String, args: JsonObject, onStep: (Step) -> Unit = {},
                        approve: suspend (String, JsonObject) -> Boolean = { _, _ -> true }): String {
        val action = actions.find(name)
        val write = when (name) {
            "remember", "forget", "search_notes_by_meaning", "list_scheduled_tasks" -> false
            "schedule_task", "update_scheduled_task", "delete_scheduled_task" -> true
            else -> action?.write ?: false
        }
        val started = System.currentTimeMillis()
        var ok = true
        val result = try {
            if (name !in LOCAL && (action == null || name in HIDDEN)) throw IllegalArgumentException("Unknown tool '$name'")
            if (write && prefs.mode == AssistantMode.READ) throw SecurityException("Read-only mode: changes are turned off")
            if (write && prefs.mode == AssistantMode.ASK && !approve(name, args)) throw Declined()
            when (name) {
                "remember" -> {
                    val text = args["text"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    require(text.isNotBlank()) { "Nothing to remember" }
                    val m = AssistantPrefs.Memory("m" + System.currentTimeMillis().toString(36), text, System.currentTimeMillis())
                    prefs.memories = (prefs.memories + m).takeLast(MAX_MEMORIES)
                    buildJsonObject { put("ok", true); put("memory_id", m.id) }.toString()
                }
                "forget" -> {
                    val id = args["memory_id"]?.jsonPrimitive?.contentOrNull
                    val before = prefs.memories
                    before.firstOrNull { it.id == id }?.let { app.trashBox.memory(it, "AI assistant") }
                    buildJsonObject { put("ok", before.size != prefs.memories.size) }.toString()
                }
                "search_notes_by_meaning" -> buildJsonArray {
                    NoteIndex(app).search(args.s("query") ?: "", (args.s("limit")?.toIntOrNull() ?: 8).coerceIn(1, 30)).forEach { h ->
                        add(buildJsonObject { put("note_id", h.note.id); put("title", h.note.title); h.note.taskId?.let { put("task_id", it) }; put("passage", h.passage); put("score", h.score) })
                    }
                }.toString()
                "list_scheduled_tasks" -> buildJsonArray {
                    dao.aiSchedules().forEach { t ->
                        add(buildJsonObject {
                            put("task_id", t.id); put("title", t.title); put("prompt", t.prompt); put("when", AiScheduler.describe(t)); put("enabled", t.enabled)
                            put("kind", t.kind); t.nextRunAt?.let { put("next_run", java.time.Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toString()) }
                            if (t.lastResult.isNotBlank()) put("last_result", t.lastResult.take(300))
                        })
                    }
                }.toString()
                "schedule_task", "update_scheduled_task" -> {
                    val old = args.s("task_id")?.let { dao.aiSchedule(it) ?: throw IllegalArgumentException("Scheduled task not found") }
                    val base = old ?: AiSchedule(title = "", prompt = "", createdBy = "ai")
                    val minute = args.s("time")?.let { t -> val (h, m) = t.trim().split(":").map { it.trim().toInt() }; require(h in 0..23 && m in 0..59) { "Time must be HH:MM" }; h * 60 + m } ?: base.minuteOfDay
                    val repeat = args.s("repeat")?.uppercase() ?: base.repeat
                    require(repeat in AiRepeat_all) { "repeat must be one of $AiRepeat_all" }
                    val days = args.s("days")?.let { d -> d.split(',', ' ').filter { it.isNotBlank() }.fold(0) { acc, x ->
                        acc or (1 shl (java.time.DayOfWeek.entries.firstOrNull { it.name.startsWith(x.trim().uppercase().take(3)) }?.ordinal ?: throw IllegalArgumentException("Unknown day $x"))) } } ?: base.days
                    val onceDay = args.s("date")?.let { java.time.LocalDate.parse(it).toEpochDay() }
                        ?: base.onceDay?.takeIf { old != null }
                        ?: java.time.LocalDate.now().let { d -> if (java.time.LocalTime.now().let { it.hour * 60 + it.minute } >= minute) d.plusDays(1) else d }.toEpochDay()
                    if (repeat == AiRepeat.WEEKLY) require(days != 0) { "WEEKLY needs days" }
                    val next = base.copy(title = args.s("title") ?: base.title, prompt = args.s("prompt") ?: base.prompt, minuteOfDay = minute, repeat = repeat, days = days,
                        onceDay = if (repeat == AiRepeat.ONCE) onceDay else null,
                        enabled = args["enabled"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: base.enabled, nextRunAt = null, updatedAt = System.currentTimeMillis())
                    require(next.title.isNotBlank() && next.prompt.isNotBlank()) { "A scheduled task needs a title and a prompt" }
                    dao.upsertAiSchedule(next); AiScheduler.sync(app)
                    val saved = dao.aiSchedule(next.id)!!
                    buildJsonObject { put("ok", true); put("task_id", saved.id); put("when", AiScheduler.describe(saved)); saved.nextRunAt?.let { put("next_run", java.time.Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toString()) } }.toString()
                }
                "delete_scheduled_task" -> {
                    val t = dao.aiSchedule(args.s("task_id") ?: "") ?: throw IllegalArgumentException("Scheduled task not found")
                    if (t.kind == AiScheduler.ADVICE) { dao.upsertAiSchedule(t.copy(enabled = false)); AiScheduler.sync(app); buildJsonObject { put("ok", true); put("message", "The daily advice was paused (it cannot be deleted)") }.toString() }
                    else { app.trashBox.schedule(t, "AI assistant"); buildJsonObject { put("ok", true) }.toString() }
                }
                else -> actions.call(name, args, allowWrites = prefs.mode != AssistantMode.READ).toString()
            }
        } catch (t: Throwable) {
            ok = false
            buildJsonObject { put("ok", false); put("error", t.message ?: t.javaClass.simpleName) }.toString()
        }
        runCatching {
            dao.logAssistantAction(AssistantAction(chatId = chatId, tool = name, args = args.toString(), result = result.take(LOG_CHARS),
                ok = ok, write = write, durationMs = System.currentTimeMillis() - started))
        }
        onStep(Step.Tool(name, args, ok, write))
        return result
    }

    /**
     * What is sent: the conversation from a user message on, at most [WINDOW] messages; tool results from earlier
     * turns are shortened so long chats stay within the model's limits.
     */
    private fun window(msgs: List<JsonObject>, turnStart: Int): List<JsonObject> {
        var from = maxOf(0, msgs.size - WINDOW)
        while (from < msgs.size && from < turnStart && msgs[from]["role"]?.jsonPrimitive?.contentOrNull != "user") from++
        if (from > turnStart) from = turnStart
        return msgs.subList(from, msgs.size).mapIndexed { i, m ->
            val idx = from + i
            val content = (m["content"] as? JsonPrimitive)?.contentOrNull
            if (idx < turnStart && m["role"]?.jsonPrimitive?.contentOrNull == "tool" && content != null && content.length > OLD_RESULT_CHARS)
                JsonObject(m + ("content" to JsonPrimitive(content.take(OLD_RESULT_CHARS) + " ...(older result shortened)")))
            else m
        }
    }

    private suspend fun save(chatId: String, msgs: List<JsonObject>) {
        val old = dao.assistantChat(chatId)
        val title = old?.title?.takeIf { it.isNotBlank() } ?: msgs.firstOrNull { it["role"]?.jsonPrimitive?.contentOrNull == "user" }
            ?.get("content")?.jsonPrimitive?.contentOrNull?.lineSequence()?.firstOrNull()?.take(60).orEmpty()
        dao.upsertAssistantChat(AssistantChat(id = chatId, title = title, messages = JsonArray(msgs).toString(),
            createdAt = old?.createdAt ?: System.currentTimeMillis(), updatedAt = System.currentTimeMillis()))
    }

    companion object {
        val HIDDEN = setOf("sync_pull", "sync_push", "export_all")
        val LOCAL = setOf("remember", "forget", "search_notes_by_meaning", "list_scheduled_tasks", "schedule_task", "update_scheduled_task", "delete_scheduled_task")
        const val MAX_ROUNDS = 30
        const val WINDOW = 80
        const val RESULT_CHARS = 24_000
        const val OLD_RESULT_CHARS = 1_500
        const val OVERVIEW_CHARS = 14_000
        const val LOG_CHARS = 4_000
        const val MAX_MEMORIES = 60

        const val CHECK_IN = "Daily check-in: look at my data (today, the last 7 days, tasks, reviews still open, KPIs, flashcards due) " +
            "and tell me where I stand and what to do today. Take care of the obvious things yourself."

        fun parse(json: String): List<JsonObject> = runCatching { Json.parseToJsonElement(json).jsonArray.filterIsInstance<JsonObject>() }.getOrDefault(emptyList())

        /** A short label for a tool call, for the chat and the log. */
        fun label(name: String, args: JsonObject): String {
            val verb = name.replace('_', ' ').replaceFirstChar { it.uppercase() }
            val what = listOf("title", "name", "text", "goal", "query", "sql", "period").firstNotNullOfOrNull { k ->
                (args[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.takeIf { it.isNotBlank() }
            }
            return if (what == null) verb else "$verb: ${what.replace('\n', ' ').take(70)}"
        }
    }
}
