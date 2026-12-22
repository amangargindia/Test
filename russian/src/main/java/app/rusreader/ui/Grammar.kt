package app.rusreader.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.rusreader.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun GrammarTab() {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current; val studies by rus.studies.collectAsState(); val shelf by rus.shelf.collectAsState(); val tick by rus.tick.collectAsState()
    var adding by rememberSaveable { mutableStateOf(false) }
    val met by produceState(emptyMap<String, Int>(), shelf.size, tick == 0L) { val all = rus.allStories(); value = withContext(Dispatchers.Default) { val notes = all.flatMap { s -> s.sentences.flatMap { it.notes } }; Topic.all.associate { tp -> tp.id to notes.count(tp.fits) } } }
    val done = studies.values.count { it.state == Study.State.DONE }; val own = studies.values.filter { it.own }.sortedBy { it.title }
    val groups = Topic.groups.map { g -> g to Topic.all.filter { it.group == g }.map { it.id to it.title } } + if (own.isEmpty()) emptyList() else listOf("Your topics" to own.map { it.id to it.title })
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 28.dp), Arrangement.spacedBy(14.dp)) {
        Sheet { Row(verticalAlignment = Alignment.CenterVertically) {
            Ring(done / (Topic.all.size + own.size).toFloat(), 72.dp, t.green, 6.dp) { T("$done", style = Letters.title, color = t.green) }; Wide(16)
            Column(Modifier.weight(1f)) { T("$done of ${Topic.all.size + own.size} topics done", style = Letters.head); T("A circle fills with ten right answers in a row. The exercises come from the stories you have read.", style = Letters.small, color = t.soft) } } }
        val now = studies.values.filter { it.state == Study.State.STUDYING }.sortedBy { it.since }
        if (now.isNotEmpty()) Circles("Studying now", now.map { it.id to (Topic.by[it.id]?.title ?: it.title) }, studies, met) { nav.go("topic/$it") }
        groups.forEach { (g, l) -> Circles(g, l, studies, met) { nav.go("topic/$it") } }
        Quiet("Add a topic of your own", Modifier.fillMaxWidth(), Icons.Outlined.Add) { adding = true }
    }
    if (adding) TopicDialog("", "", { adding = false }) { a, b -> adding = false; nav.go("topic/" + rus.addTopic(a, b)) }
}

@Composable
private fun TopicDialog(title: String, note: String, onClose: () -> Unit, onSave: (String, String) -> Unit) {
    var a by rememberSaveable { mutableStateOf(title) }; var b by rememberSaveable { mutableStateOf(note) }
    AlertDialog(onClose, containerColor = LocalTones.current.sheet, title = { T(if (title.isEmpty()) "A topic of your own" else "Change the topic", style = Letters.head) }, text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { Field(a, { a = it }, "Its name", action = ImeAction.Next); Field(b, { b = it }, "Your lesson: rules, examples, links", lines = 6) } },
        confirmButton = { TextButton({ onSave(a, b) }, enabled = a.isNotBlank()) { Text("Save") } }, dismissButton = { TextButton(onClose) { Text("Cancel") } })
}

/** Topics as circles, three in a row (more on a wide screen). */
@Composable
private fun Circles(title: String, topics: List<Pair<String, String>>, studies: Map<String, Study>, met: Map<String, Int>, onOpen: (String) -> Unit) = Sheet(pad = PaddingValues(horizontal = 10.dp, vertical = 16.dp)) {
    val t = LocalTones.current
    Head(title, Modifier.padding(horizontal = 8.dp)); Gap(8)
    BoxWithConstraints { val per = (maxWidth / 112.dp).toInt().coerceIn(2, 6)
        Column { topics.chunked(per).forEach { r -> Row { r.forEach { (id, name) -> val s = studies[id] ?: Study(id); val color = when (s.state) { Study.State.DONE -> t.green; Study.State.STUDYING -> t.gold; else -> t.blue }
            Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).clickable { onOpen(id) }.semantics(mergeDescendants = true) { contentDescription = name + when (s.state) { Study.State.DONE -> ", done"; Study.State.STUDYING -> ", studying"; else -> "" } }.padding(vertical = 10.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Ring(s.ring, 62.dp, if (s.state == Study.State.STUDYING) t.amber else color, 5.dp) { if (s.state == Study.State.DONE) Icon(Icons.Outlined.Check, null, tint = t.green) else T(Marks2[id] ?: name.take(1), style = Letters.head, color = if (s.state == Study.State.NONE) t.soft else color) }
                Gap(7); T(name, style = Letters.small, align = TextAlign.Center, lines = 3); (met[id] ?: 0).let { if (it > 0) T("$it in stories", style = Letters.tiny, color = t.soft) }
            } }; repeat(per - r.size) { Spacer(Modifier.weight(1f)) } } } } }
}

