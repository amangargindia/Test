package app.focusproject

import android.app.Application
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.focusproject.data.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Upgrading must keep every row written by version 1. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MigrationTest {
    private val name = "migration-test.db"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test fun version1To2KeepsData() {
        helper.createDatabase(name, 1).apply {
            execSQL("INSERT INTO projects (id,name,description,color,status,selectedPhaseId,sortOrder,createdAt,updatedAt) VALUES ('p','Board exams','',1,'ACTIVE','ph',0,1,1)")
            execSQL("INSERT INTO phases (id,projectId,name,goal,status,sortOrder,createdAt,updatedAt) VALUES ('ph','p','Phase 1','','ACTIVE',0,1,1)")
            execSQL("INSERT INTO habits (id,phaseId,projectId,name,color,icon,sortOrder,archived,createdAt,updatedAt) VALUES ('h','ph','p','Maths',1,'book',0,0,1,1)")
            execSQL("INSERT INTO tasks (id,habitId,phaseId,projectId,title,notes,status,sortOrder,createdAt,updatedAt) VALUES ('t','h','ph','p','Chapter 1','','TODO',0,1,1)")
            execSQL("INSERT INTO notes (id,projectId,taskId,title,body,pinned,createdAt,updatedAt) VALUES ('n','p','t','Formulas','a+b',0,1,1)")
            close()
        }
        helper.runMigrationsAndValidate(name, 2, true).close()

        val db = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java, name).allowMainThreadQueries().build()
        runBlocking {
            val dao = db.dao()
            assertEquals("Chapter 1", dao.allTasks().single().title)
            assertEquals("t", dao.allNotes().single().taskId)
            assertEquals(0, dao.allDecks().size)
            assertEquals(0, dao.dependencies().size)
        }
        db.close()
    }
}
