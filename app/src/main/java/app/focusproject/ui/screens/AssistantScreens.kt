package app.focusproject.ui.screens

import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.saveable.rememberSaveable
import app.focusproject.ui.life.Editor
import app.focusproject.ui.life.Part
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import app.focusproject.data.unlessCancelled
import app.focusproject.ui.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.ai.AiClient
import app.focusproject.ai.AiProviders
import app.focusproject.ai.Assistant
import app.focusproject.ai.AssistantMode
import app.focusproject.study.AiChat
import app.focusproject.study.AiSettings
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.MarkdownView
import app.focusproject.ui.SectionTitle
import app.focusproject.ui.backOrHome
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date
import androidx.compose.foundation.border

private val suggestions = listOf(
    "Check in on my day" to Assistant.CHECK_IN,
    "Analyse my last 30 days" to "Analyse my study over the last 30 days in depth: when, what and how well I focus, break reasons, goals met, and what I should change.",
    "Plan my week" to "Look at my open tasks, dependencies and due dates and plan this week for me, day by day. Ask before changing anything big.",
    "What should I do now?" to "Given the time now and my tasks, what should I work on right now and for how long?",
    "Set up KPIs for me" to "Suggest a few KPIs that fit my project and habits, and create the ones that clearly make sense.",
)

/** The assistant chat. Opens the key pop-up when no AI key is set, and runs the daily check-in once a day. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantScreen(vm: AppViewModel, nav: NavHostController, chatId: String? = null) {
    LaunchedEffect(chatId) { chatId?.let { id -> vm.repo.dao.assistantChat(id)?.let { vm.assistant.open(it) } } }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Assistant") }, navigationIcon = {
            IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        }, actions = { AssistantActions(vm) { nav.navigate(it) } })
    }) { pad -> AssistantBody(vm, Modifier.padding(pad)) { nav.navigate(it) } }
}

/** The assistant as a sheet over any screen: open and close it whenever you like; the chat and what was being typed stay. */
@Composable
fun AssistantSheet(vm: AppViewModel, nav: NavHostController, onClose: () -> Unit) = app.focusproject.ui.Sheet(onClose) {
    val go: (String) -> Unit = { onClose(); nav.navigate(it) }
    Column(Modifier.fillMaxWidth().fillMaxHeight(0.94f)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary); HGap(8)
            Text("Assistant", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            AssistantActions(vm, go)
            IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "Close") }
        }
        AssistantBody(vm, Modifier.weight(1f), go)
    }
}

