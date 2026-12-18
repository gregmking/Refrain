package com.gregmking.refrain.feature.stats

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class RecapYearsTest {
    private val zone = ZoneOffset.UTC
    private fun ms(y: Int, m: Int, d: Int) = LocalDateTime.of(y, m, d, 12, 0).toInstant(zone).toEpochMilli()

    @Test fun theCurrentYearHasARecapOnlyFromDecember() {
        assertEquals(listOf(2026, 2025), recapYears(ms(2025, 6, 1), LocalDate.of(2026, 12, 1), zone))
        assertEquals(listOf(2025), recapYears(ms(2025, 6, 1), LocalDate.of(2026, 11, 30), zone))
    }

    @Test fun noListensNoRecaps() {
        assertEquals(emptyList<Int>(), recapYears(null, LocalDate.of(2026, 12, 18), zone))
        // Listening started this year, before December: nothing yet.
        assertEquals(emptyList<Int>(), recapYears(ms(2026, 3, 1), LocalDate.of(2026, 6, 1), zone))
    }
}
