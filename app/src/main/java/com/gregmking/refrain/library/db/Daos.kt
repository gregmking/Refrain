package com.gregmking.refrain.library.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface FolderDao {
    // Order must not depend on the switch, or rows jump under the finger when toggled.
    @Query("SELECT * FROM folder ORDER BY audioCount DESC, path")
    fun observeAll(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folder")
    suspend fun getAll(): List<FolderEntity>

    @Upsert suspend fun upsertAll(folders: List<FolderEntity>)

    @Query("UPDATE folder SET enabled = :enabled WHERE path = :path")
    suspend fun setEnabled(path: String, enabled: Boolean)

    @Query("DELETE FROM folder WHERE path NOT IN (:paths)")
    suspend fun deleteAllExcept(paths: List<String>)
}

@Dao
interface SongDao {
    @Query("SELECT id, dateModified, size, dateAdded, genre FROM song")
    suspend fun fingerprints(): List<SongFingerprint>

    @Query("SELECT * FROM song")
    suspend fun getAll(): List<SongEntity>

    @Upsert suspend fun upsertAll(songs: List<SongEntity>)

    @Query("DELETE FROM song WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("SELECT * FROM song ORDER BY sortTitle")
    fun observeAll(): Flow<List<SongEntity>>

    @Query("UPDATE song SET dateAdded = :dateAdded, genre = :genre WHERE id = :id")
    suspend fun setDateAddedAndGenre(id: Long, dateAdded: Long, genre: String?)

    @Query("SELECT * FROM song WHERE id IN (:ids)")
    suspend fun byIds(ids: List<Long>): List<SongEntity>

    @Query("SELECT * FROM song WHERE albumId = :albumId ORDER BY discNo, trackNo, sortTitle")
    suspend fun forAlbum(albumId: Long): List<SongEntity>

    @Query("SELECT COUNT(*) FROM song")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM song")
    suspend fun count(): Int

    @Query("SELECT * FROM song WHERE albumId = :albumId ORDER BY discNo, trackNo, sortTitle")
    fun observeForAlbum(albumId: Long): Flow<List<SongEntity>>

    /** An artist's songs in discography order: newest album first, then disc and track. */
    @Query(
        """SELECT song.* FROM song JOIN album ON album.id = song.albumId
           WHERE song.artistId = :artistId
           ORDER BY album.year IS NULL, album.year DESC, album.sortTitle, song.discNo, song.trackNo""",
    )
    fun observeForArtist(artistId: Long): Flow<List<SongEntity>>

    @Query(
        """SELECT song.* FROM song JOIN search ON search.refId = song.id
           WHERE search MATCH :match AND search.kind = 'song' ORDER BY song.sortTitle LIMIT :limit""",
    )
    suspend fun search(match: String, limit: Int): List<SongEntity>
}

@Dao
interface AlbumDao {
    @Query("SELECT * FROM album ORDER BY sortTitle")
    fun observeAll(): Flow<List<AlbumEntity>>

    @Query("SELECT * FROM album")
    suspend fun getAll(): List<AlbumEntity>

    @Query("DELETE FROM album") suspend fun deleteAll()
    @Upsert suspend fun upsertAll(albums: List<AlbumEntity>)

    @Query("SELECT * FROM album WHERE id = :id")
    fun observe(id: Long): Flow<AlbumEntity?>

    @Query("SELECT * FROM album WHERE artistId = :artistId ORDER BY year IS NULL, year DESC, sortTitle")
    fun observeForArtist(artistId: Long): Flow<List<AlbumEntity>>

    @Query(
        """SELECT album.* FROM album JOIN search ON search.refId = album.id
           WHERE search MATCH :match AND search.kind = 'album' ORDER BY album.sortTitle LIMIT :limit""",
    )
    suspend fun search(match: String, limit: Int): List<AlbumEntity>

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

    @Query(
        """SELECT artist.* FROM artist JOIN search ON search.refId = artist.id
           WHERE search MATCH :match AND search.kind = 'artist' ORDER BY artist.sortName LIMIT :limit""",
    )
    suspend fun search(match: String, limit: Int): List<ArtistEntity>

    @Query("DELETE FROM artist") suspend fun deleteAll()
    @Upsert suspend fun upsertAll(artists: List<ArtistEntity>)

    /** Artist art = cover of their earliest album that has one. */
    @Query(
        """UPDATE artist SET artKey = (
             SELECT a.artKey FROM album a WHERE a.artistId = artist.id AND a.artKey IS NOT NULL
             ORDER BY a.year IS NULL, a.year, a.sortTitle LIMIT 1)""",
    )
    suspend fun refreshArt()
}

@Dao
interface SearchDao {
    @Query("DELETE FROM search") suspend fun clear()
    @Upsert suspend fun insertAll(entries: List<SearchEntry>)
}
