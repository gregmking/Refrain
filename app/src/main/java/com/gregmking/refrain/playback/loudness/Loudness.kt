package com.gregmking.refrain.playback.loudness

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.pow

/** A song's measured loudness and peak, and the one fixed gain that evens it out. */
data class Loudness(val lufs: Double, val peakDb: Double) {
    /**
     * Gain to the target, but never more than the peak leaves room for: a quiet song with loud
     * peaks is raised only as far as it can go without clipping, rather than squashed to fit.
     */
    val gainDb: Double get() = (TARGET_LUFS - lufs).coerceAtMost(PEAK_CEILING_DB - peakDb).coerceIn(-24.0, 12.0)

    companion object {
        /** About where Apple Music's Sound Check lands: quiet enough that most songs fit without limiting. */
        const val TARGET_LUFS = -16.0

        /** Leaves 1 dB for the peaks between samples that a sample peak doesn't see. */
        const val PEAK_CEILING_DB = -1.0
    }
}

/**
 * Each song's loudness, kept in small files so every song is looked at once, plus whether
 * normalization is on. Read from the audio thread, so everything here is thread-safe.
 *
 * A song's ReplayGain tags are used when it has them; otherwise its measured loudness. Each
 * entry also records the file's size, and is only used while the file still has that size, so
 * an edited or replaced file plays as it is until it's looked at again.
 */
@Singleton
class LoudnessStore @Inject constructor(@ApplicationContext context: Context) {
    private val file = File(context.filesDir, "loudness.tsv")
    private val songs = ConcurrentHashMap<String, Pair<Long, Loudness>>()
    private val tagsFile = File(context.filesDir, "replaygain.tsv")
    private val tags = ConcurrentHashMap<String, Pair<Long, ReplayGain>>()

    @Volatile var enabled = false

    /**
     * The album playing in order, if one is: its songs use album gain, keeping the album's own
     * loud and quiet tracks. Anything else (shuffle, a playlist, songs queued from elsewhere)
     * uses track gain.
     */
    @Volatile var albumInOrder: Long? = null

    @Volatile private var loaded = false

    /**
     * Reads the saved measurements, once, off the main thread. The file only ever has lines
     * added, so a song measured again appears twice: when there are many such repeats it's
     * rewritten with one line per song.
     */
    suspend fun load() = withContext(Dispatchers.IO) {
        synchronized(this@LoudnessStore) {
            if (loaded) return@withContext
            loaded = true
            var lines = 0
            try {
                if (file.exists()) file.forEachLine { line ->
                    val f = line.split('\t')
                    if (f.size == 4) {
                        lines++
                        songs[f[0]] = f[1].toLong() to Loudness(f[2].toDouble(), f[3].toDouble()) // later lines are newer
                    }
                }
                if (lines > songs.size * 2 + 100) compact()
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't read the loudness file", e)
            }
            try {
                if (tagsFile.exists()) tagsFile.forEachLine { line ->
                    val f = line.split('\t')
                    if (f.size == 6) {
                        val n = f.drop(2).map { it.toDoubleOrNull() }
                        tags[f[0]] = f[1].toLong() to ReplayGain(n[0], n[1], n[2], n[3])
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't read the ReplayGain file", e)
            }
        }
    }

    private fun compact() {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.bufferedWriter().use { out ->
            songs.forEach { (id, v) -> out.write("$id\t${v.first}\t${v.second.lufs}\t${v.second.peakDb}\n") }
        }
        tmp.renameTo(file)
    }

    /**
     * The linear gain that normalizes a song: from its ReplayGain tags (album gain if [albumId]
     * is the album playing in order), else from measuring it, else 1 if neither is known yet.
     */
    fun gain(mediaId: String?, fileSize: Long?, albumId: Long?): Float {
        mediaId ?: return 1f
        val db = tags[mediaId]?.takeIf { fileSize == null || it.first == fileSize }?.second
            ?.gainDb(album = albumId != null && albumId == albumInOrder)
            ?: songs[mediaId]?.takeIf { fileSize == null || it.first == fileSize }?.second?.gainDb
            ?: return 1f
        return 10.0.pow(db / 20).toFloat()
    }

    /** Whether a song's tags haven't been read yet (or were read from a file of a different size). */
    fun needsTags(mediaId: String, fileSize: Long) = tags[mediaId]?.first != fileSize

    /** Whether a song has a ReplayGain gain to use, so needn't be measured. */
    fun hasTagGain(mediaId: String) = tags[mediaId]?.second?.isEmpty == false

    @Synchronized
    fun putTags(mediaId: String, fileSize: Long, rg: ReplayGain) {
        tags[mediaId] = fileSize to rg
        try {
            val v = listOf(rg.trackGain, rg.trackPeak, rg.albumGain, rg.albumPeak).joinToString("\t") { it?.toString().orEmpty() }
            tagsFile.appendText("$mediaId\t$fileSize\t$v\n")
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't save a song's ReplayGain", e)
        }
    }

    /** Whether a song's measurement is missing or was taken from a file of a different size. */
    fun needs(mediaId: String, fileSize: Long) = songs[mediaId]?.first != fileSize

    @Synchronized
    fun put(mediaId: String, fileSize: Long, loudness: Loudness) {
        songs[mediaId] = fileSize to loudness
        try {
            file.appendText("$mediaId\t$fileSize\t${loudness.lufs}\t${loudness.peakDb}\n")
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't save a loudness measurement", e)
        }
    }

    private companion object {
        const val TAG = "Loudness"
    }
}
