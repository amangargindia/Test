package app.focusproject.ui.life

import app.focusproject.ui.LocalDay
import app.focusproject.ui.FollowToday
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.life.LifeDay
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifePeople
import app.focusproject.life.LifeSections
import app.focusproject.life.LifeText
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.OffColor
import app.focusproject.ui.Sheet
import app.focusproject.ui.appear
import app.focusproject.ui.calendar.DayLook
import app.focusproject.ui.calendar.DayMark
import app.focusproject.ui.calendar.MonthCalendar
import app.focusproject.ui.rememberOffDays
import java.time.LocalDate
import java.time.YearMonth

/** The parts of the journal that have a page of their own. All of them are in sight on the journal's first page. */
internal enum class Shelf(val tab: String, val label: String, val icon: ImageVector, val tint: Color, val kind: String) {
    PEOPLE("People", "People", Icons.Outlined.People, Color(0xFF1E88E5), LifeKind.PERSON), PHOTOS("Photos", "Photos", Icons.Outlined.PhotoLibrary, Color(0xFFD81B60), LifeKind.PHOTO), BOOKS("Books", "Books", Icons.Outlined.MenuBook, Color(0xFF8D6E63), LifeKind.BOOK),
    QUOTES("Quotes", "Quotes", Icons.Outlined.FormatQuote, Color(0xFF7E57C2), LifeKind.QUOTE), LISTS("Lists", "Lists", Icons.Outlined.Checklist, Color(0xFF00897B), LifeKind.LISTNAME), SAVED("Collections", "Saved", Icons.Outlined.Bookmark, Color(0xFFEF6C00), LifeKind.FIND),
}

/** The journal, or the part of it that [startTab] names. */
@Composable
fun JournalScreen(vm: AppViewModel, nav: NavHostController, startTab: String = "", startAdd: Boolean = false, query: String = "") = when (Shelf.entries.firstOrNull { it.tab.equals(startTab, true) || it.label.equals(startTab, true) }) {
    Shelf.PEOPLE -> PeoplePage(vm, nav, startAdd)
    Shelf.PHOTOS -> PhotosPage(vm, nav, startAdd)
    Shelf.BOOKS -> BooksPage(vm, nav, startAdd)
    Shelf.QUOTES -> QuotesPage(vm, nav, startAdd)
    Shelf.LISTS -> ListsPage(vm, nav, query, startAdd)
    Shelf.SAVED -> SavedPage(vm, nav, startAdd)
    null -> JournalHome(vm, nav, startAdd, query)
}

