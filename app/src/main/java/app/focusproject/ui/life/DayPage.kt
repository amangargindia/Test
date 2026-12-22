package app.focusproject.ui.life

import android.media.MediaPlayer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.OffDays
import app.focusproject.data.Tx
import app.focusproject.life.Bin
import app.focusproject.life.DayFacts
import app.focusproject.life.LifeAi
import app.focusproject.life.LifeDay
import app.focusproject.life.LifeLogic
import app.focusproject.life.Sections
import app.focusproject.life.TimeBlocks
import app.focusproject.life.World
import app.focusproject.notes.Attachments
import app.focusproject.notes.DictationState
import app.focusproject.notes.ListContinue
import app.focusproject.notes.MicButton
import app.focusproject.notes.Recordings
import app.focusproject.notes.dictationBlocker
import app.focusproject.notes.insertPhrase
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.DeleteIcon
import app.focusproject.ui.MarkdownView
import app.focusproject.ui.MentionBar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * One day, full screen. The first tab is the whole day at a glance, filled in by itself; the second is the entry;
 * after them comes one tab for every "# Heading" in the entry. Writing is saved as you go.
 */
@Composable
fun DayPage(vm: AppViewModel, ln: LifeNav, startDay: Long, startTab: String, entryId: String?) {
    var day by remember { mutableStateOf(startDay) }
    androidx.compose.runtime.key(day) { Day(vm, ln, day, startTab.takeIf { day == startDay }.orEmpty(), entryId.takeIf { day == startDay }) { day = it } }
}

