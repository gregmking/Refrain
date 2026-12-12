package com.gregmking.tune.library.scan

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.util.Size
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Album art cache under files/art. Each image is stored twice: large (Now Playing) and small (lists),
 * named by a hash of its content so identical covers are stored once and changes get a new name.
 */
@Singleton
class ArtworkStore @Inject constructor(
    @ApplicationContext context: Context,
    private val resolver: ContentResolver,
) {
    private val dir = File(context.filesDir, "art").apply { mkdirs() }

    fun large(artKey: String) = File(dir, "${artKey}_l.webp")
    fun small(artKey: String) = File(dir, "${artKey}_s.webp")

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
            val largeBytes = bitmap.scaledTo(LARGE_PX).encode()
            val key = sha1(largeBytes).take(20)
            val largeFile = large(key)
            if (!largeFile.exists()) {
                largeFile.writeBytes(largeBytes)
                small(key).writeBytes(bitmap.scaledTo(SMALL_PX).encode())
            }
            key
        } catch (e: Exception) {
            Log.w("ArtworkStore", "Failed to save art for $songUri", e)
            null
        } finally {
            bitmap.recycle()
        }
    }

    /** Deletes cached images no album refers to any more. */
    fun prune(liveKeys: Set<String>) {
        dir.listFiles()?.forEach { f ->
            if (f.name.substringBefore('_') !in liveKeys) f.delete()
        }
    }

    private fun Bitmap.scaledTo(maxPx: Int): Bitmap {
        val longest = maxOf(width, height)
        if (longest <= maxPx) return this
        val scale = maxPx.toFloat() / longest
        return Bitmap.createScaledBitmap(this, (width * scale).toInt(), (height * scale).toInt(), true)
    }

    private fun Bitmap.encode(): ByteArray = ByteArrayOutputStream().also {
        compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, it)
    }.toByteArray()

    private fun sha1(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }

    private companion object {
        const val LARGE_PX = 1024
        const val SMALL_PX = 256
    }
}
