package app.focusproject.ui.life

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
import androidx.compose.material.icons.Icons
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LifeScaffold(title: String, nav: NavHostController, root: Boolean = false, actions: @Composable RowScope.() -> Unit = {}, fab: @Composable () -> Unit = {}, content: @Composable (PaddingValues) -> Unit) {
    Scaffold(topBar = {
        TopAppBar(title = { Text(title) }, navigationIcon = {
            if (!root) IconButton(onClick = { if (!nav.popBackStack()) nav.navigate("home") }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        }, actions = actions)
    }, floatingActionButton = fab, content = content)
}

/** A dialog with a form in it. [onSave] runs when Save is tapped and the form can be saved. */
@Composable
fun FormDialog(title: String, canSave: Boolean = true, confirm: String = "Save", onDismiss: () -> Unit, extra: @Composable (() -> Unit)? = null, onSave: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp), content = content) },
        confirmButton = { TextButton(enabled = canSave, onClick = { onSave() }) { Text(confirm) } },
        dismissButton = { Row { extra?.invoke(); TextButton(onClick = onDismiss) { Text("Cancel") } } },
    )
}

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
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text("$label: " + (items.firstOrNull { it.id == selectedId }?.let(name) ?: none ?: "choose"), maxLines = 1)
        }
        DropdownMenu(open, { open = false }) {
            if (none != null) DropdownMenuItem(text = { Text(none) }, onClick = { open = false; onSelect(null) })
            items.forEach { i -> DropdownMenuItem(text = { Text(name(i)) }, onClick = { open = false; onSelect(i.id) }) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayButton(day: Long, onChange: (Long) -> Unit, label: String = "Date") {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text("$label: ${LifeLogic.dayLabel(day)}") }
    if (open) {
        val st = rememberDatePickerState(initialSelectedDateMillis = LocalDate.ofEpochDay(day).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(onDismissRequest = { open = false },
            confirmButton = { TextButton(onClick = { st.selectedDateMillis?.let { onChange(java.time.Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()) }; open = false }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } }) { DatePicker(st) }
    }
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

@Composable
fun Hint(text: String) {
    Text(text, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