@Composable
private fun AssistantActions(vm: AppViewModel, go: (String) -> Unit) {
    val session = vm.assistant
    val chats by vm.assistantChats.collectAsStateWithLifecycle()
    var history by remember { mutableStateOf(false) }
    IconButton(onClick = { session.newChat() }) { Icon(Icons.Outlined.Add, "New chat") }
    Box {
        IconButton(onClick = { history = true }) { Icon(Icons.Outlined.History, "Earlier chats") }
        DropdownMenu(history, { history = false }) {
            if (chats.isEmpty()) DropdownMenuItem(text = { Text("No earlier chats") }, onClick = { history = false }, enabled = false)
            chats.take(30).forEach { c ->
        DropdownMenuItem(text = {
            Column {
                Text(c.title.ifBlank { "Chat" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(c.updatedAt)),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }, onClick = { history = false; session.open(c) })
            }
        }
    }
    IconButton(onClick = { go("ai_log") }) { Icon(Icons.AutoMirrored.Outlined.ReceiptLong, "Everything the AI did") }
    IconButton(onClick = { go("ai_settings") }) { Icon(Icons.Outlined.Tune, "Assistant settings") }
    IconButton(onClick = { go("ai_schedules") }) { Icon(Icons.Outlined.Schedule, "Scheduled AI tasks") }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssistantBody(vm: AppViewModel, modifier: Modifier, go: (String) -> Unit) {
    val session = vm.assistant
    val messages by session.messages.collectAsStateWithLifecycle()
    val busy by session.busy.collectAsStateWithLifecycle()
    val status by session.status.collectAsStateWithLifecycle()
    val error by session.error.collectAsStateWithLifecycle()
    val approval by session.approval.collectAsStateWithLifecycle()
    val settings = session.assistant.settings
    val prefs = session.assistant.prefs
    var hasKey by remember { mutableStateOf(settings.key.isNotBlank()) }
    var askKey by remember { mutableStateOf(!hasKey) }
    var input by rememberSaveable { mutableStateOf(session.draft) }; androidx.compose.runtime.SideEffect { session.draft = input }
    val list = rememberLazyListState()

    LaunchedEffect(hasKey) {
        val today = LocalDate.now().toEpochDay()
        if (hasKey && prefs.dailyCheckIn && prefs.lastCheckInDay != today && messages.isEmpty() && !busy) {
            prefs.lastCheckInDay = today
            session.send(Assistant.CHECK_IN)
        }
    }
    LaunchedEffect(messages.size, busy) { if (messages.isNotEmpty()) list.animateScrollToItem(messages.size) }

    run {
        Column(modifier.fillMaxSize().imePadding()) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                if (messages.isEmpty()) item {
                    Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                        Gap(12)
                        Text("Your study assistant", style = MaterialTheme.typography.titleLarge)
                        Gap(4)
                        Text("It knows the app and can see all your data: projects, tasks, sessions, reviews, notes, flashcards and KPIs. " +
                            "Ask for analysis, plans or changes. Everything it does is logged.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Gap(16)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            suggestions.forEach { (label, prompt) -> AssistChip(onClick = { if (hasKey) session.send(prompt) else askKey = true }, label = { Text(label) }) }
                        }
                        if (!hasKey) {
                            Gap(16)
                            Button(onClick = { askKey = true }) { Icon(Icons.Outlined.Key, null); HGap(); Text("Add a free AI key") }
                        }
                    }
                }
                items(renderable(messages)) { m -> MessageItem(m, vm) }
                if (busy) item {
                    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); HGap(12)
                        Text(status ?: "Thinking", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                error?.let { e ->
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                            Column(Modifier.padding(12.dp)) {
                                Text(e, color = MaterialTheme.colorScheme.onErrorContainer)
                                Row {
                                    TextButton(onClick = { session.clearError(); go("ai_settings") }) { Text("Check settings") }
                                    TextButton(onClick = { session.clearError() }) { Text("Dismiss") }
                                }
                            }
                        }
                    }
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(input, { input = it }, Modifier.weight(1f).heightIn(max = 160.dp), placeholder = { Text("Ask or tell it what to do") }, maxLines = 6)
                HGap()
                if (busy) IconButton(onClick = { session.stop() }) { Icon(Icons.Outlined.Stop, "Stop") }
                else IconButton(enabled = input.isNotBlank(), onClick = {
                    if (!hasKey) askKey = true else { session.send(input); input = "" }
                }) { Icon(Icons.AutoMirrored.Outlined.Send, "Send") }
            }
        }
    }

    if (askKey) AiKeyDialog(settings, onDismiss = { askKey = false; prefs.keyPromptDismissedAt = System.currentTimeMillis() }) {
        askKey = false; hasKey = true
    }
    approval?.let { a ->
        AlertDialog(
            onDismissRequest = {},
            icon = { Icon(Icons.Outlined.Edit, null) },
            title = { Text("Allow this change?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(Assistant.label(a.name, a.args), style = MaterialTheme.typography.titleMedium)
                    Gap()
                    Text(pretty(a.args.toString()), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { session.answer(true) }) { Text("Allow") } },
            dismissButton = { TextButton(onClick = { session.answer(false) }) { Text("Decline") } },
        )
    }
}

/** A chat line: the user's words, the assistant's answer, or one tool it ran with its result. */
private sealed class Line {
    data class User(val text: String) : Line()
    data class Answer(val text: String) : Line()
    data class Tool(val name: String, val args: JsonObject, val result: String?) : Line()
}

private fun renderable(messages: List<JsonObject>): List<Line> {
    val results = messages.filter { it.str("role") == "tool" }.associate { (it.str("tool_call_id") ?: "") to (it.str("content") ?: "") }
    return messages.flatMap { m ->
        when (m.str("role")) {
            "user" -> listOf(Line.User(m.str("content").orEmpty()).let { if (it.text == Assistant.CHECK_IN) Line.User("Daily check-in") else it })
            "assistant" -> {
                val tools = (m["tool_calls"] as? JsonArray).orEmpty().mapNotNull { c ->
                    val o = c as? JsonObject ?: return@mapNotNull null
                    val fn = o["function"] as? JsonObject ?: return@mapNotNull null
                    val args = when (val a = fn["arguments"]) {
                        is JsonObject -> a
                        is JsonPrimitive -> runCatching { Json.parseToJsonElement(a.content).jsonObject }.getOrDefault(JsonObject(emptyMap()))
                        else -> JsonObject(emptyMap())
                    }
                    Line.Tool(fn.str("name").orEmpty(), args, results[o.str("id")])
                }
                listOfNotNull(m.str("content")?.takeIf { it.isNotBlank() }?.let { Line.Answer(it) }) + tools
            }
            else -> emptyList()
        }
    }
}

private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull

private fun failed(result: String?): Boolean = result != null && runCatching {
    (Json.parseToJsonElement(result) as? JsonObject)?.get("ok")?.jsonPrimitive?.booleanOrNull == false
}.getOrDefault(false)

private fun pretty(json: String): String = runCatching {
    Json { prettyPrint = true }.encodeToString(kotlinx.serialization.json.JsonElement.serializer(), Json.parseToJsonElement(json))
}.getOrDefault(json)

@Composable
private fun MessageItem(line: Line, vm: AppViewModel) {
    when (line) {
        is Line.User -> Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.End) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.widthIn(max = 320.dp)) {
                Text(line.text, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        is Line.Answer -> MarkdownView(line.text, Modifier.fillMaxWidth().padding(vertical = 6.dp), previews = vm.app.links)
        is Line.Tool -> ToolLine(line.name, line.args, line.result)
    }
}

@Composable
private fun ToolLine(name: String, args: JsonObject, result: String?, write: Boolean? = null, at: Long? = null) {
    var open by remember { mutableStateOf(false) }
    val bad = failed(result)
    val isWrite = write ?: (name !in setOf("remember", "forget") && (name.startsWith("create") || name.startsWith("update") || name.startsWith("delete") ||
        name.startsWith("set") || name.startsWith("add") || name.startsWith("record") || name.startsWith("log_") || name.startsWith("restore") ||
        name.startsWith("start") || name.startsWith("end") || name.startsWith("submit") || name.startsWith("move") || name.startsWith("review") ||
        name.startsWith("edit") || name.startsWith("select") || name.startsWith("activate") || name.startsWith("complete") || name.startsWith("resume") || name == "backup_now"))
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip8().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).clickable { open = !open }.padding(horizontal = 10.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(when { bad -> Icons.Outlined.ErrorOutline; isWrite -> Icons.Outlined.Edit; else -> Icons.Outlined.Search }, null, Modifier.size(16.dp),
                tint = if (bad) MaterialTheme.colorScheme.error else if (isWrite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            HGap(8)
            Text(Assistant.label(name, args), style = MaterialTheme.typography.bodySmall, maxLines = if (open) 4 else 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f), color = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            at?.let { Text(DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (result == null && at == null) { HGap(6); CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp) }
        }
        if (open) {
            Gap(4)
            Text("Input", style = MaterialTheme.typography.labelSmall)
            Text(pretty(args.toString()).take(3000), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
            result?.let {
                Gap(4)
                Text("Result", style = MaterialTheme.typography.labelSmall)
                Text(pretty(it).take(4000), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun Modifier.clip8() = this.clip(RoundedCornerShape(8.dp))

/**
 * Asks for an AI key, suggesting free services and how to get a key from each. [onSaved] runs once a key
 * has been checked against the service and saved.
 */
@Composable
fun AiKeyDialog(settings: AiSettings, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val c = MaterialTheme.colorScheme
    var provider by remember { mutableStateOf(AiProviders.of(settings.baseUrl).takeIf { settings.key.isNotBlank() } ?: AiProviders.GEMINI) }
    var key by remember { mutableStateOf("") } // a secret: not kept with the window
    var testing by remember { mutableStateOf(false) }; var problem by remember { mutableStateOf<String?>(null) }
    fun check() {
        testing = true; problem = null
        val old = Triple(settings.baseUrl, settings.model, settings.key)
        settings.baseUrl = provider.baseUrl; settings.model = provider.model; settings.key = key.trim()
        scope.launch {
            var good = false
            try {
                val err = runCatching { AiChat(settings).complete("Reply with the word OK.", "Test", json = false) }.unlessCancelled().exceptionOrNull()
                good = err == null; if (good) onSaved() else problem = "That did not work: ${err?.message}"
            } finally { testing = false; if (!good) { settings.baseUrl = old.first; settings.model = old.second; settings.key = old.third } } // also when the page goes before the answer comes
        }
    }
    Editor("Connect an AI", { if (!testing) onDismiss() }, ::check, canSave = key.isNotBlank() && !testing, confirm = if (testing) "Checking" else "Save and check", state = key) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            app.focusproject.ui.life.AreaDot(Icons.Outlined.AutoAwesome, c.primary, 52); HGap(14)
            Text("The AI needs a key, a kind of password for an AI service. You can get one for free in about two minutes.", style = MaterialTheme.typography.bodyMedium)
        }
        Part("1. Pick a service")
        AiProviders.all.forEach { p -> val on = p == provider
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(20.dp)).background(if (on) c.primary.copy(alpha = 0.14f) else c.surfaceContainerLow).border(if (on) 2.dp else 0.dp, if (on) c.primary else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(20.dp)).selectable(on, enabled = !testing, role = androidx.compose.ui.semantics.Role.RadioButton) { provider = p; problem = null }.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f)); Text(if (p.free) "Free" else "Paid", style = MaterialTheme.typography.labelLarge)
                    if (on) { HGap(8); Icon(Icons.Outlined.CheckCircle, "Chosen", Modifier.size(20.dp), tint = c.primary) }
                }
                if (on) {
                    Gap(6); Text(p.steps, style = MaterialTheme.typography.bodyMedium); Gap(8)
                    Button(onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(p.keyPage))) } }) { Icon(Icons.Outlined.OpenInNew, null, Modifier.size(16.dp)); HGap(8); Text(if (p.free) "Get a free key" else "Get a key") }
                }
            }
        }
        Part("2. Paste the key")
        androidx.compose.material3.OutlinedTextField(key, { key = it; problem = null }, Modifier.fillMaxWidth().padding(horizontal = 20.dp), label = { Text("Paste the key here") }, singleLine = true, enabled = !testing,
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), leadingIcon = { Icon(Icons.Outlined.Key, null) }, isError = problem != null,
            trailingIcon = if (key.isNotEmpty()) null else ({ TextButton(onClick = { ctx.getSystemService(android.content.ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.let { key = it.toString().trim() } }) { Text("Paste") } }))
        if (testing) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp))
        problem?.let { Text(it, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = c.error) }
        Text("Kept on this phone only, never in backups. Each person (for example a friend using the same app) uses their own key.", Modifier.padding(horizontal = 20.dp, vertical = 10.dp), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        TextButton(enabled = !testing, onClick = onDismiss, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Later") }
        Gap(24)
    }
}

