package app.focusproject.ui.life

import app.focusproject.life.LifeText
import app.focusproject.life.LifeNotes
import app.focusproject.ui.openFirst
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavHostController
import app.focusproject.bubble.LifeBallService
import app.focusproject.data.LifeKind
import app.focusproject.life.LifeExport
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifePlan
import app.focusproject.life.LifeReminderService
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.Gap
import app.focusproject.ui.OffColor
import app.focusproject.ui.OffDayDialog
import app.focusproject.ui.appear
import app.focusproject.ui.rememberOffDays
import java.time.LocalDate

/** The pages of the Life settings. Every part of Life has its own, and the gear on that part's page leads straight to it. */
enum class LifeSet(val label: String, val sub: String, val icon: ImageVector, val tint: Color) {
    HOME("Front page and reminders", "First cards, morning message, round ball, what the AI may read", Icons.Outlined.Tune, Color(0xFF5E35B1)),
    JOURNAL("Journal", "Mood, the day's facts, recordings", LifeArea.JOURNAL.icon, LifeArea.JOURNAL.color),
    NOTES("Notes", "Cards or a list, order, the notebook for new notes", LifeArea.NOTES.icon, LifeArea.NOTES.color),
    FILES("Attachments", "Size of photos, videos and recordings, and making old ones smaller", Icons.Outlined.Compress, Color(0xFFD81B60)),
    MONEY("Money", "Wallets, categories, currency, balance in the notifications", LifeArea.MONEY.icon, LifeArea.MONEY.color),
    CALENDAR("Calendar", "First day of the week, new events, what is shown, days off", LifeArea.CALENDAR.icon, LifeArea.CALENDAR.color),
    HABITS("Habits", "Check-ins, war mode, the evening message", LifeArea.HABITS.icon, LifeArea.HABITS.color),
    REPORTS("Reports", "What is in them, and the written review", Icons.Outlined.Assessment, Color(0xFF00897B)),
    VAULT("Passwords and documents", "When the vault locks itself", LifeArea.VAULT.icon, LifeArea.VAULT.color),
}

@Composable
fun LifeSettingsScreen(vm: AppViewModel, nav: NavHostController, area: String = "") {
    val page = LifeSet.entries.firstOrNull { it.name.equals(area, true) }
    if (page == null) Pages(vm, nav, null) else Tinted(page.tint) { Pages(vm, nav, page) }
}

@Composable
private fun Pages(vm: AppViewModel, nav: NavHostController, page: LifeSet?) {
    LifeScaffold(page?.label ?: "Life settings", nav) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState())) {
            when (page) {
                null -> {
                    Surface(Modifier.padding(16.dp, 4.dp), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow) { Column(Modifier.padding(vertical = 6.dp)) { LifeSet.entries.forEachIndexed { i, s -> Box(Modifier.appear(i)) { DoorRow(s.icon, s.label, s.sub, s.tint) { nav.navigate("life/settings?area=${s.name}") } } } } }
                    BallCard(vm)
                }
                LifeSet.HOME -> { FrontPage(vm); Reminders(vm); BallCard(vm); AiCard(vm) }
                LifeSet.JOURNAL -> JournalSet(vm, nav)
                LifeSet.NOTES -> NotesSet(vm, nav)
                LifeSet.FILES -> AttachmentSizes(vm)
                LifeSet.MONEY -> MoneySet(vm, nav)
                LifeSet.CALENDAR -> CalendarSet(vm)
                LifeSet.HABITS -> { LifeCard("Habits", icon = LifeArea.HABITS.icon, tint = LifeArea.HABITS.color) { DoorLine("Trackers", "Their unit, goal and colour are on each tracker") { nav.toArea("life/habits?tab=Trackers") }; DoorLine("War mode", "What you are giving up, and why") { nav.toArea("life/habits?tab=War%20mode") }; DoorLine("Goals", "Their target and day") { nav.toArea("life/habits?tab=Goals") } }; Reminders(vm) }
                LifeSet.REPORTS -> ReportSet(vm)
                LifeSet.VAULT -> VaultSet(vm)
            }
            Gap(40)
        }
    }
}

