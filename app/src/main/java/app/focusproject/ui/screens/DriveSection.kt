package app.focusproject.ui.screens

import app.focusproject.ui.life.bytes
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import app.focusproject.data.unlessCancelled
import app.focusproject.backup.DriveSync
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.formatDate
import app.focusproject.ui.formatTime
import kotlinx.coroutines.launch

/** Settings for the automatic Google Drive backup: connect, status, schedule, back up now, restore. */
@Composable
fun DriveSection(vm: AppViewModel) {
    val app = vm.app
    val prefs = app.prefs
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    @Suppress("UNUSED_VARIABLE") val tick by prefs.changes.collectAsState()
    var busy by remember { mutableStateOf(false) }
    var list by remember { mutableStateOf<List<DriveSync.Remote>?>(null) }
    var pick by remember { mutableStateOf<DriveSync.Remote?>(null) }
    var withSettings by remember { mutableStateOf(true) }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        val err = app.drive.onConsent(context, r.data)
        vm.toast(err ?: "Google Drive connected. The first backup starts now.")
    }

    Text("Google Drive", style = MaterialTheme.typography.titleSmall)
    Text("Backs up all data, all settings and the app itself to a \"Focus backups\" folder in your Drive, automatically. " +
        "The app only sees files it made there. Voice models are not included; they download again.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Gap(6)
    if (!prefs.driveEnabled) {
        OutlinedButton(onClick = {
            val act = context as? Activity ?: return@OutlinedButton
            app.drive.connect(act, launch = { consent.launch(IntentSenderRequest.Builder(it).build()) }) { err -> vm.toast(err ?: "Google Drive connected") }
        }) { Text("Connect Google Drive") }
    } else {
        val ok = prefs.driveLastOk
        Text(if (ok > 0) "Last Drive backup ${formatDate(ok)} at ${formatTime(ok)}" else "Connected. No Drive backup yet.", style = MaterialTheme.typography.bodyMedium)
        prefs.driveApkName?.let { Text("App file in Drive: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Text("Every:", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
        Row {
            listOf(1, 6, 12, 24).forEach { h ->
                FilterChip(prefs.driveEveryHours == h, { prefs.driveEveryHours = h; app.drive.schedule() },
                    label = { Text(if (h == 1) "hour" else "$h h") }, modifier = Modifier.padding(end = 6.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Only on Wi-Fi", Modifier.weight(1f))
            Switch(prefs.driveWifiOnly, { prefs.driveWifiOnly = it; app.drive.schedule() })
        }
        Row {
            OutlinedButton(enabled = !busy, onClick = {
                busy = true
                scope.launch { val err = app.drive.backupNow(); busy = false; vm.toast(err ?: "Backed up to Google Drive") }
            }) { Text(if (busy) "Working..." else "Back up to Drive now") }
            HGap()
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    runCatching { app.drive.listBackups() }.unlessCancelled().onSuccess { list = it }.onFailure { vm.toast(it.message ?: "Could not list Drive backups") }
                    busy = false
                }
            }) { Text("Restore") }
        }
        TextButton(onClick = { app.drive.disconnect() }) { Text("Stop Drive backup") }
    }
    prefs.driveLastError?.let { if (prefs.driveEnabled) Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }

    list?.let { items ->
        AlertDialog(
            onDismissRequest = { list = null },
            title = { Text("Restore from Google Drive") },
            text = {
                if (items.isEmpty()) Text("No backups in Drive yet.")
                else LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(items, key = { it.id }) { r ->
                        Column(Modifier.fillMaxWidth().clickable { pick = r; list = null }.padding(vertical = 10.dp)) {
                            Text(if (r.name == DriveSync.LATEST) "Latest backup" else r.name.removePrefix("focus-").removeSuffix(".zip").replace('_', ' '))
                            Text("${bytes(r.size)}  ·  ${r.modified.take(16).replace('T', ' ')} UTC", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { list = null }) { Text("Cancel") } },
        )
    }
    pick?.let { r ->
        AlertDialog(
            onDismissRequest = { pick = null },
            title = { Text("Replace everything?") },
            text = {
                Column {
                    Text("All data on this phone will be replaced by this Drive backup. A copy of the current data is saved first, so this can be undone from Restore a backup.")
                    Gap()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(withSettings, { withSettings = it }); Text("Also restore settings")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pick = null; busy = true
                    scope.launch {
                        runCatching { app.drive.restore(r, withSettings) }.unlessCancelled()
                            .onSuccess { vm.toast("Restored from Google Drive") }.onFailure { vm.toast(it.message ?: "Restore failed") }
                        busy = false
                    }
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { pick = null }) { Text("Cancel") } },
        )
    }
}
