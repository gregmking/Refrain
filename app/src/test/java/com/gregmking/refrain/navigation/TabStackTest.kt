package com.gregmking.refrain.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class TabStackTest {
    @Test fun `Artists is under every other tab`() {
        assertEquals(listOf(ArtistsRoute), tabStack(Tab.Artists))
        assertEquals(listOf(ArtistsRoute, AlbumsRoute), tabStack(Tab.Albums))
        assertEquals(listOf(ArtistsRoute, PlaylistsRoute), tabStack(Tab.Playlists))
    }
}
