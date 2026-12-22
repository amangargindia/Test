package app.focusproject.ui.life

import app.focusproject.ui.calendar.DayPicker
import android.annotation.SuppressLint
import android.content.Context
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.navigation.NavHostController
import app.focusproject.life.LifeExport
import app.focusproject.life.LifeFacts
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifeReport
import app.focusproject.notes.Attachments
import app.focusproject.ui.AppViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The report of a day, week, month or year: to read here, print, save as PDF or share. */
@Composable
fun ReportScreen(vm: AppViewModel, nav: NavHostController, startDay: Long, startKind: String) {
    val context = LocalContext.current
    val items by vm.app.life.items.collectAsState()
    val tx by vm.app.life.tx.collectAsState()
    var kind by rememberSaveable { mutableStateOf(startKind.takeIf { k -> LifeReport.KINDS.any { it.first == k } } ?: "DAY") }
    var day by rememberSaveable { mutableLongStateOf(startDay) }
    var pick by remember { mutableStateOf(false) }
    val job = rememberAiJob(vm)
    val label = LifeReport.label(kind, day)
    var review by rememberSaveable(kind, label) { mutableStateOf("") }
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val (from, to) = LifeReport.range(kind, day)
    val facts by produceState<Pair<List<app.focusproject.life.DayFacts>, List<app.focusproject.life.DayFacts>>?>(null, kind, from, items, tx) {
        value = null
        val (a, b) = LifeReport.range(kind, LifeReport.step(kind, day, -1))
        value = runCatching { LifeFacts.load(vm.app, from, to, items, tx) to LifeFacts.load(vm.app, a, b, items, tx) }.getOrNull()
    }
    suspend fun page(dark: Boolean): String? = facts?.let { (now, before) -> withContext(Dispatchers.Default) { LifeReport.html(kind, label, now, before, items, tx, review, { picture(context, it) }, dark) } }
    val html by produceState<String?>(null, facts, review, dark) { value = runCatching { page(dark) }.onFailure { vm.toast("The report could not be made: ${it.message}") }.getOrNull() }
    val name = "life-report-${kind.lowercase()}-${LifeLogic.date(from)}"

    LifeScaffold("Report", nav, actions = {
        if (job.busy) CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), strokeWidth = 2.dp)
        else IconButton(enabled = facts != null, onClick = { facts?.let { f -> job.start { ai -> review = ai.review(f.first, items, tx, label) } } }) { Icon(Icons.Outlined.AutoAwesome, "Write a review with AI") }
        IconButton(enabled = html != null, onClick = { vm.run { page(false)?.let { printPage(context, it, name) } } }) { Icon(Icons.Outlined.Print, "Print or save as PDF") }
        IconButton(enabled = html != null, onClick = { vm.run { page(false)?.let { LifeExport.share(context, "$name.html", it, "text/html") } } }) { Icon(Icons.Outlined.Share, "Share the report") }
    }) { pad ->
        Column(Modifier.padding(pad)) {
            PrimaryTabRow(LifeReport.KINDS.indexOfFirst { it.first == kind }) { LifeReport.KINDS.forEach { (k, n) -> Tab(kind == k, { kind = k }, text = { Text(n) }) } }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { day = LifeReport.step(kind, day, -1) }) { Icon(Icons.Outlined.ChevronLeft, "Earlier") }
                TextButton(onClick = { pick = true }, Modifier.weight(1f)) { Text(label, textAlign = TextAlign.Center) }
                IconButton(enabled = LifeReport.range(kind, LifeReport.step(kind, day, 1)).first <= LifeLogic.today(), onClick = { day = LifeReport.step(kind, day, 1) }) { Icon(Icons.Outlined.ChevronRight, "Later") }
            }
            Box(Modifier.fillMaxSize()) {
                html?.let { ReportPage(it, MaterialTheme.colorScheme.background.toArgb()) } ?: CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
        }
    }
    if (pick) DayPicker(day, { pick = false }) { day = it }
}

/** The page itself. It is made by the app and has no links; the only script shows the value of a tapped bar. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ReportPage(html: String, background: Int) {
    AndroidView(factory = { ctx -> WebView(ctx).apply {
        setBackgroundColor(background)
        settings.javaScriptEnabled = true; settings.allowFileAccess = false; settings.allowContentAccess = false; settings.blockNetworkLoads = true
        webViewClient = object : WebViewClient() { override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true }
    } }, update = { v -> if (v.tag != html) { v.tag = html; v.loadDataWithBaseURL(null, html, "text/html", "utf-8", null) } }, onRelease = { it.stopLoading(); it.destroy() }, modifier = Modifier.fillMaxSize())
}

private fun picture(context: Context, src: String): String? = runCatching {
    val b = Attachments.load(context, src, 420) ?: return null
    val out = java.io.ByteArrayOutputStream(); b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 78, out)
    "data:image/jpeg;base64," + android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
}.getOrNull()

/** Kept until the page is handed to the printer, or it would be collected before it has loaded. */
private var printing: WebView? = null

private fun printPage(context: Context, html: String, name: String) {
    val web = WebView(context); printing = web
    web.webViewClient = object : WebViewClient() {
        override fun onPageFinished(view: WebView, url: String?) {
            (context.getSystemService(Context.PRINT_SERVICE) as PrintManager).print(name, view.createPrintDocumentAdapter(name), PrintAttributes.Builder().build())
            printing = null
        }
    }
    web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
}
