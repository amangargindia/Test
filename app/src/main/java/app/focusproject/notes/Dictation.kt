package app.focusproject.notes

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/**
 * Speech to text with Android's own recogniser. On phones that have it, recognition runs on the
 * device (offline, nothing leaves the phone). Dictation keeps listening across pauses until
 * stopped, inserting each finished phrase.
 */
class Dictation(
    private val context: Context,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
    private val onListening: (Boolean) -> Unit,
    private val onError: (String) -> Unit,
) {
    private var recognizer: SpeechRecognizer? = null
    private var active = false

    val available: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context) ||
        (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context))

    fun start() {
        if (active) return
        active = true
        onListening(true)
        listen()
    }

    fun stop() {
        active = false
        recognizer?.stopListening()
        recognizer?.destroy()
        recognizer = null
        onPartial("")
        onListening(false)
    }

    private fun create(): SpeechRecognizer =
        if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context))
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        else SpeechRecognizer.createSpeechRecognizer(context)

    private fun listen() {
        val r = recognizer ?: create().also { recognizer = it }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onPartialResults(partial: Bundle?) {
                partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onPartial)
            }
            override fun onResults(results: Bundle?) {
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(onFinal)
                onPartial("")
                if (active) listen()
            }
            override fun onError(error: Int) {
                when (error) {
                    // Silence or nothing understood: keep listening.
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> if (active) listen()
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> if (active) { recognizer?.destroy(); recognizer = null; listen() }
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> { onError("Microphone permission is needed"); stop() }
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> {
                        onError("Speech recognition needs a connection on this phone. Download an offline speech pack in Android settings to dictate offline.")
                        stop()
                    }
                    else -> { onError("Speech recognition stopped (code $error)"); stop() }
                }
            }
        })
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
            if (Build.VERSION.SDK_INT >= 33) putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
        })
    }
}

/** State of a dictation button: [partial] is the phrase being heard right now. */
class DictationState { var listening by mutableStateOf(false); var partial by mutableStateOf("") }

/**
 * A microphone button. Tap to start dictating, tap again to stop. Each finished phrase goes to [onText].
 */
@Composable
fun MicButton(state: DictationState, onError: (String) -> Unit, onText: (String) -> Unit) {
    val context = LocalContext.current
    val textCallback by rememberUpdatedState(onText)
    val errorCallback by rememberUpdatedState(onError)
    val dictation = remember {
        Dictation(context, onPartial = { state.partial = it }, onFinal = { textCallback(it) },
            onListening = { state.listening = it }, onError = { errorCallback(it) })
    }
    DisposableEffect(Unit) { onDispose { dictation.stop() } }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) dictation.start() else errorCallback("Allow the microphone to dictate")
    }
    val toggle = {
        when {
            state.listening -> dictation.stop()
            !dictation.available -> errorCallback("This phone has no speech recognition service")
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> dictation.start()
            else -> permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    if (state.listening) FilledTonalIconButton(onClick = toggle,
        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Icon(Icons.Outlined.MicOff, "Stop dictation", tint = MaterialTheme.colorScheme.onErrorContainer)
    } else IconButton(onClick = toggle) { Icon(Icons.Outlined.Mic, "Dictate") }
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
