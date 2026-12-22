package app.focusproject.life

import app.focusproject.FocusApp
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import app.focusproject.study.AiChat
import app.focusproject.study.AiSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** One thing understood from a sentence, shown to the user before anything is saved. */
data class Draft(val item: LifeItem? = null, val tx: MoneyTx? = null, val label: String, val detail: String, val on: Boolean = true)

/** Works out what a sentence means without any AI: amounts, trackers, times, lists. The AI, when there is a key, does the same with more understanding. */
object Capture {
    private val zone get() = ZoneId.systemDefault()
    private val out = Regex("""(?i)^(?:i\s+)?(?:spent|paid|bought|gave)\s+(?:[^\d\s]{1,3}\s?)?([\d][\d,]*(?:\.\d+)?)\s*(?:rs|rupees|inr|usd|eur|dollars|euros)?\s*(?:on|for|to|at)?\s*(.*)$""")
    private val outAfter = Regex("""(?i)^(.*?)\s+(?:for|cost|costs|cost me)\s+(?:[^\d\s]{1,3}\s?)?([\d][\d,]*(?:\.\d+)?)$""")
    private val inn = Regex("""(?i)^(?:i\s+)?(?:received|got|earned|was paid)\s+(?:[^\d\s]{1,3}\s?)?([\d][\d,]*(?:\.\d+)?)\s*(?:rs|rupees|inr|usd|eur|dollars|euros)?\s*(?:from|for|as)?\s*(.*)$""")
    private val clock = Regex("""(?i)\b(?:at\s+)?(\d{1,2})(?::(\d{2}))?\s*(am|pm)\b|\bat\s+(\d{1,2})(?::(\d{2}))?\b|\b(\d{1,2}):(\d{2})\b""")
    private val days = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")

    fun split(text: String): List<String> = text.split(Regex("""\n|;|(?<=[a-z\d])\.\s+(?=[A-Z])|,\s+(?=(?:and\s+)?(?:i\s+)?(?:spent|paid|bought|received|got|drank|meeting|remind|slept|walked|add|journal|quote)\b)|\s+and\s+(?=(?:i\s+)?(?:spent|paid|bought|received|drank|slept|walked|remind)\b)""", RegexOption.IGNORE_CASE))
        .map { it.trim().trimEnd('.', ',').removePrefix("and ").trim() }.filter { it.isNotEmpty() }

    fun time(s: String): LocalTime? = clock.find(s)?.let { m ->
        val g = m.groupValues; var h = (g[1].ifEmpty { g[4] }.ifEmpty { g[6] }).toInt(); val min = (g[2].ifEmpty { g[5] }.ifEmpty { g[7] }).ifEmpty { "0" }.toInt()
        if (g[3].equals("pm", true) && h < 12) h += 12; if (g[3].equals("am", true) && h == 12) h = 0
        // "at 5" means the afternoon; nobody plans things for five in the morning without saying so.
        if (g[4].isNotEmpty() && h in 1..6) h += 12
        runCatching { LocalTime.of(h, min) }.getOrNull()
    }

    fun day(s: String, today: LocalDate): LocalDate? {
        val l = s.lowercase()
        if (Regex("\\bday after tomorrow\\b").containsMatchIn(l)) return today.plusDays(2)
        if (Regex("\\btomorrow\\b").containsMatchIn(l)) return today.plusDays(1)
        if (Regex("\\b(today|tonight|this evening)\\b").containsMatchIn(l)) return today
        if (Regex("\\byesterday\\b").containsMatchIn(l)) return today.minusDays(1)
        days.forEachIndexed { i, d -> if (Regex("\\b(?:on |next |this )?$d\\b").containsMatchIn(l)) { val add = ((i + 1 - today.dayOfWeek.value) + 7) % 7; return today.plusDays((if (add == 0) 7 else add).toLong()) } }
        return null
    }

