package app.focusproject.addons

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import app.focusproject.FocusApp
import app.focusproject.MainActivity
import app.focusproject.R
import app.focusproject.data.Project
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * A project with an interface and data of its own. It stands in the project switcher beside the others and lies over
 * Focus while it is open. Focus knows add-ons only through [AddOns.all]: with an add-on's line taken out of that list
 * and its folder deleted, everything here still works, and its files stay on the phone untouched.
 */
interface AddOn {
    val id: String
    val name: String
    val line: String
    val color: Color
    /** Open now; remembered, so Focus starts where it was left. */
    val open: StateFlow<Boolean>
    /** Once, when the app starts. Nothing slow: Android starts the app for every widget and alarm. */
    fun start(app: FocusApp)
    /** Opens it, at [page] if one is named. */
    fun show(page: String? = null)
    fun hide()
    /** Its folders that belong in a backup, by the name they get there. */
    fun files(context: Context): Map<String, File>
    /** Around a restore of [files]. */
    suspend fun beforeRestore() {}
    suspend fun afterRestore() {}

    /** The line under its name: what waits there now, once that is known. */
    @Composable fun status(): String = line
    /** What it can do with text shared to Focus, or null. [page] is asked for only when it is chosen. */
    class Offer(val title: String, val detail: String, val page: () -> String)
    fun offer(text: String, subject: String): Offer? = null
    /** Its pages in the menu of a long press on the app's icon, with their names. */
    val shortcuts: List<Pair<String, String>> get() = emptyList()
    val icon: Int get() = R.mipmap.ic_launcher

    /** What it needs from Focus while it is on screen. */
    class Host(
        val projects: List<Project>, val openProject: (String) -> Unit, val allProjects: () -> Unit, val newProject: () -> Unit,
        /** How long movements last, 0 for none. */
        val pace: Float,
        /** The bar of a running focus session, or nothing. */
        val timer: @Composable () -> Unit,
        /** Pages of Focus for its own tabs, about its own project (see [AddOnProject]). */
        val pages: List<Page>,
        /** Back to Focus, where it was. */
        val leave: () -> Unit,
        /** A form of Focus lies over it, and Back belongs to that. */
        val covered: () -> Boolean,
    )
    class Page(val id: String, val name: String, val icon: ImageVector, val iconOn: ImageVector, val content: @Composable () -> Unit)
    @Composable fun Screen(host: Host)
}

object AddOns {
    /** To take one out, delete its line here; see "Taking it out" in docs/RUSSIAN_PROJECT.md. */
    val all: List<AddOn> = listOf(RussianAddOn)

    const val ROUTE = "addon/"
    fun route(id: String, page: String) = "$ROUTE$id/$page"
    /** Opens what [route] names. False when it is not an add-on's, or that add-on is gone. */
    fun follow(route: String): Boolean {
        val (id, page) = route.removePrefix(ROUTE).let { it.substringBefore('/') to it.substringAfter('/', "") }
        show(all.firstOrNull { it.id == id } ?: return false, page.ifEmpty { null }); return true
    }
    fun show(a: AddOn, page: String? = null) { all.forEach { if (it !== a) it.hide() }; a.show(page); shown.value++ }
    /** Counts the openings: closed and opened again within a moment looks like never closed otherwise. */
    val shown = MutableStateFlow(0)
    fun hide() = all.forEach { it.hide() }

    /** Also takes away those of an add-on that is gone. */
    fun pin(c: Context) = runCatching { ShortcutManagerCompat.setDynamicShortcuts(c, all.flatMap { a -> a.shortcuts.map { (page, label) -> val r = route(a.id, page)
        ShortcutInfoCompat.Builder(c, r).setShortLabel(label).setIcon(IconCompat.createWithResource(c, a.icon)).setIntent(Intent(Intent.ACTION_VIEW, null, c, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, r)).build() } }) }

    fun files(context: Context): Map<String, File> = all.fold(emptyMap()) { m, a -> m + a.files(context) }
    suspend fun <T> restoring(work: suspend () -> T): T {
        all.forEach { a -> runCatching { a.beforeRestore() } }
        try { return work() } finally { all.forEach { a -> runCatching { a.afterRestore() } } }
    }
}
