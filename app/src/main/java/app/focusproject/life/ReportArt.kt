package app.focusproject.life

import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * The drawings of a report, as SVG and plain HTML. Nothing in them moves or waits for a tap, and what a drawing shows is
 * written on it, so the page on the phone and the sheet of paper say the same.
 */
internal object ReportArt {
    /** The width most charts are drawn at: that of a phone, and of half an A4 page. */
    const val W = 360.0
    fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")
    fun f(v: Double) = String.format(Locale.US, "%.1f", v).removeSuffix(".0")
    fun hex(c: Int) = "#%06x".format(Locale.US, c and 0xFFFFFF)
    fun hm(min: Int) = "%02d:%02d".format((min / 60).coerceAtMost(24), min % 60)
    fun cut(s: String, n: Int) = if (s.length <= n) s else s.take((n - 1).coerceAtLeast(1)).trimEnd() + "\u2026"
    /** Short forms for an axis, where the whole value would not fit. */
    fun axisMin(v: Double) = if (v < 60) "${v.toInt()}m" else f(v / 60) + "h"
    fun axisMoney(v: Double) = when { v >= 1e7 -> f(v / 1e6) + "M"; v >= 10_000 -> f(v / 1000) + "k"; else -> LifeLogic.money(Math.round(v).toDouble()) }

    // ---- small pictures: strokes on a 24 by 24 field ----

    private val icons = mapOf(
        "study" to "M2 4h6a4 4 0 0 1 4 4v13a3 3 0 0 0-3-3H2zM22 4h-6a4 4 0 0 0-4 4v13a3 3 0 0 1 3-3h7z", "money" to "M3 7a2 2 0 0 1 2-2h13v4M3 7v11a2 2 0 0 0 2 2h16V9H5a2 2 0 0 1-2-2zM17 14.5h.01", "habits" to "M22 12h-4l-3 8L9 4l-3 8H2",
        "journal" to "M12 20h9M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4z", "plans" to "M4 5h16a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1zM16 3v4M8 3v4M3 11h18", "star" to "M12 3l2.8 5.7 6.2.9-4.5 4.4 1.1 6.2L12 17.3l-5.6 2.9 1.1-6.2L3 9.6l6.2-.9z",
        "people" to "M16 20v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2M9 10a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7zM22 20v-2a4 4 0 0 0-3-3.8M16 3.2a3.5 3.5 0 0 1 0 6.7", "check" to "M20 6L9 17l-5-5", "eye" to "M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12zM12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z",
        "next" to "M5 12h14M13 6l6 6-6 6", "link" to "M10 13a5 5 0 0 0 7.5.5l3-3a5 5 0 0 0-7-7l-1.8 1.7M14 11a5 5 0 0 0-7.5-.5l-3 3a5 5 0 0 0 7 7l1.8-1.7", "photo" to "M4 4h16a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1zM8.5 10a1.5 1.5 0 1 0 0-3 1.5 1.5 0 0 0 0 3zM21 16l-5-5L6 20",
        "off" to "M12 17a5 5 0 1 0 0-10 5 5 0 0 0 0 10zM12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4", "flag" to "M5 21V4s1-1 4-1 5 2 8 2c1.5 0 3-.5 3-.5v10s-1 .5-3 .5c-3 0-5-2-8-2s-4 1-4 1", "save" to "M18 21l-6-4.5L6 21V5a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2z",
        "spark" to "M12 3l1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9zM19 16v4M17 18h4", "clock" to "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 7v5l3 2", "shield" to "M12 21s8-3.5 8-9V6l-8-3-8 3v6c0 5.5 8 9 8 9z", "cake" to "M4 21h16v-7a2 2 0 0 0-2-2H6a2 2 0 0 0-2 2zM4 17c2 0 2 1.5 4 1.5S10 17 12 17s2 1.5 4 1.5S18 17 20 17M12 12V9M12 6.5V6")
    fun icon(name: String, cls: String = "ic") = icons[name]?.let { "<svg class='$cls' viewBox='0 0 24 24'><path d='$it'/></svg>" }.orEmpty()

