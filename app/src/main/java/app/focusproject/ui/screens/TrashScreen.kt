package app.focusproject.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.TrashItem
import app.focusproject.data.TrashKind
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.backOrHome
import java.text.DateFormat
import java.util.Date

/** Everything deleted, with who deleted it, and a button to put each back. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(vm: AppViewModel, nav: NavHostController) {
    var items by remember { mutableStateOf<List<TrashItem>?>(null) }
    var kind by remember { mutableStateOf<TrashKind?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(reload) { items = vm.repo.trash() }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Recycle bin") }, navigationIcon = {
            IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        })
    }) { pad ->
        val all = items
        val shown = all?.filter { kind == null || it.kind == kind }.orEmpty()
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("Nothing is erased when you delete it. Everything stays here for ever, until you put it back.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                val kinds = all?.map { it.kind }?.distinct().orEmpty()
                if (kinds.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(kind == null, { kind = null }, label = { Text("All (${all?.size ?: 0})") })
                    kinds.forEach { k -> FilterChip(kind == k, { kind = k }, label = { Text("${k.label} (${all!!.count { it.kind == k }})") }) }
                }
            }
            if (all != null && shown.isEmpty()) item { app.focusproject.ui.EmptyState(Icons.Outlined.RestoreFromTrash, "The recycle bin is empty", "What you delete comes here, and one tap puts it back.") }
            items(shown, key = { it.kind.name + it.id }) { t ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t.title, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                            Text(listOf(t.kind.label, t.where).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                            Text("Deleted ${fmt.format(Date(t.deletedAt))} by ${t.deletedBy}", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { vm.run { vm.repo.restoreItem(t.kind, t.id); vm.toast("${t.kind.label} restored"); reload++ } }) {
                            Icon(Icons.Outlined.RestoreFromTrash, "Restore ${t.title}")
                        }
                    }
                }
            }
        }
    }
}
