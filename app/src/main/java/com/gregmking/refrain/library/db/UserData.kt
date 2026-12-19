package com.gregmking.refrain.library.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/*
 * What the user made: likes, play history and playlists. Unlike the song, album and artist
 * tables, these aren't a cache of the device's music and can't be rebuilt by a scan, so every
 * migration must keep them. They refer to songs by MediaStore id without a foreign key, so a
 * song that's gone for a while (an SD card out, a folder switched off) keeps its place.
 *
 * MediaStore ids aren't forever: a file copied back, or storage re-indexed, comes back with a new
 * one. [SongKeyEntity] remembers how to recognise each song, and a scan moves the likes, plays
 * and playlist places of a vanished id to the song that replaced it.
 */

/** How to recognise a song again under a new id; see SongKeys. Kept while anything refers to it. */
@Entity(tableName = "song_key", indices = [Index("pathKey"), Index("tagKey")])
data class SongKeyEntity(
    @PrimaryKey val songId: Long,
    val pathKey: String,
    val tagKey: String,
)

@Entity(tableName = "liked")
data class LikedEntity(
    @PrimaryKey val songId: Long,
    val likedAt: Long,
)

/**
 * One listen: counted once a song has played for 30 seconds, or half its length if shorter.
 *
 * The rest is what listening stats and the yearly recap need. [msPlayed] is how long it actually
 * played, growing until the next song; null on listens from before it was kept, which stats
 * estimate from [durationMs]. The song's names are copied in when it's counted, so a listen
 * still means something after its file is gone; null where the song was already gone when the
 * copy was made (listens from before version 11).
 */
@Entity(tableName = "play", indices = [Index("songId"), Index("playedAt")])
data class PlayEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: Long,
    val playedAt: Long,
    val msPlayed: Long? = null,
    val title: String? = null,
    /** The track artist, as shown under the title. */
    val artist: String? = null,
    /** The artist whose page the song is on (the album's artist), which stats rank. */
    val albumArtist: String? = null,
    val album: String? = null,
    val durationMs: Long? = null,
)

/** A listen and its file's [com.gregmking.refrain.library.model.SongKeys.path], if known. */
data class PlayWithPath(
    @Embedded val play: PlayEntity,
    val path: String?,
)

