package app.focusproject.ui.screens

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavHostController
import app.focusproject.BuildConfig
import app.focusproject.strict.AppLockService
import app.focusproject.strict.LockPolicy
import app.focusproject.strict.StrictLock
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.SectionTitle
import app.focusproject.ui.backOrHome
import app.focusproject.ui.rememberNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the strict lock needs from the phone, read fresh each time. */
data class StrictStatus(
    val accessibility: Boolean,
    val notifications: Boolean,
    val battery: Boolean,
    /** The app lock is on an accessibility shortcut (volume keys, button, quick settings): it could be switched off. */
    val onShortcut: Boolean,
) {
    val ready get() = accessibility && notifications && battery && !onShortcut

    companion object {
        fun read(ctx: Context): StrictStatus {
            val me = ComponentName(ctx, AppLockService::class.java)
            val names = setOf(me.flattenToString(), me.flattenToShortString())
            fun secure(key: String) = runCatching { Settings.Secure.getString(ctx.contentResolver, key) }.getOrNull().orEmpty()
            val enabled = secure(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).split(':').any { it in names }
            val shortcut = listOf("accessibility_shortcut_target_service", "accessibility_button_targets", "accessibility_qs_targets",
                "accessibility_gesture_targets").any { k -> secure(k).split(':').any { it in names } }
            val listener = ctx.packageName in NotificationManagerCompat.getEnabledListenerPackages(ctx)
            val battery = ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
            return StrictStatus(enabled, listener, battery, shortcut)
        }
    }
}

/** Re-reads the status whenever the screen comes back (after a trip to the phone's settings). */
@Composable
fun rememberStrictStatus(): StrictStatus {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var status by remember { mutableStateOf(StrictStatus.read(ctx)) }
    LaunchedEffect(owner) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { status = StrictStatus.read(ctx) } }
    return status
}

private fun open(ctx: Context, vararg intents: Intent) {
    for (i in intents) if (runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
}

private fun appDetails(ctx: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))

