package app.focusproject.ui

import androidx.compose.animation.togetherWith
import java.time.LocalDate
import app.focusproject.power.days
import app.focusproject.ui.life.LocalHideMoney
import androidx.compose.foundation.layout.navigationBarsPadding
import app.focusproject.addons.AddOn
import app.focusproject.addons.AddOns
import kotlinx.coroutines.flow.first
import app.focusproject.data.Repository.EarnedReward
import app.focusproject.ui.life.LifeLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.focusproject.ui.screens.BatteryScreen
import app.focusproject.ui.screens.StrictSetupScreen
import app.focusproject.ui.screens.TrashScreen
import app.focusproject.ui.screens.KpisScreen
import app.focusproject.ui.screens.AppBlocksScreen
import app.focusproject.ui.screens.AssistantScreen
import app.focusproject.ui.screens.AssistantSheet
import app.focusproject.ui.screens.MistakeScreen
import app.focusproject.ui.screens.SourceScreen
import androidx.compose.foundation.layout.isImeVisible
import app.focusproject.ui.screens.AiSchedulesScreen
import app.focusproject.ui.screens.AssistantSettingsScreen
import app.focusproject.ui.screens.AssistantLogScreen
import app.focusproject.ui.screens.KpiDetailScreen
import app.focusproject.ui.screens.LogPastScreen
import app.focusproject.ui.screens.RewardEarnedDialog
import app.focusproject.ui.screens.RoadmapScreen
import app.focusproject.ui.screens.AiCardsScreen
import app.focusproject.ui.screens.TimelineScreen
import app.focusproject.ui.screens.CalendarScreen
import app.focusproject.ui.screens.CardStatsScreen
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.flow.collectLatest
import app.focusproject.power.Awake
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.focusproject.MainActivity
import app.focusproject.data.SessionState
import app.focusproject.ui.screens.CinematicScreen
import app.focusproject.ui.screens.HomeScreen
import app.focusproject.ui.screens.TaskScreen
import app.focusproject.ui.screens.CardAssistantScreen
import app.focusproject.ui.screens.VoiceSettingsScreen
import app.focusproject.ui.screens.LogDetailScreen
import app.focusproject.ui.screens.LogsScreen
import app.focusproject.ui.screens.NoteEditorScreen
import app.focusproject.ui.screens.HabitBookScreen
import app.focusproject.ui.screens.CardsScreen
import app.focusproject.ui.screens.DeckScreen
import app.focusproject.ui.screens.CardEditorScreen
import app.focusproject.ui.screens.StudyScreen
import androidx.navigation.navArgument
import app.focusproject.ui.screens.NotesScreen
import app.focusproject.ui.screens.OnboardingScreen
import app.focusproject.ui.screens.PlanScreen
import app.focusproject.ui.screens.ProjectsScreen
import app.focusproject.ui.screens.RecoveryScreen
import app.focusproject.ui.screens.ReviewScreen
import app.focusproject.ui.screens.SettingsScreen
import app.focusproject.ui.screens.StartSessionScreen
import app.focusproject.ui.screens.StatsScreen
import app.focusproject.ui.screens.TimerScreen
import kotlinx.coroutines.delay