@Composable
private fun Day(vm: AppViewModel, ln: LifeNav, day: Long, startTab: String, entryId: String?, onDay: (Long) -> Unit) {
    val life = vm.app.life; val app = vm.app; val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    val w by life.world.collectAsState(); val f = remember(w, day) { DayFacts.of(w, day) }; val today = LifeLogic.today()
    val stored = if (entryId != null) f.journals.firstOrNull { it.id == entryId } else f.journals.firstOrNull()
    val fresh = remember { LifeItem(kind = LifeKind.JOURNAL, day = day) }
    var item by remember { mutableStateOf(fresh) }; var text by remember { mutableStateOf(TextFieldValue("")) }; var title by remember { mutableStateOf("") }
    var dirty by remember { mutableStateOf(false) }; var saved by remember { mutableStateOf(true) }; var started by remember { mutableStateOf(false) }
    // Changes from elsewhere (a mood, a spoken line, another device) come in; what is being typed here is never overwritten.
    LaunchedEffect(stored, w.loaded) { if (w.loaded) { if (stored != null && !dirty) { item = stored; title = stored.title; if (text.text != stored.body) text = TextFieldValue(stored.body, TextRange(stored.body.length)) }; started = true } }
    suspend fun save(typing: Boolean) {
        if (!dirty) return
        val cur = app.db.life().item(item.id); val body = text.text.trimEnd()
        if (cur == null && body.isBlank() && title.isBlank()) { dirty = false; return }
        val sent = text.text to title
        item = life.put((cur ?: item).copy(body = body, title = title.trim(), day = item.day), typing)
        if (sent == text.text to title) { dirty = false; saved = true }
    }
    LaunchedEffect(text.text, title, dirty) { if (dirty) { saved = false; delay(900); save(true) } }
    val leave = rememberUpdatedState(Triple(text.text, title, dirty))
    DisposableEffect(Unit) { onDispose {
        val (b, t, d) = leave.value; val i = item
        app.appScope.launch { if (d && (b.isNotBlank() || t.isNotBlank() || app.db.life().item(i.id) != null)) life.put((app.db.life().item(i.id) ?: i).copy(body = b.trimEnd(), title = t.trim())) else life.meet(b, i.createdAt) }
    } }
    fun set(v: TextFieldValue) { if (v.text != text.text) dirty = true; text = v }

    val parts = remember(text.text) { Sections.split(text.text) }; val named = parts.withIndex().filter { it.value.title != null }
    val tabs = listOf("Day", "Entry") + named.map { it.value.title!! }
    val pager = rememberPagerState(if (startTab == "entry") 1 else 0) { tabs.size }
    LaunchedEffect(started, tabs.size) { if (started && startTab.isNotBlank() && startTab != "entry") tabs.indexOfFirst { it.equals(startTab, true) }.takeIf { it > 0 && pager.currentPage == 0 }?.let { pager.scrollToPage(it) } }
    var editing by remember { mutableStateOf(-1) }; var newSection by remember { mutableStateOf(false) }; var menu by remember { mutableStateOf(false) }; var asking by remember { mutableStateOf(false) }; var pick by remember { mutableStateOf(false) }; var offAsk by remember { mutableStateOf(false) }
    LaunchedEffect(started) { if (started && startTab == "entry" && stored?.body.isNullOrBlank()) editing = 1 }
    // Done writing: it is saved at once, and anyone new in it becomes a person now, not only when the page is left.
    LaunchedEffect(editing) { if (editing < 0 && started) { save(false); life.meet(text.text, item.createdAt) } }
    androidx.activity.compose.BackHandler(editing >= 0) { editing = -1 }

    LifeTheme(Sec.JOURNAL) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) { Column(Modifier.fillMaxSize().imePadding()) {
        PageTop(LifeLogic.dayLabel(day).let { l -> if (l.any { it.isDigit() }) LocalDate.ofEpochDay(day).let { "${it.dayOfWeek.name.lowercase().replaceFirstChar { c -> c.uppercase() }}" } else l }, ln, subtitle = shortDay(day) + " ${LocalDate.ofEpochDay(day).year}" + if (dirty || !saved) "  \u00b7  saving" else if (stored != null) "  \u00b7  saved" else "", actions = {
            IconButton(onClick = { onDay(day - 1) }) { Icon(Icons.Outlined.ChevronLeft, "Previous day") }
            IconButton(onClick = { pick = true }) { Icon(Icons.Outlined.CalendarMonth, "Pick a day") }
            IconButton(onClick = { onDay(day + 1) }) { Icon(Icons.Outlined.ChevronRight, "Next day") }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text(if (item.flag) "Remove from favourites" else "Add to favourites") }, leadingIcon = { Icon(if (item.flag) Icons.Outlined.Star else Icons.Outlined.StarBorder, null) }, enabled = stored != null, onClick = { menu = false; vm.run { save(true); app.db.life().item(item.id)?.let { life.put(it.copy(flag = !it.flag), true) } } })
                    DropdownMenuItem(text = { Text(if (f.off == null) "Make this an off day" else "End the off day") }, leadingIcon = { Icon(OffIcon, null) }, onClick = { menu = false; offAsk = true })
                    DropdownMenuItem(text = { Text("Report of this day") }, leadingIcon = { Icon(Icons.Outlined.BarChart, null) }, onClick = { menu = false; ln.go("life/report?kind=DAY&day=$day") })
                    if (stored != null) DropdownMenuItem(text = { Text("Delete the entry") }, leadingIcon = { Icon(Icons.Outlined.Delete, null) }, onClick = { menu = false; asking = true })
                }
            }
        })
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            tabs.forEachIndexed { i, t -> Pill(t, pager.currentPage == i, when (i) { 0 -> Icons.Outlined.WbSunny; 1 -> Icons.Outlined.EditNote; else -> sectionIcon(t) }) { editing = -1; scope.launch { pager.animateScrollToPage(i) } } }
            IconButton(onClick = { newSection = true }) { Icon(Icons.Outlined.Add, "New section") }
        }
        HorizontalPager(pager, Modifier.weight(1f), userScrollEnabled = editing < 0, verticalAlignment = Alignment.Top) { p ->
            when {
                p == 0 -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 60.dp)) { dayView(vm, w, f, ln, onEntry = { scope.launch { pager.animateScrollToPage(1) }; if (stored == null) editing = 1 }, onSection = { s -> tabs.indexOfFirst { it.equals(s, true) }.takeIf { it > 0 }?.let { scope.launch { pager.animateScrollToPage(it) } } }) }
                p == 1 -> Writing(vm, w, item.id, text, ::set, editing == 1, { editing = if (it) 1 else -1 }, title, { title = it; dirty = true }, item.amount.toInt(), { m -> vm.run { save(true); val c = app.db.life().item(item.id) ?: item; item = life.put(c.copy(amount = if (c.amount.toInt() == m) 0.0 else m.toDouble()), true) } }, day, onSection = { newSection = true }, onAi = { t, mood -> title = t; dirty = true; vm.run { save(true); app.db.life().item(item.id)?.let { life.put(it.copy(amount = mood.toDouble()), true) } } }, ln = ln)
                else -> named.getOrNull(p - 2)?.let { (index, part) ->
                    // A section is edited on its own; the rest of the entry stays as it is.
                    var own by remember(index, editing == p) { mutableStateOf(TextFieldValue(part.text, TextRange(part.text.length))) }
                    val shown = if (own.text.trim('\n') == part.text) own else TextFieldValue(part.text, TextRange(part.text.length))
                    Writing(vm, w, item.id, shown, { v -> own = v; if (v.text.trim('\n') != part.text) set(TextFieldValue(Sections.replace(text.text, index, v.text), TextRange(0))) }, editing == p, { editing = if (it) p else -1 }, null, {}, 0, {}, day, onSection = null, onAi = null, ln = ln, section = part.title)
                }
            }
        }
    } } }
    if (newSection) NewSection(w, tabs, { newSection = false }) { name ->
        newSection = false; set(TextFieldValue(Sections.add(text.text, name), TextRange(0))); scope.launch { delay(120); val at = Sections.titles(text.text).size + 1; pager.animateScrollToPage(at); editing = at }
    }
    if (pick) PickDay(day, { pick = false }) { pick = false; onDay(it) }
    if (asking && stored != null) ConfirmDelete("this entry", LifeLogic.dayLabel(day), onDismiss = { asking = false }) { dirty = false; vm.run { life.delete(stored.id); text = TextFieldValue(""); title = ""; item = LifeItem(kind = LifeKind.JOURNAL, day = day); ln.back() } }
    if (offAsk) { if (f.off != null) ConfirmDelete("this off day", f.off, onDismiss = { offAsk = false }) { vm.run { Bin.offDay(app, LocalDate.ofEpochDay(day), f.off) } }
        else LifeSheet("Why is it an off day?", { offAsk = false }) { OffDays.REASONS.forEach { r -> Line(r, icon = OffIcon, tint = MaterialTheme.colorScheme.tertiary) { OffDays.set(app.prefs, LocalDate.ofEpochDay(day), r); offAsk = false } } } }
}

