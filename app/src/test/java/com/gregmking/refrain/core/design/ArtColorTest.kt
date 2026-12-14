package com.gregmking.refrain.core.design

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtColorTest {
    private fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b

    @Test
    fun average_ignoresTransparentPixels() {
        // A white logo on a transparent (black-valued) background averages white, not grey.
        val pixels = intArrayOf(argb(255, 255, 255, 255), argb(0, 0, 0, 0), argb(0, 0, 0, 0), argb(255, 255, 255, 255))
        val average = ArtColor.average(pixels, 2)
        assertEquals(1f, average.red, 0.001f)
        assertEquals(1f, average.blue, 0.001f)
    }

    @Test
    fun average_ofNothingOpaque_isBlack() {
        assertEquals(Color.Black, ArtColor.average(intArrayOf(0, 0), 2))
    }

    @Test
    fun average_overColumns_onlyCountsThoseColumns() {
        val pixels = intArrayOf(argb(255, 255, 0, 0), argb(255, 0, 0, 255))
        assertEquals(1f, ArtColor.average(pixels, 2, 0, 1).red, 0.001f)
        assertEquals(1f, ArtColor.average(pixels, 2, 1, 2).blue, 0.001f)
    }

    @Test
    fun trend_carriesAGradientOn_withinItsLimit() {
        // Darkening toward the bottom keeps darkening, by no more than the limit.
        val next = ArtColor.trend(Color(0.5f, 0.5f, 0.5f), Color(0.6f, 0.6f, 0.6f), amount = 3f, limit = 0.08f)
        assertEquals(0.42f, next.red, 0.005f) // colors are stored at 8 bits a channel
        // A flat edge stays where it is.
        assertEquals(0.3f, ArtColor.trend(Color(0.3f, 0.3f, 0.3f), Color(0.3f, 0.3f, 0.3f), 3f, 0.08f).green, 0.005f)
    }

    @Test
    fun contrast_runsFromOneToTwentyOne() {
        assertEquals(21f, ArtColor.contrast(Color.White, Color.Black), 0.01f)
        assertEquals(1f, ArtColor.contrast(Color.Red, Color.Red), 0.001f)
    }

    @Test
    fun saturate_leavesGreyUnchanged_andBoostsColor() {
        val grey = Color(0.5f, 0.5f, 0.5f)
        assertEquals(grey.red, ArtColor.saturate(grey, 1.45f).red, 0.005f)
        val warm = Color(0.7f, 0.4f, 0.3f)
        val boosted = ArtColor.saturate(warm, 1.45f)
        assertTrue(boosted.red > warm.red)
        assertTrue(boosted.blue < warm.blue)
    }

    @Test
    fun distance_isZeroForSame_andOneForExtremes() {
        assertEquals(0f, ArtColor.distance(Color.Red, Color.Red), 0.001f)
        assertEquals(1f, ArtColor.distance(Color.Black, Color.White), 0.001f)
    }

    @Test
    fun toning_isTheLeastThatMakesTextReadable() {
        val surface = Color(0xFF111111)
        val text = Color(0xFFCCCCCC)
        // Already dark: the least toning asked for is enough.
        assertEquals(0.3f, ArtColor.toning(Color(0xFF202020), surface, text, 4.5f, 0.3f), 0.001f)
        // A bright field needs much more, and then the text reads.
        val bright = Color(0xFFF0E060)
        val amount = ArtColor.toning(bright, surface, text, 4.5f, 0.3f)
        assertTrue(amount > 0.5f)
        assertTrue(ArtColor.contrast(text, ArtColor.mix(bright, surface, amount)) >= 4.5f)
    }

    @Test
    fun forAlbum_keepsTheBoldestStyleSeen() {
        ArtStyle.forgetAlbums()
        assertEquals(ArtStyle.Matched, ArtStyle.forAlbum(7L, ArtStyle.Matched))
        assertEquals(ArtStyle.Card, ArtStyle.forAlbum(7L, ArtStyle.Card))
        // Once a track has asked for a card, the whole album is one.
        assertEquals(ArtStyle.Card, ArtStyle.forAlbum(7L, ArtStyle.Matched))
        // Another album, and a cover with no album, go their own way.
        assertEquals(ArtStyle.Dissolve, ArtStyle.forAlbum(8L, ArtStyle.Dissolve))
        assertEquals(ArtStyle.Matched, ArtStyle.forAlbum(null, ArtStyle.Matched))
    }
}
