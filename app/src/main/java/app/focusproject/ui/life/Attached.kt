package app.focusproject.ui.life

import android.media.MediaPlayer
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.focusproject.life.LifeText
import app.focusproject.notes.Attachments
import app.focusproject.notes.Recordings
import app.focusproject.notes.Shrink
import app.focusproject.ui.LocalMotion
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.absoluteValue

/**
 * A text being written, in pieces: words in boxes of their own, and between them the photos and recordings, each where it
 * was attached. The text itself stays plain Markdown (see [LifeText]); this is only how it is shown and changed.
 */
@Stable
class EntryDoc(text: String) {
    sealed interface Piece { val id: Int }
    class Words(override val id: Int, value: TextFieldValue) : Piece { var value by mutableStateOf(value); val focus = FocusRequester() }
    class Pictures(override val id: Int, val items: List<Pair<String, String>>) : Piece
    class Sound(override val id: Int, val file: String, val name: String) : Piece

    private var next = 0
    val pieces = mutableStateListOf<Piece>()
    /** The box the cursor is in, or was in last: what is attached or dictated goes there. */
    var active by mutableIntStateOf(-1)
    /** A box that should take the cursor now. */
    var wanted by mutableStateOf<Words?>(null)
    val words: Words get() = pieces.firstOrNull { it.id == active } as? Words ?: pieces.last { it is Words } as Words
    val empty get() = pieces.size == 1 && words.value.text.isEmpty()

    init { load(text) }

    private fun blocks() = pieces.map { when (it) { is Words -> LifeText.Block.Words(it.value.text); is Pictures -> LifeText.Block.Pictures(it.items); is Sound -> LifeText.Block.Sound(it.file, it.name) } }
    fun text(): String = LifeText.join(blocks())

    /** Shows another text. Boxes whose words did not change stay the same boxes, so the cursor in them does too. */
    fun load(text: String) {
        val old = pieces.toMutableList()
        fun <T : Piece> again(which: (Piece) -> T?): T? { val i = old.indexOfFirst { which(it) != null }; return if (i < 0) null else which(old.removeAt(i)) }
        val now = LifeText.blocks(text).map { b -> when (b) {
            is LifeText.Block.Words -> again { p -> (p as? Words)?.takeIf { it.value.text == b.text } } ?: Words(next++, TextFieldValue(b.text, TextRange(b.text.length)))
            is LifeText.Block.Pictures -> again { p -> (p as? Pictures)?.takeIf { it.items == b.items } } ?: Pictures(next++, b.items)
            is LifeText.Block.Sound -> again { p -> (p as? Sound)?.takeIf { it.file == b.file && it.name == b.name } } ?: Sound(next++, b.file, b.name)
        } }
        pieces.clear(); pieces.addAll(now)
        if (pieces.none { it.id == active }) active = pieces.last { it is Words }.id
    }

    /** Puts lines (photos, a recording) where the cursor is: on its line when that is empty, before it when the cursor is at its start, else under it. */
    fun attach(lines: List<String>, at: Words = words, focus: Boolean = true) {
        if (lines.isEmpty()) return
        val i = pieces.indexOf(at).takeIf { it >= 0 } ?: pieces.lastIndex; val box = pieces[i] as Words
        val parts = LifeText.lines(blocks()); val own = parts[i]
        val t = box.value.text; val c = box.value.selection.end.coerceIn(0, t.length); val head = t.substring(0, c)
        val cut = if (own.isEmpty()) 0 else head.count { it == '\n' } + if (head.isEmpty() || head.endsWith('\n')) 0 else 1
        load((parts.take(i).flatten() + own.take(cut) + lines + own.drop(cut) + parts.drop(i + 1).flatten()).joinToString("\n"))
        // The cursor goes on under what was attached.
        val last = lines.last(); val p = pieces.indexOfLast { q -> when (q) { is Pictures -> q.items.any { LifeText.pictureLine(it.first, it.second) == last }; is Sound -> LifeText.soundLine(q.file, q.name) == last; else -> false } }
        (pieces.getOrNull(p + 1) as? Words)?.let { w -> active = w.id; w.value = w.value.copy(selection = TextRange(0)); if (focus) wanted = w }
    }

    fun change(piece: Piece, with: (LifeText.Block) -> LifeText.Block?) { val i = pieces.indexOf(piece); if (i >= 0) load(LifeText.join(blocks().mapIndexedNotNull { k, b -> if (k == i) with(b) else b })) }
    /** Takes one photo out of its set, or changes it. */
    fun picture(piece: Pictures, index: Int, with: (Pair<String, String>) -> Pair<String, String>?) = change(piece) { b -> (b as LifeText.Block.Pictures).items.mapIndexedNotNull { k, p -> if (k == index) with(p) else p }.takeIf { it.isNotEmpty() }?.let { LifeText.Block.Pictures(it) } }

