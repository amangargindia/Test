package app.focusproject.ui.life

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.quietly
import app.focusproject.life.DayFacts
import app.focusproject.life.LifeAi
import app.focusproject.life.LifeExport
import app.focusproject.life.LifeFacts
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifePeople
import app.focusproject.life.LifePlan
import app.focusproject.life.LifeQuick
import app.focusproject.life.LifeText
import app.focusproject.life.TimeBlocks
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.OffDayBanner
import app.focusproject.ui.OffDayDialog
import app.focusproject.ui.Routes
import app.focusproject.ui.WritingLook
import app.focusproject.ui.appear
import app.focusproject.ui.calendar.DayMark
import app.focusproject.ui.calendar.WeekStrip
import app.focusproject.ui.counted
import app.focusproject.ui.mentionOffer
import app.focusproject.ui.rememberNow
import app.focusproject.ui.rememberOffDays
import app.focusproject.ui.wholeLinks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** The cards of the front page. Each can be left out in the settings of Life. */
enum class HomeCard(val label: String, val icon: ImageVector, val area: LifeArea) {
    TODAY("Today", Icons.Outlined.Today, LifeArea.JOURNAL), MONEY("Money", LifeArea.MONEY.icon, LifeArea.MONEY), HABITS("Habits", LifeArea.HABITS.icon, LifeArea.HABITS), COMING("Coming up", LifeArea.CALENDAR.icon, LifeArea.CALENDAR), NOTES("Notes", LifeArea.NOTES.icon, LifeArea.NOTES),
    REVIEW("How yesterday went", Icons.Outlined.Assessment, LifeArea.HOME), QUOTE("A quote you kept", Icons.Outlined.FormatQuote, LifeArea.JOURNAL), PEOPLE("Get in touch", Icons.Outlined.People, LifeArea.JOURNAL), MEMORIES("On this day", Icons.Outlined.History, LifeArea.JOURNAL);
    companion object { fun hidden(text: String) = text.split(',').mapNotNull { n -> entries.firstOrNull { it.name == n } }.toSet() }
}