fun sectionIcon(t: String) = t.lowercase().let { n -> when { "job" in n || "work" in n || "office" in n -> Icons.Outlined.Work; "famil" in n || "home" in n -> Icons.Outlined.Home; "health" in n || "gym" in n || "body" in n -> Icons.Outlined.FavoriteBorder; "stud" in n || "school" in n || "exam" in n || "class" in n -> Icons.Outlined.School
    "money" in n || "finance" in n -> Icons.Outlined.Payments; "idea" in n -> Icons.Outlined.Lightbulb; "grat" in n || "thank" in n -> Icons.Outlined.VolunteerActivism; "dream" in n -> Icons.Outlined.Bedtime; "travel" in n || "trip" in n -> Icons.Outlined.Flight; "friend" in n || "people" in n -> Icons.Outlined.People; "food" in n -> Icons.Outlined.Restaurant; "tomorrow" in n || "plan" in n -> Icons.Outlined.Event; else -> Icons.Outlined.Tag } }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewSection(w: World, have: List<String>, onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    val used = remember(w) { w.items.filter { it.kind == LifeKind.JOURNAL }.flatMap { Sections.titles(it.body) }.groupingBy { it.trim() }.eachCount().entries.sortedByDescending { it.value }.map { it.key } }
    LifeTheme(Sec.JOURNAL) { LifeSheet("New section", onDismiss) {
        Text("Each section is its own tab at the top of the day. You can also type # Job on a line of its own.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { (used + listOf("Job", "Study", "Health", "Family", "Money", "Ideas", "Grateful for", "Tomorrow")).distinctBy { it.lowercase() }.filter { u -> have.none { it.equals(u, true) } }.take(12).forEach { Pill(it, false, sectionIcon(it)) { onAdd(it) } } }
        Field(name, { name = it }, "Another name")
        Button(enabled = name.isNotBlank(), onClick = { onAdd(name.trim().removePrefix("#").trim()) }, modifier = Modifier.fillMaxWidth()) { Text("Add section") }
    } }
}

// ---------------------------------------------------------------------------------------------------------------- writing

@Composable
private fun Writing(vm: AppViewModel, w: World, id: String, text: TextFieldValue, onText: (TextFieldValue) -> Unit, editing: Boolean, onEditing: (Boolean) -> Unit, title: String?, onTitle: (String) -> Unit, mood: Int, onMood: (Int) -> Unit, day: Long, onSection: (() -> Unit)?, onAi: ((String, Int) -> Unit)?, ln: LifeNav, section: String? = null) {
    val app = vm.app; val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val now by rememberUpdatedState(text); val put by rememberUpdatedState(onText)
    val dictation = remember { DictationState() }; var tick by remember { mutableIntStateOf(0) }; val focus = remember { FocusRequester() }; var ai by remember { mutableStateOf(false) }; var busy by remember { mutableStateOf("") }; val brain = remember { LifeAi(app) }; var questions by remember { mutableStateOf<List<String>>(emptyList()) }
    fun insert(s: String) { val v = now; val at = v.selection.end.coerceIn(0, v.text.length); put(TextFieldValue(v.text.substring(0, at) + s + v.text.substring(at), TextRange(at + s.length))) }
    fun line(s: String) { val v = now; insert((if (v.text.isBlank() || v.text.substring(0, v.selection.end.coerceAtMost(v.text.length)).endsWith("\n")) "" else "\n") + s) }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(12)) { uris -> vm.run { uris.forEach { u -> val src = Attachments.importImage(ctx, u); line("![]($src)\n") } } }
    fun think(what: String, block: suspend () -> Unit) { busy = what; ai = false; scope.launch { runCatching { block() }.onFailure { vm.toast(it.message ?: "The AI did not answer") }; busy = "" } }
    LaunchedEffect(editing) { if (editing) { delay(60); runCatching { focus.requestFocus() } } }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp)) {
            if (title != null) {
                Spacer(Modifier.height(6.dp)); MoodRow(mood, 38.dp, onMood); Spacer(Modifier.height(10.dp))
                val ts = MaterialTheme.typography.headlineSmall.copy(fontFamily = Serif, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                BasicTextField(title, onTitle, Modifier.fillMaxWidth().semantics { contentDescription = "Title" }, textStyle = ts, singleLine = true, cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), decorationBox = { inner -> Box { if (title.isEmpty()) Text("Title", style = ts, color = MaterialTheme.colorScheme.outline); inner() } })
                Spacer(Modifier.height(8.dp))
            }
            questions.forEach { q -> Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)).clickable { line("\n**$q**\n"); questions = questions - q; onEditing(true) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(18.dp)); Text(q, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium) } }
            val body = MaterialTheme.typography.bodyLarge.copy(fontFamily = Serif, fontSize = 18.sp, lineHeight = 28.sp, color = MaterialTheme.colorScheme.onSurface)
            if (editing) BasicTextField(text, { v -> put(ListContinue.apply(now, v) ?: v) }, Modifier.fillMaxWidth().heightIn(min = 260.dp).focusRequester(focus).semantics { contentDescription = "Journal text" }, textStyle = body, cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), decorationBox = { inner -> Box { if (text.text.isEmpty()) Text(if (section == null) "What happened today?\n\n# Job on its own line makes a tab.\n@Name brings in a person." else "Write about $section", style = body, color = MaterialTheme.colorScheme.outline); inner() } })
            else Box(Modifier.fillMaxWidth().heightIn(min = 220.dp).clickable(onClickLabel = "Write") { onEditing(true) }) {
                if (text.text.isBlank()) Text(if (section == null) "Tap to write, or tap the microphone and talk." else "Tap to write about $section.", style = body, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else MarkdownView(text.text, textStyle = body, onToggle = { n -> val l = text.text.lines().toMutableList(); if (n in l.indices) { l[n] = if (Regex("\\[[xX]]").containsMatchIn(l[n])) l[n].replaceFirst(Regex("\\[[xX]]"), "[ ]") else l[n].replaceFirst("[ ]", "[x]"); put(TextFieldValue(l.joinToString("\n"), text.selection)) } })
            }
            if (section == null) RecordingList(vm, "life-$id", tick) { line(it) }
            Spacer(Modifier.height(24.dp))
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) { Column(Modifier.navigationBarsPadding()) {
            if (editing) MentionBar(text.text, text.selection.end, Modifier.fillMaxWidth()) { t, c -> put(TextFieldValue(t, TextRange(c))) }
            if (dictation.listening || dictation.partial.isNotBlank()) Text(dictation.partial.ifBlank { "Listening" }, Modifier.padding(20.dp, 6.dp, 20.dp, 0.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            if (busy.isNotBlank()) Row(Modifier.padding(20.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Text("  $busy", style = MaterialTheme.typography.bodySmall) }
            Row(Modifier.fillMaxWidth().padding(8.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    // What is said is written down and the sound itself is kept with the entry.
                    MicButton(dictation, { vm.toast(it) }, recordTo = { Recordings.newFile(app, "life-$id").also { tick++ } }) { p -> val v = now; insertPhrase(v.text, v.selection.end, p).let { (t, c) -> put(TextFieldValue(t, TextRange(c))) } }
                    IconButton(onClick = { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Icon(Icons.Outlined.AddPhotoAlternate, "Add photos") }
                    IconButton(onClick = { onEditing(true); val v = now.text.take(now.selection.end); insert((if (v.isEmpty() || v.last().isWhitespace()) "" else " ") + "@") }) { Icon(Icons.Outlined.AlternateEmail, "Mention a person") }
                    if (onSection != null) IconButton(onClick = onSection) { Icon(Icons.Outlined.Tag, "New section") }
                    IconButton(onClick = { onEditing(true); line("- [ ] ") }) { Icon(Icons.Outlined.CheckBox, "Checklist") }
                    if (brain.ready) Box {
                        IconButton(onClick = { ai = true }) { Icon(Icons.Outlined.AutoAwesome, "AI") }
                        DropdownMenu(ai, { ai = false }) {
                            DropdownMenuItem(text = { Text("Ask me about today") }, onClick = { think("Reading your day") { questions = brain.reflect(w, day) } })
                            if (section == null) DropdownMenuItem(text = { Text("Draft it from the day") }, onClick = { think("Writing a draft") { line("\n" + brain.draftDay(w, day)) } })
                            if (text.text.isNotBlank()) DropdownMenuItem(text = { Text("Tidy the text") }, onClick = { think("Tidying") { val before = text.text; val t = brain.tidy(before); if (now.text == before && t.isNotBlank()) put(TextFieldValue(t, TextRange(t.length))) else vm.toast("The text changed meanwhile, so it was left alone") } })
                            if (onAi != null && text.text.isNotBlank()) DropdownMenuItem(text = { Text("Suggest title and mood") }, onClick = { think("Thinking") { brain.titleAndMood(text.text).let { (t, m) -> onAi(t, m) } } })
                        }
                    }
                }
                val n = LifeDay.words(text.text); if (n > 0) Text("$n", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (editing) FilledTonalButton(onClick = { onEditing(false) }) { Text("Done") } else FilledIconButton(onClick = { onEditing(true) }) { Icon(Icons.Outlined.Edit, "Write") }
            }
        } }
    }
}

/** The sound of what was said for this entry: play it, write it out again, or send it to the recycle bin. */
@Composable
fun RecordingList(vm: AppViewModel, owner: String, tick: Int, onText: (String) -> Unit) {
    val app = vm.app; var files by remember { mutableStateOf<List<File>>(emptyList()) }; var reload by remember { mutableIntStateOf(0) }; var playing by remember { mutableStateOf<File?>(null) }; var at by remember { mutableFloatStateOf(0f) }; var writing by remember { mutableStateOf<File?>(null) }; val player = remember { arrayOfNulls<MediaPlayer>(1) }; val scope = rememberCoroutineScope()
    // A recording is still growing while someone speaks, so the list is read again a few times after it starts.
    LaunchedEffect(tick, reload) { repeat(if (tick > 0) 40 else 1) { files = Recordings.list(app, owner); delay(3000) } }
    LaunchedEffect(playing) { while (playing != null) { player[0]?.let { runCatching { at = it.currentPosition.toFloat() / it.duration.coerceAtLeast(1) } }; delay(200) } }
    DisposableEffect(Unit) { onDispose { player[0]?.release(); player[0] = null } }
    if (files.isEmpty()) return
    Label("Recordings", Modifier.padding(top = 18.dp, bottom = 4.dp))
    files.forEach { f -> val s = Recordings.seconds(f); val on = playing == f
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledIconButton(onClick = { player[0]?.release(); player[0] = null; at = 0f; if (on) playing = null else runCatching { player[0] = MediaPlayer().apply { setDataSource(f.path); prepare(); setOnCompletionListener { playing = null }; start() }; playing = f }.onFailure { vm.toast("The recording could not be played") } }) { Icon(if (on) Icons.Outlined.Stop else Icons.Outlined.PlayArrow, if (on) "Stop" else "Play recording") }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) { Wave(f, if (on) at else 0f); Text("${s / 60}:${"%02d".format(s % 60)}" + (f.name.drop(9).take(4).takeIf { it.all { c -> c.isDigit() } && it.length == 4 }?.let { "  \u00b7  ${it.take(2)}:${it.drop(2)}" } ?: "") + if (writing == f) "  \u00b7  writing it out" else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            IconButton(enabled = writing == null, onClick = { if (dictationBlocker(app) != null) vm.toast("Set up Whisper in Voice settings to write out recordings") else { writing = f; scope.launch { val out = StringBuilder(); runCatching { Recordings.transcribe(app, f, {}) { out.append(it).append(' ') } }.onFailure { vm.toast(it.message ?: "Whisper failed") }; writing = null; if (out.isNotBlank()) onText(out.toString().trim()) else vm.toast("No speech was found in it") } } }) { Icon(Icons.Outlined.Notes, "Write it out") }
            DeleteIcon("this recording", "Delete recording") { player[0]?.release(); player[0] = null; playing = null; vm.run { Bin.recording(app, f); reload++ } }
        }
    }
}

/** The loudness of a recording through its length. */
@Composable
private fun Wave(f: File, at: Float) {
    val bars by produceState(FloatArray(0), f, f.length()) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { val s = Recordings.read(f); val n = 48; val k = (s.size / n).coerceAtLeast(1); FloatArray(n) { i -> var m = 0f; var j = i * k; while (j < minOf(s.size, (i + 1) * k)) { m = maxOf(m, kotlin.math.abs(s[j])); j += 16 }; m } }.getOrDefault(FloatArray(0)) } }
    val c = MaterialTheme.colorScheme.primary; val t = MaterialTheme.colorScheme.outlineVariant
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(26.dp)) { val top = bars.maxOrNull()?.coerceAtLeast(0.02f) ?: 1f; val slot = size.width / 48; bars.forEachIndexed { i, v -> val h = (v / top * size.height).coerceAtLeast(2.dp.toPx()); drawRoundRect(if (i / 48f < at) c else t, androidx.compose.ui.geometry.Offset(slot * i, (size.height - h) / 2), androidx.compose.ui.geometry.Size(slot * 0.6f, h), androidx.compose.ui.geometry.CornerRadius(slot)) } }
}

