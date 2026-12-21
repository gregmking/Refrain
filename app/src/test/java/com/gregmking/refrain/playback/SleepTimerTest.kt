package com.gregmking.refrain.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerTest {
    private val now = 1_000_000L

    @Test fun `timed timer can be extended by 5 and 15 minutes`() {
        val started = SleepTimer.OFF.next(15, now)
        assertEquals(now + 15 * 60_000L, started.endsAt)
        assertTrue(started.on)

        val plusFive = started.next(SleepArgs.EXTEND_FIVE, now + 60_000L)
        assertEquals(now + 20 * 60_000L, plusFive.endsAt)

        val plusFifteen = plusFive.next(SleepArgs.EXTEND_FIFTEEN, now + 120_000L)
        assertEquals(now + 35 * 60_000L, plusFifteen.endsAt)
    }

    @Test fun `extending an already-expired deadline counts from now`() {
        val expired = SleepTimer(endsAt = now - 10_000L)
        val extended = expired.next(SleepArgs.EXTEND_FIVE, now)
        assertEquals(now + 5 * 60_000L, extended.endsAt)
    }

    @Test fun `end of song and off replace countdown`() {
        val active = SleepTimer.OFF.next(30, now)
        val endOfSong = active.next(SleepArgs.END_OF_SONG, now)
        assertTrue(endOfSong.endOfSong)
        assertEquals(0L, endOfSong.endsAt)

        val off = endOfSong.next(SleepArgs.OFF, now)
        assertFalse(off.on)
    }
}
