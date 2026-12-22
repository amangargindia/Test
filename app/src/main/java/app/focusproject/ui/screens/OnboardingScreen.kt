package app.focusproject.ui.screens

import app.focusproject.ui.openFirst
import app.focusproject.ui.life.bytes
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.produceState
import androidx.compose.material3.AlertDialog
import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import app.focusproject.data.unlessCancelled
import app.focusproject.ui.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.focusproject.backup.BackupManager
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ColorPicker
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.HabitPalette
import app.focusproject.ui.formatDate
import app.focusproject.ui.formatTime
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(vm: AppViewModel, onDone: () -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    var restored by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp).verticalScroll(rememberScrollState())) {
        LinearProgressIndicator(progress = { (step + 1) / 3f }, modifier = Modifier.fillMaxWidth())
        Gap(24)
        when (step) {
            0 -> BackupStep(vm, onRestored = { restored = true; step = 2 }, onNext = { step = 1 })
            1 -> ProjectStep(vm) { step = 2 }
            else -> PermissionStep(restored) {
                vm.app.prefs.onboardingDone = true
                onDone()
            }
        }
    }
}

@Composable
private fun StepHeader(icon: ImageVector, title: String, body: String) {
    Icon(icon, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
    Gap(16)
    Text(title, style = MaterialTheme.typography.headlineMedium)
    Gap(8)
    Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Gap(24)
}

@Composable
private fun BackupStep(vm: AppViewModel, onRestored: () -> Unit, onNext: () -> Unit) {
    val backup = vm.app.backup
    var folderSet by remember { mutableStateOf(backup.folder() != null) }
    var found by remember { mutableStateOf<List<BackupManager.BackupEntry>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            backup.setFolder(uri)
            folderSet = true
            found = backup.listFolder()
        }
    }
    LaunchedEffect(folderSet) { if (folderSet) found = backup.listFolder() }

    StepHeader(
        Icons.Outlined.FolderOpen, "Choose a backup folder",
        "Every change is saved instantly on the phone. Full copies are also written to a folder you choose, " +
            "for example Documents/FocusBackup. That folder survives uninstalling the app, so your data is safe even if something goes wrong.",
    )
    if (folderSet) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
            HGap(8)
            Text("Backup folder connected", style = MaterialTheme.typography.titleMedium)
        }
        Gap(8)
        TextButton(onClick = { pick.launch(null) }) { Text("Choose a different folder") }
    } else {
        Button(onClick = { pick.launch(null) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Outlined.FolderOpen, null); HGap(8); Text("Choose folder")
        }
    }

    if (found.isNotEmpty()) {
        Gap(24)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Restore, null); HGap(8)
                    Text("Existing data found", style = MaterialTheme.typography.titleMedium)
                }
                Gap(8)
                val latest = found.first()
                Text("This folder has ${found.size} backups. The newest is from ${formatDate(latest.time)} at ${formatTime(latest.time)}.")
                Gap(12)
                Button(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            backup.restore(backup.read(latest))
                            vm.toast("Data restored")
                            onRestored()
                        } catch (t: Throwable) {
                            vm.toast("Restore failed: ${t.message}")
                        } finally { busy = false }
                    }
                }) { Text("Restore newest backup") }
            }
        }
    }
    Gap(24)
    Button(onClick = onNext, enabled = folderSet, modifier = Modifier.fillMaxWidth()) { Text(if (found.isEmpty()) "Continue" else "Start fresh instead") }
    if (!folderSet) TextButton(onClick = onNext, modifier = Modifier.fillMaxWidth()) { Text("Skip for now (not recommended)") }
}

