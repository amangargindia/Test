package app.rusreader.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.rusreader.core.*
import app.rusreader.data.HttpCloud
import app.rusreader.data.Jobs
import app.rusreader.data.RussianVoice
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun UnlockPage() {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current; val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }; var token by remember { mutableStateOf("") }; var other by rememberSaveable { mutableStateOf(false) }; var busy by remember { mutableStateOf(false) }; var error by remember { mutableStateOf("") }
    fun go() { if (busy || pin.isBlank()) return; busy = true; error = ""; scope.launch { try { rus.unlock(pin.trim()); pin = ""; rus.syncByHand(); nav.back() } catch (e: Exception) { error = RrError.of(e).message } finally { busy = false } } }
    Column(Modifier.fillMaxSize().imePadding()) {
        TopLine("Unlock", nav::back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp).navigationBarsPadding(), Arrangement.spacedBy(14.dp)) {
            T("Type the PIN you use on the Rus Reader website. Only the sync key is kept, on this phone; the PIN is not saved.", color = t.soft)
            Field(pin, { pin = it }, "PIN", keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done), secret = true, onDone = ::go)
            if (error.isNotEmpty()) Note(error, t.red, t.redWash)
            Solid(if (busy) "Unlocking" else "Unlock", Modifier.fillMaxWidth(), enabled = pin.isNotBlank() && !busy) { go() }
            if (!other) Quiet("I have the sync key itself", Modifier.fillMaxWidth()) { other = true }
            else { Field(token, { token = it }, "Sync key (GitHub token)", keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done), secret = true); Solid("Use this key", Modifier.fillMaxWidth(), enabled = token.isNotBlank()) { rus.useKey(token); token = ""; rus.syncByHand(); nav.back() } }
        }
    }
}

