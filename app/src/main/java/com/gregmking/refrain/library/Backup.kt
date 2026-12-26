package com.gregmking.refrain.library

import android.content.Context
import android.net.Uri
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import android.util.Log
import androidx.room.withTransaction
import com.gregmking.refrain.di.ApplicationScope
import com.gregmking.refrain.library.db.BackupSongRow
import com.gregmking.refrain.library.db.LikedEntity
import com.gregmking.refrain.library.db.PlaylistEntity
import com.gregmking.refrain.library.db.PlaylistSongEntity
import com.gregmking.refrain.library.db.RefrainDatabase
import com.gregmking.refrain.library.db.SongKeyEntity
import com.gregmking.refrain.library.model.SongKeys
import com.gregmking.refrain.settings.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** A song as a backup names it: enough to find it again on another phone, or after a reinstall. */
data class SongRef(
    /** The file's folder and name, lowercased (SongKeys.path), when known. */
    val path: String?,
    val title: String?,
    val artist: String?,
    val album: String?,
    val durationMs: Long?,
)

data class LikeEntry(val likedAt: Long, val song: SongRef)

data class PlaylistBackup(val name: String, val createdAt: Long, val updatedAt: Long, val songs: List<SongRef>)

/** A music folder and whether it was switched on. */
data class FolderChoice(val path: String, val enabled: Boolean)

/** Everything the user made in Refrain, as one file holds it. */
data class BackupContents(
    val createdAt: Long,
    val settings: Map<String, Any>,
    val folders: List<FolderChoice>,
    val likes: List<LikeEntry>,
    val playlists: List<PlaylistBackup>,
    val plays: List<HistoryEntry>,
)

/**
 * The backup file: JSON, with likes, playlists, listening history and settings. Songs are named
 * by where their file is and by their names, never by this phone's media ids, so the file can be
 * restored on another phone, or before the music has been copied over. Listens are written as
 * in a listening history file.
 */
object BackupFile {
    const val FORMAT = "refrain-backup"
    const val VERSION = 1
    const val MIME = "application/json"

    fun write(out: OutputStream, b: BackupContents) {
        JsonWriter(out.bufferedWriter()).use { w ->
            w.setIndent("  ")
            w.beginObject()
            w.name("format").value(FORMAT)
            w.name("version").value(VERSION.toLong())
            w.name("createdAt").value(b.createdAt)
            w.name("settings").beginObject()
            for ((name, value) in b.settings.toSortedMap()) {
                when (value) {
                    is Boolean -> w.name(name).value(value)
                    is Number -> w.name(name).value(value)
                    is String -> w.name(name).value(value)
                }
            }
            w.endObject()
            w.name("folders").beginArray()
            for (f in b.folders) w.beginObject().name("path").value(f.path).name("enabled").value(f.enabled).endObject()
            w.endArray()
            w.name("likes").beginArray()
            for (l in b.likes) {
                w.beginObject()
                w.name("likedAt").value(l.likedAt)
                writeSong(w, l.song)
                w.endObject()
            }
            w.endArray()
            w.name("playlists").beginArray()
            for (p in b.playlists) {
                w.beginObject()
                w.name("name").value(p.name)
                w.name("createdAt").value(p.createdAt)
                w.name("updatedAt").value(p.updatedAt)
                w.name("songs").beginArray()
                for (s in p.songs) {
                    w.beginObject()
                    writeSong(w, s)
                    w.endObject()
                }
                w.endArray()
                w.endObject()
            }
            w.endArray()
            w.name("plays").beginArray()
            for (e in b.plays) HistoryFile.writeEntry(w, e)
            w.endArray()
            w.endObject()
        }
    }

    private fun writeSong(w: JsonWriter, s: SongRef) {
        s.title?.let { w.name("title").value(it) }
        s.artist?.let { w.name("artist").value(it) }
        s.album?.let { w.name("album").value(it) }
        s.durationMs?.let { w.name("durationMs").value(it) }
        s.path?.let { w.name("path").value(it) }
    }