@Composable
private fun ProjectStep(vm: AppViewModel, onNext: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var phase by remember { mutableStateOf("Phase 1") }
    var color by remember { mutableStateOf(HabitPalette[7].second) }
    StepHeader(Icons.Outlined.Flag, "Your project", "Start with one project; you can add more later and switch between them from Home. Inside it you will create phases, then habits in each phase, then tasks in each habit.")
    OutlinedTextField(name, { name = it }, label = { Text("Project name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Gap()
    OutlinedTextField(description, { description = it }, label = { Text("What does finishing it look like? (optional)") }, modifier = Modifier.fillMaxWidth())
    Gap()
    OutlinedTextField(phase, { phase = it }, label = { Text("First phase") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Gap(16)
    Text("Colour", style = MaterialTheme.typography.labelLarge)
    Gap()
    ColorPicker(color) { color = it }
    Gap(24)
    Button(enabled = name.isNotBlank(), modifier = Modifier.fillMaxWidth(), onClick = {
        vm.run {
            vm.repo.createProject(name, description, color, phase)
            onNext()
        }
    }) { Text("Create project") }
}

@SuppressLint("BatteryLife")
@Composable
private fun PermissionStep(restored: Boolean, onFinish: () -> Unit) {
    val ctx = LocalContext.current
    var notifGranted by remember { mutableStateOf(Build.VERSION.SDK_INT < 33) }
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifGranted = it }
    val pm = ctx.getSystemService(PowerManager::class.java)
    var batteryOk by remember { mutableStateOf(pm.isIgnoringBatteryOptimizations(ctx.packageName)) }

    StepHeader(
        Icons.Outlined.Notifications, if (restored) "Welcome back" else "Keep the timer alive",
        "The timer must keep running with the screen off. Allow notifications so it can show the live timer, " +
            "and let the app run in the background without battery restrictions.",
    )
    PermissionRow(Icons.Outlined.Notifications, "Notifications", notifGranted) {
        if (Build.VERSION.SDK_INT >= 33) notif.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    Gap()
    PermissionRow(Icons.Outlined.BatteryChargingFull, "Unrestricted battery use", batteryOk) {
        runCatching {
            ctx.openFirst(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        batteryOk = pm.isIgnoringBatteryOptimizations(ctx.packageName)
    }
    Gap(8)
    Text("Google Calendar and the voice can be set up later in Settings.",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Gap(24)
    Button(onClick = onFinish, modifier = Modifier.fillMaxWidth()) { Text("Finish") }
}

@Composable
private fun PermissionRow(icon: ImageVector, label: String, granted: Boolean, onRequest: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Icon(icon, null)
            HGap(12)
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (granted) Icon(Icons.Outlined.CheckCircle, "Granted", tint = MaterialTheme.colorScheme.primary)
            else OutlinedButton(onClick = onRequest) { Text("Allow") }
        }
    }
}

/** A damaged database file was put aside. The backup to go on with is chosen here, and Focus goes on with it at once. */
@Composable
fun RecoveryScreen(vm: AppViewModel, problem: String) {
    val backup = vm.app.backup
    val entries by produceState<List<BackupManager.BackupEntry>?>(null) { value = withContext(Dispatchers.IO) { runCatching { backup.listAll() }.getOrDefault(emptyList()) } }
    var status by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }; var without by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp).verticalScroll(rememberScrollState())) {
        StepHeader(Icons.Outlined.Warning, "The data file was damaged",
            "The file on this phone that holds your data can no longer be read as a whole ($problem). It has not been deleted: it was put aside in the app's storage. Choose the backup to go on with; the newest is at the top.")
        if (busy) { Text("Putting your data back. Keep Focus open until it is done."); LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp)); Gap() }
        status?.let { Text(it, color = MaterialTheme.colorScheme.error); Gap() }
        val list = entries
        if (list == null) LinearProgressIndicator(Modifier.fillMaxWidth()) else if (list.isEmpty()) Text("No backups were found.")
        list.orEmpty().take(30).forEach { e ->
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${formatDate(e.time)} ${formatTime(e.time)}", style = MaterialTheme.typography.titleSmall)
                        Text("${BackupManager.label(e.kind)} · ${e.location} · ${bytes(e.size)}", style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedButton(enabled = !busy, onClick = {
                        busy = true; status = null
                        // Not the page's own scope alone: the page is gone the moment this is done.
                        vm.run {
                            runCatching { backup.restore(backup.read(e)) }.unlessCancelled().onSuccess { vm.app.recovered() }.onFailure { status = "That backup could not be restored: ${it.message}" }
                            busy = false
                        }
                    }) { Text("Restore") }
                }
            }
        }
        if (list != null) TextButton(enabled = !busy, onClick = { without = true }, modifier = Modifier.padding(top = 8.dp)) { Text("Go on without a backup") }
    }
    if (without) AlertDialog(onDismissRequest = { without = false }, title = { Text("Start with an empty app?") }, text = { Text("Your backups stay where they are. One can still be restored later, in Settings, Data and backups.") },
        confirmButton = { TextButton(onClick = { without = false; vm.app.recovered() }) { Text("Start empty") } }, dismissButton = { TextButton(onClick = { without = false }) { Text("Cancel") } })
}
