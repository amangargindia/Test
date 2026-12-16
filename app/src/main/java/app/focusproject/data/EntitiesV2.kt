package app.focusproject.data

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
)

/** A flashcard with its spaced-repetition state. Front and back are Markdown. */
@Serializable
@Entity(tableName = "cards", indices = [Index("deckId"), Index("due")])
data class Card(
    @PrimaryKey val id: String = newId(),
    val deckId: String,
    val front: String,
    val back: String,
    val due: Long = System.currentTimeMillis(),
    val intervalDays: Double = 0.0,
    val ease: Double = 2.5,
    val reps: Int = 0,
    val lapses: Int = 0,
    val lastReviewedAt: Long? = null,
    val suspended: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
)

/** One answer during a review: kept forever, so learning can be analysed later. */
@Serializable
@Entity(tableName = "card_reviews", indices = [Index("cardId"), Index("at")])
data class CardReview(
    @PrimaryKey val id: String = newId(),
    val cardId: String,
    val at: Long = System.currentTimeMillis(),
    /** 1 again, 2 hard, 3 good, 4 easy. */
    val grade: Int,
    val intervalBefore: Double,
    val intervalAfter: Double,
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