/** A short sign in the middle of each circle. */
private val Marks2 = mapOf("nom" to "кто", "acc-object" to "-у", "acc-where-to" to "куда", "pre-place" to "где", "pre-about" to "о", "gen-of" to "чей", "gen-prep" to "из", "gen-none" to "нет", "dat-whom" to "кому", "dat-prep" to "по", "dat-feel" to "мне", "ins-with" to "с", "ins-be" to "-ом", "ins-place" to "под",
    "plural" to "-ы", "gen-plural" to "-ов", "plural-cases" to "-ах", "adjectives" to "-ый", "short-adjectives" to "рад", "comparison" to "-ее", "possessives" to "свой", "this-that" to "тот", "pronouns" to "я", "present-1" to "-ешь", "present-2" to "-ишь", "past" to "-л", "future" to "буду", "aspect" to "с-", "aspect-pairs" to "по-", "reflexive" to "-ся",
    "imperative" to "-й", "conditional" to "бы", "participles" to "-щий", "gerunds" to "-я", "go" to "идти", "prefix-motion" to "вы-", "which" to "кот.", "that-so-that" to "что", "joining" to "и", "no" to "не", "some-any" to "-то", "time" to "час", "adverbs" to "-о")

@Composable
fun TopicPage(id: String) {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current; val studies by rus.studies.collectAsState(); val s = studies[id] ?: Study(id); val topic = Topic.by[id]
    val examples by produceState<List<Practice.Example>?>(null, id) { val all = rus.allStories().sortedByDescending { it.created }; value = if (topic == null) emptyList() else withContext(Dispatchers.Default) { Practice.examples(topic, all) } }
    var editing by rememberSaveable { mutableStateOf(false) }; var more by rememberSaveable { mutableStateOf(false) }; var sure by remember { mutableStateOf(false) }
    if (topic == null && !s.own) { LaunchedEffect(Unit) { nav.back() }; return }
    fun set(to: Study.State) = rus.study(id) { it.copy(state = to, since = if (to == Study.State.STUDYING) rus.today() else it.since, done = if (to == Study.State.DONE) rus.today() else "") }
    Column(Modifier.fillMaxSize()) {
        TopLine("", nav::back) { if (s.own) Round(Icons.Outlined.Edit, "Change") { editing = true } else Round(Icons.Outlined.EditNote, "Your note") { editing = true } }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp).navigationBarsPadding(), Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { T(topic?.title ?: s.title, style = Letters.hero); topic?.let { T(it.ru, style = Letters.word, color = t.soft) } }; Ring(s.ring, 58.dp, if (s.state == Study.State.DONE) t.green else t.amber) { if (s.state == Study.State.DONE) Icon(Icons.Outlined.Check, "Done", tint = t.green) else T("${s.row}", style = Letters.strong, color = t.gold) } }
            topic?.let { T(it.line, style = Letters.text.copy(fontSize = Letters.word.fontSize)) }
            Choice(listOf(Study.State.NONE to "Not now", Study.State.STUDYING to "Studying", Study.State.DONE to "Done"), s.state, ink = { if (it == Study.State.DONE) t.green else if (it == Study.State.STUDYING) t.amber else t.blue }) { set(it) }
            if (s.right + s.wrong > 0) T("${s.right} right, ${s.wrong} wrong. ${s.row} right in a row." + if (s.done.isNotEmpty()) " Done on ${Days.short(s.done, rus.today())}." else "", style = Letters.small, color = t.soft)
            if (s.note.isNotEmpty()) Sheet(color = t.goldWash, pad = PaddingValues(16.dp), onClick = { editing = true }) { if (!s.own) T("Your note", style = Letters.small, color = t.gold); T(s.note) }
            topic?.lesson?.forEach { b -> when (b) {
                is Topic.P -> T(b.text)
                is Topic.T -> Table(b.rows)
                is Topic.X -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(t.wash).padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { T(b.ru, style = Letters.word); T(b.en, style = Letters.small, color = t.soft) }; Round(Icons.AutoMirrored.Outlined.VolumeUp, "Say it", t.blue) { rus.voice.say(b.ru) } }
            } }
            if (topic != null) examples?.let { e ->
                if (e.isEmpty()) T("None of your stories has an example of this yet. They appear here as you read.", style = Letters.small, color = t.soft)
                else {
                    Solid("Practise: ${many(minOf(e.size, 10), "question")}", Modifier.fillMaxWidth(), Icons.Outlined.FitnessCenter) { if (s.state == Study.State.NONE) set(Study.State.STUDYING); nav.go("practice/$id") }
                    Sheet(pad = PaddingValues(top = 18.dp, bottom = 8.dp)) { Head("In your stories: ${e.size}", Modifier.padding(horizontal = 18.dp))
                        e.take(if (more) 40 else 5).forEach { x -> Column(Modifier.fillMaxWidth().clickable { nav.go("read/${x.story}") }.padding(horizontal = 18.dp, vertical = 10.dp)) { Text(marked(x.sentence.ru, x.at), style = Letters.word.copy(fontSize = Letters.text.fontSize * 1.08f), color = t.ink); T(x.note.text, style = Letters.small, color = t.soft) } }
                        if (!more && e.size > 5) Quiet("Show more", Modifier.padding(horizontal = 18.dp, vertical = 8.dp).fillMaxWidth()) { more = true } }
                }
            } ?: CircularProgressIndicator(color = t.blue)
            if (s.own) { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Quiet("I got it right", Modifier.weight(1f), color = t.green) { rus.practised(id, true) }; Quiet("Not yet", Modifier.weight(1f), color = t.red) { rus.practised(id, false) } }; Quiet(if (sure) "Tap again to delete this topic" else "Delete this topic", Modifier.fillMaxWidth(), Icons.Outlined.DeleteOutline, color = t.red) { if (sure) { rus.forgetStudy(id); nav.back() } else sure = true } }
        }
    }
    if (editing) { if (s.own) TopicDialog(s.title, s.note, { editing = false }) { a, b -> editing = false; rus.study(id) { it.copy(title = a.trim(), note = b.trim()) } } else { var text by rememberSaveable { mutableStateOf(s.note) }
        AlertDialog({ editing = false }, containerColor = t.sheet, title = { T("Your note", style = Letters.head) }, text = { Field(text, { text = it }, "What to remember about this", lines = 5) }, confirmButton = { TextButton({ rus.study(id) { it.copy(note = text.trim()) }; editing = false }) { Text("Save") } }, dismissButton = { TextButton({ editing = false }) { Text("Cancel") } }) } }
}

