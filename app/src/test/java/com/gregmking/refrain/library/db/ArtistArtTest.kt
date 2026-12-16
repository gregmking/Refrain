package com.gregmking.refrain.library.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** An artist's picture is the cover of their newest album, and moves on when a newer one arrives. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ArtistArtTest {
    private lateinit var db: RefrainDatabase

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), RefrainDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun close() = db.close()

    private fun album(id: Long, title: String, year: Int?, artKey: String?) = AlbumEntity(
        id = id, title = title, sortTitle = title.lowercase(), artistId = ARTIST, artistName = "Artist", year = year,
        songCount = 1, durationMs = 0, artKey = artKey, seedColor = null,
    )

    /** One song per album, added to the phone at [dateAdded]. */
    private fun song(albumId: Long, dateAdded: Long) = SongEntity(
        id = albumId, uri = "", folderKey = "Music", relativePath = "Music/", fileName = "$albumId.flac", dateModified = 0,
        dateAdded = dateAdded, size = 0, mime = null, title = "t", sortTitle = "t", artist = "Artist", album = "a",
        albumArtistTag = null, trackNo = 1, discNo = 1, year = null, durationMs = 0, albumId = albumId, artistId = ARTIST,
    )

    private suspend fun library(vararg albums: Pair<AlbumEntity, Long>) {
        db.songs().upsertAll(albums.map { (a, added) -> song(a.id, added) })
        db.albums().upsertAll(albums.map { it.first })
        db.artists().upsertAll(listOf(ArtistEntity(ARTIST, "Artist", "artist", albums.size, albums.size, artKey = null)))
        db.artists().refreshArt()
    }

    private suspend fun artistArt() = db.artists().observe(ARTIST).first()?.artKey

    @Test
    fun newestReleaseYearWins_evenIfAddedEarlier() = runBlocking {
        library(
            album(1, "Debut", 2005, "debut") to 300,
            album(2, "Latest", 2021, "latest") to 100,
            album(3, "Middle", 2012, "middle") to 200,
        )
        assertEquals("latest", artistArt())
    }

    @Test
    fun sameYear_mostRecentlyAddedWins() = runBlocking {
        library(
            album(1, "A side", 2020, "a") to 100,
            album(2, "B side", 2020, "b") to 200,
        )
        assertEquals("b", artistArt())
    }

    @Test
    fun skipsAlbumsWithoutArt_andPutsUndatedAlbumsLast() = runBlocking {
        library(
            album(1, "Old", 1999, "old") to 100,
            album(2, "New, no cover", 2024, null) to 200,
            album(3, "Undated", null, "undated") to 300,
        )
        assertEquals("old", artistArt())
    }

    @Test
    fun noYearsAtAll_lastAddedWins() = runBlocking {
        library(
            album(1, "First", null, "first") to 100,
            album(2, "Second", null, "second") to 200,
        )
        assertEquals("second", artistArt())
    }

    @Test
    fun newAlbumTakesOver_onceItsCoverIsExtracted() = runBlocking {
        library(album(1, "Debut", 2010, "debut") to 100)
        assertEquals("debut", artistArt())

        // A scan adds a newer album: the library rebuilds before its cover is extracted...
        library(album(1, "Debut", 2010, "debut") to 100, album(2, "Comeback", 2026, null) to 500)
        assertEquals("debut", artistArt())

        // ...then the scanner stores the cover and refreshes artist art, as extractArtwork does.
        db.albums().setArt(2, "comeback")
        db.artists().refreshArt()
        assertEquals("comeback", artistArt())
    }

    @Test
    fun noCoversAtAll_leavesNoArt() = runBlocking {
        library(album(1, "Bare", 2020, null) to 100)
        assertNull(artistArt())
    }

    private companion object {
        const val ARTIST = 4L
    }
}
