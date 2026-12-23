package app.focusproject.life

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import java.text.DecimalFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** Plain functions over the Life rows: balances, budgets, streaks, birthdays. Nothing here touches the database. */
object LifeLogic {
    /** (type, parent category, subcategories) */
    val defaultCategories: List<Triple<String, String, List<String>>> = listOf(
        Triple(Tx.EXPENSE, "Food and drink", listOf("Groceries", "Restaurants", "Coffee and snacks")),
        Triple(Tx.EXPENSE, "Transport", listOf("Fuel", "Taxi", "Public transport")),
        Triple(Tx.EXPENSE, "Bills and utilities", listOf("Rent", "Electricity", "Internet", "Phone")),
        Triple(Tx.EXPENSE, "Shopping", listOf("Clothes", "Electronics", "Household")),
        Triple(Tx.EXPENSE, "Health", listOf("Doctor", "Medicine", "Fitness")),
        Triple(Tx.EXPENSE, "Education", listOf("Books", "Courses", "Fees")),
        Triple(Tx.EXPENSE, "Entertainment", listOf("Movies", "Games", "Subscriptions")),
        Triple(Tx.EXPENSE, "Travel", listOf("Tickets", "Stay")),
        Triple(Tx.EXPENSE, "Gifts and donations", emptyList()),
        Triple(Tx.EXPENSE, "Family", emptyList()),
        Triple(Tx.EXPENSE, "Other expense", emptyList()),
        Triple(Tx.INCOME, "Salary", emptyList()),
        Triple(Tx.INCOME, "Business", emptyList()),
        Triple(Tx.INCOME, "Gifts received", emptyList()),
        Triple(Tx.INCOME, "Interest", emptyList()),
        Triple(Tx.INCOME, "Other income", emptyList()),
    )

    val trackerTypes = listOf("COUNT", "AMOUNT", "YESNO", "SCALE", "DURATION", "TIME")

    /** Set from the settings when the app starts and when they change: the first day of a week, and what stands before an amount. Screens that show them follow by themselves. */
    var firstDay: DayOfWeek by mutableStateOf(DayOfWeek.MONDAY)
    var sign: String by mutableStateOf("")
    /** Set with [sign]: rupees are grouped in lakhs and crores ("1,20,000"). */
    var lakhs: Boolean by mutableStateOf(false)

    /** The week [d] is in starts on this day. */
    fun weekStart(d: LocalDate): LocalDate = d.with(java.time.temporal.TemporalAdjusters.previousOrSame(firstDay))
    val moodWords = listOf("", "Awful", "Low", "Okay", "Good", "Great")

    fun today(): Long = LocalDate.now().toEpochDay()
    fun date(day: Long): LocalDate = LocalDate.ofEpochDay(day)
    /** The day a point in time falls on, here. */
    fun dayOf(ms: Long): Long = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()
    fun startOf(day: Long): Long = date(day).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    fun minutes(m: Long): String = if (m >= 60) "${m / 60} h" + (if (m % 60 > 0) " ${m % 60} min" else "") else "$m min"

    private val moneyFmt = DecimalFormat("#,##0.##")
    fun money(v: Double): String {
        val s = moneyFmt.format(v)
        if (!lakhs || Math.abs(v) < 100_000) return s
        val whole = s.substringBefore('.').filter { it.isDigit() }; val rest = s.substringAfter('.', "")
        return (if (v < 0) "-" else "") + whole.dropLast(3).reversed().chunked(2).joinToString(",").reversed() + "," + whole.takeLast(3) + if (rest.isEmpty()) "" else ".$rest"
    }
    /** An amount of money with the user's own sign before it. [money] is the bare number. */
    fun cash(v: Double): String = if (v < 0) "-$sign${money(-v)}" else sign + money(v)

    /** "1,200", "1200.50", "Rs 450" and "450 rupees" all read as a number; null when there is none. */
    fun parseAmount(s: String): Double? {
        val m = Regex("""-?\d[\d,]*\.?\d*|-?\.\d+""").find(s.replace(" ", "")) ?: return null
        return m.value.replace(",", "").toDoubleOrNull()
    }

