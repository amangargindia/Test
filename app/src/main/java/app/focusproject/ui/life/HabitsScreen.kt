package app.focusproject.ui.life

import app.focusproject.ui.FollowToday
import app.focusproject.ui.many
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.life.LifeFacts
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifePeople
import app.focusproject.life.LifeStore
import app.focusproject.life.LifeText
import app.focusproject.life.TimeBlocks
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.Gap
import app.focusproject.ui.LocalMotion
import app.focusproject.ui.MarkdownView
import app.focusproject.ui.Sheet
import app.focusproject.ui.TapBars
import app.focusproject.ui.appear
import app.focusproject.ui.calendar.DayLook
import app.focusproject.ui.calendar.DayMark
import app.focusproject.ui.calendar.DayPicker
import app.focusproject.ui.calendar.MonthCalendar
import app.focusproject.ui.calendar.TimePick
import java.time.Instant
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import app.focusproject.ui.Bar as TapBar

private val tabs = listOf("Trackers", "War mode", "Goals")

/** A picture for a habit, from the words in its name. */
internal fun habitIcon(name: String, tag: String = ""): ImageVector { val n = name.lowercase(); fun has(vararg w: String) = w.any { it in n }
    return when { has("water", "hydrat") -> Icons.Outlined.WaterDrop; has("sleep", "nap", "bed") -> Icons.Outlined.Bedtime; has("read", "book") -> Icons.Outlined.MenuBook; has("cycl", "bike") -> Icons.Outlined.DirectionsBike; has("walk", "step") -> Icons.Outlined.DirectionsWalk; has("run", "jog") -> Icons.Outlined.DirectionsRun; has("gym", "workout", "exercise", "push", "squat", "plank", "train") -> Icons.Outlined.FitnessCenter
        has("weight", "kg") -> Icons.Outlined.MonitorWeight; has("medit", "breath", "yoga", "pray", "puja", "namaz") -> Icons.Outlined.SelfImprovement; has("phone", "screen", "insta", "social", "scroll", "reel", "youtube") -> Icons.Outlined.PhoneAndroid; has("smok", "cigar", "vape") -> Icons.Outlined.SmokingRooms; has("alcohol", "beer", "drink", "wine") -> Icons.Outlined.LocalBar; has("sugar", "sweet", "junk", "snack", "choco") -> Icons.Outlined.Cookie
        has("coffee", "tea", "chai", "caffeine") -> Icons.Outlined.LocalCafe; has("meal", "food", "diet", "calor", "protein", "cook") -> Icons.Outlined.Restaurant; has("code", "program") -> Icons.Outlined.Code; has("write", "journal", "diary") -> Icons.Outlined.Edit; has("music", "guitar", "piano", "sing") -> Icons.Outlined.MusicNote; has("game", "gaming", "chess") -> Icons.Outlined.SportsEsports; has("study", "lesson", "learn", "russian", "language") -> Icons.Outlined.School
        has("pill", "medicine", "vitamin", "tablet") -> Icons.Outlined.Medication; has("swim") -> Icons.Outlined.Pool; has("shower", "bath") -> Icons.Outlined.Shower; has("mood", "energy") -> Icons.Outlined.Mood; has("money", "save", "spend") -> Icons.Outlined.Savings; has("clean", "tidy") -> Icons.Outlined.CleaningServices
        tag == "TIME" || tag == "DURATION" -> Icons.Outlined.Timer; tag == "YESNO" -> Icons.Outlined.TaskAlt; tag == "WAR" -> Icons.Outlined.Shield; tag == "GOAL" -> Icons.Outlined.Flag; else -> Icons.Outlined.Insights }
}

/** The colour a tracker was given, or the one of all habits. */
internal fun trackTint(t: LifeItem): Color = if (t.amount2 > 0) Color(LifeFacts.EVENT_COLORS[(t.amount2.toInt() - 1).mod(LifeFacts.EVENT_COLORS.size)]) else LifeArea.HABITS.color

/** A ring that fills up around whatever is in it. */
@Composable
internal fun Ring(part: Float, tint: Color, size: Dp, width: Dp = 5.dp, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val p by animateFloatAsState(part.coerceIn(0f, 1f), tween((LocalMotion.current * 1100).toInt()), label = "ring"); val back = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { val w = width.toPx(); val o = Offset(w / 2, w / 2); val s = Size(this.size.width - w, this.size.height - w); drawArc(back, 0f, 360f, false, o, s, style = Stroke(w)); if (p > 0f) drawArc(tint, -90f, 360f * p, false, o, s, style = Stroke(w, cap = StrokeCap.Round)) }
        content()
    }
}

/** Trackers (time trackers too), bad habits you are at war with, and goals. Most of it is logged right on the cards. */
@Composable
fun HabitsScreen(vm: AppViewModel, nav: NavHostController, startTab: String = "", startAdd: Boolean = false) {
    val life = vm.app.life; val items by life.items.collectAsState(); val tx by life.tx.collectAsState(); val today = LifeLogic.today()
    var tab by rememberSaveable { mutableIntStateOf(tabs.indexOf(startTab).coerceAtLeast(0)) }
    var editing by rememberOpen(); var logging by remember { mutableStateOf<Pair<LifeItem, Long>?>(null) }; var progress by rememberOpen()
    var warlog by remember { mutableStateOf<Pair<LifeItem, String>?>(null) }; var slipping by rememberOpen()
    fun add() { editing = when (tab) { 0 -> LifeItem(kind = LifeKind.TRACKER, tag = "COUNT"); 1 -> LifeItem(kind = LifeKind.BADHABIT, tag = "ACTIVE", day = today); else -> LifeItem(kind = LifeKind.GOAL) } }
    var added by rememberSaveable { mutableStateOf(!startAdd) }
    LaunchedEffect(Unit) { if (!added) { added = true; add() } }
    val trackers = remember(items) { items.filter { it.kind == LifeKind.TRACKER } }; val logs = remember(items) { items.filter { it.kind == LifeKind.TRACK }.groupBy { it.ref } }; val running = remember(items) { LifeLogic.runningTime(items) }
    LifeScaffold("Habits", nav, settings = LifeArea.HABITS, fab = { FloatingActionButton(onClick = ::add, containerColor = LifeArea.HABITS.color, contentColor = Color.White) { Icon(Icons.Outlined.Add, when (tab) { 0 -> "New tracker"; 1 -> "New habit to break"; else -> "New goal" }) } }) { pad ->
        Column(Modifier.padding(pad)) {
            Segments(tabs, tab, tint = LifeArea.HABITS.color) { tab = it }
            when (tab) {
                0 -> LazyColumn(Modifier.fillMaxSize()) {
                    if (trackers.isEmpty()) item { Empty(Icons.Outlined.Insights, "Track anything", "Water, sleep, weight, a daily yes or no, or time spent on reading, gaming or anything else.", "Make a tracker", ::add) }
                    else item(key = "head") {
                        val days = remember(trackers, logs) { trackers.associate { t -> t.id to LifeLogic.trackerDays(t, logs[t.id].orEmpty()) } }; val done = trackers.count { LifeLogic.trackerMet(it, days[it.id]?.get(today)) }
                        val best = trackers.map { it to LifeLogic.trackerStreak(it, days[it.id].orEmpty(), today) }.maxByOrNull { it.second }?.takeIf { it.second >= 2 }
                        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) { Ring(done.toFloat() / trackers.size, LifeArea.HABITS.color, 56.dp, 6.dp) { Text("$done", style = MaterialTheme.typography.titleMedium) }
                            Column(Modifier.padding(start = 16.dp)) { Text(if (done == trackers.size) "All done for today" else "$done of ${trackers.size} done today", style = MaterialTheme.typography.titleMedium); best?.let { (t, n) -> Text("${t.title}: $n days in a row", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } } }
                    }
                    items(trackers, key = { it.id }) { t -> TrackerCard(vm, t, logs[t.id].orEmpty(), running?.takeIf { it.ref == t.id }, today, Modifier.animateItem(), { logging = t to it }) { nav.navigate("life/tracker/${t.id}") } }
                    item { Gap(96) }
                }
                1 -> LazyColumn(Modifier.fillMaxSize()) {
                    val habits = items.filter { it.kind == LifeKind.BADHABIT }.sortedBy { it.tag != "ACTIVE" }
                    if (habits.isEmpty()) item { Empty(Icons.Outlined.Shield, "Break a habit", "The ring counts clean days. Log the urges and the times you resisted; after a slip the run starts again, but your best run stays.", "Declare war", ::add) }
                    items(habits, key = { it.id }) { h -> WarCard(items, h, Modifier.animateItem(), { nav.navigate("life/war/${h.id}") }, { warlog = h to it }, { slipping = h }) }
                    item { Gap(96) }
                }
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    val goals = items.filter { it.kind == LifeKind.GOAL }.sortedWith(compareBy<LifeItem> { it.flag }.thenBy { it.day ?: Long.MAX_VALUE })
                    if (goals.isEmpty()) item { Empty(Icons.Outlined.Flag, "Set a goal", "With a target and a date: save 50,000, read 20 books, run 100 km. A goal can also follow a savings wallet by itself.", "Set one", ::add) }
                    items(goals, key = { it.id }) { g -> GoalCard(g, g.ref?.let { r -> items.firstOrNull { it.id == r && it.kind == LifeKind.WALLET } }, tx, today, Modifier.animateItem(), { editing = g }, { progress = g }) { done -> vm.run { life.put(g.copy(flag = done)) } } }
                    item { Gap(96) }
                }
            }
        }
    }
    editing?.let { HabitDialog(vm, it, items) { editing = null } }
    logging?.let { (t, d) -> TrackDialog(vm, t, day = d) { logging = null } }
    warlog?.let { (h, k) -> WarLogDialog(vm, h, kind = k) { warlog = null } }
    slipping?.let { SlipDialog(vm, it) { slipping = null } }
    progress?.let { ProgressSheet(vm, it) { progress = null } }
}