@Composable
private fun JournalHome(vm: AppViewModel, nav: NavHostController, startAdd: Boolean, query: String) {
    val items by vm.app.life.items.collectAsState(); val off = rememberOffDays(vm.app.prefs)
    var added by rememberSaveable { mutableStateOf(!startAdd) }; LaunchedEffect(Unit) { if (!added) { added = true; nav.navigate("life/entry/${LifeLogic.today()}") } }
    var at by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }; val month = YearMonth.parse(at)
    FollowToday(month, { YearMonth.from(it) }) { at = it.toString() }
    var searching by rememberSaveable { mutableStateOf(query.isNotBlank()) }; var year by remember { mutableStateOf(false) }
    val all = remember(items) { items.filter { it.kind == LifeKind.JOURNAL && it.day != null }.sortedByDescending { it.day } }; val byDay = remember(all) { all.associateBy { it.day!! } }
    val here = remember(all, month) { val days = month.atDay(1).toEpochDay()..month.atEndOfMonth().toEpochDay(); all.filter { it.day!! in days } }
    val people = remember(items) { LifePeople.people(items) }
    val photos = remember(items) { items.filter { it.kind == LifeKind.PHOTO && it.day != null }.groupBy { it.day!! } }
    val open: (Long, String) -> Unit = { d, s -> nav.navigate("life/entry/$d" + if (s.isNotBlank()) "?tab=${Uri.encode(s)}" else "") }
    // Every word ever written is counted for this, so not on the thread that draws.
    val sums by produceState<Pair<Int, Int>?>(null, items, LocalDay.current) { value = withContext(Dispatchers.Default) { LifeDay.writingStreak(items) to all.sumOf { LifeDay.words(LifeText.plain(it.body)) } } }

    LifeScaffold("Journal", nav, settings = LifeArea.JOURNAL, actions = { IconButton(onClick = { searching = !searching }) { Icon(if (searching) Icons.Outlined.SearchOff else Icons.Outlined.Search, if (searching) "Close the search" else "Search the journal") } }, fab = {
        // Side by side, so they cover no more of the page than one button does.
        Row(verticalAlignment = Alignment.CenterVertically) {
            SmallFloatingActionButton(onClick = { nav.navigate("life/entry/${LifeLogic.today()}?voice=1") }) { Icon(Icons.Outlined.Mic, "Speak today's entry") }
            Spacer(Modifier.width(10.dp)); FloatingActionButton(onClick = { nav.navigate("life/entry/${LifeLogic.today()}") }, containerColor = LifeArea.JOURNAL.color, contentColor = Color.White) { Icon(Icons.Outlined.Edit, "Write today's entry") }
        }
    }) { pad ->
        if (searching) Column(Modifier.padding(pad)) { JournalSearch(all, people, photos, nav, query, open) }
        else LazyColumn(Modifier.padding(pad)) {
            item(key = "calendar") {
                Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).appear(), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) { Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
                    MonthCalendar(month, { at = it.toString() }, look = DayLook.SQUARE, actions = { IconButton(onClick = { year = true }) { Icon(Icons.Outlined.GridOn, "The year in moods") } }, mark = { d -> dayMark(byDay[d.toEpochDay()], photos[d.toEpochDay()], off[d]) }) { open(it.toEpochDay(), "") }
                    if (here.any { it.amount > 0 }) MoodScale(Modifier.padding(start = 12.dp, top = 6.dp), "Written, no mood" to LifeArea.JOURNAL.color.copy(alpha = 0.22f))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Stat(sums?.let { "${it.first}" } ?: "\u2013", if (sums?.first == 1) "day in a row" else "days in a row"); Stat("${all.size}", if (all.size == 1) "entry" else "entries"); Stat(sums?.let { short(it.second) } ?: "\u2013", "words")
                        val today = LifeLogic.today(); Stat(all.filter { it.amount > 0 && it.day!! > today - 30 }.takeIf { it.isNotEmpty() }?.let { "%.1f".format(it.map { e -> e.amount }.average()) } ?: "\u2013", "mood, 30 days")
                    }
                } }
            }
            item(key = "shelves") {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Shelf.entries.chunked(3).forEachIndexed { r, row -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEachIndexed { i, s ->
                    val n = remember(items) { if (s == Shelf.LISTS) listNames(items).size else items.count { it.kind == s.kind } }
                    Column(Modifier.weight(1f).appear(1 + r * 3 + i).clip(RoundedCornerShape(20.dp)).background(s.tint.copy(alpha = 0.13f)).clickable { nav.navigate("life/journal?tab=${s.tab}") }.padding(14.dp)) {
                        Icon(s.icon, null, tint = s.tint); Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) { Text(s.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1); Text(if (n > 0) "$n" else "", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                } } } }
            }
            item(key = "month") { Text(if (here.isEmpty()) "Nothing written in this month" else "${here.size} entr${if (here.size == 1) "y" else "ies"} in this month", Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (all.isEmpty()) item(key = "hint") { Hint("Tap the pencil to write, or the microphone to speak. @ links a person, a task or a project, #tag groups entries, and a line starting with # splits the day into parts.") }
            items(here, key = { it.id }) { e -> EntryCard(e, photos[e.day], people, "", { open(e.day!!, "") }, { nav.navigate("life/person/${it.id}") }) { nav.navigate("life/journal?tab=Entries&q=%23$it") } }
            item(key = "end") { Gap(150) }
        }
    }
    if (year) YearSheet(all, month.year, { year = false }) { year = false; open(it, "") }
}

private fun short(n: Int) = if (n >= 100_000) "${n / 1000}k" else if (n >= 1000) "%.1fk".format(n / 1000.0) else "$n"

