package app.focusproject.addons

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import app.focusproject.FocusApp
import app.focusproject.MainActivity
import app.focusproject.power.Changes
import app.rusreader.R as RussianR
import app.rusreader.core.Ru
import app.rusreader.data.Rus
import app.rusreader.ui.Links
import app.rusreader.ui.RussianApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/** Rus Reader as the project "Russian". All of it is in the module `:russian`; this file is the only place that knows both. */
@SuppressLint("StaticFieldLeak")
object RussianAddOn : AddOn {
    override val id = "russian"
    override val name = "Russian"
    override val line = "Stories, words and cards"
    override val color = Color(0xFF1C3FAA)
    override val open = MutableStateFlow(false)
    private lateinit var app: FocusApp

    override fun start(app: FocusApp) {
        this.app = app
        Rus.install(
            givenKey = { app.cloud.token.ifBlank { null } },
            open = { c, page -> Intent(c, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, AddOns.route(id, page)) },
            // The backup looks for news before it runs.
            saved = { app.changes.mark(Changes.NOTES) },
        )
        open.value = Rus.wasOpen(app)
    }
    override fun show(page: String?) { if (page != null) Rus.get(app).asked.value = page; set(true) }
    override fun hide() { if (open.value) set(false) }
    private fun set(on: Boolean) { open.value = on; Rus.get(app).look.showing = on }

    override val shortcuts = listOf("cards" to "Russian cards", "read" to "Read Russian")
    override val icon = RussianR.drawable.rr_shortcut
    /** With nothing on the phone yet there is nothing to count, and it is not started. */
    @Composable override fun status(): String {
        val c = LocalContext.current; val r = remember { if (Rus.running != null || used(c)) Rus.get(c) else null } ?: return line
        val ready by r.ready.collectAsState(); val tick by r.tick.collectAsState()
        return remember(ready, tick) { if (ready) r.waiting() else "" }.ifEmpty { line }
    }
    override fun offer(text: String, subject: String): AddOn.Offer? = if (!Ru.speaks(text)) null else {
        val one = Ru.tokenize(text).size == 1
        AddOn.Offer(if (one) "Look it up in Russian" else "Read it in Russian", if (one) "Its meaning, forms and your stories with it" else "Every word can be tapped, as in a story") { Rus.get(app).take(text, subject).orEmpty() }
    }
    private fun used(c: Context) = files(c).values.any { !it.list().isNullOrEmpty() }

    override fun files(context: Context) = mapOf("russian" to File(context.filesDir, "russian/keep"))
    /** What is here has to be in memory before a backup's files are laid over it. With nothing here there is nothing to lose: the files are read when it is first opened. */
    override suspend fun beforeRestore() { if (Rus.running != null || used(app)) withTimeoutOrNull(WAIT) { Rus.get(app).awaitReady() } }
    override suspend fun afterRestore() { Rus.running?.let { r -> withTimeoutOrNull(WAIT) { r.takeBack() } } }
    private const val WAIT = 20_000L

    @Composable override fun Screen(host: AddOn.Host) {
        RussianApp(Rus.get(LocalContext.current), Links(host.projects.map { Links.Project(it.id, it.name) }, host.openProject, host.allProjects, host.newProject, host.timer,
            host.pages.map { Links.Extra(it.id, it.name, it.icon, it.iconOn, it.content) }, host.covered), host.pace, host.leave)
    }
}
