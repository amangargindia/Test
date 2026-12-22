package app.focusproject.ui

import kotlinx.coroutines.delay
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.key
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.layout.Column
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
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

/** Grows and shrinks smoothly when what is inside does. */
@Composable
fun Modifier.smooth(): Modifier { val ms = (LocalMotion.current * 480).toInt(); return if (ms == 0) this else animateContentSize(tween(ms, easing = FastOutSlowInEasing)) }

/** For the entries of a lazy list with keys: a new one fades in, one that leaves fades out, and the others glide to their new places. */
@Composable
fun LazyItemScope.glide(): Modifier {
    val ms = (LocalMotion.current * 520).toInt()
    return if (ms == 0) Modifier else Modifier.animateItem(tween(ms), tween(ms, easing = FastOutSlowInEasing), tween(ms / 2))
}

/**
 * The rows of a short list that is not lazy. A row that leaves, such as a task that was ticked off, folds up and fades
 * instead of being gone at once; a new one unfolds.
 */
@Composable
fun <T : Any> FoldingRows(items: List<T>, id: (T) -> String, row: @Composable (place: Int, item: T) -> Unit) {
    val ms = (LocalMotion.current * 560).toInt()
    if (ms == 0) { items.forEachIndexed { i, x -> key(id(x)) { row(i, x) } }; return }
    val fold = remember { Fold(id) }
    remember(items) { fold.take(items); items }
    fold.drawn.forEachIndexed { i, x -> key(id(x)) {
        AnimatedVisibility(fold.states.getValue(id(x)), enter = expandVertically(tween(ms, easing = FastOutSlowInEasing)) + fadeIn(tween(ms)),
            exit = shrinkVertically(tween(ms, ms / 3, FastOutSlowInEasing)) + fadeOut(tween(ms * 2 / 3, ms / 4))) { Column { row(i, x) } }
    } }
}

/** Whether a row was just ticked off here: it shows that at once, while it folds up. It forgets by itself, should the row stay. */
@Composable
fun rememberTick(id: String): MutableState<Boolean> {
    val ticked = remember(id) { mutableStateOf(false) }
    if (ticked.value) LaunchedEffect(id) { delay(2_000); ticked.value = false }
    return ticked
}

/** Something that opens under its heading and closes again: it unfolds and folds up. */
@Composable
fun Folding(open: Boolean, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val ms = (LocalMotion.current * 520).toInt()
    if (ms == 0) { if (open) Column(modifier, content = content); return }
    AnimatedVisibility(open, modifier, enter = expandVertically(tween(ms, easing = FastOutSlowInEasing), Alignment.Top) + fadeIn(tween(ms, ms / 6)),
        exit = shrinkVertically(tween(ms, easing = FastOutSlowInEasing), Alignment.Top) + fadeOut(tween(ms / 2))) { Column(content = content) }
}

/** What [FoldingRows] draws: the rows of now, and between them those that are still folding up, where they were. */
internal class Fold<T : Any>(private val id: (T) -> String) {
    var drawn: List<T> = emptyList(); private set
    val states = HashMap<String, MutableTransitionState<Boolean>>()
    private var first = true

    fun take(items: List<T>) {
        val here = items.mapTo(HashSet(), id); val next = items.toMutableList(); var before = 0
        // Rows are walked in their old order, so one that leaves lands right after the neighbour it had.
        drawn.forEach { x ->
            val k = id(x); val s = states[k]
            if (k in here) before = next.indexOfFirst { id(it) == k } + 1
            else if (s != null && (s.currentState || !s.isIdle)) { s.targetState = false; next.add(before.coerceAtMost(next.size), x); before++ }
            else states.remove(k)
        }
        items.forEach { x -> states.getOrPut(id(x)) { MutableTransitionState(first) }.targetState = true }
        first = false; drawn = next
    }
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
