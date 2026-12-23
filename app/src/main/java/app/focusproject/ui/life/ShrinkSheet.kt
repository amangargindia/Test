package app.focusproject.ui.life

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.focusproject.data.unlessCancelled
import app.focusproject.life.LifeText
import app.focusproject.notes.Attachments
import app.focusproject.notes.Recordings
import app.focusproject.notes.Shrink
import app.focusproject.power.Changes
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Sheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** "3.2 MB", "410 KB". */
fun bytes(n: Long): String = when { n >= 1_000_000_000 -> "%.1f GB".format(n / 1e9); n >= 10_000_000 -> "${n / 1_000_000} MB"; n >= 1_000_000 -> "%.1f MB".format(n / 1e6); n >= 1_000 -> "${n / 1_000} KB"; else -> "$n bytes" }

private val sides = listOf(1080 to "Small", 1600 to "Medium", 2400 to "Large", 0 to "As it is")
private val clips = listOf(480 to "480p", 720 to "720p", 1080 to "1080p", 0 to "As it is")
private val rates = listOf(24 to "Small", 32 to "Clear", 64 to "Rich", 0 to "Exact")

/** One photo, video or recording made smaller: what it is now, what to make of it, and what that comes to before anything is done. */
@Composable
fun ShrinkSheet(vm: AppViewModel, src: String = "", sound: File? = null, onDismiss: () -> Unit) {
    val context = LocalContext.current; val app = vm.app; val p = app.prefs
    val file = remember(src, sound) { sound ?: Attachments.file(context, src) }
    if (file == null) { LaunchedEffect(Unit) { vm.toast("The file is not on this phone"); onDismiss() }; return }
    val video = sound == null && LifeText.isVideo(src); val before = remember { file.length() }
    var side by remember { mutableIntStateOf(if (video) p.videoSide.takeIf { it > 0 } ?: 720 else p.photoSide.takeIf { it > 0 } ?: 1600) }
    var quality by remember { mutableIntStateOf(p.photoQuality) }
    var kbps by remember { mutableIntStateOf(p.audioRate.takeIf { it > 0 } ?: 32) }
    var what by remember { mutableStateOf("") }
    var after by remember { mutableStateOf<Long?>(null) }
    var clip by remember { mutableStateOf<Shrink.Clip?>(null) }
    LaunchedEffect(Unit) { what = withContext(Dispatchers.IO) { runCatching {
        if (sound != null) mmss(Recordings.length(file)) else if (video) Shrink.clip(file).also { clip = it }.let { "${it.width} x ${it.height}, ${mmss(it.ms)}" } else Shrink.pictureSize(file).let { "${it.first} x ${it.second}" } }.getOrDefault("") } }
    LaunchedEffect(side, quality, kbps, clip) { after = null; delay(180); after = runCatching { when { sound != null -> if (file.extension != "wav") before else Shrink.guessSound(Recordings.seconds(file), kbps); video -> clip?.let { Shrink.guessVideo(it, side) }; else -> Shrink.tryPicture(context, src, side, quality) } }.unlessCancelled().getOrNull() }
    val worth = after?.let { it < before * 0.97 } ?: false
    Sheet(onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Make it smaller", style = MaterialTheme.typography.titleLarge)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (sound == null) Thumb(src, "", Modifier.size(84.dp)) else AreaDot(Icons.Outlined.GraphicEq, LifeArea.JOURNAL.color, 56)
                Column { Text(bytes(before) + (after?.let { if (worth) "  to about ${bytes(it)}" else "" } ?: ""), style = MaterialTheme.typography.titleMedium); if (what.isNotBlank()) Text(what, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            when {
                sound != null -> { Text("Sound", style = MaterialTheme.typography.labelLarge); Chips(rates.dropLast(1).map { "${it.first}" to "${it.second}, ${it.first} kbit/s" }, "$kbps") { kbps = it.toInt() } }
                video -> { Text("Size of the picture", style = MaterialTheme.typography.labelLarge); Chips(clips.dropLast(1).map { "${it.first}" to it.second }, "$side") { side = it.toInt() } }
                else -> {
                    Text("Longest side", style = MaterialTheme.typography.labelLarge); Chips(sides.dropLast(1).map { "${it.first}" to "${it.second}, ${it.first}" } + ("0" to "Same"), "$side") { side = it.toInt() }
                    Quality(quality) { quality = it }
                }
            }
            if (after != null && !worth) Text("It is already about as small as this makes it.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Button(enabled = worth, onClick = { onDismiss(); app.appScope.launch { runCatching {
                    if (sound != null) Shrink.sound(file, kbps).length() to before else if (video) Shrink.video(app, src, side).let { it.after to it.before } else Shrink.picture(app, src, side, quality).let { it.after to it.before }
                }.unlessCancelled().onSuccess { (now, was) -> PictureCache.forget(src); app.changed(Changes.LIFE); vm.toast(if (now < was) "${bytes(was)} became ${bytes(now)}" else "It could not be made smaller, so it stays as it was") }.onFailure { vm.toast("It stays as it was: ${it.message ?: "the phone could not do it"}") } } }) { Text("Make it smaller") }
            }
        }
    }
}

