package com.gregmking.refrain.library.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gregmking.refrain.library.ListeningStats
import com.gregmking.refrain.library.StatsRange
import com.gregmking.refrain.library.UserDataRepository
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
import java.time.LocalDateTime
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StatsDaoTest {
    private lateinit var db: RefrainDatabase
    private val stats get() = db.stats()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, RefrainDatabase::class.java).allowMainThreadQueries().build()
        runBlocking {
            db.artists().upsertAll(listOf(ArtistEntity(4, "Juniper Vale", "juniper vale", 1, 2, "jv")))
            db.albums().upsertAll(listOf(AlbumEntity(3, "Paper Lanterns", "paper lanterns", 4, "Juniper Vale", 2024, 2, 0, "pl", 0x336699)))
            db.songs().upsertAll(listOf(song(1, "Lanternlight"), song(2, "Moth")))
        }
    }

    @After fun tearDown() = db.close()

    private fun song(id: Long, title: String) = SongEntity(
        id = id, uri = "content://media/$id", folderKey = "Music", relativePath = "Music/", fileName = "$title.flac",
        dateModified = 0, size = 0, mime = null, title = title, sortTitle = title.lowercase(), artist = "Juniper Vale feat. Oak",
        album = "Paper Lanterns", albumArtistTag = "Juniper Vale", trackNo = null, discNo = null, year = 2024,
        durationMs = 200_000, albumId = 3, artistId = 4,
    )

    private fun play(songId: Long, at: Long, ms: Long?, title: String? = "Lanternlight", albumArtist: String? = "Juniper Vale") =
        PlayEntity(songId = songId, playedAt = at, msPlayed = ms, title = title, artist = "Juniper Vale", albumArtist = albumArtist, album = "Paper Lanterns", durationMs = 200_000)

    @Test fun recordPlayCopiesTheSongsNamesAndExtendingNeverShrinks() = runBlocking {
        val repo = UserDataRepository(db)
        val row = repo.recordPlay(2, 31_000)
        repo.extendPlay(row, 90_000)
        repo.extendPlay(row, 60_000) // a late, older write
        val p = db.userData().allPlays().single()
        assertEquals("Moth", p.title)
        assertEquals("Juniper Vale feat. Oak", p.artist)
        assertEquals("Juniper Vale", p.albumArtist)
        assertEquals(90_000L, p.msPlayed)
        // A song that isn't in the library is still counted, without names.
        repo.recordPlay(99, 31_000)
        assertNull(db.userData().allPlays().last().title)
    }

    @Test fun totalsEstimateUntimedListensFromTheirLength() = runBlocking {
        db.userData().insertPlays(listOf(play(1, 100, 60_000), play(1, 200, null)))
        val t = stats.totals(0, Long.MAX_VALUE)
        assertEquals(2, t.plays)
        assertEquals(260_000L, t.ms)
        assertEquals(1, t.songs)
        assertEquals(1, t.artists)
        assertTrue(t.estimated)
        assertFalse(stats.totals(0, 150).estimated)
    }

    @Test fun topListsRankByPlaysAndFindWhatsStillInTheLibrary() = runBlocking {
        db.userData().insertPlays(
            listOf(
                play(1, 100, 60_000), play(1, 200, 60_000),
                play(2, 300, 200_000, title = "Moth"),
                // A song since deleted, by an artist that's gone, spelled in another case.
                play(50, 400, 60_000, title = "Gone", albumArtist = "juniper vale"),
                play(60, 500, 60_000, title = "Elsewhere", albumArtist = "Harbor Lights"),
            ),
        )
        val songs = stats.topSongs(0, Long.MAX_VALUE, 5)
        assertEquals(listOf("Lanternlight", "Moth", "Elsewhere", "Gone"), songs.map { it.title })
        assertEquals(3L, songs.first().albumId)
        assertNull(songs.last().albumId)

        val artists = stats.topArtists(0, Long.MAX_VALUE, 5)
        assertEquals(listOf(4, 1), artists.map { it.plays })
        assertEquals(4L, artists.first().artistId)
        assertEquals("jv", artists.first().artKey)
        assertNull(artists.last().artistId)

        // Albums are told apart by artist too: Harbor Lights' "Paper Lanterns" is another album.
        val albums = stats.topAlbums(0, Long.MAX_VALUE, 5)
        assertEquals(listOf(4, 1), albums.map { it.plays })
        assertEquals(3L, albums.first().albumId)
        assertEquals(0x336699, albums.first().seedColor)
        assertNull(albums.last().albumId)
    }

    @Test fun topArtistsRankByTimePlayed() = runBlocking {
        db.userData().insertPlays(
            listOf(
                // More listens, but less time.
                play(1, 100, 40_000), play(1, 200, 40_000), play(1, 300, 40_000),
                play(60, 400, 150_000, title = "Elsewhere", albumArtist = "Harbor Lights"),
            ),
        )
        val artists = stats.topArtists(0, Long.MAX_VALUE, 5)
        assertEquals(listOf("Harbor Lights", "Juniper Vale"), artists.map { it.name })
        assertEquals(listOf(150_000L, 120_000L), artists.map { it.ms })
        assertEquals("Harbor Lights", stats.topArtists(0, Long.MAX_VALUE, 1).single().name)
    }

    @Test fun newArtistsAreThoseFirstHeardInTheRange() = runBlocking {
        db.userData().insertPlays(
            listOf(play(1, 100, 1), play(1, 1_000, 1), play(60, 1_100, 1, title = "Elsewhere", albumArtist = "Harbor Lights")),
        )
        assertEquals(1, stats.newArtists(500, 2_000))
        assertEquals(2, stats.newArtists(0, 2_000))
    }

    @Test fun topAlbumsAndTopArtists_doNotMultiplyPlaysWhenDuplicateLibraryRowsShareNames() = runBlocking {
        // Two album rows sharing (title, artistName) (e.g. CD1/CD2 folders without albumArtistTag)
        // and two artist rows sharing case-insensitive name.
        db.albums().upsertAll(
            listOf(AlbumEntity(30, "Paper Lanterns", "paper lanterns", 4, "Juniper Vale", 2024, 5, 0, "pl2", 0x112233)),
        )
        db.artists().upsertAll(
            listOf(ArtistEntity(40, "juniper vale", "juniper vale", 1, 5, "jv2")),
        )
        db.userData().insertPlays(listOf(play(1, 100, 60_000), play(1, 200, 90_000)))

        val album = stats.topAlbums(0, Long.MAX_VALUE, 5).single()
        assertEquals(2, album.plays)
        assertEquals(150_000L, album.ms)
        assertEquals(30L, album.albumId)

        val artist = stats.topArtists(0, Long.MAX_VALUE, 5).single()
        assertEquals(2, artist.plays)
        assertEquals(150_000L, artist.ms)
        assertEquals(40L, artist.artistId)
    }

    @Test fun observeStampUpdatesWhenExtendPlayGrowsDuration() = runBlocking {
        val repo = UserDataRepository(db)
        assertEquals(PlayStamp(0, 0L), stats.observeStamp().first())
        val row = repo.recordPlay(1, 31_000)
        assertEquals(PlayStamp(1, 31_000L), stats.observeStamp().first())
        repo.extendPlay(row, 120_000)
        assertEquals(PlayStamp(1, 120_000L), stats.observeStamp().first())
    }

    @Test fun playYearsSkipsGapYearsAndRespectsLocalTimeZone() = runBlocking {
        val zone = ZoneOffset.ofHours(-5)
        fun epoch(y: Int, m: Int, d: Int, h: Int) =
            LocalDateTime.of(y, m, d, h, 0).atZone(zone).toInstant().toEpochMilli()

        // 2023-06-15 in UTC-5, and 2025-12-31 23:00 UTC-5 (= 2026-01-01 04:00 UTC!).
        db.userData().insertPlays(
            listOf(
                play(1, epoch(2023, 6, 15, 12), 45_000),
                play(1, epoch(2025, 12, 31, 23), 45_000),
            ),
        )
        val listening = ListeningStats(db)
        assertEquals(listOf(2025, 2023), listening.playYears(zone))
        assertEquals(listOf(2026, 2023), listening.playYears(ZoneOffset.UTC))
        assertEquals(1L, listening.minutes(StatsRange.year(2023, zone)))
        assertEquals(0L, listening.minutes(StatsRange.year(2024, zone)))
    }
}
