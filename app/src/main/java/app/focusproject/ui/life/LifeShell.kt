package app.focusproject.ui.life

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.focusproject.life.LifeLogic
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.ConfirmDelete
import app.focusproject.ui.LocalOpenPerson

/** Moves around inside Life, back to the main app, and out. */
class LifeNav(val nav: NavHostController, val openMain: (String) -> Unit, val close: () -> Unit) {
    fun go(route: String) { nav.navigate(route) { launchSingleTop = true } }
    fun back() { if (!nav.popBackStack()) close() }
    /** Goes to one of the five main pages; back from it leads to Today. */
    fun section(route: String) {
        if (route == "life") { if (!nav.popBackStack("life", false)) go("life") }
        else nav.navigate(route) { popUpTo("life") { saveState = true }; launchSingleTop = true; restoreState = true }
    }
    fun day(day: Long, tab: String = "") = go("life/day/$day?tab=" + android.net.Uri.encode(tab))
    fun person(id: String) = go("life/person/$id")
    fun tx(id: String? = null, kind: String = "", day: Long? = null, wallet: String? = null, person: String? = null) = go("life/tx?id=${id.orEmpty()}&kind=$kind&day=${day ?: ""}&wallet=${wallet.orEmpty()}&person=${android.net.Uri.encode(person.orEmpty())}")
    fun edit(id: String) = go("life/edit?id=$id")
    fun create(kind: String, day: Long? = null, minute: Int? = null, ref: String? = null, tag: String? = null, text: String? = null) =
        go("life/edit?kind=$kind&day=${day ?: ""}&minute=${minute ?: ""}&ref=${ref.orEmpty()}&tag=${android.net.Uri.encode(tag.orEmpty())}&text=${android.net.Uri.encode(text.orEmpty())}")
}

private val mainPages = listOf("life" to Sec.TODAY, "life/journal" to Sec.JOURNAL, "life/money" to Sec.MONEY, "life/habits" to Sec.HABITS, "life/calendar" to Sec.CALENDAR)

/**
 * Life as a layer over the app: it slides up over whatever is on screen, has its own pages, and when it closes the
 * screen under it is exactly as it was.
 */
@Composable
fun LifeLayer(vm: AppViewModel, request: AppViewModel.LifeRequest?, snackbar: SnackbarHostState, openMain: (String) -> Unit) {
    val m = motion()
    AnimatedVisibility(request != null, enter = if (m == 0f) EnterTransition.None else slideInVertically(tween((380 * m).toInt(), easing = FastOutSlowInEasing)) { it } + fadeIn(tween((200 * m).toInt())),
        exit = if (m == 0f) ExitTransition.None else slideOutVertically(tween((300 * m).toInt(), easing = FastOutSlowInEasing)) { it } + fadeOut(tween((300 * m).toInt()))) {
        val nav = rememberNavController()
        val ln = remember(nav) { LifeNav(nav, openMain) { vm.closeLife() } }
        BackHandler { ln.back() }
        LaunchedEffect(request?.at) { request?.route?.takeIf { it != "life" }?.let { r -> if (mainPages.any { it.first == r.substringBefore('?') }) ln.section(r) else ln.go(r) } }
        LaunchedEffect(Unit) { vm.run { vm.app.life.seedMoney(); vm.app.life.rollSubscriptions() } }
        val entry by nav.currentBackStackEntryAsState()
        val route = entry?.destination?.route?.substringBefore('?')
        CompositionLocalProvider(LocalOpenPerson provides { ln.person(it) }) {
            Box(Modifier.fillMaxSize()) {
                LifePages(vm, ln, m)
                Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                    SnackbarHost(snackbar)
                    AnimatedVisibility(mainPages.any { it.first == route }, enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) { LifeBar(route) { ln.section(it) } }
                }
            }
        }
    }
}

/** The five pages of Life. The open one shows its name in its colour. */
@Composable
private fun LifeBar(route: String?, onOpen: (String) -> Unit) {
    Surface(Modifier.navigationBarsPadding().padding(bottom = 10.dp).shadow(10.dp, CircleShape), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            mainPages.forEach { (r, s) ->
                val on = r == route; val c = s.color()
                Row(Modifier.press(label = s.label) { onOpen(r) }.heightIn(min = 48.dp).clip(CircleShape).background(if (on) c else Color.Transparent).padding(horizontal = if (on) 16.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(s.icon, if (on) null else s.label, Modifier.size(22.dp), tint = if (on) onColor(c) else MaterialTheme.colorScheme.onSurfaceVariant)
                    AnimatedVisibility(on, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) { Text(s.label, Modifier.padding(start = 8.dp), color = onColor(c), style = MaterialTheme.typography.labelLarge, maxLines = 1) }
                }
            }
        }
    }
}

private fun NavBackStackEntry.s(k: String): String = arguments?.getString(k).orEmpty()
private fun args(vararg names: String) = names.map { navArgument(it) { defaultValue = "" } }

