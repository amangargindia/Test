package app.focusproject.ui.life

import app.focusproject.life.LifeNotes
import app.focusproject.life.LifeLinks
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import app.focusproject.ui.theme.marker
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.life.LifeFacts
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifePeople
import app.focusproject.life.LifePlan
import app.focusproject.life.LifeText
import app.focusproject.life.LifeWhen
import app.focusproject.life.TimeBlocks
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.Sheet
import app.focusproject.ui.WritingLook
import app.focusproject.ui.calendar.DayPicker
import app.focusproject.ui.calendar.TimePick
import java.time.LocalTime
import java.time.ZoneId

/**
 * What an event or a task is being set to. The title is read as it is typed ([LifeWhen]): a date, a time, a place or a
 * repeat in it fills in the fields below and is lit up in the text. A field set by hand is left alone after that.
 */
@Stable
class PlanDraft(val item: LifeItem, val exists: Boolean, defaults: LifePlan) {
    private val zone = ZoneId.systemDefault()
    private val base = if (exists) LifePlan.of(item) else defaults
    var kind by mutableStateOf(item.kind)
    var title by mutableStateOf(TextFieldValue(item.title, TextRange(item.title.length)))
    /** Reading the words. Off for something already saved, whose title may well have a date in it. */
    var reading by mutableStateOf(!exists)
    val plan by derivedStateOf { if (reading) LifeWhen.parse(title.text) else LifeWhen.Plan(title.text) }
    private val set = mutableStateMapOf<String, Any?>()
    private fun <T> pick(key: String, read: T?, base: T): T { @Suppress("UNCHECKED_CAST") return if (key in set) set[key] as T else read ?: base }

    var day: Long? get() = pick("day", plan.day, item.day ?: if (kind == LifeKind.EVENT) LifeLogic.today() else null); set(v) { val e = endDay; val old = day; set["day"] = v; if (e != null && v != null && old != null) endDay = v + (e - old) }
    var time: LocalTime? get() = pick("time", plan.time, item.at?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalTime() }); set(v) { set["time"] = v }
    var minutes: Int get() = pick("minutes", plan.minutes, item.amount.toInt()); set(v) { set["minutes"] = v }
    var rule: String get() = pick("rule", plan.rule, base.rule); set(v) { set["rule"] = v }
    var place: String get() = pick("place", plan.place.takeIf { it.isNotBlank() }, base.place); set(v) { set["place"] = v }
    var remind: List<Int> get() = pick("remind", plan.remind?.let { listOf(it) }, base.remind); set(v) { set["remind"] = v }
    var endDay: Long? get() = pick("endDay", plan.endDay, base.endDay); set(v) { set["endDay"] = v }
    var until: Long? get() = pick("until", plan.until, base.until); set(v) { set["until"] = v }
    var hue by mutableIntStateOf(if (item.kind == LifeKind.EVENT) item.tag.toIntOrNull() ?: 0 else 0)
    var body by mutableStateOf(item.body)
    var done by mutableStateOf(item.flag)

    /** What was typed and chosen so far, and back: see [rememberOpen]. */
    fun typed(): ArrayList<Any?> = arrayListOf(kind, title.text, reading, HashMap(set), hue, body, done)
    @Suppress("UNCHECKED_CAST")
    fun retype(l: List<Any?>) { kind = l[0] as String; title = (l[1] as String).let { TextFieldValue(it, TextRange(it.length)) }; reading = l[2] as Boolean; set.putAll(l[3] as Map<String, Any?>); hue = l[4] as Int; body = l[5] as String; done = l[6] as Boolean }

    val name get() = if (reading && plan.any) plan.title else title.text.trim()
    val canSave get() = name.isNotBlank()
    val state get() = listOf(kind, title.text, set.toMap(), hue, body, done)

    fun build(): LifeItem = LifePlan.set(item.copy(title = name, body = body.trim()), kind, day ?: if (kind == LifeKind.EVENT) LifeLogic.today() else null, time, minutes,
        LifePlan(place, remind, rule, endDay, until, if (exists) base.skip else emptyList()), hue)

    fun save(vm: AppViewModel) { val next = build(); val tick = kind == LifeKind.TASK && done != item.flag; vm.run { if (tick) vm.app.life.setDone(next, done) else vm.app.life.put(next) } }
}

