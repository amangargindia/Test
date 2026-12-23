package app.focusproject.ui.life

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavHostController
import app.focusproject.FocusApp
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifeVault
import app.focusproject.life.PasswordCheck
import app.focusproject.life.Secret
import app.focusproject.life.VaultFinger
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.FullPage
import app.focusproject.ui.Gap
import app.focusproject.ui.LocalMotion
import app.focusproject.ui.Sheet
import app.focusproject.ui.appear
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val tint = LifeArea.VAULT.color

/** The look of each kind of thing in the vault. */
internal enum class Kept(val kind: String, val label: String, val many: String, val icon: ImageVector, val tint: Color) {
    LOGIN(Secret.LOGIN, "Password", "Passwords", Icons.Outlined.Key, Color(0xFF3F51B5)),
    CARD(Secret.CARD, "Card", "Cards", Icons.Outlined.CreditCard, Color(0xFF00897B)),
    WIFI(Secret.WIFI, "Wi-Fi", "Wi-Fi", Icons.Outlined.Wifi, Color(0xFF1E88E5)),
    NOTE(Secret.NOTE, "Secret note", "Secret notes", Icons.Outlined.StickyNote2, Color(0xFF8E24AA));
    companion object { fun of(p: LifeItem) = Secret.kind(p).let { k -> entries.first { it.kind == k } } }
}

/** What is copied from the vault stays out of the clipboard's preview, and is taken off the clipboard after a while. */
internal object SecretClip {
    private const val STAYS = 45_000L
    private var job: Job? = null
    fun copy(app: FocusApp, label: String, text: String) {
        val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text).also { it.description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) } })
        job?.cancel()
        job = app.appScope.launch { delay(STAYS); runCatching {
            // Something else was copied meanwhile: that is not ours to take away.
            if (cm.primaryClipDescription?.label?.toString()?.let { it != label } == true) return@runCatching
            if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip() else cm.setPrimaryClip(ClipData.newPlainText("", ""))
        } }
    }
}

/** A form that is being filled in. It lives above the lock, so nothing typed is lost when the vault locks itself meanwhile. */
internal class SecretDraft(val item: LifeItem, secret: Secret) {
    var title by mutableStateOf(item.title); var url by mutableStateOf(item.url); var kind by mutableStateOf(Secret.kind(item)); var secret by mutableStateOf(secret); val first = secret
    val state get() = listOf(title, url, kind, secret)
}

/** Passwords, cards, Wi-Fi networks, secret notes and documents, sealed with a passphrase that is never stored. */
@Composable
fun VaultScreen(vm: AppViewModel, nav: NavHostController, startTab: String = "") {
    val prefs = vm.app.prefs; val context = LocalContext.current; val tick by prefs.changes.collectAsState()
    remember(tick) { LifeVault.openFor = prefs.vaultMinutes * 60_000L; true }
    var open by remember { mutableStateOf(LifeVault.unlocked) }
    var draft by remember { mutableStateOf<SecretDraft?>(null) }
    // Set while another app is asked for a file or a photo, so that leaving for it does not lock the vault behind it.
    var away by remember { mutableStateOf(false) }
    // Locks itself when it was not touched for as long as Settings say. While a form is open it stays open, as long as Focus is in front.
    LaunchedEffect(open, tick) { while (open) { delay(minOf(LifeVault.left ?: 5_000, 5_000) + 100); if (!LifeVault.unlocked) open = false } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (prefs.vaultMinutes == 0 && !away) { LifeVault.lock(); open = false } }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (!LifeVault.unlocked) open = false }
    DisposableEffect(Unit) { VaultFiles.tidy(context); onDispose { if (prefs.vaultMinutes == 0) LifeVault.lock() } }
    // No screenshots, and no picture of it in the list of recent apps.
    val activity = LocalActivity.current
    DisposableEffect(activity) { activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE); onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) } }
    LifeScaffold("Vault", nav, settings = LifeArea.VAULT, actions = { if (open) IconButton(onClick = { LifeVault.lock(); open = false }) { Icon(Icons.Outlined.Lock, "Lock the vault") } }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize().keepsOpen()) { if (!open) Gate(vm) { open = true } else VaultHome(vm, startTab, { draft = it }, { away = it }) }
    }
    if (open) draft?.let { d -> SecretEditor(vm, d) { draft = null } }
}

private fun Modifier.keepsOpen() = pointerInput(Unit) { awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); LifeVault.touch() } } }

