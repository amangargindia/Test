package app.focusproject

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.focusproject.notes.PendingTranscripts
import app.focusproject.notes.Recordings
import app.focusproject.notes.WavWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PendingTranscriptsTest {
    private val ctx: Application = ApplicationProvider.getApplicationContext()

    private fun recording(noteId: String, name: String, samples: Int): java.io.File {
        val f = java.io.File(Recordings.dir(ctx, noteId).apply { mkdirs() }, "$name.wav")
        WavWriter(f).apply { write(ShortArray(samples) { (it % 200).toShort() }, samples); close() }
        return f
    }

    @Test fun recordingsWaitUntilWrittenOutAndHeldOnesAreLeftAlone() {
        val target = PendingTranscripts.Target("note-1", "project-1", "task-1", "habit-1", "phase-1")
        val a = recording("note-1", "20261218-090000", 16_000)
        val b = recording("note-1", "20261218-091500", 16_000)
        val empty = recording("note-1", "20261218-093000", 0)
        listOf(a, b, empty).forEach { PendingTranscripts.mark(it, target) }

        // An empty recording has nothing to write out: its marker goes.
        assertEquals(listOf(a, b), PendingTranscripts.waiting(ctx))
        assertFalse(PendingTranscripts.isPending(empty))

        // One still being recorded is not touched.
        PendingTranscripts.hold(b)
        assertEquals(listOf(a), PendingTranscripts.waiting(ctx))
        PendingTranscripts.release(b)

        PendingTranscripts.done(a)
        assertEquals(listOf(b), PendingTranscripts.waiting(ctx))
        assertTrue(a.isFile) // the sound itself stays in the note
        assertEquals("20261218-091500", java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(PendingTranscripts.startedAt(b)))
        PendingTranscripts.done(b)
        assertTrue(PendingTranscripts.waiting(ctx).isEmpty())
    }
}