    /** A face for a mood from 1 to 5, on its shade of blue. */
    fun face(m: Int, cls: String = "face") = "<svg class='$cls' viewBox='0 0 24 24'>${facePath(m)}</svg>"
    private fun facePath(m: Int): String { val k = m.coerceIn(1, 5); val mouth = listOf("M8 17q4-4 8 0", "M8.5 16.5q3.5-2 7 0", "M8.5 16h7", "M8 14.5q4 3.5 8 0", "M7.5 14h9q-.5 4.5-4.5 4.5T7.5 14z")[k - 1]
        return "<circle cx='12' cy='12' r='11' class='m$k'/><g class='fi${if (k <= 2) "" else " lt"}'><circle cx='8.5' cy='9.5' r='1.3'/><circle cx='15.5' cy='9.5' r='1.3'/><path d='$mouth'${if (k == 5) " class='full'" else ""}/></g>" }

    // ---- charts ----

    /** A bar: its name under the axis and the parts it is stacked from, value to colour. */
    class Col(val label: String, val parts: List<Pair<Double, String>>) { val sum get() = parts.sumOf { it.first } }

    /** Upright bars, stacked, with a gap between parts, two quiet lines and the highest one named. */
    fun bars(cols: List<Col>, unit: (Double) -> String, every: Int = 1, height: Double = 118.0, tops: Boolean = cols.size <= 12, say: (Double) -> String = unit, w: Double = W): String {
        val top = cols.maxOfOrNull { it.sum }?.takeIf { it > 0 } ?: return ""
        val h = height; val left = 34.0; val head = 14.0; val slot = (w - left) / cols.size; val bw = minOf(26.0, slot * 0.7); val best = cols.indexOfFirst { it.sum == top }
        return buildString {
            append("<svg viewBox='0 0 ${f(w)} ${f(h + head + 18)}'>")
            for (g in 1..2) { val y = head + h - h * g / 2; append("<line x1='$left' x2='${f(w)}' y1='${f(y)}' y2='${f(y)}' class='gl'/><text x='${left - 6}' y='${f(y + 3.5)}' class='ax e'>${esc(unit(top * g / 2))}</text>") }
            cols.forEachIndexed { i, c ->
                val x = left + slot * i + (slot - bw) / 2; var y = head + h; val parts = c.parts.filter { it.first > 0 }
                parts.forEachIndexed { k, (v, color) ->
                    val ph = maxOf(v / top * h, 1.5); val last = k == parts.size - 1; val draw = if (last) ph else maxOf(ph - 1.6, 1.0); val yy = y - ph + (ph - draw)
                    if (last) { val r = minOf(4.0, bw / 2, draw); append("<path d='M${f(x)} ${f(yy + draw)}V${f(yy + r)}Q${f(x)} ${f(yy)} ${f(x + r)} ${f(yy)}H${f(x + bw - r)}Q${f(x + bw)} ${f(yy)} ${f(x + bw)} ${f(yy + r)}V${f(yy + draw)}Z' style='fill:$color'/>") } else append("<rect x='${f(x)}' y='${f(yy)}' width='${f(bw)}' height='${f(draw)}' style='fill:$color'/>")
                    y -= ph
                }
                if (c.sum > 0 && (tops || i == best)) append("<text x='${f((x + bw / 2).coerceIn(left + 12, w - 14))}' y='${f(y - 4)}' class='ax v c'>${esc(say(c.sum))}</text>")
                if (i % every == 0) append("<text x='${f(left + slot * i + slot / 2)}' y='${f(h + head + 14)}' class='ax c'>${esc(c.label)}</text>")
            }
            append("<line x1='$left' x2='${f(w)}' y1='${f(h + head)}' y2='${f(h + head)}' class='base'/></svg>")
        }
    }