@Composable
private fun rememberDraft(vm: AppViewModel, item: LifeItem, all: List<LifeItem>): PlanDraft {
    fun new(): PlanDraft { val prefs = vm.app.prefs; val own = LifePlan.original(item, all); val exists = all.any { it.id == item.id }
        return PlanDraft(own.let { if (!exists && it.kind == LifeKind.EVENT && it.amount <= 0) it.copy(amount = prefs.eventMinutes.toDouble()) else it }, exists, LifePlan(remind = if (item.kind == LifeKind.EVENT && prefs.eventRemind >= 0) listOf(prefs.eventRemind) else emptyList())) }
    return rememberSaveable(saver = Saver<PlanDraft, ArrayList<Any?>>({ it.typed() }, { l -> new().apply { retype(l) } })) { new() }
}

/** Opens the right editor: an event has a page of its own, a task comes up from the bottom. */
@Composable
fun PlanDialog(vm: AppViewModel, item: LifeItem, all: List<LifeItem>, onDone: () -> Unit) {
    var full by rememberSaveable { mutableStateOf(item.kind == LifeKind.EVENT) }
    val d = rememberDraft(vm, item, all)
    if (full) EventPage(vm, d, item.day, all, onDone) else TaskSheet(vm, d, all, { full = true; d.kind = LifeKind.EVENT }, onDone)
}

@Composable
private fun TitleBox(vm: AppViewModel, d: PlanDraft, all: List<LifeItem>, hint: String, big: Boolean, focus: Boolean) {
    val people = remember(all) { LifePeople.people(all) }; val c = MaterialTheme.colorScheme
    val req = remember { FocusRequester() }
    if (focus) LaunchedEffect(Unit) { kotlinx.coroutines.delay(260); runCatching { req.requestFocus() } }
    val offer = app.focusproject.ui.mentionOffer(d.title, people, all) { d.title = it }
    Writing(d.title, { v -> d.title = app.focusproject.ui.wholeLinks(d.title, v) }, hint, Modifier.focusRequester(req).testTag("plan title"), if (big) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
        look = WritingLook(people, c.primary, c.tertiary, d.plan.spans, c.marker))
    offer?.let { Box(Modifier.padding(horizontal = 16.dp)) { it() } }
    AnimatedVisibility(d.reading && d.plan.any) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.tertiary.copy(alpha = 0.12f)).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(16.dp), tint = c.tertiary)
            Text(LifeWhen.say(d.plan), Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
            IconButton(onClick = { d.reading = false }) { Icon(Icons.Outlined.Close, "Keep it as plain words", Modifier.size(18.dp), tint = c.onSurfaceVariant) }
        }
    }
}

