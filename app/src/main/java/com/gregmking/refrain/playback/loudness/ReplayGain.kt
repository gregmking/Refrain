package com.gregmking.refrain.playback.loudness

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.inspector.MetadataRetriever
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.math.log10

/**
 * A song's ReplayGain tags. Gains are in dB to ReplayGain 2's reference of -18 LUFS; peaks are
 * linear sample peaks (1.0 = full scale). Any of them can be missing.
 */
data class ReplayGain(
    val trackGain: Double? = null,
    val trackPeak: Double? = null,
    val albumGain: Double? = null,
    val albumPeak: Double? = null,
) {
    val isEmpty get() = trackGain == null && albumGain == null

    /**
     * The song's loudness as its track tags give it, for working out an album's. With no peak
     * known it's taken to be at the ceiling, so the album isn't raised on its account.
     */
    val trackLoudness: Loudness?
        get() = trackGain?.let { gain ->
            Loudness(REFERENCE_LUFS - gain, trackPeak?.takeIf { it > 0 }?.let { 20 * log10(it) } ?: Loudness.PEAK_CEILING_DB)
        }

    /**
     * The gain to Refrain's target, using the album's values for [album] when the file has them,
     * and kept below what the peak allows, the same as a measured gain. With no peak known (Opus
     * R128 tags carry none) a song is never raised, since nothing says how far it could go.
     * Album gain is held under the album's peak, so every track of the album gets the same gain;
     * the track's own peak stands in when the album's is missing.
     */
    fun gainDb(album: Boolean): Double? {
        val (gain, peak) = when {
            album && albumGain != null -> albumGain to (albumPeak ?: trackPeak)
            trackGain != null -> trackGain to trackPeak
            else -> albumGain to (albumPeak ?: trackPeak)
        }
        if (gain == null) return null
        val toTarget = gain + (Loudness.TARGET_LUFS - REFERENCE_LUFS)
        val room = peak?.takeIf { it > 0 }?.let { Loudness.PEAK_CEILING_DB - 20 * log10(it) } ?: 0.0
        return toTarget.coerceAtMost(room).coerceIn(-24.0, 12.0)
    }

    companion object {
        const val REFERENCE_LUFS = -18.0

        /**
         * Reads the tags from a file's text fields, by name, ignoring case: REPLAYGAIN_TRACK_GAIN
         * and friends as most taggers write them in ID3, Vorbis comments and MP4, or Opus's
         * R128_TRACK_GAIN / R128_ALBUM_GAIN (in 1/256 dB, to -23 LUFS).
         */
        fun parse(fields: List<Pair<String, String>>): ReplayGain {
            var rg = ReplayGain()
            for ((rawKey, value) in fields) {
                when (rawKey.trim().uppercase(java.util.Locale.ROOT)) {
                    "REPLAYGAIN_TRACK_GAIN" -> number(value)?.let { rg = rg.copy(trackGain = it) }
                    "REPLAYGAIN_TRACK_PEAK" -> number(value)?.let { rg = rg.copy(trackPeak = it) }
                    "REPLAYGAIN_ALBUM_GAIN" -> number(value)?.let { rg = rg.copy(albumGain = it) }
                    "REPLAYGAIN_ALBUM_PEAK" -> number(value)?.let { rg = rg.copy(albumPeak = it) }
                    "R128_TRACK_GAIN" -> value.trim().toIntOrNull()?.let { if (rg.trackGain == null) rg = rg.copy(trackGain = r128(it)) }
                    "R128_ALBUM_GAIN" -> value.trim().toIntOrNull()?.let { if (rg.albumGain == null) rg = rg.copy(albumGain = r128(it)) }
                }
            }
            return rg
        }

        /** "-6.48 dB", "+1.2dB", "0.988" → the number; nonsense → null. */
        private fun number(value: String): Double? =
            leadingNumber.find(value.trim())?.value?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it.isFinite() }

        private val leadingNumber = Regex("^[+-]?\\d+(?:[.,]\\d+)?")

        /** Opus's gains bring a song to -23 LUFS; ReplayGain's to -18, 5 dB louder. */
        private fun r128(q78: Int) = q78 / 256.0 + (REFERENCE_LUFS - R128_REFERENCE_LUFS)

        private const val R128_REFERENCE_LUFS = -23.0
    }
}

/** Reads ReplayGain tags from a file without decoding any audio. */
@OptIn(UnstableApi::class)
class ReplayGainReader @Inject constructor(@ApplicationContext private val context: Context) {
    /** The file's tags, empty if it has none, or null if the file couldn't be read. */
    fun read(uri: Uri): ReplayGain? = try {
        MetadataRetriever.Builder(context, MediaItem.fromUri(uri)).build().use { retriever ->
            val groups = retriever.retrieveTrackGroups().get(5, TimeUnit.SECONDS)
            val fields = ArrayList<Pair<String, String>>()
            for (g in 0 until groups.length) for (t in 0 until groups[g].length) {
                val metadata = groups[g].getFormat(t).metadata ?: continue
                for (i in 0 until metadata.length()) {
                    when (val e = metadata[i]) {
                        is TextInformationFrame -> if (e.id == "TXXX") e.description?.let { d -> e.values.firstOrNull()?.let { fields += d to it } }
                        is VorbisComment -> fields += e.key to e.value
                        is InternalFrame -> fields += e.description to e.text // MP4 "----" atoms
                    }
                }
            }
            ReplayGain.parse(fields)
        }
    } catch (e: Exception) {
        Log.w("ReplayGain", "Couldn't read a file's tags: ${e.message}")
        null
    }
}
