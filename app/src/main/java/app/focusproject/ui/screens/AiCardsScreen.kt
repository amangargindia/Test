package app.focusproject.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import app.focusproject.data.unlessCancelled
import app.focusproject.ui.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.study.AiSettings
import app.focusproject.study.CardWriter
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.SectionTitle
import app.focusproject.ui.backOrHome
import kotlinx.coroutines.launch

/** Settings for the AI card writer: service, model, key (kept off backups) and the card template. */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AiCardsScreen(vm: AppViewModel, nav: NavHostController) {
    val ai = remember { AiSettings(vm.app) }
    var enabled by remember { mutableStateOf(ai.enabled) }
    var url by remember { mutableStateOf(ai.baseUrl) }
    var model by remember { mutableStateOf(ai.model) }
    var key by remember { mutableStateOf(ai.key) }
    var showKey by remember { mutableStateOf(false) }
    var template by remember { mutableStateOf(ai.template) }
    var sample by remember { mutableStateOf("um so mitochondria, they make ATP, that's the energy, the powerhouse. Oh and the question should be what they do. Also osmosis is water moving through a membrane, make that one reverse") }
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun save() {
        ai.enabled = enabled; ai.baseUrl = url; ai.model = model; ai.key = key; ai.template = template
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("AI writer") }, navigationIcon = {
            IconButton(onClick = { save(); nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        }, actions = { TextButton(onClick = { save(); vm.toast("Saved") }) { Text("Save") } })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Text("Say your notes in any order in the card assistant, then say \"make cards from that\". The AI writes proper " +
                "cards in your style and shows them to you before anything is saved.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            SectionTitle("Service")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth().clickable { enabled = !enabled }, verticalAlignment = Alignment.CenterVertically) {
                        Text("Use the AI writer", Modifier.weight(1f))
                        Switch(enabled, { enabled = it })
                    }
                    androidx.compose.material3.OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text("Address") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        supportingText = { Text("Any service that uses the OpenAI chat format. OpenAI is ${AiSettings.DEFAULT_URL}") })
                    OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), label = { Text("Model") }, singleLine = true,
                        supportingText = { Text("GPT-6 Luna is ${AiSettings.DEFAULT_MODEL}. On OpenRouter it is openai/${AiSettings.DEFAULT_MODEL}") })
                    androidx.compose.material3.OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text("API key") }, singleLine = true,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (showKey) "Hide key" else "Show key")
                            }
                        },
                        supportingText = { Text("Kept on this phone only. It is left out of every backup, including Google Drive.") })
                    FlowRow {
                        TextButton(onClick = { url = AiSettings.DEFAULT_URL; model = AiSettings.DEFAULT_MODEL }) { Text("OpenAI") }
                        TextButton(onClick = { url = "https://openrouter.ai/api/v1"; model = "openai/${AiSettings.DEFAULT_MODEL}" }) { Text("OpenRouter") }
                        if (key.isNotEmpty()) TextButton(onClick = { key = "" }) { Text("Remove key") }
                    }
                }
            }

            SectionTitle("Card style")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Start from a style, then change the words as you like. The AI follows them for every card.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiSettings.TEMPLATES.forEach { t -> FilterChip(template == t.text, { template = t.text }, label = { Text(t.name) }) }
                    }
                    OutlinedTextField(template, { template = it }, Modifier.fillMaxWidth(), label = { Text("Instructions for each card") }, minLines = 4)
                }
            }

            SectionTitle("Try it")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(sample, { sample = it }, Modifier.fillMaxWidth(), label = { Text("Messy notes") }, minLines = 3)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = {
                            save(); testing = true; result = null
                            scope.launch {
                                result = runCatching { CardWriter(ai).write(sample) }.unlessCancelled().fold(
                                    { cards -> cards.joinToString("\n\n") { "Q: ${it.front}\nA: ${it.back}" + if (it.reverse) "\n(with reverse card)" else "" } },
                                    { "Did not work. ${it.message}" })
                                testing = false
                            }
                        }, enabled = !testing && key.isNotBlank() && sample.isNotBlank()) { Text("Write cards") }
                        if (testing) { Gap(); CircularProgressIndicator(Modifier.padding(start = 12.dp)) }
                    }
                    if (key.isBlank()) Text("Add a key to try it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    result?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    Text("Nothing is saved here; this only shows what the AI would write.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Gap(24)
        }
    }
}