@Composable
private fun Quality(value: Int, onChange: (Int) -> Unit) = Column {
    Row { Text("Quality", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge); Text(when { value >= 90 -> "Best"; value >= 78 -> "Very good"; value >= 62 -> "Good"; else -> "Small file" } + ", $value", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    Slider(value.toFloat(), { onChange((it / 2).toInt() * 2) }, valueRange = 40f..96f)
}

/** The sizes new photos, videos and recordings are kept in, and what is attached already. */
@Composable
fun AttachmentSizes(vm: AppViewModel) {
    val app = vm.app; val p = app.prefs
    var side by remember { mutableIntStateOf(p.photoSide) }; var quality by remember { mutableIntStateOf(p.photoQuality) }; var clip by remember { mutableIntStateOf(p.videoSide) }; var rate by remember { mutableIntStateOf(p.audioRate) }
    val all by Shrink.all.collectAsState(); var round by remember { mutableIntStateOf(0) }
    val survey by produceState<Shrink.Survey?>(null, side, clip, rate, all?.finished, round) { value = null; value = runCatching { Shrink.survey(app) }.unlessCancelled().getOrNull() }
    LifeCard("Photos", icon = Icons.Outlined.Photo, tint = LifeArea.JOURNAL.color) {
        Text("Longest side of a photo you attach", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Chips(sides.map { "${it.first}" to it.second + if (it.first > 0) ", ${it.first}" else "" }, "$side") { side = it.toInt(); p.photoSide = side }
        if (side > 0) { Spacer(Modifier.height(10.dp)); Quality(quality) { quality = it; p.photoQuality = it } } else Text("The very file from the camera, with everything it wrote in it, such as the place.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    LifeCard("Videos", icon = Icons.Outlined.Movie, tint = LifeArea.CALENDAR.color) {
        Text("A video can be used as soon as it is attached and is made smaller behind it.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Chips(clips.map { "${it.first}" to it.second }, "$clip") { clip = it.toInt(); p.videoSide = clip }
    }
    LifeCard("Recordings", icon = Icons.Outlined.GraphicEq, tint = LifeArea.HABITS.color) {
        Text("What you dictate is kept in full while it is written down, then in this size. A minute takes ${if (rate <= 0) bytes(1_920_000) else bytes(rate * 7_500L)}.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Chips(rates.map { "${it.first}" to it.second + if (it.first > 0) ", ${it.first} kbit/s" else "" }, "$rate") { rate = it.toInt(); p.audioRate = rate }
    }
    LifeCard("Attached already", icon = Icons.Outlined.Compress, tint = LifeArea.MONEY.color) {
        val s = survey; val a = all
        if (s != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) { Stat(bytes(s.photoBytes), "${s.photos} photo${if (s.photos == 1) "" else "s"}"); Stat(bytes(s.videoBytes), "${s.videos} video${if (s.videos == 1) "" else "s"}"); Stat(bytes(s.soundBytes), "${s.sounds} recording${if (s.sounds == 1) "" else "s"}") }
            Spacer(Modifier.height(10.dp))
        } else if (a == null) Text("Looking at what is there.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        when {
            a != null && !a.finished -> { LinearProgressIndicator({ if (a.of == 0) 0f else a.done.toFloat() / a.of }, Modifier.fillMaxWidth()); Row(verticalAlignment = Alignment.CenterVertically) { Text(if (a.of == 0) "Starting" else "${a.done} of ${a.of}, ${bytes(a.saved)} won so far. You can leave this page.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall); TextButton(onClick = { Shrink.stopAll(app); round++ }) { Text("Stop") } } }
            s != null && s.todo.isNotEmpty() -> { Text("${s.todo.size} could be smaller with the sizes above, together ${bytes(s.todo.sumOf { it.length() })} now. The bigger files are not kept.", style = MaterialTheme.typography.bodyMedium); FilledTonalButton(onClick = { Shrink.startAll(app) }, Modifier.padding(top = 8.dp)) { Text("Make them smaller") } }
            s != null -> Text(if (a?.finished == true && a.saved > 0) "Done: ${bytes(a.saved)} won." else "Nothing here would get smaller with the sizes above.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
