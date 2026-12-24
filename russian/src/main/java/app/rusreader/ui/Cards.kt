package app.rusreader.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rusreader.core.*
import app.rusreader.data.Look
import app.rusreader.data.RussianVoice
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun CardsTab() {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current; val core = rus.core; val tick by rus.tick.collectAsState(); val look = rus.look; look.changes.collectAsState().value
    val due = remember(tick) { core.deck(Core.Deck.DUE) }; val learning = remember(tick) { core.deck(Core.Deck.LEARNING) }; val known = remember(tick) { core.deck(Core.Deck.KNOWN) }; val ahead = remember(tick) { core.ahead() }; val sort = remember(tick) { core.toSort() }
    val hard = remember(tick) { core.everyWord().map { it.key }.distinct().filter { core.card(it).let { c -> c.reviewable && c.leech } } }
    fun start(title: String, words: List<String>) { if (words.isNotEmpty()) { rus.kept["sitting"] = Sitting(rus, title, words.limited(rus)); nav.go("sitting") } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 28.dp), Arrangement.spacedBy(12.dp)) {
        Sheet(color = if (due.isEmpty()) t.sheet else t.tile, pad = PaddingValues(22.dp)) {
            val on = if (due.isEmpty()) t.ink else Color.White; val pale = if (due.isEmpty()) t.soft else Color(0xFFC6D3FF)
            Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { T(if (due.isEmpty()) "Nothing is due" else "${due.size}", style = Letters.hero.copy(fontSize = if (due.isEmpty()) 32.sp else 64.sp, lineHeight = 66.sp), color = on); T(if (due.isEmpty()) "Come back tomorrow, or test yourself below." else if (due.size == 1) "card due today" else "cards due today", color = pale) }; Sprig(Modifier.size(104.dp), 11, onTile = due.isNotEmpty()) }
            if (due.isNotEmpty()) { Gap(16); Solid("Start", Modifier.fillMaxWidth(), color = Color.White, on = Color(0xFF1B3796)) { start("Cards due today", due) } }
        }
        Deck("Test my learning words", "Every learning word you have not answered today", learning.size, t.gold) { start("Learning words", learning) }
        Deck("Review known words", "Known words whose day has come", known.size, t.green) { start("Known words", known) }
        Deck("Practise ahead", "Known words that are due soon", ahead.size, t.blue) { start("Practice ahead", ahead) }
        Deck("Hard words", "Forgotten three times or more", hard.size, t.red) { start("Hard words", hard) }
        Deck("Sort new words", "Say which words you know already", sort.size, t.blue) { nav.go("sort") }
        Sheet {
            Head("How cards ask"); Gap(10)
            Choice(Look.Side.entries.map { it to it.label }, look.side) { look.side = it }; Gap(6)
            Switched("Say the word aloud", look.sayCard) { look.sayCard = it }
            Switched("Answer by swiping", look.swipe, "Left: Again. Right: Good. Up: I know it.") { look.swipe = it }
            Gap(6); T("Cards in one sitting", style = Letters.text); Gap(6)
            Choice(listOf(0 to "All", 10 to "10", 20 to "20", 40 to "40"), look.sitting) { look.sitting = it }
        }
        T("A learning word becomes known after ${core.needed} days on which you recalled it. Again brings a word back today and starts its count anew. The same rules hold on the Kindle and the website.", Modifier.padding(horizontal = 6.dp), Letters.small, t.soft)
    }
}

@Composable
private fun Deck(title: String, what: String, n: Int, color: Color, onClick: () -> Unit) = Sheet(pad = PaddingValues(horizontal = 18.dp, vertical = 14.dp), onClick = if (n > 0) onClick else null) {
    Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { T(title, style = Letters.strong, color = if (n > 0) LocalTones.current.ink else LocalTones.current.soft); T(what, style = Letters.small, color = LocalTones.current.soft) }; T("$n", style = Letters.title, color = if (n > 0) color else LocalTones.current.soft) }
}

@Composable
fun SittingPage() {
    val rus = LocalRus.current; val nav = LocalNav.current
    val s = rus.kept["sitting"] as? Sitting
    if (s == null) LaunchedEffect(Unit) { nav.back() } else key(s) { SittingPage(s) }
}

