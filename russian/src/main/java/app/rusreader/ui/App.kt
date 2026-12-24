package app.rusreader.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.rusreader.data.Rus
import kotlinx.coroutines.delay

/** What the Russian project needs from the app it lives in: the way back to the other projects. Nothing else. */
class Links(
    val projects: List<Project>, val open: (String) -> Unit, val all: () -> Unit, val create: () -> Unit,
    /** Something of the app's own to show under the title, such as a running timer. */
    val banner: @Composable () -> Unit = {},
    /** Tabs of the app's own, after these five. */
    val extras: List<Extra> = emptyList(),
    /** Something of the app's lies over this, and Back belongs to that. */
    val covered: () -> Boolean = { false },
) {
    class Project(val id: String, val name: String)
    class Extra(val id: String, val name: String, val off: ImageVector, val on: ImageVector, val content: @Composable () -> Unit)
}

val LocalRus = staticCompositionLocalOf<Rus> { error("no Rus") }
val LocalNav = staticCompositionLocalOf<Nav> { error("no Nav") }

/** Where you are: one of the tabs, and pages opened on top. A page is a short text such as "word/дом". */
class Nav(tab: Int, val stack: SnapshotStateList<String>) {
    var tab by mutableIntStateOf(tab)
    /** Asks a tab for one of its views, such as the learning words. */
    var wish by mutableStateOf<String?>(null)
    val top get() = stack.lastOrNull()
    fun go(page: String) { if (top != page) stack += page }
    fun back() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
    fun swap(page: String) { if (stack.isNotEmpty()) stack[stack.lastIndex] = page else stack += page }
    fun to(tab: Int, wish: String? = null) { stack.clear(); this.tab = tab; this.wish = wish }
    companion object { val saver = listSaver<Nav, String>({ listOf(it.tab.toString()) + it.stack }, { Nav(it.first().toInt(), it.drop(1).toMutableStateList()) }) }
}

private class Place(val name: String, val off: ImageVector, val on: ImageVector)
private val places = listOf(
    Place("Today", Icons.Outlined.WbSunny, Icons.Filled.WbSunny), Place("Stories", Icons.AutoMirrored.Outlined.MenuBook, Icons.AutoMirrored.Filled.MenuBook),
    Place("Cards", Icons.Outlined.Style, Icons.Filled.Style), Place("Words", Icons.Outlined.Translate, Icons.Filled.Translate), Place("Grammar", Icons.Outlined.Extension, Icons.Filled.Extension))

/** The whole Russian project. [onLeave] is called by Back on its first page. */
@Composable
fun RussianApp(rus: Rus, links: Links, pace: Float, onLeave: () -> Unit) = RusTheme(pace) {
    val nav = rememberSaveable(saver = Nav.saver) { Nav(0, mutableStateListOf()) }
    val ready by rus.ready.collectAsState()
    val wanted by rus.asked.collectAsState()
    val t = LocalTones.current
    val pages = rememberSaveableStateHolder(); val ms = msOf()
    // A page that was closed starts anew the next time; one that is only covered by another keeps its place.
    LaunchedEffect(nav) {
        var was = nav.stack.toSet()
        snapshotFlow { nav.stack.toSet() }.collect { now -> (was - now).forEach { pages.removeState(it); rus.kept.remove("end/$it") }; was = now }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_START) { rus._seen = true; rus.newDay(); rus.onOpen() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { rus._seen = false; rus.onLeave() }
    DisposableEffect(Unit) { rus._seen = true; onDispose { rus._seen = false; rus.voice.close(); rus.onLeave() } }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { delay(20_000); rus.newDay() } } }
    LaunchedEffect(wanted, ready) {
        val w = wanted; if (w == null || !ready) return@LaunchedEffect
        // Looked up before the wish is taken away, which starts this anew.
        val word = if (w.startsWith("find/")) rus.lemmaOf(w.substringAfter('/')) else null
        rus.asked.value = null
        when { word != null -> { nav.to(0); nav.go("word/$word") }; w == "addtext" -> { nav.to(0); nav.go(w) }; w == "cards" -> nav.to(2); links.extras.any { it.id == w } -> nav.to(5 + links.extras.indexOfFirst { it.id == w }); w == "read" -> rus.next()?.let { nav.to(0); nav.go("read/${it.id}") } ?: nav.to(0); w.contains('/') -> { nav.to(0); nav.go(w) }; else -> nav.to(0) }
    }
    // The last one to ask for Back gets it. When the screen is built anew (the phone was turned), the page underneath asks
    // later than this one, so this asks again once it is on screen.
    var shown by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { shown++ }
    androidx.compose.runtime.key(shown) { BackHandler(!links.covered()) { if (nav.stack.isNotEmpty()) nav.back() else if (nav.tab != 0) nav.tab = 0 else onLeave() } }

    CompositionLocalProvider(LocalRus provides rus, LocalNav provides nav) {
        // The ground keeps taps from the page of Focus underneath. Not a clickable: that would read the whole page out as one thing.
        Box(Modifier.fillMaxSize().background(t.ground).pointerInput(Unit) {}) {
            if (!ready) Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = t.blue) }
            else AnimatedContent(nav.top ?: "tabs", Modifier.fillMaxSize(), transitionSpec = {
                val deeper = targetState != "tabs" && (initialState == "tabs" || initialState in nav.stack); val d = ms(220); val sign = if (deeper) 1 else -1
                (fadeIn(tween(d)) + slideInHorizontally(tween(d)) { sign * it / 10 }) togetherWith (fadeOut(tween(d / 2)) + slideOutHorizontally(tween(d)) { -sign * it / 14 })
            }, label = "page") { page ->
                pages.SaveableStateProvider(page) { if (page == "tabs") Tabs(rus, nav, links) else Page(page) }
            }
            Said(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (nav.top == null) 84.dp else 20.dp))
        }
    }
}

