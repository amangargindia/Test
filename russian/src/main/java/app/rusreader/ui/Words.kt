package app.rusreader.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rusreader.core.*
import app.rusreader.data.Rus
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The views of the word list. */
enum class View(val label: String) { ALL("All"), LEARNING("Learning"), QUEUE("In line"), KNOWN("Known"), NEW("New"), HARD("Hard"), OWN("Added"), IGNORED("Ignored") }

internal fun viewOf(core: Core, v: View): List<Word> {
    val limit = core.int("vocabLimit"); val order = compareBy<Word>({ it.rank ?: 999_999 }, { it.word })
    fun only(f: (Word) -> Boolean) = core.everyWord().filter { (core.row(it.key) == null || core.row(it.key) === it) && f(it) }.sortedWith(order)
    return when (v) {
        View.ALL -> only { core.raw(it.key) != "new" || !it.parked(limit) }
        View.LEARNING -> core.learning().map { l -> core.row(l) ?: Word("", l, core.meaning(l), "learning", null) }
        View.QUEUE -> core.queue()
        View.KNOWN -> only { core.raw(it.key) == "known" }.sortedWith(compareByDescending<Word> { core.card(it.key).last }.then(order))
        View.NEW -> only { core.raw(it.key) == "new" && !it.parked(limit) }
        View.HARD -> only { core.card(it.key).let { c -> c.reviewable && c.leech } }.sortedByDescending { core.card(it.key).lapses }
        View.OWN -> only { it.custom }
        View.IGNORED -> only { core.raw(it.key) == "ignored" }
    }
}

@Composable
fun WordsTab() {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current; val core = rus.core; val tick by rus.tick.collectAsState()
    var view by rememberSaveable { mutableStateOf(View.LEARNING) }; var query by rememberSaveable { mutableStateOf("") }; var adding by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(nav.wish) { when (nav.wish) { "learning" -> view = View.LEARNING; "queue" -> view = View.QUEUE }; if (nav.wish != null) { query = ""; nav.wish = null } }
    val counts = remember(tick) { View.entries.associateWith { viewOf(core, it).size } }
    val q = query.trim()
    // A form such as "улице" finds its dictionary word too.
    val byForm by produceState(emptyList<String>(), q) { val f = Ru.norm(q); value = emptyList(); if (f.length >= 2 && f.all { Ru.isLetter(it) || it == '-' }) { delay(250); value = withContext(rus.back) { rus.forms.find(setOf(f))[f].orEmpty() } } }
    val list = remember(tick, view, q, byForm) {
        if (q.isEmpty()) viewOf(core, view) else { val f = Ru.norm(q); val en = q.lowercase()
            core.everyWord().filter { core.row(it.key) == null || core.row(it.key) === it }.mapNotNull { w -> val m = w.meaning.lowercase()
                val rank = when { w.key == f -> 0; w.key in byForm -> 1; w.key.startsWith(f) -> 2; m == en || m.split(',', ';').any { it.trim() == en || it.trim() == "to $en" } -> 3; f.length > 2 && f in w.key -> 4; en.length > 2 && en in m -> 5; else -> return@mapNotNull null }; rank to w }
                .sortedWith(compareBy({ it.first }, { it.second.rank ?: 999_999 })).take(200).map { it.second } }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp)) {
        item("top") { Column(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(12.dp)) {
            Field(query, { query = it }, "Search, in any form", icon = Icons.Outlined.Search, action = ImeAction.Search)
            if (q.isEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { View.entries.forEach { v -> if ((counts[v] ?: 0) > 0 || v == view || v == View.LEARNING || v == View.NEW) Tab(v.label, v == view, counts[v]) { view = v } } }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { if ((counts[View.NEW] ?: 0) > 0) Quiet("Sort new words", Modifier.weight(1f), Icons.Outlined.SwapHoriz) { nav.go("sort") }; Quiet("Add a word", Modifier.weight(1f), Icons.Outlined.Add) { adding = true } }
                T(when (view) { View.LEARNING -> "${counts[view]} of ${core.int("learningCap")} learning places are taken."; View.QUEUE -> "Set to Learning, waiting for a place. The first is next."; View.HARD -> "Forgotten three times or more."; View.KNOWN -> "The last answered first."; View.NEW -> "The most frequent first."; else -> many(list.size, "word") }, style = Letters.small, color = t.soft)
            }
        } }
        if (list.isEmpty()) item("none") { Empty(if (q.isEmpty()) "No words here" else "Not in the list", if (q.isEmpty()) "Words come here as you read and answer cards." else "\"$q\" is not one of your words yet.", button = if (q.isNotEmpty() && q.any(Ru::isLetter)) "Add it" else null) { adding = true } }
        items(list, { "${it.id}/${it.key}" }) { w -> WordRow(w, tick, Modifier.animateItem()) { nav.go("word/${w.key}") } }
    }
    if (adding) AddWord(q.takeIf { it.any(Ru::isLetter) }.orEmpty()) { adding = false }
}

