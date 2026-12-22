package app.rusreader.core

import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Days as "2026-12-22" and moments as "2026-12-22T10:00:00.000Z", the way every Rus Reader document writes them. */
object Days {
    private val iso = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)
    private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val day = Regex("""\d{4}-\d{2}-\d{2}""")

    fun iso(ms: Long): String = iso.format(Instant.ofEpochMilli(ms))
    fun ms(s: String?): Long? {
        if (s.isNullOrBlank()) return null
        return runCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDate.parse(s.take(10)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()
    }
    fun isDay(s: String?) = s != null && day.matches(s)
    fun date(s: String): LocalDate? = runCatching { LocalDate.parse(s.take(10)) }.getOrNull()
    fun add(day: String, n: Int): String = date(day)?.plusDays(n.toLong())?.toString() ?: day
    fun between(a: String, b: String): Int? { val x = date(a) ?: return null; val y = date(b) ?: return null; return (y.toEpochDay() - x.toEpochDay()).toInt() }

    /** "12 Dec", with the year when it is not [today]'s. */
    fun short(s: String?, today: String = LocalDate.now().toString()): String {
        val d = date(s ?: return "") ?: return ""
        return "${d.dayOfMonth} ${months[d.monthValue - 1]}" + if (today.take(4) != s.take(4)) " ${d.year}" else ""
    }
    /** "today", "tomorrow", "in 5 days", "2 days ago". */
    fun relative(s: String?, today: String): String {
        val n = between(today, s ?: return "") ?: return ""
        return when { n == 0 -> "today"; n == 1 -> "tomorrow"; n == -1 -> "yesterday"; n > 0 -> if (n < 45) "in $n days" else "on ${short(s, today)}"; else -> if (n > -45) "${-n} days ago" else short(s, today) }
    }
    fun month(m: String): String = months.getOrNull((m.drop(5).take(2).toIntOrNull() ?: 0) - 1)?.let { "$it ${m.take(4)}" } ?: m
}
