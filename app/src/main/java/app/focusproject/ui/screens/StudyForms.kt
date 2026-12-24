package app.focusproject.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focusproject.ai.AiScheduler
import app.focusproject.data.*
import app.focusproject.kpi.KpiStats
import app.focusproject.life.LifeLogic
import app.focusproject.notes.AiNote
import app.focusproject.notes.Attachments
import app.focusproject.notes.NoteAiMode
import app.focusproject.notes.NoteWriter
import app.focusproject.study.AiSettings
import app.focusproject.ui.*
import app.focusproject.ui.calendar.DayPicker
import app.focusproject.ui.calendar.TimePick
import app.focusproject.ui.life.AreaDot
import app.focusproject.ui.life.Choice
import app.focusproject.ui.life.ChoiceSheet
import app.focusproject.ui.life.EditLine
import app.focusproject.ui.life.EditRow
import app.focusproject.ui.life.Editor
import app.focusproject.ui.life.LinkBox
import app.focusproject.ui.life.Naming
import app.focusproject.ui.life.OptionCards
import app.focusproject.ui.life.Part
import app.focusproject.ui.life.Tinted
import app.focusproject.ui.life.Writing
import app.focusproject.ui.life.inkOn
import app.focusproject.ui.life.readableOn
import app.focusproject.ui.life.rememberLinkImage
import app.focusproject.ui.life.rememberNames
import app.focusproject.ui.life.rememberPreview
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/*
 * Where projects, phases, habits, KPIs, mistakes, sources and scheduled tasks are made and changed. Each has a page of
 * its own, laid out for what it is, on the same Editor as the pages of Life: what was typed outlives the window, and
 * leaving with changes asks first. Short questions come up from the bottom instead (FormDialog), and lists to choose
 * from too (Pickers.kt). Nothing is typed in a pop-up.
 */

// ======================= Project =======================

/** A project: its name and what it is about are written on its cover, in its colour. */
@Composable
fun ProjectForm(existing: Project?, onDismiss: () -> Unit, onSave: (name: String, description: String, color: Long, phase: String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var desc by rememberSaveable { mutableStateOf(existing?.description ?: "") }
    var color by rememberSaveable { mutableLongStateOf(existing?.color ?: HabitPalette[7].second) }
    var phase by rememberSaveable { mutableStateOf("Phase 1") }
    val tint = color.asColor()
    Tinted(tint) {
        Editor(if (existing == null) "New project" else "Edit project", onDismiss, { onSave(name, desc, color, phase) }, canSave = name.isNotBlank(), state = listOf(name, desc, color, phase), tint = tint) {
            Cover(tint, Icons.Outlined.Landscape) {
                Naming(name, { name = it }, "Name", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold))
                Writing(desc, { desc = it }, "Description (optional)", minLines = 2)
            }
            Part("Colour")
            Box(Modifier.padding(horizontal = 20.dp)) { ColorPicker(color) { color = it } }
            if (existing == null) {
                Part("First phase", "A project is made of phases, one after another: a term, a part of a book, the weeks before an exam. This one starts at once.")
                Writing(phase, { phase = it }, "Phase 1", singleLine = true, icon = Icons.Outlined.Flag)
                EditLine()
                Text("The new project becomes the active one.", Modifier.padding(horizontal = 20.dp, vertical = 14.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else Text("Started ${LifeLogic.dayWords(existing.createdAt.toLocalDate().toEpochDay())}.", Modifier.padding(horizontal = 20.dp, vertical = 18.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Gap(40)
        }
    }
}

/** A block in [tint] to write on; what stands on it takes a colour that can be read there. */
@Composable
private fun Cover(tint: Color, icon: ImageVector, content: @Composable ColumnScope.() -> Unit) {
    val ink = inkOn(tint); val c = MaterialTheme.colorScheme
    MaterialTheme(c.copy(onSurface = ink, onSurfaceVariant = ink, primary = ink), MaterialTheme.shapes, MaterialTheme.typography) {
        CompositionLocalProvider(LocalContentColor provides ink) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(28.dp)).background(Brush.linearGradient(listOf(tint, lerp(tint, if (ink == Color.White) Color.Black else Color.White, 0.22f))))) {
                Icon(icon, null, Modifier.size(170.dp).align(Alignment.BottomEnd).offset(28.dp, 38.dp), tint = ink.copy(alpha = 0.13f))
                Column(Modifier.padding(vertical = 20.dp), content = content)
            }
        }
    }
}

// ======================= Phase =======================

/** A phase: where it stands on the project's way, its name, its goal, and what must be done before it opens. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PhaseForm(existing: Phase?, phases: List<Phase>, onDismiss: () -> Unit, onSave: (name: String, goal: String, copyFrom: String?, after: List<String>) -> Unit) {
    val previous = phases.lastOrNull(); val others = phases.filter { it.id != existing?.id && it.deletedAt == null }
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "Phase ${phases.size + 1}") }
    var goal by rememberSaveable { mutableStateOf(existing?.goal ?: "") }
    var copy by rememberSaveable { mutableStateOf(existing == null && previous != null) }
    var after by rememberNames { existing?.let { PhaseUnlocks.prereqs(it) }.orEmpty() }
    Editor(if (existing == null) "New phase" else "Edit phase", onDismiss, { onSave(name, goal, if (copy) previous?.id else null, after) }, canSave = name.isNotBlank(), state = listOf(name, goal, copy, after)) {
        PhasePath(phases.filter { it.deletedAt == null }, existing?.id, name)
        Naming(name, { name = it }, "Name", Modifier.padding(horizontal = 4.dp))
        Writing(goal, { goal = it }, "Goal of this phase (optional)", minLines = 3, icon = Icons.Outlined.Flag)
        EditLine()
        if (existing == null && previous != null) { EditRow(Icons.Outlined.ContentCopy, "Copy habits from ${previous.name}", onClick = { copy = !copy }) { Switch(copy, { copy = it }) }; EditLine() }
        if (others.isNotEmpty()) {
            Part("Opens after", "This phase stays locked until the phases you pick are done, then starts by itself.")
            FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                others.forEach { o ->
                    val on = o.id in after; val loop = existing != null && !on && PhaseUnlocks.wouldCycle(existing.id, after.toSet() + o.id, phases)
                    FilterChip(on, { after = if (on) after - o.id else after + o.id }, { Text(o.name + if (loop) " (would loop)" else "") }, enabled = !loop, leadingIcon = if (on) ({ Icon(Icons.Outlined.Lock, null, Modifier.size(16.dp)) }) else null)
                }
            }
        }
        Gap(40)
    }
}

/** The phases of a project as stations on a line, with the one being written among them. */
@Composable
private fun PhasePath(phases: List<Phase>, editing: String?, name: String) {
    val c = MaterialTheme.colorScheme; val all: List<Phase?> = if (editing == null) phases + null else phases
    val scroll = rememberScrollState(); val at = all.indexOfFirst { it?.id == editing }; val density = androidx.compose.ui.platform.LocalDensity.current
    LaunchedEffect(Unit) { with(density) { scroll.scrollTo(((at - 1) * 92.dp.roundToPx()).coerceAtLeast(0)) } }
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 12.dp, vertical = 14.dp)) {
        all.forEachIndexed { i, p ->
            val here = i == at; val done = p?.status == PhaseStatus.DONE; val on = p?.status == PhaseStatus.ACTIVE
            Column(Modifier.width(92.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(42.dp), contentAlignment = Alignment.Center) {
                    Row(Modifier.fillMaxWidth()) { listOf(i > 0, i < all.lastIndex).forEach { line -> Box(Modifier.weight(1f).height(3.dp).background(if (line) c.outlineVariant else Color.Transparent)) } }
                    Box(Modifier.size(if (here) 42.dp else 30.dp).background(if (here) c.primary else if (done || on) c.primaryContainer else c.surfaceContainerHighest, CircleShape), contentAlignment = Alignment.Center) {
                        when {
                            here -> Icon(Icons.Outlined.Edit, "This phase", Modifier.size(20.dp), tint = c.onPrimary)
                            done -> Icon(Icons.Outlined.Check, "Done", Modifier.size(18.dp), tint = c.onPrimaryContainer)
                            else -> Text("${i + 1}", style = MaterialTheme.typography.labelLarge, color = if (on) c.onPrimaryContainer else c.onSurfaceVariant)
                        }
                    }
                }
                Text(if (here) name.ifBlank { "This phase" } else p?.name.orEmpty(), Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp), style = MaterialTheme.typography.labelMedium, fontWeight = if (here) FontWeight.Bold else null,
                    color = if (here) c.onSurface else c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }
}

// ======================= Habit =======================

/** A habit: its icon and name as they will stand everywhere, and under them the colours and icons to choose from. */
@Composable
fun HabitForm(existing: Habit?, onDismiss: () -> Unit, onSave: (name: String, color: Long, icon: String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var color by rememberSaveable { mutableLongStateOf(existing?.color ?: HabitPalette.random().second) }
    var icon by rememberSaveable { mutableStateOf(existing?.icon ?: "book") }
    val tint = color.asColor(); val ms = (LocalMotion.current * 420).toInt()
    Tinted(tint) {
        Editor(if (existing == null) "New habit" else "Edit habit", onDismiss, { onSave(name, color, icon) }, canSave = name.isNotBlank(), state = listOf(name, color, icon), tint = tint) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).background(tint.copy(alpha = 0.14f), RoundedCornerShape(28.dp)).padding(start = 18.dp, top = 18.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(68.dp).background(tint, CircleShape), contentAlignment = Alignment.Center) {
                    AnimatedContent(icon, transitionSpec = { if (ms == 0) androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None else (fadeIn(tween(ms)) + scaleIn(tween(ms), 0.4f)) togetherWith fadeOut(tween(ms / 2)) }, label = "icon") {
                        Icon(habitIcon(it), null, Modifier.size(38.dp), tint = inkOn(tint))
                    }
                }
                Naming(name, { name = it }, "Name, for example Mathematics", Modifier.weight(1f))
            }
            Part("Colour", "Also used on Google Calendar")
            Box(Modifier.padding(horizontal = 20.dp)) { ColorPicker(color) { color = it } }
            Part("Icon")
            Box(Modifier.padding(horizontal = 14.dp)) { IconPicker(icon, tint.readableOn(MaterialTheme.colorScheme.surface, 3f)) { icon = it } }
            Gap(40)
        }
    }
}

