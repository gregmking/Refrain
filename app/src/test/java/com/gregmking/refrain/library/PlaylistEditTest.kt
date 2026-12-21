package com.gregmking.refrain.library

import com.gregmking.refrain.feature.playlists.filterSongsForPlaylist
import com.gregmking.refrain.feature.search.queryWords
import com.gregmking.refrain.library.db.SongEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistEditTest {
    private fun song(id: Long, title: String, artist: String, album: String) = SongEntity(
        id = id, uri = "content://media/$id", folderKey = "Music", relativePath = "Music/", fileName = "$id.flac",
        dateModified = 0, size = 0, mime = null, title = title, sortTitle = title.lowercase(), artist = artist,
        album = album, albumArtistTag = null, trackNo = null, discNo = null, year = null, durationMs = 200_000,
    )

    @Test fun `dragging shown songs keeps hidden ones in their places`() {
        // Stored: 10, 20 (hidden), 30, 40. The screen shows positions 0, 2, 3 and the user drags
        // the last one to the top.
        val stored = listOf(10L, 20L, 30L, 40L)
        assertEquals(listOf(40L, 20L, 10L, 30L), reorderedSlots(stored, listOf(3, 0, 2)))
    }

    @Test fun `an unchanged order changes nothing`() {
        val stored = listOf(10L, 20L, 30L)
        assertEquals(stored, reorderedSlots(stored, listOf(0, 1, 2)))
    }

    @Test fun `stale or repeated positions are refused`() {
        val stored = listOf(10L, 20L)
        assertNull(reorderedSlots(stored, listOf(0, 5)))
        assertNull(reorderedSlots(stored, listOf(1, 1)))
    }

    @Test fun `playlist song picker matches across title artist and album ignoring accents`() {
        val songs = listOf(
            song(1, "Lanternlight", "Ólafur Arnalds", "Paper Lanterns"),
            song(2, "Tidewater", "Juniper Vale", "Harbor"),
            song(3, "Moth", "Juniper Vale", "Paper Lanterns"),
        )
        assertEquals(songs, filterSongsForPlaylist(songs, emptyList()))
        assertEquals(listOf(songs[0]), filterSongsForPlaylist(songs, queryWords("olafur lantern")))
        assertEquals(listOf(songs[1], songs[2]), filterSongsForPlaylist(songs, queryWords("juniper")))
        assertEquals(listOf(songs[2]), filterSongsForPlaylist(songs, queryWords("juniper paper")))
    }
}
