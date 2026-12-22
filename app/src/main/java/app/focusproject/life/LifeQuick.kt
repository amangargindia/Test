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
import java.time.ZoneId

/**
 * Quick add: one line in plain words becomes the right thing in Life. Common phrases are read on the phone; the AI is
 * asked only for the rest. Nothing is saved until the user has seen the drafts.
 */
object LifeQuick {
    /** One thing to save. Exactly one of [item], [tx] and [journal] is set. */
    data class Draft(val label: String, val detail: String, val item: LifeItem? = null, val tx: MoneyTx? = null, val journal: String? = null, val day: Long = LifeLogic.today(), val newTracker: LifeItem? = null)

    private val number = "(?:rs\\.?|inr|usd|₹|\\$|€|£)?\\s*(\\d[\\d,]*(?:\\.\\d+)?)(k)?\\s*(?:rs\\.?|rupees|inr|dollars|euros|bucks)?"
    private val spent = Regex("^(?:i\\s+)?(?:spent|paid|bought|spend|pay)\\s+$number\\s*(?:on|for|to|at)?\\s*(.*)$", RegexOption.IGNORE_CASE)
    private val got = Regex("^(?:i\\s+)?(?:got|received|earned|was paid)\\s+$number\\s*(?:from|for|as)?\\s*(.*)$", RegexOption.IGNORE_CASE)
    private val plain = Regex("^([\\p{L}@][\\p{L}\\p{N} @'&-]*?)\\s+$number$", RegexOption.IGNORE_CASE)
    private val journal = Regex("^(?:journal|diary|note to self|dear diary)\\s*[:,-]?\\s+(.+)$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val quote = Regex("^quote\\s*[:,-]?\\s+(.+?)(?:\\s+(?:by|-|from)\\s+([^,.]+))?$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val task = Regex("^(?:remind me to|remember to|todo|to do|task)\\s*[:,-]?\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val event = Regex("^(?:event|meeting|meet|lunch|dinner|appointment|call)\\b.+$", RegexOption.IGNORE_CASE)
    private val clock = Regex("\\b(?:at|@)\\s*(\\d{1,2}(?:[:.]\\d{2})?\\s*(?:am|pm)?)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)

    /** Reads what it can without the AI. Null when the line is not one of the known forms. */
    fun local(line: String, items: List<LifeItem>, tx: List<MoneyTx>, today: LocalDate = LocalDate.now()): Draft? {
        val s = line.trim().trimEnd('.'); if (s.isBlank()) return null
        journal.find(s)?.let { return Draft("Journal", it.groupValues[1].trim(), journal = it.groupValues[1].trim(), day = today.toEpochDay()) }
        quote.find(s)?.let { m -> return Draft("Quote", m.groupValues[1], item = LifeItem(kind = LifeKind.QUOTE, body = m.groupValues[1].trim('"', ' ', '\u201C', '\u201D'), title = m.groupValues[2].trim())) }
        val range = LifeDates.parse(s, today)?.takeIf { it.from == it.to }
        val day = range?.from ?: today.toEpochDay()
        fun undated(x: String) = x.replace(Regex("\\b(?:day before yesterday|yesterday|today|tomorrow|tonight|on \\d{1,2}(?:st|nd|rd|th)? [a-z]+|(?:on|last|next) (?:mon|tues|wednes|thurs|fri|satur|sun)day)\\b", RegexOption.IGNORE_CASE), "").replace(Regex("\\s+"), " ").trim(' ', ',', '.')
        val wallet = items.firstOrNull { it.kind == LifeKind.WALLET && !it.flag } ?: items.firstOrNull { it.kind == LifeKind.WALLET }
        fun money(kind: String, amount: String, k: String, rest: String): Draft? {
            val v = (LifeLogic.parseAmount(amount) ?: return null) * if (k.isNotEmpty()) 1000 else 1
            if (v <= 0 || wallet == null) return null
            val note = undated(rest)
            val who = LifePeople.find(note, LifePeople.people(items)).map { it.person?.title ?: it.name }.distinct().joinToString(", ")
            val cats = items.filter { it.kind == LifeKind.CATEGORY && it.tag == kind }
            val cat = LifeLogic.guessCategory(note, kind, tx) ?: cats.firstOrNull { c -> note.split(' ').any { w -> w.length > 3 && c.title.contains(w, true) } }?.id
            val w = items.firstOrNull { x -> x.kind == LifeKind.WALLET && Regex("\\b(?:from|with|by|using)\\s+${Regex.escape(x.title)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(note) } ?: wallet
            return Draft(if (kind == Tx.INCOME) "Income" else "Expense", LifeLogic.money(v) + (if (note.isBlank()) "" else ", $note") + "  ·  " + (LifeLogic.categoryPath(items.associateBy { it.id }, cat).ifBlank { "no category" }) + "  ·  ${w.title}  ·  ${LifeLogic.dayLabel(day)}",
                tx = MoneyTx(kind = kind, walletId = w.id, categoryId = cat, amount = v, day = day, note = note, person = who), day = day)
        }
        spent.find(s)?.let { m -> money(Tx.EXPENSE, m.groupValues[1], m.groupValues[2], m.groupValues[3])?.let { return it } }
        got.find(s)?.let { m -> money(Tx.INCOME, m.groupValues[1], m.groupValues[2], m.groupValues[3])?.let { return it } }
        fun plan(title: String, kind: String): Draft {
            val t = clock.find(title)?.let { m -> app.focusproject.ui.life.parseTime(m.groupValues[1]) }
            val clean = undated(if (t != null) title.replace(clock, "") else title).replaceFirstChar { it.uppercase() }
            val d = LocalDate.ofEpochDay(day)
            return Draft(if (kind == LifeKind.EVENT) "Event" else "Task", "$clean  ·  ${LifeLogic.dayLabel(day)}" + (t?.let { " $it" } ?: ""), item = LifeItem(kind = kind, title = clean, day = day, at = t?.let { d.atTime(it).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }, amount = if (t != null) 60.0 else 0.0, tag = if (kind == LifeKind.EVENT) "0" else "NONE"), day = day)
        }
        task.find(s)?.let { return plan(it.groupValues[1], LifeKind.TASK) }
        items.filter { it.kind == LifeKind.TRACKER }.forEach { t ->
            val name = Regex.escape(t.title); val unit = t.extra.takeIf { it.isNotBlank() }?.let { Regex.escape(it.trimEnd('s')) + "s?" } ?: "\\p{L}*"
            val m = Regex("^(?:i\\s+)?(?:$name)\\s*[:=]?\\s*(\\d+(?:\\.\\d+)?)\\s*(\\p{L}*)$|^(?:i\\s+)?(?:drank|ate|did|walked|ran|read|slept|logged)?\\s*(\\d+(?:\\.\\d+)?)\\s*(?:$unit)\\s*(?:of\\s+)?$name$", RegexOption.IGNORE_CASE).find(s) ?: return@forEach
            var v = (m.groupValues[1].ifBlank { m.groupValues[3] }).toDouble()
            if ((t.tag == "DURATION" || t.tag == "TIME") && m.groupValues[2].lowercase().let { it == "h" || it.startsWith("hour") || it == "hr" || it == "hrs" }) v *= 60
            return Draft("Tracker", "${t.title}: ${LifeLogic.trackerValue(t, v)}  ·  ${LifeLogic.dayLabel(day)}", item = LifeItem(kind = LifeKind.TRACK, ref = t.id, title = t.title, day = day, amount = v), day = day)
        }
        if (event.matches(s) && (clock.containsMatchIn(s) || range != null)) return plan(s, LifeKind.EVENT)
        plain.find(s)?.let { m -> if (items.any { it.kind == LifeKind.CATEGORY }) money(Tx.EXPENSE, m.groupValues[2], m.groupValues[3], m.groupValues[1])?.let { return it } }
        return null
    }

    /** Splits "spent 300 on lunch and slept 7 h" style lines only at new lines and semicolons, where it is certain. */
    fun lines(text: String): List<String> = text.split('\n', ';').map { it.trim() }.filter { it.isNotEmpty() }

    /** A draft from the AI's answer (see LifeAi.quick). */
    fun fromAi(o: JsonObject, items: List<LifeItem>, tx: List<MoneyTx>): Draft? {
        fun s(k: String) = o[k]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }?.trim().orEmpty()
        fun n(k: String) = s(k).toDoubleOrNull()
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
                Draft(if (kind == LifeKind.EVENT) "Event" else "Task", "$it  ·  ${LifeLogic.dayLabel(day)}" + (time?.let { t -> " $t" } ?: ""), item = LifeItem(kind = kind, title = it, body = body, day = day,
                    at = time?.let { t -> LocalDate.ofEpochDay(day).atTime(t).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }, amount = n("minutes") ?: if (time != null) 60.0 else 0.0, tag = if (kind == LifeKind.EVENT) "0" else "NONE"), day = day)
            }
            "track" -> {
                val v = n("amount") ?: return null
                val t = named(LifeKind.TRACKER, title); val made = if (t == null && title.isNotBlank()) LifeItem(kind = LifeKind.TRACKER, title = title, tag = "COUNT", extra = s("unit")) else null
                val tr = t ?: made ?: return null
                Draft("Tracker", "${tr.title}: ${LifeLogic.trackerValue(tr, v)}" + (if (made != null) " (new tracker)" else "") + "  ·  ${LifeLogic.dayLabel(day)}", item = LifeItem(kind = LifeKind.TRACK, ref = tr.id, title = tr.title, day = day, amount = v, body = body), day = day, newTracker = made)
            }
            "quote" -> body.ifBlank { title }.takeIf { it.isNotBlank() }?.let { Draft("Quote", it, item = LifeItem(kind = LifeKind.QUOTE, body = it, title = if (body.isBlank()) "" else title)) }
            "person" -> title.takeIf { it.isNotBlank() }?.let { Draft("Person", it, item = LifeItem(kind = LifeKind.PERSON, title = it, body = body)) }
            "list_item" -> title.takeIf { it.isNotBlank() }?.let { val list = s("list").ifBlank { "Groceries" }; Draft("List", "$it  ·  $list", item = LifeItem(kind = LifeKind.LISTITEM, title = it, tag = list)) }
            "find" -> title.takeIf { it.isNotBlank() }?.let { Draft("Find", it, item = LifeItem(kind = LifeKind.FIND, title = it, body = body, url = s("url"), tag = s("category"))) }
            else -> null
        }
    }
}
