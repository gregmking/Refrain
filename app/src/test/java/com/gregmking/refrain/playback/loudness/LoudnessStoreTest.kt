package com.gregmking.refrain.playback.loudness

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LoudnessStoreTest {
    @Test fun `reads a measurement line`() {
        val (id, entry) = LoudnessStore.parseMeasurement("42\t1000\t-14.5\t-0.3")!!
        assertEquals("42", id)
        assertEquals(1000L, entry.first)
        assertEquals(Loudness(-14.5, -0.3), entry.second)
    }

    @Test fun `skips a torn or damaged line instead of failing`() {
        assertNull(LoudnessStore.parseMeasurement("42\t1000\t-14."))
        assertNull(LoudnessStore.parseMeasurement("42\t10x0\t-14.5\t-0.3"))
        assertNull(LoudnessStore.parseMeasurement("42\t1000\tNaN\t-0.3"))
        assertNull(LoudnessStore.parseMeasurement(""))
    }

    @Test fun `ReplayGain lines keep missing values as unknown`() {
        val (_, entry) = LoudnessStore.parseTags("7\t500\t-3.2\t\t\t")!!
        assertEquals(ReplayGain(-3.2, null, null, null), entry.second)
        assertNull(LoudnessStore.parseTags("7\tbad\t-3.2\t\t\t"))
    }
}
