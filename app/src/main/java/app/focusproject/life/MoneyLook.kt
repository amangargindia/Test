package app.focusproject.life

import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import java.time.YearMonth

/**
 * How categories and wallets look: the name of an icon and the number of a colour. Chosen in their editors and kept in the
 * row's own text, or worked out from the name, so categories made long ago have a look too.
 */
object MoneyLook {
    /** [color] is a place in the chart palette, or -1 for grey. */
    data class Look(val icon: String, val color: Int) : java.io.Serializable

    /** Every icon, its usual colour, and the words in a name that call for it. The first match wins. */
    val icons: List<Triple<String, Int, String>> = listOf(
        Triple("grocery", 1, "groceries grocery supermarket vegetables fruit milk kirana ration"), Triple("cafe", 1, "coffee snacks snack tea cafe chai bakery"),
        Triple("food", 1, "food restaurants restaurant dining lunch dinner breakfast meal meals eating canteen mess"),
        Triple("fuel", 0, "fuel petrol diesel"), Triple("taxi", 0, "taxi cab uber ola auto rickshaw"), Triple("train", 0, "train metro rail"), Triple("bus", 0, "bus public commute"), Triple("car", 0, "transport car vehicle parking toll bike"),
        Triple("home", 3, "rent home house housing mortgage"), Triple("power", 3, "electricity power light"), Triple("water", 3, "water"), Triple("internet", 3, "internet wifi broadband data"), Triple("phone", 3, "phone mobile recharge"),
        Triple("bills", 3, "bills bill utilities utility"), Triple("clothes", 4, "clothes clothing shoes fashion laundry"), Triple("devices", 4, "electronics gadgets gadget computer laptop"), Triple("household", 4, "household furniture kitchen appliances"),
        Triple("shopping", 4, "shopping shop"), Triple("medicine", 7, "medicine medicines pharmacy chemist"), Triple("doctor", 7, "doctor dentist clinic hospital"), Triple("fitness", 7, "fitness gym yoga sport sports"), Triple("health", 7, "health medical care"),
        Triple("books", 6, "books book stationery"), Triple("course", 6, "courses course class classes coaching tuition"), Triple("fees", 6, "fees fee exam exams"), Triple("education", 6, "education school college study university"),
        Triple("games", 2, "games game gaming"), Triple("subscriptions", 2, "subscriptions subscription streaming netflix"), Triple("music", 2, "music concert spotify"), Triple("fun", 2, "entertainment fun movies movie cinema party"),
        Triple("ticket", 5, "tickets ticket flight flights"), Triple("hotel", 5, "stay hotel hotels hostel"), Triple("travel", 5, "travel trip trips vacation holiday"), Triple("gift", 4, "gifts gift present presents"), Triple("donation", 2, "donations donation charity zakat"),
        Triple("pets", 5, "pets pet dog cat"), Triple("family", 6, "family parents kids children child baby mother father"), Triple("beauty", 4, "beauty salon haircut hair grooming cosmetics"), Triple("repair", 3, "repair repairs maintenance service"),
        Triple("insurance", 0, "insurance"), Triple("tax", 7, "tax taxes fine fines"), Triple("salary", 5, "salary wage wages pay paycheck stipend allowance pocket"), Triple("business", 0, "business freelance client sales work"),
        Triple("interest", 2, "interest dividend dividends investment investments returns stocks"), Triple("refund", 0, "refund refunds cashback"), Triple("loan", 7, "loan loans debt emi"), Triple("savings", 5, "savings saving deposit"), Triple("other", -1, "other misc miscellaneous"),
    )
    private val byName = icons.associateBy { it.first }

    /** What was chosen by hand, written "look:food:3". */
    fun chosen(extra: String): Look? = extra.takeIf { it.startsWith("look:") }?.split(':')?.let { p -> Look(p.getOrElse(1) { "other" }, p.getOrNull(2)?.toIntOrNull() ?: -1) }?.takeIf { it.icon in byName }
    fun write(l: Look) = "look:${l.icon}:${l.color}"

