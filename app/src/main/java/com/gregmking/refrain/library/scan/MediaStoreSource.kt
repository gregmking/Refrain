package com.gregmking.refrain.library.scan

import android.content.ContentResolver
import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import java.io.IOException
import com.gregmking.refrain.library.model.RawTags
import javax.inject.Inject

/** One audio file as MediaStore sees it. */
data class AudioRow(
    val id: Long,
    val uri: Uri,
    val relativePath: String,
    val fileName: String,
    val size: Long,
    val dateModified: Long,
    val dateAdded: Long,
    /** As MediaStore read it from the tags; may hold several, as "Rock; Pop". */
    val genre: String?,
    val durationMs: Long,
    val mime: String?,
    val storeTags: RawTags,
)

class MediaStoreSource @Inject constructor(private val resolver: ContentResolver) {

    val collection: Uri = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)

    /**
     * Every audio file MediaStore knows. Throws [IOException] when MediaStore doesn't answer (it
     * returns no cursor at all while the media provider is restarting): that must never be read
     * as "every file is gone".
     */
    fun queryAll(): List<AudioRow> {
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ARTIST,
            MediaStore.Audio.Media.CD_TRACK_NUMBER,
            MediaStore.Audio.Media.DISC_NUMBER,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.GENRE,
            MediaStore.Audio.Media.VOLUME_NAME,
        )
        val rows = ArrayList<AudioRow>()
        val cursor = resolver.query(collection, projection, null, null, null)
            ?: throw IOException("MediaStore didn't answer")
        cursor.use { c ->
            fun s(i: Int) = if (c.isNull(i)) null else c.getString(i)
            val volumeIdx = c.getColumnIndex(MediaStore.Audio.Media.VOLUME_NAME)
            val volumeBases = HashMap<String, Uri>(2)
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val volume = if (volumeIdx >= 0 && !c.isNull(volumeIdx)) c.getString(volumeIdx)?.takeIf { it.isNotBlank() } else null
                val base = if (volume != null) volumeBases.getOrPut(volume) { MediaStore.Audio.Media.getContentUri(volume) } else collection
                rows += AudioRow(
                    id = id,
                    uri = ContentUris.withAppendedId(base, id),
                    relativePath = s(1) ?: "",
                    fileName = s(2) ?: "",
                    size = c.getLong(3),
                    dateModified = c.getLong(4),
                    dateAdded = c.getLong(14),
                    genre = s(15),
                    durationMs = c.getLong(5),
                    mime = s(6),
                    storeTags = RawTags(
                        title = s(7), artist = s(8), album = s(9), albumArtist = s(10),
                        track = s(11), disc = s(12), year = s(13),
                    ),
                )
            }
        }
        return rows
    }
}
