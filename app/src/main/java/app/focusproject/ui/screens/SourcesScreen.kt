package app.focusproject.ui.screens

import app.focusproject.ui.life.rememberOpenOf
import androidx.compose.runtime.saveable.rememberSaveable
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.data.Source
import app.focusproject.data.SourceKind
import app.focusproject.data.SourceTarget
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.EmptyState
import app.focusproject.ui.HGap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Source files live in the app's own storage, so they stay when the original is moved or deleted. */
object SourceFiles {
    fun dir(context: Context) = File(context.filesDir, "sources").apply { mkdirs() }

    /** A document as it was copied in: the name it has here, the name it had, and its type. */
    data class Copied(val file: String, val name: String, val mime: String)

    /**
     * Copies a picked document in, under a name of its own: what is there already is never written over, because the
     * copy may fail, and the source may be left without saving.
     */
    suspend fun copyIn(context: Context, uri: Uri, sourceId: String): Copied = withContext(Dispatchers.IO) {
        val cr = context.contentResolver
        val display = runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: "file"
        val mime = cr.getType(uri) ?: "application/octet-stream"
        val ext = display.substringAfterLast('.', "").take(8).filter { it.isLetterOrDigit() }.ifBlank { if (mime == "application/pdf") "pdf" else "bin" }
        val name = generateSequence(1) { it + 1 }.map { n -> if (n == 1) "$sourceId.$ext" else "$sourceId-$n.$ext" }.first { !File(dir(context), it).exists() }
        app.focusproject.notes.Attachments.copy(context, uri, File(dir(context), name))
        Copied(name, display, mime)
    }

    /** Takes away copies that were made for a form and never saved; the documents they were made from are untouched. */
    suspend fun forget(context: Context, copies: List<String>) = withContext(Dispatchers.IO) { copies.forEach { File(dir(context), it).delete() } }

    /** True when the source is an HTML file that runs in the app's own viewer. */
    fun isPage(s: Source) = s.file.isNotBlank() && app.focusproject.ui.HtmlViewerActivity.isHtml(s.file, s.mime)

