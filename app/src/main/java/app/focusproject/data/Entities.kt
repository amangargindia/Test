package app.focusproject.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable
import java.util.UUID

/*
 * Data model. Hierarchy: Project > Phase > Habit > Task > Session > Segment.
 *
 * Rules that keep the dataset clean:
 *  - Every id is a random UUID string, never reused.
 *  - Every time is UTC epoch milliseconds. Sessions also keep the zone they were recorded in.
 *  - Rows are soft-deleted (deletedAt) and stay in the recycle bin for ever: nothing is ever erased.
 *  - Totals are always derived from segments; nothing else is the source of truth.
 */

fun newId(): String = UUID.randomUUID().toString()

object ProjectStatus { const val ACTIVE = "ACTIVE"; const val INACTIVE = "INACTIVE"; const val COMPLETED = "COMPLETED" }
object PhaseStatus { const val PLANNED = "PLANNED"; const val ACTIVE = "ACTIVE"; const val DONE = "DONE" }
object TaskStatus { const val TODO = "TODO"; const val DOING = "DOING"; const val DONE = "DONE" }
object SessionMode { const val POMODORO = "POMODORO"; const val STOPWATCH = "STOPWATCH" }
object SessionState { const val FOCUS = "FOCUS"; const val BREAK = "BREAK"; const val ENDED = "ENDED" }
object SegmentType { const val FOCUS = "FOCUS"; const val BREAK = "BREAK" }
object GoalOutcome { const val YES = "YES"; const val PARTLY = "PARTLY"; const val NO = "NO" }
object SyncState { const val NONE = "NONE"; const val PENDING = "PENDING"; const val SYNCED = "SYNCED"; const val DELETE_PENDING = "DELETE_PENDING" }

/** Fixed break reason categories, so statistics stay comparable. */
enum class BreakReason(val label: String) {
    REST("Rest"), FOOD("Food or drink"), DISTRACTION("Distraction"), PHONE("Phone"),
    INTERRUPTION("Interruption"), POMODORO("Planned Pomodoro break"), DEVICE_OFF("Device was off"), OTHER("Other");

    companion object {
        fun of(key: String?): BreakReason? = entries.firstOrNull { it.name == key }
        val selectable = listOf(REST, FOOD, DISTRACTION, PHONE, INTERRUPTION, POMODORO, OTHER)
    }
}

@Serializable
@Entity(tableName = "projects")
data class Project(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val description: String = "",
    val color: Long = 0xFF3F6BD8,
    val status: String = ProjectStatus.INACTIVE,
    val selectedPhaseId: String? = null,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val deletedAt: Long? = null,
)

@Serializable
@Entity(tableName = "phases", indices = [Index("projectId")])
data class Phase(
    @PrimaryKey val id: String = newId(),
    val projectId: String,
    val name: String,
    val goal: String = "",
    val status: String = PhaseStatus.PLANNED,
    val sortOrder: Int = 0,
    val startedAt: Long? = null,
    val endedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
    /**
     * Ids of phases (comma separated) that must be completed before this one opens. Empty: none.
     * Completing the last of them starts this phase.
     */
    @androidx.room.ColumnInfo(defaultValue = "") val unlockAfter: String = "",
)

@Serializable
@Entity(tableName = "habits", indices = [Index("phaseId"), Index("projectId")])
data class Habit(
    @PrimaryKey val id: String = newId(),
    val phaseId: String,
    val projectId: String,
    val name: String,
    val color: Long,
    val icon: String = "book",
    val sortOrder: Int = 0,
    val archived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
    /** Starred habits come first on Home and Plan (version 7). */
    @androidx.room.ColumnInfo(defaultValue = "0") val starred: Boolean = false,
)

@Serializable
@Entity(tableName = "tasks", indices = [Index("habitId"), Index("phaseId"), Index("projectId")])
data class TaskItem(
    @PrimaryKey val id: String = newId(),
    val habitId: String,
    val phaseId: String,
    val projectId: String,
    val title: String,
    val notes: String = "",
    val status: String = TaskStatus.TODO,
    val estimateMinutes: Int? = null,
    val dueDate: Long? = null,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val deletedAt: Long? = null,
    /** Starred tasks come first in their habit (version 7). */
    @androidx.room.ColumnInfo(defaultValue = "0") val starred: Boolean = false,
)

@Serializable
@Entity(tableName = "sessions", indices = [Index("taskId"), Index("habitId"), Index("phaseId"), Index("projectId"), Index("startedAt")])
data class Session(
    @PrimaryKey val id: String = newId(),
    val taskId: String,
    val habitId: String,
    val phaseId: String,
    val projectId: String,
    val mode: String,
    val goal: String,
    val focusMinutes: Int? = null,
    val breakMinutes: Int? = null,
    val state: String = SessionState.FOCUS,
    val startedAt: Long,
    val endedAt: Long? = null,
    /** Cached totals, recomputed from segments whenever a segment closes. */
    val focusMs: Long = 0,
    val breakMs: Long = 0,
    val zoneId: String,
    val lastHeartbeat: Long,
    val reviewed: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
    /** The subtask this session was started for (version 8); null for the whole task. */
    val subtaskId: String? = null,
    /** Focus time of this session already credited to subtasks ticked off during or right after it. */
    @androidx.room.ColumnInfo(defaultValue = "0") val splitFocusMs: Long = 0,
)

@Serializable
@Entity(tableName = "segments", indices = [Index("sessionId"), Index("startedAt")])
data class Segment(
    @PrimaryKey val id: String = newId(),
    val sessionId: String,
    val type: String,
    val startedAt: Long,
    val endedAt: Long? = null,
    val reasonCategory: String? = null,
    val reasonText: String = "",
    val calendarEventId: Long? = null,
    val syncState: String = SyncState.NONE,
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
)

@Serializable
@Entity(tableName = "reviews")
data class Review(
    @PrimaryKey val sessionId: String,
    val goalOutcome: String,
    val focusRating: Int,
    val energyRating: Int,
    val satisfactionRating: Int,
    val reflection: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Serializable
@Entity(tableName = "notes", indices = [Index("projectId")])
data class Note(
    @PrimaryKey val id: String = newId(),
    val projectId: String,
    val phaseId: String? = null,
    val habitId: String? = null,
    val taskId: String? = null,
    val title: String,
    val body: String = "",
    val pinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
    /** Order of the last change on this phone, for syncing other devices. */
    @androidx.room.ColumnInfo(defaultValue = "0") val syncSeq: Long = 0,
    /** Marked "To learn": still to be studied properly. */
    @androidx.room.ColumnInfo(defaultValue = "0") val toLearn: Boolean = false,
    /** Marked "Flashcards made": the cards for this note exist already. */
    @androidx.room.ColumnInfo(defaultValue = "0") val cardsMade: Boolean = false,
    /** Practice questions for this note, in Markdown. Kept on their own page: never shown in the note or the notes list. */
    @androidx.room.ColumnInfo(defaultValue = "''") val practice: String = "",
)

/** Audit trail of every command, with its source (user, ai, system). */
@Serializable
@Entity(tableName = "event_log", indices = [Index("at")])
data class EventLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long = System.currentTimeMillis(),
    val source: String,
    val command: String,
    val payload: String,
)

/** Flat row used by statistics: a segment together with its session's place in the hierarchy. */
data class SegmentRow(
    val id: String,
    val sessionId: String,
    val type: String,
    val startedAt: Long,
    val endedAt: Long?,
    val reasonCategory: String?,
    val taskId: String,
    val habitId: String,
    val phaseId: String,
    val projectId: String,
)
