package app.focusproject.cloud

import app.focusproject.data.Card
import app.focusproject.data.Deck
import app.focusproject.data.Note
import app.focusproject.study.Fsrs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The shared "stack" document the Kindle plugin (RusReader) also reads and writes. Format and merge rules:
 * RusReader docs/kindlestack-sync.md. Newer `ts` wins per item; deleting writes a tombstone (`x: true`).
 *
 * Ids: this phone's own cards and notes go to the cloud as `a:<id>`. Items that came from the Kindle live here as
 * `kc:<cloud id>` (cards) and `kn:<cloud id>` (notes), in decks named "Kindle · <book>", and go back under their
 * original cloud id. Times are compared in whole seconds, so an item applied from the cloud is "equal", not newer.
 */
object StackDoc {
    class Local(val decks: List<Deck>, val cards: List<Card>, val notes: List<Note>, val projectId: String?,
                /** Task id -> names, so a note tells the Kindle which task, habit and phase it belongs to. */
                val tasks: Map<String, TaskInfo> = emptyMap(),
                /** Ids of Kindle answers already recorded here (see [KindleAnswer.id]). */
                val knownAnswers: Set<String> = emptySet())

    /**
     * One answer given on the Kindle, from a card's answer log `h` ([unix seconds, SM-2 grade 0..5]). The phone
     * records it as a review and replays the card's whole history through FSRS, so the Kindle's answers shape the
     * schedule exactly as answers on the phone do.
     */
    data class KindleAnswer(val id: String, val cardId: String, val at: Long, val grade: Int)

    /** Kindle grades (again 0, hard 3, good 4, easy 5) as FSRS grades. */
    fun fsrsGrade(kindle: Int) = when { kindle < 3 -> Fsrs.AGAIN; kindle == 3 -> Fsrs.HARD; kindle == 4 -> Fsrs.GOOD; else -> Fsrs.EASY }

    /** The answers in a card's log, oldest first; answers in the same second are told apart by their order. */
    fun answers(localCardId: String, e: JsonObject): List<KindleAnswer> {
        val h = e["h"] as? JsonArray ?: return emptyList()
        val perSecond = mutableMapOf<Long, Int>()
        return h.mapNotNull { x ->
            val a = x as? JsonArray ?: return@mapNotNull null
            val sec = (a.getOrNull(0) as? JsonPrimitive)?.doubleOrNull?.toLong() ?: return@mapNotNull null
            val g = (a.getOrNull(1) as? JsonPrimitive)?.doubleOrNull?.toInt() ?: return@mapNotNull null
            val n = perSecond.merge(sec, 1, Int::plus)!! - 1
            KindleAnswer("kr:$localCardId:$sec:$n", localCardId, sec * 1000 + n, fsrsGrade(g))
        }
    }

    /** What the Kindle needs to group a note: the task's title and its habit and phase names. */
    data class TaskInfo(val title: String, val habit: String, val phase: String, val habitId: String?, val phaseId: String?)

    /** The task fields of a note in the cloud: tid (task id), tk (task), hb (habit), ph (phase). */
    private val TASK_KEYS = setOf("tid", "tk", "hb", "ph")

    private fun taskFields(n: Note, tasks: Map<String, TaskInfo>): Map<String, String> {
        val t = n.taskId?.let { tasks[it] } ?: return emptyMap()
        return mapOf("tid" to n.taskId, "tk" to t.title, "hb" to t.habit, "ph" to t.phase)
    }

    class Result(
        val doc: JsonObject,
        val decks: List<Deck>,
        val cards: List<Card>,
        val notes: List<Note>,
        /** True when the cloud copy must be written. */
        val docChanged: Boolean,
        /** Kindle answers not yet recorded on this phone. */
        val answers: List<KindleAnswer> = emptyList(),
    ) {
        val localChanges get() = decks.size + cards.size + notes.size + answers.size
    }

    private const val KINDLE_DECK = "Kindle · "

