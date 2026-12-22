package app.focusproject.life

import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * The report of a day, week, month or year as one self-contained page: everything that was done, in numbers, graphs and
 * calendar blocks. Colours follow the phone's light or dark mode; on paper it is always light.
 */
object LifeReport {
    val KINDS = listOf("DAY" to "Day", "WEEK" to "Week", "MONTH" to "Month", "YEAR" to "Year")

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

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")
    private fun f(v: Double) = String.format(Locale.US, "%.1f", v)
    private fun hex(c: Int) = "#%06x".format(c and 0xFFFFFF)
    private fun hm(min: Int) = "%02d:%02d".format((min / 60).coerceAtMost(24), min % 60)

    /** The width charts are drawn at, about that of a phone, so that their text is as large as the text around them. */
    private const val W = 360.0
    private fun many(n: Int, what: String) = "$n $what${if (n == 1) "" else "s"}"
    /** Short forms for an axis, where the whole value would not fit. */
    private fun axisMin(v: Double) = if (v < 60) "${v.toInt()}m" else f(v / 60).removeSuffix(".0") + "h"
    private fun axisMoney(v: Double) = when { v >= 1e7 -> f(v / 1e6).removeSuffix(".0") + "M"; v >= 10_000 -> f(v / 1000).removeSuffix(".0") + "k"; else -> LifeLogic.money(Math.round(v).toDouble()) }

    /** A bar of a chart: its label, the parts it is stacked from (value to CSS colour), and what a tap shows. */
    private class Col(val label: String, val parts: List<Pair<Double, String>>, val tip: String)

    /** Vertical bars, stacked, with a 2 px gap between parts and three quiet grid lines. */
    private fun bars(cols: List<Col>, unit: (Double) -> String, every: Int = 1): String {
        val top = cols.maxOfOrNull { c -> c.parts.sumOf { it.first } }?.takeIf { it > 0 } ?: return ""
        val w = W; val h = 120.0; val left = 38.0; val slot = (w - left) / cols.size; val bw = minOf(24.0, slot * 0.72)
        return buildString {
            append("<svg viewBox='0 0 $w ${h + 24}' role='img'>")
            for (g in 1..2) { val y = h - h * g / 2 * 0.94; append("<line x1='$left' x2='$w' y1='${f(y)}' y2='${f(y)}' class='grid'/><text x='${left - 6}' y='${f(y + 4)}' class='ax' text-anchor='end'>${esc(unit(top * g / 2))}</text>") }
            append("<line x1='$left' x2='$w' y1='$h' y2='$h' class='base'/>")
            cols.forEachIndexed { i, c ->
                val x = left + slot * i + (slot - bw) / 2; var y = h
                val parts = c.parts.filter { it.first > 0 }
                append("<g data-tip='${esc(c.tip)}'><rect x='${f(left + slot * i)}' y='0' width='${f(slot)}' height='$h' fill='transparent'/>")
                parts.forEachIndexed { k, (v, color) ->
                    val ph = maxOf(v / top * h * 0.94, 1.5); val last = k == parts.size - 1; val draw = if (last) ph else maxOf(ph - 2, 1.0)
                    val yy = y - ph + (ph - draw)
                    if (last) { val r = minOf(4.0, bw / 2, draw); append("<path d='M${f(x)} ${f(yy + draw)}V${f(yy + r)}Q${f(x)} ${f(yy)} ${f(x + r)} ${f(yy)}H${f(x + bw - r)}Q${f(x + bw)} ${f(yy)} ${f(x + bw)} ${f(yy + r)}V${f(yy + draw)}Z' style='fill:$color'/>") }
                    else append("<rect x='${f(x)}' y='${f(yy)}' width='${f(bw)}' height='${f(draw)}' style='fill:$color'/>")
                    y -= ph
                }
                append("</g>")
                if (i % every == 0) append("<text x='${f(left + slot * i + slot / 2)}' y='${h + 16}' class='ax' text-anchor='middle'>${esc(c.label)}</text>")
            }
            append("</svg>")
        }
    }

    /** Named rows with a bar and a value: the readable form for categories and tasks. */
    private fun rows(l: List<Triple<String, Double, String>>, unit: (Double) -> String): String {
        val top = l.maxOfOrNull { it.second }?.takeIf { it > 0 } ?: return ""; val sum = l.sumOf { it.second }
        return l.joinToString("", "<table class='rows'>", "</table>") { (n, v, c) -> "<tr><td class='name'><i style='background:$c'></i>${esc(n)}</td><td class='bar'><b style='width:${f(maxOf(v / top * 100, 1.0))}%;background:$c'></b></td><td class='n'>${esc(unit(v))}</td><td class='n mute'>${(v / sum * 100).toInt()}%</td></tr>" }
    }

    private fun legend(l: List<Pair<String, String>>) = l.joinToString("", "<div class='legend'>", "</div>") { (n, c) -> "<span><i style='background:$c'></i>${esc(n)}</span>" }

