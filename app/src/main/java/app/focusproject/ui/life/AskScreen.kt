package app.focusproject.ui.life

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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.life.LifeAi
import app.focusproject.life.LifeIndex
import app.focusproject.life.LifeLogic
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.MarkdownView
import app.focusproject.ui.OutlinedTextField
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val questions = listOf("How was my last week?", "Where did my money go this month?", "When did I last meet someone, and what did we do?", "What did I write about when my mood was good?", "What sets off my slips?", "Which days did I sleep well, and what was different?", "What did I spend that I marked as waste?", "What should I plan for the next seven days?")

/** Search everything in Life as you type; ask in plain words for an answer with its sources. */
@Composable
fun AskScreen(vm: AppViewModel, nav: NavHostController, start: String = "") {
    val app = vm.app
    val items by app.life.items.collectAsState()
    val tx by app.life.tx.collectAsState()
    var q by rememberSaveable { mutableStateOf(start) }
    var notes by remember { mutableStateOf(app.prefs.lifeAskNotes) }
    val talk = remember { mutableStateListOf<Pair<String, LifeIndex.Answer?>>() }
    var hits by remember { mutableStateOf<List<LifeIndex.Hit>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    LaunchedEffect(q) { if (q.trim().length < 3) hits = emptyList() else { delay(350); hits = runCatching { app.lifeIndex.search(q, 12, perSource = 1) }.getOrDefault(emptyList()) } }
    fun ask(question: String) {
        if (busy || question.isBlank()) return
        val earlier = talk.mapNotNull { (a, b) -> b?.let { a to it.text } }
        talk += question.trim() to null; q = ""; busy = true
        val at = talk.size - 1
        app.appScope.launch(kotlinx.coroutines.Dispatchers.Main) {
            val a = runCatching { app.lifeIndex.ask(question.trim(), earlier, notes) }.getOrElse { LifeIndex.Answer(it.message ?: "No answer came back", emptyList(), null) }
            if (at < talk.size) talk[at] = question.trim() to a
            busy = false; runCatching { list.animateScrollToItem(at) }
        }
    }
    LifeScaffold("Ask your life", nav, actions = { if (talk.isNotEmpty()) TextButton(enabled = !busy, onClick = { talk.clear() }) { Text("New") } }) { pad ->
        Column(Modifier.padding(pad).imePadding()) {
            LazyColumn(Modifier.weight(1f), state = list) {
                itemsIndexed(talk) { _, (question, a) ->
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Text(question, Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.titleMedium)
                        LifeCard(null) {
                            if (a == null) Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Text("  Looking through your journal, money, people and plans") }
                            else {
                                MarkdownView(a.text)
                                val used = a.sources.withIndex().filter { (i, _) -> "[${i + 1}]" in a.text }.ifEmpty { a.sources.withIndex().take(4).toList() }
                                if (used.isNotEmpty()) { Gap(8); Text("From", style = MaterialTheme.typography.labelLarge); used.forEach { (i, h) -> HitRow(h, "${i + 1}") { open(vm, nav, items, tx, h) } } }
                            }
                        }
                    }
                }
                if (hits.isNotEmpty() && q.isNotBlank()) {
                    item { Text("Found", Modifier.padding(20.dp, 8.dp), style = MaterialTheme.typography.titleSmall) }
                    items(hits, key = { it.source }) { h -> Column(Modifier.padding(horizontal = 20.dp)) { HitRow(h, null) { open(vm, nav, items, tx, h) } } }
                } else if (talk.isEmpty()) item {
                    Hint("Ask about anything you have kept here: days, people, money, habits, plans. You can name a time, such as last week or in March." + if (LifeAi(app).ready) "" else " Search works now; for written answers, add your AI key in the assistant.")
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { questions.forEach { s -> SuggestionChip(onClick = { ask(s) }, label = { Text(s) }) } }
                }
            }
            Row(Modifier.padding(horizontal = 16.dp)) { FilterChip(notes, { notes = !notes; app.prefs.lifeAskNotes = notes }, label = { Text("Study notes too") }) }
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(16.dp, 4.dp, 16.dp, 12.dp), placeholder = { Text("Search or ask") }, maxLines = 4, trailingIcon = { IconButton(enabled = q.isNotBlank() && !busy, onClick = { ask(q) }) { Icon(Icons.AutoMirrored.Outlined.Send, "Ask") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { ask(q) }))
        }
    }
}

@Composable
private fun HitRow(h: LifeIndex.Hit, number: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp)) {
        number?.let { Text("$it  ", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
        Column {
            Text((if (h.kind == "tx") "Payment" else LifeKind.label(h.kind)) + (h.day?.let { "  ·  " + LifeLogic.dayLabel(it) } ?: ""), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(h.text.substringAfter("] ").replace('\n', ' '), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Goes to where the found thing lives. */
private fun open(vm: AppViewModel, nav: NavHostController, items: List<LifeItem>, tx: List<MoneyTx>, h: LifeIndex.Hit) {
    if (h.source.startsWith("tx:")) { val t = tx.firstOrNull { it.id == h.source.removePrefix("tx:") }; nav.navigate("life/day/${t?.day ?: h.day ?: LifeLogic.today()}"); return }
    val i = items.firstOrNull { it.id == h.source.removePrefix("item:").substringBefore('#') } ?: run { vm.toast("That is no longer here"); return }
    when (i.kind) {
        LifeKind.JOURNAL, LifeKind.PHOTO -> nav.navigate("life/entry/${i.day}")
        LifeKind.PERSON -> nav.navigate("life/person/${i.id}")
        LifeKind.TASK -> nav.toArea("life/calendar?tab=Tasks"); LifeKind.EVENT -> nav.navigate("life/day/${i.day}")
        LifeKind.TRACKER -> nav.navigate("life/tracker/${i.id}"); LifeKind.TRACK -> nav.navigate("life/tracker/${i.ref}")
        LifeKind.BADHABIT -> nav.navigate("life/war/${i.id}"); LifeKind.SLIP, LifeKind.WARLOG -> nav.navigate("life/war/${i.ref}")
        LifeKind.GOAL -> nav.toArea("life/habits?tab=Goals"); LifeKind.BILL -> nav.toArea("life/money?tab=Bills"); LifeKind.SUBSCRIPTION -> nav.toArea("life/money?tab=Subscriptions"); LifeKind.DEBT -> nav.toArea("life/money?tab=Debts")
        LifeKind.BOOK -> nav.toArea("life/journal?tab=Books"); LifeKind.QUOTE -> nav.toArea("life/journal?tab=Quotes"); LifeKind.LISTITEM -> nav.toArea("life/journal?tab=Lists"); LifeKind.DOC -> nav.navigate("life/vault")
        else -> nav.toArea("life/journal?tab=Collections")
    }
}
