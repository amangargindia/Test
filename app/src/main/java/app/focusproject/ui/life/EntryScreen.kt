package app.focusproject.ui.life

import app.focusproject.data.newId
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.OffDays
import app.focusproject.life.*
import app.focusproject.notes.*
import app.focusproject.ui.*
import app.focusproject.ui.calendar.DayMark
import app.focusproject.ui.calendar.DayPicker
import app.focusproject.ui.calendar.WeekStrip
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

private val templates = listOf("Gratitude" to "# Gratitude\n- ", "Highlights" to "# Highlights\n- ", "Lesson" to "# Lesson\n", "Tomorrow" to "# Tomorrow\n- ",
    "Daily review" to "# Review\nWent well: \nWent badly: \nChange: ", "Work, home, self" to "# Job\n\n\n# Home\n\n\n# Me\n", "Dream" to "# Dream\n", "Argument with myself" to "# Decision\nFor: \nAgainst: \nWhat I would tell a friend: ")

/** A day's journal entry, full screen. Saves by itself. [startTab]: "overview", "all" or a section's name. */
@Composable
fun EntryScreen(vm: AppViewModel, nav: NavHostController, startDay: Long, startTab: String, startVoice: Boolean) {
    var day by rememberSaveable { mutableLongStateOf(startDay) }
    var tab by rememberSaveable { mutableStateOf(startTab.ifBlank { "all" }) }
    var voice by rememberSaveable { mutableStateOf(startVoice) }
    var from by remember { mutableIntStateOf(0) }
    key(day) { Entry(vm, nav, day, from, tab, { tab = it }, voice, { voice = false }) { from = it.compareTo(day); day = it; if (tab.startsWith("s:")) tab = "all" } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Entry(vm: AppViewModel, nav: NavHostController, day: Long, from: Int, tab: String, onTab: (String) -> Unit, voice: Boolean, voiceDone: () -> Unit, onDay: (Long) -> Unit) {
    val app = vm.app; val life = app.life; val prefs = app.prefs; val context = LocalContext.current; val focus = LocalFocusManager.current
    val items by life.items.collectAsState()
    val tx by life.tx.collectAsState()
    val off = rememberOffDays(prefs); val offHere = off[LifeLogic.date(day)]
    val item = remember(items, day) { items.firstOrNull { it.kind == LifeKind.JOURNAL && it.day == day } }
    val people = remember(items) { LifePeople.people(items) }
    val facts by produceState<DayFacts?>(null, items, tx, day, off) { value = try { LifeFacts.load(app, day, day, items, tx).first() } catch (e: CancellationException) { throw e } catch (_: Throwable) { value } }

    val paper = rememberPaper(vm, remember { PaperHome(journalAudio(day), day, null, LifeArea.JOURNAL.color, HINT, "It stays with the day", { "Journal, " + LifeLogic.dayLabel(day) }, { prefs.lifeKeepAudio }) { t, base -> life.saveEntryText(day, t, base) } }, item?.body, tab)
    val body = paper.body; val sounds = rememberSounds()
    val sections by remember { derivedStateOf { LifeSections.of(paper.body) } }
    LaunchedEffect(tab, sections.size) { val i = tab.removePrefix("s:").toIntOrNull().takeIf { tab.startsWith("s:") }
        if (tab != "overview" && tab != "all" && (i == null || i >= sections.size)) sections.indexOfFirst { it.title.equals(tab, true) }.let { onTab(if (it >= 0) "s:$it" else "all") } }

    var menu by remember { mutableStateOf(false) }; var templateMenu by remember { mutableStateOf(false) }
    var choose by remember { mutableStateOf(false) }; var newSection by remember { mutableStateOf(false) }; var delete by remember { mutableStateOf(false) }
    var pickDay by remember { mutableStateOf(false) }; var move by remember { mutableStateOf(false) }; var markOff by remember { mutableStateOf(false) }; var feel by remember { mutableStateOf(false) }
    var reflection by remember { mutableStateOf<LifeAi.Reflection?>(null) }
    val job = rememberAiJob(vm)

    // A photo of the day, or one of a note that stands in this entry too.
    val placed by remember { derivedStateOf { LifeText.pictures(paper.body).toSet() } }
    val photos = remember(items, day, placed) { items.filter { it.kind == LifeKind.PHOTO && (it.day == day && it.ref == null || it.url in placed) } }

    val title = LifeLogic.dayLabel(day)
    LifeScaffold(title, nav, onTitle = { pickDay = true }, actions = {
        if (tab != "overview") IconButton(onClick = { paper.reading = !paper.reading; if (paper.reading) focus.clearFocus() }) { Icon(if (paper.reading) Icons.Outlined.Edit else Icons.Outlined.MenuBook, if (paper.reading) "Write" else "Read") }
        Box { IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Entry menu") }
            DropdownMenu(menu, { menu = false }) {
                @Composable fun entry(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, go: () -> Unit) = DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(icon, null) }, onClick = { menu = false; go() })
                entry(if (item?.flag == true) "Remove from favourites" else "Add to favourites", if (item?.flag == true) Icons.Outlined.Star else Icons.Outlined.StarBorder) { vm.run { life.editEntry(day) { it.copy(flag = !it.flag) } } }
                if (item != null || photos.isNotEmpty()) entry("Move to another date", Icons.Outlined.EditCalendar) { move = true }
                entry(if (offHere == null) "Mark as day off" else "Day off: $offHere", Icons.Outlined.BeachAccess) { markOff = true }
                entry("Report of this day", Icons.Outlined.Assessment) { nav.navigate("life/report?day=$day&kind=DAY") }
                if (body.isNotBlank()) entry("Share the text", Icons.Outlined.Share) { runCatching { context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, "$title\n\n" + LifeText.plain(body)), null)) } }
                if (body.isNotBlank()) entry(if (tab.startsWith("s:")) "Keep this section as a note" else "Keep as a note", LifeArea.NOTES.icon) { vm.run { paper.save(); nav.navigate("life/note/" + keepAsNote(vm, day, title, paper.doc.text(), tab.removePrefix("s:").toIntOrNull()?.let { sections.getOrNull(it)?.title }.orEmpty())) } }
                entry("Journal settings", Icons.Outlined.Settings) { nav.navigate("life/settings?area=JOURNAL") }
                if (item != null) DropdownMenuItem(text = { Text("Delete entry", color = MaterialTheme.colorScheme.error) }, leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) }, onClick = { menu = false; delete = true })
            }
        }
    }) { pad ->
        val typing = WindowInsets.isImeVisible; val ms = (LocalMotion.current * 480).toInt()
        // Another day slides in from the side it lies on.
        val slide = remember { Animatable(if (ms == 0) 0f else from.toFloat()) }; LaunchedEffect(Unit) { slide.animateTo(0f, tween(ms, easing = FastOutSlowInEasing)) }
        Column(Modifier.padding(top = pad.calculateTopPadding()).fillMaxSize().navigationBarsPadding().imePadding()) {
            AnimatedVisibility(!typing, enter = expandVertically(tween(ms)) + fadeIn(tween(ms)), exit = shrinkVertically(tween(ms)) + fadeOut(tween(ms / 2))) {
                Column {
                    val written = remember(items) { items.filter { it.kind == LifeKind.JOURNAL && it.day != null }.associateBy { it.day!! } }; val ink = LifeArea.JOURNAL.color
                    WeekStrip(LifeLogic.date(day), mark = { d -> val e = written[d.toEpochDay()]; DayMark(dots = if (e != null) listOf(ink) else emptyList(), ring = if (off[d] != null) OffColor else null, said = listOfNotNull(e?.let { "written" }, off[d]?.let { "day off, $it" }).joinToString()) }) { onDay(it.toEpochDay()) }
                    Segments(listOf("Write", "Overview"), if (tab == "overview") 1 else 0, tint = LifeArea.JOURNAL.color) { onTab(if (it == 1) "overview" else "all") }
                }
            }
            Box(Modifier.weight(1f).graphicsLayer { translationX = slide.value * 60.dp.toPx(); alpha = 1f - kotlin.math.abs(slide.value) * 0.8f }) {
                if (tab == "overview") DayOverview(vm, nav, facts, items, day, { markOff = true }, { l, i -> paper.show = l to i }) { onTab("all") }
                else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val at = tab.removePrefix("s:").toIntOrNull()?.let { sections.getOrNull(it) }
                        if (sections.any { it.title.isNotBlank() }) Row(Modifier.clip(RoundedCornerShape(12.dp)).clickable { choose = true }.padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(at?.let { it.title.ifBlank { "Start" } } ?: "Whole entry", style = MaterialTheme.typography.titleSmall, color = LifeArea.JOURNAL.ink, maxLines = 1, overflow = TextOverflow.Ellipsis); Icon(Icons.Outlined.ArrowDropDown, "Choose a section", tint = LifeArea.JOURNAL.ink)
                        }
                        Spacer(Modifier.weight(1f)); Words { paper.body }
                        if (prefs.journalMood) { val m = item?.amount?.toInt()?.coerceIn(0, 5) ?: 0; IconButton(onClick = { feel = !feel }) { Icon(moodIcons[m], if (m > 0) "Mood: ${LifeLogic.moodWords[m]}" else "How was the day?", tint = if (m > 0) LifeArea.JOURNAL.color else MaterialTheme.colorScheme.onSurfaceVariant) } }
                    }
                    AnimatedVisibility(feel) { Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp), contentAlignment = Alignment.CenterEnd) { MoodRow(item?.amount?.toInt() ?: 0) { m -> feel = false; vm.run { life.editEntry(day) { it.copy(amount = m.toDouble()) } } } } }
                    if (prefs.journalFacts && !typing) facts?.let { f -> dayLine(f.copy(off = offHere), cash(f.life.spent)).takeIf { it.isNotBlank() }?.let { Text(it, Modifier.fillMaxWidth().clickable { onTab("overview") }.padding(horizontal = 20.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium, color = LifeArea.JOURNAL.ink) } }

                    PaperBody(paper, nav, people, photos, sounds, "entry", "Also from this day".takeIf { tab == "all" }) { nav.navigate("life/journal?tab=Entries&q=%23$it") }
                    PaperRest(paper)
                }
            }
            if (tab != "overview") {
                PaperTools(paper, people, items, voice, job.busy, { voiceDone() }, tools = {
                        IconButton(onClick = { paper.line("- ") }) { Icon(Icons.Outlined.FormatListBulleted, "List") }
                        IconButton(onClick = { newSection = true }) { Icon(Icons.Outlined.Title, "New section") }
                        Box { IconButton(onClick = { templateMenu = true }) { Icon(Icons.Outlined.PostAdd, "Templates") }
                            DropdownMenu(templateMenu, { templateMenu = false }) {
                                facts?.let { f -> LifeDay.line(f.life, f.focusMin).takeIf { it.isNotBlank() && it !in body }?.let { l -> DropdownMenuItem(text = { Text("Add the day's facts") }, onClick = { templateMenu = false; paper.append(l) }) } }
                                templates.forEach { (n, t) -> DropdownMenuItem(text = { Text(n) }, onClick = { templateMenu = false; onTab("all"); paper.append(t) }) }
                            } }
                }) { close ->
                    if (body.isNotBlank()) {
                        DropdownMenuItem(text = { Text("Reflect on this day") }, onClick = { close(); val f = facts; if (f != null) job.start { ai -> paper.save(); reflection = ai.reflect(f.copy(life = f.life.copy(journal = (item ?: LifeItem(kind = LifeKind.JOURNAL, day = day)).copy(body = paper.body)))) } })
                        DropdownMenuItem(text = { Text("Tidy the text") }, onClick = { close(); job.start { ai -> paper.change("Tidied") { ai.tidy(it) } } })
                        DropdownMenuItem(text = { Text("Sort into sections") }, onClick = { close(); job.start { ai -> paper.change("In sections") { ai.sections(it, usedSections(items)) } } })
                    }
                    DropdownMenuItem(text = { Text("Draft from the day's data") }, onClick = { close(); facts?.let { f -> job.start { ai -> paper.proposal = Paper.Proposal("Draft", ai.draft(f)) } } })
                    DropdownMenuItem(text = { Text("Ask your life") }, onClick = { close(); nav.navigate("life/ask") })
                }
            }
        }
    }

    if (choose) ChoiceSheet("Show", listOf(Choice("all", "Whole entry", "${LifeDay.words(body)} words", Icons.Outlined.Article, LifeArea.JOURNAL.color)) + sections.mapIndexed { i, s -> Choice("s:$i", s.title.ifBlank { "Start" }, "${LifeDay.words(LifeSections.text(body, s))} words") }, tab, { choose = false },
        footer = { EditRow(Icons.Outlined.Add, "New section", onClick = { choose = false; newSection = true }) }) { onTab(it) }
    if (newSection) {
        var name by remember { mutableStateOf("") }
        FormDialog("New section", canSave = name.isNotBlank(), confirm = "Add", onDismiss = { newSection = false }, onSave = { newSection = false; paper.replaceAll(LifeSections.add(paper.body, name)); onTab(name.trim()) }) {
            Field(name, { name = it }, "Name (Job, Family, Health)")
            val used = usedSections(items).filter { u -> sections.none { it.title.equals(u, true) } }
            if (used.isNotEmpty()) Chips(used.take(8).map { it to it }, name) { name = it }
            Text("The same as writing \"# Name\" on its own line.", style = MaterialTheme.typography.bodySmall)
        }
    }
    val full = remember(items) { items.mapNotNullTo(HashSet()) { i -> i.day.takeIf { i.kind == LifeKind.JOURNAL && i.body.isNotBlank() } } }
    val marks = { d: LocalDate -> DayMark(dots = if (d.toEpochDay() in full) listOf(LifeAreaDot) else emptyList(), ring = if (off[d] != null) OffColor else null) }
    if (pickDay) DayPicker(day, { pickDay = false }, title = "Go to a day", mark = marks) { paper.saveNow(); onDay(it) }
    if (move) MoveSheet(day, items, photos.count { it.day == day }, Recordings.list(app, journalAudio(day)).size, marks, { move = false }) { to, along ->
        move = false; focus.clearFocus()
        vm.run { sounds.stop(); paper.save(); life.moveEntry(day, to, along); paper.forget(); vm.toast("Moved to ${LifeLogic.dayWords(to)}"); onDay(to) }
    }
    if (markOff) OffDayDialog(prefs, LifeLogic.date(day)) { markOff = false }
    if (delete) ConfirmDelete("this entry", "Its photos and recordings stay with the day.", onDismiss = { delete = false }) { paper.forget(); vm.run { item?.let { life.delete(it.id) } } }

    PaperOverlays(paper, photos, sounds) { onTab("all") }
    reflection?.let { r -> Sheet({ reflection = null }) { Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { AreaDot(Icons.Outlined.AutoAwesome, LifeArea.JOURNAL.color, 40); Text("  Looking back on the day", style = MaterialTheme.typography.titleLarge) }
        Text(r.summary, style = MaterialTheme.typography.bodyLarge)
        Surface(color = LifeArea.JOURNAL.color.copy(alpha = 0.12f), shape = RoundedCornerShape(18.dp)) { Text(r.question, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(onClick = { vm.run { life.editEntry(day) { it.copy(amount = r.mood.toDouble()) } } }, label = { Text("Mood: ${LifeLogic.moodWords[r.mood]}") }, leadingIcon = { Icon(moodIcons[r.mood], null, Modifier.size(18.dp)) })
            val tags = r.tags.filter { it.isNotBlank() && it !in LifeDay.tags(body) }
            if (tags.isNotEmpty()) AssistChip(onClick = { paper.append(tags.joinToString(" ") { "#$it" }) }, label = { Text("Add " + tags.joinToString(" ") { "#$it" }) })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) { TextButton(onClick = { reflection = null }) { Text("Close") }; Button(onClick = { reflection = null; onTab("all"); paper.append("# Reflection\n${r.summary}\n\n${r.question}\n") }) { Text("Keep in the entry") } }
    } } }
}

