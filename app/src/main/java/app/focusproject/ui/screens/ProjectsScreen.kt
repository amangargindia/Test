package app.focusproject.ui.screens

import app.focusproject.ui.glide
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import app.focusproject.ui.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.data.Project
import app.focusproject.data.ProjectStatus
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ColorDot
import app.focusproject.ui.ColorPicker
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.HabitPalette
import app.focusproject.ui.Routes
import app.focusproject.ui.asColor
import app.focusproject.ui.backOrHome
import app.focusproject.ui.formatDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectsScreen(vm: AppViewModel, nav: NavHostController, startCreating: Boolean = false) {
    val projects by vm.projects.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    var create by remember { mutableStateOf(startCreating) }
    var edit by remember { mutableStateOf<Project?>(null) }
    var confirmComplete by remember { mutableStateOf<Project?>(null) }
    var confirmDelete by remember { mutableStateOf<Project?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Projects") }, navigationIcon = {
                IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
            })
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { create = true }, icon = { Icon(Icons.Outlined.Add, "Add project") }, text = { Text("Project") })
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
            item {
                Text("Keep as many projects open as you need and switch between them from the project name on Home. The one you switch to is shown across the app; a running timer keeps running.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Gap(12)
            }
            items(app.focusproject.addons.AddOns.all, key = { "addon-" + it.id }) { a ->
                Card(onClick = { app.focusproject.addons.AddOns.show(a) }, Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        ColorDot(a.color, 16); HGap(12)
                        Column { Text(a.name, style = MaterialTheme.typography.titleMedium); Text(a.status(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
            items(projects, key = { it.id }) { p ->
                val active = p.status == ProjectStatus.ACTIVE
                var menu by remember { mutableStateOf(false) }
                Card(
                    glide().fillMaxWidth().padding(vertical = 4.dp),
                    colors = if (active) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else CardDefaults.cardColors(),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        ColorDot(p.color.asColor(), 16)
                        HGap(12)
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                when (p.status) {
                                    ProjectStatus.ACTIVE -> "Shown now"
                                    ProjectStatus.COMPLETED -> "Completed ${p.completedAt?.let { formatDate(it) } ?: ""}"
                                    else -> "Open"
                                },
                                style = MaterialTheme.typography.labelMedium, color = if (active) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Options") }
                            DropdownMenu(menu, { menu = false }) {
                                if (!active) DropdownMenuItem(text = { Text(if (p.status == ProjectStatus.COMPLETED) "Reopen and switch to it" else "Switch to it") },
                                    onClick = { menu = false; vm.run { vm.repo.activateProject(p.id); nav.navigate(Routes.HOME) { popUpTo(0) } } })
                                DropdownMenuItem(text = { Text("Edit") }, onClick = { menu = false; edit = p })
                                if (p.status != ProjectStatus.COMPLETED && running?.projectId != p.id)
                                    DropdownMenuItem(text = { Text("Complete project") }, onClick = { menu = false; confirmComplete = p })
                                if (p.status == ProjectStatus.COMPLETED)
                                    DropdownMenuItem(text = { Text("Play the ending") }, onClick = { menu = false; nav.navigate(Routes.cinematic(p.id)) })
                                if (!active) DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; confirmDelete = p })
                            }
                        }
                    }
                }
            }
        }
    }

    if (create || edit != null) ProjectDialog(edit, onDismiss = { create = false; edit = null }) { name, desc, color, phase ->
        val e = edit
        vm.run {
            if (e == null) { vm.repo.createProject(name, desc, color, phase); nav.navigate(Routes.HOME) { popUpTo(0) } }
            else vm.repo.updateProject(e.id, name, desc, color)
        }
        create = false; edit = null
    }
    confirmComplete?.let { p ->
        AlertDialog(
            onDismissRequest = { confirmComplete = null },
            title = { Text("Complete ${p.name}?") },
            text = { Text("All phases are marked done and the ending plays. You can reopen the project later.") },
            confirmButton = { TextButton(onClick = {
                confirmComplete = null
                vm.run { vm.repo.completeProject(p.id); nav.navigate(Routes.cinematic(p.id)) }
            }) { Text("Complete") } },
            dismissButton = { TextButton(onClick = { confirmComplete = null }) { Text("Cancel") } },
        )
    }
    confirmDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete ${p.name}?") },
            text = { Text("The project is hidden. Its data stays in backups and in the database, and logged sessions are kept.") },
            confirmButton = { TextButton(onClick = { confirmDelete = null; vm.run { vm.repo.deleteProject(p.id) } }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ProjectDialog(existing: Project?, onDismiss: () -> Unit, onSave: (String, String, Long, String) -> Unit) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var desc by remember { mutableStateOf(existing?.description ?: "") }
    var color by remember { mutableStateOf(existing?.color ?: HabitPalette[7].second) }
    var phase by remember { mutableStateOf("Phase 1") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New project" else "Edit project") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Gap()
                OutlinedTextField(desc, { desc = it }, label = { Text("Description (optional)") }, modifier = Modifier.fillMaxWidth())
                if (existing == null) {
                    Gap()
                    OutlinedTextField(phase, { phase = it }, label = { Text("First phase") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Gap()
                    Text("The new project becomes the active one.", style = MaterialTheme.typography.bodySmall)
                }
                Gap(12)
                ColorPicker(color) { color = it }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name, desc, color, phase) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