/** The front page of Life: the week, the day, money, habits and what is coming, each a tap from its own page. */
@Composable
fun LifeHomeScreen(vm: AppViewModel, nav: NavHostController) {
    val life = vm.app.life; val m = rememberMoney(vm); val items = m.items; val tx = m.tx; val prefs = vm.app.prefs
    val off = rememberOffDays(prefs); val today = LifeLogic.today(); val tick by prefs.changes.collectAsState(); val hidden = remember(tick) { HomeCard.hidden(prefs.homeHidden) }
    val facts by produceState<DayFacts?>(null, items, tx, today, off) { quietly { LifeFacts.load(vm.app, today, today, items, tx).first() }?.let { value = it } }
    val touch by produceState(emptyList<Pair<LifeItem, Long>>(), items, tx, today) { value = withContext(Dispatchers.Default) { LifePeople.overdue(items, tx, today).take(4) } }
    var markOff by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { life.seedMoney() }
    LifeScaffold(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM")), nav, root = true, actions = { IconButton(onClick = { nav.navigate("life/ask") }) { Icon(Icons.Outlined.Search, "Search or ask your life") }; LifeMenu(vm, nav, items, tx) { markOff = true } }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize()) {
            item(key = "week") { Week(items, off, today) { nav.navigate("life/day/$it") } }
            item(key = "add") { QuickAdd(vm, items, tx) }
            off[LocalDate.now()]?.let { r -> item(key = "off") { OffDayBanner(r, Modifier.padding(16.dp, 6.dp)) { vm.run { vm.app.trashBox.offDay(LocalDate.now()) } } } }
            LifeLogic.runningTime(items)?.let { r -> item(key = "timer") { RunningTimeCard(vm, r) } }
            var n = 0
            fun card(c: HomeCard, show: Boolean = true, content: @Composable () -> Unit) { if (show && c !in hidden) { val at = n++; item(key = c.name) { Tinted(c.area.color) { Box(Modifier.appear(at)) { content() } } } } }
            card(HomeCard.TODAY) { TodayCard(vm, nav, items, facts, today) }
            card(HomeCard.MONEY) { MoneyHome(vm, nav, m) }
            card(HomeCard.HABITS) { HabitsCard(vm, nav, items, today) }
            card(HomeCard.COMING) { ComingUp(vm, nav, items, today) }
            card(HomeCard.NOTES) { NotesCard(nav, items) }
            val review = items.filter { it.kind == LifeKind.REVIEW && it.tag == "DAY" && it.day != null && it.day!! in today - 2..today - 1 && it.title.isNotBlank() }.maxByOrNull { it.day!! }
            card(HomeCard.REVIEW, review != null) { review?.let { r -> LifeCard("How ${LifeLogic.dayWords(r.day)} went", icon = Icons.Outlined.Assessment, tint = LifeArea.HOME.color, onClick = { nav.navigate("life/report?day=${r.day}&kind=DAY") }) { Text(r.title, style = MaterialTheme.typography.bodyLarge) } } }
            val quotes = items.filter { it.kind == LifeKind.QUOTE && it.body.isNotBlank() }.let { q -> q.filter { it.flag }.ifEmpty { q } }
            card(HomeCard.QUOTE, quotes.isNotEmpty()) { QuoteCard(quotes, items) { nav.navigate("life/item/${it.id}") } }
            card(HomeCard.PEOPLE, touch.isNotEmpty()) { LifeCard("Get in touch", icon = Icons.Outlined.People, tint = LifeArea.JOURNAL.color) { touch.forEach { (p, d) -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { nav.navigate("life/person/${p.id}") }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { Avatar(p, 38); Text(p.title, Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge); Text("$d days", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge) } } } }
            val memories = facts?.life?.onThisDay.orEmpty()
            card(HomeCard.MEMORIES, memories.isNotEmpty()) { Memories(memories) { nav.navigate("life/entry/$it") } }
            item(key = "vault") { Tinted(LifeArea.VAULT.color) { LifeCard(null, onClick = { nav.navigate("life/vault") }) { Row(verticalAlignment = Alignment.CenterVertically) { AreaDot(LifeArea.VAULT.icon, LifeArea.VAULT.ink, 40); Column(Modifier.weight(1f).padding(start = 14.dp)) { Text("Vault", style = MaterialTheme.typography.titleMedium); Text("Passwords and documents", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }; Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) } } }; Gap(28) }
        }
    }
    if (markOff) OffDayDialog(prefs) { markOff = false }
}

/** The week in the calendar of the app: a day written about is shaded by its mood, and a dot stands for each plan. */
@Composable
private fun Week(items: List<LifeItem>, off: Map<LocalDate, String>, today: Long, onDay: (Long) -> Unit) {
    val byDay = remember(items, today) { LifePlan.expand(items, today - 60, today + 60).filter { it.day != null && (it.kind == LifeKind.JOURNAL || it.kind == LifeKind.EVENT || it.kind == LifeKind.TASK && !it.flag) }.groupBy { it.day!! } }
    WeekStrip(LocalDate.ofEpochDay(today), Modifier.padding(bottom = 4.dp), { d ->
        val l = byDay[d.toEpochDay()].orEmpty(); val e = l.firstOrNull { it.kind == LifeKind.JOURNAL }; val plans = l.filter { it.kind != LifeKind.JOURNAL }
        DayMark(fill = if (e == null) (if (d in off) LifeArea.CALENDAR.color.copy(alpha = 0.16f) else null) else if (e.amount > 0) moodSteps[(e.amount.toInt() - 1).coerceIn(0, 4)] else LifeArea.JOURNAL.color.copy(alpha = 0.18f), dots = plans.take(3).map { Color(LifeFacts.eventColor(it)) }, said = listOfNotNull(if (e != null) "written" else null, off[d]?.let { "day off" }, plans.size.takeIf { it > 0 }?.let { "$it planned" }).joinToString(", "))
    }) { onDay(it.toEpochDay()) }
}

