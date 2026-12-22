package com.gregmking.refrain.library

import androidx.room.withTransaction
import com.gregmking.refrain.library.db.LikedEntity
import com.gregmking.refrain.library.db.PlayEntity
import com.gregmking.refrain.library.db.PlaylistEntity
import com.gregmking.refrain.library.db.PlaylistSongEntity
import com.gregmking.refrain.library.db.PlaylistSummary
import com.gregmking.refrain.library.db.PlaylistTrack
import com.gregmking.refrain.library.db.RefrainDatabase
import com.gregmking.refrain.library.db.SongEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/** The lists the Playlists tab opens with. Negative ids, so they never clash with a playlist's. */
enum class SmartList(val id: Long) {
    Liked(-1), RecentlyAdded(-2), RecentlyPlayed(-3);

    companion object {
        fun of(id: Long): SmartList? = entries.firstOrNull { it.id == id }
    }
}

/** Likes, play history and playlists: what the user made, as opposed to the scanned library. */
@Singleton
class UserDataRepository @Inject constructor(private val db: RefrainDatabase) {
    private val dao = db.userData()

    val likedIds: Flow<Set<Long>> = dao.observeLikedIds().map { it.toSet() }
    val playlists: Flow<List<PlaylistSummary>> = dao.observePlaylists()
    private val _editingPlaylists = MutableStateFlow<Set<Long>>(emptySet())
    /** Playlists with an in-flight position mutation (reorder/remove), so overlapping edits don't collide. */
    val editingPlaylists: StateFlow<Set<Long>> = _editingPlaylists.asStateFlow()

    suspend fun setLiked(songId: Long, liked: Boolean) {
        if (liked) dao.like(LikedEntity(songId, System.currentTimeMillis())) else dao.unlike(songId)
    }

    /** Adds a listen of [songId] to the history, [playedMs] into it; returns its row, for [extendPlay]. */
    suspend fun recordPlay(songId: Long, playedMs: Long): Long {
        val now = System.currentTimeMillis()
        // A song opened from another app isn't in the library, so has no names to copy.
        val play = dao.newPlayOf(songId, now, playedMs) ?: PlayEntity(songId = songId, playedAt = now, msPlayed = playedMs)
        return dao.insertPlay(play)
    }

    /** The listen in [row] has now played for [playedMs]. */
    suspend fun extendPlay(row: Long, playedMs: Long) = dao.extendPlay(row, playedMs)

    /** A smart list's songs, in its order. */
    fun songs(list: SmartList): Flow<List<SongEntity>> = when (list) {
        SmartList.Liked -> dao.observeLikedSongs()
        SmartList.RecentlyPlayed -> dao.observeRecentlyPlayed(RECENT_LIMIT)
        SmartList.RecentlyAdded -> db.songs().observeRecentlyAdded(RECENT_LIMIT)
    }

    /** An artist's liked songs, most recently liked first. */
    fun likedBy(artistId: Long): Flow<List<SongEntity>> = dao.observeLikedSongsBy(artistId)

    /** A smart list's song count, without loading or sorting the songs. */
    fun songCount(list: SmartList): Flow<Int> = when (list) {
        SmartList.Liked -> dao.observeLikedCount()
        SmartList.RecentlyPlayed -> dao.observeRecentlyPlayedCount().map { it.coerceAtMost(RECENT_LIMIT) }
        SmartList.RecentlyAdded -> db.songs().observeCount().map { it.coerceAtMost(RECENT_LIMIT) }
    }

    fun playlist(id: Long): Flow<PlaylistEntity?> = dao.observePlaylist(id)
    fun tracks(playlistId: Long): Flow<List<PlaylistTrack>> = dao.observePlaylistTracks(playlistId)
    suspend fun playlistSongs(playlistId: Long): List<SongEntity> = tracks(playlistId).first().map { it.song }
    suspend fun playlistName(id: Long): String? = dao.playlist(id)?.name

    suspend fun createPlaylist(name: String, songIds: List<Long> = emptyList()): Long = db.withTransaction {
        val now = System.currentTimeMillis()
        val id = dao.insertPlaylist(PlaylistEntity(name = name.trim(), createdAt = now, updatedAt = now))
        dao.insertPlaylistSongs(songIds.mapIndexed { i, song -> PlaylistSongEntity(id, i, song) })
        id
    }

