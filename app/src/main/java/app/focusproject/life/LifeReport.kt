package app.focusproject.life

import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** The report as one coloured page of plain HTML with drawn charts, to print, save as PDF or send. Needs nothing from the internet. */
object LifeReport {
    private const val STUDY = "#257DE0"; private const val MONEY = "#0E9C5B"; private const val CARDS = "#D28E05"; private const val HABITS = "#E2603A"; private const val JOURNAL = "#8A5CD6"
    private val series = listOf("#257DE0", "#F47230", "#00B894", "#F2A600", "#EE7FAC", "#008A17", "#6A4CE2") // the checked order of ui/life/LifeStyle.kt
    private val moods = listOf("#E5E5EA", "#257DE0", "#84B9F3", "#9A9AA2", "#F9B27F", "#F47230")
    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;")
    private fun hex(c: Int) = "#%06X".format(c and 0xFFFFFF)
    private fun n(v: Double) = "%.2f".format(Locale.ENGLISH, v)

    fun title(p: Period): String { val d = LocalDate.ofEpochDay(p.from); val e = LocalDate.ofEpochDay(p.to); fun m(x: LocalDate) = x.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
        return when (p.kind) { "DAY" -> "${d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())}, ${d.dayOfMonth} ${m(d)} ${d.year}"; "WEEK" -> "${d.dayOfMonth} ${m(d)} to ${e.dayOfMonth} ${m(e)} ${e.year}"; "YEAR" -> "${d.year}"; else -> "${m(d)} ${d.year}" } }

    fun html(month: LocalDate, items: List<LifeItem>, tx: List<MoneyTx>): String = html(Period.of(World(items, tx, loaded = true), "MONTH", month.toEpochDay()))

    private fun tile(v: String, l: String, c: String) = "<div class='tile' style='background:${c}18'><b style='color:$c'>${esc(v)}</b><span>${esc(l)}</span></div>"
    private fun row(name: String, value: String, share: Double, c: String) = "<div class='row'><div class='line'><span>${esc(name)}</span><b>${esc(value)}</b></div><div class='track'><i style='width:${n(share.coerceIn(0.0, 1.0) * 100)}%;background:$c'></i></div></div>"

    private fun bars(v: List<Pair<String, Double>>, c: String, fmt: (Double) -> String): String {
        if (v.isEmpty() || v.all { it.second <= 0 }) return ""
        val top = v.maxOf { it.second }; val slot = 680.0 / v.size; val wide = (slot - 2).coerceAtMost(34.0); val best = v.indices.maxBy { v[it].second }
        return buildString { append("<svg viewBox='0 0 680 150' role='img'><line x1='0' y1='124' x2='680' y2='124' stroke='#ccc'/>")
            v.forEachIndexed { i, (name, x) -> val h = x / top * 100; val at = slot * i + (slot - wide) / 2
                if (h > 0) append("<rect x='${n(at)}' y='${n(124 - h)}' width='${n(wide)}' height='${n(h)}' rx='${if (wide > 8) 4 else 1}' fill='$c'><title>${esc(name)}: ${esc(fmt(x))}</title></rect>")
                if (i == best) append("<text x='${n((at + wide / 2).coerceIn(30.0, 650.0))}' y='${n(118 - h)}' text-anchor='middle' class='v'>${esc(fmt(x))}</text>")
                if (v.size <= 12 || i % 5 == 0) append("<text x='${n(at + wide / 2)}' y='142' text-anchor='middle'>${esc(if (v.size <= 12) name.take(6) else name.substringBefore(' '))}</text>") }
            append("</svg>") }
    }

