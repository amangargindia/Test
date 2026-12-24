package app.rusreader.ui

import android.app.Activity
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.rusreader.core.*
import app.rusreader.data.Look
import app.rusreader.data.Rus
import app.rusreader.data.RussianVoice
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Warm paper, for those who find white too bright. */
private val Paper = Tones(
    ground = Color(0xFFF6EEDD), sheet = Color(0xFFFDF8EC), ink = Color(0xFF2B2114), soft = Color(0xFF6B5A41), line = Color(0xFFE2D5BB), blue = Color(0xFF1D3FB0), wash = Color(0xFFDDE2F0), onBlue = Color.White,
    gold = Color(0xFF8A5503), goldWash = Color(0xFFF6DEAC), red = Color(0xFFA82236), redWash = Color(0xFFF7DDD6), green = Color(0xFF14654A), greenWash = Color(0xFFD9EBD9), tile = Color(0xFF1B3796), dark = false)

/** The word whose card is open. [top]: the card stands at the top, because the word is in the lower half. */
class Picked(val n: Int, val lemma: String, val form: String, val sentence: Int, val top: Boolean)

@Composable
fun ReaderPage(arg: String) {
    // "id@4": opened to look at the fifth sentence.
    val id = arg.substringBefore('@'); val at = arg.substringAfter('@', "").toIntOrNull()
    val rus = LocalRus.current; val nav = LocalNav.current; val look = rus.look
    rus.look.changes.collectAsState().value
    val story by produceState<Story?>(null, id) { value = rus.story(id); if (value == null) { rus.tell("This story is no longer on the phone."); nav.back() } }
    val night = isSystemInDarkTheme()
    val tones = when (look.page) { Look.Page.PORCELAIN -> Day; Look.Page.PAPER -> Paper; Look.Page.NIGHT -> Night; Look.Page.AUTO -> if (night) Night else Day }
    BarIcons(tones.dark)
    CompositionLocalProvider(LocalTones provides tones) {
        Box(Modifier.fillMaxSize().background(tones.ground)) { val s = story; if (s == null) CircularProgressIndicator(Modifier.align(Alignment.Center), color = tones.blue) else Reading(rus, s, at) }
    }
}

private fun android.content.Context.activity(): Activity? { var c: android.content.Context? = this; while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }; return null }

/** The clock and battery stay readable on a page of another colour than the phone's. */
@Composable
private fun BarIcons(dark: Boolean) {
    val view = LocalView.current; val w = LocalContext.current.activity()?.window ?: return
    val c = remember(w) { WindowCompat.getInsetsController(w, view) }
    DisposableEffect(c) { val was = c.isAppearanceLightStatusBars; val nav = c.isAppearanceLightNavigationBars; onDispose { c.isAppearanceLightStatusBars = was; c.isAppearanceLightNavigationBars = nav } }
    SideEffect { c.isAppearanceLightStatusBars = !dark; c.isAppearanceLightNavigationBars = !dark }
}

private fun Look.family(): FontFamily = when (letters) { Look.Letters.SERIF -> Letters.serif; Look.Letters.SANS -> Letters.sans; Look.Letters.PHONE -> FontFamily.Default }
private fun Look.body(ink: Color) = TextStyle(color = ink, fontFamily = family(), fontSize = size.sp, lineHeight = (size * leading / 10f).sp, localeList = LocaleList("ru"), lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))

