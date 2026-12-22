package app.focusproject.life

import app.focusproject.FocusApp
import app.focusproject.ai.AiScheduler
import app.focusproject.ai.AssistantPrefs
import app.focusproject.data.AiSchedule
import app.focusproject.data.BreakReasons
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.OffDays
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.time.LocalDate

/**
 * The recycle bin for things that are not rows of their own table with a deletedAt: recordings, AI schedules, what the
 * assistant remembers, off days and break reasons. Each is kept as a deleted Life row holding what is needed to put it back.
 */
object Bin {
    const val RECORDING = "Recording"; const val SCHEDULE = "AI schedule"; const val MEMORY = "Assistant memory"; const val OFFDAY = "Off day"; const val REASON = "Break reason"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private suspend fun keep(app: FocusApp, type: String, title: String, extra: String) {
        val t = System.currentTimeMillis()
        app.db.life().put(LifeItem(kind = LifeKind.BIN, tag = type, title = title, extra = extra, deletedAt = t))
        app.backup.requestSoon()
    }

    /** The file stays where it is under another name, so it is still in backups. */
    suspend fun recording(app: FocusApp, f: File) {
        val gone = File(f.path + ".deleted")
        if (!f.renameTo(gone)) error("The recording could not be moved to the recycle bin")
        keep(app, RECORDING, f.nameWithoutExtension.replace('-', ' '), buildJsonObject { put("path", f.relativeTo(app.filesDir).path) }.toString())
    }

    suspend fun schedule(app: FocusApp, s: AiSchedule) {
        keep(app, SCHEDULE, s.title, json.encodeToString(AiSchedule.serializer(), s))
        app.repo.dao.deleteAiSchedule(s.id); AiScheduler.sync(app)
    }

    suspend fun memory(app: FocusApp, m: AssistantPrefs.Memory) {
        keep(app, MEMORY, m.text.take(120), buildJsonObject { put("id", m.id); put("text", m.text); put("at", m.at) }.toString())
        AssistantPrefs(app).let { p -> p.memories = p.memories.filter { it.id != m.id } }
    }

    suspend fun offDay(app: FocusApp, d: LocalDate, reason: String) {
        keep(app, OFFDAY, "$reason, ${LifeLogic.dayLabel(d.toEpochDay())}", buildJsonObject { put("day", d.toString()); put("reason", reason) }.toString())
        OffDays.remove(app.prefs, d)
    }

    suspend fun reason(app: FocusApp, id: String, label: String) = keep(app, REASON, label, buildJsonObject { put("id", id); put("label", label) }.toString())

    suspend fun restore(app: FocusApp, b: LifeItem) {
        val o = runCatching { json.parseToJsonElement(b.extra).jsonObject }.getOrNull()
        fun s(k: String) = o?.get(k)?.jsonPrimitive?.content.orEmpty()
        when (b.tag) {
            RECORDING -> { val f = File(app.filesDir, s("path")); val gone = File(f.path + ".deleted"); if (gone.exists()) gone.renameTo(f) else if (!f.exists()) error("The recording is no longer on this phone") }
            SCHEDULE -> { app.repo.dao.upsertAiSchedule(json.decodeFromString(AiSchedule.serializer(), b.extra)); AiScheduler.sync(app) }
            MEMORY -> AssistantPrefs(app).let { p -> if (p.memories.none { it.id == s("id") }) p.memories = p.memories + AssistantPrefs.Memory(s("id"), s("text"), s("at").toLongOrNull() ?: b.createdAt) }
            OFFDAY -> OffDays.set(app.prefs, LocalDate.parse(s("day")), s("reason"))
            REASON -> BreakReasons.add(s("label"))
        }
        // The row has done its job: it is no longer in the bin, and is not shown anywhere.
        app.db.life().put(b.copy(deletedAt = null, flag = true, updatedAt = System.currentTimeMillis()))
    }
}