    /** Pairs of bars side by side, such as money in and out for each month. */
    fun pairs(rows: List<Triple<String, Double, Double>>, a: String, b: String, unit: (Double) -> String): String {
        val top = rows.maxOfOrNull { maxOf(it.second, it.third) }?.takeIf { it > 0 } ?: return ""; val h = 118.0; val left = 34.0; val slot = (W - left) / rows.size; val bw = minOf(12.0, slot * 0.36)
        return buildString { append("<svg viewBox='0 0 ${f(W)} ${f(h + 24)}'>")
            for (g in 1..2) { val y = 4 + h - h * g / 2; append("<line x1='$left' x2='$W' y1='${f(y)}' y2='${f(y)}' class='gl'/><text x='${left - 6}' y='${f(y + 3.5)}' class='ax e'>${esc(unit(top * g / 2))}</text>") }
            rows.forEachIndexed { i, (n, x, y) -> val m = left + slot * i + slot / 2; for ((k, v) in listOf(x, y).withIndex()) if (v > 0) { val ph = maxOf(v / top * h, 1.5); append("<rect x='${f(if (k == 0) m - bw - 0.8 else m + 0.8)}' y='${f(4 + h - ph)}' width='${f(bw)}' height='${f(ph)}' rx='2' style='fill:${if (k == 0) a else b}'/>") }
                append("<text x='${f(m)}' y='${f(h + 18)}' class='ax c'>${esc(n)}</text>") }
            append("<line x1='$left' x2='$W' y1='${f(4 + h)}' y2='${f(4 + h)}' class='base'/></svg>") }
    }

    /** What had come together by each day: this period as a strong line on its shade, the one before as a dashed one. */
    fun running(now: List<Double>, before: List<Double>, names: Pair<String, String>, color: String, unit: (Double) -> String, say: (Double) -> String): String {
        val n = maxOf(now.size, before.size, 2); val top = maxOf(now.maxOrNull() ?: 0.0, before.maxOrNull() ?: 0.0).takeIf { it > 0 } ?: return ""; val h = 128.0; val left = 34.0; val w = W - left - 6; val head = 12.0
        fun x(i: Int) = left + w * i / (n - 1)
        fun y(v: Double) = head + h - v / top * h
        fun path(l: List<Double>) = l.mapIndexed { i, v -> "${if (i == 0) "M" else "L"}${f(x(i))} ${f(y(v))}" }.joinToString("")
        return buildString { append("<svg viewBox='0 0 ${f(W)} ${f(h + head + 18)}'>")
            for (g in 1..2) append("<line x1='$left' x2='$W' y1='${f(y(top * g / 2))}' y2='${f(y(top * g / 2))}' class='gl'/><text x='${left - 6}' y='${f(y(top * g / 2) + 3.5)}' class='ax e'>${esc(unit(top * g / 2))}</text>")
            if (before.size > 1) append("<path d='${path(before)}' class='was'/>")
            if (now.isNotEmpty()) { append("<path d='${path(now)}L${f(x(now.size - 1))} ${f(head + h)}L$left ${f(head + h)}Z' style='fill:$color' opacity='.14'/><path d='${path(now)}' class='ln' style='stroke:$color'/><circle cx='${f(x(now.size - 1))}' cy='${f(y(now.last()))}' r='4' style='fill:$color'/>")
                val end = x(now.size - 1); append("<text x='${f(end.coerceIn(left + 20, W - 6))}' y='${f((y(now.last()) - 8).coerceAtLeast(9.0))}' class='ax v ${if (end > W - 60) "e" else "c"}'>${esc(say(now.last()))}</text>") }
            for (i in listOf(0, (n - 1) / 4, (n - 1) / 2, (n - 1) * 3 / 4, n - 1).distinct()) append("<text x='${f(x(i).coerceAtMost(W - 7))}' y='${f(h + head + 14)}' class='ax c'>${i + 1}</text>")
            append("<line x1='$left' x2='$W' y1='${f(head + h)}' y2='${f(head + h)}' class='base'/></svg>") } + if (before.size > 1) "<div class='legend'><span><i style='background:$color'></i>${esc(names.first)}</span><span><i class='dash'></i>${esc(names.second)}</span></div>" else ""
    }

