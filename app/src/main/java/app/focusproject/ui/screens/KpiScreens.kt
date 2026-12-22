package app.focusproject.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import app.focusproject.ui.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.focusproject.data.Habit
import app.focusproject.data.Kpi
import app.focusproject.data.KpiEntry
import app.focusproject.data.KpiKind
import app.focusproject.kpi.DayResult
import app.focusproject.kpi.KpiStats
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.EmptyState
import app.focusproject.ui.Gap
import app.focusproject.ui.HGap
import app.focusproject.ui.SectionTitle
import app.focusproject.ui.backOrHome
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private fun Kpi.createdDay(): LocalDate = Instant.ofEpochMilli(createdAt).atZone(ZoneId.systemDefault()).toLocalDate()

@Composable
private fun resultColor(r: DayResult?): Color = when (r) {
    DayResult.GOOD -> MaterialTheme.colorScheme.primary
    DayResult.SLIP -> MaterialTheme.colorScheme.error
    DayResult.RECORDED -> MaterialTheme.colorScheme.tertiary
    null -> MaterialTheme.colorScheme.surfaceVariant
}

// ======================= List =======================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KpisScreen(vm: AppViewModel, nav: NavHostController) {
    val project by vm.activeProject.collectAsStateWithLifecycle()
    val allKpis by vm.kpis.collectAsStateWithLifecycle()
    val entries by vm.kpiEntries.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val kpis = remember(allKpis, project?.id) { allKpis.filter { it.projectId == project?.id } }
    val habits = remember(habitById, project?.id) { habitById.values.filter { it.projectId == project?.id && it.deletedAt == null }.sortedBy { it.name } }
    var editing by remember { mutableStateOf<Kpi?>(null) }
    var adding by remember { mutableStateOf(false) }
    val today = LocalDate.now()

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("KPIs") }, navigationIcon = {
                IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
            })
        },
        floatingActionButton = { if (project != null) FloatingActionButton(onClick = { adding = true }) { Icon(Icons.Outlined.Add, "New KPI") } },
    ) { pad ->
        if (kpis.isEmpty()) {
            Column(Modifier.padding(pad).fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                EmptyState(Icons.Outlined.Insights, "No KPIs yet",
                    "A KPI is anything you want to track each day: done or not (\"Studied before 9\"), something to avoid " +
                        "(\"Phone in bed\"), or a number (\"Pages read\", \"Hours of sleep\"). Attach it to a habit and record it daily.")
                TextButton(onClick = { adding = true }) { Text("Create a KPI") }
            }
            return@Scaffold
        }
        val recordedToday = kpis.count { k -> entries[k.id].orEmpty().any { it.day == today.toEpochDay() } }
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 8.dp, 16.dp, 96.dp)) {
            item {
                Text("Today: $recordedToday of ${kpis.size} recorded", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val groups = kpis.groupBy { it.habitId?.takeIf { id -> habitById[id]?.deletedAt == null } }
            val order = habits.map { it.id as String? }.filter { it in groups } + listOfNotNull(null.takeIf { groups.containsKey(null) })
            order.forEach { hid ->
                item(key = "h:$hid") { SectionTitle(hid?.let { habitById[it]?.name } ?: "Whole project") }
                items(groups[hid].orEmpty(), key = { it.id }) { k ->
                    KpiRow(vm, k, entries[k.id].orEmpty(), today, onOpen = { nav.navigate("kpi/${k.id}") })
                }
            }
        }
    }
    if (adding && project != null) KpiEditDialog(null, habits, onDismiss = { adding = false }) { name, kind, neg, unit, target, habitId ->
        adding = false
        vm.run { vm.repo.createKpi(project!!.id, habitId, name, kind, neg, unit, target) }
    }
    editing?.let { k ->
        KpiEditDialog(k, habits, onDismiss = { editing = null }) { name, _, neg, unit, target, habitId ->
            editing = null
            vm.run { vm.repo.updateKpi(k.copy(name = name, negative = neg, unit = unit, target = target, habitId = habitId)) }
        }
    }
}

