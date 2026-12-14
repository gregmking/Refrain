package com.gregmking.refrain.library.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gregmking.refrain.library.SmartList
import com.gregmking.refrain.library.UserDataRepository
import com.gregmking.refrain.library.model.Genres
import com.gregmking.refrain.library.model.SongSort
import com.gregmking.refrain.library.model.Sorting
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Smart list and genre count queries agree with the full list queries. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SmartListCountTest {
    private fun song(id: Long, genre: String? = null) = SongEntity(
        id = id, uri = "", folderKey = "Music", relativePath = "Music/", fileName = "$id.flac", dateModified = 0,
        dateAdded = id, size = 0, mime = null, title = "Song $id", sortTitle = "song $id", artist = "a", album = "b",
        albumArtistTag = null, trackNo = null, discNo = null, year = null, durationMs = 0, genre = genre,
    )

    @Test
    fun countsMatchFullQueries_ignoringOrphansRepeatsAndCappingAtRecentLimit() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), RefrainDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = UserDataRepository(db)
            val songs = (1L..105L).map { i ->
                song(i, genre = when {
                    i % 3L == 0L -> "Metal; Djent"
                    i % 3L == 1L -> "metal"
                    else -> null
                })
            }
            db.songs().upsertAll(songs)

            // Likes: two in library, one orphaned (missing from song table).
            db.userData().like(LikedEntity(1, 10))
            db.userData().like(LikedEntity(2, 20))
            db.userData().like(LikedEntity(999, 30))

            // Plays: repeated plays of song 1, distinct plays up to 102 songs, plus an orphaned song.
            db.userData().insertPlay(PlayEntity(songId = 1, playedAt = 1))
            db.userData().insertPlay(PlayEntity(songId = 1, playedAt = 2))
            for (i in 2L..102L) db.userData().insertPlay(PlayEntity(songId = i, playedAt = i + 10))
            db.userData().insertPlay(PlayEntity(songId = 999, playedAt = 500))

            for (list in SmartList.entries) {
                assertEquals(
                    "Count mismatch for $list",
                    repo.songs(list).first().size,
                    repo.songCount(list).first(),
                )
            }
            assertEquals(2, repo.songCount(SmartList.Liked).first())
            assertEquals(100, repo.songCount(SmartList.RecentlyPlayed).first())
            assertEquals(100, repo.songCount(SmartList.RecentlyAdded).first())

            assertEquals(
                Genres.all(songs).size,
                Genres.count(db.songs().observeGenres().first()),
            )
            assertEquals(2, Genres.count(db.songs().observeGenres().first()))
        } finally {
            db.close()
        }
    }

    @Test
    fun sqlQueriesMatchKotlinSortingStatsAndCaseSensitiveFolders() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), RefrainDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val s1 = SongEntity(
                id = 1, uri = "", folderKey = "Music", relativePath = "Music/live/", fileName = "1.flac", dateModified = 0,
                dateAdded = 100, size = 0, mime = null, title = "Alpha", sortTitle = "alpha", artist = "a", album = "Old",
                albumArtistTag = null, trackNo = 2, discNo = 1, year = null, durationMs = 200_000, albumId = 10, genre = "Rock",
            )
            val s2 = s1.copy(id = 2, relativePath = "Music/Live/", fileName = "2.flac", dateAdded = 50, title = "Beta", sortTitle = "beta", trackNo = 1, durationMs = 150_000, albumId = 10, genre = null)
            val s3 = s1.copy(id = 3, relativePath = "Music/100%_hits/", fileName = "3.flac", dateAdded = 90, title = "Gamma", sortTitle = "gamma", trackNo = null, discNo = null, durationMs = 100_000, albumId = 20, genre = "Jazz")
            val allSongs = listOf(s1, s2, s3)
            db.songs().upsertAll(allSongs)
            db.albums().upsertAll(
                listOf(
                    AlbumEntity(10, "Old", "old", 1, "a", 2020, 2, 350_000, "art10", 0xFF112233.toInt()),
                    AlbumEntity(20, "New", "new", 1, "a", 2024, 1, 100_000, null, null),
                ),
            )
            db.artists().upsertAll(listOf(ArtistEntity(1, "a", "a", 2, 3, "art10")))

            // RecentlyAdded SQL matches Sorting.songs(DateAdded): album 10 has max dateAdded=100, so track 1 (s2) then track 2 (s1), then album 20 (s3).
            assertEquals(
                Sorting.songs(allSongs, SongSort.DateAdded).map { it.id },
                db.songs().observeRecentlyAdded(100).first().map { it.id },
            )
            assertEquals(
                Sorting.albumDatesAdded(allSongs),
                db.songs().observeAlbumDatesAdded().first().associate { it.albumId to it.dateAdded },
            )
            assertEquals(
                LibraryStats(songs = 3, albums = 2, artists = 1, durationMs = 450_000),
                db.songs().observeLibraryStats().first(),
            )
            // Case-sensitive and wildcard-safe folder prefix query.
            assertEquals(listOf(1L), db.songs().observeUnderFolder("Music/live/").first().map { it.id })
            assertEquals(listOf(2L), db.songs().observeUnderFolder("Music/Live/").first().map { it.id })
            assertEquals(listOf(3L), db.songs().observeUnderFolder("Music/100%_hits/").first().map { it.id })
            // Slim album projections.
            assertEquals(mapOf(10L to "art10", 20L to null), db.albums().observeArtKeys().first().associate { it.id to it.artKey })
            assertEquals(mapOf(10L to 0xFF112233.toInt()), db.albums().observeSeedColors().first().associate { it.id to it.seedColor })
        } finally {
            db.close()
        }
    }
}
