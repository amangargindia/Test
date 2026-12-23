package app.focusproject.ui.life

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.life.*
import app.focusproject.notes.*
import app.focusproject.ui.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/*
 * The page things are written on: words with photos and recordings between them, saved by itself. A day of the journal
 * and a note are both written here, so what one can do the other can too.
 */

/**
 * What a page belongs to. [folder] is where its recordings are, [day] the day its new photos get, [note] the note they are
 * in (none: they are the day's), [keeps] whether what is dictated is kept as sound too, [place] what it is called in the recycle bin, and [store] puts the text away.
 */
class PaperHome(val folder: String, val day: Long, val note: String?, tint: Color, val hint: String, val stays: String, val place: () -> String, val keeps: () -> Boolean, val store: suspend (text: String, base: String) -> String) {
    /** The colour of what it belongs to: that of the journal, or of the notebook the note is in now. */
    var tint by mutableStateOf(tint)
}

/** The folder a day's dictation is kept in, and that of a note. */
internal fun journalAudio(day: Long) = "life-$day"
internal fun noteAudio(id: String) = "lifenote-$id"

/** What is before the text being shown, that text, and what is after it: all of it, or one section with the rest held aside. */
private fun frame(body: String, part: String): Triple<String, String, String> {
    val s = part.takeIf { it.startsWith("s:") }?.removePrefix("s:")?.toIntOrNull()?.let { LifeSections.of(body).getOrNull(it) } ?: return Triple("", body, "")
    val raw = body.substring(s.start, s.end); val head = if (s.title.isEmpty()) "" else raw.substringBefore('\n') + "\n"
    return Triple(body.substring(0, s.start) + head, LifeSections.text(body, s), if (s.end >= body.length) "" else "\n\n" + body.substring(s.end))
}

/** Kept over a rotation, unless it is too long for that: then it is read again from the database, where it was just saved. */
private val Draft = Saver<MutableState<String>, String>({ it.value.takeIf { t -> t.length < 60_000 } }, { mutableStateOf(it) })

@Stable
class Paper internal constructor(val vm: AppViewModel, val home: PaperHome, text: MutableState<String>, start: MutableState<String>, reads: MutableState<Boolean>, private var part: String) {
    private val app = vm.app
    /** All of the text, whichever part of it is shown. */
    var body by text; private set
    private var base by start
    var reading by reads
    var doc by mutableStateOf(EntryDoc("")); private set
    private var before = ""; private var after = ""
    init { lay() }
    private fun lay() { val (a, b, c) = Snapshot.withoutReadObservation { frame(body, part) }; before = a; after = c; doc = EntryDoc(b) }
    /** Shows another part: "all", or "s:2" for the third section. */
    internal fun turn(to: String) { if (to != part) { part = to; lay() } }

    /** The text changed from outside the boxes. */
    fun replaceAll(t: String) { body = t; val (a, b, c) = frame(t, part); before = a; after = c; doc.load(b) }
    fun written() { body = before + doc.text() + after }
    fun append(t: String) = replaceAll((body.trimEnd() + "\n\n" + t).trimStart())
    fun insert(t: String) { val w = doc.words; val v = w.value; val c = v.selection.end.coerceIn(0, v.text.length); w.value = TextFieldValue(v.text.substring(0, c) + t + v.text.substring(c), TextRange(c + t.length)); written(); doc.wanted = w }
    /** Something typed for the user, with a space before it where the words need one. */
    fun sign(t: String) { reading = false; val v = doc.words.value; insert(if (v.selection.end == 0 || v.text.getOrNull(v.selection.end - 1)?.isWhitespace() == true) t else " $t") }
    fun line(t: String) { reading = false; val v = doc.words.value; insert(if (v.text.isEmpty() || v.selection.end == 0 || v.text.getOrNull(v.selection.end - 1) == '\n') t else "\n$t") }
    fun format(how: (TextFieldValue) -> TextFieldValue) { reading = false; val w = doc.words; w.value = how(w.value); written(); doc.wanted = w }
    fun phrase(p: String) { val w = doc.words; val (t, c) = insertPhrase(w.value.text, w.value.selection.end.coerceIn(0, w.value.text.length), p); w.value = TextFieldValue(t, TextRange(c)); written() }
    /** Starts to write in the last box. */
    fun write() { reading = false; (doc.pieces.last { it is EntryDoc.Words } as EntryDoc.Words).let { doc.active = it.id; doc.wanted = it } }

