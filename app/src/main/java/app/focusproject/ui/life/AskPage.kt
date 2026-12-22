package app.focusproject.ui.life

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.focusproject.data.LifeChunk
import app.focusproject.data.LifeKind
import app.focusproject.data.Tx
import app.focusproject.life.Capture
import app.focusproject.life.Draft
import app.focusproject.life.LifeAi
import app.focusproject.life.LifeIndex
import app.focusproject.life.LifeLogic
import app.focusproject.notes.DictationState
import app.focusproject.notes.MicButton
import app.focusproject.notes.insertPhrase
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.MarkdownView
import app.focusproject.ui.MentionBar
import app.focusproject.ui.OutlinedTextField
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private class Turn(val q: String) { var a by mutableStateOf<String?>(null); var hits by mutableStateOf<List<LifeIndex.Hit>>(emptyList()); var error by mutableStateOf<String?>(null) }

/** Search by meaning over all of Life, and with an AI key, answers from your own records with their sources. */
@Composable
fun AskPage(vm: AppViewModel, ln: LifeNav, start: String) {
    val index = remember { LifeIndex(vm.app) }; val ai = remember { LifeAi(vm.app) }; val scope = rememberCoroutineScope(); val w by vm.app.life.world.collectAsState()
    var q by rememberSaveable { mutableStateOf(start) }; val turns = remember { mutableStateListOf<Turn>() }; var busy by remember { mutableStateOf(false) }; var found by remember { mutableStateOf<List<LifeIndex.Hit>>(emptyList()) }; val list = rememberLazyListState()
    // What matches shows while typing; asking is only on request, because it costs a little.
    LaunchedEffect(q, w.loaded) { if (q.isBlank() || !w.loaded) found = emptyList() else { delay(350); found = runCatching { index.search(q, 12, w) }.getOrDefault(emptyList()) } }
    LaunchedEffect(w.loaded) { if (w.loaded) runCatching { index.update(w) } }
    fun ask(text: String) { val t = text.trim(); if (t.isEmpty() || busy) return; val turn = Turn(t); val before = turns.mapNotNull { x -> x.a?.let { x.q to it } }; turns += turn; q = ""; busy = true
        scope.launch { runCatching { index.ask(t, before) }.onSuccess { turn.a = it.text; turn.hits = it.sources }.onFailure { turn.error = it.message ?: "The AI did not answer" }; busy = false } }
    LaunchedEffect(turns.size, turns.lastOrNull()?.a) { if (turns.isNotEmpty()) list.animateScrollToItem(turns.lastIndex) }
    LifeTheme(Sec.TODAY) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) { Column(Modifier.fillMaxSize().imePadding()) {
        PageTop("Ask your life", ln, subtitle = if (ai.ready) "Answers come only from your own records" else "Search everything. With an AI key it also answers.")
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, contentPadding = PaddingValues(bottom = 16.dp)) {
            itemsIndexed(turns) { _, t -> Column {
                Row(Modifier.fillMaxWidth().padding(56.dp, 10.dp, 16.dp, 4.dp), horizontalArrangement = Arrangement.End) { Text(t.q, Modifier.clip(RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp)).background(MaterialTheme.colorScheme.primary).padding(16.dp, 11.dp), color = MaterialTheme.colorScheme.onPrimary) }
                LCard { when { t.error != null -> { Text(t.error!!, color = MaterialTheme.colorScheme.error); TextButton(onClick = { turns.remove(t); ask(t.q) }) { Text("Try again") } }
                    t.a == null -> Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Text("  Looking through your records", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    else -> { MarkdownView(t.a!!); val used = Regex("\\[(\\d{1,2})]").findAll(t.a!!).mapNotNull { it.groupValues[1].toIntOrNull() }.distinct().filter { it in 1..t.hits.size }.toList(); if (used.isNotEmpty()) { Spacer(Modifier.height(10.dp)); Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { used.forEach { n -> val c = t.hits[n - 1].chunk; Pill("$n  ${c.title.take(34)}", false, kindIcon(c.kind)) { openChunk(c, ln) } } } } } } }
            } }
            if (turns.isEmpty() && q.isBlank()) item { Column(Modifier.padding(top = 8.dp)) {
                EmptyState(Icons.Outlined.TravelExplore, "Everything you wrote down, findable", if (ai.ready) "Ask in your own words. Every answer names the entries it comes from." else "Type any words. Add an AI key in Settings to ask questions and get answers.")
                val who = w.people.firstOrNull()?.title; val ideas = listOfNotNull("What did I spend on food last month?", who?.let { "When did I last meet $it?" }, "What made my best days good?", "How much did I waste this month?", "What was I worried about last week?", w.items.firstOrNull { it.kind == LifeKind.BADHABIT }?.let { "What triggers ${it.title.lowercase()}?" })
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { ideas.forEach { i -> Pill(i, false, Icons.Outlined.AutoAwesome) { if (ai.ready) ask(i) else q = i } } }
            } }
            if (found.isNotEmpty()) item { LCard { CardHead("Found", Icons.Outlined.Search); found.forEach { h -> Line(h.chunk.title, snippet(h.chunk, q), kindIcon(h.chunk.kind), kindColor(h.chunk.kind)) { openChunk(h.chunk, ln) } } } }
            else if (q.isNotBlank()) item { Text("No entry has these words" + if (ai.ready) ". Press send to ask anyway." else ".", Modifier.fillMaxWidth().padding(24.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Row(Modifier.navigationBarsPadding().padding(12.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { OutlinedTextField(q, { q = it }, Modifier.weight(1f), shape = RoundedCornerShape(28.dp), maxLines = 4, placeholder = { Text("Ask or search") }, keyboardActions = KeyboardActions(onAny = { if (ai.ready) ask(q) })); if (ai.ready) { Spacer(Modifier.width(8.dp)); FilledIconButton(enabled = q.isNotBlank() && !busy, onClick = { ask(q) }, modifier = Modifier.size(52.dp)) { Icon(Icons.AutoMirrored.Outlined.Send, "Ask") } } }
    } } }
}

/** The day of a passage and the words around the first match. */
private fun snippet(c: LifeChunk, q: String): String {
    val body = (if ('\n' in c.text) c.text.substringAfter('\n') else c.text).replace(Regex("\\s+"), " ").trim(); val words = q.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 }
    val at = words.mapNotNull { w -> body.indexOf(w, ignoreCase = true).takeIf { it >= 0 } }.minOrNull() ?: 0; val from = if (at < 60) 0 else body.lastIndexOf(' ', at - 40).coerceAtLeast(0)
    return listOfNotNull(c.day?.let { LifeLogic.dayLabel(it) }, (if (from > 0) "..." else "") + body.drop(from).trim().take(170)).joinToString("  \u00b7  ")
}

/** Opens where a passage came from. */
fun openChunk(c: LifeChunk, ln: LifeNav) {
    val ref = c.ref
    when { c.kind == LifeKind.JOURNAL && ref != null && c.day != null -> ln.go("life/day/${c.day}?tab=entry&entry=$ref"); c.kind == LifeKind.PERSON && ref != null -> ln.person(ref); c.kind == "note" && ref != null -> ln.openMain("note/$ref"); c.kind == "money" && ref != null -> ln.tx(ref)
        c.kind == LifeKind.TRACKER && ref != null -> ln.go("life/tracker/$ref"); c.kind == LifeKind.BADHABIT && ref != null -> ln.go("life/war/$ref"); c.kind == "day" && c.day != null -> ln.day(c.day); ref != null -> ln.edit(ref); c.day != null -> ln.day(c.day) }
}

/** Say or type a whole day in one go; it is sorted into payments, events, tasks, logs and journal, shown before anything is saved. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CapturePage(vm: AppViewModel, ln: LifeNav, start: String) {
    val w by vm.app.life.world.collectAsState(); val ai = remember { LifeAi(vm.app) }; val scope = rememberCoroutineScope(); var text by remember { mutableStateOf(TextFieldValue(start, TextRange(start.length))) }; var drafts by remember { mutableStateOf<List<Draft>>(emptyList()) }; var by by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; val dictation = remember { DictationState() }; val now by rememberUpdatedState(text)
    // Without AI the reading is instant, so it shows while you type. The AI reading is asked for.
    LaunchedEffect(text.text, w.loaded) { delay(250); if (by != text.text) { drafts = if (text.text.isBlank() || !w.loaded) emptyList() else Capture.local(w, text.text); by = "" } }
    fun think() { val t = text.text; busy = true; scope.launch { runCatching { ai.capture(w, t) }.onSuccess { if (text.text == t) { drafts = it; by = t } }.onFailure { vm.toast(it.message ?: "The AI did not answer") }; busy = false } }
    LifeTheme(Sec.TODAY) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) { Column(Modifier.fillMaxSize().imePadding()) {
        PageTop("Say anything", ln, subtitle = "It is sorted for you. Check it, then save.")
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            item(key = "text") { LCard {
                BasicText(text, { text = it }); MentionBar(text.text, text.selection.end) { t, c -> text = TextFieldValue(t, TextRange(c)) }
                if (dictation.partial.isNotBlank()) Text(dictation.partial, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                Row(verticalAlignment = Alignment.CenterVertically) { MicButton(dictation, { vm.toast(it) }) { p -> val v = now; insertPhrase(v.text, v.selection.end, p).let { (t, c) -> text = TextFieldValue(t, TextRange(c)) } }; Text(if (dictation.listening) "Listening" else "Tap to talk", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant); if (ai.ready) FilledTonalButton(enabled = text.text.isNotBlank() && !busy && by != text.text, onClick = { think() }) { if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(18.dp)); Text(if (by == text.text && by.isNotBlank()) "  Sorted by AI" else "  Sort with AI") } }
            } }
            if (text.text.isBlank()) item(key = "ex") { Column(Modifier.padding(20.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Label("Try"); val p = w.people.firstOrNull()?.title ?: "Maya"; listOf("Spent 320 on lunch with @$p", "Dentist tomorrow at 5 pm", "Remind me to pay the rent on friday", "Add milk to groceries", "Journal: a slow, good morning").forEach { e -> Pill(e, false) { text = TextFieldValue((text.text + "\n" + e).trim(), TextRange((text.text + "\n" + e).trim().length)) } } } }
            itemsIndexed(drafts) { i, d -> val kind = d.item?.kind ?: "money"; val c = kindColor(kind)
                LCard(onClick = { drafts = drafts.toMutableList().also { it[i] = d.copy(on = !d.on) } }, color = if (d.on) c.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainer, padding = 14.dp) { Row(verticalAlignment = Alignment.CenterVertically) { IconBubble(if (d.tx != null) (if (d.tx.kind == Tx.INCOME) Icons.Outlined.South else categoryIcon(w.categories[d.tx.categoryId]?.title)) else kindIcon(kind), c, 44.dp, filled = d.on); Column(Modifier.weight(1f).padding(start = 14.dp)) { Text(d.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); if (d.detail.isNotBlank()) Text(d.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 5, overflow = TextOverflow.Ellipsis) }; Checkbox(d.on, { on -> drafts = drafts.toMutableList().also { it[i] = d.copy(on = on) } }) }
                    d.tx?.takeIf { d.on && it.kind == Tx.EXPENSE }?.let { t -> Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Avoidable", t.avoidable, Icons.Outlined.RemoveShoppingCart) { drafts = drafts.toMutableList().also { it[i] = d.copy(tx = t.copy(avoidable = !t.avoidable)) } }; Pill("Wastage", t.wastage, Icons.Outlined.DeleteSweep) { drafts = drafts.toMutableList().also { it[i] = d.copy(tx = t.copy(wastage = !t.wastage)) } }; w.wallets.takeIf { it.size > 1 }?.forEach { x -> Pill(x.title, x.id == t.walletId, walletIcon(x.title)) { drafts = drafts.toMutableList().also { it[i] = d.copy(tx = t.copy(walletId = x.id)) } } } } } } }
        }
        val n = drafts.count { it.on }
        Button(enabled = n > 0 && !busy, onClick = { vm.run { val k = Capture.save(vm.app, drafts); vm.toast("Saved $k thing${if (k == 1) "" else "s"}"); ln.back() } }, modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp, 10.dp).height(56.dp)) { Text(if (n == 0) "Nothing to save yet" else "Save $n thing${if (n == 1) "" else "s"}", style = MaterialTheme.typography.titleMedium) }
    } } }
}

@Composable
private fun BasicText(v: TextFieldValue, onChange: (TextFieldValue) -> Unit) {
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }; LaunchedEffect(Unit) { delay(300); runCatching { focus.requestFocus() } }
    val style = MaterialTheme.typography.titleLarge.copy(fontFamily = Serif, color = MaterialTheme.colorScheme.onSurface)
    androidx.compose.foundation.text.BasicTextField(v, onChange, Modifier.fillMaxWidth().heightIn(min = 110.dp).focusRequester(focus), textStyle = style, cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary), decorationBox = { inner -> Box { if (v.text.isEmpty()) Text("Spent 450 on dinner with @Maya, walked 40 minutes, and the interview is on friday at 11", style = style, color = MaterialTheme.colorScheme.outline); inner() } })
}
