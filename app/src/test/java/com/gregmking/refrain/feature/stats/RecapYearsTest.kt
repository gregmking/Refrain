package com.gregmking.refrain.feature.stats

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class RecapYearsTest {
    @Test fun theCurrentYearHasARecapOnlyFromDecember() {
        assertEquals(listOf(2026, 2025), recapYears(listOf(2025, 2026), LocalDate.of(2026, 12, 1)))
        assertEquals(listOf(2025), recapYears(listOf(2025, 2026), LocalDate.of(2026, 11, 30)))
    }

    @Test fun noListensNoRecaps() {
        assertEquals(emptyList<Int>(), recapYears(emptyList(), LocalDate.of(2026, 12, 18)))
        // Listening started this year, before December: nothing yet.
        assertEquals(emptyList<Int>(), recapYears(listOf(2026), LocalDate.of(2026, 6, 1)))
    }

    @Test fun omitsGapYearsWithNoPlays() {
        assertEquals(listOf(2026, 2023), recapYears(listOf(2023, 2026), LocalDate.of(2026, 12, 15)))
        assertEquals(listOf(2023), recapYears(listOf(2023, 2026), LocalDate.of(2026, 11, 30)))
    }
}
