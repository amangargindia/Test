package app.focusproject.ui.life

import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.Tx
import app.focusproject.life.DayFacts
import app.focusproject.life.LifeAi
import app.focusproject.life.LifeExport
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifeReport
import app.focusproject.life.Period
import app.focusproject.life.TimeBlocks
import app.focusproject.life.World
import app.focusproject.ui.AppViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** The report: everything done in a day, a week, a month or a year, in colour. */
@Composable
fun ReportPage(vm: AppViewModel, ln: LifeNav, startKind: String, startDay: Long) {
    val w by vm.app.life.world.collectAsState(); val ctx = LocalContext.current; var kind by rememberSaveable { mutableStateOf(startKind) }; var day by rememberSaveable { mutableStateOf(startDay) }; var menu by remember { mutableStateOf(false) }; var pick by remember { mutableStateOf(false) }
    val both by produceState<Pair<Period, Period>?>(null, w, kind, day) { value = withContext(Dispatchers.Default) { Period.of(w, kind, day).let { it to it.before() } } }
    val d = LocalDate.ofEpochDay(day); val p = both?.first?.takeIf { it.kind == kind && day in it.from..it.to }
    fun move(n: Long) { day = when (kind) { "WEEK" -> d.plusWeeks(n); "MONTH" -> d.withDayOfMonth(1).plusMonths(n); "YEAR" -> d.withDayOfYear(1).plusYears(n); else -> d.plusDays(n) }.toEpochDay() }
    fun withStory(go: (String) -> Unit) { val q = p ?: return; vm.run { val s = LifeAi(vm.app).kept("story:${q.from}:${q.last}")?.body.orEmpty(); go(withContext(Dispatchers.Default) { LifeReport.html(q, s) }) } }
    LifePage(Sec.TODAY, "Report", ln, actions = { Box {
        IconButton(enabled = p != null, onClick = { menu = true }) { Icon(Icons.Outlined.Share, "Print or share") }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(text = { Text("Print or save as PDF") }, leadingIcon = { Icon(Icons.Outlined.Print, null) }, onClick = { menu = false; withStory { printReport(ctx, it, "Focus report ${LifeReport.title(p!!)}") } })
            DropdownMenuItem(text = { Text("Share as a page") }, leadingIcon = { Icon(Icons.Outlined.Share, null) }, onClick = { menu = false; withStory { LifeExport.share(ctx, "focus-report-${LocalDate.ofEpochDay(p!!.from)}.html", it, "text/html") } })
            DropdownMenuItem(text = { Text("Export all data") }, leadingIcon = { Icon(Icons.Outlined.FileDownload, null) }, onClick = { menu = false; LifeExport.shareZip(ctx, LifeExport.all(vm.app.life.items.value, vm.app.life.tx.value)) })
        }
    } }, header = { Column { Pills(listOf("DAY" to "Day", "WEEK" to "Week", "MONTH" to "Month", "YEAR" to "Year"), kind, Modifier.padding(vertical = 4.dp)) { kind = it }; Stepper(when (kind) { "DAY" -> LifeLogic.dayLabel(day); "WEEK" -> Period.range("WEEK", day).let { "${shortDay(it.first)} to ${shortDay(it.second)}" }; "YEAR" -> "${d.year}"; else -> monthName(d) }, { move(-1) }, { move(1) }) { pick = true } } }) {
        val before = both?.second
        if (p == null || before == null) item { Box(Modifier.fillMaxWidth().padding(60.dp), Alignment.Center) { CircularProgressIndicator() } }
        else if (p.empty) item { EmptyState(Icons.Outlined.BarChart, "Nothing here yet", "What you do in the app shows up here by itself: study, cards, money, moods, plans and people.") }
        else {
            item(key = "hero") { Banner(p, before) }
            if (kind == "DAY") { dayView(vm, w, p.days.first(), ln, {}, {}, report = true); item(key = "tl") { HoursOfDay(w, p.days.first(), ln) } }
            else period(vm, w, p, before, ln) { x -> day = x; kind = "DAY" }
        }
    }
    if (pick) PickDay(day, { pick = false }) { day = it; pick = false }
}