@Composable
private fun Table(rows: List<List<String>>) {
    val t = LocalTones.current; val cols = rows.maxOf { it.size }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val min = if (cols <= 3) maxWidth / cols else maxOf(maxWidth / cols, 92.dp)
        Column(Modifier.clip(RoundedCornerShape(16.dp)).border(1.dp, t.line, RoundedCornerShape(16.dp)).horizontalScroll(rememberScrollState())) {
            rows.forEachIndexed { i, r -> Row(Modifier.background(if (i == 0) t.wash else if (i % 2 == 0) t.ground else t.sheet).height(IntrinsicSize.Min)) { repeat(cols) { c -> val s = r.getOrElse(c) { "" }
                T(s, Modifier.width(min).padding(horizontal = 12.dp, vertical = 9.dp), if (i == 0) Letters.small.copy(fontWeight = FontWeight.Bold) else if (s.none { it in 'a'..'z' || it in 'A'..'Z' }) Letters.word.copy(fontSize = Letters.text.fontSize) else Letters.small, if (i == 0) t.blue else t.ink) } } }
        }
    }
}

@Composable
fun PracticePage(id: String) {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current; val core = rus.core; val topic = Topic.by[id] ?: run { LaunchedEffect(Unit) { nav.back() }; return }
    val ms = msOf()
    var round by rememberSaveable { mutableIntStateOf(0) }; var at by rememberSaveable(round) { mutableIntStateOf(0) }; var picked by rememberSaveable(round, at) { mutableIntStateOf(-1) }; var right by rememberSaveable(round) { mutableIntStateOf(0) }
    val seed = rememberSaveable(round) { rus.nowMs() }
    val qs by produceState<List<Practice.Question>?>(null, round) { val all = rus.allStories(); val by = all.associateBy { it.id }
        // Dictionary words are looked up here, on the screen's thread, where the word list lives.
        val ex = withContext(Dispatchers.Default) { Practice.examples(topic, all) }; val words = ex.map { e -> Ru.tokenize(e.sentence.ru).associate { it.form to core.lemma(by[e.story], it.form) } }; val index = ex.withIndex().associate { it.value to words[it.index] }
        value = withContext(Dispatchers.IO) { Practice.questions(topic, ex, rus.forms::of, { e, f -> index.getValue(e)[f] ?: Ru.norm(f) }, 10, kotlin.random.Random(seed)) } }
    val on = if (t.dark) t.ground else Color.White
    Column(Modifier.fillMaxSize()) {
        TopLine(topic.title, nav::back)
        val q = qs
        if (q == null) Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = t.blue) }
        else if (at >= q.size) { val s = rus.studies.collectAsState().value[id] ?: Study(id)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) { Gap(10)
                Ring(if (q.isEmpty()) 0f else right / q.size.toFloat(), 150.dp, if (right * 10 >= q.size * 8) t.green else t.amber, 10.dp) { T("$right of ${q.size}", style = Letters.title) }
                T(if (q.isEmpty()) "No questions can be made from these examples yet." else if (right == q.size) "All right!" else if (right * 10 >= q.size * 8) "Very good" else "Look at the lesson once more", style = Letters.title, align = TextAlign.Center)
                if (s.row >= 10 && s.state != Study.State.DONE) Solid("Mark the topic as done", Modifier.fillMaxWidth(), color = t.green) { rus.study(id) { it.copy(state = Study.State.DONE, done = rus.today()) }; nav.back() }
                if (q.isNotEmpty()) Solid("Another round", Modifier.fillMaxWidth()) { round++ }; Quiet("Back to the lesson", Modifier.fillMaxWidth()) { nav.back() } } }
        else { val x = q[at]
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.spacedBy(14.dp)) {
                Line(at / q.size.toFloat())
                AnimatedContent(at, transitionSpec = { fadeIn(tween(ms(160))) togetherWith fadeOut(tween(ms(80))) }, label = "question") { n -> val y = q.getOrNull(n) ?: return@AnimatedContent; val open = n != at || picked >= 0; val ru = y.example.sentence.ru
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { T(y.ask, style = Letters.head)
                        Sheet { if (y.gap && !open) T(ru.replaceRange(y.example.at, "_____"), style = Letters.word.copy(fontSize = Letters.head.fontSize, lineHeight = Letters.title.lineHeight)) else Text(marked(ru, y.example.at), style = Letters.word.copy(fontSize = Letters.head.fontSize, lineHeight = Letters.title.lineHeight), color = t.ink)
                            if (y.example.sentence.en.isNotEmpty()) { Gap(8); T(y.example.sentence.en, color = t.soft) } } } }
                x.options.forEachIndexed { i, o -> val good = picked >= 0 && i == x.right; val bad = picked == i && i != x.right; val edge = if (good) t.green else if (bad) t.red else t.line
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (good) t.greenWash else if (bad) t.redWash else t.sheet).border(1.5.dp, edge, RoundedCornerShape(16.dp)).clickable(picked < 0) { picked = i; val ok = i == x.right; if (ok) right++; rus.practised(id, ok) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) { T(o, Modifier.weight(1f), if (x.gap) Letters.word else Letters.strong); if (good) Icon(Icons.Outlined.Check, "Right", tint = t.green); if (bad) Icon(Icons.Outlined.Close, "Wrong", tint = t.red) } }
                if (picked >= 0) T(x.example.note.phrases.joinToString(" · ") + ": " + x.example.note.text, color = t.soft); Gap(8)
            }
            if (picked >= 0) Solid(if (at + 1 < q.size) "Next" else "Finish", Modifier.fillMaxWidth().padding(16.dp).navigationBarsPadding()) { at++ }
        }
    }
}
