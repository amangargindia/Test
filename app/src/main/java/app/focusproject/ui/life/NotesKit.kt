package app.focusproject.ui.life

import androidx.compose.foundation.LocalIndication
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridItemScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.life.*
import app.focusproject.ui.LocalMotion
import app.focusproject.ui.sink

/* What notes and notebooks look like, wherever they are shown: on the notes page, in a notebook, on the front page of Life. */

/** The picture on a notebook's cover, by its name in [LifeNotes.COVERS]. */
fun coverIcon(name: String): ImageVector = when (name) {
    "idea" -> Icons.Outlined.Lightbulb; "work" -> Icons.Outlined.Work; "study" -> Icons.Outlined.School; "home" -> Icons.Outlined.Home; "heart" -> Icons.Outlined.FavoriteBorder; "food" -> Icons.Outlined.Restaurant
    "travel" -> Icons.Outlined.Flight; "code" -> Icons.Outlined.Code; "music" -> Icons.Outlined.MusicNote; "sport" -> Icons.Outlined.FitnessCenter; "money" -> Icons.Outlined.Payments; "health" -> Icons.Outlined.MedicalServices
    "star" -> Icons.Outlined.StarBorder; "people" -> Icons.Outlined.People; "art" -> Icons.Outlined.Palette; else -> Icons.Outlined.Book
}
fun bookColor(b: LifeItem) = Color(LifeNotes.color(b))
internal fun notes(n: Int) = if (n == 1) "1 note" else "$n notes"

/** When something was, short: the time today, else the day. */
internal fun whenShort(ms: Long): String { val d = LifeLogic.dayOf(ms); val today = LifeLogic.today()
    return if (d == today) java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalTime().toString().take(5) else if (d == today - 1) "yesterday" else LifeLogic.date(d).format(java.time.format.DateTimeFormatter.ofPattern(if (LifeLogic.date(d).year == java.time.LocalDate.now().year) "d MMM" else "d MMM yyyy")) }

private val bound = RoundedCornerShape(topStart = 7.dp, bottomStart = 7.dp, topEnd = 18.dp, bottomEnd = 18.dp)