// ======================= A series of tasks =======================

/** Adds "Chapter 1" to "Chapter N" at once, each opening after the one before, and shows them as they will be. */
@Composable
fun SeriesForm(habit: Habit, lastTask: TaskItem?, onDismiss: () -> Unit, onSave: (pattern: String, from: Int, to: Int, chain: Boolean, criteria: String, minutes: Int?, estimate: Int?, after: String?) -> Unit) {
    var pattern by rememberSaveable { mutableStateOf("Chapter {n}") }
    var from by rememberSaveable { mutableStateOf<Int?>(1) }; var to by rememberSaveable { mutableStateOf<Int?>(10) }
    var chain by rememberSaveable { mutableStateOf(true) }; var criteria by rememberSaveable { mutableStateOf(DependencyCriteria.COMPLETED) }
    var minutes by rememberSaveable { mutableStateOf<Int?>(60) }; var est by rememberSaveable { mutableStateOf<Int?>(null) }
    var afterLast by rememberSaveable { mutableStateOf(lastTask != null && lastTask.status != TaskStatus.DONE) }
    val f = from ?: 0; val t = to ?: 0; val count = if (from != null && to != null && t >= f) t - f + 1 else 0; val tint = habit.color.asColor()
    fun named(n: Int) = if ("{n}" in pattern) pattern.replace("{n}", "$n").trim() else "${pattern.trim()} $n"
    val ways = listOf(DependencyCriteria.COMPLETED to "Completed", DependencyCriteria.STARTED to "Started", DependencyCriteria.TIME_SPENT to "Time spent")
    Tinted(tint) {
        Editor("New series", onDismiss, { onSave(pattern, f, t, chain, criteria, minutes, est, if (chain && afterLast) lastTask?.id else null) }, confirm = "Add $count", tint = tint,
            canSave = pattern.isNotBlank() && count in 1..500 && (!chain || criteria != DependencyCriteria.TIME_SPENT || (minutes ?: 0) > 0), state = listOf(pattern, from, to, chain, criteria, minutes, est, afterLast)) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { AreaDot(habitIcon(habit.icon), tint, 34); HGap(12); Text("in ${habit.name}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Naming(pattern, { pattern = it }, "Name, {n} is the number", Modifier.padding(horizontal = 4.dp))
            Text("{n} stands for the number.", Modifier.padding(horizontal = 20.dp).padding(bottom = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.padding(horizontal = 20.dp)) { NumberField("From", from, { from = it }, Modifier.weight(1f)); HGap(12); NumberField("To", to, { to = it }, Modifier.weight(1f)) }
            if (count > 0 && pattern.isNotBlank()) SeriesLook(count, chain, chain && afterLast && lastTask != null, tint) { named(f + it) }
            else Text(if (count > 500) "At most 500 at once." else "The last number must be at least the first.", Modifier.padding(horizontal = 20.dp, vertical = 10.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            EditRow(Icons.Outlined.Lock, "Unlock one after another", onClick = { chain = !chain }) { Switch(chain, { chain = it }) }
            AnimatedVisibility(chain) { Column {
                Text("Only the next one shows; the rest wait under Up next. One opens when the one before it is:", Modifier.padding(start = 60.dp, end = 20.dp, bottom = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(Modifier.padding(start = 60.dp, end = 20.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { ways.forEach { (k, l) -> FilterChip(criteria == k, { criteria = k }, { Text(l) }) } }
                if (criteria == DependencyCriteria.TIME_SPENT) NumberField("Minutes of focus", minutes, { minutes = it }, Modifier.fillMaxWidth().padding(start = 60.dp, end = 20.dp))
                if (lastTask != null) EditRow(null, "The first one waits for ${lastTask.title}", onClick = { afterLast = !afterLast }) { Checkbox(afterLast, { afterLast = it }) }
            } }
            EditLine()
            EditRow(Icons.Outlined.Timer, "Estimate for each, in minutes") { NumberField("Minutes", est, { est = it }, Modifier.width(120.dp)) }
            Gap(40)
        }
    }
}

/** The first tasks of a series and its last one, each with its lock. */
@Composable
private fun SeriesLook(count: Int, chain: Boolean, waits: Boolean, tint: Color, name: (Int) -> String) = Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(20.dp)).padding(vertical = 8.dp)) {
    val shown = if (count <= 4) (0 until count).toList() else listOf(0, 1, 2, -1, count - 1)
    shown.forEach { i ->
        val open = i == 0 && !waits || !chain
        Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            if (i < 0) { Box(Modifier.width(34.dp)) { Icon(Icons.Outlined.MoreVert, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }; Text("${count - 4} more", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else {
                Box(Modifier.width(34.dp)) { Icon(if (open) Icons.Outlined.RadioButtonUnchecked else Icons.Outlined.Lock, if (open) "Open" else "Locked", Modifier.size(18.dp), tint = if (open) tint.readableOn(MaterialTheme.colorScheme.surfaceContainerLow) else MaterialTheme.colorScheme.onSurfaceVariant) }
                Text(name(i), maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (open) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ======================= KPI =======================

/** Something to record each day, with a picture of what a good day of it is. */
@Composable
fun KpiForm(existing: Kpi?, habits: List<Habit>, presetHabit: String? = null, onDismiss: () -> Unit,
            onSave: (name: String, kind: String, negative: Boolean, unit: String, target: Double?, habitId: String?) -> Unit) {
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }; var kind by rememberSaveable { mutableStateOf(existing?.kind ?: KpiKind.YES_NO) }
    var negative by rememberSaveable { mutableStateOf(existing?.negative ?: false) }; var unit by rememberSaveable { mutableStateOf(existing?.unit ?: "") }
    var targetText by rememberSaveable { mutableStateOf(existing?.target?.let { KpiStats.format(it) } ?: "") }; var habitId by rememberSaveable { mutableStateOf(existing?.habitId ?: presetHabit) }
    var pick by rememberSaveable { mutableStateOf(false) }
    val target = targetText.replace(',', '.').toDoubleOrNull(); val targetOk = targetText.isBlank() || (target != null && target >= 0); val number = kind == KpiKind.NUMBER
    val habit = habits.firstOrNull { it.id == habitId }
    Editor(if (existing == null) "New KPI" else "Edit KPI", onDismiss, { onSave(name, kind, negative, if (number) unit else "", if (number) target else null, habitId) }, canSave = name.isNotBlank() && (!number || targetOk), state = listOf(name, kind, negative, unit, targetText, habitId)) {
        Naming(name, { name = it }, "Pages read, Phone in bed, Woke up by 7", Modifier.padding(horizontal = 4.dp))
        Part("What is recorded", if (existing != null) "Fixed, because days are recorded already." else "")
        val kinds = listOf(Choice(KpiKind.YES_NO, "Yes or no", "Did it happen today?", Icons.Outlined.TaskAlt), Choice(KpiKind.NUMBER, "A number", "Pages, hours, glasses", Icons.Outlined.Pin))
        OptionCards(if (existing == null) kinds else kinds.filter { it.id == kind }, kind) { kind = it }
        Part("Which way is good")
        OptionCards(listOf(Choice("do", if (number) "More is better" else "Something to do", if (number) "With a target to reach" else "Yes is good", Icons.Outlined.TrendingUp), Choice("avoid", if (number) "Less is better" else "Something to avoid", if (number) "With a limit to keep" else "Yes is a slip", Icons.Outlined.Block)), if (negative) "avoid" else "do") { negative = it == "avoid" }
        AnimatedVisibility(number) { Column(Modifier.padding(top = 6.dp)) {
            Writing(unit, { unit = it }, "Unit (optional): pages, hours, glasses", singleLine = true, icon = Icons.Outlined.Straighten); EditLine()
            Writing(targetText, { targetText = it }, if (negative) "Daily limit (optional)" else "Daily target (optional)", singleLine = true, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal), icon = Icons.Outlined.Flag); EditLine()
            if (!targetOk) Text("Write a number, 0 or more.", Modifier.padding(horizontal = 20.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        } }
        GoodAndSlip(number, negative, target, unit.trim())
        EditLine()
        EditRow(habit?.let { habitIcon(it.icon) } ?: Icons.AutoMirrored.Outlined.MenuBook, "Habit", value = habit?.name ?: "Whole project", tint = habit?.color?.asColor()?.readableOn(MaterialTheme.colorScheme.surface, 3f) ?: MaterialTheme.colorScheme.onSurfaceVariant, onClick = { pick = true })
        Gap(40)
    }
    if (pick) ChoiceSheet("Which habit is it part of?", listOf(Choice("", "Whole project", "Not part of a habit", Icons.Outlined.Folder)) + habits.map { Choice(it.id, it.name, icon = habitIcon(it.icon), tint = it.color.asColor()) }, habitId.orEmpty(), { pick = false }) { habitId = it.ifEmpty { null } }
}

/** What makes a day of this KPI good, and what a slip, side by side. */
@Composable
private fun GoodAndSlip(number: Boolean, negative: Boolean, target: Double?, unit: String) {
    val n = target?.let { KpiStats.format(it) }.orEmpty() + if (unit.isNotBlank()) " $unit" else ""
    val (good, slip) = when {
        !number -> if (negative) "No" to "Yes" else "Yes" to "No"
        target != null -> if (negative) "$n or less" to "More than $n" else "$n or more" to "Less than $n"
        negative -> "0" to "Anything more"
        else -> { Text("Without a target it is only measured: totals and averages, no good or bad days.", Modifier.padding(horizontal = 20.dp, vertical = 14.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    }
    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp).height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Triple("A good day", good, Icons.Outlined.CheckCircle to MaterialTheme.colorScheme.primary), Triple("A slip", slip, Icons.Outlined.Cancel to MaterialTheme.colorScheme.error)).forEach { (what, how, look) ->
            Row(Modifier.weight(1f).fillMaxHeight().background(look.second.copy(alpha = 0.1f), RoundedCornerShape(18.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(look.first, null, tint = look.second); HGap(10)
                Column { Text(how, style = MaterialTheme.typography.titleSmall); Text(what, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

// ======================= Mistake =======================

/** A mistake and what comes of it: what went wrong, with its photos, and under it what will be done differently. */
@Composable
fun MistakeForm(vm: AppViewModel, existing: Mistake?, projectId: String, presetHabit: String? = null, presetTask: String? = null, onDone: (String?) -> Unit) {
    val habitById by vm.habitById.collectAsStateWithLifecycle(); val taskById by vm.taskById.collectAsStateWithLifecycle()
    val context = LocalContext.current; val scope = rememberCoroutineScope(); val split = remember { Attachments.splitPictures(existing?.details ?: "") }
    var title by rememberSaveable { mutableStateOf(existing?.title ?: "") }; var details by rememberSaveable { mutableStateOf(split.first) }; var lesson by rememberSaveable { mutableStateOf(existing?.lesson ?: "") }
    var pictures by rememberNames { split.second }
    var taskId by rememberSaveable { mutableStateOf(existing?.taskId ?: presetTask) }; var habitId by rememberSaveable { mutableStateOf(existing?.habitId ?: presetHabit) }
    var pick by rememberSaveable { mutableStateOf("") }; var adding by remember { mutableIntStateOf(0) }
    fun addPicture(uri: android.net.Uri) { scope.launch {
        adding++
        try { val p = Attachments.importImage(context, uri); pictures = pictures + p } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { vm.toast(e.message ?: "The picture could not be added") } finally { adding-- }
    } }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris -> uris.forEach { addPicture(it) } }
    var cameraUri by rememberSaveable { mutableStateOf<android.net.Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) cameraUri?.let { addPicture(it) } }
    val under = habitId ?: taskId?.let { taskById[it]?.habitId } // the tasks may have been read only after this opened
    fun save() {
        val m = (existing ?: Mistake(projectId = projectId, title = title)).copy(title = title, details = Attachments.joinPictures(details, pictures), lesson = lesson, habitId = under, taskId = taskId)
        onDone(m.id); vm.run { vm.repo.saveMistake(m) }
    }
    val red = MaterialTheme.colorScheme.error; val green = Color(0xFF2E9E5B); val habit = under?.let { habitById[it] }
    Editor(if (existing == null) "Log a mistake" else "Edit mistake", { onDone(null) }, { save() }, canSave = title.isNotBlank() && adding == 0, confirm = if (existing == null) "Log it" else "Save", state = listOf(title, details, lesson, pictures, taskId, habitId)) {
        Naming(title, { title = it }, "The mistake, in a few words", Modifier.padding(horizontal = 4.dp))
        Side("What happened", Icons.Outlined.ReportProblem, red) {
            Writing(details, { details = it }, "Forgot the sign when moving terms, because...", minLines = 3)
            if (pictures.isNotEmpty() || adding > 0) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pictures.forEach { src -> PictureThumb(src) { pictures = pictures - src } }
                repeat(adding) { Box(Modifier.size(96.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) } }
            }
            Row(Modifier.padding(start = 8.dp)) {
                TextButton(onClick = {
                    runCatching {
                        val f = Attachments.forCamera(context)
                        val u = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".exports", f)
                        cameraUri = u; camera.launch(u)
                    }.onFailure { vm.toast("No camera app here") }
                }) { Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(18.dp)); HGap(6); Text("Take photo") }
                TextButton(onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Icon(Icons.Outlined.Image, null, Modifier.size(18.dp)); HGap(6); Text("Add picture") }
            }
        }
        Icon(Icons.Outlined.ArrowDownward, null, Modifier.align(Alignment.CenterHorizontally).padding(vertical = 2.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Side("What I will do differently", Icons.Outlined.Lightbulb, green) { Writing(lesson, { lesson = it }, "Write every step on its own line, and check the signs at the end", minLines = 3) }
        Part("Where it happened")
        EditRow(habit?.let { habitIcon(it.icon) } ?: Icons.AutoMirrored.Outlined.MenuBook, habit?.name ?: "Habit", value = if (habit == null) "Choose" else "", tint = habit?.color?.asColor()?.readableOn(MaterialTheme.colorScheme.surface, 3f) ?: MaterialTheme.colorScheme.onSurfaceVariant, onClick = { pick = "habit" }) {
            if (under != null) IconButton(onClick = { habitId = null; taskId = null }) { Icon(Icons.Outlined.Close, "Remove habit") }
        }
        EditLine()
        EditRow(Icons.Outlined.TaskAlt, taskId?.let { taskById[it]?.title } ?: "Task", value = if (taskId == null) "Choose" else "", onClick = { pick = "task" }) { if (taskId != null) IconButton(onClick = { taskId = null }) { Icon(Icons.Outlined.Close, "Remove task") } }
        Gap(40)
    }
    when (pick) {
        "habit" -> HabitPicker(vm, "Which habit?", onDismiss = { pick = "" }) { h -> pick = ""; if (under != h.id) taskId = taskId?.takeIf { taskById[it]?.habitId == h.id }; habitId = h.id }
        "task" -> TaskPicker(vm, "Which task?", onDismiss = { pick = "" }) { t -> pick = ""; taskId = t.id; habitId = t.habitId }
    }
}

/** One side of something, on softly coloured ground. */
@Composable
private fun Side(title: String, icon: ImageVector, tint: Color, content: @Composable ColumnScope.() -> Unit) {
    val ground = tint.copy(alpha = 0.09f).compositeOver(MaterialTheme.colorScheme.surface)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).background(ground, RoundedCornerShape(24.dp)).padding(vertical = 12.dp)) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) { Icon(icon, null, Modifier.size(20.dp), tint = remember(tint, ground) { tint.readableOn(ground, 3f) }); HGap(10); Text(title, style = MaterialTheme.typography.titleSmall) }
        content()
    }
}

/** A picture in the mistake form, with a button to take it out. */
@Composable
private fun PictureThumb(src: String, onRemove: () -> Unit) {
    val context = LocalContext.current; var ask by remember { mutableStateOf(false) }
    val bmp by produceState<android.graphics.Bitmap?>(null, src) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Attachments.load(context, src, 300) } }
    Box(Modifier.size(96.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        bmp?.let { Image(it.asImageBitmap(), "Picture", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (ask) ConfirmDelete("this picture", "It is taken off the mistake when you save.", restorable = null, onDismiss = { ask = false }) { onRemove() }
        IconButton(onClick = { ask = true }, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(28.dp).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), CircleShape)) { Icon(Icons.Outlined.Close, "Remove picture", Modifier.size(16.dp)) }
    }
}

// ======================= Source =======================

/** A source. Its link or its file stands first, because its name and its kind can be read from that; then what it is for. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourceForm(vm: AppViewModel, existing: Source?, projectId: String, presetHabit: String? = null, presetTask: String? = null, presetMistake: String? = null, presetNote: String? = null, onDone: () -> Unit) {
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    val sources by vm.sources.collectAsStateWithLifecycle(); val habitById by vm.habitById.collectAsStateWithLifecycle(); val taskById by vm.taskById.collectAsStateWithLifecycle()
    val allMistakes by vm.mistakes.collectAsStateWithLifecycle(); val mistakeById = remember(allMistakes) { allMistakes.filter { it.deletedAt == null }.associateBy { it.id } }
    val allNotes by remember { vm.repo.dao.observeAllNotes() }.collectAsState(emptyList()); val noteById = remember(allNotes) { allNotes.filter { it.deletedAt == null }.associateBy { it.id } }
    val id = rememberSaveable { existing?.id ?: newId() }
    var title by rememberSaveable { mutableStateOf(existing?.title ?: "") }; var url by rememberSaveable { mutableStateOf(existing?.url ?: "") }
    var kind by rememberSaveable { mutableStateOf(existing?.kind ?: SourceKind.ARTICLE) }; var kindTouched by rememberSaveable { mutableStateOf(existing != null) }
    var author by rememberSaveable { mutableStateOf(existing?.author ?: "") }; var description by rememberSaveable { mutableStateOf(existing?.description ?: "") }
    var starred by rememberSaveable { mutableStateOf(existing?.starred ?: false) }; var toLearn by rememberSaveable { mutableStateOf(existing?.toLearn ?: false) }
    var file by rememberSaveable { mutableStateOf(existing?.file ?: "") }; var mime by rememberSaveable { mutableStateOf(existing?.mime ?: "") }; var fileName by rememberSaveable { mutableStateOf("") }
    // Copies made while this is open: the ones that do not end up in the source are taken away again.
    var copies by rememberNames { emptyList() }; var copying by remember { mutableStateOf(false) }
    var habits by rememberNames { listOfNotNull(presetHabit) }; var tasks by rememberNames { listOfNotNull(presetTask) }; var notes by rememberNames { listOfNotNull(presetNote) }; var mistakes by rememberNames { listOfNotNull(presetMistake) }
    // What it was linked to before: only what is linked or let go here changes, and the links to deleted things stay for when those are put back.
    var had by rememberNames { emptyList() }; var read by rememberSaveable { mutableStateOf(existing == null) }
    LaunchedEffect(Unit) { if (!read) {
        val l = vm.repo.dao.linksOfSource(id); fun of(type: String) = l.filter { it.targetType == type }.map { it.targetId }
        habits = (of(SourceTarget.HABIT) + habits).distinct(); tasks = (of(SourceTarget.TASK) + tasks).distinct(); notes = (of(SourceTarget.NOTE) + notes).distinct(); mistakes = (of(SourceTarget.MISTAKE) + mistakes).distinct()
        had = l.map { it.targetId }; read = true
    } }
    var pick by rememberSaveable { mutableStateOf("") }; var delete by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) scope.launch {
        copying = true
        try {
            val c = SourceFiles.copyIn(context, uri, id); copies = copies + c.file; file = c.file; mime = c.mime; fileName = c.name
            if (title.isBlank()) title = c.name.substringBeforeLast('.')
            if (!kindTouched) kind = if (HtmlViewerActivity.isHtml(c.name, c.mime)) SourceKind.PAGE else if (c.mime == "application/pdf") SourceKind.PDF else if (c.mime.startsWith("video")) SourceKind.VIDEO else SourceKind.BOOK
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { vm.toast("Could not copy the file: ${e.message}") } finally { copying = false }
    } }
    // Only a finished address is looked up, not every letter of one.
    var asked by rememberSaveable { mutableStateOf(existing?.url ?: "") }; LaunchedEffect(url) { kotlinx.coroutines.delay(700); asked = url.trim() }
    val page = rememberPreview(vm, asked); val image = rememberLinkImage(vm, page); LaunchedEffect(page) { if (title.isBlank()) page?.title?.let { title = it } }
    val twin = remember(sources, asked) { asked.takeIf { it.isNotBlank() }?.let { a -> sources.firstOrNull { it.id != id && it.projectId == projectId && it.url.trim().trimEnd('/').equals(a.trimEnd('/'), true) } } }
    fun leave() { if (copies.isNotEmpty()) vm.run { SourceFiles.forget(vm.app, copies) }; onDone() }
    fun save() {
        val s = (existing ?: Source(id = id, projectId = projectId, title = title)).copy(title = title, url = url, kind = kind, author = author, description = description, starred = starred, file = file, mime = mime, toLearn = toLearn)
        val before = had.toSet(); val chosen = mapOf(SourceTarget.HABIT to habits, SourceTarget.TASK to tasks, SourceTarget.MISTAKE to mistakes, SourceTarget.NOTE to notes); val unused = copies - file
        onDone()
        vm.run {
            val now = vm.repo.dao.linksOfSource(s.id)
            fun of(type: String) = chosen.getValue(type).toSet().let { c -> now.filter { it.targetType == type }.map { it.targetId }.filter { it in c || it !in before }.toSet() + (c - before) }
            vm.repo.saveSource(s, of(SourceTarget.HABIT), of(SourceTarget.TASK), mistakeIds = of(SourceTarget.MISTAKE), noteIds = of(SourceTarget.NOTE))
            if (existing != null && existing.file.isNotBlank() && existing.file != file) vm.app.trashBox.sourceFile(existing)
            if (unused.isNotEmpty()) SourceFiles.forget(vm.app, unused)
        }
    }
    if (!read) return // the moment it takes to read them
    Editor(if (existing == null) "New source" else "Source", { leave() }, { save() }, canSave = title.isNotBlank() && (url.isNotBlank() || file.isNotBlank()) && !copying,
        state = listOf(title, url, kind, author, description, starred, toLearn, file, habits.toSet(), tasks.toSet(), notes.toSet(), mistakes.toSet()),
        actions = { if (existing != null) IconButton(onClick = { delete = true }) { Icon(Icons.Outlined.DeleteOutline, "Delete source") } }) {
        if (image != null) Image(image.asImageBitmap(), null, Modifier.fillMaxWidth().padding(16.dp, 4.dp).heightIn(max = 170.dp).clip(RoundedCornerShape(20.dp)), contentScale = ContentScale.Crop)
        LinkBox(vm, url, { url = it; if (!kindTouched && file.isBlank()) kind = SourceKind.guess(it) }, "Link (YouTube, article, PDF...)")
        twin?.let { Text("You have this link already: ${it.title}", Modifier.padding(start = 60.dp, end = 20.dp, bottom = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        EditLine()
        if (file.isBlank() && !copying) EditRow(Icons.Outlined.UploadFile, "Upload a file", onClick = { picker.launch(arrayOf("*/*")) })
        else Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(20.dp)).padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (copying) CircularProgressIndicator(Modifier.padding(6.dp).size(26.dp), strokeWidth = 2.dp) else AreaDot(sourceIcon(kind), MaterialTheme.colorScheme.primary, 38)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(if (copying) "Copying the file" else fileName.ifBlank { "Attached file" }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (copying) "It is kept in the app, so it stays when the original goes" else android.text.format.Formatter.formatShortFileSize(context, remember(file) { java.io.File(SourceFiles.dir(context), file).length() }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!copying) TextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Replace") }
        }
        EditLine()
        Naming(title, { title = it }, "Title", Modifier.padding(horizontal = 4.dp))
        SourceKind.all.chunked(3).forEach { row -> Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { k ->
            val on = kind == k; val c = MaterialTheme.colorScheme
            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(if (on) c.primary else c.surfaceContainerLow).selectable(on, role = Role.RadioButton) { kind = k; kindTouched = true }.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(sourceIcon(k), null, Modifier.size(22.dp), tint = if (on) c.onPrimary else c.onSurfaceVariant); Gap(4); Text(SourceKind.label(k), style = MaterialTheme.typography.labelMedium, maxLines = 1, color = if (on) c.onPrimary else c.onSurface)
            }
        } } }
        Gap()
        Writing(author, { author = it }, "Author or channel (optional)", singleLine = true, icon = Icons.Outlined.Person); EditLine()
        Writing(description, { description = it }, "What it is for: chapters to read, timestamps, why it matters", minLines = 2, icon = Icons.AutoMirrored.Outlined.Notes); EditLine()
        EditRow(if (starred) Icons.Outlined.Star else Icons.Outlined.StarOutline, "Key source", tint = MaterialTheme.colorScheme.tertiary, onClick = { starred = !starred }) { Switch(starred, { starred = it }) }; EditLine()
        EditRow(Icons.Outlined.School, "To learn", tint = MaterialTheme.colorScheme.tertiary, onClick = { toLearn = !toLearn }) { Switch(toLearn, { toLearn = it }) }
        Part("Linked to", "It is shown on their pages.")
        FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            habits.forEach { h -> LinkedChip(habitById[h]?.name ?: "Habit", Icons.AutoMirrored.Outlined.MenuBook) { habits = habits - h } }
            tasks.forEach { t -> LinkedChip(taskById[t]?.title ?: "Task", Icons.Outlined.TaskAlt) { tasks = tasks - t } }
            mistakes.forEach { m -> mistakeById[m]?.let { x -> LinkedChip(x.title, Icons.Outlined.ReportProblem) { mistakes = mistakes - m } } }
            notes.forEach { n -> noteById[n]?.let { x -> LinkedChip(x.title.ifBlank { "Untitled" }, Icons.Outlined.Description) { notes = notes - n } } }
        }
        FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("habit" to "Habit", "task" to "Task", "note" to "Note", "mistake" to "Mistake").forEach { (k, l) -> AssistChip(onClick = { pick = k }, label = { Text(l) }, leadingIcon = { Icon(Icons.Outlined.Add, "Link to a", Modifier.size(18.dp)) }) }
        }
        Gap(40)
    }
    when (pick) {
        "habit" -> HabitPicker(vm, "Link to a habit", onDismiss = { pick = "" }) { h -> pick = ""; habits = (habits + h.id).distinct() }
        "task" -> TaskPicker(vm, "Link to a task", onDismiss = { pick = "" }) { t -> pick = ""; tasks = (tasks + t.id).distinct() }
        "mistake" -> MistakePicker(vm, "Link to a mistake", onDismiss = { pick = "" }) { m -> pick = ""; mistakes = (mistakes + m.id).distinct() }
        "note" -> NotePicker(noteById.values.filter { it.projectId == projectId }, "Link to a note", onDismiss = { pick = "" }) { n -> pick = ""; notes = (notes + n.id).distinct() }
    }
    if (delete && existing != null) ConfirmDelete(existing.title, null, onDismiss = { delete = false }) { delete = false; leave(); vm.run { vm.repo.deleteSource(existing.id) } }
}

@Composable
private fun LinkedChip(name: String, icon: ImageVector, onRemove: () -> Unit) = InputChip(true, onRemove, label = { Text(name, Modifier.widthIn(max = 220.dp), maxLines = 1, overflow = TextOverflow.Ellipsis) }, leadingIcon = { Icon(icon, null, Modifier.size(16.dp)) }, trailingIcon = { Icon(Icons.Outlined.Close, "Unlink", Modifier.size(16.dp)) })

// ======================= Scheduled AI task =======================

/** Something the AI does by itself: the hour stands large at the top with when it runs next, and under it what is to be done. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScheduleForm(existing: AiSchedule?, onDismiss: () -> Unit, onSave: (AiSchedule) -> Unit) {
    val advice = existing?.kind == AiScheduler.ADVICE
    var title by rememberSaveable { mutableStateOf(existing?.title ?: "") }; var prompt by rememberSaveable { mutableStateOf(existing?.prompt ?: "") }
    var repeat by rememberSaveable { mutableStateOf(existing?.repeat ?: AiRepeat.DAILY) }; var days by rememberSaveable { mutableIntStateOf(existing?.days ?: 0) }
    var day by rememberSaveable { mutableLongStateOf(existing?.onceDay ?: LocalDate.now().toEpochDay()) }; var minute by rememberSaveable { mutableIntStateOf(existing?.minuteOfDay ?: (20 * 60)) }
    var pick by rememberSaveable { mutableStateOf("") }; val tint = MaterialTheme.colorScheme.primary
    val base = existing ?: AiSchedule(title = "", prompt = "")
    val new = base.copy(title = title.trim().ifBlank { base.title }, prompt = prompt.trim().ifBlank { base.prompt }, repeat = if (advice) AiRepeat.DAILY else repeat, days = days, onceDay = if (repeat == AiRepeat.ONCE) day else null, minuteOfDay = minute, enabled = true)
    val next = remember(new.repeat, days, day, minute) { AiScheduler.nextRun(new, ZonedDateTime.now()) }
    val time = LocalTime.of(minute / 60, minute % 60)
    Editor(existing?.title ?: "New scheduled task", onDismiss, { onSave(new) }, canSave = next != null && (advice || (title.isNotBlank() && prompt.isNotBlank())), state = listOf(title, prompt, repeat, days, day, minute)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(28.dp)).background(tint.copy(alpha = 0.12f)).clickable(onClickLabel = "Change the time") { pick = "time" }.padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(time.format(java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT)), style = MaterialTheme.typography.displayLarge)
            Text(if (next == null) (if (repeat == AiRepeat.WEEKLY && days == 0) "Pick the days" else "That time is over") else "Next: ${LifeLogic.dayWords(next.toLocalDate().toEpochDay())}", style = MaterialTheme.typography.titleSmall, color = if (next == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!advice) {
            FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(AiRepeat.DAILY to "Every day", AiRepeat.WEEKDAYS to "Weekdays", AiRepeat.WEEKLY to "Some days", AiRepeat.ONCE to "Once").forEach { (k, l) -> FilterChip(repeat == k, { repeat = k }, label = { Text(l) }) }
            }
            AnimatedVisibility(repeat == AiRepeat.WEEKLY) { WeekDaysOf(days) { days = it } }
            AnimatedVisibility(repeat == AiRepeat.ONCE) { EditRow(Icons.Outlined.Event, "On", value = LifeLogic.dayLabel(day), onClick = { pick = "day" }) }
            Naming(title, { title = it }, "Name", Modifier.padding(horizontal = 4.dp))
            Writing(prompt, { prompt = it }, "What should the AI do then?", minLines = 5, icon = Icons.Outlined.AutoAwesome)
            if (prompt.isBlank()) {
                Part("Or begin with one of these")
                IDEAS.forEach { (name, what) -> EditRow(Icons.Outlined.Lightbulb, name, onClick = { if (title.isBlank()) title = name; prompt = what }); EditLine() }
            }
        } else Text("Each day at this hour the assistant looks at yesterday, the week and today's plan, and says what to begin with.", Modifier.padding(horizontal = 20.dp, vertical = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Gap(40)
    }
    when (pick) {
        "time" -> TimePick(time, { pick = "" }, "At what time?") { minute = it.hour * 60 + it.minute }
        "day" -> DayPicker(day, { pick = "" }, title = "On which day?") { day = it }
    }
}

/** [days]: a bit for each day, Monday the lowest. */
@Composable
private fun WeekDaysOf(days: Int, onChange: (Int) -> Unit) {
    fun bit(d: DayOfWeek) = 1 shl (d.value - 1)
    app.focusproject.ui.life.WeekDays({ (days and bit(it)) != 0 }) { onChange(days xor bit(it)) }
}

private val IDEAS = listOf(
    "Evening check" to "Check today's KPIs, tell me which are missing, and plan tomorrow morning.",
    "Morning plan" to "Tell me what is planned for today and what to begin with, in three lines.",
    "Week in review" to "Look at the last 7 days: what went well, what slipped, and one thing to change next week.",
    "Mistakes to learn from" to "Pick one mistake from my list that I have not learned yet and ask me a question about it.",
)

// ======================= Notes and cards written by the AI =======================

/**
 * Asks the AI writer to write or rework the note, then shows what came back to be read in full. Nothing changes until it
 * is put in place of the note, or below it.
 */
@Composable
fun AiNotePage(title: String, body: String, topic: String?, onSetup: () -> Unit, onDismiss: () -> Unit,
               /** The new title (blank keeps the old one), the text, and whether it replaces the note. */
               onApply: (title: String, markdown: String, replace: Boolean) -> Unit) {
    val context = LocalContext.current; val settings = remember { AiSettings(context) }; val scope = rememberCoroutineScope(); val hasKey = settings.key.isNotBlank()
    var mode by rememberSaveable { mutableStateOf(if (body.isBlank()) NoteAiMode.WRITE else NoteAiMode.TIDY) }
    var instructions by rememberSaveable { mutableStateOf(if (body.isBlank()) title else "") }
    var running by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<String?>(null) }; var resultTitle by rememberSaveable { mutableStateOf("") }; var result by rememberSaveable { mutableStateOf<String?>(null) }
    fun go() { running = true; error = null; scope.launch {
        runCatching { NoteWriter(settings).write(mode, instructions, title, body, topic) }.unlessCancelled().onSuccess { r: AiNote -> resultTitle = r.title; result = r.markdown }.onFailure { error = it.message ?: "The AI writer did not work" }
        running = false
    } }
    val r = result
    Editor(if (r == null) "Write with AI" else resultTitle.ifBlank { title.ifBlank { "Your note" } }, onDismiss, {}, confirm = null, state = listOf(instructions, r), bottom = {
        if (hasKey) Surface(color = MaterialTheme.colorScheme.surfaceContainer) { Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (r == null) Button(onClick = { go() }, Modifier.fillMaxWidth().height(50.dp), enabled = !running) { Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(18.dp)); HGap(); Text(if (running) "Writing" else "Write") }
            else {
                TextButton(onClick = { result = null }) { Text("Try again") }; Spacer(Modifier.weight(1f))
                if (body.isNotBlank()) FilledTonalButton(onClick = { onApply(resultTitle, r, false) }) { Text("Add below") }
                Button(onClick = { onApply(resultTitle, r, true) }) { Text(if (body.isBlank()) "Use it" else "Replace note") }
            }
        } }
    }) {
        when {
            !hasKey -> { EmptyState(Icons.Outlined.Key, "No AI yet", "Add an API key in AI writer settings first. The same service writes your cards and notes."); Button(onClick = onSetup, Modifier.align(Alignment.CenterHorizontally)) { Text("AI writer settings") } }
            r != null -> Box(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { MarkdownView(r, textStyle = MaterialTheme.typography.bodyLarge) }
            else -> {
                OptionCards(NoteAiMode.entries.filter { body.isNotBlank() || !it.needsNote }.map { Choice(it.name, it.label, icon = modeIcon(it)) }, mode.name, columns = 1) { if (!running) mode = NoteAiMode.valueOf(it) }
                Gap()
                Writing(instructions, { instructions = it }, mode.hint, minLines = 4)
                if (running) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp))
                error?.let { Text(it, Modifier.padding(horizontal = 20.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.error) }
                Text("Sends ${if (mode == NoteAiMode.WRITE && body.isBlank()) "your request" else "this note"} to ${settings.model}. You read the result before it goes in.", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Gap(24)
    }
}

private fun modeIcon(m: NoteAiMode) = when (m) { NoteAiMode.WRITE -> Icons.Outlined.Edit; NoteAiMode.TIDY -> Icons.Outlined.AutoFixHigh; NoteAiMode.SUMMARISE -> Icons.Outlined.Summarize; NoteAiMode.EXPAND -> Icons.Outlined.UnfoldMore; NoteAiMode.ASK -> Icons.Outlined.QuestionAnswer }

/**
 * "Make cards with AI" from a note: the AI drafts cards from the note (or the selected part), the ones that are not
 * wanted are unticked, and the rest are saved under the note's task or habit with the note as source.
 */
@Composable
internal fun NoteCardsPage(vm: AppViewModel, title: String, text: String, fromSelection: Boolean, taskId: String?, habitId: String?, noteId: String?, topic: String?, onSetup: () -> Unit, onDismiss: () -> Unit) {
    val ai = remember { AiSettings(vm.app) }; val taskById by vm.taskById.collectAsStateWithLifecycle()
    var drafts by remember { mutableStateOf<List<app.focusproject.study.Draft>?>(null) }; var keep by remember { mutableStateOf(setOf<Int>()) }; var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }; var target by remember { mutableStateOf(taskId) }; var pick by remember { mutableStateOf(false) }; val cards = drafts
    LaunchedEffect(Unit) {
        if (ai.ready) runCatching { app.focusproject.study.CardWriter(ai).fromNote(title, text, topic) }.unlessCancelled().onSuccess { drafts = it; keep = it.indices.toSet() }.onFailure { error = it.message ?: "The AI writer did not work" }
    }
    Editor("Cards from this note", { if (!saving) onDismiss() }, confirm = if (cards == null) null else "Add ${keep.size}", canSave = keep.isNotEmpty() && !saving && (target != null || habitId != null), state = cards?.size, onSave = {
        saving = true; val chosen = cards.orEmpty().filterIndexed { i, _ -> i in keep }
        vm.run {
            chosen.forEach { d -> vm.repo.createCard(null, d.front, d.back, taskId = target, noteId = noteId, reverse = d.reverse, habitId = if (target == null) habitId else null) }
            vm.toast("${many(chosen.size, "card")} added"); onDismiss()
        }
    }) {
        when {
            !ai.ready -> { EmptyState(Icons.Outlined.Key, "No AI yet", "Set up the AI writer first: choose a service and add your key."); Button(onClick = onSetup, Modifier.align(Alignment.CenterHorizontally)) { Text("Set up") } }
            error != null -> EmptyState(Icons.Outlined.ErrorOutline, "No cards", error.orEmpty())
            cards == null -> Column(Modifier.fillMaxWidth().padding(top = 80.dp), horizontalAlignment = Alignment.CenterHorizontally) { CircularProgressIndicator(); Gap(16); Text(if (fromSelection) "Reading the selected part of the note" else "Reading the note", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else -> {
                EditRow(Icons.Outlined.TaskAlt, "Filed under", value = target?.let { taskById[it]?.title } ?: if (habitId != null) "the note's habit" else "Choose a task", onClick = { pick = true })
                Text("${keep.size} of ${cards.size} chosen", Modifier.padding(horizontal = 20.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                cards.forEachIndexed { i, d -> val on = i in keep
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).clip(RoundedCornerShape(20.dp)).background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainerLow).clickable { keep = if (on) keep - i else keep + i }.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)) {
                        Column(Modifier.weight(1f)) {
                            MarkdownView(d.front, textStyle = MaterialTheme.typography.titleSmall); HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                            MarkdownView(d.back, textStyle = MaterialTheme.typography.bodyMedium)
                        }
                        Checkbox(on, { keep = if (it) keep + i else keep - i })
                    }
                }
            }
        }
        Gap(24)
    }
    if (pick) TaskPicker(vm, "Put the cards under", onDismiss = { pick = false }) { t -> pick = false; target = t.id }
}