/** The notes that are pinned and the ones changed last, with a way to begin one. */
@Composable
private fun NotesCard(nav: NavHostController, items: List<LifeItem>) {
    val all = remember(items) { items.filter { it.kind == LifeKind.NOTE }.sortedWith(compareByDescending<LifeItem> { it.flag }.thenByDescending { it.updatedAt }) }
    LifeCard("Notes", icon = LifeArea.NOTES.icon, tint = LifeArea.NOTES.color, onClick = { nav.toArea("life/notes") }, action = { IconButton(onClick = { nav.newNote(voice = true) }) { Icon(Icons.Outlined.Mic, "Speak a note") }; IconButton(onClick = { nav.newNote() }) { Icon(Icons.Outlined.Edit, "Write a note") } }) {
        if (all.isEmpty()) Text("Ideas, plans, lists: anything that is not about one day.", color = MaterialTheme.colorScheme.onSurfaceVariant) else NoteLines(all.take(3), items) { nav.navigate("life/note/${it.id}") }
    }
}

/** Everything that is not a page of its own: report, export, the recycle bin and settings. */
@Composable
private fun LifeMenu(vm: AppViewModel, nav: NavHostController, items: List<LifeItem>, tx: List<MoneyTx>, onOff: () -> Unit) {
    var open by remember { mutableStateOf(false) }; val context = LocalContext.current
    IconButton(onClick = { open = true }) { Icon(Icons.Outlined.MoreVert, "Life menu") }
    DropdownMenu(open, { open = false }, shape = RoundedCornerShape(18.dp)) {
        @Composable fun entry(label: String, icon: ImageVector, go: () -> Unit) = DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(icon, null) }, onClick = { open = false; go() })
        entry("Report", Icons.Outlined.Assessment) { nav.navigate("life/report") }
        entry("Ask your life", Icons.Outlined.AutoAwesome) { nav.navigate("life/ask") }
        entry("Mark a day off", Icons.Outlined.BeachAccess, onOff)
        entry("Export as CSV files", Icons.Outlined.FileDownload) { LifeExport.shareZip(context, LifeExport.all(items, tx)) }
        entry("Recycle bin", Icons.Outlined.DeleteOutline) { vm.openInApp(Routes.TRASH) }
        entry("Life settings", Icons.Outlined.Settings) { nav.navigate("life/settings") }
    }
}

internal fun draftLook(d: LifeQuick.Draft): Pair<ImageVector, Color> = when (d.label) {
    "Expense" -> Icons.Outlined.NorthEast to LifeArea.MONEY.color; "Income" -> Icons.Outlined.SouthWest to LifeArea.MONEY.color; "Event" -> Icons.Outlined.Event to LifeArea.CALENDAR.color; "Task" -> Icons.Outlined.TaskAlt to LifeArea.CALENDAR.color
    "Tracker" -> Icons.Outlined.Insights to LifeArea.HABITS.color; "Quote" -> Icons.Outlined.FormatQuote to LifeArea.JOURNAL.color; "Note" -> LifeArea.NOTES.icon to LifeArea.NOTES.color; "Person" -> Icons.Outlined.PersonAdd to LifeArea.JOURNAL.color; "List" -> Icons.Outlined.Checklist to LifeArea.JOURNAL.color; "Find" -> Icons.Outlined.BookmarkBorder to LifeArea.JOURNAL.color; else -> LifeArea.JOURNAL.icon to LifeArea.JOURNAL.color
}

/**
 * One box for anything. What the phone understands by itself is shown under the words while they are written; the rest
 * is read by the AI, or goes into the journal. Nothing is saved before it was shown.
 */
