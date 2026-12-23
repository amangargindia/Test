package app.focusproject.ai

import androidx.room.withTransaction
import app.focusproject.FocusApp
import app.focusproject.data.Note
import app.focusproject.data.NoteChunk
import app.focusproject.study.AiChat
import app.focusproject.study.AiSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * The notes index behind AI search (retrieval for RAG). Every note is cut into passages; each passage gets a
 * meaning vector from the AI service's embeddings endpoint when it has one (see [Embeddings]). A search mixes meaning
 * (cosine similarity) with word matching (BM25), so it finds notes that say the same thing in other words, and still works
 * offline or with a service that has no embeddings. "Ask your notes" sends the best passages to the chat model,
 * which answers from them and names its sources.
 */
class NoteIndex(private val app: FocusApp) {
    private val dao get() = app.repo.dao
    private val settings = AiSettings(app)

    data class Hit(val note: Note, val passage: String, val score: Double)
    data class Answer(val text: String, val sources: List<Hit>)

    val vectors = Embeddings(app, object : Embeddings.Shelf {
        override val making get() = NoteIndex.making
        override suspend fun count() = dao.noteChunkCount()
        override suspend fun without(mark: String, n: Int) = dao.noteChunksWithout(mark, n)
        override suspend fun missing(mark: String) = dao.noteChunksMissing(mark)
        override suspend fun page(mark: String, after: String, n: Int) = dao.noteVectors(mark, after, n)
        override suspend fun keep(made: List<Embeddings.Made>, mark: String) = app.db.withTransaction { made.forEach { dao.setNoteVector(it.id, it.text, it.vector, mark) } }
    })

    /** Cuts new and changed notes into passages and drops deleted ones; nothing is asked of the AI. Returns how many changed. */
    suspend fun update(): Int = lock.withLock {
        val now = dao.noteStamps(); val old = dao.noteChunkStamps().associate { it.source to it.stamp }
        val live = now.mapTo(HashSet()) { it.source }
        old.keys.filter { it !in live }.chunked(400).forEach { dao.deleteNoteChunks(it) }
        val stale = now.filter { old[it.source] != it.stamp }
        stale.chunked(50).forEach { batch -> app.db.withTransaction {
            val ids = batch.map { it.source }
            // A passage whose words are the same keeps its vector.
            val had = dao.noteChunksOf(ids).filter { it.vector != null }.associateBy { it.noteId to it.text }
            dao.deleteNoteChunks(ids)
            dao.upsertNoteChunks(dao.notesIn(ids).flatMap { n -> chunk(n).mapIndexed { i, t -> val v = had[n.id to t]; NoteChunk("${n.id}:$i", n.id, i, t, v?.vector, v?.model ?: "", n.updatedAt) } })
        } }
        stale.size
    }

    /** Everything ready for the next search: the passages and their vectors. */
    suspend fun prepare(patience: Int = 0): Int = update().also { vectors.fill(patience) }

    /** The notes that best match [query], best first, each with its best passage. Without [meaning] it is by words alone, at once. */
    suspend fun search(query: String, limit: Int = 20, projectId: String? = null, meaning: Boolean = true): List<Hit> = withContext(Dispatchers.Default) {
        if (query.isBlank()) return@withContext emptyList()
        update()
        if (meaning) vectors.catchUp(2_500)
        val chunks = dao.notePassages()
        if (chunks.isEmpty()) return@withContext emptyList()
        val close = (if (meaning) vectors.near(query) else null)?.let { m -> chunks.map { m[it.id] } }
        val words = Bm25(chunks.map { it.text }).scores(query)
        val score = combine(words, close ?: chunks.map { null })
        for (i in chunks.indices) if (words[i] <= 0.0 && (close?.get(i) ?: 0.0) < Embeddings.CLOSE) score[i] = 0.0
        // More than asked for: some may be of another project.
        val best = chunks.indices.filter { score[it] > 0 }.sortedByDescending { score[it] }.distinctBy { chunks[it].source }
        val out = ArrayList<Hit>()
        for (part in best.chunked(limit.coerceAtLeast(20))) {
            val notes = dao.notesIn(part.map { chunks[it].source }).associateBy { it.id }
            part.forEach { i -> notes[chunks[i].source]?.takeIf { it.deletedAt == null && (projectId == null || it.projectId == projectId) }?.let { out += Hit(it, chunks[i].text, score[i]) } }
            if (out.size >= limit) break
        }
        out.take(limit)
    }

    /** Answers [question] from the notes, naming the notes it used as [1], [2] and so on. */
    suspend fun ask(question: String, projectId: String? = null): Answer {
        val hits = search(question, 8, projectId)
        if (hits.isEmpty()) return Answer("No note seems to be about that.", emptyList())
        val context = hits.mapIndexed { i, h -> "[${i + 1}] ${h.note.title.ifBlank { "Untitled" }}\n${h.passage.take(1800)}" }.joinToString("\n\n")
        val text = AiChat(settings).complete(
            "You answer questions from the user's own study notes. Use only the passages given. Cite the notes you use as [1], [2] " +
                "matching their numbers. If the passages do not answer it, say so and say what they do contain. Be short and clear, in " +
                "the user's language, Markdown, no emoji.",
            "Question: $question\n\nPassages:\n$context", json = false)
        return Answer(text.trim(), hits)
    }

