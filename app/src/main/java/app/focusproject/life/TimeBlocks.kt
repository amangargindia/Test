package app.focusproject.life

import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.SegmentRow
import app.focusproject.data.SegmentType

/**
 * Time as blocks on a day. A focus session is one block at its real time, with its breaks drawn inside it; blocks sit
 * side by side only when two things really went on at once.
 */
object TimeBlocks {
    /** Minutes from midnight. [breaks] are inside the block. [color] is ARGB. */
    data class Block(val key: String, val title: String, val sub: String, val start: Int, val end: Int, val color: Int, val kind: String, val breaks: List<IntRange> = emptyList(), val item: LifeItem? = null, val sessionId: String? = null) {
        val minutes get() = end - start
        /** Minutes of work, without the breaks. */
        val focus get() = minutes - breaks.sumOf { it.last - it.first }
    }

    /** A break longer than this splits a session into two blocks with a gap between them. */
    const val LONG_BREAK = 45

    /** "18:30", here. */
    fun at(ms: Long): String = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalTime().toString().take(5)

    private fun minute(ms: Long, dayStart: Long): Int = (((ms - dayStart) + 30_000L) / 60_000L).toInt().coerceIn(0, 1440)

    /** One block per session (split at long breaks), from the timer's rows. */
    fun sessions(rows: List<SegmentRow>, dayStart: Long, dayEnd: Long, now: Long, title: (SegmentRow) -> String, sub: (SegmentRow) -> String, color: (SegmentRow) -> Int): List<Block> {
        val out = mutableListOf<Block>()
        rows.groupBy { it.sessionId }.forEach { (sid, all) ->
            val parts = all.mapNotNull { r ->
                val s = maxOf(r.startedAt, dayStart); val e = minOf(r.endedAt ?: now, dayEnd)
                if (e > s) Triple(r, minute(s, dayStart), minute(e, dayStart)) else null
            }.sortedBy { it.second }
            var cur: MutableList<Triple<SegmentRow, Int, Int>> = mutableListOf()
            fun flush() {
                // Breaks at the ends of a block are not part of the work.
                val work = cur.dropWhile { it.first.type == SegmentType.BREAK }.dropLastWhile { it.first.type == SegmentType.BREAK }
                cur = mutableListOf()
                if (work.isEmpty()) return
                val first = work.first(); val start = first.second; val end = work.maxOf { it.third }
                val breaks = mutableListOf<IntRange>()
                work.filter { it.first.type == SegmentType.BREAK && it.third > it.second }.forEach { breaks += it.second..it.third }
                out += Block("$sid:$start", title(first.first), sub(first.first), start, maxOf(end, start + 1), color(first.first), "focus", breaks, sessionId = sid)
            }
            parts.forEach { p ->
                if (p.first.type == SegmentType.BREAK && p.third - p.second > LONG_BREAK) flush() else {
                    if (cur.isNotEmpty() && p.second - cur.last().third > LONG_BREAK) flush()
                    cur += p
                }
            }
            flush()
        }
        return out.sortedBy { it.start }
    }

    /** A plan that begins on one evening and ends after midnight: its last part belongs to the next day. */
    fun overnight(i: LifeItem): Boolean = (i.kind == LifeKind.EVENT || i.kind == LifeKind.TASK) && i.day != null && i.at != null && i.at + i.amount.toLong() * 60_000 > LifeLogic.startOf(i.day + 1)

    /** Life tasks and events with a time, those of the evening before that go on past midnight, and time-tracker logs. */
    fun life(items: List<LifeItem>, day: Long, now: Long, taskColor: (LifeItem) -> Int, trackColor: (LifeItem) -> Int): List<Block> {
        val start = LifeLogic.startOf(day); val end = LifeLogic.startOf(day + 1)
        val out = mutableListOf<Block>()
        items.forEach { i ->
            when {
                (i.kind == LifeKind.TASK || i.kind == LifeKind.EVENT) && i.day == day && i.at != null -> {
                    val s = minute(i.at, start); val len = i.amount.toInt().takeIf { it > 0 } ?: 30
                    out += Block(i.id, i.title, if (i.kind == LifeKind.EVENT) "Event" else if (i.flag) "Done" else "Task", s, (s + len).coerceAtMost(1440).coerceAtLeast(s + 1), taskColor(i), i.kind, item = i)
                }
                i.day == day - 1 && overnight(i) -> out += Block(i.id, i.title, if (i.kind == LifeKind.EVENT) "Event" else if (i.flag) "Done" else "Task", 0, minute(minOf(i.at!! + i.amount.toLong() * 60_000, end), start).coerceAtLeast(1), taskColor(i), i.kind, item = i)
                i.kind == LifeKind.TRACK && i.at != null && (i.flag || i.amount > 0) -> {
                    val e = if (i.flag) now else i.at + (i.amount * 60_000).toLong()
                    if (i.at < end && e > start) { val s = minute(maxOf(i.at, start), start); out += Block(i.id, i.title, "Time tracker", s, maxOf(minute(minOf(e, end), start), s + 1), trackColor(i), "time", item = i) }
                }
            }
        }
        return out.sortedBy { it.start }
    }

    /** For each block (sorted by start): its lane, and how many lanes its group needs. Only real overlap makes lanes. */
    fun lanes(blocks: List<Block>): List<Pair<Int, Int>> {
        val lane = IntArray(blocks.size); val width = IntArray(blocks.size) { 1 }
        var from = 0; var groupEnd = -1; val ends = mutableListOf<Int>()
        fun close(to: Int) { for (k in from until to) width[k] = ends.size.coerceAtLeast(1) }
        blocks.forEachIndexed { i, b ->
            if (i > from && b.start >= groupEnd) { close(i); from = i; ends.clear(); groupEnd = -1 }
            var l = ends.indexOfFirst { it <= b.start }
            if (l < 0) { ends += b.end; l = ends.size - 1 } else ends[l] = b.end
            lane[i] = l; groupEnd = maxOf(groupEnd, b.end)
        }
        close(blocks.size)
        return blocks.indices.map { lane[it] to width[it] }
    }
}
