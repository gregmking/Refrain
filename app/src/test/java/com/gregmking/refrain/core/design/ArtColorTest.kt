package com.gregmking.refrain.core.design

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtColorTest {
    private fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b
    private fun rgb(r: Int, g: Int, b: Int) = argb(255, r, g, b)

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
    fun artEdges_pureWhiteCover_isLightWithDimmedToning() {
        val size = 32
        val pixels = IntArray(size * size) { rgb(255, 255, 255) }
        val edges = ArtEdges.fromPixels(pixels, size)
        assertFalse(edges.darkPage)
        assertTrue(edges.lightTop)
        assertTrue("cardToning ${edges.cardToning}", edges.cardToning >= 0.44f)
    }

    @Test
    fun artEdges_darkTopBrightBottom_protectsBottomControls() {
        val size = 32
        // Dark upper 65% (so overall average is dark -> darkPage = true), bright lower 35% behind controls.
        val pixels = IntArray(size * size) { idx ->
            val y = idx / size
            if (y < (size * 0.65f).toInt()) rgb(15, 18, 25) else rgb(235, 230, 215)
        }
        val edges = ArtEdges.fromPixels(pixels, size)
        assertTrue(edges.darkPage)
        assertTrue("cardToning ${edges.cardToning} should rise above baseline", edges.cardToning > 0.5f)
        val surface = Color(0xFF141414)
        val text = Color(0xFFC8C8C8)
        val blended = ArtColor.mix(ArtColor.saturate(edges.bottomHalf, ArtEdges.CARD_SATURATION_FACTOR), surface, edges.cardToning)
        assertTrue("contrast ${ArtColor.contrast(text, blended)}", ArtColor.contrast(text, blended) >= 4.2f)
    }

    @Test
    fun artEdges_pureWhiteCover_forcedDarkStillMeetsContrast() {
        val size = 32
        val pixels = IntArray(size * size) { rgb(255, 255, 255) }
        val edges = ArtEdges.fromPixels(pixels, size)
        val toning = edges.cardToning(dark = true)
        assertTrue("dark toning on white cover $toning should be strong", toning >= 0.7f)
        assertFalse(edges.lightTop(dark = true))
        val blended = ArtColor.mix(Color.White, Color(0xFF141414), toning)
        assertTrue("contrast ${ArtColor.contrast(Color(0xFFC8C8C8), blended)}", ArtColor.contrast(Color(0xFFC8C8C8), blended) >= 4.2f)
    }

    @Test
    fun artEdges_pureBlackCover_forcedLightStillMeetsContrast() {
        val size = 32
        val pixels = IntArray(size * size) { rgb(0, 0, 0) }
        val edges = ArtEdges.fromPixels(pixels, size)
        val toning = edges.cardToning(dark = false)
        assertTrue("light toning on black cover $toning should be strong", toning >= 0.65f)
        assertTrue(edges.lightTop(dark = false))
        val blended = ArtColor.mix(Color.Black, Color(0xFFDDD9DF), toning)
        assertTrue("contrast ${ArtColor.contrast(Color(0xFF5F5D63), blended)}", ArtColor.contrast(Color(0xFF5F5D63), blended) >= 4.2f)
    }
}