fun printReport(context: android.content.Context, html: String, name: String) {
    val web = WebView(context)
    web.webViewClient = object : WebViewClient() { override fun onPageFinished(view: WebView, url: String?) { (context.getSystemService(android.content.Context.PRINT_SERVICE) as PrintManager).print(name, view.createPrintDocumentAdapter(name), PrintAttributes.Builder().build()) } }
    web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
}

private fun change(now: Double, was: Double): String? = if (was <= 0 || now == was) null else Math.round((now / was - 1) * 100).let { if (it == 0L) null else if (Math.abs(it) > 400) null else (if (it > 0) "+" else "\u2212") + "${Math.abs(it)}%" }

/** The coloured head of the report: six numbers, each against the same stretch of time before. */
@Composable
private fun Banner(p: Period, b: Period) {
    val word = when (p.kind) { "WEEK" -> "the week before"; "MONTH" -> "the month before"; "YEAR" -> "the year before"; else -> "the day before" }
    Column(Modifier.fillMaxWidth().padding(16.dp, 4.dp).clip(RoundedCornerShape(32.dp)).background(Brush.linearGradient(listOf(Color(0xFF6A4CE2), Color(0xFF2468C4), Color(0xFF007A63)))).padding(20.dp)) {
        Text(if (p.kind == "DAY") p.days.first().off?.let { "Off day: $it" } ?: "Your day in numbers" else "${p.days.size} days" + (if (p.off > 0) ", ${p.off} off" else ""), color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelLarge)
        listOf(listOf(Num(LifeLogic.shortSpan(p.focusMs), "studied", change(p.focusMs.toDouble(), b.focusMs.toDouble()), Icons.Outlined.School), Num(LifeLogic.money(p.spent), "spent", change(p.spent, b.spent), Icons.Outlined.Payments), Num("${p.reviews}", "cards", change(p.reviews.toDouble(), b.reviews.toDouble()), Icons.Outlined.Style)),
            listOf(Num("${p.tasksDone}", "tasks done", change(p.tasksDone.toDouble(), b.tasksDone.toDouble()), Icons.Outlined.TaskAlt), Num(p.mood?.let { LifeLogic.moodWords[Math.round(it).toInt().coerceIn(1, 5)] } ?: "\u2013", "mood", null, Icons.Outlined.Mood), Num(LifeLogic.money(p.words.toDouble()), "words", change(p.words.toDouble(), b.words.toDouble()), Icons.Outlined.EditNote))).forEach { r ->
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { r.forEach { n -> Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.14f)).padding(12.dp)) { Icon(n.icon, null, Modifier.size(18.dp), tint = Color.White.copy(alpha = 0.85f)); Text(n.value, Modifier.padding(top = 6.dp), color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(n.label + (n.change?.let { "  $it" } ?: ""), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall, maxLines = 1) } } }
        }
        if (!b.empty) Text("Compared with $word", Modifier.padding(top = 10.dp), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
    }
}
private data class Num(val value: String, val label: String, val change: String?, val icon: ImageVector)