@Composable
private fun Reading(rus: Rus, story: Story, at: Int?) {
    val nav = LocalNav.current; val t = LocalTones.current; val look = rus.look; val scope = rememberCoroutineScope()
    val changes by look.changes.collectAsState(); val tick by rus.tick.collectAsState()
    val context = LocalContext.current; val density = LocalDensity.current; val dir = LocalLayoutDirection.current; val fonts = LocalFontFamilyResolver.current
    val first = remember(story) { at?.let { n -> story.tokens.indexOfFirst { it.sentence == n }.takeIf { it >= 0 } } }
    /** Only looking at a sentence: the place you were reading at stays until you turn a page. */
    var visit by rememberSaveable { mutableStateOf(first != null) }
    var anchor by rememberSaveable { mutableIntStateOf(first ?: rus.shelf.value[story.id]?.pos ?: 0) }
    var picked by remember { mutableStateOf<Picked?>(null) }
    var settings by rememberSaveable { mutableStateOf(false) }
    val touched = remember { @Suppress("UNCHECKED_CAST") (rus.kept.getOrPut("touched/${story.id}") { HashSet<String>() } as HashSet<String>) }
    var active by remember { mutableLongStateOf(rus.nowMs()) }

    val status = remember(tick, story) { val memo = HashMap<String, Status>(); story.tokens.map { tok -> memo.getOrPut(tok.form) { rus.core.status(rus.core.lemma(story, tok.form), story, tok.form) } } }

    // ---- reading aloud ----
    val saying by rus.voice.now.collectAsState(); val voice by rus.voice.state.collectAsState(); var aloud by remember { mutableStateOf(false) }
    fun listen(from: Int) { aloud = true; picked = null; rus.voice.play(story.sentences.mapIndexed { i, s -> i to s.ru }.drop(from)) { aloud = false } }
    fun hush() { aloud = false; rus.voice.stop() }
    LaunchedEffect(voice) { if (voice == RussianVoice.State.NO_RUSSIAN || voice == RussianVoice.State.NO_ENGINE) { aloud = false } }
    DisposableEffect(Unit) { onDispose { rus.voice.stop() } }

    val window = context.activity()?.window
    DisposableEffect(window, look.awake) { if (look.awake) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) } }
    LaunchedEffect(anchor) { if (anchor != first) visit = false }
    LaunchedEffect(story.id, visit) { if (!visit) rus.shelve(story.id) { it.copy(opened = Days.iso(rus.nowMs())) } }
    LaunchedEffect(anchor, visit) { active = rus.nowMs(); if (!visit) rus.shelve(story.id) { if (Shelf.isDone(rus.core, it)) it else it.copy(pos = anchor) } }
    // Reading time: only while the page is on screen, and not more than two minutes after the last touch.
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) { owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { var s = 0; try { while (true) { kotlinx.coroutines.delay(5000); if (aloud || rus.nowMs() - active < 120_000) s += 5; if (s >= 60) { rus.read(s); s = 0 } } } finally { rus.read(s) } } }

    fun tap(n: Int, top: Boolean) {
        active = rus.nowMs(); if (aloud) hush()
        val r = rus.change { tap(story, n, picked?.lemma) } ?: return
        touched += r.lemma; picked = Picked(n, r.lemma, r.form, r.sentence, top)
        if (look.sayOnTap) rus.voice.say(r.form)
    }
    fun peek(n: Int, top: Boolean) { active = rus.nowMs(); if (aloud) hush(); val tok = story.tokens[n]; val l = rus.core.lemma(story, tok.form); touched += l; picked = Picked(n, l, tok.form, tok.sentence, top) }
    fun turned(words: IntRange) {
        if (story.local || !rus.core.flag("readerAutoKnown") || words.isEmpty()) return
        val evs = rus.change { autoKnown(story, words, touched) }
        if (evs.isNotEmpty()) rus.tell(many(evs.size, "new word is", "new words are") + " now known") { rus.setBack(evs) }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).heightIn(min = 52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Round(Icons.AutoMirrored.Outlined.ArrowBack, "Back", t.ink) { nav.back() }
            val pct = remember(status) { status.count { it == Status.KNOWN || it == Status.IGNORED } * 100 / status.size.coerceAtLeast(1) }
            T("$pct% known", Modifier.weight(1f).padding(start = 4.dp), Letters.small, t.soft, 1)
            Round(if (aloud) Icons.Filled.Pause else Icons.AutoMirrored.Outlined.VolumeUp, if (aloud) "Stop reading aloud" else "Read aloud", if (aloud) t.blue else t.soft, busy = aloud && voice == RussianVoice.State.STARTING) { if (aloud) hush() else listen(story.tokens.getOrNull(anchor)?.sentence ?: 0) }
            Round(Icons.Outlined.FormatSize, "Letters and page", t.soft) { settings = true }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val side = maxOf(look.margin.dp, (maxWidth - 660.dp) / 2)
            val w = with(density) { (maxWidth - side * 2).roundToPx() }; val h = with(density) { (maxHeight - 34.dp - 10.dp).roundToPx() - WindowInsets.navigationBars.getBottom(density) }
            val gap = with(density) { (look.size * 0.42f).sp.toPx() }
            // Laid out away from the screen's thread: a pasted chapter can be long.
            val book by produceState<Book?>(null, story, w, h, changes, density.fontScale, t.dark) {
                value = withContext(rus.back) { Book.make(story, TextMeasurer(fonts, density, dir, 0), Letters.hero.copy(color = t.ink, fontSize = (look.size * 1.55f).sp, lineHeight = (look.size * 1.8f).sp), look.body(t.ink), w, h, gap) }
            }
            var top0 by remember { mutableFloatStateOf(0f) }; val mid = with(density) { maxHeight.toPx() } * 0.52f
            Box(Modifier.fillMaxSize().onGloballyPositioned { top0 = it.positionInRoot().y }) {
                book?.let { b ->
                    val mark = Marks(status, picked?.n, saying.takeIf { aloud } ?: at.takeIf { visit && picked == null }, look.markNew, look.markLearning)
                    val low = { y: Float -> y - top0 > mid }
                    if (look.paged) Paged(rus, story, if (at == null) "end/read/${story.id}" else "end/read/${story.id}@$at", b, mark, anchor, side, saying.takeIf { aloud }, { anchor = it }, ::turned, { n, y -> tap(n, low(y)) }, { n, y -> peek(n, low(y)) }, { if (picked != null) { picked = null; true } else false })
                    else Scrolled(rus, story, b, mark, anchor, side, saying.takeIf { aloud }, { anchor = it }, { n, y -> tap(n, low(y)) }, { n, y -> peek(n, low(y)) }, { picked = null }) { turned(story.tokens.indices) }
                } ?: CircularProgressIndicator(Modifier.align(Alignment.Center), color = t.blue)
            }
            val p = picked; var shown by remember { mutableStateOf<Picked?>(null) }; if (p != null) shown = p
            for (atTop in listOf(true, false)) androidx.compose.animation.AnimatedVisibility(p != null && p.top == atTop, Modifier.align(if (atTop) Alignment.TopCenter else Alignment.BottomCenter), fadeIn(tween(ms(120))) + slideInVertically(tween(ms(180))) { if (atTop) -it / 3 else it / 3 }, fadeOut(tween(ms(100))) + slideOutVertically(tween(ms(140))) { if (atTop) -it / 3 else it / 3 }) {
                shown?.takeIf { it.top == atTop }?.let { WordCard(story, it, tick, { nl -> picked = Picked(it.n, nl, it.form, it.sentence, it.top) }) { picked = null } }
            }
            if (voice == RussianVoice.State.NO_RUSSIAN || voice == RussianVoice.State.NO_ENGINE) VoiceMissing(Modifier.align(Alignment.BottomCenter).padding(16.dp).navigationBarsPadding())
        }
    }
    if (settings) LookSheet(story) { settings = false }
}