/** An event: a page like the one in a calendar app, line by line, each line set with one tap. */
@Composable
private fun EventPage(vm: AppViewModel, d: PlanDraft, shownDay: Long?, all: List<LifeItem>, onDone: () -> Unit) {
    val life = vm.app.life; val context = LocalContext.current
    var pick by remember { mutableStateOf("") }; var deleting by remember { mutableStateOf(false) }
    val event = d.kind == LifeKind.EVENT; val tint = if (event) Color(LifeFacts.EVENT_COLORS[d.hue.mod(LifeFacts.EVENT_COLORS.size)]) else LifeArea.CALENDAR.color
    val day = d.day; val time = d.time
    Editor(if (d.exists) (if (event) "Event" else "Task") else "New", onDone, { d.save(vm); onDone() }, d.canSave, state = d.state, tint = tint, actions = {
        if (d.exists) { IconButton(onClick = { val c = d.build(); vm.run { life.put(c.copy(id = app.focusproject.data.newId(), createdAt = System.currentTimeMillis())) }; vm.toast("Copied"); onDone() }) { Icon(Icons.Outlined.ContentCopy, "Make a copy") }; IconButton(onClick = { deleting = true }) { Icon(Icons.Outlined.Delete, "Delete") } }
    }) {
        TitleBox(vm, d, all, "Add a title, a day, a time", big = true, focus = !d.exists)
        Segments(listOf("Event", "Task"), if (event) 0 else 1, tint = tint) { d.kind = if (it == 0) LifeKind.EVENT else LifeKind.TASK }
        if (!event && day == null) EditRow(Icons.Outlined.Event, "No date", onClick = { pick = "day" }) else {
            EditRow(Icons.Outlined.Schedule, "All day", onClick = { if (time == null) d.time = nextHour() else d.time = null }) { Switch(time == null, { on -> d.time = if (on) null else nextHour() }) }
            Row(Modifier.fillMaxWidth().padding(start = 60.dp, end = 12.dp)) {
                Text(LifeLogic.dayLabel(day), Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { pick = "day" }.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyLarge)
                time?.let { Text("${it.toString().take(5)}", Modifier.clip(RoundedCornerShape(10.dp)).clickable { pick = "time" }.padding(12.dp), style = MaterialTheme.typography.bodyLarge) }
            }
            if (event || time != null) Row(Modifier.fillMaxWidth().padding(start = 60.dp, end = 12.dp)) {
                val end = time?.plusMinutes(d.minutes.toLong())
                if (time == null) Text(LifeLogic.dayLabel(d.endDay ?: day), Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { pick = "endDay" }.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyLarge)
                else { Text(LifeLogic.minutes(d.minutes.toLong()), Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { pick = "length" }.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${end.toString().take(5)}", Modifier.clip(RoundedCornerShape(10.dp)).clickable { pick = "end" }.padding(12.dp), style = MaterialTheme.typography.bodyLarge) }
            }
            // Something else at the same time is worth knowing before saving.
            if (time != null && day != null) { val clash = remember(day, time, d.minutes, all) { overlaps(all, d.item.id, day, time, d.minutes) }; if (clash.isNotEmpty()) Text("At the same time: " + clash.joinToString(", "), Modifier.padding(start = 60.dp, end = 20.dp, bottom = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            EditRow(Icons.Outlined.Repeat, LifePlan.ruleName(d.rule), onClick = { pick = "rule" })
            if (d.rule != "NONE") EditRow(null, d.until?.let { "Until ${LifeLogic.dayWords(it)}" } ?: "For ever", onClick = { pick = "until" })
        }
        EditLine()
        if (day != null) { Reminders(d) { pick = "remind" }; EditLine() }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Writing(d.place, { d.place = it }, "Add a place", Modifier.weight(1f), singleLine = true, icon = Icons.Outlined.Place)
            if (d.place.isNotBlank()) IconButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(d.place))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { vm.toast("No map app here") } }) { Icon(Icons.Outlined.Map, "Show on the map") }
        }
        EditLine()
        if (event) { EditRow(Icons.Outlined.Palette, "Colour") {}; Row(Modifier.padding(start = 52.dp, bottom = 10.dp)) { ColorPick(d.hue + 1) { if (it > 0) d.hue = it - 1 } }; EditLine() }
        Writing(d.body, { d.body = it }, "Notes. Type @ to link people, tasks, habits, projects", minLines = 4, icon = Icons.AutoMirrored.Outlined.Notes)
        // What was kept about it: the notes of a meeting, the plan of a trip.
        if (d.exists) { val kind = if (d.item.kind == LifeKind.EVENT) "event" else "todo"; val kept = remember(all, d.item.id) { LifeLinks.backlinks(all, kind, d.item.id).filter { it.kind == LifeKind.NOTE }.sortedByDescending { it.updatedAt } }
            EditLine()
            kept.take(3).forEachIndexed { i, n -> EditRow(if (i == 0) LifeArea.NOTES.icon else null, LifeNotes.name(n), value = whenShort(n.updatedAt), tint = LifeArea.NOTES.ink, onClick = { if (d.canSave) d.save(vm); onDone(); vm.openLife("life/note/${n.id}") }) }
            EditRow(if (kept.isEmpty()) LifeArea.NOTES.icon else null, if (kept.isEmpty()) "Write a note about it" else "Another note", onClick = { if (d.canSave) d.save(vm); val name = LifeText.plain(d.name.ifBlank { d.item.title }); onDone(); vm.openLife(newNoteAt(title = name + (shownDay ?: d.day)?.takeIf { event }?.let { ", " + LifeLogic.dayLabel(it) }.orEmpty(), text = LifeText.linkTo(kind, d.item.id, name) + "\n\n")) })
        }
        Spacer(Modifier.height(40.dp))
    }
    PlanPickers(vm, d, pick) { pick = "" }
    if (deleting) {
        // One day of a repeating event can go by itself.
        if (d.rule != "NONE" && event && shownDay != null) Sheet({ deleting = false }) { Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 20.dp)) {
            Text("Delete this event?", style = MaterialTheme.typography.titleLarge); Text("It goes to the recycle bin, and you can put it back from there.", Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            EditRow(Icons.Outlined.EventBusy, "Only ${LifeLogic.dayWords(shownDay)}", onClick = { val p = LifePlan.of(d.item); vm.run { life.put(d.item.copy(extra = p.copy(skip = p.skip + shownDay).json())) }; deleting = false; onDone() })
            EditRow(Icons.Outlined.Delete, "Every time", tint = MaterialTheme.colorScheme.error, onClick = { vm.run { life.delete(d.item.id) }; deleting = false; onDone() })
        } } else ConfirmDelete("\"${LifeText.plain(d.item.title)}\"", onDismiss = { deleting = false }) { vm.run { life.delete(d.item.id) }; onDone() }
    }
}

