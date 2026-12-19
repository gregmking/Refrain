package com.gregmking.refrain.library.scan

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.MediaStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gregmking.refrain.library.db.FolderEntity
import com.gregmking.refrain.library.db.RefrainDatabase
import com.gregmking.refrain.library.db.SongEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

/**
 * MediaStore gives no cursor at all while the media provider restarts. A scan then must fail,
 * not read the silence as "every file is gone" and empty the library and the folder choices.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ScannerNoAnswerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: RefrainDatabase

    /** A media provider in the middle of restarting: it answers no query. */
    class Restarting : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor? = null
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
    }

    @Before
    fun setUp() {
        Robolectric.setupContentProvider(Restarting::class.java, MediaStore.AUTHORITY)
        db = Room.inMemoryDatabaseBuilder(context, RefrainDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun queryWithoutACursor_throws() {
        val failed = runCatching { MediaStoreSource(context.contentResolver).queryAll() }.exceptionOrNull()
        assertTrue(failed is IOException)
    }

    @Test
    fun scanWithoutAnAnswer_keepsTheLibraryAndFolders() = runBlocking {
        db.folders().upsertAll(listOf(FolderEntity("Music", enabled = true, audioCount = 1)))
        db.songs().upsertAll(
            listOf(
                SongEntity(
                    id = 1, uri = "content://media/external_primary/audio/media/1", folderKey = "Music", relativePath = "Music/",
                    fileName = "a.flac", dateModified = 0, size = 0, mime = null, title = "A", sortTitle = "a", artist = "B",
                    album = "C", albumArtistTag = null, trackNo = null, discNo = null, year = null, durationMs = 0,
                ),
            ),
        )
        val resolver = context.contentResolver
        val scanner = LibraryScanner(db, MediaStoreSource(resolver), TagReader(context), ArtworkStore(context, resolver), PendingFolderChoices.None)
        val failed = runCatching { scanner.scan() }.exceptionOrNull()
        assertTrue(failed is IOException)
        assertEquals(1, db.songs().count())
        assertEquals(listOf("Music"), db.folders().getAll().map { it.path })
    }
}