@Composable
fun VoiceMissing(modifier: Modifier = Modifier) {
    val rus = LocalRus.current; val c = LocalContext.current; val t = LocalTones.current
    Note("This phone has no Russian voice yet.", t.blue, t.wash, modifier, "Install one") { rus.voice.close(); runCatching { c.startActivity(RussianVoice.install()) }.onFailure { rus.tell("Open the phone's text-to-speech settings and add Russian there.") } }
}

/** Where a word stands in a paragraph on screen, for tests that tap it. */
internal val WordPlace = SemanticsPropertyKey<(String) -> Offset?>("WordPlace")

class Marks(val status: List<Status>, val picked: Int?, val sentence: Int?, val new: Boolean, val learning: Boolean)

/** Lines [from]..[to] of a paragraph, with its words marked. */
@Composable
private fun Lines(b: Block, from: Int, to: Int, m: Marks, onTap: (Int?, Float) -> Unit, onHold: (Int, Float) -> Unit) {
    val t = LocalTones.current; val d = LocalDensity.current
    val top = b.top(from); val h = b.bottom(to) - top; var y0 by remember { mutableFloatStateOf(0f) }
    val tap by rememberUpdatedState(onTap); val hold by rememberUpdatedState(onHold); val slack = with(d) { 5.dp.toPx() }
    val em = with(d) { b.layout.layoutInput.style.fontSize.toPx() }
    val wash = t.goldWash; val gold = t.gold; val blue = t.blue; val said = t.wash
    Canvas(Modifier.fillMaxWidth().height(with(d) { h.toDp() }).onGloballyPositioned { y0 = it.positionInRoot().y }.semantics { this[WordPlace] = { f -> b.words.firstOrNull { b.text.substring(it.from, it.to) == f && b.layout.getLineForOffset(it.from) in from..to }?.let { b.boxes(it).first().center - Offset(0f, top) } } }.pointerInput(b, from) {
        detectTapGestures(onTap = { p -> tap(b.at(p + Offset(0f, top), slack), y0 + p.y) }, onLongPress = { p -> b.at(p + Offset(0f, top), slack)?.let { hold(it, y0 + p.y) } })
    }) {
        clipRect(left = -em, right = size.width + em) { translate(0f, -top) {
            val a = b.layout.getLineStart(from); val z = b.layout.getLineEnd(to)
            val th = (em * 0.075f).coerceAtLeast(1.5f)
            m.sentence?.let { n -> b.lines.firstOrNull { it.n == n && it.from < z && it.to > a }?.let { s -> b.boxes(s).forEach { r -> val base = b.layout.getLineBaseline(b.layout.getLineForVerticalPosition(r.center.y)); drawRoundRect(said, Offset(r.left - em * 0.12f, base - em * 0.95f), Size(r.width + em * 0.24f, em * 1.3f), CornerRadius(em * 0.2f)) } } }
            for (w in b.words) {
                if (w.to <= a || w.from >= z) continue
                val s = m.status[w.n]; val on = w.n == m.picked
                if (!on && !(s == Status.LEARNING && m.learning) && !(s == Status.NEW && m.new)) continue
                for (r in b.boxes(w)) {
                    val base = b.layout.getLineBaseline(b.layout.getLineForVerticalPosition(r.center.y)); val under = base + em * 0.24f
                    if (s == Status.LEARNING && m.learning) { drawRoundRect(wash, Offset(r.left - em * 0.08f, base - em * 0.86f), Size(r.width + em * 0.16f, em * 1.14f), CornerRadius(em * 0.16f)); drawLine(gold, Offset(r.left, under), Offset(r.right, under), th, StrokeCap.Round) }
                    if (s == Status.NEW && m.new) drawLine(blue, Offset(r.left + th / 2, under), Offset(r.right, under), th * 1.25f, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(0.01f, th * 2.6f)))
                    if (on) drawRoundRect(blue, Offset(r.left - em * 0.14f, base - em * 0.92f), Size(r.width + em * 0.28f, em * 1.27f), CornerRadius(em * 0.22f), style = androidx.compose.ui.graphics.drawscope.Stroke(th * 1.3f))
                }
            }
            drawText(b.layout)
        } }
    }
}

