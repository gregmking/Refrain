package com.gregmking.refrain.library.model

import java.util.Locale

/** The tag fields grouping needs, for one song. */
data class GroupingInput(
    val songId: Long,
    val folder: String,          // relative path of the containing folder
    val album: String,           // already falls back to the folder name
    val albumArtistTag: String?, // null when the file has no album-artist tag
    val artist: String,          // track artist, already falls back to UNKNOWN_ARTIST
)

data class AlbumGroup(
    val albumId: Long,
    val title: String,
    val displayArtist: String,
    val artistId: Long,
    val songIds: List<Long>,
)

/**
 * Decides which songs form one album and who the album belongs to.
 *
 * - With an album-artist tag: album = (album artist, album title), wherever the files live,
 *   so a two-disc album split over two folders stays one album.
 * - Without one: album = (folder, album title). If every track has the same artist, that's the
 *   album's artist; otherwise it's a compilation and belongs to "Various Artists".
 */
object AlbumGrouping {

    fun group(songs: List<GroupingInput>): List<AlbumGroup> {
        val buckets = linkedMapOf<String, MutableList<GroupingInput>>()
        for (s in songs) {
            val key = if (s.albumArtistTag != null) {
                "aa:" + TagNormalizer.identity(s.albumArtistTag) + "\u0000" + TagNormalizer.identity(s.album)
            } else {
                "dir:" + s.folder.lowercase(Locale.ROOT) + "\u0000" + TagNormalizer.identity(s.album)
            }
            buckets.getOrPut(key) { mutableListOf() }.add(s)
        }
        return buckets.map { (key, members) ->
            val first = members.first()
            val displayArtist = first.albumArtistTag
                ?: members.map { it.artist }.distinctBy { TagNormalizer.identity(it) }.singleOrNull()
                ?: TagNormalizer.VARIOUS_ARTISTS
            AlbumGroup(
                albumId = TagNormalizer.stableId(key),
                title = first.album,
                displayArtist = displayArtist,
                artistId = artistId(displayArtist),
                songIds = members.map { it.songId },
            )
        }
    }

    fun artistId(name: String): Long = TagNormalizer.stableId("artist:" + TagNormalizer.identity(name))
}