@Entity(tableName = "playlist")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "playlist_song",
    primaryKeys = ["playlistId", "position"],
    foreignKeys = [ForeignKey(PlaylistEntity::class, ["id"], ["playlistId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("songId")],
)
data class PlaylistSongEntity(
    val playlistId: Long,
    val position: Int,
    val songId: Long,
)

/**
 * A like or a playlist place as a backup file holds it: the song's names, when it's in the
 * library, and where its file is, when that's known. [at] is when it was liked, or the place in
 * the playlist; [listId] is the playlist, 0 for a like.
 */
data class BackupSongRow(
    val listId: Long,
    val at: Long,
    val title: String?,
    val artist: String?,
    val album: String?,
    val durationMs: Long?,
    val path: String?,
)

/** A playlist with what its row needs: songs still in the library, and the first one's album for art. */
data class PlaylistSummary(
    @Embedded val playlist: PlaylistEntity,
    val songCount: Int,
    val firstAlbumId: Long?,
)

/** A song at its place in a playlist; the same song can be in a playlist twice. */
data class PlaylistTrack(
    @Embedded val song: SongEntity,
    val position: Int,
)

@Dao
interface UserDataDao {
    // Likes
    @Query("SELECT songId FROM liked")
    fun observeLikedIds(): Flow<List<Long>>

    @Upsert suspend fun like(liked: LikedEntity)

    @Query("DELETE FROM liked WHERE songId = :songId")
    suspend fun unlike(songId: Long)

    @Query("SELECT song.* FROM song JOIN liked ON liked.songId = song.id ORDER BY liked.likedAt DESC")
    fun observeLikedSongs(): Flow<List<SongEntity>>

    @Query("SELECT COUNT(*) FROM song JOIN liked ON liked.songId = song.id")
    fun observeLikedCount(): Flow<Int>

    @Query("SELECT song.* FROM song JOIN liked ON liked.songId = song.id WHERE song.artistId = :artistId ORDER BY liked.likedAt DESC")
    fun observeLikedSongsBy(artistId: Long): Flow<List<SongEntity>>

    // Play history
    @Insert suspend fun insertPlay(play: PlayEntity): Long

    @Insert suspend fun insertPlays(plays: List<PlayEntity>)

    /** A new listen of [songId] with its names copied in from the library; null if it isn't there. */
    @Query(
        """SELECT 0 AS id, s.id AS songId, :playedAt AS playedAt, :msPlayed AS msPlayed, s.title, s.artist,
             COALESCE(a.name, s.artist) AS albumArtist, s.album, s.durationMs
           FROM song s LEFT JOIN artist a ON a.id = s.artistId WHERE s.id = :songId""",
    )
    suspend fun newPlayOf(songId: Long, playedAt: Long, msPlayed: Long): PlayEntity?

    /** A listen went on: never shrinks, so a late write of an older total can't undo a newer one. */
    @Query("UPDATE play SET msPlayed = MAX(COALESCE(msPlayed, 0), :msPlayed) WHERE id = :id")
    suspend fun extendPlay(id: Long, msPlayed: Long)

    @Query("SELECT * FROM play ORDER BY playedAt")
    suspend fun allPlays(): List<PlayEntity>

    /** Every listen with where its file is, when that's known, for a history file. */
    @Query("SELECT p.*, k.pathKey AS path FROM play p LEFT JOIN song_key k ON k.songId = p.songId ORDER BY p.playedAt")
    suspend fun allPlaysWithPaths(): List<PlayWithPath>


    @Query(
        """SELECT song.* FROM song
           JOIN (SELECT songId, MAX(playedAt) AS lastPlayed FROM play GROUP BY songId) p ON p.songId = song.id
           ORDER BY p.lastPlayed DESC LIMIT :limit""",
    )
    fun observeRecentlyPlayed(limit: Int): Flow<List<SongEntity>>

    @Query("SELECT COUNT(DISTINCT play.songId) FROM play JOIN song ON song.id = play.songId")
    fun observeRecentlyPlayedCount(): Flow<Int>

    // Playlists
    @Query(
        """SELECT playlist.*,
             (SELECT COUNT(*) FROM playlist_song ps JOIN song s ON s.id = ps.songId WHERE ps.playlistId = playlist.id) AS songCount,
             (SELECT s.albumId FROM playlist_song ps JOIN song s ON s.id = ps.songId
                WHERE ps.playlistId = playlist.id ORDER BY ps.position LIMIT 1) AS firstAlbumId
           FROM playlist ORDER BY name COLLATE NOCASE""",
    )
    fun observePlaylists(): Flow<List<PlaylistSummary>>

    @Query("SELECT * FROM playlist WHERE id = :id")
    fun observePlaylist(id: Long): Flow<PlaylistEntity?>

    @Query("SELECT * FROM playlist WHERE id = :id")
    suspend fun playlist(id: Long): PlaylistEntity?

    @Query(
        """SELECT song.*, ps.position AS position FROM playlist_song ps
           JOIN song ON song.id = ps.songId WHERE ps.playlistId = :id ORDER BY ps.position""",
    )
    fun observePlaylistTracks(id: Long): Flow<List<PlaylistTrack>>

    @Query("SELECT songId FROM playlist_song WHERE playlistId = :id ORDER BY position")
    suspend fun playlistSongIds(id: Long): List<Long>

    @Insert suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("UPDATE playlist SET name = :name, updatedAt = :now WHERE id = :id")
    suspend fun renamePlaylist(id: Long, name: String, now: Long)

    @Query("UPDATE playlist SET updatedAt = :now WHERE id = :id")
    suspend fun touchPlaylist(id: Long, now: Long)

    @Query("DELETE FROM playlist WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    @Insert suspend fun insertPlaylistSongs(songs: List<PlaylistSongEntity>)

    @Query("DELETE FROM playlist_song WHERE playlistId = :id")
    suspend fun clearPlaylist(id: Long)

    // Backup
    @Query(
        """SELECT 0 AS listId, l.likedAt AS at, s.title, s.artist, s.album, s.durationMs, k.pathKey AS path
           FROM liked l LEFT JOIN song s ON s.id = l.songId LEFT JOIN song_key k ON k.songId = l.songId
           ORDER BY l.likedAt""",
    )
    suspend fun likesForBackup(): List<BackupSongRow>

    @Query(
        """SELECT ps.playlistId AS listId, ps.position AS at, s.title, s.artist, s.album, s.durationMs, k.pathKey AS path
           FROM playlist_song ps LEFT JOIN song s ON s.id = ps.songId LEFT JOIN song_key k ON k.songId = ps.songId
           ORDER BY ps.playlistId, ps.position""",
    )
    suspend fun playlistSongsForBackup(): List<BackupSongRow>

    @Query("SELECT * FROM playlist ORDER BY createdAt")
    suspend fun allPlaylists(): List<PlaylistEntity>

    @Query("SELECT songId FROM liked")
    suspend fun likedIds(): List<Long>

    @Query("SELECT * FROM song_key")
    suspend fun allKeys(): List<SongKeyEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun likeIfNew(likes: List<LikedEntity>): List<Long>

    /** Keys for songs a backup named that aren't here yet; never replaces a key the library wrote. */
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addKeys(keys: List<SongKeyEntity>)

    // Following songs to new ids
    @Upsert suspend fun upsertKeys(keys: List<SongKeyEntity>)

    /** Keys of songs that are gone from the library but that likes, plays or a playlist still name. */
    @Query(
        """SELECT * FROM song_key WHERE songId NOT IN (SELECT id FROM song) AND (
             songId IN (SELECT songId FROM liked) OR songId IN (SELECT songId FROM playlist_song)
             OR songId IN (SELECT songId FROM play))""",
    )
    suspend fun orphanKeys(): List<SongKeyEntity>

    @Query("SELECT k.songId FROM song_key k JOIN song s ON s.id = k.songId WHERE k.pathKey = :key LIMIT 2")
    suspend fun songsAtPath(key: String): List<Long>

    @Query("SELECT k.songId FROM song_key k JOIN song s ON s.id = k.songId WHERE k.tagKey = :key LIMIT 2")
    suspend fun songsWithTags(key: String): List<Long>

    // If the new id is already liked, the old like just goes.
    @Query("UPDATE OR IGNORE liked SET songId = :to WHERE songId = :from")
    suspend fun moveLike(from: Long, to: Long)

    @Query("DELETE FROM liked WHERE songId = :songId")
    suspend fun deleteLike(songId: Long)

    @Query("UPDATE play SET songId = :to WHERE songId = :from")
    suspend fun movePlays(from: Long, to: Long)

    @Query("UPDATE playlist_song SET songId = :to WHERE songId = :from")
    suspend fun movePlaylistPlaces(from: Long, to: Long)

    @Query("DELETE FROM song_key WHERE songId = :songId")
    suspend fun deleteKey(songId: Long)

    /** Keys of songs that are gone and that nothing refers to any more. */
    @Query(
        """DELETE FROM song_key WHERE songId NOT IN (SELECT id FROM song)
             AND songId NOT IN (SELECT songId FROM liked) AND songId NOT IN (SELECT songId FROM playlist_song)
             AND songId NOT IN (SELECT songId FROM play)""",
    )
    suspend fun pruneKeys()
}
