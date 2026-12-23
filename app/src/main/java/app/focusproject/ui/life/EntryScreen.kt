package app.focusproject.ui.life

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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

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
    var from by remember { mutableIntStateOf(0) }
    key(day) { Entry(vm, nav, day, from, tab, { tab = it }, voice, { voice = false }) { from = it.compareTo(day); day = it; if (tab.startsWith("s:")) tab = "all" } }
}

/** What is before the text being shown, that text, and what is after it: the whole entry, or one section with the rest held aside. */
private fun frame(body: String, tab: String): Triple<String, String, String> {
    val s = tab.takeIf { it.startsWith("s:") }?.removePrefix("s:")?.toIntOrNull()?.let { LifeSections.of(body).getOrNull(it) } ?: return Triple("", body, "")
    val raw = body.substring(s.start, s.end); val head = if (s.title.isEmpty()) "" else raw.substringBefore('\n') + "\n"
    return Triple(body.substring(0, s.start) + head, LifeSections.text(body, s), if (s.end >= body.length) "" else "\n\n" + body.substring(s.end))
}

/** Kept over a rotation, unless it is too long for that: then it is read again from the database, where it was just saved. */
private val Draft = Saver<MutableState<String>, String>({ it.value.takeIf { t -> t.length < 60_000 } }, { mutableStateOf(it) })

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

    // What is on screen, and what it was when last saved.
    val text = rememberSaveable(saver = Draft) { mutableStateOf(item?.body ?: "") }
    var body by text
    var base by rememberSaveable(saver = Draft) { mutableStateOf(item?.body ?: "") }
    val doc = remember(tab) { EntryDoc(Snapshot.withoutReadObservation { frame(body, tab).second }) }
    val around = remember(tab) { Snapshot.withoutReadObservation { frame(body, tab) }.let { arrayOf(it.first, it.third) } }
    /** The text changed from outside the boxes. */
    fun replaceAll(t: String) { body = t; val (a, b, c) = frame(t, tab); around[0] = a; around[1] = c; doc.load(b) }
    fun written() { body = around[0] + doc.text() + around[1] }
    // Texts this screen saved: when one of them comes back from the database it is not news.
    val sent = remember { java.util.Collections.synchronizedList(mutableListOf<String>()) }
    LaunchedEffect(item?.body) {
        val t = item?.body ?: return@LaunchedEffect
        if (t == base || t in sent) return@LaunchedEffect
        if (body == base) replaceAll(t) else if (t.startsWith(base)) replaceAll(body.trimEnd() + t.removePrefix(base))
        base = t
    }
    /** Hands the text over for saving; what the boxes started from moves on at once, so two saves in a row add up right. */
    fun take(): Pair<String, String>? { val t = body; val b = base; if (t == b) return null; sent += t; base = t; return t to b }
    suspend fun save() { val (t, b) = take() ?: return; runCatching { life.saveEntryText(day, t, b) }.onFailure { base = b; vm.toast("The entry could not be saved: ${it.message}") }.onSuccess { if (it != t && body == t) { base = it; replaceAll(it) } } }
    LaunchedEffect(Unit) { snapshotFlow { body }.collectLatest { if (it != base) { delay(700); withContext(NonCancellable) { save() } } } }
    fun saveNow() { take()?.let { (t, b) -> app.appScope.launch { runCatching { life.saveEntryText(day, t, b) }.onFailure { vm.toast("The entry could not be saved: ${it.message}") } } } }

    // ---- recordings ----
    val dictation = remember { DictationState() }
    val recording = remember { java.util.concurrent.atomic.AtomicReference<File?>() }
    var tick by remember { mutableIntStateOf(0) }
    /** The recording goes under the words that were just dictated. */
    fun attachRecording() { val f = recording.getAndSet(null) ?: return; tick++; if (f.isFile && f.length() > 24_000) { doc.attach(listOf(LifeText.soundLine(f.name, "Recording, " + java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")))), focus = false); written() } }
    LaunchedEffect(dictation.listening) { if (!dictation.listening) attachRecording() }
    val sounds = rememberSounds()
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { saveNow() }
    DisposableEffect(Unit) { onDispose { attachRecording(); saveNow() } }

    val sections by remember { derivedStateOf { LifeSections.of(body) } }
    LaunchedEffect(tab, sections.size) { val i = tab.removePrefix("s:").toIntOrNull().takeIf { tab.startsWith("s:") }
        if (tab != "overview" && tab != "all" && (i == null || i >= sections.size)) sections.indexOfFirst { it.title.equals(tab, true) }.let { onTab(if (it >= 0) "s:$it" else "all") } }

    var reading by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }; var aiMenu by remember { mutableStateOf(false) }; var templateMenu by remember { mutableStateOf(false) }; var photoMenu by remember { mutableStateOf(false) }
    var choose by remember { mutableStateOf(false) }; var newSection by remember { mutableStateOf(false) }; var delete by remember { mutableStateOf(false) }
    var pickDay by remember { mutableStateOf(false) }; var move by remember { mutableStateOf(false) }; var markOff by remember { mutableStateOf(false) }; var feel by remember { mutableStateOf(false) }
    var proposal by remember { mutableStateOf<Pair<String, String>?>(null) }
    var reflection by remember { mutableStateOf<LifeAi.Reflection?>(null) }
    var show by remember { mutableStateOf<Pair<List<LifeItem>, Int>?>(null) }
    var photoAt by remember { mutableStateOf<Pair<EntryDoc.Pictures, Int>?>(null) }
    var soundAt by remember { mutableStateOf<Pair<EntryDoc.Sound?, File?>?>(null) }
    var smaller by remember { mutableStateOf<Pair<String, File?>?>(null) }
    var writing by remember { mutableStateOf<Pair<String, Float>?>(null) }
    val job = rememberAiJob(vm)

    // ---- photos ----
    val photos = remember(items, day) { items.filter { it.kind == LifeKind.PHOTO && it.day == day } }; val byUrl = remember(photos) { photos.associateBy { it.url } }
    val placed by remember { derivedStateOf { LifeText.pictures(body).toSet() } }; val heard by remember { derivedStateOf { LifeText.sounds(body).map { LifeText.stem(it) }.toSet() } }
    var adding by remember { mutableIntStateOf(0) }
    fun addPhotos(uris: List<android.net.Uri>) {
        if (uris.isEmpty()) return
        val at = doc.words; val into = doc; adding += uris.size
        vm.run { try {
            val got = uris.mapNotNull { u -> try { Attachments.importMedia(context, u) } catch (e: CancellationException) { throw e } catch (e: Throwable) { vm.toast(e.message ?: "A photo could not be added"); null } }
            got.forEach { life.put(LifeItem(kind = LifeKind.PHOTO, url = it.src, day = day, at = it.at)) }
            into.attach(got.map { LifeText.pictureLine(it.src) }, at); written()
        } finally { adding -= uris.size } }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { addPhotos(it) }
    var shot by rememberSaveable { mutableStateOf("") }
    fun taken(ok: Boolean) { val f = File(shot); if (ok && f.length() > 0) addPhotos(listOf(FileProvider.getUriForFile(context, context.packageName + ".exports", f))); shot = "" }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken(it) }
    val film = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()) { taken(it) }
    fun shoot(video: Boolean) { runCatching { val f = Attachments.forCamera(context, if (video) "mp4" else "jpg"); shot = f.path; val u = FileProvider.getUriForFile(context, context.packageName + ".exports", f); if (video) film.launch(u) else camera.launch(u) }.onFailure { vm.toast("No camera app answered") } }
    fun photoOf(p: Pair<String, String>) = byUrl[p.first] ?: LifeItem(id = "", kind = LifeKind.PHOTO, url = p.first, title = p.second, day = day)
    fun captioned(p: Pair<String, String>) = p.first to (byUrl[p.first]?.title?.takeIf { it.isNotBlank() } ?: p.second)

    fun insert(t: String) { val w = doc.words; val v = w.value; val c = v.selection.end.coerceIn(0, v.text.length); w.value = TextFieldValue(v.text.substring(0, c) + t + v.text.substring(c), TextRange(c + t.length)); written(); doc.wanted = w }
    fun phrase(p: String) { val w = doc.words; val (t, c) = insertPhrase(w.value.text, w.value.selection.end.coerceIn(0, w.value.text.length), p); w.value = TextFieldValue(t, TextRange(c)); written(); if (tab == "overview") onTab("all") }
    fun append(t: String) { replaceAll((body.trimEnd() + "\n\n" + t).trimStart()) }

    val title = LifeLogic.dayLabel(day)
    LifeScaffold(title, nav, onTitle = { pickDay = true }, actions = {
        if (tab != "overview") IconButton(onClick = { reading = !reading; if (reading) focus.clearFocus() }) { Icon(if (reading) Icons.Outlined.Edit else Icons.Outlined.MenuBook, if (reading) "Write" else "Read") }
        Box { IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Entry menu") }
            DropdownMenu(menu, { menu = false }) {
                @Composable fun entry(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, go: () -> Unit) = DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(icon, null) }, onClick = { menu = false; go() })
                entry(if (item?.flag == true) "Remove from favourites" else "Add to favourites", if (item?.flag == true) Icons.Outlined.Star else Icons.Outlined.StarBorder) { vm.run { life.editEntry(day) { it.copy(flag = !it.flag) } } }
                if (item != null || photos.isNotEmpty()) entry("Move to another date", Icons.Outlined.EditCalendar) { move = true }
                entry(if (offHere == null) "Mark as day off" else "Day off: $offHere", Icons.Outlined.BeachAccess) { markOff = true }
                entry("Report of this day", Icons.Outlined.Assessment) { nav.navigate("life/report?day=$day&kind=DAY") }
                if (body.isNotBlank()) entry("Share the text", Icons.Outlined.Share) { runCatching { context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, "$title\n\n" + LifeText.plain(body)), null)) } }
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
                if (tab == "overview") DayOverview(vm, nav, facts, items, day, { markOff = true }, { l, i -> show = l to i }) { onTab("all") }
                else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val at = tab.removePrefix("s:").toIntOrNull()?.let { sections.getOrNull(it) }
                        if (sections.any { it.title.isNotBlank() }) Row(Modifier.clip(RoundedCornerShape(12.dp)).clickable { choose = true }.padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(at?.let { it.title.ifBlank { "Start" } } ?: "Whole entry", style = MaterialTheme.typography.titleSmall, color = LifeArea.JOURNAL.ink, maxLines = 1, overflow = TextOverflow.Ellipsis); Icon(Icons.Outlined.ArrowDropDown, "Choose a section", tint = LifeArea.JOURNAL.ink)
                        }
                        Spacer(Modifier.weight(1f)); Words { body }
                        if (prefs.journalMood) { val m = item?.amount?.toInt()?.coerceIn(0, 5) ?: 0; IconButton(onClick = { feel = !feel }) { Icon(moodIcons[m], if (m > 0) "Mood: ${LifeLogic.moodWords[m]}" else "How was the day?", tint = if (m > 0) LifeArea.JOURNAL.color else MaterialTheme.colorScheme.onSurfaceVariant) } }
                    }
                    AnimatedVisibility(feel) { Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp), contentAlignment = Alignment.CenterEnd) { MoodRow(item?.amount?.toInt() ?: 0) { m -> feel = false; vm.run { life.editEntry(day) { it.copy(amount = m.toDouble()) } } } } }
                    if (prefs.journalFacts && !typing) facts?.let { f -> dayLine(f.copy(off = offHere), cash(f.life.spent)).takeIf { it.isNotBlank() }?.let { Text(it, Modifier.fillMaxWidth().clickable { onTab("overview") }.padding(horizontal = 20.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium, color = LifeArea.JOURNAL.ink) } }

                    doc.pieces.forEachIndexed { i, piece -> key(piece.id) { when (piece) {
                        is EntryDoc.Words -> if (reading) { if (piece.value.text.isNotBlank()) Box(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) { PeopleLinks(nav) { MarkdownView(mentionMarkdown(piece.value.text, people), onTag = { nav.navigate("life/journal?tab=Entries&q=%23$it") }) } } }
                            else WordsBox(piece, doc, people, if (i == 0) "entry" else "entry$i", last = i == doc.pieces.lastIndex, onChange = ::written)
                        is EntryDoc.Pictures -> PictureSet(remember(piece.items, byUrl) { piece.items.map(::captioned) }, onMenu = if (reading) null else ({ photoAt = piece to it })) { n -> show = piece.items.map(::photoOf) to n }
                        is EntryDoc.Sound -> { val f = dayRecording(day, piece.file, tick + if (writing == null) 0 else 1); SoundLine(f, piece.name, sounds, Modifier.padding(horizontal = 20.dp), progress = writing?.takeIf { it.first == piece.file }?.second, onMenu = { soundAt = piece to f }, onError = { vm.toast(it) }) }
                    } } }
                    if (adding > 0) Row(Modifier.padding(20.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Text("  Adding ${if (adding == 1) "it" else "$adding"}", style = MaterialTheme.typography.bodyMedium) }

                    // What belongs to the day without a place in the text: added elsewhere, or by an older version.
                    val loose = if (tab == "all") photos.filter { it.url !in placed } else emptyList()
                    val left = remember(day, tick, heard, tab, dictation.listening) { if (tab == "all" && !dictation.listening) Recordings.list(app, journalAudio(day)).filter { it.nameWithoutExtension !in heard } else emptyList() }
                    if (loose.isNotEmpty() || left.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Also from this day", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (!reading) TextButton(onClick = { doc.attach(left.reversed().map { LifeText.soundLine(it.name, "Recording, " + soundTime(it)) } + loose.map { LifeText.pictureLine(it.url, it.title) }); written() }) { Text("Put at the cursor") }
                        }
                        if (loose.isNotEmpty()) PictureSet(loose.map { it.url to it.title }) { n -> show = loose to n }
                        left.forEach { f -> SoundLine(f, "Recording, " + soundTime(f), sounds, Modifier.padding(horizontal = 20.dp), onMenu = { soundAt = null to f }, onError = { vm.toast(it) }) }
                    }
                    if (!reading) Spacer(Modifier.fillMaxWidth().height(160.dp).clickable(remember { MutableInteractionSource() }, null) { (doc.pieces.last { it is EntryDoc.Words } as EntryDoc.Words).let { w -> doc.active = w.id; doc.wanted = w } }) else Gap(60)
                }
            }
            if (tab != "overview") {
                val offer = if (reading) null else mentionOffer(doc.words.value, people, items) { doc.words.value = it; written() }
                if (offer != null) Box(Modifier.padding(horizontal = 12.dp)) { offer() } else Strangers({ body }, people) { n -> vm.run { life.personNamed(n) } }
                if (dictation.partial.isNotBlank()) Text(dictation.partial, Modifier.padding(horizontal = 16.dp, vertical = 2.dp), style = MaterialTheme.typography.bodySmall, maxLines = 2)
                Surface(tonalElevation = 2.dp) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        MicButton(dictation, { vm.toast(it) }, autoStart = voice, recordTo = { if (prefs.lifeKeepAudio) Recordings.newFile(app, journalAudio(day)).also { recording.set(it) } else null }) { voiceDone(); reading = false; phrase(it) }
                        Box { IconButton(onClick = { photoMenu = true }) { Icon(Icons.Outlined.AddPhotoAlternate, "Add photos") }
                            DropdownMenu(photoMenu, { photoMenu = false }) {
                                DropdownMenuItem(text = { Text("Photos and videos") }, leadingIcon = { Icon(Icons.Outlined.PhotoLibrary, null) }, onClick = { photoMenu = false; pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) })
                                DropdownMenuItem(text = { Text("Take a photo") }, leadingIcon = { Icon(Icons.Outlined.PhotoCamera, null) }, onClick = { photoMenu = false; shoot(false) })
                                DropdownMenuItem(text = { Text("Film") }, leadingIcon = { Icon(Icons.Outlined.Videocam, null) }, onClick = { photoMenu = false; shoot(true) })
                            } }
                        IconButton(onClick = { reading = false; val v = doc.words.value; insert(if (v.selection.end == 0 || v.text.getOrNull(v.selection.end - 1)?.isWhitespace() == true) "@" else " @") }) { Icon(Icons.Outlined.AlternateEmail, "Mention a person, a task or a project") }
                        IconButton(onClick = { reading = false; val v = doc.words.value; insert(if (v.text.isEmpty() || v.selection.end == 0 || v.text.getOrNull(v.selection.end - 1) == '\n') "- " else "\n- ") }) { Icon(Icons.Outlined.FormatListBulleted, "List") }
                        IconButton(onClick = { newSection = true }) { Icon(Icons.Outlined.Title, "New section") }
                        Box { IconButton(onClick = { templateMenu = true }) { Icon(Icons.Outlined.PostAdd, "Templates") }
                            DropdownMenu(templateMenu, { templateMenu = false }) {
                                facts?.let { f -> LifeDay.line(f.life, f.focusMin).takeIf { it.isNotBlank() && it !in body }?.let { l -> DropdownMenuItem(text = { Text("Add the day's facts") }, onClick = { templateMenu = false; append(l) }) } }
                                templates.forEach { (n, t) -> DropdownMenuItem(text = { Text(n) }, onClick = { templateMenu = false; onTab("all"); append(t) }) }
                            } }
                        if (job.busy) CircularProgressIndicator(Modifier.padding(14.dp).size(20.dp), strokeWidth = 2.dp) else Box { IconButton(onClick = { aiMenu = true }) { Icon(Icons.Outlined.AutoAwesome, "AI help with this entry") }
                            DropdownMenu(aiMenu, { aiMenu = false }) {
                                if (body.isNotBlank()) {
                                    DropdownMenuItem(text = { Text("Reflect on this day") }, onClick = { aiMenu = false; val f = facts; if (f != null) job.start { ai -> save(); reflection = ai.reflect(f.copy(life = f.life.copy(journal = (item ?: LifeItem(kind = LifeKind.JOURNAL, day = day)).copy(body = body)))) } })
                                    // Photos, recordings and links go to the AI as short marks and are put back in their places.
                                    DropdownMenuItem(text = { Text("Tidy the text") }, onClick = { aiMenu = false; job.start { ai -> val (t, kept) = LifeText.shield(body); proposal = "Tidied" to LifeText.unshield(ai.tidy(t), kept) } })
                                    DropdownMenuItem(text = { Text("Sort into sections") }, onClick = { aiMenu = false; job.start { ai -> val (t, kept) = LifeText.shield(body); proposal = "In sections" to LifeText.unshield(ai.sections(t, usedSections(items)), kept) } })
                                }
                                DropdownMenuItem(text = { Text("Draft from the day's data") }, onClick = { aiMenu = false; facts?.let { f -> job.start { ai -> proposal = "Draft" to ai.draft(f) } } })
                                DropdownMenuItem(text = { Text("Ask your life") }, onClick = { aiMenu = false; nav.navigate("life/ask") })
                            } }
                    }
                }
            }
        }
    }
    LaunchedEffect(doc.wanted) { doc.wanted?.let { w -> delay(60); runCatching { w.focus.requestFocus() }; doc.wanted = null } }

    if (choose) ChoiceSheet("Show", listOf(Choice("all", "Whole entry", "${LifeDay.words(body)} words", Icons.Outlined.Article, LifeArea.JOURNAL.color)) + sections.mapIndexed { i, s -> Choice("s:$i", s.title.ifBlank { "Start" }, "${LifeDay.words(LifeSections.text(body, s))} words") }, tab, { choose = false },
        footer = { EditRow(Icons.Outlined.Add, "New section", onClick = { choose = false; newSection = true }) }) { onTab(it) }
    if (newSection) {
        var name by remember { mutableStateOf("") }
        FormDialog("New section", canSave = name.isNotBlank(), confirm = "Add", onDismiss = { newSection = false }, onSave = { newSection = false; replaceAll(LifeSections.add(body, name)); onTab(name.trim()) }) {
            Field(name, { name = it }, "Name (Job, Family, Health)")
            val used = usedSections(items).filter { u -> sections.none { it.title.equals(u, true) } }
            if (used.isNotEmpty()) Chips(used.take(8).map { it to it }, name) { name = it }
            Text("The same as writing \"# Name\" on its own line.", style = MaterialTheme.typography.bodySmall)
        }
    }
    val full = remember(items) { items.mapNotNullTo(HashSet()) { i -> i.day.takeIf { i.kind == LifeKind.JOURNAL && i.body.isNotBlank() } } }
    val marks = { d: LocalDate -> DayMark(dots = if (d.toEpochDay() in full) listOf(LifeAreaDot) else emptyList(), ring = if (off[d] != null) OffColor else null) }
    if (pickDay) DayPicker(day, { pickDay = false }, title = "Go to a day", mark = marks) { saveNow(); onDay(it) }
    if (move) MoveSheet(day, items, photos.size, Recordings.list(app, journalAudio(day)).size, marks, { move = false }) { to, along ->
        move = false; focus.clearFocus()
        vm.run { sounds.stop(); save(); life.moveEntry(day, to, along); body = ""; base = ""; vm.toast("Moved to ${LifeLogic.dayWords(to)}"); onDay(to) }
    }
    if (markOff) OffDayDialog(prefs, LifeLogic.date(day)) { markOff = false }
    if (delete) ConfirmDelete("this entry", "Its photos and recordings stay with the day.", onDismiss = { delete = false }) { base = ""; replaceAll(""); vm.run { item?.let { life.delete(it.id) } } }

    show?.let { (l, i) -> PhotoPages(vm, l.map { p -> byUrl[p.url] ?: p }.filter { it.id.isEmpty() || it.url in byUrl || it.day != day }.ifEmpty { l }, i, { show = null }) { p, t ->
        // The caption stands in two places: on the photo, for its people's pages, and in the text, for reading and exports.
        doc.pieces.filterIsInstance<EntryDoc.Pictures>().firstOrNull { s -> s.items.any { it.first == p.url } }?.let { s -> doc.picture(s, s.items.indexOfFirst { it.first == p.url }) { it.first to t }; written() }
        if (p.id.isNotEmpty()) vm.run { life.put(p.copy(title = t)) }
    } }
    photoAt?.let { (piece, i) -> if (piece !in doc.pieces || i > piece.items.lastIndex) { photoAt = null; return@let }
        val one = piece.items[i]; val several = piece.items.size > 1
        AttachmentMenu(if (LifeText.isVideo(one.first)) "Video" else "Photo", { photoAt = null }, listOfNotNull(
            Act("Look at it, write a caption", Icons.Outlined.Fullscreen) { show = piece.items.map(::photoOf) to i },
            if (several && i > 0) Act("Earlier in this set", Icons.Outlined.ChevronLeft) { val l = piece.items.toMutableList(); l.add(i - 1, l.removeAt(i)); doc.change(piece) { LifeText.Block.Pictures(l) }; written() } else null,
            if (several && i < piece.items.lastIndex) Act("Later in this set", Icons.Outlined.ChevronRight) { val l = piece.items.toMutableList(); l.add(i + 1, l.removeAt(i)); doc.change(piece) { LifeText.Block.Pictures(l) }; written() } else null,
            if (doc.canMove(piece, true)) Act(if (several) "Move the set up" else "Move up", Icons.Outlined.ArrowUpward) { doc.move(piece, true); written() } else null,
            if (doc.canMove(piece, false)) Act(if (several) "Move the set down" else "Move down", Icons.Outlined.ArrowDownward) { doc.move(piece, false); written() } else null,
            Act("Make it smaller", Icons.Outlined.Compress) { smaller = one.first to null },
            Act("Share", Icons.Outlined.Share) { Attachments.file(context, one.first)?.let { shareFile(context, it, if (LifeText.isVideo(one.first)) "video/*" else "image/*") } },
            Act("Take out of the text", Icons.Outlined.RemoveCircleOutline, "It stays with the day") { doc.picture(piece, i) { null }; written() },
            Act("Delete", Icons.Outlined.Delete, bad = true) { doc.picture(piece, i) { null }; written(); byUrl[one.first]?.let { p -> vm.run { life.delete(p.id) } } }))
    }
    soundAt?.let { (piece, f) ->
        AttachmentMenu("Recording", { soundAt = null }, listOfNotNull(
            f?.let { Act("Write it out", Icons.Outlined.Subject, "Turns the speech into text under it") {
                if (dictationBlocker(app) != null) { vm.toast("Set up Whisper in Voice settings to write out recordings"); return@Act }
                sounds.stop(); val name = piece?.file ?: f.name; writing = name to 0f
                vm.run { try { val parts = StringBuilder(); Recordings.transcribe(app, f, { writing = name to it }) { parts.append(it).append(' ') }
                    if (parts.isBlank()) vm.toast("No speech found in the recording") else { val at = piece?.let { doc.pieces.indexOf(it) } ?: -1; val w = doc.pieces.getOrNull(at + 1).takeIf { at >= 0 } as? EntryDoc.Words
                        if (w == null) append(parts.toString().trim()) else { w.value = TextFieldValue((parts.toString().trim() + "\n" + w.value.text).trimEnd('\n'), TextRange(parts.toString().trim().length)); written() } }
                } finally { writing = null } }
            } },
            piece?.takeIf { doc.canMove(it, true) }?.let { Act("Move up", Icons.Outlined.ArrowUpward) { doc.move(it, true); written() } },
            piece?.takeIf { doc.canMove(it, false) }?.let { Act("Move down", Icons.Outlined.ArrowDownward) { doc.move(it, false); written() } },
            f?.takeIf { it.extension == "wav" }?.let { Act("Make it smaller", Icons.Outlined.Compress) { sounds.stop(); smaller = "" to it } },
            f?.let { Act("Share", Icons.Outlined.Share) { shareFile(context, it, if (it.extension == "wav") "audio/wav" else "audio/mp4") } },
            piece?.let { Act("Take out of the text", Icons.Outlined.RemoveCircleOutline, "It stays with the day") { doc.change(it) { null }; written(); tick++ } },
            Act("Delete", Icons.Outlined.Delete, bad = true) { sounds.stop(); piece?.let { doc.change(it) { null }; written() }; if (f != null) vm.run { app.trashBox.recording(f, "Journal, $title"); tick++ } }))
    }
    smaller?.let { (src, f) -> ShrinkSheet(vm, src, f) { smaller = null; tick++ } }

    proposal?.let { (t, made) -> var mine by remember(made) { mutableStateOf(made) }; var old by remember { mutableStateOf(false) }
        Editor(t, { proposal = null }, { proposal = null; onTab("all"); replaceAll(mine.trim()) }, mine.isNotBlank(), if (body.isBlank()) "Use it" else "Replace mine", tint = LifeArea.JOURNAL.color, bottom = {
            if (body.isNotBlank()) Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedButton(onClick = { old = !old }) { Text(if (old) "Show the new text" else "Show mine") }; OutlinedButton(onClick = { proposal = null; onTab("all"); append(mine.trim()) }) { Text("Add at the end") } }
        }) { if (old) Text(LifeText.plain(body), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) else Writing(mine, { mine = it }, "", Modifier.padding(horizontal = 4.dp)) }
    }
    reflection?.let { r -> Sheet({ reflection = null }) { Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { AreaDot(Icons.Outlined.AutoAwesome, LifeArea.JOURNAL.color, 40); Text("  Looking back on the day", style = MaterialTheme.typography.titleLarge) }
        Text(r.summary, style = MaterialTheme.typography.bodyLarge)
        Surface(color = LifeArea.JOURNAL.color.copy(alpha = 0.12f), shape = RoundedCornerShape(18.dp)) { Text(r.question, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(onClick = { vm.run { life.editEntry(day) { it.copy(amount = r.mood.toDouble()) } } }, label = { Text("Mood: ${LifeLogic.moodWords[r.mood]}") }, leadingIcon = { Icon(moodIcons[r.mood], null, Modifier.size(18.dp)) })
            val tags = r.tags.filter { it.isNotBlank() && it !in LifeDay.tags(body) }
            if (tags.isNotEmpty()) AssistChip(onClick = { append(tags.joinToString(" ") { "#$it" }) }, label = { Text("Add " + tags.joinToString(" ") { "#$it" }) })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) { TextButton(onClick = { reflection = null }) { Text("Close") }; Button(onClick = { reflection = null; onTab("all"); append("# Reflection\n${r.summary}\n\n${r.question}\n") }) { Text("Keep in the entry") } }
    } } }
}

