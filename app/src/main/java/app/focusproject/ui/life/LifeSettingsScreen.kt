package app.focusproject.ui.life

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.BubbleChart
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavHostController
import app.focusproject.bubble.LifeBallService
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifeReminderService
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.Gap
import app.focusproject.ui.OffDayDialog
import app.focusproject.ui.rememberOffDays
import java.time.LocalDate

/** Reminders, the round ball, the journal's recordings and days off. */
@Composable
fun LifeSettingsScreen(vm: AppViewModel, nav: NavHostController, area: String = "") {
    val context = LocalContext.current; val prefs = vm.app.prefs
    var morning by remember { mutableStateOf(prefs.lifeReminderHour) }
    var evening by remember { mutableStateOf(prefs.lifeEveningHour) }
    var ball by remember { mutableStateOf(prefs.lifeBall && LifeBallService.canShow(context)) }
    var audio by remember { mutableStateOf(prefs.lifeKeepAudio) }
    var notes by remember { mutableStateOf(prefs.lifeAskNotes) }
    var markOff by remember { mutableStateOf(false) }
    var undo by remember { mutableStateOf<LocalDate?>(null) }
    val off = rememberOffDays(prefs)
    // Back from the "draw over other apps" page: the ball starts if it was allowed.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { ball = prefs.lifeBall && LifeBallService.canShow(context); if (ball) LifeBallService.start(context) }
    LifeScaffold("Life settings", nav) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState())) {
            LifeCard("Reminders", icon = Icons.Outlined.Alarm, tint = LifeArea.HOME.color) {
                Text("One message in the morning with the day's birthdays, bills, renewals, tasks and people to get in touch with, and one in the evening if something is still open.", style = MaterialTheme.typography.bodyMedium)
                Gap(8); Text("Morning", style = MaterialTheme.typography.labelLarge)
                Chips(listOf(-1, 6, 7, 8, 9, 10).map { it.toString() to if (it < 0) "Off" else "$it:00" }, morning.toString()) { morning = it.toInt(); prefs.lifeReminderHour = morning; LifeReminderService.schedule(context) }
                Text("Evening", style = MaterialTheme.typography.labelLarge)
                Chips(listOf(-1, 19, 20, 21, 22, 23).map { it.toString() to if (it < 0) "Off" else "$it:00" }, evening.toString()) { evening = it.toInt(); prefs.lifeEveningHour = evening; LifeReminderService.schedule(context) }
            }
            LifeCard("Round ball", icon = Icons.Outlined.BubbleChart, tint = LifeArea.JOURNAL.color) {
                Line("Show a round ball over every app", "Tap it anywhere on the phone: the parts of Life open as balls, each with its pages beside it. Drag it where you like.", ball) { on ->
                    prefs.lifeBall = on
                    if (on && !LifeBallService.canShow(context)) context.startActivity(LifeBallService.permissionIntent(context)) else { if (on) LifeBallService.start(context) else LifeBallService.stop(context); ball = on }
                }
            }
            LifeCard("Journal and AI", icon = Icons.Outlined.AutoAwesome, tint = LifeArea.CALENDAR.color) {
                Line("Keep the recording when I dictate", "The audio stays with the day's entry, next to its text.", audio) { audio = it; prefs.lifeKeepAudio = it }
                Line("\"Ask your life\" also reads study notes", "", notes) { notes = it; prefs.lifeAskNotes = it }
                Text("Passwords and vault documents are never searched or sent to the AI. When you use an AI button, only the parts it needs go to the AI service you set up.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LifeCard("Days off", icon = Icons.Outlined.BeachAccess, tint = app.focusproject.ui.OffColor, action = { TextButton(onClick = { markOff = true }) { Text("Add") } }) {
                if (off.isEmpty()) Text("None yet. A day off does not break your streak.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                off.entries.sortedByDescending { it.key }.take(12).forEach { (d, r) -> Row(verticalAlignment = Alignment.CenterVertically) { Text("${LifeLogic.dayLabel(d.toEpochDay())}  ·  $r", Modifier.weight(1f)); TextButton(onClick = { undo = d }) { Text("Remove") } } }
            }
            Gap(40)
        }
    }
    if (markOff) OffDayDialog(prefs) { markOff = false }
    undo?.let { d -> ConfirmDelete("the day off on ${LifeLogic.dayLabel(d.toEpochDay())}", onDismiss = { undo = null }) { vm.run { vm.app.trashBox.offDay(d) } } }
}

@Composable
private fun Line(title: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(title); if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Switch(on, onChange)
    }
}