// ---------------------------------------------------------------------------------------------------------------- the day at a glance

@Composable
fun Photo(src: String, modifier: Modifier = Modifier, max: Int = 600, onClick: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val b by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, src) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { Attachments.load(ctx, src, max)?.asImageBitmap() }.getOrNull() } }
    Box(modifier.clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).let { if (onClick != null) it.clickable(onClickLabel = "Open photo") { onClick() } else it }) { b?.let { androidx.compose.foundation.Image(it, "Photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
}

/** Everything the app knows about a day, in the order you would tell it. Parts with nothing in them are left out. */
fun LazyListScope.dayView(vm: AppViewModel, w: World, f: DayFacts, ln: LifeNav, onEntry: () -> Unit, onSection: (String) -> Unit, report: Boolean = false) {
    val start = LocalDate.ofEpochDay(f.day).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(); val today = LifeLogic.today()
    item(key = "dial") { LCard {
        if (f.off != null) OffTag(f.off, Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp))
        Box(Modifier.fillMaxWidth(), Alignment.Center) { DayDial(f.blocks, start, size = 250.dp, now = if (f.day == today) System.currentTimeMillis() else null) {
            if (f.mood > 0) MoodFace(f.mood, size = 38.dp)
            Counting(f.focusMs / 60000.0, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)) { LifeLogic.span((it * 60_000).toLong()) }
            Text(if (f.sessions > 0) "studied in ${f.sessions} session${if (f.sessions == 1) "" else "s"}" else "studied", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } }
        // The report has these numbers in its head already.
        if (!report) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Stat(LifeLogic.money(f.spent), "spent", Modifier.weight(1f), Icons.Outlined.Payments, Sec.MONEY.color()); Stat("${f.reviews}", "cards" + (f.recall?.let { ", $it% kept" } ?: ""), Modifier.weight(1f), Icons.Outlined.Style, Sec.QUOTES.color()); Stat("${f.studyDone.size + f.tasks.count { it.flag }}", "tasks done", Modifier.weight(1f), Icons.Outlined.TaskAlt, Sec.CALENDAR.color()) }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Stat("${f.events.size}", if (f.events.size == 1) "event" else "events", Modifier.weight(1f), Icons.Outlined.Event, Sec.CALENDAR.color()); Stat("${f.quotes.size}", if (f.quotes.size == 1) "quote added" else "quotes added", Modifier.weight(1f), Icons.Outlined.FormatQuote, Sec.QUOTES.color()); Stat("${f.people.size}", if (f.people.size == 1) "person" else "people", Modifier.weight(1f), Icons.Outlined.People, Sec.PEOPLE.color()) }
        }
    } }
    if (report || LifeLogic.today() >= f.day) item(key = "story") { val ai = remember { LifeAi(vm.app) }; if (!f.empty) AiCard("The story of the day", "Tell me my day", vm, f.day, "story:${f.day}:${f.day}") { ai.story(w, f.day, f.day, it) } }
    f.birthdays.forEach { p -> item(key = "bd${p.id}") { LCard(color = Sec.PEOPLE.color().copy(alpha = 0.16f), onClick = { ln.person(p.id) }) { Line("${p.title}'s birthday", LifeLogic.birthday(p)?.third?.let { y -> "Turns ${LocalDate.ofEpochDay(f.day).year - y}" } ?: "Say something kind", lead = { Avatar(p.title, p.ref, 48.dp) }, end = { Icon(Icons.Outlined.Cake, null, tint = Sec.PEOPLE.color()) }) } } }
    if (!report) item(key = "entry") { val j = f.journals.firstOrNull()
        LCard(onClick = onEntry) {
            CardHead(j?.title?.ifBlank { null } ?: "Journal", Icons.Outlined.AutoStories, Sec.JOURNAL.color(), if (j == null) "Write" else "Open", onEntry)
            if (j == null) Text("Nothing written yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else {
                val parts = Sections.split(j.body); parts.firstOrNull { it.title == null }?.let { app.focusproject.ui.MentionText(it.text.replace(Regex("""!\[[^]]*]\([^)]*\)"""), "").trim(), style = MaterialTheme.typography.bodyLarge.copy(fontFamily = Serif, lineHeight = 26.sp), maxLines = 7) }
                val t = parts.mapNotNull { it.title }; if (t.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { t.forEach { s -> Pill(s, false, sectionIcon(s)) { onSection(s) } } }
            }
        }
        f.journals.drop(1).forEach { o -> LCard(onClick = { ln.go("life/day/${f.day}?tab=entry&entry=${o.id}") }) { CardHead(o.title.ifBlank { "Another entry" }, Icons.Outlined.AutoStories, Sec.JOURNAL.color()); Text(o.body.take(200), fontFamily = Serif, maxLines = 4, overflow = TextOverflow.Ellipsis) } }
    }
    val photos = f.journals.flatMap { Attachments.inText(it.body) } + f.notes.flatMap { Attachments.inText(it.body) }
    if (photos.isNotEmpty()) item(key = "photos") { val ctx = LocalContext.current; Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(16.dp, 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { photos.forEach { p -> Photo(p, Modifier.size(150.dp)) { app.focusproject.ui.openAttachment(ctx, p, "Photo", true) } } } }
    if (f.people.isNotEmpty()) item(key = "people") { LCard { CardHead("People of the day", Icons.Outlined.People, Sec.PEOPLE.color()); Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) { f.people.forEach { p -> Column(Modifier.width(64.dp).press { ln.person(p.id) }, horizontalAlignment = Alignment.CenterHorizontally) { Avatar(p.title, p.ref, 54.dp); Text(p.title.substringBefore(' '), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) } } } } }
    if (f.events.isNotEmpty() || f.tasks.isNotEmpty() || f.bills.isNotEmpty() || !report) item(key = "plans") { LCard {
        CardHead("Plans", Icons.Outlined.Event, Sec.CALENDAR.color(), "Add") { ln.create(LifeKind.EVENT, f.day) }
        if (f.events.isEmpty() && f.tasks.isEmpty() && f.bills.isEmpty()) Text("Nothing was planned.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        f.events.forEach { e -> Line(e.title, listOf(e.at?.let { clockOf(it) + if (e.amount > 0) ", ${LifeLogic.span((e.amount * 60_000).toLong())}" else "" } ?: "All day", e.body).filter { it.isNotBlank() }.joinToString("  \u00b7  "), Icons.Outlined.Event, Color(TimeBlocks.EVENT_COLORS[(e.tag.toIntOrNull() ?: 0).mod(TimeBlocks.EVENT_COLORS.size)])) { ln.edit(e.id) } }
        f.tasks.forEach { t -> Line(t.title, t.at?.let { clockOf(it) } ?: "", strike = t.flag, lead = { TickBox(t, vm) }) { ln.edit(t.id) } }
        f.bills.forEach { b -> Line(b.title, if (b.kind == LifeKind.SUBSCRIPTION) "Renews" else if (b.flag) "Income due" else "Bill due", kindIcon(b.kind), Sec.MONEY.color(), trailing = LifeLogic.money(b.amount)) { ln.edit(b.id) } }
    } }
    if (f.focusMs > 0 || f.studyDone.isNotEmpty() || f.studyDue.isNotEmpty() || f.reviews > 0) item(key = "study") { LCard {
        CardHead("Study", Icons.Outlined.School, Sec.CALENDAR.color(), "Stats") { ln.openMain("stats") }
        val top = f.byTask.firstOrNull()?.second ?: 1L
        f.byTask.take(8).forEach { (id, ms) -> val r = w.segments.firstOrNull { it.taskId == id }; val c = r?.let { Color(TimeBlocks.colorOf(it, w)) } ?: MaterialTheme.colorScheme.primary
            Column(Modifier.fillMaxWidth().clickable { ln.openMain("task/$id") }.padding(vertical = 6.dp)) { Row { Text(w.tasks[id]?.title ?: "Focus", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis); Text(LifeLogic.span(ms), fontWeight = FontWeight.Medium) }; Text(w.projects[r?.projectId]?.name.orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.height(4.dp)); Meter(ms.toFloat() / top, c, height = 6.dp) } }
        if (f.reviews > 0) Line("${f.reviews} flashcard${if (f.reviews == 1) "" else "s"}", "${f.remembered} remembered" + if (f.reviewMs > 60_000) ", in ${LifeLogic.span(f.reviewMs)}" else "", lead = { Ring((f.recall ?: 0) / 100f, size = 46.dp, stroke = 5.dp, color = Sec.QUOTES.color()) { Text("${f.recall}", style = MaterialTheme.typography.labelMedium) } }) { ln.openMain("card_stats") }
        f.studyDone.forEach { t -> Line(t.title, "Finished", Icons.Outlined.CheckCircle, GOOD) { ln.openMain("task/${t.id}") } }
        f.studyDue.forEach { t -> Line(t.title, "Was due", Icons.Outlined.Schedule, Sec.QUOTES.color()) { ln.openMain("task/${t.id}") } }
    } }
    if (f.tx.isNotEmpty() || !report) item(key = "money") { LCard {
        CardHead("Money", Icons.Outlined.Payments, Sec.MONEY.color(), "Add") { ln.tx(day = f.day) }
        if (f.tx.isEmpty()) Text(if (f.day == today) "Nothing spent so far." else "Nothing spent.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        val colors = rememberCategoryColors(w); val sl = slicesOf(w, f.tx, colors, otherColor()); if (sl.size > 1) { Spacer(Modifier.height(8.dp)); StackBar(sl); Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { sl.forEach { Key("${it.label} ${LifeLogic.money(it.value)}", it.color) } } }
        f.tx.forEach { t -> TxRow(t, w) { ln.tx(t.id) } }
        if (f.avoidable > 0 || f.wastage > 0) Text(listOfNotNull("${LifeLogic.money(f.avoidable)} avoidable".takeIf { f.avoidable > 0 }, "${LifeLogic.money(f.wastage)} wasted".takeIf { f.wastage > 0 }).joinToString(", "), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } }
    if (f.tracks.isNotEmpty() || f.slips.isNotEmpty() || f.warLogs.isNotEmpty()) item(key = "habits") { LCard {
        CardHead("Habits", Icons.Outlined.Shield, Sec.HABITS.color())
        f.tracks.groupBy { it.ref }.forEach { (ref, l) -> val t = w.items.firstOrNull { it.id == ref }; Line(l.first().title, l.mapNotNull { it.body.takeIf { b -> b.isNotBlank() } }.joinToString("; "), t?.let { trackerIcon(it) } ?: Icons.Outlined.Insights, Sec.HABITS.color(), trailing = t?.let { LifeLogic.trackerValue(it, LifeLogic.dayValue(it, l)) } ?: LifeLogic.money(l.sumOf { it.amount })) { ref?.let { ln.go("life/tracker/$it") } } }
        f.warLogs.forEach { l -> Line(l.title, warWord(l) + l.body.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty(), Icons.Outlined.Shield, warColor(l)) { l.ref?.let { ln.go("life/war/$it") } } }
        f.slips.forEach { s -> Line(s.title, "Slip" + s.body.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty(), Icons.Outlined.HeartBroken, BAD) { s.ref?.let { ln.go("life/war/$it") } } }
    } }
    if (f.quotes.isNotEmpty()) item(key = "quotes") { f.quotes.forEach { q -> QuoteCard(q) { ln.edit(q.id) } } }
    if (f.books.isNotEmpty() || f.finds.isNotEmpty() || f.notes.isNotEmpty() || f.mistakes.isNotEmpty() || f.listDone.isNotEmpty()) item(key = "kept") { LCard {
        CardHead("Kept and learned", Icons.Outlined.BookmarkBorder, Sec.JOURNAL.color())
        f.books.forEach { b -> Line(b.title, if (b.tag == "DONE") "Finished the book" else "Added the book", kindIcon(LifeKind.BOOK), Sec.JOURNAL.color()) { ln.edit(b.id) } }
        f.finds.forEach { b -> Line(b.title, listOf("Saved", b.tag).filter { it.isNotBlank() }.joinToString("  \u00b7  "), kindIcon(LifeKind.FIND), Sec.JOURNAL.color()) { ln.edit(b.id) } }
        f.notes.take(8).forEach { n -> Line(n.title.ifBlank { n.body.take(50).ifBlank { "Untitled note" } }, "Wrote a note", kindIcon("note"), Sec.CALENDAR.color()) { ln.openMain("note/${n.id}") } }
        f.mistakes.take(6).forEach { m -> Line(m.title.ifBlank { "A mistake" }, "Logged a mistake to learn from", Icons.Outlined.Lightbulb, Sec.QUOTES.color()) { ln.openMain("mistake/${m.id}") } }
        if (f.listDone.isNotEmpty()) Line("${f.listDone.size} list item${if (f.listDone.size == 1) "" else "s"} ticked", f.listDone.joinToString { it.title }, Icons.Outlined.Checklist, Sec.JOURNAL.color()) { ln.go("life/journal?tab=lists") }
    } }
    if (f.memories.isNotEmpty() && !report) item(key = "mem") { LCard { CardHead("On this day", Icons.Outlined.History, Sec.JOURNAL.color()); f.memories.take(5).forEach { m -> Column(Modifier.fillMaxWidth().clickable { ln.day(m.day!!) }.padding(vertical = 6.dp)) { Text("${LifeLogic.date(m.day!!).year}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary); Text(m.body.take(240), fontFamily = Serif, maxLines = 4, overflow = TextOverflow.Ellipsis) } } } }
    if (!report && !f.empty) item(key = "facts") { val focusMin = f.focusMs / 60000; val s = LifeDay.build(w.items, w.tx, f.day); val line = LifeDay.line(s, focusMin)
        if (line.isNotBlank() && f.journals.none { line in it.body }) TextButton(onClick = { vm.run { val j = f.journals.firstOrNull() ?: LifeItem(kind = LifeKind.JOURNAL, day = f.day); vm.app.life.put(j.copy(body = (j.body.trimEnd() + "\n\n" + line).trim())); vm.toast("Added to the entry") } }, Modifier.padding(horizontal = 16.dp)) { Text("Add the day's facts to the entry") } }
}

fun warWord(l: LifeItem) = when (l.tag) { "URGE" -> "Urge" + (if (l.amount > 0) " ${l.amount.toInt()}/5" else ""); "WIN" -> "Win"; else -> "Note" }
@Composable fun warColor(l: LifeItem) = when (l.tag) { "URGE" -> Sec.QUOTES.color(); "WIN" -> GOOD; else -> Sec.HABITS.color() }
