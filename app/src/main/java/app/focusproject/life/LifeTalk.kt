package app.focusproject.life

import androidx.compose.runtime.mutableStateListOf
import app.focusproject.FocusApp
import app.focusproject.data.quietly
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * The conversation on the Ask page. It belongs to the app and not to the page: opening a source and coming back finds it
 * as it was, and an answer arrives even when the page was left while it was being written.
 */
class LifeTalk(private val app: FocusApp) {
    /** Questions with their answers; no answer yet means it is being written. */
    val said = mutableStateListOf<Pair<String, LifeIndex.Answer?>>()
    val busy get() = said.lastOrNull()?.let { it.second == null } ?: false

    /** The notebook the talk is about, or none for all of Life. Another one begins a new talk. */
    var book: String? = null; private set
    fun about(id: String?) { if (id != book && !busy) { said.clear(); book = id } }

    /** [within]: the notes to answer from, when the talk is about one notebook. */
    fun ask(question: String, notes: Boolean, within: Set<String>? = null) {
        val q = question.trim(); if (busy || q.isEmpty()) return
        val earlier = said.mapNotNull { (a, b) -> b?.let { a to it.text } }
        said += q to null; val at = said.size - 1
        app.appScope.launch(Dispatchers.Main) {
            var why = "No answer came back"
            val a = quietly("Ask") { try { app.lifeIndex.ask(q, earlier, notes, within) } catch (e: java.io.IOException) { why = e.message ?: why; null } } ?: LifeIndex.Answer(why, emptyList(), null)
            if (said.getOrNull(at)?.let { it.first == q && it.second == null } == true) said[at] = q to a
        }
    }

    fun clear() { if (!busy) said.clear() }
}