/** The day's blocks as the calendar draws them, from the first to the last. */
@Composable
private fun HoursOfDay(w: World, f: DayFacts, ln: LifeNav) {
    if (f.blocks.isEmpty()) return
    val zone = ZoneId.systemDefault(); val s = LocalDate.ofEpochDay(f.day).atStartOfDay(zone).toInstant().toEpochMilli(); val from = ((f.blocks.first().start - s) / 3_600_000).toInt().coerceIn(0, 23); val to = Math.ceil((f.blocks.maxOf { it.end } - s) / 3_600_000.0).toInt().coerceIn(from + 1, 24)
    LCard { CardHead("Hour by hour", Icons.Outlined.ViewDay, Sec.CALENDAR.color(), "Calendar") { ln.go("life/calendar?mode=day&day=${f.day}") }; Spacer(Modifier.height(10.dp))
        Row { Column(Modifier.width(38.dp)) { (from until to).forEach { h -> Box(Modifier.height(54.dp)) { Text("%02d".format(h), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } } }; DayColumn(w, f.day, System.currentTimeMillis(), 54.dp, true, Modifier.weight(1f), ln, from, to, tapToAdd = false) } }
}

private fun LazyListScope.period(vm: AppViewModel, w: World, p: Period, b: Period, ln: LifeNav, onDay: (Long) -> Unit) {
    val year = p.kind == "YEAR"
    item(key = "story") { val ai = remember { LifeAi(vm.app) }; AiCard("The story of it", "Tell me this ${p.kind.lowercase()}", vm, "${p.from}:${p.last}", "story:${p.from}:${p.last}") { ai.story(w, p.from, p.last, it) } }
    if (!year && p.days.any { it.blocks.isNotEmpty() || it.off != null }) item(key = "strips") { LCard { CardHead("Where the time went", Icons.Outlined.ViewTimeline, Sec.CALENDAR.color()); Text("Each line is a day, midnight to midnight. Tap one to open it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.height(8.dp)); Strips(p, onDay)
        val names = p.days.flatMap { it.blocks }.filter { it.kind == TimeBlocks.FOCUS }.groupBy { it.color }.map { (c, l) -> Triple(c, w.tasks[l.first().taskId]?.let { w.habits[it.habitId]?.name } ?: l.first().sub.ifBlank { l.first().title }, l.sumOf { it.activeMs }) }.sortedByDescending { it.third }.take(8)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { names.forEach { Key(it.second, Color(it.first)) }; if (p.off > 0) Key("Off day", MaterialTheme.colorScheme.tertiaryContainer) } } }
    if (p.focusMs > 0) item(key = "study") { LCard { CardHead("Study", Icons.Outlined.School, Sec.CALENDAR.color(), "Stats") { ln.openMain("stats") }
        val c = p.columns { it.focusMs / 60000.0 }; Spacer(Modifier.height(6.dp)); MiniBars(c.map { it.second }, { c[it].first }, { LifeLogic.span((it * 60_000).toLong()) }, height = 110.dp, color = Sec.CALENDAR.color(), idle = "${LifeLogic.span(p.focusMs / p.days.dropWhile { it.focusMs == 0L }.count { it.off == null }.coerceAtLeast(1))} on a usual day, in ${p.sessions} session${if (p.sessions == 1) "" else "s"}", axis = listOf(0 to c.first().first, c.lastIndex to c.last().first).distinct(), marks = if (year) emptySet() else p.days.indices.filter { p.days[it].off != null }.toSet())
        val top = p.byProject.firstOrNull()?.second ?: 1L; p.byProject.take(6).forEach { (id, ms) -> val col = w.projects[id]?.color?.let { Color(it.toInt()) } ?: MaterialTheme.colorScheme.primary; Column(Modifier.padding(top = 10.dp)) { Row { Text(w.projects[id]?.name ?: "Study", Modifier.weight(1f), fontWeight = FontWeight.Medium); Text(LifeLogic.span(ms)) }; Spacer(Modifier.height(4.dp)); Meter(ms.toFloat() / top, col) } }
        Text("Most time", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.labelLarge); p.byTask.take(5).forEach { (id, ms) -> Line(w.tasks[id]?.title ?: "Focus", trailing = LifeLogic.span(ms)) { ln.openMain("task/$id") } }
    } }
    if (p.focusMs > 0 && p.days.size >= 7) item(key = "heat") { LCard { CardHead("When you study", Icons.Outlined.GridView, Sec.CALENDAR.color()); Heat(p.hours()) } }
    if (p.reviews > 0) item(key = "cards") { LCard { CardHead("Flashcards", Icons.Outlined.Style, Sec.QUOTES.color(), "Stats") { ln.openMain("card_stats") }; Row(verticalAlignment = Alignment.CenterVertically) { Ring((p.recall ?: 0) / 100f, size = 84.dp, color = Sec.QUOTES.color()) { Text("${p.recall}%", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }; Column(Modifier.weight(1f).padding(start = 16.dp)) { Text("${p.remembered} of ${p.reviews} remembered"); val c = p.columns { it.reviews.toDouble() }; MiniBars(c.map { it.second }, { c[it].first }, { "${it.toInt()} cards" }, height = 56.dp, color = Sec.QUOTES.color()) } } } }
    if (p.tx.isNotEmpty()) item(key = "money") { val colors = rememberCategoryColors(w); val sl = slicesOf(w, p.tx, colors, otherColor()); var sel by remember(p.from, p.kind) { mutableStateOf<String?>(null) }
        LCard { CardHead("Money", Icons.Outlined.Payments, Sec.MONEY.color(), "Open") { ln.go("life/money") }; Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Stat(LifeLogic.money(p.earned), "came in", Modifier.weight(1f), Icons.Outlined.South, Sec.MONEY.color()); Stat(LifeLogic.money(p.spent), "went out", Modifier.weight(1f), Icons.Outlined.North, Sec.HABITS.color()); Stat(LifeLogic.money(p.earned - p.spent), "kept", Modifier.weight(1f), Icons.Outlined.Savings) }
            Spacer(Modifier.height(12.dp)); val c = p.columns { it.spent }; MiniBars(c.map { it.second }, { c[it].first }, LifeLogic::money, height = 96.dp, color = Sec.MONEY.color(), idle = "${LifeLogic.money(Math.round(p.spent / p.days.dropWhile { it.tx.isEmpty() }.size.coerceAtLeast(1)).toDouble())} a day", axis = listOf(0 to c.first().first, c.lastIndex to c.last().first).distinct())
            if (sl.isNotEmpty()) { Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), Alignment.Center) { Donut(sl, size = 172.dp, selected = sel, onPick = { sel = it }) { val s = sl.firstOrNull { it.key == sel }; Text(s?.label ?: "Spent", style = MaterialTheme.typography.labelMedium); Text(LifeLogic.money(s?.value ?: p.spent), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) } }
                sl.sortedByDescending { it.value }.forEach { s -> Row(Modifier.fillMaxWidth().clickable { sel = if (sel == s.key) null else s.key }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(11.dp).clip(CircleShape).background(s.color)); Text(s.label, Modifier.weight(1f).padding(start = 10.dp)); Text("${Math.round(s.value / p.spent.coerceAtLeast(0.01) * 100)}%   ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(LifeLogic.money(s.value), fontWeight = FontWeight.Medium) } } }
            if (p.avoidable + p.wastage > 0) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Stat(LifeLogic.money(p.avoidable), "avoidable", Modifier.weight(1f), Icons.Outlined.RemoveShoppingCart, Sec.QUOTES.color()); Stat(LifeLogic.money(p.wastage), "wasted", Modifier.weight(1f), Icons.Outlined.DeleteSweep, BAD) }
            p.tx.filter { it.kind == Tx.EXPENSE }.sortedByDescending { it.amount }.take(3).let { l -> if (l.size == 3) { Text("Biggest", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.labelLarge); l.forEach { t -> TxRow(t, w) { ln.tx(t.id) } } } }
        } }
    if (p.moods.isNotEmpty()) item(key = "mood") { LCard { CardHead("Mood", Icons.Outlined.Mood, Sec.HABITS.color(), "Year map") { ln.go("life/journal?tab=moods") }; Spacer(Modifier.height(8.dp))
        if (!year) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) { p.days.forEach { f -> Box(Modifier.weight(1f).height(if (p.days.size > 14) 34.dp else 44.dp).clip(RoundedCornerShape(5.dp)).background(if (f.mood > 0) moodColor(f.mood) else MaterialTheme.colorScheme.surfaceContainerHighest).clickable(onClickLabel = "${LocalDate.ofEpochDay(f.day)} ${LifeLogic.moodWords[f.mood]}") { onDay(f.day) }, Alignment.Center) { if (f.mood > 0 && p.days.size <= 7) MoodFace(f.mood, size = 30.dp) } } }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) { (1..5).forEach { m -> Column(horizontalAlignment = Alignment.CenterHorizontally) { MoodFace(m, size = 34.dp); Text("${p.moods.count { it.second == m }}", style = MaterialTheme.typography.titleSmall); Text(LifeLogic.moodWords[m], style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } } } } }
    if (p.trackers.isNotEmpty()) item(key = "track") { LCard { CardHead("Trackers", Icons.Outlined.Insights, Sec.HABITS.color(), "Open") { ln.go("life/habits") }
        p.trackers.forEach { (t, l) -> val d = l.groupBy { it.day }.mapValues { LifeLogic.dayValue(t, it.value) }; Column(Modifier.fillMaxWidth().press { ln.go("life/tracker/${t.id}") }.padding(vertical = 8.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { Icon(trackerIcon(t), null, Modifier.size(20.dp), tint = Sec.HABITS.color()); Text(t.title, Modifier.weight(1f).padding(start = 10.dp), fontWeight = FontWeight.Medium); Text(when (t.tag) { "SCALE" -> "${"%.1f".format(d.values.average())}/10"; "YESNO" -> "${d.values.count { it > 0 }} days"; else -> LifeLogic.trackerValue(t, d.values.sum()) }) }
            if (!year) { val top = d.values.max().coerceAtLeast(0.01); Row(Modifier.fillMaxWidth().height(26.dp).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) { p.days.forEach { f -> val v = d[f.day] ?: 0.0; Box(Modifier.weight(1f).fillMaxHeight((v / top).toFloat().coerceIn(0.1f, 1f)).clip(RoundedCornerShape(2.dp)).background(if (v > 0) Sec.HABITS.color() else MaterialTheme.colorScheme.surfaceContainerHighest)) } } } } }
    } }
    val wars = w.items.filter { it.kind == LifeKind.BADHABIT && (it.tag == "ACTIVE" || p.days.any { d -> d.slips.any { s -> s.ref == it.id } }) }
    if (wars.isNotEmpty()) item(key = "war") { LCard { CardHead("War mode", Icons.Outlined.Shield, Sec.HABITS.color()); wars.forEach { h -> val s = p.days.sumOf { d -> d.slips.count { it.ref == h.id } }; val u = p.days.sumOf { d -> d.warLogs.count { it.ref == h.id && it.tag != "NOTE" } }; Line(h.title, "$u urge${if (u == 1) "" else "s"} beaten, $s slip${if (s == 1) "" else "s"}", Icons.Outlined.Shield, if (s == 0) GOOD else Sec.HABITS.color(), trailing = "${LifeLogic.runDays(h)} days") { ln.go("life/war/${h.id}") } } } }
    if (p.people.isNotEmpty()) item(key = "people") { LCard { CardHead("People", Icons.Outlined.People, Sec.PEOPLE.color()); Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) { p.people.take(16).forEach { (x, n) -> Column(Modifier.width(70.dp).press { ln.person(x.id) }, horizontalAlignment = Alignment.CenterHorizontally) { Avatar(x.title, x.ref, 56.dp); Text(x.title.substringBefore(' '), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1); Text("$n day${if (n == 1) "" else "s"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } } } } }
    item(key = "counts") { fun n(f: (DayFacts) -> Int) = p.days.sumOf(f)
        val l = listOf(Triple(n { it.events.size }, "events", Icons.Outlined.Event), Triple(n { it.studyDone.size }, "study tasks done", Icons.Outlined.School), Triple(n { d -> d.tasks.count { it.flag } }, "life tasks done", Icons.Outlined.TaskAlt), Triple(n { it.notes.size }, "notes", Icons.Outlined.StickyNote2), Triple(n { it.quotes.size }, "quotes added", Icons.Outlined.FormatQuote), Triple(n { d -> d.books.count { it.tag == "DONE" } }, "books finished", Icons.AutoMirrored.Outlined.MenuBook), Triple(n { it.finds.size }, "things saved", Icons.Outlined.BookmarkBorder), Triple(n { it.mistakes.size }, "mistakes learned from", Icons.Outlined.Lightbulb), Triple(n { it.listDone.size }, "list items ticked", Icons.Outlined.Checklist), Triple(n { it.journals.size }, "journal entries", Icons.Outlined.AutoStories), Triple(p.off, "off days", OffIcon)).filter { it.first > 0 }
        if (l.isNotEmpty()) LCard { CardHead("Everything else you did", Icons.Outlined.DoneAll); Spacer(Modifier.height(8.dp)); val cs = seriesColors(); l.chunked(3).forEachIndexed { r, row -> Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEachIndexed { i, (v, t, ic) -> Stat("$v", t, Modifier.weight(1f), ic, cs[(r * 3 + i) % cs.size]) }; repeat(3 - row.size) { Spacer(Modifier.weight(1f)) } } } } }
    val quotes = p.days.flatMap { it.quotes }; if (quotes.isNotEmpty()) item(key = "q") { QuoteCard(quotes[(p.from % quotes.size).toInt()]) { ln.go("life/journal?tab=quotes") } }
}

/** A line for each day with everything timed on it. */
@Composable
private fun Strips(p: Period, onDay: (Long) -> Unit) {
    val zone = ZoneId.systemDefault(); val h = if (p.days.size > 14) 17.dp else 28.dp; val bg = MaterialTheme.colorScheme.surfaceContainerHigh; val off = MaterialTheme.colorScheme.tertiaryContainer
    p.days.forEach { d -> val s = LocalDate.ofEpochDay(d.day).atStartOfDay(zone).toInstant().toEpochMilli(); val dt = LocalDate.ofEpochDay(d.day)
        Row(Modifier.fillMaxWidth().height(h).clickable(onClickLabel = "Open $dt") { onDay(d.day) }, verticalAlignment = Alignment.CenterVertically) {
            Text(dt.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()) + " ${dt.dayOfMonth}", Modifier.width(34.dp), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Canvas(Modifier.weight(1f).fillMaxHeight().padding(vertical = 1.5.dp).semantics { contentDescription = "${LifeLogic.span(d.focusMs)} studied on $dt" }) { val r = CornerRadius(3.dp.toPx()); drawRoundRect(if (d.off != null) off else bg, cornerRadius = r); d.blocks.forEach { b -> val a = ((b.start - s) / 86_400_000f).coerceIn(0f, 1f) * size.width; val z = ((b.end - s) / 86_400_000f).coerceIn(0f, 1f) * size.width; drawRoundRect(Color(b.color), Offset(a, 0f), Size((z - a).coerceAtLeast(2.dp.toPx()), size.height), r) } }
        } }
    Row(Modifier.fillMaxWidth().padding(start = 34.dp, top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) { listOf("00", "06", "12", "18", "24").forEach { Text(it, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
}

/** Study minutes by weekday and hour: one colour, stronger where there was more. */
@Composable
private fun Heat(v: Array<DoubleArray>) {
    val top = v.maxOf { it.max() }.coerceAtLeast(1.0); val c = Sec.CALENDAR.color(); val bg = MaterialTheme.colorScheme.surfaceContainerHigh; var sel by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val best = v.indices.flatMap { d -> v[d].indices.map { d to it } }.maxBy { (d, h) -> v[d][h] }; val s = sel ?: best
    Text((if (sel == null) "Most on " else "") + "${DayOfWeek.of(s.first + 1).getDisplayName(TextStyle.FULL, Locale.getDefault())}, %02d:00 to %02d:00: ".format(s.second, (s.second + 1) % 24) + LifeLogic.span((v[s.first][s.second] * 60_000).toLong()), Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.bodyMedium)
    v.forEachIndexed { d, row -> Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) { Text(DayOfWeek.of(d + 1).getDisplayName(TextStyle.NARROW, Locale.getDefault()), Modifier.width(16.dp), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant); row.forEachIndexed { h, x -> Box(Modifier.weight(1f).height(20.dp).clip(RoundedCornerShape(3.dp)).background(if (x <= 0) bg else c.copy(alpha = (0.2f + 0.8f * (x / top).toFloat()).coerceIn(0f, 1f))).clickable(onClickLabel = "%02d:00".format(h)) { sel = if (sel == d to h) null else d to h }) } } }
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) { listOf("00", "06", "12", "18", "24").forEach { Text(it, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
}
