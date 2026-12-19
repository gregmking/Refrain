package com.gregmking.refrain.library

import android.content.Context
import android.net.Uri
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import androidx.room.withTransaction
import com.gregmking.refrain.library.db.PlayEntity
import com.gregmking.refrain.library.db.RefrainDatabase
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.library.model.SongKeys
import com.gregmking.refrain.library.model.TagNormalizer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/** One listen as a history file holds it: the names copied in when it counted, and where the file was. */
data class HistoryEntry(
    val playedAt: Long,
    val msPlayed: Long?,
    val title: String?,
    val artist: String?,
    val albumArtist: String?,
    val album: String?,
    val durationMs: Long?,
    /** The file's folder and name, lowercased (SongKeys.path), when known. */
    val path: String?,
)

/**
 * The listening history file: JSON, one object per listen, so it outlives the phone's media ids
 * and can be read by anything. Read and written as a stream, so years of listens never sit in
 * memory twice.
 */
object HistoryFile {
    const val FORMAT = "refrain-listening-history"
    const val VERSION = 1
    const val MIME = "application/json"

    fun write(out: OutputStream, entries: List<HistoryEntry>) {
        JsonWriter(out.bufferedWriter()).use { w ->
            w.setIndent("  ")
            w.beginObject()
            w.name("format").value(FORMAT)
            w.name("version").value(VERSION.toLong())
            w.name("plays").beginArray()
            for (e in entries) writeEntry(w, e)
            w.endArray()
            w.endObject()
        }
    }

    /** One listen as an object; the backup file holds them the same way. */
    internal fun writeEntry(w: JsonWriter, e: HistoryEntry) {
        w.beginObject()
        w.name("playedAt").value(e.playedAt)
        e.msPlayed?.let { w.name("msPlayed").value(it) }
        e.title?.let { w.name("title").value(it) }
        e.artist?.let { w.name("artist").value(it) }
        e.albumArtist?.let { w.name("albumArtist").value(it) }
        e.album?.let { w.name("album").value(it) }
        e.durationMs?.let { w.name("durationMs").value(it) }
        e.path?.let { w.name("path").value(it) }
        w.endObject()
    }

    /** The listens in [input]; throws if it isn't a history file of a version this app reads. */
    fun read(input: InputStream): List<HistoryEntry> = JsonReader(input.bufferedReader()).use { r ->
        var format: String? = null
        var version = 0
        val entries = mutableListOf<HistoryEntry>()
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "format" -> format = r.nextString()
                "version" -> version = r.nextInt()
                "plays" -> {
                    r.beginArray()
                    while (r.hasNext()) readEntry(r)?.let(entries::add)
                    r.endArray()
                }
                else -> r.skipValue()
            }
        }
        r.endObject()
        require(format == FORMAT && version in 1..VERSION) { "Not a listening history file" }
        entries
    }

    /** A listen, or null for one without a time, which can't be placed. */
    internal fun readEntry(r: JsonReader): HistoryEntry? {
        var playedAt: Long? = null
        var msPlayed: Long? = null
        var title: String? = null
        var artist: String? = null
        var albumArtist: String? = null
        var album: String? = null
        var durationMs: Long? = null
        var path: String? = null
        r.beginObject()
        while (r.hasNext()) {
            val name = r.nextName()
            if (r.peek() == JsonToken.NULL) { r.nextNull(); continue }
            when (name) {
                "playedAt" -> playedAt = r.nextLong()
                "msPlayed" -> msPlayed = r.nextLong()
                "title" -> title = r.nextString()
                "artist" -> artist = r.nextString()
                "albumArtist" -> albumArtist = r.nextString()
                "album" -> album = r.nextString()
                "durationMs" -> durationMs = r.nextLong()
                "path" -> path = r.nextString()
                else -> r.skipValue()
            }
        }
        r.endObject()
        return playedAt?.let { HistoryEntry(it, msPlayed, title, artist, albumArtist, album, durationMs, path) }
    }
}

/** Saves the listening history to a file the user picks, and adds listens back from one. */
@Singleton
class ListeningHistory @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val db: RefrainDatabase,
) {
    private val dao = db.userData()

    /** Writes every listen to [uri]; returns how many, or null if the file couldn't be written. */
    suspend fun export(uri: Uri): Int? = withContext(Dispatchers.IO) {
        val entries = dao.allPlaysWithPaths().map {
            val p = it.play
            HistoryEntry(p.playedAt, p.msPlayed, p.title, p.artist, p.albumArtist, p.album, p.durationMs, it.path)
        }
        runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { HistoryFile.write(it, entries) } ?: return@runCatching null
            entries.size
        }.getOrNull()
    }

    /**
     * Adds the listens in [uri] that aren't here already; returns how many, or null if it isn't
     * a history file. Each is matched to a song in the library by where its file is, then by its
     * names; a song that isn't here keeps its names, so it still counts in stats.
     */
    suspend fun import(uri: Uri): Int? = withContext(Dispatchers.IO) {
        val entries = runCatching { context.contentResolver.openInputStream(uri)?.use(HistoryFile::read) }.getOrNull()
            ?: return@withContext null
        add(entries)
    }

    /** See [import]; returns how many were added. */
    internal suspend fun add(entries: List<HistoryEntry>): Int = db.withTransaction {
        val have = dao.allPlays().mapTo(HashSet()) { sameListen(it.playedAt, it.title) }
        val match = SongMatcher(db.songs().getAll())
        val adding = entries
            .filter { have.add(sameListen(it.playedAt, it.title)) }
            .map { e ->
                PlayEntity(
                    songId = match(e),
                    playedAt = e.playedAt,
                    msPlayed = e.msPlayed,
                    title = e.title,
                    artist = e.artist,
                    albumArtist = e.albumArtist,
                    album = e.album,
                    durationMs = e.durationMs,
                )
            }
        dao.insertPlays(adding)
        adding.size
    }

    /** Two records of one listen: the same moment and song. */
    private fun sameListen(playedAt: Long, title: String?) = "$playedAt\u001F${title?.lowercase().orEmpty()}"
}

/**
 * Finds the library's song for a listen from a history file: by the file's path, then by title,
 * artist and album. A listen of a song that isn't here gets an id of its own below zero, so it's
 * still told apart from other songs in stats, and never mistaken for a MediaStore id.
 */
internal class SongMatcher(songs: List<SongEntity>) {
    private val byPath = songs.associateBy({ SongKeys.path(it.relativePath, it.fileName) }, { it.id })
    private val byNames = HashMap<String, Long>().apply {
        for (s in songs) putIfAbsent(names(s.title, s.artist, s.album), s.id)
    }

    operator fun invoke(e: HistoryEntry): Long = invoke(e.path, e.title, e.artist, e.album)

    /**
     * The song at [path] (SongKeys.path), else the one with these names. A song that isn't here
     * is named by its names, or by its path when it has none (a like of a song that was already
     * gone when the backup was made), so two such songs don't share an id.
     */
    operator fun invoke(path: String?, title: String?, artist: String?, album: String?): Long {
        path?.let(byPath::get)?.let { return it }
        val names = names(title.orEmpty(), artist.orEmpty(), album.orEmpty())
        byNames[names]?.let { return it }
        val nameless = title.isNullOrBlank() && artist.isNullOrBlank() && album.isNullOrBlank()
        val key = if (nameless && path != null) path else names
        return -(key.hashCode().toLong() and 0x7fffffffL) - 1
    }

    private fun names(title: String, artist: String, album: String) =
        listOf(title, artist, album).joinToString("\u001F") { TagNormalizer.searchKey(it) }
}