@Composable
private fun QuickAdd(vm: AppViewModel, items: List<LifeItem>, tx: List<MoneyTx>) {
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }; var read by remember { mutableStateOf<List<LifeQuick.Draft>?>(null) }; val job = rememberAiJob(vm); val people = remember(items) { LifePeople.people(items) }; val focus = LocalFocusManager.current
    val smart = LifeAi(vm.app).ready
    fun understood(t: String) = t to LifeQuick.lines(t).let { l -> l.map { LifeQuick.local(it, items, tx) }.zip(l) }
    fun drafts(own: List<Pair<LifeQuick.Draft?, String>>) = if (own.isNotEmpty() && (own.all { it.first != null } || !smart)) own.map { (d, l) -> d ?: LifeQuick.Draft("Journal", l, journal = l) } else null
    // Read away from the screen, so no letter waits for it. What is shown can be a letter behind; what is saved never is.
    var own by remember { mutableStateOf(understood("")) }
    LaunchedEffect(text.text, items, tx) { val t = text.text; own = withContext(Dispatchers.Default) { understood(t) } }
    val shown = read ?: remember(own, smart) { drafts(own.second) }
    val left = remember(shown) { mutableStateListOf<Int>() }
    fun ask() = job.start { ai -> read = ai.quick(text.text, items, tx).ifEmpty { vm.toast("Nothing to save was found in that"); null } }
    // Left first, emptied then: a field that is left hands back what it holds, and the line would be in the box again.
    fun save(all: List<LifeQuick.Draft>) { val chosen = all.filterIndexed { i, _ -> i !in left }; if (chosen.isEmpty()) return; focus.clearFocus(); text = TextFieldValue(); read = null; vm.run { saveDrafts(vm, chosen); vm.toast("Added: ${chosen.joinToString { it.label.lowercase() }}") } }
    fun send() { val now = read ?: if (own.first == text.text) shown else { left.clear(); drafts(understood(text.text).second) }; if (now == null) ask() else save(now) }
    Surface(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) { Column(Modifier.animateContentSize()) {
        mentionOffer(text, people, items) { text = it }?.let { Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) { it() } }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Writing(text, { text = wholeLinks(text, it); read = null }, "300 on lunch, call @Asha at 5, slept 7 h", Modifier.weight(1f), look = WritingLook(people, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary))
            if (job.busy) CircularProgressIndicator(Modifier.padding(14.dp).size(20.dp), strokeWidth = 2.dp) else if (text.text.isNotBlank()) FilledIconButton(onClick = { send() }, Modifier.padding(end = 8.dp)) { Icon(if (shown == null) Icons.Outlined.AutoAwesome else Icons.AutoMirrored.Outlined.Send, if (shown == null) "Read it with AI" else "Add") }
        }
        AnimatedVisibility(shown != null && text.text.isNotBlank()) { Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) { shown.orEmpty().forEachIndexed { i, d -> val on = i !in left; val (icon, tint) = draftLook(d)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(enabled = shown.orEmpty().size > 1) { if (on) left += i else left -= i }.padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { AreaDot(icon, if (on) tint.readableOn(MaterialTheme.colorScheme.surface) else MaterialTheme.colorScheme.outline, 34)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text(d.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(LifeText.plain(d.detail), style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis, textDecoration = if (on) null else TextDecoration.LineThrough) }
                if (shown.orEmpty().size > 1) Checkbox(on, null) } } } }
    } }
}

/** Saves checked drafts; trackers and notebooks named for the first time are made once. */
internal suspend fun saveDrafts(vm: AppViewModel, drafts: List<LifeQuick.Draft>) {
    val life = vm.app.life
    val made = HashMap<String, String>()
    drafts.forEach { d ->
        d.made?.let { t -> made.getOrPut(t.kind + t.title.lowercase()) { life.put(t).id } }
        when {
            d.journal != null -> life.addToJournal(d.day, d.journal)
            d.tx != null -> life.putTx(d.tx)
            d.item != null -> life.put(LifePlan.defaults(d.made?.let { d.item.copy(ref = made[it.kind + it.title.lowercase()]) } ?: d.item, vm.app.prefs.eventMinutes, vm.app.prefs.eventRemind))
        }
    }
}

@Composable
internal fun RunningTimeCard(vm: AppViewModel, r: LifeItem) {
    val now = rememberNow(1000, r.at ?: 0L)
    LifeCard(null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AreaDot(habitIcon(r.title, "TIME"), LifeArea.HABITS.ink, 44)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(r.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val s = ((now - (r.at ?: now)) / 1000).coerceAtLeast(0)
                Text("%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60), style = MaterialTheme.typography.headlineSmall)
            }
            FilledIconButton(onClick = { vm.run { vm.app.life.stopTime() } }, Modifier.size(48.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = LifeArea.HABITS.color, contentColor = Color.White)) { Icon(Icons.Outlined.Stop, "Stop ${r.title}") }
        }
    }
}

/** The first words of an entry, without its headings, pictures and empty lines. */
internal fun opening(text: String): String = text.lineSequence().filter { it.isNotBlank() && !LifeText.isMedia(it.trim()) && !it.trimStart().startsWith("#") }.joinToString(" ") { it.trim() }

