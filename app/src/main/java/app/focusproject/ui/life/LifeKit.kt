package app.focusproject.ui.life

import androidx.compose.material.icons.outlined.Notes
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Summarize
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.CalendarViewDay
import androidx.compose.material.icons.outlined.CalendarViewWeek
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import app.focusproject.life.LifeText
import app.focusproject.ui.calendar.DayPicker
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import app.focusproject.calendar.CalendarSync
import app.focusproject.life.LifeAi
import app.focusproject.life.LifePeople
import app.focusproject.notes.Attachments
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.life.LifeLogic
import app.focusproject.ui.OutlinedTextField
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/*
 * Small building blocks for the Life screens. Every text box here is the app's own OutlinedTextField from
 * ui/VoiceFields.kt, so every one has a microphone. Number boxes are plain-text boxes read with LifeLogic.parseAmount,
 * so an amount can be dictated too.
 */

/** Closes the Life layer, showing the screen underneath as it was left. */
val LocalCloseLife = staticCompositionLocalOf<() -> Unit> { {} }

/** Each part of Life has its own colour, the same on the home page, in the bar, on the ball and in the report. */
enum class LifeArea(val route: String, val label: String, val icon: ImageVector, val color: Color) {
    HOME("life", "Today", Icons.Outlined.WbSunny, Color(0xFFF4A100)),
    JOURNAL("life/journal", "Journal", Icons.Outlined.AutoStories, Color(0xFF7E57C2)),
    NOTES("life/notes", "Notes", Icons.Outlined.StickyNote2, Color(0xFFC2185B)),
    MONEY("life/money", "Money", Icons.Outlined.AccountBalanceWallet, Color(0xFF0B8043)),
    HABITS("life/habits", "Habits", Icons.Outlined.LocalFireDepartment, Color(0xFFE8590C)),
    CALENDAR("life/calendar", "Calendar", Icons.Outlined.CalendarMonth, Color(0xFF1E88E5)),
    VAULT("life/vault", "Vault", Icons.Outlined.Lock, Color(0xFF546E7A)),
}

/** The picture of a kind of thing, and the part of Life it belongs to. */
fun kindLook(kind: String): Pair<ImageVector, LifeArea> = when (kind) {
    LifeKind.JOURNAL -> LifeArea.JOURNAL.icon to LifeArea.JOURNAL; LifeKind.PERSON -> Icons.Outlined.Person to LifeArea.JOURNAL; LifeKind.PHOTO -> Icons.Outlined.Photo to LifeArea.JOURNAL
    LifeKind.NOTE -> LifeArea.NOTES.icon to LifeArea.NOTES; LifeKind.NOTEBOOK -> Icons.Outlined.Book to LifeArea.NOTES
    LifeKind.BOOK -> Icons.Outlined.MenuBook to LifeArea.JOURNAL; LifeKind.QUOTE -> Icons.Outlined.FormatQuote to LifeArea.JOURNAL; LifeKind.LISTITEM, LifeKind.LISTNAME -> Icons.Outlined.Checklist to LifeArea.JOURNAL; LifeKind.FIND -> Icons.Outlined.Bookmark to LifeArea.JOURNAL
    LifeKind.TASK -> Icons.Outlined.TaskAlt to LifeArea.CALENDAR; LifeKind.EVENT -> Icons.Outlined.Event to LifeArea.CALENDAR
    LifeKind.TRACKER, LifeKind.TRACK -> Icons.Outlined.Insights to LifeArea.HABITS; LifeKind.BADHABIT, LifeKind.SLIP, LifeKind.WARLOG -> Icons.Outlined.Shield to LifeArea.HABITS; LifeKind.GOAL -> Icons.Outlined.Flag to LifeArea.HABITS
    LifeKind.BILL -> Icons.Outlined.Receipt to LifeArea.MONEY; LifeKind.SUBSCRIPTION -> Icons.Outlined.Autorenew to LifeArea.MONEY; LifeKind.DEBT -> Icons.Outlined.Handshake to LifeArea.MONEY; "tx" -> Icons.Outlined.Payments to LifeArea.MONEY
    LifeKind.WALLET, LifeKind.CATEGORY, LifeKind.BUDGET -> LifeArea.MONEY.icon to LifeArea.MONEY; LifeKind.DOC, LifeKind.PASSWORD -> LifeArea.VAULT.icon to LifeArea.VAULT
    LifeKind.REVIEW -> Icons.Outlined.Summarize to LifeArea.HOME; else -> Icons.Outlined.Bookmark to LifeArea.JOURNAL
}

