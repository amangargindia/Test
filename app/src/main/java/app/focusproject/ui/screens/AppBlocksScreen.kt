package app.focusproject.ui.screens

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.strict.AppBlockPolicy
import app.focusproject.strict.AppBlocks
import app.focusproject.strict.LockControl
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.SectionTitle
import app.focusproject.ui.backOrHome
import app.focusproject.ui.rememberNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

internal fun blockLeft(ms: Long): String {
    val h = ms / 3_600_000
    val d = h / 24
    return when {
        d >= 1 -> "${d}d ${h % 24}h"
        h >= 1 -> "${h}h ${(ms / 60_000) % 60}m"
        else -> "${(ms + 59_999) / 60_000}m"
    }
}

private val lengths = listOf("1 hour" to 1L, "4 hours" to 4L, "1 day" to 24L, "3 days" to 72L, "1 week" to 168L, "2 weeks" to 336L, "30 days" to 720L)

/**
 * Long app blocks: pick apps and a length. A block cannot be lifted or shortened, only made longer, and it
 * survives restarts. While one runs, Focus cannot be uninstalled and its protection cannot be switched off.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppBlocksScreen(vm: AppViewModel, nav: NavHostController) {
    val ctx = LocalContext.current
    val blocks = remember { AppBlocks.of(ctx) }
    val status = rememberStrictStatus()
    val now = rememberNow(1000)
    val running = remember(now) { blocks.remaining().toList().sortedBy { it.second } }
    var picking by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf(setOf<String>()) }
    var hours by remember { mutableStateOf(24L) }
    var custom by remember { mutableStateOf("") }
    var customDays by remember { mutableStateOf(true) }
    var filter by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    var extending by remember { mutableStateOf<String?>(null) }
    val apps by produceState(emptyList<Pair<String, String>>()) {
        value = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            val mustWork = LockControl.defaultHome(ctx) + LockControl.keyboards(ctx)
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                .distinctBy { it.first }.filter { AppBlockPolicy.blockable(it.first, ctx.packageName, mustWork) }
                .sortedBy { it.second.lowercase() }
        }
    }
    val labels = apps.toMap()
    fun label(p: String) = labels[p] ?: runCatching { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(p, 0)).toString() }.getOrDefault(p)
    val customHours = custom.toLongOrNull()?.let { if (customDays) it * 24 else it }
    val length = (customHours ?: hours).coerceIn(1, AppBlocks.MAX_MS / 3_600_000)

    Scaffold(topBar = {
        TopAppBar(title = { Text("App blocks") }, navigationIcon = {
            IconButton(onClick = { if (picking) picking = false else nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
            item {
                Text("Block apps for hours, days or weeks, outside any focus session. A block cannot be switched off or shortened, " +
                    "only made longer, and it carries on after a restart. The blocked apps' notifications wait until it ends.",
                    style = MaterialTheme.typography.bodyMedium)
                if (!status.accessibility || !status.admin) {
                    Gap()
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Warning, null); HGap(12)
                            Column(Modifier.weight(1f)) {
                                Text("Set up the focus lock first: " + listOfNotNull("app lock (accessibility)".takeIf { !status.accessibility }, "phone admin".takeIf { !status.admin }).joinToString(" and ") +
                                    ". Without them a block could be switched off or not enforced.", style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = { nav.navigate("strict") }) { Text("Open Focus lock setup") }
                            }
                        }
                    }
                }
            }
            if (!picking) {
                item { SectionTitle(if (running.isEmpty()) "No apps blocked" else "Blocked now") }
                items(running, key = { it.first }) { (pkg, left) ->
                    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Block, null, tint = MaterialTheme.colorScheme.error); HGap(12)
                            Column(Modifier.weight(1f)) {
                                Text(label(pkg), style = MaterialTheme.typography.titleSmall)
                                Text("${blockLeft(left)} left, until ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(System.currentTimeMillis() + left))}",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { extending = pkg }) { Text("Extend") }
                        }
                    }
                }
                item {
                    Gap()
                    Button(onClick = { picking = true; chosen = emptySet() }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Outlined.Block, null); HGap(); Text("Block apps") }
                    Gap()
                    Text("Settings, app stores, installers, the phone and dialer, contacts, the home screen, keyboards and Focus itself cannot be blocked, " +
                        "so the phone always stays usable. While a block runs, the Settings pages that would switch Focus off are closed.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                item {
                    SectionTitle("How long")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        lengths.forEach { (l, h) -> FilterChip(custom.isBlank() && hours == h, { hours = h; custom = "" }, label = { Text(l) }) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(custom, { custom = it.filter(Char::isDigit).take(4) }, Modifier.weight(1f), label = { Text("Or a number") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        HGap()
                        FilterChip(customDays, { customDays = true }, label = { Text("days") }); HGap(4)
                        FilterChip(!customDays, { customDays = false }, label = { Text("hours") })
                    }
                    Text("At most 60 days.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SectionTitle("Apps (${chosen.size} chosen)")
                    OutlinedTextField(filter, { filter = it }, label = { Text("Search apps") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Gap()
                }
                items(apps.filter { filter.isBlank() || it.second.contains(filter, true) }, key = { it.first }) { (pkg, name) ->
                    Row(Modifier.fillMaxWidth().clickable { chosen = if (pkg in chosen) chosen - pkg else chosen + pkg }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(pkg in chosen, null); HGap(); Text(name, Modifier.weight(1f))
                        blocks.leftMs(pkg).takeIf { it > 0 }?.let { Text("${blockLeft(it)} left", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    }
                }
                item {
                    Gap()
                    Button(enabled = chosen.isNotEmpty(), onClick = { confirm = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Block ${chosen.size} app${if (chosen.size == 1) "" else "s"} for ${blockLeft(length * 3_600_000)}")
                    }
                    Gap(48)
                }
            }
        }
    }

    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        icon = { Icon(Icons.Outlined.Block, null) },
        title = { Text("Block for ${blockLeft(length * 3_600_000)}?") },
        text = {
            Text("${chosen.joinToString { label(it) }} will not open until " +
                "${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(System.currentTimeMillis() + length * 3_600_000))}. " +
                "This cannot be undone or shortened, only extended. Apps already blocked for longer keep their longer block.")
        },
        confirmButton = {
            TextButton(onClick = {
                LockControl.block(ctx, chosen, length * 3_600_000)
                confirm = false; picking = false; vm.toast("Blocked")
            }) { Text("Block") }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
    )
    extending?.let { pkg ->
        AlertDialog(
            onDismissRequest = { extending = null },
            title = { Text("Extend ${label(pkg)}") },
            text = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("1 hour" to 1L, "1 day" to 24L, "3 days" to 72L, "1 week" to 168L).forEach { (l, h) ->
                        OutlinedButton(onClick = { LockControl.extendBlock(ctx, pkg, h * 3_600_000); extending = null; vm.toast("Extended") }) { Text("+$l") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { extending = null }) { Text("Close") } },
        )
    }
}
