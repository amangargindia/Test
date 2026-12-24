package app.focusproject.life

import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.time.LocalTime

/**
 * Quick add: one line in plain words becomes the right thing in Life. Common phrases are read on the phone; the AI is
 * asked only for the rest. Nothing is saved until the user has seen the drafts.
 */
object LifeQuick {
    /** One thing to save. Exactly one of [item], [tx] and [journal] is set; [made] is what [item] goes into when that is new too: a tracker, a notebook. */
    data class Draft(val label: String, val detail: String, val item: LifeItem? = null, val tx: MoneyTx? = null, val journal: String? = null, val day: Long = LifeLogic.today(), val made: LifeItem? = null)

    private val number = "(?:rs\\.?|inr|usd|₹|\\$|€|£)?\\s*(\\d[\\d,]*(?:\\.\\d+)?)(k)?\\s*(?:rs\\.?|rupees|inr|dollars|euros|bucks)?"
    private val spent = Regex("^(?:i\\s+)?(?:spent|paid|bought|spend|pay)\\s+$number\\s*(?:on|for|to|at)?\\s*(.*)$", RegexOption.IGNORE_CASE)
    private val got = Regex("^(?:i\\s+)?(?:got|received|earned|was paid)\\s+$number\\s*(?:from|for|as)?\\s*(.*)$", RegexOption.IGNORE_CASE)
    private val first = Regex("^$number\\s+(?:on|for)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val plain = Regex("^([\\p{L}@][\\p{L}\\p{N} @'&-]*?)\\s+$number$", RegexOption.IGNORE_CASE)
    private val journal = Regex("^(?:journal|diary|note to self|dear diary)\\s*[:,-]?\\s+(.+)$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    /** "note: ...", "note in Work: ...", "note buy milk"; not "note-taking". */
    private val noted = Regex("^(?:new\\s+)?note(?:\\s+in\\s+(?:my\\s+)?(\\p{L}[^:\\n]{0,60}?)(?:\\s+notebook)?\\s*:|\\s*:|\\s*[,-](?=\\s)|\\s)\\s*(\\S.*)$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val quote = Regex("^quote\\s*[:,-]?\\s+(.+?)(?:\\s+(?:by|-|from)\\s+([^,.]+))?$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val task = Regex("^(?:remind me to|remember to|todo|to do|task)\\s*[:,-]?\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val event = Regex("^(?:event|meeting|meet|breakfast|lunch|dinner|coffee|appointment|call|exam|interview|flight|train|party|dentist|doctor)\\b.+$", RegexOption.IGNORE_CASE)
    /** Words that tell what happened, or how it is, rather than what is planned. */
    private val told = Regex("^(?:i|we|he|she|they|it|my|the|today|yesterday)\\b|\\b(?:was|were|did|had|went|felt|woke|am|is|are|have|has)\\b", RegexOption.IGNORE_CASE)
    /** A number after one of these is a time, a page or a day, not a price. */
    private val notPrice = Regex("(?:^|\\s)(?:at|on|by|in|to|from|till|until|around|about|before|after|of|page|chapter|day|unit|level|number|no|room)$", RegexOption.IGNORE_CASE)
    private val dayWords = Regex("\\b(?:day before yesterday|yesterday|today|tomorrow|tonight|on \\d{1,2}(?:st|nd|rd|th)? [a-z]+|(?:on|last|next) (?:mon|tues|wednes|thurs|fri|satur|sun)day)\\b", RegexOption.IGNORE_CASE)
    private val spaces = Regex("\\s+")
    private fun undated(x: String) = x.replace(dayWords, "").replace(spaces, " ").trim(' ', ',', '.')

    /** What was done, and the names a tracker for it may have. */
    private val verbs = mapOf("slept" to "sleep", "walked" to "walk", "ran" to "run", "read" to "read", "drank" to "water", "meditated" to "meditat", "studied" to "stud", "cycled" to "cycl", "swam" to "swim", "weighed" to "weigh", "exercised" to "exercis", "worked out" to "workout")
    private val hours = Regex("^(\\d+(?:\\.\\d+)?)\\s*(?:hours?|hrs?|h)\\s*(?:and\\s+)?(\\d{1,2})?\\s*(?:minutes?|mins?|m)?$", RegexOption.IGNORE_CASE)
    private val amount = Regex("^(\\d+(?:\\.\\d+)?)\\s*\\p{L}*(?:\\s+of\\s+\\p{L}+)?$")

    /** "7 h 30", "45 min", "3 glasses": how much that is for tracker [t]. Null when it is not an amount. */
    private fun much(t: LifeItem, x: String): Double? = hours.find(x.trim())?.let { m -> val h = m.groupValues[1].toDouble() + (m.groupValues[2].toDoubleOrNull() ?: 0.0) / 60; if (t.tag == "DURATION" || t.tag == "TIME") Math.round(h * 60).toDouble() else Math.round(h * 100) / 100.0 }
        ?: amount.find(x.trim())?.groupValues?.get(1)?.toDoubleOrNull()

    /** Something counted in a tracker: "water 3", "slept 7 h 30", "did 20 push-ups", "did yoga". */
    private fun tracked(s: String, trackers: List<LifeItem>): Pair<LifeItem, Double>? {
        trackers.forEach { t ->
            // This runs at every letter; a pattern is only built for a tracker the line names.
            if (!s.contains(t.title, true)) return@forEach
            val name = Regex.escape(t.title); val unit = t.extra.takeIf { it.isNotBlank() }?.let { Regex.escape(it.trimEnd('s')) + "s?" } ?: "\\p{L}*"
            Regex("^(?:i\\s+)?$name\\s*[:=]?\\s*(?:for\\s+)?(\\d.*)$", RegexOption.IGNORE_CASE).find(s)?.let { m -> much(t, m.groupValues[1])?.let { return t to it } }
            Regex("^(?:i\\s+)?(?:drank|ate|did|walked|ran|read|slept|logged)?\\s*(\\d+(?:\\.\\d+)?)\\s*(?:$unit)\\s*(?:of\\s+)?$name$", RegexOption.IGNORE_CASE).find(s)?.let { m -> m.groupValues[1].toDoubleOrNull()?.let { return t to it } }
            if (t.tag == "YESNO" && Regex("^(?:i\\s+)?(?:did\\s+(?:my\\s+|the\\s+)?$name|$name\\s+done)$", RegexOption.IGNORE_CASE).matches(s)) return t to 1.0
        }
        verbs.forEach { (did, stem) ->
            if (!s.contains(did, true)) return@forEach
            val m = Patterns.anyCase("^(?:i\\s+)?$did\\s+(?:for\\s+)?(\\d.*)$").find(s) ?: return@forEach
            val t = trackers.firstOrNull { x -> x.title.split(' ', '-').any { it.startsWith(stem, true) } } ?: return@forEach
            much(t, m.groupValues[1])?.let { return t to it }
        }
        return null
    }

    /** Reads what it can without the AI. Null when the line is not one of the known forms. */
    fun local(line: String, items: List<LifeItem>, tx: List<MoneyTx>, today: LocalDate = LocalDate.now()): Draft? = try { read(line, items, tx, today) } catch (e: RuntimeException) { null }

    internal fun read(line: String, items: List<LifeItem>, tx: List<MoneyTx>, today: LocalDate): Draft? {
        val s = line.trim().trimEnd('.'); if (s.isBlank()) return null
        journal.find(s)?.let { return Draft("Journal", it.groupValues[1].trim(), journal = it.groupValues[1].trim(), day = today.toEpochDay()) }
        noted.find(s)?.let { m -> return note("", m.groupValues[2].trim(), m.groupValues[1], items) }
        quote.find(s)?.let { m -> return Draft("Quote", m.groupValues[1], item = LifeItem(kind = LifeKind.QUOTE, body = m.groupValues[1].trim('"', ' ', '\u201C', '\u201D'), title = m.groupValues[2].trim())) }
        val day = LifeDates.parse(s, today)?.takeIf { it.from == it.to }?.from ?: today.toEpochDay()
        val wallet = items.firstOrNull { it.kind == LifeKind.WALLET && !it.flag } ?: items.firstOrNull { it.kind == LifeKind.WALLET }
        fun money(kind: String, amount: String, k: String, rest: String): Draft? {
            val v = (LifeLogic.parseAmount(amount) ?: return null) * if (k.isNotEmpty()) 1000 else 1
            if (v <= 0 || !v.isFinite() || wallet == null) return null
            val note = undated(rest)
            val who = if ('@' !in note) "" else LifePeople.find(note, LifePeople.people(items)).map { it.person?.title ?: it.name }.distinct().joinToString(", ")
            val every = items.filter { it.kind == LifeKind.CATEGORY }; val cats = every.filter { it.tag == kind }
            val cat = LifeLogic.guessCategory(note, kind, tx) ?: cats.firstOrNull { c -> note.split(' ').any { w -> w.length > 3 && c.title.contains(w, true) } }?.id
            val w = items.firstOrNull { x -> x.kind == LifeKind.WALLET && note.contains(x.title, true) && Regex("\\b(?:from|with|by|using)\\s+${Regex.escape(x.title)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(note) } ?: wallet
            return Draft(if (kind == Tx.INCOME) "Income" else "Expense", LifeLogic.money(v) + (if (note.isBlank()) "" else ", $note") + "  ·  " + (LifeLogic.categoryPath(every.associateBy { it.id }, cat).ifBlank { "no category" }) + "  ·  ${w.title}  ·  ${LifeLogic.dayLabel(day)}",
                tx = MoneyTx(kind = kind, walletId = w.id, categoryId = cat, amount = v, day = day, note = note, person = who), day = day)
        }
        spent.find(s)?.let { m -> money(Tx.EXPENSE, m.groupValues[1], m.groupValues[2], m.groupValues[3])?.let { return it } }
        got.find(s)?.let { m -> money(Tx.INCOME, m.groupValues[1], m.groupValues[2], m.groupValues[3])?.let { return it } }
        first.find(s)?.let { m -> money(Tx.EXPENSE, m.groupValues[1], m.groupValues[2], m.groupValues[3])?.let { return it } }
        /** An event or a task with everything its words say: the day, the time, how long, where, how often, when to remind. */
        fun plan(p: LifeWhen.Plan, kind: String): Draft {
            val title = p.title.replaceFirstChar { it.uppercase() }; val on = p.day ?: today.toEpochDay()
            val item = LifePlan.set(LifeItem(kind = kind, title = title), kind, on, p.time, p.minutes ?: 0, LifePlan(p.place, listOfNotNull(p.remind), p.rule ?: "NONE", p.endDay, p.until))
            return Draft(if (kind == LifeKind.EVENT) "Event" else "Task", "$title  ·  ${LifeWhen.say(p.copy(day = on))}", item = item, day = on)
        }
        task.find(s)?.let { m -> return plan(LifeWhen.parse(m.groupValues[1], today), LifeKind.TASK).takeIf { it.item!!.title.isNotBlank() } }
        tracked(undated(s), items.filter { it.kind == LifeKind.TRACKER })?.let { (t, v) ->
            return Draft("Tracker", "${t.title}: ${LifeLogic.trackerValue(t, v)}  ·  ${LifeLogic.dayLabel(day)}", item = LifeItem(kind = LifeKind.TRACK, ref = t.id, title = t.title, day = day, amount = v), day = day)
        }
        val p = LifeWhen.parse(s, today)
        if (event.matches(s) && (p.time != null || p.saidDay) && p.title.isNotBlank()) return plan(p, LifeKind.EVENT)
        if (!told.containsMatchIn(s)) plain.find(s)?.let { m -> if (!notPrice.containsMatchIn(m.groupValues[1].trim()) && items.any { it.kind == LifeKind.CATEGORY }) money(Tx.EXPENSE, m.groupValues[2], m.groupValues[3], m.groupValues[1])?.let { return it } }
        // "Submit the form by Friday", "Haircut tomorrow at 5": clearly about a day to come, and not a line of a journal.
        if (p.saidDay && p.title.isNotBlank() && s.length <= 120 && !told.containsMatchIn(s) && (p.day!! > today.toEpochDay() || (p.day == today.toEpochDay() && p.time != null))) return plan(p, if (p.time != null) LifeKind.EVENT else LifeKind.TASK)
        return null
    }

    /** A note for a notebook by its name: the one that is meant, or a new one. */
    private fun note(title: String, text: String, book: String, items: List<LifeItem>): Draft {
        val b = LifeNotes.named(items, book); val new = if (b == null && book.isNotBlank()) LifeItem(kind = LifeKind.NOTEBOOK, title = book.trim().replaceFirstChar { it.uppercase() }, amount2 = LifeNotes.nextColor(LifeNotes.books(items)).toDouble(), extra = LifeNotes.COVERS[0]) else null
        val item = LifeItem(kind = LifeKind.NOTE, title = title, body = text, ref = (b ?: new)?.id)
        return Draft("Note", LifeNotes.name(item) + ((b ?: new)?.let { "  \u00B7  ${it.title}" + if (new != null) " (new notebook)" else "" } ?: ""), item = item, made = new)
    }

    /** Splits "spent 300 on lunch and slept 7 h" style lines only at new lines and semicolons, where it is certain. What is under "note:" is all of that note. */
    fun lines(text: String): List<String> = if (noted.matches(text.trim()) && !journal.matches(text.trim())) listOf(text.trim()) else text.split('\n', ';').map { it.trim() }.filter { it.isNotEmpty() }

    /** A draft from the AI's answer (see LifeAi.quick). */
    fun fromAi(o: JsonObject, items: List<LifeItem>, tx: List<MoneyTx>): Draft? {
        fun s(k: String) = o[k]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }?.trim().orEmpty()
        fun n(k: String) = s(k).toDoubleOrNull()?.takeIf { it.isFinite() }
        val day = runCatching { LocalDate.parse(s("date")).toEpochDay() }.getOrDefault(LifeLogic.today())
        val time = runCatching { LocalTime.parse(s("time")) }.getOrNull()
        val title = s("title"); val body = s("text")
        fun named(kind: String, name: String) = items.filter { it.kind == kind }.let { l -> l.firstOrNull { it.title.equals(name, true) } ?: l.firstOrNull { name.length > 2 && it.title.contains(name, true) } }
        return when (s("type")) {
            "expense", "income" -> {
                val kind = if (s("type") == "income") Tx.INCOME else Tx.EXPENSE
                val v = n("amount")?.takeIf { it > 0 } ?: return null
                val w = named(LifeKind.WALLET, s("wallet")) ?: items.firstOrNull { it.kind == LifeKind.WALLET } ?: return null
                val note = title.ifBlank { body }
                val cat = items.firstOrNull { it.kind == LifeKind.CATEGORY && it.tag == kind && it.title.equals(s("category"), true) }?.id ?: LifeLogic.guessCategory(note, kind, tx)
                Draft(if (kind == Tx.INCOME) "Income" else "Expense", "${LifeLogic.money(v)}, $note  ·  ${LifeLogic.categoryPath(items.associateBy { it.id }, cat).ifBlank { "no category" }}  ·  ${w.title}  ·  ${LifeLogic.dayLabel(day)}",
                    tx = MoneyTx(kind = kind, walletId = w.id, categoryId = cat, amount = v, day = day, note = note, person = s("person"), avoidable = s("avoidable") == "true", waste = s("waste") == "true"), day = day)
            }
            "journal" -> body.ifBlank { title }.takeIf { it.isNotBlank() }?.let { Draft("Journal", it, journal = it, day = day) }
            "task", "event" -> title.takeIf { it.isNotBlank() }?.let {
                val kind = if (s("type") == "event") LifeKind.EVENT else LifeKind.TASK
                Draft(if (kind == LifeKind.EVENT) "Event" else "Task", "$it  ·  ${LifeLogic.dayLabel(day)}" + (time?.let { t -> " $t" } ?: ""),
                    item = LifePlan.set(LifeItem(kind = kind, title = it, body = body), kind, day, time, n("minutes")?.toInt()?.coerceIn(0, 1440) ?: 0, LifePlan()), day = day)
            }
            "track" -> {
                val v = n("amount") ?: return null
                val t = named(LifeKind.TRACKER, title); val made = if (t == null && title.isNotBlank()) LifeItem(kind = LifeKind.TRACKER, title = title, tag = "COUNT", extra = s("unit")) else null
                val tr = t ?: made ?: return null
                Draft("Tracker", "${tr.title}: ${LifeLogic.trackerValue(tr, v)}" + (if (made != null) " (new tracker)" else "") + "  ·  ${LifeLogic.dayLabel(day)}", item = LifeItem(kind = LifeKind.TRACK, ref = tr.id, title = tr.title, day = day, amount = v, body = body), day = day, made = made)
            }
            "quote" -> body.ifBlank { title }.takeIf { it.isNotBlank() }?.let { Draft("Quote", it, item = LifeItem(kind = LifeKind.QUOTE, body = it, title = if (body.isBlank()) "" else title)) }
            "note" -> if (title.isBlank() && body.isBlank()) null else note(if (body.isBlank()) "" else title, body.ifBlank { title }, s("notebook"), items)
            "person" -> title.takeIf { it.isNotBlank() }?.let { Draft("Person", it, item = LifeItem(kind = LifeKind.PERSON, title = it, body = body)) }
            "list_item" -> title.takeIf { it.isNotBlank() }?.let { val list = s("list").ifBlank { "Groceries" }; Draft("List", "$it  ·  $list", item = LifeItem(kind = LifeKind.LISTITEM, title = it, tag = list)) }
            "find" -> title.takeIf { it.isNotBlank() }?.let { Draft("Find", it, item = LifeItem(kind = LifeKind.FIND, title = it, body = body, url = s("url"), tag = s("category"))) }
            else -> null
        }
    }
}
