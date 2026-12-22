package app.focusproject

import app.focusproject.study.CardKind
import app.focusproject.study.CardWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardKindTest {
    @Test fun threeQuickKindsInOrder() {
        assertEquals(listOf("Concept", "Example", "Practice"), CardKind.entries.map { it.label })
    }

    @Test fun explainPromptNamesTheKindAndAsksForOneCard() {
        CardKind.entries.forEach { k ->
            val p = CardWriter.explainPrompt(k)
            assertTrue(p.contains("Kind of card: ${k.label}"))
            assertTrue(p.contains(k.instruction))
            assertTrue(p.contains("Write one flashcard, unless they ask for a number of"))
        }
        val u = CardWriter.explainUserPrompt("  the chain rule ", "Calculus")
        assertEquals("Topic: Calculus\n\nWhat the cards are about:\nthe chain rule", u)
    }

    @Test fun notePromptCarriesTitleTopicAndTrimsLongNotes() {
        val u = CardWriter.noteUserPrompt("Derivatives", "x".repeat(CardWriter.NOTE_LIMIT + 500), "Maths")
        assertTrue(u.startsWith("Topic: Maths\nNote title: Derivatives\n\nNote:\n"))
        assertEquals(CardWriter.NOTE_LIMIT, u.substringAfter("Note:\n").length)
        assertTrue(CardWriter.notePrompt("Short answers").contains("Short answers"))
    }

    @Test fun parsesTheSingleCardReplyOfExplain() {
        val d = CardWriter.parseCards("```json\n{\"cards\":[{\"front\":\"What does the chain rule give?\",\"back\":\"f'(g(x)) g'(x)\"}]}\n```")
        assertEquals(1, d.size)
        assertEquals("What does the chain rule give?", d[0].front)
        val bare = CardWriter.parseCards("{\"front\":\"Q\",\"back\":\"A\"}")
        assertEquals("A", bare.single().back)
    }
}
