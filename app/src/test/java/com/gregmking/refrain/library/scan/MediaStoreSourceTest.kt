package com.gregmking.refrain.library.scan

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import com.gregmking.refrain.library.model.M3u
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Verifies MediaStoreSource preserves each row's storage volume in its content URI. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MediaStoreSourceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    class FakeMediaProvider : ContentProvider() {
        override fun onCreate() = true
        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            args: Array<out String>?,
            sort: String?,
        ): Cursor {
            val cols = projection ?: emptyArray()
            val cursor = MatrixCursor(cols)
            fun row(id: Long, volume: String): Array<Any?> = Array(cols.size) { i ->
                when (cols[i]) {
                    MediaStore.Audio.Media._ID -> id
                    MediaStore.Audio.Media.RELATIVE_PATH -> "Music/Band/"
                    MediaStore.Audio.Media.DISPLAY_NAME -> "$id.flac"
                    MediaStore.Audio.Media.SIZE -> 1024L
                    MediaStore.Audio.Media.DATE_MODIFIED -> 100L
                    MediaStore.Audio.Media.DURATION -> 180_000L
                    MediaStore.Audio.Media.DATE_ADDED -> 100L
                    MediaStore.Audio.Media.VOLUME_NAME -> volume
                    else -> null
                }
            }
            cursor.addRow(row(7L, "1a2b-3c4d"))
            cursor.addRow(row(8L, "external_primary"))
            return cursor
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
    }

    @Before
    fun setUp() {
        Robolectric.setupContentProvider(FakeMediaProvider::class.java, MediaStore.AUTHORITY)
    }

    @Test
    fun queryAll_buildsVolumeSpecificUrisForSdCardExports() {
        val rows = MediaStoreSource(context.contentResolver).queryAll()
        assertEquals(2, rows.size)
        assertEquals("content://media/1a2b-3c4d/audio/media/7", rows[0].uri.toString())
        assertEquals("/storage/1A2B-3C4D", M3u.volumeRoot(rows[0].uri.toString()))
        assertEquals("content://media/external_primary/audio/media/8", rows[1].uri.toString())
        assertEquals(M3u.PRIMARY_ROOT, M3u.volumeRoot(rows[1].uri.toString()))
    }
}
