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
    val moodWords = listOf("", "Awful", "Low", "Okay", "Good", "Great")

    fun today(): Long = LocalDate.now().toEpochDay()
    fun date(day: Long): LocalDate = LocalDate.ofEpochDay(day)

    private val moneyFmt = DecimalFormat("#,##0.##")
    fun money(v: Double): String = moneyFmt.format(v)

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
        tx.filter { it.kind == Tx.EXPENSE && it.day in from..to && (categories == null || it.categoryId in categories) }.sumOf { it.amount }

    fun income(tx: List<MoneyTx>, from: Long, to: Long): Double = tx.filter { it.kind == Tx.INCOME && it.day in from..to }.sumOf { it.amount }

    /** The next due day after [from] for a repeating bill. */
    fun nextDue(bill: LifeItem): Long? {
        val d = bill.day?.let { date(it) } ?: return null
        return when (bill.tag) {
            "WEEKLY" -> d.plusWeeks(1); "MONTHLY" -> d.plusMonths(1); "YEARLY" -> d.plusYears(1); "DAILY" -> d.plusDays(1); else -> null
        }?.toEpochDay()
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
        "DURATION" -> "${v.toLong() / 60} h ${v.toLong() % 60} min"
        "SCALE" -> "${v.toInt()}/10"
        else -> money(v) + tracker.extra.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
    }

    fun csvEscape(s: String): String = if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
}
