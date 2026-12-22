package app.focusproject.ui.life

import app.focusproject.ui.calendar.DayPicker
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PostAdd
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.life.DayFacts
import app.focusproject.life.LifeAi
import app.focusproject.life.LifeDay
import app.focusproject.life.LifeFacts
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifePeople
import app.focusproject.life.LifeSections
import app.focusproject.notes.Attachments
import app.focusproject.notes.DictationState
import app.focusproject.notes.MicButton
import app.focusproject.notes.Recordings
import app.focusproject.notes.insertPhrase
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.Gap
import app.focusproject.ui.MarkdownView
import app.focusproject.ui.OutlinedTextField
import app.focusproject.ui.rememberOffDays
import app.focusproject.ui.screens.RecordingsPanel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val templates = listOf("Gratitude" to "# Gratitude\n- ", "Highlights" to "# Highlights\n- ", "Lesson" to "# Lesson\n", "Tomorrow" to "# Tomorrow\n- ",
    "Daily review" to "# Review\nWent well: \nWent badly: \nChange: ", "Work, home, self" to "# Job\n\n\n# Home\n\n\n# Me\n", "Dream" to "# Dream\n", "Argument with myself" to "# Decision\nFor: \nAgainst: \nWhat I would tell a friend: ")

/** The folder a day's dictation is kept in. */
internal fun journalAudio(day: Long) = "life-$day"

