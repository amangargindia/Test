package app.focusproject.ui.life

import android.content.Context
import android.content.Intent
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import app.focusproject.data.LifeItem
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifePeople
import app.focusproject.life.LifeText
import app.focusproject.notes.Attachments
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.FullPage
import app.focusproject.ui.WritingLook
import app.focusproject.ui.calendar.DayPicker
import app.focusproject.ui.mentionOffer
import app.focusproject.ui.wholeLinks
import kotlinx.coroutines.delay
import java.io.File

/** Sends a photo, a video or a recording to another app. */
fun shareFile(context: Context, f: File, mime: String): Boolean = runCatching {
    // Only some folders may be read by other apps, so what is shared from elsewhere is copied into one of them first.
    val at = if (f.parentFile?.name == "attachments") f else File(context.cacheDir, "exports").apply { mkdirs() }.let { d -> File(d, f.name).also { f.copyTo(it, overwrite = true) } }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".exports", at)
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.isSuccess

/** How far a picture is zoomed in, and where. */
internal class Zoom {
    var scale by mutableFloatStateOf(1f); var at by mutableStateOf(Offset.Zero)
    fun by(z: Float, pan: Offset, centre: Offset, box: IntSize) {
        val s = (scale * z).coerceIn(1f, 6f); val c = Offset(centre.x - box.width / 2f, centre.y - box.height / 2f)
        at = if (s == 1f) Offset.Zero else hold((at - c) * (s / scale) + c + pan, s, box); scale = s
    }
    private fun hold(o: Offset, s: Float, box: IntSize): Offset { val x = box.width * (s - 1) / 2; val y = box.height * (s - 1) / 2; return Offset(o.x.coerceIn(-x, x), o.y.coerceIn(-y, y)) }
    fun toggle(p: Offset, box: IntSize) = if (scale > 1f) { scale = 1f; at = Offset.Zero } else by(2.6f, Offset.Zero, p, box)
}

/** Two fingers zoom, and one moves a picture that is zoomed in; one finger on a picture at its own size is left to the page. */
internal fun Modifier.pinch(z: Zoom?) = pointerInput(z) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        do {
            val e = awaitPointerEvent()
            if (z != null && (z.scale > 1f || e.changes.count { it.pressed } > 1)) { z.by(e.calculateZoom(), e.calculatePan(), e.calculateCentroid().let { c -> if (c == Offset.Unspecified) Offset(size.width / 2f, size.height / 2f) else c }, size); e.changes.forEach { if (it.positionChanged()) it.consume() } }
        } while (e.changes.any { it.pressed })
    }
}
internal fun Modifier.zoomed(z: Zoom?) = graphicsLayer { if (z != null) { scaleX = z.scale; scaleY = z.scale; translationX = z.at.x; translationY = z.at.y } }

/**
 * Photos and videos over the whole screen: swipe for the next one, pinch or tap twice to look closer, tap once for only
 * the picture. The caption is written right on it; people named in it with @ get the photo on their page.
 */