@Composable
private fun Page(page: String) {
    val nav = LocalNav.current; val arg = page.substringAfter('/', "")
    when (page.substringBefore('/')) {
        "read" -> ReaderPage(arg)
        "sitting" -> SittingPage()
        "word" -> WordPage(arg)
        "sort" -> SortPage()
        "progress" -> ProgressPage()
        "settings" -> SettingsPage()
        "unlock" -> UnlockPage()
        "handbook" -> HandbookPage()
        "log" -> LogPage()
        "making" -> MakingPage()
        "topic" -> TopicPage(arg)
        "practice" -> PracticePage(arg)
        "addtext" -> AddTextPage()
        else -> LaunchedEffect(page) { nav.back() }
    }
}

@Composable
private fun Tabs(rus: Rus, nav: Nav, links: Links) {
    val t = LocalTones.current; val holder = rememberSaveableStateHolder(); val ms = msOf()
    val places = remember(links.extras) { places + links.extras.map { Place(it.name, it.off, it.on) } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 700.dp
        Row(Modifier.fillMaxSize()) {
            if (wide) Column(Modifier.fillMaxHeight().background(t.sheet).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)).padding(horizontal = 8.dp, vertical = 16.dp), Arrangement.spacedBy(6.dp)) {
                places.forEachIndexed { i, p -> TabButton(p, i == nav.tab, Modifier.width(84.dp)) { nav.to(i) } }
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                TopBar(rus, links)
                links.banner()
                Box(Modifier.weight(1f).fillMaxWidth(), Alignment.TopCenter) {
                    AnimatedContent(nav.tab, Modifier.fillMaxHeight().widthIn(max = 760.dp), transitionSpec = { fadeIn(tween(ms(180))) togetherWith fadeOut(tween(ms(90))) }, label = "tab") { i ->
                        holder.SaveableStateProvider(i) { when (i) { 0 -> TodayTab(); 1 -> StoriesTab(); 2 -> CardsTab(); 3 -> WordsTab(); 4 -> GrammarTab(); else -> links.extras.getOrNull(i - 5)?.content?.invoke() ?: LaunchedEffect(i) { nav.to(0) } } }
                    }
                }
                if (!wide) Row(Modifier.fillMaxWidth().background(t.sheet).windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 4.dp, vertical = 6.dp)) {
                    places.forEachIndexed { i, p -> TabButton(p, i == nav.tab, Modifier.weight(1f)) { nav.to(i) } }
                }
            }
        }
    }
}

@Composable
private fun TabButton(p: Place, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val t = LocalTones.current
    Column(modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Tab, onClick = onClick).semantics { selected = on }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.widthIn(max = 52.dp).fillMaxWidth().padding(horizontal = 1.dp).height(28.dp).clip(CircleShape).background(if (on) t.wash else Color.Transparent), Alignment.Center) { Icon(if (on) p.on else p.off, null, Modifier.size(22.dp), tint = if (on) t.blue else t.soft) }
        Fit(p.name, Modifier.padding(top = 3.dp, start = 2.dp, end = 2.dp), Letters.tiny.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.Normal), if (on) t.blue else t.soft)
    }
}

