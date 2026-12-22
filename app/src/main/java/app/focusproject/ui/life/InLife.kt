package app.focusproject.ui.life

import app.focusproject.power.Awake
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.life.LifeLinks
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifePlan
import app.focusproject.life.LifeText
import app.focusproject.life.TimeBlocks
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.appear
import app.focusproject.ui.rememberNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** Life on the study side: what it knows about a task, a habit or a project, and what is planned next today. */

/** Opens a new event in the calendar with a link to this in its title, so only the time is left to say. */
fun AppViewModel.planIt(kind: String, id: String, name: String) = openLife("life/calendar?tab=Day&add=" + Uri.encode(LifeText.linkTo(kind, id, name)))

@Composable
private fun InRow(icon: ImageVector, color: Color, text: String, sub: String, end: String = "", onClick: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
    AreaDot(icon, color, 36); Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis); if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    if (end.isNotBlank()) Text(end, style = MaterialTheme.typography.titleSmall)
}

/**
 * The days this was written about, the plans that name it and what was paid for it. [keys] are "task/id", "habit/id" and
 * "project/id"; anything that links to one of them counts. Nothing is shown when nothing does.
 */
@Composable
fun InLife(vm: AppViewModel, keys: Set<String>, modifier: Modifier = Modifier) {
    val life = vm.app.life
    // From the rows in memory: asking the database would read every word of every entry again after each change. Right after the start they are still on their way.
    val around by remember(keys) { flow { if (!life.isRead) Awake.calm(); emitAll(combine(life.items, life.tx, life.read) { i, t, read -> if (read) LifeLinks.around(i, t, keys) else null }) }.distinctUntilChanged().flowOn(Dispatchers.Default) }.collectAsStateWithLifecycle(null)
    val a = around ?: return; if (a.empty) return
    var all by rememberSaveable { mutableStateOf(false) }
    Card(modifier.fillMaxWidth().appear(0), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) { Column(Modifier.padding(vertical = 10.dp)) {
        Text("In your life", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.titleSmall)
        (if (all) a.items else a.items.take(3)).forEach { i ->
            val (icon, area) = kindLook(i.kind)
            InRow(icon, area.color, LifeLinks.wordsAbout(i, keys), LifeKind.label(i.kind) + ", " + LifeLogic.dayWords(i.day ?: LifeLogic.dayOf(i.createdAt)) + (i.at?.takeIf { i.kind == LifeKind.EVENT || i.kind == LifeKind.TASK }?.let { " at ${TimeBlocks.at(it)}" } ?: "")) { vm.openLife(LifeLinks.home(i)) }
        }
        if (a.tx.isNotEmpty()) InRow(LifeArea.MONEY.icon, LifeArea.MONEY.color, if (a.tx.size == 1) LifeText.plain(a.tx[0].note) else "${a.tx.size} payments", if (a.tx.size == 1) LifeLogic.dayLabel(a.tx[0].day) else "The last one " + LifeLogic.dayWords(a.tx[0].day), cash(kotlin.math.abs(a.spent))) { vm.openLife("life/money?tab=Transactions") }
        if (a.items.size > 3) TextButton(onClick = { all = !all }, Modifier.padding(start = 4.dp)) { Text(if (all) "Show fewer" else "Show all ${a.items.size}") }
    } }
}

/** What is next in the calendar today, for the study home page. Nothing is shown on a day with nothing left. */
@Composable
fun NextPlan(vm: AppViewModel, modifier: Modifier = Modifier) {
    val now = rememberNow(60_000); val today = LifeLogic.dayOf(now)
    val plans by remember(today) { vm.app.db.life().observePlansNear(today).map { l -> ofDay(l, today) }.distinctUntilChanged().flowOn(Dispatchers.Default) }.collectAsStateWithLifecycle(emptyList())
    val left = plans.filter { p -> p.at.let { it == null || it + p.amount.toLong().coerceAtLeast(1) * 60_000 > now } }; val next = left.firstOrNull() ?: return
    val at = next.at; val place = LifePlan.of(next).place
    val time = if (at == null) (if (next.kind == LifeKind.TASK) "For today" else "All day") else if (at <= now) "Now, until ${TimeBlocks.at(at + next.amount.toLong() * 60_000)}" else TimeBlocks.at(at) + ", in " + LifeLogic.minutes(((at - now) / 60_000).coerceAtLeast(1))
    Card(modifier.fillMaxWidth().clickable { vm.openLife("life/calendar?tab=Day") }, colors = CardDefaults.cardColors(containerColor = LifeArea.CALENDAR.color.copy(alpha = 0.1f))) { Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        AreaDot(kindLook(next.kind).first, LifeArea.CALENDAR.color, 38)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text(LifeText.plain(next.title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(listOf(time, place).filter { it.isNotBlank() }.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        if (left.size > 1) Text("+${left.size - 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant); Icon(Icons.Outlined.ChevronRight, "Open the calendar", tint = MaterialTheme.colorScheme.onSurfaceVariant)
    } }
}

/** The plans of one day in the order they come, those with a time first. */
internal fun ofDay(l: List<LifeItem>, day: Long): List<LifeItem> = LifePlan.expand(l, day, day).filter { it.day == day }.sortedWith(compareBy({ it.at == null }, { it.at }, { it.createdAt }))
