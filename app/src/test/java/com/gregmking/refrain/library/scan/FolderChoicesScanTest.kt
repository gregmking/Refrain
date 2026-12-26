package com.gregmking.refrain.library.scan

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.MediaStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gregmking.refrain.library.db.FolderEntity
import com.gregmking.refrain.library.db.RefrainDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Folder switches outlive the MediaStore rows that made the folder visible. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FolderChoicesScanTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: RefrainDatabase
    private lateinit var scanner: LibraryScanner

    class FakeMediaProvider : ContentProvider() {
        companion object {
            var paths = listOf("Music", "Download", "Podcasts")
        }

        override fun onCreate() = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            args: Array<out String>?,
            sort: String?,
        ): Cursor {
            val cols = projection ?: emptyArray()
            return MatrixCursor(cols).apply {
                for (path in paths) {
                    val id = when (path) {
                        "Music" -> 1L
                        "Download" -> 2L
                        else -> 3L
                    }
                    addRow(Array<Any?>(cols.size) { i ->
                        when (cols[i]) {
                            MediaStore.Audio.Media._ID -> id
                            MediaStore.Audio.Media.RELATIVE_PATH -> "$path/"
                            MediaStore.Audio.Media.DISPLAY_NAME -> "$id.flac"
                            MediaStore.Audio.Media.SIZE -> 1024L
                            MediaStore.Audio.Media.DATE_MODIFIED -> 100L
                            MediaStore.Audio.Media.DURATION -> 180_000L
                            MediaStore.Audio.Media.DATE_ADDED -> 100L
                            MediaStore.Audio.Media.VOLUME_NAME -> if (path == "Download") "external_primary" else "1a2b-3c4d"
                            else -> null
                        }
                    })
                }
            }
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
    }

    @Before
    fun setUp() {
        FakeMediaProvider.paths = listOf("Music", "Download", "Podcasts")
        Robolectric.setupContentProvider(FakeMediaProvider::class.java, MediaStore.AUTHORITY)
        db = Room.inMemoryDatabaseBuilder(context, RefrainDatabase::class.java).allowMainThreadQueries().build()
        val resolver = context.contentResolver
        scanner = LibraryScanner(db, MediaStoreSource(resolver), TagReader(context), ArtworkStore(context, resolver), PendingFolderChoices.None)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun missingFolders_keepTheirChoicesAndReturnWithTheSameSwitches() = runBlocking {
        scanner.discoverFolders()
        // Override both defaults: Music normally starts on, Podcasts normally starts off.
        db.folders().setEnabled("Music", false)
        db.folders().setEnabled("Podcasts", true)
        scanner.scan()
        assertEquals(listOf("Podcasts"), db.songs().getAll().map { it.folderKey })

        // A partial storage outage: the primary-storage folder is still present.
        FakeMediaProvider.paths = listOf("Download")
        scanner.scan()
        assertEquals(emptyList<String>(), db.songs().getAll().map { it.folderKey })
        assertEquals(listOf("Download"), db.folders().observePresent().first().map { it.path })
        // The same DAO read used by backup still includes the absent preferences.
        assertEquals(
            mapOf(
                "Music" to FolderEntity("Music", false, 0),
                "Podcasts" to FolderEntity("Podcasts", true, 0),
                "Download" to FolderEntity("Download", false, 1),
            ),
            db.folders().getAll().associateBy { it.path },
        )

        // Even a subsequent empty discovery must not discard these remembered choices.
        FakeMediaProvider.paths = emptyList()
        scanner.discoverFolders()
        assertEquals(emptyList<FolderEntity>(), db.folders().observePresent().first())
        assertEquals(3, db.folders().getAll().count { it.audioCount == 0 })

        FakeMediaProvider.paths = listOf("Music", "Download", "Podcasts")
        scanner.scan()
        assertEquals(listOf("Podcasts"), db.songs().getAll().map { it.folderKey })
        assertEquals(
            mapOf("Music" to false, "Podcasts" to true, "Download" to false),
            db.folders().observePresent().first().associate { it.path to it.enabled },
        )
        assertEquals(3, db.folders().getAll().count { it.audioCount == 1 })
    }
}
