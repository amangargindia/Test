package app.focusproject.ui.life

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.focusproject.data.unlessCancelled
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifeVault
import app.focusproject.life.Secret
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.FullPage
import app.focusproject.ui.Gap
import app.focusproject.ui.appear
import app.focusproject.ui.calendar.DayPicker
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The shelves of the documents in the vault, and the words in a file's name that put it on one by itself. */
internal enum class DocShelf(val label: String, val icon: ImageVector, val tint: Color, val words: String) {
    IDENTITY("Identity", Icons.Outlined.Badge, Color(0xFF3F51B5), "passport|aadhaar|aadhar|pan ?card|visa|licen[cs]e|birth|voter|\\bid\\b|identity"),
    MONEY("Money", Icons.Outlined.AccountBalance, Color(0xFF00897B), "bank|statement|tax|itr|form ?16|salary|payslip|invoice|bill|receipt|loan|insurance|policy|fee"),
    HEALTH("Health", Icons.Outlined.MedicalServices, Color(0xFFD81B60), "prescription|report|blood|scan|x-?ray|vaccin|health|medical|doctor|hospital|lab"),
    STUDY("Study and work", Icons.Outlined.School, Color(0xFF8E24AA), "mark ?sheet|certificate|degree|diploma|transcript|admit|result|resume|\\bcv\\b|offer|contract|school|college|university"),
    HOME("Home", Icons.Outlined.Home, Color(0xFFE8590C), "rent|lease|agreement|warranty|property|electric|water|car|vehicle|\\brc\\b"),
    TRAVEL("Travel", Icons.Outlined.Flight, Color(0xFF1E88E5), "ticket|boarding|flight|train|hotel|booking|itinerary|pnr"),
    OTHER("Other", Icons.Outlined.FolderOpen, Color(0xFF546E7A), "");
    companion object {
        fun of(d: LifeItem) = entries.firstOrNull { it.label == d.url } ?: OTHER
        fun guess(name: String): DocShelf { val n = name.replace('_', ' ').replace('-', ' ').lowercase(); return entries.firstOrNull { it.words.isNotEmpty() && Regex(it.words).containsMatchIn(n) } ?: OTHER }
    }
}

