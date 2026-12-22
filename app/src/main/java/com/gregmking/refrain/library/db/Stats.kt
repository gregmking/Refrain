package com.gregmking.refrain.library.db

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/*
 * Listening stats, read from the play history. Every query takes a time range in epoch
 * milliseconds, [from] inclusive and [to] exclusive. Songs, artists and albums are told apart by
 * the names each listen copied in (PlayEntity), so a song whose file has since gone still counts;
 * the joins to the library only add what's needed to show and open it, when it's still there.
 * A listen from before its length was kept counts as the whole song.
 */

/** Totals over a range. */
data class ListenTotals(
    val plays: Int,
    val ms: Long,
    val songs: Int,
    val artists: Int,
    /** Some listens predate timing, so [ms] is partly an estimate. */
    val estimated: Boolean,
)

/** A song's listens over a range; [albumId] is null when it's no longer in the library. */
data class TopSong(
    val songId: Long,
    val title: String,
    val artist: String?,
    val plays: Int,
    val ms: Long,
    val albumId: Long?,
    /** When it was last played: breaks ties, and picks which listen's names to show. */
    val lastPlayed: Long,
)

/** An artist's listens over a range; [artistId] is null when they're no longer in the library. */
data class TopArtist(
    val name: String,
    val plays: Int,
    val ms: Long,
    val artistId: Long?,
    val artKey: String?,
)

/** An album's listens over a range; [albumId] is null when it's no longer in the library. */
data class TopAlbum(
    val title: String,
    val artist: String?,
    val plays: Int,
    val ms: Long,
    val albumId: Long?,
    val artKey: String?,
    val seedColor: Int?,
)

/** When a listen began, and how long it played. */
data class ListenTime(val playedAt: Long, val ms: Long)

/** Changes whenever a listen is added or an in-progress listen's played time grows. */
data class PlayStamp(val count: Int, val totalMs: Long)

@Dao
interface StatsDao {
    /** Changes with each new listen and whenever an in-progress listen's time grows. */
    @Query("SELECT COUNT(*) AS count, COALESCE(SUM(COALESCE(msPlayed, durationMs, 0)), 0) AS totalMs FROM play")
    fun observeStamp(): Flow<PlayStamp>

    @Query(
        """SELECT COUNT(*) AS plays, COALESCE(SUM(COALESCE(msPlayed, durationMs, 0)), 0) AS ms,
             COUNT(DISTINCT songId) AS songs, COUNT(DISTINCT LOWER(albumArtist)) AS artists,
             COALESCE(MAX(msPlayed IS NULL), 0) AS estimated
           FROM play WHERE playedAt >= :from AND playedAt < :to""",
    )
    suspend fun totals(from: Long, to: Long): ListenTotals

    // The bare title and artist come from the latest listen in each group (SQLite's MAX rule),
    // so a song retagged since shows as it's named now.
    @Query(
        """SELECT p.songId AS songId, p.title AS title, p.artist AS artist, MAX(p.playedAt) AS lastPlayed,
             COUNT(*) AS plays, SUM(COALESCE(p.msPlayed, p.durationMs, 0)) AS ms, s.albumId AS albumId
           FROM play p LEFT JOIN song s ON s.id = p.songId
           WHERE p.playedAt >= :from AND p.playedAt < :to AND p.title IS NOT NULL
           GROUP BY p.songId ORDER BY plays DESC, ms DESC, lastPlayed DESC LIMIT :limit""",
    )
    suspend fun topSongs(from: Long, to: Long, limit: Int): List<TopSong>

    // Artists rank by time, the figure shown beside each; songs and albums by plays, as theirs is.
    @Query(
        """SELECT p.name, p.plays, p.ms, a.id AS artistId, a.artKey AS artKey
           FROM (
             SELECT albumArtist AS name, COUNT(*) AS plays, SUM(COALESCE(msPlayed, durationMs, 0)) AS ms
             FROM play
             WHERE playedAt >= :from AND playedAt < :to AND albumArtist IS NOT NULL
             GROUP BY albumArtist COLLATE NOCASE
           ) p
           LEFT JOIN (
             SELECT name, id, artKey, MAX(songCount) AS maxSongs
             FROM artist
             GROUP BY name COLLATE NOCASE
           ) a ON a.name = p.name COLLATE NOCASE
           ORDER BY p.ms DESC, p.plays DESC LIMIT :limit""",
    )
    suspend fun topArtists(from: Long, to: Long, limit: Int): List<TopArtist>

    @Query(
        """SELECT p.title, p.artist, p.plays, p.ms, al.id AS albumId, al.artKey AS artKey, al.seedColor AS seedColor
           FROM (
             SELECT album AS title, albumArtist AS artist, COUNT(*) AS plays, SUM(COALESCE(msPlayed, durationMs, 0)) AS ms
             FROM play
             WHERE playedAt >= :from AND playedAt < :to AND album IS NOT NULL
             GROUP BY album COLLATE NOCASE, albumArtist COLLATE NOCASE
           ) p
           LEFT JOIN (
             SELECT title, artistName, id, artKey, seedColor, MAX(songCount) AS maxSongs
             FROM album
             GROUP BY title COLLATE NOCASE, artistName COLLATE NOCASE
           ) al ON al.title = p.title COLLATE NOCASE AND al.artistName = p.artist COLLATE NOCASE
           ORDER BY p.plays DESC, p.ms DESC LIMIT :limit""",
    )
    suspend fun topAlbums(from: Long, to: Long, limit: Int): List<TopAlbum>

    @Query(
        """SELECT playedAt, COALESCE(msPlayed, durationMs, 0) AS ms FROM play
           WHERE playedAt >= :from AND playedAt < :to ORDER BY playedAt""",
    )
    suspend fun times(from: Long, to: Long): List<ListenTime>

    /** Artists first heard in the range. */
    @Query(
        """SELECT COUNT(*) FROM (SELECT MIN(playedAt) AS firstAt FROM play WHERE albumArtist IS NOT NULL
             GROUP BY albumArtist COLLATE NOCASE) WHERE firstAt >= :from AND firstAt < :to""",
    )
    suspend fun newArtists(from: Long, to: Long): Int

    /** Distinct UTC calendar years that contain plays (used as candidates for local-zone year checks). */
    @Query(
        """SELECT DISTINCT CAST(strftime('%Y', playedAt / 1000, 'unixepoch') AS INTEGER)
           FROM play WHERE strftime('%Y', playedAt / 1000, 'unixepoch') IS NOT NULL""",
    )
    suspend fun utcPlayYears(): List<Int>

    /** Whether any listen falls in [from] (inclusive) to [to] (exclusive). */
    @Query("SELECT EXISTS(SELECT 1 FROM play WHERE playedAt >= :from AND playedAt < :to)")
    suspend fun hasPlay(from: Long, to: Long): Boolean
}