@Composable
private fun TodayCard(vm: AppViewModel, nav: NavHostController, items: List<LifeItem>, f: DayFacts?, today: Long) {
    val entry = remember(items, today) { items.firstOrNull { it.kind == LifeKind.JOURNAL && it.day == today } }; val people = remember(items) { LifePeople.people(items) }; val photos = f?.photos.orEmpty()
    LifeCard("Today", icon = LifeArea.JOURNAL.icon, tint = LifeArea.JOURNAL.ink, onClick = { nav.navigate("life/entry/$today") }, action = {
        IconButton(onClick = { nav.navigate("life/entry/$today?voice=1") }) { Icon(Icons.Outlined.Mic, "Speak today's entry") }; TextButton(onClick = { nav.navigate("life/day/$today") }) { Text("Overview") } }) {
        MoodRow(entry?.amount?.toInt() ?: 0) { x -> vm.run { vm.app.life.editEntry(today) { it.copy(amount = x.toDouble()) } } }
        Gap(6); val text = entry?.body?.let(::opening).orEmpty()
        if (text.isBlank()) Text("Nothing written yet. Tap to write.", color = MaterialTheme.colorScheme.onSurfaceVariant) else MentionText(text, people, maxLines = 3, onPerson = { nav.navigate("life/person/${it.id}") })
        if (photos.isNotEmpty()) { Gap(10); Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { photos.take(4).forEachIndexed { i, p -> Thumb(p.url, Modifier.weight(1f).aspectRatio(1f), if (i == 3 && photos.size > 4) "+${photos.size - 4}" else "") { nav.navigate("life/photos?at=${android.net.Uri.encode(p.url)}") } }; repeat(4 - photos.size.coerceAtMost(4)) { Spacer(Modifier.weight(1f)) } } }
        f?.let { d -> val done = d.life.tasks.count { it.kind == LifeKind.TASK && it.flag } + d.studyDone.size
            Gap(12); Row(Modifier.fillMaxWidth()) { Stat(LifeLogic.minutes(d.focusMin), "studied", Modifier.weight(1f)); Stat(cash(d.life.spent), "spent", Modifier.weight(1f)); Stat("$done", if (done == 1) "task done" else "tasks done", Modifier.weight(1f)); if (d.cards > 0) Stat("${d.cards}", "cards", Modifier.weight(1f)) }
            if (d.blocks.isNotEmpty()) { Gap(12); DayRibbon(d.blocks) } }
    }
}

