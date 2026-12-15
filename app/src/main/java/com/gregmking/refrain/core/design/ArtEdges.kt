package com.gregmking.refrain.core.design

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import com.materialkolor.hct.Hct
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Perceptual color measures Now Playing takes from a cover, sampled in a single downscaled decode
 * of the center square that's shown:
 * - [average]: the whole cover's color (sets light/dark page mode, shadow tint, and fallback seed).
 * - [bottomHalf]: the lower half behind the controls (guards contrast on split dark-top/bright-bottom art).
 * - [cardTop]: the center top behind the status bar and top action buttons.
 */
data class ArtEdges(
    val average: Color,
    val bottomHalf: Color,
    val cardTop: Color,
) {
    /** The page is dark or light to match the cover's overall lightness. */
    val darkPage: Boolean = tone(average) < DARK_BELOW

    /**
     * How much of the page's dim surface covers the blurred cover, at least, so both secondary text
     * and artist (`primary`) labels reach WCAG AA (4.5:1) over the saturated backdrop — checked on
     * both the whole cover and its lower half where the controls sit, for whichever [dark] mode
     * Now Playing is drawn in.
     *
     * On light pages the backdrop tones toward `surfaceDim` (tone 87, soft tinted mist) rather
     * than near-pure white (tone 98), so white/light album cards and translucent controls always
     * retain clean separation.
     */
    fun cardToning(dark: Boolean): Float {
        val floor = if (dark) DARK_TONING else LIGHT_TONING
        return maxOf(
            toning(ArtColor.saturate(average, CARD_SATURATION_FACTOR), floor, dark),
            toning(ArtColor.saturate(bottomHalf, CARD_SATURATION_FACTOR), floor, dark),
        )
    }

    /** Dark status bar & top action icons over a light toned top; light icons over a dark top. */
    fun lightTop(dark: Boolean): Boolean = tone(
        ArtColor.mix(ArtColor.saturate(cardTop, CARD_SATURATION_FACTOR), pageBackdrop(dark), cardToning(dark)),
    ) >= LIGHT_FROM

    val cardToning: Float = cardToning(darkPage)
    val lightTop: Boolean = lightTop(darkPage)

    private fun pageBackdrop(dark: Boolean) = if (dark) DARK_BACKDROP else LIGHT_BACKDROP

    private fun toning(field: Color, from: Float, dark: Boolean): Float {
        val text = if (dark) DARK_TEXT else LIGHT_TEXT
        return ArtColor.toning(field, pageBackdrop(dark), text, TEXT_CONTRAST, from).coerceAtMost(MAX_TONING)
    }

    companion object {
        const val CARD_SATURATION_FACTOR = 1.45f
        private const val SAMPLE_SIZE = 32
        private val cache = LruCache<String, ArtEdges>(64)

        /** Already measured: no wait, so a cover seen before never opens on the wrong colors. */
        fun cached(file: File): ArtEdges? = cache.get(file.path)

        /** Clears cached measurements (e.g. after a library rescan prunes art). */
        internal fun clearCache() = cache.evictAll()

        /** Decodes the center square once at [SAMPLE_SIZE]×[SAMPLE_SIZE] and samples all regions. */
        suspend fun of(file: File): ArtEdges? = cached(file) ?: withContext(Dispatchers.IO) {
            runCatching {
                val decoder = BitmapRegionDecoder.newInstance(file.path)
                try {
                    val s = minOf(decoder.width, decoder.height)
                    if (s < 2) return@runCatching null
                    val x0 = (decoder.width - s) / 2
                    val y0 = (decoder.height - s) / 2
                    val options = BitmapFactory.Options().apply { inSampleSize = sampleFor(s, SAMPLE_SIZE * 2) }
                    val region = decoder.decodeRegion(Rect(x0, y0, x0 + s, y0 + s), options) ?: return@runCatching null
                    val scaled = if (region.width == SAMPLE_SIZE && region.height == SAMPLE_SIZE) region
                    else Bitmap.createScaledBitmap(region, SAMPLE_SIZE, SAMPLE_SIZE, true)
                    try {
                        val pixels = IntArray(SAMPLE_SIZE * SAMPLE_SIZE)
                        scaled.getPixels(pixels, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE)
                        fromPixels(pixels, SAMPLE_SIZE)
                    } finally {
                        if (scaled !== region) scaled.recycle()
                        region.recycle()
                    }
                } finally {
                    decoder.recycle()
                }
            }.getOrNull()?.also { cache.put(file.path, it) }
        }

        /** Pure-pixel measurement on a square [size]×[size] ARGB buffer, so it is unit-testable. */
        internal fun fromPixels(pixels: IntArray, size: Int): ArtEdges {
            val cardTopRows = (size * CARD_TOP).roundToInt().coerceAtLeast(1)
            return ArtEdges(
                average = ArtColor.average(pixels, size, 0, size, 0, size),
                bottomHalf = ArtColor.average(pixels, size, 0, size, size / 2, size),
                cardTop = ArtColor.average(pixels, size, size / 4, size - size / 4, 0, cardTopRows),
            )
        }

        /** The largest power of two that still leaves [size] at least [target] pixels. */
        private fun sampleFor(size: Int, target: Int): Int {
            var sample = 1
            while (size / (sample * 2) >= target) sample *= 2
            return sample
        }

        private fun tone(color: Color): Double {
            val argb = (0xff shl 24) or ((color.red * 255).toInt() shl 16) or ((color.green * 255).toInt() shl 8) or (color.blue * 255).toInt()
            return Hct.fromInt(argb).tone
        }

        private fun grey(tone: Double) = Color(Hct.from(0.0, 0.0, tone).toInt())

        private const val CARD_TOP = 0.15f
        private const val DARK_BELOW = 50.0
        private const val LIGHT_FROM = 55.0

        /**
         * Backdrop surface (`surfaceDim`: tone 6 dark, tone 87 light) and primary/secondary text
         * tones (80 dark, 40 light), neutral so measurements don't depend on the color seed.
         */
        private val DARK_BACKDROP = grey(6.0)
        private val LIGHT_BACKDROP = grey(87.0)
        private val DARK_TEXT = grey(80.0)
        private val LIGHT_TEXT = grey(40.0)
        private const val TEXT_CONTRAST = 4.5f
        private const val DARK_TONING = 0.36f
        private const val LIGHT_TONING = 0.44f
        private const val MAX_TONING = 0.96f
    }
}
