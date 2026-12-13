package com.gregmking.refrain.core.design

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
import kotlin.math.abs

/**
 * A cover's top and bottom edges, for Now Playing. Each [Edge] is sampled left to right into
 * [STOPS] colors, smoothed so one bright detail can't paint a stripe, plus its overall average.
 * The page carries those colors up into the status bar and down into the controls; the page's
 * light or dark follows the bottom edge, the status bar icons the top edge.
 */
data class ArtEdges(val top: Edge, val bottom: Edge) {
    data class Edge(val average: Color, val stops: List<Color>) {
        val light: Boolean get() = tone(average) >= LIGHT_FROM
    }

    /** A dark bottom edge fades into a dark page; a light one into a light page. */
    val darkPage: Boolean get() = tone(bottom.average) < DARK_BELOW

    companion object {
        const val STOPS = 16
        private val cache = LruCache<String, ArtEdges>(64)

        /** Already measured: no wait, so a cover seen before never opens on the wrong colors. */
        fun cached(file: File): ArtEdges? = cache.get(file.path)

        /** Decodes only a strip along each edge, at reduced resolution. */
        suspend fun of(file: File): ArtEdges? = cached(file) ?: withContext(Dispatchers.IO) {
            runCatching {
                val decoder = BitmapRegionDecoder.newInstance(file.path) ?: return@runCatching null
                try {
                    val w = decoder.width
                    val h = decoder.height
                    val strip = (h * STRIP).toInt().coerceAtLeast(1)
                    ArtEdges(
                        top = decoder.edge(Rect(0, 0, w, strip)),
                        bottom = decoder.edge(Rect(0, h - strip, w, h)),
                    )
                } finally {
                    decoder.recycle()
                }
            }.getOrNull()?.also { cache.put(file.path, it) }
        }

        private fun BitmapRegionDecoder.edge(rect: Rect): Edge {
            val bitmap = decodeRegion(rect, BitmapFactory.Options().apply { inSampleSize = 2 })
            try {
                val bw = bitmap.width
                val bh = bitmap.height
                val pixels = IntArray(bw * bh)
                bitmap.getPixels(pixels, 0, bw, 0, 0, bw, bh)
                fun average(from: Int, until: Int): FloatArray {
                    var r = 0L; var g = 0L; var b = 0L; var n = 0
                    for (y in 0 until bh) for (x in from until until) {
                        val p = pixels[y * bw + x]
                        r += (p shr 16) and 0xff; g += (p shr 8) and 0xff; b += p and 0xff; n++
                    }
                    n = n.coerceAtLeast(1)
                    return floatArrayOf(r / n / 255f, g / n / 255f, b / n / 255f)
                }
                val raw = List(STOPS) { i ->
                    val from = i * bw / STOPS
                    average(from, ((i + 1) * bw / STOPS).coerceIn(from + 1, bw))
                }
                // A soft blur across the slices: neighbours count, so the colors flow sideways
                // the way the cover does instead of switching every slice.
                val stops = List(STOPS) { i ->
                    val sum = FloatArray(3)
                    var weights = 0f
                    for (k in -2..2) {
                        val weight = (3 - abs(k)).toFloat()
                        val c = raw[(i + k).coerceIn(0, STOPS - 1)]
                        for (ch in 0..2) sum[ch] += c[ch] * weight
                        weights += weight
                    }
                    Color(sum[0] / weights, sum[1] / weights, sum[2] / weights)
                }
                val all = average(0, bw)
                return Edge(Color(all[0], all[1], all[2]), stops)
            } finally {
                bitmap.recycle()
            }
        }

        private fun tone(color: Color): Double {
            val argb = (0xff shl 24) or ((color.red * 255).toInt() shl 16) or ((color.green * 255).toInt() shl 8) or (color.blue * 255).toInt()
            return Hct.fromInt(argb).tone
        }

        private const val STRIP = 0.03f
        private const val DARK_BELOW = 50.0
        private const val LIGHT_FROM = 60.0
    }
}

/** The cover's edges: immediate when measured before, otherwise a moment after it loads. */
@Composable
fun rememberArtEdges(file: File?): State<ArtEdges?> =
    produceState(file?.let(ArtEdges::cached), file) {
        value = file?.let { ArtEdges.of(it) }
    }
