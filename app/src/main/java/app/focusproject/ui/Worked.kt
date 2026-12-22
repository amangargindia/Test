package app.focusproject.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import app.focusproject.data.quietly
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Something worked out from [keys], away from the main thread, so a page with years behind it opens and scrolls without
 * a pause. While it is worked out again after a change the last result stays on screen; [initial] is only seen once.
 */
@Composable
fun <T> rememberWorked(initial: T, vararg keys: Any?, work: suspend () -> T): State<T> =
    produceState(initial, *keys) { quietly("working out a page") { withContext(Dispatchers.Default) { work() } }?.let { value = it } }
