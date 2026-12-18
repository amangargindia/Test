package app.focusproject.notes

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.focusproject.FocusApp
import app.focusproject.voice.AndroidInput
import app.focusproject.voice.DownloadState
import app.focusproject.voice.SpeechInput
import app.focusproject.voice.SpeechListener
import app.focusproject.voice.VoiceConfig
import app.focusproject.voice.WhisperInput
import app.focusproject.voice.PhraseInfo
import app.focusproject.voice.WhisperModels

/** State of a dictation button: [partial] is shown while a phrase is heard or written. */
class DictationState {
    var listening by mutableStateOf(false)
    var partial by mutableStateOf("")
    /** "listening", "writing" or "". */
    var status by mutableStateOf("")
    var level by mutableFloatStateOf(0f)
    /** The microphone in use and the latest phrase's timing, for the test in Voice settings. */
    var mic by mutableStateOf("")
    var lastPhrase by mutableStateOf<PhraseInfo?>(null)
    /** Stop was tapped: the microphone is off and only words already heard are still being written. */
    var stopping by mutableStateOf(false)
}

/**
 * Creates the speech input chosen in Voice settings. [hint] is put before the user's own Whisper
 * prompt, so words the screen expects (such as "question" and "answer") are heard as such.
 */
fun speechInput(app: FocusApp, listener: SpeechListener, mute: () -> Boolean = { false }, hint: String = "", recordTo: (() -> java.io.File?)? = null): SpeechInput {
    val cfg = VoiceConfig.load(app.prefs)
    return if (cfg.engine == VoiceConfig.ENGINE_ANDROID) AndroidInput(app, listener)
    else WhisperInput(app, app.whisper, {
        VoiceConfig.load(app.prefs).let { c -> if (hint.isBlank()) c else c.copy(prompt = listOf(hint, c.prompt).filter { it.isNotBlank() }.joinToString(" ")) }
    }, listener, mute, recordTo)
}

/** Null if dictation can start, else what is missing: "model" (no Whisper model) or a message. */
fun dictationBlocker(app: FocusApp): String? {
    val cfg = VoiceConfig.load(app.prefs)
    if (cfg.engine == VoiceConfig.ENGINE_ANDROID) return null
    app.whisper.unsupportedReason?.let { return it }
    val m = WhisperModels.byId(cfg.model)
    return if (m == null || !app.models.installed(m)) "model" else null
}

/**
 * A microphone button. Tap to start dictating, tap again to stop. Each finished phrase goes to [onText].
 * Uses Whisper on the phone unless Voice settings say otherwise.
 */
@Composable
fun MicButton(state: DictationState, onError: (String) -> Unit, autoStart: Boolean = false, recordTo: (() -> java.io.File?)? = null, onText: (String) -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as FocusApp
    val textCallback by rememberUpdatedState(onText)
    val errorCallback by rememberUpdatedState(onError)
    var needModel by remember { mutableStateOf(false) }
    val input = remember {
        speechInput(app, object : SpeechListener {
            override fun onStatus(status: String) {
                state.status = status
                state.partial = when (status) { "writing" -> "Writing..."; "listening" -> "Listening..."; else -> "" }
                state.listening = status.isNotEmpty()
                if (status.isEmpty()) state.stopping = false
            }
            override fun onLevel(level: Float) { state.level = level }
            override fun onPartial(text: String) { state.partial = text }
            override fun onMic(name: String) { state.mic = name }
            override fun onPhrase(info: PhraseInfo) { state.lastPhrase = info }
            override fun onFinal(text: String) { textCallback(text) }
            override fun onError(message: String) { errorCallback(message) }
        }, recordTo = recordTo)
    }
    DisposableEffect(Unit) { onDispose { input.stop() } }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) input.start() else errorCallback("Allow the microphone to dictate")
    }
    val toggle = {
        val blocker = dictationBlocker(app)
        when {
            // First tap: the mic goes off at once, words already heard are still written.
            // Second tap while they are written: drop them.
            state.listening -> { state.stopping = true; input.stop() }
            blocker == "model" -> needModel = true
            blocker != null -> errorCallback(blocker)
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> input.start()
            else -> permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    // Opened from the voice note widget: start listening straight away.
    androidx.compose.runtime.LaunchedEffect(Unit) { if (autoStart && !state.listening) toggle() }
    if (state.stopping) androidx.compose.foundation.layout.Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
        androidx.compose.material3.CircularProgressIndicator(Modifier.size(40.dp), strokeWidth = 2.dp)
        IconButton(onClick = toggle) { Icon(Icons.Outlined.Close, "Writing the last words. Tap to drop them") }
    } else if (state.listening) FilledTonalIconButton(onClick = toggle,
        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Icon(Icons.Outlined.MicOff, "Stop dictation", tint = MaterialTheme.colorScheme.onErrorContainer)
    } else IconButton(onClick = toggle) { Icon(Icons.Outlined.Mic, "Dictate") }

    if (needModel) ModelSetupDialog(app, onDismiss = { needModel = false }, onReady = { needModel = false; toggle() })
}

