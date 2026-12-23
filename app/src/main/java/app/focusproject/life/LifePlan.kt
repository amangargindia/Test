package app.focusproject.life

import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * What an event or a task has beyond its day and time: a place, reminders, a repeat rule, a last day. It is kept as JSON
 * in the item's `extra` column. A task's rule stays in its `tag`, where it always was, because `tag` holds an event's colour.
 */
data class LifePlan(val place: String = "", val remind: List<Int> = emptyList(), val rule: String = "NONE", val endDay: Long? = null, val until: Long? = null, val skip: List<Long> = emptyList()) {
    fun json(): String = if (this == LifePlan()) "" else buildJsonObject {
        if (place.isNotBlank()) put("place", JsonPrimitive(place)); if (remind.isNotEmpty()) put("remind", JsonArray(remind.map { JsonPrimitive(it) })); if (rule != "NONE") put("rule", JsonPrimitive(rule))
        endDay?.let { put("end", JsonPrimitive(it)) }; until?.let { put("until", JsonPrimitive(it)) }; if (skip.isNotEmpty()) put("skip", JsonArray(skip.map { JsonPrimitive(it) }))
    }.toString()

    companion object {
        /** Repeat rules and what they are called. "DAYS:135" is Monday, Wednesday and Friday. */
        val RULES = listOf("NONE" to "Does not repeat", "DAILY" to "Every day", "WEEKDAYS" to "Every weekday", "WEEKLY" to "Every week", "BIWEEKLY" to "Every two weeks", "MONTHLY" to "Every month", "YEARLY" to "Every year")

        fun of(i: LifeItem): LifePlan {
            val rule = if (i.kind == LifeKind.TASK) i.tag.ifBlank { "NONE" } else "NONE"
            if (!i.extra.startsWith("{")) return LifePlan(rule = rule)
            return runCatching {
                val o = Json.parseToJsonElement(i.extra).jsonObject
                fun longs(k: String) = o[k]?.jsonArray?.mapNotNull { it.jsonPrimitive.longOrNull }.orEmpty()
                LifePlan(o["place"]?.jsonPrimitive?.contentOrNull.orEmpty(), longs("remind").map { it.toInt() }, if (i.kind == LifeKind.TASK) rule else o["rule"]?.jsonPrimitive?.contentOrNull ?: "NONE", o["end"]?.jsonPrimitive?.longOrNull, o["until"]?.jsonPrimitive?.longOrNull, longs("skip"))
            }.getOrDefault(LifePlan(rule = rule))
        }

        fun ruleName(rule: String): String = if (rule.startsWith("DAYS:")) "Every " + rule.drop(5).mapNotNull { c -> c.digitToIntOrNull()?.takeIf { it in 1..7 }?.let { DayOfWeek.of(it).getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()) } }.joinToString(", ")
            else RULES.firstOrNull { it.first == rule }?.second ?: rule.lowercase()

        /** True when something that started on [start] with this rule falls on [d] too. */
        fun falls(rule: String, start: LocalDate, d: LocalDate): Boolean {
            if (d == start) return true
            if (d < start) return false
            return when {
                rule == "DAILY" -> true
                rule == "WEEKDAYS" -> d.dayOfWeek.value <= 5
                rule == "WEEKLY" -> d.dayOfWeek == start.dayOfWeek
                rule == "BIWEEKLY" -> (d.toEpochDay() - start.toEpochDay()) % 14 == 0L
                // The 31st falls on the last day of a shorter month, and 29 February on the 28th.
                rule == "MONTHLY" -> d.dayOfMonth == minOf(start.dayOfMonth, d.lengthOfMonth())
                rule == "YEARLY" -> d.month == start.month && d.dayOfMonth == minOf(start.dayOfMonth, d.lengthOfMonth())
                rule.startsWith("DAYS:") -> d.dayOfWeek.value.toString() in rule.drop(5)
                else -> false
            }
        }

        /** The next day after [day] by the rule, or null when it does not repeat. */
        fun next(rule: String, day: Long, start: Long = day): Long? {
            if (rule.isBlank() || rule == "NONE") return null
            val s = LocalDate.ofEpochDay(start); var d = LocalDate.ofEpochDay(day)
            repeat(800) { d = d.plusDays(1); if (falls(rule, s, d)) return d.toEpochDay() }
            return null
        }