@Composable
private fun WordRow(w: Word, tick: Long, modifier: Modifier, onClick: () -> Unit) {
    val core = LocalRus.current.core; val t = LocalTones.current; val s = remember(tick, w) { core.status(w.key) }; val c = remember(tick, w) { core.card(w.key) }
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 4.dp, height = 34.dp).clip(CircleShape).background(if (s == Status.NEW) t.line else s.ink)); Wide(14)
        Column(Modifier.weight(1f)) { T(w.word, style = Letters.word, lines = 1); core.meaning(w.key).ifEmpty { w.meaning }.let { if (it.isNotEmpty()) T(it, style = Letters.small, color = t.soft, lines = 2) } }
        Wide(10)
        when { c.status == "learning" -> Pips(c.reps, core.needed); core.raw(w.key) == Status.QUEUED -> T("in line", style = Letters.small, color = t.gold); s == Status.NEW -> w.rank?.let { T("$it", style = Letters.small, color = t.soft) }; else -> T(s.label, style = Letters.small, color = s.ink) }
    }
}

@Composable
private fun AddWord(start: String, onClose: () -> Unit) {
    val rus = LocalRus.current; val nav = LocalNav.current; var word by rememberSaveable { mutableStateOf(start) }; var meaning by rememberSaveable { mutableStateOf("") }
    val key = Ru.norm(word); val have = rus.core.row(key); val ok = key.any(Ru::isLetter)
    AlertDialog(onClose, containerColor = LocalTones.current.sheet, title = { T("Add a word", style = Letters.head) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { Field(word, { word = it }, "The word in its dictionary form", action = ImeAction.Next, style = Letters.word); if (have != null) T("Already in the list: ${have.meaning}", style = Letters.small, color = LocalTones.current.soft) else Field(meaning, { meaning = it }, "What it means", action = ImeAction.Done)
            if (word.isNotBlank() && !ok) T("Type the word in Russian letters.", style = Letters.small, color = LocalTones.current.red) else T("It is set to Learning and takes a place when one is free.", style = Letters.small, color = LocalTones.current.soft) } },
        confirmButton = { TextButton({ rus.change { setStatus(key, Status.LEARNING, meaning = if (have == null) meaning.trim() else null) }; onClose(); nav.go("word/$key") }, enabled = ok) { Text(if (have != null) "Learn it" else "Add") } }, dismissButton = { TextButton(onClose) { Text("Cancel") } })
}

