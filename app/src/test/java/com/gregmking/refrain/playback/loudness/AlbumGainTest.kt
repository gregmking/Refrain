package com.gregmking.refrain.playback.loudness

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.log10

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AlbumGainTest {
    private lateinit var store: LoudnessStore

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.filesDir.listFiles()?.forEach { it.delete() }
        store = LoudnessStore(context)
        runBlocking { store.load() }
    }

    private fun db(gain: Float) = 20 * log10(gain.toDouble())

    @Test fun `equal songs combine to the same loudness`() {
        val l = Loudness(-12.0, -2.0)
        assertEquals(-12.0, Loudness.combined(listOf(l to 1_000L, l to 5_000L))!!.lufs, 1e-9)
    }

    @Test fun `songs combine by energy, weighted by length, with the loudest peak`() {
        val combined = Loudness.combined(listOf(Loudness(-10.0, -3.0) to 3_000L, Loudness(-20.0, -1.5) to 1_000L))!!
        assertEquals(10 * log10((3 * 0.1 + 1 * 0.01) / 4), combined.lufs, 1e-9)
        assertEquals(-1.5, combined.peakDb, 1e-9)
    }

    @Test fun `an unknown length weighs every song the same`() {
        val combined = Loudness.combined(listOf(Loudness(-10.0, -3.0) to 3_000L, Loudness(-20.0, -3.0) to null))!!
        assertEquals(10 * log10((0.1 + 0.01) / 2), combined.lufs, 1e-9)
        assertNull(Loudness.combined(emptyList()))
    }

    @Test fun `an album in order plays at one gain once all its songs are measured`() {
        val quiet = Loudness(-22.0, -12.0)
        val loud = Loudness(-12.0, -2.0)
        store.put("1", 100, quiet)
        store.setAlbumInOrder(7, listOf(AlbumTrack("1", 100, 60_000), AlbumTrack("2", 200, 60_000)))
        // Not every song is measured yet: each keeps its own gain.
        assertEquals(quiet.gainDb, db(store.gain("1", 100, 7)), 1e-4)

        store.put("2", 200, loud)
        val album = Loudness.combined(listOf(quiet to 60_000L, loud to 60_000L))!!.gainDb
        assertEquals(album, db(store.gain("1", 100, 7)), 1e-4)
        assertEquals(album, db(store.gain("2", 200, 7)), 1e-4)
        // The same song outside the album, or with the album shuffled, evens out on its own.
        assertEquals(quiet.gainDb, db(store.gain("1", 100, 8)), 1e-4)
        store.setAlbumInOrder(null, emptyList())
        assertEquals(quiet.gainDb, db(store.gain("1", 100, 7)), 1e-4)
    }

    @Test fun `an album set again with every song measured has its gain at once`() {
        store.put("1", 100, Loudness(-22.0, -12.0))
        store.put("2", 200, Loudness(-12.0, -2.0))
        store.setAlbumInOrder(7, listOf(AlbumTrack("1", 100, 1_000), AlbumTrack("2", 200, 1_000)))
        val album = Loudness.combined(listOf(Loudness(-22.0, -12.0) to 1L, Loudness(-12.0, -2.0) to 1L))!!
        assertEquals(album.gainDb, db(store.gain("1", 100, 7)), 1e-4)
    }

    @Test fun `ReplayGain album tags win over measurements`() {
        store.put("1", 100, Loudness(-22.0, -12.0))
        store.putTags("1", 100, ReplayGain(trackGain = 4.0, trackPeak = 0.25, albumGain = -1.0, albumPeak = 0.5))
        store.setAlbumInOrder(7, listOf(AlbumTrack("1", 100, 1_000)))
        val expected = ReplayGain(4.0, 0.25, -1.0, 0.5).gainDb(album = true)!!
        assertEquals(expected, db(store.gain("1", 100, 7)), 1e-4)
    }

    @Test fun `a measurement of an older file doesn't count toward the album`() {
        store.put("1", 100, Loudness(-22.0, -12.0))
        store.put("2", 999, Loudness(-12.0, -2.0))
        store.setAlbumInOrder(7, listOf(AlbumTrack("1", 100, 1_000), AlbumTrack("2", 200, 1_000)))
        assertEquals(Loudness(-22.0, -12.0).gainDb, db(store.gain("1", 100, 7)), 1e-4)
        assertEquals(1f, store.gain("2", 200, 7))
    }

    @Test fun `an album tagged with track gains only gets one gain from them`() {
        // ReplayGain 2 gains are to -18 LUFS: +2 dB means -20 LUFS, -6 dB means -12 LUFS.
        store.putTags("1", 100, ReplayGain(trackGain = 2.0, trackPeak = 0.25))
        store.putTags("2", 200, ReplayGain(trackGain = -6.0, trackPeak = 0.79))
        store.setAlbumInOrder(7, listOf(AlbumTrack("1", 100, 1_000), AlbumTrack("2", 200, 1_000)))
        val album = Loudness.combined(listOf(Loudness(-20.0, 20 * log10(0.25)) to 1L, Loudness(-12.0, 20 * log10(0.79)) to 1L))!!
        assertEquals(album.gainDb, db(store.gain("1", 100, 7)), 1e-4)
        assertEquals(album.gainDb, db(store.gain("2", 200, 7)), 1e-4)
        // Outside the album each keeps its own tag gain.
        assertEquals(ReplayGain(2.0, 0.25).gainDb(album = false)!!, db(store.gain("1", 100, 8)), 1e-4)
    }

    @Test fun `tagged and measured songs of one album combine`() {
        store.putTags("1", 100, ReplayGain(trackGain = 2.0, trackPeak = 0.25))
        store.put("2", 200, Loudness(-12.0, -2.0))
        store.setAlbumInOrder(7, listOf(AlbumTrack("1", 100, 1_000), AlbumTrack("2", 200, 1_000)))
        val album = Loudness.combined(listOf(Loudness(-20.0, 20 * log10(0.25)) to 1L, Loudness(-12.0, -2.0) to 1L))!!
        assertEquals(album.gainDb, db(store.gain("1", 100, 7)), 1e-4)
        assertEquals(album.gainDb, db(store.gain("2", 200, 7)), 1e-4)
    }

    @Test fun `a song that can't be measured is left out and still gets the album's gain`() {
        store.put("1", 100, Loudness(-14.0, -3.0))
        store.setAlbumInOrder(7, listOf(AlbumTrack("1", 100, 1_000), AlbumTrack("2", 200, 1_000)))
        assertEquals(1f, store.gain("2", 200, 7))
        store.putUnmeasurable("2", 200)
        assertEquals(false, store.needs("2", 200))
        assertEquals(true, store.needs("2", 201)) // the file changed: worth another try
        assertEquals(Loudness(-14.0, -3.0).gainDb, db(store.gain("2", 200, 7)), 1e-4)
    }

    @Test fun `a song tagged with only the album's gain keeps it and is left out of the rest`() {
        store.putTags("1", 100, ReplayGain(albumGain = -3.0, albumPeak = 0.9))
        store.put("2", 200, Loudness(-14.0, -3.0))
        store.setAlbumInOrder(7, listOf(AlbumTrack("1", 100, 1_000), AlbumTrack("2", 200, 1_000)))
        assertEquals(ReplayGain(albumGain = -3.0, albumPeak = 0.9).gainDb(album = true)!!, db(store.gain("1", 100, 7)), 1e-4)
        assertEquals(Loudness(-14.0, -3.0).gainDb, db(store.gain("2", 200, 7)), 1e-4)
    }

    @Test fun `track tags with no peak never raise the album`() {
        store.putTags("1", 100, ReplayGain(trackGain = 8.0))
        store.setAlbumInOrder(7, listOf(AlbumTrack("1", 100, 1_000)))
        assertEquals(0.0, db(store.gain("1", 100, 7)), 1e-4)
    }

    @Test fun `hasTagGain requires a matching file size`() {
        store.putTags("1", 100, ReplayGain(trackGain = -4.0))
        assertEquals(true, store.hasTagGain("1", 100))
        assertEquals(false, store.hasTagGain("1", 200))
    }
}