    /** One part of a whole: its name, its value and its colour. */
    class Piece(val name: String, val value: Double, val color: String)

    /** A ring of parts with two lines in the middle. */
    fun donut(parts: List<Piece>, big: String, small: String): String { val sum = parts.sumOf { it.value }.takeIf { it > 0 } ?: return ""; val r = 50.0; val c = 2 * Math.PI * r; var at = 0.0
        return buildString { append("<svg class='donut' viewBox='0 0 136 136'>")
            parts.filter { it.value > 0 }.forEach { p -> val len = p.value / sum * c; val gap = if (parts.size > 1) minOf(2.4, len * 0.4) else 0.0; append("<circle cx='68' cy='68' r='$r' fill='none' stroke-width='20' style='stroke:${p.color}' stroke-dasharray='${f2(len - gap)} ${f2(c - len + gap)}' stroke-dashoffset='${f2(-at)}' transform='rotate(-90 68 68)'/>"); at += len }
            append("<text x='68' y='68' class='mid c'>${esc(big)}</text><text x='68' y='83' class='ax c'>${esc(small)}</text></svg>") } }
    private fun f2(v: Double) = String.format(Locale.US, "%.2f", v)

    /** A ring that is filled to [part], with a word in it. */
    fun ring(part: Double, color: String, word: String): String { val r = 26.0; val c = 2 * Math.PI * r; val p = part.coerceIn(0.0, 1.0)
        return "<svg class='ring' viewBox='0 0 64 64'><circle cx='32' cy='32' r='$r' class='track' fill='none' stroke-width='7'/>" + (if (p > 0) "<circle cx='32' cy='32' r='$r' fill='none' stroke-width='7' stroke-linecap='round' style='stroke:$color' stroke-dasharray='${f2(c * p)} ${f2(c)}' transform='rotate(-90 32 32)'/>" else "") + "<text x='32' y='36' class='ax v c'>${esc(word)}</text></svg>" }

    /** The run of a number through the period, without scales: only its shape. */
    fun spark(v: List<Double>, color: String): String { val top = v.maxOrNull()?.takeIf { it > 0 } ?: return ""; if (v.size < 3) return ""; val w = 120.0; val h = 26.0
        val p = v.mapIndexed { i, x -> "${if (i == 0) "M" else "L"}${f(w * i / (v.size - 1))} ${f(h - 2 - x / top * (h - 4))}" }.joinToString("")
        return "<svg class='spark' viewBox='0 0 ${f(w)} ${f(h)}' preserveAspectRatio='none'><path d='${p}L${f(w)} ${f(h)}L0 ${f(h)}Z' style='fill:$color' opacity='.16'/><path d='$p' class='ln' style='stroke:$color'/></svg>" }

    /** Named rows with a bar and a value: the readable form for projects, tasks and categories. */
    fun rows(l: List<Piece>, share: Boolean = true, unit: (Double) -> String): String { val top = l.maxOfOrNull { it.value }?.takeIf { it > 0 } ?: return ""; val sum = l.sumOf { it.value }; val many = l.distinctBy { it.color }.size > 1
        return l.joinToString("", "<table class='rows'>", "</table>") { "<tr><td class='name'>${if (many) "<i style='background:${it.color}'></i>" else ""}${esc(it.name)}</td><td class='bar'><b style='width:${f(maxOf(it.value / top * 100, 1.5))}%;background:${it.color}'></b></td><td class='n'>${esc(unit(it.value))}</td>${if (share) "<td class='n mute'>${Math.round(it.value / sum * 100)}%</td>" else ""}</tr>" } }

    fun legend(l: List<Pair<String, String>>) = l.joinToString("", "<div class='legend'>", "</div>") { (n, c) -> "<span><i style='background:$c'></i>${esc(n)}</span>" }

    // ---- days ----

