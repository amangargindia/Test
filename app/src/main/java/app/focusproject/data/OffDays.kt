package app.focusproject.data

import org.json.JSONObject
import java.time.LocalDate

/**
 * Days marked off, each with a reason. An off day neither counts as a focus day nor breaks a streak.
 * Kept in a setting (`offDays`, JSON of date to reason), so it travels with the settings backup.
 */
object OffDays {
    val REASONS = listOf("Sick", "Travel", "Holiday", "Festival", "Exam day", "Family", "Rest", "Other")

    fun load(prefs: Prefs): Map<LocalDate, String> = runCatching {
        val o = JSONObject(prefs.offDays.ifBlank { "{}" })
        // One date that cannot be read must not take the others with it.
        o.keys().asSequence().mapNotNull { k -> runCatching { LocalDate.parse(k) to o.getString(k) }.getOrNull() }.toMap()
    }.getOrDefault(emptyMap()).toSortedMap()

    private fun save(prefs: Prefs, m: Map<LocalDate, String>) {
        prefs.offDays = JSONObject().apply { m.forEach { (d, r) -> put(d.toString(), r) } }.toString()
    }

    fun set(prefs: Prefs, day: LocalDate, reason: String) = save(prefs, load(prefs) + (day to reason.trim().ifBlank { "Other" }))
    fun remove(prefs: Prefs, day: LocalDate) = save(prefs, load(prefs) - day)
}