    /** One line for each day from midnight to midnight, with what filled it. */
    private fun strips(p: Period): String = buildString {
        val zone = ZoneId.systemDefault(); val h = if (p.days.size > 14) 15.0 else 24.0
        append("<svg viewBox='0 0 680 ${n(p.days.size * h + 22)}' role='img'>")
        p.days.forEachIndexed { i, d -> val y = i * h; val s = LocalDate.ofEpochDay(d.day).atStartOfDay(zone).toInstant().toEpochMilli(); val dt = LocalDate.ofEpochDay(d.day)
            append("<text x='0' y='${n(y + h * 0.7)}'>${dt.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())} ${dt.dayOfMonth}</text><rect x='56' y='${n(y + 1)}' width='624' height='${n(h - 2)}' rx='3' fill='${if (d.off != null) "#FFE3B8" else "#F1F1F5"}'/>")
            d.blocks.forEach { b -> val a = (b.start - s) / 86_400_000.0; val z = (b.end - s) / 86_400_000.0; append("<rect x='${n(56 + a.coerceIn(0.0, 1.0) * 624)}' y='${n(y + 1)}' width='${n(((z - a) * 624).coerceAtLeast(1.5))}' height='${n(h - 2)}' rx='2' fill='${hex(b.color)}'><title>${esc(b.title)}</title></rect>") } }
        listOf(0, 6, 12, 18, 24).forEach { append("<text x='${n(56 + it / 24.0 * 624)}' y='${n(p.days.size * h + 15)}' text-anchor='${if (it == 24) "end" else if (it == 0) "start" else "middle"}'>%02d:00</text>".format(it % 24)) }
        append("</svg>")
    }

    fun html(p: Period, story: String = ""): String = buildString {
        val w = p.w
        append("<!DOCTYPE html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width'><title>${esc(title(p))}</title><style>*{box-sizing:border-box;-webkit-print-color-adjust:exact;print-color-adjust:exact}body{font-family:system-ui,sans-serif;margin:0 auto;max-width:760px;padding:20px;color:#1b1b1f;line-height:1.45}")
        append("header{background:linear-gradient(120deg,#8A5CD6,#257DE0 55%,#00A888);color:#fff;border-radius:24px;padding:28px}header h1{margin:0;font-family:Georgia,serif;font-size:30px}header p{margin:6px 0 0}section{margin-top:26px;break-inside:avoid-page}h2{font-size:19px;margin:0 0 10px;padding-left:10px;border-left:5px solid var(--c)}h3{margin:16px 0 4px;font-size:15px}")
        append(".tiles{display:flex;flex-wrap:wrap;gap:8px;margin:12px 0}.tile{flex:1 1 118px;border-radius:16px;padding:12px}.tile b{display:block;font-size:21px}.tile span{font-size:12px;color:#55555c}.row{margin:8px 0}.line{display:flex;justify-content:space-between;gap:12px}.track{height:8px;background:#EDEDF2;border-radius:4px;overflow:hidden}.track i{display:block;height:8px;border-radius:4px}svg{width:100%;height:auto;display:block}svg text{font-size:10px;fill:#66666e;font-family:system-ui,sans-serif}svg .v{font-weight:600;fill:#1b1b1f}table{border-collapse:collapse;width:100%}td{padding:5px 4px;border-bottom:1px solid #e4e4ea;vertical-align:top}.n{text-align:right;white-space:nowrap}.entry{font-family:Georgia,serif;white-space:pre-wrap}.off{display:inline-block;background:#FFE3B8;color:#5a3a00;border-radius:12px;padding:2px 10px}.faces{display:flex;flex-wrap:wrap;gap:3px}.faces i{width:20px;height:20px;border-radius:5px}</style></head><body>")
        append("<header><h1>${esc(title(p))}</h1><p>" + (if (p.kind == "DAY") p.days.first().off?.let { "Off day: ${esc(it)}" } ?: "Your day" else "${p.days.size} days" + (if (p.off > 0) ", ${p.off} off" else "")) + "</p></header>")
        append("<div class='tiles'>" + tile(LifeLogic.span(p.focusMs), "studied", STUDY) + tile(LifeLogic.money(p.spent), "spent", MONEY) + tile("${p.reviews}", "cards" + (p.recall?.let { ", $it% kept" } ?: ""), CARDS) + tile("${p.tasksDone}", "tasks done", STUDY) + tile(p.mood?.let { LifeLogic.moodWords[Math.round(it).toInt().coerceIn(1, 5)] } ?: "No mood", "mood", HABITS) + tile("${p.words}", "words written", JOURNAL) + "</div>")
        if (story.isNotBlank()) append("<section style='--c:$JOURNAL'><h2>The story</h2><p class='entry'>${esc(story)}</p></section>")
        if (p.kind != "YEAR" && p.days.any { it.blocks.isNotEmpty() || it.off != null }) append("<section style='--c:$STUDY'><h2>Where the time went</h2>${strips(p)}" + (if (p.off > 0) "<p><span class='off'>Off days</span></p>" else "") + "</section>")
        if (p.focusMs > 0) { append("<section style='--c:$STUDY'><h2>Study</h2>"); if (p.days.size > 1) append(bars(p.columns { it.focusMs / 60000.0 }, STUDY) { LifeLogic.span((it * 60000).toLong()) }); p.byProject.take(7).forEachIndexed { i, (id, ms) -> append(row(w.projects[id]?.name ?: "Study", LifeLogic.span(ms), ms.toDouble() / p.byProject.first().second, w.projects[id]?.color?.let { hex(it.toInt()) } ?: series[i])) }; append("<h3>Tasks</h3><table>"); p.byTask.take(12).forEach { (id, ms) -> append("<tr><td>${esc(w.tasks[id]?.title ?: "Focus")}</td><td class='n'>${LifeLogic.span(ms)}</td></tr>") }; append("</table></section>") }
        append("<section style='--c:$MONEY'><h2>Money</h2><div class='tiles'>" + tile(LifeLogic.money(p.earned), "came in", MONEY) + tile(LifeLogic.money(p.spent), "went out", HABITS) + tile(LifeLogic.money(p.earned - p.spent), "kept", STUDY) + tile(LifeLogic.money(p.avoidable), "avoidable", CARDS) + tile(LifeLogic.money(p.wastage), "wasted", HABITS) + "</div>")
        if (p.days.size > 1) append(bars(p.columns { it.spent }, MONEY, LifeLogic::money))
        val cats = p.categories(); cats.take(7).forEachIndexed { i, (c, v) -> append(row(c, "${LifeLogic.money(v)}   ${Math.round(v / p.spent * 100)}%", v / cats.first().second, series[i])) }; if (cats.size > 7) append(row("Other", LifeLogic.money(cats.drop(7).sumOf { it.second }), cats.drop(7).sumOf { it.second } / cats.first().second, "#9A9AA2"))
        val ev = p.tx.filter { it.eventTag.isNotBlank() && it.kind == Tx.EXPENSE }.groupBy { it.eventTag }.map { it.key to it.value.sumOf { t -> t.amount } }; if (ev.isNotEmpty()) { append("<h3>Events and trips</h3><table>"); ev.forEach { (e, v) -> append("<tr><td>#${esc(e)}</td><td class='n'>${LifeLogic.money(v)}</td></tr>") }; append("</table>") }
        if (p.kind == "MONTH") w.items.filter { it.kind == LifeKind.BUDGET && it.tag == "MONTH" }.takeIf { it.isNotEmpty() }?.let { l -> append("<h3>Budgets</h3>"); l.forEach { b -> val s = LifeLogic.spent(w.tx, b.ref?.let { LifeLogic.childrenOf(w.categories.values.toList(), it) }, p.from, p.to); append(row(b.title.ifBlank { "Overall" }, "${LifeLogic.money(s)} / ${LifeLogic.money(b.amount)}", if (b.amount > 0) s / b.amount else 0.0, if (s > b.amount) "#DC3C3D" else MONEY)) } }
        if (p.tx.isNotEmpty() && p.kind != "YEAR") { append("<h3>Payments</h3><table>"); p.tx.sortedBy { it.day }.forEach { t -> append("<tr><td>${LocalDate.ofEpochDay(t.day)}</td><td>${esc(t.note.ifBlank { LifeLogic.categoryPath(w.categories, t.categoryId) })}${if (t.avoidable) ", avoidable" else ""}${if (t.wastage) ", wasted" else ""}</td><td class='n'>${if (t.kind == Tx.EXPENSE) "\u2212" else if (t.kind == Tx.INCOME) "+" else ""}${LifeLogic.money(t.amount)}</td></tr>") }; append("</table>") }
        append("</section>")
        if (p.moods.isNotEmpty() && p.days.size > 1) append("<section style='--c:$HABITS'><h2>Mood</h2><div class='faces'>" + p.days.joinToString("") { "<i style='background:${moods[it.mood]}' title='${LocalDate.ofEpochDay(it.day)}'></i>" } + "</div><p>" + (1..5).filter { m -> p.moods.any { it.second == m } }.joinToString(", ") { m -> "${LifeLogic.moodWords[m]} ${p.moods.count { it.second == m }}" } + "</p></section>")
        val wars = w.items.filter { it.kind == LifeKind.BADHABIT }
        if (p.trackers.isNotEmpty() || wars.isNotEmpty()) { append("<section style='--c:$HABITS'><h2>Habits</h2><table>"); p.trackers.forEach { (t, l) -> val d = l.groupBy { it.day }; val v = d.values.map { LifeLogic.dayValue(t, it) }; append("<tr><td>${esc(t.title)}</td><td>${d.size} day${if (d.size == 1) "" else "s"} logged</td><td class='n'>${if (t.tag == "SCALE") "average ${n(v.average())}/10" else if (t.tag == "YESNO") "${v.count { it > 0 }} yes" else "total " + LifeLogic.trackerValue(t, v.sum())}</td></tr>") }
            wars.forEach { h -> val slips = p.days.sumOf { d -> d.slips.count { it.ref == h.id } }; val beaten = p.days.sumOf { d -> d.warLogs.count { it.ref == h.id && it.tag != "NOTE" } }; append("<tr><td>War: ${esc(h.title)}</td><td>$slips slip${if (slips == 1) "" else "s"}, $beaten urge${if (beaten == 1) "" else "s"} beaten</td><td class='n'>run ${LifeLogic.runDays(h)} days, best ${LifeLogic.best(h)}</td></tr>") }; append("</table></section>") }
        w.items.filter { it.kind == LifeKind.GOAL }.takeIf { it.isNotEmpty() && p.kind != "DAY" }?.let { l -> append("<section style='--c:$STUDY'><h2>Goals</h2>"); l.forEach { g -> val have = w.wallets.firstOrNull { it.id == g.ref }?.let { LifeLogic.balance(it, w.tx) } ?: g.amount2; append(row(g.title, if (g.flag) "Reached" else if (g.amount > 0) "${LifeLogic.money(have)} / ${LifeLogic.money(g.amount)} ${g.extra}" else "Open", if (g.flag) 1.0 else if (g.amount > 0) have / g.amount else 0.0, STUDY)) }; append("</section>") }
        val plans = p.days.flatMap { d -> d.events.map { d.day to it } + d.tasks.map { d.day to it } }; if (plans.isNotEmpty() && p.kind != "YEAR") { append("<section style='--c:$STUDY'><h2>Tasks and events</h2><table>"); plans.forEach { (d, i) -> append("<tr><td>${LocalDate.ofEpochDay(d)}</td><td>${esc(i.title)}</td><td class='n'>${if (i.kind == LifeKind.TASK) (if (i.flag) "done" else "open") else "event"}</td></tr>") }; append("</table></section>") }
        if (p.people.isNotEmpty()) append("<section style='--c:#E24D8B'><h2>People</h2><p>" + p.people.take(20).joinToString(", ") { "${esc(it.first.title)} (${it.second} day${if (it.second == 1) "" else "s"})" } + "</p></section>")
        val quotes = p.days.flatMap { it.quotes }; if (quotes.isNotEmpty()) { append("<section style='--c:$CARDS'><h2>Quotes added</h2>"); quotes.take(12).forEach { append("<p class='entry'>\u201C${esc(it.body)}\u201D<br>${esc(it.title)}</p>") }; append("</section>") }
        val js = p.days.flatMap { it.journals }.filter { it.body.isNotBlank() || it.title.isNotBlank() }
        append("<section style='--c:$JOURNAL'><h2>Journal</h2>"); if (js.isEmpty()) append("<p>No entries.</p>")
        js.forEach { append("<h3>${LifeDocs.date(it.day!!)}${if (it.title.isNotBlank()) ", " + esc(it.title) else ""}</h3><p class='entry'>${esc(it.body.replace(Regex("""!\[[^]]*]\([^)]*\)"""), "").trim()).replace(Regex("(?m)^#{1,6} +(.+)$"), "<b>$1</b>")}</p>") }
        append("</section></body></html>")
    }
}