/** A day's journal entry, full screen. Saves by itself. [startTab]: "overview", "all" or a section's name. */
@Composable
fun EntryScreen(vm: AppViewModel, nav: NavHostController, startDay: Long, startTab: String, startVoice: Boolean) {
    var day by rememberSaveable { mutableLongStateOf(startDay) }
    var tab by rememberSaveable { mutableStateOf(startTab.ifBlank { "all" }) }
    var voice by rememberSaveable { mutableStateOf(startVoice) }
    key(day) { Entry(vm, nav, day, tab, { tab = it }, voice, { voice = false }) { day = it; if (tab.startsWith("s:")) tab = "all" } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Entry(vm: AppViewModel, nav: NavHostController, day: Long, tab: String, onTab: (String) -> Unit, voice: Boolean, voiceDone: () -> Unit, onDay: (Long) -> Unit) {
    val app = vm.app; val life = app.life
    val items by life.items.collectAsState()
    val tx by life.tx.collectAsState()
    val off = rememberOffDays(app.prefs)
    val item = items.firstOrNull { it.kind == LifeKind.JOURNAL && it.day == day }
    val people = remember(items) { LifePeople.people(items) }
    val facts by produceState<DayFacts?>(null, items, tx, day, off) { value = runCatching { LifeFacts.load(app, day, day, items, tx).first() }.getOrNull() }
    val context = LocalContext.current

    // What is on screen, what it was when last saved, and a counter that goes up when the text changes from outside the box.
    var body by rememberSaveable { mutableStateOf(item?.body ?: "") }
    var base by rememberSaveable { mutableStateOf(item?.body ?: "") }
    var rev by remember { mutableIntStateOf(0) }
    fun replaceAll(t: String) { body = t; rev++ }
    // Texts this screen saved: when one of them comes back from the database it is not news.
    val sent = remember { java.util.Collections.synchronizedList(mutableListOf<String>()) }
    LaunchedEffect(item?.body) {
        val t = item?.body ?: return@LaunchedEffect
        if (t == base || t in sent) return@LaunchedEffect
        if (body == base) replaceAll(t) else if (t.startsWith(base)) replaceAll(body.trimEnd() + t.removePrefix(base))
        base = t
    }
    val nowBody by rememberUpdatedState(body); val nowBase by rememberUpdatedState(base)
    /** Hands the text over for saving; what the box started from moves on at once, so two saves in a row add up right. */
    fun take(): Pair<String, String>? { val t = nowBody; val b = nowBase; if (t == b) return null; sent += t; base = t; return t to b }
    suspend fun save() { val (t, b) = take() ?: return; runCatching { life.saveEntryText(day, t, b) }.onFailure { base = b; vm.toast("The entry could not be saved: ${it.message}") }.onSuccess { if (it != t && body == t) { base = it; replaceAll(it) } } }
    LaunchedEffect(body) { if (body != base) { delay(700); kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { save() } } }
    fun saveNow() { take()?.let { (t, b) -> app.appScope.launch { runCatching { life.saveEntryText(day, t, b) } } } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { saveNow() }
    DisposableEffect(Unit) { onDispose { saveNow() } }

    val sections = remember(body) { LifeSections.of(body) }
    val index = tab.removePrefix("s:").toIntOrNull()?.takeIf { tab.startsWith("s:") }
    LaunchedEffect(tab, sections.size) { if (tab != "overview" && tab != "all" && (index == null || index >= sections.size)) sections.indexOfFirst { it.title.equals(tab, true) }.let { onTab(if (it >= 0) "s:$it" else "all") } }
    // The box shows the whole entry or one section; text around that section is held aside and put back on every change.
    val section = index?.let { sections.getOrNull(it) }
    val around = remember(tab, rev) { section?.let { s -> val text = LifeSections.text(body, s); val raw = body.substring(s.start, s.end); val head = if (s.title.isEmpty()) "" else raw.substringBefore('\n') + "\n"; body.substring(0, s.start) + head to (if (s.end >= body.length) "" else "\n\n" + body.substring(s.end)) to text } }
    var field by remember(tab, rev) { mutableStateOf(TextFieldValue(around?.second ?: body, TextRange((around?.second ?: body).length))) }
    fun onField(v: TextFieldValue) { val changed = v.text != field.text; field = v; if (changed) body = around?.first?.let { (a, b) -> a + v.text + b } ?: v.text }
    fun insert(t: String) { val c = field.selection.end.coerceIn(0, field.text.length); onField(TextFieldValue(field.text.substring(0, c) + t + field.text.substring(c), TextRange(c + t.length))) }

    var reading by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var aiMenu by remember { mutableStateOf(false) }
    var templateMenu by remember { mutableStateOf(false) }
    var newSection by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var pickDay by remember { mutableStateOf(false) }
    var photo by remember { mutableStateOf<LifeItem?>(null) }
    var proposal by remember { mutableStateOf<Pair<String, String>?>(null) }
    var reflection by remember { mutableStateOf<LifeAi.Reflection?>(null) }
    val job = rememberAiJob(vm)
    val dictation = remember { DictationState() }
    var recTick by remember { mutableIntStateOf(0) }
    val photos = items.filter { it.kind == LifeKind.PHOTO && it.day == day }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris -> if (uris.isNotEmpty()) vm.run { uris.forEach { life.put(LifeItem(kind = LifeKind.PHOTO, url = Attachments.importImage(context, it), day = day)) } } }
    fun phrase(p: String) { if (tab == "overview") { onTab("all"); body = insertPhrase(body, body.length, p).first; rev++ } else { val (t, c) = insertPhrase(field.text, field.selection.end.coerceIn(0, field.text.length), p); onField(TextFieldValue(t, TextRange(c))) } }

    LifeScaffold(LifeLogic.dayLabel(day), nav, actions = {
        IconButton(onClick = { saveNow(); onDay(day - 1) }) { Icon(Icons.Outlined.ChevronLeft, "Previous day") }
        IconButton(onClick = { saveNow(); onDay(day + 1) }) { Icon(Icons.Outlined.ChevronRight, "Next day") }
        if (tab != "overview") IconButton(onClick = { reading = !reading }) { Icon(if (reading) Icons.Outlined.Edit else Icons.Outlined.MenuBook, if (reading) "Write" else "Read") }
        IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Entry menu") }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(text = { Text(if (item?.flag == true) "Remove from favourites" else "Add to favourites") }, leadingIcon = { Icon(if (item?.flag == true) Icons.Outlined.Star else Icons.Outlined.StarBorder, null) }, onClick = { menu = false; vm.run { life.editEntry(day) { it.copy(flag = !it.flag) } } })
            DropdownMenuItem(text = { Text("Go to a date") }, onClick = { menu = false; pickDay = true })
            DropdownMenuItem(text = { Text("Report of this day") }, onClick = { menu = false; nav.navigate("life/report?day=$day&kind=DAY") })
            if (item != null) DropdownMenuItem(text = { Text("Delete entry", color = MaterialTheme.colorScheme.error) }, onClick = { menu = false; delete = true })
        }
    }) { pad ->
        val typing = WindowInsets.isImeVisible
        Column(Modifier.padding(top = pad.calculateTopPadding()).fillMaxSize().navigationBarsPadding().imePadding()) {
            val names = listOf("overview" to "Overview", "all" to "Entry") + sections.mapIndexed { i, s -> "s:$i" to s.title.ifBlank { "Start" } }
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                ScrollableTabRow(names.indexOfFirst { it.first == tab }.coerceAtLeast(0), Modifier.weight(1f), edgePadding = 8.dp, divider = {}) { names.forEach { (k, n) -> Tab(k == tab, { onTab(k) }, text = { Text(n) }) } }
                IconButton(onClick = { newSection = true }) { Icon(Icons.Outlined.Add, "Add a section") }
            }
            if (tab == "overview") { DayOverview(vm, nav, facts, items, day) { onTab("all") }; return@Column }
            if (!typing) {
                Column(Modifier.padding(horizontal = 12.dp)) {
                    MoodRow(item?.amount?.toInt() ?: 0) { m -> vm.run { life.editEntry(day) { it.copy(amount = m.toDouble()) } } }
                    facts?.let { f -> dayLine(f).takeIf { it.isNotBlank() }?.let { Text(it, Modifier.fillMaxWidth().clickable { onTab("overview") }.padding(8.dp, 4.dp), style = MaterialTheme.typography.labelMedium, color = LifeArea.JOURNAL.ink) } }
                    if (photos.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { photos.forEach { p -> Column { Thumb(p.url, p.title, Modifier.size(88.dp)) { photo = p }; if (p.title.isNotBlank()) Text(p.title.take(14), style = MaterialTheme.typography.labelSmall) } } }
                }
                RecordingsPanel(vm, journalAudio(day), recTick + (if (dictation.listening) 1 else 0)) { t -> replaceAll((body.trimEnd() + "\n\n" + t).trim()) }
            }
            if (reading) Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
                PeopleLinks(nav) { MarkdownView(mentionMarkdown(field.text, people), onTag = { nav.navigate("life/journal?tab=Entries&q=%23$it") }) }
            } else OutlinedTextField(field, ::onField, Modifier.fillMaxWidth().weight(1f).testTag("entry"), voice = false,
                placeholder = { Text("What happened. @Name links a person, #tag groups entries, and a line like \"# Job\" starts a section with its own tab.") },
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent))
            val strangers = remember(body, people) { LifePeople.unknown(body, people) }
            if (strangers.isNotEmpty() && !(typing && LifePeople.typing(field.text, field.selection.end, people) != null)) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                strangers.take(6).forEach { n -> AssistChip(onClick = { vm.run { life.personNamed(n) } }, label = { Text("Add $n to people") }) }
            }
            if (dictation.partial.isNotBlank()) Text(dictation.partial, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall)
            Surface(tonalElevation = 2.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    MicButton(dictation, { vm.toast(it) }, autoStart = voice, recordTo = { if (app.prefs.lifeKeepAudio) Recordings.newFile(app, journalAudio(day)).also { recTick++ } else null }) { voiceDone(); phrase(it) }
                    IconButton(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Icon(Icons.Outlined.AddPhotoAlternate, "Add photos") }
                    IconButton(onClick = { reading = false; insert(if (field.selection.end == 0 || field.text.getOrNull(field.selection.end - 1)?.isWhitespace() == true) "@" else " @") }) { Icon(Icons.Outlined.AlternateEmail, "Mention a person") }
                    IconButton(onClick = { newSection = true }) { Icon(Icons.Outlined.Title, "New section") }
                    IconButton(onClick = { reading = false; insert(if (field.text.isEmpty() || field.text.getOrNull(field.selection.end - 1) == '\n') "- " else "\n- ") }) { Icon(Icons.Outlined.FormatListBulleted, "List") }
                    Column { IconButton(onClick = { templateMenu = true }) { Icon(Icons.Outlined.PostAdd, "Templates") }
                        DropdownMenu(templateMenu, { templateMenu = false }) {
                            facts?.let { f -> LifeDay.line(f.life, f.focusMin).takeIf { it.isNotBlank() && it !in body }?.let { l -> DropdownMenuItem(text = { Text("Add the day's facts") }, onClick = { templateMenu = false; replaceAll((body.trimEnd() + "\n\n" + l).trim()) }) } }
                            templates.forEach { (n, t) -> DropdownMenuItem(text = { Text(n) }, onClick = { templateMenu = false; onTab("all"); replaceAll((body.trimEnd() + "\n\n" + t).trimStart()) }) }
                        } }
                    if (job.busy) CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), strokeWidth = 2.dp) else Column { IconButton(onClick = { aiMenu = true }) { Icon(Icons.Outlined.AutoAwesome, "AI help with this entry") }
                        DropdownMenu(aiMenu, { aiMenu = false }) {
                            if (body.isNotBlank()) {
                                DropdownMenuItem(text = { Text("Reflect on this day") }, onClick = { aiMenu = false; val f = facts; if (f != null) job.start { ai -> save(); reflection = ai.reflect(f.copy(life = f.life.copy(journal = (item ?: LifeItem(kind = LifeKind.JOURNAL, day = day)).copy(body = body)))) } })
                                DropdownMenuItem(text = { Text("Tidy the text") }, onClick = { aiMenu = false; job.start { ai -> proposal = "Tidied" to ai.tidy(body) } })
                                DropdownMenuItem(text = { Text("Sort into sections") }, onClick = { aiMenu = false; job.start { ai -> proposal = "In sections" to ai.sections(body, usedSections(items)) } })
                            }
                            DropdownMenuItem(text = { Text("Draft from the day's data") }, onClick = { aiMenu = false; facts?.let { f -> job.start { ai -> proposal = "Draft" to ai.draft(f) } } })
                            DropdownMenuItem(text = { Text("Ask your life") }, onClick = { aiMenu = false; nav.navigate("life/ask") })
                        } }
                    Text("${LifeDay.words(body)} words", Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1)
                }
            }
        }
    }

    if (newSection) {
        var name by remember { mutableStateOf("") }
        FormDialog("New section", canSave = name.isNotBlank(), confirm = "Add", onDismiss = { newSection = false }, onSave = { newSection = false; replaceAll(LifeSections.add(body, name)); onTab(name.trim()) }) {
            Field(name, { name = it }, "Name (Job, Family, Health)")
            val used = usedSections(items).filter { u -> sections.none { it.title.equals(u, true) } }
            if (used.isNotEmpty()) Chips(used.take(8).map { it to it }, name) { name = it }
            Text("The same as writing \"# Name\" on its own line.", style = MaterialTheme.typography.bodySmall)
        }
    }
    if (delete) ConfirmDelete("this entry", "Its photos and recordings stay.", onDismiss = { delete = false }) { base = ""; body = ""; rev++; vm.run { item?.let { life.delete(it.id) } } }
    if (pickDay) DayPicker(day, { pickDay = false }) { saveNow(); onDay(it) }
    photo?.let { PhotoDialog(vm, it) { photo = null } }
    proposal?.let { (t, text) -> AlertDialog(onDismissRequest = { proposal = null }, title = { Text(t) }, text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(text) } },
        confirmButton = { TextButton(onClick = { proposal = null; onTab("all"); replaceAll(text) }) { Text("Replace my text") } },
        dismissButton = { Row { TextButton(onClick = { proposal = null; onTab("all"); replaceAll((body.trimEnd() + "\n\n" + text).trim()) }) { Text("Add at the end") }; TextButton(onClick = { proposal = null }) { Text("Cancel") } } }) }
    reflection?.let { r -> AlertDialog(onDismissRequest = { reflection = null }, title = { Text("Reflection") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(r.summary); Gap(10); Text(r.question, style = MaterialTheme.typography.titleSmall); Gap(10)
            AssistChip(onClick = { vm.run { life.editEntry(day) { it.copy(amount = r.mood.toDouble()) } } }, label = { Text("Set mood: ${LifeLogic.moodWords[r.mood]}") })
            val tags = r.tags.filter { it.isNotBlank() && it !in LifeDay.tags(body) }
            if (tags.isNotEmpty()) AssistChip(onClick = { replaceAll(body.trimEnd() + "\n\n" + tags.joinToString(" ") { "#$it" }) }, label = { Text("Add " + tags.joinToString(" ") { "#$it" }) })
        }
    }, confirmButton = { TextButton(onClick = { reflection = null; onTab("all"); replaceAll(body.trimEnd() + "\n\n# Reflection\n${r.summary}\n\n${r.question}\n") }) { Text("Keep in the entry") } }, dismissButton = { TextButton(onClick = { reflection = null }) { Text("Close") } }) }
}