    /** A day from 0 to 24 on a strip. What is long enough carries its name; breaks are gaps in the colour. */
    fun strip(d: DayFacts, w: Double = W): String {
        val b = d.blocks; if (b.isEmpty()) return ""
        val lanes = TimeBlocks.lanes(b); val rows = lanes.maxOfOrNull { it.second } ?: 1; val lh = if (rows == 1) 46.0 else 30.0; val h = rows * lh
        return buildString {
            append("<svg viewBox='0 0 ${f(w)} ${f(h + 18)}'><rect width='${f(w)}' height='${f(h)}' rx='8' class='plate'/>")
            for (t in 3..21 step 3) append("<line x1='${f(w * t / 24)}' x2='${f(w * t / 24)}' y1='0' y2='${f(h)}' class='gl'/>")
            b.forEachIndexed { i, x -> val px = w * x.start / 1440; val pw = maxOf(w * x.minutes / 1440, 3.0); val y = lanes[i].first * lh + 2
                append("<rect x='${f(px)}' y='${f(y)}' width='${f(pw)}' height='${f(lh - 4)}' rx='4' fill='${hex(x.color)}'/>")
                x.breaks.filter { it.last - it.first >= 10 }.forEach { r -> append("<rect x='${f(w * r.first / 1440)}' y='${f(y)}' width='${f(w * (r.last - r.first) / 1440)}' height='${f(lh - 4)}' class='brk'/>") }
                if (pw > 42) append("<text x='${f(px + 5)}' y='${f(y + (lh - 4) / 2 + 3.5)}' class='on'>${esc(cut(LifeText.plain(x.title), ((pw - 8) / 6.3).toInt()))}</text>") }
            for (t in 0..24 step 3) append("<text x='${f((w * t / 24).coerceIn(4.0, w - 7))}' y='${f(h + 14)}' class='ax c'>$t</text>")
            append("</svg>")
        }
    }

    /** A week as a calendar: seven columns, everything at its real time. */
    fun week(facts: List<DayFacts>, w: Double = W): String {
        val all = facts.flatMap { it.blocks }; if (all.isEmpty()) return ""
        val from = all.minOf { it.start } / 120 * 120; val to = minOf(1440, (all.maxOf { it.end } + 119) / 120 * 120); val px = (if (w > W) 185.0 else 330.0) / (to - from).coerceAtLeast(480); val h = (to - from) * px; val left = 20.0; val cw = (w - left) / 7
        return buildString {
            append("<svg class='wide' viewBox='0 0 ${f(w)} ${f(h + 28)}'>")
            for (t in from..to step 120) append("<line x1='$left' x2='${f(w)}' y1='${f(24 + (t - from) * px)}' y2='${f(24 + (t - from) * px)}' class='gl'/><text x='${left - 5}' y='${f(27 + (t - from) * px)}' class='ax e'>${t / 60}</text>")
            facts.take(7).forEachIndexed { i, d -> val x0 = left + cw * i; val date = LifeLogic.date(d.day)
                if (d.off != null) append("<rect x='${f(x0 + 1)}' y='20' width='${f(cw - 2)}' height='${f(h + 6)}' rx='5' class='offday'/>")
                append("<text x='${f(x0 + cw / 2)}' y='8' class='ax c'>${day3(date)}</text><text x='${f(x0 + cw / 2)}' y='18' class='ax v c'>${date.dayOfMonth}</text>")
                val lanes = TimeBlocks.lanes(d.blocks)
                d.blocks.forEachIndexed { k, b -> val (lane, n) = lanes[k]; val bw = (cw - 3) / n; val x = x0 + 1.5 + bw * lane; val y = 24 + (b.start - from) * px; val bh = maxOf(b.minutes * px - 1, 2.0)
                    append("<rect x='${f(x)}' y='${f(y)}' width='${f(bw - 1)}' height='${f(bh)}' rx='2.5' fill='${hex(b.color)}'/>")
                    b.breaks.filter { it.last - it.first >= 10 }.forEach { r -> append("<rect x='${f(x)}' y='${f(24 + (r.first - from) * px)}' width='${f(bw - 1)}' height='${f((r.last - r.first) * px)}' class='brk'/>") }
                    val big = w > W; if (bh > (if (big) 12 else 9) && bw > 26) append("<text x='${f(x + 3)}' y='${f(y + if (big) 10.0 else 7.5)}' class='tiny${if (big) " big" else ""}'>${esc(cut(LifeText.plain(b.title), ((bw - 4) / (if (big) 4.6 else 3.1)).toInt()))}</text>") } }
            append("</svg>")
        }
    }

