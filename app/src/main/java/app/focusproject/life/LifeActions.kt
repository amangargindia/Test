package app.focusproject.life

import app.focusproject.FocusApp
import app.focusproject.api.Actions
import app.focusproject.api.Actions.Action
import app.focusproject.api.Actions.Param
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Sub
import app.focusproject.data.Tx
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.time.LocalTime

/**
 * What an AI (the in-app assistant, REST, MCP) can do in the Life project. It is a separate project from the one the
 * user is working in: these actions never touch Project/Phase/Habit/Task. Nothing here deletes anything.
 */
object LifeActions {
    private fun s(n: String, d: String, req: Boolean = false, enum: List<String>? = null) = Param(n, "string", d, req, enum)
    private fun num(n: String, d: String, req: Boolean = false) = Param(n, "number", d, req)
    private fun b(n: String, d: String) = Param(n, "boolean", d)
    private fun ok(msg: String) = buildJsonObject { put("ok", true); put("message", msg) }

    private fun day(a: Actions.Args, name: String = "date"): Long =
        a.strOrNull(name)?.let { runCatching { LocalDate.parse(it).toEpochDay() }.getOrNull() ?: LifeLogic.today() } ?: LifeLogic.today()

    private fun at(d: Long, time: String?): Long? = time?.takeIf { it.isNotBlank() }?.let {
        runCatching { LocalDate.ofEpochDay(d).atTime(LocalTime.parse(it)).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull()
    }

    private fun brief(i: LifeItem) = buildJsonObject {
        put("id", i.id); put("kind", i.kind); put("title", i.title)
        if (i.body.isNotBlank()) put("body", i.body.take(300))
        if (i.tag.isNotBlank()) put("tag", i.tag)
        i.day?.let { put("date", LocalDate.ofEpochDay(it).toString()) }
        if (i.amount != 0.0) put("amount", i.amount)
        if (i.amount2 != 0.0) put("amount2", i.amount2)
        if (i.flag) put("flag", true)
    }

    /** A short picture of Life, for the AI's context and for life_overview. */
    suspend fun summary(app: FocusApp): String {
        val life = app.life
        val items = life.items.value; val tx = life.tx.value
        val today = LifeLogic.today(); val t = LocalDate.now()
        return buildString {
            val wallets = items.filter { it.kind == LifeKind.WALLET }
            if (wallets.isNotEmpty()) appendLine("Wallets: " + wallets.joinToString("; ") { "${it.title} ${LifeLogic.money(LifeLogic.balance(it, tx))} ${it.extra}" } + ". Total ${LifeLogic.money(LifeLogic.total(items, tx))}.")
            val (f, to) = LifeLogic.period("MONTH", t)
            appendLine("This month: spent ${LifeLogic.money(LifeLogic.spent(tx, null, f, to))}, earned ${LifeLogic.money(LifeLogic.income(tx, f, to))}.")
            val bills = items.filter { it.kind == LifeKind.BILL && it.day != null && it.day!! <= today + 7 }.sortedBy { it.day }
            if (bills.isNotEmpty()) appendLine("Bills due within a week: " + bills.joinToString("; ") { "${it.title} ${LifeLogic.money(it.amount)} ${LifeLogic.dayLabel(it.day)}" })
            val bd = items.filter { it.kind == LifeKind.PERSON }.mapNotNull { p -> LifeLogic.nextBirthday(p)?.let { p to it } }.filter { it.second.first.toEpochDay() <= today + 14 }.sortedBy { it.second.first }
            if (bd.isNotEmpty()) appendLine("Birthdays soon: " + bd.joinToString("; ") { "${it.first.title} ${LifeLogic.dayLabel(it.second.first.toEpochDay())}" })
            val tasks = items.filter { it.kind == LifeKind.TASK && !it.flag && it.day != null && it.day!! <= today }
            if (tasks.isNotEmpty()) appendLine("Life tasks due or overdue: " + tasks.take(10).joinToString("; ") { it.title })
            val wars = items.filter { it.kind == LifeKind.BADHABIT && it.tag == "ACTIVE" }
            if (wars.isNotEmpty()) appendLine("Habits being broken (days clean): " + wars.joinToString("; ") { "${it.title} ${LifeLogic.runDays(it)}" })
            val trackers = items.filter { it.kind == LifeKind.TRACKER }
            if (trackers.isNotEmpty()) appendLine("Trackers: " + trackers.joinToString("; ") { tr -> "${tr.title} (${tr.tag.lowercase()})" + if (items.any { it.kind == LifeKind.TRACK && it.ref == tr.id && it.day == today }) " logged today" else " not logged today" })
            val j = items.firstOrNull { it.kind == LifeKind.JOURNAL && it.day == today }
            appendLine(if (j != null) "Journal: written today." else "Journal: nothing written today.")
        }.ifBlank { "Life is empty." }
    }

    fun build(app: FocusApp): List<Action> {
        val life = app.life
        suspend fun named(kind: String, name: String): LifeItem? =
            // Read from the database, not the live list: something added a moment ago has to be found too.
            app.db.life().ofKind(kind).let { l -> l.firstOrNull { it.title.equals(name.trim(), true) } ?: l.firstOrNull { it.title.contains(name.trim(), true) } }

        return listOf(
            Action("life_overview", "Start here for anything about the user's Life project (money, journal, birthdays, bills, trackers, habits to break). Life is separate from the study projects.", emptyList(), false) {
                buildJsonObject { put("summary", summary(app)) }
            },
            Action("day_summary", "Everything in Life for one day: journal, money, tasks, trackers, slips, bills, birthdays. Defaults to today.", listOf(s("date", "yyyy-MM-dd, default today", false)), false) { a ->
                val d = day(a)
                val sm = LifeDay.build(life.items.value, life.tx.value, d)
                buildJsonObject {
                    put("date", LocalDate.ofEpochDay(d).toString())
                    put("journal", sm.journal?.body ?: ""); put("spent", sm.spent); put("earned", sm.earned)
                    put("transactions", sm.tx.size); put("tasks", sm.tasks.joinToString("; ") { (if (it.flag) "[done] " else "") + it.title })
                    put("tracked", sm.tracks.joinToString("; ") { it.title + " " + LifeLogic.money(it.amount) }); put("slips", sm.slips.size)
                    put("facts", LifeDay.line(sm))
                }
            },
            Action("life_search", "Search everything in Life (journal, people, quotes, finds, lists, tasks, bills, transactions). Passwords are never searched.", listOf(s("query", "Words to look for", true)), false) { a ->
                val (items, tx) = life.search(a.str("query"))
                buildJsonObject {
                    put("items", buildJsonArray { items.take(40).forEach { add(brief(it)) } })
                    put("transactions", buildJsonArray { tx.take(30).forEach { t -> add(buildJsonObject { put("date", LocalDate.ofEpochDay(t.day).toString()); put("kind", t.kind); put("amount", t.amount); put("note", t.note) }) } })
                }
            },
            Action("life_recall", "Find what the user wrote, did, spent or felt about something, by meaning and not only by the exact words. Use this for any question about their past (\"when did I last...\", \"what did I think of...\", \"how much did X cost\"). Returns dated passages: quote the date when you answer.", listOf(s("question", "What to look for, in plain words", true), Param("limit", "integer", "How many passages; default 10")), false) { a ->
                buildJsonObject { put("passages", buildJsonArray { LifeIndex(app).search(a.str("question"), (a.intOrNull("limit") ?: 10).coerceIn(1, 25)).forEach { h -> add(buildJsonObject { h.chunk.day?.let { put("date", LocalDate.ofEpochDay(it).toString()) }; put("title", h.chunk.title); put("text", h.chunk.text.take(900)) }) } }) }
            },
            Action("about_person", "Everything known about one person: birthday, notes, when they were last met, what is owed, and where they are mentioned (journal, events, payments, notes).", listOf(s("name", "Their name", true)), false) { a ->
                val w = life.worldNow(); val p = w.people.firstOrNull { it.title.equals(a.str("name").trim().removePrefix("@"), true) } ?: w.people.firstOrNull { it.title.contains(a.str("name").trim().removePrefix("@"), true) } ?: throw IllegalArgumentException("Nobody with that name")
                val g = PersonLinks.of(p, w)
                buildJsonObject { put("name", p.title); put("birthday", p.extra); put("notes", p.body); g.lastSeen?.let { put("last_seen", LocalDate.ofEpochDay(it).toString()) }; put("they_owe_the_user", g.owed); put("the_user_owes_them", g.owe); put("mentions", buildJsonArray { g.links.take(40).forEach { l -> add(buildJsonObject { put("date", LocalDate.ofEpochDay(l.day).toString()); put("kind", l.kind); put("title", l.title); put("text", l.text.take(300)) }) } }) }
            },
            Action("mark_spending", "Mark a payment as avoidable (it did not have to be spent) or as wasted. Give the transaction by its note or its amount; the newest match is used.", listOf(s("payment", "Words in its note, or its amount", true), b("avoidable", "It could have been avoided"), b("wastage", "It was wasted")), true) { a ->
                val q = a.str("payment").trim(); val n = q.replace(",", "").toDoubleOrNull()
                val t = app.db.life().liveTx().filter { it.kind == Tx.EXPENSE }.firstOrNull { if (n != null) it.amount == n else it.note.contains(q, true) } ?: throw IllegalArgumentException("No payment like that")
                life.putTx(t.copy(avoidable = a.boolOrNull("avoidable") ?: t.avoidable, wastage = a.boolOrNull("wastage") ?: t.wastage)); ok("Marked ${t.note.ifBlank { "the payment" }} of ${LifeLogic.money(t.amount)}")
            },
            Action("add_subscription", "Track a subscription (streaming, apps, gym, cloud storage). With log_payments on, each renewal is written into the transactions by itself.", listOf(s("name", "Name", true), num("amount", "Price for each period", true), s("next_renewal", "YYYY-MM-DD", true), s("repeat", "How often; default MONTHLY", false, listOf("WEEKLY", "MONTHLY", "QUARTERLY", "YEARLY")), s("wallet", "Wallet it is paid from"), s("category", "Category name"), b("trial", "It is a free trial until the renewal date"), b("log_payments", "Log each payment by itself; default true")), true) { a ->
                life.put(LifeItem(kind = LifeKind.SUBSCRIPTION, title = a.str("name"), amount = a.doubleOrNull("amount") ?: 0.0, day = day(a, "next_renewal"), tag = a.strOrNull("repeat") ?: "MONTHLY", flag = a.boolOrNull("log_payments") ?: true, ref = life.walletNamed(a.strOrNull("wallet"))?.id, extra = a.strOrNull("category")?.let { life.categoryNamed(it, Tx.EXPENSE)?.id } ?: "", amount2 = (if (a.boolOrNull("trial") == true) Sub.TRIAL else Sub.ACTIVE).toDouble(), at = System.currentTimeMillis())); ok("Subscription added")
            },
            Action("change_subscription", "Pause, cancel or resume a subscription that is being tracked. This changes the record only: tell the user to cancel with the provider themselves.", listOf(s("name", "Name", true), s("state", "New state", true, listOf("ACTIVE", "PAUSED", "CANCELLED"))), true) { a ->
                val x = named(LifeKind.SUBSCRIPTION, a.str("name")) ?: throw IllegalArgumentException("No such subscription")
                life.put(x.copy(amount2 = when (a.str("state")) { "PAUSED" -> Sub.PAUSED; "CANCELLED" -> Sub.CANCELLED; else -> Sub.ACTIVE }.toDouble())); ok("${x.title}: ${a.str("state").lowercase()}")
            },
            Action("log_war", "Write in the log of a habit the user is breaking: an urge they got through, a win, or a note. A slip is logged with log_slip.", listOf(s("habit", "Habit name", true), s("kind", "What it was", true, listOf("URGE", "WIN", "NOTE")), s("text", "What happened"), Param("strength", "integer", "How strong the urge was, 1 to 5")), true) { a ->
                val h = named(LifeKind.BADHABIT, a.str("habit")) ?: throw IllegalArgumentException("No such habit")
                life.put(LifeItem(kind = LifeKind.WARLOG, ref = h.id, title = h.title, tag = a.str("kind"), at = System.currentTimeMillis(), day = LifeLogic.today(), body = a.strOrNull("text") ?: "", amount = (a.intOrNull("strength") ?: 0).coerceIn(0, 5).toDouble())); ok("Logged for ${h.title}")
            },
            Action("time_tracker", "Start or stop a time tracker (reading, gym, commute...). Starting creates it if needed; stopping logs the time as a block in the calendar.", listOf(s("tracker", "Tracker name", true), s("action", "start or stop", true, listOf("start", "stop"))), true) { a ->
                val t = named(LifeKind.TRACKER, a.str("tracker")) ?: if (a.str("action") == "start") life.put(LifeItem(kind = LifeKind.TRACKER, title = a.str("tracker"), tag = "DURATION", extra = "min")) else throw IllegalArgumentException("No such tracker")
                if (a.str("action") == "start") { life.startTiming(t); ok("${t.title} is running") }
                else { val run = app.db.life().ofKind(LifeKind.TIMING).firstOrNull { it.ref == t.id } ?: throw IllegalArgumentException("${t.title} is not running"); val m = life.stopTiming(run); ok("${t.title}: ${LifeLogic.money(m)} minutes") }
            },
            Action("list_life", "List Life items of one kind, newest first.", listOf(s("kind", "Kind", true, LifeKind.searchable + listOf(LifeKind.WALLET, LifeKind.CATEGORY, LifeKind.BUDGET, LifeKind.TRACK, LifeKind.SLIP, LifeKind.LISTNAME)), Param("limit", "integer", "Maximum, default 50")), false) { a ->
                buildJsonObject { put("items", buildJsonArray { life.items.value.filter { it.kind == a.str("kind") }.take(a.intOrNull("limit") ?: 50).forEach { add(brief(it)) } }) }
            },
            Action("money_summary", "Income, spending by category and balances for a period.", listOf(s("period", "WEEK, MONTH or YEAR", false, listOf("WEEK", "MONTH", "YEAR")), s("date", "A date inside the period, YYYY-MM-DD; default today")), false) { a ->
                val anchor = LocalDate.ofEpochDay(day(a)); val (f, to) = LifeLogic.period(a.strOrNull("period") ?: "MONTH", anchor)
                val cats = life.items.value.filter { it.kind == LifeKind.CATEGORY }.associateBy { it.id }
                val inRange = life.tx.value.filter { it.day in f..to }
                buildJsonObject {
                    put("from", LocalDate.ofEpochDay(f).toString()); put("to", LocalDate.ofEpochDay(to).toString())
                    put("spent", LifeLogic.spent(life.tx.value, null, f, to)); put("income", LifeLogic.income(life.tx.value, f, to))
                    put("by_category", buildJsonArray {
                        inRange.filter { it.kind == Tx.EXPENSE }.groupBy { cats[it.categoryId]?.let { c -> cats[c.ref]?.title ?: c.title } ?: "Uncategorised" }
                            .map { it.key to it.value.sumOf { t -> t.amount } }.sortedByDescending { it.second }.forEach { (n, v) -> add(buildJsonObject { put("category", n); put("amount", v) }) }
                    })
                    put("wallets", buildJsonArray { life.items.value.filter { it.kind == LifeKind.WALLET }.forEach { w -> add(buildJsonObject { put("name", w.title); put("balance", LifeLogic.balance(w, life.tx.value)) }) } })
                }
            },
            Action("log_expense", "Log money spent. Use the category names the user has (see list_life kind=category); a close match is fine.", listOf(num("amount", "Amount", true), s("category", "Category name"), s("wallet", "Wallet name; default the first"), s("note", "What it was"), s("date", "YYYY-MM-DD; default today"), s("person", "Who it involved"), s("event", "Event or trip tag")), true) { a ->
                ok("Logged " + life.logMoney(Tx.EXPENSE, a.doubleOrNull("amount") ?: 0.0, a.strOrNull("category"), a.strOrNull("wallet"), a.strOrNull("note") ?: "", day(a), a.strOrNull("person") ?: "", a.strOrNull("event") ?: ""))
            },
            Action("log_income", "Log money received.", listOf(num("amount", "Amount", true), s("category", "Income category, such as Salary"), s("wallet", "Wallet name"), s("note", "What it was"), s("date", "YYYY-MM-DD; default today"), s("person", "From whom")), true) { a ->
                ok("Logged " + life.logMoney(Tx.INCOME, a.doubleOrNull("amount") ?: 0.0, a.strOrNull("category"), a.strOrNull("wallet"), a.strOrNull("note") ?: "", day(a), a.strOrNull("person") ?: ""))
            },
            Action("transfer_money", "Move money between two wallets.", listOf(num("amount", "Amount", true), s("from_wallet", "Wallet it leaves", true), s("to_wallet", "Wallet it goes to", true), s("date", "YYYY-MM-DD")), true) { a ->
                val from = life.walletNamed(a.str("from_wallet")); val to = life.walletNamed(a.str("to_wallet"))
                require(from != null && to != null && from.id != to.id) { "Two different wallets are needed" }
                life.putTx(MoneyTx(kind = Tx.TRANSFER, walletId = from.id, toWalletId = to.id, amount = a.doubleOrNull("amount") ?: 0.0, day = day(a)))
                ok("Moved ${LifeLogic.money(a.doubleOrNull("amount") ?: 0.0)} from ${from.title} to ${to.title}")
            },
            Action("add_wallet", "Add a wallet (cash, bank account, card, savings).", listOf(s("name", "Name", true), num("opening_balance", "Balance now"), s("currency", "Currency code, default INR")), true) { a ->
                life.put(LifeItem(kind = LifeKind.WALLET, title = a.str("name"), amount = a.doubleOrNull("opening_balance") ?: 0.0, extra = a.strOrNull("currency") ?: "INR")); ok("Wallet added")
            },
            Action("set_budget", "Set a spending limit for a category or overall.", listOf(num("amount", "Limit", true), s("category", "Category name; leave out for overall"), s("period", "WEEK or MONTH", false, listOf("WEEK", "MONTH"))), true) { a ->
                val c = a.strOrNull("category")?.let { life.categoryNamed(it, Tx.EXPENSE) }
                life.put(LifeItem(kind = LifeKind.BUDGET, ref = c?.id, amount = a.doubleOrNull("amount") ?: 0.0, tag = a.strOrNull("period") ?: "MONTH", title = c?.title ?: "Overall")); ok("Budget set")
            },
            Action("add_bill", "Add a bill or a repeating payment or income (rent, subscription, salary).", listOf(s("title", "Name", true), num("amount", "Amount", true), s("due_date", "Next due date YYYY-MM-DD", true), s("repeat", "NONE, WEEKLY, MONTHLY or YEARLY", false, listOf("NONE", "WEEKLY", "MONTHLY", "YEARLY")), b("income", "True for money coming in"), s("category", "Category name"), s("wallet", "Wallet name")), true) { a ->
                val inc = a.boolOrNull("income") ?: false
                val c = a.strOrNull("category")?.let { life.categoryNamed(it, if (inc) Tx.INCOME else Tx.EXPENSE) }
                life.put(LifeItem(kind = LifeKind.BILL, title = a.str("title"), amount = a.doubleOrNull("amount") ?: 0.0, day = day(a, "due_date"), tag = a.strOrNull("repeat") ?: "NONE", flag = inc, ref = life.walletNamed(a.strOrNull("wallet"))?.id, extra = c?.id ?: "")); ok("Bill added")
            },
            Action("pay_bill", "Mark a bill as paid today: logs the transaction and moves a repeating bill to its next due date.", listOf(s("title", "Bill name", true)), true) { a ->
                val bill = named(LifeKind.BILL, a.str("title")) ?: throw IllegalArgumentException("No bill with that name")
                life.payBill(bill)
                ok("Paid ${bill.title}")
            },
            Action("add_debt", "Record money the user owes (OWE) or is owed (OWED) by a person.", listOf(s("person", "Who", true), num("amount", "Amount", true), s("direction", "OWE = the user owes them; OWED = they owe the user", true, listOf("OWE", "OWED")), s("note", "Note")), true) { a ->
                life.put(LifeItem(kind = LifeKind.DEBT, title = a.str("person"), amount = a.doubleOrNull("amount") ?: 0.0, tag = a.str("direction"), body = a.strOrNull("note") ?: "", day = LifeLogic.today())); ok("Debt recorded")
            },
            Action("repay_debt", "Log a repayment against a debt.", listOf(s("person", "Who", true), num("amount", "Amount", true), s("wallet", "Wallet")), true) { a ->
                val d = life.items.value.firstOrNull { it.kind == LifeKind.DEBT && !it.flag && it.title.contains(a.str("person"), true) } ?: throw IllegalArgumentException("No open debt with that person")
                val w = life.walletNamed(a.strOrNull("wallet"))!!; val amt = a.doubleOrNull("amount") ?: 0.0
                life.putTx(MoneyTx(kind = if (d.tag == "OWE") Tx.EXPENSE else Tx.INCOME, walletId = w.id, amount = amt, day = LifeLogic.today(), note = "Repayment ${d.title}", person = d.title, debtId = d.id))
                if (LifeLogic.debtOpen(d, life.tx.value) - amt <= 0.005) life.put(d.copy(flag = true))
                ok("Repayment logged")
            },
            Action("journal_entry", "Write in the journal. If today already has an entry the text is added to it. Mention people as @Name so they can be found later.", listOf(s("text", "What to write", true), s("title", "Title for a new entry"), s("date", "YYYY-MM-DD; default today"), Param("mood", "integer", "1 (awful) to 5 (great)")), true) { a ->
                val d = day(a); val ex = life.journalFor(d)
                val text = a.str("text")
                if (ex != null) life.put(ex.copy(body = (ex.body.trimEnd() + "\n\n" + text).trim(), amount = a.intOrNull("mood")?.toDouble() ?: ex.amount))
                else life.put(LifeItem(kind = LifeKind.JOURNAL, day = d, title = a.strOrNull("title") ?: "", body = text, amount = (a.intOrNull("mood") ?: 0).toDouble()))
                ok("Journal updated")
            },
            Action("add_person", "Add a person with a birthday (YYYY-MM-DD, or --MM-DD when the year is unknown).", listOf(s("name", "Name", true), s("birthday", "Birthday"), s("notes", "Notes, gift ideas")), true) { a ->
                life.put(LifeItem(kind = LifeKind.PERSON, title = a.str("name"), extra = a.strOrNull("birthday") ?: "", body = a.strOrNull("notes") ?: "")); ok("Person added")
            },
            Action("track", "Log a value on a custom tracker (water, sleep hours, mood, anything). The tracker is created if it does not exist.", listOf(s("tracker", "Tracker name", true), num("value", "Number; for yes/no use 1 or 0; for duration, minutes", true), s("type", "Type for a new tracker", false, LifeLogic.trackerTypes), s("unit", "Unit for a new tracker, such as glasses"), s("date", "YYYY-MM-DD"), s("note", "Note")), true) { a ->
                val tr = named(LifeKind.TRACKER, a.str("tracker")) ?: life.put(LifeItem(kind = LifeKind.TRACKER, title = a.str("tracker"), tag = a.strOrNull("type") ?: "COUNT", extra = a.strOrNull("unit") ?: ""))
                life.put(LifeItem(kind = LifeKind.TRACK, ref = tr.id, day = day(a), amount = a.doubleOrNull("value") ?: 0.0, body = a.strOrNull("note") ?: "", title = tr.title)); ok("Tracked ${tr.title}")
            },
            Action("add_bad_habit", "Start a war on a habit the user wants to get rid of. Counts days clean from the start date.", listOf(s("name", "Habit", true), s("why", "Why it matters"), s("start_date", "Clean since YYYY-MM-DD; default today")), true) { a ->
                life.put(LifeItem(kind = LifeKind.BADHABIT, title = a.str("name"), body = a.strOrNull("why") ?: "", day = day(a, "start_date"), tag = "ACTIVE")); ok("War started on ${a.str("name")}")
            },
            Action("log_slip", "The user slipped on a habit they are breaking: the clean run restarts (the best run is kept).", listOf(s("habit", "Habit name", true), s("trigger", "What triggered it")), true) { a ->
                val h = named(LifeKind.BADHABIT, a.str("habit")) ?: throw IllegalArgumentException("No such habit")
                val run = LifeLogic.runDays(h)
                life.put(LifeItem(kind = LifeKind.SLIP, ref = h.id, at = System.currentTimeMillis(), day = LifeLogic.today(), body = a.strOrNull("trigger") ?: "", title = h.title))
                life.put(h.copy(day = LifeLogic.today(), amount = maxOf(h.amount, run.toDouble()), tag = "ACTIVE")); ok("Run of $run days ended; starting again")
            },
            Action("mark_habit_won", "The user has beaten a habit they were breaking.", listOf(s("habit", "Habit name", true)), true) { a ->
                val h = named(LifeKind.BADHABIT, a.str("habit")) ?: throw IllegalArgumentException("No such habit")
                life.put(h.copy(tag = "WON", amount = maxOf(h.amount, LifeLogic.runDays(h).toDouble()))); ok("${h.title} marked as beaten")
            },
            Action("add_quote", "Save a quote, optionally from a book.", listOf(s("text", "The quote", true), s("source", "Who said it or where from"), s("book", "Book title")), true) { a ->
                val bk = a.strOrNull("book")?.let { named(LifeKind.BOOK, it) ?: life.put(LifeItem(kind = LifeKind.BOOK, title = it, tag = "READING")) }
                life.put(LifeItem(kind = LifeKind.QUOTE, body = a.str("text"), title = a.strOrNull("source") ?: bk?.title ?: "", ref = bk?.id)); ok("Quote saved")
            },
            Action("add_book", "Add a book to read or being read.", listOf(s("title", "Title", true), s("author", "Author"), s("status", "TO_READ, READING or DONE", false, listOf("TO_READ", "READING", "DONE"))), true) { a ->
                life.put(LifeItem(kind = LifeKind.BOOK, title = a.str("title"), extra = a.strOrNull("author") ?: "", tag = a.strOrNull("status") ?: "TO_READ")); ok("Book added")
            },
            Action("add_find", "Save something found along the way (a video, article, place, book) with a short summary.", listOf(s("title", "Title", true), s("url", "Link"), s("summary", "A line or two"), s("category", "Videos, Articles, Places, Books or your own")), true) { a ->
                life.put(LifeItem(kind = LifeKind.FIND, title = a.str("title"), url = a.strOrNull("url") ?: "", body = a.strOrNull("summary") ?: "", tag = a.strOrNull("category") ?: "")); ok("Saved to collections")
            },
            Action("add_list_item", "Add to a list (Groceries, Things to watch, or your own). The list is created if needed.", listOf(s("list", "List name", true), s("item", "What to add", true)), true) { a ->
                if (life.items.value.none { it.kind == LifeKind.LISTNAME && it.title.equals(a.str("list"), true) }) life.put(LifeItem(kind = LifeKind.LISTNAME, title = a.str("list")))
                life.put(LifeItem(kind = LifeKind.LISTITEM, tag = a.str("list"), title = a.str("item"))); ok("Added to ${a.str("list")}")
            },
            Action("tick_list_item", "Tick off an item on a list.", listOf(s("item", "Item text", true)), true) { a ->
                val i = life.items.value.firstOrNull { it.kind == LifeKind.LISTITEM && !it.flag && it.title.contains(a.str("item"), true) } ?: throw IllegalArgumentException("No such item")
                life.put(i.copy(flag = true)); ok("Ticked ${i.title}")
            },
            Action("add_life_task", "Add a life task or reminder to the calendar. Not a study task.", listOf(s("title", "Task", true), s("date", "YYYY-MM-DD; default today"), s("time", "HH:MM start time"), Param("minutes", "integer", "Length in minutes"), s("repeat", "NONE, DAILY, WEEKLY, MONTHLY or YEARLY", false, LifeLogic.repeats)), true) { a ->
                val d = day(a)
                life.put(LifeItem(kind = LifeKind.TASK, title = a.str("title"), day = d, at = at(d, a.strOrNull("time")), amount = (a.intOrNull("minutes") ?: 0).toDouble(), tag = a.strOrNull("repeat") ?: "NONE")); ok("Task added")
            },
            Action("complete_life_task", "Tick off a life task.", listOf(s("title", "Task text", true)), true) { a ->
                val t = life.items.value.firstOrNull { it.kind == LifeKind.TASK && !it.flag && it.title.contains(a.str("title"), true) } ?: throw IllegalArgumentException("No such task")
                val next = if (t.tag != "NONE") t.day?.let { d -> LifeLogic.date(d).let { x -> when (t.tag) { "DAILY" -> x.plusDays(1); "WEEKLY" -> x.plusWeeks(1); "MONTHLY" -> x.plusMonths(1); else -> x.plusYears(1) }.toEpochDay() } } else null
                if (next != null) life.put(t.copy(day = next, at = t.at?.let { it + (next - t.day!!) * 86_400_000L })) else life.put(t.copy(flag = true))
                ok("Done: ${t.title}")
            },
            Action("add_life_goal", "Add a goal with a target number (for example save 50000, read 12 books).", listOf(s("title", "Goal", true), num("target", "Target number"), s("due_date", "YYYY-MM-DD"), s("unit", "Unit")), true) { a ->
                life.put(LifeItem(kind = LifeKind.GOAL, title = a.str("title"), amount = a.doubleOrNull("target") ?: 0.0, day = a.strOrNull("due_date")?.let { day(a, "due_date") }, extra = a.strOrNull("unit") ?: "")); ok("Goal added")
            },
            Action("goal_progress", "Set the progress of a goal.", listOf(s("title", "Goal", true), num("progress", "Progress so far", true)), true) { a ->
                val g = named(LifeKind.GOAL, a.str("title")) ?: throw IllegalArgumentException("No such goal")
                val p = a.doubleOrNull("progress") ?: 0.0
                life.put(g.copy(amount2 = p, flag = g.amount > 0 && p >= g.amount)); ok("${g.title}: ${LifeLogic.money(p)} of ${LifeLogic.money(g.amount)}")
            },
        )
    }
}
