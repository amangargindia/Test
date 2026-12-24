package app.focusproject.ui.life

import app.focusproject.life.LifeText
import kotlinx.coroutines.launch
import app.focusproject.ui.theme.marker
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.ai.Embeddings
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.quietly
import app.focusproject.life.LifeAi
import app.focusproject.life.LifeIndex
import app.focusproject.life.LifeLinks
import app.focusproject.life.LifeLogic
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.MarkdownView
import app.focusproject.ui.OutlinedTextField
import app.focusproject.ui.appear
import app.focusproject.ui.screens.NoteSearch
import kotlinx.coroutines.delay

private val bookQuestions = listOf("What is this notebook about, in short?", "What is still open or undecided?", "What did I decide, and why?", "What do these notes say that does not fit together?")
private val questions = listOf("How was my last week?", "Where did my money go this month?", "When did I last meet someone, and what did we do?", "What did I write about when my mood was good?", "What sets off my slips?", "Which days did I sleep well, and what was different?", "What did I spend that I marked as waste?", "What should I plan for the next seven days?")

/** Search everything in Life as you type; ask in plain words for an answer with its sources. With [bookId], only in that notebook. */
@Composable
fun AskScreen(vm: AppViewModel, nav: NavHostController, start: String = "", bookId: String = "") {
    val app = vm.app; val talk = app.lifeTalk; val said = talk.said
    val items by app.life.items.collectAsState()
    val tx by app.life.tx.collectAsState()
    var q by rememberSaveable { mutableStateOf(start) }
    val book = remember(items, bookId) { items.firstOrNull { it.id == bookId && it.kind == LifeKind.NOTEBOOK } }; val within = remember(items, book) { book?.let { b -> items.filter { it.kind == LifeKind.NOTE && it.ref == b.id }.mapTo(HashSet()) { it.id } } }
    LaunchedEffect(book?.id) { talk.about(book?.id) }
    var notes by remember { mutableStateOf(app.prefs.lifeAskNotes) }
    var hits by remember { mutableStateOf<List<LifeIndex.Hit>>(emptyList()) }; var looked by remember { mutableStateOf("") }
    var how by remember { mutableStateOf<Embeddings.State?>(null) }
    var pay by rememberOpenTx()
    val list = rememberLazyListState()
    // By words at once; by meaning a moment later, when the typing rests.
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(q) {
        slow = false
        if (q.trim().length < 3) { hits = emptyList(); looked = "" } else {
            // The first search after a big import reads everything once; say so rather than look stuck.
            val wait = launch { delay(700); slow = looked != q }
            delay(120); quietly("Search") { app.lifeIndex.search(q, 12, perSource = 1, meaning = false, within = within) }?.let { hits = it; looked = q }
            wait.cancel(); slow = false
            delay(400); quietly("Search") { app.lifeIndex.search(q, 12, perSource = 1, within = within) }?.let { hits = it; looked = q }
        }
    }
    LaunchedEffect(hits, said.size) { how = quietly("Search") { app.lifeIndex.vectors.state() } }
    LaunchedEffect(said.size, talk.busy) { if (said.isNotEmpty()) list.animateScrollToItem(said.size - 1) }
    fun ask(question: String) { if (talk.busy || question.isBlank()) return; talk.ask(question, notes, within); q = "" }
    fun open(h: LifeIndex.Hit) {
        if (h.source.startsWith("tx:")) { pay = tx.firstOrNull { it.id == h.source.removePrefix("tx:") } ?: run { vm.toast("That is no longer here"); null }; return }
        val i = items.firstOrNull { it.id == h.source.removePrefix("item:").substringBefore('#') } ?: run { vm.toast("That is no longer here"); return }
        nav.navigate(LifeLinks.home(i))
    }
    LifeScaffold(book?.let { "Ask ${LifeText.plain(it.title)}" } ?: "Ask your life", nav, actions = { if (said.isNotEmpty()) TextButton(enabled = !talk.busy, onClick = { talk.clear() }) { Text("New") } }) { pad ->
        Column(Modifier.padding(pad).imePadding()) {
            LazyColumn(Modifier.weight(1f), state = list) {
                itemsIndexed(said) { _, (question, a) ->
                    Column(Modifier.padding(vertical = 6.dp).appear()) {
                        Surface(Modifier.align(Alignment.End).padding(start = 56.dp, end = 16.dp, bottom = 4.dp), shape = RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp), color = MaterialTheme.colorScheme.primaryContainer) { Text(question, Modifier.padding(16.dp, 10.dp), color = MaterialTheme.colorScheme.onPrimaryContainer) }
                        LifeCard(null) {
                            if (a == null) Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Text(if (book == null) "  Looking through your journal, notes, money, people and plans" else "  Reading the notes in it") }
                            else {
                                MarkdownView(a.text)
                                val used = remember(a) { a.sources.withIndex().filter { (i, _) -> "[${i + 1}]" in a.text }.ifEmpty { a.sources.withIndex().take(4).toList() } }
                                if (used.isNotEmpty()) { Gap(8); Text("From", style = MaterialTheme.typography.labelLarge); used.forEach { (i, h) -> HitRow(h, "${i + 1}", "") { open(h) } } }
                            }
                        }
                    }
                }
                if (hits.isNotEmpty() && q.isNotBlank()) {
                    item { Text("Found", Modifier.padding(20.dp, 8.dp), style = MaterialTheme.typography.titleSmall) }
                    items(hits, key = { it.source }) { h -> Column(Modifier.animateItem().padding(horizontal = 20.dp)) { HitRow(h, null, looked) { open(h) } } }
                } else if (slow) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(20.dp, 24.dp)) }
                else if (q.trim().length >= 3 && looked == q) item { Hint(if (book != null) "No note in this notebook has these words. Send it as a question to have the AI read the notes that come closest." else "Nothing in Life has these words. Ask it as a question to have the AI look at the days and the totals too.") }
                else if (said.isEmpty()) item {
                    Hint(if (book != null) "Answers come only from the notes in this notebook, with the notes they are from." + if (LifeAi(app).ready) "" else " Search works now; for written answers, add your AI key in the assistant." else "Ask about anything you have kept here: days, people, notes, money, habits, plans. You can name a time, such as last week or in March." + if (LifeAi(app).ready) "" else " Search works now; for written answers, add your AI key in the assistant.")
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { (if (book == null) questions else bookQuestions).forEach { s -> Idea(s) { ask(s) } } }
                }
            }
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (book == null) FilterChip(notes, { notes = !notes; app.prefs.lifeAskNotes = notes }, label = { Text("Study notes too") })
                how?.let { Text(searchWay(it), Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End) }
            }
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(16.dp, 4.dp, 16.dp, 12.dp), placeholder = { Text("Search or ask") }, maxLines = 4, shape = RoundedCornerShape(24.dp), trailingIcon = { IconButton(enabled = q.isNotBlank() && !talk.busy, onClick = { ask(q) }) { Icon(Icons.AutoMirrored.Outlined.Send, "Ask") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { ask(q) }))
        }
    }
    pay?.let { t -> TxDialog(vm, t, items.filter { it.kind == LifeKind.WALLET }, items.filter { it.kind == LifeKind.CATEGORY }) { pay = null } }
}

/** How things are found right now, in one line. */
internal fun searchWay(s: Embeddings.State): String = when {
    s.passages == 0 -> ""
    !s.key -> "Finds by words. With an AI key it also finds by meaning."
    !s.model -> "Finds by words. This AI service has no embeddings."
    s.missing == 0 -> "Finds by meaning and by words"
    else -> "Finds by meaning, ${s.passages - s.missing} of ${s.passages} passages ready"
}

@Composable
private fun HitRow(h: LifeIndex.Hit, number: String?, query: String, onClick: () -> Unit) {
    val (icon, area) = kindLook(h.kind); val mark = MaterialTheme.colorScheme.marker
    // The passage starts with what it is and when, which stands above it already.
    val said = remember(h) { h.text.substringAfter(": ").replace('\n', ' ').trim().ifBlank { h.text } }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        AreaDot(icon, area.ink, 38)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(listOfNotNull(number?.let { "[$it]" }, if (h.kind == "tx") "Payment" else LifeKind.label(h.kind), h.day?.let { LifeLogic.dayLabel(it) }).joinToString("  "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(remember(said, query, mark) { NoteSearch.highlight(if (query.isBlank()) said else NoteSearch.snippet(said, query), query, mark) }, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