/** This colour, moved towards black or white just far enough to be read as words on [ground], or seen as a picture there with [least] at 3. */
fun Color.readableOn(ground: Color, least: Float = 4.6f): Color {
    val a = ground.luminance(); val to = if (a > 0.4f) Color.Black else Color.White; var c = this; var n = 0
    while (n < 12 && c.luminance().let { l -> (maxOf(l, a) + 0.05f) / (minOf(l, a) + 0.05f) } < least) { n++; c = lerp(this, to, n * 0.07f) }
    return c
}

/** The colour of a part of Life for words. */
val LifeArea.ink: Color @Composable get() = MaterialTheme.colorScheme.surface.let { g -> remember(this, g) { color.readableOn(g) } }

/**
 * A page, its editors and its sheets in the colour of its part of Life: buttons, links, switches and whatever is chosen.
 * One accent to a page, so that a colour that is not the accent means something.
 */
@Composable
fun Tinted(tint: Color, content: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme
    val scheme = remember(tint, c) {
        val light = c.surface.luminance() > 0.5f; val ink = tint.readableOn(c.surfaceContainer); val soft = tint.copy(alpha = if (light) 0.16f else 0.32f).compositeOver(c.surfaceContainerLow)
        c.copy(primary = ink, onPrimary = if (ink.luminance() > 0.3f) Color(0xFF16161A) else Color.White, primaryContainer = soft, onPrimaryContainer = c.onSurface, secondaryContainer = soft, onSecondaryContainer = c.onSurface, secondary = ink, surfaceTint = ink, inversePrimary = tint)
    }
    MaterialTheme(scheme, MaterialTheme.shapes, MaterialTheme.typography, content)
}

/** A page inside a part of Life, for the round ball. */
data class MiniPage(val label: String, val route: String, val icon: ImageVector)

