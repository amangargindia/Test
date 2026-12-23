package app.rusreader.ui

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rusreader.core.*
import app.rusreader.data.Rus
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun TodayTab() {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current
    val tick by rus.tick.collectAsState(); val shelf by rus.shelf.collectAsState(); val locked by rus.locked.collectAsState(); val days by rus.days.collectAsState()
    val making by rus.making.collectAsState(); val studies by rus.studies.collectAsState(); val sync by rus.sync.collectAsState()
    val core = rus.core
    if (core.words.words.isEmpty() && shelf.isEmpty()) { Welcome(locked, sync); return }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 28.dp), Arrangement.spacedBy(14.dp)) {
        if (locked) Note("Locked: you can read and review, but nothing syncs.", action = "Unlock", onAction = { nav.go("unlock") })
        else sync.error?.let { e -> Note(e.title + " " + e.advice, t.red, t.redWash, action = "Try again", onAction = { rus.syncByHand() }) }
        Hero(remember(tick, shelf) { rus.next() })
        making?.let { MakingCard(it) }

        val due = remember(tick) { core.deck(Core.Deck.DUE) }; val waiting = remember(tick) { core.unread().size }
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
            Fact("${due.size}", if (due.size == 1) "card due" else "cards due", if (due.isEmpty()) "All done for today" else "Review now", if (due.isEmpty()) t.green else t.red, Modifier.weight(1f)) {
                if (due.isEmpty()) nav.to(2) else { rus.kept["sitting"] = Sitting(rus, "Cards due today", due.limited(rus)); nav.go("sitting") }
            }
            Fact("$waiting", if (waiting == 1) "story ready" else "stories ready", if (making?.over == false) "One is being made" else if (waiting == 0) "Make a story" else "Open the shelf", t.blue, Modifier.weight(1f)) { if (waiting == 0 && !locked && making == null) rus.makeStory() else nav.to(1) }
        }
        LearningNow(tick)
        Week(remember(tick, days, shelf) { rus.progress() })
        val now = studies.values.filter { it.state == Study.State.STUDYING }
        Sheet {
            Head("Grammar", action = if (now.isEmpty()) "Choose a topic" else "All topics", onAction = { nav.to(4) })
            if (now.isEmpty()) { Gap(4); T("Pick the topic you are studying. You get a short lesson, and the examples and exercises come from your own stories.", color = t.soft, style = Letters.small) }
            else Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(14.dp)) { now.sortedBy { it.since }.take(3).forEach { s -> val name = Topic.by[s.id]?.title ?: s.title
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable { nav.go("topic/${s.id}") }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) { Ring(s.ring, 54.dp, t.amber) { T("${s.row}", style = Letters.strong, color = t.gold) }; Gap(6); T(name, style = Letters.small, lines = 2, align = TextAlign.Center) }
            }; repeat((3 - now.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) } }
        }
    }
}

fun List<String>.limited(rus: Rus) = rus.look.sitting.let { n -> if (n > 0) take(n) else this }

/** The first thing on the page: the story to read, on a cobalt tile. */
@Composable
private fun Hero(next: ShelfItem?) {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current; val making by rus.making.collectAsState(); val locked by rus.locked.collectAsState()
    val pale = Color(0xFFC6D3FF)
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(t.tile).clipToBounds().press(label = if (next != null) "Read" else "Make a story") {
        if (next != null) nav.go("read/${next.id}") else if (locked) nav.go("unlock") else if (making == null) rus.makeStory() else nav.go("making")
    }) {
        Sprig(Modifier.align(Alignment.TopEnd).offset(x = 54.dp, y = (-46).dp).size(210.dp).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            // Lighter where a long title runs over it.
            .drawWithContent { drawContent(); drawRect(Brush.verticalGradient(0.5f to Color.Black, 0.72f to Color.Black.copy(alpha = 0.28f)), blendMode = BlendMode.DstIn) }, seed = next?.id.hashCode(), onTile = true)
        Column(Modifier.fillMaxWidth().padding(22.dp)) {
            T(when { next == null -> "Nothing left to read"; next.pos > 0 -> "Continue reading"; else -> "Next story" }, style = Letters.small.copy(fontWeight = FontWeight.Bold), color = pale)
            Spacer(Modifier.height(46.dp))
            T(next?.title ?: "Make a new story", Modifier.fillMaxWidth(0.88f), Letters.hero, Color.White, 3)
            Gap(16)
            if (next != null) {
                if (next.pos > 0) { Line(next.part, color = Color.White, off = Color.White.copy(alpha = 0.25f), height = 4.dp); Gap(12) }
                val left = ((next.words * (1 - next.part)) / 90).let { kotlin.math.ceil(it).toInt() }.coerceAtLeast(1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.clip(CircleShape).background(Color.White).padding(start = 12.dp, end = 18.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp), tint = Color(0xFF1B3796)); Wide(5); T(if (next.pos > 0) "Read on" else "Read", style = Letters.strong, color = Color(0xFF1B3796)) }
                    Wide(14); T(if (next.pos > 0) "about ${many(left, "minute")} left" else "${next.words} words, about ${many(left, "minute")}", style = Letters.small, color = pale)
                }
            } else T(if (locked) "Unlock Rus Reader to get your stories." else if (making?.over == false) "One is being made now. It takes a few minutes." else "It is written from the words you know, with the ones you are learning. It takes a few minutes.", style = Letters.small, color = pale)
        }
    }
}

