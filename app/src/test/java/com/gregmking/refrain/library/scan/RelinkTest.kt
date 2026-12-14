package com.gregmking.refrain.library.scan

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gregmking.refrain.library.db.LikedEntity
import com.gregmking.refrain.library.db.PlayEntity
import com.gregmking.refrain.library.db.PlaylistEntity
import com.gregmking.refrain.library.db.PlaylistSongEntity
import com.gregmking.refrain.library.db.RefrainDatabase
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.library.db.SongKeyEntity
import com.gregmking.refrain.library.model.SongKeys
import com.gregmking.refrain.library.model.TagNormalizer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Likes, plays and playlist places follow a song that MediaStore gives a new id. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RelinkTest {
    private lateinit var db: RefrainDatabase
    private var playlist = 0L

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), RefrainDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        playlist = db.userData().insertPlaylist(PlaylistEntity(name = "Mix", createdAt = 0, updatedAt = 0))
    }

    @After
    fun tearDown() = db.close()

    private fun song(id: Long, file: String, title: String = "Lanternlight", path: String = "Music/Juniper Vale/Field Notes/") = SongEntity(
        id = id, uri = "content://media/external_primary/audio/media/$id", folderKey = "Music", relativePath = path,
        fileName = file, dateModified = 0, size = 0, mime = null, title = title, sortTitle = TagNormalizer.sortKey(title),
        artist = "Juniper Vale", album = "Field Notes", albumArtistTag = null, trackNo = 1, discNo = null, year = null,
        durationMs = 252_000,
    )

    private fun key(s: SongEntity) = SongKeyEntity(
        s.id, SongKeys.path(s.relativePath, s.fileName), SongKeys.tags(s.relativePath, s.title, s.artist, s.album, s.durationMs),
    )

    /** [old] was in the library, liked, played and in the playlist; now only [now] is. */
    private fun scanned(old: SongEntity, vararg now: SongEntity) = runBlocking {
        val user = db.userData()
        user.upsertKeys(listOf(key(old)))
        user.like(LikedEntity(old.id, likedAt = 1))
        user.insertPlay(PlayEntity(songId = old.id, playedAt = 1))
        user.insertPlaylistSongs(listOf(PlaylistSongEntity(playlist, 0, old.id)))
        db.songs().upsertAll(now.toList())
        user.upsertKeys(now.map(::key))
        relinkSongs(db)
    }

    private fun liked() = runBlocking { db.userData().observeLikedIds().first() }
    private fun inPlaylist() = runBlocking { db.userData().playlistSongIds(playlist) }

    @Test
    fun sameFile_newId_keepsLikePlaysAndPlaylist() {
        scanned(song(1, "01 Lanternlight.flac"), song(2, "01 Lanternlight.flac"))
        assertEquals(listOf(2L), liked())
        assertEquals(listOf(2L), inPlaylist())
        assertEquals(listOf(2L), runBlocking { db.userData().observeRecentlyPlayed(10).first().map { it.id } })
    }

    @Test
    fun renamedInItsFolder_followsByTags() {
        scanned(song(1, "01 Lanternlight.flac"), song(2, "Lanternlight.flac"))
        assertEquals(listOf(2L), liked())
    }

    @Test
    fun sameSongInAnotherFolder_isNotTakenOver() {
        // A copy elsewhere (or the original on a card that's out for now): the like waits.
        scanned(song(1, "01 Lanternlight.flac"), song(2, "01 Lanternlight.flac", path = "Download/"))
        assertEquals(listOf(1L), liked())
        assertEquals(listOf(1L), inPlaylist())
    }

    @Test
    fun twoCandidates_neitherIsChosen() {
        scanned(
            song(1, "01 Lanternlight.flac"),
            song(2, "Lanternlight.flac"),
            song(3, "Lanternlight (1).flac"),
        )
        assertEquals(listOf(1L), liked())
    }

    @Test
    fun newIdAlreadyLiked_oldLikeJustGoes() = runBlocking {
        db.userData().like(LikedEntity(2, likedAt = 5))
        scanned(song(1, "01 Lanternlight.flac"), song(2, "01 Lanternlight.flac"))
        assertEquals(listOf(2L), liked())
    }
}