val LifeArea.minis: List<MiniPage> get() = when (this) {
    LifeArea.HOME -> listOf(MiniPage("Ask", "life/ask", Icons.Outlined.AutoAwesome), MiniPage("Report", "life/report", Icons.Outlined.Assessment), MiniPage("Settings", "life/settings", Icons.Outlined.Settings))
    LifeArea.JOURNAL -> listOf(MiniPage("Write", "life/entry/today", Icons.Outlined.Edit), MiniPage("Speak", "life/entry/today?voice=1", Icons.Outlined.Mic), MiniPage("My day", "life/day/today", Icons.Outlined.WbSunny), MiniPage("People", "life/journal?tab=People", Icons.Outlined.People), MiniPage("Lists", "life/journal?tab=Lists", Icons.Outlined.Checklist),
        MiniPage("Quotes", "life/journal?tab=Quotes", Icons.Outlined.FormatQuote), MiniPage("Photos", "life/journal?tab=Photos", Icons.Outlined.PhotoLibrary), MiniPage("Books", "life/journal?tab=Books", Icons.Outlined.MenuBook), MiniPage("Saved", "life/journal?tab=Collections", Icons.Outlined.Bookmark))
    LifeArea.NOTES -> listOf(MiniPage("New", "life/note/new", Icons.Outlined.NoteAdd), MiniPage("Speak", "life/note/new?voice=1", Icons.Outlined.Mic), MiniPage("Notebooks", "life/notes?tab=Notebooks", Icons.Outlined.Book), MiniPage("All notes", "life/notes?tab=All", Icons.Outlined.Notes))
    LifeArea.MONEY -> listOf(MiniPage("Add", "life/money?add=1", Icons.Outlined.Add), MiniPage("Payments", "life/money?tab=Transactions", Icons.Outlined.ReceiptLong), MiniPage("Budgets", "life/money?tab=Budgets", Icons.Outlined.Savings), MiniPage("Renewals", "life/money?tab=Subscriptions", Icons.Outlined.Autorenew),
        MiniPage("Bills", "life/money?tab=Bills", Icons.Outlined.EventRepeat), MiniPage("Debts", "life/money?tab=Debts", Icons.Outlined.Handshake), MiniPage("Reports", "life/money?tab=Reports", Icons.Outlined.PieChart), MiniPage("Wallets", "life/money?tab=Wallets", Icons.Outlined.AccountBalanceWallet))
    LifeArea.HABITS -> listOf(MiniPage("Trackers", "life/habits?tab=Trackers", Icons.Outlined.Timer), MiniPage("War mode", "life/habits?tab=War%20mode", Icons.Outlined.Shield), MiniPage("Goals", "life/habits?tab=Goals", Icons.Outlined.Flag))
    LifeArea.CALENDAR -> listOf(MiniPage("Add", "life/calendar?add=1", Icons.Outlined.Add), MiniPage("Tasks", "life/calendar?tab=Tasks", Icons.Outlined.TaskAlt), MiniPage("Day", "life/calendar?tab=Day", Icons.Outlined.CalendarViewDay), MiniPage("Week", "life/calendar?tab=Week", Icons.Outlined.CalendarViewWeek), MiniPage("Month", "life/calendar?tab=Month", Icons.Outlined.CalendarMonth))
    LifeArea.VAULT -> emptyList()
}


/** Every Life page: a title bar with Back where there is somewhere to go back to, and a cross that closes Life. While things are being chosen on it, [onStop] ends that and stands in place of both. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LifeScaffold(title: String, nav: NavHostController, root: Boolean = false, settings: LifeArea? = null, onTitle: (() -> Unit)? = null, onStop: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}, fab: @Composable () -> Unit = {}, content: @Composable (PaddingValues) -> Unit) {
    val close = LocalCloseLife.current
    // A long date or name becomes a little smaller before it is cut off.
    val size = MaterialTheme.typography.titleLarge.fontSize.let { full -> remember(full) { TextAutoSize.StepBased(16.sp, full, 1.sp) } }
    Scaffold(topBar = {
        TopAppBar(title = {
            if (onTitle == null) Text(title, autoSize = size, maxLines = 1, overflow = TextOverflow.Ellipsis)
            else Row(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onTitle).padding(end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { Text(title, Modifier.weight(1f, fill = false), autoSize = size, maxLines = 1, overflow = TextOverflow.Ellipsis); Icon(Icons.Outlined.ArrowDropDown, null) }
        }, navigationIcon = {
            if (onStop != null) IconButton(onClick = onStop) { Icon(Icons.Outlined.Close, "Stop choosing") }
            else if (root) IconButton(onClick = close) { Icon(Icons.Outlined.KeyboardArrowDown, "Close Life") }
            else IconButton(onClick = { if (!nav.popBackStack()) close() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        }, actions = { actions(); if (onStop == null) settings?.let { a -> IconButton(onClick = { nav.navigate("life/settings?area=${a.name}") }) { Icon(Icons.Outlined.Settings, "${a.label} settings") } }; if (!root && onStop == null) IconButton(onClick = close) { Icon(Icons.Outlined.Close, "Close Life") } })
    }, floatingActionButton = fab, content = content)
}

/** A card with a small coloured heading; the building block of the Life pages. */
@Composable
fun LifeCard(title: String?, modifier: Modifier = Modifier, icon: ImageVector? = null, tint: Color = MaterialTheme.colorScheme.primary, onClick: (() -> Unit)? = null, action: @Composable (RowScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Surface(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).then(if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier), shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp)) {
            if (title != null) Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                icon?.let { AreaDot(it, tint, 28); Spacer(Modifier.width(10.dp)) }
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                action?.invoke(this)
            }
            content()
        }
    }
}