/** The locked door: the passphrase, or a fingerprint. */
@Composable
private fun Gate(vm: AppViewModel, onOpen: () -> Unit) {
    val prefs = vm.app.prefs; val context = LocalContext.current; val activity = LocalActivity.current
    val setUp = remember { LifeVault.isSetUp(prefs) }
    var pass by remember { mutableStateOf("") }; var again by remember { mutableStateOf("") }; var show by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }
    val finger = remember { setUp && VaultFinger.on(prefs) && VaultFinger.possible(context) }
    fun byFinger() { VaultFinger.open(activity ?: context, prefs) { why -> if (why == null) onOpen() else error = why.ifBlank { null } } }
    LaunchedEffect(Unit) { if (finger) { delay(250); byFinger() } }
    val ready = !busy && pass.length >= 6 && (setUp || pass == again)
    fun enter() { if (!ready) return; busy = true; error = null
        vm.run { try { val ok = withContext(Dispatchers.Default) { if (setUp) LifeVault.unlock(prefs, pass) else { LifeVault.setUp(prefs, pass); true } }; if (ok) onOpen() else error = "That is not the passphrase." } finally { busy = false } }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Gap(28)
        Box(Modifier.appear().size(104.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) { Icon(if (setUp) Icons.Outlined.Lock else Icons.Outlined.Shield, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary) }
        Gap(20)
        Text(if (setUp) "The vault is locked" else "Choose a passphrase", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Gap(6)
        Text(if (setUp) "Your passphrase opens it." else "Passwords and documents are sealed with it on this phone (AES-256). It is stored nowhere and nobody can recover it: if you forget it, they are lost. Take a phrase you will remember and nobody can guess.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Gap(20)
        val look = if (show) VisualTransformation.None else PasswordVisualTransformation()
        OutlinedTextField(pass, { pass = it; error = null }, Modifier.fillMaxWidth(), label = { Text("Passphrase") }, singleLine = true, visualTransformation = look, isError = error != null, shape = RoundedCornerShape(18.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = if (setUp) ImeAction.Done else ImeAction.Next), keyboardActions = KeyboardActions(onDone = { enter() }),
            trailingIcon = { IconButton(onClick = { show = !show }) { Icon(if (show) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (show) "Hide" else "Show") } })
        if (!setUp) { Gap(8); Strength(pass); Gap(8); OutlinedTextField(again, { again = it }, Modifier.fillMaxWidth(), label = { Text("Passphrase again") }, singleLine = true, visualTransformation = look, shape = RoundedCornerShape(18.dp), isError = again.isNotEmpty() && again.length >= pass.length && again != pass,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { enter() })) }
        error?.let { Text(it, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center) }
        Gap(18)
        Button(onClick = { enter() }, Modifier.fillMaxWidth().height(52.dp), enabled = ready) { if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onSurfaceVariant) else Text(if (setUp) "Open" else "Make the vault") }
        if (!setUp) Text("At least 6 characters. Longer is safer.", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (finger) { Gap(10); TextButton(onClick = { error = null; byFinger() }) { Icon(Icons.Outlined.Fingerprint, null); Spacer(Modifier.width(8.dp)); Text("Use a fingerprint") } }
        Gap(40)
    }
}

/** How good a password is, as a bar and in words. */
@Composable
private fun Strength(pass: String, modifier: Modifier = Modifier) {
    if (pass.isEmpty()) return
    val g = remember(pass) { PasswordCheck.grade(pass) }; val dark = MaterialTheme.colorScheme.surface.red < 0.5f
    val color = when (g) { PasswordCheck.Grade.BAD -> MaterialTheme.colorScheme.error; PasswordCheck.Grade.WEAK -> Color(0xFFE8590C); PasswordCheck.Grade.FAIR -> Color(0xFFE0A100); else -> if (dark) Color(0xFF4CC38A) else Color(0xFF0B8043) }
    val c by animateColorAsState(color, label = "strength")
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) { repeat(5) { i -> Box(Modifier.weight(1f).height(5.dp).background(if (i <= g.ordinal) c else MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)) } }
        Text(g.label, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A password with its digits and signs in other colours, so that it can be read and typed over without mistakes. */
@Composable
private fun coloured(pass: String): AnnotatedString { val a = lookColor(0); val b = lookColor(1); return buildAnnotatedString { pass.forEach { ch -> withStyle(SpanStyle(color = if (ch.isDigit()) a else if (!ch.isLetterOrDigit()) b else Color.Unspecified)) { append(ch) } } } }

/** The first letter of a site on its own colour. */
@Composable
private fun SiteDot(p: LifeItem, size: Int = 44) {
    val k = Kept.of(p)
    if (k != Kept.LOGIN) { AreaDot(k.icon, k.tint.readableOn(MaterialTheme.colorScheme.surface), size); return }
    val name = p.title.ifBlank { p.url }; val c = lookColor((name.lowercase().hashCode() and 0x7fffffff) % 8)
    Box(Modifier.size(size.dp).background(c.copy(alpha = 0.2f), RoundedCornerShape((size * 0.32f).dp)), contentAlignment = Alignment.Center) { Text(name.trim().take(1).uppercase(), fontSize = (size * 0.44f).sp, fontWeight = FontWeight.Bold, color = c.readableOn(MaterialTheme.colorScheme.surface)) }
}

@Composable
private fun VaultHome(vm: AppViewModel, startTab: String, onEdit: (SecretDraft) -> Unit, onAway: (Boolean) -> Unit) {
    val life = vm.app.life; val context = LocalContext.current; val prefs = vm.app.prefs; val activity = LocalActivity.current
    val items by life.items.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(if (startTab == "Documents") 1 else 0) }; var q by rememberSaveable { mutableStateOf("") }; var todo by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(startTab) { if (startTab.isNotBlank()) tab = if (startTab == "Documents") 1 else 0 }
    var seen by rememberSaveable { mutableStateOf<String?>(null) }; var doc by rememberSaveable { mutableStateOf<String?>(null) }; var add by remember { mutableStateOf(false) }; var docEdit by remember { mutableStateOf<LifeItem?>(null) }; var busy by remember { mutableStateOf<String?>(null) }
    val words = remember(items) { items.filter { it.kind == LifeKind.PASSWORD } }; val docs = remember(items) { items.filter { it.kind == LifeKind.DOC } }
    // Opened once in memory while this page is there, for the user names, the search and the check of weak passwords.
    val opened by produceState<Map<String, Secret>>(emptyMap(), words) { value = withContext(Dispatchers.Default) { words.mapNotNull { p -> Secret.open(p)?.let { p.id to it } }.toMap() } }
    val health = remember(opened) { PasswordCheck.health(words.filter { Secret.kind(it) == Secret.LOGIN }.map { Triple(it.id, it.title, opened[it.id]?.pass.orEmpty()) }) }
    var finger by remember { mutableStateOf(!VaultFinger.on(prefs) && VaultFinger.possible(context) && !prefs.lifeFingerAsked) }

    /** Takes files into the vault, one after the other, each sealed before the next is read. */
    fun take(uris: List<Uri>, clean: File? = null) { onAway(false); if (uris.isEmpty()) return
        LifeVault.touch()
        vm.run {
            val made = ArrayList<LifeItem>(); var failed: String? = null
            try { for ((n, uri) in uris.withIndex()) { busy = if (uris.size == 1) "Sealing the document" else "Sealing ${n + 1} of ${uris.size}"
                try { made += withContext(Dispatchers.IO) { VaultFiles.add(context, uri) }.also { life.put(it) }; LifeVault.touch() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { failed = e.message ?: "It could not be read" } }
            } finally { busy = null; clean?.delete() }
            failed?.let { vm.toast(it) }; if (made.size == 1) docEdit = made[0] else if (made.isNotEmpty()) vm.toast("${made.size} documents are in the vault")
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { take(it) }
    var shot by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> val f = shot?.let { File(it) }; if (ok && f != null) take(listOf(Uri.fromFile(f)), f) else { onAway(false); f?.delete() }; shot = null }
    fun photo() { val f = File(VaultFiles.temp(context), "Photo ${LifeLogic.date(LifeLogic.today())}.jpg"); shot = f.path; onAway(true); runCatching { camera.launch(androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".exports", f)) }.onFailure { onAway(false); vm.toast("No camera app was found") } }

    val found = words.filter { p -> val s = opened[p.id]; (q.isBlank() || listOf(p.title, p.url, s?.user.orEmpty(), s?.note.orEmpty()).any { it.contains(q.trim(), true) }) && (!todo || p.id in health.todo) }.sortedBy { it.title.lowercase() }
    Column(Modifier.fillMaxSize()) {
        app.focusproject.ui.OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), singleLine = true, placeholder = { Text("Search the vault") }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, shape = CircleShape, voice = false)
        Segments(listOf("Passwords" + if (words.isEmpty()) "" else "  ${words.size}", "Documents" + if (docs.isEmpty()) "" else "  ${docs.size}"), tab) { tab = it }
        AnimatedVisibility(busy != null) { Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) { Text(busy.orEmpty(), style = MaterialTheme.typography.bodySmall); LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp)) } }
        Box(Modifier.weight(1f)) {
            if (tab == 0) LazyColumn(Modifier.fillMaxSize()) {
                if (finger && q.isBlank()) item(key = "finger") { LifeCard(null, Modifier.animateItem()) { Row(verticalAlignment = Alignment.CenterVertically) { AreaDot(Icons.Outlined.Fingerprint, MaterialTheme.colorScheme.primary, 44); Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Text("Open it with a fingerprint", style = MaterialTheme.typography.titleSmall); Text("The passphrase keeps working.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    IconButton(onClick = { finger = false; prefs.lifeFingerAsked = true }) { Icon(Icons.Outlined.Close, "Not now") }; FilledTonalButton(onClick = { VaultFinger.turnOn(activity ?: context, prefs) { why -> if (why == null) { finger = false; vm.toast("The vault opens with your fingerprint now") } else if (why.isNotBlank()) vm.toast(why) } }) { Text("Turn on") } } } }
                if (health.of >= 2 && q.isBlank()) item(key = "health") { HealthCard(health, todo) { todo = !todo } }
                if (words.isEmpty()) item { Empty(Icons.Outlined.Key, "Nothing in here yet", "Passwords, bank cards, Wi-Fi networks and secret notes. They are sealed on this phone, and stay sealed in every backup.", "Add the first one") { add = true } }
                else if (found.isEmpty()) item { Hint(if (todo && q.isBlank()) "Nothing left to change. Well done." else "Nothing with \"${q.trim()}\" in it.") }
                val stars = found.filter { it.flag }
                fun part(name: String, icon: ImageVector, list: List<LifeItem>) { if (list.isEmpty()) return
                    item(key = "h$name") { Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant); Text(name, Modifier.padding(start = 8.dp).weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant); Text("${list.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                    items(list, key = { name + it.id }) { p -> SecretRow(p, opened[p.id], when { p.id in health.weak -> "Weak"; p.id in health.twice -> "Used twice"; else -> "" }, Modifier.animateItem(), { SecretClip.copy(vm.app, "Password", it); vm.toast("Copied. It leaves the clipboard in 45 seconds.") }) { seen = p.id } }
                }
                part("Favourites", Icons.Outlined.Star, stars)
                Kept.entries.forEach { k -> part(k.many, k.icon, found.filter { !it.flag && Kept.of(it) == k }) }
                item { Gap(96) }
            } else DocShelves(docs.filter { q.isBlank() || it.title.contains(q.trim(), true) || it.extra.contains(q.trim(), true) || it.url.contains(q.trim(), true) }, q.isNotBlank(), { add = true }) { doc = it.id }
            FloatingActionButton(onClick = { add = true }, Modifier.align(Alignment.BottomEnd).padding(20.dp)) { Icon(Icons.Outlined.Add, "Add to the vault") }
        }
    }
    if (add) ChoiceSheet("Add to the vault", Kept.entries.map { Choice(it.kind, it.label, icon = it.icon, tint = it.tint.readableOn(MaterialTheme.colorScheme.surface)) } + listOf(Choice("file", "Document from a file", "PDF, photo or any other file, up to 40 MB", Icons.Outlined.UploadFile, tint), Choice("photo", "Photo of a document", "It never lands in the gallery", Icons.Outlined.PhotoCamera, tint)), null, { add = false }) { k ->
        when (k) { "file" -> { onAway(true); runCatching { pick.launch(arrayOf("*/*")) }.onFailure { onAway(false); vm.toast("No app for files was found") } }; "photo" -> photo(); else -> onEdit(SecretDraft(LifeItem(kind = LifeKind.PASSWORD, tag = k), Secret())) }
    }
    words.firstOrNull { it.id == seen }?.let { p -> SecretPage(vm, p, opened[p.id] ?: Secret(), health.twice[p.id].orEmpty(), { onEdit(SecretDraft(p, opened[p.id] ?: return@SecretPage)) }) { seen = null } }
    docs.firstOrNull { it.id == doc }?.let { d -> DocPage(vm, d, { docEdit = d }) { doc = null } }
    docEdit?.let { d -> DocEditor(vm, d) { docEdit = null } }
}

@Composable
internal fun Empty(icon: ImageVector, title: String, text: String, button: String, onClick: () -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.appear().size(76.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(34.dp), tint = MaterialTheme.colorScheme.primary) }
    Gap(16); Text(title, style = MaterialTheme.typography.titleMedium); Gap(4); Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center); Gap(16); FilledTonalButton(onClick = onClick) { Text(button) }
}

@Composable
private fun HealthCard(h: PasswordCheck.Health, on: Boolean, onClick: () -> Unit) = LifeCard(null, onClick = if (h.todo.isEmpty()) null else onClick) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val part by animateFloatAsState(h.score / 100f, tween((LocalMotion.current * 900).toInt()), label = "score"); val good = h.todo.isEmpty()
        Box(contentAlignment = Alignment.Center) { CircularProgressIndicator({ part }, Modifier.size(52.dp), color = if (good) LifeArea.MONEY.ink else if (h.score >= 60) Color(0xFFE0A100) else Color(0xFFE8590C), trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, strokeWidth = 5.dp, gapSize = 0.dp); if (good) Icon(Icons.Outlined.Check, null) else Text("${h.score}", style = MaterialTheme.typography.titleSmall) }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Text(if (good) "All ${h.of} passwords are fine" else listOfNotNull(h.weak.size.takeIf { it > 0 }?.let { "$it weak" }, h.twice.size.takeIf { it > 0 }?.let { "$it used more than once" }).joinToString(", "), style = MaterialTheme.typography.titleSmall)
            Text(if (good) "None is weak, none is used twice." else if (on) "Only these are shown. Tap to see all." else "Tap to see which ones to change.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (!good) Icon(if (on) Icons.Outlined.FilterAltOff else Icons.Outlined.FilterAlt, null, tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun SecretRow(p: LifeItem, s: Secret?, warn: String, modifier: Modifier, onCopy: (String) -> Unit, onClick: () -> Unit) = Row(modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 20.dp, end = 8.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
    SiteDot(p); val sub = when (Kept.of(p)) { Kept.CARD -> s?.pass?.filter { it.isDigit() }?.takeLast(4)?.takeIf { it.isNotBlank() }?.let { "ends in $it" }.orEmpty(); Kept.NOTE -> "Sealed"; Kept.WIFI -> "Network"; else -> s?.user.orEmpty().ifBlank { p.url } }
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Text(p.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis); if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    if (warn.isNotBlank()) Text(warn, Modifier.background(Color(0xFFE8590C).copy(alpha = 0.16f), CircleShape).padding(horizontal = 9.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall)
    if (!s?.pass.isNullOrBlank()) IconButton(onClick = { onCopy(s!!.pass) }) { Icon(Icons.Outlined.ContentCopy, "Copy the password of ${p.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant) } else Spacer(Modifier.width(12.dp))
}

/** One thing kept in the vault, with a button to copy each of its lines. */
@Composable
private fun SecretPage(vm: AppViewModel, p: LifeItem, s: Secret, twins: List<String>, onEdit: () -> Unit, onDismiss: () -> Unit) {
    val k = Kept.of(p); val context = LocalContext.current; var menu by remember { mutableStateOf(false) }; var delete by remember { mutableStateOf(false) }; var past by remember { mutableStateOf(false) }
    fun copy(label: String, text: String) { SecretClip.copy(vm.app, label, text); vm.toast("$label copied. It leaves the clipboard in 45 seconds.") }
    FullPage(onDismiss) { androidx.activity.compose.BackHandler { onDismiss() }
        Column(Modifier.fillMaxSize().keepsOpen().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(onClick = onDismiss) { Icon(Icons.Outlined.ArrowBack, "Back") }; Spacer(Modifier.weight(1f))
                IconButton(onClick = { vm.run { vm.app.life.put(p.copy(flag = !p.flag)) } }) { Icon(if (p.flag) Icons.Outlined.Star else Icons.Outlined.StarBorder, if (p.flag) "Not a favourite" else "Favourite", tint = if (p.flag) Color(0xFFF4A100) else LocalContentColor.current) }
                IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, "Edit") }
                Box { IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More") }; DropdownMenu(menu, { menu = false }) { DropdownMenuItem({ Text("Delete", color = MaterialTheme.colorScheme.error) }, { menu = false; delete = true }, leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) }) } } }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding()) {
                if (k == Kept.CARD) CardFace(p, s) else Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) { SiteDot(p, 76); Gap(12); Text(p.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center); Text(k.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                val lines = buildList {
                    when (k) {
                        Kept.LOGIN -> { add(Line("User name", s.user)); add(Line("Password", s.pass, true)); add(Line("Website", p.url)) }
                        Kept.CARD -> { add(Line("Number", s.pass, true, Secret.grouped(s.pass))); add(Line("Name on the card", s.user)); add(Line("Valid until", s.until)); add(Line("Code on the back", s.code, true)); add(Line("PIN", s.pin, true)) }
                        Kept.WIFI -> { add(Line("Network", p.title)); add(Line("Password", s.pass, true)) }
                        Kept.NOTE -> {}
                    }
                }.filter { it.text.isNotBlank() }
                if (lines.isNotEmpty()) Surface(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) { Column { lines.forEachIndexed { i, l -> if (i > 0) HorizontalDivider(Modifier.padding(start = 20.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)); SecretLine(l, if (l.name == "Website") { { openSite(context, l.text) } } else null) { copy(l.name, l.text) } } } }
                if (k == Kept.LOGIN && s.pass.isNotBlank()) { Strength(s.pass, Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
                    if (twins.isNotEmpty()) Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp).fillMaxWidth().background(Color(0xFFE8590C).copy(alpha = 0.14f), RoundedCornerShape(16.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.WarningAmber, null, tint = Color(0xFFE8590C)); Text("The same password is used for ${twins.joinToString(", ")}. If one of them leaks, all are open.", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium) } }
                if (k == Kept.WIFI && Build.VERSION.SDK_INT >= 30) FilledTonalButton(onClick = { joinWifi(context, p.title, s.pass) { vm.toast(it) } }, Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { Icon(Icons.Outlined.Wifi, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Join this network") }
                if (s.note.isNotBlank()) LifeCard(if (k == Kept.NOTE) null else "Note", action = { IconButton(onClick = { copy("Note", s.note) }) { Icon(Icons.Outlined.ContentCopy, "Copy the note", tint = MaterialTheme.colorScheme.onSurfaceVariant) } }) { SelectionContainer { Text(s.note, style = MaterialTheme.typography.bodyLarge) } }
                Text(listOfNotNull(s.since.takeIf { it > 0 }?.let { "Password from ${LifeLogic.dayWords(it)}" }, "kept since ${LifeLogic.dayWords(LifeLogic.dayOf(p.createdAt))}").joinToString("  ·  "), Modifier.padding(horizontal = 24.dp, vertical = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (s.old.isNotEmpty()) { TextButton(onClick = { past = !past }, Modifier.padding(horizontal = 12.dp)) { Icon(Icons.Outlined.History, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(if (past) "Hide earlier passwords" else "Earlier passwords, ${s.old.size}") }
                    AnimatedVisibility(past) { Column { s.old.forEach { o -> SecretLine(Line("Until ${LifeLogic.dayWords(o.until)}", o.pass, true), null) { copy("Earlier password", o.pass) } } } } }
                Gap(40)
            }
        }
    }
    if (delete) ConfirmDelete("\"${p.title}\"", onDismiss = { delete = false }) { vm.run { vm.app.life.delete(p.id) }; onDismiss() }
}

private class Line(val name: String, val text: String, val secret: Boolean = false, val shown: String = text)

@Composable
private fun SecretLine(l: Line, onOpen: (() -> Unit)?, onCopy: () -> Unit) {
    var show by remember(l.text) { mutableStateOf(!l.secret) }
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Copy", onClick = onCopy).padding(start = 20.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(l.name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(if (!show) AnnotatedString("\u2022".repeat(10)) else if (l.secret) coloured(l.shown) else AnnotatedString(l.shown), style = MaterialTheme.typography.titleMedium, fontFamily = if (l.secret) FontFamily.Monospace else null) }
        if (l.secret) IconButton(onClick = { show = !show }) { Icon(if (show) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (show) "Hide" else "Show ${l.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (onOpen != null) IconButton(onClick = onOpen) { Icon(Icons.Outlined.OpenInNew, "Open", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        IconButton(onClick = onCopy) { Icon(Icons.Outlined.ContentCopy, "Copy ${l.name}", tint = MaterialTheme.colorScheme.primary) }
    }
}

/** A bank card as it looks in the hand. A tap shows its whole number. */
@Composable
private fun CardFace(p: LifeItem, s: Secret) {
    var show by remember { mutableStateOf(false) }; val c = lookColor((p.title.lowercase().hashCode() and 0x7fffffff) % 8)
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).appear().fillMaxWidth().aspectRatio(1.6f).clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(lerp(c, Color.Black, 0.35f), lerp(c, Color.Black, 0.62f)))).clickable { show = !show }.padding(22.dp)) {
        Row { Text(p.title, Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis); Text(Secret.brand(s.pass), color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.weight(1f))
        val end = s.pass.filter { it.isDigit() }.takeLast(4)
        Text(if (show) Secret.grouped(s.pass) else "\u2022\u2022\u2022\u2022  \u2022\u2022\u2022\u2022  \u2022\u2022\u2022\u2022  $end", color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 20.sp, maxLines = 1)
        Gap(14); Row { Text(s.user.uppercase(), Modifier.weight(1f), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis); if (s.until.isNotBlank()) Text(s.until, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge) }
    }
}

private fun openSite(context: Context, url: String) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(if ("://" in url) url else "https://$url")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }

private fun joinWifi(context: Context, name: String, pass: String, fail: (String) -> Unit) { if (Build.VERSION.SDK_INT < 30) return
    runCatching {
        val n = android.net.wifi.WifiNetworkSuggestion.Builder().setSsid(name).apply { if (pass.isNotBlank()) setWpa2Passphrase(pass) }.build()
        context.startActivity(Intent(android.provider.Settings.ACTION_WIFI_ADD_NETWORKS).putParcelableArrayListExtra(android.provider.Settings.EXTRA_WIFI_NETWORK_LIST, arrayListOf(n)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { fail("The phone did not accept this network. Copy the password and join it in the Wi-Fi settings.") }
}

/** The form of a password, a card, a network or a note; each shows the lines it needs. */
@Composable
internal fun SecretEditor(vm: AppViewModel, d: SecretDraft, onDone: () -> Unit) {
    val life = vm.app.life; val items by life.items.collectAsState(); val exists = items.any { it.id == d.item.id }; val k = Kept.entries.first { it.kind == d.kind }; val s = d.secret
    var show by remember { mutableStateOf(!exists) }; var maker by remember { mutableStateOf(false) }
    // A form keeps the vault open while it is in front.
    LaunchedEffect(Unit) { while (true) { LifeVault.touch(); delay(20_000) } }
    val names by produceState<List<String>>(emptyList()) { value = withContext(Dispatchers.Default) { items.filter { it.kind == LifeKind.PASSWORD && Secret.kind(it) == Secret.LOGIN }.mapNotNull { Secret.open(it)?.user?.takeIf { u -> u.isNotBlank() } }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(3).map { it.key } } }
    Editor(if (exists) d.item.title else "New ${if (k == Kept.WIFI) "Wi-Fi network" else k.label.lowercase()}", onDone, canSave = d.title.isNotBlank() && (s.pass.isNotBlank() || s.note.isNotBlank()), state = d.state, onSave = {
        val today = LifeLogic.today(); val now = d.first.withPass(s.pass, today).let { s.copy(old = it.old, since = if (s.pass != d.first.pass) today else s.since) }
        // Sealed here and not later: if the vault should be locked after all, the form stays open with everything in it.
        runCatching { Secret.sealed(d.item.copy(title = d.title.trim(), url = d.url.trim(), tag = d.kind), now.copy(user = s.user.trim(), note = s.note.trim(), until = s.until.trim())) }.onSuccess { vm.run { life.put(it) }; onDone() }.onFailure { vm.toast("The vault is locked. Open it, then save.") }
    }) {
        if (!exists) Segments(Kept.entries.map { if (it == Kept.NOTE) "Note" else it.label }, k.ordinal) { d.kind = Kept.entries[it].kind }
        Naming(d.title, { d.title = it }, when (k) { Kept.LOGIN -> "Site or app"; Kept.CARD -> "Bank and card"; Kept.WIFI -> "Name of the network"; Kept.NOTE -> "Title" }, voice = false)
        when (k) {
            Kept.LOGIN -> {
                Box1("User name or email", s.user, Icons.Outlined.Person, KeyboardType.Email) { d.secret = s.copy(user = it) }
                if (s.user.isBlank() && names.isNotEmpty()) FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { names.forEach { n -> AssistChip(onClick = { d.secret = s.copy(user = n) }, label = { Text(n, maxLines = 1, overflow = TextOverflow.Ellipsis) }) } }
                Box1("Password", s.pass, Icons.Outlined.Key, KeyboardType.Password, show, { show = !show }) { d.secret = s.copy(pass = it) }
                Strength(s.pass, Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
                TextButton(onClick = { maker = true }, Modifier.padding(horizontal = 12.dp)) { Icon(Icons.Outlined.AutoFixHigh, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Make a strong one") }
                Box1("Website", d.url, Icons.Outlined.Link, KeyboardType.Uri) { d.url = it }
            }
            Kept.CARD -> {
                Box1("Number", s.pass, Icons.Outlined.CreditCard, KeyboardType.Number, look = CardNumber) { d.secret = s.copy(pass = it.filter { c -> c.isDigit() }.take(19)) }
                Box1("Name on the card", s.user, Icons.Outlined.Person, KeyboardType.Text) { d.secret = s.copy(user = it) }
                Row { Box(Modifier.weight(1f)) { Box1("Valid until", s.until, Icons.Outlined.Event, KeyboardType.Number, hint = "MM/YY") { t -> val n = t.filter { it.isDigit() }.take(4); d.secret = s.copy(until = if (n.length > 2 || (n.length == 2 && t.length > s.until.length)) n.take(2) + "/" + n.drop(2) else n) } }
                    Box(Modifier.weight(1f)) { Box1("Code", s.code, null, KeyboardType.NumberPassword, show, { show = !show }) { d.secret = s.copy(code = it.take(4)) } } }
                Box1("PIN", s.pin, Icons.Outlined.Dialpad, KeyboardType.NumberPassword, show, { show = !show }) { d.secret = s.copy(pin = it.take(12)) }
            }
            Kept.WIFI -> { Box1("Password", s.pass, Icons.Outlined.Key, KeyboardType.Password, show, { show = !show }) { d.secret = s.copy(pass = it) }; Strength(s.pass, Modifier.padding(horizontal = 24.dp, vertical = 4.dp)); TextButton(onClick = { maker = true }, Modifier.padding(horizontal = 12.dp)) { Icon(Icons.Outlined.AutoFixHigh, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Make a strong one") } }
            Kept.NOTE -> {}
        }
        Gap(8); if (k != Kept.NOTE) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        Writing(s.note, { d.secret = s.copy(note = it) }, if (k == Kept.NOTE) "What should stay secret" else "Note: security questions, recovery codes", minLines = if (k == Kept.NOTE) 10 else 3, voice = false)
        Gap(40)
    }
    if (maker) MakerSheet(k == Kept.WIFI, { maker = false }) { d.secret = d.secret.copy(pass = it); show = true }
}

/** Spaces after every four digits of a card number while it is typed. */
private object CardNumber : VisualTransformation {
    override fun filter(text: AnnotatedString): androidx.compose.ui.text.input.TransformedText {
        val out = text.text.chunked(4).joinToString(" ")
        return androidx.compose.ui.text.input.TransformedText(AnnotatedString(out), object : androidx.compose.ui.text.input.OffsetMapping {
            override fun originalToTransformed(offset: Int) = if (offset == 0) 0 else offset + (offset - 1) / 4
            override fun transformedToOriginal(offset: Int) = (offset - offset / 5).coerceIn(0, text.length)
        })
    }
}

/** One line of a form in the vault. Nothing typed here is offered to the keyboard to learn, and there is no microphone. */
@Composable
private fun Box1(label: String, value: String, icon: ImageVector?, type: KeyboardType, show: Boolean = true, onShow: (() -> Unit)? = null, look: VisualTransformation? = null, hint: String = "", onChange: (String) -> Unit) =
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp), label = { Text(label) }, placeholder = if (hint.isBlank()) null else { { Text(hint) } }, singleLine = true, shape = RoundedCornerShape(18.dp), leadingIcon = icon?.let { { Icon(it, null) } },
        textStyle = if (onShow != null) MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace) else MaterialTheme.typography.bodyLarge, visualTransformation = look ?: if (show) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = type, imeAction = ImeAction.Next), trailingIcon = onShow?.let { { IconButton(onClick = it) { Icon(if (show) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (show) "Hide" else "Show") } } })

/** Makes a password: how long, with what in it, or one that can be read out. */
@Composable
private fun MakerSheet(easy: Boolean, onDismiss: () -> Unit, onUse: (String) -> Unit) {
    var len by rememberSaveable { mutableIntStateOf(20) }; var digits by rememberSaveable { mutableStateOf(true) }; var signs by rememberSaveable { mutableStateOf(true) }; var say by rememberSaveable { mutableStateOf(easy) }; var round by remember { mutableIntStateOf(0) }
    val pass = remember(len, digits, signs, say, round) { PasswordCheck.make(len, digits, signs, say) }
    Sheet(onDismiss) { Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 20.dp)) {
        Text("A new password", style = MaterialTheme.typography.titleLarge); Gap(12)
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(20.dp)).padding(start = 18.dp, top = 14.dp, bottom = 14.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) { Text(coloured(pass), Modifier.weight(1f), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleLarge); IconButton(onClick = { round++ }) { Icon(Icons.Outlined.Refresh, "Another one") } }
        Gap(8); Strength(pass); Gap(8)
        Row { Text("Length", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge); Text("${pass.length}", style = MaterialTheme.typography.labelLarge) }
        Slider(len.toFloat(), { len = it.toInt() }, valueRange = 8f..40f)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(say, { say = !say }, label = { Text("Easy to say") }); FilterChip(digits, { digits = !digits }, label = { Text("Digits") }); FilterChip(signs && !say, { signs = !signs }, enabled = !say, label = { Text("Signs") }) }
        Gap(12); Button(onClick = { onDismiss(); onUse(pass) }, Modifier.fillMaxWidth().height(50.dp)) { Text("Use it") }
    } }
}