/** A day of the journal in the calendar: its first photo, or its mood as a shade; a dot for a day that has words. */
private fun dayMark(e: LifeItem?, photos: List<LifeItem>?, off: String?): DayMark {
    val m = e?.amount?.toInt()?.coerceIn(0, 5) ?: 0; val written = e != null && e.body.isNotBlank()
    return DayMark(fill = if (m > 0) moodSteps[m - 1] else if (written) LifeArea.JOURNAL.color.copy(alpha = 0.22f) else null, dots = if (written) listOf(LifeArea.JOURNAL.color) else emptyList(), ring = if (off != null) OffColor else null, image = photos?.lastOrNull()?.url,
        said = listOfNotNull(if (written) "written" else null, if (m > 0) "mood ${LifeLogic.moodWords[m]}" else null, photos?.let { "${it.size} photos" }, off?.let { "day off, $it" }).joinToString())
}

/** A year at a glance, one square a day. */
@Composable
private fun YearSheet(all: List<LifeItem>, start: Int, onDismiss: () -> Unit, onDay: (Long) -> Unit) = Sheet(onDismiss) {
    var y by remember { mutableIntStateOf(start) }; val here = all.filter { LifeLogic.date(it.day!!).year == y }
    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp).verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) { Text("$y in moods", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge); IconButton(onClick = { y-- }) { Icon(Icons.Outlined.ChevronLeft, "Previous year") }; IconButton(onClick = { y++ }, enabled = y < LocalDate.now().year) { Icon(Icons.Outlined.ChevronRight, "Next year") } }
        val rated = here.filter { it.amount > 0 }
        Text(if (here.isEmpty()) "Nothing written in this year." else "${here.size} days written" + (if (rated.isEmpty()) "" else ", ${LifeLogic.moodWords[Math.round(rated.map { it.amount }.average()).toInt().coerceIn(1, 5)].lowercase()} on average"), Modifier.padding(bottom = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        YearInPixels(here, y, onDay)
    }
}

