package app.focusproject.life

import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import java.time.LocalDate

/**
 * What Life has on each day of a stretch of days, looked up by day. Built once for the days on show, so drawing a month
 * does not go through every item forty times.
 */
class DayIndex(items: List<LifeItem>, tx: List<MoneyTx>, val from: Long, val to: Long) {
    /** Everything dated, with repeating events on each day they fall on. */
    val byDay: Map<Long, List<LifeItem>>
    /** People whose birthday falls on a day, and the age they turn. */
    val birthdays: Map<Long, List<Pair<LifeItem, Int?>>>
    val trials: Map<Long, List<LifeItem>>
    /** Money spent on a day. */
    val spent: Map<Long, Double>
    /** Tracked time: a log belongs to the day it started on and, past midnight, to the next. */
    private val timed: List<LifeItem>
    /** Plans that go on past midnight, by the day they began. */
    private val late: Map<Long, List<LifeItem>>

    init {
        val by = HashMap<Long, MutableList<LifeItem>>(); val tr = HashMap<Long, MutableList<LifeItem>>(); val bd = HashMap<Long, MutableList<Pair<LifeItem, Int?>>>(); val ti = ArrayList<LifeItem>()
        val start = LifeLogic.startOf(from - 1); val end = LifeLogic.startOf(to + 1)
        val la = HashMap<Long, MutableList<LifeItem>>()
        LifePlan.expand(items, from - 1, to).forEach { i ->
            val d = i.day
            if (d != null && d >= from - 1 && d < to && TimeBlocks.overnight(i)) la.getOrPut(d) { ArrayList() } += i
            if (d != null && d in from..to) by.getOrPut(d) { ArrayList() } += i
            when (i.kind) {
                LifeKind.PERSON -> { var at = LocalDate.ofEpochDay(from); while (true) { val (on, age) = LifeLogic.nextBirthday(i, at) ?: break; if (on.toEpochDay() > to) break; bd.getOrPut(on.toEpochDay()) { ArrayList() } += i to age; at = on.plusDays(1) } }
                LifeKind.SUBSCRIPTION -> if (!i.flag) LifeLogic.trial(i)?.let { e -> if (e in from..to) tr.getOrPut(e) { ArrayList() } += i }
                LifeKind.TRACK -> if (i.at != null && i.at in start until end) ti += i
            }
        }
        byDay = by; birthdays = bd; trials = tr; timed = ti; late = la
        val sp = HashMap<Long, Double>(); tx.forEach { if (it.kind == Tx.EXPENSE && !it.excluded && it.day in from..to) sp.merge(it.day, it.amount, Double::plus) }; spent = sp
    }

    fun on(day: Long): List<LifeItem> = byDay[day].orEmpty()
    /** The items with a time that touch this day, for [TimeBlocks.life]. */
    fun timedOn(day: Long): List<LifeItem> = on(day).filter { it.at != null && it.kind != LifeKind.TRACK } + late[day - 1].orEmpty() + timed
}
