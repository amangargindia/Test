package app.focusproject

import app.focusproject.study.CardAssistant
import app.focusproject.study.CardVoice
import app.focusproject.study.VoiceCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import app.focusproject.study.CardWriter
import app.focusproject.study.Draft

class CardVoiceTest {
    @Test fun parsesWhisperStylePhrases() {
        assertEquals(listOf(VoiceCommand.Front("What is osmosis?")), CardVoice.parse("Question: what is osmosis?"))
        assertEquals(listOf(VoiceCommand.Back("Movement of water across a membrane")), CardVoice.parse("Answer, movement of water across a membrane."))
        assertEquals(listOf(VoiceCommand.Front("Capital of France?"), VoiceCommand.Back("Paris"), VoiceCommand.Reverse),
            CardVoice.parse("Question capital of France? Answer is Paris, make it reverse."))
        assertEquals(listOf(VoiceCommand.Reverse), CardVoice.parse("Make it reverse."))
        assertEquals(listOf(VoiceCommand.Reverse), CardVoice.parse("Okay, make it a reverse card."))
        assertEquals(listOf(VoiceCommand.NewCard), CardVoice.parse("Add card."))
        assertEquals(listOf(VoiceCommand.NewCard), CardVoice.parse("Next card"))
        assertEquals(listOf(VoiceCommand.Undo), CardVoice.parse("Scratch that."))
        assertEquals(listOf(VoiceCommand.Stop), CardVoice.parse("Stop listening."))
        assertEquals(listOf(VoiceCommand.ReadBack), CardVoice.parse("Read it back."))
        assertEquals(listOf(VoiceCommand.MakeCards), CardVoice.parse("Make cards from that."))
        // "back" inside a sentence is just a word.
        assertEquals(listOf(VoiceCommand.Text("The ions move back into the cell")), CardVoice.parse("The ions move back into the cell"))
        assertEquals(listOf(VoiceCommand.Front("Define entropy"), VoiceCommand.Back("Disorder")), CardVoice.parse("Front: define entropy. Back: disorder."))
        assertEquals(listOf(VoiceCommand.Front("")), CardVoice.parse("Question."))
    }

    @Test fun assistantBuildsCardsFromSpeech() {
        val a = CardAssistant()
        val saves = mutableListOf<CardAssistant.Effect>()
        fun say(s: String) = CardVoice.parse(s).forEach { saves += a.apply(it).effects }

        say("Question: what is the powerhouse of the cell?")
        say("Answer: the mitochondria.")
        say("Make it reverse.")
        say("Next card.")
        assertEquals(1, saves.filterIsInstance<CardAssistant.Effect.Save>().size)
        val first = saves.filterIsInstance<CardAssistant.Effect.Save>().single().draft
        assertEquals("What is the powerhouse of the cell?", first.front)
        assertEquals("The mitochondria", first.back)
        assertTrue(first.reverse)

        // Saying "question" again while a card is complete saves it first.
        say("Question: speed of light")
        say("Answer: three hundred thousand kilometres a second")
        say("Question: Planck's constant")
        assertEquals(2, saves.filterIsInstance<CardAssistant.Effect.Save>().size)
        // Free speech after the question continues the answer side.
        say("Answer: 6.6 times ten to the minus 34")
        say("joule seconds")
        assertEquals("6.6 times ten to the minus 34 Joule seconds", a.draft.back)
        say("Undo")
        assertEquals("", a.draft.back)
        say("Stop.")
        assertTrue(saves.last() is CardAssistant.Effect.StopListening)
        // Reverse after saving applies to the last card.
        val b = CardAssistant()
        CardVoice.parse("Question a? Answer b.").forEach { b.apply(it) }
        b.apply(VoiceCommand.Save)
        assertEquals(listOf(CardAssistant.Effect.AddReverseToLast), b.apply(VoiceCommand.Reverse).effects)
    }

