package com.gregmking.refrain.library.scan

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import com.gregmking.refrain.library.model.RawTags
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Reads a file's own tags. MediaStore's copy misses fields (e.g. ID3v2.4 years), so we go to the file. */
class TagReader @Inject constructor(@ApplicationContext private val context: Context) {

    fun read(uri: Uri): RawTags = try {
        MediaMetadataRetriever().use { r ->
            r.setDataSource(context, uri)
            RawTags(
                title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
                artist = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                album = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                albumArtist = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                track = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER),
                disc = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER),
                year = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR),
                date = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE),
            )
        }
    } catch (e: Exception) {
        // Corrupt or unreadable file: fall back to MediaStore's tags and the file name.
        Log.w("TagReader", "Could not read tags from $uri: ${e.message}")
        RawTags()
    }
}
