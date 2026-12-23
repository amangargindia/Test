package app.focusproject.ui.screens

import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.saveable.rememberSaveable
import app.focusproject.ui.life.EditLine
import app.focusproject.ui.life.EditRow
import app.focusproject.ui.life.Editor
import app.focusproject.ui.life.FormDialog
import app.focusproject.ui.life.Naming
import app.focusproject.ui.life.Part
import app.focusproject.ui.life.Writing
import app.focusproject.ui.life.rememberOpenOf
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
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
import app.focusproject.FocusApp
import app.focusproject.ui.DeleteIcon
import kotlinx.coroutines.launch
import app.focusproject.data.BreakReason
import app.focusproject.data.BreakReasons
import app.focusproject.data.CustomBreakReason
import app.focusproject.data.Prefs
import app.focusproject.ui.Gap

/** Settings card that opens the break reason editor. */
@Composable
fun BreakReasonsCard(prefs: Prefs) {
    var open by rememberSaveable { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().clickable { open = true }) {
        Column(Modifier.padding(16.dp)) {
            Text("Break reasons", style = MaterialTheme.typography.titleSmall)
            Text("Add your own reasons, hide the ones you never use. Each reason is its own line in the statistics.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (open) BreakReasonsPage(prefs) { open = false }
}

/** The user's own reasons, and which of the built-in ones are offered. */
@Composable
private fun BreakReasonsPage(prefs: Prefs, onDismiss: () -> Unit) {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as FocusApp; val scope = androidx.compose.runtime.rememberCoroutineScope()
    var hidden by remember { mutableStateOf(prefs.hiddenBreakReasons) }; var custom by remember { mutableStateOf(BreakReasons.custom) }
    var newName by rememberSaveable { mutableStateOf("") }; var renaming by rememberOpenOf<CustomBreakReason>()
    fun save(list: List<CustomBreakReason>) { BreakReasons.saveCustom(list); custom = BreakReasons.custom }
    fun add() { if (newName.isNotBlank()) { BreakReasons.add(newName); newName = ""; custom = BreakReasons.custom; hidden = prefs.hiddenBreakReasons } }
    Editor("Break reasons", onDismiss, {}, confirm = null, state = newName) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Writing(newName, { newName = it }, "A new reason", Modifier.weight(1f), singleLine = true, icon = Icons.Outlined.Add); TextButton(enabled = newName.isNotBlank(), onClick = ::add, modifier = Modifier.padding(end = 12.dp)) { Text("Add") }
        }
        EditLine()
        val mine = custom.filter { !it.hidden }
        if (mine.isNotEmpty()) Part("Your reasons", "A tap renames one. Those marked as a distraction count as distractions in the statistics.")
        mine.forEach { c ->
            EditRow(Icons.Outlined.Coffee, c.label, onClick = { renaming = c }) {
                FilterChip(c.distraction, { save(custom.map { if (it.id == c.id) it.copy(distraction = !c.distraction) else it }) }, { Text("Distraction") })
                DeleteIcon("\"${c.label}\"", "Past breaks keep this name.", label = "Remove") { scope.launch { app.trashBox.breakReason(c); custom = BreakReasons.custom } }
            }
            EditLine()
        }
        Part("Built-in reasons", "\"Other\" is always offered. A reason that is removed or hidden keeps its name on past breaks and in the statistics.")
        BreakReason.selectable.filter { it != BreakReason.OTHER }.forEach { b ->
            fun show(on: Boolean) { hidden = if (on) hidden - b.name else hidden + b.name; prefs.hiddenBreakReasons = hidden }
            EditRow(null, b.label, onClick = { show(b.name in hidden) }) { Switch(b.name !in hidden, ::show) }
        }
        Gap(40)
    }
    renaming?.let { c -> var name by rememberSaveable(c.id) { mutableStateOf(c.label) }
        FormDialog("Rename reason", canSave = name.isNotBlank(), icon = Icons.Outlined.Coffee, onDismiss = { renaming = null }, onSave = { save(custom.map { if (it.id == c.id) it.copy(label = name.trim()) else it }); renaming = null }) { Naming(name, { name = it }, "Name") }
    }
}
