package app.focusproject

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.focusproject.data.AppDatabase
import app.focusproject.data.BreakReason
import app.focusproject.data.BreakReasons
import app.focusproject.data.Prefs
import app.focusproject.data.Repository
import app.focusproject.data.SessionMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BreakReasonsTest {
    private lateinit var prefs: Prefs

    @Before fun setUp() {
        prefs = Prefs(ApplicationProvider.getApplicationContext())
        prefs.customBreakReasons = ""
        prefs.hiddenBreakReasons = emptySet()
        BreakReasons.init(prefs)
    }

    @Test fun addedReasonIsOfferedBeforeOtherAndNamed() {
        val key = BreakReasons.add("  Chai  ")
        assertTrue(key.startsWith(BreakReasons.PREFIX))
        val keys = BreakReasons.selectable().map { it.key }
        assertEquals(BreakReason.OTHER.name, keys.last())
        assertEquals(key, keys[keys.size - 2])
        assertEquals("Chai", BreakReasons.label(key))
        // Adding the same name again gives the same reason, not a copy.
        assertEquals(key, BreakReasons.add("chai"))
        assertEquals(1, BreakReasons.custom.size)
        // Outside callers can name it by key or by name.
        assertEquals(key, BreakReasons.parse("Chai"))
        assertEquals(key, BreakReasons.parse(key))
        assertEquals(BreakReason.PHONE.name, BreakReasons.parse("phone"))
        assertNull(BreakReasons.parse("nothing like this"))
    }

    @Test fun hiddenReasonsLeaveTheListButKeepTheirName() {
        val key = BreakReasons.add("Walk")
        BreakReasons.saveCustom(BreakReasons.custom.map { it.copy(hidden = true) })
        assertFalse(BreakReasons.selectable().any { it.key == key })
        assertEquals("Walk", BreakReasons.label(key))
        // Adding it again shows it again.
        assertEquals(key, BreakReasons.add("walk"))
        assertTrue(BreakReasons.selectable().any { it.key == key })

        prefs.hiddenBreakReasons = setOf(BreakReason.FOOD.name, BreakReason.OTHER.name)
        val keys = BreakReasons.selectable().map { it.key }
        assertFalse(BreakReason.FOOD.name in keys)
        assertTrue(BreakReason.OTHER.name in keys) // always offered
        // Typing a hidden built-in name brings it back.
        assertEquals(BreakReason.FOOD.name, BreakReasons.add("Food"))
        assertTrue(BreakReason.FOOD.name in BreakReasons.selectable().map { it.key })
    }

    @Test fun distractionFlagCountsForInsights() {
        val key = BreakReasons.add("Doomscrolling")
        assertFalse(BreakReasons.isDistraction(key))
        BreakReasons.saveCustom(BreakReasons.custom.map { it.copy(distraction = true) })
        assertTrue(BreakReasons.isDistraction(key))
        assertTrue(BreakReasons.isDistraction(BreakReason.PHONE.name))
        assertFalse(BreakReasons.isDistraction(BreakReason.REST.name))
    }

    @Test fun breakWithCustomReasonIsStoredByKeyAndSurvivesRename() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val repo = Repository(db)
            val p = repo.createProject("P", "", 0xFF3F51B5, "Phase 1")
            val h = repo.createHabit(p.selectedPhaseId!!, "H", 0xFF33B679, "h")
            val t = repo.createTask(h.id, "T", "", 60)
            val key = BreakReasons.add("Chai")
            val s = repo.startSession(t.id, SessionMode.STOPWATCH, "", null, null)
            Thread.sleep(10); repo.startBreak()
            Thread.sleep(10); repo.resumeFocus(key, "")
            Thread.sleep(10); repo.endSession()
            val seg = repo.dao.segments(s.id)[1]
            assertEquals(key, seg.reasonCategory)
            BreakReasons.saveCustom(BreakReasons.custom.map { it.copy(label = "Tea") })
            assertEquals("Tea", BreakReasons.label(seg.reasonCategory))
        } finally { db.close() }
    }
}