    fun dayLabel(day: Long?): String {
        if (day == null) return ""
        val d = date(day); val t = LocalDate.now()
        return when (d) {
            t -> "Today"; t.minusDays(1) -> "Yesterday"; t.plusDays(1) -> "Tomorrow"
            else -> "${d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())} ${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())}" + if (d.year != t.year) " ${d.year}" else ""
        }
    }

    /** The same in the middle of a sentence: "saved today", "since Mon 3 Mar". */
    fun dayWords(day: Long?): String = dayLabel(day).let { if (it == "Today" || it == "Yesterday" || it == "Tomorrow") it.lowercase() else it }

    // ------------------------------------------------------------ money

    fun balance(w: LifeItem, tx: List<MoneyTx>): Double {
        var b = w.amount
        for (t in tx) {
            if (t.walletId == w.id) b += when (t.kind) { Tx.INCOME -> t.amount; else -> -t.amount }
            if (t.kind == Tx.TRANSFER && t.toWalletId == w.id) b += t.amount
        }
        return b
    }

    /** Wallets that count toward the total (flag marks the hidden ones). */
    fun total(items: List<LifeItem>, tx: List<MoneyTx>): Double =
        items.filter { it.kind == LifeKind.WALLET && !it.flag }.sumOf { balance(it, tx) }

    fun childrenOf(cats: List<LifeItem>, id: String): Set<String> = cats.filter { it.ref == id }.map { it.id }.toSet() + id

    fun categoryPath(cats: Map<String, LifeItem>, id: String?): String {
        val c = id?.let { cats[it] } ?: return ""
        val p = c.ref?.let { cats[it] }
        return if (p != null) "${p.title} / ${c.title}" else c.title
    }

    fun period(kind: String, anchor: LocalDate): Pair<Long, Long> = when (kind) {
        "WEEK" -> weekStart(anchor).let { it.toEpochDay() to it.plusDays(6).toEpochDay() }
        "YEAR" -> anchor.withDayOfYear(1).let { it.toEpochDay() to it.plusYears(1).minusDays(1).toEpochDay() }
        else -> anchor.withDayOfMonth(1).let { it.toEpochDay() to it.plusMonths(1).minusDays(1).toEpochDay() }
    }

    fun spent(tx: List<MoneyTx>, categories: Set<String>?, from: Long, to: Long): Double =
        tx.filter { it.kind == Tx.EXPENSE && !it.excluded && it.day in from..to && (categories == null || it.categoryId in categories) }.sumOf { it.amount }

    fun income(tx: List<MoneyTx>, from: Long, to: Long): Double = tx.filter { it.kind == Tx.INCOME && !it.excluded && it.day in from..to }.sumOf { it.amount }

    /** The next due day after [from] for a repeating bill. */
    fun nextDue(bill: LifeItem): Long? {
        if (bill.kind == LifeKind.TASK) return bill.day?.let { LifePlan.next(bill.tag, it) }
        val d = bill.day?.let { date(it) } ?: return null
        fun months(n: Long) = d.plusMonths(n).let { x -> anchor(bill)?.let { x.withDayOfMonth(minOf(it, x.lengthOfMonth())) } ?: x }
        return when (bill.tag) {
            "WEEKLY" -> d.plusWeeks(1); "MONTHLY" -> months(1); "QUARTERLY" -> months(3); "YEARLY" -> months(12); "DAILY" -> d.plusDays(1); else -> null
        }?.toEpochDay()
    }