    private val NOT_LETTERS = Regex("[^\\p{L}]+")
    fun guess(name: String): Look? {
        val words = name.lowercase().split(NOT_LETTERS).filter { it.length > 1 }
        // A word early in the name says more about it than a later one: "Food and drink", "Gifts and donations".
        words.forEach { w -> icons.firstOrNull { w in it.third.split(' ') }?.let { return Look(it.first, it.second) } }
        return null
    }

    /** The look of category [c]: its own, else worked out from its name, else its parent's. */
    fun of(c: LifeItem?, cats: Map<String, LifeItem>): Look {
        if (c == null) return Look("other", -1)
        chosen(c.extra)?.let { return it }
        val parent = c.ref?.let { cats[it] }?.let { of(it.copy(ref = null), cats) }
        val own = guess(c.title)
        // A subcategory keeps the colour of the category it is in, so a chart and a list agree.
        return Look(own?.icon ?: parent?.icon ?: "other", parent?.color ?: own?.color ?: (Math.floorMod(c.title.lowercase().hashCode(), 8)))
    }

    /** The kinds of wallet; an older one without a kind is told by its name. */
    val wallets = listOf("CASH" to "Cash", "BANK" to "Bank account", "CARD" to "Card", "UPI" to "Phone wallet", "SAVINGS" to "Savings")
    fun walletKind(w: LifeItem): String = w.tag.ifBlank {
        val n = w.title.lowercase()
        when { listOf("card", "credit", "visa").any { it in n } -> "CARD"; listOf("bank", "account", "sbi", "hdfc", "icici", "axis").any { it in n } -> "BANK"; listOf("saving", "deposit", "fund").any { it in n } -> "SAVINGS"; listOf("upi", "paytm", "gpay", "phonepe", "paypal").any { it in n } -> "UPI"; else -> "CASH" }
    }

    /** The sign that goes with a wallet's currency: "INR" to the rupee sign. */
    fun sign(code: String): String {
        val c = code.trim().uppercase()
        return when (c) { "" -> ""; "INR" -> "\u20B9"; "USD" -> "$"; "EUR" -> "\u20AC"; "GBP" -> "\u00A3"; "JPY", "CNY" -> "\u00A5"; else -> if (c.length == 3 && c.all { it.isLetter() }) "$c " else code.trim() }
    }
}

/** Sums behind the Money pages. */
object MoneyMath {
    /** Works out what was typed on the amount keys: "120+80", "3x45.50". Multiplying and dividing go first. Null when it is not finished or not a sum. */
    fun eval(s: String): Double? {
        val t = s.replace(",", "").replace(" ", "").replace('\u00D7', '*').replace('x', '*').replace('\u00F7', '/').replace('\u2212', '-').trimEnd('+', '-', '*', '/')
        if (t.isEmpty()) return null
        val nums = ArrayList<Double>(); val ops = ArrayList<Char>(); val cur = StringBuilder()
        for ((i, c) in t.withIndex()) {
            if (c.isDigit() || c == '.' || (c == '-' && (i == 0 || t[i - 1] in "+-*/"))) cur.append(c)
            else if (c in "+-*/") { nums += cur.toString().toDoubleOrNull() ?: return null; cur.clear(); ops += c } else return null
        }
        nums += cur.toString().toDoubleOrNull() ?: return null
        var i = 0
        while (i < ops.size) if (ops[i] == '*' || ops[i] == '/') { if (ops[i] == '/' && nums[i + 1] == 0.0) return null; nums[i] = if (ops[i] == '*') nums[i] * nums[i + 1] else nums[i] / nums[i + 1]; nums.removeAt(i + 1); ops.removeAt(i) } else i++
        var v = nums[0]; ops.forEachIndexed { n, o -> if (o == '+') v += nums[n + 1] else v -= nums[n + 1] }
        return Math.round(v * 100) / 100.0
    }

    /** What had been spent by the end of each day of [m], up to [until]. */
    fun running(tx: List<MoneyTx>, m: YearMonth, until: Long = Long.MAX_VALUE): List<Double> {
        val from = m.atDay(1).toEpochDay(); val to = minOf(m.atEndOfMonth().toEpochDay(), until)
        if (to < from) return emptyList()
        val day = DoubleArray((to - from + 1).toInt())
        tx.forEach { if (it.kind == Tx.EXPENSE && !it.excluded && it.day in from..to) day[(it.day - from).toInt()] += it.amount }
        var sum = 0.0; return day.map { sum += it; sum }
    }

