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

        val db = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java, name).addMigrations(app.focusproject.data.MIGRATION_17_18).allowMainThreadQueries().build()
        runBlocking {
            val dao = db.dao()
            assertEquals("Chapter 1", dao.allTasks().single().title)
            assertEquals("t", dao.allNotes().single().taskId)
            assertEquals(0, dao.allDecks().size)
            assertEquals(0, dao.dependencies().size)
        }
        db.close()
    }

    @Test fun version2To3LinksCardsToTasks() {
        helper.createDatabase(name, 2).apply {
            execSQL("INSERT INTO projects (id,name,description,color,status,selectedPhaseId,sortOrder,createdAt,updatedAt) VALUES ('p','Board exams','',1,'ACTIVE','ph',0,1,1)")
            execSQL("INSERT INTO phases (id,projectId,name,goal,status,sortOrder,createdAt,updatedAt) VALUES ('ph','p','Phase 1','','ACTIVE',0,1,1)")
            execSQL("INSERT INTO habits (id,phaseId,projectId,name,color,icon,sortOrder,archived,createdAt,updatedAt) VALUES ('h','ph','p','Maths',1,'book',0,0,1,1)")
            execSQL("INSERT INTO tasks (id,habitId,phaseId,projectId,title,notes,status,sortOrder,createdAt,updatedAt) VALUES ('t','h','ph','p','Chapter 1','','TODO',0,1,1)")
            execSQL("INSERT INTO decks (id,projectId,name,description,habitId,taskId,createdAt,updatedAt) VALUES ('d','p','Chapter 1','','h','t',5,5)")
            execSQL("INSERT INTO cards (id,deckId,front,back,due,intervalDays,ease,reps,lapses,lastReviewedAt,suspended,createdAt,updatedAt) VALUES ('c','d','Q','A',0,3,2.5,2,0,1000,0,5,7)")
            execSQL("INSERT INTO card_reviews (id,cardId,at,grade,intervalBefore,intervalAfter) VALUES ('r','c',1000,3,1,3)")
            close()
        }
        helper.runMigrationsAndValidate(name, 3, true).close()

        val db = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java, name).addMigrations(app.focusproject.data.MIGRATION_17_18).allowMainThreadQueries().build()
        runBlocking {
            val c = db.dao().card("c")!!
            assertEquals("t", c.taskId)
            assertEquals(7000L, c.syncSeq)
            assertEquals("Q", c.front)
        }
        db.close()
    }

    @Test fun version3To4AddsRewardsAndKeepsDueDates() {
        helper.createDatabase(name, 3).apply {
            execSQL("INSERT INTO projects (id,name,description,color,status,selectedPhaseId,sortOrder,createdAt,updatedAt) VALUES ('p','Board exams','',1,'ACTIVE','ph',0,1,1)")
            execSQL("INSERT INTO phases (id,projectId,name,goal,status,sortOrder,createdAt,updatedAt) VALUES ('ph','p','Phase 1','','ACTIVE',0,1,1)")
            execSQL("INSERT INTO habits (id,phaseId,projectId,name,color,icon,sortOrder,archived,createdAt,updatedAt) VALUES ('h','ph','p','Maths',1,'book',0,0,1,1)")
            execSQL("INSERT INTO tasks (id,habitId,phaseId,projectId,title,notes,status,sortOrder,dueDate,createdAt,updatedAt) VALUES ('t','h','ph','p','Chapter 1','','TODO',0,86400000,1,1)")
            close()
        }
        helper.runMigrationsAndValidate(name, 4, true).close()

        val db = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java, name).addMigrations(app.focusproject.data.MIGRATION_17_18).allowMainThreadQueries().build()
        runBlocking {
            assertEquals(86400000L, db.dao().task("t")!!.dueDate)
            assertEquals(0, db.dao().allRewards().size)
        }
        db.close()
    }

    @Test fun version4To5AddsPhaseUnlocksAndHabitCards() {
        helper.createDatabase(name, 4).apply {
            execSQL("INSERT INTO projects (id,name,description,color,status,selectedPhaseId,sortOrder,createdAt,updatedAt) VALUES ('p','Board exams','',1,'ACTIVE','ph',0,1,1)")
            execSQL("INSERT INTO phases (id,projectId,name,goal,status,sortOrder,createdAt,updatedAt) VALUES ('ph','p','Phase 1','','ACTIVE',0,1,1)")
            execSQL("INSERT INTO decks (id,projectId,name,description,createdAt,updatedAt,syncSeq) VALUES ('d','p','Deck','',1,1,1)")
            execSQL("INSERT INTO cards (id,deckId,front,back,due,intervalDays,ease,reps,lapses,suspended,createdAt,updatedAt,state,stability,difficulty,step,syncSeq) VALUES ('c','d','Q','A',1,0,2.5,0,0,0,1,1,'NEW',0,0,0,1)")
            close()
        }
        helper.runMigrationsAndValidate(name, 5, true).close()

        val db = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java, name).addMigrations(app.focusproject.data.MIGRATION_17_18).allowMainThreadQueries().build()
        runBlocking {
            assertEquals("", db.dao().phase("ph")!!.unlockAfter)
            assertEquals(null, db.dao().card("c")!!.habitId)
            assertEquals("Q", db.dao().card("c")!!.front)
        }
        db.close()
    }
}