    private fun clean(s: String) = s.replace(clock, " ").replace(Regex("""(?i)\b(?:on |next |this )?(?:day after tomorrow|tomorrow|today|tonight|yesterday|monday|tuesday|wednesday|thursday|friday|saturday|sunday)\b"""), " ").replace(Regex("\\s+"), " ").trim(' ', ',', '.')

    /** The words of a plan without its day and hour, and without "remind me to". */
    fun bare(s: String): String = clean(s.replace(Regex("(?i)^(?:remind me to|remember to|i need to|i have to|todo:?|task:?)\\s*"), ""))

    private val small = setOf("with", "and", "for", "the", "from", "some", "new", "our", "bought", "paid", "today", "yesterday")

    /** The category this note most likely belongs to: what you used before for the same words, else the category or subcategory whose name fits. */
    fun category(w: World, note: String, kind: String = Tx.EXPENSE): String? {
        // Who it was with says nothing about what it was: names and small words are left out.
        fun words(t: String): List<String> { var x = t; Mentions.find(t, w.people).sortedByDescending { it.start }.forEach { m -> x = x.removeRange(m.start, m.end) }; return x.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 && it !in small } }
        val words = words(note).toSet()
        if (words.isEmpty()) return null
        w.tx.filter { it.kind == kind && it.categoryId != null && it.note.isNotBlank() && it.categoryId in w.categories }
            .groupBy { it.categoryId }.mapValues { (_, l) -> l.sumOf { t -> words(t.note).count { it in words } } }.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.let { return it.key }
        val hints = mapOf("lunch" to "restaurants", "dinner" to "restaurants", "breakfast" to "restaurants", "pizza" to "restaurants", "coffee" to "coffee", "tea" to "coffee", "snack" to "coffee", "milk" to "groceries", "vegetables" to "groceries", "bread" to "groceries",
            "petrol" to "fuel", "diesel" to "fuel", "uber" to "taxi", "cab" to "taxi", "auto" to "taxi", "bus" to "public transport", "metro" to "public transport", "train" to "public transport", "medicines" to "medicine", "movie" to "movies", "shirt" to "clothes", "shoes" to "clothes", "book" to "books", "gift" to "gifts", "wifi" to "internet", "recharge" to "phone", "netflix" to "subscriptions", "spotify" to "subscriptions", "salary" to "salary")
        val want = words + words.mapNotNull { hints[it] }
        val cats = w.categories.values.filter { it.tag == kind }
        return (cats.filter { it.ref != null } + cats.filter { it.ref == null }).firstOrNull { c -> val t = c.title.lowercase(); want.any { x -> t.startsWith(x) || t.split(' ').any { it == x || it == x + "s" } } }?.id
    }

    fun local(w: World, text: String, today: LocalDate = LocalDate.now()): List<Draft> = split(text).map { one(w, it, today) }

    private fun one(w: World, s: String, today: LocalDate): Draft {
        val l = s.lowercase()
        fun num(x: String) = x.replace(",", "").toDoubleOrNull() ?: 0.0
        Regex("(?is)^(?:journal|diary)\\s*[:,-]?\\s*(.+)").find(s)?.let { return journal(it.groupValues[1], today) }
        Regex("(?is)^quote\\s*[:,-]?\\s*(.+)").find(s)?.let { m -> val (q, by) = m.groupValues[1].split(Regex("\\s+[-\u2013\u2014]\\s+|\\s+by\\s+(?=[A-Z])"), 2).let { it[0] to it.getOrElse(1) { "" } }; return Draft(LifeItem(kind = LifeKind.QUOTE, body = q.trim('"', ' '), title = by.trim()), label = "Quote", detail = q) }
        Regex("(?i)^add\\s+(.+?)\\s+to\\s+(?:my\\s+)?(.+?)(?:\\s+list)?$").find(s)?.let { m -> val name = w.items.filter { it.kind == LifeKind.LISTNAME }.firstOrNull { it.title.equals(m.groupValues[2], true) }?.title ?: m.groupValues[2].replaceFirstChar { it.uppercase() }
            return Draft(LifeItem(kind = LifeKind.LISTITEM, tag = name, title = m.groupValues[1].replaceFirstChar { it.uppercase() }), label = "Add to $name", detail = m.groupValues[1]) }
        inn.find(s)?.let { return money(w, Tx.INCOME, num(it.groupValues[1]), clean(it.groupValues[2]), day(s, today) ?: today) }
        out.find(s)?.let { return money(w, Tx.EXPENSE, num(it.groupValues[1]), clean(it.groupValues[2]), day(s, today) ?: today) }
        // A tracker by name or unit, with a number: "drank 3 glasses of water", "slept 7 hours".
        val n = Regex("""(\d+(?:\.\d+)?)""").find(l)?.value?.toDoubleOrNull()
        val said = l + past.entries.filter { Regex("\\b${it.key}\\b").containsMatchIn(l) }.joinToString("") { " " + it.value }
        w.items.filter { it.kind == LifeKind.TRACKER }.firstOrNull { t -> t.title.lowercase().split(' ').filter { it.length > 2 }.any { x -> stem(x) in said } || (t.extra.length > 2 && stem(t.extra.lowercase()) in said) }?.let { t ->
            if (n != null || t.tag == "YESNO") {
                val v = if (t.tag == "YESNO") 1.0 else if (t.tag == "DURATION" && Regex("\\bh(ou)?rs?\\b|\\bhours?\\b").containsMatchIn(l)) n!! * 60 else n!!
                return Draft(LifeItem(kind = LifeKind.TRACK, ref = t.id, title = t.title, day = (day(s, today) ?: today).toEpochDay(), amount = v), label = "Log ${t.title}", detail = LifeLogic.trackerValue(t, v))
            }
        }
        outAfter.find(s)?.let { return money(w, Tx.EXPENSE, num(it.groupValues[2]), clean(it.groupValues[1]), day(s, today) ?: today) }
        val at = time(s); val d = day(s, today)
        val task = Regex("(?i)^(?:remind me to|remember to|i need to|i have to|todo:?|task:?|buy|call|pay|send|finish|book)\\b").find(l) != null
        if (at != null || d != null || task) {
            val dd = d ?: today; val kind = if (task || at == null) LifeKind.TASK else LifeKind.EVENT
            val title = clean(s.replace(Regex("(?i)^(?:remind me to|remember to|i need to|i have to|todo:?|task:?)\\s*"), "")).replaceFirstChar { it.uppercase() }
            return Draft(LifeItem(kind = kind, title = title, day = dd.toEpochDay(), at = at?.let { dd.atTime(it).atZone(zone).toInstant().toEpochMilli() }, amount = if (at != null) 60.0 else 0.0, tag = if (kind == LifeKind.TASK) "NONE" else "0"),
                label = if (kind == LifeKind.TASK) "Task" else "Event", detail = title + ", " + LifeLogic.dayLabel(dd.toEpochDay()) + (at?.let { " at $it" } ?: ""))
        }
        return journal(s, today)
    }

    /** How a tracker is said when it is over: "slept 7 hours" belongs to Sleep. */
    private val past = mapOf("slept" to "sleep", "ran" to "run", "drank" to "drink", "ate" to "eat", "swam" to "swim", "rode" to "ride", "wrote" to "write", "sat" to "sit", "meditated" to "meditation", "weighed" to "weight", "weigh" to "weight", "drove" to "drive", "practised" to "practice", "exercised" to "exercise")
    private fun stem(s: String) = s.removeSuffix("ing").removeSuffix("es").removeSuffix("s")
    fun journal(text: String, day: LocalDate) = Draft(LifeItem(kind = LifeKind.JOURNAL, day = day.toEpochDay(), body = text.trim().replaceFirstChar { it.uppercase() }), label = "Journal, ${LifeLogic.dayLabel(day.toEpochDay())}", detail = text.trim())
    fun money(w: World, kind: String, amount: Double, note: String, day: LocalDate, category: String? = null, wallet: String? = null, person: String = "", avoidable: Boolean = false): Draft {
        val cat = category ?: category(w, note, kind); val wal = wallet ?: w.wallets.firstOrNull()?.id.orEmpty()
        val who = person.ifBlank { Mentions.find(note, w.people).firstOrNull()?.name.orEmpty() }
        return Draft(tx = MoneyTx(kind = kind, walletId = wal, categoryId = cat, amount = amount, day = day.toEpochDay(), note = note.replaceFirstChar { it.uppercase() }, person = who, avoidable = avoidable),
            label = (if (kind == Tx.INCOME) "Received " else "Spent ") + LifeLogic.money(amount), detail = listOf(note.replaceFirstChar { it.uppercase() }, LifeLogic.categoryPath(w.categories, cat), LifeLogic.dayLabel(day.toEpochDay())).filter { it.isNotBlank() }.joinToString("  \u00b7  "))
    }

    /** Saves what the user kept. Journal text is added to that day's entry, never put over it. */
    suspend fun save(app: FocusApp, drafts: List<Draft>): Int {
        drafts.filter { it.on }.forEach { d ->
            d.tx?.let { app.life.putTx(if (it.walletId.isBlank()) it.copy(walletId = app.life.walletNamed(null)?.id ?: error("Make a wallet in Money first")) else it) }
            d.item?.let { i ->
                if (i.kind == LifeKind.JOURNAL) {
                    val cur = app.db.life().ofKind(LifeKind.JOURNAL).firstOrNull { it.day == i.day }
                    app.life.put(cur?.copy(body = (cur.body.trimEnd() + "\n\n" + i.body).trim()) ?: i)
                } else {
                    if (i.kind == LifeKind.LISTITEM && app.db.life().ofKind(LifeKind.LISTNAME).none { it.title.equals(i.tag, true) }) app.life.put(LifeItem(kind = LifeKind.LISTNAME, title = i.tag))
                    app.life.put(i)
                }
            }
        }
        return drafts.count { it.on }
    }
}