@Composable
fun PhotoPages(vm: AppViewModel, photos: List<LifeItem>, start: Int, onDismiss: () -> Unit, onCaption: (LifeItem, String) -> Unit = { p, t -> vm.run { vm.app.life.put(p.copy(title = t)) } }) {
    if (photos.isEmpty()) { LaunchedEffect(Unit) { onDismiss() }; return }
    val life = vm.app.life; val context = LocalContext.current
    val items by life.items.collectAsState(); val people = remember(items) { LifePeople.people(items) }
    val pager = rememberPagerState(start.coerceIn(0, photos.lastIndex)) { photos.size }
    var bare by remember { mutableStateOf(false) }; var pickDay by remember { mutableStateOf(false) }; var delete by remember { mutableStateOf(false) }; var smaller by remember { mutableStateOf(false) }
    val p = photos[pager.currentPage.coerceIn(0, photos.lastIndex)]
    val zoom = remember(p.id, p.url) { Zoom() }
    var text by remember(p.id, p.url) { mutableStateOf(TextFieldValue(p.title.takeIf { it != "picture" }.orEmpty(), TextRange(p.title.length))) }
    fun keep() { val t = text.text.trim(); if (t != p.title.trim() && !(t.isEmpty() && p.title == "picture")) onCaption(p, t) }
    // A caption is saved when another photo is swiped to and when the page is left.
    DisposableEffect(p.id, p.url) { onDispose { keep() } }
    val file = remember(p.url) { Attachments.file(context, p.url) }
    FullPage(onDismiss) {
        BackHandler { onDismiss() }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = zoom.scale == 1f, pageSpacing = 16.dp, key = { photos.getOrNull(it)?.let { x -> x.id + x.url } ?: it }) { i ->
                val x = photos[i]
                if (LifeText.isVideo(x.url)) VideoBox(remember(x.url) { Attachments.file(context, x.url) }, i == pager.settledPage, !bare) { bare = !bare }
                else {
                    val pic = rememberPicture(x.url, 1600); val z = if (i == pager.currentPage) zoom else null
                    Box(Modifier.fillMaxSize().pinch(z).pointerInput(z) { detectTapGestures(onDoubleTap = { z?.toggle(it, size) }, onTap = { bare = !bare }) }, contentAlignment = Alignment.Center) {
                        pic?.let { Image(it.asImageBitmap(), LifeText.plain(x.title).ifBlank { "Photo" }, Modifier.fillMaxSize().zoomed(z), contentScale = ContentScale.Fit) }
                    }
                }
            }
            AnimatedVisibility(!bare, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
                Row(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.5f)).statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = Color.White) }
                    Column(Modifier.weight(1f)) { Text(LifeLogic.dayLabel(p.day), style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1); Text("${pager.currentPage + 1} of ${photos.size}" + (file?.let { "  ·  " + bytes(it.length()) } ?: ""), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f)) }
                    if (p.id.isNotEmpty()) IconButton(onClick = { pickDay = true }) { Icon(Icons.Outlined.Event, "Change its date", tint = Color.White) }
                    if (file != null) { IconButton(onClick = { smaller = true }) { Icon(Icons.Outlined.Compress, "Make it smaller", tint = Color.White) }
                        IconButton(onClick = { if (!shareFile(context, file, if (LifeText.isVideo(p.url)) "video/*" else "image/*")) vm.toast("It could not be shared") }) { Icon(Icons.Outlined.Share, "Share", tint = Color.White) } }
                    if (p.id.isNotEmpty()) IconButton(onClick = { delete = true }) { Icon(Icons.Outlined.Delete, "Delete photo", tint = Color.White) }
                }
            }
            AnimatedVisibility(!bare, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
                Column(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).navigationBarsPadding().imePadding().padding(horizontal = 18.dp, vertical = 12.dp)) {
                    mentionOffer(text, people, items) { text = it }?.invoke()
                    androidx.compose.foundation.text.BasicTextField(text, { text = wholeLinks(text, it) }, Modifier.fillMaxWidth(), textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White), cursorBrush = SolidColor(Color.White), maxLines = 5, visualTransformation = WritingLook(people, Color(0xFFB9A3FF), Color(0xFFFFC46B)),
                        decorationBox = { inner -> Box { if (text.text.isEmpty()) Text("Write a caption, @ for people", style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.7f)); inner() } })
                }
            }
        }
    }
    if (pickDay) DayPicker(p.day ?: LifeLogic.today(), { pickDay = false }, title = "When was this") { d -> val t = text.text.trim(); vm.run { life.movePhoto(p.copy(title = t), d) }; if (photos.size == 1) onDismiss() }
    if (delete) ConfirmDelete(if (LifeText.isVideo(p.url)) "this video" else "this photo", onDismiss = { delete = false }) { vm.run { life.deletePhoto(p) }; if (photos.size == 1) onDismiss() }
    if (smaller) ShrinkSheet(vm, p.url) { smaller = false }
}

/** A video with a line to move through it. Tap for only the picture; the round button plays. */
@Composable
private fun VideoBox(f: File?, here: Boolean, controls: Boolean, onTap: () -> Unit) {
    if (f == null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("This video is not on this phone", color = Color.White) }; return }
    var view by remember { mutableStateOf<VideoView?>(null) }; var playing by remember { mutableStateOf(false) }; var at by remember { mutableIntStateOf(0) }; var length by remember { mutableIntStateOf(0) }
    LaunchedEffect(here) { if (!here) { view?.pause(); playing = false } }
    LaunchedEffect(playing) { while (playing) { at = view?.currentPosition ?: 0; delay(250) } }
    Box(Modifier.fillMaxSize().clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClick = onTap), contentAlignment = Alignment.Center) {
        AndroidView({ c -> VideoView(c).apply { setVideoPath(f.path); setOnPreparedListener { length = it.duration; seekTo(1) }; setOnCompletionListener { playing = false; at = 0; seekTo(1) }; setOnErrorListener { _, _, _ -> true }; view = this } }, onRelease = { it.stopPlayback(); view = null })
        if (controls || !playing) Box(Modifier.size(68.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape).clickable { view?.let { v -> if (playing) v.pause() else v.start(); playing = !playing } }, contentAlignment = Alignment.Center) { if (playing) Icon(Icons.Outlined.Pause, "Pause", Modifier.size(36.dp), tint = Color.White) else Icon(Icons.Outlined.PlayArrow, "Play", Modifier.size(40.dp), tint = Color.White) }
        if (controls && length > 0) Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 18.dp, end = 18.dp, bottom = 76.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(mmss(at.toLong()), style = MaterialTheme.typography.labelSmall, color = Color.White)
            Slider(at.toFloat(), { at = it.toInt(); view?.seekTo(at) }, Modifier.weight(1f).padding(horizontal = 8.dp), valueRange = 0f..length.toFloat(), colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.3f)))
            Text(mmss(length.toLong()), style = MaterialTheme.typography.labelSmall, color = Color.White)
        }
    }
}
