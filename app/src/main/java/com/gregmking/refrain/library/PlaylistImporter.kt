package com.gregmking.refrain.library

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.gregmking.refrain.R
import com.gregmking.refrain.library.db.RefrainDatabase
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.library.model.M3u
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What an import made: the playlist, and how many of the file's songs were found. [playlistId]
 * is null when none were, and no playlist was made.
 */
data class ImportResult(val playlistId: Long?, val name: String, val matched: Int, val total: Int)

/**
 * Turns an .m3u / .m3u8 file the user picked into a playlist of the songs found in the library,
 * and saves a playlist as an .m3u8 file.
 */
@Singleton
class PlaylistImporter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val db: RefrainDatabase,
    private val userData: UserDataRepository,
) {
    /** Null if the file couldn't be read, isn't text, or listed no songs. */
    suspend fun import(uri: Uri): ImportResult? = withContext(Dispatchers.IO) {
        // Any file can be picked (playlists rarely carry a reliable type), so a large video or
        // archive must not be read whole.
        val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { readAtMost(it, MAX_BYTES) } }
            .getOrNull() ?: return@withContext null
        val text = decode(bytes) ?: return@withContext null
        val entries = M3u.entries(text)
        if (entries.isEmpty()) return@withContext null
        val ids = M3u.match(entries, db.songs().getAll()).filterNotNull()
        val name = displayName(uri)?.substringBeforeLast('.')?.ifBlank { null } ?: context.getString(R.string.imported_playlist)
        val id = if (ids.isEmpty()) null else userData.createPlaylist(name, ids)
        ImportResult(id, name, ids.size, entries.size)
    }

    /** Writes [songs] as an .m3u8 to the file the user created at [uri]; false if it couldn't. */
    suspend fun export(uri: Uri, songs: List<SongEntity>): Boolean = withContext(Dispatchers.IO) {
        val text = M3u.write(songs) { M3u.volumeRoot(it.uri) }
        runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
        }.getOrDefault(false)
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    internal companion object {
        /** Far more than any real playlist: 5 MiB is around 50,000 entries. */
        const val MAX_BYTES = 5 * 1024 * 1024

        /** The stream's bytes, or null if there are more than [max]. */
        fun readAtMost(input: InputStream, max: Int): ByteArray? {
            val bytes = input.readNBytes(max + 1)
            return if (bytes.size > max) null else bytes
        }

        /**
         * The file as text: UTF-16 when it starts with that byte-order mark, else UTF-8, else
         * Latin-1 (older .m3u files, which show up as broken UTF-8). Null for a binary file,
         * which a NUL byte gives away.
         */
        fun decode(bytes: ByteArray): String? {
            val utf16 = bytes.size >= 2 &&
                ((bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) || (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()))
            if (utf16) return bytes.toString(Charsets.UTF_16)
            if (bytes.any { it == 0.toByte() }) return null
            val utf8 = bytes.toString(Charsets.UTF_8)
            return if ('\uFFFD' in utf8) bytes.toString(Charsets.ISO_8859_1) else utf8
        }
    }
}