    fun iso(ms: Long): String = Instant.ofEpochSecond(ms / 1000).toString()
    private fun sec(ts: String?): Long? = ts?.let { runCatching { Instant.parse(it).epochSecond }.getOrNull() }
    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
    private fun JsonObject.num(k: String) = (this[k] as? JsonPrimitive)?.doubleOrNull
    private fun JsonObject.dead() = (this["x"] as? JsonPrimitive)?.booleanOrNull == true

    fun cloudCardId(localId: String) = if (localId.startsWith("kc:")) localId.removePrefix("kc:") else "a:$localId"
    fun localCardId(cloudId: String) = if (cloudId.startsWith("a:")) cloudId.removePrefix("a:") else "kc:$cloudId"
    fun cloudNoteId(localId: String) = if (localId.startsWith("kn:")) localId.removePrefix("kn:") else "a:$localId"
    fun localNoteId(cloudId: String) = if (cloudId.startsWith("a:")) cloudId.removePrefix("a:") else "kn:$cloudId"

    fun deckIdForBook(book: String): String {
        val h = MessageDigest.getInstance("SHA-1").digest(book.trim().lowercase().toByteArray())
        return "kd:" + h.take(6).joinToString("") { "%02x".format(it) }
    }

    private fun localDate(ms: Long, zone: ZoneId) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().toString()
    private fun dateStart(d: String?, zone: ZoneId): Long? =
        d?.let { runCatching { LocalDate.parse(it).atStartOfDay(zone).toInstant().toEpochMilli() }.getOrNull() }

    private fun cardJson(c: Card, book: String, zone: ZoneId, log: kotlinx.serialization.json.JsonElement? = null): JsonObject = buildJsonObject {
        put("b", book); put("f", c.front); put("k", c.back)
        // The Kindle's answer log stays with the card, so no answer is lost when this phone writes it.
        if (log != null) put("h", log)
        put("n", c.ease); put("i", Math.round(c.intervalDays).toInt()); put("r", c.reps)
        put("d", localDate(c.due, zone))
        put("src", "android"); put("ts", iso(maxOf(c.updatedAt, c.lastReviewedAt ?: 0)))
    }

    private fun tomb(old: JsonObject, tsMs: Long): JsonObject = buildJsonObject {
        old.forEach { (k, v) -> if (k != "x" && k != "ts" && k != "src") put(k, v) }
        put("x", true); put("src", "android"); put("ts", iso(tsMs))
    }

    private fun withText(old: JsonObject, text: String, tsMs: Long): JsonObject = buildJsonObject {
        old.forEach { (k, v) -> if (k != "t" && k != "ts" && k != "src") put(k, v) }
        put("t", text); put("src", "android"); put("ts", iso(tsMs))
    }

