package app.focusproject.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView

/**
 * A page is drawn by a process of its own, which Android may end at any time to free memory. Unless a client says it
 * will deal with that, the whole app is ended with it. [lost] is told instead; the view cannot be used after it.
 */
open class SteadyClient(private val lost: () -> Unit) : WebViewClient() {
    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean { android.util.Log.w("Focus", "A page was lost, crashed: ${detail.didCrash()}"); lost(); return true }
}

/** How often one page is made again after it was lost. One that is lost more often is too much for the phone. */
const val PAGE_TRIES = 2

/** A web view made by [make], or a line of words while the phone has none to give: Android's own WebView is being updated, or was switched off. */
fun webOr(context: Context, make: (Context) -> WebView): View = try { make(context) } catch (e: RuntimeException) {
    android.util.Log.w("Focus", "No WebView", e)
    TextView(context).apply { text = "This phone cannot show web pages right now. Is \"Android System WebView\" being updated?"; gravity = Gravity.CENTER; setPadding(48, 48, 48, 48) }
}
