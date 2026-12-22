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

    fun ask(question: String, notes: Boolean) {
        val q = question.trim(); if (busy || q.isEmpty()) return
        val earlier = said.mapNotNull { (a, b) -> b?.let { a to it.text } }
        said += q to null; val at = said.size - 1
        app.appScope.launch(Dispatchers.Main) {
            var why = "No answer came back"
            val a = quietly("Ask") { try { app.lifeIndex.ask(q, earlier, notes) } catch (e: java.io.IOException) { why = e.message ?: why; null } } ?: LifeIndex.Answer(why, emptyList(), null)
            if (said.getOrNull(at)?.let { it.first == q && it.second == null } == true) said[at] = q to a
        }
    }

    fun clear() { if (!busy) said.clear() }
}
