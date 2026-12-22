package app.focusproject.ui.life

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifePeople
import app.focusproject.life.LifeText
import app.focusproject.notes.Attachments
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.appear
import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/** Photos of a day, newest first within it. */
private val newest = compareByDescending<LifeItem> { it.day ?: 0 }.thenByDescending { it.at ?: it.createdAt }

/** Adds photos and videos to the day they were taken on. Returns how many. */
internal suspend fun addTaken(vm: AppViewModel, context: android.content.Context, uris: List<android.net.Uri>, caption: String = ""): Int = uris.count { u ->
    try { val t = Attachments.importMedia(context, u); vm.app.life.put(LifeItem(kind = LifeKind.PHOTO, url = t.src, title = caption, day = t.at?.let { LifeLogic.dayOf(it) } ?: LifeLogic.today(), at = t.at)); true } catch (e: CancellationException) { throw e } catch (e: Throwable) { vm.toast(e.message ?: "A photo could not be added"); false }
}

/**
 * Photos as albums: one for each month, with its best place to start, or one for each person. An album opens day by day.
 */
@Composable
internal fun PhotosPage(vm: AppViewModel, nav: NavHostController, startAdd: Boolean) {
    val items by vm.app.life.items.collectAsState(); val context = LocalContext.current
    val photos = remember(items) { items.filter { it.kind == LifeKind.PHOTO }.sortedWith(newest) }; val people = remember(items) { LifePeople.people(items) }
    var by by rememberSaveable { mutableIntStateOf(0) }; var album by rememberSaveable { mutableStateOf("") }; var show by remember { mutableStateOf<String?>(null) }; var adding by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris -> if (uris.isNotEmpty()) { adding = true; vm.run { try { val n = addTaken(vm, context, uris); if (n > 0) vm.toast(if (n == 1) "Added to the day it was taken" else "$n added, each to the day it was taken") } finally { adding = false } } } }
    fun add() = pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
    var added by rememberSaveable { mutableStateOf(!startAdd) }; LaunchedEffect(Unit) { if (!added) { added = true; add() } }
    val person = album.takeIf { it.startsWith("p:") }?.let { id -> people.firstOrNull { it.id == id.drop(2) } }
    val inside = remember(photos, album, person) { when { album.isEmpty() -> emptyList(); person != null -> photos.filter { LifePeople.isAbout(it.title, person, people) || LifePeople.isAbout(it.body, person, people) }; else -> photos.filter { monthKey(it) == album } } }
    BackHandler(album.isNotEmpty()) { album = "" }
    LaunchedEffect(inside.isEmpty()) { if (album.isNotEmpty() && inside.isEmpty()) album = "" }
    LifeScaffold(when { album.isEmpty() -> "Photos"; person != null -> person.title; else -> YearMonth.parse(album).format(DateTimeFormatter.ofPattern("MMMM yyyy")) }, nav, actions = { if (person != null) TextButton(onClick = { nav.navigate("life/person/${person.id}") }) { Text("Their page") } }, fab = {
        FloatingActionButton(onClick = { if (!adding) add() }, containerColor = Shelf.PHOTOS.tint, contentColor = Color.White) { if (adding) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp) else Icon(Icons.Outlined.AddPhotoAlternate, "Add photos") }
    }) { pad ->
        Column(Modifier.padding(pad)) {
            if (photos.isEmpty()) { Hint("Photos from your entries collect here, sorted by the day they were taken. Name people in a caption with @ and the photo is in their album too."); return@Column }
            if (album.isEmpty()) {
                Segments(listOf("By month", "By person"), by, tint = Shelf.PHOTOS.tint) { by = it }
                if (by == 0) Albums(remember(photos) { photos.groupBy(::monthKey) }) { album = it } else PeopleAlbums(photos, people) { album = "p:" + it.id }
            } else LazyVerticalGrid(GridCells.Fixed(3), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                inside.groupBy { it.day }.forEach { (d, l) ->
                    item(key = "d$d", span = { GridItemSpan(maxLineSpan) }) { Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 12.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text(d?.let { LifeLogic.date(it).format(DateTimeFormatter.ofPattern(if (person == null) "EEEE d" else "d MMMM yyyy")) } ?: "No date", style = MaterialTheme.typography.titleSmall); Text("${l.size} photo${if (l.size == 1) "" else "s"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        if (d != null) IconButton(onClick = { nav.navigate("life/entry/$d") }) { Icon(Icons.Outlined.Edit, "Open this day's entry", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    } }
                    items(l, key = { it.id }) { p -> Thumb(p.url, LifeText.plain(p.title), Modifier.aspectRatio(1f), 360) { show = p.id } }
                }
            }
        }
    }
    show?.let { id -> PhotoPages(vm, inside, inside.indexOfFirst { it.id == id }.coerceAtLeast(0), { show = null }) }
}

private fun monthKey(p: LifeItem) = YearMonth.from(LifeLogic.date(p.day ?: LifeLogic.dayOf(p.createdAt))).toString()

@Composable
private fun Albums(months: Map<String, List<LifeItem>>, onOpen: (String) -> Unit) = LazyVerticalGrid(GridCells.Adaptive(150.dp), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    months.entries.groupBy { it.key.take(4) }.forEach { (year, l) ->
        if (year != "${LocalDate.now().year}") item(key = year, span = { GridItemSpan(maxLineSpan) }) { Text(year, Modifier.padding(start = 6.dp, top = 12.dp), style = MaterialTheme.typography.titleMedium) }
        items(l, key = { it.key }) { (m, photos) ->
            // The cover is a captioned photo when there is one: somebody thought it worth a word.
            val cover = photos.firstOrNull { it.title.isNotBlank() && !LifeText.isVideo(it.url) } ?: photos.first()
            Box(Modifier.aspectRatio(0.92f).appear(l.indexOfFirst { it.key == m }).clip(RoundedCornerShape(22.dp)).clickable { onOpen(m) }) {
                Thumb(cover.url, "", Modifier.fillMaxSize(), 480) { onOpen(m) }
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)))).padding(start = 14.dp, end = 14.dp, top = 34.dp, bottom = 12.dp)) {
                    Text(YearMonth.parse(m).format(DateTimeFormatter.ofPattern("MMMM")), style = MaterialTheme.typography.titleMedium, color = Color.White); Text("${photos.size} photo${if (photos.size == 1) "" else "s"} on ${photos.map { it.day }.distinct().size} day${if (photos.map { it.day }.distinct().size == 1) "" else "s"}", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.9f))
                }
            }
        }
    }
}

