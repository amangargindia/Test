package app.rusreader.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

internal val json = Json { ignoreUnknownKeys = true; isLenient = true }

internal val JsonElement?.obj: JsonObject? get() = this as? JsonObject
internal val JsonElement?.arr: JsonArray? get() = this as? JsonArray
/** A JSON string, and nothing else. */
internal val JsonElement?.str: String? get() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
/** A number, also one written as a string. */
internal val JsonElement?.num: Double? get() = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.let { it.doubleOrNull ?: it.content.trim().toDoubleOrNull() }?.takeIf { it.isFinite() }
internal val JsonElement?.bool: Boolean? get() = (this as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
internal fun parseObject(text: String): JsonObject? = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
internal fun prim(v: Any?): JsonElement = when (v) {
    null -> JsonNull
    is String -> JsonPrimitive(v)
    is Number -> JsonPrimitive(v)
    is Boolean -> JsonPrimitive(v)
    is JsonElement -> v
    is Collection<*> -> JsonArray(v.map { prim(it) })
    else -> JsonPrimitive(v.toString())
}
internal fun jsonOf(vararg p: Pair<String, Any?>) = JsonObject(p.filter { it.second != null }.associate { it.first to prim(it.second) })
