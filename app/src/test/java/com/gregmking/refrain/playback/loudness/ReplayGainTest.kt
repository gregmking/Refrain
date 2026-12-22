package com.gregmking.refrain.playback.loudness

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayGainTest {
    @Test
    fun parse_readsTheUsualSpellings() {
        val rg = ReplayGain.parse(
            listOf(
                "replaygain_track_gain" to "-6.48 dB",
                "REPLAYGAIN_TRACK_PEAK" to "0.988",
                "ReplayGain_Album_Gain" to "+1,5 dB",
                "REPLAYGAIN_ALBUM_PEAK" to "nonsense",
                "TITLE" to "Song",
            ),
        )
        assertEquals(ReplayGain(-6.48, 0.988, 1.5, null), rg)
    }

    @Test
    fun parse_opusR128_isShiftedToReplayGainsReference() {
        // -512/256 = -2 dB to -23 LUFS, which is +3 dB to -18 LUFS.
        assertEquals(3.0, ReplayGain.parse(listOf("R128_TRACK_GAIN" to "-512")).trackGain!!, 1e-9)
    }

    @Test
    fun parse_nothingUseful_isEmpty() {
        assertTrue(ReplayGain.parse(listOf("ARTIST" to "x")).isEmpty)
    }

    @Test
    fun gain_aimsAtRefrainsTarget_andRespectsThePeak() {
        // -18 → -16 LUFS is 2 dB louder than the tag says.
        assertEquals(-4.0, ReplayGain(trackGain = -6.0).gainDb(album = false)!!, 1e-9)
        // +5 dB would push a 0.9 peak past -1 dBFS; it stops at about +0.08 dB.
        assertEquals(-1.0 - 20 * kotlin.math.log10(0.9), ReplayGain(trackGain = 3.0, trackPeak = 0.9).gainDb(false)!!, 1e-9)
    }

    @Test
    fun gain_usesAlbumValuesOnlyInAlbumMode_andFallsBack() {
        val rg = ReplayGain(trackGain = -8.0, albumGain = -6.0)
        assertEquals(-6.0, rg.gainDb(album = false)!!, 1e-9)
        assertEquals(-4.0, rg.gainDb(album = true)!!, 1e-9)
        assertEquals(-4.0, ReplayGain(albumGain = -6.0).gainDb(album = false)!!, 1e-9)
        assertEquals(-6.0, ReplayGain(trackGain = -8.0).gainDb(album = true)!!, 1e-9)
        assertNull(ReplayGain().gainDb(false))
    }

    @Test
    fun gain_neverRaisesASongWithNoKnownPeak() {
        // An Opus file's R128 gain asks for +6 dB here, but with no peak it could clip: stays at 0.
        assertEquals(0.0, ReplayGain(trackGain = 1.0).gainDb(album = false)!!, 1e-9)
        assertEquals(-4.0, ReplayGain(trackGain = -6.0).gainDb(album = false)!!, 1e-9)
    }

    @Test
    fun gain_trackModeFallingBackToAlbumGain_usesAlbumPeak() {
        // albumPeak 0.5 has ~5.02 dB of headroom below -1 dBFS; +3 dB + 2 dB target shift = +5 dB fits.
        val expected = (-1.0 - 20 * kotlin.math.log10(0.5)).coerceAtMost(5.0)
        assertEquals(expected, ReplayGain(albumGain = 3.0, albumPeak = 0.5).gainDb(album = false)!!, 1e-9)
    }
}
