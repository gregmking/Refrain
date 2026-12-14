package com.gregmking.refrain.core.design

import androidx.compose.ui.graphics.Color
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/**
 * How Now Playing presents a cover, chosen from what lies along its edges, where the cover meets
 * the page. Whatever the page does past an edge must not repeat the cover's shapes, or it reads as
 * a copy: so a calm edge simply carries on, soft detail dissolves into color, and hard graphic
 * edges (lettering, flat shapes) or pre-framed borders get a card instead.
 */
enum class ArtStyle {
    /** A calm edge: the cover's sampled edge colors carry on below it, so the join can't be seen. */
    Matched,

    /** Soft detail (photos, figures, texture): the cover's last stretch fades into a heavy blur of itself. */
    Dissolve,

    /** Hard graphic edges or framed borders: the whole cover, inset and rounded, over a slowly drifting blur. */
    Card;

    companion object {
        fun of(edge: EdgeDetail): ArtStyle = when {
            edge.detail < CALM_DETAIL && edge.hard < CALM_HARD -> Matched
            edge.hard > CARD_HARD || (edge.detail > BUSY_DETAIL && edge.hard > BUSY_HARD) -> Card
            else -> Dissolve
        }

        /**
         * Classifies a cover from both its bottom and top strips plus border detection: a framed
         * cover or one with hard graphic detail at its top edge becomes a [Card] so neither its
         * border nor top lettering is faded out.
         */
        fun of(bottom: EdgeDetail, top: EdgeDetail, bordered: Boolean = false): ArtStyle = when {
            bordered || of(top) == Card -> Card
            else -> of(bottom)
        }

        /**
         * True when [pixels] has a uniform outer frame on all four sides (e.g. a 8–20% matte or
         * Polaroid border) with a clear color step into the inner artwork: extending such a border
         * into a blurred page reads as a double frame, so it should be shown as a [Card].
         */
        fun hasBorder(pixels: IntArray, width: Int, height: Int): Boolean {
            val side = minOf(width, height)
            if (side < 16) return false
            val band = (side * BORDER_OUTER).toInt().coerceAtLeast(1)
            val top = ArtColor.average(pixels, width, 0, width, 0, band)
            val bottom = ArtColor.average(pixels, width, 0, width, height - band, height)
            val left = ArtColor.average(pixels, width, 0, band, band, height - band)
            val right = ArtColor.average(pixels, width, width - band, width, band, height - band)
            val outer = Color(
                (top.red + bottom.red + left.red + right.red) / 4f,
                (top.green + bottom.green + left.green + right.green) / 4f,
                (top.blue + bottom.blue + left.blue + right.blue) / 4f,
            )
            if (maxOf(
                    ArtColor.distance(top, outer),
                    ArtColor.distance(bottom, outer),
                    ArtColor.distance(left, outer),
                    ArtColor.distance(right, outer),
                ) > BORDER_UNIFORM
            ) return false

            val inset = (side * BORDER_INSET).toInt()
            val ring = (side * BORDER_RING).toInt().coerceAtLeast(2)
            if (inset + ring >= side - inset) return false
            val innerSides = listOf(
                ArtColor.average(pixels, width, inset, width - inset, inset, inset + ring),
                ArtColor.average(pixels, width, inset, width - inset, height - inset - ring, height - inset),
                ArtColor.average(pixels, width, inset, inset + ring, inset, height - inset),
                ArtColor.average(pixels, width, width - inset - ring, width - inset, inset, height - inset),
            )
            return innerSides.count { ArtColor.distance(it, outer) >= BORDER_STEP } >= 3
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

        /** Forgets every album's style (on library rescan / art prune, and for tests). */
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

        private const val BORDER_OUTER = 0.04f
        private const val BORDER_INSET = 0.18f
        private const val BORDER_RING = 0.06f
        private const val BORDER_UNIFORM = 0.08f
        private const val BORDER_STEP = 0.14f
    }
}

/**
 * How much is going on in a strip of a cover, measured at [WIDTH] pixels across so every cover is
 * judged at the same scale: [detail] is the mean color change between neighbouring pixels (×100),
 * [hard] the share of pixels, in percent, with a neighbour more than [HARD_STEP] of the way across
 * the color cube from them: the sharp, high-contrast edges of lettering and flat shapes, which soft
 * texture such as grass or skin rarely has. Transparent pixels are ignored so PNG margins never
 * produce false hard edges.
 */
data class EdgeDetail(val detail: Float, val hard: Float) {
    companion object {
        const val WIDTH = 128
        private const val HARD_STEP = 0.3f
        private const val OPAQUE_ALPHA = 128
        private val CUBE = sqrt(3f) * 255f

        /** [pixels] are ARGB, [width] across, row after row, evaluated over rows [fromY] until [untilY]. */
        fun of(pixels: IntArray, width: Int, height: Int, fromY: Int = 0, untilY: Int = height): EdgeDetail {
            val endY = untilY.coerceAtMost(height)
            if (width < 2 || endY - fromY < 2) return EdgeDetail(0f, 0f)
            var sum = 0.0
            var hard = 0
            var n = 0
            for (y in fromY until endY - 1) for (x in 0 until width - 1) {
                val p = pixels[y * width + x]
                if (!opaque(p)) continue
                val right = pixels[y * width + x + 1]
                val down = pixels[(y + 1) * width + x]
                val hasX = opaque(right)
                val hasY = opaque(down)
                if (!hasX && !hasY) continue
                val gx = if (hasX) step(p, right) else 0f
                val gy = if (hasY) step(p, down) else 0f
                sum += hypot(gx, gy)
                if (max(gx, gy) > HARD_STEP) hard++
                n++
            }
            if (n == 0) return EdgeDetail(0f, 0f)
            return EdgeDetail((100 * sum / n).toFloat(), 100f * hard / n)
        }

        private fun opaque(argb: Int): Boolean = ((argb ushr 24) and 0xff) >= OPAQUE_ALPHA

        private fun step(a: Int, b: Int): Float {
            val dr = ((a shr 16) and 0xff) - ((b shr 16) and 0xff)
            val dg = ((a shr 8) and 0xff) - ((b shr 8) and 0xff)
            val db = (a and 0xff) - (b and 0xff)
            return sqrt((dr * dr + dg * dg + db * db).toFloat()) / CUBE
        }
    }
}
