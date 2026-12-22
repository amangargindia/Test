package app.focusproject.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/*
 * Schema version 2: task dependencies, flashcards and the link preview cache.
 * Added by an automatic, additive migration: nothing from version 1 is changed or dropped.
 */

/** How a dependency is satisfied. */
object DependencyCriteria {
    /** The other task is marked done. */
    const val COMPLETED = "COMPLETED"
    /** At least [TaskDependency.minutes] of focus were logged on the other task. */
    const val TIME_SPENT = "TIME_SPENT"
    /** The other task has been started (at least one session). */
    const val STARTED = "STARTED"

    val all = listOf(COMPLETED, TIME_SPENT, STARTED)
    fun label(c: String, minutes: Int?) = when (c) {
        COMPLETED -> "completed"
        TIME_SPENT -> "${minutes ?: 0} min of focus logged"
        STARTED -> "started"
        else -> c
    }
}

/** [taskId] stays locked (hidden from the main list) until [dependsOnTaskId] meets [criteria]. */
@Serializable
@Entity(tableName = "task_dependencies", indices = [Index("taskId"), Index("dependsOnTaskId")])
data class TaskDependency(
    @PrimaryKey val id: String = newId(),
    val taskId: String,
    val dependsOnTaskId: String,
    val criteria: String = DependencyCriteria.COMPLETED,
    val minutes: Int? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
)

/** A flashcard deck. It can optionally belong to a habit or a task, so cards sit next to what they cover. */
@Serializable
@Entity(tableName = "decks", indices = [Index("projectId")])
data class Deck(
    @PrimaryKey val id: String = newId(),
    val projectId: String,
    val name: String,
    val description: String = "",
    val habitId: String? = null,
    val taskId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
    /** Order of the last change on this phone, for syncing other devices (see SyncSeq). */
    @ColumnInfo(defaultValue = "0") val syncSeq: Long = 0,
)

/** A flashcard with its spaced-repetition state. Front and back are Markdown. */
@Serializable
@Entity(tableName = "cards", indices = [Index("deckId"), Index("due"), Index("taskId"), Index("syncSeq")])
data class Card(
    @PrimaryKey val id: String = newId(),
    val deckId: String,
    val front: String,
    val back: String,
    val due: Long = System.currentTimeMillis(),
    /** Days until due when last scheduled (0 while learning). */
    val intervalDays: Double = 0.0,
    /** Left from the version 2 scheduler; not used by FSRS. */
    val ease: Double = 2.5,
    val reps: Int = 0,
    val lapses: Int = 0,
    val lastReviewedAt: Long? = null,
    val suspended: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
    /** The task this card is about. */
    val taskId: String? = null,
    /** The note the card was made from, if any. */
    val noteId: String? = null,
    /** For a reverse card: the card it mirrors. Editing that card updates this one. */
    val reverseOf: String? = null,
    /** FSRS state: NEW, LEARNING, REVIEW or RELEARNING. */
    @ColumnInfo(defaultValue = "NEW") val state: String = "NEW",
    @ColumnInfo(defaultValue = "0") val stability: Double = 0.0,
    @ColumnInfo(defaultValue = "0") val difficulty: Double = 0.0,
    /** Position in the learning steps. */
    @ColumnInfo(defaultValue = "0") val step: Int = 0,
    @ColumnInfo(defaultValue = "0") val syncSeq: Long = 0,
    /** The habit this card belongs to, for cards not tied to one task. */
    val habitId: String? = null,
    /** Marked "To learn": still to be studied properly. */
    @ColumnInfo(defaultValue = "0") val toLearn: Boolean = false,
)

/** One answer during a review: kept forever, so learning can be analysed later. */
@Serializable
@Entity(tableName = "card_reviews", indices = [Index("cardId"), Index("at"), Index("syncSeq")])
data class CardReview(
    @PrimaryKey val id: String = newId(),
    val cardId: String,
    val at: Long = System.currentTimeMillis(),
    /** 1 again, 2 hard, 3 good, 4 easy. */
    val grade: Int,
    val intervalBefore: Double,
    val intervalAfter: Double,
    /** FSRS state after this answer, kept for analysis; the schedule can always be replayed from grades. */
    val state: String? = null,
    val stability: Double? = null,
    val difficulty: Double? = null,
    /** Days since the previous answer. */
    val elapsedDays: Double? = null,
    /** Time spent before answering. */
    val durationMs: Long? = null,
    /** Which device recorded it (this phone, a Kindle...). */
    val deviceId: String? = null,
    @ColumnInfo(defaultValue = "0") val syncSeq: Long = 0,
)

/** Cache of fetched link previews. Not part of backups: it can always be fetched again. */
@Entity(tableName = "link_previews")
data class LinkPreview(
    @PrimaryKey val url: String,
    val title: String? = null,
    val description: String? = null,
    val siteName: String? = null,
    val imageUrl: String? = null,
    val failed: Boolean = false,
    val fetchedAt: Long = System.currentTimeMillis(),
)

