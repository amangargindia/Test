package app.focusproject.life

import app.focusproject.data.newId
import app.focusproject.FocusApp
import app.focusproject.api.Actions
import app.focusproject.api.Actions.Action
import app.focusproject.api.Actions.Param
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate

/**
 * What an AI (the in-app assistant, REST, MCP) can do in the Life project. It is a separate project from the one the
 * user is working in: these actions never touch Project/Phase/Habit/Task. Nothing here deletes anything.
 */
object LifeActions {
    private fun s(n: String, d: String, req: Boolean = false, enum: List<String>? = null) = Param(n, "string", d, req, enum)
    private fun num(n: String, d: String, req: Boolean = false) = Param(n, "number", d, req)
    private fun b(n: String, d: String) = Param(n, "boolean", d)
    private fun ok(msg: String) = buildJsonObject { put("ok", true); put("message", msg) }

    /** A date the AI gave, or today when it gave none. One that cannot be read is refused: saving it as today would be wrong without anyone noticing. */
    internal fun day(text: String?, today: LocalDate = LocalDate.now()): Long {
        val t = text?.trim().orEmpty(); if (t.isEmpty()) return today.toEpochDay()
        return runCatching { LocalDate.parse(t.take(10)).toEpochDay() }.getOrNull() ?: LifeWhen.parse(t, today).day ?: throw IllegalArgumentException("\"$t\" is not a date. Use YYYY-MM-DD.")
    }
    private fun day(a: Actions.Args, name: String = "date"): Long = day(a.strOrNull(name))

