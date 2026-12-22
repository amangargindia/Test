package app.focusproject.ui.screens

import app.focusproject.ui.DeleteIcon
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import app.focusproject.FocusApp
import app.focusproject.tts.NaturalVoice
import app.focusproject.tts.NaturalVoices
import app.focusproject.tts.VoiceDownload

/** Natural voices: download one, pick who speaks, try it. Shown inside Settings, Spoken coach. */
@Composable
fun NaturalVoiceSection(app: FocusApp) {
    val prefs = app.prefs
    @Suppress("UNUSED_VARIABLE") val tick by prefs.changes.collectAsState()
    @Suppress("UNUSED_VARIABLE") val changed by app.voices.changed.collectAsState()
    val download by app.voices.state.collectAsState()
    var pickSpeaker by remember { mutableStateOf<NaturalVoice?>(null) }
    val current = NaturalVoices.byId(prefs.naturalVoice)?.takeIf { app.voices.installed(it) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().clickable { prefs.ttsNatural = !prefs.ttsNatural; app.speaker.reload() }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Natural voice", style = MaterialTheme.typography.titleSmall)
                Text("Open-source voices that run on this phone, with no internet once downloaded",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(prefs.ttsNatural, { prefs.ttsNatural = it; app.speaker.reload() })
        }
        if (prefs.ttsNatural) {
            if (current == null) Text("Download a voice below. Until then the phone's own voice speaks.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // The speaker works on its own thread; look at it twice a second.
            val status by androidx.compose.runtime.produceState(app.speaker.naturalLoading to app.speaker.naturalError) {
                while (true) { value = app.speaker.naturalLoading to app.speaker.naturalError; kotlinx.coroutines.delay(500) }
            }
            if (status.first) Text("Loading the voice into memory. The first sentence after this can take a few seconds.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            status.second?.let { Text("The natural voice did not work, so the phone's voice is used: $it",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            NaturalVoices.all.forEach { v ->
                val installed = app.voices.installed(v)
                val selected = current?.id == v.id
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected, onClick = {
                                if (installed) { prefs.naturalVoice = v.id; if (v.speakers.none { it.id == prefs.naturalSpeaker }) prefs.naturalSpeaker = v.speakers.first().id; app.speaker.reload() }
                            }, enabled = installed)
                            Column(Modifier.weight(1f)) {
                                Text(v.label, style = MaterialTheme.typography.bodyLarge)
                                Text("${v.note} ${v.sizeMb} MB.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            when {
                                installed -> DeleteIcon("the voice ${v.label}", "Delete ${v.label}", note = "It is a download, not your data: it is removed from the phone to free the space, and you can download it again any time.") {
                                    if (selected) prefs.naturalVoice = null
                                    app.voices.delete(v); app.speaker.reload()
                                }
                                download is VoiceDownload.Running && (download as VoiceDownload.Running).id == v.id ->
                                    TextButton(onClick = { app.voices.cancel() }) { Text("Stop") }
                                else -> IconButton(onClick = { app.voices.download(v) }, enabled = download !is VoiceDownload.Running) {
                                    Icon(Icons.Outlined.Download, "Download ${v.label}")
                                }
                            }
                        }
                        (download as? VoiceDownload.Running)?.takeIf { it.id == v.id }?.let { d ->
                            LinearProgressIndicator(progress = { if (d.total > 0) d.done.toFloat() / d.total else 0f }, Modifier.fillMaxWidth().padding(horizontal = 12.dp))
                            Text("${d.done / 1_000_000} of ${d.total / 1_000_000} MB. It keeps going with the screen off.",
                                Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall)
                        }
                        (download as? VoiceDownload.Failed)?.takeIf { it.id == v.id }?.let { d ->
                            Text(d.message, Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        if (selected) {
                            val who = v.speakers.firstOrNull { it.id == prefs.naturalSpeaker } ?: v.speakers.first()
                            Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                                Text(" Speaking: ${who.name}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                if (v.speakers.size > 1) TextButton(onClick = { pickSpeaker = v }) { Text("Change") }
                            }
                        }
                    }
                }
            }
        }
    }

    pickSpeaker?.let { v ->
        AlertDialog(
            onDismissRequest = { pickSpeaker = null },
            title = { Text("Who speaks") },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(v.speakers) { p ->
                        Row(Modifier.fillMaxWidth().clickable {
                            prefs.naturalSpeaker = p.id; app.speaker.reload()
                            app.speaker.say(if (p.lang == "hi") "नमस्ते, चलिए पढ़ाई शुरू करते हैं।" else "Hi, I'm ${p.name.substringBefore(',')}. Let's get to work.", force = true)
                        }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(prefs.naturalSpeaker == p.id, onClick = null)
                            Text(p.name, Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickSpeaker = null }) { Text("Done") } },
        )
    }
}
