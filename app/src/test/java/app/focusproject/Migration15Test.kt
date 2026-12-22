package app.focusproject

import android.app.Application
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.focusproject.data.AppDatabase
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Version 14 to 15 adds the Life tables; existing data stays and the new tables work. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class Migration15Test {
    private val name = "migration15-test.db"
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test fun lifeTablesAppear() {
        helper.createDatabase(name, 14).apply {
            execSQL("INSERT INTO projects (id,name,description,color,status,selectedPhaseId,sortOrder,createdAt,updatedAt) VALUES ('p','Board exams','',1,'ACTIVE','ph',0,1,1)")
            close()
        }
        helper.runMigrationsAndValidate(name, 15, true).close()
        val db = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java, name).addMigrations(app.focusproject.data.MIGRATION_17_18).allowMainThreadQueries().build()
        runBlocking {
            assertEquals(1, db.dao().allProjects().size)
            db.life().put(LifeItem(kind = LifeKind.JOURNAL, title = "t", body = "b", day = 5))
            db.life().putTx(MoneyTx(kind = "EXPENSE", walletId = "w", amount = 10.0, day = 5))
            assertEquals(1, db.life().liveItems().size); assertEquals(1, db.life().liveTx().size)
        }
        db.close()
    }
}