@Composable
private fun Fact(n: String, what: String, act: String, color: Color, modifier: Modifier, onClick: () -> Unit) = Sheet(modifier.fillMaxHeight(), pad = PaddingValues(horizontal = 18.dp, vertical = 14.dp), onClick = onClick) {
    Row(verticalAlignment = Alignment.Bottom) { T(n, style = Letters.hero.copy(fontSize = 38.sp, lineHeight = 42.sp), color = color); Wide(8); T(what, Modifier.padding(bottom = 7.dp), Letters.small, LocalTones.current.soft) }
    T(act, style = Letters.small.copy(fontWeight = FontWeight.Bold), color = color)
}

/** The words with a learning place, how far each has come, and who is next in line. */
@Composable
private fun LearningNow(tick: Long) {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current; val core = rus.core
    val words = remember(tick) { core.learning() }; val queue = remember(tick) { core.queue() }; val need = core.needed; val cap = core.int("learningCap")
    Sheet(pad = PaddingValues(top = 16.dp, bottom = 10.dp)) {
        Head("Learning now", Modifier.padding(horizontal = 18.dp), "See all") { nav.to(3, "learning") }
        T("${words.size} of $cap places taken", Modifier.padding(horizontal = 18.dp), Letters.small, t.soft); Gap(6)
        if (words.isEmpty()) T("Tap a word in a story, or sort some new words, and it takes a place here.", Modifier.padding(horizontal = 18.dp, vertical = 8.dp), Letters.small, t.soft)
        words.take(maxOf(cap, 10)).forEach { l -> val c = core.card(l)
            Row(Modifier.fillMaxWidth().clickable { nav.go("word/$l") }.padding(horizontal = 18.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { T(core.row(l)?.word ?: l, style = Letters.word, lines = 1); core.meaning(l).let { if (it.isNotEmpty()) T(it, style = Letters.small, color = t.soft, lines = 2) } }
                Wide(12); Pips(c.reps, need)
            }
        }
        if (queue.isNotEmpty()) Row(Modifier.fillMaxWidth().clickable { nav.to(3, "queue") }.padding(horizontal = 18.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            T("Next: " + queue.take(3).joinToString(", ") { it.word } + if (queue.size > 3) " and ${queue.size - 3} more" else "", Modifier.weight(1f), Letters.small, t.soft); Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), tint = t.soft)
        }
    }
}

@Composable
private fun Week(p: Progress) {
    val nav = LocalNav.current; val t = LocalTones.current
    Sheet(onClick = { nav.go("progress") }) {
        Row(verticalAlignment = Alignment.Bottom) { T(if (p.streak > 0) many(p.streak, "day") + " in a row" else "This week", Modifier.weight(1f), Letters.head); if (p.streak > 0 && !p.todayDone) T("Today is still open", Modifier.padding(bottom = 3.dp), Letters.small, t.gold) }
        Gap(12)
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            p.last14.takeLast(7).forEach { d -> val on = d.active; val today = d.day == p.today; val name = Days.date(d.day)!!.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
                Column(Modifier.semantics(mergeDescendants = true) { contentDescription = "$name: " + if (on) "practised" else "nothing yet" }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(34.dp).clip(CircleShape).background(if (on) t.blue else if (today) t.wash else t.ground), Alignment.Center) { if (on) Icon(Icons.Outlined.Check, null, Modifier.size(18.dp), tint = t.onBlue) }
                    Gap(5); T(name, style = Letters.tiny.copy(fontWeight = if (today) FontWeight.Bold else FontWeight.Normal), color = if (today) t.ink else t.soft)
                }
            }
        }
    }
}