/** The name of the project, which opens the list of the others, and the state of the sync. */
@Composable
private fun TopBar(rus: Rus, links: Links) {
    val t = LocalTones.current; val nav = LocalNav.current; var open by remember { mutableStateOf(false) }
    val sync by rus.sync.collectAsState(); val locked by rus.locked.collectAsState(); val tick by rus.tick.collectAsState()
    Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top + WindowInsetsSides.End)).heightIn(min = 60.dp).padding(start = 12.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box {
            Row(Modifier.clip(CircleShape).clickable(onClickLabel = "Choose another project", role = Role.DropdownList) { open = true }.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                T("Russian", style = Letters.title.copy(fontSize = 26.sp)); Icon(Icons.Filled.ExpandMore, null, Modifier.padding(start = 4.dp).size(22.dp), tint = t.soft)
            }
            DropdownMenu(open, { open = false }, shape = RoundedCornerShape(18.dp), containerColor = t.sheet) {
                DropdownMenuItem({ T("Russian", style = Letters.strong, color = t.blue) }, { open = false }, trailingIcon = { Icon(Icons.Filled.Check, "On screen", tint = t.blue) })
                links.projects.forEach { p -> DropdownMenuItem({ T(p.name, lines = 1) }, { open = false; links.open(p.id) }) }
                HorizontalDivider(color = t.line)
                DropdownMenuItem({ T("New project") }, { open = false; links.create() }, leadingIcon = { Icon(Icons.Outlined.Add, null, tint = t.soft) })
                DropdownMenuItem({ T("All projects") }, { open = false; links.all() }, leadingIcon = { Icon(Icons.Outlined.GridView, null, tint = t.soft) })
            }
        }
        Spacer(Modifier.weight(1f))
        val unsent = remember(tick, sync) { rus.unsent }
        if (!locked) Round(when { sync.busy -> Icons.Outlined.Sync; sync.error != null -> Icons.Outlined.SyncProblem; unsent > 0 -> Icons.Outlined.CloudUpload; rus.look.lastSync == 0L -> Icons.Outlined.Sync; else -> Icons.Outlined.CloudDone },
            when { sync.busy -> "Syncing"; sync.error != null -> "The last sync did not work. Sync now"; unsent > 0 -> "${many(unsent, "change")} to send. Sync now"; rus.look.lastSync == 0L -> "Not synced yet. Sync now"; else -> "Synced. Sync now" }, if (sync.error != null) t.red else t.soft, busy = sync.busy) { rus.syncByHand() }
        Round(Icons.Outlined.BarChart, "Progress", t.soft) { nav.go("progress") }
        Round(Icons.Outlined.Tune, "Settings", t.soft) { nav.go("settings") }
    }
}

@Composable
fun Round(icon: ImageVector, label: String, color: Color = LocalTones.current.soft, busy: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) =
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = label }, Alignment.Center) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = color, strokeWidth = 2.dp) else Icon(icon, null, Modifier.size(23.dp), tint = if (enabled) color else color.copy(alpha = 0.35f))
    }

/** A short message at the bottom, for a few seconds. */
@Composable
private fun Said(modifier: Modifier) {
    val rus = LocalRus.current; val m by rus.say.collectAsState(); val t = LocalTones.current
    var text by remember { mutableStateOf("") }
    LaunchedEffect(m) { m?.let { text = it.text; delay(if (it.undo != null) 6000 else 3800); rus.say.value = null } }
    AnimatedVisibility(m != null, modifier.padding(horizontal = 16.dp), fadeIn(tween(ms(150))) + slideInVertically(tween(ms(200))) { it / 2 }, fadeOut(tween(ms(150))) + slideOutVertically(tween(ms(200))) { it / 2 }) {
        Row(Modifier.widthIn(max = 560.dp).clip(RoundedCornerShape(16.dp)).background(t.ink).padding(start = 18.dp, end = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
            T(text, Modifier.weight(1f, false).padding(vertical = 14.dp), Letters.small, t.ground)
            val undo = m?.undo
            if (undo != null) T("Undo", Modifier.clip(CircleShape).clickable(role = Role.Button) { rus.say.value = null; undo() }.padding(horizontal = 14.dp, vertical = 12.dp), Letters.small.copy(fontWeight = FontWeight.Bold), if (t.dark) Day.blue else Night.blue) else Wide(10)
        }
    }
}

/** Asks to show notifications, the first time one is switched on. */
@Composable
fun rememberNoticeAsker(): () -> Unit {
    val c = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    return { if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
}
