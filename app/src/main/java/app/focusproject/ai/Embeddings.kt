package app.focusproject.ai

import app.focusproject.FocusApp
import app.focusproject.data.PassageText
import app.focusproject.data.PassageVector
import app.focusproject.data.quietly
import app.focusproject.study.AiSettings
import app.focusproject.study.CardWriter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The meaning side of the two indexes (study notes and Life): a small vector for every passage, made by the AI service
 * when it can. Words find things straight away; vectors are made after that, a few dozen at a time, and what was made is
 * kept. Only a real "no" (this service or model has no embeddings) stops the asking for a day. Being offline, a busy
 * service, or a search that was left half way do not.
 */
class Embeddings(private val app: FocusApp, private val shelf: Shelf) {
    /** Where an index keeps its passages: the same questions, asked of two tables. */
    interface Shelf {
        /** Held while vectors are being made, so two searches never pay for the same ones. */
        val making: Mutex
        suspend fun count(): Int
        /** Passages with no vector, or one of another model. */
        suspend fun without(mark: String, n: Int): List<PassageText>
        suspend fun missing(mark: String): Int
        /** Vectors marked [mark], in the order of their ids, after [after]. */
        suspend fun page(mark: String, after: String, n: Int): List<PassageVector>
        /** Keeps them, each only while the passage still has the words it was made from. */
        suspend fun keep(made: List<Made>, mark: String)
    }
    class Made(val id: String, val text: String?, val vector: ByteArray)

    /** How search works now, to show. [missing]: passages still found by their words only. */
    data class State(val passages: Int, val missing: Int, val key: Boolean, val model: Boolean) { val meaning get() = model && missing < passages }

    private val settings = AiSettings(app); private val prefs = AssistantPrefs(app)
    private val model get() = prefs.embedModel.ifBlank { AiProviders.of(settings.baseUrl)?.embedModel.orEmpty() }
    private fun refusal(model: String) = settings.baseUrl + "|" + model

    /** What vectors made now are marked with. Null when none can be made: no key, no model for it, or a service that said no today. */
    private fun mark(): String? = model.takeIf { settings.key.isNotBlank() && it.isNotBlank() && !(prefs.embedRefusedKey == refusal(it) && System.currentTimeMillis() - prefs.embedRefusedAt < DAY) }?.let { it + SMALL }

    suspend fun state(): State { val m = mark(); val n = shelf.count(); return State(n, if (m == null) n else shelf.missing(m), settings.key.isNotBlank(), m != null) }

    private suspend fun ask(texts: List<String>): List<ByteArray> { val m = model; return AiClient(settings).embed(texts.map { it.take(NoteIndex.MAX_EMBED_CHARS) }, m).map { small(it, m) } }
    private fun remember(e: CardWriter.Failed) { if (e.no) prefs.apply { embedRefusedKey = refusal(model); embedRefusedAt = System.currentTimeMillis() } }

    /**
     * Makes the vectors that are missing, until all are there or the service stops answering. Returns how many it made.
     * Told to slow down, it waits, at most [patience] times.
     */
    suspend fun fill(patience: Int = 0): Int {
        val mark = mark() ?: return 0
        if (!shelf.making.tryLock()) return 0
        try {
            // Vectors of before 1.31 were kept at full size. They are made small here, without asking for them again.
            val old = mark.removeSuffix(SMALL)
            while (true) { val rows = shelf.page(old, "", 200); if (rows.isEmpty()) break; shelf.keep(rows.map { Made(it.id, null, small(NoteIndex.unpack(it.vector), old)) }, mark) }
            var made = 0; var waits = patience; var last = emptyList<PassageText>()
            while (true) {
                val next = shelf.without(mark, BATCH)
                // The same ones again would be asked for, and paid for, for ever.
                if (next.isEmpty() || next == last) return made
                val v = try { ask(next.map { it.text }) } catch (e: CardWriter.Failed) { if (e.code == 429 && waits-- > 0) null else { remember(e); return made } }
                if (v == null) { delay(35_000); continue }
                shelf.keep(next.mapIndexed { i, p -> Made(p.id, p.text, v[i]) }, mark); made += next.size; last = next
            }
        } finally { shelf.making.unlock() }
    }

    /** Starts making what is missing and gives it [wait] ms. What is ready by then is used now; the rest goes on, for the next search. */
    suspend fun catchUp(wait: Long) {
        val mark = mark() ?: return
        if (shelf.without(mark, 1).isEmpty()) return
        val job = app.appScope.launch { quietly("Vectors") { fill() } }
        withTimeoutOrNull(wait) { job.join() }
    }

    /**
     * How close each passage is to [query] in meaning, by passage: 0 is as close as any text is to any other, 1 the best of
     * them. Null when it cannot be told: words alone decide then.
     */
    suspend fun near(query: String): Map<String, Double>? {
        val mark = mark() ?: return null
        var page = shelf.page(mark, "", 500); if (page.isEmpty()) return null
        val key = refusal(mark) + "|" + query.trim().lowercase()
        val q = synchronized(asked) { asked[key] } ?: try { ask(listOf(query)).first().also { synchronized(asked) { asked[key] = it } } } catch (e: CardWriter.Failed) { remember(e); return null }
        val out = HashMap<String, Double>()
        // A page at a time: all vectors together are never in memory.
        while (page.isNotEmpty()) { page.forEach { out[it.id] = alike(q, it.vector) }; page = shelf.page(mark, page.last().id, 500) }
        // Services differ in how alike they find texts that have nothing to do with each other: the middle one of many tells.
        val tight = "gemini" in mark; val all = out.values.sorted()
        val base = if (all.size >= 30) all[all.size / 2] else if (tight) 0.55 else 0.15
        val span = maxOf(all.last() - base, if (tight) 0.12 else 0.2)
        out.entries.forEach { it.setValue(((it.value - base) / span).coerceIn(0.0, 1.0)) }
        return out
    }

    companion object {
        /** From here on a passage that shares no word with the question still counts as found. */
        const val CLOSE = 0.4

        /** Ends the model's name on vectors kept small. */
        const val SMALL = "#8"
        private const val KEEP = 768
        private const val BATCH = 64
        private const val DAY = 24 * 3_600_000L

        /** The last questions and their vectors: asking what was just searched for costs nothing. */
        private val asked = object : LinkedHashMap<String, ByteArray>(32, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, ByteArray>?) = size > 24 }

        /**
         * One byte for each number, and of models made for that only the first [KEEP] numbers: the rest refine them. That is
         * a sixteenth of what the service sends, or less, for the same results.
         */
        fun small(v: FloatArray, model: String): ByteArray {
            val n = if (v.size > KEEP && ("text-embedding-3" in model || "gemini-embedding" in model)) KEEP else v.size
            var top = 0f; for (i in 0 until n) top = maxOf(top, abs(v[i]))
            return ByteArray(n) { i -> if (top <= 0f) 0 else Math.round(v[i] / top * 127).toByte() }
        }

        /** How alike two small vectors are, from -1 to 1. */
        fun alike(a: ByteArray, b: ByteArray): Double {
            if (a.size != b.size || a.isEmpty()) return 0.0
            var dot = 0; var na = 0; var nb = 0
            for (i in a.indices) { val x = a[i].toInt(); val y = b[i].toInt(); dot += x * y; na += x * x; nb += y * y }
            return if (na == 0 || nb == 0) 0.0 else dot / (sqrt(na.toDouble()) * sqrt(nb.toDouble()))
        }
    }
}