    /** One day from 0 to 24 on a strip, breaks shown as gaps in the colour. */
    private fun ribbon(d: DayFacts): String {
        val w = W; val b = d.blocks; if (b.isEmpty()) return ""
        val lanes = TimeBlocks.lanes(b); val rows = (lanes.maxOfOrNull { it.second } ?: 1); val lh = if (rows == 1) 40.0 else 28.0; val h = rows * lh
        return buildString {
            append("<svg viewBox='0 0 $w ${h + 20}' role='img'><rect width='$w' height='$h' rx='8' class='track'/>")
            for (t in 3..21 step 3) append("<line x1='${f(w * t / 24)}' x2='${f(w * t / 24)}' y1='0' y2='$h' class='grid'/>")
            b.forEachIndexed { i, x ->
                val px = w * x.start / 1440; val pw = maxOf(w * x.minutes / 1440, 3.0); val y = lanes[i].first * lh + 2
                append("<g data-tip='${esc("${hm(x.start)} to ${hm(x.end)}  ${x.title}" + if (x.sub.isBlank()) "" else ", ${x.sub}")}'><rect x='${f(px)}' y='${f(y)}' width='${f(pw)}' height='${f(lh - 4)}' rx='4' fill='${hex(x.color)}'/>")
                x.breaks.forEach { r -> append("<rect x='${f(w * r.first / 1440)}' y='${f(y)}' width='${f(w * (r.last - r.first) / 1440)}' height='${f(lh - 4)}' class='brk'/>") }
                append("</g>")
            }
            for (t in 0..24 step 3) append("<text x='${f((w * t / 24).coerceIn(6.0, w - 8))}' y='${h + 15}' class='ax' text-anchor='middle'>$t</text>")
            append("</svg>")
        }
    }

    /** A week as a calendar: seven columns, blocks at their real time. */
    private fun week(facts: List<DayFacts>): String {
        val all = facts.flatMap { it.blocks }; if (all.isEmpty()) return ""
        val from = all.minOf { it.start } / 60 * 60; val to = minOf(1440, (all.maxOf { it.end } + 59) / 60 * 60); val px = 0.42
        val h = (to - from) * px; val left = 22.0; val w = W; val cw = (w - left) / 7
        return buildString {
            append("<svg viewBox='0 0 $w ${f(h + 26)}' role='img'>")
            for (t in from..to step 120) append("<line x1='$left' x2='$w' y1='${f(22 + (t - from) * px)}' y2='${f(22 + (t - from) * px)}' class='grid'/><text x='${left - 5}' y='${f(26 + (t - from) * px)}' class='ax' text-anchor='end'>${t / 60}</text>")
            facts.take(7).forEachIndexed { i, d ->
                val x0 = left + cw * i; val date = LifeLogic.date(d.day)
                if (d.off != null) append("<rect x='${f(x0 + 1)}' y='20' width='${f(cw - 2)}' height='${f(h + 4)}' rx='6' class='offday'/>")
                append("<text x='${f(x0 + cw / 2)}' y='13' class='ax' text-anchor='middle'>${date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())} ${date.dayOfMonth}</text>")
                val lanes = TimeBlocks.lanes(d.blocks)
                d.blocks.forEachIndexed { k, b ->
                    val (lane, n) = lanes[k]; val bw = (cw - 4) / n
                    append("<g data-tip='${esc("${hm(b.start)} to ${hm(b.end)}  ${b.title}")}'><rect x='${f(x0 + 2 + bw * lane)}' y='${f(22 + (b.start - from) * px)}' width='${f(bw - 1)}' height='${f(maxOf(b.minutes * px - 1, 2.0))}' rx='3' fill='${hex(b.color)}'/>")
                    b.breaks.forEach { r -> append("<rect x='${f(x0 + 2 + bw * lane)}' y='${f(22 + (r.first - from) * px)}' width='${f(bw - 1)}' height='${f((r.last - r.first) * px)}' class='brk'/>") }
                    append("</g>")
                }
            }
            append("</svg>")
        }
    }

    /** Squares for a run of days, weeks as columns, darker for more. */
    private fun heat(facts: List<DayFacts>, value: (DayFacts) -> Double, tip: (DayFacts) -> String): String {
        val top = facts.maxOf(value).takeIf { it > 0 } ?: return ""; val first = LifeLogic.date(facts.first().day).dayOfWeek.value - 1
        val weeks = (facts.size + first + 6) / 7; val c = minOf(26.0, W / weeks); val gap = if (c < 12) 1.0 else 2.0
        return buildString {
            append("<svg viewBox='0 0 $W ${f(c * 7)}' role='img'>")
            facts.forEachIndexed { i, d -> val k = i + first; val v = value(d) / top; val step = if (v <= 0) 0 else 1 + (v * 3.99).toInt().coerceAtMost(3)
                append("<rect data-tip='${esc(tip(d))}' x='${f(k / 7 * c)}' y='${f(k % 7 * c)}' width='${f(c - gap)}' height='${f(c - gap)}' rx='${if (c < 12) 1 else 3}' class='h$step${if (d.off != null) " off" else ""}'/>") }
            append("</svg>")
        }
    }

