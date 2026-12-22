package app.focusproject.bubble

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.focusproject.data.LifeItem
import app.focusproject.ui.Routes
import app.focusproject.ui.life.Sec
import app.focusproject.ui.life.motion
import app.focusproject.ui.life.onColor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** One place the ball can take you: a part of Focus, or a tab in it. */
data class BallItem(val name: String, val icon: ImageVector, val color: Color, val route: String, val inside: List<BallItem> = emptyList())

/** What is in the ball. Every route is checked by a test, so none can lead nowhere. */
fun ballItems(today: Long, people: List<LifeItem> = emptyList()): List<BallItem> {
    fun c(s: Sec) = Color(s.dark)
    val j = c(Sec.JOURNAL); val m = c(Sec.MONEY); val h = c(Sec.HABITS); val k = c(Sec.CALENDAR); val p = c(Sec.PEOPLE); val t = c(Sec.TODAY); val s = c(Sec.QUOTES)
    return listOf(
        BallItem("Today", Icons.Outlined.WbTwilight, t, "life", listOf(
            BallItem("Say it", Icons.Outlined.Mic, t, "life/capture"), BallItem("Day page", Icons.Outlined.LightMode, t, "life/day/$today"), BallItem("Report", Icons.Outlined.BarChart, t, "life/report"),
            BallItem("Ask", Icons.Outlined.Search, t, "life/ask"), BallItem("Vault", Icons.Outlined.Lock, t, "life/vault"))),
        BallItem("Journal", Icons.Outlined.AutoStories, j, "life/journal", listOf(
            BallItem("Write", Icons.Outlined.EditNote, j, "life/day/$today?tab=entry"), BallItem("Moods", Icons.Outlined.Mood, j, "life/journal?tab=moods"), BallItem("Quotes", Icons.Outlined.FormatQuote, j, "life/journal?tab=quotes"),
            BallItem("Books", Icons.AutoMirrored.Outlined.MenuBook, j, "life/journal?tab=books"), BallItem("Lists", Icons.Outlined.Checklist, j, "life/journal?tab=lists"), BallItem("Saved", Icons.Outlined.BookmarkBorder, j, "life/journal?tab=saved"))),
        BallItem("Money", Icons.Outlined.Savings, m, "life/money", listOf(
            BallItem("Add", Icons.Outlined.Add, m, "life/tx"), BallItem("Payments", Icons.Outlined.SwapVert, m, "life/money?tab=tx"), BallItem("Budgets", Icons.Outlined.DonutLarge, m, "life/money?tab=budgets"), BallItem("Wallets", Icons.Outlined.AccountBalanceWallet, m, "life/money?tab=wallets"),
            BallItem("Renewals", Icons.Outlined.Autorenew, m, "life/money?tab=subs"), BallItem("Bills", Icons.Outlined.ReceiptLong, m, "life/money?tab=bills"), BallItem("Debts", Icons.Outlined.Handshake, m, "life/money?tab=debts"))),
        BallItem("Habits", Icons.Outlined.Shield, h, "life/habits", listOf(
            BallItem("Trackers", Icons.Outlined.Insights, h, "life/habits"), BallItem("War mode", Icons.Outlined.Shield, h, "life/habits?tab=war"), BallItem("Goals", Icons.Outlined.Flag, h, "life/habits?tab=goals"))),
        BallItem("Calendar", Icons.Outlined.CalendarMonth, k, "life/calendar", listOf(
            BallItem("Event", Icons.Outlined.Add, k, "life/edit?kind=event&day=$today"), BallItem("Tasks", Icons.Outlined.TaskAlt, k, "life/calendar?mode=tasks"), BallItem("Day", Icons.Outlined.ViewDay, k, "life/calendar?mode=day"), BallItem("Week", Icons.Outlined.ViewWeek, k, "life/calendar?mode=week"), BallItem("Month", Icons.Outlined.CalendarViewMonth, k, "life/calendar?mode=month"))),
        BallItem("People", Icons.Outlined.People, p, "life/journal?tab=people", people.take(6).map { BallItem(it.title.substringBefore(' '), Icons.Outlined.Person, p, "life/person/${it.id}") } + BallItem("New", Icons.Outlined.PersonAdd, p, "life/edit?kind=person")),
        BallItem("Study", Icons.Outlined.School, s, Routes.HOME, listOf(
            BallItem("Plan", Icons.Outlined.AccountTree, s, Routes.PLAN), BallItem("Cards", Icons.Outlined.Style, s, Routes.CARDS), BallItem("Note", Icons.Outlined.NoteAdd, s, Routes.note("new")), BallItem("Stats", Icons.Outlined.QueryStats, s, Routes.STATS), BallItem("Review", Icons.Outlined.PlayArrow, s, Routes.study("all")))),
    )
}