    /** Adds the songs not already in the playlist, at the end. Returns how many were added. */
    suspend fun addToPlaylist(playlistId: Long, songIds: List<Long>): Int = db.withTransaction {
        val existing = dao.playlistSongIds(playlistId)
        val present = existing.toHashSet()
        val adding = songIds.distinct().filter { it !in present }
        dao.insertPlaylistSongs(adding.mapIndexed { i, song -> PlaylistSongEntity(playlistId, existing.size + i, song) })
        if (adding.isNotEmpty()) dao.touchPlaylist(playlistId, System.currentTimeMillis())
        adding.size
    }

    /** Puts the playlist in [songIds]' order, as after a drag or a removal. */
    suspend fun setPlaylistSongs(playlistId: Long, songIds: List<Long>) = db.withTransaction {
        dao.clearPlaylist(playlistId)
        dao.insertPlaylistSongs(songIds.mapIndexed { i, song -> PlaylistSongEntity(playlistId, i, song) })
        dao.touchPlaylist(playlistId, System.currentTimeMillis())
    }

    /**
     * Puts the entries at stored [order] positions in that order, after a drag. The playlist
     * screen only shows songs that are in the library, so [order] may name fewer entries than
     * are stored: the rest (deleted files, folders switched off) keep their places.
     * Returns whether the stored order changed.
     */
    suspend fun reorderPlaylist(playlistId: Long, order: List<Int>): Boolean = withPlaylistEdit(playlistId, onBusy = { false }) {
        db.withTransaction {
            val ids = dao.playlistSongIds(playlistId)
            val reordered = reorderedSlots(ids, order) ?: return@withTransaction false
            if (reordered == ids) return@withTransaction false
            setPlaylistSongs(playlistId, reordered)
            true
        }
    }

    /** Removes the entry at stored [position] (a [PlaylistTrack.position], not a row index); returns its id, or null if missing/busy. */
    suspend fun removeFromPlaylist(playlistId: Long, position: Int): Long? = withPlaylistEdit(playlistId, onBusy = { null }) {
        db.withTransaction {
            val ids = dao.playlistSongIds(playlistId).toMutableList()
            if (position !in ids.indices) return@withTransaction null
            val removed = ids.removeAt(position)
            setPlaylistSongs(playlistId, ids)
            removed
        }
    }

    private inline fun <T> withPlaylistEdit(playlistId: Long, onBusy: () -> T, block: () -> T): T {
        while (true) {
            val current = _editingPlaylists.value
            if (playlistId in current) return onBusy()
            if (_editingPlaylists.compareAndSet(current, current + playlistId)) break
        }
        return try {
            block()
        } finally {
            _editingPlaylists.update { it - playlistId }
        }
    }

    /** Undoes [removeFromPlaylist]: puts [songId] back at [position], or at the end if the list has since shrunk. */
    suspend fun insertIntoPlaylist(playlistId: Long, position: Int, songId: Long) = db.withTransaction {
        val ids = dao.playlistSongIds(playlistId).toMutableList()
        ids.add(position.coerceIn(0, ids.size), songId)
        setPlaylistSongs(playlistId, ids)
    }

    suspend fun renamePlaylist(id: Long, name: String) = dao.renamePlaylist(id, name.trim(), System.currentTimeMillis())

    suspend fun deletePlaylist(id: Long) = db.withTransaction {
        dao.clearPlaylist(id)
        dao.deletePlaylist(id)
    }

    private companion object {
        const val RECENT_LIMIT = 100
    }
}

/**
 * [ids] with the entries at the positions in [order] rearranged into that order, every other
 * entry left where it was; null when [order] names a position twice or one that isn't there.
 */
internal fun reorderedSlots(ids: List<Long>, order: List<Int>): List<Long>? {
    if (order.any { it !in ids.indices } || order.toSet().size != order.size) return null
    val result = ids.toMutableList()
    order.sorted().forEachIndexed { i, slot -> result[slot] = ids[order[i]] }
    return result
}
