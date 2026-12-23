package app.focusproject.ui

import androidx.compose.material.icons.outlined.Delete
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Habit palette: exactly Google Calendar's event colours (minus Graphite, used for breaks). */
val HabitPalette: List<Pair<String, Long>> = listOf(
    "Tomato" to 0xFFD50000, "Flamingo" to 0xFFE67C73, "Tangerine" to 0xFFF4511E, "Banana" to 0xFFF6BF26,
    "Sage" to 0xFF33B679, "Basil" to 0xFF0B8043, "Peacock" to 0xFF039BE5, "Blueberry" to 0xFF3F51B5,
    "Lavender" to 0xFF7986CB, "Grape" to 0xFF8E24AA,
)
val BreakColor = Color(0xFF616161)

/** Vector icons a habit can use. All Material Symbols, no emoji. */
val HabitIcons: List<Pair<String, ImageVector>> = listOf(
    "book" to Icons.Outlined.MenuBook,
    "cards" to Icons.Outlined.Style,
    "math" to Icons.Outlined.Calculate,
    "science" to Icons.Outlined.Science,
    "code" to Icons.Outlined.Code,
    "language" to Icons.Outlined.Language,
    "reading" to Icons.Outlined.AutoStories,
    "mind" to Icons.Outlined.Psychology,
    "idea" to Icons.Outlined.Lightbulb,
    "art" to Icons.Outlined.Brush,
    "music" to Icons.Outlined.MusicNote,
    "fitness" to Icons.Outlined.FitnessCenter,
    "calm" to Icons.Outlined.SelfImprovement,
    "work" to Icons.Outlined.Work,
    "world" to Icons.Outlined.Public,
    "writing" to Icons.Outlined.Edit,
    "star" to Icons.Outlined.Star,
)

fun habitIcon(key: String): ImageVector = HabitIcons.firstOrNull { it.first == key }?.second ?: Icons.Outlined.MenuBook

fun Long.asColor() = Color(this.toInt())

// ---------- formatting ----------

fun formatDuration(ms: Long, withSeconds: Boolean = false): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return when {
        withSeconds && h > 0 -> "%d:%02d:%02d".format(h, m, s)
        withSeconds -> "%02d:%02d".format(m, s)
        h > 0 -> "${h}h ${m}m"
        else -> "${m}m"
    }
}

fun formatHours(ms: Long): String {
    val h = ms / 3_600_000.0
    return if (h >= 10) "%.0fh".format(h) else "%.1fh".format(h)
}

private val timeFmt = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
private val dateFmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
private val dayFmt = DateTimeFormatter.ofPattern("EEEE, d MMMM")
private val dayYearFmt = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy")

fun Long.toLocalDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()
fun formatTime(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(timeFmt)
fun formatDate(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(dateFmt)
/** "Tuesday, 22 December", with the year when it is not this one. */
fun formatDay(d: LocalDate): String = d.format(if (d.year == LocalDate.now().year) dayFmt else dayYearFmt)
fun LocalDate.startMs(): Long = atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

// ---------- small components ----------

@Composable
fun ColorDot(color: Color, size: Int = 12) {
    Box(Modifier.size(size.dp).background(color, CircleShape))
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(top = 16.dp, bottom = 8.dp))
}

@Composable
fun EmptyState(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ColorPicker(selected: Long, onSelect: (Long) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HabitPalette.forEach { (name, c) ->
            val isSel = c == selected
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(c.asColor())
                    .then(if (isSel) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                    .selectable(isSel, role = Role.RadioButton) { onSelect(c) }.semantics { contentDescription = name }
            )
        }
    }
}

@Composable
fun IconPicker(selected: String, tint: Color, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        HabitIcons.forEach { (key, icon) ->
            val isSel = key == selected
            IconButton(
                onClick = { onSelect(key) },
                modifier = if (isSel) Modifier.background(tint.copy(alpha = 0.18f), CircleShape) else Modifier,
            ) { Icon(icon, key, tint = if (isSel) tint else MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
fun NumberField(label: String, value: Int?, onChange: (Int?) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value?.toString() ?: "",
        onValueChange = { s -> onChange(s.filter { it.isDigit() }.take(4).toIntOrNull()) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

@Composable
fun RatingRow(label: String, value: Int, onChange: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (1..5).forEach { n ->
                val sel = n == value
                Box(
                    Modifier.size(44.dp)
                        .background(if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                        .clickable { onChange(n) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("$n", color = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
fun LabeledValue(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.headlineSmall)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** "1 day", "2 days". */
fun many(n: Int, what: String, more: String = what + "s") = "$n ${if (n == 1) what else more}"

@Composable
fun Gap(h: Int = 8) = Spacer(Modifier.height(h.dp))

@Composable
fun HGap(w: Int = 8) = Spacer(Modifier.width(w.dp))

@Composable
fun FlowChips(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, l ->
            androidx.compose.material3.FilterChip(selected = i == selected, onClick = { onSelect(i) }, label = { Text(l) })
        }
    }
}

/**
 * Asks before something is deleted. Deleted things go to the recycle bin and can be put back,
 * which the message says, so nobody is scared off a delete they meant. [restorable] null says nothing about it (a
 * download that can be fetched again).
 */
@androidx.compose.runtime.Composable
fun ConfirmDelete(what: String, detail: String? = null, restorable: Boolean? = true, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { androidx.compose.material3.Text("Delete $what?") },
        text = { androidx.compose.material3.Text(listOfNotNull(detail?.takeIf { it.isNotBlank() }, when (restorable) { true -> "It goes to the recycle bin, and you can put it back from there."; false -> "This cannot be undone."; null -> null }).joinToString("\n\n")) },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { onDismiss(); onConfirm() }) { androidx.compose.material3.Text("Delete") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { androidx.compose.material3.Text("Cancel") } },
    )
}

/** A bin button that asks first. */
@androidx.compose.runtime.Composable
fun DeleteIcon(what: String, detail: String? = null, restorable: Boolean? = true, label: String = "Delete", onConfirm: () -> Unit) {
    var ask by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.material3.IconButton(onClick = { ask = true }) { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Outlined.Delete, label) }
    if (ask) ConfirmDelete(what, detail, restorable, { ask = false }, onConfirm)
}

/** The same as a text button, for dialogs. */
@androidx.compose.runtime.Composable
fun DeleteText(what: String, detail: String? = null, restorable: Boolean? = true, label: String = "Delete", onConfirm: () -> Unit) {
    var ask by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.material3.TextButton(onClick = { ask = true }) { androidx.compose.material3.Text(label) }
    if (ask) ConfirmDelete(what, detail, restorable, { ask = false }, onConfirm)
}

/**
 * One piece of a card that is spread over several entries of a lazy list: only the first and the last piece have round
 * corners, so together they look like one card, and only the pieces on the screen are made.
 */
@Composable
fun CardPiece(modifier: Modifier = Modifier, first: Boolean = false, last: Boolean = false, color: Color = MaterialTheme.colorScheme.surfaceContainerHighest, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val top = if (first) 12.dp else 0.dp; val end = if (last) 12.dp else 0.dp
    androidx.compose.material3.Surface(modifier.fillMaxWidth(), androidx.compose.foundation.shape.RoundedCornerShape(top, top, end, end), color, MaterialTheme.colorScheme.onSurface) { Column(content = content) }
}