object Routes {
    const val HOME = "home"; const val PLAN = "plan"; const val STATS = "stats"; const val LOGS = "logs"; const val NOTES = "notes"
    const val TIMER = "timer"; const val PROJECTS = "projects"; const val SETTINGS = "settings"; const val ONBOARDING = "onboarding"
    fun start(taskId: String, subtaskId: String? = null) = "start/$taskId" + (subtaskId?.let { "?sub=$it" } ?: "")
    fun review(sessionId: String) = "review/$sessionId"
    fun note(noteId: String, taskId: String? = null, title: String? = null, voice: Boolean = false, ai: Boolean = false, habitId: String? = null, mistakeId: String? = null) =
        "note/$noteId?taskId=${taskId ?: ""}&title=${android.net.Uri.encode(title ?: "")}&voice=${if (voice) "1" else ""}&ai=${if (ai) "1" else ""}&habitId=${habitId.orEmpty()}&mistakeId=${mistakeId.orEmpty()}"
    fun notebook(taskId: String) = "notebook/$taskId"
    fun habit(habitId: String) = "habit/$habitId"
    const val CARDS = "cards"
    const val VOICE = "voice"
    const val ROADMAP = "roadmap"
    const val TIMELINE = "timeline"
    const val CALENDAR = "calendar"
    const val CARD_STATS = "card_stats"
    const val AI_CARDS = "ai_cards"
    const val TRASH = "trash"
    fun deck(deckId: String) = "deck/$deckId"
    /** [ai]: the AI drafts the cards from the note ([front] is the selected part, or empty for the whole note). */
    fun card(deckId: String?, cardId: String, taskId: String? = null, noteId: String? = null, front: String? = null, habitId: String? = null, ai: Boolean = false) =
        "card/${deckId ?: "-"}/$cardId?taskId=${taskId.orEmpty()}&noteId=${noteId.orEmpty()}&front=${android.net.Uri.encode(front.orEmpty())}&habitId=${habitId.orEmpty()}&ai=${if (ai) "1" else ""}"
    fun task(taskId: String, tab: String = "notes") = "task/$taskId?tab=$tab"
    fun cardAssistant(taskId: String) = "assistant/$taskId"
    fun study(deckId: String) = "study/$deckId"
    fun log(sessionId: String) = "log/$sessionId"
    fun cinematic(projectId: String) = "cinematic/$projectId"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, "Focus", Icons.Outlined.Home),
    Tab(Routes.PLAN, "Plan", Icons.Outlined.Checklist),
    Tab(Routes.STATS, "Stats", Icons.Outlined.BarChart),
    Tab(Routes.NOTES, "Notes", Icons.Outlined.StickyNote2),
    Tab(Routes.CARDS, "Cards", Icons.Outlined.Layers),
    Tab("life", "Life", Icons.Outlined.Favorite),
)

/**
 * Current time, moving on every [periodMs] while someone can see it: it stands still when Focus is in the background or
 * the screen is off. With [from], it moves at whole periods since then, so a clock of seconds never skips or lags.
 */
@Composable
fun rememberNow(periodMs: Long = 1000, from: Long = 0): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(periodMs, from, owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            Awake.screen.collectLatest { on ->
                while (on) { now = System.currentTimeMillis(); delay((periodMs - Math.floorMod(now - from, periodMs)).coerceAtLeast(periodMs / 10)) }
            }
        }
    }
    return now
}

/**
 * Today's date, for everything on the screen. Focus stays in memory overnight, and pages ask the clock for today wherever
 * they need it, so a new day has to draw them all again: a changed value of this kind (a static one) does that. What was
 * typed, chosen or scrolled to stays. Something remembered that depends on today takes `LocalDay.current` as a key.
 */
val LocalDay = androidx.compose.runtime.staticCompositionLocalOf<LocalDate> { LocalDate.now() }

/** Keeps a page that was left on today, or on this month, there when a new day begins. What was chosen by hand stays. */
@Composable
fun <T> FollowToday(shown: T, of: (LocalDate) -> T, show: (T) -> Unit) {
    val day = LocalDay.current; var was by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(day) }
    LaunchedEffect(day) { if (day != was) { if (shown == of(was)) show(of(day)); was = day } }
}