private val LifeAreaDot = LifeArea.JOURNAL.color
private fun soundTime(f: File) = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(PendingTranscripts.startedAt(f))

/** One stretch of words: no frame around it, so the entry reads as one page with the photos in it. */
@Composable
private fun WordsBox(w: EntryDoc.Words, doc: EntryDoc, people: List<LifeItem>, tag: String, last: Boolean, onChange: () -> Unit) {
    val c = MaterialTheme.colorScheme; val style = MaterialTheme.typography.bodyLarge.copy(color = c.onSurface, lineHeight = MaterialTheme.typography.bodyLarge.fontSize * 1.55f)
    BasicTextField(w.value, { new -> val v = ListContinue.apply(w.value, new) ?: wholeLinks(w.value, new); val changed = v.text != w.value.text; w.value = v; doc.active = w.id; if (changed) onChange() },
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp).focusRequester(w.focus).onFocusChanged { if (it.isFocused) doc.active = w.id }.testTag(tag),
        textStyle = style, cursorBrush = SolidColor(LifeArea.JOURNAL.color), visualTransformation = WritingLook(people, c.primary, c.tertiary), minLines = if (last && doc.pieces.size == 1) 6 else 1,
        decorationBox = { inner -> Box {
            if (doc.empty) Text("What happened. @Name links a person, a task or a project, #tag groups entries, and a line like \"# Job\" starts a section.", style = style, color = c.onSurfaceVariant.copy(alpha = 0.7f))
            inner()
        } })
}

