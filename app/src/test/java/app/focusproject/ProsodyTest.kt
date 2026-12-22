package app.focusproject

import app.focusproject.notes.Markdown
import app.focusproject.tts.Prosody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProsodyTest {
    @Test fun headingsParagraphsAndListsGetTheirOwnPauses() {
        val md = "# Photosynthesis\nPlants make food from light. They need water\nand carbon dioxide.\n\n- Light\n- Water\n- CO2\n\nThat is all."
        val p = Prosody.pieces(Markdown.speakable(md))
        assertEquals("Photosynthesis.", p[0].text); assertEquals(Prosody.PARAGRAPH_MS, p[0].pauseMs)
        assertEquals("Plants make food from light.", p[1].text); assertEquals(Prosody.SENTENCE_MS, p[1].pauseMs)
        // A sentence wrapped onto the next line is read as one sentence.
        assertEquals("They need water and carbon dioxide.", p[2].text); assertEquals(Prosody.PARAGRAPH_MS, p[2].pauseMs)
        assertEquals(listOf("Light.", "Water.", "CO2."), p.subList(3, 6).map { it.text })
        assertEquals(listOf(Prosody.LINE_MS, Prosody.LINE_MS, Prosody.PARAGRAPH_MS), p.subList(3, 6).map { it.pauseMs })
        assertEquals(Prosody.Piece("That is all.", 0), p.last())
    }

    @Test fun abbreviationsAndNumbersDoNotEndSentences() {
        assertEquals(listOf("Dr. Rao gave 3.5 marks, i.e. half.", "Next one."), Prosody.sentences("Dr. Rao gave 3.5 marks, i.e. half. Next one."))
        assertEquals(listOf("J. K. Rowling wrote it."), Prosody.sentences("J. K. Rowling wrote it."))
        assertEquals(listOf("Wait... what?", "Yes!"), Prosody.sentences("Wait... what? Yes!"))
    }

    @Test fun symbolsAreSaidAsWords() {
        assertEquals("Salt and water, for example, sea water, is 3 percent salt.", Prosody.normalize("Salt & water (e.g. sea water) is 3% salt."))
        assertEquals("Ice to water to steam", Prosody.normalize("Ice -> water → steam"))
        // Other languages keep their words; only punctuation changes.
        assertEquals("नमस्ते, चलिए पढ़ाई शुरू करते हैं।", Prosody.normalize("नमस्ते, चलिए पढ़ाई शुरू करते हैं।", "hi"))
    }

    @Test fun longSentencesSplitAtAClauseNotMidPhrase() {
        val long = "The mitochondria is the part of the cell that releases energy from food through respiration, and it has its own DNA; " +
            "this suggests that it was once a separate organism that came to live inside larger cells a very long time ago in the past."
        val p = Prosody.pieces(long)
        assertEquals(2, p.size); assertEquals(Prosody.CLAUSE_MS, p[0].pauseMs)
        assertTrue(p[0].text.endsWith("its own DNA;")); assertTrue(p[1].text.startsWith("this suggests"))
    }

    @Test fun tablesAreReadCellByCell() {
        val s = Markdown.speakable("| Word | Meaning |\n|---|---|\n| дом | house |")
        assertEquals("Word, Meaning\nдом, house", s)
    }
}
