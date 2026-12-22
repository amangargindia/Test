package app.focusproject.ui.screens

import app.focusproject.data.unlessCancelled
import app.focusproject.ui.DeleteIcon
import app.focusproject.ui.MarkdownView
import app.focusproject.ui.ConfirmDelete
import androidx.compose.foundation.layout.Spacer

import androidx.compose.material3.OutlinedCard

import androidx.compose.material3.Button

import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable

import androidx.compose.material.icons.outlined.AutoAwesome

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
import app.focusproject.ui.OutlinedTextField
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
import app.focusproject.voice.PhraseInfo
import android.media.AudioManager
import android.media.ToneGenerator
import app.focusproject.study.CardAssistant
import app.focusproject.study.AiSettings
import app.focusproject.study.CardMaker
import app.focusproject.study.CardWriter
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
    val ai = remember { AiSettings(app) }
    /** Cards written from free speech, waiting for the user to check them. Nothing is saved until they do. */
    val pending = remember { mutableStateListOf<Draft>() }
    var writing by remember { mutableStateOf(false) }

    var mic by remember { mutableStateOf("") }
    var timing by remember { mutableStateOf("") }
    val beep = remember { runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 60) }.getOrNull() }
    DisposableEffect(Unit) { onDispose { beep?.release() } }

    /**
     * The assistant's reply is flashed across the whole screen for a moment (a tick for saved, a
     * cross for a problem) instead of spoken: speaking closed the microphone while it talked.
     */
    var flash by remember { mutableStateOf<Flash?>(null) }
    fun say(text: String?) {
        if (text.isNullOrBlank()) return
        reply = text
        flash = Flash(Flash.kindOf(text), text)
    }

    /**
     * A prompt the user hears after every phrase ("Answer?"). Speaking it would close the
     * microphone for a second or two just when the next words come, so it is shown and a short
     * tone plays instead.
     */
    fun prompt(text: String) {
        reply = text
        if (VoiceConfig.load(app.prefs).speakBack) beep?.startTone(ToneGenerator.TONE_PROP_BEEP, 90)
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
                if (ai.ready) {
                    writing = true
                    scope.launch {
                        runCatching { CardWriter(ai).write(e.text, task?.title) }.unlessCancelled()
                            .onSuccess { cards ->
                                pending.addAll(cards)
                                say("I wrote ${cards.size} card${if (cards.size == 1) "" else "s"}. Check them, then say save all.")
                            }
                            .onFailure { err ->
                                val local = CardMaker.make(e.text)
                                pending.addAll(local)
                                say("The AI writer did not work. ${err.message}." +
                                    if (local.isEmpty()) "" else " I made ${local.size} simple card${if (local.size == 1) "" else "s"} instead, check them.")
                            }
                        writing = false
                    }
                } else {
                    val drafts = CardMaker.make(e.text)
                    if (drafts.isEmpty()) say("I could not find facts to turn into cards. Try: osmosis is the movement of water. " +
                        "For messy notes, set up the AI card writer.")
                    else { pending.addAll(drafts); say("${drafts.size} card${if (drafts.size == 1) "" else "s"} ready. Check them, then say save all.") }
                }
            }
        }
    }

    fun savePending() {
        val all = pending.toList(); pending.clear()
        scope.launch {
            all.forEach { d ->
                runCatching { vm.repo.createCard(null, d.front, d.back, taskId = taskId, reverse = d.reverse) }.unlessCancelled().getOrNull()?.let {
                    made.add(0, it.first()); if (it.size > 1) reverses.add(it.first().id)
                }
            }
            say("Saved ${all.size} card${if (all.size == 1) "" else "s"}")
        }
    }

    fun tidy() {
        val d = draft
        writing = true
        scope.launch {
            runCatching { CardWriter(ai).write("Question: ${d.front}\nAnswer: ${d.back}", task?.title) }.unlessCancelled()
                .onSuccess { cards ->
                    val first = cards.first()
                    draft = first.copy(reverse = d.reverse || first.reverse); assistant.edit(draft)
                    pending.addAll(cards.drop(1))
                    say(if (cards.size > 1) "Tidied. ${cards.size - 1} more card${if (cards.size == 2) "" else "s"} to check below." else "Tidied")
                }
                .onFailure { say("The AI writer did not work. ${it.message}") }
            writing = false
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
                    if (pending.isNotEmpty() && assistant.draft.empty && (cmd == VoiceCommand.Save || cmd == VoiceCommand.Stop)) {
                        savePending(); if (cmd == VoiceCommand.Stop) stopInput(); return@forEach
                    }
                    val r = assistant.apply(cmd)
                    r.say?.let { says += it }
                    run(r.effects)
                }
                draft = assistant.draft
                val routine = setOf("Answer?", "Question?")
                val last = says.lastOrNull()
                when {
                    last != null && last !in routine -> say(last)
                    last != null -> prompt(last)
                    draft.front.isNotBlank() && draft.back.isBlank() -> prompt("Answer?")
                    draft.complete -> prompt("Got it. Say next card, or make it reverse.")
                }
            }
            override fun onMic(name: String) { mic = name }
            override fun onPhrase(info: PhraseInfo) {
                timing = "${"%.1f".format(info.audioMs / 1000f)} s of speech written in ${"%.1f".format(info.writeMs / 1000f)} s" +
                    (info.dropped?.let { " (dropped: $it)" } ?: "")
            }
            override fun onError(message: String) { reply = message }
        }, mute = { app.speaker.isAudible() }, hint = CardVoice.WHISPER_HINT)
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
                        if (listening && (mic.isNotBlank() || timing.isNotBlank())) {
                            Gap(4)
                            Text(listOf(mic, timing).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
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
                        if (ai.ready) TextButton(onClick = { tidy() }, enabled = !draft.empty && !writing) {
                            Icon(Icons.Outlined.AutoAwesome, null); HGap(6); Text("Tidy with AI")
                        }
                        if (writing) { Gap(4); LinearProgressIndicator(Modifier.fillMaxWidth()); Text("The AI is writing", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
            if (pending.isNotEmpty()) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            SectionTitle("Check these (${pending.size})")
                            Text("Not saved yet. Edit, drop or keep each one.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { pending.clear(); say("Dropped them") }) { Text("Drop all") }
                        Button(onClick = { savePending() }) { Text("Save all") }
                    }
                }
                items(pending.size) { i ->
                    val d = pending[i]
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(start = 16.dp, top = 12.dp, end = 4.dp, bottom = 4.dp)) {
                            MarkdownView(d.front, textStyle = MaterialTheme.typography.bodyLarge)
                            Gap(4)
                            MarkdownView(d.back, textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                FilterChip(d.reverse, { pending[i] = d.copy(reverse = !d.reverse) }, label = { Text("Reverse too") },
                                    leadingIcon = { Icon(Icons.Outlined.SwapHoriz, null) })
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = {
                                    // Move it up into the card in progress to change the words.
                                    if (!draft.empty) pending.add(draft)
                                    pending.removeAt(i); draft = d; assistant.edit(d)
                                }) { Icon(Icons.Outlined.Edit, "Edit this card") }
                                DeleteIcon("this suggested card", d.front.take(120), label = "Drop this card") { pending.remove(d); vm.run { vm.app.trashBox.draftCard(d.front, d.back, taskId) } }
                                IconButton(onClick = {
                                    pending.removeAt(i)
                                    vm.run { vm.repo.createCard(null, d.front, d.back, taskId = taskId, reverse = d.reverse).let { made.add(0, it.first()); if (it.size > 1) reverses.add(it.first().id) } }
                                }) { Icon(Icons.Outlined.Check, "Save this card") }
                            }
                        }
                    }
                }
            }
            if (made.isNotEmpty()) item { SectionTitle("Made now (${made.size})") }
            items(made, key = { it.id }) { c ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            MarkdownView(c.front, textStyle = MaterialTheme.typography.bodyLarge)
                            MarkdownView(c.back, textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                            if (c.id in reverses) Text("With reverse card", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { nav.navigate(Routes.card(null, c.id)) }) { Icon(Icons.Outlined.Edit, "Edit card") }
                        var confirm by remember { mutableStateOf(false) }
                        if (confirm) ConfirmDelete("this card", c.front.take(120), onDismiss = { confirm = false }) { made.remove(c); reverses.remove(c.id); vm.run { vm.repo.deleteCard(c.id) } }
                        IconButton(onClick = { confirm = true }) { Icon(Icons.Outlined.Delete, "Delete card") }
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
                            "\"Undo\" / \"scratch that\"" to "clears the side you are saying (saved cards are kept)",
                            "\"Remove card\"" to "deletes the card being made, or else the last saved card (it goes to the recycle bin)",
                            "\"Read it back\"" to "shows the card in progress in large text",
                            "Speak freely, then \"make cards from that\"" to (if (ai.ready) "the AI writes cards in your style for you to check" else "turns sentences like \"X is Y\" into cards; set up the AI writer for messy notes"),
                            "\"Save all\"" to "keeps the cards waiting to be checked",
                            "\"Stop\" or \"I'm done\"" to "saves and stops listening",
                        ).forEach { (p, what) ->
                            Text(p, style = MaterialTheme.typography.bodyMedium)
                            Text(what, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Gap(4)
                        Row {
                            OutlinedButton(onClick = { nav.navigate(Routes.VOICE) }) { Text("Voice settings") }
                            HGap()
                            OutlinedButton(onClick = { nav.navigate(Routes.AI_CARDS) }) { Text("AI card writer") }
                        }
                    }
                }
            }
        }
    }
    FlashOverlay(flash) { flash = null }
    if (needModel) ModelSetupDialog(app, onDismiss = { needModel = false }, onReady = { needModel = false; toggle() })
}