@Composable
private fun LifePages(vm: AppViewModel, ln: LifeNav, m: Float) {
    val t = (260 * m).toInt()
    NavHost(ln.nav, "life", Modifier.fillMaxSize(),
        enterTransition = { if (t == 0) EnterTransition.None else fadeIn(tween(t)) + slideInVertically(tween(t, easing = FastOutSlowInEasing)) { it / 24 } },
        exitTransition = { if (t == 0) ExitTransition.None else fadeOut(tween(t / 2)) },
        popEnterTransition = { if (t == 0) EnterTransition.None else fadeIn(tween(t)) },
        popExitTransition = { if (t == 0) ExitTransition.None else fadeOut(tween(t / 2)) + slideOutVertically(tween(t)) { it / 24 } }) {
        composable("life") { LifeHome(vm, ln) }
        composable("life/journal?tab={tab}", args("tab")) { JournalPage(vm, ln, it.s("tab")) }
        composable("life/day/{day}?tab={tab}&entry={entry}", args("tab", "entry")) { DayPage(vm, ln, it.s("day").toLongOrNull() ?: LifeLogic.today(), it.s("tab"), it.s("entry").ifBlank { null }) }
        composable("life/person/{id}") { PersonPage(vm, ln, it.s("id")) }
        composable("life/money?tab={tab}", args("tab")) { MoneyPage(vm, ln, it.s("tab")) }
        composable("life/tx?id={id}&kind={kind}&day={day}&wallet={wallet}&person={person}", args("id", "kind", "day", "wallet", "person")) { TxPage(vm, ln, it.s("id").ifBlank { null }, it.s("kind"), it.s("day").toLongOrNull(), it.s("wallet").ifBlank { null }, it.s("person")) }
        composable("life/habits?tab={tab}", args("tab")) { HabitsPage(vm, ln, it.s("tab")) }
        composable("life/tracker/{id}") { TrackerPage(vm, ln, it.s("id")) }
        composable("life/war/{id}") { WarPage(vm, ln, it.s("id")) }
        composable("life/calendar?mode={mode}&day={day}", args("mode", "day")) { CalendarPage(vm, ln, it.s("mode"), it.s("day").toLongOrNull()) }
        composable("life/edit?id={id}&kind={kind}&day={day}&minute={minute}&ref={ref}&tag={tag}&text={text}", args("id", "kind", "day", "minute", "ref", "tag", "text")) {
            EditPage(vm, ln, it.s("id").ifBlank { null }, it.s("kind"), it.s("day").toLongOrNull(), it.s("minute").toIntOrNull(), it.s("ref").ifBlank { null }, it.s("tag").ifBlank { null }, it.s("text"))
        }
        composable("life/ask?q={q}", args("q")) { AskPage(vm, ln, it.s("q")) }
        composable("life/report?kind={kind}&day={day}", args("kind", "day")) { ReportPage(vm, ln, it.s("kind").ifBlank { "DAY" }, it.s("day").toLongOrNull() ?: LifeLogic.today()) }
        composable("life/capture?text={text}", args("text")) { CapturePage(vm, ln, it.s("text")) }
        composable("life/vault") { VaultPage(vm, ln) }
    }
}

// ---------------------------------------------------------------------------------------------------------------- page frames

/** The top of a page: where you came from on the left, the name, and its buttons. */
@Composable
fun PageTop(title: String, ln: LifeNav, root: Boolean = false, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 2.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        if (root) IconButton(onClick = ln.close) { Icon(Icons.Outlined.KeyboardArrowDown, "Close Life", Modifier.size(30.dp)) }
        else IconButton(onClick = { ln.back() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(title, style = if (root && subtitle == null) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        actions()
    }
}

/** A page in its section's colours. [header] stays put above the scrolling [content]. */
@Composable
fun LifePage(sec: Sec, title: String, ln: LifeNav, root: Boolean = false, subtitle: String? = null, state: LazyListState = rememberLazyListState(), actions: @Composable RowScope.() -> Unit = {},
             add: Pair<String, () -> Unit>? = null, header: @Composable () -> Unit = {}, content: LazyListScope.() -> Unit) {
    LifeTheme(sec) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize()) {
                    PageTop(title, ln, root, subtitle, actions)
                    header()
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(), state, contentPadding = PaddingValues(top = 4.dp, bottom = 150.dp), content = content)
                }
                if (add != null) AddButton(add.first, Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 18.dp, bottom = if (root) 84.dp else 20.dp), add.second)
            }
        }
    }
}

@Composable
fun AddButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme.primary
    Row(modifier.press(label = label) { onClick() }.shadow(8.dp, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp)).background(c).heightIn(min = 56.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(AddIcon, null, tint = MaterialTheme.colorScheme.onPrimary); Spacer(Modifier.width(8.dp)); Text(label, color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelLarge)
    }
}
private val AddIcon: ImageVector get() = androidx.compose.material.icons.Icons.Outlined.Add

/** A full-screen form: close on the left, delete and Save on the right, and room to work in. */
@Composable
fun FormPage(sec: Sec, title: String, ln: LifeNav, canSave: Boolean, onSave: suspend () -> Unit, vm: AppViewModel, deleteWhat: String? = null, deleteDetail: String? = null, onDelete: (suspend () -> Unit)? = null, bottom: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    var asking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    LifeTheme(sec) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxSize().imePadding()) {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(4.dp, 6.dp, 14.dp, 4.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { ln.back() }) { Icon(Icons.Outlined.Close, "Close without saving") }
                    Text(title, Modifier.weight(1f).padding(start = 4.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (onDelete != null) IconButton(onClick = { asking = true }) { Icon(Icons.Outlined.Delete, "Delete") }
                    Button(enabled = canSave && !busy, onClick = { busy = true; vm.run { try { onSave(); ln.back() } finally { busy = false } } }) { Text("Save") }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { content(); Spacer(Modifier.height(24.dp)) }
                bottom()
            }
        }
    }
    if (asking && onDelete != null) ConfirmDelete(deleteWhat ?: "this", deleteDetail, onDismiss = { asking = false }) { vm.run { onDelete(); ln.back() } }
}

/** A sheet from the bottom, for one quick thing. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LifeSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold); content()
        }
    }
}