private val LifeAreaDot = LifeArea.JOURNAL.color
private const val HINT = "What happened. @Name links a person, a task or a project, #tag groups entries, and a line like \"# Job\" starts a section."

/** Words of a day as a note of their own. Its recordings are copied, so either can be deleted without the other; the photos are the same ones. Returns its id. */
internal suspend fun keepAsNote(vm: AppViewModel, day: Long, title: String, text: String, name: String): String {
    val id = newId(); val app = vm.app
    withContext(Dispatchers.IO) { LifeText.sounds(text).forEach { r -> Recordings.find(app, journalAudio(day), r)?.let { f -> f.copyTo(File(Recordings.dir(app, noteAudio(id)).apply { mkdirs() }, f.name), true) } } }
    app.life.editNote(id) { it.copy(title = name.ifBlank { title }, body = text.trim() + "\n\nFrom " + LifeText.linkTo("day", "$day", "the journal, " + title)) }
    vm.toast("Kept as a note. The entry stays as it is.")
    return id
}

/** Moves an entry to the day it belongs to. A day that has an entry already keeps it, and this one goes under it. */
@Composable
private fun MoveSheet(day: Long, items: List<LifeItem>, photos: Int, sounds: Int, mark: (LocalDate) -> DayMark, onDismiss: () -> Unit, onMove: (Long, Boolean) -> Unit) {
    var to by remember { mutableLongStateOf(day) }; var month by remember { mutableStateOf(java.time.YearMonth.from(LifeLogic.date(day))) }; var along by remember { mutableStateOf(true) }
    val there = items.firstOrNull { it.kind == LifeKind.JOURNAL && it.day == to && to != day && it.body.isNotBlank() }
    Sheet(onDismiss) { Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 16.dp).verticalScroll(rememberScrollState())) {
        Text("Move to another date", Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.titleLarge)
        app.focusproject.ui.calendar.MonthCalendar(month, { month = it }, selected = LifeLogic.date(to), mark = mark) { to = it.toEpochDay() }
        Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (photos + sounds > 0) Row(Modifier.fillMaxWidth().clickable { along = !along }, verticalAlignment = Alignment.CenterVertically) { Text("Take along " + listOfNotNull(photos.takeIf { it > 0 }?.let { "$it photo${if (it == 1) "" else "s"}" }, sounds.takeIf { it > 0 }?.let { "$it recording${if (it == 1) "" else "s"}" }).joinToString(" and "), Modifier.weight(1f)); Switch(along, { along = it }) }
            if (there != null) Text("${LifeLogic.dayLabel(to)} has an entry of ${LifeDay.words(there.body)} words. It stays, and this one goes under it.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) { TextButton(onClick = onDismiss) { Text("Cancel") }; Button(onClick = { onMove(to, along) }, enabled = to != day) { Text(if (to == day) "Choose a day" else "Move to ${LifeLogic.dayWords(to)}") } }
        }
    } }
}

