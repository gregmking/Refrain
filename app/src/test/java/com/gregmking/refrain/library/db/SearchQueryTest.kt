package com.gregmking.refrain.library.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gregmking.refrain.library.model.TagNormalizer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Search against a real database: matches anywhere in a name, ignoring case and accents. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SearchQueryTest {
    private lateinit var db: RefrainDatabase

    private val titles = listOf(
        "Lanternlight" to "Juniper Vale",
        "Porch Light Summer" to "Juniper Vale",
        "Laserlight" to "Velvet Arcade",
        "Streetlight Ballad" to "Orbit Lane",
        "Ça plane pour moi" to "Plastic Bertrand",
        "Northbound" to "The Quiet Engines",
    )

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), RefrainDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val songs = titles.mapIndexed { i, (title, artist) ->
            SongEntity(
                id = i + 1L, uri = "content://media/$i", folderKey = "Music/", relativePath = "Music/", fileName = "$i.m4a",
                dateModified = 0, size = 0, mime = null, title = title, sortTitle = TagNormalizer.sortKey(title),
                artist = artist, album = "Album", albumArtistTag = null, trackNo = null, discNo = null, year = null,
                durationMs = 1000,
            )
        }
        db.songs().upsertAll(songs)
        db.search().insertAll(songs.mapIndexed { i, s -> SearchEntry(i + 1, TagNormalizer.searchKey("${s.title} ${s.artist}"), "song", s.id) })
    }

    @After
    fun tearDown() = db.close()

    private fun find(query: String): List<String> = runBlocking {
        db.songs().search(SearchQuery.build(SearchQuery.Kind.Song, TagNormalizer.searchWords(query), 50)).map { it.title }
    }

    @Test
    fun matchesInsideWords_wordStartsFirst() {
        assertEquals(listOf("Porch Light Summer", "Lanternlight", "Laserlight", "Streetlight Ballad"), find("light"))
    }

    @Test
    fun everyWordMustMatch_inAnyOrder() {
        assertEquals(listOf("Lanternlight"), find("vale lantern"))
        assertEquals(emptyList<String>(), find("vale laser"))
    }

    @Test
    fun ignoresCaseAndAccents() {
        assertEquals(listOf("Ça plane pour moi"), find("CA PLANE"))
        // "Ça" starts a word; "Arcade" only contains it.
        assertEquals(listOf("Ça plane pour moi", "Laserlight"), find("ça"))
    }

    @Test
    fun matchesTheArtist() {
        assertEquals(listOf("Northbound"), find("quiet eng"))
    }
}