/** A square of a photo, with a word over it. */
@Composable
internal fun Thumb(src: String, modifier: Modifier, over: String = "", onClick: () -> Unit) { val pic = rememberPicture(src, 300)
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable(onClick = onClick), contentAlignment = Alignment.Center) { pic?.let { Image(it.asImageBitmap(), "Photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (over.isNotEmpty()) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) { Text(over, color = Color.White, style = MaterialTheme.typography.titleMedium) } else if (LifeText.isVideo(src)) Icon(Icons.Outlined.PlayCircle, "Video", tint = Color.White) }
}

/** Money at a glance: what there is, how the month's spending runs, what it went on, and the way to every page of Money. */
@Composable
private fun MoneyHome(vm: AppViewModel, nav: NavHostController, m: MoneyData) {
    var add by rememberSaveable { mutableStateOf(false) }; val (from, to) = LifeLogic.period("MONTH", LocalDate.now()); val prefs = vm.app.prefs
    val parts = categoryParts(remember(m) { LifeLogic.byCategory(m.items, m.tx, from, to) }, m.cat, 4); val sum = parts.sumOf { it.value }
    MoneyCard(null) {
        Row(Modifier.fillMaxWidth().clickable { nav.toArea("life/money") }.padding(start = 16.dp, end = 12.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            AreaDot(LifeArea.MONEY.icon, LifeArea.MONEY.ink, 44)
            Column(Modifier.weight(1f).padding(start = 14.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { Text("Total balance", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                IconButton(onClick = { prefs.moneyHidden = !prefs.moneyHidden }, Modifier.padding(start = 2.dp).size(30.dp)) { Icon(if (LocalHideMoney.current) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (LocalHideMoney.current) "Show amounts" else "Hide amounts", Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) } }
                Text(cash(counted(m.total)), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, maxLines = 1) }
            FilledIconButton(onClick = { add = true }, Modifier.size(48.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = LifeArea.MONEY.color, contentColor = Color.White)) { Icon(Icons.Outlined.Add, "Add a payment") }
        }
        Gap(12); Text("Spent this month", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); SpendingTrend(m)
        if (sum > 0) Column(Modifier.fillMaxWidth().clickable { nav.navigate("life/money?tab=Reports") }.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(2.dp)) { parts.forEach { p -> Box(Modifier.weight((p.value / sum).toFloat().coerceAtLeast(0.015f)).fillMaxHeight().background(p.color)) } }
            Gap(8); parts.chunked(2).forEach { two -> Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) { two.forEach { p -> Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(10.dp).background(p.color, RoundedCornerShape(3.dp))); Text(p.name, Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(cash(p.value), style = MaterialTheme.typography.labelLarge, maxLines = 1) } }; if (two.size == 1) Spacer(Modifier.weight(1f)) } }
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.7.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)); Gap(6)
        listOf(listOf(Triple("Transactions", Icons.Outlined.ReceiptLong, lookColor(1)), Triple("Budgets", Icons.Outlined.Savings, lookColor(2)), Triple("Reports", Icons.Outlined.PieChart, lookColor(3)), Triple("Wallets", Icons.Outlined.AccountBalanceWallet, lookColor(0))),
            listOf(Triple("Bills", Icons.Outlined.EventRepeat, lookColor(4)), Triple("Subscriptions", Icons.Outlined.Autorenew, lookColor(6)), Triple("Debts", Icons.Outlined.Handshake, lookColor(7)), Triple("Planning", Icons.Outlined.Flag, lookColor(5)))).forEach { r -> Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) { r.forEach { (n, i, c) ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable { nav.toArea("life/money?tab=$n") }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) { AreaDot(i, c.readableOn(MaterialTheme.colorScheme.surfaceContainerLow), 42); Text(n, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) } } } }
    }
    if (add) TxDialog(vm, null, m.wallets, m.cats) { add = false }
}

