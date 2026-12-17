package app.focusproject

import app.focusproject.cloud.StackDoc
import app.focusproject.data.Card
import app.focusproject.data.Deck
import app.focusproject.data.Note
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class CloudSyncTest {
    private val utc = ZoneOffset.UTC
    private fun ms(iso: String) = Instant.parse(iso).toEpochMilli()
    private fun json(s: String) = Json.parseToJsonElement(s).jsonObject
    private fun JsonObject.item(kind: String, id: String) = (this[kind] as JsonObject)[id] as JsonObject?

    private val deck = Deck(id = "d1", projectId = "p", name = "Spanish")

    @Test fun phoneCardsAndNotesGoToTheCloud() {
        val card = Card(id = "c1", deckId = "d1", front = "hola", back = "hello", due = ms("2026-12-20T09:00:00Z"), intervalDays = 3.0, reps = 2, updatedAt = ms("2026-12-17T10:00:00Z"))
        val note = Note(id = "n1", projectId = "p", title = "Idea", body = "text", updatedAt = ms("2026-12-17T10:00:00Z"))
        val r = StackDoc.merge(null, StackDoc.Local(listOf(deck), listOf(card), listOf(note), "p"), utc)
        assertTrue(r.docChanged)
        val c = r.doc.item("cards", "a:c1")!!
        assertEquals("Spanish", c["b"]!!.toString().trim('"')); assertEquals("2026-12-20", c["d"]!!.toString().trim('"'))
        assertEquals("2026-12-17T10:00:00Z", c["ts"]!!.toString().trim('"'))
        assertEquals("a", r.doc.item("notes", "a:n1")!!["k"]!!.toString().trim('"'))
        assertEquals(0, r.localChanges)
    }

    @Test fun secondSyncChangesNothing() {
        val card = Card(id = "c1", deckId = "d1", front = "f", back = "b", updatedAt = ms("2026-12-17T10:00:00Z"))
        val local = StackDoc.Local(listOf(deck), listOf(card), emptyList(), "p")
        val first = StackDoc.merge(null, local, utc)
        val again = StackDoc.merge(first.doc, local, utc)
        assertFalse(again.docChanged); assertEquals(0, again.localChanges)
    }

    @Test fun kindleHighlightsAndCardsComeInToAKindleDeck() {
        val cloud = json("""{"v":1,"notes":{"k:ab":{"b":"Deep Work","k":"h","l":[183,184],"t":"Focus is rare","src":"kindle","ts":"2026-12-17T10:00:00Z"}},
            "cards":{"c:k:ab":{"b":"Deep Work","f":"Focus is _____","k":"rare","n":2.5,"i":6,"r":2,"d":"2026-12-23","src":"kindle","ts":"2026-12-17T10:00:00Z"}}}""")
        val r = StackDoc.merge(cloud, StackDoc.Local(emptyList(), emptyList(), emptyList(), "p"), utc)
        assertEquals(1, r.decks.size); assertEquals("Kindle · Deep Work", r.decks[0].name)
        val c = r.cards.single()
        assertEquals("kc:c:k:ab", c.id); assertEquals(r.decks[0].id, c.deckId); assertEquals(6.0, c.intervalDays, 0.0)
        assertEquals(ms("2026-12-23T00:00:00Z"), c.due); assertEquals("REVIEW", c.state)
        val n = r.notes.single()
        assertEquals("kn:k:ab", n.id); assertEquals("Deep Work · loc 183", n.title); assertEquals("Focus is rare", n.body)
        // applying them and syncing again is quiet, and does not write them back under another id
        val local = StackDoc.Local(r.decks, r.cards, r.notes, "p")
        val again = StackDoc.merge(cloud, local, utc)
        assertFalse(again.docChanged); assertEquals(0, again.localChanges)
    }

    @Test fun nothingIsImportedWithoutAnActiveProject() {
        val cloud = json("""{"v":1,"notes":{"k:ab":{"b":"B","k":"h","t":"x","ts":"2026-12-17T10:00:00Z"}},"cards":{}}""")
        assertEquals(0, StackDoc.merge(cloud, StackDoc.Local(emptyList(), emptyList(), emptyList(), null), utc).localChanges)
    }

    @Test fun kindleReviewMovesThePhoneCardsSchedule() {
        val card = Card(id = "c1", deckId = "d1", front = "f", back = "b", reps = 1, updatedAt = ms("2026-12-17T10:00:00Z"), state = "REVIEW", stability = 2.0, difficulty = 5.0)
        val cloud = json("""{"v":1,"notes":{},"cards":{"a:c1":{"b":"Spanish","f":"f","k":"b","n":2.6,"i":6,"r":2,"d":"2026-12-25","src":"kindle","ts":"2026-12-18T08:00:00Z"}}}""")
        val r = StackDoc.merge(cloud, StackDoc.Local(listOf(deck), listOf(card), emptyList(), "p"), utc)
        assertFalse(r.docChanged)
        val c = r.cards.single()
        assertEquals(2, c.reps); assertEquals(6.0, c.intervalDays, 0.0); assertEquals(ms("2026-12-25T00:00:00Z"), c.due)
        assertEquals(ms("2026-12-18T08:00:00Z"), c.updatedAt)
    }

    @Test fun newerPhoneEditWinsAndOlderOneLoses() {
        val cloud = json("""{"v":1,"notes":{},"cards":{"a:c1":{"b":"Spanish","f":"old","k":"b","d":"2026-12-25","ts":"2026-12-17T09:00:00Z"}}}""")
        val card = Card(id = "c1", deckId = "d1", front = "new", back = "b", updatedAt = ms("2026-12-17T10:00:00Z"))
        val r = StackDoc.merge(cloud, StackDoc.Local(listOf(deck), listOf(card), emptyList(), "p"), utc)
        assertTrue(r.docChanged); assertEquals(0, r.localChanges)
        assertEquals("new", r.doc.item("cards", "a:c1")!!["f"]!!.toString().trim('"'))
    }

    @Test fun deletesTravelBothWays() {
        val cloud = json("""{"v":1,"notes":{},"cards":{"a:c1":{"b":"Spanish","f":"f","k":"b","d":"2026-12-25","ts":"2026-12-17T09:00:00Z"},
            "c:z":{"b":"X","f":"f","k":"b","x":true,"ts":"2026-12-17T11:00:00Z"}}}""")
        val gone = Card(id = "c1", deckId = "d1", front = "f", back = "b", updatedAt = ms("2026-12-17T10:00:00Z"), deletedAt = ms("2026-12-17T10:00:00Z"))
        val kept = Card(id = "kc:c:z", deckId = "d1", front = "f", back = "b", updatedAt = ms("2026-12-17T10:00:00Z"))
        val r = StackDoc.merge(cloud, StackDoc.Local(listOf(deck), listOf(gone, kept), emptyList(), "p"), utc)
        assertEquals(true, r.doc.item("cards", "a:c1")!!["x"]!!.toString().toBoolean())
        assertEquals(listOf("kc:c:z"), r.cards.map { it.id }); assertNotNull(r.cards.single().deletedAt)
    }

    @Test fun editingAKindleNoteOnThePhoneKeepsItsKindleFields() {
        val cloud = json("""{"v":1,"notes":{"k:ab":{"b":"Deep Work","k":"h","l":[5,6],"t":"old","src":"kindle","ts":"2026-12-17T09:00:00Z"}},"cards":{}}""")
        val note = Note(id = "kn:k:ab", projectId = "p", title = "Deep Work · loc 5", body = "edited", updatedAt = ms("2026-12-17T10:00:00Z"))
        val r = StackDoc.merge(cloud, StackDoc.Local(emptyList(), emptyList(), listOf(note), "p"), utc)
        val e = r.doc.item("notes", "k:ab")!!
        assertEquals("edited", e["t"]!!.toString().trim('"')); assertEquals("h", e["k"]!!.toString().trim('"')); assertNotNull(e["l"])
    }
}