/** A notebook as a small notebook: its colour, a spine, its picture, and its name. */
@Composable
internal fun BookTile(name: String, color: Color, icon: ImageVector, count: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val ink = inkOn(color); val press = remember { MutableInteractionSource() }
    Box(modifier.sink(press).aspectRatio(0.86f).clip(bound).background(color).then(if (onClick != null) Modifier.clickable(press, LocalIndication.current, onClick = onClick) else Modifier)) {
        Box(Modifier.width(11.dp).fillMaxHeight().background(Color.Black.copy(alpha = 0.18f)))
        Column(Modifier.fillMaxSize().padding(start = 21.dp, end = 10.dp, top = 12.dp, bottom = 10.dp)) {
            Icon(icon, null, Modifier.size(26.dp), tint = ink)
            Spacer(Modifier.weight(1f))
            Text(name, style = MaterialTheme.typography.titleSmall, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (count.isNotEmpty()) Text(count, style = MaterialTheme.typography.labelSmall, color = ink, maxLines = 1)
        }
    }
}

/** The place of a notebook that is not there yet. */
@Composable
internal fun NewBookTile(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme.outline; val press = remember { MutableInteractionSource() }
    Column(modifier.sink(press).aspectRatio(0.86f).clip(bound).clickable(press, LocalIndication.current, onClick = onClick)
        .drawBehind { drawRoundRect(c, cornerRadius = CornerRadius(14.dp.toPx()), topLeft = androidx.compose.ui.geometry.Offset(1.dp.toPx(), 1.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()), style = Stroke(1.3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))) },
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Outlined.Add, null, tint = MaterialTheme.colorScheme.primary); Text("New notebook", Modifier.padding(horizontal = 8.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** A small mark with a notebook's colour and name. */
@Composable
internal fun BookMark(b: LifeItem, modifier: Modifier = Modifier) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(width = 7.dp, height = 11.dp).background(bookColor(b), RoundedCornerShape(topStart = 1.dp, bottomStart = 1.dp, topEnd = 3.dp, bottomEnd = 3.dp)))
    Text(LifeText.plain(b.title), Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** How far a checklist is. */
@Composable
internal fun ChecksLine(done: Int, all: Int, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    val part by animateFloatAsState(done.toFloat() / all.coerceAtLeast(1), tween((LocalMotion.current * 700).toInt(), easing = FastOutSlowInEasing), label = "ticks")
    LinearProgressIndicator({ part }, Modifier.weight(1f).height(4.dp).clip(CircleShape), trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, drawStopIndicator = {})
    Text(if (done == all) "All done" else "$done of $all", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * A note in a list: as a card with how it begins, or as one line of a list. [words] is what stands there instead of its
 * beginning (what was searched for). A long press begins to choose; [chosen] is null while nothing is being chosen.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NoteTile(n: LifeItem, book: LifeItem?, card: Boolean, modifier: Modifier = Modifier, words: AnnotatedString? = null, chosen: Boolean? = null, onLong: (() -> Unit)? = null, onOpen: () -> Unit) {
    val name = remember(n.title, n.body) { LifeNotes.name(n) }; val how = remember(n.title, n.body, card) { LifeNotes.preview(n, if (card) 240 else 140) }; val (done, all) = remember(n.body) { LifeNotes.checks(n.body) }; val pic = remember(n.body) { LifeText.pictures(n.body).firstOrNull() }; val sound = remember(n.body) { LifeText.sounds(n.body).isNotEmpty() }
    val c = MaterialTheme.colorScheme; val on = chosen == true; val shape = RoundedCornerShape(20.dp); val press = remember { MutableInteractionSource() }
    val ground by animateColorAsState(if (on) c.primaryContainer else c.surfaceContainerLow, tween((LocalMotion.current * 300).toInt()), label = "chosen")
    Column(modifier.fillMaxWidth().sink(press).clip(shape).background(ground).border(if (on) 2.dp else 0.dp, if (on) c.primary else Color.Transparent, shape).semantics { if (chosen != null) selected = on }
        .combinedClickable(press, LocalIndication.current, onLongClickLabel = if (onLong != null) "Choose this note" else null, onLongClick = onLong, onClick = onOpen)) {
        if (card && pic != null) Box { NotePicture(pic, Modifier.fillMaxWidth().height(112.dp)) }
        Row(Modifier.padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 12.dp)) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = if (card) 3 else 1, overflow = TextOverflow.Ellipsis)
                    if (on) Icon(Icons.Outlined.CheckCircle, "Chosen", Modifier.padding(start = 6.dp).size(18.dp), tint = c.primary) else if (n.flag) Icon(Icons.Outlined.PushPin, "Pinned", Modifier.padding(start = 6.dp).size(16.dp).graphicsLayer { rotationZ = 30f }, tint = c.primary)
                }
                if (words != null) Text(words, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
                else if (how.isNotBlank()) Text(how, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = if (card) 7 else 2, overflow = TextOverflow.Ellipsis)
                if (all > 0) ChecksLine(done, all, Modifier.padding(top = 8.dp))
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (book != null) BookMark(book, Modifier.weight(1f, fill = false).padding(end = 10.dp))
                    if (sound) Icon(Icons.Outlined.GraphicEq, "Has a recording", Modifier.padding(end = 6.dp).size(14.dp), tint = c.onSurfaceVariant)
                    if (book == null) Spacer(Modifier.weight(1f)); Text(whenShort(n.updatedAt), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, maxLines = 1)
                }
            }
            if (!card && pic != null) NotePicture(pic, Modifier.padding(start = 12.dp).size(68.dp).clip(RoundedCornerShape(12.dp)))
        }
    }
}

@Composable
private fun NotePicture(src: String, modifier: Modifier) { val pic = rememberPicture(src, 480)
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) { pic?.let { androidx.compose.foundation.Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }; if (LifeText.isVideo(src)) Icon(Icons.Outlined.PlayCircle, "Video", tint = Color.White) } }

