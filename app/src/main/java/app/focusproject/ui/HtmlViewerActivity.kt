package app.focusproject.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewAssetLoader
import app.focusproject.ui.theme.FocusTheme
import kotlinx.coroutines.delay
import java.io.File
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.layout.fillMaxWidth
import app.focusproject.data.unlessCancelled

/**
 * Runs an HTML file (a saved Claude artifact, for example) inside the app, with JavaScript, local
 * storage and its CDN scripts, and a full-screen mode. Files are served from a private https
 * address (not file://), so pages behave as they do on the web. Only the app's own `sources/` and
 * `attachments/` folders, and a page opened from another app, can be shown.
 */
class HtmlViewerActivity : SteadyActivity() {

    companion object {
        const val HOST = "appassets.androidplatform.net"
        private const val EXTRA_PATH = "path"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_FULL = "fullscreen"
        private val DIRS = listOf("sources", "attachments", "html-open")
        /** Where a page of another app is copied to. */
        internal const val COPY = "html-open/page.html"

        /** The loader that serves the page folders; also used by [HtmlPreview]. */
        fun assetLoader(context: Context): WebViewAssetLoader = pageLoader(context.applicationContext, HOST, DIRS)

        /** True for a file the viewer can run. */
        fun isHtml(name: String, mime: String? = null): Boolean {
            val n = name.lowercase().substringBefore('?')
            return n.endsWith(".html") || n.endsWith(".htm") || n.endsWith(".xhtml") || mime == "text/html" || mime == "application/xhtml+xml"
        }

        /**
         * The viewer's address for a path inside the app's files folder ("sources/x.html"), or null
         * when the path is outside the folders it may show.
         */
        fun urlFor(path: String): String? {
            val clean = path.trimStart('/')
            val dir = clean.substringBefore('/')
            val name = clean.substringAfter('/', "")
            if (dir !in DIRS || name.isBlank() || ".." in clean || '/' in name || '\\' in name) return null
            return "https://$HOST/$dir/${Uri.encode(name)}"
        }

        fun intent(context: Context, path: String, title: String?, fullscreen: Boolean = false): Intent =
            Intent(context, HtmlViewerActivity::class.java).putExtra(EXTRA_PATH, path).putExtra(EXTRA_TITLE, title).putExtra(EXTRA_FULL, fullscreen)

        /** Opens [path] (relative to the files folder) in the viewer. */
        fun open(context: Context, path: String, title: String? = null, fullscreen: Boolean = false): Boolean = runCatching {
            if (urlFor(path) == null) return false
            context.startActivity(intent(context, path, title, fullscreen).apply { if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            true
        }.getOrDefault(false)
    }

    private var web: WebView? = null
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private val fullscreen = mutableStateOf(false)
    private val pageTitle = mutableStateOf("")
    private val progress = mutableFloatStateOf(0f)
    private val error = mutableStateOf<String?>(null)
    private val copying = mutableStateOf(false)
    private var path: String = ""
    private lateinit var frame: FrameLayout
    private var lost = 0

    /** A new view in the place of one that was lost. */
    private fun again() { val v = makeWebView(); web = v; frame.removeAllViews(); frame.addView(v); urlFor(path)?.let { v.loadUrl(it) } }

    private val pickFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        fileCallback?.onReceiveValue(uris.toTypedArray()); fileCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pageTitle.value = intent.getStringExtra(EXTRA_TITLE) ?: savedInstanceState?.getString("title").orEmpty()
        val given = intent.getStringExtra(EXTRA_PATH) ?: COPY.takeIf { savedInstanceState != null && File(filesDir, it).isFile }; val from = if (given == null) sharedPage(intent) else null
        if (given?.let { urlFor(it) } == null && from == null) { finish(); return }
        val view = webOr(this) { makeWebView() }
        web = view as? WebView
        fun show(p: String) { path = p; web?.let { w -> if (savedInstanceState?.let { w.restoreState(it) } == null) urlFor(p)?.let { w.loadUrl(it) } } }
        if (given != null) show(given)
        else lifecycleScope.launch {
            // It may have to come from a cloud first, so the window does not wait for it.
            copying.value = true; val got = runCatching { withContext(Dispatchers.IO) { copyIn(from!!) } }.unlessCancelled(); copying.value = false
            got.onSuccess { name -> if (pageTitle.value.isBlank()) pageTitle.value = name.substringBeforeLast('.'); show(COPY) }.onFailure { error.value = "It could not be read: ${it.message}" }
        }
        frame = FrameLayout(this).apply { addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)) }
        fullscreen.value = savedInstanceState?.getBoolean("fullscreen") ?: intent.getBooleanExtra(EXTRA_FULL, false)
        applyFullscreen()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    fullscreen.value -> setFullscreen(false)
                    web?.canGoBack() == true -> web?.goBack()
                    else -> finish()
                }
            }
        })

        setContent {
            FocusTheme {
                val full by fullscreen
                Scaffold(topBar = { if (!full) Bar() }) { pad ->
                    Box(Modifier.fillMaxSize().padding(if (full) androidx.compose.foundation.layout.PaddingValues(0.dp) else pad)) {
                        AndroidView({ (frame.parent as? ViewGroup)?.removeView(frame); frame }, Modifier.fillMaxSize())
                        val p by progress
                        if (copying.value) LinearProgressIndicator(Modifier.align(Alignment.TopCenter).fillMaxWidth())
                        else if (p in 0.01f..0.99f) LinearProgressIndicator({ p }, Modifier.align(Alignment.TopCenter).padding(0.dp))
                        error.value?.let { e ->
                            Column(Modifier.align(Alignment.Center).padding(24.dp)) {
                                Text("The page could not be shown", style = MaterialTheme.typography.titleMedium)
                                Text(e, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        if (full) ExitFullscreen(Modifier.align(Alignment.TopEnd))
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @androidx.compose.runtime.Composable
    private fun Bar() {
        TopAppBar(
            title = { Text(pageTitle.value.ifBlank { "Page" }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { IconButton(onClick = { finish() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Close") } },
            actions = {
                IconButton(onClick = { error.value = null; web?.reload() ?: again() }) { Icon(Icons.Outlined.Refresh, "Reload") }
                IconButton(onClick = { openElsewhere() }) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Open in another app") }
                IconButton(onClick = { setFullscreen(true) }) { Icon(Icons.Outlined.Fullscreen, "Full screen") }
            },
        )
    }

    /** A small round button that fades after a few seconds but stays tappable; Back also leaves full screen. */
    @androidx.compose.runtime.Composable
    private fun ExitFullscreen(modifier: Modifier) {
        var faded by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { delay(2500); faded = true }
        val a by animateFloatAsState(if (faded) 0.3f else 0.9f, label = "exit")
        Box(modifier.safeDrawingPadding().padding(8.dp).alpha(a).background(Color.Black.copy(alpha = 0.55f), CircleShape)) {
            IconButton(onClick = { setFullscreen(false) }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Outlined.FullscreenExit, "Leave full screen", tint = Color.White)
            }
        }
    }

    private fun setFullscreen(on: Boolean) { fullscreen.value = on; applyFullscreen() }

    private fun applyFullscreen() {
        val c = WindowCompat.getInsetsController(window, window.decorView)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (fullscreen.value) c.hide(WindowInsetsCompat.Type.systemBars()) else c.show(WindowInsetsCompat.Type.systemBars())
    }

    /** The page another app shared, or asked to be opened. */
    private fun sharedPage(i: Intent): Uri? = i.data ?: @Suppress("DEPRECATION") (if (i.action == Intent.ACTION_SEND) i.getParcelableExtra(Intent.EXTRA_STREAM) else null)

    /** Copies that page to where the viewer may read it, in the place of the one before. Returns its name. */
    private fun copyIn(uri: Uri): String {
        val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "page.html"
        val f = File(filesDir, COPY); f.parentFile?.mkdirs(); val part = File(f.path + ".part")
        try { (contentResolver.openInputStream(uri) ?: error("the file is gone")).use { input -> part.outputStream().use { input.copyTo(it) } }; check(part.renameTo(f)) { "there is no room for it" } } finally { part.delete() }
        return name
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun makeWebView(): WebView {
        val loader = assetLoader(this)
        return WebView(this).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundColor(android.graphics.Color.WHITE)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                @Suppress("DEPRECATION") databaseEnabled = true
                mediaPlaybackRequiresUserGesture = false
                loadWithOverviewMode = true
                useWideViewPort = true
                builtInZoomControls = true
                displayZoomControls = false
                setSupportZoom(true)
                allowFileAccess = false
                allowContentAccess = false
                javaScriptCanOpenWindowsAutomatically = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                cacheMode = WebSettings.LOAD_DEFAULT
            }
            val self = this
            webViewClient = object : SteadyClient({
                if (web === self) web = null
                frame.removeView(self); self.destroy(); this@HtmlViewerActivity.progress.floatValue = 0f
                if (lost++ < PAGE_TRIES && !isFinishing) again() else error.value = "Android closed it to free memory. It may be too big for this phone. Tap reload to try again."
            }) {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                    loader.shouldInterceptRequest(request.url)

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val u = request.url
                    if (u.host == HOST) return false
                    // Links the page opens on purpose (a tap) go to the browser; scripts and frames load in place.
                    if (!request.isForMainFrame || !request.hasGesture()) return false
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, u)) }
                    return true
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, e: android.webkit.WebResourceError) {
                    if (request.isForMainFrame) error.value = e.description?.toString()
                }
            }
            webChromeClient = object : WebChromeClient() {
                private var custom: View? = null
                override fun onProgressChanged(view: WebView, newProgress: Int) { this@HtmlViewerActivity.progress.floatValue = newProgress / 100f }
                override fun onReceivedTitle(view: WebView, title: String?) {
                    if (!title.isNullOrBlank() && !title.startsWith("https://")) pageTitle.value = title
                }
                override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                    fileCallback?.onReceiveValue(null); fileCallback = callback
                    val types = params.acceptTypes.filter { it.contains('/') }.ifEmpty { listOf("*/*") }
                    return runCatching { pickFiles.launch(types.toTypedArray()); true }.getOrElse { fileCallback = null; false }
                }
                // Video and the Fullscreen API of the page itself.
                override fun onShowCustomView(v: View, callback: CustomViewCallback) {
                    custom = v
                    (window.decorView as ViewGroup).addView(v, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                    WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
                }
                override fun onHideCustomView() {
                    custom?.let { (window.decorView as ViewGroup).removeView(it) }; custom = null
                    applyFullscreen()
                }
            }
        }
    }

    private fun openElsewhere() {
        runCatching {
            val f = File(filesDir, path)
            val copy = File(File(cacheDir, "exports").apply { mkdirs() }, f.name.let { if (isHtml(it)) it else "$it.html" })
            f.copyTo(copy, overwrite = true)
            val uri = FileProvider.getUriForFile(this, "$packageName.exports", copy)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "text/html").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), pageTitle.value))
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web?.saveState(outState)
        outState.putBoolean("fullscreen", fullscreen.value); outState.putString("title", pageTitle.value)
    }

    override fun onPause() { super.onPause(); web?.onPause() }
    override fun onResume() { super.onResume(); web?.onResume() }

    override fun onDestroy() {
        fileCallback?.onReceiveValue(null); fileCallback = null
        web?.let { (it.parent as? ViewGroup)?.removeView(it); it.destroy() }
        web = null
        super.onDestroy()
    }
}