/** Section names used before, most used first. */
internal fun usedSections(items: List<LifeItem>): List<String> =
    items.filter { it.kind == LifeKind.JOURNAL }.flatMap { LifeSections.of(it.body) }.map { it.title }.filter { it.isNotBlank() }.groupingBy { it.lowercase().replaceFirstChar { c -> c.uppercase() } }.eachCount().entries.sortedByDescending { it.value }.map { it.key }

/** The day in one line: "Studied 3 h · 40 cards · spent 450 · 2 events". [spent] is the amount as the screen shows it. */
internal fun dayLine(f: DayFacts, spent: String): String = listOfNotNull(f.off?.let { "Day off, $it" }, if (f.focusMin > 0) "Studied ${LifeLogic.minutes(f.focusMin)}" else null, if (f.cards > 0) "${f.cards} cards" else null, if (f.life.spent > 0) "spent $spent" else null,
    f.life.tasks.size.takeIf { it > 0 }?.let { "$it plan${if (it == 1) "" else "s"}" }, f.life.birthdays.takeIf { it.isNotEmpty() }?.let { "birthday of " + it.joinToString { p -> p.title } }, f.quotes.size.takeIf { it > 0 }?.let { "$it quote${if (it == 1) "" else "s"}" }).joinToString("  ·  ")
