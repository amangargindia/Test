package app.rusreader.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/** What the reader shows a word as. The cloud's "dont_know" (waiting for a learning place) is shown as Learning. */
enum class Status(val key: String, val label: String) {
    NEW("new", "New"), LEARNING("learning", "Learning"), KNOWN("known", "Known"), IGNORED("ignored", "Ignored");

    /** Tapping the same word again walks through these. */
    val next: Status get() = when (this) { NEW -> LEARNING; LEARNING -> KNOWN; KNOWN -> NEW; IGNORED -> NEW }

    companion object {
        fun of(raw: String?): Status = when (raw) { "known" -> KNOWN; "learning", QUEUED -> LEARNING; "ignored" -> IGNORED; else -> NEW }
        const val QUEUED = "dont_know"
    }
}

/** A row of the word list. */
class Word(
    val id: String, val word: String, val meaning: String, val status: String, val rank: Int?, val pos: String = "", val source: String = "", val notes: String = "",
    val example: String = "", val headword: String = "", val card: Card = Card(status), val dates: Map<String, String> = emptyMap(), val counts: Map<String, Double> = emptyMap(),
) {
    val key = Ru.norm(word)
    val custom get() = source == "custom"
    fun date(k: String) = dates[k].orEmpty()
    fun count(k: String) = counts[k] ?: 0.0
    /** New words past the "word list size" setting are parked: not offered, not counted. */
    fun parked(limit: Int) = limit > 0 && status == "new" && !custom && rank != null && rank > limit

    companion object {
        val DATES = listOf("createdAt", "queuedAt", "learningStartedAt", "firstKnownAt", "matureAt", "statusAt", "firstSeenAt", "lastLapseAt", "graduatedAt", "lastSeen", "lastStoryAt")
        val COUNTS = listOf("reviewCount", "storyUses", "storyHits", "relapses", "maxInterval", "daysToLearn", "storiesToLearn", "learnStoryUses", "learnHits")
    }
}

/** A word's flashcard: [status] as stored, [next] review day, [reps] days recalled, [last] review day. */
data class Card(
    val status: String = "new", val next: String = "", val reps: Int = 0, val last: String = "", val interval: Int = 0, val lapses: Int = 0, val ease: Double = 2.5,
) {
    val reviewable get() = status == "learning" || status == "known"
    fun due(today: String) = reviewable && (next.isEmpty() || next <= today)
    val leech get() = lapses >= 3
}

class Sentence(val ru: String, val en: String, val gr: String) {
    /** The notes of the story job, one per phrase: "по улице" (Dative singular after "по"...). */
    val notes: List<GrammarNote> by lazy { GrammarNote.parse(gr) }
}

