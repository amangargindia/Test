package app.focusproject.ui.life

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.Tx
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifePeople
import app.focusproject.notes.Attachments
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.MarkdownView
import app.focusproject.ui.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A person's page: everything anywhere in the app that names them with @, plus their photos, money and birthday. */
@Composable
fun PersonScreen(vm: AppViewModel, nav: NavHostController, id: String) {
    val life = vm.app.life
    val items by life.items.collectAsState()
    val tx by life.tx.collectAsState()
    val p = items.firstOrNull { it.id == id }
    if (p == null) { LifeScaffold("Person", nav) { Hint("This person is not here. They may be in the recycle bin.") }; return }
    val people = remember(items) { LifePeople.people(items) }
    val page by produceState<LifePeople.Page?>(null, items, tx, id) { value = withContext(Dispatchers.Default) { LifePeople.page(p, items, tx, vm.repo.dao.allNotes(), vm.repo.dao.allTasks()) } }
    var edit by remember { mutableStateOf(false) }
    var event by remember { mutableStateOf<LifeItem?>(null) }
    var photo by remember { mutableStateOf<LifeItem?>(null) }
    var pay by remember { mutableStateOf(false) }
    var summary by rememberSaveable(id) { mutableStateOf("") }
    var allEntries by rememberSaveable { mutableStateOf(false) }
    val job = rememberAiJob(vm)
    val context = LocalContext.current
    val today = LifeLogic.today()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris -> if (uris.isNotEmpty()) vm.run { uris.forEach { life.put(LifeItem(kind = LifeKind.PHOTO, url = Attachments.importImage(context, it), title = "@${p.title}", day = today)) } } }
    val wallets = items.filter { it.kind == LifeKind.WALLET }; val cats = items.filter { it.kind == LifeKind.CATEGORY }; val catMap = cats.associateBy { it.id }

    LifeScaffold(p.title, nav, actions = { IconButton(onClick = { edit = true }) { Icon(Icons.Outlined.Edit, "Edit person") } }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            item {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(p, 84)
                    Column(Modifier.padding(start = 16.dp)) {
                        if (p.tag.isNotBlank()) Text(p.tag, style = MaterialTheme.typography.titleMedium)
                        LifeLogic.nextBirthday(p)?.let { (d, age) -> val left = d.toEpochDay() - today; Text("Birthday " + (if (left == 0L) "today" else "${LifeLogic.dayLabel(d.toEpochDay())}, in $left days") + (age?.let { ", turns $it" } ?: "")) }
                        page?.lastDay()?.let { l -> Text("Last time: ${LifeLogic.dayLabel(l)}" + (if (p.amount >= 1 && today - l >= p.amount) ". Time to get in touch." else ""), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(onClick = { vm.run { life.editEntry(today) { it.copy(body = (it.body.trimEnd() + "\n\n@${p.title} ").trimStart()) }; nav.navigate("life/entry/$today") } }, label = { Text("Write about them") }, leadingIcon = { Icon(LifeArea.JOURNAL.icon, null) })
                    AssistChip(onClick = { event = LifeItem(kind = LifeKind.EVENT, day = today, title = "@${p.title} ", tag = "0") }, label = { Text("Plan something") }, leadingIcon = { Icon(Icons.Outlined.Event, null) })
                    AssistChip(onClick = { pay = true }, label = { Text("Payment") }, leadingIcon = { Icon(LifeArea.MONEY.icon, null) })
                    AssistChip(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, label = { Text("Photos") }, leadingIcon = { Icon(Icons.Outlined.AddPhotoAlternate, null) })
                }
            }
            if (p.body.isNotBlank()) item { LifeCard("Notes", onClick = { edit = true }) { MentionText(p.body, people, onPerson = { if (it.id != id) nav.navigate("life/person/${it.id}") }) } }
            val g = page ?: return@LazyColumn
            item {
                LifeCard("Catch up", icon = Icons.Outlined.AutoAwesome, tint = LifeArea.JOURNAL.color, action = { if (job.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else TextButton(onClick = { job.start { ai -> summary = ai.person(p, g) } }) { Text(if (summary.isBlank()) "Write with AI" else "Again") } }) {
                    if (summary.isBlank()) Text("How things are with them, what to ask about, and gift ideas, from your own notes.", color = MaterialTheme.colorScheme.onSurfaceVariant) else MarkdownView(summary)
                }
            }
            if (g.photos.isNotEmpty()) item { LifeCard("Photos", icon = Icons.Outlined.PhotoLibrary, tint = LifeArea.JOURNAL.color) { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { g.photos.forEach { x -> Thumb(x.url, x.title, Modifier.size(130.dp)) { photo = x } } } } }
            if (g.plans.isNotEmpty()) item {
                LifeCard("Plans", icon = Icons.Outlined.Event, tint = LifeArea.CALENDAR.color) { g.plans.take(20).forEach { t -> Row(Modifier.fillMaxWidth().clickable { event = t }.padding(vertical = 5.dp)) { Text(t.title, Modifier.weight(1f)); Text(LifeLogic.dayLabel(t.day), color = MaterialTheme.colorScheme.onSurfaceVariant) } } }
            }
            val open = g.debts.filter { !it.flag }
            if (g.payments.isNotEmpty() || g.debts.isNotEmpty()) item {
                LifeCard("Money", icon = LifeArea.MONEY.icon, tint = LifeArea.MONEY.color, onClick = { nav.toArea("life/money?tab=${if (open.isNotEmpty()) "Debts" else "Transactions"}") }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Stat(LifeLogic.money(g.payments.filter { it.kind == Tx.EXPENSE }.sumOf { it.amount }), "spent with them"); Stat(LifeLogic.money(g.payments.filter { it.kind == Tx.INCOME }.sumOf { it.amount }), "received")
                        val net = open.sumOf { (if (it.tag == "OWED") 1 else -1) * LifeLogic.debtOpen(it, tx) }
                        if (net != 0.0) Stat(LifeLogic.money(kotlin.math.abs(net)), if (net > 0) "they owe you" else "you owe them")
                    }
                    g.payments.take(8).forEach { t -> Row(Modifier.fillMaxWidth().padding(top = 6.dp)) { Text(listOf(LifeLogic.dayLabel(t.day), t.note.ifBlank { LifeLogic.categoryPath(catMap, t.categoryId) }).filter { it.isNotBlank() }.joinToString("  ·  "), Modifier.weight(1f), maxLines = 1); Text((if (t.kind == Tx.EXPENSE) "-" else "+") + LifeLogic.money(t.amount)) } }
                }
            }
            if (g.entries.isNotEmpty()) item {
                LifeCard("Journal", icon = LifeArea.JOURNAL.icon, tint = LifeArea.JOURNAL.color) {
                    (if (allEntries) g.entries else g.entries.take(6)).forEach { e -> Column(Modifier.fillMaxWidth().clickable { nav.navigate("life/entry/${e.day}") }.padding(vertical = 6.dp)) {
                        Text(LifeLogic.dayLabel(e.day), style = MaterialTheme.typography.labelLarge, color = LifeArea.JOURNAL.color)
                        MentionText(around(e.body, p, people), people, maxLines = 4, onPerson = { if (it.id != id) nav.navigate("life/person/${it.id}") })
                    } }
                    if (g.entries.size > 6) TextButton(onClick = { allEntries = !allEntries }) { Text(if (allEntries) "Show fewer" else "Show all ${g.entries.size}") }
                }
            }
            if (g.notes.isNotEmpty() || g.studyTasks.isNotEmpty()) item {
                LifeCard("In your study notes and tasks", icon = Icons.Outlined.StickyNote2, tint = LifeArea.CALENDAR.color) {
                    g.notes.take(10).forEach { n -> Text(n.title.ifBlank { "Untitled note" }, Modifier.fillMaxWidth().clickable { vm.openInApp(Routes.note(n.id)) }.padding(vertical = 5.dp)) }
                    g.studyTasks.take(10).forEach { t -> Text("Task: ${t.title}", Modifier.fillMaxWidth().clickable { vm.openInApp(Routes.task(t.id)) }.padding(vertical = 5.dp)) }
                }
            }
            if (g.other.isNotEmpty()) item { LifeCard("Elsewhere in Life") { g.other.take(20).forEach { o -> Text("${LifeKind.label(o.kind)}: " + o.title.ifBlank { o.body.take(100) }, Modifier.padding(vertical = 3.dp)) } } }
            if (g.entries.isEmpty() && g.photos.isEmpty() && g.plans.isEmpty() && g.payments.isEmpty() && g.debts.isEmpty()) item { Hint("Nothing about ${p.title} yet. Write @${p.title} in the journal, an event, a payment, a note or a photo's caption, and it shows here.") }
            item { Gap(40) }
        }
    }
    if (edit) JournalDialog(vm, p, items) { edit = false; }
    event?.let { TaskDialog(vm, it, items) { event = null } }
    photo?.let { PhotoDialog(vm, it) { photo = null } }
    if (pay) TxDialog(vm, null, wallets, cats, person = p.title) { pay = false }
}

/** The part of an entry that is about the person: from the paragraph that names them. */
private fun around(body: String, p: LifeItem, people: List<LifeItem>): String {
    val parts = body.split(Regex("\\n+")).filter { it.isNotBlank() && !it.startsWith("#") }
    return parts.filter { LifePeople.isAbout(it, p, people) || it.contains(p.title, true) }.ifEmpty { parts }.joinToString("\n")
}