/** Offers the recommended Whisper model, shows download progress, and selects it when done. */
@Composable
fun ModelSetupDialog(app: FocusApp, onDismiss: () -> Unit, onReady: () -> Unit) {
    val download by app.models.state.collectAsState()
    val changed by app.models.changed.collectAsState()
    val cfg = remember(changed) { VoiceConfig.load(app.prefs) }
    val installed = remember(changed) { app.models.installedModels() }
    val recommended = WhisperModels.byId(WhisperModels.RECOMMENDED)!!
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set up Whisper") },
        text = {
            Column {
                Text("Speech is turned into text on this phone by Whisper. It needs a speech model once; after that it works offline.",
                    style = MaterialTheme.typography.bodyMedium)
                if (installed.isNotEmpty() && cfg.model !in installed.map { it.id }) {
                    Text("Downloaded: ${installed.joinToString { it.label }}", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
                }
                when (val d = download) {
                    is DownloadState.Running -> {
                        val frac = if (d.total > 0) d.done.toFloat() / d.total else 0f
                        Text("Downloading ${WhisperModels.byId(d.id)?.label ?: d.id}: ${d.done / 1_000_000} of ${d.total / 1_000_000} MB",
                            Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall)
                        LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    }
                    is DownloadState.Failed -> Text("Download failed: ${d.message}", Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                    DownloadState.Idle -> Text("Recommended: ${recommended.label}, ${recommended.sizeMb} MB. More models and every setting are in Settings, Voice typing.",
                        Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            val first = installed.firstOrNull()
            if (first != null) TextButton(onClick = { VoiceConfig.save(app.prefs, cfg.copy(model = first.id, engine = VoiceConfig.ENGINE_WHISPER)); onReady() }) {
                Text("Use ${first.label}")
            } else if (download !is DownloadState.Running) TextButton(onClick = {
                app.models.download(recommended) {
                    VoiceConfig.save(app.prefs, VoiceConfig.load(app.prefs).copy(model = recommended.id, engine = VoiceConfig.ENGINE_WHISPER))
                }
            }) { Text("Download ${recommended.sizeMb} MB") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (download is DownloadState.Running) "Hide" else "Not now") } },
    )
}

/** Inserts dictated [phrase] into [text] at [cursor], with sensible spacing. Returns the new text and cursor. */
fun insertPhrase(text: String, cursor: Int, phrase: String): Pair<String, Int> {
    val at = cursor.coerceIn(0, text.length)
    val before = text.substring(0, at)
    val needsSpace = before.isNotEmpty() && !before.last().isWhitespace()
    val capitalise = before.isBlank() || before.trimEnd().lastOrNull() in listOf('.', '!', '?', '\n') || before.endsWith("\n")
    val p = (if (capitalise) phrase.replaceFirstChar { it.uppercase() } else phrase)
    val insert = (if (needsSpace) " " else "") + p
    return (before + insert + text.substring(at)) to (at + insert.length)
}