    companion object {
        private val lock = Mutex(); private val making = Mutex()
        const val PASSAGE = 900
        const val MAX_EMBED_CHARS = 6000

        /** Cuts a note into passages of about [PASSAGE] characters at paragraph (then sentence) breaks, title first. */
        fun chunk(n: Note): List<String> {
            val head = n.title.trim()
            val paras = n.body.split(Regex("\n\\s*\n")).map { it.trim() }.filter { it.isNotEmpty() }
                .flatMap { p -> if (p.length <= PASSAGE) listOf(p) else p.split(Regex("(?<=[.!?])\\s+")).let { s -> pack(s, PASSAGE, " ") } }
            val bodies = pack(paras, PASSAGE, "\n\n")
            if (bodies.isEmpty()) return listOf(head.ifBlank { "Untitled note" })
            return bodies.map { if (head.isBlank()) it else "$head\n$it" }
        }

        private fun pack(parts: List<String>, max: Int, sep: String): List<String> {
            val out = mutableListOf<String>(); val cur = StringBuilder()
            for (p in parts) {
                if (cur.isNotEmpty() && cur.length + sep.length + p.length > max) { out += cur.toString(); cur.clear() }
                if (cur.isNotEmpty()) cur.append(sep)
                cur.append(if (p.length > max * 2) p.take(max * 2) else p)
            }
            if (cur.isNotEmpty()) out += cur.toString()
            return out
        }

        fun pack(v: FloatArray): ByteArray = ByteBuffer.allocate(v.size * 4).order(ByteOrder.LITTLE_ENDIAN).apply { v.forEach { putFloat(it) } }.array()
        fun unpack(b: ByteArray): FloatArray { val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN); return FloatArray(b.size / 4) { bb.getFloat() } }

        fun cosine(a: FloatArray, b: FloatArray): Double {
            if (a.size != b.size || a.isEmpty()) return 0.0
            var dot = 0.0; var na = 0.0; var nb = 0.0
            for (i in a.indices) { dot += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i] }
            return if (na == 0.0 || nb == 0.0) 0.0 else dot / (sqrt(na) * sqrt(nb))
        }

        /**
         * Mixes word scores with closeness in meaning (0 to 1, see [Embeddings.near]); meaning weighs more when present.
         * Without vectors it is word matching alone.
         */
        fun combine(lexical: DoubleArray, semantic: List<Double?>): DoubleArray {
            val top = lexical.maxOrNull()?.takeIf { it > 0 } ?: 1.0
            if (semantic.all { it == null }) return DoubleArray(lexical.size) { lexical[it] / top }
            return DoubleArray(lexical.size) { i -> 0.65 * (semantic[i] ?: 0.0) + 0.35 * (lexical[i] / top) }
        }

        fun tokens(s: String): List<String> = s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 1 }
    }

    /**
     * Okapi BM25 over the passages. It reads through each text once for the words asked for, and keeps nothing: cutting
     * every passage into words for every search made a mountain of small objects.
     */
    class Bm25(private val docs: List<String>, private val k1: Double = 1.2, private val b: Double = 0.75) {
        fun scores(query: String): DoubleArray {
            val q = tokens(query).distinct(); val n = docs.size; val out = DoubleArray(n)
            if (q.isEmpty() || n == 0) return out
            val tf = Array(q.size) { FloatArray(n) }; val df = IntArray(q.size); val long = IntArray(n)
            docs.forEachIndexed { i, d ->
                val low = d.lowercase(); long[i] = low.length
                q.forEachIndexed { k, t ->
                    var whole = 0; var start = false; var at = low.indexOf(t)
                    while (at >= 0) {
                        val end = at + t.length
                        if (at == 0 || !low[at - 1].isLetterOrDigit()) { if (end == low.length || !low[end].isLetterOrDigit()) whole++ else start = true }
                        at = low.indexOf(t, end)
                    }
                    if (whole > 0) df[k]++
                    // "photosynth" finds "photosynthesis": a query word of 4+ letters that starts a word counts once.
                    tf[k][i] = if (whole > 0) whole.toFloat() else if (start && t.length >= 4) 1f else 0f
                }
            }
            val avg = long.average().coerceAtLeast(1.0)
            q.indices.forEach { k ->
                val seen = df[k].coerceAtLeast(1); val idf = ln(1 + (n - seen + 0.5) / (seen + 0.5))
                for (i in 0 until n) { val f = tf[k][i]; if (f > 0) out[i] += idf * f * (k1 + 1) / (f + k1 * (1 - b + b * long[i] / avg)) }
            }
            return out
        }
    }
}