/** An entry in a list: its date and mood on the left, how it begins, and its first photos. */
@Composable
internal fun EntryCard(e: LifeItem, photos: List<LifeItem>?, people: List<LifeItem>, section: String, onOpen: () -> Unit, onPerson: (LifeItem) -> Unit, onTag: (String) -> Unit) {
    val d = LifeLogic.date(e.day ?: 0); val secs = remember(e.body) { LifeSections.of(e.body) }
    val shown = remember(e.body, section) { LifeText.plain(secs.firstOrNull { it.title.equals(section, true) && section.isNotBlank() }?.let { LifeSections.text(e.body, it) } ?: e.body).replace(Regex("(?m)^#+[ \\t]+"), "").replace(Regex("\n{2,}"), "\n").trim() }
    Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onOpen), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) { Row(Modifier.padding(14.dp)) {
        Column(Modifier.width(46.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("${d.dayOfMonth}", style = MaterialTheme.typography.headlineSmall, color = LifeArea.JOURNAL.ink)
            if (e.amount > 0) e.amount.toInt().coerceIn(0, 5).let { m -> Icon(moodIcons[m], LifeLogic.moodWords[m], Modifier.padding(top = 4.dp).size(22.dp), tint = LifeArea.JOURNAL.color) }
            if (e.flag) Icon(Icons.Outlined.Star, "Favourite", Modifier.padding(top = 2.dp).size(20.dp), tint = Color(0xFFF4A100))
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            if (e.title.isNotBlank()) Text(e.title, style = MaterialTheme.typography.titleMedium)
            if (shown.isNotBlank()) MentionText(shown, people, maxLines = 5, onPerson = onPerson, onTag = onTag) else Text("Only a mood", color = MaterialTheme.colorScheme.onSurfaceVariant)
            secs.filter { it.title.isNotBlank() }.takeIf { it.isNotEmpty() }?.let { l -> Text(l.joinToString("  ·  ") { it.title }, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            if (!photos.isNullOrEmpty()) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                photos.take(3).forEachIndexed { i, p -> Box(Modifier.weight(1f).height(84.dp)) { Thumb(p.url, LifeText.plain(p.title), Modifier.fillMaxSize(), 320, onOpen); if (i == 2 && photos.size > 3) Text("+${photos.size - 3}", Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(horizontal = 8.dp, vertical = 2.dp), color = Color.White, style = MaterialTheme.typography.labelMedium) } }
                repeat(3 - photos.size.coerceAtMost(3)) { Spacer(Modifier.weight(1f)) }
            }
        }
    } }
}

/** Finds entries by their words, a section, a tag, a mood, or being a favourite. */
@Composable
private fun JournalSearch(all: List<LifeItem>, people: List<LifeItem>, photos: Map<Long, List<LifeItem>>, nav: NavHostController, query: String, open: (Long, String) -> Unit) {
    var q by rememberSaveable { mutableStateOf(query.takeIf { !it.startsWith("#") }.orEmpty()) }; var tag by rememberSaveable { mutableStateOf(query.takeIf { it.startsWith("#") }?.drop(1).orEmpty()) }
    var section by rememberSaveable { mutableStateOf("") }; var mood by rememberSaveable { mutableIntStateOf(0) }; var stars by rememberSaveable { mutableStateOf(false) }; var pick by remember { mutableStateOf("") }
    val tags = remember(all) { all.flatMap { LifeDay.tags(it.body) }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value } }; val sections = remember(all) { usedSections(all) }
    val found = remember(all, q, tag, section, mood, stars) { all.filter { e -> (q.isBlank() || q.trim().split(' ').all { w -> e.body.contains(w, true) || e.title.contains(w, true) }) && (tag.isBlank() || tag in LifeDay.tags(e.body)) && (!stars || e.flag) && (mood == 0 || e.amount.toInt() == mood) && (section.isBlank() || LifeSections.of(e.body).any { it.title.equals(section, true) }) } }
    OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(16.dp, 4.dp), singleLine = true, placeholder = { Text("Words in your entries") }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, shape = CircleShape)
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (sections.isNotEmpty()) Narrow(section.ifBlank { "Section" }, section.isNotBlank(), { section = "" }) { pick = "section" }
        if (tags.isNotEmpty()) Narrow(if (tag.isBlank()) "Tag" else "#$tag", tag.isNotBlank(), { tag = "" }) { pick = "tag" }
        Narrow(if (mood == 0) "Mood" else LifeLogic.moodWords[mood], mood > 0, { mood = 0 }) { pick = "mood" }
        FilterChip(stars, { stars = !stars }, label = { Text("Favourites") }, leadingIcon = { Icon(if (stars) Icons.Outlined.Star else Icons.Outlined.StarBorder, null, Modifier.size(18.dp)) })
    }
    Text("${found.size} of ${all.size}", Modifier.padding(horizontal = 20.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    LazyColumn {
        if (found.isEmpty()) item { Hint(if (all.isEmpty()) "No entries yet." else "No entry matches. For a question about your life, ask it from the home page.") }
        items(found, key = { it.id }) { e -> EntryCard(e, photos[e.day], people, section, { open(e.day!!, section) }, { nav.navigate("life/person/${it.id}") }) { tag = it } }
        item { Gap(150) }
    }
    when (pick) {
        "section" -> ChoiceSheet("Entries with a section", sections.map { Choice(it, it) }, section, { pick = "" }) { section = it }
        "tag" -> ChoiceSheet("Entries with a tag", tags.map { Choice(it.key, "#" + it.key, "${it.value} entr${if (it.value == 1) "y" else "ies"}") }, tag, { pick = "" }) { tag = it }
        "mood" -> ChoiceSheet("Days that felt", (5 downTo 1).map { Choice("$it", LifeLogic.moodWords[it], icon = moodIcons[it], tint = LifeArea.JOURNAL.color) }, "$mood", { pick = "" }) { mood = it.toInt() }
    }
}

/** One thing a list is narrowed down by: tap to choose it, tap the cross to take it off. */
@Composable
internal fun Narrow(label: String, on: Boolean, onClear: () -> Unit, onPick: () -> Unit) = FilterChip(on, if (on) onClear else onPick, label = { Text(label, maxLines = 1) }, trailingIcon = { Icon(if (on) Icons.Outlined.Close else Icons.Outlined.ArrowDropDown, if (on) "Take it off" else null, Modifier.size(18.dp)) })
