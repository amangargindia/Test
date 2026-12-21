package app.focusproject.life

import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** A printable monthly report in plain HTML: money, habits, journal, goals. Printed or saved as PDF from the phone. */
object LifeReport {
    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    fun html(month: LocalDate, items: List<LifeItem>, tx: List<MoneyTx>): String {
        val (from, to) = LifeLogic.period("MONTH", month)
        val cats = items.filter { it.kind == LifeKind.CATEGORY }.associateBy { it.id }
        val inM = tx.filter { it.day in from..to }
        val spent = inM.filter { it.kind == Tx.EXPENSE }
        val income = LifeLogic.income(tx, from, to)
        val total = spent.sumOf { it.amount }
        val sb = StringBuilder()
        sb.append("<html><head><meta charset='utf-8'><style>body{font-family:sans-serif;margin:24px;color:#111}h1{font-size:22px}h2{font-size:17px;border-bottom:1px solid #999;margin-top:22px}table{border-collapse:collapse;width:100%}td,th{padding:3px 6px;border-bottom:1px solid #ddd;text-align:left;font-size:13px}td.n{text-align:right}</style></head><body>")
        sb.append("<h1>${month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${month.year}</h1>")
        sb.append("<h2>Money</h2><p>Income ${LifeLogic.money(income)} · Spent ${LifeLogic.money(total)} · Net ${LifeLogic.money(income - total)}</p><table>")
        spent.groupBy { cats[it.categoryId]?.let { c -> c.ref?.let { r -> cats[r] }?.title ?: c.title } ?: "Uncategorised" }
            .map { it.key to it.value.sumOf { t -> t.amount } }.sortedByDescending { it.second }
            .forEach { (n, v) -> sb.append("<tr><td>${esc(n)}</td><td class='n'>${LifeLogic.money(v)}</td><td class='n'>${if (total > 0) (v / total * 100).toInt() else 0}%</td></tr>") }
        sb.append("</table>")
        val ev = spent.filter { it.eventTag.isNotBlank() }.groupBy { it.eventTag }.map { it.key to it.value.sumOf { t -> t.amount } }
        if (ev.isNotEmpty()) { sb.append("<h2>Events</h2><table>"); ev.forEach { (e, v) -> sb.append("<tr><td>#${esc(e)}</td><td class='n'>${LifeLogic.money(v)}</td></tr>") }; sb.append("</table>") }
        val budgets = items.filter { it.kind == LifeKind.BUDGET && it.tag == "MONTH" }
        if (budgets.isNotEmpty()) {
            sb.append("<h2>Budgets</h2><table>")
            budgets.forEach { b -> val s = LifeLogic.spent(tx, b.ref?.let { LifeLogic.childrenOf(cats.values.toList(), it) }, from, to); sb.append("<tr><td>${esc(b.title)}</td><td class='n'>${LifeLogic.money(s)} / ${LifeLogic.money(b.amount)}</td><td>${if (s > b.amount) "over" else "ok"}</td></tr>") }
            sb.append("</table>")
        }
        sb.append("<h2>Habits</h2><table>")
        items.filter { it.kind == LifeKind.TRACKER }.forEach { t ->
            val logs = items.filter { it.kind == LifeKind.TRACK && it.ref == t.id && it.day in from..to }
            if (logs.isNotEmpty()) sb.append("<tr><td>${esc(t.title)}</td><td>${logs.map { it.day }.distinct().size} days logged</td><td class='n'>total ${LifeLogic.trackerValue(t, logs.sumOf { it.amount })}</td></tr>")
        }
        items.filter { it.kind == LifeKind.BADHABIT }.forEach { h ->
            val slips = items.count { it.kind == LifeKind.SLIP && it.ref == h.id && it.day in from..to }
            sb.append("<tr><td>War: ${esc(h.title)}</td><td>${slips} slip${if (slips == 1) "" else "s"} this month</td><td class='n'>run ${LifeLogic.runDays(h)} days, best ${LifeLogic.best(h)}</td></tr>")
        }
        sb.append("</table>")
        val goals = items.filter { it.kind == LifeKind.GOAL }
        if (goals.isNotEmpty()) { sb.append("<h2>Goals</h2><table>"); goals.forEach { g -> sb.append("<tr><td>${esc(g.title)}</td><td class='n'>${if (g.amount > 0) "${LifeLogic.money(g.amount2)} / ${LifeLogic.money(g.amount)}" else if (g.flag) "done" else "open"}</td></tr>") }; sb.append("</table>") }
        val tasks = items.filter { it.kind == LifeKind.TASK && it.day in from..to }
        if (tasks.isNotEmpty()) sb.append("<h2>Tasks</h2><p>${tasks.count { it.flag }} of ${tasks.size} done</p>")
        val entries = items.filter { it.kind == LifeKind.JOURNAL && it.day in from..to }.sortedBy { it.day }
        sb.append("<h2>Journal</h2>")
        if (entries.isEmpty()) sb.append("<p>No entries.</p>")
        entries.forEach { sb.append("<h3 style='font-size:14px'>${LifeLogic.dayLabel(it.day)}${if (it.title.isNotBlank()) " · " + esc(it.title) else ""}</h3><p style='font-size:13px'>${esc(it.body).replace("\n", "<br>")}</p>") }
        sb.append("</body></html>")
        return sb.toString()
    }
}
