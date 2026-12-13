package com.gregmking.tune.core.design

import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import com.materialkolor.hct.Hct
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The colors along a cover's bottom edge, for Now Playing: [stops] samples the edge left to
 * right, so the area below the cover carries the cover's own colors straight down before fading
 * into the album scheme, which is light or dark to match the edge ([bottom], its average).
 */
data class ArtEdges(val bottom: Color, val stops: List<Color>) {
    /** A dark bottom edge fades into a dark page; a light one into a light page. */
    val darkPage: Boolean get() = tone(bottom) < DARK_BELOW

    companion object {
        private val cache = LruCache<String, ArtEdges>(64)

        /** Already measured: no wait, so a cover seen before never opens on the wrong colors. */
        fun cached(file: File): ArtEdges? = cache.get(file.path)

        /**
         * Averages a thin strip along the bottom edge, in [STOPS] slices left to right and as a
         * whole, decoding only that strip.
         */
        suspend fun of(file: File): ArtEdges? = cached(file) ?: withContext(Dispatchers.IO) {
            runCatching {
                val decoder = BitmapRegionDecoder.newInstance(file.path) ?: return@runCatching null
                try {
                    val w = decoder.width
                    val h = decoder.height
                    val strip = (h * STRIP).toInt().coerceAtLeast(1)
                    val options = BitmapFactory.Options().apply { inSampleSize = 2 }
                    val bitmap = decoder.decodeRegion(Rect(0, h - strip, w, h), options)
                    try {
                        val bw = bitmap.width
                        val bh = bitmap.height
                        val pixels = IntArray(bw * bh)
                        bitmap.getPixels(pixels, 0, bw, 0, 0, bw, bh)
                        fun average(from: Int, until: Int): Color {
                            var r = 0L; var g = 0L; var b = 0L; var n = 0
                            for (y in 0 until bh) for (x in from until until) {
                                val p = pixels[y * bw + x]
                                r += (p shr 16) and 0xff; g += (p shr 8) and 0xff; b += p and 0xff; n++
                            }
                            n = n.coerceAtLeast(1)
                            return Color((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
                        }
                        val stops = List(STOPS) { i ->
                            average(i * bw / STOPS, ((i + 1) * bw / STOPS).coerceAtLeast(i * bw / STOPS + 1).coerceAtMost(bw))
                        }
                        ArtEdges(bottom = average(0, bw), stops = stops)
                    } finally {
                        bitmap.recycle()
                    }
                } finally {
                    decoder.recycle()
                }
            }.getOrNull()?.also { cache.put(file.path, it) }
        }

        private fun tone(color: Color): Double {
            val argb = (0xff shl 24) or ((color.red * 255).toInt() shl 16) or ((color.green * 255).toInt() shl 8) or (color.blue * 255).toInt()
            return Hct.fromInt(argb).tone
        }

        const val STOPS = 16
        private const val STRIP = 0.015f
        private const val DARK_BELOW = 50.0
    }
}

/** The cover's edges: immediate when measured before, otherwise a moment after it loads. */
@Composable
fun rememberArtEdges(file: File?): State<ArtEdges?> =
    produceState(file?.let(ArtEdges::cached), file) {
        value = file?.let { ArtEdges.of(it) }
    }