    // ---- saving ----

    // Texts this page saved: when one of them comes back from the database it is not news.
    private val sent = java.util.Collections.synchronizedList(mutableListOf<String>())
    val saved get() = body == base
    internal fun news(t: String) {
        if (t == base || t in sent) return
        if (body == base) replaceAll(t) else if (t.startsWith(base)) replaceAll(body.trimEnd() + t.removePrefix(base))
        base = t
    }
    /** Hands the text over for saving; what the boxes started from moves on at once, so two saves in a row add up right. */
    private fun take(): Pair<String, String>? { val t = body; val b = base; if (t == b) return null; sent += t; base = t; return t to b }
    suspend fun save() { val (t, b) = take() ?: return; runCatching { home.store(t, b) }.onFailure { base = b; vm.toast("This could not be saved: ${it.message}") }.onSuccess { if (it != t && body == t) { base = it; replaceAll(it) } } }
    fun saveNow() { take()?.let { (t, b) -> app.appScope.launch { runCatching { home.store(t, b) }.onFailure { vm.toast("This could not be saved: ${it.message}") } } } }
    /** Empties the page without that being a change to save: what was in it is deleted, or somewhere else now. */
    fun forget() { base = ""; replaceAll("") }

    // ---- recordings and photos ----

    val dictation = DictationState()
    private val recording = java.util.concurrent.atomic.AtomicReference<File?>()
    var tick by mutableIntStateOf(0)
    internal fun recordTo(): File? = if (home.keeps()) Recordings.newFile(app, home.folder).also { recording.set(it) } else null
    /** The recording goes under the words that were just dictated. */
    internal fun attachRecording() { val f = recording.getAndSet(null) ?: return; tick++; if (f.isFile && f.length() > 24_000) { doc.attach(listOf(LifeText.soundLine(f.name, "Recording, " + java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")))), focus = false); written() } }

    var adding by mutableIntStateOf(0); private set
    fun addPhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val at = doc.words; val into = doc; adding += uris.size
        vm.run { try {
            val got = uris.mapNotNull { u -> try { Attachments.importMedia(app, u) } catch (e: CancellationException) { throw e } catch (e: Throwable) { vm.toast(e.message ?: "A photo could not be added"); null } }
            got.forEach { app.life.put(LifeItem(kind = LifeKind.PHOTO, url = it.src, day = home.day, at = it.at, ref = home.note)) }
            into.attach(got.map { LifeText.pictureLine(it.src) }, at); written()
        } finally { adding -= uris.size } }
    }

    // ---- what is open over the page ----

    /** Photos being looked at, and which one of them. */
    var show by mutableStateOf<Pair<List<LifeItem>, Int>?>(null)
    internal var photoAt by mutableStateOf<Pair<EntryDoc.Pictures, Int>?>(null)
    internal var soundAt by mutableStateOf<Pair<EntryDoc.Sound?, File?>?>(null)
    internal var smaller by mutableStateOf<Pair<String, File?>?>(null)
    internal var writing by mutableStateOf<Pair<String, Float>?>(null)
    /** A text the AI made, to look at before anything is changed. [top]: it is put above the words instead of in their place. */
    class Proposal(val title: String, val text: String, val top: Boolean = false)
    var proposal by mutableStateOf<Proposal?>(null)
    /** Has the AI change the text. Photos, recordings and links go to it as short marks and are put back in their places. */
    suspend fun change(title: String, how: suspend (String) -> String) { val (t, kept) = LifeText.shield(body); proposal = Proposal(title, LifeText.unshield(how(t), kept)) }
}

/** The page for [home]. [stored] is its text in the database, [part] what is shown of it. */
@Composable
fun rememberPaper(vm: AppViewModel, home: PaperHome, stored: String?, part: String = "all", reading: Boolean = false): Paper {
    val text = rememberSaveable(saver = Draft) { mutableStateOf(stored ?: "") }; val base = rememberSaveable(saver = Draft) { mutableStateOf(stored ?: "") }; val reads = rememberSaveable { mutableStateOf(reading) }
    val paper = remember { Paper(vm, home, text, base, reads, part) }
    remember(part) { paper.turn(part) }
    LaunchedEffect(stored) { if (stored != null) paper.news(stored) }
    LaunchedEffect(Unit) { snapshotFlow { paper.body }.collectLatest { if (!paper.saved) { delay(700); withContext(NonCancellable) { paper.save() } } } }
    LaunchedEffect(paper.dictation.listening) { if (!paper.dictation.listening) paper.attachRecording() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { paper.saveNow() }
    DisposableEffect(Unit) { onDispose { paper.attachRecording(); paper.saveNow() } }
    LaunchedEffect(paper.doc.wanted) { paper.doc.wanted?.let { w -> delay(60); runCatching { w.focus.requestFocus() }; paper.doc.wanted = null } }
    return paper
}

private fun soundTime(f: File) = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(PendingTranscripts.startedAt(f))

/** The file behind a recording's address. */
@Composable
internal fun recordingIn(folder: String, file: String, tick: Int = 0): File? { val context = LocalContext.current; return remember(folder, file, tick) { Recordings.find(context, folder, file) } }

private fun Paper.photoOf(p: Pair<String, String>, byUrl: Map<String, LifeItem>) = byUrl[p.first] ?: LifeItem(id = "", kind = LifeKind.PHOTO, url = p.first, title = p.second, day = home.day)

/**
 * The words with what is attached between them. [photos] are those of the page; ones without a place in the text are shown
 * under it when [loose] has a name for them. A tap on a tag goes to [onTag]. [begin]: a tap on the words begins to write there.
 */
@Composable
fun PaperBody(paper: Paper, nav: NavHostController, people: List<LifeItem>, photos: List<LifeItem>, sounds: SoundPlayer, tag: String, loose: String?, begin: Boolean = false, onTag: (String) -> Unit) {
    val doc = paper.doc; val tint = paper.home.tint; val vm = paper.vm; val byUrl = remember(photos) { photos.associateBy { it.url } }
    fun captioned(p: Pair<String, String>) = p.first to (byUrl[p.first]?.title?.takeIf { it.isNotBlank() } ?: p.second)
    doc.pieces.forEachIndexed { i, piece -> key(piece.id) { when (piece) {
        is EntryDoc.Words -> if (paper.reading) { if (piece.value.text.isNotBlank()) Box(Modifier.fillMaxWidth().then(if (begin) Modifier.beginAt { at -> val lines = piece.value.text.split('\n'); val n = (at * lines.size).toInt().coerceIn(0, lines.lastIndex); piece.value = piece.value.copy(selection = TextRange(lines.take(n + 1).sumOf { it.length + 1 } - 1)); doc.active = piece.id; paper.reading = false; doc.wanted = piece } else Modifier).padding(horizontal = 20.dp, vertical = 4.dp)) {
                PeopleLinks(nav) { MarkdownView(mentionMarkdown(piece.value.text, people), onToggle = { line -> piece.value = piece.value.copy(text = Markdown.toggleCheck(piece.value.text, line)); paper.written() }, onTag = onTag) }
            } } else WordsBox(piece, doc, people, if (i == 0) tag else "$tag$i", tint, paper.home.hint, last = i == doc.pieces.lastIndex, onChange = paper::written)
        is EntryDoc.Pictures -> PictureSet(remember(piece.items, byUrl) { piece.items.map(::captioned) }, tint = tint, onMenu = if (paper.reading) null else ({ paper.photoAt = piece to it })) { n -> paper.show = piece.items.map { paper.photoOf(it, byUrl) } to n }
        is EntryDoc.Sound -> { val f = recordingIn(paper.home.folder, piece.file, paper.tick + if (paper.writing == null) 0 else 1); SoundLine(f, piece.name, sounds, Modifier.padding(horizontal = 20.dp), tint = tint, progress = paper.writing?.takeIf { it.first == piece.file }?.second, onMenu = { paper.soundAt = piece to f }, onError = { vm.toast(it) }) }
    } } }
    if (paper.adding > 0) Row(Modifier.padding(20.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Text("  Adding ${if (paper.adding == 1) "it" else "${paper.adding}"}", style = MaterialTheme.typography.bodyMedium) }

    // What belongs here without a place in the text: added elsewhere, taken out of it, or by an older version.
    if (loose != null) {
        val placed by remember(paper) { derivedStateOf { LifeText.pictures(paper.body).toSet() } }; val heard by remember(paper) { derivedStateOf { LifeText.sounds(paper.body).map { LifeText.stem(it) }.toSet() } }
        val free = photos.filter { it.url !in placed }; val context = LocalContext.current
        val left = remember(paper, paper.tick, heard, paper.dictation.listening) { if (!paper.dictation.listening) Recordings.list(context, paper.home.folder).filter { it.nameWithoutExtension !in heard } else emptyList() }
        if (free.isNotEmpty() || left.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(loose, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!paper.reading) TextButton(onClick = { doc.attach(left.reversed().map { LifeText.soundLine(it.name, "Recording, " + soundTime(it)) } + free.map { LifeText.pictureLine(it.url, it.title) }); paper.written() }) { Text("Put at the cursor") }
            }
            if (free.isNotEmpty()) PictureSet(free.map { it.url to it.title }, tint = tint) { n -> paper.show = free to n }
            left.forEach { f -> SoundLine(f, "Recording, " + soundTime(f), sounds, Modifier.padding(horizontal = 20.dp), tint = tint, onMenu = { paper.soundAt = null to f }, onError = { vm.toast(it) }) }
        }
    }
}

/** A tap that nothing under it wanted (a link, a box to tick): [onTap] gets how far down it was, 0 to 1. */
private fun Modifier.beginAt(onTap: (Float) -> Unit) = pointerInput(Unit) { awaitEachGesture { awaitFirstDown(); waitForUpOrCancellation()?.let { it.consume(); onTap((it.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 0.999f)) } } }

/** The empty rest of the page: a tap on it goes on writing. */
@Composable
fun PaperRest(paper: Paper, height: Int = 160) = if (!paper.reading) Spacer(Modifier.fillMaxWidth().height(height.dp).clickable(remember { MutableInteractionSource() }, null) { paper.write() }) else Gap(if (height < 60) height else 60)

/**
 * What stands at the foot of the page: names to link while an @ is typed, what is being heard, and the row of tools. The
 * microphone, photos and @ are always there; [tools] are the page's own, and [ai] its AI menu.
 */
@Composable
fun PaperTools(paper: Paper, people: List<LifeItem>, items: List<LifeItem>, voice: Boolean, busy: Boolean, onVoice: () -> Unit, tools: @Composable RowScope.() -> Unit, ai: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    val vm = paper.vm; val doc = paper.doc; var photoMenu by remember { mutableStateOf(false) }; var aiMenu by remember { mutableStateOf(false) }; val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { paper.addPhotos(it) }
    var shot by rememberSaveable { mutableStateOf("") }
    fun taken(ok: Boolean) { val f = File(shot); if (ok && f.length() > 0) paper.addPhotos(listOf(FileProvider.getUriForFile(context, context.packageName + ".exports", f))); shot = "" }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken(it) }
    val film = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()) { taken(it) }
    fun shoot(video: Boolean) { runCatching { val f = Attachments.forCamera(context, if (video) "mp4" else "jpg"); shot = f.path; val u = FileProvider.getUriForFile(context, context.packageName + ".exports", f); if (video) film.launch(u) else camera.launch(u) }.onFailure { vm.toast("No camera app answered") } }

    val offer = if (paper.reading) null else mentionOffer(doc.words.value, people, items) { doc.words.value = it; paper.written() }
    if (offer != null) Box(Modifier.padding(horizontal = 12.dp)) { offer() } else Strangers({ paper.body }, people) { n -> vm.run { vm.app.life.personNamed(n) } }
    if (paper.dictation.partial.isNotBlank()) Text(paper.dictation.partial, Modifier.padding(horizontal = 16.dp, vertical = 2.dp), style = MaterialTheme.typography.bodySmall, maxLines = 2)
    Surface(tonalElevation = 2.dp) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            MicButton(paper.dictation, { vm.toast(it) }, autoStart = voice, recordTo = { paper.recordTo() }) { onVoice(); paper.reading = false; paper.phrase(it) }
            Box { IconButton(onClick = { photoMenu = true }) { Icon(Icons.Outlined.AddPhotoAlternate, "Add photos") }
                DropdownMenu(photoMenu, { photoMenu = false }) {
                    DropdownMenuItem(text = { Text("Photos and videos") }, leadingIcon = { Icon(Icons.Outlined.PhotoLibrary, null) }, onClick = { photoMenu = false; pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) })
                    DropdownMenuItem(text = { Text("Take a photo") }, leadingIcon = { Icon(Icons.Outlined.PhotoCamera, null) }, onClick = { photoMenu = false; shoot(false) })
                    DropdownMenuItem(text = { Text("Film") }, leadingIcon = { Icon(Icons.Outlined.Videocam, null) }, onClick = { photoMenu = false; shoot(true) })
                } }
            IconButton(onClick = { paper.sign("@") }) { Icon(Icons.Outlined.AlternateEmail, "Mention a person, a task or a project") }
            tools()
            if (busy) CircularProgressIndicator(Modifier.padding(14.dp).size(20.dp), strokeWidth = 2.dp) else Box { IconButton(onClick = { aiMenu = true }) { Icon(Icons.Outlined.AutoAwesome, "AI help with this ${if (paper.home.note == null) "entry" else "note"}") }
                DropdownMenu(aiMenu, { aiMenu = false }) { ai { aiMenu = false } } }
        }
    }
}

