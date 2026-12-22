package app.rusreader.core

import kotlinx.serialization.json.JsonElement
import kotlin.math.floor

/** Rus Reader's own settings, shared by the website, the Kindle and the phone (Core.SETTINGS in rr_core.lua). */
class Setting(
    val group: String, val key: String, val label: String, val kind: Kind, val default: Any,
    val min: Int = 0, val max: Int = 0, val step: Int = 1, val choices: List<Pair<String, String>> = emptyList(), val help: String = "",
) {
    enum class Kind { INT, BOOL, CHOICE, TEXT }

    /** [v] as Rus Reader would store it, or null when it cannot be used. */
    fun clean(v: Any?): Any? = when (kind) {
        Kind.INT -> (v as? Number)?.toDouble().let { it ?: (v as? String)?.trim()?.toDoubleOrNull() }?.takeIf { it.isFinite() }?.let { floor(it + 0.5).coerceIn(min.toDouble(), max.toDouble()).toInt() }
        Kind.BOOL -> v as? Boolean
        Kind.CHOICE -> when { choices.any { it.first == v } -> v; key == "llmEffort" && v == "minimal" -> "none"; else -> null }
        Kind.TEXT -> (v as? String)?.trim()?.take(150)
    }

    fun read(e: JsonElement?): Any? = clean(when (kind) { Kind.INT -> e.num; Kind.BOOL -> e.bool; else -> e.str })

    fun show(v: Any?): String = when (kind) {
        Kind.BOOL -> if (v == true) "On" else "Off"
        Kind.CHOICE -> choices.firstOrNull { it.first == v }?.second ?: v.toString()
        Kind.TEXT -> (v as? String).orEmpty().ifBlank { "Any" }
        Kind.INT -> v.toString()
    }

    companion object {
        private val efforts = listOf("none" to "None", "low" to "Low", "medium" to "Medium", "high" to "High", "xhigh" to "Extra high", "max" to "Max")
        private fun int(g: String, k: String, l: String, min: Int, max: Int, step: Int, d: Int, help: String = "") = Setting(g, k, l, Kind.INT, d, min, max, step, help = help)
        private fun bool(g: String, k: String, l: String, d: Boolean, help: String = "") = Setting(g, k, l, Kind.BOOL, d, help = help)
        private fun choice(g: String, k: String, l: String, c: List<Pair<String, String>>, d: String, help: String = "") = Setting(g, k, l, Kind.CHOICE, d, choices = c, help = help)

        val all = listOf(
            int("story", "promptNewCount", "New words per story", 0, 20, 1, 5),
            int("story", "storyLengthWords", "Story length (words)", 50, 1500, 50, 250),
            Setting("story", "promptTopic", "Topic", Kind.TEXT, "", help = "Leave it empty for any topic."),
            choice("story", "llmEffort", "AI effort", efforts, "medium", "Higher costs more."),
            bool("story", "proofread", "Proofread each story", true),
            choice("story", "proofreadEffort", "Proofread effort", efforts, "medium"),
            int("reader", "readerBuffer", "Stories kept ready", 1, 10, 1, 4),
            int("reader", "readerTarget", "Known words a story needs (%)", 50, 100, 1, 95),
            bool("reader", "readerAutoKnown", "Turning the page makes untapped new words known", false, "Off: a word is known only when you mark it."),
            int("tuning", "promptKnownCount", "Known words sent with each story", 1, 200, 5, 35),
            int("tuning", "promptTargetPct", "New words in the text (%)", 1, 30, 1, 7),
            choice("tuning", "promptKnownMode", "Which known words", listOf("rotate" to "Rotate through all", "lowest" to "Least used first", "random" to "Random"), "rotate"),
            bool("tuning", "promptCaching", "Prompt caching (cheaper)", true),
            int("learning", "learningCap", "Words learning at once", 1, 500, 1, 10),
            int("learning", "gradReps", "Reviews before a word is known", 1, 50, 1, 3),
            int("learning", "vocabLimit", "Word list size (0 = all)", 0, 100000, 100, 1000),
        )
        val by = all.associateBy { it.key }
    }
}
