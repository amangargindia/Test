package app.focusproject

import app.focusproject.data.Note
import app.focusproject.data.Phase
import app.focusproject.data.PhaseStatus
import app.focusproject.data.PhaseUnlocks
import app.focusproject.notes.Markdown
import app.focusproject.notes.NoteLinks
import app.focusproject.notes.Recordings
import app.focusproject.notes.WavWriter
import app.focusproject.study.CardAssistant
import app.focusproject.study.CardVoice
import app.focusproject.study.VoiceCommand
import app.focusproject.ui.screens.NoteSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Pure logic added in 1.6: voice deletes, note links and search, phase unlocks, recordings. */
class MegaBuildTest {
    @Test fun undoNeverDeletesSavedCardsButRemoveCardDoes() {
        assertEquals(listOf(VoiceCommand.RemoveCard), CardVoice.parse("Remove card."))
        assertEquals(listOf(VoiceCommand.RemoveCard), CardVoice.parse("delete the last card"))
        assertEquals(listOf(VoiceCommand.Undo), CardVoice.parse("Delete that."))

        val a = CardAssistant()
        CardVoice.parse("Question a? Answer b.").forEach { a.apply(it) }
        a.apply(VoiceCommand.Save)
        // A misheard "undo" with an empty draft keeps the saved card.
        assertTrue(a.apply(VoiceCommand.Undo).effects.none { it is CardAssistant.Effect.DeleteLast })
        // "Remove card" with a draft only clears the draft.
        CardVoice.parse("Question c?").forEach { a.apply(it) }
        assertTrue(a.apply(VoiceCommand.RemoveCard).effects.none { it is CardAssistant.Effect.DeleteLast })
        assertEquals("", a.draft.front)
        // With no draft it removes the last saved card.
        assertEquals(listOf(CardAssistant.Effect.DeleteLast), a.apply(VoiceCommand.RemoveCard).effects)
    }

    @Test fun noteLinkSuggestions() {
        val text = "See [[Kreb"
        assertEquals("Kreb", NoteLinks.query(text, text.length))
        assertNull(NoteLinks.query("See [[Krebs]] ok", 16))
        assertEquals(listOf("Krebs cycle", "The Krebs story"), NoteLinks.suggest("kreb", listOf("The Krebs story", "Krebs cycle", "Glycolysis")))
        val (out, cursor) = NoteLinks.complete(text, text.length, "Krebs cycle")
        assertEquals("See [[Krebs cycle]]", out)
        assertEquals(out.length, cursor)
        // An auto-closed "]]" after the cursor is not doubled.
        assertEquals("[[Krebs cycle]] x", NoteLinks.complete("[[Kr]] x", 4, "Krebs cycle").first)
    }

    @Test fun noteSearchMatchesEveryWordAndRanksTitlesFirst() {
        fun n(id: String, title: String, body: String) = Note(id = id, projectId = "p", title = title, body = body, updatedAt = id.toLong())
        val notes = listOf(n("1", "Cell biology", "osmosis and diffusion"), n("2", "Osmosis", "water across a membrane"), n("3", "Physics", "diffusion only"))
        assertEquals(listOf("2", "1"), NoteSearch.rank(notes, "osmosis").map { it.id })
        assertEquals(listOf("1"), NoteSearch.rank(notes, "osmosis diffusion").map { it.id })
        assertTrue(NoteSearch.snippet("x".repeat(200) + " membrane", "membrane").startsWith("..."))
    }

    @Test fun phasesOpenWhenTheirPrerequisitesAreDone() {
        val a = Phase(id = "a", projectId = "p", name = "A", status = PhaseStatus.ACTIVE)
        val b = Phase(id = "b", projectId = "p", name = "B", status = PhaseStatus.ACTIVE)
        val c = Phase(id = "c", projectId = "p", name = "C", unlockAfter = "a,b")
        val all = listOf(a, b, c)
        assertTrue(PhaseUnlocks.isLocked(c, all))
        assertTrue(PhaseUnlocks.openedBy(a, all).isEmpty())
        val withA = listOf(a.copy(status = PhaseStatus.DONE), b, c)
        assertEquals(listOf("c"), PhaseUnlocks.openedBy(b, withA).map { it.id })
        // A deleted prerequisite counts as done.
        assertFalse(PhaseUnlocks.isLocked(c, listOf(a.copy(status = PhaseStatus.DONE), b.copy(deletedAt = 1L), c)))
        assertTrue(PhaseUnlocks.wouldCycle("a", listOf("c"), all))
        assertFalse(PhaseUnlocks.wouldCycle("c", listOf("a"), all))
    }

    @Test fun recordingsAreValidWavFiles() {
        val f = File.createTempFile("rec", ".wav")
        val w = WavWriter(f)
        val samples = ShortArray(16_000 * 2) { (if (it % 2 == 0) 8000 else -8000).toShort() }
        w.write(samples, samples.size)
        w.close()
        assertEquals(44 + samples.size * 2L, f.length())
        assertEquals("RIFF", String(f.readBytes().copyOfRange(0, 4)))
        assertEquals(2, Recordings.seconds(f))
        val back = Recordings.read(f)
        assertEquals(samples.size, back.size)
        assertEquals(8000 / 32768f, back[0], 1e-6f)
        f.delete()
    }

    @Test fun picturesAreNotReadAloud() {
        val md = "# Title\n![picture](att:abc.jpg)\nSome text.\n```\ncode\n```"
        val spoken = Markdown.speakable(md)
        assertFalse("att:" in spoken)
        assertFalse("code" in spoken)
        assertTrue("Some text" in spoken)
        assertTrue(Markdown.parse(md).any { it is Markdown.Image })
        val t = Markdown.parse("| Word | Meaning | n |\n|:---|:---:|--:|\n| дом | house | 1 |\n\nafter").filterIsInstance<Markdown.Table>().single()
        assertEquals(listOf("Word", "Meaning", "n"), t.header); assertEquals(listOf(listOf("дом", "house", "1")), t.rows)
        assertEquals(listOf("left", "center", "right"), t.aligns)
    }
}