/** Adds [by] to the count of a day: to its plain log when there is one, or as a new one. */
internal suspend fun step(life: LifeStore, t: LifeItem, logs: List<LifeItem>, day: Long, by: Double) {
    val last = logs.filter { it.day == day && it.body.isBlank() && it.at == null }.maxByOrNull { it.createdAt }
    if (last != null) life.put(last.copy(amount = (last.amount + by).coerceAtLeast(0.0))) else if (by > 0) life.put(LifeItem(kind = LifeKind.TRACK, ref = t.id, title = t.title, day = day, amount = by))
}
/** Yes becomes no and the other way round; a day without an answer becomes a yes. */
internal suspend fun flip(life: LifeStore, t: LifeItem, logs: List<LifeItem>, day: Long) {
    val last = logs.filter { it.day == day }.maxByOrNull { it.createdAt }
    if (last != null) life.put(last.copy(amount = if (last.amount > 0) 0.0 else 1.0)) else life.put(LifeItem(kind = LifeKind.TRACK, ref = t.id, title = t.title, day = day, amount = 1.0))
}

@Composable
internal fun TrackerCard(vm: AppViewModel, t: LifeItem, logs: List<LifeItem>, running: LifeItem?, today: Long, modifier: Modifier = Modifier, onLog: (Long) -> Unit, onOpen: () -> Unit) {
    val life = vm.app.life; val tint = trackTint(t); val ink = tint.readableOn(MaterialTheme.colorScheme.surfaceContainerLow); val touch = LocalHapticFeedback.current
    // While its clock runs, the card counts along.
    val now = if (running != null) app.focusproject.ui.rememberNow(1_000, running.at ?: 0L) else 0L
    val days = remember(t, logs, if (running != null) now / 5_000 else 0L) { LifeLogic.trackerDays(t, logs) }; val v = days[today]; val run = remember(days, today) { LifeLogic.trackerStreak(t, days, today) }
    val part = when { v == null -> 0f; t.amount > 0 && t.tag != "SCALE" && t.tag != "YESNO" -> (v / t.amount).toFloat(); t.tag == "SCALE" -> (v / 10).toFloat(); v > 0 -> 1f; else -> 0f }
    LifeCard(null, modifier, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ring(part, tint, 54.dp) { Icon(habitIcon(t.title, t.tag), null, Modifier.size(24.dp), tint = ink) }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(t.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val s = running?.let { ((now - (it.at ?: now)) / 1000).coerceAtLeast(0) }
                Text(if (s != null) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else if (v == null) (if (t.amount > 0) "Goal ${LifeLogic.trackerValue(t, t.amount)}" else "Not yet today") else if (t.amount > 0) (if (t.tag == "COUNT" || t.tag == "AMOUNT") LifeLogic.money(v) else LifeLogic.trackerValue(t, v)) + " of " + LifeLogic.trackerValue(t, t.amount) else LifeLogic.trackerValue(t, v), style = if (s != null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyMedium, color = if (s != null) ink else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when (t.tag) {
                "YESNO" -> { val on = (v ?: 0.0) > 0; val c by animateColorAsState(if (on) tint else Color.Transparent, label = "yes"); val k by animateFloatAsState(if (on) 1f else 0.9f, spring(0.4f, 420f), label = "yes")
                    Box(Modifier.size(48.dp).scale(k).clip(CircleShape).background(c).border(2.dp, if (on) tint else MaterialTheme.colorScheme.outline, CircleShape).clickable(onClickLabel = if (on) "No" else "Yes") { touch.performHapticFeedback(HapticFeedbackType.ToggleOn); vm.run { flip(life, t, logs, today) } }, contentAlignment = Alignment.Center) { if (on) Icon(Icons.Outlined.Check, "Yes today", tint = Color.White) else if (v != null) Icon(Icons.Outlined.Close, "No today", tint = MaterialTheme.colorScheme.onSurfaceVariant) } }
                "COUNT" -> Row(Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape), verticalAlignment = Alignment.CenterVertically) { if ((v ?: 0.0) > 0) IconButton(onClick = { vm.run { step(life, t, logs, today, -1.0) } }) { Icon(Icons.Outlined.Remove, "One less ${t.title}") }
                    FilledIconButton(onClick = { touch.performHapticFeedback(HapticFeedbackType.SegmentTick); vm.run { step(life, t, logs, today, 1.0) } }, colors = IconButtonDefaults.filledIconButtonColors(containerColor = tint, contentColor = Color.White)) { Icon(Icons.Outlined.Add, "One more ${t.title}") } }
                "TIME" -> FilledIconButton(onClick = { vm.run { if (running != null) life.stopTime() else life.startTime(t) } }, Modifier.size(48.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = tint, contentColor = Color.White)) { Icon(if (running != null) Icons.Outlined.Stop else Icons.Outlined.PlayArrow, if (running != null) "Stop ${t.title}" else "Start ${t.title}") }
                else -> FilledTonalButton(onClick = { onLog(today) }) { Text("Log") }
            }
        }
        Gap(12)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            // The last seven days. A tap on one that is over fills it in.
            val week = (6 downTo 0).map { today - it }; val peak = week.maxOf { days[it] ?: 0.0 }.coerceAtLeast(if (t.amount > 0) t.amount else if (t.tag == "SCALE") 10.0 else 0.001)
            week.forEach { d -> val x = days[d] ?: 0.0; val met = LifeLogic.trackerMet(t, days[d])
                Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Log ${LifeLogic.dayWords(d)}") { if (t.tag == "YESNO") vm.run { flip(life, t, logs, d) } else onLog(d) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    val h by animateFloatAsState((x / peak).toFloat().coerceIn(0.12f, 1f), tween((LocalMotion.current * 700).toInt()), label = "bar")
                    Box(Modifier.height(30.dp), contentAlignment = Alignment.BottomCenter) { Box(Modifier.width(16.dp).fillMaxHeight(h).background(if (x <= 0) MaterialTheme.colorScheme.surfaceContainerHighest else if (met) tint else tint.copy(alpha = 0.45f), RoundedCornerShape(5.dp))) }
                    Text(LifeLogic.date(d).dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()), Modifier.padding(top = 3.dp), style = MaterialTheme.typography.labelSmall, color = if (d == today) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (d == today) FontWeight.Bold else null)
                } }
            Row(Modifier.width(64.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) { if (run >= 2) { Icon(Icons.Outlined.LocalFireDepartment, "Days in a row", Modifier.size(18.dp), tint = LifeArea.HABITS.ink); Text("$run", style = MaterialTheme.typography.titleSmall) } }
        }
    }
}

