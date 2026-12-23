package app.focusproject.bubble

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.view.KeyEvent
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

/**
 * The outside of a window that belongs to a service, not to an activity: the round ball and the study bubble. While it is
 * [open] it has the keyboard, and Back closes it. Older phones send Back as a key; since Android 16 it does not come at all
 * unless the window asks for it, so [listen] is called whenever it opens or closes. A closed one leaves Back to the app below.
 */
@SuppressLint("ViewConstructor")
internal class BackFrame(context: Context, private val open: () -> Boolean, private val close: () -> Unit) : FrameLayout(context) {
    private var stop: (() -> Unit)? = null

    override fun dispatchKeyEvent(e: KeyEvent): Boolean =
        if (open() && e.keyCode == KeyEvent.KEYCODE_BACK) { if (e.action == KeyEvent.ACTION_UP) close(); true } else super.dispatchKeyEvent(e)

    fun listen() {
        stop?.invoke(); stop = null
        if (Build.VERSION.SDK_INT < 33 || !open()) return
        val to = findOnBackInvokedDispatcher() ?: return; val back = OnBackInvokedCallback { if (open()) close() }
        runCatching { to.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, back); stop = { runCatching { to.unregisterOnBackInvokedCallback(back) } } }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); listen() }
    override fun onDetachedFromWindow() { stop?.invoke(); stop = null; super.onDetachedFromWindow() }
}
