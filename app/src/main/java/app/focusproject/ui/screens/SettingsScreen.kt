package app.focusproject.ui.screens

import app.focusproject.ui.openFirst
import app.focusproject.ui.life.bytes
import app.focusproject.data.unlessCancelled
import app.focusproject.study.AiSettings
import app.focusproject.api.ApiService
import app.focusproject.voice.VoiceConfig
import app.focusproject.voice.WhisperModels
import app.focusproject.ui.Routes
import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Arrangement
import app.focusproject.bubble.BubbleService
import app.focusproject.bubble.LifeBallService
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.BuildConfig
import app.focusproject.backup.BackupManager
import app.focusproject.calendar.CalendarSync
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.NumberField
import app.focusproject.ui.SectionTitle
import app.focusproject.ui.appear
import app.focusproject.ui.life.DoorRow
import app.focusproject.ui.backOrHome
import app.focusproject.ui.formatDate
import app.focusproject.ui.formatTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The pages of the settings. Every part of the app has its own, like the settings of Life, so there is never a long list to search.
 * With a [route] the page is elsewhere; one of Life opens over what is here.
 */
enum class SettingsPart(val label: String, val sub: String, val icon: ImageVector, val tint: Color, val group: String, val route: String? = null) {
    BACKUP("Data and backups", "Backup folder, Google Drive, Kindle sync", Icons.Outlined.CloudUpload, Color(0xFF1E88E5), "Your data"),
    TRASH("Recycle bin", "Put back anything deleted, and see who deleted it", Icons.Outlined.RestoreFromTrash, Color(0xFF546E7A), "Your data", Routes.TRASH),
    FILES("Attachments", "Size of photos, videos and recordings, and making old ones smaller", Icons.Outlined.Compress, Color(0xFFD81B60), "Your data", "life/settings?area=FILES"),
    TIMER("Timer and breaks", "Default pomodoro, long sessions, break reasons", Icons.Outlined.Timer, Color(0xFFE8590C), "Study"),
    LOCK("Focus lock", "App lock, notification block, allowed apps", Icons.Outlined.PhonelinkLock, Color(0xFF5E35B1), "Study", "strict"),
    COACH("Spoken coach", "What is said aloud, and with which voice", Icons.Outlined.RecordVoiceOver, Color(0xFF00897B), "Study"),
    CALENDAR("Google Calendar", "Focus blocks and breaks in a calendar of your choice", Icons.Outlined.CalendarMonth, Color(0xFF0B8043), "Study"),
    LIFE("Life", "Journal, money, habits, calendar, reports, passwords", Icons.Outlined.WbSunny, Color(0xFFB26A00), "Life", "life/settings"),
    ASSISTANT("AI assistant", "Service, free key, what it may change, daily check-in, memory", Icons.Outlined.AutoAwesome, Color(0xFF7E57C2), "Writing and AI", "ai_settings"),
    WRITER("AI writer", "Turns spoken notes into cards, and writes or tidies notes", Icons.Outlined.EditNote, Color(0xFF3949AB), "Writing and AI", Routes.AI_CARDS),
    VOICE("Voice typing", "Models, language, accuracy, pauses and a live test", Icons.Outlined.Mic, Color(0xFFC62828), "Writing and AI", Routes.VOICE),
    API("AI access", "Lets an AI outside the app read and change it, with a key", Icons.Outlined.Hub, Color(0xFF00838F), "Writing and AI"),
    LOOK("Appearance and notes", "Colours, animations, link previews, what floats over other apps", Icons.Outlined.Palette, Color(0xFFAD1457), "This phone"),
    BATTERY("Battery", "What Focus does while it is closed, and what to turn off", Icons.Outlined.BatteryStd, Color(0xFF558B2F), "This phone", "battery"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel, nav: NavHostController, area: String = "") {
    val part = SettingsPart.entries.firstOrNull { it.name.equals(area, true) && it.route == null }
    Scaffold(topBar = {
        TopAppBar(title = { Text(part?.label ?: "Settings") }, navigationIcon = {
            IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            when (part) {
                SettingsPart.BACKUP -> BackupPart(vm); SettingsPart.TIMER -> TimerPart(vm); SettingsPart.COACH -> CoachPart(vm)
                SettingsPart.CALENDAR -> CalendarPart(vm); SettingsPart.API -> ApiPart(vm); SettingsPart.LOOK -> LookPart(vm)
                else -> Parts(vm, nav)
            }
            Gap(48)
        }
    }
}

/** Every part, in groups, each saying in a few words how it stands. */
@Composable
private fun Parts(vm: AppViewModel, nav: NavHostController) {
    val app = vm.app; val prefs = app.prefs; val ctx = LocalContext.current; val tick by prefs.changes.collectAsState()
    /** How a part stands now, when that says more than what is in it. */
    val now = remember(tick) { mapOf(
        SettingsPart.BACKUP to if (prefs.lastBackupError != null) "The last backup did not work. Tap to see why." else if (prefs.lastBackupAt > 0) "Last backup ${formatDate(prefs.lastBackupAt)} at ${formatTime(prefs.lastBackupAt)}" else "No backup yet",
        SettingsPart.WRITER to AiSettings(ctx).let { if (it.ready) "On, with ${it.model}" else if (it.key.isBlank()) "Not set up yet" else "Off" },
        SettingsPart.VOICE to VoiceConfig.load(prefs).let { v -> if (v.engine == "whisper") WhisperModels.byId(v.model)?.let { "Whisper on this phone, ${it.label}" } ?: "Whisper, no model yet" else "The phone's own recogniser" },
        SettingsPart.API to if (prefs.apiEnabled) "On" + (if (prefs.apiLan) ", on the same Wi-Fi too" else "") + (if (prefs.apiAllowWrites) "" else ", reading only") else SettingsPart.API.sub,
        SettingsPart.CALENDAR to (prefs.calendarName?.takeIf { prefs.calendarId >= 0 } ?: SettingsPart.CALENDAR.sub),
    ) }
    var place = 0
    SettingsPart.entries.groupBy { it.group }.forEach { (group, parts) ->
        SectionTitle(group)
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow) { Column(Modifier.padding(vertical = 6.dp)) { parts.forEach { p ->
            Box(Modifier.appear(place++)) { DoorRow(p.icon, p.label, now[p] ?: p.sub, p.tint) {
                val r = p.route
                if (r == null) nav.navigate("${Routes.SETTINGS}?area=${p.name}") else if (r.startsWith("life")) vm.openLife(r) else nav.navigate(r)
            } }
        } } }
    }
    Text("Focus ${BuildConfig.VERSION_NAME}. All data stays on this device and in your backup folder.", Modifier.padding(top = 20.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun BackupPart(vm: AppViewModel) {
    val app = vm.app; val prefs = app.prefs; val scope = rememberCoroutineScope(); val tick by prefs.changes.collectAsState()
    // Listing the backup folder is slow (one storage query per file), so it happens off the main
    // thread and only when the restore list is opened.
    var backups by remember { mutableStateOf(emptyList<BackupManager.BackupEntry>()) }
    var backupsLoading by remember { mutableStateOf(false) }
    fun reloadBackups() { backupsLoading = true; scope.launch { backups = withContext(Dispatchers.IO) { app.backup.listAll() }; backupsLoading = false } }
    var showRestore by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<(suspend () -> app.focusproject.data.Snapshot)?>(null) }
    var busy by remember { mutableStateOf(false) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            app.backup.setFolder(uri)
            scope.launch { app.backup.backup(BackupManager.KIND_MANUAL); reloadBackups() }
        }
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) pendingRestore = { app.backup.readUri(uri) }
    }

    val exportCopy = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) scope.launch { vm.toast(app.backup.exportTo(uri)?.let { "Copy failed: $it" } ?: "Copy saved") }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            val folderName by androidx.compose.runtime.produceState<String?>(null, tick) {
                value = withContext(Dispatchers.IO) { app.backup.folder()?.let { it.name ?: "connected" } }
            }
            val folder = folderName
            Text(if (folder != null) "Backup folder: $folder" else "No backup folder connected",
                style = MaterialTheme.typography.titleSmall,
                color = if (folder != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
            val last = prefs.lastBackupAt
            Text(if (last > 0) "Last backup ${formatDate(last)} at ${formatTime(last)}" else "No backup yet", style = MaterialTheme.typography.bodyMedium)
            prefs.lastBackupError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            Gap()
            Text("Changes are saved instantly. A full copy is written after you leave Focus, or a quarter of an hour after a change, at most every half hour. " +
                "48 recent, 30 daily and 12 monthly copies are kept.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Gap(12)
            Row {
                OutlinedButton(onClick = { pickFolder.launch(null) }) { Text(if (folder == null) "Choose folder" else "Change folder") }
                androidx.compose.foundation.layout.Spacer(Modifier.padding(4.dp))
                OutlinedButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        val err = app.backup.backup(BackupManager.KIND_MANUAL)
                        reloadBackups(); busy = false
                        vm.toast(err?.let { "Saved in app storage. Folder: $it" } ?: "Backup saved")
                    }
                }) { Text("Back up now") }
            }
            Row {
                TextButton(onClick = { reloadBackups(); showRestore = true }) { Text("Restore a backup") }
                TextButton(onClick = { pickFile.launch(arrayOf("application/json", "*/*")) }) { Text("Restore from file") }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            DriveSection(vm)
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            CloudSection(vm)
            TextButton(onClick = { exportCopy.launch(app.backup.suggestedName()) }) { Text("Save a single copy to a file") }
        }
    }

