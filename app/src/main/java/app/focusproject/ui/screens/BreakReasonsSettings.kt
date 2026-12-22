package app.focusproject.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.focusproject.data.BreakReason
import kotlinx.coroutines.launch
import app.focusproject.data.BreakReasons
import app.focusproject.data.CustomBreakReason
import app.focusproject.data.Prefs
import app.focusproject.ui.Gap

/** Settings card that opens the break reason editor. */
@Composable
fun BreakReasonsCard(prefs: Prefs) {
    var open by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().clickable { open = true }) {
        Column(Modifier.padding(16.dp)) {
            Text("Break reasons", style = MaterialTheme.typography.titleSmall)
            Text("Add your own reasons, hide the ones you never use. Each reason is its own line in the statistics.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (open) BreakReasonsDialog(prefs) { open = false }
}

@Composable
private fun BreakReasonsDialog(prefs: Prefs, onDismiss: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var hidden by remember { mutableStateOf(prefs.hiddenBreakReasons) }
    var custom by remember { mutableStateOf(BreakReasons.custom) }
    var newName by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<CustomBreakReason?>(null) }
    fun save(list: List<CustomBreakReason>) { BreakReasons.saveCustom(list); custom = BreakReasons.custom }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Break reasons") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(newName, { newName = it }, label = { Text("New reason") }, singleLine = true, modifier = Modifier.weight(1f))
                    TextButton(enabled = newName.isNotBlank(), onClick = {
                        BreakReasons.add(newName); newName = ""
                        custom = BreakReasons.custom; hidden = prefs.hiddenBreakReasons
                    }) { Text("Add") }
                }
                Gap(8)
                val mine = custom.filter { !it.hidden }
                if (mine.isNotEmpty()) {
                    Text("Your reasons", style = MaterialTheme.typography.labelLarge)
                    mine.forEach { c ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(c.label)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(c.distraction, { v -> save(custom.map { if (it.id == c.id) it.copy(distraction = v) else it }) })
                                    Text("Counts as a distraction", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            IconButton(onClick = { renaming = c }) { Icon(Icons.Outlined.Edit, "Rename") }
                            app.focusproject.ui.DeleteIcon("the reason \"${c.label}\"", "Remove", "Past breaks keep it.") {
                                save(custom.map { if (it.id == c.id) it.copy(hidden = true) else it })
                                val a = ctx.applicationContext as app.focusproject.FocusApp
                                a.appScope.launch { app.focusproject.life.Bin.reason(a, c.id, c.label) }
                            }
                        }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                }
                Text("Built-in reasons", style = MaterialTheme.typography.labelLarge)
                BreakReason.selectable.filter { it != BreakReason.OTHER }.forEach { b ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(b.label, Modifier.weight(1f))
                        Switch(b.name !in hidden, { show ->
                            hidden = if (show) hidden - b.name else hidden + b.name
                            prefs.hiddenBreakReasons = hidden
                        })
                    }
                }
                Text("\"Other\" is always offered. Removing or hiding a reason keeps its name on past breaks and in the statistics.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )

    renaming?.let { c ->
        var name by remember(c.id) { mutableStateOf(c.label) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename reason") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    save(custom.map { if (it.id == c.id) it.copy(label = name.trim()) else it }); renaming = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }
}