    private val CLOCK = Regex("^(\\d{1,2})(?:[:.](\\d{2}))?(?::\\d{2})?\\s*(am|pm)?$", RegexOption.IGNORE_CASE)
    /** "09:30", "9:30" and "9:30 pm" are all times; anything else is refused. */
    internal fun at(d: Long, time: String?): Long? {
        val t = time?.trim().orEmpty(); if (t.isEmpty()) return null
        val m = CLOCK.find(t); val half = m?.groupValues?.get(3)?.lowercase().orEmpty(); var h = m?.groupValues?.get(1)?.toInt() ?: -1; val min = m?.groupValues?.get(2)?.toIntOrNull() ?: 0
        if (half.isNotEmpty() && h in 1..12) h = h % 12 + if (half == "pm") 12 else 0
        require(h in 0..23 && min in 0..59) { "\"$t\" is not a time. Use HH:MM." }
        return LocalDate.ofEpochDay(d).atTime(h, min).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    /** An amount of money: there must be one, and more than nothing. */
    private fun money(a: Actions.Args, name: String = "amount"): Double = (a.doubleOrNull(name) ?: 0.0).also { require(it > 0) { "The $name must be more than zero" } }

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
        val items = life.itemsNow(); val tx = life.txNow()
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
            LifeNotes.books(items).takeIf { it.isNotEmpty() }?.let { l -> appendLine("Notebooks: " + l.take(20).joinToString("; ") { it.title }) }
            val j = items.firstOrNull { it.kind == LifeKind.JOURNAL && it.day == today }
            appendLine(if (j != null) "Journal: written today." else "Journal: nothing written today.")
        }.ifBlank { "Life is empty." }
    }

    fun build(app: FocusApp): List<Action> {
        val life = app.life
        // Read afresh each time: several actions can follow each other faster than the screens' own list does.
        suspend fun all(kind: String): List<LifeItem> = app.db.life().ofKind(kind)
        suspend fun named(kind: String, name: String): LifeItem? =
            all(kind).let { l -> l.firstOrNull { LifeText.plain(it.title).equals(name.trim(), true) } ?: l.firstOrNull { LifeText.plain(it.title).contains(name.trim(), true) } }

        suspend fun noteNamed(name: String): LifeItem { val n = name.trim(); val l = all(LifeKind.NOTE)
            return l.firstOrNull { it.id == n } ?: l.firstOrNull { LifeNotes.name(it).equals(n, true) } ?: l.filter { n.length > 2 && LifeNotes.name(it).contains(n, true) }.maxByOrNull { it.updatedAt } ?: error("No note \"$n\"") }

        return listOf(
            Action("life_overview", "Start here for anything about the user's Life project (money, journal, birthdays, bills, trackers, habits to break). Life is separate from the study projects.", emptyList(), false) {
                buildJsonObject { put("summary", summary(app)) }
            },
            Action("day_summary", "Everything in Life for one day: journal, money, tasks, trackers, slips, bills, birthdays. Defaults to today.", listOf(s("date", "yyyy-MM-dd, default today", false)), false) { a ->
                val d = day(a)
                val sm = LifeDay.build(life.itemsNow(), life.txNow(), d)
                buildJsonObject {
                    put("date", LocalDate.ofEpochDay(d).toString())
                    put("journal", sm.journal?.body ?: ""); put("spent", sm.spent); put("earned", sm.earned)
                    put("transactions", sm.tx.size); put("tasks", sm.tasks.joinToString("; ") { (if (it.flag) "[done] " else "") + it.title })
                    put("tracked", sm.tracks.joinToString("; ") { it.title + " " + LifeLogic.money(it.amount) }); put("slips", sm.slips.size)
                    put("facts", LifeDay.line(sm))
                }
            },
            Action("life_search", "Search everything in Life (journal, notes, people, quotes, finds, lists, tasks, bills, transactions). Passwords are never searched.", listOf(s("query", "Words to look for", true)), false) { a ->
                val (items, tx) = life.search(a.str("query"))
                buildJsonObject {
                    put("items", buildJsonArray { items.take(40).forEach { add(brief(it)) } })
                    put("transactions", buildJsonArray { tx.take(30).forEach { t -> add(buildJsonObject { put("date", LocalDate.ofEpochDay(t.day).toString()); put("kind", t.kind); put("amount", t.amount); put("note", t.note) }) } })
                }
            },
            Action("list_life", "List Life items of one kind, newest first.", listOf(s("kind", "Kind", true, LifeKind.searchable + listOf(LifeKind.WALLET, LifeKind.CATEGORY, LifeKind.BUDGET, LifeKind.TRACK, LifeKind.SLIP, LifeKind.LISTNAME)), Param("limit", "integer", "Maximum, default 50")), false) { a ->
                buildJsonObject { put("items", buildJsonArray { all(a.str("kind").also { require(it != LifeKind.PASSWORD && it != LifeKind.DOC) { "The vault is not read" } }).take(a.intOrNull("limit") ?: 50).forEach { add(brief(it)) } }) }
            },
            Action("money_summary", "Income, spending by category and balances for a period.", listOf(s("period", "WEEK, MONTH or YEAR", false, listOf("WEEK", "MONTH", "YEAR")), s("date", "A date inside the period, YYYY-MM-DD; default today")), false) { a ->
                val anchor = LocalDate.ofEpochDay(day(a)); val (f, to) = LifeLogic.period(a.strOrNull("period") ?: "MONTH", anchor)
                val cats = all(LifeKind.CATEGORY).associateBy { it.id }; val tx = life.txNow()
                val inRange = tx.filter { it.day in f..to && !it.excluded }
                buildJsonObject {
                    put("from", LocalDate.ofEpochDay(f).toString()); put("to", LocalDate.ofEpochDay(to).toString())
                    put("spent", LifeLogic.spent(tx, null, f, to)); put("income", LifeLogic.income(tx, f, to))
                    put("by_category", buildJsonArray {
                        inRange.filter { it.kind == Tx.EXPENSE }.groupBy { cats[it.categoryId]?.let { c -> cats[c.ref]?.title ?: c.title } ?: "Uncategorised" }
                            .map { it.key to it.value.sumOf { t -> t.amount } }.sortedByDescending { it.second }.forEach { (n, v) -> add(buildJsonObject { put("category", n); put("amount", v) }) }
                    })
                    put("wallets", buildJsonArray { all(LifeKind.WALLET).forEach { w -> add(buildJsonObject { put("name", w.title); put("balance", LifeLogic.balance(w, tx)) }) } })
                }
            },
            Action("log_expense", "Log money spent. Use the category names the user has (see list_life kind=category); a close match is fine.", listOf(num("amount", "Amount", true), s("category", "Category name"), s("wallet", "Wallet name; default the first"), s("note", "What it was"), s("date", "YYYY-MM-DD; default today"), s("person", "Who it involved"), s("event", "Event or trip tag"), b("avoidable", "True if the user says it could have been avoided"), b("waste", "True if the user calls it wasted money")), true) { a ->
                ok("Logged " + life.logMoney(Tx.EXPENSE, a.doubleOrNull("amount") ?: 0.0, a.strOrNull("category"), a.strOrNull("wallet"), a.strOrNull("note") ?: "", day(a), a.strOrNull("person") ?: "", a.strOrNull("event") ?: "", a.boolOrNull("avoidable") ?: false, a.boolOrNull("waste") ?: false))
            },
            Action("log_income", "Log money received.", listOf(num("amount", "Amount", true), s("category", "Income category, such as Salary"), s("wallet", "Wallet name"), s("note", "What it was"), s("date", "YYYY-MM-DD; default today"), s("person", "From whom")), true) { a ->
                ok("Logged " + life.logMoney(Tx.INCOME, a.doubleOrNull("amount") ?: 0.0, a.strOrNull("category"), a.strOrNull("wallet"), a.strOrNull("note") ?: "", day(a), a.strOrNull("person") ?: ""))
            },
            Action("transfer_money", "Move money between two wallets.", listOf(num("amount", "Amount", true), s("from_wallet", "Wallet it leaves", true), s("to_wallet", "Wallet it goes to", true), s("date", "YYYY-MM-DD")), true) { a ->
                val from = life.walletNamed(a.str("from_wallet")); val to = life.walletNamed(a.str("to_wallet"))
                require(from != null && to != null && from.id != to.id) { "Two different wallets are needed" }
                val amt = money(a); life.putTx(MoneyTx(kind = Tx.TRANSFER, walletId = from.id, toWalletId = to.id, amount = amt, day = day(a)))
                ok("Moved ${LifeLogic.money(amt)} from ${from.title} to ${to.title}")
            },
            Action("add_wallet", "Add a wallet (cash, bank account, card, savings).", listOf(s("name", "Name", true), num("opening_balance", "Balance now"), s("currency", "Currency code, default INR")), true) { a ->
                life.put(LifeItem(kind = LifeKind.WALLET, title = a.str("name"), amount = a.doubleOrNull("opening_balance") ?: 0.0, extra = a.strOrNull("currency") ?: "INR")); ok("Wallet added")
            },
            Action("set_budget", "Set a spending limit for a category or overall.", listOf(num("amount", "Limit", true), s("category", "Category name; leave out for overall"), s("period", "WEEK or MONTH", false, listOf("WEEK", "MONTH"))), true) { a ->
                val c = a.strOrNull("category")?.let { life.categoryNamed(it, Tx.EXPENSE) }
                life.put(LifeItem(kind = LifeKind.BUDGET, ref = c?.id, amount = money(a), tag = a.strOrNull("period") ?: "MONTH", title = c?.title ?: "Overall")); ok("Budget set")
            },
            Action("add_bill", "Add a bill or a repeating payment or income (rent, subscription, salary).", listOf(s("title", "Name", true), num("amount", "Amount", true), s("due_date", "Next due date YYYY-MM-DD", true), s("repeat", "NONE, WEEKLY, MONTHLY or YEARLY", false, listOf("NONE", "WEEKLY", "MONTHLY", "YEARLY")), b("income", "True for money coming in"), s("category", "Category name"), s("wallet", "Wallet name")), true) { a ->
                val inc = a.boolOrNull("income") ?: false
                val c = a.strOrNull("category")?.let { life.categoryNamed(it, if (inc) Tx.INCOME else Tx.EXPENSE) }
                life.put(LifeItem(kind = LifeKind.BILL, title = a.str("title"), amount = money(a), day = day(a, "due_date"), tag = a.strOrNull("repeat") ?: "NONE", flag = inc, ref = life.walletNamed(a.strOrNull("wallet"))?.id, extra = c?.id ?: "")); ok("Bill added")
            },
            Action("pay_bill", "Mark a bill or subscription as paid today: logs the transaction and moves it to its next due date.", listOf(s("title", "Bill or subscription name", true)), true) { a ->
                val bill = named(LifeKind.BILL, a.str("title")) ?: named(LifeKind.SUBSCRIPTION, a.str("title")) ?: throw IllegalArgumentException("No bill or subscription with that name")
                ok(if (life.payBill(bill)) "Paid ${bill.title}" else "${bill.title} had been paid already")
            },
            Action("add_subscription", "Track a subscription (streaming, app, gym, cloud storage): what it costs and when it renews.", listOf(s("title", "Name", true), num("amount", "Price each time", true), s("renews_on", "Next charge YYYY-MM-DD", true), s("repeat", "Default MONTHLY", false, listOf("WEEKLY", "MONTHLY", "QUARTERLY", "YEARLY")), s("trial_ends", "End of a free trial, YYYY-MM-DD"), s("category", "Category name"), s("wallet", "Wallet name")), true) { a ->
                life.put(LifeItem(kind = LifeKind.SUBSCRIPTION, title = a.str("title"), amount = money(a), day = day(a, "renews_on"), tag = a.strOrNull("repeat") ?: "MONTHLY", at = a.strOrNull("trial_ends")?.let { LifeLogic.startOf(day(a, "trial_ends")) },
                    ref = life.walletNamed(a.strOrNull("wallet"))?.id, extra = a.strOrNull("category")?.let { life.categoryNamed(it, Tx.EXPENSE)?.id } ?: "")); ok("Subscription added")
            },
            Action("start_time_tracker", "Start the stopwatch of a time tracker (reading, gaming, commute). Makes the tracker if there is none with that name. Stops any other that runs.", listOf(s("name", "Tracker name", true)), true) { a ->
                val t = all(LifeKind.TRACKER).filter { it.tag == "TIME" }.firstOrNull { it.title.equals(a.str("name").trim(), true) } ?: life.put(LifeItem(kind = LifeKind.TRACKER, title = a.str("name").trim(), tag = "TIME"))
                life.startTime(t); ok("Started ${t.title}")
            },
            Action("stop_time_tracker", "Stop the running time tracker and keep its time.", emptyList(), true) { life.stopTime()?.let { ok("Stopped ${it.title} after ${LifeLogic.minutes(it.amount.toLong())}") } ?: ok("No time tracker is running") },
            Action("log_war", "Add a log to a habit the user is at war with: an urge, a time they resisted, or a note. For a slip use the slip action.", listOf(s("habit", "Habit name", true), s("type", "What happened", true, listOf("URGE", "WIN", "NOTE")), num("strength", "1 to 5"), s("text", "What was going on")), true) { a ->
                val h = named(LifeKind.BADHABIT, a.str("habit")) ?: throw IllegalArgumentException("No such habit in war mode")
                life.put(LifeItem(kind = LifeKind.WARLOG, ref = h.id, title = h.title, tag = a.str("type"), amount = (a.doubleOrNull("strength") ?: 0.0).coerceIn(0.0, 5.0), body = a.strOrNull("text") ?: "", day = LifeLogic.today(), at = System.currentTimeMillis())); ok("Logged for ${h.title}, ${LifeLogic.runDays(h)} clean days")
            },
            Action("life_recall", "Find what the user has written or logged about something, by meaning as well as words, with totals counted by the app for the time named in the question. Use it for questions about their past: \"when did I last meet Asha\", \"how was March\". Better than life_search for questions.", listOf(s("question", "The question, with any time it names", true)), false) { a ->
                val range = LifeDates.parse(a.str("question")); val hits = app.lifeIndex.search(a.str("question"), 14, range)
                buildJsonObject {
                    put("totals", LifeIndex.totals(range ?: LifeDates.lastDays(30), life.itemsNow(), life.txNow()))
                    put("passages", buildJsonArray { hits.forEach { h -> add(buildJsonObject { h.day?.let { put("date", LocalDate.ofEpochDay(it).toString()) }; put("kind", h.kind); put("text", h.text.take(900)) }) } })
                }
            },
            Action("add_debt", "Record money the user owes (OWE) or is owed (OWED) by a person.", listOf(s("person", "Who", true), num("amount", "Amount", true), s("direction", "OWE = the user owes them; OWED = they owe the user", true, listOf("OWE", "OWED")), s("note", "Note")), true) { a ->
                life.put(LifeItem(kind = LifeKind.DEBT, title = a.str("person"), amount = money(a), tag = a.str("direction"), body = a.strOrNull("note") ?: "", day = LifeLogic.today())); ok("Debt recorded")
            },
            Action("repay_debt", "Log a repayment against a debt.", listOf(s("person", "Who", true), num("amount", "Amount", true), s("wallet", "Wallet")), true) { a ->
                val d = all(LifeKind.DEBT).firstOrNull { !it.flag && it.title.contains(a.str("person"), true) } ?: throw IllegalArgumentException("No open debt with that person")
                val w = life.walletNamed(a.strOrNull("wallet"))!!; val amt = money(a)
                val left = life.repay(d, amt, w.id)
                ok(if (left <= 0.005) "Repayment logged. The debt is settled." else "Repayment logged. ${LifeLogic.money(left)} is still open.")
            },
            Action("journal_entry", "Write in the journal. If today already has an entry the text is added to it. Mention people as @Name so they can be found later.", listOf(s("text", "What to write", true), s("title", "Title for a new entry"), s("date", "YYYY-MM-DD; default today"), Param("mood", "integer", "1 (awful) to 5 (great)")), true) { a ->
                val d = day(a); life.addToJournal(d, a.str("text"), mood = a.intOrNull("mood")?.coerceIn(1, 5))
                a.strOrNull("title")?.let { t -> life.editEntry(d) { e -> if (e.title.isBlank()) e.copy(title = t.trim()) else e } }
                ok("Journal updated")
            },
            Action("list_notebooks", "The user's notebooks in Life, with how many notes are in each, and the names of the notes in one. These are general notes (ideas, plans, how things work), apart from the journal and from study notes.", listOf(s("notebook", "Name of one notebook, to list its notes")), false) { a ->
                val items = life.itemsNow(); val books = LifeNotes.books(items); val by = LifeNotes.byBook(items); val one = a.strOrNull("notebook")?.takeIf { it.isNotBlank() }?.let { LifeNotes.named(items, it) ?: error("No notebook \"$it\"") }
                fun line(n: LifeItem) = buildJsonObject { put("id", n.id); put("title", LifeNotes.name(n)); put("changed", LifeLogic.date(LifeLogic.dayOf(n.updatedAt)).toString()); if (n.flag) put("pinned", true) }
                buildJsonObject {
                    if (one == null) put("notebooks", buildJsonArray { books.forEach { b -> add(buildJsonObject { put("name", b.title); put("notes", by[b.id].orEmpty().size); if (b.body.isNotBlank()) put("about", b.body.take(200)); LifeNotes.belongs(b)?.let { put("belongs_to", "${it.sub} ${it.name}") } }) } })
                    put(if (one == null) "in_no_notebook" else "notes", buildJsonArray { LifeNotes.sort(by[one?.id].orEmpty(), "CHANGED").take(80).forEach { add(line(it)) } })
                }
            },
            Action("read_life_note", "Read a note in Life in full, by its title or id. Find it with life_recall, life_search or list_notebooks first.", listOf(s("note", "Title or id", true)), false) { a ->
                val n = noteNamed(a.str("note")); val items = life.itemsNow()
                buildJsonObject { put("id", n.id); put("title", LifeNotes.name(n)); items.firstOrNull { it.id == n.ref }?.let { put("notebook", it.title) }; put("text", LifeText.plain(n.body).take(20_000)) }
            },
            Action("write_life_note", "Write a new note in Life, or add to one that is there (the text goes under what is in it; nothing is ever replaced). Markdown: # headings, - lists, - [ ] things to do, @Name for people. For what happened today use journal_entry.", listOf(s("text", "What to write", true), s("title", "Title of a new note"), s("add_to", "Title or id of the note to add to"), s("notebook", "Notebook; made if there is none with that name"), b("pinned", "Keep it at the top")), true) { a ->
                val old = a.strOrNull("add_to")?.takeIf { it.isNotBlank() }?.let { noteNamed(it) }; val book = a.strOrNull("notebook")?.takeIf { it.isNotBlank() }?.let { life.notebookNamed(it) }
                val n = life.editNote(old?.id ?: newId()) { it.copy(title = it.title.ifBlank { a.strOrNull("title")?.trim().orEmpty() }, body = (it.body.trimEnd() + "\n\n" + a.str("text").trim()).trim(), ref = book?.id ?: it.ref, flag = it.flag || a.boolOrNull("pinned") == true) }
                ok((if (old == null) "Note \"${LifeNotes.name(n)}\" saved" else "Added to \"${LifeNotes.name(n)}\"") + (book?.let { " in ${it.title}" } ?: ""))
            },
            Action("move_life_note", "Put a note in another notebook (made if it is not there yet).", listOf(s("note", "Title or id", true), s("notebook", "Notebook name", true)), true) { a ->
                val n = noteNamed(a.str("note")); val b = life.notebookNamed(a.str("notebook")); life.moveNotes(listOf(n.id), b.id); ok("\"${LifeNotes.name(n)}\" is in ${b.title}")
            },
            Action("add_person", "Add a person, or complete one who is there already: birthday (YYYY-MM-DD, or --MM-DD when the year is unknown) and notes.", listOf(s("name", "Name", true), s("birthday", "Birthday"), s("notes", "Notes, gift ideas")), true) { a ->
                val born = a.strOrNull("birthday")?.trim().orEmpty(); require(born.isEmpty() || LifeLogic.birthday(LifeItem(kind = LifeKind.PERSON, extra = born)) != null) { "\"$born\" is not a birthday. Use YYYY-MM-DD or --MM-DD." }
                val p = life.personNamed(a.str("name")); val notes = a.strOrNull("notes")?.trim().orEmpty()
                life.put(p.copy(extra = born.ifEmpty { p.extra }, body = if (notes.isEmpty() || notes in p.body) p.body else (p.body.trimEnd() + "\n" + notes).trim())); ok("${p.title} is saved")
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
                // The list as it is called, whatever way it was typed this time: an item belongs to its list by name.
                val list = (all(LifeKind.LISTNAME).firstOrNull { it.title.equals(a.str("list").trim(), true) } ?: life.put(LifeItem(kind = LifeKind.LISTNAME, title = a.str("list").trim()))).title
                life.put(LifeItem(kind = LifeKind.LISTITEM, tag = list, title = a.str("item"))); ok("Added to $list")
            },
            Action("tick_list_item", "Tick off an item on a list.", listOf(s("item", "Item text", true)), true) { a ->
                val i = all(LifeKind.LISTITEM).firstOrNull { !it.flag && it.title.contains(a.str("item"), true) } ?: throw IllegalArgumentException("No such item")
                life.put(i.copy(flag = true)); ok("Ticked ${i.title}")
            },
            Action("add_life_task", "Add a life task or reminder to the calendar. Not a study task.", listOf(s("title", "Task", true), s("date", "YYYY-MM-DD; default today"), s("time", "HH:MM start time"), Param("minutes", "integer", "Length in minutes"), s("repeat", "NONE, DAILY, WEEKLY, MONTHLY or YEARLY", false, listOf("NONE", "DAILY", "WEEKDAYS", "WEEKLY", "BIWEEKLY", "MONTHLY", "YEARLY"))), true) { a ->
                val d = day(a)
                life.put(LifeItem(kind = LifeKind.TASK, title = a.str("title"), day = d, at = at(d, a.strOrNull("time")), amount = (a.intOrNull("minutes") ?: 0).toDouble(), tag = a.strOrNull("repeat") ?: "NONE")); ok("Task added")
            },
            Action("add_life_event", "Put an event in the calendar (an appointment, an exam, a trip), with a place, reminders, a repeat rule and a last day. Mention people as @Name.", listOf(s("title", "What it is", true), s("date", "YYYY-MM-DD", true), s("time", "HH:MM start; leave out for the whole day"), Param("minutes", "integer", "Length in minutes; left out: the usual length from the settings"), s("end_date", "Last day of something that takes several days, YYYY-MM-DD"), s("place", "Where"), Param("remind_minutes_before", "integer", "Reminder this many minutes before; left out: the usual one from the settings"), s("repeat", "Default NONE", false, listOf("NONE", "DAILY", "WEEKDAYS", "WEEKLY", "BIWEEKLY", "MONTHLY", "YEARLY"))), true) { a ->
                val d = day(a); val start = at(d, a.strOrNull("time")); val end = a.strOrNull("end_date")?.let { day(it) }; require(end == null || end >= d) { "The last day is before the first" }
                val plan = LifePlan(place = a.strOrNull("place")?.trim().orEmpty(), remind = listOfNotNull(a.intOrNull("remind_minutes_before")?.coerceIn(0, 40_320)), rule = a.strOrNull("repeat") ?: "NONE", endDay = end?.takeIf { it > d })
                life.put(LifePlan.defaults(LifeItem(kind = LifeKind.EVENT, title = a.str("title").trim(), day = d, at = start, amount = if (start == null) 0.0 else (a.intOrNull("minutes") ?: 0).coerceIn(0, 1440).toDouble(), tag = "0", extra = plan.json()), app.prefs.eventMinutes, app.prefs.eventRemind)); ok("Event added on ${LocalDate.ofEpochDay(d)}")
            },
            Action("life_agenda", "What is planned between two dates: events (repeats included), tasks, bills and renewals, birthdays. Use it before planning anything.", listOf(s("from", "YYYY-MM-DD, default today"), s("to", "YYYY-MM-DD, default a week later")), false) { a ->
                val f = day(a, "from"); val to = a.strOrNull("to")?.let { day(it) } ?: (f + 7); require(to in f..f + 366) { "At most a year, and the end after the start" }
                val index = DayIndex(life.itemsNow(), emptyList(), f, to)
                buildJsonObject {
                    put("days", buildJsonArray {
                        (f..to).forEach { d ->
                            val lines = index.on(d).filter { it.kind == LifeKind.EVENT || it.kind == LifeKind.TASK }.sortedBy { it.at ?: 0L }.map { i -> listOfNotNull(i.at?.let { TimeBlocks.at(it) }, if (i.kind == LifeKind.TASK) (if (i.flag) "task, done:" else "task:") else null, LifeText.plain(i.title), LifePlan.of(i).place.takeIf { it.isNotBlank() }?.let { "at $it" }).joinToString(" ") } +
                                LifeLogic.dues(index.on(d)).map { "${if (LifeLogic.isIncome(it)) "income due" else "to pay"}: ${it.title} ${LifeLogic.money(it.amount)}" } + index.birthdays[d].orEmpty().map { (p, age) -> "birthday: ${p.title}" + (age?.let { " turns $it" } ?: "") }
                            if (lines.isNotEmpty()) add(buildJsonObject { put("date", LocalDate.ofEpochDay(d).toString()); put("plans", buildJsonArray { lines.forEach { add(JsonPrimitive(it)) } }) })
                        }
                    })
                }
            },
            Action("complete_life_task", "Tick off a life task.", listOf(s("title", "Task text", true)), true) { a ->
                val t = all(LifeKind.TASK).firstOrNull { !it.flag && LifeText.plain(it.title).contains(a.str("title"), true) } ?: throw IllegalArgumentException("No such task")
                life.setDone(t, true)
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
