package app.focusproject.ui.life

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.life.LifeVault
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.OutlinedTextField
import java.io.File
import java.security.SecureRandom
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** The Vault module: documents and passwords, locked with a passphrase that is never stored. */
@Composable
fun VaultScreen(vm: AppViewModel, nav: NavHostController) {
    val prefs = vm.app.prefs
    var unlocked by remember { mutableStateOf(LifeVault.unlocked) }
    LifeScaffold("Vault", nav, actions = { if (unlocked) IconButton(onClick = { LifeVault.lock(); unlocked = false }) { Icon(Icons.Outlined.Lock, "Lock the vault") } }) { pad ->
        Column(Modifier.padding(pad)) {
            if (!unlocked) Gate(vm) { unlocked = true } else Contents(vm)
        }
    }
}

@Composable
private fun Gate(vm: AppViewModel, onOpen: () -> Unit) {
    val prefs = vm.app.prefs
    val setUp = LifeVault.isSetUp(prefs)
    var pass by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val kb = KeyboardOptions(keyboardType = KeyboardType.Password)
    Column(Modifier.padding(16.dp)) {
        Text(if (setUp) "Enter your passphrase to open the vault." else "Choose a passphrase for the vault.", style = MaterialTheme.typography.titleMedium)
        Gap(8)
        if (!setUp) Text("Passwords and documents are encrypted with it (AES-256). It is never stored anywhere and cannot be recovered: if you forget it, they are lost. Use a phrase you can remember and nobody can guess.", style = MaterialTheme.typography.bodyMedium)
        Gap(12)
        androidx.compose.material3.OutlinedTextField(pass, { pass = it }, Modifier.fillMaxWidth(), label = { Text("Passphrase") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb)
        if (!setUp) androidx.compose.material3.OutlinedTextField(again, { again = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Passphrase again") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Gap(12)
        Button(enabled = !busy && pass.length >= 6 && (setUp || pass == again), onClick = {
            busy = true; error = null
            vm.run {
                val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { if (setUp) LifeVault.unlock(prefs, pass) else { LifeVault.setUp(prefs, pass); true } }
                busy = false
                if (ok) onOpen() else error = "Wrong passphrase."
            }
        }) { Text(if (busy) "Working" else if (setUp) "Unlock" else "Create vault") }
        if (!setUp) Text("At least 6 characters. Longer is safer.", style = MaterialTheme.typography.bodySmall)
    }
}

private fun copySecret(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text).also { it.description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) } })
}

private fun generate(len: Int = 18): String {
    val chars = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789!@#\$%^&*-_"
    val r = SecureRandom(); return (1..len).map { chars[r.nextInt(chars.length)] }.joinToString("")
}