    fun merge(cloud: JsonObject?, local: Local, zone: ZoneId = ZoneId.systemDefault()): Result {
        val oldCards = (cloud?.get("cards") as? JsonObject) ?: JsonObject(emptyMap())
        val oldNotes = (cloud?.get("notes") as? JsonObject) ?: JsonObject(emptyMap())
        val cards = oldCards.toMutableMap()
        val notes = oldNotes.toMutableMap()
        val decksById = local.decks.associateBy { it.id }
        val newDecks = mutableMapOf<String, Deck>()
        val changedCards = mutableListOf<Card>()
        val changedNotes = mutableListOf<Note>()

        fun bookOf(deck: Deck?) = (deck?.name ?: "").removePrefix(KINDLE_DECK)

        // ---- this phone -> cloud
        for (c in local.cards) {
            val cid = cloudCardId(c.id)
            val e = oldCards[cid] as? JsonObject
            val cs = e?.let { sec(it.str("ts")) } ?: -1
            if (c.deletedAt != null) {
                if (e != null && !e.dead() && cs <= c.deletedAt / 1000) cards[cid] = tomb(e, c.deletedAt)
                continue
            }
            val ls = maxOf(c.updatedAt, c.lastReviewedAt ?: 0) / 1000
            if (e == null || ls > cs) cards[cid] = cardJson(c, bookOf(decksById[c.deckId]), zone, e?.get("h"))
        }
        for (n in local.notes) {
            val cid = cloudNoteId(n.id)
            val e = oldNotes[cid] as? JsonObject
            val cs = e?.let { sec(it.str("ts")) } ?: -1
            if (n.deletedAt != null) {
                if (e != null && !e.dead() && cs <= n.deletedAt / 1000) notes[cid] = tomb(e, n.deletedAt)
                continue
            }
            val own = !n.id.startsWith("kn:") || e?.str("k") == "a"
            val fields = if (own) taskFields(n, local.tasks) else emptyMap()
            // The note moved to another task (or the task was renamed): send it again, newer than the cloud copy.
            val taskMoved = e != null && own && TASK_KEYS.any { k -> e.str(k) != fields[k] }
            if (e != null && ls(n.updatedAt) <= cs && !taskMoved) continue
            if (e != null && ls(n.updatedAt) <= cs) {
                // Only the task changed: keep the cloud's text (it may hold an edit from the Kindle), update the task.
                notes[cid] = buildJsonObject {
                    e.forEach { (k, v) -> if (k !in setOf("ts", "src") && k !in TASK_KEYS) put(k, v) }
                    fields.forEach { (k, v) -> put(k, v) }
                    put("src", "android"); put("ts", iso((cs + 1) * 1000))
                }
                continue
            }
            val ts = n.updatedAt
            notes[cid] = when {
                e == null -> buildJsonObject {
                    put("b", n.title); put("k", "a"); put("t", n.body)
                    fields.forEach { (k, v) -> put(k, v) }
                    put("src", "android"); put("ts", iso(ts))
                }
                // A note written on the Kindle (kind "a") carries its title; a highlight keeps its book as "b".
                n.id.startsWith("kn:") && e.str("k") == "a" -> buildJsonObject {
                    e.forEach { (k, v) -> if (k !in setOf("b", "t", "ts", "src") && k !in TASK_KEYS) put(k, v) }
                    put("b", n.title); put("t", n.body); fields.forEach { (k, v) -> put(k, v) }
                    put("src", "android"); put("ts", iso(ts))
                }
                n.id.startsWith("kn:") -> withText(e, n.body, ts)
                else -> buildJsonObject {
                    put("b", n.title); put("k", "a"); put("t", n.body)
                    fields.forEach { (k, v) -> put(k, v) }
                    put("src", "android"); put("ts", iso(ts))
                }
            }
        }

        // ---- cloud -> this phone
        val cardsById = local.cards.associateBy { it.id }
        val notesById = local.notes.associateBy { it.id }
        for ((cid, el) in oldCards) {
            val e = el as? JsonObject ?: continue
            val cs = sec(e.str("ts")) ?: continue
            val lid = localCardId(cid)
            val cur = cardsById[lid]
            if (e.dead()) {
                if (cur != null && cur.deletedAt == null && cs > cur.updatedAt / 1000) changedCards += cur.copy(deletedAt = cs * 1000, updatedAt = cs * 1000)
                continue
            }
            val front = e.str("f") ?: continue
            val back = e.str("k") ?: ""
            val interval = e.num("i") ?: 0.0
            val reps = e.num("r")?.toInt() ?: 0
            val due = dateStart(e.str("d"), zone)
            if (cur == null) {
                if (cid.startsWith("a:") || local.projectId == null) continue
                val book = e.str("b")?.ifBlank { null } ?: "Notes"
                val deckId = deckIdForBook(book)
                if (decksById[deckId] == null && newDecks[deckId] == null)
                    newDecks[deckId] = Deck(id = deckId, projectId = local.projectId, name = KINDLE_DECK + book, createdAt = cs * 1000, updatedAt = cs * 1000)
                changedCards += Card(id = lid, deckId = deckId, front = front, back = back, due = due ?: (cs * 1000),
                    intervalDays = interval, ease = e.num("n") ?: 2.5, reps = reps, lastReviewedAt = if (reps > 0) cs * 1000 else null,
                    createdAt = cs * 1000, updatedAt = cs * 1000,
                    state = if (reps > 0) Fsrs.REVIEW else Fsrs.NEW, stability = if (reps > 0) maxOf(interval, 1.0) else 0.0,
                    difficulty = if (reps > 0) 5.0 else 0.0)
            } else if (cur.deletedAt == null && cs > maxOf(cur.updatedAt, cur.lastReviewedAt ?: 0) / 1000) {
                val learned = reps > 0
                changedCards += cur.copy(
                    front = front, back = back, intervalDays = interval, ease = e.num("n") ?: cur.ease, reps = reps,
                    due = due ?: cur.due, updatedAt = cs * 1000,
                    lastReviewedAt = if (reps > cur.reps) cs * 1000 else cur.lastReviewedAt,
                    state = if (learned && cur.state == Fsrs.NEW) Fsrs.REVIEW else cur.state,
                    stability = if (learned && cur.stability <= 0.0) maxOf(interval, 1.0) else cur.stability,
                    difficulty = if (learned && cur.difficulty <= 0.0) 5.0 else cur.difficulty,
                )
            }
        }
        // Kindle answers this phone has not recorded yet, for cards that exist here (or arrive now).
        val arriving = changedCards.map { it.id }.toSet()
        val newAnswers = mutableListOf<KindleAnswer>()
        for ((cid, el) in oldCards) {
            val e = el as? JsonObject ?: continue
            if (e.dead()) continue
            val lid = localCardId(cid)
            val here = cardsById[lid]
            if ((here == null || here.deletedAt != null) && lid !in arriving) continue
            answers(lid, e).filterTo(newAnswers) { it.id !in local.knownAnswers }
        }

        for ((cid, el) in oldNotes) {
            val e = el as? JsonObject ?: continue
            val cs = sec(e.str("ts")) ?: continue
            val lid = localNoteId(cid)
            val cur = notesById[lid]
            if (e.dead()) {
                if (cur != null && cur.deletedAt == null && cs > cur.updatedAt / 1000) changedNotes += cur.copy(deletedAt = cs * 1000, updatedAt = cs * 1000)
                continue
            }
            val text = e.str("t") ?: continue
            if (cur == null) {
                if (cid.startsWith("a:") || local.projectId == null || text.isBlank() || e.str("k") == "b") continue
                // A note written on the Kindle inside a task's notebook comes to that task.
                val tid = e.str("tid")?.takeIf { it in local.tasks }
                val info = tid?.let { local.tasks[it] }
                changedNotes += Note(id = lid, projectId = local.projectId, title = kindleTitle(e), body = text, createdAt = cs * 1000, updatedAt = cs * 1000,
                    taskId = tid, habitId = info?.habitId, phaseId = info?.phaseId)
            } else if (cur.deletedAt == null && cs > cur.updatedAt / 1000) {
                val own = !lid.startsWith("kn:") || e.str("k") == "a"
                val tid = e.str("tid")?.takeIf { cur.taskId == null && it in local.tasks }
                val info = tid?.let { local.tasks[it] }
                changedNotes += cur.copy(title = if (own) (e.str("b") ?: cur.title) else cur.title, body = text, updatedAt = cs * 1000,
                    taskId = tid ?: cur.taskId, habitId = info?.habitId ?: cur.habitId, phaseId = info?.phaseId ?: cur.phaseId)
            }
        }

        val doc = buildJsonObject {
            put("v", 1)
            put("notes", JsonObject(notes))
            put("cards", JsonObject(cards))
            // keep anything else a newer client may have added
            cloud?.forEach { (k, v) -> if (k !in setOf("v", "notes", "cards")) put(k, v) }
        }
        return Result(doc, newDecks.values.toList(), changedCards, changedNotes, doc != cloud, newAnswers)
    }

    private fun ls(ms: Long) = ms / 1000

    private fun kindleTitle(e: JsonObject): String {
        if (e.str("k") == "a") return e.str("b")?.ifBlank { null } ?: e.str("t")?.lineSequence()?.firstOrNull()?.take(60)?.ifBlank { null } ?: "Kindle note"
        val book = e.str("b")?.ifBlank { null } ?: "Kindle"
        val loc = (e["l"] as? JsonArray)?.firstOrNull()?.let { (it as? JsonPrimitive)?.intOrNull }
        val where = loc?.let { "loc $it" } ?: e.str("p")?.let { "p. $it" }
        return if (where != null) "$book · $where" else book
    }
}
