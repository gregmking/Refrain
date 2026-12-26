package com.gregmking.refrain.library.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.PrimaryKey

/** A source folder the user can switch on or off. A zero count retains the choice while files are absent. */
@Entity(tableName = "folder")
data class FolderEntity(
    @PrimaryKey val path: String,   // e.g. "Music", or a deeper path under Android/
    val enabled: Boolean,
    val audioCount: Int,
)

@Entity(
    tableName = "song",
    indices = [Index("albumId"), Index("artistId"), Index("sortTitle"), Index("folderKey")],
)
data class SongEntity(
    @PrimaryKey val id: Long,          // MediaStore _ID
    val uri: String,
    val folderKey: String,
    val relativePath: String,
    val fileName: String,
    val dateModified: Long,
    /** When the file arrived on the phone (MediaStore DATE_ADDED, seconds), for "date added" sorting. */
    @ColumnInfo(defaultValue = "0") val dateAdded: Long = 0,
    /** The genre tag as written, possibly several ("Rock; Pop"); see Genres. */
    val genre: String? = null,
    val size: Long,
    val mime: String?,
    val title: String,
    val sortTitle: String,
    val artist: String,                // track artist
    val album: String,                 // album title used for grouping
    val albumArtistTag: String?,
    val trackNo: Int?,
    val discNo: Int?,
    val year: Int?,
    val durationMs: Long,
    val albumId: Long = 0,             // filled by grouping
    val artistId: Long = 0,            // the album's artist
)

@Entity(tableName = "album", indices = [Index("artistId"), Index("sortTitle")])
data class AlbumEntity(
    @PrimaryKey val id: Long,
    val title: String,
    val sortTitle: String,
    val artistId: Long,
    val artistName: String,
    val year: Int?,
    val songCount: Int,
    val durationMs: Long,
    val artKey: String?,     // file name stem under files/art, null until extracted
    val seedColor: Int?,     // album color seed (ARGB) from the cover; null until computed or if grey
)

@Entity(tableName = "artist", indices = [Index("sortName")])
data class ArtistEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val sortName: String,
    val albumCount: Int,
    val songCount: Int,
    val artKey: String?,
)

/**
 * The search text of artists, albums and songs, folded by TagNormalizer.searchKey (lowercase, no
 * accents) and matched anywhere with LIKE (see SearchQuery). Still an FTS table, as in earlier
 * versions, so the schema didn't have to change; its word index isn't used.
 */
@Fts4(
    tokenizer = FtsOptions.TOKENIZER_UNICODE61,
    tokenizerArgs = ["remove_diacritics=2"],
    notIndexed = ["kind", "refId"],
)
@Entity(tableName = "search")
data class SearchEntry(
    @PrimaryKey @ColumnInfo(name = "rowid") val rowId: Int,
    val text: String,
    val kind: String,   // "artist" | "album" | "song"
    val refId: Long,
)

/** Just enough of a song row to decide whether it changed. */
data class SongFingerprint(
    val id: Long,
    val uri: String,
    val dateModified: Long,
    val size: Long,
    val dateAdded: Long,
    val genre: String?,
    val durationMs: Long,
    val relativePath: String,
    val fileName: String,
)

/** Songs, albums, artists and total length of the library, computed directly in SQLite. */
data class LibraryStats(val songs: Int, val albums: Int, val artists: Int, val durationMs: Long)

/** Slim album projection for the shared cover-art lookup map. */
data class AlbumArtKey(val id: Long, val artKey: String?)

/** Slim album projection for the shared album-color seed map. */
data class AlbumSeedColor(val id: Long, val seedColor: Int)

/** Each album's newest song's date added, for sorting albums by Date added. */
data class AlbumDateAdded(val albumId: Long, val dateAdded: Long)