/** Section names used before, most used first. */
internal fun usedSections(items: List<LifeItem>): List<String> =
    items.filter { it.kind == LifeKind.JOURNAL }.flatMap { LifeSections.of(it.body) }.map { it.title }.filter { it.isNotBlank() }.groupingBy { it.lowercase().replaceFirstChar { c -> c.uppercase() } }.eachCount().entries.sortedByDescending { it.value }.map { it.key }

/** The day in one line: "Studied 3 h · 40 cards · spent 450 · 2 events". */
internal fun dayLine(f: DayFacts): String = listOfNotNull(f.off?.let { "Day off, $it" }, if (f.focusMin > 0) "Studied ${LifeLogic.minutes(f.focusMin)}" else null, if (f.cards > 0) "${f.cards} cards" else null, if (f.life.spent > 0) "spent ${LifeLogic.money(f.life.spent)}" else null,
    f.life.tasks.size.takeIf { it > 0 }?.let { "$it plan${if (it == 1) "" else "s"}" }, f.life.birthdays.takeIf { it.isNotEmpty() }?.let { "birthday of " + it.joinToString { p -> p.title } }, f.quotes.size.takeIf { it > 0 }?.let { "$it quote${if (it == 1) "" else "s"}" }).joinToString("  ·  ")

/** A photo with its caption. People @mentioned in the caption have it on their page. */
@Composable
fun PhotoDialog(vm: AppViewModel, photo: LifeItem, onDone: () -> Unit) {
    var caption by remember { mutableStateOf(photo.title) }
    var day by remember { mutableLongStateOf(photo.day ?: LifeLogic.today()) }
    FormDialog("Photo", onDismiss = onDone, extra = { DeleteButton("this photo") { vm.run { vm.app.life.delete(photo.id) }; onDone() } }, onSave = { vm.run { vm.app.life.put(photo.copy(title = caption.trim(), day = day)) }; onDone() }) {
        app.focusproject.ui.NoteImage(photo.url, caption)
        Field(caption, { caption = it }, "Caption, with @people in it", singleLine = false)
        DayButton(day, { day = it })
    }
}
