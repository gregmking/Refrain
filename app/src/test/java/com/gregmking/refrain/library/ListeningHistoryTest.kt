package com.gregmking.refrain.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gregmking.refrain.library.db.PlayEntity
import com.gregmking.refrain.library.db.RefrainDatabase
import com.gregmking.refrain.library.db.SongEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ListeningHistoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, RefrainDatabase::class.java).allowMainThreadQueries().build()
    private val history = ListeningHistory(db)

    @After fun tearDown() = db.close()

    private fun song(id: Long, folder: String, file: String, title: String, durationMs: Long = 200_000) = SongEntity(
        id = id, uri = "content://media/$id", folderKey = "Music", relativePath = folder, fileName = file,
        dateModified = 0, size = 0, mime = null, title = title, sortTitle = title.lowercase(), artist = "Juniper Vale",
        album = "Paper Lanterns", albumArtistTag = null, trackNo = null, discNo = null, year = null, durationMs = durationMs,
    )

    private fun entry(at: Long, title: String, path: String? = null, durationMs: Long? = 200_000) =
        HistoryEntry(at, 60_000, title, "Juniper Vale", "Juniper Vale", "Paper Lanterns", durationMs, path)

    @Test fun importMatchesByPathThenNamesAndSkipsWhatsHere() = runBlocking {
        // On the new phone the songs have new ids, one in a new folder.
        db.songs().upsertAll(listOf(song(70, "Music/", "a.flac", "Lanternlight"), song(80, "Moved/", "b.flac", "Moth")))
        db.userData().insertPlay(PlayEntity(songId = 70, playedAt = 1, title = "Lanternlight"))
        val added = history.add(
            listOf(
                entry(1, "Lanternlight", "music/a.flac"), // already here
                entry(2, "Lanternlight", "music/a.flac"),
                entry(3, "Moth", "music/b.flac"), // the path is gone, the names match
                entry(4, "Gone for good"),
                entry(5, "Gone for good"),
                entry(5, "Gone for good"), // twice in the file
            ),
        )
        assertEquals(4, added)
        val plays = db.userData().allPlays()
        assertEquals(listOf(70L, 70L, 80L), plays.take(3).map { it.songId })
        // A song that isn't here keeps one id of its own, below zero.
        val gone = plays.drop(3).map { it.songId }.toSet()
        assertEquals(1, gone.size)
        assertTrue(gone.single() < 0)
        // Importing the same file again adds nothing.
        assertEquals(0, history.add(listOf(entry(2, "Lanternlight", "music/a.flac"))))
    }

    @Test fun historyImportUsesDurationToDistinguishMovedVersions() = runBlocking {
        db.songs().upsertAll(listOf(
            song(70, "Moved/", "short.flac", "Moth", 200_000),
            song(80, "Moved/", "long.flac", "Moth", 240_000),
        ))
        history.add(listOf(
            entry(1, "Moth", "music/long.flac", 240_500),
            entry(2, "Moth", "music/short.flac", 200_000),
        ))
        assertEquals(listOf(80L, 70L), db.userData().allPlays().map { it.songId })
    }

    @Test fun pathWinsAndMetadataFallbackRequiresAUniqueCompatibleSong() {
        val short = song(70, "Moved/", "short.flac", "Moth", 200_000)
        val long = song(80, "Moved/", "long.flac", "Moth", 240_000)
        val match = SongMatcher(listOf(short, long))
        // Exact path is authoritative even if the tags or length have since changed.
        assertEquals(70L, match(entry(1, "Different title", "moved/short.flac", 240_000)))
        // A legacy history without a length can still match unique names, not duplicate ones.
        assertTrue(match(entry(1, "Moth", "music/old.flac", null)) < 0)
        assertEquals(70L, SongMatcher(listOf(short))(entry(1, "Moth", "music/old.flac", null)))
        // A single candidate with a conflicting known length is another version, not a match.
        assertTrue(SongMatcher(listOf(short))(entry(1, "Moth", "music/old.flac", 240_000)) < 0)

        val backup = entry(1, "Moth", "music/old.flac", 240_000)
        val duplicate = long.copy(id = 90, fileName = "another.flac", durationMs = 240_500)
        val ambiguous = SongMatcher(listOf(short, long, duplicate))(backup)
        assertTrue(ambiguous < 0)
        assertEquals(ambiguous, SongMatcher(listOf(duplicate, long, short))(backup))
    }

    @Test fun distinctAbsentPathsWithSameTags_getDistinctNegativeIds() {
        val match = SongMatcher(emptyList())
        val first = match("music/album/01.flac", "Untitled", "Juniper Vale", "Paper Lanterns")
        val second = match("music/album/02.flac", "Untitled", "Juniper Vale", "Paper Lanterns")
        assertTrue(first < 0 && second < 0)
        assertTrue(first != second)
        assertEquals(first, match("MUSIC/ALBUM/01.FLAC", "Untitled", "Juniper Vale", "Paper Lanterns"))
    }
}