    fun open(context: Context, s: Source): Boolean = runCatching {
        if (isPage(s)) return app.focusproject.ui.HtmlViewerActivity.open(context, "sources/${s.file}", s.title)
        val intent = if (s.file.isNotBlank()) {
            val f = File(dir(context), s.file)
            val uri = FileProvider.getUriForFile(context, context.packageName + ".exports", f)
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, s.mime.ifBlank { "*/*" }).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else Intent(Intent.ACTION_VIEW, Uri.parse(s.url))
        context.startActivity(Intent.createChooser(intent, s.title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    fun size(context: Context, s: Source): Long = if (s.file.isBlank()) 0 else File(dir(context), s.file).length()
}

fun sourceIcon(kind: String): ImageVector = when (kind) {
    SourceKind.PDF -> Icons.Outlined.PictureAsPdf
    SourceKind.VIDEO -> Icons.Outlined.PlayCircle
    SourceKind.ARTICLE -> Icons.AutoMirrored.Outlined.Article
    SourceKind.BOOK -> Icons.AutoMirrored.Outlined.MenuBook
    SourceKind.PAGE -> Icons.Outlined.Code
    else -> Icons.Outlined.LibraryBooks
}

/** The Sources tab of Notes: long-term references, kept apart from your notes. */
@Composable
fun SourcesPane(vm: AppViewModel, nav: NavHostController, query: String, adding: Boolean, onAddingDone: () -> Unit) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val sources by vm.sources.collectAsStateWithLifecycle()
    val allNotesForLinks by remember { vm.repo.dao.observeAllNotes() }.collectAsState(emptyList())
    val noteById = remember(allNotesForLinks) { allNotesForLinks.filter { it.deletedAt == null }.associateBy { it.id } }
    val links by vm.sourceLinks.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    var kind by remember { mutableStateOf<String?>(null) }
    var toLearnOnly by remember { mutableStateOf(false) }
    val allPaneMistakes by vm.mistakes.collectAsStateWithLifecycle()
    val paneMistakes = remember(allPaneMistakes) { allPaneMistakes.filter { it.deletedAt == null }.associateBy { it.id } }
    var editing by rememberOpenOf<Source>()
    val context = LocalContext.current
    val q = query.trim().lowercase()
    val shown = sources.filter { s ->
        (q.isNotEmpty() || s.projectId == project?.id) && (kind == null || s.kind == kind) && (!toLearnOnly || s.toLearn) &&
            (q.isEmpty() || listOf(s.title, s.author, s.description, s.url).any { q in it.lowercase() })
    }
    Column {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(kind == null && !toLearnOnly, { kind = null; toLearnOnly = false }, label = { Text("All") })
            FilterChip(toLearnOnly, { toLearnOnly = !toLearnOnly }, label = { Text("To learn") }, leadingIcon = { Icon(Icons.Outlined.School, null, Modifier.size(16.dp)) })
            SourceKind.all.forEach { k -> FilterChip(kind == k, { kind = if (kind == k) null else k }, label = { Text(SourceKind.label(k)) },
                leadingIcon = { Icon(sourceIcon(k), null, Modifier.size(16.dp)) }) }
        }
        if (shown.isEmpty()) EmptyState(Icons.Outlined.LibraryBooks, if (q.isNotEmpty()) "No source found" else "No sources yet",
            "Sources are the references you study from: PDFs, YouTube videos, articles, textbooks and HTML pages such as saved Claude artifacts, which run inside the app. Add one with the plus button and link it to habits or tasks.")
        shown.forEach { s ->
            val linked = links.filter { it.sourceId == s.id }.mapNotNull { l ->
                when (l.targetType) {
                    SourceTarget.HABIT -> habitById[l.targetId]?.name
                    SourceTarget.TASK -> taskById[l.targetId]?.title
                    SourceTarget.NOTE -> noteById[l.targetId]?.let { "Note: " + it.title.ifBlank { "Untitled" } }
                    SourceTarget.MISTAKE -> paneMistakes[l.targetId]?.let { "Mistake: " + it.title }
                    else -> null
                }
            }
            val mine = links.filter { it.sourceId == s.id }
            SourceCard(s, linked, notes = mine.count { it.targetType == SourceTarget.NOTE && it.targetId in noteById },
                mistakes = mine.count { it.targetType == SourceTarget.MISTAKE && it.targetId in paneMistakes },
                onOpen = { if (!SourceFiles.open(context, s)) vm.toast("No app here can open it") }, onShow = { nav.navigate(sourceRoute(s.id)) })
        }
    }
    if (adding && project != null) SourceForm(vm, null, project!!.id) { onAddingDone() }
    editing?.let { s -> SourceForm(vm, s, s.projectId) { editing = null } }
}

@Composable
private fun SourceCard(s: Source, linked: List<String>, notes: Int, mistakes: Int, onOpen: () -> Unit, onShow: () -> Unit) {
    // Tap: the source's page, with what it is linked to a swipe away. The button opens the file or link itself.
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onShow)) {
        Row(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(sourceIcon(s.kind), null, tint = MaterialTheme.colorScheme.primary)
            HGap(12)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (s.starred) { Icon(Icons.Outlined.Star, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.tertiary); HGap(4) }
                    if (s.toLearn) { Icon(Icons.Outlined.School, "To learn", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.tertiary); HGap(4) }
                    Text(s.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    app.focusproject.ui.LinkDots(mistakes = mistakes, notes = notes, modifier = Modifier.padding(start = 8.dp))
                }
                Text(listOfNotNull(SourceKind.label(s.kind), s.author.ifBlank { null },
                    if (SourceFiles.isPage(s)) "runs in the app" else if (s.file.isNotBlank()) "file" else Uri.parse(s.url).host).joinToString("  ·  "),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (s.description.isNotBlank()) Text(s.description, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (SourceFiles.isPage(s)) app.focusproject.ui.HtmlPreview("sources/${s.file}", onOpen, Modifier.padding(top = 8.dp, end = 10.dp), height = 180.dp)
                if (linked.isNotEmpty()) Text("Linked: " + linked.joinToString(", "), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onOpen) { Icon(Icons.Outlined.OpenInNew, "Open ${s.title}") }
        }
    }
}

/**
 * On a habit's, task's, mistake's or note's page: the sources linked to it, to open in one tap, a way to add or link
 * one, and to unlink one. [hideWhenEmpty] leaves out the whole section when nothing is linked (notes).
 */
@Composable
fun LinkedSources(vm: AppViewModel, targetType: String, targetId: String, projectId: String, hideWhenEmpty: Boolean = false, previews: Boolean = false) {
    val sources by vm.sources.collectAsStateWithLifecycle()
    val links by vm.sourceLinks.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val mine = remember(sources, links, targetId) {
        val ids = links.filter { it.targetId == targetId }.map { it.sourceId }.toSet()
        sources.filter { it.id in ids }
    }
    var linking by rememberSaveable { mutableStateOf(false) }
    var editing by rememberOpenOf<Source>()
    if (hideWhenEmpty && mine.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            app.focusproject.ui.SectionTitle("Sources", Modifier.weight(1f))
            TextButton(onClick = { linking = true }) { Icon(Icons.Outlined.Add, null); HGap(4); Text("Attach") }
        }
        if (mine.isEmpty()) Text("No sources linked. Link the PDFs, videos, articles or textbooks you study from.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        mine.forEach { s ->
            Row(Modifier.fillMaxWidth().clickable { if (!SourceFiles.open(context, s)) vm.toast("No app here can open it") }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(sourceIcon(s.kind), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary); HGap(10)
                Column(Modifier.weight(1f)) {
                    Text(s.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sub = listOf(SourceKind.label(s.kind), s.author, s.description).filter { it.isNotBlank() }.joinToString(" · ")
                    Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Outlined.OpenInNew, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                IconButton(onClick = { editing = s }) { Icon(Icons.Outlined.Edit, "Edit ${s.title}", Modifier.size(18.dp)) }
                IconButton(onClick = { vm.run { vm.repo.unlinkSource(s.id, targetId) } }) { Icon(Icons.Outlined.LinkOff, "Unlink ${s.title}", Modifier.size(18.dp)) }
            }
            // On a note's Sources page, pages run in a live preview.
            if (previews && SourceFiles.isPage(s)) app.focusproject.ui.HtmlPreview("sources/${s.file}",
                { if (!SourceFiles.open(context, s)) vm.toast("No app here can open it") }, Modifier.padding(bottom = 8.dp), height = 200.dp)
        }
    }
    editing?.let { s -> SourceForm(vm, s, s.projectId) { editing = null } }
    if (linking) SourcePicker(vm, targetType, targetId, projectId) { linking = false }
}

