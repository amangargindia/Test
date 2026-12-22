package app.focusproject.data

import android.util.Log
import kotlinx.coroutines.TimeoutCancellationException
import kotlin.coroutines.cancellation.CancellationException

/**
 * Runs [block] and gives null when it fails, with a line in the log. Unlike runCatching it lets a cancelled job end:
 * swallowing a cancellation makes a page that was left carry on with nothing, or show an error nobody caused.
 */
inline fun <T> quietly(what: String = "Focus", block: () -> T): T? =
    try { block() } catch (e: Throwable) { if (e is CancellationException && e !is TimeoutCancellationException) throw e; Log.w("Focus", what, e); null }

/** A cancelled job ends here, rather than being told to the user as something that went wrong: the page it was for is gone. */
fun <T> Result<T>.unlessCancelled(): Result<T> { exceptionOrNull()?.let { if (it is CancellationException && it !is TimeoutCancellationException) throw it }; return this }