@Composable
private fun Contents(vm: AppViewModel) {
    val life = vm.app.life
    val items by life.items.collectAsState()
    val context = LocalContext.current
    var tab by remember { mutableStateOf(0) }
    var pw by remember { mutableStateOf<LifeItem?>(null) }
    var docEdit by remember { mutableStateOf<LifeItem?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) vm.run {
            runCatching {
                val cr = context.contentResolver
                val name = cr.query(uri, null, null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null } ?: "document"
                val item = LifeItem(kind = LifeKind.DOC, title = name.substringBeforeLast('.'), tag = cr.getType(uri) ?: "application/octet-stream", extra = "$name")
                val dir = File(context.filesDir, "life-docs").apply { mkdirs() }
                cr.openInputStream(uri)!!.use { LifeVault.encryptTo(it, File(dir, item.id + ".enc")) }
                life.put(item); msg = "Saved and encrypted: $name"
            }.onFailure { msg = "Could not save: ${it.message}" }
        }
    }
    Column {
        TabRow(tab) { listOf("Passwords", "Documents").forEachIndexed { i, n -> Tab(tab == i, { tab = i }, text = { Text(n) }) } }
        msg?.let { Text(it, Modifier.padding(16.dp, 8.dp), style = MaterialTheme.typography.bodySmall) }
        LazyColumn(Modifier.weight(1f)) {
            if (tab == 0) {
                val list = items.filter { it.kind == LifeKind.PASSWORD }.sortedBy { it.title.lowercase() }
                if (list.isEmpty()) item { Hint("No passwords yet. Tap + to add one. You can also generate a strong password.") }
                items(list, key = { it.id }) { p -> LifeRow(p.title, subtitle = p.url, onClick = { pw = p }) }
            } else {
                val list = items.filter { it.kind == LifeKind.DOC }.sortedBy { it.title.lowercase() }
                if (list.isEmpty()) item { Hint("Store ID cards, certificates, tickets, contracts. They are encrypted on the phone and included in backups, still encrypted.") }
                items(list, key = { it.id }) { d -> LifeRow(d.title, subtitle = d.extra, onClick = { docEdit = d }) }
            }
        }
        Row(Modifier.padding(16.dp)) {
            if (tab == 0) FloatingActionButton(onClick = { pw = LifeItem(kind = LifeKind.PASSWORD) }) { Icon(Icons.Outlined.Add, "Add password") }
            else FloatingActionButton(onClick = { pick.launch(arrayOf("*/*")) }) { Icon(Icons.Outlined.Add, "Add document") }
        }
    }
    pw?.let { PasswordDialog(vm, it, context) { pw = null } }
    docEdit?.let { d ->
        var title by remember(d.id) { mutableStateOf(d.title) }
        FormDialog("Document", confirm = "Save", onDismiss = { docEdit = null },
            extra = { Row {
                TextButton(onClick = { vm.run { life.delete(d.id); File(context.filesDir, "life-docs/${d.id}.enc").takeIf { false }?.delete() }; docEdit = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            } },
            onSave = { vm.run { life.put(d.copy(title = title.trim().ifBlank { d.title })) }; docEdit = null }) {
            Field(title, { title = it }, "Name")
            OutlinedButton(onClick = {
                vm.run {
                    runCatching {
                        val bytes = LifeVault.decryptFile(File(context.filesDir, "life-docs/${d.id}.enc"))
                        val out = File(File(context.cacheDir, "exports").apply { mkdirs() }, d.extra.ifBlank { d.title })
                        out.writeBytes(bytes)
                        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.exports", out)
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(d.tag).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), d.title))
                    }.onFailure { msg = "Could not open: ${it.message}" }
                }
            }) { Text("Open or share (decrypted copy)") }
            Text("The shared copy is a temporary decrypted file. It is cleared when the app cache is cleared.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PasswordDialog(vm: AppViewModel, item: LifeItem, context: Context, onDone: () -> Unit) {
    val life = vm.app.life
    val exists = life.items.value.any { it.id == item.id }
    val saved: JsonObject? = remember { if (item.extra.isBlank()) null else runCatching { Json.parseToJsonElement(LifeVault.decryptText(item.extra)).jsonObject }.getOrNull() }
    var title by remember { mutableStateOf(item.title) }
    var url by remember { mutableStateOf(item.url) }
    var user by remember { mutableStateOf(saved?.get("u")?.jsonPrimitive?.content ?: "") }
    var pass by remember { mutableStateOf(saved?.get("p")?.jsonPrimitive?.content ?: "") }
    var note by remember { mutableStateOf(saved?.get("n")?.jsonPrimitive?.content ?: "") }
    var show by remember { mutableStateOf(!exists) }
    FormDialog(if (exists) "Password" else "New password", canSave = title.isNotBlank() && pass.isNotBlank(), onDismiss = onDone,
        extra = { if (exists) TextButton(onClick = { vm.run { life.delete(item.id) }; onDone() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        onSave = {
            val blob = buildJsonObject { put("u", user.trim()); put("p", pass); put("n", note.trim()) }.toString()
            vm.run { life.put(item.copy(title = title.trim(), url = url.trim(), extra = LifeVault.encryptText(blob))) }; onDone()
        }) {
        Field(title, { title = it }, "Name (the site or account)")
        Field(url, { url = it }, "Website")
        Field(user, { user = it }, "Username or email")
        androidx.compose.material3.OutlinedTextField(pass, { pass = it }, Modifier.fillMaxWidth(), label = { Text("Password") }, singleLine = true,
            visualTransformation = if (show) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        Row {
            TextButton(onClick = { show = !show }) { Text(if (show) "Hide" else "Show") }
            TextButton(onClick = { pass = generate(); show = true }) { Text("Generate") }
            TextButton(onClick = { copySecret(context, "Password", pass) }) { Text("Copy") }
            TextButton(onClick = { copySecret(context, "Username", user) }) { Text("Copy user") }
        }
        Field(note, { note = it }, "Note (security answers, recovery codes)", singleLine = false)
    }
}
