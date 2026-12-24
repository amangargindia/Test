package app.rusreader.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.rusreader.core.*
import app.rusreader.data.Rus

/** One sitting of flashcards. A card answered Again comes back once at the end, as on the Kindle. */
class Sitting(private val rus: Rus, val title: String, words: List<String>, val story: Story? = null, val sorting: Boolean = false) {
    enum class Kind { REVIEW, NEW, WAITING }
    private class Step(val event: Event?, val lemma: String, val answer: String, val requeued: Boolean)

    var queue by mutableStateOf(words); private set
    var at by mutableIntStateOf(0); private set
    var shown by mutableStateOf(false)
    var total = words.size; private set
    private val again = HashSet<String>()
    private val steps = ArrayList<Step>()
    var last by mutableStateOf<Srs.Outcome?>(null); private set

    val word: String? get() = queue.getOrNull(at)
    val over get() = at >= queue.size
    fun kind(l: String): Kind = when { rus.core.card(l).reviewable -> Kind.REVIEW; rus.core.raw(l) == Status.QUEUED -> Kind.WAITING; else -> Kind.NEW }
    fun repeated(l: String) = l in again

    /** Coming back later: what was sorted elsewhere meanwhile is taken out of the rest, and new words come in. */
    fun refresh(words: List<String>) { val had = steps.map { it.lemma }.toSet(); queue = queue.take(at) + words.filter { it !in had }; total = queue.size; shown = false }

    fun answer(g: Grade) {
        val l = word ?: return
        val a = rus.change { review(l, g) }
        val back = g == Grade.AGAIN && again.add(l)
        last = a?.outcome
        step(Step(a?.event, l, g.key, back))
    }
    fun status(to: Status) { val l = word ?: return; last = null; step(Step(rus.change { setStatus(l, to, story) }, l, to.key, false)) }
    fun skip() { val l = word ?: return; last = null; step(Step(null, l, "skip", false)) }
    private fun step(s: Step) { steps += s; if (s.requeued) queue = queue + s.lemma; at++; shown = false }

    val canUndo get() = at > 0 && steps.lastOrNull()?.let { it.event == null || rus.canUndo(it.event) } == true
    fun undo() {
        val s = steps.lastOrNull() ?: return
        if (s.event != null && !rus.undo(s.event)) return
        steps.removeAt(steps.lastIndex)
        if (s.requeued) { queue = queue.dropLast(1); again.remove(s.lemma) }
        at--; shown = true; last = null
    }

    fun count(answer: String) = steps.count { it.answer == answer }
    val answered get() = steps.count { it.answer != "skip" }
    /** Words answered Again at least once, for the page at the end. */
    val hard: List<String> get() = steps.filter { it.answer == "again" }.map { it.lemma }.distinct()
    val learnedNow: List<String> get() = steps.map { it.lemma }.distinct().filter { l -> steps.any { it.lemma == l && it.event?.kind == "v" } && rus.core.card(l).let { it.status == "known" && it.reps == rus.core.needed && it.last == rus.today() } }
}
