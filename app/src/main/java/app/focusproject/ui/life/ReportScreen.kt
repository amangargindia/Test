package app.focusproject.ui.life

import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import app.focusproject.ui.webOr
import app.focusproject.ui.SteadyClient
import app.focusproject.ui.PAGE_TRIES
import android.annotation.SuppressLint
import android.content.Context
import android.print.PdfFile
import android.print.PrintManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.NavHostController
import app.focusproject.data.LifeKind
import app.focusproject.data.quietly
import app.focusproject.life.DayFacts
import app.focusproject.life.LifeAi
import app.focusproject.life.LifeExport
import app.focusproject.life.LifeFacts
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifeReport
import app.focusproject.life.ReportReview
import app.focusproject.notes.Attachments
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.calendar.DayPicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume

/** Periods the AI was already asked about since the app started, so a failed answer is not asked for again and again. */
private val asked = HashSet<String>()

/** The report of a day, week, month or year: to read here, print, save as a PDF or send to someone. */
@Composable
fun ReportScreen(vm: AppViewModel, nav: NavHostController, startDay: Long, startKind: String) {
    val context = LocalContext.current; val prefs = vm.app.prefs
    val items by vm.app.life.items.collectAsState(); val tx by vm.app.life.tx.collectAsState()
    var kind by rememberSaveable { mutableStateOf(startKind.takeIf { k -> LifeReport.KINDS.any { it.first == k } } ?: "DAY") }
    var day by rememberSaveable { mutableLongStateOf(startDay) }
    var pick by remember { mutableStateOf(false) }; var edit by remember { mutableStateOf(false) }; var making by remember { mutableStateOf(false) }
    val job = rememberAiJob(vm); val today = LifeLogic.today()
    val label = LifeReport.label(kind, day); val (from, to) = LifeReport.range(kind, day); val noun = LifeReport.KINDS.first { it.first == kind }.second.lowercase()
    val parts = remember { LifeReport.Parts(prefs.reportPhotos, prefs.reportMoney, prefs.reportJournal) }
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val kept = remember(items, kind, from) { ReportReview.find(items, kind, from) }; val review = remember(kept) { kept?.let(ReportReview::of) }

    // The page stays while it is worked out again after a change; only another period starts from an empty one.
    var facts by remember(kind, from) { mutableStateOf<Pair<List<DayFacts>, List<DayFacts>>?>(null) }
    LaunchedEffect(kind, from, items, tx) {
        val (a, b) = LifeReport.range(kind, LifeReport.step(kind, day, -1))
        quietly("report") { LifeFacts.load(vm.app, from, to, items, tx) to LifeFacts.load(vm.app, a, b, items, tx) }?.let { facts = it } ?: vm.toast("The report could not be put together.")
    }
    suspend fun page(dark: Boolean, side: Int, paper: Boolean = false): String? = facts?.let { (now, before) -> withContext(Dispatchers.Default) { LifeReport.html(kind, label, now, before, items, tx, review, { picture(context, it, side) }, dark, parts, paper) } }
    val html by produceState<String?>(null, facts, review, dark) { value = if (facts == null) null else quietly("report") { page(dark, 420) } }

    fun write() = job.start { ai -> facts?.let { (now, before) -> val r = ai.review(kind, label, now, before, items, tx, parts); vm.app.life.put(ReportReview.item(vm.app.db.life().ofKind(LifeKind.REVIEW), kind, from, r)) } }
    LaunchedEffect(kind, from, facts == null) {
        val f = facts?.first; val over = to < today && (kind != "DAY" || to >= today - 2)
        if (f != null && over && prefs.reportAuto && kept == null && f.any { !it.isEmpty } && LifeAi(vm.app).ready && asked.add("$kind$from")) write()
    }

    val name = "Focus $noun ${label.replace(Regex("[^\\p{L}\\p{N} ]"), "")}"
    fun print() = vm.run { page(false, 640, true)?.let { printPage(context, it, name) } }
    /** Makes the PDF and hands it on; a phone that cannot make one by itself opens the print dialog, which can. */
    fun pdf(then: (File) -> Unit) { if (making) return; making = true
        vm.run { try { val f = page(false, 640, true)?.let { pdfFile(context, it, name) }; if (f != null) then(f) else { vm.toast("Choose \"Save as PDF\" as the printer."); page(false, 640, true)?.let { printPage(context, it, name) } } } finally { making = false } } }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri -> if (uri != null) vm.run {
        withContext(Dispatchers.IO) { val f = File(LifeExport.exports(context), "$name.pdf"); context.contentResolver.openOutputStream(uri, "w")!!.use { o -> f.inputStream().use { it.copyTo(o) } } }; vm.toast("Saved") } }

    LifeScaffold("Report", nav, actions = { IconButton(onClick = { nav.navigate("life/settings?area=REPORTS") }) { Icon(Icons.Outlined.Settings, "Report settings") } }) { pad ->
        Column(Modifier.padding(top = pad.calculateTopPadding())) {
            Segments(LifeReport.KINDS.map { it.second }, LifeReport.KINDS.indexOfFirst { it.first == kind }) { kind = LifeReport.KINDS[it].first }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { day = LifeReport.step(kind, day, -1) }) { Icon(Icons.Outlined.ChevronLeft, "Earlier") }
                TextButton(onClick = { pick = true }, Modifier.weight(1f)) { Text(label, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium) }
                IconButton(enabled = LifeReport.range(kind, LifeReport.step(kind, day, 1)).first <= today, onClick = { day = LifeReport.step(kind, day, 1) }) { Icon(Icons.Outlined.ChevronRight, "Later") }
            }
            AnimatedVisibility(job.busy || making) { Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) { Text(if (making) "Making the PDF" else "The AI is writing about this $noun", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp)) } }
            // Cut to its place: a web page paints its background over everything around it otherwise, the buttons above included.
            Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()) { html?.let { ReportPage(it, if (dark) 0xFF101010.toInt() else 0xFFF3F3F1.toInt()) } ?: CircularProgressIndicator(Modifier.align(Alignment.Center)) }
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) { Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp)) {
                Tool(if (review == null) "Write review" else "Edit review", if (review == null) Icons.Outlined.AutoAwesome else Icons.Outlined.EditNote, facts != null && !job.busy) { if (review == null && LifeAi(vm.app).ready) write() else edit = true }
                Tool("Print", Icons.Outlined.Print, html != null, ::print)
                Tool("Save PDF", Icons.Outlined.PictureAsPdf, html != null && !making) { pdf { save.launch(it.name) } }
                Tool("Share", Icons.Outlined.Share, html != null && !making) { pdf { LifeExport.send(context, it, "application/pdf") } }
            } }
        }
    }
    if (pick) DayPicker(day, { pick = false }) { day = it }
    if (edit) ReviewEditor(noun, review ?: ReportReview(), LifeAi(vm.app).ready, { edit = false; write() }, { edit = false }) { r -> edit = false; vm.run { val i = ReportReview.item(vm.app.db.life().ofKind(LifeKind.REVIEW), kind, from, r); if (r.isEmpty) { if (kept != null) vm.app.life.delete(i.id) } else vm.app.life.put(i) } }
}

