package app.focusproject.ui.life

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.Tx
import app.focusproject.life.LifeAi
import app.focusproject.life.LifeDay
import app.focusproject.life.LifeLogic
import app.focusproject.life.PersonLinks
import app.focusproject.life.Sections
import app.focusproject.life.World
import app.focusproject.notes.Attachments
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.DeleteIcon
import app.focusproject.ui.MarkdownView
import app.focusproject.ui.MentionText
import app.focusproject.ui.OutlinedTextField
import app.focusproject.ui.openAttachment
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private val journalTabs = listOf("" to "Entries", "moods" to "Moods", "people" to "People", "quotes" to "Quotes", "books" to "Books", "lists" to "Lists", "saved" to "Saved")

/** The journal and everything kept beside it. */
@Composable
fun JournalPage(vm: AppViewModel, ln: LifeNav, start: String) {
    val w by vm.app.life.world.collectAsState(); val today = LifeLogic.today()
    var tab by rememberSaveable { mutableStateOf(start) }; var q by rememberSaveable { mutableStateOf("") }; var tag by rememberSaveable { mutableStateOf("") }; var stars by rememberSaveable { mutableStateOf(false) }
    var year by rememberSaveable { mutableStateOf(LocalDate.now().year) }; var list by rememberSaveable { mutableStateOf("") }; var cat by rememberSaveable { mutableStateOf("") }; var newList by remember { mutableStateOf(false) }; var dropList by remember { mutableStateOf<String?>(null) }
    val add: Pair<String, () -> Unit> = when (tab) {
        "people" -> "Person" to { ln.create(LifeKind.PERSON) }; "quotes" -> "Quote" to { ln.create(LifeKind.QUOTE) }; "books" -> "Book" to { ln.create(LifeKind.BOOK, tag = "TO_READ") }
        "lists" -> "List" to { newList = true }; "saved" -> "Save" to { ln.create(LifeKind.FIND) }; else -> "Write" to { ln.day(today, "entry") }
    }
    LifePage(Sec.JOURNAL, "Journal", ln, root = true, add = add, actions = { IconButton(onClick = { ln.go("life/ask") }) { Icon(Icons.Outlined.Search, "Search or ask your life") } },
        header = { Pills(journalTabs, tab, Modifier.padding(vertical = 6.dp)) { tab = it } }) {
        when (tab) {
            "moods" -> moods(w, ln, year) { year = it }
            "people" -> people(w, ln, q) { q = it }
            "quotes" -> quotes(w, ln, q) { q = it }
            "books" -> books(vm, w, ln)
            "lists" -> lists(vm, w, list, { list = it }, { newList = true }) { dropList = it }
            "saved" -> saved(w, ln, cat) { cat = it }
            else -> entries(vm, w, ln, q, { q = it }, tag, { tag = it }, stars) { stars = it }
        }
    }
    if (newList) LifeTheme(Sec.JOURNAL) { LifeSheet("New list", { newList = false }) {
        var name by remember { mutableStateOf("") }
        fun make(n: String) { vm.run { vm.app.life.put(LifeItem(kind = LifeKind.LISTNAME, title = n.trim())) }; list = n.trim(); newList = false }
        @OptIn(ExperimentalLayoutApi::class) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { listOf("Groceries", "To watch", "Gift ideas", "Packing", "Places to go", "Wishlist").filter { it !in listNames(w) }.forEach { n -> Pill(n, false) { make(n) } } }
        Field(name, { name = it }, "Another name"); Button(enabled = name.isNotBlank(), onClick = { make(name) }, modifier = Modifier.fillMaxWidth()) { Text("Make list") }
    } }
    dropList?.let { n -> val its = w.items.filter { it.kind == LifeKind.LISTITEM && it.tag == n }
        ConfirmDelete("the list $n", "${its.size} item${if (its.size == 1) "" else "s"}", onDismiss = { dropList = null }) { vm.run { its.forEach { vm.app.life.delete(it.id) }; w.items.filter { it.kind == LifeKind.LISTNAME && it.title == n }.forEach { vm.app.life.delete(it.id) }; list = "" } } }
}

private fun plain(s: String) = s.replace(Regex("""!\[[^]]*]\([^)]*\)"""), "").replace(Regex("""^#+\s+.*$""", RegexOption.MULTILINE), "").replace(Regex("""\*\*|__|^- \[[ xX]]\s""", RegexOption.MULTILINE), "").replace(Regex("\n{2,}"), "\n").trim()