// ======================= Setup screen (Settings > Focus lock) =======================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StrictSetupScreen(vm: AppViewModel, nav: NavHostController) {
    val ctx = LocalContext.current
    val lock = remember { StrictLock.of(ctx) }
    val status = rememberStrictStatus()
    val now = rememberNow(1000)
    val active = remember(now) { lock.active }
    var allowed by remember { mutableStateOf(lock.allowed) }
    var filter by remember { mutableStateOf("") }
    val apps by produceState(emptyList<Pair<String, String>>()) {
        value = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                .distinctBy { it.first }.filter { it.first != ctx.packageName }.sortedBy { it.second.lowercase() }
        }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Focus lock") }, navigationIcon = {
            IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
            item { LockBanner(); HeldSummary() }
            item {
                Text("While a focus lock runs, only the apps you allow below can be opened and other apps' notifications wait " +
                    "until it ends. Each session lets you choose whether to lock and for how long. A running lock cannot be " +
                    "switched off or shortened, only made longer.", style = MaterialTheme.typography.bodyMedium)
                SectionTitle("Set up this phone")
                StepRow("Allow restricted settings", true,
                    "Android 13 and newer: if the app lock is greyed out in Accessibility, open App info, tap the menu (three dots, top right) and choose \"Allow restricted settings\".",
                    "Open App info") { open(ctx, appDetails(ctx)) }
                StepRow("App lock (accessibility)", status.accessibility,
                    "Settings > Accessibility > Downloaded apps (Installed apps) > Focus app lock > On.",
                    "Open Accessibility") { open(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                StepRow("Notification block", status.notifications,
                    "Allow notification access for Focus notification block.",
                    "Open notification access") {
                    val listener = ComponentName(ctx, app.focusproject.strict.NotificationBlocker::class.java)
                    open(ctx,
                        Intent("android.settings.NOTIFICATION_LISTENER_DETAIL_SETTINGS")
                            .putExtra("android.provider.extra.NOTIFICATION_LISTENER_COMPONENT_NAME", listener.flattenToString()),
                        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
                StepRow("No battery limits", status.battery,
                    "So OxygenOS does not stop the lock: battery use Unrestricted.",
                    "Allow") { open(ctx, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")), appDetails(ctx)) }
                StepRow("Not on a shortcut", !status.onShortcut,
                    "The app lock must not be on the accessibility shortcut (volume keys or button), or it could be switched off with it. Remove it there.",
                    "Open Accessibility") { open(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                Text("OnePlus: also open App info > Battery and turn on \"Allow auto launch\" and \"Allow background activity\", " +
                    "and in Recents pull Focus down (or use its menu) to lock it, so cleaning Recents does not close it.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { open(ctx, appDetails(ctx)) }) { Text("Open App info") }

                SectionTitle("Defaults for new sessions")
                var dApps by remember { mutableStateOf(lock.defaultApps) }
                var dNotif by remember { mutableStateOf(lock.defaultNotifications) }
                var dSilence by remember { mutableStateOf(lock.defaultSilence) }
                SwitchRow("Lock apps", dApps) { dApps = it; lock.defaultApps = it }
                SwitchRow("Block notifications", dNotif) { dNotif = it; lock.defaultNotifications = it }
                SwitchRow("Silence the phone (Do Not Disturb; calls from starred contacts and alarms still ring)", dSilence) { dSilence = it; lock.defaultSilence = it }

                SectionTitle("Allowed apps")
                Text(if (active) "A lock is running: apps can be taken off the list, not added." else
                    "Ticked apps stay usable during a lock, and their notifications come through. Calls, the dialer, contacts, " +
                        "the home screen and keyboards always work. Settings, app stores, installers and phone managers can " +
                        "never be allowed.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Gap()
                OutlinedTextField(filter, { filter = it }, label = { Text("Search apps") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Gap()
            }
            val shown = apps.filter { filter.isBlank() || it.second.contains(filter, true) }
            items(shown, key = { it.first }) { (pkg, label) ->
                val never = pkg in LockPolicy.neverAllowable
                val always = pkg in LockPolicy.alwaysAllowed
                val on = always || pkg in allowed
                val canChange = !never && !always && (!active || on)
                Row(Modifier.fillMaxWidth().clickable(enabled = canChange) {
                    lock.allowed = if (on) allowed - pkg else allowed + pkg; allowed = lock.allowed
                }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(on && !never, null, enabled = canChange)
                    HGap()
                    Column(Modifier.weight(1f)) {
                        Text(label)
                        when {
                            never -> Text("Never allowed during a lock", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            always -> Text("Always allowed", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item { Gap(48) }
        }
    }
}

@Composable
private fun StepRow(title: String, done: Boolean, help: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Icon(if (done) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline, null, Modifier.size(22.dp),
            tint = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
        HGap(12)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (!done) {
                Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text(action) }
            }
        }
    }
}

@Composable
private fun SwitchRow(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        HGap()
        Switch(on, onChange)
    }
}

// ======================= On the start screen =======================

/** The lock choices for one session; [start] is called once the timer has started. */
class StrictChoice(val apps: Boolean, val notifications: Boolean, val silence: Boolean, val minutes: Int) {
    val any get() = apps || notifications
    fun start(ctx: Context) {
        if (!BuildConfig.STRICT || !any) return
        val lock = StrictLock.of(ctx)
        if (!lock.active) lock.clearHeld()
        lock.start(minutes * 60_000L, apps, notifications, silence && notifications)
    }
}

/**
 * Daksh build: switches for this session's lock. Returns the choice, or null when the lock is wanted but the phone
 * is not set up (the Start button then waits).
 */
@Composable
fun StrictSessionSection(nav: NavHostController, suggestedMinutes: Int?, onChoice: (StrictChoice?) -> Unit) {
    if (!BuildConfig.STRICT) { LaunchedEffect(Unit) { onChoice(StrictChoice(false, false, false, 0)) }; return }
    val ctx = LocalContext.current
    val lock = remember { StrictLock.of(ctx) }
    val status = rememberStrictStatus()
    var apps by remember { mutableStateOf(lock.defaultApps) }
    var notifs by remember { mutableStateOf(lock.defaultNotifications) }
    var silence by remember { mutableStateOf(lock.defaultSilence) }
    var minutes by remember { mutableIntStateOf(suggestedMinutes ?: lock.defaultMinutes) }
    var touched by remember { mutableStateOf(false) }
    LaunchedEffect(suggestedMinutes) { if (!touched && suggestedMinutes != null) minutes = suggestedMinutes }
    val needsSetup = (apps && (!status.accessibility || status.onShortcut)) || (notifs && !status.notifications) || ((apps || notifs) && !status.battery)
    LaunchedEffect(apps, notifs, silence, minutes, needsSetup) {
        onChoice(if (needsSetup) null else StrictChoice(apps, notifs, silence, minutes))
    }

    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Lock, null); HGap()
                Text("Focus lock for this session", style = MaterialTheme.typography.titleSmall)
            }
            SwitchRow("Lock apps (only allowed apps open)", apps) { apps = it }
            SwitchRow("Block notifications", notifs) { notifs = it }
            if (notifs) SwitchRow("Silence the phone (Do Not Disturb)", silence) { silence = it }
            if (apps || notifs) {
                Text("Lock for $minutes min", style = MaterialTheme.typography.bodyMedium)
                Slider(minutes.toFloat(), { minutes = (it / 5).toInt().coerceAtLeast(1) * 5; touched = true }, valueRange = 5f..240f, steps = 46)
                Text("It stays on for this long even if the session ends early, and cannot be switched off.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (needsSetup) {
                    Gap()
                    Text("The lock is not set up on this phone yet.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { nav.navigate("strict") }) { Text("Set up the focus lock") }
                }
            }
            TextButton(onClick = { nav.navigate("strict") }) { Text("Allowed apps") }
        }
    }
}

// ======================= Banner =======================

/** Daksh build: shows a running lock, with a way to make it longer. Nothing in the normal app. */
@Composable
fun LockBanner(modifier: Modifier = Modifier) {
    if (!BuildConfig.STRICT) return
    val ctx = LocalContext.current
    val lock = remember { StrictLock.of(ctx) }
    val now = rememberNow(1000)
    val left = remember(now) { lock.remainingMs() }
    if (left <= 0) return
    val apps = lock.appsLocked; val notifs = lock.notificationsBlocked
    Card(modifier.fillMaxWidth().padding(bottom = 12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Lock, null); HGap(12)
            Column(Modifier.weight(1f)) {
                val m = (left + 59_999) / 60_000
                Text("Focus lock: $m min left", style = MaterialTheme.typography.titleSmall)
                Text(listOfNotNull("apps locked".takeIf { apps }, "notifications held".takeIf { notifs }).joinToString(", "),
                    style = MaterialTheme.typography.bodySmall)
            }
            FilledTonalButton(onClick = { lock.extend(15 * 60_000L) }) { Text("+15 min") }
        }
    }
}

/** After a lock: which apps' notifications were held back (they come back by themselves). */
@Composable
fun HeldSummary() {
    if (!BuildConfig.STRICT) return
    val ctx = LocalContext.current
    val lock = remember { StrictLock.of(ctx) }
    val now = rememberNow(5000)
    var dismissed by remember { mutableStateOf(false) }
    val held = remember(now, dismissed) { if (lock.active) emptyMap() else lock.held() }
    if (held.isEmpty()) return
    Card(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Held back during your last lock", style = MaterialTheme.typography.titleSmall)
            Text(held.entries.sortedByDescending { it.value }.joinToString(", ") { "${it.key} ${it.value}" }, style = MaterialTheme.typography.bodySmall)
            Text("They are back in your notifications now.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { lock.clearHeld(); dismissed = true }) { Text("Dismiss") }
        }
    }
}
