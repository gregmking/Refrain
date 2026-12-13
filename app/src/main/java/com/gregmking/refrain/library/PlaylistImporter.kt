package com.gregmking.refrain.library

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.gregmking.refrain.library.db.RefrainDatabase
import com.gregmking.refrain.library.model.M3u
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** What an import made: the playlist, and how many of the file's songs were found. */
data class ImportResult(val playlistId: Long, val name: String, val matched: Int, val total: Int)

/** Turns an .m3u / .m3u8 file the user picked into a playlist of the songs found in the library. */
@Singleton
class PlaylistImporter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val db: RefrainDatabase,
    private val userData: UserDataRepository,
) {
    /** Null if the file couldn't be read or listed no songs. */
    suspend fun import(uri: Uri): ImportResult? = withContext(Dispatchers.IO) {
        val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            ?: return@withContext null
        // .m3u8 is UTF-8; older .m3u files are often Latin-1, which shows up as broken UTF-8.
        val utf8 = bytes.toString(Charsets.UTF_8)
        val text = if ('�' in utf8) bytes.toString(Charsets.ISO_8859_1) else utf8
        val entries = M3u.entries(text)
        if (entries.isEmpty()) return@withContext null
        val ids = M3u.match(entries, db.songs().getAll()).filterNotNull()
        val name = displayName(uri)?.substringBeforeLast('.')?.ifBlank { null } ?: "Imported playlist"
        val id = userData.createPlaylist(name, ids)
        ImportResult(id, name, ids.size, entries.size)
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}