@Composable
private fun Section(title: String, help: String = "", content: @Composable ColumnScope.() -> Unit) = Sheet { Head(title); if (help.isNotEmpty()) T(help, style = Letters.small, color = LocalTones.current.soft); Gap(6); content() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPage() {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current; val core = rus.core; val look = rus.look; val c = LocalContext.current
    val tick by rus.tick.collectAsState(); look.changes.collectAsState().value; val locked by rus.locked.collectAsState(); val sync by rus.sync.collectAsState(); val ask = rememberNoticeAsker(); val voice by rus.voice.state.collectAsState()
    var text by remember { mutableStateOf<Setting?>(null) }; var clock by remember { mutableStateOf(false) }; var sure by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        TopLine("Settings", nav::back)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp).navigationBarsPadding(), Arrangement.spacedBy(14.dp)) {
            Section("Sync") {
                if (locked) { T("Locked. Reading works; nothing is sent or brought.", color = t.soft); Gap(10); Solid("Unlock with your PIN", Modifier.fillMaxWidth()) { nav.go("unlock") } }
                else {
                    T(when { sync.busy -> "Syncing"; look.lastSync == 0L -> "Not synced yet"; else -> "Last sync " + ago(rus.nowMs() - look.lastSync) }); sync.error?.let { T(it.message + " (${it.code})", style = Letters.small, color = t.red) }
                    T(remember(tick, sync) { many(rus.unsent, "change") + " to send, ${core.pending} waiting for the word list" }, style = Letters.small, color = t.soft); Gap(10)
                    Quiet("Sync now", Modifier.fillMaxWidth(), Icons.Outlined.Sync, !sync.busy) { rus.syncByHand() }
                    Switched("Sync by itself", look.autoSync, "When you open Russian, a minute after a change, and every few hours.") { look.autoSync = it; Jobs.plan(c, look) }
                    Switched("Only on Wi-Fi", look.wifiOnly, "For the syncs that happen by themselves.") { look.wifiOnly = it; Jobs.plan(c, look) }
                    if (rus.keyIsGiven) T("Uses the key from Focus's Kindle sync.", style = Letters.small, color = t.soft)
                    else Quiet(if (sure) "Tap again to forget the key" else "Lock: forget the key", Modifier.fillMaxWidth(), Icons.Outlined.Lock, color = t.red) { if (sure) { rus.lock(); sure = false } else sure = true }
                }
            }
            val names = listOf("story" to ("Stories" to "How new stories are written."), "reader" to ("Story shelf" to ""), "learning" to ("Learning rules" to ""), "tuning" to ("Fine-tuning" to "For the story writer."))
            T("These are shared with your Kindle and the website.", Modifier.padding(horizontal = 6.dp), Letters.small, t.soft)
            names.forEach { (g, n) -> Section(n.first, n.second) { Setting.all.filter { it.group == g }.forEach { s -> SettingRow(s, remember(tick) { core.setting(s.key) }, { text = s }) { v -> rus.change { set(s.key, v) } } } } }
            T("These are for this phone.", Modifier.padding(horizontal = 6.dp), Letters.small, t.soft)
            Section("Stories by themselves") {
                Switched("Ask for a new story when few are left", look.askMore, "After you finish one, when fewer than ${core.int("readerBuffer")} are ready.") { look.askMore = it }
                Switched("Tell me when a story is ready", look.tellReady) { look.tellReady = it; if (it) ask() }
            }
            Section("Daily reminder") {
                Switched(if (look.remindAt < 0) "Remind me" else "Every day at %02d:%02d".format(look.remindAt / 60, look.remindAt % 60), look.remindAt >= 0, "Not on days you have already practised.") { if (it) { ask(); clock = true } else { look.remindAt = -1; Jobs.plan(c, look) } }
                if (look.remindAt >= 0) Quiet("Change the time", Modifier.fillMaxWidth()) { clock = true }
            }
            Section("Voice") {
                LaunchedEffect(Unit) { rus.voice.warm() }
                if (voice == RussianVoice.State.NO_RUSSIAN || voice == RussianVoice.State.NO_ENGINE) VoiceMissing()
                Slide("Speed", look.rate, 0.4f..1.6f, 11, "%.1f".format(java.util.Locale.ROOT, look.rate)) { look.rate = it }
                val all = remember(voice) { rus.voice.voices() }; var open by remember { mutableStateOf(false) }
                if (all.size > 1) Box { Quiet("Voice: ${(all.indexOfFirst { it.name == look.voice }.coerceAtLeast(0)) + 1} of ${all.size}", Modifier.fillMaxWidth()) { open = true }
                    DropdownMenu(open, { open = false }, containerColor = t.sheet) { all.forEachIndexed { i, v -> DropdownMenuItem({ T("Voice ${i + 1}" + if (v.isNetworkConnectionRequired) ", online" else "") }, { open = false; rus.voice.choose(v.name); rus.voice.say("Здравствуйте! Давайте читать вместе.") }) } } }
                Gap(8); Quiet("Try it", Modifier.fillMaxWidth()) { rus.voice.say("Здравствуйте! Давайте читать вместе.") }
            }
            Section("Help") {
                Quiet("Rus Reader's handbook", Modifier.fillMaxWidth(), Icons.Outlined.Info) { nav.go("handbook") }; Gap(8)
                Quiet("Log", Modifier.fillMaxWidth(), Icons.Outlined.Description) { nav.go("log") }
                Gap(10); T("Newsletters, My Clippings and the note browser stay on the Kindle. Their notes and cards come to Focus through its own Kindle sync.", style = Letters.small, color = t.soft)
            }
        }
    }
    text?.let { s -> var v by remember { mutableStateOf(core.setting(s.key).toString()) }
        fun save() { val x = s.clean(v); if (x == null) rus.tell("This needs a number.") else { rus.change { set(s.key, x) }; text = null } }
        AlertDialog({ text = null }, containerColor = t.sheet, title = { T(s.label, style = Letters.head) }, text = { Column { Field(v, { v = it }, if (s.kind == Setting.Kind.INT) "${s.min} to ${s.max}" else "Anything", keyboard = KeyboardOptions(keyboardType = if (s.kind == Setting.Kind.INT) KeyboardType.Number else KeyboardType.Text, imeAction = ImeAction.Done), onDone = ::save); if (s.help.isNotEmpty()) { Gap(8); T(s.help, style = Letters.small, color = t.soft) } } }, confirmButton = { TextButton(::save) { Text("Save") } }, dismissButton = { TextButton({ text = null }) { Text("Cancel") } }) }
    if (clock) { val s = rememberTimePickerState(if (look.remindAt >= 0) look.remindAt / 60 else 19, if (look.remindAt >= 0) look.remindAt % 60 else 0, true)
        AlertDialog({ clock = false }, containerColor = t.sheet, title = { T("When?", style = Letters.head) }, text = { TimePicker(s) }, confirmButton = { TextButton({ look.remindAt = s.hour * 60 + s.minute; clock = false; Jobs.plan(c, look) }) { Text("Set") } }, dismissButton = { TextButton({ clock = false }) { Text("Cancel") } }) }
}

fun ago(ms: Long): String = (ms / 60_000).let { m -> when { m < 1 -> "just now"; m < 60 -> many(m.toInt(), "minute") + " ago"; m < 48 * 60 -> many((m / 60).toInt(), "hour") + " ago"; else -> many((m / 1440).toInt(), "day") + " ago" } }