    /** What is usually spent a month in [categories] (null for everything): the mean of the last full months with any payments, at most three. */
    fun usual(tx: List<MoneyTx>, categories: Set<String>?, today: Long = LifeLogic.today()): Double? {
        val now = YearMonth.from(LifeLogic.date(today)); val first = tx.minOfOrNull { it.day } ?: return null
        val months = (1L..3L).map { now.minusMonths(it) }.filter { it.atEndOfMonth().toEpochDay() >= first }
        if (months.isEmpty()) return null
        return months.map { LifeLogic.spent(tx, categories, it.atDay(1).toEpochDay(), it.atEndOfMonth().toEpochDay()) }.average().takeIf { it > 0 }
    }

    /** The categories used most lately for this kind of payment, best first. */
    fun often(tx: List<MoneyTx>, kind: String, live: Set<String>, n: Int = 4, today: Long = LifeLogic.today()): List<String> =
        tx.filter { it.kind == kind && it.categoryId in live && it.day > today - 120 }.groupBy { it.categoryId!! }.entries.sortedByDescending { e -> e.value.sumOf { if (it.day > today - 30) 3L else 1L } }.take(n).map { it.key }

    data class BudgetState(val item: LifeItem, val name: String, val limit: Double, val spent: Double, val from: Long, val to: Long, val today: Long) {
        val left get() = limit - spent
        val used get() = if (limit > 0) (spent / limit).toFloat() else 0f
        /** How far through the period today is, 0 to 1. */
        val pace get() = ((today - from + 1).toFloat() / (to - from + 1)).coerceIn(0f, 1f)
        val daysLeft get() = (to - today + 1).coerceAtLeast(1)
        val perDay get() = (left / daysLeft).coerceAtLeast(0.0)
        /** What will have been spent by the end if it goes on like this. */
        val headingFor get() = if (pace > 0.12f) spent / pace else null
    }

    fun budgets(items: List<LifeItem>, tx: List<MoneyTx>, today: Long = LifeLogic.today()): List<BudgetState> {
        val cats = items.filter { it.kind == LifeKind.CATEGORY }
        return items.filter { it.kind == LifeKind.BUDGET }.map { b ->
            val (f, t) = LifeLogic.period(b.tag, LifeLogic.date(today))
            BudgetState(b, b.ref?.let { r -> cats.firstOrNull { it.id == r }?.title } ?: b.title.ifBlank { "Everything" }, b.amount, LifeLogic.spent(tx, b.ref?.let { LifeLogic.childrenOf(cats, it) }, f, t), f, t, today)
        }.sortedWith(compareBy<BudgetState> { it.item.ref != null }.thenByDescending { it.used })
    }

    /** The budgets of this month as one: the overall one when there is one, else all category budgets of a month together. */
    fun whole(b: List<BudgetState>): BudgetState? {
        val month = b.filter { it.item.tag != "WEEK" }
        month.firstOrNull { it.item.ref == null }?.let { return it }
        val f = month.firstOrNull() ?: return b.firstOrNull()
        return f.copy(name = "All budgets", limit = month.sumOf { it.limit }, spent = month.sumOf { it.spent })
    }

    /** Payments and what they add up to, signed: money in is more, money out is less, moving it between wallets is nothing. */
    fun net(tx: List<MoneyTx>) = tx.sumOf { if (it.excluded) 0.0 else when (it.kind) { Tx.INCOME -> it.amount; Tx.EXPENSE -> -it.amount; else -> 0.0 } }

    /** The next days a repeating payment falls on, starting with its own. */
    fun coming(due: LifeItem, n: Int = 3): List<Long> {
        val out = ArrayList<Long>(); var x: LifeItem? = due
        while (x?.day != null && out.size < n) { out += x.day!!; x = LifeLogic.moved(x) }
        return out
    }
}