@Composable
private fun PeopleAlbums(photos: List<LifeItem>, people: List<LifeItem>, onOpen: (LifeItem) -> Unit) {
    val with = remember(photos, people) { people.map { p -> p to photos.filter { LifePeople.isAbout(it.title, p, people) || LifePeople.isAbout(it.body, p, people) } }.filter { it.second.isNotEmpty() }.sortedByDescending { it.second.size } }
    if (with.isEmpty()) { Hint("Write @ and a name in a photo's caption, and that person gets an album here."); return }
    LazyVerticalGrid(GridCells.Adaptive(150.dp), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(with, key = { it.first.id }) { (p, l) -> Column(Modifier.appear(with.indexOfFirst { it.first.id == p.id }).clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).clickable { onOpen(p) }) {
            Thumb(l.first().url, "", Modifier.fillMaxWidth().aspectRatio(1.25f), 480) { onOpen(p) }
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) { Avatar(p, 34); Column(Modifier.padding(start = 10.dp)) { Text(p.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis); Text("${l.size} photo${if (l.size == 1) "" else "s"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        } }
    }
}

/** All photos over the whole screen, starting at the one with address or id [at]; only those about a person when [q] is their id. */
@Composable
fun PhotoViewer(vm: AppViewModel, nav: NavHostController, at: String, q: String) {
    val items by vm.app.life.items.collectAsState(); val people = remember(items) { LifePeople.people(items) }; val person = people.firstOrNull { it.id == q }
    val photos = remember(items, q) { items.filter { it.kind == LifeKind.PHOTO && (person == null || LifePeople.isAbout(it.title, person, people)) }.sortedWith(newest) }
    val start = remember(at, photos.isEmpty()) { photos.indexOfFirst { it.url == at || it.id == at }.coerceAtLeast(0) }
    Box(Modifier.fillMaxSize().background(Color.Black)) { if (photos.isNotEmpty()) PhotoPages(vm, photos, start, { nav.popBackStack() }) }
}
