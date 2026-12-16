package com.gregmking.refrain.feature.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import org.junit.Assert.assertEquals
import org.junit.Test

class BylineTest {
    private val opened = mutableListOf<String>()

    private fun line(artist: String, artistId: Long?, album: String, albumId: Long?) = byline(
        TrackHeading("1", "Title", artist, artistId, album, albumId),
        separator = Color.Gray, pressed = Color.Gray,
        onArtist = { opened += "artist $it" }, onAlbum = { opened += "album $it" },
    )

    /** Each link's text, tapping it as it goes. */
    private fun tapLinks(text: AnnotatedString): List<String> = text.getLinkAnnotations(0, text.length).map { range ->
        val link = range.item as LinkAnnotation.Clickable
        link.linkInteractionListener!!.onClick(link)
        text.text.substring(range.start, range.end)
    }

    @Test fun `artist and album, each a link to its own page`() {
        val text = line("Leprous", 5, "Pitfalls", 9)
        assertEquals("Leprous · Pitfalls", text.text)
        assertEquals(listOf("Leprous", "Pitfalls"), tapLinks(text))
        assertEquals(listOf("artist 5", "album 9"), opened)
    }

    @Test fun `a name that isn't in the library shows without a link`() {
        val text = line("Someone", null, "Their Album", null)
        assertEquals("Someone · Their Album", text.text)
        assertEquals(emptyList<String>(), tapLinks(text))
    }

    @Test fun `no separator when either name is missing`() {
        assertEquals("Volumes", line("Volumes", 8, "", null).text)
        assertEquals("No Sleep", line("", null, "No Sleep", 3).text)
        assertEquals(listOf("No Sleep"), tapLinks(line("", null, "No Sleep", 3)))
        assertEquals(listOf("album 3"), opened)
    }
}
