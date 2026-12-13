package com.gregmking.refrain.library.model

import org.junit.Assert.assertEquals
import org.junit.Test

class AlbumGroupingTest {
    private var nextId = 1L
    private fun song(folder: String, album: String, artist: String, albumArtist: String? = null) =
        GroupingInput(nextId++, folder, album, albumArtist, artist)

    @Test fun `album artist tag keeps a multi-disc album split across folders together`() {
        val groups = AlbumGrouping.group(
            listOf(
                song("Music/Opeth/Deliverance/CD1/", "Deliverance & Damnation", "Opeth", "Opeth"),
                song("Music/Opeth/Deliverance/CD2/", "Deliverance & Damnation", "Opeth", "Opeth"),
            ),
        )
        assertEquals(1, groups.size)
        assertEquals(2, groups.single().songIds.size)
    }

    @Test fun `same album title by different artists stays separate`() {
        val groups = AlbumGrouping.group(
            listOf(
                song("Music/A/Greatest Hits/", "Greatest Hits", "A", "A"),
                song("Music/B/Greatest Hits/", "Greatest Hits", "B", "B"),
            ),
        )
        assertEquals(2, groups.size)
    }

    @Test fun `untagged compilation in one folder becomes Various Artists`() {
        val groups = AlbumGrouping.group(
            listOf(
                song("Music/Mix/", "Summer Mix", "Artist One"),
                song("Music/Mix/", "Summer Mix", "Artist Two"),
            ),
        )
        assertEquals(1, groups.size)
        assertEquals(TagNormalizer.VARIOUS_ARTISTS, groups.single().displayArtist)
    }

    @Test fun `untagged single-artist album belongs to that artist`() {
        val groups = AlbumGrouping.group(
            listOf(
                song("Music/Tool/Lateralus/", "Lateralus", "Tool"),
                song("Music/Tool/Lateralus/", "Lateralus", "TOOL"),
            ),
        )
        assertEquals("Tool", groups.single().displayArtist)
        assertEquals(AlbumGrouping.artistId("tool"), groups.single().artistId)
    }

    @Test fun `album ids are stable across runs`() {
        val input = listOf(song("Music/Rush/2112/", "2112", "Rush", "Rush"))
        assertEquals(AlbumGrouping.group(input).single().albumId, AlbumGrouping.group(input).single().albumId)
    }
}