@Composable
private fun KpiRow(vm: AppViewModel, k: Kpi, entries: List<KpiEntry>, today: LocalDate, onOpen: () -> Unit) {
    val summary = remember(k, entries, today) { KpiStats.summary(k, entries, today, k.createdDay()) }
    val todayEntry = entries.firstOrNull { it.day == today.toEpochDay() }
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onOpen)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(k.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(KpiStats.goal(k) + if (KpiStats.judged(k)) " · streak ${summary.streak}" else "",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Gap(8)
            KpiInput(k, todayEntry?.value) { v -> vm.run { vm.repo.recordKpi(k.id, today, v) } }
            Gap(8)
            LastDays(k, entries, today, 14)
        }
    }
}

/** The input for one day: Yes and No, or a number with minus and plus. Tapping the chosen answer clears the day. */
@Composable
fun KpiInput(k: Kpi, value: Double?, onSet: (Double?) -> Unit) {
    if (k.kind == KpiKind.YES_NO) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = value != null && value > 0, onClick = { onSet(if (value != null && value > 0) null else 1.0) }, label = { Text("Yes") })
            FilterChip(selected = value != null && value <= 0, onClick = { onSet(if (value != null && value <= 0) null else 0.0) }, label = { Text("No") })
            if (value == null) Text("Not recorded", Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else {
        var typing by remember { mutableStateOf(false) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(enabled = (value ?: 0.0) > 0, onClick = { onSet(((value ?: 0.0) - 1).coerceAtLeast(0.0)) }) { Icon(Icons.Outlined.Remove, "One less") }
            Text(value?.let { KpiStats.display(k, it) } ?: "Not recorded",
                Modifier.clickable { typing = true }.padding(horizontal = 8.dp, vertical = 6.dp).width(120.dp),
                textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = { onSet((value ?: 0.0) + 1) }) { Icon(Icons.Outlined.Add, "One more") }
            TextButton(onClick = { typing = true }) { Text("Enter") }
        }
        if (typing) NumberDialog(k, value, onDismiss = { typing = false }) { typing = false; onSet(it) }
    }
}

