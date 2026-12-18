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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ListeningHistoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, RefrainDatabase::class.java).allowMainThreadQueries().build()
    private val history = ListeningHistory(context, db)

    @After fun tearDown() = db.close()

    private fun song(id: Long, folder: String, file: String, title: String) = SongEntity(
        id = id, uri = "content://media/$id", folderKey = "Music", relativePath = folder, fileName = file,
        dateModified = 0, size = 0, mime = null, title = title, sortTitle = title.lowercase(), artist = "Juniper Vale",
        album = "Paper Lanterns", albumArtistTag = null, trackNo = null, discNo = null, year = null, durationMs = 200_000,
    )

    private fun entry(at: Long, title: String, path: String? = null) =
        HistoryEntry(at, 60_000, title, "Juniper Vale", "Juniper Vale", "Paper Lanterns", 200_000, path)

    @Test fun aFileReadsBackAsItWasWritten() {
        val entries = listOf(entry(1, "Lanternlight", "music/a.flac"), HistoryEntry(2, null, null, null, null, null, null, null))
        val out = ByteArrayOutputStream()
        HistoryFile.write(out, entries)
        assertEquals(entries, HistoryFile.read(ByteArrayInputStream(out.toByteArray())))
    }

    @Test fun anotherJsonFileIsRefused() {
        val result = runCatching { HistoryFile.read(ByteArrayInputStream("""{"plays": []}""".toByteArray())) }
        assertTrue(result.isFailure)
    }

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
}