/** A story. [forms]: every word form to its dictionary word (then other readings); [names]: forms that are names; [gloss]: meanings of words not in the list. */
class Story(
    val id: String, val title: String, val created: String, val sentences: List<Sentence>, val forms: Map<String, List<String>>, val names: Set<String>,
    val gloss: Map<String, String>, val summary: List<String>, val coverage: Double?, val raw: JsonObject,
) {
    class Tok(val form: String, val sentence: Int, val start: Int, val end: Int)

    /** Every word in order, with the sentence it is in and its place there. */
    val tokens: List<Tok> by lazy { sentences.flatMapIndexed { i, s -> Ru.tokenize(s.ru).map { Tok(it.form, i, it.start, it.end) } } }
    val words get() = tokens.size
    /** Minutes to read it at a learner's pace. */
    val minutes get() = (words / 90.0).let { kotlin.math.ceil(it).toInt() }.coerceAtLeast(1)

    /** A new paragraph for each line of dialogue, and every 3 sentences otherwise. */
    val paragraphs: List<List<Int>> by lazy {
        // A text of your own keeps the paragraphs it had.
        raw["p"].arr?.mapNotNull { it.num?.toInt() }?.takeIf { it.isNotEmpty() }?.let { b -> return@lazy (b + sentences.size).zipWithNext { a, z -> (a until z).toList() }.filter { it.isNotEmpty() } }
        val out = ArrayList<List<Int>>(); var cur = ArrayList<Int>()
        sentences.forEachIndexed { i, s ->
            if (cur.isNotEmpty() && (Ru.startsWithDash(s.ru) || cur.size >= 3 || Ru.startsWithDash(sentences[cur[0]].ru))) { out += cur; cur = ArrayList() }
            cur += i
        }
        if (cur.isNotEmpty()) out += cur
        out
    }

    /** Made on this phone (a pasted text) or taken from the old history: the cloud does not know it. */
    val local get() = id.startsWith(OWN) || id.startsWith(PAST)

    companion object {
        const val OWN = "own-"
        const val PAST = "past-"

        fun of(o: JsonObject): Story? {
            val id = o["id"].str?.takeIf { it.isNotBlank() } ?: return null
            return Story(
                id = id, title = o["title"].str.orEmpty().ifBlank { "Story" }, created = o["createdAt"].str.orEmpty(),
                sentences = o["s"].arr.orEmpty().mapNotNull { e -> e.obj?.let { Sentence(it["ru"].str.orEmpty(), it["en"].str.orEmpty(), it["gr"].str.orEmpty()) } },
                forms = o["f"].obj.orEmpty().mapNotNull { (k, v) ->
                    val l = v.arr?.mapNotNull { it.str }?.filter { it.isNotEmpty() } ?: listOfNotNull(v.str?.takeIf { it.isNotEmpty() })
                    if (l.isEmpty()) null else k to l
                }.toMap(),
                names = o["n"].arr.orEmpty().mapNotNull { it.str }.toSet(),
                gloss = o["g"].obj.orEmpty().mapNotNull { (k, v) -> v.str?.takeIf { it.isNotEmpty() }?.let { k to it } }.toMap(),
                summary = o["sum"].arr.orEmpty().mapNotNull { it.str }, coverage = o["cov"].obj?.get("pct").num, raw = o,
            )
        }
    }
}

/** One change made on a device, waiting in the cloud's outbox until the website or the story job puts it into the word list. */
class Event(val json: JsonObject) {
    val id = json["id"].str.orEmpty()
    val at = json["at"].str.orEmpty()
    val kind = json["k"].str.orEmpty()
    val valid get() = id.isNotEmpty() && at.isNotEmpty()
    fun s(k: String) = json[k].str.orEmpty()
    val tags get() = json["tags"].arr.orEmpty().mapNotNull { it.str }
    /** The day it counts for: the device's own date for a card, else the date of [at]. */
    val day get() = s("day").takeIf { Days.isDay(it) } ?: at.take(10)
}

class Fix(val lemma: String, val at: String)
class Tagged(val tags: List<String>, val at: String)

/** The cloud's "reader" document. */
class ReaderDoc(val stories: List<Story> = emptyList(), val done: Map<String, String> = emptyMap(), val fix: Map<String, Fix> = emptyMap(), val tags: Map<String, Tagged> = emptyMap()) {
    companion object {
        fun of(o: JsonObject?) = ReaderDoc(
            stories = o?.get("stories").arr.orEmpty().mapNotNull { it.obj?.let(Story::of) },
            done = o?.get("done").obj.orEmpty().mapNotNull { (k, v) -> v.str?.let { k to it } }.toMap(),
            fix = o?.get("fix").obj.orEmpty().mapNotNull { (k, v) -> v.obj?.let { f -> f["l"].str?.let { k to Fix(it, f["t"].str.orEmpty()) } } }.toMap(),
            tags = o?.get("tags").obj.orEmpty().mapNotNull { (k, v) -> v.obj?.let { t -> k to Tagged(t["t"].arr.orEmpty().mapNotNull { it.str }, t["at"].str.orEmpty()) } }.toMap(),
        )
    }
}