        /**
         * The items with every event put on each day it falls on between [from] and [to]: repeating events once per time,
         * events of several days once per day. Copies keep the id of the event they belong to. Other items pass through.
         */
        fun expand(items: List<LifeItem>, from: Long, to: Long): List<LifeItem> {
            if (items.none { it.kind == LifeKind.EVENT && it.extra.startsWith("{") }) return items
            return items.flatMap { i ->
                if (i.kind != LifeKind.EVENT || i.day == null || !i.extra.startsWith("{")) return@flatMap listOf(i)
                val p = of(i); val long = (p.endDay ?: i.day) - i.day
                if (p.rule == "NONE" && long <= 0) return@flatMap listOf(i)
                val start = LocalDate.ofEpochDay(i.day); val out = mutableListOf<LifeItem>()
                val last = minOf(to, p.until ?: to)
                var d = maxOf(i.day, from - long)
                while (d <= last || (p.rule == "NONE" && d == i.day)) {
                    if ((d == i.day || falls(p.rule, start, LocalDate.ofEpochDay(d))) && d !in p.skip) for (k in 0..long.coerceAtMost(60)) if (d + k in from..to)
                        out += i.copy(day = d + k, at = if (k == 0L) i.at?.let { it + LifeLogic.startOf(d) - LifeLogic.startOf(i.day) } else null, title = if (long > 0) "${i.title} (day ${k + 1} of ${long + 1})" else i.title)
                    if (p.rule == "NONE") break
                    d++
                }
                out
            }
        }

        /** [i] as an event or a task with this day, time and plan. The one place that knows where each of them is kept. */
        fun set(i: LifeItem, kind: String, day: Long?, time: LocalTime?, minutes: Int, p: LifePlan, hue: Int = 0): LifeItem {
            val event = kind == LifeKind.EVENT; val rule = if (day == null) "NONE" else p.rule
            val at = if (day == null || time == null) null else LocalDate.ofEpochDay(day).atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val extra = LifePlan(p.place.trim(), if (day == null) emptyList() else p.remind.distinct().sorted(), if (event) rule else "NONE",
                p.endDay.takeIf { event && at == null && it != null && day != null && it > day }, p.until.takeIf { rule != "NONE" }, p.skip)
            return i.copy(kind = kind, day = day, at = at, amount = if (at == null) 0.0 else minutes.coerceAtLeast(0).toDouble(), tag = if (event) "$hue" else rule, flag = !event && i.flag, extra = extra.json())
        }

        /** A new event made from words, with the length and the reminder from the settings where none was said. */
        fun defaults(i: LifeItem, minutes: Int, remind: Int): LifeItem {
            if (i.kind != LifeKind.EVENT) return i
            val p = of(i); val with = if (p.remind.isEmpty() && remind >= 0) i.copy(extra = p.copy(remind = listOf(remind)).json()) else i
            return if (with.at != null && with.amount <= 0) with.copy(amount = minutes.toDouble()) else with
        }

        /** The event itself behind one of its days: what an editor must change, not the copy. */
        fun original(i: LifeItem, items: List<LifeItem>): LifeItem = items.firstOrNull { it.id == i.id } ?: i

        /** How long before a plan its reminder comes. An all-day plan counts from nine in the morning, where "10 minutes before" means nothing: anything short is that morning itself. */
        fun lead(min: Int, allDay: Boolean): Int = if (allDay && min < 720) 0 else min

        fun remindName(min: Int, allDay: Boolean): String {
            if (!allDay) return remindName(min)
            val at = 9 * 60 - lead(min, true); val days = -Math.floorDiv(at, 1440)
            return (when (days) { 0 -> "On the day"; 1 -> "The day before"; else -> "$days days before" }) + ", " + LocalTime.ofSecondOfDay(Math.floorMod(at, 1440) * 60L)
        }

        fun remindName(min: Int): String = when { min <= 0 -> "At the time"; min % 1440 == 0 -> "${min / 1440} day${if (min == 1440) "" else "s"} before"; min % 60 == 0 -> "${min / 60} hour${if (min == 60) "" else "s"} before"; else -> "$min minutes before" }
    }
}