    /** The day of the month a payment belongs on when not every month has it (29 to 31), so the 31st is the 31st again after February. Kept in [LifeItem.at], which a payment does not use otherwise, except for the end of a trial (see [trial]). */
    private fun anchor(due: LifeItem): Int? = due.at?.takeIf { it in 29..31 }?.toInt() ?: due.day?.let { date(it).dayOfMonth }?.takeIf { it > 28 }
    /** [due] moved on to its next day, or null when it does not repeat. */
    fun moved(due: LifeItem): LifeItem? = nextDue(due)?.let { n -> due.copy(day = n, at = trial(due)?.takeIf { it >= today() }?.let { due.at } ?: anchor(due)?.toLong()) }
    /** The last day of a subscription's free trial. */
    fun trial(s: LifeItem): Long? = s.at?.takeIf { s.kind == LifeKind.SUBSCRIPTION && it > 31 }?.let { dayOf(it) }

    /** Bills still to pay and running subscriptions: everything with a next due day. */
    fun dues(items: List<LifeItem>): List<LifeItem> = items.filter { (it.kind == LifeKind.BILL && it.tag != "DONE") || (it.kind == LifeKind.SUBSCRIPTION && !it.flag) }

    fun isIncome(due: LifeItem) = due.kind == LifeKind.BILL && due.flag

    /** What a repeating payment costs a month, on average. */
    fun monthly(s: LifeItem): Double = when (s.tag) { "WEEKLY" -> s.amount * 52 / 12; "QUARTERLY" -> s.amount / 3; "YEARLY" -> s.amount / 12; else -> s.amount }

    /** Expenses in reports the user could have avoided or that were wasted. */
    fun avoidable(tx: List<MoneyTx>, from: Long, to: Long) = tx.filter { it.kind == Tx.EXPENSE && !it.excluded && it.avoidable && it.day in from..to }.sumOf { it.amount }
    fun wasted(tx: List<MoneyTx>, from: Long, to: Long) = tx.filter { it.kind == Tx.EXPENSE && !it.excluded && it.waste && it.day in from..to }.sumOf { it.amount }

    /** (category title, id, amount) of the main categories, biggest first. */
    fun byCategory(items: List<LifeItem>, tx: List<MoneyTx>, from: Long, to: Long): List<Triple<String, String?, Double>> {
        val cats = items.filter { it.kind == LifeKind.CATEGORY }.associateBy { it.id }
        return tx.filter { it.kind == Tx.EXPENSE && !it.excluded && it.day in from..to }.groupBy { t -> cats[t.categoryId]?.let { it.ref ?: it.id } }
            .map { (id, l) -> Triple(cats[id]?.title ?: "Uncategorised", id, l.sumOf { it.amount }) }.sortedByDescending { it.third }
    }

    /**
     * What is left to spend per day for the rest of the month inside the overall monthly budget, after the bills and
     * subscriptions still to come. Null without an overall budget.
     */
    fun safePerDay(items: List<LifeItem>, tx: List<MoneyTx>, today: Long = today()): Double? {
        val limit = items.firstOrNull { it.kind == LifeKind.BUDGET && it.ref == null && it.tag == "MONTH" }?.amount ?: return null
        val (from, to) = period("MONTH", date(today))
        val coming = dues(items).filter { !isIncome(it) && it.day != null && it.day in today..to }.sumOf { it.amount }
        return (limit - spent(tx, null, from, to) - coming) / (to - today + 1)
    }

    /** The category used before for a note like this one: the same words first, then the most words in common. */
    fun guessCategory(note: String, kind: String, tx: List<MoneyTx>): String? {
        val words = wordsOf(note).ifEmpty { return null }
        return paidFor(tx).guess(words, kind)
    }

    /** Reads the notes of [tx] ahead of time, away from the screen; [guessCategory] is asked for every letter that is typed. */
    fun readNotes(tx: List<MoneyTx>) { paidFor(tx) }

    // A list of transactions is replaced, never changed, so what was read from one holds for as long as it is the same list.
    @Volatile private var paid: Pair<java.lang.ref.WeakReference<List<MoneyTx>>, PaidFor>? = null
    private fun paidFor(tx: List<MoneyTx>): PaidFor = paid?.takeIf { it.first.get() === tx }?.second ?: PaidFor(tx).also { paid = java.lang.ref.WeakReference(tx) to it }

