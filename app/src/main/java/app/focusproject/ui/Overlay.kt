package app.focusproject.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Pages that open over everything: full-screen editors and sheets that come up from the bottom. They are part of the
 * same window as the rest of the app rather than pop-up windows, so they slide in and out, follow the keyboard and
 * the system bars, and are never shut by a stray tap or swipe.
 */
class OverlayHost {
    internal class Page(val sheet: Boolean) {
        var content by mutableStateOf<@Composable () -> Unit>({})
        var locals by mutableStateOf<CompositionLocalContext?>(null)
        var open by mutableStateOf(true)
        var onDismiss by mutableStateOf({})
    }
    internal val pages = mutableStateListOf<Page>()
    val covered get() = pages.any { it.open && !it.sheet }
}
val LocalOverlay = staticCompositionLocalOf<OverlayHost?> { null }

@Composable
fun OverlayPages(host: OverlayHost, snackbar: SnackbarHostState) {
    val ms = (LocalMotion.current * 620).toInt()
    host.pages.toList().forEach { page -> key(page) {
        val shown = remember { MutableTransitionState(false) }
        shown.targetState = page.open
        LaunchedEffect(shown.isIdle, shown.currentState, page.open) { if (shown.isIdle && !shown.currentState && !page.open) host.pages.remove(page) }
        // Not "?: return@key": the compiler leaves an illegal call behind for it, and the phone refuses the whole class.
        val locals = page.locals
        if (locals != null && page.sheet) AnimatedVisibility(shown, enter = if (ms == 0) EnterTransition.None else fadeIn(tween(ms / 2)), exit = if (ms == 0) ExitTransition.None else fadeOut(tween(ms / 2, ms / 4))) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(remember { MutableInteractionSource() }, null, enabled = page.open) { page.onDismiss() }.semantics { contentDescription = "Close" })
        }
        if (locals != null) AnimatedVisibility(shown, Modifier.fillMaxSize(), enter = if (ms == 0) EnterTransition.None else slideInVertically(tween(ms, easing = FastOutSlowInEasing)) { if (page.sheet) it / 2 else it / 4 } + fadeIn(tween(ms / 2)),
            exit = if (ms == 0) ExitTransition.None else slideOutVertically(tween(ms * 3 / 4, easing = FastOutSlowInEasing)) { it / 2 } + fadeOut(tween(ms / 2))) {
            CompositionLocalProvider(locals) {
                if (page.sheet) SheetFrame(page) else Surface(Modifier.fillMaxSize()) { page.content() }
                if (!page.sheet) Box(Modifier.fillMaxSize().imePadding().navigationBarsPadding(), contentAlignment = Alignment.BottomCenter) { SnackbarHost(snackbar) }
            }
        }
    } }
}

/** A sheet is put away by its handle, the shade behind it or Back, not by moving what is inside it. */
@Composable
private fun SheetFrame(page: OverlayHost.Page) {
    BackHandler(page.open) { page.onDismiss() }
    var pulled by remember { mutableFloatStateOf(0f) }
    BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.BottomCenter) {
        Surface(Modifier.widthIn(max = 640.dp).fillMaxWidth().heightIn(max = maxHeight - 24.dp).offset { IntOffset(0, pulled.toInt()) }.clickable(remember { MutableInteractionSource() }, null) {},
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.navigationBarsPadding().imePadding()) {
                Box(Modifier.fillMaxWidth().height(28.dp).draggable(rememberDraggableState { pulled = (pulled + it).coerceAtLeast(0f) }, Orientation.Vertical, onDragStopped = { v -> if (pulled > 220f || v > 1400f) page.onDismiss() else pulled = 0f }), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(36.dp, 4.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(2.dp)))
                }
                page.content()
            }
        }
    }
}

/** Shows [content] over the whole app while this is in the composition. */
@Composable
fun FullPage(onDismiss: () -> Unit, content: @Composable () -> Unit) = Overlay(false, onDismiss, content)

/** Shows [content] in a sheet from the bottom while this is in the composition. [window]: opened from inside a pop-up window, which this must lie on top of. */
@Composable
fun Sheet(onDismiss: () -> Unit, window: Boolean = false, content: @Composable () -> Unit) = if (window) CompositionLocalProvider(LocalOverlay provides null) { Overlay(true, onDismiss, content) } else Overlay(true, onDismiss, content)

@Composable
private fun Overlay(sheet: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val host = LocalOverlay.current
    if (host == null) { // a window without the host, such as a widget's settings
        Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) { Surface(if (sheet) Modifier.fillMaxWidth().padding(12.dp) else Modifier.fillMaxSize(), shape = RoundedCornerShape(if (sheet) 28.dp else 0.dp)) { Column(Modifier.padding(top = if (sheet) 20.dp else 0.dp)) { content() } } }
        return
    }
    val page = remember { OverlayHost.Page(sheet) }
    val locals = currentCompositionLocalContext
    SideEffect { page.content = content; page.locals = locals; page.onDismiss = onDismiss }
    DisposableEffect(page) { host.pages += page; onDispose { page.open = false } }
}
