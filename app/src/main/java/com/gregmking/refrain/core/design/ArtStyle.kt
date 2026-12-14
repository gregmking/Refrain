package com.gregmking.refrain.core.design

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/**
 * How Now Playing presents a cover, chosen from what lies along its bottom edge, where the cover
 * meets the page. Whatever the page does past that edge must not repeat the cover's shapes, or it
 * reads as a copy: so a calm edge simply carries on, soft detail dissolves into color, and hard
 * graphic edges (lettering, flat shapes), which smear under any blur, get a frame instead.
 */
enum class ArtStyle {
    /** A calm edge: the cover's sampled edge colors carry on below it, so the join can't be seen. */
    Matched,

    /** Soft detail (photos, figures, texture): the cover's last quarter fades into a heavy blur of itself. */
    Dissolve,

    /** Hard graphic edges: the whole cover, inset and rounded, over a slowly drifting blur of itself. */
    Card;

    companion object {
        fun of(edge: EdgeDetail): ArtStyle = when {
            edge.detail < CALM_DETAIL && edge.hard < CALM_HARD -> Matched
            edge.hard > CARD_HARD || (edge.detail > BUSY_DETAIL && edge.hard > BUSY_HARD) -> Card
            else -> Dissolve
        }

        /**
         * One style for a whole album, so the page doesn't reshape from track to track when its
         * tracks carry slightly different copies of the cover: the boldest [measured] so far for
         * [albumId] (a card suits any cover; a matched edge only a calm one). With no album, the
         * cover's own.
         */
        fun forAlbum(albumId: Long?, measured: ArtStyle): ArtStyle {
            if (albumId == null) return measured
            synchronized(albums) {
                val style = maxOf(albums[albumId] ?: measured, measured)
                albums[albumId] = style
                return style
            }
        }

        /** Forgets every album's style. For tests. */
        internal fun forgetAlbums() = synchronized(albums) { albums.clear() }

        /** The most recently shown albums' styles, oldest dropped first. */
        private val albums = object : LinkedHashMap<Long, ArtStyle>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ArtStyle>?) = size > ALBUMS
        }
        private const val ALBUMS = 256

        private const val CALM_DETAIL = 1.6f
        private const val CALM_HARD = 1f
        private const val CARD_HARD = 3f
        private const val BUSY_DETAIL = 4f
        private const val BUSY_HARD = 1f
    }
}

/**
 * How much is going on in a strip of a cover, measured at [WIDTH] pixels across so every cover is
 * judged at the same scale: [detail] is the mean color change between neighbouring pixels (×100),
 * [hard] the share of pixels, in percent, with a neighbour more than [HARD_STEP] of the way across
 * the color cube from them: the sharp, high-contrast edges of lettering and flat shapes, which soft
 * texture such as grass or skin rarely has.
 */
data class EdgeDetail(val detail: Float, val hard: Float) {
    companion object {
        const val WIDTH = 128
        private const val HARD_STEP = 0.3f
        private val CUBE = sqrt(3f) * 255f

        /** [pixels] are ARGB, [width] across, row after row. */
        fun of(pixels: IntArray, width: Int, height: Int): EdgeDetail {
            if (width < 2 || height < 2) return EdgeDetail(0f, 0f)
            var sum = 0.0
            var hard = 0
            var n = 0
            for (y in 0 until height - 1) for (x in 0 until width - 1) {
                val p = pixels[y * width + x]
                val gx = step(p, pixels[y * width + x + 1])
                val gy = step(p, pixels[(y + 1) * width + x])
                sum += hypot(gx, gy)
                if (max(gx, gy) > HARD_STEP) hard++
                n++
            }
            return EdgeDetail((100 * sum / n).toFloat(), 100f * hard / n)
        }

        private fun step(a: Int, b: Int): Float {
            val dr = ((a shr 16) and 0xff) - ((b shr 16) and 0xff)
            val dg = ((a shr 8) and 0xff) - ((b shr 8) and 0xff)
            val db = (a and 0xff) - (b and 0xff)
            return sqrt((dr * dr + dg * dg + db * db).toFloat()) / CUBE
        }
    }
}