    /** What goes with what: only said when there are enough days on both sides to mean anything. */
    fun patterns(facts: List<DayFacts>, items: List<LifeItem>): List<String> {
        val mood = facts.mapNotNull { d -> d.life.journal?.amount?.takeIf { it > 0 }?.let { d to it } }
        val out = mutableListOf<String>()
        fun compare(l: List<Pair<DayFacts, Double>>, what: String, high: String, low: String, by: (DayFacts) -> Double?) {
            val have = l.mapNotNull { (d, m) -> by(d)?.let { it to m } }; if (have.size < 8) return
            val mid = have.map { it.first }.sorted()[have.size / 2]
            val a = have.filter { it.first >= mid }; val b = have.filter { it.first < mid }; if (a.size < 4 || b.size < 4) return
            val x = a.map { it.second }.average(); val y = b.map { it.second }.average(); if (kotlin.math.abs(x - y) < 0.4) return
            out += "Your $what was ${f(x)} on days with ${if (x > y) "" else "even "}$high, and ${f(y)} on days with $low (${a.size} and ${b.size} days)."
        }
        compare(mood, "mood", "more study than usual", "less") { it.focusMin.toDouble() }
        compare(mood, "mood", "more spending than usual", "less") { it.life.spent }
        items.filter { it.kind == LifeKind.TRACKER && it.tag != "YESNO" }.take(8).forEach { t ->
            val by = items.filter { it.kind == LifeKind.TRACK && it.ref == t.id }
            compare(mood, "mood", "more ${t.title}", "less") { d -> LifeLogic.trackerDay(t, by, d.day) }
        }
        facts.filter { it.focusMin > 0 }.takeIf { it.size >= 10 }?.groupBy { LifeLogic.date(it.day).dayOfWeek }?.mapValues { e -> e.value.map { it.focusMin }.average() }?.let { m ->
            if (m.size >= 5) { val best = m.maxBy { it.value }; out += "You study most on ${best.key.getDisplayName(TextStyle.FULL, Locale.getDefault())}s: ${LifeLogic.minutes(best.value.toLong())} on average." }
        }
        return out
    }

    private fun delta(now: Double, before: Double?, less: Boolean = false): String {
        if (before == null || before <= 0 || now == before) return ""
        val p = ((now - before) / before * 100).toInt(); if (p == 0) return ""
        return "<small class='${if ((p > 0) != less) "up" else "down"}'>${if (p > 0) "+" else ""}$p%</small>"
    }

    /** A little Markdown, for the AI's review. */
    private fun md(s: String): String = s.lines().joinToString("\n") { l ->
        val t = esc(l.trim()).replace(Regex("\\*\\*(.+?)\\*\\*"), "<b>$1</b>")
        when { t.isEmpty() -> ""; t.startsWith("#") -> "<h3>${t.trimStart('#').trim()}</h3>"; t.startsWith("- ") || t.startsWith("* ") -> "<p class='li'>${t.drop(2)}</p>"; else -> "<p>$t</p>" }
    }