@Composable
private fun NumberDialog(k: Kpi, value: Double?, onDismiss: () -> Unit, onSet: (Double?) -> Unit) {
    var text by remember { mutableStateOf(value?.let { KpiStats.format(it) } ?: "") }
    val parsed = text.replace(',', '.').toDoubleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(k.name) },
        text = {
            OutlinedTextField(text, { text = it }, singleLine = true, label = { Text(k.unit.ifBlank { "Amount" }) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), isError = text.isNotBlank() && (parsed == null || parsed < 0))
        },
        confirmButton = { TextButton(enabled = parsed != null && parsed >= 0, onClick = { onSet(parsed) }) { Text("Save") } },
        dismissButton = {
            Row {
                if (value != null) app.focusproject.ui.DeleteText("the number for this day", KpiStats.format(value), label = "Clear day") { onSet(null) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

/** The last [n] days as small squares: good, slip, recorded, or empty. */
@Composable
private fun LastDays(k: Kpi, entries: List<KpiEntry>, today: LocalDate, n: Int) {
    val byDay = remember(entries) { entries.associateBy { it.day } }
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in n - 1 downTo 0) {
            val d = today.minusDays(i.toLong()).toEpochDay()
            val r = byDay[d]?.let { KpiStats.result(k, it.value) }
            Box(Modifier.size(14.dp).background(resultColor(r), RoundedCornerShape(3.dp)))
        }
        HGap(8)
        Text("last $n days", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ======================= Create / edit =======================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KpiEditDialog(existing: Kpi?, habits: List<Habit>, presetHabit: String? = null, onDismiss: () -> Unit,
                  onSave: (name: String, kind: String, negative: Boolean, unit: String, target: Double?, habitId: String?) -> Unit) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var kind by remember { mutableStateOf(existing?.kind ?: KpiKind.YES_NO) }
    var negative by remember { mutableStateOf(existing?.negative ?: false) }
    var unit by remember { mutableStateOf(existing?.unit ?: "") }
    var targetText by remember { mutableStateOf(existing?.target?.let { KpiStats.format(it) } ?: "") }
    var habitId by remember { mutableStateOf(existing?.habitId ?: presetHabit) }
    var habitMenu by remember { mutableStateOf(false) }
    val target = targetText.replace(',', '.').toDoubleOrNull()
    val targetOk = targetText.isBlank() || (target != null && target >= 0)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New KPI" else "Edit KPI") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, placeholder = { Text("Pages read, Phone in bed, Woke up by 7") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Gap(12)
                if (existing == null) {
                    Text("Type", style = MaterialTheme.typography.labelLarge)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        SegmentedButton(kind == KpiKind.YES_NO, { kind = KpiKind.YES_NO }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Yes or no") }
                        SegmentedButton(kind == KpiKind.NUMBER, { kind = KpiKind.NUMBER }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Number") }
                    }
                } else Text(if (kind == KpiKind.YES_NO) "Type: yes or no" else "Type: number", style = MaterialTheme.typography.bodyMedium)
                Gap(8)
                Row(Modifier.fillMaxWidth().clickable { negative = !negative }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Something to avoid", style = MaterialTheme.typography.bodyLarge)
                        Text(if (kind == KpiKind.YES_NO) "A \"Yes\" counts as a slip" else "Less is better; the target is a limit",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(negative, { negative = it })
                }
                if (kind == KpiKind.NUMBER) {
                    Gap(8)
                    OutlinedTextField(unit, { unit = it }, label = { Text("Unit (optional)") }, placeholder = { Text("pages, hours, glasses") },
                        singleLine = true, modifier = Modifier.fillMaxWidth())
                    Gap(8)
                    OutlinedTextField(targetText, { targetText = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        label = { Text(if (negative) "Daily limit (optional)" else "Daily target (optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), isError = !targetOk,
                        supportingText = { Text(if (negative) "Days at or under the limit are good. Without one, 0 is good." else "Days reaching the target are good. Without one, it is just measured.") })
                }
                Gap(8)
                ExposedDropdownMenuBox(habitMenu, { habitMenu = it }) {
                    OutlinedTextField(habits.firstOrNull { it.id == habitId }?.name ?: "Whole project (no habit)", {}, readOnly = true,
                        label = { Text("Habit") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(habitMenu) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable))
                    ExposedDropdownMenu(habitMenu, { habitMenu = false }) {
                        DropdownMenuItem(text = { Text("Whole project (no habit)") }, onClick = { habitId = null; habitMenu = false })
                        habits.forEach { h -> DropdownMenuItem(text = { Text(h.name) }, onClick = { habitId = h.id; habitMenu = false }) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && targetOk, onClick = {
                onSave(name, kind, negative, if (kind == KpiKind.NUMBER) unit else "", if (kind == KpiKind.NUMBER) target else null, habitId)
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ======================= Detail and statistics =======================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KpiDetailScreen(vm: AppViewModel, nav: NavHostController, kpiId: String) {
    val allKpis by vm.kpis.collectAsStateWithLifecycle()
    val allEntries by vm.kpiEntries.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val k = allKpis.firstOrNull { it.id == kpiId }
    val entries = allEntries[kpiId].orEmpty()
    val byDay = remember(entries) { entries.associateBy { it.day } }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var dayToEdit by remember { mutableStateOf<LocalDate?>(null) }
    val today = LocalDate.now()

    Scaffold(topBar = {
        TopAppBar(title = { Text(k?.name ?: "KPI", maxLines = 1, overflow = TextOverflow.Ellipsis) }, navigationIcon = {
            IconButton(onClick = { nav.backOrHome() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        }, actions = {
            if (k != null) {
                IconButton(onClick = { editing = true }) { Icon(Icons.Outlined.Edit, "Edit") }
                IconButton(onClick = { deleting = true }) { Icon(Icons.Outlined.Delete, "Delete") }
            }
        })
    }) { pad ->
        if (k == null) { Text("This KPI was deleted. It is in the recycle bin.", Modifier.padding(pad).padding(24.dp)); return@Scaffold }
        val s = remember(k, entries, today) { KpiStats.summary(k, entries, today, k.createdDay()) }
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
            item {
                Text(KpiStats.goal(k), style = MaterialTheme.typography.bodyMedium)
                k.habitId?.let { habitById[it] }?.let { Text("Habit: ${it.name}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Gap(12)
                Text("Today", style = MaterialTheme.typography.titleSmall)
                KpiInput(k, byDay[today.toEpochDay()]?.value) { v -> vm.run { vm.repo.recordKpi(k.id, today, v) } }
                SectionTitle("Statistics")
                StatGrid(statTiles(k, s))
                SectionTitle("Last 35 days")
                MonthGrid(k, byDay, today)
                Gap(6)
                Legend(k)
                if (k.kind == KpiKind.NUMBER) {
                    SectionTitle("Values, last 30 days")
                    NumberBars(k, byDay, today)
                }
                SectionTitle("Every day")
                Text("Tap a day to record or change it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val firstDay = minOf(k.createdDay().toEpochDay(), byDay.keys.minOrNull() ?: today.toEpochDay(), today.minusDays(13).toEpochDay())
            val days = (today.toEpochDay() downTo firstDay).toList()
            items(days, key = { it }) { d ->
                val e = byDay[d]
                val date = LocalDate.ofEpochDay(d)
                Row(Modifier.fillMaxWidth().clickable { dayToEdit = date }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).background(resultColor(e?.let { KpiStats.result(k, it.value) }), RoundedCornerShape(3.dp)))
                    HGap(12)
                    Text(if (d == today.toEpochDay()) "Today" else date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)), Modifier.weight(1f))
                    Text(e?.let { KpiStats.display(k, it.value) } ?: "Not recorded", style = MaterialTheme.typography.bodyMedium,
                        color = if (e == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
    if (k != null && editing) {
        val habits = habitById.values.filter { it.projectId == k.projectId && it.deletedAt == null }.sortedBy { it.name }
        KpiEditDialog(k, habits, onDismiss = { editing = false }) { name, _, neg, unit, target, habitId ->
            editing = false
            vm.run { vm.repo.updateKpi(k.copy(name = name, negative = neg, unit = unit, target = target, habitId = habitId)) }
        }
    }
    if (k != null && deleting) ConfirmDelete("this KPI", k.name, onDismiss = { deleting = false }) {
        deleting = false
        vm.run { vm.repo.deleteKpi(k.id) }
        nav.backOrHome()
    }
    if (k != null) dayToEdit?.let { date ->
        AlertDialog(
            onDismissRequest = { dayToEdit = null },
            title = { Text(date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))) },
            text = { KpiInput(k, byDay[date.toEpochDay()]?.value) { v -> vm.run { vm.repo.recordKpi(k.id, date, v) } } },
            confirmButton = { TextButton(onClick = { dayToEdit = null }) { Text("Done") } },
        )
    }
}

private data class Tile(val label: String, val value: String)

private fun statTiles(k: Kpi, s: KpiStats.Summary): List<Tile> = buildList {
    fun pct(v: Double?) = v?.let { "${Math.round(it * 100)}%" } ?: "-"
    if (KpiStats.judged(k)) {
        add(Tile("Current streak", "${s.streak} day${if (s.streak == 1) "" else "s"}"))
        add(Tile("Best streak", "${s.bestStreak} day${if (s.bestStreak == 1) "" else "s"}"))
        add(Tile("Good days", "${s.good} of ${s.recorded}"))
        add(Tile("Success rate", pct(s.rate)))
    }
    if (k.negative) add(Tile("Since last slip", s.sinceSlip?.let { "$it day${if (it == 1) "" else "s"}" } ?: "No slips"))
    add(Tile("Days recorded", "${s.recorded} of ${s.days}"))
    if (k.kind == KpiKind.NUMBER) {
        add(Tile("Average a day", s.average?.let { KpiStats.display(k, it) } ?: "-"))
        add(Tile("Total", KpiStats.display(k, s.total)))
        add(Tile("Last 7 days, average", s.last7?.let { KpiStats.display(k, it) } ?: "-"))
        add(Tile("Last 30 days, average", s.last30?.let { KpiStats.display(k, it) } ?: "-"))
        add(Tile("Highest", s.max?.let { KpiStats.display(k, it) } ?: "-"))
        add(Tile("Lowest", s.min?.let { KpiStats.display(k, it) } ?: "-"))
    } else {
        add(Tile("Last 7 days", pct(s.last7)))
        add(Tile("Last 30 days", pct(s.last30)))
    }
}

@Composable
private fun StatGrid(tiles: List<Tile>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { t ->
                    Card(Modifier.weight(1f)) {
                        Column(Modifier.padding(12.dp)) {
                            Text(t.value, style = MaterialTheme.typography.titleLarge)
                            Text(t.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Five weeks, Monday first, each day coloured by how it went. */
@Composable
private fun MonthGrid(k: Kpi, byDay: Map<Long, KpiEntry>, today: LocalDate) {
    val end = today.plusDays((7 - today.dayOfWeek.value).toLong())   // the Sunday of this week
    val start = end.minusDays(34)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        for (w in 0 until 5) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (dw in 0 until 7) {
                    val date = start.plusDays((w * 7 + dw).toLong())
                    val future = date.isAfter(today)
                    val e = byDay[date.toEpochDay()]
                    val r = e?.let { KpiStats.result(k, it.value) }
                    Box(Modifier.weight(1f).aspectRatio(1f)
                        .background(if (future) Color.Transparent else resultColor(r), RoundedCornerShape(4.dp))
                        .then(if (date == today) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(4.dp)) else Modifier),
                        contentAlignment = Alignment.Center) {
                        if (!future) Text(if (k.kind == KpiKind.NUMBER && e != null) KpiStats.format(e.value) else "${date.dayOfMonth}",
                            style = MaterialTheme.typography.labelSmall, maxLines = 1,
                            color = if (r == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.surface)
                    }
                }
            }
        }
    }
}

@Composable
private fun Legend(k: Kpi) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        @Composable fun item(r: DayResult?, label: String) = Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(resultColor(r), RoundedCornerShape(2.dp))); HGap(4)
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
        if (KpiStats.judged(k)) { item(DayResult.GOOD, "Good day"); item(DayResult.SLIP, if (k.negative) "Slip" else "Missed") }
        else item(DayResult.RECORDED, "Recorded")
        item(null, "Not recorded")
    }
}

/** Bars of the last 30 days; the target or limit as a line. */
@Composable
private fun NumberBars(k: Kpi, byDay: Map<Long, KpiEntry>, today: LocalDate) {
    val days = (29 downTo 0).map { today.minusDays(it.toLong()) }
    val values = days.map { byDay[it.toEpochDay()]?.value }
    val top = (values.filterNotNull() + listOfNotNull(k.target)).maxOrNull()?.takeIf { it > 0 } ?: 1.0
    val good = resultColor(DayResult.GOOD); val slip = resultColor(DayResult.SLIP); val neutral = resultColor(DayResult.RECORDED)
    val line = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.Bottom) {
        Column(Modifier.height(140.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text(KpiStats.format(top), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("0", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HGap(6)
        Canvas(Modifier.weight(1f).height(140.dp)) {
            val slot = size.width / days.size
            val barW = (slot - 2.dp.toPx()).coerceAtLeast(1f)
            values.forEachIndexed { i, v ->
                if (v == null || v <= 0) return@forEachIndexed
                val h = (v / top * size.height).toFloat()
                val c = when (KpiStats.result(k, v)) { DayResult.GOOD -> good; DayResult.SLIP -> slip; DayResult.RECORDED -> neutral }
                drawRoundRect(c, Offset(i * slot + 1.dp.toPx(), size.height - h), Size(barW, h), CornerRadius(2.dp.toPx()))
            }
            k.target?.let { t ->
                val y = (size.height - t / top * size.height).toFloat()
                drawLine(line, Offset(0f, y), Offset(size.width, y), strokeWidth = 2.dp.toPx())
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 24.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(days.first().format(DateTimeFormatter.ofPattern("d MMM")), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Today", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (k.target != null) Text("Line: ${if (k.negative) "limit" else "target"} ${KpiStats.display(k, k.target)}",
        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** For Home: how many KPIs of the project are recorded today, with a way in. */
@Composable
fun KpiTodayCard(vm: AppViewModel, nav: NavHostController, projectId: String?) {
    val allKpis by vm.kpis.collectAsStateWithLifecycle()
    val entries by vm.kpiEntries.collectAsStateWithLifecycle()
    val kpis = remember(allKpis, projectId) { allKpis.filter { it.projectId == projectId } }
    if (kpis.isEmpty()) return
    val today = LocalDate.now().toEpochDay()
    val done = kpis.count { k -> entries[k.id].orEmpty().any { it.day == today } }
    Card(Modifier.fillMaxWidth().padding(top = 12.dp).clickable { nav.navigate("kpis") }) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Insights, null); HGap(12)
            Column(Modifier.weight(1f)) {
                Text("KPIs today", style = MaterialTheme.typography.titleSmall)
                Text(if (done == kpis.size) "All ${kpis.size} recorded" else "$done of ${kpis.size} recorded",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { nav.navigate("kpis") }) { Text(if (done == kpis.size) "Open" else "Record") }
        }
    }
}


/**
 * The small KPI button after a habit's name: filled when every KPI of the habit is recorded today.
 * A tap opens a quick sheet to record them right there. Nothing is shown for a habit without KPIs.
 */
@Composable
fun HabitKpiButton(vm: AppViewModel, habitId: String, habitName: String) {
    val allKpis by vm.kpis.collectAsStateWithLifecycle()
    val entries by vm.kpiEntries.collectAsStateWithLifecycle()
    val kpis = remember(allKpis, habitId) { allKpis.filter { it.habitId == habitId } }
    if (kpis.isEmpty()) return
    val today = LocalDate.now()
    val done = kpis.count { k -> entries[k.id].orEmpty().any { it.day == today.toEpochDay() } }
    var open by remember { mutableStateOf(false) }
    val all = done == kpis.size
    androidx.compose.material3.FilledTonalIconButton(onClick = { open = true }, modifier = Modifier.padding(start = 4.dp).size(28.dp),
        colors = androidx.compose.material3.IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = if (all) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
            contentColor = if (all) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer)) {
        Icon(if (all) Icons.Outlined.CheckCircle else Icons.Outlined.Insights, "Record KPIs of $habitName: $done of ${kpis.size} today", Modifier.size(16.dp))
    }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        icon = { Icon(Icons.Outlined.Insights, null) },
        title = { Text("$habitName today") },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                kpis.forEach { k ->
                    Text(k.name, style = MaterialTheme.typography.titleSmall)
                    Text(KpiStats.goal(k), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    KpiInput(k, entries[k.id].orEmpty().firstOrNull { it.day == today.toEpochDay() }?.value) { v ->
                        vm.run { vm.repo.recordKpi(k.id, today, v) }
                    }
                    Gap(12)
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Done") } },
    )
}

/** The habit page's KPI section: its KPIs with today's input, and a way to add one. */
@Composable
fun HabitKpiSection(vm: AppViewModel, nav: NavHostController, habitId: String) {
    val allKpis by vm.kpis.collectAsStateWithLifecycle()
    val entries by vm.kpiEntries.collectAsStateWithLifecycle()
    val habitById by vm.habitById.collectAsStateWithLifecycle()
    val habit = habitById[habitId] ?: return
    val kpis = remember(allKpis, habitId) { allKpis.filter { it.habitId == habitId } }
    var adding by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("KPIs", Modifier.weight(1f))
            TextButton(onClick = { adding = true }) { Icon(Icons.Outlined.Add, null); HGap(4); Text("Add KPI") }
        }
        if (kpis.isEmpty()) Text("No KPIs for this habit yet. Add one to track it each day: yes or no, or a number.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        kpis.forEach { k -> KpiRow(vm, k, entries[k.id].orEmpty(), today, onOpen = { nav.navigate("kpi/${k.id}") }) }
    }
    if (adding) KpiEditDialog(null, listOf(habit), presetHabit = habitId, onDismiss = { adding = false }) { name, kind, neg, unit, target, hid ->
        adding = false
        vm.run { vm.repo.createKpi(habit.projectId, hid ?: habitId, name, kind, neg, unit, target) }
    }
}
