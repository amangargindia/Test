package app.focusproject.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [Project::class, Phase::class, Habit::class, TaskItem::class, Session::class,
        Segment::class, Review::class, Note::class, EventLog::class,
        TaskDependency::class, Deck::class, Card::class, CardReview::class, LinkPreview::class],
    version = 2,
    exportSchema = true,
    // Additive only: version 2 adds tables. Every future change also gets a tested migration.
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): FocusDao

    companion object {
        const val NAME = "focus.db"

        /**
         * Never use fallbackToDestructiveMigration: a missing migration must crash loudly
         * (and the pre-update snapshot restores the data) rather than silently wipe it.
         */
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
    }
}
