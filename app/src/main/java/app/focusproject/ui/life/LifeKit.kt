package app.focusproject.ui.life

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.focusproject.ui.OutlinedTextField
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** A text box as Life forms use it. It is the app's own, so it has a microphone and offers people after an @. */
@Composable
fun Field(value: String, onChange: (String) -> Unit, label: String, singleLine: Boolean = true, minLines: Int = 1, hint: String? = null) {
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, placeholder = hint?.let { h -> { Text(h) } }, singleLine = singleLine, minLines = minLines, shape = RoundedCornerShape(20.dp))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickDay(day: Long, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val st = rememberDatePickerState(initialSelectedDateMillis = LocalDate.ofEpochDay(day).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(onDismissRequest = onDismiss, confirmButton = { TextButton(onClick = { st.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()) } ?: onDismiss() }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }) { DatePicker(st) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickTime(minute: Int?, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val now = LocalTime.now(); val st = rememberTimePickerState((minute ?: ((now.hour + 1) % 24 * 60)) / 60, (minute ?: 0) % 60)
    AlertDialog(onDismissRequest = onDismiss, confirmButton = { TextButton(onClick = { onPick(st.hour * 60 + st.minute) }) { Text("OK") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }, text = { TimePicker(st, Modifier.padding(top = 8.dp)) })
}

/** Reads a time written as "18:30", "6.30 pm" or "9am". */
fun parseTime(s: String): LocalTime? {
    val t = s.trim().lowercase().replace(".", ":").replace(" ", "")
    if (t.isEmpty()) return null
    val pm = t.endsWith("pm"); val am = t.endsWith("am")
    val parts = t.removeSuffix("pm").removeSuffix("am").split(":")
    var h = parts[0].toIntOrNull() ?: return null
    val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
    if (pm && h < 12) h += 12
    if (am && h == 12) h = 0
    return runCatching { LocalTime.of(h, m) }.getOrNull()
}
