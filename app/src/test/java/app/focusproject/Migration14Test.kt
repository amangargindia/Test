package app.focusproject

import android.app.Application
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.focusproject.data.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Version 13 to 14 adds the Flashcards made marker and the practice questions to notes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class Migration14Test {
    private val name = "migration14-test.db"
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test fun notesKeepTheirRows() {
        helper.createDatabase(name, 13).apply {
            execSQL("INSERT INTO projects (id,name,description,color,status,selectedPhaseId,sortOrder,createdAt,updatedAt) VALUES ('p','Board exams','',1,'ACTIVE','ph',0,1,1)")
            execSQL("INSERT INTO notes (id,projectId,title,body,pinned,createdAt,updatedAt,syncSeq,toLearn) VALUES ('n','p','Formulas','a+b',0,1,1,0,1)")
            close()
        }
        helper.runMigrationsAndValidate(name, 14, true).close()
        val db = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java, name).addMigrations(app.focusproject.data.MIGRATION_17_18).allowMainThreadQueries().build()
        runBlocking {
            val n = db.dao().allNotes().single()
            assertEquals("Formulas", n.title); assertFalse(n.cardsMade); assertEquals("", n.practice)
        }
        db.close()
    }
}
