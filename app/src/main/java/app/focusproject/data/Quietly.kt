package app.focusproject.data

import android.util.Log
import kotlin.coroutines.cancellation.CancellationException

/**
 * Runs [block] and gives null when it fails, with a line in the log. Unlike runCatching it lets a cancelled job end:
 * swallowing a cancellation makes a page that was left carry on with nothing, or show an error nobody caused.
 */
inline fun <T> quietly(what: String = "Focus", block: () -> T): T? = try { block() } catch (e: CancellationException) { throw e } catch (e: Throwable) { Log.w("Focus", what, e); null }
