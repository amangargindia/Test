package app.focusproject.ui.life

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
 * underneath is not closed, so closing Life brings it back exactly as it was. [running] is the focus timer's bar.
 */
@Composable
fun LifeLayer(vm: AppViewModel, open: AppViewModel.LifeOpen?, snackbar: SnackbarHostState, running: @Composable () -> Unit) {
    val ms = (vm.app.prefs.animationScale * 380).toInt()
    // The last request is kept while the layer slides away.
    var last by remember { mutableStateOf(open) }
    if (open != null) last = open
    AnimatedVisibility(open != null,
        enter = if (ms == 0) EnterTransition.None else slideInVertically(tween(ms)) { it / 3 } + fadeIn(tween(ms / 2)),
        exit = if (ms == 0) ExitTransition.None else slideOutVertically(tween(ms)) { it } + fadeOut(tween(ms))) {
        last?.let { LifeRoot(vm, it, snackbar, ms, running) }
    }
}

@Composable
private fun LifeRoot(vm: AppViewModel, open: AppViewModel.LifeOpen, snackbar: SnackbarHostState, ms: Int, running: @Composable () -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val bar = listOf(LifeArea.HOME, LifeArea.JOURNAL, LifeArea.MONEY, LifeArea.HABITS, LifeArea.CALENDAR)
    val current = bar.firstOrNull { it.route == route?.substringBefore('?') }
    // Written after the first composition; a rotation must not open the page again.
    var done by rememberSaveable { mutableLongStateOf(0L) }
    CompositionLocalProvider(LocalCloseLife provides { vm.closeLife() }) {
        Surface(Modifier.fillMaxSize()) {
            BackHandler { vm.closeLife() }
            Scaffold(snackbarHost = { SnackbarHost(snackbar) }, contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0), bottomBar = {
                if (current != null) Column {
                    running()
                    NavigationBar {
                        bar.forEach { a ->
                            NavigationBarItem(selected = a == current, onClick = { if (a != current) nav.toArea(a.route) }, icon = { Icon(a.icon, a.label) }, label = { Text(a.label) },
                                colors = NavigationBarItemDefaults.colors(selectedIconColor = a.color, indicatorColor = a.color.copy(alpha = 0.18f)))
                        }
                    }
                }
            }) { pad ->
                val below = if (current != null) pad.calculateBottomPadding() else 0.dp
                Box(Modifier.fillMaxSize()) {
                    NavHost(nav, "life", Modifier.padding(bottom = below).consumeWindowInsets(PaddingValues(bottom = below)),
                        enterTransition = { if (ms == 0) EnterTransition.None else fadeIn(tween(ms)) }, exitTransition = { if (ms == 0) ExitTransition.None else fadeOut(tween(ms / 2)) },
                        popEnterTransition = { if (ms == 0) EnterTransition.None else fadeIn(tween(ms)) }, popExitTransition = { if (ms == 0) ExitTransition.None else fadeOut(tween(ms / 2)) }) {
                        composable("life") { LifeHomeScreen(vm, nav) }
                        composable("life/journal?tab={tab}&add={add}&q={q}", listOf(navArgument("tab") { defaultValue = "" }, navArgument("add") { defaultValue = "" }, navArgument("q") { defaultValue = "" })) { e -> JournalScreen(vm, nav, e.arguments?.getString("tab").orEmpty(), e.arguments?.getString("add") == "1", e.arguments?.getString("q").orEmpty()) }
                        composable("life/entry/{day}?tab={tab}&voice={voice}", listOf(navArgument("tab") { defaultValue = "" }, navArgument("voice") { defaultValue = "" })) { e ->
                            EntryScreen(vm, nav, day(e.arguments?.getString("day")), e.arguments?.getString("tab").orEmpty(), e.arguments?.getString("voice") == "1")
                        }
                        composable("life/day/{day}") { e -> EntryScreen(vm, nav, day(e.arguments?.getString("day")), "overview", false) }
                        composable("life/person/{id}") { e -> PersonScreen(vm, nav, e.arguments?.getString("id").orEmpty()) }
                        composable("life/money?tab={tab}&add={add}", listOf(navArgument("tab") { defaultValue = "" }, navArgument("add") { defaultValue = "" })) { e -> MoneyScreen(vm, nav, e.arguments?.getString("tab").orEmpty(), e.arguments?.getString("add") == "1") }
                        composable("life/habits?tab={tab}&add={add}", listOf(navArgument("tab") { defaultValue = "" }, navArgument("add") { defaultValue = "" })) { e -> HabitsScreen(vm, nav, e.arguments?.getString("tab").orEmpty(), e.arguments?.getString("add") == "1") }
                        composable("life/tracker/{id}") { e -> TrackerScreen(vm, nav, e.arguments?.getString("id").orEmpty()) }
                        composable("life/war/{id}") { e -> WarScreen(vm, nav, e.arguments?.getString("id").orEmpty()) }
                        composable("life/calendar?tab={tab}&add={add}", listOf(navArgument("tab") { defaultValue = "" }, navArgument("add") { defaultValue = "" })) { e -> LifeCalendarScreen(vm, nav, e.arguments?.getString("tab").orEmpty(), e.arguments?.getString("add") == "1") }
                        composable("life/vault") { VaultScreen(vm, nav) }
                        composable("life/report?day={day}&kind={kind}", listOf(navArgument("day") { defaultValue = "" }, navArgument("kind") { defaultValue = "DAY" })) { e -> ReportScreen(vm, nav, day(e.arguments?.getString("day")), e.arguments?.getString("kind") ?: "DAY") }
                        composable("life/ask?q={q}", listOf(navArgument("q") { defaultValue = "" })) { e -> AskScreen(vm, nav, e.arguments?.getString("q").orEmpty()) }
                        composable("life/settings") { LifeSettingsScreen(vm, nav) }
                    }
                    LaunchedEffect(open.nonce) {
                        if (done == open.nonce) return@LaunchedEffect
                        done = open.nonce
                        if (open.route != "life") { if (bar.any { it.route == open.route.substringBefore('?') }) nav.toArea(open.route) else nav.navigate(open.route) { launchSingleTop = true } }
                    }
                    // Not on the calendar, where it would sit on the hours and the dates.
                    if (route != null && route != "life/ask?q={q}" && !route.startsWith("life/calendar")) AiButton(vm, Modifier.align(Alignment.CenterStart), edge = true)
                }
            }
        }
    }
}

private fun day(s: String?): Long = s?.toLongOrNull() ?: LifeLogic.today()

/** Opens one of the main areas: each keeps its own place, and Back from it goes to the Life home page. */
internal fun NavHostController.toArea(route: String) {
    if (route == "life") { popBackStack("life", inclusive = false); return }
    // A page asked for by name (a tab, an add form) must open on that page, not where the area was left.
    val exact = '?' in route
    navigate(route) { popUpTo(graph.findStartDestination().id) { saveState = !exact }; launchSingleTop = !exact; restoreState = !exact }
}
