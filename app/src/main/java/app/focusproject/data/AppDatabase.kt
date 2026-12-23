package app.focusproject.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [Project::class, Phase::class, Habit::class, TaskItem::class, Session::class,
        Segment::class, Review::class, Note::class, EventLog::class,
        TaskDependency::class, Deck::class, Card::class, CardReview::class, LinkPreview::class, Reward::class, Subtask::class, Kpi::class, KpiEntry::class, AssistantChat::class, AssistantAction::class, AiSchedule::class, NoteChunk::class, Source::class, SourceLink::class, Mistake::class, MistakeNote::class, LifeItem::class, MoneyTx::class, LifeChunk::class, TrashEntry::class],
    version = 17,
    exportSchema = true,
    // Additive only: versions 2 and 6 add tables, versions 3 to 5 add columns. Every change has a tested migration.
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3, spec = AppDatabase.V3::class), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5), AutoMigration(from = 5, to = 6), AutoMigration(from = 6, to = 7), AutoMigration(from = 7, to = 8), AutoMigration(from = 8, to = 9), AutoMigration(from = 9, to = 10), AutoMigration(from = 10, to = 11),
        AutoMigration(from = 11, to = 12), AutoMigration(from = 12, to = 13), AutoMigration(from = 13, to = 14), AutoMigration(from = 14, to = 15), AutoMigration(from = 15, to = 16), AutoMigration(from = 16, to = 17)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): FocusDao
    abstract fun life(): LifeDao

    /** Version 3: cards learn their task from their deck, and existing rows get a sync order. */
    class V3 : androidx.room.migration.AutoMigrationSpec {
        override fun onPostMigrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
            db.execSQL("UPDATE cards SET taskId = (SELECT taskId FROM decks WHERE decks.id = cards.deckId) WHERE taskId IS NULL")
            db.execSQL("UPDATE cards SET syncSeq = updatedAt * 1000")
            db.execSQL("UPDATE decks SET syncSeq = updatedAt * 1000")
            db.execSQL("UPDATE notes SET syncSeq = updatedAt * 1000")
            db.execSQL("UPDATE card_reviews SET syncSeq = at * 1000")
        }
    }

    companion object {
        const val NAME = "focus.db"

        /**
         * Never use fallbackToDestructiveMigration: a missing migration must crash loudly
         * (and the pre-update snapshot restores the data) rather than silently wipe it.
         * For the same reason a damaged file is reported to [onDamaged] and never deleted (see [Damage]).
         */
        fun build(context: Context, onDamaged: (String) -> Unit = {}): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .openHelperFactory(KeepsDamaged(onDamaged))
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
    }
}
