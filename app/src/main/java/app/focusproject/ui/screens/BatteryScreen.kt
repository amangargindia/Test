package app.focusproject.ui.screens

import app.focusproject.ui.openFirst
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavHostController
import app.focusproject.api.ApiService
import app.focusproject.bubble.BubbleService
import app.focusproject.bubble.LifeBallService
import app.focusproject.power.Housekeeping
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.SectionTitle
import app.focusproject.ui.backOrHome
import app.focusproject.ui.life.Segments

/** What Focus does when nobody is looking at it: what it did lately, what is always on, and what to turn off. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatteryScreen(vm: AppViewModel, nav: NavHostController) {
    val app = vm.app; val prefs = app.prefs; val context = LocalContext.current
    @Suppress("UNUSED_VARIABLE") val tick by prefs.changes.collectAsState()
    var again by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { again++ }
    var span by remember { mutableIntStateOf(0) }
    val rows = remember(span, again) { app.workLog.rows(if (span == 0) 1 else 7) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Scaffold(topBar = { TopAppBar(title = { Text("Battery") }, navigationIcon = { IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            SectionTitle("Work in the background")
            Segments(listOf("Today", "7 days"), span, Modifier.layout { m, c -> val p = m.measure(c.copy(maxWidth = c.maxWidth + 32.dp.roundToPx(), minWidth = 0)); layout(c.maxWidth, p.height) { p.place(-16.dp.roundToPx(), 0) } }) { span = it }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(if (rows.isEmpty()) "Nothing yet" else lasted(rows.sumOf { it.ms }), style = MaterialTheme.typography.headlineMedium)
                    Text(if (rows.isEmpty()) "Focus has not worked in the background ${if (span == 0) "today" else "this week"}." else "of work in ${rows.sumOf { it.times }} short bursts, the rest of the time asleep", style = MaterialTheme.typography.bodyMedium, color = muted)
                    val most = rows.maxOfOrNull { it.ms }?.coerceAtLeast(1) ?: 1
                    rows.forEach { r ->
                        Gap(12)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(r.what, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text("${r.times} ${if (r.times == 1) "time" else "times"}  ·  ${lasted(r.ms)}", style = MaterialTheme.typography.bodySmall, color = muted)
                        }
                        Gap(4)
                        Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
                            Box(Modifier.fillMaxWidth((r.ms.toFloat() / most).coerceIn(0.01f, 1f)).height(4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                        }
                    }
                }
            }
            SectionTitle("Limits")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Line("Heavy work only while charging", "Backups, uploads and search indexes wait for the charger. Without it they run after a change, at most every half hour, and never on a low battery.", prefs.workCharging) {
                        prefs.workCharging = it; Housekeeping.plan(app); app.drive.schedule()
                    }
                }
            }
            SectionTitle("Always there")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    val lock = remember(again) { StrictStatus.read(context).accessibility }
                    Line("Focus lock", if (lock) "Allowed. It asks Android for nothing until a block or a lock runs, then looks only at which app is in front. Turn it off in the phone's accessibility settings." else "Not allowed, so it uses nothing.", lock, null)
                    HorizontalDivider()
                    Line("Study bubble", "A small window over other apps. It moves only while a session runs and the screen is on.", prefs.bubble) { on -> prefs.bubble = on; if (on) BubbleService.start(context) else BubbleService.stop(context) }
                    HorizontalDivider()
                    Line("Life ball", "A still picture over other apps: it costs memory, hardly any battery.", prefs.lifeBall) { on ->
                        if (on && !LifeBallService.canShow(context)) context.openFirst(LifeBallService.permissionIntent(context))
                        prefs.lifeBall = on; if (on) LifeBallService.start(context) else LifeBallService.stop(context)
                    }
                    HorizontalDivider()
                    Line("AI access", "Lets other AI apps reach Focus on this phone. It keeps a small server waiting, so leave it off unless you use it.", prefs.apiEnabled) { prefs.apiEnabled = it; ApiService.sync(context) }
                }
            }
            SectionTitle("This phone")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    val free = remember(again) { runCatching { context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false) }
                    Text(if (free) "Android lets Focus run without battery limits" else "Android limits what Focus may do in the background", style = MaterialTheme.typography.bodyLarge)
                    Text("Reminders, timers and focus locks use exact alarms and work either way.", style = MaterialTheme.typography.bodySmall, color = muted)
                    Gap(8)
                    OutlinedButton(onClick = { runCatching { context.startActivity(appInfo(context)) } }) { Text("Focus in the phone's settings") }
                }
            }
            Gap(32)
        }
    }
}

private fun appInfo(context: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

/** "0.4 s", "12 s", "3 min 5 s". */
internal fun lasted(ms: Long): String = when {
    ms < 10_000 -> "%.1f s".format(java.util.Locale.ENGLISH, ms / 1000.0)
    ms < 60_000 -> "${ms / 1000} s"
    else -> "${ms / 60_000} min" + (ms % 60_000 / 1000).let { if (it > 0) " $it s" else "" }
}

@Composable
private fun Line(title: String, detail: String, on: Boolean, onChange: ((Boolean) -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onChange != null) Switch(on, onChange)
    }
}