@Composable
private fun SettingRow(s: Setting, value: Any, onType: () -> Unit, onSet: (Any) -> Unit) {
    val t = LocalTones.current; var open by remember { mutableStateOf(false) }
    when (s.kind) {
        Setting.Kind.BOOL -> Switched(s.label, value == true, s.help) { onSet(it) }
        Setting.Kind.INT -> Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) { val n = value as Int
            Column(Modifier.weight(1f)) { T(s.label); if (s.help.isNotEmpty()) T(s.help, style = Letters.small, color = t.soft) }
            Round(Icons.Outlined.Remove, "Less: ${s.label}", t.blue, enabled = n > s.min) { onSet((n - s.step).coerceAtLeast(s.min)) }
            Box(Modifier.widthIn(min = 52.dp).heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(t.wash).clickable(onClick = onType).semantics { contentDescription = "${s.label}: $n. Type a number" }.padding(horizontal = 8.dp), Alignment.Center) { T("$n", style = Letters.strong) }
            Round(Icons.Outlined.Add, "More: ${s.label}", t.blue, enabled = n < s.max) { onSet((n + s.step).coerceAtMost(s.max)) } }
        else -> Box { Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { if (s.kind == Setting.Kind.TEXT) onType() else open = true }.heightIn(min = 48.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { T(s.label); if (s.help.isNotEmpty()) T(s.help, style = Letters.small, color = t.soft) }; Wide(12); T(s.show(value), Modifier.widthIn(max = 170.dp), Letters.strong, t.blue, 2, TextAlign.End); Icon(Icons.Outlined.ChevronRight, null, tint = t.soft) }
            DropdownMenu(open, { open = false }, containerColor = t.sheet) { s.choices.forEach { (k, l) -> DropdownMenuItem({ T(l, color = if (k == value) t.blue else t.ink) }, { open = false; onSet(k) }) } } }
    }
}

@Composable
fun ProgressPage() {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current; val tick by rus.tick.collectAsState(); val days by rus.days.collectAsState(); val shelf by rus.shelf.collectAsState()
    val p = remember(tick, days, shelf) { rus.progress() }; var all by rememberSaveable { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { TopLine("Progress", nav::back) }
        fun part(content: @Composable ColumnScope.() -> Unit) = item { Sheet(Modifier.padding(horizontal = 16.dp), content = content) }
        part {
            Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { T("${p.known}", style = Letters.hero.copy(fontSize = Letters.hero.fontSize * 1.8f, lineHeight = Letters.hero.lineHeight * 1.7f), color = t.green); T("words known", color = t.soft) }; Sprig(Modifier.size(110.dp), 21) }
            Gap(8); val sum = (p.known + p.learningNow + p.queued).coerceAtLeast(1); Line(p.mature / sum.toFloat(), color = t.green, height = 8.dp); Gap(6)
            T("${p.mature} of them remembered for three weeks or longer", style = Letters.small, color = t.soft); T("${p.learningNow} learning now, ${p.queued} waiting for a place", style = Letters.small, color = t.soft)
        }
        item { Row(Modifier.padding(horizontal = 16.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) { Small("${p.streak}", if (p.streak == 1) "day in a row" else "days in a row", "Best: ${p.best}", Modifier.weight(1f)); Small("${p.learnedSince(30)}", "words learned", "in 30 days", Modifier.weight(1f)); Small(p.recall?.let { "$it%" } ?: "-", "recalled", "in 30 days", Modifier.weight(1f)) } }
        part { Head("The last two weeks"); Gap(12); Bars(p.last14); Gap(10); T("${many(p.sum(14) { it.reviews }, "card")} answered, ${many(p.sum(14) { it.stories }, "story", "stories")} read${p.sum(14) { it.minutes }.let { if (it > 0) ", ${many(it, "minute")} read on this phone" else "" }}", style = Letters.small, color = t.soft) }
        if (p.months.isNotEmpty()) part { Head("Month by month"); Row(Modifier.padding(top = 8.dp)) { T("", Modifier.weight(1.3f), Letters.small); listOf("Learned", "Cards", "Stories").forEach { T(it, Modifier.weight(1f), Letters.small, t.soft, align = TextAlign.End) } }
            p.months.forEach { m -> Row(Modifier.padding(vertical = 5.dp)) { T(Days.month(m.month), Modifier.weight(1.3f)); listOf(m.learned, m.reviews, m.stories).forEach { T("$it", Modifier.weight(1f), align = TextAlign.End) } } } }
        if (p.hardest.isNotEmpty()) part { Head("Hardest words"); p.hardest.forEach { h -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { nav.go("word/${h.word.key}") }.padding(vertical = 8.dp)) { Column(Modifier.weight(1f)) { T(h.word.word, style = Letters.word); T(h.word.meaning, style = Letters.small, color = t.soft, lines = 1) }; T("forgotten ${many(h.word.count("lapses").toInt(), "time")}", style = Letters.small, color = t.red) } } }
        if (p.milestones.isNotEmpty()) { part { Head("Milestones"); p.milestones.take(if (all) 150 else 12).forEach { m -> Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) { T(Days.short(m.day, p.today), Modifier.width(76.dp), Letters.small, t.soft); T(m.word, style = Letters.word.copy(fontSize = Letters.text.fontSize)); Wide(8); T(m.what, Modifier.weight(1f), Letters.small, t.soft) } }; if (!all && p.milestones.size > 12) { Gap(8); Quiet("Show more", Modifier.fillMaxWidth()) { all = true } } } }
    }
}

