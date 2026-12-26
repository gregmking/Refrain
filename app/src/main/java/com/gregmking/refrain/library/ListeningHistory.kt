package com.gregmking.refrain.library

import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import androidx.room.withTransaction
import com.gregmking.refrain.library.db.PlayEntity
import com.gregmking.refrain.library.db.RefrainDatabase
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.library.model.SongKeys
import com.gregmking.refrain.library.model.TagNormalizer
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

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

/** JSON entry serialization for listens inside a [BackupFile]. */
object HistoryFile {
    /** One listen as an object inside a backup file. */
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

/** Merges listening history entries from a backup into the local database. */
@Singleton
class ListeningHistory @Inject constructor(
    private val db: RefrainDatabase,
) {
    private val dao = db.userData()

    /**
     * Adds the listens in [entries] that aren't here already; returns how many were added.
     * Each is matched to a song in the library by where its file is, then by unambiguous
     * names and length; a song that isn't here keeps its names, so it still counts in stats.
     */
    internal suspend fun add(
        entries: List<HistoryEntry>,
        resolveId: ((HistoryEntry) -> Long)? = null,
    ): Int = db.withTransaction {
        val have = dao.allPlays().mapTo(HashSet()) { sameListen(it.playedAt, it.title) }
        val idOf = resolveId ?: SongMatcher(db.songs().getAll()).let { match -> { e: HistoryEntry -> match(e) } }
        val adding = entries
            .filter { have.add(sameListen(it.playedAt, it.title)) }
            .map { e ->
                PlayEntity(
                    songId = idOf(e),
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
    private fun sameListen(playedAt: Long, title: String?) = "$playedAt\u001F${title?.lowercase(Locale.ROOT).orEmpty()}"
}

/**
 * Finds the library's song for a listen from a history file: by the file's path, then by title,
 * artist, album and length when known. A missing or ambiguous song gets an id of its own below
 * zero, so it's still told apart from other songs in stats and never mistaken for a MediaStore id.
 */
internal class SongMatcher(songs: List<SongEntity>) {
    private val byPath = songs.associateBy({ SongKeys.path(it.relativePath, it.fileName) }, { it.id })
    private val byNames = songs.groupBy { names(it.title, it.artist, it.album) }

    operator fun invoke(e: HistoryEntry): Long = invoke(e.path, e.title, e.artist, e.album, e.durationMs)

    /**
     * The song at [path] (SongKeys.path), else an unambiguous match by names and [durationMs].
     * A song that isn't here or cannot be distinguished from other versions gets a stable
     * negative 64-bit id from its normalized path when known (so distinct files sharing tags
     * stay separate), else from its names.
     */
    operator fun invoke(path: String?, title: String?, artist: String?, album: String?, durationMs: Long? = null): Long {
        val normPath = path?.takeIf { it.isNotBlank() }?.lowercase(Locale.ROOT)
        normPath?.let(byPath::get)?.let { return it }
        val hasNames = !title.isNullOrBlank() || !artist.isNullOrBlank() || !album.isNullOrBlank()
        val names = names(title.orEmpty(), artist.orEmpty(), album.orEmpty())
        if (hasNames) matchingVersion(byNames[names].orEmpty(), durationMs)?.let { return it.id }
        val key = if (normPath != null) "path:$normPath" else "names:$names"
        return -(TagNormalizer.stableId(key) and Long.MAX_VALUE) - 1
    }

    private fun matchingVersion(candidates: List<SongEntity>, durationMs: Long?): SongEntity? {
        // Old history/backup entries can lack a length. Names alone are safe only when unique.
        if (durationMs == null || durationMs <= 0) return candidates.singleOrNull()
        candidates.singleOrNull()?.takeIf { it.durationMs <= 0 }?.let { return it }
        // The same recording may differ slightly in length due to container/metadata rounding.
        // More than one compatible duration leaves the match ambiguous, regardless of ordering.
        return candidates.singleOrNull { it.durationMs > 0 && abs(it.durationMs - durationMs) <= DURATION_TOLERANCE_MS }
    }

    private fun names(title: String, artist: String, album: String) =
        listOf(title, artist, album).joinToString("\u001F") { TagNormalizer.searchKey(it) }

    private companion object {
        const val DURATION_TOLERANCE_MS = 1_000L
    }
}