/** What opens over the page: its photos, the menus of what is attached, and what the AI proposes. [whole] shows all of the text again, before it is replaced. */
@Composable
fun PaperOverlays(paper: Paper, photos: List<LifeItem>, sounds: SoundPlayer, whole: () -> Unit) {
    val vm = paper.vm; val life = vm.app.life; val doc = paper.doc; val context = LocalContext.current; val byUrl = remember(photos) { photos.associateBy { it.url } }; val here = paper.home
    paper.show?.let { (l, i) -> PhotoPages(vm, l.map { p -> byUrl[p.url] ?: p }.filter { it.id.isEmpty() || it.url in byUrl || here.note == null && it.day != here.day }.ifEmpty { l }, i, { paper.show = null }) { p, t ->
        // The caption stands in two places: on the photo, for its people's pages, and in the text, for reading and exports.
        doc.pieces.filterIsInstance<EntryDoc.Pictures>().firstOrNull { s -> s.items.any { it.first == p.url } }?.let { s -> doc.picture(s, s.items.indexOfFirst { it.first == p.url }) { it.first to t }; paper.written() }
        if (p.id.isNotEmpty()) vm.run { life.put(p.copy(title = t)) }
    } }
    paper.photoAt?.let { (piece, i) -> if (piece !in doc.pieces || i > piece.items.lastIndex) { paper.photoAt = null; return@let }
        val one = piece.items[i]; val several = piece.items.size > 1
        AttachmentMenu(if (LifeText.isVideo(one.first)) "Video" else "Photo", { paper.photoAt = null }, listOfNotNull(
            Act("Look at it, write a caption", Icons.Outlined.Fullscreen) { paper.show = piece.items.map { paper.photoOf(it, byUrl) } to i },
            if (several && i > 0) Act("Earlier in this set", Icons.Outlined.ChevronLeft) { val l = piece.items.toMutableList(); l.add(i - 1, l.removeAt(i)); doc.change(piece) { LifeText.Block.Pictures(l) }; paper.written() } else null,
            if (several && i < piece.items.lastIndex) Act("Later in this set", Icons.Outlined.ChevronRight) { val l = piece.items.toMutableList(); l.add(i + 1, l.removeAt(i)); doc.change(piece) { LifeText.Block.Pictures(l) }; paper.written() } else null,
            if (doc.canMove(piece, true)) Act(if (several) "Move the set up" else "Move up", Icons.Outlined.ArrowUpward) { doc.move(piece, true); paper.written() } else null,
            if (doc.canMove(piece, false)) Act(if (several) "Move the set down" else "Move down", Icons.Outlined.ArrowDownward) { doc.move(piece, false); paper.written() } else null,
            Act("Make it smaller", Icons.Outlined.Compress) { paper.smaller = one.first to null },
            Act("Share", Icons.Outlined.Share) { Attachments.file(context, one.first)?.let { shareFile(context, it, if (LifeText.isVideo(one.first)) "video/*" else "image/*") } },
            Act("Take out of the text", Icons.Outlined.RemoveCircleOutline, here.stays) { doc.picture(piece, i) { null }; paper.written() },
            Act("Delete", Icons.Outlined.Delete, bad = true) { doc.picture(piece, i) { null }; paper.written(); byUrl[one.first]?.let { p -> vm.run { life.delete(p.id) } } }))
    }
    paper.soundAt?.let { (piece, f) ->
        AttachmentMenu("Recording", { paper.soundAt = null }, listOfNotNull(
            f?.let { Act("Write it out", Icons.Outlined.Subject, "Turns the speech into text under it") {
                if (dictationBlocker(vm.app) != null) { vm.toast("Set up Whisper in Voice settings to write out recordings"); return@Act }
                sounds.stop(); val name = piece?.file ?: f.name; paper.writing = name to 0f
                vm.run { try { val parts = StringBuilder(); Recordings.transcribe(vm.app, f, { paper.writing = name to it }) { parts.append(it).append(' ') }
                    if (parts.isBlank()) vm.toast("No speech found in the recording") else { val at = piece?.let { doc.pieces.indexOf(it) } ?: -1; val w = doc.pieces.getOrNull(at + 1).takeIf { at >= 0 } as? EntryDoc.Words
                        if (w == null) paper.append(parts.toString().trim()) else { w.value = TextFieldValue((parts.toString().trim() + "\n" + w.value.text).trimEnd('\n'), TextRange(parts.toString().trim().length)); paper.written() } }
                } finally { paper.writing = null } }
            } },
            piece?.takeIf { doc.canMove(it, true) }?.let { Act("Move up", Icons.Outlined.ArrowUpward) { doc.move(it, true); paper.written() } },
            piece?.takeIf { doc.canMove(it, false) }?.let { Act("Move down", Icons.Outlined.ArrowDownward) { doc.move(it, false); paper.written() } },
            f?.takeIf { it.extension == "wav" }?.let { Act("Make it smaller", Icons.Outlined.Compress) { sounds.stop(); paper.smaller = "" to it } },
            f?.let { Act("Share", Icons.Outlined.Share) { shareFile(context, it, if (it.extension == "wav") "audio/wav" else "audio/mp4") } },
            piece?.let { Act("Take out of the text", Icons.Outlined.RemoveCircleOutline, here.stays) { doc.change(it) { null }; paper.written(); paper.tick++ } },
            Act("Delete", Icons.Outlined.Delete, bad = true) { sounds.stop(); piece?.let { doc.change(it) { null }; paper.written() }; if (f != null) vm.run { vm.app.trashBox.recording(f, here.place()); paper.tick++ } }))
    }
    paper.smaller?.let { (src, f) -> ShrinkSheet(vm, src, f) { paper.smaller = null; paper.tick++ } }

    paper.proposal?.let { p -> var mine by remember(p) { mutableStateOf(p.text) }; var old by remember(p) { mutableStateOf(false) }; val body = paper.body
        fun done(what: () -> Unit) { paper.proposal = null; whole(); what() }
        Editor(p.title, { paper.proposal = null }, { done { if (p.top) paper.replaceAll(mine.trim() + "\n\n" + body.trimStart()) else paper.replaceAll(mine.trim()) } }, mine.isNotBlank(), if (body.isBlank()) "Use it" else if (p.top) "Put at the top" else "Replace mine", tint = here.tint, bottom = {
            if (body.isNotBlank()) Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedButton(onClick = { old = !old }) { Text(if (old) "Show the new text" else "Show mine") }; OutlinedButton(onClick = { done { paper.append(mine.trim()) } }) { Text("Add at the end") } }
        }) { if (old) Text(LifeText.plain(body), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) else Writing(mine, { mine = it }, "", Modifier.padding(horizontal = 4.dp)) }
    }
}

