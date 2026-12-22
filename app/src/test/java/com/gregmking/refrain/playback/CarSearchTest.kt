package com.gregmking.refrain.playback

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import android.os.Bundle
import android.provider.MediaStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gregmking.refrain.library.UserDataRepository
import com.gregmking.refrain.library.db.AlbumEntity
import com.gregmking.refrain.library.db.ArtistEntity
import com.gregmking.refrain.library.db.RefrainDatabase
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.library.model.TagNormalizer
import com.gregmking.refrain.library.scan.ArtworkStore
import com.gregmking.refrain.settings.SettingsRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Voice requests from Android Auto ("play …"): what each one finds to play. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CarSearchTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: RefrainDatabase
    private lateinit var car: CarLibrary

    private val juniper = ArtistEntity(1, "Juniper Vale", "juniper vale", albumCount = 2, songCount = 3, artKey = null)
    private val velvet = ArtistEntity(2, "Velvet Arcade", "velvet arcade", albumCount = 1, songCount = 1, artKey = null)

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, RefrainDatabase::class.java).allowMainThreadQueries().build()
        val resolver = context.contentResolver
        val artwork = ArtworkStore(context, resolver)
        val settings = SettingsRepository(
            PreferenceDataStoreFactory.create { File(context.filesDir, "car-search-test.preferences_pb") },
            PreferenceDataStoreFactory.create { File(context.filesDir, "car-search-test-device.preferences_pb") },
        )
        @Suppress("DEPRECATION")
        val stubResources = object : Resources(
            context.assets,
            context.resources.displayMetrics,
            context.resources.configuration,
        ) {
            override fun getText(id: Int): CharSequence = "str:$id"
            override fun getString(id: Int): String = "str:$id"
            override fun getString(id: Int, vararg formatArgs: Any?): String = "str:$id"
            override fun getQuantityString(id: Int, quantity: Int): String = "$quantity"
            override fun getQuantityString(id: Int, quantity: Int, vararg formatArgs: Any?): String = "$quantity"
        }
        val carContext = object : ContextWrapper(context) {
            override fun getResources(): Resources = stubResources
        }
        val userData = UserDataRepository(db)
        car = CarLibrary(carContext, db, userData, QueueBuilder(carContext, db, artwork, settings, userData), artwork)

        db.artists().upsertAll(listOf(juniper, velvet))
        db.albums().upsertAll(
            listOf(
                album(10, "Field Notes", juniper),
                album(11, "Lanternlight", juniper), // an album named like a song
                album(20, "Neon Weather", velvet),
            ),
        )
        db.songs().upsertAll(
            listOf(
                song(100, "Lanternlight", 10, juniper),
                song(101, "Porch Light Summer", 10, juniper),
                song(200, "Neon Weather", 20, velvet),
                song(201, "Lanternlight", 20, velvet), // same title, other artist
            ),
        )
    }

    @After
    fun tearDown() = db.close()

    private fun album(id: Long, title: String, artist: ArtistEntity) =
        AlbumEntity(id, title, TagNormalizer.sortKey(title), artist.id, artist.name, null, 1, 0, null, null)

    private fun song(id: Long, title: String, albumId: Long, artist: ArtistEntity) = SongEntity(
        id = id, uri = "", folderKey = "Music", relativePath = "Music/", fileName = "$id.flac", dateModified = 0, size = 0,
        mime = null, title = title, sortTitle = TagNormalizer.sortKey(title), artist = artist.name, album = "",
        albumArtistTag = null, trackNo = null, discNo = null, year = null, durationMs = 0, albumId = albumId, artistId = artist.id,
    )

    private fun search(query: String, vararg extras: Pair<String, String>) = runBlocking {
        car.search(query, Bundle().apply { extras.forEach { (k, v) -> putString(k, v) } })
    }

    @Test
    fun anArtist_shufflesTheirSongs() {
        assertEquals(CarIds.Play(PlayContext.Artist(1), null, shuffle = true), search("juniper vale"))
    }

    @Test
    fun anAlbum_playsItInOrder() {
        assertEquals(CarIds.Play(PlayContext.Album(10), null, shuffle = false), search("field notes"))
    }

    @Test
    fun aSong_playsInItsAlbum_fromThatSong() {
        assertEquals(CarIds.Play(PlayContext.Album(10), 101, shuffle = false), search("porch light summer"))
    }

    @Test
    fun partOfASongTitle_stillFindsIt() {
        assertEquals(CarIds.Play(PlayContext.Album(10), 101, shuffle = false), search("porch light"))
    }

    @Test
    fun theAssistantsTitleAndArtist_pickTheRightSong() {
        val play = search("lanternlight by velvet arcade", MediaStore.EXTRA_MEDIA_TITLE to "Lanternlight", MediaStore.EXTRA_MEDIA_ARTIST to "Velvet Arcade")
        assertEquals(CarIds.Play(PlayContext.Album(20), 201, shuffle = false), play)
    }

    @Test
    fun theAssistantsAlbum_beatsASongOfTheSameName() {
        val play = search("lanternlight", MediaStore.EXTRA_MEDIA_ALBUM to "Lanternlight")
        assertEquals(CarIds.Play(PlayContext.Album(11), null, shuffle = false), play)
    }

    @Test
    fun nothingLikeIt_findsNothing() {
        assertNull(search("bohemian rhapsody"))
        assertNull(search("   "))
    }

    @Test
    fun missedTitleWithKnownArtist_fallsBackToArtist() {
        val play = search(
            "nonexistent song by juniper vale",
            MediaStore.EXTRA_MEDIA_TITLE to "Nonexistent Song",
            MediaStore.EXTRA_MEDIA_ARTIST to "Juniper Vale",
        )
        assertEquals(CarIds.Play(PlayContext.Artist(1), null, shuffle = true), play)
    }

    @Test
    fun blankQueryWithVoiceExtras_stillFindsArtistAndIsDetected() {
        val extras = Bundle().apply { putString(MediaStore.EXTRA_MEDIA_ARTIST, "Velvet Arcade") }
        assertEquals(true, CarLibrary.hasVoiceExtras(extras))
        assertEquals(false, CarLibrary.hasVoiceExtras(Bundle()))
        assertEquals(CarIds.Play(PlayContext.Artist(2), null, shuffle = true), runBlocking { car.search("", extras) })
    }

    @Test
    fun item_preservesCarMediaId_andSupportsNonSongNodes() = runBlocking {
        val songCarId = CarIds.song(100, PlayContext.Album(10))
        val songItem = car.item(songCarId)
        assertEquals(songCarId, songItem?.mediaId)

        val shuffleItem = car.item(CarIds.SHUFFLE_ALL)
        assertEquals(CarIds.SHUFFLE_ALL, shuffleItem?.mediaId)
        assertEquals(true, shuffleItem?.mediaMetadata?.isPlayable)

        val albumItem = car.item(CarIds.album(10))
        assertEquals(CarIds.album(10), albumItem?.mediaId)
        assertEquals(true, albumItem?.mediaMetadata?.isBrowsable)

        val artistItem = car.item(CarIds.artist(1))
        assertEquals(CarIds.artist(1), artistItem?.mediaId)
        assertEquals(true, artistItem?.mediaMetadata?.isBrowsable)

        val tabItem = car.item(CarIds.TAB_SONGS)
        assertEquals(CarIds.TAB_SONGS, tabItem?.mediaId)
    }
}