    fun day3(d: LocalDate): String = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())

    /** The hours of the week, darker where more time went. [at] gives the minutes for a weekday from Monday (0) and an hour. */
    fun hours(at: Array<LongArray>): String { val top = at.maxOf { it.max() }.takeIf { it > 0 } ?: return ""; val left = 28.0; val c = (W - left) / 24
        return buildString { append("<svg viewBox='0 0 ${f(W)} ${f(7 * 14.0 + 16)}'>")
            for (d in 0..6) { append("<text x='0' y='${f(d * 14.0 + 10)}' class='ax'>${day3(LocalDate.of(2024, 1, 1).plusDays(d.toLong()))}</text>"); for (h in 0..23) append("<rect x='${f(left + h * c)}' y='${f(d * 14.0)}' width='${f(c - 1.5)}' height='12.5' rx='2.5' class='h${shade(at[d][h].toDouble() / top)}'/>") }
            for (h in 0..21 step 3) append("<text x='${f(left + h * c + (c - 1.5) / 2)}' y='${f(7 * 14.0 + 12)}' class='ax c'>$h</text>"); append("</svg>") } }

    fun shade(part: Double) = if (part <= 0) 0 else (1 + (part * 3.99).toInt()).coerceAtMost(4)

    /** A month in small squares, each with the class [cls] gives it. */
    fun mini(first: LocalDate, cls: (Long) -> String): String { val lead = (first.dayOfWeek.value - LifeLogic.firstDay.value + 7) % 7; val n = first.lengthOfMonth(); val c = 12.0
        return buildString { append("<svg class='mini' viewBox='0 0 ${f(7 * c)} ${f(((n + lead + 6) / 7) * c)}'>"); for (i in 0 until n) { val k = i + lead; append("<rect x='${f(k % 7 * c)}' y='${f(k / 7 * c)}' width='10.5' height='10.5' rx='2.5' class='${cls(first.toEpochDay() + i)}'/>") }; append("</svg>") } }

    /** A month as its calendar: each day shaded by its study, with the hours studied and a face for its mood. */
    fun month(facts: List<DayFacts>, today: Long, w: Double = W): String {
        val lead = (LifeLogic.date(facts[0].day).dayOfWeek.value - LifeLogic.firstDay.value + 7) % 7; val c = w / 7; val h = if (w > W) 33.0 else 38.0; val top = facts.maxOf { it.focusMin }.coerceAtLeast(1).toDouble()
        return buildString { append("<svg viewBox='0 0 ${f(w)} ${f(16 + ((facts.size + lead + 6) / 7) * h)}'>")
            for (i in 0..6) append("<text x='${f(i * c + c / 2 - 1)}' y='9' class='ax c'>${day3(LocalDate.of(2024, 1, 1).plusDays((i + LifeLogic.firstDay.value - 1).toLong()))}</text>")
            facts.forEachIndexed { i, d -> val k = i + lead; val x = k % 7 * c; val y = 15 + k / 7 * h; val s = shade(d.focusMin / top); val dark = s >= 3 && d.day <= today; val mood = d.life.journal?.amount?.toInt() ?: 0
                append("<rect x='${f(x + 0.5)}' y='${f(y)}' width='${f(c - 3)}' height='${f(h - 3)}' rx='6' class='${if (d.day > today) "hx" else "h$s"}'/>")
                if (d.off != null) append("<rect x='${f(x + 1.2)}' y='${f(y + 0.7)}' width='${f(c - 4.4)}' height='${f(h - 4.4)}' rx='5.5' class='offline'/>")
                append("<text x='${f(x + 6)}' y='${f(y + 13)}' class='dn${if (dark) " lt" else ""}'>${LifeLogic.date(d.day).dayOfMonth}</text>")
                if (d.focusMin > 0) append("<text x='${f(x + 6)}' y='${f(y + if (w > W) 25 else 27)}' class='dt${if (dark) " lt" else ""}'>${d.focusMin / 60}:${"%02d".format(d.focusMin % 60)}</text>")
                if (mood > 0) append("<svg x='${f(x + c - 20)}' y='${f(y + 3)}' width='14' height='14' viewBox='0 0 24 24'>${facePath(mood)}</svg>") }
            append("</svg>") } }

    /** One line of the habit grid: a name, its colour, how far each day got (null: nothing), and a word at the end. */
    class HabitRow(val name: String, val color: String, val days: List<Double?>, val said: String)

    /** Habits against days, a square each: full when the day reached its goal, paler when it did not. [names] are written over the columns. */
    fun habitGrid(rows: List<HabitRow>, names: List<String>, w: Double = W): String { if (rows.isEmpty()) return ""; val n = names.size; val left = if (w > W) 150.0 else 92.0; val right = 38.0; val c = (w - left - right) / n; val rh = 19.0
        return buildString { append("<svg viewBox='0 0 ${f(w)} ${f(rows.size * rh + 16)}'>")
            names.forEachIndexed { i, t -> if (t.isNotBlank()) append("<text x='${f(left + i * c + c / 2)}' y='9' class='ax c'>${esc(t)}</text>") }
            rows.forEachIndexed { r, row -> val y = 14 + r * rh; append("<text x='0' y='${f(y + 12)}' class='nm'>${esc(cut(row.name, if (w > W) 26 else 15))}</text>")
                row.days.forEachIndexed { i, v -> val s = minOf(c - 1.2, if (w > W) 17.0 else 15.0); append("<rect x='${f(left + i * c + (c - s) / 2)}' y='${f(y + 1)}' width='${f(s)}' height='15' rx='${if (s < 9) 2 else 4}' ${if (v == null || v <= 0) "class='h0'" else "style='fill:${row.color}' opacity='${if (v >= 1) "1" else f2(0.3 + 0.4 * v)}'"}/>") }
                append("<text x='${f(w)}' y='${f(y + 12)}' class='ax v e'>${esc(row.said)}</text>") }
            append("</svg>") } }

    /** The mood of each day as a dot on one of five lines, joined from day to day. */
    fun moods(v: List<Double?>, first: Long, wide: Double = W): String { val n = v.size; if (v.count { it != null } < 2) return ""; val left = 42.0; val w = wide - left - 14; val gap = 17.0
        fun x(i: Int) = left + w * i / (n - 1).coerceAtLeast(1)
        fun y(m: Double) = 8 + (5 - m) * gap
        return buildString { append("<svg viewBox='0 0 ${f(wide)} ${f(4 * gap + 32)}'>")
            for (m in 1..5) append("<line x1='$left' x2='${f(wide)}' y1='${f(y(m.toDouble()))}' y2='${f(y(m.toDouble()))}' class='gl'/><text x='0' y='${f(y(m.toDouble()) + 3.5)}' class='ax'>${esc(LifeLogic.moodWords[m])}</text>")
            var last = -9; val line = StringBuilder(); v.forEachIndexed { i, m -> if (m != null) { line.append(if (last == i - 1) "L" else "M").append("${f(x(i))} ${f(y(m))}"); last = i } }
            append("<path d='$line' class='ln' style='stroke:var(--jou)'/>"); v.forEachIndexed { i, m -> if (m != null) append("<circle cx='${f(x(i))}' cy='${f(y(m))}' r='${if (n > 20) 3 else 4}' class='md'/>") }
            for (i in 0 until n) if (n <= 7 || i == 0 || (i + 1) % 5 == 0) append("<text x='${f(x(i))}' y='${f(4 * gap + 26)}' class='ax c'>${if (n <= 7) day3(LifeLogic.date(first + i)) else "${i + 1}"}</text>"); append("</svg>") } }
}
