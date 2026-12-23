package app.focusproject.life

import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import app.focusproject.life.ReportArt.Piece
import app.focusproject.life.ReportArt.esc
import app.focusproject.life.ReportArt.f
import app.focusproject.life.ReportArt.hex
import app.focusproject.life.ReportArt.icon
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/**
 * The report of a day, week, month or year as one self-contained page: what was done, in numbers, drawings and words. It is
 * made to be printed: nothing on it waits for a tap, every drawing says its own values, and on paper it is always light.
 */
object LifeReport {
    val KINDS = listOf("DAY" to "Day", "WEEK" to "Week", "MONTH" to "Month", "YEAR" to "Year")

    /** What may be shown, from the settings. */
    data class Parts(val photos: Boolean = true, val money: Boolean = true, val journal: Boolean = true)

    /** First and last day of the period of [kind] around [day]. */
    fun range(kind: String, day: Long): Pair<Long, Long> = if (kind == "DAY") day to day else LifeLogic.period(kind, LifeLogic.date(day))

    fun step(kind: String, day: Long, n: Long): Long = LifeLogic.date(day).let { when (kind) { "WEEK" -> it.plusWeeks(n); "MONTH" -> it.plusMonths(n); "YEAR" -> it.plusYears(n); else -> it.plusDays(n) } }.toEpochDay()

    fun label(kind: String, day: Long): String {
        val d = LifeLogic.date(day); val (a, b) = range(kind, day).let { LifeLogic.date(it.first) to LifeLogic.date(it.second) }
        fun m(x: LocalDate) = x.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())
        return when (kind) {
            "WEEK" -> "${a.dayOfMonth} ${m(a)} to ${b.dayOfMonth} ${m(b)} ${b.year}"
            "MONTH" -> "${d.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${d.year}"
            "YEAR" -> "${d.year}"
            else -> "${d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())}, ${d.dayOfMonth} ${m(d)} ${d.year}"
        }
    }

    /**
     * [facts] are the days of the period, [before] those of the one before it, for "+12%". [photo] turns a stored picture
     * into something the page can show. [review] is the written part, when there is one. For [paper] the wide drawings are
     * made twice as wide, so on an A4 page their words are as large as the text around them.
     */
    fun html(kind: String, label: String, facts: List<DayFacts>, before: List<DayFacts>, items: List<LifeItem>, tx: List<MoneyTx>, review: ReportReview? = null, photo: (String) -> String? = { null }, dark: Boolean = false, parts: Parts = Parts(), paper: Boolean = false): String =
        ReportStyle.page("$label report", label.filter { it.isLetterOrDigit() || it in " ,." }, ReportPage(kind, label, facts, before, items, tx, review?.takeUnless { it.isEmpty }, photo, parts, paper).body(), dark)

    /** What goes with what: only said when there are enough days on both sides to mean anything. */
    fun patterns(facts: List<DayFacts>, items: List<LifeItem>, money: Boolean = true): List<String> {
        val mood = facts.mapNotNull { d -> d.life.journal?.amount?.takeIf { it > 0 }?.let { d to it } }
        val out = mutableListOf<String>()
        fun compare(high: String, low: String, by: (DayFacts) -> Double?) {
            val have = mood.mapNotNull { (d, m) -> by(d)?.let { it to m } }; if (have.size < 8) return
            val mid = have.map { it.first }.sorted()[have.size / 2]
            val a = have.filter { it.first >= mid }; val b = have.filter { it.first < mid }; if (a.size < 4 || b.size < 4) return
            val x = a.map { it.second }.average(); val y = b.map { it.second }.average(); if (kotlin.math.abs(x - y) < 0.4) return
            out += "Your mood was ${f(x)} on days with $high and ${f(y)} on days with $low (${a.size} and ${b.size} days)."
        }
        compare("more study than usual", "less") { it.focusMin.toDouble() }
        if (money) compare("more spending than usual", "less") { it.life.spent }
        val logs = items.filter { it.kind == LifeKind.TRACK }.groupBy { it.ref }
        items.filter { it.kind == LifeKind.TRACKER && it.tag != "YESNO" }.take(8).forEach { t -> val by = LifeLogic.trackerDays(t, logs[t.id].orEmpty()); compare("more ${t.title.lowercase()}", "less") { d -> by[d.day] } }
        facts.filter { it.focusMin > 0 }.takeIf { it.size >= 10 }?.groupBy { LifeLogic.date(it.day).dayOfWeek }?.mapValues { e -> e.value.map { it.focusMin }.average() }?.let { m ->
            if (m.size >= 5) { val best = m.maxBy { it.value }; out += "You study most on ${best.key.getDisplayName(TextStyle.FULL, Locale.getDefault())}s: ${LifeLogic.minutes(best.value.toLong())} on average." }
        }
        return out
    }
}