    if (showRestore) AlertDialog(
        onDismissRequest = { showRestore = false },
        title = { Text("Restore a backup") },
        text = {
            if (backupsLoading && backups.isEmpty()) Text("Loading backups...") else if (backups.isEmpty()) Text("No backups yet.") else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(backups) { e ->
                    Column(Modifier.fillMaxWidth().clickable { showRestore = false; pendingRestore = { app.backup.read(e) } }.padding(vertical = 10.dp)) {
                        Text("${formatDate(e.time)} ${formatTime(e.time)}", style = MaterialTheme.typography.titleSmall)
                        Text("${BackupManager.label(e.kind)} · ${e.location} · ${bytes(e.size)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showRestore = false }) { Text("Close") } },
    )
    pendingRestore?.let { loader ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Replace current data?") },
            text = { Text("All current data is replaced by the backup. The current data is backed up first, so this can be undone.") },
            confirmButton = { TextButton(enabled = vm.running.value == null, onClick = {
                pendingRestore = null
                scope.launch {
                    runCatching { app.backup.restore(loader()) }.unlessCancelled()
                        .onSuccess { vm.toast("Restored"); reloadBackups() }
                        .onFailure { vm.toast("Restore failed: ${it.message}") }
                }
            }) { Text("Restore") } },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun LookPart(vm: AppViewModel) {
    val prefs = vm.app.prefs; val ctx = LocalContext.current
    @Suppress("UNUSED_VARIABLE") val tick by prefs.changes.collectAsState() // recompose when settings change
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            ToggleRow("App colour follows the project colour", prefs.useProjectColor) { prefs.useProjectColor = it }
            ToggleRow("Show previews for links in notes", prefs.linkPreviews) { prefs.linkPreviews = it }
            var bubbleOn by remember { mutableStateOf(prefs.bubble && BubbleService.canShow(ctx)) }
            ToggleRow("Floating bubble over other apps (timer, quick card, quick note)", bubbleOn) { on ->
                if (on && !BubbleService.canShow(ctx)) {
                    ctx.openFirst(BubbleService.permissionIntent(ctx))
                    prefs.bubble = true // starts once the permission is given and Settings is opened again
                } else {
                    prefs.bubble = on
                    if (on) BubbleService.start(ctx) else BubbleService.stop(ctx)
                }
                bubbleOn = on && BubbleService.canShow(ctx)
            }
            var bubbleSecs by remember { mutableStateOf(prefs.bubbleSeconds) }
            if (bubbleOn) ToggleRow("Show seconds on the bubble's timer", bubbleSecs) { bubbleSecs = it; prefs.bubbleSeconds = it }
            var ballOn by remember { mutableStateOf(prefs.lifeBall && LifeBallService.canShow(ctx)) }
            ToggleRow("Life ball over other apps (journal, money, habits, calendar in one tap)", ballOn) { on ->
                prefs.lifeBall = on // starts once the permission is given
                if (on && !LifeBallService.canShow(ctx)) ctx.openFirst(LifeBallService.permissionIntent(ctx)) else if (on) LifeBallService.start(ctx) else LifeBallService.stop(ctx)
                ballOn = on && LifeBallService.canShow(ctx)
            }
            var anim by remember { mutableStateOf(prefs.animationScale) }
            Text("Screen animations", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Off" to 0f, "Fast" to 0.5f, "Normal" to 1f).forEach { (label, v) ->
                    androidx.compose.material3.FilterChip(anim == v, { anim = v; prefs.animationScale = v }, label = { Text(label) })
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ApiPart(vm: AppViewModel) {
    val app = vm.app; val prefs = app.prefs; val ctx = LocalContext.current
    @Suppress("UNUSED_VARIABLE") val tick by prefs.changes.collectAsState()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Lets an AI read and control everything in the app through a local API (REST, OpenAPI and MCP). It needs the key below.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ToggleRow("Allow AI access", prefs.apiEnabled) { prefs.apiEnabled = it; ApiService.sync(ctx) }
            ToggleRow("Allow devices on the same Wi-Fi", prefs.apiLan) { prefs.apiLan = it; if (prefs.apiEnabled) { app.api.stop(); ApiService.sync(ctx) } }
            ToggleRow("Allow changes (off means read only)", prefs.apiAllowWrites) { prefs.apiAllowWrites = it }
            NumberField("Port", prefs.apiPort, { it?.takeIf { v -> v in 1024..65535 }?.let { v -> prefs.apiPort = v } }, Modifier.fillMaxWidth())
            app.apiError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            if (prefs.apiEnabled) {
                val base = ApiService.address(ctx, prefs.apiPort, prefs.apiLan)
                val token = prefs.apiToken
                val clip = androidx.compose.ui.platform.LocalClipboardManager.current
                fun copy(label: String, text: String) { clip.setText(androidx.compose.ui.text.AnnotatedString(text)); vm.toast("$label copied") }
                Gap()
                Text("Address  $base", style = MaterialTheme.typography.bodyMedium)
                Text("Key  ${token.take(6)}...${token.takeLast(4)}", style = MaterialTheme.typography.bodyMedium)
                Text("MCP  $base/mcp    OpenAPI  $base/v1/openapi.json", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.foundation.layout.FlowRow {
                    TextButton(onClick = { copy("Key", token) }) { Text("Copy key") }
                    TextButton(onClick = { copy("Address", base) }) { Text("Copy address") }
                    TextButton(onClick = {
                        copy("MCP settings", "{\n  \"mcpServers\": {\n    \"focus\": {\n      \"type\": \"http\",\n      \"url\": \"$base/mcp\",\n" +
                            "      \"headers\": { \"Authorization\": \"Bearer $token\" }\n    }\n  }\n}")
                    }) { Text("Copy MCP settings") }
                    TextButton(onClick = { copy("Example", "curl -H \"Authorization: Bearer $token\" $base/v1/actions/get_overview -X POST -d '{}'") }) { Text("Copy example") }
                    TextButton(onClick = { prefs.newApiToken(); vm.toast("New key made. Old key no longer works.") }) { Text("New key") }
                }
                Text("Anyone with the key can see and change your data. Keep Wi-Fi access off unless you need it.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun CalendarPart(vm: AppViewModel) {
    val app = vm.app; val prefs = app.prefs; val scope = rememberCoroutineScope()
    @Suppress("UNUSED_VARIABLE") val tick by prefs.changes.collectAsState()
    var calendars by remember { mutableStateOf(emptyList<CalendarSync.CalendarInfo>()) }
    var calPermission by remember { mutableStateOf(app.calendar.hasPermission()) }
    var showCalendars by remember { mutableStateOf(false) }
    val calPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        calPermission = app.calendar.hasPermission()
        calendars = app.calendar.calendars()
        if (calPermission) showCalendars = true
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Each focus block and break is added to a calendar of your choice. Focus uses the habit colour, breaks use Graphite.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Gap()
            Text("Tip: create a calendar named Focus Log in Google Calendar on the web, then pick it here.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Gap(12)
            if (!calPermission) {
                OutlinedButton(onClick = { calPerm.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)) }) { Text("Allow calendar access") }
            } else {
                Text(prefs.calendarName?.let { "Calendar: $it" } ?: "No calendar selected", style = MaterialTheme.typography.titleSmall)
                Row {
                    TextButton(onClick = { calendars = app.calendar.calendars(); showCalendars = true }) { Text("Choose calendar") }
                    if (prefs.calendarId >= 0) TextButton(onClick = {
                        scope.launch { val n = app.calendar.syncNow(); vm.toast("Synced $n blocks") }
                    }) { Text("Sync now") }
                }
                ToggleRow("Use one colour (Sage) for all focus blocks", prefs.calendarSingleFocusColor) {
                    prefs.calendarSingleFocusColor = it
                    scope.launch { app.calendar.resyncAll() }
                }
            }
        }
    }

    if (showCalendars) AlertDialog(
        onDismissRequest = { showCalendars = false },
        title = { Text("Choose a calendar") },
        text = {
            if (calendars.isEmpty()) Text("No writable calendars found. Add a Google account to the phone first.")
            else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(calendars) { c ->
                    Column(Modifier.fillMaxWidth().clickable {
                        val changed = prefs.calendarId != c.id
                        prefs.calendarId = c.id; prefs.calendarName = c.name; showCalendars = false
                        scope.launch { if (changed) app.calendar.resyncAll() }
                    }.padding(vertical = 10.dp)) {
                        Text(c.name, style = MaterialTheme.typography.titleSmall)
                        Text(c.account + if (c.accountType == CalendarSync.GOOGLE) " · Google" else "", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showCalendars = false }) { Text("Close") } },
    )
}

@Composable
private fun CoachPart(vm: AppViewModel) {
    val app = vm.app; val prefs = app.prefs; val ctx = LocalContext.current
    @Suppress("UNUSED_VARIABLE") val tick by prefs.changes.collectAsState()
    var showVoices by remember { mutableStateOf(false) }
    var showEngines by remember { mutableStateOf(false) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            ToggleRow("Speak", prefs.ttsEnabled) { prefs.ttsEnabled = it }
            ToggleRow("Announce session start and goal", prefs.speakStart) { prefs.speakStart = it }
            ToggleRow("Announce breaks and Pomodoro transitions", prefs.speakTransitions) { prefs.speakTransitions = it }
            ToggleRow("Announce session end", prefs.speakEnd) { prefs.speakEnd = it }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            NaturalVoiceSection(app)
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Speed ${"%.1f".format(prefs.ttsRate)}x", style = MaterialTheme.typography.labelLarge)
            Slider(prefs.ttsRate, { prefs.ttsRate = (it * 10).toInt() / 10f }, valueRange = 0.5f..2f, onValueChangeFinished = { app.speaker.reload() })
            Text("Pitch ${"%.1f".format(prefs.ttsPitch)}", style = MaterialTheme.typography.labelLarge)
            Slider(prefs.ttsPitch, { prefs.ttsPitch = (it * 10).toInt() / 10f }, valueRange = 0.5f..2f, onValueChangeFinished = { app.speaker.reload() })
            Text(if (prefs.ttsNatural && app.voices.installedVoices().isNotEmpty()) "Phone voice (used if the natural voice is off or fails): ${prefs.ttsVoice ?: "best available"}"
                else "Voice: ${prefs.ttsVoice ?: "best available"}", style = MaterialTheme.typography.bodyMedium)
            Row {
                TextButton(onClick = { showVoices = true }) { Text("Choose voice") }
                TextButton(onClick = { showEngines = true }) { Text("Engine") }
                TextButton(onClick = { app.speaker.say("This is how your focus coach sounds. Let's get to work.", force = true) }) { Text("Test") }
            }
            Text("For the most natural voice, install high-quality voices in Google's speech engine.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { runCatching { ctx.startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) } }) { Text("Install voice data") }
        }
    }

    if (showVoices) {
        val voices = remember { app.speaker.voices() }
        AlertDialog(
            onDismissRequest = { showVoices = false },
            title = { Text("Choose voice") },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    item {
                        Text("Best available", Modifier.fillMaxWidth().clickable { prefs.ttsVoice = null; app.speaker.reload(); showVoices = false }.padding(vertical = 10.dp))
                    }
                    items(voices) { v ->
                        Row(Modifier.fillMaxWidth().clickable {
                            prefs.ttsVoice = v.name; app.speaker.reload(); app.speaker.say("Hello. This is the selected voice.", force = true)
                        }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(v.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                                color = if (v.name == prefs.ttsVoice) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    if (voices.isEmpty()) item { Text("Voices are still loading. Close and try again in a moment.") }
                }
            },
            confirmButton = { TextButton(onClick = { showVoices = false }) { Text("Done") } },
        )
    }
    if (showEngines) {
        val engines = remember { app.speaker.engines() }
        AlertDialog(
            onDismissRequest = { showEngines = false },
            title = { Text("Speech engine") },
            text = {
                Column {
                    Text("System default", Modifier.fillMaxWidth().clickable { prefs.ttsEngine = null; prefs.ttsVoice = null; app.speaker.reload(); showEngines = false }.padding(vertical = 10.dp))
                    engines.forEach { (pkg, label) ->
                        Text(label, Modifier.fillMaxWidth().clickable { prefs.ttsEngine = pkg; prefs.ttsVoice = null; app.speaker.reload(); showEngines = false }.padding(vertical = 10.dp),
                            color = if (pkg == prefs.ttsEngine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showEngines = false }) { Text("Close") } },
        )
    }
}

@SuppressLint("BatteryLife")
@Composable
private fun TimerPart(vm: AppViewModel) {
    val prefs = vm.app.prefs; val ctx = LocalContext.current
    @Suppress("UNUSED_VARIABLE") val tick by prefs.changes.collectAsState()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Default pomodoro", style = MaterialTheme.typography.titleSmall)
            var dFocus by remember { mutableStateOf(prefs.defaultFocusMinutes) }
            var dBreak by remember { mutableStateOf(prefs.defaultBreakMinutes) }
            PomodoroSliders(dFocus, dBreak, { dFocus = it; prefs.defaultFocusMinutes = it }, { dBreak = it; prefs.defaultBreakMinutes = it })
            Gap()
            NumberField("Warn when a session runs longer than (hours)", prefs.forgottenTimerHours,
                { it?.takeIf { v -> v > 0 }?.let { v -> prefs.forgottenTimerHours = v } }, Modifier.fillMaxWidth())
            Gap()
            val pm = ctx.getSystemService(PowerManager::class.java)
            if (!pm.isIgnoringBatteryOptimizations(ctx.packageName)) {
                Text("Battery optimisation may pause the timer.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = {
                    ctx.openFirst(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }) { Text("Allow unrestricted battery use") }
            } else Text("Unrestricted battery use is allowed.", style = MaterialTheme.typography.bodySmall)
        }
    }
    Gap()
    BreakReasonsCard(prefs)
}

@Composable
private fun ToggleRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).padding(end = 14.dp), style = MaterialTheme.typography.bodyMedium)
        Switch(value, onChange)
    }
}
