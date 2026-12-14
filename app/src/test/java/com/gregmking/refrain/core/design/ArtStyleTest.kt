package com.gregmking.refrain.core.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ArtStyleTest {
    private val w = EdgeDetail.WIDTH
    private val h = 10

    private fun rgb(r: Int, g: Int, b: Int) = (0xff shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
    private fun strip(color: (x: Int, y: Int) -> Int) = IntArray(w * h) { color(it % w, it / w) }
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
    fun tooSmall_measuresNothing() {
        assertEquals(EdgeDetail(0f, 0f), EdgeDetail.of(IntArray(1), 1, 1))
    }
}
