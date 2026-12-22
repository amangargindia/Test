package app.focusproject.ui.life

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.focusproject.FocusApp
import app.focusproject.data.OffDays
import app.focusproject.life.Bin
import app.focusproject.life.DayFacts
import app.focusproject.life.LifeLogic
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.rememberNow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/* The parts of Life that show up on the study side of the app: today at a glance on Home, and off days everywhere. */

/** Today in Life, on the Home screen: the day as a clock, what was spent, what comes next. One tap opens Life over it. */
@Composable
fun LifeOnHome(vm: AppViewModel) {
    val w by vm.app.life.world.collectAsState(); val now = rememberNow(60_000); val today = remember(now) { LifeLogic.today() }; val f = remember(w, today) { DayFacts.of(w, today) }
    val next = remember(f, now) { f.events.filter { (it.at ?: Long.MAX_VALUE) > now }.minByOrNull { it.at ?: Long.MAX_VALUE } }; val open = f.tasks.filter { !it.flag }
    LifeTheme(Sec.TODAY) {
        val c = Sec.TODAY.color(); val s = MaterialTheme.colorScheme
        Surface(shape = RoundedCornerShape(28.dp), color = s.surfaceContainerLow, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).press(label = "Open Life") { vm.openLife() }) {
            Column(Modifier.background(Brush.linearGradient(listOf(c.copy(alpha = 0.22f), Color.Transparent))).padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DayDial(f.blocks, LocalDate.ofEpochDay(today).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(), size = 132.dp, now = now) { if (f.mood > 0) MoodFace(f.mood, size = 38.dp) else Icon(Icons.Outlined.WbTwilight, null, Modifier.size(26.dp), tint = c) }
                    Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Life today", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        @Composable fun line(i: ImageVector, t: String, tint: Color) = Row(verticalAlignment = Alignment.CenterVertically) { Icon(i, null, Modifier.size(17.dp), tint = tint); Text(t, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        line(Icons.Outlined.Payments, "${LifeLogic.money(f.spent)} spent", Sec.MONEY.color())
                        if (f.birthdays.isNotEmpty()) line(Icons.Outlined.Cake, "Birthday: " + f.birthdays.joinToString { it.title }, Sec.PEOPLE.color())
                        if (next != null) line(Icons.Outlined.Event, next.title + (next.at?.let { " at " + DateTimeFormatter.ofPattern("HH:mm").format(java.time.Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())) } ?: ""), Sec.CALENDAR.color())
                        else if (open.isNotEmpty()) line(Icons.Outlined.TaskAlt, if (open.size == 1) open[0].title else "${open.size} tasks to do", Sec.CALENDAR.color())
                        line(Icons.Outlined.AutoStories, if (f.journals.isEmpty()) "Nothing written yet" else "${f.journals.sumOf { app.focusproject.life.LifeDay.words(it.body) }} words written", Sec.JOURNAL.color())
                    }
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = s.onSurfaceVariant)
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    @Composable fun b(t: String, i: ImageVector, tint: Color, route: String) = Row(Modifier.weight(1f).press(label = t) { vm.openLife(route) }.clip(CircleShape).background(tint.copy(alpha = 0.16f)).padding(vertical = 9.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) { Icon(i, null, Modifier.size(18.dp), tint = tint); Text(t, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1) }
                    b("Write", Icons.Outlined.EditNote, Sec.JOURNAL.color(), "life/day/$today?tab=entry"); b("Spent", Icons.Outlined.Add, Sec.MONEY.color(), "life/tx"); b("Say it", Icons.Outlined.Mic, c, "life/capture")
                }
            }
        }
    }
}

/** The quiet tint of an off day: the same warm hue in every theme, light enough to read on. */
@Composable
fun offTint(): Color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f).compositeOver(MaterialTheme.colorScheme.surface)

/** A wide band that says a day is off, and why. Nothing is shown on other days. */
@Composable
fun OffBanner(app: FocusApp, day: LocalDate = LocalDate.now(), modifier: Modifier = Modifier) {
    val changes by app.prefs.changes.collectAsState(); val reason = remember(changes, day) { OffDays.load(app.prefs)[day] } ?: return; var ask by remember { mutableStateOf(false) }
    val s = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(offTint()).padding(16.dp, 12.dp, 8.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(s.tertiary), Alignment.Center) { Icon(OffIcon, null, tint = s.onTertiary) }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(if (day == LocalDate.now()) "Today is off: $reason" else "Off day: $reason", style = MaterialTheme.typography.titleMedium, color = s.onSurface)
            Text("Your streak is safe. Anything you do still counts.", style = MaterialTheme.typography.bodySmall, color = s.onSurfaceVariant)
        }
        TextButton(onClick = { ask = true }) { Text("End") }
    }
    if (ask) ConfirmDelete("this off day", onDismiss = { ask = false }) { ask = false; app.appScope.launch { Bin.offDay(app, day, reason) } }
}

