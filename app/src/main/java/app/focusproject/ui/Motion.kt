package app.focusproject.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** How long movements last, from Settings: 0 for none at all. */
val LocalMotion = compositionLocalOf { 0.5f }

/**
 * How the app moves. Going deeper slides the new page in from the right over the old one, Back slides it away again,
 * and switching between main tabs grows the new one in place, so a movement always says where you went.
 */
class Motion(val scale: Float) {
    val ms = (scale * 560).toInt()
    private val fade get() = ms * 3 / 5
    fun into(): EnterTransition = if (ms == 0) EnterTransition.None else slideInHorizontally(tween(ms, easing = FastOutSlowInEasing)) { it / 5 } + fadeIn(tween(fade, ms / 8))
    fun under(): ExitTransition = if (ms == 0) ExitTransition.None else slideOutHorizontally(tween(ms, easing = FastOutSlowInEasing)) { -it / 8 } + fadeOut(tween(ms / 3))
    fun backInto(): EnterTransition = if (ms == 0) EnterTransition.None else slideInHorizontally(tween(ms, easing = FastOutSlowInEasing)) { -it / 8 } + fadeIn(tween(fade, ms / 8))
    fun away(): ExitTransition = if (ms == 0) ExitTransition.None else slideOutHorizontally(tween(ms, easing = FastOutSlowInEasing)) { it / 5 } + fadeOut(tween(ms / 3))
    fun tabIn(): EnterTransition = if (ms == 0) EnterTransition.None else fadeIn(tween(fade, ms / 6)) + scaleIn(tween(ms, easing = FastOutSlowInEasing), 0.95f)
    fun tabOut(): ExitTransition = if (ms == 0) ExitTransition.None else fadeOut(tween(ms / 4)) + scaleOut(tween(ms / 2), 0.98f)
}

/** Rises and fades in the first time it is shown, each [index] a moment after the one before. Not again when scrolled back to. */
fun Modifier.appear(index: Int = 0): Modifier = composed {
    val scale = LocalMotion.current
    var seen by rememberSaveable { mutableStateOf(false) }
    if (scale == 0f || seen) return@composed this
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween((scale * 620).toInt(), (index.coerceAtMost(10) * scale * 90).toInt(), FastOutSlowInEasing)); seen = true }
    graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 28.dp.toPx() }
}

/** Gives a little under the finger. */
fun Modifier.sink(source: InteractionSource): Modifier = composed {
    val down by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (down && LocalMotion.current > 0f) 0.965f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow), label = "press")
    graphicsLayer { scaleX = s; scaleY = s }
}

/** A number that counts up to its value when it appears and slides to a new one when it changes. */
@Composable
fun counted(value: Double): Double {
    val scale = LocalMotion.current
    if (scale == 0f) return value
    var seen by rememberSaveable { mutableStateOf(false) }
    val a = remember { Animatable(if (seen) 1f else 0f) }
    var from by remember { mutableStateOf(if (seen) value else 0.0) }; var to by remember { mutableStateOf(value) }
    LaunchedEffect(value) {
        if (value != to) { from = from + (to - from) * a.value; to = value; a.snapTo(0f) }
        a.animateTo(1f, tween((scale * 1100).toInt(), easing = FastOutSlowInEasing)); seen = true
    }
    return if (a.value >= 1f) value else from + (to - from) * a.value
}

/** 0 to 1 once, for bars and rings that grow when they are first drawn. */
@Composable
fun grown(key: Any? = Unit): Float {
    val scale = LocalMotion.current
    if (scale == 0f) return 1f
    var seen by rememberSaveable(key?.toString()) { mutableStateOf(false) }
    val a = remember(key) { Animatable(if (seen) 1f else 0f) }
    LaunchedEffect(key) { a.animateTo(1f, tween((scale * 1200).toInt(), easing = FastOutSlowInEasing)); seen = true }
    return a.value
}
