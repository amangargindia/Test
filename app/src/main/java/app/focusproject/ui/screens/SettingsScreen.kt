package app.focusproject.ui.screens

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import app.focusproject.ui.backOrHome
import app.focusproject.ui.formatDate
import app.focusproject.ui.formatTime
import kotlinx.coroutines.launch

@SuppressLint("BatteryLife")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel, nav: NavHostController) {
    val app = vm.app
    val prefs = app.prefs
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    @Suppress("UNUSED_VARIABLE") val tick by prefs.changes.collectAsState() // recompose when settings change

    // ---------- backup ----------
    var backups by remember { mutableStateOf(app.backup.listAll()) }
    var showRestore by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<(suspend () -> app.focusproject.data.Snapshot)?>(null) }
    var busy by remember { mutableStateOf(false) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            app.backup.setFolder(uri)
            scope.launch { app.backup.backup(BackupManager.KIND_MANUAL); backups = app.backup.listAll() }
        }
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) pendingRestore = { app.backup.readUri(uri) }
    }

    // ---------- calendar ----------
    var calendars by remember { mutableStateOf(app.calendar.calendars()) }
    var calPermission by remember { mutableStateOf(app.calendar.hasPermission()) }
    var showCalendars by remember { mutableStateOf(false) }
    val calPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        calPermission = app.calendar.hasPermission()
        calendars = app.calendar.calendars()
        if (calPermission) showCalendars = true
    }

    // ---------- voice ----------
    var showVoices by remember { mutableStateOf(false) }
    var showEngines by remember { mutableStateOf(false) }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Settings") }, navigationIcon = {
            IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            // ===== Backup =====
            SectionTitle("Data and backups")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    val folder = app.backup.folder()
                    Text(if (folder != null) "Backup folder: ${folder.name ?: "connected"}" else "No backup folder connected",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (folder != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
                    val last = prefs.lastBackupAt
                    Text(if (last > 0) "Last backup ${formatDate(last)} at ${formatTime(last)}" else "No backup yet", style = MaterialTheme.typography.bodyMedium)
                    prefs.lastBackupError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    Gap()
                    Text("Changes are saved instantly. Full copies are written within a minute of any change, after every session, and every hour. " +
                        "48 recent, 30 daily and 12 monthly copies are kept.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Gap(12)
                    Row {
                        OutlinedButton(onClick = { pickFolder.launch(null) }) { Text(if (folder == null) "Choose folder" else "Change folder") }
                        androidx.compose.foundation.layout.Spacer(Modifier.padding(4.dp))
                        OutlinedButton(enabled = !busy, onClick = {
                            busy = true
                            scope.launch {
                                val err = app.backup.backup(BackupManager.KIND_MANUAL)
                                backups = app.backup.listAll(); busy = false
                                vm.toast(err?.let { "Saved in app storage. Folder: $it" } ?: "Backup saved")
                            }
                        }) { Text("Back up now") }
                    }
                    Row {
                        TextButton(onClick = { backups = app.backup.listAll(); showRestore = true }) { Text("Restore a backup") }
                        TextButton(onClick = { pickFile.launch(arrayOf("application/json", "*/*")) }) { Text("Restore from file") }
                    }
                }
            }

            // ===== Calendar =====
            SectionTitle("Google Calendar")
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

            // ===== Voice =====
            SectionTitle("Voice")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    ToggleRow("Speak", prefs.ttsEnabled) { prefs.ttsEnabled = it }
                    ToggleRow("Announce session start and goal", prefs.speakStart) { prefs.speakStart = it }
                    ToggleRow("Announce breaks and Pomodoro transitions", prefs.speakTransitions) { prefs.speakTransitions = it }
                    ToggleRow("Announce session end", prefs.speakEnd) { prefs.speakEnd = it }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Text("Speed ${"%.1f".format(prefs.ttsRate)}x", style = MaterialTheme.typography.labelLarge)
                    Slider(prefs.ttsRate, { prefs.ttsRate = (it * 10).toInt() / 10f }, valueRange = 0.5f..2f, onValueChangeFinished = { app.speaker.reload() })
                    Text("Pitch ${"%.1f".format(prefs.ttsPitch)}", style = MaterialTheme.typography.labelLarge)
                    Slider(prefs.ttsPitch, { prefs.ttsPitch = (it * 10).toInt() / 10f }, valueRange = 0.5f..2f, onValueChangeFinished = { app.speaker.reload() })
                    Text("Voice: ${prefs.ttsVoice ?: "best available"}", style = MaterialTheme.typography.bodyMedium)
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

            // ===== Timer =====
            SectionTitle("Timer")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row {
                        NumberField("Default focus min", prefs.defaultFocusMinutes, { it?.takeIf { v -> v > 0 }?.let { v -> prefs.defaultFocusMinutes = v } }, Modifier.weight(1f))
                        androidx.compose.foundation.layout.Spacer(Modifier.padding(6.dp))
                        NumberField("Default break min", prefs.defaultBreakMinutes, { it?.takeIf { v -> v > 0 }?.let { v -> prefs.defaultBreakMinutes = v } }, Modifier.weight(1f))
                    }
                    Gap()
                    NumberField("Warn when a session runs longer than (hours)", prefs.forgottenTimerHours,
                        { it?.takeIf { v -> v > 0 }?.let { v -> prefs.forgottenTimerHours = v } }, Modifier.fillMaxWidth())
                    Gap()
                    val pm = ctx.getSystemService(PowerManager::class.java)
                    if (!pm.isIgnoringBatteryOptimizations(ctx.packageName)) {
                        Text("Battery optimisation may pause the timer.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = {
                            runCatching { ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))) }
                        }) { Text("Allow unrestricted battery use") }
                    } else Text("Unrestricted battery use is allowed.", style = MaterialTheme.typography.bodySmall)
                }
            }

            SectionTitle("About")
            Text("Focus ${BuildConfig.VERSION_NAME}. All data stays on this device and in your backup folder.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Gap(48)
        }
    }

    if (showRestore) AlertDialog(
        onDismissRequest = { showRestore = false },
        title = { Text("Restore a backup") },
        text = {
            if (backups.isEmpty()) Text("No backups yet.") else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(backups) { e ->
                    Column(Modifier.fillMaxWidth().clickable { showRestore = false; pendingRestore = { app.backup.read(e) } }.padding(vertical = 10.dp)) {
                        Text("${formatDate(e.time)} ${formatTime(e.time)}", style = MaterialTheme.typography.titleSmall)
                        Text("${e.kind} · ${e.location} · ${e.size / 1024} KB", style = MaterialTheme.typography.bodySmall)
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
                    runCatching { app.backup.restore(loader()) }
                        .onSuccess { vm.toast("Restored"); backups = app.backup.listAll() }
                        .onFailure { vm.toast("Restore failed: ${it.message}") }
                }
            }) { Text("Restore") } },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("Cancel") } },
        )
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

@Composable
private fun ToggleRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(value, onChange)
    }
}