internal object VaultFiles {
    fun sealed(context: Context, id: String) = File(File(context.filesDir, "life-docs").apply { mkdirs() }, "$id.enc")
    /** Where open copies go while another app needs one. They are removed when the vault is opened the next time, once they are ten minutes old. */
    fun temp(context: Context) = File(context.cacheDir, "exports/vault").apply { mkdirs() }
    fun tidy(context: Context) { runCatching { temp(context).listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 10 * 60_000L }?.forEach { it.delete() } } }

    /** Reads the file behind [uri], seals it and returns its line for the vault. Not yet saved in the database. */
    fun add(context: Context, uri: Uri): LifeItem {
        val cr = context.contentResolver
        val name = (if (uri.scheme == "file") uri.lastPathSegment else cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }) ?: "Document"
        val mime = cr.getType(uri) ?: android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"
        val made = LifeItem(kind = LifeKind.DOC, title = name.substringBeforeLast('.').replace('_', ' ').trim().ifBlank { "Document" }, tag = mime, extra = name, url = DocShelf.guess(name).label)
        val size = (cr.openInputStream(uri) ?: error("This file cannot be read")).use { LifeVault.encryptTo(it, sealed(context, made.id)) }
        return made.copy(amount = size.toDouble())
    }

    fun send(context: Context, d: LifeItem, view: Boolean) {
        val out = File(temp(context), d.extra.ifBlank { d.title }.replace(Regex("[/\\\\]"), " ")); out.writeBytes(LifeVault.decryptFile(sealed(context, d.id)))
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.exports", out)
        val i = if (view) Intent(Intent.ACTION_VIEW).setDataAndType(uri, d.tag) else Intent(Intent.ACTION_SEND).setType(d.tag).putExtra(Intent.EXTRA_STREAM, uri)
        context.startActivity(Intent.createChooser(i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), d.title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** How long a document is still valid, in words, and whether that needs attention. */
internal fun validity(d: LifeItem, today: Long = LifeLogic.today()): Pair<String, Int>? { val left = (d.day ?: return null) - today
    return when { left < 0 -> "Ran out ${LifeLogic.dayWords(d.day)}" to 2; left == 0L -> "Runs out today" to 2; left <= 30 -> "$left day${if (left == 1L) "" else "s"} left" to 2; left <= 120 -> "$left days left" to 1; else -> "Until ${LifeLogic.dayWords(d.day)}" to 0 } }

@Composable
private fun Valid(d: LifeItem, modifier: Modifier = Modifier) { val (text, level) = validity(d) ?: return; val c = when (level) { 2 -> MaterialTheme.colorScheme.error; 1 -> Color(0xFFE0A100); else -> MaterialTheme.colorScheme.onSurfaceVariant }
    Row(modifier.background(c.copy(alpha = 0.15f), CircleShape).padding(horizontal = 9.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) { if (level > 0) { Icon(Icons.Outlined.Schedule, null, Modifier.size(13.dp), tint = c); Spacer(Modifier.width(4.dp)) }; Text(text, style = MaterialTheme.typography.labelSmall, maxLines = 1) } }

private fun fileIcon(mime: String) = when { mime.startsWith("image") -> Icons.Outlined.Image; mime.endsWith("pdf") -> Icons.Outlined.PictureAsPdf; mime.startsWith("text") -> Icons.Outlined.Description; mime.startsWith("video") -> Icons.Outlined.Movie; mime.startsWith("audio") -> Icons.Outlined.GraphicEq; else -> Icons.Outlined.InsertDriveFile }

/** The documents, on shelves. What runs out soon comes first. */
@Composable
internal fun DocShelves(docs: List<LifeItem>, searching: Boolean, onAdd: () -> Unit, onOpen: (LifeItem) -> Unit) {
    if (docs.isEmpty()) { if (searching) Hint("No document with that name.") else Empty(Icons.Outlined.FolderSpecial, "No documents yet", "ID cards, certificates, tickets, contracts. They are sealed on this phone and stay sealed in every backup. Give one a date and it is in the calendar before it runs out.", "Add a document", onAdd); return }
    val today = LifeLogic.today(); val soon = docs.filter { d -> d.day != null && d.day - today <= 60 }.sortedBy { it.day }; val shelves = docs.sortedBy { it.title.lowercase() }.groupBy { DocShelf.of(it) }.toSortedMap()
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp)) {
        fun head(key: String, name: String, icon: ImageVector, tint: Color, n: Int) = item(key = key, span = { GridItemSpan(maxLineSpan) }) { Row(Modifier.padding(start = 10.dp, end = 10.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) { Icon(icon, null, Modifier.size(18.dp), tint = tint.readableOn(MaterialTheme.colorScheme.surface)); Text(name, Modifier.padding(start = 8.dp).weight(1f), style = MaterialTheme.typography.titleSmall); Text("$n", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        if (soon.isNotEmpty() && !searching) { head("soon", "Runs out soon", Icons.Outlined.Schedule, Color(0xFFE0A100), soon.size); items(soon, key = { "s" + it.id }) { DocTile(it, Modifier.animateItem()) { onOpen(it) } } }
        shelves.forEach { (s, list) -> head(s.name, s.label, s.icon, s.tint, list.size); items(list, key = { it.id }) { DocTile(it, Modifier.animateItem()) { onOpen(it) } } }
    }
}

@Composable
private fun DocTile(d: LifeItem, modifier: Modifier, onClick: () -> Unit) { val s = DocShelf.of(d)
    Column(modifier.padding(5.dp).fillMaxWidth().height(132.dp).clip(RoundedCornerShape(20.dp)).background(s.tint.copy(alpha = 0.13f)).clickable(onClick = onClick).padding(14.dp)) {
        Icon(fileIcon(d.tag), null, Modifier.size(28.dp), tint = s.tint.readableOn(MaterialTheme.colorScheme.surface)); Spacer(Modifier.weight(1f)); Text(d.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (d.day != null) Valid(d, Modifier.padding(top = 6.dp)) else if (d.amount > 0) Text(bytes(d.amount.toLong()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** What a document shows here: pictures of its pages, or its text. */
private sealed class DocView { class Pages(val n: Int, val page: suspend (Int) -> Bitmap?, val close: () -> Unit) : DocView(); class Words(val text: String) : DocView(); class None(val why: String) : DocView() }

private fun look(context: Context, d: LifeItem): DocView {
    val f = VaultFiles.sealed(context, d.id); if (!f.exists()) return DocView.None("The file of this document is not on this phone. A backup with its files brings it back.")
    val data = try { LifeVault.decryptFile(f) } catch (e: Exception) { return DocView.None(if (LifeVault.unlocked) "This document cannot be opened: the file is damaged." else "The vault is locked.") }
    return when {
        d.tag.startsWith("image") -> { val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(data, 0, data.size, o); var n = 1; while (maxOf(o.outWidth, o.outHeight) / (n * 2) >= 1600) n *= 2
            val b = BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = n }); if (b == null) DocView.None("This picture cannot be shown here.") else DocView.Pages(1, { b }, {}) }
        d.tag.endsWith("pdf") -> pdf(context, data) ?: DocView.None("This PDF cannot be shown here. It may have a password of its own.")
        d.tag.startsWith("text") || d.tag.endsWith("json") -> DocView.Words(data.decodeToString().take(200_000))
        else -> DocView.None("There is no preview for this kind of file.")
    }
}

/** Shows a PDF straight from memory: no open copy of it is written anywhere. */
private fun pdf(context: Context, data: ByteArray): DocView? {
    val thread = HandlerThread("vault-pdf").apply { start() }
    val r = runCatching {
        val fd = context.getSystemService(StorageManager::class.java).openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, object : ProxyFileDescriptorCallback() {
            override fun onGetSize() = data.size.toLong()
            override fun onRead(offset: Long, size: Int, out: ByteArray): Int { val n = minOf(size.toLong(), data.size - offset).toInt().coerceAtLeast(0); if (n > 0) System.arraycopy(data, offset.toInt(), out, 0, n); return n }
            override fun onRelease() { thread.quitSafely() }
        }, Handler(thread.looper))
        PdfRenderer(fd)
    }.getOrElse { thread.quitSafely(); return null }
    val one = Mutex(); var shut = false
    return DocView.Pages(r.pageCount, { i -> withContext(Dispatchers.IO) { one.withLock { if (shut) null else runCatching { r.openPage(i).use { p -> val w = 1240; Bitmap.createBitmap(w, (w.toFloat() * p.height / p.width).toInt().coerceIn(1, 4000), Bitmap.Config.ARGB_8888).also { b -> b.eraseColor(android.graphics.Color.WHITE); p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } } }.getOrNull() } } },
        { shut = true; Thread { runCatching { r.close() } }.start() })
}

@Composable
internal fun DocPage(vm: AppViewModel, d: LifeItem, onEdit: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current; val s = DocShelf.of(d); var menu by remember { mutableStateOf(false) }; var delete by remember { mutableStateOf(false) }
    val shown by produceState<DocView?>(null, d.id) { val x = withContext(Dispatchers.IO) { look(context, d) }; value = x; awaitDispose { (x as? DocView.Pages)?.close?.invoke() } }
    val facts by produceState(Secret(), d.body) { value = withContext(Dispatchers.Default) { if (d.body.isBlank()) Secret() else runCatching { Secret.of(LifeVault.decryptText(d.body)) }.getOrDefault(Secret()) } }
    LaunchedEffect(Unit) { while (true) { LifeVault.touch(); delay(20_000) } }
    fun send(view: Boolean) = vm.run { withContext(Dispatchers.IO) { runCatching { VaultFiles.send(context, d, view) }.unlessCancelled() }.onFailure { vm.toast(if (it is android.content.ActivityNotFoundException) "No app on this phone opens this kind of file" else "It could not be opened") } }
    FullPage(onDismiss) { BackHandler { onDismiss() }
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(onClick = onDismiss) { Icon(Icons.Outlined.ArrowBack, "Back") }; Text(d.title, Modifier.weight(1f).padding(start = 4.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = { send(false) }) { Icon(Icons.Outlined.Share, "Share an open copy") }; IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, "Edit") }
                Box { IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More") }; DropdownMenu(menu, { menu = false }) { DropdownMenuItem({ Text("Open in another app") }, { menu = false; send(true) }, leadingIcon = { Icon(Icons.Outlined.OpenInNew, null) }); DropdownMenuItem({ Text("Delete", color = MaterialTheme.colorScheme.error) }, { menu = false; delete = true }, leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) }) } } }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item(key = "facts") { Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) { Column {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) { AreaDot(s.icon, s.tint.readableOn(MaterialTheme.colorScheme.surface), 44); Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Text(s.label, style = MaterialTheme.typography.titleSmall); Text(listOf(d.extra.substringAfterLast('.', "").uppercase(), if (d.amount > 0) bytes(d.amount.toLong()) else "", "since ${LifeLogic.dayWords(LifeLogic.dayOf(d.createdAt))}").filter { it.isNotBlank() }.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }; Valid(d) }
                    if (facts.user.isNotBlank()) { HorizontalDivider(Modifier.padding(start = 20.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)); Row(Modifier.fillMaxWidth().clickable { SecretClip.copy(vm.app, "Number", facts.user); vm.toast("Number copied. It leaves the clipboard in 45 seconds.") }.padding(20.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Number on it", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(facts.user, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace) }; Icon(Icons.Outlined.ContentCopy, "Copy the number", tint = MaterialTheme.colorScheme.primary) } }
                    if (facts.note.isNotBlank()) { HorizontalDivider(Modifier.padding(start = 20.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)); SelectionContainer { Text(facts.note, Modifier.padding(20.dp, 12.dp), style = MaterialTheme.typography.bodyLarge) } }
                } } }
                when (val x = shown) {
                    null -> item(key = "wait") { Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                    is DocView.Pages -> items(x.n, key = { "p$it" }) { i -> PageView(x, i, "Page ${i + 1} of ${d.title}") }
                    is DocView.Words -> item(key = "words") { SelectionContainer { Text(x.text, style = MaterialTheme.typography.bodyMedium) } }
                    is DocView.None -> item(key = "none") { Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) { Icon(fileIcon(d.tag), null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant); Gap(12); Text(x.why, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant); Gap(12); FilledTonalButton(onClick = { send(true) }) { Text("Open in another app") } } }
                }
            }
        }
    }
    if (delete) ConfirmDelete("\"${d.title}\"", onDismiss = { delete = false }) { vm.run { vm.app.life.delete(d.id) }; onDismiss() }
}

@Composable
private fun PageView(x: DocView.Pages, i: Int, label: String) {
    val b by produceState<Bitmap?>(null, x, i) { value = x.page(i) }; val z = remember { Zoom() }
    val p = b; if (p == null) Box(Modifier.fillMaxWidth().aspectRatio(0.71f).background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(16.dp)))
    else Box(Modifier.appear().fillMaxWidth().clip(RoundedCornerShape(16.dp)).pinch(z)) { Image(p.asImageBitmap(), label, Modifier.fillMaxWidth().zoomed(z), contentScale = ContentScale.FillWidth) }
}

@Composable
internal fun DocEditor(vm: AppViewModel, d: LifeItem, onDone: () -> Unit) {
    val first = remember { if (d.body.isBlank()) Secret() else runCatching { Secret.of(LifeVault.decryptText(d.body)) }.getOrDefault(Secret()) }
    var title by remember { mutableStateOf(d.title) }; var shelf by remember { mutableStateOf(DocShelf.of(d)) }; var until by remember { mutableStateOf(d.day) }; var number by remember { mutableStateOf(first.user) }; var note by remember { mutableStateOf(first.note) }; var pick by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { while (true) { LifeVault.touch(); delay(20_000) } }
    Editor("Document", onDone, canSave = title.isNotBlank(), state = listOf(title, shelf, until, number, note), onSave = {
        runCatching { d.copy(title = title.trim(), url = shelf.label, day = until, body = if (number.isBlank() && note.isBlank()) "" else LifeVault.encryptText(first.copy(user = number.trim(), note = note.trim()).json())) }.onSuccess { vm.run { vm.app.life.put(it) }; onDone() }.onFailure { vm.toast("The vault is locked. Open it, then save.") }
    }) {
        Writing(title, { title = it }, "Name of the document", style = MaterialTheme.typography.headlineSmall, voice = false)
        EditRow(shelf.icon, "Shelf", value = shelf.label, tint = shelf.tint.readableOn(MaterialTheme.colorScheme.surface), onClick = { pick = "shelf" }); EditLine()
        EditRow(Icons.Outlined.Event, "Valid until", value = until?.let { LifeLogic.dayLabel(it) } ?: "No date", onClick = { pick = "day" }) { if (until != null) IconButton(onClick = { until = null }) { Icon(Icons.Outlined.Close, "No date") } }
        if (until != null) Text("It is in the calendar, and the morning message names it 60, 30, 7 and 1 days before.", Modifier.padding(start = 60.dp, end = 20.dp, bottom = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        EditLine()
        Writing(number, { number = it }, "Number on it, to copy later", singleLine = true, voice = false, icon = Icons.Outlined.Numbers); EditLine()
        Writing(note, { note = it }, "Note", minLines = 3, voice = false, icon = Icons.Outlined.Notes)
        Text("The number and the note are sealed like the document itself. Its name is not: the calendar shows it.", Modifier.padding(20.dp, 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    when (pick) {
        "shelf" -> ChoiceSheet("Shelf", DocShelf.entries.map { Choice(it.name, it.label, icon = it.icon, tint = it.tint.readableOn(MaterialTheme.colorScheme.surface)) }, shelf.name, { pick = "" }) { n -> shelf = DocShelf.valueOf(n) }
        "day" -> DayPicker(until ?: LifeLogic.today(), { pick = "" }, title = "Valid until") { until = it }
    }
}
