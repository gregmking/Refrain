package com.gregmking.refrain.feature.stats

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime

@OptIn(ExperimentalCoroutinesApi::class)
class TodayTest {
    @Test fun emitsTheNewDateAfterMidnightWithoutDuplicates() = runTest {
        var now = ZonedDateTime.of(2026, 11, 30, 23, 58, 0, 0, ZoneOffset.UTC)
        val seen = mutableListOf<LocalDate>()
        val job = today(every = 60_000) { now }.onEach { seen += it }.launchIn(this)
        runCurrent()
        assertEquals(listOf(LocalDate.of(2026, 11, 30)), seen)

        now = now.plusMinutes(1) // 23:59, same day
        advanceTimeBy(60_001)
        assertEquals(listOf(LocalDate.of(2026, 11, 30)), seen)

        now = now.plusMinutes(1) // midnight: December, so the recap row turns on
        advanceTimeBy(60_000)
        assertEquals(listOf(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 1)), seen)
        job.cancel()
    }
}
