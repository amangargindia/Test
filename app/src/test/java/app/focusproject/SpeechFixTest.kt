package app.focusproject

import app.focusproject.study.CardVoice
import app.focusproject.study.VoiceCommand
import app.focusproject.voice.Hallucinations
import app.focusproject.voice.PhraseAudio
import app.focusproject.voice.VoiceConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The fixes for voice card making: misheard command words, made-up text and old settings. */
class SpeechFixTest {
    @Test fun misheardCommandWords() {
        assertEquals(listOf(VoiceCommand.Back("Mitochondria")), CardVoice.parse("Answers, mitochondria."))
        assertEquals(listOf(VoiceCommand.Back("Paris")), CardVoice.parse("And sir, Paris."))
        assertEquals(listOf(VoiceCommand.Front("What is ATP?")), CardVoice.parse("Questions. What is ATP?"))
        assertEquals(listOf(VoiceCommand.Front("What is ATP?"), VoiceCommand.Back("Energy currency")),
            CardVoice.parse("Question, what is ATP? Answer's energy currency."))
        assertEquals(listOf(VoiceCommand.NewCard), CardVoice.parse("Next car."))
        assertEquals(listOf(VoiceCommand.Save), CardVoice.parse("Safe it."))
        assertEquals(listOf(VoiceCommand.Reverse), CardVoice.parse("Make it reversed."))
        // Only at the start of a sentence: inside one these are ordinary words.
        assertEquals(listOf(VoiceCommand.Text("He answered the call")), CardVoice.parse("He answered the call"))
    }

    @Test fun madeUpTextIsDropped() {
        assertTrue(Hallucinations.isJunk("Thank you.", 1200))
        assertTrue(Hallucinations.isJunk(" you", 800))
        assertTrue(Hallucinations.isJunk("Thanks for watching!", 2000))
        assertTrue(Hallucinations.isJunk("Subtitles by the Amara.org community", 3000))
        assertTrue(Hallucinations.isJunk("the the the the the the the", 3000))
        // Twenty words in one second cannot have been said.
        assertTrue(Hallucinations.isJunk("one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty", 1000))
        assertTrue(Hallucinations.isJunk("Question: What is osmosis? Answer: The movement of water across a membrane.", 2000, CardVoice.WHISPER_HINT))
        assertFalse(Hallucinations.isJunk("Next card.", 700, CardVoice.WHISPER_HINT))
        assertFalse(Hallucinations.isJunk("Question, what is the powerhouse of the cell?", 2500))
        assertFalse(Hallucinations.isJunk("Thank you for the answer, it was the Krebs cycle", 3500))
    }

    @Test fun quietPhrasesAreRaised() {
        val quiet = FloatArray(100) { if (it % 2 == 0) 0.05f else -0.05f }
        val out = PhraseAudio.normalise(quiet)
        assertEquals(0.5f, out.maxOrNull()!!, 0.001f) // capped at ten times
        val loud = FloatArray(10) { 0.8f }
        assertTrue(PhraseAudio.normalise(loud) === loud)
    }

    @Test fun oldSettingsStopGuessingTheLanguage() {
        val old = VoiceConfig(language = "auto", version = 1)
        val up = VoiceConfig.upgrade(old)
        assertEquals(VoiceConfig.phoneLanguage(), up.language)
        assertEquals(VoiceConfig.CURRENT, up.version)
        // A language the user chose stays, and so does "auto" chosen after the upgrade.
        assertEquals("hi", VoiceConfig.upgrade(VoiceConfig(language = "hi", version = 1)).language)
        assertEquals("auto", VoiceConfig.upgrade(VoiceConfig(language = "auto", version = 2)).language)
    }
}
