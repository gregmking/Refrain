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
 * The color along a cover's bottom edge, for the edge-to-edge Now Playing: the page
 * below the art starts at the bottom edge's color and fades into the album scheme, which is light
 * or dark to match that edge.
 */
data class ArtEdges(val bottom: Color) {
    /** A dark bottom edge fades into a dark page; a light one into a light page. */
    val darkPage: Boolean get() = tone(bottom) < DARK_BELOW

    companion object {
        private val cache = LruCache<String, ArtEdges>(64)

        /** Already measured: no wait, so a cover seen before never opens on the wrong colors. */
        fun cached(file: File): ArtEdges? = cache.get(file.path)

        /** Averages a thin strip along the bottom edge, decoding only that strip at low resolution. */
        suspend fun of(file: File): ArtEdges? = cached(file) ?: withContext(Dispatchers.IO) {
            runCatching {
                val decoder = BitmapRegionDecoder.newInstance(file.path) ?: return@runCatching null
                try {
                    val w = decoder.width
                    val h = decoder.height
                    val strip = (h * STRIP).toInt().coerceAtLeast(1)
                    fun average(rect: Rect): Color {
                        val options = BitmapFactory.Options().apply { inSampleSize = 4 }
                        val bitmap = decoder.decodeRegion(rect, options)
                        try {
                            val pixels = IntArray(bitmap.width * bitmap.height)
                            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                            var r = 0L; var g = 0L; var b = 0L
                            for (p in pixels) { r += (p shr 16) and 0xff; g += (p shr 8) and 0xff; b += p and 0xff }
                            val n = pixels.size.coerceAtLeast(1)
                            return Color((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
                        } finally {
                            bitmap.recycle()
                        }
                    }
                    ArtEdges(bottom = average(Rect(0, h - strip, w, h)))
                } finally {
                    decoder.recycle()
                }
            }.getOrNull()?.also { cache.put(file.path, it) }
        }

        private fun tone(color: Color): Double {
            val argb = (0xff shl 24) or ((color.red * 255).toInt() shl 16) or ((color.green * 255).toInt() shl 8) or (color.blue * 255).toInt()
            return Hct.fromInt(argb).tone
        }

        private const val STRIP = 0.03f
        private const val DARK_BELOW = 50.0
    }
}

/** The cover's edges: immediate when measured before, otherwise a moment after it loads. */
@Composable
fun rememberArtEdges(file: File?): State<ArtEdges?> =
    produceState(file?.let(ArtEdges::cached), file) {
        value = file?.let { ArtEdges.of(it) }
    }