    /** Which words were written under which category. A typed letter then looks up its own words instead of reading every note again. */
    private class PaidFor(tx: List<MoneyTx>) {
        private class Seen(val at: Int, val category: String, val words: Set<String>, val times: Int)
        private val byWord = HashMap<String, ArrayList<Seen>>()
        init {
            var at = 0
            tx.filter { it.categoryId != null && it.note.isNotBlank() }.groupingBy { Triple(it.kind, it.categoryId!!, it.note) }.eachCount().forEach { (k, times) ->
                val seen = Seen(at++, k.second, wordsOf(k.third), times); seen.words.forEach { byWord.getOrPut(k.first + " " + it) { ArrayList(2) }.add(seen) }
            }
        }
        fun guess(words: Set<String>, kind: String): String? = words.flatMap { byWord["$kind $it"].orEmpty() }.distinct().sortedBy { it.at }.groupingBy { it.category }
            .fold(0.0) { sum, s -> sum + s.times * if (s.words == words) 3.0 else s.words.count { it in words }.toDouble() / maxOf(s.words.size, words.size) }.maxByOrNull { it.value }?.key
    }
    private val BETWEEN_WORDS = Regex("[^\\p{L}\\p{N}]+")
    private val SMALL_WORDS = setOf("the", "and", "for", "with", "from")
    private fun wordsOf(s: String): Set<String> = s.lowercase().split(BETWEEN_WORDS).filterTo(LinkedHashSet()) { it.length > 2 && it !in SMALL_WORDS }

    /** What is still open on a debt after its repayments. */
    fun debtOpen(d: LifeItem, tx: List<MoneyTx>): Double = d.amount - tx.filter { it.debtId == d.id }.sumOf { it.amount }

    // ------------------------------------------------------------ people

