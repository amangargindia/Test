package app.focusproject.data

import app.focusproject.power.Changes
import app.focusproject.FocusApp
import app.focusproject.ai.AiScheduler
import app.focusproject.ai.AssistantPrefs
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate

/**
 * The recycle bin for things that are not rows with a deletedAt: note recordings, off days, AI schedules, assistant
 * memories, break reasons, KPI entries and the files of sources that got another one. Deleting one keeps everything needed to put it back in `trash_box`.
 * Nothing in the bin is ever erased.
 */
class TrashBox(private val app: FocusApp) {
    private val dao get() = app.db.life()
    private val json = Json { ignoreUnknownKeys = true }

    private suspend fun keep(type: String, title: String, place: String, payload: String, by: String) {
        dao.putTrash(TrashEntry(type = type, title = title, place = place, payload = payload, deletedBy = by))
        app.changed(Changes.LIFE)
    }

    /** A recording stays where it is under another name, so lists no longer show it and backups still carry it. */
    suspend fun recording(f: File, place: String = "Recording") {
        val rel = f.relativeTo(app.filesDir).path
        val hidden = File(f.path + DELETED)
        check(!f.exists() || f.renameTo(hidden)) { "The recording could not be moved to the recycle bin" }
        keep(RECORDING, f.nameWithoutExtension, place, rel, "You")
    }

    suspend fun schedule(s: AiSchedule, by: String = "You") {
        keep(SCHEDULE, s.title, "Scheduled AI task", json.encodeToString(AiSchedule.serializer(), s), by)
        app.repo.dao.deleteAiSchedule(s.id); AiScheduler.sync(app)
    }

    suspend fun memory(m: AssistantPrefs.Memory, by: String = "You") {
        keep(MEMORY, m.text.take(80), "Assistant memory", m.at.toString() + "|" + m.id + "|" + m.text, by)
        AssistantPrefs(app).let { p -> p.memories = p.memories.filter { it.id != m.id } }
    }

    suspend fun offDay(d: LocalDate) {
        val reason = OffDays.load(app.prefs)[d] ?: return
        keep(OFF_DAY, "Off day $d: $reason", "Off days", "$d|$reason", "You")
        OffDays.remove(app.prefs, d)
    }

    suspend fun breakReason(r: CustomBreakReason) {
        keep(BREAK_REASON, r.label, "Break reasons", r.id, "You")
        BreakReasons.saveCustom(BreakReasons.custom.map { if (it.id == r.id) it.copy(hidden = true) else it })
    }

    /** A suggested card that was dropped before it was saved. */
    suspend fun draftCard(front: String, back: String, taskId: String) = keep(DRAFT_CARD, front.take(80), "Suggested card", front + SPLIT + back + SPLIT + taskId, "You")

    /** The file [s] had before another was put in its place. It stays on the phone. */
    suspend fun sourceFile(s: Source) = keep(SOURCE_FILE, s.title, "Earlier file of a source", listOf(s.id, s.file, s.mime).joinToString("|"), "You")

    suspend fun restore(e: TrashEntry) {
        when (e.type) {
            RECORDING -> { val f = File(app.filesDir, e.payload); val hidden = File(f.path + DELETED); if (hidden.exists()) check(hidden.renameTo(f)) { "The recording could not be put back" } }
            SCHEDULE -> { app.repo.dao.upsertAiSchedule(json.decodeFromString(AiSchedule.serializer(), e.payload)); AiScheduler.sync(app) }
            MEMORY -> { val (at, id, text) = e.payload.split("|", limit = 3); AssistantPrefs(app).let { p -> p.memories = p.memories.filter { it.id != id } + AssistantPrefs.Memory(id, text, at.toLong()) } }
            OFF_DAY -> { val (d, r) = e.payload.split("|", limit = 2); OffDays.set(app.prefs, LocalDate.parse(d), r) }
            REWARD -> app.repo.dao.allRewards().firstOrNull { it.id == e.payload }?.let { app.repo.dao.upsertReward(it.copy(deletedAt = null, updatedAt = System.currentTimeMillis())) }
            KPI_ENTRY -> { val (id, day, v, note) = e.payload.split("|", limit = 4); app.repo.recordKpi(id, LocalDate.parse(day), v.toDouble(), note) }
            DRAFT_CARD -> { val (front, back, task) = e.payload.split(SPLIT, limit = 3); app.repo.createCard(null, front, back, taskId = task) }
            // The two files change places, so neither is lost.
            SOURCE_FILE -> { val (id, file, mime) = e.payload.split("|", limit = 3); app.repo.dao.source(id)?.let { s -> if (s.file.isNotBlank() && s.file != file) sourceFile(s); app.repo.dao.upsertSource(s.copy(file = file, mime = mime, updatedAt = System.currentTimeMillis())) } }
            BREAK_REASON -> BreakReasons.saveCustom(BreakReasons.custom.map { if (it.id == e.payload) it.copy(hidden = false) else it })
        }
        app.changed(Changes.LIFE)
    }

    companion object {
        const val DELETED = ".deleted"
        const val RECORDING = "recording"
        const val SCHEDULE = "ai_schedule"
        const val MEMORY = "memory"
        const val OFF_DAY = "off_day"
        const val REWARD = "reward"
        const val KPI_ENTRY = "kpi_entry"
        const val DRAFT_CARD = "draft_card"
        private const val SPLIT = "\n\u0001\n"
        const val BREAK_REASON = "break_reason"
        const val SOURCE_FILE = "source_file"
    }
}