    /**
     * [facts] are the days of the period, [before] those of the one before it, for "+12%". [photo] turns a stored picture
     * into something the page can show. [review] is the AI's text, if it was asked for.
     */
    fun html(kind: String, label: String, facts: List<DayFacts>, before: List<DayFacts>, items: List<LifeItem>, tx: List<MoneyTx>, review: String = "", photo: (String) -> String? = { null }, dark: Boolean = false): String {
        val from = facts.first().day; val to = facts.last().day; val one = facts.size == 1; val d = facts.first()
        val cats = items.filter { it.kind == LifeKind.CATEGORY }.associateBy { it.id }
        val today = LifeLogic.today()
        val sb = StringBuilder()
        fun card(title: String, area: String, body: String, note: String = "") { if (body.isNotBlank()) sb.append("<section class='$area'><h2>${esc(title)}</h2>${if (note.isBlank()) "" else "<p class='mute'>${esc(note)}</p>"}$body</section>") }
        val focus = facts.sumOf { it.focusMin }; val spent = facts.sumOf { it.life.spent }; val earned = facts.sumOf { it.life.earned }
        val done = facts.sumOf { x -> x.life.tasks.count { it.kind == LifeKind.TASK && it.flag } + x.studyDone.size }
        val cards = facts.sumOf { it.cards }; val right = facts.sumOf { it.cardsRight }
        val moods = facts.mapNotNull { x -> x.life.journal?.amount?.takeIf { it > 0 } }; val words = facts.sumOf { x -> x.life.journal?.let { LifeDay.words(it.body) } ?: 0 }
        val offs = facts.filter { it.off != null }
        val gone = facts.count { it.day <= today }.coerceAtLeast(1)
        // A period still running is held against as many days of the one before, not against all of it.
        val b = (if (gone < facts.size) before.take(gone) else before).takeIf { it.isNotEmpty() }

        // ---- the headline ----
        val tiles = mutableListOf<Triple<String, String, String>>()
        fun tile(v: String, l: String, area: String, extra: String = "") { tiles += Triple("$v$extra", l, area) }
        tile(LifeLogic.minutes(focus), "studied", "cal", delta(focus.toDouble(), b?.sumOf { it.focusMin }?.toDouble()))
        if (cards > 0) tile("$cards", "flashcards, ${right * 100 / cards}% right", "cal", delta(cards.toDouble(), b?.sumOf { it.cards }?.toDouble()))
        tile("$done", "tasks finished", "cal", delta(done.toDouble(), b?.let { l -> l.sumOf { x -> x.life.tasks.count { it.kind == LifeKind.TASK && it.flag } + x.studyDone.size } }?.toDouble()))
        tile(LifeLogic.money(spent), "spent", "mon", delta(spent, b?.sumOf { it.life.spent }, less = true))
        if (earned > 0) tile(LifeLogic.money(earned), "received", "mon")
        if (moods.isNotEmpty()) tile(if (one) LifeLogic.moodWords[moods[0].toInt().coerceIn(0, 5)] else f(moods.average()), if (one) "mood" else "mood, of 5", "jou")
        if (words > 0) tile("$words", "words written", "jou")
        facts.sumOf { it.photos.size }.let { if (it > 0) tile("$it", "photo${if (it == 1) "" else "s"}", "jou") }
        if (!one) tile("${facts.count { it.focusMin > 0 }}", "study days of ${facts.count { it.day <= today }}", "cal")
        if (offs.isNotEmpty() && !one) tile("${offs.size}", "day${if (offs.size == 1) "" else "s"} off", "off")
        sb.append("<header><p>${KINDS.first { it.first == kind }.second} report</p><h1>${esc(label)}</h1>${if (one && d.off != null) "<span class='offchip'>Day off: ${esc(d.off)}</span>" else ""}</header>")
        sb.append(tiles.joinToString("", "<div class='tiles'>", "</div>") { (v, l, a) -> "<div class='tile $a'><b>$v</b><span>${esc(l)}</span></div>" })
        if (facts.all { it.isEmpty }) sb.append("<section><p>Nothing is recorded for this ${KINDS.first { it.first == kind }.second.lowercase()} yet.</p></section>")
        if (review.isNotBlank()) card("Review", "jou", md(review))

        // ---- time ----
        val proj = facts.flatMap { it.byProject }.groupBy { it.name }.map { (n, l) -> Triple(n, l.sumOf { it.minutes }.toDouble(), hex(l.first().color)) }.sortedByDescending { it.second }
        val min = { v: Double -> LifeLogic.minutes(v.toLong()) }
        val time = buildString {
            if (one) append(ribbon(d)) else if (kind == "WEEK") append(week(facts))
            if (!one) {
                val groups = if (kind == "YEAR") facts.groupBy { LifeLogic.date(it.day).monthValue }.values.toList() else facts.map { listOf(it) }
                append(bars(groups.map { g -> val x = LifeLogic.date(g[0].day); val sum = g.sumOf { it.focusMin }
                    Col(if (kind == "YEAR") x.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()) else if (kind == "WEEK") x.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()) else "${x.dayOfMonth}",
                        proj.map { p -> g.flatMap { it.byProject }.filter { it.name == p.first }.sumOf { it.minutes }.toDouble() to p.third }, (if (kind == "YEAR") x.month.getDisplayName(TextStyle.FULL, Locale.getDefault()) else LifeLogic.dayLabel(g[0].day)) + ": " + LifeLogic.minutes(sum)) }, ::axisMin, if (kind == "MONTH") 5 else 1))
                if (kind == "YEAR") append(heat(facts.filter { it.day <= today }.ifEmpty { facts }, { it.focusMin.toDouble() }) { "${LifeLogic.dayLabel(it.day)}: ${LifeLogic.minutes(it.focusMin)}" })
            }
            if (proj.isNotEmpty()) append("<h3>By project</h3>" + rows(proj, min))
            val tasks = facts.flatMap { it.byTask }.groupBy { it.name }.map { (n, l) -> Triple(n, l.sumOf { it.minutes }.toDouble(), hex(l.first().color)) }.sortedByDescending { it.second }
            if (tasks.isNotEmpty()) append("<h3>By task</h3>" + rows(tasks.take(12), min))
            if (one && d.blocks.isNotEmpty()) append("<h3>Hour by hour</h3><table class='list'>" + d.blocks.joinToString("") { "<tr><td class='t'>${hm(it.start)} to ${hm(it.end)}</td><td><i style='background:${hex(it.color)}'></i>${esc(it.title)} <span class='mute'>${esc(it.sub)}</span></td><td class='n'>${LifeLogic.minutes(it.focus.toLong())}</td></tr>" } + "</table>")
            val logs = facts.flatMap { it.timeLogs }.groupBy { it.name }.map { (n, l) -> Triple(n, l.sumOf { it.minutes }.toDouble(), hex(l.first().color)) }.sortedByDescending { it.second }
            if (logs.isNotEmpty()) append("<h3>Tracked time</h3>" + rows(logs, min))
        }
        card("Time", "cal", time, if (focus > 0) "${many(facts.sumOf { it.sessions }, "session")}, ${LifeLogic.minutes(facts.sumOf { it.breakMin })} of breaks" + (if (!one) ", ${LifeLogic.minutes(focus / facts.count { it.focusMin > 0 }.coerceAtLeast(1))} on a study day" else "") else "")

        // ---- study ----
        fun list(l: List<String>) = l.joinToString("") { "<p class='li'>${esc(it)}</p>" }
        val study = buildString {
            if (cards > 0 && !one) append("<h3>Flashcards a day</h3>" + bars(facts.map { x -> Col("${LifeLogic.date(x.day).dayOfMonth}", listOf(x.cardsRight.toDouble() to "var(--s3)", (x.cards - x.cardsRight).toDouble() to "var(--s2)"), "${LifeLogic.dayLabel(x.day)}: ${x.cards} cards, ${x.cardsRight} right") }.takeIf { it.size <= 31 }.orEmpty(), { "${it.toInt()}" }, if (facts.size > 7) 5 else 1) + (if (facts.size <= 31) legend(listOf("Remembered" to "var(--s3)", "Forgotten" to "var(--s2)")) else ""))
            facts.flatMap { it.studyDone }.let { if (it.isNotEmpty()) append("<h3>Finished, ${it.size}</h3>" + list(it.take(30))) }
            facts.flatMap { it.notes }.distinctBy { it.first }.let { if (it.isNotEmpty()) append("<h3>Notes written or changed, ${it.size}</h3>" + list(it.take(20).map { n -> n.second })) }
            facts.flatMap { it.kpis }.let { if (it.isNotEmpty()) append("<h3>Your measures</h3>" + list(it.take(30))) }
            facts.flatMap { it.mistakes }.let { if (it.isNotEmpty()) append("<h3>Mistakes noted, ${it.size}</h3>" + list(it.take(20))) }
        }
        card("Study", "cal", study)

        // ---- plans ----
        val plans = facts.flatMap { it.life.tasks }
        if (plans.isNotEmpty()) card("Plans", "cal", if (one || plans.size <= 25) plans.joinToString("", "<table class='list'>", "</table>") { p -> "<tr><td class='t'>${if (one) p.at?.let { TimeBlocks.at(it) } ?: "" else LifeLogic.date(p.day!!).let { "${it.dayOfMonth}/${it.monthValue}" }}</td><td class='${if (p.flag) "done" else ""}'>${esc(p.title)}</td><td class='n mute'>${if (p.kind == LifeKind.EVENT) "event" else if (p.flag) "done" else "open"}</td></tr>" }
            else "<p>${plans.count { it.kind == LifeKind.TASK && it.flag }} of ${plans.count { it.kind == LifeKind.TASK }} tasks done, ${plans.count { it.kind == LifeKind.EVENT }} events.</p>")

        // ---- money ----
        val inTx = tx.filter { it.day in from..to }
        val money = buildString {
            if (inTx.isEmpty()) return@buildString
            if (!one) { val groups = if (kind == "YEAR") facts.groupBy { LifeLogic.date(it.day).monthValue }.values.toList() else facts.map { listOf(it) }
                append(bars(groups.map { g -> val x = LifeLogic.date(g[0].day); val v = g.sumOf { it.life.spent }; val waste = LifeLogic.wasted(tx, g.first().day, g.last().day).coerceAtMost(v)
                    Col(if (kind == "YEAR") x.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()) else if (kind == "WEEK") x.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()) else "${x.dayOfMonth}", listOf(v - waste to "var(--s1)", waste to "var(--s2)"),
                        (if (kind == "YEAR") x.month.getDisplayName(TextStyle.FULL, Locale.getDefault()) else LifeLogic.dayLabel(g[0].day)) + ": spent ${LifeLogic.money(v)}" + if (waste > 0) ", ${LifeLogic.money(waste)} wasted" else "") }, ::axisMoney, if (kind == "MONTH") 5 else 1))
                if (inTx.any { it.waste }) append(legend(listOf("Spent" to "var(--s1)", "Wasted" to "var(--s2)"))) }
            val by = LifeLogic.byCategory(items, tx, from, to).map { it.first to it.third }.filter { it.second > 0 }.sortedByDescending { it.second }
            val shown = if (by.size <= 8) by else by.take(7) + ("Other" to by.drop(7).sumOf { it.second })
            if (shown.isNotEmpty()) append("<h3>Where it went</h3>" + rows(shown.mapIndexed { i, (n, v) -> Triple(n, v, if (n == "Other") "var(--other)" else "var(--s${i % 8 + 1})") }) { LifeLogic.money(it) })
            val av = LifeLogic.avoidable(tx, from, to); val wa = LifeLogic.wasted(tx, from, to)
            if (av > 0 || wa > 0) append("<p class='callout'>${listOfNotNull(if (av > 0) "${LifeLogic.money(av)} avoidable" else null, if (wa > 0) "${LifeLogic.money(wa)} wasted" else null).joinToString(", ")}. A year like this: ${LifeLogic.money(inTx.filter { it.kind == Tx.EXPENSE && !it.excluded && (it.avoidable || it.waste) }.sumOf { it.amount } / gone * 365)}.</p>")
            val list = if (one) inTx else inTx.filter { it.kind == Tx.EXPENSE && !it.excluded }.sortedByDescending { it.amount }.take(8)
            append((if (one) "<h3>Transactions</h3>" else "<h3>Biggest payments</h3>") + list.joinToString("", "<table class='list'>", "</table>") { t -> "<tr><td>${esc(listOf(if (t.kind == Tx.TRANSFER) "Transfer" else LifeLogic.categoryPath(cats, t.categoryId).ifBlank { "Uncategorised" }, t.note, t.person).filter { it.isNotBlank() }.joinToString(" · "))}</td><td class='n'>${if (t.kind == Tx.INCOME) "+" else if (t.kind == Tx.EXPENSE) "-" else ""}${LifeLogic.money(t.amount)}</td></tr>" })
            if (kind == "MONTH") items.filter { it.kind == LifeKind.BUDGET && it.tag == "MONTH" }.let { bs -> if (bs.isNotEmpty()) append("<h3>Budgets</h3><table class='rows'>" + bs.joinToString("") { x -> val s = LifeLogic.spent(tx, x.ref?.let { r -> LifeLogic.childrenOf(cats.values.toList(), r) }, from, to); val p = if (x.amount > 0) s / x.amount * 100 else 0.0
                "<tr><td class='name'>${esc(x.title.ifBlank { x.ref?.let { r -> cats[r]?.title } ?: "Overall" })}</td><td class='bar'><b style='width:${f(p.coerceIn(1.0, 100.0))}%;background:var(${if (p > 100) "--bad" else "--s1"})'></b></td><td class='n'>${LifeLogic.money(s)} of ${LifeLogic.money(x.amount)}${if (p > 100) ", over" else ""}</td></tr>" } + "</table>") }
        }
        card("Money", "mon", money, if (inTx.isNotEmpty()) "Balance now ${LifeLogic.money(LifeLogic.total(items, tx))}" else "")
        facts.flatMap { it.life.bills }.filter { it.day != null && it.day > today }.let { if (it.isNotEmpty()) card("Still to pay", "mon", list(it.map { x -> "${x.title}, ${LifeLogic.money(x.amount)}, ${LifeLogic.dayLabel(x.day)}" })) }

        // ---- habits ----
        val habits = buildString {
            val lines = items.filter { it.kind == LifeKind.TRACKER }.mapNotNull { t ->
                val logs = items.filter { it.kind == LifeKind.TRACK && it.ref == t.id }; val v = facts.map { LifeLogic.trackerDay(t, logs, it.day) }; val have = v.filterNotNull(); if (have.isEmpty()) return@mapNotNull null
                val top = have.max().takeIf { it > 0 } ?: 1.0
                val spark = if (one || facts.size > 31) "" else "<svg class='spark' style='width:${if (facts.size <= 7) 56 else 100}px' viewBox='0 0 ${facts.size * 6} 20' preserveAspectRatio='none'>" + v.mapIndexed { i, x -> val h = maxOf((x ?: 0.0) / top * 19, 1.5); "<rect x='${i * 6}' y='${f(20 - h)}' width='4' height='${f(h)}' rx='1' class='${if (x == null || x == 0.0) "h0" else "hab1"}'/>" }.joinToString("") + "</svg>"
                "<tr><td>${esc(t.title)}</td><td>$spark</td><td class='n'>${esc(if (one) LifeLogic.trackerValue(t, have[0]) + (if (t.amount > 0) " of ${LifeLogic.trackerValue(t, t.amount)}" else "") else if (t.tag == "YESNO") "${have.count { it > 0 }} yes" else if (t.tag == "SCALE" || t.tag == "AMOUNT") "avg ${LifeLogic.trackerValue(t, Math.round(have.average() * 10) / 10.0)}" else LifeLogic.trackerValue(t, have.sum()))}</td><td class='n mute'>${if (one) "" else many(have.size, "day")}</td></tr>"
            }
            if (lines.isNotEmpty()) append("<table class='list'>" + lines.joinToString("") + "</table>")
            val wars = items.filter { it.kind == LifeKind.BADHABIT && it.tag == "ACTIVE" }
            if (wars.isNotEmpty()) append("<h3>War mode</h3><table class='list'>" + wars.joinToString("") { h -> val l = facts.flatMap { it.warlogs }.filter { it.ref == h.id }; val s = facts.flatMap { it.life.slips }.count { it.ref == h.id }
                "<tr><td>${esc(h.title)}</td><td class='n'>${LifeLogic.runDays(h)} clean days</td><td class='n mute'>${listOfNotNull(l.count { it.tag == "WIN" }.takeIf { it > 0 }?.let { "$it resisted" }, l.count { it.tag == "URGE" }.takeIf { it > 0 }?.let { many(it, "urge") }, s.takeIf { it > 0 }?.let { "$it slip${if (it == 1) "" else "s"}" }).joinToString(", ")}</td></tr>" } + "</table>")
        }
        card("Habits", "hab", habits)
        if (!one) patterns(facts, items).let { if (it.isNotEmpty()) card("Patterns", "hab", list(it), "Things that went together. That does not say which caused which.") }

        // ---- journal ----
        val journal = buildString {
            if (moods.size > 1) append("<h3>Mood</h3>" + if (facts.size <= 31) bars(facts.map { x -> val m = x.life.journal?.amount ?: 0.0; Col("${LifeLogic.date(x.day).dayOfMonth}", listOf(m to "var(--s7)"), LifeLogic.dayLabel(x.day) + ": " + (if (m > 0) LifeLogic.moodWords[m.toInt().coerceIn(0, 5)] else "no mood")) }, { f(it).removeSuffix(".0") }, if (facts.size > 7) 5 else 1) else heat(facts.filter { it.day <= today }.ifEmpty { facts }, { it.life.journal?.amount ?: 0.0 }) { x -> LifeLogic.dayLabel(x.day) + ": " + (x.life.journal?.amount?.takeIf { it > 0 }?.let { LifeLogic.moodWords[it.toInt().coerceIn(0, 5)] } ?: "no mood") })
            facts.mapNotNull { it.life.journal }.filter { it.body.isNotBlank() }.let { l -> if (l.isNotEmpty() && kind != "YEAR") l.forEach { e ->
                if (!one) append("<h3>${esc(LifeLogic.dayLabel(e.day))}</h3>")
                LifeSections.of(e.body).ifEmpty { listOf(null) }.forEach { s -> val t = s?.let { LifeSections.text(e.body, it) } ?: e.body; if (s != null && s.title.isNotBlank()) append("<h4>${esc(s.title)}</h4>"); append("<p>${esc(if (one || kind == "WEEK") t else t.take(500)).replace("\n", "<br>")}</p>") }
            } else if (l.isNotEmpty()) append("<p>${l.size} ${if (l.size == 1) "entry" else "entries"}.</p>") }
            facts.flatMap { it.photos }.take(if (one) 12 else 9).mapNotNull { p -> photo(p.url)?.let { "<figure><img src='$it' alt=''><figcaption>${esc(p.title)}</figcaption></figure>" } }.let { if (it.isNotEmpty()) append("<div class='photos'>" + it.joinToString("") + "</div>") }
        }
        card("Journal", "jou", journal)
        val folk = LifePeople.people(items).map { p -> p to facts.count { x -> (listOfNotNull(x.life.journal?.body) + x.life.tasks.map { it.title } + x.photos.map { it.title }).any { LifePeople.isAbout(it, p, LifePeople.people(items)) } || x.life.tx.any { LifePeople.isAbout(it, p, LifePeople.people(items)) } } }.filter { it.second > 0 }.sortedByDescending { it.second }
        if (folk.isNotEmpty()) card("People", "jou", "<p>" + folk.take(20).joinToString(", ") { (p, n) -> esc(p.title) + if (one) "" else " (${n} day${if (n == 1) "" else "s"})" } + "</p>")
        facts.flatMap { it.life.birthdays }.let { if (it.isNotEmpty()) card("Birthdays", "jou", list(it.map { p -> p.title })) }
        val saved = facts.flatMap { it.quotes }.map { "<blockquote>${esc(it.body)}${if (it.title.isBlank()) "" else "<cite>${esc(it.title)}</cite>"}</blockquote>" } + facts.flatMap { it.books }.map { "<p class='li'>Book: ${esc(it.title)}</p>" } + facts.flatMap { it.finds }.map { "<p class='li'>${esc(it.title.ifBlank { it.url })}</p>" }
        if (saved.isNotEmpty()) card("Saved", "jou", saved.take(30).joinToString(""))
        if (offs.isNotEmpty() && !one) card("Days off", "off", list(offs.map { "${LifeLogic.dayLabel(it.day)}: ${it.off}" }))
        return page(sb.toString(), dark)
    }

    private const val LIGHT = "--bg:#f4f4f2;--card:#ffffff;--ink:#191919;--mute:#666666;--line:#e4e4e0;--s1:#257de0;--s2:#f47230;--s3:#00b894;--s4:#f2a600;--s5:#ee7fac;--s6:#008a17;--s7:#6a4ce2;--s8:#ec4647;--h0:#e9e9e5;--h1:#cce3fd;--h2:#7fb6f3;--h3:#257de0;--h4:#0e3d7e;--other:#9aa0a6;--bad:#c62828;--good:#1b7a34;--brk:rgba(255,255,255,.55)"
    private const val DARK = "--bg:#101010;--card:#191919;--ink:#efefef;--mute:#9c9c9c;--line:#333333;--s1:#338ced;--s2:#e76624;--s3:#00a888;--s4:#d28e05;--s5:#e24d8b;--s6:#0aac23;--s7:#9887ef;--s8:#eb6263;--h0:#2a2a2a;--h1:#0e3d7e;--h2:#1f63b4;--h3:#338ced;--h4:#a9d0fb;--other:#7d8288;--bad:#ff8a80;--good:#7bd88f;--brk:rgba(0,0,0,.5)"

    private fun page(body: String, dark: Boolean) = """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><style>
:root{${if (dark) DARK else LIGHT};--jou:#7e57c2;--mon:#0b8043;--hab:#e8590c;--cal:#1e6fd9;--off:#00a3a3}
@media print{:root{$LIGHT}body{background:#fff!important}section,.tile{break-inside:avoid;border:1px solid var(--line)}}
*{box-sizing:border-box}body{margin:0;padding:14px;background:var(--bg);color:var(--ink);font:15px/1.5 sans-serif;-webkit-print-color-adjust:exact;print-color-adjust:exact;max-width:820px;margin:auto}
header{background:linear-gradient(120deg,#1e6fd9,#7e57c2 60%,#c2477f);color:#fff;border-radius:20px;padding:20px 18px;margin-bottom:12px}header p{margin:0;opacity:.9}h1{font-size:25px;line-height:1.2;margin:2px 0 0}
.offchip{display:inline-block;margin-top:10px;background:#fff;color:#006b6b;border-radius:99px;padding:4px 12px;font-weight:600}
.tiles{display:grid;grid-template-columns:repeat(auto-fit,minmax(138px,1fr));gap:10px;margin-bottom:12px}.tile{background:var(--card);border-radius:16px;padding:12px 14px;border-top:4px solid var(--a)}.tile b{display:block;font-size:21px;line-height:1.25}.tile span{color:var(--mute);font-size:13px}.tile small{font-size:12px;margin-left:6px;font-weight:600}.up{color:var(--good)}.down{color:var(--bad)}
.jou{--a:var(--jou)}.mon{--a:var(--mon)}.hab{--a:var(--hab)}.cal{--a:var(--cal)}.off{--a:var(--off)}
section{background:var(--card);border-radius:20px;padding:16px;margin-bottom:12px}h2{font-size:18px;margin:0 0 6px;padding-left:12px;border-left:5px solid var(--a,var(--line));line-height:1.2}h3{font-size:14px;margin:16px 0 6px}h4{font-size:13px;margin:10px 0 2px;color:var(--mute)}p{margin:4px 0}.mute{color:var(--mute);font-size:13px}
svg{width:100%;max-width:560px;height:auto;display:block;margin:8px 0}svg.spark{height:20px;margin:0}.grid{stroke:var(--line);stroke-width:1}.base{stroke:var(--mute);stroke-width:1}.ax{fill:var(--mute);font-size:10.5px}.track{fill:var(--h0)}.brk{fill:var(--brk)}.offday{fill:#00a3a3;opacity:.16}
.h0{fill:var(--h0)}.h1{fill:var(--h1)}.h2{fill:var(--h2)}.h3{fill:var(--h3)}.h4{fill:var(--h4)}.hab1{fill:var(--s2)}rect.off{stroke:#00a3a3;stroke-width:2}
table{border-collapse:collapse;width:100%}td{padding:5px 4px;vertical-align:middle}.list td{border-bottom:1px solid var(--line)}.n{text-align:right;white-space:nowrap;font-variant-numeric:tabular-nums}.t{white-space:nowrap;color:var(--mute);width:1%;padding-right:10px}.rows .name{width:36%}.rows .bar{width:32%}.bar b{display:block;height:12px;border-radius:0 4px 4px 0}td i,.legend i{display:inline-block;width:10px;height:10px;border-radius:3px;margin-right:7px}.done{text-decoration:line-through;color:var(--mute)}
.legend{display:flex;flex-wrap:wrap;gap:4px 16px;font-size:13px;margin-top:6px}.li{padding-left:14px;position:relative}.li:before{content:"";position:absolute;left:2px;top:.6em;width:5px;height:5px;border-radius:3px;background:var(--mute)}.callout{background:var(--h0);border-radius:12px;padding:10px 12px;margin-top:12px}
blockquote{margin:8px 0;padding:6px 12px;border-left:3px solid var(--jou);font-style:italic}cite{display:block;font-size:13px;color:var(--mute);font-style:normal}.photos{display:grid;grid-template-columns:repeat(3,1fr);gap:8px;margin-top:10px}figure{margin:0}img{width:100%;aspect-ratio:1;object-fit:cover;border-radius:12px}figcaption{font-size:12px;color:var(--mute)}
#tip{position:fixed;left:50%;bottom:18px;transform:translateX(-50%);background:var(--ink);color:var(--card);padding:8px 14px;border-radius:12px;font-size:14px;max-width:92%;display:none}@media print{#tip{display:none!important}}
</style></head><body>$body<div id="tip"></div><script>
var tip=document.getElementById('tip');function show(e){var g=e.target.closest?e.target.closest('[data-tip]'):null;if(!g){tip.style.display='none';return}tip.textContent=g.getAttribute('data-tip');tip.style.display='block'}
document.addEventListener('click',show);document.addEventListener('mousemove',show);</script></body></html>"""
}