/** One report being put together: its numbers first, then a function for each section. */
private class ReportPage(
    private val kind: String, private val label: String, private val facts: List<DayFacts>, before: List<DayFacts>, private val items: List<LifeItem>, private val tx: List<MoneyTx>,
    private val review: ReportReview?, private val photo: (String) -> String?, private val parts: LifeReport.Parts, private val paper: Boolean,
) {
    private val from = facts.first().day; private val to = facts.last().day; private val first = facts.first()
    private val one = facts.size == 1; private val week = kind == "WEEK"; private val month = kind == "MONTH"; private val year = kind == "YEAR"
    private val noun = when (kind) { "WEEK" -> "week"; "MONTH" -> "month"; "YEAR" -> "year"; else -> "day" }
    private val today = LifeLogic.today()
    /** Days that are over or running. A period that is not over is held against as many days of the one before. */
    private val gone = facts.count { it.day <= today }.coerceAtLeast(1)
    private val running = gone < facts.size
    private val prev = (if (running) before.take(gone) else before).takeIf { it.isNotEmpty() }
    private val was = LifeLogic.date(from).let { when (kind) { "WEEK" -> "the week before"; "MONTH" -> it.minusMonths(1).month.getDisplayName(TextStyle.FULL, Locale.getDefault()); "YEAR" -> "${it.year - 1}"; else -> "the day before" } }
    /** The columns of a chart: a month each in a year, otherwise a day each. */
    private val groups: List<List<DayFacts>> = if (year) facts.groupBy { LifeLogic.date(it.day).monthValue }.values.toList() else facts.map { listOf(it) }
    /** Every how many columns a name fits under a chart: one of the usual width, and one across the page. */
    private val every = if (month) 5 else 1; private val everyWide = if (month && !paper) 5 else 1
    /** The width of a drawing that has the whole page to itself. */
    private val full = if (paper) ReportArt.W * 2 else ReportArt.W
    private fun name(g: List<DayFacts>) = LifeLogic.date(g[0].day).let { if (year) mon(it) else if (week) ReportArt.day3(it) else "${it.dayOfMonth}" }
    private fun mon(d: LocalDate) = d.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())
    private fun date(day: Long) = LifeLogic.date(day).let { "${ReportArt.day3(it)} ${it.dayOfMonth} ${mon(it)}" }
    private fun many(n: Int, what: String, more: String = what + "s") = "$n ${if (n == 1) what else more}"

    private val people = LifePeople.people(items)
    private val cats = items.filter { it.kind == LifeKind.CATEGORY }.associateBy { it.id }
    private val logs = items.filter { it.kind == LifeKind.TRACK }.groupBy { it.ref }
    private val trackers = items.filter { it.kind == LifeKind.TRACKER }.sortedBy { it.createdAt }.map { it to LifeLogic.trackerDays(it, logs[it.id].orEmpty()) }.filter { (_, m) -> m.keys.any { it in from..to } }
    private val trackInk = LifeFacts.trackColor(items)
    private fun ink(t: LifeItem) = hex(trackInk(t.copy(ref = t.id)))

    private val focus = facts.sumOf { it.focusMin }; private val studied = facts.count { it.focusMin > 0 }
    private val spent = facts.sumOf { it.life.spent }; private val earned = facts.sumOf { it.life.earned }
    private fun done(l: List<DayFacts>) = l.sumOf { x -> x.life.tasks.count { it.kind == LifeKind.TASK && it.flag } + x.studyDone.size }
    private val done = done(facts); private val cards = facts.sumOf { it.cards }; private val right = facts.sumOf { it.cardsRight }
    private fun mood(d: DayFacts) = d.life.journal?.amount?.takeIf { it > 0 }
    private val moods = facts.mapNotNull(::mood); private val entries = facts.mapNotNull { it.life.journal }.filter { it.body.isNotBlank() }
    private val offs = facts.filter { it.off != null }

    private val out = StringBuilder()
    fun body(): String {
        cover(); tiles(); written(); glance(); study(); plans(); if (parts.money) money(); habits(); journal(); saved()
        out.append("<footer>Made with Focus on ${esc(LifeLogic.date(today).let { "${it.dayOfMonth} ${it.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${it.year}" })}</footer>")
        return out.toString()
    }

    private fun section(area: String, picture: String, title: String, say: String = "", whole: Boolean = false, body: StringBuilder.() -> Unit) {
        val b = StringBuilder().apply(body); if (b.isBlank()) return
        out.append("<section class='$area${if (whole) " glance" else ""}'><header><h2><span class='dot'>${icon(picture)}</span>${esc(title)}</h2>")
        if (say.isNotBlank()) out.append("<p class='say'>${esc(say)}</p>")
        out.append("</header><div class='grid'>").append(b).append("</div></section>")
    }
    private fun StringBuilder.box(title: String, html: String, cls: String = "") { if (html.isNotBlank()) append("<div class='box $cls'>${if (title.isBlank()) "" else "<h3>${esc(title)}</h3>"}$html</div>") }
    private fun points(l: List<String>) = l.joinToString("") { "<p class='pt'>${esc(it)}</p>" }
    private fun more(all: Int, shown: Int) = if (all > shown) "<p class='mute small'>and ${all - shown} more</p>" else ""

    // ---- the top ----

    private fun cover() {
        val own = listOfNotNull(if (focus > 0) "${LifeLogic.minutes(focus)} of study" + (if (one) "" else " on ${many(studied, "day")}") else null, if (done > 0) many(done, "task") + " finished" else null,
            if (entries.isNotEmpty() && !one) "${many(entries.size, "day")} written about" else null, if (parts.money && spent > 0) "${LifeLogic.cash(spent)} spent" else null)
        val nothing = facts.sumOf { it.life.tasks.size }.let { if (it > 0) "${many(it, "plan")}, nothing recorded yet." else "Nothing is recorded for this $noun yet." }
        val chips = listOfNotNull(if (one) first.off?.let { "Day off: $it" } else if (offs.isNotEmpty()) many(offs.size, "day") + " off" else null, if (running) "Day $gone of ${facts.size}" else null, if (prev != null && !one) "Compared with " + (if (running) "the same days of " else "") + was else null)
        out.append("<div class='top'><p class='kick'>${when (kind) { "WEEK" -> "Weekly"; "MONTH" -> "Monthly"; "YEAR" -> "Yearly"; else -> "Daily" }} report</p><h1>${esc(label)}</h1>")
        out.append("<p class='lead'>${esc(review?.headline?.ifBlank { null } ?: if (own.isEmpty()) nothing else own.joinToString(", ") + ".")}</p>")
        review?.summary?.ifBlank { null }?.let { out.append("<p class='sum'>${esc(it)}</p>") }
        if (chips.isNotEmpty()) out.append("<div class='chips'>" + chips.joinToString("") { "<span>${esc(it)}</span>" } + "</div>")
        out.append("</div>")
    }

    /** "+12% on November", green or red by whether more is better. */
    private fun change(now: Double, before: Double?, less: Boolean? = false): String {
        if (one || before == null || before <= 0) return ""; val p = Math.round((now - before) / before * 100).toInt(); if (p == 0) return "same as ${esc(was)}"
        val word = if (p >= 300) "${f(now / before)} times" else "${if (p > 0) "+" else "\u2212"}${kotlin.math.abs(p)}%"
        return "<span class='${if (less == null) "" else if ((p > 0) != less) "up" else "down"}'>$word</span> ${if (p >= 300) "" else "on "}${esc(was)}"
    }

    private fun tiles() {
        val l = ArrayList<String>()
        fun tile(area: String, picture: String, name: String, value: String, under: String, run: List<Double> = emptyList(), color: String = "var(--a)") {
            l += "<div class='tile $area'><div class='hd'>${icon(picture)}<span>${esc(name)}</span></div><b>$value</b>${if (under.isBlank()) "" else "<div class='d'>$under</div>"}${if (one || run.count { it > 0 } < 2) "" else ReportArt.spark(run.take(if (running) (if (year) LifeLogic.date(today).monthValue else gone) else run.size), color)}</div>"
        }
        if (focus > 0) tile("cal", "study", "Studied", esc(LifeLogic.minutes(focus)), if (one) many(facts.sumOf { it.sessions }, "session") else change(focus.toDouble(), prev?.sumOf { it.focusMin }?.toDouble()), groups.map { g -> g.sumOf { it.focusMin }.toDouble() })
        if (cards > 0) tile("cal", "spark", "Flashcards", LifeLogic.money(cards.toDouble()), "${right * 100 / cards}% remembered", groups.map { g -> g.sumOf { it.cards }.toDouble() })
        if (done > 0) tile("cal", "check", "Tasks finished", "$done", change(done.toDouble(), prev?.let { done(it) }?.toDouble()), groups.map { done(it).toDouble() })
        if (parts.money && spent > 0) tile("mon", "money", "Spent", esc(LifeLogic.cash(spent)), if (one) many(first.life.tx.count { it.kind == Tx.EXPENSE }, "payment") else change(spent, prev?.sumOf { it.life.spent }, less = true), groups.map { g -> g.sumOf { it.life.spent } })
        if (parts.money && earned > 0) tile("mon", "money", "Received", esc(LifeLogic.cash(earned)), if (one || spent <= 0) "" else if (earned >= spent) "${esc(LifeLogic.cash(earned - spent))} left over" else "${esc(LifeLogic.cash(spent - earned))} less than spent")
        if (moods.isNotEmpty()) { val m = moods.average(); tile("jou", "journal", if (one) "Mood" else "Mood on average", "<span style='display:flex;align-items:center;gap:8px'>${ReportArt.face(Math.round(m).toInt())}${esc(LifeLogic.moodWords[Math.round(m).toInt().coerceIn(1, 5)])}</span>", if (one) "" else "${f(m)} of 5, from ${many(moods.size, "day")}") }
        if (trackers.isNotEmpty() && !one) { val kept = trackers.filter { it.first.tag != "SCALE" }.map { (t, m) -> (from..minOf(to, today)).count { LifeLogic.trackerMet(t, m[it]) }.toDouble() / gone }
            if (kept.isNotEmpty()) tile("hab", "habits", "Habits kept", "${Math.round(kept.average() * 100)}%", "of the days, over ${many(kept.size, "habit")}") }
        if (entries.isNotEmpty()) tile("jou", "journal", if (one) "Written" else "Days written about", if (one) many(entries.sumOf { LifeDay.words(it.body) }, "word") else "${entries.size}", if (one) "" else "%,d words".format(Locale.US, entries.sumOf { LifeDay.words(it.body) }), if (year) groups.map { g -> g.count { it.life.journal?.body?.isNotBlank() == true }.toDouble() } else emptyList())
        facts.sumOf { it.photos.size }.let { if (it > 0 && l.size < 8) tile("jou", "photo", "Photos", "$it", "") }
        if (l.isNotEmpty()) l.take(8).let { out.append("<div class='tiles n${it.size}'>").append(it.joinToString("")).append("</div>") }
    }

    private fun written() {
        val r = review ?: return
        val three = listOf(Triple("Went well", "star", r.wins) to "cal", Triple("To watch", "eye", r.watch) to "hab", Triple("Next", "next", r.next) to "mon").filter { it.first.third.isNotEmpty() }
        if (three.isEmpty() && r.moment.isBlank() && r.patterns.isEmpty()) return
        out.append("<section class='home'><h2><span class='dot'>${icon("spark")}</span>The $noun in words</h2>")
        if (three.isNotEmpty()) out.append("<div class='trio'>" + three.joinToString("") { (t, a) -> "<div class='$a'><h3>${icon(t.second)}${t.first}</h3>${points(t.third)}</div>" } + "</div>")
        if (r.moment.isNotBlank()) out.append("<div class='moment'>${icon("flag")}<div><h3>The moment</h3><p>${esc(r.moment)}</p></div></div>")
        if (r.patterns.isNotEmpty()) out.append("<div class='box'><h3>What went together</h3>${points(r.patterns)}</div>")
        out.append("</section>")
    }

    /** The whole period in one picture: a day's strip, a week's calendar, a month's days, a year's months. */
    private fun glance() {
        if (facts.all { it.isEmpty }) return
        when {
            // Study, plans and tracked time together; a very full day may go on to the next sheet.
            one -> section("cal", "clock", "The day from 0 to 24", whole = first.blocks.size <= 20) {
                box("", ReportArt.strip(first, full), "wide")
                if (first.blocks.isNotEmpty()) box("", first.blocks.joinToString("", "<table class='list'>", "</table>") { "<tr><td class='t'>${ReportArt.hm(it.start)} to ${ReportArt.hm(it.end)}</td><td><i style='background:${hex(it.color)}'></i>${esc(LifeText.plain(it.title))}</td><td class='n'>${LifeLogic.minutes(it.focus.toLong())}</td></tr>" }, "wide long")
            }
            week -> section("cal", "plans", "The week", whole = true) { box("", ReportArt.week(facts, full), "wide") }
            month -> section("cal", "plans", "The month at a glance", "Darker means more study. The face is how the day felt" + (if (offs.isNotEmpty()) ", and an outline marks a day off." else "."), whole = true) { box("", ReportArt.month(facts, today, full), "wide") }
            else -> {
                val top = facts.maxOf { it.focusMin }.coerceAtLeast(1).toDouble(); val by = facts.associateBy { it.day }
                fun months(cls: (DayFacts) -> String) = "<div class='months'>" + (1..12).joinToString("") { m -> val d = LifeLogic.date(from).withMonth(m); "<div><p>${esc(mon(d))}</p>${ReportArt.mini(d) { x -> by[x]?.takeIf { x <= today }?.let(cls) ?: "hx" }}</div>" } + "</div>"
                fun key(a: String, cls: List<String>, b: String) = "<div class='key'>${esc(a)} " + cls.joinToString("") { "<svg viewBox='0 0 12 12'><rect width='11' height='11' rx='2.5' class='$it'/></svg>" } + " ${esc(b)}</div>"
                section("cal", "plans", "The year in days") {
                    if (focus > 0) box("Study", months { "h${ReportArt.shade(it.focusMin / top)}" } + key("none", (0..4).map { "h$it" }, LifeLogic.minutes(top.toLong())), "wide")
                    if (moods.size > 6) box("Mood", months { mood(it)?.let { m -> "m${m.toInt().coerceIn(1, 5)}" } ?: "h0" } + key(LifeLogic.moodWords[1], (1..5).map { "m$it" }, LifeLogic.moodWords[5]), "wide")
                }
            }
        }
    }

    // ---- study ----

    /** The projects with their time, most first, each in its own colour; two of the same colour are told apart. */
    private val projects: List<Piece> = run {
        val all = facts.flatMap { it.byProject }.groupBy { it.name }.map { (n, l) -> Triple(n, l.sumOf { it.minutes }.toDouble(), hex(l.first().color)) }.filter { it.second > 0 }.sortedByDescending { it.second }
        val used = HashSet<String>(); val free = (1..8).map { "var(--s$it)" }.toMutableList(); val keep = if (all.size <= 7) all else all.take(6)
        val l = keep.map { (n, v, c) -> Piece(n, v, if (used.add(c)) c else free.removeAt(0)) }
        if (keep.size == all.size) l else l + Piece("Other projects", all.drop(6).sumOf { it.second }, "var(--other)")
    }
    /** Long times without their minutes: "387 h". */
    private fun min(v: Double) = if (v >= 6000) "${Math.round(v / 60)} h" else LifeLogic.minutes(Math.round(v))
    private fun pie(parts: List<Piece>, big: String, small: String, unit: (Double) -> String) = "<div class='pie'>${ReportArt.donut(parts, big, small)}<div class='rest'><table class='list'>" + parts.joinToString("") { "<tr><td><i style='background:${it.color}'></i>${esc(it.name)}</td><td class='n'>${esc(unit(it.value))}</td></tr>" } + "</table></div></div>"

    private fun study() {
        val best = facts.maxBy { it.focusMin }
        val say = if (focus <= 0) "" else listOfNotNull(many(facts.sumOf { it.sessions }, "session"), facts.sumOf { it.breakMin }.takeIf { it > 0 }?.let { "${LifeLogic.minutes(it)} of breaks" }, if (one) null else "${LifeLogic.minutes(focus / studied.coerceAtLeast(1))} on a study day", if (one || studied < 2) null else "longest day ${date(best.day)} with ${LifeLogic.minutes(best.focusMin)}", facts.flatMap { it.notes }.distinctBy { it.first }.size.takeIf { year && it > 0 }?.let { many(it, "note") + " written or changed" }).joinToString(", ") + "."
        section("cal", "study", "Study", say) {
            if (!one) {
                val named = projects.map { it.name }.toSet()
                val cols = groups.map { g -> val by = g.flatMap { it.byProject }; ReportArt.Col(name(g), projects.map { p -> by.filter { if (p.name == "Other projects") it.name !in named else it.name == p.name }.sumOf { it.minutes }.toDouble() to p.color }) }
                box(if (year) "Month by month" else "Day by day", ReportArt.bars(cols, ReportArt::axisMin, everyWide, tops = !month || paper, say = if (year) { v -> "${Math.round(v / 60)}h" } else ::clock, w = if (month) full else ReportArt.W) + if (projects.size > 1) ReportArt.legend(projects.map { it.name to it.color }) else "", if (month) "wide" else "")
            }
            if (projects.size > 1) box("Where the time went", pie(projects, if (focus >= 6000) "${Math.round(focus / 60.0)} h" else shortMin(focus.toDouble()), "studied", ::min))
            if (month || year) { val h = hours(); box("When you study", ReportArt.hours(h) + strongest(h)) }
            val tasks = facts.flatMap { it.byTask }.groupBy { it.name }.map { (n, l) -> Piece(LifeText.plain(n), l.sumOf { it.minutes }.toDouble(), "var(--s1)") }.filter { it.value > 0 }.sortedByDescending { it.value }
            if (tasks.isNotEmpty() && !(one && tasks.size == 1)) box("Most time on", ReportArt.rows(tasks.take(8), unit = ::min))
            val logged = facts.flatMap { it.timeLogs }.groupBy { it.name }.map { (n, l) -> Piece(n, l.sumOf { it.minutes }.toDouble(), hex(l.first().color)) }.filter { it.value > 0 }.sortedByDescending { it.value }
            if (logged.isNotEmpty() && !one) box("Other time you tracked", ReportArt.rows(logged.take(8), unit = ::min))
            if (cards > 0 && !one) box("Flashcards", ReportArt.bars(groups.map { g -> val r = g.sumOf { it.cardsRight }; ReportArt.Col(name(g), listOf(r.toDouble() to "var(--s3)", (g.sumOf { it.cards } - r).toDouble() to "var(--s2)")) }, { "${it.toInt()}" }, every, 90.0) + ReportArt.legend(listOf("Remembered" to "var(--s3)", "Forgotten" to "var(--s2)")))
            val fin = facts.flatMap { it.studyDone }
            if (fin.isNotEmpty()) {
                val by = fin.groupBy { it.project.ifBlank { "No project" } }.entries.sortedByDescending { it.value.size }
                if (year) box("Tasks finished", ReportArt.rows(by.take(8).map { (n, l) -> Piece(n, l.size.toDouble(), hex(l[0].color)) }) { "${it.toInt()}" })
                else { var left = if (month) 30 else 40; box("Finished", by.joinToString("", "<div class='cols'>", "</div>") { (n, l) -> val shown = l.take(left); left -= shown.size; if (shown.isEmpty()) "" else "<div class='${if (shown.size <= 12) "grp" else ""}'><h4>${esc(n)}, ${l.size}</h4>" + shown.joinToString("") { "<p class='pt ok'>${icon("check")}${esc(LifeText.plain(it.title))}</p>" } + "</div>" } + more(fin.size, if (month) 30 else 40), "wide long") }
            }
            val notes = facts.flatMap { it.notes }.distinctBy { it.first }.map { it.second }; val some = if (month) 10 else 14
            if (notes.isNotEmpty() && !year) box("Notes written or changed, ${notes.size}", points(notes.take(some)) + more(notes.size, some))
            val kpis = facts.flatMap { it.kpis }; if (kpis.isNotEmpty() && !year) box("Your measures", points(kpis.takeLast(16)))
            val mistakes = facts.flatMap { it.mistakes }; if (mistakes.isNotEmpty()) box("Mistakes to learn from, ${mistakes.size}", points(mistakes.take(some)) + more(mistakes.size, some))
        }
    }
    private fun shortMin(v: Double) = if (v < 60) "${v.toInt()} min" else clock(v)
    private fun clock(v: Double) = "${(v / 60).toInt()}:%02d".format((v % 60).toInt())

    /** Minutes of study for every weekday (from Monday) and hour. */
    private fun hours(): Array<LongArray> {
        val a = Array(7) { LongArray(24) }
        facts.forEach { d -> val w = LifeLogic.date(d.day).dayOfWeek.value - 1
            d.blocks.filter { it.kind == "focus" }.forEach { b -> for (h in b.start / 60..((b.end - 1) / 60).coerceAtMost(23)) { val s = maxOf(b.start, h * 60); val e = minOf(b.end, h * 60 + 60); a[w][h] += (e - s - b.breaks.sumOf { r -> (minOf(r.last, e) - maxOf(r.first, s)).coerceAtLeast(0) }).coerceAtLeast(0).toLong() } } }
        return a
    }
    private fun strongest(a: Array<LongArray>): String {
        val sum = LongArray(24) { h -> a.sumOf { it[h] } }; val all = sum.sum(); if (all < 120) return ""
        val at = (0..21).maxBy { h -> sum[h] + sum[h + 1] + sum[h + 2] }; val part = (sum[at] + sum[at + 1] + sum[at + 2]) * 100 / all
        return "<p class='mute small'>Darker means more. $part% of it was between $at:00 and ${at + 3}:00.</p>"
    }

    // ---- plans ----

    private fun plans() {
        val all = facts.flatMap { it.life.tasks }; val tasks = all.filter { it.kind == LifeKind.TASK }; val events = all.filter { it.kind == LifeKind.EVENT }
        val due = if (parts.money) facts.flatMap { it.life.bills }.filter { it.day != null && it.day > today } else emptyList(); val births = facts.flatMap { f -> f.life.birthdays.map { it to f.day } }
        section("cal", "plans", "Plans", if (tasks.isEmpty()) "" else "${tasks.count { it.flag }} of ${many(tasks.size, "task")} done.") {
            val timed = all.any { it.at != null }
            fun line(p: LifeItem) = "<tr>${if (one && !timed) "" else "<td class='t'>${if (one) p.at?.let { TimeBlocks.at(it) } ?: "" else esc(date(p.day!!))}</td>"}<td class='${if (p.flag) "done" else ""}'>${esc(LifeText.plain(p.title))}</td><td class='n state'>${if (p.kind == LifeKind.EVENT) (if (one) "event" else p.at?.let { TimeBlocks.at(it) } ?: "") else if (p.flag) "done" else if (p.day!! < today) "not done" else "to do"}</td></tr>"
            val max = if (one) 40 else if (year) 24 else 18; val seen = if (year) events.filter { it.at == null }.distinctBy { it.id } else events
            if (seen.isNotEmpty()) box(if (year) "Whole days" else "Events", seen.take(max).joinToString("", "<table class='list'>", "</table>") { line(it) } + more(seen.size, max), "long")
            if (tasks.isNotEmpty() && !year) box("Tasks", tasks.sortedWith(compareBy<LifeItem> { it.flag }.thenBy { it.day }).take(max).joinToString("", "<table class='list'>", "</table>") { line(it) } + more(tasks.size, max), "long")
            if (year && events.isNotEmpty()) box("Events", ReportArt.bars(groups.map { g -> ReportArt.Col(name(g), listOf(g.sumOf { x -> x.life.tasks.count { it.kind == LifeKind.EVENT } }.toDouble() to "var(--s7)")) }, { "${it.toInt()}" }, height = 90.0))
            if (year && tasks.isNotEmpty()) box("Tasks done", ReportArt.bars(groups.map { g -> ReportArt.Col(name(g), listOf(g.sumOf { x -> x.life.tasks.count { it.kind == LifeKind.TASK && it.flag } }.toDouble() to "var(--s1)")) }, { "${it.toInt()}" }, height = 90.0))
            if (due.isNotEmpty()) box("Still to pay", due.take(12).joinToString("", "<table class='list'>", "</table>") { "<tr><td class='t'>${esc(date(it.day!!))}</td><td>${esc(it.title)}</td><td class='n'>${esc(LifeLogic.cash(it.amount))}</td></tr>" })
            if (births.isNotEmpty()) box("Birthdays", births.take(20).joinToString("", "<table class='list'>", "</table>") { (p, d) -> "<tr><td class='t'>${if (one) icon("cake") else esc(date(d))}</td><td>${esc(p.title)}</td></tr>" })
            if (offs.isNotEmpty() && !one) box("Days off", if (offs.size <= 6) points(offs.map { "${date(it.day)}: ${it.off}" }) else points(offs.groupBy { it.off!! }.entries.sortedByDescending { it.value.size }.take(10).map { (r, l) -> if (l.size == 1) "${date(l[0].day)}: $r" else "$r: ${many(l.size, "day")}, first on ${date(l[0].day)}" }))
        }
    }

    // ---- money ----

    private fun money() {
        val here = tx.filter { it.day in from..to }; if (here.isEmpty()) return
        val out = here.filter { it.kind == Tx.EXPENSE && !it.excluded }
        section("mon", "money", "Money", "Balance now ${LifeLogic.cash(LifeLogic.total(items, tx))}.") {
            if (earned > 0) box("", "<div class='nums'>" + listOfNotNull(LifeLogic.cash(earned) to "came in", LifeLogic.cash(spent) to "went out", LifeLogic.cash(kotlin.math.abs(earned - spent)) to if (earned >= spent) "left over" else "more out than in").joinToString("") { (v, n) -> "<div><b>${esc(v)}</b><span>$n</span></div>" } + "</div>", "wide")
            if (month) { val m = YearMonth.from(LifeLogic.date(from)); box("Spent so far, day by day", ReportArt.running(MoneyMath.running(tx, m, today), MoneyMath.running(tx, m.minusMonths(1)), label.substringBefore(' ') to was, "var(--out)", ReportArt::axisMoney, LifeLogic::cash)) }
            if (week) box("Day by day", ReportArt.bars(groups.map { g -> ReportArt.Col(name(g), listOf(g.sumOf { it.life.spent } to "var(--out)")) }, ReportArt::axisMoney, say = LifeLogic::money))
            if (year) box("In and out", ReportArt.pairs(groups.map { g -> Triple(name(g), g.sumOf { it.life.earned }, g.sumOf { it.life.spent }) }, "var(--in)", "var(--out)", ReportArt::axisMoney) + ReportArt.legend(listOf("Came in" to "var(--in)", "Went out" to "var(--out)")))
            val shares = shares(if (year) 8 else 6); if (shares.size > 1) box("Where it went", pie(shares, short(spent), "spent", LifeLogic::cash))
            val list = if (one) here else out.sortedByDescending { it.amount }.take(8)
            if (list.isNotEmpty()) box(if (one) "Payments" else "Biggest payments", list.joinToString("", "<table class='list'>", "</table>") { t -> val what = listOf(LifeText.plain(t.note), if (t.kind == Tx.TRANSFER) "Transfer" else LifeLogic.categoryPath(cats, t.categoryId), t.person).filter { it.isNotBlank() }
                "<tr>${if (one) "" else "<td class='t'>${esc(date(t.day))}</td>"}<td>${esc(what.firstOrNull() ?: "No note")}${if (what.size > 1) " <span class='mute small'>${esc(what.drop(1).joinToString(", "))}</span>" else ""}</td><td class='n'>${if (t.kind == Tx.INCOME) "+" else ""}${esc(LifeLogic.cash(t.amount))}</td></tr>" })
            if (month) { val b = MoneyMath.budgets(items, tx, minOf(to, today)).filter { it.item.tag == "MONTH" }
                if (b.isNotEmpty()) box("Budgets", b.take(8).joinToString("", "<table class='rows'>", "</table>") { "<tr><td class='name'>${esc(it.name)}</td><td class='bar'><b style='width:${f((it.used * 100.0).coerceIn(1.5, 100.0))}%;background:var(${if (it.used > 1) "--bad" else "--in"})'></b></td><td class='n'>${esc(LifeLogic.cash(it.spent))} of ${esc(LifeLogic.cash(it.limit))}${if (it.used > 1) " <span class='over'>over</span>" else ""}</td></tr>" }) }
            val with = here.filter { it.person.isNotBlank() && it.kind != Tx.TRANSFER }.groupBy { it.person.trim().removePrefix("@") }.map { (n, l) -> Triple(n, l.filter { it.kind == Tx.EXPENSE }.sumOf { it.amount }, l.filter { it.kind == Tx.INCOME }.sumOf { it.amount }) }.sortedByDescending { it.second + it.third }
            if (with.isNotEmpty() && !one) box("With people", with.take(6).joinToString("", "<table class='list'>", "</table>") { (n, a, b) -> "<tr><td>${esc(n)}</td><td class='n'>${listOfNotNull(if (a > 0) esc(LifeLogic.cash(a)) + " paid" else null, if (b > 0) esc(LifeLogic.cash(b)) + " received" else null).joinToString(", ")}</td></tr>" })
            val av = LifeLogic.avoidable(tx, from, to); val wa = LifeLogic.wasted(tx, from, to); val both = out.filter { it.avoidable || it.waste }.sumOf { it.amount }
            if (both > 0) box("", "<div class='call'>${esc(listOfNotNull(if (av > 0) "${LifeLogic.cash(av)} could have been avoided" else null, if (wa > 0) "${LifeLogic.cash(wa)} was wasted" else null).joinToString(" and "))}.${if (gone >= 7) " Over a year that would be ${esc(LifeLogic.cash(Math.round(both / gone * 365).toDouble()))}." else ""}</div>", "wide")
        }
    }
    private fun short(v: Double) = if (v < 10_000) LifeLogic.cash(Math.round(v).toDouble()) else LifeLogic.sign + ReportArt.axisMoney(v)

    /** Spending by main category: the biggest [n] in their own colours, the rest together in grey. */
    private fun shares(n: Int): List<Piece> {
        val rows = LifeLogic.byCategory(items, tx, from, to).filter { it.third > 0 }; val keep = if (rows.size <= n + 1) rows else rows.take(n); val used = HashSet<Int>()
        val l = keep.map { (name, id, v) -> var c = MoneyLook.of(cats[id], cats).color; if (c >= 0 && !used.add(c)) { c = (0..7).firstOrNull { it !in used } ?: c; used += c }; Piece(name, v, if (c < 0) "var(--other)" else "var(--s${c % 8 + 1})") }
        return if (keep.size == rows.size) l else l + Piece("Everything else", rows.drop(n).sumOf { it.third }, "var(--other)")
    }

    // ---- habits ----

    private fun habits() {
        val end = minOf(to, today); val days = facts.map { it.day }
        /** How far a value goes towards what the day should have. */
        fun part(t: LifeItem, v: Double?, top: Double): Double? = when { v == null -> null; t.tag == "YESNO" -> if (v > 0) 1.0 else 0.0; t.tag == "SCALE" -> (v / 10).coerceIn(0.05, 1.0); t.amount > 0 -> (v / t.amount).coerceIn(0.0, 1.0); else -> v / top }
        val kept = if (one) null else trackers.filter { it.first.tag != "SCALE" }.map { (t, m) -> t to days.count { it <= today && LifeLogic.trackerMet(t, m[it]) } }.maxByOrNull { it.second }?.takeIf { it.second > 0 }
        section("hab", "habits", "Habits", kept?.let { (t, n) -> "Best kept: ${t.title}, on $n of ${many(gone, "day")}." }.orEmpty()) {
            if (one) box("", trackers.joinToString("", "<div class='rings'>", "</div>") { (t, m) -> val v = m[from]; val p = part(t, v, v ?: 1.0) ?: 0.0
                "<div>${ReportArt.ring(p, ink(t), if (t.tag == "YESNO") (if ((v ?: 0.0) > 0) "Yes" else "No") else if (t.tag == "SCALE") "${v?.toInt() ?: 0}" else "${Math.round(p * 100)}%")}<div><b>${esc(t.title)}</b><span class='mute small'>${esc(if (t.tag == "YESNO" || t.tag == "SCALE" || t.amount <= 0) LifeLogic.trackerValue(t, v ?: 0.0) else (if (t.tag == "COUNT" || t.tag == "AMOUNT") LifeLogic.money(v ?: 0.0) else LifeLogic.trackerValue(t, v ?: 0.0)) + " of " + LifeLogic.trackerValue(t, t.amount))}</span></div></div>" }.takeIf { trackers.isNotEmpty() }.orEmpty(), "wide")
            else if (trackers.isNotEmpty()) {
                val rows = trackers.take(12).map { (t, m) -> val top = m.filterKeys { it in from..to }.values.maxOrNull()?.takeIf { it > 0 } ?: 1.0; val met = days.count { it <= today && LifeLogic.trackerMet(t, m[it]) }
                    val cells = if (year) groups.map { g -> val l = g.filter { it.day <= today }; if (l.isEmpty()) null else if (t.tag == "SCALE") l.mapNotNull { m[it.day] }.takeIf { it.isNotEmpty() }?.average()?.div(10) else l.count { LifeLogic.trackerMet(t, m[it.day]) }.toDouble() / l.size } else days.map { part(t, m[it], top) }
                    ReportArt.HabitRow(t.title, ink(t), cells, if (t.tag == "SCALE") f(days.mapNotNull { m[it] }.average()) else if (year) "${met * 100 / gone}%" else "$met/$gone") }
                box("Day by day".takeIf { !year } ?: "Month by month", ReportArt.habitGrid(rows, if (year) groups.map { name(it).take(1) } else if (week) groups.map(::name) else days.indices.map { if (it % everyWide == 0) "${it + 1}" else "" }, full) + "<p class='mute small'>${if (year) "The fuller the colour, the more days of the month reached their goal." else "A full square is a day that reached its goal."} At the end: ${if (year) "the share of days" else "days"} reached, or the average of a scale.</p>", "wide")
                box("In numbers", trackers.take(12).filter { it.first.tag != "YESNO" }.joinToString("", "<table class='list'>", "</table>") { (t, m) -> val v = days.mapNotNull { m[it] }
                    "<tr><td>${esc(t.title)}</td><td class='n'>${if (t.tag == "SCALE") "" else esc(LifeLogic.trackerValue(t, LifeLogic.round2(v.sum())))}</td><td class='n mute small'>${esc(LifeLogic.trackerValue(t, Math.round(v.average() * 10) / 10.0).let { if (t.tag == "SCALE") f(v.average()) + " of 10" else it })} on a day</td></tr>" }.takeIf { it.contains("<tr>") }.orEmpty())
            }
            val wars = items.filter { it.kind == LifeKind.BADHABIT && it.tag == "ACTIVE" }.mapNotNull { h ->
                val l = facts.flatMap { it.warlogs }.filter { it.ref == h.id }; val slips = facts.sumOf { x -> x.life.slips.count { it.ref == h.id } }; val run = h.day?.let { end - it }?.takeIf { it >= 0 }; if (run == null && l.isEmpty() && slips == 0) return@mapNotNull null
                val next = LifeLogic.nextMilestone(run ?: 0); val said = listOfNotNull(l.count { it.tag == "WIN" }.takeIf { it > 0 }?.let { "$it resisted" }, l.count { it.tag == "URGE" }.takeIf { it > 0 }?.let { many(it, "urge") }, slips.takeIf { it > 0 }?.let { many(it, "slip") })
                "<div>${if (run == null) "" else ReportArt.ring(run.toDouble() / next.coerceAtLeast(1), "var(--hab)", "$run")}<div><b>${esc(h.title)}</b><span class='mute small'>${esc((listOfNotNull(run?.let { "clean days, ${next - it} more to $next" }) + said).joinToString(", "))}</span></div></div>" }
            if (wars.isNotEmpty()) box("War mode", wars.joinToString("", "<div class='rings'>", "</div>"))
            val goals = if (one || week) emptyList() else items.filter { it.kind == LifeKind.GOAL && it.amount > 0 && (!it.flag || LifeLogic.dayOf(it.updatedAt) in from..to) && (parts.money || it.ref == null) }
            if (goals.isNotEmpty()) box("Goals", goals.take(6).joinToString("", "<div class='rings'>", "</div>") { g -> val w = g.ref?.let { r -> items.firstOrNull { it.id == r && it.kind == LifeKind.WALLET } }; val have = if (w != null) LifeLogic.balance(w, tx) else g.amount2; val p = if (g.flag) 1.0 else have / g.amount
                fun say(v: Double) = if (w != null) LifeLogic.cash(v) else LifeLogic.money(v)
                "<div>${ReportArt.ring(p, "var(--mon)", "${Math.round(p.coerceIn(0.0, 1.0) * 100)}%")}<div><b>${esc(g.title)}</b><span class='mute small'>${esc(say(have))} of ${esc(say(g.amount) + if (w == null && g.extra.isNotBlank()) " ${g.extra}" else "")}${g.day?.let { if (g.flag) ", reached" else ", by ${esc(date(it))}" }.orEmpty()}</span></div></div>" })
            if (patterns.isNotEmpty()) box("Patterns in the numbers", points(patterns) + "<p class='mute small'>These went together. That does not say which caused which.</p>", "wide")
        }
    }
    private val patterns by lazy { if (one) emptyList() else LifeReport.patterns(facts, items, parts.money) }

    // ---- the journal ----

    private fun prose(t: String): String = LifeText.plain(t).trim().split(Regex("\n\\s*\n")).filter { it.isNotBlank() }.joinToString("") { p -> "<p>${named(p.trim()).replace("\n", "<br>")}</p>" }
    /** The names of people stand out; everything else is as it was written. */
    private fun named(s: String): String { val b = StringBuilder(); var at = 0; LifePeople.find(s, people).forEach { m -> if (m.person != null) { b.append(esc(s.substring(at, m.start))).append("<b>").append(esc(m.name)).append("</b>"); at = m.end } }; return b.append(esc(s.substring(at))).toString().replace("\u0001", "<b class='sec'>").replace("\u0002", "</b>") }
    /** In running text the name of a section is a small label in front of its words. A tag at the start of a line keeps its sign. */
    private fun labelled(t: String): String = t.replace(Regex("(?m)^#{1,6}[ \\t]+(\\S.*?)[ \\t]*#*[ \\t]*$\\s*")) { "\u0001${it.groupValues[1]}\u0002 " }
    private fun shortened(t: String, n: Int): String = labelled(LifeText.plain(t)).replace(Regex("\\s+"), " ").trim().let { s -> if (s.length <= n) s else s.take(n).substringBeforeLast(' ').let { if (it.lastIndexOf('\u0001') > it.lastIndexOf('\u0002')) it.substringBeforeLast('\u0001').trimEnd() else it } + "\u2026" }

    private fun journal() {
        val shots = if (parts.photos) facts.flatMap { it.photos } else emptyList()
        section("jou", "journal", "Journal", if (one || entries.isEmpty()) "" else "${many(entries.size, "day")} written about, %,d words.".format(Locale.US, entries.sumOf { LifeDay.words(it.body) })) {
            if (!one && !year && moods.size > 1) box("How the days felt", ReportArt.moods(facts.map(::mood), from, if (week) ReportArt.W else full), if (week) "" else "wide")
            val said = if (year) entries.filter { it.flag }.ifEmpty { entries.sortedByDescending { it.body.length }.take(6).sortedBy { it.day } }.take(12) else entries
            if (parts.journal && said.isNotEmpty()) box(if (year) (if (entries.any { it.flag }) "Days you marked" else "Some of the days") else "", said.joinToString("", "<div class='words${if (said.size < 3) " one" else ""}'>", "</div>") { e ->
                val head = if (one) "" else "<div class='day'>${e.amount.takeIf { it > 0 }?.let { ReportArt.face(it.toInt()) }.orEmpty()}${esc(date(e.day!!))}</div>"
                "<div class='entry${if (one || e.body.length > 900) " long" else ""}'>" + head + (if (one) LifeSections.of(e.body).let { l -> if (l.isEmpty()) prose(e.body) else l.joinToString("") { s -> (if (s.title.isBlank()) "" else "<h4>${esc(s.title)}</h4>") + prose(LifeSections.text(e.body, s)) } } else if (week) prose(if (e.body.length <= 1200) labelled(e.body) else shortened(e.body, 1200)) else "<p>${named(shortened(e.body, if (year) 360 else 260))}</p>") + "</div>" }, "wide long")
            if (shots.isNotEmpty()) { val n = if (one || month) 12 else if (!year) (if (paper) 8 else 9) else if (paper) 16 else 15; val pics = spread(shots, n).mapNotNull { p -> photo(p.url)?.let { "<figure><img src='$it' alt=''><figcaption>${esc(listOf(if (one) "" else date(p.day!!), LifeText.plain(p.title)).filter { it.isNotBlank() }.joinToString(", "))}</figcaption></figure>" } }
                if (pics.isNotEmpty()) box("", "<div class='photos${if (pics.size in 1..2 || pics.size == 4) " few" else ""}'>${pics.joinToString("")}</div>" + more(shots.size, pics.size), "wide long") }
            val tags = entries.flatMap { LifeDay.tags(it.body) }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(12)
            if (tags.isNotEmpty() && !one) box("What you wrote about", ReportArt.rows(tags.take(8).map { Piece("#" + it.key, it.value.toDouble(), "var(--jou)") }, false) { many(it.toInt(), "day") })
            val folk = HashMap<String, Int>(); val names = LifePeople.names(people); facts.forEach { x -> val t = HashSet<String>(); fun add(who: Map<String, LifeItem>) = who.values.forEach { t += it.title.trim() }
                x.life.journal?.let { add(names.inText(it.body)) }; x.life.tasks.forEach { add(names.inText(it.title)) }; x.photos.forEach { add(names.inText(it.title)) }; x.life.tx.forEach { add(names.inPayment(it)) }; t.forEach { folk.merge(it, 1, Int::plus) } }
            if (folk.isNotEmpty()) box("People", if (one) "<p>${esc(folk.keys.sorted().joinToString(", "))}</p>" else ReportArt.rows(folk.entries.sortedByDescending { it.value }.take(8).map { Piece(it.key, it.value.toDouble(), "var(--jou)") }, false) { many(it.toInt(), "day") })
        }
    }
    /** [n] of the photos, from as many different days as there are. */
    private fun spread(l: List<LifeItem>, n: Int): List<LifeItem> { if (l.size <= n) return l; val by = l.groupBy { it.day }.values.map { it.sortedByDescending { p -> p.flag } }; val out = ArrayList<LifeItem>(); var k = 0; while (out.size < n) { by.forEach { d -> d.getOrNull(k)?.let { out += it } }; k++ }; return out.take(n).sortedWith(compareBy({ it.day }, { it.createdAt })) }

    private fun saved() {
        val read = items.filter { it.kind == LifeKind.BOOK && it.tag == "DONE" && it.day != null && it.day in from..to }; val quotes = facts.flatMap { it.quotes }.filter { it.body.isNotBlank() }; val finds = facts.flatMap { it.finds }
        val books = facts.flatMap { it.books }.filter { b -> read.none { it.id == b.id } }
        section("home", "save", "Read and kept") {
            if (read.isNotEmpty()) box("Books finished, ${read.size}", read.take(20).joinToString("", "<table class='list'>", "</table>") { "<tr><td>${esc(it.title)}${if (it.extra.isBlank()) "" else " <span class='mute small'>${esc(it.extra)}</span>"}</td><td class='n state'>${if (it.amount > 0) "${f(it.amount)} of 5" else ""}</td></tr>" })
            if (books.isNotEmpty()) box("Books added", points(books.take(12).map { it.title }))
            if (quotes.isNotEmpty()) box("Quotes", quotes.take(if (year) 8 else 6).joinToString("") { "<blockquote>${esc(it.body.take(400))}${if (it.title.isBlank()) "" else "<cite>${esc(it.title)}</cite>"}</blockquote>" } + more(quotes.size, if (year) 8 else 6), "long")
            val pages = facts.flatMap { it.pages }.distinctBy { it.id }; if (pages.isNotEmpty()) box("Notes begun, ${pages.size}", points(pages.take(12).map { LifeNotes.name(it) }) + more(pages.size, 12))
            if (finds.isNotEmpty()) box("Saved, ${finds.size}", points(finds.take(12).map { it.title.ifBlank { it.url } }) + more(finds.size, 12))
        }
    }
}
