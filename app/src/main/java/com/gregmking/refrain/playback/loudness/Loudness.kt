package com.gregmking.refrain.playback.loudness

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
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
 * Measured loudness by song, kept in a small file so every song is measured once, plus whether
 * normalization is on. Read from the audio thread, so everything here is thread-safe.
 */
@Singleton
class LoudnessStore @Inject constructor(@ApplicationContext context: Context) {
    private val file = File(context.filesDir, "loudness.tsv")
    private val songs = ConcurrentHashMap<String, Pair<Long, Loudness>>()

    @Volatile var enabled = false

    init {
        try {
            if (file.exists()) file.forEachLine { line ->
                val f = line.split('\t')
                if (f.size == 4) songs[f[0]] = f[1].toLong() to Loudness(f[2].toDouble(), f[3].toDouble())
            }
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't read the loudness file", e)
        }
    }

    /** The linear gain that normalizes a song, or 1 if it hasn't been measured yet. */
    fun measuredGain(mediaId: String?): Float {
        val loudness = mediaId?.let { songs[it]?.second } ?: return 1f
        return 10.0.pow(loudness.gainDb / 20).toFloat()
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
