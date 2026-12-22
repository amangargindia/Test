package app.rusreader.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** Rus Reader's sync service (the edge function leximeter-sync). Every call blocks and throws [RrError]. */
interface Cloud {
    /** [text] is the whole answer, kept on the phone as it came. */
    class Got(val content: JsonObject?, val updatedAt: String?, val unchanged: Boolean, val text: String)
    fun get(doc: String, since: String? = null): Got
    /** Null when somebody else wrote first. */
    fun put(doc: String, content: JsonObject, base: String?): String?
    class Asked(val ok: Boolean, val running: Boolean, val status: Int, val message: String)
    fun refill(): Asked
    fun job(after: String?): JsonObject
    fun history(): JsonArray
}

/** The outbox "kobox", shared with the Kindle: a list of events that only ever grows until they are in the word list. */
object Outbox {
    const val KEEP_APPLIED_DAYS = 3
    const val KEEP_MAX_DAYS = 90
    const val MAX = 6000

    fun merge(a: List<Event>, b: List<Event>): List<Event> = (a + b).filter { it.valid }.distinctBy { it.id }.sortedBy { it.at }

    fun prune(list: List<Event>, applied: Set<String>, nowMs: Long): List<Event> = list.filter { e ->
        val age = (nowMs - (Days.ms(e.at) ?: nowMs)) / 86_400_000.0
        age <= KEEP_MAX_DAYS && !(e.id in applied && age > KEEP_APPLIED_DAYS)
    }.takeLast(MAX)

    fun of(o: JsonObject?): List<Event> = o?.get("ev").arr.orEmpty().mapNotNull { it.obj?.let(::Event) }

    class Sent(val events: List<Event>, val new: Int)

    /** Puts [local] into the cloud's outbox together with what is there. Other devices' events are kept as they are. */
    fun exchange(cloud: Cloud, local: List<Event>, applied: Set<String>, nowMs: Long): Sent {
        repeat(4) {
            val got = cloud.get("kobox")
            val remote = of(got.content)
            val merged = prune(merge(local, remote), applied, nowMs)
            val there = remote.mapTo(HashSet()) { it.id }
            if (got.content != null && merged.size == remote.size && merged.all { it.id in there }) return Sent(merged, 0)
            val doc = jsonOf("v" to 1, "ev" to merged.map { it.json }, "at" to Days.iso(nowMs))
            if (cloud.put("kobox", doc, got.updatedAt) != null) return Sent(merged, merged.count { it.id !in there })
        }
        throw RrError("RR-SYNC-409")
    }
}

/** What the story job on GitHub is doing (Core.job_stage in rr_core.lua). */
class JobStage(val text: String, val head: String = "", val log: List<String> = emptyList(), val age: Int? = null, val end: End? = null, val step: Pair<Int, Int>? = null) {
    enum class End { OK, FAILED, NO_PIN }
    val quiet get() = age != null && age > 120

    companion object {
        private val steps = listOf(
            "Refill" to "Writing your story, then checking every word", "pymorphy3" to "Installing the word tools", "setup-python" to "Installing the word tools",
            "today's story" to "Checking the daily Kindle story", "Playwright" to "Installing the tools", "Complete job" to "Finishing", "Post " to "Finishing",
        )
        fun of(js: JsonObject): JobStage {
            if (js["found"].bool != true) return JobStage("Asking GitHub to start the story job")
            val state = js["status"].str
            if (state == "completed") return when {
                js["conclusion"].str != "success" -> JobStage("The story job failed", end = End.FAILED)
                js["story"].str == "skipped" -> JobStage("The story job could not unlock the keys", end = End.NO_PIN)
                else -> JobStage("Done", end = End.OK)
            }
            if (state != "in_progress") return JobStage("Waiting for GitHub to start the job")
            val p = js["progress"].obj
            val stage = p?.get("stage").str
            if (p != null && !stage.isNullOrEmpty() && p["ended"].bool != true) {
                val of = p["of"].num?.toInt() ?: 0; val n = p["story"].num?.toInt() ?: 0; val tries = p["attempts"].num?.toInt() ?: 0; val t = p["attempt"].num?.toInt() ?: 0
                val head = if (of > 0 && n > 0) "Story $n of $of" + (if (tries > 1 && t > 0) ", try $t of $tries" else "") else ""
                return JobStage(stage, head, p["log"].arr.orEmpty().mapNotNull { it.obj?.get("text").str }, p["ageSeconds"].num?.toInt())
            }
            val step = js["step"].str.orEmpty()
            val total = js["total"].num?.toInt() ?: 0
            return JobStage(steps.firstOrNull { (k, _) -> if (k == "Post ") step.startsWith(k) else k in step }?.second ?: "Starting up", step = if (total > 0) (js["done"].num?.toInt() ?: 0) to total else null)
        }
    }
}
