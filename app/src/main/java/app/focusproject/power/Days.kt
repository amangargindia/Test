package app.focusproject.power

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Today's date, and the next one once midnight has passed, for as long as somebody listens. */
fun days(): Flow<LocalDate> = flow {
    while (true) {
        val now = LocalDateTime.now(); emit(now.toLocalDate())
        // Looked at again every ten minutes: the clock or the time zone can be changed meanwhile.
        delay(ChronoUnit.MILLIS.between(now, now.toLocalDate().plusDays(1).atStartOfDay()).coerceIn(1_000L, 600_000L))
    }
}.distinctUntilChanged()