/** A short full-screen message: what the assistant would have said aloud. */
data class Flash(val kind: Kind, val text: String, val at: Long = System.nanoTime()) {
    enum class Kind { OK, NO, INFO }
    companion object {
        private val ok = listOf("saved", "reverse card added", "card removed", "last saved card removed", "tidied", "i wrote", "ready", "cleared", "dropped", "making cards", "reverse card too")
        private val no = listOf("nothing", "no card", "make a card first", "did not work", "could not", "say the answer first", "say what the cards", "allow")
        fun kindOf(text: String): Kind {
            val t = text.lowercase()
            return when {
                no.any { t.startsWith(it) } || listOf("did not work", "could not", "first").any { it in t } -> Kind.NO
                ok.any { t.startsWith(it) } || t.contains(" ready") -> Kind.OK
                else -> Kind.INFO
            }
        }
        /** Long enough to read: about a second and a half, longer for long text, at most four seconds. */
        fun showMs(text: String): Long = (1300L + text.length * 35L).coerceAtMost(4000L)
    }
}

@Composable
fun FlashOverlay(flash: Flash?, onDone: () -> Unit) {
    var shown by remember { mutableStateOf<Flash?>(null) }
    androidx.compose.runtime.LaunchedEffect(flash) {
        if (flash == null) return@LaunchedEffect
        shown = flash
        kotlinx.coroutines.delay(Flash.showMs(flash.text))
        shown = null
        kotlinx.coroutines.delay(250)
        onDone()
    }
    androidx.compose.animation.AnimatedVisibility(shown != null,
        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(120)) +
            androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(160), initialScale = 0.85f),
        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(220))) {
        val f = shown ?: flash ?: return@AnimatedVisibility
        val scheme = MaterialTheme.colorScheme
        val (bg, fg) = when (f.kind) {
            Flash.Kind.OK -> scheme.primaryContainer to scheme.onPrimaryContainer
            Flash.Kind.NO -> scheme.errorContainer to scheme.onErrorContainer
            Flash.Kind.INFO -> scheme.surfaceContainerHighest to scheme.onSurface
        }
        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(bg.copy(alpha = 0.96f))
            .clickable(interactionSource = null, indication = null) { shown = null; onDone() }
            .padding(32.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                when (f.kind) {
                    Flash.Kind.OK -> Icon(Icons.Outlined.CheckCircle, "Done", Modifier.size(120.dp), tint = fg)
                    Flash.Kind.NO -> Icon(Icons.Outlined.Cancel, "Not done", Modifier.size(120.dp), tint = fg)
                    Flash.Kind.INFO -> {}
                }
                Gap(20)
                Text(f.text, style = if (f.text.length < 40) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineSmall,
                    color = fg, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}
