package com.gregmking.refrain.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CarIdsTest {
    @Test
    fun aSongRemembersWhatItIsPlayedFrom() {
        val id = CarIds.song(123, PlayContext.Album(45))
        assertEquals(123L to PlayContext.Album(45), CarIds.song(id))
        assertEquals(CarIds.Play(PlayContext.Album(45), 123, shuffle = false), CarIds.play(id))
    }

    @Test
    fun smartListsAndPlaylistsRoundTrip() {
        assertEquals(PlayContext.Playlist(-1), CarIds.node(CarIds.playlist(-1)))
        val id = CarIds.song(7, PlayContext.Playlist(-3))
        assertEquals(7L to PlayContext.Playlist(-3), CarIds.song(id))
    }

    @Test
    fun artistsBrowseAndAllSongsPlays() {
        assertEquals(PlayContext.Artist(9), CarIds.node(CarIds.artist(9)))
        assertEquals(CarIds.Play(PlayContext.AllSongs, null, shuffle = true), CarIds.play(CarIds.SHUFFLE_ALL))
        val id = CarIds.song(5, PlayContext.AllSongs)
        assertEquals(CarIds.Play(PlayContext.AllSongs, 5, shuffle = false), CarIds.play(id))
    }

    @Test
    fun junkIsIgnored() {
        assertNull(CarIds.play("123"))
        assertNull(CarIds.play("song:abc|album:1"))
        assertNull(CarIds.play("song:1|nonsense:2"))
        assertNull(CarIds.node(CarIds.TAB_ALBUMS))
        assertNull(CarIds.play(""))
    }
}
