package app.focusproject.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The "To learn" mark on an open note, source or card; tapping it takes the mark off. */
@Composable
fun ToLearnChip(modifier: Modifier = Modifier, onRemove: () -> Unit) {
    AssistChip(onClick = onRemove, label = { Text("To learn") }, modifier = modifier,
        leadingIcon = { Icon(Icons.Outlined.School, null, Modifier.size(16.dp)) },
        trailingIcon = { Icon(Icons.Outlined.Close, "Take off To learn", Modifier.size(16.dp)) },
        colors = MaterialTheme.colorScheme.let { AssistChipDefaults.assistChipColors(it.tertiaryContainer, it.onTertiaryContainer, it.onTertiaryContainer, it.onTertiaryContainer) })
}

/** The small "To learn" label in lists. */
@Composable
fun ToLearnBadge(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.School, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.tertiary)
        Text(" To learn", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
    }
}