/** Picks why a day is off. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OffSheet(app: FocusApp, start: LocalDate, onDismiss: () -> Unit) {
    var day by remember { mutableStateOf(start) }; var picking by remember { mutableStateOf(false) }
    LifeSheet("A day off", onDismiss) {
        Line(if (day == LocalDate.now()) "Today" else day.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy")), "Tap to choose another day", Icons.Outlined.CalendarMonth) { picking = true }
        Text("Why?", Modifier.padding(20.dp, 10.dp, 20.dp, 2.dp), style = MaterialTheme.typography.titleSmall)
        OffDays.REASONS.forEach { r -> Line(r, icon = OffIcon, tint = MaterialTheme.colorScheme.tertiary) { OffDays.set(app.prefs, day, r); onDismiss() } }
    }
    if (picking) { val st = rememberDatePickerState(initialSelectedDateMillis = day.toEpochDay() * 86_400_000L)
        DatePickerDialog(onDismissRequest = { picking = false }, confirmButton = { TextButton(onClick = { st.selectedDateMillis?.let { day = LocalDate.ofEpochDay(it / 86_400_000L) }; picking = false }) { Text("OK") } }, dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } }) { DatePicker(st) }
    }
}

/** Off days in Stats: how many, why, and a year of months with a mark for each. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OffDaysPanel(app: FocusApp, off: Map<LocalDate, String>, from: LocalDate, to: LocalDate) {
    var adding by remember { mutableStateOf(false) }; var all by remember { mutableStateOf(false) }; var ask by remember { mutableStateOf<LocalDate?>(null) }
    val s = MaterialTheme.colorScheme; val today = LocalDate.now(); val inPeriod = off.filterKeys { it in from..to }; val year = off.filterKeys { it.year == today.year }
    Surface(shape = RoundedCornerShape(24.dp), color = offTint(), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) { Column(Modifier.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(s.tertiary), Alignment.Center) { Icon(OffIcon, null, tint = s.onTertiary) }
            Column(Modifier.weight(1f).padding(start = 12.dp)) { Text(if (inPeriod.isEmpty()) "No off days here" else if (inPeriod.size == 1) "1 off day here" else "${inPeriod.size} off days here", style = MaterialTheme.typography.titleMedium); Text(if (year.isEmpty()) "A day off with a reason keeps your streak going." else "${year.size} this year. They keep your streak going.", style = MaterialTheme.typography.bodySmall, color = s.onSurfaceVariant) }
            FilledTonalButton(onClick = { adding = true }) { Text("Add") }
        }
        if (year.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) { (1..12).forEach { m -> val n = year.count { it.key.monthValue == m }
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = "$n off days in month $m" }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Column(Modifier.height(44.dp), verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.Bottom), horizontalAlignment = Alignment.CenterHorizontally) { if (n > 6) Text("$n", style = MaterialTheme.typography.labelSmall); repeat(n.coerceAtMost(if (n > 6) 3 else 6)) { Box(Modifier.size(12.dp, 5.dp).clip(RoundedCornerShape(2.dp)).background(s.tertiary)) } }
                    Text(java.time.Month.of(m).getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = if (m == today.monthValue) s.onSurface else s.onSurfaceVariant, fontWeight = if (m == today.monthValue) FontWeight.Bold else null)
                } } }
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { year.values.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(6).forEach { (r, n) -> Text("$r $n", Modifier.clip(CircleShape).background(s.surface.copy(alpha = 0.7f)).padding(10.dp, 4.dp), style = MaterialTheme.typography.labelMedium) } }
        }
        off.entries.sortedByDescending { it.key }.let { if (all) it else it.take(3) }.forEach { (d, r) -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(d.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy")), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); Text(r, style = MaterialTheme.typography.bodyMedium, color = s.onSurfaceVariant)
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = "Remove this off day") { ask = d }, Alignment.Center) { Icon(Icons.Outlined.Close, "Remove the off day on $d", Modifier.size(18.dp)) }
        } }
        if (off.size > 3) TextButton(onClick = { all = !all }) { Text(if (all) "Show fewer" else "Show all ${off.size}") }
    } }
    if (adding) OffSheet(app, today) { adding = false }
    ask?.let { d -> ConfirmDelete("this off day", onDismiss = { ask = null }) { val r = off[d].orEmpty(); ask = null; app.appScope.launch { Bin.offDay(app, d, r) } } }
}
