package app.focusproject.life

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

    val trackerTypes = listOf("COUNT", "AMOUNT", "YESNO", "SCALE", "DURATION")
    val repeats = listOf("NONE", "DAILY", "WEEKLY", "MONTHLY", "YEARLY")
    /** How often a subscription renews. */
    val subRepeats = listOf("WEEKLY" to "Weekly", "MONTHLY" to "Monthly", "QUARTERLY" to "Every 3 months", "HALFYEARLY" to "Every 6 months", "YEARLY" to "Yearly")
    val moodWords = listOf("", "Awful", "Low", "Okay", "Good", "Great")

    fun today(): Long = LocalDate.now().toEpochDay()
    fun date(day: Long): LocalDate = LocalDate.ofEpochDay(day)

    private val moneyFmt = DecimalFormat("#,##0.##")
    fun money(v: Double): String = moneyFmt.format(v).replace('-', '\u2212')

    /** "1,200", "1200.50", "Rs 450" and "450 rupees" all read as a number; null when there is none. */
    fun parseAmount(s: String): Double? {
        val m = Regex("""-?\d[\d,]*\.?\d*|-?\.\d+""").find(s.replace(" ", "").replace('\u2212', '-')) ?: return null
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
        "WEEK" -> anchor.with(DayOfWeek.MONDAY).let { it.toEpochDay() to it.plusDays(6).toEpochDay() }
        "YEAR" -> anchor.withDayOfYear(1).let { it.toEpochDay() to it.plusYears(1).minusDays(1).toEpochDay() }
        else -> anchor.withDayOfMonth(1).let { it.toEpochDay() to it.plusMonths(1).minusDays(1).toEpochDay() }
    }

    fun spent(tx: List<MoneyTx>, categories: Set<String>?, from: Long, to: Long): Double =
        tx.filter { it.kind == Tx.EXPENSE && !it.excluded && it.day in from..to && (categories == null || it.categoryId in categories) }.sumOf { it.amount }

    fun income(tx: List<MoneyTx>, from: Long, to: Long): Double = tx.filter { it.kind == Tx.INCOME && !it.excluded && it.day in from..to }.sumOf { it.amount }

    /** The next due day after [from] for a repeating bill. */
    fun nextDue(bill: LifeItem): Long? {
        val d = bill.day?.let { date(it) } ?: return null
        return when (bill.tag) {
            "WEEKLY" -> d.plusWeeks(1); "MONTHLY" -> d.plusMonths(1); "YEARLY" -> d.plusYears(1); "DAILY" -> d.plusDays(1)
            "QUARTERLY" -> d.plusMonths(3); "HALFYEARLY" -> d.plusMonths(6); else -> null
        }?.toEpochDay()
    }

    /** What a repeating payment costs in an average month. */
    fun perMonth(amount: Double, repeat: String): Double = when (repeat) {
        "DAILY" -> amount * 365.25 / 12; "WEEKLY" -> amount * 365.25 / 7 / 12; "MONTHLY" -> amount; "QUARTERLY" -> amount / 3; "HALFYEARLY" -> amount / 6; "YEARLY" -> amount / 12; else -> 0.0
    }

    /** A subscription that still renews (active or on trial). */
    fun subLive(s: LifeItem): Boolean = s.amount2.toInt().let { it == app.focusproject.data.Sub.ACTIVE || it == app.focusproject.data.Sub.TRIAL }

    fun avoidable(tx: List<MoneyTx>, from: Long, to: Long): Double = tx.filter { it.kind == Tx.EXPENSE && !it.excluded && it.avoidable && it.day in from..to }.sumOf { it.amount }
    fun wastage(tx: List<MoneyTx>, from: Long, to: Long): Double = tx.filter { it.kind == Tx.EXPENSE && !it.excluded && it.wastage && it.day in from..to }.sumOf { it.amount }

    /** The total balance at the end of each day from [from] to [to]. */
    fun balances(items: List<LifeItem>, tx: List<MoneyTx>, from: Long, to: Long): List<Double> {
        val counted = items.filter { it.kind == LifeKind.WALLET && !it.flag }.map { it.id }.toSet()
        fun delta(t: MoneyTx): Double = (if (t.walletId in counted) (if (t.kind == Tx.INCOME) t.amount else -t.amount) else 0.0) + (if (t.kind == Tx.TRANSFER && t.toWalletId in counted) t.amount else 0.0)
        val byDay = tx.groupBy { it.day }
        var b = items.filter { it.id in counted }.sumOf { it.amount } + tx.filter { it.day < from }.sumOf(::delta)
        return (from..to).map { d -> b += byDay[d].orEmpty().sumOf(::delta); b }
    }

    /** "2 h 05 min", "45 min". */
    /** As [span], but without the minutes once they no longer matter, for small tiles. */
    fun shortSpan(ms: Long): String = if (ms >= 36_000_000L) "${(ms + 1_800_000L) / 3_600_000L} h" else span(ms)

    fun span(ms: Long): String { val m = ms / 60_000; return if (m >= 60) "${m / 60} h" + (if (m % 60 > 0) " ${m % 60} min" else "") else "$m min" }

    /** The value of a day for a tracker: its last entry for a scale or yes/no, else the sum. */
    fun dayValue(tracker: LifeItem, logs: List<LifeItem>): Double = if (tracker.tag == "SCALE" || tracker.tag == "YESNO") logs.maxByOrNull { it.createdAt }?.amount ?: 0.0 else logs.sumOf { it.amount }

    /** Works out a typed sum such as "120+45.5" or "1200/3". Null when it is not one. */
    fun calc(s: String): Double? {
        val t = s.replace(",", "").replace(" ", "").replace('\u00d7', '*').replace('\u00f7', '/').replace('\u2212', '-').trimEnd('+', '-', '*', '/')
        if (t.isEmpty() || !Regex("""-?\d*\.?\d+(?:\.)?(?:[-+*/]\d*\.?\d+\.?)*""").matches(t.trimEnd('.'))) return null
        val nums = Regex("""\d*\.?\d+""").findAll(t.removePrefix("-")).map { it.value.toDouble() }.toMutableList()
        val ops = Regex("""[-+*/]""").findAll(t.removePrefix("-")).map { it.value }.toMutableList()
        if (t.startsWith("-")) nums[0] = -nums[0]
        var i = 0
        while (i < ops.size) if (ops[i] == "*" || ops[i] == "/") {
            if (ops[i] == "/" && nums[i + 1] == 0.0) return null
            nums[i] = if (ops[i] == "*") nums[i] * nums[i + 1] else nums[i] / nums[i + 1]; nums.removeAt(i + 1); ops.removeAt(i)
        } else i++
        var r = nums[0]; ops.forEachIndexed { k, o -> r = if (o == "+") r + nums[k + 1] else r - nums[k + 1] }
        return Math.round(r * 100) / 100.0
    }

    /** What is still open on a debt after its repayments. */
    fun debtOpen(d: LifeItem, tx: List<MoneyTx>): Double = d.amount - tx.filter { it.debtId == d.id }.sumOf { it.amount }

    // ------------------------------------------------------------ people

    /** Birthday of a person: "yyyy-MM-dd", "dd-MM-yyyy" (with year), "--MM-dd" or "dd-MM". Returns month and day, and the year when known. */
    fun birthday(p: LifeItem): Triple<Int, Int, Int?>? {
        val s = p.extra.trim()
        Regex("""^(\d{4})-(\d{2})-(\d{2})$""").find(s)?.let { return Triple(it.groupValues[2].toInt(), it.groupValues[3].toInt(), it.groupValues[1].toInt()) }
        Regex("""^(\d{1,2})[-/.](\d{1,2})[-/.](\d{4})$""").find(s)?.let { return Triple(it.groupValues[2].toInt(), it.groupValues[1].toInt(), it.groupValues[3].toInt()) }
        Regex("""^(\d{1,2})[-/.](\d{1,2})$""").find(s)?.let { return Triple(it.groupValues[2].toInt(), it.groupValues[1].toInt(), null) }
        Regex("""^--(\d{2})-(\d{2})$""").find(s)?.let { return Triple(it.groupValues[1].toInt(), it.groupValues[2].toInt(), null) }
        return null
    }

    /** The next date this birthday falls on, and the age then when the year is known. */
    fun nextBirthday(p: LifeItem, from: LocalDate = LocalDate.now()): Pair<LocalDate, Int?>? {
        val (m, d, y) = birthday(p) ?: return null
        fun on(year: Int): LocalDate = if (m == 2 && d == 29 && !java.time.Year.isLeap(year.toLong())) LocalDate.of(year, 2, 28) else LocalDate.of(year, m, d)
        var date = on(from.year)
        if (date.isBefore(from)) date = on(from.year + 1)
        return date to y?.let { date.year - it }
    }

    /** Entries that mention a person: "@Name" or the name itself, whole word, ignoring case. */
    fun mentions(entries: List<LifeItem>, p: LifeItem): List<LifeItem> {
        val name = p.title.trim().takeIf { it.isNotEmpty() } ?: return emptyList()
        val re = Regex("(?<![\\p{L}\\p{N}])@?" + Regex.escape(name) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
        return entries.filter { it.kind == LifeKind.JOURNAL && (re.containsMatchIn(it.body) || re.containsMatchIn(it.title)) }
    }

    // ------------------------------------------------------------ habits to break

    fun runDays(h: LifeItem, today: Long = today()): Long = ((h.day ?: today) .let { today - it }).coerceAtLeast(0)

    fun best(h: LifeItem, today: Long = today()): Long = maxOf(h.amount.toLong(), if (h.tag == "ACTIVE") runDays(h, today) else 0)

    // ------------------------------------------------------------ trackers

    fun trackerValue(tracker: LifeItem, v: Double): String = when (tracker.tag) {
        "YESNO" -> if (v > 0) "Yes" else "No"
        "DURATION" -> span((v * 60_000).toLong())
        "SCALE" -> "${v.toInt()}/10"
        else -> money(v) + tracker.extra.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
    }

    fun csvEscape(s: String): String = if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
}