@Composable
private fun Paged(rus: Rus, story: Story, end: String, b: Book, m: Marks, anchor: Int, side: androidx.compose.ui.unit.Dp, saying: Int?, onPlace: (Int) -> Unit, onTurn: (IntRange) -> Unit, onTap: (Int, Float) -> Unit, onHold: (Int, Float) -> Unit, onClose: () -> Boolean) {
    val t = LocalTones.current; val d = LocalDensity.current; val scope = rememberCoroutineScope()
    val start by rememberUpdatedState(anchor)
    val pager = remember(b) { PagerState(if (rus.kept[end] == true) b.pages.size else b.pageOf(start)) { b.pages.size + 1 } }
    val turn by rememberUpdatedState(onTurn); val place by rememberUpdatedState(onPlace); val shut by rememberUpdatedState(onClose)
    fun go(n: Int) { if (n in 0..b.pages.size) scope.launch { pager.animateScrollToPage(n) } }
    LaunchedEffect(pager) {
        var last = pager.settledPage
        androidx.compose.runtime.snapshotFlow { pager.settledPage }.distinctUntilChanged().collect { p ->
            if (p != last) { shut(); if (p == last + 1) b.pages.getOrNull(last)?.let { turn(it.words) } }
            rus.kept[end] = p == b.pages.size
            b.pages.getOrNull(p)?.words?.takeIf { !it.isEmpty() }?.let { w -> if (p != last || start !in w) place(w.first) }
            last = p
        }
    }
    LaunchedEffect(saying) { saying?.let { s -> val n = story.tokens.indexOfFirst { it.sentence == s }; if (n >= 0) b.pageOf(n).let { p -> if (p != pager.currentPage) pager.animateScrollToPage(p) } } }
    val focus = remember { FocusRequester() }
    LaunchedEffect(rus.look.volumeKeys) { if (rus.look.volumeKeys) runCatching { focus.requestFocus() } }

    Column(Modifier.fillMaxSize().focusRequester(focus).onPreviewKeyEvent { e ->
        val step = when (e.key) { Key.VolumeDown -> if (rus.look.volumeKeys) 1 else 0; Key.VolumeUp -> if (rus.look.volumeKeys) -1 else 0; Key.PageDown, Key.DirectionRight, Key.Spacebar -> 1; Key.PageUp, Key.DirectionLeft -> -1; else -> 0 }
        if (step != 0 && e.type == KeyEventType.KeyDown) go(pager.currentPage + step); step != 0
    }.focusable()) {
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), beyondViewportPageCount = 1) { p ->
            val page = b.pages.getOrNull(p)
            if (page == null) TheEnd(story, side) { }
            else BoxWithConstraints(Modifier.fillMaxSize().pointerInput(pager) {
                // The margins turn the page; a tap beside the words closes the card.
                detectTapGestures { o -> if (!shut()) { if (o.x > size.width * 0.72f) go(p + 1) else if (o.x < size.width * 0.28f) go(p - 1) } }
            }.semantics { text = AnnotatedString(b.textOf(page)); customActions = listOf(CustomAccessibilityAction("Next page") { go(p + 1); true }, CustomAccessibilityAction("Previous page") { go(p - 1); true }) }) {
                val wide = constraints.maxWidth
                Column(Modifier.padding(start = side, end = side, top = 6.dp)) {
                    page.slices.forEachIndexed { i, s ->
                        if (i > 0) Spacer(Modifier.height(with(d) { (if (s.block == 1) b.gap * 2 else b.gap).toDp() }))
                        Lines(b.blocks[s.block], s.from, s.to, m, { n, y -> if (n != null) onTap(n, y) else shut() }, onHold)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(34.dp).padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            val p = pager.currentPage
            Line(p.toFloat() / b.pages.size, Modifier.weight(1f).clearAndSetSemantics {}, height = 3.dp); Wide(12)
            T(if (p == b.pages.size) "The end" else "${p + 1} of ${b.pages.size}", style = Letters.tiny, color = t.soft)
        }
    }
}

@Composable
private fun Scrolled(rus: Rus, story: Story, b: Book, m: Marks, anchor: Int, side: androidx.compose.ui.unit.Dp, saying: Int?, onPlace: (Int) -> Unit, onTap: (Int, Float) -> Unit, onHold: (Int, Float) -> Unit, onClose: () -> Unit, onAll: () -> Unit) {
    val d = LocalDensity.current; val start by rememberUpdatedState(anchor); val place by rememberUpdatedState(onPlace)
    val list = rememberLazyListState(if (start > 0) b.blockOf(start) else 0)
    LaunchedEffect(list, b) { androidx.compose.runtime.snapshotFlow { list.firstVisibleItemIndex }.distinctUntilChanged().collect { i -> val n = b.blocks.getOrNull(i)?.words?.firstOrNull()?.n ?: if (i == 0) 0 else null; if (n != null && b.blockOf(start) != i) place(n) } }
    LaunchedEffect(saying) { saying?.let { s -> val i = b.blocks.indexOfFirst { k -> k.lines.any { it.n == s } }; if (i >= 0 && list.layoutInfo.visibleItemsInfo.none { it.index == i && it.offset >= 0 && it.offset + it.size <= list.layoutInfo.viewportEndOffset }) list.animateScrollToItem(i) } }
    LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = 6.dp)) {
        items(b.blocks.size) { i -> val k = b.blocks[i]
            Box(Modifier.fillMaxWidth().padding(start = side, end = side, bottom = with(d) { (if (i == 0) b.gap * 2 else b.gap).toDp() }).semantics { text = AnnotatedString(k.text) }) { Lines(k, 0, k.layout.lineCount - 1, m, { n, y -> if (n != null) onTap(n, y) else onClose() }, onHold) }
        }
        item { TheEnd(story, side, scroll = false, onAll) }
    }
}