/** An icon on a round, softly coloured ground. */
@Composable
fun AreaDot(icon: ImageVector, tint: Color, size: Int = 36, label: String? = null) {
    val ground = tint.copy(alpha = 0.18f).compositeOver(MaterialTheme.colorScheme.surface); val ink = remember(tint, ground) { tint.readableOn(ground, 3f) }
    Box(Modifier.size(size.dp).background(tint.copy(alpha = 0.18f), CircleShape), contentAlignment = Alignment.Center) { Icon(icon, label, Modifier.size((size * 0.58f).dp), tint = ink) }
}

/** A number with its name under it. */
@Composable
fun Stat(value: String, label: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** The Delete button of a form. Always asks first; what is deleted goes to the recycle bin. */
@Composable
fun DeleteButton(what: String, detail: String? = null, onDelete: () -> Unit) {
    var ask by remember { mutableStateOf(false) }
    TextButton(onClick = { ask = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
    if (ask) ConfirmDelete(what, detail, onDismiss = { ask = false }) { onDelete() }
}

/** Text where @people, #tags and links to things in the app stand out and can be tapped. */
@Composable
fun MentionText(text: String, people: List<LifeItem>, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyMedium, maxLines: Int = Int.MAX_VALUE, onPerson: (LifeItem) -> Unit = {}, onTag: (String) -> Unit = {}) {
    val scheme = MaterialTheme.colorScheme; val uri = LocalUriHandler.current
    val shown = remember(text, people, scheme) {
        buildAnnotatedString {
            // Links first: only their names are shown.
            val links = mutableListOf<Triple<Int, Int, String>>(); val plain = StringBuilder(); var i = 0
            if ("](focus:" in text) LifeText.link.findAll(text).forEach { m -> plain.append(text, i, m.range.first); links += Triple(plain.length, plain.length + m.groupValues[1].length, m.groupValues[2]); plain.append(m.groupValues[1]); i = m.range.last + 1 }
            plain.append(text, i, text.length); val t = plain.toString()
            append(t)
            val strong = SpanStyle(color = scheme.primary, fontWeight = FontWeight.SemiBold)
            links.forEach { (a, b, to) -> addLink(LinkAnnotation.Clickable("link", TextLinkStyles(strong)) { runCatching { uri.openUri(to) } }, a, b) }
            LifePeople.find(t, people).filter { m -> links.none { m.start < it.second && m.end > it.first } }.forEach { m ->
                if (m.person != null) addLink(LinkAnnotation.Clickable("person", TextLinkStyles(strong)) { onPerson(m.person) }, m.start, m.end) else addStyle(SpanStyle(color = scheme.tertiary, fontWeight = FontWeight.SemiBold), m.start, m.end)
            }
            Regex("(?<![\\p{L}\\p{N}&])#([\\p{L}][\\p{L}\\p{N}_-]*)").findAll(t).forEach { x ->
                addLink(LinkAnnotation.Clickable("tag", TextLinkStyles(SpanStyle(color = scheme.secondary))) { onTag(x.groupValues[1].lowercase()) }, x.range.first, x.range.last + 1)
            }
        }
    }
    Text(shown, modifier, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

/** The same text for the Markdown reader: @people become links to their page (see [PeopleLinks]). */
fun mentionMarkdown(text: String, people: List<LifeItem>): String {
    val out = StringBuilder(); var at = 0
    LifePeople.find(text, people).filter { it.person != null }.forEach { m -> out.append(text, at, m.start).append("[@").append(m.name).append("](person:").append(m.person!!.id).append(')'); at = m.end }
    return out.append(text.substring(at)).toString()
}

/** Opens person links inside the app and everything else as before. */
@Composable
fun PeopleLinks(nav: NavHostController, content: @Composable () -> Unit) {
    val outer = LocalUriHandler.current
    val own = remember(outer, nav) { object : UriHandler { override fun openUri(uri: String) { if (uri.startsWith("person:")) nav.navigate("life/person/" + uri.removePrefix("person:")) else outer.openUri(uri) } } }
    CompositionLocalProvider(LocalUriHandler provides own, content = content)
}

/** Runs one AI request at a time and shows that it is working. */
class AiJob(private val vm: AppViewModel) {
    var busy by mutableStateOf(false); private set
    fun start(block: suspend (LifeAi) -> Unit) {
        val ai = LifeAi(vm.app)
        if (!ai.ready) { vm.toast("Add your AI key first: open the assistant and it asks for one."); return }
        if (busy) return
        busy = true
        vm.run { try { block(ai) } finally { busy = false } }
    }
}
@Composable fun rememberAiJob(vm: AppViewModel): AiJob = remember { AiJob(vm) }

@Composable
fun Field(value: String, onChange: (String) -> Unit, label: String, singleLine: Boolean = true, minLines: Int = 1) {
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = singleLine, minLines = minLines)
}

/** An amount you can type or dictate: "1200", "1,200.50", "twelve hundred" is not read, digits are. */
@Composable
fun AmountField(value: String, onChange: (String) -> Unit, label: String = "Amount") {
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Chips(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (key, label) -> FilterChip(selected == key, { onSelect(key) }, label = { Text(label) }) }
    }
}

/** A choice from [items] (or none). */
@Composable
fun PickItem(label: String, items: List<LifeItem>, selectedId: String?, onSelect: (String?) -> Unit, none: String? = null, name: (LifeItem) -> String = { it.title }) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
        Text("$label: " + (items.firstOrNull { it.id == selectedId }?.let(name) ?: none ?: "choose"), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis); Icon(Icons.Outlined.KeyboardArrowDown, null)
    }
    if (open) ChoiceSheet(label, listOfNotNull(none?.let { Choice("", it) }) + items.map { Choice(it.id, name(it)) }, selectedId ?: "", { open = false }) { onSelect(it.ifEmpty { null }) }
}

@Composable
fun DayButton(day: Long, onChange: (Long) -> Unit, label: String = "Date") {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text("$label: ${LifeLogic.dayLabel(day)}") }
    if (open) DayPicker(day, { open = false }, title = label, onPick = onChange)
}

