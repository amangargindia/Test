package app.focusproject.life

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Month
import java.time.temporal.TemporalAdjusters

/**
 * Reads a plan written in plain words, on the phone: "Lunch with @Asha at Blue Tokai next Friday 1 to 2:30 pm, remind me
 * an hour before". Everything it understood is taken out of the title and given back as a value; the rest is the title.
 */
object LifeWhen {
    data class Plan(
        val title: String, val day: Long? = null, val time: LocalTime? = null, val minutes: Int? = null, val rule: String? = null,
        val place: String = "", val remind: Int? = null, val endDay: Long? = null, val until: Long? = null, val spans: List<IntRange> = emptyList(),
        /** The day was written; false when it only follows from the time. */
        val saidDay: Boolean = false,
    ) { val any get() = day != null || time != null || rule != null || minutes != null || place.isNotEmpty() || remind != null }

    private const val B = "(?<![\\p{L}\\p{N}@#])"      // a word starts here
    private const val E = "(?![\\p{L}\\p{N}])"           // and ends here
    private val dayNames = mapOf("monday" to 1, "mon" to 1, "tuesday" to 2, "tues" to 2, "tue" to 2, "wednesday" to 3, "wed" to 3, "thursday" to 4, "thurs" to 4, "thur" to 4, "thu" to 4, "friday" to 5, "fri" to 5, "saturday" to 6, "sat" to 6, "sunday" to 7, "sun" to 7)
    private val DAY = dayNames.keys.sortedByDescending { it.length }.joinToString("|")
    private val monthNames = Month.entries.flatMap { m -> val n = m.name.lowercase(); listOf(n to m.value, n.take(3) to m.value) }.toMap() + ("sept" to 9)
    private val MON = monthNames.keys.sortedByDescending { it.length }.joinToString("|")
    private val numbers = mapOf("a" to 1, "an" to 1, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "couple of" to 2, "a couple of" to 2, "few" to 3, "a few" to 3)
    private val NUM = "\\d+(?:\\.\\d+)?|" + numbers.keys.sortedByDescending { it.length }.joinToString("|")
    private const val CLOCK = "\\d{1,2}(?:[:.]\\d{2})?(?:\\s*(?:am|pm|a\\.m\\.|p\\.m\\.))?|noon|midnight"
    private const val HARD = "\\d{1,2}(?:[:.]\\d{2})?\\s*(?:am|pm|a\\.m\\.|p\\.m\\.)|\\d{1,2}:\\d{2}|noon|midnight"
    private fun re(s: String) = Patterns.anyCase(s)

    /** A number in a plan. More than a hundred years of days is a slip of the thumb. */
    private fun num(s: String): Double = s.trim().lowercase().let { numbers[it]?.toDouble() ?: it.toDoubleOrNull() ?: 1.0 }.coerceIn(0.0, 36_500.0)
    private fun mins(n: Double, unit: String): Int = (n * when (unit.lowercase().first()) { 'h' -> 60; 'd' -> 1440; 'w' -> 10080; else -> 1 }).toInt()

