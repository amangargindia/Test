package app.focusproject.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import app.focusproject.data.unlessCancelled
import app.focusproject.ui.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.focusproject.notes.AiNote
import app.focusproject.notes.NoteAiMode
import app.focusproject.notes.NoteWriter
import app.focusproject.study.AiSettings
import app.focusproject.ui.MarkdownView
import kotlinx.coroutines.launch

/**
 * Asks the AI writer to write or rework the note, shows what came back, and lets the user put it
 * in place of the note, add it below, or throw it away. Nothing changes until they choose.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiNoteDialog(
    title: String,
    body: String,
    topic: String?,
    onSetup: () -> Unit,
    onDismiss: () -> Unit,
    /** The new title (blank keeps the old one), the text, and whether it replaces the note. */
    onApply: (title: String, markdown: String, replace: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val settings = remember { AiSettings(context) }
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(if (body.isBlank()) NoteAiMode.WRITE else NoteAiMode.TIDY) }
    var instructions by remember { mutableStateOf(if (body.isBlank()) title else "") }
    var running by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<AiNote?>(null) }

    fun go() {
        running = true; error = null
        scope.launch {
            runCatching { NoteWriter(settings).write(mode, instructions, title, body, topic) }.unlessCancelled()
                .onSuccess { result = it }
                .onFailure { error = it.message ?: "The AI writer did not work" }
            running = false
        }
    }

    val r = result
    AlertDialog(
        onDismissRequest = { if (!running) onDismiss() },
        title = { Text(if (r == null) "Write with AI" else r.title.ifBlank { title.ifBlank { "Your note" } }) },
        text = {
            when {
                settings.key.isBlank() -> Text("Add an API key in AI writer settings first. The same service writes your cards and notes.")
                r != null -> Surface(tonalElevation = 1.dp, shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(12.dp)) {
                        MarkdownView(r.markdown, textStyle = MaterialTheme.typography.bodyMedium)
                    }
                }
                else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NoteAiMode.entries.filter { body.isNotBlank() || !it.needsNote }.forEach { m ->
                            FilterChip(mode == m, { mode = m }, label = { Text(m.label) }, enabled = !running)
                        }
                    }
                    OutlinedTextField(instructions, { instructions = it }, Modifier.fillMaxWidth(), enabled = !running,
                        label = { Text(if (mode == NoteAiMode.WRITE || mode == NoteAiMode.ASK) "What to write" else "Instructions (optional)") },
                        placeholder = { Text(mode.hint) }, minLines = 2)
                    Text("Sends ${if (mode == NoteAiMode.WRITE && body.isBlank()) "your request" else "this note"} to ${settings.model}. You check the result before it goes in.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (running) LinearProgressIndicator(Modifier.fillMaxWidth())
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            }
        },
        confirmButton = {
            when {
                settings.key.isBlank() -> TextButton(onClick = onSetup) { Text("AI writer settings") }
                r != null -> Row {
                    if (body.isNotBlank()) TextButton(onClick = { onApply(r.title, r.markdown, false) }) { Text("Add below") }
                    TextButton(onClick = { onApply(r.title, r.markdown, true) }) { Text(if (body.isBlank()) "Use it" else "Replace note") }
                }
                else -> TextButton(onClick = { go() }, enabled = !running) { Text(if (running) "Writing" else "Write") }
            }
        },
        dismissButton = {
            if (r != null) TextButton(onClick = { result = null }) { Text("Try again") }
            else TextButton(onClick = onDismiss, enabled = !running) { Text("Cancel") }
        },
    )
}
