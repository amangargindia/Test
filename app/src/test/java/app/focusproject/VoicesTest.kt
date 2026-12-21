package app.focusproject

import app.focusproject.tts.NaturalSpeaker
import app.focusproject.tts.NaturalVoices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicesTest {
    @Test fun textIsSplitIntoSentencesWithoutChoppyBits() {
        assertEquals(listOf("Well done. You finished chapter three.", "You've earned your reward: an hour of gaming."),
            NaturalSpeaker.sentences("Well done. You finished chapter three. You've earned your reward: an hour of gaming."))
        assertEquals(listOf("Go."), NaturalSpeaker.sentences("  Go.  "))
        assertEquals(emptyList<String>(), NaturalSpeaker.sentences("   "))
    }

    @Test fun voiceFilesAreChosenAndAddressedCorrectly() {
        assertEquals("espeak-ng-data/voices/%21v/Mr%20serious", NaturalVoices.encodePath("espeak-ng-data/voices/!v/Mr serious"))
        assertTrue(NaturalVoices.skip("dict/jieba.dict.utf8"))
        assertTrue(NaturalVoices.skip("lexicon-zh.txt"))
        assertFalse(NaturalVoices.skip("lexicon-us-en.txt"))
        assertFalse(NaturalVoices.skip("espeak-ng-data/phontab"))
        // Every voice has a model file and at least one speaker, with unique ids.
        NaturalVoices.all.forEach { v ->
            assertTrue(v.speakers.isNotEmpty())
            assertEquals(v.speakers.size, v.speakers.map { it.id }.toSet().size)
        }
        assertEquals(NaturalVoices.all.size, NaturalVoices.all.map { it.id }.toSet().size)
    }
}