/** A time of day typed as "18:30" (or dictated). Empty means no time. */
@Composable
fun TimeField(value: String, onChange: (String) -> Unit, label: String = "Time (for example 18:30)") {
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
        isError = value.isNotBlank() && parseTime(value) == null)
}

fun parseTime(s: String): LocalTime? {
    val t = s.trim().lowercase().replace(".", ":").replace(" ", "")
    if (t.isEmpty()) return null
    val pm = t.endsWith("pm"); val am = t.endsWith("am")
    val core = t.removeSuffix("pm").removeSuffix("am")
    val parts = core.split(":")
    var h = parts[0].toIntOrNull() ?: return null
    val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
    if (pm && h < 12) h += 12
    if (am && h == 12) h = 0
    return runCatching { LocalTime.of(h, m) }.getOrNull()
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LifeRow(title: String, subtitle: String = "", trailing: String = "", onClick: () -> Unit = {}, onLongClick: (() -> Unit)? = null, leading: @Composable (() -> Unit)? = null) {
    ListItem(
        headlineContent = { Text(title, maxLines = 2) },
        supportingContent = if (subtitle.isNotBlank()) ({ Text(subtitle, maxLines = 3, color = MaterialTheme.colorScheme.onSurfaceVariant) }) else null,
        trailingContent = if (trailing.isNotBlank()) ({ Text(trailing, style = MaterialTheme.typography.titleSmall) }) else null,
        leadingContent = leading,
        modifier = Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick),
    )
}

/** A sentence to tap. Unlike a chip it has room for two lines. */
@Composable
fun Idea(text: String, onClick: () -> Unit) {
    Surface(onClick, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Text(text, Modifier.padding(horizontal = 14.dp, vertical = 9.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun Hint(text: String) {
    Text(text, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
