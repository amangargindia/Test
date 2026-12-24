package app.focusproject.share

import app.focusproject.ui.life.usualBook
import app.focusproject.data.newId
import app.focusproject.life.LifeNotes
import app.focusproject.ui.SteadyActivity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.PostAdd
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.focusproject.data.unlessCancelled
import app.focusproject.FocusApp
import app.focusproject.MainActivity
import app.focusproject.addons.AddOns
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.Note
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifeText
import app.focusproject.ui.life.LifeArea
import app.focusproject.data.Source
import app.focusproject.data.SourceKind
import app.focusproject.notes.Attachments
import app.focusproject.ui.HtmlViewerActivity
import app.focusproject.ui.Routes
import app.focusproject.ui.screens.SourceFiles
import app.focusproject.ui.theme.FocusTheme
import kotlinx.coroutines.launch

/**
 * "Add to Focus" in the phone's share menu: text, links, pictures, PDFs, HTML pages or any other
 * file become a new note, go at the end of an existing note, or become sources.
 */
class ShareActivity : SteadyActivity() {

    private lateinit var shared: Shared

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        shared = read(intent)
        if (shared.isEmpty) { finish(); return }
        setContent { FocusTheme { Sheet() } }
    }

    /** What another app sent. */
    data class Shared(val text: String, val subject: String, val files: List<Uri>, val names: List<String>, val mimes: List<String>) {
        val isEmpty get() = text.isBlank() && files.isEmpty()
        val url get() = ShareText.firstUrl(text)
        val pages get() = files.indices.filter { HtmlViewerActivity.isHtml(names[it], mimes[it]) }
    }

    private fun read(i: Intent): Shared {
        val files = buildList {
            when (i.action) {
                Intent.ACTION_SEND -> stream(i)?.let { add(it) }
                Intent.ACTION_SEND_MULTIPLE -> addAll(streams(i))
                Intent.ACTION_VIEW -> i.data?.let { add(it) }
            }
        }
        val names = files.map { u ->
            runCatching {
                contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull() ?: u.lastPathSegment?.substringAfterLast('/') ?: "file"
        }
        val mimes = files.map { contentResolver.getType(it).orEmpty() }
        return Shared(i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty().trim(),
            i.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty().trim(), files, names, mimes)
    }

    @Suppress("DEPRECATION")
    private fun stream(i: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM)

    @Suppress("DEPRECATION")
    private fun streams(i: Intent): List<Uri> =
        (if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableArrayListExtra(Intent.EXTRA_STREAM)).orEmpty()

    private sealed interface Step {
        data object Choose : Step
        data object PickNote : Step
        data object Working : Step
        data class Done(val message: String, val open: (() -> Unit)?) : Step
        data class Failed(val message: String) : Step
    }

    @Composable
    private fun Sheet() {
        val app = application as FocusApp
        var step by remember { mutableStateOf<Step>(Step.Choose) }
        val scope = rememberCoroutineScope()
        fun run(work: suspend () -> Step) {
            step = Step.Working
            scope.launch { step = runCatching { work() }.unlessCancelled().getOrElse { Step.Failed(it.message ?: "It could not be added") } }
        }
        Dialog(onDismissRequest = { finish() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(shape = RoundedCornerShape(24.dp), tonalElevation = 6.dp, modifier = Modifier.fillMaxWidth(0.92f).heightIn(max = 620.dp)) {
                Column(Modifier.padding(20.dp)) {
                    Text("Add to Focus", style = MaterialTheme.typography.titleLarge)
                    Text(ShareText.summary(shared.text, shared.names), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
                    when (val s = step) {
                        Step.Choose -> {
                            Option(Icons.AutoMirrored.Outlined.NoteAdd, "New study note", "Everything shared goes into a new note") {
                                run { val n = newNote(app); Step.Done("Saved as the note \"${n.title}\"") { openNote(n.id) } }
                            }
                            Option(Icons.Outlined.PostAdd, "Add to a note", "Goes at the end of a note you choose") { step = Step.PickNote }
                            val canSource = shared.files.isNotEmpty() || shared.url != null
                            Option(Icons.Outlined.LibraryAdd, "New source", if (canSource) "A long-term reference: the link or the files" else "Share a link or a file to make a source",
                                enabled = canSource) {
                                run { val list = newSources(app); Step.Done(if (list.size == 1) "Added the source \"${list[0].title}\"" else "Added ${list.size} sources",
                                    list.singleOrNull()?.let { s -> { SourceFiles.open(this@ShareActivity, s); Unit } }) }
                            }
                            Option(LifeArea.NOTES.icon, "New note in Life", "Apart from your studies: ideas, plans, things to keep") {
                                run { val n = lifeNote(app); Step.Done("Saved as \"${LifeNotes.name(n)}\"") { openRoute("life/note/${n.id}") } }
                            }
                            Option(LifeArea.JOURNAL.icon, "Today's journal entry", if (images.isEmpty()) "Life: goes at the end of today's page" else "Life: pictures and text go to today's page") {
                                run { toJournal(app); Step.Done("Added to today's entry") { openRoute("life/entry/today") } }
                            }
                            if (shared.text.isNotBlank()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = { run { toLife(app, LifeKind.FIND); Step.Done("Saved to your collections") { openRoute("life/journal?tab=Collections") } } }) { Text("Save to Life") }
                                TextButton(onClick = { run { toLife(app, LifeKind.QUOTE); Step.Done("Saved as a quote") { openRoute("life/journal?tab=Quotes") } } }) { Text("Quote") }
                                TextButton(onClick = { run { toLife(app, LifeKind.TASK); Step.Done("Added to today's tasks") { openRoute("life/calendar?tab=Tasks") } } }) { Text("Task") }
                            }
                            if (shared.files.isEmpty()) AddOns.all.forEach { a -> a.offer(shared.url?.let { shared.text.replace(it, "").trim() } ?: shared.text, shared.subject)?.let { o ->
                                Option(Icons.Outlined.Translate, o.title, o.detail) { openRoute(AddOns.route(a.id, o.page())); finish() }
                            } }
                            if (shared.pages.isNotEmpty()) Option(Icons.Outlined.Code, "Run the page now", "Opens the HTML page in Focus without saving it") {
                                startActivity(Intent(this@ShareActivity, HtmlViewerActivity::class.java).setAction(Intent.ACTION_VIEW)
                                    .setData(shared.files[shared.pages.first()]).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                                finish()
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextButton(onClick = { finish() }) { Text("Cancel") } }
                        }
                        Step.PickNote -> NotePicker(app, onBack = { step = Step.Choose }) { note ->
                            run { appendTo(app, note); Step.Done("Added to \"${note.title}\"") { openNote(note.id) } }
                        }
                        Step.Working -> Row(Modifier.padding(vertical = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp); Spacer(Modifier.width(16.dp)); Text("Saving")
                        }
                        is Step.Done -> {
                            Text(s.message, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 8.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                                s.open?.let { o -> OutlinedButton(onClick = { o(); finish() }) { Text("Open") } }
                                TextButton(onClick = { finish() }) { Text("Done") }
                            }
                        }
                        is Step.Failed -> {
                            Text(s.message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { step = Step.Choose }) { Text("Back") }
                                TextButton(onClick = { finish() }) { Text("Close") }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Option(icon: ImageVector, title: String, detail: String, enabled: Boolean = true, onClick: () -> Unit) {
        val alpha = if (enabled) 1f else 0.4f
        Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary.copy(alpha = alpha))
            Spacer(Modifier.width(16.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
            }
        }
    }

    @Composable
    private fun NotePicker(app: FocusApp, onBack: () -> Unit, onPick: (Note) -> Unit) {
        val notes by remember { app.repo.dao.observeAllNotes() }.collectAsState(emptyList())
        var q by remember { mutableStateOf("") }
        OutlinedTextField(q, { q = it }, placeholder = { Text("Find a note") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        val shown = notes.filter { q.isBlank() || q.trim().lowercase() in it.title.lowercase() || q.trim().lowercase() in it.body.lowercase() }.take(60)
        LazyColumn(Modifier.heightIn(max = 380.dp).padding(top = 8.dp)) {
            items(shown, key = { it.id }) { n ->
                Row(Modifier.fillMaxWidth().clickable { onPick(n) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Outlined.StickyNote2, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(12.dp))
                    Text(n.title.ifBlank { "Untitled" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                HorizontalDivider()
            }
        }
        if (shown.isEmpty()) Text("No note found", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextButton(onClick = onBack) { Text("Back") } }
    }

    // ------------------------------------------------------------------ saving

    private suspend fun projectId(app: FocusApp): String =
        app.repo.dao.activeProject()?.id ?: error("Create a project in Focus first")

    /** Copies the shared files into the note attachments and returns their Markdown lines. */
    private suspend fun attachmentLines(): List<String> = shared.files.map { Attachments.markdown(Attachments.importAny(this, it)) }

    private suspend fun newNote(app: FocusApp): Note {
        val pid = projectId(app)
        val lines = attachmentLines()
        val note = Note(projectId = pid, title = ShareText.noteTitle(shared.subject, shared.text, shared.names.firstOrNull()),
            body = ShareText.noteBody(shared.text, lines))
        app.repo.saveNote(note)
        return note
    }

    private suspend fun appendTo(app: FocusApp, note: Note) {
        val fresh = app.repo.dao.note(note.id) ?: error("That note is gone")
        val add = ShareText.noteBody(listOfNotNull(shared.subject.takeIf { it.isNotBlank() && it !in shared.text }, shared.text).joinToString("\n\n"), attachmentLines())
        app.repo.saveNote(fresh.copy(body = ShareText.append(fresh.body, add)))
    }

    private suspend fun newSources(app: FocusApp): List<Source> {
        val pid = projectId(app)
        val out = ArrayList<Source>()
        if (shared.files.isEmpty()) {
            val url = shared.url ?: error("Nothing to make a source from")
            val s = Source(projectId = pid, title = ShareText.sourceTitle(shared.subject, shared.text, url), kind = SourceKind.guess(url), url = url,
                description = ShareText.withoutUrl(shared.text, url).take(2000))
            out += app.repo.saveSource(s, emptySet(), emptySet())
        } else shared.files.forEachIndexed { i, uri ->
            val base = Source(projectId = pid, title = "", kind = SourceKind.OTHER)
            val (file, display, mime) = SourceFiles.copyIn(this@ShareActivity, uri, base.id)
            val title = if (shared.files.size == 1 && shared.subject.isNotBlank()) shared.subject else display.substringBeforeLast('.').ifBlank { "Shared file ${i + 1}" }
            out += app.repo.saveSource(base.copy(title = title, file = file, mime = mime, kind = ShareText.kindFor(display, mime),
                url = if (i == 0) shared.url.orEmpty() else "", description = if (i == 0) ShareText.withoutUrl(shared.text, shared.url).take(2000) else ""),
                emptySet(), emptySet())
        }
        return out
    }

    private val images get() = shared.files.indices.filter { shared.mimes[it].startsWith("image/") }

    private suspend fun toJournal(app: FocusApp) { val today = LifeLogic.today(); val text = placed(app, today, null); if (text.isNotBlank()) app.life.addToJournal(today, text) }

    private suspend fun lifeNote(app: FocusApp): LifeItem {
        val id = newId(); val text = placed(app, LifeLogic.today(), id); val book = usualBook(app.prefs, app.db.life().liveItems())
        return app.life.editNote(id, book) { it.copy(title = ShareText.noteTitle(shared.subject, shared.text, null).takeIf { t -> shared.subject.isNotBlank() || t != "Shared" && !shared.text.startsWith(t.removeSuffix("...")) }.orEmpty(), body = text) }
    }

    /** What was shared as text for a page of Life. The photos are kept as photos of day [today], or of the note [note]. */
    private suspend fun placed(app: FocusApp, today: Long, note: String?): String {
        // Photos and videos stand under the shared words, as one set to swipe through; other files are links.
        val (media, other) = shared.files.indices.partition { shared.mimes[it].startsWith("image/") || shared.mimes[it].startsWith("video/") }
        val shown = media.map { val got = Attachments.importMedia(this, shared.files[it]); app.life.put(LifeItem(kind = LifeKind.PHOTO, url = got.src, day = today, at = got.at, ref = note)); LifeText.pictureLine(got.src) }
        val links = other.map { Attachments.markdown(Attachments.importAny(this, shared.files[it])) }
        return ShareText.noteBody(listOfNotNull(shared.subject.takeIf { note == null && it.isNotBlank() && it !in shared.text }, shared.text).joinToString("\n"), listOfNotNull(shown.joinToString("\n").ifBlank { null }) + links)
    }

    private suspend fun toLife(app: FocusApp, kind: String) {
        val title = ShareText.noteTitle(shared.subject, shared.text, null); val url = shared.url.orEmpty()
        app.life.put(when (kind) {
            LifeKind.QUOTE -> LifeItem(kind = kind, title = shared.subject, body = ShareText.withoutUrl(shared.text, shared.url).trim('"', '\u201C', '\u201D').ifBlank { shared.text }, url = url)
            LifeKind.TASK -> LifeItem(kind = kind, title = title, body = shared.text, day = LifeLogic.today(), tag = "NONE")
            else -> LifeItem(kind = kind, title = title, body = ShareText.withoutUrl(shared.text, shared.url), url = url)
        })
    }

    private fun openNote(id: String) = openRoute(Routes.note(id))

    private fun openRoute(route: String) {
        startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, route)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
    }
}

/** The text side of sharing, kept apart so it can be tested. */
object ShareText {
    private val url = Regex("""https?://[^\s<>"']+""")

    fun firstUrl(text: String): String? = url.find(text)?.value?.trimEnd('.', ',', ')', ';', '!', '?')

    fun withoutUrl(text: String, u: String?): String =
        (if (u == null) text else text.replace(u, "")).trim().trimEnd('.', ',', ';', ':', '-').trim()

    fun noteTitle(subject: String, text: String, firstFile: String?): String {
        if (subject.isNotBlank()) return subject.take(80)
        val line = text.lineSequence().map { l -> withoutUrl(url.replace(l, ""), null) }.firstOrNull { it.isNotBlank() }
        if (line != null) return line.take(60).let { if (line.length > 60) it.substringBeforeLast(' ', it) + "..." else it }
        firstUrl(text)?.let { return Uri.parse(it).host?.removePrefix("www.") ?: "Shared link" }
        return firstFile?.substringBeforeLast('.')?.ifBlank { null } ?: "Shared"
    }

    fun noteBody(text: String, attachmentLines: List<String>): String =
        (listOf(text.trim()).filter { it.isNotBlank() } + attachmentLines).joinToString("\n\n")

    fun append(body: String, add: String): String = if (body.isBlank()) add else body.trimEnd() + "\n\n" + add

    fun sourceTitle(subject: String, text: String, u: String): String =
        subject.ifBlank { withoutUrl(text, u).lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(80) ?: (Uri.parse(u).host?.removePrefix("www.") ?: u) }

    fun kindFor(name: String, mime: String): String = when {
        HtmlViewerActivity.isHtml(name, mime) -> SourceKind.PAGE
        mime == "application/pdf" || name.lowercase().endsWith(".pdf") -> SourceKind.PDF
        mime.startsWith("video/") -> SourceKind.VIDEO
        name.lowercase().substringAfterLast('.') in setOf("epub", "mobi", "azw3") -> SourceKind.BOOK
        else -> SourceKind.OTHER
    }

    fun summary(text: String, names: List<String>): String = buildList {
        if (text.isNotBlank()) add(text.replace('\n', ' ').take(140))
        if (names.isNotEmpty()) add(if (names.size == 1) names[0] else "${names.size} files: " + names.take(3).joinToString(", "))
    }.joinToString("  ·  ")
}
