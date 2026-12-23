package app.focusproject.ui.screens

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import app.focusproject.ui.DeleteText
import app.focusproject.ui.OutlinedTextField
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.formatDate
import app.focusproject.ui.formatTime
import kotlinx.coroutines.launch

/** Settings for syncing flashcards and notes with the Kindle (RusReader plugin) through Supabase. */
@Composable
fun CloudSection(vm: AppViewModel) {
    val app = vm.app
    val prefs = app.prefs
    val scope = rememberCoroutineScope()
    @Suppress("UNUSED_VARIABLE") val tick by prefs.changes.collectAsState()
    var busy by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf("") }

    Text("Kindle sync", style = MaterialTheme.typography.titleSmall)
    Text("Shares your flashcards and notes with the Rus Reader plugin on your Kindle through its Supabase. Highlights and " +
        "cards made on the Kindle appear here in \"Kindle · book\" decks; your cards and notes appear on the Kindle. " +
        "Paste the same sync key (GitHub token) Rus Reader uses. It stays on this phone and is not part of backups.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Gap(6)
    if (app.cloud.token.isBlank()) {
        androidx.compose.material3.OutlinedTextField(key, { key = it }, label = { Text("Sync key") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        OutlinedButton(enabled = key.isNotBlank(), onClick = {
            app.cloud.token = key; key = ""; prefs.cloudEnabled = true; app.cloud.schedule()
            busy = true
            scope.launch { val err = app.cloud.syncNow(); busy = false; vm.toast(err ?: "Synced with the Kindle cloud") }
        }) { Text("Save and sync") }
    } else {
        val ok = prefs.cloudLastOk
        Text(if (ok > 0) "Last synced ${formatDate(ok)} at ${formatTime(ok)}" else "Not synced yet.", style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Sync automatically", Modifier.weight(1f))
            Switch(prefs.cloudEnabled, { prefs.cloudEnabled = it; app.cloud.schedule() })
        }
        if (prefs.cloudEnabled) {
            Text("Every:", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
            Row {
                listOf(1, 3, 6, 24).forEach { h ->
                    FilterChip(prefs.cloudEveryHours == h, { prefs.cloudEveryHours = h; app.cloud.schedule() },
                        label = { Text(if (h == 1) "hour" else "$h h") }, modifier = Modifier.padding(end = 6.dp))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Only on Wi-Fi", Modifier.weight(1f))
                Switch(prefs.cloudWifiOnly, { prefs.cloudWifiOnly = it; app.cloud.schedule() })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Sync when the app opens", Modifier.weight(1f))
                Switch(prefs.cloudOnOpen, { prefs.cloudOnOpen = it })
            }
        }
        Row {
            OutlinedButton(enabled = !busy, onClick = {
                busy = true
                scope.launch { val err = app.cloud.syncNow(); busy = false; vm.toast(err ?: "Synced with the Kindle cloud") }
            }) { Text(if (busy) "Working..." else "Sync now") }
            DeleteText("the sync key", "Kindle sync stops until you enter a key again.", restorable = null, label = "Remove key") { app.cloud.token = ""; prefs.cloudEnabled = false; app.cloud.schedule() }
        }
    }
    prefs.cloudLastError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
}
