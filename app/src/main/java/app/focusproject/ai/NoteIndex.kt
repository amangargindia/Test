package app.focusproject.ai

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.focusproject.FocusApp
import app.focusproject.data.Note
import app.focusproject.data.NoteChunk
import app.focusproject.study.AiChat
import app.focusproject.study.AiSettings
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * The notes index behind AI search (retrieval for RAG). Every note is cut into passages; each passage gets a
 * meaning vector from the AI service's embeddings endpoint when it has one. A search mixes meaning (cosine
 * similarity) with word matching (BM25), so it finds notes that say the same thing in other words, and still works
 * offline or with a service that has no embeddings. "Ask your notes" sends the best passages to the chat model,
 * which answers from them and names its sources.
 */
class NoteIndex(private val app: FocusApp) {
    private val dao get() = app.repo.dao
    private val settings = AiSettings(app)

    data class Hit(val note: Note, val passage: String, val score: Double)
    data class Answer(val text: String, val sources: List<Hit>)

    /** The embeddings model for the current service, or empty. A custom one can be set in assistant settings. */
    fun embedModel(): String = AssistantPrefs(app).embedModel.ifBlank { AiProviders.of(settings.baseUrl)?.embedModel.orEmpty() }

    /** Brings the index up to date: new and changed notes are cut and embedded, deleted ones dropped. */
    suspend fun update(): Int {
        val notes = dao.allNotes().filter { it.deletedAt == null }
        val byId = notes.associateBy { it.id }
        val state = dao.noteChunkState().associateBy { it.noteId }
        for (gone in state.keys - byId.keys) dao.deleteNoteChunks(gone)
        val model = embedModel().takeIf { settings.key.isNotBlank() && it.isNotBlank() && !embedRefused(it) }
        val stale = notes.filter { n ->
            val s = state[n.id]
            s == null || s.at != n.updatedAt || (model != null && (s.embedded == 0 || s.model != model))
        }
        var done = 0
        for (batch in stale.chunked(16)) {
            val chunks = batch.flatMap { n -> chunk(n).mapIndexed { i, t -> NoteChunk("${n.id}:$i", n.id, i, t, null, "", n.updatedAt) } }
            val vectors = model?.let { m ->
                runCatching { AiClient(settings).embed(chunks.map { it.text.take(MAX_EMBED_CHARS) }, m) }
                    .onFailure { refuseEmbedding(m) }.getOrNull()
            }
            batch.forEach { dao.deleteNoteChunks(it.id) }
            dao.upsertNoteChunks(chunks.mapIndexed { i, c -> vectors?.getOrNull(i)?.let { c.copy(vector = pack(it), model = model!!) } ?: c })
            done += batch.size
        }
        return done
    }

    /** The notes that best match [query], best first, each with its best passage. */
    suspend fun search(query: String, limit: Int = 20, projectId: String? = null): List<Hit> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { searchNow(query, limit, projectId) }

    private suspend fun searchNow(query: String, limit: Int, projectId: String?): List<Hit> {
        if (query.isBlank()) return emptyList()
        update()
        val notes = dao.allNotes().filter { it.deletedAt == null && (projectId == null || it.projectId == projectId) }.associateBy { it.id }
        val chunks = dao.noteChunks().filter { it.noteId in notes }
        if (chunks.isEmpty()) return emptyList()
        val lexical = Bm25(chunks.map { it.text }).scores(query)
        val model = chunks.firstOrNull { it.vector != null }?.model
        val q = model?.let { m -> runCatching { AiClient(settings).embed(listOf(query), m).first() }.getOrNull() }
        val semantic = chunks.map { c -> if (q != null && c.vector != null && c.model == model) cosine(q, unpack(c.vector)) else null }
        val combined = combine(lexical, semantic)
        return chunks.indices.sortedByDescending { combined[it] }
            .filter { combined[it] > 0 }
            .distinctBy { chunks[it].noteId }
            .take(limit)
            .map { Hit(notes.getValue(chunks[it].noteId), chunks[it].text, combined[it]) }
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

    /** The embeddings model when it can be used now, else null. */
    fun usableModel(): String? = embedModel().takeIf { settings.key.isNotBlank() && it.isNotBlank() && !embedRefused(it) }
    fun refuse(model: String) = refuseEmbedding(model)

    private fun embedRefused(model: String): Boolean {
        val p = AssistantPrefs(app)
        return p.embedRefusedKey == key(model) && System.currentTimeMillis() - p.embedRefusedAt < 24 * 3_600_000L
    }
    private fun refuseEmbedding(model: String) { AssistantPrefs(app).apply { embedRefusedKey = key(model); embedRefusedAt = System.currentTimeMillis() } }
    private fun key(model: String) = settings.baseUrl + "|" + model

    companion object {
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
         * Mixes word scores and meaning scores: each is scaled to 0..1 over the candidates; meaning weighs more when
         * present. Without vectors it is word matching alone.
         */
        fun combine(lexical: DoubleArray, semantic: List<Double?>): DoubleArray {
            val maxL = lexical.maxOrNull()?.takeIf { it > 0 } ?: 1.0
            val sem = semantic.filterNotNull()
            if (sem.isEmpty()) return DoubleArray(lexical.size) { lexical[it] / maxL }
            val lo = sem.min(); val hi = sem.max(); val span = (hi - lo).takeIf { it > 1e-9 } ?: 1.0
            return DoubleArray(lexical.size) { i ->
                val s = semantic[i]?.let { (it - lo) / span } ?: 0.0
                0.65 * s + 0.35 * (lexical[i] / maxL)
            }
        }

        fun tokens(s: String): List<String> = s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 1 }

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork("note-index", ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<NoteIndexWorker>().setInitialDelay(20, TimeUnit.SECONDS).build())
        }
    }

    /** Okapi BM25 over the passages. */
    class Bm25(docs: List<String>, private val k1: Double = 1.2, private val b: Double = 0.75) {
        private val toks = docs.map { tokens(it) }
        private val avg = toks.map { it.size }.average().takeIf { it > 0 } ?: 1.0
        private val df = HashMap<String, Int>().apply { toks.forEach { d -> d.toSet().forEach { t -> merge(t, 1, Int::plus) } } }
        private val n = docs.size

        fun scores(query: String): DoubleArray {
            val q = tokens(query).toSet()
            return DoubleArray(n) { i ->
                val tf = toks[i].groupingBy { it }.eachCount()
                q.sumOf { t ->
                    val f = tf[t] ?: prefix(tf, t)
                    if (f == 0) 0.0 else {
                        val idf = ln(1 + (n - (df[t] ?: 1) + 0.5) / ((df[t] ?: 1) + 0.5))
                        idf * f * (k1 + 1) / (f + k1 * (1 - b + b * toks[i].size / avg))
                    }
                }
            }
        }

        /** "photosynth" finds "photosynthesis": a query word of 4+ letters that starts a word counts once. */
        private fun prefix(tf: Map<String, Int>, t: String) = if (t.length >= 4 && tf.keys.any { it.startsWith(t) }) 1 else 0
    }
}

class NoteIndexWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        runCatching { NoteIndex(applicationContext as FocusApp).update() }
        return Result.success()
    }
}
