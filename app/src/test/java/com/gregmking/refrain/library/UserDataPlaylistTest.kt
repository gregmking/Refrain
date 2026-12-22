package com.gregmking.refrain.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gregmking.refrain.library.db.RefrainDatabase
import com.gregmking.refrain.library.db.SongEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Verifies UserDataRepository playlist reorder/remove return values and busy-set cleanup. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UserDataPlaylistTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: RefrainDatabase
    private lateinit var repo: UserDataRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, RefrainDatabase::class.java).allowMainThreadQueries().build()
        repo = UserDataRepository(db)
    }

    @After
    fun tearDown() = db.close()

    private fun song(id: Long) = SongEntity(
        id = id, uri = "content://media/$id", folderKey = "Music", relativePath = "Music/", fileName = "$id.flac",
        dateModified = 0, size = 0, mime = null, title = "Song $id", sortTitle = "song $id", artist = "Band",
        album = "Album", albumArtistTag = null, trackNo = null, discNo = null, year = null, durationMs = 1000,
    )

    @Test
    fun reorderPlaylist_reportsWhetherOrderChanged_andReleasesEditingLock() = runBlocking {
        db.songs().upsertAll(listOf(song(1), song(2), song(3)))
        val id = repo.createPlaylist("Mix", listOf(1L, 2L, 3L))

        assertFalse(repo.reorderPlaylist(id, listOf(0, 1, 2)))
        assertFalse(repo.reorderPlaylist(id, listOf(0, 99)))
        assertTrue(repo.reorderPlaylist(id, listOf(2, 0, 1)))
        assertEquals(listOf(3L, 1L, 2L), repo.tracks(id).first().map { it.song.id })
        assertTrue(repo.editingPlaylists.value.isEmpty())
    }

    @Test
    fun removeFromPlaylist_returnsRemovedIdOrNull_andReleasesEditingLock() = runBlocking {
        db.songs().upsertAll(listOf(song(1), song(2)))
        val id = repo.createPlaylist("Mix", listOf(1L, 2L))

        assertEquals(1L, repo.removeFromPlaylist(id, 0))
        assertEquals(listOf(2L), repo.tracks(id).first().map { it.song.id })
        assertNull(repo.removeFromPlaylist(id, 5))
        assertTrue(repo.editingPlaylists.value.isEmpty())
    }
}
