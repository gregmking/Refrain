package com.gregmking.refrain.feature.stats

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * Today's date, and again whenever it changes, so what depends on it (the recap row, which years
 * have a recap) moves on at midnight without waiting for a listen. Checks each [every] ms rather
 * than sleeping until midnight: delays don't run while the phone sleeps, and the zone can change.
 */
internal fun today(
    every: Long = 60_000,
    now: () -> ZonedDateTime = { ZonedDateTime.now() },
): Flow<LocalDate> = flow {
    while (true) {
        emit(now().toLocalDate())
        delay(every)
    }
}.distinctUntilChanged()
