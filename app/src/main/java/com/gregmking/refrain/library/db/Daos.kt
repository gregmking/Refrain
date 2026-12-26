package com.gregmking.refrain.library.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

@Dao
interface FolderDao {
    // Order must not depend on the switch, or rows jump under the finger when toggled.
    @Query("SELECT * FROM folder WHERE audioCount > 0 ORDER BY audioCount DESC, path")
    fun observePresent(): Flow<List<FolderEntity>>

    /** Includes currently empty or unavailable folders, whose switches still belong to the user. */
    @Query("SELECT * FROM folder")
    suspend fun getAll(): List<FolderEntity>

    @Upsert suspend fun upsertAll(folders: List<FolderEntity>)

    @Query("UPDATE folder SET enabled = :enabled WHERE path = :path")
    suspend fun setEnabled(path: String, enabled: Boolean)
}

@Dao
interface SongDao {
    @Query("SELECT id, uri, dateModified, size, dateAdded, genre, durationMs, relativePath, fileName FROM song")
    suspend fun fingerprints(): List<SongFingerprint>

    @Query("SELECT * FROM song")
    suspend fun getAll(): List<SongEntity>

    @Upsert suspend fun upsertAll(songs: List<SongEntity>)

    @Query("DELETE FROM song WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("SELECT * FROM song ORDER BY sortTitle")
    fun observeAll(): Flow<List<SongEntity>>

    @Query("UPDATE song SET dateAdded = :dateAdded, genre = :genre, uri = :uri WHERE id = :id")
    suspend fun setStoreFields(id: Long, dateAdded: Long, genre: String?, uri: String)

    @Query("SELECT * FROM song WHERE id IN (:ids)")
    suspend fun byIds(ids: List<Long>): List<SongEntity>

    @Query("SELECT * FROM song WHERE fileName = :fileName COLLATE NOCASE")
    suspend fun byFileName(fileName: String): List<SongEntity>

    @Query("SELECT * FROM song WHERE albumId = :albumId ORDER BY COALESCE(discNo, 1), trackNo IS NULL, trackNo, sortTitle")
    suspend fun forAlbum(albumId: Long): List<SongEntity>

    @Query("SELECT COUNT(*) FROM song")
    fun observeCount(): Flow<Int>

    @Query("SELECT DISTINCT genre FROM song WHERE genre IS NOT NULL AND genre != ''")
    fun observeGenres(): Flow<List<String>>

    @Query(
        """SELECT
             (SELECT COUNT(*) FROM song) AS songs,
             (SELECT COUNT(*) FROM album) AS albums,
             (SELECT COUNT(*) FROM artist) AS artists,
             (SELECT COALESCE(SUM(durationMs), 0) FROM song) AS durationMs""",
    )
    fun observeLibraryStats(): Flow<LibraryStats>

    @Query("SELECT albumId, MAX(dateAdded) AS dateAdded FROM song GROUP BY albumId")
    fun observeAlbumDatesAdded(): Flow<List<AlbumDateAdded>>

    /** Newest albums first, keeping each album's songs together in track order (matches Sorting.songs DateAdded). */
    @Query(
        """SELECT song.* FROM song
           JOIN (SELECT albumId, MAX(dateAdded) AS added FROM song GROUP BY albumId) a ON a.albumId = song.albumId
           ORDER BY a.added DESC, song.albumId, COALESCE(song.discNo, 1), song.trackNo IS NULL, song.trackNo, song.sortTitle
           LIMIT :limit""",
    )
    fun observeRecentlyAdded(limit: Int): Flow<List<SongEntity>>

    @Query("SELECT COUNT(*) FROM song")
    suspend fun count(): Int

    @Query("SELECT * FROM song WHERE albumId = :albumId ORDER BY COALESCE(discNo, 1), trackNo IS NULL, trackNo, sortTitle")
    fun observeForAlbum(albumId: Long): Flow<List<SongEntity>>

    /** An artist's songs in discography order: newest album first, then disc and track. */
    @Query(
        """SELECT song.* FROM song JOIN album ON album.id = song.albumId
           WHERE song.artistId = :artistId
           ORDER BY album.year IS NULL, album.year DESC, album.sortTitle, COALESCE(song.discNo, 1), song.trackNo IS NULL, song.trackNo""",
    )
    fun observeForArtist(artistId: Long): Flow<List<SongEntity>>

    /** Built by [SearchQuery]. */
    @RawQuery
    suspend fun search(query: SupportSQLiteQuery): List<SongEntity>
}

@Dao
interface AlbumDao {
    @Query("SELECT * FROM album ORDER BY sortTitle")
    fun observeAll(): Flow<List<AlbumEntity>>

