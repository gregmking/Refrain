package com.gregmking.refrain.library

import com.gregmking.refrain.library.db.ListenTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class ListeningStatsTest {
    private val zone: ZoneId = ZoneOffset.ofHours(-5)

    private fun at(y: Int, m: Int, d: Int, h: Int, ms: Long = 60_000) =
        ListenTime(LocalDateTime.of(y, m, d, h, 0).atZone(zone).toInstant().toEpochMilli(), ms)

    @Test fun bucketsByLocalHourWeekdayAndMonth() {
        // 2026-12-14 is a Monday.
        val p = ListenPatterns.of(listOf(at(2026, 12, 14, 22), at(2026, 12, 14, 22, 120_000), at(2026, 3, 7, 8)), zone)
        assertEquals(180_000L, p.byHour[22])
        assertEquals(60_000L, p.byHour[8])
        assertEquals(180_000L, p.byWeekday[0])
        assertEquals(60_000L, p.byWeekday[DayOfWeek.SATURDAY.value - 1])
        assertEquals(180_000L, p.byMonth[11])
        assertEquals(22, p.peakHour)
        assertEquals(12, p.peakMonth)
        assertEquals(LocalDate.of(2026, 12, 14), p.busiestDay)
        assertEquals(2, p.activeDays)
    }

    @Test fun longestStreakCountsDaysInARow() {
        val days = listOf(1, 2, 3, 5, 6, 10).map { at(2026, 1, it, 12) }
        assertEquals(3, ListenPatterns.of(days, zone).longestStreak)
        // Across a month's end, and two listens in a day count once.
        val turn = listOf(at(2026, 1, 31, 9), at(2026, 1, 31, 20), at(2026, 2, 1, 9))
        assertEquals(2, ListenPatterns.of(turn, zone).longestStreak)
    }

    @Test fun nothingPlayedHasNoPeaks() {
        val p = ListenPatterns.of(emptyList(), zone)
        assertNull(p.peakHour)
        assertNull(p.peakMonth)
        assertNull(p.busiestDay)
        assertEquals(0, p.longestStreak)
    }

    @Test fun calendarRangesStartWhereTheCalendarSays() {
        val now = LocalDateTime.of(2026, 12, 18, 9, 30).atZone(zone) // a Friday
        fun start(period: StatsPeriod, firstDay: DayOfWeek = DayOfWeek.MONDAY) =
            java.time.Instant.ofEpochMilli(StatsRange.of(period, now, firstDay).from).atZone(zone).toLocalDateTime()
        assertEquals(LocalDateTime.of(2026, 12, 14, 0, 0), start(StatsPeriod.Week))
        assertEquals(LocalDateTime.of(2026, 12, 13, 0, 0), start(StatsPeriod.Week, DayOfWeek.SUNDAY))
        assertEquals(LocalDateTime.of(2026, 12, 1, 0, 0), start(StatsPeriod.Month))
        assertEquals(LocalDateTime.of(2026, 1, 1, 0, 0), start(StatsPeriod.Year))
        assertEquals(0L, StatsRange.of(StatsPeriod.AllTime, now, DayOfWeek.MONDAY).from)
    }

    @Test fun aYearRunsFromNewYearToNewYear() {
        val r = StatsRange.year(2026, zone)
        assertEquals(LocalDateTime.of(2026, 1, 1, 0, 0).atZone(zone).toInstant().toEpochMilli(), r.from)
        assertEquals(LocalDateTime.of(2027, 1, 1, 0, 0).atZone(zone).toInstant().toEpochMilli(), r.to)
    }

    @Test fun playedMinutesRoundsAndNeverShowsZeroOnceTimeIsRecorded() {
        assertEquals(0L, playedMinutes(0))
        assertEquals(1L, playedMinutes(15_000))
        assertEquals(1L, playedMinutes(30_000))
        assertEquals(1L, playedMinutes(59_999))
        assertEquals(1L, playedMinutes(89_999))
        assertEquals(2L, playedMinutes(90_000))
    }
}