@Composable
private fun SittingPage(s: Sitting) {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current
    val tick by rus.tick.collectAsState(); val look = rus.look; look.changes.collectAsState().value; val voice by rus.voice.state.collectAsState()
    val ms = msOf()
    val done = s.at.toFloat() / s.queue.size.coerceAtLeast(1)
    val word = s.word; val form = word?.let { rus.core.row(it)?.word ?: it }
    val stories by produceState(emptyList<Story>()) { value = listOfNotNull(s.story) + rus.allStories().sortedByDescending { it.created } }
    LaunchedEffect(s.at, s.over) { if (form != null && !s.shown && look.side != Look.Side.ENGLISH && (look.sayCard || look.side == Look.Side.LISTEN)) rus.voice.say(form) }
    LaunchedEffect(s.shown) { if (form != null && s.shown && look.side == Look.Side.ENGLISH && look.sayCard) rus.voice.say(form) }
    DisposableEffect(Unit) { onDispose { rus.voice.stop() } }
    val focus = remember { FocusRequester() }; LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun key(e: KeyEvent): Boolean { if (e.type != KeyEventType.KeyUp || s.over) return false; val review = s.kind(s.word!!) == Sitting.Kind.REVIEW
        return when { !s.shown && (e.key == Key.Spacebar || e.key == Key.Enter) -> { s.shown = true; true }; s.shown && review && e.key == Key.One -> { s.answer(Grade.AGAIN); true }; s.shown && review && (e.key == Key.Two || e.key == Key.Spacebar) -> { s.answer(Grade.GOOD); true }; s.shown && review && e.key == Key.Three -> { s.answer(Grade.KNOW); true }; else -> false } }

    Column(Modifier.fillMaxSize().focusRequester(focus).onKeyEvent(::key).focusable()) {
        Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(horizontal = 6.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Round(Icons.Outlined.Close, "Stop") { nav.back() }
            Line(done, Modifier.weight(1f).padding(horizontal = 8.dp), t.blue)
            T("${(s.at + if (s.over) 0 else 1)} of ${s.queue.size}", style = Letters.small, color = t.soft)
            Round(Icons.AutoMirrored.Outlined.Undo, "Undo the last answer", enabled = remember(tick, s.at) { s.canUndo }) { s.undo() }
        }
        if (voice == RussianVoice.State.NO_RUSSIAN && look.sayCard) VoiceMissing(Modifier.padding(horizontal = 16.dp))
        if (word == null) SittingEnd(s) else BoxWithConstraints(Modifier.weight(1f).align(Alignment.CenterHorizontally)) {
            // On a phone held sideways the buttons go beside the card, or nothing would be left of it.
            val low = maxHeight < 420.dp && maxWidth > 560.dp
            val kind = remember(s.at, tick) { s.kind(word) }
            val card: @Composable (Modifier) -> Unit = { m -> AnimatedContent(s.at, m, transitionSpec = { (fadeIn(tween(ms(160))) + scaleIn(tween(ms(200)), 0.96f)) togetherWith fadeOut(tween(ms(80))) }, label = "card") { at -> s.queue.getOrNull(at)?.let { FlashCard(s, it, at == s.at, stories, kind) } } }
            if (low) Row(Modifier.widthIn(max = 900.dp).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)), verticalAlignment = Alignment.CenterVertically) { card(Modifier.weight(1f).fillMaxHeight()); Box(Modifier.width(290.dp)) { Answers(s, word, kind) } }
            else Column(Modifier.widthIn(max = 640.dp)) { card(Modifier.weight(1f).fillMaxWidth()); Answers(s, word, kind) }
        }
    }
}