/** A story being made, step by step, as the job on GitHub tells it. */
@Composable
fun MakingCard(m: Rus.Making, open: Boolean = false) {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current
    if (m.quiet && !m.over && !open) { Row(Modifier.fillMaxWidth().clip(CircleShape).clickable { nav.go("making") }.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { T("A new story is being made", Modifier.weight(1f), Letters.small, t.soft); T("Show", style = Letters.small.copy(fontWeight = FontWeight.Bold), color = t.blue) }; return }
    val ready = m.ready
    Sheet(color = if (m.error != null) t.redWash else if (ready != null) t.wash else t.sheet) {
        when {
            ready != null -> { T("Your story is ready", style = Letters.head); T(rus.shelf.collectAsState().value[ready]?.title.orEmpty(), color = t.soft); Gap(12); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Solid("Read it now", Modifier.weight(1f)) { rus.dismissMaking(); if (nav.top == "making") nav.swap("read/$ready") else nav.go("read/$ready") }; Quiet("Later") { rus.dismissMaking(); if (nav.top == "making") nav.back() } } }
            m.nothing -> { T("No story this time", style = Letters.head); T("The job ran, but no story passed its checks. It tries again by itself.", color = t.soft); Gap(12); Quiet("Close") { rus.dismissMaking(); if (nav.top == "making") nav.back() } }
            m.error != null -> { T(m.error.title, style = Letters.head); T(m.error.advice, color = t.ink); T(m.error.code, style = Letters.tiny, color = t.soft); Gap(12); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Solid("Try again", Modifier.weight(1f)) { rus.makeStory() }; Quiet("Close") { rus.dismissMaking(); if (nav.top == "making") nav.back() } } }
            else -> {
                var now by remember { mutableLongStateOf(rus.nowMs()) }
                LaunchedEffect(m.started) { while (true) { now = rus.nowMs(); kotlinx.coroutines.delay(1000) } }
                val s = ((now - m.started) / 1000).coerceAtLeast(0)
                Row(Modifier.clickable(!open) { nav.go("making") }, verticalAlignment = Alignment.CenterVertically) { T("Making a story", Modifier.weight(1f), Letters.head); T("%d:%02d".format(s / 60, s % 60), style = Letters.small, color = t.soft) }
                Gap(8); LinearProgressIndicator(Modifier.fillMaxWidth().clip(CircleShape), color = t.blue, trackColor = t.line); Gap(10)
                if (m.stage.head.isNotEmpty()) T(m.stage.head, style = Letters.small, color = t.soft)
                T(m.stage.text, style = Letters.strong)
                if (m.stage.quiet) T("No news for ${(m.stage.age ?: 0) / 60} minutes. It may still be working.", style = Letters.small, color = t.gold)
                if (open) { m.stage.log.takeLast(12).forEach { T(it, Modifier.padding(top = 6.dp), Letters.small, t.soft) }; Gap(10); T("You can leave this page or close Focus: the story is made on GitHub and arrives with the next sync.", style = Letters.small, color = t.soft) }
            }
        }
    }
}

@Composable
fun MakingPage() {
    val rus = LocalRus.current; val nav = LocalNav.current; val m by rus.making.collectAsState()
    Column(Modifier.fillMaxSize()) {
        TopLine("Making a story", nav::back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp).navigationBarsPadding()) { m?.let { MakingCard(it, true) } ?: Empty("No story is being made", "Ask for one and follow it here. It usually takes three to six minutes.", button = "Make a story") { rus.makeStory() } }
    }
}

@Composable
private fun Welcome(locked: Boolean, sync: Rus.SyncState) {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Sprig(Modifier.size(190.dp), seed = 5); Gap(18)
        T("Russian, one story at a time", style = Letters.hero, align = TextAlign.Center); Gap(10)
        when {
            locked -> { T("Your words, stories and flashcards from Rus Reader, the same as on your Kindle.", color = t.soft, align = TextAlign.Center); Gap(24); Solid("Unlock with your PIN", Modifier.fillMaxWidth()) { nav.go("unlock") } }
            sync.error != null -> { T(sync.error.message, color = t.red, align = TextAlign.Center); Gap(24); Solid("Try again", Modifier.fillMaxWidth()) { rus.syncByHand() } }
            sync.busy -> { T("Bringing your words and stories. The first time takes a little longer.", color = t.soft, align = TextAlign.Center); Gap(24); LinearProgressIndicator(Modifier.width(180.dp).clip(CircleShape), color = t.blue, trackColor = t.line) }
            else -> { T("Your words and stories come with the first sync.", color = t.soft, align = TextAlign.Center); Gap(24); Solid("Sync now", Modifier.fillMaxWidth()) { rus.syncByHand() } }
        }
    }
}
