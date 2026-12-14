package com.gregmking.refrain.library.scan

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import android.util.Size
import androidx.core.graphics.scale
import com.gregmking.refrain.core.design.AlbumColors
import com.gregmking.refrain.core.design.ArtEdges
import com.gregmking.refrain.core.design.ArtStyle
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Album art cache under files/art. Each image is stored twice: large (Now Playing) and medium
 * (grid tiles and list rows; Coil downsamples for the smaller rows),
 * named by a hash of its content so identical covers are stored once and changes get a new name.
 */
@Singleton
class ArtworkStore @Inject constructor(
    @ApplicationContext context: Context,
    private val resolver: ContentResolver,
) {
    private val dir = File(context.filesDir, "art").apply { mkdirs() }

    fun large(artKey: String) = File(dir, "${artKey}_l.webp")
    fun small(artKey: String) = File(dir, "${artKey}_m.webp")

    /** The cover's album-color seed, read from the cached medium image. */
    fun seed(artKey: String): Int? {
        val options = BitmapFactory.Options().apply { inSampleSize = 4 } // 512 → 128 px
        val bitmap = BitmapFactory.decodeFile(small(artKey).path, options) ?: return null
        return try { AlbumColors.seed(bitmap) } finally { bitmap.recycle() }
    }

    /**
     * Extracts art for one song. MediaStore's audio thumbnail covers both embedded pictures
     * and cover.jpg / folder.jpg files next to the song, with no extra permission.
     * Returns the new artKey, or null if the song has no art.
     */
    fun extract(songUri: Uri): String? {
        val bitmap = try {
            resolver.loadThumbnail(songUri, Size(LARGE_PX, LARGE_PX), null)
        } catch (e: Exception) {
            return null // no art: normal, not an error
        }
        return try {
            // Key from the decoded pixels, so an unchanged cover is recognized without re-encoding it.
            val key = pixelHash(bitmap)
            val largeFile = large(key)
            if (!largeFile.exists() || !small(key).exists()) {
                writeAtomically(largeFile, bitmap.scaledTo(LARGE_PX).encode(bitmap))
                writeAtomically(small(key), bitmap.scaledTo(SMALL_PX).encode(bitmap))
            }
            key
        } catch (e: Exception) {
            Log.w("ArtworkStore", "Couldn't save a cover", e)
            null
        } finally {
            bitmap.recycle()
        }
    }

    /** Deletes cached images no album refers to any more (and any temp file left by a crash). */
    fun prune(liveKeys: Set<String>) {
        val keep = liveKeys.flatMapTo(HashSet()) { listOf(large(it).name, small(it).name) }
        var removed = false
        dir.listFiles()?.forEach { f -> if (f.name !in keep && f.delete()) removed = true }
        if (removed) {
            ArtEdges.clearCache()
            ArtStyle.forgetAlbums()
        }
    }

    private fun Bitmap.scaledTo(maxPx: Int): Bitmap {
        val longest = maxOf(width, height)
        if (longest <= maxPx) return this
        val scale = maxPx.toFloat() / longest
        return scale((width * scale).toInt(), (height * scale).toInt())
    }

    /** Encodes, then frees a scaled copy (never the original, which the caller recycles). */
    private fun Bitmap.encode(original: Bitmap): ByteArray = try {
        ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, it) }.toByteArray()
    } finally {
        if (this !== original) recycle()
    }

    private fun pixelHash(bitmap: Bitmap): String {
        val buffer = ByteBuffer.allocate(bitmap.byteCount)
        bitmap.copyPixelsToBuffer(buffer)
        val digest = MessageDigest.getInstance("SHA-1")
        digest.update(buffer.array())
        digest.update("${bitmap.width}x${bitmap.height}".toByteArray())
        return digest.digest().take(10).joinToString("") { "%02x".format(it) }
    }

    /**
     * Write to a temp file and rename, so a half-written image is never served. Each write has
     * its own temp file: albums sharing a cover can be saved by two threads at once.
     */
    private fun writeAtomically(target: File, bytes: ByteArray) {
        val tmp = File.createTempFile(target.name, ".tmp", target.parentFile)
        try {
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(target) && !target.exists()) error("Couldn't save ${target.name}")
        } finally {
            tmp.delete()
        }
    }

    private companion object {
        const val LARGE_PX = 1024
        const val SMALL_PX = 512 // a 2-column grid tile is ~480px wide on a 420dpi phone
    }
}