/** Where the [i]-th of [n] sits on a circle of [r], starting at the top, clockwise. */
fun ballSpot(i: Int, n: Int, r: Float): Pair<Float, Float> { val a = -PI / 2 + 2 * PI * i / n; return (r * cos(a)).toFloat() to (r * sin(a)).toFloat() }

/** The open ball: the parts of Focus in a ring. A tap on one opens its own ring; the middle opens the part itself. */
@Composable
fun BallMenu(items: List<BallItem>, start: BallItem? = null, onClose: () -> Unit, onGo: (String) -> Unit) {
    var part by remember { mutableStateOf(start) }; val m = motion(); val grow = remember(part) { Animatable(if (m == 0f) 1f else 0.35f) }
    LaunchedEffect(part) { if (m > 0f) grow.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)) }
    val ring = part?.inside ?: items
    Box(Modifier.fillMaxSize().background(Color(0xB3101018)).clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close") { onClose() }, Alignment.Center) {
        // The ball itself: taps on its glass do nothing, so a near miss does not close it.
        Box(Modifier.size(330.dp).scale(0.9f + 0.1f * grow.value).clip(CircleShape).background(Brush.radialGradient(listOf(Color(0xFF34344A), Color(0xFF1C1C28)))).clickable(remember { MutableInteractionSource() }, null) {}, Alignment.Center) {
            val mid = part
            Surface(onClick = { if (mid == null) onGo("life") else onGo(mid.route) }, shape = CircleShape, color = mid?.color ?: Color(0xFF6A4CE2), contentColor = onColor(mid?.color ?: Color(0xFF6A4CE2)), modifier = Modifier.size(96.dp).semantics { contentDescription = "Open ${mid?.name ?: "Life"}" }) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) { Icon(mid?.icon ?: Icons.Outlined.WbTwilight, null, Modifier.size(28.dp)); Text(mid?.name ?: "Life", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold); if (mid != null) Text("Open", style = MaterialTheme.typography.labelSmall) }
            }
            ring.forEachIndexed { i, it -> val (x, y) = ballSpot(i, ring.size, 118f * grow.value)
                Column(Modifier.offset(x.dp, (y + 4).dp).width(76.dp).alpha(grow.value.coerceIn(0f, 1f)).clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)).clickable(onClickLabel = if (it.inside.isEmpty()) "Open ${it.name}" else "Show what is in ${it.name}") { if (it.inside.isEmpty()) onGo(it.route) else part = it }.padding(vertical = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(46.dp).clip(CircleShape).background(it.color), Alignment.Center) { Icon(it.icon, null, Modifier.size(23.dp), tint = onColor(it.color)) }
                    Spacer(Modifier.height(2.dp)); Text(it.name, color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                }
            }
        }
        Surface(onClick = { if (part != null && start == null) part = null else onClose() }, shape = CircleShape, color = Color(0xFF34344A), contentColor = Color.White, border = BorderStroke(1.dp, Color(0x33FFFFFF)), modifier = Modifier.offset(y = 212.dp).size(52.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(if (part != null && start == null) Icons.Outlined.Undo else Icons.Outlined.Close, if (part != null && start == null) "Back to all parts" else "Close") }
        }
    }
}

