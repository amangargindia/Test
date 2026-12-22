package app.rusreader.core

import kotlinx.serialization.json.JsonElement

/** The time and a new id for an event; every moment is later than the one before, so two quick taps keep their order. */
interface Clock {
    fun now(): String
    fun today(): String
    fun id(): String
}

/**
 * The reader's state and everything that can be done to it, in plain Kotlin. It mirrors rr_core.lua, the Kindle's logic:
 * the cloud's word list and stories are only read; what you change becomes an [Event] and is laid over the cloud's copy
 * until the website or the story job has put it into the word list. Used from one thread at a time.
 */
class Core(
    val clock: Clock,
    /** The website keeps a forgotten word Known while all learning places are taken. The Kindle shows it as Learning until the next sync; false does the same. */
    private val places: Boolean = true,
) {
    var words = WordsDoc(); private set
    var reader = ReaderDoc(); private set
    var events: List<Event> = emptyList(); private set

    private val cards = HashMap<String, Card>()
    private val status = HashMap<String, String>()
    /** Words that have a learning place or wait for one: in the list, and with what changed here. */
    private var placed = 0
    private var busy = 0
    private val meaning = HashMap<String, String>()
    private val fix = HashMap<String, Fix>()
    private val done = HashMap<String, String>()
    private val tags = HashMap<String, Tagged>()
    private val rules = HashMap<String, Any>()
    private var inUse: List<Word> = emptyList()

    /** Goes up with every change; screens watch it. */
    var version = 0L; private set

    fun load(words: WordsDoc = this.words, reader: ReaderDoc = this.reader, events: List<Event> = this.events) {
        if (words !== this.words) inUse = words.words.filter { it.card.reviewable && words.index[it.key] === it }
        if (words !== this.words) placed = words.index.values.count { it.card.wants }
        this.words = words; this.reader = reader; this.events = events.sortedBy { it.at }
        rebuild()
    }

    private fun waiting(e: Event) = e.id !in words.applied

    private fun rebuild() {
        cards.clear(); status.clear(); meaning.clear(); fix.clear(); done.clear(); tags.clear(); rules.clear(); busy = placed
        for (e in events) lay(e)
        version++
    }

    private val Card.wants get() = status == "learning" || status == Status.QUEUED
    private fun put(l: String, c: Card) { busy += (if (c.wants) 1 else 0) - (if (card(l).wants) 1 else 0); cards[l] = c }
    /** Every learning place is taken, or will be at once by a word that waits. */
    val full get() = places && busy >= int("learningCap")

    private fun lay(e: Event) {
        val l = e.s("l")
        when (e.kind) {
            "s" -> if (waiting(e) && l.isNotEmpty()) {
                put(l, Srs.afterStatus(card(l), e.s("to"), e.day, needed)); status[l] = e.s("to")
                e.s("m").takeIf { it.isNotEmpty() }?.let { meaning[l] = it }
            }
            "v" -> if (waiting(e)) {
                val c = card(l); val g = Grade.entries.firstOrNull { it.key == e.s("g") }
                if (c.reviewable && g != null) Srs.rate(c, g, e.day, needed, full).first.let { put(l, it); status[l] = it.status }
            }
            "f" -> fix[e.s("f")] = Fix(l, e.at)
            "d" -> done.putIfAbsent(e.s("sid"), e.at)
            "t" -> tags[e.s("sid")] = Tagged(e.tags, e.at)
            "r" -> if (waiting(e)) Setting.by[e.s("key")]?.let { s -> s.read(e.json["v"])?.let { rules[s.key] = it } }
        }
    }

    private fun push(vararg p: Pair<String, Any?>): Event {
        val e = Event(jsonOf("id" to clock.id(), "at" to clock.now(), *p))
        events = events + e
        lay(e); version++
        return e
    }

    /** Takes back a change the cloud has not seen yet. */
    fun undo(e: Event): Boolean {
        if (events.none { it.id == e.id }) return false
        events = events.filter { it.id != e.id }
        rebuild()
        return true
    }

    val pending get() = events.count { waiting(it) }

    // ---- settings ----
    fun setting(key: String): Any = rules[key] ?: words.rules[key] ?: Setting.by.getValue(key).default
    fun int(key: String) = setting(key) as Int
    fun flag(key: String) = setting(key) as Boolean
    val needed get() = int("gradReps")
    fun set(key: String, value: Any?): Event? {
        val v = Setting.by[key]?.clean(value) ?: return null
        return if (setting(key) == v) null else push("k" to "r", "key" to key, "v" to v)
    }

    // ---- words ----
    fun row(lemma: String): Word? = words.index[lemma]
    fun card(lemma: String): Card = cards[lemma] ?: words.index[lemma]?.card ?: Card()
    fun fixFor(form: String): String? {
        val f = Ru.norm(form); val a = reader.fix[f]; val b = fix[f]
        return if (a != null && b != null) (if (b.at >= a.at) b.lemma else a.lemma) else (b ?: a)?.lemma
    }
    fun lemma(story: Story?, form: String): String {
        val f = Ru.norm(form)
        return Ru.norm(fixFor(f) ?: story?.forms?.get(f)?.first() ?: f)
    }
    fun readings(story: Story?, form: String): List<String> = Ru.norm(form).let { f -> (story?.forms?.get(f) ?: listOf(f)).map { Ru.norm(it) }.filter { it.isNotEmpty() }.distinct() }
    fun isName(story: Story?, form: String) = Ru.norm(form).let { f -> fixFor(f) == null && story != null && f in story.names }
    /** The status as stored: also "dont_know", a word waiting for a learning place. */
    fun raw(lemma: String): String = status[lemma]?.let { if (it == "learning") card(lemma).status else it } ?: words.index[lemma]?.status ?: "new"
    fun status(lemma: String, story: Story? = null, form: String? = null): Status {
        status[lemma]?.let { return Status.of(it) }
        val w = words.index[lemma]
        if (w == null && form != null && isName(story, form)) return Status.IGNORED
        return Status.of(w?.status)
    }
    fun meaning(lemma: String, story: Story? = null): String =
        words.index[lemma]?.meaning?.ifEmpty { null } ?: story?.gloss?.get(lemma)?.ifEmpty { null } ?: meaning[lemma].orEmpty()

    fun setStatus(lemma: String, to: Status, story: Story? = null, form: String? = null, meaning: String? = null): Event? =
        if (status(lemma, story, form) == to) null else push("k" to "s", "l" to lemma, "to" to to.key, "m" to (meaning ?: meaning(lemma, story)))
    fun setFix(form: String, lemma: String): Event = push("k" to "f", "f" to Ru.norm(form), "l" to Ru.norm(lemma))

    /** Words of the list and words added here that the list does not have yet. */
    fun everyWord(): List<Word> = words.words + status.keys.filter { it !in words.index && status[it] != "new" }.map { Word("", it, meaning(it), status.getValue(it), null, source = "custom", card = card(it)) }

    /** Words you set to Learning that wait for one of the learning places, the next one first. */
    fun queue(): List<Word> = everyWord().filter { raw(it.key) == Status.QUEUED && (words.index[it.key] == null || words.index[it.key] === it) }.sortedWith(
        // The ones chosen here go to the front of the queue, the newest first.
        compareBy<Word> { if (it.key in status) 0 else 1 }.thenByDescending { w -> if (w.key in status) events.lastOrNull { it.kind == "s" && it.s("l") == w.key }?.at.orEmpty() else "" }
            .thenBy { it.date("queuedAt").ifEmpty { "~" } }.thenBy { it.rank ?: 999_999 })
    fun learning(): List<String> = (inUse.map { it.key } + cards.keys).distinct().filter { card(it).status == "learning" }
        .sortedWith(compareByDescending<String> { card(it).reps }.thenBy { row(it)?.date("learningStartedAt").orEmpty() }.thenBy { it })

    // ---- stories ----
    fun isDone(id: String): String? = reader.done[id] ?: done[id]
    fun unread(): List<Story> = reader.stories.filter { isDone(it.id) == null }.sortedBy { it.created }
    fun markDone(id: String): Event? = if (isDone(id) != null) null else push("k" to "d", "sid" to id)
    fun tags(id: String): List<String> { val a = reader.tags[id]; val b = tags[id]; return (if (a != null && (b == null || a.at > b.at)) a else b)?.tags.orEmpty() }
    fun setTags(id: String, list: List<String>): Event? {
        val clean = list.mapNotNull { cleanTag(it) }.distinct().take(12).sorted()
        return if (clean == tags(id)) null else push("k" to "t", "sid" to id, "tags" to clean)
    }

    /** The dictionary words of a story you are learning, and the ones still new, in story order. */
    fun storyWords(story: Story): Pair<List<String>, List<String>> {
        val seen = HashSet<String>(); val learning = ArrayList<String>(); val fresh = ArrayList<String>()
        for (t in story.tokens) {
            val l = lemma(story, t.form)
            if (seen.add(l)) when (status(l, story, t.form)) { Status.LEARNING -> learning += l; Status.NEW -> fresh += l; else -> {} }
        }
        return learning to fresh
    }

    /** How much of a story you know now, in percent of its running words. Names count as known. */
    fun known(story: Story): Double {
        if (story.tokens.isEmpty()) return 0.0
        val memo = HashMap<String, Boolean>()
        val n = story.tokens.count { t -> memo.getOrPut(t.form) { status(lemma(story, t.form), story, t.form).let { it == Status.KNOWN || it == Status.IGNORED } } }
        return n * 100.0 / story.tokens.size
    }

    class Tap(val lemma: String, val form: String, val sentence: Int, val event: Event?)

    /** A tap on word [n]: a new word becomes Learning; tapping the word just tapped ([last]) walks on through the statuses. */
    fun tap(story: Story, n: Int, last: String?): Tap? {
        val t = story.tokens.getOrNull(n) ?: return null
        val l = lemma(story, t.form); val s = status(l, story, t.form)
        val e = when { last == l -> setStatus(l, s.next, story, t.form); s == Status.NEW -> setStatus(l, Status.LEARNING, story, t.form); else -> null }
        return Tap(l, t.form, t.sentence, e)
    }

    /** The page you leave: every new word on it you did not tap becomes Known. */
    fun autoKnown(story: Story, tokens: Iterable<Int>, touched: Set<String>): List<Event> {
        val seen = HashSet<String>()
        return tokens.mapNotNull { n ->
            val t = story.tokens.getOrNull(n) ?: return@mapNotNull null
            val l = lemma(story, t.form)
            if (l in touched || !seen.add(l) || status(l, story, t.form) != Status.NEW) null else setStatus(l, Status.KNOWN, story, t.form)
        }
    }

    /** The first sentence of [story] with this dictionary word, and where the word stands in it. */
    fun context(story: Story, lemma: String): Pair<Sentence, IntRange>? =
        story.tokens.firstOrNull { lemma(story, it.form) == lemma }?.let { story.sentences[it.sentence] to (it.start until it.end) }

    // ---- flashcards ----
    enum class Deck { DUE, LEARNING, KNOWN }

    private fun candidates(): List<String> = (inUse.map { it.key } + cards.keys).distinct()

    fun deck(which: Deck, today: String = clock.today()): List<String> {
        val all = candidates().map { it to card(it) }
        return when (which) {
            Deck.DUE -> all.filter { it.second.due(today) }.sortedWith(compareBy({ if (it.second.status == "learning") 0 else 1 }, { it.second.next }, { it.first }))
            Deck.LEARNING -> all.filter { it.second.status == "learning" && it.second.last != today }.sortedWith(compareBy({ it.second.next }, { it.first }))
            Deck.KNOWN -> all.filter { it.second.status == "known" && it.second.due(today) }.sortedWith(compareBy({ it.second.next }, { it.first }))
        }.map { it.first }
    }

    /** Known words not due yet, the soonest first: for practising ahead. */
    fun ahead(today: String = clock.today(), n: Int = 30): List<String> = candidates().map { it to card(it) }.filter { it.second.status == "known" && !it.second.due(today) && it.second.last != today }
        .sortedWith(compareBy({ it.second.next }, { it.first })).take(n).map { it.first }

    fun storyDeck(story: Story): List<String> = storyWords(story).let { it.first + it.second }

    class Answer(val outcome: Srs.Outcome, val event: Event, val card: Card)

    fun review(lemma: String, g: Grade, today: String = clock.today()): Answer? {
        val c = card(lemma)
        if (!c.reviewable) return null
        val outcome = Srs.rate(c, g, today, needed, full).second
        val e = push("k" to "v", "l" to lemma, "g" to g.key, "day" to today, "p" to if (c.due(today)) null else 1)
        return Answer(outcome, e, card(lemma))
    }

    /** New words of the list still to be sorted, the most frequent first. */
    fun toSort(): List<Word> = int("vocabLimit").let { lim -> words.words.filter { !it.parked(lim) && words.index[it.key] === it && raw(it.key) == "new" }.sortedWith(compareBy({ it.rank ?: 999_999 }, { it.word })) }

    companion object {
        fun cleanTag(t: String): String? = Ru.norm(t.map { if (it.isISOControl() || it == '#' || it == ',') ' ' else it }.joinToString("").replace(Regex("\\s+"), " ")).take(24).trim().ifEmpty { null }
        internal fun same(a: JsonElement?, b: JsonElement?) = a == b
    }
}