/** Every tracker as a ring that fills up; a tap logs it, a long press opens it. Under them the wars being fought. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HabitsCard(vm: AppViewModel, nav: NavHostController, items: List<LifeItem>, today: Long) {
    val life = vm.app.life; val touch = LocalHapticFeedback.current; val trackers = remember(items) { items.filter { it.kind == LifeKind.TRACKER } }; val logs = remember(items, today) { items.filter { it.kind == LifeKind.TRACK && it.day == today }.groupBy { it.ref } }; val wars = remember(items) { items.filter { it.kind == LifeKind.BADHABIT && it.tag == "ACTIVE" } }
    var logging by rememberOpen(); var warlog by rememberOpen(); val running = LifeLogic.runningTime(items)?.ref
    LifeCard("Habits", icon = LifeArea.HABITS.icon, tint = LifeArea.HABITS.ink, onClick = { nav.toArea("life/habits") }) {
        if (trackers.isEmpty() && wars.isEmpty()) Text("Track water, sleep or time spent on anything, or declare war on a habit you want to break.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        trackers.take(12).chunked(4).forEach { row -> Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { row.forEach { t -> val mine = logs[t.id].orEmpty(); val v = LifeLogic.trackerDay(t, mine, today); val tint = trackTint(t); val on = running == t.id
            val part = when { v == null -> 0f; t.tag == "SCALE" -> (v / 10).toFloat(); t.amount > 0 && t.tag != "YESNO" -> (v / t.amount).toFloat(); v > 0 -> 1f; else -> 0f }
            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).combinedClickable(onLongClickLabel = "Open ${t.title}", onLongClick = { nav.navigate("life/tracker/${t.id}") }, onClickLabel = "Log ${t.title}") { touch.performHapticFeedback(HapticFeedbackType.SegmentTick)
                when (t.tag) { "TIME" -> vm.run { if (on) life.stopTime() else life.startTime(t) }; "COUNT" -> vm.run { step(life, t, mine, today, 1.0) }; "YESNO" -> vm.run { flip(life, t, mine, today) }; else -> logging = t } }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Ring(part, tint, 56.dp) { Icon(if (on) Icons.Outlined.Stop else if (t.tag == "YESNO" && part >= 1f) Icons.Outlined.Check else habitIcon(t.title, t.tag), null, Modifier.size(24.dp), tint = tint.readableOn(MaterialTheme.colorScheme.surfaceContainerLow)) }
                Text(t.title, Modifier.padding(top = 5.dp, start = 2.dp, end = 2.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (on) "running" else if (v == null) (if (t.amount > 0) "of ${LifeLogic.trackerValue(t, t.amount)}" else "") else if (t.tag == "COUNT" || t.tag == "AMOUNT") LifeLogic.money(v) + (if (t.amount > 0) " of ${LifeLogic.money(t.amount)}" else "") else LifeLogic.trackerValue(t, v), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } }; repeat(4 - row.size) { Spacer(Modifier.weight(1f)) } } }
        if (wars.isNotEmpty() && trackers.isNotEmpty()) HorizontalDivider(Modifier.padding(vertical = 8.dp), thickness = 0.7.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        wars.forEach { h -> val run = LifeLogic.runDays(h); val next = LifeLogic.nextMilestone(run); val last = LifeLogic.lastMilestone(run)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { nav.navigate("life/war/${h.id}") }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) { Ring((run - last).toFloat() / (next - last).coerceAtLeast(1), LifeArea.HABITS.color, 44.dp, 4.dp) { Text("$run", style = MaterialTheme.typography.titleSmall) }
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Text(h.title, style = MaterialTheme.typography.titleSmall); Text("${if (run == 1L) "clean day" else "clean days"}, ${next - run} more to $next", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                FilledTonalButton(onClick = { warlog = h }) { Text("Log") } } }
    }
    logging?.let { TrackDialog(vm, it) { logging = null } }
    warlog?.let { WarLogDialog(vm, it) { warlog = null } }
}

private class Soon(val day: Long, val text: String, val sub: String, val color: Color, val icon: ImageVector, val task: LifeItem? = null, val area: Boolean = true, val go: String)

/** What is coming, day by day: plans, tasks to tick, payments, birthdays and documents that run out. */
@Composable
private fun ComingUp(vm: AppViewModel, nav: NavHostController, items: List<LifeItem>, today: Long) {
    var add by rememberSaveable { mutableStateOf(false) }; val hide = LocalHideMoney.current
    val lines = remember(items, today, hide) { val l = mutableListOf<Soon>()
        LifePlan.expand(items, today, today + 7).filter { it.day != null && (it.kind == LifeKind.EVENT && it.day!! in today..today + 7 || it.kind == LifeKind.TASK && !it.flag && it.day!! <= today + 7) }.forEach { val task = it.kind == LifeKind.TASK
            l += Soon(it.day!!, LifeText.plain(it.title), listOfNotNull(it.at?.let { a -> TimeBlocks.at(a) }, it.url.takeIf { u -> u.isNotBlank() && !task }).joinToString(", "), Color(LifeFacts.eventColor(it)), if (task) Icons.Outlined.TaskAlt else Icons.Outlined.Event, it.takeIf { task }, go = "life/calendar?item=${it.id}") }
        LifeLogic.dues(items).filter { it.day != null && it.day!! <= today + 7 }.forEach { val inn = LifeLogic.isIncome(it); l += Soon(it.day!!, it.title, (if (hide) "" else LifeLogic.cash(it.amount)) + if (inn) " comes in" else "", LifeArea.MONEY.color, if (inn) Icons.Outlined.SouthWest else LifeArea.MONEY.icon, go = "life/money?tab=${if (it.kind == LifeKind.SUBSCRIPTION) "Subscriptions" else "Bills"}") }
        LifePeople.people(items).forEach { p -> LifeLogic.nextBirthday(p)?.let { (d, age) -> if (d.toEpochDay() <= today + 14) l += Soon(d.toEpochDay(), "${p.title}'s birthday", age?.let { "turns $it" }.orEmpty(), LifeArea.JOURNAL.color, Icons.Outlined.Cake, area = false, go = "life/person/${p.id}") } }
        items.filter { it.kind == LifeKind.DOC && it.day != null && it.day!! in today - 7..today + 30 }.forEach { l += Soon(it.day!!, it.title, if (it.day!! < today) "has run out" else "runs out", LifeArea.VAULT.color, LifeArea.VAULT.icon, area = false, go = "life/vault?tab=Documents") }
        l.sortedWith(compareBy({ it.day }, { it.sub.firstOrNull()?.isDigit() != true }, { it.sub })).take(10) }
    LifeCard("Coming up", icon = LifeArea.CALENDAR.icon, tint = LifeArea.CALENDAR.ink, onClick = { nav.toArea("life/calendar") }, action = { IconButton(onClick = { add = true }) { Icon(Icons.Outlined.Add, "Plan something") } }) {
        if (lines.isEmpty()) Text("Nothing in the next seven days.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        lines.groupBy { if (it.day < today) today - 1 else it.day }.forEach { (day, list) -> val late = day < today; val d = LocalDate.ofEpochDay(day)
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                Column(Modifier.width(46.dp).padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) { if (late) Icon(Icons.Outlined.ErrorOutline, "Late", tint = MaterialTheme.colorScheme.error) else { Text(if (day == today) "Today" else d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = if (day == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant); Text("${d.dayOfMonth}", style = MaterialTheme.typography.titleLarge, color = if (day == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) } }
                Column(Modifier.weight(1f).padding(start = 10.dp)) { list.forEach { x -> Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(12.dp)).background(x.color.copy(alpha = 0.13f)).clickable { if (x.area) nav.toArea(x.go) else nav.navigate(x.go) }.height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(4.dp).fillMaxHeight().background(x.color)); Column(Modifier.weight(1f).padding(start = 12.dp, top = 8.dp, bottom = 8.dp)) { Text(x.text, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis); val sub = if (late) listOf(LifeLogic.dayLabel(x.day), x.sub).filter { it.isNotBlank() }.joinToString(", ") else x.sub; if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
                    x.task?.let { t -> IconButton(onClick = { vm.run { vm.app.life.setDone(items.firstOrNull { it.id == t.id } ?: t, true) } }, Modifier.size(40.dp)) { Icon(Icons.Outlined.RadioButtonUnchecked, "Done: ${x.text}", tint = MaterialTheme.colorScheme.onSurfaceVariant) } } ?: Icon(x.icon, null, Modifier.padding(horizontal = 11.dp).size(18.dp), tint = x.color.readableOn(MaterialTheme.colorScheme.surfaceContainerLow)) } } }
            } }
    }
    if (add) PlanDialog(vm, LifeItem(kind = LifeKind.EVENT, day = today), items) { add = false }
}

