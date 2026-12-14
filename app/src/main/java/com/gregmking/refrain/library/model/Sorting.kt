package com.gregmking.refrain.library.model

import com.gregmking.refrain.library.db.AlbumEntity
import com.gregmking.refrain.library.db.ArtistEntity
import com.gregmking.refrain.library.db.SongEntity

/** How each library tab is ordered. Names are stored in settings, so don't rename them. */
enum class ArtistSort { Name, MostSongs }
enum class AlbumSort { Title, Artist, Year, DateAdded }
enum class SongSort { Title, Artist, Album, DateAdded }

/**
 * The library tabs' orders, shared with the player so playing from the Songs tab follows the
 * list as shown. Alphabetical orders use the same sort keys as the lists (no "The", accents
 * folded); newest-first orders keep an album's songs together in track order.
 */
object Sorting {
    fun artists(list: List<ArtistEntity>, sort: ArtistSort): List<ArtistEntity> = when (sort) {
        ArtistSort.Name -> list.sortedBy { it.sortName }
        ArtistSort.MostSongs -> list.sortedWith(compareByDescending<ArtistEntity> { it.songCount }.thenBy { it.sortName })
    }

    /** [addedByAlbum]: each album's newest song's date added. */
    fun albums(list: List<AlbumEntity>, sort: AlbumSort, addedByAlbum: Map<Long, Long>): List<AlbumEntity> = when (sort) {
        AlbumSort.Title -> list.sortedBy { it.sortTitle }
        AlbumSort.Artist -> {
            val artistKey = list.associate { it.id to TagNormalizer.sortKey(it.artistName) }
            // An artist's albums oldest first, as a discography reads.
            list.sortedWith(compareBy<AlbumEntity>({ artistKey[it.id] }, { it.year ?: Int.MAX_VALUE }, { it.sortTitle }))
        }
        AlbumSort.Year -> list.sortedWith(compareByDescending<AlbumEntity> { it.year ?: Int.MIN_VALUE }.thenBy { it.sortTitle })
        AlbumSort.DateAdded -> list.sortedWith(compareByDescending<AlbumEntity> { addedByAlbum[it.id] ?: 0 }.thenBy { it.sortTitle })
    }

    fun songs(list: List<SongEntity>, sort: SongSort): List<SongEntity> = when (sort) {
        SongSort.Title -> list.sortedBy { it.sortTitle }
        // Each artist's songs as their albums play them, not by title.
        SongSort.Artist -> {
            val artist = list.associate { it.id to TagNormalizer.sortKey(it.artist) }
            val album = list.associate { it.id to TagNormalizer.sortKey(it.album) }
            list.sortedWith(
                compareBy<SongEntity>({ artist[it.id] }, { album[it.id] }, { it.albumId }, { it.discNo ?: 1 }, { it.trackNo ?: Int.MAX_VALUE }, { it.sortTitle }),
            )
        }
        SongSort.Album -> {
            val key = list.associate { it.id to TagNormalizer.sortKey(it.album) }
            list.sortedWith(compareBy<SongEntity>({ key[it.id] }, { it.albumId }, { it.discNo ?: 1 }, { it.trackNo ?: Int.MAX_VALUE }, { it.sortTitle }))
        }
        // By each album's date added, not each file's: an album copied over arrives a file at a
        // time, and its songs should stay in track order.
        SongSort.DateAdded -> {
            val albumAdded = albumDatesAdded(list)
            list.sortedWith(
                compareByDescending<SongEntity> { albumAdded[it.albumId] ?: it.dateAdded }
                    .thenBy { it.albumId }
                    .thenBy { it.discNo ?: 1 }
                    .thenBy { it.trackNo ?: Int.MAX_VALUE }
                    .thenBy { it.sortTitle },
            )
        }
    }

    /** Each album's date added: its newest song's. */
    fun albumDatesAdded(songs: List<SongEntity>): Map<Long, Long> {
        val dates = HashMap<Long, Long>()
        for (s in songs) dates.merge(s.albumId, s.dateAdded, ::maxOf)
        return dates
    }
}