@Composable
private fun RowScope.Tool(label: String, icon: ImageVector, enabled: Boolean, onClick: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.4f)
    Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(enabled = enabled, onClick = onClick).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Icon(icon, null, tint = ink); Text(label, color = ink, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

/** The written part of a report, to change or to write by hand. A line is a point. */
@Composable
private fun ReviewEditor(noun: String, old: ReportReview, ai: Boolean, onAgain: () -> Unit, onDismiss: () -> Unit, onSave: (ReportReview) -> Unit) {
    var head by rememberSaveable { mutableStateOf(old.headline) }; var sum by rememberSaveable { mutableStateOf(old.summary) }; var moment by rememberSaveable { mutableStateOf(old.moment) }
    var wins by rememberSaveable { mutableStateOf(old.wins.joinToString("\n")) }; var watch by rememberSaveable { mutableStateOf(old.watch.joinToString("\n")) }
    var pat by rememberSaveable { mutableStateOf(old.patterns.joinToString("\n")) }; var next by rememberSaveable { mutableStateOf(old.next.joinToString("\n")) }
    fun lines(s: String) = s.lines().map { it.trim() }.filter { it.isNotBlank() }
    Editor("The $noun in words", onDismiss, { onSave(ReportReview(head.trim(), sum.trim(), lines(wins), lines(watch), lines(pat), lines(next), moment.trim())) }, state = listOf(head, sum, moment, wins, watch, pat, next), tint = LifeArea.HOME.ink,
        actions = { if (ai) IconButton(onClick = onAgain) { Icon(Icons.Outlined.AutoAwesome, "Let the AI write it again") } }) {
        Writing(head, { head = it }, "What this $noun was, in a line", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold))
        Writing(sum, { sum = it }, "The story of it, in a few sentences", minLines = 2)
        Part("Went well", Icons.Outlined.StarOutline, LifeArea.CALENDAR.ink, wins) { wins = it }; Part("To watch", Icons.Outlined.Visibility, LifeArea.HABITS.ink, watch) { watch = it }
        Part("Next", Icons.Outlined.TaskAlt, LifeArea.MONEY.ink, next) { next = it }; Part("What went together", Icons.Outlined.Hub, LifeArea.JOURNAL.ink, pat) { pat = it }
        Part("The moment", Icons.Outlined.Flag, LifeArea.HOME.ink, moment, "The one to remember") { moment = it }
    }
}