    private data class Clock(val h: Int, val m: Int, val half: Char?) // half: a or p when it was said
    private fun clock(s: String): Clock? {
        val t = s.trim().lowercase().replace(".m.", "m").replace(" ", "")
        if (t == "noon") return Clock(12, 0, 'p'); if (t == "midnight") return Clock(0, 0, 'a')
        val half = if (t.endsWith("pm")) 'p' else if (t.endsWith("am")) 'a' else null
        val (h, m) = t.removeSuffix("pm").removeSuffix("am").replace('.', ':').split(':').let { (it[0].toIntOrNull() ?: return null) to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
        if (h > 23 || m > 59 || (half != null && h !in 1..12)) return null
        return Clock(h, m, half)
    }
    /** "at 6" is six in the evening and "at 9" nine in the morning, as people mean it. "18:30" and "6 am" are what they say. */
    private fun time(c: Clock, soft: Boolean = true): LocalTime = LocalTime.of(when (c.half) { 'p' -> if (c.h == 12) 12 else c.h + 12; 'a' -> if (c.h == 12) 0 else c.h; else -> if (soft && c.h in 1..6) c.h + 12 else c.h }, c.m)

    /** Read at every letter while a title is typed, so it must never fail: what cannot be read stays plain words. */
    fun parse(text: String, today: LocalDate = LocalDate.now(), now: LocalTime = LocalTime.now()): Plan = try { read(text, today, now) } catch (e: RuntimeException) { Plan(text.trim()) }

    internal fun read(text: String, today: LocalDate, now: LocalTime): Plan {
        val spans = mutableListOf<IntRange>()
        // Names after @ and # and anything inside a link are never read as a date or a time.
        val chars = text.toCharArray()
        fun blank(r: IntRange) { for (i in r) if (i in chars.indices) chars[i] = '\u0000' }
        LifeText.link.findAll(text).forEach { blank(it.range) }
        Patterns.of("[@#]\\p{L}[\\p{L}\\p{N}_'-]*").findAll(text).forEach { blank(it.range) }
        fun find(r: Regex): MatchResult? = r.find(String(chars))
        fun use(m: MatchResult) { spans += m.range; blank(m.range) }

        var day: Long? = null; var time: LocalTime? = null; var minutes: Int? = null; var rule: String? = null
        var remind: Int? = null; var endDay: Long? = null; var until: Long? = null
        val t0 = today.toEpochDay()

        // ---- reminders ----
        find(re("$B(?:,?\\s*(?:and\\s+)?(?:remind me|alert me|alert|notify me|with (?:a )?(?:reminder|alert)|reminder)\\s+)($NUM)?\\s*(half an hour|minutes?|mins?|min|m|hours?|hrs?|hr|h|days?|weeks?)\\s+(?:before|earlier|in advance)$E"))?.let { m ->
            remind = if (m.groupValues[2].startsWith("half", true)) 30 else mins(if (m.groupValues[1].isBlank()) 1.0 else num(m.groupValues[1]), m.groupValues[2]); use(m)
        }

        // ---- repeats ----
        fun daysOf(s: String) = re("$B($DAY)s?$E").findAll(s).map { dayNames.getValue(it.groupValues[1].lowercase()) }.distinct().sorted().toList()
        find(re("$B(?:every|each)\\s+((?:$DAY)s?(?:\\s*(?:,|and|&)\\s*(?:and\\s+)?(?:$DAY)s?)*)$E"))?.let { m ->
            val d = daysOf(m.groupValues[1]); rule = if (d.size == 1) "WEEKLY" else "DAYS:" + d.joinToString("")
            day = (0L..6L).first { today.plusDays(it).dayOfWeek.value in d }.let { t0 + it }; use(m)
        } ?: find(re("$B(?:every\\s+(?:other|second|two)\\s+weeks?|every\\s+2\\s+weeks|fortnightly|biweekly)$E"))?.let { rule = "BIWEEKLY"; use(it) }
            ?: find(re("$B(?:every\\s+weekday|on weekdays|weekdays|every\\s+working\\s+day)$E"))?.let { rule = "WEEKDAYS"; use(it) }
            ?: find(re("$B(?:every\\s*day|daily|each\\s+day)$E"))?.let { rule = "DAILY"; use(it) }
            ?: find(re("$B(?:every\\s+week|weekly|each\\s+week)$E"))?.let { rule = "WEEKLY"; use(it) }
            ?: find(re("$B(?:every\\s+month|monthly|each\\s+month)$E"))?.let { rule = "MONTHLY"; use(it) }
            ?: find(re("$B(?:every\\s+year|yearly|annually|each\\s+year)$E"))?.let { rule = "YEARLY"; use(it) }
        if (rule == null) find(re("$B(?:every|each)\\s+(morning|afternoon|evening|night)$E"))?.let { rule = "DAILY"; time = partOfDay(it.groupValues[1]); use(it) }

        // ---- dates ----
        fun of(d: Int, mo: Int, y: Int?): LocalDate? = runCatching { LocalDate.of(y?.let { if (it < 100) 2000 + it else it } ?: today.year, mo, d) }.getOrNull()?.let { if (y == null && it.isBefore(today.minusDays(60))) it.plusYears(1) else it }
        fun dated(prefix: String, set: (LocalDate) -> Unit): Boolean {
            find(re("$B$prefix(\\d{4})-(\\d{2})-(\\d{2})$E"))?.let { m -> of(m.groupValues[3].toInt(), m.groupValues[2].toInt(), m.groupValues[1].toInt())?.let { set(it); use(m); return true } }
            find(re("$B$prefix(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?($MON)$E(?:,?\\s+(\\d{4})$E)?"))?.let { m -> of(m.groupValues[1].toInt(), monthNames.getValue(m.groupValues[2].lowercase()), m.groupValues[3].toIntOrNull())?.let { set(it); use(m); return true } }
            find(re("$B$prefix($MON)\\s+(\\d{1,2})(?:st|nd|rd|th)?(?![:.\\d])$E(?:,?\\s+(\\d{4})$E)?"))?.let { m -> of(m.groupValues[2].toInt(), monthNames.getValue(m.groupValues[1].lowercase()), m.groupValues[3].toIntOrNull())?.let { set(it); use(m); return true } }
            find(re("$B$prefix(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?$E"))?.let { m -> of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toIntOrNull())?.let { set(it); use(m); return true } }
            return false
        }
        // "24 to 27 December", "24 dec to 2 jan"
        find(re("$B(?:from\\s+|on\\s+)?(\\d{1,2})(?:st|nd|rd|th)?(?:\\s+($MON))?\\s*(?:to|till|until|-|\u2013)\\s*(\\d{1,2})(?:st|nd|rd|th)?\\s+($MON)$E(?:\\s+(\\d{4})$E)?"))?.let { m ->
            val b = of(m.groupValues[3].toInt(), monthNames.getValue(m.groupValues[4].lowercase()), m.groupValues[5].toIntOrNull())
            val a = b?.let { e -> of(m.groupValues[1].toInt(), m.groupValues[2].lowercase().let { if (it.isBlank()) e.monthValue else monthNames.getValue(it) }, e.year)?.let { s -> if (s > e) s.minusYears(1) else s } }
            if (a != null && b != null && a <= b) { day = a.toEpochDay(); if (b > a) endDay = b.toEpochDay(); use(m) }
        }
        if (rule != null) dated("(?:until|till)\\s+") { until = it.toEpochDay() }
        fun nextDay(name: String): Long = today.with(TemporalAdjusters.next(DayOfWeek.of(dayNames.getValue(name.lowercase())))).toEpochDay()
        if (day == null) {
            val on = "(?:on\\s+|by\\s+|due\\s+(?:on\\s+)?)?(?:(?:$DAY),?\\s+)?(?:the\\s+)?"
            if (!dated(on) { day = it.toEpochDay() }) {
                find(re("$B(?:the\\s+)?day after tomorrow$E"))?.let { day = t0 + 2; use(it) }
                    ?: find(re("$B(?:the\\s+)?day before yesterday$E"))?.let { day = t0 - 2; use(it) }
                    ?: find(re("$B(?:by\\s+|due\\s+)?(?:tomorrow|tmrw|tmr|tomorow|tommorow)$E"))?.let { day = t0 + 1; use(it) }
                    ?: find(re("$B(?:by\\s+|due\\s+)?today$E"))?.let { day = t0; use(it) }
                    ?: find(re("$B(?:tonight|this evening)$E"))?.let { day = t0; time = LocalTime.of(20, 0); use(it) }
                    ?: find(re("$B(?:yesterday)$E"))?.let { day = t0 - 1; use(it) }
                    ?: find(re("$B(?:on\\s+|by\\s+)?next\\s+($DAY)$E"))?.let { m -> val d = nextDay(m.groupValues[1]); val sunday = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).toEpochDay(); day = if (d <= sunday) d + 7 else d; use(m) }
                    ?: find(re("$B(?:on\\s+|by\\s+|this\\s+|coming\\s+|due\\s+(?:on\\s+)?)?($DAY)$E"))?.takeIf { m -> m.value.trim().length > 3 || m.value.trim().lowercase() !in setOf("sun", "sat", "mon", "wed") || m.value.trim()[0].isUpperCase() }?.let { m -> day = nextDay(m.groupValues[1]); use(m) }
                    ?: find(re("$B(?:this\\s+)?weekend$E"))?.let { day = nextDay("sat"); endDay = day!! + 1; use(it) }
                    ?: find(re("${B}next\\s+(week|month|year)$E"))?.let { m -> day = when (m.groupValues[1].lowercase()) { "week" -> today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)); "month" -> today.plusMonths(1).withDayOfMonth(1); else -> today.plusYears(1).withDayOfYear(1) }.toEpochDay(); use(m) }
                    ?: find(re("$B(?:in|after)\\s+($NUM)\\s+(days?|weeks?|months?|years?)$E"))?.let { m -> val n = num(m.groupValues[1]).toLong(); day = when (m.groupValues[2].lowercase().first()) { 'd' -> today.plusDays(n); 'w' -> today.plusWeeks(n); 'm' -> today.plusMonths(n); else -> today.plusYears(n) }.toEpochDay(); use(m) }
                    ?: find(re("$B(?:in|after)\\s+($NUM)\\s*(minutes?|mins?|min|hours?|hrs?|hr)$E"))?.let { m -> val at = LocalDateTime.of(today, now).plusMinutes(mins(num(m.groupValues[1]), m.groupValues[2]).toLong()); day = at.toLocalDate().toEpochDay(); time = at.toLocalTime().withSecond(0).withNano(0); use(m) }
                    ?: find(re("$B(?:on\\s+)?the\\s+(\\d{1,2})(?:st|nd|rd|th)$E"))?.let { m -> val n = m.groupValues[1].toInt(); var d = today; if (n in 1..31) { repeat(400) { if (d.dayOfMonth == n && !d.isBefore(today)) { if (day == null) day = d.toEpochDay() } else d = d.plusDays(1) }; use(m) } }
            }
        }

        if (day != null && endDay == null) find(re("${B}for\\s+($NUM)\\s+(days|nights)$E"))?.let { m -> val n = num(m.groupValues[1]).toLong() + (if (m.groupValues[2].startsWith("n", true)) 1 else 0); if (n > 1) endDay = day!! + n - 1; use(m) }

        // ---- times ----
        find(re("$B(?:for\\s+)(half an hour|half hour|an hour and a half|($NUM)\\s*(hours?|hrs?|hr|h|minutes?|mins?|min|m)(?:\\s*(?:and\\s+)?(\\d{1,2}|a half)\\s*(?:minutes?|mins?|min|m)?)?)$E"))?.let { m ->
            minutes = when { m.groupValues[1].startsWith("half", true) -> 30; m.groupValues[1].endsWith("half", true) && m.groupValues[2].isBlank() -> 90
                else -> mins(num(m.groupValues[2]), m.groupValues[3]) + (m.groupValues[4].let { if (it.isBlank()) 0 else if (it.endsWith("half", true)) 30 else it.toInt() }) }
            use(m)
        }
        find(re("$B(?:from\\s+|between\\s+|at\\s+)?($CLOCK)\\s*(?:to|till|until|and|-|\u2013)\\s*($CLOCK)$E"))?.takeIf { m ->
            // "3 to 5" needs a word before it or an am/pm to be a time: "read 3 to 5 pages" is not one.
            re("^(?:from|between|at)").containsMatchIn(m.value.trim()) || re("am|pm|a\\.m|p\\.m|:|noon|midnight").containsMatchIn(m.value)
        }?.let { m ->
            var a = clock(m.groupValues[1]); val b = clock(m.groupValues[2])
            if (a != null && b != null) {
                if (a.half == null && b.half != null && ':' !in m.groupValues[1]) a = a.copy(half = if (b.half == 'p' && a.h > b.h % 12 && a.h != 12) 'a' else b.half).takeIf { it.h in 1..12 } ?: a
                else if (a.half == null && b.half != null && a.h in 1..12) a = a.copy(half = if (b.half == 'p' && a.h > b.h % 12 && a.h != 12) 'a' else b.half)
                val s = time(a); var e = time(b); if (e <= s && b.half == null && e.hour < 12) e = e.plusHours(12)
                time = s; minutes = ((e.toSecondOfDay() - s.toSecondOfDay()) / 60).let { if (it <= 0) it + 1440 else it }; use(m)
            }
        }
        if (minutes == null || time == null) (find(re("(?<![\\p{L}\\p{N}])(?:at|@|by|around|from)\\s*($CLOCK)$E(?!\\s*(?:%|people|items|pages|km|kg))")) ?: find(re("$B($HARD)$E")))?.let { m ->
            clock(m.groupValues[1])?.let { c -> time = time(c, soft = ':' !in m.groupValues[1]); use(m) }
        }
        find(re("$B(?:in the\\s+|this\\s+|at\\s+)?(morning|afternoon|evening|night)$E"))?.takeIf { m -> day != null || rule != null || m.value.trim().contains(' ') }?.let { m ->
            // "at 7 in the evening" moves the seven; on its own a part of the day is a usual hour of it.
            val had = time; val part = m.groupValues[1].lowercase()
            time = if (had == null) partOfDay(part) else if (part != "morning" && had.hour in 1..11) had.plusHours(12) else if (part == "morning" && had.hour in 13..18) had.minusHours(12) else had
            use(m)
        }
        val said = day != null
        // A time that has already gone by today means tomorrow, unless "today" was said.
        if (time != null && day == null && rule == null) day = if (time!!.isBefore(now)) t0 + 1 else t0
        if (rule != null && day == null) day = if (time != null && time!!.isBefore(now)) t0 + 1 else t0
        if (rule == "WEEKDAYS") while (LocalDate.ofEpochDay(day!!).dayOfWeek.value > 5) day = day!! + 1

        // ---- place ----
        var place = ""
        Patterns.of("$B(?i:at|in)\\s+((?:the\\s+)?\\p{Lu}[\\p{L}\\p{N}'&.-]*(?:\\s+(?:of|the|and|de|\\p{Lu}[\\p{L}\\p{N}'&.-]*|\\d+))*)(?=\\s*(?:\u0000|,|$)|\\s+(?:with|for)\\b)").findAll(String(chars)).lastOrNull()?.let { m -> if ('\u0000' !in m.groupValues[1]) { place = m.groupValues[1].trim(' ', ',', '.'); use(m) } }

        val left = StringBuilder(); text.forEachIndexed { i, c -> if (spans.none { i in it }) left.append(c) else if (left.isNotEmpty() && left.last() != ' ') left.append(' ') }
        val title = left.toString().replace(Patterns.of("\\s+"), " ").replace(Patterns.of("\\s+([,.])"), "$1").replace(Patterns.of("[,;]\\s*(?=[,;])"), "").trim(' ', ',', ';', '-').replace(Patterns.anyCase("\\s+(?:on|at|from|by|in|due|for|,)$"), "").trim(' ', ',', '.')
        return Plan(title, day, time, minutes, rule, place, remind, endDay, until, spans.sortedBy { it.first }, said)
    }

    private fun partOfDay(s: String): LocalTime = LocalTime.of(when (s.lowercase()) { "morning" -> 9; "afternoon" -> 15; "evening" -> 19; else -> 21 }, 0)

    /** "Fri 25 Dec, 13:00 to 14:30, every week, Blue Tokai": what was understood, to show under the box. */
    fun say(p: Plan): String = listOfNotNull(
        p.day?.let { LifeLogic.dayLabel(it) + (p.endDay?.let { e -> " to " + LifeLogic.dayLabel(e) } ?: "") },
        p.time?.let { t -> "$t" + (p.minutes?.let { " to ${t.plusMinutes(it.toLong())}" } ?: "") } ?: p.minutes?.let { LifeLogic.minutes(it.toLong()) },
        p.rule?.let { LifePlan.ruleName(it).lowercase() + (p.until?.let { u -> " until " + LifeLogic.dayLabel(u) } ?: "") }, p.place.takeIf { it.isNotBlank() }, p.remind?.let { "reminder " + LifePlan.remindName(it, p.time == null && p.day != null).lowercase() },
    ).joinToString("  ·  ")
}
