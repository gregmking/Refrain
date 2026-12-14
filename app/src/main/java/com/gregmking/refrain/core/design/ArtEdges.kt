package com.gregmking.refrain.core.design

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import com.gregmking.refrain.BuildConfig
import com.materialkolor.hct.Hct
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What Now Playing takes from a cover besides the picture. Each [Edge] is sampled left to right
 * into [STOPS] colors, smoothed so one bright detail can't paint a stripe, plus its overall
 * average; the page carries those colors up into the status bar and down into the controls.
 * [bottomDetail] measures what lies along the bottom edge, which picks the [style]; [average] is
 * the whole cover's color, which a [ArtStyle.Card]'s page is made from.
 */
data class ArtEdges(val top: Edge, val bottom: Edge, val average: Color, val bottomDetail: EdgeDetail) {
    data class Edge(val average: Color, val stops: List<Color>) {
        val light: Boolean get() = tone(average) >= LIGHT_FROM
    }

    val style: ArtStyle = ArtStyle.of(bottomDetail)

    /**
     * The page is light or dark to match what it continues: the bottom edge, which fades into it,
     * or for a card the whole cover, which its page is a blur of.
     */
    val darkPage: Boolean get() = tone(if (style == ArtStyle.Card) average else bottom.average) < DARK_BELOW

    /** Dark status bar icons over a light top: the cover's top edge, or for a card the page. */
    val lightTop: Boolean get() = if (style == ArtStyle.Card) !darkPage else top.light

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
                    val detailStrip = (h * DETAIL_STRIP).toInt().coerceAtLeast(2)
                    ArtEdges(
                        top = decoder.edge(Rect(0, 0, w, strip)),
                        bottom = decoder.edge(Rect(0, h - strip, w, h)),
                        average = decoder.average(Rect(0, 0, w, h)),
                        bottomDetail = decoder.detail(Rect(0, h - detailStrip, w, h)),
                    ).also {
                        if (BuildConfig.DEBUG) Log.d(TAG, "${file.parentFile?.name}/${file.name}: ${it.bottomDetail} -> ${it.style}")
                    }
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

        /** The strip measured at [EdgeDetail.WIDTH] pixels across, whatever the cover's size. */
        private fun BitmapRegionDecoder.detail(rect: Rect): EdgeDetail {
            val options = BitmapFactory.Options().apply { inSampleSize = sampleFor(rect.width(), EdgeDetail.WIDTH * 2) }
            val strip = decodeRegion(rect, options)
            val rows = (EdgeDetail.WIDTH * rect.height().toFloat() / rect.width()).roundToInt().coerceAtLeast(2)
            val scaled = Bitmap.createScaledBitmap(strip, EdgeDetail.WIDTH, rows, true)
            try {
                val pixels = IntArray(EdgeDetail.WIDTH * rows)
                scaled.getPixels(pixels, 0, EdgeDetail.WIDTH, 0, 0, EdgeDetail.WIDTH, rows)
                return EdgeDetail.of(pixels, EdgeDetail.WIDTH, rows)
            } finally {
                if (scaled !== strip) scaled.recycle()
                strip.recycle()
            }
        }

        /** The whole cover's average color, from a copy a few dozen pixels across. */
        private fun BitmapRegionDecoder.average(rect: Rect): Color {
            val options = BitmapFactory.Options().apply { inSampleSize = sampleFor(maxOf(rect.width(), rect.height()), 32) }
            val bitmap = decodeRegion(rect, options)
            try {
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                var r = 0L; var g = 0L; var b = 0L
                for (p in pixels) { r += (p shr 16) and 0xff; g += (p shr 8) and 0xff; b += p and 0xff }
                val n = pixels.size.coerceAtLeast(1) * 255f
                return Color(r / n, g / n, b / n)
            } finally {
                bitmap.recycle()
            }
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

        private const val STRIP = 0.03f
        /** How much of the bottom [ArtStyle] judges: about the depth the page's fade covers. */
        private const val DETAIL_STRIP = 0.08f
        private const val TAG = "ArtEdges"
        private const val DARK_BELOW = 50.0
        private const val LIGHT_FROM = 60.0
    }
}