    /** What [input] holds; throws if it isn't a backup file of a version this app reads. */
    fun read(input: InputStream): BackupContents = JsonReader(input.bufferedReader()).use { r ->
        var format: String? = null
        var version = 0
        var createdAt = 0L
        var settings: Map<String, Any> = emptyMap()
        val folders = mutableListOf<FolderChoice>()
        val likes = mutableListOf<LikeEntry>()
        val playlists = mutableListOf<PlaylistBackup>()
        val plays = mutableListOf<HistoryEntry>()
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "format" -> format = r.nextString()
                "version" -> version = r.nextInt()
                "createdAt" -> createdAt = r.nextLong()
                "settings" -> settings = readSettings(r)
                "folders" -> r.array { readFolder(r)?.let(folders::add) }
                "likes" -> r.array { readLike(r)?.let(likes::add) }
                "playlists" -> r.array { readPlaylist(r)?.let(playlists::add) }
                "plays" -> r.array { HistoryFile.readEntry(r)?.let(plays::add) }
                else -> r.skipValue()
            }
        }
        r.endObject()
        require(format == FORMAT && version in 1..VERSION) { "Not a Refrain backup" }
        BackupContents(createdAt, settings, folders, likes, playlists, plays)
    }

    private inline fun JsonReader.array(each: () -> Unit) {
        beginArray()
        while (hasNext()) each()
        endArray()
    }

    /** Booleans, whole numbers and text; anything else is skipped. */
    private fun readSettings(r: JsonReader): Map<String, Any> = buildMap {
        r.beginObject()
        while (r.hasNext()) {
            val name = r.nextName()
            when (r.peek()) {
                JsonToken.BOOLEAN -> put(name, r.nextBoolean())
                JsonToken.NUMBER -> r.nextString().toLongOrNull()?.let { put(name, it) }
                JsonToken.STRING -> put(name, r.nextString())
                else -> r.skipValue()
            }
        }
        r.endObject()
    }

    private fun readFolder(r: JsonReader): FolderChoice? {
        var path: String? = null
        var enabled: Boolean? = null
        r.obj { name ->
            when (name) {
                "path" -> { path = r.nextString() }
                "enabled" -> { enabled = r.nextBoolean() }
                else -> r.skipValue()
            }
        }
        return FolderChoice(path ?: return null, enabled ?: return null)
    }

    private fun readLike(r: JsonReader): LikeEntry? {
        var likedAt: Long? = null
        val song = SongFields()
        r.obj { name ->
            if (name == "likedAt") {
                likedAt = r.nextLong()
            } else {
                song.read(r, name)
            }
        }
        return LikeEntry(likedAt ?: return null, song.ref() ?: return null)
    }

    private fun readPlaylist(r: JsonReader): PlaylistBackup? {
        var name: String? = null
        var createdAt = 0L
        var updatedAt = 0L
        val songs = mutableListOf<SongRef>()
        r.obj { field ->
            when (field) {
                "name" -> { name = r.nextString() }
                "createdAt" -> { createdAt = r.nextLong() }
                "updatedAt" -> { updatedAt = r.nextLong() }
                "songs" -> r.array {
                    val song = SongFields()
                    r.obj { song.read(r, it) }
                    song.ref()?.let(songs::add)
                }
                else -> r.skipValue()
            }
        }
        return PlaylistBackup(name?.trim()?.ifEmpty { null } ?: return null, createdAt, updatedAt, songs)
    }

    /** Reads an object's fields, skipping nulls. */
    private inline fun JsonReader.obj(field: (String) -> Unit) {
        beginObject()
        while (hasNext()) {
            val name = nextName()
            if (peek() == JsonToken.NULL) nextNull() else field(name)
        }
        endObject()
    }

    private class SongFields {
        var path: String? = null
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var durationMs: Long? = null

        fun read(r: JsonReader, name: String) {
            when (name) {
                "path" -> path = r.nextString()
                "title" -> title = r.nextString()
                "artist" -> artist = r.nextString()
                "album" -> album = r.nextString()
                "durationMs" -> durationMs = r.nextLong()
                else -> r.skipValue()
            }
        }

        /** Null for a song with neither a path nor a title, which nothing could find again. */
        fun ref(): SongRef? =
            if (path == null && title == null) null else SongRef(path, title, artist, album, durationMs)
    }
}

/**
 * What a restore added. [folderChanges] are the file's folder switches that differ here, for the
 * caller to apply through LibraryRepository, which rescans. Switches for folders that aren't on
 * this phone yet are kept for the scan that finds them (PendingFolderChoices).
 */