/** After the last page: the story's words, its grammar, the cards, and the way on. */
@Composable
private fun TheEnd(story: Story, side: androidx.compose.ui.unit.Dp, scroll: Boolean = true, onFinish: () -> Unit) {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current; val tick by rus.tick.collectAsState(); val shelf by rus.shelf.collectAsState()
    val item = shelf[story.id]; val done = remember(tick, shelf) { item != null && Shelf.isDone(rus.core, item) }
    val (learning, fresh) = remember(tick) { rus.core.storyWords(story) }
    var tagging by remember { mutableStateOf(false) }
    val next = remember(tick, shelf) { rus.next(story.id) }
    Column((if (scroll) Modifier.fillMaxSize().verticalScroll(rememberScrollState()) else Modifier.fillMaxWidth()).padding(horizontal = maxOf(side - 6.dp, 16.dp)).padding(top = 18.dp, bottom = 40.dp), Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { T(if (done) "Finished" else "The end", style = Letters.hero); T(story.title, color = t.soft) }
            Sprig(Modifier.size(92.dp), seed = story.id.hashCode())
        }
        if (!done) Solid("I have read it", Modifier.fillMaxWidth(), Icons.Outlined.Check) {
            onFinish(); rus.finished(story.id); rus.kept.remove("touched/${story.id}")
            rus.scope.launch { rus.quietly(); rus.topUp() }
        }
        if (learning.isNotEmpty() || fresh.isNotEmpty()) Sheet {
            Head("Words in this story"); Gap(8)
            if (learning.isNotEmpty()) WordFlow("Learning", learning, Status.LEARNING, story)
            if (fresh.isNotEmpty()) { if (learning.isNotEmpty()) Gap(12); WordFlow("Still new", fresh.take(40), Status.NEW, story) }
            Gap(14)
            Quiet("Cards from this story: ${learning.size + fresh.size}", Modifier.fillMaxWidth(), Icons.Outlined.Style) { rus.kept["sitting"] = Sitting(rus, "Cards from the story", rus.core.storyDeck(story).limited(rus), story); nav.go("sitting") }
        }
        if (story.summary.isNotEmpty()) Sheet { Head("Grammar in this story"); story.summary.forEach { Row(Modifier.padding(top = 9.dp)) { Box(Modifier.padding(top = 8.dp).size(6.dp).clip(CircleShape).background(t.blue)); Wide(10); T(it, style = Letters.text) } } }
        val tags = remember(tick, shelf) { item?.let { Shelf.tags(rus.core, it) }.orEmpty() }
        Quiet(if (tags.isEmpty()) "Add a tag" else tags.joinToString(", "), Modifier.fillMaxWidth(), Icons.AutoMirrored.Outlined.Label) { tagging = true }
        if (done) { if (next != null) Solid("Next: ${next.title}", Modifier.fillMaxWidth()) { nav.swap("read/${next.id}") } else Solid("Back to Today", Modifier.fillMaxWidth()) { nav.to(0) } }
    }
    if (tagging && item != null) TagSheet(item) { tagging = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WordFlow(label: String, words: List<String>, s: Status, story: Story?) {
    val rus = LocalRus.current; val nav = LocalNav.current
    T(label, style = Letters.small, color = LocalTones.current.soft); Gap(6)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        words.forEach { l -> T(rus.core.row(l)?.word ?: l, Modifier.clip(RoundedCornerShape(12.dp)).background(s.wash).clickable { nav.go("word/$l") }.padding(horizontal = 12.dp, vertical = 9.dp), Letters.word.copy(fontSize = 17.sp), s.ink) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LookSheet(story: Story, onClose: () -> Unit) {
    val rus = LocalRus.current; val look = rus.look; look.changes.collectAsState().value; val t = LocalTones.current; val nav = LocalNav.current
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), containerColor = t.sheet) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp).navigationBarsPadding(), Arrangement.spacedBy(14.dp)) {
            T("Она читает новую книгу.", Modifier.fillMaxWidth(), look.body(t.ink), t.ink)
            Slide("Letter size", look.size.toFloat(), 15f..36f, 20, "${look.size}") { look.size = it.toInt() }
            Slide("Line spacing", look.leading.toFloat(), 13f..24f, 10, "%.1f".format(java.util.Locale.ROOT, look.leading / 10f)) { look.leading = it.toInt() }
            Slide("Margins", look.margin.toFloat(), 12f..48f, 8, "${look.margin}") { look.margin = it.toInt() }
            Choice(Look.Letters.entries.map { it to it.label }, look.letters) { look.letters = it }
            Choice(Look.Page.entries.map { it to if (it == Look.Page.AUTO) "Auto" else it.label }, look.page) { look.page = it }
            Choice(listOf(true to "Turn pages", false to "Scroll"), look.paged) { look.paged = it }
            Switched("Mark new words", look.markNew) { look.markNew = it }
            Switched("Mark learning words", look.markLearning) { look.markLearning = it }
            Switched("Say a word when I tap it", look.sayOnTap) { look.sayOnTap = it }
            if (look.paged) Switched("Volume keys turn the page", look.volumeKeys) { look.volumeKeys = it }
            Switched("Keep the screen on", look.awake) { look.awake = it }
            Quiet("More settings", Modifier.fillMaxWidth()) { onClose(); nav.go("settings") }
        }
    }
}

@Composable
fun Slide(label: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, shown: String, onChange: (Float) -> Unit) = Column {
    var v by remember(value) { mutableFloatStateOf(value) }
    Row { T(label, Modifier.weight(1f)); T(shown, color = LocalTones.current.soft) }
    Slider(v, { v = it; if (it.toInt() != value.toInt() || range.endInclusive < 3f) onChange(it) }, Modifier.semantics { contentDescription = label }, valueRange = range, steps = steps, colors = androidx.compose.material3.SliderDefaults.colors(activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent))
}

@Composable
fun Switched(label: String, on: Boolean, help: String = "", enabled: Boolean = true, onChange: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(enabled, role = Role.Switch) { onChange(!on) }.semantics { toggleableState = if (on) androidx.compose.ui.state.ToggleableState.On else androidx.compose.ui.state.ToggleableState.Off }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { T(label); if (help.isNotEmpty()) T(help, style = Letters.small, color = LocalTones.current.soft) }
        Wide(12); androidx.compose.material3.Switch(on, null, enabled = enabled)
    }