/** The cloud's "data" document: the word list, Rus Reader's settings and the daily counts. Never written by the phone. */
class WordsDoc(
    val words: List<Word> = emptyList(), val applied: Set<String> = emptySet(), val rules: Map<String, Any> = emptyMap(), val activity: Map<String, IntArray> = emptyMap(), val forms: Map<String, String> = emptyMap(),
) {
    /** Dictionary word to its row. A word in use beats an untouched double of it, then the more frequent one. */
    val index: Map<String, Word> = HashMap<String, Word>(words.size * 2).also { m ->
        fun prio(w: Word) = (if (w.status == "new") 10_000_000L else 0L) + (w.rank ?: 1_000_000)
        for (w in words) { val old = m[w.key]; if (old == null || prio(w) < prio(old)) m[w.key] = w }
    }

    companion object {
        /** The daily counters, in the order the website stores them. */
        val ACTIVITY = listOf("reviews", "again", "learned", "started", "sorted", "stories", "storyWords", "delivered", "offList", "added")

        fun of(o: JsonObject?): WordsDoc {
            if (o == null) return WordsDoc()
            val packed = o["packed"].obj ?: return WordsDoc()
            val col = packed["k"].arr.orEmpty().mapIndexedNotNull { i, e -> e.str?.let { it to i } }.toMap()
            val rows = packed["rows"].arr.orEmpty()
            val words = ArrayList<Word>(rows.size)
            for (e in rows) {
                val r = e as? JsonArray ?: continue
                fun at(k: String) = col[k]?.let { r.getOrNull(it) }
                fun s(k: String) = at(k).str.orEmpty()
                val word = s("word"); if (word.isEmpty()) continue
                val del = at("deleted"); if (del.bool == true || del.num == 1.0) continue
                val st = s("status").ifEmpty { "new" }
                words += Word(
                    id = s("id"), word = word, meaning = s("meaning"), status = st, rank = at("rank").num?.toInt(), pos = s("pos"), source = s("source"), notes = s("notes"),
                    example = s("exampleSentence"), headword = s("headword"),
                    card = if (st == "learning" || st == "known") Card(st, s("nextReview"), at("reps").num?.toInt() ?: 0, s("lastReviewed"), at("interval").num?.toInt() ?: 0, at("lapses").num?.toInt() ?: 0, at("easeFactor").num ?: 2.5)
                    else Card(st, lapses = at("lapses").num?.toInt() ?: 0, ease = at("easeFactor").num ?: 2.5),
                    dates = Word.DATES.mapNotNull { k -> s(k).takeIf { it.isNotEmpty() }?.let { k to it } }.toMap(),
                    counts = Word.COUNTS.mapNotNull { k -> at(k).num?.takeIf { it != 0.0 }?.let { k to it } }.toMap().let { m -> (at("lapses").num ?: 0.0).let { if (it > 0) m + ("lapses" to it) else m } },
                )
            }
            val days = HashMap<String, IntArray>()
            o["activity"].obj.orEmpty().values.forEach { dev -> dev.obj.orEmpty().forEach { (d, a) ->
                if (Days.isDay(d)) { val t = days.getOrPut(d) { IntArray(ACTIVITY.size) }; a.arr.orEmpty().forEachIndexed { i, v -> if (i < t.size) t[i] += (v.num ?: 0.0).toInt().coerceAtLeast(0) } }
            } }
            return WordsDoc(
                words = words, applied = o["kindleApplied"].obj.orEmpty().filterValues { (it as? JsonPrimitive)?.content.let { c -> c != null && c != "false" && c != "null" } }.keys,
                rules = Setting.all.mapNotNull { s -> s.read(o["rules"].obj?.get(s.key))?.let { s.key to it } }.toMap(), activity = days,
                forms = o["forms"].obj.orEmpty().mapNotNull { (k, v) -> v.obj?.get("l").str?.takeIf { it.isNotEmpty() }?.let { Ru.norm(k) to Ru.norm(it) } }.toMap(),
            )
        }
    }
}
