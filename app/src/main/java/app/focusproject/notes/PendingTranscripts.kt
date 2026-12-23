package app.focusproject.notes

import android.content.Context
import app.focusproject.FocusApp
import app.focusproject.data.Note
import app.focusproject.voice.VoiceConfig
import app.focusproject.voice.WhisperModels
import kotlinx.coroutines.sync.Mutex
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Voice-note recordings whose words are not in their note yet. Each such recording has a small
 * `.pending` file beside it saying which note it belongs to. The marker is removed only once the
 * text is safely in the note, so if Whisper was missing or failed, or the phone stopped, the
 * recording is written out later and added to the note (or becomes a note of its own).
 */
object PendingTranscripts {
    /** Recordings still being made or waiting in an unsaved draft: left alone until released. */
    private val held = ConcurrentHashMap.newKeySet<String>()
    private val running = Mutex()

    data class Target(val noteId: String, val projectId: String, val taskId: String?, val habitId: String?, val phaseId: String?)

    fun marker(f: File) = File(f.parentFile, f.nameWithoutExtension + ".pending")

    fun mark(f: File, t: Target) {
        marker(f).writeText(JSONObject().apply {
            put("noteId", t.noteId); put("projectId", t.projectId)
            put("taskId", t.taskId ?: ""); put("habitId", t.habitId ?: ""); put("phaseId", t.phaseId ?: "")
        }.toString())
    }

    /** The recording's words are in its note: nothing left to do. */
    fun done(f: File) { marker(f).delete() }

    fun isPending(f: File) = marker(f).isFile

    fun hold(f: File) { held += f.path }
    fun release(f: File) { held -= f.path }

    /** Every recording waiting to be written out (except held ones), oldest first. */
    fun waiting(context: Context): List<File> =
        File(context.filesDir, "recordings").walkTopDown()
            .filter { it.isFile && it.name.endsWith(".pending") }
            .map { File(it.parentFile, it.nameWithoutExtension + ".wav") }
            .filter { w ->
                if (!w.isFile || w.length() <= 44) { marker(w).delete(); false } else w.path !in held
            }
            .sortedBy { it.name }.toList()

    /**
     * Whisper settings that can run now: the chosen model if it is downloaded, else any downloaded
     * one. Null when Whisper cannot run on this phone or no model is downloaded.
     */
    fun whisperConfig(app: FocusApp): VoiceConfig? {
        if (app.whisper.unsupportedReason != null) return null
        val cfg = VoiceConfig.load(app.prefs)
        val chosen = WhisperModels.byId(cfg.model)?.takeIf { app.models.installed(it) }
        val model = chosen ?: app.models.installedModels().firstOrNull() ?: return null
        return cfg.copy(model = model.id, engine = VoiceConfig.ENGINE_WHISPER)
    }

    private fun target(f: File): Target? = runCatching {
        val o = JSONObject(marker(f).readText())
        fun opt(k: String) = o.optString(k).takeIf { it.isNotBlank() }
        Target(o.getString("noteId"), o.getString("projectId"), opt("taskId"), opt("habitId"), opt("phaseId"))
    }.getOrNull()

    private fun tries(app: FocusApp) = app.getSharedPreferences("transcript_tries", Context.MODE_PRIVATE)

    /** Three tries a day for each recording, counted before it starts: one that always fails, or never gets to its end, must not keep the phone busy. */
    private fun mayTry(app: FocusApp, f: File): Boolean {
        val today = java.time.LocalDate.now().toEpochDay()
        val (day, n) = tries(app).getString(f.name, "").orEmpty().split(',').let { (it.getOrNull(0)?.toLongOrNull() ?: 0L) to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
        if (day == today && n >= 3) return false
        tries(app).edit().putString(f.name, "$today,${if (day == today) n + 1 else 1}").commit()
        return true
    }

    /**
     * Writes out every waiting recording that Whisper can handle now and adds the text to its note.
     * Safe to call often: runs once at a time, and recordings that fail stay waiting. Returns how many
     * were done.
     */
    suspend fun run(app: FocusApp): Int {
        if (!running.tryLock()) return 0
        try {
            val cfg = whisperConfig(app) ?: return 0
            var count = 0
            for (f in waiting(app)) {
                val t = target(f) ?: run { done(f); null } ?: continue
                if (!mayTry(app, f)) continue
                val parts = StringBuilder()
                val ok = runCatching { Recordings.transcribe(app, f, cfg = cfg) { parts.append(it.trim()).append(' ') } }.isSuccess
                if (!ok) continue
                // The file may have been taken up again (a new recording with the same name cannot happen, but be safe).
                if (f.path in held) continue
                val text = parts.toString().trim()
                if (text.isNotEmpty()) addToNote(app, t, f, text)
                done(f)
                tries(app).edit().remove(f.name).apply()
                count++
            }
            return count
        } finally {
            running.unlock()
        }
    }

    private val stamp = SimpleDateFormat("d MMM, HH:mm", Locale.getDefault())

    /** When the recording was started, from its file name (yyyyMMdd-HHmmss). */
    fun startedAt(f: File): Date = runCatching { SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).parse(f.nameWithoutExtension) }.getOrNull()
        ?: Date(f.lastModified())

    private suspend fun addToNote(app: FocusApp, t: Target, f: File, text: String) {
        val repo = app.repo
        val existing = repo.dao.note(t.noteId)
        val label = "Voice recording, ${stamp.format(startedAt(f))}"
        if (existing != null) {
            val body = existing.body.trimEnd()
            repo.saveNote(existing.copy(body = (if (body.isEmpty()) "" else "$body\n\n") + "*$label, written out later:*\n\n$text"))
        } else {
            repo.saveNote(Note(id = t.noteId, projectId = t.projectId, taskId = t.taskId, habitId = t.habitId, phaseId = t.phaseId,
                title = "Voice note, ${stamp.format(startedAt(f))}", body = text))
        }
    }
}
