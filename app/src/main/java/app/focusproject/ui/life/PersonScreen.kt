package app.focusproject.ui.life

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import app.focusproject.life.LifeLinks
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifePeople
import app.focusproject.life.LifeText
import app.focusproject.notes.Attachments
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.Gap
import app.focusproject.ui.MarkdownView
import app.focusproject.ui.OutlinedTextField
import app.focusproject.ui.Routes
import app.focusproject.ui.appear
import app.focusproject.ui.calendar.DayPicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val tint = Shelf.PEOPLE.tint
internal fun phoneOf(p: LifeItem): String = p.ref?.takeIf { r -> r.any { it.isDigit() } && r.none { it.isLetter() } }.orEmpty()

/** The people in the user's life. Those not heard from for longer than wished, and those with a birthday soon, come first. */
@Composable
internal fun PeoplePage(vm: AppViewModel, nav: NavHostController, startAdd: Boolean) {
    val items by vm.app.life.items.collectAsState(); val tx by vm.app.life.tx.collectAsState(); val people = remember(items) { LifePeople.people(items) }; val today = LifeLogic.today()
    var q by rememberSaveable { mutableStateOf("") }; var new by rememberSaveable { mutableStateOf(startAdd) }
    val seen by produceState<Map<String, LifePeople.Seen>?>(null, items, tx, today) { value = withContext(Dispatchers.Default) { LifePeople.seen(items, tx, today) } }
    val late = remember(people, seen, today) { seen?.let { s -> people.filter { p -> p.amount >= 1 && today - (s[p.id]?.last ?: LifeLogic.dayOf(p.createdAt)) >= p.amount }.sortedBy { s[it.id]?.last ?: 0 } }.orEmpty() }
    val birthdays = remember(people, today) { people.mapNotNull { p -> LifeLogic.nextBirthday(p)?.let { Triple(p, it.first.toEpochDay() - today, it.second) } }.filter { it.second <= 30 }.sortedBy { it.second } }
    LifeScaffold("People", nav, fab = { FloatingActionButton(onClick = { new = true }, containerColor = tint, contentColor = Color.White) { Icon(Icons.Outlined.PersonAdd, "Add a person") } }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            if (people.isEmpty()) item { Hint("Add the people in your life. Then write @ and a name anywhere, in the journal, an event, a payment, a note or a photo's caption, and it is on their page.") }
            if (people.size > 7) item(key = "find") { OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(16.dp, 4.dp), singleLine = true, placeholder = { Text("Find a person") }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, shape = CircleShape) }
            if (q.isBlank() && (late.isNotEmpty() || birthdays.isNotEmpty())) item(key = "soon") { LifeCard(null, Modifier.appear()) {
                birthdays.take(4).forEach { (p, n, age) -> Soon(p, if (n == 0L) "Birthday today" else if (n == 1L) "Birthday tomorrow" else "Birthday in $n days", age?.let { "turns $it" }.orEmpty(), Icons.Outlined.Cake, Shelf.PHOTOS.tint) { nav.navigate("life/person/${p.id}") } }
                late.take(4).forEach { p -> Soon(p, "Time to get in touch", seen?.get(p.id)?.last?.let { "last ${LifeLogic.dayWords(it)}" } ?: "nothing written yet", Icons.Outlined.WavingHand, tint) { nav.navigate("life/person/${p.id}") } }
            } }
            items(people.filter { q.isBlank() || it.title.contains(q, true) || it.tag.contains(q, true) || LifeText.plain(it.body).contains(q, true) }.sortedBy { it.title.lowercase() }, key = { it.id }) { p -> val n = seen?.get(p.id)?.entries ?: 0; val last = seen?.get(p.id)?.last
                Row(Modifier.fillMaxWidth().clickable { nav.navigate("life/person/${p.id}") }.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) { Avatar(p, 50)
                    Column(Modifier.weight(1f).padding(start = 16.dp)) { Text(p.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); listOfNotNull(p.tag.takeIf { it.isNotBlank() }, last?.let { "last ${LifeLogic.dayWords(it)}" }).joinToString("  ·  ").takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
                    if (n > 0) Text("$n", Modifier.background(LifeArea.JOURNAL.color.copy(alpha = 0.14f), CircleShape).padding(horizontal = 10.dp, vertical = 3.dp), style = MaterialTheme.typography.labelMedium) } }
            item { Gap(90) }
        }
    }
    if (new) PersonEditor(vm, LifeItem(kind = LifeKind.PERSON), items) { new = false }
}

