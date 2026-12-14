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
 * What Now Playing takes from a cover besides the picture, all from a single downscaled decode of
 * the center square that's shown. Each [Edge] is sampled left to right into [STOPS] colors,
 * smoothed so one bright detail can't paint a stripe, plus its overall average; the page carries
 * those colors up into the status bar and down into the controls. [bottomDetail], [topDetail], and
 * [bordered] pick the [style]; [average] and [bottomHalf] measure the cover's body for [ArtStyle.Card]
 * and contrast toning; [cardTop] measures the center top behind a card's status bar; [above] is the
 * strip just above [bottom], telling where the bottom's colors are heading (see [trend]).
 */
data class ArtEdges(
    val top: Edge,
    val bottom: Edge,
    val above: Edge,
    val average: Color,
    val bottomHalf: Color,
    val cardTop: Color,
    val bottomDetail: EdgeDetail,
    val topDetail: EdgeDetail = EdgeDetail(0f, 0f),
    val bordered: Boolean = false,
    /** How the page shows the cover: [measured], or the album's (see [forAlbum]). */
    val style: ArtStyle = ArtStyle.of(bottomDetail, topDetail, bordered),
) {
    data class Edge(val average: Color, val stops: List<Color>) {
        val light: Boolean = tone(average) >= LIGHT_FROM

        /** The stops drawn toward their average, for a busy edge: a band of its colors, not of its shapes. */
        fun calmed(): Edge = copy(stops = stops.map { ArtColor.mix(it, average, CALM_BUSY_EDGE) })
    }

    /** The style this cover's own edges ask for. */
    val measured: ArtStyle = ArtStyle.of(bottomDetail, topDetail, bordered)

    /** This cover shown in its album's style (see [ArtStyle.forAlbum]). */
    fun forAlbum(albumId: Long?): ArtEdges = ArtStyle.forAlbum(albumId, measured).let { if (it == style) this else copy(style = it) }

    /**
     * The page is light or dark to match what it continues: the bottom edge, which fades into it,
     * or for a card the whole cover, which its page is a blur of.
     */
    val darkPage: Boolean = tone(if (style == ArtStyle.Card) average else bottom.average) < DARK_BELOW

    /**
     * Card: how much of the page's own color covers the blurred cover, at least, so the page's
     * smallest text reads on it (WCAG AA) — evaluated on the saturated blur of both the whole cover
     * and its lower half (where the controls actually sit).
     */
    val cardToning: Float = maxOf(
        toning(ArtColor.saturate(average, CARD_SATURATION_FACTOR), CARD_TONING),
        toning(ArtColor.saturate(bottomHalf, CARD_SATURATION_FACTOR), CARD_TONING),
    )

    /** Dissolve: how far the page settles into its own color under the controls, for the same reason. */
    val dissolveToning: Float = maxOf(
        toning(ArtColor.saturate(bottom.average, DISSOLVE_SATURATION_FACTOR), DISSOLVE_TONING),
        toning(ArtColor.saturate(bottomHalf, DISSOLVE_SATURATION_FACTOR), DISSOLVE_TONING),
    )

    /**
     * Dark status bar icons over a light top: the cover's top edge, or for a card the top of its
     * page, a saturated blur of the cover's top toned toward the page.
     */
    val lightTop: Boolean = when (style) {
        ArtStyle.Card -> tone(ArtColor.mix(ArtColor.saturate(cardTop, CARD_SATURATION_FACTOR), pageSurface(), cardToning)) >= LIGHT_FROM
        else -> top.light
    }

    /** The colors the bottom edge is heading toward, a little past the cover (see [ArtColor.trend]). */
    val trend: List<Color> = bottom.stops.zip(above.stops) { edge, up ->
        ArtColor.trend(edge, up, TREND, TREND_LIMIT)
    }

    private fun pageSurface() = if (darkPage) DARK_SURFACE else LIGHT_SURFACE

    private fun toning(field: Color, from: Float): Float {
        val text = if (darkPage) DARK_TEXT else LIGHT_TEXT
        return ArtColor.toning(field, pageSurface(), text, TEXT_CONTRAST, from).coerceAtMost(MAX_TONING)
    }

    companion object {
        const val STOPS = 16
        const val DISSOLVE_SATURATION_FACTOR = 1.25f
        const val CARD_SATURATION_FACTOR = 1.45f
        private val cache = LruCache<String, ArtEdges>(64)

        /** Already measured: no wait, so a cover seen before never opens on the wrong colors. */
        fun cached(file: File): ArtEdges? = cache.get(file.path)

        /** Clears cached edge measurements (e.g. after a library rescan prunes art). */
        internal fun clearCache() = cache.evictAll()

        /**
         * Decodes the center square once at [EdgeDetail.WIDTH]×[EdgeDetail.WIDTH] and measures
         * every edge, detail score, border check, and color average from that single sample.
         */
        suspend fun of(file: File): ArtEdges? = cached(file) ?: withContext(Dispatchers.IO) {
            runCatching {
                val decoder = BitmapRegionDecoder.newInstance(file.path)
                try {
                    val s = minOf(decoder.width, decoder.height)
                    if (s < 2) return@runCatching null
                    val x0 = (decoder.width - s) / 2
                    val y0 = (decoder.height - s) / 2
                    val options = BitmapFactory.Options().apply { inSampleSize = sampleFor(s, EdgeDetail.WIDTH * 2) }
                    val region = decoder.decodeRegion(Rect(x0, y0, x0 + s, y0 + s), options) ?: return@runCatching null
                    val sample = EdgeDetail.WIDTH
                    val scaled = if (region.width == sample && region.height == sample) region
                    else Bitmap.createScaledBitmap(region, sample, sample, true)
                    try {
                        val pixels = IntArray(sample * sample)
                        scaled.getPixels(pixels, 0, sample, 0, 0, sample, sample)
                        fromPixels(pixels, sample).also {
                            if (BuildConfig.DEBUG) {
                                Log.d(TAG, "${file.parentFile?.name}/${file.name}: bottom=${it.bottomDetail} top=${it.topDetail} bordered=${it.bordered} -> ${it.style}")
                            }
                        }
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
            val strip = (size * STRIP).roundToInt().coerceAtLeast(1)
            val detailStrip = (size * DETAIL_STRIP).roundToInt().coerceAtLeast(2)
            val cardTopRows = (size * CARD_TOP).roundToInt().coerceAtLeast(1)
            val rawTop = edge(pixels, size, 0, strip)
            val topDetail = EdgeDetail.of(pixels, size, size, 0, detailStrip)
            val bottomDetail = EdgeDetail.of(pixels, size, size, size - detailStrip, size)
            val bordered = ArtStyle.hasBorder(pixels, size, size)
            val topBusy = ArtStyle.of(topDetail) != ArtStyle.Matched
            return ArtEdges(
                top = if (topBusy) rawTop.calmed() else rawTop,
                bottom = edge(pixels, size, size - strip, size),
                above = edge(pixels, size, (size - 2 * strip).coerceAtLeast(0), size - strip),
                average = ArtColor.average(pixels, size, 0, size, 0, size),
                bottomHalf = ArtColor.average(pixels, size, 0, size, size / 2, size),
                cardTop = ArtColor.average(pixels, size, size / 4, size - size / 4, 0, cardTopRows),
                bottomDetail = bottomDetail,
                topDetail = topDetail,
                bordered = bordered,
            )
        }

        private fun edge(pixels: IntArray, width: Int, fromY: Int, untilY: Int): Edge {
            fun sliceAverage(fromX: Int, untilX: Int): FloatArray =
                ArtColor.average(pixels, width, fromX, untilX, fromY, untilY).let { floatArrayOf(it.red, it.green, it.blue) }
            val raw = List(STOPS) { i ->
                val from = i * width / STOPS
                sliceAverage(from, ((i + 1) * width / STOPS).coerceIn(from + 1, width))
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
            val all = sliceAverage(0, width)
            return Edge(Color(all[0], all[1], all[2]), stops)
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

        private const val STRIP = 0.03f
        /** How much of an edge [ArtStyle] judges: about the depth the page's fade covers. */
        private const val DETAIL_STRIP = 0.08f
        /** Card: how far down the cover its page's top reaches before the status bar's veil ends. */
        private const val CARD_TOP = 0.15f
        private const val TAG = "ArtEdges"
        private const val DARK_BELOW = 50.0
        private const val LIGHT_FROM = 60.0
        /** How far a busy edge's stops are drawn toward its average. */
        private const val CALM_BUSY_EDGE = 0.7f
        /** How far past the cover the bottom's trend carries (in strips), and the most it may change a channel. */
        private const val TREND = 3f
        private const val TREND_LIMIT = 0.08f

        /**
         * The page's surface and lightest/darkest text tones (covering both onSurfaceVariant and
         * primary, which sits at tone 40 in light schemes), neutral so measures don't depend on seed.
         */
        private val DARK_SURFACE = grey(6.0)
        private val LIGHT_SURFACE = grey(98.0)
        private val DARK_TEXT = grey(80.0)
        private val LIGHT_TEXT = grey(40.0)
        private const val TEXT_CONTRAST = 4.5f
        private const val CARD_TONING = 0.38f
        private const val DISSOLVE_TONING = 0.62f
        private const val MAX_TONING = 0.9f
    }
}
