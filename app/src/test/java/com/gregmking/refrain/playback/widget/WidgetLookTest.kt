package com.gregmking.refrain.playback.widget

import androidx.compose.ui.graphics.Color
import com.gregmking.refrain.core.design.AlbumColors
import com.gregmking.refrain.core.design.ArtColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLookTest {

    @Test
    fun `responsive breakpoints pick expected layout for common grid sizes`() {
        // 3×1, 4×1, 5×1 strips
        assertEquals(WidgetTier.Compact, selectWidgetTier(220f, 80f))
        assertEquals(WidgetTier.Compact, selectWidgetTier(296f, 80f))
        assertEquals(WidgetTier.Compact, selectWidgetTier(370f, 80f))

        // 2×2 and narrow 3×2 full-bleed cover
        assertEquals(WidgetTier.Square, selectWidgetTier(148f, 160f))
        assertEquals(WidgetTier.Square, selectWidgetTier(220f, 160f))

        // 4×2 standard media card
        assertEquals(WidgetTier.Standard, selectWidgetTier(296f, 160f))

        // 5×2 wide expanded card with shuffle & repeat
        assertEquals(WidgetTier.Wide, selectWidgetTier(370f, 160f))

        // 3×3, 4×3, 4×4, 5×3 tall showcase card
        assertEquals(WidgetTier.Tall, selectWidgetTier(220f, 250f))
        assertEquals(WidgetTier.Tall, selectWidgetTier(296f, 250f))
        assertEquals(WidgetTier.Tall, selectWidgetTier(296f, 340f))
        assertEquals(WidgetTier.Tall, selectWidgetTier(370f, 250f))
    }

    @Test
    fun `blurPixels smooths sharp color boundaries while keeping uniform images unchanged`() {
        val size = 16
        val uniform = IntArray(size * size) { 0xFF336699.toInt() }
        val blurredUniform = WidgetLooks.blurPixels(uniform, size, radius = 2, passes = 3)
        assertTrue(blurredUniform.all { it == 0xFF336699.toInt() })

        // Split left half black, right half white -> center column should blend toward grey.
        val split = IntArray(size * size) { i -> if (i % size < size / 2) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val blurredSplit = WidgetLooks.blurPixels(split, size, radius = 3, passes = 3)
        val centerRed = (blurredSplit[(size / 2) * size + (size / 2)] shr 16) and 0xFF
        assertTrue("Expected blended center pixel, got red=$centerRed", centerRed in 90..190)
    }

    @Test
    fun `paletteFromSchemes preserves strong readable contrast for play button and square overlay`() {
        val seed = 0xFFD96B38.toInt() // warm orange cover
        for (dark in listOf(true, false)) {
            val scheme = AlbumColors.scheme(seed, dark)
            val darkScheme = AlbumColors.scheme(seed, dark = true)
            val palette = WidgetLooks.paletteFromSchemes(scheme, darkScheme, dark)

            val playContrast = ArtColor.contrast(Color(palette.playBg), Color(palette.playFg))
            assertTrue("Play button contrast too low in dark=$dark: $playContrast", playContrast >= 4.5f)

            val squarePlayContrast = ArtColor.contrast(Color(palette.squarePlayBg), Color(palette.squarePlayFg))
            assertTrue("Square play button contrast too low: $squarePlayContrast", squarePlayContrast >= 4.5f)
        }
    }
}