/** Focus time per task, derived from sessions. */
data class TaskTime(val taskId: String, val focusMs: Long, val sessions: Int)

/** Due and total counts for a deck. */
data class DeckCount(val deckId: String, val total: Int, val due: Int)

/** Number of notes in a task's notebook. */
data class NoteCount(val taskId: String, val n: Int)

object RewardTarget { const val TASK = "TASK"; const val HABIT = "HABIT"; const val PHASE = "PHASE"; const val PROJECT = "PROJECT" }

/** A reward the user promised themselves for finishing a task, habit, phase or the project. */
@Serializable
@Entity(tableName = "rewards", indices = [Index("projectId"), Index(value = ["targetType", "targetId"])])
data class Reward(
    @PrimaryKey val id: String = newId(),
    val projectId: String,
    val targetType: String,
    val targetId: String,
    val text: String,
    /** When the goal was reached and the reward announced. */
    val earnedAt: Long? = null,
    /** When the user marked the reward as taken. */
    val claimedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
)


/** Version 6: a checklist inside a task. Done subtasks stay listed (ticked); deleting one keeps it for the recycle bin. */
@Serializable
@Entity(tableName = "subtasks", indices = [Index("taskId")])
data class Subtask(
    @PrimaryKey val id: String = newId(),
    val taskId: String,
    val title: String,
    val done: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
    /**
     * Focus time credited when the subtask was ticked off during (or right after) a session of its task (version 8).
     * Sessions started for the subtask itself are counted from the sessions, not here.
     */
    @androidx.room.ColumnInfo(defaultValue = "0") val spentMs: Long = 0,
    val doneAt: Long? = null,
)

/*
 * Version 9: KPIs, measures you define yourself and record once a day. Additive migration.
 */

object KpiKind {
    /** Done or not, each day. */
    const val YES_NO = "YES_NO"
    /** A number each day, with an optional unit and daily target. */
    const val NUMBER = "NUMBER"
}

/**
 * A measure you track every day, attached to a habit or to the whole project.
 *
 * [negative]: something to avoid. A "yes" (or any amount over [target]) is a slip; for a number without a target,
 * a good day is zero. Otherwise [target] is the daily goal to reach. Deleted KPIs go to the recycle bin and keep
 * their entries.
 */
@Serializable
@Entity(tableName = "kpis", indices = [Index("projectId"), Index("habitId")])
data class Kpi(
    @PrimaryKey val id: String = newId(),
    val projectId: String,
    val habitId: String? = null,
    val name: String,
    val kind: String = KpiKind.YES_NO,
    val negative: Boolean = false,
    val unit: String = "",
    val target: Double? = null,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
)

/** One day's value of a KPI: 1 or 0 for yes or no, the amount for a number. One per KPI per day. */
@Serializable
@Entity(tableName = "kpi_entries", indices = [Index("kpiId"), Index("day")])
data class KpiEntry(
    /** "<kpiId>:<day>", so recording a day again replaces it. */
    @PrimaryKey val id: String,
    val kpiId: String,
    /** Days since 1970-01-01 in the phone's time zone (LocalDate.toEpochDay). */
    val day: Long,
    val value: Double,
    val note: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
) {
    companion object { fun idOf(kpiId: String, day: Long) = "$kpiId:$day" }
}

/*
 * Schema version 10: the in-app AI assistant. Its chats, and a log of every tool it ran (reads and changes),
 * so the user can always see what the AI looked at and what it did.
 */