    /** Moves an attachment past the paragraph above or below it. */
    fun move(piece: Piece, up: Boolean) {
        // Its own place, not the first one that looks like it: the same photo may be there twice.
        val k = pieces.indexOf(piece); if (k < 0 || piece is Words) return
        val parts = LifeText.lines(blocks()); val own = parts[k]; val i = parts.take(k).sumOf { it.size }; val lines = parts.flatten().toMutableList()
        repeat(own.size) { lines.removeAt(i) }
        var to = i
        if (up) { while (to > 0 && lines[to - 1].isBlank()) to--; while (to > 0 && lines[to - 1].isNotBlank()) { to--; if (LifeText.isMedia(lines[to])) break } }
        else { while (to < lines.size && lines[to].isBlank()) to++; while (to < lines.size && lines[to].isNotBlank()) { to++; if (LifeText.isMedia(lines[to - 1])) break } }
        lines.addAll(to, own); load(lines.joinToString("\n"))
    }
    fun canMove(piece: Piece, up: Boolean): Boolean { val i = pieces.indexOf(piece); return i >= 0 && (if (up) pieces.take(i) else pieces.drop(i + 1)).any { it !is Words || it.value.text.isNotBlank() } }
}

/** Width over height of a picture, once it is known. */
@Composable
private fun ratioOf(src: String): Float? = rememberPicture(src, 900)?.let { it.width.toFloat() / it.height.coerceAtLeast(1) }

