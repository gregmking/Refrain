package com.gregmking.refrain.library

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.gregmking.refrain.library.db.RefrainDatabase
import com.gregmking.refrain.library.db.SongEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** An audio file another app asked Refrain to open: the library song it is, if any, and a name for it. */
data class OpenedFile(val uri: Uri, val song: SongEntity?, val name: String)

/** Works out what a file opened from the Files app (or a download, or an attachment) is. */
@Singleton
class FileOpener @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val db: RefrainDatabase,
) {
    suspend fun open(uri: Uri): OpenedFile = withContext(Dispatchers.IO) {
        val (name, size) = nameAndSize(uri)
        val byId = mediaStoreId(uri)?.let { db.songs().byIds(listOf(it)).singleOrNull() }
        // Other providers (the Files app's own, Downloads) say only the file's name and size.
        val song = byId ?: name?.let { n ->
            db.songs().byFileName(n).filter { size == null || it.size == size }.singleOrNull()
        }
        OpenedFile(uri, song, song?.title ?: name?.substringBeforeLast('.')?.ifBlank { null } ?: uri.lastPathSegment.orEmpty())
    }

    private fun nameAndSize(uri: Uri): Pair<String?, Long?> = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use null
            val name = c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 && !c.isNull(it) }?.let(c::getString)
            val size = c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let(c::getLong)
            name to size
        }
    }.getOrNull() ?: (null to null)

    companion object {
        /**
         * The MediaStore id in a media uri (content://media/external/audio/media/123) or a
         * Media documents uri (document id "audio:123"); null for anything else.
         */
        fun mediaStoreId(uri: Uri): Long? = when (uri.authority) {
            "media" -> uri.pathSegments.takeIf { "audio" in it }?.lastOrNull()?.toLongOrNull()
            "com.android.providers.media.documents" ->
                runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
                    ?.takeIf { it.startsWith("audio:") }?.substringAfter(':')?.toLongOrNull()
            else -> null
        }
    }
}