private fun nextHour(): LocalTime = LocalTime.of((LocalTime.now().hour + 1).coerceAtMost(23), 0)

private fun overlaps(all: List<LifeItem>, id: String, day: Long, time: LocalTime, minutes: Int): List<String> {
    val a = time.toSecondOfDay() / 60; val b = a + minutes.coerceAtLeast(1)
    return LifePlan.expand(all.filter { it.kind == LifeKind.EVENT || it.kind == LifeKind.TASK && !it.flag }, day, day).filter { it.id != id && it.day == day && it.at != null }.filter { i ->
        val s = ((i.at!! - LifeLogic.startOf(day)) / 60_000).toInt(); s < b && s + i.amount.toInt().coerceAtLeast(15) > a
    }.map { "${LifeText.plain(it.title)} (${TimeBlocks.at(it.at!!)})" }.take(3)
}

@Composable
private fun Reminders(d: PlanDraft, onAdd: () -> Unit) {
    val whole = d.time == null; val list = d.remind.distinctBy { LifePlan.lead(it, whole) }
    if (list.isEmpty()) EditRow(Icons.Outlined.Notifications, "Add a reminder", onClick = onAdd) else {
        list.forEachIndexed { i, m -> EditRow(if (i == 0) Icons.Outlined.Notifications else null, LifePlan.remindName(m, whole)) { IconButton(onClick = { d.remind = d.remind.filter { LifePlan.lead(it, whole) != LifePlan.lead(m, whole) } }) { Icon(Icons.Outlined.Close, "Remove this reminder", Modifier.size(20.dp)) } } }
        EditRow(null, "Add another", onClick = onAdd)
    }
}