/** What a day holds across every module, for the day page, the reminders and the assistant. */
object LifeDay {
    data class Summary(
        val day: Long, val journal: LifeItem?, val tx: List<MoneyTx>, val spent: Double, val earned: Double,
        val tasks: List<LifeItem>, val tracks: List<LifeItem>, val slips: List<LifeItem>, val bills: List<LifeItem>, val birthdays: List<LifeItem>,
        val onThisDay: List<LifeItem>,
    )

    fun build(items: List<LifeItem>, tx: List<MoneyTx>, day: Long): Summary {
        val d = LifeLogic.date(day)
        val t = tx.filter { it.day == day }
        return Summary(day, items.firstOrNull { it.kind == LifeKind.JOURNAL && it.day == day }, t,
            t.filter { it.kind == Tx.EXPENSE && !it.excluded }.sumOf { it.amount }, t.filter { it.kind == Tx.INCOME && !it.excluded }.sumOf { it.amount },
            items.filter { (it.kind == LifeKind.TASK || it.kind == LifeKind.EVENT) && it.day == day }.sortedBy { it.at ?: 0L },
            items.filter { it.kind == LifeKind.TRACK && it.day == day }, items.filter { it.kind == LifeKind.SLIP && it.day == day },
            items.filter { it.kind == LifeKind.BILL && it.tag != "DONE" && it.day == day },
            items.filter { p -> p.kind == LifeKind.PERSON && LifeLogic.birthday(p)?.let { (m, dd, _) -> m == d.monthValue && dd == d.dayOfMonth } == true },
            items.filter { it.kind == LifeKind.JOURNAL && it.day != null && it.day!! < day && LifeLogic.date(it.day!!).let { x -> x.monthValue == d.monthValue && x.dayOfMonth == d.dayOfMonth } }.sortedByDescending { it.day })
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

    fun words(text: String): Int = text.split(Regex("\\s+")).count { it.isNotBlank() }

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
    fun compose(items: List<LifeItem>, today: Long, evening: Boolean): List<String> {
        val out = mutableListOf<String>()
        if (!evening) {
            items.filter { it.kind == LifeKind.BILL && it.tag != "DONE" && it.day != null && it.day!! <= today + 1 }.sortedBy { it.day }.forEach {
                out += (if (it.flag) "Income due " else "Bill due ") + (if (it.day!! < today) "(late) " else if (it.day == today) "today: " else "tomorrow: ") + "${it.title} ${LifeLogic.money(it.amount)}"
            }
            items.filter { it.kind == LifeKind.SUBSCRIPTION && LifeLogic.subLive(it) && it.day != null && it.day!! in today..today + 2 }.sortedBy { it.day }.forEach {
                out += "${it.title} ${if (it.amount2.toInt() == app.focusproject.data.Sub.TRIAL) "trial ends" else "renews"} ${LifeLogic.dayLabel(it.day).lowercase()}: ${LifeLogic.money(it.amount)}"
            }
            items.filter { it.kind == LifeKind.PERSON }.forEach { p -> LifeLogic.nextBirthday(p, LifeLogic.date(today))?.let { (d, age) ->
                val delta = d.toEpochDay() - today
                if (delta in 0..1) out += "Birthday ${if (delta == 0L) "today" else "tomorrow"}: ${p.title}" + (age?.let { " (turns $it)" } ?: "")
            } }
            items.filter { it.kind == LifeKind.TASK && !it.flag && it.day == today }.take(5).forEach { out += "Task: ${it.title}" }
        } else {
            if (items.none { it.kind == LifeKind.JOURNAL && it.day == today }) out += "No journal entry yet today."
            val missing = items.filter { t -> t.kind == LifeKind.TRACKER && items.none { it.kind == LifeKind.TRACK && it.ref == t.id && it.day == today } }
            if (missing.isNotEmpty()) out += "Not logged: " + missing.joinToString { it.title }
            items.filter { it.kind == LifeKind.BADHABIT && it.tag == "ACTIVE" }.forEach { out += "War on ${it.title}: ${LifeLogic.runDays(it, today)} clean days. Still going?" }
        }
        return out
    }
}
