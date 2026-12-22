package com.gregmking.refrain.library.model

import com.gregmking.refrain.library.db.SongEntity
import java.io.ByteArrayOutputStream
import java.util.Locale

/**
 * Reads .m3u / .m3u8 playlists made anywhere: by another phone app (absolute
 * /storage/emulated/0/... paths), on a computer (relative or Windows paths), or as file: URLs.
 * Entries are matched to the library by file name, and where several songs share a name, by
 * the one whose folders match the most of the entry's path.
 */
object M3u {
    /** The song entries, in order: everything but blank lines and #comments (#EXTM3U, #EXTINF). */
    fun entries(text: String): List<String> = text.lineSequence()
        .map { it.removePrefix("\uFEFF").trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .toList()

    /** Each entry's song id, or null where nothing in the library matches. */
    fun match(entries: List<String>, songs: List<SongEntity>): List<Long?> {
        val byName = songs.groupBy { it.fileName.lowercase(Locale.ROOT) }
        return entries.map { entry ->
            if (entry.contains("://") && !entry.startsWith("file:", ignoreCase = true)) return@map null // a stream URL
            val segments = segments(entry)
            val candidates = byName[segments.lastOrNull() ?: return@map null].orEmpty()
            when (candidates.size) {
                0 -> null
                1 -> candidates[0].id
                else -> candidates.maxBy { sharedTail(segments, segments(it.relativePath + it.fileName)) }.id
            }
        }
    }

    /**
     * An .m3u8 file of [songs], in order, that other players can read: each song's length,
     * artist and title, then its full path on the phone. Paths are absolute because the file
     * can be saved anywhere; [volumeRoot] turns a song's storage volume into the folder it's
     * mounted at.
     */
    fun write(songs: List<SongEntity>, volumeRoot: (SongEntity) -> String = { PRIMARY_ROOT }): String = buildString {
        append("#EXTM3U\n")
        for (s in songs) {
            val info = (if (s.artist.isBlank()) s.title else "${s.artist} - ${s.title}").replace('\n', ' ').replace('\r', ' ')
            append("#EXTINF:").append((s.durationMs + 500) / 1000).append(',').append(info).append('\n')
            append(volumeRoot(s).trimEnd('/')).append('/').append(s.relativePath.trim('/'))
            if (s.relativePath.trim('/').isNotEmpty()) append('/')
            append(s.fileName).append('\n')
        }
    }

    /** Where the phone's own storage is mounted. */
    const val PRIMARY_ROOT = "/storage/emulated/0"

    /**
     * The folder a song's volume is mounted at, from its content:// uri: the phone's own storage,
     * or /storage/XXXX-XXXX for a memory card.
     */
    fun volumeRoot(uri: String): String {
        val volume = uri.removePrefix("content://media/").substringBefore('/')
        return if (volume.isEmpty() || volume == "external" || volume == "external_primary") PRIMARY_ROOT
        else "/storage/" + volume.uppercase(Locale.ROOT)
    }

    /** Lower-cased path segments, with file: URLs decoded and either slash accepted. */
    private fun segments(path: String): List<String> {
        val plain = if (path.startsWith("file:", ignoreCase = true)) percentDecode(path.substring(5)) else path
        return plain.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." }.map { it.lowercase(Locale.ROOT) }
    }

    /** How many trailing segments two paths share. */
    private fun sharedTail(a: List<String>, b: List<String>): Int {
        var n = 0
        while (n < a.size && n < b.size && a[a.size - 1 - n] == b[b.size - 1 - n]) n++
        return n
    }

    /** %20 and friends, as UTF-8; a "+" stays a plus, unlike form decoding. */
    private fun percentDecode(s: String): String {
        val out = ByteArrayOutputStream()
        var i = 0
        var runStart = 0
        while (i < s.length) {
            if (s[i] == '%' && i + 2 <= s.lastIndex) {
                val hi = hexDigit(s[i + 1])
                val lo = hexDigit(s[i + 2])
                if (hi >= 0 && lo >= 0) {
                    if (runStart < i) out.write(s.substring(runStart, i).toByteArray(Charsets.UTF_8))
                    out.write((hi shl 4) or lo)
                    i += 3
                    runStart = i
                    continue
                }
            }
            i++
        }
        if (runStart < s.length) out.write(s.substring(runStart).toByteArray(Charsets.UTF_8))
        return out.toString(Charsets.UTF_8)
    }

    private fun hexDigit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }
}
