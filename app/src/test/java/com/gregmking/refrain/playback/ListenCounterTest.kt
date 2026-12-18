package com.gregmking.refrain.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenCounterTest {
    private val counter = ListenCounter().apply { begin(7) }

    @Test fun countsOnceAfterThirtySecondsOfPlaying() {
        repeat(14) { assertFalse(counter.add(2_000, 240_000)) }
        assertTrue(counter.add(2_000, 240_000))
        assertFalse(counter.add(2_000, 240_000))
        assertTrue(counter.counted)
        assertEquals(32_000, counter.playedMs)
    }

    @Test fun shortSongCountsAtHalfItsLength() {
        assertFalse(counter.add(9_000, 20_000))
        assertTrue(counter.add(1_000, 20_000))
    }

    @Test fun unknownLengthKeepsTimingWithoutCounting() {
        assertFalse(counter.add(60_000, 0))
        assertEquals(60_000, counter.playedMs)
        // Once the length is known, the time already played counts.
        assertTrue(counter.add(1, 200_000))
    }

    @Test fun beginStartsANewListen() {
        counter.add(40_000, 200_000)
        counter.begin(7)
        assertFalse(counter.counted)
        assertEquals(0, counter.playedMs)
        assertFalse(counter.add(10_000, 200_000))
    }

    @Test fun nothingIsTimedBetweenSongs() {
        counter.begin(null)
        assertFalse(counter.add(60_000, 200_000))
        assertEquals(0, counter.playedMs)
    }
}