@Composable
fun AppRoot(activity: MainActivity) {
    val vm: AppViewModel = viewModel()
    val app = vm.app

    app.startupProblem?.let { problem ->
        RecoveryScreen(vm, problem)
        return
    }

    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val overlay = remember { OverlayHost() }
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val running by vm.running.collectAsStateWithLifecycle()
    val unreviewed by vm.unreviewed.collectAsStateWithLifecycle()
    val request = activity.timerRequest.value

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    var earned by remember { mutableStateOf<List<EarnedReward>>(emptyList()) }
    LaunchedEffect(Unit) { vm.repo.earnedRewards.collect { earned = earned + it } }
    earned.firstOrNull()?.let { e -> RewardEarnedDialog(vm, e) { earned = earned.drop(1) } }

    // What a tap from outside asks for may lie right under Life already. Nothing moves there then, so Life makes room here.
    LaunchedEffect(activity.routeRequest.value) { if (activity.routeRequest.value?.route?.startsWith("life") == false) vm.closeLife() }
    LaunchedEffect(request) {
        if (request == null) return@LaunchedEffect
        if (route == Routes.TIMER) vm.closeLife()
        // The session has ended since, and an old widget still showed it: the wish to end it must not wait for the next one.
        if (vm.repo.dao.runningSession() == null) activity.timerRequest.value = null
    }

    // Notification taps open the timer.
    LaunchedEffect(request) {
        if (request != null && vm.repo.dao.runningSession() != null) { AddOns.hide(); if (route != Routes.TIMER) nav.navigate(Routes.TIMER) }
    }
    // Widget taps open a screen.
    val routeRequest = activity.routeRequest.value
    LaunchedEffect(routeRequest) {
        val r = routeRequest ?: return@LaunchedEffect
        if (!app.prefs.onboardingDone) return@LaunchedEffect
        if (r.route.startsWith(AddOns.ROUTE)) { vm.closeLife(); AddOns.follow(r.route); return@LaunchedEffect }
        // The tabs of Focus about an add-on's project are pages of that add-on.
        vm.addOnProject.owner(vm.activeProject.value?.id)?.let { a -> addOnPage(r.route)?.let { vm.closeLife(); AddOns.show(a, it); return@LaunchedEffect } }
        AddOns.hide(); vm.underAddOn = null
        if (r.route.startsWith("life")) vm.openLife(r.route)
        else if (r.route.startsWith("start/") && vm.repo.dao.runningSession() != null) nav.openPage(Routes.TIMER)
        else if (!nav.openPage(r.route, overlay.busy)) vm.toast(NO_PAGE)
    }
    // Life lies on top of this screen; going anywhere else on the study side puts it away.
    val lifeOpen by vm.life.collectAsStateWithLifecycle()
    // So does an add-on, a project with an interface of its own.
    val addOn = AddOns.all.firstOrNull { it.open.collectAsStateWithLifecycle().value && app.prefs.onboardingDone }
    // Android may take the app out of memory while another one is in front: Life was open then, so it is again, where it was.
    var inLife by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (inLife && vm.life.value == null) vm.openLife() }
    LaunchedEffect(lifeOpen) { inLife = lifeOpen != null }
    // Where nothing moved (that page was under Life already), Back from the next page must not lead to Life or an add-on.
    LaunchedEffect(Unit) { vm.appRoutes.collect { if (!nav.openPage(it, overlay.busy)) vm.toast(NO_PAGE); vm.cameFromLife = false; vm.fromAddOn = null } }
    androidx.compose.runtime.DisposableEffect(nav) {
        var first = true
        val l = androidx.navigation.NavController.OnDestinationChangedListener { _, d, _ ->
            // A review that opens by itself waits underneath; it does not shut what is being written in Life.
            if (!first && d.route?.startsWith("review") != true) vm.closeLife()
            val start = first; first = false
            val top = nav.currentBackStackEntry?.id
            // A page opened from one of Focus's own pages inside an add-on.
            if (!start && vm.fromAddOn == null) AddOns.all.firstOrNull { it.open.value }?.let { vm.fromAddOn = it; it.hide() }
            vm.fromAddOn?.let { vm.fromAddOn = null; vm.underAddOn = nav.previousBackStackEntry?.id to it } ?: vm.underAddOn?.let { (at, a) -> if (top == at) { vm.underAddOn = null; AddOns.show(a) } }
            // A page opened from Life (a study task on its calendar, a link in the journal): Back from it leads to Life again.
            val here = nav.currentBackStackEntry?.id
            if (vm.cameFromLife) { vm.cameFromLife = false; vm.underLife = nav.previousBackStackEntry?.id } else if (vm.underLife != null && here == vm.underLife) { vm.underLife = null; vm.openLife() }
        }
        nav.addOnDestinationChangedListener(l)
        onDispose { nav.removeOnDestinationChangedListener(l) }
    }

    // An add-on's project is shown only there: back on a tab of Focus, the add-on opens again.
    val shownProject by vm.activeProject.collectAsStateWithLifecycle()
    // And while the add-on is open, its project is the one on show, whatever happened before.
    val shown by AddOns.shown.collectAsStateWithLifecycle()
    LaunchedEffect(addOn, shown, shownProject?.id) { addOn?.let { a -> vm.run { vm.addOnProject.enter(a, make = false) } } }
    LaunchedEffect(route, addOn == null, lifeOpen == null, shownProject?.id) {
        if (addOn == null && lifeOpen == null && route in addOnTabs) vm.addOnProject.owner(shownProject?.id)?.let { vm.underAddOn = null; AddOns.show(it, route.takeIf { r -> r != Routes.HOME }?.let(::addOnPage)) }
    }

    // A finished session always gets its review screen, opened automatically once per session
    // (the database flow can briefly lag behind a just-saved review).
    LaunchedEffect(unreviewed?.id, route, lifeOpen == null, addOn == null) {
        val s = unreviewed ?: return@LaunchedEffect
        if (lifeOpen != null || addOn != null) return@LaunchedEffect
        // The timer screen opens the review itself when its session ends.
        if (route != null && !route.startsWith("review") && route != Routes.ONBOARDING && route != Routes.TIMER &&
            vm.autoOpenedReviews.add(s.id)
        ) {
            nav.navigate(Routes.review(s.id)) { popUpTo(Routes.HOME) }
        }
    }

    val startDestination = if (app.prefs.onboardingDone) Routes.HOME else Routes.ONBOARDING
    // Statistics opened from an add-on lead back there, not to the tabs of Focus.
    val showBar = route in tabs.map { it.route } && !(route == Routes.STATS && vm.underAddOn != null)

    val prefsTick by app.prefs.changes.collectAsStateWithLifecycle()
    val pace = remember(prefsTick) { app.prefs.animationScale }
    val noAmounts = remember(prefsTick) { app.prefs.moneyHidden }
    val day by remember { days() }.collectAsStateWithLifecycle(LocalDate.now())
    androidx.compose.runtime.CompositionLocalProvider(LocalMotion provides pace, LocalOverlay provides overlay, LocalHideMoney provides noAmounts, LocalDay provides day) { AppLinks(vm) {
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
    // While Life covers it, the screen underneath stays alive but is hidden from screen readers.
    Scaffold(
        modifier = if (lifeOpen != null || addOn != null) Modifier.clearAndSetSemantics { } else Modifier,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (showBar) Column {
                running?.let { s -> RunningBar(s.state == SessionState.BREAK, vm) { nav.navigate(Routes.TIMER) } }
                NavigationBar {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = route == t.route,
                            onClick = {
                                vm.underLife = null
                                if (t.route == "life") vm.openLife()
                                else if (t.route == Routes.HOME) {
                                    // Home is the bottom of the back stack: go back down to it. Navigating to it with
                                    // restoreState would bring back the tab just left, since that tab's saved screens are
                                    // filed under the start destination, and the tap would seem to do nothing.
                                    if (!nav.popBackStack(Routes.HOME, inclusive = false)) nav.navigate(Routes.HOME) { popUpTo(nav.graph.id) { inclusive = true } }
                                } else nav.navigate(t.route) {
                                    popUpTo(Routes.HOME) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(t.icon, t.label) },
                            label = { Text(t.label) },
                        )
                    }
                }
            }
        },
    ) { pad ->
        val motion = Motion(LocalMotion.current)
        val main = tabs.map { it.route }
        fun flat(a: androidx.navigation.NavBackStackEntry, b: androidx.navigation.NavBackStackEntry) = a.destination.route in main && b.destination.route in main
        val aiOpen by vm.assistantOpen.collectAsStateWithLifecycle()
        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
        NavHost(nav, startDestination = startDestination, modifier = Modifier.padding(bottom = if (showBar) pad.calculateBottomPadding() else 0.dp),
            enterTransition = { if (flat(initialState, targetState)) motion.tabIn() else motion.into() }, exitTransition = { if (flat(initialState, targetState)) motion.tabOut() else motion.under() },
            popEnterTransition = { if (flat(initialState, targetState)) motion.tabIn() else motion.backInto() }, popExitTransition = { if (flat(initialState, targetState)) motion.tabOut() else motion.away() },
        ) {
            composable(Routes.ONBOARDING) { OnboardingScreen(vm) { nav.navigate(Routes.HOME) { popUpTo(0) } } }
            composable(Routes.HOME) { HomeScreen(vm, nav) }
            composable(Routes.PLAN) { PlanScreen(vm, nav) }
            composable(Routes.STATS) { StatsScreen(vm, nav, onBack = if (vm.underAddOn != null) ({ nav.popBackStack() }) else null) }
            composable(Routes.LOGS) { LogsScreen(vm, nav) }
            composable(Routes.NOTES) { NotesScreen(vm, nav) }
            composable(Routes.TIMER) { TimerScreen(vm, nav, activity) }
            composable(Routes.PROJECTS + "?create={create}", arguments = listOf(navArgument("create") { defaultValue = "" })) { e ->
                ProjectsScreen(vm, nav, startCreating = e.arguments?.getString("create") == "1")
            }
            composable(Routes.SETTINGS + "?area={area}", arguments = listOf(navArgument("area") { defaultValue = "" })) { e -> SettingsScreen(vm, nav, e.arguments?.getString("area").orEmpty()) }
            composable("strict") { StrictSetupScreen(vm, nav) }
            composable("battery") { BatteryScreen(vm, nav) }
            composable(Routes.VOICE) { VoiceSettingsScreen(vm, nav) }
            composable(Routes.ROADMAP) { RoadmapScreen(vm, nav) }
            composable(Routes.TIMELINE) { TimelineScreen(vm, nav) }
            composable(Routes.CALENDAR) { CalendarScreen(vm, nav) }
            composable(Routes.CARD_STATS) { CardStatsScreen(vm, nav) }
            composable(Routes.AI_CARDS) { AiCardsScreen(vm, nav) }
            composable(Routes.TRASH) { TrashScreen(vm, nav) }
            composable("start/{taskId}?sub={sub}", arguments = listOf(androidx.navigation.navArgument("sub") { nullable = true; defaultValue = null })) { e ->
                StartSessionScreen(vm, nav, e.arguments?.getString("taskId")!!, e.arguments?.getString("sub"))
            }
            composable("logpast/{taskId}?sub={sub}", arguments = listOf(navArgument("sub") { nullable = true; defaultValue = null })) { e ->
                LogPastScreen(vm, nav, e.arguments?.getString("taskId")!!, e.arguments?.getString("sub"))
            }
            composable("kpis") { KpisScreen(vm, nav) }
            composable("app_blocks") { AppBlocksScreen(vm, nav) }
            composable("assistant?chat={chat}", arguments = listOf(navArgument("chat") { nullable = true; defaultValue = null })) { e ->
                AssistantScreen(vm, nav, e.arguments?.getString("chat"))
            }
            composable("ai_schedules") { AiSchedulesScreen(vm, nav) }
            composable("mistake/{id}") { e -> MistakeScreen(vm, nav, e.arguments?.getString("id")!!) }
            composable("source/{id}") { e -> SourceScreen(vm, nav, e.arguments?.getString("id")!!) }
            composable("ai_settings") { AssistantSettingsScreen(vm, nav) }
            composable("ai_log") { AssistantLogScreen(vm, nav) }
            composable("kpi/{kpiId}") { e -> KpiDetailScreen(vm, nav, e.arguments?.getString("kpiId")!!) }
            composable("review/{sessionId}") { e -> ReviewScreen(vm, nav, e.arguments?.getString("sessionId")!!) }
            composable("note/{noteId}?taskId={taskId}&title={title}&voice={voice}&ai={ai}&habitId={habitId}&mistakeId={mistakeId}",
                arguments = listOf(navArgument("taskId") { defaultValue = "" }, navArgument("title") { defaultValue = "" },
                    navArgument("voice") { defaultValue = "" }, navArgument("ai") { defaultValue = "" }, navArgument("habitId") { defaultValue = "" },
                    navArgument("mistakeId") { defaultValue = "" })) { e ->
                NoteEditorScreen(vm, nav, e.arguments?.getString("noteId")!!,
                    e.arguments?.getString("taskId")?.ifBlank { null }, e.arguments?.getString("title")?.ifBlank { null },
                    startVoice = e.arguments?.getString("voice") == "1", startAi = e.arguments?.getString("ai") == "1",
                    newHabitId = e.arguments?.getString("habitId")?.ifBlank { null }, newMistakeId = e.arguments?.getString("mistakeId")?.ifBlank { null })
            }
            composable(Routes.CARDS) { CardsScreen(vm, nav) }
            composable("deck/{deckId}") { e -> DeckScreen(vm, nav, e.arguments?.getString("deckId")!!) }
            composable("card/{deckId}/{cardId}?taskId={taskId}&noteId={noteId}&front={front}&habitId={habitId}&ai={ai}",
                arguments = listOf(navArgument("taskId") { defaultValue = "" }, navArgument("noteId") { defaultValue = "" }, navArgument("front") { defaultValue = "" },
                    navArgument("habitId") { defaultValue = "" }, navArgument("ai") { defaultValue = "" })) { e ->
                val a = e.arguments!!
                CardEditorScreen(vm, nav, a.getString("deckId")!!.takeIf { it != "-" }, a.getString("cardId")!!,
                    a.getString("taskId")?.ifBlank { null }, a.getString("noteId")?.ifBlank { null }, a.getString("front")?.ifBlank { null },
                    habitId = a.getString("habitId")?.ifBlank { null }, aiFromNote = a.getString("ai") == "1")
            }
            composable("task/{taskId}?tab={tab}", arguments = listOf(navArgument("tab") { defaultValue = "notes" })) { e ->
                TaskScreen(vm, nav, e.arguments?.getString("taskId")!!, e.arguments?.getString("tab") ?: "notes")
            }
            composable("assistant/{taskId}") { e -> CardAssistantScreen(vm, nav, e.arguments?.getString("taskId")!!) }
            composable("study/{deckId}") { e -> StudyScreen(vm, nav, e.arguments?.getString("deckId")!!) }
            composable("habit/{habitId}") { e -> HabitBookScreen(vm, nav, e.arguments?.getString("habitId")!!) }
            composable("notebook/{taskId}") { e -> TaskScreen(vm, nav, e.arguments?.getString("taskId")!!, "notes") }
            composable("log/{sessionId}") { e -> LogDetailScreen(vm, nav, e.arguments?.getString("sessionId")!!) }
            composable("cinematic/{projectId}") { e -> CinematicScreen(vm, nav, e.arguments?.getString("projectId")!!) }
        }
            val hideAi = route == null || route == Routes.ONBOARDING || route == Routes.TIMER || route.startsWith("assistant?") ||
                route.startsWith("review")
            if (!hideAi) {
                if (showBar) AiButton(vm, Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = pad.calculateBottomPadding() + 12.dp), edge = false)
                else AiButton(vm, Modifier.align(Alignment.CenterStart), edge = true)
            }
        }
        if (aiOpen) AssistantSheet(vm, nav) { vm.assistantOpen.value = false }
    }
    LifeLayer(vm, lifeOpen) { running?.let { s -> RunningBar(s.state == SessionState.BREAK, vm) { vm.openInApp(Routes.TIMER) } } }
    AddOnLayer(vm, nav, overlay, addOn, pace) { running?.let { s -> RunningBar(s.state == SessionState.BREAK, vm) { addOn?.let { vm.leaveAddOn(it, Routes.TIMER) } }; androidx.compose.foundation.layout.Spacer(Modifier.size(10.dp)) } }
    // Messages show over Life too; a full-screen editor has its own place for them.
    if ((lifeOpen != null || addOn != null) && !overlay.covered) SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 80.dp))
    OverlayPages(overlay, snackbar)
    }
    } }
}