data class RestoreResult(
    val likes: Int,
    val playlists: Int,
    val plays: Int,
    val settings: Boolean,
    val folderChanges: List<FolderChoice>,
)

/** Saves likes, playlists, listening history and settings to one file, and restores them from it. */
@Singleton
class Backup @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val db: RefrainDatabase,
    private val history: ListeningHistory,
    private val settings: SettingsRepository,
) {
    private val dao = db.userData()

    /** Writes the backup to [uri]; returns what it holds, or null if the file couldn't be written. */
    suspend fun export(uri: Uri): BackupContents? = withContext(Dispatchers.IO) {
        val contents = collect()
        runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { BackupFile.write(it, contents) } ?: return@runCatching null
            contents
        }.getOrNull()
    }

    /** Everything a backup holds, read in one transaction so the parts agree. */
    internal suspend fun collect(): BackupContents {
        val (likes, playlists, plays, folders) = db.withTransaction {
            val likes = dao.likesForBackup().map { LikeEntry(it.at, ref(it)) }
            val places = dao.playlistSongsForBackup().groupBy { it.listId }
            val playlists = dao.allPlaylists().map { p ->
                PlaylistBackup(p.name, p.createdAt, p.updatedAt, places[p.id].orEmpty().map(::ref))
            }
            val plays = dao.allPlaysWithPaths().map {
                val p = it.play
                HistoryEntry(p.playedAt, p.msPlayed, p.title, p.artist, p.albumArtist, p.album, p.durationMs, it.path)
            }
            val folders = db.folders().getAll().sortedBy { it.path }.map { FolderChoice(it.path, it.enabled) }
            Parts(likes, playlists, plays, folders)
        }
        return BackupContents(System.currentTimeMillis(), settings.choices(), folders, likes, playlists, plays)
    }

    private data class Parts(
        val likes: List<LikeEntry>,
        val playlists: List<PlaylistBackup>,
        val plays: List<HistoryEntry>,
        val folders: List<FolderChoice>,
    )

    private fun ref(row: BackupSongRow) =
        SongRef(row.path, row.title, row.artist, row.album, row.durationMs)

    /** Restores the backup in [uri]; null if it isn't a backup file. See [restore]. */
    suspend fun import(uri: Uri): RestoreResult? = withContext(Dispatchers.IO) {
        val contents = runCatching { context.contentResolver.openInputStream(uri)?.use(BackupFile::read) }.getOrNull()
            ?: return@withContext null
        restore(contents)
    }

    /**
     * Adds what [b] holds to what's here; nothing here is removed. Likes and listens already
     * here are skipped, and so is a playlist with the same name and songs as one here. Settings
     * take the file's values; folder switches that differ are returned, not applied.
     *
     * Songs are found as a listening history import finds them: by path, then by unambiguous
     * names and length. A missing or ambiguous song keeps its place under an id of its own,
     * with a key that lets the next scan move it when its file turns up (see relinkSongs).
     */
    internal suspend fun restore(b: BackupContents): RestoreResult {
        val result = db.withTransaction {
            val match = SongMatcher(db.songs().getAll())
            // Keep an established but missing song's exact path under its own id until a
            // scan can relink it. Re-importing when a names/length match becomes unique must
            // not create a second like or playlist while the old reference remains orphaned.
            val known = dao.orphanKeys().groupBy { it.pathKey }
            val keys = HashMap<Long, SongKeyEntity>()
            fun idOf(s: SongRef): Long {
                val normPath = s.path?.takeIf { it.isNotBlank() }?.lowercase(Locale.ROOT)
                normPath?.let { known[it]?.singleOrNull() }?.let { return it.songId }
                val found = match(s.path, s.title, s.artist, s.album, s.durationMs)
                if (found >= 0 || normPath == null) return found
                val existing = keys[found]
                if (existing == null || (existing.tagKey.isEmpty() && s.title != null)) {
                    keys[found] = keyOf(found, s, normPath)
                }
                return found
            }

            val liked = dao.likedIds().toHashSet()
            val likes = b.likes.map { LikedEntity(idOf(it.song), it.likedAt) }.filter { liked.add(it.songId) }
            dao.likeIfNew(likes)

            val here = dao.allPlaylists().map { it.name.trim().lowercase(Locale.ROOT) to dao.playlistSongIds(it.id) }.toHashSet()
            var playlists = 0
            for (p in b.playlists) {
                val ids = p.songs.map(::idOf)
                if (!here.add(p.name.trim().lowercase(Locale.ROOT) to ids)) continue
                val now = System.currentTimeMillis()
                val created = p.createdAt.takeIf { it > 0 } ?: now
                val id = dao.insertPlaylist(PlaylistEntity(name = p.name, createdAt = created, updatedAt = p.updatedAt.takeIf { it > 0 } ?: created))
                dao.insertPlaylistSongs(ids.mapIndexed { i, song -> PlaylistSongEntity(id, i, song) })
                playlists++
            }

            val plays = history.add(b.plays) { e ->
                idOf(SongRef(e.path, e.title, e.artist, e.album, e.durationMs))
            }

            dao.addKeys(keys.values.toList())
            val folders = db.folders().getAll().associate { it.path to it.enabled }
            val folderChanges = b.folders.filter { f -> folders[f.path]?.let { it != f.enabled } == true }
            RestoreResult(likes.size, playlists, plays, settings = b.settings.isNotEmpty(), folderChanges)
        }
        if (b.settings.isNotEmpty()) settings.restoreChoices(b.settings)
        val here = db.folders().getAll().mapTo(HashSet()) { it.path }
        settings.addPendingFolders(b.folders.filter { it.path !in here }.associate { it.path to it.enabled })
        return result
    }

    /** How the next scan recognises a song that isn't here yet: its path, and its names in that folder. */
    private fun keyOf(id: Long, s: SongRef, path: String): SongKeyEntity {
        val folder = path.substringBeforeLast('/', "")
        val tags = if (s.title == null) "" else
            SongKeys.tags(folder, s.title, s.artist.orEmpty(), s.album.orEmpty(), s.durationMs ?: 0)
        return SongKeyEntity(id, path, tags)
    }
}

