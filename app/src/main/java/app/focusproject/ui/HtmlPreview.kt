package app.focusproject.ui

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.webkit.WebViewAssetLoader
import java.io.File

/**
 * A live preview of an HTML page kept in the app (a note's attached page or a page source): the page really runs,
 * scripts and CDN libraries included, in a small window. It cannot be scrolled or tapped into (that would fight the
 * list around it); a tap calls [onOpen], which opens the full viewer. Links never navigate away from the preview.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HtmlPreview(path: String, onOpen: () -> Unit, modifier: Modifier = Modifier, height: Dp = 220.dp) {
    val url = HtmlViewerActivity.urlFor(path) ?: return
    var page by remember { mutableStateOf<WebView?>(null) }
    var lost by remember(path) { mutableIntStateOf(0) }
    // A page's scripts and animations stop with the app: Android would let them run on in the background.
    val shown = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(shown, page) {
        val watch = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) page?.onPause() else if (e == Lifecycle.Event.ON_START) page?.onResume() }
        shown.addObserver(watch)
        onDispose { shown.removeObserver(watch) }
    }
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(8.dp))) {
        if (lost <= PAGE_TRIES) key(lost) { AndroidView(
            factory = { c -> webOr(c) { ctx ->
                val loader = HtmlViewerActivity.assetLoader(ctx)
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    setBackgroundColor(android.graphics.Color.WHITE)
                    isVerticalScrollBarEnabled = false
                    isHorizontalScrollBarEnabled = false
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        loadWithOverviewMode = true
                        useWideViewPort = true
                        setSupportZoom(false)
                        allowFileAccess = false
                        allowContentAccess = false
                        javaScriptCanOpenWindowsAutomatically = false
                        mediaPlaybackRequiresUserGesture = true
                        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    }
                    webViewClient = object : SteadyClient({ lost++ }) {
                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                            loader.shouldInterceptRequest(request.url)
                        // The preview stays on its page.
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                            request.isForMainFrame && request.url.host != HtmlViewerActivity.HOST
                    }
                    loadUrl(url)
                    page = this
                }
            } },
            onRelease = { page = null; (it as? WebView)?.destroy() },
            modifier = Modifier.matchParentSize(),
        ) }
        // Above the page: takes every touch, so the list scrolls and a tap opens the page.
        Box(Modifier.matchParentSize().clickable(onClick = onOpen))
    }
}

/** The pages a note holds: attached HTML files written as `[label](att:name.html)`, as (label, viewer path). */
fun notePages(body: String): List<Pair<String, String>> =
    notePageLink.findAll(body).map { m -> m.groupValues[1] to "attachments/" + m.groupValues[2].substringAfterLast('/') }
        .filter { HtmlViewerActivity.isHtml(it.second) }.distinctBy { it.second }.toList()

private val notePageLink = Regex("""\[([^\]]*)]\(att:([^)\s]+)\)""")

/** Shared with the viewer: serves only the app's own page folders over its private https address. */
internal fun pageLoader(context: android.content.Context, host: String, dirs: List<String>): WebViewAssetLoader =
    WebViewAssetLoader.Builder().setDomain(host).apply {
        dirs.forEach { d -> addPathHandler("/$d/", WebViewAssetLoader.InternalStoragePathHandler(context, File(context.filesDir, d).apply { mkdirs() })) }
    }.build()