@Composable
private fun QuoteCard(quotes: List<LifeItem>, items: List<LifeItem>, onOpen: (LifeItem) -> Unit) {
    var n by rememberSaveable { mutableIntStateOf(java.util.Random().nextInt(100_000)) }; val q = quotes[n % quotes.size]; val by = q.title.ifBlank { items.firstOrNull { it.id == q.ref }?.title.orEmpty() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)).clickable { onOpen(q) }.padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.FormatQuote, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.weight(1f)); if (quotes.size > 1) IconButton(onClick = { n++ }) { Icon(Icons.Outlined.Refresh, "Another quote", tint = MaterialTheme.colorScheme.onSurfaceVariant) } else Gap(40) }
        Text(LifeText.plain(q.body), Modifier.padding(end = 12.dp), style = MaterialTheme.typography.titleMedium, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Normal, maxLines = 6, overflow = TextOverflow.Ellipsis); if (by.isNotBlank()) Text(by, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The same day in the years before, with a photo of it when there is one. */
@Composable
private fun Memories(list: List<LifeItem>, onOpen: (Long) -> Unit) = LifeCard("On this day", icon = Icons.Outlined.History, tint = LifeArea.JOURNAL.ink) {
    list.take(3).forEach { e -> val d = e.day ?: return@forEach; val pic = LifeText.pictures(e.body).firstOrNull(); val ago = LocalDate.now().year - LifeLogic.date(d).year
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onOpen(d) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { if (pic != null) { Thumb(pic, Modifier.size(64.dp)) { onOpen(d) }; Spacer(Modifier.width(12.dp)) }
            Column(Modifier.weight(1f)) { Text("${LifeLogic.date(d).year}, $ago year${if (ago == 1) "" else "s"} ago", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(LifeText.plain(opening(e.body)), style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis) } } }
}