/** Service, key, model, how freely it may act, the daily check-in and what it remembers. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AssistantSettingsScreen(vm: AppViewModel, nav: NavHostController) {
    val a = vm.assistant.assistant
    val settings = a.settings
    val prefs = a.prefs
    var url by remember { mutableStateOf(settings.baseUrl) }
    var model by remember { mutableStateOf(settings.model) }
    var key by remember { mutableStateOf(settings.key) }
    var showKey by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(prefs.mode) }
    var checkIn by remember { mutableStateOf(prefs.dailyCheckIn) }
    var memories by remember { mutableStateOf(prefs.memories) }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var modelMenu by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var keyDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var embed by remember { mutableStateOf(prefs.embedModel) }
    var indexing by remember { mutableStateOf<String?>(null) }
    fun save() { settings.baseUrl = url; settings.model = model; settings.key = key; prefs.mode = mode; prefs.dailyCheckIn = checkIn; prefs.embedModel = embed.trim() }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Assistant settings") }, navigationIcon = {
            IconButton(onClick = { save(); nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        }, actions = { TextButton(onClick = { save(); vm.toast("Saved") }) { Text("Save") } })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            SectionTitle("AI service")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Used by the assistant and the card writer. ${AiProviders.of(url)?.name ?: "Custom service"}" +
                        if (key.isBlank()) ", no key yet." else ".", style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = { keyDialog = true }) { Icon(Icons.Outlined.Key, null); HGap(); Text(if (key.isBlank()) "Add a free key" else "Change service or key") }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiProviders.all.forEach { p -> FilterChip(url.trimEnd('/') == p.baseUrl, { url = p.baseUrl; model = p.model }, label = { Text(p.name) }) }
                    }
                    androidx.compose.material3.OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text("Address") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                    Box {
                        OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), label = { Text("Model") }, singleLine = true)
                        DropdownMenu(modelMenu, { modelMenu = false }) {
                            models.take(200).forEach { m -> DropdownMenuItem(text = { Text(m) }, onClick = { model = m; modelMenu = false }) }
                        }
                    }
                    androidx.compose.material3.OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text("API key") }, singleLine = true,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = { IconButton(onClick = { showKey = !showKey }) { Icon(if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, "Show key") } })
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(enabled = !busy && key.isNotBlank(), onClick = {
                            save(); busy = true; note = null
                            scope.launch {
                                runCatching { AiClient(settings).models() }.unlessCancelled().fold({ models = it; modelMenu = it.isNotEmpty(); note = "${it.size} models" }, { note = it.message })
                                busy = false
                            }
                        }) { Text("Load models") }
                        HGap()
                        OutlinedButton(enabled = !busy && key.isNotBlank(), onClick = {
                            save(); busy = true; note = null
                            scope.launch {
                                note = runCatching { AiChat(settings).complete("Reply with the word OK.", "Test", json = false) }.unlessCancelled().fold({ "Works: $it".take(80) }, { "Did not work. ${it.message}" })
                                busy = false
                            }
                        }) { Text("Test") }
                        if (busy) { HGap(); CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) }
                    }
                    note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }

            SectionTitle("What it may do")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(8.dp)) {
                    AssistantMode.entries.forEach { m ->
                        Row(Modifier.fillMaxWidth().clickable { mode = m }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(mode == m, { mode = m })
                            Column(Modifier.weight(1f)) {
                                Text(m.label, style = MaterialTheme.typography.bodyLarge)
                                Text(m.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Text("It can always read everything. Every tool it runs is in the activity log, every change is also in the app's history, " +
                        "and deleted things stay in the recycle bin.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(8.dp))
                    TextButton(onClick = { nav.navigate("ai_log") }) { Icon(Icons.AutoMirrored.Outlined.ReceiptLong, null); HGap(); Text("Open the activity log") }
                }
            }

            SectionTitle("Daily check-in")
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().clickable { checkIn = !checkIn }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Check in the first time I open it each day")
                        Text("It looks at your day, takes care of the obvious and tells you what to do next.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checkIn, { checkIn = it })
                }
            }

            SectionTitle("Scheduled tasks and daily advice")
            Card(Modifier.fillMaxWidth().clickable { save(); nav.navigate("ai_schedules") }) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Schedule, null); HGap(12)
                    Column(Modifier.weight(1f)) {
                        Text("Scheduled AI tasks")
                        Text("The daily advice notification (08:00 unless you change it) and anything you ask it to do at a set time. They ring as alarms.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            SectionTitle("Search by meaning, in notes and in Life")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Your notes and everything in Life except the vault are cut into passages, so AI search, \"Ask your notes\" and \"Ask your life\" find them by meaning, not only by words. " +
                        "Without an embedding model they are found by words.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(embed, { embed = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Embedding model") },
                        placeholder = { Text(AiProviders.of(url)?.embedModel?.ifBlank { null } ?: "None for this service") })
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(enabled = indexing == null || !indexing!!.endsWith("..."), onClick = {
                            save(); indexing = "Indexing..."
                            scope.launch {
                                // Asked for by hand: a service that said no before is asked again.
                                prefs.embedRefusedAt = 0
                                indexing = app.focusproject.data.quietly("Index") {
                                    val index = app.focusproject.ai.NoteIndex(vm.app); vm.repo.dao.clearNoteChunks()
                                    val n = index.prepare(); vm.app.lifeIndex.prepare()
                                    "Indexed $n notes. " + app.focusproject.ui.life.searchWay(index.vectors.state())
                                } ?: "It did not work. Try again in a while."
                            }
                        }) { Text("Rebuild index") }
                        HGap(12)
                        indexing?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }

            SectionTitle("What it remembers about you")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    if (memories.isEmpty()) Text("Nothing yet. It saves lasting facts you tell it, like exam dates and goals.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    memories.forEach { m ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(m.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            app.focusproject.ui.DeleteIcon("this memory", m.text, label = "Forget") { vm.run { vm.app.trashBox.memory(m); memories = prefs.memories } }
                        }
                    }
                }
            }
            Gap(24)
        }
    }
    if (keyDialog) AiKeyDialog(settings, onDismiss = { keyDialog = false }) {
        keyDialog = false; url = settings.baseUrl; model = settings.model; key = settings.key; vm.toast("Key saved")
    }
}

/** Every tool the assistant ran, newest first: what it read and what it changed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantLogScreen(vm: AppViewModel, nav: NavHostController) {
    val log by vm.assistantLog.collectAsStateWithLifecycle()
    val chats by vm.assistantChats.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf("all") }
    val shown = remember(log, filter) {
        when (filter) { "changes" -> log.filter { it.write }; "errors" -> log.filter { !it.ok }; else -> log }
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text("AI activity") }, navigationIcon = {
            IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
            item {
                Text("Everything the assistant looked at or changed. Changes are also in the app's history as made by the AI, " +
                    "and anything it deleted is in the recycle bin.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                    FilterChip(filter == "all", { filter = "all" }, label = { Text("All (${log.size})") })
                    FilterChip(filter == "changes", { filter = "changes" }, label = { Text("Changes (${log.count { it.write }})") })
                    FilterChip(filter == "errors", { filter = "errors" }, label = { Text("Errors (${log.count { !it.ok }})") })
                }
            }
            if (shown.isEmpty()) item { app.focusproject.ui.EmptyState(Icons.Outlined.AutoAwesome, "Nothing here yet", "What the assistant reads and changes for you is listed here, with the time.") }
            var lastDay: LocalDate? = null
            shown.forEach { a ->
                val day = java.time.Instant.ofEpochMilli(a.at).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                if (day != lastDay) {
                    lastDay = day
                    item(key = "d${a.id}") { SectionTitle(DateFormat.getDateInstance(DateFormat.FULL).format(Date(a.at))) }
                }
                item(key = a.id) {
                    val args = runCatching { Json.parseToJsonElement(a.args).jsonObject }.getOrDefault(JsonObject(emptyMap()))
                    Column {
                        ToolLine(a.tool, args, a.result, a.write, a.at)
                        chats.firstOrNull { it.id == a.chatId }?.let { c ->
                            Text("In: ${c.title.ifBlank { "Chat" }}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 10.dp, bottom = 4.dp).clickable { vm.assistant.open(c); nav.navigate("assistant") })
                        }
                    }
                }
            }
        }
    }
}
