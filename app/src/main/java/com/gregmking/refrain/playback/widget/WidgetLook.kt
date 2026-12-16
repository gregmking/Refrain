package com.gregmking.refrain.playback.widget

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.LruCache
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.gregmking.refrain.core.design.AlbumColors
import com.gregmking.refrain.core.design.ArtColor
import com.gregmking.refrain.core.design.ArtEdges
import java.io.File
import kotlin.math.roundToInt

/** Per-track widget colors derived from the cover via Refrain's [AlbumColors] (`SchemeContent`). */
internal data class WidgetPalette(
    val title: Int,
    val artist: Int,
    val secondary: Int,
    val playBg: Int,
    val playFg: Int,
    val skipBg: Int,
    val skipFg: Int,
    val modeOnBg: Int,
    val modeOnFg: Int,
    val modeOffFg: Int,
    val likedFg: Int,
    val unlikedFg: Int,
    /** Over the full-bleed square cover + dark bottom scrim, always dark-backed for legibility. */
    val squareTitle: Int,
    val squareArtist: Int,
    val squarePlayBg: Int,
    val squarePlayFg: Int,
    val squareLikeBg: Int,
    val squareLikedFg: Int,
    val squareUnlikedFg: Int,
)

/**
 * Sized RGB_565 cover art, a tiny (~4.6 KB) blurred atmospheric backdrop, and the matching
 * [WidgetPalette] for one song in light or dark mode. Kept lightweight so all 5 responsive
 * layouts fit comfortably inside a single RemoteViews Binder transaction.
 */
internal class WidgetLook(
    val compactArt: Bitmap,
    val mediumArt: Bitmap,
    val largeArt: Bitmap,
    val backdrop: Bitmap,
    val palette: WidgetPalette,
)

internal object WidgetLooks {
    private const val COMPACT_ART_PX = 144
    private const val MEDIUM_ART_PX = 192
    private const val LARGE_ART_PX = 224
    private const val SAMPLE_PX = 32
    private const val BACKDROP_PX = 48
    private const val BLUR_RADIUS = 4
    private const val BLUR_PASSES = 3

    private val cache = LruCache<String, WidgetLook>(2)

    fun load(path: String, dark: Boolean): WidgetLook? {
        val file = File(path)
        if (!file.exists()) return null
        val key = "$path|${file.lastModified()}|$dark"
        cache.get(key)?.let { return it }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) return null

        var sample = 1
        while (longest / (sample * 2) >= LARGE_ART_PX) sample *= 2
        val decoded = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null

