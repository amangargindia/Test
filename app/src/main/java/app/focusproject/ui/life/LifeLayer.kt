package app.focusproject.ui.life

import app.focusproject.ui.NO_PAGE
import app.focusproject.ui.openPage
import app.focusproject.ui.shows
import app.focusproject.ui.LocalOverlay
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.flow.map
import androidx.compose.ui.graphics.graphicsLayer
import app.focusproject.ui.Motion
import app.focusproject.ui.LocalMotion
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.focusproject.life.LifeLogic
import app.focusproject.ui.AiButton
import app.focusproject.ui.AppViewModel

/**
 * Life as a layer: it slides up over whatever screen is open and has its own screens and bottom bar. The screen
 * underneath is not closed, so closing Life brings it back exactly as it was. And Life keeps its own place: its pages,
 * how far they were scrolled and what was being looked at are all still there when it is opened again, whatever
 * happened on the study side meanwhile. [running] is the focus timer's bar.
 */
@Composable
fun LifeLayer(vm: AppViewModel, open: AppViewModel.LifeOpen?, running: @Composable () -> Unit) {
    val ms = (LocalMotion.current * 700).toInt()
    // Above the visibility, so neither is lost while the layer is away.
    val nav = rememberNavController()
    val kept = rememberSaveableStateHolder()
    // The last request is kept while the layer slides away.
    var last by remember { mutableStateOf(open) }
    if (open != null) last = open
    AnimatedVisibility(open != null,
        enter = if (ms == 0) EnterTransition.None else slideInVertically(tween(ms, easing = FastOutSlowInEasing)) { it / 3 } + fadeIn(tween(ms / 2)),
        exit = if (ms == 0) ExitTransition.None else slideOutVertically(tween(ms, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(ms))) {
        last?.let { o -> kept.SaveableStateProvider("life") { LifeRoot(vm, nav, o, running) } }
    }
}

private val areaRoutes = LifeArea.entries.map { it.route }
private fun isArea(r: String?) = r?.substringBefore('?') in areaRoutes

@Composable
private fun LifeRoot(vm: AppViewModel, nav: NavHostController, open: AppViewModel.LifeOpen, running: @Composable () -> Unit) {
    // Started straight into Life: nothing is drawn as empty (no wallets, no entry for today) before it has been read.
    val read by vm.app.life.read.collectAsState(vm.app.life.isRead)
    if (!read) { Surface(Modifier.fillMaxSize()) { BackHandler { vm.closeLife() } }; return }
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val bar = listOf(LifeArea.HOME, LifeArea.JOURNAL, LifeArea.NOTES, LifeArea.MONEY, LifeArea.HABITS, LifeArea.CALENDAR)
    val current = bar.firstOrNull { it.route == route?.substringBefore('?') }
    val motion = Motion(LocalMotion.current)
    // Written after the first composition; a rotation must not open the page again.
    var done by rememberSaveable { mutableLongStateOf(0L) }
    // Whether a form is open here, perhaps half written; still known when Life was put away with it and is opened again.
    val overlay = LocalOverlay.current; var form by rememberSaveable { mutableStateOf(false) }; val unfinished = form
    CompositionLocalProvider(LocalCloseLife provides { vm.closeLife() }) {
        Surface(Modifier.fillMaxSize()) {
            BackHandler { vm.closeLife() }
            Scaffold(contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0), bottomBar = {
                if (current != null) Column {
                    running()
                    val narrow = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 380
                    NavigationBar {
                        bar.forEach { a ->
                            val lift by androidx.compose.animation.core.animateFloatAsState(if (a == current) 1.12f else 1f, androidx.compose.animation.core.spring(0.45f, 380f), label = "tab")
                            NavigationBarItem(selected = a == current, onClick = { if (a != current) nav.toArea(a.route) }, icon = { Icon(a.icon, a.label, Modifier.graphicsLayer { scaleX = lift; scaleY = lift }) }, label = { Text(a.label, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Visible, letterSpacing = 0.sp, fontSize = if (narrow) 10.5.sp else 12.sp) },
                                colors = NavigationBarItemDefaults.colors(selectedIconColor = a.ink, indicatorColor = a.color.copy(alpha = 0.18f)))
                        }
                    }
                }
            }) { pad ->
                val below = if (current != null) pad.calculateBottomPadding() else 0.dp
                Box(Modifier.fillMaxSize()) {
                    NavHost(nav, "life", Modifier.padding(bottom = below).consumeWindowInsets(PaddingValues(bottom = below)),
                        enterTransition = { if (isArea(targetState.destination.route) && isArea(initialState.destination.route)) motion.tabIn() else motion.into() }, exitTransition = { if (isArea(targetState.destination.route) && isArea(initialState.destination.route)) motion.tabOut() else motion.under() },
                        popEnterTransition = { if (isArea(targetState.destination.route) && isArea(initialState.destination.route)) motion.tabIn() else motion.backInto() }, popExitTransition = { if (isArea(targetState.destination.route) && isArea(initialState.destination.route)) motion.tabOut() else motion.away() }) {
                        // Each page in the colour of its part of Life; the home page in the app's own.
                        fun page(route: String, area: LifeArea, args: List<androidx.navigation.NamedNavArgument> = emptyList(), content: @Composable (androidx.navigation.NavBackStackEntry) -> Unit) = composable(route, args) { e -> Tinted(area.color) { content(e) } }
                        fun text(vararg names: String) = names.map { n -> navArgument(n) { defaultValue = "" } }
                        composable("life") { LifeHomeScreen(vm, nav) }
                        page("life/journal?tab={tab}&add={add}&q={q}", LifeArea.JOURNAL, text("tab", "add", "q")) { e -> JournalScreen(vm, nav, e.arg("tab"), e.arg("add") == "1", e.arg("q")) }
                        page("life/entry/{day}?tab={tab}&voice={voice}", LifeArea.JOURNAL, text("tab", "voice")) { e -> EntryScreen(vm, nav, day(e.arg("day")), e.arg("tab"), e.arg("voice") == "1") }
                        page("life/day/{day}", LifeArea.JOURNAL) { e -> EntryScreen(vm, nav, day(e.arg("day")), "overview", false) }
                        page("life/person/{id}", LifeArea.JOURNAL) { e -> PersonScreen(vm, nav, e.arg("id")) }
                        page("life/item/{id}", LifeArea.JOURNAL) { e -> ItemScreen(vm, nav, e.arg("id")) }
                        page("life/photos?at={at}&q={q}", LifeArea.JOURNAL, text("at", "q")) { e -> PhotoViewer(vm, nav, e.arg("at"), e.arg("q")) }
                        page("life/notes?tab={tab}&q={q}", LifeArea.NOTES, text("tab", "q")) { e -> NotesScreen(vm, nav, e.arg("tab"), e.arg("q")) }
                        page("life/notebook/{id}", LifeArea.NOTES) { e -> NotebookScreen(vm, nav, e.arg("id")) }
                        page("life/note/{id}?voice={voice}&book={book}&title={title}&text={text}", LifeArea.NOTES, text("voice", "book", "title", "text")) { e -> NoteScreen(vm, nav, e.arg("id"), e.arg("voice") == "1", e.arg("book"), e.arg("title"), e.arg("text")) }
                        page("life/money?tab={tab}&add={add}", LifeArea.MONEY, text("tab", "add")) { e -> MoneyScreen(vm, nav, e.arg("tab"), e.arg("add") == "1") }
                        page("life/habits?tab={tab}&add={add}", LifeArea.HABITS, text("tab", "add")) { e -> HabitsScreen(vm, nav, e.arg("tab"), e.arg("add") == "1") }
                        page("life/tracker/{id}", LifeArea.HABITS) { e -> TrackerScreen(vm, nav, e.arg("id")) }
                        page("life/war/{id}", LifeArea.HABITS) { e -> WarScreen(vm, nav, e.arg("id")) }
                        page("life/calendar?tab={tab}&add={add}&item={item}", LifeArea.CALENDAR, text("tab", "add", "item")) { e -> LifeCalendarScreen(vm, nav, e.arg("tab"), e.arg("add"), e.arg("item")) }
                        page("life/vault?tab={tab}", LifeArea.VAULT, text("tab")) { e -> VaultScreen(vm, nav, e.arg("tab")) }
                        composable("life/report?day={day}&kind={kind}", listOf(navArgument("day") { defaultValue = "" }, navArgument("kind") { defaultValue = "DAY" })) { e -> ReportScreen(vm, nav, day(e.arg("day")), e.arg("kind")) }
                        composable("life/ask?q={q}&book={book}", text("q", "book")) { e -> AskScreen(vm, nav, e.arg("q"), e.arg("book")) }
                        composable("life/settings?area={area}", text("area")) { e -> LifeSettingsScreen(vm, nav, e.arg("area")) }
                    }
                    LaunchedEffect(open.nonce) {
                        if (done == open.nonce) return@LaunchedEffect
                        done = open.nonce
                        // No address: just come back to where it was.
                        if (open.route.isBlank()) return@LaunchedEffect
                        // A tap on a widget does not throw away what is half written: the form that is asked for is open already, or its page stays underneath.
                        if (unfinished && (open.route == "life" || nav.shows(open.route))) return@LaunchedEffect
                        if (bar.any { it.route == open.route.substringBefore('?') }) nav.toArea(open.route, unfinished) else if (!nav.openPage(open.route, unfinished)) vm.toast(NO_PAGE)
                    }
                    LaunchedEffect(overlay) { snapshotFlow { overlay?.busy == true }.collect { form = it } }
                    // Not where writing or the hours of a day fill the page from edge to edge: it would sit on the words.
                    if (route != null && listOf("life/ask", "life/calendar", "life/entry", "life/day", "life/note/", "life/photos").none { route.startsWith(it) }) AiButton(vm, Modifier.align(Alignment.CenterStart), edge = true)
                }
            }
        }
    }
}

private fun androidx.navigation.NavBackStackEntry.arg(name: String): String = arguments?.getString(name).orEmpty()

private fun day(s: String?): Long = s?.toLongOrNull() ?: LifeLogic.today()

/** Opens one of the main areas: each keeps its own place, and Back from it goes to the Life home page, or with [keep] to the page in front now. */
internal fun NavHostController.toArea(route: String, keep: Boolean = false) {
    if (route == "life") { popBackStack("life", inclusive = false); return }
    // A page asked for by name (a tab, an add form) must open on that page, not where the area was left.
    val exact = '?' in route
    navigate(route) { if (!exact || !keep) popUpTo(graph.findStartDestination().id) { saveState = !exact }; launchSingleTop = !exact; restoreState = !exact }
}
