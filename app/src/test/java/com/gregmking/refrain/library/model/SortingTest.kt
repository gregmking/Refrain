package com.gregmking.refrain.library.model

import com.gregmking.refrain.library.db.AlbumEntity
import com.gregmking.refrain.library.db.SongEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class SortingTest {
    private fun song(
        id: Long, title: String, artist: String = "A", album: String = "X", albumId: Long = 1,
        track: Int? = null, added: Long = 0,
    ) = SongEntity(
        id = id, uri = "", folderKey = "", relativePath = "", fileName = "", dateModified = 0, dateAdded = added,
        size = 0, mime = null, title = title, sortTitle = TagNormalizer.sortKey(title), artist = artist, album = album,
        albumArtistTag = null, trackNo = track, discNo = 1, year = null, durationMs = 0, albumId = albumId,
    )

    private fun album(id: Long, title: String, artist: String, year: Int?) = AlbumEntity(
        id = id, title = title, sortTitle = TagNormalizer.sortKey(title), artistId = 0, artistName = artist, year = year,
        songCount = 1, durationMs = 0, artKey = null, seedColor = null,
    )

    @Test
    fun songsByArtist_ignoresLeadingThe() {
        val songs = listOf(song(1, "One", artist = "The Weeknd"), song(2, "Two", artist = "Tyla"), song(3, "Three", artist = "Alluvial"))
        assertEquals(listOf(3L, 2L, 1L), Sorting.songs(songs, SongSort.Artist).map { it.id })
    }

    @Test
    fun songsByArtist_keepEachArtistsAlbumsInTrackOrder() {
        val songs = listOf(
            song(1, "Alpha", album = "Later", albumId = 2, track = 2),
            song(2, "Zulu", album = "Later", albumId = 2, track = 1),
            song(3, "Mike", album = "Debut", albumId = 1, track = 1),
            song(4, "Bravo", artist = "B", album = "Debut", albumId = 3, track = 1),
        )
        assertEquals(listOf(3L, 2L, 1L, 4L), Sorting.songs(songs, SongSort.Artist).map { it.id })
    }

    @Test
    fun songsByDateAdded_newestFirst_albumsKeepTrackOrder() {
        val songs = listOf(
            song(1, "Old", albumId = 9, added = 10),
            // Copied a file at a time: track 1 arrived a second after track 2.
            song(2, "Second", albumId = 5, track = 2, added = 50),
            song(3, "First", albumId = 5, track = 1, added = 51),
        )
        assertEquals(listOf(3L, 2L, 1L), Sorting.songs(songs, SongSort.DateAdded).map { it.id })
    }

    @Test
    fun albumsByArtist_oldestFirstWithinArtist() {
        val albums = listOf(album(1, "Later", "Band", 2020), album(2, "Earlier", "Band", 2010), album(3, "Solo", "Aardvark", 2015))
        assertEquals(listOf(3L, 2L, 1L), Sorting.albums(albums, AlbumSort.Artist, emptyMap()).map { it.id })
    }

    @Test
    fun albumsByDateAdded_useNewestSong() {
        val songs = listOf(song(1, "a", albumId = 1, added = 5), song(2, "b", albumId = 2, added = 3), song(3, "c", albumId = 2, added = 9))
        val albums = listOf(album(1, "One", "X", null), album(2, "Two", "X", null))
        assertEquals(listOf(2L, 1L), Sorting.albums(albums, AlbumSort.DateAdded, Sorting.albumDatesAdded(songs)).map { it.id })
    }

    @Test
    fun albumsByYear_newestFirst_unknownLast() {
        val albums = listOf(album(1, "A", "X", null), album(2, "B", "X", 1999), album(3, "C", "X", 2024))
        assertEquals(listOf(3L, 2L, 1L), Sorting.albums(albums, AlbumSort.Year, emptyMap()).map { it.id })
    }
}