@Composable
fun WordPage(l: String) {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current; val core = rus.core; val c = LocalContext.current; val tick by rus.tick.collectAsState(); val notes by rus.notes.collectAsState()
    val w = core.row(l); val word = w?.word ?: l; val s = remember(tick) { core.status(l) }; val card = remember(tick) { core.card(l) }; val raw = core.raw(l); val today = rus.today()
    class Found(val story: Story, val n: Int, val at: IntRange) { val sentence get() = story.sentences[n] }
    val found by produceState<List<Found>?>(null, l) { val all = rus.allStories().sortedByDescending { it.created }; value = all.flatMap { st -> st.tokens.filter { core.lemma(st, it.form) == l }.distinctBy { it.sentence }.map { Found(st, it.sentence, it.start until it.end) } }.take(60) }
    val forms by produceState(emptyList<String>(), l) { value = withContext(rus.back) { rus.forms.of(setOf(l))[l].orEmpty() } }
    var editing by rememberSaveable { mutableStateOf(false) }; var all by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        TopLine("", nav::back) { Round(Icons.Outlined.EditNote, "Your note") { editing = true }; Round(Icons.AutoMirrored.Outlined.VolumeUp, "Say it") { rus.voice.say(word) } }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp).navigationBarsPadding(), Arrangement.spacedBy(14.dp)) {
            Column {
                T(word, style = Letters.hero.copy(fontSize = 44.sp, lineHeight = 50.sp)); T(remember(tick) { core.meaning(l) }.ifEmpty { "No meaning in the word list" }, style = Letters.head, color = t.soft)
                T(listOfNotNull(w?.pos?.ifEmpty { null }, w?.rank?.let { "number $it by frequency" }, if (w?.custom == true) "added by you" else null).joinToString("  ·  "), Modifier.padding(top = 4.dp), Letters.small, t.soft)
            }
            Choice(Status.entries.map { it to it.label }, s, ink = { it.fill }) { to -> rus.change { setStatus(l, to) } }
            notes[l]?.let { Sheet(color = t.goldWash, pad = PaddingValues(16.dp), onClick = { editing = true }) { T("Your note", style = Letters.small, color = t.gold); T(it) } }
            Sheet {
                when {
                    raw == Status.QUEUED -> { T("Waiting for a learning place", style = Letters.strong, color = t.gold); T("All ${core.int("learningCap")} places are taken. It moves up when a word becomes known.", style = Letters.small, color = t.soft) }
                    card.status == "learning" -> { Row(verticalAlignment = Alignment.CenterVertically) { T("${card.reps} of ${core.needed} days recalled", Modifier.weight(1f), Letters.strong, t.gold); Pips(card.reps, core.needed) }; T("Next card ${Days.relative(card.next, today).ifEmpty { "today" }}", style = Letters.small, color = t.soft) }
                    card.status == "known" -> { T("Known", style = Letters.strong, color = t.green); T("Next card ${Days.relative(card.next, today).ifEmpty { "today" }}, then every ${many(card.interval, "day")} or more", style = Letters.small, color = t.soft) }
                    s == Status.IGNORED -> T("Ignored: never marked, never asked.", color = t.soft)
                    else -> T("New: you have not started this word.", color = t.soft)
                }
                if (w != null) { val facts = listOfNotNull(w.count("reviewCount").toInt().takeIf { it > 0 }?.let { "Answered" to many(it, "time") }, card.lapses.takeIf { it > 0 }?.let { "Forgotten" to many(it, "time") }, w.count("storyHits").toInt().takeIf { it > 0 }?.let { "Met in stories" to many(it, "time") },
                    w.date("learningStartedAt").ifEmpty { null }?.let { "Started" to Days.short(it, today) }, w.date("firstKnownAt").ifEmpty { null }?.let { "First known" to Days.short(it, today) }, w.date("matureAt").ifEmpty { null }?.let { "Remembered for three weeks" to Days.short(it, today) })
                    if (facts.isNotEmpty()) { Gap(8); facts.forEach { (a, b) -> Row(Modifier.padding(vertical = 3.dp)) { T(a, Modifier.weight(1f), Letters.small, t.soft); T(b, style = Letters.small) } } } }
            }
            if (forms.size > 1) Sheet(onClick = { all = !all }) { Head("Forms"); Gap(6); T(if (all || forms.size <= 14) forms.joinToString(", ") else forms.take(14).joinToString(", ") + " and ${forms.size - 14} more", style = Letters.word.copy(fontSize = 17.sp)) }
            w?.example?.takeIf { it.isNotBlank() }?.let { Ru.example(it) }?.let { (ru, en) -> Sheet { Head("Example"); Gap(6); T(ru, style = Letters.word); T(en, style = Letters.small, color = t.soft) } }
            found?.let { f -> if (f.isNotEmpty()) Sheet(pad = PaddingValues(top = 18.dp, bottom = 8.dp)) { Head("In your stories: ${f.size}", Modifier.padding(horizontal = 18.dp)); f.take(if (all) 60 else 6).forEach { e ->
                Column(Modifier.fillMaxWidth().clickable { nav.go("read/${e.story.id}@${e.n}") }.padding(horizontal = 18.dp, vertical = 10.dp)) { Text(marked(e.sentence.ru, e.at), style = Letters.word.copy(fontSize = 17.sp), color = t.ink); if (e.sentence.en.isNotEmpty()) T(e.sentence.en, style = Letters.small, color = t.soft); T(e.story.title, style = Letters.tiny, color = t.blue) } }
                if (!all && f.size > 6) Quiet("Show all", Modifier.padding(horizontal = 18.dp, vertical = 8.dp).fillMaxWidth()) { all = true } } }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Quiet("Dictionary", Modifier.weight(1f)) { Out.dictionary(c, word) }; Quiet("Translate", Modifier.weight(1f)) { Out.translate(c, word) } }
        }
    }
    if (editing) { var text by remember { mutableStateOf(notes[l].orEmpty()) }
        AlertDialog({ editing = false }, containerColor = t.sheet, title = { T("Note to $word", style = Letters.head) }, text = { Field(text, { text = it }, "A trick to remember it, a phrase", lines = 4) }, confirmButton = { TextButton({ rus.setNote(l, text); editing = false }) { Text("Save") } }, dismissButton = { TextButton({ editing = false }) { Text("Cancel") } }) }
}

