package app.focusproject.ui.screens

import app.focusproject.ui.DeleteIcon
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import app.focusproject.ui.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.notes.DictationState
import app.focusproject.notes.MicButton
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.SectionTitle
import app.focusproject.ui.backOrHome
import app.focusproject.voice.DownloadState
import app.focusproject.voice.Mics
import app.focusproject.voice.VoiceConfig
import app.focusproject.voice.WhisperEngine
import app.focusproject.voice.WhisperModels
import kotlin.math.roundToInt

/** Every voice typing setting: engine, Whisper models, language, accuracy, phrase detection and a live test. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceSettingsScreen(vm: AppViewModel, nav: NavHostController) {
    val app = vm.app
    @Suppress("UNUSED_VARIABLE") val tick by app.prefs.changes.collectAsState()
    val changed by app.models.changed.collectAsState()
    val download by app.models.state.collectAsState()
    val cfg = VoiceConfig.load(app.prefs)
    fun set(c: VoiceConfig) { VoiceConfig.save(app.prefs, c) }
    var pickLanguage by remember { mutableStateOf(false) }
    var test by remember { mutableStateOf("") }
    val testMic = remember { DictationState() }
    val unsupported = app.whisper.unsupportedReason

    Scaffold(topBar = {
        TopAppBar(title = { Text("Voice typing") }, navigationIcon = {
            IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            SectionTitle("Engine")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(cfg.engine == VoiceConfig.ENGINE_WHISPER, { set(cfg.copy(engine = VoiceConfig.ENGINE_WHISPER)) }, label = { Text("Whisper on this phone") })
                        FilterChip(cfg.engine == VoiceConfig.ENGINE_ANDROID, { set(cfg.copy(engine = VoiceConfig.ENGINE_ANDROID)) }, label = { Text("Phone's recogniser") })
                    }
                    Text(if (cfg.engine == VoiceConfig.ENGINE_WHISPER) "Private and offline: audio never leaves the phone. Text appears after each pause."
                        else "Uses Android's speech service. Words appear as you speak, but it may send audio to Google.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    unsupported?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                }
            }

            SectionTitle("Whisper model")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 8.dp)) {
                    WhisperModels.all.forEach { m ->
                        val installed = remember(changed) { app.models.installed(m) }
                        val selected = cfg.model == m.id && installed
                        Row(Modifier.fillMaxWidth().clickable(enabled = installed) { set(cfg.copy(model = m.id)) }.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(m.label + if (m.id == WhisperModels.RECOMMENDED) "  (recommended)" else "", style = MaterialTheme.typography.titleSmall,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                                Text("${m.sizeMb} MB · ${m.note}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                val d = download
                                if (d is DownloadState.Running && d.id == m.id) {
                                    LinearProgressIndicator(progress = { if (d.total > 0) d.done.toFloat() / d.total else 0f }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                                    Text("${d.done / 1_000_000} of ${d.total / 1_000_000} MB", style = MaterialTheme.typography.labelSmall)
                                }
                                if (d is DownloadState.Failed && d.id == m.id) Text(d.message, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                            }
                            when {
                                selected -> Icon(Icons.Outlined.CheckCircle, "In use", tint = MaterialTheme.colorScheme.primary)
                                download is DownloadState.Running && (download as DownloadState.Running).id == m.id ->
                                    TextButton(onClick = { app.models.cancel() }) { Text("Stop") }
                                !installed -> IconButton(onClick = { app.models.download(m) { if (VoiceConfig.load(app.prefs).model == null || !app.models.installed(WhisperModels.byId(VoiceConfig.load(app.prefs).model) ?: m)) set(VoiceConfig.load(app.prefs).copy(model = m.id)) } },
                                    enabled = download !is DownloadState.Running) { Icon(Icons.Outlined.Download, "Download ${m.label}") }
                                else -> {}
                            }
                            if (installed) DeleteIcon("the voice model ${m.label}", "Delete ${m.label}", note = "It is a download, not your data: it is removed from the phone to free the space, and you can download it again any time.") { if (cfg.model == m.id) app.whisper.release(); app.models.delete(m) }
                        }
                    }
                    Text("Downloads continue where they stopped. Models stay on this phone and are not included in backups; they can always be downloaded again.",
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            SectionTitle("Microphone")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Mics.choices.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { (id, label) -> FilterChip(cfg.mic == id, { set(cfg.copy(mic = id)) }, label = { Text(label) }) }
                        }
                    }
                    val picked = remember(cfg.mic, testMic.listening) { Mics.label(Mics.pick(app, cfg.mic)) }
                    Text("Will record from: $picked", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Best available uses a Bluetooth headset first, then a wired one, then the phone. A Bluetooth headset switches to its " +
                        "call microphone while you dictate, so music on it pauses.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            SectionTitle("Language")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    val englishOnly = WhisperModels.byId(cfg.model)?.englishOnly == true
                    Row(Modifier.fillMaxWidth().clickable(enabled = !englishOnly) { pickLanguage = true }.padding(vertical = 6.dp)) {
                        Text("Spoken language", Modifier.weight(1f))
                        Text(if (englishOnly) "English (this model)" else VoiceConfig.languageName(cfg.language), color = MaterialTheme.colorScheme.primary)
                    }
                    Toggle("Translate into English", cfg.translate, enabled = !englishOnly) { set(cfg.copy(translate = it)) }
                    OutlinedTextField(cfg.prompt, { set(cfg.copy(prompt = it)) }, label = { Text("Words to expect (subject terms, names)") },
                        modifier = Modifier.fillMaxWidth(), minLines = 2)
                    Text("For example: Pythagoras, integration, photosynthesis. Helps spelling; keep it short.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            SectionTitle("When a phrase ends")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Labeled("Pause that ends a phrase: ${"%.1f".format(cfg.pauseMs / 1000f)} s")
                    Slider(cfg.pauseMs.toFloat(), { set(cfg.copy(pauseMs = (it / 100).roundToInt() * 100)) }, valueRange = 400f..3000f)
                    Labeled("Longest phrase: ${cfg.maxPhraseSeconds} s")
                    Slider(cfg.maxPhraseSeconds.toFloat(), { set(cfg.copy(maxPhraseSeconds = it.roundToInt())) }, valueRange = 5f..30f)
                    Labeled("Microphone sensitivity: ${cfg.sensitivityDb.roundToInt()} dB above background")
                    Slider(cfg.sensitivityDb, { set(cfg.copy(sensitivityDb = it.roundToInt().toFloat())) }, valueRange = 3f..20f)
                    Text("Lower numbers pick up quieter speech, and more noise.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Toggle("Skip silence inside phrases (Silero voice detector)", cfg.vad) { set(cfg.copy(vad = it)) }
                    if (cfg.vad) {
                        if (!app.models.vadFile.isFile) Text("The 1 MB voice detector downloads with the next model; until then this is ignored.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        Labeled("Voice detector threshold: ${"%.2f".format(cfg.vadThreshold)}")
                        Slider(cfg.vadThreshold, { set(cfg.copy(vadThreshold = (it * 20).roundToInt() / 20f)) }, valueRange = 0.1f..0.9f)
                    }
                }
            }

            SectionTitle("Accuracy and speed")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Labeled(if (cfg.beamSize <= 1) "Decoding: greedy (fastest)" else "Decoding: beam search, ${cfg.beamSize} beams")
                    Slider(cfg.beamSize.toFloat(), { set(cfg.copy(beamSize = it.roundToInt())) }, valueRange = 1f..8f, steps = 6)
                    Labeled("Candidates when retrying: ${cfg.bestOf}")
                    Slider(cfg.bestOf.toFloat(), { set(cfg.copy(bestOf = it.roundToInt())) }, valueRange = 1f..5f, steps = 3)
                    Labeled("Temperature: ${"%.1f".format(cfg.temperature)}")
                    Slider(cfg.temperature, { set(cfg.copy(temperature = (it * 10).roundToInt() / 10f)) }, valueRange = 0f..1f)
                    Labeled(if (cfg.temperatureInc == 0f) "Retry when unsure: off" else "Retry when unsure: +${"%.1f".format(cfg.temperatureInc)} each time")
                    Slider(cfg.temperatureInc, { set(cfg.copy(temperatureInc = (it * 10).roundToInt() / 10f)) }, valueRange = 0f..0.4f)
                    Labeled("Silence confidence: ${"%.2f".format(cfg.noSpeechThreshold)}")
                    Slider(cfg.noSpeechThreshold, { set(cfg.copy(noSpeechThreshold = (it * 20).roundToInt() / 20f)) }, valueRange = 0.2f..0.95f)
                    val cores = Runtime.getRuntime().availableProcessors()
                    Labeled(if (cfg.threads == 0) "Processor threads: automatic (${WhisperEngine.defaultThreads()})" else "Processor threads: ${cfg.threads}")
                    Slider(cfg.threads.toFloat(), { set(cfg.copy(threads = it.roundToInt())) }, valueRange = 0f..cores.toFloat(), steps = (cores - 1).coerceAtLeast(0))
                    Toggle("Leave out sounds like [music] or (coughs)", cfg.suppressNonSpeech) { set(cfg.copy(suppressNonSpeech = it)) }
                    Toggle("Fast mode for short phrases", cfg.fastMode) { set(cfg.copy(fastMode = it)) }
                    Toggle("Fast attention maths (turn off if text is garbled)", cfg.flashAttention) { app.whisper.release(); set(cfg.copy(flashAttention = it)) }
                    Toggle("Keep the model loaded between dictations", cfg.keepLoaded) { if (!it) app.whisper.release(); set(cfg.copy(keepLoaded = it)) }
                    Toggle("Beep in the card assistant when it is ready for the answer", cfg.speakBack) { set(cfg.copy(speakBack = it)) }
                    var keepAudio by remember { mutableStateOf(app.prefs.keepDictationAudio) }
                    Toggle("Keep a recording of note dictation, to write it out again later", keepAudio) { keepAudio = it; app.prefs.keepDictationAudio = it }
                    TextButton(onClick = { set(VoiceConfig(engine = cfg.engine, model = cfg.model)) }) { Text("Reset to recommended") }
                }
            }

            SectionTitle("Try it")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MicButton(testMic, { vm.toast(it) }) { test = (test + " " + it).trim() }
                        Text(testMic.partial.ifBlank { "Tap the microphone and speak" }, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        if (test.isNotEmpty()) TextButton(onClick = { test = "" }) { Text("Clear") }
                    }
                    if (testMic.listening) {
                        LinearProgressIndicator(progress = { testMic.level }, modifier = Modifier.fillMaxWidth())
                        Text(when {
                            testMic.mic.isNotBlank() -> "Recording from ${testMic.mic}. The bar should jump when you speak."
                            else -> "The bar should jump when you speak."
                        }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (test.isNotEmpty()) Text(test, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge)
                    testMic.lastPhrase?.let { p ->
                        val speech = p.audioMs / 1000f; val took = p.writeMs / 1000f
                        Text("Last phrase: ${"%.1f".format(speech)} s of speech, written in ${"%.1f".format(took)} s" +
                            (p.dropped?.let { ". Nothing written: $it." } ?: "."),
                            Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
                        if (took > speech * 1.5f && took > 2f) Text(
                            "Slower than you speak. Choose a smaller model (Base, or an English only one for English), or turn on Fast mode below.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    val info = remember { app.whisper.systemInfo() }
                    if (info.isNotBlank()) Text(info, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Gap(48)
        }
    }

    if (pickLanguage) {
        var q by remember { mutableStateOf("") }
        val options = remember(q) { (listOf("auto") + VoiceConfig.languages.sortedBy { VoiceConfig.languageName(it) })
            .filter { q.isBlank() || VoiceConfig.languageName(it).contains(q, true) } }
        AlertDialog(
            onDismissRequest = { pickLanguage = false },
            title = { Text("Spoken language") },
            text = {
                Column {
                    OutlinedTextField(q, { q = it }, label = { Text("Search") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    LazyColumn(Modifier.heightIn(max = 380.dp)) {
                        items(options) { code ->
                            Text(VoiceConfig.languageName(code), Modifier.fillMaxWidth().clickable { set(VoiceConfig.load(app.prefs).copy(language = code)); pickLanguage = false }
                                .padding(vertical = 10.dp), color = if (code == cfg.language) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickLanguage = false }) { Text("Close") } },
        )
    }
}

@Composable
private fun Labeled(text: String) = Text(text, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge)

@Composable
private fun Toggle(label: String, value: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!value) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        Switch(value, onChange, enabled = enabled)
    }
}