/**
 * One stretch of words: no frame around it, so it reads as one page with the photos in it. Headings, lists and what is
 * bold look so while they are written, and the boxes of a checklist can be ticked there.
 */
@Composable
private fun WordsBox(w: EntryDoc.Words, doc: EntryDoc, people: List<LifeItem>, tag: String, tint: Color, hint: String, last: Boolean, onChange: () -> Unit) {
    val c = MaterialTheme.colorScheme; val style = MaterialTheme.typography.bodyLarge.copy(color = c.onSurface, lineHeight = MaterialTheme.typography.bodyLarge.fontSize * 1.55f)
    var laid by remember { mutableStateOf<TextLayoutResult?>(null) }; val boxes = remember(w.value.text) { LiveText.boxes(w.value.text) }
    BasicTextField(w.value, { new -> val v = ListContinue.apply(w.value, new) ?: LiveText.wholeBox(w.value, new) ?: wholeLinks(w.value, new); val changed = v.text != w.value.text; w.value = v; doc.active = w.id; if (changed) onChange() },
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp).focusRequester(w.focus).onFocusChanged { if (it.isFocused) doc.active = w.id }.testTag(tag),
        textStyle = style, cursorBrush = SolidColor(tint), visualTransformation = WritingLook(people, c.primary, c.tertiary, live = c.primary, quiet = c.onSurfaceVariant), minLines = if (last && doc.pieces.size == 1) 6 else 1, onTextLayout = { if (boxes.isNotEmpty() || laid != null) laid = it },
        decorationBox = { inner -> Box {
            if (doc.empty) Text(hint, style = style, color = c.onSurfaceVariant.copy(alpha = 0.7f))
            inner()
            boxes.forEachIndexed { i, at -> val on = w.value.text.getOrNull(at) != ' '
                // Where the box stands is read when it is placed, from the words as they were just laid out.
                Box(Modifier.offset { laid?.let { l -> LiveText.boxes(l.layoutInput.text.text).getOrNull(i)?.takeIf { it < l.layoutInput.text.length }?.let { p -> val r = l.getBoundingBox(p); val line = l.getLineForOffset(p); IntOffset((r.center.x - 15.dp.toPx()).toInt(), ((l.getLineTop(line) + l.getLineBottom(line)) / 2 - 15.dp.toPx()).toInt()) } } ?: IntOffset(-9999, 0) }
                    .size(30.dp).clickable(remember { MutableInteractionSource() }, null, onClickLabel = if (on) "Take the tick away" else "Tick it") { w.value = w.value.copy(text = LiveText.tick(w.value.text, at)); onChange() }, contentAlignment = Alignment.Center) {
                    Icon(if (on) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank, if (on) "Done" else "To do", Modifier.size(22.dp), tint = if (on) c.primary else c.onSurfaceVariant)
                }
            }
        } })
}