    @Query("SELECT id, artKey FROM album")
    fun observeArtKeys(): Flow<List<AlbumArtKey>>

    @Query("SELECT id, seedColor FROM album WHERE seedColor IS NOT NULL")
    fun observeSeedColors(): Flow<List<AlbumSeedColor>>

    @Query("SELECT * FROM album")
    suspend fun getAll(): List<AlbumEntity>

    @Query("DELETE FROM album WHERE id IN (:ids)") suspend fun deleteByIds(ids: List<Long>)
    @Upsert suspend fun upsertAll(albums: List<AlbumEntity>)

    @Query("SELECT * FROM album WHERE id = :id")
    fun observe(id: Long): Flow<AlbumEntity?>

    @Query("SELECT * FROM album WHERE artistId = :artistId ORDER BY year IS NULL, year DESC, sortTitle")
    fun observeForArtist(artistId: Long): Flow<List<AlbumEntity>>

    /** Built by [SearchQuery]. */
    @RawQuery
    suspend fun search(query: SupportSQLiteQuery): List<AlbumEntity>

    /** New art invalidates the seed color; the scanner recomputes it. */
    @Query("UPDATE album SET artKey = :artKey, seedColor = NULL WHERE id = :id")
    suspend fun setArt(id: Long, artKey: String?)

    @Query("UPDATE album SET seedColor = :seed WHERE id = :id")
    suspend fun setSeed(id: Long, seed: Int?)
}

@Dao
interface ArtistDao {
    @Query("SELECT * FROM artist ORDER BY sortName")
    fun observeAll(): Flow<List<ArtistEntity>>

    @Query("SELECT * FROM artist WHERE id = :id")
    fun observe(id: Long): Flow<ArtistEntity?>

    /** Built by [SearchQuery]. */
    @RawQuery
    suspend fun search(query: SupportSQLiteQuery): List<ArtistEntity>

    @Query("SELECT * FROM artist")
    suspend fun getAll(): List<ArtistEntity>

    @Query("DELETE FROM artist WHERE id IN (:ids)") suspend fun deleteByIds(ids: List<Long>)
    @Upsert suspend fun upsertAll(artists: List<ArtistEntity>)

    /** See [REFRESH_ARTIST_ART]. */
    @Query(REFRESH_ARTIST_ART)
    suspend fun refreshArt()
}

private const val NEWEST_ARTIST_ART =
    """(SELECT a.artKey FROM album a WHERE a.artistId = artist.id AND a.artKey IS NOT NULL
         ORDER BY a.year IS NULL, a.year DESC,
                  (SELECT MAX(s.dateAdded) FROM song s WHERE s.albumId = a.id) DESC,
                  a.sortTitle
         LIMIT 1)"""

/**
 * Artist art = cover of their newest album that has one: the latest release year, then the album
 * added to the phone most recently, then by title. Albums without a year come last, so an artist
 * with no years at all gets the cover they added last. The scanner runs this after every change
 * to the library and whenever album art arrives, so a newer album's cover takes over as soon as
 * it's extracted. Also run once by MIGRATION_9_10 to update art picked by the old rule.
 * Only rows whose art actually changes are written, so a scan that changes nothing doesn't wake
 * every screen that observes artists.
 */
internal const val REFRESH_ARTIST_ART =
    "UPDATE artist SET artKey = $NEWEST_ARTIST_ART WHERE artKey IS NOT $NEWEST_ARTIST_ART"

@Dao
interface SearchDao {
    @Query("SELECT rowid, text, kind, refId FROM search")
    suspend fun getAll(): List<SearchEntry>

    @Query("DELETE FROM search WHERE rowid IN (:rowIds)") suspend fun deleteByRowIds(rowIds: List<Int>)
    @Upsert suspend fun insertAll(entries: List<SearchEntry>)
}