@Composable
private fun WarCard(items: List<LifeItem>, h: LifeItem, modifier: Modifier = Modifier, onOpen: (() -> Unit)?, onLog: (String) -> Unit, onSlip: () -> Unit) {
    val active = h.tag == "ACTIVE"; val run = LifeLogic.runDays(h); val next = LifeLogic.nextMilestone(run); val last = LifeLogic.lastMilestone(run); val good = LifeArea.MONEY.color
    LifeCard(null, modifier, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ring(if (active) (run - last).toFloat() / (next - last).coerceAtLeast(1) else 1f, if (active) LifeArea.HABITS.color else good, 92.dp, 8.dp) { Column(horizontalAlignment = Alignment.CenterHorizontally) { if (active) { Text("$run", style = MaterialTheme.typography.headlineMedium); Text(if (run == 1L) "day" else "days", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } else Icon(Icons.Outlined.EmojiEvents, "Won", Modifier.size(36.dp), tint = good) } }
            Column(Modifier.weight(1f).padding(start = 18.dp)) {
                Text(h.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(if (active) "${next - run} more to $next" else "Won, best run ${LifeLogic.best(h)} days", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val wins = items.count { it.kind == LifeKind.WARLOG && it.ref == h.id && it.tag == "WIN" }; val slips = items.count { it.kind == LifeKind.SLIP && it.ref == h.id }
                Text(listOfNotNull(if (active) "best ${LifeLogic.best(h)}" else null, wins.takeIf { it > 0 }?.let { "$it resisted" }, slips.takeIf { it > 0 }?.let { many(it, "slip") }).joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (active) Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WarButton("Resisted", Icons.Outlined.Shield, good, Modifier.weight(1f)) { onLog("WIN") }; WarButton("Urge", Icons.Outlined.Bolt, Color(0xFFE0A100), Modifier.weight(1f)) { onLog("URGE") }; WarButton("Slipped", Icons.Outlined.TrendingDown, MaterialTheme.colorScheme.error, Modifier.weight(1f), onSlip)
        }
    }
}

@Composable
private fun WarButton(label: String, icon: ImageVector, tint: Color, modifier: Modifier, onClick: () -> Unit) = Column(modifier.clip(RoundedCornerShape(16.dp)).background(tint.copy(alpha = 0.14f)).clickable(onClick = onClick).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Icon(icon, null, tint = tint.readableOn(MaterialTheme.colorScheme.surface)); Text(label, style = MaterialTheme.typography.labelMedium)
}

@Composable
private fun GoalCard(g: LifeItem, wallet: LifeItem?, tx: List<app.focusproject.data.MoneyTx>, today: Long, modifier: Modifier, onOpen: () -> Unit, onProgress: () -> Unit, onDone: (Boolean) -> Unit) {
    val have = if (wallet != null) LifeLogic.balance(wallet, tx) else g.amount2; val part = if (g.flag) 1f else if (g.amount > 0) (have / g.amount).toFloat().coerceIn(0f, 1f) else 0f; val tint = if (g.flag) LifeArea.MONEY.color else LifeArea.HABITS.color
    val hide = LocalHideMoney.current
    fun say(v: Double) = if (wallet != null) (if (hide) "\u2022\u2022\u2022\u2022" else LifeLogic.cash(v)) else LifeLogic.money(v) + g.extra.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
    val left = g.day?.let { it - today }
    LifeCard(null, modifier, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ring(part, tint, 64.dp, 6.dp) { if (g.flag) Icon(Icons.Outlined.Check, "Reached", tint = tint.readableOn(MaterialTheme.colorScheme.surface)) else if (g.amount > 0) Text("${(part * 100).toInt()}%", style = MaterialTheme.typography.titleSmall) else Icon(habitIcon(g.title, "GOAL"), null, tint = tint.readableOn(MaterialTheme.colorScheme.surface)) }
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(g.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (g.amount > 0) Text("${if (wallet != null) say(have) else LifeLogic.money(have)} of ${say(g.amount)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (g.flag) Text("Reached", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else if (left != null) Text(if (left < 0) "${-left} days over" else if (left == 0L) "Due today" else "$left days left, until ${LifeLogic.dayWords(g.day)}", style = MaterialTheme.typography.bodySmall, color = if (left < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (g.amount > 0 && !g.flag && left != null && left > 0 && have < g.amount) { val per = (g.amount - have) / left * (if (left > 45) 30 else 1); val near = if (per >= 100) Math.ceil(per) else Math.ceil(per * 10) / 10; Text("${say(near)} a ${if (left > 45) "month" else "day"} gets you there.", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium) }
        if (wallet != null) Text("Follows the wallet ${wallet.title}.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { if (!g.flag && g.amount > 0 && wallet == null) FilledTonalButton(onClick = onProgress) { Text("Add progress") }; TextButton(onClick = { onDone(!g.flag) }) { Text(if (g.flag) "Not reached yet" else "Reached it") } }
    }
}

// ---------------------------------------------------------------------------------------------------------------- pages

/** One tracker: its totals and bars, every day of it in the calendar, and what was logged. */
@Composable
fun TrackerScreen(vm: AppViewModel, nav: NavHostController, id: String) {
    val items by vm.app.life.items.collectAsState(); val t = items.firstOrNull { it.id == id }
    var edit by rememberSaveable { mutableStateOf(false) }; var log by rememberOpen(); var add by remember { mutableStateOf<Long?>(null) }; var span by rememberSaveable { mutableIntStateOf(1) }; var month by remember { mutableStateOf(YearMonth.now()) }; var all by rememberSaveable { mutableStateOf(false) }
    FollowToday(month, { YearMonth.from(it) }) { month = it }
    if (t == null) { LifeScaffold("Tracker", nav) { pad -> Column(Modifier.padding(pad)) { Hint("This tracker is not here. It may be in the recycle bin.") } }; return }
    Tinted(trackTint(t)) { val tint = trackTint(t)
        LifeScaffold(t.title, nav, actions = { IconButton(onClick = { edit = true }) { Icon(Icons.Outlined.Edit, "Edit tracker") } }, fab = { FloatingActionButton(onClick = { add = LifeLogic.today() }, containerColor = tint, contentColor = Color.White) { Icon(Icons.Outlined.Add, "Add a log") } }) { pad ->
            val today = LifeLogic.today(); val logs = remember(items) { items.filter { it.kind == LifeKind.TRACK && it.ref == id }.sortedByDescending { it.at ?: (LifeLogic.startOf(it.day ?: 0) + it.createdAt % 86_400_000L) } }
            val byDay = remember(logs, t) { LifeLogic.trackerDays(t, logs) }; val n = listOf(7, 30, 90, 365)[span]; val days = (today - n + 1..today).map { it to byDay[it] }; val had = days.mapNotNull { it.second }
            val time = t.tag == "TIME" || t.tag == "DURATION"; val level = t.tag == "SCALE" || t.tag == "AMOUNT"; val peak = (byDay.values.maxOrNull() ?: 1.0).coerceAtLeast(if (t.amount > 0) t.amount else 0.001)
            LazyColumn(Modifier.padding(pad).fillMaxSize()) {
                item(key = "card") { TrackerCard(vm, t, logs, LifeLogic.runningTime(logs), today, onLog = { add = it }) {} }
                item(key = "calendar") { LifeCard(null) { MonthCalendar(month, { month = it }, look = DayLook.SQUARE, mark = { d -> val v = byDay[d.toEpochDay()]; if (v == null) DayMark() else DayMark(fill = if (v <= 0) null else tint.copy(alpha = 0.22f + 0.7f * (v / peak).toFloat().coerceIn(0f, 1f)), note = if (t.tag == "YESNO") (if (v > 0) "" else "no") else brief(t, v), said = LifeLogic.trackerValue(t, v)) }) { d -> if (d.toEpochDay() <= today) { val one = logs.filter { it.day == d.toEpochDay() }; if (one.size == 1 && !one[0].flag) log = one[0] else add = d.toEpochDay() } } } }
                item(key = "sum") { LifeCard(null) {
                    Segments(listOf("Week", "30 days", "90 days", "Year"), span, Modifier.padding(horizontal = 0.dp)) { span = it }
                    Row(Modifier.padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                        if (t.tag != "SCALE" && t.tag != "YESNO") Stat(LifeLogic.trackerValue(t, LifeLogic.round2(had.sum())), "in all"); if (t.tag != "YESNO") Stat(if (had.isEmpty()) "-" else LifeLogic.trackerValue(t, Math.round(had.average() * 10) / 10.0), "a logged day")
                        Stat("${had.count { it > 0 }} of $n", "days"); if (t.amount > 0) Stat("${had.count { it >= t.amount }}", "goal reached")
                    }
                    Gap(12)
                    // Long spans are drawn as weeks, so the bars stay wide enough to tap.
                    val bars = days.chunked(if (n > 90) 7 else 1).map { c -> val v = c.mapNotNull { it.second }.let { l -> if (l.isEmpty()) 0.0 else if (level) l.average() else l.sum() }; val d = LifeLogic.date(c[0].first)
                        TapBar(if (n <= 7) d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()).take(3) else "${d.dayOfMonth}/${d.monthValue}", listOf(tint to Math.round(v)), (if (c.size > 1) "Week of " else "") + LifeLogic.dayLabel(c[0].first) + ": " + LifeLogic.trackerValue(t, Math.round(v * 10) / 10.0)) }
                    TapBars(bars, { if (time) LifeLogic.minutes(it) else LifeLogic.money(it.toDouble()) }, labelEvery = if (n <= 7) 1 else if (n <= 30) 5 else if (n <= 90) 15 else 8, emptyText = "Nothing logged in this time")
                } }
                if (time && logs.any { it.at != null }) item(key = "hours") { LifeCard("When in the day") { val by = LongArray(24); logs.filter { it.at != null && (it.day ?: 0) > today - n }.forEach { l -> by[hourOf(l.at!!)] += LifeLogic.timeMinutes(l).toLong() }
                    TapBars(by.mapIndexed { h, m -> TapBar("$h", listOf(tint to m), "$h:00: ${LifeLogic.minutes(m)}") }, { LifeLogic.minutes(it) }, labelEvery = 6, height = 80) } }
                if (logs.isEmpty()) item { Hint("Nothing logged yet.") } else item(key = "log") { Text("Log", Modifier.padding(start = 24.dp, top = 14.dp, bottom = 2.dp), style = MaterialTheme.typography.titleSmall) }
                items(if (all) logs.take(1000) else logs.take(8), key = { it.id }) { l -> val on = l.flag && l.at != null
                    Row(Modifier.animateItem().fillMaxWidth().clickable(enabled = !on) { log = l }.padding(horizontal = 24.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(LifeLogic.dayLabel(l.day) + (l.at?.let { ", ${TimeBlocks.at(it)}" } ?: ""), style = MaterialTheme.typography.bodyLarge); if (l.body.isNotBlank()) Text(LifeText.plain(l.body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                        Text(if (on) "running" else LifeLogic.trackerValue(t, l.amount), style = MaterialTheme.typography.titleSmall) } }
                if (logs.size > 8) item(key = "more") { TextButton(onClick = { all = !all }, Modifier.padding(horizontal = 12.dp)) { Text(if (all) "Show fewer" else "All ${logs.size} logs") } }
                item { Gap(96) }
            }
        }
        if (edit) HabitDialog(vm, t, items) { edit = false }
        add?.let { TrackDialog(vm, t, day = it) { add = null } }
        log?.let { TrackDialog(vm, t, it) { log = null } }
    }
}

private fun hourOf(at: Long) = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).hour
/** A value short enough to stand on a day of the calendar. */
private fun brief(t: LifeItem, v: Double): String = if (t.tag == "TIME" || t.tag == "DURATION") (if (v >= 60) "%.1fh".format(v / 60).replace(".0h", "h") else "${Math.round(v)}m") else if (v >= 10_000) "${Math.round(v / 1000)}k" else LifeLogic.money(Math.round(v * 10) / 10.0).replace(",", "").take(5)

/** The war with one habit: the run, everything logged, what sets it off, and help when an urge comes. */
@Composable
fun WarScreen(vm: AppViewModel, nav: NavHostController, id: String) {
    val life = vm.app.life; val items by life.items.collectAsState(); val h = items.firstOrNull { it.id == id }
    var edit by rememberSaveable { mutableStateOf(false) }; var add by remember { mutableStateOf<String?>(null) }; var slip by remember { mutableStateOf(false) }; var log by rememberOpen(); var help by rememberSaveable { mutableStateOf("") }; var month by remember { mutableStateOf(YearMonth.now()) }; var all by rememberSaveable { mutableStateOf(false) }
    FollowToday(month, { YearMonth.from(it) }) { month = it }
    val job = rememberAiJob(vm); val good = LifeArea.MONEY.color; val urge = Color(0xFFE0A100)
    LifeScaffold(h?.title ?: "War mode", nav, actions = { if (h != null) IconButton(onClick = { edit = true }) { Icon(Icons.Outlined.Edit, "Edit habit") } }) { pad ->
        if (h == null) { Column(Modifier.padding(pad)) { Hint("This habit is not here. It may be in the recycle bin.") }; return@LifeScaffold }
        val people = remember(items) { LifePeople.people(items) }; val bad = MaterialTheme.colorScheme.error
        val logs = remember(items) { items.filter { (it.kind == LifeKind.WARLOG || it.kind == LifeKind.SLIP) && it.ref == id }.sortedByDescending { it.at ?: 0 } }; val byDay = remember(logs) { logs.groupBy { it.day } }
        LazyColumn(Modifier.padding(pad).fillMaxSize()) {
            item(key = "card") { WarCard(items, h, Modifier, null, { add = it }, { slip = true }) }
            item(key = "marks") { Milestones(LifeLogic.best(h), if (h.tag == "ACTIVE") LifeLogic.runDays(h) else LifeLogic.best(h)) }
            if (h.body.isNotBlank()) item(key = "why") { LifeCard("Why I am doing this", icon = Icons.Outlined.FavoriteBorder, tint = LifeArea.HABITS.color) { MentionText(h.body, people, style = MaterialTheme.typography.bodyLarge, onPerson = { nav.navigate("life/person/${it.id}") }) } }
            if (h.tag == "ACTIVE") item(key = "help") { LifeCard("Feeling an urge?", icon = Icons.Outlined.AutoAwesome, tint = LifeArea.HABITS.color, action = { if (job.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else TextButton(onClick = { job.start { ai -> help = ai.urge(h, items) } }) { Text("Help me now") } }) {
                if (help.isBlank()) Text("Urges peak and pass within minutes. Tap for a plan made from your own reasons, triggers and wins.", color = MaterialTheme.colorScheme.onSurfaceVariant) else MarkdownView(help) } }
            item(key = "calendar") { LifeCard(null) { MonthCalendar(month, { month = it }, look = DayLook.SQUARE, mark = { d -> val l = byDay[d.toEpochDay()].orEmpty(); val since = h.day ?: Long.MAX_VALUE; val clean = h.tag == "ACTIVE" && d.toEpochDay() in since..LifeLogic.today()
                DayMark(fill = if (l.any { it.kind == LifeKind.SLIP }) bad.copy(alpha = 0.75f) else if (clean) good.copy(alpha = 0.3f) else null, dots = l.filter { it.kind == LifeKind.WARLOG && it.tag != "NOTE" }.map { if (it.tag == "WIN") good else urge }.take(3), said = listOfNotNull(if (clean) "clean" else null, l.size.takeIf { it > 0 }?.let { "$it logged" }).joinToString(", ")) }) { d -> byDay[d.toEpochDay()]?.firstOrNull()?.let { log = it } }
                Row(Modifier.padding(start = 6.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) { Key("Clean", good.copy(alpha = 0.45f)); Key("Slip", bad); Key("Urge", urge); Key("Resisted", good) } } }
            if (logs.count { it.tag != "NOTE" } >= 3) item(key = "when") { LifeCard("When it comes") { val by = LongArray(24); logs.filter { it.tag != "NOTE" }.forEach { l -> l.at?.let { by[hourOf(it)]++ } }
                TapBars(by.mapIndexed { i, c -> TapBar("$i", listOf(LifeArea.HABITS.color to c), "$i:00: $c") }, { "$it" }, labelEvery = 6, height = 80)
                val top = triggers(logs).take(3); if (top.isNotEmpty()) Text("Most often: " + top.joinToString(", ") { "${it.first} (${it.second})" }, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium) } }
            if (logs.isNotEmpty()) item(key = "log") { Text("Log", Modifier.padding(start = 24.dp, top = 14.dp, bottom = 2.dp), style = MaterialTheme.typography.titleSmall) }
            items(if (all) logs else logs.take(10), key = { it.id }) { l -> val (icon, c) = when { l.kind == LifeKind.SLIP -> Icons.Outlined.TrendingDown to bad; l.tag == "WIN" -> Icons.Outlined.Shield to good; l.tag == "URGE" -> Icons.Outlined.Bolt to urge; else -> Icons.Outlined.Notes to MaterialTheme.colorScheme.onSurfaceVariant }
                Row(Modifier.animateItem().fillMaxWidth().clickable { log = l }.padding(horizontal = 20.dp, vertical = 8.dp)) { AreaDot(icon, c.readableOn(MaterialTheme.colorScheme.surface), 38); Column(Modifier.weight(1f).padding(start = 14.dp)) { Text((if (l.kind == LifeKind.SLIP) "Slipped" else warWord(l.tag).replaceFirstChar { it.uppercase() }) + if (l.kind == LifeKind.WARLOG && l.amount > 0) ", strength ${l.amount.toInt()} of 5" else "", style = MaterialTheme.typography.titleSmall)
                    Text(LifeLogic.dayLabel(l.day) + (l.at?.let { ", " + TimeBlocks.at(it) } ?: ""), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); if (l.body.isNotBlank()) MentionText(l.body, people, onPerson = { nav.navigate("life/person/${it.id}") }) } } }
            if (logs.size > 10) item(key = "more") { TextButton(onClick = { all = !all }, Modifier.padding(horizontal = 12.dp)) { Text(if (all) "Show fewer" else "All ${logs.size}") } }
            item(key = "end") { TextButton(onClick = { vm.run { life.put(if (h.tag == "ACTIVE") h.copy(tag = "WON", amount = LifeLogic.best(h).toDouble()) else h.copy(tag = "ACTIVE", day = LifeLogic.today())) } }, Modifier.padding(12.dp)) { Icon(if (h.tag == "ACTIVE") Icons.Outlined.EmojiEvents else Icons.Outlined.Replay, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(if (h.tag == "ACTIVE") "Mark the war as won" else "Take it up again") } }
            item { Gap(60) }
        }
        if (edit) HabitDialog(vm, h, items) { edit = false }
        add?.let { WarLogDialog(vm, h, kind = it) { add = null } }
        if (slip) SlipDialog(vm, h) { slip = false }
        log?.let { l -> if (l.kind == LifeKind.WARLOG) WarLogDialog(vm, h, l) { log = null } else SlipDialog(vm, h, l) { log = null } }
    }
}

@Composable
private fun Key(name: String, color: Color) = Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(10.dp).background(color, RoundedCornerShape(3.dp))); Text(name, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }

/** The marks on the way: the ones reached in this run, the ones reached before, and those to come. */
@Composable
private fun Milestones(best: Long, run: Long) = Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
    val marks = LifeLogic.milestones; val at = marks.indexOfFirst { it > run }.let { if (it < 0) marks.size else it }; val show = marks.subList((at - 3).coerceIn(0, marks.size - 6), (at - 3).coerceIn(0, marks.size - 6) + 6)
    show.forEachIndexed { i, m -> val here = m <= run; val before = m <= best
        Column(Modifier.appear(i), horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.size(40.dp).background(if (here) LifeArea.HABITS.color else if (before) LifeArea.HABITS.color.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) { if (here) Icon(Icons.Outlined.Check, null, Modifier.size(20.dp), tint = Color.White) else Text("$m", style = MaterialTheme.typography.labelMedium) }
            Text(if (m >= 365 && m % 365 == 0L) "${m / 365} y" else "$m d", Modifier.padding(top = 3.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
}

// ---------------------------------------------------------------------------------------------------------------- forms

/** What set off urges and slips so far, most often first: whole notes that are short, and the usual words in longer ones. */
internal fun triggers(logs: List<LifeItem>): List<Pair<String, Int>> = logs.flatMap { l -> val b = LifeText.plain(l.body).trim(); (if (b.length in 2..24) listOf(b.trim('.', ' ')) else usual.filter { it.lowercase() in b.lowercase() }).map { it.lowercase().replaceFirstChar { c -> c.uppercase() } }.distinct() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value }
private val usual = listOf("Stress", "Boredom", "Tired", "Alone", "Late at night", "With friends", "Hungry", "After an argument")

/** The colours a tracker or an event can have. */
@Composable
internal fun ColorPick(selected: Int, onPick: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { LifeFacts.EVENT_COLORS.forEachIndexed { i, c -> val on = selected == i + 1; val s by animateFloatAsState(if (on) 1.12f else 1f, spring(0.4f, 420f), label = "colour")
        Box(Modifier.size(34.dp).scale(s).background(Color(c), CircleShape).clip(CircleShape).clickable(onClickLabel = "Colour ${i + 1}") { onPick(if (on) 0 else i + 1) }, contentAlignment = Alignment.Center) { if (on) Icon(Icons.Outlined.Check, "Chosen", Modifier.size(20.dp), tint = Color.White) }
    } }
}

/** A number in the middle of a sheet, typed or changed with the buttons beside it. */
@Composable
private fun BigNumber(value: String, onChange: (String) -> Unit, unit: String, step: Double, tint: Color) = Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
    fun by(d: Double) = onChange(LifeLogic.money(((LifeLogic.parseAmount(value) ?: 0.0) + d).coerceAtLeast(0.0)).replace(",", ""))
    FilledTonalIconButton(onClick = { by(-step) }, Modifier.size(52.dp)) { Icon(Icons.Outlined.Remove, "Less") }
    Column(Modifier.widthIn(min = 120.dp).padding(horizontal = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        BasicTextField(value, { onChange(it.take(12)) }, Modifier.width(150.dp).semantics { contentDescription = "Amount" }, textStyle = MaterialTheme.typography.displayMedium.copy(textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface), singleLine = true, cursorBrush = SolidColor(tint), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            decorationBox = { inner -> Box(contentAlignment = Alignment.Center) { if (value.isEmpty()) Text("0", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)); inner() } })
        if (unit.isNotBlank()) Text(unit, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    FilledIconButton(onClick = { by(step) }, Modifier.size(52.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = tint, contentColor = Color.White)) { Icon(Icons.Outlined.Add, "More") }
}

/** Logs a value of a tracker, each kind in its own way: yes or no, a scale to tap, a number, or minutes with the usual lengths at hand. */
@Composable
internal fun TrackDialog(vm: AppViewModel, t: LifeItem, existing: LifeItem? = null, day: Long = LifeLogic.today(), onDone: () -> Unit) {
    val items by vm.app.life.items.collectAsState(); val tint = trackTint(t); val timed = t.tag == "TIME"; val minutes = timed || t.tag == "DURATION"
    var v by rememberSaveable { mutableStateOf(existing?.let { LifeLogic.money(it.amount).replace(",", "") } ?: "") }; var note by rememberSaveable { mutableStateOf(existing?.body ?: "") }; var on by rememberSaveable { mutableLongStateOf(existing?.day ?: day) }
    var from by rememberSaveable { mutableStateOf(existing?.at?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalTime().withSecond(0).withNano(0) }) }; var pick by rememberSaveable { mutableStateOf("") }; val amt = LifeLogic.parseAmount(v)
    // The values used most, for one tap.
    val often = remember { val l = items.filter { it.kind == LifeKind.TRACK && it.ref == t.id && !it.flag && it.amount > 0 }.groupingBy { it.amount }.eachCount().entries.sortedByDescending { it.value }.map { it.key }; (if (minutes) (l.take(2) + listOf(15.0, 30.0, 45.0, 60.0, 90.0)) else l).distinct().take(5).sorted() }
    fun save(value: Double) { val at = if (timed) LifeLogic.date(on).atTime(from ?: LocalTime.NOON).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() else existing?.at
        vm.run { vm.app.life.put((existing ?: LifeItem(kind = LifeKind.TRACK, ref = t.id)).copy(title = t.title, day = on, amount = value, body = note.trim(), at = at, flag = false)) }; onDone() }
    Tinted(tint) { Sheet(onDone) { Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { AreaDot(habitIcon(t.title, t.tag), tint.readableOn(MaterialTheme.colorScheme.surface), 40); Text(t.title, Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis); if (existing != null) DeleteButton("this log of ${t.title}") { vm.run { vm.app.life.delete(existing.id) }; onDone() } }
        Gap(10)
        when (t.tag) {
            "YESNO" -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { listOf("1" to "Yes", "0" to "No").forEach { (k, n) -> val sel = v == k; Column(Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(if (sel) tint else MaterialTheme.colorScheme.surfaceContainerHigh).clickable { v = k; if (existing == null && note.isBlank()) save(k.toDouble()) }.padding(vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) { Icon(if (k == "1") Icons.Outlined.Check else Icons.Outlined.Close, null, Modifier.size(34.dp), tint = if (sel) Color.White else MaterialTheme.colorScheme.onSurface); Text(n, style = MaterialTheme.typography.titleMedium, color = if (sel) Color.White else MaterialTheme.colorScheme.onSurface) } } }
            "SCALE" -> { val n = amt?.toInt() ?: 0; AnimatedContent(n, Modifier.align(Alignment.CenterHorizontally), label = "scale") { Text(if (it == 0) "How was it?" else "$it", style = if (it == 0) MaterialTheme.typography.titleMedium else MaterialTheme.typography.displayMedium) }; Gap(10)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { (1..10).forEach { i -> val c by animateColorAsState(if (i <= n) tint.copy(alpha = 0.35f + 0.065f * i) else MaterialTheme.colorScheme.surfaceContainerHighest, label = "cell"); Box(Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(10.dp)).background(c).clickable(onClickLabel = "$i of 10") { v = "$i" }, contentAlignment = Alignment.BottomCenter) { Text("$i", Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.labelMedium) } } } }
            else -> { BigNumber(v, { v = it }, if (minutes) "minutes" else t.extra, if (minutes) 5.0 else if ((amt ?: 0.0) % 1 != 0.0) 0.1 else 1.0, tint)
                if (often.isNotEmpty()) FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) { often.forEach { o -> FilterChip(amt == o, { v = LifeLogic.money(o).replace(",", "") }, label = { Text(if (minutes) LifeLogic.minutes(o.toLong()) else LifeLogic.money(o)) }) } } }
        }
        Gap(12)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { AssistChip(onClick = { pick = "day" }, label = { Text(LifeLogic.dayLabel(on)) }, leadingIcon = { Icon(Icons.Outlined.Event, null, Modifier.size(18.dp)) }); if (timed) AssistChip(onClick = { pick = "time" }, label = { Text(from?.let { "from ${it}" } ?: "Started at") }, leadingIcon = { Icon(Icons.Outlined.Schedule, null, Modifier.size(18.dp)) }) }
        app.focusproject.ui.OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth().padding(top = 6.dp), placeholder = { Text("Note") }, shape = RoundedCornerShape(18.dp), maxLines = 4)
        Gap(14); Button(onClick = { amt?.let { save(it) } }, Modifier.fillMaxWidth().height(50.dp), enabled = amt != null) { Text(if (existing == null) "Log it" else "Save") }
    } } }
    when (pick) { "day" -> DayPicker(on, { pick = "" }, latest = LifeLogic.today()) { on = it }; "time" -> TimePick(from ?: LocalTime.now().withSecond(0).withNano(0), { pick = "" }, "Started at") { from = it } }
}

/** Words that were the reason before, each a tap away. */
@Composable
private fun Reasons(text: String, known: List<String>, onChange: (String) -> Unit) = FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    (known + usual).distinctBy { it.lowercase() }.take(8).forEach { w -> val on = w.lowercase() in text.lowercase(); FilterChip(on, { onChange(if (on) text.replace(Regex("(, )?" + Regex.escape(w), RegexOption.IGNORE_CASE), "").trimStart(',', ' ') else if (text.isBlank()) w else text.trimEnd().trimEnd(',') + ", " + w.lowercase()) }, label = { Text(w) }) }
}

/** An urge, a time it was resisted, or just a note, on the war with a habit. */
@Composable
internal fun WarLogDialog(vm: AppViewModel, h: LifeItem, existing: LifeItem? = null, kind: String = "URGE", onDone: () -> Unit) {
    val items by vm.app.life.items.collectAsState(); var k by rememberSaveable { mutableStateOf(existing?.tag ?: kind) }; var strong by rememberSaveable { mutableIntStateOf(existing?.amount?.toInt()?.takeIf { it > 0 } ?: 3) }; var text by rememberSaveable { mutableStateOf(existing?.body ?: "") }
    val known = remember { triggers(items.filter { (it.kind == LifeKind.WARLOG || it.kind == LifeKind.SLIP) && it.ref == h.id }).map { it.first }.take(4) }; val kinds = listOf("WIN" to "I resisted", "URGE" to "Urge", "NOTE" to "Note")
    val tint = when (k) { "WIN" -> LifeArea.MONEY.color; "URGE" -> LifeArea.HABITS.color; else -> LifeArea.VAULT.color }
    Tinted(tint) { Sheet(onDone) { Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) { Text(h.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge); if (existing != null) DeleteButton("this log") { vm.run { vm.app.life.delete(existing.id) }; onDone() } }
        Segments(kinds.map { it.second }, kinds.indexOfFirst { it.first == k }.coerceAtLeast(0)) { k = kinds[it].first }
        Column(Modifier.padding(horizontal = 20.dp)) {
            AnimatedVisibility(k != "NOTE") { Column { Text("How strong was it?", Modifier.padding(top = 6.dp, bottom = 6.dp), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { (1..5).forEach { i -> val c by animateColorAsState(if (i <= strong) tint else MaterialTheme.colorScheme.surfaceContainerHighest, label = "flame"); Box(Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(16.dp)).background(c).clickable(onClickLabel = "Strength $i") { strong = i }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.LocalFireDepartment, "Strength $i", Modifier.size((16 + i * 3).dp), tint = if (i <= strong) Color.White else MaterialTheme.colorScheme.onSurfaceVariant) } } } } }
            Text(if (k == "WIN") "What helped, and what was going on?" else "What was going on?", Modifier.padding(top = 14.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge)
            if (k != "NOTE") Reasons(text, known) { text = it }
            app.focusproject.ui.OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().padding(top = 4.dp), placeholder = { Text("Place, mood, who with") }, shape = RoundedCornerShape(18.dp), minLines = 2)
            Gap(14); Button(onClick = { vm.run { vm.app.life.put((existing ?: LifeItem(kind = LifeKind.WARLOG, ref = h.id, day = LifeLogic.today(), at = System.currentTimeMillis())).copy(title = h.title, tag = k, amount = if (k == "NOTE") 0.0 else strong.toDouble(), body = text.trim())) }; onDone() }, Modifier.fillMaxWidth().height(50.dp), enabled = k != "NOTE" || text.isNotBlank()) { Text(if (k == "WIN") "Well done, log it" else "Log it") }
        }
    } } }
}

/** A slip: when it was and what set it off. The run starts again from that day; the best run stays. */
@Composable
internal fun SlipDialog(vm: AppViewModel, h: LifeItem, existing: LifeItem? = null, onDone: () -> Unit) {
    val life = vm.app.life; val items by life.items.collectAsState(); var why by rememberSaveable { mutableStateOf(existing?.body ?: "") }; var day by rememberSaveable { mutableLongStateOf(existing?.day ?: LifeLogic.today()) }; var pick by rememberSaveable { mutableStateOf(false) }
    val known = remember { triggers(items.filter { (it.kind == LifeKind.WARLOG || it.kind == LifeKind.SLIP) && it.ref == h.id }).map { it.first }.take(4) }; val run = LifeLogic.runDays(h)
    Sheet(onDone) { Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Text(if (existing == null) "A slip is data, not failure" else "Slip on ${LifeLogic.dayWords(existing.day)}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge); if (existing != null) DeleteButton("this slip", "The day count is not changed; edit \"Clean since\" for that.") { vm.run { life.delete(existing.id) }; onDone() } }
        if (existing == null) Text(if (run > 0) "Your run of $run day${if (run == 1L) "" else "s"} ${if (run >= LifeLogic.best(h)) "is your best and stays on record." else "ends; your best is ${LifeLogic.best(h)}."}" else "The count starts again.", Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Gap(10); AssistChip(onClick = { pick = true }, label = { Text(LifeLogic.dayLabel(day)) }, leadingIcon = { Icon(Icons.Outlined.Event, null, Modifier.size(18.dp)) })
        Text("What set it off?", Modifier.padding(top = 8.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge); Reasons(why, known) { why = it }
        app.focusproject.ui.OutlinedTextField(why, { why = it }, Modifier.fillMaxWidth().padding(top = 4.dp), placeholder = { Text("A place, a person, a feeling") }, shape = RoundedCornerShape(18.dp), minLines = 2)
        Gap(14); Button(onClick = {
            val now = System.currentTimeMillis(); val at = existing?.at?.takeIf { existing.day == day } ?: if (day == LifeLogic.today()) now else LifeLogic.startOf(day) + 12 * 3_600_000L
            vm.run { life.put((existing ?: LifeItem(kind = LifeKind.SLIP, ref = h.id)).copy(title = h.title, at = at, day = day, body = why.trim()))
                // The best run is the one up to the slip, not up to today.
                if (existing == null) life.put(h.copy(amount = maxOf(h.amount.toLong(), (day - (h.day ?: day)).coerceAtLeast(0)).toDouble(), day = maxOf(day, h.day ?: day))) }
            onDone()
        }, Modifier.fillMaxWidth().height(50.dp)) { Text(if (existing == null) "Log it and start again" else "Save") }
    } }
    if (pick) DayPicker(day, { pick = false }, latest = LifeLogic.today()) { day = it }
}

@Composable
private fun ProgressSheet(vm: AppViewModel, g: LifeItem, onDone: () -> Unit) {
    var v by remember { mutableStateOf("") }; val add = LifeLogic.parseAmount(v) ?: 0.0; val now = g.amount2 + add; val step = listOf(1.0, 5.0, 10.0, 50.0, 100.0, 500.0, 1000.0, 5000.0).last { it <= maxOf(1.0, g.amount / 40) }
    Sheet(onDone) { Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(g.title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center); Gap(12)
        Ring((now / g.amount).toFloat(), LifeArea.HABITS.color, 120.dp, 10.dp) { Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("${(now * 100 / g.amount).toInt().coerceIn(0, 100)}%", style = MaterialTheme.typography.headlineSmall); Text(LifeLogic.money(now), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        BigNumber(v, { v = it }, g.extra.ifBlank { "more" }, step, LifeArea.HABITS.color)
        Gap(8); Button(onClick = { vm.run { vm.app.life.put(g.copy(amount2 = now, flag = now >= g.amount)) }; onDone() }, Modifier.fillMaxWidth().height(50.dp), enabled = add != 0.0) { Text(if (now >= g.amount) "Add it, goal reached" else "Add it") }
    } }
}

private data class TrackType(val tag: String, val name: String, val what: String, val icon: ImageVector)
private val types = listOf(TrackType("COUNT", "Count", "Glasses, pages, push-ups: one tap adds one", Icons.Outlined.PlusOne), TrackType("YESNO", "Yes or no", "Did I do it today?", Icons.Outlined.TaskAlt), TrackType("TIME", "Stopwatch", "Start and stop it; the time is in the calendar", Icons.Outlined.Timer), TrackType("DURATION", "Minutes", "Written down afterwards", Icons.Outlined.HourglassBottom), TrackType("AMOUNT", "Amount", "Weight, distance, any number", Icons.Outlined.Straighten), TrackType("SCALE", "Scale 1 to 10", "Mood, energy, pain", Icons.Outlined.Tune))

/** The page to make or change a tracker, a habit to break or a goal. */
@Composable
internal fun HabitDialog(vm: AppViewModel, item: LifeItem, all: List<LifeItem>, onDone: () -> Unit) {
    val life = vm.app.life; val people = remember(all) { LifePeople.people(all) }; val exists = all.any { it.id == item.id }
    var title by rememberSaveable { mutableStateOf(item.title) }; var tag by rememberSaveable { mutableStateOf(item.tag) }; var extra by rememberSaveable { mutableStateOf(item.extra) }; var body by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(item.body, TextRange(item.body.length))) }; var hue by rememberSaveable { mutableIntStateOf(item.amount2.toInt()) }
    var target by rememberSaveable { mutableStateOf(if (item.amount > 0 && item.kind != LifeKind.BADHABIT) LifeLogic.money(item.amount).replace(",", "") else "") }; var day by rememberSaveable { mutableStateOf(item.day) }; var ref by rememberSaveable { mutableStateOf(item.ref) }; var pick by rememberSaveable { mutableStateOf("") }; var delete by rememberSaveable { mutableStateOf(false) }
    val tint = if (item.kind == LifeKind.TRACKER && hue > 0) Color(LifeFacts.EVENT_COLORS[(hue - 1).mod(LifeFacts.EVENT_COLORS.size)]) else LifeArea.HABITS.color
    Tinted(tint) { Editor((if (exists) "" else "New ") + when (item.kind) { LifeKind.TRACKER -> "tracker"; LifeKind.BADHABIT -> "habit to break"; else -> "goal" }.let { if (exists) it.replaceFirstChar { c -> c.uppercase() } else it }, onDone, canSave = title.isNotBlank(), state = listOf(title, tag, extra, body.text, hue, target, day, ref), tint = tint,
        actions = { if (exists) IconButton(onClick = { delete = true }) { Icon(Icons.Outlined.DeleteOutline, "Delete") } },
        onSave = { vm.run { life.put(item.copy(title = title.trim(), tag = tag, extra = extra.trim(), body = body.text.trim(), day = if (item.kind == LifeKind.TRACKER) item.day else day, amount = if (item.kind != LifeKind.BADHABIT) (LifeLogic.parseAmount(target) ?: 0.0) else item.amount, amount2 = if (item.kind == LifeKind.TRACKER) hue.toDouble() else item.amount2, ref = if (item.kind == LifeKind.GOAL) ref else item.ref)) }; onDone() }) {
        Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.padding(start = 20.dp)) { AreaDot(habitIcon(title, if (item.kind == LifeKind.BADHABIT) "WAR" else if (item.kind == LifeKind.GOAL) "GOAL" else tag), tint.readableOn(MaterialTheme.colorScheme.surface), 52) }; Writing(title, { title = it }, when (item.kind) { LifeKind.TRACKER -> "What to track"; LifeKind.BADHABIT -> "What to give up"; else -> "What to reach" }, Modifier.weight(1f), MaterialTheme.typography.headlineSmall, singleLine = true) }
        when (item.kind) {
            LifeKind.TRACKER -> {
                Text("How it is logged", Modifier.padding(start = 20.dp, top = 10.dp, bottom = 6.dp), style = MaterialTheme.typography.titleSmall)
                types.chunked(2).forEach { pair -> Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) { pair.forEach { x -> val on = tag == x.tag
                    Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(if (on) tint.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerLow).border(if (on) 2.dp else 0.dp, if (on) tint else Color.Transparent, RoundedCornerShape(18.dp)).clickable { tag = x.tag }.padding(14.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { Icon(x.icon, null, Modifier.size(20.dp), tint = tint.readableOn(MaterialTheme.colorScheme.surface)); Text(x.name, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleSmall) }; Text(x.what, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } } } }
                Gap(8)
                if (tag == "COUNT" || tag == "AMOUNT") { Writing(extra, { extra = it }, "Unit: glasses, km, kg", singleLine = true, icon = Icons.Outlined.Straighten); EditLine() }
                if (tag != "YESNO" && tag != "SCALE") { Writing(target, { target = it }, if (tag == "TIME" || tag == "DURATION") "Goal for a day in minutes, if any" else "Goal for a day, if any", singleLine = true, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal), icon = Icons.Outlined.Flag); EditLine() }
                Text("Colour", Modifier.padding(start = 20.dp, top = 14.dp, bottom = 8.dp), style = MaterialTheme.typography.titleSmall); Row(Modifier.padding(horizontal = 20.dp)) { ColorPick(hue) { hue = it } }
            }
            LifeKind.BADHABIT -> {
                EditRow(Icons.Outlined.Event, "Clean since", value = LifeLogic.dayLabel(day ?: LifeLogic.today()), onClick = { pick = "since" }); EditLine()
                Text("Why I am doing this", Modifier.padding(start = 20.dp, top = 14.dp), style = MaterialTheme.typography.titleSmall)
                Text("You will read this when it gets hard, so write it to yourself.", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Noting(body, { body = it }, "Because", people, all, minLines = 6)
            }
            else -> {
                val wallet = all.firstOrNull { it.kind == LifeKind.WALLET && it.id == ref }
                Writing(target, { target = it }, "Target, or empty for a goal without a number", singleLine = true, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal), icon = Icons.Outlined.Flag); EditLine()
                if (wallet == null) { Writing(extra, { extra = it }, "Unit: books, km, chapters", singleLine = true, icon = Icons.Outlined.Straighten); EditLine() }
                EditRow(Icons.Outlined.Event, "By when", value = day?.let { LifeLogic.dayLabel(it) } ?: "No date", onClick = { pick = "due" }) { if (day != null) IconButton(onClick = { day = null }) { Icon(Icons.Outlined.Close, "No date") } }; EditLine()
                EditRow(Icons.Outlined.AccountBalanceWallet, "Follows a savings wallet", value = wallet?.title ?: "No", onClick = { pick = "wallet" })
            }
        }
        Gap(40)
    } }
    when (pick) {
        "since" -> DayPicker(day ?: LifeLogic.today(), { pick = "" }, title = "Clean since", latest = LifeLogic.today()) { day = it }
        "due" -> DayPicker(day ?: LifeLogic.today(), { pick = "" }, title = "By when") { day = it }
        "wallet" -> ChoiceSheet("Savings wallet", listOf(Choice("", "None", "Progress is added by hand")) + all.filter { it.kind == LifeKind.WALLET }.map { Choice(it.id, it.title, icon = walletIcon(it), tint = walletColor(it)) }, ref.orEmpty(), { pick = "" }) { ref = it.ifEmpty { null } }
    }
    if (delete) ConfirmDelete("\"${item.title}\"", onDismiss = { delete = false }) { vm.run { life.delete(item.id) }; onDone() }
}