@Composable
private fun Soon(p: LifeItem, what: String, sub: String, icon: ImageVector, color: Color, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
    Avatar(p, 38); Column(Modifier.weight(1f).padding(start = 12.dp)) { Text(p.title, style = MaterialTheme.typography.titleSmall); Text(listOf(what, sub).filter { it.isNotBlank() }.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }; Icon(icon, null, tint = color)
}

/** A person's page: everything anywhere in the app that names them with @, plus their photos, money and birthday. */
@Composable
fun PersonScreen(vm: AppViewModel, nav: NavHostController, id: String) {
    val life = vm.app.life; val context = LocalContext.current; val today = LifeLogic.today()
    val items by life.items.collectAsState(); val tx by life.tx.collectAsState()
    val p = items.firstOrNull { it.id == id }
    if (p == null) { LifeScaffold("Person", nav) { pad -> Box(Modifier.padding(pad)) { Hint("This person is not here. They may be in the recycle bin.") } }; return }
    val people = remember(items) { LifePeople.people(items) }; val byId = remember(items) { items.associateBy { it.id } }
    val page by produceState<LifePeople.Page?>(null, items, tx, id) { value = withContext(Dispatchers.Default) { LifePeople.page(p, items, tx, vm.repo.dao.notesNaming(), vm.repo.dao.tasksNaming()) } }
    var edit by rememberSaveable { mutableStateOf(false) }; var event by rememberOpen(); var photo by remember { mutableStateOf<String?>(null) }; var pay by rememberSaveable { mutableStateOf(false) }; var editTx by rememberOpenTx(); var delete by remember { mutableStateOf(false) }
    var summary by rememberSaveable(id) { mutableStateOf("") }; var allEntries by rememberSaveable { mutableStateOf(false) }; var allNotes by rememberSaveable { mutableStateOf(false) }; val job = rememberAiJob(vm)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris -> if (uris.isNotEmpty()) vm.run { addTaken(vm, context, uris, "@${p.title}") } }
    val wallets = items.filter { it.kind == LifeKind.WALLET }; val walletById = wallets.associateBy { it.id }; val toPerson: (LifeItem) -> Unit = { if (it.id != id) nav.navigate("life/person/${it.id}") }

    LifeScaffold("", nav, actions = { IconButton(onClick = { edit = true }) { Icon(Icons.Outlined.Edit, "Edit person") }; IconButton(onClick = { delete = true }) { Icon(Icons.Outlined.Delete, "Delete person") } }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            item(key = "head") { Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar(p, 108); Text(p.title, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center); if (p.tag.isNotBlank()) Text(p.tag, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    phoneOf(p).takeIf { it.isNotBlank() }?.let { n -> Do("Call", Icons.Outlined.Call, Color(0xFF00897B)) { runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", n, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { vm.toast("No phone app answered") } } }
                    Do("Write", LifeArea.JOURNAL.icon, LifeArea.JOURNAL.color) { vm.run { life.editEntry(today) { it.copy(body = (it.body.trimEnd() + "\n\n@${p.title} ").trimStart()) }; nav.navigate("life/entry/$today") } }
                    Do("Plan", Icons.Outlined.Event, LifeArea.CALENDAR.color) { event = LifeItem(kind = LifeKind.EVENT, day = today, title = "@${p.title} ", tag = "0") }
                    Do("Payment", LifeArea.MONEY.icon, LifeArea.MONEY.color) { pay = true }
                    Do("Photos", Icons.Outlined.AddPhotoAlternate, Shelf.PHOTOS.tint) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
                }
                val next = LifeLogic.nextBirthday(p); val last = page?.lastDay()
                if (next != null || last != null) Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    next?.let { (d, age) -> val left = d.toEpochDay() - today; Fact(Icons.Outlined.Cake, Shelf.PHOTOS.tint, if (left == 0L) "Birthday today" else "In $left day${if (left == 1L) "" else "s"}", LifeLogic.dayLabel(d.toEpochDay()) + (age?.let { ", turns $it" } ?: ""), Modifier.weight(1f)) }
                    last?.let { l -> val late = p.amount >= 1 && today - l >= p.amount; Fact(Icons.Outlined.WavingHand, tint, if (late) "Get in touch" else "Last time", LifeLogic.dayLabel(l), Modifier.weight(1f)) }
                }
            } }
            if (p.body.isNotBlank()) item(key = "about") { LifeCard("About", onClick = { edit = true }) { MentionText(p.body, people, style = MaterialTheme.typography.bodyLarge, onPerson = toPerson) } }
            val g = page ?: return@LazyColumn
            item(key = "ai") {
                LifeCard("Catch up", icon = Icons.Outlined.AutoAwesome, tint = LifeArea.JOURNAL.color, action = { if (job.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else TextButton(onClick = { job.start { ai -> summary = ai.person(p, g) } }) { Text(if (summary.isBlank()) "Write with AI" else "Again") } }) {
                    if (summary.isBlank()) Text("How things are with them, what to ask about, and gift ideas, from your own notes.", color = MaterialTheme.colorScheme.onSurfaceVariant) else MarkdownView(summary)
                }
            }
            item(key = "notes") { LifeCard("Notes", icon = LifeArea.NOTES.icon, tint = LifeArea.NOTES.color, action = { TextButton(onClick = { nav.newNote(title = "", text = "@${p.title} ") }) { Text("New") } }) {
                if (g.written.isEmpty()) Text("Notes that name them with @ show here.", color = MaterialTheme.colorScheme.onSurfaceVariant) else NoteLines(if (allNotes) g.written else g.written.take(5), items) { nav.navigate("life/note/${it.id}") }
                if (g.written.size > 5) TextButton(onClick = { allNotes = !allNotes }) { Text(if (allNotes) "Show fewer" else "Show all ${g.written.size}") }
            } }
            if (g.photos.isNotEmpty()) item(key = "photos") { LifeCard("Photos", icon = Icons.Outlined.PhotoLibrary, tint = Shelf.PHOTOS.tint) { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { g.photos.take(30).forEach { x -> Thumb(x.url, LifeText.plain(x.title), Modifier.size(140.dp)) { photo = x.id } } } } }
            val open = g.debts.filter { !it.flag }
            if (g.payments.isNotEmpty() || g.debts.isNotEmpty()) item(key = "money") {
                MoneyCard("Money", more = if (open.isNotEmpty()) "Debts" else "All payments", onMore = { nav.toArea("life/money?tab=${if (open.isNotEmpty()) "Debts" else "Transactions"}") }) {
                    Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Stat(cash(g.payments.filter { it.kind == Tx.EXPENSE }.sumOf { it.amount }), "spent with them"); Stat(cash(g.payments.filter { it.kind == Tx.INCOME }.sumOf { it.amount }), "received", color = moneyIn)
                        val net = open.sumOf { (if (it.tag == "OWED") 1 else -1) * LifeLogic.debtOpen(it, tx) }
                        if (net != 0.0) Stat(cash(kotlin.math.abs(net)), if (net > 0) "they owe you" else "you owe them")
                    }
                    g.payments.take(8).forEachIndexed { i, t -> if (i > 0) CardLine(); TxRow(t, byId, walletById, day = true) { editTx = t } }
                }
            }
            if (g.plans.isNotEmpty()) item(key = "plans") {
                LifeCard("Plans together", icon = Icons.Outlined.Event, tint = LifeArea.CALENDAR.color) { g.plans.take(20).forEach { t -> Row(Modifier.fillMaxWidth().clickable { event = t }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { MentionText(t.title, people, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 2, onPerson = toPerson); Text(LifeLogic.dayLabel(t.day), Modifier.padding(start = 10.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) } } }
            }
            if (g.entries.isNotEmpty()) item(key = "journal") {
                LifeCard("Journal", icon = LifeArea.JOURNAL.icon, tint = LifeArea.JOURNAL.color) {
                    (if (allEntries) g.entries else g.entries.take(6)).forEach { e -> Column(Modifier.fillMaxWidth().clickable { nav.navigate("life/entry/${e.day}") }.padding(vertical = 8.dp)) {
                        Text(LifeLogic.dayLabel(e.day), style = MaterialTheme.typography.labelLarge, color = LifeArea.JOURNAL.ink)
                        MentionText(around(LifeText.plain(e.body), p, people), people, maxLines = 4, onPerson = toPerson)
                    } }
                    if (g.entries.size > 6) TextButton(onClick = { allEntries = !allEntries }) { Text(if (allEntries) "Show fewer" else "Show all ${g.entries.size}") }
                }
            }
            if (g.notes.isNotEmpty() || g.studyTasks.isNotEmpty()) item(key = "study") {
                LifeCard("In your study notes and tasks", icon = Icons.Outlined.StickyNote2, tint = LifeArea.CALENDAR.color) {
                    g.notes.take(10).forEach { n -> Text(n.title.ifBlank { "Untitled note" }, Modifier.fillMaxWidth().clickable { vm.openInApp(Routes.note(n.id)) }.padding(vertical = 7.dp)) }
                    g.studyTasks.take(10).forEach { t -> Text("Task: ${t.title}", Modifier.fillMaxWidth().clickable { vm.openInApp(Routes.task(t.id)) }.padding(vertical = 7.dp)) }
                }
            }
            if (g.other.isNotEmpty()) item(key = "other") { LifeCard("Elsewhere") { g.other.take(20).forEach { o -> val to = LifeLinks.route(when (o.kind) { LifeKind.BOOK, LifeKind.FIND, LifeKind.QUOTE -> "book"; LifeKind.GOAL -> "goal"; LifeKind.TRACKER -> "tracker"; else -> "" }, o.id)
                Column(Modifier.fillMaxWidth().then(if (to != null) Modifier.clickable { nav.navigate(to) } else Modifier).padding(vertical = 6.dp)) { Text(LifeKind.label(o.kind), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(LifeText.plain(o.title.ifBlank { o.body }), maxLines = 2, overflow = TextOverflow.Ellipsis) } } } }
            if (g.entries.isEmpty() && g.written.isEmpty() && g.photos.isEmpty() && g.plans.isEmpty() && g.payments.isEmpty() && g.debts.isEmpty()) item(key = "hint") { Hint("Nothing about ${p.title} yet. Write @${p.title} in the journal, an event, a payment, a note or a photo's caption, and it shows here.") }
            item(key = "end") { Gap(40) }
        }
    }
    if (edit) PersonEditor(vm, p, items) { edit = false }
    event?.let { PlanDialog(vm, it, items) { event = null } }
    photo?.let { x -> val all = page?.photos.orEmpty(); PhotoPages(vm, all.map { byId[it.id] ?: it }, all.indexOfFirst { it.id == x }.coerceAtLeast(0), { photo = null }) }
    if (pay || editTx != null) TxDialog(vm, editTx, wallets, items.filter { it.kind == LifeKind.CATEGORY }, person = p.title) { pay = false; editTx = null }
    if (delete) ConfirmDelete(p.title, "What you wrote about them stays.", onDismiss = { delete = false }) { vm.run { life.delete(p.id) }; nav.popBackStack() }
}

@Composable
private fun Do(label: String, icon: ImageVector, color: Color, onClick: () -> Unit) = Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) { AreaDot(icon, color, 50); Text(label, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1) }

@Composable
private fun Fact(icon: ImageVector, color: Color, value: String, sub: String, modifier: Modifier) = Row(modifier.background(color.copy(alpha = 0.11f), RoundedCornerShape(18.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) { Icon(icon, null, tint = color); Column(Modifier.padding(start = 10.dp)) { Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 1); Text(sub, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) } }

/** Who someone is: their picture, birthday, number, how often to be in touch, and what to remember about them. */
@Composable
internal fun PersonEditor(vm: AppViewModel, p: LifeItem, items: List<LifeItem>, onDone: () -> Unit) {
    val context = LocalContext.current; val people = remember(items) { LifePeople.people(items) }; val born = remember { LifeLogic.birthday(p) }
    var name by rememberSaveable { mutableStateOf(p.title) }; var who by rememberSaveable { mutableStateOf(p.tag) }; var face by rememberSaveable { mutableStateOf(p.url) }; var phone by rememberSaveable { mutableStateOf(phoneOf(p)) }; var every by rememberSaveable { mutableIntStateOf(p.amount.toInt()) }; var body by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(p.body)) }
    var birthday by rememberSaveable { mutableStateOf(born?.let { (m, d, y) -> runCatching { java.time.LocalDate.of(y ?: 2000, m, d) }.getOrNull() }) }; var noYear by rememberSaveable { mutableStateOf(born != null && born.third == null) }; var pick by rememberSaveable { mutableStateOf("") }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) vm.run { face = Attachments.importImage(context, u) } }
    val touch = listOf(0 to "Do not remind me", 7 to "Every week", 14 to "Every two weeks", 30 to "Every month", 90 to "Every three months")
    val used = people.any { it.id != p.id && it.title.trim().equals(name.trim(), true) }
    Editor(if (items.any { it.id == p.id }) "Edit person" else "New person", onDone, {
        vm.run { vm.app.life.put(p.copy(title = name.trim(), tag = who.trim(), url = face, ref = phone.trim().ifEmpty { null }, amount = every.toDouble(), body = body.text.trim(), extra = birthday?.let { if (noYear) "--%02d-%02d".format(it.monthValue, it.dayOfMonth) else it.toString() }.orEmpty())) }; onDone()
    }, name.isNotBlank() && !used, state = listOf(name, who, face, phone, every, body.text, birthday, noYear), tint = tint) {
        Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.clip(CircleShape).clickable { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Avatar(p.copy(title = name.ifBlank { "?" }, url = face), 112) }
            Row { TextButton(onClick = { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(if (face.isBlank()) "Add a photo" else "Change photo") }; if (face.isNotBlank()) TextButton(onClick = { face = "" }) { Text("No photo") } }
        }
        Naming(name, { name = it }, "Name", Modifier.padding(horizontal = 4.dp))
        if (used) Text("Someone with this name is here already. Add a surname to tell them apart.", Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        EditRow(Icons.Outlined.People, "Who they are", value = who.ifBlank { "add" }, onClick = { pick = "who" }); EditLine()
        EditRow(Icons.Outlined.Cake, "Birthday", value = birthday?.let { it.format(java.time.format.DateTimeFormatter.ofPattern(if (noYear) "d MMMM" else "d MMMM yyyy")) } ?: "add", onClick = { pick = "birthday" })
        if (birthday != null) EditRow(null, "I do not know the year", onClick = { noYear = !noYear }) { Switch(noYear, { noYear = it }) }
        EditLine(); Writing(phone, { v -> phone = v.filter { it.isDigit() || it in "+ -()#*" } }, "Phone number", singleLine = true, voice = false, keyboard = KeyboardOptions(keyboardType = KeyboardType.Phone), icon = Icons.Outlined.Call); EditLine()
        EditRow(Icons.Outlined.WavingHand, "Keep in touch", value = touch.firstOrNull { it.first == every }?.second ?: "every $every days", onClick = { pick = "touch" }); EditLine()
        Noting(body, { body = it }, "How you know them, what they like, gift ideas, anything to remember", people, items, Modifier.padding(horizontal = 4.dp), minLines = 5)
    }
    when (pick) {
        "who" -> NameSheet("Who they are to you", "Friend, sister, colleague", (people.map { it.tag.trim() } + listOf("Friend", "Family", "Partner", "Colleague", "Classmate", "Teacher")).filter { it.isNotBlank() }.distinctBy { it.lowercase() }, who, { pick = "" }) { who = it }
        "touch" -> ChoiceSheet("Remind me when it has been too long", touch.map { Choice("${it.first}", it.second) }, "$every", { pick = "" }) { every = it.toInt() }
        "birthday" -> DayPicker((birthday ?: java.time.LocalDate.of(2000, 1, 1)).toEpochDay(), { pick = "" }, clear = { birthday = null }, title = "Birthday", latest = LifeLogic.today()) { birthday = LifeLogic.date(it) }
    }
}

/** The part of an entry that is about the person: from the paragraph that names them. */
private fun around(body: String, p: LifeItem, people: List<LifeItem>): String {
    val parts = body.split(Regex("\\n+")).filter { it.isNotBlank() && !it.startsWith("#") }
    val names = LifePeople.names(people)
    return parts.filter { p.id in names.inText(it) || it.contains(p.title, true) }.ifEmpty { parts }.joinToString("\n")
}