/** As [app.focusproject.ui.glide], for a page of cards. */
@Composable
internal fun LazyStaggeredGridItemScope.glide(): Modifier { val ms = (LocalMotion.current * 520).toInt(); return if (ms == 0) Modifier else Modifier.animateItem(tween(ms), tween(ms, easing = FastOutSlowInEasing), tween(ms / 2)) }

/** Opens a new note: in a notebook, spoken, with a name or a text already there. */
internal fun NavHostController.newNote(book: String? = null, voice: Boolean = false, title: String = "", text: String = "") = navigate(newNoteAt(book, voice, title, text))
internal fun newNoteAt(book: String? = null, voice: Boolean = false, title: String = "", text: String = "") =
    "life/note/new?book=${android.net.Uri.encode(book.orEmpty())}&voice=${if (voice) "1" else ""}&title=${android.net.Uri.encode(title)}&text=${android.net.Uri.encode(text)}"

/** Notes as lines inside a card of another page: the notebook's colour, the name, the words. */
@Composable
internal fun NoteLines(list: List<LifeItem>, items: List<LifeItem>, onOpen: (LifeItem) -> Unit) = Column { list.forEachIndexed { i, n -> val book = remember(items, n.ref) { items.firstOrNull { it.id == n.ref && it.kind == app.focusproject.data.LifeKind.NOTEBOOK } }; val how = remember(n.title, n.body) { LifeNotes.preview(n, 120).replace('\n', ' ') }
    if (i > 0) HorizontalDivider(Modifier.padding(start = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(10.dp)).clickable { onOpen(n) }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(book?.let(::bookColor) ?: LifeArea.NOTES.color.copy(alpha = 0.45f), CircleShape))
        Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) { Text(LifeNotes.name(n), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis); if (how.isNotBlank()) Text(how, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        if (n.flag) Icon(Icons.Outlined.PushPin, "Pinned", Modifier.size(16.dp).graphicsLayer { rotationZ = 30f }, tint = MaterialTheme.colorScheme.onSurfaceVariant) else Text(whenShort(n.updatedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } } }

/** The notebook a new note goes into when none was said. */
internal fun usualBook(prefs: app.focusproject.data.Prefs, items: List<LifeItem>): String? { val want = prefs.noteBook; val live = LifeNotes.books(items)
    return if (want == "LAST") items.filter { it.kind == app.focusproject.data.LifeKind.NOTE && live.any { b -> b.id == it.ref } }.maxByOrNull { it.updatedAt }?.ref else live.firstOrNull { it.id == want }?.id }

/** Chooses the notebook for a note, or for several; a new one can be made on the way. [onPick] gets null for none. */
@Composable
internal fun BookSheet(vm: app.focusproject.ui.AppViewModel, items: List<LifeItem>, now: String?, title: String = "Put it in", onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    val books = remember(items) { LifeNotes.books(items).sortedBy { it.title.lowercase() } }; val count = remember(items) { LifeNotes.byBook(items).mapValues { it.value.size } }
    FindSheet(title, "Find a notebook, or name a new one", onDismiss) { q ->
        val fits = books.filter { q.isEmpty() || it.title.contains(q, true) }
        items(fits.size, key = { fits[it].id }) { i -> val b = fits[i]; FoundRow(coverIcon(b.extra), LifeText.plain(b.title), bookColor(b), if (b.id == now) "It is here now" else notes(count[b.id] ?: 0)) { onDismiss(); onPick(b.id) } }
        if (q.isNotEmpty() && books.none { it.title.trim().equals(q, true) }) item(key = "new") { FoundRow(Icons.Outlined.Add, "New notebook \"$q\"", LifeArea.NOTES.color) { onDismiss(); vm.run { onPick(vm.app.life.notebookNamed(q, true).id) } } }
        if (q.isEmpty() && now != null) item(key = "none") { FoundRow(Icons.Outlined.LayersClear, "No notebook", MaterialTheme.colorScheme.outline) { onDismiss(); onPick(null) } }
        if (q.isEmpty() && books.isEmpty()) item(key = "hint") { NothingFound("No notebooks yet. Write a name to make the first one.") }
    }
}