@Composable internal fun Words(body: () -> String) { val n by remember { derivedStateOf { LifeDay.words(LifeText.plain(body())) } }; if (n > 0) Text("$n word${if (n == 1) "" else "s"}", Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }

@Composable
private fun Strangers(body: () -> String, people: List<LifeItem>, onAdd: (String) -> Unit) {
    val names by remember(people) { derivedStateOf { LifePeople.unknown(LifeText.plain(body()), people) } }
    if (names.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { names.take(6).forEach { n -> AssistChip(onClick = { onAdd(n) }, label = { Text("Add $n to people") }) } }
}

/** One thing that can be done with an attachment. */
class Act(val label: String, val icon: ImageVector, val sub: String = "", val bad: Boolean = false, val go: () -> Unit)

@Composable
fun AttachmentMenu(title: String, onDismiss: () -> Unit, acts: List<Act>) = Sheet(onDismiss) {
    Column(Modifier.padding(bottom = 12.dp).verticalScroll(rememberScrollState())) {
        Text(title, Modifier.padding(horizontal = 24.dp).padding(bottom = 6.dp), style = MaterialTheme.typography.titleLarge)
        acts.forEach { a -> val c = if (a.bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            Row(Modifier.fillMaxWidth().clickable { onDismiss(); a.go() }.padding(horizontal = 24.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) { Icon(a.icon, null, tint = if (a.bad) c else MaterialTheme.colorScheme.onSurfaceVariant); Column(Modifier.padding(start = 18.dp)) { Text(a.label, color = c, style = MaterialTheme.typography.bodyLarge); if (a.sub.isNotBlank()) Text(a.sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        }
    }
}
