package app.focusproject.life

import java.util.concurrent.ConcurrentHashMap

/**
 * Text patterns, each built once. What is typed is read again at every letter with dozens of them, and building one costs a
 * phone far more than using it. Only for patterns written in the code: one made from the user's own words would stay for good.
 */
internal object Patterns {
    private val exact = ConcurrentHashMap<String, Regex>()
    private val anyCase = ConcurrentHashMap<String, Regex>()
    fun of(pattern: String): Regex = exact.getOrPut(pattern) { Regex(pattern) }
    fun anyCase(pattern: String): Regex = anyCase.getOrPut(pattern) { Regex(pattern, RegexOption.IGNORE_CASE) }
}