/** A task: a short sheet over whatever is open. What and when in one line, and a row of small buttons for the rest. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskSheet(vm: AppViewModel, d: PlanDraft, all: List<LifeItem>, onFull: () -> Unit, onDone: () -> Unit) {
    var pick by remember { mutableStateOf("") }; var more by remember { mutableStateOf(d.body.isNotBlank() || d.place.isNotBlank()) }
    val day = d.day; val time = d.time
    Sheet(onDone, writes = true) {
        Column(Modifier.padding(bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (d.exists) Checkbox(d.done, { d.done = it }, Modifier.padding(start = 10.dp))
                Column(Modifier.weight(1f)) { TitleBox(vm, d, all, "Call @Asha tomorrow at 6 pm", big = false, focus = !d.exists) }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Little(Icons.Outlined.Event, day?.let { LifeLogic.dayLabel(it) } ?: "Date", day != null) { pick = "day" }
                if (day != null) {
                    Little(Icons.Outlined.Schedule, time?.toString()?.take(5) ?: "Time", time != null) { pick = "time" }
                    Little(Icons.Outlined.Repeat, if (d.rule == "NONE") "Repeat" else LifePlan.ruleName(d.rule), d.rule != "NONE") { pick = "rule" }
                    Little(Icons.Outlined.Notifications, d.remind.firstOrNull()?.let { LifePlan.remindName(it, d.time == null) } ?: "Remind me", d.remind.isNotEmpty()) { if (d.remind.isEmpty()) pick = "remind" else d.remind = emptyList() }
                }
            }
            AnimatedVisibility(more) { Writing(d.body, { d.body = it }, "Notes. Type @ to link people, tasks, habits, projects", minLines = 2, icon = Icons.AutoMirrored.Outlined.Notes) }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!more) IconButton(onClick = { more = true }) { Icon(Icons.AutoMirrored.Outlined.Notes, "Add notes") }
                if (!d.exists) IconButton(onClick = onFull) { Icon(Icons.Outlined.EditCalendar, "Make it an event") }
                if (d.exists) DeleteButton("\"${LifeText.plain(d.item.title)}\"") { vm.run { vm.app.life.delete(d.item.id) }; onDone() }
                Spacer(Modifier.weight(1f)); TextButton(onClick = onDone) { Text("Cancel") }; Spacer(Modifier.width(6.dp))
                Button(onClick = { d.save(vm); onDone() }, enabled = d.canSave) { Text(if (d.exists) "Save" else "Add task") }
            }
        }
    }
    PlanPickers(vm, d, pick) { pick = "" }
}

@Composable
internal fun Little(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    FilterChip(on, onClick, label = { Text(label, maxLines = 1) }, leadingIcon = { Icon(icon, null, Modifier.size(18.dp)) }, shape = CircleShape)
}

@Composable
private fun PlanPickers(vm: AppViewModel, d: PlanDraft, pick: String, onClose: () -> Unit) {
    val day = d.day ?: LifeLogic.today(); val time = d.time
    when (pick) {
        "day" -> DayPicker(day, onClose, clear = if (d.kind == LifeKind.TASK) ({ d.day = null }) else null) { d.day = it }
        "endDay" -> DayPicker(d.endDay ?: day, onClose, title = "Last day") { d.endDay = it.coerceAtLeast(day) }
        "until" -> DayPicker(d.until ?: (day + 30), onClose, clear = { d.until = null }, title = "Repeat until") { d.until = it.coerceAtLeast(day) }
        "time" -> TimePick(time ?: nextHour(), onClose, "Start", clear = { d.time = null }) { d.time = it }
        "end" -> TimePick((time ?: nextHour()).plusMinutes(d.minutes.toLong()), onClose, "End") { e -> val s = (time ?: nextHour()).toSecondOfDay() / 60; d.minutes = (e.toSecondOfDay() / 60 - s).let { if (it <= 0) it + 1440 else it } }
        "length" -> ChoiceSheet("How long?", listOf(15, 30, 45, 60, 90, 120, 180, 240, 480).map { Choice("$it", LifeLogic.minutes(it.toLong())) }, "${d.minutes}", onClose) { d.minutes = it.toInt() }
        "remind" -> ChoiceSheet("Remind me", (if (time == null) listOf(0, 720, 1440, 2880, 10080) else listOf(0, 5, 10, 15, 30, 60, 120, 1440, 2880, 10080)).map { Choice("$it", LifePlan.remindName(it, time == null)) }, null, onClose) { d.remind = (d.remind + it.toInt()).distinct().sorted() }
        "rule" -> ChoiceSheet("Repeat", LifePlan.RULES.map { Choice(it.first, it.second) }, d.rule, onClose, footer = {
            Text("On these days", Modifier.padding(start = 24.dp, top = 10.dp), style = MaterialTheme.typography.labelLarge)
            val on = if (d.rule.startsWith("DAYS:")) d.rule.drop(5) else ""
            WeekDays({ "${it.value}" in on }) { w -> val k = "${w.value}"; val n = (if (k in on) on.replace(k, "") else on + k).toList().sorted().joinToString(""); d.rule = if (n.isEmpty()) "NONE" else "DAYS:$n" }
            if (on.isNotEmpty()) TextButton(onClick = onClose, Modifier.padding(start = 12.dp)) { Text("Done") }
        }) { d.rule = it }
    }
}
