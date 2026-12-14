package com.gregmking.refrain.library.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** An album's songs from the database come in the same order Sorting.kt gives them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AlbumOrderTest {
    private fun song(id: Long, disc: Int?, track: Int?, title: String) = SongEntity(
        id = id, uri = "", folderKey = "Music", relativePath = "Music/", fileName = "$id.flac", dateModified = 0,
        size = 0, mime = null, title = title, sortTitle = title.lowercase(), artist = "a", album = "b",
        albumArtistTag = null, trackNo = track, discNo = disc, year = null, durationMs = 0, albumId = 9,
    )

    @Test
    fun untaggedTracksGoLast_andNoDiscCountsAsDiscOne() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), RefrainDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            db.songs().upsertAll(
                listOf(
                    song(1, disc = null, track = null, title = "Bonus"),
                    song(2, disc = 2, track = 1, title = "Second disc"),
                    song(3, disc = null, track = 2, title = "Two"),
                    song(4, disc = 1, track = 1, title = "One"),
                ),
            )
            assertEquals(listOf("One", "Two", "Bonus", "Second disc"), db.songs().forAlbum(9).map { it.title })
        } finally {
            db.close()
        }
    }
}
