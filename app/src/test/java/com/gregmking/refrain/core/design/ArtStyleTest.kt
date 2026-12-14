package com.gregmking.refrain.core.design

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ArtStyleTest {
    private val w = EdgeDetail.WIDTH
    private val h = 10

    private fun argb(a: Int, r: Int, g: Int, b: Int) =
        ((a.coerceIn(0, 255)) shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
    private fun rgb(r: Int, g: Int, b: Int) = argb(255, r, g, b)
    private fun strip(color: (x: Int, y: Int) -> Int) = IntArray(w * h) { color(it % w, it / w) }
    private fun square(color: (x: Int, y: Int) -> Int) = IntArray(w * w) { color(it % w, it / w) }
    private fun measure(color: (x: Int, y: Int) -> Int) = EdgeDetail.of(strip(color), w, h)

    @Test
    fun flatColor_hasNoDetail_andIsMatched() {
        val edge = measure { _, _ -> rgb(200, 90, 70) }
        assertEquals(0f, edge.detail, 0f)
        assertEquals(0f, edge.hard, 0f)
        assertEquals(ArtStyle.Matched, ArtStyle.of(edge))
    }

    @Test
    fun gentleGradient_isMatched() {
        val edge = measure { x, y -> rgb(120 + x / 2, 60 + y, 140) }
        assertEquals(ArtStyle.Matched, ArtStyle.of(edge))
    }

    @Test
    fun flatBars_haveHardEdges_andAreCards() {
        // Five colored bars on cream, as a graphic cover's bottom edge might be.
        val bars = listOf(rgb(200, 56, 43), rgb(31, 60, 136), rgb(17, 17, 17), rgb(227, 167, 47))
        val edge = measure { x, _ -> if ((x / 12) % 2 == 0) rgb(239, 230, 210) else bars[(x / 24) % bars.size] }
        assertTrue("hard ${edge.hard}", edge.hard > 3f)
        assertEquals(ArtStyle.Card, ArtStyle.of(edge))
    }

    @Test
    fun softTexture_isDissolve() {
        // Grass-like noise: lots of small changes, few sharp ones.
        val random = Random(4)
        val edge = measure { _, _ -> val v = random.nextInt(-24, 24); rgb(90 + v, 110 + v, 50 + v / 2) }
        assertTrue("detail ${edge.detail}", edge.detail > 1.6f)
        assertTrue("hard ${edge.hard}", edge.hard < 1f)
        assertEquals(ArtStyle.Dissolve, ArtStyle.of(edge))
    }

    @Test
    fun transparentMargins_doNotCreateFalseHardEdges() {
        // Solid white foreground next to transparent (RGB=0) pixels must stay calm.
        val edge = measure { x, _ -> if (x in 32..96) rgb(255, 255, 255) else argb(0, 0, 0, 0) }
        assertEquals(0f, edge.detail, 0f)
        assertEquals(0f, edge.hard, 0f)
        assertEquals(ArtStyle.Matched, ArtStyle.of(edge))
    }

    @Test
    fun thickFramedBorder_isDetectedAndBecomesCard() {
        // 14% dusty mauve frame around a bright off-white inner canvas (CHON-style cover).
        val border = (w * 0.14f).toInt()
        val pixels = square { x, y ->
            if (x < border || x >= w - border || y < border || y >= w - border) rgb(168, 148, 161)
            else rgb(234, 232, 228)
        }
        assertTrue(ArtStyle.hasBorder(pixels, w, w))
        val edges = ArtEdges.fromPixels(pixels, w)
        assertEquals(ArtStyle.Card, edges.style)
    }

    @Test
    fun centeredEmblemAndAtmosphericLandscape_areNotBorders() {
        // Centered dark emblem on pale background (stays Matched).
        val centered = square { x, y ->
            val dx = x - w / 2; val dy = y - w / 2
            if (dx * dx + dy * dy < 16 * 16) rgb(40, 45, 48) else rgb(206, 216, 218)
        }
        assertFalse(ArtStyle.hasBorder(centered, w, w))
        assertEquals(ArtStyle.Matched, ArtEdges.fromPixels(centered, w).style)

        // Dark sky top, cream clouds bottom (stays Matched).
        val landscape = square { _, y -> if (y < w * 3 / 4) rgb(32, 20, 38) else rgb(240, 239, 232) }
        assertFalse(ArtStyle.hasBorder(landscape, w, w))
        assertEquals(ArtStyle.Matched, ArtEdges.fromPixels(landscape, w).style)
    }

    @Test
    fun hardTopGraphic_withCalmBottom_becomesCard() {
        val pixels = square { x, y ->
            if (y < 10) {
                if ((x / 8) % 2 == 0) rgb(250, 250, 250) else rgb(15, 15, 20)
            } else {
                rgb(20, 22, 28)
            }
        }
        val edges = ArtEdges.fromPixels(pixels, w)
        assertEquals(ArtStyle.Matched, ArtStyle.of(edges.bottomDetail))
        assertEquals(ArtStyle.Card, edges.style)
    }

    @Test
    fun cardToning_protectsAgainstBrightBottomHalf() {
        // Dark upper 65% (so overall average is dark -> darkPage = true), bright lower 35% behind controls.
        val pixels = square { _, y -> if (y < (w * 0.65f).toInt()) rgb(15, 18, 25) else rgb(235, 230, 215) }
        val edges = ArtEdges.fromPixels(pixels, w).copy(style = ArtStyle.Card)
        assertTrue(edges.darkPage)
        assertTrue("cardToning ${edges.cardToning} should rise above baseline 0.3", edges.cardToning > 0.5f)
        // Contrast of Material dark onSurfaceVariant (grey tone 80) on toned bottomHalf meets WCAG AA.
        val surface = Color(0xFF141414)
        val text = Color(0xFFC8C8C8)
        val blended = ArtColor.mix(ArtColor.saturate(edges.bottomHalf, ArtEdges.CARD_SATURATION_FACTOR), surface, edges.cardToning)
        assertTrue("contrast ${ArtColor.contrast(text, blended)}", ArtColor.contrast(text, blended) >= 4.2f)
    }

    @Test
    fun tooSmall_measuresNothing() {
        assertEquals(EdgeDetail(0f, 0f), EdgeDetail.of(IntArray(1), 1, 1))
    }
}