@Composable
private fun Part(title: String, icon: ImageVector, tint: Color, value: String, hint: String = "One point on each line", onChange: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) { AreaDot(icon, tint, 30); Text(title, Modifier.padding(start = 12.dp).widthIn(max = 300.dp), style = MaterialTheme.typography.titleSmall) }
    Writing(value, onChange, hint)
}

/** The page itself. It is made by the app, without scripts and without links, and rests while the app is not looked at. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ReportPage(html: String, background: Int) {
    var web by remember { mutableStateOf<WebView?>(null) }; var lost by remember(html) { mutableIntStateOf(0) }
    if (lost > PAGE_TRIES) { Hint("This phone has too little free memory to show the report. Close some apps and open it again; saving it as a PDF may still work."); return }
    key(lost) { AndroidView(factory = { c -> webOr(c) { ctx -> WebView(ctx).apply {
        setBackgroundColor(background); settings.javaScriptEnabled = false; settings.allowFileAccess = false; settings.allowContentAccess = false; settings.blockNetworkLoads = true; isVerticalScrollBarEnabled = true
        webViewClient = object : SteadyClient({ lost++ }) { override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true }
        web = this
    } } }, update = { v -> if (v is WebView) { v.setBackgroundColor(background); if (v.tag != html) { v.tag = html; v.loadDataWithBaseURL(null, html, "text/html", "utf-8", null) } } }, onRelease = { web = null; (it as? WebView)?.destroy() }, modifier = Modifier.fillMaxWidth()) }
    web?.let { w -> LifecycleResumeEffect(w) { w.onResume(); onPauseOrDispose { w.onPause() } } }
}

internal fun picture(context: Context, src: String, side: Int): String? = quietly("a picture of the report") {
    Attachments.load(context, src, side)?.let { b -> val out = java.io.ByteArrayOutputStream(); b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, out); "data:image/jpeg;base64," + android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP) }
}

/** Kept until the page is handed on, or it would be collected before it has loaded. */
private var printing: WebView? = null

/** Lays the page out unseen. [ready] gets it once, or null when it could not be made. */
private fun load(context: Context, html: String, ready: (WebView?) -> Unit) {
    var told = false; fun tell(v: WebView?) { if (!told) { told = true; ready(v) } }
    val web = try { WebView(context) } catch (e: RuntimeException) { android.util.Log.w("Focus", "No WebView", e); return tell(null) }; printing = web
    web.webViewClient = object : SteadyClient({ tell(null) }) { override fun onPageFinished(view: WebView, url: String?) = tell(view) }
    web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
}

internal fun printPage(context: Context, html: String, name: String) = load(context, html) { v ->
    if (v == null) android.widget.Toast.makeText(context, "The page could not be made ready for printing", android.widget.Toast.LENGTH_LONG).show()
    // Some small phones have nothing to print with at all.
    else if ((context.getSystemService(Context.PRINT_SERVICE) as? PrintManager)?.let { m -> runCatching { m.print(name, v.createPrintDocumentAdapter(name), PdfFile.A4) }.isSuccess } != true) android.widget.Toast.makeText(context, "This phone cannot print. Save the report as a PDF or share it.", android.widget.Toast.LENGTH_LONG).show()
    printing = null
}

/** The page as a PDF of A4 sheets, or null when this phone does not let an app make one by itself. */
internal suspend fun pdfFile(context: Context, html: String, name: String, patience: Long = 90_000): File? = withContext(Dispatchers.Main) {
    val file = File(LifeExport.exports(context), "$name.pdf")
    val good = withTimeoutOrNull(patience) { suspendCancellableCoroutine { go -> load(context, html) { v ->
        fun end(ok: Boolean) { printing = null; v?.destroy(); if (go.isActive) go.resume(ok) }
        if (v == null) return@load end(false)
        try { PdfFile.write(v.createPrintDocumentAdapter(name), file) { problem -> if (problem != null) android.util.Log.w("Focus", "PDF: $problem"); end(problem == null) } } catch (e: Throwable) { android.util.Log.w("Focus", "PDF", e); end(false) }
    } } }
    file.takeIf { good == true && it.length() > 500 }
}
