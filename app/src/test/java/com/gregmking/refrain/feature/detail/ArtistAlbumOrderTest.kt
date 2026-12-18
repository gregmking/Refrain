package com.gregmking.refrain.feature.detail

import com.gregmking.refrain.library.db.AlbumEntity
import com.gregmking.refrain.library.model.TagNormalizer
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistAlbumOrderTest {
    private fun album(id: Long, title: String, year: Int?) = AlbumEntity(
        id = id, title = title, sortTitle = TagNormalizer.sortKey(title), artistId = 0, artistName = "A", year = year,
        songCount = 1, durationMs = 0, artKey = null, seedColor = null,
    )

    private val albums = listOf(album(1, "Middle", 2010), album(2, "Undated", null), album(3, "The First", 2001), album(4, "Latest", 2020))

    @Test
    fun newest_putsUndatedLast() = assertEquals(listOf(4L, 1L, 3L, 2L), albums.ordered(ArtistAlbumOrder.Newest).map { it.id })

    @Test
    fun oldest_putsUndatedLast() = assertEquals(listOf(3L, 1L, 4L, 2L), albums.ordered(ArtistAlbumOrder.Oldest).map { it.id })

    @Test
    fun title_ignoresLeadingThe() = assertEquals(listOf(3L, 4L, 1L, 2L), albums.ordered(ArtistAlbumOrder.Title).map { it.id })
}