@Composable
private fun FlashCard(s: Sitting, l: String, live: Boolean, stories: List<Story>, kind: Sitting.Kind) {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current; val core = rus.core; val look = rus.look; val scope = rememberCoroutineScope(); val d = LocalDensity.current
    val row = core.row(l); val word = row?.word ?: l; val meaning = remember(l) { core.meaning(l, s.story) }; val shown = s.shown || !live
    val context = remember(l, stories) { stories.firstNotNullOfOrNull { st -> core.context(st, l) } }
    val x = remember { Animatable(0f) }; val y = remember { Animatable(0f) }; val far = with(d) { 96.dp.toPx() }
    val can = live && s.shown && look.swipe && kind == Sitting.Kind.REVIEW
    val pull = when { x.value < -far * 0.35f && abs(x.value) > abs(y.value) -> t.red to "Again"; x.value > far * 0.35f && abs(x.value) > abs(y.value) -> t.green to "Good"; y.value < -far * 0.35f -> t.blue to "I know it"; else -> null }
    Box(Modifier.fillMaxSize().padding(16.dp).graphicsLayer { translationX = x.value; translationY = y.value; rotationZ = x.value / 60f }
        .pointerInput(can, l) { if (can) detectDragGestures(onDragEnd = {
            val g = when { x.value < -far && abs(x.value) > abs(y.value) -> Grade.AGAIN; x.value > far && abs(x.value) > abs(y.value) -> Grade.GOOD; y.value < -far -> Grade.KNOW; else -> null }
            if (g != null) s.answer(g) else scope.launch { launch { x.animateTo(0f, spring()) }; y.animateTo(0f, spring()) }
        }, onDragCancel = { scope.launch { x.snapTo(0f); y.snapTo(0f) } }) { c, o -> c.consume(); scope.launch { x.snapTo(x.value + o.x); y.snapTo((y.value + o.y).coerceAtMost(40f)) } } }
        .shadow(if (t.dark) 0.dp else 14.dp, RoundedCornerShape(30.dp), ambientColor = t.tile, spotColor = t.tile).clip(RoundedCornerShape(30.dp)).background(t.sheet).border(if (pull != null) 3.dp else 1.dp, pull?.first ?: t.line, RoundedCornerShape(30.dp))
        .clickable(live && !s.shown, "Show the answer") { s.shown = true }) {
        Sprig(Modifier.align(Alignment.TopEnd).offset(x = 46.dp, y = (-46).dp).size(150.dp).graphicsLayer { alpha = if (t.dark) 0.5f else 0.35f }, l.hashCode())
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(26.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            val note = when (kind) { Sitting.Kind.NEW -> "New word"; Sitting.Kind.WAITING -> "Waiting for a learning place"; else -> if (s.repeated(l)) "Once more" else core.card(l).let { if (it.status == "learning") "Learning" else "Known" } }
            T(note, style = Letters.small, color = when (kind) { Sitting.Kind.REVIEW -> if (core.card(l).status == "learning") t.gold else t.green; else -> t.blue }); Gap(10)
            val russian = @Composable { T(word, style = Letters.hero.copy(fontSize = if (word.length > 14) 34.sp else 46.sp, lineHeight = 52.sp), align = TextAlign.Center); Round(Icons.AutoMirrored.Outlined.VolumeUp, "Say it", t.blue) { rus.voice.say(word) } }
            val ctx: @Composable (Boolean) -> Unit = { en -> context?.let { (sen, at) -> Gap(14); Text(marked(sen.ru, at), style = Letters.word, color = t.ink, textAlign = TextAlign.Center); if (en && sen.en.isNotEmpty()) { Gap(4); T(sen.en, style = Letters.small, color = t.soft, align = TextAlign.Center) } } }
            when (look.side) {
                Look.Side.RUSSIAN -> { russian(); if (!shown) ctx(false) }
                Look.Side.ENGLISH -> { T(meaning.ifEmpty { "(no meaning)" }, style = Letters.title, align = TextAlign.Center); if (shown) { Gap(12); russian() } }
                Look.Side.LISTEN -> if (shown) russian() else { Round(Icons.AutoMirrored.Outlined.VolumeUp, "Say it again", t.blue) { rus.voice.say(word) }; T("Listen, and say what it means", color = t.soft) }
            }
            if (shown) Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
                if (look.side != Look.Side.ENGLISH) { Gap(6); T(meaning.ifEmpty { "No meaning in the word list" }, style = Letters.head, color = if (meaning.isEmpty()) t.soft else t.ink, align = TextAlign.Center) }
                ctx(true)
                if (context == null) row?.example?.takeIf { it.isNotBlank() }?.let { Ru.example(it) }?.let { (ru, en) -> Gap(14); T(ru, style = Letters.word, align = TextAlign.Center); T(en, style = Letters.small, color = t.soft, align = TextAlign.Center) }
                rus.notes.collectAsState().value[l]?.let { Gap(12); T(it, style = Letters.small, color = t.gold, align = TextAlign.Center) }
                if (kind == Sitting.Kind.REVIEW) core.card(l).let { c -> Gap(16); if (c.status == "learning") Pips(c.reps, core.needed) else T("Last seen ${Days.relative(c.last, rus.today()).ifEmpty { "never" }}" + if (c.lapses > 0) ", forgotten ${many(c.lapses, "time")}" else "", style = Letters.small, color = t.soft) }
                Gap(12); Pill("Word page") { nav.go("word/$l") }
            } else { Gap(26); T("Tap to turn the card", style = Letters.small, color = t.soft) }
        }
        pull?.let { (c, w) -> T(w, Modifier.align(Alignment.TopCenter).padding(top = 18.dp).clip(RoundedCornerShape(12.dp)).background(c).padding(horizontal = 16.dp, vertical = 8.dp), Letters.strong, over(c)) }
    }
}