@Composable
private fun Small(n: String, a: String, b: String, modifier: Modifier) = Sheet(modifier.fillMaxHeight(), pad = PaddingValues(14.dp)) { T(n, style = Letters.title, color = LocalTones.current.blue); if (" " in a) T(a, style = Letters.small) else Fit(a, style = Letters.small); T(b, style = Letters.tiny, color = LocalTones.current.soft) }

/** Cards answered on each of the last days; a dot marks a story read. */
@Composable
private fun Bars(days: List<Progress.Day>) {
    val t = LocalTones.current; val top = days.maxOf { it.reviews }.coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().height(124.dp), Arrangement.spacedBy(5.dp), Alignment.Bottom) { days.forEach { d ->
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = "${Days.short(d.day)}: ${many(d.reviews, "card")}, ${many(d.stories, "story", "stories")}" }, Arrangement.Bottom, Alignment.CenterHorizontally) {
            if (d.reviews > 0) Fit("${d.reviews}", style = Letters.tiny.copy(fontSize = Letters.tiny.fontSize * 0.88f), color = t.soft)
            Box(Modifier.fillMaxWidth().height((74f * d.reviews / top).coerceAtLeast(3f).dp).clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)).background(if (d.reviews > 0) t.blue else t.line))
            Box(Modifier.padding(top = 5.dp).size(7.dp).clip(RoundedCornerShape(4.dp)).background(if (d.stories > 0) t.amber else androidx.compose.ui.graphics.Color.Transparent))
            Fit(d.day.takeLast(2).trimStart('0'), style = Letters.tiny.copy(fontSize = Letters.tiny.fontSize * 0.88f), color = t.soft)
        } } }
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(9.dp).clip(RoundedCornerShape(2.dp)).background(t.blue)); T(" cards", style = Letters.tiny, color = t.soft); Wide(12); Box(Modifier.size(7.dp).clip(RoundedCornerShape(4.dp)).background(t.amber)); T(" a story read", style = Letters.tiny, color = t.soft) }
}

@Composable
fun LogPage() {
    val rus = LocalRus.current; val nav = LocalNav.current; val c = LocalContext.current; val tick by rus.sync.collectAsState(); val text = remember(tick) { rus.log.text() }
    Column(Modifier.fillMaxSize()) {
        TopLine("Log", nav::back) { Round(Icons.Outlined.Share, "Share the log") { Out.share(c, text, "Russian log") } }
        T("What the Russian project did since Focus was opened. It holds no words, texts or keys.", Modifier.padding(horizontal = 20.dp), Letters.small, LocalTones.current.soft)
        SelectionContainer(Modifier.weight(1f)) { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp).navigationBarsPadding()) { text.lines().asReversed().forEach { T(it, Modifier.padding(bottom = 7.dp), Letters.small) } } }
    }
}

/** The long handbook of Rus Reader, as the Kindle carries it; kept on the phone once opened. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HandbookPage() {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current; var error by remember { mutableStateOf<String?>(null) }; var again by remember { mutableIntStateOf(0) }
    val file by produceState<File?>(null, again) { val f = File(rus.box.cloud, "handbook.html"); value = withContext(rus.back) { try { rus.box.write(f, HttpCloud.page(HttpCloud.HANDBOOK)); f } catch (e: Exception) { if (f.isFile) f else null.also { error = RrError.of(e).message } } } }
    Column(Modifier.fillMaxSize()) {
        TopLine("Handbook", nav::back)
        val f = file
        if (f != null) AndroidView({ c -> WebView(c).apply { settings.javaScriptEnabled = false; settings.allowFileAccess = false; settings.blockNetworkLoads = true; settings.textZoom = 110; setBackgroundColor(android.graphics.Color.WHITE); loadDataWithBaseURL(null, f.readText(), "text/html", "utf-8", null) } }, Modifier.fillMaxSize().navigationBarsPadding())
        else if (error != null) Empty("The handbook did not come", error!!, button = "Try again") { error = null; again++ }
        else Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = t.blue) }
    }
}