        return try {
            val largeArt = centerCropSquare(decoded, LARGE_ART_PX)
            val mediumArt = scaleRgb565(largeArt, MEDIUM_ART_PX)
            val compactArt = scaleRgb565(mediumArt, COMPACT_ART_PX)

            val samplePixels = sampleSquarePixels(largeArt, SAMPLE_PX)
            val edges = ArtEdges.fromPixels(samplePixels, SAMPLE_PX)
            val seed = AlbumColors.seed(largeArt) ?: edges.average.toArgb()
            val scheme = AlbumColors.scheme(seed, dark)
            val darkScheme = if (dark) scheme else AlbumColors.scheme(seed, dark = true)
            val palette = paletteFromSchemes(scheme, darkScheme, dark)
            val backdrop = buildBackdrop(samplePixels, SAMPLE_PX, scheme.surfaceDim, edges.cardToning(dark))

            WidgetLook(compactArt, mediumArt, largeArt, backdrop, palette).also {
                cache.put(key, it)
            }
        } catch (_: Exception) {
            null
        } finally {
            decoded.recycle()
        }
    }

    internal fun paletteFromSchemes(scheme: ColorScheme, darkScheme: ColorScheme, dark: Boolean): WidgetPalette = WidgetPalette(
        title = scheme.onSurface.toArgb(),
        artist = scheme.primary.toArgb(),
        secondary = scheme.onSurfaceVariant.toArgb(),
        playBg = scheme.primary.toArgb(),
        playFg = scheme.onPrimary.toArgb(),
        skipBg = scheme.onSurface.copy(alpha = if (dark) 0.15f else 0.11f).toArgb(),
        skipFg = scheme.onSurface.toArgb(),
        modeOnBg = scheme.primary.copy(alpha = if (dark) 0.26f else 0.19f).toArgb(),
        modeOnFg = (if (dark) scheme.primary else scheme.onSurface).toArgb(),
        modeOffFg = scheme.onSurfaceVariant.toArgb(),
        likedFg = scheme.primary.toArgb(),
        unlikedFg = scheme.onSurfaceVariant.toArgb(),
        squareTitle = 0xFFFFFFFF.toInt(),
        squareArtist = darkScheme.primary.toArgb(),
        squarePlayBg = darkScheme.primary.toArgb(),
        squarePlayFg = darkScheme.onPrimary.toArgb(),
        squareLikeBg = 0x66000000,
        squareLikedFg = darkScheme.primary.toArgb(),
        squareUnlikedFg = 0xE6FFFFFF.toInt(),
    )

    /**
     * Generates a saturated, Gaussian-like blurred, contrast-toned backdrop matching
     * Now Playing's `CardBackdrop` (`ArtEdges.CARD_SATURATION_FACTOR` + `surfaceDim` toning +
     * subtle lower gradient for controls).
     */
    internal fun buildBackdrop(samplePixels: IntArray, size: Int, surfaceDim: Color, toning: Float): Bitmap {
        val blurred = blurPixels(samplePixels, size, BLUR_RADIUS, BLUR_PASSES)
        val toned = IntArray(blurred.size)
        for (y in 0 until size) {
            val yFrac = y.toFloat() / (size - 1).coerceAtLeast(1)
            // Mirrors Now Playing's gentle bottom ramp behind the transport row.
            val extra = ((yFrac - 0.45f) / 0.55f).coerceIn(0f, 1f) * 0.24f
            for (x in 0 until size) {
                val p = blurred[y * size + x]
                val raw = Color(
                    red = ((p shr 16) and 0xff) / 255f,
                    green = ((p shr 8) and 0xff) / 255f,
                    blue = (p and 0xff) / 255f,
                )
                val saturated = ArtColor.saturate(raw, ArtEdges.CARD_SATURATION_FACTOR)
                val base = ArtColor.mix(saturated, surfaceDim, toning)
                val finalColor = ArtColor.mix(base, surfaceDim, extra)
                toned[y * size + x] = finalColor.toArgb()
            }
        }
        val small = Bitmap.createBitmap(toned, size, size, Bitmap.Config.ARGB_8888)
        return try {
            scaleRgb565(small, BACKDROP_PX)
        } finally {
            small.recycle()
        }
    }

    /** Multi-pass separable box blur on a square ARGB buffer; 3 passes closely approximate Gaussian blur. */
    internal fun blurPixels(source: IntArray, size: Int, radius: Int, passes: Int): IntArray {
        if (size <= 1 || radius <= 0 || passes <= 0) return source.copyOf()
        var current = source.copyOf()
        var temp = IntArray(source.size)
        val window = radius * 2 + 1
        repeat(passes) {
            // Horizontal pass.
            for (y in 0 until size) {
                val row = y * size
                for (x in 0 until size) {
                    var r = 0; var g = 0; var b = 0
                    for (dx in -radius..radius) {
                        val sx = (x + dx).coerceIn(0, size - 1)
                        val p = current[row + sx]
                        r += (p shr 16) and 0xff
                        g += (p shr 8) and 0xff
                        b += p and 0xff
                    }
                    temp[row + x] = (0xff shl 24) or ((r / window) shl 16) or ((g / window) shl 8) or (b / window)
                }
            }
            // Vertical pass.
            for (x in 0 until size) {
                for (y in 0 until size) {
                    var r = 0; var g = 0; var b = 0
                    for (dy in -radius..radius) {
                        val sy = (y + dy).coerceIn(0, size - 1)
                        val p = temp[sy * size + x]
                        r += (p shr 16) and 0xff
                        g += (p shr 8) and 0xff
                        b += p and 0xff
                    }
                    current[y * size + x] = (0xff shl 24) or ((r / window) shl 16) or ((g / window) shl 8) or (b / window)
                }
            }
        }
        return current
    }

    private fun centerCropSquare(src: Bitmap, targetPx: Int): Bitmap {
        val out = createBitmap(targetPx, targetPx, Bitmap.Config.RGB_565)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        val side = minOf(src.width, src.height)
        val left = (src.width - side) / 2
        val top = (src.height - side) / 2
        canvas.drawBitmap(src, Rect(left, top, left + side, top + side), Rect(0, 0, targetPx, targetPx), paint)
        return out
    }

    private fun scaleRgb565(src: Bitmap, targetPx: Int): Bitmap {
        val out = createBitmap(targetPx, targetPx, Bitmap.Config.RGB_565)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        canvas.drawBitmap(src, null, Rect(0, 0, targetPx, targetPx), paint)
        return out
    }

    private fun sampleSquarePixels(src: Bitmap, size: Int): IntArray {
        val scaled = src.scale(size, size)
        return try {
            IntArray(size * size).also { scaled.getPixels(it, 0, size, 0, 0, size, size) }
        } finally {
            if (scaled !== src) scaled.recycle()
        }
    }
}

/** Breakpoints (dp) for Android's responsive `RemoteViews(Map<SizeF, RemoteViews>)` mapping. */
internal enum class WidgetTier(val minWidthDp: Float, val minHeightDp: Float) {
    /** 2×2 / narrow 3×2 full-bleed cover card. */
    Square(110f, 110f),
    /** 3×1 / 4×1 / 5×1 mini-player strip. */
    Compact(170f, 56f),
    /** Default 4×2 split media card. */
    Standard(240f, 110f),
    /** 5×2 / tablet wide card with Shuffle & Repeat. */
    Wide(330f, 110f),
    /** 3×3 / 4×3 / 4×4 Now Playing showcase card. */
    Tall(210f, 210f),
}

/** Pure size-tier selection helper mirroring Android's largest-fitting-area rule, for unit testing. */
internal fun selectWidgetTier(widthDp: Float, heightDp: Float): WidgetTier {
    val fitting = WidgetTier.entries.filter { widthDp >= it.minWidthDp && heightDp >= it.minHeightDp }
    if (fitting.isNotEmpty()) {
        return fitting.maxBy { (it.minWidthDp * it.minHeightDp).roundToInt() }
    }
    // Smaller than every breakpoint: pick the nearest compact layout.
    return if (heightDp >= 100f) WidgetTier.Square else WidgetTier.Compact
}
