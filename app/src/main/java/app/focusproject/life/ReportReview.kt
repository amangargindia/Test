package app.focusproject.life

import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * The written part of a report: what a day, week, month or year was like. The AI writes it, the user can change it, and it
 * is kept as an item (kind [LifeKind.REVIEW]), so it is there next time, is found by the search and is in every backup.
 */
data class ReportReview(
    val headline: String = "", val summary: String = "", val wins: List<String> = emptyList(), val watch: List<String> = emptyList(),
    val patterns: List<String> = emptyList(), val next: List<String> = emptyList(), val moment: String = "",
) {
    val isEmpty get() = headline.isBlank() && summary.isBlank() && wins.isEmpty() && watch.isEmpty() && patterns.isEmpty() && next.isEmpty() && moment.isBlank()

    fun json(): JsonObject = buildJsonObject {
        put("summary", summary); put("moment", moment)
        fun list(k: String, l: List<String>) = put(k, JsonArray(l.map { JsonPrimitive(it) }))
        list("wins", wins); list("watch", watch); list("patterns", patterns); list("next", next)
    }

    /** All of it as plain words, for the search and for sharing. */
    fun text(): String = listOfNotNull(headline.ifBlank { null }, summary.ifBlank { null }, moment.ifBlank { null }?.let { "The moment: $it" },
        wins.said("Went well"), watch.said("To watch"), patterns.said("Patterns"), next.said("Next")).joinToString("\n")
    private fun List<String>.said(name: String) = if (isEmpty()) null else "$name: " + joinToString(" ") { it.trimEnd('.') + "." }

    companion object {
        /** Reads what the AI answered or what was kept; whatever is missing or of another shape is left out. */
        fun of(o: JsonObject, headline: String = ""): ReportReview {
            fun s(k: String) = runCatching { (o[k] as? JsonPrimitive)?.contentOrNull }.getOrNull().orEmpty().trim()
            fun l(k: String) = when (val v = o[k]) { is JsonArray -> v.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.removePrefix("- ")?.ifBlank { null } }; is JsonPrimitive -> v.contentOrNull.orEmpty().lines().map { it.trim().removePrefix("- ") }.filter { it.isNotBlank() }; else -> emptyList() }
            return ReportReview(headline.ifBlank { s("headline") }, s("summary"), l("wins"), l("watch"), l("patterns"), l("next"), s("moment"))
        }

        fun of(i: LifeItem): ReportReview = runCatching { of(Json.parseToJsonElement(i.body).jsonObject, i.title) }.getOrElse { ReportReview(i.title, i.body) }

        /** The review kept for the period of [kind] that starts on [from]. */
        fun find(items: List<LifeItem>, kind: String, from: Long): LifeItem? = items.filter { it.kind == LifeKind.REVIEW && it.tag == kind && it.day == from }.maxByOrNull { it.updatedAt }

        /** The item to keep [r] in: the one that is there already, or a new one. */
        fun item(items: List<LifeItem>, kind: String, from: Long, r: ReportReview): LifeItem =
            (find(items, kind, from) ?: LifeItem(kind = LifeKind.REVIEW, tag = kind, day = from)).copy(title = r.headline.trim(), body = r.json().toString())
    }
}