    @Test fun cardMakerTurnsFactsIntoCards() {
        val cards = app.focusproject.study.CardMaker.make(
            "Osmosis is the movement of water across a membrane. The capital of France is Paris. Mitochondria: the powerhouse of the cell. Hmm let me think.")
        org.junit.Assert.assertEquals(3, cards.size)
        org.junit.Assert.assertEquals("What is osmosis?", cards[0].front)
        org.junit.Assert.assertEquals("Paris", cards[1].back)
        org.junit.Assert.assertEquals("Mitochondria", cards[2].front)
    }

    @Test fun addQuestionAddAnswerReverse() {
        val a = CardAssistant()
        val effects = listOf("Add card.", "Add question, what is the capital of France?", "Add answer, Paris.", "Make it reverse card.", "Next card.")
            .flatMap { p -> CardVoice.parse(p).flatMap { a.apply(it).effects } }
        val save = effects.filterIsInstance<CardAssistant.Effect.Save>().single().draft
        assertEquals("What is the capital of France?", save.front)
        assertEquals("Paris", save.back)
        assertEquals(true, save.reverse)
    }

    @Test fun fsrsIntervalsAreOrderedAndReplayable() {
        val p = app.focusproject.study.Fsrs.Params(fuzz = false)
        var s = app.focusproject.study.Fsrs.State()
        var t = 0L
        val log = mutableListOf<Pair<Long, Int>>()
        repeat(4) { s = app.focusproject.study.Fsrs.review(s, 3, t, p); log += t to 3; t = s.due }
        val opts = (2..4).map { app.focusproject.study.Fsrs.review(s, it, t, p).due }
        org.junit.Assert.assertTrue(opts[0] < opts[1] && opts[1] < opts[2])
        val again = app.focusproject.study.Fsrs.review(s, 1, t, p)
        assertEquals(1, again.lapses)
        val replayed = app.focusproject.study.Fsrs.replay("c", log, p)
        assertEquals(s.due, replayed.due)
    }

    @Test fun aiCardRepliesAreReadRobustly() {
        val plain = CardWriter.parseCards("""{"cards":[{"front":"What do mitochondria do?","back":"They make ATP.\n\nExample: muscle cells have many.","reverse":false},
            {"front":"What is osmosis?","back":"Water moving across a membrane.","reverse":true},{"front":"","back":"no question"}]}""")
        assertEquals(2, plain.size)
        assertEquals("What do mitochondria do?", plain[0].front)
        assertTrue(plain[1].reverse)
        // Code fences, chatter around the JSON, other key names and a separate examples list.
        val messy = CardWriter.parseCards("Here you go:\n```json\n[{\"question\":\"Define entropy\",\"answer\":\"Disorder\",\"examples\":[\"Ice melting\"]}]\n```")
        assertEquals(listOf(Draft("Define entropy", "Disorder\n\nExample: Ice melting")), messy)
        assertEquals(emptyList<Draft>(), CardWriter.parseCards("Sorry, I can't help"))
        assertTrue(CardWriter.systemPrompt("Front: the term.").contains("Front: the term."))
        assertTrue(CardWriter.describe(401, """{"error":{"message":"Incorrect API key"}}""").contains("Incorrect API key"))
    }

    @Test fun makeCardsSendsTheRamblingAndClearsTheDraft() {
        val a = CardAssistant()
        CardVoice.parse("so mitochondria make ATP, the powerhouse").forEach { a.apply(it) }
        assertTrue(a.draft.front.isNotBlank())
        val r = a.apply(VoiceCommand.MakeCards)
        val make = r.effects.single() as CardAssistant.Effect.MakeCards
        assertTrue(make.text.contains("mitochondria"))
        assertEquals("Text is not sent twice", 1, Regex("mitochondria").findAll(make.text).count())
        assertTrue(a.draft.empty)
        assertEquals(listOf(VoiceCommand.Save), CardVoice.parse("Save all."))
    }
}