/**
 * The assistant, one tap away on every screen. On the main tabs a small round button above the bottom bar; on other
 * screens a slim tab on the left edge, out of the way of their buttons. Drag either one to move it.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun AiButton(vm: AppViewModel, modifier: Modifier, edge: Boolean) {
    if (androidx.compose.foundation.layout.WindowInsets.isImeVisible) return
    val prefs = remember { vm.app.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE) }
    val key = if (edge) "ai_edge" else "ai_btn"
    var dx by remember(edge) { mutableStateOf(if (edge) 0f else prefs.getFloat(key + "_x", 0f)) }
    var dy by remember(edge) { mutableStateOf(prefs.getFloat(key + "_y", 0f)) }
    val drag = Modifier.offset { androidx.compose.ui.unit.IntOffset(dx.toInt(), dy.toInt()) }.pointerInput(edge) {
        detectDragGestures(onDragEnd = { prefs.edit().putFloat(key + "_x", dx).putFloat(key + "_y", dy).apply() }) { c, d ->
            c.consume()
            if (!edge) dx = (dx + d.x).coerceIn(0f, size.width * 12f)
            dy = if (edge) (dy + d.y).coerceIn(-size.height * 6f, size.height * 6f) else (dy + d.y).coerceIn(-size.height * 20f, 0f)
        }
    }
    if (edge) Surface(
        onClick = { vm.assistantOpen.value = true },
        modifier = modifier.then(drag).size(width = 11.dp, height = 56.dp),  // Narrower than the 16 dp beside a page, so it never sits on words.
        shape = androidx.compose.foundation.shape.RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f),
    ) {
        androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.AutoAwesome, "Assistant", Modifier.size(10.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else androidx.compose.material3.SmallFloatingActionButton(
        onClick = { vm.assistantOpen.value = true },
        modifier = modifier.then(drag),
        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
    ) { Icon(Icons.Outlined.AutoAwesome, "Assistant") }
}

/** An add-on over the whole of Focus. What it was showing is kept while it is away. */
@Composable
private fun AddOnLayer(vm: AppViewModel, nav: androidx.navigation.NavHostController, overlay: OverlayHost, open: AddOn?, pace: Float, timer: @Composable () -> Unit) {
    val kept = androidx.compose.runtime.saveable.rememberSaveableStateHolder(); val ms = (pace * 600).toInt()
    val projects by vm.projects.collectAsStateWithLifecycle()
    androidx.compose.animation.AnimatedContent(open, transitionSpec = { androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(ms / 2)) togetherWith androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(ms / 2)) }, label = "add-on") { a ->
        if (a != null) kept.SaveableStateProvider(a.id) {
            fun leave(route: String?, to: String? = null) { vm.run {
                vm.addOnProject.leave(a, to) { id -> kotlinx.coroutines.withTimeoutOrNull(2_000) { vm.activeProject.first { it?.id == id } } }
                route?.let { vm.appRoutes.tryEmit(it) }
            } }
            val pages = remember(a) { app.focusproject.addons.studyPages(a, vm, nav) }
            a.Screen(AddOn.Host(
                projects.filter { vm.addOnProject.open(it) && vm.addOnProject.owner(it.id) == null }.sortedBy { it.name.lowercase() },
                { id -> leave(Routes.HOME, id) }, { leave(Routes.PROJECTS) }, { leave(Routes.PROJECTS + "?create=1") }, pace, timer, pages, { leave(null) }, { overlay.pages.any { it.open } }))
        }
    }
}