/** New words, one at a time, the most frequent first: know it, learn it, or skip. */
@Composable
fun SortPage() {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current; val core = rus.core; val tick by rus.tick.collectAsState()
    val ms = msOf()
    val s = rememberSort(rus); val l = s.word; var show by remember(s.at) { mutableStateOf(false) }; val on = if (t.dark) t.ground else androidx.compose.ui.graphics.Color.White
    Column(Modifier.fillMaxSize()) {
        TopLine("Sort new words", nav::back) { Round(Icons.AutoMirrored.Outlined.Undo, "Undo", enabled = remember(tick, s.at) { s.canUndo }) { s.undo() } }
        if (l == null) { Empty("All sorted", "No new words are left within the size of your word list. You can make the list longer in the settings.", button = "Settings") { nav.swap("settings") }; return@Column }
        T("${s.queue.size - s.at} left. ${s.count("known")} known, ${s.count("learning")} to learn.", Modifier.padding(horizontal = 20.dp), Letters.small, t.soft)
        AnimatedContent(s.at, Modifier.weight(1f).fillMaxWidth(), transitionSpec = { (fadeIn(tween(ms(140))) + slideInHorizontally(tween(ms(180))) { it / 5 }) togetherWith fadeOut(tween(ms(80))) }, label = "sort") { at -> val w = s.queue.getOrNull(at) ?: return@AnimatedContent; val row = core.row(w)
            Column(Modifier.fillMaxSize().clickable { show = true }.padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                T(row?.word ?: w, style = Letters.hero.copy(fontSize = 52.sp, lineHeight = 58.sp), align = TextAlign.Center); row?.rank?.let { T("number $it", style = Letters.small, color = t.soft) }; Round(Icons.AutoMirrored.Outlined.VolumeUp, "Say it", t.blue) { rus.voice.say(row?.word ?: w) }; Gap(10)
                if (show || at != s.at) { T(core.meaning(w).ifEmpty { "No meaning in the word list" }, style = Letters.title, align = TextAlign.Center); row?.example?.takeIf { it.isNotBlank() }?.let { Ru.example(it) }?.let { (ru, en) -> Gap(14); T(ru, style = Letters.word, align = TextAlign.Center); T(en, style = Letters.small, color = t.soft, align = TextAlign.Center) } } else T("Tap to see the meaning", color = t.soft)
            } }
        Column(Modifier.padding(16.dp).navigationBarsPadding(), Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Solid("Learn it", Modifier.weight(1f), color = t.amber) { s.status(Status.LEARNING) }; Solid("I know it", Modifier.weight(1f), color = t.green) { s.status(Status.KNOWN) } }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Quiet("Skip", Modifier.weight(1f)) { s.skip() }; Quiet("Ignore", Modifier.weight(1f), color = t.soft) { s.status(Status.IGNORED) } }
        }
    }
}

@Composable
private fun rememberSort(rus: Rus): Sitting = remember { (rus.kept["sorting"] as? Sitting)?.also { s -> s.refresh(rus.core.toSort().map { it.key }) }?.takeIf { !it.over } ?: Sitting(rus, "Sort", rus.core.toSort().map { it.key }, sorting = true).also { rus.kept["sorting"] = it } }
