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
 * What Now Playing takes from a cover besides the picture, all from the square that's shown (the
 * center of a cover that isn't square). Each [Edge] is sampled left to right into [STOPS] colors,
 * smoothed so one bright detail can't paint a stripe, plus its overall average; the page carries
 * those colors up into the status bar and down into the controls. [bottomDetail] measures what lies
 * along the bottom edge, which picks the [style]; [average] is the whole cover's color, which a
 * [ArtStyle.Card]'s page is made from, and [cardTop] the color of its top, which that page's top
 * is a blur of. [above] is a strip just above [bottom], which tells where the bottom's colors are
 * heading (see [trend]).
 */
data class ArtEdges(
    val top: Edge,
    val bottom: Edge,
    val above: Edge,
    val average: Color,
    val cardTop: Color,
    val bottomDetail: EdgeDetail,
    /** How the page shows the cover: [measured], or the album's (see [forAlbum]). */
    val style: ArtStyle = ArtStyle.of(bottomDetail),
) {
    data class Edge(val average: Color, val stops: List<Color>) {
        val light: Boolean get() = tone(average) >= LIGHT_FROM

        /** The stops drawn toward their average, for a busy edge: a band of its colors, not of its shapes. */
        fun calmed(): Edge = copy(stops = stops.map { ArtColor.mix(it, average, CALM_BUSY_EDGE) })
    }

    /** The style this cover's own bottom edge asks for. */
    val measured: ArtStyle get() = ArtStyle.of(bottomDetail)

    /** This cover shown in its album's style (see [ArtStyle.forAlbum]). */
    fun forAlbum(albumId: Long?): ArtEdges = ArtStyle.forAlbum(albumId, measured).let { if (it == style) this else copy(style = it) }

    /**
     * The page is light or dark to match what it continues: the bottom edge, which fades into it,
     * or for a card the whole cover, which its page is a blur of.
     */
    val darkPage: Boolean get() = tone(if (style == ArtStyle.Card) average else bottom.average) < DARK_BELOW

    /**
     * Dark status bar icons over a light top: the cover's top edge, or for a card the top of its
     * page, a blur of the cover's top toned toward the page.
     */
    val lightTop: Boolean get() = when (style) {
        ArtStyle.Card -> tone(ArtColor.mix(cardTop, pageSurface(), cardToning)) >= LIGHT_FROM
        else -> top.light
    }

    /** The colors the bottom edge is heading toward, a little past the cover (see [ArtColor.trend]). */
    val trend: List<Color> get() = bottom.stops.zip(above.stops) { edge, up ->
        ArtColor.trend(edge, up, TREND, TREND_LIMIT)
    }

    /**
     * Card: how much of the page's own color covers the blurred cover, at least, so the page's
     * smallest text reads on it (WCAG AA): no more, so the cover's colors show as much as they can.
     */
    val cardToning: Float get() = toning(average, CARD_TONING)

    /** Dissolve: how far the page settles into its own color under the controls, for the same reason. */
    val dissolveToning: Float get() = toning(bottom.average, DISSOLVE_TONING)

    private fun pageSurface() = if (darkPage) DARK_SURFACE else LIGHT_SURFACE

    private fun toning(field: Color, from: Float): Float {
        val text = if (darkPage) DARK_TEXT else LIGHT_TEXT
        return ArtColor.toning(field, pageSurface(), text, TEXT_CONTRAST, from).coerceAtMost(MAX_TONING)
    }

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
                    // The square Now Playing shows: the center of a cover that isn't square.
                    val s = minOf(decoder.width, decoder.height)
                    val x0 = (decoder.width - s) / 2
                    val y0 = (decoder.height - s) / 2
                    fun rows(from: Int, until: Int) = Rect(x0, y0 + from, x0 + s, y0 + until)
                    val strip = (s * STRIP).toInt().coerceAtLeast(1)
                    val detailStrip = (s * DETAIL_STRIP).toInt().coerceAtLeast(2)
                    // A busy top edge (lettering, a skyline) gives the band above the cover its
                    // colors only, smoothed, never a row of blotches where its shapes were.
                    val top = decoder.edge(rows(0, strip))
                    val topBusy = ArtStyle.of(decoder.detail(rows(0, detailStrip))) != ArtStyle.Matched
                    // A card's page is the cover drawn page-tall: its top shows the middle of
                    // the cover's top, across about half the cover's width.
                    val cardTopRect = Rect(x0 + s / 4, y0, x0 + s - s / 4, y0 + (s * CARD_TOP).toInt().coerceAtLeast(1))
                    ArtEdges(
                        top = if (topBusy) top.calmed() else top,
                        bottom = decoder.edge(rows(s - strip, s)),
                        above = decoder.edge(rows((s - 2 * strip).coerceAtLeast(0), s - strip)),
                        average = decoder.average(rows(0, s)),
                        cardTop = decoder.average(cardTopRect),
                        bottomDetail = decoder.detail(rows(s - detailStrip, s)),
                    ).also {
                        if (BuildConfig.DEBUG) Log.d(TAG, "${file.parentFile?.name}/${file.name}: ${it.bottomDetail} top busy $topBusy -> ${it.style}")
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
                // Weighted by alpha: a transparent background counts for nothing, not as black.
                fun average(from: Int, until: Int): FloatArray =
                    ArtColor.average(pixels, bw, from, until).let { floatArrayOf(it.red, it.green, it.blue) }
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

        /** [rect]'s average color, weighted by alpha, from a copy a few dozen pixels across. */
        private fun BitmapRegionDecoder.average(rect: Rect): Color {
            val options = BitmapFactory.Options().apply { inSampleSize = sampleFor(maxOf(rect.width(), rect.height()), 32) }
            val bitmap = decodeRegion(rect, options)
            try {
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                return ArtColor.average(pixels, bitmap.width)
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

        private fun grey(tone: Double) = Color(Hct.from(0.0, 0.0, tone).toInt())

        private const val STRIP = 0.03f
        /** How much of the bottom [ArtStyle] judges: about the depth the page's fade covers. */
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
         * The page's surface and smallest text (onSurfaceVariant) in a dark and a light scheme, by
         * Material's tones: neutral, so a cover's measures don't depend on the seed.
         */
        private val DARK_SURFACE = grey(6.0)
        private val LIGHT_SURFACE = grey(98.0)
        private val DARK_TEXT = grey(80.0)
        private val LIGHT_TEXT = grey(30.0)
        private const val TEXT_CONTRAST = 4.5f
        private const val CARD_TONING = 0.3f
        private const val DISSOLVE_TONING = 0.62f
        private const val MAX_TONING = 0.9f
    }
}