@Composable
private fun RunningBar(onBreak: Boolean, vm: AppViewModel, onClick: () -> Unit) {
    Surface(color = if (onBreak) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (onBreak) Icons.Outlined.Coffee else Icons.Outlined.Timer, null)
            HGap(12)
            Text(if (onBreak) "On break. Tap to return to the timer." else "Focus session running. Tap to open.",
                style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private val addOnTabs = listOf(Routes.HOME, Routes.PLAN, Routes.NOTES, Routes.CARDS)
private fun addOnPage(route: String) = when (route) { Routes.HOME, Routes.PLAN -> "focus"; Routes.NOTES, Routes.CARDS -> "notes"; else -> null }

internal const val NO_PAGE = "That page is not there any more"

/**
 * Opens a page by its address. An address comes from outside too (a widget placed by an older version, a shortcut, a link
 * in a note), so one that leads nowhere says so (false) instead of closing the app.
 *
 * Another note, day or task gets a page of its own, even when the same kind of page is on top already: reusing that one
 * ("single top") would keep what it remembers, and so still show the first note. And an address that asks for something to
 * be done ([remade]) does it each time, also when its page is still open from the last time. With [keep], a form is open
 * on the page in front, perhaps half written: that page stays underneath, whatever comes.
 */
internal fun NavHostController.openPage(route: String, keep: Boolean = false): Boolean = try {
    val top = currentBackStackEntry; val old = remade(route)
    val here = top != null && (shows(route) || old.orEmpty().any { top.destination.route?.startsWith(it) == true })
    if (!here || keep && old != null) navigate(route) else if (old != null) navigate(route) { popUpTo(top!!.destination.id) { inclusive = true } }
    true
} catch (e: IllegalArgumentException) { android.util.Log.w("Focus", "No page for this address", e); false }

/** Whether the page in front is the one at this address. */
internal fun NavHostController.shows(route: String) = currentBackStackEntry?.let { e -> showsPage(e.destination.route, e.arguments, route) { e.destination.arguments[it]?.defaultValue?.toString() } } == true

/**
 * For addresses that are more than a place to come back to: the beginnings of the pages that make room for them (these save by
 * themselves). A page about a day may be showing another day by now: opened yesterday as "today", or moved there by hand, and what is
 * written next would land under the wrong date. Cards that are due, a blank note and a recording ("=1") are begun each time.
 * Not a new flashcard: that is saved by hand, so the one in front is still being written.
 */
private fun remade(route: String): List<String>? = when {
    route.startsWith("life/entry/") || route.startsWith("life/day/") -> listOf("life/entry/", "life/day/")
    route.startsWith("life/report") -> listOf("life/report")
    route.startsWith("study/") -> listOf("study/")
    route.startsWith("note/new") || route.startsWith("life/note/new") || ONCE.containsMatchIn(route) && !route.startsWith("card/") -> emptyList()
    else -> null
}
private val ONCE = Regex("[?&]\\w+=1(&|$)")

private val ARG = Regex("""\{(\w+)\}""")

/** Whether the page opened from [pattern] ("task/{id}?tab={tab}") with [args] is the one that [route] asks for; [usual] is what a part has when an address leaves it out. */
internal fun showsPage(pattern: String?, args: android.os.Bundle?, route: String, usual: (String) -> String? = { null }): Boolean {
    if (pattern == null) return false
    // With a scheme in front, so an id that holds a colon is not taken for one.
    fun page(s: String) = android.net.Uri.parse("page:/$s")
    val here = page(ARG.replace(pattern) { Regex.escapeReplacement(android.net.Uri.encode(args?.getString(it.groupValues[1]).orEmpty())) }); val to = page(route)
    return here.path == to.path && (here.queryParameterNames + to.queryParameterNames).all { here.getQueryParameter(it).orEmpty() == (to.getQueryParameter(it) ?: usual(it)).orEmpty() }
}

fun NavHostController.backOrHome() {
    if (!popBackStack()) navigate(Routes.HOME)
}