private fun LazyListScope.entries(vm: AppViewModel, w: World, ln: LifeNav, q: String, onQ: (String) -> Unit, tag: String, onTag: (String) -> Unit, stars: Boolean, onStars: (Boolean) -> Unit) {
    val all = w.items.filter { it.kind == LifeKind.JOURNAL }; val today = LifeLogic.today()
    val shown = all.filter { (q.isBlank() || it.body.contains(q, true) || it.title.contains(q, true)) && (tag.isBlank() || tag in LifeDay.tags(it.body)) && (!stars || it.flag) }.sortedByDescending { it.day }
    item(key = "today") { val j = w.byDay[today]?.firstOrNull { it.kind == LifeKind.JOURNAL }; val c = MaterialTheme.colorScheme
        Surface(Modifier.fillMaxWidth().padding(16.dp, 4.dp).press(label = "Open today's page") { ln.day(today, "entry") }, shape = RoundedCornerShape(30.dp), color = c.primaryContainer) { Column(Modifier.background(Brush.linearGradient(listOf(c.primary.copy(alpha = 0.28f), Color.Transparent))).padding(22.dp)) {
            Text(LocalDate.now().let { "${it.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())}, ${it.dayOfMonth} ${it.month.getDisplayName(TextStyle.FULL, Locale.getDefault())}" }, style = MaterialTheme.typography.labelLarge, color = c.onPrimaryContainer)
            Text(j?.title?.ifBlank { null } ?: if (j == null || j.body.isBlank()) "What is worth remembering today?" else "Today", Modifier.padding(vertical = 6.dp), fontFamily = Serif, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold, color = c.onPrimaryContainer)
            if (j != null && plain(j.body).isNotBlank()) MentionText(plain(j.body), style = MaterialTheme.typography.bodyLarge.copy(fontFamily = Serif), color = c.onPrimaryContainer, maxLines = 4)
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) { listOf("${LifeDay.writingStreak(w.items)}" to "day streak", "${all.size}" to if (all.size == 1) "entry" else "entries", LifeLogic.money(all.sumOf { LifeDay.words(it.body) }.toDouble()) to "words").forEach { (v, l) -> Column { Text(v, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = c.onPrimaryContainer); Text(l, style = MaterialTheme.typography.labelSmall, color = c.onPrimaryContainer) } } }
        } }
    }
    item(key = "mood30") { MoodWave(w, today, ln) }
    item(key = "find") { Column {
        OutlinedTextField(q, onQ, Modifier.fillMaxWidth().padding(16.dp, 6.dp), singleLine = true, shape = CircleShape, placeholder = { Text("Search entries") }, leadingIcon = { Icon(Icons.Outlined.Search, null) })
        val tags = all.flatMap { LifeDay.tags(it.body) }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(14).map { it.key }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Favourites", stars, Icons.Outlined.Star) { onStars(!stars) }; tags.forEach { t -> Pill("#$t", t == tag) { onTag(if (t == tag) "" else t) } } }
    } }
    if (shown.isEmpty()) item(key = "none") { if (all.isEmpty()) EmptyState(Icons.Outlined.AutoStories, "Your story starts here", "Type or talk. Write @Name to bring in a person, #tag to group entries, and # Job on its own line to make a tab.", "Write today's page") { ln.day(today, "entry") } else EmptyState(Icons.Outlined.Search, "No entry matches", "Try another word, or ask in your own words.", "Ask your life") { ln.go("life/ask?q=" + android.net.Uri.encode(q)) } }
    var month = ""
    shown.forEach { e -> val d = LifeLogic.date(e.day ?: World.epochDay(e.createdAt)); val m = monthName(d)
        if (m != month) { month = m; item(key = "m$m") { Text(m, Modifier.padding(24.dp, 14.dp, 16.dp, 2.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) } }
        item(key = e.id) { val photo = remember(e.body) { Attachments.inText(e.body) }; val parts = remember(e.body) { Sections.titles(e.body) }
            LCard(onClick = { ln.go("life/day/${d.toEpochDay()}?tab=entry&entry=${e.id}") }) {
                Row {
                    Column(Modifier.width(48.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text("${d.dayOfMonth}", fontFamily = Serif, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary); Text(d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant); if (e.amount > 0) { Spacer(Modifier.height(8.dp)); MoodFace(e.amount.toInt(), size = 26.dp) } }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) { if (e.title.isNotBlank()) Text(e.title, Modifier.weight(1f, false), fontFamily = Serif, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); if (e.flag) Icon(Icons.Outlined.Star, "Favourite", Modifier.padding(start = 6.dp).size(18.dp), tint = Sec.QUOTES.color()) }
                        val t = plain(e.body); if (t.isNotBlank()) MentionText(t, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = Serif, fontSize = 16.sp, lineHeight = 23.sp), maxLines = 4)
                        if (parts.isNotEmpty()) Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { parts.take(5).forEach { Tiny(it) } }
                        if (photo.isNotEmpty()) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { photo.take(3).forEach { Photo(it, Modifier.weight(1f).height(96.dp), 400) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun Tiny(t: String) { Row(Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer).padding(10.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) { Icon(sectionIcon(t), null, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer); Text(t, Modifier.padding(start = 5.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer) } }

/** Thirty days of mood: a dot for each day, higher is better, tap for the day. */
@Composable
private fun MoodWave(w: World, today: Long, ln: LifeNav) {
    val v = remember(w.byDay, today) { (29 downTo 0).map { k -> w.byDay[today - k]?.firstOrNull { it.kind == LifeKind.JOURNAL && it.amount > 0 }?.amount } }
    if (v.count { it != null } < 3) return
    val avg = v.filterNotNull().average()
    LCard { CardHead("Mood, last 30 days", Icons.Outlined.Mood); AreaLine(v, { shortDay(today - 29 + it) }, { LifeLogic.moodWords.getOrNull(Math.round(it).toInt()).orEmpty() }, height = 72.dp, idle = "Mostly ${LifeLogic.moodWords[Math.round(avg).toInt().coerceIn(1, 5)].lowercase()}, over ${v.count { it != null }} days") }
}

// ---------------------------------------------------------------------------------------------------------------- moods

private fun LazyListScope.moods(w: World, ln: LifeNav, year: Int, onYear: (Int) -> Unit) {
    val by = w.items.filter { it.kind == LifeKind.JOURNAL && it.amount > 0 && it.day != null && LifeLogic.date(it.day).year == year }.associate { it.day!! to it.amount.toInt() }
    item(key = "y") { Stepper("$year", { onYear(year - 1) }, { onYear(year + 1) }) }
    item(key = "map") { LCard {
        Row(Modifier.fillMaxWidth()) { Spacer(Modifier.width(24.dp)); (1..12).forEach { m -> Text(java.time.Month.of(m).getDisplayName(TextStyle.NARROW, Locale.getDefault()), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        val today = LifeLogic.today()
        (1..31).forEach { d -> Row(Modifier.fillMaxWidth().height(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (d == 1 || d % 5 == 0) "$d" else "", Modifier.width(24.dp), style = MaterialTheme.typography.labelSmall, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            (1..12).forEach { m -> val date = runCatching { LocalDate.of(year, m, d) }.getOrNull(); val e = date?.toEpochDay(); val mood = by[e] ?: 0; val off = date?.let { w.off[it] } != null
                Box(Modifier.weight(1f).fillMaxHeight().padding(1.dp).clip(RoundedCornerShape(4.dp)).background(when { e == null -> Color.Transparent; mood > 0 -> moodColor(mood); e > today -> MaterialTheme.colorScheme.surfaceContainer; else -> MaterialTheme.colorScheme.surfaceContainerHighest }).let { if (e != null && e <= today) it.clickable(onClickLabel = "$date ${LifeLogic.moodWords[mood]}") { ln.day(e) } else it }, Alignment.Center) { if (off) Box(Modifier.size(5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))) } }
        } }
        FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { (1..5).forEach { m -> Key(LifeLogic.moodWords[m] + " " + by.values.count { it == m }, moodColor(m)) }; if (w.off.keys.any { it.year == year }) Key("Off day", MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)) }
    } }
    if (by.size >= 5) item(key = "what") { Links(w, by) }
    else item(key = "few") { EmptyState(Icons.Outlined.Mood, "Colour in your year", "Tap a face on the front page each day. After a few days this page shows what your good days have in common.") }
}

/** What good and bad days have in common, from numbers alone. */
@Composable
private fun Links(w: World, by: Map<Long, Int>) {
    data class Row1(val name: String, val with: Double, val without: Double, val n: Int)
    val rows = remember(w, by) {
        val all = by.entries; fun cmp(name: String, test: (Long) -> Boolean): Row1? { val (a, b) = all.partition { test(it.key) }; return if (a.size < 3 || b.size < 3) null else Row1(name, a.map { it.value }.average(), b.map { it.value }.average(), a.size) }
        val focus = w.segments.filter { it.type == app.focusproject.data.SegmentType.FOCUS }.groupBy { World.epochDay(it.startedAt) }.mapValues { it.value.sumOf { s -> (s.endedAt ?: s.startedAt) - s.startedAt } }
        (listOf(cmp("Studied over an hour") { (focus[it] ?: 0) > 3_600_000 }, cmp("Off days") { d -> w.off[LocalDate.ofEpochDay(d)] != null }, cmp("Weekends") { LocalDate.ofEpochDay(it).dayOfWeek.value >= 6 }, cmp("Spent on something avoidable") { d -> w.txByDay[d]?.any { it.avoidable || it.wastage } == true }) +
            w.items.filter { it.kind == LifeKind.TRACKER }.map { t -> cmp("Logged ${t.title}") { d -> w.byDay[d]?.any { it.kind == LifeKind.TRACK && it.ref == t.id && it.amount > 0 } == true } } +
            w.people.map { p -> cmp("Days with ${p.title}") { d -> w.byDay[d]?.any { it.kind != LifeKind.PERSON && app.focusproject.life.Mentions.about(p, app.focusproject.life.Mentions.textOf(it), w.people) } == true } }).filterNotNull().filter { Math.abs(it.with - it.without) >= 0.25 }.sortedByDescending { Math.abs(it.with - it.without) }.take(6)
    }
    LCard { CardHead("What your days have in common", Icons.Outlined.Insights)
        if (rows.isEmpty()) Text("No clear pattern yet. Keep colouring in days.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        rows.forEach { r -> val up = r.with > r.without; Line(r.name, "Mood ${"%.1f".format(r.with)} on ${r.n} days, ${"%.1f".format(r.without)} on others", if (up) Icons.Outlined.SentimentSatisfied else Icons.Outlined.SentimentDissatisfied, moodColor(if (up) 5 else 1), trailing = (if (up) "+" else "\u2212") + "%.1f".format(Math.abs(r.with - r.without))) }
        if (rows.isNotEmpty()) Text("These go together; one does not have to cause the other.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------------------------------------------------------------------------------------------------------- people

private fun LazyListScope.people(w: World, ln: LifeNav, q: String, onQ: (String) -> Unit) {
    val today = LocalDate.now(); val all = w.people
    if (all.isEmpty()) { item(key = "none") { EmptyState(Icons.Outlined.People, "The people in your life", "Each person gets a page. Write @Name anywhere, in the journal, an event, a payment or a note, and it shows up there.", "Add a person") { ln.create(LifeKind.PERSON) } }; return }
    val soon = all.mapNotNull { p -> LifeLogic.nextBirthday(p, today)?.let { p to it } }.filter { it.second.first.toEpochDay() <= today.toEpochDay() + 45 }.sortedBy { it.second.first }
    if (soon.isNotEmpty()) item(key = "bd") { LCard(color = Sec.PEOPLE.color().copy(alpha = 0.14f)) { CardHead("Birthdays coming up", Icons.Outlined.Cake, Sec.PEOPLE.color()); Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) { soon.forEach { (p, b) -> val n = b.first.toEpochDay() - today.toEpochDay(); Column(Modifier.width(76.dp).press { ln.person(p.id) }, horizontalAlignment = Alignment.CenterHorizontally) { Ring(1f - n / 45f, size = 68.dp, stroke = 4.dp, color = Sec.PEOPLE.color()) { Avatar(p.title, p.ref, 54.dp) }; Text(p.title.substringBefore(' '), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1); Text(if (n == 0L) "today" else if (n == 1L) "tomorrow" else "$n days", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } } } } }
    if (all.size > 6) item(key = "q") { OutlinedTextField(q, onQ, Modifier.fillMaxWidth().padding(16.dp, 6.dp), singleLine = true, shape = CircleShape, placeholder = { Text("Find a person") }, leadingIcon = { Icon(Icons.Outlined.Search, null) }) }
    all.filter { q.isBlank() || it.title.contains(q, true) }.sortedBy { it.title.lowercase() }.chunked(2).forEach { two -> item(key = two.first().id) { Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { two.forEach { p -> PersonTile(w, p, Modifier.weight(1f)) { ln.person(p.id) } }; if (two.size == 1) Spacer(Modifier.weight(1f)) } } }
}

@Composable
private fun PersonTile(w: World, p: LifeItem, modifier: Modifier, onClick: () -> Unit) {
    val page = remember(w, p) { PersonLinks.of(p, w) }
    Surface(modifier.press { onClick() }, shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) { Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Avatar(p.title, p.ref, 64.dp); Text(p.title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (page.links.isEmpty()) "Nothing yet" else "${page.links.size} moment${if (page.links.size == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(page.lastSeen?.let { d -> (LifeLogic.today() - d).let { n -> if (n == 0L) "today" else if (n == 1L) "yesterday" else "$n days ago" } } ?: "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } }
}

/** One person: who they are, everything they appear in, photos, and money between you. */
@Composable
fun PersonPage(vm: AppViewModel, ln: LifeNav, id: String) {
    val w by vm.app.life.world.collectAsState(); val p = w.people.firstOrNull { it.id == id }; val ctx = LocalContext.current
    var kind by rememberSaveable { mutableStateOf("") }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null && p != null) vm.run { vm.app.life.put(p.copy(ref = Attachments.importImage(ctx, uri))) } }
    if (p == null) { LifePage(Sec.PEOPLE, "Person", ln) { if (w.loaded) item { EmptyState(Icons.Outlined.Person, "This person is not here any more", "They may be in the recycle bin.") } }; return }
    val page = remember(w, p) { PersonLinks.of(p, w) }; val today = LifeLogic.today()
    LifePage(Sec.PEOPLE, "", ln, actions = { IconButton(onClick = { ln.edit(p.id) }) { Icon(Icons.Outlined.Edit, "Edit ${p.title}") } }) {
        item(key = "head") { Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.press(label = "Change photo") { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Avatar(p.title, p.ref, 124.dp); Box(Modifier.align(Alignment.BottomEnd)) { IconBubble(Icons.Outlined.PhotoCamera, MaterialTheme.colorScheme.primary, 36.dp, filled = true) } }
            Text(p.title, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.headlineMedium, fontFamily = Serif, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            LifeLogic.nextBirthday(p)?.let { (d, age) -> val n = d.toEpochDay() - today; Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.Cake, null, Modifier.size(16.dp), tint = Sec.PEOPLE.color()); Text("  " + (if (n == 0L) "Birthday today" else "${shortDay(d.toEpochDay())}, in $n day${if (n == 1L) "" else "s"}") + (age?.let { ", turns $it" } ?: ""), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            Row(Modifier.padding(top = 14.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Write", false, Icons.Outlined.EditNote) { vm.run { val l = vm.app.life; val j = l.journalFor(today) ?: LifeItem(kind = LifeKind.JOURNAL, day = today); if (!j.body.trimEnd().endsWith("@${p.title}")) l.put(j.copy(body = (j.body.trimEnd() + "\n\n@${p.title} ").trimStart())); ln.day(today, "entry") } }
                Pill("Plan", false, Icons.Outlined.Event) { ln.create(LifeKind.EVENT, today, text = "@${p.title} ") }; Pill("Payment", false, Icons.Outlined.Payments) { ln.tx(person = p.title) }; Pill("Debt", false, Icons.Outlined.Handshake) { ln.create(LifeKind.DEBT, text = p.title) }
            }
        } }
        item(key = "stats") { Row(Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("${page.links.size}", "moments", Modifier.weight(1f), Icons.Outlined.AutoStories); Stat(page.lastSeen?.let { d -> (today - d).let { if (it == 0L) "Today" else "$it d" } } ?: "Never", if (page.lastSeen == today) "last seen" else "since last seen", Modifier.weight(1f), Icons.Outlined.Schedule); Stat(LifeLogic.money(page.paid + page.received), "money together", Modifier.weight(1f), Icons.Outlined.Payments, Sec.MONEY.color())
        } }
        if (page.owed > 0 || page.owe > 0) item(key = "debt") { LCard(onClick = { ln.go("life/money?tab=debts") }) { Line(if (page.owed > 0) "Owes you ${LifeLogic.money(page.owed)}" else "You owe ${LifeLogic.money(page.owe)}", if (page.owed > 0 && page.owe > 0) "You also owe ${LifeLogic.money(page.owe)}" else "", Icons.Outlined.Handshake, Sec.MONEY.color()) } }
        if (p.body.isNotBlank()) item(key = "notes") { LCard(onClick = { ln.edit(p.id) }) { CardHead("About ${p.title.substringBefore(' ')}", Icons.Outlined.StickyNote2); MarkdownView(p.body) } }
        if (page.links.isNotEmpty()) item(key = "ai") { val ai = remember { LifeAi(vm.app) }; AiCard("Before you meet", "Remind me about ${p.title.substringBefore(' ')}", vm, p.id, "person:${p.id}") { ai.person(w, p, it) } }
        if (page.photos.isNotEmpty()) item(key = "photos") { Column { Label("Photos", Modifier.padding(start = 24.dp, top = 8.dp)); Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(16.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { page.photos.forEach { (s, d) -> Column(horizontalAlignment = Alignment.CenterHorizontally) { Photo(s, Modifier.size(140.dp)) { openAttachment(ctx, s, p.title, true) }; Text(shortDay(d), Modifier.clickable { ln.day(d) }.padding(4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } } } } }
        val kinds = page.links.map { it.kind }.distinct()
        if (kinds.size > 1) item(key = "k") { Pills(listOf("" to "Everything") + kinds.map { it to when (it) { "money" -> "Payments"; "note" -> "Notes"; "study" -> "Study"; LifeKind.JOURNAL -> "Journal"; LifeKind.EVENT -> "Events"; else -> LifeKind.label(it) } }, kind, Modifier.padding(vertical = 8.dp)) { kind = it } }
        if (page.links.isEmpty()) item(key = "none") { EmptyState(Icons.Outlined.AlternateEmail, "Mention @${p.title}", "In the journal, an event, a payment, a note: every mention lands on this page.") }
        page.links.filter { kind.isBlank() || it.kind == kind }.groupBy { it.day }.forEach { (d, l) -> item(key = "d$d") { LCard { Text(LifeLogic.dayLabel(d), Modifier.clickable { ln.day(d) }.padding(bottom = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            l.forEach { k -> val t = k.tx; if (t != null) TxRow(t, w) { ln.tx(t.id) } else Line(k.title, plain(k.text).take(260), kindIcon(k.kind), kindColor(k.kind)) { val i = k.item; when { k.route != null -> ln.openMain(k.route); i == null -> {}; i.kind == LifeKind.JOURNAL -> ln.go("life/day/$d?tab=entry&entry=${i.id}"); i.kind == LifeKind.WARLOG || i.kind == LifeKind.SLIP -> ln.go("life/war/${i.ref}"); i.kind == LifeKind.TRACK -> ln.go("life/tracker/${i.ref}"); else -> ln.edit(i.id) } } } } } }
    }
}

// ---------------------------------------------------------------------------------------------------------------- quotes, books

private fun LazyListScope.quotes(w: World, ln: LifeNav, q: String, onQ: (String) -> Unit) {
    val all = w.items.filter { it.kind == LifeKind.QUOTE }.sortedByDescending { it.createdAt }
    if (all.isEmpty()) { item(key = "none") { EmptyState(Icons.Outlined.FormatQuote, "Keep the good lines", "A quote can come from a book or a person. One appears on the front page each day, and there is a widget for your home screen.", "Add a quote") { ln.create(LifeKind.QUOTE) } }; return }
    if (all.size > 5) item(key = "q") { OutlinedTextField(q, onQ, Modifier.fillMaxWidth().padding(16.dp, 6.dp), singleLine = true, shape = CircleShape, placeholder = { Text("Search quotes") }, leadingIcon = { Icon(Icons.Outlined.Search, null) }) }
    items(all.filter { x -> q.isBlank() || x.body.contains(q, true) || x.title.contains(q, true) }, key = { it.id }) { x -> val b = w.items.firstOrNull { it.id == x.ref }
        LCard(onClick = { ln.edit(x.id) }) { Text(x.body, fontFamily = Serif, fontStyle = FontStyle.Italic, fontSize = 18.sp, lineHeight = 26.sp); val by = listOf(x.title, b?.title.orEmpty()).filter { it.isNotBlank() }.distinct().joinToString(", "); if (by.isNotBlank()) Text(by, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
}

private fun LazyListScope.books(vm: AppViewModel, w: World, ln: LifeNav) {
    val all = w.items.filter { it.kind == LifeKind.BOOK }
    if (all.isEmpty()) { item(key = "none") { EmptyState(Icons.AutoMirrored.Outlined.MenuBook, "Your shelf", "What you want to read, are reading and have read, with your quotes and notes on each.", "Add a book") { ln.create(LifeKind.BOOK, tag = "READING") } }; return }
    val y = LocalDate.now().year; val done = all.count { it.tag == "DONE" && LifeLogic.date(World.epochDay(it.at ?: it.updatedAt)).year == y }
    if (done > 0) item(key = "n") { Text("$done book${if (done == 1) "" else "s"} finished this year", Modifier.padding(24.dp, 6.dp), style = MaterialTheme.typography.titleMedium) }
    listOf("READING" to "Reading now", "TO_READ" to "To read", "DONE" to "Finished").forEach { (st, label) -> val l = all.filter { it.tag == st }; if (l.isNotEmpty()) item(key = st) { Column {
        Label("$label  ${l.size}", Modifier.padding(start = 24.dp, top = 12.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(16.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) { l.sortedByDescending { it.updatedAt }.forEach { b -> Column(Modifier.width(116.dp).press { ln.edit(b.id) }) { Cover(b); Text(b.title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis); val n = w.items.count { it.kind == LifeKind.QUOTE && it.ref == b.id }; val s = listOfNotNull(if (b.amount > 0) "${b.amount.toInt()} of 5" else null, if (n > 0) "$n quote${if (n == 1) "" else "s"}" else null).joinToString(", "); if (s.isNotBlank()) Text(s, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (st != "DONE") TextButton(onClick = { vm.run { vm.app.life.put(b.copy(tag = if (st == "READING") "DONE" else "READING", at = if (st == "READING") System.currentTimeMillis() else b.at)) } }, contentPadding = PaddingValues(0.dp)) { Text(if (st == "READING") "Mark finished" else "Start reading") } } } }
    } } }
}

/** A plain cover, coloured from the title. */
@Composable
private fun Cover(b: LifeItem) {
    val c = seriesColors().let { it[Math.floorMod(b.title.hashCode(), it.size)] }
    Box(Modifier.fillMaxWidth().height(166.dp).clip(RoundedCornerShape(6.dp, 14.dp, 14.dp, 6.dp)).background(Brush.horizontalGradient(0f to c.copy(alpha = 0.7f), 0.07f to c.copy(alpha = 0.7f), 0.08f to c, 1f to c)).padding(18.dp, 14.dp, 10.dp, 12.dp)) {
        Text(b.title, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = if (b.title.split(' ').any { it.length > 9 }) 12.sp else 15.sp, lineHeight = 18.sp, letterSpacing = 0.sp, color = onColor(c), maxLines = 5, overflow = TextOverflow.Ellipsis); Text(b.extra, Modifier.align(Alignment.BottomStart), style = MaterialTheme.typography.labelSmall, color = onColor(c), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

// ---------------------------------------------------------------------------------------------------------------- lists, saved finds

private fun listNames(w: World) = (w.items.filter { it.kind == LifeKind.LISTNAME }.map { it.title } + w.items.filter { it.kind == LifeKind.LISTITEM }.map { it.tag }).distinct().filter { it.isNotBlank() }

private fun LazyListScope.lists(vm: AppViewModel, w: World, current: String, onPick: (String) -> Unit, onNew: () -> Unit, onDrop: (String) -> Unit) {
    val names = listNames(w); val sel = current.takeIf { it in names } ?: names.firstOrNull()
    if (sel == null) { item(key = "none") { EmptyState(Icons.Outlined.Checklist, "Lists for anything", "Groceries, films, gifts. Add several at once: milk, eggs and bread.", "Make a list", onNew) }; return }
    val its = w.items.filter { it.kind == LifeKind.LISTITEM && it.tag == sel }.sortedWith(compareBy({ it.flag }, { it.createdAt }))
    item(key = "names") { Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { names.forEach { n -> val open = w.items.count { it.kind == LifeKind.LISTITEM && it.tag == n && !it.flag }; Pill(if (open > 0) "$n  $open" else n, n == sel) { onPick(n) } } } }
    item(key = "add$sel") { var add by remember(sel) { mutableStateOf("") }
        fun go() { val t = add; add = ""; vm.run { t.split(Regex(",|\\band\\b|\\n")).map { it.trim() }.filter { it.isNotEmpty() }.forEach { vm.app.life.put(LifeItem(kind = LifeKind.LISTITEM, tag = sel, title = it)) } } }
        Row(Modifier.padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { OutlinedTextField(add, { add = it }, Modifier.weight(1f), singleLine = true, shape = CircleShape, placeholder = { Text("Add to $sel") }, keyboardActions = androidx.compose.foundation.text.KeyboardActions(onAny = { if (add.isNotBlank()) go() })); Spacer(Modifier.width(8.dp)); FilledIconButton(enabled = add.isNotBlank(), onClick = { go() }) { Icon(Icons.Outlined.Add, "Add item") } } }
    item(key = "list$sel") { LCard {
        if (its.isEmpty()) Text("Nothing on this list yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        its.forEach { i -> androidx.compose.runtime.key(i.id) { Line(i.title, strike = i.flag, lead = { Checkbox(i.flag, { vm.run { vm.app.life.put(i.copy(flag = !i.flag)) } }) }, end = { DeleteIcon("this item", "Remove ${i.title}", detail = i.title, icon = Icons.Outlined.Close) { vm.run { vm.app.life.delete(i.id) } } }) { vm.run { vm.app.life.put(i.copy(flag = !i.flag)) } } } }
        Row { if (its.any { it.flag }) TextButton(onClick = { vm.run { its.filter { it.flag }.forEach { vm.app.life.put(it.copy(flag = false)) } } }) { Text("Untick all") }; Spacer(Modifier.weight(1f)); if (its.any { it.flag }) ClearDone(vm, its.filter { it.flag }); DeleteIcon("the list $sel", "Delete list $sel", "${its.size} item${if (its.size == 1) "" else "s"}") { vm.run { its.forEach { vm.app.life.delete(it.id) }; w.items.filter { it.kind == LifeKind.LISTNAME && it.title == sel }.forEach { vm.app.life.delete(it.id) }; onPick("") } } }
    } }
}

@Composable
private fun ClearDone(vm: AppViewModel, done: List<LifeItem>) {
    var ask by remember { mutableStateOf(false) }
    TextButton(onClick = { ask = true }) { Text("Clear ticked") }
    if (ask) ConfirmDelete("${done.size} ticked item${if (done.size == 1) "" else "s"}", done.joinToString { it.title }.take(120), onDismiss = { ask = false }) { vm.run { done.forEach { vm.app.life.delete(it.id) } } }
}

private fun LazyListScope.saved(w: World, ln: LifeNav, cat: String, onCat: (String) -> Unit) {
    val all = w.items.filter { it.kind == LifeKind.FIND }.sortedByDescending { it.createdAt }
    if (all.isEmpty()) { item(key = "none") { EmptyState(Icons.Outlined.BookmarkBorder, "Things you found", "Articles, videos, places, ideas. Share a link to Focus from any app, or add it here.", "Save something") { ln.create(LifeKind.FIND) } }; return }
    val cats = all.map { it.tag }.filter { it.isNotBlank() }.distinct()
    if (cats.isNotEmpty()) item(key = "c") { Pills(listOf("" to "All") + cats.map { it to it }, cat, Modifier.padding(vertical = 4.dp)) { onCat(it) } }
    items(all.filter { cat.isBlank() || it.tag == cat }, key = { it.id }) { f -> val ctx = LocalContext.current
        LCard(onClick = { ln.edit(f.id) }) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(f.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); val host = runCatching { android.net.Uri.parse(if ("://" in f.url) f.url else "https://${f.url}").host?.removePrefix("www.") }.getOrNull().orEmpty(); val s = listOf(f.tag, if (f.url.isBlank()) "" else host, shortDay(World.epochDay(f.createdAt))).filter { it.isNotBlank() }.joinToString("  \u00b7  "); Text(s, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }; if (f.url.isNotBlank()) IconButton(onClick = { openUrl(ctx, f.url) }) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Open link") } }
            if (f.body.isNotBlank()) MentionText(f.body, Modifier.padding(top = 6.dp), maxLines = 4) } }
}
