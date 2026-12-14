package com.gregmking.refrain.core.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Color arithmetic for the page Now Playing makes from a cover: plain functions, so they're testable. */
object ArtColor {
    /**
     * The average of ARGB [pixels] (a [width]-wide image), over columns [fromX] until [untilX] and
     * rows [fromY] until [untilY], each pixel weighted by its alpha so a transparent background
     * counts for nothing. Black when nothing there is opaque.
     */
    fun average(
        pixels: IntArray,
        width: Int,
        fromX: Int = 0,
        untilX: Int = width,
        fromY: Int = 0,
        untilY: Int = if (width == 0) 0 else pixels.size / width,
    ): Color {
        var r = 0.0; var g = 0.0; var b = 0.0; var weight = 0.0
        for (y in fromY until untilY) for (x in fromX until untilX) {
            val p = pixels[y * width + x]
            val a = ((p ushr 24) and 0xff) / 255.0
            r += ((p shr 16) and 0xff) * a; g += ((p shr 8) and 0xff) * a; b += (p and 0xff) * a
            weight += a
        }
        if (weight == 0.0) return Color.Black
        return Color((r / weight / 255).toFloat(), (g / weight / 255).toFloat(), (b / weight / 255).toFloat())
    }

    /** [from] covered by [over] at [amount], as drawing one on the other does. */
    fun mix(from: Color, over: Color, amount: Float): Color = Color(
        from.red + (over.red - from.red) * amount,
        from.green + (over.green - from.green) * amount,
        from.blue + (over.blue - from.blue) * amount,
    )

    /** [color] with its saturation scaled by [factor], matching ColorMatrix.setToSaturation. */
    fun saturate(color: Color, factor: Float): Color {
        val luma = 0.2126f * color.red + 0.7152f * color.green + 0.0722f * color.blue
        fun channel(v: Float) = (luma + (v - luma) * factor).coerceIn(0f, 1f)
        return Color(channel(color.red), channel(color.green), channel(color.blue))
    }

    /** Normalized Euclidean distance between [a] and [b] in RGB space, from 0 to 1. */
    fun distance(a: Color, b: Color): Float {
        val dr = a.red - b.red
        val dg = a.green - b.green
        val db = a.blue - b.blue
        return sqrt(dr * dr + dg * dg + db * db) / SQRT_3
    }

    /**
     * Where colors are heading at an [edge], given a strip [above] it: [amount] more of the same
     * step, each channel changed by at most [limit], so a slight gradient carries on rather than
     * running off to white or black.
     */
    fun trend(edge: Color, above: Color, amount: Float, limit: Float): Color {
        fun channel(at: Float, up: Float) = (at + ((at - up) * amount).coerceIn(-limit, limit)).coerceIn(0f, 1f)
        return Color(channel(edge.red, above.red), channel(edge.green, above.green), channel(edge.blue, above.blue))
    }

    /** The WCAG contrast ratio between two colors, from 1 to 21. */
    fun contrast(a: Color, b: Color): Float {
        val la = a.luminance()
        val lb = b.luminance()
        return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
    }

    /**
     * How much of [surface] must cover [field], at least [from], for [text] to reach [target]
     * contrast on it: the least toning that keeps the text readable, so the cover's colors show
     * as much as they can.
     */
    fun toning(field: Color, surface: Color, text: Color, target: Float, from: Float): Float {
        var amount = from.coerceIn(0f, 1f)
        while (amount < 1f && contrast(text, mix(field, surface, amount)) < target) amount += 0.02f
        return amount.coerceAtMost(1f)
    }

    private val SQRT_3 = sqrt(3f)
}