@Composable private fun Words(body: () -> String) { val n by remember { derivedStateOf { LifeDay.words(LifeText.plain(body())) } }; if (n > 0) Text("$n words", Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }

@Composable
private fun Strangers(body: () -> String, people: List<LifeItem>, onAdd: (String) -> Unit) {
    val names by remember(people) { derivedStateOf { LifePeople.unknown(LifeText.plain(body()), people) } }
    if (names.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { names.take(6).forEach { n -> AssistChip(onClick = { onAdd(n) }, label = { Text("Add $n to people") }) } }
}

/** One thing that can be done with an attachment. */
class Act(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val sub: String = "", val bad: Boolean = false, val go: () -> Unit)

@Composable
fun AttachmentMenu(title: String, onDismiss: () -> Unit, acts: List<Act>) = Sheet(onDismiss) {
    Column(Modifier.padding(bottom = 12.dp).verticalScroll(rememberScrollState())) {
        Text(title, Modifier.padding(horizontal = 24.dp).padding(bottom = 6.dp), style = MaterialTheme.typography.titleLarge)
        acts.forEach { a -> val c = if (a.bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            Row(Modifier.fillMaxWidth().clickable { onDismiss(); a.go() }.padding(horizontal = 24.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) { Icon(a.icon, null, tint = if (a.bad) c else MaterialTheme.colorScheme.onSurfaceVariant); Column(Modifier.padding(start = 18.dp)) { Text(a.label, color = c, style = MaterialTheme.typography.bodyLarge); if (a.sub.isNotBlank()) Text(a.sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        }
    }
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