/** Photos and videos attached at one place: one alone is shown whole, several are cards to swipe through. */
@Composable
fun PictureSet(items: List<Pair<String, String>>, modifier: Modifier = Modifier, height: Dp = 250.dp, edge: Dp = 20.dp, onMenu: ((Int) -> Unit)? = null, onOpen: (Int) -> Unit) {
    if (items.isEmpty()) return
    Column(modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        if (items.size == 1) {
            val (src, caption) = items[0]; val ratio = (ratioOf(src) ?: 1.33f).coerceIn(0.56f, 2.4f)
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = edge)) {
                val w = minOf(maxWidth, (height * 1.15f) * ratio)
                Picture(src, caption, Modifier.width(w).aspectRatio(ratio), onMenu?.let { { it(0) } }) { onOpen(0) }
            }
            Caption(caption, edge)
        } else {
            val pager = rememberPagerState { items.size }
            BoxWithConstraints {
                val card = minOf(maxWidth - edge * 2 - 28.dp, height * 0.92f)
                HorizontalPager(pager, Modifier.fillMaxWidth().height(height), contentPadding = PaddingValues(horizontal = edge), pageSize = PageSize.Fixed(card), pageSpacing = 10.dp, key = { items.getOrNull(it)?.first ?: it }) { p ->
                    val (src, caption) = items[p]
                    // The card in the middle stands forward; the ones beside it are a little smaller and dimmer.
                    Picture(src, caption, Modifier.fillMaxSize().graphicsLayer { val off = ((pager.currentPage - p) + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f); scaleY = 1f - 0.1f * off; scaleX = 1f - 0.05f * off; alpha = 1f - 0.3f * off }, onMenu?.let { { it(p) } }, count = if (p == pager.currentPage) "${p + 1} of ${items.size}" else "") { onOpen(p) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                if (items.size <= 12) items.indices.forEach { i -> val on = i == pager.currentPage
                    val w by androidx.compose.animation.core.animateDpAsState(if (on) 18.dp else 6.dp, tween((LocalMotion.current * 400).toInt()), label = "dot")
                    Box(Modifier.padding(horizontal = 2.5.dp).size(w, 6.dp).background(if (on) LifeArea.JOURNAL.color else MaterialTheme.colorScheme.outlineVariant, CircleShape)) }
                else Text("${pager.currentPage + 1} of ${items.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val ms = (LocalMotion.current * 360).toInt()
            AnimatedContent(items.getOrNull(pager.currentPage)?.second.orEmpty(), transitionSpec = { fadeIn(tween(ms)) togetherWith fadeOut(tween(ms / 2)) }, label = "caption") { Caption(it, edge) }
        }
    }
}

@Composable
private fun Caption(text: String, edge: Dp) { if (text.isNotBlank() && text != "picture") Text(LifeText.plain(text), Modifier.padding(horizontal = edge + 4.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis) }

@Composable
private fun Picture(src: String, caption: String, modifier: Modifier, onMenu: (() -> Unit)?, count: String = "", onOpen: () -> Unit) {
    val pic = rememberPicture(src, 900); val busy by Shrink.working.collectAsState()
    Box(modifier.clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).pointerInput(src) { detectTapGestures(onLongPress = { onMenu?.invoke() }, onTap = { onOpen() }) }
        .semantics { contentDescription = (if (LifeText.isVideo(src)) "Video" else "Photo") + if (caption.isBlank() || caption == "picture") "" else ": $caption" }, contentAlignment = Alignment.Center) {
        pic?.let { androidx.compose.foundation.Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (LifeText.isVideo(src)) Box(Modifier.size(54.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.PlayArrow, null, Modifier.size(32.dp), tint = Color.White) }
        busy[src]?.let { p -> Row(Modifier.align(Alignment.BottomStart).padding(10.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator({ p.coerceAtLeast(0.04f) }, Modifier.size(14.dp), color = Color.White, strokeWidth = 2.dp); Text("  Making it smaller", style = MaterialTheme.typography.labelSmall, color = Color.White) } }
        if (count.isNotEmpty()) Text(count, Modifier.align(Alignment.TopStart).padding(10.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape).padding(horizontal = 9.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall, color = Color.White)
        if (onMenu != null) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)).clickable(onClick = onMenu), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.MoreHoriz, "What to do with this photo", tint = Color.White) }
    }
}

/** Plays one recording at a time. It stops when the page is left. */
@Stable
class SoundPlayer {
    private var player: MediaPlayer? = null
    var playing by mutableStateOf<String?>(null); private set
    var paused by mutableStateOf(false); private set
    var at by mutableIntStateOf(0); internal set
    fun toggle(f: File): Boolean = runCatching {
        val p = player
        if (playing == f.path && p != null) { if (p.isPlaying) { p.pause(); paused = true } else { p.start(); paused = false }; return true }
        stop(); player = MediaPlayer().apply { setDataSource(f.path); prepare(); setOnCompletionListener { stop() }; start() }; playing = f.path; paused = false
    }.onFailure { stop() }.isSuccess
    fun seek(ms: Int) { runCatching { player?.seekTo(ms) }; at = ms }
    fun tick() { at = runCatching { player?.currentPosition }.getOrNull() ?: 0 }
    fun stop() { runCatching { player?.release() }; player = null; playing = null; paused = false; at = 0 }
}

@Composable
fun rememberSounds(): SoundPlayer {
    val s = remember { SoundPlayer() }
    DisposableEffect(Unit) { onDispose { s.stop() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (!s.paused) s.stop() }
    LaunchedEffect(s.playing, s.paused) { while (s.playing != null && !s.paused) { s.tick(); delay(200) } }
    return s
}

internal fun mmss(ms: Long) = "${ms / 60_000}:${"%02d".format(ms / 1000 % 60)}"

/** A recording where it was made: play it, move through it, and its menu. */
@Composable
fun SoundLine(f: File?, name: String, sounds: SoundPlayer, modifier: Modifier = Modifier, note: String = "", progress: Float? = null, onMenu: (() -> Unit)? = null, onError: (String) -> Unit = {}) {
    val on = f != null && sounds.playing == f.path; val length = remember(f?.path, f?.length()) { f?.let { Recordings.length(it) } ?: 0L }
    val busy by Shrink.working.collectAsState()
    Row(modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(20.dp)).background(LifeArea.JOURNAL.color.copy(alpha = 0.10f)).padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(if (f == null) MaterialTheme.colorScheme.surfaceContainerHighest else LifeArea.JOURNAL.color).clickable(enabled = f != null) { if (!sounds.toggle(f!!)) onError("The recording could not be played") }, contentAlignment = Alignment.Center) {
            Icon(if (f == null) Icons.Outlined.GraphicEq else if (on && !sounds.paused) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (on && !sounds.paused) "Pause" else "Play recording", tint = Color.White)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(name.ifBlank { "Recording" }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (on) Slider(sounds.at.toFloat(), { sounds.seek(it.toInt()) }, Modifier.fillMaxWidth().height(24.dp), valueRange = 0f..length.toFloat().coerceAtLeast(1f), colors = SliderDefaults.colors(thumbColor = LifeArea.JOURNAL.color, activeTrackColor = LifeArea.JOURNAL.color))
            val p = progress ?: f?.let { busy[it.path] }
            if (p != null) LinearProgressIndicator({ p }, Modifier.fillMaxWidth().padding(vertical = 4.dp), color = LifeArea.JOURNAL.color)
            Text(if (f == null) "This recording is not on this phone" else (if (on) mmss(sounds.at.toLong()) + " of " else "") + mmss(length) + if (note.isBlank()) "" else "  ·  $note", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onMenu != null) IconButton(onClick = onMenu) { Icon(Icons.Outlined.MoreHoriz, "What to do with this recording") }
    }
}

/** The file behind a recording's address, for a day of the journal. */
@Composable
fun dayRecording(day: Long, file: String, tick: Int = 0): File? { val context = LocalContext.current; return remember(day, file, tick) { Recordings.find(context, journalAudio(day), file) } }
