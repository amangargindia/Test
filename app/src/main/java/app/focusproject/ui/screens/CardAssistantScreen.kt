package app.focusproject.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Card
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFloatingActionButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.FocusApp
import app.focusproject.data.Card as FlashCard
import app.focusproject.notes.ModelSetupDialog
import app.focusproject.notes.dictationBlocker
import app.focusproject.notes.speechInput
import app.focusproject.study.CardAssistant
import app.focusproject.study.CardMaker
import app.focusproject.study.CardVoice
import app.focusproject.study.Draft
import app.focusproject.study.VoiceCommand
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.Routes
import app.focusproject.ui.SectionTitle
import app.focusproject.ui.backOrHome
import app.focusproject.voice.SpeechListener
import app.focusproject.voice.VoiceConfig
import kotlinx.coroutines.launch

/**
 * Hands-free card making: Whisper listens, each phrase is read as a command ("question ...",
 * "answer ...", "make it reverse", "next card", "undo") and the app answers out loud.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardAssistantScreen(vm: AppViewModel, nav: NavHostController, taskId: String) {
    val context = LocalContext.current
    val app = context.applicationContext as FocusApp
    val scope = rememberCoroutineScope()
    val taskById by vm.taskById.collectAsStateWithLifecycle()
    val task = taskById[taskId]
    val assistant = remember { CardAssistant() }
    var draft by remember { mutableStateOf(Draft()) }
    var status by remember { mutableStateOf("") }
    var level by remember { mutableFloatStateOf(0f) }
    var heard by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf("Tap the microphone, then say \"question\" and your question.") }
    var needModel by remember { mutableStateOf(false) }
    /** Cards made here, newest first; each entry is the front card (its reverse is deleted with it). */
    val made = remember { mutableStateListOf<FlashCard>() }
    val reverses = remember { mutableStateListOf<String>() }

    fun say(text: String?) {
        if (text.isNullOrBlank()) return
        reply = text
        if (VoiceConfig.load(app.prefs).speakBack) app.speaker.say(text, force = true)
    }

    lateinit var stopInput: () -> Unit

    fun run(effects: List<CardAssistant.Effect>) = effects.forEach { e ->
        when (e) {
            is CardAssistant.Effect.Save -> vm.run {
                val cards = vm.repo.createCard(null, e.draft.front, e.draft.back, taskId = taskId, reverse = e.draft.reverse)
                made.add(0, cards.first())
                if (cards.size > 1) reverses.add(cards.first().id)
            }
            CardAssistant.Effect.AddReverseToLast -> made.firstOrNull()?.let { last ->
                vm.run { vm.repo.addReverse(last.id); reverses.add(last.id) }
            }
            CardAssistant.Effect.DeleteLast -> made.firstOrNull()?.let { last ->
                made.removeAt(0); reverses.remove(last.id)
                vm.run { vm.repo.deleteCard(last.id) }
            }
            CardAssistant.Effect.StopListening -> stopInput()
            is CardAssistant.Effect.MakeCards -> {
                val drafts = CardMaker.make(e.text)
                if (drafts.isEmpty()) say("I could not find facts to turn into cards. Try: osmosis is the movement of water.")
                else scope.launch {
                    drafts.forEach { d -> runCatching { vm.repo.createCard(null, d.front, d.back, taskId = taskId) }.getOrNull()?.let { made.add(0, it.first()) } }
                    say("Made ${drafts.size} card${if (drafts.size == 1) "" else "s"}")
                }
            }
        }
    }

    val input = remember {
        speechInput(app, object : SpeechListener {
            override fun onStatus(s: String) { status = s; if (s.isEmpty()) level = 0f }
            override fun onLevel(l: Float) { level = l }
            override fun onFinal(text: String) {
                heard = text
                val says = mutableListOf<String>()
                CardVoice.parse(text).forEach { cmd ->
                    val r = assistant.apply(cmd)
                    r.say?.let { says += it }
                    run(r.effects)
                }
                draft = assistant.draft
                say(says.lastOrNull() ?: when {
                    draft.front.isNotBlank() && draft.back.isBlank() -> "Answer?"
                    draft.complete -> "Got it. Say next card, or make it reverse."
                    else -> null
                })
            }
            override fun onError(message: String) { reply = message }
        }, mute = { app.speaker.isSpeaking() })
    }
    stopInput = { input.stop() }
    DisposableEffect(Unit) { onDispose { input.stop() } }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) { input.start(); say("Ready. Say question.") } else reply = "Allow the microphone to use the assistant"
    }
    val listening = status.isNotEmpty()
    val toggle: () -> Unit = {
        val blocker = dictationBlocker(app)
        when {
            listening -> input.stop()
            blocker == "model" -> needModel = true
            blocker != null -> reply = blocker
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> { input.start(); say("Ready. Say question.") }
            else -> permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Column { Text("Card assistant"); task?.let { Text(it.title, style = MaterialTheme.typography.bodySmall) } } },
                navigationIcon = { IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
            )
        },
        floatingActionButton = {
            LargeFloatingActionButton(onClick = toggle,
                containerColor = if (listening) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer) {
                Icon(if (listening) Icons.Outlined.MicOff else Icons.Outlined.Mic, if (listening) "Stop listening" else "Start listening", Modifier.size(36.dp))
            }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 8.dp, 16.dp, 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(when (status) { "listening" -> "Listening"; "writing" -> "Writing down what you said"; else -> "Not listening" },
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Gap(6)
                        LinearProgressIndicator(progress = { if (listening) level.coerceIn(0f, 1f) else 0f }, Modifier.fillMaxWidth())
                        Gap(10)
                        Text(reply, style = MaterialTheme.typography.titleMedium)
                        if (heard.isNotBlank()) { Gap(6); Text("Heard: \"$heard\"", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        SectionTitle("Card in progress")
                        OutlinedTextField(draft.front, { draft = draft.copy(front = it); assistant.edit(draft) }, Modifier.fillMaxWidth(), label = { Text("Question") })
                        Gap(8)
                        OutlinedTextField(draft.back, { draft = draft.copy(back = it); assistant.edit(draft) }, Modifier.fillMaxWidth(), label = { Text("Answer") })
                        Gap(8)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FilterChip(draft.reverse, { draft = draft.copy(reverse = !draft.reverse); assistant.edit(draft) },
                                label = { Text("Reverse card too") }, leadingIcon = { Icon(Icons.Outlined.SwapHoriz, null) })
                            HGap()
                            TextButton(onClick = { val r = assistant.apply(VoiceCommand.Save); run(r.effects); draft = assistant.draft; say(r.say) },
                                enabled = draft.complete) { Text("Save card") }
                        }
                    }
                }
            }
            if (made.isNotEmpty()) item { SectionTitle("Made now (${made.size})") }
            items(made, key = { it.id }) { c ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.front, style = MaterialTheme.typography.bodyLarge)
                            Text(c.back, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (c.id in reverses) Text("With reverse card", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { nav.navigate(Routes.card(null, c.id)) }) { Icon(Icons.Outlined.Edit, "Edit card") }
                        IconButton(onClick = { made.remove(c); reverses.remove(c.id); vm.run { vm.repo.deleteCard(c.id) } }) { Icon(Icons.Outlined.Delete, "Delete card") }
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SectionTitle("What you can say")
                        listOf(
                            "\"Question: what is osmosis?\"" to "starts a card",
                            "\"Answer: movement of water across a membrane\"" to "fills the back",
                            "\"Make it reverse\"" to "also asks the answer and expects the question",
                            "\"Next card\" or \"save\"" to "saves and starts the next one",
                            "\"Undo\" / \"scratch that\"" to "clears the last side, or removes the last card",
                            "\"Read it back\"" to "reads the card in progress",
                            "Speak facts, then \"make cards from that\"" to "turns sentences like \"X is Y\" into cards",
                            "\"Stop\" or \"I'm done\"" to "saves and stops listening",
                        ).forEach { (p, what) ->
                            Text(p, style = MaterialTheme.typography.bodyMedium)
                            Text(what, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Gap(4)
                        OutlinedButton(onClick = { nav.navigate(Routes.VOICE) }) { Text("Voice settings") }
                    }
                }
            }
        }
    }
    if (needModel) ModelSetupDialog(app, onDismiss = { needModel = false }, onReady = { needModel = false; toggle() })
}