    /**
     * Birthday of a person: "yyyy-MM-dd", "dd-MM-yyyy" (with year), "--MM-dd" or "dd-MM". Returns month and day, and the
     * year when known. Written the other way round ("05-28") it is still understood; a day that does not exist is no birthday.
     */
    fun birthday(p: LifeItem): Triple<Int, Int, Int?>? {
        val s = p.extra.trim(); if (s.isEmpty()) return null
        fun real(m: Int, d: Int) = m in 1..12 && d in 1..java.time.Month.of(m).maxLength()
        fun day(m: String, d: String, y: String?): Triple<Int, Int, Int?>? { val a = m.toInt(); val b = d.toInt(); val year = y?.toInt()?.takeIf { it > 0 }; return if (real(a, b)) Triple(a, b, year) else if (real(b, a)) Triple(b, a, year) else null }
        WITH_YEAR.find(s)?.let { return day(it.groupValues[2], it.groupValues[3], it.groupValues[1]) }
        YEAR_LAST.find(s)?.let { return day(it.groupValues[2], it.groupValues[1], it.groupValues[3]) }
        NO_YEAR.find(s)?.let { return day(it.groupValues[2], it.groupValues[1], null) }
        FROM_CONTACTS.find(s)?.let { return day(it.groupValues[1], it.groupValues[2], null) }
        return null
    }
    private val WITH_YEAR = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})$"""); private val YEAR_LAST = Regex("""^(\d{1,2})[-/.](\d{1,2})[-/.](\d{4})$""")
    private val NO_YEAR = Regex("""^(\d{1,2})[-/.](\d{1,2})$"""); private val FROM_CONTACTS = Regex("""^--(\d{2})-(\d{2})$""")

    /** The next date this birthday falls on, and the age then when the year is known. */
    fun nextBirthday(p: LifeItem, from: LocalDate = LocalDate.now()): Pair<LocalDate, Int?>? {
        val (m, d, y) = birthday(p) ?: return null
        fun on(year: Int): LocalDate = if (m == 2 && d == 29 && !java.time.Year.isLeap(year.toLong())) LocalDate.of(year, 2, 28) else LocalDate.of(year, m, d)
        var date = on(from.year)
        if (date.isBefore(from)) date = on(from.year + 1)
        return date to y?.let { date.year - it }
    }

    /** Entries that mention a person: "@Name" or the name itself, whole word, ignoring case. */
    fun mentions(entries: List<LifeItem>, p: LifeItem, people: List<LifeItem> = listOf(p)): List<LifeItem> = LifePeople.names(people).let { names -> entries.filter { it.kind == LifeKind.JOURNAL && p.id in names.inEntry(it) } }

    // ------------------------------------------------------------ habits to break

    fun runDays(h: LifeItem, today: Long = today()): Long = ((h.day ?: today) .let { today - it }).coerceAtLeast(0)

    fun best(h: LifeItem, today: Long = today()): Long = maxOf(h.amount.toLong(), if (h.tag == "ACTIVE") runDays(h, today) else 0)

    val milestones = listOf(1L, 3, 7, 14, 21, 30, 60, 90, 180, 365, 730, 1000)

    /** The next number of clean days worth marking, and the last one reached. */
    fun nextMilestone(days: Long): Long = milestones.firstOrNull { it > days } ?: ((days / 365 + 1) * 365)
    fun lastMilestone(days: Long): Long = milestones.lastOrNull { it <= days } ?: 0

    // ------------------------------------------------------------ trackers

    /** Minutes of a time log: a finished one's length, or the time so far of one still running. */
    fun timeMinutes(log: LifeItem, now: Long = System.currentTimeMillis()): Double = if (log.flag && log.at != null) ((now - log.at) / 60_000.0).coerceAtLeast(0.0) else log.amount

    /** The time tracker running now, if any. */
    fun runningTime(items: List<LifeItem>): LifeItem? = items.firstOrNull { it.kind == LifeKind.TRACK && it.flag && it.at != null }

    /** What a tracker has on a day: the sum, or the last value for a scale or a yes/no. */
    fun trackerDay(t: LifeItem, logs: List<LifeItem>, day: Long, now: Long = System.currentTimeMillis()): Double? {
        val l = logs.filter { it.ref == t.id && it.day == day }.ifEmpty { return null }
        return if (t.tag == "SCALE" || t.tag == "YESNO") l.maxBy { it.createdAt }.amount else l.sumOf { if (t.tag == "TIME") timeMinutes(it, now) else it.amount }
    }

    /** Whether a day counts for a tracker: its goal was reached, or without a goal, something was logged. */
    fun trackerMet(t: LifeItem, v: Double?): Boolean = v != null && if (t.amount > 0 && t.tag != "SCALE" && t.tag != "YESNO") v >= t.amount else v > 0

    /** How many days in a row up to today a tracker was met. A day that is not over yet does not break the run. */
    fun trackerStreak(t: LifeItem, byDay: Map<Long, Double>, today: Long = today()): Int { var d = if (trackerMet(t, byDay[today])) today else today - 1; var n = 0; while (trackerMet(t, byDay[d])) { n++; d-- }; return n }

    /** What a tracker has on every day it was logged, worked out in one go. */
    fun trackerDays(t: LifeItem, logs: List<LifeItem>, now: Long = System.currentTimeMillis()): Map<Long, Double> = logs.filter { it.day != null && it.ref == t.id }.groupBy { it.day!! }
        .mapValues { (_, l) -> if (t.tag == "SCALE" || t.tag == "YESNO") l.maxBy { it.createdAt }.amount else l.sumOf { if (t.tag == "TIME") timeMinutes(it, now) else it.amount } }

    fun trackerValue(tracker: LifeItem, v: Double): String = when (tracker.tag) {
        "YESNO" -> if (v > 0) "Yes" else "No"
        "DURATION", "TIME" -> minutes(Math.round(v))
        "SCALE" -> "${v.toInt()}/10"
        else -> money(v) + tracker.extra.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
    }

    fun round2(v: Double): Double = Math.round(v * 100) / 100.0

    fun csvEscape(s: String): String = if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
}


/** What a day holds across every module, for the day page, the reminders and the assistant. */
object LifeDay {
    data class Summary(
        val day: Long, val journal: LifeItem?, val tx: List<MoneyTx>, val spent: Double, val earned: Double,
        val tasks: List<LifeItem>, val tracks: List<LifeItem>, val slips: List<LifeItem>, val bills: List<LifeItem>, val birthdays: List<LifeItem>,
        val onThisDay: List<LifeItem>,
    )

    fun build(all: List<LifeItem>, tx: List<MoneyTx>, day: Long): Summary = days(all, tx, day, day).first()

    /** The days from [from] to [to]. Everything is sorted into its day once, so a year costs little more than a day. */
    fun days(all: List<LifeItem>, tx: List<MoneyTx>, from: Long, to: Long): List<Summary> {
        val dated = HashMap<Long, ArrayList<LifeItem>>(); val entries = HashMap<Int, ArrayList<LifeItem>>(); val births = HashMap<Int, ArrayList<LifeItem>>(); val paid = HashMap<Long, ArrayList<MoneyTx>>()
        fun key(m: Int, d: Int) = m * 100 + d
        all.forEach { i ->
            if (i.kind == LifeKind.JOURNAL && i.day != null) LifeLogic.date(i.day).let { entries.getOrPut(key(it.monthValue, it.dayOfMonth)) { ArrayList() } += i }
            else if (i.kind == LifeKind.PERSON) LifeLogic.birthday(i)?.let { (m, d, _) -> births.getOrPut(key(m, d)) { ArrayList() } += i }
        }
        LifePlan.expand(all, from, to).forEach { i -> val d = i.day; if (d != null && d in from..to) dated.getOrPut(d) { ArrayList() } += i }
        tx.forEach { if (it.day in from..to) paid.getOrPut(it.day) { ArrayList() } += it }
        return (from..to).map { day ->
            val d = LifeLogic.date(day); val here: List<LifeItem> = dated[day].orEmpty(); val t: List<MoneyTx> = paid[day].orEmpty(); val same = key(d.monthValue, d.dayOfMonth)
            // Born on 29 February: the 28th in a year without one.
            val leap = if (d.monthValue == 2 && d.dayOfMonth == 28 && !d.isLeapYear) births[key(2, 29)].orEmpty() else emptyList()
            Summary(day, here.firstOrNull { it.kind == LifeKind.JOURNAL }, t,
                t.sumOf { if (it.kind == Tx.EXPENSE && !it.excluded) it.amount else 0.0 }, t.sumOf { if (it.kind == Tx.INCOME && !it.excluded) it.amount else 0.0 },
                here.filter { it.kind == LifeKind.TASK || it.kind == LifeKind.EVENT }.sortedBy { it.at ?: 0L },
                here.filter { it.kind == LifeKind.TRACK }, here.filter { it.kind == LifeKind.SLIP }, LifeLogic.dues(here), births[same].orEmpty() + leap,
                entries[same].orEmpty().filter { it.day!! < day }.sortedByDescending { it.day })
        }
    }

    /** One line of facts about the day, to drop into a journal entry. */
    fun line(s: Summary, focusMinutes: Long = 0): String = listOfNotNull(
        if (s.spent > 0) "Spent ${LifeLogic.money(s.spent)}" else null,
        if (s.earned > 0) "Earned ${LifeLogic.money(s.earned)}" else null,
        s.tasks.count { it.flag }.takeIf { it > 0 }?.let { "$it task${if (it == 1) "" else "s"} done" },
        if (focusMinutes > 0) "Focused ${focusMinutes / 60} h ${focusMinutes % 60} min" else null,
        if (s.slips.isNotEmpty()) "${s.slips.size} slip${if (s.slips.size == 1) "" else "s"}" else null,
    ).joinToString(". ").let { if (it.isBlank()) "" else "$it." }

    /** Hashtags written in a journal entry, lower case, without the #. */
    fun tags(text: String): List<String> = Regex("(?<![\\p{L}\\p{N}&])#([\\p{L}][\\p{L}\\p{N}_-]*)").findAll(text).map { it.groupValues[1].lowercase() }.distinct().toList()

    fun words(text: String): Int = LifeText.plain(text).split(Regex("\\s+")).count { it.isNotBlank() }

    /** Consecutive days with an entry, counting back from today (or yesterday if today is still empty). */
    fun writingStreak(items: List<LifeItem>, today: Long = LifeLogic.today()): Int {
        val days = items.filter { it.kind == LifeKind.JOURNAL }.mapNotNull { it.day }.toSet()
        var d = if (today in days) today else today - 1
        var n = 0
        while (d in days) { n++; d-- }
        return n
    }
}

/** What the reminders should say. Pure, so it can be tested. */
object LifeReminders {
    /** How many days before a document runs out the morning message names it. */
    private val RUNS_OUT = setOf(60L, 30L, 7L, 1L, 0L)

    fun compose(all: List<LifeItem>, today: Long, evening: Boolean, tx: List<MoneyTx> = emptyList()): List<String> {
        val items = LifePlan.expand(all, today, today + 1)
        val out = mutableListOf<String>()
        if (!evening) {
            LifeLogic.dues(items).filter { it.day != null && it.day!! <= today + 1 }.sortedBy { it.day }.forEach {
                out += (if (LifeLogic.isIncome(it)) "Income due " else if (it.kind == LifeKind.SUBSCRIPTION) "Subscription renews " else "Bill due ") + (if (it.day!! < today) "(late) " else if (it.day == today) "today: " else "tomorrow: ") + "${it.title} ${LifeLogic.money(it.amount)}"
            }
            items.filter { it.kind == LifeKind.PERSON }.forEach { p -> LifeLogic.nextBirthday(p, LifeLogic.date(today))?.let { (d, age) ->
                val delta = d.toEpochDay() - today
                if (delta in 0..1) out += "Birthday ${if (delta == 0L) "today" else "tomorrow"}: ${p.title}" + (age?.let { " (turns $it)" } ?: "")
            } }
            items.filter { it.kind == LifeKind.EVENT && it.day == today }.sortedBy { it.at ?: 0 }.take(5).forEach { out += (it.at?.let { a -> TimeBlocks.at(a) + "  " } ?: "Today: ") + LifeText.plain(it.title) }
            items.filter { it.kind == LifeKind.TASK && !it.flag && it.day == today }.take(5).forEach { out += "Task: ${LifeText.plain(it.title)}" }
            items.filter { it.kind == LifeKind.SUBSCRIPTION && !it.flag && LifeLogic.trial(it) != null }.forEach { x -> (LifeLogic.trial(x)!! - today).let { d -> if (d in 0..2) out += "Free trial ends ${if (d == 0L) "today" else "in $d day${if (d == 1L) "" else "s"}"}: ${x.title}" } }
            items.filter { it.kind == LifeKind.DOC && it.day != null }.forEach { x -> val d = x.day!! - today; if (d in RUNS_OUT) out += "${x.title} runs out " + if (d == 0L) "today" else "in $d day${if (d == 1L) "" else "s"}" }
            LifePeople.overdue(items, tx, today).take(3).forEach { (p, d) -> out += "Get in touch with ${p.title}: $d days since the last time" }
        } else {
            if (items.none { it.kind == LifeKind.JOURNAL && it.day == today }) out += "No journal entry yet today."
            val missing = items.filter { t -> t.kind == LifeKind.TRACKER && items.none { it.kind == LifeKind.TRACK && it.ref == t.id && it.day == today } }
            if (missing.isNotEmpty()) out += "Not logged: " + missing.joinToString { it.title }
            items.filter { it.kind == LifeKind.BADHABIT && it.tag == "ACTIVE" }.forEach { out += "War on ${it.title}: ${LifeLogic.runDays(it, today)} clean days. Still going?" }
            LifeLogic.runningTime(items)?.let { out += "The time tracker is still running: ${it.title}" }
        }
        return out
    }
}