/** Which backup operation is currently running, if any. */
enum class BackupActivity { BackingUp, Restoring }

/** Completed backup or restore result, delivered to the shell snackbar host. */
sealed interface BackupOutcome {
    data class BackedUp(val contents: BackupContents?) : BackupOutcome
    data class Restored(val result: RestoreResult?) : BackupOutcome
}

/**
 * Runs backup and restore on [@ApplicationScope] with a single-flight busy guard so navigating
 * away from Settings or rotating never aborts a write/restore mid-flight or drops its confirmation.
 */
@Singleton
class BackupCoordinator @Inject constructor(
    @ApplicationScope private val appScope: CoroutineScope,
    private val backup: Backup,
    private val library: LibraryRepository,
) {
    private val _activity = MutableStateFlow<BackupActivity?>(null)
    val activity: StateFlow<BackupActivity?> = _activity.asStateFlow()

    private val _outcomes = Channel<BackupOutcome>(Channel.BUFFERED)
    val outcomes: Flow<BackupOutcome> = _outcomes.receiveAsFlow()

    /** Starts a backup to [uri] if idle; returns false if another backup/restore is already running. */
    fun backUp(uri: Uri): Boolean {
        if (!_activity.compareAndSet(null, BackupActivity.BackingUp)) return false
        appScope.launch {
            val result = try {
                backup.export(uri)
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("BackupCoordinator", "Backup failed", e)
                null
            } finally {
                _activity.value = null
            }
            _outcomes.trySend(BackupOutcome.BackedUp(result))
        }
        return true
    }

    /** Starts a restore from [uri] if idle; returns false if another backup/restore is already running. */
    fun restore(uri: Uri): Boolean {
        if (!_activity.compareAndSet(null, BackupActivity.Restoring)) return false
        appScope.launch {
            val result = try {
                backup.import(uri)?.also { imported ->
                    imported.folderChanges.forEach { library.setFolderEnabled(it.path, it.enabled) }
                }
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("BackupCoordinator", "Restore failed", e)
                null
            } finally {
                _activity.value = null
            }
            _outcomes.trySend(BackupOutcome.Restored(result))
        }
        return true
    }
}