/** What the AI does inside Life. Everything it writes is kept and reused until the facts behind it change. */
class LifeAi(private val app: FocusApp) {
    private val settings = AiSettings(app)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    val ready get() = settings.key.isNotBlank()

    private suspend fun say(system: String, user: String) = AiChat(settings).complete("$system Write plainly and warmly, with no emoji and no headings unless asked. Use only the facts given; never invent any.", user, json = false).trim()
    private suspend fun obj(system: String, user: String): JsonObject = json.parseToJsonElement(AiChat(settings).complete("$system Answer with one JSON object only.", user, json = true)).jsonObject
    private fun JsonObject.s(k: String) = (get(k) as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull.orEmpty().takeIf { it != "null" }.orEmpty()

    /** What was written before for [key], if anything, and whether it still fits [stamp]. */
    suspend fun kept(key: String): LifeItem? = app.db.life().item("insight:$key")?.takeIf { it.deletedAt == null }
    suspend fun keep(key: String, stamp: String, fresh: Boolean = false, make: suspend () -> String): String {
        kept(key)?.takeIf { !fresh && it.tag == stamp && it.body.isNotBlank() }?.let { return it.body }
        val text = make()
        app.db.life().put(LifeItem(id = "insight:$key", kind = LifeKind.INSIGHT, ref = key, tag = stamp, body = text, day = LifeLogic.today()))
        return text
    }

    suspend fun capture(w: World, text: String): List<Draft> {
        if (!ready) return Capture.local(w, text)
        val now = LocalDateTime.now(); val today = now.toLocalDate()
        val o = obj("You turn what someone says about their life into separate records. Today is ${today.dayOfWeek} $today, the time is ${now.toLocalTime().toString().take(5)}. " +
            "Return {\"items\":[...]}. Each item has \"type\": expense, income, event, task, journal, track, quote, list, person or slip, and only the fields that apply: " +
            "title, text (journal or quote text, in the person's own words), amount, category, wallet, date (YYYY-MM-DD), time (HH:MM), minutes, tracker, value, list, person, avoidable (true only if they say so). " +
            "Use a category, wallet, tracker, list or war name exactly as listed. Write a person as @Name inside text and titles. Feelings and stories are journal. Never drop anything said.",
            "Expense categories: ${cats(w, Tx.EXPENSE)}\nIncome categories: ${cats(w, Tx.INCOME)}\nWallets: ${w.wallets.joinToString { it.title }}\nTrackers: ${w.items.filter { it.kind == LifeKind.TRACKER }.joinToString { it.title + " (" + (if (it.tag == "DURATION") "minutes" else it.extra.ifBlank { it.tag.lowercase() }) + ")" }}\n" +
                "Lists: ${w.items.filter { it.kind == LifeKind.LISTNAME }.joinToString { it.title }}\nWars on habits: ${w.items.filter { it.kind == LifeKind.BADHABIT && it.tag == "ACTIVE" }.joinToString { it.title }}\nPeople: ${w.people.take(80).joinToString { it.title }}\n\nThey said:\n$text")
        val out = o["items"]!!.jsonArray.mapNotNull { e -> runCatching { draft(w, e.jsonObject, today) }.getOrNull() }
        return out.ifEmpty { Capture.local(w, text) }
    }
    private fun cats(w: World, kind: String) = w.categories.values.filter { it.tag == kind }.joinToString { LifeLogic.categoryPath(w.categories, it.id) }

    private fun draft(w: World, o: JsonObject, today: LocalDate): Draft? {
        val day = runCatching { LocalDate.parse(o.s("date")) }.getOrDefault(today); val at = runCatching { LocalTime.parse(o.s("time")) }.getOrNull()
        val amount = o.s("amount").toDoubleOrNull() ?: 0.0; val title = o.s("title"); val text = o.s("text")
        fun named(kind: String, n: String) = w.items.filter { it.kind == kind }.let { l -> l.firstOrNull { it.title.equals(n, true) } ?: l.firstOrNull { n.isNotBlank() && it.title.contains(n, true) } }
        return when (o.s("type")) {
            "expense", "income" -> { val k = if (o.s("type") == "income") Tx.INCOME else Tx.EXPENSE; if (amount <= 0) return null
                val c = w.categories.values.firstOrNull { it.tag == k && (LifeLogic.categoryPath(w.categories, it.id).equals(o.s("category"), true) || it.title.equals(o.s("category").substringAfterLast(':').substringAfterLast('>').trim(), true)) }?.id
                Capture.money(w, k, amount, title.ifBlank { text }, day, c, named(LifeKind.WALLET, o.s("wallet"))?.id, o.s("person").removePrefix("@"), o.s("avoidable") == "true") }
            "event", "task" -> { val k = o.s("type"); val t = title.ifBlank { text }.ifBlank { return null }
                Draft(LifeItem(kind = k, title = t, body = if (title.isNotBlank()) text else "", day = day.toEpochDay(), at = at?.let { day.atTime(it).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }, amount = o.s("minutes").toDoubleOrNull() ?: if (at != null) 60.0 else 0.0, tag = if (k == LifeKind.TASK) "NONE" else "0"),
                    label = if (k == LifeKind.TASK) "Task" else "Event", detail = t + ", " + LifeLogic.dayLabel(day.toEpochDay()) + (at?.let { " at $it" } ?: "")) }
            "track" -> { val t = named(LifeKind.TRACKER, o.s("tracker").ifBlank { title }) ?: return null; val v = o.s("value").toDoubleOrNull() ?: amount
                Draft(LifeItem(kind = LifeKind.TRACK, ref = t.id, title = t.title, day = day.toEpochDay(), amount = v, body = text), label = "Log ${t.title}", detail = LifeLogic.trackerValue(t, v)) }
            "quote" -> Draft(LifeItem(kind = LifeKind.QUOTE, body = text.ifBlank { title }, title = if (text.isBlank()) o.s("person") else o.s("person").ifBlank { title }), label = "Quote", detail = text.ifBlank { title })
            "list" -> { val l = named(LifeKind.LISTNAME, o.s("list"))?.title ?: o.s("list").ifBlank { return null }; Draft(LifeItem(kind = LifeKind.LISTITEM, tag = l, title = title.ifBlank { text }), label = "Add to $l", detail = title.ifBlank { text }) }
            "person" -> if (w.people.any { it.title.equals(title, true) }) null else Draft(LifeItem(kind = LifeKind.PERSON, title = title.removePrefix("@"), body = text), label = "Person", detail = title)
            "slip" -> { val h = named(LifeKind.BADHABIT, title) ?: return null; Draft(LifeItem(kind = LifeKind.WARLOG, ref = h.id, title = h.title, at = System.currentTimeMillis(), day = day.toEpochDay(), tag = "NOTE", body = "Slip: $text"), label = "War log: ${h.title}", detail = text) }
            else -> (text.ifBlank { title }).takeIf { it.isNotBlank() }?.let { Capture.journal(it, day) }
        }
    }

    // ---- the day and the journal ----

    fun facts(w: World, f: DayFacts): String = buildString {
        append("Date: ${LifeDocs.date(f.day)}. "); f.off?.let { append("It was an off day ($it). ") }
        if (f.focusMs > 0) append("Studied ${LifeLogic.span(f.focusMs)}: " + f.byTask.take(6).joinToString { "${w.tasks[it.first]?.title ?: "a task"} ${LifeLogic.span(it.second)}" } + ". ")
        if (f.studyDone.isNotEmpty()) append("Finished: " + f.studyDone.joinToString { it.title } + ". "); if (f.reviews > 0) append("Reviewed ${f.reviews} flashcards, ${f.recall}% remembered. ")
        if (f.events.isNotEmpty()) append("Events: " + f.events.joinToString { it.title } + ". "); if (f.tasks.isNotEmpty()) append("Tasks: " + f.tasks.joinToString { it.title + if (it.flag) " (done)" else " (not done)" } + ". ")
        if (f.birthdays.isNotEmpty()) append("Birthday of " + f.birthdays.joinToString { it.title } + ". ")
        if (f.tx.isNotEmpty()) append("Spent ${LifeLogic.money(f.spent)}, received ${LifeLogic.money(f.earned)}: " + f.tx.take(12).joinToString { "${it.note.ifBlank { w.categories[it.categoryId]?.title ?: it.kind.lowercase() }} ${LifeLogic.money(it.amount)}" + (if (it.avoidable) " (avoidable)" else "") + if (it.wastage) " (wasted)" else "" } + ". ")
        f.tracks.forEach { t -> append("${t.title}: ${w.items.firstOrNull { it.id == t.ref }?.let { LifeLogic.trackerValue(it, t.amount) } ?: LifeLogic.money(t.amount)}. ") }
        f.slips.forEach { append("Slipped on ${it.title}${if (it.body.isNotBlank()) " (${it.body})" else ""}. ") }; f.warLogs.forEach { append("${it.title}: ${it.tag.lowercase()} ${it.body}. ") }
        if (f.quotes.isNotEmpty()) append("Saved ${f.quotes.size} quotes. "); if (f.people.isNotEmpty()) append("People of the day: " + f.people.joinToString { it.title } + ". ")
        if (f.mood > 0) append("Mood: ${LifeLogic.moodWords[f.mood]}. "); f.journals.forEach { append("Journal: ${it.body.take(3000)} ") }
    }

    suspend fun reflect(w: World, day: Long): List<String> = obj("You help someone reflect in their journal. From the facts of their day write three short questions that only fit this day, each about something specific in it. Never repeat what they already wrote about. Form: {\"questions\":[\"\",\"\",\"\"]}", facts(w, DayFacts.of(w, day)))["questions"]!!.jsonArray.map { it.jsonPrimitive.content }
    suspend fun draftDay(w: World, day: Long): String = say("Write a diary entry for this person in the first person from the facts of the day: 90 to 160 words, honest and unadorned, in the order things happened. Write people as @Name. Do not repeat what the journal already says.", facts(w, DayFacts.of(w, day)))
    suspend fun tidy(text: String): String = say("Tidy dictated journal text: punctuation, capital letters, paragraphs, false starts and repeated words. Keep every fact, the person's own words, their language, every # heading, @name, #tag, link and picture exactly. Return only the text.", text)
    suspend fun titleAndMood(text: String): Pair<String, Int> = obj("Give a journal entry a title of two to six plain words, in its language, and its mood from 1 (low) to 5 (great). Form: {\"title\":\"\",\"mood\":3}", text.take(6000)).let { it.s("title") to (it.s("mood").toDoubleOrNull()?.toInt()?.coerceIn(1, 5) ?: 0) }

    // ---- money ----

    suspend fun money(w: World, month: LocalDate, fresh: Boolean = false): String {
        val (f, t) = LifeLogic.period("MONTH", month); val l = w.tx.filter { it.day in f..t }
        val subs = w.items.filter { it.kind == LifeKind.SUBSCRIPTION && LifeLogic.subLive(it) }
        return keep("money:$f", (l.map { it.id + it.updatedAt } + subs.map { it.id + it.updatedAt }).hashCode().toString(), fresh) {
            say("You look at one person's month of money. In at most five short bullet points say what stands out compared with the months before, where money leaks (avoidable, wasted, repeating small costs, subscriptions), and one concrete thing to try next. Name amounts from the figures only.",
                "Month: ${month.month} ${month.year}\nFigures:\n${LifeFigures.text(w, f to t)}\nSubscriptions: ${subs.joinToString { "${it.title} ${LifeLogic.money(it.amount)} ${it.tag.lowercase()}" }.ifBlank { "none" }}\nTransactions:\n" + l.filter { it.kind != Tx.TRANSFER }.sortedByDescending { it.amount }.take(60).joinToString("\n") { tx -> "${LocalDate.ofEpochDay(tx.day)} ${tx.kind.lowercase()} ${LifeLogic.money(tx.amount)} ${LifeLogic.categoryPath(w.categories, tx.categoryId)} ${tx.note}" + (if (tx.avoidable) " [avoidable]" else "") + if (tx.wastage) " [wasted]" else "" })
        }
    }

    /** Expenses that look avoidable, with why. Only suggests: the user marks them. */
    suspend fun avoidable(w: World, from: Long, to: Long): List<Pair<MoneyTx, String>> {
        val l = w.tx.filter { it.kind == Tx.EXPENSE && !it.avoidable && !it.wastage && !it.excluded && it.day in from..to }.sortedByDescending { it.amount }.take(80)
        if (l.isEmpty()) return emptyList()
        val past = w.tx.filter { it.avoidable || it.wastage }.takeLast(20).joinToString("; ") { it.note.ifBlank { w.categories[it.categoryId]?.title.orEmpty() } }
        return obj("From a list of expenses pick at most eight the person could most likely have avoided. Never pick rent, medicine, fees, basic food or gifts. Judge by what they marked before. Form: {\"picks\":[{\"n\":1,\"why\":\"under ten words\"}]}",
            "Marked before: ${past.ifBlank { "nothing yet" }}\n" + l.mapIndexed { i, t -> "${i + 1}. ${LocalDate.ofEpochDay(t.day)} ${LifeLogic.money(t.amount)} ${LifeLogic.categoryPath(w.categories, t.categoryId)} ${t.note}" }.joinToString("\n"))["picks"]!!.jsonArray
            .mapNotNull { e -> e.jsonObject.let { o -> l.getOrNull((o.s("n").toDoubleOrNull()?.toInt() ?: 0) - 1)?.let { it to o.s("why") } } }
    }

    // ---- people, habits, goals, reports ----

    suspend fun person(w: World, p: LifeItem, fresh: Boolean = false): String {
        val page = PersonLinks.of(p, w)
        return keep("person:${p.id}", page.links.hashCode().toString() + p.updatedAt, fresh) {
            say("You brief someone before they meet a person they know. In three to five short bullet points: how they are connected, what happened lately, anything open between them (money, promises, plans), and one thing worth asking about.",
                "Person: ${p.title} ${p.tag}. Notes: ${p.body}. ${LifeLogic.nextBirthday(p)?.let { "Next birthday ${it.first}." } ?: ""} They owe the user ${LifeLogic.money(page.owed)}; the user owes them ${LifeLogic.money(page.owe)}.\nWhere they appear:\n" +
                    page.links.take(40).joinToString("\n") { "${LocalDate.ofEpochDay(it.day)} ${it.kind}: ${it.title} ${it.text.take(400)}" + (it.tx?.let { t -> " ${t.kind.lowercase()} ${LifeLogic.money(t.amount)}" } ?: "") })
        }
    }

    suspend fun coach(w: World, h: LifeItem, now: String): String {
        val logs = w.items.filter { it.ref == h.id && (it.kind == LifeKind.WARLOG || it.kind == LifeKind.SLIP) }.sortedByDescending { it.at ?: it.createdAt }.take(25)
        return say("You are a calm coach for someone breaking a habit, and an urge is happening right now. In at most 70 words: name the urge as passing, use their own reason and what helped before, and give one thing to do in the next ten minutes. No shaming.",
            "Habit: ${h.title}. Why they are doing this: ${h.body}. Clean for ${LifeLogic.runDays(h)} days, best ${LifeLogic.best(h)}.\nRight now: $now\nLog:\n" + logs.joinToString("\n") { "${it.day?.let { d -> LocalDate.ofEpochDay(d) }} ${if (it.kind == LifeKind.SLIP) "slip" else it.tag.lowercase()}: ${it.body}" })
    }

    suspend fun steps(g: LifeItem): List<String> = obj("Break a personal goal into four to seven first steps, each small enough for one sitting and starting with a verb. Form: {\"steps\":[\"\"]}", "Goal: ${g.title}. ${if (g.amount > 0) "Target ${LifeLogic.money(g.amount)} ${g.extra}, so far ${LifeLogic.money(g.amount2)}." else ""} ${g.day?.let { "Due ${LocalDate.ofEpochDay(it)}." } ?: ""} ${g.body}")["steps"]!!.jsonArray.map { it.jsonPrimitive.content }

    suspend fun story(w: World, from: Long, to: Long, fresh: Boolean = false): String {
        val days = (from..to).map { DayFacts.of(w, it) }.filter { !it.empty }
        return keep("story:$from:$to", days.map { facts(w, it) }.hashCode().toString(), fresh) {
            say("You tell someone the story of their own ${if (from == to) "day" else "days"} back to them, speaking to them as \"you\": ${if (from == to) "80 to 130" else "130 to 220"} words, in flowing prose. Find what connects things (mood and money, study and sleep, people and good days) only where the facts show it, and end with one gentle thing to notice.",
                "Figures:\n${LifeFigures.text(w, from to to).lines().first()}\n\n" + days.takeLast(31).joinToString("\n\n") { facts(w, it).take(if (from == to) 6000 else 900) })
        }
    }
}
