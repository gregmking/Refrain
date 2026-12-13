package com.gregmking.refrain.library.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SongResolverTest {

    @Test fun `file tags win over MediaStore`() {
        val t = SongResolver.resolve(
            file = RawTags(title = "Learning to Fly", year = "1987"),
            store = RawTags(title = "learning to fly", artist = "Pink Floyd", album = "A Momentary Lapse of Reason", track = "2/10"),
            fileName = "02 - Learning to Fly.mp3",
            relativePath = "Music/Pink Floyd/A Momentary Lapse of Reason (1987)/",
        )
        assertEquals("Learning to Fly", t.title)
        assertEquals("Pink Floyd", t.artist)
        assertEquals("A Momentary Lapse of Reason", t.album)
        assertEquals(2, t.trackNo)
        assertEquals(1987, t.year)
    }

    @Test fun `untagged file falls back to file and folder names`() {
        val t = SongResolver.resolve(RawTags(), RawTags(), "03 - Slaves.mp3", "Music/An Abstract Illusion/Woe (2022)/")
        assertEquals("Slaves", t.title)
        assertEquals(TagNormalizer.UNKNOWN_ARTIST, t.artist)
        assertEquals("Woe", t.album)
        assertEquals(2022, t.year)
        assertNull(t.albumArtistTag)
        assertNull(t.trackNo)
    }

    @Test fun `MediaStore placeholders for untagged files are ignored`() {
        val t = SongResolver.resolve(
            file = RawTags(),
            store = RawTags(title = "01 - No Tags At All", album = "Untagged Album (2019)", artist = "<unknown>"),
            fileName = "01 - No Tags At All.mp3",
            relativePath = "Refrain Test Files/Untagged Album (2019)/",
        )
        assertEquals("No Tags At All", t.title)
        assertEquals("Untagged Album", t.album)
        assertEquals(TagNormalizer.UNKNOWN_ARTIST, t.artist)
        assertEquals(2019, t.year)
    }

    @Test fun `year falls back from date tag to MediaStore to folder`() {
        assertEquals(2001, SongResolver.resolve(RawTags(date = "2001-05-15"), RawTags(year = "1999"), "a.mp3", "Music/X/").year)
        assertEquals(1999, SongResolver.resolve(RawTags(), RawTags(year = "1999"), "a.mp3", "Music/X (1990)/").year)
        assertEquals(1990, SongResolver.resolve(RawTags(), RawTags(), "a.mp3", "Music/X (1990)/").year)
    }
}
