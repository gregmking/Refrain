package com.gregmking.refrain.library.scan

import com.gregmking.refrain.library.db.AlbumEntity
import com.gregmking.refrain.library.db.ArtistEntity
import com.gregmking.refrain.library.db.SearchEntry
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.library.model.AlbumGrouping
import com.gregmking.refrain.library.model.GroupingInput
import com.gregmking.refrain.library.model.TagNormalizer

/**
 * What the album, artist and search tables should hold for a set of songs, with each song's
 * album and artist filled in. Pure, so the scanner can compare it with what's stored and write
 * only the difference.
 */
internal class Aggregates(
    val songs: List<SongEntity>,
    val albums: List<AlbumEntity>,
    /** Without art: the stored art is kept and moved by ArtistDao.refreshArt. */
    val artists: List<ArtistEntity>,
    /** One entry per artist, album and song; rowIds are placeholders. */
    val search: List<SearchEntry>,
) {
    companion object {
        /** [previousAlbums] carry their extracted art and color seed over to the regrouped albums. */
        fun build(songs: Collection<SongEntity>, previousAlbums: Map<Long, AlbumEntity>): Aggregates {
            val byId = songs.associateBy { it.id }
            val groups = AlbumGrouping.group(
                songs.map { GroupingInput(it.id, it.relativePath, it.album, it.albumArtistTag, it.artist) },
            )

            val grouped = ArrayList<SongEntity>(songs.size)
            val albums = groups.map { g ->
                val members = g.songIds.map { byId.getValue(it) }
                members.forEach { grouped += it.copy(albumId = g.albumId, artistId = g.artistId) }
                AlbumEntity(
                    id = g.albumId,
                    title = g.title,
                    sortTitle = TagNormalizer.sortKey(g.title),
                    artistId = g.artistId,
                    artistName = g.displayArtist,
                    year = members.mapNotNull { it.year }.maxOrNull(),
                    songCount = members.size,
                    durationMs = members.sumOf { it.durationMs },
                    artKey = previousAlbums[g.albumId]?.artKey,
                    seedColor = previousAlbums[g.albumId]?.seedColor,
                )
            }
            val artists = albums.groupBy { it.artistId }.map { (id, list) ->
                ArtistEntity(
                    id = id,
                    name = list.first().artistName,
                    sortName = TagNormalizer.sortKey(list.first().artistName),
                    albumCount = list.size,
                    songCount = list.sumOf { it.songCount },
                    artKey = null,
                )
            }

            fun key(text: String) = TagNormalizer.searchKey(text)
            val search = buildList {
                artists.forEach { add(SearchEntry(0, key(it.name), "artist", it.id)) }
                albums.forEach { add(SearchEntry(0, key("${it.title} ${it.artistName}"), "album", it.id)) }
                grouped.forEach { add(SearchEntry(0, key("${it.title} ${it.artist}"), "song", it.id)) }
            }
            return Aggregates(grouped, albums, artists, search)
        }
    }
}