// ---- the lines of a settings card ----

@Composable
internal fun SwitchLine(title: String, detail: String = "", on: Boolean, onChange: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(title, style = MaterialTheme.typography.bodyLarge); if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    Switch(on, onChange)
}

@Composable
internal fun DoorLine(title: String, detail: String = "", value: String = "", onClick: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(title, style = MaterialTheme.typography.bodyLarge); if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    if (value.isNotBlank()) Text(value, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge); Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A setting with a few values, shown on its line and chosen in a sheet. */
@Composable
internal fun ChoiceLine(title: String, detail: String, options: List<Choice>, value: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    DoorLine(title, detail, options.firstOrNull { it.id == value }?.label ?: value) { open = true }
    if (open) ChoiceSheet(title, options, value, { open = false }, onPick = onPick)
}

private fun hours(l: List<Int>) = l.map { Choice("$it", if (it < 0) "Off" else "%d:00".format(it)) }

@Composable
private fun FrontPage(vm: AppViewModel) {
    val prefs = vm.app.prefs; var hidden by remember { mutableStateOf(HomeCard.hidden(prefs.homeHidden)) }
    LifeCard("Cards on the front page", icon = Icons.Outlined.ViewAgenda, tint = LifeArea.HOME.ink) {
        HomeCard.entries.forEach { c -> Row(Modifier.fillMaxWidth().clickable { hidden = if (c in hidden) hidden - c else hidden + c; prefs.homeHidden = hidden.joinToString(",") { it.name } }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(c.icon, null, tint = c.area.ink); Text(c.label, Modifier.weight(1f).padding(horizontal = 14.dp), style = MaterialTheme.typography.bodyLarge); Switch(c !in hidden, null) } }
    }
}

@Composable
private fun Reminders(vm: AppViewModel) {
    val prefs = vm.app.prefs; val context = LocalContext.current; var morning by remember { mutableIntStateOf(prefs.lifeReminderHour) }; var evening by remember { mutableIntStateOf(prefs.lifeEveningHour) }
    LifeCard("Reminders", icon = Icons.Outlined.Alarm, tint = LifeSet.HOME.tint) {
        ChoiceLine("Morning message", "The day's birthdays, bills, renewals, plans and people to get in touch with", hours(listOf(-1) + (5..11)), "$morning") { morning = it.toInt(); prefs.lifeReminderHour = morning; LifeReminderService.schedule(context) }
        ChoiceLine("Evening message", "Only when something is still open", hours(listOf(-1) + (18..23)), "$evening") { evening = it.toInt(); prefs.lifeEveningHour = evening; LifeReminderService.schedule(context) }
    }
}

@Composable
private fun BallCard(vm: AppViewModel) {
    val prefs = vm.app.prefs; val context = LocalContext.current; var ball by remember { mutableStateOf(prefs.lifeBall && LifeBallService.canShow(context)) }; var left by remember { mutableStateOf(prefs.ballLeft) }
    // Back from the "draw over other apps" page: the ball starts if it was allowed.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { ball = prefs.lifeBall && LifeBallService.canShow(context); if (ball) LifeBallService.start(context) }
    LifeCard("Round ball", icon = Icons.Outlined.BubbleChart, tint = LifeArea.JOURNAL.color) {
        SwitchLine("Show a round ball over every app", "Tap it anywhere on the phone and every part of Life is one tap away. Drag it where you like.", ball) { on ->
            prefs.lifeBall = on
            if (on && !LifeBallService.canShow(context)) context.openFirst(LifeBallService.permissionIntent(context)) else { if (on) LifeBallService.start(context) else LifeBallService.stop(context); ball = on }
        }
        SwitchLine("Big icons on the left", "They are at the right edge otherwise", left) { left = it; prefs.ballLeft = it }
    }
}

@Composable
private fun AiCard(vm: AppViewModel) {
    val prefs = vm.app.prefs; var notes by remember { mutableStateOf(prefs.lifeAskNotes) }
    LifeCard("Search and AI", icon = Icons.Outlined.AutoAwesome, tint = LifeArea.CALENDAR.color) {
        SwitchLine("\"Ask your life\" also reads study notes", "", notes) { notes = it; prefs.lifeAskNotes = it }
        Text("Passwords and vault documents are never searched or sent to the AI. When you use an AI button, only the parts it needs go to the AI service you set up.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun JournalSet(vm: AppViewModel, nav: NavHostController) {
    val p = vm.app.prefs; var mood by remember { mutableStateOf(p.journalMood) }; var facts by remember { mutableStateOf(p.journalFacts) }; var audio by remember { mutableStateOf(p.lifeKeepAudio) }
    LifeCard("Writing", icon = Icons.Outlined.Edit, tint = LifeArea.JOURNAL.color) {
        SwitchLine("Ask for the day's mood", "A face beside the words, and the shade of the day in the calendar", mood) { mood = it; p.journalMood = it }
        SwitchLine("Show the day in one line above the text", "Study time, spending, plans and birthdays", facts) { facts = it; p.journalFacts = it }
    }
    LifeCard("Attachments", icon = Icons.Outlined.AttachFile, tint = LifeSet.FILES.tint) {
        SwitchLine("Keep the recording when I dictate", "It stays under the words that were spoken", audio) { audio = it; p.lifeKeepAudio = it }
        DoorLine("Size of photos, videos and recordings", "And making what is attached already smaller") { nav.navigate("life/settings?area=FILES") }
    }
}

@Composable
private fun NotesSet(vm: AppViewModel, nav: NavHostController) {
    val p = vm.app.prefs; val items by vm.app.life.items.collectAsState(); val tick by p.changes.collectAsState(); val books = remember(items) { LifeNotes.books(items).sortedBy { it.title.lowercase() } }; val tint = LifeArea.NOTES.color; val context = LocalContext.current
    key(tick) {
        LifeCard("The page", icon = Icons.Outlined.GridView, tint = tint) {
            ChoiceLine("Show notes as", "", listOf(Choice("CARDS", "Cards", "With their first lines and photo", Icons.Outlined.GridView, tint), Choice("LIST", "A list", "More on the screen", Icons.Outlined.ViewAgenda, tint)), p.notesView) { p.notesView = it }
            ChoiceLine("Order of the notes", "Pinned ones are always first", LifeNotes.SORTS.map { (k, n) -> Choice(k, n) }, p.notesSort) { p.notesSort = it }
            ChoiceLine("Order of the notebooks", "", LifeNotes.BOOK_SORTS.map { (k, n) -> Choice(k, n) }, p.notebookOrder) { p.notebookOrder = it }
        }
        LifeCard("Writing", icon = Icons.Outlined.Edit, tint = tint) {
            ChoiceLine("New notes go into", "When you begin one outside a notebook", listOf(Choice("", "No notebook", icon = Icons.Outlined.LayersClear), Choice("LAST", "The one used last", icon = Icons.Outlined.History)) + books.map { Choice(it.id, LifeText.plain(it.title), icon = coverIcon(it.extra), tint = bookColor(it)) }, p.noteBook.takeIf { b -> b == "LAST" || books.any { it.id == b } }.orEmpty()) { p.noteBook = it }
            ChoiceLine("A note opens", "A tap on the text begins to write either way", listOf(Choice("READ", "For reading"), Choice("WRITE", "For writing")), p.noteOpens) { p.noteOpens = it }
            SwitchLine("Keep the recording when I dictate", "It stays under the words that were spoken", p.noteAudio) { p.noteAudio = it }
        }
        LifeCard("Everything", icon = Icons.Outlined.Folder, tint = tint) {
            DoorLine("Notebooks", "Their name, colour and cover", "${books.size}") { nav.navigate("life/notes?tab=Notebooks") }
            DoorLine("Export every note", "A folder for each notebook, for any other note app") { LifeExport.shareZip(context, LifeExport.noteFiles(items), "Notes") }
        }
    }
}

@Composable
private fun MoneySet(vm: AppViewModel, nav: NavHostController) {
    val p = vm.app.prefs; val context = LocalContext.current; val items by vm.app.life.items.collectAsState(); val tx by vm.app.life.tx.collectAsState(); val wallets = items.filter { it.kind == LifeKind.WALLET }
    var hide by remember { mutableStateOf(p.moneyHidden) }; var first by remember { mutableStateOf(p.moneyWallet) }; var note by remember { mutableStateOf(p.walletNotice) }; var sign by remember { mutableStateOf(p.moneySign) }; var typeSign by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (!ok) vm.toast("Notifications are off for Focus, so the balance cannot be shown there") }
    LifeCard("Balance in the notifications", icon = Icons.Outlined.Notifications, tint = LifeArea.MONEY.color) {
        ChoiceLine("Always show", "Stays in the notification shade and follows every payment, with a button to add one", listOf(Choice("", "Nothing"), Choice("total", "All wallets together", icon = Icons.Outlined.AccountBalance, tint = LifeArea.MONEY.color)) + wallets.map { Choice(it.id, it.title, icon = walletIcon(it), tint = walletColor(it)) }, note) { note = it; p.walletNotice = it
            if (it.isNotEmpty() && android.os.Build.VERSION.SDK_INT >= 33 && !app.focusproject.life.WalletNotice.allowed(vm.app)) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
    }
    LifeCard("Money", icon = LifeArea.MONEY.icon, tint = LifeArea.MONEY.color) {
        ChoiceLine("Wallet for a new payment", "Filled in when you add one", listOf(Choice("", "The one used last")) + wallets.map { Choice(it.id, it.title, icon = walletIcon(it), tint = walletColor(it)) }, first) { first = it; p.moneyWallet = it }
        DoorLine("Currency sign", "Before every amount", sign.ifBlank { LifeLogic.cash(0.0).filter { !it.isDigit() && it != '.' && it != ',' }.ifBlank { "none" } }) { typeSign = true }
        SwitchLine("Hide amounts", "Dots instead of numbers until you tap the eye", hide) { hide = it; p.moneyHidden = it }
        DoorLine("Wallets", "Cash, bank, cards", "${wallets.size}") { nav.navigate("life/money?tab=Wallets") }
        DoorLine("Categories", "Their names, pictures and colours", "${items.count { it.kind == LifeKind.CATEGORY }}") { nav.navigate("life/money?tab=Categories") }
        DoorLine("Export every payment", "A table for Excel or Google Sheets") { LifeExport.share(context, "money.csv", LifeExport.moneyCsv(items, tx)) }
    }
    if (typeSign) NameSheet("Currency sign", "Any sign or code", listOf("\u20B9", "$", "\u20AC", "\u00A3", "\u20BD", "\u00A5"), sign, { typeSign = false }, none = "From the wallet") { sign = it.take(4); p.moneySign = sign; vm.app.changed(app.focusproject.power.Changes.SETTINGS) }
}

@Composable
private fun CalendarSet(vm: AppViewModel) {
    val p = vm.app.prefs; val context = LocalContext.current; val off = rememberOffDays(p); var markOff by remember { mutableStateOf(false) }; var undo by remember { mutableStateOf<LocalDate?>(null) }
    var first by remember { mutableIntStateOf(p.weekStart) }; var view by remember { mutableIntStateOf(p.calendarView) }; var long by remember { mutableIntStateOf(p.eventMinutes) }; var remind by remember { mutableIntStateOf(p.eventRemind) }
    LifeCard("Calendar", icon = LifeArea.CALENDAR.icon, tint = LifeArea.CALENDAR.color) {
        ChoiceLine("The week starts on", "In every calendar of the app", listOf(1, 7, 6).map { Choice("$it", java.time.DayOfWeek.of(it).getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())) }, "$first") { first = it.toInt(); p.weekStart = first; LifeLogic.firstDay = java.time.DayOfWeek.of(first) }
        ChoiceLine("Opens on", "", listOf("Day", "Week", "Month", "Tasks").mapIndexed { i, n -> Choice("$i", n) }, "$view") { view = it.toInt(); p.calendarView = view }
    }
    LifeCard("New events", icon = Icons.Outlined.Event, tint = LifeArea.CALENDAR.color) {
        ChoiceLine("Last", "Unless you write how long", listOf(15, 30, 45, 60, 90, 120).map { Choice("$it", LifeLogic.minutes(it.toLong())) }, "$long") { long = it.toInt(); p.eventMinutes = long }
        ChoiceLine("Remind me", "Unless you write when", listOf(-1, 0, 5, 10, 15, 30, 60, 1440).map { Choice("$it", if (it < 0) "Never" else LifePlan.remindName(it)) }, "$remind") { remind = it.toInt(); p.eventRemind = remind }
    }
    LifeCard("Days off", icon = Icons.Outlined.BeachAccess, tint = OffColor, action = { TextButton(onClick = { markOff = true }) { Text("Add") } }) {
        if (off.isEmpty()) Text("None yet. A day off does not break your streak.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        off.entries.sortedByDescending { it.key }.take(12).forEach { (d, r) -> Row(verticalAlignment = Alignment.CenterVertically) { Text("${LifeLogic.dayLabel(d.toEpochDay())}  ·  $r", Modifier.weight(1f)); TextButton(onClick = { undo = d }) { Text("Remove") } } }
    }
    if (markOff) OffDayDialog(p) { markOff = false }
    undo?.let { d -> ConfirmDelete("the day off on ${LifeLogic.dayWords(d.toEpochDay())}", onDismiss = { undo = null }) { vm.run { vm.app.trashBox.offDay(d) } } }
}

@Composable
private fun ReportSet(vm: AppViewModel) {
    val p = vm.app.prefs; var auto by remember { mutableStateOf(p.reportAuto) }; var photos by remember { mutableStateOf(p.reportPhotos) }; var money by remember { mutableStateOf(p.reportMoney) }; var words by remember { mutableStateOf(p.reportJournal) }
    LifeCard("Written review", icon = Icons.Outlined.AutoAwesome, tint = LifeSet.REPORTS.tint) { SwitchLine("Let the AI write it by itself", "When the report of a finished day, week, month or year is opened for the first time. It is kept with the report, and you can change it.", auto) { auto = it; p.reportAuto = it } }
    LifeCard("In the reports", icon = Icons.Outlined.Assessment, tint = LifeSet.REPORTS.tint) {
        SwitchLine("Photos", "", photos) { photos = it; p.reportPhotos = it }; SwitchLine("Money", "Turn it off for a report you want to show to someone", money) { money = it; p.reportMoney = it }; SwitchLine("Words from the journal", "", words) { words = it; p.reportJournal = it }
    }
}

@Composable
private fun VaultSet(vm: AppViewModel) {
    val p = vm.app.prefs; var minutes by remember { mutableIntStateOf(p.vaultMinutes) }
    LifeCard("Lock", icon = Icons.Outlined.Lock, tint = LifeArea.VAULT.color) {
        ChoiceLine("Lock the vault", "After it was last touched, and always when Focus is closed", listOf(0, 1, 5, 15, 30).map { Choice("$it", if (it == 0) "As soon as I leave it" else LifeLogic.minutes(it.toLong())) }, "$minutes") { minutes = it.toInt(); p.vaultMinutes = minutes }
        Text("What is copied from the vault is taken off the clipboard again after 45 seconds.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
