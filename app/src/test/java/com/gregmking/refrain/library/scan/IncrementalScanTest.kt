package com.gregmking.refrain.library.scan

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.gregmking.refrain.library.db.AlbumEntity
import com.gregmking.refrain.library.db.RefrainDatabase
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.library.model.TagNormalizer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A rescan writes only what changed: unchanged songs, albums, artists and search entries are
 * left alone, so screens observing them aren't woken. Triggers log every row write.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IncrementalScanTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: RefrainDatabase
    private lateinit var scanner: LibraryScanner

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, RefrainDatabase::class.java).allowMainThreadQueries().build()
        val resolver = context.contentResolver
        scanner = LibraryScanner(db, MediaStoreSource(resolver), TagReader(context), ArtworkStore(context, resolver), PendingFolderChoices.None)
        val sql = db.openHelper.writableDatabase
        sql.execSQL("CREATE TEMP TABLE writes (tbl TEXT, op TEXT, id INTEGER)")
        for (table in listOf("song", "album", "artist")) {
            sql.execSQL("CREATE TEMP TRIGGER ${table}_ins AFTER INSERT ON $table BEGIN INSERT INTO writes VALUES ('$table', 'insert', NEW.id); END")
            sql.execSQL("CREATE TEMP TRIGGER ${table}_upd AFTER UPDATE ON $table BEGIN INSERT INTO writes VALUES ('$table', 'update', NEW.id); END")
            sql.execSQL("CREATE TEMP TRIGGER ${table}_del AFTER DELETE ON $table BEGIN INSERT INTO writes VALUES ('$table', 'delete', OLD.id); END")
        }
    }

    @After
    fun tearDown() = db.close()

    private fun song(id: Long, album: String, artist: String = "Band", title: String = "Song $id", track: Int = id.toInt()) = SongEntity(
        id = id, uri = "content://media/external_primary/audio/media/$id", folderKey = "Music",
        relativePath = "Music/$artist/$album/", fileName = "$id.flac", dateModified = 1, size = 1, mime = null,
        title = title, sortTitle = title.lowercase(), artist = artist, album = album, albumArtistTag = null,
        trackNo = track, discNo = 1, year = 2020, durationMs = 1000,
    )

    private fun apply(read: List<SongEntity> = emptyList(), removed: List<Long> = emptyList()) = runBlocking {
        db.openHelper.writableDatabase.execSQL("DELETE FROM writes")
        db.withTransaction { scanner.applyChanges(read, removed) }
    }

    private fun writes(): List<Triple<String, String, Long>> =
        db.openHelper.writableDatabase.query("SELECT tbl, op, id FROM writes").use { c ->
            buildList { while (c.moveToNext()) add(Triple(c.getString(0), c.getString(1), c.getLong(2))) }
        }

    private fun searchRows(): Map<Pair<String, Long>, Pair<Int, String>> = runBlocking {
        db.search().getAll().associate { (it.kind to it.refId) to (it.rowId to it.text) }
    }

    private val library = listOf(
        song(1, "First"), song(2, "First"), song(3, "Second"), song(4, "Second"),
        song(5, "Other", artist = "Solo"),
    )

    @Test
    fun rereadingAnUnchangedLibrary_writesNothing() {
        apply(read = library)
        val search = searchRows()
        apply(read = library) // a full rescan that finds every file as it was
        assertEquals(emptyList<Any>(), writes())
        assertEquals(search, searchRows())
    }

    @Test
    fun retitlingOneSong_writesOnlyThatSongAndItsSearchEntry() {
        apply(read = library)
        val before = searchRows()
        apply(read = listOf(song(3, "Second", title = "Renamed")))

        assertEquals(listOf(Triple("song", "update", 3L)), writes())
        val after = searchRows()
        assertEquals(before.size, after.size)
        assertEquals(before - ("song" to 3L), after - ("song" to 3L))
        assertTrue(after.getValue("song" to 3L).second.contains("renamed"))
    }

    @Test
    fun addingASong_touchesOnlyItsAlbumAndArtist() {
        apply(read = library)
        apply(read = listOf(song(6, "Second")))
        val albumId = runBlocking { db.songs().byIds(listOf(3)).single().albumId }
        val artistId = runBlocking { db.songs().byIds(listOf(3)).single().artistId }

        assertEquals(
            setOf(Triple("song", "insert", 6L), Triple("album", "update", albumId), Triple("artist", "update", artistId)),
            writes().toSet(),
        )
        val album = runBlocking { db.albums().getAll().single { it.id == albumId } }
        assertEquals(3, album.songCount)
        assertEquals(library.size + 1 + 3 + 2, searchRows().size) // 6 songs, 3 albums, 2 artists
    }

    @Test
    fun removingAnArtistsLastSong_deletesTheirAlbumArtistAndSearchEntries() {
        apply(read = library)
        apply(removed = listOf(5))

        val ops = writes()
        assertEquals(setOf("song", "album", "artist"), ops.map { it.first }.toSet())
        assertTrue(ops.all { it.second == "delete" })
        assertEquals(listOf("Band"), runBlocking { db.artists().getAll().map { it.name } })
        assertEquals(4 + 2 + 1, searchRows().size)
        assertTrue(searchRows().values.none { "solo" in it.second })
    }

    @Test
    fun anAlbumGainingASong_keepsItsArtAndSeed() {
        apply(read = library)
        val first = runBlocking { db.albums().getAll().single { it.title == "First" } }
        runBlocking {
            db.albums().setArt(first.id, "cover")
            db.albums().setSeed(first.id, 42)
        }
        apply(read = listOf(song(7, "First")))
        val after: AlbumEntity = runBlocking { db.albums().getAll().single { it.id == first.id } }
        assertEquals("cover", after.artKey)
        assertEquals(42, after.seedColor)
        assertEquals(3, after.songCount)
    }

    @Test
    fun aSecondArtistInAnAlbum_makesItACompilation() {
        apply(read = library)
        apply(read = listOf(song(8, "First", artist = "Guest").copy(relativePath = "Music/Band/First/")))

        val first = runBlocking { db.albums().getAll().single { it.title == "First" } }
        assertEquals(TagNormalizer.VARIOUS_ARTISTS, first.artistName)
        assertEquals(3, first.songCount)
        assertTrue(runBlocking { db.songs().byIds(listOf(1, 2, 8)) }.all { it.artistId == first.artistId })
        val artists = runBlocking { db.artists().getAll() }.associateBy { it.name }
        assertEquals(setOf("Band", "Solo", TagNormalizer.VARIOUS_ARTISTS), artists.keys)
        assertEquals(1, artists.getValue("Band").albumCount)
        assertTrue(searchRows().getValue("album" to first.id).second.contains("various"))
    }

    @Test
    fun albumTitle_comesFromTheLowestSongIdWhateverElseChanges() {
        // One album tagged with two spellings: the title comes from the first song by id, and an
        // unrelated change elsewhere in the library doesn't flip it or rewrite the album.
        apply(read = listOf(song(2, "Abbey Road"), song(5, "abbey road")))
        val album = runBlocking { db.albums().getAll().single() }
        assertEquals("Abbey Road", album.title)

        apply(read = (10L..13L).map { song(it, "Elsewhere", artist = "Solo") })
        assertEquals(album, runBlocking { db.albums().getAll().single { it.id == album.id } })
        assertTrue(writes().none { it.first == "album" && it.third == album.id })
    }

    @Test
    fun applyChanges_returnsTouchedAlbumIds_andFingerprintsCarryDurationAndUri() = runBlocking {
        apply(read = library)
        val fp = db.songs().fingerprints().single { it.id == 3L }
        assertEquals(1000L, fp.durationMs)
        assertEquals("content://media/external_primary/audio/media/3", fp.uri)

        val secondAlbumId = db.songs().byIds(listOf(3L)).single().albumId
        val touched = db.withTransaction { scanner.applyChanges(listOf(song(3, "Second", title = "Updated")), emptyList()) }
        assertEquals(setOf(secondAlbumId), touched)
    }

    @Test
    fun artworkStore_scaledTo_clampsExtremeAspectRatioToAtLeastOnePixel() {
        val store = ArtworkStore(context, context.contentResolver)
        val banner = Bitmap.createBitmap(2048, 1, Bitmap.Config.ARGB_8888)
        val scaled = with(store) { banner.scaledTo(512) }
        try {
            assertEquals(512, scaled.width)
            assertEquals(1, scaled.height)
        } finally {
            if (scaled !== banner) scaled.recycle()
            banner.recycle()
        }
    }
}