@Composable
private fun Answers(s: Sitting, l: String, kind: Sitting.Kind) {
    val rus = LocalRus.current; val t = LocalTones.current; val c = rus.core.card(l); val today = rus.today(); val on = if (t.dark) t.ground else Color.White
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp).navigationBarsPadding(), Arrangement.spacedBy(10.dp)) {
        fun next(g: Grade): String = Srs.rate(c, g, today, rus.core.needed, rus.core.full).first.let { n -> when { g == Grade.AGAIN -> "today"; c.status == "learning" && n.status == "learning" -> "${n.reps} of ${rus.core.needed}"; n.interval == c.interval && n.last == c.last && n.next == c.next -> "done today"; else -> many(n.interval, "day") } }
        if (!s.shown) Solid("Show the answer", Modifier.fillMaxWidth()) { s.shown = true }
        else when (kind) {
            Sitting.Kind.REVIEW -> {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Grade2("Again", next(Grade.AGAIN), t.red, on, Modifier.weight(1f)) { s.answer(Grade.AGAIN) }
                    Grade2("Good", next(Grade.GOOD), t.green, on, Modifier.weight(1f)) { s.answer(Grade.GOOD) }
                }
                Quiet(if (c.status == "learning") "I know it: done learning" else "Easy: skip ahead", Modifier.fillMaxWidth()) { s.answer(Grade.KNOW) }
            }
            Sitting.Kind.NEW -> { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Solid("Learn it", Modifier.weight(1f), color = t.amber) { s.status(Status.LEARNING) }; Solid("I know it", Modifier.weight(1f), color = t.green) { s.status(Status.KNOWN) } }; Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Quiet("Skip", Modifier.weight(1f)) { s.skip() }; Quiet("Ignore", Modifier.weight(1f), color = t.soft) { s.status(Status.IGNORED) } } }
            Sitting.Kind.WAITING -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Solid("Next", Modifier.weight(1f)) { s.skip() }; Solid("I know it", Modifier.weight(1f), color = t.green) { s.status(Status.KNOWN) } }
        }
    }
}

@Composable
private fun Grade2(name: String, then: String, color: Color, on: Color, modifier: Modifier, onClick: () -> Unit) =
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(color).press(onClick = onClick).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) { T(name, style = Letters.strong.copy(fontSize = 18.sp), color = on); T(then, style = Letters.tiny, color = on.copy(alpha = 0.85f)) }

@Composable
private fun ColumnScope.SittingEnd(s: Sitting) {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current; val tick by rus.tick.collectAsState(); val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { rus.scope.launch { rus.quietly() } }
    val left = remember(tick) { rus.core.deck(Core.Deck.DUE) }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp).navigationBarsPadding().widthIn(max = 640.dp).align(Alignment.CenterHorizontally), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        Sprig(Modifier.size(170.dp), s.answered + 3)
        T(if (s.answered == 0) "Nothing answered" else "Well done", style = Letters.hero)
        val good = s.count("good") + s.count("graduate"); val again = s.count("again")
        T(listOfNotNull(if (good > 0) "$good recalled" else null, if (again > 0) "$again again" else null, s.count("learning").takeIf { it > 0 }?.let { "$it to learn" }, s.count("known").takeIf { it > 0 }?.let { "$it known" }).joinToString(", "), color = t.soft)
        if (s.learnedNow.isNotEmpty()) Sheet(color = t.greenWash) { WordFlow("Now known", s.learnedNow, Status.KNOWN, null) }
        if (s.hard.isNotEmpty()) Sheet { WordFlow("Look at these once more", s.hard, Status.LEARNING, null) }
        if (left.isNotEmpty()) Solid("Go on: ${many(left.size, "card")} due", Modifier.fillMaxWidth()) { rus.kept["sitting"] = Sitting(rus, "Cards due today", left.limited(rus)) }
        else rus.next()?.takeIf { s.story == null }?.let { n -> Solid("Read: ${n.title}", Modifier.fillMaxWidth()) { nav.swap("read/${n.id}") } }
        Quiet("Close", Modifier.fillMaxWidth()) { nav.back() }
    }
}
