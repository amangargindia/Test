package app.focusproject.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.focusproject.data.OffDays
import app.focusproject.data.Prefs
import app.focusproject.ui.life.DayButton
import java.time.LocalDate

/** The colour of a day off, the same on Home, Stats, both calendars, the journal and the report. */
val OffColor = Color(0xFF00A3A3)

/** The off days, up to date while shown. */
@Composable
fun rememberOffDays(prefs: Prefs): Map<LocalDate, String> {
    val tick by prefs.changes.collectAsState(null)
    return remember(tick) { OffDays.load(prefs) }
}

/** Marks a day off, with a reason. An off day neither counts as a focus day nor breaks a streak. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OffDayDialog(prefs: Prefs, start: LocalDate = LocalDate.now(), onDone: () -> Unit) {
    var day by remember { mutableStateOf(start) }
    var reason by remember { mutableStateOf(OffDays.load(prefs)[start]?.takeIf { it in OffDays.REASONS } ?: OffDays.REASONS.first()) }
    var other by remember { mutableStateOf("") }
    val already = OffDays.load(prefs)[day]
    app.focusproject.ui.life.FormDialog(if (already == null) "Mark a day off" else "Day off", confirm = if (already == null) "Mark it" else "Save", onDismiss = onDone,
        extra = { if (already != null) TextButton(onClick = { OffDays.remove(prefs, day); onDone() }) { Text("Make it a normal day") } },
        onSave = { OffDays.set(prefs, day, if (reason == "Other") other.ifBlank { "Other" } else reason); onDone() }) {
        DayButton(day.toEpochDay(), { day = LocalDate.ofEpochDay(it) })
        Text("Why?", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { OffDays.REASONS.forEach { r -> FilterChip(reason == r, { reason = r }, label = { Text(r) }) } }
        if (reason == "Other") OutlinedTextField(other, { other = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Reason") })
        Text("A day off does not break your streak.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** "Day off: Festival", across the top of a page. [onUndo] shows a button that makes it a normal day again. */
@Composable
fun OffDayBanner(reason: String, modifier: Modifier = Modifier, title: String = "Day off", onUndo: (() -> Unit)? = null) {
    Surface(modifier.fillMaxWidth(), color = OffColor.copy(alpha = 0.18f), shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.BeachAccess, null, tint = OffColor)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text("$title: $reason", style = MaterialTheme.typography.titleMedium)
                Text("Your streak is safe. Rest counts.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            onUndo?.let { TextButton(onClick = it) { Text("Undo") } }
        }
    }
}