/** One conversation with the assistant; [messages] is the OpenAI-format message list as JSON (no system prompt). */
@Serializable
@Entity(tableName = "assistant_chats")
data class AssistantChat(
    @PrimaryKey val id: String = newId(),
    val title: String = "",
    val messages: String = "[]",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/** One tool call made by the assistant. Changes are also in the event log with source "ai". */
@Serializable
@Entity(tableName = "assistant_actions", indices = [Index("chatId"), Index("at")])
data class AssistantAction(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long = System.currentTimeMillis(),
    val chatId: String,
    val tool: String,
    val args: String,
    val result: String,
    val ok: Boolean,
    /** True when the tool changes data. */
    val write: Boolean,
    val durationMs: Long = 0,
)

/*
 * Schema version 11: AI tasks run on a schedule (the daily advice is one of them), and the notes index for
 * meaning-based search.
 */

/** How often an [AiSchedule] runs. */
object AiRepeat {
    const val ONCE = "ONCE"; const val DAILY = "DAILY"; const val WEEKDAYS = "WEEKDAYS"; const val WEEKLY = "WEEKLY"
    val all = listOf(ONCE, DAILY, WEEKDAYS, WEEKLY)
}

/**
 * Something the assistant does by itself at a set time: it runs [prompt] in a new chat, may act (by the assistant's
 * change mode), and posts a notification with its answer. [kind] ADVICE is the built-in daily advice.
 */
@Serializable
@Entity(tableName = "ai_schedules")
data class AiSchedule(
    @PrimaryKey val id: String = newId(),
    val title: String,
    val prompt: String,
    val repeat: String = AiRepeat.DAILY,
    /** Minutes after midnight, local time. */
    val minuteOfDay: Int = 8 * 60,
    /** For WEEKLY: days as a bit set, Monday = bit 0. */
    val days: Int = 0,
    /** For ONCE: the day (epoch day). */
    val onceDay: Long? = null,
    val enabled: Boolean = true,
    val kind: String = "TASK",
    val nextRunAt: Long? = null,
    val lastRunAt: Long? = null,
    val lastChatId: String? = null,
    val lastResult: String = "",
    val createdBy: String = "user",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/** A piece of a note, with its embedding (meaning vector) when the AI service gives one. */
@Entity(tableName = "note_chunks", indices = [Index("noteId")])
data class NoteChunk(
    @PrimaryKey val id: String,
    val noteId: String,
    val ord: Int,
    val text: String,
    /** Little-endian float32 vector, or null when no embedding service is available. */
    val vector: ByteArray? = null,
    val model: String = "",
    /** The note's updatedAt when this was made, to know when to redo it. */
    val noteUpdatedAt: Long,
)

/** What a source is. */
object SourceKind {
    const val PDF = "PDF"
    const val VIDEO = "VIDEO"
    const val ARTICLE = "ARTICLE"
    const val BOOK = "BOOK"
    /** An HTML page kept as a file (a saved Claude artifact, for example); it runs inside the app. */
    const val PAGE = "PAGE"
    const val OTHER = "OTHER"
    val all = listOf(PDF, VIDEO, ARTICLE, BOOK, PAGE, OTHER)
    fun label(k: String) = when (k) { PDF -> "PDF"; VIDEO -> "Video"; ARTICLE -> "Article"; BOOK -> "Textbook"; PAGE -> "HTML page"; else -> "Other" }
    /** A guess from a link: YouTube and Vimeo are videos, a .pdf link is a PDF, the rest are articles. */
    fun guess(url: String): String {
        val u = url.lowercase()
        return when {
            "youtube.com" in u || "youtu.be" in u || "vimeo.com" in u -> VIDEO
            u.substringBefore('?').endsWith(".pdf") -> PDF
            u.startsWith("http") -> ARTICLE
            else -> OTHER
        }
    }
}

/**
 * A long-term reference: a PDF, a video, an article or a textbook. Kept apart from notes, which are your own
 * writing. It has a link ([url]) or a file copied into the app ([file], a path under the app's files), or both.
 * Linked to habits and tasks through [SourceLink]. Deleted sources go to the recycle bin.
 */
@Serializable
@Entity(tableName = "sources", indices = [Index("projectId")])
data class Source(
    @PrimaryKey val id: String = newId(),
    val projectId: String,
    val title: String,
    val kind: String = SourceKind.OTHER,
    val url: String = "",
    /** The copied file's name under files/sources, or empty. */
    val file: String = "",
    val mime: String = "",
    val author: String = "",
    /** What it is for, chapters to read, and so on. */
    val description: String = "",
    val starred: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
    /** Marked "To learn": still to be studied properly. */
    @ColumnInfo(defaultValue = "0") val toLearn: Boolean = false,
)

object SourceTarget {
    const val HABIT = "HABIT"; const val TASK = "TASK"; const val MISTAKE = "MISTAKE"; const val NOTE = "NOTE"
    val all = listOf(HABIT, TASK, MISTAKE, NOTE)
}

/** A source linked to a habit, a task, a mistake or a note. */
@Serializable
@Entity(tableName = "source_links", indices = [Index("sourceId"), Index("targetId")])
data class SourceLink(
    /** "<sourceId>:<targetId>". */
    @PrimaryKey val id: String,
    val sourceId: String,
    val targetType: String,
    val targetId: String,
    val createdAt: Long = System.currentTimeMillis(),
) {
    companion object { fun idOf(sourceId: String, targetId: String) = "$sourceId:$targetId" }
}

/**
 * A mistake to learn from, attributed to a habit and, if it fits, a task. [details] is what happened, [lesson] what
 * to do differently. Sources link to it through [SourceLink] (target MISTAKE) and notes through [MistakeNote].
 * [learned] marks it as understood. Deleted mistakes go to the recycle bin.
 */
@Serializable
@Entity(tableName = "mistakes", indices = [Index("projectId"), Index("habitId"), Index("taskId")])
data class Mistake(
    @PrimaryKey val id: String = newId(),
    val projectId: String,
    val title: String,
    val habitId: String? = null,
    val taskId: String? = null,
    val details: String = "",
    val lesson: String = "",
    val learned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
)

/** A note attached to a mistake. Kept apart from the note itself so syncing notes never drops it. */
@Serializable
@Entity(tableName = "mistake_notes", indices = [Index("mistakeId"), Index("noteId")])
data class MistakeNote(
    /** "<mistakeId>:<noteId>". */
    @PrimaryKey val id: String,
    val mistakeId: String,
    val noteId: String,
    val createdAt: Long = System.currentTimeMillis(),
) {
    companion object { fun idOf(mistakeId: String, noteId: String) = "$mistakeId:$noteId" }
}
